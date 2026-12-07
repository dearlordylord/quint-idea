package com.dearlordylord.quint.idea.execution

import com.intellij.execution.configurations.ConfigurationTypeUtil
import com.intellij.execution.configurations.RuntimeConfigurationError
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.JDOMExternalizerUtil
import com.intellij.openapi.util.JDOMUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import org.jdom.Element
import org.junit.Assert.assertThrows
import java.awt.Component
import java.awt.Container
import java.io.File
import java.nio.file.Files
import javax.swing.JComboBox
import javax.swing.JLabel

class QuintRunConfigurationTest : BasePlatformTestCase() {
    fun testTestDeclarationGetsGutterEntryPoint() {
        myFixture.configureByText("main.qnt", "module main { pure val truth<caret>Test = true }")
        val leaf = myFixture.file.findElementAt(myFixture.caretOffset)!!
        assertNotNull(QuintRunLineMarkerContributor().getInfo(leaf))
    }

    fun testOrdinaryDeclarationHasNoGutterEntryPoint() {
        myFixture.configureByText("main.qnt", "module main { pure val ordinary<caret>Name = true }")
        val leaf = myFixture.file.findElementAt(myFixture.caretOffset)!!
        assertNull(QuintRunLineMarkerContributor().getInfo(leaf))
    }

    fun testSavedVerificationWorkflowSurvivesReload() {
        val config = configuration()
        val saved = Element("configuration")
        JDOMExternalizerUtil.writeField(saved, "mode", "VERIFY")
        config.readExternal(saved)
        assertEquals("VERIFY", config.mode.name)
    }

    fun testOldSavedRunRetainsItsWorkflowAndTypeScriptDefault() {
        val config = configuration()
        val source = sourceFile()
        val stored = Element("configuration")
        mapOf(
            "sourcePath" to source.path,
            "mode" to "RUN",
            "mainModule" to "Main",
            "initAction" to "start",
            "stepAction" to "advance",
        ).forEach { (key, value) -> JDOMExternalizerUtil.writeField(stored, key, value) }
        config.readExternal(stored)

        assertEquals(
            listOf("run", source.path, "--main=Main", "--backend=typescript", "--max-samples=100",
                "--init=start", "--step=advance", "--max-steps=20"),
            config.arguments(),
        )
    }

    fun testTestSelectionPassesAnExactNameAndUsesTheChosenEvaluator() {
        val source = sourceFile()
        val config = configuration(source).apply {
            testName = "Main::example[Test]?"
            simulationBackend = QuintSimulationBackend.RUST
            seed = "0x123"
            maxSamples = 8
        }
        assertEquals(
            listOf("test", source.path, "--backend=rust", "--max-samples=8", "--seed=0x123",
                "--match=^Main::example\\[Test\\]\\?$"),
            config.arguments(),
        )
    }

    fun testRunRoundTripKeepsPropertySelectionObservationsAndTraceOutput() {
        val source = sourceFile()
        val config = configuration(source).apply {
            mode = QuintExecutionMode.RUN
            simulationBackend = QuintSimulationBackend.RUST
            invariantMode = QuintInvariantMode.SELECTED
            invariantNames = "safe, Main::total"
            observations = "observed\nx > 1 and x < 4"
            seed = "0x123"
            tracePath = "trace with spaces_{seq}.itf.json"
        }

        val reloaded = restored(config)
        assertEquals(
            listOf("run", source.path, "--backend=rust", "--max-samples=100", "--seed=0x123",
                "--out-itf=trace with spaces_{seq}.itf.json", "--init=init", "--step=step", "--max-steps=20",
                "--invariants", "safe", "Main::total", "--observation=observed", "--observation=x > 1 and x < 4"),
            reloaded.arguments(),
        )
        assertEquals(source.parentFile, reloaded.buildCommandLine("/quint").workDirectory)
        reloaded.invariantMode = QuintInvariantMode.OFF
        val disabled = reloaded.arguments()
        assertTrue(disabled.contains("--no-invariant"))
        assertFalse(disabled.contains("--invariants"))
        reloaded.invariantMode = QuintInvariantMode.AUTOMATIC
        val automatic = reloaded.arguments()
        assertFalse(automatic.contains("--no-invariant"))
        assertFalse(automatic.contains("--invariants"))
    }

    fun testVerifyUsesItsBackendAndSerializesOnlyApplicableArguments() {
        val config = configuration(sourceFile()).apply {
            mode = QuintExecutionMode.VERIFY
            mainModule = "Main"
            simulationBackend = QuintSimulationBackend.RUST
            seed = "0x123"
            observationSearch = QuintObservationSearch.DECLARED
            observations = "reached"
            verifyMaxSteps = 4
            temporalProperties = "eventuallySafe, live"
            stateConstraints = "inside stable"
            inductiveInvariant = "stronger"
            trustSmt = true
        }

        val common = listOf("verify", config.sourcePath, "--main=Main")
        val actions = listOf("--init=init", "--step=step")
        val properties = listOf("--temporal=eventuallySafe,live", "--search-observations")
        assertEquals(common + "--backend=apalache" + actions + properties + "--max-steps=4", restored(config).arguments())
        config.verificationBackend = QuintVerificationBackend.TLC
        assertEquals(common + "--backend=tlc" + actions + properties, restored(config).arguments())
        config.verificationBackend = QuintVerificationBackend.VEIL
        val veil = common + "--backend=veil" + actions
        assertEquals(veil + properties + listOf("--state-constraints", "inside", "stable"), restored(config).arguments())
        config.observationSearch = QuintObservationSearch.SELECTED
        assertEquals(
            veil + listOf("--temporal=eventuallySafe,live", "--observation=reached", "--state-constraints", "inside", "stable"),
            restored(config).arguments(),
        )
        config.veilCheck = QuintVeilCheck.SYMBOLIC
        assertEquals(veil + listOf("--max-steps=4", "--symbolic"), restored(config).arguments())
        config.veilCheck = QuintVeilCheck.INDUCTIVE
        assertEquals(veil + "--inductive-invariant=stronger", restored(config).arguments())
        config.veilCheck = QuintVeilCheck.SYNTHESIS
        config.synthesisInvariant = "target"
        assertEquals(veil + "--synthesize-invariant=target", restored(config).arguments())
        config.veilCheck = QuintVeilCheck.PROOFS
        val proof = File(config.sourcePath).resolveSibling("proof with spaces.lean").apply { writeText("") }
        config.proofPath = proof.name
        assertEquals(
            veil + listOf("--temporal=eventuallySafe,live", "--proofs=${proof.path}", "--trust-smt"),
            restored(config).arguments(),
        )
    }

    fun testCommandRejectsInvalidActiveOptions() {
        val source = sourceFile()
        val config = configuration(source).apply { mode = QuintExecutionMode.RUN }
        assertInvalid(config) { sourcePath = "relative.qnt" }
        assertInvalid(config) { initAction = " " }
        assertInvalid(config) { maxSamples = 0 }
        assertInvalid(config) { maxSteps = -1 }
        assertInvalid(config) { invariantMode = QuintInvariantMode.SELECTED }
        assertInvalid(config) { tracePath = "does-not-exist/trace.json" }
        assertInvalid(config) { tracePath = source.name }
        assertInvalid(config) { seed = "not an integer" }
        assertInvalid(config) {
            simulationBackend = QuintSimulationBackend.RUST
            seed = "-1"
        }
        config.mode = QuintExecutionMode.VERIFY
        assertInvalid(config) { verifyMaxSteps = 0 }
        config.verificationBackend = QuintVerificationBackend.VEIL
        assertInvalid(config) { stateConstraints = "inside or (x > 0)" }
        assertInvalid(config) { veilCheck = QuintVeilCheck.INDUCTIVE }
        assertInvalid(config) { veilCheck = QuintVeilCheck.SYNTHESIS }
        assertInvalid(config) { veilCheck = QuintVeilCheck.PROOFS }
        assertInvalid(config) {
            veilCheck = QuintVeilCheck.SYMBOLIC
            invariantMode = QuintInvariantMode.OFF
        }
    }

    fun testEditorShowsOnlyControlsForTheSelectedWorkflowAndVeilMethod() {
        val config = configuration()
        val editor = config.configurationEditor
        Disposer.register(testRootDisposable, editor)
        val component = editor.component
        fun visibleLabel(text: String) = component.descendants().filterIsInstance<JLabel>().any { it.isVisible && it.text == text }
        val combos = component.descendants().filterIsInstance<JComboBox<*>>().toList()
        fun <T> select(option: T) {
            combos.single { combo -> (0 until combo.itemCount).any { combo.getItemAt(it) == option } }.selectedItem = option
        }

        assertTrue(visibleLabel("Test name:"))
        assertFalse(visibleLabel("Invariants:"))
        select(QuintExecutionMode.RUN)
        assertTrue(visibleLabel("Invariants:"))
        assertTrue(visibleLabel("ITF output path:"))
        assertFalse(visibleLabel("Veil method:"))
        select(QuintExecutionMode.VERIFY)
        assertFalse(visibleLabel("ITF output path:"))
        select(QuintVerificationBackend.VEIL)
        assertTrue(visibleLabel("Veil method:"))
        assertTrue(visibleLabel("State constraint names:"))
        assertFalse(visibleLabel("Maximum steps:"))
        select(QuintVeilCheck.PROOFS)
        assertTrue(visibleLabel("Lean proof file:"))
        assertTrue(visibleLabel("Temporal property names:"))
        assertFalse(visibleLabel("State constraint names:"))
        assertFalse(visibleLabel("Observation search:"))
        select(QuintVeilCheck.SYMBOLIC)
        assertTrue(visibleLabel("Maximum steps:"))
        assertFalse(visibleLabel("Temporal property names:"))
    }

    private fun assertInvalid(base: QuintRunConfiguration, change: QuintRunConfiguration.() -> Unit) {
        val config = restored(base).apply(change)
        assertThrows(RuntimeConfigurationError::class.java) { config.arguments() }
    }

    private fun configuration(source: File? = null): QuintRunConfiguration {
        val type = ConfigurationTypeUtil.findConfigurationType(QuintRunConfigurationType::class.java)
        val config = type.configurationFactories.single().createTemplateConfiguration(project) as QuintRunConfiguration
        if (source != null) config.sourcePath = source.path
        return config
    }

    private fun sourceFile(): File {
        val directory = Files.createTempDirectory("quint configuration ").toFile()
        Disposer.register(testRootDisposable) { directory.deleteRecursively() }
        return File(directory, "main.qnt").apply { writeText("module main {}") }
    }

    private fun restored(config: QuintRunConfiguration): QuintRunConfiguration {
        val stored = Element("configuration")
        config.writeExternal(stored)
        return configuration().apply { readExternal(JDOMUtil.load(JDOMUtil.writeElement(stored))) }
    }

    private fun QuintRunConfiguration.arguments() = buildCommandLine("/quint").parametersList.list

    private fun Component.descendants(): Sequence<Component> = sequence {
        yield(this@descendants)
        if (this@descendants is Container) {
            for (child in components) yieldAll(child.descendants())
        }
    }
}
