package com.bareminimumstudios.guardian

import com.bareminimumstudios.guardian.checkpoint.InventoryCheckpointLimits
import com.bareminimumstudios.guardian.checkpoint.InventoryCheckpointService
import com.bareminimumstudios.guardian.export.HistoryExportService
import com.bareminimumstudios.guardian.platform.minecraft.ActivitySpy
import com.bareminimumstudios.guardian.platform.minecraft.CheckpointStartupRecovery
import com.bareminimumstudios.guardian.storage.jdbc.SqliteStorageBackend
import com.bareminimumstudios.guardian.domain.PlayerActivityKind
import com.bareminimumstudios.guardian.logging.PipelineState
import com.bareminimumstudios.guardian.storage.jdbc.HistoryReporting
import com.bareminimumstudios.guardian.storage.jdbc.DatabaseMaintenance
import com.bareminimumstudios.guardian.storage.jdbc.MaintenancePolicy
import com.bareminimumstudios.guardian.storage.jdbc.RetentionRule
import com.bareminimumstudios.guardian.storage.jdbc.SqliteMaintenance
import com.bareminimumstudios.guardian.storage.purge.PurgeKind
import com.bareminimumstudios.guardian.platform.minecraft.BlockMovementCapture
import com.bareminimumstudios.guardian.platform.minecraft.EntityHistoryCapture
import com.bareminimumstudios.guardian.platform.minecraft.EnvironmentHistoryCapture
import com.bareminimumstudios.guardian.platform.minecraft.FluidHistoryCapture
import com.bareminimumstudios.guardian.platform.minecraft.HopperTransferCapture
import com.bareminimumstudios.guardian.platform.minecraft.ItemFrameHistoryCapture
import com.bareminimumstudios.guardian.platform.minecraft.LecternHistoryCapture
import com.bareminimumstudios.guardian.platform.minecraft.MinecraftInventoryCoordination
import com.bareminimumstudios.guardian.platform.minecraft.MinecraftItemOperations
import com.bareminimumstudios.guardian.platform.minecraft.OpacStructureProtection
import com.bareminimumstudios.guardian.platform.minecraft.PlayerContainerCapture
import com.bareminimumstudios.guardian.platform.minecraft.SignHistoryCapture
import com.bareminimumstudios.guardian.purge.AuditPurgeService
import com.bareminimumstudios.guardian.rollback.ContainerRollbackPreviewService
import com.bareminimumstudios.guardian.rollback.ItemOwnerCoordination
import com.bareminimumstudios.guardian.rollback.ItemRecoveryService
import com.bareminimumstudios.guardian.rollback.ItemRollbackJournal
import com.bareminimumstudios.guardian.rollback.ItemRollbackStartupGuard
import com.bareminimumstudios.guardian.rollback.ItemRollbackStartupRefused
import com.bareminimumstudios.guardian.rollback.OnlineItemRollbackService
import com.bareminimumstudios.guardian.storage.StorageShutdown
import java.util.concurrent.CompletionStage
import java.util.concurrent.TimeUnit
import org.slf4j.LoggerFactory
import com.bareminimumstudios.guardian.config.GuardianConfig
import com.bareminimumstudios.guardian.logging.BufferedLogPipeline
import com.bareminimumstudios.guardian.logging.bulk.BulkAuditDispatcher
import com.bareminimumstudios.guardian.integration.api.GuardianIntegrationApi
import com.bareminimumstudios.guardian.lookup.BlockHistoryService
import com.bareminimumstudios.guardian.permission.PermissionService
import com.bareminimumstudios.guardian.rollback.BlockRollbackService
import com.bareminimumstudios.guardian.storage.QueryableStorageBackend
import com.bareminimumstudios.guardian.storage.StorageBackendFactory
import java.nio.file.Path
import net.minecraft.server.MinecraftServer
import java.time.Duration

class GuardianRuntime(
    private val config: GuardianConfig,
    val permissions: PermissionService,
    private val storageRoot: Path
) {
    private var storage: QueryableStorageBackend? = null
    private var pipeline: BufferedLogPipeline? = null
    private var history: BlockHistoryService? = null
    private var bulk: BulkAuditDispatcher? = null
    private var rollback: BlockRollbackService? = null
    private var export: HistoryExportService? = null
    private var maintenance: DatabaseMaintenance? = null
    private var reporting: HistoryReporting? = null
    fun database(action: String): String {
        val reply = maintenance?.request(action) ?: return "Database maintenance requires a running SQLite backend."
        return if (action == "health") reply + " | " + (reporting?.status() ?: "Reporting off") else reply
    }

    private fun createMaintenance(db: SqliteStorageBackend): DatabaseMaintenance {
        val settings = config.maintenance
        val days = settings.retention
        val rules = listOf(
            RetentionRule(PurgeKind.BLOCK, days.blocks.get()),
            RetentionRule(PurgeKind.CONTAINER, days.transactions.get()),
            RetentionRule(PurgeKind.ACTIVITY, days.chat.get(), PlayerActivityKind.CHAT),
            RetentionRule(PurgeKind.ACTIVITY, days.whispers.get(), PlayerActivityKind.WHISPER),
            RetentionRule(PurgeKind.ACTIVITY, days.commands.get(), PlayerActivityKind.COMMAND),
            RetentionRule(PurgeKind.ACTIVITY, days.sessions.get(), PlayerActivityKind.LOGIN),
            RetentionRule(PurgeKind.ACTIVITY, days.sessions.get(), PlayerActivityKind.LOGOUT),
            RetentionRule(PurgeKind.ENTITY, days.entities.get()),
            RetentionRule(PurgeKind.FLUID, days.fluids.get())
        )
        return DatabaseMaintenance(SqliteMaintenance(db), MaintenancePolicy(
            rules, settings.enabled.get(), settings.intervalHours.get(), settings.batchSize.get(),
            settings.maxBatches.get(), settings.pauseBetweenBatchesMs.get(), settings.pauseWhenServerLagging.get(),
            settings.monitoring.get(), settings.warningGiB.get()
        ))
    }

    private var purge: AuditPurgeService? = null
    private var itemPreview: ContainerRollbackPreviewService? = null

    private var inventoryCoordination: ItemOwnerCoordination? = null

    private var itemOperations: MinecraftItemOperations? = null
    private var managedRetentions = false

    private var shutdown: StorageShutdown? = null
    private var shutdownDrains: List<CompletionStage<Void>>? = null
    private var shutdownClean = true

    private var checkpoints: InventoryCheckpointService? = null

    private var onlineItems: OnlineItemRollbackService? = null

    private var itemRecovery: ItemRecoveryService? = null

    fun start(server: MinecraftServer) {
        OpacStructureProtection.prepare(config.structureClaims)
        if (!config.general.enabled.get()) return

        check(storage == null && shutdownDrains == null) { "Prior runtime shutdown is not complete" }
        shutdown = null
        val queueCapacity = config.performance.queueCapacity.get()
        val configuredBatch = config.performance.batchSize.get()
        val batchSize = configuredBatch.coerceAtMost(queueCapacity)
        val selectedStorage = StorageBackendFactory.create(config.storage, storageRoot)

        val selectedPipeline = try { BufferedLogPipeline(
            storage = selectedStorage,
            queueCapacity = queueCapacity,
            batchSize = batchSize,
            flushIntervalMillis = config.performance.flushIntervalMillis.get().toLong(),
            closeStorageOnStop = false
        ).also { it.start {
            (selectedStorage as? ItemRollbackJournal)?.let {
                val log = LoggerFactory.getLogger("Guardian/Storage")
                log.info("Checking interrupted inventory operations")
                if (it is SqliteStorageBackend) CheckpointStartupRecovery.tryFinish(server, storageRoot, it)
                ItemRollbackStartupGuard.verify(it)
                log.info("Inventory startup checks passed")
            }
        } } } catch (refusal: ItemRollbackStartupRefused) {
            // Fabric starts Guardian before vanilla world setup. Request a normal stop after setup
            // instead of throwing through the early lifecycle hook into incomplete world teardown.
            LoggerFactory.getLogger("Guardian").error(refusal.message)
            server.halt(false)
            return
        }

        val selectedBulk = BulkAuditDispatcher(
            pipeline = selectedPipeline,
            maxPendingOperations = config.integrations.worldEditMaxPendingOperations.get(),
            maxEntriesPerOperation = config.integrations.worldEditMaxChangesPerOperation.get()
        ).also { it.start() }
        val selectedHistory = BlockHistoryService(selectedStorage, server)
        storage = selectedStorage
        pipeline = selectedPipeline
        bulk = selectedBulk
        history = selectedHistory
        export = HistoryExportService(selectedHistory,permissions,storageRoot)
        rollback = BlockRollbackService(server, selectedHistory, config, permissions)
        reporting = (selectedStorage as? SqliteStorageBackend)?.let { HistoryReporting.start(it) }
        maintenance = (selectedStorage as? SqliteStorageBackend)?.let(::createMaintenance)
        purge = AuditPurgeService(selectedHistory,permissions) {
            maintenance?.writing()==true ||
            rollback?.isBusy()==true || itemPreview?.isBusy()==true || itemRecovery?.isBusy()==true || onlineItems?.isBusy()==true || inventoryCoordination?.hasReservations()==true
        }
        rollback?.installMaintenanceGate { purge?.isBusy()==true || maintenance?.writing()==true || onlineItems?.isBusy()==true }
        itemPreview = ContainerRollbackPreviewService(server,selectedHistory,selectedPipeline,permissions) { itemRecovery?.isBusy()==true || purge?.isBusy()==true || maintenance?.writing()==true || onlineItems?.isBusy()==true }
        itemRecovery = ItemRecoveryService(server,selectedHistory,selectedPipeline,permissions) { itemPreview?.isBusy()==true || purge?.isBusy()==true || maintenance?.writing()==true || onlineItems?.blocksObservation()==true }
        inventoryCoordination = MinecraftInventoryCoordination.install(server)
        itemOperations = (selectedStorage as? ItemRollbackJournal)?.let { journal ->
            MinecraftItemOperations(server, checkNotNull(inventoryCoordination), journal) {
                itemPreview?.isBusy() == true || itemRecovery?.isBusy() == true || purge?.isBusy()==true || maintenance?.writing()==true
            }
        }
        itemOperations?.let { MinecraftInventoryCoordination.attachOperations(server,it) }
        onlineItems = itemOperations?.let { operations ->
            OnlineItemRollbackService(server,selectedHistory,selectedPipeline,permissions,operations) {
                itemPreview?.isBusy()==true || itemRecovery?.isBusy()==true || purge?.isBusy()==true || maintenance?.writing()==true || rollback?.isBusy()==true
            }
        }
        checkpoints = InventoryCheckpointService(
            server,selectedHistory,permissions,config.inventoryBackups.automatic.get(),config.inventoryBackups.intervalSeconds.get(),
            InventoryCheckpointLimits(config.inventoryBackups.perPlayer.get(),config.inventoryBackups.total.get(),config.inventoryBackups.maxMiB.get().toLong()*1024*1024),
            { config.general.enabled.get() && config.logging.enabled.get() },
            { onlineItems?.isBusy()==true || itemPreview?.isBusy()==true || itemRecovery?.isBusy()==true || purge?.isBusy()==true || maintenance?.writing()==true || rollback?.isBusy()==true || inventoryCoordination?.hasReservations()==true }
        )
        FluidHistoryCapture.install({ pipeline }, { config })
        EnvironmentHistoryCapture.install({ pipeline }, { config })
        SignHistoryCapture.install({ pipeline }, { config })
        LecternHistoryCapture.install({ pipeline }, { config })
        BlockMovementCapture.install({ pipeline }, { config })
        ItemFrameHistoryCapture.install({ pipeline }, { config })
        EntityHistoryCapture.install({ pipeline }, { config })
        ActivitySpy.install(server,config,permissions)
        GuardianIntegrationApi.attach(config, selectedBulk)
        PlayerContainerCapture.install({ pipeline }, {
            config.general.enabled.get() && config.logging.enabled.get() && config.logging.containerTransactions.get()
        })
        HopperTransferCapture.install({ pipeline }, {
            config.general.enabled.get() && config.logging.enabled.get() && config.logging.containerTransactions.get() && config.logging.automatedContainerTransfers.get()
        })

    }

    /** Optional integrations need other mods and all world registries to be ready. */
    fun serverStarted(server: MinecraftServer) {
        OpacStructureProtection.start(server,config.structureClaims,permissions)
    }

    fun stop(): Boolean {
        if (shutdownDrains != null) return finishShutdown()
        OpacStructureProtection.stop()
        FluidHistoryCapture.install({ null }, { null })
        EnvironmentHistoryCapture.install({ null }, { null })
        SignHistoryCapture.install({ null }, { null })
        LecternHistoryCapture.install({ null }, { null })
        BlockMovementCapture.install({ null }, { null })
        ItemFrameHistoryCapture.install({ null }, { null })
        EntityHistoryCapture.install({ null }, { null })
        ActivitySpy.clear()
        export?.stop()
        export=null
        reporting?.close()
        reporting = null
        val maintenanceDrain = maintenance?.stop()
        maintenance = null
        purge?.stop()
        checkpoints?.stop()
        checkpoints=null
        onlineItems?.stop()
        val itemDrain = itemOperations?.stopAndDrain()
        managedRetentions = itemOperations?.ownsAllRetentions() == true
        val diskDrain = MinecraftInventoryCoordination.beginShutdown(inventoryCoordination)
        PlayerContainerCapture.install({ null }, { false })
        HopperTransferCapture.install({ null }, { false })
        itemRecovery?.stop()
        itemRecovery=null
        itemPreview?.stop()
        itemPreview = null
        rollback?.stop()
        rollback = null
        GuardianIntegrationApi.detach()
        val bulkClean = bulk?.stopGracefully(Duration.ofSeconds(15)) ?: true
        bulk = null
        val activeHistory = history
        activeHistory?.stopAndAwait()
        history = null
        purge = null

        val active = pipeline
        val pipelineClean = active?.stopGracefully(Duration.ofSeconds(15)) ?: true
        pipeline = null
        shutdownClean = bulkClean && pipelineClean
        shutdownDrains = listOfNotNull(maintenanceDrain, itemDrain, diskDrain, activeHistory?.drained, active?.drained)
        return finishShutdown()
    }

    /** Stop timeouts never grant authority to close a backend with active work. */
    private fun finishShutdown(): Boolean {
        if(inventoryCoordination?.hasJournalRetention() == true && !managedRetentions) return false
        val backend = storage
        if(shutdown == null && backend != null) {
            shutdown = StorageShutdown(checkNotNull(shutdownDrains)) {backend.close()}
        }
        try {shutdown?.closed?.toCompletableFuture()?.get(5L,TimeUnit.SECONDS)}
        catch(_: Exception){return false}
        if(!MinecraftInventoryCoordination.tryUninstall(inventoryCoordination)) return false
        onlineItems = null
        itemOperations = null
        inventoryCoordination = null
        storage = null
        shutdownDrains = null
        return shutdownClean
    }

    /** Both loaders use the same tick order and item lifecycle. */
    fun tick() {
        OpacStructureProtection.tick()
        BlockMovementCapture.tick()
        export?.tick()
        purge?.tick()
        rollback?.tick()
        itemPreview?.tick()
        itemRecovery?.tick()
        itemOperations?.tick()
        onlineItems?.tick()
        checkpoints?.tick()
        maintenance?.let { service ->
            val metrics = pipeline?.metrics()
            service.tick(
                busy = purge?.isBusy() == true || rollback?.isBusy() == true || onlineItems?.isBusy() == true ||
                    itemPreview?.isBusy() == true || itemRecovery?.isBusy() == true ||
                    inventoryCoordination?.hasReservations() == true || !config.general.enabled.get(),
                backlog = metrics == null || metrics.state != PipelineState.RUNNING || metrics.queued > 32 || metrics.writeFailures > 0
            )
        }
    }

    internal fun checkpoints() = checkpoints
    internal fun onlineItems() = onlineItems
    internal fun itemOperations() = itemOperations
    fun inventoryCoordination() = inventoryCoordination
    fun pipeline(): BufferedLogPipeline? = pipeline
    fun storage(): QueryableStorageBackend? = storage
    fun history(): BlockHistoryService? = history
    fun bulk(): BulkAuditDispatcher? = bulk
    fun rollback(): BlockRollbackService? = rollback
    fun export() = export
    fun purge() = purge
    fun itemRecovery() = itemRecovery
    fun itemRollbackPreview() = itemPreview
}
