package com.bareminimumstudios.guardian.storage.jdbc

import org.slf4j.LoggerFactory
import java.net.URLClassLoader
import java.nio.file.Path
import java.sql.Driver
import java.sql.DriverManager
import java.util.Properties

/** Opt-in, single worker, no game-thread database calls and no in-memory backlog. */
class HistoryReporting private constructor(private val path: Path) : AutoCloseable {
    @Volatile private var state = "connecting"
    @Volatile private var stopped = false
    private val thread = Thread(::run, "Guardian history reporting").apply { isDaemon = true }
    fun status() = "Reporting: $state"
    override fun close() {
        stopped = true
        thread.interrupt()
    }

    private fun run() {
        val log = LoggerFactory.getLogger("Guardian/Reporting")
        try {
            fun setting(key: String) = requireNotNull(System.getenv("GUARDIAN_REPORT_$key")).also { require(it.isNotBlank()) }
            val host = setting("HOST").also { require(it.matches(Regex("[a-zA-Z0-9.-]+"))) }
            val database = setting("DATABASE").also { require(it.matches(Regex("[a-zA-Z0-9_-]+"))) }
            val port = (System.getenv("GUARDIAN_REPORT_PORT") ?: "3306").toInt().also { require(it in 1..65535) }
            val size = (System.getenv("GUARDIAN_REPORT_BATCH") ?: "16").toInt().also { require(it in 1..64) }
            val url = "jdbc:mariadb://$host:$port/$database?sslMode=verify-full&connectTimeout=5000&socketTimeout=10000&allowLocalInfile=false"
            val properties = Properties().apply {
                setProperty("user",setting("USER"))
                setProperty("password",setting("PASSWORD"))
            }
            val jar = Path.of(setting("DRIVER")).toRealPath()
            URLClassLoader(arrayOf(jar.toUri().toURL()), javaClass.classLoader).use { loader ->
                val driver = loader.loadClass("org.mariadb.jdbc.Driver").getDeclaredConstructor().newInstance() as Driver
                var delay = 1000L
                while (!stopped) {
                    try {
                        checkNotNull(driver.connect(url,properties)).use { remote ->
                            remote.createStatement().use { statement ->
                                statement.executeQuery("SELECT GET_LOCK(CONCAT('guardian:',MD5(DATABASE())),0)").use {
                                    check(it.next() && it.getInt(1) == 1)
                                }
                            }
                            DriverManager.getConnection("jdbc:sqlite:${path.toUri().toASCIIString()}?mode=ro").use { local ->
                                local.createStatement().use { it.execute("PRAGMA query_only=ON") }
                                val batch = ReportBatch(local,remote)
                                batch.initialize()
                                while (!stopped) {
                                    val blocks = batch.step(ReportBatch.Stream.BLOCK,size)
                                    if (stopped) return
                                    val items = batch.step(ReportBatch.Stream.ITEM,size)
                                    state = "connected, source ID gaps blocks=$blocks items=$items"
                                    delay = 1000
                                    Thread.sleep(if (blocks + items > 0) 250 else 2000)
                                }
                            }
                        }
                    } catch (failure: Exception) {
                        if (stopped) return
                        state = "retry in ${delay/1000}s (${failure.javaClass.simpleName})"
                        log.warn(status())
                        Thread.sleep(delay)
                        delay = minOf(60000L,delay * 2)
                    }
                }
            }
        } catch (failure: Throwable) {
            if (!stopped) {
                state = "stopped, check configuration and driver (${failure.javaClass.simpleName})"
                log.error(status())
            }
        }
    }

    companion object {
        fun start(storage: SqliteStorageBackend): HistoryReporting? =
            if (System.getenv("GUARDIAN_REPORT_ENABLED") == "true")
                HistoryReporting(storage.databasePath).also { it.thread.start() }
            else null
    }
}
