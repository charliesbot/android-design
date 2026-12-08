---
name: android-design-explore
description: >
  Explore Android app ideas as live Compose proposals before implementation, without changing app
  code. Use to brainstorm phone, foldable, tablet, desktop, or Wear OS app screens, mock up
  redesign alternatives, or compare and iterate on visual directions. Not for Wear tiles, watch
  faces, or widgets. Builds on android-design.
---

# Visual design exploration

Follow `android-design` for design judgment: 7 design questions, **emphasis budget**, **role pairs**, and **reveal, not stretch**. This skill owns the live exploration loop.

## Tooling

Run `android-design-preview` from the shell (`android-design-preview <command> --help` documents flags, exit codes, and JSON output). When it is not on `PATH`, run `sh <skill-dir>/scripts/android-design-preview`, where `<skill-dir>` is the folder containing this `SKILL.md`.

- Default previews (`start`, `check`, `tree`, `render`, `open`) run device-free in layoutlib without a device, `adb`, or emulator. Pass `open --live [--serial <id>] [--avd <name>]` only for opt-in live motion and touch on a visible device or emulator.
- If the bundled script is missing or `android-design-preview` exits `3`, stop, point the user to [references/setup.md](references/setup.md), and wait. Keep user sandbox config unchanged unless asked.

## 1. Brief

When an app exists, read its relevant screens, theme, assets, and any `DESIGN.md` and `design/*.explore.kt` first. Answer `android-design`'s seven design questions before writing code (include them in your reply when running the full exploration in one turn):

- Pick a domain-derived seed color from the brand or subject (a dish, an album, a trip).
- Name the three or more layered tactics for any hero moment.
- Keep app code and dependencies unchanged.
- Use representative, non-sensitive data and assets. Use image generation only for files inside `design/assets/`, keeping the Compose board as the rendered UI.
- For alternatives, place multiple `direction("...")` blocks inside one `.explore.kt` file so they compare side by side, each a distinct composition rather than a recoloring.

Done when all seven design questions, seed color, and hero tactics (if any) are decided.

## 2. Write

Work in the app's repository root or the folder the user names; write outside this skill's own repository.

- Keep board tokens on `designBoard(seed = ..., variant = ..., brandFont = ...)` (or `wearBoard(seed = ...)`). Read any existing `DESIGN.md` as a constraint without editing it until approval.
- Author `design/<slug>.explore.kt` (`design/<slug>-wear.explore.kt` for Wear OS using `wearBoard(...)`).
- Read [references/compose-signatures.md](references/compose-signatures.md) for phone, foldable, tablet, or desktop boards, or [references/compose-signatures-wear.md](references/compose-signatures-wear.md) for Wear OS boards.
- Follow the kit rules: tag the single primary CTA with `Modifier.testTag("ad:primary")`; keep **role pairs** strict; use `SymbolIcon(...)` and `designPainter("assets/...")`; author one adaptive screen (`listDetail`, `supportingPane`, or `BoxWithConstraints`) instead of duplicating per-breakpoint screens (aim for ~150 to 300 lines per direction).

Done when `design/<slug>.explore.kt` is written with all requested `direction(...)` blocks and kit rules applied.

## 3. Iterate and check

Every `check` compiles the board, writes PNGs on disk, and returns their paths in `images`, plus `boardUrl`, layout summaries, and findings (each with a fix `hint` and `reference` anchor in `android-design/references/`). Read a reference section when a finding points to it instead of pre-reading every reference file.

1. **First draft (full check):** run `android-design-preview check <file>` (unscoped) to check every direction, screen, overlay, and view (`compact` in light and dark plus `medium`, `expanded`, and `large` in light on phone; `watch` and `watch-large` on Wear).
2. **Targeted fixes (scoped loop):** batch related edits to the same view together, then run one bare `android-design-preview check <file> --direction <d> --view <v> [--brightness light|dark]` (add `--screen <s>` when a direction has multiple screens). Keep each shell call to a single bare command without pipes, chaining, or view loops. Scoped checks always return a 1x PNG path whether findings pass or fail. Call `android-design-preview tree <file> --direction <d> --view <v> [--brightness light|dark]` only when a finding needs exact bounds or `file:line`.
3. **Inspect the PNG before claiming a fix:** after any visual change, open the returned 1x PNG path for the changed view with your file-reading tool to verify hierarchy, icon fit, asset legibility, and spacing balance.
4. **Final gate (full check):** run unscoped `android-design-preview check <file>` once more, verify adaptation in `layout` summaries (`expanded`/`large` reveal what your adaptation answer promised), check `colors` for one strong fill, and open the returned `compact` and `large` (`watch` and `watch-large` on Wear) PNGs.
5. **Fix cap:** after the initial draft check, allow at most two additional full-check fix rounds (and keep scoped checks to at most 2 per finding cluster). Report any unresolved findings instead of looping.

Done when unscoped `check` has zero unresolved error findings (or two fix rounds are exhausted with remaining errors listed), `layout` summaries confirm promised adaptation, `colors` show one strong fill, and the final `compact` and `large` (or `watch` and `watch-large`) PNGs have been opened and visually inspected.

## 4. Show

Run `android-design-preview open <file>` on interactive runs (or share `boardUrl` from `check`). In your reply:

- State in one line what the exploration covers and name the tactics layered for hero moments.
- Report any remaining unresolved findings.
- Share the absolute `.explore.kt` path and clickable `boardUrl`, and state `"visual quality checked from layout metrics and native-resolution renders"`.

Stop here for this turn and wait for the user's reply. On revision requests read [references/revise.md](references/revise.md); on approval, porting, or deletion read [references/approve.md](references/approve.md).
