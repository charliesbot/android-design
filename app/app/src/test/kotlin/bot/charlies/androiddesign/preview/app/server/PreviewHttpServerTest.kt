package bot.charlies.androiddesign.preview.app.server

import bot.charlies.androiddesign.preview.domain.bootstrap.BootstrapMeta
import bot.charlies.androiddesign.preview.model.DirectionMeta
import bot.charlies.androiddesign.preview.model.PhoneSurface
import bot.charlies.androiddesign.preview.model.PreviewJson
import bot.charlies.androiddesign.preview.model.ViewSpec
import bot.charlies.androiddesign.preview.model.Views
import java.io.IOException
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PreviewHttpServerTest {
  private fun simpleBoard(title: String = "Plates"): String =
    """
    import androidx.compose.foundation.layout.*
    import androidx.compose.material3.*
    import androidx.compose.ui.Modifier
    import androidx.compose.ui.platform.testTag
    import androidx.compose.ui.unit.dp
    import bot.charlies.androiddesign.preview.kit.*

    val preview = designBoard("$title", seed = 0xFFB5523BL, variant = PaletteVariant.TonalSpot) {
      direction("Editorial") {
        screen("home") {
          Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Text("$title")
            Button(
              onClick = {},
              modifier = Modifier.testTag(AD_PRIMARY_TAG).height(56.dp),
            ) {
              Text("Open")
            }
          }
        }
      }
      direction("Compact") {
        screen("home") {
          Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
            Text("Compact view")
            Button(
              onClick = {},
              modifier = Modifier.testTag(AD_PRIMARY_TAG).height(56.dp),
            ) {
              Text("Go")
            }
          }
        }
      }
    }
    """
      .trimIndent()

  private fun fakeWorker(
    compileCalls: AtomicInteger = AtomicInteger(0),
    onCompile: ((ContentHasher.Snapshot) -> Unit)? = null,
    onRenderSingle: ((String, ViewSpec, Int) -> Unit)? = null,
  ): RenderWorker =
    InMemoryRenderWorker(
      name = RuntimeIdentity.BACKEND_LAYOUTLIB,
      boardName = "Plates",
      directions =
        listOf(
          DirectionMeta("Editorial", "phone", "home", listOf("home"), emptyList()),
          DirectionMeta("Compact", "phone", "home", listOf("home"), emptyList()),
        ),
      views = PhoneSurface.views,
      onCompile = { snapshot ->
        compileCalls.incrementAndGet()
        onCompile?.invoke(snapshot)
      },
      onRenderTarget = { target ->
        if (onRenderSingle != null) {
          val view = Views.byName(target.viewName) ?: Views.Compact
          onRenderSingle.invoke(target.direction, view, target.densityScale.toInt())
        }
      },
    )

  private fun httpRequest(
    port: Int,
    method: String,
    path: String,
    headers: Map<String, String> = emptyMap(),
    body: String? = null,
  ): Pair<Int, String> {
    val conn = URI("http://127.0.0.1:$port$path").toURL().openConnection() as HttpURLConnection
    return try {
      conn.requestMethod = method
      conn.connectTimeout = 2_000
      conn.readTimeout = 30_000
      conn.setRequestProperty("Host", "127.0.0.1:$port")
      headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
      if (body != null) {
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
      }
      val status = conn.responseCode
      val stream =
        if (status in 200..399) conn.inputStream else (conn.errorStream ?: conn.inputStream)
      status to stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
    } finally {
      conn.disconnect()
    }
  }

  private fun rawHostRequest(port: Int, hostHeader: String, path: String): String {
    Socket("127.0.0.1", port).use { socket ->
      socket.soTimeout = 2_000
      val writer = OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8)
      writer.write("GET $path HTTP/1.1\r\nHost: $hostHeader\r\nConnection: close\r\n\r\n")
      writer.flush()
      return socket.getInputStream().bufferedReader(Charsets.UTF_8).readText()
    }
  }

  @Test
  fun `Host, Origin, clientSecret, and viewToken are enforced with 403`() {
    val tmp = createTempDirectory("v6-server-sec-")
    val server =
      PreviewHttpServer(
        repoRoot = tmp,
        cacheRoot = tmp.resolve("cache"),
        preferredPort = 0,
        worker = fakeWorker(),
        enableFileWatcher = false,
      )
    try {
      val rec = server.start()

      // DNS rebinding Host rejection
      val badHostResp = rawHostRequest(rec.port, "evil.example:${rec.port}", "/api/status")
      assertTrue(badHostResp.startsWith("HTTP/1.1 403"), badHostResp)

      // Client endpoints reject missing/wrong clientSecret and reject viewToken
      val (noSecret, _) = httpRequest(rec.port, "GET", "/api/status")
      assertEquals(403, noSecret)
      val (viewTokenOnClient, _) =
        httpRequest(
          rec.port,
          "POST",
          "/api/check",
          headers = mapOf("X-Client-Secret" to rec.viewToken),
          body = "{}",
        )
      assertEquals(403, viewTokenOnClient)

      // Board endpoints reject missing/wrong viewToken and clientSecret
      val (noBoardTok, _) = httpRequest(rec.port, "GET", "/api/board")
      assertEquals(403, noBoardTok)
      val (clientSecretOnBoard, _) =
        httpRequest(
          rec.port,
          "GET",
          "/api/board",
          headers = mapOf("X-View-Token" to rec.clientSecret),
        )
      assertEquals(403, clientSecretOnBoard)

      // State-changing board POSTs require exact Origin header
      val (missingOrigin, _) =
        httpRequest(
          rec.port,
          "POST",
          "/api/board/focus",
          headers = mapOf("X-View-Token" to rec.viewToken),
          body = """{"direction":"A","view":"compact"}""",
        )
      assertEquals(403, missingOrigin)
      val (badOrigin, _) =
        httpRequest(
          rec.port,
          "POST",
          "/api/board/focus",
          headers = mapOf("X-View-Token" to rec.viewToken, "Origin" to "http://evil.example"),
          body = """{"direction":"A","view":"compact"}""",
        )
      assertEquals(403, badOrigin)
      val (goodOrigin, _) =
        httpRequest(
          rec.port,
          "POST",
          "/api/board/focus",
          headers =
            mapOf("X-View-Token" to rec.viewToken, "Origin" to "http://127.0.0.1:${rec.port}"),
          body = """{"direction":"A","view":"compact"}""",
        )
      assertEquals(200, goodOrigin)
    } finally {
      server.stop()
      tmp.toFile().deleteRecursively()
    }
  }

  @Test
  fun `OS-assigned port fallback binds a free port when preferred port is busy`() {
    val tmp = createTempDirectory("v6-server-port-")
    ServerSocket(0, 0, InetAddress.getByName("127.0.0.1")).use { occupied ->
      val busyPort = occupied.localPort
      val server =
        PreviewHttpServer(
          repoRoot = tmp,
          cacheRoot = tmp.resolve("cache"),
          preferredPort = busyPort,
          worker = fakeWorker(),
          enableFileWatcher = false,
        )
      try {
        val rec = server.start()
        assertNotEquals(busyPort, rec.port)
        assertTrue(rec.port > 0)
        val (status, _) =
          httpRequest(
            rec.port,
            "GET",
            "/api/status",
            headers = mapOf("X-Client-Secret" to rec.clientSecret),
          )
        assertEquals(200, status)
      } finally {
        server.stop()
        tmp.toFile().deleteRecursively()
      }
    }
  }

  @Test
  fun `idle timeout stays paused while SSE client is connected and stops after disconnect`() {
    val tmp = createTempDirectory("v6-idle-sse-")
    val cache = tmp.resolve("cache")
    val repo = tmp.resolve("repo").also { Files.createDirectories(it.resolve(".git")) }
    val exited = CountDownLatch(1)
    val server =
      PreviewHttpServer(
        repoRoot = repo,
        cacheRoot = cache,
        preferredPort = 0,
        idleTimeoutMs = 250L,
        sseHeartbeatIntervalMs = 50L,
        worker = fakeWorker(),
        onProcessExit = { exited.countDown() },
        enableFileWatcher = false,
      )
    val sseExec = Executors.newSingleThreadExecutor()
    try {
      val rec = server.start()
      val sseConnected = CountDownLatch(1)
      val sseConn =
        URI("http://127.0.0.1:${rec.port}/api/events?view=${rec.viewToken}")
          .toURL()
          .openConnection() as HttpURLConnection
      sseConn.connectTimeout = 2_000
      sseConn.readTimeout = 3_000
      sseExec.submit {
        try {
          sseConn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
            var line = reader.readLine()
            while (line != null) {
              if (line.startsWith(": connected")) sseConnected.countDown()
              line = reader.readLine()
            }
          }
        } catch (_: Exception) {
          // Stream closed on disconnect or server shutdown.
        }
      }
      assertTrue(sseConnected.await(2, TimeUnit.SECONDS), "SSE client must connect")
      assertFalse(
        exited.await(600, TimeUnit.MILLISECONDS),
        "idle timeout must NOT stop server while an SSE tab is open",
      )

      sseConn.disconnect()
      assertTrue(
        exited.await(3, TimeUnit.SECONDS),
        "idle timeout must fire after the last SSE client disconnects",
      )
    } finally {
      sseExec.shutdownNow()
      server.stop()
      tmp.toFile().deleteRecursively()
    }
  }

  @Test
  fun `idle timeout tracks monotonic clock rather than wall clock`() {
    val tmp = createTempDirectory("v6-idle-monotonic-")
    val cache = tmp.resolve("cache")
    val repo = tmp.resolve("repo").also { Files.createDirectories(it.resolve(".git")) }
    val monotonicNanos = AtomicLong(1_000_000_000L)
    val exited = CountDownLatch(1)
    val server =
      PreviewHttpServer(
        repoRoot = repo,
        cacheRoot = cache,
        preferredPort = 0,
        idleTimeoutMs = 400L,
        clockNanos = { monotonicNanos.get() },
        worker = fakeWorker(),
        onProcessExit = { exited.countDown() },
        enableFileWatcher = false,
      )
    try {
      server.start()
      assertFalse(
        exited.await(600, TimeUnit.MILLISECONDS),
        "idle timeout must not fire until monotonic clock advances",
      )
      monotonicNanos.addAndGet(500_000_000L)
      assertTrue(
        exited.await(3, TimeUnit.SECONDS),
        "idle timeout must fire once monotonic clock exceeds idleTimeoutMs",
      )
    } finally {
      server.stop()
      tmp.toFile().deleteRecursively()
    }
  }

  @Test
  fun `idle timeout does not stop server while a check is in flight`() {
    val tmp = createTempDirectory("v6-idle-inflight-")
    val cache = tmp.resolve("cache")
    val repo = tmp.resolve("repo").also { Files.createDirectories(it.resolve(".git")) }
    val source = repo.resolve("board.explore.kt").also { Files.writeString(it, simpleBoard()) }
    val compileStarted = CountDownLatch(1)
    val releaseCompile = CountDownLatch(1)
    val exited = CountDownLatch(1)
    val server =
      PreviewHttpServer(
        repoRoot = repo,
        cacheRoot = cache,
        preferredPort = 0,
        idleTimeoutMs = 250L,
        worker =
          fakeWorker(
            onCompile = {
              compileStarted.countDown()
              releaseCompile.await(5, TimeUnit.SECONDS)
            },
          ),
        onProcessExit = { exited.countDown() },
        enableFileWatcher = false,
      )
    val clientExec = Executors.newSingleThreadExecutor()
    try {
      val rec = server.start()
      val checkFuture =
        clientExec.submit<Pair<Int, String>> {
          httpRequest(
            rec.port,
            "POST",
            "/api/check",
            headers = mapOf("X-Client-Secret" to rec.clientSecret),
            body =
              """{"path":"$source","direction":"Editorial","view":"compact","repoRoot":"$repo"}""",
          )
        }
      assertTrue(compileStarted.await(2, TimeUnit.SECONDS), "check should be in flight")
      // Wait longer than idleTimeoutMs while check is still running.
      assertFalse(
        exited.await(600, TimeUnit.MILLISECONDS),
        "idle timeout must not fire while a check is in flight",
      )
      releaseCompile.countDown()
      val (status, body) = checkFuture.get(5, TimeUnit.SECONDS)
      assertEquals(200, status, body)
      assertTrue(
        exited.await(3, TimeUnit.SECONDS),
        "idle timeout must fire once the check completes and server stays idle",
      )
    } finally {
      releaseCompile.countDown()
      clientExec.shutdownNow()
      server.stop()
      tmp.toFile().deleteRecursively()
    }
  }

  @Test
  fun `ServerCommand watchdogHaltAction releases managed emulator before halting`() {
    val events = CopyOnWriteArrayList<String>()
    val action =
      ServerCommand.watchdogHaltAction(
        releaseResources = { events += "release" },
        haltProcess = { events += "halt" },
      )
    action()
    assertEquals(listOf("release", "halt"), events)
  }

  @Test
  fun `engine idle reaper stops worker while server and open SSE stay alive`() {
    val tmp = createTempDirectory("v6-engine-idle-")
    val cache = tmp.resolve("cache")
    val repo = tmp.resolve("repo").also { Files.createDirectories(it) }
    val source = repo.resolve("board.explore.kt").also { Files.writeString(it, simpleBoard()) }
    val javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString()
    val testCp = System.getProperty("java.class.path")
    val meta = BootstrapMeta.locate()
    val worker =
      LayoutlibRenderWorker(
        meta = meta,
        engineIdleTimeoutMs = 250L,
        workerCommandFactory = {
          listOf(javaBin, "-cp", testCp, FakeLayoutlibWorkerMain::class.java.name, "normal")
        },
      )
    val serverExited = CountDownLatch(1)
    val server =
      PreviewHttpServer(
        repoRoot = repo,
        cacheRoot = cache,
        preferredPort = 0,
        idleTimeoutMs = 30_000L,
        worker = worker,
        onProcessExit = { serverExited.countDown() },
        enableFileWatcher = false,
      )
    val sseExec = Executors.newSingleThreadExecutor()
    var sseConn: HttpURLConnection? = null
    try {
      val rec = server.start()
      val checkBody =
        PreviewJson.compact.encodeToString(
          CheckRequest.serializer(),
          CheckRequest(path = source.toString(), direction = "Main", view = "compact"),
        )
      val (checkStatus, checkResp) =
        httpRequest(
          rec.port,
          "POST",
          "/api/check",
          headers = mapOf("X-Client-Secret" to rec.clientSecret),
          body = checkBody,
        )
      assertEquals(200, checkStatus, checkResp)

      val (warmCode, warmStatusJson) =
        httpRequest(
          rec.port,
          "GET",
          "/api/status",
          headers = mapOf("X-Client-Secret" to rec.clientSecret),
        )
      assertEquals(200, warmCode, warmStatusJson)
      val warmStatus =
        PreviewJson.compact.decodeFromString(StatusResponse.serializer(), warmStatusJson)
      assertTrue(warmStatus.engineWarm)
      assertTrue(warmStatus.compileWarm)
      assertNotNull(worker.currentWorkerPid())

      // Hold an open SSE browser stream while the Engine idles out.
      val sseConnected = CountDownLatch(1)
      val sseEnded = AtomicBoolean(false)
      sseConn =
        (URI("http://127.0.0.1:${rec.port}/api/events?view=${rec.viewToken}")
            .toURL()
            .openConnection() as HttpURLConnection)
          .apply {
            connectTimeout = 2_000
            readTimeout = 10_000
          }
      val activeSseConn = sseConn
      sseExec.submit {
        try {
          activeSseConn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
            var line = reader.readLine()
            while (line != null) {
              if (line.startsWith("event:")) {
                sseConnected.countDown()
              }
              line = reader.readLine()
            }
          }
        } catch (_: IOException) {} finally {
          sseEnded.set(true)
        }
      }
      assertTrue(sseConnected.await(3, TimeUnit.SECONDS), "SSE stream failed to connect")

      // Wait for Engine idle reaper without dropping the HTTP server or open SSE tab.
      val deadline = System.currentTimeMillis() + 5_000L
      while (worker.currentWorkerPid() != null && System.currentTimeMillis() < deadline) {
        Thread.sleep(50L)
      }
      assertNull(worker.currentWorkerPid(), "Engine worker must be reaped after idle timeout")
      assertFalse(serverExited.await(100, TimeUnit.MILLISECONDS), "HTTP server must stay alive")
      assertFalse(sseEnded.get(), "Open SSE stream must stay connected after Engine idle reap")

      val (coldCode, coldStatusJson) =
        httpRequest(
          rec.port,
          "GET",
          "/api/status",
          headers = mapOf("X-Client-Secret" to rec.clientSecret),
        )
      assertEquals(200, coldCode, coldStatusJson)
      val coldStatus =
        PreviewJson.compact.decodeFromString(StatusResponse.serializer(), coldStatusJson)
      assertTrue(coldStatus.running)
      assertFalse(coldStatus.engineWarm)
      assertFalse(coldStatus.compileWarm)

      // Cached board render stays 200 without waking the Engine worker.
      val (cachedRenderStatus, cachedRenderBody) =
        httpRequest(
          rec.port,
          "POST",
          "/api/board/render?view=${rec.viewToken}",
          headers = mapOf("Origin" to "http://127.0.0.1:${rec.port}"),
          body = """{"direction":"Main","screen":"home","view":"compact"}""",
        )
      assertEquals(200, cachedRenderStatus, cachedRenderBody)
      val cachedRendered =
        PreviewJson.compact.decodeFromString(BoardRenderResponse.serializer(), cachedRenderBody)
      assertFalse(cachedRendered.pngBase64.isNullOrBlank(), "Expected cached PNG base64")
      assertNull(worker.currentWorkerPid(), "Cached render must not wake Engine worker")

      // Uncached override render wakes a fresh Engine worker and returns PNG bytes.
      val (renderStatus, renderBody) =
        httpRequest(
          rec.port,
          "POST",
          "/api/board/render?view=${rec.viewToken}",
          headers = mapOf("Origin" to "http://127.0.0.1:${rec.port}"),
          body = """{"direction":"Main","screen":"home","view":"compact","seed":"#123456"}""",
        )
      assertEquals(200, renderStatus, renderBody)
      val rendered =
        PreviewJson.compact.decodeFromString(BoardRenderResponse.serializer(), renderBody)
      assertFalse(rendered.pngBase64.isNullOrBlank(), "Expected PNG base64 on woken worker")
      assertNotNull(worker.currentWorkerPid(), "Uncached render must wake a fresh Engine worker")
    } finally {
      runCatching { sseConn?.disconnect() }
      sseExec.shutdownNow()
      server.stop()
      worker.close()
      tmp.toFile().deleteRecursively()
    }
  }
}
