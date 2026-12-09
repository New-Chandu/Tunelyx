package com.chandyou.tunelyx.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import androidx.compose.ui.graphics.Color
import com.chandyou.tunelyx.model.Genre
import com.chandyou.tunelyx.model.HistoryRecord
import com.chandyou.tunelyx.model.MusicProvider
import com.chandyou.tunelyx.model.SwipeDirection
import com.chandyou.tunelyx.model.Track

open class TunelyxDbHelper(context: Context) : SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        const val DATABASE_NAME = "tunelyx_library.db"
        const val DATABASE_VERSION = 2

        // Table: Saved Tracks
        const val TABLE_SAVED_TRACKS = "saved_tracks"
        const val COL_ID = "id"
        const val COL_TITLE = "title"
        const val COL_ARTIST = "artist"
        const val COL_GENRE = "genre"
        const val COL_DURATION = "duration_seconds"
        const val COL_BPM = "bpm"
        const val COL_KEY = "musical_key"
        const val COL_PREVIEW_URL = "preview_url"
        const val COL_GLOW_COLOR = "glow_color"
        const val COL_SAVED_AT = "saved_at_timestamp"
        const val COL_ARTWORK_URL = "artwork_url"
        const val COL_PROVIDER = "provider"
        const val COL_ALBUM = "album"
        const val COL_LANGUAGE = "language"

        // Table: Swipe History
        const val TABLE_HISTORY = "swipe_history"
        const val COL_HIST_TRACK_ID = "track_id"
        const val COL_HIST_ACTION = "action"
        const val COL_HIST_TIMESTAMP = "timestamp"
        const val COL_HIST_PROVIDER = "provider"
        const val COL_HIST_TITLE = "title"
        const val COL_HIST_ARTIST = "artist"
        const val COL_HIST_GENRE = "genre"
        const val COL_HIST_ARTWORK_URL = "artwork_url"
        const val COL_HIST_PREVIEW_URL = "preview_url"
        const val COL_HIST_ALBUM = "album"
        const val COL_HIST_LANGUAGE = "language"

        // Table: Persistent Discover Deck Cache
        const val TABLE_CACHED_DECK = "cached_deck"
        const val COL_CACHE_MOOD = "mood_name"
        const val COL_CACHE_POSITION = "position"
    }

    private val createCachedDeckTableSql = """
        CREATE TABLE IF NOT EXISTS $TABLE_CACHED_DECK (
            $COL_ID TEXT NOT NULL,
            $COL_CACHE_MOOD TEXT NOT NULL,
            $COL_CACHE_POSITION INTEGER NOT NULL,
            $COL_TITLE TEXT NOT NULL,
            $COL_ARTIST TEXT NOT NULL,
            $COL_GENRE TEXT NOT NULL,
            $COL_DURATION INTEGER NOT NULL DEFAULT 0,
            $COL_BPM INTEGER,
            $COL_KEY TEXT,
            $COL_PREVIEW_URL TEXT,
            $COL_GLOW_COLOR INTEGER NOT NULL,
            $COL_ARTWORK_URL TEXT,
            $COL_PROVIDER TEXT NOT NULL,
            $COL_ALBUM TEXT,
            $COL_LANGUAGE TEXT,
            PRIMARY KEY ($COL_ID, $COL_CACHE_MOOD)
        )
    """.trimIndent()

    override fun onCreate(db: SQLiteDatabase) {
        val createSavedTracksTable = """
            CREATE TABLE IF NOT EXISTS $TABLE_SAVED_TRACKS (
                $COL_ID TEXT PRIMARY KEY,
                $COL_TITLE TEXT NOT NULL,
                $COL_ARTIST TEXT NOT NULL,
                $COL_GENRE TEXT NOT NULL,
                $COL_DURATION INTEGER NOT NULL DEFAULT 30,
                $COL_BPM INTEGER,
                $COL_KEY TEXT,
                $COL_PREVIEW_URL TEXT,
                $COL_GLOW_COLOR INTEGER NOT NULL,
                $COL_SAVED_AT INTEGER NOT NULL,
                $COL_ARTWORK_URL TEXT,
                $COL_PROVIDER TEXT NOT NULL,
                $COL_ALBUM TEXT,
                $COL_LANGUAGE TEXT
            )
        """.trimIndent()

        val createHistoryTable = """
            CREATE TABLE IF NOT EXISTS $TABLE_HISTORY (
                $COL_HIST_TRACK_ID TEXT PRIMARY KEY,
                $COL_HIST_ACTION TEXT NOT NULL,
                $COL_HIST_TIMESTAMP INTEGER NOT NULL,
                $COL_HIST_PROVIDER TEXT NOT NULL,
                $COL_HIST_TITLE TEXT,
                $COL_HIST_ARTIST TEXT,
                $COL_HIST_GENRE TEXT,
                $COL_HIST_ARTWORK_URL TEXT,
                $COL_HIST_PREVIEW_URL TEXT,
                $COL_HIST_ALBUM TEXT,
                $COL_HIST_LANGUAGE TEXT
            )
        """.trimIndent()

        db.execSQL(createSavedTracksTable)
        db.execSQL(createHistoryTable)
        db.execSQL(createCachedDeckTableSql)
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_history_timestamp ON $TABLE_HISTORY ($COL_HIST_TIMESTAMP)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_saved_at ON $TABLE_SAVED_TRACKS ($COL_SAVED_AT)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_cached_deck_mood ON $TABLE_CACHED_DECK ($COL_CACHE_MOOD, $COL_CACHE_POSITION)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL(createCachedDeckTableSql)
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_cached_deck_mood ON $TABLE_CACHED_DECK ($COL_CACHE_MOOD, $COL_CACHE_POSITION)")
        }
    }

    /**
     * Allows clean downgrade from a newer local schema (e.g. v3 without bpm/musical_key)
     * back to v2 without losing any saved tracks, history, or cached deck entries.
     */
    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        ensureColumnExists(db, TABLE_SAVED_TRACKS, COL_BPM, "INTEGER")
        ensureColumnExists(db, TABLE_SAVED_TRACKS, COL_KEY, "TEXT")
        ensureColumnExists(db, TABLE_CACHED_DECK, COL_BPM, "INTEGER")
        ensureColumnExists(db, TABLE_CACHED_DECK, COL_KEY, "TEXT")
        onCreate(db)
    }

    private fun ensureColumnExists(
        db: SQLiteDatabase,
        tableName: String,
        columnName: String,
        columnDefinition: String
    ) {
        var exists = false
        db.rawQuery("PRAGMA table_info($tableName)", null).use { cursor ->
            val nameIdx = cursor.getColumnIndex("name")
            while (nameIdx >= 0 && cursor.moveToNext()) {
                if (cursor.getString(nameIdx) == columnName) {
                    exists = true
                    break
                }
            }
        }
        if (!exists) {
            db.execSQL("ALTER TABLE $tableName ADD COLUMN $columnName $columnDefinition")
        }
    }

    // --- Saved Tracks Operations ---

    @Synchronized
    fun insertOrUpdateSavedTrack(track: Track) {
        try {
            writableDatabase.insertWithOnConflict(
                TABLE_SAVED_TRACKS,
                null,
                savedTrackToContentValues(track),
                SQLiteDatabase.CONFLICT_REPLACE
            )
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun insertSavedTracks(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        var db: SQLiteDatabase? = null
        var inTx = false
        try {
            db = writableDatabase
            db.beginTransaction()
            inTx = true
            tracks.forEach { track ->
                db.insertWithOnConflict(
                    TABLE_SAVED_TRACKS,
                    null,
                    savedTrackToContentValues(track),
                    SQLiteDatabase.CONFLICT_REPLACE
                )
            }
            db.setTransactionSuccessful()
        } catch (e: Exception) {
            Log.e("TunelyxDbHelper", "Failed inserting saved tracks", e)
        } finally {
            if (inTx) runCatching { db?.endTransaction() }
        }
    }

    @Synchronized
    fun replaceAllSavedTracks(tracks: List<Track>) {
        var db: SQLiteDatabase? = null
        var inTx = false
        try {
            db = writableDatabase
            db.beginTransaction()
            inTx = true
            db.delete(TABLE_SAVED_TRACKS, null, null)
            tracks.forEach { track ->
                db.insertWithOnConflict(
                    TABLE_SAVED_TRACKS,
                    null,
                    savedTrackToContentValues(track),
                    SQLiteDatabase.CONFLICT_REPLACE
                )
            }
            db.setTransactionSuccessful()
        } catch (e: Exception) {
            Log.e("TunelyxDbHelper", "Failed replacing saved tracks", e)
        } finally {
            if (inTx) runCatching { db?.endTransaction() }
        }
    }

    @Synchronized
    fun deleteSavedTrack(trackId: String) {
        try {
            writableDatabase.delete(TABLE_SAVED_TRACKS, "$COL_ID = ?", arrayOf(trackId))
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun getAllSavedTracks(): List<Track> {
        val list = mutableListOf<Track>()
        try {
            val db = readableDatabase
            val cursor = db.query(
                TABLE_SAVED_TRACKS,
                null,
                null,
                null,
                null,
                null,
                "$COL_SAVED_AT DESC"
            )
            cursor.use {
                while (it.moveToNext()) {
                    list.add(cursorToTrack(it, includeSavedAt = true))
                }
            }
        } catch (_: Exception) {
        }
        return list
    }

    // --- Swipe History Operations ---

    @Synchronized
    fun insertOrUpdateHistory(record: HistoryRecord) {
        try {
            writableDatabase.insertWithOnConflict(
                TABLE_HISTORY,
                null,
                historyRecordToContentValues(record),
                SQLiteDatabase.CONFLICT_REPLACE
            )
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun insertHistoryMap(historyMap: Map<String, HistoryRecord>) {
        if (historyMap.isEmpty()) return
        var db: SQLiteDatabase? = null
        var inTx = false
        try {
            db = writableDatabase
            db.beginTransaction()
            inTx = true
            historyMap.values.forEach { record ->
                db.insertWithOnConflict(
                    TABLE_HISTORY,
                    null,
                    historyRecordToContentValues(record),
                    SQLiteDatabase.CONFLICT_REPLACE
                )
            }
            db.setTransactionSuccessful()
        } catch (e: Exception) {
            Log.e("TunelyxDbHelper", "Failed inserting history map", e)
        } finally {
            if (inTx) runCatching { db?.endTransaction() }
        }
    }

    @Synchronized
    fun replaceAllHistory(historyMap: Map<String, HistoryRecord>) {
        var db: SQLiteDatabase? = null
        var inTx = false
        try {
            db = writableDatabase
            db.beginTransaction()
            inTx = true
            db.delete(TABLE_HISTORY, null, null)
            historyMap.values.forEach { record ->
                db.insertWithOnConflict(
                    TABLE_HISTORY,
                    null,
                    historyRecordToContentValues(record),
                    SQLiteDatabase.CONFLICT_REPLACE
                )
            }
            db.setTransactionSuccessful()
        } catch (e: Exception) {
            Log.e("TunelyxDbHelper", "Failed replacing history", e)
        } finally {
            if (inTx) runCatching { db?.endTransaction() }
        }
    }

    @Synchronized
    fun deleteHistoryRecord(trackId: String) {
        try {
            writableDatabase.delete(TABLE_HISTORY, "$COL_HIST_TRACK_ID = ?", arrayOf(trackId))
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun getAllHistory(): Map<String, HistoryRecord> {
        val map = mutableMapOf<String, HistoryRecord>()
        try {
            val db = readableDatabase
            val cursor = db.query(
                TABLE_HISTORY,
                null,
                null,
                null,
                null,
                null,
                "$COL_HIST_TIMESTAMP DESC"
            )
            cursor.use {
                while (it.moveToNext()) {
                    val trackId = it.getString(it.getColumnIndexOrThrow(COL_HIST_TRACK_ID))
                    val actionName = it.getString(it.getColumnIndexOrThrow(COL_HIST_ACTION))
                    val action = when (actionName) {
                        "LIKE_SPOTIFY" -> SwipeDirection.LIKE
                        else -> runCatching { SwipeDirection.valueOf(actionName) }.getOrNull()
                    } ?: continue
                    val timestamp = it.getLong(it.getColumnIndexOrThrow(COL_HIST_TIMESTAMP))
                    val providerName = it.getString(it.getColumnIndexOrThrow(COL_HIST_PROVIDER))
                    val provider = runCatching { MusicProvider.valueOf(providerName) }.getOrDefault(MusicProvider.JIOSAAVN)
                    val title = it.getString(it.getColumnIndexOrThrow(COL_HIST_TITLE)).orEmpty()
                    val artist = it.getString(it.getColumnIndexOrThrow(COL_HIST_ARTIST)).orEmpty()
                    val genreName = it.getString(it.getColumnIndexOrThrow(COL_HIST_GENRE)).orEmpty()
                    val genre = runCatching { Genre.valueOf(genreName) }.getOrDefault(Genre.BOLLYWOOD)
                    val artworkUrl = it.getString(it.getColumnIndexOrThrow(COL_HIST_ARTWORK_URL))
                    val previewUrl = it.getString(it.getColumnIndexOrThrow(COL_HIST_PREVIEW_URL))
                    val album = it.getString(it.getColumnIndexOrThrow(COL_HIST_ALBUM))
                    val language = it.getString(it.getColumnIndexOrThrow(COL_HIST_LANGUAGE))

                    map[trackId] = HistoryRecord(
                        trackId = trackId,
                        action = action,
                        timestamp = timestamp,
                        provider = provider,
                        title = title,
                        artist = artist,
                        genre = genre,
                        artworkUrl = artworkUrl,
                        previewUrl = previewUrl,
                        album = album,
                        language = language
                    )
                }
            }
        } catch (_: Exception) {
        }
        return map
    }

    @Synchronized
    fun clearHistory() {
        try {
            writableDatabase.delete(TABLE_HISTORY, null, null)
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun clearHistoryByAction(action: SwipeDirection) {
        try {
            writableDatabase.delete(TABLE_HISTORY, "$COL_HIST_ACTION = ?", arrayOf(action.name))
        } catch (_: Exception) {
        }
    }

    /**
     * Atomically clears history for [action] and removes matching saved tracks in one SQLite transaction.
     */
    @Synchronized
    fun clearSavedTracksAndHistoryForAction(action: SwipeDirection, extraTrackIds: Collection<String> = emptyList()) {
        var db: SQLiteDatabase? = null
        var inTx = false
        try {
            db = writableDatabase
            db.beginTransaction()
            inTx = true
            db.execSQL(
                "DELETE FROM $TABLE_SAVED_TRACKS WHERE $COL_ID IN (SELECT $COL_HIST_TRACK_ID FROM $TABLE_HISTORY WHERE $COL_HIST_ACTION = ?)",
                arrayOf(action.name)
            )
            if (extraTrackIds.isNotEmpty()) {
                extraTrackIds.chunked(400).forEach { chunk ->
                    val placeholders = chunk.joinToString(",") { "?" }
                    db.delete(TABLE_SAVED_TRACKS, "$COL_ID IN ($placeholders)", chunk.toTypedArray())
                }
            }
            db.delete(TABLE_HISTORY, "$COL_HIST_ACTION = ?", arrayOf(action.name))
            db.setTransactionSuccessful()
        } catch (e: Exception) {
            Log.e("TunelyxDbHelper", "Failed clearing saved tracks and history for action", e)
        } finally {
            if (inTx) runCatching { db?.endTransaction() }
        }
    }

    @Synchronized
    fun clearAllUserTables() {
        var db: SQLiteDatabase? = null
        var inTx = false
        try {
            db = writableDatabase
            db.beginTransaction()
            inTx = true
            db.delete(TABLE_HISTORY, null, null)
            db.delete(TABLE_SAVED_TRACKS, null, null)
            db.delete(TABLE_CACHED_DECK, null, null)
            db.setTransactionSuccessful()
        } catch (e: Exception) {
            Log.e("TunelyxDbHelper", "Failed clearing user tables", e)
        } finally {
            if (inTx) runCatching { db?.endTransaction() }
        }
    }

    // --- Persistent Discover Deck Cache ---

    @Synchronized
    fun saveCachedDeck(moodName: String, tracks: List<Track>) {
        var db: SQLiteDatabase? = null
        var inTx = false
        try {
            db = writableDatabase
            db.beginTransaction()
            inTx = true
            db.delete(TABLE_CACHED_DECK, "$COL_CACHE_MOOD = ?", arrayOf(moodName))
            tracks.take(35).forEachIndexed { index, track ->
                val values = ContentValues().apply {
                    put(COL_ID, track.id)
                    put(COL_CACHE_MOOD, moodName)
                    put(COL_CACHE_POSITION, index)
                    put(COL_TITLE, track.title)
                    put(COL_ARTIST, track.artist)
                    put(COL_GENRE, track.genre.name)
                    put(COL_DURATION, track.durationSeconds)
                    putNull(COL_BPM)
                    putNull(COL_KEY)
                    put(COL_PREVIEW_URL, track.previewUrl)
                    put(COL_GLOW_COLOR, track.glowColor.value.toLong())
                    put(COL_ARTWORK_URL, track.artworkUrl)
                    put(COL_PROVIDER, track.provider.name)
                    put(COL_ALBUM, track.album)
                    put(COL_LANGUAGE, track.language)
                }
                db.insertWithOnConflict(TABLE_CACHED_DECK, null, values, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } catch (e: Exception) {
            Log.e("TunelyxDbHelper", "Failed saving cached deck", e)
        } finally {
            if (inTx) runCatching { db?.endTransaction() }
        }
    }

    @Synchronized
    fun getCachedDeck(moodName: String): List<Track> {
        val list = mutableListOf<Track>()
        try {
            val db = readableDatabase
            val cursor = db.query(
                TABLE_CACHED_DECK,
                null,
                "$COL_CACHE_MOOD = ?",
                arrayOf(moodName),
                null,
                null,
                "$COL_CACHE_POSITION ASC"
            )
            cursor.use {
                while (it.moveToNext()) {
                    list.add(cursorToTrack(it, includeSavedAt = false))
                }
            }
        } catch (_: Exception) {
        }
        return list
    }

    @Synchronized
    fun clearCachedDeck() {
        try {
            writableDatabase.delete(TABLE_CACHED_DECK, null, null)
        } catch (_: Exception) {
        }
    }

    private fun savedTrackToContentValues(track: Track): ContentValues = ContentValues().apply {
        put(COL_ID, track.id)
        put(COL_TITLE, track.title)
        put(COL_ARTIST, track.artist)
        put(COL_GENRE, track.genre.name)
        put(COL_DURATION, track.durationSeconds)
        putNull(COL_BPM)
        putNull(COL_KEY)
        put(COL_PREVIEW_URL, track.previewUrl)
        put(COL_GLOW_COLOR, track.glowColor.value.toLong())
        put(COL_SAVED_AT, track.savedAtTimestamp)
        put(COL_ARTWORK_URL, track.artworkUrl)
        put(COL_PROVIDER, track.provider.name)
        put(COL_ALBUM, track.album)
        put(COL_LANGUAGE, track.language)
    }

    private fun historyRecordToContentValues(record: HistoryRecord): ContentValues = ContentValues().apply {
        put(COL_HIST_TRACK_ID, record.trackId)
        put(COL_HIST_ACTION, record.action.name)
        put(COL_HIST_TIMESTAMP, record.timestamp)
        put(COL_HIST_PROVIDER, record.provider.name)
        put(COL_HIST_TITLE, record.title)
        put(COL_HIST_ARTIST, record.artist)
        put(COL_HIST_GENRE, record.genre.name)
        put(COL_HIST_ARTWORK_URL, record.artworkUrl)
        put(COL_HIST_PREVIEW_URL, record.previewUrl)
        put(COL_HIST_ALBUM, record.album)
        put(COL_HIST_LANGUAGE, record.language)
    }

    private fun cursorToTrack(cursor: Cursor, includeSavedAt: Boolean): Track {
        val id = cursor.getString(cursor.getColumnIndexOrThrow(COL_ID))
        val title = cursor.getString(cursor.getColumnIndexOrThrow(COL_TITLE))
        val artist = cursor.getString(cursor.getColumnIndexOrThrow(COL_ARTIST))
        val genreName = cursor.getString(cursor.getColumnIndexOrThrow(COL_GENRE))
        val genre = runCatching { Genre.valueOf(genreName) }.getOrDefault(Genre.BOLLYWOOD)
        val duration = cursor.getInt(cursor.getColumnIndexOrThrow(COL_DURATION))
        val previewUrl = cursor.getString(cursor.getColumnIndexOrThrow(COL_PREVIEW_URL))
        val glowVal = cursor.getLong(cursor.getColumnIndexOrThrow(COL_GLOW_COLOR))
        val glowColor = Color(glowVal.toULong())
        val savedAt = if (includeSavedAt) cursor.getLong(cursor.getColumnIndexOrThrow(COL_SAVED_AT)) else 0L
        val artworkUrl = cursor.getString(cursor.getColumnIndexOrThrow(COL_ARTWORK_URL))
        val providerName = cursor.getString(cursor.getColumnIndexOrThrow(COL_PROVIDER))
        val provider = runCatching { MusicProvider.valueOf(providerName) }.getOrDefault(MusicProvider.JIOSAAVN)
        val album = cursor.getString(cursor.getColumnIndexOrThrow(COL_ALBUM))
        val language = cursor.getString(cursor.getColumnIndexOrThrow(COL_LANGUAGE))

        return Track(
            id = id,
            title = title,
            artist = artist,
            genre = genre,
            durationSeconds = duration,
            previewUrl = previewUrl,
            coverGradient = listOf(genre.baseColor, glowColor),
            glowColor = glowColor,
            savedAtTimestamp = savedAt,
            artworkUrl = artworkUrl,
            provider = provider,
            album = album,
            language = language
        )
    }
}
