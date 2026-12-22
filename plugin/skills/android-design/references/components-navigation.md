# Navigation, Chrome, and Toolbar Rules

For production Kotlin snippets, read [component-snippets.md](component-snippets.md).

## App bars

- `MediumFlexibleTopAppBar` and `LargeFlexibleTopAppBar` (`subtitle`, `titleHorizontalAlignment`; `TopAppBarDefaults` `exitUntilCollapsedScrollBehavior`, `pinnedScrollBehavior`, `enterAlwaysScrollBehavior` with `isScrollingContentAtStart` for custom scrollables) emphasize the headline and compress to small on scroll; use small for dense layouts or scrolled pages.
- Title (start-aligned or centered, wrapping up to two lines only in flexible bars) plus 1 essential action (at most 2) that alters or exits the page (Send, Save, Edit). Boost the key action with one filled or tonal (optionally wide) icon button, keeping filled icons and moving extra actions to a toolbar.
- Keep corners straight and height at or above default; fill with contrasting color on scroll or float filled icon buttons over content.

## Toolbars

Decide the toolbar's job by what its controls do:

- **Actions for the current page** (open something or act on the page: lyrics, queue, share, edit): fill with icon buttons for an even hierarchy, naming each with a plain tooltip and content description. Controls that show/hide a panel use toggle icon buttons so the open one shows selected state.
- **Local navigation** (swapping body content in place between related subsequent pages such as Favorites, Saved, Library): use labeled items with exactly one selected tonal pill, separate from any navigation bar.

Rules for both (`HorizontalFloatingToolbar`, `VerticalFloatingToolbar`, `FlexibleBottomAppBar`):

- Slots hold icon buttons, buttons, text fields, images, or custom controls, keeping one control design per toolbar. Ensure each labeled button reads as its own control rather than merging with the toolbar's fill.
- Emphasize one action at most: a filled icon button, contrasting color role, wide icon button, or paired `FloatingToolbarDefaults.VibrantFloatingActionButton` / `StandardFloatingActionButton` (choose either a bold button or a FAB, not both).
- Standard colors (`standardFloatingToolbarColors()`) focus attention on content; vibrant (`vibrantFloatingToolbarColors()`, `primaryContainer`) emphasizes controls or signals editing mode. Selected toggles use toggle tonal style (`secondaryContainer` in standard, `surfaceContainer` in vibrant).
- **Floating placement and sizing:** horizontal on phones sized to its content with an overflow menu for extras, offset at least `FloatingToolbarDefaults.ScreenOffset` (16dp compact, 24dp vertical) from edges, with rounded or pill-shaped icon buttons. Use vertical mainly on larger windows opposite the navigation rail (on compact only for simple screens with few controls). Keep one toolbar per compact window; may pair with a regular FAB (keep extended FAB and FAB menu separate).
- **Floating scroll behavior:** attach `exitAlwaysScrollBehavior(FloatingToolbarExitDirection.Bottom)` + `Modifier.floatingToolbarVerticalNestedScroll(...)`, choosing one behavior: stay, slide off, or collapse to one key action.
- **Docked:** `FlexibleBottomAppBar`, full width with straight corners at the bottom for persistent global actions across pages (replaces bottom app bar); keep it off screens that have a bottom navigation bar (use a floating toolbar or promote navigation to a rail).

## Navigation bar and rail

For which component each breakpoint uses (`ShortNavigationBar`, `WideNavigationRail`, `NavigationSuiteScaffold`), read [layout.md#navigation-by-size](layout.md#navigation-by-size).

- **Bar:** 3 to 5 top destinations (use tabs for fewer than 3; omit on desktop). Always show 1 to 2 word single-line labels, fixed positions, filled icon for active; keep FAB above the bar; use direct taps between destinations and scroll to top on reselect.
- **Rail:** 3 to 7 destinations at the leading edge outside panes (`WideNavigationRail` / `ModalWideNavigationRail`).

## Tabs

- `PrimaryTabRow` (under app bar) and `SecondaryTabRow` (inside content) organize peer content at the same hierarchy level (use a stepper/flow for sequential steps).
- Keep at most 4 fixed tabs, switching to scrollable tabs (52dp first-tab offset) for long or numerous labels; place icons on all tabs or none. Attached tabs move with their app bar; keep page content non-swipeable when horizontal scrolling would fight tab swipes.
