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

Material 3 Expressive design judgment for Jetpack Compose.

Three concepts govern every screen. **Emphasis budget**: rank what the screen is for, then spend scale, fill, color contrast, shape, type, containment, and motion on the primary goal, less on secondary goals, and minimal weight on the rest (uniform emphasis creates a **template**). **Role pairs**: color strictly through `X` / `onX` pairs (and `onSurfaceVariant` for quieter emphasis), keeping raw hex literals and `.copy(alpha = ...)` out of screen code. **Reveal, not stretch**: larger windows reveal a second pane, expanded rail, or more detail instead of stretching phone UI wider.

Rules marked `(default)` can bend when the direction justifies it; all other rules hold.

## Route

- **Wear OS app screens:** Read [references/wear-os.md](references/wear-os.md) now and skip phone theme, phone layout, and phone component references; use `wear-compose-m3` for scaffolding/migration; for explorations use `android-design-explore` (`wearBoard` + `compose-signatures-wear.md`). (Wear tiles, watch faces, and home widgets belong to `wear-widgets` and Glance skills.)
- **New app, new screen, or redesign exploration:** Follow `android-design-explore` (runs the 7 design questions below plus the live board check loop; skip [references/screen-check.md](references/screen-check.md)). Skip exploration only when explicitly asked or when an approved exploration already exists (port via `android-design-explore`).
- **UI Builder requests:** Follow `compose-ui-builder` while applying this skill's design judgment.
- **Direct Compose build, fix, or code review:** Answer the 7 design questions below, build or review Compose, then verify with [references/screen-check.md](references/screen-check.md).

## Design questions

Answer all seven in your reply before writing code (1 to 2 sentences each):

1. **Rank the goals.** Name the single primary task, plus secondary and tertiary ones.
2. **Choose a direction.** State the emotional character, defining content or interaction, and one concrete visual idea uniting type, imagery, color, and shape ("the total set in tall numerals fills the top third," rather than generic adjectives).
3. **Decide the hero moment.** Is this one of the product's one or two hero moments? If yes, plan layered tactics ([Hero moments](#emphasis-and-hero-restraint)); otherwise keep it calm.
4. **Choose the color source.** Dynamic (wallpaper), brand (generated scheme), or content-based (from an on-screen image) ([Color](#color)).
5. **Spend the emphasis budget.** Primary gets the most, usually size first; secondary gets fewer tactics; tertiary gets containment and type. Content can lead when it is the product, keeping the primary action unmistakable.
6. **Pick components** from the [Components](#components) table instead of older Material APIs.
7. **Plan window adaptation (reveal, not stretch).** For each size class (`compact`, `medium`, `expanded`, `large`), answer **Reveal, Divide, Resize, Reposition, Swap**: name what extra space reveals, whether panes split, how text caps line width, how navigation swaps between bar and rail, and how control screens reflow to reveal content.

Done when all seven design questions are answered before writing code.

## Compose the screen

1. **One element leads.** Give the primary content, control, or summary the most space and surround it with open breathing room.
2. **Space follows rank.** Give the lead scale, ample space, and the brightest surface mapping; pack supporting data compactly; put tertiary details at edges or behind a tap.
3. **Type can be the structure.** Anchor editorial moments with a card-free display title or numeral shaped by weight, size, color, and spacing.
4. **Group deliberately by spacing or containers.** Proximity and alignment keep flowing lists open; containers and surface steps group units that read or tap together.
5. **Vary form by information type.** Match grid to content (hierarchical for editorial/detail, modular for equal items, column for flowing lists) and vary container forms across groups.
6. **Let content set color.** When an image or subject leads, derive screen color from it rather than adding unrelated accents.
7. **Focus with surface blur (optional).** For photo depth of field, motion streaks, progressive photo-hero blur, sharp-center bands on scrolling lists/scales, or shader masks, read [references/blur.md](references/blur.md).

For shipped patterns and the Aura four-screen emphasis walkthrough, read [references/composition-examples.md](references/composition-examples.md) when helpful.

## Phone, foldable, tablet, and desktop rules

### Emphasis and hero restraint

- **Size and labels:** Start the primary CTA at default size with the strongest fill (small button; medium FAB by default), growing only enough to lead peers. Grouped actions share one size by default; reserve XL buttons for control-led hero screens (player, breathing session). Keep labels 1 to 3 words on a single line.
- **Placement and contrast:** Put the key action where hands and eyes already are (low in vertical flow or above the keyboard `(default)`). Keep the strongest fill on primary (`primary`); use tonal or standard for secondary (`secondary` / `secondaryContainer`), and `tertiary` for status or accents.
- **Action-list vs summary:** On action-list screens (habits, inbox), group actionable items under one heading and container group, let completed items recede as plain rows under their own heading, and reserve selection highlights for user choice.
- **Order of work and hero restraint:** Establish size, color, spacing, placement, and containment before unique emphasis. In hero moments, move one custom thing while keeping text stable, let content lead, and preserve recognizable domain patterns.

### Color

Read [references/tokens.md#color-roles](references/tokens.md#color-roles) when looking up role mappings, [references/tokens.md#extra-colors](references/tokens.md#extra-colors) for 3+ categories or charts, and [references/production-setup.md](references/production-setup.md) when wiring production theme code.

- **Sources:** Dynamic (wallpaper), Brand (`TonalSpot` or `Fidelity`, keeping `PaletteStyle.Expressive` and `Vibrant` off phone), or Content-based from an on-screen image (cap at two sources per screen; `expressiveLightColorScheme()` only as light fallback).
- **Surfaces and fills:** Build hierarchy with `surface`, `surfaceContainer` (navigation), and `surfaceContainerLowest` to `Highest` (brightest on the most important container). Enforce **role pairs** strictly and keep one strong saturated fill `(default)` (hero screens may pair two or three distinct accent container roles for distinct jobs while surfaces carry the rest).

### Typography

Read [references/tokens.md#typography](references/tokens.md#typography) when tuning variable font axes or voice presets.

- **Typeface standard:** Google Sans Flex is default and mandatory for plain text (`titleMedium`, `titleSmall`, Body, Label) on phone, tablet, and desktop. Optionally pick at most one bundled brand face (`Fraunces`, `Bricolage Grotesque`, `Big Shoulders Display`, or `Doto` at Display only) for Display, Headline, and `titleLarge` (small app bars and side sheets use `titleLarge`). Use Google Sans Code for numbers and data at any size.
- **Scale and formatting:** Use ~5 contrasted styles plus `*Emphasized` styles for primary labels, key numbers, selected/unread items, and headlines. Give Display/Headline an expressive voice (`opsz` matched to size) while keeping Body and Label on default axes. Use ~1.2x line height on large styles (~1.25x heavy/narrow), 1.5x on body, `fontFeatureSettings = "tnum"` for changing numbers, and sentence case everywhere.

### Shape and motion

Read [references/tokens.md#shapes](references/tokens.md#shapes) or [references/tokens.md#motion](references/tokens.md#motion) when configuring tokens, `MaterialShapes`, morphs, or shared elements.

- **Shape:** Mix round and square to highlight the focal point `(default)`; use Expressive `shapes` parameters so controls morph on press/selection; keep comparable peers uniform, nested radius = outer minus padding (segmented lists: 4dp inner, 16dp outer), and `MaterialShapes` for avatars, masks, and graphic badges.
- **Motion:** Use `MaterialTheme.motionScheme` (Expressive by default; Standard for utilitarian apps) instead of `tween()`. Spatial specs overshoot and settle; Effects specs stay critically damped. Use container transforms only for shallow hero moments, platform forward/backward for hierarchy, quick fade out/in between top-level destinations, and slide-only bottom sheets.

### Layout

Read [references/layout.md](references/layout.md) for multi-pane scaffolds, tall medium windows, or canonical layouts; read [references/desktop-and-postures.md](references/desktop-and-postures.md) only for desktop pointer/keyboard rules or foldable postures.

- **Grid and spacing:** 8dp scale (`4, 8, 12, 16, 24, 32, 48`dp), 16dp side margins on compact and 24dp on medium+, dividers only in uncontained lists, and 40 to 60 characters per line (`Modifier.widthIn(max = 420.dp)` on reading text, cards, and list panes).
- **Breakpoints (600 and 840dp):** Apply **reveal, not stretch**: compact uses one pane plus navigation bar; expanded and up use two full-height panes plus navigation rail.

### Components

Load only the matching reference file for the components on the current screen:

- App bars, toolbars, navigation bar/rail, tabs: [references/components-navigation.md](references/components-navigation.md)
- Buttons, icon buttons, groups, FABs, chips, sliders, text fields, search: [references/components-actions.md](references/components-actions.md)
- Lists, cards, carousels, menus, dialogs, sheets, loading/progress, pickers: [references/components-containers.md](references/components-containers.md)
- Production Kotlin snippets and setup: [references/component-snippets.md](references/component-snippets.md) and [references/production-setup.md](references/production-setup.md)

| Instead of | Use | Compose |
| --- | --- | --- |
| Medium/large top app bar | Flexible app bar | `MediumFlexibleTopAppBar`, `LargeFlexibleTopAppBar` |
| Bottom app bar | Floating or docked toolbar | `HorizontalFloatingToolbar` (FAB overload), `FlexibleBottomAppBar` |
| Segmented buttons | Connected button group | `Row` of `ToggleButton` with `ButtonGroupDefaults.connected*ButtonShapes()` |
| Navigation drawer | Expanded navigation rail | `WideNavigationRail`, `ModalWideNavigationRail` |
| `NavigationBar` | Flexible navigation bar | `ShortNavigationBar` + `ShortNavigationBarItem` |
| Small FAB, speed dial | Medium/large FAB, FAB menu | `MediumFloatingActionButton`, `FloatingActionButtonMenu` |
| Spinner for short waits | Loading indicator (200ms to 5s) | `LoadingIndicator`, `ContainedLoadingIndicator` |
| Plain progress bar | Wavy progress (default strokes) | `LinearWavyProgressIndicator`, `CircularWavyProgressIndicator` |
| `ListItem(headlineContent=)` + dividers | Segmented expressive list | `SegmentedListItem` spaced by `ListItemDefaults.SegmentedGap` |
| Flat dropdown menu | Grouped vertical menu | `DropdownMenuPopup` + `DropdownMenuGroup` |
| One-size buttons | Sized, morphing buttons (XS 32 to XL 136dp) | `Button(shapes = ButtonDefaults.shapesFor(height))` |
| Assist / suggestion chips | XS square buttons (outlined or elevated) | `OutlinedButton` / `ElevatedButton` at `ButtonDefaults.ExtraSmallContainerHeight` |

- App bars hold navigation plus 1 (at most 2) essential actions; page controls go in a floating toolbar, and local navigation uses a labeled floating toolbar with one selected pill (separate from any navigation bar).
- One FAB per screen for the top screen-wide action only; keep button group items equal in size and shape `(default)`.

### Accessibility and Android conventions

- **Contrast, wrapping, targets:** 4.5:1 small text, 3:1 large text/icons/controls; pair color with icon, label, or underline; 48dp targets with 8dp separation; wrap text by default (ellipsize only when full text is reachable).
- **Compose semantics:** Tag section headings with `Modifier.semantics { heading() }`; lift toggle/select interaction onto the row (`toggleable`/`selectable` with `role`, `SegmentedListItem` `checked`/`selected` overloads, or switch semantics) with `null` callback on the child control; hide decorative/repeated text via `hideFromAccessibility()`; add semantics to custom `Canvas` controls.
- **Android-native conventions:** Start-aligned flexible titles that collapse on scroll; Up arrow for hierarchy (system back handles back) and close icon for full-screen modals; bottom sheets; tabs for peer destinations and connected button groups for view modes; gap-grouped list items without disclosure chevrons; Material Symbols in one style app-wide; edge-to-edge drawing (`edge-to-edge` skill) with transparent system bars and landscape/light/dark support.
- For settings, onboarding/sign-in, or notifications, read [references/android-conventions.md](references/android-conventions.md).
