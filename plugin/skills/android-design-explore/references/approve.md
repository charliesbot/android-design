# Approving or deleting an exploration

If the user asked to delete an exploration, skip directly to [Delete](#delete).

## 1. Record the approved direction

Create or update `DESIGN.md` at the repo root with the approved direction's shared tokens (seed, plus scheme variant and brand font on phone/tablet/desktop; update only those shared defaults):

```yaml
---
name: App name
colors:
  primary: "#B5523B"
material:
  scheme: { seed: "{colors.primary}", variant: tonal-spot, contrast: 0 }
---
```

- On phone/tablet/desktop, set `material.scheme.variant` in lowercase kebab-case (`tonal-spot`, `fidelity`, or `content` per [android-design/SKILL.md](../../android-design/SKILL.md#color)). On Wear OS (`wearBoard`), record only `colors.primary` and `material.scheme.seed` (Wear uses no phone variant and ignores `DESIGN.md` typography).
- On phone/tablet/desktop, record a brand font (and any custom axes) under `typography:` using kebab-case Material type roles for all matching slots (`display-large`, `display-medium`, `display-small`, `headline-*`, and `title-large`; `display-*` only for `Doto`, e.g., `display-large: { fontFamily: Fraunces, fontVariation: "'opsz' 72" }`), because the `DESIGN.md` parser reads per-role keys and ignores `typography.brand`.

Done when `DESIGN.md` records the approved seed (plus kebab-case variant and brand font, if any, on phone/tablet/desktop).

## 2. Finish or port

- **Explore-only:** leave app source code untouched and stop.
- **Build / port:** read [porting.md](porting.md).

Done when the explore-only record is confirmed or porting hands off to [porting.md](porting.md).

## Delete

Remove `design/<slug>.explore.kt` (or `-wear.explore.kt`) when asked; keep `DESIGN.md` unless asked to remove it too.

Done when the requested exploration file (and `DESIGN.md` if asked) is removed.
