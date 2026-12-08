# Desktop Windows, Input, and Foldable Postures

Read when adapting for foldable postures, landscape phones, or desktop mouse, keyboard, and windowing behavior.

## Postures and landscape

- Landscape phones (medium width, compact height): one pane with a rail or horizontal navigation bar items.
- Tabletop (half-folded): content on top half, large controls on bottom (video, calls). Keep text, controls, dialogs, and pop-up menus clear of the hinge and widen the hinge gutter.
- Book posture (vertical fold): split reading content left and right.
- Cover screens: hero art background, one big anchor control, optional rail.

## Desktop windows and input

"More screen, more done": denser, not bigger. Treat touch, mouse, and keyboard as equal inputs.

- **Scale:** step type up one or two sizes for viewing distance; keep copy around 60 characters; reveal more with progressive disclosure. Use faster motion for small nearby changes and simpler/slower motion for large movements.
- **Single pane and sheets:** cap and center single-pane desktop content width. Replace bottom sheets on desktop with right-click context menus, scrimless side sheets (tools/config), or dialogs (modal decisions); detach any remaining bottom sheet from the bottom edge.
- **Pointer:** every primary journey works with left click alone; right-click opens context menus. Show hover state, tooltips, selection checkboxes, and carousel prev/next buttons (plus persistent "Show all") on hover without relying on hover alone. Show appropriate cursor icons (including prohibitive over invalid drop targets), translucent drag feedback, and a single-click upload alternative. Tighter secondary hover targets are acceptable for precise pointers.
- **Keyboard:** Tab follows reading order, arrows move inside components, Escape closes temporary UI (clearing search, deselecting, or canceling edits), initial focus lands on the key element, and focus remains visible. Standard shortcuts: Enter sends, Space toggles media playback, Ctrl/Cmd + click, Shift + click, Ctrl/Cmd + A, Ctrl/Cmd + R (with a refresh button), Ctrl/Cmd + scroll (pan-first zoom; plain scroll on zoom-first maps) plus `+`/`-` buttons; list shortcuts in the Keyboard Shortcuts Helper.
- **States and windows:** custom interactive elements need visible hover and focus states with accessible contrast; show scrollbars during mouse/trackpad scroll. Support multi-window instances, cross-app drag and drop, PiP for playback, and custom header-bar nav/search where helpful.

| App type | Large-window pattern |
| --- | --- |
| Media | Details and related items beside the player; browse while playing; tabletop viewing; PiP |
| Reading | Two-page spread on foldables; comfortable line length; collapsible notes pane |
| Shopping | Filters in a supporting pane; product detail beside the list |
| Social and chat | List-detail conversations; comments in a supporting pane; Enter sends |
| Creative tools | Movable palettes; context menus; stylus hover, tilt, and pressure |
