package com.chandyou.tunelyx.data

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.Track
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class InstalledMusicApp(
    val packageName: String,
    val displayName: String,
    val icon: Drawable? = null
)

data class ExternalPlayerOption(
    val packageName: String,
    val displayName: String
)

internal data class MusicAppDescriptor(
    val packageName: String,
    val displayName: String,
    val nativeProvider: MusicProvider? = null,
    val primarySearchUri: (query: String, encoded: String, pathEncoded: String) -> String,
    val fallbackSearchUrl: (encoded: String, pathEncoded: String) -> String
)

object ExternalPlayerHelper {

    internal val KNOWN_MUSIC_APPS = listOf(
        MusicAppDescriptor(
            packageName = "com.spotify.music",
            displayName = "Spotify",
            primarySearchUri = { _, encoded, _ -> "spotify:search:$encoded" },
            fallbackSearchUrl = { _, pathEncoded -> "https://open.spotify.com/search/$pathEncoded" }
        ),
        MusicAppDescriptor(
            packageName = "com.google.android.apps.youtube.music",
            displayName = "YouTube Music",
            nativeProvider = MusicProvider.YOUTUBE_MUSIC,
            primarySearchUri = { _, encoded, _ -> "https://music.youtube.com/search?q=$encoded" },
            fallbackSearchUrl = { encoded, _ -> "https://music.youtube.com/search?q=$encoded" }
        ),
        MusicAppDescriptor(
            packageName = "com.jio.media.jiobeats",
            displayName = "JioSaavn",
            nativeProvider = MusicProvider.JIOSAAVN,
            primarySearchUri = { _, _, pathEncoded -> "https://www.jiosaavn.com/search/song/$pathEncoded" },
            fallbackSearchUrl = { _, pathEncoded -> "https://www.jiosaavn.com/search/song/$pathEncoded" }
        ),
        MusicAppDescriptor(
            packageName = "com.apple.android.music",
            displayName = "Apple Music",
            nativeProvider = MusicProvider.ITUNES,
            primarySearchUri = { _, encoded, _ -> "https://music.apple.com/search?term=$encoded" },
            fallbackSearchUrl = { encoded, _ -> "https://music.apple.com/search?term=$encoded" }
        ),
        MusicAppDescriptor(
            packageName = "com.amazon.mp3",
            displayName = "Amazon Music",
            primarySearchUri = { _, _, pathEncoded -> "https://music.amazon.com/search/$pathEncoded" },
            fallbackSearchUrl = { _, pathEncoded -> "https://music.amazon.com/search/$pathEncoded" }
        ),
        MusicAppDescriptor(
            packageName = "com.bsbportal.music",
            displayName = "Wynk Music",
            primarySearchUri = { _, encoded, _ -> "https://wynk.in/music/search?q=$encoded" },
            fallbackSearchUrl = { encoded, _ -> "https://wynk.in/music/search?q=$encoded" }
        ),
        MusicAppDescriptor(
            packageName = "com.gaana",
            displayName = "Gaana",
            primarySearchUri = { _, _, pathEncoded -> "https://gaana.com/search/$pathEncoded" },
            fallbackSearchUrl = { _, pathEncoded -> "https://gaana.com/search/$pathEncoded" }
        ),
        MusicAppDescriptor(
            packageName = "com.soundcloud.android",
            displayName = "SoundCloud",
            primarySearchUri = { _, encoded, _ -> "https://soundcloud.com/search?q=$encoded" },
            fallbackSearchUrl = { encoded, _ -> "https://soundcloud.com/search?q=$encoded" }
        )
    )

    val ALL_PLAYER_OPTIONS: List<ExternalPlayerOption> = KNOWN_MUSIC_APPS.map {
        ExternalPlayerOption(packageName = it.packageName, displayName = it.displayName)
    }

    fun findPlayerOption(packageName: String?): ExternalPlayerOption? {
        if (packageName.isNullOrBlank()) return null
        return ALL_PLAYER_OPTIONS.firstOrNull { it.packageName == packageName }
    }

    fun buildSearchQuery(track: Track): String {
        val raw = "${track.title} ${track.artist}".trim().replace(Regex("\\s+"), " ")
        return raw.ifBlank { track.title.ifBlank { track.artist } }
    }

    fun buildGoogleSearchUrl(track: Track): String {
        val query = buildSearchQuery(track)
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        return "https://www.google.com/search?q=$encoded"
    }

    fun buildTargetUrisForApp(track: Track, packageName: String): List<String> {
        val descriptor = KNOWN_MUSIC_APPS.firstOrNull { it.packageName == packageName }
            ?: return listOf(track.platformShareUrl(), buildGoogleSearchUrl(track))

        val query = buildSearchQuery(track)
        val formEncoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val pathEncoded = formEncoded.replace("+", "%20")

        val uris = LinkedHashSet<String>()
        // If track originated natively from this exact streaming service and has a direct song URL, try it first
        if (descriptor.nativeProvider == track.provider) {
            val direct = track.platformShareUrl()
            val isDirectTrackUrl = when (track.provider) {
                MusicProvider.YOUTUBE_MUSIC -> direct.contains("watch?v=")
                MusicProvider.JIOSAAVN -> direct.contains("/song/")
                MusicProvider.ITUNES, MusicProvider.AUTO -> false
            }
            if (isDirectTrackUrl) {
                uris.add(direct)
            }
        }
        uris.add(descriptor.primarySearchUri(query, formEncoded, pathEncoded))
        uris.add(descriptor.fallbackSearchUrl(formEncoded, pathEncoded))
        return uris.toList()
    }

    fun detectInstalledMusicApps(context: Context): List<InstalledMusicApp> {
        val pm = context.packageManager
        val installed = mutableListOf<InstalledMusicApp>()
        for (descriptor in KNOWN_MUSIC_APPS) {
            try {
                val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getApplicationInfo(
                        descriptor.packageName,
                        PackageManager.ApplicationInfoFlags.of(0L)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    pm.getApplicationInfo(descriptor.packageName, 0)
                }
                if (!appInfo.enabled) continue
                val label = pm.getApplicationLabel(appInfo).toString().ifBlank { descriptor.displayName }
                val icon = runCatching { pm.getApplicationIcon(appInfo) }.getOrNull()
                installed.add(
                    InstalledMusicApp(
                        packageName = descriptor.packageName,
                        displayName = label,
                        icon = icon
                    )
                )
            } catch (_: Exception) {
                // App not installed or inaccessible
            }
        }
        return installed
    }

    fun preferredPlayerWebUrl(track: Track, packageName: String): String {
        val descriptor = KNOWN_MUSIC_APPS.firstOrNull { it.packageName == packageName }
            ?: return track.platformShareUrl()
        val uris = buildTargetUrisForApp(track, packageName)
        return uris.firstOrNull { it.startsWith("https://") || it.startsWith("http://") }
            ?: descriptor.fallbackSearchUrl(
                URLEncoder.encode(buildSearchQuery(track), StandardCharsets.UTF_8.name()),
                URLEncoder.encode(buildSearchQuery(track), StandardCharsets.UTF_8.name()).replace("+", "%20")
            )
    }

    fun isAppInstalled(context: Context, packageName: String): Boolean {
        val pm = context.packageManager
        return try {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            appInfo.enabled
        } catch (_: Exception) {
            false
        }
    }

    fun launchTrackInApp(context: Context, track: Track, packageName: String): Boolean {
        val descriptor = KNOWN_MUSIC_APPS.firstOrNull { it.packageName == packageName }
        val query = buildSearchQuery(track)
        val installed = isAppInstalled(context, packageName)

        if (installed) {
            // 1. Direct native track link when provider matches (plays directly in target app)
            if (descriptor != null && descriptor.nativeProvider == track.provider) {
                val directUrl = buildTargetUrisForApp(track, packageName).firstOrNull()
                if (directUrl != null && tryStartViewUri(context, directUrl, packageName)) {
                    return true
                }
            }

            // 2. Auto-play / play-from-search intent (plays or opens search results inside target player)
            if (tryStartPlayFromSearch(context, track, query, packageName)) {
                return true
            }

            // 3. In-app search URIs (e.g., spotify:search:<query>, music.youtube.com/search?q=...)
            for (uri in buildTargetUrisForApp(track, packageName)) {
                if (tryStartViewUri(context, uri, packageName)) {
                    return true
                }
            }
        }

        // 4. Open that selected player's own web URL song/search page even when app is not installed
        if (descriptor != null && tryStartViewUri(context, preferredPlayerWebUrl(track, packageName), targetPackage = null)) {
            return true
        }

        // 5. Final fallback: Google Search for the track
        return openGoogleSearchFallback(context, track)
    }

    fun openGoogleSearchFallback(context: Context, track: Track): Boolean {
        return tryStartViewUri(context, buildGoogleSearchUrl(track), targetPackage = null)
    }

    private fun tryStartPlayFromSearch(
        context: Context,
        track: Track,
        query: String,
        packageName: String
    ): Boolean {
        return try {
            val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                setPackage(packageName)
                putExtra(SearchManager.QUERY, query)
                putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/audio")
                putExtra(MediaStore.EXTRA_MEDIA_TITLE, track.title)
                putExtra(MediaStore.EXTRA_MEDIA_ARTIST, track.artist)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val resolved = context.packageManager.resolveActivity(intent, 0) ?: return false
            if (!resolved.activityInfo.exported) return false
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun tryStartViewUri(context: Context, uriString: String, targetPackage: String?): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriString)).apply {
                if (!targetPackage.isNullOrBlank()) {
                    setPackage(targetPackage)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }
}
