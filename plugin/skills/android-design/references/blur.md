# Blur, shadows, and gradients

## Surface blur

- **Layer blur:** `Modifier.blur` renders a composable into a separate graphics layer and blurs its own drawn pixels (never background content behind it). Attach it only to the softened layer (`Image`, `LazyColumn`, or ruler `Canvas`), keeping needles, readouts, and overlaid text as sharp siblings.
  - **Imports:** `androidx.compose.ui.draw.{blur, BlurredEdgeTreatment}`; `androidx.compose.ui.graphics.blur.{BlurRadiusSpec, BlurStop}`.
  - **Fallbacks:** Android 12 (API 31) for uniform blur, Android 13 (API 33, `ui` 1.13+) for progressive `BlurRadiusSpec` and `Modifier.blur { }`. Older versions render unblurred while still applying `BlurredEdgeTreatment` clipping and `alpha`, so keep an active-item cue (color, weight, indicator) and place text over blurred photos on a tonal `Surface` or `Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.scrim))`.
  - **Edge treatment:** `BlurredEdgeTreatment(shape)` (`TileMode.Clamp`) keeps card/image corners sharp (use instead of `Unbounded` + `.clip(shape)`, which feathers edges). `BlurredEdgeTreatment.Rectangle` (default, `TileMode.Clamp`) clips to rect bounds. `BlurredEdgeTreatment.Unbounded` (`TileMode.Decal`) feathers edges outside bounds for scrolling lists, canvases, and soft-edge strips.
  - **Phase:** direct overloads (`blur(radius)`, `blur(blurRadiusSpec, edgeTreatment, alpha)`) read state in Composition; put animated radii, drag offsets, or `size`-dependent geometry inside `Modifier.blur { }` (`BlurScope`, graphics-layer phase with `Density`, `size: DpSize`, `edgeTreatment`, `alpha`).

| Use case | API | Gotchas |
| --- | --- | --- |
| Uniform backdrop or photo softening | `Modifier.blur(radius = 8.dp, edgeTreatment = ...)` or `BlurRadiusSpec.uniform(radius)` | `BlurRadiusSpec.uniform` has no 150px cap and animates in `Modifier.blur { }` |
| Directional motion streak | `Modifier.blur(radiusX = 10.dp, radiusY = 2.dp, edgeTreatment = ...)` | Both `radiusX` and `radiusY` must be `> 0.dp` |
| Sharp subject, soft edge behind scrimmed text | `BlurRadiusSpec.verticalGradient(startRadius = 0.dp, endRadius = 6.dp)` (or `horizontalGradient`) | Pair with `BlurredEdgeTreatment(shape)` |
| Sharp-center band (lyrics, lists, scales, pickers, carousels, photos) | `verticalGradient(stops = ...)` or `horizontalGradient(stops = ...)` | 2 to 16 auto-sorted `BlurStop(fraction, radius)`; spatially varying radii cap at 150px; stepped stops (`18.dp -> 8.dp -> 0.dp`) ease transitions |
| Diagonal photo hero or drag spotlight | `Modifier.blur { blurRadiusSpec = linearGradient(...) / radialGradient(...) }` | `radialGradient` defaults `center` to layer center and `fallOffRadius` to half the smaller dimension; `toDp()` works directly in `BlurScope` |
| Custom repeating or procedural blur mask | `BlurRadiusSpec.shader(maxRadius = 24.dp) { sizePx -> ... }` | Android 13+ AGSL `RuntimeShader`; layer pixel coords from top-left; shader **alpha** (`0..1`) scales `maxRadius`; `remember` both shader and spec |

```kotlin
// Smooth 6-stop vertical edge blur (swap to horizontalGradient for ruler Canvas / pickers)
LazyColumn(
    modifier = Modifier.blur(
        blurRadiusSpec = BlurRadiusSpec.verticalGradient(
            stops = listOf(
                BlurStop(0.00f, 18.dp), BlurStop(0.24f, 8.dp),
                BlurStop(0.42f, 0.dp), BlurStop(0.58f, 0.dp),
                BlurStop(0.76f, 8.dp), BlurStop(1.00f, 18.dp),
            ),
        ),
        edgeTreatment = BlurredEdgeTreatment.Unbounded,
    ),
) { /* items */ }

// Diagonal photo hero (keep title + scrim/Surface as a sibling in Box)
Image(
    painter = painter,
    contentDescription = null,
    contentScale = ContentScale.Crop,
    modifier = Modifier.fillMaxSize().blur {
        blurRadiusSpec = BlurRadiusSpec.linearGradient(
            start = DpOffset.Zero,
            end = DpOffset(size.width, size.height),
            stops = listOf(
                BlurStop(0.00f, 0.dp), BlurStop(0.50f, 0.dp),
                BlurStop(0.75f, 14.dp), BlurStop(1.00f, 28.dp),
            ),
        )
        edgeTreatment = BlurredEdgeTreatment(RoundedCornerShape(24.dp))
    },
)

// AGSL shader blur mask (Android 13+; alpha scales maxRadius)
val maskShader = remember { RuntimeShader(agslSource) }
val maskBlurSpec = remember(maskShader) {
    BlurRadiusSpec.shader(maxRadius = 24.dp) { sizePx ->
        maskShader.setFloatUniform("size", sizePx.width, sizePx.height)
        maskShader
    }
}
```

## Shadows

Rely primarily on tonal surface elevation; add `Modifier.shadow(elevation, shape)` only where a spec defines it. `dropShadow()` (before `background`) and `innerShadow()` (after `background`) follow any `MaterialShapes` path; reserve neumorphic/neobrutalist shadows for directions that specifically call for them.

## Gradients

Use `MeshGradientPainter` for multi-point organic backgrounds (`RuntimeShader` needs Android 13 + fallback); end sweep gradients on their start color.
