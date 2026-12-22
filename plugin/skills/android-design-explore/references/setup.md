# Previewer setup

Give the user only the matching section(s) below for the failure hit, then wait.

## Prerequisites (exit 3)

- **macOS or Linux** (Windows is unsupported)
- **Java 21+** (JDK on `PATH`, `JAVA_HOME`, `/usr/libexec/java_home -v 21+`, or Android Studio's bundled JBR)
- **Android SDK** (`ANDROID_HOME` or `ANDROID_SDK_ROOT`) and **`git`**
- **Optional for `open --live`:** `adb` and an Android emulator (`android` CLI) or USB device

On first run, the bootstrap script downloads and builds the previewer locally once (caching it under `~/.cache/android-design-preview/`).

## Reinstalling or linking `android-design-preview`

If `scripts/android-design-preview` is missing, reinstall the skill from https://github.com/charliesbot/android-design. To run `android-design-preview` as a bare command from your own shell, link it into `~/.local/bin` (which must be on your `PATH`):

```sh
<skill-dir>/scripts/android-design-preview install
```

## Codex sandbox settings (only if the command fails in Codex)

Codex runs shell commands inside its workspace-write sandbox, which blocks loopback HTTP, cache writes, and Gradle writes by default. If `android-design-preview` fails in Codex with a connection, download, or permission error, tell the user to add these settings to `~/.codex/config.toml` (noting that `network_access = true` opens outbound network access to GitHub and Maven hosts as well as all other Codex shell commands):

```toml
[sandbox_workspace_write]
network_access = true
writable_roots = ["~/.cache/android-design-preview", "~/.gradle"]
```

For other sandboxes, allow loopback HTTP and writes to `~/.cache/android-design-preview` and `~/.gradle`.

Done when the matching setup steps are delivered; stop and wait for user confirmation before retrying.
