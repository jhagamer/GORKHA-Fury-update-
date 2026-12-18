package com.gurkhafury.app.ui.settings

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

@Composable
fun SettingsTab(vm: AppViewModel, nav: Navigator) {
  val me = vm.me ?: return
  var confirmOut by remember { mutableStateOf(false) }
  Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    ElevatedCard(onClick = { nav.push(Screen.Profile(me.id)) }, modifier = Modifier.fillMaxWidth()) {
      Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(me.avatar, me.displayName, 64.dp); Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) { Text(me.displayName, style = MaterialTheme.typography.titleLarge); Text(me.role.replaceFirstChar { it.uppercase() } + " · " + Core.uid(me.uid), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
      }
    }
    SectionTitle("Profile")
    SettingRow(Icons.Filled.Edit, "Edit profile", "Photo or GIF, banner, bio, tag, colour") { nav.push(Screen.EditProfile) }
    SectionTitle("Account")
    SettingRow(Icons.Filled.AlternateEmail, "Change username", "@${me.username ?: "not set"}") { nav.push(Screen.ChangeUsername) }
    SettingRow(Icons.Filled.Lock, "Change password", "Needs your current password") { nav.push(Screen.ChangePassword) }
    if (me.role == "admin") {
      SectionTitle("Admin")
      SettingRow(Icons.Filled.AdminPanelSettings, "Admin toolkit", "Accounts, login codes and roles") { nav.push(Screen.Admin) }
    }
    if (me.role == "player") SettingRow(Icons.Filled.AdminPanelSettings, "My free hours", "Change today's hours") { com.gurkhafury.app.ui.team.FreeHours.editing = true }
    SettingRow(Icons.Filled.History, "Call log", "Made, received and missed voice calls") { nav.push(Screen.CallLog) }
    if (me.isStaff) SettingRow(Icons.Filled.SportsEsports, "Coach panel", "Skills, notes, training and tactics per player") { nav.push(Screen.CoachPanel) }
    SectionTitle("App")
    SettingRow(Icons.Filled.Palette, "Appearance", if (vm.dynamicColor) "Wallpaper colours" else "Team red") { nav.push(Screen.Appearance) }
    SettingRow(Icons.Filled.Info, "About", "Version ${com.gurkhafury.app.BuildConfig.VERSION_NAME}") { nav.push(Screen.About) }
    Spacer(Modifier.height(8.dp))
    FilledTonalButton(onClick = { confirmOut = true }, modifier = Modifier.fillMaxWidth().height(52.dp), colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer)) {
      Icon(Icons.AutoMirrored.Filled.Logout, null); Spacer(Modifier.width(8.dp)); Text("Sign out")
    }
  }
  if (confirmOut) AlertDialog(onDismissRequest = { confirmOut = false }, title = { Text("Sign out?") }, text = { Text("You will need your password to sign in again.") },
    confirmButton = { TextButton(onClick = { confirmOut = false; vm.signOut() }) { Text("Sign out") } }, dismissButton = { TextButton(onClick = { confirmOut = false }) { Text("Cancel") } })
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
  Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, onClick = onClick, modifier = Modifier.fillMaxWidth()) {
    Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
      Icon(icon, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(16.dp))
      Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleMedium); Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
      Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditProfileScreen(vm: AppViewModel, nav: Navigator) {
  val ctx = LocalContext.current
  val prof = rememberAsync(vm) { vm.repo.ownProfile() }
  val snack = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  var name by remember { mutableStateOf<String?>(null) }
  var bio by remember { mutableStateOf<String?>(null) }
  var status by remember { mutableStateOf<String?>(null) }
  var tag by remember { mutableStateOf<String?>(null) }
  var accent by remember { mutableStateOf<String?>(null) }
  var busy by remember { mutableStateOf(false) }
  val j = prof.data
  val pickAvatar = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) {
      val r = readPickedImage(ctx, uri, 6_000_000)
      if (r == null) scope.launch { snack.showSnackbar("Too big. Use a file under 6 MB.") }
      else { busy = true; guarded(scope, snack) { try { vm.repo.uploadAvatar(r.first, r.second); vm.loadMe(); prof.reload() } finally { busy = false } } }
    }
  }
  val pickBanner = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) {
      val r = readPickedImage(ctx, uri, 6_000_000)
      if (r == null) scope.launch { snack.showSnackbar("Too big. Use a file under 6 MB.") }
      else { busy = true; guarded(scope, snack) { try { vm.repo.uploadBanner(r.first, r.second); prof.reload() } finally { busy = false } } }
    }
  }
  val pickPlate = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) {
      val r = readPickedImage(ctx, uri, 6_000_000)
      if (r == null) scope.launch { snack.showSnackbar("Too big. Use a file under 6 MB.") }
      else { busy = true; guarded(scope, snack) { try { vm.repo.uploadNameplate(r.first, r.second); prof.reload() } finally { busy = false } } }
    }
  }
  Scaffold(topBar = { GfTopBar("Edit profile", onBack = { nav.pop() }) }, snackbarHost = { SnackbarHost(snack) }) { pad ->
    if (j == null) { Box(Modifier.padding(pad)) { if (prof.error != null) ErrorState(prof.error!!) { prof.reload() } else Loading() }; return@Scaffold }
    val curName = name ?: j.str("full_name") ?: ""
    val curBio = bio ?: j.str("bio") ?: ""
    val curStatus = status ?: j.str("status_text") ?: ""
    val curTag = tag ?: j.str("tag") ?: ""
    val curAccent = accent ?: j.str("accent")
    Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Avatar(j.str("avatar"), curName.ifEmpty { "?" }, 80.dp); Spacer(Modifier.width(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          FilledTonalButton(onClick = { pickAvatar.launch("image/*") }, enabled = !busy) { Icon(Icons.Filled.PhotoCamera, null); Spacer(Modifier.width(8.dp)); Text("Photo or GIF") }
          Text("GIFs stay animated for everyone. Max 6 MB.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      OutlinedButton(onClick = { pickBanner.launch("image/*") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Filled.Image, null); Spacer(Modifier.width(8.dp)); Text(if (j.str("banner") == null) "Add banner" else "Change banner") }
      SectionTitle("Nameplate")
      Nameplate(j.str("nameplate"), Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
          Avatar(j.str("avatar"), curName.ifEmpty { "?" }, 40.dp); Spacer(Modifier.width(10.dp))
          Text(curName.ifEmpty { "Your name" }, style = MaterialTheme.typography.titleMedium, color = if (j.str("nameplate") != null) androidx.compose.ui.graphics.Color.White else MaterialTheme.colorScheme.onSurface)
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { pickPlate.launch("image/*") }, enabled = !busy) { Icon(Icons.Filled.Image, null); Spacer(Modifier.width(8.dp)); Text(if (j.str("nameplate") == null) "Upload nameplate" else "Change nameplate") }
        if (j.str("nameplate") != null) TextButton(onClick = { busy = true; guarded(scope, snack) { try { vm.repo.removeNameplate(); prof.reload() } finally { busy = false } } }, enabled = !busy) { Text("Remove") }
      }
      Text("Shown behind your name in group member lists and on your profile. A wide image works best. Max 6 MB.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      OutlinedTextField(curName, { name = it.take(40) }, label = { Text("Display name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
      OutlinedTextField(curStatus, { status = it.take(60) }, label = { Text("Status") }, singleLine = true, modifier = Modifier.fillMaxWidth())
      OutlinedTextField(curTag, { tag = it.take(20) }, label = { Text("Tag (e.g. IGL, Sniper)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
      OutlinedTextField(curBio, { bio = it.take(190) }, label = { Text("Bio") }, supportingText = { Text("${curBio.length}/190") }, minLines = 3, modifier = Modifier.fillMaxWidth())
      SectionTitle("Profile colour")
      FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf("#FF4655", "#FF8A3D", "#F4C430", "#3DDC84", "#2EC4B6", "#3D8BFF", "#7C5CFF", "#E040FB", "#9E9E9E").forEach { hex ->
          val c = Color(android.graphics.Color.parseColor(hex)); val on = curAccent.equals(hex, true)
          Box(Modifier.size(44.dp).clip(CircleShape).background(c).clickable { accent = hex }.then(if (on) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier), contentAlignment = Alignment.Center) { if (on) Icon(Icons.Filled.Check, null, tint = Color.White) }
        }
      }
      Button(
        onClick = {
          busy = true
          guarded(scope, snack) {
            try {
              vm.repo.updateProfile(JSONObject().put("full_name", curName).put("bio", curBio).put("status_text", curStatus).put("tag", curTag).apply { curAccent?.let { put("accent", it) } })
              vm.loadMe(); nav.pop()
            } finally { busy = false }
          }
        }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(56.dp),
      ) { if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = LocalContentColor.current) else Text("Save") }
    }
  }
}

@Composable
fun ChangeUsernameScreen(vm: AppViewModel, nav: Navigator) {
  var name by rememberSaveable { mutableStateOf(vm.me?.username ?: "") }
  val valid = Regex("^[A-Za-z0-9_.]{3,20}$").matches(name)
  Scaffold(topBar = { GfTopBar("Change username", onBack = { nav.pop() }) }) { pad ->
    Column(Modifier.padding(pad).fillMaxSize().imePadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
      OutlinedTextField(name, { name = it.take(20); vm.clearError() }, label = { Text("Username") }, prefix = { Text("@") }, singleLine = true, isError = name.isNotEmpty() && !valid, supportingText = { Text("3-20 letters, numbers, dot or underscore") }, modifier = Modifier.fillMaxWidth())
      vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
      Button(onClick = { vm.action(done = { vm.loadMe(); nav.pop() }) { vm.repo.setUsername(name) } }, enabled = valid && !vm.busy && name != vm.me?.username, modifier = Modifier.fillMaxWidth().height(56.dp)) {
        if (vm.busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = LocalContentColor.current) else Text("Save")
      }
    }
  }
}

@Composable
fun ChangePasswordScreen(vm: AppViewModel, nav: Navigator) {
  var cur by rememberSaveable { mutableStateOf("") }
  var p1 by rememberSaveable { mutableStateOf("") }
  var p2 by rememberSaveable { mutableStateOf("") }
  var show by rememberSaveable { mutableStateOf(false) }
  val ok = cur.isNotEmpty() && p1.length >= 8 && p1 == p2
  val vt = if (show) VisualTransformation.None else PasswordVisualTransformation()
  val toggle: @Composable () -> Unit = { IconButton(onClick = { show = !show }) { Icon(if (show) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (show) "Hide" else "Show") } }
  Scaffold(topBar = { GfTopBar("Change password", onBack = { nav.pop() }) }) { pad ->
    Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
      OutlinedTextField(cur, { cur = it; vm.clearError() }, label = { Text("Current password") }, singleLine = true, visualTransformation = vt, trailingIcon = toggle, modifier = Modifier.fillMaxWidth())
      OutlinedTextField(p1, { p1 = it; vm.clearError() }, label = { Text("New password") }, supportingText = { Text("At least 8 characters") }, singleLine = true, visualTransformation = vt, modifier = Modifier.fillMaxWidth())
      OutlinedTextField(p2, { p2 = it; vm.clearError() }, label = { Text("Repeat new password") }, singleLine = true, visualTransformation = vt, isError = p2.isNotEmpty() && p1 != p2, modifier = Modifier.fillMaxWidth())
      vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
      Button(onClick = { vm.changePassword(cur, p1) { nav.pop() } }, enabled = ok && !vm.busy, modifier = Modifier.fillMaxWidth().height(56.dp)) {
        if (vm.busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = LocalContentColor.current) else Text("Update password")
      }
    }
  }
}

@Composable
fun AppearanceScreen(vm: AppViewModel, nav: Navigator) {
  Scaffold(topBar = { GfTopBar("Appearance", onBack = { nav.pop() }) }) { pad ->
    Column(Modifier.padding(pad).fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      ListItem(
        headlineContent = { Text("Wallpaper colours") },
        supportingContent = { Text(if (android.os.Build.VERSION.SDK_INT >= 31) "Material You colours follow your wallpaper." else "Needs Android 12 or newer. Team red is used on this phone.") },
        trailingContent = { Switch(vm.dynamicColor, { vm.setDynamic(it) }, enabled = android.os.Build.VERSION.SDK_INT >= 31) },
      )
      ListItem(
        headlineContent = { Text("Animated background") },
        supportingContent = { Text("Soft moving colour glow: mesh gradient, aurora waves, floating dust and a vignette. Turn off to save battery.") },
        trailingContent = { Switch(vm.ambient, { vm.setAmbientEnabled(it) }) },
      )
      Text("Light or dark follows your phone setting.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
    }
  }
}

@Composable
fun AboutScreen(nav: Navigator) {
  Scaffold(topBar = { GfTopBar("About", onBack = { nav.pop() }) }) { pad ->
    Column(Modifier.padding(pad).fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Surface(shape = RoundedCornerShape(32.dp), color = Color.White, shadowElevation = 2.dp) { Image(painterResource(com.gurkhafury.app.R.drawable.logo), "Gurkha Fury", Modifier.size(160.dp).padding(14.dp)) }
      Text("Gurkha Fury", style = MaterialTheme.typography.headlineSmall)
      Text("Version ${com.gurkhafury.app.BuildConfig.VERSION_NAME} (${com.gurkhafury.app.BuildConfig.VERSION_CODE})", color = MaterialTheme.colorScheme.onSurfaceVariant)
      Text("Native Android app. Kotlin + C++ core.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}
