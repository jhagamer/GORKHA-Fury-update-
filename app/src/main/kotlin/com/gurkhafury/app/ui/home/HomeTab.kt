package com.gurkhafury.app.ui.home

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

private class HomeData(val scrims: List<JSONObject>, val news: List<NewsItem>, val authors: Map<String, Person>, val tiles: List<Pair<String, Int>>, val training: List<JSONObject>)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeTab(vm: AppViewModel, nav: Navigator, goTab: (String) -> Unit) {
  val me = vm.me ?: run { Loading(); return }
  val repo = vm.repo
  val home = rememberAsync(vm, setOf("scrims", "news", "training", "members", "scrim_players"), me.role) {
    val scrims = repo.nextScrims()
    val news = repo.news(3)
    val authors = repo.authors(news.mapNotNull { it.authorId }.toSet())
    val tiles = when (me.role) {
      "admin" -> listOf("Members" to repo.countRows("members?select=id&status=neq.disabled"), "Waiting for code" to repo.countRows("members?select=id&status=eq.invited"), "Upcoming scrims" to scrims.size)
      "coach", "manager" -> listOf("Players" to repo.countRows("members?select=id&role=eq.player&status=neq.disabled"), "Open training" to repo.countRows("training?select=id&status=eq.open"), "Upcoming scrims" to scrims.size)
      "partner" -> listOf("Players" to repo.countRows("members?select=id&role=eq.player&status=neq.disabled"), "Upcoming scrims" to scrims.size)
      else -> emptyList()
    }
    val training = if (me.role == "player") try { repo.rest.get("training?select=id,title,status&member_id=eq.${me.id}&status=eq.open&limit=5").objects() } catch (_: Exception) { emptyList() } else emptyList()
    HomeData(scrims, news, authors, tiles, training)
  }
  val d = home.data
  LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
    item {
      Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { nav.push(Screen.Profile(me.id)) }) {
        Avatar(me.avatar, me.displayName, 56.dp); Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
          Text("Hi, ${me.displayName}", style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
          Text(me.role.replaceFirstChar { it.uppercase() } + " · UID " + Core.uid(me.uid), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    }
    if (d == null) item { if (home.error != null) ErrorState(home.error!!) { home.reload() } else Box(Modifier.fillMaxWidth().height(200.dp)) { Loading() } }
    else {
      if (d.tiles.isNotEmpty()) item {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          d.tiles.forEach { (label, n) -> ElevatedCard(Modifier.weight(1f)) { Column(Modifier.padding(14.dp)) { Text(n.toString(), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary); Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } } }
        }
      }
      // quick actions per role
      val actions = buildList<Triple<String, ImageVector, () -> Unit>> {
        if (me.role == "admin") { add(Triple("Add players", Icons.Filled.PersonAdd, { goTab("agent") })); add(Triple("New group", Icons.Filled.GroupAdd, { nav.push(Screen.NewGroup) })) }
        if (me.canAgent) add(Triple("Ask Agent", Icons.Filled.SmartToy, { goTab("agent") }))
        if (me.isStaff) add(Triple("Coach panel", Icons.Filled.SportsEsports, { nav.push(Screen.CoachPanel) }))
        if (me.canHub) add(Triple("Leaderboard", Icons.Filled.Leaderboard, { goTab("hub") }))
        if (me.role in setOf("admin", "media")) add(Triple("Post news", Icons.Filled.Campaign, { nav.push(Screen.NewsCompose) }))
        add(Triple("Messages", Icons.Filled.Chat, { goTab("chat") }))
        add(Triple("Call log", Icons.Filled.History, { nav.push(Screen.CallLog) }))
      }
      item { FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { actions.forEach { (t, i, f) -> AssistChip(onClick = f, label = { Text(t) }, leadingIcon = { Icon(i, null, Modifier.size(18.dp)) }) } } }

      item { SectionTitle(if (me.role == "player") "My next scrims" else "Next scrims") }
      item { FilledTonalButton(onClick = { nav.push(Screen.Scrims) }) { Text(if (me.role == "admin") "Post or manage scrims" else "All scrims") } }
      if (d.scrims.isEmpty()) item { Text("No scrims scheduled.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp)) }
      else items(d.scrims, key = { it.getLong("id") }) { s ->
        val at = isoMs(s.str("starts_at"))
        ElevatedCard(Modifier.fillMaxWidth()) {
          Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
              Text(s.optString("name"), style = MaterialTheme.typography.titleMedium)
              Text(listOfNotNull(s.str("opponent")?.let { "vs $it" }, fmtFull(at)).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Countdown(at)
          }
        }
      }
      if (me.role == "player" && d.training.isNotEmpty()) {
        item { SectionTitle("My open training") }
        items(d.training, key = { it.optString("id") }) { t -> ListItem(headlineContent = { Text(t.optString("title")) }, leadingContent = { Icon(Icons.Filled.FitnessCenter, null) }, colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer), modifier = Modifier.clip(RoundedCornerShape(16.dp))) }
      }
      item { Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { SectionTitle("Announcements", Modifier.weight(1f)); TextButton(onClick = { goTab("news") }) { Text("See all") } } }
      if (d.news.isEmpty()) item { Text("Nothing new.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp)) }
      else items(d.news, key = { "n" + it.id }) { n ->
        ElevatedCard(onClick = { nav.push(Screen.NewsDetail(n.id)) }, modifier = Modifier.fillMaxWidth()) {
          Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(n.title, style = MaterialTheme.typography.titleMedium)
            Text("${d.authors[n.authorId]?.name ?: "Team"} · ${fmtShort(n.at)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(n.body, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
          }
        }
      }
    }
  }
}

@Composable
private fun Countdown(at: Long) {
  var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(at) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
  val mins = ((at - now) / 60_000).coerceAtLeast(0)
  val text = when { at <= now -> "Live"; mins < 60 -> "in ${mins}m"; mins < 1440 -> "in ${mins / 60}h ${mins % 60}m"; else -> "in ${mins / 1440}d" }
  AssistChip(onClick = {}, label = { Text(text) }, leadingIcon = { Icon(Icons.Filled.Schedule, null, Modifier.size(16.dp)) })
}
