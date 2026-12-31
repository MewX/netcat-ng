package org.mewx.nc.engine.testing

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * Latch-synchronized, auto-closing local TCP & HTTP test servers so tests avoid `Thread.sleep`
 * flakiness and never leak sockets or threads on failure.
 */
object LoopbackTestServers {

    /**
     * Accepts a single TCP connection, drains it to EOF, optionally sends [replyBytes], and
     * optionally waits on [holdAfterEofGate] before closing (simulating a resident peer without
     * `Thread.sleep`).
     */
    class SingleShotTcpReceiver(
        private val replyBytes: ByteArray? = null,
        val holdAfterEofGate: CompletableDeferred<Unit>? = null,
        private val backlog: Int = 4
    ) : Closeable {
        private val server = ServerSocket(0, backlog, InetAddress.getLoopbackAddress())
        val port: Int = server.localPort
        val acceptedCount = AtomicInteger(0)
        val receivedBytes = CompletableDeferred<ByteArray>()
        val peerOutcome = CompletableDeferred<String>()
        private val closed = AtomicBoolean(false)
        @Volatile
        private var clientSocket: Socket? = null

        private val worker = thread(isDaemon = true, name = "test-tcp-rx-$port") {
            try {
                server.use { ss ->
                    ss.accept().use { sock ->
                        clientSocket = sock
                        acceptedCount.incrementAndGet()
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(16 * 1024)
                        val inp = sock.getInputStream()
                        while (true) {
                            val n = inp.read(buf)
                            if (n == -1) break
                            out.write(buf, 0, n)
                        }
                        val bytes = out.toByteArray()
                        receivedBytes.complete(bytes)
                        if (replyBytes != null && replyBytes.isNotEmpty()) {
                            sock.getOutputStream().write(replyBytes)
                            sock.getOutputStream().flush()
                        }
                        peerOutcome.complete("EOF:${bytes.size}")
                        if (holdAfterEofGate != null) {
                            while (!holdAfterEofGate.isCompleted && !closed.get()) {
                                try {
                                    Thread.sleep(10)
                                } catch (_: InterruptedException) {
                                    break
                                }
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                val msg = "RESET:${t.javaClass.simpleName}:${t.message}"
                if (!peerOutcome.isCompleted) peerOutcome.complete(msg)
                if (!receivedBytes.isCompleted) receivedBytes.completeExceptionally(t)
            }
        }

        override fun close() {
            closed.set(true)
            holdAfterEofGate?.complete(Unit)
            runCatching { clientSocket?.close() }
            runCatching { server.close() }
            worker.interrupt()
        }
    }

    /**
     * Accepts a TCP connection and intentionally never reads until [release] or [close] is called.
     * Signals [connected] immediately upon accept — ideal for watchdog and cancellation tests.
     */
    class StallingTcpServer : Closeable {
        private val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val port: Int = server.localPort
        val connected = CompletableDeferred<Unit>()
        private val releaseGate = java.util.concurrent.CountDownLatch(1)
        @Volatile
        private var clientSocket: Socket? = null

        private val worker = thread(isDaemon = true, name = "test-tcp-stall-$port") {
            runCatching {
                server.use { ss ->
                    ss.accept().use { sock ->
                        clientSocket = sock
                        connected.complete(Unit)
                        releaseGate.await()
                    }
                }
            }
        }

        fun release() {
            releaseGate.countDown()
        }

        override fun close() {
            releaseGate.countDown()
            runCatching { clientSocket?.close() }
            runCatching { server.close() }
            worker.interrupt()
        }
    }

    /**
     * Accepts a TCP connection, reads at least [bytesBeforeReset] bytes, then sends a hard TCP RST
     * (`SO_LINGER = 0`) to simulate a peer crash mid-stream.
     */
    class ResettingTcpServer(
        private val bytesBeforeReset: Int = 1
    ) : Closeable {
        private val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val port: Int = server.localPort
        val resetSent = CompletableDeferred<Unit>()

        private val worker = thread(isDaemon = true, name = "test-tcp-rst-$port") {
            runCatching {
                server.use { ss ->
                    ss.accept().use { sock ->
                        val buf = ByteArray(4096)
                        var total = 0
                        val inp = sock.getInputStream()
                        while (total < bytesBeforeReset) {
                            val n = inp.read(buf)
                            if (n == -1) break
                            total += n
                        }
                        runCatching { sock.setSoLinger(true, 0) }
                        sock.close()
                        resetSent.complete(Unit)
                    }
                }
            }
        }

        override fun close() {
            runCatching { server.close() }
            worker.interrupt()
        }
    }

    /**
     * Lightweight loopback [HttpServer] wrapper on `127.0.0.1:0` with automatic executor shutdown.
     */
    class LocalHttpMockServer : Closeable {
        private val executor = Executors.newCachedThreadPool()
        private val server: HttpServer = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
            this.executor = this@LocalHttpMockServer.executor
            start()
        }

        val port: Int = server.address.port
        val baseUrl: String = "http://127.0.0.1:$port"

        fun handle(path: String, handler: (HttpExchange) -> Unit) {
            server.createContext(path) { exchange ->
                try {
                    handler(exchange)
                } finally {
                    exchange.close()
                }
            }
        }

        fun respondJson(exchange: HttpExchange, code: Int, json: String, headers: Map<String, String> = emptyMap()) {
            val bytes = json.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            headers.forEach { (k, v) -> exchange.responseHeaders.add(k, v) }
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }

        fun respondBytes(exchange: HttpExchange, code: Int, bytes: ByteArray, headers: Map<String, String> = emptyMap()) {
            exchange.responseHeaders.add("Content-Type", "application/octet-stream")
            headers.forEach { (k, v) -> exchange.responseHeaders.add(k, v) }
            exchange.sendResponseHeaders(code, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }

        override fun close() {
            runCatching { server.stop(0) }
            runCatching { executor.shutdownNow() }
        }
    }
}
