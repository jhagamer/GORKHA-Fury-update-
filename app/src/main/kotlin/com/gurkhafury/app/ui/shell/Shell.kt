package com.gurkhafury.app.ui.shell

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SmartToy
import com.gurkhafury.app.ui.agent.AgentTab
import com.gurkhafury.app.ui.chat.ChatTab
import com.gurkhafury.app.ui.home.HomeTab
import com.gurkhafury.app.ui.hub.HubTab
import com.gurkhafury.app.ui.news.NewsTab
import com.gurkhafury.app.ui.settings.SettingsTab
import com.gurkhafury.app.ui.theme.fadeThrough
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import coil.compose.AsyncImage
import kotlinx.coroutines.*
import com.gurkhafury.app.AppViewModel
import com.gurkhafury.app.core.Core
import com.gurkhafury.app.data.*
import com.gurkhafury.app.ui.*
import com.gurkhafury.app.ui.common.*
import org.json.JSONArray
import org.json.JSONObject

private enum class Tab(val key: String, val label: String, val on: ImageVector, val off: ImageVector) {
  Home("home", "Home", Icons.Filled.Home, Icons.Outlined.Home),
  Chat("chat", "Chat", Icons.Filled.Chat, Icons.Outlined.Chat),
  Agent("agent", "Agent", Icons.Filled.SmartToy, Icons.Outlined.SmartToy),
  Hub("hub", "Hub", Icons.Filled.Hub, Icons.Outlined.Hub),
  News("news", "News", Icons.Filled.Newspaper, Icons.Outlined.Newspaper),
  Settings("settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings),
}

private fun tabsFor(me: Me?): List<Tab> = Tab.entries.filter {
  when (it) { Tab.Agent -> me?.canAgent == true; Tab.Hub -> me?.canHub == true; else -> true }
}

@Composable
fun Shell(vm: AppViewModel, nav: Navigator) {
  val me = vm.me
  val tabs = tabsFor(me)
  val current = tabs.firstOrNull { it.key == nav.tab } ?: Tab.Home

  // Back retraces the tabs visited, one step at a time; with no history left the system closes the app.
  BackHandler(enabled = nav.canStepTab) { nav.stepTab() }

  Scaffold(
    topBar = { if (current != Tab.Home) GfTopBar(current.label) },
    bottomBar = {
      NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.78f)) {
        tabs.forEach { t ->
          NavigationBarItem(
            selected = t == current, onClick = { nav.selectTab(t.key) }, alwaysShowLabel = false,
            icon = { Icon(if (t == current) t.on else t.off, contentDescription = t.label) }, label = { Text(t.label) },
          )
        }
      }
    },
  ) { pad ->
    AnimatedContent(current, transitionSpec = { fadeThrough() }, label = "tabs", modifier = Modifier.padding(pad).fillMaxSize()) { t ->
      if (me == null) Loading() else when (t) {
        Tab.Home -> HomeTab(vm, nav) { nav.selectTab(it) }
        Tab.Chat -> ChatTab(vm, nav)
        Tab.Agent -> AgentTab(vm, nav)
        Tab.Hub -> HubTab(vm, nav)
        Tab.News -> NewsTab(vm, nav)
        Tab.Settings -> SettingsTab(vm, nav)
      }
    }
  }
}
