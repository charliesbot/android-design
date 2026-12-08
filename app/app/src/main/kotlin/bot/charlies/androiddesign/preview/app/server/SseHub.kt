package bot.charlies.androiddesign.preview.app.server

import bot.charlies.androiddesign.preview.model.PreviewJson
import com.sun.net.httpserver.HttpExchange
import java.io.OutputStream
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Manages connected Server-Sent Events subscribers, heartbeat loops, initial board replay, and
 * repo-filtered broadcasts.
 */
internal class SseHub(
  private val heartbeatIntervalMs: Long,
) {
  private class SseClient(
    val repoId: String?,
    val exchange: HttpExchange,
    val out: OutputStream,
    val thread: Thread,
  )

  private val clients = CopyOnWriteArrayList<SseClient>()

  fun hasListeners(repoId: String): Boolean = clients.any {
    it.repoId == null || it.repoId == repoId
  }

  fun isEmpty(): Boolean = clients.isEmpty()

  fun serve(
    exchange: HttpExchange,
    repoId: String?,
    initialPayload: BoardPayload?,
    isClosed: () -> Boolean,
    onSubscribed: () -> Unit,
    onActivity: () -> Unit,
  ) {
    exchange.responseHeaders.set("Content-Type", "text/event-stream; charset=utf-8")
    exchange.responseHeaders.set("Cache-Control", "no-store")
    exchange.responseHeaders.set("Connection", "keep-alive")
    exchange.responseHeaders.set("X-Content-Type-Options", "nosniff")
    exchange.sendResponseHeaders(200, 0L)
    val out = exchange.responseBody
    val client = SseClient(repoId, exchange, out, Thread.currentThread())
    try {
      out.write(": connected\n\n".toByteArray(Charsets.UTF_8))
      initialPayload?.let { payload ->
        val json = PreviewJson.compact.encodeToString(BoardPayload.serializer(), payload)
        out.write("event: board\ndata: $json\n\n".toByteArray(Charsets.UTF_8))
      }
      out.flush()
      clients.add(client)
      onActivity()
      onSubscribed()
      while (!isClosed() && client in clients) {
        try {
          Thread.sleep(heartbeatIntervalMs)
          synchronized(out) {
            out.write(": heartbeat\n\n".toByteArray(Charsets.UTF_8))
            out.flush()
          }
        } catch (_: InterruptedException) {
          break
        } catch (_: Exception) {
          break
        }
      }
    } finally {
      clients.remove(client)
      onActivity()
      try {
        exchange.close()
      } catch (_: Exception) {
        // Ignore close errors.
      }
    }
  }

  fun broadcast(
    targetRepoId: String?,
    event: String,
    dataJson: String,
    onEmptyAfterPrune: () -> Unit = {},
  ) {
    if (clients.isEmpty()) return
    val frame = "event: $event\ndata: $dataJson\n\n".toByteArray(Charsets.UTF_8)
    for (client in clients) {
      if (targetRepoId != null && client.repoId != null && client.repoId != targetRepoId) {
        continue
      }
      try {
        synchronized(client.out) {
          client.out.write(frame)
          client.out.flush()
        }
      } catch (_: Exception) {
        if (clients.remove(client)) {
          runCatching { client.exchange.close() }
          client.thread.interrupt()
          if (clients.isEmpty()) {
            onEmptyAfterPrune()
          }
        }
      }
    }
  }

  fun closeAll() {
    for (client in clients) {
      try {
        client.exchange.close()
      } catch (_: Exception) {
        // Ignore close errors.
      }
      client.thread.interrupt()
    }
    clients.clear()
  }
}
