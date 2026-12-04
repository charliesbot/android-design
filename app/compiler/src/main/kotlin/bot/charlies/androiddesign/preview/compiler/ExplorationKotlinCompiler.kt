package bot.charlies.androiddesign.preview.compiler

import bot.charlies.androiddesign.preview.domain.bootstrap.BootstrapMeta
import bot.charlies.androiddesign.preview.domain.sandbox.BytecodeGuard
import bot.charlies.androiddesign.preview.domain.sandbox.SourceTokenLinter
import bot.charlies.androiddesign.preview.model.ValidationError
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import org.jetbrains.kotlin.cli.common.ExitCode as KotlinExitCode
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSeverity
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSourceLocation
import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import org.jetbrains.kotlin.config.Services

/**
 * In-process Kotlin + Compose compiler targeting JVM 17 bytecode behind [SourceTokenLinter] and
 * [BytecodeGuard].
 *
 * Lives in `:compiler` so only the on-demand Engine worker (`:render` / `worker.cp`) loads
 * `kotlin-compiler-embeddable`, keeping the thin Web Host JVM free of kotlinc.
 */
object ExplorationKotlinCompiler {
  private const val NANOS_PER_MS = 1_000_000L

  private val compiler = K2JVMCompiler()
  private val compilerLock = Any()

  sealed interface ClassesOutcome {
    data class Ready(
      val entryClass: String,
      val classBytes: Map<String, ByteArray>,
      val compileMs: Long,
    ) : ClassesOutcome

    data class Failed(
      val errors: List<ValidationError>,
      val compileMs: Long,
    ) : ClassesOutcome
  }

  /** Lint, kotlinc with the Compose plugin, and [BytecodeGuard]; produces JVM 17 class bytes. */
  fun compileSourceToClasses(
    fileName: String,
    sourceText: String,
    meta: BootstrapMeta,
    skipGuards: Boolean = false,
  ): ClassesOutcome {
    val started = System.nanoTime()
    fun elapsedMs(): Long = (System.nanoTime() - started) / NANOS_PER_MS

    if (!skipGuards) {
      val lintErrors = SourceTokenLinter.lint(fileName, sourceText)
      if (lintErrors.isNotEmpty()) {
        return ClassesOutcome.Failed(lintErrors, elapsedMs())
      }
    }

    val workDir = Files.createTempDirectory("adp-android-compile-")
    return try {
      val srcDir = workDir.resolve("src").also { Files.createDirectories(it) }
      val classesDir = workDir.resolve("classes").also { Files.createDirectories(it) }
      val kotlinName = if (fileName.endsWith(".kt")) fileName else "$fileName.kt"
      val tempSource = srcDir.resolve(kotlinName)
      Files.writeString(tempSource, sourceText)

      val collector = DiagnosticCollector(tempSource, fileName)
      val exit =
        synchronized(compilerLock) {
          val args = buildCompilerArgs(tempSource, classesDir, meta)
          compiler.exec(collector, Services.EMPTY, args)
        }
      if (exit != KotlinExitCode.OK || collector.errors.isNotEmpty()) {
        val errors =
          collector.errors.ifEmpty {
            listOf(ValidationError(fileName, "Kotlin compilation failed ($exit)"))
          }
        return ClassesOutcome.Failed(errors, elapsedMs())
      }

      val classBytes = readClassFiles(classesDir)
      if (classBytes.isEmpty()) {
        return ClassesOutcome.Failed(
          listOf(ValidationError(fileName, "Exploration produced no compiled classes")),
          elapsedMs(),
        )
      }

      if (!skipGuards) {
        val siblings = classBytes.keys
        val secErrors =
          classBytes.entries.flatMap { (clsName, bytes) ->
            BytecodeGuard.verify(clsName, bytes, siblings).map { msg ->
              ValidationError(fileName, msg)
            }
          }
        if (secErrors.isNotEmpty()) {
          return ClassesOutcome.Failed(secErrors, elapsedMs())
        }
      }

      val entryClass =
        classBytes.keys.firstOrNull { it.endsWith("Kt") && !it.contains('$') }
          ?: classBytes.keys.first()
      ClassesOutcome.Ready(entryClass, classBytes, elapsedMs())
    } finally {
      workDir.toFile().deleteRecursively()
    }
  }

  private fun buildCompilerArgs(source: Path, classesDir: Path, meta: BootstrapMeta) =
    compiler.createArguments().apply {
      val cp =
        listOf(meta.androidJar.toString(), meta.bundleJar.toString())
          .joinToString(File.pathSeparator)
      val cli =
        arrayOf(
          source.toString(),
          "-d",
          classesDir.toString(),
          "-classpath",
          cp,
          "-jvm-target",
          "17",
          "-no-stdlib",
          "-no-reflect",
          "-opt-in=kotlin.RequiresOptIn",
          "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
          "-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
          "-opt-in=androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi",
          "-opt-in=androidx.wear.compose.material3.ExperimentalWearMaterial3Api",
          "-Xplugin=${meta.composeCompilerPluginJar}",
          "-P",
          "plugin:androidx.compose.compiler.plugins.kotlin:sourceInformation=true",
        )
      compiler.parseArguments(cli, this)
    }

  private fun readClassFiles(classesDir: Path): Map<String, ByteArray> {
    val result = linkedMapOf<String, ByteArray>()
    Files.walk(classesDir).use { paths ->
      paths
        .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".class") }
        .sorted()
        .forEach { file ->
          val relative = classesDir.relativize(file).toString().removeSuffix(".class")
          val className = relative.replace(File.separatorChar, '.')
          result[className] = Files.readAllBytes(file)
        }
    }
    return result
  }

  private class DiagnosticCollector(
    private val tempSource: Path,
    private val displayName: String,
  ) : MessageCollector {
    val errors = mutableListOf<ValidationError>()

    override fun clear() {
      errors.clear()
    }

    override fun hasErrors(): Boolean = errors.isNotEmpty()

    override fun report(
      severity: CompilerMessageSeverity,
      message: String,
      location: CompilerMessageSourceLocation?,
    ) {
      if (!severity.isError) return
      val where =
        if (location == null) {
          displayName
        } else {
          val file =
            if (location.path == tempSource.toString()) displayName
            else Paths.get(location.path).fileName.toString()
          "$file:${location.line}:${location.column}"
        }
      errors += ValidationError(where, message)
    }
  }
}
