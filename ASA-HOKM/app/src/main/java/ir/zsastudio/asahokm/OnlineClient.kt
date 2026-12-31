package ir.zsastudio.asahokm

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import io.socket.client.IO
import io.socket.client.Socket

/**
 * Online client for the ASA HOKM server (see shared-protocol/PROTOCOL.md).
 * Plain HttpURLConnection for REST + Socket.IO Java client for realtime.
 * All callbacks arrive on background threads; the Activity marshals to UI.
 *
 * Tokens: the access JWT lives ~2h, so the client keeps the refreshToken and
 * transparently refreshes on any 401 (and retries the request once).
 */
class OnlineClient {
    @Volatile var token: String? = null
    @Volatile var refreshToken: String? = null
    /** Set true while a token refresh is already in flight. */
    @Volatile private var refreshing = false
    var socket: Socket? = null
    var onEvent: ((String, JSONObject?) -> Unit)? = null
    /** Called (bg thread) after a successful token refresh with the new access token. */
    var onTokenRefreshed: ((String, String?) -> Unit)? = null

    fun request(method: String, baseUrl: String, path: String, body: JSONObject?, onResult: (Int, JSONObject?) -> Unit) {
        Thread {
            var code = -1
            var json: JSONObject? = null
            try {
                val conn = (URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    connectTimeout = 8000
                    readTimeout = 12000
                    setRequestProperty("Content-Type", "application/json")
                    token?.let { setRequestProperty("Authorization", "Bearer $it") }
                    if (body != null) {
                        doOutput = true
                        outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                    }
                }
                code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                if (stream != null) {
                    val text = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readText()
                    if (text.isNotBlank()) json = JSONObject(text)
                }
                conn.disconnect()
            } catch (e: Exception) {
                onEvent?.invoke("http_error", JSONObject().put("message", e.message ?: "network error"))
            }
            // Access token expired? Refresh it once and retry the original request.
            if (code == 401 && refreshToken != null && !path.contains("/auth/") && refresh(baseUrl)) {
                try {
                    val conn = (URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
                        requestMethod = method
                        connectTimeout = 8000
                        readTimeout = 12000
                        setRequestProperty("Content-Type", "application/json")
                        token?.let { setRequestProperty("Authorization", "Bearer $it") }
                        if (body != null) {
                            doOutput = true
                            outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                        }
                    }
                    code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    if (stream != null) {
                        val text = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readText()
                        if (text.isNotBlank()) json = JSONObject(text)
                    }
                    conn.disconnect()
                } catch (e: Exception) {
                    onEvent?.invoke("http_error", JSONObject().put("message", e.message ?: "network error"))
                }
            }
            onResult(code, json)
        }.start()
    }

    /** Synchronous one-shot token refresh. Returns true on success. */
    fun refresh(baseUrl: String): Boolean {
        val rt = refreshToken ?: return false
        synchronized(this) {
            if (refreshing) return false
            refreshing = true
        }
        return try {
            val conn = (URL(baseUrl.trimEnd('/') + "/api/v1/auth/refresh").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Content-Type", "application/json")
                doOutput = true
                outputStream.use { it.write(JSONObject().put("refreshToken", rt).toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val ok = code in 200..299
            if (ok) {
                val text = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).readText()
                val j = JSONObject(text)
                token = j.optString("accessToken")
                refreshToken = j.optString("refreshToken").ifBlank { rt }
                onTokenRefreshed?.invoke(token ?: "", refreshToken)
            }
            conn.disconnect()
            ok
        } catch (e: Exception) {
            false
        } finally {
            refreshing = false
        }
    }

    fun connect(baseUrl: String) {
        disconnect()
        try {
            val opts = IO.Options()
            opts.transports = arrayOf("websocket")
            opts.query = "token=${token ?: ""}"
            opts.forceNew = true
            val s = IO.socket(baseUrl.trimEnd('/'), opts)
            socket = s
            val events = listOf(
                "game:started", "game:state", "game:score", "game:trump_selected", "game:card_played",
                "game:hand_finished", "game:finished", "game:ack", "game:error",
                "room:joined", "room:matched", "room:player_joined", "room:player_left",
                "player:disconnected", "player:reconnected", "player:temp_ai", "chat:message"
            )
            for (ev in events) {
                s.on(ev) { args ->
                    val data = args.firstOrNull() as? JSONObject
                    onEvent?.invoke(ev, data)
                }
            }
            s.on(Socket.EVENT_CONNECT) { onEvent?.invoke("connect", null) }
            s.on(Socket.EVENT_CONNECT_ERROR) { args ->
                val msg = args.firstOrNull()?.toString() ?: "connection failed"
                onEvent?.invoke("connect_error", JSONObject().put("message", msg))
            }
            s.on(Socket.EVENT_DISCONNECT) { onEvent?.invoke("disconnect", null) }
            s.connect()
        } catch (e: Exception) {
            onEvent?.invoke("connect_error", JSONObject().put("message", e.message ?: "socket init failed"))
        }
    }

    fun emit(event: String, data: JSONObject) {
        try { socket?.emit(event, data) } catch (e: Exception) { /* socket closing */ }
    }

    fun disconnect() {
        try { socket?.disconnect(); socket?.close() } catch (e: Exception) { }
        socket = null
    }
}
