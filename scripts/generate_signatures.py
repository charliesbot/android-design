#!/usr/bin/env python3
"""Generates compose-signatures.md and compose-signatures-wear.md from pinned sources.

Reads versions from app/gradle/libs.versions.toml, validates Material 3 names against
scripts/material3-inventory.txt, verifies Kit DSL declarations in app/kit/.../kit/, and checks
Wear M3, Foundation, and navigation suite symbols from cached AndroidX AARs.
"""

import argparse
import io
import re
import zipfile
from dataclasses import dataclass
from pathlib import Path

from material3_inventory import find_aar, read_toml_version as _read_inventory_toml_version

ROOT = Path(__file__).resolve().parent.parent
APP_TOML = ROOT / "app/gradle/libs.versions.toml"
INVENTORY_PATH = ROOT / "scripts/material3-inventory.txt"
KIT_DIR = ROOT / "app/kit/src/main/kotlin/bot/charlies/androiddesign/preview/kit"
TOKENS_KT = ROOT / "app/core/model/src/main/kotlin/bot/charlies/androiddesign/preview/model/Tokens.kt"
GRADLE_FILES = Path.home() / ".gradle/caches/modules-2/files-2.1"
OUT_PATH = ROOT / "plugin/skills/android-design-explore/references/compose-signatures.md"
WEAR_OUT_PATH = ROOT / "plugin/skills/android-design-explore/references/compose-signatures-wear.md"

REQUIRED_M3_INVENTORY_SYMBOLS = (
    "MaterialExpressiveTheme",
    "MotionScheme.expressive",
    "MotionScheme.standard",
    "MediumFlexibleTopAppBar",
    "LargeFlexibleTopAppBar",
    "FlexibleBottomAppBar",
    "HorizontalFloatingToolbar",
    "VerticalFloatingToolbar",
    "TopAppBarDefaults.pinnedScrollBehavior",
    "TopAppBarDefaults.enterAlwaysScrollBehavior",
    "FloatingToolbarDefaults.standardFloatingToolbarColors",
    "FloatingToolbarDefaults.vibrantFloatingToolbarColors",
    "ShortNavigationBar",
    "ShortNavigationBarItem",
    "WideNavigationRail",
    "WideNavigationRailItem",
    "ModalWideNavigationRail",
    "rememberWideNavigationRailState",
    "Button",
    "FilledTonalButton",
    "OutlinedButton",
    "ButtonDefaults.shapesFor",
    "ButtonDefaults.contentPaddingFor",
    "ButtonDefaults.textStyleFor",
    "IconButton",
    "FilledTonalIconButton",
    "IconToggleButton",
    "IconButtonDefaults.shapes",
    "IconButtonDefaults.toggleableShapes",
    "IconButtonDefaults.mediumContainerSize",
    "ToggleButton",
    "FilledTonalToggleButton",
    "ButtonGroup",
    "ButtonGroupDefaults.OverflowIndicator",
    "ButtonGroupDefaults.connectedLeadingButtonShapes",
    "ButtonGroupDefaults.connectedMiddleButtonShapes",
    "ButtonGroupDefaults.connectedTrailingButtonShapes",
    "SplitButtonLayout",
    "SplitButtonDefaults.LeadingButton",
    "SplitButtonDefaults.TrailingButton",
    "FilterChip",
    "ElevatedFilterChip",
    "InputChip",
    "FilterChipDefaults.shapes",
    "FilterChipDefaults.tonalFilterChipColors",
    "InputChipDefaults.shapes",
    "InputChipDefaults.tonalInputChipColors",
    "MediumFloatingActionButton",
    "LargeFloatingActionButton",
    "MediumExtendedFloatingActionButton",
    "FloatingActionButtonMenu",
    "FloatingActionButtonMenuItem",
    "ToggleFloatingActionButton",
    "ListItem",
    "SegmentedListItem",
    "ListItemDefaults.segmentedShapes",
    "ListItemDefaults.segmentedColors",
    "ListItemDefaults.SegmentedGap",
    "ListItemDefaults.verticalAlignment",
    "LoadingIndicator",
    "ContainedLoadingIndicator",
    "LinearWavyProgressIndicator",
    "CircularWavyProgressIndicator",
    "DropdownMenuPopup",
    "DropdownMenuGroup",
    "DropdownMenuItem",
    "SelectableDropdownMenuItem",
    "CheckableDropdownMenuItem",
    "MenuDefaults.groupShape",
    "MenuDefaults.itemShape",
    "MenuDefaults.groupVibrantContainerColor",
    "MenuDefaults.rememberDropdownMenuPopupPositionProvider",
    "MenuAnchorPosition.End",
    "Slider",
    "VerticalSlider",
    "rememberSliderState",
    "RangeSlider",
    "rememberRangeSliderState",
    "RangeSliderState.startValue",
    "RangeSliderState.endValue",
    "WideNavigationRailItemDefaults.colors",
    "TextField",
    "OutlinedTextField",
    "SecureTextField",
    "OutlinedSecureTextField",
    "TextFieldDefaults.roundedShape",
    "TextFieldDefaults.tonalColors",
    "OutlinedTextFieldDefaults.roundedShape",
    "OutlinedTextFieldDefaults.tonalColors",
    "SearchBar",
    "rememberContainedSearchBarState",
    "SearchBarDefaults.containedColors",
    "SearchBarDefaults.InputField",
    "AppBarWithSearch",
    "ExpandedFullScreenContainedSearchBar",
    "ExpandedDockedSearchBarWithGap",
    "BottomSheet",
    "rememberBottomSheetState",
    "Scrim",
    "HorizontalCenteredHeroCarousel",
    "HorizontalMultiBrowseCarousel",
    "HorizontalUncontainedCarousel",
    "rememberCarouselState",
    "CarouselDefaults.ItemSpacing",
    "CarouselDefaults.ContentPadding",
    "carouselParallaxScrollEffect",
    "TooltipBox",
    "PlainTooltip",
    "RichTooltip",
    "TooltipDefaults.rememberTooltipPositionProvider",
    "TooltipDefaults.caretShape",
    "TooltipAnchorPosition.Above",
    "rememberTooltipState",
    "LocalRippleThemeConfiguration",
    "Typography",
    "ScrollField",
    "rememberScrollFieldState",
    "TimeScroll",
    "TimePickerDefaults.vibrantColors",
    "TimeInputDefaults.vibrantColors",
    "TimePickerDefaults.shapes",
    "VibrantTimePickerDialog",
    "rememberTimePickerState",
    "TimePickerDialogDefaults.DisplayModeToggle",
    "TimePickerDialogDefaults.ScrollDisplayModeToggle",
    "MaterialShapes.Cookie9Sided",
    "MaterialShapes.Flower",
    "MaterialShapes.Sunny",
    "toShape",
)


@dataclass(frozen=True)
class AarCheckSpec:
    group: str
    artifact: str
    version_key: str
    checks: tuple[tuple[str, bytes], ...]


PHONE_AAR_SPECS: tuple[AarCheckSpec, ...] = (
    AarCheckSpec(
        group="androidx.compose.material3",
        artifact="material3-adaptive-navigation-suite-android",
        version_key="androidxMaterial3",
        checks=(
            (
                "androidx/compose/material3/adaptive/navigationsuite/NavigationSuiteScaffoldKt.class",
                b"NavigationSuiteScaffold",
            ),
            (
                "androidx/compose/material3/adaptive/navigationsuite/NavigationSuiteScaffoldKt.class",
                b"NavigationSuiteItem",
            ),
        ),
    ),
)

WEAR_AAR_SPECS: tuple[AarCheckSpec, ...] = (
    AarCheckSpec(
        group="androidx.wear.compose",
        artifact="compose-material3",
        version_key="androidxWearCompose",
        checks=(
            ("androidx/wear/compose/material3/AppScaffoldKt.class", b"AppScaffold"),
            ("androidx/wear/compose/material3/ScreenScaffoldKt.class", b"ScreenScaffold"),
            ("androidx/wear/compose/material3/EdgeButtonKt.class", b"EdgeButton"),
            ("androidx/wear/compose/material3/ButtonKt.class", b"FilledTonalButton"),
            ("androidx/wear/compose/material3/CardKt.class", b"TitleCard"),
            ("androidx/wear/compose/material3/SwitchButtonKt.class", b"SwitchButton"),
            ("androidx/wear/compose/material3/AlertDialogKt.class", b"AlertDialog"),
            ("androidx/wear/compose/material3/ConfirmationDialogKt.class", b"ConfirmationDialog"),
            ("androidx/wear/compose/material3/TimeTextKt.class", b"TimeText"),
            ("androidx/wear/compose/material3/ListHeaderKt.class", b"ListHeader"),
            (
                "androidx/wear/compose/material3/CircularProgressIndicatorKt.class",
                b"CircularProgressIndicator",
            ),
            ("androidx/wear/compose/material3/CheckboxButtonKt.class", b"CheckboxButton"),
        ),
    ),
    AarCheckSpec(
        group="androidx.wear.compose",
        artifact="compose-foundation",
        version_key="androidxWearCompose",
        checks=(
            (
                "androidx/wear/compose/foundation/lazy/TransformingLazyColumnKt.class",
                b"TransformingLazyColumn",
            ),
        ),
    ),
)


def read_toml_version(path: Path, key: str) -> str:
    text = path.read_text(encoding="utf-8")
    try:
        return _read_inventory_toml_version(text, key)
    except Exception as exc:
        raise RuntimeError(f"Missing version key '{key}' in {path}") from exc


def load_inventory() -> set[str]:
    return {
        line.strip()
        for line in INVENTORY_PATH.read_text(encoding="utf-8").splitlines()
        if line.strip() and not line.startswith("#")
    }


def extract_kit_enums() -> tuple[list[str], list[str]]:
    tokens = TOKENS_KT.read_text(encoding="utf-8")
    variants_block = re.search(r"enum class PaletteVariant[^{]*\{(.*?);", tokens, re.S)
    if not variants_block:
        raise RuntimeError(f"Could not find PaletteVariant enum in {TOKENS_KT}")
    variants = re.findall(r"^  ([A-Z]\w+)\(", variants_block.group(1), re.M)

    fonts_block = re.search(r"enum class BundledFont[^{]*\{(.*?);", tokens, re.S)
    if not fonts_block:
        raise RuntimeError(f"Could not find BundledFont enum in {TOKENS_KT}")
    fonts = re.findall(r"^  ([A-Z]\w+)\(", fonts_block.group(1), re.M)
    return variants, fonts


def verify_kit_declarations() -> None:
    board_src = (KIT_DIR / "DesignBoard.kt").read_text(encoding="utf-8")
    kit_src = (KIT_DIR / "ExploreKit.kt").read_text(encoding="utf-8")
    assets_src = (KIT_DIR / "DesignAssets.kt").read_text(encoding="utf-8")

    expected_board = (
        "fun designBoard(",
        "fun wearBoard(",
        "fun direction(",
        "fun screen(",
        "fun listDetail(",
        "fun shell(",
        "fun supportingPane(",
        "fun overlay(",
    )
    for marker in expected_board:
        if marker not in board_src:
            raise RuntimeError(f"Missing '{marker}' in DesignBoard.kt")
    for marker in ("fun SymbolIcon(", "fun bundledFontFamily(", 'const val AD_PRIMARY_TAG = "ad:primary"'):
        if marker not in kit_src:
            raise RuntimeError(f"Missing '{marker}' in ExploreKit.kt")
    if "fun designPainter(" not in assets_src:
        raise RuntimeError("Missing 'fun designPainter(' in DesignAssets.kt")


def verify_aar_specs(
    specs: tuple[AarCheckSpec, ...],
    versions: dict[str, str],
    gradle_files: Path = GRADLE_FILES,
    require_cache: bool = True,
) -> None:
    """Checks each declarative AAR spec against cached Gradle artifacts."""
    for spec in specs:
        version = versions[spec.version_key]
        _, aar_path = find_aar(spec.group, spec.artifact, version, gradle_files=gradle_files)
        if aar_path is None:
            if require_cache:
                raise RuntimeError(
                    f"Missing {spec.group}:{spec.artifact} {version} AAR in {gradle_files}; run `cd app && ./gradlew :host:exportBootstrap`"
                )
            continue
        verify_aar_symbols(aar_path, spec.checks)


def verify_aar_symbols(aar_path: Path, checks) -> None:
    with zipfile.ZipFile(aar_path) as aar:
        classes_bytes = aar.read("classes.jar")
    with zipfile.ZipFile(io.BytesIO(classes_bytes)) as jar:
        names = set(jar.namelist())
        for cls_name, sym in checks:
            if cls_name not in names:
                raise RuntimeError(f"Missing class {cls_name} in {aar_path}")
            if sym not in jar.read(cls_name):
                raise RuntimeError(f"Missing symbol {sym.decode()} in {cls_name} ({aar_path})")


def verify_inventory(inventory: set[str]) -> list[str]:
    missing = [sym for sym in REQUIRED_M3_INVENTORY_SYMBOLS if sym not in inventory]
    return missing


def render_markdown(require_aar_cache: bool = False) -> str:
    inventory = load_inventory()
    missing = verify_inventory(inventory)
    if missing:
        raise RuntimeError(
            f"scripts/material3-inventory.txt is missing required symbols: {', '.join(missing)}"
        )

    verify_kit_declarations()
    variants, fonts = extract_kit_enums()

    androidx_m3 = read_toml_version(APP_TOML, "androidxMaterial3")
    verify_aar_specs(
        PHONE_AAR_SPECS,
        {"androidxMaterial3": androidx_m3},
        require_cache=require_aar_cache,
    )

    shape_samples = ", ".join(
        name.removeprefix("MaterialShapes.")
        for name in sorted(inventory)
        if name.startswith("MaterialShapes.")
    )
    phone_variants = [v for v in variants if v in ("TonalSpot", "Fidelity", "Content")]

    lines = [
        "# Compose Expressive Signature Reference",
        "",
        f"Generated by `scripts/generate_signatures.py` from pinned AndroidX M3 `{androidx_m3}`.",
        "Use exact signatures below rather than guessing parameter names from older Material versions.",
        "",
        "## Exploration Kit & Responsive Sizing (`import bot.charlies.androiddesign.preview.kit.*`)",
        "",
        "```kotlin",
        "val preview = designBoard(name = \"Exploration\", seed = 0xFFB5523BL, variant = PaletteVariant.TonalSpot, brandFont = BundledFont.Fraunces) { ... }",
        "fun direction(name: String, block: DirectionScope.() -> Unit) // non-@Composable DSL scope; hoist shared state in a plain object or inside screen {}",
        "fun screen(id: String = \"main\", content: @Composable () -> Unit) // first screen declared is start",
        "fun listDetail(id: String = \"list\", detailId: String = \"detail\", list: @Composable (onOpenDetail: () -> Unit) -> Unit, detail: @Composable () -> Unit, placeholder: (@Composable () -> Unit)? = null, listPaneWidth: Dp? = null) // listPaneWidth defaults to 360.dp expanded, 412.dp large",
        "fun shell(content: @Composable (screenId: String, content: @Composable () -> Unit) -> Unit) // app chrome around every screen; screenId is top of back stack",
        "fun supportingPane(id: String = \"main\", supportingId: String = \"supporting\", main: @Composable (onOpenSupporting: () -> Unit) -> Unit, supporting: @Composable () -> Unit)",
        "fun overlay(id: String, screen: String? = null, content: @Composable () -> Unit) // opens on active overlay inspection",
        "@Composable fun SymbolIcon(name: String, contentDescription: String? = null, modifier: Modifier = Modifier, filled: Boolean = false, size: Dp = 24.dp, tint: Color = LocalContentColor.current)",
        "@Composable fun designPainter(relativePath: String): Painter // confined beneath .explore.kt dir, e.g. \"assets/cover.jpg\"",
        "fun bundledFontFamily(font: BundledFont, weight: Int = 400, variation: String? = null): FontFamily // CSS axes, e.g. \"'wdth' 40, 'ROND' 100\"",
        "// Responsive breakpoints (LocalConfiguration/android.content.* are blocked in preview sandbox):",
        "BoxWithConstraints { val compact = maxWidth < 600.dp; val expanded = maxWidth >= 840.dp; ... }",
        "FlexBox(config = { wrap(FlexWrap.Wrap); gap(8.dp) }) { ... } // import androidx.compose.foundation.layout.{FlexBox, FlexWrap} (NoWrap default; replaces FlowRow)",
        "```",
        "",
        f"- `PaletteVariant` (phone): `{'`, `'.join(phone_variants)}`.",
        f"- `BundledFont`: `{'`, `'.join(fonts)}` (pass `brandFont = BundledFont.<Face>` on `designBoard(...)`, or `bundledFontFamily(..., variation = ...)` on a hero `Text`).",
        "- Primary CTA tag: `Modifier.testTag(\"ad:primary\")` (alias `AD_PRIMARY_TAG`).",
        "",
        "## Material 3 Expressive (`LoadingIndicator` and `MaterialShapes` need `@OptIn(ExperimentalMaterial3ExpressiveApi::class)`; `AppBarWithSearch`, `BottomSheet`, `ModalBottomSheet`, `TooltipBox`, and `carouselParallaxScrollEffect` need `@OptIn(ExperimentalMaterial3Api::class)`)",
        "",
        "```kotlin",
        "// Theme & Motion",
        "MaterialExpressiveTheme(colorScheme = ..., motionScheme = MotionScheme.expressive(), shapes = ..., typography = ...) { ... }",
        "MaterialTheme.motionScheme.fastSpatialSpec() // defaultSpatialSpec(), slowSpatialSpec(), fastEffectsSpec()",
        "Typography(fontFamily = ...) // propagates family to unset roles; Text(\"...\", color = { animatedColor }) // ColorProducer; LocalRippleThemeConfiguration",
        "",
        "// App Bars & Toolbars (subtitle only on Flexible bars)",
        "MediumFlexibleTopAppBar(title = { Text(...) }, modifier = Modifier, subtitle = { Text(...) }, navigationIcon = {}, actions = {}, scrollBehavior = ...)",
        "LargeFlexibleTopAppBar(title = { Text(...) }, modifier = Modifier, subtitle = { Text(...) }, navigationIcon = {}, actions = {}, scrollBehavior = ...)",
        "val topBarBehavior = TopAppBarDefaults.pinnedScrollBehavior(listState) // or enterAlwaysScrollBehavior(listState) (takes ScrollableState; custom lambda uses isScrollingContentAtStart)",
        "FlexibleBottomAppBar(modifier = Modifier, horizontalArrangement = ..., content = { ... })",
        "HorizontalFloatingToolbar(expanded = true, floatingActionButton = { FloatingToolbarDefaults.StandardFloatingActionButton(...) }, colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors()) { ... }",
        "VerticalFloatingToolbar(expanded = true, colors = FloatingToolbarDefaults.standardFloatingToolbarColors()) { ... }",
        "",
        "// Navigation (compact bar -> medium/expanded/large rail; railExpanded = false fits default 96.dp rail width)",
        "ShortNavigationBar { ShortNavigationBarItem(selected = ..., onClick = {}, icon = { ... }, label = { Text(...) }, iconPosition = NavigationItemIconPosition.Top) }",
        "WideNavigationRail(state = rememberWideNavigationRailState(), header = { ... }) { WideNavigationRailItem(railExpanded = false, icon = { ... }, label = { Text(...) }, selected = ..., onClick = {}, colors = WideNavigationRailItemDefaults.colors()) }",
        "ModalWideNavigationRail(state = rememberWideNavigationRailState(), hideOnCollapse = false, header = { ... }) { ... }",
        "NavigationSuiteScaffold(navigationItems = { NavigationSuiteItem(selected = ..., onClick = {}, icon = { ... }, label = { Text(...) }) }) { ... } // import androidx.compose.material3.adaptive.navigationsuite.*; around panes, call inside shell { _, content -> ... }",
        "",
        "// Buttons, Toggle/Split/Button Groups, Chips, Sliders & FABs (XS 32.dp, S 40.dp, M 56.dp, L 96.dp, XL 136.dp)",
        "Button(onClick = {}, modifier = Modifier.heightIn(56.dp), shapes = ButtonDefaults.shapesFor(56.dp), contentPadding = ButtonDefaults.contentPaddingFor(56.dp)) { Text(\"...\", style = ButtonDefaults.textStyleFor(56.dp)) }",
        "FilledTonalButton(onClick = {}, shapes = ButtonDefaults.shapesFor(40.dp)) { ... }",
        "IconButton(onClick = {}, shapes = IconButtonDefaults.shapes()) { ... } // also FilledTonalIconButton, IconToggleButton(checked = ..., onCheckedChange = {}, shapes = IconButtonDefaults.toggleableShapes()); Modifier.size(IconButtonDefaults.mediumContainerSize())",
        "ButtonGroup(overflowIndicator = { ButtonGroupDefaults.OverflowIndicator(it) }) { clickableItem(onClick = {}, label = \"...\") }",
        "Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) { // one color style per group: ToggleButton, FilledTonalToggleButton, or OutlinedToggleButton",
        "  ToggleButton(checked = ..., onCheckedChange = {}, shapes = ButtonGroupDefaults.connectedLeadingButtonShapes()) { ... }",
        "  ToggleButton(checked = ..., onCheckedChange = {}, shapes = ButtonGroupDefaults.connectedMiddleButtonShapes()) { ... }",
        "  ToggleButton(checked = ..., onCheckedChange = {}, shapes = ButtonGroupDefaults.connectedTrailingButtonShapes()) { ... }",
        "}",
        "SplitButtonLayout(leadingButton = { SplitButtonDefaults.LeadingButton(onClick = {}) { Text(\"...\") } }, trailingButton = { SplitButtonDefaults.TrailingButton(checked = ..., onCheckedChange = {}) { ... } })",
        "FilterChip(selected = ..., onClick = {}, label = { Text(\"...\") }, shapes = FilterChipDefaults.shapes(), colors = FilterChipDefaults.tonalFilterChipColors()) // also ElevatedFilterChip, InputChip(shapes = InputChipDefaults.shapes(), colors = InputChipDefaults.tonalInputChipColors())",
        "val sliderState = rememberSliderState(value = 0.5f, trackRange = 0f..1f); Slider(state = sliderState, onValueChange = { sliderState.value = it }) // also VerticalSlider",
        "val rangeState = rememberRangeSliderState(startValue = 0.2f, endValue = 0.8f); RangeSlider(state = rangeState, onValueChange = { rangeState.startValue = it.start; rangeState.endValue = it.endInclusive })",
        "MediumFloatingActionButton(onClick = {}) { ... } // or LargeFloatingActionButton; extended: MediumExtendedFloatingActionButton(text = { Text(\"...\") }, icon = { ... }, onClick = {}, expanded = true)",
        "FloatingActionButtonMenu(expanded = ..., button = { ToggleFloatingActionButton(checked = ..., onCheckedChange = {}) { ... } }) { FloatingActionButtonMenuItem(onClick = {}, text = {}, icon = {}) }",
        "",
        "// Lists (main body uses trailing `content` lambda, never headlineContent), Indicators, Menus, Blur & Shapes",
        "ListItem(onClick = {}, verticalAlignment = ListItemDefaults.verticalAlignment()) { Text(\"...\") }",
        "Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {",
        "  SegmentedListItem(onClick = {}, shapes = ListItemDefaults.segmentedShapes(index = i, count = n), colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh), leadingContent = {}, supportingContent = {}, trailingContent = {}) { Text(\"...\") }",
        "}",
        "LoadingIndicator(modifier = Modifier.size(48.dp)) // or ContainedLoadingIndicator()",
        "LinearWavyProgressIndicator(progress = { 0.65f }) // or CircularWavyProgressIndicator(progress = { 0.65f })",
        "DropdownMenuPopup(expanded = ..., onDismissRequest = {}) { // submenus: MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.End)",
        "  DropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 2)) {",
        "    DropdownMenuItem(onClick = {}, text = { Text(...) }, shape = MenuDefaults.itemShape(0, 3).shape)",
        "    SelectableDropdownMenuItem(selected = ..., onClick = {}, text = { Text(...) }, shapes = MenuDefaults.itemShape(1, 3))",
        "    CheckableDropdownMenuItem(checked = ..., onCheckedChange = {}, text = { Text(...) }, shapes = MenuDefaults.itemShape(2, 3))",
        "  }",
        "}",
        "Modifier.clip(MaterialShapes.Cookie9Sided.toShape()) // shapes below",
        "Modifier.blur(radius = 8.dp, edgeTreatment = BlurredEdgeTreatment(RoundedCornerShape(16.dp))) // progressive BlurRadiusSpec & BlurScope: see ../../android-design/references/blur.md",
        "",
        "// Text Fields & Search (state-based TextFieldState; SecureTextField / OutlinedSecureTextField for passwords)",
        "TextField(state = rememberTextFieldState(), label = { Text(...) }, shape = TextFieldDefaults.roundedShape, colors = TextFieldDefaults.tonalColors(), lineLimits = TextFieldLineLimits.SingleLine)",
        "OutlinedTextField(state = rememberTextFieldState(), label = { Text(...) }, shape = OutlinedTextFieldDefaults.roundedShape, colors = OutlinedTextFieldDefaults.tonalColors(), labelPosition = TextFieldLabelPosition.Inside())",
        "OutlinedSecureTextField(state = rememberTextFieldState(), label = { Text(\"Password\") }) // or SecureTextField(...)",
        "val searchState = rememberContainedSearchBarState(); SearchBar(state = searchState, colors = SearchBarDefaults.containedColors(searchState), inputField = { SearchBarDefaults.InputField(textFieldState = rememberTextFieldState(), searchBarState = searchState, onSearch = {}) })",
        "ExpandedDockedSearchBarWithGap(state = searchState, inputField = { ... }) { ... } // expanded/large; compact: ExpandedFullScreenContainedSearchBar(...)",
        "AppBarWithSearch(state = searchState, inputField = { ... })",
        "",
        "// Sheets, Scrim, Carousels & Tooltips",
        "BottomSheet(state = rememberBottomSheetState(initialValue = SheetValue.Expanded), onDismissRequest = {}) { ... } // static non-modal after Scrim filling screen (omit Alignment.BottomCenter); modal: ModalBottomSheet(...)",
        "Scrim(contentDescription = \"Dismiss\", onClick = {}, alpha = { 0.32f })",
        "HorizontalCenteredHeroCarousel(state = rememberCarouselState { n }, preferredItemWidth = 220.dp, itemSpacing = CarouselDefaults.ItemSpacing, contentPadding = CarouselDefaults.ContentPadding) { i -> ... } // also HorizontalMultiBrowseCarousel, HorizontalUncontainedCarousel",
        "TooltipBox(positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above), tooltip = { PlainTooltip(caretShape = TooltipDefaults.caretShape()) { Text(\"...\") } }, state = rememberTooltipState()) { ... } // or RichTooltip",
        "",
        "// Scroll Fields & Expressive Time Pickers",
        "val scrollState = rememberScrollFieldState(itemCount = 60, index = 0); ScrollField(state = scrollState, contentDescription = \"Minutes\") { index, _, _ -> Text(\"$index\") }",
        "val timeState = rememberTimePickerState(); TimeScroll(state = timeState, shapes = TimePickerDefaults.shapes(), toggle = { TimePickerDialogDefaults.ScrollDisplayModeToggle(...) }, colors = TimePickerDefaults.vibrantColors()) // modal: VibrantTimePickerDialog(...)",
        "```",
        "",
        f"Available `MaterialShapes`: `{shape_samples}`.",
        "",
    ]

    output = "\n".join(lines)
    if "\u2014" in output:
        raise RuntimeError("Generated compose-signatures.md contains an em-dash")
    if len(lines) > 150:
        raise RuntimeError(f"Generated compose-signatures.md is {len(lines)} lines (> 150)")
    return output


def render_wear_markdown(require_aar_cache: bool = False) -> str:
    verify_kit_declarations()
    wear_m3 = read_toml_version(APP_TOML, "androidxWearCompose")
    verify_aar_specs(
        WEAR_AAR_SPECS,
        {"androidxWearCompose": wear_m3},
        require_cache=require_aar_cache,
    )

    lines = [
        "# Wear OS Compose Signature Reference",
        "",
        f"Generated by `scripts/generate_signatures.py` from pinned Wear M3 `{wear_m3}`.",
        "Use exact signatures below rather than guessing parameter names from older Material versions.",
        "",
        "## Exploration Kit (`import bot.charlies.androiddesign.preview.kit.*`)",
        "",
        "```kotlin",
        "val preview = wearBoard(name = \"Wear\", seed = 0xFF3E8E7EL) { ... } // top-level property returning ExplorationBoard",
        "fun direction(name: String, block: DirectionScope.() -> Unit) // non-@Composable DSL scope; hoist shared state in a plain object or inside screen {}",
        "fun screen(id: String = \"main\", content: @Composable () -> Unit) // first screen declared is start",
        "fun overlay(id: String, screen: String? = null, content: @Composable () -> Unit) // opens on active overlay inspection",
        "@Composable fun SymbolIcon(name: String, contentDescription: String? = null, modifier: Modifier = Modifier, filled: Boolean = false, size: Dp = 24.dp, tint: Color = LocalContentColor.current) // Wear: pass tint = LocalContentColor.current (Wear M3) inside Wear buttons",
        "@Composable fun designPainter(relativePath: String): Painter // confined beneath .explore.kt dir, e.g. \"assets/cover.jpg\"",
        "// Responsive breakpoints (LocalConfiguration/android.content.* are blocked in preview sandbox):",
        "BoxWithConstraints { val large = maxWidth >= 225.dp; ... }",
        "```",
        "",
        "- Primary CTA tag: `Modifier.testTag(\"ad:primary\")` (alias `AD_PRIMARY_TAG`).",
        "",
        "## Wear OS Material 3 (`import androidx.wear.compose.material3.*` + `androidx.wear.compose.foundation.lazy.*`)",
        "",
        "```kotlin",
        "AppScaffold(timeText = { TimeText { timeTextCurvedText(\"10:08\") } }) { ... } // wrap once at direction/root",
        "val listState = rememberTransformingLazyColumnState(); val spec = rememberTransformationSpec()",
        "ScreenScaffold(scrollState = listState, edgeButton = { Box(Modifier.testTag(\"ad:primary\")) { EdgeButton(onClick = {}, buttonSize = EdgeButtonSize.Medium) { Text(...) } } }) { contentPadding ->",
        "  TransformingLazyColumn(state = listState, contentPadding = contentPadding) { item { Button(onClick = {}, modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) { Text(...) } } }",
        "}",
        "ScreenScaffold { contentPadding -> /* non-scrolling fixed watch screen */ }",
        "CircularProgressIndicator(progress = { 0.62f }, modifier = Modifier.fillMaxSize().padding(1.dp), startAngle = 295f, endAngle = 245f, strokeWidth = CircularProgressIndicatorDefaults.largeStrokeWidth)",
        "Button(onClick = {}, modifier = Modifier.fillMaxWidth()) { Text(...) } // FilledTonalButton, OutlinedButton",
        "IconButton(onClick = {}, shapes = IconButtonDefaults.animatedShapes()) { ... } // or FilledIconButton(onClick = {}, shapes = IconButtonDefaults.animatedShapes())",
        "val s1 = remember { MutableInteractionSource() }; ButtonGroup { FilledIconButton(onClick = {}, interactionSource = s1, modifier = Modifier.animateWidth(s1), shapes = IconButtonDefaults.animatedShapes()) { ... } }",
        "TitleCard(onClick = {}, title = { Text(...) }, time = { Text(...) }) { Text(...) } // or Card(onClick = {})",
        "SwitchButton(checked = ..., onCheckedChange = {}) { Text(...) }",
        "CheckboxButton(checked = ..., onCheckedChange = {}) { Text(...) }",
        "ListHeader { Text(...) }",
        "AlertDialog(visible = ..., onDismissRequest = {}, confirmButton = { AlertDialogDefaults.ConfirmButton(onClick = {}) }, dismissButton = { AlertDialogDefaults.DismissButton(onClick = {}) }, title = { Text(...) }, text = { Text(...) })",
        "val style = ConfirmationDialogDefaults.curvedTextStyle // read property in @Composable scope before CurvedScope lambda",
        "ConfirmationDialog(visible = ..., onDismissRequest = {}, curvedText = { confirmationDialogCurvedText(\"Done\", style) }) { ... }",
        "```",
        "",
    ]

    output = "\n".join(lines)
    if "\u2014" in output:
        raise RuntimeError("Generated compose-signatures-wear.md contains an em-dash")
    if len(lines) > 80:
        raise RuntimeError(f"Generated compose-signatures-wear.md is {len(lines)} lines (> 80)")
    return output


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--out", type=Path, default=OUT_PATH)
    parser.add_argument("--wear-out", type=Path, default=WEAR_OUT_PATH)
    args = parser.parse_args()
    markdown = render_markdown(require_aar_cache=True)
    wear_markdown = render_wear_markdown(require_aar_cache=True)
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(markdown, encoding="utf-8")
    args.wear_out.parent.mkdir(parents=True, exist_ok=True)
    args.wear_out.write_text(wear_markdown, encoding="utf-8")
    print(f"Wrote {args.out.relative_to(ROOT)} ({len(markdown.splitlines())} lines)")
    print(f"Wrote {args.wear_out.relative_to(ROOT)} ({len(wear_markdown.splitlines())} lines)")


if __name__ == "__main__":
    main()
