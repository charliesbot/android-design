# Design Tokens and Voices

For production Gradle/theme setup and Kotlin builders, read [production-setup.md](production-setup.md); for blur, shadows, and gradients, read [blur.md](blur.md).

## Color roles

| Role | Use |
| --- | --- |
| `primary` / `onPrimary` | Most important action and active states |
| `primaryContainer` / `onPrimaryContainer` | Standout fills (FAB, selected hero element) |
| `secondary`, `secondaryContainer` | Supporting controls, selection, tonal buttons, filter chips |
| `tertiary`, `tertiaryContainer` | Contrasting accents: status, badges, progress, delight; vibrant menus (vibrant toolbars use `primaryContainer`) |
| `error`, `errorContainer` | Errors (static in every scheme) |
| `surface`, `surfaceContainerLowest` to `surfaceContainerHighest` | Body background, nested containers by emphasis (brightest on the most important container); nav areas use `surfaceContainer` |
| `onSurface`, `onSurfaceVariant` | Default text; lower-emphasis text and icons |
| `outline`, `outlineVariant` | Text field borders; dividers and decorative lines only |
| `inverseSurface`, `inverseOnSurface`, `inversePrimary` | Snackbars and reversed standout elements |
| `primaryFixed`, `primaryFixedDim` (and secondary, tertiary) | Same tone in light and dark themes |

Use **role pairs** only (built-in disabled states apply 38% opacity).

### Extra colors

- **Categories:** Two categories can use `primaryContainer` and `tertiaryContainer` (skip `secondary`, which shares `primary`'s hue); three or more need unharmonized static colors (`harmonize = false` with well-spaced hue seeds). Color only the badge or icon rather than the whole card, keeping one consistent role per category (`color` + `onColor` when plotted in charts; `container` + `onContainer` for badges only).
- **Charts and data graphics:** Use solid roles (`primary`, `secondary`, `tertiary`, or static `color`) for 3:1 contrast against the background rather than pale containers.
- **Contrast for extra colors:** HCT tone difference >= 50 against background for small elements (< 40dp) and >= 40 for larger elements.

## Typography

- 15 baseline styles plus 15 emphasized ones (`displayLargeEmphasized` through `labelSmallEmphasized`). Emphasized raises weight (Display, Headline, Body, `titleLarge`: Regular to Medium; `titleMedium`, `titleSmall`, Labels: Medium to Bold).
- Adjust letter spacing and line height for custom faces while preserving scale sizes.
- **Editorial techniques:** Contrast two voices on one line for meaning (light condensed origin vs heavy wide destination); repeat decorative cropped/tinted background text readably (hiding decorative text from TalkBack per [SKILL.md](../SKILL.md#universal-accessibility-and-compose-semantics)); align huge numeral + small unit in a `Row` with `Modifier.alignByBaseline()`.

### Google Sans Flex

Axes: `wght` 1 to 1000, `wdth` 25 to 151, `opsz` 6 to 144, `slnt` -10 to 0, `GRAD` 0 to 100, `ROND` 0 to 100.

Voice starting points (tune axes to the direction):

| Voice | Axes (approx.) | Use for |
| --- | --- | --- |
| Friendly hero | weight 800 to 900, roundness 100 | The one hero title or number in a warm, playful product |
| Tall numerals | width 25 to 50; weight 300 off, 800 on | Numbers filling a card (times, totals, calculators), state via weight |
| Premium display | width 75 to 90, weight 400 to 600 | Elegant headers and editorial titles |
| Airy display | weight 100 to 300, large sizes only | Calm headers, inactive states |
| Wide header | width 125 to 151, weight 500 to 700, roundness 0 | Confident section or dialog titles; keep out of app bars |
| Loud expressive | width 151, weight 900, slant -10 | Celebrations and user expression; rare |
| Text | default axes, weight 400 to 500 | Body and labels |

### Brand faces

Apply the typeface standard in [SKILL.md](../SKILL.md#typography); pick at most one bundled brand face below:

| Face | File | Axes | Use for | Starting point |
| --- | --- | --- | --- | --- |
| Fraunces | `fraunces` | `opsz` 9 to 144, `wght` 100 to 900, `SOFT` 0 to 100, `WONK` 0 to 1 | Warm editorial serif: food, reading, journaling, heritage | `wght` 600, `SOFT` 100, `WONK` 1 |
| Bricolage Grotesque | `bricolage_grotesque` | `opsz` 12 to 96, `wdth` 75 to 100, `wght` 200 to 800 | Playful, quirky grotesque: indie, creative tools | `wght` 800, `wdth` 80 to 100 |
| Big Shoulders Display | `big_shoulders_display` | `wght` 100 to 900 | Tall condensed poster type: sport, fitness, transit, loud energy | `wght` 800 to 900, tight tracking, line height 1.2x |
| Doto | `doto` | `ROND` 0 to 100, `wght` 100 to 900 | Dot-matrix: timers, music, retro-tech. Display sizes only (36sp+) | `wght` 700 to 900, `ROND` 100 for round dots |

Doto at 45sp / 52sp line height renders 54dp tall; leave 2dp extra vertical room around Doto lines. Bundled data font: `google_sans_code` (`wght` 300 to 800).

Reuse 2 to 3 voices app-wide; express state through weight (`700` to `900` selected vs `200` to `300` unselected at equal size) or `FontVariation.grade(...)`; step animated axes across a small fixed set in hero moments only.

## Shapes

`Shapes(extraSmall, small, medium, large, extraLarge, largeIncreased, extraLargeIncreased, extraExtraLarge)`, read via `MaterialTheme.shapes.*`:

| Token | Default | Typical use |
| --- | --- | --- |
| `extraSmall` | 4dp | Snackbars |
| `small` | 8dp | Menus |
| `medium` | 12dp | Cards, expressive chips (unselected) |
| `large` | 16dp | FABs, expressive text fields, large-screen sheets |
| `largeIncreased` | 20dp | Expressive containers |
| `extraLarge` | 28dp | Dialogs, bottom sheets |
| `extraLargeIncreased` | 32dp | Expressive hero containers |
| `extraExtraLarge` | 48dp | Large hero surfaces |

Keep inner padding inside rounded containers large enough that text and controls stay clear of curved corners.

### Shape library

`MaterialShapes` provides 35 `RoundedPolygon`s: `Circle`, `Square`, `Slanted`, `Arch`, `Fan`, `Arrow`, `SemiCircle`, `Oval`, `Pill`, `Triangle`, `Diamond`, `ClamShell`, `Pentagon`, `Gem`, `Sunny`, `VerySunny`, `Cookie4Sided`, `Cookie6Sided`, `Cookie7Sided`, `Cookie9Sided`, `Cookie12Sided`, `Ghostish`, `Clover4Leaf`, `Clover8Leaf`, `Burst`, `SoftBurst`, `Boom`, `SoftBoom`, `Flower`, `Puffy`, `PuffyDiamond`, `PixelCircle`, `PixelTriangle`, `Bun`, `Heart`. Use freely as masks on avatars, photos, and album art (`Modifier.clip(MaterialShapes.Cookie9Sided.toShape())`); standalone decorative graphics depict a recognizable subject element (sun, cloud, record label) in static colors.

## Motion

- **Specs:** read `MaterialTheme.motionScheme` (`fastSpatialSpec` for small nearby changes, `defaultSpatialSpec`, `slowSpatialSpec` for large movements; `fastEffectsSpec`, `defaultEffectsSpec`, `slowEffectsSpec`). Override a subtree with `MaterialTheme(motionScheme = MotionScheme.standard()) { ... }`.
- **API selection:** `AnimatedVisibility` to show/hide, `AnimatedContent` to swap content, `Modifier.animateContentSize()` before size modifiers, `Modifier.animateItem()` for lists, `updateTransition` for coupled properties, `Animatable` for gestures. Animate in the draw phase via lambda modifiers (`offset { }`, `graphicsLayer { shadowElevation }`, `drawBehind`).
- **Shared elements:** `Modifier.sharedBounds()` for container transforms, `Modifier.sharedElement()` for hero images, `sharedBounds` + `scaleToBounds()` for text; return the theme's spatial spec from `boundsTransform` and keep bars/FABs above with `renderInSharedTransitionScopeOverlay()` (shared elements cannot cross into `Dialog` or `ModalBottomSheet`).
