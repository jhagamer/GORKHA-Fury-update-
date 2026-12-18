package com.gurkhafury.app.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gurkhafury.app.AppViewModel
import com.gurkhafury.app.data.*
import com.gurkhafury.app.ui.Navigator
import com.gurkhafury.app.ui.Screen
import com.gurkhafury.app.ui.common.*
import org.json.JSONObject

private fun duration(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return if (s >= 3600) "${s / 3600}h ${s % 3600 / 60}m" else if (s >= 60) "${s / 60}m ${s % 60}s" else "${s}s" }

/** Voice calls in the chats you belong to: made, received, missed, ongoing. Tap to call or join. */
@Composable
fun CallLogScreen(vm: AppViewModel, nav: Navigator) {
  val me = vm.me ?: return
  val log = rememberAsync(vm, setOf("chats", "chat_members")) { vm.repo.callLog() to vm.repo.chats() }
  Scaffold(topBar = { GfTopBar("Call log", onBack = { nav.pop() }, actions = { IconButton(onClick = { log.reload() }) { Icon(Icons.Filled.History, "Refresh") } }) }) { pad ->
    Box(Modifier.padding(pad).fillMaxSize()) {
      val d = log.data
      when {
        d == null && log.error != null -> ErrorState(log.error!!) { log.reload() }
        d == null -> Loading()
        d.first.isEmpty() -> EmptyState(Icons.Filled.Call, "No calls yet", "Voice calls from your chats will be listed here.")
        else -> {
          val chats = d.second.associateBy { it.id }
          LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(d.first, key = { it.getLong("id") }) { r ->
              val chat = chats[r.getString("chat_id")]
              val title = chat?.title ?: "Chat"
              val parts = r.optJSONArray("call_participants")?.objects().orEmpty()
              val joined = parts.any { it.str("member_id") == me.id }
              val startedBy = r.str("started_by")
              val ongoing = r.isNull("ended_at")
              val started = isoMs(r.str("started_at"))
              val end = if (ongoing) System.currentTimeMillis() else isoMs(r.str("ended_at"))
              val who = chat?.members?.firstOrNull { it.id == startedBy }?.name
              val (icon, label, bad) = when {
                !joined -> Triple(Icons.AutoMirrored.Filled.CallMissed, "Missed", true)
                startedBy == me.id -> Triple(Icons.AutoMirrored.Filled.CallMade, "Outgoing", false)
                else -> Triple(Icons.AutoMirrored.Filled.CallReceived, "Incoming", false)
              }
              ListItem(
                leadingContent = { Icon(icon, label, tint = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) },
                headlineContent = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = {
                  Text(buildString {
                    append(if (ongoing) "Ongoing" else label)
                    if (who != null && startedBy != me.id) append(" · from $who")
                    if (!ongoing) append(" · ${duration(end - started)}")
                    append(" · ${parts.size} joined")
                    append("\n${fmtFull(started)}")
                  })
                },
                trailingContent = { IconButton(onClick = { nav.push(Screen.Call(r.getString("chat_id"), title)) }) { Icon(Icons.Filled.Call, if (ongoing) "Join" else "Call again") } },
              )
            }
          }
        }
      }
    }
  }
}
