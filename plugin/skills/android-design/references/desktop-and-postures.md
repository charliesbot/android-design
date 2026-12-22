# Desktop Windows, Input, and Foldable Postures

## Postures and landscape

- Landscape phones (compact height, [layout.md#breakpoints](layout.md#breakpoints)): pair the single pane with a rail or horizontal navigation bar items.
- Tabletop (half-folded): content on top half, large controls on bottom (video, calls). Keep text, controls, dialogs, and pop-up menus clear of the hinge and widen the hinge gutter.
- Book posture (vertical fold): split reading content left and right.
- Cover screens: hero art background, one big anchor control, optional rail.

## Desktop windows and input

- **Scale:** step type up one or two sizes for viewing distance; keep copy around 60 characters; reveal more with progressive disclosure.
- **Single pane and sheets:** cap and center single-pane desktop content width. Replace bottom sheets on desktop with right-click context menus, scrimless side sheets (tools/config), or dialogs (modal decisions); detach any remaining bottom sheet from the bottom edge.
- **Pointer and hover:** show hover state, tooltips, selection checkboxes, and carousel prev/next buttons (plus persistent "Show all") on hover while keeping touch/keyboard paths working; tighter secondary hover targets fit precise pointers.
- **Menus, cursors, and drag:** right-click opens context menus; show appropriate cursor icons (including prohibitive over invalid drop targets), translucent drag feedback, and a single-click upload alternative.
- **Keyboard focus:** Tab follows reading order, arrows move inside components, Escape closes temporary UI (clearing search, deselecting, or canceling edits), initial focus lands on the key element, and focus remains visible.
- **Keyboard shortcuts:** Enter sends, Space toggles media playback, Ctrl/Cmd + click, Shift + click, Ctrl/Cmd + R (with a refresh button), Ctrl/Cmd + scroll (pan-first zoom; plain scroll on zoom-first maps) plus `+`/`-` buttons; list shortcuts in the Keyboard Shortcuts Helper.
- **States and windows:** give custom interactive elements visible hover and focus states with accessible contrast; show scrollbars during mouse/trackpad scroll. Support multi-window instances, cross-app drag and drop, PiP for playback, and custom header-bar nav/search where helpful.
