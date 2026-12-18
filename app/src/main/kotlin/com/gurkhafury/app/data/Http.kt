package com.gurkhafury.app.data

import com.gurkhafury.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class ApiError(val code: Int, message: String) : Exception(message)

object Http {
  private val client = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
  private val json = "application/json; charset=utf-8".toMediaType()

  /** Returns the response body; throws [ApiError] with a readable message on failure. */
  suspend fun request(method: String, url: String, body: JSONObject? = null, token: String? = null, headers: Map<String, String> = emptyMap()): String =
    withContext(Dispatchers.IO) {
      val rb = when { body != null -> body.toString().toRequestBody(json); method == "GET" || method == "DELETE" -> null; else -> "".toRequestBody(json) }
      val req = Request.Builder().url(url).method(method, rb)
        .header("apikey", BuildConfig.SUPABASE_ANON_KEY)
        .header("Authorization", "Bearer " + (token ?: BuildConfig.SUPABASE_ANON_KEY))
        .apply { headers.forEach { (k, v) -> header(k, v) } }
        .build()
      try {
        client.newCall(req).execute().use { r ->
          val text = r.body?.string().orEmpty()
          if (!r.isSuccessful) throw ApiError(r.code, readable(text, r.code))
          text
        }
      } catch (e: IOException) {
        throw ApiError(0, "No connection. Check your internet and try again.")
      }
    }

  /** Raw bytes upload (Supabase Storage). */
  suspend fun upload(url: String, bytes: ByteArray, mime: String, token: String?): String = withContext(Dispatchers.IO) {
    val req = Request.Builder().url(url).post(bytes.toRequestBody(mime.toMediaType()))
      .header("apikey", BuildConfig.SUPABASE_ANON_KEY).header("Authorization", "Bearer " + (token ?: BuildConfig.SUPABASE_ANON_KEY)).build()
    try {
      client.newCall(req).execute().use { r ->
        val text = r.body?.string().orEmpty()
        if (!r.isSuccessful) throw ApiError(r.code, readable(text, r.code))
        text
      }
    } catch (e: IOException) { throw ApiError(0, "No connection. Check your internet and try again.") }
  }

  fun newSocket(url: String, listener: okhttp3.WebSocketListener): okhttp3.WebSocket = client.newWebSocket(Request.Builder().url(url).build(), listener)

  private fun readable(text: String, code: Int): String = try {
    val j = JSONObject(text)
    j.optString("error").ifEmpty { j.optString("message") }.ifEmpty { j.optString("msg") }.ifEmpty { "Something went wrong ($code)" }
  } catch (_: Exception) { "Something went wrong ($code)" }
}
