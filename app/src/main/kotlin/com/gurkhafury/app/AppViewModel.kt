package com.gurkhafury.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gurkhafury.app.data.Api
import com.gurkhafury.app.data.ApiError
import com.gurkhafury.app.data.Me
import com.gurkhafury.app.data.Realtime
import com.gurkhafury.app.data.Repo
import com.gurkhafury.app.data.Rest
import com.gurkhafury.app.data.SessionStore
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

class AppViewModel(app: Application) : AndroidViewModel(app) {
  private val session = SessionStore(app)
  private val prefs = app.getSharedPreferences("prefs", android.content.Context.MODE_PRIVATE)
  val api = Api(session)
  val repo = Repo(Rest(api)) { me }

  var signedIn by mutableStateOf(session.hasSession()); private set
  var me by mutableStateOf<Me?>(null); private set
  var busy by mutableStateOf(false); private set
  var error by mutableStateOf<String?>(null); private set
  var dynamicColor by mutableStateOf(prefs.getBoolean("dynamic", true)); private set
  var ambient by mutableStateOf(prefs.getBoolean("ambient", true)); private set

  /** Emits the name of a table whenever Realtime reports a change; screens re-query the ones they show. */
  val changes = MutableSharedFlow<String>(extraBufferCapacity = 64)
  private val realtime = Realtime(api, viewModelScope, listOf(
    "messages", "chats", "chat_members", "message_receipts", "message_pins", "message_reactions", "news", "scrims", "scrim_players",
    "lineups", "members", "match_stats", "pentagon_scores", "training", "agent_messages",
  )) { changes.tryEmit(it) }

  fun clearError() { error = null }
  fun setAmbientEnabled(on: Boolean) { ambient = on; prefs.edit().putBoolean("ambient", on).apply() }
  fun setDynamic(on: Boolean) { dynamicColor = on; prefs.edit().putBoolean("dynamic", on).apply() }

  private fun launchBusy(block: suspend () -> Unit) {
    if (busy) return
    busy = true; error = null
    viewModelScope.launch {
      try { block() } catch (e: ApiError) { error = e.message } catch (e: Exception) { error = "Something went wrong. Try again." } finally { busy = false }
    }
  }

  fun checkEmail(email: String, next: (String) -> Unit) = launchBusy { next(api.status(email.trim().lowercase())) }
  fun activate(email: String, code: String, password: String) = launchBusy { api.activate(email, code, password); signedIn = true }
  fun login(email: String, password: String) = launchBusy { api.login(email, password); signedIn = true }

  /** Runs [block] with the busy flag and error text, and calls [done] on success. For settings screens. */
  fun action(done: () -> Unit = {}, block: suspend () -> Unit) = launchBusy { block(); done() }

  fun changePassword(current: String, new: String, done: () -> Unit) = launchBusy { api.changePassword(current, new); done() }

  fun loadMe() {
    viewModelScope.launch {
      try {
        val m = api.me()
        if (m == null) signOut() else { me = m; realtime.start() }
      } catch (e: ApiError) { if (e.code == 401) signOut() else error = e.message } catch (_: Exception) { }
    }
  }

  fun signOut() { realtime.stop(); session.clear(); me = null; signedIn = false }
}
