package com.bareminimumstudios.guardian.storage.jdbc

import com.bareminimumstudios.guardian.checkpoint.CheckpointRequester
import com.bareminimumstudios.guardian.checkpoint.InventoryCheckpoint
import com.bareminimumstudios.guardian.checkpoint.InventoryCheckpointLimits
import com.bareminimumstudios.guardian.checkpoint.InventoryCheckpointStore
import com.bareminimumstudios.guardian.rollback.ItemRecoveryPurpose
import com.bareminimumstudios.guardian.rollback.ItemRollbackImages
import com.bareminimumstudios.guardian.rollback.ItemRollbackPhase
import com.bareminimumstudios.guardian.rollback.ItemRollbackProtectionJournal
import com.bareminimumstudios.guardian.rollback.ItemRollbackRecord
import com.bareminimumstudios.guardian.storage.codec.ItemFrameSnapshotCodec
import com.bareminimumstudios.guardian.storage.purge.AuditPurgePlan
import com.bareminimumstudios.guardian.storage.purge.PurgeScope
import com.bareminimumstudios.guardian.storage.query.EntityLookupQuery
import com.bareminimumstudios.guardian.storage.query.FluidLookupQuery
import com.bareminimumstudios.guardian.storage.query.PlayerActivityQuery
import java.sql.Statement
import java.sql.Types
import com.bareminimumstudios.guardian.domain.ActionType
import com.bareminimumstudios.guardian.domain.BinaryPayload
import com.bareminimumstudios.guardian.domain.BlockChangeSnapshot
import com.bareminimumstudios.guardian.domain.BlockMovementPhase
import com.bareminimumstudios.guardian.domain.BlockPosition
import com.bareminimumstudios.guardian.domain.BlockStateSnapshot
import com.bareminimumstudios.guardian.domain.ChangeCause
import com.bareminimumstudios.guardian.domain.LogEntry
import com.bareminimumstudios.guardian.domain.ResourceId
import com.bareminimumstudios.guardian.storage.QueryableStorageBackend
import com.bareminimumstudios.guardian.storage.StorageHealth
import com.bareminimumstudios.guardian.storage.codec.BlockPropertiesCodec
import com.bareminimumstudios.guardian.storage.query.BlockLookupQuery
import com.bareminimumstudios.guardian.storage.query.BlockRollbackState
import com.bareminimumstudios.guardian.storage.query.StoredBlockChange
import org.slf4j.LoggerFactory
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.sql.Connection
import java.sql.SQLException
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.ResultSet
import com.bareminimumstudios.guardian.domain.*
import com.bareminimumstudios.guardian.storage.codec.ContainerChangesCodec
import com.bareminimumstudios.guardian.storage.query.ContainerLookupQuery
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

abstract class JdbcStorageBackend(
    final override val id: String,
    private val path: Path,
    private val jdbcUrl: (Path) -> String,
    private val driverClassName: String
) : QueryableStorageBackend, ItemRollbackProtectionJournal, InventoryCheckpointStore {
    private val lock = ReentrantLock()
    internal val databasePath get() = path
    @Volatile var storageFault: String? = null
        private set

    internal fun observeFailure(error: Throwable) {
        if (id != "sqlite") return
        val code = generateSequence(error) { it.cause }.take(8).filterIsInstance<SQLException>()
            .map { it.errorCode and 255 }.firstOrNull { it in setOf(11, 26, 10, 13, 8, 14) } ?: return
        val detail = when (code) {
            11 -> "SQLite reported corruption"
            26 -> "Invalid SQLite database format"
            13 -> "Storage full"
            8 -> "Storage read-only"
            else -> "Storage I/O or open error"
        }
        markFault("$detail (SQLite code $code)")
    }

    internal fun markFault(detail: String) {
        if (storageFault == null) {
            storageFault = detail
            LoggerFactory.getLogger("Guardian/Storage").error("{}. Automatic deletion suspended. Preserve the database and investigate.", detail)
        }
    }

    private inline fun <T> guarded(action: () -> T): T = lock.withLock {
        try { action() } catch (error: Exception) {
            observeFailure(error)
            throw error
        }
    }

    internal fun <T> whenIdle(action: (Connection) -> T): T? {
        if (!lock.tryLock()) return null
        try { return guarded { action(requireConnection()) } }
        finally { lock.unlock() }
    }
    private var connection: Connection? = null
    private var fileLockChannel: FileChannel? = null
    private var databaseFileLock: FileLock? = null
    private var storageHealth = StorageHealth(id, 0)

    private val allocator = SequenceAllocator()
    private val worldMappings = MappingRegistry("ex_world_map", "world", "world", allocator)
    private val resourceMappings = MappingRegistry("ex_resource_map", "resource", "resource", allocator)
    private val blockDataMappings = MappingRegistry("ex_blockdata_map", "data", "blockdata", allocator)
    private val actorCodec = ActorDatabaseCodec(allocator)

    override fun open() = guarded {
        val log = LoggerFactory.getLogger("Guardian/Storage")
        val start = System.nanoTime()
        fun elapsed() = (System.nanoTime() - start) / 1_000_000
        log.info("Opening {} database {} ({} MiB)", id, path.fileName,
            if (Files.isRegularFile(path)) Files.size(path) / 1048576 else 0)
        check(connection == null) { "Storage backend $id is already open" }
        try {
            Class.forName(driverClassName)
        } catch (missing: ClassNotFoundException) {
            throw IllegalStateException(
                "Guardian $id JDBC driver ($driverClassName) is unavailable. " +
                    "Standard builds bundle SQLite only; DuckDB needs a DuckDB-enabled build or a separately supplied runtime driver. " +
                    "No database fallback or conversion was selected.", missing
            )
        }
        path.parent?.let(Files::createDirectories)
        acquireDatabaseFileLock()
        val opened = try {
            DriverManager.getConnection(jdbcUrl(path))
        } catch (t: Throwable) {
            releaseDatabaseFileLock()
            throw t
        }
        try {
            log.info("Database connection established in {} ms. Configuring storage.", elapsed())
            configureConnection(opened)
            log.info("Checking database schema at {} ms", elapsed())
            val schemaVersion = SchemaMigrator().migrate(opened)
            val existingFormat = readMeta(opened, META_STORAGE_FORMAT)
            require(existingFormat == null || existingFormat == STORAGE_FORMAT) {
                "Database uses unsupported storage format '$existingFormat'"
            }
            val previousClean = readMeta(opened, META_CLEAN_SHUTDOWN)?.toBooleanStrictOrNull() ?: true
            val persistedCodec = readMeta(opened, META_BLOCK_PROPERTIES_CODEC)?.toIntOrNull()
            require(persistedCodec == null || persistedCodec == BlockPropertiesCodec.VERSION) {
                "Unsupported block-properties codec version $persistedCodec; this build supports ${BlockPropertiesCodec.VERSION}"
            }
            log.info("Schema {} ready at {} ms. Previous clean shutdown = {}", schemaVersion, elapsed(), previousClean)
            val integrity = if (!previousClean || (id == "sqlite" && System.getProperty("guardian.sqliteCheck") == "full")) runIntegrityCheck(opened) else IntegrityResult(false, true)
            check(integrity.passed) { "Storage integrity check failed for $path" }
            writeMeta(opened, META_CLEAN_SHUTDOWN, "false")
            writeMeta(opened, META_SCHEMA_VERSION, schemaVersion.toString())
            writeMeta(opened, META_BLOCK_PROPERTIES_CODEC, BlockPropertiesCodec.VERSION.toString())
            writeMeta(opened, META_STORAGE_FORMAT, STORAGE_FORMAT)
            storageHealth = StorageHealth(
                backendId = id,
                schemaVersion = schemaVersion,
                uncleanShutdownDetected = !previousClean,
                integrityCheckPerformed = integrity.performed,
                integrityCheckPassed = integrity.passed
            )
            // An interrupted apply is never replayed automatically. Keep its persistent owner claims.
            opened.createStatement().use { it.executeUpdate("UPDATE ex_item_rollback SET phase = 'RECOVERY_REQUIRED' WHERE phase = 'APPLYING'") }
            connection = opened
            log.info("Database open completed in {} ms", elapsed())
        } catch (t: Throwable) {
            runCatching { opened.close() }
            releaseDatabaseFileLock()
            throw t
        }
    }

    override fun append(entries: List<LogEntry>): Unit = guarded {
        if (entries.isEmpty()) return@guarded
        val conn = requireConnection()
        require(entries.all { it is BlockChangeSnapshot || it is ContainerAuditEntry || it is PlayerActivity || it is EntityAuditEvent || it is FluidAuditEvent }) {
            "Unsupported audit entry"
        }

        val reservedRowIds = entries.filterIsInstance<BlockChangeSnapshot>().let { blocks -> if (blocks.isEmpty()) null else allocator.reserve(conn, "block", blocks.size).iterator() }
        conn.autoCommit = false
        try {
            writeEntries(conn, entries, reservedRowIds)
            conn.commit()
        } catch (t: Throwable) {
            conn.rollback()
            clearMappingCaches()
            throw t
        } finally {
            conn.autoCommit = true
        }
    }

    private fun writeEntries(conn: Connection, entries: List<LogEntry>, blockIds: LongIterator?) {
        val blockSql = BLOCK_INSERT_SQL.takeIf { blockIds != null }
        val entitySql = ENTITY_INSERT_SQL.takeIf { entries.any { it is EntityAuditEvent } }
        val fluidSql = FLUID_INSERT_SQL.takeIf { entries.any { it is FluidAuditEvent } }
        val activitySql = ACTIVITY_INSERT_SQL.takeIf { entries.any { it is PlayerActivity } }
        blockSql?.let(conn::prepareStatement).use { block ->
            entitySql?.let(conn::prepareStatement).use { entity ->
                fluidSql?.let(conn::prepareStatement).use { fluid ->
                    activitySql?.let(conn::prepareStatement).use { activity ->
                        for (entry in entries) {
                            when (entry) {
                                is BlockChangeSnapshot -> {
                                    val statement = checkNotNull(block)
                                    bindBlockChange(conn, statement, entry, checkNotNull(blockIds).nextLong())
                                    statement.addBatch()
                                }
                                is ContainerAuditEntry -> insertContainer(conn, entry.transaction)
                                is EntityAuditEvent -> insertEntity(conn, checkNotNull(entity), entry)
                                is FluidAuditEvent -> insertFluid(conn, checkNotNull(fluid), entry)
                                is PlayerActivity -> insertActivity(checkNotNull(activity), entry)
                            }
                        }
                        block?.executeBatch()
                    }
                }
            }
        }
    }

    private fun insertEntity(conn: Connection, statement: PreparedStatement, row: EntityAuditEvent) {
        val values = listOf(row.eventId.toString(), row.timestampEpochMillis, actorCodec.idFor(conn,row.actor), row.dimension.toString(), row.position.x, row.position.y, row.position.z, row.targetUuid.toString(), row.targetType.toString(), row.kind.name, row.beforeName, row.afterName, row.damageType?.toString(), row.parentUuid?.toString(), row.partnerUuid?.toString())
        values.forEachIndexed { index,value -> statement.setObject(index+1,value) }
        statement.setBytes(16,row.frameBefore?.let(ItemFrameSnapshotCodec::encode))
        statement.setBytes(17,row.frameAfter?.let(ItemFrameSnapshotCodec::encode))
        statement.executeUpdate()
    }

    override fun lookupEntities(query: EntityLookupQuery): List<EntityAuditEvent> = guarded {
        val conn = requireConnection()
        val params = mutableListOf<Any>()
        val where = mutableListOf("e.kind IN (${query.kinds.joinToString(",") { "?" }})")
        query.kinds.forEach { params.add(it.name) }
        val actors = HistorySearchSql.actors(query.search,"a.uuid","a.name","a.kind = 1")
        if (actors.clause.isNotEmpty()) { where.add(actors.clause.removePrefix(" AND ")); params.addAll(actors.values) }
        val resources = HistorySearchSql.resources(query.search) { count -> "e.target_type IN (${List(count) { "?" }.joinToString(",")})" }
        if (resources.clause.isNotEmpty()) { where.add(resources.clause.removePrefix(" AND ")); params.addAll(resources.values) }
        query.targetUuid?.let { where.add("e.target_uuid = ?"); params.add(it.toString()) }
        query.dimension?.let { where.add("e.dimension = ?"); params.add(it.toString()) }
        query.afterEpochMillis?.let { where.add("e.time >= ?"); params.add(it) }
        val center = query.position
        val bounds = query.bounds
        if (center != null || bounds != null) {
            val radius = (query.radius ?: 0).toLong()
            val coordinates = if (bounds != null) listOf(bounds.min.x,bounds.max.x,bounds.min.y,bounds.max.y,bounds.min.z,bounds.max.z).map(Int::toLong)
                else listOf(center!!.x.toLong()-radius,center.x.toLong()+radius,center.y.toLong()-radius,center.y.toLong()+radius,center.z.toLong()-radius,center.z.toLong()+radius)
            where.add("e.x BETWEEN ? AND ? AND e.y BETWEEN ? AND ? AND e.z BETWEEN ? AND ?"); params.addAll(coordinates)
        }
        val direction = if (query.oldestFirst) "ASC" else "DESC"
        params.add(query.limit); params.add(query.offset)
        conn.prepareStatement("SELECT e.* FROM ex_entity e LEFT JOIN ex_actor_map a ON a.id=e.actor WHERE ${where.joinToString(" AND ")} ORDER BY e.time $direction,e.event_uuid $direction LIMIT ? OFFSET ?").use { statement ->
            params.forEachIndexed { index,value -> statement.setObject(index+1,value) }
            statement.executeQuery().use { rows -> buildList {
                while(rows.next()) {
                    val actorId = rows.getLong("actor").let { if(rows.wasNull()) null else it }
                    add(EntityAuditEvent(UUID.fromString(rows.getString("event_uuid")),rows.getLong("time"),actorCodec.actorFor(conn,actorId),ResourceId.parse(rows.getString("dimension")),BlockPosition(rows.getInt("x"),rows.getInt("y"),rows.getInt("z")),UUID.fromString(rows.getString("target_uuid")),ResourceId.parse(rows.getString("target_type")),EntityAuditKind.valueOf(rows.getString("kind")),rows.getString("before_name"),rows.getString("after_name"),rows.getString("damage_type")?.let(ResourceId::parse),rows.getString("parent_uuid")?.let(UUID::fromString),rows.getString("partner_uuid")?.let(UUID::fromString),rows.getBytes(rows.findColumn("frame_before"))?.let(ItemFrameSnapshotCodec::decode),rows.getBytes(rows.findColumn("frame_after"))?.let(ItemFrameSnapshotCodec::decode)))
                }
            } }
        }
    }

    private fun insertFluid(conn: Connection, statement: PreparedStatement, row: FluidAuditEvent) {
        val values=listOf(row.eventId.toString(),row.timestampEpochMillis,actorCodec.idFor(conn,row.actor),row.dimension.toString(),row.position.x,row.position.y,row.position.z,row.kind.name,row.before.fluidId.toString(),if(row.before.source) 1 else 0,row.before.blockId.toString(),row.after.fluidId.toString(),if(row.after.source) 1 else 0,row.after.blockId.toString(),row.before.amount,row.after.amount)
        values.forEachIndexed { index,value -> statement.setObject(index+1,value) };statement.executeUpdate()
    }

    override fun lookupFluids(query: FluidLookupQuery): List<FluidAuditEvent> = guarded {
        val conn = requireConnection()
        val params = mutableListOf<Any>()
        val where = mutableListOf("e.kind IN (${query.kinds.joinToString(",") { "?" }})")
        query.kinds.forEach { params.add(it.name) }
        val actors = HistorySearchSql.actors(query.search,"a.uuid","a.name","a.kind = 1")
        if (actors.clause.isNotEmpty()) { where.add(actors.clause.removePrefix(" AND ")); params.addAll(actors.values) }
        val resources = HistorySearchSql.resources(query.search) { count -> List(count) { "? IN (e.before_fluid,e.after_fluid,e.before_block,e.after_block)" }.joinToString(" OR ",prefix="(",postfix=")") }
        if (resources.clause.isNotEmpty()) { where.add(resources.clause.removePrefix(" AND ")); params.addAll(resources.values) }
        query.dimension?.let { where.add("e.dimension = ?"); params.add(it.toString()) }
        query.afterEpochMillis?.let { where.add("e.time >= ?"); params.add(it) }
        val center = query.position
        val bounds = query.bounds
        if (center != null || bounds != null) {
            val radius = (query.radius ?: 0).toLong()
            val coordinates = if (bounds != null) listOf(bounds.min.x,bounds.max.x,bounds.min.y,bounds.max.y,bounds.min.z,bounds.max.z).map(Int::toLong)
                else listOf(center!!.x.toLong()-radius,center.x.toLong()+radius,center.y.toLong()-radius,center.y.toLong()+radius,center.z.toLong()-radius,center.z.toLong()+radius)
            where.add("e.x BETWEEN ? AND ? AND e.y BETWEEN ? AND ? AND e.z BETWEEN ? AND ?"); params.addAll(coordinates)
        }
        val direction = if (query.oldestFirst) "ASC" else "DESC"
        params.add(query.limit); params.add(query.offset)
        conn.prepareStatement("SELECT e.* FROM ex_fluid e LEFT JOIN ex_actor_map a ON a.id=e.actor WHERE ${where.joinToString(" AND ")} ORDER BY e.time $direction,e.event_uuid $direction LIMIT ? OFFSET ?").use { statement ->
            params.forEachIndexed { index,value -> statement.setObject(index+1,value) }
            statement.executeQuery().use { rows -> buildList {
                while(rows.next()) {
                    val actorId = rows.getLong("actor").let { if(rows.wasNull()) null else it }
                    add(FluidAuditEvent(UUID.fromString(rows.getString("event_uuid")),rows.getLong("time"),actorCodec.actorFor(conn,actorId),ResourceId.parse(rows.getString("dimension")),BlockPosition(rows.getInt("x"),rows.getInt("y"),rows.getInt("z")),FluidAuditKind.valueOf(rows.getString("kind")),FluidSnapshot(ResourceId.parse(rows.getString("before_fluid")),rows.getBoolean("before_source"),ResourceId.parse(rows.getString("before_block")),rows.getObject("before_amount")?.let { (it as Number).toInt() }),FluidSnapshot(ResourceId.parse(rows.getString("after_fluid")),rows.getBoolean("after_source"),ResourceId.parse(rows.getString("after_block")),rows.getObject("after_amount")?.let { (it as Number).toInt() })))
                }
            } }
        }
    }

    private fun insertActivity(statement: PreparedStatement, entry: PlayerActivity) {
        statement.setString(1, entry.eventId.toString()); statement.setLong(2, entry.timestampEpochMillis)
        statement.setString(3, entry.actor.uuid.toString()); statement.setString(4, entry.actor.lastKnownName)
        statement.setString(5, entry.kind.name); statement.setString(6, entry.text); statement.setString(7,entry.recipientUuid?.toString());statement.setString(8,entry.recipientName);statement.executeUpdate()
    }

    override fun lookupActivity(query: PlayerActivityQuery): List<PlayerActivity> = guarded {
        val params = mutableListOf<Any>()
        val where = mutableListOf("kind IN (${query.kinds.joinToString(",") { "?" }})")
        query.kinds.forEach { params.add(it.name) }
        query.textContains?.let { where.add("INSTR(LOWER(text),LOWER(?)) > 0");params.add(it) }
        val actors = HistorySearchSql.activityActors(query)
        if (actors.clause.isNotEmpty()) where.add(actors.clause.removePrefix(" AND "))
        params.addAll(actors.values)
        query.playerUuid?.let { where.add("(player_uuid = ? OR recipient_uuid = ?)"); params.add(it.toString());params.add(it.toString()) }
        query.playerName?.let { where.add("(LOWER(player_name) = LOWER(?) OR LOWER(recipient_name) = LOWER(?))"); params.add(it);params.add(it) }
        query.afterEpochMillis?.let { where.add("time >= ?"); params.add(it) }
        val direction = if (query.oldestFirst) "ASC" else "DESC"
        requireConnection().prepareStatement("SELECT event_uuid,time,player_uuid,player_name,kind,text,recipient_uuid,recipient_name FROM ex_player_activity WHERE ${where.joinToString(" AND ")} ORDER BY time $direction, event_uuid $direction LIMIT ? OFFSET ?").use { statement ->
            params.add(query.limit); params.add(query.offset)
            params.forEachIndexed { index, value -> statement.setObject(index + 1, value) }
            statement.executeQuery().use { rows -> buildList {
                while (rows.next()) add(PlayerActivity(
                    UUID.fromString(rows.getString(1)), rows.getLong(2),
                    ActorIdentity.Player(UUID.fromString(rows.getString(3)), rows.getString(4)),
                    PlayerActivityKind.valueOf(rows.getString(5)), rows.getString(6),rows.getString(7)?.let(UUID::fromString),rows.getString(8)))
            } }
        }
    }

    private fun insertContainer(conn: Connection, transaction: ContainerTransactionSnapshot) {
        val bytes = ContainerChangesCodec.encode(transaction.changes)
        val inserted = conn.prepareStatement("INSERT INTO ex_container(transaction_uuid, time, actor, menu_id, interaction, changes) VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT(transaction_uuid) DO NOTHING").use {
            it.setString(1, transaction.transactionId.toString()); it.setLong(2, transaction.timestampEpochMillis)
            it.setLong(3, checkNotNull(actorCodec.idFor(conn, transaction.actor))); it.setInt(4, transaction.menuId)
            it.setString(5, transaction.action.name); it.setBytes(6, bytes); it.executeUpdate()
        }
        if (inserted == 0) return
        conn.prepareStatement("INSERT INTO ex_container_entity(transaction_uuid,entity_uuid) VALUES (?,?) ON CONFLICT DO NOTHING").use { statement->
            transaction.changes.mapNotNull { (it.address.owner as? ItemSlotOwner.EntityContainer)?.entityUuid }.distinct().forEach { uuid->
                statement.setString(1,transaction.transactionId.toString());statement.setString(2,uuid.toString());statement.addBatch()
            }
            statement.executeBatch()
        }
        ContainerItemIndex.insert(conn, transaction.transactionId.toString(), transaction.changes)
        ContainerOwnerIndex.insert(conn,transaction.transactionId.toString(),transaction.timestampEpochMillis,transaction.changes.map { ContainerOwnerIndex.key(it.address.owner) }.toSet())
        conn.prepareStatement("INSERT INTO ex_container_location(transaction_uuid, wid, x, y, z) VALUES (?, ?, ?, ?, ?) ON CONFLICT DO NOTHING").use { statement ->
            transaction.containers.forEach { owner ->
                statement.setString(1, transaction.transactionId.toString()); statement.setInt(2, worldMappings.idFor(conn, owner.dimension.toString()))
                statement.setInt(3, owner.position.x); statement.setInt(4, owner.position.y); statement.setInt(5, owner.position.z)
                statement.addBatch()
            }
            statement.executeBatch()
        }
    }

    override fun lookupContainers(query: ContainerLookupQuery): List<ContainerTransactionSnapshot> = guarded {
        val conn = requireConnection()
        val sql = StringBuilder("SELECT c.* FROM ex_container c JOIN ex_actor_map a ON a.id = c.actor WHERE 1=1")
        val actors = HistorySearchSql.actors(query.search, "a.uuid", "a.name", "a.kind = 1")
        val resources = HistorySearchSql.resources(query.search) { count -> "EXISTS (SELECT 1 FROM ex_container_item fi WHERE fi.transaction_uuid = c.transaction_uuid AND fi.resource IN (${List(count) { "?" }.joinToString(",")}))" }
        sql.append(actors.clause).append(resources.clause)
        if(query.entityUuid!=null)sql.append(" AND c.transaction_uuid IN (SELECT entity.transaction_uuid FROM ex_container_entity entity WHERE entity.entity_uuid=?)")
        if (query.actorUuid != null) sql.append(" AND a.uuid = ?")
        if (query.actorName != null) sql.append(" AND LOWER(a.name) = LOWER(?)")
        if (query.dimension != null) {
            // Exact-container searches can start at the existing location index instead of
            // probing every newer transaction. Broad scopes retain the streaming time scan.
            val exact=query.position!=null && (query.radius==null || query.radius==0)
            val locationFirst=exact || ((query.position!=null || query.bounds!=null) && sparseContainerScope(conn,query))
            sql.append(if(locationFirst)
                " AND c.transaction_uuid IN (SELECT l.transaction_uuid FROM ex_container_location l JOIN ex_world_map w ON w.id = l.wid WHERE w.world = ?"
            else " AND EXISTS (SELECT 1 FROM ex_container_location l JOIN ex_world_map w ON w.id = l.wid WHERE l.transaction_uuid = c.transaction_uuid AND w.world = ?")
            if (query.position != null || query.bounds != null) sql.append(" AND l.x BETWEEN ? AND ? AND l.y BETWEEN ? AND ? AND l.z BETWEEN ? AND ?")
            sql.append(")")
        }
        if (query.afterEpochMillis != null) sql.append(" AND c.time >= ?")
        sql.append(if (query.oldestFirst) " ORDER BY c.time ASC, c.transaction_uuid ASC LIMIT ? OFFSET ?" else " ORDER BY c.time DESC, c.transaction_uuid DESC LIMIT ? OFFSET ?")
        data class Pending(val id:UUID,val time:Long,val actor:ActorIdentity,val menu:Int,val action:ContainerAction,val changes:List<ItemSlotChange>)
        val selected=conn.prepareStatement(sql.toString()).use { statement ->
            var index = 1
            actors.values.forEach { statement.setString(index++, it) }
            resources.values.forEach { statement.setString(index++, it) }
            query.entityUuid?.let { statement.setString(index++,it.toString()) }
            query.actorUuid?.let { statement.setString(index++, it.toString()) }
            query.actorName?.let { statement.setString(index++, it) }
            query.dimension?.let { statement.setString(index++, it.toString()) }
            val center = query.position
            val radius = query.radius ?: 0
            val coordinates=query.bounds?.let { listOf(it.min.x,it.max.x,it.min.y,it.max.y,it.min.z,it.max.z).map(Int::toLong) }
                ?: center?.let { listOf(it.x.toLong()-radius,it.x.toLong()+radius,it.y.toLong()-radius,it.y.toLong()+radius,it.z.toLong()-radius,it.z.toLong()+radius) }
            coordinates?.forEach { statement.setLong(index++,it) }
            query.afterEpochMillis?.let { statement.setLong(index++, it) }
            statement.setInt(index++, query.limit)
            statement.setInt(index, query.offset)
            statement.executeQuery().use { result ->
                buildList {
                    while (result.next()) add(Pending(
                        UUID.fromString(result.getString("transaction_uuid")), result.getLong("time"),
                        actorCodec.actorFor(conn, result.getLong("actor")),
                        result.getInt("menu_id"), ContainerAction.valueOf(result.getString("interaction")),
                        ContainerChangesCodec.decode(result.getBytes(result.findColumn("changes")))
                    ))
                }
            }
        }
        val locations=containerLocations(conn,selected.map { it.id.toString() })
        selected.map { row->ContainerTransactionSnapshot(row.id,row.time,row.actor,row.menu,row.action,row.changes,locations[row.id.toString()].orEmpty()) }
    }

    /** Probe is capped; dense scopes retain the cheap newest-first streaming plan. No cached authority. */
    private fun sparseContainerScope(conn:Connection,query:ContainerLookupQuery):Boolean {
        val bounds=query.bounds
        val center=query.position
        val radius=(query.radius ?: 0).toLong()
        val coordinates=bounds?.let { listOf(it.min.x,it.max.x,it.min.y,it.max.y,it.min.z,it.max.z).map(Int::toLong) }
            ?: center?.let { listOf(it.x.toLong()-radius,it.x.toLong()+radius,it.y.toLong()-radius,it.y.toLong()+radius,it.z.toLong()-radius,it.z.toLong()+radius) }
            ?: return false
        return conn.prepareStatement("SELECT l.transaction_uuid FROM ex_container_location l JOIN ex_world_map w ON w.id=l.wid WHERE w.world=? AND l.x BETWEEN ? AND ? AND l.y BETWEEN ? AND ? AND l.z BETWEEN ? AND ? LIMIT 2049").use { statement->
            statement.setString(1,checkNotNull(query.dimension).toString());coordinates.forEachIndexed { i,value->statement.setLong(i+2,value) }
            statement.executeQuery().use { rows->var count=0;while(rows.next())count++;count<=2048 }
        }
    }

    /** One page-wide location read, including event-time locations unrelated to changed slots. */
    private fun containerLocations(conn:Connection,ids:List<String>):Map<String,List<ItemSlotOwner.BlockContainer>> {
        if(ids.isEmpty())return emptyMap()
        require(ids.size<=500)
        val locations=linkedMapOf<String,MutableList<ItemSlotOwner.BlockContainer>>()
        conn.prepareStatement("SELECT l.transaction_uuid,w.world,l.x,l.y,l.z FROM ex_container_location l LEFT JOIN ex_world_map w ON w.id=l.wid WHERE l.transaction_uuid IN (${ids.joinToString(",") { "?" }}) ORDER BY l.transaction_uuid,l.wid,l.x,l.y,l.z").use { statement->
            ids.forEachIndexed { i,id->statement.setString(i+1,id) }
            statement.executeQuery().use { rows->while(rows.next())locations.getOrPut(rows.getString(1)) { mutableListOf() }.add(ItemSlotOwner.BlockContainer(ResourceId.parse(rows.getString(2)),BlockPosition(rows.getInt(3),rows.getInt(4),rows.getInt(5)))) }
        }
        return locations
    }

    override fun lookupBlocks(query: BlockLookupQuery): List<StoredBlockChange> = guarded {
        val conn = requireConnection()
        val sql = StringBuilder(
            """
            SELECT b.rowid, b.event_uuid, b.time, b.actor, b.wid, b.x, b.y, b.z,
                   b.before_type, b.before_data, b.before_meta,
                   b.after_type, b.after_data, b.after_meta,
                   b.cause, b.action, b.rolled_back, b.movement_uuid, b.movement_phase
            FROM ex_block b
            JOIN ex_world_map w ON w.id = b.wid
            LEFT JOIN ex_actor_map a ON a.id = b.actor
            WHERE 1=1
            """.trimIndent()
        )
        val binders = mutableListOf<(PreparedStatement, Int) -> Unit>()

        query.movementId?.let { id ->
            sql.append(" AND b.movement_uuid = ?")
            binders += { statement,index -> statement.setString(index,id.toString()) }
        }
        query.dimension?.let { dimension ->
            sql.append(" AND w.world = ?")
            binders += { statement, index -> statement.setString(index, dimension.toString()) }
        }
        query.bounds?.let { bounds ->
            sql.append(" AND b.x BETWEEN ? AND ? AND b.y BETWEEN ? AND ? AND b.z BETWEEN ? AND ?")
            binders += { statement, index -> statement.setInt(index, bounds.min.x) }
            binders += { statement, index -> statement.setInt(index, bounds.max.x) }
            binders += { statement, index -> statement.setInt(index, bounds.min.y) }
            binders += { statement, index -> statement.setInt(index, bounds.max.y) }
            binders += { statement, index -> statement.setInt(index, bounds.min.z) }
            binders += { statement, index -> statement.setInt(index, bounds.max.z) }
        }
        query.position?.let { pos ->
            val radius = query.radius
            if (radius == null || radius == 0) {
                sql.append(" AND b.x = ? AND b.y = ? AND b.z = ?")
                binders += { statement, index -> statement.setInt(index, pos.x) }
                binders += { statement, index -> statement.setInt(index, pos.y) }
                binders += { statement, index -> statement.setInt(index, pos.z) }
            } else {
                sql.append(" AND b.x BETWEEN ? AND ? AND b.y BETWEEN ? AND ? AND b.z BETWEEN ? AND ?")
                binders += { statement, index -> statement.setLong(index, pos.x.toLong() - radius) }
                binders += { statement, index -> statement.setLong(index, pos.x.toLong() + radius) }
                binders += { statement, index -> statement.setLong(index, pos.y.toLong() - radius) }
                binders += { statement, index -> statement.setLong(index, pos.y.toLong() + radius) }
                binders += { statement, index -> statement.setLong(index, pos.z.toLong() - radius) }
                binders += { statement, index -> statement.setLong(index, pos.z.toLong() + radius) }
            }
        }
        query.actorUuid?.let { uuid ->
            sql.append(" AND a.uuid = ?")
            binders += { statement, index -> statement.setString(index, uuid.toString()) }
        }
        query.actorName?.let { name ->
            sql.append(" AND LOWER(a.name) = LOWER(?)")
            binders += { statement, index -> statement.setString(index, name) }
        }
        query.afterEpochMillis?.let { after ->
            sql.append(" AND b.time >= ?")
            binders += { statement, index -> statement.setLong(index, after) }
        }
        query.beforeEpochMillis?.let { before ->
            sql.append(" AND b.time <= ?")
            binders += { statement, index -> statement.setLong(index, before) }
        }
        val actors = HistorySearchSql.actors(query.search, "a.uuid", "a.name", "a.kind = 1")
        val resources = HistorySearchSql.resources(query.search) { count -> "EXISTS (SELECT 1 FROM ex_resource_map fr WHERE fr.id IN (b.before_type,b.after_type) AND fr.resource IN (${List(count) { "?" }.joinToString(",")}))" }
        sql.append(actors.clause).append(resources.clause)
        (actors.values + resources.values).forEach { value -> binders += { statement, index -> statement.setString(index,value) } }
        if (query.rollbackStates.isNotEmpty()) sql.append(" AND b.rolled_back IN (${query.rollbackStates.joinToString { it.storageCode.toString() }})")
        else if (!query.includeRolledBack) sql.append(" AND b.rolled_back IN (0, 2)")
        if(query.causes.isNotEmpty()) {
            sql.append(" AND b.cause IN (${query.causes.joinToString { it.storageCode.toString() }})")
        }
        if (query.actions.isNotEmpty()) {
            val actions = query.actions.sortedBy { it.storageCode }
            sql.append(" AND b.action IN (")
            sql.append(actions.joinToString(",") { "?" })
            sql.append(')')
            actions.forEach { action ->
                binders += { statement, index -> statement.setInt(index, action.storageCode) }
            }
        }
        sql.append(if (query.oldestFirst) " ORDER BY b.time ASC, b.rowid ASC LIMIT ? OFFSET ?" else " ORDER BY b.time DESC, b.rowid DESC LIMIT ? OFFSET ?")
        binders += { statement, index -> statement.setInt(index, query.limit) }
        binders += { statement, index -> statement.setInt(index, query.offset) }

        conn.prepareStatement(sql.toString()).use { statement ->
            binders.forEachIndexed { index, binder -> binder(statement, index + 1) }
            statement.executeQuery().use { result ->
                buildList {
                    while (result.next()) add(readBlockChange(conn, result))
                }
            }
        }
    }


    override fun setBlockRollbackState(rowIds: Collection<Long>, state: BlockRollbackState): Int = guarded {
        if (rowIds.isEmpty()) return 0
        val conn = requireConnection()
        conn.autoCommit = false
        try {
            var changed = 0
            conn.prepareStatement("UPDATE ex_block SET rolled_back = ? WHERE rowid = ? AND rolled_back <> ?").use { statement ->
                rowIds.forEach { rowId ->
                    statement.setInt(1, state.storageCode)
                    statement.setLong(2, rowId)
                    statement.setInt(3, state.storageCode)
                    statement.addBatch()
                }
                changed = statement.executeBatch().sumOf { count ->
                    when {
                        count > 0 -> count
                        count == Statement.SUCCESS_NO_INFO -> 1
                        else -> 0
                    }
                }
            }
            conn.commit()
            changed
        } catch (t: Throwable) {
            conn.rollback()
            throw t
        } finally {
            conn.autoCommit = true
        }
    }

    override fun flush() = guarded {
        checkpoint(requireConnection())
    }

    override fun previewPurge(cutoff: Long, limit: Int) = previewPurge(cutoff,limit,PurgeScope())
    override fun previewPurge(cutoff: Long, limit: Int, scope: PurgeScope) = guarded { JdbcAuditPurge(requireConnection()).preview(cutoff,limit,scope) }
    override fun applyPurge(plan: AuditPurgePlan, permitted: () -> Boolean) = guarded { JdbcAuditPurge(requireConnection()).apply(plan,permitted) }

    override fun guardContainerHistory(rows: List<ContainerTransactionSnapshot>) = guarded { ContainerOwnerIndex.guard(requireConnection(),rows) }

    override fun prepareItemRollback(operationId: UUID, createdAt: Long, newestFirst: List<ContainerTransactionSnapshot>) = guarded {
        JdbcItemRollbackJournal(requireConnection()).prepare(operationId,createdAt,newestFirst)
    }
    override fun prepareCreativeRecovery(operationId: UUID, createdAt: Long, newestFirst: List<ContainerTransactionSnapshot>) = guarded {
        JdbcItemRollbackJournal(requireConnection()).prepare(operationId,createdAt,newestFirst,ItemRecoveryPurpose.CREATIVE_DELETION)
    }
    override fun restorableItemRollbacks(limit: Int) = guarded { JdbcItemRollbackJournal(requireConnection()).restorable(limit) }
    override fun itemRestoreSource(operationId: UUID) = guarded { JdbcItemRollbackJournal(requireConnection()).restoreSource(operationId) }
    override fun prepareItemRestore(operationId: UUID, createdAt: Long, sourceOperation: UUID) = guarded {
        JdbcItemRollbackJournal(requireConnection()).prepareRestore(operationId,createdAt,sourceOperation)
    }
    override fun protectItemRollback(record: ItemRollbackRecord) = guarded {
        JdbcItemRollbackJournal(requireConnection()).protect(record)
    }
    override fun protectItemRollback(record: ItemRollbackRecord, original: InventorySnapshot) = guarded {
        JdbcItemRollbackJournal(requireConnection()).protect(record,original)
    }
    override fun cancelUnstartedItemRollback(record: ItemRollbackRecord) = guarded {
        JdbcItemRollbackJournal(requireConnection()).cancelUnstarted(record)
    }
    override fun itemRollbackImages(operationId: UUID) = guarded { JdbcItemRollbackJournal(requireConnection()).images(operationId) }
    override fun acknowledgeItemRollback(record: ItemRollbackRecord, images: ItemRollbackImages, saved: InventorySnapshot) = guarded {
        JdbcItemRollbackJournal(requireConnection()).acknowledge(record,images,saved)
    }
    override fun checkpointRestoreSource(id: UUID) = guarded { JdbcItemRollbackJournal(requireConnection()).checkpointSource(id) }
    override fun checkpointRestoreLink(id: UUID) = guarded { JdbcItemRollbackJournal(requireConnection()).checkpointLink(id) }
    override fun prepareCheckpointRestore(id: UUID, time: Long, checkpoint: UUID, before: InventoryCheckpoint, requester: CheckpointRequester, limits: InventoryCheckpointLimits) = guarded {
        JdbcItemRollbackJournal(requireConnection()).prepareCheckpoint(id,time,checkpoint,before,requester,limits)
    }
    override fun saveInventoryCheckpoint(checkpoint: InventoryCheckpoint, limits: InventoryCheckpointLimits) = guarded {
        JdbcInventoryCheckpoints(requireConnection(),allocator).save(checkpoint,limits)
    }
    override fun inventoryCheckpoint(id: UUID) = guarded { JdbcInventoryCheckpoints(requireConnection(),allocator).read(id) }
    override fun inventoryCheckpoints(playerId: UUID?, limit: Int, offset: Int, after: Long?) = guarded { JdbcInventoryCheckpoints(requireConnection(),allocator).list(playerId,limit,offset,after) }
    override fun inventoryCheckpointPlayers(name: String) = guarded { JdbcInventoryCheckpoints(requireConnection(),allocator).players(name) }

    override fun itemRollbackProtected(operationId: UUID) = guarded { JdbcItemRollbackJournal(requireConnection()).protected(operationId) }
    override fun itemRollback(operationId: UUID) = guarded { JdbcItemRollbackJournal(requireConnection()).read(operationId) }
    override fun unfinishedItemRollbacks(limit: Int) = guarded { JdbcItemRollbackJournal(requireConnection()).unfinished(limit) }
    override fun transitionItemRollback(operationId: UUID, expected: ItemRollbackPhase, next: ItemRollbackPhase) = guarded {
        JdbcItemRollbackJournal(requireConnection()).transition(operationId,expected,next)
    }

    override fun health(): StorageHealth = guarded {
        val count=requireConnection().createStatement().use { statement ->
            statement.executeQuery("SELECT COUNT(*) FROM ex_item_rollback j WHERE j.phase NOT IN ('COMPLETED','CANCELLED') OR EXISTS (SELECT 1 FROM ex_item_rollback_protection p WHERE p.operation_uuid = j.operation_uuid)").use { result -> check(result.next());result.getLong(1) }
        }
        storageHealth.copy(unfinishedItemRollbacks=count)
    }

    override fun close(): Unit = guarded {
        val conn = connection ?: return@guarded
        try {
            checkpoint(conn)
            writeMeta(conn, META_CLEAN_SHUTDOWN, (storageFault == null).toString())
            checkpoint(conn)
        } finally {
            runCatching { conn.close() }
            connection = null
            clearMappingCaches()
            releaseDatabaseFileLock()
        }
    }

    protected open fun configureConnection(connection: Connection) = Unit
    protected open fun checkpoint(connection: Connection) = Unit
    protected open fun runIntegrityCheck(connection: Connection): IntegrityResult = IntegrityResult(false, true)

    private fun bindBlockChange(
        connection: Connection,
        statement: PreparedStatement,
        snapshot: BlockChangeSnapshot,
        rowId: Long
    ) {
        val actorId = actorCodec.idFor(connection, snapshot.actor)
        val worldId = worldMappings.idFor(connection, snapshot.dimension.toString())
        val beforeType = resourceMappings.idFor(connection, snapshot.before.blockId.toString())
        val beforeData = blockDataMappings.idFor(connection, BlockPropertiesCodec.encode(snapshot.before.properties))
        val afterType = resourceMappings.idFor(connection, snapshot.after.blockId.toString())
        val afterData = blockDataMappings.idFor(connection, BlockPropertiesCodec.encode(snapshot.after.properties))

        statement.clearParameters()
        statement.setLong(1, rowId)
        statement.setString(2, snapshot.eventId.toString())
        statement.setLong(3, snapshot.timestampEpochMillis)
        if (actorId == null) statement.setNull(4, Types.BIGINT) else statement.setLong(4, actorId)
        statement.setInt(5, worldId)
        statement.setInt(6, snapshot.position.x)
        statement.setInt(7, snapshot.position.y)
        statement.setInt(8, snapshot.position.z)
        statement.setInt(9, beforeType)
        statement.setInt(10, beforeData)
        setPayload(statement, 11, snapshot.before.blockEntityData)
        statement.setInt(12, afterType)
        statement.setInt(13, afterData)
        setPayload(statement, 14, snapshot.after.blockEntityData)
        statement.setInt(15, snapshot.cause.storageCode)
        statement.setInt(16, snapshot.action.storageCode)
        statement.setString(17,snapshot.movementId?.toString());statement.setString(18,snapshot.movementPhase?.name)
    }

    private fun readBlockChange(connection: Connection, result: ResultSet): StoredBlockChange {
        val before = BlockStateSnapshot(
            blockId = ResourceId.parse(resourceMappings.valueFor(connection, result.getInt("before_type"))),
            properties = BlockPropertiesCodec.decode(blockDataMappings.valueFor(connection, result.getInt("before_data"))),
            blockEntityData = result.getBytes(result.findColumn("before_meta"))?.let(BinaryPayload::of)
        )
        val after = BlockStateSnapshot(
            blockId = ResourceId.parse(resourceMappings.valueFor(connection, result.getInt("after_type"))),
            properties = BlockPropertiesCodec.decode(blockDataMappings.valueFor(connection, result.getInt("after_data"))),
            blockEntityData = result.getBytes(result.findColumn("after_meta"))?.let(BinaryPayload::of)
        )
        val actorColumn = result.getLong("actor")
        val actorId = if (result.wasNull()) null else actorColumn
        val action = ActionType.fromStorageCode(result.getInt("action"))
        val cause = ChangeCause.fromStorageCode(result.getInt("cause"))

        return StoredBlockChange(
            rowId = result.getLong("rowid"),
            snapshot = BlockChangeSnapshot(
                timestampEpochMillis = result.getLong("time"),
                actor = actorCodec.actorFor(connection, actorId),
                dimension = ResourceId.parse(worldMappings.valueFor(connection, result.getInt("wid"))),
                position = BlockPosition(result.getInt("x"), result.getInt("y"), result.getInt("z")),
                before = before,
                after = after,
                cause = cause,
                action = action,
                eventId = UUID.fromString(result.getString("event_uuid")),
                movementId=result.getString("movement_uuid")?.let(UUID::fromString),
                movementPhase=result.getString("movement_phase")?.let(BlockMovementPhase::valueOf)
            ),
            rollbackState = BlockRollbackState.fromStorageCode(result.getInt("rolled_back"))
        )
    }

    private fun readMeta(connection: Connection, key: String): String? =
        connection.prepareStatement("SELECT meta_value FROM ex_meta WHERE meta_key = ?").use { statement ->
            statement.setString(1, key)
            statement.executeQuery().use { result -> if (result.next()) result.getString(1) else null }
        }

    private fun writeMeta(connection: Connection, key: String, value: String) {
        val updated = connection.prepareStatement("UPDATE ex_meta SET meta_value = ? WHERE meta_key = ?").use { statement ->
            statement.setString(1, value)
            statement.setString(2, key)
            statement.executeUpdate()
        }
        if (updated == 0) {
            connection.prepareStatement("INSERT INTO ex_meta(meta_key, meta_value) VALUES (?, ?)").use { statement ->
                statement.setString(1, key)
                statement.setString(2, value)
                statement.executeUpdate()
            }
        }
    }


    private fun acquireDatabaseFileLock() {
        val lockPath = path.resolveSibling(path.fileName.toString() + ".lock")
        val channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE)
        val acquired = try {
            channel.tryLock()
        } catch (_: OverlappingFileLockException) {
            null
        }
        if (acquired == null) {
            channel.close()
            throw IllegalStateException("Guardian database is already in use: $path")
        }
        fileLockChannel = channel
        databaseFileLock = acquired
    }

    private fun releaseDatabaseFileLock() {
        runCatching { databaseFileLock?.release() }
        runCatching { fileLockChannel?.close() }
        databaseFileLock = null
        fileLockChannel = null
    }

    private fun clearMappingCaches() {
        worldMappings.clear()
        resourceMappings.clear()
        blockDataMappings.clear()
        actorCodec.clear()
    }

    private fun requireConnection(): Connection = checkNotNull(connection) { "Storage backend $id is not open" }

    private fun setPayload(statement: PreparedStatement, index: Int, payload: BinaryPayload?) {
        if (payload == null) statement.setNull(index, Types.BLOB)
        else statement.setBytes(index, payload.copyBytes())
    }

    protected data class IntegrityResult(val performed: Boolean, val passed: Boolean)

    private companion object {
        const val ENTITY_INSERT_SQL = "INSERT INTO ex_entity(event_uuid,time,actor,dimension,x,y,z,target_uuid,target_type,kind,before_name,after_name,damage_type,parent_uuid,partner_uuid,frame_before,frame_after) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT(event_uuid) DO NOTHING"
        const val FLUID_INSERT_SQL = "INSERT INTO ex_fluid(event_uuid,time,actor,dimension,x,y,z,kind,before_fluid,before_source,before_block,after_fluid,after_source,after_block,before_amount,after_amount) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT(event_uuid) DO NOTHING"
        const val ACTIVITY_INSERT_SQL = "INSERT INTO ex_player_activity(event_uuid, time, player_uuid, player_name, kind, text, recipient_uuid, recipient_name) VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(event_uuid) DO NOTHING"

        val BLOCK_INSERT_SQL = """
            INSERT INTO ex_block(
                rowid, event_uuid, time, actor, wid, x, y, z,
                before_type, before_data, before_meta,
                after_type, after_data, after_meta,
                cause, action, rolled_back, movement_uuid, movement_phase
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?)
            ON CONFLICT(event_uuid) DO NOTHING
        """.trimIndent()

        const val META_CLEAN_SHUTDOWN = "clean_shutdown"
        const val META_SCHEMA_VERSION = "schema_version"
        const val META_BLOCK_PROPERTIES_CODEC = "block_properties_codec"
        const val META_STORAGE_FORMAT = "storage_format"
        const val STORAGE_FORMAT = "exprotect-native-v1"
    }
}
