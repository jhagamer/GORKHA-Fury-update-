package com.gurkhafury.app.ui.team

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gurkhafury.app.AppViewModel
import com.gurkhafury.app.data.*
import com.gurkhafury.app.ui.Navigator
import com.gurkhafury.app.ui.Screen
import com.gurkhafury.app.ui.common.*
import com.gurkhafury.app.ui.hub.RadarChart
import org.json.JSONObject
import kotlin.math.roundToInt

private val DEFAULT_AXES = listOf("Aim" to 5f, "Game sense" to 5f, "Communication" to 5f, "Positioning" to 5f, "Teamwork" to 5f)
private val TACTIC_CATEGORIES = listOf("general", "positioning", "rotations", "comms", "aim", "utility")
private fun String.cap() = replaceFirstChar { it.uppercase() }
private fun parseAxes(r: JSONObject?): List<Pair<String, Float>> =
  r?.optJSONArray("axes")?.objects().orEmpty().map { (it.str("name") ?: it.str("label") ?: it.str("key") ?: "?") to it.optDouble("value", it.optDouble("score", 0.0)).toFloat() }

/** Players this person coaches (admin and partner see everyone). Coach and Admin edit; Manager and Partner only read. */
@Composable
fun CoachPanelScreen(vm: AppViewModel, nav: Navigator) {
  val me = vm.me ?: return
  val players = rememberAsync(vm, setOf("members"), "coach") { vm.repo.coachPlayers() }
  var q by remember { mutableStateOf("") }
  Scaffold(topBar = { GfTopBar("Coach panel", if (me.role == "admin" || me.role == "coach") "Skills, notes, training, tactics" else "Read only", onBack = { nav.pop() }) }) { pad ->
    Box(Modifier.padding(pad).fillMaxSize()) {
      val list = players.data
      when {
        list == null && players.error != null -> ErrorState(players.error!!) { players.reload() }
        list == null -> Loading()
        list.isEmpty() -> EmptyState(Icons.Filled.Groups, "No players yet", "Players assigned to you appear here. An admin can assign them from Admin, Assign players.")
        else -> Column(Modifier.fillMaxSize()) {
          OutlinedTextField(q, { q = it.take(30) }, label = { Text("Search players") }, singleLine = true, leadingIcon = { Icon(Icons.Filled.Search, null) }, modifier = Modifier.fillMaxWidth().padding(16.dp, 8.dp))
          LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(list.filter { q.isBlank() || it.name.contains(q, true) || it.username.orEmpty().contains(q, true) }, key = { it.id }) { p ->
              val plate = p.nameplate != null
              Nameplate(p.nameplate, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)) {
                Row(Modifier.fillMaxWidth().clickable { nav.push(Screen.CoachPlayer(p.id, p.name)) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                  Avatar(p.avatar, p.name, 44.dp); Spacer(Modifier.width(12.dp))
                  Column(Modifier.weight(1f)) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium, color = if (plate) Color.White else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    p.username?.let { Text("@$it", style = MaterialTheme.typography.bodySmall, color = if (plate) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant) }
                  }
                  Icon(Icons.Filled.ChevronRight, null, tint = if (plate) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
                }
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoachPlayerScreen(vm: AppViewModel, nav: Navigator, memberId: String, name: String) {
  val me = vm.me ?: return
  val canEdit = me.role == "admin" || me.role == "coach"
  val snack = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val games = rememberAsync(vm) { vm.repo.games() }
  val own = rememberAsync(vm, emptySet(), memberId) { vm.repo.playerGames(memberId) }
  val notes = rememberAsync(vm, emptySet(), memberId) { vm.repo.coachRows("coach_notes", memberId) }
  val training = rememberAsync(vm, setOf("training"), memberId) { vm.repo.coachRows("training", memberId) }
  val tactics = rememberAsync(vm, emptySet(), memberId) { vm.repo.coachRows("tactical_observations", memberId) }
  val skills = rememberAsync(vm, setOf("pentagon_scores"), memberId) { vm.repo.coachRows("pentagon_scores", memberId) }
  var picked by remember { mutableStateOf<String?>(null) }
  var tab by rememberSaveable { mutableStateOf(0) }
  var adding by remember { mutableStateOf(false) }
  val gameList = games.data.orEmpty()
  val gameName = { id: String? -> gameList.firstOrNull { it.first == id }?.second ?: id.orEmpty().uppercase() }
  val game = picked ?: own.data?.firstOrNull() ?: gameList.firstOrNull()?.first

  fun act(block: suspend () -> Unit) = guarded(scope, snack, block)
  fun needGame(): String = game ?: throw ApiError(0, "Pick a game first")
  fun canDelete(r: JSONObject) = canEdit && (me.role == "admin" || r.str("author_id") == me.id)

  Scaffold(
    topBar = { GfTopBar(name, if (canEdit) "Coach panel" else "Coach panel · read only", onBack = { nav.pop() }, actions = { IconButton(onClick = { nav.push(Screen.Profile(memberId)) }) { Icon(Icons.Filled.Person, "Profile") } }) },
    snackbarHost = { SnackbarHost(snack) },
    floatingActionButton = { if (canEdit && tab in 1..3) ExtendedFloatingActionButton(onClick = { adding = true }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add") }) },
  ) { pad ->
    Column(Modifier.padding(pad).fillMaxSize()) {
      if (gameList.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(gameList) { (id, label) -> FilterChip(selected = id == game, onClick = { picked = id }, label = { Text(label) }) }
      }
      TabRow(selectedTabIndex = tab) { listOf("Skills", "Notes", "Training", "Tactics").forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) }) } }
      when (tab) {
        0 -> SkillsTab(skills, game, canEdit) { axes -> act { vm.repo.savePentagon(memberId, needGame(), axes, null); skills.reload(); snack.showSnackbar("Assessment saved") } }
        1 -> RowsList(notes, "No notes yet", if (canEdit) "Tap Add to write the first coaching note." else "Coaches have not written notes for this player.") { r ->
          Entry(canDelete(r), { act { vm.repo.coachDelete("coach_notes", r.getString("id")); notes.reload() } }, "${gameName(r.str("game_id"))} · ${fmtFull(isoMs(r.str("created_at")))}") { Text(r.optString("body")) }
        }
        2 -> RowsList(training, "No training tasks", if (canEdit) "Tap Add to assign a training task." else "No training tasks for this player.") { r ->
          val done = r.optString("status") == "done"
          val due = r.str("due_at")?.let { " · due ${fmtFull(isoMs(it))}" }.orEmpty()
          Entry(canDelete(r), { act { vm.repo.coachDelete("training", r.getString("id")); training.reload() } }, "${r.optString("priority").cap()} priority$due · ${gameName(r.str("game_id"))}") {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Checkbox(checked = done, enabled = canEdit, onCheckedChange = { v -> act { vm.repo.trainingSet(r.getString("id"), v); training.reload() } })
              Column { Text(r.optString("title"), style = MaterialTheme.typography.titleSmall); r.str("detail")?.let { Text(it, style = MaterialTheme.typography.bodyMedium) } }
            }
          }
        }
        else -> RowsList(tactics, "No tactical observations", if (canEdit) "Tap Add to record what you noticed." else "Nothing recorded yet.") { r ->
          Entry(canDelete(r), { act { vm.repo.coachDelete("tactical_observations", r.getString("id")); tactics.reload() } }, "${r.optString("category").cap()} · ${gameName(r.str("game_id"))} · ${fmtFull(isoMs(r.str("created_at")))}") { Text(r.optString("body")) }
        }
      }
    }
  }

  if (adding) AddEntryDialog(tab, onDismiss = { adding = false }) { title, body, choice, days ->
    adding = false
    act {
      val g = needGame()
      when (tab) {
        1 -> { vm.repo.coachAdd("coach_notes", memberId, g, JSONObject().put("body", body)); notes.reload() }
        2 -> {
          val f = JSONObject().put("title", title).put("priority", choice)
          if (body.isNotEmpty()) f.put("detail", body)
          if (days > 0) f.put("due_at", java.time.Instant.now().plusSeconds(days * 86_400L).toString())
          vm.repo.coachAdd("training", memberId, g, f); training.reload()
        }
        else -> { vm.repo.coachAdd("tactical_observations", memberId, g, JSONObject().put("category", choice).put("body", body)); tactics.reload() }
      }
    }
  }
}

@Composable
private fun RowsList(a: Async<List<JSONObject>>, emptyTitle: String, emptyBody: String, item: @Composable (JSONObject) -> Unit) {
  val rows = a.data
  when {
    rows == null && a.error != null -> ErrorState(a.error!!) { a.reload() }
    rows == null -> Loading()
    rows.isEmpty() -> EmptyState(Icons.Filled.Inbox, emptyTitle, emptyBody)
    else -> LazyColumn(contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { items(rows, key = { it.getString("id") }) { item(it) } }
  }
}

@Composable
private fun Entry(deletable: Boolean, onDelete: () -> Unit, meta: String, content: @Composable ColumnScope.() -> Unit) {
  ElevatedCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      content()
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(meta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        if (deletable) IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, "Delete") }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SkillsTab(rows: Async<List<JSONObject>>, game: String?, canEdit: Boolean, onSave: (List<Pair<String, Float>>) -> Unit) {
  val all = rows.data
  if (all == null) { if (rows.error != null) ErrorState(rows.error!!) { rows.reload() } else Loading(); return }
  val latest = all.firstOrNull { it.str("game_id") == game }
  val saved = remember(latest?.str("id")) { parseAxes(latest) }
  val axes = remember(latest?.str("id"), game) { mutableStateListOf<Pair<String, Float>>().apply { addAll(saved.ifEmpty { DEFAULT_AXES }) } }
  var newAxis by remember { mutableStateOf("") }
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    ElevatedCard(Modifier.fillMaxWidth()) {
      Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (latest == null) "No assessment yet" else "Latest assessment · ${fmtDay(isoMs(latest.str("created_at")))}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.Start))
        if (saved.size >= 3) RadarChart(saved, Modifier.fillMaxWidth().aspectRatio(1f))
        else Text(if (canEdit) "Score the skills below and save to draw the chart." else "The coach has not scored this player yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))
      }
    }
    if (canEdit) {
      SectionTitle("New assessment (0 to 10)")
      axes.forEachIndexed { i, (n, v) ->
        Row(verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            Text("$n · ${v.roundToInt()}")
            Slider(value = v, onValueChange = { axes[i] = n to it.roundToInt().toFloat() }, valueRange = 0f..10f, steps = 9)
          }
          if (axes.size > 3) IconButton(onClick = { axes.removeAt(i) }) { Icon(Icons.Filled.Close, "Remove $n") }
        }
      }
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(newAxis, { newAxis = it.take(20) }, label = { Text("Add a skill") }, singleLine = true, modifier = Modifier.weight(1f))
        FilledTonalIconButton(onClick = { axes.add(newAxis.trim() to 5f); newAxis = "" }, enabled = newAxis.isNotBlank() && axes.size < 10) { Icon(Icons.Filled.Add, "Add skill") }
      }
      Button(onClick = { onSave(axes.toList()) }, enabled = game != null, modifier = Modifier.fillMaxWidth()) { Text("Save assessment") }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddEntryDialog(tab: Int, onDismiss: () -> Unit, onSubmit: (title: String, body: String, choice: String, days: Int) -> Unit) {
  var title by remember { mutableStateOf("") }
  var body by remember { mutableStateOf("") }
  var choice by remember { mutableStateOf(if (tab == 2) "medium" else "general") }
  var days by remember { mutableIntStateOf(-1) }
  val valid = if (tab == 2) title.isNotBlank() else body.isNotBlank()
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(when (tab) { 1 -> "New note"; 2 -> "New training task"; else -> "New tactical observation" }) },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (tab == 2) OutlinedTextField(title, { title = it.take(80) }, label = { Text("Task") }, singleLine = true)
        OutlinedTextField(body, { body = it.take(1000) }, label = { Text(if (tab == 2) "Details (optional)" else "Write here") }, minLines = 3)
        if (tab == 2) {
          SectionTitle("Priority")
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("low", "medium", "high").forEach { FilterChip(selected = choice == it, onClick = { choice = it }, label = { Text(it.cap()) }) } }
          SectionTitle("Due")
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(-1 to "No date", 1 to "Tomorrow", 3 to "3 days", 7 to "1 week").forEach { (d, l) -> FilterChip(selected = days == d, onClick = { days = d }, label = { Text(l) }) } }
        }
        if (tab == 3) {
          SectionTitle("Category")
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { TACTIC_CATEGORIES.forEach { FilterChip(selected = choice == it, onClick = { choice = it }, label = { Text(it.cap()) }) } }
        }
      }
    },
    confirmButton = { TextButton(enabled = valid, onClick = { onSubmit(title.trim(), body.trim(), choice, days) }) { Text("Save") } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}
