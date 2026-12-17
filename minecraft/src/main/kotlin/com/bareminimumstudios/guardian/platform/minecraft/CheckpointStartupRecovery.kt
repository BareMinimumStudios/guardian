package com.bareminimumstudios.guardian.platform.minecraft

import com.bareminimumstudios.guardian.domain.ItemSlotOwner
import com.bareminimumstudios.guardian.rollback.ItemRollbackStartupRefused
import com.bareminimumstudios.guardian.rollback.ItemRecoveryPurpose
import com.bareminimumstudios.guardian.rollback.ItemRollbackPhase
import com.bareminimumstudios.guardian.storage.jdbc.SqliteStorageBackend
import net.minecraft.core.HolderLookup
import net.minecraft.server.MinecraftServer
import net.minecraft.util.DirectoryLock
import net.minecraft.world.level.storage.LevelResource
import org.slf4j.LoggerFactory
import java.nio.file.Files
import java.nio.file.Path

interface RecoveryWorldLock {
    fun guardianRecoveryWorldLock(): DirectoryLock
}

/** Before the writer and player logins. Never install a repair or replay a setter here. */
internal object CheckpointStartupRecovery {
    private val logger = LoggerFactory.getLogger("Guardian/CheckpointRecovery")

    fun tryFinish(server: MinecraftServer, root: Path, db: SqliteStorageBackend) {
        if (!server.isDedicatedServer || !server.isSameThread) return
        val pending = db.unfinishedItemRollbacks(2).singleOrNull() ?: return
        val id = pending.operationId
        var target = "operation $id"
        try {
            val record = db.itemRollback(id) ?: return
            if (record.purpose != ItemRecoveryPurpose.CHECKPOINT_RESTORE) return
            val checkpoint = checkNotNull(db.inventoryCheckpoint(checkNotNull(record.checkpointOf)))
            target = "${checkpoint.playerName} (${checkpoint.playerId}), operation $id"
            val lock = (server as RecoveryWorldLock).guardianRecoveryWorldLock()
            finish(db, server.getWorldPath(LevelResource.ROOT), server.getWorldPath(LevelResource.PLAYER_DATA_DIR),
                root, lock, server.registryAccess())
            logger.info("Verified {} and completed its receipt without rewriting inventory files.", target)
        } catch (failure: Exception) {
            if (db.unfinishedItemRollbacks(1).isEmpty()) {
                throw ItemRollbackStartupRefused("Receipt verification failed for $target")
            }
            logger.warn("Cannot verify {} during startup. {}", target, failure.message)
        }
    }

    internal fun finish(db: SqliteStorageBackend, world: Path, folder: Path, root: Path, lock: DirectoryLock,
                        registries: HolderLookup.Provider) {
        val pending = checkNotNull(db.unfinishedItemRollbacks(2).singleOrNull())
        val id = pending.operationId
        val engine = ItemMaintenanceRecovery.Engine(world, root.resolve("item-recovery"), db, lock)
        val receipt = engine.receipt(id)
        val images = receipt.images
        val record = images.record
        require(!receipt.acknowledged && record.purpose == ItemRecoveryPurpose.CHECKPOINT_RESTORE)
        require(record.phase == ItemRollbackPhase.RECOVERY_REQUIRED || record.phase == ItemRollbackPhase.COMPLETED) {
            "Phase ${record.phase} requires manual review"
        }
        val checkpoint = checkNotNull(db.inventoryCheckpoint(checkNotNull(record.checkpointOf)))
        val expected = images.expected
        require(expected.slots == checkpoint.fullInventory.slots) { "Protected target differs from checkpoint" }
        val owner = expected.slots.keys.map { it.owner }.distinct().single() as ItemSlotOwner.PlayerInventory
        val layout = owner.layout
        require(owner.playerId == checkpoint.playerId && expected.slots.keys.map { it.index }.toSet() ==
            (0 until (layout?.slotCount ?: 41)).toSet()) { "Player identity or slot layout differs" }
        require(!Files.isSymbolicLink(folder) && folder.toRealPath().startsWith(world.toRealPath())) { "Unsafe player directory" }
        val documents = MinecraftSavedPlayerReader.readEquipmentFiles(folder, owner.playerId,
            layout != null && "cosmeticarmorreworked" in layout.providers).orElseThrow {
            IllegalStateException("Saved player file missing")
        }
        val saved = if (layout == null) {
            MinecraftSavedPlayerDecoder.decode(documents.player, owner, expected.slots.keys, registries)
        } else {
            MinecraftEquipmentSavedReadback.verify(documents, owner, expected, registries)
        }
        val mismatch = expected.slots.keys.firstOrNull { saved.slots[it] != expected.slots[it] }
        require(saved.slots == expected.slots) { "Saved inventory differs at slot ${mismatch?.index}" }
        // Also reject unknown raw fields that Minecraft's item codec might silently ignore.
        if (layout == null) MaintenanceInventoryNbt.repair(documents.player.copy(), owner, images)
        else MaintenanceInventoryNbt.repairEquipmentNormalPart(documents.player.copy(), owner, images)
        check(lock.isValid && db.unfinishedItemRollbacks(2).singleOrNull() == pending &&
            db.acknowledgeItemRollback(record, images, saved)) { "Protected journal acknowledgment refused" }
        val confirmed = engine.receipt(id)
        check(confirmed.acknowledged && confirmed.images.record.phase == ItemRollbackPhase.COMPLETED &&
            confirmed.images.expected.slots == saved.slots) { "Final durable receipt differs" }
    }
}
