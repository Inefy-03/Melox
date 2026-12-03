package com.melox.player.data.library

import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream

private const val MP4_FILE_TYPE = 0x66747970
private const val MAX_MP4_COVER_BYTES = 16 * 1024 * 1024
private val coverAtomPath = listOf("moov", "udta", "meta", "ilst", "covr", "data").map { name ->
    name.fold(0) { type, character -> (type shl 8) or character.code }
}
private val metaAtomType = coverAtomPath[2]

internal fun hasMp4FileType(stream: InputStream): Boolean = probeMp4FileType(stream) == true

internal fun probeMp4FileType(stream: InputStream): Boolean? = try {
    val input = DataInputStream(stream)
    input.readInt()
    input.readInt() == MP4_FILE_TYPE
} catch (_: EOFException) {
    null
}

internal fun <T : Any> readMp4Artwork(stream: InputStream, decode: (ByteArray) -> T?): T? {
    val input = DataInputStream(stream)

    fun findCover(depth: Int, length: Long): T? {
        var remaining = length
        while (remaining >= 8L) {
            val sizeStart = input.read()
            if (sizeStart == -1 && depth == 0) return null
            if (sizeStart == -1) throw EOFException()
            val shortSize = (sizeStart.toLong() shl 24) or
                (input.readUnsignedByte().toLong() shl 16) or input.readUnsignedShort().toLong()
            val type = input.readInt()
            val headerSize = if (shortSize == 1L) 16L else 8L
            if (remaining < headerSize) throw IOException("Truncated MP4 atom header")
            val atomSize = when (shortSize) {
                0L -> if (depth == 0) return null else remaining
                1L -> input.readLong()
                else -> shortSize
            }
            if (atomSize !in headerSize..remaining) throw IOException("Invalid MP4 atom size")
            val payloadSize = atomSize - headerSize
            if (type != coverAtomPath[depth]) {
                input.skipFully(payloadSize)
            } else if (depth == coverAtomPath.lastIndex) {
                if (payloadSize in 9L..(MAX_MP4_COVER_BYTES + 8L)) {
                    val dataType = input.readInt()
                    input.readInt()
                    if (dataType == 13 || dataType == 14) {
                        val bytes = ByteArray((payloadSize - 8L).toInt()).also(input::readFully)
                        decode(bytes)?.let { return it }
                    } else {
                        input.skipFully(payloadSize - 8L)
                    }
                } else {
                    input.skipFully(payloadSize)
                }
            } else {
                val prefixSize = if (type == metaAtomType) 4L else 0L
                if (payloadSize < prefixSize) throw IOException("Truncated MP4 metadata atom")
                input.skipFully(prefixSize)
                findCover(depth + 1, payloadSize - prefixSize)?.let { return it }
            }
            remaining -= atomSize
        }
        if (remaining != 0L) throw IOException("Truncated MP4 atom")
        return null
    }

    return findCover(depth = 0, length = Long.MAX_VALUE)
}
