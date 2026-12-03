package com.chandyou.tunelyx.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Converts Indic & Urdu/Perso-Arabic lyric scripts offline into Hinglish and provides
 * cached line-preserving online meaning translation into Hindi or English.
 */
object LyricsTransliterator {

    private const val CONNECT_TIMEOUT_MS = 5000
    private const val READ_TIMEOUT_MS = 6500
    private const val MAX_CACHE_ENTRIES = 64

    private val translatedCache = object : LinkedHashMap<String, List<LyricLine>>(MAX_CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<LyricLine>>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }

    fun hasTransliterableScript(text: String): Boolean {
        for (ch in text) {
            if (isIndicCodePoint(ch.code) || isUrduArabicCodePoint(ch.code)) {
                return true
            }
        }
        return false
    }

    fun hasNonLatinScript(text: String): Boolean {
        for (ch in text) {
            if (ch.code > 0x024F && !Character.isWhitespace(ch) && ch !in '—'..'”' && ch != '♪' && ch != '•') {
                return true
            }
        }
        return false
    }

    fun supportsTranslationForTarget(lines: List<LyricLine>, target: LyricsTranslateTarget): Boolean {
        if (lines.isEmpty()) return false
        return when (target) {
            LyricsTranslateTarget.HINGLISH -> lines.any { hasTransliterableScript(it.text) || hasNonLatinScript(it.text) }
            LyricsTranslateTarget.HINDI, LyricsTranslateTarget.ENGLISH -> true
        }
    }

    suspend fun translateLines(
        trackId: String,
        lines: List<LyricLine>,
        target: LyricsTranslateTarget
    ): Result<List<LyricLine>> {
        if (lines.isEmpty()) return Result.success(lines)
        val cacheKey = "$trackId::${target.name}::${lines.size}::${lines.firstOrNull()?.timestampMs}"
        synchronized(translatedCache) {
            translatedCache[cacheKey]?.let { return Result.success(it) }
        }

        if (target == LyricsTranslateTarget.HINGLISH) {
            val hasOfflineConvertible = lines.any { hasTransliterableScript(it.text) }
            val hasOtherNonLatin = lines.any { hasNonLatinScript(it.text) }
            if (hasOfflineConvertible) {
                val out = lines.map { transliterateLine(it) }
                synchronized(translatedCache) { translatedCache[cacheKey] = out }
                return Result.success(out)
            }
            if (!hasOtherNonLatin) {
                return Result.success(lines)
            }
            // Non-Indic/Urdu non-Latin scripts (e.g., Hangul/Japanese/Russian) fall through to English meaning
            return fetchRemoteTranslation(lines, targetCode = "en", cacheKey = cacheKey)
        }

        return fetchRemoteTranslation(lines, targetCode = target.languageCode, cacheKey = cacheKey)
    }

    private suspend fun fetchRemoteTranslation(
        lines: List<LyricLine>,
        targetCode: String,
        cacheKey: String
    ): Result<List<LyricLine>> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val payloadText = lines.joinToString("\n") { it.text.replace('\n', ' ').trim() }
            val encoded = URLEncoder.encode(payloadText, "UTF-8")
            val endpoint = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$targetCode&dt=t&q=$encoded"
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", "Tunelyx/1.1 (Android)")
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("Translation service unavailable (HTTP $code)."))
            }
            val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            val translatedStrings = parseGoogleTranslateResponse(body, lines.size)
                ?: return@withContext Result.failure(IllegalStateException("Unable to read translated lyrics response."))

            val mapped = lines.mapIndexed { idx, line ->
                val rawTranslated = translatedStrings.getOrNull(idx)?.trim().orEmpty().ifBlank { line.text }
                remapTranslatedLineWords(line, rawTranslated)
            }
            synchronized(translatedCache) {
                translatedCache[cacheKey] = mapped
            }
            Result.success(mapped)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Translation failed. Check internet connection."))
        } finally {
            conn?.disconnect()
        }
    }

    internal fun parseGoogleTranslateResponse(jsonBody: String, expectedLineCount: Int): List<String>? {
        val trimmed = jsonBody.trimStart()
        if (!trimmed.startsWith("[[")) return null

        // Extract string at index 0 of each top-level segment inside root[0] without android.jar JSONArray stubs
        val chunkTexts = mutableListOf<String>()
        val joined = StringBuilder()
        var i = 0
        var depth = 0
        var foundOuter = false
        var expectingFirstSegmentString = false

        while (i < trimmed.length) {
            val ch = trimmed[i]
            when {
                ch == '[' -> {
                    depth++
                    if (depth == 2 && !foundOuter) {
                        foundOuter = true
                    } else if (foundOuter && depth == 3) {
                        expectingFirstSegmentString = true
                    }
                }
                ch == ']' -> {
                    if (foundOuter && depth == 2) break
                    depth = (depth - 1).coerceAtLeast(0)
                    expectingFirstSegmentString = false
                }
                ch == '"' && foundOuter && depth == 3 && expectingFirstSegmentString -> {
                    val (decoded, nextIdx) = readJsonString(trimmed, i) ?: return null
                    joined.append(decoded)
                    chunkTexts.add(decoded.trimEnd('\r', '\n'))
                    expectingFirstSegmentString = false
                    i = nextIdx
                    continue
                }
                ch == '"' -> {
                    val (_, nextIdx) = readJsonString(trimmed, i) ?: return null
                    expectingFirstSegmentString = false
                    i = nextIdx
                    continue
                }
                ch != ',' && !ch.isWhitespace() && depth == 3 -> {
                    expectingFirstSegmentString = false
                }
            }
            i++
        }

        if (joined.isBlank()) return null
        val byNewline = joined.toString()
            .replace("\r\n", "\n")
            .trimEnd('\n')
            .split('\n')
        return when {
            byNewline.size >= expectedLineCount -> byNewline.take(expectedLineCount)
            chunkTexts.size == expectedLineCount -> chunkTexts
            else -> byNewline
        }
    }

    private fun readJsonString(src: String, quoteStart: Int): Pair<String, Int>? {
        val sb = StringBuilder()
        var idx = quoteStart + 1
        while (idx < src.length) {
            val c = src[idx]
            if (c == '"') {
                return sb.toString() to (idx + 1)
            }
            if (c == '\\') {
                idx++
                if (idx >= src.length) return null
                when (val esc = src[idx]) {
                    '"', '\\', '/' -> sb.append(esc)
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'u' -> {
                        if (idx + 4 >= src.length) return null
                        val code = src.substring(idx + 1, idx + 5).toIntOrNull(16) ?: return null
                        sb.append(code.toChar())
                        idx += 4
                    }
                    else -> sb.append(esc)
                }
            } else {
                sb.append(c)
            }
            idx++
        }
        return null
    }

    private fun remapTranslatedLineWords(line: LyricLine, translatedText: String): LyricLine {
        if (line.words.isEmpty()) {
            return line.copy(text = translatedText)
        }
        val firstTs = line.words.first().timestampMs
        val lastTs = (line.endTimestampMs ?: (line.words.last().timestampMs + 350L)).coerceAtLeast(firstTs + 300L)
        val tokens = translatedText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return line.copy(text = translatedText, words = emptyList())
        val span = (lastTs - firstTs).coerceAtLeast(1L)
        val remappedWords = tokens.mapIndexed { idx, token ->
            val ts = firstTs + (span * idx / tokens.size.coerceAtLeast(1))
            LyricWord(timestampMs = ts, text = token)
        }
        return line.copy(text = translatedText, words = remappedWords)
    }

    fun transliterateLine(line: LyricLine): LyricLine {
        val translatedText = toHinglish(line.text)
        val translatedWords = if (line.words.isEmpty()) {
            emptyList()
        } else {
            line.words.map { word ->
                word.copy(text = toHinglish(word.text))
            }
        }
        return line.copy(text = translatedText, words = translatedWords)
    }

    fun toHinglish(input: String): String {
        if (input.isEmpty() || !hasTransliterableScript(input)) return input
        val out = StringBuilder(input.length + 12)
        val indicToken = StringBuilder()
        val urduToken = StringBuilder()

        fun flushTokens() {
            if (indicToken.isNotEmpty()) {
                out.append(transliterateWordToken(indicToken.toString()))
                indicToken.setLength(0)
            }
            if (urduToken.isNotEmpty()) {
                out.append(transliterateUrduWord(urduToken.toString()))
                urduToken.setLength(0)
            }
        }

        for (ch in input) {
            val code = ch.code
            when {
                isIndicCodePoint(code) -> {
                    if (urduToken.isNotEmpty()) {
                        out.append(transliterateUrduWord(urduToken.toString()))
                        urduToken.setLength(0)
                    }
                    indicToken.append(ch)
                }
                isUrduArabicCodePoint(code) -> {
                    if (indicToken.isNotEmpty()) {
                        out.append(transliterateWordToken(indicToken.toString()))
                        indicToken.setLength(0)
                    }
                    urduToken.append(ch)
                }
                else -> {
                    flushTokens()
                    out.append(ch)
                }
            }
        }
        flushTokens()
        return out.toString()
    }

    private fun isIndicCodePoint(code: Int): Boolean {
        return code in 0x0900..0x097F || // Devanagari (Hindi / Marathi)
            code in 0x0A00..0x0A7F ||    // Gurmukhi (Punjabi)
            code in 0x0980..0x09FF ||    // Bengali
            code in 0x0A80..0x0AFF ||    // Gujarati
            code in 0x0B80..0x0BFF ||    // Tamil
            code in 0x0C00..0x0C7F ||    // Telugu
            code in 0x0C80..0x0CFF ||    // Kannada
            code in 0x0D00..0x0D7F       // Malayalam
    }

    private fun isUrduArabicCodePoint(code: Int): Boolean {
        return code in 0x0600..0x06FF ||
            code in 0x0750..0x077F ||
            code in 0xFB50..0xFDFF ||
            code in 0xFE70..0xFEFF
    }

    private fun transliterateUrduWord(word: String): String {
        val sb = StringBuilder(word.length * 2)
        var i = 0
        while (i < word.length) {
            val ch = word[i]
            val next = word.getOrNull(i + 1)

            // Do-chashmi he (ھ) creates aspirated consonants in Urdu: بھ پھ تھ ٹھ جھ چھ دھ ڈھ رھ کھ گھ
            if (next == '\u06BE') {
                val base = URDU_CONSONANTS[ch]
                if (base != null) {
                    sb.append(base).append('h')
                    i += 2
                    continue
                }
            }

            // Shadda (\u0651) doubles the preceding consonant
            if (ch == '\u0651') {
                if (sb.isNotEmpty()) {
                    sb.append(sb.last())
                }
                i++
                continue
            }

            val mapped = URDU_DIRECT_MAP[ch]
            if (mapped != null) {
                sb.append(mapped)
                i++
                continue
            }

            val vowel = when (ch) {
                '\u0627' -> if (i == 0) "a" else "aa" // Alif
                '\u0622' -> "aa" // Alif madd
                '\u0623', '\u0625' -> "a"
                '\u0648' -> if (i == 0) "w" else "o" // Vao
                '\u06CC', '\u064A' -> if (i == 0) "y" else "i" // Choti ye
                '\u06D2' -> "e" // Badi ye
                '\u06C1', '\u0647' -> if (i == word.lastIndex) "a" else "h" // Gol he
                '\u06BE' -> "h"
                '\u0621', '\u0624', '\u0626' -> "" // Hamza
                '\u064E' -> "a" // Zabar
                '\u0650' -> "i" // Zer
                '\u064F' -> "u" // Pesh
                '\u064B', '\u064D', '\u064C', '\u0652', '\u0654' -> ""
                else -> null
            }
            if (vowel != null) {
                sb.append(vowel)
            }
            i++
        }
        return sb.toString().ifBlank { word }
    }

    private fun transliterateWordToken(word: String): String {
        val normalized = normalizeIndicScript(word)
        val result = StringBuilder(normalized.length * 2)
        var i = 0
        var consonantCount = 0
        var pendingSchwa = false
        var doubleNextConsonant = false

        while (i < normalized.length) {
            val ch = normalized[i]
            val next = normalized.getOrNull(i + 1)

            // Punjabi Gurmukhi Addak doubles the following consonant sound
            if (ch == '\u0A71') {
                if (pendingSchwa) {
                    result.append('a')
                    pendingSchwa = false
                }
                doubleNextConsonant = true
                i++
                continue
            }

            // Virama / Halant suppresses inherent schwa of previous consonant
            if (ch == '\u094D') {
                pendingSchwa = false
                i++
                continue
            }

            // Nukta modifier handled by lookahead on base consonant or ignored safely
            if (ch == '\u093C') {
                i++
                continue
            }

            // Nasalization / Visarga
            if (ch == '\u0902' || ch == '\u0901' || ch == '\u0A70') {
                if (pendingSchwa) {
                    result.append('a')
                    pendingSchwa = false
                }
                val nextBase = next?.let { DEVANAGARI_CONSONANTS[it] }
                result.append(
                    if (nextBase != null && (nextBase.startsWith("p") || nextBase.startsWith("b") || nextBase.startsWith("m"))) {
                        'm'
                    } else {
                        'n'
                    }
                )
                i++
                continue
            }
            if (ch == '\u0903') {
                if (pendingSchwa) {
                    result.append('a')
                    pendingSchwa = false
                }
                result.append('h')
                i++
                continue
            }

            // Nukta consonant pairs (e.g. क़, ख़, ग़, ज़, ड़, ढ़, फ़)
            val nuktaConsonant = if (next == '\u093C') DEVANAGARI_NUKTA_CONSONANTS[ch] else null
            if (nuktaConsonant != null) {
                if (pendingSchwa) {
                    result.append('a')
                }
                if (doubleNextConsonant && nuktaConsonant.isNotEmpty()) {
                    result.append(nuktaConsonant.first())
                    doubleNextConsonant = false
                }
                result.append(nuktaConsonant)
                consonantCount++
                pendingSchwa = true
                i += 2
                continue
            }

            // Special conjunct shortcuts (क्ष, त्र, ज्ञ)
            if (next == '\u094D') {
                val third = normalized.getOrNull(i + 2)
                val conjunct = when {
                    ch == 'क' && third == 'ष' -> "ksh"
                    ch == 'त' && third == 'र' -> "tr"
                    ch == 'ज' && third == 'ञ' -> "gy"
                    else -> null
                }
                if (conjunct != null) {
                    if (pendingSchwa) {
                        result.append('a')
                    }
                    result.append(conjunct)
                    consonantCount++
                    pendingSchwa = true
                    i += 3
                    continue
                }
            }

            val matra = DEVANAGARI_MATRAS[ch]
            if (matra != null) {
                pendingSchwa = false
                val isFinalLongA = matra == "aa" && i == normalized.lastIndex
                result.append(if (isFinalLongA) "a" else matra)
                i++
                continue
            }

            val indepVowel = DEVANAGARI_VOWELS[ch]
            if (indepVowel != null) {
                if (pendingSchwa) {
                    result.append('a')
                    pendingSchwa = false
                }
                result.append(indepVowel)
                i++
                continue
            }

            val consonant = DEVANAGARI_CONSONANTS[ch]
            if (consonant != null) {
                if (pendingSchwa) {
                    result.append('a')
                }
                if (doubleNextConsonant && consonant.isNotEmpty()) {
                    result.append(consonant.first())
                    doubleNextConsonant = false
                }
                result.append(consonant)
                consonantCount++
                pendingSchwa = true
                i++
                continue
            }

            if (pendingSchwa) {
                result.append('a')
                pendingSchwa = false
            }
            result.append(ch)
            i++
        }

        // Hindi/Punjabi schwa-deletion rule: keep inherent 'a' only on single-consonant CV words (e.g. न -> na)
        if (pendingSchwa && consonantCount <= 1) {
            result.append('a')
        }
        return result.toString()
    }

    /**
     * Maps Gurmukhi (0x0A00..0x0A7F), Bengali (0x0980..0x09FF), and Gujarati (0x0A80..0x0AFF)
     * codepoints cleanly onto their Devanagari phonological equivalents while preserving Gurmukhi Addak (0x0A71) & Tippi (0x0A70).
     */
    private fun normalizeIndicScript(word: String): String {
        val sb = StringBuilder(word.length)
        var i = 0
        while (i < word.length) {
            val ch = word[i]
            val next = word.getOrNull(i + 1)
            val code = ch.code
            // Handle Gurmukhi vowel bearers ੲ (Iri) and ੳ (Ura) paired with vowel signs
            if (ch == '\u0A72') { // ੲ + ਿ/ੀ/ੇ -> इ/ई/ए
                when (next) {
                    '\u0A3F' -> { sb.append('इ'); i += 2; continue }
                    '\u0A40' -> { sb.append('ई'); i += 2; continue }
                    '\u0A47' -> { sb.append('ए'); i += 2; continue }
                    else -> { sb.append('इ'); i++; continue }
                }
            }
            if (ch == '\u0A73') { // ੳ + ੁ/ੂ/ੋ -> उ/ऊ/ओ
                when (next) {
                    '\u0A41' -> { sb.append('उ'); i += 2; continue }
                    '\u0A42' -> { sb.append('ऊ'); i += 2; continue }
                    '\u0A4B' -> { sb.append('ओ'); i += 2; continue }
                    else -> { sb.append('उ'); i++; continue }
                }
            }
            val mapped = when {
                ch == '\u0A70' -> '\u0902' // Tippi -> Anusvara
                ch == '\u0A71' -> '\u0A71' // Keep Gurmukhi Addak
                code == 0x0A59 -> { sb.append("ख\u093C"); i++; continue } // ਖ਼
                code == 0x0A5A -> { sb.append("ग\u093C"); i++; continue } // ਗ਼
                code == 0x0A5B -> { sb.append("ज\u093C"); i++; continue } // ਜ਼
                code == 0x0A5C -> { sb.append("ड़"); i++; continue }      // ੜ
                code == 0x0A5E -> { sb.append("फ\u093C"); i++; continue } // ਫ਼
                code == 0x0A33 -> { sb.append("ल"); i++; continue }       // ਲ਼
                code == 0x0A36 -> { sb.append("श"); i++; continue }       // ਸ਼
                code in 0x0A01..0x0A4D -> (code - 0x0100).toChar()
                code in 0x0981..0x09CD -> (code - 0x0080).toChar()
                code in 0x0A81..0x0ACD -> (code - 0x0180).toChar()
                // Dravidian block normalizations onto Devanagari phonological layout
                code == 0x0BB1 -> { sb.append("र"); i++; continue } // Tamil RRA
                code == 0x0BB4 -> { sb.append("ज़"); i++; continue } // Tamil LLLA
                code == 0x0BB3 -> { sb.append("ल"); i++; continue } // Tamil LLA
                code == 0x0BA9 -> { sb.append("न"); i++; continue } // Tamil NNNA
                code in 0x0B82..0x0BCD -> (code - 0x0280).toChar() // Tamil -> Devanagari
                code in 0x0C01..0x0C4D -> (code - 0x0300).toChar() // Telugu -> Devanagari
                code in 0x0C81..0x0CCD -> (code - 0x0380).toChar() // Kannada -> Devanagari
                code in 0x0D01..0x0D4D -> (code - 0x0400).toChar() // Malayalam -> Devanagari
                else -> ch
            }
            sb.append(mapped)
            i++
        }
        return sb.toString()
    }

    private val DEVANAGARI_VOWELS = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee",
        'उ' to "u", 'ऊ' to "oo", 'ऋ' to "ri", 'ए' to "e",
        'ऐ' to "ai", 'ओ' to "o", 'औ' to "au"
    )

    private val DEVANAGARI_MATRAS = mapOf(
        'ा' to "aa", 'ि' to "i", 'ी' to "ee",
        'ु' to "u", 'ू' to "oo", 'ृ' to "ri",
        'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au",
        'ॅ' to "ae", 'ॉ' to "o"
    )

    private val DEVANAGARI_CONSONANTS = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "ny",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'ळ' to "l", 'व' to "v",
        'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h"
    )

    private val DEVANAGARI_NUKTA_CONSONANTS = mapOf(
        'क' to "q", 'ख' to "kh", 'ग' to "gh",
        'ज' to "z", 'ड' to "r", 'ढ' to "rh",
        'फ' to "f"
    )

    private val URDU_CONSONANTS = mapOf(
        '\u0628' to "b", '\u067E' to "p", '\u062A' to "t", '\u0679' to "t",
        '\u062C' to "j", '\u0686' to "ch", '\u062F' to "d", '\u0688' to "d",
        '\u0631' to "r", '\u0691' to "r", '\u06A9' to "k", '\u0643' to "k",
        '\u06AF' to "g", '\u0644' to "l", '\u0645' to "m", '\u0646' to "n"
    )

    private val URDU_DIRECT_MAP = mapOf(
        '\u0628' to "b", '\u067E' to "p", '\u062A' to "t", '\u0679' to "t",
        '\u062B' to "s", '\u062C' to "j", '\u0686' to "ch", '\u062D' to "h",
        '\u062E' to "kh", '\u062F' to "d", '\u0688' to "d", '\u0630' to "z",
        '\u0631' to "r", '\u0691' to "r", '\u0632' to "z", '\u0698' to "zh",
        '\u0633' to "s", '\u0634' to "sh", '\u0635' to "s", '\u0636' to "z",
        '\u0637' to "t", '\u0638' to "z", '\u0639' to "a", '\u063A' to "gh",
        '\u0641' to "f", '\u0642' to "q", '\u06A9' to "k", '\u0643' to "k",
        '\u06AF' to "g", '\u0644' to "l", '\u0645' to "m", '\u0646' to "n",
        '\u06BA' to "n", '\u06C3' to "t"
    )
}
