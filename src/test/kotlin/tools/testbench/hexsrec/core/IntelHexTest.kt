package tools.testbench.hexsrec.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntelHexTest {

    @Test
    fun testChecksum() {
        assertEquals(0xFF, IntelHex.checksum(byteArrayOf(0x00, 0x00, 0x00, 0x01)))
        assertEquals(0xF2, IntelHex.checksum(byteArrayOf(0x02, 0x00, 0x00, 0x04, 0x08, 0x00)))
        assertEquals(0x00, IntelHex.checksum(byteArrayOf(0x00, 0x00, 0x00, 0x00)))
        assertEquals(0x00, IntelHex.checksum(ByteArray(0)))
        assertEquals(
            0x40,
            IntelHex.checksum(
                byteArrayOf(
                    0x10, 0x01, 0x00, 0x00,
                    0x21, 0x46, 0x01, 0x36, 0x01, 0x21, 0x47, 0x01,
                    0x36, 0x00, 0x7E, 0xFE.toByte(), 0x09, 0xD2.toByte(), 0x19, 0x01,
                )
            )
        )
    }

    @Test
    fun testEmptyAndBlank() {
        assertEquals(Report(emptyList(), emptyList(), 0, null), IntelHex.analyze(""))
        assertEquals(Report(emptyList(), emptyList(), 0, null), IntelHex.analyze("   \r\n\t\n  "))
    }

    @Test
    fun testValidExtendedLinearAndStartLinear() {
        val text = listOf(
            ":020000040800F2",
            ":0400000001020304F2",
            ":0400040005060708DE",
            ":04001000AABBCCDDDE",
            ":040000058000010175",
            ":00000001FF",
            "   ",
        ).joinToString("\r\n")

        val report = IntelHex.analyze(text)
        assertEquals(emptyList<Problem>(), report.problems)
        assertEquals(
            listOf(
                Segment(0x08000000L, 0x08000008L),
                Segment(0x08000010L, 0x08000014L),
            ),
            report.segments,
        )
        assertEquals(12L, report.dataBytes)
        assertEquals(0x80000101L, report.startAddress)
    }

    @Test
    fun testExtendedSegmentAndStartSegmentAndLastStartWins() {
        val line02 = IntelHex.fixChecksum(":02000002123400")!!
        val lineData = IntelHex.fixChecksum(":02001000AABB00")!!
        val line03a = IntelHex.fixChecksum(":040000031000002000")!!
        val line03b = IntelHex.fixChecksum(":040000032000003400")!!
        val text = listOf(line02, lineData, line03a, line03b, ":00000001FF").joinToString("\n")

        val report = IntelHex.analyze(text)
        assertEquals(emptyList<Problem>(), report.problems)
        // base = 0x1234 * 16 = 0x12340; offset = 0x10 -> 0x12350..0x12352
        assertEquals(listOf(Segment(0x12350L, 0x12352L)), report.segments)
        assertEquals(2L, report.dataBytes)
        // CS=0x2000, IP=0x0034 -> 0x2000 * 16 + 0x34 = 0x20034
        assertEquals(0x20034L, report.startAddress)
    }

    @Test
    fun testNo16BitWrapAndLowercaseHex() {
        val data = IntelHex.fixChecksum(":04fffc00aabbccdd00")!!
        val text = "$data\n:00000001ff"
        val report = IntelHex.analyze(text)
        assertEquals(emptyList<Problem>(), report.problems)
        assertEquals(listOf(Segment(0xFFFCL, 0x10000L)), report.segments)
        assertEquals(4L, report.dataBytes)
    }

    @Test
    fun testAllProblemKindsAndCheckOrder() {
        val text = listOf(
            "00000001FF",              // 0: BAD_START
            ":00000001F",              // 1: BAD_HEX (odd)
            ":00000001",               // 2: BAD_HEX (< 10 hex digits)
            ":00000001ZZ",             // 3: BAD_HEX (non-hex)
            ":04000000AABB00",         // 4: BAD_LENGTH (expected 4, actual 2)
            ":020000000102FA",         // 5: BAD_CHECKSUM (expected FB, actual FA) — still contributes [0, 2)
            ":020001000304F4",         // 6: BAD_CHECKSUM (expected F6, actual F4) + OVERLAP on [1, 3)
            ":0100000900F5",           // 7: BAD_CHECKSUM (expected F6, actual F5) + BAD_TYPE
            ":0100000100FE",           // 8: BAD_TYPE (EOF with count 1; does NOT trigger EOF)
            ":00000001FE",             // 9: BAD_CHECKSUM (expected FF, actual FE) — still counts as EOF!
            "not even a record",       // 10: AFTER_EOF (not otherwise analysed)
            "   ",                     // 11: blank after EOF (ignored)
        ).joinToString("\n")

        val report = IntelHex.analyze(text)
        assertEquals(
            listOf(
                Problem(0, ProblemKind.BAD_START),
                Problem(1, ProblemKind.BAD_HEX),
                Problem(2, ProblemKind.BAD_HEX),
                Problem(3, ProblemKind.BAD_HEX),
                Problem(4, ProblemKind.BAD_LENGTH, expected = 4, actual = 2),
                Problem(5, ProblemKind.BAD_CHECKSUM, expected = 0xFB, actual = 0xFA),
                Problem(6, ProblemKind.BAD_CHECKSUM, expected = 0xF6, actual = 0xF4),
                Problem(6, ProblemKind.OVERLAP),
                Problem(7, ProblemKind.BAD_CHECKSUM, expected = 0xF6, actual = 0xF5),
                Problem(7, ProblemKind.BAD_TYPE),
                Problem(8, ProblemKind.BAD_TYPE),
                Problem(9, ProblemKind.BAD_CHECKSUM, expected = 0xFF, actual = 0xFE),
                Problem(10, ProblemKind.AFTER_EOF),
            ),
            report.problems,
        )
        // Line 5 wrote [0, 2) and line 6 wrote [1, 3) -> merged [0, 3) = 3 bytes
        assertEquals(listOf(Segment(0L, 3L)), report.segments)
        assertEquals(3L, report.dataBytes)
    }

    @Test
    fun testMissingEofAtLastNonBlankLine() {
        val text = listOf(
            ":020000000102FB",
            "   ",
            "",
        ).joinToString("\n")
        val report = IntelHex.analyze(text)
        assertEquals(listOf(Problem(0, ProblemKind.MISSING_EOF)), report.problems)
    }

    @Test
    fun testOverlapBridgingMultipleSegmentsReportsOncePerLine() {
        val r1 = IntelHex.fixChecksum(":02000000AAAA00")!!
        val r2 = IntelHex.fixChecksum(":02000400BBBB00")!!
        val r3 = IntelHex.fixChecksum(":06000000CCCCCCCCCCCC00")!! // overlaps both [0,2) and [4,6)
        val text = listOf(r1, r2, r3, ":00000001FF").joinToString("\n")

        val report = IntelHex.analyze(text)
        assertEquals(listOf(Problem(2, ProblemKind.OVERLAP)), report.problems)
        assertEquals(listOf(Segment(0L, 6L)), report.segments)
        assertEquals(6L, report.dataBytes)
    }

    @Test
    fun testFixChecksum() {
        assertEquals(":00000001FF", IntelHex.fixChecksum(":00000001FE"))
        assertEquals(":00000001ff", IntelHex.fixChecksum(":00000001ff")) // correct lowercase unchanged
        assertEquals(":020000040a00F0", IntelHex.fixChecksum(":020000040a0000")) // preserves lowercase body
        assertNull(IntelHex.fixChecksum("00000001FF"))
        assertNull(IntelHex.fixChecksum(":00000001F"))
        assertNull(IntelHex.fixChecksum(":00000001ZZ"))
        assertNull(IntelHex.fixChecksum(":04000000AABB00"))
        assertNull(IntelHex.fixChecksum(":0000000900"))
        assertNull(IntelHex.fixChecksum(":010000010000"))
    }

    @Test
    fun testLarge4MbFilePerformance() {
        val sb = StringBuilder(4_500_000)
        // ~90,000 lines of 16-byte data records (~4.05 MB)
        var base = 0
        for (block in 0 until 23) {
            val ela = IntelHex.fixChecksum(String.format(":02000004%04X00", base))!!
            sb.append(ela).append('\n')
            for (line in 0 until 4096) {
                val offset = line * 16
                val rec = String.format(":10%04X0000112233445566778899AABBCCDDEEFF00", offset)
                // Compute checksum directly for speed in test setup
                var sum = 0x10 + (offset ushr 8) + (offset and 0xFF) + 0x00 +
                    (0x00 + 0x11 + 0x22 + 0x33 + 0x44 + 0x55 + 0x66 + 0x77 +
                        0x88 + 0x99 + 0xAA + 0xBB + 0xCC + 0xDD + 0xEE + 0xFF)
                val cksum = (-sum) and 0xFF
                sb.append(rec, 0, rec.length - 2)
                sb.append(String.format("%02X", cksum)).append('\n')
            }
            base++
        }
        sb.append(":00000001FF\n")
        val text = sb.toString()
        assertTrue("Expected >= 4 MB test file, got ${text.length}", text.length >= 4_000_000)

        val startNanos = System.nanoTime()
        val report = IntelHex.analyze(text)
        val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L

        assertEquals(emptyList<Problem>(), report.problems)
        assertEquals(1, report.segments.size)
        assertEquals(23L * 4096L * 16L, report.dataBytes)
        assertTrue("4 MB analysis took ${elapsedMs}ms, expected < 3000ms", elapsedMs < 3000L)
    }
}
