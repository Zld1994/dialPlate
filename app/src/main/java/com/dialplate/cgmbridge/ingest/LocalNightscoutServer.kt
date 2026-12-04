package com.dialplate.cgmbridge.ingest

import android.content.Context
import com.dialplate.cgmbridge.core.BridgePrefs
import com.dialplate.cgmbridge.core.GlucoseParser
import com.dialplate.cgmbridge.core.GlucosePipeline
import com.dialplate.cgmbridge.core.PipelineStatus
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.BindException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class LocalNightscoutServer(
    private val context: Context,
    val port: Int,
    private val apiSecretProvider: () -> String
) {

    @Volatile
    private var running = false
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var workerPool: ExecutorService? = null

    @Volatile
    var lastError: String? = null
        private set

    @Volatile
    var portConflict: Boolean = false
        private set

    fun isRunning(): Boolean = running && serverSocket?.isClosed == false

    fun start(): Boolean {
        if (isRunning()) return true
        return try {
            val socket = ServerSocket(port, 16, InetAddress.getByName("127.0.0.1"))
            serverSocket = socket
            workerPool = Executors.newFixedThreadPool(4)
            running = true
            lastError = null
            portConflict = false

            acceptThread = Thread({
                while (running && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        workerPool?.execute { handleClient(client) }
                    } catch (_: Exception) {
                        if (!running) break
                    }
                }
            }, "LocalNightscoutAccept").apply {
                isDaemon = true
                start()
            }
            true
        } catch (ex: BindException) {
            running = false
            portConflict = true
            lastError = ex.message ?: "Port $port in use"
            false
        } catch (ex: Exception) {
            running = false
            portConflict = false
            lastError = ex.message ?: ex.javaClass.simpleName
            false
        }
    }

    fun stop() {
        running = false
        runCatching { serverSocket?.close() }
        serverSocket = null
        workerPool?.shutdownNow()
        workerPool = null
        acceptThread = null
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            runCatching {
                s.soTimeout = 5000
                val input = BufferedInputStream(s.getInputStream())
                val requestLine = readLine(input) ?: return
                val parts = requestLine.split(' ')
                if (parts.size < 2) {
                    writeResponse(s, 400, "Bad Request", """{"error":"bad request"}""")
                    return
                }
                val method = parts[0].uppercase(Locale.US)
                val fullTarget = parts[1]
                val path = fullTarget.substringBefore('?')

                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = readLine(input) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        val key = line.substring(0, colon).trim().lowercase(Locale.US)
                        val value = line.substring(colon + 1).trim()
                        headers[key] = value
                    }
                }

                val expectedSecret = apiSecretProvider().trim()
                if (expectedSecret.isNotEmpty() && method == "POST") {
                    val provided = headers["api-secret"].orEmpty().trim()
                    if (!matchesSecret(provided, expectedSecret)) {
                        writeResponse(s, 401, "Unauthorized", """{"error":"invalid api-secret"}""")
                        return
                    }
                }

                val bodyBytes = readBody(input, headers)
                val body = String(bodyBytes, StandardCharsets.UTF_8)

                when {
                    method == "GET" && (path == "/api/v1/status.json" || path == "/") -> {
                        val statusJson = JSONObject().apply {
                            put("status", "ok")
                            put("name", "dialPlate-local-nightscout")
                            put("apiEnabled", true)
                        }.toString()
                        writeResponse(s, 200, "OK", statusJson)
                    }

                    method == "POST" && (path == "/api/v1/entries" || path == "/api/v1/entries.json") -> {
                        val parsed = GlucoseParser.parseNightscoutEntriesJson(body)
                        if (parsed == null) {
                            writeResponse(s, 400, "Bad Request", """{"error":"unrecognized entries payload"}""")
                            return
                        }
                        val outcome = GlucosePipeline.process(context, parsed)
                        val resp = JSONArray().apply {
                            put(
                                JSONObject().apply {
                                    put("status", outcome.status.name)
                                    put("title", outcome.reading?.formattedTitle ?: "")
                                    put("ok", outcome.status != PipelineStatus.CALENDAR_FAILED)
                                }
                            )
                        }.toString()
                        writeResponse(s, 200, "OK", resp)
                    }

                    method == "GET" && (
                        path == "/api/v1/entries.json" ||
                            path == "/api/v1/entries/sgv.json" ||
                            path == "/api/v1/entries/current.json"
                        ) -> {
                        val reading = BridgePrefs(context).getLastReading()
                        val arr = JSONArray()
                        if (reading != null) {
                            arr.put(
                                JSONObject().apply {
                                    put("type", "sgv")
                                    put("sgv", (reading.mmol * 18.0182).roundToInt())
                                    put("date", reading.timestampMs)
                                    put("direction", arrowToNsDirection(reading.trendArrow))
                                }
                            )
                        }
                        writeResponse(s, 200, "OK", arr.toString())
                    }

                    else -> {
                        writeResponse(s, 404, "Not Found", """{"error":"not found"}""")
                    }
                }
            }
        }
    }

    private fun readLine(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream()
        var b = input.read()
        if (b == -1) return null
        while (b != -1) {
            if (b == '\n'.code) break
            if (b != '\r'.code) out.write(b)
            if (out.size() > 8192) break
            b = input.read()
        }
        return out.toString(StandardCharsets.UTF_8.name())
    }

    private fun readBody(input: BufferedInputStream, headers: Map<String, String>): ByteArray {
        val transferEncoding = headers["transfer-encoding"]?.lowercase(Locale.US).orEmpty()
        if (transferEncoding.contains("chunked")) {
            val out = ByteArrayOutputStream()
            while (out.size() < MAX_BODY_BYTES) {
                val sizeLine = readLine(input) ?: break
                val sizeHex = sizeLine.substringBefore(';').trim()
                val chunkSize = sizeHex.toIntOrNull(16) ?: break
                if (chunkSize <= 0) break
                val toRead = minOf(chunkSize, MAX_BODY_BYTES - out.size())
                val buf = readExact(input, toRead)
                out.write(buf)
                readLine(input)
            }
            return out.toByteArray()
        }
        val length = headers["content-length"]?.toIntOrNull()?.coerceIn(0, MAX_BODY_BYTES) ?: 0
        if (length == 0) return ByteArray(0)
        return readExact(input, length)
    }

    private fun readExact(input: BufferedInputStream, len: Int): ByteArray {
        val buf = ByteArray(len)
        var offset = 0
        while (offset < len) {
            val read = input.read(buf, offset, len - offset)
            if (read <= 0) break
            offset += read
        }
        return if (offset == len) buf else buf.copyOf(offset)
    }

    private fun writeResponse(socket: Socket, code: Int, reason: String, jsonBody: String) {
        val payload = jsonBody.toByteArray(StandardCharsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ").append(payload.size).append("\r\n")
            append("Connection: close\r\n")
            append("\r\n")
        }.toByteArray(StandardCharsets.US_ASCII)

        val out = socket.getOutputStream()
        out.write(headers)
        out.write(payload)
        out.flush()
    }

    private fun matchesSecret(provided: String, expectedPlain: String): Boolean {
        if (provided.isEmpty()) return false
        if (provided == expectedPlain) return true
        val digest = MessageDigest.getInstance("SHA-1")
            .digest(expectedPlain.toByteArray(StandardCharsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return provided.equals(hex, ignoreCase = true)
    }

    private fun arrowToNsDirection(arrow: String): String = when (arrow) {
        "↑↑" -> "DoubleUp"
        "↑" -> "SingleUp"
        "↗" -> "FortyFiveUp"
        "↘" -> "FortyFiveDown"
        "↓" -> "SingleDown"
        "↓↓" -> "DoubleDown"
        else -> "Flat"
    }

    companion object {
        private const val MAX_BODY_BYTES = 65536
    }
}
