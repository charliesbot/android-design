package bot.charlies.androiddesign.preview.app.server

import bot.charlies.androiddesign.preview.app.cli.RenderEntry
import bot.charlies.androiddesign.preview.domain.CheckError
import bot.charlies.androiddesign.preview.domain.ViewCheck
import bot.charlies.androiddesign.preview.model.BoardSurface
import bot.charlies.androiddesign.preview.model.Brightness
import bot.charlies.androiddesign.preview.model.ViewTarget
import bot.charlies.androiddesign.preview.model.Views
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CheckImagePolicyTest {
  private fun artifact(
    viewName: String,
    brightness: Brightness = Brightness.Light,
    pass: Boolean = true,
    overlay: String? = null,
    pngPath: Path? = null,
    pngBytes: ByteArray? = byteArrayOf(1, 2, 3),
  ): RenderArtifact {
    val baseView = Views.byName(viewName) ?: Views.Compact
    val view = baseView.withBrightness(brightness)
    val check =
      if (pass) ViewCheck(pass = true)
      else ViewCheck(pass = false, errors = listOf(CheckError("contrast")))
    return RenderArtifact(
      direction = "Main",
      screen = "home",
      overlay = overlay,
      view = view,
      densityScale = 2,
      artifactName = "home",
      pass = pass,
      renderMs = 1L,
      check = check,
      layout = null,
      tree = null,
      pngPath = pngPath,
      endPngPath = null,
      pngBytes = pngBytes,
      endPngBytes = null,
      pngSha256 = pngBytes?.let(ContentHasher::sha256Hex),
      entry = RenderEntry.of("home", viewName, null, check, brightness = view.brightness),
    )
  }

  @Test
  fun `primaryTargets and initial frame gating match phone and wear surfaces`() {
    assertEquals(
      setOf(ViewTarget("compact", Brightness.Light), ViewTarget("large", Brightness.Light)),
      CheckImagePolicy.primaryTargets(BoardSurface.Phone),
    )
    assertEquals(
      setOf(ViewTarget("watch", Brightness.Dark), ViewTarget("watch-large", Brightness.Dark)),
      CheckImagePolicy.primaryTargets(BoardSurface.Wear),
    )

    assertTrue(
      CheckImagePolicy.shouldRequestInitialFrame(
        scoped = false,
        surface = BoardSurface.Phone,
        overlayId = null,
        viewName = "compact",
        brightness = Brightness.Light,
      ),
    )
    assertFalse(
      CheckImagePolicy.shouldRequestInitialFrame(
        scoped = false,
        surface = BoardSurface.Phone,
        overlayId = null,
        viewName = "compact",
        brightness = Brightness.Dark,
      ),
    )
    assertFalse(
      CheckImagePolicy.shouldRequestInitialFrame(
        scoped = false,
        surface = BoardSurface.Phone,
        overlayId = "dialog",
        viewName = "compact",
        brightness = Brightness.Light,
      ),
    )
    assertTrue(
      CheckImagePolicy.shouldRequestInitialFrame(
        scoped = true,
        surface = BoardSurface.Wear,
        overlayId = "confirm",
        viewName = "watch",
        brightness = Brightness.Dark,
      ),
    )
  }

  @Test
  fun `hasRequiredPngs checks disk presence per scope and pass status`() {
    val dir = createTempDirectory("img-policy-")
    try {
      val compactLightFile = Files.write(dir.resolve("compact-light.png"), byteArrayOf(1))
      val largeLightFile = Files.write(dir.resolve("large-light.png"), byteArrayOf(2))
      val watchFile = Files.write(dir.resolve("watch-dark.png"), byteArrayOf(3))
      val missingFile = dir.resolve("missing.png")

      assertTrue(
        CheckImagePolicy.hasRequiredPngs(
          listOf(
            artifact("compact", Brightness.Light, pass = true, pngPath = compactLightFile),
            artifact("compact", Brightness.Dark, pass = true, pngPath = null),
            artifact("large", Brightness.Light, pass = true, pngPath = largeLightFile),
          ),
          scoped = false,
          surface = BoardSurface.Phone,
        ),
      )
      assertFalse(
        CheckImagePolicy.hasRequiredPngs(
          listOf(artifact("compact", Brightness.Light, pass = true, pngPath = missingFile)),
          scoped = false,
          surface = BoardSurface.Phone,
        ),
      )
      assertFalse(
        CheckImagePolicy.hasRequiredPngs(
          listOf(
            artifact("watch", Brightness.Dark, pass = true, pngPath = watchFile),
            artifact("watch-large", Brightness.Dark, pass = false, pngPath = null),
          ),
          scoped = false,
          surface = BoardSurface.Wear,
        ),
      )
      assertTrue(
        CheckImagePolicy.hasRequiredPngs(
          listOf(artifact("compact", Brightness.Dark, pass = false, pngPath = compactLightFile)),
          scoped = true,
          surface = BoardSurface.Phone,
        ),
      )
    } finally {
      dir.toFile().deleteRecursively()
    }
  }
}
