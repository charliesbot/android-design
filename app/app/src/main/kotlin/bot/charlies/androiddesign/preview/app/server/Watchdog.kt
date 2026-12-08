package bot.charlies.androiddesign.preview.app.server

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Daemon watchdog that bounds every server compile, 1-view render, and batch check against its
 * monotonic deadline (30 s cold first compile, 5 s warm compile and 1-view render, 15 s full batch
 * check). On timeout, invokes [onTimeout] to abort the active worker and recover; escalates to
 * [onHalt] only if the job stays wedged past [recoveryGraceMs].
 */
class Watchdog(
  private val coldBudgetMs: Long = COLD_BUDGET_MS,
  private val warmBudgetMs: Long = WARM_BUDGET_MS,
  private val pollIntervalMs: Long = 100L,
  private val recoveryGraceMs: Long = DEFAULT_RECOVERY_GRACE_MS,
  private val clockNanos: () -> Long = System::nanoTime,
  private val onTimeout: (ActiveJob) -> Unit,
  private val onHalt: () -> Unit = { Runtime.getRuntime().halt(1) },
) {
  data class ActiveJob(
    val contentHash: String,
    val scope: String,
    val budgetMs: Long,
    val startedAtMs: Long,
    val repoRoot: String? = null,
    val filter: CheckScope? = null,
    val startedAtNanos: Long = System.nanoTime(),
    val jobThread: Thread = Thread.currentThread(),
    val timedOut: AtomicBoolean = AtomicBoolean(false),
    val timedOutAtNanos: AtomicLong = AtomicLong(0L),
    val finished: AtomicBoolean = AtomicBoolean(false),
  )

  private val active = AtomicReference<ActiveJob?>(null)
  private val running = AtomicBoolean(false)
  private val halted = AtomicBoolean(false)
  @Volatile private var thread: Thread? = null

  fun start() {
    if (!running.compareAndSet(false, true)) return
    val t =
      Thread(
        {
          while (running.get()) {
            val current = active.get()
            if (current != null && !current.finished.get() && !halted.get()) {
              val nowNanos = clockNanos()
              val elapsedMs = (nowNanos - current.startedAtNanos) / 1_000_000L
              if (elapsedMs > current.budgetMs) {
                if (!current.timedOut.get()) {
                  synchronized(current) {
                    if (!current.finished.get() && current.timedOut.compareAndSet(false, true)) {
                      current.timedOutAtNanos.set(nowNanos)
                      runCatching { onTimeout(current) }
                    }
                  }
                } else if (!current.finished.get()) {
                  val overGraceMs = (nowNanos - current.timedOutAtNanos.get()) / 1_000_000L
                  if (overGraceMs >= recoveryGraceMs && halted.compareAndSet(false, true)) {
                    onHalt()
                    break
                  }
                }
              }
            }
            try {
              Thread.sleep(pollIntervalMs)
            } catch (_: InterruptedException) {
              break
            }
          }
        },
        "android-design-watchdog",
      )
    t.isDaemon = true
    thread = t
    t.start()
  }

  fun stop() {
    running.set(false)
    thread?.interrupt()
    thread = null
  }

  fun begin(
    contentHash: String,
    scope: String,
    isCold: Boolean,
    repoRoot: String? = null,
    minBudgetMs: Long? = null,
    filter: CheckScope? = null,
  ): ActiveJob {
    val base = if (isCold) coldBudgetMs else warmBudgetMs
    val budget = if (minBudgetMs != null && base == warmBudgetMs) maxOf(base, minBudgetMs) else base
    val job =
      ActiveJob(
        contentHash = contentHash,
        scope = scope,
        budgetMs = budget,
        startedAtMs = System.currentTimeMillis(),
        repoRoot = repoRoot,
        filter = filter,
        startedAtNanos = clockNanos(),
        jobThread = Thread.currentThread(),
      )
    active.set(job)
    return job
  }

  fun end(job: ActiveJob) {
    job.finished.set(true)
    active.compareAndSet(job, null)
    synchronized(job) {}
  }

  inline fun <T> guard(
    contentHash: String,
    scope: String,
    isCold: Boolean,
    repoRoot: String? = null,
    minBudgetMs: Long? = null,
    filter: CheckScope? = null,
    block: () -> T,
  ): T {
    val token = begin(contentHash, scope, isCold, repoRoot, minBudgetMs, filter)
    try {
      val value = block()
      end(token)
      if (token.timedOut.get()) {
        throw SandboxWatchdogException("Timed out after ${token.budgetMs} ms (${token.scope})")
      }
      return value
    } catch (t: Throwable) {
      end(token)
      if (token.timedOut.get()) {
        if (t is SandboxWatchdogException) throw t
        throw SandboxWatchdogException("Timed out after ${token.budgetMs} ms (${token.scope})")
      }
      throw t
    } finally {
      end(token)
      if (token.timedOut.get()) {
        Thread.interrupted()
      }
    }
  }

  companion object {
    const val COLD_BUDGET_MS = 30_000L
    const val WARM_BUDGET_MS = 5_000L
    const val BATCH_BUDGET_MS = 15_000L
    const val DEFAULT_RECOVERY_GRACE_MS = 3_000L
  }
}
