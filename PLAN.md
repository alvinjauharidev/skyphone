# SkyPhone implementation plan

## Product decisions

- App: SkyPhone; private APK initially, designed for later broader OEM compatibility.
- MVP: AI chat, Android STT/TTS, then phone context/actions.
- Providers: Gemini, OpenRouter, OpenAI-compatible endpoint.
- API keys: encrypted with Android Keystore; model selection available.
- Chat history: local.
- UI: full app plus optional bubble/panel.
- Voice activation: explicit user action; no wake word.
- Phone-control confirmations: configurable by action category; sensitive screens hand back to user.
- Shizuku and MCP: excluded from MVP.

## Delivery gates

### Gate 0 — Buildable shell
- Add minimal Android Gradle/Compose project and wrapper using an available Android toolchain.
- Check clean build before adding features.

### Gate 1 — Chat and provider boundary
- Define provider-neutral message/model/request/event/tool types.
- Add provider selection, model selection, custom base URL, and encrypted key storage.
- Implement provider adapters and streaming/cancellation.
- Verify malformed responses, auth/network errors, cancellation, and secrets never enter UI/log state.

### Gate 2 — Local chat persistence
- Save chat history locally with bounded data and safe writes.
- Verify app restart restores completed messages; do not promise pending tool calls resume.

### Gate 3 — Android voice
- Add Android STT/TTS adapters, mic permission flow, transcript review, and voice test controls.
- Test Indonesian and English, noisy/quiet input, installed engines, and offline behavior on target Samsung.

### Gate 4 — Screen context and phone actions
- Add explicit opt-in Accessibility service and minimum required capabilities.
- Send screen context only for user-requested tasks; disclose provider transfer when used.
- Add actions incrementally with configurable confirmation and safe user hand-off.
- Test permission revoke, stale screen state, secure windows, and failure paths.

### Gate 5 — Background and compatibility
- Add user-started foreground work with status/Stop notification where platform rules permit.
- Test process death, Doze, reboot, Android upgrades, and Samsung first.
- Expand to Vivo/OPPO and other OEMs based on device testing; document feature fallbacks.

## Explicitly out of scope for MVP

- Shizuku, MCP, wake-word listening, cloud chat sync, arbitrary shell execution.
- IDE/editor, Git, LSP, Android toolchain-in-app, and Linux/PRoot runtime.

## Known blockers before code scaffold

- Android SDK/Gradle not currently available in the workspace environment.
- Need target Samsung model and Android version to define first device acceptance run.
- Need current provider API details checked before implementing each adapter.
