package bot.charlies.androiddesign.preview.app.server

import java.nio.file.Path
import java.util.concurrent.atomic.AtomicReference

/**
 * Owns persisted watchdog timeout and halt state in the shared [ServerRecord], scoping clears to
 * the repository whose exploration hash changed.
 */
internal class TimeoutLedger(
  val recordPath: Path,
  private val defaultRepoRoot: Path,
) {
  private val lastTimedOutJob = AtomicReference<Watchdog.ActiveJob?>(null)

  fun hasTimeout(contentHash: String, scope: CheckScope): Boolean {
    val rec = ServerPaths.readRecord(recordPath) ?: return false
    return rec.hasTimeout(contentHash, scope)
  }

  fun record(
    contentHash: String,
    scope: String,
    budgetMs: Long,
    repoRoot: String?,
    filter: CheckScope? = null,
  ) {
    val entry =
      TimeoutEntry(
        contentHash = contentHash,
        scope = scope,
        recordedAt = System.currentTimeMillis(),
        reason = "Exceeded $budgetMs ms budget",
        repoRoot = repoRoot ?: defaultRepoRoot.toString(),
        filter = filter,
      )
    ServerPaths.updateRecord(recordPath) { rec ->
      val updatedTimeouts =
        if (rec.timeouts.any { it.contentHash == entry.contentHash && it.scope == entry.scope }) {
          rec.timeouts
        } else {
          rec.timeouts + entry
        }
      rec.copy(timeouts = updatedTimeouts)
    }
  }

  fun clearIfHashChanged(repoRoot: Path, newHash: String) {
    val repoStr = repoRoot.toAbsolutePath().normalize().toString()
    ServerPaths.updateRecord(recordPath) { rec ->
      if (rec.timeouts.isEmpty()) {
        rec
      } else {
        val kept =
          rec.timeouts.filter {
            (it.repoRoot != null && it.repoRoot != repoStr) || it.contentHash == newHash
          }
        if (kept.size == rec.timeouts.size) rec else rec.copy(timeouts = kept, haltedAt = null)
      }
    }
  }

  fun recordWatchdogTimeout(job: Watchdog.ActiveJob) {
    lastTimedOutJob.set(job)
    record(job.contentHash, job.scope, job.budgetMs, job.repoRoot, job.filter)
  }

  fun recordWatchdogHalt(): Watchdog.ActiveJob? {
    val job = lastTimedOutJob.get() ?: return null
    val now = System.currentTimeMillis()
    ServerPaths.updateRecord(recordPath) { rec -> rec.copy(haltedAt = now) }
    return job
  }
}
