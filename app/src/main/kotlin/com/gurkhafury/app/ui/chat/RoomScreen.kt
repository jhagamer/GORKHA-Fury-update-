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

private val QUICK_REACTIONS = listOf("👍", "❤️", "😂", "😮", "😢", "🙏")

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun RoomScreen(vm: AppViewModel, nav: Navigator, s: Screen.Room) {
  val me = vm.me ?: return
  val repo = vm.repo
  val ctx = LocalContext.current
  val clipboard = LocalClipboardManager.current
  val scope = rememberCoroutineScope()
  val snack = remember { SnackbarHostState() }
  val room = rememberAsync(vm, setOf("messages", "message_receipts", "message_pins", "message_reactions"), s.chatId) { repo.room(s.chatId) }
  var text by rememberSaveable { mutableStateOf("") }
  var replyTo by remember { mutableStateOf<Msg?>(null) }
  var selected by remember { mutableStateOf<Msg?>(null) }
  var info by remember { mutableStateOf<JSONObject?>(null) }
  var attach by remember { mutableStateOf(false) }
  var stickers by remember { mutableStateOf(false) }
  var sending by remember { mutableStateOf(false) }
  var markedUpTo by remember { mutableLongStateOf(0L) }

  val data = room.data
  // mark incoming messages as read once per new message (not on every refresh, to avoid a loop with receipts)
  LaunchedEffect(data?.msgs?.size, data?.msgs?.lastOrNull()?.id) {
    val newest = data?.msgs?.filter { it.senderId != me.id }?.maxOfOrNull { it.id } ?: return@LaunchedEffect
    if (newest > markedUpTo) { markedUpTo = newest; try { repo.markRead(s.chatId); com.gurkhafury.app.push.ChatNotifier.clear(ctx.applicationContext, s.chatId) } catch (_: Exception) { } }
  }

  fun sendFile(bytes: ByteArray, mime: String, kind: String) {
    sending = true
    guarded(scope, snack) {
      try { val path = repo.uploadChatFile(s.chatId, bytes, mime); repo.send(s.chatId, null, kind, path, replyTo?.id); replyTo = null; room.reload() } finally { sending = false }
    }
  }
  val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) {
      val r = readPickedImage(ctx, uri)
      if (r == null) scope.launch { snack.showSnackbar("That file is too big (8 MB max).") }
      else sendFile(r.first, r.second, if (r.second == "image/gif") "gif" else "image")
    }
  }

  Scaffold(
    topBar = {
      TopAppBar(
        actions = { IconButton(onClick = { nav.push(Screen.Call(s.chatId, s.title)) }) { Icon(Icons.Filled.Call, "Voice call") } },
        navigationIcon = { IconButton(onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        title = {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable(enabled = s.isGroup || s.otherId != null) { nav.push(if (s.isGroup) Screen.GroupInfo(s.chatId, s.title) else Screen.Profile(s.otherId!!)) }) {
            val other = s.otherId?.let { data?.members?.get(it) }
            Avatar(other?.avatar, s.title, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column {
              Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
              Text(if (s.isGroup) "${data?.members?.size ?: 0} members" else (other?.role ?: "").replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
          }
        },
      )
    },
    snackbarHost = { SnackbarHost(snack) },
    contentWindowInsets = WindowInsets.safeDrawing,
  ) { pad ->
    Column(Modifier.padding(pad).fillMaxSize()) {
      val pinned = data?.msgs?.lastOrNull { it.id in data.pins }
      if (pinned != null) Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Filled.PushPin, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
          Text(preview(pinned), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        }
      }
      Box(Modifier.weight(1f).fillMaxWidth()) {
        when {
          data == null && room.error != null -> ErrorState(room.error!!) { room.reload() }
          data == null -> Loading()
          data.msgs.isEmpty() -> EmptyState(Icons.AutoMirrored.Filled.Send, "No messages yet", "Say hi!")
          else -> MessageList(data, me, s.isGroup, repo, onLong = { selected = it }, onOpenProfile = { nav.push(Screen.Profile(it)) })
        }
      }
      replyTo?.let { r ->
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
          Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(3.dp).height(32.dp).background(MaterialTheme.colorScheme.primary))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
              Text("Replying to ${if (r.senderId == me.id) "yourself" else r.senderId?.let { data?.members?.get(it) }?.name ?: "message"}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
              Text(preview(r), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = { replyTo = null }) { Icon(Icons.Filled.Close, "Cancel reply") }
          }
        }
      }
      Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
        IconButton(onClick = { attach = true }, enabled = !sending) { Icon(Icons.Filled.AttachFile, "Attach") }
        OutlinedTextField(
          value = text, onValueChange = { text = it.take(4000) }, placeholder = { Text("Message") }, shape = RoundedCornerShape(24.dp),
          modifier = Modifier.weight(1f), maxLines = 5,
        )
        Spacer(Modifier.width(6.dp))
        FilledIconButton(
          onClick = {
            val t = text.trim(); if (t.isEmpty() || sending) return@FilledIconButton
            text = ""; val rid = replyTo?.id; replyTo = null
            guarded(scope, snack) { repo.send(s.chatId, t, "text", null, rid); room.reload() }
          },
          enabled = text.isNotBlank() && !sending, modifier = Modifier.size(52.dp),
        ) { if (sending) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) else Icon(Icons.AutoMirrored.Filled.Send, "Send") }
      }
    }
  }

  if (attach) ModalBottomSheet(onDismissRequest = { attach = false }) {
    ListItem(headlineContent = { Text("Photo or GIF") }, leadingContent = { Icon(Icons.Filled.Image, null) }, modifier = Modifier.clickable { attach = false; pickImage.launch("image/*") })
    ListItem(headlineContent = { Text("Sticker") }, leadingContent = { Icon(Icons.Filled.EmojiEmotions, null) }, modifier = Modifier.clickable { attach = false; stickers = true })
    Spacer(Modifier.height(24.dp))
  }
  if (stickers) StickerSheet(onDismiss = { stickers = false }) { f -> stickers = false; sendFile(f.readBytes(), StickerStore.mime(f), "sticker") }

  selected?.let { m ->
    val mine = m.senderId == me.id
    val canPin = !s.isGroup || me.role == "admin"
    val pinnedNow = data?.pins?.contains(m.id) == true
    val starred = data?.stars?.contains(m.id) == true
    val close = { selected = null }
    ModalBottomSheet(onDismissRequest = { selected = null }) {
      if (!m.deleted) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        QUICK_REACTIONS.forEach { e ->
          val mineReaction = data?.reactions?.get(m.id)?.firstOrNull { it.first == me.id }?.second
          Surface(shape = CircleShape, color = if (mineReaction == e) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
            modifier = Modifier.clip(CircleShape).clickable { close(); guarded(scope, snack) { repo.react(m.id, if (mineReaction == e) null else e); room.reload() } }) {
            Text(e, fontSize = 28.sp, modifier = Modifier.padding(8.dp))
          }
        }
      }
      if (!m.deleted) {
        MenuRow(Icons.AutoMirrored.Filled.Reply, "Reply") { close(); replyTo = m }
        if (!m.body.isNullOrBlank()) MenuRow(Icons.Filled.ContentCopy, "Copy") { close(); clipboard.setText(AnnotatedString(m.body)) }
        if (mine || me.role == "admin") MenuRow(Icons.Filled.Info, "Info") { close(); guarded(scope, snack) { info = repo.messageInfo(m.id) } }
        if (canPin) MenuRow(Icons.Filled.PushPin, if (pinnedNow) "Unpin" else "Pin") { close(); guarded(scope, snack) { repo.pin(m.id, !pinnedNow); room.reload() } }
        MenuRow(if (starred) Icons.Filled.StarBorder else Icons.Filled.Star, if (starred) "Remove star" else "Star") { close(); guarded(scope, snack) { repo.star(m.id, !starred); room.reload() } }
      }
      MenuRow(Icons.Filled.Delete, "Delete for me") { close(); guarded(scope, snack) { repo.deleteMessage(m.id, false); room.reload() } }
      if ((mine || me.role == "admin") && !m.deleted) MenuRow(Icons.Filled.DeleteForever, "Delete for everyone", MaterialTheme.colorScheme.error) { close(); guarded(scope, snack) { repo.deleteMessage(m.id, true); room.reload() } }
      Spacer(Modifier.height(24.dp))
    }
  }

  info?.let { j ->
    val rec = j.optJSONArray("recipients")?.objects() ?: emptyList()
    AlertDialog(
      onDismissRequest = { info = null }, confirmButton = { TextButton(onClick = { info = null }) { Text("Close") } }, title = { Text("Message info") },
      text = {
        LazyColumn {
          item { Text("Sent ${fmtFull(isoMs(j.str("sent_at")))}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 12.dp)) }
          items(rec) { r ->
            val read = r.str("read_at"); val del = r.str("delivered_at")
            ListItem(headlineContent = { Text(r.optString("name")) },
              supportingContent = { Text(if (read != null) "Read ${fmtFull(isoMs(read))}" else if (del != null) "Delivered ${fmtFull(isoMs(del))}" else "Not delivered yet") },
              leadingContent = { Icon(if (read != null) Icons.Filled.DoneAll else Icons.Filled.Done, null, tint = if (read != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) })
          }
        }
      },
    )
  }
}

private fun preview(m: Msg) = when { m.deleted -> "Message deleted"; m.kind == "image" -> "Photo"; m.kind == "gif" -> "GIF"; m.kind == "sticker" -> "Sticker"; else -> m.body ?: "" }

@Composable
private fun MenuRow(icon: ImageVector, label: String, tint: Color = Color.Unspecified, onClick: () -> Unit) {
  ListItem(headlineContent = { Text(label, color = tint) }, leadingContent = { Icon(icon, null, tint = if (tint == Color.Unspecified) LocalContentColor.current else tint) }, modifier = Modifier.clickable(onClick = onClick))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageList(d: RoomData, me: Me, isGroup: Boolean, repo: Repo, onLong: (Msg) -> Unit, onOpenProfile: (String) -> Unit) {
  val msgs = d.msgs
  val flags = remember(msgs) { Core.layout(LongArray(msgs.size) { msgs[it].at }, LongArray(msgs.size) { (msgs[it].senderId ?: "").hashCode().toLong() }) }
  val byId = remember(msgs) { msgs.associateBy { it.id } }
  val listState = rememberLazyListState()
  LaunchedEffect(msgs.lastOrNull()?.id) { listState.animateScrollToItem(0) }
  LazyColumn(Modifier.fillMaxSize(), state = listState, reverseLayout = true, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)) {
    items(count = msgs.size, key = { msgs[msgs.size - 1 - it].id }) { rev ->
      val i = msgs.size - 1 - rev
      val m = msgs[i]; val f = flags[i].toInt()
      Column {
        if (f and Core.DAY_START != 0) Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
          Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) { Text(fmtDay(m.at), Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium) }
        }
        Bubble(m, mine = m.senderId == me.id, first = f and Core.CLUSTER_FIRST != 0, last = f and Core.CLUSTER_LAST != 0, isGroup = isGroup,
          sender = m.senderId?.let { d.members[it] }, quoted = m.replyTo?.let { byId[it] }, ticks = d.ticks[m.id], reactions = d.reactions[m.id].orEmpty(),
          pinned = m.id in d.pins, starred = m.id in d.stars, repo = repo, onLong = { onLong(m) }, onOpenProfile = onOpenProfile)
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(
  m: Msg, mine: Boolean, first: Boolean, last: Boolean, isGroup: Boolean, sender: Person?, quoted: Msg?, ticks: Ticks?, reactions: List<Pair<String, String>>,
  pinned: Boolean, starred: Boolean, repo: Repo, onLong: () -> Unit, onOpenProfile: (String) -> Unit,
) {
  val cs = MaterialTheme.colorScheme
  val big = 20.dp; val small = 5.dp
  val shape = RoundedCornerShape(topStart = if (!mine && !first) small else big, topEnd = if (mine && !first) small else big, bottomStart = if (!mine && !last) small else big, bottomEnd = if (mine && !last) small else big)
  Column(Modifier.fillMaxWidth().padding(top = if (first) 6.dp else 1.dp), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
    if (isGroup && !mine && first) Text(sender?.name ?: "Member", style = MaterialTheme.typography.labelMedium, color = cs.primary,
      modifier = Modifier.padding(start = 12.dp, bottom = 2.dp).clickable { m.senderId?.let(onOpenProfile) })
    if (m.kind == "sticker" && !m.deleted && m.filePath != null) {
      ChatImage(repo, m.filePath, Modifier.size(140.dp).combinedClickable(onClick = {}, onLongClick = onLong), ContentScale.Fit)
    } else {
      Surface(shape = shape, color = if (mine) cs.primaryContainer else cs.surfaceContainerHigh, modifier = Modifier.widthIn(max = 300.dp).clip(shape).combinedClickable(onClick = {}, onLongClick = onLong)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
          if (quoted != null) Surface(shape = RoundedCornerShape(8.dp), color = cs.surface.copy(alpha = 0.5f), modifier = Modifier.padding(bottom = 6.dp)) {
            Row(Modifier.height(IntrinsicSize.Min)) {
              Box(Modifier.width(3.dp).fillMaxHeight().background(cs.primary))
              Text(preview(quoted), Modifier.padding(8.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
          }
          when {
            m.deleted -> Text("This message was deleted", fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            (m.kind == "image" || m.kind == "gif") && m.filePath != null -> ChatImage(repo, m.filePath, Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 320.dp).clip(RoundedCornerShape(12.dp)), ContentScale.Fit)
            else -> Text(m.body ?: "", style = MaterialTheme.typography.bodyLarge)
          }
          Row(Modifier.align(Alignment.End).padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            if (pinned) Icon(Icons.Filled.PushPin, null, Modifier.size(12.dp), tint = cs.onSurfaceVariant)
            if (starred) Icon(Icons.Filled.Star, null, Modifier.size(12.dp), tint = cs.tertiary)
            Spacer(Modifier.width(4.dp))
            Text((if (m.edited) "edited · " else "") + fmtClock(m.at), style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            // ticks only in DMs; groups show read status in message Info
            if (mine && !isGroup && !m.deleted) {
              Spacer(Modifier.width(4.dp))
              Icon(if (ticks == null) Icons.Filled.Done else Icons.Filled.DoneAll, if (ticks?.read == true) "Read" else if (ticks != null) "Delivered" else "Sent", Modifier.size(15.dp), tint = if (ticks?.read == true) cs.primary else cs.onSurfaceVariant)
            }
          }
        }
      }
    }
    if (reactions.isNotEmpty() && !m.deleted) {
      Surface(shape = RoundedCornerShape(12.dp), color = cs.surfaceContainerHighest, modifier = Modifier.offset(y = (-6).dp).padding(horizontal = 8.dp)) {
        Text(reactions.groupBy { it.second }.entries.joinToString("  ") { (e, l) -> if (l.size > 1) "$e ${l.size}" else e }, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelLarge)
      }
    }
  }
}

@Composable
private fun ChatImage(repo: Repo, path: String, modifier: Modifier, scale: ContentScale) {
  val url by produceState<String?>(null, path) { value = try { repo.fileUrl("chat", path) } catch (_: Exception) { null } }
  if (url != null) AsyncImage(model = url, contentDescription = null, contentScale = scale, modifier = modifier)
  else Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun StickerSheet(onDismiss: () -> Unit, onPick: (java.io.File) -> Unit) {
  val ctx = LocalContext.current
  var files by remember { mutableStateOf(StickerStore.list(ctx)) }
  var toRemove by remember { mutableStateOf<java.io.File?>(null) }
  val import = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris -> uris.forEach { StickerStore.import(ctx, it) }; files = StickerStore.list(ctx) }
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
      Text("My stickers", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
      FilledTonalButton(onClick = { import.launch("image/*") }) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text("Import") }
    }
    if (files.isEmpty()) Text("Import sticker files (WebP, PNG or GIF, up to 1 MB each) saved from WhatsApp or your gallery. They stay on this phone.", Modifier.padding(20.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    LazyVerticalGrid(GridCells.Fixed(4), Modifier.heightIn(max = 420.dp).padding(horizontal = 12.dp), contentPadding = PaddingValues(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      items(files, key = { it.name }) { f -> AsyncImage(model = f, contentDescription = "Sticker", contentScale = ContentScale.Fit, modifier = Modifier.aspectRatio(1f).combinedClickable(onClick = { onPick(f) }, onLongClick = { toRemove = f })) }
    }
    Spacer(Modifier.height(24.dp))
  }
  toRemove?.let { f ->
    AlertDialog(onDismissRequest = { toRemove = null }, title = { Text("Remove sticker?") }, text = { Text("It is deleted from this phone only.") },
      confirmButton = { TextButton(onClick = { f.delete(); files = StickerStore.list(ctx); toRemove = null }) { Text("Remove") } },
      dismissButton = { TextButton(onClick = { toRemove = null }) { Text("Cancel") } })
  }
}
