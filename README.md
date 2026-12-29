# SkyPhone

Private Android APK for an AI voice assistant with user-controlled phone context.

## MVP sequence

1. Compose chat shell and local chat history.
2. Provider settings and secure API-key storage.
3. Gemini, OpenRouter, and OpenAI-compatible requests with streaming and cancellation.
4. Android speech recognition and text-to-speech.
5. Explicitly enabled screen context and narrowly scoped phone actions.
6. Foreground/background lifecycle and OEM/device verification.

Phone control stays off until the user enables it. Screen context is captured for a user-requested task, not continuously uploaded. Sensitive screens require user hand-off. Shizuku and MCP are out of MVP.

This repository starts with architecture notes only. No Android SDK/Gradle installation was detected in the workspace, so buildable app scaffolding is deferred until toolchain availability is confirmed.

## Initial module boundaries

- `assistant-core`: provider-neutral messages, tool contracts, turn loop interfaces.
- `assistant-providers`: provider wire protocols; no UI or phone-control imports.
- `voice-android`: Android STT/TTS adapters.
- `phone-android`: separately permissioned screen context and user-confirmed actions.
- `app`: Compose UI, settings, key storage, lifecycle and user-facing policy.

Do not copy iCode's `agentd/`, `app/src/main/cpp/`, IDE/editor, Git, LSP, or Linux runtime into SkyPhone.
