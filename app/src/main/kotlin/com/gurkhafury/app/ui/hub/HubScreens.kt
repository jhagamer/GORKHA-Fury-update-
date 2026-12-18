package com.gurkhafury.app.ui.hub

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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.geometry.Offset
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

private val METRICS = listOf("rating" to "Rating", "attendance" to "Attendance", "wins" to "Scrim wins", "training" to "Training", "coach" to "Coach")
private fun metricValue(r: JSONObject, m: String): String = if (r.isNull(m)) "-" else when (m) { "attendance", "training" -> "${r.optDouble(m).let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }}%"; "wins" -> r.optInt(m).toString(); else -> r.optDouble(m).toString() }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HubTab(vm: AppViewModel, nav: Navigator) {
  var metric by rememberSaveable { mutableStateOf("rating") }
  var game by rememberSaveable { mutableStateOf<String?>(null) }
  val games = rememberAsync(vm) { vm.repo.games() }
  val board = rememberAsync(vm, setOf("match_stats", "scrims", "scrim_players", "training", "pentagon_scores", "members", "lineups"), metric + "|" + (game ?: "")) { vm.repo.leaderboard(metric, game) }
  Column(Modifier.fillMaxSize()) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      items(METRICS) { (k, label) -> FilterChip(selected = metric == k, onClick = { metric = k }, label = { Text(label) }) }
    }
    games.data?.let { g -> if (g.isNotEmpty()) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      item { AssistChip(onClick = { game = null }, label = { Text("All games") }, colors = if (game == null) AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else AssistChipDefaults.assistChipColors()) }
      items(g) { (id, label) -> AssistChip(onClick = { game = id }, label = { Text(label) }, colors = if (game == id) AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else AssistChipDefaults.assistChipColors()) }
    } }
    val rows = board.data
    when {
      rows == null && board.error != null -> ErrorState(board.error!!) { board.reload() }
      rows == null -> Loading()
      rows.isEmpty() -> EmptyState(Icons.Filled.Leaderboard, "No players yet", "Players you can view will be ranked here once they have scrims, matches or coach scores.")
      else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (rows.size >= 3) item { Podium(rows.take(3), metric) { r -> nav.push(Screen.Player(r.getString("id"), r.optString("name"), metric)) } }
        items(if (rows.size >= 3) rows.drop(3) else rows, key = { it.getString("id") }) { r ->
          ElevatedCard(onClick = { nav.push(Screen.Player(r.getString("id"), r.optString("name"), metric)) }, modifier = Modifier.fillMaxWidth().animateItem()) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
              Text("#${r.optInt("rk")}", Modifier.width(44.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
              Avatar(r.str("avatar"), r.optString("name"), 40.dp); Spacer(Modifier.width(12.dp))
              Column(Modifier.weight(1f)) { Text(r.optString("name"), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); r.str("username")?.let { Text("@$it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
              Text(metricValue(r, metric), style = MaterialTheme.typography.titleLarge)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun Podium(top: List<JSONObject>, metric: String, onClick: (JSONObject) -> Unit) {
  // order on screen: 2nd, 1st, 3rd
  val order = listOf(top[1], top[0], top[2]); val heights = listOf(96.dp, 124.dp, 80.dp)
  Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
    order.forEachIndexed { i, r ->
      Column(Modifier.weight(1f).clickable { onClick(r) }, horizontalAlignment = Alignment.CenterHorizontally) {
        Avatar(r.str("avatar"), r.optString("name"), if (i == 1) 64.dp else 52.dp)
        Text(r.optString("name"), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
        Text(metricValue(r, metric), style = MaterialTheme.typography.titleMedium)
        Surface(shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp), color = if (i == 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth().height(heights[i])) {
          Box(contentAlignment = Alignment.TopCenter) { Text("#${r.optInt("rk")}", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.headlineSmall, color = if (i == 1) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer) }
        }
      }
    }
  }
}

@Composable
fun PlayerScreen(vm: AppViewModel, nav: Navigator, s: Screen.Player) {
  val data = rememberAsync(vm, setOf("match_stats", "pentagon_scores", "scrims", "training"), s.memberId) {
    val row = vm.repo.leaderboard("rating", null).firstOrNull { it.getString("id") == s.memberId }
    row to vm.repo.latestPentagon(s.memberId)
  }
  Scaffold(topBar = { GfTopBar(s.name, onBack = { nav.pop() }, actions = { IconButton(onClick = { nav.push(Screen.Profile(s.memberId)) }) { Icon(Icons.Filled.Person, "Profile") } }) }) { pad ->
    val d = data.data
    when {
      d == null && data.error != null -> Box(Modifier.padding(pad)) { ErrorState(data.error!!) { data.reload() } }
      d == null -> Box(Modifier.padding(pad)) { Loading() }
      else -> Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ElevatedCard(Modifier.fillMaxWidth()) {
          Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Coach assessment", style = MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.Start))
            if (d.second.isEmpty()) Text("No coach scores yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))
            else RadarChart(d.second, Modifier.fillMaxWidth().aspectRatio(1f))
          }
        }
        d.first?.let { r ->
          ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
              Text("Last 30 days", style = MaterialTheme.typography.titleMedium)
              METRICS.chunked(3).forEach { rowM -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) { rowM.forEach { (k, label) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(metricValue(r, k), style = MaterialTheme.typography.titleLarge, color = if (k == s.metric) MaterialTheme.colorScheme.primary else LocalContentColor.current); Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
              } } }
            }
          }
        }
      }
    }
  }
}

/** Pentagon/radar chart. Vertices come from the C++ core. */
@Composable
fun RadarChart(axes: List<Pair<String, Float>>, modifier: Modifier = Modifier) {
  val cs = MaterialTheme.colorScheme
  val measurer = rememberTextMeasurer()
  val maxV = if ((axes.maxOfOrNull { it.second } ?: 0f) <= 10f) 10f else 100f
  val anim = remember { Animatable(0f) }
  LaunchedEffect(axes) { anim.snapTo(0f); anim.animateTo(1f, tween(700, easing = com.gurkhafury.app.ui.theme.Motion.EmphasizedDecelerate)) }
  val vals = remember(axes) { FloatArray(axes.size) { axes[it].second } }
  Canvas(modifier) {
    val c = Offset(size.width / 2, size.height / 2); val r = size.minDimension / 2 * 0.68f
    val n = axes.size
    if (n < 3) return@Canvas
    for (ring in 1..4) {
      val pts = Core.radar(FloatArray(n) { maxV * ring / 4f }, maxV, c.x, c.y, r)
      val path = Path().apply { moveTo(pts[0], pts[1]); for (i in 1 until n) lineTo(pts[2 * i], pts[2 * i + 1]); close() }
      drawPath(path, cs.outlineVariant, style = Stroke(1.dp.toPx()))
    }
    val outer = Core.radar(FloatArray(n) { maxV }, maxV, c.x, c.y, r)
    for (i in 0 until n) drawLine(cs.outlineVariant, c, Offset(outer[2 * i], outer[2 * i + 1]), 1.dp.toPx())
    val pts = Core.radar(FloatArray(n) { vals[it] * anim.value }, maxV, c.x, c.y, r)
    val poly = Path().apply { moveTo(pts[0], pts[1]); for (i in 1 until n) lineTo(pts[2 * i], pts[2 * i + 1]); close() }
    drawPath(poly, cs.primary.copy(alpha = 0.28f)); drawPath(poly, cs.primary, style = Stroke(2.5.dp.toPx(), join = StrokeJoin.Round))
    for (i in 0 until n) drawCircle(cs.primary, 4.dp.toPx(), Offset(pts[2 * i], pts[2 * i + 1]))
    val label = Core.radar(FloatArray(n) { maxV }, maxV, c.x, c.y, r * 1.2f)
    for (i in 0 until n) {
      val t = measurer.measure(AnnotatedString("${axes[i].first} ${vals[i].let { if (it % 1f == 0f) it.toInt().toString() else it.toString() }}"), TextStyle(fontSize = 12.sp, color = cs.onSurface))
      drawText(t, topLeft = Offset(label[2 * i] - t.size.width / 2f, label[2 * i + 1] - t.size.height / 2f))
    }
  }
}
