package com.gurkhafury.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

sealed interface Screen {
  data object Email : Screen
  data class Code(val email: String) : Screen
  data class NewPassword(val email: String, val code: String) : Screen
  data class Password(val email: String) : Screen
  data object Shell : Screen
  // chat
  data class Room(val chatId: String, val title: String, val isGroup: Boolean, val otherId: String?) : Screen
  data object NewDm : Screen
  data object NewGroup : Screen
  data class Profile(val memberId: String) : Screen
  // settings
  data object EditProfile : Screen
  data object ChangeUsername : Screen
  data object ChangePassword : Screen
  data object Appearance : Screen
  data object About : Screen
  data object Admin : Screen
  data object Scrims : Screen
  data object CoachPanel : Screen
  data object CallLog : Screen
  data class CoachPlayer(val memberId: String, val name: String) : Screen
  data class Call(val chatId: String, val title: String) : Screen
  data class GroupInfo(val chatId: String, val title: String) : Screen
  // news
  data class NewsDetail(val id: Long) : Screen
  data object NewsCompose : Screen
  // hub
  data class Player(val memberId: String, val name: String, val metric: String) : Screen
  // agent
  data class AgentChat(val threadId: String?) : Screen
}

/** A real back stack: system back (button or swipe) pops one screen; only the root screen lets the app close. */
class Navigator(initial: Screen) {
  private val stack = mutableStateListOf(initial)
  var forward by mutableStateOf(true); private set
  var tab by mutableStateOf("home"); private set
  private val tabHistory = mutableStateListOf<String>()
  val canStepTab: Boolean get() = tabHistory.isNotEmpty()
  fun selectTab(t: String) { if (t == tab) return; tabHistory.add(tab); if (tabHistory.size > 30) tabHistory.removeAt(0); tab = t }
  fun stepTab() { if (tabHistory.isNotEmpty()) tab = tabHistory.removeAt(tabHistory.lastIndex) }
  val top: Screen get() = stack.last()
  val canPop: Boolean get() = stack.size > 1

  fun push(s: Screen) { forward = true; stack.add(s) }
  fun pop(): Boolean { if (stack.size <= 1) return false; forward = false; stack.removeAt(stack.lastIndex); return true }
  fun replace(s: Screen) { forward = true; stack[stack.lastIndex] = s }
  fun reset(s: Screen) { forward = true; stack.clear(); stack.add(s); tab = "home"; tabHistory.clear() }
}
