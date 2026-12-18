package com.gurkhafury.app.push

import android.app.*
import android.content.*
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.app.RemoteInput
import com.gurkhafury.app.call.Overlay
import android.graphics.Color as AColor
import android.widget.ImageView
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.runtime.*
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.gurkhafury.app.MainActivity
import com.gurkhafury.app.R
import com.gurkhafury.app.data.*
import kotlinx.coroutines.*
import org.json.JSONObject

/** A call the user answered; AppRoot opens it and CallScreen joins. */
object PendingCall { var call by mutableStateOf<Pair<String, String>?>(null) }

/** A chat opened from a notification; AppRoot navigates to it. */
object PendingChat { var room by mutableStateOf<com.gurkhafury.app.ui.Screen.Room?>(null) }

/** Chat notifications with an inline Reply box. Built here (data-only pushes) so they can carry actions. */
object ChatNotifier {
  const val KEY = "reply_text"
  private val history = java.util.concurrent.ConcurrentHashMap<String, MutableList<String>>()
  private fun id(chat: String) = chat.hashCode()

  fun show(c: Context, chat: String, title: String, body: String, group: Boolean, other: String, quiet: Boolean) {
    Push.channels(c)
    val lines = history.getOrPut(chat) { mutableListOf() }.also { it.add(body); while (it.size > 6) it.removeAt(0) }
    val open = PendingIntent.getActivity(c, id(chat), Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
      .putExtra("open_chat", chat).putExtra("open_title", title).putExtra("open_group", group).putExtra("open_other", other), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val replyIntent = Intent(c, ReplyReceiver::class.java).putExtra("chat", chat).putExtra("title", title)
    val reply = NotificationCompat.Action.Builder(R.drawable.ic_stat, "Reply", PendingIntent.getBroadcast(c, id(chat), replyIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE))
      .addRemoteInput(RemoteInput.Builder(KEY).setLabel("Message").build()).setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY).setShowsUserInterface(false).build()
    val read = NotificationCompat.Action.Builder(R.drawable.ic_stat, "Mark as read",
      PendingIntent.getBroadcast(c, id(chat) + 1, Intent(c, ReplyReceiver::class.java).setAction("read").putExtra("chat", chat), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
      .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ).setShowsUserInterface(false).build()
    val n = NotificationCompat.Builder(c, if (quiet) "quiet" else "alerts").setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(body)
      .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n"))).setCategory(NotificationCompat.CATEGORY_MESSAGE)
      .setAutoCancel(true).setOnlyAlertOnce(quiet).setContentIntent(open).addAction(reply).addAction(read).build()
    runCatching { c.getSystemService(NotificationManager::class.java).notify(chat, 1, n) }
  }

  fun clear(c: Context, chat: String) { history.remove(chat); runCatching { c.getSystemService(NotificationManager::class.java).cancel(chat, 1) } }

  fun failed(c: Context, chat: String, title: String) {
    val open = PendingIntent.getActivity(c, id(chat), Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("open_chat", chat).putExtra("open_title", title), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val n = NotificationCompat.Builder(c, "alerts").setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText("Reply not sent. Tap to open the chat.").setAutoCancel(true).setContentIntent(open).build()
    runCatching { c.getSystemService(NotificationManager::class.java).notify(chat, 1, n) }
  }
}

/** Handles the Reply box and "Mark as read" button on chat notifications. */
class ReplyReceiver : BroadcastReceiver() {
  override fun onReceive(c: Context, i: Intent) {
    val chat = i.getStringExtra("chat") ?: return
    val text = RemoteInput.getResultsFromIntent(i)?.getCharSequence(ChatNotifier.KEY)?.toString()?.trim()
    val title = i.getStringExtra("title") ?: "Chat"
    val app = c.applicationContext
    val pending = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
      try {
        val api = Api(SessionStore(app))
        val me = api.me() ?: throw IllegalStateException("signed out")
        val repo = Repo(Rest(api)) { me }
        if (!text.isNullOrEmpty()) repo.send(chat, text)
        repo.markRead(chat)
        ChatNotifier.clear(app, chat)
      } catch (_: Exception) { if (!text.isNullOrEmpty()) ChatNotifier.failed(app, chat, title) }
      finally { pending.finish() }
    }
  }
}

object Push {
  fun channels(c: Context) {
    val nm = c.getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel("alerts", "Messages, news and scrims", NotificationManager.IMPORTANCE_HIGH))
    nm.createNotificationChannel(NotificationChannel("quiet", "Quiet messages", NotificationManager.IMPORTANCE_LOW))
    nm.createNotificationChannel(NotificationChannel("ring", "Incoming calls", NotificationManager.IMPORTANCE_HIGH).apply {
      setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build())
    })
  }

  private fun save(c: Context, token: String) {
    CoroutineScope(Dispatchers.IO).launch {
      runCatching { Rest(Api(SessionStore(c.applicationContext))).rpc("save_token", JSONObject().put("p_token", token)) }
    }
  }

  /** Does nothing when the build has no matching google-services.json. */
  fun register(c: Context) { runCatching { FirebaseMessaging.getInstance().token.addOnSuccessListener { save(c, it) } } }
  fun onToken(c: Context, token: String) = save(c, token)
}

object IncomingCall {
  private const val ID = 9
  private var overlay: View? = null
  private val handler = Handler(Looper.getMainLooper())

  fun answerIntent(c: Context, chat: String, title: String): Intent = Intent(c, MainActivity::class.java)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("call_chat", chat).putExtra("call_title", title)

  fun ring(c: Context, chat: String, title: String, from: String) {
    Push.channels(c)
    val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    val answer = PendingIntent.getActivity(c, 1, answerIntent(c, chat, title), flags)
    val decline = PendingIntent.getBroadcast(c, 2, Intent(c, DeclineReceiver::class.java), flags)
    val n = NotificationCompat.Builder(c, "ring").setSmallIcon(R.mipmap.ic_launcher_monochrome)
      .setContentTitle(title).setContentText("$from is calling").setCategory(Notification.CATEGORY_CALL)
      .setPriority(NotificationCompat.PRIORITY_MAX).setTimeoutAfter(45_000).setContentIntent(answer)
      .addAction(0, "Answer", answer).addAction(0, "Hang up", decline).build()
    n.flags = n.flags or Notification.FLAG_INSISTENT
    runCatching { c.getSystemService(NotificationManager::class.java).notify(ID, n) }
    handler.post { showBubble(c.applicationContext, chat, title, from) }
    handler.postDelayed({ stop(c.applicationContext) }, 45_000)
  }

  /** Incoming-call card drawn over games (needs "display over other apps"): caller text and two round icon buttons. */
  private fun showBubble(c: Context, chat: String, title: String, from: String) {
    if (!Settings.canDrawOverlays(c) || overlay != null) return
    val box = LinearLayout(c).apply {
      orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
      val p = Overlay.dp(c, 14); setPadding(Overlay.dp(c, 20), p, p, p); background = Overlay.card(c)
      elevation = Overlay.dp(c, 8).toFloat()
    }
    val texts = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, Overlay.dp(c, 14), 0) }
    texts.addView(TextView(c).apply { text = from; setTextColor(AColor.WHITE); textSize = 16f; typeface = android.graphics.Typeface.DEFAULT_BOLD; maxLines = 1 })
    texts.addView(TextView(c).apply { text = if (title != from) "Calling $title" else "Incoming voice call"; setTextColor(0xB3FFFFFF.toInt()); textSize = 12f; maxLines = 1 })
    box.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
    box.addView(Overlay.iconButton(c, R.drawable.ic_call_end, 0xFFE5383B.toInt(), sizeDp = 48) { stop(c) })
    box.addView(Overlay.iconButton(c, R.drawable.ic_call, 0xFF2EB67D.toInt(), sizeDp = 48) { stop(c); c.startActivity(answerIntent(c, chat, title)) })
    val lp = WindowManager.LayoutParams(Overlay.dp(c, 330), -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = Overlay.dp(c, 36) }
    runCatching { c.getSystemService(WindowManager::class.java).addView(box, lp); overlay = box }
  }

  fun stop(c: Context) {
    handler.removeCallbacksAndMessages(null)
    c.getSystemService(NotificationManager::class.java).cancel(ID)
    overlay?.let { v -> runCatching { c.getSystemService(WindowManager::class.java).removeView(v) } }
    overlay = null
  }
}

class DeclineReceiver : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = IncomingCall.stop(c) }

class PushService : FirebaseMessagingService() {
  override fun onNewToken(token: String) = Push.onToken(this, token)
  override fun onMessageReceived(m: RemoteMessage) {
    val d = m.data
    if (d["type"] == "chat") {
      ChatNotifier.show(this, d["chat"] ?: return, d["title"] ?: "New message", d["body"].orEmpty(), d["group"] == "1", d["sender"].orEmpty(), d["quiet"] == "1"); return
    }
    if (d["type"] == "call") { IncomingCall.ring(this, d["chat"] ?: return, d["title"] ?: "Call", d["caller"] ?: d["from"] ?: "Member"); return }
    // notification messages only arrive here while the app is open
    val n = m.notification ?: return
    Push.channels(this)
    runCatching {
      getSystemService(NotificationManager::class.java).notify(n.tag ?: m.messageId, 0,
        NotificationCompat.Builder(this, "alerts").setSmallIcon(R.mipmap.ic_launcher_monochrome).setContentTitle(n.title).setContentText(n.body).setAutoCancel(true)
          .setContentIntent(PendingIntent.getActivity(this, 3, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build())
    }
  }
}
