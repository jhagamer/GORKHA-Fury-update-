package com.gurkhafury.app.call

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.IBinder
import android.provider.Settings
import android.view.*
import android.widget.*
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.gurkhafury.app.MainActivity
import com.gurkhafury.app.R
import com.gurkhafury.app.data.*
import io.livekit.android.LiveKit
import io.livekit.android.RoomOptions
import io.livekit.android.audio.AudioSwitchHandler
import io.livekit.android.e2ee.BaseKeyProvider
import io.livekit.android.e2ee.E2EEOptions
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.room.Room
import io.livekit.android.room.participant.Participant
import io.livekit.android.room.track.RemoteAudioTrack
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** Someone in the call. [key] matches [CallUiState.activeSpeakers]; [avatar] is their profile picture path. */
data class CallPerson(val key: String, val name: String, val avatar: String?)

data class CallUiState(
  val roomId: String? = null, val title: String = "", val isConnected: Boolean = false,
  val isMuted: Boolean = false, val isDeafened: Boolean = false, val overlay: Boolean = false,
  val participants: List<CallPerson> = emptyList(), val activeSpeakers: Set<String> = emptySet(),
  val outputs: List<String> = emptyList(), val output: String = "", val error: String? = null,
) { val participantCount get() = participants.size }

/** Keeps the call alive behind games, and owns the floating bubble. */
class VoiceCallService : Service() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private var room: Room? = null
  private var box: LinearLayout? = null
  private var head: ImageView? = null
  private var menu: LinearLayout? = null
  private var openMenu = false
  private var onLeft = true
  private var bubbleLp: WindowManager.LayoutParams? = null

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      JOIN -> join(intent.getStringExtra("room") ?: return START_NOT_STICKY, intent.getStringExtra("title") ?: "Call")
      MUTE -> setMuted(!state.value.isMuted)
      DEAFEN -> toggleDeafen()
      OVERLAY -> if (box == null) showBubble() else hideBubble()
      OUTPUT -> selectOutput(intent.getStringExtra("device"))
      LEAVE -> leave()
    }
    return START_NOT_STICKY
  }

  private fun join(id: String, title: String) {
    if (room != null) return
    MutableState.value = CallUiState(roomId = id, title = title)
    getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("call", "Voice calls", NotificationManager.IMPORTANCE_LOW))
    ServiceCompat.startForeground(this, 7, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
    scope.launch {
      try {
        val rest = Rest(Api(SessionStore(applicationContext)))
        val j = rest.callFunction("generate-livekit-token", JSONObject().put("roomName", id))
        System.loadLibrary("lkjingle_peerconnection_so") // the key provider needs WebRTC loaded first
        val keys = BaseKeyProvider().apply { setSharedKey(j.getString("e2eeKey")) }
        val r = LiveKit.create(applicationContext, RoomOptions(e2eeOptions = E2EEOptions(keyProvider = keys)))
        room = r
        launch { r.events.collect { e -> if (e is RoomEvent.Disconnected) leave() else refresh() } }
        r.connect(j.getString("serverUrl"), j.getString("token"))
        r.localParticipant.setMicrophoneEnabled(true)
        MutableState.value = state.value.copy(isConnected = true); refresh(); refreshAudio()
        launch { runCatching { rest.rpc("call_join", JSONObject().put("p_chat", id)) } } // call log
        launch { while (isActive) { delay(1500); refreshAudio() } }
      } catch (e: CancellationException) { throw e }
      catch (e: Throwable) { MutableState.value = CallUiState(error = e.message ?: "Could not join the call"); stop() }
    }
  }

  private fun meta(p: Participant): Pair<String, String?> =
    runCatching { JSONObject(p.metadata ?: "{}").let { it.optString("id") to it.str("avatar") } }.getOrDefault("" to null)

  private fun refresh() {
    val r = room ?: return
    val others = r.remoteParticipants.values
    if (state.value.isDeafened) setRemoteVolume(0.0) // also covers people who join later
    fun person(p: Participant, label: String?): CallPerson { val (id, av) = meta(p); return CallPerson(id.ifEmpty { p.name ?: "Member" }, label ?: p.name ?: "Member", av) }
    MutableState.value = state.value.copy(
      participants = listOf(person(r.localParticipant, "You")) + others.map { person(it, null) },
      activeSpeakers = r.activeSpeakers.map { meta(it).first.ifEmpty { it.name ?: "Member" } }.toSet(),
    )
  }

  // ---------- speaker / earpiece / headset / bluetooth ----------
  private fun audio() = room?.audioHandler as? AudioSwitchHandler

  private fun refreshAudio() {
    val h = audio() ?: return
    val names = h.availableAudioDevices.map { it.name }
    val cur = h.selectedAudioDevice?.name.orEmpty()
    if (names != state.value.outputs || cur != state.value.output) { MutableState.value = state.value.copy(outputs = names, output = cur); update() }
  }

  /** A device name picks that output; null moves to the next one (used by the bubble). */
  private fun selectOutput(name: String?) {
    val h = audio() ?: return
    val devs = h.availableAudioDevices
    if (devs.isEmpty()) return
    val d = if (name != null) devs.firstOrNull { it.name == name } else devs[(devs.indexOfFirst { it.name == h.selectedAudioDevice?.name } + 1) % devs.size]
    if (d != null) { h.selectDevice(d); refreshAudio() }
  }

  private fun setRemoteVolume(v: Double) {
    room?.remoteParticipants?.values?.forEach { p -> p.audioTrackPublications.forEach { (_, t) -> (t as? RemoteAudioTrack)?.setVolume(v) } }
  }

  private fun setMuted(muted: Boolean) {
    val r = room ?: return
    scope.launch { r.localParticipant.setMicrophoneEnabled(!muted); MutableState.value = state.value.copy(isMuted = muted); update() }
  }

  private fun toggleDeafen() {
    val on = !state.value.isDeafened
    MutableState.value = state.value.copy(isDeafened = on)
    setRemoteVolume(if (on) 0.0 else 1.0)
    setMuted(on)
  }

  private fun action(a: String) = PendingIntent.getService(this, a.hashCode(), Intent(this, VoiceCallService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)
  private fun openApp() = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

  private fun notification(): Notification = NotificationCompat.Builder(this, "call")
    .setSmallIcon(R.drawable.ic_call).setContentTitle(state.value.title).setContentText(if (state.value.isMuted) "Muted" else "In call")
    .setOngoing(true).setContentIntent(PendingIntent.getActivity(this, 0, openApp(), PendingIntent.FLAG_IMMUTABLE))
    .addAction(0, if (state.value.isMuted) "Unmute" else "Mute", action(MUTE)).addAction(0, "Leave", action(LEAVE)).build()

  private fun update() {
    getSystemService(NotificationManager::class.java).notify(7, notification())
    paintBubble()
  }

  // ---------- floating bubble: round call icon that expands into icon buttons ----------
  private fun ring() = when { state.value.isMuted || state.value.isDeafened -> 0xFFE5383B.toInt(); state.value.isConnected -> 0xFF2EB67D.toInt(); else -> 0xFF8A8FA3.toInt() }

  private fun paintBubble() {
    val h = head ?: return
    h.background = Overlay.circle(0xF2141A2C.toInt(), ring(), Overlay.dp(this, 3))
    val m = menu ?: return
    m.removeAllViews()
    val s = state.value
    val soft = 0x33FFFFFF
    m.addView(Overlay.iconButton(this, if (s.isMuted) R.drawable.ic_mic_off else R.drawable.ic_mic, if (s.isMuted) 0xFFE5383B.toInt() else soft, sizeDp = 42) { setMuted(!state.value.isMuted) })
    m.addView(Overlay.iconButton(this, R.drawable.ic_headset, if (s.isDeafened) 0xFFE5383B.toInt() else soft, sizeDp = 42) { toggleDeafen() })
    if (s.outputs.size > 1) m.addView(Overlay.iconButton(this, R.drawable.ic_volume_up, if (s.output.contains("Speaker", true)) 0xFF3D8BFF.toInt() else soft, sizeDp = 42) { selectOutput(null) })
    m.addView(Overlay.iconButton(this, R.drawable.ic_open_app, soft, sizeDp = 42) { startActivity(openApp()) })
    m.addView(Overlay.iconButton(this, R.drawable.ic_call_end, 0xFFE5383B.toInt(), sizeDp = 42) { leave() })
  }

  private fun arrange() {
    val b = box ?: return; val m = menu ?: return; val h = head ?: return
    b.removeAllViews()
    val size = Overlay.dp(this, 54)
    m.visibility = if (openMenu) View.VISIBLE else View.GONE
    if (onLeft) { b.addView(h, size, size); b.addView(m) } else { b.addView(m); b.addView(h, size, size) }
  }

  private fun snap() {
    val b = box ?: return; val lp = bubbleLp ?: return
    val width = resources.displayMetrics.widthPixels
    lp.x = if (onLeft) 0 else width - b.width
    runCatching { getSystemService(WindowManager::class.java).updateViewLayout(b, lp) }
  }

  private fun showBubble() {
    if (!Settings.canDrawOverlays(this)) return
    val wm = getSystemService(WindowManager::class.java)
    val b = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    val hd = ImageView(this).apply { setImageResource(R.drawable.ic_call); setColorFilter(Color.WHITE); val p = Overlay.dp(this@VoiceCallService, 15); setPadding(p, p, p, p); elevation = Overlay.dp(this@VoiceCallService, 6).toFloat() }
    val mn = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = Overlay.card(this@VoiceCallService, radiusDp = 28); val p = Overlay.dp(this@VoiceCallService, 4); setPadding(p, p, p, p) }
    box = b; head = hd; menu = mn; openMenu = false; onLeft = true
    arrange(); paintBubble()
    val lp = WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; y = 300 }
    bubbleLp = lp
    var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
    hd.setOnTouchListener { _, e ->
      when (e.action) {
        MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = lp.x; oy = lp.y; moved = false }
        MotionEvent.ACTION_MOVE -> { if (kotlin.math.hypot(e.rawX - sx, e.rawY - sy) > 12) moved = true; lp.x = ox + (e.rawX - sx).toInt(); lp.y = oy + (e.rawY - sy).toInt(); wm.updateViewLayout(b, lp) }
        MotionEvent.ACTION_UP -> {
          val width = resources.displayMetrics.widthPixels
          onLeft = e.rawX < width / 2
          if (!moved) { openMenu = !openMenu; arrange(); paintBubble() }
          b.post { snap() }
        }
      }
      true
    }
    wm.addView(b, lp)
    MutableState.value = state.value.copy(overlay = true)
  }

  private fun hideBubble() {
    box?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }
    box = null; head = null; menu = null
    MutableState.value = state.value.copy(overlay = false)
  }

  private fun leave() {
    val id = state.value.roomId
    if (id != null) CoroutineScope(Dispatchers.IO).launch { runCatching { Rest(Api(SessionStore(applicationContext))).rpc("call_leave", JSONObject().put("p_chat", id)) } }
    MutableState.value = CallUiState(); stop()
  }
  private fun stop() { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE); stopSelf() }

  override fun onDestroy() {
    scope.cancel(); hideBubble(); room?.disconnect(); room?.release(); room = null
    super.onDestroy()
  }

  companion object {
    const val JOIN = "join"; const val MUTE = "mute"; const val DEAFEN = "deafen"; const val OVERLAY = "overlay"; const val LEAVE = "leave"; const val OUTPUT = "output"
    private val MutableState = MutableStateFlow(CallUiState())
    val state = MutableState.asStateFlow()
    fun send(ctx: Context, action: String, room: String? = null, title: String? = null, device: String? = null) {
      val i = Intent(ctx, VoiceCallService::class.java).setAction(action).putExtra("room", room).putExtra("title", title).putExtra("device", device)
      if (action == JOIN) ctx.startForegroundService(i) else ctx.startService(i)
    }
  }
}
