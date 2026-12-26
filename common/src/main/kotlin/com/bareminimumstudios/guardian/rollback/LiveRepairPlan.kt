package com.bareminimumstudios.guardian.rollback

import com.bareminimumstudios.guardian.domain.*

/** Only finish the pinned target. A third value anywhere invalidates the entire repair. */
class LiveRepairPlan(private val images: ItemRollbackImages, private val live: InventorySnapshot) {
    private val target = images.expected.slots
    private val pending = target.keys.filter { live.slots[it] != target[it] }
    private val verified = mutableSetOf<ItemSlotOwner>()

    init {
        require(images.record.phase == ItemRollbackPhase.RECOVERY_REQUIRED)
        verify(live, target.keys)
    }

    private fun verify(snapshot: InventorySnapshot, addresses: Set<ItemSlotAddress>) {
        require(snapshot.slots.keys == addresses)
        require(snapshot.slots.all { (slot, value) -> value == target[slot] || value == images.original.slots[slot] })
    }

    fun observe(owner: ItemSlotOwner, saved: InventorySnapshot) {
        val addresses = target.keys.filterTo(mutableSetOf()) { it.owner == owner }
        require(addresses.isNotEmpty())
        verify(saved, addresses)
        check(verified.add(owner))
    }

    fun finish(lease: ItemOwnerCoordination.Lease, read: () -> InventorySnapshot,
               write: (ItemSlotAddress, ItemStackSnapshot, ItemStackSnapshot) -> Unit) {
        check(lease.operationId == images.record.operationId && lease.owners == verified)
        lease.withRepairPermit { finish(read, write) }
    }

    internal fun finish(read: () -> InventorySnapshot, write: (ItemSlotAddress, ItemStackSnapshot, ItemStackSnapshot) -> Unit) {
        check(target.keys.all { it.owner in verified })
        check(read().slots == live.slots)
        verified.clear()
        for (slot in pending) write(slot, live.slots.getValue(slot), target.getValue(slot))
        check(read().slots == target)
    }
}
