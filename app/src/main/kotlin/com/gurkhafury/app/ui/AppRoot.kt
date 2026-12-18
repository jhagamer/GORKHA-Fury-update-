package com.gurkhafury.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import com.gurkhafury.app.AppViewModel
import com.gurkhafury.app.call.CallScreen
import com.gurkhafury.app.ui.chat.GroupInfoScreen
import com.gurkhafury.app.ui.admin.AdminScreen
import com.gurkhafury.app.ui.agent.AgentChatScreen
import com.gurkhafury.app.ui.auth.CodeScreen
import com.gurkhafury.app.ui.auth.EmailScreen
import com.gurkhafury.app.ui.auth.NewPasswordScreen
import com.gurkhafury.app.ui.auth.PasswordScreen
import com.gurkhafury.app.ui.chat.NewDmScreen
import com.gurkhafury.app.ui.chat.NewGroupScreen
import com.gurkhafury.app.ui.chat.ProfileScreen
import com.gurkhafury.app.ui.chat.RoomScreen
import com.gurkhafury.app.ui.hub.PlayerScreen
import com.gurkhafury.app.ui.news.NewsComposeScreen
import com.gurkhafury.app.ui.news.NewsDetailScreen
import com.gurkhafury.app.ui.settings.AboutScreen
import com.gurkhafury.app.ui.settings.AppearanceScreen
import com.gurkhafury.app.ui.settings.ChangePasswordScreen
import com.gurkhafury.app.ui.settings.ChangeUsernameScreen
import com.gurkhafury.app.ui.settings.EditProfileScreen
import com.gurkhafury.app.ui.shell.Shell
import com.gurkhafury.app.ui.theme.sharedAxisX

@Composable
fun AppRoot(vm: AppViewModel = viewModel()) {
  val nav = remember { Navigator(if (vm.signedIn) Screen.Shell else Screen.Email) }
  val ringing = com.gurkhafury.app.push.PendingCall.call
  androidx.compose.runtime.LaunchedEffect(ringing, vm.signedIn) {
    if (ringing != null && vm.signedIn && nav.top != Screen.Call(ringing.first, ringing.second)) nav.push(Screen.Call(ringing.first, ringing.second))
  }

  val opened = com.gurkhafury.app.push.PendingChat.room
  androidx.compose.runtime.LaunchedEffect(opened, vm.signedIn) {
    if (opened != null && vm.signedIn) { com.gurkhafury.app.push.PendingChat.room = null; if (nav.top != opened) nav.push(opened) }
  }

  // Swipe/back pops one screen at a time. At the root (login or Home) nothing is left, so the system closes the app.
  BackHandler(enabled = nav.canPop) { nav.pop() }

  LaunchedEffect(vm.signedIn) {
    if (vm.signedIn) { vm.loadMe(); if (nav.top is Screen.Email || nav.top is Screen.Code || nav.top is Screen.NewPassword || nav.top is Screen.Password) nav.reset(Screen.Shell) }
    else if (nav.top !is Screen.Email && nav.top !is Screen.Code && nav.top !is Screen.NewPassword && nav.top !is Screen.Password) nav.reset(Screen.Email)
  }

  AnimatedContent(targetState = nav.top, transitionSpec = { sharedAxisX(nav.forward) }, label = "nav") { s ->
    when (s) {
      Screen.Email -> EmailScreen(vm, nav)
      is Screen.Code -> CodeScreen(vm, nav, s.email)
      is Screen.NewPassword -> NewPasswordScreen(vm, nav, s.email, s.code)
      is Screen.Password -> PasswordScreen(vm, nav, s.email)
      Screen.Shell -> Shell(vm, nav)
      is Screen.Room -> RoomScreen(vm, nav, s)
      Screen.NewDm -> NewDmScreen(vm, nav)
      Screen.NewGroup -> NewGroupScreen(vm, nav)
      is Screen.Profile -> ProfileScreen(vm, nav, s.memberId)
      Screen.EditProfile -> EditProfileScreen(vm, nav)
      Screen.ChangeUsername -> ChangeUsernameScreen(vm, nav)
      Screen.ChangePassword -> ChangePasswordScreen(vm, nav)
      Screen.Appearance -> AppearanceScreen(vm, nav)
      Screen.About -> AboutScreen(nav)
      Screen.Admin -> AdminScreen(vm, nav)
      Screen.Scrims -> com.gurkhafury.app.ui.team.ScrimsScreen(vm, nav)
      Screen.CallLog -> com.gurkhafury.app.ui.chat.CallLogScreen(vm, nav)
      Screen.CoachPanel -> com.gurkhafury.app.ui.team.CoachPanelScreen(vm, nav)
      is Screen.CoachPlayer -> com.gurkhafury.app.ui.team.CoachPlayerScreen(vm, nav, s.memberId, s.name)
      is Screen.Call -> CallScreen(nav, s.chatId, s.title)
      is Screen.GroupInfo -> GroupInfoScreen(vm, nav, s.chatId, s.title)
      is Screen.NewsDetail -> NewsDetailScreen(vm, nav, s.id)
      Screen.NewsCompose -> NewsComposeScreen(vm, nav)
      is Screen.Player -> PlayerScreen(vm, nav, s)
      is Screen.AgentChat -> AgentChatScreen(vm, nav, s.threadId)
    }
  }
}
