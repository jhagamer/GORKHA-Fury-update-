package com.gurkhafury.app

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import java.io.File

/** Saves the last crash so it can be copied from the phone, without adb. */
object CrashLog {
  private fun file(c: Context) = File(c.filesDir, "crash.txt")

  fun install(c: Context) {
    val next = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { t, e ->
      runCatching { file(c).writeText("Android ${Build.VERSION.SDK_INT} ${Build.MODEL}\n${e.stackTraceToString().take(6000)}") }
      next?.uncaughtException(t, e)
    }
  }

  /** The saved Java crash, or else a new native crash reported by Android (11+). */
  fun read(c: Context): String? {
    file(c).takeIf { it.exists() }?.let { return it.readText() }
    if (Build.VERSION.SDK_INT < 30) return null
    val last = c.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 1).firstOrNull() ?: return null
    val seen = c.getSharedPreferences("crash", 0).getLong("seen", 0)
    if (last.reason != ApplicationExitInfo.REASON_CRASH_NATIVE || last.timestamp <= seen) return null
    return "Native crash, Android ${Build.VERSION.SDK_INT} ${Build.MODEL}\n${last.description}"
  }

  fun clear(c: Context) {
    file(c).delete()
    c.getSharedPreferences("crash", 0).edit().putLong("seen", System.currentTimeMillis()).apply()
  }

  @Composable
  fun Dialog() {
    val ctx = LocalContext.current
    var report by remember { mutableStateOf(read(ctx)) }
    val text = report ?: return
    fun close() { clear(ctx); report = null }
    AlertDialog(
      onDismissRequest = { close() },
      title = { androidx.compose.material3.Text("The app crashed last time") },
      text = { androidx.compose.material3.Text(text.take(600)) },
      confirmButton = { TextButton(onClick = { ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("crash", text)); close() }) { androidx.compose.material3.Text("Copy report") } },
      dismissButton = { TextButton(onClick = { close() }) { androidx.compose.material3.Text("Close") } },
    )
  }
}
