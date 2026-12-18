package com.gurkhafury.app.ui.team

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.gurkhafury.app.AppViewModel
import com.gurkhafury.app.data.Person
import com.gurkhafury.app.data.objects
import com.gurkhafury.app.ui.Navigator
import com.gurkhafury.app.ui.common.*
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter

private val NPT = ZoneId.of("Asia/Kathmandu")
private fun hourLabel(h: Int) = "${if (h % 12 == 0) 12 else h % 12} ${if (h < 12) "AM" else "PM"}"

object FreeHours { var editing by mutableStateOf(false) }

/** Players only: asks once a day (Nepal date), and again when opened from Settings. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FreeHoursGate(vm: AppViewModel) {
  val me = vm.me ?: return
  if (me.role != "player") return
  val day = LocalDate.now(NPT).toString()
  val filter = "availability?member_id=eq.${me.id}&day=eq.$day"
  var hours by remember { mutableStateOf(setOf<Int>()) }
  var saved by remember(me.id, day) { mutableStateOf<Boolean?>(null) }
  var error by remember { mutableStateOf<String?>(null) }
  val scope = rememberCoroutineScope()
  LaunchedEffect(me.id, day) {
    runCatching { vm.repo.rest.get("$filter&select=hours").objects().firstOrNull() }.onSuccess { row ->
      saved = row != null
      row?.getJSONArray("hours")?.let { a -> hours = (0 until a.length()).map { a.getInt(it) }.toSet() }
    }
  }
  if (saved == null || (saved == true && !FreeHours.editing)) return
  AlertDialog(
    onDismissRequest = { if (saved == true) FreeHours.editing = false },
    title = { Text("When are you free today?") },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState())) {
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          (0..23).forEach { h -> FilterChip(selected = h in hours, onClick = { hours = if (h in hours) hours - h else hours + h }, label = { Text(hourLabel(h)) }) }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = {
        scope.launch {
          runCatching {
            val list = JSONArray(hours.sorted())
            if (saved == true) vm.repo.rest.update(filter, JSONObject().put("hours", list))
            else vm.repo.rest.insert("availability", JSONObject().put("member_id", me.id).put("day", day).put("hours", list))
          }.onSuccess { saved = true; FreeHours.editing = false }.onFailure { error = it.message }
        }
      }) { Text(if (hours.isEmpty()) "Not free today" else "Save") }
    },
  )
}

@Composable
fun PickPlayers(title: String, people: List<Person>, initial: Set<String>, onDismiss: () -> Unit, onDone: (List<String>) -> Unit) {
  var picked by remember { mutableStateOf(initial) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      LazyColumn(Modifier.heightIn(max = 380.dp)) {
        items(people, key = { it.id }) { p ->
          ListItem(headlineContent = { Text(p.name) }, trailingContent = { Checkbox(p.id in picked, { on -> picked = if (on) picked + p.id else picked - p.id }) })
        }
      }
    },
    confirmButton = { TextButton(onClick = { onDone(picked.toList()) }) { Text("Save") } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
  )
}

@Composable
fun ScrimsScreen(vm: AppViewModel, nav: Navigator) {
  val admin = vm.me?.role == "admin"
  val scrims = rememberAsync(vm, setOf("scrims", "scrim_players")) { vm.repo.rest.get("scrims?select=id,name,game,starts_at&starts_at=gte.${Instant.now()}&order=starts_at").objects() }
  val people = rememberAsync(vm) { vm.repo.people() }
  val games = rememberAsync(vm) { vm.repo.games() }
  val snack = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  var posting by remember { mutableStateOf(false) }
  var draft by remember { mutableStateOf<JSONObject?>(null) }
  var check by remember { mutableStateOf<Pair<Long, List<Pair<String, String>>>?>(null) } // scrim to (player, kind)
  var out by remember { mutableStateOf<String?>(null) }
  var deleting by remember { mutableStateOf<Pair<Long, String>?>(null) }
  fun name(id: String) = people.data.orEmpty().firstOrNull { it.id == id }?.name ?: "Player"
  fun act(block: suspend () -> Unit) { guarded(scope, snack) { block(); scrims.reload() } }

  Scaffold(
    topBar = { GfTopBar("Scrims", onBack = { nav.pop() }) },
    snackbarHost = { SnackbarHost(snack) },
    floatingActionButton = { if (admin) ExtendedFloatingActionButton(onClick = { posting = true }) { Text("Post scrim") } },
  ) { pad ->
    LazyColumn(Modifier.padding(pad).fillMaxSize()) {
      items(scrims.data.orEmpty(), key = { it.getLong("id") }) { s ->
        val id = s.getLong("id")
        val at = OffsetDateTime.parse(s.getString("starts_at")).atZoneSameInstant(NPT)
        ListItem(
          headlineContent = { Text(s.getString("name")) },
          supportingContent = { Text(at.format(DateTimeFormatter.ofPattern("EEE d MMM, h:mm a"))) },
          trailingContent = { if (admin) Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { act {
              val a = JSONArray(vm.repo.rest.rpc("scrim_availability", JSONObject().put("p_scrim", id)))
              check = id to a.objects().map { it.getString("player_id") to it.getString("kind") }
            } }) { Text("Free?") }
            IconButton(onClick = { deleting = id to s.getString("name") }) { Icon(Icons.Filled.Delete, "Delete scrim", tint = MaterialTheme.colorScheme.error) }
          } },
        )
      }
    }
  }

  deleting?.let { (id, label) ->
    AlertDialog(
      onDismissRequest = { deleting = null }, title = { Text("Delete $label?") },
      text = { Text("The scrim, its player list and its group chat are removed for everyone. This cannot be undone.") },
      confirmButton = { TextButton(onClick = { deleting = null; act { vm.repo.rest.remove("scrims?id=eq.$id") } }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
      dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
    )
  }
  if (posting) {
    var title by remember { mutableStateOf("") }
    var game by remember { mutableStateOf("") }
    var time by remember { mutableStateOf(LocalDateTime.now(NPT).plusDays(1).format(DateTimeFormatter.ofPattern("yyyy-MM-dd 19:00"))) }
    val start = runCatching { LocalDateTime.parse(time.replace(' ', 'T')).atZone(NPT).toInstant() }.getOrNull()
    AlertDialog(
      onDismissRequest = { posting = false },
      title = { Text("Post scrim") },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(title, { title = it }, label = { Text("Name") })
          OutlinedTextField(time, { time = it }, label = { Text("Nepal time (yyyy-mm-dd hh:mm)") }, isError = start == null)
          games.data.orEmpty().forEach { (gid, gname) -> FilterChip(selected = game == gid, onClick = { game = gid }, label = { Text(gname) }) }
        }
      },
      confirmButton = { TextButton(enabled = title.isNotBlank() && game.isNotEmpty() && start != null, onClick = {
        posting = false
        draft = JSONObject().put("p_name", title.trim()).put("p_game", game).put("p_start", start.toString())
      }) { Text("Pick players") } },
    )
  }
  draft?.let { row ->
    PickPlayers("Who is playing?", people.data.orEmpty().filter { it.role == "player" }, emptySet(), { draft = null }) { ids ->
      draft = null
      act { vm.repo.rest.rpc("post_scrim", row.put("p_players", JSONArray(ids))) }
    }
  }
  check?.let { (id, rows) ->
    val clashes = rows.filter { it.second == "clash" }.map { it.first }
    val subs = rows.filter { it.second == "substitute" }.map { it.first }
    val leaving = out
    AlertDialog(
      onDismissRequest = { check = null; out = null },
      title = { Text(if (leaving == null) "Time clashes" else "Replace ${name(leaving)} with") },
      text = {
        LazyColumn(Modifier.heightIn(max = 380.dp)) {
          if (leaving == null) {
            if (clashes.isEmpty()) item { Text("No clashes among players who entered hours.") }
            items(clashes) { p -> ListItem(headlineContent = { Text(name(p)) }, trailingContent = { TextButton(onClick = { out = p }) { Text("Replace") } }) }
          } else {
            if (subs.isEmpty()) item { Text("No free player for this game.") }
            items(subs) { p -> ListItem(headlineContent = { Text(name(p)) }, trailingContent = { TextButton(onClick = {
              check = null; out = null
              act { vm.repo.rest.rpc("substitute_player", JSONObject().put("p_scrim", id).put("p_out", leaving).put("p_in", p)) }
            }) { Text("Choose") } }) }
          }
        }
      },
      confirmButton = { TextButton(onClick = { check = null; out = null }) { Text("Close") } },
    )
  }
}
