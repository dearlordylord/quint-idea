package com.dearlordylord.quint.idea.execution

import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.ConfigurationException
import com.intellij.openapi.options.SettingsEditor
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.Row
import com.intellij.ui.dsl.builder.panel
import java.text.ParseException
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.JSpinner
import javax.swing.JTextField
import javax.swing.SpinnerNumberModel

class QuintRunSettingsEditor : SettingsEditor<QuintRunConfiguration>() {
    private val source = TextFieldWithBrowseButton().apply {
        addBrowseFolderListener(null, FileChooserDescriptorFactory.singleFile().withTitle("Select Quint Root"))
    }
    private val mode = JComboBox(QuintExecutionMode.entries.toTypedArray())
    private val main = JTextField(24)
    private val init = JTextField(24)
    private val step = JTextField(24)
    private val test = JTextField(24)
    private val samples = JSpinner(SpinnerNumberModel(100, 1, Int.MAX_VALUE, 1))
    private val steps = JSpinner(SpinnerNumberModel(20, 1, Int.MAX_VALUE, 1))
    private val simulationBackend = JComboBox(QuintSimulationBackend.entries.toTypedArray())
    private val seed = JTextField(24)
    private val tracePath = JTextField(24)
    private val invariantMode = JComboBox(QuintInvariantMode.entries.toTypedArray())
    private val invariantNames = JTextField(24)
    private val observations = JBTextArea(3, 24)

    private val verificationBackend = JComboBox(QuintVerificationBackend.entries.toTypedArray())
    private val verifySteps = JSpinner(SpinnerNumberModel(10, 1, Int.MAX_VALUE, 1))
    private val temporal = JTextField(24)
    private val observationSearch = JComboBox(QuintObservationSearch.entries.toTypedArray())
    private val stateConstraints = JTextField(24)
    private val veilCheck = JComboBox(QuintVeilCheck.entries.toTypedArray())
    private val inductiveInvariant = JTextField(24)
    private val synthesisInvariant = JTextField(24)
    private val proofPath = TextFieldWithBrowseButton().apply {
        addBrowseFolderListener(null, FileChooserDescriptorFactory.singleFile().withTitle("Select Lean Proof"))
    }
    private val trustSmt = JBCheckBox("Accept Lean proofs that trust SMT results")

    override fun createEditor(): JComponent {
        val visibility = mutableListOf<Pair<Row, () -> Boolean>>()
        fun Row.showWhen(predicate: () -> Boolean) {
            visibility += this to predicate
        }
        val editor = panel {
            row("Root .qnt file:") {
                cell(source).align(AlignX.FILL).resizableColumn().comment("Quint executes saved files.")
            }
            row("Workflow:") { cell(mode) }
            row("Main module:") { cell(main).align(AlignX.FILL).resizableColumn() }
            row("Backend:") { cell(simulationBackend) }.showWhen { workflow != QuintExecutionMode.VERIFY }
            row("Backend:") { cell(verificationBackend) }.showWhen { workflow == QuintExecutionMode.VERIFY }
            row("Veil method:") { cell(veilCheck) }.showWhen { workflow == QuintExecutionMode.VERIFY && method.backend == QuintVerificationBackend.VEIL }

            row("Test name:") { cell(test).align(AlignX.FILL).resizableColumn() }.showWhen { workflow == QuintExecutionMode.TEST }
            row("Initializer:") { cell(init).align(AlignX.FILL).resizableColumn() }.showWhen { workflow != QuintExecutionMode.TEST }
            row("Step action:") { cell(step).align(AlignX.FILL).resizableColumn() }.showWhen { workflow != QuintExecutionMode.TEST }
            row("Maximum samples:") { cell(samples) }.showWhen { workflow != QuintExecutionMode.VERIFY }
            row("Maximum steps:") { cell(steps) }.showWhen { workflow == QuintExecutionMode.RUN }
            row("Maximum steps:") { cell(verifySteps) }.showWhen { workflow == QuintExecutionMode.VERIFY && method.usesStepLimit }
            row("Random seed:") { cell(seed).align(AlignX.FILL).resizableColumn() }.showWhen { workflow != QuintExecutionMode.VERIFY }
            row("ITF output path:") {
                cell(tracePath).align(AlignX.FILL).resizableColumn().comment("Relative paths start in the root file’s directory. Use {seq} for trace numbers.")
            }.showWhen { workflow != QuintExecutionMode.VERIFY }

            row("Invariants:") { cell(invariantMode) }.showWhen { workflow != QuintExecutionMode.TEST }
            row("Invariant names:") {
                cell(invariantNames).align(AlignX.FILL).resizableColumn().comment("These names replace invariants declared in the module.")
            }.showWhen { workflow != QuintExecutionMode.TEST && invariantMode.selection == QuintInvariantMode.SELECTED }
            row("Temporal property names:") {
                cell(temporal).align(AlignX.FILL).resizableColumn().comment("Separate names with commas or spaces.")
            }.showWhen { workflow == QuintExecutionMode.VERIFY && method.checksTemporal }
            row {
                comment("Apalache has experimental temporal support and asks for confirmation in the Run console.")
            }.showWhen { workflow == QuintExecutionMode.VERIFY && method.backend == QuintVerificationBackend.APALACHE }
            row("Observation search:") { cell(observationSearch) }.showWhen { workflow == QuintExecutionMode.VERIFY && method.checksObservations }
            row("Observations:") {
                cell(JBScrollPane(observations)).align(AlignX.FILL).resizableColumn().comment("Enter one definition name or expression per line.")
            }.showWhen {
                workflow == QuintExecutionMode.RUN ||
                    workflow == QuintExecutionMode.VERIFY && method.checksObservations &&
                    observationSearch.selection == QuintObservationSearch.SELECTED
            }
            row("State constraint names:") {
                cell(stateConstraints).align(AlignX.FILL).resizableColumn().comment("Separate names with commas or spaces.")
            }.showWhen { workflow == QuintExecutionMode.VERIFY && method.checksStateConstraints }
            row("Inductive invariant:") {
                cell(inductiveInvariant).align(AlignX.FILL).resizableColumn()
            }.showWhen { workflow == QuintExecutionMode.VERIFY && method.isVeil(QuintVeilCheck.INDUCTIVE) }
            row("Invariant to synthesize:") {
                cell(synthesisInvariant).align(AlignX.FILL).resizableColumn()
            }.showWhen { workflow == QuintExecutionMode.VERIFY && method.isVeil(QuintVeilCheck.SYNTHESIS) }
            row("Lean proof file:") {
                cell(proofPath).align(AlignX.FILL).resizableColumn()
            }.showWhen { workflow == QuintExecutionMode.VERIFY && method.isVeil(QuintVeilCheck.PROOFS) }
            row { cell(trustSmt) }.showWhen { workflow == QuintExecutionMode.VERIFY && method.isVeil(QuintVeilCheck.PROOFS) }
        }
        fun refresh() {
            visibility.forEach { (row, predicate) -> row.visible(predicate()) }
        }
        listOf(mode, verificationBackend, veilCheck, invariantMode, observationSearch).forEach {
            it.addActionListener { refresh() }
        }
        refresh()
        return editor
    }

    private val workflow get() = mode.selection
    private val method get() = QuintVerificationMethod(verificationBackend.selection, veilCheck.selection)

    override fun resetEditorFrom(config: QuintRunConfiguration) {
        source.text = config.sourcePath
        mode.selectedItem = config.mode
        main.text = config.mainModule
        init.text = config.initAction
        step.text = config.stepAction
        test.text = config.testName
        samples.value = config.maxSamples
        steps.value = config.maxSteps
        simulationBackend.selectedItem = config.simulationBackend
        seed.text = config.seed
        tracePath.text = config.tracePath
        invariantMode.selectedItem = config.invariantMode
        invariantNames.text = config.invariantNames
        observations.text = config.observations
        verificationBackend.selectedItem = config.verificationBackend
        verifySteps.value = config.verifyMaxSteps
        temporal.text = config.temporalProperties
        observationSearch.selectedItem = config.observationSearch
        stateConstraints.text = config.stateConstraints
        veilCheck.selectedItem = config.veilCheck
        inductiveInvariant.text = config.inductiveInvariant
        synthesisInvariant.text = config.synthesisInvariant
        proofPath.text = config.proofPath
        trustSmt.isSelected = config.trustSmt
    }

    override fun applyEditorTo(config: QuintRunConfiguration) {
        if (workflow != QuintExecutionMode.VERIFY) samples.commitLimit("sample limit")
        if (workflow == QuintExecutionMode.RUN) steps.commitLimit("simulation step limit")
        if (workflow == QuintExecutionMode.VERIFY && method.usesStepLimit) verifySteps.commitLimit("verification step limit")

        config.sourcePath = source.text
        config.mode = workflow
        config.mainModule = main.text
        config.initAction = init.text
        config.stepAction = step.text
        config.testName = test.text
        config.maxSamples = samples.value as Int
        config.maxSteps = steps.value as Int
        config.simulationBackend = simulationBackend.selection
        config.seed = seed.text
        config.tracePath = tracePath.text
        config.invariantMode = invariantMode.selection
        config.invariantNames = invariantNames.text
        config.observations = observations.text
        config.verificationBackend = verificationBackend.selection
        config.verifyMaxSteps = verifySteps.value as Int
        config.temporalProperties = temporal.text
        config.observationSearch = observationSearch.selection
        config.stateConstraints = stateConstraints.text
        config.veilCheck = veilCheck.selection
        config.inductiveInvariant = inductiveInvariant.text
        config.synthesisInvariant = synthesisInvariant.text
        config.proofPath = proofPath.text
        config.trustSmt = trustSmt.isSelected
    }

    private val <T> JComboBox<T>.selection: T get() = getItemAt(selectedIndex)

    private fun JSpinner.commitLimit(label: String) {
        try {
            commitEdit()
        } catch (_: ParseException) {
            throw ConfigurationException("Enter a positive whole number for the $label")
        }
    }
}
