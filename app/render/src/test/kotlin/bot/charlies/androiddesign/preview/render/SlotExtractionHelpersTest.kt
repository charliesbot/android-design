package bot.charlies.androiddesign.preview.render

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import bot.charlies.androiddesign.preview.domain.findings.Contrast
import bot.charlies.androiddesign.preview.kit.BoardSurface
import bot.charlies.androiddesign.preview.model.M3Component
import bot.charlies.androiddesign.preview.model.WearComponent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SlotExtractionHelpersTest {
  @Test
  fun `lutPixelContrastSampler matches WCAG contrast formula`() {
    val w = 32
    val h = 32
    val rgba = ByteArray(w * h * 4)
    val bgR = 0x1C
    val bgG = 0x1B
    val bgB = 0x1F
    for (i in 0 until w * h) {
      rgba[i * 4] = bgR.toByte()
      rgba[i * 4 + 1] = bgG.toByte()
      rgba[i * 4 + 2] = bgB.toByte()
      rgba[i * 4 + 3] = 0xFF.toByte()
    }
    val frame = RawRgbaFrame(w, h, rgba)
    val lineRect = Rect(8f, 8f, 24f, 18f)
    val sample =
      LutPixelContrastSampler.sample(
        frame = frame,
        fgColor = Color.White,
        lineRectsPx = listOf(lineRect),
        perimeterPx = 2,
      )
    assertNotNull(sample)
    assertEquals("#FFFFFF", sample.fgHex)
    assertEquals("#1C1B1F", sample.bgHex)
    val expectedRatio = Contrast.ratio("#FFFFFF", "#1C1B1F")!!
    assertEquals(expectedRatio, sample.ratio, 0.01)
  }

  @Test
  fun `callNameMapper covers phone and wear components`() {
    assertEquals(
      M3Component.Button.wire,
      CallNameMapper.map("FilledTonalButton", BoardSurface.Phone),
    )
    assertEquals(
      M3Component.BottomSheet.wire,
      CallNameMapper.map("ModalBottomSheet", BoardSurface.Phone),
    )
    assertEquals(M3Component.Scrim.wire, CallNameMapper.map("Scrim", BoardSurface.Phone))
    assertEquals(WearComponent.Screen.wire, CallNameMapper.map("ScreenScaffold", BoardSurface.Wear))
    assertEquals(WearComponent.EdgeButton.wire, CallNameMapper.map("EdgeButton", BoardSurface.Wear))
    assertEquals("DatePicker", CallNameMapper.map("DatePicker", BoardSurface.Wear))
    assertTrue(CallNameMapper.isKnown("FilledTonalButton", BoardSurface.Phone))
    assertTrue(CallNameMapper.isKnown("ScreenScaffold", BoardSurface.Wear))
    assertFalse(CallNameMapper.isKnown("UnknownWidget", BoardSurface.Phone))
    assertFalse(CallNameMapper.isKnown(null, BoardSurface.Wear))
    assertFalse(CallNameMapper.isKnown("  ", BoardSurface.Phone))
  }
}
