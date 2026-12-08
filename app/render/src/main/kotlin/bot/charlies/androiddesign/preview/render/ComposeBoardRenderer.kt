package bot.charlies.androiddesign.preview.render

import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.view.ViewRootImpl_Accessor
import android.view.WindowManagerGlobal
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.InternalComposeApi
import androidx.compose.runtime.currentComposer
import androidx.compose.runtime.tooling.ComposeToolingApi
import androidx.compose.runtime.tooling.CompositionData
import androidx.compose.runtime.tooling.LocalInspectionTables
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.isDebugInspectorInfoEnabled
import androidx.compose.ui.unit.Density as ComposeDensity
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.PaparazziSdk
import bot.charlies.androiddesign.preview.domain.findings.ScrolledTree
import bot.charlies.androiddesign.preview.kit.BoardSurface
import bot.charlies.androiddesign.preview.kit.DirectionSpec
import bot.charlies.androiddesign.preview.kit.ExplorationBoard
import bot.charlies.androiddesign.preview.kit.ExploreBoardFrame
import bot.charlies.androiddesign.preview.model.BoardMeta
import bot.charlies.androiddesign.preview.model.Brightness
import bot.charlies.androiddesign.preview.model.DesignSystem
import bot.charlies.androiddesign.preview.model.Device
import bot.charlies.androiddesign.preview.model.DirectionMeta
import bot.charlies.androiddesign.preview.model.LayoutTree
import bot.charlies.androiddesign.preview.model.OverlayMeta
import bot.charlies.androiddesign.preview.model.PaletteVariant
import bot.charlies.androiddesign.preview.model.ThemeOverride
import bot.charlies.androiddesign.preview.model.ViewSpec
import com.android.resources.Density
import com.android.resources.NightMode
import com.android.resources.ScreenOrientation
import com.android.resources.ScreenRound
import com.android.resources.ScreenSize
import com.android.resources.UiMode
import java.awt.image.BufferedImage
import java.nio.file.Path
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.math.roundToInt

/** Inputs for rendering a single screen or overlay target of an [ExplorationBoard]. */
data class RenderTargetRequest(
  val board: ExplorationBoard,
  val direction: DirectionSpec,
  val screenId: String,
  val view: ViewSpec,
  val sourceFile: String,
  val sourceText: String,
  val designMd: ThemeOverride? = null,
  val overlayId: String? = null,
  val density: Float = 2f,
  val darkOverride: Boolean? = null,
  val seedOverride: String? = null,
  val variantOverride: String? = null,
  val assetResolver: ((String) -> ImageBitmap?)? = null,
  val explorationDir: Path? = null,
)

/** Resolved dimensions, theme, and view configuration derived from a [RenderTargetRequest]. */
data class PreparedRenderTarget(
  val request: RenderTargetRequest,
  val effectiveView: ViewSpec,
  val designSystem: DesignSystem,
  val widthPx: Int,
  val heightPx: Int,
  val dpi: Int,
  val perimeterPx: Int,
) {
  val minScrollerWidthPx: Float
    get() = widthPx * 0.6f

  val scrollStepPx: Float
    get() = effectiveView.height * request.density / 2f

  fun createOverrideContext(base: Context): Pair<Context, Configuration> {
    val cfg = Configuration(base.resources.configuration)
    cfg.densityDpi = dpi
    cfg.fontScale = 1f
    cfg.screenWidthDp = effectiveView.width
    cfg.screenHeightDp = effectiveView.height
    cfg.smallestScreenWidthDp = minOf(effectiveView.width, effectiveView.height)
    cfg.uiMode =
      (cfg.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
        if (effectiveView.dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
    cfg.screenLayout =
      (cfg.screenLayout and Configuration.SCREENLAYOUT_ROUND_MASK.inv()) or
        if (effectiveView.round) Configuration.SCREENLAYOUT_ROUND_YES
        else Configuration.SCREENLAYOUT_ROUND_NO
    val wrapped =
      object : ContextThemeWrapper(base, base.theme) {
        init {
          applyOverrideConfiguration(cfg)
        }
      }
    return wrapped to cfg
  }

  companion object {
    private const val BASE_DPI = 160f

    fun from(request: RenderTargetRequest): PreparedRenderTarget {
      val effectiveView =
        if (request.darkOverride != null) {
          request.view.withBrightness(
            if (request.darkOverride) Brightness.Dark else Brightness.Light,
          )
        } else {
          request.view
        }
      val variant = request.variantOverride?.let { PaletteVariant.fromWire(it) }
      val designSystem =
        request.board.resolveDesignSystem(
          designMd = request.designMd,
          seedOverride = request.seedOverride,
          variantOverride = variant,
        )
      return PreparedRenderTarget(
        request = request,
        effectiveView = effectiveView,
        designSystem = designSystem,
        widthPx = (effectiveView.width * request.density).roundToInt().coerceAtLeast(1),
        heightPx = (effectiveView.height * request.density).roundToInt().coerceAtLeast(1),
        dpi = (BASE_DPI * request.density).roundToInt().coerceAtLeast(120),
        perimeterPx = (1f * request.density).roundToInt().coerceAtLeast(1),
      )
    }
  }
}

/** Output of rendering, settling, and optionally scrolling a single board target. */
data class BoardRenderResult(
  val target: PreparedRenderTarget,
  val tree: LayoutTree,
  val endTree: LayoutTree?,
  val frame: RawRgbaFrame,
  val endFrame: RawRgbaFrame?,
  val renderMs: Double,
)

/**
 * Layoutlib Compose board renderer. Owns target preparation, Compose settling, virtual clock frame
 * capture, slot tree extraction, and Wear list auto-scroll directly on top of [PaparazziSdk].
 */
@OptIn(ComposeToolingApi::class, InternalComposeApi::class)
class ComposeBoardRenderer(private val sdk: PaparazziSdk) {
  private val navOwner =
    object : NavigationEventDispatcherOwner {
      override val navigationEventDispatcher = NavigationEventDispatcher()
    }

  suspend fun render(request: RenderTargetRequest): BoardRenderResult {
    val startNs = System.nanoTime()
    isDebugInspectorInfoEnabled = true
    val prepared = PreparedRenderTarget.from(request)
    val inspectionTables = Collections.synchronizedSet(LinkedHashSet<CompositionData>())
    var rootCoords: LayoutCoordinates? = null
    var emptyDetailScreen: String? = null

    sdk.resetSession(deviceConfigFor(prepared))
    val (overrideCtx, overrideCfg) = prepared.createOverrideContext(sdk.context)
    val composeView =
      ComposeView(sdk.context).apply {
        layoutParams =
          ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
          )
        setContent {
          currentComposer.collectParameterInformation()
          inspectionTables.add(currentComposer.compositionData)
          CompositionLocalProvider(LocalInspectionTables provides inspectionTables) {
            RenderBoardContent(
              target = prepared,
              overrideContext = overrideCtx,
              overrideConfig = overrideCfg,
              inspectionTables = inspectionTables,
              navigationEventDispatcherOwner = navOwner,
              onRootCoordinates = { rootCoords = it },
              onEmptyDetail = { emptyDetailScreen = it },
            )
          }
        }
      }

    return sdk.openSession(composeView).use { driverSession ->
      var frameIndex = 0
      var lastFrameTimeNanos = 0L

      val driver =
        object : WearScrollDriver {
          override suspend fun advanceFrame(): FrameStatus {
            val nowNanos = frameIndex * SettlePolicy.FRAME_NS
            lastFrameTimeNanos = nowNanos
            frameIndex++
            val status = driverSession.advanceFrame(nowNanos)
            val secondaryWindows = windowViewsOrFallback(composeView).drop(1)
            val awaitingAttach = secondaryWindows.any { !it.isAttachedToWindow || it.width == 0 }
            return FrameStatus(
              workPending = status.hasPendingWork,
              overlayPresent = secondaryWindows.isNotEmpty(),
              awaitingOverlayAttach = awaitingAttach,
            )
          }

          override suspend fun finishSettle() {
            // captureFrame redraws at lastFrameTimeNanos.
          }

          override suspend fun scrollOnce(): Boolean {
            val roots =
              OverlayWindowHelper.collectComposeRoots(windowViewsOrFallback(composeView)).map {
                it.semanticsOwner.unmergedRootSemanticsNode
              }
            return WearScrollHelper.scrollDown(
              roots = roots,
              minWidthPx = prepared.minScrollerWidthPx,
              stepPx = prepared.scrollStepPx,
            )
          }
        }

      fun captureCurrentFrame(): RawRgbaFrame =
        driverSession.captureFrame(lastFrameTimeNanos).toRawRgba()

      fun extractCurrentTree(frame: RawRgbaFrame): LayoutTree =
        extractTree(
          target = prepared,
          windows = windowViewsOrFallback(composeView),
          inspectionTables = inspectionTables,
          rootCoords = rootCoords,
          frame = frame,
          emptyDetailScreen = emptyDetailScreen,
        )

      SettlePolicy.settle(driver, SettlePolicy.MAX_SETTLE_FRAMES)
      val initialFrame = captureCurrentFrame()
      var finalTree = extractCurrentTree(initialFrame)
      var endTree: LayoutTree? = null
      var endFrame: RawRgbaFrame? = null

      if (
        shouldAutoScrollWear(
          target = prepared,
          windows = windowViewsOrFallback(composeView),
          inspectionTables = inspectionTables,
          initialTree = finalTree,
        )
      ) {
        val positions = mutableListOf(finalTree)
        val scrolled =
          SettlePolicy.scrollThrough(driver) {
            val stepFrame = captureCurrentFrame()
            stepFrame to extractCurrentTree(stepFrame)
          }
        for ((stepFrame, stepTree) in scrolled) {
          positions += stepTree
          endFrame = stepFrame
        }
        if (scrolled.isNotEmpty() && positions.size > 1) {
          finalTree = ScrolledTree.merge(positions)
          endTree = positions.last()
        }
      }

      val elapsedMs = (System.nanoTime() - startNs) / NANOS_PER_MS
      BoardRenderResult(
        target = prepared,
        tree = finalTree,
        endTree = endTree,
        frame = initialFrame,
        endFrame = endFrame,
        renderMs = elapsedMs,
      )
    }
  }

  private fun windowViewsOrFallback(fallback: View): List<View> {
    val windows = WindowManagerGlobal.getInstance().windowViews
    return if (windows.isNotEmpty()) windows else listOf(fallback)
  }

  private fun collectExplicitWindowOffsets(windows: List<View>): IdentityHashMap<View, Offset> {
    val explicitOffsets = IdentityHashMap<View, Offset>()
    for (win in windows.drop(1)) {
      val root = win.viewRootImpl ?: continue
      val winFrame = ViewRootImpl_Accessor.getWindowFrame(root) ?: continue
      explicitOffsets[win] = Offset(winFrame.left.toFloat(), winFrame.top.toFloat())
    }
    return explicitOffsets
  }

  private fun shouldAutoScrollWear(
    target: PreparedRenderTarget,
    windows: List<View>,
    inspectionTables: Set<CompositionData>,
    initialTree: LayoutTree,
  ): Boolean {
    if (target.request.board.surface != BoardSurface.Wear || target.request.overlayId != null) {
      return false
    }
    if (WearScrollHelper.hasWearPicker(inspectionTables, initialTree)) {
      return false
    }
    val composeRoots = OverlayWindowHelper.collectComposeRoots(windows)
    val unmergedRoots = composeRoots.map { it.semanticsOwner.unmergedRootSemanticsNode }
    return WearScrollHelper.findVerticalScroller(unmergedRoots, target.minScrollerWidthPx) != null
  }

  private fun extractTree(
    target: PreparedRenderTarget,
    windows: List<View>,
    inspectionTables: Set<CompositionData>,
    rootCoords: LayoutCoordinates?,
    frame: RawRgbaFrame,
    emptyDetailScreen: String?,
  ): LayoutTree {
    val composeRoots = OverlayWindowHelper.collectComposeRoots(windows)
    val mergedRoots = composeRoots.map { it.semanticsOwner.rootSemanticsNode }
    val unmergedRoots = composeRoots.map { it.semanticsOwner.unmergedRootSemanticsNode }
    val explicitOffsets = collectExplicitWindowOffsets(windows)
    val layoutWindowOffsets =
      OverlayWindowHelper.buildLayoutWindowOffsets(
        mainDecorView = windows.first(),
        composeRoots = composeRoots,
        tables = inspectionTables,
        explicitWindowOffsets = explicitOffsets,
      )
    return AndroidSlotTreeExtractor.extract(
        tables = inspectionTables,
        mergedRoots = mergedRoots,
        unmergedRoots = unmergedRoots,
        rootCoordinates = rootCoords,
        frame = frame,
        screen = target.request.screenId,
        view = target.effectiveView,
        surface = target.request.board.surface,
        explorationFile = target.request.sourceFile,
        sourceText = target.request.sourceText,
        density = target.request.density,
        perimeterPx = target.perimeterPx,
        emptyDetailLists = listOfNotNull(emptyDetailScreen),
        layoutWindowOffsets = layoutWindowOffsets,
      )
      .tree
  }

  companion object {
    private const val NANOS_PER_MS = 1_000_000.0

    fun buildBoardMeta(board: ExplorationBoard): BoardMeta =
      BoardMeta(
        surface = board.surfaceSpec.key,
        boardName = board.name,
        directions =
          board.directions.map { d ->
            DirectionMeta(
              name = d.name,
              surface = board.surfaceSpec.key,
              startScreen = d.startScreen,
              screens = d.screenIds,
              overlays = d.overlays.map { o -> OverlayMeta(o.id, o.screen) },
            )
          },
        views = board.surfaceSpec.views,
      )

    fun boardThemeOverride(board: ExplorationBoard): ThemeOverride? = board.toThemeOverride()

    fun deviceConfigFor(target: PreparedRenderTarget): DeviceConfig {
      val view = target.effectiveView
      val w = target.widthPx
      val h = target.heightPx
      val isWatch = view.device == Device.Watch
      return DeviceConfig(
        screenHeight = h,
        screenWidth = w,
        xdpi = target.dpi,
        ydpi = target.dpi,
        orientation = if (w > h) ScreenOrientation.LANDSCAPE else ScreenOrientation.PORTRAIT,
        uiMode = if (isWatch) UiMode.WATCH else UiMode.NORMAL,
        nightMode = if (view.dark) NightMode.NIGHT else NightMode.NOTNIGHT,
        density = Density.create(target.dpi),
        fontScale = 1f,
        size =
          when {
            isWatch -> ScreenSize.SMALL
            view.width >= 840 -> ScreenSize.XLARGE
            view.width >= 600 -> ScreenSize.LARGE
            else -> ScreenSize.NORMAL
          },
        softButtons = false,
        screenRound = if (view.round) ScreenRound.ROUND else null,
      )
    }
  }
}

@OptIn(ComposeToolingApi::class)
@Composable
internal fun RenderBoardContent(
  target: PreparedRenderTarget,
  overrideContext: Context,
  overrideConfig: Configuration,
  inspectionTables: MutableSet<CompositionData>,
  navigationEventDispatcherOwner: NavigationEventDispatcherOwner? = null,
  onRootCoordinates: (LayoutCoordinates) -> Unit,
  onEmptyDetail: (String?) -> Unit,
) {
  val provided = buildList {
    add(LocalContext provides overrideContext)
    add(LocalConfiguration provides overrideConfig)
    add(
      LocalDensity provides ComposeDensity(target.request.density, fontScale = 1f),
    )
    if (navigationEventDispatcherOwner != null) {
      add(LocalNavigationEventDispatcherOwner provides navigationEventDispatcherOwner)
    }
  }
    .toTypedArray()
  CompositionLocalProvider(*provided) {
    Box(Modifier.onGloballyPositioned(onRootCoordinates)) {
      InspectedSubcomposition(inspectionTables) {
        ExploreBoardFrame(
          board = target.request.board,
          direction = target.request.direction,
          screenId = target.request.screenId,
          view = target.effectiveView,
          designSystem = target.designSystem,
          explorationDir = target.request.explorationDir,
          overlayId = target.request.overlayId,
          assetResolver = target.request.assetResolver,
          onEmptyDetail = onEmptyDetail,
        )
      }
    }
  }
}

@OptIn(ComposeToolingApi::class)
@Composable
internal fun InspectedSubcomposition(
  tables: MutableSet<CompositionData>,
  content: @Composable () -> Unit,
) {
  if (LocalInspectionTables.current == null) {
    currentComposer.collectParameterInformation()
  }
  CompositionLocalProvider(LocalInspectionTables provides tables) {
    SubcomposeLayout { constraints ->
      val placeables = subcompose(Unit) { content() }.map { it.measure(constraints) }
      val width = placeables.maxOfOrNull { it.width } ?: constraints.minWidth
      val height = placeables.maxOfOrNull { it.height } ?: constraints.minHeight
      layout(width, height) { placeables.forEach { it.placeRelative(0, 0) } }
    }
  }
}

internal fun BufferedImage.toRawRgba(): RawRgbaFrame {
  val out = ByteArray(width * height * 4)
  var i = 0
  for (y in 0 until height) {
    for (x in 0 until width) {
      val argb = getRGB(x, y)
      out[i++] = (argb ushr 16).toByte()
      out[i++] = (argb ushr 8).toByte()
      out[i++] = argb.toByte()
      out[i++] = (argb ushr 24).toByte()
    }
  }
  return RawRgbaFrame(width = width, height = height, bytes = out)
}
