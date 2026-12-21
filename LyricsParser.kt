package com.sur.musicplayer

data class LyricLine(val timeMs: Long, val text: String)

/** Parses standard timestamped .lrc lyrics, e.g. [01:23.45] lyric text. */
object LyricsParser {
    private val timestamp = Regex("\\[(\\d{2}):(\\d{2})(?:\\.(\\d{1,3}))?]\\s*(.*)")

    fun parse(lrc: String): List<LyricLine> {
        val timed = lrc.lineSequence().mapNotNull { line ->
            val match = timestamp.matchEntire(line.trim()) ?: return@mapNotNull null
            val minutes = match.groupValues[1].toLong()
            val seconds = match.groupValues[2].toLong()
            val fraction = match.groupValues[3].padEnd(3, '0').take(3).toLongOrNull() ?: 0L
            LyricLine((minutes * 60 + seconds) * 1000 + fraction, match.groupValues[4])
        }.sortedBy { it.timeMs }.toList()
        // Embedded USLT lyrics are often untimed; preserve their text instead of dropping it.
        return timed.ifEmpty { lrc.lineSequence().map { LyricLine(0L, it.trim()) }.filter { it.text.isNotEmpty() }.toList() }
    }
}

/** Reads the ID3v2 USLT (unsynchronised lyrics) frame commonly used for embedded MP3 lyrics. */
object EmbeddedLyricsReader {
    fun readId3v2(bytes: ByteArray): String? {
        if (bytes.size < 10 || bytes[0] != 'I'.code.toByte() || bytes[1] != 'D'.code.toByte() || bytes[2] != '3'.code.toByte()) return null
        val major = bytes[3].toInt() and 0xff
        if (major !in 3..4) return null
        val tagSize = syncSafe(bytes, 6)
        val end = (10 + tagSize).coerceAtMost(bytes.size)
        var offset = 10
        while (offset + 10 <= end) {
            val id = String(bytes, offset, 4, Charsets.ISO_8859_1)
            if (id.all { it == '\u0000' }) break
            val frameSize = if (major == 4) syncSafe(bytes, offset + 4) else
                ((bytes[offset + 4].toInt() and 0xff) shl 24) or ((bytes[offset + 5].toInt() and 0xff) shl 16) or
                    ((bytes[offset + 6].toInt() and 0xff) shl 8) or (bytes[offset + 7].toInt() and 0xff)
            val start = offset + 10
            val frameEnd = start + frameSize
            if (frameSize <= 0 || frameEnd > end) break
            if (id == "USLT" && frameSize > 4) return decodeUslt(bytes.copyOfRange(start, frameEnd))
            offset = frameEnd
        }
        return null
    }

    private fun syncSafe(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0x7f) shl 21) or ((data[offset + 1].toInt() and 0x7f) shl 14) or
            ((data[offset + 2].toInt() and 0x7f) shl 7) or (data[offset + 3].toInt() and 0x7f)

    private fun decodeUslt(frame: ByteArray): String? {
        val encoding = frame[0].toInt() and 0xff
        val charset = when (encoding) {
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> Charsets.ISO_8859_1
        }
        // USLT begins with encoding + three-byte language + encoded descriptor + terminator.
        val terminator = if (encoding == 1 || encoding == 2) {
            var i = 4
            while (i + 1 < frame.size && !(frame[i] == 0.toByte() && frame[i + 1] == 0.toByte())) i += 2
            i + 2
        } else {
            val i = (4 until frame.size).firstOrNull { frame[it] == 0.toByte() } ?: return null
            i + 1
        }
        if (terminator >= frame.size) return null
        return String(frame, terminator, frame.size - terminator, charset).trim().takeIf { it.isNotBlank() }
    }
}
