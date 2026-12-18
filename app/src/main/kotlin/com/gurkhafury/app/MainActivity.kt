package com.gurkhafury.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gurkhafury.app.ui.AppRoot
import com.gurkhafury.app.ui.theme.GurkhaTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    installSplashScreen()
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    com.gurkhafury.app.push.Push.channels(this)
    if (android.os.Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
    if (savedInstanceState == null) takeCall(intent)
    setContent {
      val vm: AppViewModel = viewModel()
      GurkhaTheme(dynamic = vm.dynamicColor, ambient = vm.ambient) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) { if (vm.ambient) com.gurkhafury.app.ui.theme.AmbientBackground(); AppRoot(vm) }; CrashLog.Dialog(); val uid = vm.me?.id; androidx.compose.runtime.LaunchedEffect(uid) { if (uid != null) com.gurkhafury.app.push.Push.register(applicationContext) }; com.gurkhafury.app.ui.team.FreeHoursGate(vm) }
    }
  }

  override fun onNewIntent(intent: android.content.Intent) { super.onNewIntent(intent); takeCall(intent) }

  private fun takeCall(i: android.content.Intent) {
    i.getStringExtra("open_chat")?.let { id ->
      com.gurkhafury.app.push.PendingChat.room = com.gurkhafury.app.ui.Screen.Room(id, i.getStringExtra("open_title") ?: "Chat", i.getBooleanExtra("open_group", false), i.getStringExtra("open_other")?.ifEmpty { null })
      com.gurkhafury.app.push.ChatNotifier.clear(this, id); i.removeExtra("open_chat")
    }
    val chat = i.getStringExtra("call_chat") ?: return
    com.gurkhafury.app.push.IncomingCall.stop(this)
    com.gurkhafury.app.push.PendingCall.call = chat to (i.getStringExtra("call_title") ?: "Call")
    i.removeExtra("call_chat")
  }
}
