package com.bareminimumstudios.guardian.storage.jdbc

import java.time.Instant
import org.slf4j.LoggerFactory
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class MaintenancePolicy(
    val rules: List<RetentionRule>,
    val enabled: Boolean = false,
    val intervalHours: Int = 24,
    val batchSize: Int = 1000,
    val maxBatches: Int = 10,
    val pauseMs: Int = 500,
    val pauseWhenLagging: Boolean = true,
    val monitoring: Boolean = true,
    val warningGiB: Int = 50
) {
    init {
        require(intervalHours in 1..8760 && batchSize in 1..1000 && maxBatches in 1..1000)
        require(pauseMs in 100..60000 && warningGiB >= 0)
    }
}

/** Controls run on the server thread. Only the worker touches files or JDBC. */
class DatabaseMaintenance(
    private val store: SqliteMaintenance,
    private val policy: MaintenancePolicy,
    private val clock: () -> Long = System::nanoTime
) {
    private val log = LoggerFactory.getLogger("Guardian/Maintenance")
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "Guardian-Maintenance").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }
    }
    private val rules = policy.rules.filter { it.days > 0 }
    private val interval = TimeUnit.HOURS.toNanos(policy.intervalHours.toLong())
    private var previous = clock()
    private var resume = previous
    private var nextCleanup = previous + TimeUnit.MINUTES.toNanos(5)
    private var nextHealth = previous + TimeUnit.MINUTES.toNanos(1)
    private var nextSlice = previous
    private var roundTime = 0L
    private var ruleIndex = 0
    private val exhausted = mutableSetOf<Int>()
    private var remainingRules = 0
    private var batchLeft = policy.batchSize
    private var batches = 0
    private var monitorIndex = 0
    private var warned = false
    private var size = "size pending"
    private var skipped = false
    private var job = ""
    private var pending: CompletableFuture<Result>? = null
    private var last = "No maintenance run yet"
    private var report = "Run preview for counts"
    private var health = "Awaiting check"
    private var deleted = 0L
    private var held = false
    private var suspended = false
    @Volatile private var allowed = false
    @Volatile private var cancelled = false
    @Volatile private var stopped = false

    private data class Result(val message: String, val size: Long, val slice: CleanupSlice? = null)

    fun writing() = job == "cleanup"
    fun status(): String = listOf(
        "SQLite · automatic deletion ${if (policy.enabled) "on" else "off"} · ${job.ifEmpty { if (remainingRules > 0) "cleanup waiting" else "idle" }}",
        "$size · ${store.fault ?: health}. Deleted since start: $deleted. $last",
        report
    ).joinToString("\n")

    fun request(action: String): String {
        if (action == "health") return status()
        if (action == "cancel") {
            cancelled = true
            remainingRules = 0
            nextCleanup = clock() + interval
            return "Cancellation requested. Committed deletions remain. Next cleanup deferred one interval."
        }
        if (pending != null || stopped) return "Maintenance busy. Use /guardian database health"
        if (!allowed) return "Maintenance paused while server or storage is busy."
        if (action != "preview" && action !in checks) return "Unknown database check"
        if (action == "preview") report = "Preview pending. Check back after completion."
        submit(action)
        return "Started $action. Use /guardian database health for results."
    }

    private fun submit(action: String) {
        cancelled = false
        job = action
        val probe = if (action == "monitor" && policy.rules.isNotEmpty()) {
            policy.rules[monitorIndex].also { monitorIndex = (monitorIndex + 1) % policy.rules.size }
        } else null
        val index = ruleIndex
        val limit = minOf(16, batchLeft)
        val cutoffTime = roundTime
        pending = CompletableFuture.supplyAsync({
            val size = store.sizeBytes
            val start = clock()
            fun active() = !stopped && !cancelled && allowed
            when (action) {
                "monitor" -> {
                    fun available() = active() && clock() - start < TimeUnit.SECONDS.toNanos(2)
                    val metadata = store.verify("metadata", ::available)
                    val sample = probe?.let { store.monitor(it, ::available) }.orEmpty()
                    Result("$metadata $sample", size)
                }
                "cleanup" -> Result("", size, store.cleanup(rules[index], cutoffTime, limit, ::active))
                "preview" -> Result(store.preview(policy.rules, System.currentTimeMillis()) {
                    active() && clock() - start < TimeUnit.SECONDS.toNanos(15)
                }, size)
                else -> Result(store.verify(action) {
                    active() && (action != "metadata" || clock() - start < TimeUnit.SECONDS.toNanos(2))
                }, size)
            }
        }, executor)
    }

    fun tick(busy: Boolean, backlog: Boolean) {
        if (stopped) return
        val now = clock()
        if (policy.pauseWhenLagging && now - previous > 75_000_000L) resume = now + 5_000_000_000L
        previous = now
        allowed = !busy && !backlog && now >= resume
        pending?.let { task ->
            if (!task.isDone) return
            val action = job
            pending = null
            job = ""
            try {
                val result = task.join()
                val large = policy.warningGiB > 0 && result.size >= policy.warningGiB * 1073741824L
                if (large && !warned) log.warn("Guardian database exceeds {} GiB. Check disk space and retention settings.", policy.warningGiB)
                warned = large
                size = "${result.size / 1048576} MiB${if (large) " (size warning)" else ""}"
                when (action) {
                    "preview" -> { report = result.message; last = "Preview complete at ${Instant.now()}." }
                    "cleanup" -> {
                        result.slice?.let {
                            deleted += it.removed
                            if (it.removed > 0) report = "History changed. Run preview to refresh counts."
                        }
                        if (!cancelled) advance(result.slice, now)
                    }
                    else -> {
                        health = "${result.message} at ${Instant.now()}"
                        if (action != "monitor") last = result.message
                    }
                }
            } catch (failure: Exception) {
                val cause = failure.cause ?: failure
                if (action == "preview") report = "Preview unavailable. Retry when storage is quiet."
                if (cancelled || cause is CancellationException || cause is IllegalStateException && cause.message == "Purge authorization withdrawn") {
                    last = "$action interrupted by cancellation, load or scan limit"
                    if (action == "cleanup" && !cancelled) {
                        if (allowed && cause is CancellationException) {
                            // An expensive category must not starve the rest of this run.
                            skipped = true
                            advance(CleanupSlice(0, true), now)
                        }
                        nextSlice = now + TimeUnit.SECONDS.toNanos(30)
                    }
                } else {
                    last = "$action failed. Check server log."
                    if (action != "cleanup" && action != "preview") health = "$action failed. See server log."
                    if (action == "cleanup") {
                        suspended = true
                        remainingRules = 0
                        last += " Cleanup suspended until restart."
                    }
                    log.error("Guardian maintenance failed during {}", action, cause)
                }
            }
        }
        if (!allowed) return
        if (policy.monitoring && now >= nextHealth) {
            nextHealth = now + TimeUnit.MINUTES.toNanos(15)
            submit("monitor")
            return
        }
        if (!policy.enabled || suspended || rules.isEmpty() || store.fault != null) return
        if (remainingRules == 0 && now >= nextCleanup) {
            exhausted.clear()
            remainingRules = rules.size
            roundTime = System.currentTimeMillis()
            batchLeft = policy.batchSize
            batches = 0
            held = false
            skipped = false
        }
        if (remainingRules > 0 && now >= nextSlice) submit("cleanup")
    }

    private fun advance(slice: CleanupSlice?, now: Long) {
        nextSlice = now + 100_000_000L
        if (slice == null) return
        held = held || slice.protected
        batchLeft -= slice.removed.toInt()
        if (slice.exhausted && exhausted.add(ruleIndex)) remainingRules--
        if (batchLeft == 0) {
            batches++
            batchLeft = policy.batchSize
            nextSlice = now + TimeUnit.MILLISECONDS.toNanos(policy.pauseMs.toLong())
        }
        if (slice.exhausted || batchLeft == policy.batchSize) {
            do { ruleIndex = (ruleIndex + 1) % rules.size } while (remainingRules > 0 && ruleIndex in exhausted)
        }
        if (remainingRules == 0 || batches >= policy.maxBatches) {
            remainingRules = 0
            nextCleanup = now + interval
            last = "Cleanup completed." +
                (if (held) " Journal hold on block/item history." else "") +
                (if (skipped) " A scan exceeded its budget and was deferred." else "")
            log.info("{} Deleted since start: {}", last, deleted)
        }
    }

    fun stop(): CompletableFuture<Void> {
        stopped = true
        allowed = false
        val drained = CompletableFuture<Void>()
        executor.execute { drained.complete(null) }
        executor.shutdown()
        return drained
    }

    companion object {
        val checks = listOf("metadata", "blocks", "items", "inventory", "activity", "entities", "fluids", "full")
    }
}
