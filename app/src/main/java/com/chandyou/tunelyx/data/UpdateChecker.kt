package com.chandyou.tunelyx.data

import com.chandyou.tunelyx.data.providers.ProviderHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface UpdateCheckResult {
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data class UpdateAvailable(
        val currentVersion: String,
        val latestVersion: String,
        val releaseName: String,
        val releaseUrl: String,
        val releaseNotes: String = ""
    ) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

data class SemVer(
    val parts: List<Int>,
    val preRelease: String? = null
)

object UpdateChecker {

    const val RELEASES_API_URL = "https://api.github.com/repos/new-chandu/tunelyx/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/new-chandu/tunelyx/releases/latest"

    suspend fun checkLatestRelease(currentVersion: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        val res = ProviderHttpClient.getText(
            urlString = RELEASES_API_URL,
            providerName = "GitHub Releases",
            headers = mapOf(
                "Accept" to "application/vnd.github+json",
                "User-Agent" to "Tunelyx-Android/$currentVersion"
            )
        )
        if (res.errorMessage != null) {
            return@withContext UpdateCheckResult.Error(res.errorMessage)
        }
        val body = res.body
        if (body.isNullOrBlank()) {
            return@withContext UpdateCheckResult.Error("Empty response received from GitHub Releases.")
        }
        parseGitHubReleaseResponse(body, currentVersion)
    }

    internal fun parseGitHubReleaseResponse(rawJson: String, currentVersion: String): UpdateCheckResult {
        val tagName = extractJsonStringField(rawJson, "tag_name")?.trim()
        if (tagName.isNullOrEmpty()) {
            return UpdateCheckResult.Error("No release tag published yet.")
        }
        val releaseName = extractJsonStringField(rawJson, "name")?.trim().orEmpty().ifEmpty { tagName }
        val htmlUrl = extractJsonStringField(rawJson, "html_url")?.trim().orEmpty().ifEmpty { RELEASES_PAGE_URL }
        val rawBody = extractJsonStringField(rawJson, "body").orEmpty()
        val releaseNotes = formatReleaseNotes(rawBody)

        val normalizedLatest = tagName.removePrefix("v").removePrefix("V")
        val normalizedCurrent = currentVersion.trim().removePrefix("v").removePrefix("V")

        return if (isNewerVersion(currentVersion = normalizedCurrent, latestVersion = normalizedLatest)) {
            UpdateCheckResult.UpdateAvailable(
                currentVersion = normalizedCurrent,
                latestVersion = normalizedLatest,
                releaseName = releaseName,
                releaseUrl = htmlUrl,
                releaseNotes = releaseNotes
            )
        } else {
            UpdateCheckResult.UpToDate(currentVersion = normalizedCurrent)
        }
    }

    internal fun formatReleaseNotes(rawBody: String): String {
        val cleaned = rawBody
            .replace("\r\n", "\n")
            .lineSequence()
            .map { line ->
                line.trimEnd()
                    .replace(Regex("^#{1,6}\\s*"), "")
                    .replace("**", "")
            }
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
        return cleaned.ifEmpty { "No patch notes listed for this release." }
    }

    fun parseSemVer(raw: String): SemVer? {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
        if (cleaned.isEmpty()) return null
        val dashIdx = cleaned.indexOf('-')
        val numericPart = (if (dashIdx >= 0) cleaned.substring(0, dashIdx) else cleaned).trim()
        val preRelease = if (dashIdx >= 0) cleaned.substring(dashIdx + 1).trim().takeIf { it.isNotEmpty() } else null
        val segments = numericPart.split('.').map { it.toIntOrNull() ?: return null }
        if (segments.isEmpty()) return null
        return SemVer(parts = segments, preRelease = preRelease)
    }

    fun isNewerVersion(currentVersion: String, latestVersion: String): Boolean {
        val cur = parseSemVer(currentVersion) ?: return false
        val latest = parseSemVer(latestVersion) ?: return false
        val maxLen = maxOf(cur.parts.size, latest.parts.size)
        for (i in 0 until maxLen) {
            val c = cur.parts.getOrElse(i) { 0 }
            val l = latest.parts.getOrElse(i) { 0 }
            if (l > c) return true
            if (l < c) return false
        }
        // Equal numeric version: stable release > pre-release
        return cur.preRelease != null && latest.preRelease == null
    }

    /**
     * Pure-Kotlin scanner for top-level string fields in JSON responses so release parsing works
     * identically on Android runtime and plain JVM unit tests without mocking stubs.
     */
    internal fun extractJsonStringField(json: String, fieldName: String): String? {
        val valIdx = findTopLevelKeyValueStart(json, fieldName) ?: return null
        if (valIdx >= json.length || json[valIdx] != '"') return null
        return readJsonString(json, valIdx)?.first
    }

    private fun findTopLevelKeyValueStart(json: String, fieldName: String): Int? {
        var i = 0
        val n = json.length
        var depth = 0
        while (i < n) {
            val ch = json[i]
            when (ch) {
                '{', '[' -> {
                    depth++
                    i++
                }
                '}', ']' -> {
                    depth--
                    i++
                }
                '"' -> {
                    val (parsed, nextIdx) = readJsonString(json, i) ?: return null
                    i = nextIdx
                    if (depth == 1 && parsed == fieldName) {
                        var j = i
                        while (j < n && json[j].isWhitespace()) j++
                        if (j < n && json[j] == ':') {
                            j++
                            while (j < n && json[j].isWhitespace()) j++
                            return j
                        }
                    }
                }
                else -> i++
            }
        }
        return null
    }

    private fun readJsonString(json: String, startQuoteIdx: Int): Pair<String, Int>? {
        val sb = StringBuilder()
        var i = startQuoteIdx + 1
        val n = json.length
        while (i < n) {
            val ch = json[i]
            if (ch == '"') {
                return sb.toString() to (i + 1)
            }
            if (ch == '\\') {
                if (i + 1 >= n) return null
                when (val esc = json[i + 1]) {
                    '"', '\\', '/' -> sb.append(esc)
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'u' -> {
                        if (i + 5 < n) {
                            val code = json.substring(i + 2, i + 6).toIntOrNull(16)
                            if (code != null) {
                                sb.append(code.toChar())
                                i += 4
                            }
                        }
                    }
                    else -> sb.append(esc)
                }
                i += 2
            } else {
                sb.append(ch)
                i++
            }
        }
        return null
    }
}
