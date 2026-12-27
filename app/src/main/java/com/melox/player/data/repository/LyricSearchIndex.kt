package com.melox.player.data.repository

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.melox.player.model.AppSettings
import com.melox.player.model.MusicTrack
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray

internal data class IndexedLine(val text: String, val start: Long)

internal class LyricSearchIndex(context: Context, private val lyrics: LyricsRepository) :
    SQLiteOpenHelper(context, context.cacheDir.resolve("lyrics-search.db").path, null, 1) {
    data class Revision(val generation: Long = 0, val batch: Int = 0, val building: Boolean = true)
    val revision = MutableStateFlow(Revision())

    fun beginUpdate() {
        revision.value = Revision(generation = revision.value.generation + 1)
    }

    fun finishUpdate() {
        revision.value = revision.value.copy(building = false)
    }

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE lyrics(
            uri TEXT PRIMARY KEY, stamp TEXT NOT NULL, indexed INTEGER NOT NULL,
            body TEXT NOT NULL, lines TEXT NOT NULL)""")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS lyrics")
        onCreate(db)
    }

    private fun stamp(track: MusicTrack, settings: AppSettings) =
        "${track.dateModifiedEpochSeconds}:${track.fileSizeBytes}:${settings.lyricsSourcePriority}:${settings.lyricsFormatPriority}"

    fun invalidate(uri: String) {
        writableDatabase.delete("lyrics", "uri=?", arrayOf(uri))
    }

    suspend fun update(tracks: List<MusicTrack>, settings: AppSettings, playing: () -> Boolean) {
        val db = writableDatabase
        val now = System.currentTimeMillis()
        val cached = HashMap<String, String>()
        db.rawQuery("SELECT uri, stamp, indexed FROM lyrics", null).use { cursor ->
            while (cursor.moveToNext()) {
                val age = now - cursor.getLong(2)
                cached[cursor.getString(0)] = if (age in 0L..86_400_000L) cursor.getString(1) else ""
            }
        }
        val missing = tracks.filter { cached.remove(it.contentUri) != stamp(it, settings) }
        cached.keys.forEach { db.delete("lyrics", "uri=?", arrayOf(it)) }
        for (batch in missing.chunked(16)) {
            currentCoroutineContext().ensureActive()
            val records = batch.mapNotNull { track ->
                currentCoroutineContext().ensureActive()
                val request = LyricsRequest(track.id.toString(), track.contentUri, track.fileName,
                    track.folderPath, track.durationMs, sourcePriority = settings.lyricsSourcePriority,
                    formatPriority = settings.lyricsFormatPriority)
                val lines = try {
                    lyrics.load(request)?.lines.orEmpty()
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    return@mapNotNull null
                }
                val data = JSONArray()
                val body = buildString {
                    for (line in lines) {
                        val text = line.displayText
                        if (text.isBlank()) continue
                        appendLine(text.lowercase())
                        data.put(line.startTimeMs.coerceAtLeast(0)).put(text)
                    }
                }
                arrayOf<Any>(track.contentUri, stamp(track, settings), now, body, data.toString())
            }
            currentCoroutineContext().ensureActive()
            db.beginTransactionNonExclusive()
            try {
                for (record in records) db.execSQL("INSERT OR REPLACE INTO lyrics VALUES(?,?,?,?,?)", record)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
            revision.value = revision.value.copy(batch = revision.value.batch + 1)
            if (playing()) delay(16)
        }
    }

    // A query keeps its own cursor across commits. Replaced documents get a new SQLite rowid.
    inner class Query(keyword: String, tracks: List<MusicTrack>, private val settings: AppSettings) {
        private val visible = tracks.associateBy { it.contentUri }
        private val term = keyword.lowercase()
        private val result = HashMap<String, List<IndexedLine>>()
        private var lastRow = 0L

        suspend fun read(): Map<String, List<IndexedLine>> {
            val context = currentCoroutineContext()
            val db = readableDatabase
            val initial = lastRow == 0L
            val upper = db.rawQuery("SELECT max(rowid) FROM lyrics", null).use {
                if (it.moveToFirst()) it.getLong(0) else 0L
            }
            if (upper <= lastRow) return result.toMap()
            val sql = if (initial) {
                "SELECT uri, stamp, lines FROM lyrics WHERE instr(body, ?) > 0 AND rowid > ? AND rowid <= ?"
            } else {
                // A replacement may no longer match. Return its URI so the old hit can be removed.
                "SELECT uri, stamp, CASE WHEN instr(body, ?) > 0 THEN lines END FROM lyrics WHERE rowid > ? AND rowid <= ?"
            }
            db.rawQuery(sql, arrayOf(term, lastRow.toString(), upper.toString())).use { cursor ->
                while (cursor.moveToNext()) {
                    context.ensureActive()
                    val uri = cursor.getString(0)
                    result.remove(uri)
                    val track = visible[uri] ?: continue
                    if (cursor.isNull(2) || cursor.getString(1) != stamp(track, settings)) continue
                    val data = JSONArray(cursor.getString(2))
                    val matches = buildList {
                        for (i in 0 until data.length() step 2) {
                            val text = data.getString(i + 1)
                            if (text.contains(term, ignoreCase = true)) add(IndexedLine(text, data.getLong(i)))
                        }
                    }
                    if (matches.isNotEmpty()) result[uri] = matches
                }
            }
            lastRow = upper
            return result.toMap()
        }
    }
}
