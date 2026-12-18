package com.gurkhafury.app.ui.agent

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

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun AgentTab(vm: AppViewModel, nav: Navigator) {
  val threads = rememberAsync(vm, setOf("agent_messages")) { vm.repo.agentThreads() }
  var sheet by remember { mutableStateOf<AgentThread?>(null) }
  val snack = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  Box(Modifier.fillMaxSize()) {
    val list = threads.data
    when {
      list == null && threads.error != null -> ErrorState(threads.error!!) { threads.reload() }
      list == null -> Loading()
      list.isEmpty() -> EmptyState(Icons.Filled.SmartToy, "Ask the Agent", "Post scrims and news, add players, make groups and get reports. Start a chat with +.")
      else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        items(list, key = { it.id }) { t ->
          ListItem(
            headlineContent = { Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }, supportingContent = { Text(fmtShort(t.updatedAt)) },
            leadingContent = { Icon(if (t.pinned) Icons.Filled.PushPin else Icons.Filled.ChatBubbleOutline, null) },
            modifier = Modifier.combinedClickable(onClick = { nav.push(Screen.AgentChat(t.id)) }, onLongClick = { sheet = t }).animateItem(),
          )
        }
      }
    }
    ExtendedFloatingActionButton(onClick = { nav.push(Screen.AgentChat(null)) }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("New chat") }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp))
    SnackbarHost(snack, Modifier.align(Alignment.BottomCenter))
  }
  sheet?.let { t ->
    ModalBottomSheet(onDismissRequest = { sheet = null }) {
      Text(t.title, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium, maxLines = 1)
      ListItem(headlineContent = { Text(if (t.pinned) "Unpin" else "Pin") }, leadingContent = { Icon(Icons.Filled.PushPin, null) }, modifier = Modifier.clickable { sheet = null; guarded(scope, snack) { vm.repo.pinThread(t.id, !t.pinned); threads.reload() } })
      ListItem(headlineContent = { Text("Delete chat", color = MaterialTheme.colorScheme.error) }, leadingContent = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) }, modifier = Modifier.clickable { sheet = null; guarded(scope, snack) { vm.repo.deleteThread(t.id); threads.reload() } })
      Spacer(Modifier.height(24.dp))
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AgentChatScreen(vm: AppViewModel, nav: Navigator, start: String?) {
  val me = vm.me ?: return
  val repo = vm.repo
  val ctx = LocalContext.current
  val scope = rememberCoroutineScope()
  val snack = remember { SnackbarHostState() }
  var threadId by remember { mutableStateOf(start) }
  var msgs by remember { mutableStateOf<List<AgentMsg>>(emptyList()) }
  var loading by remember { mutableStateOf(start != null) }
  var thinking by remember { mutableStateOf(false) }
  var pendingText by remember { mutableStateOf<String?>(null) }
  var input by rememberSaveable { mutableStateOf("") }
  val actions = remember { mutableStateMapOf<String, JSONObject>() }
  val results = remember { mutableStateMapOf<String, JSONObject>() }  // run results, kept in memory only (account codes are not stored)
  val listState = rememberLazyListState()

  suspend fun refresh() {
    val id = threadId ?: return
    msgs = repo.agentMessages(id)
    msgs.flatMap { it.parts }.filter { it.optString("type") == "action" }.map { it.optString("id") }.filter { it !in actions }.forEach { aid -> repo.agentAction(aid)?.let { actions[aid] = it } }
  }
  LaunchedEffect(start) { if (start != null) { try { refresh() } catch (e: ApiError) { snack.showSnackbar(e.message ?: "Could not load") } finally { loading = false } } }
  LaunchedEffect(msgs.size, thinking) { if (msgs.isNotEmpty() || thinking) listState.animateScrollToItem(0) }

  fun send(text: String, image: Pair<String, String>? = null) {
    if (thinking || (text.isBlank() && image == null)) return
    thinking = true; pendingText = text.ifBlank { "Image" }
    guarded(scope, snack) {
      try {
        val r = repo.agentSend(threadId, text, image)
        threadId = r.getString("thread_id"); refresh()
      } finally { thinking = false; pendingText = null }
    }
  }
  val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) {
      val bmp = try { ctx.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) } } catch (_: Exception) { null }
      if (bmp == null) scope.launch { snack.showSnackbar("Could not read that image.") }
      else {
        // shrink before upload: fewer tokens and a faster answer
        val k = minOf(1f, 1280f / maxOf(bmp.width, bmp.height)); val sm = android.graphics.Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt().coerceAtLeast(1), (bmp.height * k).toInt().coerceAtLeast(1), true)
        val out = java.io.ByteArrayOutputStream(); sm.compress(android.graphics.Bitmap.CompressFormat.JPEG, 72, out)
        send("Add these emails", "image/jpeg" to android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP))
      }
    }
  }

  val approxTokens = remember(msgs) { msgs.sumOf { Core.tokens(it.content) } }
  Scaffold(
    topBar = { GfTopBar("Agent", subtitle = "≈$approxTokens tokens in this chat", onBack = { nav.pop() }) },
    snackbarHost = { SnackbarHost(snack) }, contentWindowInsets = WindowInsets.safeDrawing,
  ) { pad ->
    Column(Modifier.padding(pad).fillMaxSize()) {
      Box(Modifier.weight(1f).fillMaxWidth()) {
        if (loading) Loading()
        else if (msgs.isEmpty() && !thinking) Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
          Icon(Icons.Filled.SmartToy, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.height(12.dp))
          Text("What do you need?", style = MaterialTheme.typography.titleLarge); Spacer(Modifier.height(12.dp))
          val ideas = buildList { if (me.role in setOf("admin", "manager")) add("Post a scrim"); if (me.role == "admin") { add("Post news"); add("Make a group"); add("Add players") }; add("Weekly report") }
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) { ideas.forEach { AssistChip(onClick = { send(it) }, label = { Text(it) }) } }
        } else LazyColumn(Modifier.fillMaxSize(), state = listState, reverseLayout = true, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          if (thinking) item { Bubble(false) { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)); Text("Thinking…") } } }
          val last = msgs.lastOrNull()?.id
          items(msgs.reversed(), key = { it.id }) { m ->
            if (m.role == "user") Bubble(true) { Text(m.content) }
            else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              if (m.content.isNotBlank()) Bubble(false) { Text(m.content) }
              m.parts.forEach { p ->
                when (p.optString("type")) {
                  "choice" -> ChoiceCard(p, active = m.id == last && !thinking) { send(it) }
                  "action" -> actions[p.optString("id")]?.let { a ->
                    ActionCard(a, results[a.optString("id")], busy = thinking, snack = snack,
                      onConfirm = { guarded(scope, snack) { val r = repo.agentRun(a.optString("id"), true); results[a.optString("id")] = r; repo.agentAction(a.optString("id"))?.let { actions[a.optString("id")] = it } } },
                      onCancel = { guarded(scope, snack) { repo.agentRun(a.optString("id"), false); repo.agentAction(a.optString("id"))?.let { actions[a.optString("id")] = it } } },
                      repo = repo)
                  }
                }
              }
            }
          }
          pendingText?.let { t -> item { Bubble(true) { Text(t) } } }
        }
      }
      Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
        if (me.role == "admin") IconButton(onClick = { pickImage.launch("image/*") }, enabled = !thinking) { Icon(Icons.Filled.AddPhotoAlternate, "Add emails from an image") }
        OutlinedTextField(input, { input = it.take(4000) }, placeholder = { Text("Message the Agent") }, shape = RoundedCornerShape(24.dp), modifier = Modifier.weight(1f), maxLines = 5)
        Spacer(Modifier.width(6.dp))
        FilledIconButton(onClick = { val t = input.trim(); if (t.isNotEmpty()) { input = ""; send(t) } }, enabled = input.isNotBlank() && !thinking, modifier = Modifier.size(52.dp)) { Icon(Icons.AutoMirrored.Filled.Send, "Send") }
      }
    }
  }
}

@Composable
private fun Bubble(mine: Boolean, content: @Composable () -> Unit) {
  Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.Bottom) {
    if (!mine) { Box(Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiaryContainer), contentAlignment = Alignment.Center) { Icon(Icons.Filled.SmartToy, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer) }; Spacer(Modifier.width(8.dp)) }
    val shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = if (mine) 20.dp else 5.dp, bottomEnd = if (mine) 5.dp else 20.dp)
    Surface(shape = shape, color = if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.widthIn(max = 300.dp)) { Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) { content() } }
  }
}

/** The Agent asks a question as tappable options (like a multiple-choice question). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceCard(p: JSONObject, active: Boolean, onAnswer: (String) -> Unit) {
  val options = p.optJSONArray("options")?.strings() ?: emptyList()
  val multi = p.optBoolean("multi")
  val picked = remember { mutableStateListOf<String>() }
  ElevatedCard(Modifier.fillMaxWidth().padding(start = 40.dp)) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text(p.optString("question"), style = MaterialTheme.typography.titleSmall)
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
          FilterChip(selected = o in picked, enabled = active, onClick = { if (multi) { if (o in picked) picked.remove(o) else picked.add(o) } else onAnswer(o) }, label = { Text(o) })
        }
      }
      if (multi && active) Button(onClick = { onAnswer(picked.joinToString(", ")) }, enabled = picked.isNotEmpty()) { Text("Send") }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionCard(a: JSONObject, result: JSONObject?, busy: Boolean, snack: SnackbarHostState, onConfirm: () -> Unit, onCancel: () -> Unit, repo: Repo) {
  val ctx = LocalContext.current
  val clipboard = LocalClipboardManager.current
  val scope = rememberCoroutineScope()
  val kind = a.optString("kind"); val p = a.optJSONObject("payload") ?: JSONObject(); val status = a.optString("status")
  var running by remember { mutableStateOf(false) }
  ElevatedCard(Modifier.fillMaxWidth().padding(start = 40.dp), colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(kindTitle(kind), style = MaterialTheme.typography.titleMedium)
      summary(kind, p).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
      when (status) {
        "pending" -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Button(onClick = { running = true; onConfirm() }, enabled = !busy && !running) { Text("Confirm") }
          OutlinedButton(onClick = onCancel, enabled = !busy && !running) { Text("Cancel") }
        }
        "cancelled" -> Text("Cancelled", color = MaterialTheme.colorScheme.onSurfaceVariant)
        "failed" -> Text("Failed: ${a.optJSONObject("result")?.optString("error") ?: "unknown error"}", color = MaterialTheme.colorScheme.error)
        "done" -> {
          Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(6.dp)); Text("Done") }
          if (kind == "bulk_add") {
            val accounts = result?.optJSONArray("accounts")?.objects()
            if (accounts == null) Text("Codes are only shown right after confirming. Ask for a reset in Members if you missed them.", style = MaterialTheme.typography.bodySmall)
            else {
              accounts.forEach { acc ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Column(Modifier.weight(1f)) { Text(acc.optString("email"), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(if (acc.optString("status") == "added") "Code ${acc.optString("code")}" else acc.optString("status").replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelMedium) }
                  if (acc.optString("status") == "added") IconButton(onClick = { clipboard.setText(AnnotatedString(acc.optString("code"))); scope.launch { snack.showSnackbar("Code copied") } }) { Icon(Icons.Filled.ContentCopy, "Copy code") }
                }
              }
              val added = accounts.filter { it.optString("status") == "added" }
              if (added.isNotEmpty()) FilledTonalButton(onClick = { clipboard.setText(AnnotatedString(added.joinToString("\n") { "${it.optString("email")} - ${it.optString("code")}" })); scope.launch { snack.showSnackbar("All codes copied") } }) { Icon(Icons.Filled.ContentCopy, null); Spacer(Modifier.width(8.dp)); Text("Copy all codes") }
            }
          }
          if (kind == "report") {
            val r = a.optJSONObject("result")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              listOf("PDF" to "application/pdf", "CSV" to "text/csv").forEach { (label, mime) ->
                FilledTonalButton(enabled = !running, onClick = {
                  running = true
                  guarded(scope, snack) {
                    try {
                      val rep = repo.reportData(r?.optString("from") ?: java.time.Instant.now().minusSeconds(7 * 86400).toString(), r?.optString("to") ?: java.time.Instant.now().toString(), r?.str("lineup_id"))
                      val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date())
                      val bytes = if (label == "PDF") ReportExporter.pdf(rep, "Gurkha Fury player report") else ReportExporter.csv(rep)
                      val name = "gurkha-fury-report-$stamp.${label.lowercase()}"
                      val uri = ReportExporter.save(ctx, name, mime, bytes)
                      val res = snack.showSnackbar(if (uri != null) "Saved to Downloads: $name" else "Saved in the app's Downloads folder: $name", actionLabel = if (uri != null) "Open" else null)
                      if (res == SnackbarResult.ActionPerformed && uri != null) ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                    } finally { running = false }
                  }
                }) { Icon(Icons.Filled.Download, null); Spacer(Modifier.width(6.dp)); Text(label) }
              }
            }
          }
        }
      }
    }
  }
}

private fun kindTitle(k: String) = when (k) { "post_scrim" -> "Post scrim"; "post_news" -> "Post announcement"; "create_group" -> "Create group"; "add_players" -> "Add to group"; "bulk_add" -> "Add players"; "report" -> "Team report"; else -> k }

private fun summary(kind: String, p: JSONObject): List<String> = when (kind) {
  "bulk_add" -> { val e = p.optJSONArray("emails")?.strings() ?: emptyList(); listOf("${e.size} emails, all as Player") + e.take(6) + (if (e.size > 6) listOf("+ ${e.size - 6} more") else emptyList()) }
  "post_scrim" -> listOfNotNull(p.str("name"), p.str("opponent")?.let { "vs $it" }, p.str("starts_at")?.let { "Starts ${fmtFull(isoMs(it))}" }, p.str("ends_at")?.let { "Ends ${fmtFull(isoMs(it))}" }, "Players: ${if (p.opt("players") == "all") "whole lineup" else (p.optJSONArray("players")?.length() ?: 0).toString()}")
  "post_news" -> listOfNotNull(p.str("title"), p.str("body")?.take(160), if (p.optBoolean("everyone")) "To: everyone" else "To: ${p.optJSONArray("roles")?.strings()?.joinToString(", ") ?: "selected people"}")
  "create_group" -> listOfNotNull(p.str("name"), p.str("game")?.let { "Game: $it" }, "${p.optJSONArray("members")?.length() ?: 0} members")
  "add_players" -> listOf("${p.optJSONArray("members")?.length() ?: 0} people")
  "report" -> listOf(if (p.optString("period") == "monthly") "Last 30 days" else "Last 7 days")
  else -> emptyList()
}
