package com.gurkhafury.app.data

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject

data class RoomData(val msgs: List<Msg>, val ticks: Map<Long, Ticks>, val reactions: Map<Long, List<Pair<String, String>>>, val pins: Set<Long>, val stars: Set<Long>, val members: Map<String, Person>)

/** All server queries in one place. Each call is a small RLS-protected request. */
class Repo(val rest: Rest, val me: () -> Me?) {
  private fun meId() = me()?.id ?: throw ApiError(401, "Not signed in")

  // ---------- chat ----------
  suspend fun chats(): List<ChatRow> {
    val me = meId()
    val chats = rest.get("chats?select=id,name,is_group,game,photo,chat_members(member_id,members(id,username,full_name,avatar,role))").objects()
    val msgs = rest.get("messages?select=id,chat_id,sender_id,body,kind,created_at,deleted_at&order=created_at.desc&limit=300").objects()
    val read = rest.get("message_receipts?select=message_id&member_id=eq.$me&read_at=not.is.null&limit=2000").objects().map { it.getLong("message_id") }.toHashSet()
    // "Delete chat" hides it for me: only messages newer than the hide time count, so the chat stays gone until someone writes again
    val hides = rest.get("chat_hides?select=chat_id,hidden_at&member_id=eq.$me").objects().associate { it.getString("chat_id") to isoMs(it.str("hidden_at")) }
    val last = msgs.groupBy { it.getString("chat_id") }
    return chats.mapNotNull { c ->
      val id = c.getString("id")
      val list = last[id].orEmpty().filter { m -> val h = hides[id]; h == null || isoMs(m.str("created_at")) > h }
      if (id in hides && list.isEmpty()) return@mapNotNull null
      val members = (c.optJSONArray("chat_members")?.objects() ?: emptyList()).mapNotNull { it.optJSONObject("members")?.toPerson() }
      val isGroup = c.optBoolean("is_group")
      // admins can read every chat on the server; the list only shows DMs they are part of, and no empty one-person leftovers
      if (!isGroup && members.none { it.id == me }) return@mapNotNull null
      if (!isGroup && members.size < 2 && list.isEmpty()) return@mapNotNull null
      val other = members.firstOrNull { it.id != me }
      val newest = list.firstOrNull()
      val text = newest?.let { if (!it.isNull("deleted_at")) "Message deleted" else when (it.optString("kind")) { "image" -> "Photo"; "gif" -> "GIF"; "sticker" -> "Sticker"; else -> it.str("body") } }
      ChatRow(
        id, isGroup, if (isGroup) (c.str("name") ?: "Group") else (other?.name ?: "Chat"), c.str("game"), c.str("photo"), members,
        text, newest?.let { isoMs(it.str("created_at")) } ?: Long.MAX_VALUE,
        list.count { it.str("sender_id") != me && it.isNull("deleted_at") && it.getLong("id") !in read }, if (isGroup) null else other?.id,
      )
    }.sortedByDescending { it.lastAt }
  }

  suspend fun messages(chatId: String): List<Msg> {
    val hidden = rest.get("chat_hides?select=hidden_at&chat_id=eq.$chatId&member_id=eq.${meId()}").objects().firstOrNull()?.str("hidden_at")
    val after = hidden?.let { "&created_at=gt." + java.net.URLEncoder.encode(it, "UTF-8") }.orEmpty()
    return rest.get("messages?select=id,chat_id,sender_id,body,kind,file_path,reply_to,deleted_at,edited_at,created_at&chat_id=eq.$chatId$after&order=created_at.desc&limit=120").objects().map { it.toMsg() }.reversed()
  }

  suspend fun room(chatId: String): RoomData = coroutineScope {
    val me = meId()
    val msgsD = async { messages(chatId) }
    val pinsD = async { pins(chatId) }
    val starsD = async { stars() }
    val membersD = async { rest.get("chat_members?select=members(id,username,full_name,avatar,role)&chat_id=eq.$chatId").objects().mapNotNull { it.optJSONObject("members")?.toPerson() } }
    val msgs = msgsD.await()
    val mineIds = msgs.filter { it.senderId == me }.map { it.id }
    val ticksD = async { ticks(mineIds) }
    val reactD = async { reactions(msgs.map { it.id }) }
    RoomData(msgs, ticksD.await(), reactD.await(), pinsD.await(), starsD.await(), membersD.await().associateBy { it.id })
  }

  /** Delivery/read state of my own messages. */
  suspend fun ticks(ids: List<Long>): Map<Long, Ticks> {
    if (ids.isEmpty()) return emptyMap()
    val rows = rest.get("message_receipts?select=message_id,read_at&message_id=in.(${ids.joinToString(",")})").objects()
    return rows.groupBy { it.getLong("message_id") }.mapValues { (_, v) -> Ticks(true, v.any { !it.isNull("read_at") }) }
  }

  suspend fun reactions(ids: List<Long>): Map<Long, List<Pair<String, String>>> {
    if (ids.isEmpty()) return emptyMap()
    return rest.get("message_reactions?select=message_id,member_id,emoji&message_id=in.(${ids.joinToString(",")})").objects()
      .groupBy { it.getLong("message_id") }.mapValues { (_, v) -> v.map { it.getString("member_id") to it.getString("emoji") } }
  }

  suspend fun pins(chatId: String): Set<Long> = rest.get("message_pins?select=message_id&chat_id=eq.$chatId").objects().map { it.getLong("message_id") }.toSet()
  suspend fun stars(): Set<Long> = rest.get("message_stars?select=message_id&member_id=eq.${meId()}").objects().map { it.getLong("message_id") }.toSet()

  suspend fun send(chatId: String, body: String?, kind: String = "text", filePath: String? = null, replyTo: Long? = null) {
    val row = JSONObject().put("chat_id", chatId).put("sender_id", meId()).put("kind", kind)
    body?.let { row.put("body", it) }; filePath?.let { row.put("file_path", it) }; replyTo?.let { row.put("reply_to", it) }
    rest.insert("messages", row)
  }

  suspend fun markRead(chatId: String) { rest.rpc("mark_chat", JSONObject().put("p_chat", chatId).put("p_read", true)) }
  suspend fun react(msgId: Long, emoji: String?) {
    val me = meId()
    if (emoji == null) rest.remove("message_reactions?message_id=eq.$msgId&member_id=eq.$me")
    else rest.rpcUpsertReaction(msgId, me, emoji)
  }
  private suspend fun Rest.rpcUpsertReaction(msgId: Long, me: String, emoji: String) {
    remove("message_reactions?message_id=eq.$msgId&member_id=eq.$me")
    insert("message_reactions", JSONObject().put("message_id", msgId).put("member_id", me).put("emoji", emoji))
  }
  suspend fun pin(msgId: Long, pin: Boolean) { rest.rpc("pin_message", JSONObject().put("p_id", msgId).put("p_pin", pin)) }
  suspend fun star(msgId: Long, on: Boolean) {
    val me = meId()
    if (on) rest.insert("message_stars", JSONObject().put("member_id", me).put("message_id", msgId)) else rest.remove("message_stars?member_id=eq.$me&message_id=eq.$msgId")
  }
  suspend fun deleteMessage(msgId: Long, everyone: Boolean) { rest.rpc("delete_message", JSONObject().put("p_id", msgId).put("p_everyone", everyone)) }
  suspend fun messageInfo(msgId: Long): JSONObject = JSONObject(rest.rpc("message_info", JSONObject().put("p_id", msgId)))
  suspend fun removeChatForMe(chatId: String) { rest.rpc("remove_chat_for_me", JSONObject().put("p_chat", chatId)) }
  suspend fun deleteGroup(chatId: String) { rest.remove("chats?id=eq.$chatId") }
  suspend fun startDm(other: String): String = rest.rpcUuid("start_dm", JSONObject().put("p_other", other))
  suspend fun createGroup(name: String, game: String?, members: List<String>): String =
    rest.rpcUuid("admin_create_group", JSONObject().put("p_name", name).put("p_game", game ?: JSONObject.NULL).put("p_members", members.toJsonArray()))

  suspend fun people(): List<Person> =
    rest.get("members?select=id,username,full_name,avatar,role&status=neq.disabled&order=username").objects().map { it.toPerson() }.filter { it.id != meId() }

  suspend fun profileCard(id: String): JSONObject = JSONObject(rest.rpc("profile_card", JSONObject().put("p_member", id)))

  suspend fun fileUrl(bucket: String, path: String): String = rest.signedUrl(bucket, path)

  suspend fun uploadChatFile(chatId: String, bytes: ByteArray, mime: String): String {
    val ext = when (mime) { "image/gif" -> "gif"; "image/png" -> "png"; "image/webp" -> "webp"; else -> "jpg" }
    val path = "$chatId/${meId()}-${System.currentTimeMillis()}.$ext"
    rest.upload("chat", path, bytes, mime)
    return path
  }

  // ---------- profile / settings ----------
  suspend fun updateProfile(p: JSONObject) { rest.rpc("update_profile", JSONObject().put("p", p)) }
  suspend fun uploadAvatar(bytes: ByteArray, mime: String) {
    val ext = if (mime == "image/gif") "gif" else if (mime == "image/png") "png" else if (mime == "image/webp") "webp" else "jpg"
    val path = "${meId()}/avatar-${System.currentTimeMillis()}.$ext"
    rest.upload("avatars", path, bytes, mime); rest.rpc("set_avatar", JSONObject().put("p_path", path))
  }
  suspend fun uploadBanner(bytes: ByteArray, mime: String) {
    val ext = if (mime == "image/gif") "gif" else if (mime == "image/png") "png" else if (mime == "image/webp") "webp" else "jpg"
    val path = "${meId()}/banner-${System.currentTimeMillis()}.$ext"
    rest.upload("avatars", path, bytes, mime); updateProfile(JSONObject().put("banner", path))
  }
  suspend fun setUsername(name: String) { rest.rpc("set_username", JSONObject().put("p_name", name)) }
  suspend fun ownProfile(): JSONObject = profileCard(meId())

  // ---------- admin (the server rejects these for non-admins) ----------
  suspend fun accounts(): List<JSONObject> = rest.get("members?select=id,email,role,status,username,full_name,avatar&order=role,email").objects()
  suspend fun addMember(email: String, role: String, games: List<String>): String =
    rest.rpcUuid("admin_add_member", JSONObject().put("p_email", email).put("p_role", role).put("p_games", games.toJsonArray()))
  suspend fun resetCode(id: String): String = rest.rpcUuid("admin_reset_code", JSONObject().put("p_member", id))
  suspend fun setRole(id: String, role: String) { rest.update("members?id=eq.$id", JSONObject().put("role", role)) }
  suspend fun disableMember(id: String) { rest.update("members?id=eq.$id", JSONObject().put("status", "disabled")) }
  suspend fun deleteMember(id: String) { rest.rpc("admin_delete_member", JSONObject().put("p_member", id)) }

  suspend fun groupMembers(chatId: String): List<Person> =
    rest.get("chat_members?select=members(id,username,full_name,avatar,role,nameplate)&chat_id=eq.$chatId").objects().mapNotNull { it.optJSONObject("members")?.toPerson() }.sortedBy { it.name.lowercase() }
  suspend fun addToGroup(chatId: String, member: String) { rest.rpc("admin_add_to_group", JSONObject().put("p_chat", chatId).put("p_members", listOf(member).toJsonArray())) }
  suspend fun removeFromGroup(chatId: String, member: String) { rest.remove("chat_members?chat_id=eq.$chatId&member_id=eq.$member") }

  // ---------- news ----------
  suspend fun news(limit: Int = 50): List<NewsItem> = rest.get("news?select=id,title,body,author_id,everyone,roles,created_at&order=created_at.desc&limit=$limit").objects().map { it.toNews() }
  suspend fun authors(ids: Collection<String>): Map<String, Person> {
    if (ids.isEmpty()) return emptyMap()
    return rest.get("members?select=id,username,full_name,avatar,role&id=in.(${ids.joinToString(",")})").objects().map { it.toPerson() }.associateBy { it.id }
  }
  suspend fun postNews(title: String, body: String, everyone: Boolean, roles: List<String>) {
    rest.insert("news", JSONObject().put("author_id", meId()).put("title", title).put("body", body).put("everyone", everyone).put("roles", roles.toJsonArray()).put("people", JSONArray()))
  }
  suspend fun deleteNews(id: Long) { rest.remove("news?id=eq.$id") }

  // ---------- home ----------
  suspend fun nextScrims(): List<JSONObject> {
    val now = java.time.Instant.now().toString()
    return rest.get("scrims?select=id,name,opponent,starts_at,ends_at,status,lineup_id&starts_at=gte.$now&status=neq.cancelled&order=starts_at&limit=3").objects()
  }
  suspend fun countRows(path: String): Int = rest.get("$path&limit=500").length()

  // ---------- hub ----------
  suspend fun games(): List<Pair<String, String>> = rest.get("games?select=id,name&active=eq.true&order=sort").objects().map { it.getString("id") to it.getString("name") }
  suspend fun leaderboard(metric: String, game: String?): List<JSONObject> {
    val a = JSONObject().put("p_metric", metric); game?.let { a.put("p_game", it) }
    return JSONArray(rest.rpc("hub_leaderboard", a)).objects()
  }
  suspend fun latestPentagon(member: String): List<Pair<String, Float>> {
    val rows = rest.get("pentagon_scores?select=axes,game_id,created_at&member_id=eq.$member&order=created_at.desc&limit=1").objects()
    val axes = rows.firstOrNull()?.optJSONArray("axes")?.objects() ?: return emptyList()
    return axes.map { (it.str("name") ?: it.str("label") ?: it.str("key") ?: "?") to (it.optDouble("value", it.optDouble("score", 0.0)).toFloat()) }
  }

  // ---------- agent ----------
  suspend fun agentThreads(): List<AgentThread> = rest.get("agent_threads?select=id,title,updated_at,pinned&order=pinned.desc,updated_at.desc&limit=60").objects()
    .map { AgentThread(it.getString("id"), it.optString("title"), isoMs(it.str("updated_at")), it.optBoolean("pinned")) }
  suspend fun agentMessages(thread: String): List<AgentMsg> = rest.get("agent_messages?select=id,role,content,parts,created_at&thread_id=eq.$thread&order=id&limit=300").objects()
    .map { AgentMsg(it.getLong("id"), it.getString("role"), it.optString("content"), it.optJSONArray("parts")?.objects() ?: emptyList(), isoMs(it.str("created_at"))) }
  suspend fun agentSend(thread: String?, text: String, image: Pair<String, String>?): JSONObject {
    val b = JSONObject().put("action", "send").put("text", text)
    thread?.let { b.put("thread_id", it) }
    image?.let { b.put("image", JSONObject().put("mime", it.first).put("b64", it.second)) }
    return rest.callFunction("agent", b)
  }
  suspend fun agentRun(actionId: String, confirm: Boolean): JSONObject = try {
    rest.callFunction("agent", JSONObject().put("action", "run").put("action_id", actionId).put("confirm", confirm))
  } catch (e: ApiError) { JSONObject().put("status", "failed").put("error", e.message) }
  suspend fun agentAction(id: String): JSONObject? = rest.get("agent_actions?select=id,kind,payload,status,result&id=eq.$id").objects().firstOrNull()
  suspend fun deleteThread(id: String) { rest.remove("agent_threads?id=eq.$id") }
  suspend fun pinThread(id: String, pinned: Boolean) { rest.update("agent_threads?id=eq.$id", JSONObject().put("pinned", pinned)) }
  suspend fun reportData(fromIso: String, toIso: String, lineup: String?): JSONObject {
    val a = JSONObject().put("p_from", fromIso).put("p_to", toIso); lineup?.let { a.put("p_lineup", it) }
    return JSONObject(rest.rpc("report_data", a))
  }

  // ---------- nameplate ----------
  suspend fun uploadNameplate(bytes: ByteArray, mime: String) {
    val ext = if (mime == "image/gif") "gif" else if (mime == "image/png") "png" else if (mime == "image/webp") "webp" else "jpg"
    val path = "${meId()}/nameplate-${System.currentTimeMillis()}.$ext"
    rest.upload("avatars", path, bytes, mime); rest.rpc("set_nameplate", JSONObject().put("p_path", path))
  }
  suspend fun removeNameplate() { rest.rpc("set_nameplate", JSONObject().put("p_path", JSONObject.NULL)) }

  // ---------- group info ----------
  suspend fun groupInfo(chatId: String): JSONObject = rest.get("chats?select=id,name,description,photo,created_at&id=eq.$chatId").objects().firstOrNull() ?: throw ApiError(404, "Group not found")
  /** Admin only (the server checks). Always pass the current description: it is replaced, not merged. */
  suspend fun updateGroup(chatId: String, name: String, description: String?, photo: String?) {
    rest.rpc("update_group", JSONObject().put("p_chat", chatId).put("p_name", name).put("p_description", description ?: JSONObject.NULL).put("p_photo", photo ?: JSONObject.NULL))
  }
  suspend fun uploadGroupPhoto(bytes: ByteArray, mime: String): String {
    val ext = if (mime == "image/gif") "gif" else if (mime == "image/png") "png" else if (mime == "image/webp") "webp" else "jpg"
    val path = "${meId()}/group-${System.currentTimeMillis()}.$ext"
    rest.upload("avatars", path, bytes, mime); return path
  }
  /** Milliseconds until the mute ends, or 0 when not muted. */
  suspend fun muteUntil(chatId: String): Long {
    val row = rest.get("mutes?select=until&chat_id=eq.$chatId&member_id=eq.${meId()}").objects().firstOrNull() ?: return 0L
    val t = isoMs(row.str("until")); return if (t > System.currentTimeMillis()) t else 0L
  }
  suspend fun setMute(chatId: String, hours: Long?) {
    val me = meId()
    rest.remove("mutes?chat_id=eq.$chatId&member_id=eq.$me")
    if (hours != null) rest.insert("mutes", JSONObject().put("chat_id", chatId).put("member_id", me).put("until", java.time.Instant.now().plusSeconds(hours * 3600).toString()))
  }
  suspend fun leaveGroup(chatId: String) { rest.remove("chat_members?chat_id=eq.$chatId&member_id=eq.${meId()}") }
  suspend fun sharedMedia(chatId: String): List<String> =
    rest.get("messages?select=file_path&chat_id=eq.$chatId&kind=in.(image,gif)&deleted_at=is.null&file_path=not.is.null&order=created_at.desc&limit=60").objects().mapNotNull { it.str("file_path") }
  suspend fun sharedLinks(chatId: String): List<String> {
    val re = Regex("https?://\\S+")
    return rest.get("messages?select=body&chat_id=eq.$chatId&deleted_at=is.null&body=ilike.*http*&order=created_at.desc&limit=100").objects()
      .flatMap { re.findAll(it.optString("body")).map { m -> m.value.trimEnd('.', ',', ')') }.toList() }.distinct().take(40)
  }
  suspend fun searchMessages(chatId: String, q: String): List<Msg> {
    val safe = q.trim().replace(Regex("[*,()%]"), " ").trim()
    if (safe.length < 2) return emptyList()
    return rest.get("messages?select=id,chat_id,sender_id,body,kind,file_path,reply_to,deleted_at,edited_at,created_at&chat_id=eq.$chatId&deleted_at=is.null&body=ilike.*${java.net.URLEncoder.encode(safe, "UTF-8").replace("+", "%20")}*&order=created_at.desc&limit=40").objects().map { it.toMsg() }
  }

  // ---------- coach panel (RLS: coach/admin write, manager/partner read) ----------
  /** Players this person coaches/manages; admin and partner see every player they are allowed to see. */
  suspend fun coachPlayers(): List<Person> {
    val me = me() ?: throw ApiError(401, "Not signed in")
    val base = "members?select=id,username,full_name,avatar,role,nameplate&role=eq.player&status=neq.disabled&order=username"
    if (me.role == "admin" || me.role == "partner") return rest.get(base).objects().map { it.toPerson() }
    val ids = rest.get("assignments?select=player_id&staff_id=eq.${me.id}").objects().map { it.getString("player_id") }
    if (ids.isEmpty()) return emptyList()
    return rest.get("$base&id=in.(${ids.joinToString(",")})").objects().map { it.toPerson() }
  }
  suspend fun coachRows(table: String, member: String): List<JSONObject> =
    rest.get("$table?select=*&member_id=eq.$member&order=created_at.desc&limit=100").objects()
  suspend fun coachAdd(table: String, member: String, game: String, fields: JSONObject) {
    rest.insert(table, fields.put("member_id", member).put("game_id", game).put("author_id", meId()))
  }
  suspend fun coachDelete(table: String, id: String) { rest.remove("$table?id=eq.$id") }
  suspend fun trainingSet(id: String, done: Boolean) {
    rest.update("training?id=eq.$id", JSONObject().put("status", if (done) "done" else "open").put("done_at", if (done) java.time.Instant.now().toString() else JSONObject.NULL))
  }
  suspend fun savePentagon(member: String, game: String, axes: List<Pair<String, Float>>, note: String?) {
    val a = JSONArray(); axes.forEach { a.put(JSONObject().put("name", it.first).put("value", it.second.toDouble())) }
    rest.insert("pentagon_scores", JSONObject().put("member_id", member).put("game_id", game).put("author_id", meId()).put("axes", a).put("note", note ?: JSONObject.NULL))
  }
  suspend fun playerGames(member: String): List<String> =
    rest.get("player_game_profiles?select=game_id&member_id=eq.$member").objects().mapNotNull { it.str("game_id") }

  // ---------- call log ----------
  suspend fun callLog(): List<JSONObject> =
    rest.get("call_sessions?select=id,chat_id,started_by,started_at,ended_at,call_participants(member_id,joined_at,left_at)&order=started_at.desc&limit=100").objects()
}
