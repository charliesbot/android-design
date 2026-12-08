package bot.charlies.androiddesign.preview.app.server

import bot.charlies.androiddesign.preview.app.cli.RenderEntry
import bot.charlies.androiddesign.preview.app.cli.RenderReport
import bot.charlies.androiddesign.preview.domain.CheckError
import bot.charlies.androiddesign.preview.domain.ViewCheck
import bot.charlies.androiddesign.preview.model.BoardSurface
import bot.charlies.androiddesign.preview.model.Brightness
import bot.charlies.androiddesign.preview.model.DirectionMeta
import bot.charlies.androiddesign.preview.model.OverlayMeta
import bot.charlies.androiddesign.preview.model.PhoneSurface
import bot.charlies.androiddesign.preview.model.PreviewJson
import bot.charlies.androiddesign.preview.model.ViewSpec
import bot.charlies.androiddesign.preview.model.Views
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PreviewSessionCoordinatorTest {
  private fun simpleBoard(title: String = "Plates"): String =
    """
    import androidx.compose.foundation.layout.*
    import androidx.compose.material3.*
    import androidx.compose.ui.Modifier
    import androidx.compose.ui.platform.testTag
    import androidx.compose.ui.unit.dp
    import bot.charlies.androiddesign.preview.kit.*

    val preview = designBoard("$title", seed = 0xFFB5523BL, variant = PaletteVariant.TonalSpot) {
      direction("Editorial") {
        screen("home") {
          Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Text("$title")
            Button(
              onClick = {},
              modifier = Modifier.testTag(AD_PRIMARY_TAG).height(56.dp),
            ) {
              Text("Open")
            }
          }
        }
      }
      direction("Compact") {
        screen("home") {
          Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Text("Compact view")
            Button(
              onClick = {},
              modifier = Modifier.testTag(AD_PRIMARY_TAG).height(56.dp),
            ) {
              Text("Go")
            }
          }
        }
      }
    }
    """
      .trimIndent()

  private fun fakeWorker(
    compileCalls: AtomicInteger = AtomicInteger(0),
    directions: List<DirectionMeta> =
      listOf(
        DirectionMeta("Editorial", "phone", "home", listOf("home"), emptyList()),
        DirectionMeta("Compact", "phone", "home", listOf("home"), emptyList()),
      ),
    onCompile: ((ContentHasher.Snapshot) -> Unit)? = null,
    onRenderSingle: ((String, ViewSpec, Int) -> Unit)? = null,
    onAbortActiveJob: () -> Unit = {},
  ): InMemoryRenderWorker =
    InMemoryRenderWorker(
      name = RuntimeIdentity.BACKEND_LAYOUTLIB,
      boardName = "Plates",
      directions = directions,
      views = PhoneSurface.views,
      onCompile = { snapshot ->
        compileCalls.incrementAndGet()
        onCompile?.invoke(snapshot)
      },
      onRenderTarget = { target ->
        if (onRenderSingle != null) {
          val view = Views.byName(target.viewName) ?: Views.Compact
          onRenderSingle.invoke(target.direction, view, target.densityScale.toInt())
        }
      },
      onAbortActiveJob = onAbortActiveJob,
    )

  private fun seedRecord(coord: PreviewSessionCoordinator) {
    ServerPaths.writeRecord(
      coord.recordPath,
      ServerRecord(
        pid = ProcessHandle.current().pid(),
        port = 0,
        jarVersion = "test",
        startedAt = System.currentTimeMillis(),
        repoRoot = coord.defaultRepoRoot.toString(),
        clientSecret = "secret",
        viewToken = "view",
        backend = RuntimeIdentity.BACKEND_LAYOUTLIB,
      ),
    )
  }

  private class FakeLiveSessionHost(initialActive: Boolean = false) : LiveSessionHost {
    @Volatile override var isActive: Boolean = initialActive
    override val deviceSerial: String?
      get() = if (isActive) "emulator-5554" else null

    override val adbForwardPort: Int?
      get() = if (isActive) 38_420 else null

    val recordedUpdates = CopyOnWriteArrayList<LivePreviewUpdate>()
    val startRequests = CopyOnWriteArrayList<Triple<String?, String?, LivePreviewUpdate?>>()
    val closed = AtomicBoolean(false)
    var onUpdate: (CompileEntry, LivePreviewUpdate) -> Unit = { _, _ -> }
    var startResultProvider:
      (String?, String?, CompileEntry?, LivePreviewUpdate?) -> LiveSessionStartResult =
      { serial, _, _, _ ->
        isActive = true
        LiveSessionStartResult.Ready(serial ?: "emulator-5554", 38_420)
      }

    override fun startSession(
      serial: String?,
      avd: String?,
      entry: CompileEntry?,
      update: LivePreviewUpdate?,
    ): LiveSessionStartResult {
      startRequests += Triple(serial, avd, update)
      return startResultProvider(serial, avd, entry, update)
    }

    override fun updateIfActive(entry: CompileEntry, update: LivePreviewUpdate) {
      if (!isActive) return
      recordedUpdates += update
      onUpdate(entry, update)
    }

    override fun close() {
      closed.set(true)
      isActive = false
    }
  }

  private fun coordinatorFixture(
    tmp: Path,
    worker: RenderWorker =
      InMemoryRenderWorker(
        directions = listOf(DirectionMeta("Editorial", "phone", "home", listOf("home"))),
        views = PhoneSurface.views,
      ),
    liveSessionHost: LiveSessionHost = NoOpLiveSessionHost,
    coldBudgetMs: Long = Watchdog.COLD_BUDGET_MS,
    warmBudgetMs: Long = Watchdog.WARM_BUDGET_MS,
    watchdogRecoveryGraceMs: Long = Watchdog.DEFAULT_RECOVERY_GRACE_MS,
    onWatchdogHalt: () -> Unit = {},
    sseEvents: CopyOnWriteArrayList<Pair<String, String>> = CopyOnWriteArrayList(),
  ): PreviewSessionCoordinator {
    val repo = tmp.resolve("repo").also { Files.createDirectories(it.resolve(".git")) }
    return PreviewSessionCoordinator(
      repoRoot = repo,
      cacheRoot = tmp.resolve("cache"),
      coldBudgetMs = coldBudgetMs,
      warmBudgetMs = warmBudgetMs,
      worker = worker,
      liveSessionHost = liveSessionHost,
      onWatchdogHalt = onWatchdogHalt,
      enableFileWatcher = false,
      boardUrlForRepoId = { rid -> "http://127.0.0.1:0/?repo=${rid.orEmpty()}" },
      broadcastSse = { _, ev, json -> sseEvents += ev to json },
      hasBoardListeners = { sseEvents.isNotEmpty() },
      watchdogRecoveryGraceMs = watchdogRecoveryGraceMs,
    )
  }

  @Test
  fun `coordinator executes check, tree, boardFocus, and serialized override render without HTTP`() {
    val tmp = createTempDirectory("coord-unit-")
    val renderThreads = CopyOnWriteArrayList<String>()
    val worker =
      InMemoryRenderWorker(
        directions = listOf(DirectionMeta("Editorial", "phone", "home", listOf("home"))),
        views = PhoneSurface.views,
        onRenderTarget = { _ -> renderThreads += Thread.currentThread().name },
      )
    val coord = coordinatorFixture(tmp, worker = worker)
    coord.start()
    try {
      val repo = coord.defaultRepoRoot
      val source =
        repo.resolve("design/board.explore.kt").also {
          Files.createDirectories(it.parent)
          Files.writeString(it, "val preview = Unit\n")
        }

      val checkOutcome =
        assertIs<CoordinatorOutcome.Success<CheckResponse>>(
          coord.check(
            CheckRequest(
              path = source.toString(),
              direction = "Editorial",
              view = "compact",
              repoRoot = repo.toString(),
            ),
          ),
        )
      assertEquals(200, checkOutcome.status)
      assertTrue(checkOutcome.payload.ok)

      val treeOutcome =
        assertIs<CoordinatorOutcome.Success<TreeResponse>>(
          coord.tree(TreeRequest(path = source.toString(), view = "compact", maxDepth = 1)),
        )
      assertEquals("Editorial", treeOutcome.payload.direction)
      assertNotNull(treeOutcome.payload.tree)

      coord.boardFocus(
        null,
        BoardFocusRequest(direction = "Editorial", view = "compact", brightness = Brightness.Dark),
      )
      val callerThread = Thread.currentThread().name
      val overrideOutcome =
        assertIs<CoordinatorOutcome.Success<BoardRenderResponse>>(
          coord.boardRender(
            null,
            BoardRenderRequest(
              direction = "Editorial",
              view = "compact",
              brightness = Brightness.Dark,
              seed = "#123456",
            ),
          ),
        )
      assertEquals(200, overrideOutcome.status)
      assertEquals("compact", overrideOutcome.payload.view)
      assertEquals(Brightness.Dark, overrideOutcome.payload.brightness)
      assertTrue(renderThreads.isNotEmpty())
      assertTrue(
        renderThreads.all { it == "android-design-render-queue" },
        "All renders including renderOverride must execute on the queue thread, got $renderThreads (caller=$callerThread)",
      )
      assertNotEquals(callerThread, renderThreads.last())

      // Scoped dark check caches (compact, Dark) in RenderQueue; boardRender without seed/variant
      // reuses that cache without invoking the worker again.
      val darkCheck =
        assertIs<CoordinatorOutcome.Success<CheckResponse>>(
          coord.check(
            CheckRequest(
              path = source.toString(),
              direction = "Editorial",
              view = "compact",
              brightness = Brightness.Dark,
              repoRoot = repo.toString(),
            ),
          ),
        )
      assertEquals(200, darkCheck.status)
      val batchCountBeforeBoard = worker.renderBatchCount.get()
      val cachedBoardOutcome =
        assertIs<CoordinatorOutcome.Success<BoardRenderResponse>>(
          coord.boardRender(
            null,
            BoardRenderRequest(
              direction = "Editorial",
              view = "compact",
              brightness = Brightness.Dark,
            ),
          ),
        )
      assertEquals(200, cachedBoardOutcome.status)
      assertEquals(Brightness.Dark, cachedBoardOutcome.payload.brightness)
      assertEquals(
        batchCountBeforeBoard,
        worker.renderBatchCount.get(),
        "boardRender with brightness=Dark and no seed/variant override must hit RenderQueue cache",
      )
    } finally {
      coord.stop()
      tmp.toFile().deleteRecursively()
    }
  }

  @Test
  fun `queued renderOverride is protected by Watchdog and recovers via worker abort`() {
    val tmp = createTempDirectory("coord-override-watchdog-")
    val halted = AtomicBoolean(false)
    val entered = CountDownLatch(1)
    val release = CountDownLatch(1)
    val worker =
      InMemoryRenderWorker(
        directions = listOf(DirectionMeta("Editorial", "phone", "home", listOf("home"))),
        views = PhoneSurface.views,
        onRenderTarget = { target ->
          if (target.seedOverride == "#ABCDEF") {
            entered.countDown()
            try {
              release.await(5, TimeUnit.SECONDS)
            } catch (_: InterruptedException) {
              // Aborted by watchdog.
            }
          }
        },
        onAbortActiveJob = { release.countDown() },
      )
    val coord =
      coordinatorFixture(
        tmp,
        worker = worker,
        coldBudgetMs = 2_000L,
        warmBudgetMs = 150L,
        onWatchdogHalt = { halted.set(true) },
      )
    coord.start()
    try {
      val repo = coord.defaultRepoRoot
      val source =
        repo.resolve("design/board.explore.kt").also {
          Files.createDirectories(it.parent)
          Files.writeString(it, "val preview = Unit\n")
        }
      assertIs<CoordinatorOutcome.Success<CheckResponse>>(
        coord.check(
          CheckRequest(path = source.toString(), direction = "Editorial", view = "compact"),
        ),
      )
      val outcome =
        coord.boardRender(
          null,
          BoardRenderRequest(direction = "Editorial", view = "compact", seed = "#ABCDEF"),
        )
      val failure = assertIs<CoordinatorOutcome.Failure>(outcome)
      assertEquals(504, failure.status)
      assertEquals("timeout", failure.error.error)
      assertEquals(1, worker.abortCount.get(), "Watchdog must abort active worker job")
      assertFalse(halted.get(), "Recoverable override timeout must not halt coordinator")

      val nextOutcome =
        assertIs<CoordinatorOutcome.Success<BoardRenderResponse>>(
          coord.boardRender(
            null,
            BoardRenderRequest(direction = "Editorial", view = "compact", seed = "#123456"),
          ),
        )
      assertEquals(200, nextOutcome.status)
    } finally {
      release.countDown()
      coord.stop()
      tmp.toFile().deleteRecursively()
    }
  }

  @Test
  fun `content-hash cache hits reuse compile and scoped vs full image policy works`() {
    val tmp = createTempDirectory("coord-cache-")
    val compileCalls = AtomicInteger(0)
    val coord = coordinatorFixture(tmp, worker = fakeWorker(compileCalls = compileCalls))
    coord.start()
    try {
      val repo = coord.defaultRepoRoot
      val source = repo.resolve("board.explore.kt").also { Files.writeString(it, simpleBoard()) }

      val req1 = CheckRequest(path = source.toString(), direction = "Editorial", view = "compact")
      val out1 = assertIs<CoordinatorOutcome.Success<CheckResponse>>(coord.check(req1))
      assertEquals(200, out1.status)
      val r1 = out1.payload
      assertTrue(r1.ok && r1.valid && r1.pass && r1.scoped)
      assertFalse(r1.cached)
      assertEquals(1, compileCalls.get())
      assertEquals(1, r1.images.size)
      assertEquals(2, r1.images.single().density)
      assertTrue(Files.isRegularFile(Path.of(r1.images.single().path)))

      // Repeat identical scoped check hits content-hash cache (no recompile).
      val out2 = assertIs<CoordinatorOutcome.Success<CheckResponse>>(coord.check(req1))
      assertEquals(200, out2.status)
      val r2 = out2.payload
      assertTrue(r2.cached)
      assertEquals(1, compileCalls.get(), "unchanged hash must not recompile")
      assertEquals(r1.images.single().path, r2.images.single().path)

      // Full check on same hash still reuses compiled classes and returns 2x compact + large PNGs.
      val out3 =
        assertIs<CoordinatorOutcome.Success<CheckResponse>>(
          coord.check(CheckRequest(path = source.toString())),
        )
      assertEquals(200, out3.status)
      val r3 = out3.payload
      assertTrue(r3.ok && r3.pass && !r3.scoped)
      assertEquals(1, compileCalls.get(), "full check on same hash must reuse compile")
      assertTrue(r3.images.all { it.density == 2 })
      assertEquals(setOf("compact", "large"), r3.images.map { it.view }.toSet())
    } finally {
      coord.stop()
      tmp.toFile().deleteRecursively()
    }
  }

  @Test
  fun `failing full check caps returned PNGs at 2 and deduplicates identical bytes`() {
    val identicalPng = byteArrayOf(1, 2, 3, 4)
    val distinctPngA = byteArrayOf(10, 20, 30, 40)
    val distinctPngB = byteArrayOf(50, 60, 70, 80)

    val dummyCheck = ViewCheck(pass = false, errors = listOf(CheckError("line-length")))
    fun fakeArt(
      viewName: String,
      png: ByteArray,
      brightness: Brightness = Brightness.Light,
    ): RenderArtifact {
      val viewSpec = Views.all.first { it.name == viewName }.withBrightness(brightness)
      return RenderArtifact(
        direction = "Editorial",
        screen = "home",
        overlay = null,
        view = viewSpec,
        densityScale = 2,
        artifactName = "home",
        pass = false,
        renderMs = 10L,
        check = dummyCheck,
        layout = null,
        tree = null,
        pngPath = Path.of("/tmp/$viewName-${brightness.wire}.png"),
        endPngPath = null,
        pngBytes = png,
        endPngBytes = null,
        pngSha256 = ContentHasher.sha256Hex(png),
        entry = RenderEntry.of("home", viewName, null, dummyCheck, brightness = brightness),
      )
    }

    val selected =
      CheckImagePolicy.selectResponseImages(
        artifacts =
          listOf(
            fakeArt("medium", identicalPng),
            fakeArt("expanded", identicalPng),
            fakeArt("large", distinctPngA),
            fakeArt("compact", distinctPngB, Brightness.Dark),
          ),
        scoped = false,
        surface = BoardSurface.Phone,
        allPass = false,
      )
    assertEquals(listOf("medium", "large"), selected.map { it.view })
  }

  @Test
  fun `1-view queue preempts board remainder for agent requests and cancels stale jobs on new save`() {
    val tmp = createTempDirectory("coord-queue-")
    val repo = tmp.resolve("repo").also { Files.createDirectories(it) }
    val source = repo.resolve("board.explore.kt").also { Files.writeString(it, simpleBoard("V1")) }
    val snap1 = ContentHasher.snapshot(source)

    val firstRenderStarted = CountDownLatch(1)
    val releaseFirstRender = CountDownLatch(1)
    val order = CopyOnWriteArrayList<String>()

    val worker =
      fakeWorker(
        onRenderSingle = { direction, view, density ->
          order += "$direction/${view.name}@${density}x"
          if (order.size == 1) {
            firstRenderStarted.countDown()
            releaseFirstRender.await(5, TimeUnit.SECONDS)
          }
        },
      )

    val queue = RenderQueue(rendersRoot = tmp.resolve("renders"), executor = CheckExecutor(worker))
    queue.start()
    try {
      val entry1 = queue.submitCompile(snap1, QueuePriority.AGENT).get(5, TimeUnit.SECONDS)
      val dir = assertNotNull(entry1.boardMeta).directions.first().name
      val views = assertNotNull(entry1.boardMeta).views

      val rem0 =
        queue.submitSingleRender(
          entry1,
          dir,
          "home",
          "home",
          null,
          views[0],
          2,
          null,
          QueuePriority.BOARD_REMAINDER,
        )
      assertTrue(firstRenderStarted.await(5, TimeUnit.SECONDS))
      val rem1 =
        queue.submitSingleRender(
          entry1,
          dir,
          "home",
          "home",
          null,
          views[1],
          2,
          null,
          QueuePriority.BOARD_REMAINDER,
        )
      val rem2 =
        queue.submitSingleRender(
          entry1,
          dir,
          "home",
          "home",
          null,
          views[2],
          2,
          null,
          QueuePriority.BOARD_REMAINDER,
        )

      val agentJob =
        queue.submitSingleRender(
          entry1,
          dir,
          "home",
          "home",
          null,
          views[3],
          1,
          null,
          QueuePriority.AGENT,
        )

      queue.cancelStaleJobs(source, "newer-hash-2")
      releaseFirstRender.countDown()

      assertNotNull(rem0.get(5, TimeUnit.SECONDS))
      assertNotNull(agentJob.get(5, TimeUnit.SECONDS))
      assertTrue(
        rem1.isCompletedExceptionally,
        "queued remainder job should be cancelled on newer save",
      )
      assertTrue(
        rem2.isCompletedExceptionally,
        "queued remainder job should be cancelled on newer save",
      )
      assertEquals(listOf("Editorial/compact@2x", "Editorial/large@1x"), order)
    } finally {
      queue.stop()
      tmp.toFile().deleteRecursively()
    }
  }

  @Test
  fun `watchdog recovers from slow compile without halting server and clears timeout on edit`() {
    val tmp = createTempDirectory("coord-watchdog-")
    val halted = AtomicBoolean(false)
    val releaseSlow = CountDownLatch(1)
    val compileAttempt = AtomicInteger(0)

    val worker =
      InMemoryRenderWorker(
        name = RuntimeIdentity.BACKEND_LAYOUTLIB,
        directions =
          listOf(DirectionMeta("Editorial", "phone", "home", listOf("home"), emptyList())),
        views = PhoneSurface.views,
        onCompile = {
          if (compileAttempt.incrementAndGet() == 1) {
            try {
              releaseSlow.await(5, TimeUnit.SECONDS)
            } catch (_: InterruptedException) {
              // Expected when watchdog aborts the timed-out job.
            }
          }
        },
        onAbortActiveJob = { releaseSlow.countDown() },
      )
    val coord =
      coordinatorFixture(
        tmp,
        worker = worker,
        coldBudgetMs = 200L,
        warmBudgetMs = 200L,
        watchdogRecoveryGraceMs = 2_000L,
        onWatchdogHalt = { halted.set(true) },
      )
    seedRecord(coord)
    coord.start()
    try {
      val repo = coord.defaultRepoRoot
      val source =
        repo.resolve("slow.explore.kt").also { Files.writeString(it, simpleBoard("Slow")) }
      val req = CheckRequest(path = source.toString(), direction = "Editorial", view = "compact")

      val out1 = assertIs<CoordinatorOutcome.Success<CheckResponse>>(coord.check(req))
      assertEquals(200, out1.status)
      assertFalse(out1.payload.ok)
      assertEquals("timeout", out1.payload.error)
      assertFalse(halted.get(), "Recoverable watchdog timeout must not halt coordinator")

      val status = coord.status(null, 0, 0L, null)
      assertEquals("layoutlib", status.backend)

      val updatedRecord = assertNotNull(ServerPaths.readRecord(coord.recordPath))
      assertTrue(updatedRecord.timeouts.isNotEmpty(), "timeout must be recorded in server record")
      assertNull(updatedRecord.haltedAt, "recoverable timeout must not set haltedAt")

      // Next check for the exact same content hash fast-fails with error="timeout".
      val out2 = assertIs<CoordinatorOutcome.Success<CheckResponse>>(coord.check(req))
      assertEquals(200, out2.status)
      assertFalse(out2.payload.ok)
      assertEquals("timeout", out2.payload.error)

      // Editing the file clears the timeout and succeeds on the same coordinator.
      Files.writeString(source, simpleBoard("Recovered"))
      val out3 = assertIs<CoordinatorOutcome.Success<CheckResponse>>(coord.check(req))
      assertEquals(200, out3.status)
      assertTrue(out3.payload.ok && out3.payload.pass, "Edited file should recover")
    } finally {
      releaseSlow.countDown()
      coord.stop()
      tmp.toFile().deleteRecursively()
    }
  }

  @Test
  fun `watchdog invokes onWatchdogHalt only when job remains wedged past recovery grace`() {
    val tmp = createTempDirectory("coord-watchdog-halt-")
    val haltedLatch = CountDownLatch(1)
    val releaseWedge = CountDownLatch(1)
    val worker =
      fakeWorker(
        directions =
          listOf(DirectionMeta("Editorial", "phone", "home", listOf("home"), emptyList())),
        onCompile = {
          val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
          while (releaseWedge.count > 0 && System.nanoTime() < deadline) {
            try {
              releaseWedge.await(100, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
              // Intentionally swallowed to test recoveryGraceMs escalation.
            }
          }
        },
      )
    val coord =
      coordinatorFixture(
        tmp,
        worker = worker,
        coldBudgetMs = 150L,
        warmBudgetMs = 150L,
        watchdogRecoveryGraceMs = 250L,
        onWatchdogHalt = {
          haltedLatch.countDown()
          releaseWedge.countDown()
        },
      )
    seedRecord(coord)
    coord.start()
    try {
      val repo = coord.defaultRepoRoot
      val source =
        repo.resolve("wedged.explore.kt").also { Files.writeString(it, simpleBoard("Wedge")) }
      coord.check(CheckRequest(path = source.toString(), direction = "Editorial", view = "compact"))
      assertTrue(
        haltedLatch.await(5, TimeUnit.SECONDS),
        "watchdog must escalate to onWatchdogHalt when job ignores abort past grace",
      )
      val updatedRecord = assertNotNull(ServerPaths.readRecord(coord.recordPath))
      assertNotNull(updatedRecord.haltedAt)
    } finally {
      releaseWedge.countDown()
      coord.stop()
      tmp.toFile().deleteRecursively()
    }
  }

  @Test
  fun `superseded submitSingleRender is rejected and does not overwrite newer FileHashCache`() {
    val tmp = createTempDirectory("coord-queue-race-")
    val repo = tmp.resolve("repo").also { Files.createDirectories(it) }
    val source = repo.resolve("board.explore.kt").also { Files.writeString(it, simpleBoard("V1")) }
    val snap1 = ContentHasher.snapshot(source)
    val queue =
      RenderQueue(rendersRoot = tmp.resolve("renders"), executor = CheckExecutor(fakeWorker()))
    queue.start()
    try {
      val entry1 = queue.submitCompile(snap1, QueuePriority.AGENT).get(5, TimeUnit.SECONDS)
      Files.writeString(source, simpleBoard("V2"))
      val snap2 = ContentHasher.snapshot(source)
      queue.submitCompile(snap2, QueuePriority.AGENT).get(5, TimeUnit.SECONDS)

      assertTrue(queue.isCurrentHash(source, snap2.contentHash))
      assertFalse(queue.isCurrentHash(source, snap1.contentHash))

      val meta = assertNotNull(entry1.boardMeta)
      val staleRender =
        queue.submitSingleRender(
          entry = entry1,
          direction = meta.directions.first().name,
          screenId = "home",
          prefix = "home",
          overlayId = null,
          view = meta.views.first(),
          densityScale = 2,
          baseCheck = null,
          priority = QueuePriority.BOARD_REMAINDER,
        )
      assertTrue(staleRender.isCompletedExceptionally, "superseded hash render must fail/cancel")
      assertEquals(snap2.contentHash, queue.latestCompiled(source)?.contentHash)
    } finally {
      queue.stop()
      tmp.toFile().deleteRecursively()
    }
  }

  @Test
  fun `api render writes PNGs even after board render cached WebP for the same view`() {
    val tmp = createTempDirectory("coord-render-png-")
    val outDir = tmp.resolve("renders-out")
    val coord = coordinatorFixture(tmp, worker = fakeWorker())
    coord.start()
    val repo = coord.defaultRepoRoot
    val repoId = coord.defaultRepoId
    val source =
      repo.resolve("board.explore.kt").also { Files.writeString(it, simpleBoard("WebP")) }
    try {
      val chkOut =
        assertIs<CoordinatorOutcome.Success<CheckResponse>>(
          coord.check(
            CheckRequest(
              path = source.toString(),
              direction = "Editorial",
              view = "compact",
              brightness = Brightness.Dark,
              repoRoot = repo.toString(),
            ),
          ),
        )
      assertEquals(200, chkOut.status)

      val boardOut =
        assertIs<CoordinatorOutcome.Success<BoardRenderResponse>>(
          coord.boardRender(
            repoId,
            BoardRenderRequest(
              repo = repoId,
              direction = "Editorial",
              screen = "home",
              view = "compact",
              brightness = Brightness.Dark,
            ),
          ),
        )
      assertEquals(200, boardOut.status)
      assertEquals("image/png", boardOut.payload.imageMime)

      val renderOut =
        assertIs<CoordinatorOutcome.Success<RenderResponse>>(
          coord.renderReport(
            RenderRequest(
              path = source.toString(),
              outDir = outDir.toString(),
              views = listOf("compact"),
              brightness = Brightness.Dark,
              repoRoot = repo.toString(),
            ),
          ),
        )
      assertEquals(200, renderOut.status)
      assertTrue(renderOut.payload.valid)
      assertTrue(Files.isRegularFile(outDir.resolve("report.json")))
      val pngBytes = Files.readAllBytes(outDir.resolve("Editorial__home-compact-dark.png"))
      assertEquals(
        listOf(0x89.toByte(), 0x50, 0x4E, 0x47),
        pngBytes.take(4),
        "Expected PNG signature",
      )
    } finally {
      coord.stop()
      tmp.toFile().deleteRecursively()
    }
  }

  @Test
  fun `api render executes all directions, views, and overlays in one view-grouped batch`() {
    val tmp = createTempDirectory("coord-render-batch-")
    val outDir = tmp.resolve("renders-out")
    val worker =
      fakeWorker(
        directions =
          listOf(
            DirectionMeta(
              name = "Editorial",
              surface = "phone",
              startScreen = "home",
              screens = listOf("home"),
              overlays = listOf(OverlayMeta("sheet", "home")),
            ),
            DirectionMeta(
              name = "Compact",
              surface = "phone",
              startScreen = "home",
              screens = listOf("home"),
              overlays = emptyList(),
            ),
          ),
      )
    val coord = coordinatorFixture(tmp, worker = worker)
    coord.start()
    val repo = coord.defaultRepoRoot
    val source =
      repo.resolve("board.explore.kt").also { Files.writeString(it, simpleBoard("Batch")) }
    try {
      val renderOut =
        assertIs<CoordinatorOutcome.Success<RenderResponse>>(
          coord.renderReport(
            RenderRequest(
              path = source.toString(),
              outDir = outDir.toString(),
              views = listOf("compact", "large"),
              repoRoot = repo.toString(),
            ),
          ),
        )
      assertEquals(200, renderOut.status)
      assertTrue(renderOut.payload.ok && renderOut.payload.valid && renderOut.payload.pass)

      assertEquals(1, worker.renderBatchCount.get())
      val sent = worker.recordedBatches.single()
      assertEquals(
        listOf(
          "Editorial/base/compact",
          "Compact/base/compact",
          "Editorial/sheet/compact",
          "Editorial/base/large",
          "Compact/base/large",
          "Editorial/sheet/large",
        ),
        sent.map { "${it.direction}/${it.overlayId ?: "base"}/${it.viewName}" },
      )

      val report =
        PreviewJson.pretty.decodeFromString(
          RenderReport.serializer(),
          Files.readString(outDir.resolve("report.json")),
        )
      assertEquals(
        listOf(
          "Editorial__home/compact",
          "Editorial__home/large",
          "Editorial__home+sheet/compact",
          "Editorial__home+sheet/large",
          "Compact__home/compact",
          "Compact__home/large",
        ),
        report.renders.map { "${it.screen}/${it.view}" },
      )
    } finally {
      coord.stop()
      tmp.toFile().deleteRecursively()
    }
  }

  @Test
  fun `api check replies without blocking on slow active live host update`() {
    val tmp = createTempDirectory("coord-async-live-")
    val liveStarted = CountDownLatch(1)
    val releaseLive = CountDownLatch(1)
    val liveFinished = CountDownLatch(1)
    val liveHost =
      FakeLiveSessionHost(initialActive = true).apply {
        onUpdate = { _, _ ->
          liveStarted.countDown()
          releaseLive.await(5, TimeUnit.SECONDS)
          liveFinished.countDown()
        }
      }
    val coord =
      coordinatorFixture(
        tmp,
        worker =
          fakeWorker(
            directions =
              listOf(DirectionMeta("Editorial", "phone", "home", listOf("home"), emptyList())),
          ),
        liveSessionHost = liveHost,
      )
    coord.start()
    val repo = coord.defaultRepoRoot
    val source =
      repo.resolve("board.explore.kt").also { Files.writeString(it, simpleBoard("AsyncLive")) }
    try {
      val checkOut =
        assertIs<CoordinatorOutcome.Success<CheckResponse>>(
          coord.check(
            CheckRequest(
              path = source.toString(),
              direction = "Editorial",
              view = "compact",
              repoRoot = repo.toString(),
            ),
          ),
        )
      assertEquals(200, checkOut.status)
      checkOut.afterSend()
      assertTrue(liveStarted.await(2, TimeUnit.SECONDS), "updateIfActive must be dispatched async")
      assertEquals(1L, liveFinished.count, "Check reply must not wait for updateIfActive")
      releaseLive.countDown()
      assertTrue(
        liveFinished.await(2, TimeUnit.SECONDS),
        "updateIfActive must complete asynchronously",
      )
      assertEquals("Editorial", liveHost.recordedUpdates.single().direction)
    } finally {
      releaseLive.countDown()
      coord.stop()
      tmp.toFile().deleteRecursively()
    }
  }

  @Test
  fun `explicit api live serializes after in-flight async scheduleLiveUpdate without being overwritten`() {
    val tmp = createTempDirectory("coord-live-serialize-")
    val asyncStarted = CountDownLatch(1)
    val releaseAsync = CountDownLatch(1)
    val appliedOrder = CopyOnWriteArrayList<String>()
    val liveHost =
      FakeLiveSessionHost(initialActive = true).apply {
        onUpdate = { _, update ->
          if (update.direction == "Editorial") {
            asyncStarted.countDown()
            releaseAsync.await(5, TimeUnit.SECONDS)
          }
          appliedOrder += update.direction.orEmpty()
        }
      }
    val coord = coordinatorFixture(tmp, worker = fakeWorker(), liveSessionHost = liveHost)
    coord.start()
    val repo = coord.defaultRepoRoot
    val source =
      repo.resolve("board.explore.kt").also { Files.writeString(it, simpleBoard("LiveOrder")) }
    val clientPool = Executors.newSingleThreadExecutor()
    try {
      val checkOut =
        assertIs<CoordinatorOutcome.Success<CheckResponse>>(
          coord.check(
            CheckRequest(
              path = source.toString(),
              direction = "Editorial",
              view = "compact",
              repoRoot = repo.toString(),
            ),
          ),
        )
      assertEquals(200, checkOut.status)
      checkOut.afterSend()
      assertTrue(
        asyncStarted.await(5, TimeUnit.SECONDS),
        "async updateIfActive should be in flight",
      )

      val liveFuture =
        clientPool.submit<CoordinatorOutcome<LiveFocusResponse>> {
          coord.liveUpdate(
            LiveFocusRequest(
              path = source.toString(),
              direction = "Compact",
              screen = "home",
              repoRoot = repo.toString(),
            ),
          )
        }
      Thread.sleep(100)
      assertFalse(
        liveFuture.isDone,
        "explicit liveUpdate must wait for in-flight async updateIfActive on LiveUpdateScheduler",
      )

      releaseAsync.countDown()
      val liveOut =
        assertIs<CoordinatorOutcome.Success<LiveFocusResponse>>(
          liveFuture.get(5, TimeUnit.SECONDS),
        )
      assertEquals(200, liveOut.status)
      assertEquals(
        listOf("Editorial", "Compact"),
        appliedOrder,
        "explicit liveUpdate must run strictly after in-flight async update and not be overwritten",
      )
    } finally {
      releaseAsync.countDown()
      clientPool.shutdownNow()
      coord.stop()
      tmp.toFile().deleteRecursively()
    }
  }

  @Test
  fun `live host remains inactive during check and focus until api live startLive activates it`() {
    val tmp = createTempDirectory("coord-lazy-live-")
    val liveHost = FakeLiveSessionHost(initialActive = false)
    val coord =
      coordinatorFixture(
        tmp,
        worker =
          fakeWorker(
            directions =
              listOf(DirectionMeta("Editorial", "phone", "home", listOf("home"), emptyList())),
          ),
        liveSessionHost = liveHost,
      )
    coord.start()
    val repo = coord.defaultRepoRoot
    val source =
      repo.resolve("board.explore.kt").also { Files.writeString(it, simpleBoard("LazyLive")) }
    try {
      val checkOut =
        assertIs<CoordinatorOutcome.Success<CheckResponse>>(
          coord.check(
            CheckRequest(
              path = source.toString(),
              direction = "Editorial",
              view = "compact",
              repoRoot = repo.toString(),
            ),
          ),
        )
      assertEquals(200, checkOut.status)
      checkOut.afterSend()
      assertFalse(liveHost.isActive)
      assertTrue(liveHost.startRequests.isEmpty())
      assertTrue(liveHost.recordedUpdates.isEmpty())

      val statusBefore = coord.status(null, 0, 0L, null)
      assertNull(statusBefore.deviceSerial)
      assertNull(statusBefore.adbForwardPort)

      val startOut =
        assertIs<CoordinatorOutcome.Success<LiveFocusResponse>>(
          coord.liveUpdate(
            LiveFocusRequest(
              path = source.toString(),
              direction = "Editorial",
              screen = "home",
              repoRoot = repo.toString(),
              avd = "Pixel_10_Pro_XL",
              startLive = true,
            ),
          ),
        )
      assertEquals(200, startOut.status)
      assertTrue(liveHost.isActive)
      assertEquals(1, liveHost.startRequests.size)
      assertEquals("Pixel_10_Pro_XL", liveHost.startRequests.single().second)

      val statusAfter = coord.status(null, 0, 0L, null)
      assertEquals("emulator-5554", statusAfter.deviceSerial)
      assertEquals(38_420, statusAfter.adbForwardPort)
    } finally {
      coord.stop()
      assertTrue(liveHost.closed.get(), "coordinator.stop() must close LiveSessionHost")
      tmp.toFile().deleteRecursively()
    }
  }

  @Test
  fun `board render, focus, and api live stay 200 when active LiveSessionHost throws on update`() {
    val tmp = createTempDirectory("coord-live-disconnect-")
    val updateAttempted = CountDownLatch(2)
    val liveHost =
      FakeLiveSessionHost(initialActive = true).apply {
        onUpdate = { _, _ ->
          updateAttempted.countDown()
          throw IOException("emulator closed")
        }
      }
    val coord =
      coordinatorFixture(
        tmp,
        worker =
          fakeWorker(
            directions =
              listOf(DirectionMeta("Editorial", "phone", "home", listOf("home"), emptyList())),
          ),
        liveSessionHost = liveHost,
      )
    coord.start()
    val repo = coord.defaultRepoRoot
    val repoId = coord.defaultRepoId
    val source =
      repo.resolve("board.explore.kt").also { Files.writeString(it, simpleBoard("LiveDisconnect")) }
    try {
      val checkOut =
        assertIs<CoordinatorOutcome.Success<CheckResponse>>(
          coord.check(
            CheckRequest(
              path = source.toString(),
              direction = "Editorial",
              view = "compact",
              repoRoot = repo.toString(),
            ),
          ),
        )
      assertEquals(200, checkOut.status)
      checkOut.afterSend()

      val boardOut =
        assertIs<CoordinatorOutcome.Success<BoardRenderResponse>>(
          coord.boardRender(
            repoId,
            BoardRenderRequest(
              repo = repoId,
              direction = "Editorial",
              screen = "home",
              view = "compact",
              brightness = Brightness.Dark,
            ),
          ),
        )
      assertEquals(200, boardOut.status)
      assertEquals("image/png", boardOut.payload.imageMime)

      coord.boardFocus(
        repoId,
        BoardFocusRequest(
          repo = repoId,
          direction = "Editorial",
          screen = "home",
          view = "compact",
          brightness = Brightness.Dark,
        ),
      )

      val liveOut =
        assertIs<CoordinatorOutcome.Success<LiveFocusResponse>>(
          coord.liveUpdate(
            LiveFocusRequest(
              path = source.toString(),
              direction = "Editorial",
              screen = "home",
              repoRoot = repo.toString(),
            ),
          ),
        )
      assertEquals(200, liveOut.status)
      assertTrue(updateAttempted.await(2, TimeUnit.SECONDS))
    } finally {
      coord.stop()
      tmp.toFile().deleteRecursively()
    }
  }
}
