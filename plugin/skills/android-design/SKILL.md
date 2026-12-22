---
name: android-design
description: >
  Material 3 Expressive design judgment for Android apps in Jetpack Compose. Load first for any task
  deciding how an Android screen looks, even plain Compose builds: creating or polishing screens,
  reviewing UI code or screenshots, theming (color, typography, shape), choosing components, adding
  motion, and adapting phone, foldable, tablet, desktop (list-detail, supporting pane), or Wear OS
  app screens. Wear tiles, watch faces, and widgets belong to other skills.
---

# Android Design

Four concepts govern every screen:

- **Emphasis budget:** rank what the screen is for, then spend scale, fill, color contrast, shape, type, containment, and motion on the primary goal, less on secondary goals, and minimal weight on the rest (uniform emphasis creates a **template**).
- **Accent budget:** keep one strong saturated fill on standard screens by default, or 2 to 3 distinct accent container roles for distinct jobs on [Hero moments](#hero-moments) while surfaces carry the rest.
- **Role pairs:** color strictly through `X` / `onX` pairs (plus `onSurfaceVariant` for quieter emphasis), keeping raw hex literals and `.copy(alpha = ...)` out of screen code (rely on built-in component state layers, disabled states, and `Scrim` for opacity).
- **Reveal, not stretch:** larger screens reveal a second pane, expanded rail, extra controls, or more detail instead of stretching compact UI wider.

## Route

Pick the matching workflow:

| Request | Design questions | Platform rules | Finish / Handoff |
| --- | --- | --- | --- |
| **Visual exploration or `design/*.explore.kt` lifecycle** (brainstorm proposals, compare redesign alternatives before editing app code, or revise, approve, delete, or port `design/*.explore.kt`) | Per `android-design-explore` | Per `android-design-explore` | Delegate loop to `android-design-explore` (if unavailable, tell the user it is required for the previewer/exploration lifecycle, or offer to build directly in app code via the row below) |
| **New screen or full screen redesign in app code** (or UI Builder output via `compose-ui-builder` if installed) | Answer all 7 | [Platform rules](#platform-rules) + setup reference as needed | Evaluate every applicable gate in [references/screen-check.md](references/screen-check.md) until its matching Done gate passes |
| **Targeted production UI edit or fix** | Skip | [Platform rules](#platform-rules) + matching reference | Evaluate every applicable gate in [references/screen-check.md](references/screen-check.md) until its matching Done gate passes |
| **Design or setup Q&A** (no screen code edits) | Skip | [Platform rules](#platform-rules) + matching reference | Answer directly (skip `screen-check.md`) |
| **Code or screenshot review** | Skip | [Platform rules](#platform-rules) | Evaluate every applicable gate in [references/screen-check.md](references/screen-check.md) until its review Done gate passes |

When configuring Gradle dependencies, theme, color schemes, bundled fonts, custom shape morphs, motion helpers, or Material Symbols icons, read [references/production-setup.md](references/production-setup.md).

## Design questions

Answer all seven before writing code (1 to 2 sentences each; include them in your reply):

1. **Rank the goals.** Name the single primary task, plus secondary and tertiary ones.
2. **Choose a direction.** State the emotional character, defining content or interaction, and one concrete visual idea uniting type, imagery, color, and shape ("the total set in tall numerals fills the top third," rather than generic adjectives).
3. **Decide the hero moment.** Is this a [Hero moment](#hero-moments)? If yes, plan its layered tactics; otherwise stay within the standard **accent budget**.
4. **Choose the color source.** Dynamic (wallpaper), brand (generated scheme), or content-based (from an on-screen image) on phone/tablet/desktop; watch-face dynamic with brand fallback on Wear OS.
5. **Spend the emphasis budget.** Assign specific tactics (size, fill/color, shape, type, placement) to primary, secondary, and tertiary goals. Content can lead when it is the product, keeping the primary action unmistakable.
6. **Pick components** from the [Components](#components) table (or [references/wear-os.md](references/wear-os.md) on Wear) instead of older Material APIs.
7. **Plan window adaptation (reveal, not stretch).** On phone/tablet/desktop (`compact` through `extra large`), apply **Reveal, Divide, Resize, Reposition, Swap** ([references/layout.md#breakpoints](references/layout.md#breakpoints)); on Wear OS, design for smaller round screens (under 225dp) first and name what larger round screens (225dp+) add.

Done when all 7 answers are concrete (named primary goal, specific visual idea uniting type, imagery, color, and shape, exact M3 components named, and per-breakpoint adaptations specified) before any Compose code is written.

## Platform rules

Apply [Shared composition, emphasis, hero, and accessibility rules](#shared-composition-emphasis-hero-and-accessibility-rules) on every platform, then pick one target:

- **Phone, foldable, tablet, or desktop:** apply [Phone, foldable, tablet, and desktop rules](#phone-foldable-tablet-and-desktop-rules) below.
- **Wear OS app screens:** read [references/wear-os.md](references/wear-os.md) now and skip [Phone, foldable, tablet, and desktop rules](#phone-foldable-tablet-and-desktop-rules) below (use `wear-compose-m3` if installed for scaffolding/migration; Wear tiles, watch faces, and home widgets belong to `wear-widgets` and Glance skills).

## Shared composition, emphasis, hero, and accessibility rules

### Compose the screen

- **Space follows rank.** Give the primary content or control generous breathing room, pack supporting data compactly, and tuck tertiary details at edges or behind a tap.
- **Type can be the structure.** Anchor editorial moments with a card-free display title or numeral shaped by weight, size, color, and spacing.
- **Group deliberately by spacing or containers.** Proximity and alignment keep flowing lists open; containers and surface steps group units that read or tap together.
- **Vary form by information type.** Vary container shapes across distinct groups by content type.
- **Placement and scale.** Place the primary action where hands and eyes already rest (low in vertical flow or above the keyboard by default), sized only large enough to lead peers.

### Hero moments

Reserve hero moments for **one or two signature screens per product** (such as a media player, active session, or flagship overview):

- **Layer 3+ tactics** from: scale contrast, expressive shapes (`MaterialShapes` on phone/tablet/desktop, or shape morphing), custom display/headline type voice, spring motion, or bold color accents (following the hero **accent budget**).
- **Restraint:** animate one custom element at a time while keeping text stable.

### Universal accessibility and Compose semantics

- **Contrast and cues:** 4.5:1 small text, 3:1 large text/icons/controls; pair color with icon, label, or underline.
- **Touch targets:** 48dp minimum touch targets (8dp separation on phone/tablet/desktop; see [references/wear-os.md#layout](references/wear-os.md#layout) for round-edge layout on Wear OS).
- **Text wrapping:** wrap text by default (ellipsize only when full text is reachable via tooltip, link, or expanded view).
- **Headings and rows:** tag section headings with `Modifier.semantics { heading() }`; lift toggle/select interaction onto the row with `null` callback on the child control (on phone/tablet/desktop `SegmentedListItem` switch/check rows, read [references/components-containers.md#lists](references/components-containers.md#lists)).
- **Visibility, decorative text, and Canvas:** toggle show/hide with `AnimatedVisibility`, `AnimatedContent`, or conditional composition so hidden nodes leave layout and accessibility; hide decorative or repeated text via `Modifier.semantics { hideFromAccessibility() }`; add explicit semantics to custom `Canvas` controls.

## Phone, foldable, tablet, and desktop rules

### Screen patterns

- **Screen archetypes:** when planning a new phone/tablet/desktop screen or calibrating emphasis across a multi-screen flow, read [references/composition-examples.md](references/composition-examples.md) for shipped Expressive pattern archetypes and a four-screen emphasis-budget walkthrough.
- **Action-list vs summary:** on action-list screens (habits, inbox), group actionable items under one heading and container group, let completed items recede as plain rows under their own heading, and reserve selection highlights for user choice.

### Color

For the full role table (fixed, inverse, outline, error), read [references/tokens.md#color-roles](references/tokens.md#color-roles); for 3+ categories or charts, read [references/tokens.md#extra-colors](references/tokens.md#extra-colors).

- **Sources:** Dynamic (wallpaper), Brand (`TonalSpot` or `Fidelity`; keep `PaletteStyle.Expressive` and `Vibrant` off phone because they flood surfaces with chroma), or Content-based (`Content`) from an on-screen image (cap at two sources per screen).
- **Surfaces and accents:** build hierarchy with `surface`, `surfaceContainer` (navigation), and `surfaceContainerLowest` to `Highest`. Enforce **role pairs** and the **accent budget** strictly: `primary` leads, `secondary` / `secondaryContainer` support, and `tertiary` highlights status or accents.

### Typography

When styling Display/Headline voices, tuning variable font axes, or choosing among the four bundled brand faces (`Fraunces`, `Bricolage Grotesque`, `Big Shoulders Display`, `Doto`), read [references/tokens.md#typography](references/tokens.md#typography).

- **Typeface standard:** Google Sans Flex is mandatory for plain text (`titleMedium`, `titleSmall`, Body, Label) on phone, tablet, and desktop. Optionally pick at most one bundled brand face for Display, Headline, and `titleLarge` (small app bars and side sheets use `titleLarge`; `Doto` is Display-only).
- **Data and numerals:** use Google Sans Code for tabular data, readouts, and code at any size (display-scale hero numerals can use Google Sans Flex Tall numerals or the chosen brand face), applying `fontFeatureSettings = "tnum"` for changing numbers.
- **Scale and voices:** use ~5 contrasted styles plus `*Emphasized` styles for primary labels, key numbers, selected/unread items, and headlines. Give Display/Headline an expressive voice (strong weight, width, or roundness axes with `opsz` matched to size, rather than plain regular or medium weight) while keeping Body and Label on default axes.
- **Line height and casing:** use ~1.2x line height on large styles (~1.25x heavy/narrow), 1.5x on body, and sentence case everywhere.

### Shape and motion

- **Shape and surface craft:** mix round and square by default to highlight the focal point; use Expressive `shapes` parameters so controls morph on press/selection; keep comparable peers uniform, nested radius = outer minus padding, and `MaterialShapes` for avatars, masks, and graphic badges. For shape tokens and `MaterialShapes` names, read [references/tokens.md#shapes](references/tokens.md#shapes); for optional photo depth of field, progressive blur, shader masks, custom shadows, or mesh gradients, read [references/blur.md](references/blur.md).
- **Motion:** use `MaterialTheme.motionScheme` (Expressive by default; Standard for utilitarian apps) instead of `tween()`. Use Spatial specs for movement, size, and shape; Effects specs for color and opacity. Use container transforms only for shallow hero moments, platform forward/backward for hierarchy, quick fade out/in between top-level destinations, and slide-only bottom sheets. For animation APIs and shared-element transitions, read [references/tokens.md#motion](references/tokens.md#motion).

### Layout

For breakpoints, navigation-by-size (`NavigationSuiteScaffold`), multi-pane scaffolds, tall medium windows, canonical layouts, or Compose 1.13 `Grid`/`FlexBox`, read [references/layout.md](references/layout.md); for landscape phones, foldable postures, or desktop pointer/keyboard rules, read [references/desktop-and-postures.md](references/desktop-and-postures.md).

- **Grid and spacing:** 8dp scale (`4, 8, 12, 16, 24, 32, 48`dp; 4dp for icons, type, and small elements), 16dp side margins on compact and 24dp on medium+, dividers only in uncontained lists (gaps group list items), and cap single-pane content widths at `420.dp` on medium+ windows ([references/layout.md#grids-and-max-widths](references/layout.md#grids-and-max-widths)).
- **Breakpoints (600 and 840dp):** apply **reveal, not stretch** from compact (1 pane + bar) to expanded+ (2 full-height panes + rail).

### Components

- **Phone defaults:** start at `small` button and `medium` FAB (grouped actions share one size; reserve XL buttons for control-led hero screens).
- **Interaction and unavailable states:** attach click handlers only to interactive child controls inside chrome/containers (app bars, navigation, tabs, dialogs, sheets); hide unavailable actions in chrome, dialogs, sheets, and FABs, and show unavailable menu items disabled ([references/components-containers.md#menus](references/components-containers.md#menus)).
- Load only the matching reference file for the components on the current screen:
  - App bars, toolbars, navigation bar/rail, tabs: [references/components-navigation.md](references/components-navigation.md)
  - Buttons, icon buttons, split/toggle buttons, groups, FABs, chips, checkboxes, radios, switches, sliders, text fields, search: [references/components-actions.md](references/components-actions.md)
  - Lists, cards, carousels, menus, dialogs, sheets, loading/progress, snackbars, tooltips, badges, scroll fields, date/time pickers: [references/components-containers.md](references/components-containers.md)
  - Direct-build Kotlin snippets when wiring multi-part Expressive APIs (flexible app bars, floating toolbars, XL hero buttons, FAB menus, button groups, split buttons, segmented lists, grouped menus, `NavigationSuiteScaffold`): [references/component-snippets.md](references/component-snippets.md)

| Expressive component | Compose | Replaces |
| --- | --- | --- |
| Flexible app bar | `MediumFlexibleTopAppBar`, `LargeFlexibleTopAppBar` | Medium/large top app bar |
| Floating or docked toolbar | `HorizontalFloatingToolbar` (optional FAB overload), `FlexibleBottomAppBar` | Bottom app bar |
| Connected button group | `Row` of `ToggleButton` with `ButtonGroupDefaults.connected*ButtonShapes()` | Segmented buttons |
| Expanded navigation rail | `WideNavigationRail`, `ModalWideNavigationRail` | Navigation drawer |
| Flexible navigation bar | `ShortNavigationBar` + `ShortNavigationBarItem` | `NavigationBar` |
| Medium/large FAB, FAB menu | `MediumFloatingActionButton`, `FloatingActionButtonMenu` | Small FAB, speed dial |
| Loading indicator (200ms to 5s) | `LoadingIndicator`, `ContainedLoadingIndicator` | Spinner for short waits |
| Wavy progress (default strokes) | `LinearWavyProgressIndicator`, `CircularWavyProgressIndicator` | Plain progress bar |
| Segmented expressive list | `SegmentedListItem` spaced by `ListItemDefaults.SegmentedGap` | `ListItem(headlineContent=)` + dividers |
| Grouped vertical menu | `DropdownMenuPopup` + `DropdownMenuGroup` | Flat dropdown menu |
| Sized, morphing buttons (XS 32 to XL 136dp) | `Button(shapes = ButtonDefaults.shapesFor(height))` | One-size buttons |
| XS square buttons (outlined or elevated) | `OutlinedButton` / `ElevatedButton` at `ButtonDefaults.ExtraSmallContainerHeight` with `ButtonDefaults.squareShape` | Assist / suggestion chips |
| State-based inputs and sliders | `TextField` / `SecureTextField` (`TextFieldState`), stateful `Slider` (`rememberSliderState`) | Value-based text fields, stateless `Slider` |

### Android conventions

- **Navigation and chrome:** Up arrow for in-app hierarchy (system back handles back), close icon for full-screen modals, and bottom sheets for transient action lists.
- **Visual conventions:** tap list rows directly to navigate (omitting trailing disclosure chevrons), use Material Symbols in one style (outlined, rounded, or sharp) app-wide ([references/production-setup.md#icons](references/production-setup.md#icons)), and draw edge-to-edge (`edge-to-edge` skill if installed) with transparent system bars and landscape/light/dark support.
- For settings, onboarding/sign-in, or notifications, read [references/android-conventions.md](references/android-conventions.md).
