package com.bareminimumstudios.guardian.rollback

import com.bareminimumstudios.guardian.domain.ItemSlotOwner
import com.bareminimumstudios.guardian.domain.ResourceId
import java.util.Collections
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.CompletableFuture

enum class ItemOwnerLeaseState { ACTIVE, RELEASED, INVALIDATED, EXPIRED, STOPPED }

/** Reservations only. Platform mutation hooks and identity checks must establish gameplay exclusion. */
class ItemOwnerCoordination(private val clock: () -> Long = System::nanoTime) {
    private val thread = Thread.currentThread()
    private val operations = linkedMapOf<UUID, Lease>()
    private val reserved = mutableMapOf<ItemSlotOwner, Lease>()
    private var stopped = false

    fun acquire(operationId: UUID, owners: Collection<ItemSlotOwner>): Lease? {
        checkThread()
        reapExpired()
        if (stopped || operations.size >= 32 || operationId in operations) return null
        if (owners.isEmpty() || owners.size > 32) return null
        val copy = owners.toSet()
        if (copy.size != owners.size || copy.any { !persistent(it) || key(it) in reserved } || copy.map(::key).distinct().size != copy.size) return null
        return Lease(operationId, Collections.unmodifiableSet(copy), clock()).also { lease ->
            operations[operationId] = lease
            copy.forEach { reserved[key(it)] = lease }
        }
    }

    fun isRunning(): Boolean {
        checkThread()
        return !stopped
    }

    fun hasReservations(): Boolean {
        checkThread()
        reapExpired()
        return operations.isNotEmpty()
    }

    /** Pending journal protection, including revoked leases still retained through drain. */
    fun hasJournalRetention(): Boolean {
        checkThread()
        reapExpired()
        return operations.values.any { it.retainedUntil != null }
    }

    /** Exact lease identity prevents an unrelated host from authorizing backend closure. */
    fun hasUnmanagedJournalRetention(managed: Set<Lease>): Boolean {
        checkThread()
        reapExpired()
        return operations.values.any { it.retainedUntil != null && it !in managed }
    }

    fun allowsMutation(owner: ItemSlotOwner, permit: Lease? = null): Boolean {
        checkThread()
        reapExpired()
        if (stopped) return false
        // A supplied stale/foreign permit must never become ordinary uncoordinated access.
        if (permit != null && (operations[permit.operationId] !== permit || permit.currentState != ItemOwnerLeaseState.ACTIVE || !ownsAlias(permit,owner))) return false
        val holder = reserved[key(owner)] ?: return permit == null
        return holder === permit
    }

    fun invalidate(owner: ItemSlotOwner) {
        checkThread()
        reapExpired()
        reserved[key(owner)]?.let { finish(it, ItemOwnerLeaseState.INVALIDATED) }
    }

    fun invalidateBlockChunk(dimension: ResourceId, chunkX: Int, chunkZ: Int) {
        checkThread()
        reapExpired()
        operations.values.filter { lease -> lease.owners.any { owner ->
            owner is ItemSlotOwner.BlockContainer && owner.dimension == dimension &&
                owner.position.x shr 4 == chunkX && owner.position.z shr 4 == chunkZ
        } }.forEach { finish(it, ItemOwnerLeaseState.INVALIDATED) }
    }

    fun invalidateAll() {
        checkThread()
        reapExpired()
        operations.values.toList().forEach { finish(it, ItemOwnerLeaseState.INVALIDATED) }
    }

    fun stop() {
        checkThread()
        if (stopped) return
        stopped = true
        operations.values.toList().forEach { finish(it, ItemOwnerLeaseState.STOPPED) }
    }

    inner class Lease internal constructor(
        val operationId: UUID,
        val owners: Set<ItemSlotOwner>,
        started: Long
    ) : AutoCloseable {
        internal var started = started
            private set
        internal var currentState = ItemOwnerLeaseState.ACTIVE
        internal var legacyDrainWorker: ItemRollbackJournalWorker? = null
        internal var retainedUntil: CompletableFuture<Void>? = null
        val state: ItemOwnerLeaseState
            get() {
                checkThread()
                reapExpired()
                return currentState
            }

        fun isCurrent(expectedOwners: Set<ItemSlotOwner>): Boolean {
            checkThread()
            reapExpired()
            return !stopped && currentState == ItemOwnerLeaseState.ACTIVE &&
                operations[operationId] === this && owners == expectedOwners &&
                owners.all { reserved[key(it)] === this }
        }

        /** One synchronous repair section. Never release the reservation or revive an invalidated owner. */
        internal fun withRepairPermit(action: () -> Unit) {
            check(isRetained(owners) && legacyDrainWorker == null)
            check(currentState == ItemOwnerLeaseState.RELEASED || currentState == ItemOwnerLeaseState.EXPIRED)
            currentState = ItemOwnerLeaseState.ACTIVE
            started = clock()
            try {
                action()
                check(isCurrent(owners))
            } finally {
                close()
            }
        }

        /** Read-only authority for owners still held by this exact registry; never a write permit. */
        fun isRetained(expectedOwners: Set<ItemSlotOwner>): Boolean {
            checkThread()
            reapExpired()
            return !stopped && operations[operationId] === this && owners == expectedOwners &&
                retainedUntil?.isDone == false && owners.all { reserved[key(it)] === this }
        }

        /**
         * Retain this registry's owner entries until the worker closes and all journal results settle.
         * This prevents reuse after expiry/invalidation/close; it is not proof of mutation exclusion.
         * Register before submitting journal mutations. The host must close/drain the worker and poll
         * this registry on its owning thread; worker callbacks never modify owner entries directly.
         */
        fun retainUntilJournalDrained(worker: ItemRollbackJournalWorker) {
            checkThread()
            reapExpired()
            check(isCurrent(owners)) { "A current lease is required for journal retention" }
            check(retainedUntil == null) { "Journal retention is already registered" }
            check(!worker.isStopped) { "Journal retention must precede worker shutdown" }
            legacyDrainWorker = worker
            retainedUntil = worker.drained.toCompletableFuture()
        }

        /** Keep owners after worker drain until the trusted host reconciles the persistent outcome. */
        fun retainUntilJournalReconciled(worker: ItemRollbackJournalWorker): ItemJournalRetention {
            checkThread()
            reapExpired()
            check(isCurrent(owners)) { "A current lease is required for journal retention" }
            check(retainedUntil == null) { "Journal retention is already registered" }
            check(!worker.isStopped) { "Journal retention must precede worker shutdown" }
            return ItemJournalRetention(worker.drained.toCompletableFuture()).also { retainedUntil = it.barrier }
        }

        override fun close() {
            checkThread()
            reapExpired()
            if (currentState == ItemOwnerLeaseState.ACTIVE) finish(this, ItemOwnerLeaseState.RELEASED)
        }
    }

    private fun reapExpired() {
        if (operations.isEmpty()) return
        val now = clock()
        operations.values.toList().forEach { lease ->
            if (lease.retainedUntil?.isDone == true || lease.legacyDrainWorker?.isActuallyDrained == true) {
                lease.retainedUntil = null
                lease.legacyDrainWorker = null
                if (lease.currentState != ItemOwnerLeaseState.ACTIVE) detach(lease)
            }
            if (lease.currentState == ItemOwnerLeaseState.ACTIVE && now - lease.started >= TimeUnit.SECONDS.toNanos(10))
                finish(lease, ItemOwnerLeaseState.EXPIRED)
        }
    }

    private fun finish(lease: Lease, state: ItemOwnerLeaseState) {
        if (operations[lease.operationId] !== lease) return
        lease.currentState = state
        if (lease.retainedUntil?.isDone != false) detach(lease)
    }

    private fun detach(lease: Lease) {
        if (operations[lease.operationId] !== lease) return
        operations.remove(lease.operationId)
        lease.owners.forEach { if (reserved[key(it)] === lease) reserved.remove(key(it)) }
        lease.retainedUntil = null
        lease.legacyDrainWorker = null
    }

    // Expanded equipment storage and ordinary player inventory actions share one reservation.
    private fun key(owner:ItemSlotOwner):ItemSlotOwner = if(owner is ItemSlotOwner.PlayerInventory && owner.layout!=null) ItemSlotOwner.PlayerInventory(owner.playerId) else owner
    private fun ownsAlias(lease:Lease,owner:ItemSlotOwner):Boolean = owner in lease.owners ||
        owner is ItemSlotOwner.PlayerInventory && owner.layout==null && lease.owners.any { it is ItemSlotOwner.PlayerInventory && it.playerId==owner.playerId }

    private fun persistent(owner: ItemSlotOwner) =
        owner is ItemSlotOwner.BlockContainer || owner is ItemSlotOwner.PlayerInventory

    private fun checkThread() = check(Thread.currentThread() === thread) {
        "Inventory coordination must use its owning thread"
    }
}
