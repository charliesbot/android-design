package bot.charlies.androiddesign.preview.app.client

import bot.charlies.androiddesign.preview.app.cli.Command
import bot.charlies.androiddesign.preview.app.cli.parseArgsResult
import bot.charlies.androiddesign.preview.app.server.CheckRequest
import bot.charlies.androiddesign.preview.app.server.CheckResponse
import bot.charlies.androiddesign.preview.app.server.CheckScope
import bot.charlies.androiddesign.preview.app.server.ContentHasher
import bot.charlies.androiddesign.preview.app.server.ErrorEnvelope
import bot.charlies.androiddesign.preview.app.server.LiveFocusResponse
import bot.charlies.androiddesign.preview.app.server.RuntimeIdentity
import bot.charlies.androiddesign.preview.app.server.SelectionResponse
import bot.charlies.androiddesign.preview.app.server.ServerPaths
import bot.charlies.androiddesign.preview.app.server.TreeRequest
import bot.charlies.androiddesign.preview.app.server.TreeResponse
import bot.charlies.androiddesign.preview.domain.bootstrap.BootstrapMeta
import bot.charlies.androiddesign.preview.model.Brightness
import bot.charlies.androiddesign.preview.model.PreviewJson
import java.io.PrintStream
import java.net.URLEncoder
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.Serializable

/**
 * Fixed exit codes shared by the client CLI commands (`start`, `check`, `tree`, `stop`, and the
 * rest).
 */
object ClientExitCode {
  const val OK = 0
  const val FAILED = 1
  const val USAGE = 2
  const val NOT_READY = 3
}

private fun emitJson(out: PrintStream, json: String) {
  out.println(json.replace("\r", " ").replace("\n", " "))
  out.flush()
}

private fun emitError(
  out: PrintStream,
  code: Int,
  error: String,
  message: String,
  next: String? = null,
  ask: String? = null,
  tell: String? = null,
): Int {
  val envelope =
    ErrorEnvelope(ok = false, error = error, message = message, next = next, ask = ask, tell = tell)
  emitJson(out, PreviewJson.compact.encodeToString(ErrorEnvelope.serializer(), envelope))
  return code
}

private fun emitHttpBodyFailure(
  out: PrintStream,
  exitCode: Int,
  body: String,
  fallbackError: String,
): Int {
  emitJson(out, body.ifBlank { """{"ok":false,"error":"$fallbackError"}""" })
  return exitCode
}

private fun emitDeadlineExceeded(
  out: PrintStream,
  outcome: PreviewClient.PostOutcome.DeadlineExceeded,
  restartedMessage: String,
  busyMessage: String,
  tell: String? = null,
): Int =
  emitError(
    out,
    ClientExitCode.FAILED,
    "timeout",
    if (outcome.restarted) restartedMessage else busyMessage,
    tell = tell,
  )

private fun wantsHelp(args: List<String>): Boolean = args.any { it == "--help" || it == "-h" }

private fun parseBrightnessFlag(raw: String?): Pair<Brightness?, String?> {
  if (raw == null) return null to null
  val parsed = Brightness.fromWire(raw.trim().lowercase())
  return if (parsed != null) {
    parsed to null
  } else {
    null to "--brightness must be 'light' or 'dark' (got '$raw')"
  }
}

/** `start [<file-or-dir>]` */
class StartCommand(
  private val cacheRoot: Path = ServerPaths.cacheRoot(),
  private val env: Map<String, String> = System.getenv(),
  private val clientFactory: (BootstrapMeta) -> PreviewClient = { meta ->
    val startEnv =
      env.toMutableMap().apply {
        put(BootstrapMeta.BOOTSTRAP_DIR_ENV, meta.bootstrapDir.toString())
        val serverCp = meta.bootstrapDir.resolve("server.cp")
        if (Files.isRegularFile(serverCp)) {
          put(RuntimeIdentity.SERVER_CP_ENV, serverCp.toString())
        }
        val workerCp = meta.bootstrapDir.resolve("worker.cp")
        if (Files.isRegularFile(workerCp)) {
          put(RuntimeIdentity.WORKER_CP_ENV, workerCp.toString())
        }
      }
    PreviewClient(cacheRoot = cacheRoot, env = startEnv)
  },
  private val bootstrapLocator: () -> BootstrapMeta? = { BootstrapMeta.locateOrNull(env) },
  private val startServer: (ServerRequest) -> PreviewClient.ServerLookup = { request ->
    clientFactory(request.meta).ensureServer(repoRoot = request.repoRoot)
  },
) : Command {
  override val name = "start"

  data class ServerRequest(
    val meta: BootstrapMeta,
    val repoRoot: Path,
  )

  override val usage = "start [<file-or-dir>] [--help]"

  @Serializable
  data class StartResponse(
    val ok: Boolean = true,
    val backend: String,
    val serial: String? = null,
    val forwardPort: Int? = null,
    val serverPid: Long,
    val serverPort: Int,
    val boardUrl: String,
  )

  override fun run(args: List<String>, out: PrintStream, err: PrintStream): Int {
    if (wantsHelp(args)) {
      out.println(HELP)
      return ClientExitCode.OK
    }
    val (parsed, parseErr) = parseArgsResult(args, emptySet())
    if (parseErr != null || parsed == null) {
      return emitError(
        out,
        ClientExitCode.USAGE,
        "usage",
        parseErr ?: "Invalid arguments",
        next = "android-design-preview start --help",
      )
    }
    if (parsed.positionals.size > 1) {
      return emitError(
        out,
        ClientExitCode.USAGE,
        "usage",
        "Unexpected arguments: ${parsed.positionals.joinToString(" ")}",
      )
    }

    val meta =
      bootstrapLocator()
        ?: return emitError(
          out,
          ClientExitCode.NOT_READY,
          "bootstrap_missing",
          "Bootstrap artifacts missing (bootstrap-meta.properties). Run `./gradlew :host:exportBootstrap` from app/ or invoke the bundled CLI script.",
        )

    val targetDir =
      parsed.positionals.firstOrNull()?.let { Path.of(it).toAbsolutePath().normalize() }
        ?: Path.of(".").toAbsolutePath().normalize()
    val repoRoot = ServerPaths.resolveRepoRoot(targetDir)
    val lookup = startServer(ServerRequest(meta = meta, repoRoot = repoRoot))
    val readyServer =
      when (lookup) {
        is PreviewClient.ServerLookup.NotReady ->
          return emitError(out, ClientExitCode.NOT_READY, "server_not_ready", lookup.message)
        is PreviewClient.ServerLookup.Ready -> lookup
      }
    val status = readyServer.status

    val resp =
      StartResponse(
        ok = true,
        backend = status.backend,
        serial = status.deviceSerial,
        forwardPort = status.adbForwardPort,
        serverPid = status.pid,
        serverPort = status.port,
        boardUrl = readyServer.record.boardUrl(ServerPaths.repoHash(repoRoot)),
      )
    emitJson(out, PreviewJson.compact.encodeToString(StartResponse.serializer(), resp))
    return ClientExitCode.OK
  }

  companion object {
    val HELP =
      """
      Usage: android-design-preview start [<file-or-dir>]

      Start the shared host server and its device-free layoutlib render worker JVM. Use
      `android-design-preview open --live` separately if you want an interactive device session.

      Exit codes:
        0  Shared server and layoutlib worker are ready
        1  Worker start failed
        2  Usage error (unknown flag or extra positional arguments)
        3  Prerequisites missing (Java 21+, Android SDK, or bootstrap artifacts)
      """
        .trimIndent()
  }
}

/** `check <file> [--direction d] [--screen s] [--view v] [--brightness b] [--design path]` */
class CheckCommand(private val client: PreviewClient = PreviewClient()) : Command {
  override val name = "check"
  override val usage =
    "check <file> [--direction d] [--screen s] [--view v] [--brightness light|dark] [--design path] [--help]"

  override fun run(args: List<String>, out: PrintStream, err: PrintStream): Int {
    if (wantsHelp(args)) {
      out.println(HELP)
      return ClientExitCode.OK
    }
    val (parsed, parseErr) =
      parseArgsResult(
        args,
        setOf("--direction", "--screen", "--view", "--brightness", "--design"),
      )
    if (parseErr != null || parsed == null) {
      return emitError(
        out,
        ClientExitCode.USAGE,
        "usage",
        parseErr ?: "Invalid arguments",
        next = "android-design-preview check --help",
      )
    }
    val rawFile = parsed.positionals.firstOrNull()
    if (rawFile.isNullOrBlank() || parsed.positionals.size > 1) {
      return emitError(
        out,
        ClientExitCode.USAGE,
        "usage",
        "Provide exactly one .explore.kt file path",
        next = "android-design-preview check <file>",
      )
    }
    val (brightness, brightnessErr) = parseBrightnessFlag(parsed.flags["--brightness"])
    if (brightnessErr != null) {
      return emitError(
        out,
        ClientExitCode.USAGE,
        "usage",
        brightnessErr,
        next = "android-design-preview check --help",
      )
    }
    val sourcePath = Path.of(rawFile).toAbsolutePath().normalize()
    if (!Files.isRegularFile(sourcePath)) {
      return emitError(
        out,
        ClientExitCode.USAGE,
        "no_such_file",
        "No such file: $sourcePath",
      )
    }
    val explicitDesign = parsed.flags["--design"]?.let(Path::of)
    val repoRoot = ServerPaths.resolveRepoRoot(sourcePath)
    val direction = parsed.flags["--direction"]
    val screen = parsed.flags["--screen"]
    val view = parsed.flags["--view"]
    val scope =
      CheckScope(direction = direction, screen = screen, view = view, brightness = brightness)
    val scoped = scope.isScoped

    // Check recorded watchdog timeouts BEFORE overwriting a dead server record on respawn.
    val snapshot = ContentHasher.snapshot(sourcePath, explicitDesign)
    if (client.checkRecordedTimeout(snapshot, scope)) {
      emitTimeoutCheckResponse(
        out = out,
        scoped = scoped,
        snapshot = snapshot,
        sourcePath = sourcePath,
        tell =
          "Previous attempt for this exact file timed out (${scope.key}). Edit and save the file to clear the timeout.",
      )
      return ClientExitCode.FAILED
    }

    val ready =
      when (val lookup = client.ensureServer(repoRoot)) {
        is PreviewClient.ServerLookup.Ready -> lookup
        is PreviewClient.ServerLookup.NotReady ->
          return emitError(out, ClientExitCode.NOT_READY, "server_not_ready", lookup.message)
      }

    val req =
      CheckRequest(
        path = sourcePath.toString(),
        design = explicitDesign?.toAbsolutePath()?.normalize()?.toString(),
        direction = direction,
        screen = screen,
        view = view,
        brightness = brightness,
        repoRoot = repoRoot.toString(),
      )
    val outcome =
      client.postScoped(
        ready = ready,
        repoRoot = repoRoot,
        path = "/api/check",
        jsonBody = PreviewJson.compact.encodeToString(CheckRequest.serializer(), req),
        snapshot = snapshot,
        scope = scope,
      )
    return emitCheckOutcome(out, outcome, scoped, snapshot, sourcePath)
  }

  private fun emitCheckOutcome(
    out: PrintStream,
    outcome: PreviewClient.PostOutcome,
    scoped: Boolean,
    snapshot: ContentHasher.Snapshot,
    sourcePath: Path,
  ): Int =
    when (outcome) {
      is PreviewClient.PostOutcome.Ok -> {
        emitJson(out, outcome.body)
        val parsedResp =
          try {
            PreviewJson.compact.decodeFromString(CheckResponse.serializer(), outcome.body)
          } catch (_: Exception) {
            return ClientExitCode.FAILED
          }
        if (parsedResp.ok && parsedResp.valid && parsedResp.pass) ClientExitCode.OK
        else ClientExitCode.FAILED
      }
      is PreviewClient.PostOutcome.ClientError ->
        emitHttpBodyFailure(out, ClientExitCode.USAGE, outcome.body, "bad_request")
      is PreviewClient.PostOutcome.ServerError ->
        emitHttpBodyFailure(out, ClientExitCode.FAILED, outcome.body, "server_error")
      is PreviewClient.PostOutcome.Replaced -> {
        val payload =
          outcome.body?.ifBlank { """{"ok":false,"error":"server_replaced"}""" }
            ?: replacedCheckJson(scoped, sourcePath, outcome.replacedByVersion)
        emitJson(out, payload)
        ClientExitCode.FAILED
      }
      is PreviewClient.PostOutcome.DeadlineExceeded ->
        emitDeadlineExceeded(
          out,
          outcome,
          restartedMessage =
            "Request exceeded ${outcome.timeoutMs} ms deadline; restarted unresponsive preview server.",
          busyMessage =
            "Request exceeded ${outcome.timeoutMs} ms deadline; preview server is still responsive (it may be busy with another repository's render). Retry.",
          tell =
            "Check timed out (slow composition or a busy shared server). Simplify the view or retry.",
        )
      is PreviewClient.PostOutcome.WatchdogHalted -> {
        emitTimeoutCheckResponse(
          out = out,
          scoped = scoped,
          snapshot = snapshot,
          sourcePath = sourcePath,
          tell =
            "Preview server halted after timing out (${outcome.scope.key}). Simplify the view and save the file to retry.",
        )
        ClientExitCode.FAILED
      }
      is PreviewClient.PostOutcome.Unreachable ->
        emitError(out, ClientExitCode.NOT_READY, "server_unreachable", outcome.message)
    }

  private fun emitTimeoutCheckResponse(
    out: PrintStream,
    scoped: Boolean,
    snapshot: ContentHasher.Snapshot,
    sourcePath: Path,
    tell: String,
  ) {
    val resp =
      CheckResponse(
        ok = false,
        valid = false,
        pass = false,
        scoped = scoped,
        contentHash = snapshot.contentHash,
        sourcePath = sourcePath.toString(),
        designPath = snapshot.designPath?.toString(),
        error = "timeout",
        tell = tell,
      )
    emitJson(out, PreviewJson.compact.encodeToString(CheckResponse.serializer(), resp))
  }

  private fun replacedCheckJson(
    scoped: Boolean,
    sourcePath: Path,
    replacedByVersion: String?,
  ): String =
    PreviewJson.compact.encodeToString(
      CheckResponse.serializer(),
      CheckResponse(
        ok = false,
        valid = false,
        pass = false,
        scoped = scoped,
        sourcePath = sourcePath.toString(),
        error = "server_replaced",
        tell = "replaced by v$replacedByVersion, rerun",
      ),
    )

  companion object {
    val HELP =
      """
      Usage: android-design-preview check <file> [--direction d] [--screen s] [--view v] [--brightness light|dark] [--design path]

      Compile and check a Compose exploration file.
      - Scoped (any of --direction, --screen, --view, --brightness): checks only the target and writes PNG path(s), whether findings pass or fail.
      - Unscoped (no scope flags): full gate across every direction, screen, overlay, and breakpoint at 2x density (plus compact dark on phone).
        Failing full checks return at most 2 deduplicated failing PNG paths; passing full checks return compact + large in light (or watch + watch-large on Wear).

      Output: one JSON line with ok, valid, pass, scoped, contentHash, compileMs, renderMs, compileCount,
      cached, surface, boardUrl, errors, renders (with check findings, reference anchors, and hints),
      images (path, direction, screen, view, brightness, density, pass), and selection (present when the user clicked
      on the board since the previous command).

      Exit codes:
        0  All requested checks passed
        1  Compile error, finding failure, server replacement, or timeout
        2  Usage error (missing file, unknown direction/screen/view/brightness)
        3  Server or prerequisites not ready
      """
        .trimIndent()
  }
}

/**
 * `tree <file> --direction d --view v [--screen s] [--overlay o] [--brightness b] [--max-depth n]`
 */
class TreeCommand(private val client: PreviewClient = PreviewClient()) : Command {
  override val name = "tree"
  override val usage =
    "tree <file> --direction d --view v [--screen s] [--overlay o] [--brightness light|dark] [--max-depth n] [--help]"

  override fun run(args: List<String>, out: PrintStream, err: PrintStream): Int {
    if (wantsHelp(args)) {
      out.println(HELP)
      return ClientExitCode.OK
    }
    val (parsed, parseErr) =
      parseArgsResult(
        args,
        setOf("--direction", "--screen", "--overlay", "--view", "--brightness", "--max-depth"),
      )
    if (parseErr != null || parsed == null) {
      return emitError(
        out,
        ClientExitCode.USAGE,
        "usage",
        parseErr ?: "Invalid arguments",
        next = "android-design-preview tree --help",
      )
    }
    val rawFile = parsed.positionals.firstOrNull()
    val direction = parsed.flags["--direction"]
    val view = parsed.flags["--view"]
    if (rawFile.isNullOrBlank() || direction.isNullOrBlank() || view.isNullOrBlank()) {
      return emitError(
        out,
        ClientExitCode.USAGE,
        "usage",
        "tree requires <file>, --direction <d>, and --view <v>",
        next = "android-design-preview tree <file> --direction <d> --view <v>",
      )
    }
    val (brightness, brightnessErr) = parseBrightnessFlag(parsed.flags["--brightness"])
    if (brightnessErr != null) {
      return emitError(
        out,
        ClientExitCode.USAGE,
        "usage",
        brightnessErr,
        next = "android-design-preview tree --help",
      )
    }
    val maxDepth =
      parsed.flags["--max-depth"]?.let { raw ->
        raw.toIntOrNull()
          ?: return emitError(
            out,
            ClientExitCode.USAGE,
            "usage",
            "--max-depth must be an integer",
          )
      }
    val sourcePath = Path.of(rawFile).toAbsolutePath().normalize()
    if (!Files.isRegularFile(sourcePath)) {
      return emitError(out, ClientExitCode.USAGE, "no_such_file", "No such file: $sourcePath")
    }
    val repoRoot = ServerPaths.resolveRepoRoot(sourcePath)
    val ready =
      when (val lookup = client.ensureServer(repoRoot)) {
        is PreviewClient.ServerLookup.Ready -> lookup
        is PreviewClient.ServerLookup.NotReady ->
          return emitError(out, ClientExitCode.NOT_READY, "server_not_ready", lookup.message)
      }

    val screen = parsed.flags["--screen"]
    val req =
      TreeRequest(
        path = sourcePath.toString(),
        direction = direction,
        screen = screen,
        overlay = parsed.flags["--overlay"],
        view = view,
        brightness = brightness,
        maxDepth = maxDepth,
        repoRoot = repoRoot.toString(),
      )
    val outcome =
      client.postScoped(
        ready = ready,
        repoRoot = repoRoot,
        path = "/api/tree",
        jsonBody = PreviewJson.compact.encodeToString(TreeRequest.serializer(), req),
        snapshot = ContentHasher.snapshot(sourcePath),
        scope =
          CheckScope(direction = direction, screen = screen, view = view, brightness = brightness),
      )
    return emitTreeOutcome(out, outcome)
  }

  private fun emitTreeOutcome(out: PrintStream, outcome: PreviewClient.PostOutcome): Int =
    when (outcome) {
      is PreviewClient.PostOutcome.Ok -> {
        emitJson(out, outcome.body)
        val resp =
          try {
            PreviewJson.compact.decodeFromString(TreeResponse.serializer(), outcome.body)
          } catch (_: Exception) {
            null
          }
        if (resp?.ok == true) ClientExitCode.OK else ClientExitCode.FAILED
      }
      is PreviewClient.PostOutcome.ClientError ->
        emitHttpBodyFailure(out, ClientExitCode.USAGE, outcome.body, "bad_request")
      is PreviewClient.PostOutcome.ServerError ->
        emitHttpBodyFailure(out, ClientExitCode.FAILED, outcome.body, "server_error")
      is PreviewClient.PostOutcome.Replaced ->
        if (outcome.body != null) {
          emitHttpBodyFailure(out, ClientExitCode.FAILED, outcome.body, "server_replaced")
        } else {
          emitError(
            out,
            ClientExitCode.FAILED,
            "server_replaced",
            "replaced by v${outcome.replacedByVersion}, rerun",
          )
        }
      is PreviewClient.PostOutcome.DeadlineExceeded ->
        emitDeadlineExceeded(
          out,
          outcome,
          restartedMessage = "tree request timed out; restarted unresponsive preview server.",
          busyMessage =
            "tree request timed out; preview server is still responsive (possibly busy). Retry.",
        )
      is PreviewClient.PostOutcome.WatchdogHalted ->
        emitError(
          out,
          ClientExitCode.FAILED,
          "timeout",
          "Preview server halted after timing out (${outcome.scope.key}).",
        )
      is PreviewClient.PostOutcome.Unreachable ->
        emitError(out, ClientExitCode.NOT_READY, "server_unreachable", outcome.message)
    }

  companion object {
    val HELP =
      """
      Usage: android-design-preview tree <file> --direction <d> --view <v> [--screen <s>] [--overlay <o>] [--brightness light|dark] [--max-depth <n>]

      Return layout bounds, Composable call names, and file:line source locations for one render.
      Use this when a finding needs exact coordinates or source lines.

      Exit codes:
        0  Tree returned
        1  Compile or render failure
        2  Usage error (missing flags or unknown direction/screen/view/brightness)
        3  Server or prerequisites not ready
      """
        .trimIndent()
  }
}

/** `selection <file>` */
class SelectionCommand(private val client: PreviewClient = PreviewClient()) : Command {
  override val name = "selection"
  override val usage = "selection <file> [--help]"

  override fun run(args: List<String>, out: PrintStream, err: PrintStream): Int {
    if (wantsHelp(args)) {
      out.println(HELP)
      return ClientExitCode.OK
    }
    val (parsed, parseErr) = parseArgsResult(args, emptySet())
    if (parseErr != null || parsed == null) {
      return emitError(out, ClientExitCode.USAGE, "usage", parseErr ?: "Invalid arguments")
    }
    val rawFile = parsed.positionals.firstOrNull()
    if (rawFile.isNullOrBlank() || parsed.positionals.size > 1) {
      return emitError(
        out,
        ClientExitCode.USAGE,
        "usage",
        "selection requires one <file> path",
        next = "android-design-preview selection <file>",
      )
    }
    val sourcePath = Path.of(rawFile).toAbsolutePath().normalize()
    val repoRoot = ServerPaths.resolveRepoRoot(sourcePath)
    val ready =
      when (val lookup = client.probe(repoRoot)) {
        is PreviewClient.ServerLookup.Ready -> lookup
        is PreviewClient.ServerLookup.NotReady -> {
          val resp =
            SelectionResponse(
              ok = false,
              error = "no_selection",
              ask = "Click the element you mean on the preview board, then tell me to continue.",
            )
          emitJson(out, PreviewJson.compact.encodeToString(SelectionResponse.serializer(), resp))
          return ClientExitCode.FAILED
        }
      }
    val encoded = URLEncoder.encode(sourcePath.toString(), Charsets.UTF_8)
    val http =
      try {
        client.get(ready.record, "/api/selection?path=$encoded", readTimeoutMs = 3_000)
      } catch (e: Exception) {
        return emitError(
          out,
          ClientExitCode.NOT_READY,
          "server_unreachable",
          e.message ?: "Failed contacting preview server",
        )
      }
    emitJson(out, http.body)
    return if (http.status == 200) ClientExitCode.OK else ClientExitCode.FAILED
  }

  companion object {
    val HELP =
      """
      Usage: android-design-preview selection <file>

      Return the last node clicked on the browser board for <file> (file, line, callName,
      callChain, direction, screen, view, brightness, bounds, contentHash, stale).

      Exit codes:
        0  Selection returned
        1  No selection recorded (includes ask prompt for the person)
        2  Usage error
        3  Server or prerequisites not ready
      """
        .trimIndent()
  }
}

private fun openSystemBrowser(url: String): Boolean {
  val os = System.getProperty("os.name").orEmpty().lowercase()
  val cmd =
    when {
      "mac" in os -> listOf("open", url)
      else -> listOf("xdg-open", url)
    }
  return try {
    ProcessBuilder(cmd).start()
    true
  } catch (_: Exception) {
    false
  }
}

/** `open [<file>] [--live] [--serial <id>] [--avd <name>]` */
class OpenCommand(
  private val client: PreviewClient = PreviewClient(),
  private val openBrowser: (String) -> Boolean = ::openSystemBrowser,
) : Command {
  override val name = "open"
  override val usage = "open [<file>] [--live] [--serial <id>] [--avd <name>] [--help]"

  @Serializable
  data class OpenResponse(
    val ok: Boolean = true,
    val boardUrl: String,
    val opened: Boolean,
    val sourcePath: String? = null,
    val deviceSerial: String? = null,
    val tell: String? = null,
  )

  override fun run(args: List<String>, out: PrintStream, err: PrintStream): Int {
    if (wantsHelp(args)) {
      out.println(HELP)
      return ClientExitCode.OK
    }
    val (parsed, parseErr) =
      parseArgsResult(args, setOf("--serial", "--avd"), booleanFlags = setOf("--live"))
    if (parseErr != null || parsed == null) {
      return emitError(
        out,
        ClientExitCode.USAGE,
        "usage",
        parseErr ?: "Invalid arguments",
        next = "android-design-preview open --help",
      )
    }
    if (parsed.positionals.size > 1) {
      return emitError(
        out,
        ClientExitCode.USAGE,
        "usage",
        "Unexpected arguments: ${parsed.positionals.joinToString(" ")}",
      )
    }
    val startLive = parsed.flags["--live"] == "true"
    val requestedSerial = parsed.flags["--serial"]
    val requestedAvd = parsed.flags["--avd"]
    if (!startLive && (requestedSerial != null || requestedAvd != null)) {
      return emitError(
        out,
        ClientExitCode.USAGE,
        "usage",
        "--serial and --avd require --live",
        next = "android-design-preview open --help",
      )
    }

    val rawFile = parsed.positionals.firstOrNull()
    val targetPath =
      rawFile?.let { Path.of(it).toAbsolutePath().normalize() }
        ?: Path.of(".").toAbsolutePath().normalize()
    val repoRoot = ServerPaths.resolveRepoRoot(targetPath)
    val repoId = ServerPaths.repoHash(repoRoot)
    val ready =
      when (val lookup = client.ensureServer(repoRoot)) {
        is PreviewClient.ServerLookup.Ready -> lookup
        is PreviewClient.ServerLookup.NotReady ->
          return emitError(out, ClientExitCode.NOT_READY, "server_not_ready", lookup.message)
      }

    val isExploreFile =
      rawFile != null &&
        Files.isRegularFile(targetPath) &&
        targetPath.fileName.toString().endsWith(".explore.kt")
    if (isExploreFile && ready.status.activeFile == null) {
      try {
        val req = CheckRequest(path = targetPath.toString(), repoRoot = repoRoot.toString())
        client.postJson(
          ready.record,
          "/api/check",
          PreviewJson.compact.encodeToString(CheckRequest.serializer(), req),
          readTimeoutMs = client.deadlineMs(isCold = true, scoped = false),
        )
      } catch (_: Exception) {
        // Still return boardUrl even if initial compile failed or timed out.
      }
    }

    var liveSerial: String? = null
    if (startLive) {
      val liveHttp =
        try {
          client.startLive(
            record = ready.record,
            sourcePath = if (isExploreFile) targetPath else null,
            repoRoot = repoRoot,
            serial = requestedSerial,
            avd = requestedAvd,
          )
        } catch (e: Exception) {
          return emitError(
            out,
            ClientExitCode.FAILED,
            "live_start_failed",
            e.message ?: "Failed starting live preview session",
          )
        }
      when (liveHttp.status) {
        400 -> return emitHttpBodyFailure(out, ClientExitCode.USAGE, liveHttp.body, "bad_request")
        503 ->
          return emitHttpBodyFailure(
            out,
            ClientExitCode.NOT_READY,
            liveHttp.body,
            "server_not_ready",
          )
        !in 200..299 ->
          return emitHttpBodyFailure(
            out,
            ClientExitCode.FAILED,
            liveHttp.body,
            "live_start_failed",
          )
      }
      liveSerial =
        runCatching {
          PreviewJson.compact.decodeFromString(LiveFocusResponse.serializer(), liveHttp.body)
        }
          .getOrNull()
          ?.deviceSerial
    }

    val url = ready.record.boardUrl(repoId)
    val opened = if (client.noOpen) false else openBrowser(url)
    val resp =
      OpenResponse(
        ok = true,
        boardUrl = url,
        opened = opened,
        sourcePath = if (rawFile != null) targetPath.toString() else null,
        deviceSerial = liveSerial,
      )
    emitJson(out, PreviewJson.compact.encodeToString(OpenResponse.serializer(), resp))
    return ClientExitCode.OK
  }

  companion object {
    val HELP =
      """
      Usage: android-design-preview open [<file>] [--live] [--serial <id>] [--avd <name>]

      Ensure the preview server is running, print its boardUrl JSON line, and open it in the
      default browser (suppressed when ANDROID_DESIGN_NO_OPEN=1). Pass --live to boot or connect
      an emulator/device with a visible window for interactive LivePreviewActivity playback.

      Exit codes:
        0  Board URL printed (and live session started when --live is passed)
        1  Live device boot, install, or connection failed
        2  Usage error
        3  Server or prerequisites not ready
      """
        .trimIndent()
  }
}

/** `status [path]` */
class StatusCommand(private val client: PreviewClient = PreviewClient()) : Command {
  override val name = "status"
  override val usage = "status [<file-or-dir>] [--help]"

  override fun run(args: List<String>, out: PrintStream, err: PrintStream): Int {
    if (wantsHelp(args)) {
      out.println(HELP)
      return ClientExitCode.OK
    }
    val (parsed, parseErr) = parseArgsResult(args, emptySet())
    if (parseErr != null || parsed == null) {
      return emitError(out, ClientExitCode.USAGE, "usage", parseErr ?: "Invalid arguments")
    }
    val target =
      parsed.positionals.firstOrNull()?.let { Path.of(it).toAbsolutePath().normalize() }
        ?: Path.of(".").toAbsolutePath().normalize()
    val repoRoot = ServerPaths.resolveRepoRoot(target)
    return when (val lookup = client.probe(repoRoot)) {
      is PreviewClient.ServerLookup.Ready -> {
        emitJson(
          out,
          PreviewJson.compact.encodeToString(
            bot.charlies.androiddesign.preview.app.server.StatusResponse.serializer(),
            lookup.status,
          ),
        )
        ClientExitCode.OK
      }
      is PreviewClient.ServerLookup.NotReady ->
        emitError(
          out,
          ClientExitCode.NOT_READY,
          "server_not_running",
          lookup.message,
          next = "android-design-preview start",
        )
    }
  }

  companion object {
    val HELP =
      """
      Usage: android-design-preview status [<file-or-dir>]

      Report shared server state (pid, port, jarVersion, backend, compileCount, boardUrl, plus
      deviceSerial and adbForwardPort while a live session is active).

      Exit codes:
        0  Server is running and answering
        2  Usage error
        3  Server is not running
      """
        .trimIndent()
  }
}

/** `stop [path]` */
class StopCommand(private val client: PreviewClient = PreviewClient()) : Command {
  override val name = "stop"
  override val usage = "stop [<file-or-dir>] [--help]"

  @Serializable
  data class StopResponse(
    val ok: Boolean = true,
    val stopped: Boolean,
    val pid: Long? = null,
    val repoRoot: String,
  )

  override fun run(args: List<String>, out: PrintStream, err: PrintStream): Int {
    if (wantsHelp(args)) {
      out.println(HELP)
      return ClientExitCode.OK
    }
    val (parsed, parseErr) = parseArgsResult(args, emptySet())
    if (parseErr != null || parsed == null) {
      return emitError(out, ClientExitCode.USAGE, "usage", parseErr ?: "Invalid arguments")
    }
    val target =
      parsed.positionals.firstOrNull()?.let { Path.of(it).toAbsolutePath().normalize() }
        ?: Path.of(".").toAbsolutePath().normalize()
    val repoRoot = ServerPaths.resolveRepoRoot(target)
    val stopped = client.stop(repoRoot)
    val resp =
      StopResponse(
        ok = true,
        stopped = stopped != null,
        pid = stopped?.pid,
        repoRoot = repoRoot.toString(),
      )
    emitJson(out, PreviewJson.compact.encodeToString(StopResponse.serializer(), resp))
    return ClientExitCode.OK
  }

  companion object {
    val HELP =
      """
      Usage: android-design-preview stop [<file-or-dir>]

      Shut down the running shared preview server (no-op if already stopped).

      Exit codes:
        0  Server stopped (or already stopped)
        2  Usage error
      """
        .trimIndent()
  }
}

/** `install [--bin-dir <dir>] [--script <path>]` */
class InstallCommand : Command {
  override val name = "install"
  override val usage = "install [--bin-dir <dir>] [--help]"

  @Serializable
  data class InstallResponse(
    val ok: Boolean = true,
    val source: String,
    val target: String,
    val tell: String? = null,
  )

  override fun run(args: List<String>, out: PrintStream, err: PrintStream): Int {
    if (wantsHelp(args)) {
      out.println(HELP)
      return ClientExitCode.OK
    }
    val (parsed, parseErr) = parseArgsResult(args, setOf("--bin-dir", "--script"))
    if (parseErr != null || parsed == null) {
      return emitError(out, ClientExitCode.USAGE, "usage", parseErr ?: "Invalid arguments")
    }
    val scriptPathStr =
      parsed.flags["--script"]
        ?: System.getenv(PreviewClient.SCRIPT_ENV)?.takeIf { it.isNotBlank() }
    if (scriptPathStr.isNullOrBlank()) {
      return emitError(
        out,
        ClientExitCode.NOT_READY,
        "missing_script",
        "Run install through the explore skill's scripts/android-design-preview or pass --script <path>",
      )
    }
    val source = Path.of(scriptPathStr).toAbsolutePath().normalize()
    if (!Files.isRegularFile(source)) {
      return emitError(
        out,
        ClientExitCode.USAGE,
        "no_such_file",
        "Bootstrap script not found: $source",
      )
    }
    val binDir =
      parsed.flags["--bin-dir"]?.let { Path.of(it).toAbsolutePath().normalize() }
        ?: Path.of(System.getProperty("user.home"), ".local", "bin").toAbsolutePath().normalize()
    Files.createDirectories(binDir)
    val target = binDir.resolve("android-design-preview")
    if (target != source) {
      Files.deleteIfExists(target)
      try {
        Files.createSymbolicLink(target, source)
      } catch (_: Exception) {
        Files.writeString(target, "#!/bin/sh\nexec \"$source\" \"\$@\"\n")
        target.toFile().setExecutable(true)
      }
    }
    val pathEnv = System.getenv("PATH").orEmpty()
    val inPath =
      pathEnv.split(java.io.File.pathSeparator).any {
        try {
          Path.of(it).toAbsolutePath().normalize() == binDir
        } catch (_: Exception) {
          false
        }
      }
    val tell =
      if (inPath) null
      else "Add $binDir to your PATH so `android-design-preview` is available in new shells."
    val resp =
      InstallResponse(
        ok = true,
        source = source.toString(),
        target = target.toString(),
        tell = tell,
      )
    emitJson(out, PreviewJson.compact.encodeToString(InstallResponse.serializer(), resp))
    return ClientExitCode.OK
  }

  companion object {
    val HELP =
      """
      Usage: android-design-preview install [--bin-dir <dir>]

      Link the android-design-preview bootstrap script into ~/.local/bin (or --bin-dir) so
      harnesses that do not put the plugin's bin/ directory on PATH can run it by name.

      Exit codes:
        0  Installed link successfully
        2  Usage error
        3  Bootstrap script path unavailable
      """
        .trimIndent()
  }
}
