package bot.charlies.androiddesign.preview.app.server

import bot.charlies.androiddesign.preview.app.cli.ReportTheme
import bot.charlies.androiddesign.preview.domain.ViewCheck
import bot.charlies.androiddesign.preview.domain.layout.ViewLayout
import bot.charlies.androiddesign.preview.model.BoardMeta
import bot.charlies.androiddesign.preview.model.Bounds
import bot.charlies.androiddesign.preview.model.Brightness
import bot.charlies.androiddesign.preview.model.LayoutTree
import bot.charlies.androiddesign.preview.model.TargetAddress
import bot.charlies.androiddesign.preview.model.ValidationError
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/** Target filter shared by `check`, `tree`, and recorded watchdog timeout matching. */
@Serializable
data class CheckScope(
  val direction: String? = null,
  val screen: String? = null,
  val view: String? = null,
  val brightness: Brightness? = null,
) {
  val isScoped: Boolean
    get() =
      !direction.isNullOrBlank() ||
        !screen.isNullOrBlank() ||
        !view.isNullOrBlank() ||
        brightness != null

  val key: String
    get() =
      listOfNotNull(
          direction?.takeIf { it.isNotBlank() }?.let { "dir=$it" },
          screen?.takeIf { it.isNotBlank() }?.let { "screen=$it" },
          view?.takeIf { it.isNotBlank() }?.let { "view=$it" },
          brightness?.let { "brightness=${it.wire}" },
        )
        .ifEmpty { listOf("full") }
        .joinToString(",")

  /** True when a timeout recorded under this filter blocks a request with [query]. */
  fun matchesQuery(query: CheckScope): Boolean {
    val dirOk =
      query.direction.isNullOrBlank() || direction.isNullOrBlank() || direction == query.direction
    val scrOk = query.screen.isNullOrBlank() || screen.isNullOrBlank() || screen == query.screen
    val viewOk = query.view.isNullOrBlank() || view.isNullOrBlank() || view == query.view
    val brightnessOk =
      query.brightness == null || brightness == null || brightness == query.brightness
    return dirOk && scrOk && viewOk && brightnessOk
  }

  companion object {
    fun fromAddress(address: TargetAddress): CheckScope =
      CheckScope(
        direction = address.direction,
        screen = address.screen,
        view = address.view,
        brightness = address.brightness,
      )
  }
}

@Serializable
data class StatusResponse(
  val ok: Boolean = true,
  val running: Boolean = true,
  val pid: Long,
  val port: Int,
  val jarVersion: String,
  val startedAt: Long,
  val compileCount: Int,
  val repoRoot: String,
  val boardUrl: String,
  val activeFile: String? = null,
  val backend: String = RuntimeIdentity.BACKEND_LAYOUTLIB,
  val runtimeHash: String? = null,
  val deviceSerial: String? = null,
  val adbForwardPort: Int? = null,
  val activeRepos: List<String> = emptyList(),
  val engineWarm: Boolean = true,
  val compileWarm: Boolean = true,
)

@Serializable
data class StopRequest(
  val replacedByVersion: String? = null,
  val reason: String? = null,
)

@Serializable
data class LiveFocusRequest(
  val path: String? = null,
  val repoRoot: String? = null,
  val direction: String? = null,
  val screen: String? = null,
  val overlay: String? = null,
  val serial: String? = null,
  val avd: String? = null,
  val startLive: Boolean = false,
)

@Serializable
data class LiveFocusResponse(
  val ok: Boolean = true,
  val repoId: String,
  val boardUrl: String,
  val deviceSerial: String? = null,
  val adbForwardPort: Int? = null,
)

@Serializable
data class CheckRequest(
  val path: String,
  val design: String? = null,
  val direction: String? = null,
  val screen: String? = null,
  val view: String? = null,
  val brightness: Brightness? = null,
  val repoRoot: String? = null,
) {
  fun scope(): CheckScope =
    CheckScope(direction = direction, screen = screen, view = view, brightness = brightness)
}

@Serializable
data class RenderRequest(
  val path: String,
  val outDir: String,
  val design: String? = null,
  val views: List<String>? = null,
  val screens: List<String>? = null,
  val brightness: Brightness? = null,
  val repoRoot: String? = null,
)

@Serializable
data class RenderResponse(
  val ok: Boolean,
  val valid: Boolean,
  val pass: Boolean,
  val exitCode: Int,
  val reportPath: String? = null,
  val error: String? = null,
  val messages: List<String> = emptyList(),
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class ImageOutput(
  val direction: String,
  val screen: String,
  val overlay: String? = null,
  val view: String,
  @EncodeDefault(EncodeDefault.Mode.ALWAYS) val brightness: Brightness = Brightness.Light,
  val path: String,
  val density: Int,
  val pass: Boolean,
  val endPath: String? = null,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class CheckRenderSummary(
  val direction: String,
  val screen: String,
  val overlay: String? = null,
  val view: String,
  @EncodeDefault(EncodeDefault.Mode.ALWAYS) val brightness: Brightness = Brightness.Light,
  val pass: Boolean,
  val renderMs: Long,
  val check: ViewCheck,
  val failures: List<String> = emptyList(),
)

@Serializable
data class CheckResponse(
  val ok: Boolean,
  val valid: Boolean,
  val pass: Boolean,
  val scoped: Boolean,
  val contentHash: String? = null,
  val compileMs: Long = 0L,
  val renderMs: Long = 0L,
  val compileCount: Int = 0,
  val cached: Boolean = false,
  val surface: String = "phone",
  val boardName: String? = null,
  val sourcePath: String? = null,
  val designPath: String? = null,
  val boardUrl: String? = null,
  val errors: List<ValidationError> = emptyList(),
  val renders: List<CheckRenderSummary> = emptyList(),
  val images: List<ImageOutput> = emptyList(),
  val selection: NodeSelection? = null,
  val error: String? = null,
  val next: String? = null,
  val ask: String? = null,
  val tell: String? = null,
)

@Serializable
data class TreeRequest(
  val path: String,
  val direction: String? = null,
  val screen: String? = null,
  val overlay: String? = null,
  val view: String? = null,
  val brightness: Brightness? = null,
  val maxDepth: Int? = null,
  val repoRoot: String? = null,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TreeResponse(
  val ok: Boolean,
  val direction: String? = null,
  val screen: String? = null,
  val overlay: String? = null,
  val view: String? = null,
  @EncodeDefault(EncodeDefault.Mode.ALWAYS) val brightness: Brightness = Brightness.Light,
  val tree: LayoutTree? = null,
  val error: String? = null,
  val next: String? = null,
  val tell: String? = null,
)

@Serializable
data class SelectionResponse(
  val ok: Boolean,
  val selection: NodeSelection? = null,
  val error: String? = null,
  val ask: String? = null,
  val next: String? = null,
  val tell: String? = null,
)

@Serializable
data class BoardFocusRequest(
  val repo: String? = null,
  val path: String? = null,
  val direction: String,
  val screen: String? = null,
  val overlay: String? = null,
  val view: String,
  val brightness: Brightness? = null,
)

@Serializable
data class BoardSelectionRequest(
  val repo: String? = null,
  val path: String? = null,
  val file: String,
  val line: Int,
  val callName: String,
  val callChain: List<String> = emptyList(),
  val direction: String,
  val screen: String,
  val overlay: String? = null,
  val view: String,
  val brightness: Brightness = Brightness.Light,
  val bounds: Bounds,
  val contentHash: String,
)

@Serializable
data class BoardRenderRequest(
  val repo: String? = null,
  val direction: String? = null,
  val screen: String? = null,
  val overlay: String? = null,
  val view: String? = null,
  val brightness: Brightness? = null,
  val seed: String? = null,
  val variant: String? = null,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class BoardRenderResponse(
  val direction: String,
  val screen: String,
  val overlay: String? = null,
  val view: String,
  @EncodeDefault(EncodeDefault.Mode.ALWAYS) val brightness: Brightness = Brightness.Light,
  val contentHash: String,
  val pass: Boolean,
  val renderMs: Long,
  val compileCount: Int,
  val check: ViewCheck,
  val layout: ViewLayout? = null,
  val tree: LayoutTree? = null,
  val pngBase64: String? = null,
  val endPngBase64: String? = null,
  val imageMime: String? = null,
  val failures: List<String> = emptyList(),
) {
  fun address(): TargetAddress = TargetAddress(direction, screen, overlay, view, brightness)
}

typealias BoardViewRef = TargetAddress

@Serializable
data class BoardPayload(
  val repoId: String? = null,
  val valid: Boolean,
  val pass: Boolean,
  val contentHash: String,
  val compileMs: Long,
  val renderMs: Long,
  val compileCount: Int,
  val surface: String,
  val boardName: String? = null,
  val sourcePath: String,
  val sourceFile: String,
  val designPath: String? = null,
  val theme: ReportTheme,
  val errors: List<ValidationError> = emptyList(),
  val boardMeta: BoardMeta? = null,
  val renders: List<BoardRenderResponse> = emptyList(),
  val staleViews: List<BoardViewRef> = emptyList(),
  val updatedAt: Long,
)

@Serializable
data class StaleEventPayload(
  val repoId: String? = null,
  val contentHash: String,
  val sourcePath: String,
  val views: List<BoardViewRef> = emptyList(),
)

@Serializable
data class HaltedEventPayload(
  val contentHash: String,
  val scope: String,
  val restartCommand: String,
)

@Serializable
data class ErrorEnvelope(
  val ok: Boolean = false,
  val error: String,
  val message: String,
  val next: String? = null,
  val ask: String? = null,
  val tell: String? = null,
)
