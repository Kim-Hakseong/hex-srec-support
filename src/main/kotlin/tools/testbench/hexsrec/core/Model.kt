package tools.testbench.hexsrec.core

import java.util.TreeMap

enum class ProblemKind {
    BAD_START,
    BAD_HEX,
    BAD_LENGTH,
    BAD_CHECKSUM,
    BAD_TYPE,
    BAD_COUNT,
    MISSING_EOF,
    AFTER_EOF,
    OVERLAP,
}

data class Problem(
    val line: Int,
    val kind: ProblemKind,
    val expected: Int? = null,
    val actual: Int? = null,
)

data class Segment(
    val start: Long,
    val endExclusive: Long,
)

data class Report(
    val problems: List<Problem>,
    val segments: List<Segment>,
    val dataBytes: Long,
    val startAddress: Long?,
)

internal data class SegmentLocation(
    val segment: Segment,
    val firstLine: Int,
)

internal data class DetailedReport(
    val report: Report,
    val segmentLocations: List<SegmentLocation>,
    val startAddressLine: Int?,
)

internal class SegmentTracker {
    private class RangeInfo(var end: Long, var firstLine: Int)

    private val map = TreeMap<Long, RangeInfo>()

    /**
     * Adds half-open range [start, endExclusive) attributed to [line].
     * Returns true if any address in [start, endExclusive) was already written.
     */
    fun add(start: Long, endExclusive: Long, line: Int): Boolean {
        if (start >= endExclusive) return false

        var overlapped = false
        var newStart = start
        var newEnd = endExclusive
        var newFirstLine = line

        val floor = map.floorEntry(start)
        if (floor != null && floor.value.end >= start) {
            if (floor.value.end > start) {
                overlapped = true
            }
            newStart = floor.key
            if (floor.value.end > newEnd) {
                newEnd = floor.value.end
            }
            if (floor.value.firstLine < newFirstLine) {
                newFirstLine = floor.value.firstLine
            }
        }

        val tail = map.tailMap(start, false)
        val it = tail.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (entry.key > newEnd) break
            if (entry.key < endExclusive) {
                overlapped = true
            }
            if (entry.value.end > newEnd) {
                newEnd = entry.value.end
            }
            if (entry.value.firstLine < newFirstLine) {
                newFirstLine = entry.value.firstLine
            }
            it.remove()
        }

        map[newStart] = RangeInfo(newEnd, newFirstLine)
        return overlapped
    }

    fun buildLocations(): List<SegmentLocation> {
        if (map.isEmpty()) return emptyList()
        val result = ArrayList<SegmentLocation>(map.size)
        for ((start, info) in map) {
            result.add(SegmentLocation(Segment(start, info.end), info.firstLine))
        }
        return result
    }
}

internal fun hexDigit(c: Char): Int = when (c) {
    in '0'..'9' -> c - '0'
    in 'A'..'F' -> c - 'A' + 10
    in 'a'..'f' -> c - 'a' + 10
    else -> -1
}

internal fun hexByte(s: CharSequence, offset: Int): Int {
    val hi = hexDigit(s[offset])
    val lo = hexDigit(s[offset + 1])
    return if (hi < 0 || lo < 0) -1 else (hi shl 4) or lo
}

internal fun isBlankRange(s: CharSequence, start: Int, end: Int): Boolean {
    for (i in start until end) {
        if (!s[i].isWhitespace()) return false
    }
    return true
}

internal inline fun forEachLine(text: String, action: (lineIndex: Int, start: Int, end: Int) -> Unit) {
    var lineIndex = 0
    var pos = 0
    val len = text.length
    while (true) {
        val nl = text.indexOf('\n', pos)
        val rawEnd = if (nl < 0) len else nl
        val end = if (rawEnd > pos && text[rawEnd - 1] == '\r') rawEnd - 1 else rawEnd
        action(lineIndex, pos, end)
        if (nl < 0) break
        pos = nl + 1
        lineIndex++
    }
}

internal fun formatHexByteUpper(value: Int): String {
    val digits = "0123456789ABCDEF"
    val v = value and 0xFF
    return charArrayOf(digits[v ushr 4], digits[v and 0x0F]).concatToString()
}
