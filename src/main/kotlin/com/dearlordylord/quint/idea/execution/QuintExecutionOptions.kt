package com.dearlordylord.quint.idea.execution

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.configurations.RuntimeConfigurationError
import java.io.File
import java.io.IOException
import java.math.BigInteger
import java.nio.charset.StandardCharsets
import java.nio.file.InvalidPathException
import java.nio.file.Path

enum class QuintExecutionMode(private val label: String) {
    TEST("Test"), RUN("Run"), VERIFY("Verify");

    override fun toString() = label
}

enum class QuintSimulationBackend(val argument: String, private val label: String) {
    TYPESCRIPT("typescript", "TypeScript"), RUST("rust", "Rust");

    override fun toString() = label
}

enum class QuintVerificationBackend(val argument: String, private val label: String) {
    APALACHE("apalache", "Apalache"), TLC("tlc", "TLC"), VEIL("veil", "Veil");

    override fun toString() = label
}

enum class QuintInvariantMode(private val label: String) {
    AUTOMATIC("Use declared invariants"), SELECTED("Select invariant names"), OFF("Do not check invariants");

    override fun toString() = label
}

enum class QuintObservationSearch(private val label: String) {
    SELECTED("Selected observations (optional)"), DECLARED("Search for declared observations");

    override fun toString() = label
}

enum class QuintVeilCheck(private val label: String) {
    MODEL_CHECK("Model checking"),
    INDUCTIVE("Inductive invariant"),
    SYMBOLIC("Bounded symbolic checking"),
    SYNTHESIS("Invariant synthesis"),
    PROOFS("Lean proofs");

    override fun toString() = label
}

internal data class QuintVerificationMethod(
    val backend: QuintVerificationBackend,
    val veilCheck: QuintVeilCheck,
) {
    val checksObservations get() = backend != QuintVerificationBackend.VEIL || veilCheck == QuintVeilCheck.MODEL_CHECK
    val checksTemporal get() = checksObservations || veilCheck == QuintVeilCheck.PROOFS
    val checksStateConstraints get() = backend == QuintVerificationBackend.VEIL && veilCheck == QuintVeilCheck.MODEL_CHECK
    val usesStepLimit get() = backend == QuintVerificationBackend.APALACHE || isVeil(QuintVeilCheck.SYMBOLIC)

    fun isVeil(check: QuintVeilCheck) = backend == QuintVerificationBackend.VEIL && veilCheck == check
}

private val definitionName = Regex("[A-Za-z_][A-Za-z0-9_]*(::[A-Za-z_][A-Za-z0-9_]*)*")
private val propertySeparators = Regex("[,\\s]+")
private val integerSeed = Regex("[+-]?[0-9]+|0[xX][0-9A-Fa-f]+|0[bB][01]+|0[oO][0-7]+")

internal fun QuintRunConfiguration.buildCommandLine(executable: String): GeneralCommandLine {
    val source = parseFile(sourcePath, "Root .qnt file")
    if (!source.isAbsolute || !source.isFile || source.extension != "qnt") {
        throw RuntimeConfigurationError("Select an existing absolute .qnt file path")
    }

    val arguments = buildList {
        add(mode.name.lowercase())
        add(source.path)
        option("main", mainModule)
        when (mode) {
            QuintExecutionMode.TEST -> {
                addSimulationOptions(this, source)
                if (testName.isNotBlank()) option("match", "^" + escapeJavaScriptRegex(testName) + "$")
            }
            QuintExecutionMode.RUN -> {
                addSimulationOptions(this, source)
                addActions(this)
                positiveLimit("Step limit", maxSteps)
                option("max-steps", maxSteps.toString())
                addInvariants(this)
                addObservations(this)
            }
            QuintExecutionMode.VERIFY -> addVerificationOptions(this, source)
        }
    }

    return GeneralCommandLine(executable)
        .withParameters(arguments)
        .withWorkDirectory(source.parentFile)
        .withCharset(StandardCharsets.UTF_8)
}

private fun QuintRunConfiguration.addSimulationOptions(arguments: MutableList<String>, source: File) = with(arguments) {
    positiveLimit("Sample limit", maxSamples)
    option("backend", simulationBackend.argument)
    option("max-samples", maxSamples.toString())
    if (seed.isNotBlank()) {
        validateSeed(seed.trim())
        option("seed", seed.trim())
    }
    if (tracePath.isNotBlank()) {
        val output = source.parentFile.resolve(parseFile(tracePath, "ITF output path")).normalize()
        if (!output.parentFile.isDirectory || !output.parentFile.canWrite() ||
            output.exists() && (!output.isFile || !output.canWrite()) ||
            sameFile(output, source)
        ) {
            throw RuntimeConfigurationError("Choose a writable ITF output file in an existing directory")
        }
        option("out-itf", tracePath)
    }
}

private fun QuintRunConfiguration.validateSeed(value: String) {
    if (!integerSeed.matches(value)) throw RuntimeConfigurationError("Enter an integer random seed")
    if (simulationBackend == QuintSimulationBackend.RUST) {
        val number = when (value.take(2).lowercase()) {
            "0x" -> BigInteger(value.drop(2), 16)
            "0o" -> BigInteger(value.drop(2), 8)
            "0b" -> BigInteger(value.drop(2), 2)
            else -> BigInteger(value)
        }
        if (number.signum() < 0 || number.bitLength() > 64) {
            throw RuntimeConfigurationError("The Rust backend requires an unsigned 64-bit random seed")
        }
    }
}

private fun QuintRunConfiguration.addActions(arguments: MutableList<String>) = with(arguments) {
    if (initAction.isBlank() || stepAction.isBlank()) {
        throw RuntimeConfigurationError("Enter initializer and step action names")
    }
    option("init", initAction.trim())
    option("step", stepAction.trim())
}

private fun QuintRunConfiguration.addInvariants(arguments: MutableList<String>) = with(arguments) {
    when (invariantMode) {
        QuintInvariantMode.AUTOMATIC -> Unit
        QuintInvariantMode.OFF -> add("--no-invariant")
        QuintInvariantMode.SELECTED -> {
            val names = definitionNames(invariantNames, "Invariant names")
            if (names.isEmpty()) throw RuntimeConfigurationError("Enter at least one invariant name")
            add("--invariants")
            addAll(names)
        }
    }
}

private fun QuintRunConfiguration.addObservations(arguments: MutableList<String>) = with(arguments) {
    observations.lineSequence().map(String::trim).filter(String::isNotEmpty).forEach { option("observation", it) }
}

private fun QuintRunConfiguration.addVerificationOptions(arguments: MutableList<String>, source: File) = with(arguments) {
    val method = QuintVerificationMethod(verificationBackend, veilCheck)
    option("backend", method.backend.argument)
    addActions(this)
    addInvariants(this)
    val temporal = if (method.checksTemporal) definitionNames(temporalProperties, "Temporal property names") else emptyList()
    option("temporal", temporal.joinToString(","))
    if (method.checksObservations) {
        when (observationSearch) {
            QuintObservationSearch.DECLARED -> add("--search-observations")
            QuintObservationSearch.SELECTED -> addObservations(this)
        }
    }
    if (method.usesStepLimit) {
        positiveLimit("Verification step limit", verifyMaxSteps)
        option("max-steps", verifyMaxSteps.toString())
    }
    if (method.backend == QuintVerificationBackend.VEIL) {
        when (method.veilCheck) {
            QuintVeilCheck.MODEL_CHECK -> {
                val constraints = definitionNames(stateConstraints, "State constraint names")
                if (constraints.isNotEmpty()) {
                    add("--state-constraints")
                    addAll(constraints)
                }
            }
            QuintVeilCheck.INDUCTIVE -> {
                if (inductiveInvariant.isBlank()) throw RuntimeConfigurationError("Enter the inductive invariant")
                option("inductive-invariant", inductiveInvariant.trim())
            }
            QuintVeilCheck.SYMBOLIC -> {
                if (invariantMode == QuintInvariantMode.OFF) {
                    throw RuntimeConfigurationError("Veil symbolic checking requires invariants")
                }
                add("--symbolic")
            }
            QuintVeilCheck.SYNTHESIS -> {
                val name = synthesisInvariant.trim()
                if (!definitionName.matches(name)) throw RuntimeConfigurationError("Enter an invariant definition name to synthesize")
                option("synthesize-invariant", name)
            }
            QuintVeilCheck.PROOFS -> {
                if (invariantMode == QuintInvariantMode.OFF && temporal.isEmpty()) {
                    throw RuntimeConfigurationError("Veil proofs require invariants or temporal properties")
                }
                val proof = source.parentFile.resolve(parseFile(proofPath, "Lean proof file"))
                if (!proof.isFile || !proof.canRead() || proof.extension != "lean") {
                    throw RuntimeConfigurationError("Select an existing Lean proof file")
                }
                option("proofs", proof.path)
                if (trustSmt) add("--trust-smt")
            }
        }
    }
}

private fun definitionNames(value: String, label: String): List<String> {
    val names = value.trim().split(propertySeparators).filter(String::isNotEmpty)
    if (names.any { !definitionName.matches(it) }) throw RuntimeConfigurationError("Enter definition names in $label")
    return names
}

private fun positiveLimit(label: String, count: Int) {
    if (count <= 0) throw RuntimeConfigurationError("$label must be positive")
}

private fun sameFile(first: File, second: File): Boolean = try {
    first.canonicalFile == second.canonicalFile
} catch (_: IOException) {
    throw RuntimeConfigurationError("Could not resolve the ITF output path")
}

private fun parseFile(value: String, label: String): File = try {
    Path.of(value).toFile()
} catch (_: InvalidPathException) {
    throw RuntimeConfigurationError("Enter a valid path for $label")
}

private fun MutableList<String>.option(name: String, value: String) {
    if (value.isNotBlank()) add("--$name=$value")
}

private fun escapeJavaScriptRegex(text: String) = buildString {
    for (character in text) {
        if (character in "\\^$.|?*+()[]{}") append('\\')
        append(character)
    }
}
