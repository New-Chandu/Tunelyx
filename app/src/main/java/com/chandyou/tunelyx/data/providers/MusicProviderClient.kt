package com.chandyou.tunelyx.data.providers

import androidx.compose.ui.graphics.Color
import com.chandyou.tunelyx.model.Genre
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.Track
import com.chandyou.tunelyx.model.TrackStyle
import com.chandyou.tunelyx.model.normalizeTrackKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

data class DiscoveryExclusionFilter(
    val blockedArtists: Set<String> = emptySet(),
    val blockedKeywords: Set<String> = emptySet(),
    val blockedSongIds: Set<String> = emptySet(),
    val blockedSongKeys: Set<String> = emptySet(),
    val suppressedArtists: Set<String> = emptySet(),
    val exhaustedQueryTerms: Set<String> = emptySet()
) {
    val allExcludedArtists: Set<String> = blockedArtists + suppressedArtists

    companion object {
        val NONE = DiscoveryExclusionFilter()
    }
}

data class ProviderFetchResult(
    val tracks: List<Track>,
    val errorMessage: String? = null,
    val warningMessage: String? = null,
    val queryTermUsed: String? = null,
    val filteredRatio: Float = 0f
)

interface MusicProviderClient {
    val provider: MusicProvider
    suspend fun fetchTracks(
        genre: Genre?,
        languages: Set<String>,
        limit: Int,
        isColdStart: Boolean,
        artistSeed: String?,
        page: Int,
        exclusionFilter: DiscoveryExclusionFilter = DiscoveryExclusionFilter.NONE,
        preferredArtists: List<String> = emptyList(),
        languageAffinities: Map<String, Int> = emptyMap(),
        styleAffinities: Map<TrackStyle, Int> = emptyMap()
    ): ProviderFetchResult

    suspend fun searchTracks(
        query: String,
        languages: Set<String> = emptySet(),
        limit: Int = 15
    ): ProviderFetchResult

    fun clearQueryCache()
}

/**
 * Shared thread-safe rate limiter, request spacing guard, cooldown circuit breaker,
 * in-flight request coalescer, and TTL in-memory query cache usable by every music provider.
 */
class ProviderRateGuard(
    private val minIntervalMs: Long = 350L,
    private val maxRequestsPerWindow: Int = 30,
    private val windowMs: Long = 60_000L,
    private val cacheTtlMs: Long = 5 * 60_000L,
    private val defaultCooldownMs: Long = 60_000L
) {
    private data class CacheEntry(val tracks: List<Track>, val cachedAtMs: Long)

    private val queryCache = LinkedHashMap<String, CacheEntry>()
    private val inFlightFetches = ConcurrentHashMap<String, CompletableDeferred<ProviderFetchResult>>()
    private val requestTimestamps = ArrayDeque<Long>()
    private var lastRequestMs: Long = 0L
    private var cooldownUntilMs: Long = 0L

    /**
     * Coalesces concurrent callers requesting the exact same [key] into a single upstream request.
     */
    suspend fun coalesceFetch(
        key: String,
        block: suspend () -> ProviderFetchResult
    ): ProviderFetchResult {
        val newDeferred = CompletableDeferred<ProviderFetchResult>()
        val existing = inFlightFetches.putIfAbsent(key, newDeferred)
        if (existing != null) {
            return existing.await()
        }
        return try {
            val result = block()
            newDeferred.complete(result)
            result
        } catch (t: Throwable) {
            newDeferred.completeExceptionally(t)
            throw t
        } finally {
            inFlightFetches.remove(key, newDeferred)
        }
    }

    @Synchronized
    fun getCached(key: String, nowMs: Long = System.currentTimeMillis()): List<Track>? {
        val entry = queryCache[key] ?: return null
        if (nowMs - entry.cachedAtMs > cacheTtlMs) {
            queryCache.remove(key)
            return null
        }
        return entry.tracks
    }

    @Synchronized
    fun putCached(key: String, tracks: List<Track>, nowMs: Long = System.currentTimeMillis()) {
        if (tracks.isEmpty()) return
        if (queryCache.size >= 50) {
            val oldestKey = queryCache.keys.firstOrNull()
            if (oldestKey != null) queryCache.remove(oldestKey)
        }
        queryCache[key] = CacheEntry(tracks, nowMs)
    }

    @Synchronized
    fun remainingCooldownSeconds(nowMs: Long = System.currentTimeMillis()): Long {
        val diff = cooldownUntilMs - nowMs
        return if (diff > 0L) ((diff + 999L) / 1000L) else 0L
    }

    /**
     * Returns delay in ms needed before issuing the request, or -1L if blocked by cooldown/window cap.
     */
    @Synchronized
    fun acquireSlotDelayMs(nowMs: Long = System.currentTimeMillis()): Long {
        if (nowMs < cooldownUntilMs) return -1L
        while (requestTimestamps.isNotEmpty() && nowMs - requestTimestamps.first() >= windowMs) {
            requestTimestamps.removeFirst()
        }
        if (requestTimestamps.size >= maxRequestsPerWindow) {
            return -1L
        }
        val elapsedSinceLast = nowMs - lastRequestMs
        return if (lastRequestMs > 0L && elapsedSinceLast < minIntervalMs) {
            minIntervalMs - elapsedSinceLast
        } else {
            0L
        }
    }

    @Synchronized
    fun recordRequest(nowMs: Long = System.currentTimeMillis()) {
        lastRequestMs = nowMs
        requestTimestamps.addLast(nowMs)
    }

    @Synchronized
    fun triggerCooldown(retryAfterSeconds: Long? = null, nowMs: Long = System.currentTimeMillis()) {
        val boundedMs = if (retryAfterSeconds != null && retryAfterSeconds > 0L) {
            (retryAfterSeconds * 1000L).coerceIn(10_000L, 180_000L)
        } else {
            defaultCooldownMs
        }
        cooldownUntilMs = maxOf(cooldownUntilMs, nowMs + boundedMs)
    }

    @Synchronized
    fun clearQueryCache() {
        queryCache.clear()
    }

    @Synchronized
    fun clear() {
        queryCache.clear()
        requestTimestamps.clear()
        lastRequestMs = 0L
        cooldownUntilMs = 0L
    }

    /**
     * Acquires a rate-limit slot under [mutex] and releases the lock before HTTP I/O.
     * Returns null when cleared to proceed, or a user-facing rate-limit message.
     */
    suspend fun acquireSlotOrError(mutex: Mutex, providerName: String): String? {
        return mutex.withLock {
            val waitMs = acquireSlotDelayMs()
            if (waitMs < 0L) {
                val remCooldown = remainingCooldownSeconds()
                return@withLock if (remCooldown > 0L) {
                    "$providerName rate limit active. Cooling down for ${remCooldown}s."
                } else {
                    "$providerName request limit reached briefly. Waiting to protect access."
                }
            }
            if (waitMs > 0L) delay(waitMs)
            recordRequest()
            null
        }
    }
}

data class HttpJsonResult(
    val json: JSONObject? = null,
    val errorMessage: String? = null,
    val warningMessage: String? = null
)

data class HttpTextResult(
    val body: String? = null,
    val statusCode: Int = 0,
    val errorMessage: String? = null,
    val warningMessage: String? = null
)

object ProviderHttpClient {
    internal const val MAX_RESPONSE_BYTES = 4 * 1024 * 1024 // 4 MB safety cap against OOM

    init {
        try {
            System.setProperty("http.keepAlive", "true")
            System.setProperty("http.maxConnections", "8")
        } catch (_: SecurityException) {
            // Safe fallback if system property modification is restricted
        }
    }

    fun getJson(
        urlString: String,
        rateGuard: ProviderRateGuard? = null,
        providerName: String = "Music server",
        headers: Map<String, String> = emptyMap()
    ): HttpJsonResult {
        val textRes = executeTextRequest(
            urlString = urlString,
            method = "GET",
            jsonBody = null,
            headers = headers,
            rateGuard = rateGuard,
            providerName = providerName
        )
        return toJsonResult(textRes, providerName)
    }

    fun postJson(
        urlString: String,
        jsonBody: String,
        rateGuard: ProviderRateGuard? = null,
        providerName: String = "Music server",
        headers: Map<String, String> = emptyMap()
    ): HttpJsonResult {
        val textRes = executeTextRequest(
            urlString = urlString,
            method = "POST",
            jsonBody = jsonBody,
            headers = headers,
            rateGuard = rateGuard,
            providerName = providerName
        )
        return toJsonResult(textRes, providerName)
    }

    fun getText(
        urlString: String,
        providerName: String = "Server",
        headers: Map<String, String> = emptyMap()
    ): HttpTextResult {
        return executeTextRequest(
            urlString = urlString,
            method = "GET",
            jsonBody = null,
            headers = headers,
            rateGuard = null,
            providerName = providerName
        )
    }

    internal fun readBoundedUtf8(stream: InputStream, maxBytes: Int = MAX_RESPONSE_BYTES): String {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                throw IOException("Response exceeded $maxBytes byte limit")
            }
            out.write(buffer, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun toJsonResult(textRes: HttpTextResult, providerName: String): HttpJsonResult {
        if (textRes.errorMessage != null) {
            return HttpJsonResult(errorMessage = textRes.errorMessage, warningMessage = textRes.warningMessage)
        }
        val body = textRes.body ?: return HttpJsonResult(
            errorMessage = "Empty response received from $providerName.",
            warningMessage = textRes.warningMessage
        )
        return try {
            HttpJsonResult(json = JSONObject(body), warningMessage = textRes.warningMessage)
        } catch (_: org.json.JSONException) {
            HttpJsonResult(
                errorMessage = "Invalid response received from $providerName.",
                warningMessage = textRes.warningMessage
            )
        }
    }

    private fun executeTextRequest(
        urlString: String,
        method: String,
        jsonBody: String?,
        headers: Map<String, String>,
        rateGuard: ProviderRateGuard?,
        providerName: String
    ): HttpTextResult {
        var connection: HttpURLConnection? = null
        val startMs = System.currentTimeMillis()
        var warning: String? = null
        return try {
            val url = URL(urlString)
            connection = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 6500
                readTimeout = 8000
                instanceFollowRedirects = true
                requestMethod = method
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Connection", "keep-alive")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
                if (jsonBody != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                }
            }

            if (jsonBody != null) {
                connection.outputStream.use { out ->
                    out.write(jsonBody.toByteArray(Charsets.UTF_8))
                }
            }

            val code = connection.responseCode
            val elapsedMs = System.currentTimeMillis() - startMs
            if (elapsedMs > 4500L) {
                warning = "Slow internet detected — songs may take longer to load."
            }

            if (code in 200..299) {
                val content = connection.inputStream.use { readBoundedUtf8(it) }
                HttpTextResult(body = content, statusCode = code, warningMessage = warning)
            } else {
                try {
                    connection.errorStream?.use { readBoundedUtf8(it, maxBytes = 64 * 1024) }
                } catch (_: Exception) {
                }
                val retryAfterSec = connection.getHeaderField("Retry-After")?.toLongOrNull()
                if (code == 429 || (code == 403 && retryAfterSec != null)) {
                    rateGuard?.triggerCooldown(retryAfterSec)
                    val waitSec = rateGuard?.remainingCooldownSeconds() ?: 60L
                    HttpTextResult(
                        statusCode = code,
                        errorMessage = "$providerName rate limit reached (HTTP $code). Cooling down for ${waitSec}s.",
                        warningMessage = warning
                    )
                } else {
                    HttpTextResult(
                        statusCode = code,
                        errorMessage = "$providerName not responding properly (HTTP $code).",
                        warningMessage = warning
                    )
                }
            }
        } catch (_: java.net.UnknownHostException) {
            HttpTextResult(errorMessage = "No internet connection. Please check Wi-Fi or mobile data.")
        } catch (_: java.net.ConnectException) {
            HttpTextResult(errorMessage = "Unable to reach $providerName. Check your connection.")
        } catch (_: java.net.SocketTimeoutException) {
            HttpTextResult(errorMessage = "$providerName is not responding (timed out). Internet may be slow.")
        } catch (_: javax.net.ssl.SSLException) {
            HttpTextResult(errorMessage = "Secure connection failed while reaching $providerName.")
        } catch (e: IOException) {
            HttpTextResult(errorMessage = "Response read error ($providerName): ${e.localizedMessage ?: "I/O failed"}")
        } catch (e: Exception) {
            HttpTextResult(errorMessage = "Network error ($providerName): ${e.localizedMessage ?: "connection failed"}")
        } finally {
            connection?.disconnect()
        }
    }
}

object ProviderNormalizer {

    val SAD_OR_SLOW_KEYWORDS = listOf(
        "sad", "dard", "judai", "judaai", "breakup", "alone", "cry", "crying", "rona",
        "emotional", "tadap", "tanhai", "slow", "unplugged", "acoustic", "alvida",
        "gam", "gham", "dukh", "heartbreak", "heartbroken", "broken", "bichhad",
        "tears", "pain", "virah", "maahi ve", "channa mereya", "thodi der",
        "agar tum saath ho", "tujhe bhula diya", "kabira", "bekhayali", "phir le aya",
        "khairiyat", "humsafar", "humdard", "ae dil hai mushkil", "tujhe kitna chahne",
        "lut gaye", "wafa", "bewafa", "judaiyaan", "tanha", "maula", "dua", "duaa",
        "bhula dena", "lofi", "lo-fi", "chill", "relax", "lullaby", "sleep"
    )

    private val WESTERN_ARTIST_TOKENS = listOf(
        "taylor swift", "drake", "ariana grande", "ed sheeran", "the weeknd", "justin bieber",
        "billie eilish", "dua lipa", "post malone", "bruno mars", "selena gomez", "shawn mendes",
        "coldplay", "maroon 5", "imagine dragons", "chainsmokers", "rihanna", "beyonce",
        "eminem", "kanye", "travis scott", "kendrick", "cardi b", "charlie puth", "adele",
        "sam smith", "calvin harris", "david guetta", "marshmello", "martin garrix", "alan walker",
        "bebe rexha", "camila cabello", "olivia rodrigo", "sabrina carpenter", "chappell roan",
        "lady gaga", "katy perry", "harry styles", "miley cyrus", "sia", "halsey", "zayn",
        "one direction", "lana del rey", "onerepublic", "linkin park", "arctic monkeys",
        "tame impala", "lewis capaldi", "james arthur", "shawn", "doja cat", "sza",
        "frank ocean", "future", "metro boomin", "21 savage", "j. cole", "j cole",
        "nicki minaj", "megan thee stallion", "khalid", "lauv", "conan gray", "tate mcrae",
        "gracie abrams", "benson boone", "teddy swims", "hozier", "noah kahan", "john legend",
        "michael jackson", "elton john", "queen", "beatles", "nirvana", "green day",
        "fall out boy", "panic! at the disco", "twenty one pilots", "paramore", "ac/dc",
        "metallica", "radiohead", "oasis", "ellie goulding", "ava max", "anne-marie",
        "zara larsson", "charli xcx", "troye sivan", "kehlani", "summer walker",
        "chris brown", "usher", "ne-yo", "pitbull", "flo rida", "akon", "jason derulo",
        "enrique iglesias", "shakira", "jennifer lopez", "macklemore", "central cee",
        "dave", "stormzy", "burna boy", "rema", "tems", "tyla", "bts", "blackpink",
        "jung kook", "jimin", "stray kids", "newjeans", "kygo", "avicii", "zedd", "tiesto",
        "skrillex", "diplo", "major lazer", "dj snake", "clean bandit", "alesso"
    )

    private val INDIAN_ARTIST_TOKENS = listOf(
        "arijit", "pritam", "shreya ghoshal", "neha kakkar", "badshah", "honey singh",
        "yo yo", "divine", "seedhe maut", "raftaar", "krsna", "mc stan", "emiway", "king",
        "anuv jain", "prateek kuhad", "local train", "ritviz", "mitraz", "zaeden",
        "atif aslam", "rahat fateh", "nusrat fateh", "kumar sanu", "alka yagnik",
        "udit narayan", "kishore kumar", "lata mangeshkar", "asha bhosle", "mohammed rafi",
        "sonu nigam", "shaan", "kk", "mohit chauhan", "javed ali", "ankit tiwari",
        "darshan raval", "jubin nautiyal", "arman malik", "amaal mallik", "vishal mishra",
        "sachet tandon", "parampara", "b praak", "jaani", "vishal-shekhar", "vishal dadlani",
        "shekhar ravjiani", "mithoon", "salim-sulaiman", "shankar-ehsaan-loy", "a.r. rahman",
        "ar rahman", "amit trivedi", "sachin-jigar", "tanishk bagchi", "sunidhi chauhan",
        "monali thakur", "tulsi kumar", "asees kaur", "jasleen royal", "jonita gandhi",
        "shilpa rao", "palak muchhal", "dhvani bhanushali", "guru randhawa", "hardy sandhu",
        "harrdy sandhu", "diljit", "karan aujla", "sidhu moose", "ap dhillon", "shubh",
        "gurinder gill", "talwiinder", "hasan raheem", "kaifi khalil", "ali sethi",
        "shae gill", "abhijeet", "himesh reshammiya", "mika singh", "daler mehndi",
        "sukhwinder", "kailash kher", "rekha bhardwaj", "lucky ali", "papon",
        "anirudh", "devi sri prasad", "ilayaraja", "sid sriram", "vijay prakash",
        "masoom sharma", "gulzaar chhaniwala", "sapna choudhary", "mc square", "paradox",
        "ikky", "chandra brar", "navaan sandhu", "prem dhillon", "nanku", "karun"
    )

    private val HINDI_HARYANVI_PUNJABI_LEXICON = listOf(
        "ishq", "pyar", "pyaar", "mohabbat", "zindagi", "khuda", "rabba", "naina",
        "aashiqui", "channa", "bulleya", "sajna", "raanjhana", "maahi", "kesariya",
        "raabta", "subhanallah", "khairiyat", "humsafar", "shiddat", "humdard", "kahani",
        "saathiya", "deewana", "deewani", "mastani", "sanam", "bewafa", "judaai", "judai",
        "yaariyan", "yaar", "yaari", "dost", "mehboob", "nazrein", "aankhon", "aankhein",
        "baarish", "mausam", "sapna", "sapne", "khwab", "khwaab", "dilbar", "dhadkan",
        "dard", "intezaar", "ehsaas", "fanna", "fanaa", "guzaarish", "harjaai", "jannat",
        "kaafirana", "kalank", "kun", "faya", "lambiyaan", "maula", "muskurane", "nadaan",
        "o re", "piya", "qaafirana", "rabta", "sajda", "sham", "subah", "tauba", "tadap",
        "ummeed", "vaaste", "wafa", "zara", "chaleya", "kamleya", "jhoome", "besharam",
        "tere", "tera", "teri", "mere", "mera", "meri", "tum", "tumhare", "tumhari",
        "hum", "hume", "humne", "humko", "tujhe", "tujhse", "tujhko", "mujhe", "mujhse",
        "dil", "jaan", "jaane", "kyun", "kya", "kaise", "kahan", "kabhi", "hamesha",
        "bina", "saath", "pehle", "aaj", "kal", "raat", "chand", "taare", "yaadon",
        "yaad", "bhula", "rooth", "mana", "leja", "aaja", "chale", "nacho", "gori",
        "mundeya", "kudi", "patola", "laung", "gawacha", "brown munde", "bollywood",
        "hindi", "punjabi", "haryanvi", "desi", "sufi", "ghazal", "qawwali"
    )

    private val ENGLISH_STRUCTURE_TOKENS = setOf(
        "the", "you", "your", "yours", "we", "our", "she", "her", "his", "they", "them",
        "their", "that", "this", "these", "those", "with", "from", "about", "into",
        "never", "always", "don't", "dont", "can't", "cant", "won't", "wont", "didn't",
        "doesn't", "i'm", "im", "you're", "youre", "we're", "they're", "i've", "i'll",
        "what", "when", "where", "why", "because", "before", "after", "without", "through",
        "under", "again", "tonight", "yesterday", "forever", "everything", "nothing",
        "someone", "anyone", "everybody", "somebody", "myself", "yourself", "between",
        "while", "until", "would", "could", "should", "might", "gonna", "wanna", "gotta"
    )

    private val ENGLISH_CONTENT_TOKENS = setOf(
        "love", "like", "know", "feel", "want", "need", "miss", "just", "time", "back",
        "life", "eyes", "tears", "mind", "soul", "heart", "world", "night", "girl", "boy",
        "woman", "man", "crazy", "little", "only", "still", "away", "down", "out", "all",
        "one", "two", "good", "bad", "beautiful", "happy", "lonely", "sorry", "goodbye",
        "stay", "die", "smile", "kiss", "dance", "fire", "rain", "stars", "sky", "light",
        "lights", "dark", "shadow", "dream", "dreams", "memory", "memories", "broken",
        "angel", "devil", "heaven", "hell", "cold", "warm", "home", "road", "run",
        "running", "falling", "fall", "hold", "wait", "waiting", "say", "said", "tell",
        "look", "see", "saw", "come", "going", "gone", "leave", "leaving", "lost", "found"
    )

    fun hasIndianScriptOrArtistHint(
        title: String,
        artist: String,
        album: String,
        extraMeta: String = ""
    ): Boolean {
        val combined = "$title $artist $album $extraMeta"
        for (ch in combined) {
            when (ch.code) {
                in 0x0600..0x06FF, // Urdu Perso-Arabic
                in 0x0900..0x0D7F -> return true // Indic scripts (Devanagari, Gurmukhi, Tamil, Telugu, etc.)
            }
        }
        val lowerArtist = artist.lowercase()
        if (INDIAN_ARTIST_TOKENS.any { lowerArtist.contains(it) }) return true

        val lowerWords = combined.lowercase()
            .replace(Regex("""[^\p{L}\p{N}'\s]"""), " ")
            .split(Regex("""\s+"""))
            .filter { it.isNotEmpty() }
            .toSet()
        return HINDI_HARYANVI_PUNJABI_LEXICON.any { lowerWords.contains(it) } ||
            listOf("arijit", "pritam", "bollywood", "hindi", "punjabi", "haryanvi", "coke studio", "t-series", "zee music")
                .any { combined.lowercase().contains(it) }
    }

    fun looksLikeEnglishTrack(
        title: String,
        artist: String,
        album: String,
        genreMeta: String = ""
    ): Boolean {
        if (hasIndianScriptOrArtistHint(title, artist, album, genreMeta)) return false

        val lowerArtist = artist.lowercase()
        if (WESTERN_ARTIST_TOKENS.any { lowerArtist.contains(it) }) return true

        val words = "$title $album"
            .lowercase()
            .replace(Regex("""[^a-z'\s]"""), " ")
            .split(Regex("""\s+"""))
            .filter { it.isNotEmpty() }
        if (words.isEmpty()) return false

        val structureHits = words.count { ENGLISH_STRUCTURE_TOKENS.contains(it) }
        val contentHits = words.count { ENGLISH_CONTENT_TOKENS.contains(it) }
        return structureHits >= 2 ||
            (structureHits >= 1 && contentHits >= 1) ||
            contentHits >= 2
    }

    private val FOREIGN_NON_INDIAN_GENRES = listOf(
        "k-pop", "j-pop", "anime", "country", "reggaeton", "musica mexicana",
        "french pop", "latin", "sertanejo", "enka", "afrobeats", "mandopop", "cantopop"
    )

    private val REGIONAL_CONFLICT_TOKENS = mapOf(
        "hindi" to listOf("bhojpuri", "haryanvi", "tamil", "telugu", "malayalam", "kannada"),
        "punjabi" to listOf("bhojpuri", "tamil", "telugu", "malayalam", "kannada"),
        "tamil" to listOf("punjabi", "bhojpuri", "haryanvi", "bengali", "gujarati"),
        "telugu" to listOf("punjabi", "bhojpuri", "haryanvi", "bengali", "gujarati"),
        "bengali" to listOf("punjabi", "bhojpuri", "tamil", "telugu"),
        "marathi" to listOf("punjabi", "bhojpuri", "tamil", "telugu"),
        "gujarati" to listOf("punjabi", "bhojpuri", "tamil", "telugu")
    )

    fun cleanHtmlEntities(text: String): String {
        return text
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun normalizeHttpsUrl(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return if (url.startsWith("http://")) "https://" + url.removePrefix("http://") else url
    }

    fun resolveTrackGenre(
        requestedGenre: Genre?,
        title: String,
        artist: String,
        album: String,
        extraMeta: String = ""
    ): Genre {
        if (requestedGenre != null) return requestedGenre

        val combined = "$title $artist $album $extraMeta".lowercase()
        val hasSadTone = SAD_OR_SLOW_KEYWORDS.any { combined.contains(it) }

        return when {
            listOf("hip hop", "hip-hop", "rap", "divine", "emiway", "seedhe maut", "raftaar", "badshah", "krsna", "mc stan", "gully", "cypher", "freestyle")
                .any { combined.contains(it) } -> Genre.HIPHOP
            listOf("haryanvi", "sapna choudhary", "masoom sharma", "gulzaar chhaniwala", "khassa aala chahar", "pranjal dahiya")
                .any { combined.contains(it) } -> Genre.HARYANVI
            listOf("punjabi", "diljit", "karan aujla", "sidhu moose", "ap dhillon", "shubh", "gurdas", "bhangra", "jatt")
                .any { combined.contains(it) } -> Genre.PUNJABI
            listOf("folk", "desi folk", "haveli", "banni", "ragni")
                .any { combined.contains(it) } -> Genre.DESI_FOLK
            listOf("rock", "metal", "punk", "linkin park", "coldplay", "imagine dragons", "green day", "nirvana")
                .any { combined.contains(it) } -> Genre.ROCK
            listOf("r&b", "rnb", "soul", "the weeknd", "frank ocean", "sza", "bruno mars", "khalid")
                .any { combined.contains(it) } -> Genre.RNB
            hasSadTone || listOf("unplugged", "acoustic", "sufi", "lofi", "lo-fi", "stripped", "piano", "qawwali", "ghazal", "peaceful")
                .any { combined.contains(it) } -> Genre.ACOUSTIC
            !hasSadTone && listOf("remix", "dj ", "party", "dance", "club", "edm", "electronic", "mashup", "disco", "bass")
                .any { combined.contains(it) } -> Genre.DANCE
            listOf("indie", "prateek kuhad", "anuv jain", "local train", "when chai met toast", "ritviz", "zaeden", "mitraz")
                .any { combined.contains(it) } -> Genre.INDIE
            listOf("90s", "80s", "retro", "classic", "kumar sanu", "alka yagnik", "udit narayan", "kishore kumar", "rd burman", "lata mangeshkar", "mohammed rafi", "old ")
                .any { combined.contains(it) } -> Genre.RETRO
            else -> {
                val detected = detectTrackLanguage(null, title, artist, album, extraMeta)
                if (detected.equals("English", ignoreCase = true) || WESTERN_ARTIST_TOKENS.any { artist.lowercase().contains(it) }) {
                    Genre.ENGLISH_POP
                } else {
                    Genre.BOLLYWOOD
                }
            }
        }
    }

    fun matchesLanguageSelection(
        targetLanguages: Set<String>,
        explicitLanguage: String?,
        title: String,
        artist: String,
        album: String,
        genreMeta: String = "",
        requestedGenre: Genre? = null,
        fallbackCountry: String = ""
    ): Boolean {
        val combined = "$title $artist $album $genreMeta".lowercase()

        if (requestedGenre == Genre.DANCE) {
            if (SAD_OR_SLOW_KEYWORDS.any { combined.contains(it) }) {
                return false
            }
        }

        if (requestedGenre == Genre.BOLLYWOOD) {
            if (explicitLanguage != null && explicitLanguage.equals("english", ignoreCase = true)) {
                return false
            }
            if (WESTERN_ARTIST_TOKENS.any { artist.lowercase().contains(it) }) {
                return false
            }
            val detected = detectTrackLanguage(explicitLanguage, title, artist, album, genreMeta, fallbackCountry = fallbackCountry)
            if (detected.equals("English", ignoreCase = true) || looksLikeEnglishTrack(title, artist, album, genreMeta)) {
                return false
            }
        }

        if (targetLanguages.isEmpty()) return true
        val userWantsEnglish = targetLanguages.any { it.equals("English", ignoreCase = true) }

        if (!explicitLanguage.isNullOrBlank()) {
            val cleanExplicit = explicitLanguage.trim()
            if (!userWantsEnglish && cleanExplicit.equals("english", ignoreCase = true)) return false
            if (!userWantsEnglish && looksLikeEnglishTrack(title, artist, album, genreMeta) &&
                !hasIndianScriptOrArtistHint(title, artist, album, genreMeta)
            ) {
                return false
            }
            return targetLanguages.any { it.equals(cleanExplicit, ignoreCase = true) }
        }

        if (!userWantsEnglish) {
            if (FOREIGN_NON_INDIAN_GENRES.any { combined.contains(it) }) {
                return false
            }
            if (WESTERN_ARTIST_TOKENS.any { artist.lowercase().contains(it) }) {
                return false
            }
            val detected = detectTrackLanguage(null, title, artist, album, genreMeta, fallbackCountry = fallbackCountry)
            if (detected.equals("English", ignoreCase = true) || looksLikeEnglishTrack(title, artist, album, genreMeta)) {
                return false
            }
        }

        val allowedLower = targetLanguages.map { it.lowercase() }.toSet()
        for (lang in allowedLower) {
            val conflicts = REGIONAL_CONFLICT_TOKENS[lang].orEmpty()
            for (conflict in conflicts) {
                if (!allowedLower.contains(conflict) && combined.contains(conflict)) {
                    return false
                }
            }
        }
        return true
    }

    fun detectTrackLanguage(
        explicitLanguage: String?,
        title: String,
        artist: String,
        album: String,
        extraMeta: String = "",
        fallbackCountry: String = ""
    ): String? {
        if (!explicitLanguage.isNullOrBlank()) {
            return normalizeLanguageName(explicitLanguage)
        }

        val combined = "$title $artist $album $extraMeta"
        for (ch in combined) {
            when (ch.code) {
                in 0x0900..0x097F -> return "Hindi"
                in 0x0A00..0x0A7F -> return "Punjabi"
                in 0x0B80..0x0BFF -> return "Tamil"
                in 0x0C00..0x0C7F -> return "Telugu"
                in 0x0980..0x09FF -> return "Bengali"
                in 0x0A80..0x0AFF -> return "Gujarati"
                in 0x0C80..0x0CFF -> return "Kannada"
                in 0x0D00..0x0D7F -> return "Malayalam"
            }
        }

        val lower = combined.lowercase()
        val hasIndianScriptHint = listOf(
            "hindi", "bollywood", "arijit", "pritam", "shreya ghoshal", "neha kakkar",
            "badshah", "divine", "seedhe maut", "raftaar", "anuv jain", "prateek kuhad",
            "atif aslam", "kumar sanu", "alka yagnik", "udit narayan", "kishore kumar",
            "lata mangeshkar", "a.r. rahman", "ar rahman", "vishal-shekhar", "mithoon",
            "darshan raval", "jubin nautiyal", "arman malik", "sonu nigam",
            "ishq", "pyar", "pyaar", "mohabbat", "zindagi", "khuda", "rabba", "naina",
            "aashiqui", "channa", "bulleya", "sajna", "raanjhana", "maahi", "kesariya",
            "raabta", "subhanallah", "khairiyat", "humsafar", "shiddat", "humdard", "kahani",
            "tere ", "mere ", "tum ", "dil ", "yaar "
        ).any { lower.contains(it) }

        return when {
            listOf("punjabi", "bhangra", "jatt", "diljit", "karan aujla", "sidhu moose", "ap dhillon", "shubh")
                .any { lower.contains(it) } -> "Punjabi"
            listOf("tamil", "kollywood", "anirudh").any { lower.contains(it) } -> "Tamil"
            listOf("telugu", "tollywood", "devi sri prasad").any { lower.contains(it) } -> "Telugu"
            lower.contains("bhojpuri") -> "Bhojpuri"
            lower.contains("haryanvi") -> "Haryanvi"
            lower.contains("bengali") || lower.contains("rabindra") -> "Bengali"
            lower.contains("marathi") || lower.contains("lavani") -> "Marathi"
            lower.contains("gujarati") || lower.contains("garba") -> "Gujarati"
            lower.contains("kannada") || lower.contains("sandalwood") -> "Kannada"
            lower.contains("malayalam") || lower.contains("mollywood") -> "Malayalam"
            hasIndianScriptHint || hasIndianScriptOrArtistHint(title, artist, album, extraMeta) -> "Hindi"
            looksLikeEnglishTrack(title, artist, album, extraMeta) -> "English"
            fallbackCountry.equals("US", ignoreCase = true) ||
                (!fallbackCountry.equals("IN", ignoreCase = true) &&
                    listOf("billboard", "edm", "trap", "hip-hop", "r&b", "dance", "electronic", "house", "pop", "rock")
                        .any { extraMeta.lowercase().contains(it) }) -> "English"
            else -> null
        }
    }

    private fun normalizeLanguageName(raw: String): String {
        val cleaned = raw.trim()
        return if (cleaned.isEmpty()) "" else cleaned.lowercase().replaceFirstChar { it.uppercase() }
    }

    fun selectLanguageBatch(
        targetLanguages: Set<String>,
        page: Int,
        maxBatchSize: Int = 3,
        languageAffinities: Map<String, Int> = emptyMap()
    ): List<String> {
        val list = targetLanguages.toList()
        if (list.size <= maxBatchSize) return list
        if (languageAffinities.isEmpty()) {
            val start = ((page.coerceAtLeast(1) - 1) * maxBatchSize) % list.size
            return (0 until maxBatchSize).map { i -> list[(start + i) % list.size] }
        }

        // Prioritize top-affinity languages while keeping a rotating exploration slot so minority choices stay fresh
        val sortedByAffinity = list.sortedByDescending { lang ->
            languageAffinities.entries.firstOrNull { it.key.equals(lang, ignoreCase = true) }?.value ?: 50
        }
        val exploitCount = (maxBatchSize - 1).coerceAtLeast(1)
        val exploitLangs = sortedByAffinity.take(exploitCount)
        val explorePool = sortedByAffinity.drop(exploitCount)
        if (explorePool.isEmpty()) return exploitLangs
        val explorePick = explorePool[(page.coerceAtLeast(1) - 1) % explorePool.size]
        return exploitLangs + explorePick
    }

    /**
     * Infers style cues from track metadata independently of the active genre filter chip
     * so tracks within a single genre still rank differently per user taste.
     */
    fun inferTrackStyles(track: Track): Set<TrackStyle> {
        val text = "${track.title} ${track.artist} ${track.album.orEmpty()}".lowercase()
        val styles = mutableSetOf<TrackStyle>()

        if (SAD_OR_SLOW_KEYWORDS.any { text.contains(it) } ||
            listOf("acoustic", "unplugged", "sufi", "stripped", "piano", "ghazal", "qawwali", "lofi", "lo-fi")
                .any { text.contains(it) }
        ) {
            styles.add(TrackStyle.ACOUSTIC_CHILL)
        }
        if (listOf("remix", "party", "dance", "club", "edm", "electronic", "dj ", "mashup", "upbeat", "disco", "bass")
                .any { text.contains(it) }
        ) {
            styles.add(TrackStyle.UPBEAT_DANCE)
        }
        if (listOf("rap", "hip hop", "hip-hop", "cypher", "freestyle", "trap", "drill", "diss")
                .any { text.contains(it) } || track.genre == Genre.HIPHOP
        ) {
            styles.add(TrackStyle.HIPHOP_RAP)
        }
        if (listOf("indie", "alternative", "folk", "rock").any { text.contains(it) } || track.genre == Genre.INDIE) {
            styles.add(TrackStyle.INDIE_ALT)
        }
        if (listOf("90s", "80s", "retro", "classic", "golden", "kishore", "kumar sanu", "alka yagnik", "rafi")
                .any { text.contains(it) } || track.genre == Genre.RETRO
        ) {
            styles.add(TrackStyle.RETRO_CLASSIC)
        }
        if (listOf("love", "ishq", "pyar", "pyaar", "mohabbat", "dil", "romantic", "jaan", "sajna", "tum", "tera", "mere")
                .any { text.contains(it) }
        ) {
            styles.add(TrackStyle.ROMANTIC)
        }

        if (styles.isEmpty()) {
            val defaultStyle = when (track.genre) {
                Genre.DANCE, Genre.PUNJABI, Genre.ENGLISH_POP, Genre.HARYANVI -> TrackStyle.UPBEAT_DANCE
                Genre.ACOUSTIC, Genre.DESI_FOLK -> TrackStyle.ACOUSTIC_CHILL
                Genre.HIPHOP -> TrackStyle.HIPHOP_RAP
                Genre.INDIE, Genre.ROCK -> TrackStyle.INDIE_ALT
                Genre.RETRO -> TrackStyle.RETRO_CLASSIC
                Genre.BOLLYWOOD, Genre.RNB -> TrackStyle.ROMANTIC
            }
            styles.add(defaultStyle)
        }
        return styles
    }

    private val LOW_QUALITY_OR_MIX_REGEX = Regex(
        """(?i)\b(best\s*of|top\s*\d+|best\s*songs|famous\s*songs|jukebox|audio\s*jukebox|all\s*songs|mashup|mega\s*mix|non\s*-?\s*stop|collection|greatest\s*hits|full\s*album|slowed|reverb|8d\s*audio|nightcore|sped\s*up|bass\s*boosted|dj\s*mix|dj\s*remix|party\s*mix|party\s*hits|party\s*songs|club\s*mix|type\s*beat|ringtone|lofi\s*flip|ai\s*cover|ai\s*generated|ai\s*version|suno|udio|karaoke\s*version|instrumental\s*mix|interview|podcast|podcast\s*clip|q\s*&\s*a|talk\s*show|monologue|dialogue|audiobook|commentary|reaction|explained|making\s*of|behind\s*the\s*scenes|teaser|trailer|full\s*video|lyrical\s*video|status\s*video|audio\s*story|stand\s*-?\s*up|promo|episode)\b"""
    )
    private val MASHUP_CROSS_JOIN_REGEX = Regex("""(?i)\S+\s+(?:x|×|vs\.?)\s+\S+""")

    fun isLowQualityOrMixTrack(
        title: String,
        artist: String = "",
        album: String = "",
        durationSec: Int = 0
    ): Boolean {
        if (durationSec > 420) return true
        if (durationSec in 1..44) return true
        if (LOW_QUALITY_OR_MIX_REGEX.containsMatchIn(title)) return true
        if (album.isNotBlank() && LOW_QUALITY_OR_MIX_REGEX.containsMatchIn(album)) return true
        if (MASHUP_CROSS_JOIN_REGEX.containsMatchIn(title)) return true
        if (artist.isNotBlank() && LOW_QUALITY_OR_MIX_REGEX.containsMatchIn(artist)) return true
        return false
    }

    /**
     * Verifies a candidate track from another provider genuinely represents the same song
     * before reusing its preview stream or square cover artwork.
     */
    fun isMatchingTrackCandidate(
        targetTitle: String,
        targetArtist: String,
        candidate: Track
    ): Boolean {
        if (isLowQualityOrMixTrack(candidate.title, candidate.artist, candidate.album.orEmpty(), candidate.durationSeconds)) {
            return false
        }
        val normTarget = com.chandyou.tunelyx.model.normalizeTitle(targetTitle)
        val normCand = com.chandyou.tunelyx.model.normalizeTitle(candidate.title)
        if (normTarget.isEmpty() || normCand.isEmpty()) return false

        val titleMatches = normTarget == normCand ||
            (normTarget.length >= 4 && normCand.contains(normTarget)) ||
            (normCand.length >= 4 && normTarget.contains(normCand))
        if (!titleMatches) {
            val targetTokens = normTarget.split(" ").filter { it.length >= 2 }.toSet()
            val candTokens = normCand.split(" ").filter { it.length >= 2 }.toSet()
            if (targetTokens.isEmpty() || candTokens.isEmpty()) return false
            val overlap = targetTokens.intersect(candTokens).size.toFloat() /
                maxOf(targetTokens.size, candTokens.size).toFloat()
            if (overlap < 0.7f) return false
        }

        val targetArtists = com.chandyou.tunelyx.model.splitArtistNames(targetArtist, targetTitle)
            .map { it.trim().lowercase() }
            .filter { it.length >= 2 && it != "various artists" }
        if (targetArtists.isEmpty()) return normTarget == normCand

        val candArtists = candidate.displayArtists().map { it.trim().lowercase() } +
            listOf(candidate.artist.lowercase())
        return targetArtists.any { tArtist ->
            candArtists.any { cArtist ->
                cArtist.contains(tArtist) || tArtist.contains(cArtist)
            }
        }
    }

    fun filterTracksByExclusion(
        tracks: List<Track>,
        exclusionFilter: DiscoveryExclusionFilter
    ): List<Track> {
        if (exclusionFilter == DiscoveryExclusionFilter.NONE) return tracks
        return tracks.filter { track ->
            if (exclusionFilter.blockedSongIds.contains(track.id)) return@filter false
            val trackKey = normalizeTrackKey(track.title, track.artist, track.album)
            if (exclusionFilter.blockedSongKeys.contains(trackKey)) return@filter false

            val trackArtists = track.displayArtists()
            val excludedArtists = exclusionFilter.allExcludedArtists
            if (excludedArtists.isNotEmpty()) {
                val hasBlockedArtist = excludedArtists.any { blocked ->
                    track.artist.equals(blocked, ignoreCase = true) ||
                        trackArtists.any { it.equals(blocked, ignoreCase = true) }
                }
                if (hasBlockedArtist) return@filter false
            }

            if (exclusionFilter.blockedKeywords.isNotEmpty()) {
                val haystack = "${track.title} ${track.artist} ${track.album.orEmpty()}".lowercase()
                if (exclusionFilter.blockedKeywords.any { kw ->
                        val cleaned = kw.trim().lowercase()
                        cleaned.isNotEmpty() && haystack.contains(cleaned)
                    }
                ) {
                    return@filter false
                }
            }
            true
        }
    }

    fun getDiverseQueryTerm(
        genre: Genre?,
        lang: String,
        artistSeed: String?,
        page: Int,
        concise: Boolean = false,
        exclusionFilter: DiscoveryExclusionFilter = DiscoveryExclusionFilter.NONE,
        isColdStart: Boolean = false,
        preferredArtists: List<String> = emptyList(),
        styleAffinities: Map<TrackStyle, Int> = emptyMap()
    ): String {
        if (!artistSeed.isNullOrBlank()) return if (concise) artistSeed.trim() else "$artistSeed $lang"

        // Periodically blend affinity-seeded top liked artist queries during organic discovery
        if (!isColdStart && page % 3 == 2 && preferredArtists.isNotEmpty()) {
            val safePreferred = preferredArtists.filter { candidateArtist ->
                val lower = candidateArtist.trim().lowercase()
                lower.isNotEmpty() &&
                    exclusionFilter.allExcludedArtists.none { it.equals(lower, ignoreCase = true) } &&
                    exclusionFilter.blockedKeywords.none { lower.contains(it.trim().lowercase()) } &&
                    exclusionFilter.exhaustedQueryTerms.none { it.contains(lower, ignoreCase = true) }
            }
            if (safePreferred.isNotEmpty()) {
                val chosenArtist = safePreferred[(page / 3) % safePreferred.size]
                return if (concise) chosenArtist.trim() else "$chosenArtist ${genre?.displayName ?: lang}"
            }
        }
        if (concise) {
            val concisePool = if (lang.equals("Hindi", ignoreCase = true)) {
                when (genre) {
                    null -> listOf("arijit singh", "pritam", "shreya ghoshal", "atif aslam", "bollywood", "anuv jain")
                    Genre.BOLLYWOOD -> listOf("bollywood", "arijit singh", "pritam", "shreya ghoshal", "hindi film", "hindi movie songs")
                    Genre.HIPHOP -> listOf("hindi rap", "divine", "krsna", "raftaar", "badshah", "emiway")
                    Genre.INDIE -> listOf("anuv jain", "prateek kuhad", "local train", "ritviz", "indie hindi")
                    Genre.DANCE -> listOf("bollywood dance hits", "hindi party hits", "peppy hindi dance", "club hindi songs", "high energy dance")
                    Genre.ACOUSTIC -> listOf("unplugged hindi", "sufi", "lofi hindi", "atif aslam", "acoustic hindi")
                    Genre.RETRO -> listOf("kumar sanu", "kishore kumar", "90s bollywood", "udit narayan")
                    Genre.PUNJABI -> listOf("punjabi", "diljit dosanjh", "karan aujla", "ap dhillon")
                    Genre.ENGLISH_POP -> listOf("pop hits", "dua lipa", "ed sheeran", "taylor swift")
                    Genre.ROCK -> listOf("coldplay", "imagine dragons", "hindi rock", "local train")
                    Genre.RNB -> listOf("the weeknd", "bruno mars", "sza", "rnb hits")
                    Genre.HARYANVI -> listOf("haryanvi", "masoom sharma", "gulzaar chhaniwala")
                    Genre.DESI_FOLK -> listOf("coke studio india", "indian folk", "punjabi folk")
                }
            } else if (lang.equals("English", ignoreCase = true)) {
                when (genre) {
                    null -> listOf("pop music", "ed sheeran", "the weeknd", "dua lipa")
                    Genre.ENGLISH_POP -> listOf("pop hits", "taylor swift", "dua lipa", "billie eilish", "sabrina carpenter")
                    Genre.ROCK -> listOf("rock hits", "alternative rock", "coldplay", "imagine dragons", "linkin park")
                    Genre.RNB -> listOf("rnb soul", "the weeknd", "bruno mars", "sza", "frank ocean")
                    Genre.HIPHOP -> listOf("hip hop", "rap", "kendrick", "drake", "travis scott")
                    Genre.INDIE -> listOf("indie pop", "alternative", "tame impala", "arctic monkeys")
                    Genre.DANCE -> listOf("dance", "edm", "calvin harris", "david guetta", "house")
                    Genre.ACOUSTIC -> listOf("acoustic", "unplugged", "chill acoustic", "ed sheeran")
                    else -> listOf("${genre?.displayName ?: "pop"} hits", "pop")
                }
            } else {
                when (genre) {
                    null -> listOf(lang, "$lang hits", "$lang songs")
                    Genre.HIPHOP -> listOf("$lang rap", "$lang hip hop")
                    Genre.INDIE -> listOf("$lang indie", "$lang pop")
                    Genre.DANCE -> listOf("$lang dance", "$lang party")
                    Genre.ACOUSTIC -> listOf("$lang acoustic", "$lang melody")
                    Genre.PUNJABI -> listOf("punjabi", "diljit dosanjh", "karan aujla")
                    Genre.HARYANVI -> listOf("haryanvi", "masoom sharma", "gulzaar chhaniwala", "haryanvi songs")
                    Genre.DESI_FOLK -> listOf("$lang folk", "desi folk $lang", "$lang ragni")
                    else -> listOf(lang, "$lang hits")
                }
            }
            val safePool = filterQueryPool(concisePool, exclusionFilter, genre, lang, isColdStart, styleAffinities)
            return safePool[(page - 1).coerceAtLeast(0) % safePool.size]
        }

        val pool = if (lang.equals("Hindi", ignoreCase = true)) {
            when (genre) {
                null -> listOf(
                    "new hindi songs bollywood",
                    "arijit singh romantic hindi songs",
                    "pritam bollywood hindi songs",
                    "indian indie hindi acoustic",
                    "hindi party dance songs",
                    "shreya ghoshal bollywood songs",
                    "desi hip hop hindi rap"
                )
                Genre.BOLLYWOOD -> listOf(
                    "latest bollywood hindi trending hits",
                    "bollywood romantic songs hindi",
                    "arijit singh bollywood hits",
                    "pritam hindi movie songs",
                    "shreya ghoshal bollywood hits",
                    "bollywood golden melodies",
                    "latest hindi film songs 2024"
                )
                Genre.HIPHOP -> listOf(
                    "hindi hip hop rap",
                    "desi hip hop trending",
                    "divine emiway hindi rap",
                    "seedhe maut underground rap",
                    "gully gang hindi hip hop"
                )
                Genre.INDIE -> listOf(
                    "hindi indie hits",
                    "prateek kuhad indie pop",
                    "anuv jain hindi acoustic indie",
                    "independent hindi music",
                    "the local train indie rock"
                )
                Genre.DANCE -> listOf(
                    "high energy bollywood dance party hits",
                    "peppy bollywood party dance songs",
                    "upbeat hindi party dance club hits",
                    "fast energetic bollywood dance hits",
                    "punjabi bollywood party dance upbeat"
                )
                Genre.ACOUSTIC -> listOf(
                    "hindi acoustic songs",
                    "bollywood unplugged acoustic sufi",
                    "peaceful acoustic hindi melodies",
                    "sufi acoustic hindi hits",
                    "acoustic guitar hindi songs"
                )
                Genre.RETRO -> listOf(
                    "bollywood retro classic hindi",
                    "90s bollywood golden era hits",
                    "kumar sanu alka yagnik romantic",
                    "udit narayan 90s classic hits",
                    "rd burman kishore kumar classics"
                )
                Genre.PUNJABI -> listOf(
                    "punjabi top hits",
                    "diljit dosanjh punjabi songs",
                    "karan aujla punjabi hits",
                    "latest punjabi trending songs",
                    "sidhu moose wala punjabi"
                )
                Genre.ENGLISH_POP -> listOf("top english pop hits", "billboard hot pop", "dua lipa taylor swift")
                Genre.ROCK -> listOf("modern rock hits", "indian rock the local train", "coldplay imagine dragons")
                Genre.RNB -> listOf("top rnb soul hits", "the weeknd sza", "bruno mars rnb")
                Genre.HARYANVI -> listOf("haryanvi top hits", "masoom sharma haryanvi", "gulzaar chhaniwala songs")
                Genre.DESI_FOLK -> listOf("coke studio folk india", "desi folk melodies", "punjabi haryanvi folk")
            }
        } else {
            when (genre) {
                null -> listOf("$lang top trending hits", "latest $lang songs", "$lang indie pop acoustic", "$lang party dance hits")
                Genre.BOLLYWOOD -> listOf("$lang top trending hits", "latest $lang songs", "$lang movie hits")
                Genre.HIPHOP -> if (lang.equals("English", ignoreCase = true)) {
                    listOf("top hip hop rap hits", "billboard rap hip hop", "trap hip hop hits", "best hip hop songs")
                } else {
                    listOf("$lang hip hop rap", "$lang rap trending", "underground $lang hip hop")
                }
                Genre.INDIE -> if (lang.equals("English", ignoreCase = true)) {
                    listOf("indie pop hits", "alternative indie top songs", "indie folk acoustic", "modern indie rock")
                } else {
                    listOf("$lang indie hits", "$lang indie pop", "independent $lang music")
                }
                Genre.DANCE -> if (lang.equals("English", ignoreCase = true)) {
                    listOf("edm dance party hits", "electronic dance club", "top dance pop hits", "house dance music")
                } else {
                    listOf("$lang dance party songs", "$lang dj remix party", "club dance $lang")
                }
                Genre.ACOUSTIC -> listOf("$lang acoustic unplugged", "$lang acoustic melodies", "peaceful $lang songs")
                Genre.RETRO -> listOf("$lang retro classic hits", "$lang 90s golden hits", "evergreen $lang classics")
                Genre.PUNJABI -> listOf("punjabi top hits", "diljit dosanjh punjabi songs", "karan aujla punjabi hits")
                Genre.ENGLISH_POP -> listOf("english pop top hits", "billboard pop chart toppers", "modern pop essentials")
                Genre.ROCK -> listOf("rock top hits", "alternative classic rock", "modern rock anthems")
                Genre.RNB -> listOf("modern rnb soul hits", "chill rnb classics", "top rnb playlist")
                Genre.HARYANVI -> listOf("latest haryanvi trending songs", "masoom sharma haryanvi hits", "gulzaar chhaniwala hits", "haryanvi dj hits")
                Genre.DESI_FOLK -> listOf("$lang folk songs", "coke studio $lang folk", "traditional $lang folk melodies")
            }
        }
        val safePool = filterQueryPool(pool, exclusionFilter, genre, lang, isColdStart, styleAffinities)
        return safePool[(page - 1).coerceAtLeast(0) % safePool.size]
    }

    private fun filterQueryPool(
        pool: List<String>,
        exclusionFilter: DiscoveryExclusionFilter,
        genre: Genre?,
        lang: String,
        isColdStart: Boolean,
        styleAffinities: Map<TrackStyle, Int> = emptyMap()
    ): List<String> {
        val excludedArtists = exclusionFilter.allExcludedArtists.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val excludedKeywords = exclusionFilter.blockedKeywords.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val exhausted = exclusionFilter.exhaustedQueryTerms

        val filtered = pool.filter { term ->
            val lowerTerm = term.lowercase()
            if (exhausted.any { it.equals(term, ignoreCase = true) }) return@filter false
            if (excludedArtists.any { artist -> lowerTerm.contains(artist) }) return@filter false
            if (excludedKeywords.any { kw -> lowerTerm.contains(kw) }) return@filter false
            true
        }
        if (filtered.isNotEmpty()) {
            if (isColdStart && filtered.size > 2) return filtered.take(3)
            val topStyle = styleAffinities.maxByOrNull { it.value }?.takeIf { it.value >= 55 }?.key
            if (topStyle != null) {
                val styleKeywords = when (topStyle) {
                    TrackStyle.ACOUSTIC_CHILL -> listOf("acoustic", "unplugged", "sufi", "peaceful", "melodies")
                    TrackStyle.UPBEAT_DANCE -> listOf("dance", "party", "edm", "club", "upbeat")
                    TrackStyle.HIPHOP_RAP -> listOf("rap", "hip hop", "trap", "underground")
                    TrackStyle.INDIE_ALT -> listOf("indie", "alternative", "rock", "folk")
                    TrackStyle.RETRO_CLASSIC -> listOf("retro", "classic", "90s", "golden")
                    TrackStyle.ROMANTIC -> listOf("romantic", "love", "melodies")
                }
                return filtered.sortedByDescending { term ->
                    val lower = term.lowercase()
                    if (styleKeywords.any { lower.contains(it) }) 1 else 0
                }
            }
            return filtered
        }

        // Fallback queries free of artist names when every preset artist term was blocked
        val fallbackGenre = genre?.displayName ?: "top hits"
        val cleanFallbacks = listOf(
            "latest $lang $fallbackGenre songs",
            "new $lang $fallbackGenre music",
            "$lang top charts songs",
            "popular $lang music hits"
        ).filter { term ->
            val lower = term.lowercase()
            excludedKeywords.none { lower.contains(it) } &&
                exhausted.none { it.equals(term, ignoreCase = true) }
        }
        return cleanFallbacks.ifEmpty { listOf("latest $lang music") }
    }

    fun generateGradientForTrack(genre: Genre, title: String, artist: String): List<Color> {
        val seed = (title + artist).hashCode().toLong() and 0xFFFFFFFFL
        val hue1 = (seed % 360L).toFloat()
        val hue2 = ((hue1 + 45f + (seed % 40L)) % 360f)
        val color1 = Color.hsl(hue1, 0.85f, 0.52f)
        val color2 = Color.hsl(hue2, 0.90f, 0.38f)
        return listOf(color1, color2)
    }
}
