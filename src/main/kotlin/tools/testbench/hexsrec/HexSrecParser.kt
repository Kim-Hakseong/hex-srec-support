package tools.testbench.hexsrec

import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.extapi.psi.PsiFileBase
import com.intellij.lang.ASTNode
import com.intellij.lang.Language
import com.intellij.lang.ParserDefinition
import com.intellij.lang.PsiBuilder
import com.intellij.lang.PsiParser
import com.intellij.lexer.Lexer
import com.intellij.lexer.LexerBase
import com.intellij.openapi.fileTypes.FileType
import com.intellij.openapi.project.Project
import com.intellij.psi.FileViewProvider
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.IFileElementType
import com.intellij.psi.tree.TokenSet

object HexSrecTokenTypes {
    val START: IElementType = IElementType("HEXSREC_START", Language.ANY)
    val COUNT: IElementType = IElementType("HEXSREC_COUNT", Language.ANY)
    val ADDRESS: IElementType = IElementType("HEXSREC_ADDRESS", Language.ANY)
    val TYPE: IElementType = IElementType("HEXSREC_TYPE", Language.ANY)
    val DATA: IElementType = IElementType("HEXSREC_DATA", Language.ANY)
    val CHECKSUM: IElementType = IElementType("HEXSREC_CHECKSUM", Language.ANY)
    val MALFORMED: IElementType = IElementType("HEXSREC_MALFORMED", Language.ANY)
    val NEWLINE: IElementType = IElementType("HEXSREC_NEWLINE", Language.ANY)
    val FILE_CONTENT: IElementType = IElementType("HEXSREC_FILE_CONTENT", Language.ANY)
}

class HexSrecFile(
    viewProvider: FileViewProvider,
    language: Language,
    private val fileType: FileType,
) : PsiFileBase(viewProvider, language) {
    override fun getFileType(): FileType = fileType
    override fun toString(): String = "${fileType.name} File"
}

private class WholeFileLexer : LexerBase() {
    private var buffer: CharSequence = ""
    private var startOffset = 0
    private var endOffset = 0
    private var tokenType: IElementType? = null

    override fun start(buffer: CharSequence, startOffset: Int, endOffset: Int, initialState: Int) {
        this.buffer = buffer
        this.startOffset = startOffset
        this.endOffset = endOffset
        this.tokenType = if (startOffset < endOffset) HexSrecTokenTypes.FILE_CONTENT else null
    }

    override fun getState(): Int = 0
    override fun getTokenType(): IElementType? = tokenType
    override fun getTokenStart(): Int = startOffset
    override fun getTokenEnd(): Int = endOffset

    override fun advance() {
        startOffset = endOffset
        tokenType = null
    }

    override fun getBufferSequence(): CharSequence = buffer
    override fun getBufferEnd(): Int = endOffset
}

private class WholeFileParser : PsiParser {
    override fun parse(root: IElementType, builder: PsiBuilder): ASTNode {
        val marker = builder.mark()
        while (!builder.eof()) {
            builder.advanceLexer()
        }
        marker.done(root)
        return builder.treeBuilt
    }
}

abstract class BaseHexSrecParserDefinition(
    private val fileNodeType: IFileElementType,
    private val language: Language,
    private val fileType: FileType,
) : ParserDefinition {
    override fun createLexer(project: Project?): Lexer = WholeFileLexer()
    override fun createParser(project: Project?): PsiParser = WholeFileParser()
    override fun getFileNodeType(): IFileElementType = fileNodeType
    override fun getCommentTokens(): TokenSet = TokenSet.EMPTY
    override fun getStringLiteralElements(): TokenSet = TokenSet.EMPTY
    override fun createElement(node: ASTNode): PsiElement = ASTWrapperPsiElement(node)
    override fun createFile(viewProvider: FileViewProvider): PsiFile =
        HexSrecFile(viewProvider, language, fileType)
}

class IntelHexParserDefinition : BaseHexSrecParserDefinition(
    FILE_NODE_TYPE,
    IntelHexLanguage,
    IntelHexFileType,
) {
    companion object {
        val FILE_NODE_TYPE = IFileElementType("INTEL_HEX_FILE", IntelHexLanguage)
    }
}

class SRecordParserDefinition : BaseHexSrecParserDefinition(
    FILE_NODE_TYPE,
    SRecordLanguage,
    SRecordFileType,
) {
    companion object {
        val FILE_NODE_TYPE = IFileElementType("S_RECORD_FILE", SRecordLanguage)
    }
}
