package com.gurkhafury.app.data

import com.gurkhafury.app.BuildConfig
import org.json.JSONArray
import org.json.JSONObject

data class Me(val id: String, val role: String, val username: String?, val fullName: String?, val avatar: String?, val uid: String) {
  val displayName get() = fullName?.takeIf { it.isNotBlank() } ?: username ?: "player"
  val isStaff get() = role in setOf("admin", "manager", "coach", "partner")
  val canAgent get() = role in setOf("admin", "manager", "coach")
  val canHub get() = role in setOf("admin", "manager", "coach")
}

class Api(private val session: SessionStore) {
  private val base = BuildConfig.SUPABASE_URL

  private suspend fun fn(name: String, body: JSONObject, token: String? = null) = JSONObject(Http.request("POST", "$base/functions/v1/$name", body, token))

  /** "code" for a first login, "password" for an activated account. */
  suspend fun status(email: String): String = fn("auth", JSONObject().put("action", "status").put("email", email)).getString("next")

  suspend fun activate(email: String, code: String, password: String) {
    val j = fn("auth", JSONObject().put("action", "activate").put("email", email).put("code", code).put("password", password))
    session.save(j.getJSONObject("session"))
  }

  suspend fun login(email: String, password: String) {
    val j = fn("auth", JSONObject().put("action", "login").put("email", email).put("password", password))
    session.save(j.getJSONObject("session"))
  }

  suspend fun changePassword(current: String, new: String) {
    fn("auth", JSONObject().put("action", "change_password").put("password", current).put("newPassword", new), token())
  }

  /** A valid access token, refreshed when it expires within a minute. Null when signed out. */
  suspend fun token(): String? {
    val refresh = session.refreshToken ?: return null
    if (System.currentTimeMillis() / 1000 < session.expiresAtSec - 60) return session.accessToken
    val j = JSONObject(Http.request("POST", "$base/auth/v1/token?grant_type=refresh_token", JSONObject().put("refresh_token", refresh)))
    session.save(j)
    return session.accessToken
  }

  suspend fun me(): Me? {
    val t = token() ?: return null
    val uid = session.userId ?: return null
    val rows = JSONArray(Http.request("GET", "$base/rest/v1/members?select=id,role,username,full_name,avatar,uid&auth_id=eq.$uid&limit=1", token = t))
    val r = rows.optJSONObject(0) ?: return null
    return Me(r.getString("id"), r.getString("role"), r.optString("username").ifEmpty { null }, r.optString("full_name").ifEmpty { null }, r.optString("avatar").ifEmpty { null }, r.getString("uid"))
  }
}
