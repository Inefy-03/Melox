package com.melox.player.data.repository

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.melox.player.data.lyrics.LyricsParser
import com.melox.player.model.LyricsDocument
import com.melox.player.model.LyricsFormat
import com.melox.player.model.LyricAuxiliaryText
import com.melox.player.model.LyricsOrder
import com.melox.player.model.LyricsSource
import com.kyant.taglib.TagLib
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred

data class LyricsRequest(
    val mediaId: String,
    val contentUri: String,
    val fileName: String?,
    val folderPath: String?,
    val durationMs: Long,
    val refreshRevision: Long = 0L,
    val order: LyricsOrder = LyricsOrder(),
)

/** Reads timestamped lyrics from local audio metadata and sidecars. */
class LyricsRepository(context: Context) {
    private val contentResolver = context.applicationContext.contentResolver
    private val musicRepository by lazy { MusicRepository(context.applicationContext) }
    private val inFlight = ConcurrentHashMap<LyricsRequest, CompletableDeferred<LyricsDocument?>>()

    @Suppress("DEPRECATION")
    internal suspend fun loadForPlayback(request: LyricsRequest, refresh: Boolean = false): LyricsDocument? {
        val uri = Uri.parse(request.contentUri)
        val location = if (uri.scheme == "file") {
            uri.path?.let(::File)?.let { it.name to it.parent }
        } else if (uri.authority == MediaStore.AUTHORITY) {
            val folderColumn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.MediaColumns.RELATIVE_PATH
            } else {
                MediaStore.MediaColumns.DATA
            }
            try {
                contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, folderColumn), null, null, null)
                    ?.use { cursor ->
                        if (!cursor.moveToFirst()) return@use null
                        val path = cursor.getString(1)
                        val folder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) path
                        else path?.let { File(it).parent }
                        cursor.getString(0) to folder
                    }
            } catch (_: IllegalArgumentException) {
                null
            } catch (_: SecurityException) {
                null
            }
        } else null
        val libraryTrack = if (location?.second == null && request.mediaId.toLongOrNull() != null) {
            musicRepository.loadCachedMusic()?.firstOrNull { it.contentUri == request.contentUri }
        } else null
        val resolved = request.copy(
            fileName = location?.first ?: libraryTrack?.fileName,
            folderPath = location?.second ?: libraryTrack?.folderPath,
        )
        return if (refresh) readDocument(resolved) else load(resolved)
    }

    suspend fun load(request: LyricsRequest): LyricsDocument? {
        val result = CompletableDeferred<LyricsDocument?>()
        inFlight.putIfAbsent(request, result)?.let { return it.await() }
        try {
            return readDocument(request).also { result.complete(it) }
        } catch (failure: Throwable) {
            result.completeExceptionally(failure)
            throw failure
        } finally {
            inFlight.remove(request, result)
        }
    }

    private fun readDocument(request: LyricsRequest): LyricsDocument? {
        val candidates = exactLyricsSidecarCandidates(request.fileName, request.order)
        val indexedUris by lazy {
            querySidecarUris(request, candidates.flatMap { (name, _) ->
                listOf(name) + translationSidecarCandidates(name)
            }.distinct())
        }
        val document = readOrderedLyrics(candidates, request.durationMs, request.order, { readEmbedded(request) }) { name ->
            var directFailure: Exception? = null
            val direct = try {
                readDirectSidecar(request.folderPath, name)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (exception: Exception) {
                directFailure = exception
                null
            }
            direct ?: indexedUris[name]?.let(::readText) ?: directFailure?.let { throw it }
        } ?: return null
        val namedCantonese = request.fileName?.let {
            it.contains("粤语") || it.contains("粵語") || it.contains("Cantonese", ignoreCase = true)
        } == true
        return if (namedCantonese && document.language == null) document.copy(language = "yue") else document
    }

    private fun readEmbedded(request: LyricsRequest): LyricsDocument? {
        val properties = readTagLibLyrics(request.contentUri)
        val document = parseEmbeddedLyrics(
            candidates = embeddedLyricsCandidates(properties),
            durationMs = request.durationMs,
            translations = embeddedLyricsCandidates(properties, translation = true),
            order = request.order,
            readings = embeddedReadingCandidates(properties),
        ) ?: return null
        val language = properties["LANGUAGE"]?.firstOrNull()?.trim()?.lowercase()
        return if (document.language == null && language in setOf("yue", "ja", "jpn", "cantonese", "粤语", "粵語")) {
            document.copy(language = language)
        } else document
    }

    private fun querySidecarUris(request: LyricsRequest, candidateNames: List<String>): Map<String, Uri> {
        val relativePath = request.folderPath.toRelativeMediaStorePath()
        val collection = request.contentUri.toMediaStoreFilesCollection()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            relativePath == null || collection == null
        ) {
            return emptyMap()
        }
        val cursor = contentResolver.query(
            collection,
            arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DISPLAY_NAME),
            "${MediaStore.Files.FileColumns.RELATIVE_PATH} = ? AND " +
                "${MediaStore.Files.FileColumns.DISPLAY_NAME} IN (${candidateNames.joinToString { "?" }})",
            (listOf(relativePath) + candidateNames).toTypedArray(),
            null,
        ) ?: throw IOException("Unable to query lyric sidecars")
        return cursor.use {
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
            buildMap {
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameColumn).orEmpty()
                    if (name in candidateNames && name !in this) {
                        put(name, ContentUris.withAppendedId(collection, cursor.getLong(idColumn)))
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun readDirectSidecar(folderPath: String?, name: String): String? {
        val path = folderPath ?: return null
        val directory = when {
            path.startsWith("/storage/") || path.startsWith("/sdcard/") ||
                path.startsWith("/mnt/") -> File(path)
            else -> File(Environment.getExternalStorageDirectory(), path.trimStart('/'))
        }.canonicalFile
        val file = File(directory, name).canonicalFile
        if (file.parentFile != directory || !file.isFile ||
            file.length() !in 1..MAX_SIDECAR_BYTES
        ) return null
        return file.inputStream().use(::readBounded)
    }

    private fun readText(uri: Uri): String? =
        (contentResolver.openInputStream(uri) ?: throw IOException("Unable to open lyric sidecar"))
            .use(::readBounded)

    private fun readTagLibLyrics(contentUri: String): Map<String, Array<String>> {
        val descriptor = contentResolver.openFileDescriptor(Uri.parse(contentUri), "r")
            ?: throw IOException("Unable to open embedded lyrics")
        return descriptor.use {
            val metadata = TagLib.getMetadata(descriptor.dup().detachFd(), false)
                ?: throw IOException("Unable to read embedded lyrics")
            metadata.propertyMap.orEmpty()
        }
    }

    private fun readBounded(input: InputStream): String? {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > MAX_SIDECAR_BYTES) return null
            output.write(buffer, 0, read)
        }
        val bytes = output.toByteArray()
        if (bytes.startsWith("krc1".toByteArray())) return null
        return decodeText(bytes).takeIf(String::isNotBlank)
    }

    private fun decodeText(bytes: ByteArray): String {
        if (bytes.startsWith(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))) {
            return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        }
        if (bytes.startsWith(byteArrayOf(0xFF.toByte(), 0xFE.toByte()))) {
            return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE)
        }
        if (bytes.startsWith(byteArrayOf(0xFE.toByte(), 0xFF.toByte()))) {
            return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
        }
        return try {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            String(bytes, charset("GB18030"))
        }
    }

    private fun String?.toRelativeMediaStorePath(): String? {
        var path = this?.replace('\\', '/')?.trim().orEmpty()
        if (path.isEmpty()) return null
        SHARED_STORAGE_ROOTS.firstOrNull { root ->
            path.equals(root, ignoreCase = true) || path.startsWith("$root/", ignoreCase = true)
        }?.let { root ->
            path = path.substring(root.length)
        }
        return path.trim('/').takeIf(String::isNotEmpty)?.plus("/")
    }

    private fun String.toMediaStoreFilesCollection(): Uri? {
        val audioUri = runCatching { Uri.parse(this) }.getOrNull() ?: return null
        if (audioUri.scheme != "content" || audioUri.authority != MediaStore.AUTHORITY) return null
        val volumeName = audioUri.pathSegments.firstOrNull()?.takeIf(String::isNotBlank)
            ?: return null
        return MediaStore.Files.getContentUri(volumeName)
    }

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    private companion object {
        private const val MAX_SIDECAR_BYTES = 2L * 1024L * 1024L
        private val SHARED_STORAGE_ROOTS = listOf(
            "/storage/emulated/0",
            "/storage/self/primary",
            "/mnt/sdcard",
            "/sdcard",
        )
    }
}

internal class LyricsReadException(
    val failedSources: Set<LyricsSource>,
    cause: Exception,
) : IOException("Unable to read lyrics", cause)

private const val MAX_EMBEDDED_CHARS = 2 * 1024 * 1024
private val LYRICS_KEYS = setOf(
    "LYRICS", "SYNCEDLYRICS", "UNSYNCEDLYRICS", "USLT", "SYLT", "LYRIC",
    "LYRICSENG", "ITXT", "ITEXT", "LRC", "YRC", "KRC", "QRC", "LYS", "TTML", "©LYR",
)

private fun String.normalizedLyricsKey(): String = uppercase(Locale.ROOT)
    .substringAfterLast(':')
    .replace(" ", "")
    .replace("_", "")

private fun String.isReadingTag() = contains("ROMAN") || contains("ROMAJI") ||
    contains("TRANSLITERAT") || contains("PINYIN") || contains("PRONUNCIATION") || this == "ROLYRIC"

internal fun embeddedReadingCandidates(properties: Map<String, Array<String>>): List<String> =
    properties.asSequence().filter { it.key.normalizedLyricsKey().isReadingTag() }
        .flatMap { it.value.asSequence() }.filter { it.isNotBlank() && '�' !in it }
        .map { it.take(MAX_EMBEDDED_CHARS) }.distinct().toList()

internal fun embeddedLyricsCandidates(
    properties: Map<String, Array<String>>,
    translation: Boolean = false,
): List<String> =
    properties.entries.asSequence()
        .filter { (key, _) ->
            val normalized = key.normalizedLyricsKey()
            !normalized.isReadingTag() && !normalized.contains("LYRICIST") &&
                (normalized in LYRICS_KEYS || normalized.contains("LYRIC") || normalized == "TRANSLATION") &&
                (normalized.contains("TRANSLAT") || normalized == "TLYRIC") == translation
        }
        .sortedWith(compareBy<Map.Entry<String, Array<String>>> { (key, _) ->
            val normalized = key.normalizedLyricsKey()
            when {
                normalized.contains("TTML") -> 0
                normalized in LYRICS_KEYS -> 1
                else -> 2
            }
        }.thenBy { (key, _) -> key.normalizedLyricsKey() })
        .flatMap { (_, values) -> values.asSequence() }
        .map(String::trim)
        .filter(String::isNotBlank)
        .filterNot { it.contains('�') }
        .map { it.take(MAX_EMBEDDED_CHARS) }
        .distinct()
        .toList()

internal fun parseEmbeddedLyrics(
    candidates: List<String>,
    durationMs: Long,
    translations: List<String> = emptyList(),
    order: LyricsOrder = LyricsOrder(),
    readings: List<String> = emptyList(),
): LyricsDocument? =
    preferredLyricsDocument(order, candidates.asSequence().mapNotNull { text ->
        LyricsParser.parse(text, LyricsSource.EMBEDDED, durationMs = durationMs)
    })?.withAuxiliaryLyrics(translations.asSequence(), durationMs)
        ?.withAuxiliaryLyrics(readings.asSequence(), durationMs, reading = true)

/** Inspect parsed content rather than trusting a tag name or file extension. */
private fun preferredLyricsDocument(
    order: LyricsOrder,
    documents: Sequence<LyricsDocument>,
): LyricsDocument? {
    var fallback: LyricsDocument? = null
    for (document in documents) {
        val rank = order.formats.indexOf(document.format)
        if (rank == 0) return document
        if (fallback == null || rank < order.formats.indexOf(fallback.format)) fallback = document
    }
    return fallback
}

internal fun exactLyricsSidecarCandidates(
    audioFileName: String?,
    order: LyricsOrder = LyricsOrder(),
): List<Pair<String, LyricsFormat>> {
    val fileName = audioFileName ?: return emptyList()
    if (fileName.any { it == '/' || it == '\\' }) return emptyList()
    val stem = fileName.substringBeforeLast('.', fileName).takeIf(String::isNotBlank)
        ?: return emptyList()
    return order.formats.map { format ->
        "$stem.${format.name.lowercase(Locale.ROOT)}" to format
    }
}

private fun translationSidecarCandidates(fileName: String): List<String> {
    val stem = fileName.substringBeforeLast('.')
    return listOf("${stem}_trans.lrc", "$stem.trans.lrc", "$stem.zh.lrc")
}

/** Read lazily in display order. A mislabeled file competes at its parsed format's rank. */
internal fun readOrderedLyrics(
    candidates: List<Pair<String, LyricsFormat>>,
    durationMs: Long,
    order: LyricsOrder = LyricsOrder(),
    embedded: () -> LyricsDocument? = { null },
    read: (String) -> String?,
): LyricsDocument? {
    var failure: Exception? = null
    val failedSources = mutableSetOf<LyricsSource>()
    fun attempt(source: LyricsSource, load: () -> LyricsDocument?): LyricsDocument? = try {
        load()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (exception: Exception) {
        failure = exception
        failedSources += source
        null
    }

    var selected: LyricsDocument? = null
    var selectedName: String? = null
    var best = Int.MAX_VALUE
    for (rank in 0..order.formats.size) {
        if (rank == order.embeddedIndex) {
            attempt(LyricsSource.EMBEDDED, embedded)?.let { return it }
        }
        val format = order.formats.getOrNull(rank) ?: break
        val name = candidates.firstOrNull { it.second == format }?.first
        if (name != null) {
            val parsed = attempt(LyricsSource.SIDECAR) {
                read(name)?.let { LyricsParser.parse(it, LyricsSource.SIDECAR, durationMs = durationMs) }
            }
            if (parsed != null) {
                val actual = order.formats.indexOf(parsed.format)
                if (actual < best) {
                    selectedName = name
                    selected = parsed
                    best = actual
                }
            }
        }
        if (best <= rank) break
    }
    val document = selected ?: run {
        failure?.let { throw LyricsReadException(failedSources, it) }
        return null
    }
    val translations = if (document.format != LyricsFormat.TTML) {
        translationSidecarCandidates(requireNotNull(selectedName)).asSequence().mapNotNull { translationName ->
            try {
                read(translationName)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
        }
    } else emptySequence()
    return document.withAuxiliaryLyrics(translations, durationMs)
}

private fun LyricsDocument.withAuxiliaryLyrics(
    texts: Sequence<String>,
    durationMs: Long,
    reading: Boolean = false,
): LyricsDocument {
    if (lines.none { if (reading) it.romanizations.isEmpty() else it.translation.isNullOrBlank() }) return this
    for (text in texts) {
        val track = LyricsParser.parse(text, source, durationMs = durationMs) ?: continue
        val byTime = track.lines.associateBy { it.startTimeMs }
        val merged = lines.map { line ->
            val caption = byTime[line.startTimeMs] ?: return@map line
            val value = caption.displayText.trim()
            if (line.displayText.isBlank() || value.isBlank() || value == line.displayText.trim()) return@map line
            val auxiliary = LyricAuxiliaryText(value, caption.language,
                if (caption.hasWordTiming) caption.words else emptyList())
            when {
                reading && line.romanizations.isEmpty() -> line.copy(romanizations = listOf(auxiliary))
                !reading && line.translation.isNullOrBlank() -> line.copy(translation = value,
                    translations = if (caption.hasWordTiming) listOf(auxiliary) else line.translations)
                else -> line
            }
        }
        if (merged != lines) return copy(lines = merged)
    }
    return this
}
