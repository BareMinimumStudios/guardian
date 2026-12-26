package com.bareminimumstudios.guardian.platform.minecraft

import net.minecraft.core.BlockPos
import net.minecraft.world.entity.vehicle.AbstractMinecartContainer
import net.minecraft.world.inventory.Slot
import net.minecraft.world.level.Level
import com.bareminimumstudios.guardian.domain.*
import com.bareminimumstudios.guardian.logging.BufferedLogPipeline
import com.bareminimumstudios.guardian.logging.SubmissionResult
import com.bareminimumstudios.guardian.logging.container.ActionCaptureScope
import com.bareminimumstudios.guardian.logging.container.ContainerTransactionCorrelation
import com.bareminimumstudios.guardian.mixin.CompoundContainerAccessor
import com.bareminimumstudios.guardian.storage.codec.ContainerChangesCodec
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.Container
import net.minecraft.world.item.ItemStack
import net.minecraft.world.CompoundContainer
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ClickType
import net.minecraft.world.level.block.entity.BlockEntity
import org.slf4j.LoggerFactory
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/** Server-thread snapshots bracket authoritative menu and standalone player item operations. */
object PlayerContainerCapture {
    private val logger = LoggerFactory.getLogger("Guardian/ContainerCapture")
    @Volatile private var pipeline: () -> BufferedLogPipeline? = { null }
    @Volatile private var enabled: () -> Boolean = { false }
    private val scope = ActionCaptureScope()
    private val submitted = AtomicLong(); private val failures = AtomicLong(); private val backpressure = AtomicLong()
    fun install(pipeline: () -> BufferedLogPipeline?, enabled: () -> Boolean) { this.pipeline = pipeline; this.enabled = enabled }
    fun status() = "Item/container audit: submitted=${submitted.get()} failures=${failures.get()} backpressure=${backpressure.get()}"

    private val active = mutableMapOf<UUID, Pending>()

    class Pending internal constructor(
        internal val playerId: UUID,
        internal val includeCrafting: Boolean,
        internal val complete: (ServerPlayer, Boolean) -> ContainerTransactionSnapshot?,
        private val lease: ActionCaptureScope.Lease
    ) : AutoCloseable {
        internal var crafted = false
        override fun close() { active.remove(playerId, this); lease.close() }
    }

    @JvmStatic fun begin(menu: AbstractContainerMenu, slot: Int, type: ClickType, player: Player): Pending? {
        if (player !is ServerPlayer) return null
        if (MinecraftCraftingSnapshotter.grid(menu, player.inventory) != null) {
            // Thrown recipe outputs need entity ownership; keep that separate future slice.
            if (!MinecraftCraftingSnapshotter.acceptsClick(menu, player.inventory, slot, type)) return null
            return begin(menu, ContainerAction.valueOf(type.name), player, false, true)
        }
        if (menu === player.inventoryMenu) return null
        return begin(menu, ContainerAction.valueOf(type.name), player, true)
    }

    @JvmStatic fun beginClose(player: ServerPlayer): Pending? {
        val crafting = MinecraftCraftingSnapshotter.grid(player.containerMenu, player.inventory) != null
        val inventoryMenu = player.containerMenu === player.inventoryMenu
        return begin(player.containerMenu, ContainerAction.CLOSE, player, !inventoryMenu && !crafting, crafting || inventoryMenu)
    }

    @JvmStatic fun beginRecipe(menu: AbstractContainerMenu, player: ServerPlayer): Pending? {
        if (MinecraftCraftingSnapshotter.grid(menu, player.inventory) == null) return null
        return begin(menu, ContainerAction.RECIPE_PLACE, player, false, true)
    }

    @JvmStatic fun markCrafted(player: Player) {
        if (player is ServerPlayer && player.serverLevel().server.isSameThread) active[player.uuid]?.let {
            if (it.includeCrafting) it.crafted = true
        }
    }

    @JvmStatic fun beginCreative(slot: Slot, player: ServerPlayer): Pending? {
        if (!MinecraftInventorySnapshotter.isPlayerSlot(slot, player.inventory)) return null
        return beginPlayerAction(player, ContainerAction.CREATIVE_SET)
    }

    @JvmStatic fun beginPlayerAction(player: ServerPlayer, action: ContainerAction): Pending? = begin(player.containerMenu, action, player, false)

    private fun begin(menu: AbstractContainerMenu, action: ContainerAction, player: Player, includeContainers: Boolean, includeCrafting: Boolean = false): Pending? {
        if (!enabled() || player !is ServerPlayer || player.containerMenu !== menu || !player.serverLevel().server.isSameThread) return null
        val lease = scope.enter(player.uuid) ?: return null
        var retained = false
        try {
            return runCatching {
                val complete: (ServerPlayer, Boolean) -> ContainerTransactionSnapshot? = when {
                    includeCrafting -> {
                        val before = MinecraftCraftingSnapshotter.capture(menu, player) ?: return@runCatching null
                        val correlation = ContainerTransactionCorrelation(MinecraftActorAdapter.player(player),
                            menu.containerId, action, before, contexts = MinecraftCraftingSnapshotter.context(menu, player))
                        // The original menu remains authoritative even after doCloseContainer switches menus.
                        fun(current: ServerPlayer, crafted: Boolean): ContainerTransactionSnapshot? {
                            val after = MinecraftCraftingSnapshotter.capture(menu, current) ?: return null
                            return correlation.finish(after, true, crafted)
                        }
                    }
                    includeContainers -> {
                        val before = SlotBaseline(menuStacks(menu, player) ?: return@runCatching null)
                        fun(current: ServerPlayer, ignored: Boolean): ContainerTransactionSnapshot? {
                            val after = menuStacks(menu, current) ?: return null
                            return before.transaction(after, current, menu, action)
                        }
                    }
                    else -> {
                        val baseline = PlayerActionBaseline(player.inventory, menu, action)
                        fun(current: ServerPlayer, ignored: Boolean) =
                            baseline.finish(current.inventory, menu, MinecraftActorAdapter.player(current), current.registryAccess())
                    }
                }
                Pending(player.uuid, includeCrafting, complete, lease).also { retained = true; active[player.uuid] = it }
            }.onFailure(::failed).getOrNull()
        } finally { if (!retained) lease.close() }
    }

    @JvmStatic fun finish(pending: Pending?, player: Player) {
        if (pending == null || player !is ServerPlayer || pending.playerId != player.uuid) return
        runCatching {
            val transaction = pending.complete(player, pending.crafted) ?: return@runCatching
            ContainerChangesCodec.encode(transaction.changes)
            when (pipeline()?.submit(ContainerAuditEntry(transaction)) ?: SubmissionResult.NOT_RUNNING) {
                SubmissionResult.ACCEPTED -> submitted.incrementAndGet()
                SubmissionResult.BACKPRESSURE -> {
                    val count = backpressure.incrementAndGet()
                    if (count == 1L || count and (count - 1L) == 0L) logger.error("Item audit queue is saturated; unqueued transactions={}", count)
                }
                SubmissionResult.NOT_RUNNING -> failed(IllegalStateException("Item audit writer is unavailable"))
            }
        }.onFailure(::failed)
    }

    class DirectPending internal constructor(
        internal val block:BlockEntity,internal val playerId:UUID,internal val menu:AbstractContainerMenu,
        internal val before: SlotBaseline,
        private val lease:ActionCaptureScope.Lease
    ):AutoCloseable { override fun close()=lease.close() }

    @JvmStatic fun beginBlockUse(world:Level,player:ServerPlayer,pos:BlockPos):DirectPending? {
        if(!enabled() || world!==player.serverLevel() || !player.serverLevel().server.isSameThread || !world.hasChunk(pos.x shr 4,pos.z shr 4))return null
        val block=world.getBlockEntity(pos) ?: return null
        if(!DirectBlockItems.supported(block) || block is Container && MinecraftBlockContainerSnapshotter.hasPendingLoot(block))return null
        val lease=scope.enter(player.uuid) ?: return null
        var retained=false
        try {
            return runCatching {
                val before = SlotBaseline(directStacks(block, player, player.containerMenu))
                DirectPending(block, player.uuid, player.containerMenu, before, lease).also { retained = true }
            }.onFailure(::failed).getOrNull()
        } finally { if(!retained)lease.close() }
    }
    @JvmStatic fun finishBlockUse(player:ServerPlayer,pending:DirectPending?,accepted:Boolean) {
        if(pending==null)return
        try {
            if(!accepted || !enabled() || pending.playerId!=player.uuid || !player.serverLevel().server.isSameThread || player.containerMenu!==pending.menu)return
            val block=pending.block;val world=player.serverLevel();val pos=block.blockPos
            if(block.level!==world || !world.hasChunk(pos.x shr 4,pos.z shr 4) || world.getBlockEntity(pos)!==block)return
            runCatching {
                val after = directStacks(block, player, pending.menu)
                val transaction = pending.before.transaction(after, player, pending.menu, ContainerAction.BLOCK_USE)
                    ?: return@runCatching
                if (transaction.changes.none { it.address.owner is ItemSlotOwner.BlockContainer }) return@runCatching
                ContainerChangesCodec.encode(transaction.changes)
                when(pipeline()?.submit(ContainerAuditEntry(transaction)) ?: SubmissionResult.NOT_RUNNING) {
                    SubmissionResult.ACCEPTED->submitted.incrementAndGet()
                    SubmissionResult.BACKPRESSURE->failed(IllegalStateException("Direct item audit queue is saturated"))
                    SubmissionResult.NOT_RUNNING->failed(IllegalStateException("Direct item audit writer is unavailable"))
                }
            }.onFailure(::failed)
        } finally { pending.close() }
    }
    private fun directStacks(block: BlockEntity, player: ServerPlayer, menu: AbstractContainerMenu): Map<ItemSlotAddress, ItemStack> {
        val slots = SlotBaseline.playerStacks(menu, player)
        val pos=block.blockPos
        val owner=ItemSlotOwner.BlockContainer(ResourceId.parse(player.serverLevel().dimension().location().toString()),BlockPosition(pos.x,pos.y,pos.z))
        DirectBlockItems.items(block).forEachIndexed { index,item->slots[ItemSlotAddress(owner,index)]=item }
        require(slots.size<=ContainerChangesCodec.MAX_SLOTS)
        return slots
    }

    private fun failed(error: Throwable) {
        val count = failures.incrementAndGet()
        if (count == 1L || count and (count - 1L) == 0L) logger.error("Unable to capture item transaction; failures={}", count, error)
    }

    private fun menuStacks(menu: AbstractContainerMenu, player: ServerPlayer): Map<ItemSlotAddress, ItemStack>? {
        if (menu.slots.size >= ContainerChangesCodec.MAX_SLOTS) return null
        val slots = SlotBaseline.playerStacks(menu, player)
        var hasContainer = false
        for (slot in menu.slots) {
            if (MinecraftBlockContainerSnapshotter.hasPendingLoot(slot.container)) return null
            val key = address(slot.container, slot.containerSlot, player) ?: return null
            if (key.owner is ItemSlotOwner.PlayerInventory) continue
            if (key.owner is ItemSlotOwner.BlockContainer || key.owner is ItemSlotOwner.EntityContainer) hasContainer = true
            require(slots.put(key, slot.item) == null) { "Menu aliases a logical inventory slot" }
        }
        require(slots.size <= ContainerChangesCodec.MAX_SLOTS)
        return slots.takeIf { hasContainer }
    }

    private fun address(container: Container, index: Int, player: ServerPlayer): ItemSlotAddress? = when {
        container === player.inventory -> ItemSlotAddress(ItemSlotOwner.PlayerInventory(player.uuid), index)
        container is CompoundContainer -> {
            val parts = container as CompoundContainerAccessor
            val first = parts.`guardian$first`()
            if (index < first.containerSize) address(first, index, player)
            else address(parts.`guardian$second`(), index - first.containerSize, player)
        }
        container is AbstractMinecartContainer -> MinecartInventorySnapshotter.owner(container,player.serverLevel())?.let { ItemSlotAddress(it,index) }
        container is BlockEntity && container.level === player.serverLevel() -> {
            val pos = container.blockPos
            ItemSlotAddress(ItemSlotOwner.BlockContainer(ResourceId.parse(player.serverLevel().dimension().location().toString()), BlockPosition(pos.x, pos.y, pos.z)), index)
        }
        else -> null
    }
}
