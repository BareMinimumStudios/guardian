package com.bareminimumstudios.guardian.storage.jdbc

import org.slf4j.LoggerFactory
import org.sqlite.ProgressHandler
import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection

class SqliteStorageBackend(path: Path) : JdbcStorageBackend(
    id = "sqlite",
    path = path,
    jdbcUrl = { "jdbc:sqlite:${it.toAbsolutePath()}" },
    driverClassName = "org.sqlite.JDBC"
) {
    override fun configureConnection(connection: Connection) {
        connection.createStatement().use { statement ->
            statement.execute("PRAGMA foreign_keys = ON")
            statement.execute("PRAGMA journal_mode = WAL")
            statement.execute("PRAGMA synchronous = FULL")
            statement.execute("PRAGMA busy_timeout = 5000")
        }
    }

    /** Explicit maintenance boot only, before the pipeline, world ticks and logins. */
    fun compactOffline() {
        check(unfinishedItemRollbacks(1).isEmpty()) { "Resolve protected inventory operations before compaction" }
        check(whenIdle { conn ->
            val bytes = Files.size(databasePath)
            val free = Files.getFileStore(databasePath).usableSpace
            require(free / 2 > bytes) { "Compaction needs over twice the database size in free space" }
            conn.createStatement().use { statement ->
                statement.executeQuery("PRAGMA wal_checkpoint(TRUNCATE)").use { check(it.next() && it.getInt(1) == 0) }
                statement.execute("VACUUM")
                statement.executeQuery("PRAGMA quick_check").use { check(it.next() && it.getString(1) == "ok") }
            }
            true
        } == true)
    }

    override fun checkpoint(connection: Connection) {
        connection.createStatement().use { it.execute("PRAGMA wal_checkpoint(PASSIVE)") }
    }

    internal fun integrityQueries(): List<String> {
        if (System.getProperty("guardian.sqliteCheck") == "full") return listOf("PRAGMA quick_check")
        return integrityQueriesForRecovery()
    }

    internal fun integrityQueriesForRecovery(): List<String> {
        // Fixed recovery schema only. A full check also covers history and database-wide allocation.
        return listOf(
            "ex_meta", "ex_schema_migrations", "ex_sequences",
            "ex_item_rollback", "ex_item_rollback_entry", "ex_item_rollback_owner",
            "ex_item_rollback_claim", "ex_item_rollback_protection", "ex_item_rollback_images",
            "ex_item_restore_link", "ex_item_restore_claim", "ex_checkpoint_restore_link",
            "ex_checkpoint_restore_claim", "ex_inventory_checkpoint"
        ).map { "PRAGMA quick_check('$it')" }
    }

    override fun runIntegrityCheck(connection: Connection): IntegrityResult {
        val log = LoggerFactory.getLogger("Guardian/Storage")
        val start = System.nanoTime()
        val queries = integrityQueries()
        if (queries.size == 1) log.warn("Starting requested full SQLite quick_check")
        else log.warn("Unclean shutdown. Checking SQLite metadata and inventory recovery tables only. Use -Dguardian.sqliteCheck=full for a full scan.")
        // Only report actual SQLite execution. A timer could incorrectly suggest a blocked query is progressing.
        ProgressHandler.setHandler(connection, 1_000_000, object : ProgressHandler() {
            private var last = start
            override fun progress(): Int {
                val now = System.nanoTime()
                if (now - last >= 30_000_000_000L) {
                    log.info("SQLite quick_check still scanning after {} seconds. Leave the server running.", (now - start) / 1_000_000_000)
                    last = now
                }
                return 0
            }
        })
        try {
            val passed = connection.createStatement().use { statement ->
                queries.all { query ->
                    statement.executeQuery(query).use { result ->
                        val ok = result.next() && result.getString(1).equals("ok", ignoreCase = true) && !result.next()
                        if (!ok) log.error("SQLite integrity check failed during {}", query)
                        ok
                    }
                }
            }
            log.info("SQLite quick_check finished in {} ms. Passed = {}", (System.nanoTime() - start) / 1_000_000, passed)
            return IntegrityResult(performed = true, passed = passed)
        } finally {
            ProgressHandler.clearHandler(connection)
        }
    }
}
