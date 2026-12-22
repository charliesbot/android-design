# Component Snippets

Icons load bundled Material Symbols drawables via `painterResource(R.drawable.ic_...)` ([production-setup.md#icons](production-setup.md#icons)).

## Flexible app bar

```kotlin
val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
Scaffold(
    modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
    topBar = {
        LargeFlexibleTopAppBar(
            title = { Text("Habits") },
            subtitle = { Text("3 left today") },
            navigationIcon = { /* back icon button */ },
            actions = {
                FilledTonalIconButton(onClick = onAdd, shapes = IconButtonDefaults.shapes()) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = "Add habit")
                }
            },
            scrollBehavior = scrollBehavior,
        )
    },
) { padding -> /* content */ }
```

## XL control-led hero button

```kotlin
val height = ButtonDefaults.ExtraLargeContainerHeight
Button(
    onClick = onStart,
    shapes = ButtonDefaults.shapesFor(height),
    modifier = Modifier.fillMaxWidth().heightIn(height),
    contentPadding = ButtonDefaults.contentPaddingFor(height),
) {
    Text("Start session", style = ButtonDefaults.textStyleFor(height))
}
```

## Floating toolbar with a FAB

```kotlin
Box(Modifier.fillMaxSize()) {
    content()
    HorizontalFloatingToolbar(
        expanded = expanded,
        floatingActionButton = {
            FloatingToolbarDefaults.VibrantFloatingActionButton(onClick = onCompose) {
                Icon(painterResource(R.drawable.ic_edit), contentDescription = "Compose")
            }
        },
        colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
        modifier = Modifier.align(Alignment.BottomEnd).offset(x = -FloatingToolbarDefaults.ScreenOffset, y = -FloatingToolbarDefaults.ScreenOffset),
    ) {
        IconButton(onClick = onArchive, shapes = IconButtonDefaults.shapes()) { Icon(painterResource(R.drawable.ic_archive), contentDescription = "Archive") }
        IconButton(onClick = onLabel, shapes = IconButtonDefaults.shapes()) { Icon(painterResource(R.drawable.ic_label), contentDescription = "Label") }
    }
}
```

## FAB menu

```kotlin
var open by rememberSaveable { mutableStateOf(false) }
FloatingActionButtonMenu(
    expanded = open,
    button = {
        ToggleFloatingActionButton(checked = open, onCheckedChange = { open = it }) {
            val iconRes = if (checkedProgress > 0.5f) R.drawable.ic_close else R.drawable.ic_add
            Icon(
                painterResource(iconRes),
                contentDescription = if (open) "Close menu" else "Add",
                modifier = Modifier.animateIcon({ checkedProgress }),
            )
        }
    },
) {
    FloatingActionButtonMenuItem(onClick = onPhoto, text = { Text("Photo") }, icon = { Icon(painterResource(R.drawable.ic_photo_camera), null) })
    FloatingActionButtonMenuItem(onClick = onNote, text = { Text("Note") }, icon = { Icon(painterResource(R.drawable.ic_notes), null) })
}
```

## Connected button group

```kotlin
Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
    options.forEachIndexed { index, label ->
        ToggleButton(
            checked = selected == index,
            onCheckedChange = { selected = index },
            shapes = when (index) {
                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            },
            modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
        ) { Text(label) }
    }
}
```

## Standard button group

```kotlin
ButtonGroup(overflowIndicator = { ButtonGroupDefaults.OverflowIndicator(it) }) {
    clickableItem(onClick = onPrevious, label = "Previous", icon = { Icon(painterResource(R.drawable.ic_skip_previous), null) })
    toggleableItem(checked = playing, label = "Play", onCheckedChange = onPlayToggle, icon = { Icon(painterResource(R.drawable.ic_play_arrow), null) }, weight = 2f)
    clickableItem(onClick = onNext, label = "Next", icon = { Icon(painterResource(R.drawable.ic_skip_next), null) })
}
```

## Split button

```kotlin
SplitButtonLayout(
    leadingButton = { SplitButtonDefaults.LeadingButton(onClick = onSend) { Text("Send") } },
    trailingButton = {
        SplitButtonDefaults.TrailingButton(checked = menuOpen, onCheckedChange = { menuOpen = it }) {
            Icon(painterResource(R.drawable.ic_keyboard_arrow_down), contentDescription = "More send options")
        }
    },
)
```

## Segmented list

```kotlin
Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
    settings.forEachIndexed { index, setting ->
        SegmentedListItem(
            onClick = { onOpen(setting) },
            shapes = ListItemDefaults.segmentedShapes(index, settings.size),
            colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            leadingContent = { Icon(painterResource(setting.iconRes), null) },
            supportingContent = { Text(setting.summary) },
        ) { Text(setting.title) }
    }
}
```

## Grouped vertical menu

```kotlin
DropdownMenuPopup(expanded = open, onDismissRequest = { open = false }) {
    val groups = listOf(listOf("Rename", "Duplicate"), listOf("Delete"))
    groups.forEachIndexed { groupIndex, items ->
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(groupIndex, groups.size)) {
            items.forEachIndexed { i, item ->
                DropdownMenuItem(
                    onClick = { onAction(item) },
                    text = { Text(item) },
                    shape = MenuDefaults.itemShape(i, items.size).shape,
                )
            }
        }
        if (groupIndex < groups.lastIndex) Spacer(Modifier.height(MenuDefaults.GroupSpacing))
    }
}
```

## Navigation by window size

```kotlin
NavigationSuiteScaffold(
    navigationItems = {
        destinations.forEach { dest ->
            NavigationSuiteItem(
                selected = dest == current,
                onClick = { onNavigate(dest) },
                icon = { Icon(painterResource(dest.iconRes), contentDescription = null) },
                label = { Text(dest.label) },
            )
        }
    },
) { /* current destination */ }
```
