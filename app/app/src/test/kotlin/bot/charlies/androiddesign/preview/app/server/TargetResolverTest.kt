package bot.charlies.androiddesign.preview.app.server

import bot.charlies.androiddesign.preview.model.BoardMeta
import bot.charlies.androiddesign.preview.model.Brightness
import bot.charlies.androiddesign.preview.model.DirectionMeta
import bot.charlies.androiddesign.preview.model.OverlayMeta
import bot.charlies.androiddesign.preview.model.PhoneSurface
import bot.charlies.androiddesign.preview.model.Views
import bot.charlies.androiddesign.preview.model.WearSurface
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class TargetResolverTest {
  private val multiDirMeta =
    BoardMeta(
      surface = "phone",
      boardName = "Multi",
      directions =
        listOf(
          DirectionMeta(
            name = "Editorial",
            surface = "phone",
            startScreen = "home",
            screens = listOf("home", "detail"),
            overlays = listOf(OverlayMeta("sheet", "home")),
          ),
          DirectionMeta(
            name = "Compact",
            surface = "phone",
            startScreen = "feed",
            screens = listOf("feed"),
          ),
        ),
      views = PhoneSurface.views,
    )

  private val wearMeta =
    BoardMeta(
      surface = "wear",
      boardName = "Watch",
      directions = listOf(DirectionMeta("Main", "wear", "home", listOf("home"))),
      views = WearSurface.views,
    )

  @Test
  fun `resolveSingleTarget picks defaults and reports specific unknown codes`() {
    val ok =
      assertIs<TargetResolution.Ok<SingleTargetSelection>>(
        TargetResolver.resolveSingleTarget(multiDirMeta, null, null, null, null),
      )
    assertEquals("Editorial", ok.value.direction.name)
    assertEquals("home", ok.value.screenId)
    assertEquals(Views.Compact, ok.value.view)
    assertEquals(Brightness.Light, ok.value.brightness)
    assertEquals("Editorial__home", ok.value.prefix)

    val badDir =
      assertIs<TargetResolution.Error>(
        TargetResolver.resolveSingleTarget(multiDirMeta, "Nope", null, null, null),
      )
    assertEquals("unknown_direction", badDir.code)

    val badScreen =
      assertIs<TargetResolution.Error>(
        TargetResolver.resolveSingleTarget(multiDirMeta, "Compact", "home", null, null),
      )
    assertEquals("unknown_screen", badScreen.code)

    val badOverlay =
      assertIs<TargetResolution.Error>(
        TargetResolver.resolveSingleTarget(multiDirMeta, "Editorial", "home", "nope", null),
      )
    assertEquals("unknown_overlay", badOverlay.code)

    val badView =
      assertIs<TargetResolution.Error>(
        TargetResolver.resolveSingleTarget(multiDirMeta, "Editorial", "home", "sheet", "watch"),
      )
    assertEquals("unknown_view", badView.code)
  }

  @Test
  fun `resolveReportTargets validates views and slash-prefixed screens`() {
    val badView =
      assertIs<TargetResolution.Error>(
        TargetResolver.resolveReportTargets(
          meta = multiDirMeta,
          surface = PhoneSurface,
          requestedViews = listOf("nope"),
          requestedScreens = null,
        ),
      )
    assertEquals("unknown_view", badView.code)

    val badScreen =
      assertIs<TargetResolution.Error>(
        TargetResolver.resolveReportTargets(
          meta = multiDirMeta,
          surface = PhoneSurface,
          requestedViews = listOf("compact"),
          requestedScreens = listOf("missing"),
        ),
      )
    assertEquals("unknown_screen", badScreen.code)

    val ok =
      assertIs<TargetResolution.Ok<List<CheckTargetSpec>>>(
        TargetResolver.resolveReportTargets(
          meta = multiDirMeta,
          surface = PhoneSurface,
          requestedViews = listOf("compact"),
          requestedScreens = listOf("Editorial/home"),
        ),
      )
    assertEquals(listOf(null, "sheet"), ok.value.map { it.overlayId })
  }

  @Test
  fun `resolveCheckTargets expands default phone matrix, brightness filters, and rejects light on wear`() {
    val singleDirMeta =
      BoardMeta(
        surface = "phone",
        boardName = "Single",
        directions = listOf(DirectionMeta("Main", "phone", "home", listOf("home"))),
        views = PhoneSurface.views,
      )

    val full =
      assertIs<TargetResolution.Ok<CheckTargetSelection>>(
        TargetResolver.resolveCheckTargets(
          meta = singleDirMeta,
          direction = null,
          screen = null,
          view = null,
          brightness = null,
          scoped = false,
        ),
      )
    assertEquals(
      listOf(
        "compact" to Brightness.Light,
        "compact" to Brightness.Dark,
        "medium" to Brightness.Light,
        "expanded" to Brightness.Light,
        "large" to Brightness.Light,
      ),
      full.value.planned.map { it.view.name to it.brightness },
    )

    val darkOnly =
      assertIs<TargetResolution.Ok<CheckTargetSelection>>(
        TargetResolver.resolveCheckTargets(
          meta = singleDirMeta,
          direction = null,
          screen = null,
          view = null,
          brightness = Brightness.Dark,
          scoped = true,
        ),
      )
    assertEquals(
      listOf(
        "compact" to Brightness.Dark,
        "medium" to Brightness.Dark,
        "expanded" to Brightness.Dark,
        "large" to Brightness.Dark,
      ),
      darkOnly.value.planned.map { it.view.name to it.brightness },
    )

    val singleDark =
      assertIs<TargetResolution.Ok<CheckTargetSelection>>(
        TargetResolver.resolveCheckTargets(
          meta = singleDirMeta,
          direction = null,
          screen = null,
          view = "expanded",
          brightness = Brightness.Dark,
          scoped = true,
        ),
      )
    assertEquals(
      listOf("expanded" to Brightness.Dark),
      singleDark.value.planned.map { it.view.name to it.brightness },
    )

    val wearLight =
      assertIs<TargetResolution.Error>(
        TargetResolver.resolveCheckTargets(
          meta = wearMeta,
          direction = null,
          screen = null,
          view = null,
          brightness = Brightness.Light,
          scoped = true,
        ),
      )
    assertEquals("invalid_brightness", wearLight.code)

    val wearSingleLight =
      assertIs<TargetResolution.Error>(
        TargetResolver.resolveSingleTarget(
          meta = wearMeta,
          direction = null,
          screen = null,
          overlay = null,
          view = "watch",
          brightness = Brightness.Light,
        ),
      )
    assertEquals("invalid_brightness", wearSingleLight.code)
  }

  @Test
  fun `shared resolveMetaTargets and sanitizeSegment handle single, multi, and filtered targets`() {
    val single =
      listOf(DirectionMeta("Main Flow!", "phone", "home", listOf("home", "detail"), emptyList()))
    assertEquals(
      listOf("home", "detail"),
      resolveMetaTargets(single, screenFilter = null).map { it.prefix },
    )
    val multi =
      listOf(
        DirectionMeta("Main Flow!", "phone", "home", listOf("home"), emptyList()),
        DirectionMeta("   ", "phone", "home", listOf("home"), emptyList()),
      )
    assertEquals("Main_Flow_", sanitizeSegment("Main Flow!"))
    assertEquals("direction", sanitizeSegment("   "))
    assertEquals(
      listOf("Main_Flow___home", "direction__home"),
      resolveMetaTargets(multi, screenFilter = null).map { it.prefix },
    )
    assertEquals(
      listOf("Main_Flow___home"),
      resolveMetaTargets(multi, screenFilter = listOf("Main Flow!/home")).map { it.prefix },
    )
    assertEquals(
      listOf("Main_Flow___home"),
      resolveMetaTargets(multi, screenFilter = null, directionFilter = setOf("Main Flow!")).map {
        it.prefix
      },
    )
  }
}
