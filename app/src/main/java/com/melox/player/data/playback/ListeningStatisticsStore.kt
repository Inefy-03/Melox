package com.melox.player.data.playback

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import android.os.SystemClock
import com.melox.player.data.backup.BackupSongTags
import com.melox.player.data.backup.InvalidBackupException
import com.melox.player.model.PlaybackQueueItem
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs
import kotlin.math.roundToLong

private const val MINUTE_MS = 60_000L
private const val BUCKET_MS = 15 * 60 * 1000L

internal data class ListeningPeriod(val start: LocalDate, val endExclusive: LocalDate)

internal fun List<Long>.recordedDayAverage(): Double {
    val recordedDays = count { it > 0L }
    return if (recordedDays == 0) 0.0 else sum().toDouble() / recordedDays
}

internal enum class ListeningRange {
    DAY, WEEK, MONTH;

    val rollingDays: Int
        get() = when (this) {
            DAY -> 1
            WEEK -> 7
            MONTH -> 30
        }

    fun start(date: LocalDate): LocalDate = when (this) {
        DAY -> date
        WEEK -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        MONTH -> date.withDayOfMonth(1)
    }

    fun shift(start: LocalDate, amount: Long): LocalDate = when (this) {
        DAY -> start.plusDays(amount)
        WEEK -> start.plusWeeks(amount)
        MONTH -> start.plusMonths(amount)
    }

    fun period(today: LocalDate, offset: Int): ListeningPeriod {
        if (offset == 0 && this != DAY) {
            return ListeningPeriod(today.minusDays(rollingDays.toLong() - 1L), today.plusDays(1))
        }
        val calendarOffset = if (this != DAY && offset > 0) offset - 1 else offset
        val start = shift(start(today), calendarOffset.toLong())
        return ListeningPeriod(start, shift(start, 1))
    }

    fun size(period: ListeningPeriod): Int =
        if (this == DAY) 24 else ChronoUnit.DAYS.between(period.start, period.endExclusive).toInt()

    fun previousComparisonPeriod(period: ListeningPeriod, offset: Int): ListeningPeriod {
        val previousStart = if (this != DAY && offset == 0) period.start.minusDays(rollingDays.toLong())
        else shift(period.start, -1)
        return ListeningPeriod(previousStart, period.start)
    }

    fun headlineValue(values: List<Long>): Double =
        if (this == DAY) values.sum().toDouble() else values.recordedDayAverage()

    fun canGoPrevious(today: LocalDate, offset: Int, historyStart: LocalDate?): Boolean =
        (this != DAY && offset > 0) ||
            (historyStart != null && period(today, offset).start > start(historyStart))

    fun index(start: LocalDate, bucket: Instant, zone: ZoneId): Int {
        val local = bucket.atZone(zone)
        return if (this == DAY) local.hour else ChronoUnit.DAYS.between(start, local.toLocalDate()).toInt()
    }
}

internal data class ListeningAmount(val count: Long = 0, val durationMs: Long = 0) {
    operator fun plus(other: ListeningAmount) = ListeningAmount(count + other.count, durationMs + other.durationMs)
}

internal data class ListenedSong(
    val uri: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val amount: ListeningAmount,
)

internal data class ListeningStatistics(
    val buckets: List<ListeningAmount>,
    val songs: List<ListenedSong>,
    val previousBuckets: List<ListeningAmount>? = null,
)

internal data class ListeningDelta(
    val song: PlaybackQueueItem,
    val wallTimeMs: Long,
    val amount: ListeningAmount,
) {
    fun split(): List<Pair<Long, ListeningAmount>> = buildList {
        var cursor = wallTimeMs
        var remaining = amount.durationMs
        var count = amount.count
        while (remaining > 0 || count > 0) {
            val start = Math.floorDiv(cursor, BUCKET_MS) * BUCKET_MS
            val duration = minOf(remaining, start + BUCKET_MS - cursor)
            add(start to ListeningAmount(count, duration))
            count = 0
            cursor += duration
            remaining -= duration
        }
    }
}

/** Measures listening independently of position and counts each qualifying play once. */
internal class ListeningRecorder(private val record: (List<ListeningDelta>) -> Unit) {
    fun restartAt(elapsedMs: Long, wallMs: Long) {
        pending.clear()
        counted = false
        listenedMs = 0L
        startElapsedMs = elapsedMs
        startWallMs = wallMs
    }

    private var song: PlaybackQueueItem? = null
    private val pending = mutableListOf<ListeningDelta>()
    private var counted = false
    private var listenedMs = 0L
    private var active = false
    private var startElapsedMs = 0L
    private var startWallMs = 0L

    fun update(
        current: PlaybackQueueItem?,
        playing: Boolean,
        elapsedMs: Long,
        wallMs: Long,
        newPlay: Boolean = false,
    ) {
        val sameSong = song?.contentUri == current?.contentUri && !newPlay
        val previous = song
        val wasActive = active
        val duration = if (wasActive) (elapsedMs - startElapsedMs).coerceAtLeast(0L) else 0L
        if (previous != null && duration > 0L) {
            val delta = ListeningDelta(previous, startWallMs, ListeningAmount(durationMs = duration))
            if (counted) {
                record(listOf(delta))
            } else {
                pending.add(delta)
                val threshold = playCountThresholdMs(previous.durationMs)
                if (listenedMs + duration >= threshold) {
                    val reachedAt = startWallMs + (threshold - listenedMs).coerceAtLeast(0L)
                    pending.add(ListeningDelta(previous, reachedAt, ListeningAmount(count = 1)))
                    record(pending.toList())
                    pending.clear()
                    counted = true
                }
                listenedMs += duration
            }
        }
        if (!sameSong) {
            pending.clear()
            counted = false
            listenedMs = 0L
        }
        val predictedWallMs = startWallMs + duration
        startWallMs = if (sameSong && wasActive && abs(wallMs - predictedWallMs) < 2_000L) {
            predictedWallMs
        } else wallMs
        startElapsedMs = elapsedMs
        active = current != null && playing
        song = current
    }
}

internal fun playCountThresholdMs(trackDurationMs: Long): Long {
    // At 75 seconds, 80% equals one minute. Longer or unknown tracks use the time limit.
    return if (trackDurationMs in 1L..(MINUTE_MS * 5L / 4L)) {
        (trackDurationMs * 4L + 4L) / 5L
    } else {
        MINUTE_MS
    }
}

internal data class ListeningRecordingBoundary(val generation: Long, val elapsedMs: Long, val wallMs: Long)

internal class ListeningStatisticsStore(context: Context) :
    SQLiteOpenHelper(context, "listening_statistics.db", null, 2) {

    private val commands = Channel<() -> Unit>(Channel.UNLIMITED)
    private val revision = MutableStateFlow(0L)
    @Volatile var recordingBoundary = ListeningRecordingBoundary(0, 0, 0)
        private set

    private fun advanceRecordingBoundary() {
        recordingBoundary = ListeningRecordingBoundary(
            recordingBoundary.generation + 1, SystemClock.elapsedRealtime(), System.currentTimeMillis(),
        )
    }

    init {
        setWriteAheadLoggingEnabled(true)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            for (command in commands) command()
        }
    }

    fun record(deltas: List<ListeningDelta>, generation: Long = recordingBoundary.generation) {
        commands.trySend {
            if (generation == recordingBoundary.generation) {
                try {
                    write(deltas)
                    revision.update { it + 1 }
                } catch (exception: SQLiteException) {
                    Log.e("ListeningStatistics", "Could not write listening history", exception)
                }
            }
        }
    }

    private suspend fun <T> ordered(action: () -> T): T {
        val done = CompletableDeferred<T>()
        commands.send {
            try {
                done.complete(action())
            } catch (failure: Exception) {
                done.completeExceptionally(failure)
            }
        }
        return done.await()
    }

    suspend fun flush() = ordered {}

    suspend fun songReferences(): Map<String, List<BackupSongTags>> = ordered {
        readableDatabase.rawQuery("SELECT DISTINCT uri, title, artist, album FROM listening", null).use { cursor ->
            val references = mutableMapOf<String, MutableList<BackupSongTags>>()
            while (cursor.moveToNext()) {
                references.getOrPut(cursor.getString(0)) { mutableListOf() }
                    .add(BackupSongTags(cursor.getString(1), cursor.getString(2), cursor.getString(3)))
            }
            references
        }
    }

    suspend fun removeSongs(uris: Set<String>, beforeReplace: File) = ordered {
        captureBeforeMutation(beforeReplace)
        val database = writableDatabase
        database.beginTransactionNonExclusive()
        try {
            for (uri in uris) database.delete("listening", "uri = ?", arrayOf(uri))
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
        revision.update { it + 1 }
    }

    suspend fun writeBackup(file: File, portableUri: ((String, String, String?, String?) -> String)? = null) =
        ordered { writeBackupSnapshot(file, portableUri) }

    private fun writeBackupSnapshot(file: File, portableUri: ((String, String, String?, String?) -> String)? = null) {
        val database = readableDatabase
        database.beginTransactionNonExclusive()
        try {
            DataOutputStream(file.outputStream().buffered()).use { output ->
                database.rawQuery(
                    "SELECT bucket, uri, title, artist, album, plays, duration_seconds, qualified_duration_seconds FROM listening ORDER BY bucket, uri",
                    null,
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        output.writeByte(1)
                        output.writeLong(cursor.getLong(0))
                        val uri = cursor.getString(1)
                        output.writeBackupString(portableUri?.invoke(uri, cursor.getString(2), cursor.getString(3), cursor.getString(4)) ?: uri)
                        for (index in 2..4) output.writeBackupString(cursor.getString(index))
                        output.writeLong(cursor.getLong(5))
                        output.writeDouble(cursor.getDouble(6))
                        output.writeDouble(cursor.getDouble(7))
                    }
                }
                output.writeByte(0)
            }
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
    }

    fun validateBackup(file: File) = readBackup(file) {}

    suspend fun replaceFromBackup(
        file: File,
        beforeReplace: File? = null,
        portableUri: ((String, String, String?, String?) -> String)? = null,
    ) = ordered {
        if (beforeReplace != null) captureBeforeMutation(beforeReplace)
        replaceBackupSnapshot(file, portableUri)
        advanceRecordingBoundary()
        revision.update { it + 1 }
    }

    private fun captureBeforeMutation(destination: File) {
        val staging = destination.resolveSibling("listening-staging.bin")
        writeBackupSnapshot(staging)
        if (!staging.renameTo(destination)) throw IOException("Could not stage listening history")
    }

    private fun replaceBackupSnapshot(file: File, portableUri: ((String, String, String?, String?) -> String)?) {
        val database = writableDatabase
        database.beginTransactionNonExclusive()
        try {
            database.delete("listening", null, null)
            database.compileStatement(
                "INSERT OR IGNORE INTO listening (bucket, uri, title, artist, album, plays, duration_seconds, qualified_duration_seconds) VALUES (?, ?, ?, ?, ?, 0, 0, 0)",
            ).use { insert ->
                database.compileStatement(
                    "UPDATE listening SET plays = plays + ?, duration_seconds = duration_seconds + ?, qualified_duration_seconds = qualified_duration_seconds + ? WHERE bucket = ? AND uri = ?",
                ).use { update ->
                    readBackup(file) { row ->
                        val uri = portableUri?.invoke(row.uri, row.title, row.artist, row.album) ?: row.uri
                        insert.bindLong(1, row.bucket)
                        insert.bindString(2, uri)
                        insert.bindString(3, row.title)
                        if (row.artist == null) insert.bindNull(4) else insert.bindString(4, row.artist)
                        if (row.album == null) insert.bindNull(5) else insert.bindString(5, row.album)
                        insert.executeInsert()
                        update.bindLong(1, row.plays)
                        update.bindDouble(2, row.duration)
                        update.bindDouble(3, row.qualifiedDuration)
                        update.bindLong(4, row.bucket)
                        update.bindString(5, uri)
                        update.executeUpdateDelete()
                    }
                }
            }
            database.setTransactionSuccessful()
        } catch (failure: android.database.sqlite.SQLiteConstraintException) {
            throw InvalidBackupException(failure)
        } finally {
            database.endTransaction()
        }
    }

    private fun readBackup(file: File, consume: (ListeningBackupRow) -> Unit) {
        DataInputStream(file.inputStream().buffered()).use { input ->
            try {
                var bucket = Long.MIN_VALUE
                val uris = HashSet<String>()
                while (true) {
                    val marker = input.readUnsignedByte()
                    if (marker == 0) break
                    if (marker != 1) throw InvalidBackupException()
                    val row = ListeningBackupRow(
                        input.readLong(),
                        input.readBackupString() ?: throw InvalidBackupException(),
                        input.readBackupString() ?: throw InvalidBackupException(),
                        input.readBackupString(), input.readBackupString(), input.readLong(),
                        input.readDouble(), input.readDouble(),
                    )
                    if (row.bucket < bucket) throw InvalidBackupException()
                    if (row.bucket != bucket) {
                        bucket = row.bucket
                        uris.clear()
                    }
                    if (row.uri.isBlank() || row.plays < 0 || !row.duration.isFinite() || row.duration < 0 ||
                        !row.qualifiedDuration.isFinite() || row.qualifiedDuration < 0 ||
                        !uris.add(row.uri)
                    ) throw InvalidBackupException()
                    consume(row)
                }
                if (input.read() != -1) throw InvalidBackupException()
            } catch (failure: java.io.EOFException) {
                throw InvalidBackupException(failure)
            } catch (failure: java.nio.charset.CharacterCodingException) {
                throw InvalidBackupException(failure)
            }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE listening (
                bucket INTEGER NOT NULL, uri TEXT NOT NULL, title TEXT NOT NULL,
                artist TEXT, album TEXT, plays INTEGER NOT NULL, duration_seconds REAL NOT NULL,
                qualified_duration_seconds REAL NOT NULL DEFAULT 0,
                PRIMARY KEY (bucket, uri)
            )""".trimIndent(),
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            // The legacy bucket totals mix qualified and skipped plays. Keep the counts and archive those durations.
            db.execSQL("ALTER TABLE listening ADD COLUMN qualified_duration_seconds REAL NOT NULL DEFAULT 0")
        }
    }

    private fun write(deltas: List<ListeningDelta>) {
        val db = writableDatabase
        db.beginTransactionNonExclusive()
        try {
            for (delta in deltas) {
                val song = delta.song
                for ((bucket, amount) in delta.split()) {
                    db.execSQL(
                        "INSERT OR IGNORE INTO listening (bucket, uri, title, artist, album, plays, duration_seconds) VALUES (?, ?, ?, ?, ?, 0, 0)",
                        arrayOf<Any?>(bucket, song.contentUri, song.title, song.artist, song.album),
                    )
                    db.execSQL(
                        "UPDATE listening SET plays = plays + ?, qualified_duration_seconds = qualified_duration_seconds + ? WHERE bucket = ? AND uri = ?",
                        arrayOf<Any>(amount.count, amount.durationMs / 1_000.0, bucket, song.contentUri),
                    )
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun observeOldestHistoryDate(zone: ZoneId, hiddenUris: Set<String>) = revision.map {
        readableDatabase.rawQuery(
            "SELECT bucket, uri FROM listening WHERE plays > 0 OR qualified_duration_seconds > 0 ORDER BY bucket",
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                if (cursor.getString(1) !in hiddenUris) {
                    return@use Instant.ofEpochMilli(cursor.getLong(0)).atZone(zone).toLocalDate()
                }
            }
            null
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    fun observe(
        range: ListeningRange,
        period: ListeningPeriod,
        previousPeriod: ListeningPeriod?,
        zone: ZoneId,
        hiddenUris: Set<String>,
    ) = revision.map {
        read(range, period, zone, hiddenUris).copy(
            previousBuckets = previousPeriod?.let { read(range, it, zone, hiddenUris, totalsOnly = true).buckets },
        )
    }.flowOn(Dispatchers.IO)

    private fun read(
        range: ListeningRange, period: ListeningPeriod, zone: ZoneId, hiddenUris: Set<String>,
        totalsOnly: Boolean = false,
    ): ListeningStatistics {
        val buckets = MutableList(range.size(period)) { ListeningAmount() }
        val songs = mutableMapOf<String, ListenedSong>()
        val firstDurationBucket = mutableMapOf<String, Int>()
        val from = period.start.atStartOfDay(zone).toInstant().toEpochMilli()
        val until = period.endExclusive.atStartOfDay(zone).toInstant().toEpochMilli()
        val metadata = if (totalsOnly) "NULL, NULL, NULL" else "title, artist, album"
        readableDatabase.rawQuery(
            "SELECT bucket, uri, $metadata, plays, qualified_duration_seconds FROM listening WHERE bucket >= ? AND bucket < ? AND (plays > 0 OR qualified_duration_seconds > 0) ORDER BY bucket",
            arrayOf(from.toString(), until.toString()),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val uri = cursor.getString(1)
                if (uri in hiddenUris) continue
                val index = range.index(period.start, Instant.ofEpochMilli(cursor.getLong(0)), zone)
                if (index !in buckets.indices) continue
                val amount = ListeningAmount(cursor.getLong(5), (cursor.getDouble(6) * 1_000.0).roundToLong())
                if (amount.durationMs > 0) firstDurationBucket.putIfAbsent(uri, index)
                buckets[index] += amount
                songs[uri] = ListenedSong(
                    uri, if (totalsOnly) "" else cursor.getString(2), cursor.getString(3), cursor.getString(4),
                    (songs[uri]?.amount ?: ListeningAmount()) + amount,
                )
            }
        }
        return applyMinimumListeningDuration(buckets, songs.values, firstDurationBucket)
    }
}

private const val MAX_BACKUP_STRING_BYTES = 1_048_576

private fun DataOutputStream.writeBackupString(value: String?) {
    val bytes = value?.encodeToByteArray()
    if (bytes == null) {
        writeInt(-1)
        return
    }
    if (bytes.size > MAX_BACKUP_STRING_BYTES) throw IOException("Listening metadata is too large")
    writeInt(bytes.size)
    write(bytes)
}

private fun DataInputStream.readBackupString(): String? {
    val size = readInt()
    if (size == -1) return null
    if (size !in 0..MAX_BACKUP_STRING_BYTES) throw InvalidBackupException()
    return ByteArray(size).also(::readFully).decodeToString(throwOnInvalidSequence = true)
}

private data class ListeningBackupRow(
    val bucket: Long,
    val uri: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val plays: Long,
    val duration: Double,
    val qualifiedDuration: Double,
)

/** Applies the minimum to chart totals once per song while keeping each song's actual duration. */
internal fun applyMinimumListeningDuration(
    buckets: MutableList<ListeningAmount>,
    songs: Collection<ListenedSong>,
    firstDurationBucket: Map<String, Int>,
): ListeningStatistics {
    for (song in songs) {
        if (song.amount.durationMs in 1 until MINUTE_MS) {
            val index = firstDurationBucket.getValue(song.uri)
            buckets[index] += ListeningAmount(durationMs = MINUTE_MS - song.amount.durationMs)
        }
    }
    return ListeningStatistics(buckets, songs.toList())
}
