package tools.testbench.hexsrec

import com.intellij.ide.structureView.TreeBasedStructureViewBuilder
import com.intellij.lang.LanguageStructureViewBuilder
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.command.undo.UndoManager
import com.intellij.openapi.fileEditor.TextEditor
import com.intellij.openapi.fileEditor.impl.text.TextEditorProvider
import com.intellij.openapi.fileTypes.FileTypeManager
import com.intellij.openapi.fileTypes.SyntaxHighlighterFactory
import com.intellij.openapi.options.colors.ColorSettingsPage
import com.intellij.psi.tree.IElementType
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import tools.testbench.hexsrec.core.IntelHex
import tools.testbench.hexsrec.core.SRecord

class HexSrecIdeTest : BasePlatformTestCase() {

    fun testFileTypesRegistered() {
        val ftm = FileTypeManager.getInstance()
        for (ext in listOf("hex", "ihex", "ihx")) {
            val ft = ftm.getFileTypeByExtension(ext)
            assertEquals("Intel HEX", ft.name)
            assertEquals("Intel HEX", ft.displayName)
            assertSame(IntelHexFileType, ft)
        }
        for (ext in listOf("srec", "s19", "s28", "s37", "mot")) {
            val ft = ftm.getFileTypeByExtension(ext)
            assertEquals("Motorola S-record", ft.name)
            assertEquals("Motorola S-record", ft.displayName)
            assertSame(SRecordFileType, ft)
        }
    }

    fun testColorSettingsPage() {
        val page = ColorSettingsPage.EP_NAME.extensionList.find { it.displayName == "HEX & S-record" }
        assertNotNull("Expected ColorSettingsPage 'HEX & S-record'", page)
        page!!
        val keys = page.attributeDescriptors.map { it.key }.toSet()
        assertEquals(
            setOf(
                HexSrecColors.START,
                HexSrecColors.COUNT,
                HexSrecColors.ADDRESS,
                HexSrecColors.TYPE,
                HexSrecColors.DATA,
                HexSrecColors.CHECKSUM,
            ),
            keys,
        )
        assertTrue(page.demoText.contains(":"))
        assertTrue(page.demoText.contains("S"))
    }

    fun testIntelHexHighlightingLexerAndIncrementalSafety() {
        val highlighter = SyntaxHighlighterFactory.getSyntaxHighlighter(IntelHexLanguage, project, null)
        val text = ":020000040800F2\n:00000001FF\nBADLINE"
        val tokens = lexAll(highlighter.highlightingLexer, text)

        assertEquals(
            listOf(
                HexSrecTokenTypes.START to ":",
                HexSrecTokenTypes.COUNT to "02",
                HexSrecTokenTypes.ADDRESS to "0000",
                HexSrecTokenTypes.TYPE to "04",
                HexSrecTokenTypes.DATA to "0800",
                HexSrecTokenTypes.CHECKSUM to "F2",
                HexSrecTokenTypes.NEWLINE to "\n",
                HexSrecTokenTypes.START to ":",
                HexSrecTokenTypes.COUNT to "00",
                HexSrecTokenTypes.ADDRESS to "0000",
                HexSrecTokenTypes.TYPE to "01",
                // count == 0 -> DATA absent
                HexSrecTokenTypes.CHECKSUM to "FF",
                HexSrecTokenTypes.NEWLINE to "\n",
                HexSrecTokenTypes.MALFORMED to "BADLINE",
            ),
            tokens,
        )

        assertEquals(listOf(HexSrecColors.START), highlighter.getTokenHighlights(HexSrecTokenTypes.START).toList())
        assertEquals(listOf(HexSrecColors.COUNT), highlighter.getTokenHighlights(HexSrecTokenTypes.COUNT).toList())
        assertEquals(listOf(HexSrecColors.ADDRESS), highlighter.getTokenHighlights(HexSrecTokenTypes.ADDRESS).toList())
        assertEquals(listOf(HexSrecColors.TYPE), highlighter.getTokenHighlights(HexSrecTokenTypes.TYPE).toList())
        assertEquals(listOf(HexSrecColors.DATA), highlighter.getTokenHighlights(HexSrecTokenTypes.DATA).toList())
        assertEquals(listOf(HexSrecColors.CHECKSUM), highlighter.getTokenHighlights(HexSrecTokenTypes.CHECKSUM).toList())
        assertTrue(highlighter.getTokenHighlights(HexSrecTokenTypes.MALFORMED).isEmpty())
        assertTrue(highlighter.getTokenHighlights(HexSrecTokenTypes.NEWLINE).isEmpty())

        // Incremental restart from line 2 with state 0
        val line2Start = text.indexOf('\n') + 1
        val fromLine2 = lexAll(highlighter.highlightingLexer, text, line2Start)
        assertEquals(tokens.drop(7), fromLine2)
    }

    fun testSRecordHighlightingLexerAndIncrementalSafety() {
        val highlighter = SyntaxHighlighterFactory.getSyntaxHighlighter(SRecordLanguage, project, null)
        val text = "S1050000AABB95\nS9030000FC\nS4030000FC"
        val tokens = lexAll(highlighter.highlightingLexer, text)

        assertEquals(
            listOf(
                HexSrecTokenTypes.START to "S",
                HexSrecTokenTypes.TYPE to "1",
                HexSrecTokenTypes.COUNT to "05",
                HexSrecTokenTypes.ADDRESS to "0000",
                HexSrecTokenTypes.DATA to "AABB",
                HexSrecTokenTypes.CHECKSUM to "95",
                HexSrecTokenTypes.NEWLINE to "\n",
                HexSrecTokenTypes.START to "S",
                HexSrecTokenTypes.TYPE to "9",
                HexSrecTokenTypes.COUNT to "03",
                HexSrecTokenTypes.ADDRESS to "0000",
                // no data bytes -> DATA absent
                HexSrecTokenTypes.CHECKSUM to "FC",
                HexSrecTokenTypes.NEWLINE to "\n",
                HexSrecTokenTypes.MALFORMED to "S4030000FC",
            ),
            tokens,
        )

        val line2Start = text.indexOf('\n') + 1
        val fromLine2 = lexAll(highlighter.highlightingLexer, text, line2Start)
        assertEquals(tokens.drop(7), fromLine2)
    }

    fun testValidFilesProduceNoWarningsOrErrors() {
        myFixture.configureByText(
            "firmware.hex",
            ":020000040800F2\n:0400000001020304F2\n:00000001FF\n",
        )
        val hexHighlights = myFixture.doHighlighting(HighlightSeverity.WARNING)
        assertTrue("Expected no warnings/errors, got $hexHighlights", hexHighlights.isEmpty())

        myFixture.configureByText(
            "firmware.srec",
            "S00600004844521B\nS1050000AABB95\nS5030001FB\nS9030000FC\n",
        )
        val srecHighlights = myFixture.doHighlighting(HighlightSeverity.WARNING)
        assertTrue("Expected no warnings/errors, got $srecHighlights", srecHighlights.isEmpty())
    }

    fun testIntelHexAnnotationsMessagesSeveritiesAndRanges() {
        val text = listOf(
            "BAD",                     // 0: BAD_START
            ":1234",                   // 1: BAD_HEX
            ":04000000AABB00",         // 2: BAD_LENGTH (expected 04, actual 2)
            ":020000000102FA",         // 3: BAD_CHECKSUM (expected FB, found FA)
            ":020000000102FB",         // 4: OVERLAP
            ":00000009F7",             // 5: BAD_TYPE
            ":00000001FF",             // 6: EOF
            ":00000001FF",             // 7: AFTER_EOF
        ).joinToString("\n")
        myFixture.configureByText("errors.hex", text)

        val infos = myFixture.doHighlighting(HighlightSeverity.WARNING)
        val actual = infos.map { Triple(it.severity, it.description, text.substring(it.startOffset, it.endOffset)) }
        assertEquals(
            listOf(
                Triple(HighlightSeverity.ERROR, "Record must start with ':'", "BAD"),
                Triple(HighlightSeverity.ERROR, "Invalid hex digits or odd length", ":1234"),
                Triple(HighlightSeverity.ERROR, "Byte count 04 does not match 2 bytes present", ":04000000AABB00"),
                Triple(HighlightSeverity.ERROR, "Wrong checksum: expected FB, found FA", "FA"),
                Triple(HighlightSeverity.WARNING, "Overlaps addresses written earlier", ":020000000102FB"),
                Triple(HighlightSeverity.ERROR, "Unknown or malformed record type", ":00000009F7"),
                Triple(HighlightSeverity.WARNING, "Data after end record", ":00000001FF"),
            ),
            actual,
        )
    }

    fun testSRecordAnnotationsMessagesSeveritiesAndRanges() {
        val text = listOf(
            "BAD",                     // 0: BAD_START
            "S4030000FC",              // 1: BAD_TYPE
            "S1ZZ",                    // 2: BAD_HEX
            "S1050000AA00",            // 3: BAD_LENGTH
            "S1050000AABB94",          // 4: BAD_CHECKSUM (expected 95, found 94)
            "S5030003F9",              // 5: BAD_COUNT (actual 3, expected 1)
            "S1050002CCDD4F",          // 6: valid data line, triggers MISSING_EOF
        ).joinToString("\n")
        myFixture.configureByText("errors.srec", text)

        val infos = myFixture.doHighlighting(HighlightSeverity.WARNING)
        val actual = infos.map { Triple(it.severity, it.description, text.substring(it.startOffset, it.endOffset)) }
        assertEquals(
            listOf(
                Triple(HighlightSeverity.ERROR, "Record must start with 'S'", "BAD"),
                Triple(HighlightSeverity.ERROR, "Unknown or malformed record type", "S4030000FC"),
                Triple(HighlightSeverity.ERROR, "Invalid hex digits or odd length", "S1ZZ"),
                Triple(HighlightSeverity.ERROR, "Byte count 05 does not match 4 bytes present", "S1050000AA00"),
                Triple(HighlightSeverity.ERROR, "Wrong checksum: expected 95, found 94", "94"),
                Triple(HighlightSeverity.ERROR, "Record count says 3, file has 1 data records", "S5030003F9"),
                Triple(HighlightSeverity.WARNING, "Missing end record", "S1050002CCDD4F"),
            ),
            actual,
        )
    }

    fun testFixChecksumQuickFixAndUndoIntelHex() {
        myFixture.configureByText(
            "fix.hex",
            ":020000040a00<caret>00\n:00000001FF\n",
        )
        myFixture.doHighlighting()
        val fix = myFixture.findSingleIntention("Fix checksum")
        assertEquals("Fix checksum", fix.text)
        assertEquals("Fix checksum", fix.familyName)

        myFixture.launchAction(fix)
        myFixture.checkResult(":020000040a00F0\n:00000001FF\n")
        assertTrue(myFixture.doHighlighting(HighlightSeverity.WARNING).isEmpty())

        // Undo in one command
        val textEditor: TextEditor = TextEditorProvider.getInstance().getTextEditor(myFixture.editor)
        val undoManager = UndoManager.getInstance(project)
        assertTrue(undoManager.isUndoAvailable(textEditor))
        undoManager.undo(textEditor)
        myFixture.checkResult(":020000040a0000\n:00000001FF\n")
    }

    fun testFixChecksumQuickFixSRecord() {
        myFixture.configureByText(
            "fix.srec",
            "S1050000aabb<caret>00\nS9030000FC\n",
        )
        myFixture.doHighlighting()
        val fix = myFixture.findSingleIntention("Fix checksum")
        assertEquals("Fix checksum", fix.text)
        assertEquals("Fix checksum", fix.familyName)

        myFixture.launchAction(fix)
        myFixture.checkResult("S1050000aabb95\nS9030000FC\n")
        assertTrue(myFixture.doHighlighting(HighlightSeverity.WARNING).isEmpty())
    }

    fun testStructureViewIntelHexAndSRecord() {
        val hexFile = myFixture.configureByText(
            "map.hex",
            listOf(
                ":020000040800F2",
                IntelHex.fixChecksum(":040000000102030400")!!,
                IntelHex.fixChecksum(":04001000AABBCCDD00")!!,
                IntelHex.fixChecksum(":04000005080001D100")!!,
                ":00000001FF",
            ).joinToString("\n"),
        )
        val hexBuilder = LanguageStructureViewBuilder.getInstance().getStructureViewBuilder(hexFile)
        assertTrue(hexBuilder is TreeBasedStructureViewBuilder)
        val hexModel = (hexBuilder as TreeBasedStructureViewBuilder).createStructureViewModel(myFixture.editor)
        try {
            val labels = hexModel.root.children.map { it.presentation.presentableText }
            assertEquals(
                listOf(
                    "0x08000000\u20130x08000003 (4 bytes)",
                    "0x08000010\u20130x08000013 (4 bytes)",
                    "Start address 0x080001D1",
                ),
                labels,
            )
        } finally {
            hexModel.dispose()
        }

        val srecFile = myFixture.configureByText(
            "map.mot",
            listOf(
                "S00600004844521B",
                SRecord.fixChecksum("S1050020AABB00")!!,
                SRecord.fixChecksum("S1050022CCDD00")!!,
                SRecord.fixChecksum("S903002000")!!,
            ).joinToString("\n"),
        )
        val srecBuilder = LanguageStructureViewBuilder.getInstance().getStructureViewBuilder(srecFile)
        assertTrue(srecBuilder is TreeBasedStructureViewBuilder)
        val srecModel = (srecBuilder as TreeBasedStructureViewBuilder).createStructureViewModel(myFixture.editor)
        try {
            val labels = srecModel.root.children.map { it.presentation.presentableText }
            assertEquals(
                listOf(
                    "0x00000020\u20130x00000023 (4 bytes)",
                    "Start address 0x00000020",
                ),
                labels,
            )
        } finally {
            srecModel.dispose()
        }
    }

    private fun lexAll(
        lexer: com.intellij.lexer.Lexer,
        text: String,
        startOffset: Int = 0,
    ): List<Pair<IElementType?, String>> {
        val result = mutableListOf<Pair<IElementType?, String>>()
        lexer.start(text, startOffset, text.length, 0)
        while (lexer.tokenType != null) {
            result.add(lexer.tokenType to text.substring(lexer.tokenStart, lexer.tokenEnd))
            lexer.advance()
        }
        return result
    }
}
