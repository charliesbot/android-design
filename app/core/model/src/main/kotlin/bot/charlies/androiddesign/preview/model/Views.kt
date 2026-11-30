package bot.charlies.androiddesign.preview.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class Device {
  @SerialName("phone") Phone,
  @SerialName("foldable") Foldable,
  @SerialName("tablet") Tablet,
  @SerialName("desktop") Desktop,
  @SerialName("watch") Watch;

  val wire: String
    get() = lowerCamelName()

  companion object {
    fun fromWire(value: String): Device? = entries.firstOrNull { it.wire == value }
  }
}

/**
 * The size of a Carousel item, as a node inside it names it with `itemSize`: the smallest item size
 * the node shows at. A multi-browse or hero carousel has large, medium and small items; Material
 * hides the text of the small one.
 */
enum class CarouselItemSize(val wire: String) {
  Large("large"),
  Medium("medium");

  companion object {
    fun fromWire(wire: String?): CarouselItemSize? = entries.firstOrNull { it.wire == wire }
  }
}

@Serializable
enum class Brightness {
  @SerialName("light") Light,
  @SerialName("dark") Dark;

  val wire: String
    get() = lowerCamelName()

  val isDark: Boolean
    get() = this == Dark

  companion object {
    fun fromWire(value: String): Brightness? = entries.firstOrNull { it.wire == value }
  }
}

/**
 * Window width classes: compact under 600 dp, medium 600 to 839, expanded 840 to 1199, large 1200
 * to 1599, extra-large from 1600.
 */
@Serializable
enum class SizeClass {
  @SerialName("compact") Compact,
  @SerialName("medium") Medium,
  @SerialName("expanded") Expanded,
  @SerialName("large") Large,
  @SerialName("extraLarge") ExtraLarge;

  val wire: String
    get() = lowerCamelName()

  /** The narrowest window width in this class, in dp. */
  val minWidthDp: Int
    get() =
      when (this) {
        Compact -> 0
        Medium -> MEDIUM_MIN_DP
        Expanded -> EXPANDED_MIN_DP
        Large -> LARGE_MIN_DP
        ExtraLarge -> EXTRA_LARGE_MIN_DP
      }

  companion object {
    const val MEDIUM_MIN_DP = 600
    const val EXPANDED_MIN_DP = 840
    const val LARGE_MIN_DP = 1200
    const val EXTRA_LARGE_MIN_DP = 1600

    fun forWidth(widthDp: Int): SizeClass =
      when {
        widthDp >= EXTRA_LARGE_MIN_DP -> ExtraLarge
        widthDp >= LARGE_MIN_DP -> Large
        widthDp >= EXPANDED_MIN_DP -> Expanded
        widthDp >= MEDIUM_MIN_DP -> Medium
        else -> Compact
      }

    fun fromWire(value: String): SizeClass? = entries.firstOrNull { it.wire == value }
  }
}

/** A named frame a screen is rendered in. Sizes are dp. A [round] frame is a circular display. */
@Serializable
data class ViewSpec(
  val name: String,
  val device: Device,
  val width: Int,
  val height: Int,
  val dark: Boolean,
  val sizeClass: SizeClass,
  val round: Boolean = false,
) {
  val brightness: Brightness
    get() = if (dark) Brightness.Dark else Brightness.Light

  fun withBrightness(brightness: Brightness): ViewSpec =
    if (device == Device.Watch) this else copy(dark = brightness.isDark)
}

object Views {
  val Compact = ViewSpec("compact", Device.Phone, 411, 923, dark = false, SizeClass.Compact)
  val Medium = ViewSpec("medium", Device.Foldable, 802, 802, dark = false, SizeClass.Medium)
  val Expanded = ViewSpec("expanded", Device.Tablet, 1024, 768, dark = false, SizeClass.Expanded)
  val Large = ViewSpec("large", Device.Desktop, 1280, 800, dark = false, SizeClass.Large)

  /** The small Wear OS display: a dark, round 204 dp frame. */
  val Watch =
    ViewSpec("watch", Device.Watch, 204, 204, dark = true, SizeClass.Compact, round = true)

  /** The large Wear OS display, from the 225 dp breakpoint up: a dark, round 227 dp frame. */
  val WatchLarge =
    ViewSpec("watch-large", Device.Watch, 227, 227, dark = true, SizeClass.Compact, round = true)

  /** The breakpoint views of [PhoneSurface]. */
  val all: List<ViewSpec> = listOf(Compact, Medium, Expanded, Large)

  /** The views of [WearSurface]. */
  val wear: List<ViewSpec> = listOf(Watch, WatchLarge)

  /** Every view of every catalog. A proposal is checked in its own catalog's views, not these. */
  val every: List<ViewSpec> = all + wear

  fun byName(name: String): ViewSpec? = every.firstOrNull { it.name == name }

  /** Default `(view, brightness)` pairs when no view or brightness filter is given. */
  fun defaultTargets(
    views: List<ViewSpec>,
    surface: BoardSurface,
  ): List<Pair<ViewSpec, Brightness>> =
    if (surface == BoardSurface.Wear) {
      views.map { it to Brightness.Dark }
    } else {
      buildList {
        for (v in views) {
          add(v to Brightness.Light)
          if (v.name == Compact.name) {
            add(v to Brightness.Dark)
          }
        }
      }
    }
}
