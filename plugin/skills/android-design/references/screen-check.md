# Direct Build Screen Check

Run these gates when building, fixing, or reviewing production Jetpack Compose screens (explorations use `android-design-explore`'s Check loop instead).

## Visual gate

Judge the rendered screen, not the code. Render via `compose-preview` (or `compose-ui-builder` for UI Builder outputs). If rendering is unavailable or fails, report `"visual quality unverified"` and tell the user how to configure `compose-preview` instead of guessing from code. Verify every item:

- Does the eye land on the primary goal immediately?
- Does every expressive choice serve the direction?
- Does color reinforce hierarchy and atmosphere, with accents only on elements that have a job?
- Are supporting actions easy to find and clearly tappable (with text-only buttons kept inside a clear action group such as a dialog, card, or snackbar)?
- Does it hold up with real content lengths and a smaller window?
- Would it remain clear with expressive flourishes removed?
- Is it still a template? A screen resembling the Material component catalog is incomplete.

Fix the largest mismatch and re-capture; for stateful screens, also capture the alternate state that changes emphasis or layout. Stop after two fix rounds and report what remains.

## Code gate

Every item checked (for Wear OS screens, apply [references/wear-os.md](wear-os.md) overrides for theme, Roboto Flex, and Wear components):

- [ ] `MaterialExpressiveTheme` with chosen color source, Google Sans Flex for plain text, and at most one bundled brand face on Display, Headline, and `titleLarge`.
- [ ] Components from the right column of `SKILL.md` [Components](../SKILL.md#components).
- [ ] **Role pairs** only: zero raw hex colors, zero `.copy(alpha = ...)`.
- [ ] Custom animations use `MaterialTheme.motionScheme` instead of `tween()`.
- [ ] Text fields use `TextFieldState` (`rememberTextFieldState()`) with `SecureTextField` / `OutlinedSecureTextField` for passwords, and search bars back `SearchBarDefaults.InputField` with `TextFieldState`.
- [ ] Show/hide uses `AnimatedVisibility`, `AnimatedContent`, or conditional composition (never `alpha = 0f` alone); text over blurred images sits on a scrim, gradient, or solid/tonal surface.
- [ ] Platform semantics match `SKILL.md` Android conventions; content draws edge-to-edge.
