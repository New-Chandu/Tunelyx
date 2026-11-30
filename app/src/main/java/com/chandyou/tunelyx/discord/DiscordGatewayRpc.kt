package com.chandyou.tunelyx.discord

import android.content.Context
import android.os.SystemClock
import android.util.Base64
import com.chandyou.tunelyx.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class DiscordRpcConfig(
    val enabled: Boolean = false,
    val showPlayingSong: Boolean = true,
    val showScrollingStatus: Boolean = true,
    val scrollingText: String = "Scrolling through tracks",
    val presenceStatus: String = "online",
    val activityType: Int = 2,
    val showCover: Boolean = true,
    val applicationId: String = ""
)

data class DiscordPresencePayload(
    val status: String,
    val activityName: String?,
    val activityType: Int,
    val details: String?,
    val state: String?,
    val timestampStartEpochMs: Long? = null,
    val applicationId: String? = null,
    val largeImage: String? = null,
    val largeText: String? = null
) {
    fun toGatewayJson(): JSONObject {
        val activities = JSONArray()
        if (!activityName.isNullOrBlank()) {
            activities.put(
                JSONObject().apply {
                    put("name", activityName)
                    put("type", activityType)
                    if (!applicationId.isNullOrBlank()) put("application_id", applicationId)
                    if (!details.isNullOrBlank()) put("details", details)
                    if (!state.isNullOrBlank()) put("state", state)
                    if (timestampStartEpochMs != null && timestampStartEpochMs > 0L) {
                        put(
                            "timestamps",
                            JSONObject().apply {
                                put("start", timestampStartEpochMs)
                            }
                        )
                    }
                    if (!largeImage.isNullOrBlank()) {
                        put(
                            "assets",
                            JSONObject().apply {
                                put("large_image", largeImage)
                                if (!largeText.isNullOrBlank()) put("large_text", largeText)
                            }
                        )
                    }
                }
            )
        }
        return JSONObject().apply {
            put("since", JSONObject.NULL)
            put("activities", activities)
            put("status", status)
            put("afk", status == "idle")
        }
    }
}

sealed interface DiscordConnectionState {
    data object LoggedOut : DiscordConnectionState
    data class Disconnected(val accountName: String, val lastError: String? = null) : DiscordConnectionState
    data class Connecting(val accountName: String?) : DiscordConnectionState
    data class Connected(val accountName: String) : DiscordConnectionState
}

/**
 * Pure Kotlin presence formatting & anti-spam rate coordinator.
 */
object DiscordPresenceCoordinator {

    const val TUNELYX_REPO_URL = "https://github.com/new-chandu/tunelyx"
    const val MIN_PRESENCE_INTERVAL_MS = 4_000L
    const val PRESENCE_DEBOUNCE_MS = 1_800L
    val VALID_ACTIVITY_TYPES = setOf(0, 2, 3, 5)

    fun normalizeActivityType(type: Int): Int = if (type in VALID_ACTIVITY_TYPES) type else 2

    fun activityVerbLabel(activityType: Int): String = when (normalizeActivityType(activityType)) {
        0 -> "Playing"
        3 -> "Watching"
        5 -> "Competing in"
        else -> "Listening to"
    }

    fun buildPayload(
        track: Track?,
        isPlaying: Boolean,
        config: DiscordRpcConfig,
        resolvedCoverAsset: String? = null,
        sessionStartEpochMs: Long? = null
    ): DiscordPresencePayload {
        if (!config.enabled) {
            return DiscordPresencePayload(
                status = config.presenceStatus,
                activityName = null,
                activityType = 0,
                details = null,
                state = null
            )
        }
        val actType = normalizeActivityType(config.activityType)
        val appId = config.applicationId.trim().takeIf { it.isNotBlank() }
        if (track != null && isPlaying && config.showPlayingSong) {
            val coverAsset = if (config.showCover && !resolvedCoverAsset.isNullOrBlank() && appId != null) {
                resolvedCoverAsset
            } else {
                null
            }
            val coverText = if (coverAsset != null) {
                (track.album?.takeIf { it.isNotBlank() } ?: track.title).take(120)
            } else {
                null
            }
            return DiscordPresencePayload(
                status = config.presenceStatus,
                activityName = "Tunelyx",
                activityType = actType,
                details = track.title.take(120),
                state = "by ${track.artist}".take(120),
                timestampStartEpochMs = sessionStartEpochMs,
                applicationId = appId,
                largeImage = coverAsset,
                largeText = coverText
            )
        }
        if (config.showScrollingStatus) {
            return DiscordPresencePayload(
                status = config.presenceStatus,
                activityName = "Tunelyx",
                activityType = actType,
                details = config.scrollingText.ifBlank { "Scrolling through tracks" }.take(120),
                state = "Discovering music",
                timestampStartEpochMs = sessionStartEpochMs,
                applicationId = appId
            )
        }
        return DiscordPresencePayload(
            status = config.presenceStatus,
            activityName = "Tunelyx",
            activityType = actType,
            details = "Discovering tracks",
            state = null,
            timestampStartEpochMs = sessionStartEpochMs,
            applicationId = appId
        )
    }

    fun shouldSendPresenceUpdate(
        lastSent: DiscordPresencePayload?,
        next: DiscordPresencePayload,
        lastSentElapsedMs: Long,
        nowElapsedMs: Long
    ): Boolean {
        if (lastSent == next) return false
        if (lastSentElapsedMs > 0L && (nowElapsedMs - lastSentElapsedMs) < MIN_PRESENCE_INTERVAL_MS) {
            return false
        }
        return true
    }
}

data class DiscordAuthResult(
    val success: Boolean,
    val accountName: String? = null,
    val errorMessage: String? = null
)

class DiscordRpcManager(
    context: Context,
    private val secureStore: DiscordSecureStore = DiscordSecureStore(context)
) {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val random = SecureRandom()

    val sessionStartEpochMs: Long = System.currentTimeMillis()

    private val _connectionState = MutableStateFlow<DiscordConnectionState>(DiscordConnectionState.LoggedOut)
    val connectionState: StateFlow<DiscordConnectionState> = _connectionState.asStateFlow()

    @Volatile
    private var cachedAccountName: String? = null
    @Volatile
    private var currentConfig = DiscordRpcConfig()
    @Volatile
    private var isForeground = true
    @Volatile
    private var latestTrack: Track? = null
    @Volatile
    private var latestPlaying = false

    private var socketJob: Job? = null
    private var debouncePresenceJob: Job? = null
    private var heartbeatJob: Job? = null

    @Volatile
    private var activeSocket: SSLSocket? = null
    @Volatile
    private var activeOutput: OutputStream? = null
    @Volatile
    private var lastSequenceNumber: Long? = null
    @Volatile
    private var lastSentPayload: DiscordPresencePayload? = null
    @Volatile
    private var lastSentElapsedMs: Long = 0L

    // Session cache for Discord external asset paths (url + appId -> mp:external/...) to avoid duplicate POSTs
    private val externalAssetCache = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 64
    }

    fun initialize(accountName: String?, config: DiscordRpcConfig) {
        cachedAccountName = accountName
        currentConfig = config
        if (!secureStore.hasToken()) {
            _connectionState.value = DiscordConnectionState.LoggedOut
        } else {
            val label = accountName ?: "Discord Account"
            _connectionState.value = DiscordConnectionState.Disconnected(label)
            syncConnectionLifecycle()
        }
    }

    suspend fun loginWithToken(rawToken: String): DiscordAuthResult = withContext(Dispatchers.IO) {
        val clean = rawToken.trim()
        if (!DiscordSecureStore.isValidTokenFormat(clean)) {
            return@withContext DiscordAuthResult(false, errorMessage = "Invalid token format.")
        }

        // Single explicit verification request to @me on login only
        val verification = verifyUserTokenOnce(clean)
        if (!verification.success || verification.accountName == null) {
            return@withContext verification
        }

        val saved = secureStore.saveToken(clean)
        if (!saved) {
            return@withContext DiscordAuthResult(false, errorMessage = "Unable to store token securely.")
        }

        cachedAccountName = verification.accountName
        _connectionState.value = DiscordConnectionState.Disconnected(verification.accountName)
        syncConnectionLifecycle()
        verification
    }

    fun logout() {
        debouncePresenceJob?.cancel()
        disconnectGateway()
        secureStore.clearToken()
        cachedAccountName = null
        lastSentPayload = null
        lastSentElapsedMs = 0L
        _connectionState.value = DiscordConnectionState.LoggedOut
    }

    fun updateConfig(config: DiscordRpcConfig) {
        currentConfig = config
        syncConnectionLifecycle()
        schedulePresenceSync(immediate = false)
    }

    fun setForegroundActive(active: Boolean) {
        if (isForeground == active) return
        isForeground = active
        syncConnectionLifecycle()
    }

    fun updatePlaybackState(track: Track?, isPlaying: Boolean) {
        latestTrack = track
        latestPlaying = isPlaying
        schedulePresenceSync(immediate = false)
    }

    private fun syncConnectionLifecycle() {
        val shouldStayConnected = isForeground && currentConfig.enabled && secureStore.hasToken()
        if (shouldStayConnected) {
            if (socketJob?.isActive != true) {
                connectGateway()
            }
        } else {
            disconnectGateway()
            if (secureStore.hasToken()) {
                val label = cachedAccountName ?: "Discord Account"
                val existingErr = (_connectionState.value as? DiscordConnectionState.Disconnected)?.lastError
                _connectionState.value = DiscordConnectionState.Disconnected(label, existingErr)
            } else {
                _connectionState.value = DiscordConnectionState.LoggedOut
            }
        }
    }

    private fun schedulePresenceSync(immediate: Boolean) {
        if (!isForeground || !currentConfig.enabled || activeOutput == null) return
        debouncePresenceJob?.cancel()
        debouncePresenceJob = scope.launch {
            if (!immediate) {
                delay(DiscordPresenceCoordinator.PRESENCE_DEBOUNCE_MS)
            }
            val trackSnapshot = latestTrack
            val playingSnapshot = latestPlaying
            val configSnapshot = currentConfig
            val resolvedAsset = resolveCoverAssetIfNeeded(trackSnapshot, playingSnapshot, configSnapshot)
            val nextPayload = DiscordPresenceCoordinator.buildPayload(
                track = trackSnapshot,
                isPlaying = playingSnapshot,
                config = configSnapshot,
                resolvedCoverAsset = resolvedAsset,
                sessionStartEpochMs = sessionStartEpochMs
            )
            val nowMs = SystemClock.elapsedRealtime()
            val gapRemaining = DiscordPresenceCoordinator.MIN_PRESENCE_INTERVAL_MS - (nowMs - lastSentElapsedMs)
            if (lastSentElapsedMs > 0L && gapRemaining > 0L) {
                delay(gapRemaining)
            }
            val verifiedNow = SystemClock.elapsedRealtime()
            if (DiscordPresenceCoordinator.shouldSendPresenceUpdate(lastSentPayload, nextPayload, lastSentElapsedMs, verifiedNow)) {
                sendGatewayPayload(op = 3, d = nextPayload.toGatewayJson())
                lastSentPayload = nextPayload
                lastSentElapsedMs = verifiedNow
            }
        }
    }

    private fun resolveCoverAssetIfNeeded(
        track: Track?,
        isPlaying: Boolean,
        config: DiscordRpcConfig
    ): String? {
        if (!config.showCover || !config.showPlayingSong || !isPlaying || track == null) return null
        val appId = config.applicationId.trim().takeIf { it.isNotBlank() } ?: return null
        val artworkUrl = track.artworkUrl?.trim()?.takeIf { it.startsWith("https://") } ?: return null
        val cacheKey = "$appId|$artworkUrl"
        synchronized(externalAssetCache) {
            externalAssetCache[cacheKey]?.let { cached ->
                return cached.takeIf { it.isNotEmpty() }
            }
        }
        val token = secureStore.loadToken() ?: return null
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("https://discord.com/api/v9/applications/$appId/external-assets").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 5000
                readTimeout = 5000
                doOutput = true
                setRequestProperty("Authorization", token)
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "Tunelyx/1.0 (Android)")
            }
            val body = JSONObject().put("urls", JSONArray().put(artworkUrl)).toString()
            conn.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
            val code = conn.responseCode
            val resolved = if (code in 200..299) {
                val respText = conn.inputStream.bufferedReader().use { it.readText() }
                val arr = JSONArray(respText)
                val path = arr.optJSONObject(0)?.optString("external_asset_path")?.takeIf { it.isNotBlank() }
                if (path != null) {
                    if (path.startsWith("mp:")) path else "mp:$path"
                } else {
                    ""
                }
            } else {
                ""
            }
            synchronized(externalAssetCache) {
                externalAssetCache[cacheKey] = resolved
            }
            resolved.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            synchronized(externalAssetCache) {
                externalAssetCache[cacheKey] = ""
            }
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun connectGateway() {
        if (socketJob?.isActive == true) return
        val token = secureStore.loadToken() ?: return
        val accountLabel = cachedAccountName ?: "Discord Account"
        _connectionState.value = DiscordConnectionState.Connecting(accountLabel)
        lastSentPayload = null
        lastSentElapsedMs = 0L

        socketJob = scope.launch {
            var authFailed = false
            try {
                val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                val sslSocket = (factory.createSocket("gateway.discord.gg", 443) as SSLSocket).apply {
                    soTimeout = 60_000
                    startHandshake()
                }
                activeSocket = sslSocket
                val input = BufferedInputStream(sslSocket.inputStream)
                val output = BufferedOutputStream(sslSocket.outputStream)
                activeOutput = output

                performWebSocketHandshake(input, output, "gateway.discord.gg", "/?v=10&encoding=json")

                while (isActive) {
                    val frame = readWebSocketFrame(input) ?: break
                    when (frame.opcode) {
                        0x8 -> {
                            // Close frame: check Discord 4004 Authentication Failed
                            if (frame.payload.size >= 2) {
                                val closeCode = ((frame.payload[0].toInt() and 0xFF) shl 8) or (frame.payload[1].toInt() and 0xFF)
                                if (closeCode == 4004) authFailed = true
                            }
                            break
                        }
                        0x9 -> sendWebSocketFrame(output, 0xA, frame.payload) // Pong
                        0x1 -> {
                            val text = String(frame.payload, StandardCharsets.UTF_8)
                            handleGatewayMessage(text, token)
                        }
                    }
                }
            } catch (_: Exception) {
                // Network interrupt or close
            } finally {
                heartbeatJob?.cancel()
                heartbeatJob = null
                activeOutput = null
                try { activeSocket?.close() } catch (_: Exception) {}
                activeSocket = null

                if (authFailed) {
                    secureStore.clearToken()
                    cachedAccountName = null
                    _connectionState.value = DiscordConnectionState.LoggedOut
                } else if (secureStore.hasToken()) {
                    _connectionState.value = DiscordConnectionState.Disconnected(
                        accountName = cachedAccountName ?: "Discord Account",
                        lastError = null
                    )
                }
            }
        }
    }

    private fun handleGatewayMessage(rawJson: String, token: String) {
        val json = runCatching { JSONObject(rawJson) }.getOrNull() ?: return
        if (!json.isNull("s")) {
            lastSequenceNumber = json.optLong("s")
        }
        when (json.optInt("op", -1)) {
            10 -> { // Hello
                val intervalMs = json.optJSONObject("d")?.optLong("heartbeat_interval", 41_250L) ?: 41_250L
                startHeartbeat(intervalMs.coerceAtLeast(15_000L))
                sendIdentify(token)
            }
            1 -> { // Immediate Heartbeat request
                sendHeartbeat()
            }
            0 -> { // Dispatch
                val event = json.optString("t")
                if (event == "READY") {
                    val username = json.optJSONObject("d")
                        ?.optJSONObject("user")
                        ?.optString("username")
                        ?.takeIf { it.isNotBlank() }
                    if (username != null) cachedAccountName = username
                    _connectionState.value = DiscordConnectionState.Connected(cachedAccountName ?: "Discord Account")
                    schedulePresenceSync(immediate = true)
                }
            }
            7, 9 -> { // Reconnect / Invalid session
                try { activeSocket?.close() } catch (_: Exception) {}
            }
        }
    }

    private fun sendIdentify(token: String) {
        val initialPayload = DiscordPresenceCoordinator.buildPayload(
            track = latestTrack,
            isPlaying = latestPlaying,
            config = currentConfig,
            sessionStartEpochMs = sessionStartEpochMs
        )
        val identifyData = JSONObject().apply {
            put("token", token)
            put("capabilities", 0)
            put("properties", JSONObject().apply {
                put("os", "Android")
                put("browser", "Discord Android")
                put("device", "Tunelyx")
            })
            put("presence", initialPayload.toGatewayJson())
        }
        sendGatewayPayload(op = 2, d = identifyData)
        lastSentPayload = initialPayload
        lastSentElapsedMs = SystemClock.elapsedRealtime()
    }

    private fun startHeartbeat(intervalMs: Long) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            // Initial jitter per Discord Gateway spec avoids synchronized reconnect bursts
            delay((intervalMs * 0.25).toLong().coerceAtLeast(1500L))
            while (isActive && activeOutput != null) {
                sendHeartbeat()
                delay(intervalMs)
            }
        }
    }

    private fun sendHeartbeat() {
        val seqValue: Any = lastSequenceNumber ?: JSONObject.NULL
        val packet = JSONObject().apply {
            put("op", 1)
            put("d", seqValue)
        }.toString()
        sendTextFrameSafe(packet)
    }

    private fun sendGatewayPayload(op: Int, d: JSONObject) {
        val packet = JSONObject().apply {
            put("op", op)
            put("d", d)
        }.toString()
        sendTextFrameSafe(packet)
    }

    @Synchronized
    private fun sendTextFrameSafe(text: String) {
        val output = activeOutput ?: return
        try {
            sendWebSocketFrame(output, 0x1, text.toByteArray(StandardCharsets.UTF_8))
        } catch (_: Exception) {
            try { activeSocket?.close() } catch (_: Exception) {}
        }
    }

    private fun disconnectGateway() {
        heartbeatJob?.cancel()
        heartbeatJob = null
        socketJob?.cancel()
        socketJob = null
        activeOutput = null
        try { activeSocket?.close() } catch (_: Exception) {}
        activeSocket = null
    }

    private fun verifyUserTokenOnce(token: String): DiscordAuthResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL("https://discord.com/api/v10/users/@me").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("Authorization", token)
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "Tunelyx/1.0 (Android)")
            }
            val code = conn.responseCode
            if (code == 401 || code == 403) {
                return DiscordAuthResult(false, errorMessage = "Invalid or rejected Discord token.")
            }
            if (code !in 200..299) {
                return DiscordAuthResult(false, errorMessage = "Discord verification failed (HTTP $code).")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val handle = json.optString("global_name").takeIf { it.isNotBlank() && it != "null" }
                ?: json.optString("username").takeIf { it.isNotBlank() }
                ?: "Discord User"
            DiscordAuthResult(true, accountName = handle)
        } catch (e: Exception) {
            DiscordAuthResult(false, errorMessage = e.localizedMessage ?: "Network error verifying Discord token.")
        } finally {
            conn?.disconnect()
        }
    }

    // --- Minimal RFC 6455 TLS WebSocket Client ---

    private data class WsFrame(val opcode: Int, val payload: ByteArray)

    private fun performWebSocketHandshake(
        input: InputStream,
        output: OutputStream,
        host: String,
        pathAndQuery: String
    ) {
        val nonce = ByteArray(16).also { random.nextBytes(it) }
        val wsKey = Base64.encodeToString(nonce, Base64.NO_WRAP)
        val req = buildString {
            append("GET ").append(pathAndQuery).append(" HTTP/1.1\r\n")
            append("Host: ").append(host).append("\r\n")
            append("Upgrade: websocket\r\n")
            append("Connection: Upgrade\r\n")
            append("Sec-WebSocket-Key: ").append(wsKey).append("\r\n")
            append("Sec-WebSocket-Version: 13\r\n")
            append("\r\n")
        }
        output.write(req.toByteArray(StandardCharsets.US_ASCII))
        output.flush()

        val headerBytes = ByteArrayOutputStream()
        var matchedEnd = 0
        while (true) {
            val b = input.read()
            if (b == -1) throw EOFException("Closed during WebSocket handshake")
            headerBytes.write(b)
            val ch = b.toChar()
            matchedEnd = when (matchedEnd) {
                0 -> if (ch == '\r') 1 else 0
                1 -> if (ch == '\n') 2 else if (ch == '\r') 1 else 0
                2 -> if (ch == '\r') 3 else 0
                3 -> if (ch == '\n') 4 else if (ch == '\r') 1 else 0
                else -> 0
            }
            if (matchedEnd == 4 || headerBytes.size() > 16_384) break
        }
        val responseStr = headerBytes.toString("ISO-8859-1")
        if (!responseStr.startsWith("HTTP/1.1 101")) {
            throw IllegalStateException("WebSocket upgrade failed")
        }
        val expectedAccept = Base64.encodeToString(
            MessageDigest.getInstance("SHA-1")
                .digest((wsKey + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray(StandardCharsets.US_ASCII)),
            Base64.NO_WRAP
        )
        if (!responseStr.contains(expectedAccept, ignoreCase = true)) {
            throw IllegalStateException("Invalid Sec-WebSocket-Accept")
        }
    }

    private fun readWebSocketFrame(input: InputStream): WsFrame? {
        val messageBuf = ByteArrayOutputStream()
        var messageOpcode = -1

        while (true) {
            val b1 = input.read()
            if (b1 == -1) return null
            val b2 = input.read()
            if (b2 == -1) return null

            val fin = (b1 and 0x80) != 0
            val opcode = b1 and 0x0F
            val masked = (b2 and 0x80) != 0
            var length = (b2 and 0x7F).toLong()

            if (length == 126L) {
                val hi = input.read()
                val lo = input.read()
                if (hi == -1 || lo == -1) return null
                length = (((hi and 0xFF) shl 8) or (lo and 0xFF)).toLong()
            } else if (length == 127L) {
                var ext = 0L
                for (i in 0 until 8) {
                    val nxt = input.read()
                    if (nxt == -1) return null
                    ext = (ext shl 8) or (nxt.toLong() and 0xFFL)
                }
                length = ext
            }
            if (length < 0 || length > 2 * 1024 * 1024) return null

            val maskKey = if (masked) ByteArray(4).also { readFully(input, it) } else null
            val payload = ByteArray(length.toInt())
            readFully(input, payload)
            if (maskKey != null) {
                for (i in payload.indices) {
                    payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
                }
            }

            if (opcode == 0x8 || opcode == 0x9 || opcode == 0xA) {
                return WsFrame(opcode, payload)
            }
            if (opcode != 0x0) {
                messageOpcode = opcode
            }
            messageBuf.write(payload)
            if (fin) {
                return WsFrame(if (messageOpcode != -1) messageOpcode else 0x1, messageBuf.toByteArray())
            }
        }
    }

    private fun sendWebSocketFrame(output: OutputStream, opcode: Int, payload: ByteArray) {
        val maskKey = ByteArray(4).also { random.nextBytes(it) }
        val len = payload.size
        output.write(0x80 or (opcode and 0x0F))
        when {
            len <= 125 -> output.write(0x80 or len)
            len <= 65_535 -> {
                output.write(0x80 or 126)
                output.write((len ushr 8) and 0xFF)
                output.write(len and 0xFF)
            }
            else -> {
                output.write(0x80 or 127)
                val l = len.toLong()
                for (shift in 56 downTo 0 step 8) {
                    output.write(((l ushr shift) and 0xFFL).toInt())
                }
            }
        }
        output.write(maskKey)
        val masked = ByteArray(len)
        for (i in 0 until len) {
            masked[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
        }
        output.write(masked)
        output.flush()
    }

    private fun readFully(input: InputStream, dest: ByteArray) {
        var offset = 0
        while (offset < dest.size) {
            val read = input.read(dest, offset, dest.size - offset)
            if (read == -1) throw EOFException("Unexpected stream EOF")
            offset += read
        }
    }
}
