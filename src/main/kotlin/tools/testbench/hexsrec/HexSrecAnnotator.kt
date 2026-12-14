package tools.testbench.hexsrec

import com.intellij.codeInsight.intention.IntentionAction
import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.ExternalAnnotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiFile
import tools.testbench.hexsrec.core.Problem
import tools.testbench.hexsrec.core.ProblemKind
import tools.testbench.hexsrec.core.Report
import java.util.Locale

abstract class HexSrecExternalAnnotator : ExternalAnnotator<String, Report>() {

    internal abstract val format: HexSrecFormat

    override fun collectInformation(file: PsiFile): String? {
        if (file.language != format.language) return null
        return file.text
    }

    override fun collectInformation(file: PsiFile, editor: Editor, hasErrors: Boolean): String? =
        collectInformation(file)

    override fun doAnnotate(collectedInfo: String?): Report? {
        val text = collectedInfo ?: return null
        return format.analyze(text)
    }

    override fun apply(file: PsiFile, annotationResult: Report?, holder: AnnotationHolder) {
        val report = annotationResult ?: return
        if (report.problems.isEmpty()) return

        val text = file.text
        val textLength = text.length
        var currentLine = 0
        var lineStart = 0
        var lineEnd = findLineEnd(text, 0)

        for (problem in report.problems) {
            while (currentLine < problem.line && lineStart <= textLength) {
                val nl = text.indexOf('\n', lineStart)
                if (nl < 0) {
                    lineStart = textLength
                    lineEnd = textLength
                    break
                }
                lineStart = nl + 1
                lineEnd = findLineEnd(text, lineStart)
                currentLine++
            }
            if (currentLine != problem.line) continue

            val range = if (problem.kind == ProblemKind.BAD_CHECKSUM && lineEnd - lineStart >= 2) {
                TextRange(lineEnd - 2, lineEnd)
            } else {
                TextRange(lineStart, lineEnd)
            }

            val severity = severityFor(problem.kind)
            val message = messageFor(problem)
            val builder = holder.newAnnotation(severity, message).range(range)

            if (problem.kind == ProblemKind.BAD_CHECKSUM) {
                val lineText = text.substring(lineStart, lineEnd)
                if (format.fixChecksum(lineText) != null) {
                    builder.withFix(FixChecksumIntention(format, problem.line))
                }
            }

            builder.create()
        }
    }

    private fun findLineEnd(text: String, start: Int): Int {
        val nl = text.indexOf('\n', start)
        val rawEnd = if (nl < 0) text.length else nl
        return if (rawEnd > start && text[rawEnd - 1] == '\r') rawEnd - 1 else rawEnd
    }

    private fun severityFor(kind: ProblemKind): HighlightSeverity = when (kind) {
        ProblemKind.BAD_START,
        ProblemKind.BAD_HEX,
        ProblemKind.BAD_LENGTH,
        ProblemKind.BAD_CHECKSUM,
        ProblemKind.BAD_TYPE,
        ProblemKind.BAD_COUNT,
        -> HighlightSeverity.ERROR

        ProblemKind.MISSING_EOF,
        ProblemKind.AFTER_EOF,
        ProblemKind.OVERLAP,
        -> HighlightSeverity.WARNING
    }

    private fun messageFor(problem: Problem): String = when (problem.kind) {
        ProblemKind.BAD_START -> format.badStartMessage()
        ProblemKind.BAD_HEX -> "Invalid hex digits or odd length"
        ProblemKind.BAD_LENGTH -> String.format(
            Locale.ROOT,
            "Byte count %02X does not match %d bytes present",
            problem.expected ?: 0,
            problem.actual ?: 0,
        )
        ProblemKind.BAD_CHECKSUM -> String.format(
            Locale.ROOT,
            "Wrong checksum: expected %02X, found %02X",
            problem.expected ?: 0,
            problem.actual ?: 0,
        )
        ProblemKind.BAD_TYPE -> "Unknown or malformed record type"
        ProblemKind.BAD_COUNT -> String.format(
            Locale.ROOT,
            "Record count says %d, file has %d data records",
            problem.actual ?: 0,
            problem.expected ?: 0,
        )
        ProblemKind.MISSING_EOF -> "Missing end record"
        ProblemKind.AFTER_EOF -> "Data after end record"
        ProblemKind.OVERLAP -> "Overlaps addresses written earlier"
    }
}

class IntelHexExternalAnnotator : HexSrecExternalAnnotator() {
    override val format: HexSrecFormat = HexSrecFormat.INTEL_HEX
}

class SRecordExternalAnnotator : HexSrecExternalAnnotator() {
    override val format: HexSrecFormat = HexSrecFormat.S_RECORD
}

internal class FixChecksumIntention(
    private val format: HexSrecFormat,
    private val lineIndex: Int,
) : IntentionAction {

    override fun getText(): String = "Fix checksum"

    override fun getFamilyName(): String = "Fix checksum"

    override fun isAvailable(project: Project, editor: Editor?, file: PsiFile?): Boolean {
        if (file == null || file.language != format.language) return false
        val document = editor?.document ?: PsiDocumentManager.getInstance(project).getDocument(file) ?: return false
        if (lineIndex < 0 || lineIndex >= document.lineCount) return false
        val start = document.getLineStartOffset(lineIndex)
        val end = document.getLineEndOffset(lineIndex)
        val lineText = document.getText(TextRange(start, end))
        val fixed = format.fixChecksum(lineText) ?: return false
        return fixed != lineText
    }

    override fun invoke(project: Project, editor: Editor?, file: PsiFile?) {
        if (file == null) return
        val document = editor?.document ?: PsiDocumentManager.getInstance(project).getDocument(file) ?: return
        if (lineIndex < 0 || lineIndex >= document.lineCount) return
        val start = document.getLineStartOffset(lineIndex)
        val end = document.getLineEndOffset(lineIndex)
        val lineText = document.getText(TextRange(start, end))
        val fixed = format.fixChecksum(lineText) ?: return
        if (fixed == lineText) return

        WriteCommandAction.writeCommandAction(project, file)
            .withName("Fix checksum")
            .run<RuntimeException> {
                document.replaceString(start, end, fixed)
            }
    }

    override fun startInWriteAction(): Boolean = false
}
