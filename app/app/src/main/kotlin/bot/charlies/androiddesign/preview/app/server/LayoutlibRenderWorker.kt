package bot.charlies.androiddesign.preview.app.server

import bot.charlies.androiddesign.preview.app.android.AndroidExplorationCompiler
import bot.charlies.androiddesign.preview.domain.bootstrap.BootstrapMeta
import bot.charlies.androiddesign.preview.domain.image.FastPngEncoder
import bot.charlies.androiddesign.preview.model.Brightness
import bot.charlies.androiddesign.preview.model.ClassBundleCodec
import bot.charlies.androiddesign.preview.model.ValidationError
import bot.charlies.androiddesign.preview.model.WorkerBatchRequest
import bot.charlies.androiddesign.preview.model.WorkerBatchWireResult
import bot.charlies.androiddesign.preview.model.WorkerCompileRequest
import bot.charlies.androiddesign.preview.model.WorkerCompileWireResult
import bot.charlies.androiddesign.preview.model.WorkerPipeCodec
import bot.charlies.androiddesign.preview.model.WorkerRenderTarget
import bot.charlies.androiddesign.preview.model.WorkerWireFrame
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.ArrayDeque
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.io.path.exists

/**
 * [RenderWorker] that runs a child JVM hosting layoutlib (`LayoutlibWorkerMainKt`) over stdin and
 * stdout using [WorkerPipeCodec] frames, with no Android device or D8 step.
 */
class LayoutlibRenderWorker(
  private val meta: BootstrapMeta,
  private val env: Map<String, String> = System.getenv(),
  private val batchTimeoutMs: Long = DEFAULT_BATCH_TIMEOUT_MS,
  private val controlTimeoutMs: Long = DEFAULT_CONTROL_TIMEOUT_MS,
  private val compileTimeoutMs: Long = DEFAULT_COMPILE_TIMEOUT_MS,
  private val engineIdleTimeoutMs: Long = resolveEngineIdleTimeoutMs(env),
  private val clockNanos: () -> Long = System::nanoTime,
  private val workerCommandFactory: (BootstrapMeta) -> List<String> = { m ->
    defaultWorkerCommand(m, env)
  },
) : RenderWorker {
  override val name: String = RuntimeIdentity.BACKEND_LAYOUTLIB

  private class WorkerProcess(
    val process: Process,
    val out: DataOutputStream,
    val inp: DataInputStream,
    val stderrLines: ArrayDeque<String>,
    val preloadedHashes: MutableSet<String> = HashSet(),
    @Volatile var hasCompiled: Boolean = false,
  ) {
    fun pid(): Long = process.pid()

    fun isAlive(): Boolean = process.isAlive

    fun tailSummary(): String =
      synchronized(stderrLines) { stderrLines.joinToString("\n") }.takeLast(1200)
  }

  private val lock = Any()
  private val ioThreadCounter = AtomicInteger(0)
  private val ioExecutor = Executors.newCachedThreadPool { r ->
    Thread(r, "layoutlib-worker-io-${ioThreadCounter.incrementAndGet()}").apply {
      isDaemon = true
    }
  }
  private val idleExecutor =
    if (engineIdleTimeoutMs > 0L) {
      Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "layoutlib-worker-idle").apply { isDaemon = true }
      }
    } else {
      null
    }

  @Volatile private var activeProcess: WorkerProcess? = null
  @Volatile private var closed = false
  private var inFlightOps: Int = 0
  private var lastUsedNanos: Long = clockNanos()
  private val activeIoFuture = AtomicReference<Future<*>?>(null)
  private val activeAborted = AtomicBoolean(false)

  init {
    if (idleExecutor != null) {
      val periodMs = (engineIdleTimeoutMs / 4L).coerceIn(50L, 15_000L)
      idleExecutor.scheduleWithFixedDelay(
        { runCatching { reapIdleWorkerIfNeeded() } },
        periodMs,
        periodMs,
        TimeUnit.MILLISECONDS,
      )
    }
  }

  override val isEngineWarm: Boolean
    get() = activeProcess?.takeIf { it.isAlive() } != null

  override val isCompileCold: Boolean
    get() = activeProcess?.let { !it.isAlive() || !it.hasCompiled } ?: true

  override fun prepare() {
    synchronized(lock) {
      check(!closed) { "LayoutlibRenderWorker is closed" }
      activeAborted.set(false)
      inFlightOps++
      try {
        val proc = ensureWorkerAliveLocked()
        try {
          val ping =
            runWithTimeout(proc, controlTimeoutMs, "PING") {
              WorkerPipeCodec.writePingRequest(proc.out)
              WorkerPipeCodec.readPingResponse(proc.inp)
            }
          check(ping.ok) { "Layoutlib worker PING returned ok=false" }
        } catch (t: Throwable) {
          killAndClearLocked(proc)
          throw t
        }
      } finally {
        inFlightOps--
        lastUsedNanos = clockNanos()
      }
    }
  }

  override fun compile(snapshot: ContentHasher.Snapshot): WorkerCompileResult {
    activeAborted.set(false)
    return when (
      val preparedOutcome =
        AndroidExplorationCompiler.prepareSource(
          sourcePath = snapshot.sourcePath,
          explicitDesign = snapshot.designPath,
          snapshot = snapshot,
        )
    ) {
      is AndroidExplorationCompiler.PreparedSourceOutcome.Failed ->
        WorkerCompileResult.Failed(
          sourcePath = snapshot.sourcePath,
          designPath = preparedOutcome.designPath,
          designTheme = preparedOutcome.designTheme,
          compileMs = preparedOutcome.prepareMs,
          errors = preparedOutcome.errors,
        )
      is AndroidExplorationCompiler.PreparedSourceOutcome.Ready -> {
        val prepared = preparedOutcome.prepared
        val compileStartNs = clockNanos()
        val wire =
          try {
            compileAndPreloadWithRetry(
              WorkerCompileRequest(
                fileName = prepared.sourceFile,
                sourceText = prepared.sourceText,
              ),
            )
          } catch (e: SandboxWatchdogException) {
            throw e
          } catch (t: Throwable) {
            return WorkerCompileResult.Failed(
              sourcePath = prepared.sourcePath,
              designPath = prepared.designPath,
              designTheme = prepared.designTheme,
              compileMs = prepared.prepareMs + ((clockNanos() - compileStartNs) / NANOS_PER_MS),
              errors =
                listOf(
                  ValidationError(
                    prepared.sourceFile,
                    "Layoutlib compile failed: ${t.message ?: t::class.simpleName}",
                  ),
                ),
            )
          }

        val resp = wire.response
        val totalCompileMs = prepared.prepareMs + resp.compileMs
        val boardMeta = resp.boardMeta
        val bundleBytes = wire.classBundle
        if (!resp.ok || boardMeta == null || bundleBytes == null) {
          val errors =
            resp.errors.ifEmpty {
              listOf(
                ValidationError(
                  prepared.sourceFile,
                  resp.error ?: "Layoutlib worker COMPILE_AND_PRELOAD returned no board metadata",
                ),
              )
            }
          return WorkerCompileResult.Failed(
            sourcePath = prepared.sourcePath,
            designPath = prepared.designPath,
            designTheme = prepared.designTheme,
            compileMs = totalCompileMs,
            errors = errors,
            boardTheme = resp.boardTheme,
          )
        }

        val classBytes = ClassBundleCodec.decode(bundleBytes)
        val classHash = resp.classHash.ifBlank { ContentHasher.sha256Hex(bundleBytes) }
        val compiledData =
          CompiledBoardData(
            sourceFile = prepared.sourceFile,
            sourceText = prepared.sourceText,
            entryClass = resp.entryClass,
            classBytes = classBytes,
            classBundleBytes = bundleBytes,
            classHash = classHash,
            explorationDir = prepared.sourcePath.parent,
            assetMap = prepared.assetMap,
            assetBlobs = prepared.assetBlobs,
            boardTheme = resp.boardTheme,
          )
        WorkerCompileResult.Ready(
          sourcePath = prepared.sourcePath,
          designPath = prepared.designPath,
          designTheme = prepared.designTheme,
          compileMs = totalCompileMs,
          boardMeta = boardMeta,
          boardTheme = resp.boardTheme,
          compiledData = compiledData,
        )
      }
    }
  }

  override fun renderTargets(
    entry: CompileEntry,
    targets: List<WorkerRenderTarget>,
    stageRoot: Path,
  ): WorkerBatchResult {
    val data =
      checkNotNull(entry.compiledData) { "Missing CompiledBoardData for ${entry.sourcePath}" }
    val request =
      WorkerBatchRequest(
        classHash = data.classHash,
        entryClass = data.entryClass,
        sourceFile = data.sourceFile,
        sourceText = data.sourceText,
        designTheme = entry.loaded.designTheme,
        targets = targets,
        timeoutMs = batchTimeoutMs,
        explorationDir = data.explorationDir?.toString(),
      )

    val batchWire =
      synchronized(lock) {
        if (closed) {
          return WorkerBatchResult(ok = false, error = "LayoutlibRenderWorker is closed")
        }
        activeAborted.set(false)
        inFlightOps++
        try {
          val proc =
            try {
              ensureWorkerAliveLocked()
            } catch (t: Throwable) {
              return WorkerBatchResult(
                ok = false,
                error = "Failed spawning layoutlib worker: ${t.message ?: t::class.simpleName}",
              )
            }

          val initialWireBytes =
            if (data.classHash in proc.preloadedHashes) null else data.classBundleBytes
          var attempt = sendBatchOnceLocked(proc, initialWireBytes, data.entryClass, request)
          var result =
            when (attempt) {
              is BatchWireAttempt.Failed ->
                return WorkerBatchResult(ok = false, error = attempt.error)
              is BatchWireAttempt.Completed -> attempt.wire
            }
          if (
            !result.response.ok &&
              initialWireBytes == null &&
              "not preloaded" in result.response.error.orEmpty()
          ) {
            proc.preloadedHashes.remove(data.classHash)
            attempt = sendBatchOnceLocked(proc, data.classBundleBytes, data.entryClass, request)
            result =
              when (attempt) {
                is BatchWireAttempt.Failed ->
                  return WorkerBatchResult(ok = false, error = attempt.error)
                is BatchWireAttempt.Completed -> attempt.wire
              }
          }

          if (result.response.ok) {
            proc.preloadedHashes.add(data.classHash)
          }
          if (result.response.recycleRecommended) {
            closeProcessLocked(proc)
            if (activeProcess === proc) activeProcess = null
            runCatching { ensureWorkerAliveLocked() }
          }
          result
        } finally {
          inFlightOps--
          lastUsedNanos = clockNanos()
        }
      }

    val resp = batchWire.response
    val framesByKey = HashMap<FrameKey, WorkerWireFrame>(batchWire.frames.size * 2)
    for (frame in batchWire.frames) {
      framesByKey[
        FrameKey(
          frame.direction,
          frame.screen,
          frame.overlayId,
          frame.viewName,
          frame.brightness,
          frame.isEndFrame,
        )] = frame
    }

    val outputs =
      resp.results.map { res ->
        val mainFrame =
          framesByKey[
              FrameKey(
                res.direction,
                res.screen,
                res.overlayId,
                res.viewName,
                res.brightness,
                false,
              )]
            ?.toPngWorkerFrame()
        val endFrame =
          framesByKey[
              FrameKey(
                res.direction,
                res.screen,
                res.overlayId,
                res.viewName,
                res.brightness,
                true,
              )]
            ?.toPngWorkerFrame()
        WorkerTargetOutput(
          direction = res.direction,
          screen = res.screen,
          viewName = res.viewName,
          overlayId = res.overlayId,
          brightness = res.brightness,
          renderMs = res.renderMs.toLong(),
          tree = res.tree,
          endTree = res.endTree,
          frame = mainFrame,
          endFrame = endFrame,
          error = res.error,
        )
      }

    return WorkerBatchResult(
      ok = resp.ok,
      renderTotalMs = resp.renderTotalMs.toLong(),
      error = resp.error,
      targets = outputs,
    )
  }

  override fun abortActiveJob() {
    activeAborted.set(true)
    activeIoFuture.getAndSet(null)?.cancel(true)
    val proc = activeProcess
    if (proc != null) {
      runCatching { proc.process.destroyForcibly() }
      runCatching { proc.out.close() }
      runCatching { proc.inp.close() }
    }
  }

  override fun close() {
    synchronized(lock) {
      if (closed) return
      closed = true
      activeProcess?.let { proc ->
        closeProcessLocked(proc)
        activeProcess = null
      }
    }
    idleExecutor?.shutdownNow()
    ioExecutor.shutdownNow()
  }

  internal fun reapIdleWorkerIfNeeded() {
    if (engineIdleTimeoutMs <= 0L) return
    synchronized(lock) {
      if (closed || inFlightOps > 0) return
      val proc = activeProcess ?: return
      val idleMs = (clockNanos() - lastUsedNanos) / NANOS_PER_MS
      if (idleMs < engineIdleTimeoutMs) return
      activeProcess = null
      closeProcessLocked(proc)
    }
  }

  internal fun currentWorkerPid(): Long? = activeProcess?.takeIf { it.isAlive() }?.pid()

  private sealed interface BatchWireAttempt {
    data class Completed(val wire: WorkerBatchWireResult) : BatchWireAttempt

    data class Failed(val error: String) : BatchWireAttempt
  }

  private fun sendBatchOnceLocked(
    proc: WorkerProcess,
    wireBytes: ByteArray?,
    entryClass: String,
    request: WorkerBatchRequest,
  ): BatchWireAttempt {
    return try {
      val res =
        runWithTimeout(proc, batchTimeoutMs, "RENDER_BATCH") {
          WorkerPipeCodec.writeRenderBatchRequest(proc.out, wireBytes, entryClass, request)
          WorkerPipeCodec.readRenderBatchResponse(proc.inp)
        }
      BatchWireAttempt.Completed(res)
    } catch (timeout: TimeoutException) {
      killAndClearLocked(proc)
      runCatching { ensureWorkerAliveLocked() }
      BatchWireAttempt.Failed(
        timeout.message ?: "Layoutlib render batch timed out after ${batchTimeoutMs}ms",
      )
    } catch (t: Throwable) {
      if (activeAborted.get()) {
        killAndClearLocked(proc)
        throw SandboxWatchdogException("Layoutlib worker aborted after watchdog timeout")
      }
      val tail = proc.tailSummary()
      killAndClearLocked(proc)
      val detail = buildString {
        append(t.message ?: t::class.simpleName ?: "Worker communication failed")
        if (tail.isNotBlank()) {
          append("\nworker stderr:\n")
          append(tail)
        }
      }
      BatchWireAttempt.Failed(detail)
    }
  }

  private fun compileAndPreloadWithRetry(request: WorkerCompileRequest): WorkerCompileWireResult {
    synchronized(lock) {
      check(!closed) { "LayoutlibRenderWorker is closed" }
      inFlightOps++
      try {
        var lastError: Throwable? = null
        for (attempt in 0..1) {
          val proc = ensureWorkerAliveLocked()
          try {
            val wire =
              runWithTimeout(proc, compileTimeoutMs, "COMPILE_AND_PRELOAD") {
                WorkerPipeCodec.writeCompileAndPreloadRequest(proc.out, request)
                WorkerPipeCodec.readCompileAndPreloadResponse(proc.inp)
              }
            if (wire.response.ok) {
              proc.hasCompiled = true
              if (wire.response.classHash.isNotBlank()) {
                proc.preloadedHashes.add(wire.response.classHash)
              }
            }
            return wire
          } catch (t: Throwable) {
            lastError = t
            killAndClearLocked(proc)
            if (activeAborted.get()) {
              throw SandboxWatchdogException("Layoutlib worker aborted after watchdog timeout")
            }
            if (t is TimeoutException || attempt == 1) throw t
          }
        }
        throw checkNotNull(lastError)
      } finally {
        inFlightOps--
        lastUsedNanos = clockNanos()
      }
    }
  }

  private fun ensureWorkerAliveLocked(): WorkerProcess {
    val existing = activeProcess
    if (existing != null && existing.isAlive()) {
      return existing
    }
    if (existing != null) {
      killAndClearLocked(existing)
    }
    val cmd = workerCommandFactory(meta)
    val pb = ProcessBuilder(cmd)
    val proc = pb.start()
    val stderrLines = ArrayDeque<String>(STDERR_TAIL_LIMIT)
    val stderrThread =
      Thread(
        {
          runCatching {
            proc.errorStream.bufferedReader(Charsets.UTF_8).use { reader ->
              while (true) {
                val line = reader.readLine() ?: break
                synchronized(stderrLines) {
                  if (stderrLines.size >= STDERR_TAIL_LIMIT) {
                    stderrLines.removeFirst()
                  }
                  stderrLines.addLast(line)
                }
              }
            }
          }
        },
        "layoutlib-worker-stderr-${proc.pid()}",
      )
    stderrThread.isDaemon = true
    stderrThread.start()

    val wrapped =
      WorkerProcess(
        process = proc,
        out = DataOutputStream(BufferedOutputStream(proc.outputStream, IO_BUFFER_BYTES)),
        inp = DataInputStream(BufferedInputStream(proc.inputStream, IO_BUFFER_BYTES)),
        stderrLines = stderrLines,
      )
    activeProcess = wrapped
    lastUsedNanos = clockNanos()
    return wrapped
  }

  private fun <T> runWithTimeout(
    proc: WorkerProcess,
    timeoutMs: Long,
    opName: String,
    block: () -> T,
  ): T {
    val future = ioExecutor.submit(Callable { block() })
    activeIoFuture.set(future)
    return try {
      future.get(timeoutMs, TimeUnit.MILLISECONDS)
    } catch (e: TimeoutException) {
      future.cancel(true)
      val tail = proc.tailSummary()
      val msg = buildString {
        append("Layoutlib worker $opName timed out after ${timeoutMs}ms")
        if (tail.isNotBlank()) {
          append("\nworker stderr:\n")
          append(tail)
        }
      }
      throw TimeoutException(msg)
    } catch (e: java.util.concurrent.ExecutionException) {
      throw e.cause ?: e
    } finally {
      activeIoFuture.compareAndSet(future, null)
    }
  }

  private fun closeProcessLocked(proc: WorkerProcess) {
    runCatching { proc.out.close() }
    val exited =
      try {
        proc.process.waitFor(GRACEFUL_EXIT_WAIT_MS, TimeUnit.MILLISECONDS)
      } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        false
      }
    if (!exited && proc.process.isAlive) {
      proc.process.destroy()
      val terminated =
        try {
          proc.process.waitFor(500, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
          Thread.currentThread().interrupt()
          false
        }
      if (!terminated && proc.process.isAlive) {
        proc.process.destroyForcibly()
        runCatching { proc.process.waitFor(500, TimeUnit.MILLISECONDS) }
      }
    }
    runCatching { proc.inp.close() }
  }

  private fun killAndClearLocked(proc: WorkerProcess) {
    if (activeProcess === proc) activeProcess = null
    if (proc.process.isAlive) {
      proc.process.destroyForcibly()
    }
    runCatching { proc.out.close() }
    runCatching { proc.inp.close() }
    runCatching { proc.process.waitFor(1_000, TimeUnit.MILLISECONDS) }
  }

  private fun WorkerWireFrame.toPngWorkerFrame(): WorkerFrame? {
    if (payload.isEmpty() || widthPx <= 0 || heightPx <= 0) return null
    val png = FastPngEncoder.encodeFast(widthPx, heightPx, payload)
    return WorkerFrame(bytes = png)
  }

  private data class FrameKey(
    val direction: String,
    val screen: String,
    val overlayId: String?,
    val viewName: String,
    val brightness: Brightness,
    val isEndFrame: Boolean,
  )

  companion object {
    const val WORKER_MAIN_CLASS = "bot.charlies.androiddesign.preview.render.LayoutlibWorkerMainKt"
    const val JAVA_21_PROP = "adp.java21.bin"
    const val DEFAULT_ENGINE_IDLE_TIMEOUT_MS = 10L * 60L * 1000L
    private const val DEFAULT_BATCH_TIMEOUT_MS = 20_000L
    private const val DEFAULT_CONTROL_TIMEOUT_MS = 15_000L
    private const val DEFAULT_COMPILE_TIMEOUT_MS = 35_000L
    private const val GRACEFUL_EXIT_WAIT_MS = 2_000L
    private const val STDERR_TAIL_LIMIT = 80
    private const val IO_BUFFER_BYTES = 65_536
    private const val NANOS_PER_MS = 1_000_000L

    private fun resolveEngineIdleTimeoutMs(env: Map<String, String>): Long =
      env[ServerCommand.ENGINE_IDLE_TIMEOUT_ENV]?.toLongOrNull() ?: DEFAULT_ENGINE_IDLE_TIMEOUT_MS

    fun defaultWorkerCommand(
      meta: BootstrapMeta,
      env: Map<String, String> = System.getenv(),
    ): List<String> {
      val workerCp =
        env[RuntimeIdentity.WORKER_CP_ENV]
          ?.trim()
          ?.takeIf { it.isNotEmpty() }
          ?.let(Path::of)
          ?.takeIf { Files.isRegularFile(it) } ?: meta.workerCp
      return listOf(
        resolveJava21Binary(env),
        "-Xmx2g",
        "-Djava.awt.headless=true",
        "-Djdk.attach.allowAttachSelf=true",
        "-XX:+EnableDynamicAgentLoading",
        "@${workerCp.toAbsolutePath().normalize()}",
        WORKER_MAIN_CLASS,
        "--bootstrap-dir",
        meta.bootstrapDir.toAbsolutePath().normalize().toString(),
      )
    }

    internal fun resolveJava21Binary(env: Map<String, String> = System.getenv()): String {
      val envJava = env["ANDROID_DESIGN_PREVIEW_JAVA"]?.trim()?.takeIf { it.isNotEmpty() }
      if (envJava != null && Path.of(envJava).exists()) {
        return envJava
      }
      if (Runtime.version().feature() >= 21) {
        val home = System.getProperty("java.home")
        if (!home.isNullOrBlank()) {
          val unix = Path.of(home, "bin", "java")
          if (Files.isExecutable(unix)) return unix.toString()
          val win = Path.of(home, "bin", "java.exe")
          if (Files.isRegularFile(win)) return win.toString()
        }
      }
      val propJava21 = System.getProperty(JAVA_21_PROP)?.trim()?.takeIf { it.isNotEmpty() }
      if (propJava21 != null && Files.isExecutable(Path.of(propJava21))) {
        return propJava21
      }
      return System.getProperty("java.home")
        ?.takeIf { it.isNotBlank() }
        ?.let { Path.of(it, "bin", "java").toString() } ?: "java"
    }
  }
}
