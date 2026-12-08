package bot.charlies.androiddesign.preview.render

import bot.charlies.androiddesign.preview.kit.BoardSurface
import bot.charlies.androiddesign.preview.model.ComponentCatalog

/**
 * Maps Jetpack Compose, Material 3, and Wear Compose function call names to canonical node types
 * via [ComponentCatalog].
 */
internal object CallNameMapper {
  fun map(callName: String?, surface: BoardSurface): String {
    if (callName.isNullOrBlank()) return "Component"
    val catalog =
      if (surface == BoardSurface.Wear) ComponentCatalog.wear else ComponentCatalog.phone
    return catalog.mapCall(callName)
  }

  fun isKnown(callName: String?, surface: BoardSurface): Boolean {
    if (callName.isNullOrBlank()) return false
    val catalog =
      if (surface == BoardSurface.Wear) ComponentCatalog.wear else ComponentCatalog.phone
    return catalog.isKnownCall(callName)
  }

  /** Extracts the identifier ending at or starting at [offset] in [sourceText]. */
  fun identifierAt(sourceText: String, offset: Int): String? {
    if (offset !in sourceText.indices) return null
    var start = offset
    while (start < sourceText.length && !isIdentStart(sourceText[start])) {
      start++
    }
    if (start >= sourceText.length) return null
    var end = start
    while (end < sourceText.length && isIdentPart(sourceText[end])) {
      end++
    }
    if (end <= start) return null
    val token = sourceText.substring(start, end)
    // Skip qualifier prefixes like `MaterialTheme.` if offset landed before a member call.
    if (end < sourceText.length && sourceText[end] == '.') {
      val next = identifierAt(sourceText, end + 1)
      if (next != null) return next
    }
    return token
  }

  private fun isIdentStart(c: Char): Boolean = c.isLetter() || c == '_'

  private fun isIdentPart(c: Char): Boolean = c.isLetterOrDigit() || c == '_'
}
