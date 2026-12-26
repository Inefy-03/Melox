package com.melox.player.data.library

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.media.MediaMetadataRetriever
import android.os.Build
import android.system.Os
import android.util.Log
import androidx.core.net.toUri
import com.kyant.taglib.AudioProperties
import com.kyant.taglib.AudioPropertiesReadStyle
import com.kyant.taglib.PropertyMap
import com.kyant.taglib.TagLib
import com.melox.player.model.MusicTrack
import java.util.Locale

internal data class LocalAudioProperties(
    val durationMs: Long?,
    val bitrateBitsPerSecond: Int?,
    val sampleRateHz: Int?,
    val channelCount: Int?,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val year: Int? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val bitDepth: Int? = null,
)

private object ScanMetadata {
    init {
        System.loadLibrary("taglib")
    }

    external fun read(fd: Int, style: Int, properties: Array<AudioProperties?>): PropertyMap?
}

/**
 * Reads stream properties through a duplicated descriptor so metadata scanning keeps ownership local.
 */
internal class AudioPropertiesReader(
    private val contentResolver: ContentResolver,
) {
    fun readTags(contentUri: String): LocalAudioTags? {
        val tags = try {
            contentResolver.openFileDescriptor(contentUri.toUri(), "r")?.use { descriptor ->
                TagLib.getMetadata(descriptor.dup().detachFd(), false)
                    ?.propertyMap?.let(::parseAudioTagProperties)
            }
        } catch (exception: Exception) {
            Log.w(TAG, "Unable to read audio tags for $contentUri", exception)
            null
        } catch (error: LinkageError) {
            Log.e(TAG, "TagLib is unavailable for $contentUri", error)
            null
        }
        val wav = contentResolver.readWavMetadata(contentUri)?.tags ?: return tags
        return LocalAudioTags(
            title = wav.title ?: tags?.title,
            artist = wav.artist ?: tags?.artist,
            album = wav.album ?: tags?.album,
            albumArtist = wav.albumArtist ?: tags?.albumArtist,
            year = wav.year ?: tags?.year,
            trackNumber = wav.trackNumber ?: tags?.trackNumber,
            discNumber = wav.discNumber ?: tags?.discNumber,
            replayGainDb = wav.replayGainDb ?: tags?.replayGainDb,
        )
    }

    fun read(contentUri: String): LocalAudioProperties? {
        var probeWav = true
        val properties = readNativeProperties(contentUri) { probeWav = it }
        if (!probeWav) return properties
        val wav = contentResolver.readWavMetadata(contentUri) ?: return properties
        return (properties ?: LocalAudioProperties(null, null, null, null)).copy(
            title = wav.tags.title ?: properties?.title,
            artist = wav.tags.artist ?: properties?.artist,
            album = wav.tags.album ?: properties?.album,
            albumArtist = wav.tags.albumArtist ?: properties?.albumArtist,
            year = wav.tags.year ?: properties?.year,
            trackNumber = wav.tags.trackNumber ?: properties?.trackNumber,
            discNumber = wav.tags.discNumber ?: properties?.discNumber,
        )
    }

    private inline fun readNativeProperties(contentUri: String, onProbe: (Boolean) -> Unit): LocalAudioProperties? = try {
        contentResolver.openFileDescriptor(contentUri.toUri(), "r")?.use { descriptor ->
            // Positional reads leave TagLib's shared file offset intact. Pipes need the stream fallback.
            val header = ByteArray(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 60 else 12)
            val count = try {
                Os.pread(descriptor.fileDescriptor, header, 0, header.size, 0L)
            } catch (_: android.system.ErrnoException) {
                0
            }
            onProbe(needsWavProbe(header, count))
            val audio = arrayOfNulls<AudioProperties>(1)
            val combined = ScanMetadata.read(descriptor.fd, AudioPropertiesReadStyle.Average.ordinal, audio)
            // A tag-only open can still work when the stream parser rejects damaged audio.
            val tagProperties = combined ?: TagLib.getMetadata(descriptor.dup().detachFd(), false)?.propertyMap
            val properties = audio[0]
            if (properties == null && tagProperties == null) return readPlatformProperties(contentUri)
            val tags = parseAudioTagProperties(tagProperties.orEmpty())
            normalizeAudioProperties(
                durationMs = properties?.length ?: 0,
                bitrateKbps = properties?.bitrate ?: 0,
                sampleRateHz = properties?.sampleRate ?: 0,
                channelCount = properties?.channels ?: 0,
            ).copy(
                title = tags.title,
                artist = tags.artist,
                album = tags.album,
                albumArtist = tags.albumArtist,
                year = tags.year,
                trackNumber = tags.trackNumber,
                discNumber = tags.discNumber,
                bitDepth = headerBitDepth(header, count) ?: readBitDepth(descriptor),
            )
        }
    } catch (exception: Exception) {
        Log.w(TAG, "Unable to read audio properties for $contentUri", exception)
        readPlatformProperties(contentUri)
    } catch (error: LinkageError) {
        Log.e(TAG, "TagLib is unavailable for $contentUri", error)
        readPlatformProperties(contentUri)
    }

    private fun readPlatformProperties(contentUri: String): LocalAudioProperties? = try {
        val retriever = MediaMetadataRetriever()
        try {
            contentResolver.openFileDescriptor(contentUri.toUri(), "r")?.use { descriptor ->
                retriever.setDataSource(descriptor.fileDescriptor)
                LocalAudioProperties(
                    durationMs = retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull()
                        ?.takeIf { it > 0L },
                    bitrateBitsPerSecond = retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                        ?.toIntOrNull()
                        ?.takeIf { it > 0 },
                    sampleRateHz = null,
                    channelCount = null,
                )
            }
        } finally {
            retriever.release()
        }
    } catch (exception: Exception) {
        Log.w(TAG, "Unable to read platform audio properties for $contentUri", exception)
        null
    }

    private companion object {
        private const val TAG = "AudioPropertiesReader"
    }
}

internal data class LocalAudioTags(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val year: Int? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val replayGainDb: Double? = null,
)

internal fun parseAudioTagProperties(
    properties: Map<String, Array<String>>,
): LocalAudioTags {
    val normalizedProperties = buildMap<String, Array<String>>(properties.size) {
        properties.forEach { (key, values) ->
            val normalizedKey = key.uppercase(Locale.ROOT)
            val shortKey = normalizedKey.substringAfterLast(':', missingDelimiterValue = normalizedKey)
            put(normalizedKey, get(normalizedKey)?.plus(values) ?: values)
            if (shortKey != normalizedKey) {
                put(shortKey, get(shortKey)?.plus(values) ?: values)
            }
        }
    }

    fun joinedValue(vararg keys: String): String? = keys.firstNotNullOfOrNull { key ->
        val values = normalizedProperties[key] ?: return@firstNotNullOfOrNull null
        if (values.size == 1) {
            return@firstNotNullOfOrNull values[0].trim().takeIf { it.isNotEmpty() && '�' !in it }
        }
        values.asSequence()
            .map(String::trim)
            .filter(String::isNotEmpty)
            .filterNot { it.contains('�') }
            .distinct()
            .toList()
            .takeIf(List<String>::isNotEmpty)
            ?.joinToString("/")
    }

    fun indexedValue(vararg keys: String): Int? = joinedValue(*keys)
        ?.substringBefore('/')
        ?.trim()
        ?.toIntOrNull()
        ?.takeIf { it > 0 }

    val rawDate = joinedValue("DATE", "YEAR", "TDRC", "TYER", "ICRD")
    val year = rawDate
        ?.let(YEAR_PATTERN::find)
        ?.value
        ?.toIntOrNull()
        ?.takeIf { it > 0 }

    return LocalAudioTags(
        title = joinedValue("TITLE", "TIT2", "\u00A9NAM", "INAM", "NAME"),
        artist = joinedValue("ARTIST", "TPE1", "\u00A9ART", "IART"),
        album = joinedValue("ALBUM", "TALB", "\u00A9ALB", "IPRD", "PRODUCT"),
        albumArtist = joinedValue(
            "ALBUMARTIST",
            "ALBUM ARTIST",
            "TPE2",
            "AART",
            "ALBUMARTISTSORT",
        ),
        year = year,
        trackNumber = indexedValue("TRACKNUMBER", "TRACK", "TRCK", "ITRK"),
        discNumber = indexedValue("DISCNUMBER", "DISC", "TPOS", "DISKNUMBER"),
        replayGainDb = sequenceOf("REPLAYGAIN_TRACK_GAIN", "REPLAYGAIN_ALBUM_GAIN")
            .flatMap { normalizedProperties[it].orEmpty().asSequence() }
            .mapNotNull { value ->
                value.trim().replace(REPLAY_GAIN_UNIT, "").toDoubleOrNull()?.takeIf(Double::isFinite)
            }.firstOrNull(),
    )
}

/** Use only unambiguous headers. Other containers keep the platform extractor. */
internal fun headerBitDepth(header: ByteArray, count: Int): Int? {
    if (count < 36 || count > header.size) return null
    if (count >= 42 && header[0] == 'f'.code.toByte() && header[1] == 'L'.code.toByte() &&
        header[2] == 'a'.code.toByte() && header[3] == 'C'.code.toByte() &&
        header[4].toInt() and 0x7f == 0 && header[5].toInt() == 0 &&
        header[6].toInt() == 0 && header[7].toInt() == 34
    ) {
        // STREAMINFO stores bits per sample minus one across bytes 12 and 13.
        val bits = ((header[20].toInt() and 1) shl 4) or ((header[21].toInt() and 0xff) ushr 4)
        return (bits + 1).takeIf { it in 4..32 }
    }
    if (!needsWavProbe(header, count)) return null
    val data = java.nio.ByteBuffer.wrap(header).order(java.nio.ByteOrder.LITTLE_ENDIAN)
    if (data.getInt(12) != 0x20746d66) return null // "fmt "
    val channels = data.getShort(22).toInt()
    val bits = data.getShort(34).toInt()
    when (data.getShort(20).toInt() and 0xffff) {
        1 -> if (data.getInt(16) != 16) return null
        0xfffe -> {
            // WAVE_FORMAT_EXTENSIBLE must declare integer PCM with no padding bits.
            if (count < 60 || data.getInt(16) != 40 || data.getShort(36).toInt() != 22 ||
                data.getShort(38).toInt() != bits || data.getInt(44) != 1 ||
                data.getInt(48) != 0x00100000 || data.getInt(52) != 0xaa000080.toInt() ||
                data.getInt(56) != 0x719b3800
            ) return null
        }
        else -> return null
    }
    return bits.takeIf {
        channels > 0 && it in 8..32 && it % 8 == 0 && data.getShort(32).toInt() == channels * (it / 8)
    }
}

@SuppressLint("InlinedApi")
private fun readBitDepth(descriptor: android.os.ParcelFileDescriptor): Int? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val retriever = MediaMetadataRetriever()
    return try {
        descriptor.dup().use { duplicate ->
            retriever.setDataSource(duplicate.fileDescriptor)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)
                ?.toIntOrNull()
                ?.takeIf { it > 0 }
        }
    } catch (exception: RuntimeException) {
        Log.w("AudioPropertiesReader", "Unable to read audio bit depth", exception)
        null
    } finally {
        retriever.release()
    }
}

internal fun normalizeAudioProperties(
    durationMs: Int,
    bitrateKbps: Int,
    sampleRateHz: Int,
    channelCount: Int,
): LocalAudioProperties = LocalAudioProperties(
    durationMs = durationMs.takeIf { it > 0 }?.toLong(),
    bitrateBitsPerSecond = bitrateKbps
        .takeIf { it > 0 }
        ?.toLong()
        ?.times(BITS_PER_KILOBIT)
        ?.coerceAtMost(Int.MAX_VALUE.toLong())
        ?.toInt(),
    sampleRateHz = sampleRateHz.takeIf { it > 0 },
    channelCount = channelCount.takeIf { it > 0 },
)

internal fun MusicTrack.hasReusableAudioProperties(
    id: Long,
    contentUri: String,
    dateModifiedEpochSeconds: Long,
    fileSizeBytes: Long,
): Boolean = audioPropertiesScanned &&
    this.id == id &&
    this.contentUri == contentUri &&
    this.dateModifiedEpochSeconds == dateModifiedEpochSeconds &&
    this.fileSizeBytes == fileSizeBytes

private const val BITS_PER_KILOBIT = 1_000L
private val YEAR_PATTERN = Regex("""\b(?:1\d{3}|2\d{3})\b""")

private val REPLAY_GAIN_UNIT = Regex("""\s*dB$""", RegexOption.IGNORE_CASE)
