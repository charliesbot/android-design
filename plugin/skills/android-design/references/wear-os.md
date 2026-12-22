# Wear OS

Shared rules in [SKILL.md](../SKILL.md) (7 design questions, **emphasis budget**, **accent budget**, **role pairs**, **reveal, not stretch**, hero moments, universal accessibility) still apply; this file covers what changes on a round, glanceable, battery-bound watch screen.

## Principles

- **One or two critical tasks**, finished in seconds: show one glanceable metric, list, or control per screen.
- **Shallow:** at most two levels deep.
- **Embrace round:** edge-hugging buttons and bezel-hugging elements (progress rings, scroll indicators, curved time text) follow the curve.

## Theme and shapes

- For production Wear theme setup (`WearAppTheme`, `dynamicColorScheme`, `MotionScheme.expressive()`), read [production-setup.md#wear-os-theme](production-setup.md#wear-os-theme).
- Wear corner scale: 4, 8, 18, 26, 36dp. Use standard rounded corners on Wear (`MaterialShapes` is phone/tablet only).

## Color

- **Build from black, dark theme only:** Wear OS uses only dark theme. Keep the `background` role pure black so color lives inside components, filling containers with surface/container roles and key actions or feedback with accent roles (`primary`, `primaryDim`, `tertiary`) rather than tinting the screen background.
- Dynamic themes derive from two watch-face seed colors (primary and tertiary) and meet WCAG AAA. Enforce **role pairs** strictly.
- Roles: `primary` (main action, edge button; see [Primary action](#primary-action)), `primaryDim` (distinct, lower demand), `secondary` (supporting dense UI), `tertiary` (standout feedback, goal reached), `errorDim` (emergencies, stop).

## Typography

- **Roboto Flex** everywhere. Weight and width are the useful axes: narrow width fits long names and numbers; keep headers near standard width and use regular or medium weights at small sizes.
- Roles: `display*` (hero info/metrics), `title*` (wayfinding), `label*` (inside components), `bodyLarge` to `bodyExtraSmall`, `numeralExtraLarge` to `numeralExtraSmall` (few unlocalized digits like timer, step count, picker; tabular by default, accepts expressive width), `arcLarge/Medium/Small` (curved edge text via `curvedText(text, style = MaterialTheme.typography.arcMedium)` in `CurvedScope`).
- Minimum sizes: 12sp essential text, 10sp non-essential text. Line height ~1.1x.
- Design for Bold text and long languages so text and controls stay inside the round edge without overlapping.

## Layout

- **Root scaffolds and three sections:** wrap the app root in `AppScaffold(timeText = { TimeText { ... } })` and each screen in `ScreenScaffold`. Organize content into top (optional time text, optional title, optional compact button on long pages), middle (content), and bottom (actions, ideally an **edge button**, or empty at journey end). Omit time text on dialogs, confirmations, and pickers; show the scroll indicator only on scrolling screens.
- **Round safe area:** outer margins (top, bottom, sides) are **percentages**, never fixed dp, and grow where the curve cuts in (top and bottom differ by content). Spacing between elements is fixed dp.
- **Touch targets:** 48 x 48 dp minimum; center icons inside targets and pair with inline labels where they fit.
- **Small first (204 to 216dp, test dense layouts at 192dp), add value past 225dp:** past the 225dp breakpoint, reveal more content, extra buttons, or larger targets/text for glanceability while keeping everything from the smaller watch visible and unclipped, filling component widths, and holding text at its base scale except graphic numerals.
- **Scrolling screens:** `TransformingLazyColumn` scales and fades items at top/bottom edges. Group long mixed lists with labels (skip labels on single-type lists), use compact buttons over cards in dense layouts, and elevate a clear primary action to the top of long pages or close with an edge button. Scroll in one direction only (media playback excepted).
- **Non-scrolling screens** (media, pickers, steppers, timers, dialogs, progress): stretch the middle section to fill height between top and bottom; prefer icon buttons over wide pills and show data graphically (progress ring, large numeral). Use preset dialog, confirmation, stepper, and picker layouts, keeping all content unclipped without scrolling.
- **Rotary input:** bind the crown to the main value on steppers, pickers, and players.

## Primary action

One prominent action per screen, filled `primary`; keep supporting actions and cards in neutral or container roles (`secondaryContainer`, `primaryDim`):

- **Scrolling screens:** usually the **edge button** at the bottom of the list, taking either a short glanceable label or a single clear icon (never both).
- **Non-scrolling screens:** an edge button when space allows, otherwise one filled icon button among lower-emphasis neighbors (`tonal`, `outlined`, or child buttons; stack multiple bottom actions or use a two-icon button group).
- **Recommended pairings:** `primary` + `primaryDim` (main plus complementary), `primaryDim` + `tertiary` (highlight plus feedback), `primary` + `secondaryContainer` (main leads, rest recedes), or `tertiary` + `primary` + `secondaryContainer` (Wear's **accent budget** exception when there is no single main action).

## Expressive components

| Pattern | API |
| --- | --- |
| Edge-hugging button | `ScreenScaffold(scrollState, edgeButton = { EdgeButton(onClick, buttonSize = EdgeButtonSize.Medium) { ... } })`; sizes ExtraSmall 46, Small 56, Medium 70, Large 96dp |
| Morph on press | `FilledIconButton(onClick, shapes = IconButtonDefaults.animatedShapes()) { ... }` (also `TextButtonDefaults.animatedShapes()`, toggle `animatedShapes()`) |
| Button group | `ButtonGroup { ... }`: one `MutableInteractionSource` per button, `Modifier.animateWidth(interactionSource)`, and the same source passed to the button; the pressed button widens and squeezes its neighbors |
| Morphing list | `TransformingLazyColumn` with `val spec = rememberTransformationSpec()`; per item `Modifier.transformedHeight(this, spec)` and `transformation = SurfaceTransformation(spec)` |

Reserve custom `TransformationSpec` edge effects (rotating or morphing items) for hero moments.

## Media and ongoing activities

- **Media:** center play/pause (64dp; 80dp past 225dp) inside a progress ring flanked by skip controls, with at most 1 to 2 compact bottom buttons (such as a single volume or queue button; rotary side button adjusts volume directly) so controls stay circular and uncramped; prioritize downloaded media.
- **Ongoing activities:** the Recents entry states type and status (track, workout duration, ETA).
- **Always-on:** few lit pixels; drop frequently updating progress.
- **Haptics:** strong for key moments (payment confirmed), subtle for precision (scrolling), synced with motion.
- **Gestures (Wear OS 7):** double pinch triggers the screen's one primary action; wrist turn dismisses. Every gesture action also needs a visible button.

## Behaviors

- **Navigation:** swipe right closes the screen (no back buttons). Non-scrolling multi-page layouts can paginate vertically or horizontally.
- **Physical buttons:** map a multifunction button only to a single-press, binary, reversible action (start/stop, play/pause) also present on screen.
- **Launch:** black background with a centered 48dp circular app icon; build the screen from static text and placeholders instead of an indeterminate spinner.
- **Offline:** show an offline indicator at the top when features are unavailable (gray out or hide unavailable items), or at the list end when no more items can load.
- **Sign-in:** passkeys through Credential Manager first, at least two methods total (pair passkeys with phone-assisted or code-based fallback sign-in); sign-in-only apps ask immediately, others wait until needed and explain the benefit.
- **Dialogs:** alerts are full-screen interruptions used sparingly (left-align text past three lines). Confirmations only acknowledge finished actions and are usually unnecessary when a visible UI change confirms success.
- **Swipe to reveal** (delete, archive in lists): partial left swipe reveals a primary and optional secondary action; swipe past 75% commits the primary action; destructive actions show an undo action.

Per [SKILL.md#route](../SKILL.md#route), finish direct Wear builds, edits, and reviews with [screen-check.md](screen-check.md).
