package com.gurkhafury.app.ui.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.gurkhafury.app.AppViewModel
import com.gurkhafury.app.R
import com.gurkhafury.app.ui.Navigator
import com.gurkhafury.app.ui.Screen

@Composable
private fun AuthScaffold(title: String, subtitle: String, onBack: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) {
  Scaffold(containerColor = MaterialTheme.colorScheme.surface) { pad ->
    Column(
      Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
      }
      Surface(shape = RoundedCornerShape(32.dp), color = Color.White, tonalElevation = 0.dp, shadowElevation = 2.dp) {
        Image(painterResource(R.drawable.logo), contentDescription = "Gurkha Fury", modifier = Modifier.size(168.dp).padding(14.dp))
      }
      Spacer(Modifier.height(24.dp))
      Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
      Spacer(Modifier.height(8.dp))
      Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
      Spacer(Modifier.height(28.dp))
      content()
      Spacer(Modifier.height(32.dp))
    }
  }
}

@Composable
private fun ErrorLine(error: String?) {
  AnimatedVisibility(visible = error != null) {
    Text(error.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp).fillMaxWidth())
  }
}

@Composable
private fun PrimaryButton(text: String, busy: Boolean, enabled: Boolean, onClick: () -> Unit) {
  Button(onClick = onClick, enabled = enabled && !busy, modifier = Modifier.fillMaxWidth().height(56.dp)) {
    if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = LocalContentColor.current)
    else Text(text, style = MaterialTheme.typography.labelLarge)
  }
}

@Composable
private fun PasswordField(value: String, onChange: (String) -> Unit, label: String, imeAction: ImeAction, onDone: () -> Unit, modifier: Modifier = Modifier) {
  var show by rememberSaveable { mutableStateOf(false) }
  OutlinedTextField(
    value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true, modifier = modifier.fillMaxWidth(),
    visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = imeAction),
    keyboardActions = KeyboardActions(onDone = { onDone() }, onNext = { onDone() }),
    trailingIcon = { IconButton(onClick = { show = !show }) { Icon(if (show) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, contentDescription = if (show) "Hide password" else "Show password") } },
  )
}

@Composable
fun EmailScreen(vm: AppViewModel, nav: Navigator) {
  var email by rememberSaveable { mutableStateOf("") }
  val valid = email.trim().contains('@') && email.trim().length > 5
  val go = {
    if (valid) vm.checkEmail(email) { next -> if (next == "code") nav.push(Screen.Code(email.trim().lowercase())) else nav.push(Screen.Password(email.trim().lowercase())) }
  }
  AuthScaffold("Welcome back", "Sign in with the email your admin added.", onBack = null) {
    OutlinedTextField(
      value = email, onValueChange = { email = it; vm.clearError() }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { go() }),
    )
    ErrorLine(vm.error)
    Spacer(Modifier.height(20.dp))
    PrimaryButton("Continue", vm.busy, valid) { go() }
  }
}

@Composable
fun CodeScreen(vm: AppViewModel, nav: Navigator, email: String) {
  var code by rememberSaveable { mutableStateOf("") }
  val focus = remember { FocusRequester() }
  androidx.compose.runtime.LaunchedEffect(Unit) { focus.requestFocus() }
  val go = { if (code.length == 6) nav.push(Screen.NewPassword(email, code)) }
  AuthScaffold("Enter your code", "Your admin has a 6-digit code for $email.", onBack = { nav.pop() }) {
    OutlinedTextField(
      value = code, onValueChange = { v -> code = v.filter { it.isDigit() }.take(6) }, label = { Text("6-digit code") }, singleLine = true,
      modifier = Modifier.fillMaxWidth().focusRequester(focus), textStyle = MaterialTheme.typography.headlineSmall.copy(textAlign = TextAlign.Center, letterSpacing = 6.sp),
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { go() }),
    )
    Spacer(Modifier.height(20.dp))
    PrimaryButton("Continue", false, code.length == 6) { go() }
  }
}

@Composable
fun NewPasswordScreen(vm: AppViewModel, nav: Navigator, email: String, code: String) {
  var p1 by rememberSaveable { mutableStateOf("") }
  var p2 by rememberSaveable { mutableStateOf("") }
  val ok = p1.length >= 8 && p1 == p2
  val go = { if (ok) vm.activate(email, code, p1) }
  AuthScaffold("Create a password", "At least 8 characters. You will use it every time you sign in.", onBack = { nav.pop() }) {
    PasswordField(p1, { p1 = it; vm.clearError() }, "New password", ImeAction.Next, onDone = {})
    Spacer(Modifier.height(12.dp))
    PasswordField(p2, { p2 = it; vm.clearError() }, "Repeat password", ImeAction.Go, onDone = go)
    if (p2.isNotEmpty() && p1 != p2) Text("Passwords do not match", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp).fillMaxWidth())
    ErrorLine(vm.error)
    Spacer(Modifier.height(20.dp))
    PrimaryButton("Save and sign in", vm.busy, ok) { go() }
  }
}

@Composable
fun PasswordScreen(vm: AppViewModel, nav: Navigator, email: String) {
  var pw by rememberSaveable { mutableStateOf("") }
  val go = { if (pw.isNotEmpty()) vm.login(email, pw) }
  AuthScaffold("Enter your password", email, onBack = { nav.pop() }) {
    PasswordField(pw, { pw = it; vm.clearError() }, "Password", ImeAction.Go, onDone = go)
    ErrorLine(vm.error)
    Spacer(Modifier.height(12.dp))
    Text("Forgot it? Ask your admin to reset it.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    Spacer(Modifier.height(20.dp))
    PrimaryButton("Sign in", vm.busy, pw.isNotEmpty()) { go() }
  }
}
