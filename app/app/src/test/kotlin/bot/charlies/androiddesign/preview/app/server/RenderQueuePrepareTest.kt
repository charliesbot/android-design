package bot.charlies.androiddesign.preview.app.server

import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * A worker that must warm a fresh process pays that cost in [RenderWorker.prepare], outside the
 * server watchdog's job budget, so a cold start never halts the whole server.
 */
class RenderQueuePrepareTest {
  @Test
  fun `worker warmup runs outside the job watchdog budget`() {
    val root = createTempDirectory("queue-prepare-")
    val repo = root.resolve("repo").also { Files.createDirectories(it.resolve(".git")) }
    val source = repo.resolve("design/proposal.explore.kt")
    Files.createDirectories(source.parent)
    Files.writeString(source, "val x = 1\n")

    val halted = AtomicBoolean(false)
    val prepared = AtomicBoolean(false)
    val executor =
      CheckExecutor(
        InMemoryRenderWorker(
          name = RuntimeIdentity.BACKEND_LAYOUTLIB,
          onPrepare = { if (prepared.compareAndSet(false, true)) Thread.sleep(600L) },
          onCompile = {
            // Without prepare(), the first job pays the warmup inside its watchdog budget.
            if (prepared.compareAndSet(false, true)) Thread.sleep(600L)
          },
        ),
      )
    val watchdog =
      Watchdog(
        coldBudgetMs = 200L,
        warmBudgetMs = 200L,
        pollIntervalMs = 10L,
        onTimeout = {},
        onHalt = { halted.set(true) },
      )
    val queue =
      RenderQueue(rendersRoot = root.resolve("renders"), executor = executor, watchdog = watchdog)
    watchdog.start()
    queue.start()
    try {
      val entry =
        queue
          .submitCompile(repo, ContentHasher.snapshot(source), QueuePriority.AGENT)
          .get(10, TimeUnit.SECONDS)
      assertTrue(prepared.get(), "prepare() must run before the compile job")
      assertFalse(halted.get(), "warmup inside the job budget would halt the server")
      assertTrue(entry.contentHash.isNotEmpty())
    } finally {
      queue.stop()
      watchdog.stop()
      root.toFile().deleteRecursively()
    }
  }

  @Test
  fun `render queue survives spurious interrupt while waiting and watchdog synchronizes end with onTimeout`() {
    val root = createTempDirectory("queue-interrupt-")
    val repo = root.resolve("repo").also { Files.createDirectories(it.resolve(".git")) }
    val source = repo.resolve("design/proposal.explore.kt")
    Files.createDirectories(source.parent)
    Files.writeString(source, "val x = 1\n")

    val executor = CheckExecutor(InMemoryRenderWorker(name = RuntimeIdentity.BACKEND_LAYOUTLIB))
    val queue = RenderQueue(rendersRoot = root.resolve("renders"), executor = executor)
    queue.start()
    try {
      val queueThread =
        assertNotNull(
          Thread.getAllStackTraces().keys.firstOrNull { it.name == "android-design-render-queue" },
          "Expected active render queue thread",
        )
      queueThread.interrupt()
      Thread.sleep(50L)
      assertTrue(queueThread.isAlive, "Queue thread must survive interrupts while running")

      val entry =
        queue
          .submitCompile(repo, ContentHasher.snapshot(source), QueuePriority.AGENT)
          .get(5, TimeUnit.SECONDS)
      assertTrue(entry.contentHash.isNotEmpty())
    } finally {
      queue.stop()
      root.toFile().deleteRecursively()
    }

    val timeoutStarted = CountDownLatch(1)
    val releaseTimeout = CountDownLatch(1)
    val timeoutCalls = AtomicInteger(0)
    val wd =
      Watchdog(
        coldBudgetMs = 50L,
        warmBudgetMs = 50L,
        pollIntervalMs = 10L,
        onTimeout = {
          timeoutCalls.incrementAndGet()
          timeoutStarted.countDown()
          releaseTimeout.await(2, TimeUnit.SECONDS)
        },
        onHalt = {},
      )
    wd.start()
    try {
      val job = wd.begin("h1", "compile", isCold = true)
      assertTrue(timeoutStarted.await(2, TimeUnit.SECONDS))
      val endDone = CountDownLatch(1)
      Thread {
        wd.end(job)
        endDone.countDown()
      }
        .start()
      assertFalse(
        endDone.await(150, TimeUnit.MILLISECONDS),
        "Watchdog.end must wait for in-flight onTimeout to complete before returning",
      )
      releaseTimeout.countDown()
      assertTrue(endDone.await(2, TimeUnit.SECONDS))
      assertEquals(1, timeoutCalls.get())
    } finally {
      releaseTimeout.countDown()
      wd.stop()
    }
  }
}
