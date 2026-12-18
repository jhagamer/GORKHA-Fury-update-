package com.gurkhafury.app.ui.chat

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gurkhafury.app.AppViewModel
import com.gurkhafury.app.data.Person
import com.gurkhafury.app.data.isoMs
import com.gurkhafury.app.data.str
import com.gurkhafury.app.ui.Navigator
import com.gurkhafury.app.ui.Screen
import com.gurkhafury.app.ui.common.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun GroupInfoScreen(vm: AppViewModel, nav: Navigator, chatId: String, title: String) {
  val ctx = LocalContext.current
  val uri = LocalUriHandler.current
  val info = rememberAsync(vm, setOf("chats"), chatId) { vm.repo.groupInfo(chatId) }
  val members = rememberAsync(vm, setOf("chat_members", "members"), chatId) { vm.repo.groupMembers(chatId) }
  val media = rememberAsync(vm, setOf("messages"), chatId) { vm.repo.sharedMedia(chatId) }
  val links = rememberAsync(vm, setOf("messages"), chatId) { vm.repo.sharedLinks(chatId) }
  val muted = rememberAsync(vm, emptySet(), chatId) { vm.repo.muteUntil(chatId) }
  val people = rememberAsync(vm) { vm.repo.people() }
  val snack = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val admin = vm.me?.role == "admin"
  var adding by remember { mutableStateOf(false) }
  var removing by remember { mutableStateOf<Person?>(null) }
  var editing by remember { mutableStateOf(false) }
  var muteMenu by remember { mutableStateOf(false) }
  var leaving by remember { mutableStateOf(false) }
  var searching by remember { mutableStateOf(false) }
  var query by remember { mutableStateOf("") }
  var typed by remember { mutableStateOf("") }
  LaunchedEffect(query) { delay(350); typed = query }
  val results = rememberAsync(vm, emptySet(), typed) { vm.repo.searchMessages(chatId, typed) }

  val g = info.data
  val name = g?.str("name") ?: title
  val isMuted = (muted.data ?: 0L) > 0L

  fun act(block: suspend () -> Unit) { guarded(scope, snack) { block(); members.reload(); info.reload() } }
  val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u ->
    if (u != null) {
      val r = readPickedImage(ctx, u, 6_000_000)
      if (r == null) scope.launch { snack.showSnackbar("Too big. Use a file under 6 MB.") }
      else act { val path = vm.repo.uploadGroupPhoto(r.first, r.second); vm.repo.updateGroup(chatId, name, g?.str("description"), path) }
    }
  }

  Scaffold(topBar = { GfTopBar(name, "Group info", onBack = { nav.pop() }) }, snackbarHost = { SnackbarHost(snack) }) { pad ->
    Box(Modifier.padding(pad).fillMaxSize()) {
      val list = members.data
      if (list == null || g == null) { if (members.error != null) ErrorState(members.error!!) { members.reload() } else if (info.error != null) ErrorState(info.error!!) { info.reload() } else Loading() }
      else LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
        // header: photo, name, created date, description
        item {
          Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box {
              Avatar(g.str("photo"), name, 96.dp, Modifier.clickable(enabled = admin) { pickPhoto.launch("image/*") })
              if (admin) Icon(Icons.Filled.PhotoCamera, "Change group photo", Modifier.align(Alignment.BottomEnd).size(28.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primary).padding(5.dp), tint = MaterialTheme.colorScheme.onPrimary)
            }
            Text(name, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text("Group · ${list.size} members", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Created ${fmtDay(isoMs(g.str("created_at")))}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val desc = g.str("description")
            if (desc != null) Text(desc, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
            else if (admin) Text("No description yet", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            if (admin) TextButton(onClick = { editing = true }) { Icon(Icons.Filled.Edit, null); Spacer(Modifier.width(6.dp)); Text("Edit name and description") }
          }
        }
        // quick actions
        item {
          Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            ActionButton(Icons.Filled.Call, "Call") { nav.push(Screen.Call(chatId, name)) }
            ActionButton(if (isMuted) Icons.Filled.NotificationsOff else Icons.Filled.Notifications, if (isMuted) "Unmute" else "Mute") { muteMenu = true }
            ActionButton(Icons.Filled.Search, "Search") { searching = !searching }
            ActionButton(Icons.AutoMirrored.Filled.ExitToApp, "Leave") { leaving = true }
          }
        }
        if (isMuted) item { Text("Muted until ${fmtFull(muted.data ?: 0L)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 20.dp, top = 8.dp)) }
        if (searching) {
          item { OutlinedTextField(query, { query = it.take(60) }, label = { Text("Search in this group") }, singleLine = true, leadingIcon = { Icon(Icons.Filled.Search, null) }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) }
          val found = results.data.orEmpty()
          if (typed.length >= 2 && found.isEmpty() && !results.loading) item { Text("No messages found.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp)) }
          if (typed.length >= 2) items(found, key = { "s${it.id}" }) { m ->
            val who = list.firstOrNull { it.id == m.senderId }?.name ?: "Member"
            ListItem(headlineContent = { Text(m.body.orEmpty(), maxLines = 2, overflow = TextOverflow.Ellipsis) }, supportingContent = { Text("$who · ${fmtFull(m.at)}") })
          }
        }
        // shared photos and links
        val photos = media.data.orEmpty()
        if (photos.isNotEmpty()) {
          item { SectionTitle("Photos and GIFs · ${photos.size}", Modifier.padding(start = 12.dp, top = 12.dp)) }
          item { LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(photos, key = { it }) { p -> ChatThumb(vm.repo, p, Modifier.size(88.dp).clip(RoundedCornerShape(12.dp))) } } }
        }
        val urls = links.data.orEmpty()
        if (urls.isNotEmpty()) {
          item { SectionTitle("Links · ${urls.size}", Modifier.padding(start = 12.dp, top = 12.dp)) }
          items(urls.take(8), key = { "l$it" }) { u -> ListItem(leadingContent = { Icon(Icons.Filled.Link, null) }, headlineContent = { Text(u, maxLines = 1, overflow = TextOverflow.Ellipsis) }, modifier = Modifier.clickable { runCatching { uri.openUri(u) } }) }
        }
        if (photos.isEmpty() && urls.isEmpty()) item { Text("Photos, GIFs and links shared in this group will show here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 20.dp, top = 12.dp, end = 20.dp)) }
        // members
        item { SectionTitle("${list.size} members", Modifier.padding(start = 12.dp, top = 12.dp)) }
        if (admin) item { ListItem(leadingContent = { Icon(Icons.Filled.PersonAdd, null) }, headlineContent = { Text("Add member") }, modifier = Modifier.clickable { adding = true }) }
        items(list, key = { it.id }) { p ->
          val plate = p.nameplate != null
          val ink = if (plate) Color.White else MaterialTheme.colorScheme.onSurface
          Nameplate(p.nameplate, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)) {
            Row(Modifier.fillMaxWidth().clickable { nav.push(Screen.Profile(p.id)) }.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
              Avatar(p.avatar, p.name, 44.dp); Spacer(Modifier.width(12.dp))
              Column(Modifier.weight(1f)) {
                Text(p.name, color = ink, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(p.role.orEmpty().replaceFirstChar { it.uppercase() }, color = if (plate) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
              }
              if (admin && p.id != vm.me?.id) IconButton(onClick = { removing = p }) { Icon(Icons.Filled.Close, "Remove ${p.name}", tint = ink) }
            }
          }
        }
      }
    }
  }

  if (adding) {
    val inside = members.data.orEmpty().map { it.id }.toSet()
    // people() leaves out the signed-in user, so offer "You" when an admin is not in the group yet
    val others = people.data.orEmpty().filter { it.id !in inside }
    AlertDialog(
      onDismissRequest = { adding = false },
      title = { Text("Add member") },
      text = {
        LazyColumn(Modifier.heightIn(max = 360.dp)) {
          vm.me?.let { me -> if (me.id !in inside) item { ListItem(headlineContent = { Text("You") }, modifier = Modifier.clickable { adding = false; act { vm.repo.addToGroup(chatId, me.id) } }) } }
          items(others, key = { it.id }) { p -> ListItem(leadingContent = { Avatar(p.avatar, p.name, 36.dp) }, headlineContent = { Text(p.name) }, modifier = Modifier.clickable { adding = false; act { vm.repo.addToGroup(chatId, p.id) } }) }
        }
      },
      confirmButton = { TextButton(onClick = { adding = false }) { Text("Close") } },
    )
  }
  removing?.let { p ->
    AlertDialog(
      onDismissRequest = { removing = null },
      text = { Text("Remove ${p.name} from $name?") },
      confirmButton = { TextButton(onClick = { removing = null; act { vm.repo.removeFromGroup(chatId, p.id) } }) { Text("Remove") } },
      dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
    )
  }
  if (editing) {
    var n by remember { mutableStateOf(name) }
    var d by remember { mutableStateOf(g?.str("description").orEmpty()) }
    AlertDialog(
      onDismissRequest = { editing = false },
      title = { Text("Edit group") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(n, { n = it.take(40) }, label = { Text("Group name") }, singleLine = true)
          OutlinedTextField(d, { d = it.take(300) }, label = { Text("Description") }, minLines = 3, supportingText = { Text("${d.length}/300") })
        }
      },
      confirmButton = { TextButton(enabled = n.isNotBlank(), onClick = { editing = false; act { vm.repo.updateGroup(chatId, n.trim(), d.trim().ifEmpty { null }, null) } }) { Text("Save") } },
      dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } },
    )
  }
  if (muteMenu) {
    fun setMute(hours: Long?) { muteMenu = false; guarded(scope, snack) { vm.repo.setMute(chatId, hours); muted.reload() } }
    AlertDialog(
      onDismissRequest = { muteMenu = false },
      title = { Text("Mute notifications") },
      text = {
        Column {
          listOf("8 hours" to 8L, "1 week" to 168L, "Always" to 876_000L).forEach { (label, h) -> ListItem(headlineContent = { Text(label) }, modifier = Modifier.clickable { setMute(h) }) }
          if (isMuted) ListItem(headlineContent = { Text("Unmute") }, modifier = Modifier.clickable { setMute(null) })
        }
      },
      confirmButton = { TextButton(onClick = { muteMenu = false }) { Text("Close") } },
    )
  }
  if (leaving) {
    AlertDialog(
      onDismissRequest = { leaving = false },
      text = { Text("Leave $name? You will stop receiving its messages.") },
      confirmButton = { TextButton(onClick = { leaving = false; guarded(scope, snack) { vm.repo.leaveGroup(chatId); nav.pop(); nav.pop() } }) { Text("Leave") } },
      dismissButton = { TextButton(onClick = { leaving = false }) { Text("Cancel") } },
    )
  }
}

@Composable
private fun ActionButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    FilledTonalIconButton(onClick = onClick) { Icon(icon, label) }
    Text(label, style = MaterialTheme.typography.labelMedium)
  }
}
