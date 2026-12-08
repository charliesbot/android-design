package bot.charlies.androiddesign.preview.render

import android.content.res.Configuration
import androidx.compose.material3.Text
import bot.charlies.androiddesign.preview.kit.designBoard
import bot.charlies.androiddesign.preview.kit.wearBoard
import bot.charlies.androiddesign.preview.model.DirectionMeta
import bot.charlies.androiddesign.preview.model.OverlayMeta
import bot.charlies.androiddesign.preview.model.PhoneSurface
import bot.charlies.androiddesign.preview.model.Views
import bot.charlies.androiddesign.preview.model.WearSurface
import com.android.resources.ScreenRound
import com.android.resources.UiMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ComposeBoardRendererTest {
  @Test
  fun `preparedRenderTarget scales dimensions pins fontScale and scopes darkOverride by surface`() {
    val sdk = TestLayoutlibSdk.sdk
    val phoneBoard =
      designBoard("PhoneTest") {
        direction("Editorial") { screen("home") { Text("Hi") } }
      }
    val phonePrepared =
      PreparedRenderTarget.from(
        RenderTargetRequest(
          board = phoneBoard,
          direction = phoneBoard.directions.single(),
          screenId = "home",
          view = Views.Compact,
          sourceFile = "Phone.explore.kt",
          sourceText = "",
          density = 2f,
          darkOverride = true,
        ),
      )
    assertTrue(phonePrepared.effectiveView.dark)
    assertEquals(Views.Compact.width * 2, phonePrepared.widthPx)
    assertEquals(Views.Compact.height * 2, phonePrepared.heightPx)
    assertEquals(320, phonePrepared.dpi)
    assertEquals(2, phonePrepared.perimeterPx)

    val (_, phoneCfg) = phonePrepared.createOverrideContext(sdk.context)
    assertEquals(Views.Compact.width, phoneCfg.screenWidthDp)
    assertEquals(Views.Compact.height, phoneCfg.screenHeightDp)
    assertEquals(1f, phoneCfg.fontScale, 0.001f)
    assertEquals(
      Configuration.UI_MODE_NIGHT_YES,
      phoneCfg.uiMode and Configuration.UI_MODE_NIGHT_MASK,
    )
    assertEquals(
      Configuration.SCREENLAYOUT_ROUND_NO,
      phoneCfg.screenLayout and Configuration.SCREENLAYOUT_ROUND_MASK,
    )
    val phoneDeviceConfig = ComposeBoardRenderer.deviceConfigFor(phonePrepared)
    assertEquals(UiMode.NORMAL, phoneDeviceConfig.uiMode)
    assertNull(phoneDeviceConfig.screenRound)

    val wearBoard =
      wearBoard("WearTest") {
        screen("main") { androidx.wear.compose.material3.Text("Watch") }
      }
    val wearPrepared =
      PreparedRenderTarget.from(
        RenderTargetRequest(
          board = wearBoard,
          direction = wearBoard.directions.single(),
          screenId = "main",
          view = Views.Watch,
          sourceFile = "Wear.explore.kt",
          sourceText = "",
          density = 1.5f,
          darkOverride = false,
        ),
      )
    assertTrue(wearPrepared.effectiveView.dark, "Wear view must ignore light darkOverride")
    assertFalse(phonePrepared.effectiveView.round)
    assertTrue(wearPrepared.effectiveView.round)
    assertEquals((Views.Watch.width * 1.5f).toInt(), wearPrepared.widthPx)
    assertEquals((Views.Watch.width * 1.5f * 0.6f), wearPrepared.minScrollerWidthPx, 0.01f)
    assertEquals(Views.Watch.height * 1.5f / 2f, wearPrepared.scrollStepPx, 0.01f)

    val (_, wearCfg) = wearPrepared.createOverrideContext(sdk.context)
    assertEquals(
      Configuration.UI_MODE_NIGHT_YES,
      wearCfg.uiMode and Configuration.UI_MODE_NIGHT_MASK,
    )
    assertEquals(
      Configuration.SCREENLAYOUT_ROUND_YES,
      wearCfg.screenLayout and Configuration.SCREENLAYOUT_ROUND_MASK,
    )
    val wearDeviceConfig = ComposeBoardRenderer.deviceConfigFor(wearPrepared)
    assertEquals(UiMode.WATCH, wearDeviceConfig.uiMode)
    assertEquals(ScreenRound.ROUND, wearDeviceConfig.screenRound)
  }

  @Test
  fun `buildBoardMeta maps directions screens overlays and views`() {
    val board =
      designBoard("Plates") {
        direction("Main") {
          screen("home") { Text("Home") }
          screen("detail") { Text("Detail") }
          overlay("confirm", screen = "home") { Text("Confirm") }
        }
      }
    val meta = ComposeBoardRenderer.buildBoardMeta(board)
    assertEquals("phone", meta.surface)
    assertEquals("Plates", meta.boardName)
    assertEquals(PhoneSurface.views, meta.views)
    assertEquals(
      listOf(
        DirectionMeta(
          name = "Main",
          surface = "phone",
          startScreen = "home",
          screens = listOf("home", "detail"),
          overlays = listOf(OverlayMeta(id = "confirm", screen = "home")),
        ),
      ),
      meta.directions,
    )

    val wear = wearBoard("Watch") { screen("main") { androidx.wear.compose.material3.Text("W") } }
    val wearMeta = ComposeBoardRenderer.buildBoardMeta(wear)
    assertEquals("wear", wearMeta.surface)
    assertEquals(WearSurface.views, wearMeta.views)
  }
}
