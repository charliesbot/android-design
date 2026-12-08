package bot.charlies.androiddesign.preview.app.server

import bot.charlies.androiddesign.preview.app.AppInfo
import bot.charlies.androiddesign.preview.app.client.ClientExitCode
import bot.charlies.androiddesign.preview.model.BoardSurface
import bot.charlies.androiddesign.preview.model.Brightness
import bot.charlies.androiddesign.preview.model.LayoutNode
import bot.charlies.androiddesign.preview.model.LayoutTree
import bot.charlies.androiddesign.preview.model.PaletteVariant
import bot.charlies.androiddesign.preview.model.TargetAddress
import bot.charlies.androiddesign.preview.model.ValidationError
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Typed outcomes returned by [PreviewSessionCoordinator] without coupling domain orchestration to
 * HTTP transport details.
 */
internal sealed interface CoordinatorOutcome<out T> {
  data class Success<T>(
    val status: Int,
    val payload: T,
    val afterSend: () -> Unit = {},
  ) : CoordinatorOutcome<T>

  data class Failure(
    val status: Int,
    val error: ErrorEnvelope,
  ) : CoordinatorOutcome<Nothing>
}

/**
 * Owns request orchestration across the priority render queue, watchdog, [BoardSessionStore],
 * [LiveUpdateScheduler], and [TimeoutLedger]: `check`, `renderReport`, `tree`, interactive board
 * focus/render/selection, file watching, and recycle scheduling.
 */
internal class PreviewSessionCoordinator(
  repoRoot: Path,
  private val cacheRoot: Path = ServerPaths.cacheRoot(),
  val recordPath: Path = ServerPaths.sharedRecordPath(cacheRoot),
  private val maxCompilesBeforeRecycle: Int = PreviewHttpServer.MAX_COMPILES_BEFORE_RECYCLE,
  coldBudgetMs: Long = Watchdog.COLD_BUDGET_MS,
  private val warmBudgetMs: Long = Watchdog.WARM_BUDGET_MS,
  worker: RenderWorker,
  liveSessionHost: LiveSessionHost = NoOpLiveSessionHost,
  private val onWatchdogHalt: () -> Unit = { Runtime.getRuntime().halt(1) },
  private val enableFileWatcher: Boolean = true,
  boardUrlForRepoId: (String?) -> String = { "" },
  broadcastSse: (targetRepoId: String?, event: String, dataJson: String) -> Unit = { _, _, _ -> },
  hasBoardListeners: (repoId: String) -> Boolean = { false },
  private val onRecycleRequested: () -> Unit = {},
  watchdogRecoveryGraceMs: Long = Watchdog.DEFAULT_RECOVERY_GRACE_MS,
  clockNanos: () -> Long = System::nanoTime,
) {
  private val boardStore: BoardSessionStore =
    BoardSessionStore(
      repoRoot = repoRoot,
      cacheRoot = cacheRoot,
      boardUrlForRepoId = boardUrlForRepoId,
      broadcastSse = broadcastSse,
      hasBoardListeners = hasBoardListeners,
      onRestoredSource = { rid, src, design ->
        if (enableFileWatcher) fileWatcher.watchForRepo(rid, src, design)
      },
    )

  val defaultRepoRoot: Path
    get() = boardStore.defaultRepoRoot

  val defaultRepoId: String
    get() = boardStore.defaultRepoId

  val rendersRoot: Path = ServerPaths.rendersDir(defaultRepoRoot, cacheRoot)
  val selectionStore = SelectionStore()

  private val closed = AtomicBoolean(false)
  private val recycleScheduled = AtomicBoolean(false)
  private val replacementSignal = CompletableFuture<String>()
  private val inFlightChecks = AtomicInteger(0)
  private val timeoutLedger = TimeoutLedger(recordPath, defaultRepoRoot)
  private val liveUpdates =
    LiveUpdateScheduler(liveSessionHost) { !closed.get() && !replacementSignal.isDone }

  val wasReplaced: Boolean
    get() = replacementSignal.isDone

  val activeInFlightChecks: Int
    get() = inFlightChecks.get()

  val executor = CheckExecutor(worker)

  private val watchdog =
    Watchdog(
      coldBudgetMs = coldBudgetMs,
      warmBudgetMs = warmBudgetMs,
      recoveryGraceMs = watchdogRecoveryGraceMs,
      clockNanos = clockNanos,
      onTimeout = { job -> handleWatchdogTimeout(job) },
      onHalt = {
        timeoutLedger.recordWatchdogHalt()?.let { handleWatchdogHalt(it) }
        runCatching { executor.close() }
        onWatchdogHalt()
      },
    )

  val renderQueue: RenderQueue =
    RenderQueue(
      rendersRoot = rendersRoot,
      executor = executor,
      cacheRoot = cacheRoot,
      watchdog = watchdog,
      onViewRendered = { rRoot, sourcePath, contentHash, artifact ->
        handleViewRendered(rRoot, sourcePath, contentHash, artifact)
      },
    )

  private val fileWatcher: FileWatcher = FileWatcher { src, design ->
    val repoState = boardStore.resolveRepoForSource(src)
    if (boardStore.hasListeners(repoState.repoId)) {
      handleFileChanged(repoState, src, design)
    } else {
      handleSpeculativePrecompile(repoState, src, design)
    }
  }

  fun start() {
    watchdog.start()
    renderQueue.start()
  }

  fun stop() {
    if (!closed.compareAndSet(false, true)) return
    fileWatcher.stop()
    watchdog.stop()
    renderQueue.stop()
    runCatching { executor.close() }
    liveUpdates.close()
  }

  fun markReplaced(repVersion: String) {
    replacementSignal.complete(repVersion)
    renderQueue.cancelForReplacement(repVersion)
  }

  fun awaitReplacementDrain(timeoutMs: Long) {
    val waitDeadline = System.currentTimeMillis() + timeoutMs
    while (inFlightChecks.get() > 0 && System.currentTimeMillis() < waitDeadline) {
      try {
        Thread.sleep(5)
      } catch (_: InterruptedException) {
        break
      }
    }
  }

  fun boardUrl(repoRootForUrl: Path? = null): String = boardStore.boardUrl(repoRootForUrl)

  fun status(
    requestedRepoId: String?,
    boundPort: Int,
    startedAt: Long,
    runtimeIdentity: RuntimeIdentity?,
  ): StatusResponse {
    val info = boardStore.statusRepoInfo(requestedRepoId)
    return StatusResponse(
      pid = ProcessHandle.current().pid(),
      port = boundPort,
      jarVersion = AppInfo.VERSION,
      startedAt = startedAt,
      compileCount = renderQueue.compileCount,
      repoRoot = info.reportedRepoRoot,
      boardUrl = info.boardUrl,
      activeFile = info.repo?.activeSourcePath?.toString(),
      backend = executor.name,
      runtimeHash = runtimeIdentity?.runtimeHash,
      deviceSerial = liveUpdates.deviceSerial,
      adbForwardPort = liveUpdates.adbForwardPort,
      activeRepos = boardStore.activeRepoRoots(),
      engineWarm = executor.isEngineWarm,
      compileWarm = !executor.isCompileCold,
    )
  }

  fun check(req: CheckRequest): CoordinatorOutcome<CheckResponse> {
    inFlightChecks.incrementAndGet()
    try {
      return runCheck(req)
    } finally {
      inFlightChecks.decrementAndGet()
    }
  }

  private fun runCheck(req: CheckRequest): CoordinatorOutcome<CheckResponse> {
    val sourcePath = Path.of(req.path).toAbsolutePath().normalize()
    val reqRepoRoot =
      req.repoRoot?.takeIf { it.isNotBlank() }?.let(Path::of)
        ?: ServerPaths.resolveRepoRoot(sourcePath)
    val state = boardStore.getOrCreateRepo(reqRepoRoot)
    val repoBoardUrl = boardUrl(state.repoRoot)
    boardStore.markActive(state)

    if (!Files.isRegularFile(sourcePath)) {
      return CoordinatorOutcome.Failure(
        404,
        ErrorEnvelope(error = "no_such_file", message = "No such file: $sourcePath"),
      )
    }
    val scope = req.scope()
    val scoped = scope.isScoped
    if (!sourcePath.fileName.toString().endsWith(".explore.kt")) {
      return CoordinatorOutcome.Success(
        200,
        CheckResponse(
          ok = false,
          valid = false,
          pass = false,
          scoped = scoped,
          sourcePath = sourcePath.toString(),
          boardUrl = repoBoardUrl,
          errors =
            listOf(
              ValidationError(sourcePath.toString(), "Expected an .explore.kt exploration file"),
            ),
        ),
      )
    }

    val explicitDesign = req.design?.takeIf { it.isNotBlank() }?.let(Path::of)
    val snapshot = ContentHasher.snapshot(sourcePath, explicitDesign)
    val scopeKey = scope.key

    if (timeoutLedger.hasTimeout(snapshot.contentHash, scope)) {
      return timeoutCheckOutcome(
        scoped = scoped,
        contentHash = snapshot.contentHash,
        sourcePath = sourcePath,
        designPath = snapshot.designPath,
        boardUrl = repoBoardUrl,
        tell =
          "Previous attempt for this exact file timed out ($scopeKey). Edit and save the file to clear the timeout.",
      )
    }

    timeoutLedger.clearIfHashChanged(state.repoRoot, snapshot.contentHash)
    val previousHash = renderQueue.latestCompiled(state.repoRoot, sourcePath)?.contentHash
    if (previousHash != null && previousHash != snapshot.contentHash) {
      renderQueue.cancelStaleJobs(state.repoRoot, sourcePath, snapshot.contentHash)
    }

    state.activeSourcePath = sourcePath
    state.activeDesignPath = snapshot.designPath
    if (enableFileWatcher) fileWatcher.watchForRepo(state.repoId, sourcePath, snapshot.designPath)

    val compileEntry =
      try {
        awaitOrReplaced(renderQueue.submitCompile(state.repoRoot, snapshot, QueuePriority.AGENT))
      } catch (e: ServerReplacedException) {
        return replacedCheckOutcome(scoped, sourcePath, e.replacedByVersion)
      } catch (e: SandboxWatchdogException) {
        timeoutLedger.record(
          contentHash = snapshot.contentHash,
          scope = "compile",
          budgetMs = warmBudgetMs,
          repoRoot = state.repoRoot.toString(),
        )
        return timeoutCheckOutcome(
          scoped = scoped,
          contentHash = snapshot.contentHash,
          sourcePath = sourcePath,
          designPath = snapshot.designPath,
          boardUrl = repoBoardUrl,
          tell = e.message ?: "Compile timed out",
        )
      } catch (e: Exception) {
        val cause = e.cause ?: e
        return CoordinatorOutcome.Failure(
          500,
          ErrorEnvelope(error = "compile_error", message = cause.message ?: "Compilation failed"),
        )
      }

    val loaded = compileEntry.loaded
    val boardMeta = compileEntry.boardMeta
    if (boardMeta == null || loaded.errors.isNotEmpty()) {
      val pendingSel = selectionStore.consumePending(sourcePath)
      boardStore.publishBoard(
        state = state,
        entry = compileEntry,
        artifacts = emptyList(),
        staleViews = emptyList(),
        compileCount = renderQueue.compileCount,
      )
      return CoordinatorOutcome.Success(
        status = 200,
        payload =
          CheckResponse(
            ok = false,
            valid = false,
            pass = false,
            scoped = scoped,
            contentHash = snapshot.contentHash,
            compileMs = loaded.compileMs,
            compileCount = renderQueue.compileCount,
            cached = compileEntry.fromCache,
            surface = compileEntry.surface.spec.key,
            boardName = compileEntry.boardName,
            sourcePath = sourcePath.toString(),
            designPath = loaded.designPath?.toString(),
            boardUrl = repoBoardUrl,
            errors = loaded.errors,
            selection = pendingSel,
          ),
        afterSend = { maybeScheduleRecycle() },
      )
    }

    val selection =
      when (
        val resolved =
          TargetResolver.resolveCheckTargets(
            meta = boardMeta,
            direction = req.direction,
            screen = req.screen,
            view = req.view,
            brightness = req.brightness,
            scoped = scoped,
          )
      ) {
        is TargetResolution.Ok -> resolved.value
        is TargetResolution.Error ->
          return CoordinatorOutcome.Failure(
            400,
            ErrorEnvelope(error = resolved.code, message = resolved.message),
          )
      }

    if (state.currentFocus == null) {
      val firstTarget = selection.targets.first()
      val firstView = selection.views.first()
      state.currentFocus =
        TargetAddress(
          direction = firstTarget.direction.name,
          screen = firstTarget.screenId,
          overlay = null,
          view = firstView.name,
          brightness = firstView.brightness,
        )
    }

    val renderStartNs = System.nanoTime()
    val artifacts =
      try {
        awaitOrReplaced(
          renderQueue.submitBatchCheck(
            compileEntry,
            selection.planned,
            scoped,
            QueuePriority.AGENT,
          ),
        )
      } catch (e: ServerReplacedException) {
        return replacedCheckOutcome(scoped, sourcePath, e.replacedByVersion)
      } catch (e: SandboxWatchdogException) {
        timeoutLedger.record(
          contentHash = snapshot.contentHash,
          scope = scopeKey,
          budgetMs = warmBudgetMs,
          repoRoot = state.repoRoot.toString(),
          filter = req.scope(),
        )
        return timeoutCheckOutcome(
          scoped = scoped,
          contentHash = snapshot.contentHash,
          sourcePath = sourcePath,
          designPath = snapshot.designPath,
          boardUrl = repoBoardUrl,
          tell = e.message ?: "Render timed out inside Android sandbox",
        )
      }
    val totalRenderMs = (System.nanoTime() - renderStartNs) / 1_000_000L

    val allPass = artifacts.all { it.pass }
    val selectedImages =
      CheckImagePolicy.selectResponseImages(artifacts, scoped, compileEntry.surface, allPass)
    val summaries = artifacts.map { art ->
      CheckRenderSummary(
        direction = art.direction,
        screen = art.screen,
        overlay = art.overlay,
        view = art.view.name,
        brightness = art.view.brightness,
        pass = art.pass,
        renderMs = art.renderMs,
        check = art.check,
        failures = art.entry.failures,
      )
    }

    val fileKey = sourcePath.toString()
    val listenersPresent = boardStore.hasListeners(state.repoId)
    val needBackgroundBoard =
      scoped && listenersPresent && state.lastBoardQueuedHash[fileKey] != snapshot.contentHash
    if (!scoped) {
      state.lastBoardQueuedHash[fileKey] = snapshot.contentHash
    }
    boardStore.publishBoard(
      state = state,
      entry = compileEntry,
      artifacts = artifacts,
      staleViews = emptyList(),
      compileCount = renderQueue.compileCount,
      overallPass = allPass,
      broadcast = !needBackgroundBoard && listenersPresent,
    )

    val pendingSelection = selectionStore.consumePending(sourcePath)
    val response =
      CheckResponse(
        ok = allPass,
        valid = true,
        pass = allPass,
        scoped = scoped,
        contentHash = snapshot.contentHash,
        compileMs = loaded.compileMs,
        renderMs = totalRenderMs,
        compileCount = renderQueue.compileCount,
        cached = compileEntry.fromCache,
        surface = compileEntry.surface.spec.key,
        boardName = compileEntry.boardName,
        sourcePath = sourcePath.toString(),
        designPath = loaded.designPath?.toString(),
        boardUrl = repoBoardUrl,
        errors = emptyList(),
        renders = summaries,
        images = selectedImages,
        selection = pendingSelection,
      )

    return CoordinatorOutcome.Success(
      status = 200,
      payload = response,
      afterSend = {
        liveUpdates.scheduleAsync(
          entry = compileEntry,
          update =
            LivePreviewUpdate(
              direction = selection.targets.first().direction.name,
              screenId = selection.targets.first().screenId,
              overlayId = null,
            ),
        )
        if (needBackgroundBoard) {
          boardStore.broadcastStale(
            repoId = state.repoId,
            contentHash = snapshot.contentHash,
            sourcePath = fileKey,
            views = boardStore.buildStaleViewRefs(compileEntry),
          )
          enqueueBoardRenders(state, compileEntry, overallPass = allPass)
        } else {
          maybeScheduleRecycle()
        }
      },
    )
  }

  private fun timeoutCheckOutcome(
    scoped: Boolean,
    contentHash: String,
    sourcePath: Path,
    designPath: Path?,
    boardUrl: String,
    tell: String,
  ): CoordinatorOutcome.Success<CheckResponse> =
    CoordinatorOutcome.Success(
      200,
      CheckResponse(
        ok = false,
        valid = false,
        pass = false,
        scoped = scoped,
        contentHash = contentHash,
        sourcePath = sourcePath.toString(),
        designPath = designPath?.toString(),
        boardUrl = boardUrl,
        error = "timeout",
        tell = tell,
      ),
    )

  private fun replacedCheckOutcome(
    scoped: Boolean,
    sourcePath: Path,
    replacedByVersion: String,
  ): CoordinatorOutcome.Success<CheckResponse> =
    CoordinatorOutcome.Success(
      409,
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

  fun renderReport(req: RenderRequest): CoordinatorOutcome<RenderResponse> {
    inFlightChecks.incrementAndGet()
    try {
      val sourcePath = Path.of(req.path).toAbsolutePath().normalize()
      val outDir = Path.of(req.outDir).toAbsolutePath().normalize()
      val explicitDesign = req.design?.takeIf { it.isNotBlank() }?.let(Path::of)
      val reqRepoRoot =
        req.repoRoot?.takeIf { it.isNotBlank() }?.let(Path::of)
          ?: ServerPaths.resolveRepoRoot(sourcePath)
      val state = boardStore.getOrCreateRepo(reqRepoRoot)
      boardStore.markActive(state)

      if (!Files.isRegularFile(sourcePath)) {
        return CoordinatorOutcome.Failure(
          404,
          ErrorEnvelope(error = "no_such_file", message = "No such file: $sourcePath"),
        )
      }

      val result =
        try {
          ReportRenderer.render(
            sourcePath = sourcePath,
            outDir = outDir,
            explicitDesign = explicitDesign,
            requestedViews = req.views,
            requestedScreens = req.screens,
            requestedBrightness = req.brightness,
            compile = { snap ->
              awaitOrReplaced(renderQueue.submitCompile(state.repoRoot, snap, QueuePriority.AGENT))
            },
            renderBatch = { entry, targets ->
              awaitOrReplaced(
                renderQueue.submitBatchReport(
                  entry = entry,
                  targets = targets,
                  outDir = outDir,
                  priority = QueuePriority.AGENT,
                ),
              )
            },
          )
        } catch (e: ServerReplacedException) {
          return serverReplacedFailure(e)
        } catch (e: SandboxWatchdogException) {
          return CoordinatorOutcome.Success(
            status = 200,
            payload =
              RenderResponse(
                ok = false,
                valid = false,
                pass = false,
                exitCode = ClientExitCode.FAILED,
                error = "timeout",
                messages = listOf(e.message ?: "Render timed out"),
              ),
          )
        }

      return CoordinatorOutcome.Success(
        status = 200,
        payload =
          RenderResponse(
            ok = result.ok,
            valid = result.valid,
            pass = result.pass,
            exitCode = result.exitCode,
            reportPath = result.reportPath?.toString(),
            error = result.error,
            messages = result.messages,
          ),
        afterSend = { maybeScheduleRecycle() },
      )
    } finally {
      inFlightChecks.decrementAndGet()
    }
  }

  fun tree(req: TreeRequest): CoordinatorOutcome<TreeResponse> {
    val sourcePath = Path.of(req.path).toAbsolutePath().normalize()
    val reqRepoRoot =
      req.repoRoot?.takeIf { it.isNotBlank() }?.let(Path::of)
        ?: ServerPaths.resolveRepoRoot(sourcePath)
    val state = boardStore.getOrCreateRepo(reqRepoRoot)
    if (!Files.isRegularFile(sourcePath)) {
      return CoordinatorOutcome.Failure(
        404,
        ErrorEnvelope(error = "no_such_file", message = "No such file: $sourcePath"),
      )
    }
    val snapshot = ContentHasher.snapshot(sourcePath)
    val compileEntry =
      try {
        awaitOrReplaced(renderQueue.submitCompile(state.repoRoot, snapshot, QueuePriority.AGENT))
      } catch (e: ServerReplacedException) {
        return serverReplacedFailure(e)
      } catch (e: SandboxWatchdogException) {
        return timeoutOutcome(e.message ?: "Compile timed out")
      }
    val meta =
      compileEntry.boardMeta
        ?: return CoordinatorOutcome.Failure(
          422,
          ErrorEnvelope(
            error = "compile_error",
            message = compileEntry.loaded.errors.joinToString("; ") { it.message },
          ),
        )
    val target =
      when (
        val resolved =
          TargetResolver.resolveSingleTarget(
            meta,
            req.direction,
            req.screen,
            req.overlay,
            req.view,
            req.brightness,
          )
      ) {
        is TargetResolution.Ok -> resolved.value
        is TargetResolution.Error ->
          return CoordinatorOutcome.Failure(
            400,
            ErrorEnvelope(error = resolved.code, message = resolved.message),
          )
      }

    val artifact =
      try {
        awaitOrReplaced(
          renderQueue.submitSingleRender(
            entry = compileEntry,
            direction = target.direction.name,
            screenId = target.screenId,
            prefix = target.prefix,
            overlayId = target.overlayId,
            view = target.view,
            densityScale = CheckExecutor.CHECK_DENSITY_SCALE,
            baseCheck = null,
            priority = QueuePriority.AGENT,
            writeFiles = false,
            includeFrame = false,
          ),
        )
      } catch (e: ServerReplacedException) {
        return serverReplacedFailure(e)
      } catch (e: SandboxWatchdogException) {
        return timeoutOutcome(e.message ?: "Tree render timed out")
      }
    val tree =
      artifact.tree
        ?: return CoordinatorOutcome.Failure(
          500,
          ErrorEnvelope(error = "render_failed", message = "Render produced no layout tree"),
        )
    val pruned = req.maxDepth?.let { pruneDepth(tree, it) } ?: tree
    return CoordinatorOutcome.Success(
      status = 200,
      payload =
        TreeResponse(
          ok = true,
          direction = target.direction.name,
          screen = target.screenId,
          overlay = target.overlayId,
          view = target.view.name,
          brightness = target.brightness,
          tree = pruned,
        ),
      afterSend = { maybeScheduleRecycle() },
    )
  }

  fun getSelection(requestedPath: String?): CoordinatorOutcome<SelectionResponse> {
    val activeRepo = boardStore.repoFor(null)
    val rawPath = requestedPath ?: activeRepo?.activeSourcePath?.toString()
    if (rawPath.isNullOrBlank()) {
      return CoordinatorOutcome.Success(
        404,
        SelectionResponse(
          ok = false,
          error = "no_selection",
          ask = "Click the element you mean on the preview board, then tell me to continue.",
        ),
      )
    }
    val sel = selectionStore.current(Path.of(rawPath))
    if (sel == null) {
      return CoordinatorOutcome.Success(
        404,
        SelectionResponse(
          ok = false,
          error = "no_selection",
          ask = "Click the element you mean on the preview board, then tell me to continue.",
        ),
      )
    }
    return CoordinatorOutcome.Success(200, SelectionResponse(ok = true, selection = sel))
  }

  fun recordBoardSelection(
    repoQuery: String?,
    req: BoardSelectionRequest,
  ): CoordinatorOutcome<SelectionResponse> {
    val requestedRepo =
      req.repo?.takeIf { it.isNotBlank() } ?: repoQuery?.takeIf { it.isNotBlank() }
    val state = boardStore.repoFor(requestedRepo)
    val targetPath =
      req.path?.takeIf { it.isNotBlank() }?.let(Path::of)
        ?: state?.activeSourcePath
        ?: return CoordinatorOutcome.Failure(
          409,
          ErrorEnvelope(error = "no_active_file", message = "No active exploration loaded"),
        )
    val saved =
      selectionStore.record(
        targetPath,
        NodeSelection(
          file = req.file,
          line = req.line,
          callName = req.callName,
          callChain = req.callChain,
          direction = req.direction,
          screen = req.screen,
          overlay = req.overlay,
          view = req.view,
          brightness = req.brightness,
          bounds = req.bounds,
          contentHash = req.contentHash,
          selectedAt = System.currentTimeMillis(),
        ),
      )
    return CoordinatorOutcome.Success(200, SelectionResponse(ok = true, selection = saved))
  }

  fun getBoardPayload(requestedRepoId: String?): BoardPayload? =
    boardStore.getBoardPayload(requestedRepoId)

  fun refreshOnSseSubscribe(requestedRepoId: String?) {
    val state = boardStore.resolveOrRestoreRepo(requestedRepoId)
    val activeSrc = state?.activeSourcePath
    if (state != null && activeSrc != null) {
      handleFileChanged(state, activeSrc, state.activeDesignPath)
    }
  }

  fun boardRender(
    repoQuery: String?,
    req: BoardRenderRequest,
  ): CoordinatorOutcome<BoardRenderResponse> {
    val requestedRepo =
      req.repo?.takeIf { it.isNotBlank() } ?: repoQuery?.takeIf { it.isNotBlank() }
    val state = boardStore.resolveOrRestoreRepo(requestedRepo)
    val sourcePath = state?.activeSourcePath
    var entry =
      if (state != null && sourcePath != null) {
        renderQueue.latestCompiled(state.repoRoot, sourcePath)
      } else {
        null
      }
    if (state != null && sourcePath != null && entry == null && Files.isRegularFile(sourcePath)) {
      val snapshot = ContentHasher.snapshot(sourcePath, state.activeDesignPath)
      entry =
        try {
          awaitOrReplaced(
            renderQueue.submitCompile(state.repoRoot, snapshot, QueuePriority.BOARD_FOCUS),
          )
        } catch (e: ServerReplacedException) {
          return serverReplacedFailure(e)
        } catch (e: SandboxWatchdogException) {
          return timeoutOutcome(e.message ?: "Compile timed out")
        }
      if (entry.boardMeta == null || entry.loaded.errors.isNotEmpty()) {
        val errMsg =
          entry.loaded.errors
            .joinToString("; ") { it.message }
            .ifBlank { "Compilation failed for $sourcePath" }
        return CoordinatorOutcome.Failure(
          409,
          ErrorEnvelope(error = "no_compiled_board", message = errMsg),
        )
      }
    }
    val meta = entry?.boardMeta
    if (state == null || entry == null || meta == null) {
      return CoordinatorOutcome.Failure(
        409,
        ErrorEnvelope(
          error = "no_compiled_board",
          message = "Run android-design-preview check before rendering on the board",
        ),
      )
    }
    val target =
      when (
        val resolved =
          TargetResolver.resolveSingleTarget(
            meta,
            req.direction,
            req.screen,
            req.overlay,
            req.view,
            req.brightness,
          )
      ) {
        is TargetResolution.Ok -> resolved.value
        is TargetResolution.Error ->
          return CoordinatorOutcome.Failure(
            400,
            ErrorEnvelope(error = resolved.code, message = resolved.message),
          )
      }

    val variantOverride =
      req.variant?.let { wire ->
        PaletteVariant.fromWire(wire)
          ?: return CoordinatorOutcome.Failure(
            400,
            ErrorEnvelope(error = "invalid_variant", message = "Unknown variant '$wire'"),
          )
      }
    val hasThemeOverride = req.seed != null || req.variant != null
    val darkOverride = if (entry.surface == BoardSurface.Phone) target.brightness.isDark else null
    val artifact =
      try {
        if (!hasThemeOverride) {
          awaitOrReplaced(
            renderQueue.submitSingleRender(
              entry = entry,
              direction = target.direction.name,
              screenId = target.screenId,
              prefix = target.prefix,
              overlayId = target.overlayId,
              view = target.view,
              densityScale = CheckExecutor.CHECK_DENSITY_SCALE,
              baseCheck = null,
              priority = QueuePriority.BOARD_FOCUS,
              writeFiles = false,
              includeFrame = true,
            ),
          )
        } else {
          awaitOrReplaced(
            renderQueue.renderOverride(
              entry = entry,
              direction = target.direction.name,
              screenId = target.screenId,
              prefix = target.prefix,
              overlayId = target.overlayId,
              view = target.view,
              densityScale = CheckExecutor.CHECK_DENSITY_SCALE,
              includeFrame = true,
              seedOverride = req.seed,
              variantOverride = variantOverride?.wire,
              darkOverride = darkOverride,
            ),
          )
        }
      } catch (e: ServerReplacedException) {
        return serverReplacedFailure(e)
      } catch (e: SandboxWatchdogException) {
        return timeoutOutcome(e.message ?: "Board render timed out")
      }

    liveUpdates.scheduleAsync(
      entry = entry,
      update =
        LivePreviewUpdate(
          direction = target.direction.name,
          screenId = target.screenId,
          overlayId = target.overlayId,
          darkOverride = darkOverride,
          seedOverride = req.seed,
          variantOverride = variantOverride?.wire,
        ),
    )

    return CoordinatorOutcome.Success(
      200,
      boardStore.toBoardRenderResponse(artifact, entry.contentHash, renderQueue.compileCount),
    )
  }

  fun boardFocus(repoQuery: String?, req: BoardFocusRequest) {
    val state = boardStore.repoForFocus(repoQuery, req)
    val latestEntry = state.activeSourcePath?.let { renderQueue.latestCompiled(state.repoRoot, it) }
    val resolvedBrightness =
      req.brightness ?: latestEntry?.surface?.spec?.defaultBrightness ?: Brightness.Light
    val defaultScreen =
      latestEntry?.boardMeta?.directions?.firstOrNull { it.name == req.direction }?.startScreen
        ?: ""
    state.currentFocus =
      TargetAddress(
        direction = req.direction,
        screen = req.screen?.takeIf { it.isNotBlank() } ?: defaultScreen,
        overlay = req.overlay?.takeIf { it.isNotBlank() },
        view = req.view,
        brightness = resolvedBrightness,
      )
    latestEntry?.let { entry ->
      liveUpdates.scheduleAsync(
        entry = entry,
        update =
          LivePreviewUpdate(
            direction = req.direction,
            screenId = req.screen?.takeIf { it.isNotBlank() },
            overlayId = req.overlay?.takeIf { it.isNotBlank() },
            darkOverride =
              if (entry.surface == BoardSurface.Phone && req.brightness != null) {
                req.brightness.isDark
              } else {
                null
              },
          ),
      )
    }
  }

  fun liveUpdate(req: LiveFocusRequest): CoordinatorOutcome<LiveFocusResponse> {
    val targetPath =
      req.path?.takeIf { it.isNotBlank() }?.let { Path.of(it).toAbsolutePath().normalize() }
    val state =
      when {
        !req.repoRoot.isNullOrBlank() -> boardStore.getOrCreateRepo(Path.of(req.repoRoot))
        targetPath != null -> boardStore.resolveRepoForSource(targetPath)
        else -> boardStore.repoFor(null) ?: boardStore.getOrCreateRepo(defaultRepoRoot)
      }
    boardStore.markActive(state)

    val src = targetPath ?: state.activeSourcePath
    val entry = src?.let { renderQueue.latestCompiled(state.repoRoot, it) }
    val liveUpdate =
      if (entry != null && entry.boardMeta != null) {
        val dir =
          req.direction
            ?: state.currentFocus?.direction
            ?: entry.boardMeta.directions.firstOrNull()?.name
        val screen =
          req.screen
            ?: state.currentFocus?.screen
            ?: entry.boardMeta.directions.firstOrNull { it.name == dir }?.startScreen
        val ov = req.overlay ?: state.currentFocus?.overlay
        LivePreviewUpdate(direction = dir, screenId = screen, overlayId = ov)
      } else {
        null
      }

    if (req.startLive) {
      return when (
        val started =
          liveUpdates.startSession(
            serial = req.serial,
            avd = req.avd,
            entry = entry,
            update = liveUpdate,
          )
      ) {
        is LiveSessionStartResult.Failed -> {
          val httpStatus =
            when (started.exitCode) {
              ClientExitCode.USAGE -> 400
              ClientExitCode.NOT_READY -> 503
              else -> 500
            }
          CoordinatorOutcome.Failure(
            httpStatus,
            ErrorEnvelope(error = started.error, message = started.message),
          )
        }
        is LiveSessionStartResult.Ready ->
          CoordinatorOutcome.Success(
            200,
            LiveFocusResponse(
              ok = true,
              repoId = state.repoId,
              boardUrl = boardUrl(state.repoRoot),
              deviceSerial = started.serial,
              adbForwardPort = started.forwardPort,
            ),
          )
      }
    }

    if (liveUpdates.isActive && entry != null && liveUpdate != null) {
      liveUpdates.runSync(entry = entry, update = liveUpdate)
    }
    return CoordinatorOutcome.Success(
      200,
      LiveFocusResponse(
        ok = true,
        repoId = state.repoId,
        boardUrl = boardUrl(state.repoRoot),
        deviceSerial = liveUpdates.deviceSerial,
        adbForwardPort = liveUpdates.adbForwardPort,
      ),
    )
  }

  /** Trigger a file-change cycle directly (used by [FileWatcher] and tests). */
  fun handleFileChanged(sourcePath: Path, designPath: Path?) {
    handleFileChanged(boardStore.resolveRepoForSource(sourcePath), sourcePath, designPath)
  }

  private fun handleSpeculativePrecompile(
    state: RepoState,
    sourcePath: Path,
    designPath: Path?,
  ) {
    if (closed.get() || replacementSignal.isDone) return
    val normSource = sourcePath.toAbsolutePath().normalize()
    val snapshot = ContentHasher.snapshot(normSource, designPath)
    if (
      renderQueue.latestCompiled(state.repoRoot, normSource)?.contentHash == snapshot.contentHash
    ) {
      return
    }
    renderQueue.cancelStaleJobs(state.repoRoot, normSource, snapshot.contentHash)
    renderQueue.submitCompile(state.repoRoot, snapshot, QueuePriority.SPECULATIVE)
  }

  private fun handleFileChanged(
    state: RepoState,
    sourcePath: Path,
    designPath: Path?,
  ) {
    if (closed.get() || replacementSignal.isDone) return
    val normSource = sourcePath.toAbsolutePath().normalize()
    val snapshot = ContentHasher.snapshot(normSource, designPath)
    val fileKey = normSource.toString()
    if (state.lastBoardQueuedHash[fileKey] == snapshot.contentHash) return

    val latest = renderQueue.latestCompiled(state.repoRoot, normSource)
    timeoutLedger.clearIfHashChanged(state.repoRoot, snapshot.contentHash)
    renderQueue.cancelStaleJobs(state.repoRoot, normSource, snapshot.contentHash)
    boardStore.broadcastStale(
      repoId = state.repoId,
      contentHash = snapshot.contentHash,
      sourcePath = fileKey,
      views = boardStore.buildStaleViewRefs(latest),
    )

    renderQueue.submitCompile(state.repoRoot, snapshot, QueuePriority.BOARD_FOCUS).whenComplete {
      compiledEntry,
      err ->
      if (err != null || compiledEntry == null) {
        if (!renderQueue.isCurrentHash(state.repoRoot, normSource, snapshot.contentHash)) {
          return@whenComplete
        }
        boardStore.broadcastError(state.repoId, err?.message ?: "Recompile failed")
        return@whenComplete
      }
      if (!renderQueue.isCurrentHash(state.repoRoot, normSource, compiledEntry.contentHash)) {
        return@whenComplete
      }
      enqueueBoardRenders(state, compiledEntry, overallPass = null)
    }
  }

  private fun enqueueBoardRenders(
    state: RepoState,
    compiledEntry: CompileEntry,
    overallPass: Boolean?,
  ) {
    val normSource = compiledEntry.sourcePath.toAbsolutePath().normalize()
    val fileKey = normSource.toString()
    if (!renderQueue.isCurrentHash(state.repoRoot, normSource, compiledEntry.contentHash)) return
    state.lastBoardQueuedHash[fileKey] = compiledEntry.contentHash

    val meta = compiledEntry.boardMeta
    if (meta == null || compiledEntry.loaded.errors.isNotEmpty()) {
      boardStore.publishBoard(
        state = state,
        entry = compiledEntry,
        artifacts = emptyList(),
        staleViews = emptyList(),
        compileCount = renderQueue.compileCount,
        overallPass = false,
      )
      maybeScheduleRecycle()
      return
    }
    val allTargets = TargetResolver.enumerateBoardTargets(meta)
    val focus = state.currentFocus
    val ordered =
      if (focus != null) {
        val (focused, rest) =
          allTargets.partition { t ->
            t.direction == focus.direction &&
              (focus.screen.isBlank() || t.screenId == focus.screen) &&
              t.overlayId == focus.overlay &&
              t.view.name == focus.view &&
              t.brightness == focus.brightness
          }
        focused.map { it to QueuePriority.BOARD_FOCUS } +
          rest.map { it to QueuePriority.BOARD_REMAINDER }
      } else {
        val firstTarget = allTargets.firstOrNull()
        allTargets.map { target ->
          val prio =
            if (target == firstTarget) QueuePriority.BOARD_FOCUS else QueuePriority.BOARD_REMAINDER
          target to prio
        }
      }
    val staleRefs = ordered.map { (t, _) -> t.address }
    val existing2x = renderQueue.completedBoardArtifacts(state.repoRoot, normSource).values.toList()
    boardStore.publishBoard(
      state = state,
      entry = compiledEntry,
      artifacts = existing2x,
      staleViews = staleRefs,
      compileCount = renderQueue.compileCount,
      overallPass = overallPass,
    )

    ordered.forEachIndexed { idx, (target, prio) ->
      val fut =
        renderQueue.submitSingleRender(
          entry = compiledEntry,
          direction = target.direction,
          screenId = target.screenId,
          prefix = target.prefix,
          overlayId = target.overlayId,
          view = target.view,
          densityScale = CheckExecutor.CHECK_DENSITY_SCALE,
          baseCheck = null,
          priority = prio,
          writeFiles = false,
          includeFrame = true,
        )
      if (idx == 0) {
        fut.whenComplete { _, _ -> maybeScheduleRecycle() }
      }
    }
    if (ordered.isEmpty()) maybeScheduleRecycle()
  }

  private fun handleViewRendered(
    repoRoot: Path,
    sourcePath: Path,
    contentHash: String,
    artifact: RenderArtifact,
  ) {
    val tree = artifact.tree
    if (tree != null && Files.isRegularFile(sourcePath)) {
      val lines =
        try {
          Files.readAllLines(sourcePath)
        } catch (_: Exception) {
          emptyList()
        }
      selectionStore.reResolve(
        sourcePath = sourcePath,
        newContentHash = contentHash,
        direction = artifact.direction,
        screen = artifact.screen,
        overlay = artifact.overlay,
        view = artifact.view.name,
        brightness = artifact.view.brightness,
        tree = tree,
        sourceLines = lines,
      )
    }
    boardStore.mergeRenderedView(repoRoot, contentHash, artifact, renderQueue.compileCount)
  }

  private fun handleWatchdogTimeout(job: Watchdog.ActiveJob) {
    timeoutLedger.recordWatchdogTimeout(job)
    runCatching { executor.abortActiveJob() }
    job.jobThread.interrupt()
    val state = boardStore.repoForJob(job.repoRoot)
    boardStore.broadcastError(
      state?.repoId,
      "Timed out after ${job.budgetMs} ms (${job.scope}). Worker restarted; edit and save to retry.",
    )
  }

  private fun handleWatchdogHalt(job: Watchdog.ActiveJob) {
    val state = boardStore.repoForJob(job.repoRoot)
    val restartCmd =
      state?.activeSourcePath?.let { "android-design-preview open $it" }
        ?: "android-design-preview open <file>"
    boardStore.broadcastHalted(job.contentHash, job.scope, restartCmd)
  }

  private fun maybeScheduleRecycle() {
    if (
      renderQueue.compileCount >= maxCompilesBeforeRecycle &&
        recycleScheduled.compareAndSet(false, true)
    ) {
      boardStore.broadcastRecycling()
      onRecycleRequested()
    }
  }

  private fun <T> awaitOrReplaced(future: CompletableFuture<T>): T =
    try {
      CompletableFuture.anyOf(future, replacementSignal).get()
      if (replacementSignal.isDone) {
        throw ServerReplacedException(replacementSignal.getNow("new"))
      }
      future.get()
    } catch (e: ExecutionException) {
      when (val cause = e.cause) {
        is ServerReplacedException -> throw cause
        is RuntimeException -> throw cause
        is Error -> throw cause
        else -> throw e
      }
    }

  private fun pruneDepth(tree: LayoutTree, maxDepth: Int): LayoutTree {
    if (maxDepth < 0) return tree.copy(nodes = emptyList())
    val depthById = HashMap<String, Int>(tree.nodes.size)
    val childrenByParent = tree.nodes.groupBy { it.parent }
    val q = ArrayDeque<Pair<LayoutNode, Int>>()
    childrenByParent[null].orEmpty().forEach { q += it to 0 }
    while (q.isNotEmpty()) {
      val (node, depth) = q.removeFirst()
      depthById[node.id] = depth
      childrenByParent[node.id].orEmpty().forEach { child -> q += child to (depth + 1) }
    }
    return tree.copy(nodes = tree.nodes.filter { (depthById[it.id] ?: 0) <= maxDepth })
  }

  private fun timeoutOutcome(message: String): CoordinatorOutcome.Failure =
    CoordinatorOutcome.Failure(504, ErrorEnvelope(error = "timeout", message = message))

  private fun serverReplacedFailure(e: ServerReplacedException): CoordinatorOutcome.Failure =
    CoordinatorOutcome.Failure(
      409,
      ErrorEnvelope(
        error = "server_replaced",
        message = "replaced by v${e.replacedByVersion}, rerun",
      ),
    )
}
