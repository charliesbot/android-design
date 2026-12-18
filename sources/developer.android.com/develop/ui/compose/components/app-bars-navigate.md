# Navigate from top app bar
Source: https://developer.android.com/develop/ui/compose/components/app-bars-navigate

This guide demonstrates how you can make the navigation icon in a top app bar perform navigation actions. **Note:** The example on this page uses `CenterAlignedTopAppBar`, but this is applicable to any app bar component with a `navigationIcon` parameter.

## Example

The following snippet is a minimal example of how you can implement a top app bar with a functional navigation icon. In this case, the icon takes the user to their previous destination in the app:

```
@Composable
fun TopBarNavigationExample(
navigateBack: () -> Unit,
) {
Scaffold(
topBar = {
CenterAlignedTopAppBar(
title = {
Text(
"Navigation example",
)
},
navigationIcon = {
IconButton(onClick = navigateBack) {
Icon(
painter = rememberVectorPainter(AppIcons.ArrowBack),
contentDescription = "Localized description"
)
}
},
)
},
) { innerPadding ->
Text(
"Click the back button to pop from the back stack.",
modifier = Modifier.padding(innerPadding),
)
}
}
```

### Key points about the code

Note the following in this example:
- The composable `TopBarNavigationExample` defines a parameter `navigateBack` of type `() -> Unit`.
- It passes `navigateBack` to the `IconButton` inside the `navigationIcon` parameter of `CenterAlignedTopAppBar`.

Whenever the user taps the navigation icon in the top app bar, it calls `navigateBack`.

### Pass a function

This example uses a back arrow for the icon, so the argument for `navigateBack` should take the user to the previous destination.

To do so, pass `TopBarNavigationExample` a callback that removes the current key from the back stack, such as `{ backStack.removeLastOrNull() }`. You do this inside the `entryProvider` of your `NavDisplay`. For more information about creating and modifying a back stack, see Create a back stack. For example:

```
val backStack = rememberNavBackStack(Home)

NavDisplay(
backStack = backStack,
entryProvider = entryProvider {
entry<Home> {
HomeScreen(
onNavigateToDetails = { backStack.add(Details) },
// ...
)
}
entry<Details> {
TopBarNavigationExample(
navigateBack = { backStack.removeLastOrNull() }
)
}
}
)
```
**Note:** Using the same approach, you can implement a different action for the navigation icon. For example, you can use a house icon and pass a callback that navigates to `Home`, such as `{ backStack.add(Home) }`.

## Additional resources
- Get started with Navigation 3
- App bars
