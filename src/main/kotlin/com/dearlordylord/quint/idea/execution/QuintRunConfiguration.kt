package com.dearlordylord.quint.idea.execution

import com.dearlordylord.quint.idea.QuintIcons
import com.dearlordylord.quint.idea.annotator.QuintCheckingService
import com.dearlordylord.quint.idea.settings.QuintSettingsState
import com.intellij.execution.Executor
import com.intellij.execution.configurations.*
import com.intellij.execution.process.KillableColoredProcessHandler
import com.intellij.execution.process.ProcessAdapter
import com.intellij.execution.process.ProcessEvent
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.openapi.options.SettingsEditor
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.JDOMExternalizerUtil
import com.intellij.openapi.util.NotNullLazyValue
import org.jdom.Element
import java.io.File

class QuintRunConfigurationType : SimpleConfigurationType(
    "QuintRunConfiguration", "Quint", "Run Quint tests, simulations, or verification (saved files)", NotNullLazyValue.createValue { QuintIcons.FILE }
) {
    override fun createTemplateConfiguration(project: Project) = QuintRunConfiguration(project, this, "Quint")
}

class QuintRunConfiguration(project: Project, factory: ConfigurationFactory, name: String) : RunConfigurationBase<RunConfigurationOptions>(project, factory, name) {
    var sourcePath = ""
    var mode = QuintExecutionMode.TEST
    var mainModule = ""
    var initAction = "init"
    var stepAction = "step"
    var testName = ""
    var maxSamples = 100
    var maxSteps = 20
    var simulationBackend = QuintSimulationBackend.TYPESCRIPT
    var seed = ""
    var tracePath = ""
    var invariantMode = QuintInvariantMode.AUTOMATIC
    var invariantNames = ""
    var observations = ""

    var verificationBackend = QuintVerificationBackend.APALACHE
    var verifyMaxSteps = 10
    var temporalProperties = ""
    var observationSearch = QuintObservationSearch.SELECTED
    var stateConstraints = ""
    var veilCheck = QuintVeilCheck.MODEL_CHECK
    var inductiveInvariant = ""
    var synthesisInvariant = ""
    var proofPath = ""
    var trustSmt = false

    override fun getConfigurationEditor(): SettingsEditor<out RunConfiguration> = QuintRunSettingsEditor()

    override fun checkConfiguration() {
        validatedCommandLine()
    }

    private fun validatedCommandLine(): GeneralCommandLine {
        val executable = QuintSettingsState.getInstance().resolveQuintPath()?.let(::File)
        if (executable == null || !executable.isFile || !executable.canExecute()) {
            throw RuntimeConfigurationError("Configure an executable Quint binary in Settings → Tools → Quint")
        }
        return buildCommandLine(executable.path)
    }

    override fun getState(executor: Executor, environment: ExecutionEnvironment): RunProfileState = object : CommandLineState(environment) {
        override fun startProcess(): ProcessHandler {
            val handler = KillableColoredProcessHandler(validatedCommandLine())
            handler.setShouldDestroyProcessRecursively(true)
            val checking = QuintCheckingService.getInstance(project)
            checking.attach(handler)
            handler.addProcessListener(object : ProcessAdapter() {
                override fun processTerminated(event: ProcessEvent) { checking.detach(handler) }
            })
            return handler
        }
    }

    override fun readExternal(element: Element) {
        super.readExternal(element)
        fun field(key: String, default: String = "") = JDOMExternalizerUtil.readField(element, key, default)
        sourcePath = field("sourcePath")
        mode = enumOrDefault(field("mode"), QuintExecutionMode.TEST)
        mainModule = field("mainModule")
        initAction = field("initAction", "init")
        stepAction = field("stepAction", "step")
        testName = field("testName")
        maxSamples = field("maxSamples").toIntOrNull() ?: 100
        maxSteps = field("maxSteps").toIntOrNull() ?: 20
        simulationBackend = enumOrDefault(field("simulationBackend"), QuintSimulationBackend.TYPESCRIPT)
        seed = field("seed")
        tracePath = field("tracePath")
        invariantMode = enumOrDefault(field("invariantMode"), QuintInvariantMode.AUTOMATIC)
        invariantNames = field("invariantNames")
        observations = field("observations")

        verificationBackend = enumOrDefault(field("verificationBackend"), QuintVerificationBackend.APALACHE)
        verifyMaxSteps = field("verifyMaxSteps").toIntOrNull() ?: 10
        temporalProperties = field("temporalProperties")
        observationSearch = enumOrDefault(field("observationSearch"), QuintObservationSearch.SELECTED)
        stateConstraints = field("stateConstraints")
        veilCheck = enumOrDefault(field("veilCheck"), QuintVeilCheck.MODEL_CHECK)
        inductiveInvariant = field("inductiveInvariant")
        synthesisInvariant = field("synthesisInvariant")
        proofPath = field("proofPath")
        trustSmt = field("trustSmt").toBoolean()
    }

    override fun writeExternal(element: Element) {
        super.writeExternal(element)
        mapOf(
            "sourcePath" to sourcePath,
            "mode" to mode.name,
            "mainModule" to mainModule,
            "initAction" to initAction,
            "stepAction" to stepAction,
            "testName" to testName,
            "maxSamples" to maxSamples.toString(),
            "maxSteps" to maxSteps.toString(),
            "simulationBackend" to simulationBackend.name,
            "seed" to seed,
            "tracePath" to tracePath,
            "invariantMode" to invariantMode.name,
            "invariantNames" to invariantNames,
            "observations" to observations,
            "verificationBackend" to verificationBackend.name,
            "verifyMaxSteps" to verifyMaxSteps.toString(),
            "temporalProperties" to temporalProperties,
            "observationSearch" to observationSearch.name,
            "stateConstraints" to stateConstraints,
            "veilCheck" to veilCheck.name,
            "inductiveInvariant" to inductiveInvariant,
            "synthesisInvariant" to synthesisInvariant,
            "proofPath" to proofPath,
            "trustSmt" to trustSmt.toString(),
        ).forEach { (key, value) -> JDOMExternalizerUtil.writeField(element, key, value) }
    }

    private inline fun <reified E : Enum<E>> enumOrDefault(name: String, default: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: default
}
