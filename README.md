# LearnHarness (mobile)

A Kotlin Multiplatform app for Android and iOS that uses an AI tutor to move you from what you already understand to a goal you choose. Teaching happens one reasoning step at a time. What you come to hold is kept in a local knowledge graph.

This app is inspired by the desktop harness [learnharness](https://github.com/amosblomqvist/learnharness). It is an independent reimplementation of those teaching ideas and shares no source with that project. How the mobile app compares to the desktop reference is documented in [docs/inspiration.md](docs/inspiration.md).

## What it does

1. You start a session with a goal (for example, “why does ice float?”).
2. The tutor probes where your understanding ends, builds a visual **roadmap DAG** of prerequisite steps, and teaches one step at a time with checks and post-step **debriefs**.
3. Ideas that land are stored as propositions linked to their premises in a local knowledge graph, so later sessions can build on them and targeted **practice** rounds can revisit shaky ideas.
4. Long sessions compact older context automatically (while keeping the full transcript on device), use prefix-stable prompts for **prompt caching**, and report **token usage and cache-hit summaries** in session summaries and **Settings**.

Your chats and graph are stored on the device and excluded from cloud backups. API keys are encrypted with the Android Keystore or iOS Keychain. Requests go only to the model provider you configure.

Optional GitHub sync is off by default. When you turn it on in **Settings**, your chats and knowledge graph are uploaded to a GitHub repository you choose, so another device can pull them. Use a private repository. API keys are never uploaded.

## Setup

### Android

```bash
./gradlew :androidApp:assembleDebug
```

Install the APK under `androidApp/build/outputs/apk/debug/`. Open **Settings**, choose Anthropic or an OpenAI-compatible endpoint, paste your API key, and start a session.

### iOS

Open `iosApp/iosApp.xcodeproj` in Xcode on a Mac, set your Team ID in `iosApp/Configuration/Config.xcconfig`, then run the `iosApp` scheme. The shared framework is built by the Xcode Gradle phase.

### GitHub sync

Sync uses a GitHub OAuth App with Device Flow enabled. Create one, then set its client ID in `shared/src/commonMain/kotlin/com/esum/learnfarmore/sync/GitHubSync.kt` (`CLIENT_ID`). The client ID is public.

### Tests

```bash
./gradlew :shared:testAndroidHostTest
```

## Providers

| Provider | Default endpoint | Notes |
| --- | --- | --- |
| Anthropic | `https://api.anthropic.com` | Messages API with tools and `ephemeral` prompt caching |
| OpenAI-compatible | `https://api.openai.com/v1` | Chat Completions; set a custom base URL for OpenRouter or a local server |
| Grok (xAI) | `https://api.x.ai/v1` | Chat Completions; default model `grok-4.7` |

Custom endpoints should use HTTPS. Plain HTTP is allowed only for local servers: `localhost`, `127.0.0.1`, and the Android emulator host `10.0.2.2` on Android, and local-network hosts on iOS.

## License

Apache License 2.0. See [LICENSE](LICENSE).
