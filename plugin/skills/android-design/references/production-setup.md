# Production Theme, Color, and Icon Setup

Production Android app setup for Material 3 Expressive (`androidx.compose.material3` 1.5.0 stable). For explorations, `designBoard(...)` handles theme, colors, fonts, and motion automatically; read this only when implementing production Android modules.

## Versions

- `androidx.compose.material3:material3`: **1.5.0+** (Compose BOM `2026.11.01`). (1.4.0 includes only `ShortNavigationBar`, `WideNavigationRail`, and `ModalWideNavigationRail`.)
- Toolchain: Compose `1.13` / Material 3 `1.5.0` require **Kotlin 2.2+**, **compileSdk 37.1**, and **AGP 9.1+** (AGP 9.4 needs Gradle 9.6). Check [Maven metadata](https://dl.google.com/dl/android/maven2/androidx/compose/material3/material3/maven-metadata.xml) when upgrading beyond `1.5.0`; `androidx.compose.material` (M2) is deprecated.
- `@ExperimentalMaterial3ExpressiveApi`: `MaterialShapes`, `RoundedPolygon.toShape()` / `toPath()`, `Morph.toPath()`, `LoadingIndicator`, `ContainedLoadingIndicator`, `LoadingIndicatorDefaults`, pull-to-refresh loading indicator. `@ExperimentalMaterial3Api`: `AppBarWithSearch`, `carouselParallaxScrollEffect`, `BottomSheet`, `ModalBottomSheet`, `BottomSheetScaffold`, tooltips. Shape morphing uses `androidx.graphics:graphics-shapes` (exposed by `material3`).

## Theme

```kotlin
@Composable
fun AppTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colorScheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> expressiveLightColorScheme()
    }
    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        typography = AppTypography, // Google Sans Flex voices plus an optional brand face
        content = content,
    )
}
```

- Top-level nulls default to `expressiveLightColorScheme()` (no dark counterpart; use `darkColorScheme()` or a generated scheme), `MotionScheme.expressive()`, `Shapes()`, and `Typography()`. Nested themes inherit outer values for nulls; plain `MaterialTheme(...)` defaults to `MotionScheme.standard()`.
- Material 3 1.5.0 adds `LocalRippleThemeConfiguration` (`androidx.compose.material3:material3-ripple`, inset focus rings), `Typography(fontFamily = ...)` for single-family propagation, and `Text(..., color = { ... })` (`ColorProducer`) for draw-phase color updates.

## Color schemes

Pick one source per app, plus at most one content-based scheme per screen.

### Dynamic (wallpaper)

`dynamicLightColorScheme(context)` / `dynamicDarkColorScheme(context)` on API 31+ with a fallback scheme for older devices.

### Brand (seed color)

Compose has no built-in seed API. Either export static schemes from Material Theme Builder (enable "match color" for literal brand colors) or generate at runtime with [MaterialKolor](https://github.com/jordond/MaterialKolor) (`com.materialkolor:material-kolor`):

```kotlin
val colorScheme = rememberDynamicColorScheme(
    seedColor = BrandColor,
    isDark = dark,
    specVersion = ColorSpec.SpecVersion.SPEC_2025,
    style = PaletteStyle.TonalSpot, // Material's default; Fidelity when brand color must appear as-is
    contrastLevel = rememberSystemContrast(),
)
```

Keep `TonalSpot` (or `Fidelity` for literal primary/secondary tones, noting `Fidelity` and `Content` move tertiary away from the seed's hue). Keep `PaletteStyle.Expressive` (unrelated to M3 Expressive; shifts hues and tints surfaces) and `Vibrant` (maxes primary chroma) out. A common pattern is brand scheme by default with dynamic color as a user setting.

### Content-based

Color a contained area from a visible on-screen image (limit a screen to two scheme sources; never recolor semantic colors; decode a small thumbnail for extraction):

```kotlin
val seed = remember(art) { art.themeColor(fallback = BrandColor) } // com.materialkolor.ktx, on an ImageBitmap
val scheme = rememberDynamicColorScheme(seedColor = seed, isDark = isSystemInDarkTheme(), style = PaletteStyle.Content, contrastLevel = rememberSystemContrast())
MaterialExpressiveTheme(colorScheme = scheme) {
    Surface(color = MaterialTheme.colorScheme.surface) { NowPlaying(...) }
}
```

Wrap the nested theme in `Surface(color = MaterialTheme.colorScheme.surface)` so `LocalContentColor` updates alongside `MaterialTheme.colorScheme`. MaterialKolor 5.x targets Kotlin 2.4; use 4.x if compiling on older Kotlin.

### Extra colors and contrast helper

```kotlin
@Immutable
data class ExtraColor(val color: Color, val onColor: Color, val container: Color, val onContainer: Color)

@Composable
fun rememberExtraColor(seed: Color, harmonize: Boolean = true): ExtraColor {
    val scheme = MaterialTheme.colorScheme
    val source = if (harmonize) scheme.harmonizeWithPrimary(seed) else seed // com.materialkolor.ktx
    val generated = rememberDynamicColorScheme(
        seedColor = source,
        isDark = scheme.surface.luminance() < 0.5f,
        style = PaletteStyle.TonalSpot,
        contrastLevel = rememberSystemContrast(),
    )
    return ExtraColor(generated.primary, generated.onPrimary, generated.primaryContainer, generated.onPrimaryContainer)
}

@Composable
fun rememberSystemContrast(): Double {
    val context = LocalContext.current
    return remember(context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            context.getSystemService(UiModeManager::class.java).contrast.toDouble() // 0 standard, 0.5 medium, 1 high
        } else 0.0
    }
}
```

Dynamic schemes follow Android 14+ system contrast automatically; static exports (export medium/high contrast variants too) and MaterialKolor schemes pass `rememberSystemContrast()`.

## Building the type scale

Bundle Google Sans Flex, Google Sans Code, and any chosen brand TTF in `res/font/` (downloadable fonts lack variation settings). Use `voice` so every variable font gets explicit `FontVariation.weight` and `opticalSizing` (API 26+):

```kotlin
/**
 * Builds a fixed-axis TextStyle from a bundled variable font. Sets weight and optical size here
 * because Compose omits optical size by default; pass only extra axes (width, SOFT, ROND) in `axes`.
 */
fun TextStyle.voice(@FontRes font: Int, weight: Int, vararg axes: FontVariation.Setting) = copy(
    fontFamily = FontFamily(
        Font(
            resId = font,
            weight = FontWeight(weight),
            variationSettings = FontVariation.Settings(
                FontVariation.weight(weight),
                FontVariation.opticalSizing(fontSize),
                *axes,
            ),
        ),
    ),
    fontWeight = FontWeight(weight),
)

private val base = Typography()
private val soft = arrayOf(FontVariation.Setting("SOFT", 100f), FontVariation.Setting("WONK", 1f))

val AppTypography = base.copy(
    // Set all Display, Headline, and Title Large styles plus their *Emphasized counterparts
    // so internal component slots (such as large app bars using displaySmall) never fall back.
    displayLarge = base.displayLarge.voice(R.font.fraunces, 600, *soft),
    displayMedium = base.displayMedium.voice(R.font.fraunces, 600, *soft),
    displaySmall = base.displaySmall.voice(R.font.fraunces, 600, *soft),
    headlineLarge = base.headlineLarge.voice(R.font.fraunces, 600, *soft),
    headlineMedium = base.headlineMedium.voice(R.font.fraunces, 600, *soft),
    headlineSmall = base.headlineSmall.voice(R.font.fraunces, 600, *soft),
    titleLarge = base.titleLarge.voice(R.font.fraunces, 600, *soft),
    // Title Medium/Small, Body, and Label: always Google Sans Flex at default axes.
    titleMedium = base.titleMedium.voice(R.font.google_sans_flex, 500),
    bodyLarge = base.bodyLarge.voice(R.font.google_sans_flex, 400),
    bodyMedium = base.bodyMedium.voice(R.font.google_sans_flex, 400),
    labelLarge = base.labelLarge.voice(R.font.google_sans_flex, 500),
    // ...remaining Title, Body, Label, and *Emphasized styles (one weight step heavier)
)

@Composable
fun numeralStyle(selected: Boolean) = MaterialTheme.typography.displayLarge
    .voice(R.font.google_sans_flex, if (selected) 800 else 300, FontVariation.width(35f))
    .copy(fontFeatureSettings = "tnum")

@Composable
fun dataStyle() = MaterialTheme.typography.bodyMedium
    .voice(R.font.google_sans_code, 500)
    .copy(fontFeatureSettings = "tnum")
```

## Shape morphing

Prefer components that morph natively (buttons, icon buttons, toggles, button groups, list items, loading indicators). For custom morphs:

```kotlin
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private class MorphShape(private val morph: Morph, private val progress: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = morph.toPath(progress = progress) // unit-square coordinates
        path.transform(Matrix().apply { scale(size.width, size.height) })
        return Outline.Generic(path)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MorphingBadge(done: Boolean, modifier: Modifier = Modifier) {
    val morph = remember { Morph(MaterialShapes.Circle, MaterialShapes.Cookie9Sided) }
    val progress by animateFloatAsState(if (done) 1f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec())
    Box(modifier.size(64.dp).clip(MorphShape(morph, progress)).background(MaterialTheme.colorScheme.tertiaryContainer))
}
```

## Motion helpers

```kotlin
val scale by animateFloatAsState(if (pressed) 0.94f else 1f, MaterialTheme.motionScheme.fastSpatialSpec())
val tint by animateColorAsState(
    if (selected) colors.primary else colors.surfaceContainerHigh,
    MaterialTheme.motionScheme.defaultEffectsSpec(),
)

object ReducedMotionScheme : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = snap()
}
```

Custom brand motion schemes override the same six specs with `spring(dampingRatio, stiffness)` (`Spring.DampingRatioNoBouncy` on effects).

## Icons

Use Material Symbols in one style (outlined, rounded, or sharp) app-wide:

1. Download Android vector drawable XMLs from [fonts.google.com/icons](https://fonts.google.com/icons) (Fill 0 default, Fill 1 selected).
2. Remove `android:tint="?attr/colorControlNormal"` from `<vector>` (keeping `>`) so Compose `Icon` applies color.
3. Draw with `Icon(painterResource(R.drawable.ic_favorite), contentDescription = "Like", tint = ...)`, leaving `tint` at `LocalContentColor` inside components so **role pairs** stay intact.

Treat `material-icons-extended` (frozen at 1.7.8) as prototype-only; production code uses Material Symbols drawables.
