package bot.charlies.androiddesign.preview.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.Posture
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.SupportingPaneSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberSupportingPaneSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import androidx.wear.compose.navigation3.rememberSwipeDismissableSceneStrategy
import androidx.window.core.layout.WindowSizeClass
import androidx.window.core.layout.computeWindowSizeClass
import bot.charlies.androiddesign.preview.domain.design.DesignSystemResolver
import bot.charlies.androiddesign.preview.feature.preview.theme.ProposalTheme
import bot.charlies.androiddesign.preview.feature.preview.theme.wear.ProvideWearTheme
import bot.charlies.androiddesign.preview.model.DesignSystem
import bot.charlies.androiddesign.preview.model.MaterialOverride
import bot.charlies.androiddesign.preview.model.PaletteVariant
import bot.charlies.androiddesign.preview.model.PhoneSurface
import bot.charlies.androiddesign.preview.model.SchemeOverride
import bot.charlies.androiddesign.preview.model.SizeClass
import bot.charlies.androiddesign.preview.model.SurfaceSpec
import bot.charlies.androiddesign.preview.model.ThemeOverride
import bot.charlies.androiddesign.preview.model.TypeRole
import bot.charlies.androiddesign.preview.model.TypographyOverride
import bot.charlies.androiddesign.preview.model.ViewSpec
import bot.charlies.androiddesign.preview.model.WearSurface
import java.nio.file.Path
import java.util.Locale
import kotlin.math.roundToInt

internal val ExplorePaneKey = SemanticsPropertyKey<String>("ExplorePane")

/** Marks where a direction's [DirectionScope.shell] draws its screens, for the slot tree. */
internal val ExploreShellKey = SemanticsPropertyKey<Unit>("ExploreShell")

/** A direction's app shell: draws chrome around `content`, the screens on show at `screenId`. */
internal typealias BoardShell =
  @Composable (screenId: String, content: @Composable () -> Unit) -> Unit

typealias BoardSurface = bot.charlies.androiddesign.preview.model.BoardSurface

/** How a direction's screens are laid out: one at a time, or as Material pane scaffold entries. */
internal sealed interface PaneStrategy {
  data object Single : PaneStrategy

  data object SupportingPane : PaneStrategy

  class ListDetail(
    val detailId: String,
    val placeholder: (@Composable () -> Unit)?,
    val listPaneWidth: Dp?,
  ) : PaneStrategy
}

data class ExplorationOverlay(
  val id: String,
  val screen: String? = null,
  val content: @Composable () -> Unit,
)

data class ExplorationScreen(
  val id: String,
  val backStack: List<String>,
  val hasPlaceholder: Boolean = false,
  val isListPane: Boolean = false,
  val paneRole: PaneKind = PaneKind.Single,
  val content: @Composable (onPush: (String) -> Unit) -> Unit,
)

enum class PaneKind {
  Single,
  List,
  Detail,
  Main,
  Supporting,
}

class DirectionSpec
internal constructor(
  val name: String,
  val surface: BoardSurface,
  internal val screens: Map<String, ExplorationScreen>,
  val startScreen: String,
  val overlays: List<ExplorationOverlay>,
  internal val paneStrategy: PaneStrategy,
  internal val shell: BoardShell? = null,
) {
  val screenIds: List<String>
    get() = screens.keys.toList()

  fun overlaysFor(screenId: String): List<ExplorationOverlay> = overlays.filter {
    (it.screen ?: startScreen) == screenId
  }
}

class ExplorationBoard
internal constructor(
  val name: String,
  val surface: BoardSurface,
  val seedHex: String?,
  val variant: PaletteVariant?,
  val contrast: Double?,
  val brandFont: BundledFont?,
  val directions: List<DirectionSpec>,
) {
  val surfaceSpec: SurfaceSpec
    get() = if (surface == BoardSurface.Wear) WearSurface else PhoneSurface

  fun resolveDesignSystem(
    designMd: ThemeOverride? = null,
    seedOverride: String? = null,
    variantOverride: PaletteVariant? = null,
  ): DesignSystem =
    DesignSystemResolver.resolve(
      designMd,
      toThemeOverride(seedOverride = seedOverride, variantOverride = variantOverride),
      surfaceSpec,
    )

  internal fun toThemeOverride(
    seedOverride: String? = null,
    variantOverride: PaletteVariant? = null,
  ): ThemeOverride? {
    val effectiveSeed = seedOverride ?: seedHex
    val effectiveVariant = variantOverride ?: variant
    val typographyOverrides =
      if (surface == BoardSurface.Phone && brandFont != null && !brandFont.setsAnyText) {
        buildMap {
          for (role in TypeRole.entries) {
            if (brandFont.allows(role.group, role)) {
              put(
                role.kebab,
                TypographyOverride(
                  fontFamily = brandFont.family,
                  fontWeight = brandFont.voice?.weight,
                  fontVariation = brandFont.voice?.variation,
                ),
              )
            }
          }
        }
      } else {
        emptyMap()
      }
    val hasBoardTheme =
      effectiveSeed != null ||
        effectiveVariant != null ||
        contrast != null ||
        typographyOverrides.isNotEmpty()
    if (!hasBoardTheme) return null
    return ThemeOverride(
      name = name,
      colors = effectiveSeed?.let { mapOf("primary" to it) } ?: emptyMap(),
      typography = typographyOverrides,
      material =
        if (effectiveSeed != null || effectiveVariant != null || contrast != null) {
          MaterialOverride(
            scheme =
              SchemeOverride(
                seed = effectiveSeed,
                variant = effectiveVariant?.wire,
                contrast = contrast,
              ),
          )
        } else {
          null
        },
    )
  }
}

class DirectionScope internal constructor() {
  private val screens = linkedMapOf<String, ExplorationScreen>()
  private val overlays = mutableListOf<ExplorationOverlay>()
  private var paneStrategy: PaneStrategy = PaneStrategy.Single
  private var shellBlock: BoardShell? = null

  /**
   * Wraps every screen of the direction in app chrome, as an app's shell wraps its `NavDisplay`.
   * [content] draws the screens; `screenId` is the top of the back stack.
   */
  fun shell(content: @Composable (screenId: String, content: @Composable () -> Unit) -> Unit) {
    check(shellBlock == null) { "A direction declares at most one shell" }
    shellBlock = content
  }

  fun screen(id: String = "main", content: @Composable () -> Unit) {
    require(id.isNotBlank()) { "Screen id cannot be blank" }
    screens[id] = ExplorationScreen(id = id, backStack = listOf(id), content = { content() })
  }

  fun listDetail(
    id: String = "list",
    detailId: String = "detail",
    list: @Composable (onOpenDetail: () -> Unit) -> Unit,
    detail: @Composable () -> Unit,
    placeholder: (@Composable () -> Unit)? = null,
    listPaneWidth: Dp? = null,
  ) {
    require(listPaneWidth == null || (listPaneWidth.value.isFinite() && listPaneWidth > 0.dp)) {
      "listPaneWidth must be a finite, positive width"
    }
    paneStrategy = PaneStrategy.ListDetail(detailId, placeholder, listPaneWidth)
    screens[id] =
      ExplorationScreen(
        id = id,
        backStack = listOf(id),
        hasPlaceholder = placeholder != null,
        isListPane = true,
        paneRole = PaneKind.List,
        content = { push -> list { push(detailId) } },
      )
    screens[detailId] =
      ExplorationScreen(
        id = detailId,
        backStack = listOf(id, detailId),
        hasPlaceholder = placeholder != null,
        paneRole = PaneKind.Detail,
        content = { detail() },
      )
  }

  fun supportingPane(
    id: String = "main",
    supportingId: String = "supporting",
    main: @Composable (onOpenSupporting: () -> Unit) -> Unit,
    supporting: @Composable () -> Unit,
  ) {
    paneStrategy = PaneStrategy.SupportingPane
    screens[id] =
      ExplorationScreen(
        id = id,
        backStack = listOf(id),
        paneRole = PaneKind.Main,
        content = { push -> main { push(supportingId) } },
      )
    screens[supportingId] =
      ExplorationScreen(
        id = supportingId,
        backStack = listOf(id, supportingId),
        paneRole = PaneKind.Supporting,
        content = { supporting() },
      )
  }

  fun overlay(id: String, screen: String? = null, content: @Composable () -> Unit) {
    require(id.isNotBlank()) { "Overlay id cannot be blank" }
    overlays += ExplorationOverlay(id = id, screen = screen, content = content)
  }

  internal fun build(name: String): DirectionSpec {
    require(screens.isNotEmpty()) { "Direction '$name' must declare at least one screen" }
    return DirectionSpec(
      name = name,
      surface = BoardSurface.Phone,
      screens = screens.toMap(),
      startScreen = screens.keys.first(),
      overlays = overlays.toList(),
      paneStrategy = paneStrategy,
      shell = shellBlock,
    )
  }

  internal fun mergeInto(extraDirections: MutableList<DirectionSpec>, fallbackName: String) {
    if (screens.isNotEmpty()) {
      extraDirections += build(fallbackName)
    } else {
      require(shellBlock == null) {
        "A top-level shell needs top-level screens; declare the shell inside each direction"
      }
    }
  }
}

class WearDirectionScope internal constructor() {
  private val screens = linkedMapOf<String, ExplorationScreen>()
  private val overlays = mutableListOf<ExplorationOverlay>()

  fun screen(id: String = "main", content: @Composable () -> Unit) {
    require(id.isNotBlank()) { "Screen id cannot be blank" }
    screens[id] = ExplorationScreen(id = id, backStack = listOf(id), content = { content() })
  }

  fun overlay(id: String, screen: String? = null, content: @Composable () -> Unit) {
    require(id.isNotBlank()) { "Overlay id cannot be blank" }
    overlays += ExplorationOverlay(id = id, screen = screen, content = content)
  }

  internal fun build(name: String): DirectionSpec {
    require(screens.isNotEmpty()) { "Wear direction '$name' must declare at least one screen" }
    return DirectionSpec(
      name = name,
      surface = BoardSurface.Wear,
      screens = screens.toMap(),
      startScreen = screens.keys.first(),
      overlays = overlays.toList(),
      paneStrategy = PaneStrategy.Single,
    )
  }

  internal fun hasScreens(): Boolean = screens.isNotEmpty()
}

class DesignBoardScope internal constructor() {
  private val namedDirections = mutableListOf<DirectionSpec>()
  private val defaultScope = DirectionScope()

  fun direction(name: String, block: DirectionScope.() -> Unit) {
    namedDirections += DirectionScope().apply(block).build(name)
  }

  fun shell(content: @Composable (screenId: String, content: @Composable () -> Unit) -> Unit) =
    defaultScope.shell(content)

  fun screen(id: String = "main", content: @Composable () -> Unit) =
    defaultScope.screen(id, content)

  fun listDetail(
    id: String = "list",
    detailId: String = "detail",
    list: @Composable (onOpenDetail: () -> Unit) -> Unit,
    detail: @Composable () -> Unit,
    placeholder: (@Composable () -> Unit)? = null,
    listPaneWidth: Dp? = null,
  ) = defaultScope.listDetail(id, detailId, list, detail, placeholder, listPaneWidth)

  fun supportingPane(
    id: String = "main",
    supportingId: String = "supporting",
    main: @Composable (onOpenSupporting: () -> Unit) -> Unit,
    supporting: @Composable () -> Unit,
  ) = defaultScope.supportingPane(id, supportingId, main, supporting)

  fun overlay(id: String, screen: String? = null, content: @Composable () -> Unit) =
    defaultScope.overlay(id, screen, content)

  internal fun finish(defaultDirectionName: String): List<DirectionSpec> {
    val all = mutableListOf<DirectionSpec>()
    all.addAll(namedDirections)
    defaultScope.mergeInto(all, defaultDirectionName)
    require(all.isNotEmpty()) { "designBoard must declare at least one direction or screen" }
    return all
  }
}

class WearBoardScope internal constructor() {
  private val namedDirections = mutableListOf<DirectionSpec>()
  private val defaultScope = WearDirectionScope()

  fun direction(name: String, block: WearDirectionScope.() -> Unit) {
    namedDirections += WearDirectionScope().apply(block).build(name)
  }

  fun screen(id: String = "main", content: @Composable () -> Unit) =
    defaultScope.screen(id, content)

  fun overlay(id: String, screen: String? = null, content: @Composable () -> Unit) =
    defaultScope.overlay(id, screen, content)

  internal fun finish(defaultDirectionName: String): List<DirectionSpec> {
    val all = mutableListOf<DirectionSpec>()
    all.addAll(namedDirections)
    if (defaultScope.hasScreens()) {
      all += defaultScope.build(defaultDirectionName)
    }
    require(all.isNotEmpty()) { "wearBoard must declare at least one direction or screen" }
    return all
  }
}

internal fun seedLongToHex(seed: Long?): String? = seed?.let {
  "#%06X".format(Locale.ROOT, it and 0xFFFFFFL)
}

fun designBoard(
  name: String = "Exploration",
  seed: Long? = null,
  variant: PaletteVariant? = null,
  contrast: Double? = null,
  brandFont: BundledFont? = null,
  block: DesignBoardScope.() -> Unit,
): ExplorationBoard {
  val scope = DesignBoardScope().apply(block)
  val directions = scope.finish(name)
  return ExplorationBoard(
    name = name,
    surface = BoardSurface.Phone,
    seedHex = seedLongToHex(seed),
    variant = variant,
    contrast = contrast?.coerceIn(-1.0, 1.0),
    brandFont = brandFont,
    directions = directions,
  )
}

fun wearBoard(
  name: String = "Wear exploration",
  seed: Long? = null,
  block: WearBoardScope.() -> Unit,
): ExplorationBoard {
  val scope = WearBoardScope().apply(block)
  val directions = scope.finish(name)
  return ExplorationBoard(
    name = name,
    surface = BoardSurface.Wear,
    seedHex = seedLongToHex(seed),
    variant = null,
    contrast = null,
    brandFont = null,
    directions = directions,
  )
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
internal fun ExploreBoardFrame(
  board: ExplorationBoard,
  direction: DirectionSpec,
  screenId: String,
  view: ViewSpec,
  designSystem: DesignSystem,
  explorationDir: Path?,
  overlayId: String? = null,
  assetResolver: ((String) -> ImageBitmap?)? = null,
  onEmptyDetail: ((String?) -> Unit)? = null,
) {
  BoardContent(
    board = board,
    direction = direction,
    screenId = screenId,
    frameWidthDp = view.width,
    frameHeightDp = view.height,
    fillContainer = false,
    dark = view.dark,
    roundClip = view.round,
    designSystem = designSystem,
    explorationDir = explorationDir,
    overlayId = overlayId,
    assetResolver = assetResolver,
    onEmptyDetail = onEmptyDetail,
    tagPanesForInspection = true,
  )
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
internal fun BoardContent(
  board: ExplorationBoard,
  direction: DirectionSpec,
  screenId: String,
  frameWidthDp: Int,
  frameHeightDp: Int,
  fillContainer: Boolean,
  dark: Boolean,
  roundClip: Boolean,
  designSystem: DesignSystem,
  explorationDir: Path?,
  overlayId: String? = null,
  assetResolver: ((String) -> ImageBitmap?)? = null,
  onEmptyDetail: ((String?) -> Unit)? = null,
  tagPanesForInspection: Boolean = false,
) {
  val screen =
    requireNotNull(direction.screens[screenId]) {
      "No screen '$screenId' in direction '${direction.name}'"
    }
  val frameSize = DpSize(frameWidthDp.dp, frameHeightDp.dp)
  val density = LocalDensity.current
  val boardWindowInfo =
    remember(frameWidthDp, frameHeightDp, density.density) {
      BoardWindowInfo(
        containerSize =
          IntSize(
            width = (frameWidthDp * density.density).roundToInt().coerceAtLeast(1),
            height = (frameHeightDp * density.density).roundToInt().coerceAtLeast(1),
          ),
        containerDpSize = frameSize,
      )
    }
  val containerModifier = if (fillContainer) Modifier.fillMaxSize() else Modifier.size(frameSize)
  val activeOverlay = overlayId?.let { id -> direction.overlays.firstOrNull { it.id == id } }
  ProvideInertLocals(explorationDir, assetResolver) {
    CompositionLocalProvider(LocalWindowInfo provides boardWindowInfo) {
      if (board.surface == BoardSurface.Wear) {
        ProvideWearTheme(designSystem) {
          val shapeMod = if (roundClip) Modifier.clip(CircleShape) else Modifier
          val contentBox: @Composable () -> Unit = {
            Box(Modifier.size(frameSize).background(Color.Black).then(shapeMod)) {
              key(direction.name) {
                val backStack =
                  remember(direction.name, screen.id, screen.backStack) {
                    mutableStateListOf<String>().apply { addAll(screen.backStack) }
                  }
                NavDisplay(
                  backStack = backStack,
                  modifier = Modifier.fillMaxSize(),
                  sceneStrategies = listOf(rememberSwipeDismissableSceneStrategy<String>()),
                  onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                  entryProvider = { entryId ->
                    val entryScreen = direction.screens.getValue(entryId)
                    NavEntry(entryId) {
                      Box(Modifier.fillMaxSize()) {
                        entryScreen.content { next ->
                          if (next in direction.screens && backStack.lastOrNull() != next) {
                            backStack.add(next)
                          }
                        }
                      }
                    }
                  },
                )
              }
              activeOverlay?.content?.invoke()
            }
          }
          if (fillContainer) {
            Box(
              Modifier.fillMaxSize().background(Color.Black),
              contentAlignment = androidx.compose.ui.Alignment.Center,
            ) {
              contentBox()
            }
          } else {
            contentBox()
          }
        }
        return@CompositionLocalProvider
      }

      val directive = rememberBoardDirective(frameSize)
      val twoPanes = directive.maxHorizontalPartitions >= 2
      val paneStrategy = direction.paneStrategy
      val emptyDetailScreen =
        if (
          paneStrategy is PaneStrategy.ListDetail &&
            screen.isListPane &&
            !screen.hasPlaceholder &&
            twoPanes
        ) {
          screen.id
        } else {
          null
        }
      DisposableEffect(emptyDetailScreen) {
        onEmptyDetail?.invoke(emptyDetailScreen)
        onDispose { onEmptyDetail?.invoke(null) }
      }

      ProposalTheme(designSystem, dark) {
        Surface(containerModifier, color = MaterialTheme.colorScheme.background) {
          val sizeClass = SizeClass.forWidth(frameWidthDp)
          key(sizeClass, direction.name) {
            val listDetailStrategy = rememberListDetailSceneStrategy<String>(directive = directive)
            val supportingStrategy =
              rememberSupportingPaneSceneStrategy<String>(directive = directive)
            val strategies =
              when (paneStrategy) {
                is PaneStrategy.ListDetail -> listOf(listDetailStrategy)
                PaneStrategy.SupportingPane -> listOf(supportingStrategy)
                PaneStrategy.Single -> emptyList()
              }
            val backStack =
              remember(direction.name, screen.id, screen.backStack) {
                mutableStateListOf<String>().apply { addAll(screen.backStack) }
              }
            val screens: @Composable () -> Unit = {
              NavDisplay(
                backStack = backStack,
                modifier = Modifier.fillMaxSize(),
                sceneStrategies = strategies,
                onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                entryProvider = { entryId ->
                  val entryScreen = direction.screens.getValue(entryId)
                  val metadata =
                    paneMetadata(entryScreen.paneRole, paneStrategy, tagPanesForInspection)
                  NavEntry(entryId, metadata = metadata) {
                    Box(paneModifier(entryId, tagPanesForInspection)) {
                      entryScreen.content { next ->
                        if (next in direction.screens && backStack.lastOrNull() != next) {
                          backStack.add(next)
                        }
                      }
                    }
                  }
                },
              )
            }
            val shell = direction.shell
            if (shell == null) {
              screens()
            } else {
              // The shell sits under the overlay, so an overlay's scrim covers its chrome too.
              shell(backStack.last()) {
                Box(shellContentModifier(tagPanesForInspection)) { screens() }
              }
            }
          }
          activeOverlay?.content?.invoke()
        }
      }
    }
  }
}

private class BoardWindowInfo(
  override val containerSize: IntSize,
  override val containerDpSize: DpSize,
  override val isWindowFocused: Boolean = true,
) : WindowInfo

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun rememberBoardDirective(frameSize: DpSize): PaneScaffoldDirective =
  remember(frameSize) { boardDirective(frameSize) }

/**
 * Material's pane scaffold directive for a [frameSize] window. V2 breakpoints include the large
 * class, where Material widens the default pane from 360 dp to 412 dp.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
internal fun boardDirective(frameSize: DpSize): PaneScaffoldDirective =
  calculatePaneScaffoldDirective(
    WindowAdaptiveInfo(
      WindowSizeClass.BREAKPOINTS_V2.computeWindowSizeClass(
        frameSize.width.value.roundToInt().toFloat(),
        frameSize.height.value.roundToInt().toFloat(),
      ),
      Posture(),
    ),
  )

/** Fills a shell's content slot, and marks it for the slot tree when panes are tagged. */
private fun shellContentModifier(tagged: Boolean): Modifier =
  if (tagged) {
    Modifier.fillMaxSize().semantics { set(ExploreShellKey, Unit) }
  } else {
    Modifier.fillMaxSize()
  }

/** Fills a pane, and names it [paneId] for the slot tree when panes are tagged for inspection. */
private fun paneModifier(paneId: String, tagged: Boolean): Modifier =
  if (tagged) {
    Modifier.fillMaxSize().semantics { set(ExplorePaneKey, paneId) }
  } else {
    Modifier.fillMaxSize()
  }

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
private fun paneMetadata(
  paneRole: PaneKind,
  strategy: PaneStrategy,
  tagPanes: Boolean,
): Map<String, Any> =
  when (strategy) {
    PaneStrategy.Single -> emptyMap()
    is PaneStrategy.ListDetail ->
      when (paneRole) {
        PaneKind.List -> listPaneMetadata(strategy, tagPanes)
        PaneKind.Detail,
        PaneKind.Supporting -> ListDetailSceneStrategy.detailPane()
        PaneKind.Single,
        PaneKind.Main -> emptyMap()
      }
    PaneStrategy.SupportingPane ->
      when (paneRole) {
        PaneKind.Main,
        PaneKind.List -> SupportingPaneSceneStrategy.mainPane()
        PaneKind.Supporting,
        PaneKind.Detail -> SupportingPaneSceneStrategy.supportingPane()
        PaneKind.Single -> emptyMap()
      }
  }

/**
 * The list entry's metadata. The placeholder stands in for the detail pane, so it carries the
 * detail id for inspection; a list pane width sizes only the list, and the detail fills the rest.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
private fun listPaneMetadata(
  strategy: PaneStrategy.ListDetail,
  tagPanes: Boolean,
): Map<String, Any> {
  val placeholder = strategy.placeholder
  val listPane =
    if (placeholder == null) {
      ListDetailSceneStrategy.listPane()
    } else {
      ListDetailSceneStrategy.listPane(
        detailPlaceholder = {
          Box(paneModifier(strategy.detailId, tagPanes)) { placeholder() }
        },
      )
    }
  val width = strategy.listPaneWidth ?: return listPane
  return listPane + ListDetailSceneStrategy.preferredPaneSize(width = width)
}
