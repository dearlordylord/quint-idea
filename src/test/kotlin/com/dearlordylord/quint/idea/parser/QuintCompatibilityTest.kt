package com.dearlordylord.quint.idea.parser

import com.dearlordylord.quint.idea.highlighting.QuintSyntaxHighlighter
import com.dearlordylord.quint.idea.psi.QuintNamedElement
import com.dearlordylord.quint.idea.psi.QuintPsiUtils
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class QuintCompatibilityTest : BasePlatformTestCase() {
    fun testPropertiesAndContextualNamesRemainNavigable() {
        val file = myFixture.configureByText("properties.qnt", """
            module M {
              val invariant = true
              val observation = false
              invariant safe: bool = invariant
              observation reached = observation
              val result = <caret>safe
              /// A final comment without a declaration.
            }
        """.trimIndent())
        assertEmpty(PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java))
        val module = QuintPsiUtils.findModules(file).single()
        val declarations = QuintPsiUtils.findDeclarations(module)
        assertEquals(listOf("invariant", "observation", "safe", "reached", "result"), declarations.map(QuintPsiUtils::getDeclarationName))
        assertEquals("invariant", QuintPsiUtils.getDeclarationQualifier(declarations[2]))
        assertEquals("observation", QuintPsiUtils.getDeclarationQualifier(declarations[3]))
        val target = file.findReferenceAt(myFixture.caretOffset)!!.resolve() as QuintNamedElement
        assertEquals("safe", target.name)
        myFixture.renameElementAtCaret("safeState")
        assertTrue(file.text.contains("invariant safeState: bool = invariant"))
        assertTrue(file.text.contains("val result = safeState"))
    }

    fun testLeadsToCallFormsAndPrecedence() {
        val file = myFixture.configureByText("temporal.qnt", """
            module M {
              temporal a = true iff false leadsTo true implies false
              temporal b = leadsTo(true, false)
              temporal c = true.leadsTo(false)
            }
        """.trimIndent())
        assertEmpty(PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java))
        val lexer = QuintLexer(org.antlr.v4.runtime.CharStreams.fromString(file.text))
        val parser = QuintParser(org.antlr.v4.runtime.CommonTokenStream(lexer))
        val tree = parser.modules()
        val expressions = mutableListOf<QuintParser.ExprContext>()
        fun visit(node: org.antlr.v4.runtime.tree.ParseTree) {
            if (node is QuintParser.ExprContext) expressions.add(node)
            for (index in 0 until node.childCount) visit(node.getChild(index))
        }
        visit(tree)
        val implication = expressions.first { it is QuintParser.ImpliesContext }
        assertEquals("trueifffalseleadsTotrue", implication.getChild(0).text)
        assertEquals("trueifffalse", implication.getChild(0).getChild(0).text)
    }

    fun testPropertyCompletionAndDotCallableLeadsTo() {
        myFixture.configureByText("keywords.qnt", "module M { inv<caret> }")
        myFixture.completeBasic()
        assertTrue(myFixture.file.text.contains("invariant") || myFixture.lookupElementStrings.orEmpty().contains("invariant"))
        myFixture.configureByText("dot.qnt", "module M { temporal p = true.<caret> }")
        myFixture.completeBasic()
        val names = myFixture.lookupElementStrings.orEmpty()
        assertContainsElements(names, "leadsTo")
        assertFalse(names.contains("invariant"))
        assertFalse(names.contains("observation"))
    }

    fun testTrailingDocCommentsDoNotHideFollowingModules() {
        val file = myFixture.configureByText("docs.qnt", "module A { val x = 1\n/// tail\n}\nmodule B { val y = 2\n/// tail\n}")
        assertEmpty(PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java))
        assertEquals(listOf("x", "y"), QuintPsiUtils.findModules(file).flatMap(QuintPsiUtils::findDeclarations).map(QuintPsiUtils::getDeclarationName))
    }

    fun testPropertyHighlightingDoesNotColorOrdinaryNames() {
        val text = "module M { val invariant = true val observation = false invariant safe = invariant observation done = observation }"
        myFixture.configureByText("colors.qnt", text)
        val colors = myFixture.doHighlighting(com.intellij.lang.annotation.HighlightSeverity.INFORMATION)
            .filter { it.forcedTextAttributesKey == QuintSyntaxHighlighter.KEYWORD }
            .map { text.substring(it.startOffset, it.endOffset) to it.startOffset }
        assertEquals(listOf("invariant" to text.indexOf("invariant safe"), "observation" to text.indexOf("observation done")), colors)
    }

    fun testErrorAfterDocCommentDoesNotHideLaterDeclarations() {
        val file = myFixture.configureByText("recovery.qnt", "module M {\n/// broken\nconst bad int\nval after = 2\n}")
        assertTrue(QuintPsiUtils.findDeclarations(QuintPsiUtils.findModules(file).single()).any { QuintPsiUtils.getDeclarationName(it) == "after" })
    }

    fun testContextualNamesKeepTheirDeclarationCompletion() {
        myFixture.configureByText("names.qnt", "module M { val invariant = true val x = <caret> }")
        val choices = myFixture.completeBasic()!!.filter { it.lookupString == "invariant" }
        assertEquals(1, choices.size)
        val presentation = com.intellij.codeInsight.lookup.LookupElementPresentation()
        choices.single().renderElement(presentation)
        assertEquals("val", presentation.typeText)
        myFixture.configureByText("dotNames.qnt", "module M { pure def observation(x) = x val r = 1.<caret> }")
        myFixture.completeBasic()
        assertContainsElements(myFixture.lookupElementStrings.orEmpty(), "observation")
        assertEquals(1, myFixture.lookupElementStrings.orEmpty().count { it == "leadsTo" })
    }

    fun testImportedPropertyNavigationAndCompletion() {
        myFixture.addFileToProject("properties.qnt", "module P { invariant safe = true observation reached = false }")
        val file = myFixture.configureByText("main.qnt", "module M { import P from \"properties\" val x = P::<caret>safe }")
        assertEquals("safe", (file.findReferenceAt(myFixture.caretOffset)!!.resolve() as QuintNamedElement).name)
        myFixture.configureByText("main.qnt", "module M { import P from \"properties\" val x = P::<caret> }")
        myFixture.completeBasic()
        assertContainsElements(myFixture.lookupElementStrings.orEmpty(), "safe", "reached")
        myFixture.lookup.currentItem = myFixture.lookupElements!!.first { it.lookupString == "safe" }
        myFixture.finishLookup('\n')
        assertTrue(myFixture.file.text.contains("val x = P::safe"))
        assertFalse(myFixture.file.text.contains("P::P::"))
    }

    fun testContextualNameUsagesAndRename() {
        val file = myFixture.configureByText("usages.qnt", "module M { val invariant = true val a = <caret>invariant val b = invariant }")
        val target = file.findReferenceAt(myFixture.caretOffset)!!.resolve()!!
        assertEquals(2, myFixture.findUsages(target).size)
        myFixture.renameElementAtCaret("condition")
        myFixture.checkResult("module M { val condition = true val a = condition val b = condition }")
    }
}
