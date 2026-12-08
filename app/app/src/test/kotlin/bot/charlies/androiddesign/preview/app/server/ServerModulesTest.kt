package bot.charlies.androiddesign.preview.app.server

import bot.charlies.androiddesign.preview.app.cli.RenderEntry
import bot.charlies.androiddesign.preview.domain.ViewCheck
import bot.charlies.androiddesign.preview.domain.design.DesignSystemResolver
import bot.charlies.androiddesign.preview.model.BoardMeta
import bot.charlies.androiddesign.preview.model.BoardSurface
import bot.charlies.androiddesign.preview.model.Brightness
import bot.charlies.androiddesign.preview.model.DirectionMeta
import bot.charlies.androiddesign.preview.model.TargetAddress
import bot.charlies.androiddesign.preview.model.Views
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ServerModulesTest {
  private fun compileEntry(sourcePath: Path, contentHash: String): CompileEntry =
    CompileEntry(
      sourcePath = sourcePath,
      designPath = null,
      contentHash = contentHash,
      loaded =
        LoadedExploration(
          sourcePath = sourcePath,
          designPath = null,
          designTheme = null,
          designSystem = DesignSystemResolver.resolve(null, null),
          compileMs = 5L,
          errors = emptyList(),
        ),
      fromCache = false,
      compileCountAtLoad = 1,
      repoRoot = sourcePath.parent,
      surface = BoardSurface.Phone,
      boardName = "Board",
      boardMeta =
        BoardMeta(
          surface = "phone",
          boardName = "Board",
          directions = listOf(DirectionMeta("Editorial", "phone", "home", listOf("home"))),
          views = listOf(Views.Compact),
        ),
    )

  private fun artifact(viewName: String, pass: Boolean = true): RenderArtifact {
    val view = Views.byName(viewName) ?: Views.Compact
    val check = ViewCheck(pass = pass)
    val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3)
    return RenderArtifact(
      direction = "Editorial",
      screen = "home",
      overlay = null,
      view = view,
      densityScale = CheckExecutor.CHECK_DENSITY_SCALE,
      artifactName = "home",
      pass = pass,
      renderMs = 4L,
      check = check,
      layout = null,
      tree = null,
      pngPath = null,
      endPngPath = null,
      pngBytes = png,
      endPngBytes = null,
      pngSha256 = ContentHasher.sha256Hex(png),
      entry = RenderEntry.of("home", view.name, null, check, brightness = view.brightness),
    )
  }

  @Test
  fun `BoardSessionStore deduplicates merged renders by address, persists, and isolates repos`() {
    val tmp = createTempDirectory("board-store-")
    val events = CopyOnWriteArrayList<Triple<String?, String, String>>()
    val repoA = tmp.resolve("repoA").also { Files.createDirectories(it) }
    val repoB = tmp.resolve("repoB").also { Files.createDirectories(it) }
    val sourceA =
      repoA.resolve("A.explore.kt").also { Files.writeString(it, "val preview = Unit\n") }
    val sourceB =
      repoB.resolve("B.explore.kt").also { Files.writeString(it, "val preview = Unit\n") }
    val cacheRoot = tmp.resolve("cache")
    val restored = CopyOnWriteArrayList<String>()

    val store =
      BoardSessionStore(
        repoRoot = repoA,
        cacheRoot = cacheRoot,
        boardUrlForRepoId = { rid -> "http://127.0.0.1:0/?repo=${rid.orEmpty()}" },
        broadcastSse = { rid, ev, json -> events += Triple(rid, ev, json) },
        hasBoardListeners = { true },
        onRestoredSource = { rid, src, _ -> restored += "$rid:${src.fileName}" },
      )
    try {
      val stateA = store.getOrCreateRepo(repoA)
      stateA.activeSourcePath = sourceA
      val stateB = store.getOrCreateRepo(repoB)
      stateB.activeSourcePath = sourceB

      val addr = TargetAddress("Editorial", "home", null, "compact", Brightness.Light)
      val entryA = compileEntry(sourceA, "hash-a")
      store.publishBoard(
        state = stateA,
        entry = entryA,
        artifacts = listOf(artifact("compact", pass = false)),
        staleViews = listOf(addr),
        compileCount = 1,
      )
      store.mergeRenderedView(repoA, "hash-a", artifact("compact", pass = true), compileCount = 1)

      val payloadA = assertNotNull(store.getBoardPayload(stateA.repoId))
      assertEquals(1, payloadA.renders.size)
      assertTrue(payloadA.renders.single().pass)
      assertTrue(payloadA.staleViews.isEmpty())

      val entryB = compileEntry(sourceB, "hash-b")
      store.publishBoard(stateB, entryB, listOf(artifact("compact")), emptyList(), compileCount = 2)

      // Fresh BoardSessionStore restores persisted payloadA from disk without leaking repoB.
      val restoredStore =
        BoardSessionStore(
          repoRoot = repoA,
          cacheRoot = cacheRoot,
          boardUrlForRepoId = { rid -> "http://127.0.0.1:0/?repo=${rid.orEmpty()}" },
          broadcastSse = { _, _, _ -> },
          hasBoardListeners = { false },
          onRestoredSource = { rid, src, _ -> restored += "$rid:${src.fileName}" },
        )
      val reloadedA = assertNotNull(restoredStore.getBoardPayload(stateA.repoId))
      assertEquals("hash-a", reloadedA.contentHash)
      assertEquals(1, reloadedA.renders.size)
      assertTrue(restored.any { it.endsWith(":A.explore.kt") })
    } finally {
      tmp.toFile().deleteRecursively()
    }
  }

  @Test
  fun `LiveUpdateScheduler coalesces pending async updates and swallows host errors`() {
    val tmp = createTempDirectory("live-sched-")
    val source = tmp.resolve("A.explore.kt").also { Files.writeString(it, "val preview = Unit\n") }
    val entry = compileEntry(source, "hash-1")
    val firstEntered = CountDownLatch(1)
    val releaseFirst = CountDownLatch(1)
    val thirdApplied = CountDownLatch(1)
    val applied = CopyOnWriteArrayList<String>()

    val host =
      object : LiveSessionHost {
        override val isActive: Boolean = true
        override val deviceSerial: String = "emu-1"
        override val adbForwardPort: Int = 1234

        override fun startSession(
          serial: String?,
          avd: String?,
          entry: CompileEntry?,
          update: LivePreviewUpdate?,
        ): LiveSessionStartResult = LiveSessionStartResult.Ready("emu-1", 1234)

        override fun updateIfActive(entry: CompileEntry, update: LivePreviewUpdate) {
          when (update.screenId) {
            "s1" -> {
              firstEntered.countDown()
              releaseFirst.await(5, TimeUnit.SECONDS)
              applied += "s1"
            }
            "s3" -> {
              applied += "s3"
              thirdApplied.countDown()
            }
            "fail" -> throw IOException("device disconnected")
            else -> applied += update.screenId.orEmpty()
          }
        }
      }

    val scheduler = LiveUpdateScheduler(host) { true }
    try {
      scheduler.scheduleAsync(entry, LivePreviewUpdate("Editorial", "s1", null))
      assertTrue(firstEntered.await(2, TimeUnit.SECONDS))

      // Coalesce s2 -> s3 while s1 occupies the single executor thread; s2 is overwritten by s3.
      scheduler.scheduleAsync(entry, LivePreviewUpdate("Editorial", "s2", null))
      scheduler.scheduleAsync(entry, LivePreviewUpdate("Editorial", "s3", null))
      releaseFirst.countDown()
      assertTrue(thirdApplied.await(2, TimeUnit.SECONDS))

      scheduler.runSync(entry, LivePreviewUpdate("Editorial", "fail", null))
      scheduler.runSync(entry, LivePreviewUpdate("Editorial", "final", null))

      assertEquals(listOf("s1", "s3", "final"), applied)
    } finally {
      releaseFirst.countDown()
      scheduler.close()
      tmp.toFile().deleteRecursively()
    }
  }

  @Test
  fun `TimeoutLedger records once per hash and scope and clears per repository`() {
    val tmp = createTempDirectory("timeout-ledger-")
    val recordPath = tmp.resolve("server.json")
    val repoA = tmp.resolve("repoA").also { Files.createDirectories(it) }
    val repoB = tmp.resolve("repoB").also { Files.createDirectories(it) }
    ServerPaths.writeRecord(
      recordPath,
      ServerRecord(
        pid = 1L,
        port = 0,
        jarVersion = "test",
        startedAt = 1L,
        repoRoot = repoA.toString(),
        clientSecret = "s",
        viewToken = "v",
      ),
    )
    try {
      val ledger = TimeoutLedger(recordPath, repoA)
      val scope = CheckScope(direction = "Editorial", screen = null, view = "compact")
      ledger.record("hash-a1", scope.key, 200L, repoA.toString(), scope)
      ledger.record("hash-a1", scope.key, 200L, repoA.toString(), scope)
      ledger.record("hash-b1", "compile", 200L, repoB.toString(), null)

      val recAfterInsert = assertNotNull(ServerPaths.readRecord(recordPath))
      assertEquals(2, recAfterInsert.timeouts.size)
      assertTrue(ledger.hasTimeout("hash-a1", scope))
      assertFalse(ledger.hasTimeout("hash-a2", scope))

      ledger.clearIfHashChanged(repoA, "hash-a2")
      assertFalse(ledger.hasTimeout("hash-a1", scope))
      assertTrue(ledger.hasTimeout("hash-b1", CheckScope()))
    } finally {
      tmp.toFile().deleteRecursively()
    }
  }
}
