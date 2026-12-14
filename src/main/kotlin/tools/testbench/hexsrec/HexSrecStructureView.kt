package tools.testbench.hexsrec

import com.intellij.icons.AllIcons
import com.intellij.ide.projectView.PresentationData
import com.intellij.ide.structureView.StructureViewBuilder
import com.intellij.ide.structureView.StructureViewModel
import com.intellij.ide.structureView.StructureViewModelBase
import com.intellij.ide.structureView.StructureViewTreeElement
import com.intellij.ide.structureView.TreeBasedStructureViewBuilder
import com.intellij.ide.util.treeView.smartTree.TreeElement
import com.intellij.lang.PsiStructureViewFactory
import com.intellij.navigation.ItemPresentation
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.fileEditor.OpenFileDescriptor
import com.intellij.psi.PsiFile
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import tools.testbench.hexsrec.core.DetailedReport
import java.util.Locale
import javax.swing.Icon

class HexSrecStructureViewFactory : PsiStructureViewFactory {
    override fun getStructureViewBuilder(psiFile: PsiFile): StructureViewBuilder? {
        if (HexSrecFormat.fromLanguage(psiFile.language) == null) return null
        return object : TreeBasedStructureViewBuilder() {
            override fun createStructureViewModel(editor: Editor?): StructureViewModel =
                HexSrecStructureViewModel(psiFile, editor)
        }
    }
}

private class HexSrecStructureViewModel(
    psiFile: PsiFile,
    editor: Editor?,
) : StructureViewModelBase(psiFile, editor, HexSrecFileStructureViewElement(psiFile)),
    StructureViewModel.ElementInfoProvider {

    override fun isAlwaysShowsPlus(element: StructureViewTreeElement): Boolean = false

    override fun isAlwaysLeaf(element: StructureViewTreeElement): Boolean =
        element !is HexSrecFileStructureViewElement
}

private class HexSrecFileStructureViewElement(
    private val psiFile: PsiFile,
) : StructureViewTreeElement {

    override fun getValue(): Any = psiFile

    override fun getPresentation(): ItemPresentation =
        psiFile.presentation ?: PresentationData(psiFile.name, null, psiFile.getIcon(0), null)

    override fun getChildren(): Array<TreeElement> {
        val format = HexSrecFormat.fromLanguage(psiFile.language) ?: return TreeElement.EMPTY_ARRAY
        val detailed: DetailedReport = CachedValuesManager.getCachedValue(psiFile) {
            CachedValueProvider.Result.create(format.analyzeDetailed(psiFile.text), psiFile)
        }

        val items = ArrayList<TreeElement>(detailed.segmentLocations.size + 1)
        for (loc in detailed.segmentLocations) {
            val seg = loc.segment
            val label = String.format(
                Locale.ROOT,
                "0x%08X\u20130x%08X (%d bytes)",
                seg.start,
                seg.endExclusive - 1,
                seg.endExclusive - seg.start,
            )
            items.add(HexSrecLeafStructureViewElement(psiFile, label, loc.firstLine, AllIcons.Nodes.Constant))
        }

        val startAddress = detailed.report.startAddress
        if (startAddress != null) {
            val label = String.format(Locale.ROOT, "Start address 0x%08X", startAddress)
            items.add(
                HexSrecLeafStructureViewElement(
                    psiFile,
                    label,
                    detailed.startAddressLine,
                    AllIcons.Actions.Execute,
                )
            )
        }

        return items.toTypedArray()
    }

    override fun navigate(requestFocus: Boolean) = psiFile.navigate(requestFocus)
    override fun canNavigate(): Boolean = psiFile.canNavigate()
    override fun canNavigateToSource(): Boolean = psiFile.canNavigateToSource()
}

private class HexSrecLeafStructureViewElement(
    private val psiFile: PsiFile,
    private val label: String,
    private val line: Int?,
    private val icon: Icon?,
) : StructureViewTreeElement {

    override fun getValue(): Any = label

    override fun getPresentation(): ItemPresentation = PresentationData(label, null, icon, null)

    override fun getChildren(): Array<TreeElement> = TreeElement.EMPTY_ARRAY

    override fun navigate(requestFocus: Boolean) {
        val targetLine = line ?: return
        val virtualFile = psiFile.virtualFile ?: return
        OpenFileDescriptor(psiFile.project, virtualFile, targetLine, 0).navigate(requestFocus)
    }

    override fun canNavigate(): Boolean = line != null && psiFile.virtualFile != null

    override fun canNavigateToSource(): Boolean = canNavigate()
}
