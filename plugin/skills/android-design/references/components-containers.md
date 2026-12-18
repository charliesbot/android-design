# Cards, Lists, Menus, Dialogs, and Feedback Rules

Usage rules from Material 3 (`androidx.compose.material3` 1.5.0 stable) for cards, carousels, dialogs, sheets, loading/progress, snackbars, tooltips, badges, lists, menus, and pickers. For production Kotlin snippets, read [references/component-snippets.md](component-snippets.md); for explorations, read `compose-signatures.md`.

## Cards and carousel

- Elevated, filled, and outlined cards differ in style only and hold content + actions on a single topic. Skip cards when spacing, headings, or dividers create a simpler hierarchy; consider lists on compact screens. Make a card either actionable itself or a container for child actions, keeping contents static (non-scrolling and non-swipeable).
- **Carousel:** `HorizontalMultiBrowseCarousel`, `HorizontalUncontainedCarousel`, `HorizontalCenteredHeroCarousel` (`rememberCarouselState`, `preferredItemWidth` replacing `maxItemWidth`, `CarouselDefaults.ItemSpacing`, `CarouselDefaults.ContentPadding`, `Modifier.carouselParallaxScrollEffect` with `@ExperimentalMaterial3Api`). Snap scrolling except uncontained; at most 3 items with text on compact; buttons above or below (keep buttons off item surfaces); offer "Show all." Adapt text by item size (large: full title + label; medium: label only; small: brief label or none).

## Dialogs and sheets

- **Dialogs:** rare, for critical tasks or decisions (use snackbars for low-priority messages). At most two actions, confirm at trailing edge, action-naming verbs ("Send", "Create", "Delete" rather than "OK", "Done", "Close"), direct wording without apologies or "Are you sure?". Full-screen dialogs only on compact for input-heavy flows: close icon + enabled "Save" action (show all errors together; prompt "Discard?" in a basic dialog on dirty close).
- **Sheets & scrim:** `BottomSheet` (`@ExperimentalMaterial3Api` static non-modal; place after `Scrim` as a sibling filling the screen, omitting `Modifier.align(Alignment.BottomCenter)` which pushes it offscreen), `ModalBottomSheet`, `BottomSheetScaffold`, and `Scrim` with `rememberBottomSheetState(...)`. Drag handle cycles heights; scrim tap closes. Side sheets hold optional content on medium+ with a close button.

## Feedback and status

- **Loading & progress:** `LoadingIndicator` / `ContainedLoadingIndicator` (`@ExperimentalMaterial3ExpressiveApi`, also pull-to-refresh) for 200ms to 5s waits (omit under 200ms, one indicator per group; use contained over content); `LinearWavyProgressIndicator` / `CircularWavyProgressIndicator` (`amplitude`, `wavelength`, `waveSpeed`) over 5s. Keep default wavy strokes (thick custom strokes on small circles deform the wave; scale indicator size instead).
- **Snackbar:** one at a time, at most one text action ("Undo"), text-only without icons or links, above FAB and clear of navigation.
- **Tooltips:** `TooltipBox`, `PlainTooltip`, `RichTooltip` (`@ExperimentalMaterial3Api`, `caretShape = TooltipDefaults.caretShape()`, `TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.*)`) label icon-only buttons while keeping critical info directly on screen.
- **Badges:** upper trailing corner of icons, error colors, <= 4 chars ("999+").
- **Dividers:** group sections only when open space cannot; group individual list items with gaps.

## Lists

- Use `ListItem(onClick, ...) { headline }` (`headlineContent =` is deprecated; `verticalAlignment = ListItemDefaults.verticalAlignment()`) or `SegmentedListItem(shapes = ListItemDefaults.segmentedShapes(i, n))` spaced by `ListItemDefaults.SegmentedGap`.
- Align leading visuals at the leading edge and keep primary text aligned consistently across rows. Use circular or `MaterialShapes` avatars for people, square/rectangular images for products/videos (which may supply content-based container color).
- Supporting text: 1 to 3 lines; trailing text for price/count/date; trailing icons show non-interactive status (locked, pinned) while trailing actions use icon buttons (cap at 2 to 3). Primary action takes most of the row (emphasize with size and color); show selection with two cues (checkmark + fill).
- **One selection mode per list:** single-action rows have no nested actions or persistent selection; single-select uses radios (or `Modifier.selectable(role = Role.RadioButton)`) with no nested actions; multi-select uses `SegmentedListItem`'s `checked` overload, `Modifier.toggleable(role = Role.Checkbox)`, or switch semantics. Switch settings rows use `SegmentedListItem(onClick = ...)` with trailing `Switch(checked, onCheckedChange = null)` and `Modifier.semantics { role = Role.Switch; toggleableState = ToggleableState(checked) }`.
- Full-width row controls (connected button group, slider, preview) go below the label inside the same segmented item (instead of `trailingContent`). Set `colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)` on `surface` pages so items stand off their background.
- Swipe reveals mixed-style buttons with primary last (full swipe triggers it) alongside an overflow alternative. Adapt edge-to-edge phone lists to side-by-side list-detail (or cards/carousel) on medium+.

## Menus

- `DropdownMenuPopup` + `DropdownMenuGroup(shapes = MenuDefaults.groupShape(i, n))` with `DropdownMenuItem(onClick, text, shape)` (actions), `SelectableDropdownMenuItem` (single-choice), and `CheckableDropdownMenuItem` (multi-choice), using `MenuDefaults.itemShape(i, n)` and nesting `DropdownMenuPopup` with `MenuDefaults.rememberDropdownMenuPopupPositionProvider(...)` for submenus.
- Keep persistent actions in a toolbar; show unavailable items disabled (focusable, not selectable) rather than hiding them. Group with 1 to 2 fixed gaps (or dividers in scrolling menus); use vibrant colors (`itemVibrantColors()`, `selectableItemVibrantColors()`, `groupVibrantContainerColor`) sparingly. Slots hold simple text/icon content only (keep buttons and switches out of menu rows). Keep trigger pressed while open; close on single choice/action, stay open on multi-select; swap long compact menus to bottom sheets while keeping menus in context on large screens.

## Time pickers and scroll fields

- **Scroll fields:** `ScrollField(state = rememberScrollFieldState(itemCount, index), contentDescription = ...)` (`ScrollFieldDefaults.colors()`, `.shape`, `.ScrollFieldHeight`) for numbers/measurements up to 4 digits (small 100dp, medium 144dp, large 186dp min width). Place inline when possible, slightly cropping inactive values (`>= 48dp` targets, `>= 16dp` corner radius), with a nearby keyboard input toggle.
- **Time pickers (Expressive vibrant style):** prefer inline `TimeScroll(state, shapes, toggle, colors = TimePickerDefaults.vibrantColors())` or `TimeInput` over modal `VibrantTimePickerDialog` / `TimePicker` (use button groups or menus for preset slots). Always supply the keyboard input toggle (`TimePickerDialogDefaults.ScrollDisplayModeToggle(...)` or `DisplayModeToggle(...)`); default 24-hour locales to digital input with dial available; swap vertical/horizontal dial across breakpoints and fall back to scroll/input on tight heights so dials never scroll or clip.

## Customize without forking

Keep Material's accessible behavior and layer brand identity in order: (1) theme tokens, (2) wrapper composables with preset parameters, (3) `colors`/`shapes`/Styles API, (4) fork only as a last resort. Brand examples add one touch (custom button shadow/gradient, reward completion animation, or oversized graphic) while keeping behavior intact.
