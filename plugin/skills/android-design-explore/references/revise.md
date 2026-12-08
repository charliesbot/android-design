# Revising an exploration

Read this only after the user replies to an exploration with revision requests.

- Whenever the user refers to `"this"`, `"here"`, or a clicked element, check `selection` first (from the latest `check` response or `android-design-preview selection <file>`). If no selection exists, ask the person to click the part they mean on the browser board rather than guessing from source. If `selection.stale` is true, confirm the match using `callName` and `callChain`.
- Edit the same `design/<slug>.explore.kt` file (the server watches saves and pushes focus-first SSE updates). Iterate with scoped `check`, open the returned PNG after visual changes, and run the final unscoped `check` gate before presenting.
