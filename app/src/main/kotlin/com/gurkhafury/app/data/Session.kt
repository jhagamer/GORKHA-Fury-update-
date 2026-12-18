package com.gurkhafury.app.data

import android.content.Context
import org.json.JSONObject

/** Tokens live in app-private storage (backup is disabled in the manifest). */
class SessionStore(context: Context) {
  private val p = context.getSharedPreferences("session", Context.MODE_PRIVATE)

  val userId: String? get() = p.getString("uid", null)
  val refreshToken: String? get() = p.getString("refresh", null)
  val accessToken: String? get() = p.getString("access", null)
  val expiresAtSec: Long get() = p.getLong("exp", 0)
  fun hasSession() = !refreshToken.isNullOrEmpty()

  /** Accepts a Supabase session object ({access_token, refresh_token, expires_at, user:{id}}). */
  fun save(s: JSONObject) {
    val exp = if (s.has("expires_at")) s.getLong("expires_at") else System.currentTimeMillis() / 1000 + s.optLong("expires_in", 3600)
    p.edit().putString("access", s.getString("access_token")).putString("refresh", s.getString("refresh_token")).putLong("exp", exp)
      .apply { s.optJSONObject("user")?.optString("id")?.takeIf { it.isNotEmpty() }?.let { putString("uid", it) } }.apply()
  }

  fun clear() = p.edit().clear().apply()
}
