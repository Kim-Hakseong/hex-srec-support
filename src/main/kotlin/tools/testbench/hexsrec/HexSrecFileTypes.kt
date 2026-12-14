package tools.testbench.hexsrec

import com.intellij.lang.Language
import com.intellij.openapi.fileTypes.LanguageFileType
import com.intellij.openapi.util.IconLoader
import tools.testbench.hexsrec.core.DetailedReport
import tools.testbench.hexsrec.core.IntelHex
import tools.testbench.hexsrec.core.Report
import tools.testbench.hexsrec.core.SRecord
import javax.swing.Icon

object HexSrecIcons {
    val INTEL_HEX: Icon = IconLoader.getIcon("/icons/intelHex.svg", HexSrecIcons::class.java)
    val S_RECORD: Icon = IconLoader.getIcon("/icons/sRecord.svg", HexSrecIcons::class.java)
}

object IntelHexLanguage : Language("Intel HEX") {
    private fun readResolve(): Any = IntelHexLanguage
    override fun getDisplayName(): String = "Intel HEX"
}

object SRecordLanguage : Language("Motorola S-record") {
    private fun readResolve(): Any = SRecordLanguage
    override fun getDisplayName(): String = "Motorola S-record"
}

object IntelHexFileType : LanguageFileType(IntelHexLanguage) {
    override fun getName(): String = "Intel HEX"
    override fun getDisplayName(): String = "Intel HEX"
    override fun getDescription(): String = "Intel HEX firmware image"
    override fun getDefaultExtension(): String = "hex"
    override fun getIcon(): Icon = HexSrecIcons.INTEL_HEX
}

object SRecordFileType : LanguageFileType(SRecordLanguage) {
    override fun getName(): String = "Motorola S-record"
    override fun getDisplayName(): String = "Motorola S-record"
    override fun getDescription(): String = "Motorola S-record firmware image"
    override fun getDefaultExtension(): String = "srec"
    override fun getIcon(): Icon = HexSrecIcons.S_RECORD
}

internal enum class HexSrecFormat(val language: Language) {
    INTEL_HEX(IntelHexLanguage),
    S_RECORD(SRecordLanguage);

    fun analyze(text: String): Report = when (this) {
        INTEL_HEX -> IntelHex.analyze(text)
        S_RECORD -> SRecord.analyze(text)
    }

    fun analyzeDetailed(text: String): DetailedReport = when (this) {
        INTEL_HEX -> IntelHex.analyzeDetailed(text)
        S_RECORD -> SRecord.analyzeDetailed(text)
    }

    fun fixChecksum(line: String): String? = when (this) {
        INTEL_HEX -> IntelHex.fixChecksum(line)
        S_RECORD -> SRecord.fixChecksum(line)
    }

    fun badStartMessage(): String = when (this) {
        INTEL_HEX -> "Record must start with ':'"
        S_RECORD -> "Record must start with 'S'"
    }

    companion object {
        fun fromLanguage(language: Language): HexSrecFormat? = when (language) {
            IntelHexLanguage -> INTEL_HEX
            SRecordLanguage -> S_RECORD
            else -> null
        }
    }
}
