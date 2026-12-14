package tools.testbench.hexsrec.core

object IntelHex {

    fun checksum(bytes: ByteArray): Int {
        var sum = 0
        for (b in bytes) {
            sum += b.toInt() and 0xFF
        }
        return (-sum) and 0xFF
    }

    fun analyze(text: String): Report = analyzeDetailed(text).report

    internal fun analyzeDetailed(text: String): DetailedReport {
        val problems = mutableListOf<Problem>()
        val tracker = SegmentTracker()
        var baseAddress = 0L
        var startAddress: Long? = null
        var startAddressLine: Int? = null
        var eofSeen = false
        var lastNonBlankLine = -1

        forEachLine(text) { lineIdx, start, end ->
            if (isBlankRange(text, start, end)) return@forEachLine
            lastNonBlankLine = lineIdx

            if (eofSeen) {
                problems.add(Problem(lineIdx, ProblemKind.AFTER_EOF))
                return@forEachLine
            }

            val lineLen = end - start
            if (lineLen == 0 || text[start] != ':') {
                problems.add(Problem(lineIdx, ProblemKind.BAD_START))
                return@forEachLine
            }

            val hexLen = lineLen - 1
            if (hexLen < 10 || (hexLen and 1) != 0) {
                problems.add(Problem(lineIdx, ProblemKind.BAD_HEX))
                return@forEachLine
            }

            val byteCount = hexLen ushr 1
            var sumBeforeChecksum = 0
            var count = 0
            var addrHi = 0
            var addrLo = 0
            var recType = 0
            var actualChecksum = 0
            var d0 = 0
            var d1 = 0
            var d2 = 0
            var d3 = 0

            for (i in 0 until byteCount) {
                val b = hexByte(text, start + 1 + (i shl 1))
                if (b < 0) {
                    problems.add(Problem(lineIdx, ProblemKind.BAD_HEX))
                    return@forEachLine
                }
                when (i) {
                    0 -> count = b
                    1 -> addrHi = b
                    2 -> addrLo = b
                    3 -> recType = b
                    4 -> d0 = b
                    5 -> d1 = b
                    6 -> d2 = b
                    7 -> d3 = b
                }
                if (i < byteCount - 1) {
                    sumBeforeChecksum += b
                } else {
                    actualChecksum = b
                }
            }

            val actualDataLen = byteCount - 5
            if (actualDataLen != count) {
                problems.add(Problem(lineIdx, ProblemKind.BAD_LENGTH, expected = count, actual = actualDataLen))
                return@forEachLine
            }

            val expectedChecksum = (-sumBeforeChecksum) and 0xFF
            if (actualChecksum != expectedChecksum) {
                problems.add(
                    Problem(
                        lineIdx,
                        ProblemKind.BAD_CHECKSUM,
                        expected = expectedChecksum,
                        actual = actualChecksum,
                    )
                )
            }

            when (recType) {
                0x00 -> {
                    if (count > 0) {
                        val offset = ((addrHi shl 8) or addrLo).toLong()
                        val dataStart = baseAddress + offset
                        if (tracker.add(dataStart, dataStart + count.toLong(), lineIdx)) {
                            problems.add(Problem(lineIdx, ProblemKind.OVERLAP))
                        }
                    }
                }
                0x01 -> {
                    if (count != 0) {
                        problems.add(Problem(lineIdx, ProblemKind.BAD_TYPE))
                    } else {
                        eofSeen = true
                    }
                }
                0x02 -> {
                    if (count != 2) {
                        problems.add(Problem(lineIdx, ProblemKind.BAD_TYPE))
                    } else {
                        val value = ((d0 shl 8) or d1).toLong()
                        baseAddress = value * 16L
                    }
                }
                0x03 -> {
                    if (count != 4) {
                        problems.add(Problem(lineIdx, ProblemKind.BAD_TYPE))
                    } else {
                        val cs = ((d0 shl 8) or d1).toLong()
                        val ip = ((d2 shl 8) or d3).toLong()
                        startAddress = cs * 16L + ip
                        startAddressLine = lineIdx
                    }
                }
                0x04 -> {
                    if (count != 2) {
                        problems.add(Problem(lineIdx, ProblemKind.BAD_TYPE))
                    } else {
                        val value = ((d0 shl 8) or d1).toLong()
                        baseAddress = value shl 16
                    }
                }
                0x05 -> {
                    if (count != 4) {
                        problems.add(Problem(lineIdx, ProblemKind.BAD_TYPE))
                    } else {
                        startAddress = (d0.toLong() shl 24) or
                            (d1.toLong() shl 16) or
                            (d2.toLong() shl 8) or
                            d3.toLong()
                        startAddressLine = lineIdx
                    }
                }
                else -> {
                    problems.add(Problem(lineIdx, ProblemKind.BAD_TYPE))
                }
            }
        }

        if (lastNonBlankLine >= 0 && !eofSeen) {
            problems.add(Problem(lastNonBlankLine, ProblemKind.MISSING_EOF))
        }

        val locations = tracker.buildLocations()
        val segments = locations.map { it.segment }
        val dataBytes = segments.sumOf { it.endExclusive - it.start }
        return DetailedReport(
            report = Report(
                problems = problems,
                segments = segments,
                dataBytes = dataBytes,
                startAddress = startAddress,
            ),
            segmentLocations = locations,
            startAddressLine = startAddressLine,
        )
    }

    fun fixChecksum(line: String): String? {
        if (line.isEmpty() || line[0] != ':') return null
        val hexLen = line.length - 1
        if (hexLen < 10 || (hexLen and 1) != 0) return null

        val byteCount = hexLen ushr 1
        var sumBeforeChecksum = 0
        var count = 0
        var recType = 0
        var actualChecksum = 0

        for (i in 0 until byteCount) {
            val b = hexByte(line, 1 + (i shl 1))
            if (b < 0) return null
            if (i == 0) count = b
            else if (i == 3) recType = b
            if (i < byteCount - 1) {
                sumBeforeChecksum += b
            } else {
                actualChecksum = b
            }
        }

        val actualDataLen = byteCount - 5
        if (actualDataLen != count) return null

        val validType = when (recType) {
            0x00 -> true
            0x01 -> count == 0
            0x02, 0x04 -> count == 2
            0x03, 0x05 -> count == 4
            else -> false
        }
        if (!validType) return null

        val expectedChecksum = (-sumBeforeChecksum) and 0xFF
        if (actualChecksum == expectedChecksum) return line
        return line.substring(0, line.length - 2) + formatHexByteUpper(expectedChecksum)
    }
}
