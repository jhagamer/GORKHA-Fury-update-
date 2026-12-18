package com.gurkhafury.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.OffsetDateTime

fun JSONObject.str(k: String): String? = if (isNull(k)) null else optString(k).ifEmpty { null }
fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
fun JSONArray.strings(): List<String> = (0 until length()).mapNotNull { if (isNull(it)) null else optString(it) }
fun isoMs(s: String?): Long = try { if (s == null) 0L else OffsetDateTime.parse(s).toInstant().toEpochMilli() } catch (_: Exception) { 0L }
fun <T> List<T>.toJsonArray(): JSONArray = JSONArray().also { a -> forEach { a.put(it) } }

data class Person(val id: String, val username: String?, val fullName: String?, val avatar: String?, val role: String? = null, val nameplate: String? = null) {
  val name get() = fullName?.takeIf { it.isNotBlank() } ?: username ?: "Member"
}

fun JSONObject.toPerson() = Person(getString("id"), str("username"), str("full_name"), str("avatar"), str("role"), str("nameplate"))

data class ChatRow(
  val id: String, val isGroup: Boolean, val title: String, val game: String?, val photo: String?, val members: List<Person>,
  val lastText: String?, val lastAt: Long, val unread: Int, val otherId: String?,
)

data class Msg(
  val id: Long, val chatId: String, val senderId: String?, val body: String?, val kind: String, val filePath: String?,
  val replyTo: Long?, val deleted: Boolean, val edited: Boolean, val at: Long,
)

/** What the sender sees for a message in a DM: 0 sent, 1 delivered, 2 read. */
data class Ticks(val delivered: Boolean, val read: Boolean)

fun JSONObject.toMsg() = Msg(
  getLong("id"), getString("chat_id"), str("sender_id"), str("body"), optString("kind", "text"), str("file_path"),
  if (isNull("reply_to")) null else getLong("reply_to"), !isNull("deleted_at"), !isNull("edited_at"), isoMs(str("created_at")),
)

data class NewsItem(val id: Long, val title: String, val body: String, val authorId: String?, val at: Long, val everyone: Boolean, val roles: List<String>)

fun JSONObject.toNews() = NewsItem(getLong("id"), optString("title"), optString("body"), str("author_id"), isoMs(str("created_at")), optBoolean("everyone"), optJSONArray("roles")?.strings() ?: emptyList())

data class AgentThread(val id: String, val title: String, val updatedAt: Long, val pinned: Boolean)

data class AgentMsg(val id: Long, val role: String, val content: String, val parts: List<JSONObject>, val at: Long)
