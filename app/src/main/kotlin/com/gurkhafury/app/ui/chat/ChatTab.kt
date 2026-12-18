package com.gurkhafury.app.ui.chat

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.foundation.interaction.MutableInteractionSource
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

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ChatTab(vm: AppViewModel, nav: Navigator) {
  val me = vm.me ?: return
  val chats = rememberAsync(vm, setOf("messages", "chats", "chat_members", "message_receipts")) { vm.repo.chats() }
  var query by remember { mutableStateOf("") }
  var expanded by remember { mutableStateOf(false) }
  var sheet by remember { mutableStateOf<ChatRow?>(null) }
  var confirmGroupDelete by remember { mutableStateOf<ChatRow?>(null) }
  val snack = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()

  BackHandler(enabled = expanded) { expanded = false }

  Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
      OutlinedTextField(
        value = query, onValueChange = { query = it }, singleLine = true, placeholder = { Text("Search chats") },
        leadingIcon = { Icon(Icons.Filled.Search, null) }, shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
      )
      val rows = chats.data
      when {
        rows == null && chats.error != null -> ErrorState(chats.error!!) { chats.reload() }
        rows == null -> Loading()
        rows.isEmpty() -> EmptyState(Icons.Filled.Chat, "No chats yet", "Tap + to start a message.")
        else -> {
          val shown = if (query.isBlank()) rows else Core.fuzzy(query, rows.map { it.title }).map { rows[it] }
          LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
            items(shown, key = { it.id }) { c ->
              ChatItem(c, Modifier.combinedClickable(
                onClick = { nav.push(Screen.Room(c.id, c.title, c.isGroup, c.otherId)) },
                onLongClick = { sheet = c },
              ).animateItem())
            }
          }
        }
      }
    }
    if (expanded) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { expanded = false })
    ChatFab(expanded, { expanded = !expanded }, showGroup = me.role == "admin",
      onDm = { expanded = false; nav.push(Screen.NewDm) }, onGroup = { expanded = false; nav.push(Screen.NewGroup) },
      modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp))
    SnackbarHost(snack, Modifier.align(Alignment.BottomCenter))
  }

  sheet?.let { c ->
    ModalBottomSheet(onDismissRequest = { sheet = null }) {
      Text(c.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
      ListItem(headlineContent = { Text("Delete chat") }, supportingContent = { Text("Removes it and your old messages from your list") }, leadingContent = { Icon(Icons.Filled.Delete, null) },
        modifier = Modifier.clickable { val id = c.id; sheet = null; guarded(scope, snack) { vm.repo.removeChatForMe(id); chats.reload() } })
      if (c.isGroup && me.role == "admin") ListItem(headlineContent = { Text("Delete group for everyone", color = MaterialTheme.colorScheme.error) }, leadingContent = { Icon(Icons.Filled.DeleteForever, null, tint = MaterialTheme.colorScheme.error) },
        modifier = Modifier.clickable { confirmGroupDelete = c; sheet = null })
      Spacer(Modifier.height(24.dp))
    }
  }
  confirmGroupDelete?.let { c ->
    AlertDialog(
      onDismissRequest = { confirmGroupDelete = null }, title = { Text("Delete ${c.title}?") }, text = { Text("The group and all its messages are removed for every member. This cannot be undone.") },
      confirmButton = { TextButton(onClick = { val id = c.id; confirmGroupDelete = null; guarded(scope, snack) { vm.repo.deleteGroup(id); chats.reload() } }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
      dismissButton = { TextButton(onClick = { confirmGroupDelete = null }) { Text("Cancel") } },
    )
  }
}

@Composable
private fun ChatItem(c: ChatRow, modifier: Modifier) {
  val other = c.members.firstOrNull { it.id == c.otherId }
  Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Avatar(if (c.isGroup) c.photo else other?.avatar, c.title, 52.dp)
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        if (c.isGroup) Icon(Icons.Filled.Groups, null, Modifier.size(16.dp).padding(end = 4.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(c.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (c.unread > 0) FontWeight.Bold else FontWeight.Medium)
      }
      Text(c.lastText ?: "No messages yet", style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
        color = if (c.unread > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Column(horizontalAlignment = Alignment.End) {
      Text(fmtShort(c.lastAt), style = MaterialTheme.typography.labelSmall, color = if (c.unread > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
      if (c.unread > 0) { Spacer(Modifier.height(4.dp)); Badge { Text(if (c.unread > 99) "99+" else c.unread.toString()) } }
    }
  }
}

/** Rounded + button; tapping reveals two small actions (Add DM, Make group) with labels, like Google's speed-dial. */
@Composable
private fun ChatFab(expanded: Boolean, onToggle: () -> Unit, showGroup: Boolean, onDm: () -> Unit, onGroup: () -> Unit, modifier: Modifier) {
  val rot by animateFloatAsState(if (expanded) 45f else 0f, tween(300, easing = com.gurkhafury.app.ui.theme.Motion.Emphasized), label = "fab")
  Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(14.dp)) {
    AnimatedVisibility(expanded, enter = fadeIn(tween(200)) + scaleIn(tween(250), transformOrigin = TransformOrigin(1f, 1f)) + slideInVertically(tween(250)) { it / 3 }, exit = fadeOut(tween(120)) + scaleOut(tween(150), transformOrigin = TransformOrigin(1f, 1f))) {
      Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (showGroup) MiniAction("Make group", Icons.Filled.GroupAdd, onGroup)
        MiniAction("Add DM", Icons.Filled.PersonAdd, onDm)
      }
    }
    FloatingActionButton(onClick = onToggle, shape = CircleShape, containerColor = MaterialTheme.colorScheme.primaryContainer) {
      Icon(Icons.Filled.Add, contentDescription = if (expanded) "Close menu" else "New chat", modifier = Modifier.rotate(rot))
    }
  }
}

@Composable
private fun MiniAction(label: String, icon: ImageVector, onClick: () -> Unit) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 2.dp) {
      Text(label, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge)
    }
    Spacer(Modifier.width(12.dp))
    SmallFloatingActionButton(onClick = onClick, shape = CircleShape, containerColor = MaterialTheme.colorScheme.secondaryContainer) { Icon(icon, contentDescription = label) }
  }
}
