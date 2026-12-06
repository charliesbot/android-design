import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import bot.charlies.androiddesign.preview.kit.*

// Fixture for LayoutlibWorkerProcessTest: pane boards inside a NavigationSuiteScaffold shell.

@Composable
private fun SuiteShell(content: @Composable () -> Unit) {
  NavigationSuiteScaffold(
    navigationItems = {
      NavigationSuiteItem(
        selected = true,
        onClick = {},
        icon = { SymbolIcon("home") },
        label = { Text("Home") },
      )
      NavigationSuiteItem(
        selected = false,
        onClick = {},
        icon = { SymbolIcon("search") },
        label = { Text("Search") },
      )
    },
  ) {
    content()
  }
}

@Composable
private fun ListPane() {
  Column(Modifier.fillMaxSize()) {
    Text("Stories", Modifier.padding(16.dp))
    FloatingActionButton(onClick = {}) { SymbolIcon("add", contentDescription = "Add") }
  }
}

val preview =
  designBoard(name = "Suite fixture") {
    direction("List detail") {
      shell { _, content -> SuiteShell(content) }
      listDetail(
        list = { ListPane() },
        detail = { Column(Modifier.fillMaxSize()) { Text("Story", Modifier.padding(24.dp)) } },
        placeholder = {
          Column(Modifier.fillMaxSize()) { Text("Pick a story", Modifier.padding(24.dp)) }
        },
      )
    }
    direction("Supporting") {
      shell { _, content -> SuiteShell(content) }
      supportingPane(
        main = { Column(Modifier.fillMaxSize()) { Text("Story", Modifier.padding(24.dp)) } },
        supporting = {
          Column(Modifier.fillMaxSize()) { Text("Related", Modifier.padding(16.dp)) }
        },
      )
    }
  }
