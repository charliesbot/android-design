# Buttons, Inputs, and Search Rules

For production Kotlin snippets, read [component-snippets.md](component-snippets.md).

## Choosing emphasis across buttons

- Keep one prominent primary button per screen, limiting any single arrangement to three buttons at most (move secondary actions to an overflow menu or icon buttons). Emphasis order: FAB, filled, tonal, elevated, outlined, text; icon buttons: filled, tonal, outlined, standard.
- **Variants:** filled for final/unblocking actions (Save, Confirm; one per screen); tonal for supporting actions needing weight beyond an outline (Next); outlined for medium emphasis or backing out; elevated only to separate from a patterned background.
- **Standalone vs text-only buttons:** keep containerless `TextButton` inside a clear action group (card, dialog, or snackbar); standalone actions use filled, tonal, or outlined buttons. Step pairs down (filled beside text or outlined; outlined beside text) and place side by side when space allows.
- **Labels and sizing:** 1 to 3 words, sentence case, icon leading, fitting on a single horizontal line. Give containers enough room or step down across breakpoints (`ButtonDefaults.ExtraSmallContainerHeight` 32dp, `MinHeight` 40dp, `MediumContainerHeight` 56dp, `LargeContainerHeight` 96dp, `ExtraLargeContainerHeight` 136dp; keep interactive hit targets >= 48dp via M3 defaults or `sizeIn(minWidth = 48.dp, minHeight = 48.dp)`). Pair `shapesFor(h)` and `contentPaddingFor(h)` with `iconSizeFor(h)` and `textStyleFor(h)`, keeping buttons compact on large screens.
- **Toggle buttons:** binary selections (Save, Favorite) via `ToggleButton` (plus Elevated, FilledTonal, Outlined variants with `ToggleButtonSize` and `ToggleButtonDefaults.shapesFor(...)`), swapping outlined icon (off) to filled (on) with shape morphing.

## Icon buttons

- Use for common actions with clear system icons; group dense sets inside a toolbar or button group. Keep equally important buttons the same size, using size (extraSmall to extraLarge) and width (`Narrow`, `Uniform`, `Wide` via `IconButtonDefaults.*ContainerSize(...)`) for hierarchy.
- `IconButton` (and filled/tonal/outlined variants with `IconButtonDefaults.shapes()`): filled sparingly for a key action, tonal beside a filled action, outlined for medium emphasis, standard for low emphasis or colorful surfaces. Use small on app bars; reserve medium and up for hero controls.
- Use `IconToggleButton` (with `IconButtonDefaults.toggleableShapes()` and filled/tonal/outlined variants) for binary states (use standard `IconButton` for overflow), swapping to a filled icon when checked.

## Button groups and split button

- **Standard group:** `ButtonGroup` (`clickableItem`, `toggleableItem`, `customItem`, `Modifier.animateWidth(interactionSource)`). Keep same size and shape by default (mixed sizes only in hero moments; different shape only for selection/meaning). Use filled, tonal, outlined, or elevated buttons so items keep container treatment.
- **Connected group:** `Row` of `ToggleButton`s (`ButtonGroupDefaults.ConnectedSpaceBetween` and `connectedLeading/Middle/TrailingButtonShapes()`) to select options, switch views, or sort. Require every item to be toggleable, use one color style per group, and fit on a single horizontal line.
- **Split button:** `SplitButtonLayout` (`LeadingButton`, `TrailingButton`, plus tonal, outlined, elevated variants). Keep labels to 1 to 2 words, with the menu aligned 4dp below the trailing half.

## FAB, extended FAB, FAB menu

- One per screen for the top constructive action (create, share, start). Stay put on scroll; bottom half on compact/medium (above any nav bar), in the rail on expanded. Medium is default on phones, large on tablets.
- **Extended FAB:** `Small/Medium/LargeExtendedFloatingActionButton` for long scrolling screens where a label helps (keep in the bottom region, off cards and toolbars); collapse to a FAB on scroll down.
- **FAB menu:** `FloatingActionButtonMenu`, `FloatingActionButtonMenuItem`, and `ToggleFloatingActionButton` (`Modifier.animateIcon`) for 2 to 6 closely related actions from a regular FAB, placed standalone at the screen's bottom-end corner.

## Chips

- **Expressive variants only:** use **filter** (`FilterChip`, `ElevatedFilterChip` with `FilterChipDefaults.shapes()` and `tonalFilterChipColors()` / `tonalElevatedFilterChipColors()`) and **input** (`InputChip` with `InputChipDefaults.shapes()` and `tonalInputChipColors()`) chips (single-action assist and suggestion chips use XS square buttons per [SKILL.md](../SKILL.md#components)).
- **Shape and semantics:** filter and input chips morph from 12dp corners unselected to pill when selected (`onSurfaceVariant` icons); **people chips** (input chip avatar configuration) stay fully rounded in both states. Filter chips name inclusions (nouns); input chips hold user entries with a required trailing remove icon.
- **Layout and targets:** use chips in sets of 2+, consistently single-select (`Role.RadioButton`) or multi-select (`Role.Button`), outlined on plain surfaces (elevated only over imagery), labels <= 20 chars wrapping or scrolling in one row, and >= 88dp min width when multi-action.

## Selection controls and sliders

- **Selection:** checkboxes for multi-select lists; vertical radio buttons for 1 of 5 or fewer (one always selected); switches for immediate standalone settings (use a connected button group for opposing view modes).
- **Sliders:** use stateful `Slider` (`rememberSliderState(value, steps, trackRange = 0f..1f)`), `VerticalSlider`, and `RangeSlider` (`rememberRangeSliderState(startValue, endValue)`). Stateless `value =` overloads are deprecated (`trackRange` replaces `valueRange`; `startValue`/`endValue` replace `activeRangeStart`/`activeRangeEnd`).
- **Slider behavior:** take effect immediately and show the full range. Put custom tracks (wavy seek bar, inset icons) in `track = { ... }`; keep sliders at standard height, reserving huge prominent sliders for hero moments.

## Text fields

- **State and passwords:** build on `TextFieldState` (`rememberTextFieldState()`) with `InputTransformation` / `OutputTransformation` (`BasicTextField` value overloads and `VisualTransformation` are deprecated). Passwords use `SecureTextField` / `OutlinedSecureTextField`.
- **Filled vs outlined:** default to **filled** (`TextField` with `TextFieldDefaults.roundedShape` and `tonalColors()`: 16dp corners, `surfaceContainer` fill, `onSurfaceVariant` label, no active indicator); use **outlined** (`OutlinedTextField`, `OutlinedTextFieldDefaults.roundedShape`, `tonalColors()`, `labelPosition = TextFieldLabelPosition.Inside()`) only when filled lacks contrast against the background.
- **Connected fields:** group related fields as **connected text fields** (custom corner radii, tight spacing) up to 3 fields max, placing single-line error text below each impacted field (use standard fields if errors may wrap to 2 lines).
- **Form hygiene:** keep one field variant per form, visible single-line non-truncating labels, error text replacing supporting text, `keyboardOptions` (`ImeAction.Next` then `Done`), autofill `contentType`, and bounded widths on large screens.

## Search

- **Entry point:** `AppBarWithSearch` when primary; `SearchBar` (`rememberContainedSearchBarState()`, `containedColors(state)`, `SearchBarDefaults.InputField` backed by `TextFieldState`) below title for one view; search icon button when secondary.
- **Contained bar styling:** `surfaceContainerHigh` on `surface` (keep off `surfaceContainer` for contrast) with 24dp unfocused / 12dp focused margins and <= 720dp max width. Leading nav icon or non-functional search icon; at most two trailing icons (voice, avatar, overflow); domain-specific hint ("Search your messages").
- **Results:** group with leading icons, category labels, avatars, filter chips, and gaps. Use `ExpandedFullScreenContainedSearchBar` on compact and `ExpandedDockedSearchBarWithGap` on medium+, keeping query visible, labeling "Results" with a screen-reader live region, and resetting on Back.
