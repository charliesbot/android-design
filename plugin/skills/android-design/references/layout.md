# Layout

Adaptive layout for phones, foldables, tablets, and desktop windows. For Compose adaptive APIs in depth (MediaQuery, Grid, FlexBox, Navigation 3 scenes), also load `adaptive` and `navigation-3` (if installed).

## Breakpoints

**Height counts too.** A window under 480dp tall (a phone or open flippable in landscape) is compact height and keeps one pane even at medium width. Read window size classes with `currentWindowAdaptiveInfoV2()` (the older `currentWindowAdaptiveInfo()` requires `supportLargeAndXLargeWidth = true` for large/extra large).

| Breakpoint | Width | Panes | Margins |
| --- | --- | --- | --- |
| Compact | under 600dp | 1 | 16dp |
| Medium | 600 to 839dp | 1 recommended; 2 only for low-density content, 50/50 | 24dp, 24dp spacer |
| Expanded | 840 to 1199dp | 2 recommended | 24dp, 24dp spacer |
| Large | 1200 to 1599dp | 2 recommended | 24dp, 24dp spacer |
| Extra large | 1600dp+ | 2 (3 with a side sheet) | 24dp, 24dp spacer |

Moving up a breakpoint, answer **Reveal, Divide, Resize, Reposition, Swap** (reflowing controls and revealing content on control-based layouts like media players):

1. **Reveal:** what hidden UI can appear (expanded rail, second pane, more list detail)?
2. **Divide:** one pane or two?
3. **Resize:** cards, feeds, and lists (see [Grids and max widths](#grids-and-max-widths) for line-length and container width caps).
4. **Reposition:** move actions from the bottom to the leading edge, add negative space, and keep controls reachable (below the top 25% of a landscape tablet).
5. **Swap:** nav bar to rail, bottom sheet to menu or side sheet, full-screen dialog to basic dialog, FAB to extended FAB. Only swap functionally equivalent components.

**Use the height of a tall window** (medium portrait, such as an open foldable or upright tablet):

- Keep one pane by default on tall medium windows and grow the compact vertical order into the height: enlarge hero art or cards, show more list rows, and place supporting content (up next, details) below the primary content.
- Keep the primary action visible with the strongest emphasis; scale imagery down so the primary action stays on screen.
- Constrain aspect-ratio imagery and balance empty space evenly around it instead of leaving a single empty block below, capping block widths per [Grids and max widths](#grids-and-max-widths).

## Scaffold

- **Bars** frame the page (top app bar, bottom navigation bar) next to system safety regions (handle insets; see `edge-to-edge` if installed).
- **Rails** surround panes: on compact screens the bottom rail region above the nav bar holds toolbars, chat inputs, and FABs; on large screens the leading rail holds navigation and the trailing rail holds page controls (a vertical floating toolbar).
- **Panes fill the window:** 1 to 3 panes, at least one flexible; fixed panes are 360dp (expanded) or 412dp (large and up), with the split spacer visually centered even when a rail is present. In Compose, lay panes in `Row(Modifier.fillMaxSize())` with `Modifier.weight(...)` or fixed width and `Modifier.fillMaxHeight()`, scrolling lists inside their own pane (`LazyColumn`/`LazyRow`) and scaling hero art with the pane.
- **Reveal, not stretch inside panes:** panes fill height, while cards, text fields, buttons, tabs, and single-pane containers keep content height and capped widths ([Grids and max widths](#grids-and-max-widths)). On expanded widths and up, give a list pane a fixed width beside a flexible detail pane; an unselected detail pane shows an empty state.
- Panes display **co-planar** (side by side), **floating** (dialog), or **docked** (bottom sheet), and adapt by showing/hiding, levitating, or reflowing. Blend panes into the background or distinguish the primary pane with surface roles (`surfaceBright` active pane beside a `surfaceDim` rail).
- **Keep context and pinned controls:** small menus and edit modals stay compact rather than filling large windows, with context menus anchored near the selected item. Pin critical actions and inputs (FAB, message field) so they stay visible on scroll; non-scrolling portrait content stays non-scrolling in landscape.

## Canonical layouts

- **Feed:** card grid; one column on compact, more columns as width grows, with lead items spanning columns for hierarchy.
- **List-detail:** one pane on compact, two from expanded. Show selection state only in two-pane mode and back button only in single-pane mode; show a detail placeholder when nothing is selected. Navigation 3: `ListDetailSceneStrategy` with `ListDetailScene.ListPane` and `ListDetailScene.DetailPane`.
- **Supporting pane:** primary content about two-thirds; supporting content sits below on compact/medium (or in a compact bottom sheet) and beside it at fixed pane width on expanded and up. Use `SupportingPaneSceneStrategy` instead of hand-splitting percentages, and reserve it for secondary content tied to the primary view (use list-detail for parent-child).
- **Pane-count transitions:** returning to one pane restores the view last active. Preserve read/unread state, entered text, playback, and scroll position across rotation, fold, and resize; measure window size classes at runtime rather than caching or hardcoding dimensions.

## Navigation by size

- **Compact:** `ShortNavigationBar` with `NavigationItemIconPosition.Top` (or `ModalWideNavigationRail` when more than five destinations are needed).
- **Medium:** `ShortNavigationBar` with `NavigationItemIconPosition.Start` for two-pane layouts, or a collapsed `WideNavigationRail` for one pane.
- **Expanded and up:** `WideNavigationRail` (collapsed or expanded, replacing the navigation drawer).
- **Adaptive switcher:** `NavigationSuiteScaffold` (use the `navigationItems` + `NavigationSuiteItem` overload, replacing `navigationSuiteItems`) switches automatically (bar on compact width/height or tabletop posture, rail otherwise). Always keep one navigation component per screen, and keep `FlexibleBottomAppBar` off screens with a bottom navigation bar (see [components-navigation.md#toolbars](components-navigation.md#toolbars)).

## Density and text

- Density is a user choice, staying uniform across breakpoints; keep menus, dialogs, and snackbars at standard density.
- Give containers enough width or line budget so wrapped text never clips or collapses to zero width.

## Grids and max widths

- **Max widths and main-axis spacing:** cap single-pane reading text, `Card`, and `ListItem` / form containers on foldable, tablet, and desktop windows with `Modifier.widthIn(max = 420.dp)` (keeping 40 to 60 characters per line), and give spaced `Row` / `Column` containers main-axis room (`fillMaxWidth` or `weight`) so arrangement spacing takes effect.
- Compact uses a 4-column grid. Pick hierarchical (editorial/detail), modular (equal items), or column (one-direction flow) grids by content.
- **Compose 1.13 layout primitives:** use `Grid` for 2D structure (give lazy-list tracks `GridTrackSize.MinMax(0.dp, 1.fr)`), and `FlexBox(config = { wrap(FlexWrap.Wrap); gap(8.dp) })` for small wrapping sets of chips or badges (`FlexBox` defaults to `NoWrap`).
- Image ratios: 16:9, 3:2, 4:3, 1:1, 3:4, 2:3; decide per breakpoint whether images keep ratio, switch ratio, or hold fixed height.

For foldable postures, landscape phones, and desktop pointer/keyboard interaction, read [desktop-and-postures.md](desktop-and-postures.md).
