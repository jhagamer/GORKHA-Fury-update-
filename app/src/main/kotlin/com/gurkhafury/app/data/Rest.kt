package com.gurkhafury.app.data

import com.gurkhafury.app.BuildConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/** PostgREST + Storage helper. Row-level security on the server decides what each role can read or write. */
class Rest(private val api: Api) {
  private val base = BuildConfig.SUPABASE_URL
  private val signed = ConcurrentHashMap<String, Pair<String, Long>>()

  suspend fun get(path: String): JSONArray = JSONArray(Http.request("GET", "$base/rest/v1/$path", token = api.token()))

  suspend fun insert(table: String, row: JSONObject): JSONObject? =
    JSONArray(Http.request("POST", "$base/rest/v1/$table", row, api.token(), mapOf("Prefer" to "return=representation"))).optJSONObject(0)

  suspend fun update(path: String, patch: JSONObject) { Http.request("PATCH", "$base/rest/v1/$path", patch, api.token(), mapOf("Prefer" to "return=minimal")) }

  suspend fun remove(path: String) { Http.request("DELETE", "$base/rest/v1/$path", null, api.token()) }

  /** Raw response text; a uuid result comes back as a quoted string. */
  suspend fun rpc(name: String, args: JSONObject = JSONObject()): String = Http.request("POST", "$base/rest/v1/rpc/$name", args, api.token())

  suspend fun rpcUuid(name: String, args: JSONObject): String = rpc(name, args).trim().trim('"')

  suspend fun upload(bucket: String, path: String, bytes: ByteArray, mime: String) { Http.upload("$base/storage/v1/object/$bucket/$path", bytes, mime, api.token()) }

  /** Private-bucket file URL, cached for 50 minutes. */
  suspend fun signedUrl(bucket: String, path: String): String {
    val key = "$bucket/$path"
    signed[key]?.let { if (System.currentTimeMillis() < it.second) return it.first }
    val j = JSONObject(Http.request("POST", "$base/storage/v1/object/sign/$bucket/$path", JSONObject().put("expiresIn", 3600), api.token()))
    val url = base + "/storage/v1" + j.getString("signedURL")
    signed[key] = url to System.currentTimeMillis() + 50 * 60_000
    return url
  }

  suspend fun callFunction(name: String, body: JSONObject): JSONObject = JSONObject(Http.request("POST", "$base/functions/v1/$name", body, api.token()))
}

fun avatarUrl(path: String?): String? = path?.takeIf { it.isNotBlank() }?.let { "${BuildConfig.SUPABASE_URL}/storage/v1/object/public/avatars/$it" }

/** Listens to Supabase Realtime (Phoenix websocket) and reports which table changed. Screens re-query on change. */
class Realtime(private val api: Api, private val scope: CoroutineScope, private val tables: List<String>, private val onChange: (String) -> Unit) {
  private var job: Job? = null

  fun start() {
    if (job?.isActive == true) return
    job = scope.launch {
      var wait = 1000L
      while (isActive) {
        val ok = try { session() } catch (_: Exception) { false }
        wait = if (ok) 1000L else (wait * 2).coerceAtMost(30_000L)
        delay(wait)
      }
    }
  }

  fun stop() { job?.cancel(); job = null }

  private suspend fun session(): Boolean {
    val token = api.token() ?: return false
    val done = CompletableDeferred<Boolean>()
    val url = BuildConfig.SUPABASE_URL.replaceFirst("https", "wss") + "/realtime/v1/websocket?apikey=${BuildConfig.SUPABASE_ANON_KEY}&vsn=1.0.0"
    var opened = false
    val socket = Http.newSocket(url, object : WebSocketListener() {
      override fun onOpen(webSocket: WebSocket, response: Response) {
        opened = true
        val changes = JSONArray().apply { tables.forEach { put(JSONObject().put("event", "*").put("schema", "public").put("table", it)) } }
        val payload = JSONObject().put("config", JSONObject().put("postgres_changes", changes)).put("access_token", token)
        webSocket.send(JSONObject().put("topic", "realtime:gf").put("event", "phx_join").put("payload", payload).put("ref", "1").put("join_ref", "1").toString())
      }
      override fun onMessage(webSocket: WebSocket, text: String) {
        try {
          val m = JSONObject(text)
          if (m.optString("event") == "postgres_changes") onChange(m.getJSONObject("payload").getJSONObject("data").getString("table"))
        } catch (_: Exception) { }
      }
      override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { done.complete(opened) }
      override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { done.complete(false) }
    })
    return try {
      coroutineScope {
        val hb = launch { var n = 2; while (true) { delay(25_000); socket.send("""{"topic":"phoenix","event":"heartbeat","payload":{},"ref":"${n++}"}""") } }
        // the access token in the join expires, so reconnect with a fresh one every 50 minutes
        val r = withTimeoutOrNull(50 * 60_000L) { done.await() }
        hb.cancel()
        r ?: true
      }
    } finally { socket.close(1000, null) }
  }
}
