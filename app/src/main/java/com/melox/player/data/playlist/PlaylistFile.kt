package com.melox.player.data.playlist

import com.melox.player.data.library.fullMusicFolderPath
import com.melox.player.model.MusicTrack
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.Writer
import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

internal enum class PlaylistFileFormat(val extension: String, val mimeType: String) {
    M3U8("m3u8", "application/vnd.apple.mpegurl"),
    M3U("m3u", "audio/x-mpegurl"),
    TXT("txt", "text/plain"),
    TXT_DETAILS("songs.txt", "text/plain"),
}

internal data class ImportedPlaylist(val name: String, val tracks: List<MusicTrack>, val referenceCount: Int)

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
    val byUri = library.associateBy(MusicTrack::contentUri)
    val byPath = library.mapNotNull { track ->
        playlistTrackPath(track)?.let { normalizePlaylistPath(it) to track }
    }.groupBy({ it.first }, { it.second })
    val byName = library.filter { !it.fileName.isNullOrEmpty() }.groupBy(MusicTrack::fileName)
    val matched = LinkedHashMap<String, MusicTrack>()
    var count = 0
    for (line in text.removePrefix("\uFEFF").lineSequence()) {
        val reference = line.trim()
        require(!reference.startsWith("#EXT-X-", ignoreCase = true)) { "Streaming playlists are unsupported" }
        if (reference.isEmpty() || reference.startsWith('#')) continue
        require(++count <= 100_000 && line.length <= 32_768) { "Playlist has too many or oversized entries" }
        val track = byUri[reference] ?: resolvePlaylistPath(line, directory, byPath, byName)
            ?: reference.takeIf { it != line }?.let { resolvePlaylistPath(it, directory, byPath, byName) }
        if (track != null) matched.putIfAbsent(track.contentUri, track)
    }
    return ImportedPlaylist(name, matched.values.toList(), count)
}

private fun resolvePlaylistPath(
    reference: String,
    directory: String?,
    byPath: Map<String, List<MusicTrack>>,
    byName: Map<String?, List<MusicTrack>>,
): MusicTrack? {
    val path = when {
        reference.startsWith("file:", ignoreCase = true) ->
            runCatching { URI(reference) }.getOrNull()
                ?.takeIf { it.authority.isNullOrEmpty() || it.authority.equals("localhost", ignoreCase = true) }
                ?.path ?: return null
        "://" in reference -> return null
        else -> reference
    }
    val normalized = normalizePlaylistPath(path)
    if (normalized.startsWith('/')) return byPath[normalized]?.singleOrNull()
    if (directory != null) {
        val exact = byPath[normalizePlaylistPath("$directory/$path")]
        if (exact != null) return exact.singleOrNull()
    }
    return byName[normalized.substringAfterLast('/')]
        ?.filter { '/' !in normalized || playlistTrackPath(it)?.let { path ->
            normalizePlaylistPath(path).endsWith("/$normalized")
        } == true }
        ?.singleOrNull()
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
