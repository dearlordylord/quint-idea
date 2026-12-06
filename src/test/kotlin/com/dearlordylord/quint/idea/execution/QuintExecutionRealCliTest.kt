package com.dearlordylord.quint.idea.execution

import com.dearlordylord.quint.idea.settings.QuintSettingsState
import com.google.gson.JsonParser
import com.intellij.execution.configurations.ConfigurationTypeUtil
import com.intellij.execution.executors.DefaultRunExecutor
import com.intellij.execution.process.ProcessAdapter
import com.intellij.execution.process.ProcessEvent
import com.intellij.execution.runners.ExecutionEnvironmentBuilder
import com.intellij.execution.runners.ProgramRunner
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.Key
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.io.File
import java.nio.file.Files

class QuintExecutionRealCliTest : BasePlatformTestCase() {
    private lateinit var directory: File

    override fun setUp() {
        super.setUp()
        val executable = requireNotNull(System.getenv("QUINT_TEST_EXECUTABLE"))
        val settings = QuintSettingsState.getInstance()
        val oldExecutable = settings.quintBinaryPath
        Disposer.register(testRootDisposable) { settings.quintBinaryPath = oldExecutable }
        settings.quintBinaryPath = executable
        directory = Files.createTempDirectory("quint execution with spaces ").toFile()
        Disposer.register(testRootDisposable) { directory.deleteRecursively() }
    }

    fun testRunUsesDeclaredAndSelectedInvariantsAndExportsAnObservedTrace() {
        val config = counterConfiguration().apply { mode = QuintExecutionMode.RUN }
        val violated = launch(config)
        assertEquals(violated.output, 1, violated.exitCode)
        assertTrue(violated.output, violated.output.contains("[violation]") && violated.output.contains("impossible"))

        config.invariantMode = QuintInvariantMode.SELECTED
        config.invariantNames = "safe"
        config.observations = "reached\nx == 1"
        config.seed = "0x123"
        config.tracePath = "trace with spaces_{seq}.itf.json"
        val observed = launch(config)
        assertEquals(observed.output, 0, observed.exitCode)
        assertTrue(observed.output, observed.output.contains("[observed]"))
        val trace = File(directory, "trace with spaces_0.itf.json")
        assertTrue("The run must write the requested trace", trace.isFile)
        val metadata = JsonParser.parseString(trace.readText()).asJsonObject.getAsJsonObject("#meta")
        assertEquals("ITF", metadata.get("format").asString)
        assertEquals("observed", metadata.get("status").asString)
    }

    fun testDisablingInvariantsStillReportsAnUnreachedObservation() {
        val config = counterConfiguration().apply {
            mode = QuintExecutionMode.RUN
            invariantMode = QuintInvariantMode.OFF
            observations = "x == 99"
        }
        val missed = launch(config)
        assertEquals(missed.output, 1, missed.exitCode)
        assertTrue(missed.output, missed.output.contains("Observation not reached"))
    }

    fun testEmptyTestSelectionReportsFailure() {
        val missing = launch(counterConfiguration().apply { testName = "missingTest" })
        assertEquals(missing.output, 1, missing.exitCode)
        assertTrue(missing.output, missing.output.contains("no tests matched") && missing.output.contains("missingTest"))
    }

    fun testVerifyShowsBackendErrorsInTheRunConsole() {
        val config = configuration("module main { var x: int action init = x' = 0 action step = x' = x + 1 }").apply {
            mode = QuintExecutionMode.VERIFY
            verificationBackend = QuintVerificationBackend.VEIL
            veilCheck = QuintVeilCheck.SYMBOLIC
        }
        val rejected = launch(config)
        assertEquals(rejected.output, 1, rejected.exitCode)
        assertTrue(rejected.output, rejected.output.contains("--symbolic checks invariants"))
    }

    fun testTlcVerificationChecksDeclaredAndSelectedInvariants() {
        val config = configuration("""
            module main {
              var x: int
              action init = x' = 0
              action step = x' = (x + 1) % 2
              invariant safe = x >= 0 and x <= 1
              val staysZero = x == 0
            }
        """.trimIndent()).apply {
            mode = QuintExecutionMode.VERIFY
            verificationBackend = QuintVerificationBackend.TLC
        }
        val checked = launch(config, 120_000)
        assertEquals(checked.output, 0, checked.exitCode)
        assertTrue(checked.output, checked.output.contains("No violation found"))
        config.invariantMode = QuintInvariantMode.SELECTED
        config.invariantNames = "staysZero"
        val violated = launch(config, 120_000)
        assertEquals(violated.output, 1, violated.exitCode)
        assertTrue(violated.output, violated.output.contains("staysZero") && violated.output.contains("violat", ignoreCase = true))
    }

    private fun counterConfiguration(): QuintRunConfiguration = configuration(
        """
        module main {
          var x: int
          action init = x' = 0
          action step = x' = x + 1
          invariant impossible = x < 0
          val safe = x >= 0
          observation reached = x == 1
          run incrementTest = init.then(step).expect(x == 1)
        }
        """.trimIndent()
    )

    private fun configuration(source: String): QuintRunConfiguration {
        val root = File(directory, "main.qnt").apply { writeText(source) }
        val type = ConfigurationTypeUtil.findConfigurationType(QuintRunConfigurationType::class.java)
        return (type.configurationFactories.single().createTemplateConfiguration(project) as QuintRunConfiguration).apply {
            sourcePath = root.path
            maxSamples = 1
            maxSteps = 2
        }
    }

    private data class Result(val exitCode: Int?, val output: String)

    private fun launch(config: QuintRunConfiguration, timeout: Long = 30_000): Result {
        val executor = DefaultRunExecutor.getRunExecutorInstance()
        val runner = checkNotNull(ProgramRunner.getRunner(executor.id, config))
        val environment = ExecutionEnvironmentBuilder.create(project, executor, config).build()
        val execution = checkNotNull(config.getState(executor, environment).execute(executor, runner))
        execution.executionConsole?.let { Disposer.register(testRootDisposable, it) }
        val handler = checkNotNull(execution.processHandler)
        val output = StringBuffer()
        handler.addProcessListener(object : ProcessAdapter() {
            override fun onTextAvailable(event: ProcessEvent, outputType: Key<*>) {
                output.append(event.text)
            }
        })
        handler.startNotify()
        try {
            assertTrue("Quint process did not exit", handler.waitFor(timeout))
            return Result(handler.exitCode, output.toString())
        } finally {
            if (!handler.isProcessTerminated) handler.destroyProcess()
        }
    }
}
