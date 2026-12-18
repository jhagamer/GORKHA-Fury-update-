# Gurkha Fury (native Android)

Kotlin + Jetpack Compose (Material 3 / Material You, Material Motion) with a C++17 core (`app/src/main/cpp`) over JNI.
Backend: Supabase project `gurkha-fury` (REST, Storage, Realtime, edge functions `auth`, `ai`, `agent`).

## Build
- GitHub: push to `main`, run the "Build Android" workflow (`.github/workflows/build.yaml`). The APK is the `GurkhaFury-apk` artifact.
- Tag `v1.0.0` to attach the APK to a GitHub Release.
- Signing: add secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` (use your old key so the app updates in place).
- Local: `gradle :app:assembleDebug` (JDK 17, Android SDK 35, NDK 27, CMake 3.22).

## C++ core tests
`g++ -std=c++17 -O2 -fsanitize=address,undefined app/src/main/cpp/core.cpp app/src/main/cpp/tests/core_test.cpp -o t && ./t`

## Pages
Home (role widgets), Chat (DM/groups, ticks in DMs, long-press menu, GIF/stickers, profile cards), Agent (admin/coach/manager),
Hub (leaderboard + radar, admin/manager/coach), News, Settings (profile, GIF avatar, username, password, appearance).

## Needs an AI key
Agent chat and "add players from an image" need a provider key in the Admin AI settings (tasks: agent_chat, vision_emails, summarize_history).

## v9 notes
- Package id is `com.gurkhafury.app` again; `app/google-services.json` now has both `com.gurkhafury.app` and `gg.gurkhafury.app`, so push works with this id. Reinstall over the old app is fine.
- Chat pushes are data-only: the app builds the notification with an inline Reply box and Mark as read. Old APKs show no chat notification.
- Chat list: admins only see DMs they are in; "Delete chat" really clears the chat for you. Scrims can be deleted from the Scrims screen.
- Calls: audio output picker, profile pictures, icon bubble, call log (call_join / call_leave RPCs, call_sessions table).
- Animated background (Settings, Appearance) with mesh gradient, aurora shader (Android 13+), bokeh dust, glow and vignette.
