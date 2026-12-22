# Composition Examples and Shipped Patterns

Reference patterns and a four-screen emphasis walkthrough for calibrating **emphasis budget** after picking a direction.

## Patterns from shipped Expressive apps

- **Metric card:** small label over a huge emphasized number in a tinted container.
- **Editorial header:** Display or custom-width title dominating the top of a screen or sitting over a full-bleed photo.
- **Shape-masked media:** album art, avatars, and badges clipped to `MaterialShapes` (`Cookie`, `Flower`, `Sunny`, `Clover`).
- **Pill hero control:** full-width pill primary action beside smaller round secondary buttons (Play with skip; Pause with Stop and Restart).
- **Split action pair:** two large half-width contrasting pills (Snooze and Stop) or wide pill beside round button.
- **Floating pill toolbar:** bottom page actions or local navigation (tonal pill on selected nav item).
- **Segmented settings:** grouped segmented list items with leading icons in tonal circles and check/close `Switch(thumbContent = ...)`.
- **Wavy progress:** linear wavy for playback/goals, circular wavy for countdowns.

## Worked example: Aura breathing app

Google's case study allocates **emphasis budget** by goal rank across four screens:

| Screen | Rank | Emphasis |
| --- | --- | --- |
| Home | Primary: start a session | Extra-large "Start breathing" button in dark `primary` on soft surface, low on screen. Settings grouped as list items in `secondary`. Daily message in a soft container, least emphasis. |
| Session | Hero moment | Screen-filling `MaterialShapes.Flower` and `Sunny` grow/shrink on spring motion; vibrant yellow on inhale; huge countdown numerals against small labels; small pause/stop at bottom; navigation bar hidden. |
| Report | Secondary | Fewer tactics to reduce load: metrics in uniform flower shapes, emphasized numbers, medium Finish button. |
| Progress | Tertiary | Subtle: key data in `primary`, completed days as small secondary shapes, scannable numbers that do not dominate. |
