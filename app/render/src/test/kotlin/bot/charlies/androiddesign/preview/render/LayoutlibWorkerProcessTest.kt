package bot.charlies.androiddesign.preview.render

import bot.charlies.androiddesign.preview.domain.ViewCheck
import bot.charlies.androiddesign.preview.domain.bootstrap.BootstrapMeta
import bot.charlies.androiddesign.preview.domain.layout.LayoutSummary
import bot.charlies.androiddesign.preview.domain.layout.ViewLayout
import bot.charlies.androiddesign.preview.model.Bounds
import bot.charlies.androiddesign.preview.model.ClassBundleCodec
import bot.charlies.androiddesign.preview.model.LayoutTree
import bot.charlies.androiddesign.preview.model.NavigationNodes
import bot.charlies.androiddesign.preview.model.ViewSpec
import bot.charlies.androiddesign.preview.model.Views
import bot.charlies.androiddesign.preview.model.WorkerBatchRequest
import bot.charlies.androiddesign.preview.model.WorkerCompileRequest
import bot.charlies.androiddesign.preview.model.WorkerCompileResponse
import bot.charlies.androiddesign.preview.model.WorkerPipeCodec
import bot.charlies.androiddesign.preview.model.WorkerRenderTarget
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32
import java.util.zip.Deflater
import javax.imageio.ImageIO
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class LayoutlibWorkerProcessTest {
  private val repoRoot: Path =
    Path.of(
      System.getProperty("adp.repo.root") ?: error("adp.repo.root system property missing"),
    )
  private val meta: BootstrapMeta by lazy { BootstrapMeta.locate() }

  private fun startWorker(): Process {
    val javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString()
    return ProcessBuilder(
        javaBin,
        "-Xmx2g",
        "-Djava.awt.headless=true",
        "-Djdk.attach.allowAttachSelf=true",
        "-XX:+EnableDynamicAgentLoading",
        "@${meta.workerCp}",
        "bot.charlies.androiddesign.preview.render.LayoutlibWorkerMainKt",
        "--bootstrap-dir",
        meta.bootstrapDir.toString(),
      )
      .redirectError(ProcessBuilder.Redirect.INHERIT)
      .start()
  }

  private fun <T> withWorker(block: (DataInputStream, DataOutputStream, Process) -> T): T {
    val proc = startWorker()
    try {
      val out = DataOutputStream(BufferedOutputStream(proc.outputStream, 65536))
      val inp = DataInputStream(BufferedInputStream(proc.inputStream, 65536))
      return block(inp, out, proc)
    } finally {
      runCatching { proc.outputStream.close() }
      if (!proc.waitFor(5, TimeUnit.SECONDS)) {
        proc.destroyForcibly()
      }
    }
  }

  private fun compileAndPreload(
    inp: DataInputStream,
    out: DataOutputStream,
    sourceFile: String,
    sourceText: String,
  ): WorkerCompileResponse {
    WorkerPipeCodec.writeCompileAndPreloadRequest(
      out,
      WorkerCompileRequest(fileName = sourceFile, sourceText = sourceText),
    )
    val compiled = WorkerPipeCodec.readCompileAndPreloadResponse(inp)
    assertTrue(compiled.response.ok, "COMPILE_AND_PRELOAD failed: ${compiled.response.error}")
    return compiled.response
  }

  private fun decodePng(bytes: ByteArray): java.awt.image.BufferedImage {
    assertTrue(bytes.size > 8, "Expected PNG bytes")
    assertEquals(0x89.toByte(), bytes[0])
    assertEquals(0x50.toByte(), bytes[1])
    assertEquals(0x4E.toByte(), bytes[2])
    assertEquals(0x47.toByte(), bytes[3])
    return checkNotNull(ImageIO.read(ByteArrayInputStream(bytes))) {
      "Worker frame payload must be decodable PNG"
    }
  }

  @Test
  fun `worker responds to ping and exits within 2 seconds when stdin closes`() {
    val proc = startWorker()
    try {
      val out = DataOutputStream(BufferedOutputStream(proc.outputStream, 65536))
      val inp = DataInputStream(BufferedInputStream(proc.inputStream, 65536))

      WorkerPipeCodec.writePingRequest(out)
      val ping = WorkerPipeCodec.readPingResponse(inp)
      assertTrue(ping.ok)
      assertTrue(ping.pid > 0)

      out.close()
      assertTrue(
        proc.waitFor(2, TimeUnit.SECONDS),
        "Worker did not exit within 2s after stdin closed",
      )
      assertEquals(0, proc.exitValue())
    } finally {
      if (proc.isAlive) proc.destroyForcibly()
    }
  }

  @Test
  fun `worker renders all 15 views of multiturn fixture with zero finding errors`() {
    val fixturePath = repoRoot.resolve("evals/multiturn_fixture/design/proposal.explore.kt")
    val sourceFile = fixturePath.fileName.toString()
    val sourceText = Files.readString(fixturePath)

    withWorker { inp, out, _ ->
      val compiled = compileAndPreload(inp, out, sourceFile, sourceText)
      val boardMeta = checkNotNull(compiled.boardMeta)

      val defaultPairs = boardMeta.surfaceSpec().defaultTargetsFor(boardMeta.views)
      val targets =
        boardMeta.directions.flatMap { dir ->
          val baseTargets =
            dir.screens.flatMap { screen ->
              defaultPairs.map { (view, brightness) ->
                WorkerRenderTarget(
                  direction = dir.name,
                  screen = screen,
                  viewName = view.name,
                  darkOverride = brightness.isDark,
                  includeFrame = false,
                )
              }
            }
          val overlayTargets =
            dir.overlays.flatMap { ovl ->
              val scr = ovl.screen ?: dir.startScreen
              defaultPairs.map { (view, brightness) ->
                WorkerRenderTarget(
                  direction = dir.name,
                  screen = scr,
                  viewName = view.name,
                  darkOverride = brightness.isDark,
                  overlayId = ovl.id,
                  includeFrame = false,
                )
              }
            }
          baseTargets + overlayTargets
        }

      assertEquals(15, targets.size, "Expected 15 phone-family targets in multiturn fixture")

      WorkerPipeCodec.writeRenderBatchRequest(
        out,
        classBundle = null,
        entryClass = compiled.entryClass,
        request =
          WorkerBatchRequest(
            classHash = compiled.classHash,
            entryClass = compiled.entryClass,
            sourceFile = sourceFile,
            sourceText = sourceText,
            targets = targets,
            explorationDir = fixturePath.parent.toString(),
          ),
      )
      val batch = WorkerPipeCodec.readRenderBatchResponse(inp)
      assertTrue(batch.response.ok, "Batch failed: ${batch.response.error}")
      assertEquals(15, batch.response.results.size)

      for (res in batch.response.results) {
        val check = ViewCheck.of(checkNotNull(res.tree))
        assertTrue(
          check.errors.isEmpty(),
          "Expected zero finding errors on ${res.direction}/${res.screen}/${res.viewName}/${res.brightness.wire}, got: ${check.errors}",
        )
      }
    }
  }

  @Test
  fun `a direction shell draws chrome outside the panes and list pane width sizes only the list`() {
    val trees =
      renderShellFixture(
        "list-detail-shell.explore.kt",
        listOf(
          Triple("Rail", "list", Views.Compact),
          Triple("Rail", "list", Views.Medium),
          Triple("Rail", "list", Views.Expanded),
          Triple("Rail", "list", Views.Large),
          Triple("Rail", "detail", Views.Expanded),
          Triple("Rail", "settings", Views.Expanded),
          Triple("Wide list", "detail", Views.Expanded),
          Triple("Wide list", "detail", Views.Large),
        ),
      )
    fun tree(direction: String, screen: String, view: String): LayoutTree =
      checkNotNull(trees[Triple(direction, screen, view)]) {
        "No render of $direction/$screen/$view"
      }

    // The fixture's shell shows the rail from medium up, and hides it on settings by screen id.
    assertNull(tree("Rail", "list", "compact").rail())
    for (view in listOf("medium", "expanded", "large")) {
      val rail = checkNotNull(tree("Rail", "list", view).rail()) { "No rail on $view" }
      assertBounds(0f, 96f, rail.bounds, "rail on $view")
    }
    assertNull(tree("Rail", "settings", "expanded").rail())

    // Panes take the width beside the rail: Material's 360 dp list on expanded, 412 dp on
    // large, then the 24 dp spacer and the detail pane (here the placeholder) to the edge.
    val expandedList = tree("Rail", "list", "expanded")
    assertBounds(96f, 360f, expandedList.paneRoot("list"), "expanded list pane")
    assertBounds(480f, 544f, expandedList.paneRoot("detail"), "expanded placeholder pane")
    assertBounds(96f, 412f, tree("Rail", "list", "large").paneRoot("list"), "large list pane")
    assertBounds(480f, 544f, tree("Rail", "detail", "expanded").paneRoot("detail"), "detail pane")

    // listPaneWidth sizes the list on every two-pane view; the detail pane keeps the rest.
    val wideExpanded = tree("Wide list", "detail", "expanded")
    assertBounds(96f, 400f, wideExpanded.paneRoot("list"), "wide expanded list pane")
    assertBounds(520f, 504f, wideExpanded.paneRoot("detail"), "wide expanded detail pane")
    val wideLarge = tree("Wide list", "detail", "large")
    assertBounds(96f, 400f, wideLarge.paneRoot("list"), "wide large list pane")
    assertBounds(520f, 760f, wideLarge.paneRoot("detail"), "wide large detail pane")

    // Two panes in the shell: the tagged placeholder is its own pane, and the shell's rail
    // stays out of the list pane's regions and FAB bucket.
    val twoPane = LayoutSummary.of(expandedList)
    assertEquals("NavigationRail", twoPane.nav)
    assertEquals(setOf("list", "detail"), twoPane.panes.keys)
    assertEquals(listOf("Text", "FloatingActionButton"), twoPane.regionTypes("list"))
    val fabErrors = ViewCheck.of(expandedList).errors.filter { it.rule == "one-fab" }
    assertTrue(fabErrors.isEmpty(), "Rail FAB shares a bucket with the list FAB: $fabErrors")

    // One pane in the shell on medium: the summary still reads the screen, not the shell.
    val onePane = LayoutSummary.of(tree("Rail", "list", "medium"))
    assertEquals("NavigationRail", onePane.nav)
    assertEquals(listOf("list"), onePane.panes.keys.toList())
    assertEquals(listOf("Text", "FloatingActionButton"), onePane.regionTypes("list"))
  }

  @Test
  fun `a NavigationSuiteScaffold shell switches bar to rail and keeps it outside both panes`() {
    val fixture = "navigation-suite-shell.explore.kt"
    val trees =
      renderShellFixture(
        fixture,
        listOf(
          Triple("List detail", "list", Views.Compact),
          Triple("List detail", "list", Views.Medium),
          Triple("List detail", "list", Views.Expanded),
          Triple("List detail", "list", Views.Large),
          Triple("Supporting", "main", Views.Compact),
          Triple("Supporting", "supporting", Views.Expanded),
          Triple("Supporting", "supporting", Views.Large),
        ),
      )
    fun tree(direction: String, screen: String, view: String): LayoutTree =
      checkNotNull(trees[Triple(direction, screen, view)]) {
        "No render of $direction/$screen/$view"
      }

    // The scaffold picks the bar on compact and the 96 dp rail from medium up, from the board's
    // window size; the summary names whichever it drew.
    for (screen in listOf("List detail" to "list", "Supporting" to "main")) {
      val compact = tree(screen.first, screen.second, "compact")
      assertNull(compact.rail())
      val bar = compact.nodes.single { it.type == NavigationNodes.BAR }
      assertEquals(923f, bar.bounds.y + bar.bounds.height, 0.5f, "bar sits at the bottom")
      assertEquals(NavigationNodes.BAR, LayoutSummary.of(compact).nav)
    }
    for (view in listOf("medium", "expanded", "large")) {
      val viewTree = tree("List detail", "list", view)
      assertBounds(0f, 96f, checkNotNull(viewTree.rail()) { "No rail on $view" }.bounds, view)
      assertEquals(NavigationNodes.RAIL, LayoutSummary.of(viewTree).nav)
    }

    // The library draws the bar and rail, so they point at the scaffold call in the exploration.
    val scaffoldLine =
      repoRoot
        .resolve("app/render/src/test/resources/fixtures/$fixture")
        .toFile()
        .readLines()
        .indexOfFirst { it.trim().startsWith("NavigationSuiteScaffold(") } + 1
    for (nav in
      listOf(
        tree("List detail", "list", "compact").nodes.single { it.type == NavigationNodes.BAR },
        checkNotNull(tree("List detail", "list", "expanded").rail()),
      )) {
      assertEquals(fixture, nav.sourceFile, "${nav.id} source file")
      assertEquals(scaffoldLine, nav.sourceLine, "${nav.id} source line")
    }

    // List-detail beside the rail, as with a hand-built rail shell.
    val expandedList = tree("List detail", "list", "expanded")
    assertBounds(96f, 360f, expandedList.paneRoot("list"), "expanded list pane")
    assertBounds(480f, 544f, expandedList.paneRoot("detail"), "expanded placeholder pane")
    assertEquals(setOf("list", "detail"), LayoutSummary.of(expandedList).panes.keys)

    // Supporting pane beside the rail: Material's 360 dp supporting pane on expanded and 412 dp
    // on large, after the main pane and the 24 dp spacer, with the rail in neither pane.
    val expandedSupporting = tree("Supporting", "supporting", "expanded")
    assertBounds(96f, 544f, expandedSupporting.paneRoot("main"), "expanded main pane")
    assertBounds(664f, 360f, expandedSupporting.paneRoot("supporting"), "expanded supporting pane")
    val largeSupporting = tree("Supporting", "supporting", "large")
    assertBounds(96f, 748f, largeSupporting.paneRoot("main"), "large main pane")
    assertBounds(868f, 412f, largeSupporting.paneRoot("supporting"), "large supporting pane")
    val supportingSummary = LayoutSummary.of(expandedSupporting)
    assertEquals(NavigationNodes.RAIL, supportingSummary.nav)
    assertEquals(setOf("main", "supporting"), supportingSummary.panes.keys)
    assertEquals(listOf("Text"), supportingSummary.regionTypes("main"))
    assertEquals(listOf("Text"), supportingSummary.regionTypes("supporting"))
  }

  /** Compiles a shell fixture and renders [requested] views, keyed by direction, screen, view. */
  private fun renderShellFixture(
    fixture: String,
    requested: List<Triple<String, String, ViewSpec>>,
  ): Map<Triple<String, String, String>, LayoutTree> {
    val fixturePath = repoRoot.resolve("app/render/src/test/resources/fixtures/$fixture")
    val sourceFile = fixturePath.fileName.toString()
    val sourceText = Files.readString(fixturePath)
    return withWorker { inp, out, _ ->
      val compiled = compileAndPreload(inp, out, sourceFile, sourceText)
      WorkerPipeCodec.writeRenderBatchRequest(
        out,
        classBundle = null,
        entryClass = compiled.entryClass,
        request =
          WorkerBatchRequest(
            classHash = compiled.classHash,
            entryClass = compiled.entryClass,
            sourceFile = sourceFile,
            sourceText = sourceText,
            targets =
              requested.map { (direction, screen, view) ->
                WorkerRenderTarget(direction, screen, view.name, includeFrame = false)
              },
            explorationDir = fixturePath.parent.toString(),
          ),
      )
      val batch = WorkerPipeCodec.readRenderBatchResponse(inp)
      assertTrue(batch.response.ok, "Batch failed: ${batch.response.error}")
      batch.response.results.associate {
        Triple(it.direction, it.screen, it.viewName) to checkNotNull(it.tree)
      }
    }
  }

  private fun LayoutTree.rail() = nodes.singleOrNull { it.type == NavigationNodes.RAIL }

  /** The outermost node of [pane]: the pane's content root, whatever shell draws around it. */
  private fun LayoutTree.paneRoot(pane: String): Bounds {
    val prefix = "${LayoutSummary.PANE_PREFIX}$pane/"
    return nodes.single { it.id.startsWith(prefix) && it.parent?.startsWith(prefix) != true }.bounds
  }

  private fun ViewLayout.regionTypes(pane: String): List<String> =
    panes.getValue(pane).map { it.substringBefore(' ') }

  private fun assertBounds(x: Float, width: Float, bounds: Bounds, what: String) {
    assertEquals(x, bounds.x, 0.5f, "$what x")
    assertEquals(width, bounds.width, 0.5f, "$what width")
  }

  @Test
  fun `worker catches line-length and contrast errors on calibration bad boards`() {
    val settingsPath = repoRoot.resolve("evals/calibration/code-settings-bad.explore.kt")
    val recipesPath = repoRoot.resolve("evals/calibration/code-recipes-bad.explore.kt")

    withWorker { inp, out, _ ->
      fun renderAllErrors(path: Path): Set<String> {
        val sourceFile = path.fileName.toString()
        val sourceText = Files.readString(path)
        val compiled = compileAndPreload(inp, out, sourceFile, sourceText)
        val metaBoard = checkNotNull(compiled.boardMeta)
        val targets =
          metaBoard.directions.flatMap { dir ->
            dir.screens.flatMap { scr ->
              metaBoard.views.map { v ->
                WorkerRenderTarget(dir.name, scr, v.name, includeFrame = false)
              }
            }
          }
        WorkerPipeCodec.writeRenderBatchRequest(
          out,
          classBundle = null,
          entryClass = compiled.entryClass,
          request =
            WorkerBatchRequest(
              classHash = compiled.classHash,
              entryClass = compiled.entryClass,
              sourceFile = sourceFile,
              sourceText = sourceText,
              targets = targets,
              explorationDir = path.parent.toString(),
            ),
        )
        val batch = WorkerPipeCodec.readRenderBatchResponse(inp)
        assertTrue(batch.response.ok, batch.response.error)
        return batch.response.results
          .flatMap { ViewCheck.of(checkNotNull(it.tree)).errors }
          .map { it.rule }
          .toSet()
      }

      val settingsRules = renderAllErrors(settingsPath)
      assertTrue(
        "line-length" in settingsRules,
        "Expected line-length error on code-settings-bad, got: $settingsRules",
      )

      val recipesRules = renderAllErrors(recipesPath)
      assertTrue(
        "contrast" in recipesRules,
        "Expected contrast error on code-recipes-bad, got: $recipesRules",
      )
    }
  }

  @Test
  fun `includeFrameOnFailure emits encoded PNG only when rendered target fails ViewCheck`() {
    val failingPath = repoRoot.resolve("evals/calibration/code-recipes-bad.explore.kt")
    val failingSourceFile = failingPath.fileName.toString()
    val failingSourceText = Files.readString(failingPath)
    val passingPath = repoRoot.resolve("evals/multiturn_fixture/design/proposal.explore.kt")
    val passingSourceFile = passingPath.fileName.toString()
    val passingSourceText = Files.readString(passingPath)

    withWorker { inp, out, _ ->
      val failingCompiled = compileAndPreload(inp, out, failingSourceFile, failingSourceText)
      val failingDir = failingCompiled.boardMeta!!.directions.first()
      WorkerPipeCodec.writeRenderBatchRequest(
        out,
        classBundle = null,
        entryClass = failingCompiled.entryClass,
        request =
          WorkerBatchRequest(
            classHash = failingCompiled.classHash,
            entryClass = failingCompiled.entryClass,
            sourceFile = failingSourceFile,
            sourceText = failingSourceText,
            targets =
              listOf(
                WorkerRenderTarget(
                  direction = failingDir.name,
                  screen = failingDir.startScreen,
                  viewName = Views.Compact.name,
                  includeFrame = false,
                  includeEndFrame = false,
                  includeFrameOnFailure = true,
                ),
              ),
            explorationDir = failingPath.parent.toString(),
          ),
      )
      val failingBatch = WorkerPipeCodec.readRenderBatchResponse(inp)
      assertTrue(failingBatch.response.ok, failingBatch.response.error)
      assertEquals(1, failingBatch.frames.size)
      val frame = failingBatch.frames.single()
      val img = decodePng(frame.payload)
      assertEquals(frame.widthPx, img.width)
      assertEquals(frame.heightPx, img.height)

      val passingCompiled = compileAndPreload(inp, out, passingSourceFile, passingSourceText)
      val passingDir = passingCompiled.boardMeta!!.directions.first()
      WorkerPipeCodec.writeRenderBatchRequest(
        out,
        classBundle = null,
        entryClass = passingCompiled.entryClass,
        request =
          WorkerBatchRequest(
            classHash = passingCompiled.classHash,
            entryClass = passingCompiled.entryClass,
            sourceFile = passingSourceFile,
            sourceText = passingSourceText,
            targets =
              listOf(
                WorkerRenderTarget(
                  direction = passingDir.name,
                  screen = passingDir.startScreen,
                  viewName = Views.Compact.name,
                  includeFrame = false,
                  includeEndFrame = false,
                  includeFrameOnFailure = true,
                ),
              ),
            explorationDir = passingPath.parent.toString(),
          ),
      )
      val passingBatch = WorkerPipeCodec.readRenderBatchResponse(inp)
      assertTrue(passingBatch.response.ok, passingBatch.response.error)
      assertTrue(
        passingBatch.frames.isEmpty(),
        "Expected zero frames when includeFrameOnFailure target passes ViewCheck",
      )
    }
  }

  @Test
  fun `worker renders Wear fixture with scrolled end tree and curved screen`(@TempDir tmp: Path) {
    val wearFile = tmp.resolve("WearFixture.explore.kt")
    Files.writeString(wearFile, WEAR_EXPLORE_SOURCE)

    withWorker { inp, out, _ ->
      val compiled = compileAndPreload(inp, out, wearFile.fileName.toString(), WEAR_EXPLORE_SOURCE)
      val dirName = compiled.boardMeta!!.directions.single().name

      val wearViews = listOf(Views.Watch, Views.WatchLarge)
      val targets = wearViews.flatMap { view ->
        listOf(
          WorkerRenderTarget(
            dirName,
            "main",
            view.name,
            includeFrame = true,
            includeEndFrame = true,
          ),
          WorkerRenderTarget(dirName, "curved", view.name, includeFrame = true),
          WorkerRenderTarget(dirName, "date", view.name, includeFrame = false),
          WorkerRenderTarget(
            dirName,
            "main",
            view.name,
            overlayId = "confirm",
            includeFrame = true,
          ),
        )
      }

      WorkerPipeCodec.writeRenderBatchRequest(
        out,
        classBundle = null,
        entryClass = compiled.entryClass,
        request =
          WorkerBatchRequest(
            classHash = compiled.classHash,
            entryClass = compiled.entryClass,
            sourceFile = wearFile.fileName.toString(),
            sourceText = WEAR_EXPLORE_SOURCE,
            targets = targets,
            explorationDir = tmp.toString(),
          ),
      )
      val batch = WorkerPipeCodec.readRenderBatchResponse(inp)
      assertTrue(batch.response.ok, batch.response.error)
      assertEquals(8, batch.response.results.size)

      for (viewSpec in wearViews) {
        val mainRes =
          batch.response.results.first {
            it.screen == "main" && it.viewName == viewSpec.name && it.overlayId == null
          }
        assertNotNull(mainRes.endTree, "Expected scrolled endTree for Wear main/${viewSpec.name}")
        assertTrue(
          batch.frames.any {
            it.screen == "main" &&
              it.viewName == viewSpec.name &&
              it.overlayId == null &&
              it.isEndFrame
          },
          "Expected scrolled endFrame for Wear main/${viewSpec.name}",
        )

        val curvedRes =
          batch.response.results.first { it.screen == "curved" && it.viewName == viewSpec.name }
        assertTrue(
          curvedRes.tree!!.nodes.isNotEmpty(),
          "Expected nodes for Wear curved/${viewSpec.name}",
        )

        val confirmRes =
          batch.response.results.first {
            it.screen == "main" && it.viewName == viewSpec.name && it.overlayId == "confirm"
          }
        assertTrue(
          confirmRes.tree!!.nodes.isNotEmpty(),
          "Expected tree nodes for Wear confirm/${viewSpec.name}",
        )
        val confirmFrame =
          batch.frames.first {
            it.screen == "main" && it.viewName == viewSpec.name && it.overlayId == "confirm"
          }
        val mainFrame =
          batch.frames.first {
            it.screen == "main" &&
              it.viewName == viewSpec.name &&
              it.overlayId == null &&
              !it.isEndFrame
          }
        val confirmImg = decodePng(confirmFrame.payload)
        val mainImg = decodePng(mainFrame.payload)
        assertEquals(mainImg.width, confirmImg.width)
        assertEquals(mainImg.height, confirmImg.height)
        var diffPixels = 0
        for (y in 0 until confirmImg.height) {
          for (x in 0 until confirmImg.width) {
            if (confirmImg.getRGB(x, y) != mainImg.getRGB(x, y)) {
              diffPixels++
            }
          }
        }
        assertTrue(
          diffPixels > 10_000,
          "Expected Wear confirm AlertDialog to composite visible pixels over main/${viewSpec.name}, diffPixels=$diffPixels",
        )
      }
    }
  }

  @Test
  fun `worker loads assets from explorationDir and extracts in-view overlay bounds`(
    @TempDir tmp: Path,
  ) {
    writeSampleCoverPng(tmp)
    val phoneFile = tmp.resolve("PhoneFixture.explore.kt")
    Files.writeString(phoneFile, PHONE_EXPLORE_SOURCE)

    withWorker { inp, out, _ ->
      val compiled =
        compileAndPreload(inp, out, phoneFile.fileName.toString(), PHONE_EXPLORE_SOURCE)
      val dirName = compiled.boardMeta!!.directions.single().name

      val targets =
        listOf(
          WorkerRenderTarget(dirName, "home", Views.Compact.name, includeFrame = true),
          WorkerRenderTarget(
            dirName,
            "home",
            Views.Compact.name,
            overlayId = "dialog",
            includeFrame = true,
          ),
          WorkerRenderTarget(
            dirName,
            "home",
            Views.Compact.name,
            overlayId = "sheet",
            includeFrame = true,
          ),
          WorkerRenderTarget(
            dirName,
            "home",
            Views.Compact.name,
            overlayId = "popup",
            includeFrame = true,
          ),
        )

      WorkerPipeCodec.writeRenderBatchRequest(
        out,
        classBundle = null,
        entryClass = compiled.entryClass,
        request =
          WorkerBatchRequest(
            classHash = compiled.classHash,
            entryClass = compiled.entryClass,
            sourceFile = phoneFile.fileName.toString(),
            sourceText = PHONE_EXPLORE_SOURCE,
            targets = targets,
            explorationDir = tmp.toString(),
          ),
      )
      val batch = WorkerPipeCodec.readRenderBatchResponse(inp)
      assertTrue(batch.response.ok, batch.response.error)
      assertEquals(4, batch.response.results.size)
      assertEquals(4, batch.frames.size)

      // Verify cover.png purple pixels (#5B4CEE) rendered onto home screen rather than gray
      // fallback.
      val homeFrame = batch.frames.first { it.overlayId == null }
      val homeImg = decodePng(homeFrame.payload)
      var sawPurple = false
      for (y in 0 until homeImg.height) {
        for (x in 0 until homeImg.width) {
          val rgb = homeImg.getRGB(x, y)
          val r = (rgb ushr 16) and 0xFF
          val g = (rgb ushr 8) and 0xFF
          val b = rgb and 0xFF
          if (
            kotlin.math.abs(r - 0x5B) <= 4 &&
              kotlin.math.abs(g - 0x4C) <= 4 &&
              kotlin.math.abs(b - 0xEE) <= 4
          ) {
            sawPurple = true
            break
          }
        }
        if (sawPurple) break
      }
      assertTrue(sawPurple, "Expected sample cover.png purple pixels in home frame")

      // Verify dialog, sheet, and popup each have overlay nodes with in-view bounds.
      val expectedTextByOverlay =
        mapOf(
          "dialog" to "Delete playlist?",
          "sheet" to "Share Queue",
          "popup" to "Rename",
        )
      for ((ovlId, needle) in expectedTextByOverlay) {
        val res = batch.response.results.first { it.overlayId == ovlId }
        val matchingNodes = res.tree!!.nodes.filter { node -> needle in node.text?.value.orEmpty() }
        assertTrue(
          matchingNodes.isNotEmpty(),
          "Expected node containing '$needle' in overlay '$ovlId'",
        )
        for (node in matchingNodes) {
          assertTrue(node.bounds.x >= 0f && node.bounds.y >= 0f, "Out of bounds: $node")
          assertTrue(
            node.bounds.x + node.bounds.width <= Views.Compact.width.toFloat() &&
              node.bounds.y + node.bounds.height <= Views.Compact.height.toFloat(),
            "Exceeds view bounds: $node",
          )
        }
      }
    }
  }

  private fun writeSampleCoverPng(dir: Path) {
    val width = 16
    val height = 16
    val raw = ByteArray((1 + width * 4) * height)
    var pos = 0
    for (y in 0 until height) {
      raw[pos++] = 0
      for (x in 0 until width) {
        raw[pos++] = 0x5B.toByte()
        raw[pos++] = 0x4C.toByte()
        raw[pos++] = 0xEE.toByte()
        raw[pos++] = 0xFF.toByte()
      }
    }
    val deflater = Deflater(Deflater.BEST_SPEED)
    val deflated =
      ByteArrayOutputStream().use { baos ->
        deflater.setInput(raw)
        deflater.finish()
        val buf = ByteArray(1024)
        while (!deflater.finished()) {
          val n = deflater.deflate(buf)
          if (n > 0) baos.write(buf, 0, n)
        }
        deflater.end()
        baos.toByteArray()
      }
    val out = ByteArrayOutputStream()
    out.write(byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10))
    fun chunk(type: String, payload: ByteArray) {
      out.write(ByteBuffer.allocate(4).putInt(payload.size).array())
      val typeBytes = type.toByteArray(Charsets.US_ASCII)
      out.write(typeBytes)
      out.write(payload)
      val crc = CRC32()
      crc.update(typeBytes)
      crc.update(payload)
      out.write(ByteBuffer.allocate(4).putInt(crc.value.toInt()).array())
    }
    chunk(
      "IHDR",
      ByteBuffer.allocate(13)
        .putInt(width)
        .putInt(height)
        .put(8)
        .put(6)
        .put(0)
        .put(0)
        .put(0)
        .array(),
    )
    chunk("IDAT", deflated)
    chunk("IEND", ByteArray(0))
    val asset = dir.resolve("assets/cover.png")
    Files.createDirectories(asset.parent)
    Files.write(asset, out.toByteArray())
  }

  @Test
  fun `COMPILE_AND_PRELOAD compiles inside worker and returns class bundle and board metadata`() {
    val fixturePath = repoRoot.resolve("evals/multiturn_fixture/design/proposal.explore.kt")
    val sourceText = Files.readString(fixturePath)
    withWorker { inp, out, _ ->
      WorkerPipeCodec.writeCompileAndPreloadRequest(
        out,
        WorkerCompileRequest(
          fileName = fixturePath.fileName.toString(),
          sourceText = sourceText,
        ),
      )
      val compiled = WorkerPipeCodec.readCompileAndPreloadResponse(inp)
      assertTrue(compiled.response.ok, "COMPILE_AND_PRELOAD failed: ${compiled.response.error}")
      assertTrue(compiled.response.classHash.isNotBlank())
      assertTrue(compiled.response.entryClass.endsWith("Kt"))
      val boardMeta = checkNotNull(compiled.response.boardMeta)
      assertTrue(boardMeta.directions.isNotEmpty())
      val bundle = checkNotNull(compiled.classBundle)
      assertTrue(ClassBundleCodec.decode(bundle).isNotEmpty())
    }
  }

  companion object {
    private val PHONE_EXPLORE_SOURCE: String =
      """
      import androidx.compose.foundation.Image
      import androidx.compose.foundation.layout.Arrangement
      import androidx.compose.foundation.layout.Box
      import androidx.compose.foundation.layout.Column
      import androidx.compose.foundation.layout.fillMaxSize
      import androidx.compose.foundation.layout.fillMaxWidth
      import androidx.compose.foundation.layout.height
      import androidx.compose.foundation.layout.padding
      import androidx.compose.foundation.layout.size
      import androidx.compose.foundation.layout.widthIn
      import androidx.compose.material3.AlertDialog
      import androidx.compose.material3.Button
      import androidx.compose.material3.Card
      import androidx.compose.material3.DropdownMenu
      import androidx.compose.material3.DropdownMenuItem
      import androidx.compose.material3.ExperimentalMaterial3Api
      import androidx.compose.material3.FilterChip
      import androidx.compose.material3.FloatingActionButton
      import androidx.compose.material3.ListItem
      import androidx.compose.material3.MaterialTheme
      import androidx.compose.material3.ModalBottomSheet
      import androidx.compose.material3.NavigationBar
      import androidx.compose.material3.NavigationBarItem
      import androidx.compose.material3.OutlinedTextField
      import androidx.compose.material3.Scaffold
      import androidx.compose.material3.Text
      import androidx.compose.material3.TextButton
      import androidx.compose.material3.TopAppBar
      import androidx.compose.material3.rememberModalBottomSheetState
      import androidx.compose.ui.Modifier
      import androidx.compose.ui.platform.testTag
      import androidx.compose.ui.unit.dp
      import bot.charlies.androiddesign.preview.kit.AD_PRIMARY_TAG
      import bot.charlies.androiddesign.preview.kit.BundledFont
      import bot.charlies.androiddesign.preview.kit.PaletteVariant
      import bot.charlies.androiddesign.preview.kit.SymbolIcon
      import bot.charlies.androiddesign.preview.kit.designBoard
      import bot.charlies.androiddesign.preview.kit.designPainter

      @OptIn(ExperimentalMaterial3Api::class)
      val preview = designBoard(
        name = "Music Discovery",
        seed = 0x5B4CEEL,
        variant = PaletteVariant.Expressive,
        brandFont = BundledFont.Fraunces,
      ) {
        direction("Editorial") {
          screen("home") {
            Scaffold(
              topBar = { TopAppBar(title = { Text("Editorial Mix") }) },
              bottomBar = {
                NavigationBar {
                  NavigationBarItem(selected = true, onClick = {}, icon = { SymbolIcon("home") }, label = { Text("Home") })
                  NavigationBarItem(selected = false, onClick = {}, icon = { SymbolIcon("library_music") }, label = { Text("Library") })
                }
              },
              floatingActionButton = { FloatingActionButton(onClick = {}) { SymbolIcon("add") } },
            ) { innerPadding ->
              Column(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(16.dp).widthIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Card(modifier = Modifier.fillMaxWidth()) {
                  ListItem(
                    headlineContent = { Text("Late Night Mix") },
                    supportingContent = { Text("32 tracks") },
                    leadingContent = {
                      Image(
                        painter = designPainter("assets/cover.png"),
                        contentDescription = "Cover",
                        modifier = Modifier.size(40.dp),
                      )
                    },
                    trailingContent = { FilterChip(selected = true, onClick = {}, label = { Text("Live") }) },
                  )
                }
                OutlinedTextField(value = "Search", onValueChange = {}, label = { Text("Filter") }, modifier = Modifier.fillMaxWidth())
                Button(
                  onClick = {},
                  modifier = Modifier.fillMaxWidth().height(56.dp).testTag(AD_PRIMARY_TAG),
                ) { Text("Play Queue") }
              }
            }
          }
          overlay("dialog", screen = "home") {
            AlertDialog(
              onDismissRequest = {},
              confirmButton = { TextButton(onClick = {}) { Text("Delete") } },
              title = { Text("Delete playlist?") },
            )
          }
          overlay("sheet", screen = "home") {
            ModalBottomSheet(
              onDismissRequest = {},
              sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            ) {
              Column(Modifier.fillMaxWidth().padding(24.dp)) {
                Text("Share Queue", style = MaterialTheme.typography.titleLarge)
              }
            }
          }
          overlay("popup", screen = "home") {
            Box(Modifier.fillMaxSize().padding(top = 64.dp, start = 24.dp)) {
              DropdownMenu(expanded = true, onDismissRequest = {}) {
                DropdownMenuItem(text = { Text("Rename") }, onClick = {})
              }
            }
          }
        }
      }
      """
        .trimIndent()

    private val WEAR_EXPLORE_SOURCE: String =
      """
      import androidx.compose.foundation.layout.Box
      import androidx.compose.foundation.layout.fillMaxSize
      import androidx.compose.foundation.layout.fillMaxWidth
      import androidx.compose.foundation.layout.padding
      import androidx.compose.runtime.Composable
      import androidx.compose.ui.Alignment
      import androidx.compose.ui.Modifier
      import androidx.compose.ui.platform.testTag
      import androidx.compose.ui.unit.dp
      import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
      import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
      import androidx.wear.compose.material3.AlertDialog
      import androidx.wear.compose.material3.AlertDialogDefaults
      import androidx.wear.compose.material3.AppScaffold
      import androidx.wear.compose.material3.Button
      import androidx.wear.compose.material3.DatePicker
      import androidx.wear.compose.material3.EdgeButton
      import androidx.wear.compose.material3.FilledTonalButton
      import androidx.wear.compose.material3.ListHeader
      import androidx.wear.compose.material3.ScreenScaffold
      import androidx.wear.compose.material3.SurfaceTransformation
      import androidx.wear.compose.material3.Text
      import androidx.wear.compose.material3.TimeSource
      import androidx.wear.compose.material3.TimeText
      import androidx.wear.compose.material3.TitleCard
      import androidx.wear.compose.material3.curveToEdge
      import androidx.wear.compose.material3.lazy.rememberTransformationSpec
      import androidx.wear.compose.material3.lazy.transformedHeight
      import bot.charlies.androiddesign.preview.kit.AD_PRIMARY_TAG
      import bot.charlies.androiddesign.preview.kit.wearBoard
      import java.time.LocalDate

      val preview = wearBoard("Wear Fitness", seed = 0x00897BL) {
        screen("main") {
          val state = rememberTransformingLazyColumnState()
          AppScaffold(
            timeText = {
              TimeText(
                timeSource = object : TimeSource {
                  @Composable override fun currentTime() = "10:09"
                },
              )
            },
          ) {
            ScreenScaffold(
              scrollState = state,
              edgeButton = { EdgeButton(onClick = {}, modifier = Modifier.testTag(AD_PRIMARY_TAG)) { Text("Start") } },
            ) { contentPadding ->
              val spec = rememberTransformationSpec()
              TransformingLazyColumn(state = state, contentPadding = contentPadding) {
                item { ListHeader(Modifier.fillMaxWidth().transformedHeight(this, spec)) { Text("Runs") } }
                item {
                  Button(
                    onClick = {},
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    label = { Text("Outdoor Run") },
                    secondaryLabel = { Text("5.2 km") },
                  )
                }
                item {
                  TitleCard(
                    onClick = {},
                    title = { Text("Weekly Goal") },
                    time = { Text("Now") },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                  ) { Text("3 of 5 done") }
                }
                item {
                  FilledTonalButton(
                    onClick = {},
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    label = { Text("Intervals") },
                  )
                }
              }
            }
          }
        }
        screen("curved") {
          Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Text("GPS Locked", modifier = Modifier.padding(top = 12.dp).curveToEdge())
          }
        }
        screen("date") {
          DatePicker(initialDate = LocalDate.of(2026, 11, 22), onDatePicked = {})
        }
        overlay("confirm", screen = "main") {
          AlertDialog(
            visible = true,
            onDismissRequest = {},
            confirmButton = { AlertDialogDefaults.ConfirmButton(onClick = {}) },
            title = { Text("Save run?") },
          )
        }
      }
      """
        .trimIndent()
  }
}
