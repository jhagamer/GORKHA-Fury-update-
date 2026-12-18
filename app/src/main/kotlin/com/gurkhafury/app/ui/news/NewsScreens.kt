package com.gurkhafury.app.ui.news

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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NewsTab(vm: AppViewModel, nav: Navigator) {
  val me = vm.me ?: return
  val feed = rememberAsync(vm, setOf("news")) { val items = vm.repo.news(); items to vm.repo.authors(items.mapNotNull { it.authorId }.toSet()) }
  val canPost = me.role in setOf("admin", "media")
  Box(Modifier.fillMaxSize()) {
    val d = feed.data
    when {
      d == null && feed.error != null -> ErrorState(feed.error!!) { feed.reload() }
      d == null -> Loading()
      d.first.isEmpty() -> EmptyState(Icons.Filled.Newspaper, "No announcements", "News and announcements for you will show up here.")
      else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(d.first, key = { it.id }) { n ->
          val author = d.second[n.authorId]
          ElevatedCard(onClick = { nav.push(Screen.NewsDetail(n.id)) }, modifier = Modifier.fillMaxWidth().animateItem()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(author?.avatar, author?.name ?: "?", 32.dp); Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) { Text(author?.name ?: "Team", style = MaterialTheme.typography.labelLarge); Text(fmtShort(n.at) + " · " + fmtClock(n.at), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (!n.everyone) Icon(Icons.Filled.Lock, "Limited audience", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
              }
              Text(n.title, style = MaterialTheme.typography.titleMedium)
              Text(n.body, maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
          }
        }
      }
    }
    if (canPost) ExtendedFloatingActionButton(onClick = { nav.push(Screen.NewsCompose) }, icon = { Icon(Icons.Filled.Edit, null) }, text = { Text("Post") }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp))
  }
}

@Composable
fun NewsDetailScreen(vm: AppViewModel, nav: Navigator, id: Long) {
  val me = vm.me ?: return
  val feed = rememberAsync(vm, setOf("news"), id) { val n = vm.repo.news(100).firstOrNull { it.id == id }; n to (n?.authorId?.let { vm.repo.authors(listOf(it))[it] }) }
  val snack = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  var confirm by remember { mutableStateOf(false) }
  Scaffold(topBar = { GfTopBar("Announcement", onBack = { nav.pop() }, actions = { if (me.role == "admin") IconButton(onClick = { confirm = true }) { Icon(Icons.Filled.Delete, "Delete") } }) }, snackbarHost = { SnackbarHost(snack) }) { pad ->
    val d = feed.data
    if (d == null) Box(Modifier.padding(pad)) { if (feed.error != null) ErrorState(feed.error!!) { feed.reload() } else Loading() }
    else if (d.first == null) Box(Modifier.padding(pad)) { EmptyState(Icons.Filled.Newspaper, "Not available", "This announcement was removed.") }
    else Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      val n = d.first!!
      Text(n.title, style = MaterialTheme.typography.headlineSmall)
      Row(verticalAlignment = Alignment.CenterVertically) { Avatar(d.second?.avatar, d.second?.name ?: "?", 28.dp); Spacer(Modifier.width(8.dp)); Text("${d.second?.name ?: "Team"} · ${fmtFull(n.at)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
      if (!n.everyone) Text("Visible to: ${n.roles.joinToString(", ").ifEmpty { "selected people" }}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Text(n.body, style = MaterialTheme.typography.bodyLarge)
    }
  }
  if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Delete this announcement?") }, text = { Text("It disappears for everyone.") },
    confirmButton = { TextButton(onClick = { confirm = false; guarded(scope, snack) { vm.repo.deleteNews(id); nav.pop() } }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
    dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewsComposeScreen(vm: AppViewModel, nav: Navigator) {
  var title by rememberSaveable { mutableStateOf("") }
  var body by rememberSaveable { mutableStateOf("") }
  var everyone by rememberSaveable { mutableStateOf(true) }
  val roles = remember { mutableStateListOf<String>() }
  var busy by remember { mutableStateOf(false) }
  val snack = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val ok = title.isNotBlank() && body.isNotBlank() && (everyone || roles.isNotEmpty())
  Scaffold(topBar = { GfTopBar("New announcement", onBack = { nav.pop() }) }, snackbarHost = { SnackbarHost(snack) },
    bottomBar = { Button(onClick = { busy = true; guarded(scope, snack) { try { vm.repo.postNews(title.trim(), body.trim(), everyone, roles.toList()); nav.pop() } finally { busy = false } } }, enabled = ok && !busy, modifier = Modifier.fillMaxWidth().padding(16.dp).height(56.dp).navigationBarsPadding()) { Text("Post") } }) { pad ->
    Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
      OutlinedTextField(title, { title = it.take(120) }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
      OutlinedTextField(body, { body = it.take(4000) }, label = { Text("Message") }, minLines = 6, modifier = Modifier.fillMaxWidth())
      SectionTitle("Who sees it")
      Row(verticalAlignment = Alignment.CenterVertically) { Text("Everyone", Modifier.weight(1f)); Switch(everyone, { everyone = it }) }
      AnimatedVisibility(!everyone) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf("admin", "manager", "partner", "coach", "media", "player").forEach { r -> FilterChip(selected = r in roles, onClick = { if (r in roles) roles.remove(r) else roles.add(r) }, label = { Text(r.replaceFirstChar { it.uppercase() }) }) }
        }
      }
    }
  }
}
