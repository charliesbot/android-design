package bot.charlies.androiddesign.preview.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class ComponentTrait {
  @SerialName("navigation") Navigation,
  @SerialName("navigationItem") NavigationItem,
  @SerialName("action") Action,
  @SerialName("interactive") Interactive,
  @SerialName("label") Label,
  @SerialName("horizontalScroller") HorizontalScroller,
  @SerialName("modal") Modal,
  @SerialName("overlay") Overlay,
  @SerialName("fab") Fab,
  @SerialName("roundEdge") RoundEdge,
  @SerialName("chrome") Chrome,
  @SerialName("containerClip") ContainerClip,
  @SerialName("wearRing") WearRing,
}

@Serializable
data class ComponentCallEntry(
  val name: String,
  val m3Page: String? = null,
  val crossLayer: Boolean = false,
  val surfaceWrapper: Boolean = false,
)

@Serializable
data class ComponentEntry(
  val wire: String,
  val traits: List<ComponentTrait> = emptyList(),
  val calls: List<ComponentCallEntry> = emptyList(),
)

@Serializable
data class M3OmissionEntry(
  val reason: String,
  val why: String,
)

@Serializable
data class SurfaceCatalogData(
  val components: List<ComponentEntry>,
  val m3Choosers: Map<String, String> = emptyMap(),
  val m3Omissions: Map<String, M3OmissionEntry> = emptyMap(),
)

@Serializable
data class ComponentCatalogData(
  val phone: SurfaceCatalogData,
  val wear: SurfaceCatalogData,
)

/**
 * Validated, queryable view of a single surface's component registry loaded from
 * `/component-catalog.json`.
 */
class SurfaceCatalog(data: SurfaceCatalogData) {
  val components: List<ComponentEntry> = data.components.toList()
  val wireNames: Set<String>
  val callToWire: Map<String, String>
  val navigationNames: List<String>
  val navigationItemNames: Set<String>
  val actionTypes: Set<String>
  val interactiveTypes: Set<String>
  val labelTypes: Set<String>
  val horizontalScrollers: Set<String>
  val modalNames: Set<String>
  val overlayNames: Set<String>
  val fabNames: Set<String>
  val roundEdgeNames: Set<String>
  val containerClipTypes: Set<String>
  val wearRingTypes: Set<String>
  val crossLayerCallNames: Set<String>
  val chromeCallNames: Set<String>
  val surfaceWrapperCallNames: Set<String>
  val m3Choosers: Map<String, String> = data.m3Choosers.toMap()
  val m3Omissions: Map<String, M3OmissionEntry> = data.m3Omissions.toMap()

  init {
    val wires = LinkedHashSet<String>()
    val calls = LinkedHashMap<String, String>()
    val byTrait = ComponentTrait.entries.associateWith { LinkedHashSet<String>() }
    val navList = ArrayList<String>()
    val crossLayer = LinkedHashSet<String>()
    val chrome = LinkedHashSet<String>()
    val wrappers = LinkedHashSet<String>()

    for (component in components) {
      val wire = component.wire
      require(wire.isNotBlank()) { "Component wire name must not be blank" }
      require(wires.add(wire)) { "Duplicate component wire name '$wire'" }

      val traitSet = component.traits.toSet()
      for (trait in traitSet) {
        byTrait.getValue(trait).add(wire)
      }
      if (ComponentTrait.Navigation in traitSet) {
        navList.add(wire)
      }
      val isChrome = ComponentTrait.Chrome in traitSet
      for (call in component.calls) {
        require(call.name.isNotBlank()) { "Call name on '$wire' must not be blank" }
        require(calls.put(call.name, wire) == null) {
          "Duplicate component call name '${call.name}'"
        }
        if (call.m3Page != null) {
          require(call.m3Page.isNotBlank()) { "m3Page on '${call.name}' must not be blank" }
        }
        if (call.crossLayer) {
          crossLayer.add(call.name)
          chrome.add(call.name)
        }
        if (isChrome) {
          chrome.add(call.name)
        }
        if (call.surfaceWrapper) {
          wrappers.add(call.name)
        }
      }
    }

    val navItems = byTrait.getValue(ComponentTrait.NavigationItem).toSet()
    val actions = byTrait.getValue(ComponentTrait.Action).toSet()
    val modals = byTrait.getValue(ComponentTrait.Modal).toSet()

    wireNames = wires.toSet()
    callToWire = calls.toMap()
    navigationNames = navList.toList()
    navigationItemNames = navItems
    actionTypes = actions
    interactiveTypes = actions + navItems + byTrait.getValue(ComponentTrait.Interactive)
    labelTypes = byTrait.getValue(ComponentTrait.Label) + navItems
    horizontalScrollers = byTrait.getValue(ComponentTrait.HorizontalScroller).toSet()
    modalNames = modals
    overlayNames = modals + byTrait.getValue(ComponentTrait.Overlay)
    fabNames = byTrait.getValue(ComponentTrait.Fab).toSet()
    roundEdgeNames = byTrait.getValue(ComponentTrait.RoundEdge).toSet()
    containerClipTypes = byTrait.getValue(ComponentTrait.ContainerClip).toSet()
    wearRingTypes = byTrait.getValue(ComponentTrait.WearRing).toSet()
    crossLayerCallNames = crossLayer.toSet()
    chromeCallNames = chrome.toSet()
    surfaceWrapperCallNames = wrappers.toSet()
  }

  fun mapCall(callName: String): String = callToWire[callName] ?: callName

  fun isKnownCall(callName: String): Boolean = callName in callToWire
}

/** Single declarative source of truth for Material 3 and Wear Compose component metadata. */
object ComponentCatalog {
  private val json = Json { ignoreUnknownKeys = false }

  val phone: SurfaceCatalog
  val wear: SurfaceCatalog

  init {
    val stream =
      ComponentCatalog::class.java.getResourceAsStream("/component-catalog.json")
        ?: error("Missing /component-catalog.json resource")
    val text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    val (parsedPhone, parsedWear) = parse(text)
    phone = parsedPhone
    wear = parsedWear
  }

  fun forSurface(surface: BoardSurface): SurfaceCatalog =
    when (surface) {
      BoardSurface.Phone -> phone
      BoardSurface.Wear -> wear
    }

  internal fun parse(jsonText: String): Pair<SurfaceCatalog, SurfaceCatalog> {
    val decoded = json.decodeFromString<ComponentCatalogData>(jsonText)
    return SurfaceCatalog(decoded.phone) to SurfaceCatalog(decoded.wear)
  }
}
