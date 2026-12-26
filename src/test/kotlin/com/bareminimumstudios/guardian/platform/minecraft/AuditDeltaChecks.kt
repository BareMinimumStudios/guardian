package com.bareminimumstudios.guardian.platform.minecraft

import com.bareminimumstudios.guardian.domain.*
import net.minecraft.core.HolderLookup
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.util.UUID
import kotlin.test.*

/** The fixture setter differs between Minecraft versions. The capture contract does not. */
internal class AuditDeltaChecks(
    private val inventory: Inventory, private val menu: AbstractContainerMenu,
    private val registries: HolderLookup.Provider, private val seed: (Int, ItemStack) -> Unit
) {
    private val playerId = UUID.randomUUID()
    private fun address(index: Int) = ItemSlotAddress(ItemSlotOwner.PlayerInventory(playerId), index)

    fun blockedPickupsSkipEncodingAndPartialMergesOnlyEncodeTheChangedSlot() {
        repeat(36) { index -> seed(index, ItemStack(Items.STONE, 64)) }
        var calls = 0
        fun observe(before: PlayerActionBaseline) = before.changes(inventory, menu, playerId) {
            calls++
            MinecraftItemSnapshotter.capture(it, registries)
        }
        repeat(100) { assertNull(observe(PlayerActionBaseline(inventory, menu, ContainerAction.GROUND_PICKUP))) }
        assertEquals(0, calls)
        val stack = inventory.getItem(3)
        stack.count = 62
        val baseline = PlayerActionBaseline(inventory, menu, ContainerAction.GROUND_PICKUP)
        stack.count = 64
        val (before, after) = assertNotNull(observe(baseline))
        assertEquals(2, calls)
        assertEquals(setOf(address(3)), before.slots.keys)
        assertEquals(62, before.slots.getValue(address(3)).count)
        assertEquals(64, after.slots.getValue(address(3)).count)
    }

    fun pickupTracksComponentsCursorAndMultipleSlots() {
        val stack = ItemStack(Items.DIAMOND, 1)
        seed(0, stack)
        val baseline = PlayerActionBaseline(inventory, menu, ContainerAction.GROUND_PICKUP)
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Changed"))
        seed(1, ItemStack(Items.STONE, 2))
        menu.carried = ItemStack(Items.COAL)
        val row = assertNotNull(baseline.finish(inventory, menu, ActorIdentity.Player(playerId, "Alex"), registries))
        assertEquals(ContainerAction.GROUND_PICKUP, row.action)
        assertEquals(setOf(address(0), address(1), ItemSlotAddress(ItemSlotOwner.Cursor(playerId), 0)),
            row.changes.map { it.address }.toSet())
    }

    fun blockedHopperSkipsEncodingAndRejectsTopologyChanges() {
        val key = ItemSlotAddress(ItemSlotOwner.BlockContainer(ResourceId.parse("minecraft:overworld"), BlockPosition(0,64,0)), 0)
        val stack = ItemStack(Items.STONE, 64)
        val before = SlotBaseline(mapOf(key to stack))
        assertNull(before.changes(mapOf(key to stack), registries))
        assertFails { before.changes(emptyMap(), registries) }
        stack.count = 63
        val result = assertNotNull(before.changes(mapOf(key to stack), registries))
        assertEquals(64, result.first.slots.getValue(key).count)
        assertEquals(63, result.second.slots.getValue(key).count)
    }
}
