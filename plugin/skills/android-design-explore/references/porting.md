# Porting an approved exploration into the app

Load `android-design` (or read [../../android-design/SKILL.md](../../android-design/SKILL.md)) if not already in context, applying its [Platform rules](../../android-design/SKILL.md#platform-rules) only (skip its Route and Design questions). Keep the host repository's rules for planning, branches, tests, and review, and keep library versions unchanged unless asked.

## 1. Map the app target and theme

- Inspect the target project's module structure (`:app`, `:feature:*`, `:core:designsystem`), navigation graph, ViewModel/state holders, and Compose Material 3 version. If the host Material 3 version predates Expressive APIs used in the exploration, ask the user before upgrading dependencies or stepping down to the host version's equivalent.
- Port shared tokens (`DESIGN.md` + `designBoard` `seed`, `variant`, and `brandFont`, or `wearBoard` `seed`) into the app's theme (`MaterialExpressiveTheme` + `MotionScheme.expressive()` on phone/tablet/desktop; Wear Material 3 `MaterialTheme` + `MotionScheme.expressive()` on Wear OS; when using Dynamic wallpaper color, wire `seed` as the fallback scheme), following [production-setup.md](../../android-design/references/production-setup.md) for theme, color, font, and icon wiring and keeping the platform typeface standard ([android-design/SKILL.md#typography](../../android-design/SKILL.md#typography) on phone/tablet/desktop; Roboto Flex per [wear-os.md#typography](../../android-design/references/wear-os.md#typography) on Wear OS).

Done when target modules and navigation entry points are identified and shared theme tokens are wired into the app's theme, or the user has been asked how to handle a Material 3 version mismatch and you are waiting.

## 2. Move composables and replace kit helpers

Move the approved `@Composable` screen functions out of `design/<slug>.explore.kt` (removing `designBoard` / `wearBoard` / `direction` scaffolding) into the app's UI files, wiring real ViewModel state, callbacks, and navigation entries:

| Exploration helper | Production Android replacement |
| --- | --- |
| `SymbolIcon("...")` | Vector drawable or Material Symbol resource drawn with `Icon(painterResource(...))` |
| `designPainter("assets/...")` | `painterResource(R.drawable.<name>)` or the app's image loader |
| `bundledFontFamily(...)` | Bundled `Font(R.font.<file>, weight, variationSettings)` resource in the theme module |
| `listDetail(...)` / `supportingPane(...)` | Real Navigation 3 `ListDetailSceneStrategy` / `SupportingPaneSceneStrategy` entries inside `NavDisplay` (map `listPaneWidth` to `ListDetailSceneStrategy.preferredPaneSize(width = ...)` on the list entry metadata) |
| `shell { screenId, content -> ... }` | The app's shell around `NavDisplay`, such as a `Row` with `WideNavigationRail` or a `NavigationSuiteScaffold` whose content is the `NavDisplay`; `screenId` becomes the back stack's last entry |
| `overlay(...)` | App modal state driving `ModalBottomSheet`, `AlertDialog`, or Wear `AlertDialog` / `ConfirmationDialog` |
| Window-level `BoxWithConstraints` | Phone/tablet/desktop: `currentWindowAdaptiveInfoV2()` from `androidx.compose.material3.adaptive` ([layout.md#breakpoints](../../android-design/references/layout.md#breakpoints)). Wear OS: keep `BoxWithConstraints` or `LocalConfiguration.current.screenWidthDp >= 225` |
| `Modifier.testTag("ad:primary")` | Keep only if app UI tests use it; otherwise remove |

Done when every approved screen composable lives in the app's UI modules wired into the app's navigation with real ViewModel state, callbacks, and zero exploration kit imports.

## 3. Verify the wired screens

After wiring into the project:

1. Render live `@Preview` functions of the ported composables matching [screen-check.md](../../android-design/references/screen-check.md) (light and dark plus compact through large windows on phone/tablet/desktop, or `<225dp` and `225dp+` round screens on Wear OS) and compare structure and emphasis against the approved exploration renders.
2. Run every check and fix loop in [android-design/references/screen-check.md](../../android-design/references/screen-check.md) (including its 2-round fix cap and preview-tool fallback).

Done when [screen-check.md](../../android-design/references/screen-check.md)'s porting Done gate passes and live previews match the approved exploration across target window sizes (when preview rendering is available).
