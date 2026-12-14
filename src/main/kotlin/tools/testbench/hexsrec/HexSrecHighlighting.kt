package tools.testbench.hexsrec

import com.intellij.lexer.Lexer
import com.intellij.lexer.LexerBase
import com.intellij.openapi.editor.DefaultLanguageHighlighterColors
import com.intellij.openapi.editor.colors.TextAttributesKey
import com.intellij.openapi.editor.colors.TextAttributesKey.createTextAttributesKey
import com.intellij.openapi.fileTypes.SyntaxHighlighter
import com.intellij.openapi.fileTypes.SyntaxHighlighterBase
import com.intellij.openapi.fileTypes.SyntaxHighlighterFactory
import com.intellij.openapi.options.colors.AttributesDescriptor
import com.intellij.openapi.options.colors.ColorDescriptor
import com.intellij.openapi.options.colors.ColorSettingsPage
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.tree.IElementType
import tools.testbench.hexsrec.core.SRecord
import tools.testbench.hexsrec.core.hexByte
import tools.testbench.hexsrec.core.hexDigit
import javax.swing.Icon

object HexSrecColors {
    val START: TextAttributesKey =
        createTextAttributesKey("HEXSREC_START", DefaultLanguageHighlighterColors.OPERATION_SIGN)
    val COUNT: TextAttributesKey =
        createTextAttributesKey("HEXSREC_COUNT", DefaultLanguageHighlighterColors.NUMBER)
    val ADDRESS: TextAttributesKey =
        createTextAttributesKey("HEXSREC_ADDRESS", DefaultLanguageHighlighterColors.CONSTANT)
    val TYPE: TextAttributesKey =
        createTextAttributesKey("HEXSREC_TYPE", DefaultLanguageHighlighterColors.KEYWORD)
    val DATA: TextAttributesKey =
        createTextAttributesKey("HEXSREC_DATA", DefaultLanguageHighlighterColors.STRING)
    val CHECKSUM: TextAttributesKey =
        createTextAttributesKey("HEXSREC_CHECKSUM", DefaultLanguageHighlighterColors.METADATA)
}

internal enum class LexerMode {
    INTEL_HEX,
    S_RECORD,
    BOTH_PREVIEW,
}

internal class HexSrecHighlightingLexer(private val mode: LexerMode) : LexerBase() {
    private var buffer: CharSequence = ""
    private var endOffset: Int = 0
    private var tokenStart: Int = 0
    private var tokenEnd: Int = 0
    private var tokenType: IElementType? = null
    private var state: Int = 0

    private val lineStarts = IntArray(7)
    private val lineEnds = IntArray(7)
    private val lineTypes = arrayOfNulls<IElementType>(7)
    private var lineCount = 0
    private var lineIndex = 0

    override fun start(buffer: CharSequence, startOffset: Int, endOffset: Int, initialState: Int) {
        this.buffer = buffer
        this.endOffset = endOffset
        this.tokenStart = startOffset
        this.tokenEnd = startOffset
        this.tokenType = null
        this.state = 0
        this.lineCount = 0
        this.lineIndex = 0
        advance()
    }

    override fun getState(): Int = state
    override fun getTokenType(): IElementType? = tokenType
    override fun getTokenStart(): Int = tokenStart
    override fun getTokenEnd(): Int = tokenEnd
    override fun getBufferSequence(): CharSequence = buffer
    override fun getBufferEnd(): Int = endOffset

    override fun advance() {
        if (lineIndex < lineCount) {
            tokenStart = lineStarts[lineIndex]
            tokenEnd = lineEnds[lineIndex]
            tokenType = lineTypes[lineIndex]
            state = lineIndex
            lineIndex++
            return
        }

        val pos = tokenEnd
        if (pos >= endOffset) {
            tokenStart = endOffset
            tokenEnd = endOffset
            tokenType = null
            state = 0
            return
        }

        val ch = buffer[pos]
        if (ch == '\r' || ch == '\n') {
            val nlEnd = if (ch == '\r' && pos + 1 < endOffset && buffer[pos + 1] == '\n') {
                pos + 2
            } else {
                pos + 1
            }
            tokenStart = pos
            tokenEnd = nlEnd
            tokenType = HexSrecTokenTypes.NEWLINE
            state = 0
            return
        }

        var lineEnd = pos
        while (lineEnd < endOffset) {
            val c = buffer[lineEnd]
            if (c == '\r' || c == '\n') break
            lineEnd++
        }

        lineCount = 0
        lineIndex = 0
        tokenizeLine(pos, lineEnd)

        tokenStart = lineStarts[0]
        tokenEnd = lineEnds[0]
        tokenType = lineTypes[0]
        state = 0
        lineIndex = 1
    }

    private fun emit(start: Int, end: Int, type: IElementType) {
        lineStarts[lineCount] = start
        lineEnds[lineCount] = end
        lineTypes[lineCount] = type
        lineCount++
    }

    private fun tokenizeLine(pos: Int, lineEnd: Int) {
        val parsed = when (mode) {
            LexerMode.INTEL_HEX -> tryTokenizeIntelHex(pos, lineEnd)
            LexerMode.S_RECORD -> tryTokenizeSRecord(pos, lineEnd)
            LexerMode.BOTH_PREVIEW -> tryTokenizeIntelHex(pos, lineEnd) || tryTokenizeSRecord(pos, lineEnd)
        }
        if (!parsed) {
            lineCount = 0
            emit(pos, lineEnd, HexSrecTokenTypes.MALFORMED)
        }
    }

    private fun tryTokenizeIntelHex(pos: Int, lineEnd: Int): Boolean {
        val lineLen = lineEnd - pos
        if (lineLen < 11 || buffer[pos] != ':') return false
        val hexLen = lineLen - 1
        if ((hexLen and 1) != 0) return false
        for (i in pos + 1 until lineEnd) {
            if (hexDigit(buffer[i]) < 0) return false
        }
        val count = hexByte(buffer, pos + 1)
        val actualDataLen = (hexLen ushr 1) - 5
        if (actualDataLen != count) return false

        emit(pos, pos + 1, HexSrecTokenTypes.START)
        emit(pos + 1, pos + 3, HexSrecTokenTypes.COUNT)
        emit(pos + 3, pos + 7, HexSrecTokenTypes.ADDRESS)
        emit(pos + 7, pos + 9, HexSrecTokenTypes.TYPE)
        if (count > 0) {
            emit(pos + 9, lineEnd - 2, HexSrecTokenTypes.DATA)
        }
        emit(lineEnd - 2, lineEnd, HexSrecTokenTypes.CHECKSUM)
        return true
    }

    private fun tryTokenizeSRecord(pos: Int, lineEnd: Int): Boolean {
        val lineLen = lineEnd - pos
        if (lineLen < 6 || buffer[pos] != 'S') return false
        val addrLen = SRecord.addressLength(buffer[pos + 1])
        if (addrLen < 0) return false
        val hexLen = lineLen - 2
        if ((hexLen and 1) != 0) return false
        for (i in pos + 2 until lineEnd) {
            if (hexDigit(buffer[i]) < 0) return false
        }
        val count = hexByte(buffer, pos + 2)
        val bytesAfterCount = (hexLen ushr 1) - 1
        if (count != bytesAfterCount || count < addrLen + 1) return false

        val addrEnd = pos + 4 + (addrLen shl 1)
        val checksumStart = lineEnd - 2
        emit(pos, pos + 1, HexSrecTokenTypes.START)
        emit(pos + 1, pos + 2, HexSrecTokenTypes.TYPE)
        emit(pos + 2, pos + 4, HexSrecTokenTypes.COUNT)
        emit(pos + 4, addrEnd, HexSrecTokenTypes.ADDRESS)
        if (addrEnd < checksumStart) {
            emit(addrEnd, checksumStart, HexSrecTokenTypes.DATA)
        }
        emit(checksumStart, lineEnd, HexSrecTokenTypes.CHECKSUM)
        return true
    }
}

internal class HexSrecSyntaxHighlighter(private val mode: LexerMode) : SyntaxHighlighterBase() {
    override fun getHighlightingLexer(): Lexer = HexSrecHighlightingLexer(mode)

    override fun getTokenHighlights(tokenType: IElementType): Array<TextAttributesKey> = when (tokenType) {
        HexSrecTokenTypes.START -> START_KEYS
        HexSrecTokenTypes.COUNT -> COUNT_KEYS
        HexSrecTokenTypes.ADDRESS -> ADDRESS_KEYS
        HexSrecTokenTypes.TYPE -> TYPE_KEYS
        HexSrecTokenTypes.DATA -> DATA_KEYS
        HexSrecTokenTypes.CHECKSUM -> CHECKSUM_KEYS
        else -> TextAttributesKey.EMPTY_ARRAY
    }

    companion object {
        private val START_KEYS = arrayOf(HexSrecColors.START)
        private val COUNT_KEYS = arrayOf(HexSrecColors.COUNT)
        private val ADDRESS_KEYS = arrayOf(HexSrecColors.ADDRESS)
        private val TYPE_KEYS = arrayOf(HexSrecColors.TYPE)
        private val DATA_KEYS = arrayOf(HexSrecColors.DATA)
        private val CHECKSUM_KEYS = arrayOf(HexSrecColors.CHECKSUM)
    }
}

class IntelHexSyntaxHighlighterFactory : SyntaxHighlighterFactory() {
    override fun getSyntaxHighlighter(project: Project?, virtualFile: VirtualFile?): SyntaxHighlighter =
        HexSrecSyntaxHighlighter(LexerMode.INTEL_HEX)
}

class SRecordSyntaxHighlighterFactory : SyntaxHighlighterFactory() {
    override fun getSyntaxHighlighter(project: Project?, virtualFile: VirtualFile?): SyntaxHighlighter =
        HexSrecSyntaxHighlighter(LexerMode.S_RECORD)
}

class HexSrecColorSettingsPage : ColorSettingsPage {
    override fun getDisplayName(): String = "HEX & S-record"
    override fun getIcon(): Icon = HexSrecIcons.INTEL_HEX
    override fun getHighlighter(): SyntaxHighlighter = HexSrecSyntaxHighlighter(LexerMode.BOTH_PREVIEW)
    override fun getAdditionalHighlightingTagToDescriptorMap(): Map<String, TextAttributesKey>? = null
    override fun getAttributeDescriptors(): Array<AttributesDescriptor> = DESCRIPTORS
    override fun getColorDescriptors(): Array<ColorDescriptor> = ColorDescriptor.EMPTY_ARRAY

    override fun getDemoText(): String =
        """
        :020000040800F2
        :1000000000500020D1010008D9010008DB010008E0
        :00000001FF

        S00600004844521B
        S1130000285F245F2212226A000424290008237C2A
        S5030001FB
        S9030000FC
        """.trimIndent()

    companion object {
        private val DESCRIPTORS = arrayOf(
            AttributesDescriptor("Start marker", HexSrecColors.START),
            AttributesDescriptor("Byte count", HexSrecColors.COUNT),
            AttributesDescriptor("Address", HexSrecColors.ADDRESS),
            AttributesDescriptor("Record type", HexSrecColors.TYPE),
            AttributesDescriptor("Data", HexSrecColors.DATA),
            AttributesDescriptor("Checksum", HexSrecColors.CHECKSUM),
        )
    }
}
