package com.melox.player.data.playlist

import com.melox.player.data.library.fullMusicFolderPath
import com.melox.player.model.MusicTrack
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.Writer
import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.util.Locale
import kotlin.math.abs

internal enum class PlaylistFileFormat(val extension: String, val mimeType: String) {
    M3U8("m3u8", "application/vnd.apple.mpegurl"),
    M3U("m3u", "audio/x-mpegurl"),
    TXT("txt", "text/plain"),
    TXT_DETAILS("songs.txt", "text/plain"),
}

internal data class ImportedPlaylist(
    val name: String,
    val tracks: List<MusicTrack>,
    val referenceCount: Int,
    val missingCount: Int,
    val ambiguousCount: Int,
)

internal fun readPlaylistFile(
    input: InputStream,
    fileName: String,
    library: List<MusicTrack>,
    directory: String? = null,
): ImportedPlaylist {
    require(!fileName.endsWith(".${PlaylistFileFormat.TXT_DETAILS.extension}", ignoreCase = true)) {
        "Song details do not contain playlist paths"
    }
    val format = PlaylistFileFormat.entries.firstOrNull {
        fileName.substringAfterLast('.', "").equals(it.extension, ignoreCase = true)
    } ?: throw IllegalArgumentException("Unsupported playlist extension")
    val name = fileName.substringBeforeLast('.').trim().take(100)
    require(name.isNotEmpty())
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val size = input.read(buffer)
        if (size == -1) break
        require(output.size() + size <= 16 * 1024 * 1024) { "Playlist is too large" }
        output.write(buffer, 0, size)
    }
    val bytes = output.toByteArray()
    val utf16Bom = bytes.size >= 2 && (ByteBuffer.wrap(bytes).short.toInt() and 0xffff) in setOf(0xfeff, 0xfffe)
    val text = if (format == PlaylistFileFormat.TXT && utf16Bom) {
        Charsets.UTF_16.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
    } else try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
    } catch (failure: CharacterCodingException) {
        if (format == PlaylistFileFormat.M3U8 || bytes.take(3) == listOf(0xef.toByte(), 0xbb.toByte(), 0xbf.toByte())) throw failure
        charset("GB18030").newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
    }
    require('\u0000' !in text) { "Invalid playlist text" }
    val matcher = PlaylistPathMatcher(library, directory)
    val matched = LinkedHashMap<String, MusicTrack>()
    var count = 0
    var missing = 0
    var ambiguous = 0
    var metadata: PlaylistReferenceMetadata? = null
    for (line in text.removePrefix("\uFEFF").lineSequence()) {
        val reference = line.trim()
        require(!reference.startsWith("#EXT-X-", ignoreCase = true)) { "Streaming playlists are unsupported" }
        if (reference.startsWith("#EXTINF:", ignoreCase = true) && format != PlaylistFileFormat.TXT) {
            metadata = PlaylistReferenceMetadata.parse(reference.substringAfter(':'))
        }
        if (reference.isEmpty() || reference.startsWith('#')) continue
        require(++count <= 100_000 && line.length <= 32_768) { "Playlist has too many or oversized entries" }
        when (val match = matcher.match(line, reference, metadata)) {
            is PlaylistMatch.Found -> matched.putIfAbsent(match.track.contentUri, match.track)
            PlaylistMatch.Missing -> missing++
            PlaylistMatch.Ambiguous -> ambiguous++
        }
        metadata = null
    }
    return ImportedPlaylist(name, matched.values.toList(), count, missing, ambiguous)
}

private sealed interface PlaylistMatch {
    data class Found(val track: MusicTrack) : PlaylistMatch
    data object Missing : PlaylistMatch
    data object Ambiguous : PlaylistMatch
}

private class PlaylistPathMatcher(library: List<MusicTrack>, private val directory: String?) {
    private val byUri = library.associateBy(MusicTrack::contentUri)
    private val byPath = library.mapNotNull { track ->
        playlistTrackPath(track)?.let { normalizePlaylistPath(it) to track }
    }.groupBy({ it.first }, { it.second })
    private val byName = library.filter { !it.fileName.isNullOrEmpty() }.groupBy {
        checkNotNull(it.fileName).lowercase(Locale.ROOT)
    }

    fun match(raw: String, trimmed: String, metadata: PlaylistReferenceMetadata?): PlaylistMatch {
        byUri[trimmed]?.let { return PlaylistMatch.Found(it) }
        val path = localPath(raw)
        val trimmedPath = localPath(trimmed) ?: return PlaylistMatch.Missing
        // Exact matches win, including file names that really contain leading or trailing spaces.
        for (candidate in listOfNotNull(path, trimmedPath).distinct()) {
            val normalized = normalizePlaylistPath(candidate)
            val absolute = normalized.isAbsolutePlaylistPath()
            val exact = if (absolute) byPath[normalized]
                else directory?.let { byPath[normalizePlaylistPath("$it/$candidate")] }
            if (exact != null) return choose(exact, metadata)
        }
        for (candidate in listOfNotNull(path, trimmedPath).distinct()) {
            val match = matchSuffix(normalizePlaylistPath(candidate), metadata)
            if (match != PlaylistMatch.Missing) return match
        }
        return PlaylistMatch.Missing
    }

    private fun matchSuffix(path: String, metadata: PlaylistReferenceMetadata?): PlaylistMatch {
        val parts = path.split('/').filter(String::isNotEmpty).asReversed()
        val fileName = parts.firstOrNull() ?: return PlaylistMatch.Missing
        val candidates = byName[fileName.lowercase(Locale.ROOT)] ?: return PlaylistMatch.Missing
        val qualified = candidates.mapNotNull { track ->
            val trackPath = playlistTrackPath(track)?.let(::normalizePlaylistPath)
            val trackParts = trackPath.orEmpty().split('/').filter(String::isNotEmpty).asReversed()
            val common = parts.zip(trackParts).takeWhile { (left, right) -> left.equals(right, ignoreCase = true) }.size
            when {
                path.isAbsolutePlaylistPath() -> when {
                    common >= 2 -> track to common
                    metadata?.matches(track) == true -> track to 1
                    else -> null
                }
                parts.size == 1 -> track to 1
                common == parts.size -> track to common
                else -> null
            }
        }
        val longest = qualified.maxOfOrNull { it.second } ?: return PlaylistMatch.Missing
        return choose(qualified.filter { it.second == longest }.map { it.first }, metadata)
    }

    private fun choose(candidates: List<MusicTrack>, metadata: PlaylistReferenceMetadata?): PlaylistMatch {
        val match = candidates.singleOrNull() ?: metadata?.let { evidence ->
            candidates.filter(evidence::matches).singleOrNull()
        }
        return match?.let(PlaylistMatch::Found) ?: PlaylistMatch.Ambiguous
    }
}

private data class PlaylistReferenceMetadata(val label: String, val durationSeconds: Long?) {
    fun matches(track: MusicTrack): Boolean {
        if (durationSeconds != null &&
            (track.durationMs <= 0 || abs(track.durationMs / 1000 - durationSeconds) > 2)
        ) return false
        val title = track.title?.takeIf(String::isNotBlank) ?: track.fileName ?: return false
        val artistTitle = track.artist?.takeIf(String::isNotBlank)?.let { "$it - $title" }
        return label.equals(title, ignoreCase = true) || label.equals(artistTitle, ignoreCase = true)
    }

    companion object {
        fun parse(value: String): PlaylistReferenceMetadata? {
            val label = value.substringAfter(',', "").trim().takeIf(String::isNotEmpty) ?: return null
            val duration = value.substringBefore(',').trim().toLongOrNull()?.takeIf { it >= 0 }
            return PlaylistReferenceMetadata(label, duration)
        }
    }
}

private fun String.isAbsolutePlaylistPath(): Boolean =
    startsWith('/') || (length >= 3 && this[0].isLetter() && this[1] == ':' && this[2] == '/')

private fun localPath(reference: String): String? = when {
    reference.startsWith("file:", ignoreCase = true) ->
        runCatching { URI(reference) }.getOrNull()
            ?.takeIf { it.authority.isNullOrEmpty() || it.authority.equals("localhost", ignoreCase = true) }
            ?.path
    "://" in reference -> null
    else -> reference
}

private fun normalizePlaylistPath(path: String): String {
    val forward = path.replace('\\', '/')
    val parts = ArrayDeque<String>()
    for (part in forward.split('/')) {
        when (part) {
            "", "." -> Unit
            ".." -> if (parts.isNotEmpty() && parts.last() != "..") {
                parts.removeLast()
            } else if (!forward.startsWith('/')) {
                parts.addLast(part)
            }
            else -> parts.addLast(part)
        }
    }
    val normalized = parts.joinToString("/", prefix = if (forward.startsWith('/')) "/" else "")
    val alias = listOf("/sdcard", "/mnt/sdcard", "/storage/self/primary")
        .firstOrNull { normalized.startsWith("$it/") }
    return if (alias == null) normalized else "/storage/emulated/0" + normalized.removePrefix(alias)
}

internal fun playlistTrackPath(track: MusicTrack): String? {
    val name = track.fileName?.takeIf(String::isNotBlank) ?: return null
    return fullMusicFolderPath(track)?.let { "${it.trimEnd('/')}/$name" }
}

internal fun writePlaylistFile(
    writer: Writer,
    format: PlaylistFileFormat,
    tracks: List<MusicTrack>,
    references: List<String>,
) {
    if (format == PlaylistFileFormat.TXT_DETAILS) {
        tracks.forEachIndexed { index, track ->
            if (index > 0) writer.append('\n')
            val title = track.title?.takeIf(String::isNotBlank) ?: track.fileName
            val details = listOfNotNull(title, track.artist, track.album)
                .map { it.replace('\r', ' ').replace('\n', ' ').trim() }
                .filter(String::isNotEmpty)
            writer.append(details.joinToString(" - "))
        }
        return
    }
    if (format != PlaylistFileFormat.TXT) writer.appendLine("#EXTM3U")
    for ((index, track) in tracks.withIndex()) {
        if (format != PlaylistFileFormat.TXT) {
            val duration = if (track.durationMs > 0) track.durationMs / 1000 else -1
            val label = listOfNotNull(track.artist?.takeIf(String::isNotBlank), track.title ?: track.fileName)
                .joinToString(" - ").replace('\r', ' ').replace('\n', ' ')
            writer.appendLine("#EXTINF:$duration,$label")
        }
        writer.appendLine(references[index])
    }
}
