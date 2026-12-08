package bot.charlies.androiddesign.preview.app.server

import bot.charlies.androiddesign.preview.app.cli.ReportTheme
import bot.charlies.androiddesign.preview.model.PreviewJson
import bot.charlies.androiddesign.preview.model.TargetAddress
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Per-repository session state tracked across check, board, selection, and file-watch events. */
internal class RepoState(
  val repoId: String,
  val repoRoot: Path,
) {
  @Volatile var activeSourcePath: Path? = null
  @Volatile var activeDesignPath: Path? = null
  @Volatile var currentFocus: TargetAddress? = null
  @Volatile var latestBoardPayload: BoardPayload? = null
  val lastBoardQueuedHash = ConcurrentHashMap<String, String>()
  val boardPayloadLock = Any()
}

/** Resolved repository state and display metadata for status reporting. */
internal data class StatusRepoInfo(
  val repo: RepoState?,
  val boardUrl: String,
  val reportedRepoRoot: String,
)

/**
 * Owns multi-repository session state, persisted board payloads, SSE payload encoding, and
 * listener-gated board broadcasts.
 */
internal class BoardSessionStore(
  repoRoot: Path,
  private val cacheRoot: Path,
  private val boardUrlForRepoId: (String?) -> String,
  private val broadcastSse: (targetRepoId: String?, event: String, dataJson: String) -> Unit,
  private val hasBoardListeners: (repoId: String) -> Boolean,
  private val onRestoredSource: (repoId: String, sourcePath: Path, designPath: Path?) -> Unit =
    { _, _, _ ->
    },
) {
  val defaultRepoRoot: Path = repoRoot.toAbsolutePath().normalize()
  val defaultRepoId: String = ServerPaths.repoHash(defaultRepoRoot)

  private val repos = ConcurrentHashMap<String, RepoState>()
  @Volatile var lastActiveRepoId: String = defaultRepoId

  init {
    repos[defaultRepoId] = RepoState(defaultRepoId, defaultRepoRoot)
  }

  fun hasListeners(repoId: String): Boolean = hasBoardListeners(repoId)

  fun boardUrl(repoRootForUrl: Path? = null): String {
    val rid = repoRootForUrl?.let { ServerPaths.repoHash(it.toAbsolutePath().normalize()) }
    return boardUrlForRepoId(rid)
  }

  fun activeRepoRoots(): List<String> = repos.values.map { it.repoRoot.toString() }.sorted()

  fun markActive(state: RepoState) {
    lastActiveRepoId = state.repoId
  }

  fun getOrCreateRepo(repoRoot: Path): RepoState {
    val norm = repoRoot.toAbsolutePath().normalize()
    val rid = ServerPaths.repoHash(norm)
    return repos.computeIfAbsent(rid) { RepoState(rid, norm) }
  }

  fun resolveRepoForSource(sourcePath: Path): RepoState {
    val norm = sourcePath.toAbsolutePath().normalize()
    val matched = repos.values.firstOrNull { it.activeSourcePath == norm }
    if (matched != null) return matched
    return getOrCreateRepo(ServerPaths.resolveRepoRoot(norm))
  }

  fun repoFor(requestedRepoId: String?): RepoState? {
    val repoId = requestedRepoId?.takeIf { it.isNotBlank() }
    return if (repoId != null) repos[repoId] else (repos[lastActiveRepoId] ?: repos[defaultRepoId])
  }

  fun resolveOrRestoreRepo(requestedRepoId: String?): RepoState? {
    val repoId = requestedRepoId?.takeIf { it.isNotBlank() }
    val state =
      if (repoId != null) (repos[repoId] ?: restorePersistedBoard(repoId))
      else
        (repos[lastActiveRepoId] ?: repos[defaultRepoId] ?: restorePersistedBoard(lastActiveRepoId))
    if (state != null && state.activeSourcePath == null) {
      restorePersistedBoard(state.repoId)
    }
    return state
  }

  fun repoForFocus(repoQuery: String?, req: BoardFocusRequest): RepoState {
    val requestedRepo =
      req.repo?.takeIf { it.isNotBlank() } ?: repoQuery?.takeIf { it.isNotBlank() }
    return when {
      requestedRepo != null -> repos[requestedRepo]
      !req.path.isNullOrBlank() -> resolveRepoForSource(Path.of(req.path))
      else -> repos[lastActiveRepoId] ?: repos[defaultRepoId]
    } ?: getOrCreateRepo(defaultRepoRoot)
  }

  fun repoForJob(repoRootStr: String?): RepoState? {
    val root = repoRootStr ?: defaultRepoRoot.toString()
    return repos[ServerPaths.repoHash(Path.of(root))] ?: repos[defaultRepoId]
  }

  fun statusRepoInfo(requestedRepoId: String?): StatusRepoInfo {
    val reqRepo = repoFor(requestedRepoId)
    val url =
      when {
        reqRepo != null -> boardUrlForRepoId(reqRepo.repoId)
        requestedRepoId != null -> boardUrlForRepoId(requestedRepoId)
        else -> boardUrlForRepoId(null)
      }
    val reportedRepoRoot =
      when {
        reqRepo != null -> reqRepo.repoRoot.toString()
        requestedRepoId != null -> ""
        else -> defaultRepoRoot.toString()
      }
    return StatusRepoInfo(reqRepo, url, reportedRepoRoot)
  }

  fun getBoardPayload(requestedRepoId: String?): BoardPayload? {
    val repoId = requestedRepoId?.takeIf { it.isNotBlank() }
    repoFor(repoId)?.latestBoardPayload?.let {
      return it
    }
    val targetRepoId = repoId ?: lastActiveRepoId
    return restorePersistedBoard(targetRepoId)?.latestBoardPayload
  }

  fun publishBoard(
    state: RepoState,
    entry: CompileEntry,
    artifacts: List<RenderArtifact>,
    staleViews: List<BoardViewRef>,
    compileCount: Int,
    overallPass: Boolean? = null,
    broadcast: Boolean = true,
  ): BoardPayload {
    val payload =
      buildBoardPayload(state.repoId, entry, artifacts, staleViews, compileCount, overallPass)
    synchronized(state.boardPayloadLock) { persistPayloadLocked(state, payload) }
    if (broadcast) {
      broadcastSse(
        state.repoId,
        "board",
        PreviewJson.compact.encodeToString(BoardPayload.serializer(), payload),
      )
    }
    return payload
  }

  fun mergeRenderedView(
    repoRoot: Path,
    contentHash: String,
    artifact: RenderArtifact,
    compileCount: Int,
  ): BoardRenderResponse? {
    if (
      artifact.densityScale != CheckExecutor.CHECK_DENSITY_SCALE ||
        artifact.pngBytes == null ||
        artifact.pngBytes.isEmpty()
    ) {
      return null
    }
    val repoId = ServerPaths.repoHash(repoRoot.toAbsolutePath().normalize())
    val resp = toBoardRenderResponse(artifact, contentHash, compileCount)
    val respAddr = resp.address()
    repos[repoId]?.let { state ->
      synchronized(state.boardPayloadLock) {
        val current = state.latestBoardPayload
        if (current != null && current.contentHash == contentHash) {
          val mergedRenders = current.renders.filterNot { it.address() == respAddr } + resp
          val remainingStale = current.staleViews.filterNot { it == respAddr }
          persistPayloadLocked(
            state,
            current.copy(
              renders = mergedRenders,
              staleViews = remainingStale,
              updatedAt = System.currentTimeMillis(),
            ),
          )
        }
      }
    }
    if (hasBoardListeners(repoId)) {
      broadcastSse(
        repoId,
        "view_updated",
        PreviewJson.compact.encodeToString(BoardRenderResponse.serializer(), resp),
      )
    }
    return resp
  }

  fun restorePersistedBoard(repoId: String): RepoState? {
    if (repoId.isBlank()) return null
    val payload =
      ServerPaths.readBoardPayload(ServerPaths.boardPayloadPath(repoId, cacheRoot)) ?: return null
    val sourcePath = runCatching {
      Path.of(payload.sourcePath).toAbsolutePath().normalize()
    }
      .getOrNull()
    val resolvedRepoRoot =
      if (sourcePath != null && Files.exists(sourcePath)) {
        ServerPaths.resolveRepoRoot(sourcePath)
      } else {
        defaultRepoRoot
      }
    val state = repos.computeIfAbsent(repoId) { RepoState(repoId, resolvedRepoRoot) }
    var restoredSource: Pair<Path, Path?>? = null
    synchronized(state.boardPayloadLock) {
      if (state.latestBoardPayload == null) {
        state.latestBoardPayload = payload
      }
      if (sourcePath != null && Files.isRegularFile(sourcePath)) {
        if (state.activeSourcePath == null) {
          state.activeSourcePath = sourcePath
        }
        if (state.activeDesignPath == null) {
          state.activeDesignPath =
            payload.designPath
              ?.let { runCatching { Path.of(it) }.getOrNull() }
              ?.takeIf { Files.isRegularFile(it) }
        }
        if (payload.renders.isNotEmpty()) {
          state.lastBoardQueuedHash.putIfAbsent(sourcePath.toString(), payload.contentHash)
        }
        restoredSource = sourcePath to state.activeDesignPath
      }
    }
    restoredSource?.let { (src, design) -> onRestoredSource(state.repoId, src, design) }
    return state
  }

  fun broadcastStale(
    repoId: String,
    contentHash: String,
    sourcePath: String,
    views: List<BoardViewRef>,
  ) {
    broadcastSse(
      repoId,
      "stale",
      PreviewJson.compact.encodeToString(
        StaleEventPayload.serializer(),
        StaleEventPayload(
          repoId = repoId,
          contentHash = contentHash,
          sourcePath = sourcePath,
          views = views,
        ),
      ),
    )
  }

  fun broadcastError(repoId: String?, message: String) {
    broadcastSse(
      repoId,
      "error_event",
      PreviewJson.compact.encodeToString(
        JsonObject.serializer(),
        JsonObject(mapOf("message" to JsonPrimitive(message))),
      ),
    )
  }

  fun broadcastHalted(contentHash: String, scope: String, restartCommand: String) {
    broadcastSse(
      null,
      "halted",
      PreviewJson.compact.encodeToString(
        HaltedEventPayload.serializer(),
        HaltedEventPayload(contentHash, scope, restartCommand),
      ),
    )
  }

  fun broadcastRecycling() {
    broadcastSse(null, "recycling", """{"reason":"compile_limit"}""")
  }

  fun buildStaleViewRefs(entry: CompileEntry?): List<BoardViewRef> {
    val meta = entry?.boardMeta ?: return emptyList()
    return TargetResolver.enumerateBoardTargets(meta).map { it.address }
  }

  fun toBoardRenderResponse(
    artifact: RenderArtifact,
    contentHash: String,
    compileCount: Int,
  ): BoardRenderResponse {
    val b64 = Base64.getEncoder()
    return BoardRenderResponse(
      direction = artifact.direction,
      screen = artifact.screen,
      overlay = artifact.overlay,
      view = artifact.view.name,
      brightness = artifact.view.brightness,
      contentHash = contentHash,
      pass = artifact.pass,
      renderMs = artifact.renderMs,
      compileCount = compileCount,
      check = artifact.check,
      layout = artifact.layout,
      tree = artifact.tree,
      pngBase64 = artifact.pngBytes?.takeIf { it.isNotEmpty() }?.let(b64::encodeToString),
      endPngBase64 = artifact.endPngBytes?.takeIf { it.isNotEmpty() }?.let(b64::encodeToString),
      imageMime = artifact.imageMime,
      failures = artifact.entry.failures,
    )
  }

  private fun buildBoardPayload(
    repoId: String,
    entry: CompileEntry,
    artifacts: List<RenderArtifact>,
    staleViews: List<BoardViewRef>,
    compileCount: Int,
    overallPass: Boolean? = null,
  ): BoardPayload {
    val loaded = entry.loaded
    val system = loaded.designSystem
    val valid = entry.boardMeta != null && loaded.errors.isEmpty()
    val pass = valid && (overallPass ?: (artifacts.isNotEmpty() && artifacts.all { it.pass }))
    return BoardPayload(
      repoId = repoId,
      valid = valid,
      pass = pass,
      contentHash = entry.contentHash,
      compileMs = loaded.compileMs,
      renderMs = artifacts.sumOf { it.renderMs },
      compileCount = compileCount,
      surface = entry.surface.spec.key,
      boardName = entry.boardName,
      sourcePath = entry.sourcePath.toString(),
      sourceFile = entry.sourcePath.fileName.toString(),
      designPath = loaded.designPath?.toString(),
      theme = ReportTheme(system.seed, system.variant.wire, system.contrast),
      errors = loaded.errors,
      boardMeta = entry.boardMeta,
      renders = artifacts.map { toBoardRenderResponse(it, entry.contentHash, compileCount) },
      staleViews = staleViews,
      updatedAt = System.currentTimeMillis(),
    )
  }

  private fun persistPayloadLocked(state: RepoState, payload: BoardPayload) {
    state.latestBoardPayload = payload
    runCatching {
      ServerPaths.writeBoardPayload(ServerPaths.boardPayloadPath(state.repoId, cacheRoot), payload)
    }
  }
}
