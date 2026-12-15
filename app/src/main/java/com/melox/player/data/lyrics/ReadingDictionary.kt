package com.melox.player.data.lyrics

import java.io.DataInputStream
import java.nio.ByteBuffer

/** Sorted length-prefixed entries. Only offsets are materialized, never a map of all words. */
private class ReadingTable(input: DataInputStream) {
    private val offsets = IntArray(input.readInt())
    private val bytes = ByteBuffer.allocate(input.readInt())
    private fun length(at: Int) = bytes.get(at).toInt() and 255

    init {
        val data = bytes.array()
        var offset = 0
        var row = 0
        while (row < offsets.size) {
            fun column() = ByteArray(input.readInt()).also(input::readFully)
            val prefixes = column()
            val suffixes = column()
            val keys = column()
            val tags = column()
            val costs = column()
            val lengths = column()
            val values = column()
            var key = 0
            var value = 0
            for (i in prefixes.indices) {
                val prefix = prefixes[i].toInt() and 255
                val suffix = suffixes[i].toInt() and 255
                val size = prefix + suffix
                val length = if (lengths.isEmpty()) size * 2 else lengths[i].toInt() and 255
                offsets[row] = offset
                data[offset++] = size.toByte()
                data[offset++] = length.toByte()
                if (prefix > 0) {
                    val start = offsets[row - 1] + 2
                    data.copyInto(data, offset, start, start + prefix * 2)
                    offset += prefix * 2
                }
                keys.copyInto(data, offset, key, key + suffix * 2)
                key += suffix * 2
                offset += suffix * 2
                if (tags.isNotEmpty()) {
                    tags.copyInto(data, offset, i * 2, i * 2 + 2)
                    costs.copyInto(data, offset + 2, i * 2, i * 2 + 2)
                    offset += 4
                }
                val count = length - if (tags.isEmpty()) 0 else 4
                values.copyInto(data, offset, value, value + count)
                value += count
                offset += count
                row++
            }
        }
    }

    fun matches(text: String, start: Int, visit: (Int, ByteBuffer, Int, Int) -> Unit) {
        var low = 0
        var high = offsets.size
        for (pos in start until text.length) {
            val depth = pos - start
            fun bound(target: Int): Int {
                var a = low
                var b = high
                while (a < b) {
                    val mid = (a + b) ushr 1
                    val key = bytes.getChar(offsets[mid] + 2 + depth * 2).code
                    if (key < target) a = mid + 1 else b = mid
                }
                return a
            }
            low = bound(text[pos].code)
            high = bound(text[pos].code + 1)
            while (low < high && length(offsets[low]) == depth + 1) {
                val offset = offsets[low++]
                visit(pos + 1, bytes, offset + 2 + (depth + 1) * 2, length(offset + 1))
            }
            if (low == high) break
        }
    }
}

internal class JapaneseDictionary(input: DataInputStream) {
    private val width = input.readUnsignedShort()
    private val costs = ShortArray(width * width).also { matrix ->
        val encoded = ByteBuffer.wrap(ByteArray(matrix.size * 2).also(input::readFully)).asShortBuffer()
        var delta = 0
        for (i in matrix.indices) {
            delta += encoded[i]
            matrix[i] = (delta + if (i < width) 0 else matrix[i - width].toInt()).toShort()
        }
    }
    private val table = ReadingTable(input)
    private class Path(val end: Int, val tag: Int, val cost: Int, val kana: String, val previous: Path?)

    fun read(text: String): List<Pair<String, String>> {
        val paths = Array(text.length + 1) { mutableListOf<Path>() }
        paths[0].add(Path(0, 0, 0, "", null))
        fun Path.toTag(tag: Int) = cost + costs[this.tag * width + tag]
        for (i in text.indices) {
            if (paths[i].isEmpty()) continue
            fun append(end: Int, tag: Int, cost: Int, kana: String) {
                val best = paths[i].minBy { it.toTag(tag) }
                paths[end].add(Path(end, tag, best.toTag(tag) + cost, kana, best))
            }
            var known = false
            table.matches(text, i) { end, data, at, size ->
                val kana = CharArray(size - 4) { (0x3000 + (data[at + 4 + it].toInt() and 255)).toChar() }
                append(end, data.getShort(at).toInt(), data.getShort(at + 2).toInt(), kana.concatToString())
                known = true
            }
            // Preserve unlisted loanwords as a unit so small kana and long vowels stay together.
            if (text[i] in 'ァ'..'ヺ' && (i == 0 || text[i - 1] !in 'ァ'..'ヺ')) {
                var end = i + 1
                while (end < text.length && (text[end] in 'ァ'..'ヺ' || text[end] == 'ー')) end++
                append(end, 1285, 12000, text.substring(i, end))
            }
            if (!known) append(i + 1, 1285, 18000, text[i].takeIf { it in 'ぁ'..'ヺ' }?.toString().orEmpty())
        }
        var node = paths.last().minBy { it.toTag(0) }
        val result = mutableListOf<Pair<String, String>>()
        while (true) {
            val previous = node.previous ?: break
            val word = text.substring(previous.end, node.end)
            val reading = when {
                // Keep the honorific after a name, but prefer the pronoun elsewhere.
                word == "君" && node.kana == "クン" && previous.tag !in 1289..1291 -> "キミ"
                word == "今" && (node.end == text.length || text[node.end] in 'ァ'..'ヺ') -> "イマ"
                word == "何" && text.startsWith("て", node.end) -> "ナン"
                word == "下" && text.startsWith("サイ", node.end) -> "クダ"
                word == "瞬く" && !text.substring(0, previous.end).endsWith("目を") -> "マタタク"
                else -> node.kana
            }
            result.add(word to reading)
            node = previous
        }
        result.reverse()
        // IPADIC may split the two irregular person counters into number + nin.
        for (i in result.lastIndex - 1 downTo 0) {
            val number = result[i].first
            if ((number != "一" && number != "二") || result[i + 1].first != "人" ||
                result.getOrNull(i - 1)?.first?.lastOrNull()?.let { it in "一二三四五六七八九十百千万億" } == true
            ) continue
            result[i] = number + "人" to if (number == "一") "ヒトリ" else "フタリ"
            result.removeAt(i + 1)
        }
        return result
    }
}

internal class CantoneseDictionary(input: DataInputStream) {
    private val variants = CharArray(65536).apply {
        repeat(input.readUnsignedShort()) { this[input.readChar().code] = input.readChar() }
    }
    private val sounds = Array(input.readUnsignedShort()) { input.readUTF() }
    private val table = ReadingTable(input)

    fun read(text: String): List<String> {
        val key = CharArray(text.length) { variants[text[it].code].takeUnless { c -> c.code == 0 } ?: text[it] }
            .concatToString()
        val result = MutableList(text.length) { "" }
        var i = 0
        while (i < text.length) {
            var next = i + 1
            table.matches(key, i) { end, data, at, _ ->
                for (j in i until end) result[j] = sounds[data.getShort(at + (j - i) * 2).toInt()]
                next = end
            }
            i = next
        }
        return result
    }
}
