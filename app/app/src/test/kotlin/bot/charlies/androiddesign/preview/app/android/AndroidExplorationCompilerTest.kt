package bot.charlies.androiddesign.preview.app.android

import bot.charlies.androiddesign.preview.app.server.ContentHasher
import bot.charlies.androiddesign.preview.compiler.ExplorationKotlinCompiler
import bot.charlies.androiddesign.preview.domain.bootstrap.BootstrapMeta
import bot.charlies.androiddesign.preview.model.ThemeOverride
import bot.charlies.androiddesign.preview.model.ValidationError
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertIs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class AndroidExplorationCompilerTest {

  private data class TestCompiledStage(
    val sourcePath: Path,
    val sourceFile: String,
    val sourceText: String,
    val designPath: Path?,
    val designTheme: ThemeOverride?,
    val entryClass: String,
    val classBytes: Map<String, ByteArray>,
    val dexBytes: ByteArray,
    val dexHash: String,
    val assetMap: Map<String, String>,
    val assetBlobs: Map<String, ByteArray>,
  )

  private sealed interface TestOutcome {
    data class Success(val compiled: TestCompiledStage) : TestOutcome

    data class Failed(val errors: List<ValidationError>) : TestOutcome
  }

  private fun compileToDexForTest(
    sourcePath: Path,
    meta: BootstrapMeta,
    snapshot: ContentHasher.Snapshot? = null,
  ): TestOutcome {
    val prepared =
      when (
        val p =
          AndroidExplorationCompiler.prepareSource(
            sourcePath = sourcePath,
            explicitDesign = null,
            snapshot = snapshot,
          )
      ) {
        is AndroidExplorationCompiler.PreparedSourceOutcome.Failed ->
          return TestOutcome.Failed(p.errors)
        is AndroidExplorationCompiler.PreparedSourceOutcome.Ready -> p.prepared
      }
    val classes =
      when (
        val c =
          ExplorationKotlinCompiler.compileSourceToClasses(
            fileName = prepared.sourceFile,
            sourceText = prepared.sourceText,
            meta = meta,
          )
      ) {
        is ExplorationKotlinCompiler.ClassesOutcome.Failed -> return TestOutcome.Failed(c.errors)
        is ExplorationKotlinCompiler.ClassesOutcome.Ready -> c
      }
    val dexBytes =
      when (
        val d =
          AndroidExplorationCompiler.lowerClassesToDex(
            fileName = prepared.sourceFile,
            classBytes = classes.classBytes,
            meta = meta,
          )
      ) {
        is AndroidExplorationCompiler.DexLowering.Failed -> return TestOutcome.Failed(d.errors)
        is AndroidExplorationCompiler.DexLowering.Ready -> d.dexBytes
      }
    return TestOutcome.Success(
      TestCompiledStage(
        sourcePath = prepared.sourcePath,
        sourceFile = prepared.sourceFile,
        sourceText = prepared.sourceText,
        designPath = prepared.designPath,
        designTheme = prepared.designTheme,
        entryClass = classes.entryClass,
        classBytes = classes.classBytes,
        dexBytes = dexBytes,
        dexHash = ContentHasher.sha256Hex(dexBytes),
        assetMap = prepared.assetMap,
        assetBlobs = prepared.assetBlobs,
      ),
    )
  }

  private fun validExploreSource(extraBody: String = ""): String =
    """
    import androidx.compose.foundation.Image
    import androidx.compose.foundation.layout.Column
    import androidx.compose.foundation.layout.padding
    import androidx.compose.material3.Text
    import androidx.compose.ui.Modifier
    import androidx.compose.ui.unit.dp
    import bot.charlies.androiddesign.preview.kit.designBoard
    import bot.charlies.androiddesign.preview.kit.designPainter

    val preview = designBoard(name = "Compiler Test") {
      direction("Main") {
        screen("home") {
          Column(modifier = Modifier.padding(16.dp)) {
            Text("Hello Android")
            $extraBody
          }
        }
      }
    }
    """
      .trimIndent()

  @Test
  fun `compiles valid exploration to DEX and collects confined assets`(@TempDir tmp: Path) {
    val meta = BootstrapMeta.locate()
    val assetsDir = tmp.resolve("assets")
    Files.createDirectories(assetsDir)
    val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3)
    Files.write(assetsDir.resolve("cover.png"), pngBytes)
    Files.writeString(
      tmp.resolve("DESIGN.md"),
      """
      ---
      version: 1
      name: Test Design
      ---
      """
        .trimIndent(),
    )
    val sourceFile = tmp.resolve("Sample.explore.kt")
    Files.writeString(
      sourceFile,
      validExploreSource(
        """Image(painter = designPainter("assets/cover.png"), contentDescription = "Cover")""",
      ),
    )

    val first = assertIs<TestOutcome.Success>(compileToDexForTest(sourceFile, meta))
    val compiled = first.compiled
    assertTrue(compiled.entryClass.endsWith("Kt"))
    assertTrue(compiled.dexBytes.size > 16)
    val magic = String(compiled.dexBytes.copyOfRange(0, 4), Charsets.US_ASCII)
    assertEquals("dex\n", magic)
    assertTrue(compiled.dexHash.length == 64)
    val expectedAssetSha = ContentHasher.sha256Hex(pngBytes)
    assertEquals(expectedAssetSha, compiled.assetMap["assets/cover.png"])
    assertEquals(pngBytes.toList(), compiled.assetBlobs[expectedAssetSha]?.toList())

    // Second compile with modified body reuses cached D8 session and yields a distinct dexHash.
    Files.writeString(sourceFile, validExploreSource("""Text("Updated copy")"""))
    val second = assertIs<TestOutcome.Success>(compileToDexForTest(sourceFile, meta))
    assertNotEquals(compiled.dexHash, second.compiled.dexHash)
  }

  @Test
  fun `rejects raw Color hex literals and alpha copy via SourceTokenLinter`(@TempDir tmp: Path) {
    val meta = BootstrapMeta.locate()
    val rawColorFile = tmp.resolve("BadColor.explore.kt")
    Files.writeString(
      rawColorFile,
      validExploreSource(
        """
        val c = androidx.compose.ui.graphics.Color(0xFFFF0000)
        Text("Bad", color = c)
        """
          .trimIndent(),
      ),
    )
    val rawFailed = assertIs<TestOutcome.Failed>(compileToDexForTest(rawColorFile, meta))
    assertTrue(
      rawFailed.errors.any { "Color" in it.message || "semantic" in it.message.lowercase() },
    )

    val alphaCopyFile = tmp.resolve("BadAlpha.explore.kt")
    Files.writeString(
      alphaCopyFile,
      validExploreSource(
        """
        val c = androidx.compose.material3.MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
        Text("Alpha", color = c)
        """
          .trimIndent(),
      ),
    )
    val alphaFailed = assertIs<TestOutcome.Failed>(compileToDexForTest(alphaCopyFile, meta))
    assertTrue(alphaFailed.errors.any { "alpha" in it.message.lowercase() })
  }

  @Test
  fun `rejects forbidden JVM IO and Runtime calls via BytecodeGuard`(@TempDir tmp: Path) {
    val meta = BootstrapMeta.locate()
    val fileAccess = tmp.resolve("BadBytecode.explore.kt")
    Files.writeString(
      fileAccess,
      validExploreSource(
        """
        val exists = java.io.File("/etc/passwd").exists()
        Text(exists.toString())
        """
          .trimIndent(),
      ),
    )
    val failed = assertIs<TestOutcome.Failed>(compileToDexForTest(fileAccess, meta))
    assertFalse(failed.errors.isEmpty())
    assertTrue(failed.errors.any { "java/io/File" in it.message || "File" in it.message })
  }

  @Test
  fun `rejects escaping designPainter paths`(@TempDir tmp: Path) {
    val meta = BootstrapMeta.locate()
    val escapeFile = tmp.resolve("EscapeAsset.explore.kt")
    Files.writeString(
      escapeFile,
      validExploreSource(
        """Image(painter = designPainter("../secret.png"), contentDescription = "Bad")""",
      ),
    )
    val failed = assertIs<TestOutcome.Failed>(compileToDexForTest(escapeFile, meta))
    assertTrue(failed.errors.any { "escape" in it.message.lowercase() })
  }

  @Test
  fun `prepareSource and compiler apply device guards without D8`(@TempDir tmp: Path) {
    val meta = BootstrapMeta.locate()
    val assetsDir = tmp.resolve("assets")
    Files.createDirectories(assetsDir)
    Files.write(assetsDir.resolve("cover.png"), byteArrayOf(1, 2, 3))
    val ok = tmp.resolve("Ok.explore.kt")
    Files.writeString(
      ok,
      validExploreSource(
        """Image(painter = designPainter("assets/cover.png"), contentDescription = "Cover")""",
      ),
    )
    val prepared =
      assertIs<AndroidExplorationCompiler.PreparedSourceOutcome.Ready>(
        AndroidExplorationCompiler.prepareSource(ok, explicitDesign = null),
      )
    val compiled =
      assertIs<ExplorationKotlinCompiler.ClassesOutcome.Ready>(
        ExplorationKotlinCompiler.compileSourceToClasses(
          prepared.prepared.sourceFile,
          prepared.prepared.sourceText,
          meta,
        ),
      )
    assertTrue(compiled.classBytes.isNotEmpty())
    assertEquals(setOf("assets/cover.png"), prepared.prepared.assetMap.keys)

    val escape = tmp.resolve("Escape.explore.kt")
    Files.writeString(
      escape,
      validExploreSource(
        """Image(painter = designPainter("../secret.png"), contentDescription = "Bad")""",
      ),
    )
    val escaped =
      assertIs<AndroidExplorationCompiler.PreparedSourceOutcome.Failed>(
        AndroidExplorationCompiler.prepareSource(escape, explicitDesign = null),
      )
    assertTrue(escaped.errors.any { "escape" in it.message.lowercase() })

    val hostile = tmp.resolve("Hostile.explore.kt")
    Files.writeString(
      hostile,
      validExploreSource(
        """
        val exists = java.io.File("/etc/passwd").exists()
        Text(exists.toString())
        """
          .trimIndent(),
      ),
    )
    val hostilePrepared =
      assertIs<AndroidExplorationCompiler.PreparedSourceOutcome.Ready>(
        AndroidExplorationCompiler.prepareSource(hostile, explicitDesign = null),
      )
    assertIs<ExplorationKotlinCompiler.ClassesOutcome.Failed>(
      ExplorationKotlinCompiler.compileSourceToClasses(
        hostilePrepared.prepared.sourceFile,
        hostilePrepared.prepared.sourceText,
        meta,
      ),
    )
  }

  @Test
  fun `prepareSource reuses snapshot source bytes and precollected assets without re-walking disk`(
    @TempDir tmp: Path,
  ) {
    val assetsDir = tmp.resolve("assets")
    Files.createDirectories(assetsDir)
    val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3, 4)
    val coverFile = assetsDir.resolve("cover.png")
    Files.write(coverFile, pngBytes)
    val sourceFile = tmp.resolve("SnapReuse.explore.kt")
    Files.writeString(
      sourceFile,
      validExploreSource(
        """Image(painter = designPainter("assets/cover.png"), contentDescription = "Cover")""",
      ),
    )

    val snapshot = ContentHasher.snapshot(sourceFile)
    assertEquals(listOf("assets/cover.png"), snapshot.assets?.map { it.relativePath })

    // Remove source and asset files after snapshotting to prove prepareSource does not re-read
    // the source file or re-walk assets/ on disk.
    Files.delete(coverFile)
    Files.delete(assetsDir)
    Files.delete(sourceFile)

    val ready =
      assertIs<AndroidExplorationCompiler.PreparedSourceOutcome.Ready>(
        AndroidExplorationCompiler.prepareSource(
          sourcePath = sourceFile,
          explicitDesign = null,
          snapshot = snapshot,
        ),
      )
    val expectedSha = ContentHasher.sha256Hex(pngBytes)
    assertEquals(expectedSha, ready.prepared.assetMap["assets/cover.png"])
    assertEquals(pngBytes.toList(), ready.prepared.assetBlobs[expectedSha]?.toList())
  }
}
