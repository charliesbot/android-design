package bot.charlies.androiddesign.preview.model

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/** A `(view, brightness)` pair within a surface catalog. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class ViewTarget(
  val view: String,
  @EncodeDefault(EncodeDefault.Mode.ALWAYS) val brightness: Brightness = Brightness.Light,
)

/**
 * Canonical address of a single rendered frame across the server, queue, worker, and browser board.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TargetAddress(
  val direction: String,
  val screen: String,
  val overlay: String? = null,
  val view: String,
  @EncodeDefault(EncodeDefault.Mode.ALWAYS) val brightness: Brightness = Brightness.Light,
) {
  /** Base screen target with any overlay stripped, used for inherited-finding comparison. */
  fun base(): TargetAddress = if (overlay == null) this else copy(overlay = null)

  /** Stable human-readable label (`<direction>/<screen>[+<overlay>]/<view>/<brightness>`). */
  fun label(): String = buildString {
    append(direction)
    append('/')
    append(screen)
    if (overlay != null) {
      append('+')
      append(overlay)
    }
    append('/')
    append(view)
    append('/')
    append(brightness.wire)
  }

  fun viewTarget(): ViewTarget = ViewTarget(view = view, brightness = brightness)
}

/** Frame cache/wire key distinguishing the primary frame from a scrolled Wear end-of-list frame. */
@Serializable
data class FrameKey(
  val address: TargetAddress,
  val isEndFrame: Boolean = false,
)
