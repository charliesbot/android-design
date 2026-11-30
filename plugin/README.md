# android-design plugin

Material 3 Expressive design judgment (`android-design`) and live Jetpack Compose board explorations (`android-design-explore`) for Android phones, foldables, tablets, desktop, and Wear OS.

## Prerequisites

- **macOS or Linux** (Windows is unsupported)
- **Java 21+** (JDK on `PATH`, `JAVA_HOME`, or Android Studio's bundled JBR)
- **Android SDK** (`ANDROID_HOME` or `ANDROID_SDK_ROOT`) and **`git`**

See [skills/android-design-explore/references/setup.md](skills/android-design-explore/references/setup.md) for setup details and optional `open --live` device prerequisites.

## Included skills

- `skills/android-design/`: design judgment, tokens, layout adaptation, and expressive components.
- `skills/android-design-explore/`: writes `design/<slug>.explore.kt` Compose boards and checks them via `skills/android-design-explore/scripts/android-design-preview` (`check`, `tree`, `open`).
