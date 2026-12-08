# Buttons, Inputs, and Search Rules

Usage rules from Material 3 (`androidx.compose.material3` 1.5.0 stable) for buttons, icon buttons, groups, FABs, chips, selection controls, sliders, text fields, and search. For production Kotlin snippets, read [references/component-snippets.md](component-snippets.md); for explorations, read `compose-signatures.md`.

## Choosing emphasis across buttons

- Keep one prominent primary button per screen, limiting any single arrangement to three buttons at most (move secondary actions to an overflow menu or icon buttons). Emphasis order: FAB, filled, tonal, elevated, outlined, text; icon buttons: filled, tonal, outlined, standard.
- **Variants:** filled for final/unblocking actions (Save, Confirm; one per screen); tonal for supporting actions that need weight beyond an outline (Next); outlined for medium emphasis or backing out; text for lowest-priority actions inside cards, dialogs, and snackbars; elevated only to separate from a patterned background. Step pairs down (filled beside text or outlined; outlined beside text) and place side by side when space allows.
- **Labels and sizing:** 1 to 3 words, sentence case, icon leading, single line without truncation. Give the container enough room or step down across breakpoints (`ButtonDefaults.ExtraSmallContainerHeight` 32dp, `MinHeight` 40dp, `MediumContainerHeight` 56dp, `LargeContainerHeight` 96dp, `ExtraLargeContainerHeight` 136dp); pair `Button(shapes = ButtonDefaults.shapesFor(h), contentPadding = ButtonDefaults.contentPaddingFor(h))` with `iconSizeFor(h)` and `textStyleFor(h)`. Keep buttons compact rather than stretching into long flat bars on large screens.
- **Toggle buttons:** for binary selections (Save, Favorite) via `ToggleButton`, `ElevatedToggleButton`, `FilledTonalToggleButton`, or `OutlinedToggleButton` (`ToggleButtonSize`, `ToggleButtonDefaults.shapesFor(...)`, and each variant's `*ToggleButtonDefaults.colors(...)`). Outlined icon when off, filled when on, plus shape morphing.

## Icon buttons

- Use for common actions with clear system icons; group dense sets inside a toolbar or button group. Keep equally important buttons the same size, using size (extraSmall to extraLarge) and width (`IconButtonDefaults.IconButtonWidthOption.Narrow`, `Uniform`, `Wide`, via `Modifier.size(IconButtonDefaults.smallContainerSize(...))`) for hierarchy.
- `IconButton(shapes = IconButtonDefaults.shapes())` and filled/tonal/outlined variants: filled sparingly for a key action, tonal beside a filled action, outlined for medium emphasis, standard for low emphasis or colorful surfaces. Use small on app bars; reserve medium and up for hero controls.
- Use `IconToggleButton(checked, onCheckedChange, shapes = IconButtonDefaults.toggleableShapes())` (and filled/tonal/outlined variants with `iconToggleButtonColors(...)` / `filledIconToggleButtonColors(...)`) only for binary states (use standard `IconButton` for overflow), swapping to a filled icon when checked.

## Button groups and split button

- **Standard group:** `ButtonGroup(overflowIndicator = { ButtonGroupDefaults.OverflowIndicator(it) })` with `clickableItem`, `toggleableItem`, `customItem`, and `Modifier.animateWidth(interactionSource)`. Keep same size and shape by default (mixed sizes only in hero moments; different shape only for selection/meaning). Use filled, tonal, outlined, or elevated buttons so items keep container treatment.
- **Connected group:** `Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween))` of `ToggleButton`s using `ButtonGroupDefaults.connectedLeadingButtonShapes()`, `connectedMiddleButtonShapes()`, and `connectedTrailingButtonShapes()` to select options, switch views, or sort. Require every item to be toggleable, use one color style per group, and keep on a single line without wrapping.
- **Split button:** `SplitButtonLayout` with `SplitButtonDefaults.LeadingButton` and `TrailingButton(checked, onCheckedChange)` (plus tonal, outlined, elevated variants). Keep labels to 1 to 2 words, menu aligned 4dp below trailing half with the menu icon.

## FAB, extended FAB, FAB menu

- One per screen for the top constructive action (create, share, start); hide when unavailable. Stay put on scroll; bottom half on compact/medium (above any nav bar), in the rail on expanded. Medium is default on phones, large on tablets.
- **Extended FAB:** `SmallExtendedFloatingActionButton`, `MediumExtendedFloatingActionButton`, `LargeExtendedFloatingActionButton` for long scrolling screens where a label helps (keep in the bottom region, off cards and toolbars); collapse to a FAB on scroll down.
- **FAB menu:** `FloatingActionButtonMenu`, `FloatingActionButtonMenuItem`, and `ToggleFloatingActionButton` with `Modifier.animateIcon({ checkedProgress })` for 2 to 6 closely related actions from a regular FAB (keep separate from floating toolbars and navigation rails).

## Chips

- `FilterChip(shapes = FilterChipDefaults.shapes())`, `ElevatedFilterChip`, `InputChip(shapes = InputChipDefaults.shapes())` (`contentPadding`, `horizontalArrangement`) represent forking paths (reserve buttons for Save/Cancel, and use groups of 2+ options). Assist starts with a verb, filter names inclusions, input holds user entries, suggestion holds recommendations. Keep all chip sets on a page consistently single- or multi-select, non-elevated, with labels <= 20 chars wrapping or scrolling in one row.

## Selection controls, sliders, text fields

- **Selection:** checkboxes for multi-select lists; vertical radio buttons for 1 of 5 or fewer (one always selected); switches for immediate standalone settings (use a connected button group for opposing view modes).
- **Sliders:** `Slider(state = remember { SliderState(value, steps, trackRange = 0f..1f) }, onValueChange = { ... })`, `VerticalSlider`, and `RangeSlider(state = rememberRangeSliderState(startValue, endValue), onValueChange = { ... })` take effect immediately and show the full range (stateless `value =` overloads are deprecated in `1.5.0`; `trackRange` replaces `valueRange`, `startValue`/`endValue` replace `activeRangeStart`/`activeRangeEnd`). Put custom tracks (wavy seek bar, inset icons) in the `track = { ... }` slot; keep sliders at standard height, reserving huge prominent sliders for hero moments.
- **Text fields:** build on `TextFieldState` (`rememberTextFieldState()`) with `InputTransformation` / `OutputTransformation` (`BasicTextField` value overloads and `VisualTransformation` are deprecated from Compose 1.13). Expressive styling: `TextFieldDefaults.roundedShape` + `TextFieldDefaults.tonalColors()`; outlined adds `labelPosition = TextFieldLabelPosition.Inside()` (`OutlinedTextFieldDefaults`). Passwords use `SecureTextField` / `OutlinedSecureTextField`. Keep one field variant (filled or outlined) per form, visible non-truncating labels, error text replacing supporting text, `keyboardOptions` (`ImeAction.Next` then `Done`), autofill `contentType`, and bounded widths on large screens.

## Search

- Entry point by prominence: `AppBarWithSearch` (`@ExperimentalMaterial3Api`) when primary, `SearchBar` (`rememberContainedSearchBarState()`, `SearchBarDefaults.containedColors(state)`, `SearchBarDefaults.InputField(textFieldState = rememberTextFieldState(), searchBarState = state)`) below title for one view, search icon button when secondary.
- Contained style uses `surfaceContainerHigh` on `surface` (for contrast, keep off `surfaceContainer`) with 24dp unfocused / 12dp focused margins and <= 720dp max width. Leading nav icon or non-functional search icon; at most two trailing icons (voice, avatar, overflow); domain-specific hint ("Search your messages").
- Group results with leading icons, category labels, avatars, filter chips, and gaps. Use `ExpandedFullScreenContainedSearchBar` on compact and `ExpandedDockedSearchBarWithGap` on medium+, keeping query visible, labeling "Results" with a screen-reader live region, and resetting on Back.
