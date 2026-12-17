package com.bareminimumstudios.guardian.storage.jdbc

import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertTrue

class SqliteRecoveryTest {
    @Test
    fun fullScanIsExplicitAndAlsoRunsAfterCleanShutdown() {
        val path = Files.createTempDirectory("guardian-full-check").resolve("audit.sqlite")
        val key = "guardian.sqliteCheck"
        val previous = System.clearProperty(key)
        try {
            SqliteStorageBackend(path).use { db ->
                db.open()
                val checks = db.integrityQueries()
                assertTrue(checks.all { it.startsWith("PRAGMA quick_check('ex_") && !it.contains("ex_container") })
                assertTrue("PRAGMA quick_check('ex_item_rollback_protection')" in checks)
            }
            System.setProperty(key, "full")
            SqliteStorageBackend(path).use { db ->
                assertTrue(db.integrityQueries() == listOf("PRAGMA quick_check"))
                db.open()
                assertTrue(!db.health().uncleanShutdownDetected && db.health().integrityCheckPerformed)
            }
        } finally {
            if (previous == null) System.clearProperty(key) else System.setProperty(key, previous)
        }
    }

    @Test
    fun runsQuickCheckAfterUncleanShutdownMarker() {
        Class.forName("org.sqlite.JDBC")
        val path = Files.createTempDirectory("guardian-recovery").resolve("audit.sqlite")
        SqliteStorageBackend(path).use { backend ->
            backend.open()
        }

        DriverManager.getConnection("jdbc:sqlite:${path.toAbsolutePath()}").use { connection ->
            connection.createStatement().use {
                it.executeUpdate("UPDATE ex_meta SET meta_value = 'false' WHERE meta_key = 'clean_shutdown'")
            }
        }

        SqliteStorageBackend(path).use { backend ->
            backend.open()
            val health = backend.health()
            assertTrue(health.uncleanShutdownDetected)
            assertTrue(health.integrityCheckPerformed)
            assertTrue(health.integrityCheckPassed)
        }
    }
}
