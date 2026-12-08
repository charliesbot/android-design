# Navigation, Chrome, and Container Rules

Usage rules from Material 3 (`androidx.compose.material3` 1.5.0 stable) for app bars, toolbars, navigation bars/rails, tabs, and container interaction states. For production Kotlin snippets, read [references/component-snippets.md](component-snippets.md); for explorations, read `compose-signatures.md`.

## States on containers

- Containers stay non-interactive so actionable children own hover and press states: keep `clickable` off app bars, dialogs, menus, sheets, navigation bars, and tabs as a whole.
- Disabled state applies to buttons, cards, checkboxes, chips, list items, radios, switches, and text fields. App bars, dialogs, menus, sheets, navigation, tabs, and FABs hide unavailable items rather than disabling.

## App bars

- `MediumFlexibleTopAppBar` and `LargeFlexibleTopAppBar` (`subtitle`, `titleHorizontalAlignment`; `TopAppBarDefaults.exitUntilCollapsedScrollBehavior()`, `pinnedScrollBehavior(scrollableState)`, `enterAlwaysScrollBehavior(scrollableState)` with `isScrollingContentAtStart` for custom scrollables) emphasize the headline and compress to small on scroll; use small for dense layouts or scrolled pages.
- Title (start-aligned or centered, wrapping up to two lines only in flexible bars) plus 1 essential action (at most 2) that alters or exits the page (Send, Save, Edit). Boost the key action with one filled or tonal (optionally wide) icon button, keeping filled icons and moving extra actions to a toolbar. Keep corners straight and height at or above default; fill with contrasting color on scroll or float filled icon buttons over content.

## Toolbars

Decide the toolbar's job by what its controls do:

- **Actions for the current page** (open something or act on the page: lyrics, queue, share, edit): fill with icon buttons for an even hierarchy, naming each with a plain tooltip and content description. Controls that show/hide a panel use toggle icon buttons so the open one shows selected state.
- **Local navigation** (swapping body content in place between related subsequent pages such as Favorites, Saved, Library): use labeled items with exactly one selected tonal pill, separate from any navigation bar.

Rules for both (`HorizontalFloatingToolbar`, `VerticalFloatingToolbar`, `FlexibleBottomAppBar`):

- Slots hold icon buttons, buttons, text fields, images, or custom controls, keeping one control design per toolbar. Ensure each labeled button reads as its own control rather than merging with the toolbar's fill.
- Emphasize one action at most (filled icon button, contrasting color role, wide icon button, or paired `FloatingToolbarDefaults.VibrantFloatingActionButton` / `StandardFloatingActionButton`; choose either a bold button or a FAB, not both).
- Standard colors (`standardFloatingToolbarColors()`) focus attention on content; vibrant (`vibrantFloatingToolbarColors()`, `primaryContainer`) emphasizes controls or signals editing mode. Selected toggles use toggle tonal style (`secondaryContainer` in standard, `surfaceContainer` in vibrant).
- **Floating:** horizontal on phones sized to its content with an overflow menu for extras, at least `FloatingToolbarDefaults.ScreenOffset` (16dp compact, 24dp vertical) from edges, keeping icon buttons rounded or pill-shaped rather than square filled. Vertical mainly on larger windows opposite the navigation rail (on compact only for simple screens with few controls). One toolbar per compact window; may pair with a regular FAB (leave extended FAB and FAB menu off). On scroll (`exitAlwaysScrollBehavior(FloatingToolbarExitDirection.Bottom)` + `Modifier.floatingToolbarVerticalNestedScroll(...)`), choose one behavior: stay, slide off, or collapse to one key action.
- **Docked:** `FlexibleBottomAppBar`, full width with straight corners at the bottom for persistent global actions across pages (replaces bottom app bar).

## Navigation bar and rail

For which component each breakpoint uses (`ShortNavigationBar`, `WideNavigationRail`, `NavigationSuiteScaffold`), read [references/layout.md#navigation-by-size](layout.md#navigation-by-size).

- **Bar:** 3 to 5 top destinations on compact/small tablets (use tabs for fewer than 3; omit on desktop). Always show 1 to 2 word single-line labels, fixed positions, filled icon for active; keep FAB above the bar; use direct taps between destinations and scroll to top on reselect.
- **Rail:** `WideNavigationRail(state = rememberWideNavigationRailState())`, `WideNavigationRailItem(railExpanded = ...)`, `ModalWideNavigationRail` for 3 to 7 destinations on medium+ windows, leading edge outside panes (expanded rail replaces the deprecated navigation drawer). Keep one navigation component per screen.

## Tabs

- `PrimaryTabRow` (under app bar) and `SecondaryTabRow` (inside content) organize peer content at the same hierarchy level (use a stepper/flow for sequential steps). Keep at most 4 fixed tabs, switching to scrollable tabs (52dp first-tab offset) for long or numerous labels; place icons on all tabs or none. Attached tabs move with their app bar; keep page content non-swipeable when horizontal scrolling would fight tab swipes.
