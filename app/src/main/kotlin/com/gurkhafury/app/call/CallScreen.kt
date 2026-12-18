package com.gurkhafury.app.call

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gurkhafury.app.ui.Navigator
import com.gurkhafury.app.ui.common.Avatar
import com.gurkhafury.app.ui.common.GfTopBar
import kotlinx.coroutines.delay

private val Speaking = Color(0xFF4ADE80)

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun CallScreen(nav: Navigator, roomId: String, title: String) {
  val ctx = LocalContext.current
  val s by VoiceCallService.state.collectAsState()
  LaunchedEffect(s.isConnected) { if (s.isConnected && s.roomId == roomId && s.participantCount == 1) runCatching { com.gurkhafury.app.data.Rest(com.gurkhafury.app.data.Api(com.gurkhafury.app.data.SessionStore(ctx.applicationContext))).rpc("announce_call", org.json.JSONObject().put("p_chat", roomId)) } }
  var denied by remember { mutableStateOf(false) }
  var picking by remember { mutableStateOf(false) }
  val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
    if (ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) VoiceCallService.send(ctx, VoiceCallService.JOIN, roomId, title) else denied = true
  }
  fun join() = permissions.launch(if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS) else arrayOf(Manifest.permission.RECORD_AUDIO))
  val here = s.roomId == roomId
  LaunchedEffect(com.gurkhafury.app.push.PendingCall.call) {
    if (com.gurkhafury.app.push.PendingCall.call?.first == roomId) { com.gurkhafury.app.push.PendingCall.call = null; if (s.roomId == null) join() }
  }

  // call timer
  var secs by remember { mutableIntStateOf(0) }
  val live = here && s.isConnected
  LaunchedEffect(live) { secs = 0; while (live) { delay(1000); secs++ } }
  val clock = "%02d:%02d".format(secs / 60, secs % 60)
  val subtitle = when { live -> "$clock · ${s.participantCount} in call"; here -> "Connecting…"; else -> "Voice call" }

  Scaffold(topBar = { GfTopBar(title, subtitle, onBack = { nav.pop() }) }) { pad ->
    Column(Modifier.padding(pad).fillMaxSize()) {
      Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        when {
          here && s.isConnected -> LazyVerticalGrid(GridCells.Adaptive(130.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp)) {
            itemsIndexed(s.participants) { _, p -> Tile(p, p.key in s.activeSpeakers, p.name == "You" && s.isMuted) }
          }
          here -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CircularProgressIndicator()
            Text("Connecting to $title", color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          s.roomId != null -> Text("You are already in another call: ${s.title}", textAlign = TextAlign.Center, modifier = Modifier.padding(32.dp))
          else -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(32.dp)) {
            Avatar(null, title, 112.dp)
            Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text("Voice call · end-to-end encrypted", color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }
      s.error?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) }
      if (denied) Text("Allow the microphone in phone Settings to join.", color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))

      Surface(Modifier.fillMaxWidth().navigationBarsPadding(), shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp), contentAlignment = Alignment.Center) {
          if (s.roomId == null) Button(onClick = { join() }, modifier = Modifier.fillMaxWidth().height(56.dp)) { Icon(Icons.Filled.Call, null); Spacer(Modifier.width(8.dp)); Text("Join call") }
          else if (here) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Top) {
            Control(if (s.isMuted) Icons.Filled.MicOff else Icons.Filled.Mic, if (s.isMuted) "Unmute" else "Mute", active = s.isMuted, enabled = s.isConnected) { VoiceCallService.send(ctx, VoiceCallService.MUTE) }
            Control(if (s.isDeafened) Icons.Filled.HeadsetOff else Icons.Filled.Headset, if (s.isDeafened) "Undeafen" else "Deafen", active = s.isDeafened, enabled = s.isConnected) { VoiceCallService.send(ctx, VoiceCallService.DEAFEN) }
            if (s.outputs.isNotEmpty()) Control(outputIcon(s.output), "Audio", active = s.output.contains("Speaker", true), enabled = s.isConnected) { picking = true }
            Control(Icons.Filled.PictureInPictureAlt, if (s.overlay) "Hide" else "Bubble", active = s.overlay) {
              if (Settings.canDrawOverlays(ctx)) VoiceCallService.send(ctx, VoiceCallService.OVERLAY)
              else ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
            }
            Control(Icons.Filled.CallEnd, "Leave", danger = true) { VoiceCallService.send(ctx, VoiceCallService.LEAVE) }
          }
        }
      }
    }
  }

  if (picking) ModalBottomSheet(onDismissRequest = { picking = false }) {
    Text("Audio output", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
    s.outputs.forEach { name ->
      ListItem(
        leadingContent = { Icon(outputIcon(name), null) }, headlineContent = { Text(name) },
        trailingContent = { if (name == s.output) Icon(Icons.Filled.Check, "Selected", tint = MaterialTheme.colorScheme.primary) },
        modifier = Modifier.clickable { picking = false; VoiceCallService.send(ctx, VoiceCallService.OUTPUT, device = name) },
      )
    }
    Spacer(Modifier.height(24.dp))
  }
}

private fun outputIcon(name: String): ImageVector = when {
  name.contains("Speaker", true) -> Icons.AutoMirrored.Filled.VolumeUp
  name.contains("Bluetooth", true) -> Icons.Filled.Bluetooth
  name.contains("Wired", true) || name.contains("Head", true) -> Icons.Filled.Headset
  else -> Icons.Filled.PhoneInTalk
}

/** One person in the call: avatar with a green ring while they speak, and a mic-off badge when muted. */
@Composable
private fun Tile(person: CallPerson, speaking: Boolean, muted: Boolean) {
  val name = person.name
  val ring by animateDpAsState(if (speaking) 4.dp else 0.dp, tween(150), label = "ring")
  Column(Modifier.padding(8.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    Box(contentAlignment = Alignment.BottomEnd) {
      Box(Modifier.size(100.dp).then(if (ring > 0.dp) Modifier.border(ring, Speaking, CircleShape) else Modifier).padding(7.dp), contentAlignment = Alignment.Center) { Avatar(person.avatar, name, 86.dp) }
      if (muted) Icon(Icons.Filled.MicOff, "Muted", Modifier.size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error).padding(4.dp), tint = MaterialTheme.colorScheme.onError)
    }
    Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
    if (speaking) Text("Speaking", style = MaterialTheme.typography.labelSmall, color = Speaking)
  }
}

@Composable
private fun Control(icon: ImageVector, label: String, active: Boolean = false, danger: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
  val cs = MaterialTheme.colorScheme
  Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(62.dp)) {
    FilledIconButton(
      onClick = onClick, enabled = enabled, modifier = Modifier.size(if (danger) 56.dp else 52.dp),
      colors = when { danger -> IconButtonDefaults.filledIconButtonColors(containerColor = cs.error, contentColor = cs.onError); active -> IconButtonDefaults.filledIconButtonColors(containerColor = cs.primary, contentColor = cs.onPrimary); else -> IconButtonDefaults.filledTonalIconButtonColors() },
    ) { Icon(icon, label) }
    Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
  }
}
