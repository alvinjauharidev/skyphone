# SkyPhone — handover

## Delivery gates
- Gate 0 shell: lulus; Compose app builds/installs on Samsung SM-M236B.
- Gate 1 chat/providers: lulus baseline; Gemini, OpenRouter, OpenAI-compatible, model selection, encrypted keys, streaming/cancel.
- Gate 2 history: lulus; local bounded chat history.
- Gate 3 voice: lulus baseline; Android STT/TTS, explicit controls.
- Gate 4 screen context + phone actions: sebagian; on-demand context, open-app preview/confirm (device-verified manually on Samsung), click target preview/confirm, editable target cache (verified manually in Samsung Notes). New minimal Accessibility overlay panel (preview + Confirm + Cancel) added but not yet manually verified on device. Back paused.
- Gate 5 background/OEM: belum mulai.
- Next exact: manually verify overlay panel on a non-destructive target: select a clickable control in target app, press Show overlay panel, confirm target app remains visible and panel sits at bottom with preview/Confirm/Cancel; test Cancel first, then Confirm only on safe control. After overlay works, enable confirmed text entry through overlay on dummy notes field (currently still requires target visible/active).

## Core files
- `app/src/main/java/dev/skyphone/app/MainActivity.kt` — Compose chat, voice, screen-context attachment, manual phone-action UI.
- `app/src/main/java/dev/skyphone/app/ScreenContextService.kt` — Accessibility snapshots, clickable/editable node inspection, confirmed click/text actions.
- `app/src/main/java/dev/skyphone/app/PhoneActionPolicy.kt` — open-app validation and confirmation preference.
- `app/src/main/java/dev/skyphone/app/PhoneControlSettingsActivity.kt` — phone-action confirmation settings UI.
- `app/src/main/java/dev/skyphone/app/AssistantClient.kt` — provider model discovery, chat requests, SSE streaming.
- `app/src/main/java/dev/skyphone/app/SecureProviderStore.kt` — encrypted provider config/API keys.
- `app/src/main/java/dev/skyphone/app/ProviderSettingsActivity.kt` — provider/model/key settings UI.
- `app/src/main/java/dev/skyphone/app/ProviderConfig.kt` — provider/model/confirmation data types.
- `app/src/main/java/dev/skyphone/app/ChatHistoryStore.kt` — local chat history persistence.
- `app/src/main/AndroidManifest.xml` — permissions, activities, Accessibility Service declaration.
- `app/src/main/res/xml/screen_context_service.xml` — Accessibility Service capabilities/events.
- `app/build.gradle.kts` — Android app and Compose build configuration.
- `gradle.properties` — AndroidX and Gradle memory settings.
- `PLAN.md` — product decisions and delivery gates.
- `README.md` — project scope and module notes.

## Technical decisions
- Application ID/package: `dev.skyphone.app`.
- Current configured SDK: compile/target 36; min SDK and exact AGP/Kotlin/Gradle versions: inspect Gradle files before changing.
- Build: `./gradlew assembleDebug`; Android SDK at `$HOME/Android/Sdk`.
- `gradle.properties`: AndroidX enabled; Gradle JVM heap constrained for available RAM (read exact value before edits).
- API keys encrypted with Android Keystore through `SecureProviderStore`; provider config in app preferences. Chat history local via `ChatHistoryStore`; no Room/database dependency.
- Phone actions are manual; confirmation defaults ALWAYS. No AI-triggered action, auto tap, or auto text.
- Screen context is user-triggered/previewed; never send without Send. Password nodes hidden/excluded.
- Manifest declares package-visibility query for `MAIN`/`LAUNCHER` and speech/TTS services so `getLaunchIntentForPackage()` can find installed apps such as Samsung Notes.
- Target-window inspection prefers the last launchable app package observed via `TYPE_WINDOW_STATE_CHANGED`; excludes own package and System UI, and only uses `TYPE_APPLICATION` windows.
- Shizuku, MCP, wake-word/background listening, arbitrary shell, editor/IDE runtime remain out of scope.
- Remote: `https://github.com/alvinjauharidev/skyphone.git`, branch `main`.

## Unresolved
- Open app for Samsung Notes is manually verified in the UI (Notes opens normally); Notes package is `com.samsung.android.app.notes`.
- Editable-field inspection caches editable targets from Accessibility events while another app is foreground. When SkyPhone is foreground and the target window is unavailable, the UI shows last-seen fields as cache-only; Confirm text entry is disabled in cache-only mode.
- `ScreenContextService` now has a minimal `TYPE_ACCESSIBILITY_OVERLAY` panel (bottom, non-focusable) with action preview + Confirm/Cancel. It is launched from SkyPhone via `showActionPanel` after selecting a tap/click or non-cached text target; SkyPhone moves to background so target app stays visible. Confirm runs existing click/set-text action and shows result; Cancel/Close removes overlay. Not device-verified yet.
- Accessibility service was observed disabled after some reinstalls/force-stops; re-enable in settings or via adb before device tests.
- Back action paused after launcher was selected instead of intended target; keep paused.
- `imgdebug/` is untracked local test material; do not add without request.

## Work rules
- Before large code/UI changes, ask user and get confirmation one small step at a time.
- Keep UI minimal; prefer smallest diff and core unit checks only.
- Build/install/test on Samsung when relevant; commit and push every accepted change unless user says otherwise.
- Never claim target/action validated unless tested; no broad auto actions or sensitive-data handling.
