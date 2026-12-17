package com.bareminimumstudios.guardian.storage.jdbc

import com.bareminimumstudios.guardian.domain.PlayerActivityKind
import com.bareminimumstudios.guardian.storage.purge.PurgeKind
import org.sqlite.ProgressHandler
import java.nio.file.Files
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException
import java.util.concurrent.CancellationException

data class RetentionRule(val kind: PurgeKind, val days: Int, val activity: PlayerActivityKind? = null) {
    init {
        require(days in 0..36500)
        require((kind == PurgeKind.ACTIVITY) == (activity != null))
    }
    val label get() = (activity?.name ?: kind.name).lowercase()
    fun cutoff(now: Long) = (now - days * 86_400_000L).coerceAtLeast(0)
}

data class CleanupSlice(val removed: Long, val exhausted: Boolean, val protected: Boolean = false)

/** Only used by the single maintenance worker. Read scans have a separate, query-only connection. */
class SqliteMaintenance(private val db: SqliteStorageBackend) {
    private val path = db.databasePath
    private val wal = path.resolveSibling("${path.fileName}-wal")
    val sizeBytes get() = Files.size(path) + wal.toFile().length()
    val fault get() = db.storageFault

    private fun <T> read(permitted: () -> Boolean, action: (Connection) -> T): T {
        check(Files.isRegularFile(path))
        val initialWal = wal.toFile().length()
        var stopped = false
        try {
            return DriverManager.getConnection("jdbc:sqlite:${path.toAbsolutePath().toUri()}?mode=ro").use { conn ->
                conn.createStatement().use {
                    it.execute("PRAGMA query_only=ON")
                    it.execute("PRAGMA busy_timeout=100")
                    it.execute("PRAGMA cache_size=-2048")
                }
                var next = System.nanoTime()
                ProgressHandler.setHandler(conn, 10000, object : ProgressHandler() {
                    override fun progress(): Int {
                        val now = System.nanoTime()
                        if (now >= next) {
                            next = now + 100_000_000L
                            stopped = !permitted() || wal.toFile().length() - initialWal > 64L * 1024 * 1024
                        }
                        return if (stopped) 1 else 0
                    }
                })
                try {
                    if (!permitted()) throw CancellationException()
                    action(conn)
                } finally { ProgressHandler.clearHandler(conn) }
            }
        } catch (error: SQLException) {
            db.observeFailure(error)
            if (stopped) throw CancellationException("Scan stopped due to load, cancellation or WAL growth")
            throw error
        }
    }

    fun preview(rules: List<RetentionRule>, now: Long, permitted: () -> Boolean): String = read(permitted) { conn ->
        val purge = JdbcAuditPurge(conn)
        val held = purge.journalHoldsHistory()
        val lines = rules.map { rule ->
            val count = purge.remaining(rule)
            val eligible = when {
                rule.days == 0 -> "off"
                held && rule.kind in setOf(PurgeKind.BLOCK, PurgeKind.CONTAINER) -> "journal hold"
                else -> purge.maintenancePlan(rule, rule.cutoff(now), 1000).candidates.size.let {
                    if (it == 1000) "1000+" else it.toString()
                }
            }
            "${rule.label} $count/$eligible"
        }
        "Stored/eligible (bounded counts): " + lines.joinToString(", ")
    }

    fun cleanup(rule: RetentionRule, now: Long, limit: Int, permitted: () -> Boolean): CleanupSlice? {
        require(limit in 1..16 && rule.days > 0)
        check(fault == null)
        if (!permitted()) return null
        val started = System.nanoTime()
        val plan = read({ permitted() && System.nanoTime() - started < 2_000_000_000L }) { conn ->
            val purge = JdbcAuditPurge(conn)
            if (rule.kind in setOf(PurgeKind.BLOCK, PurgeKind.CONTAINER) && purge.journalHoldsHistory()) null
            else purge.maintenancePlan(rule, rule.cutoff(now), limit)
        } ?: return CleanupSlice(0, true, true)
        if (plan.candidates.isEmpty()) return CleanupSlice(0, true)
        if (!permitted()) return null
        // Close the read snapshot first. Recheck keys, timestamps and recovery holds under the writer lock.
        return db.whenIdle { conn ->
            val purge = JdbcAuditPurge(conn)
            val result = purge.apply(plan) { fault == null && permitted() }
            CleanupSlice(result.deleted.total, plan.candidates.size < limit || result.deleted.total == 0L)
        }
    }

    /** Probe the newest indexed records for one history type without holding a long WAL snapshot. */
    fun monitor(rule: RetentionRule, permitted: () -> Boolean): String = read(permitted) { conn ->
        val query = when (rule.kind) {
            PurgeKind.BLOCK -> "SELECT rowid FROM ex_block"
            PurgeKind.CONTAINER -> "SELECT transaction_uuid FROM ex_container"
            PurgeKind.ACTIVITY -> "SELECT event_uuid FROM ex_player_activity WHERE kind=?"
            PurgeKind.ENTITY -> "SELECT event_uuid FROM ex_entity"
            PurgeKind.FLUID -> "SELECT event_uuid FROM ex_fluid"
        }
        conn.prepareStatement("$query ORDER BY time DESC LIMIT 32").use { statement ->
            rule.activity?.let { statement.setString(1, it.name) }
            statement.executeQuery().use { rows -> while (rows.next()) checkNotNull(rows.getString(1)) }
        }
        "${rule.label} sample readable"
    }

    fun verify(target: String, permitted: () -> Boolean): String = read(permitted) { conn ->
        val queries = when (target) {
            "full" -> listOf("PRAGMA quick_check")
            "inventory" -> db.integrityQueriesForRecovery()
            "blocks" -> listOf("PRAGMA quick_check('ex_block')")
            "activity" -> listOf("PRAGMA quick_check('ex_player_activity')")
            "items" -> listOf("ex_container","ex_container_location","ex_container_item","ex_container_entity","ex_container_owner").map { "PRAGMA quick_check('$it')" }
            "entities" -> listOf("PRAGMA quick_check('ex_entity')")
            "fluids" -> listOf("PRAGMA quick_check('ex_fluid')")
            "metadata" -> listOf("PRAGMA quick_check('ex_meta')", "PRAGMA quick_check('ex_sequences')")
            else -> error("Unknown check")
        }
        conn.createStatement().use { statement ->
            for (query in queries) {
                if (!permitted()) throw CancellationException()
                statement.executeQuery(query).use { rows ->
                    if (!rows.next() || rows.getString(1) != "ok" || rows.next()) {
                        val message = "SQLite check failed for $target"
                        db.markFault(message)
                        error(message)
                    }
                }
            }
        }
        "$target check passed"
    }
}
