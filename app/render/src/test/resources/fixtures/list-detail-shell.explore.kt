import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import bot.charlies.androiddesign.preview.kit.*

// Fixture for LayoutlibWorkerProcessTest: list-detail boards inside an app shell with a rail.

@Composable
private fun Rail() {
  WideNavigationRail(
    header = {
      FloatingActionButton(onClick = {}) { SymbolIcon("edit", contentDescription = "Compose") }
    },
  ) {
    WideNavigationRailItem(
      railExpanded = false,
      icon = { SymbolIcon("home") },
      label = { Text("Home") },
      selected = true,
      onClick = {},
    )
    WideNavigationRailItem(
      railExpanded = false,
      icon = { SymbolIcon("settings") },
      label = { Text("Settings") },
      selected = false,
      onClick = {},
    )
  }
}

// The rail shows from medium up, except on the settings screen.
@Composable
private fun AppShell(screenId: String, content: @Composable () -> Unit) {
  BoxWithConstraints(Modifier.fillMaxSize()) {
    val showRail = maxWidth >= 600.dp && screenId != "settings"
    Row(Modifier.fillMaxSize()) {
      if (showRail) Rail()
      Box(Modifier.weight(1f).fillMaxHeight()) { content() }
    }
  }
}

@Composable
private fun ListPane() {
  Column(Modifier.fillMaxSize()) {
    Text("Stories", Modifier.padding(16.dp))
    FloatingActionButton(onClick = {}) { SymbolIcon("add", contentDescription = "Add") }
  }
}

@Composable
private fun DetailPane() {
  Column(Modifier.fillMaxSize()) { Text("Story", Modifier.padding(24.dp)) }
}

val preview =
  designBoard(name = "Rail fixture") {
    direction("Rail") {
      shell { screenId, content -> AppShell(screenId, content) }
      listDetail(
        list = { ListPane() },
        detail = { DetailPane() },
        placeholder = {
          Column(Modifier.fillMaxSize()) { Text("Pick a story", Modifier.padding(24.dp)) }
        },
      )
      screen("settings") { Column(Modifier.fillMaxSize()) { Text("Settings") } }
    }
    direction("Wide list") {
      shell { screenId, content -> AppShell(screenId, content) }
      listDetail(list = { ListPane() }, detail = { DetailPane() }, listPaneWidth = 400.dp)
    }
  }
