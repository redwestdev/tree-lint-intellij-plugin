package dev.redwest.treelint.runner

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.CapturingProcessHandler
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.project.Project
import dev.redwest.treelint.model.TreeLintReport
import dev.redwest.treelint.settings.TreeLintSettings
import java.io.File

open class TreeLintException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/**
 * Thrown when there is no tree-lint config for the project at all: neither an
 * explicitly configured path nor an auto-detected tree-lint.config.* file.
 * The scan is skipped silently in this case.
 */
class TreeLintConfigMissingException :
    TreeLintException("No tree-lint configuration file found")

object TreeLintRunner {
    private val log = logger<TreeLintRunner>()

    fun scan(project: Project, indicator: ProgressIndicator): TreeLintReport {
        val basePath = project.basePath ?: throw TreeLintException("Project has no base path")
        val state = TreeLintSettings.getInstance().state
        val config = TreeLintConfigResolver.resolveConfig(File(basePath), state.configPath)
        if (config == null) {
            log.info("Skipping tree-lint scan: no configuration file found in $basePath")
            throw TreeLintConfigMissingException()
        }

        val command = buildCommand(basePath, config)
        val output = CapturingProcessHandler(command).runProcessWithProgressIndicator(
            indicator,
            TreeLintSettings.getInstance().state.timeoutSeconds.coerceAtLeast(1) * 1000,
            true,
        )

        if (output.isTimeout) {
            throw TreeLintException("tree-lint scan timed out")
        }

        val stdout = output.stdout.trim()
        if (stdout.isEmpty()) {
            if (output.exitCode != 0) {
                throw TreeLintException(failureMessage(output.exitCode, output.stderr.trim()))
            }
            throw TreeLintException("tree-lint produced no report")
        }

        return ReportParser.parse(stdout)
    }

    private fun failureMessage(exitCode: Int, stderr: String): String {
        val detail = ReportParser.parseCliError(stderr) ?: stderr
        return when {
            detail.contains("Configuration file not found", ignoreCase = true) ->
                "tree-lint config not found: create tree-lint.config.* in the project (run `tree-lint init`)."
            detail.contains("unknown option", ignoreCase = true) ->
                "The installed tree-lint does not support the `--report` flag. Update @redwestdev/tree-lint to 0.0.6 or newer."
            detail.isNotEmpty() -> detail
            else -> "tree-lint exited with code $exitCode"
        }
    }

    private fun buildCommand(basePath: String, config: File): GeneralCommandLine {
        val state = TreeLintSettings.getInstance().state
        val resolved = CommandResolver.resolve(
            basePath = basePath,
            configuredExecutable = state.executablePath.trim(),
            configuredNode = state.nodePath.trim(),
        )
        val command = GeneralCommandLine(resolved.program)
        command.addParameters(resolved.arguments)

        command.withWorkDirectory(File(basePath))
        command.withEnvironment("NO_COLOR", "1")
        // The project path must come before --report: the flag takes an optional
        // file name, so a positional argument right after it would be consumed.
        command.addParameters("scan", basePath, "--report", "--group-by", "path", "--no-fail-on-error")

        val configPath = state.configPath.trim()
        if (configPath.isNotEmpty()) {
            command.addParameters("--config-path", configPath)
            log.info("tree-lint config (from settings): $configPath")
        } else {
            log.info("tree-lint config (auto-detected): ${config.absolutePath}")
        }

        log.info("Running tree-lint: ${command.commandLineString}")
        return command
    }
}
