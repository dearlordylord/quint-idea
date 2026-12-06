package com.dearlordylord.quint.idea.highlighting

import com.dearlordylord.quint.idea.QuintVocabulary
import com.dearlordylord.quint.idea.parser.QuintParser
import com.dearlordylord.quint.idea.psi.QuintPsiShape
import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.Annotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.psi.PsiElement

class QuintPropertyAnnotator : Annotator {
    override fun annotate(element: PsiElement, holder: AnnotationHolder) {
        if (QuintPsiShape.isRule(element, QuintParser.RULE_qualifier) && element.text in QuintVocabulary.PROPERTY_QUALIFIERS) {
            holder.newSilentAnnotation(HighlightSeverity.INFORMATION)
                .range(element)
                .textAttributes(QuintSyntaxHighlighter.KEYWORD)
                .create()
        }
    }
}
