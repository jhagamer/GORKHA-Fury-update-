package com.gurkhafury.app.ui.chat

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
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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

@Composable
fun NewDmScreen(vm: AppViewModel, nav: Navigator) {
  val people = rememberAsync(vm) { vm.repo.people() }
  var query by remember { mutableStateOf("") }
  val snack = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  var busy by remember { mutableStateOf(false) }
  Scaffold(topBar = { GfTopBar("New message", onBack = { nav.pop() }) }, snackbarHost = { SnackbarHost(snack) }) { pad ->
    Column(Modifier.padding(pad).fillMaxSize()) {
      OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text("Search by name") }, leadingIcon = { Icon(Icons.Filled.Search, null) },
        shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth().padding(16.dp))
      val list = people.data
      when {
        list == null && people.error != null -> ErrorState(people.error!!) { people.reload() }
        list == null -> Loading()
        list.isEmpty() -> EmptyState(Icons.Filled.PersonSearch, "Nobody to message", "You can only message people your role is allowed to see.")
        else -> {
          val shown = if (query.isBlank()) list else Core.fuzzy(query, list.map { it.name }).map { list[it] }
          LazyColumn { items(shown, key = { it.id }) { p ->
            ListItem(
              headlineContent = { Text(p.name) }, supportingContent = { Text((p.role ?: "").replaceFirstChar { it.uppercase() }) },
              leadingContent = { Avatar(p.avatar, p.name, 44.dp) },
              modifier = Modifier.clickable(enabled = !busy) {
                busy = true
                guarded(scope, snack) {
                  try { val id = vm.repo.startDm(p.id); nav.replace(Screen.Room(id, p.name, false, p.id)) } finally { busy = false }
                }
              },
            )
          } }
        }
      }
    }
  }
}

@Composable
fun NewGroupScreen(vm: AppViewModel, nav: Navigator) {
  val people = rememberAsync(vm) { vm.repo.people() }
  val games = rememberAsync(vm) { vm.repo.games() }
  var name by remember { mutableStateOf("") }
  var game by remember { mutableStateOf<String?>(null) }
  val picked = remember { mutableStateListOf<String>() }
  var query by remember { mutableStateOf("") }
  var busy by remember { mutableStateOf(false) }
  val snack = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  Scaffold(
    topBar = { GfTopBar("New group", subtitle = "${picked.size} selected", onBack = { nav.pop() }) },
    snackbarHost = { SnackbarHost(snack) },
    floatingActionButton = {
      ExtendedFloatingActionButton(
        onClick = {
          if (name.isBlank() || busy) return@ExtendedFloatingActionButton
          busy = true
          guarded(scope, snack) {
            try { val id = vm.repo.createGroup(name.trim(), game, picked.toList()); nav.replace(Screen.Room(id, name.trim(), true, null)) } finally { busy = false }
          }
        },
        icon = { Icon(Icons.Filled.Check, null) }, text = { Text("Create group") },
      )
    },
  ) { pad ->
    Column(Modifier.padding(pad).fillMaxSize()) {
      OutlinedTextField(name, { name = it.take(40) }, label = { Text("Group name") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
      games.data?.let { g ->
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          item { FilterChip(selected = game == null, onClick = { game = null }, label = { Text("No game") }) }
          items(g) { (id, label) -> FilterChip(selected = game == id, onClick = { game = id }, label = { Text(label) }) }
        }
      }
      OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text("Search people") }, leadingIcon = { Icon(Icons.Filled.Search, null) },
        shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth().padding(16.dp))
      val list = people.data
      if (list == null) { if (people.error != null) ErrorState(people.error!!) { people.reload() } else Loading() }
      else {
        val shown = if (query.isBlank()) list else Core.fuzzy(query, list.map { it.name }).map { list[it] }
        LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) { items(shown, key = { it.id }) { p ->
          val on = p.id in picked
          ListItem(
            headlineContent = { Text(p.name) }, supportingContent = { Text((p.role ?: "").replaceFirstChar { it.uppercase() }) },
            leadingContent = { Avatar(p.avatar, p.name, 44.dp) }, trailingContent = { Checkbox(checked = on, onCheckedChange = null) },
            modifier = Modifier.clickable { if (on) picked.remove(p.id) else picked.add(p.id) },
          )
        } }
      }
    }
  }
}
