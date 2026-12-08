package bot.charlies.androiddesign.preview.app.server

import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicReference

/**
 * Serializes and coalesces [LiveSessionHost] updates onto a dedicated single daemon thread so check
 * and board responses never block on device transport I/O while explicit `live` updates remain
 * strictly ordered behind prior async work.
 */
internal class LiveUpdateScheduler(
  private val host: LiveSessionHost,
  private val isOperational: () -> Boolean,
) : AutoCloseable {
  private val executor = Executors.newSingleThreadExecutor { r ->
    Thread(r, "android-design-live-update").apply { isDaemon = true }
  }
  private val pendingUpdate = AtomicReference<Pair<CompileEntry, LivePreviewUpdate>?>(null)

  val isActive: Boolean
    get() = host.isActive

  val deviceSerial: String?
    get() = host.deviceSerial

  val adbForwardPort: Int?
    get() = host.adbForwardPort

  fun startSession(
    serial: String?,
    avd: String?,
    entry: CompileEntry?,
    update: LivePreviewUpdate?,
  ): LiveSessionStartResult = host.startSession(serial, avd, entry, update)

  fun scheduleAsync(entry: CompileEntry, update: LivePreviewUpdate) {
    if (!isOperational() || !host.isActive) return
    pendingUpdate.set(entry to update)
    runCatching {
      executor.execute {
        if (!isOperational() || !host.isActive) return@execute
        val next = pendingUpdate.getAndSet(null) ?: return@execute
        runCatching { host.updateIfActive(next.first, next.second) }
      }
    }
  }

  fun runSync(entry: CompileEntry, update: LivePreviewUpdate) {
    if (!isOperational() || !host.isActive) return
    pendingUpdate.set(null)
    val future =
      try {
        executor.submit {
          if (!isOperational() || !host.isActive) return@submit
          runCatching { host.updateIfActive(entry, update) }
        }
      } catch (_: RejectedExecutionException) {
        return
      }
    try {
      future.get()
    } catch (e: ExecutionException) {
      throw e.cause ?: e
    } catch (e: InterruptedException) {
      Thread.currentThread().interrupt()
      throw e
    }
  }

  override fun close() {
    runCatching { host.close() }
    pendingUpdate.set(null)
    executor.shutdownNow()
  }
}
