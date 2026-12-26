package com.bareminimumstudios.guardian.platform.minecraft

import com.bareminimumstudios.guardian.domain.*
import net.minecraft.core.HolderLookup
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.Slot
import java.util.UUID

/** Complete player inventory and cursor snapshots; transient grids are captured separately. */
object MinecraftInventorySnapshotter {
    fun isPlayerSlot(slot: Slot, inventory: Inventory): Boolean =
        slot.container === inventory && slot.containerSlot in 0 until inventory.containerSize

    fun capturePlayer(menu: AbstractContainerMenu, inventory: Inventory, playerId: UUID, registries: HolderLookup.Provider): InventorySnapshot {
        val slots = LinkedHashMap<ItemSlotAddress, ItemStackSnapshot>()
        val batch = MinecraftItemSnapshotter.CaptureBatch(registries)
        val owner = ItemSlotOwner.PlayerInventory(playerId)
        for (index in 0 until inventory.containerSize) {
            slots[ItemSlotAddress(owner, index)] = batch.capture(inventory.getItem(index))
        }
        slots[ItemSlotAddress(ItemSlotOwner.Cursor(playerId), 0)] = batch.capture(menu.carried)
        return InventorySnapshot(slots)
    }
}
