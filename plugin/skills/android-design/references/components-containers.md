# Cards, Lists, Menus, Dialogs, and Feedback Rules

For production Kotlin snippets, read [component-snippets.md](component-snippets.md).

## Cards and carousel

- **Cards:** skip cards when spacing, headings, or dividers create a simpler hierarchy; prefer lists on compact screens. Choose elevated, filled, or outlined by visual separation alone, holding content and actions on one topic. Make a card either actionable itself or a container for child actions, keeping contents static (non-scrolling and non-swipeable).
- **Carousel APIs:** `HorizontalMultiBrowseCarousel`, `HorizontalUncontainedCarousel`, `HorizontalCenteredHeroCarousel` (`preferredItemWidth` replaces `maxItemWidth`; optional `Modifier.carouselParallaxScrollEffect`).
- **Carousel layout:** snap scrolling except uncontained; at most 3 items with text on compact; place action buttons above or below the carousel; offer "Show all." Adapt text by item size (large: full title + label; medium: label only; small: brief label or none).

## Dialogs and sheets

- **Dialogs:** rare, for critical tasks or decisions (use snackbars for low-priority messages). At most two actions, confirm at trailing edge, action-naming verbs ("Send", "Create", "Delete") and direct, factual wording. Full-screen dialogs only on compact for input-heavy flows: close icon + enabled "Save" action (show all errors together; prompt "Discard?" in a basic dialog on dirty close). Prefer modal or docked date pickers on medium+ windows rather than full-screen date pickers.
- **Static bottom sheet:** `BottomSheet` paired with `Scrim` and `rememberBottomSheetState(...)`. Place `BottomSheet` after `Scrim` as a sibling filling the screen, **omitting `Modifier.align(Alignment.BottomCenter)`** (which pushes it offscreen).
- **Modal, scaffold, and side sheets:** use `ModalBottomSheet` or `BottomSheetScaffold` where modal or persistent sheet chrome fits; drag handle cycles heights and scrim tap closes. Side sheets hold optional content on medium+ with a close button.

## Feedback and status

- **Loading & progress:** `LoadingIndicator` / `ContainedLoadingIndicator` (also pull-to-refresh) for 200ms to 5s waits (omit under 200ms, one indicator per group; use contained over content); `LinearWavyProgressIndicator` / `CircularWavyProgressIndicator` (`amplitude`, `wavelength`, `waveSpeed`) over 5s. Keep default wavy strokes (thick custom strokes on small circles deform the wave; scale indicator size instead).
- **Snackbar:** one at a time, at most one text action ("Undo"), text-only, above FAB and clear of navigation.
- **Tooltips:** `TooltipBox` with `PlainTooltip` or `RichTooltip` (`TooltipDefaults.caretShape()`, `rememberTooltipPositionProvider(TooltipAnchorPosition.*)`) label icon-only buttons while keeping critical info directly on screen.
- **Badges:** upper trailing corner of icons, error colors, <= 4 chars ("999+").

## Lists

- Use `ListItem(onClick, ...) { headline }` (`headlineContent =` is deprecated; `verticalAlignment = ListItemDefaults.verticalAlignment()`) or `SegmentedListItem(shapes = ListItemDefaults.segmentedShapes(i, n))` spaced by `ListItemDefaults.SegmentedGap` (separate groups with a 16 to 24dp gap between columns of segmented items).
- Use circular or `MaterialShapes` avatars for people, square/rectangular images for products/videos (which may supply content-based container color).
- Supporting text: 1 to 3 lines; trailing text for price/count/date; trailing icons show non-interactive status (locked, pinned) while trailing actions use icon buttons (cap at 2 to 3). Primary action takes most of the row (emphasize with size and color); show selection with two cues (checkmark + fill).
- **One selection mode per list:** single-action rows carry one row-level click; single-select rows carry one radio selection (or `Modifier.selectable(role = Role.RadioButton)`); multi-select uses `SegmentedListItem`'s `checked` overload, `Modifier.toggleable(role = Role.Checkbox)`, or switch semantics.
- **Switch settings rows:** use `SegmentedListItem(onClick = ...)` with trailing `Switch(checked, onCheckedChange = null)` and `Modifier.semantics { role = Role.Switch; toggleableState = ToggleableState(checked) }`.
- Full-width row controls (connected button group, slider, preview) go below the label inside the same segmented item (instead of `trailingContent`). Set `colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)` on `surface` pages so items stand off their background.
- Swipe reveals mixed-style buttons with primary last (full swipe triggers it) alongside an overflow alternative. Adapt edge-to-edge phone lists to side-by-side list-detail (or cards/carousel) on medium+.

## Menus

- **APIs:** `DropdownMenuPopup` + `DropdownMenuGroup` with `DropdownMenuItem` (actions), `SelectableDropdownMenuItem` (single-choice), and `CheckableDropdownMenuItem` (multi-choice), using `MenuDefaults.groupShape` / `itemShape` and nesting `DropdownMenuPopup` for submenus.
- **Items and grouping:** keep persistent actions in a toolbar; show unavailable menu items **disabled** (focusable, not selectable) rather than hiding them. Group with 1 to 2 fixed gaps (or dividers in scrolling menus); use vibrant colors (`itemVibrantColors()`, `selectableItemVibrantColors()`, `groupVibrantContainerColor`) sparingly.
- **Slots and behavior:** slots hold simple text and icon content only. Keep trigger pressed while open; close on single choice/action, stay open on multi-select; swap long compact menus to bottom sheets while keeping menus in context on large screens.

## Time pickers and scroll fields

- **Scroll fields:** `ScrollField` (`rememberScrollFieldState`, `ScrollFieldDefaults`) for numbers/measurements up to 4 digits (small 100dp, medium 144dp, large 186dp min width). Place inline when possible, slightly cropping inactive values (`>= 16dp` corner radius), with a nearby keyboard input toggle.
- **Time pickers (Expressive vibrant style):** prefer inline `TimeScroll` (with `TimePickerDefaults.vibrantColors()`) or `TimeInput` over modal `VibrantTimePickerDialog` / `TimePicker` (use button groups or menus for preset slots).
- **Time picker input and layout:** always supply the keyboard input toggle (`ScrollDisplayModeToggle` or `DisplayModeToggle`); default 24-hour locales to digital input with dial available; swap vertical/horizontal dial across breakpoints and fall back to scroll/input on tight heights so dials never scroll or clip.
