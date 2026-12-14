package tools.testbench.hexsrec.core

object SRecord {

    fun checksum(bytes: ByteArray): Int {
        var sum = 0
        for (b in bytes) {
            sum += b.toInt() and 0xFF
        }
        return 0xFF - (sum and 0xFF)
    }

    fun analyze(text: String): Report = analyzeDetailed(text).report

    internal fun addressLength(typeDigit: Char): Int = when (typeDigit) {
        '0', '1', '5', '9' -> 2
        '2', '6', '8' -> 3
        '3', '7' -> 4
        else -> -1
    }

    internal fun analyzeDetailed(text: String): DetailedReport {
        val problems = mutableListOf<Problem>()
        val tracker = SegmentTracker()
        var dataRecordCount = 0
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
            if (lineLen == 0 || text[start] != 'S') {
                problems.add(Problem(lineIdx, ProblemKind.BAD_START))
                return@forEachLine
            }

            if (lineLen < 2) {
                problems.add(Problem(lineIdx, ProblemKind.BAD_TYPE))
                return@forEachLine
            }

            val typeChar = text[start + 1]
            val addrLen = addressLength(typeChar)
            if (addrLen < 0) {
                problems.add(Problem(lineIdx, ProblemKind.BAD_TYPE))
                return@forEachLine
            }

            val hexLen = lineLen - 2
            if (hexLen < 4 || (hexLen and 1) != 0) {
                problems.add(Problem(lineIdx, ProblemKind.BAD_HEX))
                return@forEachLine
            }

            val byteCount = hexLen ushr 1
            var sumBeforeChecksum = 0
            var count = 0
            var address = 0L
            var actualChecksum = 0

            for (i in 0 until byteCount) {
                val b = hexByte(text, start + 2 + (i shl 1))
                if (b < 0) {
                    problems.add(Problem(lineIdx, ProblemKind.BAD_HEX))
                    return@forEachLine
                }
                if (i == 0) {
                    count = b
                } else if (i <= addrLen && i < byteCount - 1) {
                    address = (address shl 8) or b.toLong()
                }
                if (i < byteCount - 1) {
                    sumBeforeChecksum += b
                } else {
                    actualChecksum = b
                }
            }

            val bytesAfterCount = byteCount - 1
            if (count != bytesAfterCount || count < addrLen + 1) {
                problems.add(
                    Problem(
                        lineIdx,
                        ProblemKind.BAD_LENGTH,
                        expected = count,
                        actual = bytesAfterCount,
                    )
                )
                return@forEachLine
            }

            val expectedChecksum = 0xFF - (sumBeforeChecksum and 0xFF)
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

            when (typeChar) {
                '0' -> {
                    // Header record: ignored
                }
                '1', '2', '3' -> {
                    dataRecordCount++
                    val dataLen = count - addrLen - 1
                    if (dataLen > 0) {
                        if (tracker.add(address, address + dataLen.toLong(), lineIdx)) {
                            problems.add(Problem(lineIdx, ProblemKind.OVERLAP))
                        }
                    }
                }
                '5', '6' -> {
                    if (address != dataRecordCount.toLong()) {
                        problems.add(
                            Problem(
                                lineIdx,
                                ProblemKind.BAD_COUNT,
                                expected = dataRecordCount,
                                actual = address.toInt(),
                            )
                        )
                    }
                }
                '7', '8', '9' -> {
                    startAddress = address
                    startAddressLine = lineIdx
                    eofSeen = true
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
        if (line.isEmpty() || line[0] != 'S') return null
        if (line.length < 2) return null
        val addrLen = addressLength(line[1])
        if (addrLen < 0) return null

        val hexLen = line.length - 2
        if (hexLen < 4 || (hexLen and 1) != 0) return null

        val byteCount = hexLen ushr 1
        var sumBeforeChecksum = 0
        var count = 0
        var actualChecksum = 0

        for (i in 0 until byteCount) {
            val b = hexByte(line, 2 + (i shl 1))
            if (b < 0) return null
            if (i == 0) count = b
            if (i < byteCount - 1) {
                sumBeforeChecksum += b
            } else {
                actualChecksum = b
            }
        }

        val bytesAfterCount = byteCount - 1
        if (count != bytesAfterCount || count < addrLen + 1) return null

        val expectedChecksum = 0xFF - (sumBeforeChecksum and 0xFF)
        if (actualChecksum == expectedChecksum) return line
        return line.substring(0, line.length - 2) + formatHexByteUpper(expectedChecksum)
    }
}
