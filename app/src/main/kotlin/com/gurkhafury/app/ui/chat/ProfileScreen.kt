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
fun ProfileScreen(vm: AppViewModel, nav: Navigator, memberId: String) {
  val me = vm.me ?: return
  val own = memberId == me.id
  val card = rememberAsync(vm, setOf("members"), memberId) { vm.repo.profileCard(memberId) }
  val snack = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  Scaffold(
    topBar = { GfTopBar("Profile", onBack = { nav.pop() }, actions = { if (own) IconButton(onClick = { nav.push(Screen.EditProfile) }) { Icon(Icons.Filled.Edit, "Edit profile") } }) },
    snackbarHost = { SnackbarHost(snack) },
  ) { pad ->
    val j = card.data
    when {
      j == null && card.error != null -> Box(Modifier.padding(pad)) { ErrorState(card.error!!) { card.reload() } }
      j == null -> Box(Modifier.padding(pad)) { Loading() }
      else -> ProfileBody(j, own, Modifier.padding(pad), onMessage = {
        guarded(scope, snack) { val id = vm.repo.startDm(memberId); nav.replace(Screen.Room(id, j.optString("full_name").ifEmpty { j.optString("username", "Chat") }, false, memberId)) }
      })
    }
  }
}

@Composable
fun ProfileBody(j: JSONObject, own: Boolean, modifier: Modifier = Modifier, onMessage: () -> Unit) {
  val clipboard = LocalClipboardManager.current
  val cs = MaterialTheme.colorScheme
  val accent = j.str("accent")?.let { try { Color(android.graphics.Color.parseColor(it)) } catch (_: Exception) { null } } ?: cs.primary
  val name = j.str("full_name") ?: j.str("username") ?: "Member"
  Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
    Box {
      val banner = avatarUrl(j.str("banner"))
      Box(Modifier.fillMaxWidth().height(140.dp).background(Brush.horizontalGradient(listOf(accent, accent.copy(alpha = 0.55f))))) {
        if (banner != null) AsyncImage(model = banner, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
      }
      Avatar(j.str("avatar"), name, 96.dp, Modifier.padding(start = 20.dp, top = 92.dp).border(4.dp, cs.surface, CircleShape))
    }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
      Spacer(Modifier.height(4.dp))
      val plate = j.str("nameplate")
      Nameplate(plate, Modifier.fillMaxWidth()) {
        Column(Modifier.padding(if (plate != null) 14.dp else 0.dp)) {
          Text(name, style = MaterialTheme.typography.headlineSmall, color = if (plate != null) Color.White else Color.Unspecified)
          j.str("username")?.let { Text("@$it", color = if (plate != null) Color.White.copy(alpha = 0.8f) else cs.onSurfaceVariant) }
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        RoleChip(j.str("role"))
        j.str("tag")?.let { AssistChip(onClick = {}, label = { Text(it) }, leadingIcon = { Icon(Icons.Filled.Sell, null, Modifier.size(16.dp)) }) }
      }
      j.str("status_text")?.let { Text("“$it”", style = MaterialTheme.typography.bodyLarge, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic) }
      if (!own) FilledTonalButton(onClick = onMessage, Modifier.fillMaxWidth()) { Icon(Icons.AutoMirrored.Filled.Send, null); Spacer(Modifier.width(8.dp)); Text("Message") }

      InfoCard("About") { Text(j.str("bio") ?: "No bio yet.", color = if (j.str("bio") == null) cs.onSurfaceVariant else cs.onSurface) }
      InfoCard("Identity") {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) { Text("UID", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant); Text(Core.uid(j.optString("uid")), style = MaterialTheme.typography.titleMedium) }
          IconButton(onClick = { clipboard.setText(AnnotatedString(j.optString("uid"))) }) { Icon(Icons.Filled.ContentCopy, "Copy UID") }
        }
        Text("Joined ${fmtDay(isoMs(j.str("joined")))}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        Text(roleAccess(j.optString("role")), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
      }
      val games = j.optJSONArray("game_profiles")?.objects().orEmpty()
      if (games.isNotEmpty()) InfoCard("Games") {
        games.forEach { g -> Text("${g.optString("game").uppercase()} · ${g.str("ign") ?: "-"}${g.str("role")?.let { " · $it" } ?: ""}${g.str("team")?.let { " · $it" } ?: ""}") }
      }
      val lineups = j.optJSONArray("lineups")?.objects().orEmpty()
      if (lineups.isNotEmpty()) InfoCard("Lineups") { lineups.forEach { Text("${it.optString("lineup")}${it.str("slot")?.let { s -> " · $s" } ?: ""}") } }
      j.optJSONObject("stats")?.let { st ->
        InfoCard("Stats") {
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Stat("Matches", st.optInt("matches").toString()); Stat("Avg rating", if (st.isNull("avg_rating")) "-" else st.optDouble("avg_rating").toString())
            Stat("Attended", "${st.optInt("attended")}/${st.optInt("scrims")}")
          }
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) { Stat("No-shows", st.optInt("no_shows").toString()); Stat("Open training", st.optInt("open_training").toString()) }
        }
      }
      j.optJSONObject("staff")?.let { st ->
        InfoCard("Coaching") {
          Text("${st.optInt("assigned_players")} assigned players")
          st.optJSONArray("lineups")?.objects()?.forEach { Text("${it.optString("lineup")} · ${it.optString("kind")}") }
        }
      }
      Spacer(Modifier.height(24.dp))
    }
  }
}

private fun roleAccess(role: String) = when (role) {
  "admin" -> "Full access: members, roles, news, lineups, Hub and Agent."
  "manager" -> "Manages lineups and scrims. Access to Hub and Agent."
  "coach" -> "Reviews players and writes notes. Access to Hub and Agent."
  "partner" -> "Views team information. No player edits."
  "media" -> "Posts news and announcements."
  "player" -> "Plays scrims, sees own schedule and training."
  else -> ""
}

@Composable private fun Stat(label: String, value: String) { Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(8.dp)) { Text(value, style = MaterialTheme.typography.titleLarge); Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }

@Composable
fun InfoCard(title: String, content: @Composable ColumnScope.() -> Unit) {
  ElevatedCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
      content()
    }
  }
}
