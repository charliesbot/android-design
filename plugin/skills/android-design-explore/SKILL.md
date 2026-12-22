---
name: android-design-explore
description: >
  Explore Android app ideas as live Compose proposals in design/*.explore.kt before editing app
  code: brainstorm phone, foldable, tablet, desktop, or Wear OS app screens, mock up redesign
  alternatives, compare and iterate on visual directions, or revise, approve (DESIGN.md), delete,
  and port an approved .explore.kt exploration into app code. Wear tiles, watch faces, and widgets
  belong to other skills.
---

# Visual design exploration

This skill owns the live Compose exploration loop; keep app code, dependencies, and `DESIGN.md` unchanged until approval.

## Route

- **New exploration or direction alternatives:** load `android-design` (or read [../android-design/SKILL.md](../android-design/SKILL.md)) if not already in context, applying its Design questions and [Platform rules](../android-design/SKILL.md#platform-rules) (skip its Route), then complete Steps 1 to 4 below using [Tooling](#tooling).
- **Revise an existing exploration:** load `android-design` (or read [../android-design/SKILL.md](../android-design/SKILL.md)) if not already in context, applying its [Platform rules](../android-design/SKILL.md#platform-rules) only (skip its Route and Design questions), then use [Tooling](#tooling) and [Revise](#revise) below.
- **Approve or delete an exploration:** read [references/approve.md](references/approve.md) (skip the rest of this file).
- **Port an approved exploration into app code:** read [references/porting.md](references/porting.md) (skip the rest of this file).

## Tooling

Run `android-design-preview` from the shell (`android-design-preview <command> --help` documents flags, exit codes, and JSON output). When it is not on `PATH`, run `sh <skill-dir>/scripts/android-design-preview`, where `<skill-dir>` is the folder containing this `SKILL.md`.

- Default commands (`check`, `tree`, `selection`, `open`) run device-free in layoutlib without a device, `adb`, or emulator. Pass `open --live` only for opt-in live motion and touch on a visible device or emulator.
- If the bundled script is missing, `android-design-preview` exits `3`, or a sandbox blocks loopback/download/cache access, read [references/setup.md](references/setup.md) and jump to [Step 4](#4-show) (skipping `open`), delivering the matching setup steps with `"visual quality unverified"` and waiting for user confirmation before retrying. Keep user sandbox config unchanged unless asked.

## 1. Brief

When an app exists, read its relevant screens, theme, assets, any existing `DESIGN.md`, and existing `design/*.explore.kt` first. Decide all seven `android-design` design questions before writing code (keep `DESIGN.md`'s seed, plus `variant` and `brandFont` on `designBoard`, when present unless exploring a rebrand; otherwise pick a domain-derived seed color); for alternatives, commit to distinct compositions rather than recolorings.

Done when existing repo context (where present) is read, `android-design`'s Design questions Done gate is met, and the seed color plus distinct compositions (for alternatives) are chosen.

## 2. Write

- Read [references/compose-signatures.md](references/compose-signatures.md) for phone, foldable, tablet, or desktop boards, or [references/compose-signatures-wear.md](references/compose-signatures-wear.md) for Wear OS boards.
- Author `design/<slug>.explore.kt` (`design/<slug>-wear.explore.kt` for Wear OS), declaring exploratory tokens on `designBoard` / `wearBoard` and placing multiple `direction("...")` blocks inside one file so alternatives compare side by side.
- Use realistic domain copy and data. Use image generation only for files inside `design/assets/`, keeping the Compose board as the rendered UI.
- Tag the single primary CTA per screen, share adaptive composables across window sizes (aim for ~150 to 300 lines per direction), and satisfy `android-design`'s [Platform rules](../android-design/SKILL.md#platform-rules) (enforcing **role pairs** and [universal accessibility and Compose semantics](../android-design/SKILL.md#universal-accessibility-and-compose-semantics)).

Done when `design/<slug>.explore.kt` (or `design/<slug>-wear.explore.kt`) is written with all requested `direction(...)` blocks, primary CTA tagged, adaptive composables shared across window sizes, and `android-design` platform/semantics rules satisfied.

## 3. Iterate and check

Every `check` compiles the board and returns structured JSON (`renders[].check.{pass, errors, notes, layout}`, `images`, and finding `reference` anchors under `../android-design/references/`). Unscoped `check` writes native-resolution primary PNGs on pass (including notes-only runs) and up to 2 deduplicated failing PNGs when findings fail (none on compile failure); scoped `check` always writes PNGs for the requested target on pass or fail. Open a finding's reference anchor only when that finding fires.

- **Required PNGs:** per `designBoard` direction, `compact` (light) and `large` (light) from unscoped `check`, plus `compact` (dark) via one scoped `check <file> --direction <d> --view compact --brightness dark` on first drafts or after any color/dark-theme change; per `wearBoard` direction, `watch` and `watch-large` from unscoped `check`.
- **Budget:** up to 2 scoped fix rounds (max 2 scoped checks per round, compile fixes included; `compact` dark verification checks are exempt) before the final unscoped check. If that check surfaces a new error, allow 1 recovery edit and 1 final check (3 unscoped checks total), then stop and report what remains.

1. **Full check and initial inspection:**
   - Run `android-design-preview check <file>` (unscoped) across every direction, screen, overlay, and view.
   - If compile fails or `errors` / actionable `notes` (info findings flagging unintended body truncation, empty detail panes, or spacing collapse) are present, go straight to step 2 (inspect any failing or primary PNGs already returned in `images` if helpful; compile failures write no PNGs).
   - Otherwise, capture any missing **required PNG** (`compact` dark when applicable), inspect `layout` summaries, and open every **required PNG** to verify **reveal, not stretch**, **emphasis budget**, **accent budget**, and dark-mode legibility (when captured). Enter step 2 if any defect is found; otherwise proceed to Step 4.
2. **Targeted fixes (scoped loop):** when compile failures, `errors`, actionable `notes`, or visual inspection defects exist:
   - Batch related edits to the same view together; keep each shell call to a single bare command without pipes, chaining, or view loops.
   - Run `android-design-preview check <file> --direction <d> --view <v> [--brightness light|dark]` (add `--screen <s>` for multi-screen directions); scoped checks always write a PNG whether findings pass or fail.
   - Call `android-design-preview tree <file> --direction <d> --view <v> [--brightness light|dark] [--screen <s>] [--overlay <o>]` only when a finding needs exact bounds, node colors, or `file:line`.
   - After visual changes, open the returned PNG for the changed view with your file-reading tool to verify **emphasis budget**, icon fit, asset legibility, and spacing balance.
3. **Final gate (full check and inspection):**
   - Run unscoped `android-design-preview check <file>` once more. If a new error surfaces and recovery budget remains, apply 1 recovery edit and re-run unscoped `check` once.
   - When clean, capture any **required PNG** not yet captured for the current code, inspect `layout` summaries, and open every final **required PNG** to verify **reveal, not stretch**, **emphasis budget**, **accent budget**, and dark-mode legibility (when captured).

Done when one of these holds:
- **Pass:** unscoped `check` has zero unresolved `errors`, `layout` summaries confirm **reveal, not stretch** (matching Step 1 on new explorations), every final **required PNG** has been opened and visually confirms **emphasis budget**, **accent budget**, and dark-mode legibility (when captured), and `android-design` platform/semantics rules still hold.
- **Fix budget exhausted:** report remaining `errors`, actionable `notes`, or compile failures and proceed to Step 4 (using `"visual quality unverified"` if renders failed).
- **Setup blocker:** follow [Tooling](#tooling) to deliver the matching [references/setup.md](references/setup.md) steps in Step 4 and wait.

## 4. Show

When `check` succeeded in interactive local terminals (and the board is not already open), run `android-design-preview open <file>` (skip in headless, CI, or subagent runs and share `boardUrl` from `check`). In your reply:

- Include concise answers to the 7 design questions (or a change summary on revisions).
- Report any remaining unresolved `errors` or actionable `notes`.
- Share the absolute `.explore.kt` path (if written) and clickable `boardUrl` (when available).
- State `"visual quality checked from layout metrics and native-resolution PNGs"` when final renders were inspected, or `"visual quality unverified"` with the blocker (and matching [references/setup.md](references/setup.md) steps on setup blockers) if compile/render failed.

Done when the file path, board link (when available), 7 answers (or change summary on revisions), findings status, and verification statement (plus setup steps on setup blockers) are delivered; stop here for this turn and wait for the user's reply.

## Revise

1. Whenever the user refers to `"this"`, `"here"`, or a clicked element, check `selection` first (from the latest `check` response or `android-design-preview selection <file>`). If no selection exists, ask the person to click the part they mean on the browser board rather than guessing from source. If `selection.stale` is true, confirm the match using `callName` and `callChain`.
2. Edit the same `design/<slug>.explore.kt` file (consult [references/compose-signatures.md](references/compose-signatures.md) or [references/compose-signatures-wear.md](references/compose-signatures-wear.md) when adding unfamiliar components; the open board reloads on save), then run [Step 3](#3-iterate-and-check) and [Step 4](#4-show) (summarizing the changes made in place of the 7 design questions).

Done when Step 3's and Step 4's Done gates pass with the change summary delivered, or the user has been asked to click an unselected target and you are waiting.
