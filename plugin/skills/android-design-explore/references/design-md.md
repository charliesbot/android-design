# `DESIGN.md` Front Matter

Read this only on Step 6 approval when creating or updating `DESIGN.md` at the repo root.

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
