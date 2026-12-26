package com.bareminimumstudios.guardian.platform.minecraft

import com.bareminimumstudios.guardian.domain.InventorySnapshot
import com.bareminimumstudios.guardian.rollback.*
import java.util.concurrent.CompletableFuture

/** One saved owner per poll. Never await a disk request on the server thread. */
internal class MinecraftLiveRepair(
    private val lease: ItemOwnerCoordination.Lease,
    private val session: MinecraftBoundInventories,
    private val images: ItemRollbackImages
) : AutoCloseable {
    private val owners = lease.owners.toList()
    private var index = 0
    private var saving = false
    private var pending: CompletableFuture<InventorySnapshot>? = null
    private var plan: LiveRepairPlan? = null

    fun advance(): Boolean {
        check(lease.state == ItemOwnerLeaseState.RELEASED || lease.state == ItemOwnerLeaseState.EXPIRED)
        check(session.isCurrent() && MinecraftInventoryCoordination.ownsDetached(lease))
        val repair = plan ?: LiveRepairPlan(images, session.read()).also { plan = it }
        val owner = owners[index]
        val request = pending
        if (request == null) {
            pending = (if (saving) session.saveAndReadBack(owner) else session.readSaved(owner)).toCompletableFuture()
            return false
        }
        if (!request.isDone) return false
        val snapshot = request.join()
        if (saving) check(snapshot.slots == images.expected.slots.filterKeys { it.owner == owner })
        else repair.observe(owner, snapshot)
        pending = null
        if (++index < owners.size) return false
        if (saving) return true
        session.validateEquipmentTarget(images.expected)
        repair.finish(lease, session::read, session::write)
        saving = true
        index = 0
        return false
    }

    override fun close() = session.close()
}
