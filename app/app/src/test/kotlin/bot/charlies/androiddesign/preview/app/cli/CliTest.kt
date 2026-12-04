package bot.charlies.androiddesign.preview.app.cli

import bot.charlies.androiddesign.preview.app.AppInfo
import bot.charlies.androiddesign.preview.app.android.AndroidExplorationCompiler
import bot.charlies.androiddesign.preview.app.server.InMemoryRenderWorker
import bot.charlies.androiddesign.preview.app.server.RenderWorker
import bot.charlies.androiddesign.preview.app.server.WorkerCompileResult
import bot.charlies.androiddesign.preview.app.server.WorkerFrame
import bot.charlies.androiddesign.preview.app.server.WorkerTargetOutput
import bot.charlies.androiddesign.preview.compiler.ExplorationKotlinCompiler
import bot.charlies.androiddesign.preview.domain.bootstrap.BootstrapMeta
import bot.charlies.androiddesign.preview.domain.image.FastPngEncoder
import bot.charlies.androiddesign.preview.model.BoardMeta
import bot.charlies.androiddesign.preview.model.Brightness
import bot.charlies.androiddesign.preview.model.Device
import bot.charlies.androiddesign.preview.model.DirectionMeta
import bot.charlies.androiddesign.preview.model.LayoutTree
import bot.charlies.androiddesign.preview.model.MaterialOverride
import bot.charlies.androiddesign.preview.model.OverlayMeta
import bot.charlies.androiddesign.preview.model.PaletteVariant
import bot.charlies.androiddesign.preview.model.PhoneSurface
import bot.charlies.androiddesign.preview.model.PreviewJson
import bot.charlies.androiddesign.preview.model.SchemeOverride
import bot.charlies.androiddesign.preview.model.ThemeOverride
import bot.charlies.androiddesign.preview.model.Views
import bot.charlies.androiddesign.preview.model.WearSurface
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CliTest {
  private class Run(val code: Int, val out: String, val err: String)

  private val samplePng: ByteArray by lazy {
    val rgba =
      ByteArray(64 * 64 * 4) { idx ->
        if (idx % 4 == 3) 0xFF.toByte() else ((idx * 37) xor (idx shr 3)).toByte()
      }
    FastPngEncoder.encodeFast(64, 64, rgba)
  }

  private fun testWorker(): RenderWorker {
    val bdir =
      Path.of(
        System.getProperty("adp.bootstrap.dir")
          ?: error("adp.bootstrap.dir system property missing"),
      )
    val meta = BootstrapMeta.fromFile(bdir.resolve("bootstrap-meta.properties"))
    return InMemoryRenderWorker(
      compileOverride = { snapshot ->
        val preparedOutcome =
          AndroidExplorationCompiler.prepareSource(
            snapshot.sourcePath,
            snapshot.designPath,
            snapshot,
          )
        when (preparedOutcome) {
          is AndroidExplorationCompiler.PreparedSourceOutcome.Failed ->
            WorkerCompileResult.Failed(
              sourcePath = snapshot.sourcePath,
              designPath = preparedOutcome.designPath,
              designTheme = preparedOutcome.designTheme,
              compileMs = preparedOutcome.prepareMs,
              errors = preparedOutcome.errors,
            )
          is AndroidExplorationCompiler.PreparedSourceOutcome.Ready -> {
            val prepared = preparedOutcome.prepared
            val compiled =
              ExplorationKotlinCompiler.compileSourceToClasses(
                prepared.sourceFile,
                prepared.sourceText,
                meta,
              )
            when (compiled) {
              is ExplorationKotlinCompiler.ClassesOutcome.Failed ->
                WorkerCompileResult.Failed(
                  sourcePath = snapshot.sourcePath,
                  designPath = prepared.designPath,
                  designTheme = prepared.designTheme,
                  compileMs = prepared.prepareMs + compiled.compileMs,
                  errors = compiled.errors,
                )
              is ExplorationKotlinCompiler.ClassesOutcome.Ready -> {
                val src = prepared.sourceText
                val isWear = "wearBoard(" in src
                val hasPlates = "listDetail(" in src
                val boardMeta =
                  when {
                    isWear ->
                      BoardMeta(
                        surface = "wear",
                        boardName = "Watch",
                        directions =
                          listOf(
                            DirectionMeta(
                              name = "Watch",
                              surface = "wear",
                              startScreen = "list",
                              screens = listOf("list", "fixed"),
                              overlays = listOf(OverlayMeta("sure", "list")),
                            ),
                          ),
                        views = WearSurface.views,
                      )
                    hasPlates -> {
                      val overlayScreen =
                        if ("overlay(\"new_sheet\", screen = \"plates\")" in src) "plates" else null
                      BoardMeta(
                        surface = "phone",
                        boardName = "Plates",
                        directions =
                          listOf(
                            DirectionMeta(
                              name = "Plates",
                              surface = "phone",
                              startScreen = "plates",
                              screens = listOf("plates", "plate_detail"),
                              overlays = listOf(OverlayMeta("new_sheet", overlayScreen)),
                            ),
                          ),
                        views = PhoneSurface.views,
                      )
                    }
                    else ->
                      BoardMeta(
                        surface = "phone",
                        boardName = "Plain",
                        directions =
                          listOf(
                            DirectionMeta(
                              name = "Plain",
                              surface = "phone",
                              startScreen = "home",
                              screens = listOf("home"),
                            ),
                          ),
                        views = PhoneSurface.views,
                      )
                  }
                val boardTheme =
                  if (hasPlates) {
                    ThemeOverride(
                      material =
                        MaterialOverride(
                          scheme =
                            SchemeOverride(
                              seed = "#B5523B",
                              variant = PaletteVariant.TonalSpot.wire,
                            ),
                        ),
                    )
                  } else {
                    null
                  }
                WorkerCompileResult.Ready(
                  sourcePath = snapshot.sourcePath,
                  designPath = prepared.designPath,
                  designTheme = prepared.designTheme,
                  compileMs = prepared.prepareMs + compiled.compileMs,
                  boardMeta = boardMeta,
                  boardTheme = boardTheme,
                )
              }
            }
          }
        }
      },
      targetBuilder = { target ->
        val baseView = Views.byName(target.viewName) ?: Views.Compact
        val brightness =
          if (baseView.device == Device.Watch) Brightness.Dark
          else if (target.darkOverride == true) Brightness.Dark else Brightness.Light
        val view = baseView.withBrightness(brightness)
        val tree =
          LayoutTree(
            screen = target.screen,
            view = view,
            nodes = emptyList(),
            findings = emptyList(),
          )
        val isScrollWear =
          target.direction == "Watch" && target.screen == "list" && target.overlayId == null
        WorkerTargetOutput(
          direction = target.direction,
          screen = target.screen,
          viewName = target.viewName,
          brightness = brightness,
          overlayId = target.overlayId,
          renderMs = 4L,
          tree = tree,
          endTree = if (isScrollWear) tree else null,
          frame = WorkerFrame(bytes = samplePng),
          endFrame = if (isScrollWear) WorkerFrame(bytes = samplePng) else null,
        )
      },
    )
  }

  private fun runRender(vararg args: String): Run {
    val out = ByteArrayOutputStream()
    val err = ByteArrayOutputStream()
    val code =
      RenderCommand(::testWorker).run(args.toList(), PrintStream(out, true), PrintStream(err, true))
    return Run(code, out.toString(), err.toString())
  }

  private fun runCli(vararg args: String): Run {
    val out = ByteArrayOutputStream()
    val err = ByteArrayOutputStream()
    val code = Cli.run(args.toList(), PrintStream(out, true), PrintStream(err, true))
    return Run(code, out.toString(), err.toString())
  }

  private fun readReport(dir: Path) =
    PreviewJson.pretty.decodeFromString(
      RenderReport.serializer(),
      Files.readString(dir.resolve("report.json")),
    )

  private fun phoneBoardSource(): String =
    """
    import androidx.compose.foundation.layout.*
    import androidx.compose.material3.*
    import androidx.compose.runtime.*
    import androidx.compose.ui.Modifier
    import androidx.compose.ui.platform.testTag
    import androidx.compose.ui.unit.dp
    import bot.charlies.androiddesign.preview.kit.*

    val preview = designBoard("Plates", seed = 0xFFB5523B, variant = PaletteVariant.TonalSpot) {
      listDetail(
        id = "plates",
        detailId = "plate_detail",
        list = { onOpen ->
          Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Card(modifier = Modifier.padding(16.dp)) {
              Text("Pasta night", modifier = Modifier.padding(16.dp))
            }
            Button(
              onClick = onOpen,
              modifier = Modifier.testTag(AD_PRIMARY_TAG).height(56.dp),
            ) {
              Text("Open")
            }
          }
        },
        detail = {
          Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Button(
              onClick = {},
              modifier = Modifier.testTag(AD_PRIMARY_TAG).height(56.dp),
            ) {
              Text("Cook")
            }
          }
        },
        placeholder = { Box(modifier = Modifier.fillMaxSize()) },
      )
      overlay("new_sheet", screen = "plates") {
        AlertDialog(
          onDismissRequest = {},
          confirmButton = { TextButton(onClick = {}) { Text("Add") } },
          text = { Text("New dish") },
        )
      }
    }
    """
      .trimIndent()

  private fun wearBoardSource(): String =
    """
    import androidx.compose.foundation.layout.*
    import androidx.compose.runtime.*
    import androidx.compose.ui.Modifier
    import androidx.compose.ui.platform.testTag
    import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
    import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
    import androidx.wear.compose.material3.*
    import bot.charlies.androiddesign.preview.kit.*

    val preview = wearBoard("Watch") {
      screen("list") {
        val listState = rememberTransformingLazyColumnState()
        AppScaffold(timeText = { TimeText { timeTextCurvedText("10:08") } }) {
          ScreenScaffold(
            scrollState = listState,
            edgeButton = {
              EdgeButton(
                onClick = {},
                buttonSize = EdgeButtonSize.Medium,
                modifier = Modifier.testTag(AD_PRIMARY_TAG),
              ) {
                Text("Go")
              }
            },
          ) { contentPadding ->
            TransformingLazyColumn(state = listState, contentPadding = contentPadding) {
              items(18) { i ->
                Button(onClick = {}, modifier = Modifier.fillMaxWidth()) {
                  Text("Item ${'$'}i")
                }
              }
            }
          }
        }
      }
      screen("fixed") {
        AppScaffold(timeText = { TimeText { timeTextCurvedText("10:08") } }) {
          ScreenScaffold { contentPadding ->
            Box(modifier = Modifier.fillMaxSize().padding(contentPadding))
          }
        }
      }
      overlay("sure", screen = "list") {
        AlertDialog(
          visible = true,
          onDismissRequest = {},
          confirmButton = { AlertDialogDefaults.ConfirmButton(onClick = {}) },
          title = { Text("Confirm") },
          text = { Text("Start workout") },
        )
      }
    }
    """
      .trimIndent()

  @Test
  fun `render writes pngs, trees and a report for every screen, overlay and view`() {
    val dir = createTempDirectory("cli-phone-")
    try {
      val source =
        dir.resolve("plates.explore.kt").also { Files.writeString(it, phoneBoardSource()) }
      Files.writeString(
        dir.resolve("DESIGN.md"),
        "---\ncolors:\n  primary: \"#B5523B\"\nmaterial:\n  scheme: { variant: content }\n---\n",
      )
      val out = dir.resolve("out")
      val result = runRender(source.toString(), "--out", out.toString())
      val reportJson = Files.readString(out.resolve("report.json"))
      val report = readReport(out)

      assertTrue(report.valid, report.errors.toString())
      assertTrue("\"brightness\": \"light\"" in reportJson, reportJson)
      assertTrue("\"brightness\": \"dark\"" in reportJson, reportJson)
      assertEquals(15, report.renders.size, "two screens and one overlay by five views")
      assertEquals(
        setOf("plates", "plates+new_sheet", "plate_detail"),
        report.renders.map { it.screen }.toSet(),
      )
      assertEquals(Views.all.map { it.name }.toSet(), report.renders.map { it.view }.toSet())
      report.renders.forEach { entry ->
        val png = assertNotNull(entry.png)
        val tree = assertNotNull(entry.tree)
        assertTrue(Files.size(out.resolve(png)) > 1000, png)
        assertTrue(Files.readString(out.resolve(tree)).contains("\"nodes\""), tree)
        assertEquals("${entry.screen}-${entry.view}-${entry.brightness.wire}.png", entry.png)
        assertEquals("${entry.screen}-${entry.view}-${entry.brightness.wire}.tree.json", entry.tree)
      }
      assertEquals(source.toAbsolutePath().normalize().toString(), report.proposal)
      assertEquals(dir.resolve("DESIGN.md").toAbsolutePath().normalize().toString(), report.design)
      assertEquals("#B5523B", report.theme.seed)
      assertEquals("tonal-spot", report.theme.variant, "board theme wins over DESIGN.md")
      assertEquals(if (report.pass) ExitCode.OK else ExitCode.FINDINGS_FAILED, result.code)
      assertEquals(report.pass, report.renders.all { it.pass })
    } finally {
      dir.toFile().deleteRecursively()
    }
  }

  @Test
  fun `views and screens can be narrowed`() {
    val dir = createTempDirectory("cli-narrow-")
    try {
      val source =
        dir.resolve("plates.explore.kt").also { Files.writeString(it, phoneBoardSource()) }
      val out = dir.resolve("out")
      runRender(
        source.toString(),
        "--out",
        out.toString(),
        "--views",
        "compact,expanded",
        "--screens",
        "plate_detail",
      )
      val report = readReport(out)
      assertEquals(
        listOf("plate_detail/compact", "plate_detail/expanded"),
        report.renders.map { "${it.screen}/${it.view}" },
      )
    } finally {
      dir.toFile().deleteRecursively()
    }
  }

  @Test
  fun `overlay without explicit screen attaches only to startScreen in multi-screen direction`() {
    val dir = createTempDirectory("cli-default-overlay-")
    try {
      val source =
        dir.resolve("plates.explore.kt").also {
          Files.writeString(
            it,
            phoneBoardSource()
              .replace("overlay(\"new_sheet\", screen = \"plates\")", "overlay(\"new_sheet\")"),
          )
        }
      val outAll = dir.resolve("out-all")
      runRender(source.toString(), "--out", outAll.toString(), "--views", "compact")
      val reportAll = readReport(outAll)
      assertTrue(reportAll.valid, reportAll.errors.toString())
      assertEquals(
        listOf("plates", "plates+new_sheet", "plate_detail"),
        reportAll.renders.map { it.screen },
      )

      val outDetail = dir.resolve("out-detail")
      runRender(
        source.toString(),
        "--out",
        outDetail.toString(),
        "--views",
        "compact",
        "--screens",
        "plate_detail",
      )
      val reportDetail = readReport(outDetail)
      assertTrue(reportDetail.valid, reportDetail.errors.toString())
      assertEquals(listOf("plate_detail"), reportDetail.renders.map { it.screen })
    } finally {
      dir.toFile().deleteRecursively()
    }
  }

  @Test
  fun `an invalid exploration exits 2 and the report says why`() {
    val dir = createTempDirectory("cli-invalid-")
    try {
      val broken =
        dir.resolve("broken.explore.kt").also {
          Files.writeString(
            it,
            "import bot.charlies.androiddesign.preview.kit.*\nval x = Missing()",
          )
        }
      val out = dir.resolve("out")
      val result = runRender(broken.toString(), "--out", out.toString())

      assertEquals(ExitCode.INVALID, result.code)
      val report = readReport(out)
      assertFalse(report.valid)
      assertFalse(report.pass)
      assertTrue(report.renders.isEmpty())
      assertTrue(report.errors.isNotEmpty())
      assertTrue(result.err.isNotBlank())
    } finally {
      dir.toFile().deleteRecursively()
    }
  }

  @Test
  fun `a non-explore-kt file exits 2 with a report`() {
    val dir = createTempDirectory("cli-non-kt-")
    try {
      val other = dir.resolve("other.txt").also { Files.writeString(it, "{ not explore kt }") }
      val out = dir.resolve("out")
      val result = runRender(other.toString(), "--out", out.toString())
      assertEquals(ExitCode.INVALID, result.code)
      assertFalse(readReport(out).valid)
    } finally {
      dir.toFile().deleteRecursively()
    }
  }

  @Test
  fun `a file that is not utf-8 exits 2 with a report instead of crashing`() {
    val dir = createTempDirectory("cli-utf8-")
    try {
      val broken = dir.resolve("bad.explore.kt")
      Files.write(broken, byteArrayOf('/'.code.toByte(), '*'.code.toByte(), 0xC3.toByte(), 0x28))
      val out = dir.resolve("out")

      val result = runRender(broken.toString(), "--out", out.toString())

      assertEquals(ExitCode.INVALID, result.code)
      val report = readReport(out)
      assertFalse(report.valid)
      assertTrue(report.errors.any { "UTF-8" in it.message }, report.errors.toString())
    } finally {
      dir.toFile().deleteRecursively()
    }
  }

  @Test
  fun `a DESIGN dot md error names the file in render`() {
    val dir = createTempDirectory("cli-bad-design-")
    try {
      val design = dir.resolve("BAD.md").also { Files.writeString(it, "---\ncolors: [oops\n---\n") }
      val source =
        dir.resolve("small.explore.kt").also { Files.writeString(it, phoneBoardSource()) }
      val out = dir.resolve("out")

      val result =
        runRender(
          source.toString(),
          "--out",
          out.toString(),
          "--design",
          design.toString(),
        )

      assertEquals(ExitCode.INVALID, result.code)
      assertTrue(design.toString() in result.err, result.err)
      assertEquals(
        design.toAbsolutePath().normalize().toString(),
        readReport(out).errors.single().path,
      )
    } finally {
      dir.toFile().deleteRecursively()
    }
  }

  @Test
  fun `render draws Wear overlays and scrolling Wear list ends`() {
    val dir = createTempDirectory("cli-wear-")
    try {
      val source = dir.resolve("watch.explore.kt").also { Files.writeString(it, wearBoardSource()) }
      val out = dir.resolve("out")
      runRender(
        source.toString(),
        "--out",
        out.toString(),
        "--views",
        "watch",
      )
      val report = readReport(out)

      assertEquals(listOf("list", "list+sure", "fixed"), report.renders.map { it.screen })
      val list = report.renders.single { it.screen == "list" }
      assertEquals("list-watch-dark-end.png", list.endPng)
      assertEquals("list-watch-dark-end.tree.json", list.endTree)
      assertTrue(Files.size(out.resolve(assertNotNull(list.endPng))) > 1000)

      val sure = report.renders.single { it.screen == "list+sure" }
      assertEquals("list+sure-watch-dark.png", sure.png)
      assertEquals("list+sure-watch-dark.tree.json", sure.tree)
      assertTrue(Files.size(out.resolve(assertNotNull(sure.png))) > 1000)
      assertNull(sure.endPng, "nothing scrolls behind a dialog")

      val fixed = report.renders.single { it.screen == "fixed" }
      assertNull(fixed.endPng, "a non-scrolling screen has no end render")
    } finally {
      dir.toFile().deleteRecursively()
    }
  }

  @Test
  fun `an explicit design file replaces the lookup`() {
    val dir = createTempDirectory("cli-explicit-design-")
    try {
      val design =
        dir.resolve("OTHER.md").also {
          Files.writeString(it, "---\nversion: alpha\ncolors:\n  primary: \"#006A6A\"\n---\n")
        }
      val source =
        dir.resolve("plain.explore.kt").also {
          Files.writeString(
            it,
            """
            import androidx.compose.material3.Text
            import bot.charlies.androiddesign.preview.kit.*
            val preview = designBoard("Plain") {
              screen("home") { Text("Hi") }
            }
            """
              .trimIndent(),
          )
        }
      val out = dir.resolve("out")
      runRender(
        source.toString(),
        "--out",
        out.toString(),
        "--design",
        design.toString(),
        "--views",
        "compact",
      )
      val report = readReport(out)
      assertEquals(design.toAbsolutePath().normalize().toString(), report.design)
      assertEquals("#006A6A", report.theme.seed)

      Files.delete(design)
      val plain = dir.resolve("plain")
      runRender(source.toString(), "--out", plain.toString(), "--views", "compact")
      assertEquals("#6750A4", readReport(plain).theme.seed)
    } finally {
      dir.toFile().deleteRecursively()
    }
  }

  @Test
  fun `usage mistakes exit 64`() {
    val dir = createTempDirectory("cli-usage-")
    try {
      val source = dir.resolve("ok.explore.kt").also { Files.writeString(it, phoneBoardSource()) }
      assertEquals(ExitCode.USAGE, runCli().code)
      assertTrue("usage" in runCli().err)
      assertEquals(ExitCode.USAGE, runCli("nope").code)
      assertEquals(ExitCode.USAGE, runCli("render").code)
      assertEquals(ExitCode.USAGE, runCli("render", source.toString()).code)
      assertEquals(
        ExitCode.USAGE,
        runRender(source.toString(), "--out", dir.resolve("x").toString(), "--views", "huge").code,
      )
      assertEquals(
        ExitCode.USAGE,
        runCli("render", "/no/such/file.explore.kt", "--out", "x").code,
      )
      assertEquals(
        ExitCode.USAGE,
        runRender(source.toString(), "--out", dir.resolve("y").toString(), "--screens", "nope")
          .code,
      )
    } finally {
      dir.toFile().deleteRecursively()
    }
  }

  @Test
  fun `version and open help usage checks`() {
    val version = runCli("--version")
    assertEquals(ExitCode.OK, version.code)
    assertEquals(AppInfo.VERSION, version.out.trim())

    val topHelp = runCli("--help")
    assertEquals(ExitCode.OK, topHelp.code)
    assertTrue("--brightness light|dark" in topHelp.out, topHelp.out)
    assertTrue("--views compact,medium,..." in topHelp.out, topHelp.out)

    val openHelp = runCli("open", "--help")
    assertEquals(ExitCode.OK, openHelp.code)
    assertTrue("--live" in openHelp.out, openHelp.out)
    assertTrue("--serial" in openHelp.out, openHelp.out)
    assertTrue("--avd" in openHelp.out, openHelp.out)

    val badOpen = runCli("open", "--avd", "Pixel_10")
    assertEquals(2, badOpen.code, badOpen.out)
    assertTrue("--live" in badOpen.out, badOpen.out)
  }
}
