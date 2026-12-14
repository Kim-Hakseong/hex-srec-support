package tools.testbench.hexsrec.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SRecordTest {

    @Test
    fun testChecksum() {
        assertEquals(0xFC, SRecord.checksum(byteArrayOf(0x03, 0x00, 0x00)))
        assertEquals(0x1B, SRecord.checksum(byteArrayOf(0x06, 0x00, 0x00, 0x48, 0x44, 0x52)))
        assertEquals(0xFF, SRecord.checksum(ByteArray(0)))
    }

    @Test
    fun testEmptyAndBlank() {
        assertEquals(Report(emptyList(), emptyList(), 0, null), SRecord.analyze(""))
        assertEquals(Report(emptyList(), emptyList(), 0, null), SRecord.analyze("  \r\n\t\n"))
    }

    @Test
    fun testValidAllRecordTypes() {
        val text = listOf(
            "S00600004844521B",
            SRecord.fixChecksum("S1050010AABB00")!!,
            SRecord.fixChecksum("S206000012CCDD00")!!,
            SRecord.fixChecksum("S30780000000EEFF00")!!,
            SRecord.fixChecksum("S503000300")!!,
            SRecord.fixChecksum("S60400000300")!!,
            SRecord.fixChecksum("S7058000000000")!!,
            "",
        ).joinToString("\r\n")

        val report = SRecord.analyze(text)
        assertEquals(emptyList<Problem>(), report.problems)
        assertEquals(
            listOf(
                Segment(0x00000010L, 0x00000014L), // S1 [0x10..0x12) + S2 [0x12..0x14) merged!
                Segment(0x80000000L, 0x80000002L),
            ),
            report.segments,
        )
        assertEquals(6L, report.dataBytes)
        assertEquals(0x80000000L, report.startAddress)
    }

    @Test
    fun testS8AndS9EndRecords() {
        val r8 = SRecord.analyze(
            listOf(
                SRecord.fixChecksum("S206010000AABB00")!!,
                SRecord.fixChecksum("S80401000000")!!,
            ).joinToString("\n")
        )
        assertEquals(emptyList<Problem>(), r8.problems)
        assertEquals(0x010000L, r8.startAddress)

        val r9 = SRecord.analyze(
            listOf(
                SRecord.fixChecksum("S1050000aabb00")!!,
                SRecord.fixChecksum("S903000000")!!,
            ).joinToString("\n")
        )
        assertEquals(emptyList<Problem>(), r9.problems)
        assertEquals(0x0000L, r9.startAddress)
    }

    @Test
    fun testAllProblemKindsAndCheckOrder() {
        val text = listOf(
            "X1050000AABB00",          // 0: BAD_START
            "s1050000AABB00",          // 1: BAD_START (lowercase 's')
            "S",                       // 2: BAD_TYPE
            "S4030000FC",              // 3: BAD_TYPE (S4 disallowed)
            "SXZZ",                    // 4: BAD_TYPE stops before BAD_HEX
            "S103",                    // 5: BAD_HEX (< 4 hex digits after S1)
            "S103000",                 // 6: BAD_HEX (odd)
            "S10300ZZ",                // 7: BAD_HEX (non-hex)
            "S1050000AA00",            // 8: BAD_LENGTH (expected 5, actual 4)
            "S10200FD",                // 9: BAD_LENGTH (count 2 < addrLen 2 + 1)
            "S304000000FB",            // 10: BAD_LENGTH (count 4 < addrLen 4 + 1)
            "S1050000AABB00",          // 11: BAD_CHECKSUM (expected 95, actual 00) — still writes [0, 2) & increments count
            "S1050001CCDD00",          // 12: BAD_CHECKSUM + OVERLAP on [1, 3) & increments count to 2
            "S503000500",              // 13: BAD_CHECKSUM (expected F7, actual 00) + BAD_COUNT (expected 2, actual 5)
            "S903004200",              // 14: BAD_CHECKSUM (expected BA, actual 00) — still sets startAddress & EOF
            "S1050010EEEE00",          // 15: AFTER_EOF
        ).joinToString("\n")

        val report = SRecord.analyze(text)
        assertEquals(
            listOf(
                Problem(0, ProblemKind.BAD_START),
                Problem(1, ProblemKind.BAD_START),
                Problem(2, ProblemKind.BAD_TYPE),
                Problem(3, ProblemKind.BAD_TYPE),
                Problem(4, ProblemKind.BAD_TYPE),
                Problem(5, ProblemKind.BAD_HEX),
                Problem(6, ProblemKind.BAD_HEX),
                Problem(7, ProblemKind.BAD_HEX),
                Problem(8, ProblemKind.BAD_LENGTH, expected = 5, actual = 4),
                Problem(9, ProblemKind.BAD_LENGTH, expected = 2, actual = 2),
                Problem(10, ProblemKind.BAD_LENGTH, expected = 4, actual = 4),
                Problem(11, ProblemKind.BAD_CHECKSUM, expected = 0x95, actual = 0x00),
                Problem(12, ProblemKind.BAD_CHECKSUM, expected = 0x50, actual = 0x00),
                Problem(12, ProblemKind.OVERLAP),
                Problem(13, ProblemKind.BAD_CHECKSUM, expected = 0xF7, actual = 0x00),
                Problem(13, ProblemKind.BAD_COUNT, expected = 2, actual = 5),
                Problem(14, ProblemKind.BAD_CHECKSUM, expected = 0xBA, actual = 0x00),
                Problem(15, ProblemKind.AFTER_EOF),
            ),
            report.problems,
        )
        assertEquals(listOf(Segment(0L, 3L)), report.segments)
        assertEquals(3L, report.dataBytes)
        assertEquals(0x42L, report.startAddress)
    }

    @Test
    fun testMissingEofAtLastNonBlankLine() {
        val text = "S00600004844521B\n" + SRecord.fixChecksum("S1050000AABB00")!! + "\n  \n"
        val report = SRecord.analyze(text)
        assertEquals(listOf(Problem(1, ProblemKind.MISSING_EOF)), report.problems)
    }

    @Test
    fun testFixChecksum() {
        assertEquals("S9030000FC", SRecord.fixChecksum("S903000000"))
        assertEquals("S9030000fc", SRecord.fixChecksum("S9030000fc")) // correct lowercase unchanged
        assertEquals("S1050000aabb95", SRecord.fixChecksum("S1050000aabb00")) // preserves lowercase body
        assertNull(SRecord.fixChecksum("X9030000FC"))
        assertNull(SRecord.fixChecksum("S4030000FC"))
        assertNull(SRecord.fixChecksum("S103"))
        assertNull(SRecord.fixChecksum("S10300ZZ"))
        assertNull(SRecord.fixChecksum("S1050000AA00"))
        assertNull(SRecord.fixChecksum("S10200FD"))
    }
}
