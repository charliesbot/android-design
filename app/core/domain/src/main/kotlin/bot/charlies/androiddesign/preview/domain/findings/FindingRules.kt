package bot.charlies.androiddesign.preview.domain.findings

import bot.charlies.androiddesign.preview.domain.DatePickerSpec
import bot.charlies.androiddesign.preview.model.Axis
import bot.charlies.androiddesign.preview.model.Bounds
import bot.charlies.androiddesign.preview.model.BundledFont
import bot.charlies.androiddesign.preview.model.Finding
import bot.charlies.androiddesign.preview.model.FindingRule
import bot.charlies.androiddesign.preview.model.LayoutNode
import bot.charlies.androiddesign.preview.model.LayoutTree
import bot.charlies.androiddesign.preview.model.M3Component
import bot.charlies.androiddesign.preview.model.NavigationNodes
import bot.charlies.androiddesign.preview.model.Severity
import bot.charlies.androiddesign.preview.model.SizeClass
import bot.charlies.androiddesign.preview.model.SurfaceSpec
import bot.charlies.androiddesign.preview.model.SurfaceSpecs
import bot.charlies.androiddesign.preview.model.TypeRole
import kotlin.math.hypot
import kotlin.math.round

/**
 * The checks a rendered view must pass, run over its layout tree: touch targets, fonts, clipped or
 * truncated text, contrast, a primary action at least as tall as its rivals, one FAB per pane,
 * content past the view's edges, a compact carousel with too many text items, a docked toolbar
 * drawn with a navigation bar, and a list pane beside an empty detail pane. [tree] arrives with its
 * nodes and no findings yet. Findings come out in rule order, then in document order.
 *
 * A node with no area is not laid out (a closed overlay is never composed), so the rules that
 * measure geometry skip it. While a modal sheet or dialog is open, everything outside it is inert
 * behind the scrim: it is exempt from the touch target and contrast rules, and the primary action
 * check is skipped. A `Scrim` node does the same for what it covers among the nodes composed before
 * it, which is how a manual modal sheet hides the screen under it.
 */
object FindingRules {
  /** Interactive controls are measured against this touch area, unless the catalog sets another. */
  const val MIN_TARGET_DP = 48f

  /** Rounding slack for the touch target. */
  private const val TARGET_SLACK_DP = 0.05f

  /** The accessibility action of a node that takes taps, its own or for the controls inside it. */
  private const val CLICK_ACTION = "click"

  /** The primary may be this much shorter than the tallest action. */
  private const val PRIMARY_SLACK_DP = 1f

  /** Slack on the view edges. */
  private const val EDGE_SLACK_DP = 1f

  private const val MAX_OFFSCREEN = 5

  /** Slack on a child reaching past its parent or the window. */
  private const val OVERFLOW_SLACK_DP = 0.5f

  /** Bundled faces by lowercase family. */
  private val bundledFonts: Map<String, BundledFont> =
    BundledFont.entries.associateBy { it.family.lowercase() }

  /**
   * The findings of [tree], under the rules of [surface], which is its view's by default.
   * [emptyDetailLists] are the list screens the view shows beside a detail pane with no
   * placeholder: the tree holds no node for an empty pane, so the renderer reports them.
   */
  fun evaluate(
    tree: LayoutTree,
    surface: SurfaceSpec = SurfaceSpecs.forView(tree.view),
    emptyDetailLists: List<String> = emptyList(),
  ): List<Finding> {
    val view = View(tree, surface)
    val raw =
      touchTargets(view) +
        fonts(view) +
        clippedText(view) +
        croppedByCarouselItem(view) +
        undrawnText(view) +
        truncatedText(view) +
        truncatedLabels(view) +
        contrast(view) +
        primaryLargest(view) +
        oneFab(view) +
        offscreen(view) +
        overflow(view) +
        roundEdgeClipped(view) +
        cornerClipped(view) +
        carouselItems(view) +
        dockedToolbarWithNavBar(view) +
        fullScreenDatePicker(view) +
        lineLength(view) +
        weightCollapsed(view) +
        arrangementNoSpace(view) +
        emptyDetailPane(emptyDetailLists)
    return raw.map { finding ->
      finding.copy(
        reference = finding.reference ?: finding.rule.reference,
        hint = finding.hint ?: finding.rule.hint,
      )
    }
  }

  // region the view

  private class View(val tree: LayoutTree, val surface: SurfaceSpec) {
    val nodes: List<LayoutNode> = tree.nodes
    private val byId: Map<String, LayoutNode> = buildMap {
      nodes.forEach { putIfAbsent(it.id, it) }
    }

    /** Open modal surfaces: a sheet or dialog node that takes up space. */
    private val modals: Set<String> =
      nodes
        .filter { it.type in surface.modalNames && it.isLaidOut && !it.isDropdown }
        .map { it.id }
        .toSet()

    /** A docked date picker is a dropdown, not a modal: the screen stays live behind it. */
    private val LayoutNode.isDropdown: Boolean
      get() = type == DATE_PICKER && variant == DatePickerSpec.Variant.Docked.wire

    /**
     * Laid out scrims, with each one's place in document order. A scrim draws over the nodes
     * composed before it, so its position in the tree is its place in the drawing order.
     */
    private val scrims: List<IndexedValue<LayoutNode>> =
      nodes.withIndex().filter { (_, node) ->
        node.type == M3Component.Scrim.wire && node.isLaidOut
      }

    private val order: Map<String, Int> = buildMap {
      nodes.forEachIndexed { index, node -> putIfAbsent(node.id, index) }
    }

    /** A modal surface or a scrim is open, so part of the view is inert behind it. */
    val modalOpen: Boolean
      get() = modals.isNotEmpty() || scrims.isNotEmpty()

    /** The parents of [node], nearest first. Stops on a cycle or a missing parent. */
    /** Every node below [node], at any depth. */
    fun descendants(node: LayoutNode): Sequence<LayoutNode> =
      nodes.asSequence().filter { other -> ancestors(other).any { it.id == node.id } }

    fun ancestors(node: LayoutNode): Sequence<LayoutNode> = sequence {
      val seen = mutableSetOf(node.id)
      var parent = node.parent?.let(byId::get)
      while (parent != null && seen.add(parent.id)) {
        yield(parent)
        parent = parent.parent?.let(byId::get)
      }
    }

    /** The carousel item [node] is in or is: the nearest one of itself and its parents. */
    fun carouselItem(node: LayoutNode): LayoutNode? =
      (sequenceOf(node) + ancestors(node)).firstOrNull { item ->
        item.parent?.let(byId::get)?.type == CAROUSEL
      }

    /**
     * True for a node that is inert: outside every open modal, or composed before a scrim that
     * covers it. A manual modal sheet (`Scrim` then `BottomSheet`) has no modal node of its own, so
     * the scrim is what marks the screen behind it.
     */
    fun isBehindModal(node: LayoutNode): Boolean =
      (modals.isNotEmpty() && node.id !in modals && ancestors(node).none { it.id in modals }) ||
        isBehindScrim(node)

    private fun isBehindScrim(node: LayoutNode): Boolean {
      val index = order[node.id] ?: return false
      return scrims.any { (scrimIndex, scrim) ->
        index < scrimIndex &&
          ancestors(scrim).none { it.id == node.id } &&
          scrim.bounds.covers(node.bounds)
      }
    }

    private fun Bounds.covers(other: Bounds): Boolean =
      other.x >= x - EDGE_SLACK_DP &&
        other.y >= y - EDGE_SLACK_DP &&
        other.x + other.width <= x + width + EDGE_SLACK_DP &&
        other.y + other.height <= y + height + EDGE_SLACK_DP
  }

  // endregion

  // region touch-target

  private fun touchTargets(view: View): List<Finding> =
    view.nodes
      .filter {
        it.type in view.surface.interactiveTypes && it.isLaidOut && !view.isBehindModal(it)
      }
      .mapNotNull { node ->
        val target = view.clickTarget(node)
        val width = maxOf(target.bounds.width, target.touch?.width ?: 0f)
        val height = maxOf(target.bounds.height, target.touch?.height ?: 0f)
        val min = view.surface.minTouchTargetDp
        if (width < min - TARGET_SLACK_DP || height < min - TARGET_SLACK_DP) {
          errorFinding(
            node,
            FindingRule.TouchTarget,
            "${dp(width)} x ${dp(height)} dp, needs ${dp(min)} x ${dp(min)}",
          )
        } else {
          null
        }
      }

  /**
   * The node whose touch area a tap on [node] lands in. A control with no actions of its own, such
   * as a `RadioButton(onClick = null)` in a `selectable` row, takes its taps through the nearest
   * parent that is clickable, so that parent's area is the target. Any other node is its own
   * target.
   */
  private fun View.clickTarget(node: LayoutNode): LayoutNode {
    if (!node.a11y?.actions.isNullOrEmpty()) return node
    return ancestors(node).firstOrNull { CLICK_ACTION in it.a11y?.actions.orEmpty() } ?: node
  }

  // endregion

  // region font

  private fun fonts(view: View): List<Finding> =
    view.nodes.mapNotNull { node ->
      val family = node.text?.font ?: return@mapNotNull null
      val name = displayName(family).lowercase()
      val role = node.roles?.type
      val group = role?.let(view.surface.typeRoles::get)
      val bundled = bundledFonts[name]
      val platform = view.surface.platformFontFamilies.any { it.lowercase() == name }
      // Only the Material surface names its roles with TypeRoles; a platform surface keeps the
      // plain type groups.
      val typeRole =
        role?.takeIf { view.surface.platformFontFamilies.isEmpty() }?.let(TypeRole::fromWire)
      val detail =
        when {
          bundled == null && !platform -> "${displayName(family)} is not a bundled font"
          bundled == null -> null
          group == null && !bundled.setsAnyText ->
            "${displayName(family)} is for ${bundled.scope} text, not ${role ?: "plain text"}"
          group != null && !bundled.allows(group, typeRole) ->
            "${displayName(family)} is for ${bundled.scope} text, not $role"
          else -> null
        }
      detail?.let { errorFinding(node, FindingRule.Font, it) }
    }

  private fun displayName(family: String): String =
    family.substringBefore(',').trim().trim('"', '\'').trim()

  // endregion

  // region text-clipped, text-truncated, label-truncated

  /** Overflow that no ellipsis excuses: glyphs cut off with nothing to say so. */
  private fun clippedText(view: View): List<Finding> =
    view.nodes
      .filter { it.text?.let { text -> text.overflow && !text.truncated } == true }
      .map { errorFinding(it, FindingRule.TextClipped, "text is cut off with no ellipsis") }

  /**
   * Text with characters that drew no glyphs, or drew at zero width: a neighbor took all the room
   * it was given. A node that is not laid out, sits behind a modal, or is in a carousel item (the
   * mask hides item text by size, and `itemSize` decides what shows) draws nothing on purpose.
   * Empty text is never reported as undrawn.
   */
  private fun undrawnText(view: View): List<Finding> =
    view.nodes
      .filter {
        it.text?.undrawn == true &&
          it.isLaidOut &&
          !view.isBehindModal(it) &&
          view.carouselItem(it) == null
      }
      .map { errorFinding(it, FindingRule.TextClipped, "text has no room: drawn 0 dp wide") }

  /**
   * A text in a carousel item that extends past the item's visible edges. The carousel's mask crops
   * an item on both sides (a large item is laid out wider than it shows), and the tree records the
   * item as the mask shows it, so a text that starts or ends outside it is cut off. A text is
   * judged by the glyphs it drew, as the round-edge rule does, since a centered text's box spans
   * the item while its glyphs do not; without them, by its unclipped layout box. The item's bounds
   * are also cut to its carousel's (and so to the window), so an edge that sits on the carousel's
   * is not the mask's.
   */
  private fun croppedByCarouselItem(view: View): List<Finding> =
    view.nodes.mapNotNull { node ->
      if (node.text == null || !node.isLaidOut || view.isBehindModal(node)) return@mapNotNull null
      val item = view.carouselItem(node) ?: return@mapNotNull null
      if (!item.isLaidOut) return@mapNotNull null
      val box = node.text?.ink ?: node.layout ?: node.bounds
      // Where the carousel cuts the item (its own edge, which is inside the window), the carousel
      // clips the text: that is scrolling, not the mask.
      val carousel = view.tree.nodes.firstOrNull { it.id == item.parent }
      val start = carousel?.bounds?.x ?: 0f
      val end = carousel?.right() ?: view.tree.view.width.toFloat()
      val before = if (item.bounds.x <= start + EDGE_SLACK_DP) 0f else item.bounds.x - box.x
      val past = if (item.right() >= end - EDGE_SLACK_DP) 0f else box.right() - item.right()
      val detail =
        when {
          before > OVERFLOW_SLACK_DP ->
            "text starts ${dp(before)} dp before the visible edge of carousel item ${item.id}: " +
              "the carousel's mask crops the item, so the start of the text is cut off"
          past > OVERFLOW_SLACK_DP ->
            "text ends ${dp(past)} dp past the visible edge of carousel item ${item.id}: " +
              "the carousel's mask crops the item, so the end of the text is cut off"
          else -> null
        }
      detail?.let { errorFinding(node, FindingRule.TextClipped, it) }
    }

  private fun truncatedText(view: View): List<Finding> =
    view.nodes
      .filter { it.text?.truncated == true && it.type !in view.surface.labelTypes }
      .map { node ->
        val lines = node.text?.lines ?: 1
        Finding(
          id = node.id,
          rule = FindingRule.TextTruncated,
          severity = Severity.Info,
          detail = "$lines ${if (lines == 1) "line" else "lines"}, ellipsized",
        )
      }

  private fun truncatedLabels(view: View): List<Finding> =
    view.nodes
      .filter { it.type in view.surface.labelTypes }
      .mapNotNull { node ->
        val text = node.text ?: return@mapNotNull null
        val detail =
          when {
            text.truncated -> "label is cut off with an ellipsis"
            text.lines > 1 -> "label wraps to ${text.lines} lines"
            else -> null
          }
        detail?.let { errorFinding(node, FindingRule.LabelTruncated, it) }
      }

  // endregion

  // region contrast

  private fun contrast(view: View): List<Finding> =
    view.nodes
      .filter { it.text != null && !view.isBehindModal(it) }
      .mapNotNull { node ->
        val content = node.colors?.content ?: return@mapNotNull null
        val backdrop =
          node.colors?.container
            ?: view.ancestors(node).firstNotNullOfOrNull { it.colors?.container }
            ?: return@mapNotNull null
        val ratio = Contrast.ratio(content, backdrop) ?: return@mapNotNull null
        val need = Contrast.requiredRatio(view.surface, node.roles?.type)
        if (ratio < need) {
          errorFinding(node, FindingRule.Contrast, "${number(ratio)}:1, needs ${number(need)}:1")
        } else {
          null
        }
      }

  // endregion

  // region primary-largest, per pane

  private fun primaryLargest(view: View): List<Finding> {
    if (view.modalOpen) return emptyList()
    val actions =
      view.nodes.filter { node ->
        node.type in view.surface.actionTypes &&
          node.isLaidOut &&
          // Navigation chrome is not compared with the primary action.
          view.ancestors(node).none { it.type in view.surface.navigationNames }
      }
    val largestByPane =
      actions.groupBy(::pane).mapValues { (_, group) -> group.maxBy { it.bounds.height } }
    return view.nodes
      .filter { it.primary && it.isLaidOut }
      .mapNotNull { primary ->
        val largest = largestByPane[pane(primary)] ?: return@mapNotNull null
        if (primary.bounds.height >= largest.bounds.height - PRIMARY_SLACK_DP) {
          null
        } else {
          errorFinding(
            primary,
            FindingRule.PrimaryLargest,
            "${dp(primary.bounds.height)} dp tall, shorter than ${largest.id} (${dp(largest.bounds.height)} dp)",
          )
        }
      }
  }

  /**
   * The pane a node belongs to: the screen named by its `<screen>/` id prefix, or the empty string
   * for plain ids: the requested screen's when it is the only pane, or an app shell's own chrome
   * when the screens inside it are prefixed. A list-detail view draws more than one screen, and
   * each keeps its own primary action and floating action button.
   */
  private fun pane(node: LayoutNode): String =
    node.id
      .removePrefix(bot.charlies.androiddesign.preview.domain.layout.LayoutSummary.PANE_PREFIX)
      .substringBefore('/', "")

  // endregion

  // region one-fab, per pane

  private fun oneFab(view: View): List<Finding> =
    view.nodes
      .filter {
        it.type in view.surface.fabNames &&
          it.isLaidOut &&
          view.ancestors(it).none { anc -> anc.type in view.surface.fabNames }
      }
      .groupBy(::pane)
      .values
      .filter { it.size > 1 }
      .flatMap { fabs ->
        val detail =
          "${fabs.size} floating action buttons (${fabs.joinToString { it.id }}), keep one"
        fabs.drop(1).map { errorFinding(it, FindingRule.OneFab, detail) }
      }

  // endregion

  // region offscreen

  /**
   * Content wider than the view: Android has no horizontal page scroll. A node is flagged when it
   * ends past the right edge or starts before the left edge while still reaching into the view. A
   * node entirely off the left edge is hidden on purpose. A child of a flagged node is left out, so
   * the cause is named before its children, and at most five are reported.
   */
  private fun offscreen(view: View): List<Finding> {
    val width = view.tree.view.width.toFloat()
    val flagged =
      view.nodes.filter { node ->
        node.isLaidOut &&
          (node.right() > width + EDGE_SLACK_DP ||
            (node.bounds.x < -EDGE_SLACK_DP && node.right() > EDGE_SLACK_DP))
      }
    val flaggedIds = flagged.map { it.id }.toSet()
    return flagged
      .filter { node -> node.parent == null || node.parent !in flaggedIds }
      .take(MAX_OFFSCREEN)
      .map { node ->
        val detail =
          if (node.right() > width + EDGE_SLACK_DP) {
            "ends at ${dp(node.right())} dp, the view is ${dp(width)} dp wide"
          } else {
            "starts at ${dp(node.bounds.x)} dp, before the view"
          }
        errorFinding(node, FindingRule.Offscreen, detail)
      }
  }

  private fun LayoutNode.right(): Float = bounds.x + bounds.width

  // endregion

  // region overflow

  /**
   * A node laid out wider than its parent or past the edge of the view. The tree's bounds clip to
   * the window, so this reads the unclipped layout box ([LayoutNode.layout]) where there is one: a
   * row of icon buttons that needs more width than its cell gets is cut off, and the bounds alone
   * show a box that fits. What [offscreen] already reports is left to it. An overlay (a menu,
   * tooltip or docked picker beside its anchor, a sheet or dialog over a list-detail pane) is
   * measured against the view only, not the parent it opens from. Children of a carousel or a tab
   * row scroll sideways and are exempt, as is anything behind an open modal. A child of a flagged
   * node is left out, so the cause is named first, and at most five are reported.
   */
  private fun overflow(view: View): List<Finding> {
    val width = view.tree.view.width.toFloat()
    val byId = view.nodes.associateBy { it.id }
    val flagged =
      view.nodes.mapNotNull { node ->
        if (!node.isLaidOut || view.isBehindModal(node)) return@mapNotNull null
        if (
          view.ancestors(node).any {
            it.scrollsHorizontally || it.type in view.surface.horizontalScrollers
          }
        ) {
          return@mapNotNull null
        }
        if (node.right() > width + EDGE_SLACK_DP || node.bounds.x < -EDGE_SLACK_DP) {
          return@mapNotNull null
        }
        val box = node.layout ?: node.bounds
        // An overlay is a tree child of its anchor or of the pane it opens from, but it draws over
        // the window, not inside that parent: only the view bounds it.
        val parent =
          node.parent?.let(byId::get)?.takeIf {
            it.isLaidOut && node.type !in view.surface.overlayNames
          }
        val parentBox = parent?.let { it.layout ?: it.bounds }
        val pastParent = parentBox?.let { box.right() - it.right() } ?: 0f
        val beforeParent = parentBox?.let { it.x - box.x } ?: 0f
        val pastView = box.right() - width
        when {
          pastParent > OVERFLOW_SLACK_DP -> node to "ends ${dp(pastParent)} dp past ${parent?.id}"
          beforeParent > OVERFLOW_SLACK_DP ->
            node to "starts ${dp(beforeParent)} dp before ${parent?.id}"
          pastView > OVERFLOW_SLACK_DP -> node to "ends ${dp(pastView)} dp past the view"
          else -> null
        }
      }
    val flaggedIds = flagged.map { it.first.id }.toSet()
    return flagged
      .filter { (node, _) -> node.parent == null || node.parent !in flaggedIds }
      .take(MAX_OFFSCREEN)
      .map { (node, detail) -> errorFinding(node, FindingRule.Overflow, detail) }
  }

  private fun Bounds.right(): Float = x + width

  // endregion

  // region round-edge-clipped

  /**
   * On a round view, a control or a text whose bounds reach past the circle inscribed in the view:
   * the display cuts off what sticks out. A scrolling list is exempt (its items scroll clear, and
   * Wear's list transforms them at the edge): a scrolling Screen, and an AlertDialog whose content
   * did not fit, which upstream then shows as a list. So are the components the catalog makes for
   * the edge (a dialog's own full-screen box among them, while the buttons of a fixed dialog are
   * still checked), and anything behind an open modal. The worst corner is reported.
   *
   * A progress ring takes a band at its own edge: the padding plus the stroke it recorded, from
   * Wear's defaults at render time. A node whose center lies inside a ring must keep its corners
   * inside the ring's inner circle, and one that fits the display but reaches into a band is
   * reported as reaching into the ring (by the deepest reach when rings overlap).
   */
  private fun roundEdgeClipped(view: View): List<Finding> {
    if (!view.tree.view.round) return emptyList()
    val width = view.tree.view.width.toFloat()
    val height = view.tree.view.height.toFloat()
    val centerX = width / 2
    val centerY = height / 2
    val radius = minOf(width, height) / 2
    val rings = rings(view)
    return view.nodes
      .filter { node ->
        node.isLaidOut &&
          (node.type in view.surface.actionTypes || node.text != null) &&
          node.type !in view.surface.roundEdgeNames &&
          !view.isBehindModal(node) &&
          !node.scrolls &&
          view.ancestors(node).none { it.scrolls }
      }
      .mapNotNull { node ->
        // A text is judged by the lines it drew; a control by its bounds.
        val b = node.text?.ink?.takeIf { node.type !in view.surface.actionTypes } ?: node.bounds
        val right = b.x + b.width
        val reach =
          listOf(b.x to b.y, right to b.y, b.x to b.y + b.height, right to b.y + b.height).maxOf {
            (x, y) ->
            hypot(x - centerX, y - centerY)
          }
        val outside = reach - radius
        val intoRing = rings.maxOfOrNull { it.intrusion(b) } ?: 0f
        when {
          outside > EDGE_SLACK_DP ->
            errorFinding(
              node,
              FindingRule.RoundEdgeClipped,
              "reaches ${dp(outside)} dp outside the round edge",
            )
          intoRing > EDGE_SLACK_DP ->
            errorFinding(
              node,
              FindingRule.RoundEdgeClipped,
              "reaches ${dp(intoRing)} dp into the progress ring",
            )
          else -> null
        }
      }
  }

  /** A progress ring as laid out: its center, outer radius and the band it takes inside that. */
  private class RingBand(val x: Float, val y: Float, val radius: Float, val band: Float) {
    /**
     * How far [b] reaches past the ring's inner circle, or 0 when its center lies outside the ring
     * (a node beside or below the ring is not drawn inside it).
     */
    fun intrusion(b: Bounds): Float {
      if (hypot(b.x + b.width / 2 - x, b.y + b.height / 2 - y) > radius) return 0f
      val reach =
        listOf(b.x, b.x + b.width).maxOf { cx ->
          listOf(b.y, b.y + b.height).maxOf { cy -> hypot(cx - x, cy - y) }
        }
      return maxOf(0f, reach - (radius - band))
    }
  }

  /**
   * The progress rings that recorded their band, were laid out, and are not behind an open modal (a
   * dialog is drawn over a ring, not inside it).
   */
  private fun rings(view: View): List<RingBand> =
    view.nodes
      .filter { node -> node.ring != null && node.isLaidOut && !view.isBehindModal(node) }
      .map { node ->
        val b = node.bounds
        RingBand(
          x = b.x + b.width / 2,
          y = b.y + b.height / 2,
          radius = minOf(b.width, b.height) / 2,
          band = checkNotNull(node.ring).inset,
        )
      }

  // endregion

  // region corner-clipped

  /**
   * A control or a text that reaches into the rounded corner of a shape that clips it: a Card, or a
   * container its style gives a `container` and a corner `shape` (the tree records both as
   * [LayoutNode.clip], and a text's own style can clip it too). The corner cuts off what lies past
   * its arc, so content flush against an unpadded card loses its first letters. As on the round
   * edge, a text is judged by the lines it drew and a control by its bounds; a text whose lines
   * were not measured is skipped, since a component that draws its text inside its own padding (a
   * list item) has a box that says nothing about where the glyphs are. The deepest reach into any
   * clipping shape is reported.
   */
  private fun cornerClipped(view: View): List<Finding> =
    view.nodes
      .filter { node ->
        node.isLaidOut && (node.type in view.surface.actionTypes || node.text != null)
      }
      .mapNotNull { node ->
        val b =
          if (node.type in view.surface.actionTypes) node.bounds
          else node.text?.ink ?: return@mapNotNull null
        val (shape, reach) =
          (sequenceOf(node) + view.ancestors(node))
            .filter { it.clip != null && it.isLaidOut }
            .map { it to cornerReach(it, b) }
            .maxByOrNull { it.second } ?: return@mapNotNull null
        if (reach <= EDGE_SLACK_DP) return@mapNotNull null
        errorFinding(
          node,
          FindingRule.CornerClipped,
          "reaches ${dp(reach)} dp into the ${dp(cornerRadius(shape))} dp corner of ${shape.id}",
        )
      }

  /** The shape [node] clips to: its bounds grown by the clip's outset. */
  private fun clipBox(node: LayoutNode): Bounds {
    val outset = checkNotNull(node.clip).outset
    val b = node.bounds
    return Bounds(b.x - outset, b.y - outset, b.width + 2 * outset, b.height + 2 * outset)
  }

  /** The corner radius of [node]'s clip, at most half its shape's shorter side. */
  private fun cornerRadius(node: LayoutNode): Float {
    val box = clipBox(node)
    return minOf(checkNotNull(node.clip).radius, box.width / 2, box.height / 2)
  }

  /**
   * How far [b] reaches past the arcs of [shape]'s rounded corners: for each corner of [b] that
   * lies in a corner square of the shape, its distance from that corner's arc center less the
   * radius. A point past the shape's straight edges is measured from the edge it crossed, which the
   * overflow rule reports on its own.
   */
  private fun cornerReach(shape: LayoutNode, b: Bounds): Float {
    val box = clipBox(shape)
    val r = cornerRadius(shape)
    if (r <= 0f) return 0f
    val left = box.x + r
    val right = box.right() - r
    val top = box.y + r
    val bottom = box.y + box.height - r
    return listOf(b.x, b.right()).maxOf { x ->
      listOf(b.y, b.y + b.height).maxOf { y ->
        val px = x.coerceIn(box.x, box.right())
        val py = y.coerceIn(box.y, box.y + box.height)
        val cx = if (px < left) left else if (px > right) right else return@maxOf 0f
        val cy = if (py < top) top else if (py > bottom) bottom else return@maxOf 0f
        maxOf(0f, hypot(px - cx, py - cy) - r)
      }
    }
  }

  // endregion

  // region carousel-items

  /**
   * Material: "At compact breakpoints, only show more than three items if the items are easy to
   * understand and recognize." A carousel at a compact view is flagged when more than three of its
   * items that hold text show inside the view. That is a caution in Material, so it is info.
   *
   * The carousel keeps every item it composes laid out, and the ones past the last visible item sit
   * inside that item's bounds, so an item that lies within an earlier item's bounds is hidden and
   * not counted. A centered hero shows one more small item than this counts, which cannot reach
   * four.
   */
  private fun carouselItems(view: View): List<Finding> {
    val width = view.tree.view.width.toFloat()
    if (width >= SizeClass.MEDIUM_MIN_DP) return emptyList()
    val children = view.nodes.filter { it.parent != null }.groupBy { it.parent }
    return view.nodes
      .filter { it.type == CAROUSEL && it.isLaidOut }
      .mapNotNull { carousel ->
        val inView =
          children[carousel.id].orEmpty().filter { item ->
            item.isLaidOut && item.bounds.x < width - EDGE_SLACK_DP && item.right() > EDGE_SLACK_DP
          }
        val shown = inView.filterIndexed { i, item ->
          holdsText(item, children) && inView.take(i).none { it.contains(item) }
        }
        if (shown.size > MAX_COMPACT_CAROUSEL_ITEMS) {
          Finding(
            id = carousel.id,
            rule = FindingRule.CarouselItems,
            severity = Severity.Info,
            detail =
              "${shown.size} items with text show at ${dp(width)} dp; Material shows at most " +
                "$MAX_COMPACT_CAROUSEL_ITEMS at compact widths unless they are easy to recognize",
          )
        } else {
          null
        }
      }
  }

  /** Whether [other] lies inside this node's bounds. */
  private fun LayoutNode.contains(other: LayoutNode): Boolean =
    other.bounds.x >= bounds.x - EDGE_SLACK_DP &&
      other.right() <= right() + EDGE_SLACK_DP &&
      other.bounds.y >= bounds.y - EDGE_SLACK_DP &&
      other.bounds.y + other.bounds.height <= bounds.y + bounds.height + EDGE_SLACK_DP

  /** Whether [node] or anything under it draws text. */
  private fun holdsText(node: LayoutNode, children: Map<String?, List<LayoutNode>>): Boolean =
    node.text != null || children[node.id].orEmpty().any { holdsText(it, children) }

  private val CAROUSEL = M3Component.Carousel.wire
  private const val MAX_COMPACT_CAROUSEL_ITEMS = 3

  // endregion

  // region docked-toolbar-nav-bar

  /**
   * Material: docked toolbars go "only at the bottom of the window, never alongside other
   * bottom-aligned elements such as a nav bar", and the navigation bar and a toolbar "sit at the
   * bottom so should not be shown at the same time". The navigation bar is declared once, around
   * the panes, so this happens when a screen with a docked toolbar is drawn where the bar shows: a
   * compact destination, or a pane beside a destination. The tree holds what the view draws at its
   * width, so a size class override is already applied.
   */
  private fun dockedToolbarWithNavBar(view: View): List<Finding> {
    if (view.nodes.none { it.type == NAVIGATION_BAR && it.isLaidOut }) return emptyList()
    return view.nodes
      .filter { it.type == DOCKED_TOOLBAR && it.isLaidOut }
      .map {
        errorFinding(
          it,
          FindingRule.DockedToolbarNavBar,
          "a docked toolbar and a navigation bar are both at the bottom; show the navigation " +
            "bar on primary pages and the toolbar on pages with actions",
        )
      }
  }

  /**
   * Material: "On compact breakpoints, such as mobile, a full-screen modal date picker is
   * recommended to increase readability and touch target size." Only a recommendation for compact
   * windows, so a full-screen date picker at medium or wider is a note, not an error.
   */
  private fun fullScreenDatePicker(view: View): List<Finding> {
    val width = view.tree.view.width.toFloat()
    if (width < SizeClass.MEDIUM_MIN_DP) return emptyList()
    return view.nodes
      .filter {
        it.type == DATE_PICKER &&
          it.isLaidOut &&
          it.variant == DatePickerSpec.Variant.FullScreen.wire
      }
      .map {
        Finding(
          id = it.id,
          rule = FindingRule.FullScreenDatePicker,
          severity = Severity.Info,
          detail =
            "a full-screen date picker is recommended on compact windows; at ${dp(width)} dp a " +
              "modal or docked one reads better",
        )
      }
  }

  // region line-length

  /**
   * Material: "Across all breakpoints, adjust margins and type styles to keep text between 40–60
   * characters per line," and "Adapt the width of the list container based on a line's length." A
   * card, a list item, or a single- or multi-line text wide enough for a line past
   * [MAX_LINE_CHARACTERS] fails. For wrapped text and containers, a character's width is measured
   * from single-line text drawn (the container's own text, else the median of the view's, else
   * [BODY_CHARACTER_WIDTH]). For single-line text, the drawn character count is measured directly
   * (capped by the string length when truncated) so short headings in wide panes are not flagged.
   * Only the outermost such container is reported.
   */
  private fun lineLength(view: View): List<Finding> {
    val viewWidth = medianCharacterWidth(view.nodes) ?: BODY_CHARACTER_WIDTH
    val candidates =
      view.nodes.filter { node ->
        node.isLaidOut &&
          when (node.type) {
            CARD,
            LIST_ITEM -> node.text != null || view.descendants(node).any { it.text != null }
            TEXT -> (node.text?.lines ?: 0) >= 1
            else -> false
          }
      }
    val wide = candidates.mapNotNull { node ->
      val text = node.text
      val (measuredWidth, characters) =
        if (node.type == TEXT && text != null && text.lines == 1) {
          val drawnWidth = text.ink?.width ?: node.bounds.width
          val chars =
            if (!text.truncated && !text.overflow) {
              text.value.length.toFloat()
            } else {
              minOf(drawnWidth / viewWidth, text.value.length.toFloat())
            }
          drawnWidth to chars
        } else {
          val own = medianCharacterWidth(listOf(node) + view.descendants(node).toList())
          node.bounds.width to (node.bounds.width / (own ?: viewWidth))
        }
      if (characters > MAX_LINE_CHARACTERS) Triple(node, measuredWidth, characters) else null
    }
    val wideIds = wide.map { it.first.id }.toSet()
    return wide
      .filter { (node, _, _) -> view.ancestors(node).none { it.id in wideIds } }
      .map { (node, width, characters) ->
        errorFinding(
          node,
          FindingRule.LineLength,
          "${dp(width)} dp wide fits about ${characters.toInt()} characters a line; " +
            "Material keeps text at 40 to 60, so give it a maxWidth, a fixed pane, or more columns",
        )
      }
  }

  /**
   * The median width of one character across [nodes]' drawn single-line text of a few words or
   * more. Wrapped and truncated text is skipped: its ink is the widest or the visible part of a
   * line, which no character count matches.
   */
  private fun medianCharacterWidth(nodes: List<LayoutNode>): Float? {
    val widths =
      nodes
        .mapNotNull { node ->
          val text = node.text ?: return@mapNotNull null
          val ink = text.ink ?: return@mapNotNull null
          val partial = text.lines != 1 || text.truncated || text.overflow
          if (partial || text.value.length < MIN_MEASURED_CHARACTERS) null
          else ink.width / text.value.length
        }
        .sorted()
    return if (widths.isEmpty()) null else widths[widths.size / 2]
  }

  private const val MAX_LINE_CHARACTERS = 60
  private const val MIN_MEASURED_CHARACTERS = 8

  /**
   * The dp a character of Material body text takes when nothing on the view can be measured; the
   * previewer draws bodyMedium and bodyLarge at about 6 to 7.
   */
  private const val BODY_CHARACTER_WIDTH = 7f
  private val CARD = M3Component.Card.wire
  private val LIST_ITEM = M3Component.ListItem.wire
  private val TEXT = M3Component.Text.wire

  // endregion

  // region weight-collapsed

  /**
   * A weighted node takes its share of what its parent has left along the parent's axis, so one
   * that measures 0 there got none: a parent that scrolls or has no bounded size along its axis
   * (Compose gives `weight` nothing to divide inside a `verticalScroll` Column), or whose other
   * children fill it. The node vanishes, so this is an error. A Spacer is exempt, since absorbing
   * the space that is left (possibly none) is its job and its tree box is empty whatever it
   * measures. A closed overlay has no size by design and a node behind an open modal is inert.
   */
  private fun weightCollapsed(view: View): List<Finding> =
    view.nodes
      .filter {
        it.weight != null &&
          it.type != M3Component.Spacer.wire &&
          it.type !in view.surface.overlayNames &&
          !view.isBehindModal(it)
      }
      .mapNotNull { node ->
        val weight = checkNotNull(node.weight)
        // The measured size, not `bounds`: those are cut to the window and to a scroll viewport, so
        // a node scrolled out of view has none.
        val size = weight.size ?: return@mapNotNull null
        val axis = if (weight.axis == Axis.Width) "width" else "height"
        if (size > OVERFLOW_SLACK_DP) return@mapNotNull null
        errorFinding(
          node,
          FindingRule.WeightCollapsed,
          "weight ${dp(weight.value)} gives it 0 dp of $axis: its parent scrolls, has no bounded " +
            "$axis, or its other children fill it; remove the weight or give the parent a " +
            "bounded size",
        )
      }

  // endregion

  // region arrangement-no-space

  /**
   * A space-* arrangement, `center` or `end` places children in the free space of the container's
   * main axis. A Row or Column that wraps its content has none: it is exactly as wide (or tall) as
   * its children and gaps, so the arrangement does nothing and the children sit flush. That is how
   * Compose behaves, and a proposal that draws it wrong never sees it, so it is a note, not an
   * error. The recorder decides [NodeArrangement.wraps] and measures [NodeArrangement.free] from
   * unclipped sizes. One child spread between has nothing to spread, with or without space, so it
   * is not reported.
   */
  private fun arrangementNoSpace(view: View): List<Finding> =
    view.nodes
      .filter { it.arrangement != null && it.isLaidOut && !view.isBehindModal(it) }
      .mapNotNull { node ->
        val arrangement = checkNotNull(node.arrangement)
        if (!arrangement.wraps || arrangement.free > OVERFLOW_SLACK_DP) return@mapNotNull null
        if (arrangement.children == 1 && arrangement.name == SPACE_BETWEEN) return@mapNotNull null
        val row = arrangement.axis == Axis.Width
        val (shape, extent) = if (row) "row" to "wide" else "column" to "tall"
        val effect =
          if (arrangement.name.startsWith("space")) "no space to spread"
          else "no room to place them in"
        Finding(
          id = node.id,
          rule = FindingRule.ArrangementNoSpace,
          severity = Severity.Info,
          detail =
            "${arrangement.name} has no effect: the $shape is only as $extent as its children, " +
              "so there is $effect. Give the $shape room on this axis" +
              if (row) {
                ", usually by weighting the pane or column that wraps it in its parent row."
              } else {
                ": weight it in its parent column, or, when a row holds it, give that row a " +
                  "height and set its verticalAlignment to stretch."
              },
        )
      }

  private const val SPACE_BETWEEN = "spaceBetween"

  // endregion

  /**
   * Material: "A single-pane layout shows a list view, while a two-pane layout shows placeholder
   * content in the detail pane." A list screen that a two-pane scene shows with nothing selected
   * and no `navigation.placeholders` entry leaves that pane empty, so it is a note on the view.
   */
  private fun emptyDetailPane(lists: List<String>): List<Finding> =
    lists.distinct().map { list ->
      Finding(
        rule = FindingRule.EmptyDetailPane,
        severity = Severity.Info,
        detail =
          "'$list' is a list pane beside an empty detail pane; with nothing selected a " +
            "two-pane layout shows placeholder content, so declare it with " +
            "navigation.placeholders: {\"$list\": \"<screen id>\"}",
      )
    }

  private val DATE_PICKER = M3Component.DatePicker.wire
  private val DOCKED_TOOLBAR = M3Component.DockedToolbar.wire
  private const val NAVIGATION_BAR = NavigationNodes.BAR

  // endregion

  private fun errorFinding(node: LayoutNode, rule: FindingRule, detail: String) =
    Finding(id = node.id, rule = rule, severity = Severity.Error, detail = detail)

  /** Whole numbers without a decimal point, others to one place. */
  private fun dp(value: Float): String = number(value.toDouble(), places = 1)

  private fun number(value: Double, places: Int = 2): String {
    val scale = Math.pow(10.0, places.toDouble())
    val rounded = round(value * scale) / scale
    return if (rounded == round(rounded)) rounded.toLong().toString() else rounded.toString()
  }
}
