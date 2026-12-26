package com.bareminimumstudios.guardian.platform.minecraft

import com.bareminimumstudios.guardian.domain.*
import com.bareminimumstudios.guardian.logging.container.ContainerTransactionCorrelation
import net.minecraft.core.HolderLookup
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.item.ItemStack
import java.util.UUID

/** Server-thread only. No live stack crosses the audit queue boundary. */
internal class AuditDelta(private val encode: (ItemStack) -> ItemStackSnapshot) {
    private val old = linkedMapOf<ItemSlotAddress, ItemStackSnapshot>()
    private val new = linkedMapOf<ItemSlotAddress, ItemStackSnapshot>()
    private var bytes = 0L

    inline fun compare(before: ItemStack, after: ItemStack, address: () -> ItemSlotAddress) {
        if (ItemStack.matches(before, after)) return
        val key = address()
        val first = encode(before)
        val last = encode(after)
        bytes += (first.itemData?.size ?: 0) + (last.itemData?.size ?: 0)
        require(bytes <= 16L * 1024 * 1024) { "Audit payload budget exceeded" }
        check(old.put(key, first) == null)
        new[key] = last
    }

    fun snapshots(): Pair<InventorySnapshot, InventorySnapshot>? =
        if (old.isEmpty()) null else InventorySnapshot(old) to InventorySnapshot(new)
}

/** Keep the original count and component patch even if vanilla mutates the same stack in place. */
internal class PlayerActionBaseline(
    inventory: Inventory, menu: AbstractContainerMenu, private val action: ContainerAction
) {
    private val started = System.currentTimeMillis()
    private val stacks = Array(inventory.containerSize) { inventory.getItem(it).copy() }
    private val cursor = menu.carried.copy()

    fun changes(inventory: Inventory, menu: AbstractContainerMenu, id: UUID,
                encode: (ItemStack) -> ItemStackSnapshot): Pair<InventorySnapshot, InventorySnapshot>? {
        require(inventory.containerSize == stacks.size)
        val delta = AuditDelta(encode)
        for (index in stacks.indices) {
            delta.compare(stacks[index], inventory.getItem(index)) {
                ItemSlotAddress(ItemSlotOwner.PlayerInventory(id), index)
            }
        }
        delta.compare(cursor, menu.carried) { ItemSlotAddress(ItemSlotOwner.Cursor(id), 0) }
        return delta.snapshots()
    }

    fun finish(inventory: Inventory, menu: AbstractContainerMenu, actor: ActorIdentity.Player,
               registries: HolderLookup.Provider): ContainerTransactionSnapshot? {
        val (before, after) = changes(inventory, menu, actor.uuid) { MinecraftItemSnapshotter.capture(it, registries) }
            ?: return null
        return ContainerTransactionCorrelation(actor, menu.containerId, action, before, started).finish(after, true)
    }
}

/** Preserve every candidate address for topology checks, including unchanged halves of double chests. */
internal class SlotBaseline(source: Map<ItemSlotAddress, ItemStack>) {
    private val stacks = source.mapValues { it.value.copy() }
    private val started = System.currentTimeMillis()

    fun transaction(after: Map<ItemSlotAddress, ItemStack>, player: ServerPlayer, menu: AbstractContainerMenu,
                    action: ContainerAction): ContainerTransactionSnapshot? {
        val (first, last) = changes(after, player.registryAccess()) ?: return null
        val contexts = stacks.keys.mapNotNull { it.owner.auditLocation() }.distinct()
        return ContainerTransactionCorrelation(MinecraftActorAdapter.player(player), menu.containerId,
            action, first, started, contexts = contexts).finish(last, true)
    }

    companion object {
        fun playerStacks(menu: AbstractContainerMenu, player: ServerPlayer): MutableMap<ItemSlotAddress, ItemStack> {
            val slots = linkedMapOf<ItemSlotAddress, ItemStack>()
            val owner = ItemSlotOwner.PlayerInventory(player.uuid)
            for (index in 0 until player.inventory.containerSize) {
                slots[ItemSlotAddress(owner, index)] = player.inventory.getItem(index)
            }
            slots[ItemSlotAddress(ItemSlotOwner.Cursor(player.uuid), 0)] = menu.carried
            return slots
        }
    }


    fun changes(after: Map<ItemSlotAddress, ItemStack>, registries: HolderLookup.Provider): Pair<InventorySnapshot, InventorySnapshot>? {
        require(stacks.keys == after.keys) { "Inventory topology changed" }
        val batch = MinecraftItemSnapshotter.CaptureBatch(registries)
        val delta = AuditDelta(batch::capture)
        for ((address, stack) in stacks) delta.compare(stack, after.getValue(address)) { address }
        return delta.snapshots()
    }
}
