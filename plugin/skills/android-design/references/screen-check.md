# Screen Check

Run these gates when building, fixing, porting, or reviewing Jetpack Compose screens.

## Visual gate

Judge the rendered screen, not the code:

- **Builds, fixes, or porting:** render via the available Compose preview tool (such as `android preview`, `compose-preview`, or `compose-ui-builder` for UI Builder outputs) across light and dark themes plus compact and larger windows on phone/tablet/desktop, or `<225dp` and `225dp+` round screens on Wear OS (plus the alternate emphasis/layout state on stateful screens; targeted edits may scope to affected states, themes, or sizes).
- **Read-only reviews:** evaluate `Code gate` on supplied code without preview rendering, and `Visual gate` on supplied screenshots or previews; report issues instead of editing.
- **Preview unavailable or failing (builds, fixes, or porting):** report `"visual quality unverified"` and state what failed so the user can configure preview rendering instead of guessing from code.

Verify every item:

- Does the eye land on the primary goal immediately?
- Does color honor the **accent budget** and reinforce hierarchy?
- Are supporting actions easy to find, clearly tappable, and properly grouped?
- Does it hold up with real content lengths, light and dark themes plus compact and larger windows on phone/tablet/desktop, or dark-only `<225dp` and `225dp+` round screens on Wear (**reveal, not stretch**)?
- Do primary hierarchy and readability hold up without relying on decorative shapes, blur, or motion?
- Is it still a **template**? A screen resembling the Material component catalog is incomplete.

## Code gate

Verify every applicable item when source code is supplied:

**Universal:**
- [ ] **Role pairs** and **accent budget** honored in screen code.
- [ ] Custom animations use `MaterialTheme.motionScheme` instead of `tween()`.
- [ ] All rules in [SKILL.md#universal-accessibility-and-compose-semantics](../SKILL.md#universal-accessibility-and-compose-semantics) hold (semantics, lifted row toggles, composition-based show/hide, `hideFromAccessibility()`, and `Canvas` semantics).

**Phone, foldable, tablet, and desktop:**
- [ ] `MaterialExpressiveTheme` ([production-setup.md#theme](production-setup.md#theme)) with chosen color source and the typeface standard ([SKILL.md#typography](../SKILL.md#typography)), supporting light and dark themes.
- [ ] Components from the Compose column of [SKILL.md#components](../SKILL.md#components); text fields and `SearchBarDefaults.InputField` use `TextFieldState`, passwords use `SecureTextField` / `OutlinedSecureTextField`, and any `Modifier.blur` follows [blur.md](blur.md) contrast fallback.
- [ ] Window adaptation honors **reveal, not stretch** (capping single-pane content widths per [layout.md#grids-and-max-widths](layout.md#grids-and-max-widths)) and draws edge-to-edge.

**Wear OS:**
- [ ] `WearAppTheme` / Wear `MaterialTheme` + `MotionScheme.expressive()` ([production-setup.md#wear-os-theme](production-setup.md#wear-os-theme)), Roboto Flex ([wear-os.md#typography](wear-os.md#typography)), and Wear M3 components ([wear-os.md](wear-os.md)).
- [ ] `AppScaffold` + `ScreenScaffold` with pure black background, percentage round margins, and larger round screens (225dp+) adding value without clipping ([wear-os.md#layout](wear-os.md#layout)).

## Fix loop (build, fix, or porting tasks)

Fix every failing visual and code check, then re-capture (including alternate states on stateful screens). Stop after two fix rounds and report what remains.

Done when:
- **Builds, fixes, or porting:** every applicable code gate and visual gate passes, including alternate emphasis/layout states on stateful screens (or two fix rounds are exhausted with remaining failures listed, or preview failure is reported as `"visual quality unverified"` while every applicable code gate passes).
- **Read-only reviews:** every applicable gate (code gates when code is supplied; visual gates on screenshots/previews) has been evaluated against the supplied artifacts and every failing item is reported.
