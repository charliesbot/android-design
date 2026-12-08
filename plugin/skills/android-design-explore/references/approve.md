# Approving, porting, or deleting an exploration

Read this only after the user approves a direction or asks to delete an exploration.

## 1. Record the approved direction

Create or update `DESIGN.md` at the repo root with the approved direction's seed, scheme variant, and brand font (update only those shared defaults):

```yaml
---
name: App name
colors:
  primary: "#B5523B"
material:
  scheme: { seed: "{colors.primary}", variant: tonal-spot, contrast: 0 }
---
```

- `material.scheme.variant` is lowercase kebab-case (`tonal-spot`, `neutral`, `content`, `fidelity`, `monochrome`, `rainbow`, `fruit-salad`); keep `expressive` and `vibrant` off phone screens because they flood surfaces with chroma.
- For custom axes in `DESIGN.md`, keys under `typography:` must be kebab-case Material type roles (`display-large: { fontFamily: Fraunces, fontVariation: "'opsz' 72" }`), never `typography.brand`.

## 2. Finish, port, or delete

- **Explore-only:** after recording `DESIGN.md`, approval ends the task; leave app source code untouched.
- **Build / port:** once the user approves a direction for implementation, read [references/porting.md](porting.md) and follow the host project's planning, branch, verification, and review workflow.
- **Delete:** remove `design/<slug>.explore.kt` (or `-wear.explore.kt`) when asked; keep `DESIGN.md` unless asked to remove it too.
