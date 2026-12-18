package com.gurkhafury.app.ui.admin

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.gurkhafury.app.AppViewModel
import com.gurkhafury.app.data.str
import com.gurkhafury.app.data.objects
import com.gurkhafury.app.data.Person
import com.gurkhafury.app.ui.Navigator
import com.gurkhafury.app.ui.common.*
import org.json.JSONObject

private class Confirm(val message: String, val action: suspend () -> Unit)

private val ROLES = listOf("admin", "manager", "partner", "coach", "media", "player")
private fun String.cap() = replaceFirstChar { it.uppercase() }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RolePicker(selected: String, onPick: (String) -> Unit) {
  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    ROLES.forEach { r -> FilterChip(selected = r == selected, onClick = { onPick(r) }, label = { Text(r.cap()) }) }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminScreen(vm: AppViewModel, nav: Navigator) {
  val list = rememberAsync(vm, setOf("members")) { vm.repo.accounts() }
  val games = rememberAsync(vm) { vm.repo.games() }
  val snack = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val clip = LocalClipboardManager.current
  var adding by remember { mutableStateOf(false) }
  var code by remember { mutableStateOf<Pair<String, String>?>(null) } // email to code
  var roleFor by remember { mutableStateOf<JSONObject?>(null) }
  var confirm by remember { mutableStateOf<Confirm?>(null) }
  var busy by remember { mutableStateOf(false) }
  var assignFor by remember { mutableStateOf<String?>(null) }
  var assigned by remember { mutableStateOf(setOf<String>()) }

  fun act(block: suspend () -> Unit) {
    if (busy) return
    busy = true
    guarded(scope, snack) { try { block(); list.reload() } finally { busy = false } }
  }

  Scaffold(
    topBar = { GfTopBar("Admin toolkit", onBack = { nav.pop() }) },
    snackbarHost = { SnackbarHost(snack) },
    floatingActionButton = { ExtendedFloatingActionButton(onClick = { adding = true }, icon = { Icon(Icons.Filled.PersonAdd, null) }, text = { Text("Add account") }) },
  ) { pad ->
    Box(Modifier.padding(pad).fillMaxSize()) {
      val rows = list.data
      if (rows == null) { if (list.error != null) ErrorState(list.error!!) { list.reload() } else Loading() }
      else LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
        items(rows, key = { it.getString("id") }) { m ->
          val id = m.getString("id")
          val email = m.getString("email")
          val name = m.str("full_name") ?: m.str("username") ?: email
          var menu by remember { mutableStateOf(false) }
          ListItem(
            leadingContent = { Avatar(m.str("avatar"), name, 44.dp) },
            headlineContent = { Text(name) },
            supportingContent = { Text("$email\n${m.getString("role").cap()} · ${m.getString("status").cap()}") },
            trailingContent = {
              if (id != vm.me?.id) Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Actions for $name") }
                DropdownMenu(menu, { menu = false }) {
                  if (m.getString("role") in listOf("coach", "manager")) DropdownMenuItem({ Text("Assign players") }, { menu = false; act { assigned = vm.repo.rest.get("assignments?select=player_id&staff_id=eq.$id").objects().map { it.getString("player_id") }.toSet(); assignFor = id } })
                  DropdownMenuItem({ Text("Change role") }, { menu = false; roleFor = m })
                  DropdownMenuItem({ Text("New login code") }, { menu = false; confirm = Confirm("Make a new code for $email? They must set a new password.") { code = email to vm.repo.resetCode(id) } })
                  DropdownMenuItem({ Text("Deactivate") }, { menu = false; confirm = Confirm("Deactivate $email?") { vm.repo.disableMember(id) } })
                  DropdownMenuItem({ Text("Delete account") }, { menu = false; confirm = Confirm("Delete $email permanently?") { vm.repo.deleteMember(id) } })
                }
              }
            },
          )
        }
      }
    }
  }

  if (adding) {
    var email by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("player") }
    var picked by remember { mutableStateOf(setOf<String>()) }
    AlertDialog(
      onDismissRequest = { adding = false },
      title = { Text("Add account") },
      text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(email, { email = it.trim() }, label = { Text("Email") }, singleLine = true)
          RolePicker(role) { role = it }
          Text("Games", style = MaterialTheme.typography.labelLarge)
          FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            games.data.orEmpty().forEach { (gid, gname) -> FilterChip(selected = gid in picked, onClick = { picked = if (gid in picked) picked - gid else picked + gid }, label = { Text(gname) }) }
          }
        }
      },
      confirmButton = { TextButton(enabled = "@" in email && !busy, onClick = { adding = false; val e = email.lowercase(); act { code = e to vm.repo.addMember(e, role, picked.toList()) } }) { Text("Add") } },
      dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } },
    )
  }
  code?.let { (email, c) ->
    AlertDialog(
      onDismissRequest = { code = null },
      title = { Text("Login code") },
      text = { Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(c, style = MaterialTheme.typography.displaySmall); Text("Give this to $email. It expires in 24 hours.") } },
      confirmButton = { TextButton(onClick = { clip.setText(AnnotatedString(c)); code = null }) { Text("Copy") } },
      dismissButton = { TextButton(onClick = { code = null }) { Text("Close") } },
    )
  }
  roleFor?.let { m ->
    AlertDialog(
      onDismissRequest = { roleFor = null },
      title = { Text("Change role") },
      text = { RolePicker(m.getString("role")) { r -> roleFor = null; act { vm.repo.setRole(m.getString("id"), r); if (r == "coach" || r == "manager") { assigned = emptySet(); assignFor = m.getString("id") } } } },
      confirmButton = { TextButton(onClick = { roleFor = null }) { Text("Cancel") } },
    )
  }
  assignFor?.let { staff ->
    val players = list.data.orEmpty().filter { it.getString("role") == "player" }.map { Person(it.getString("id"), it.str("username"), it.str("full_name"), it.str("avatar"), "player") }
    com.gurkhafury.app.ui.team.PickPlayers("Assign players", players, assigned, { assignFor = null }) { ids ->
      assignFor = null
      act { vm.repo.rest.rpc("assign_players", JSONObject().put("p_staff", staff).put("p_players", org.json.JSONArray(ids))) }
    }
  }
  confirm?.let { c ->
    AlertDialog(
      onDismissRequest = { confirm = null },
      text = { Text(c.message) },
      confirmButton = { TextButton(onClick = { confirm = null; act(c.action) }) { Text("Confirm") } },
      dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
    )
  }
}
