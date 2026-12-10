# Streaming Responses & Fast Model Slot (plan)

Status: planned. Suggested branch: `feat/streaming-and-model-slots` (from `main`).

## 1. Goal

Cut both perceived latency during lessons and API cost for background work:

1. **Stream teacher text live** via Server-Sent Events (SSE) so learners start reading within ~1 second instead of waiting for a full completion.
2. **Add an optional Fast/Cheap model slot** so background tasks (`GraphExtractor`, `StepDebriefer`, `ContextCompactor`) can run on a fast, low-cost model (e.g. Claude Haiku, GPT-4o-mini, Grok fast) while `TeachingAgent` keeps the primary model.

## 2. What already exists (reuse, do not rebuild)

| Need | Already in the code |
| --- | --- |
| Provider abstraction | `ModelClient`, `AnthropicClient`, `OpenAiCompatibleClient` (`shared/.../agent/`) |
| Turn orchestration & UI state | `TeacherRunner` (`RunState`), `SessionViewModel`, `AppContainer.modelClient(...)` |
| Background LLM tasks | `GraphExtractor`, `StepDebriefer`, `ContextCompactor` in `TeacherRunner.teach` |
| Saved provider profiles | `ProviderSettings` and `SavedToken` in `SettingsRepository.kt` |
| Token & cache accounting | `TokenUsage` on `ModelReply`, `PromptParts(stable, dynamic)` |
| Unit tests | `ProviderMappingTest`, `TeacherRunnerTest`, `TeachingAgentTest`, `ProviderSettingsTest` |

## 3. Gaps

1. `ModelClient` only has `suspend fun complete(...)` — no incremental text callback.
2. `AnthropicClient` and `OpenAiCompatibleClient` read `response.bodyAsText()` only after the entire response finishes.
3. `TeacherRunner.RunState` only tracks `running: Boolean` — no `streamingText: String` for the UI to render while a turn is in flight.
4. `AppContainer.modelClient` creates a single client for both teaching and background extraction/debrief/compaction.
5. `ProviderSettings` and `SavedToken` have no optional `fastModel` field.

## 4. Design & Decisions

### A. Streaming (`ModelClient` + SSE)

- Add a default-implemented method on `ModelClient`:
  ```kotlin
  suspend fun completeStream(
      prompt: PromptParts,
      messages: List<LhMessage>,
      tools: List<ToolSpec>,
      onTextDelta: (String) -> Unit,
  ): ModelReply = complete(prompt, messages, tools)
  ```
  Existing test fakes implementing `ModelClient` continue working without changes, and tests that want to assert streaming can override `completeStream`.
- **Anthropic SSE** (`AnthropicClient`):
  - Send `"stream": true` in `buildRequest(...)` when streaming.
  - Use Ktor `http.preparePost(endpoint) { ... }.execute { response -> ... }` and read lines from `response.bodyAsChannel()`.
  - Parse SSE events (`event:` / `data:`):
    - `message_start`: capture `input_tokens`, `cache_read_input_tokens`, `cache_creation_input_tokens`.
    - `content_block_start`: track `text` vs `tool_use` blocks (id, name).
    - `content_block_delta`:
      - `text_delta`: append to buffer and call `onTextDelta(delta)`.
      - `input_json_delta`: accumulate tool JSON string per block index.
    - `message_delta`: capture `output_tokens`.
    - Assemble final `ModelReply(text, toolCalls, usage)` identical to `parseResponse`.
  - If the server returns a non-2xx status, read the error body and throw `ModelException` as before.
  - If the response `Content-Type` is `application/json` (e.g. a proxy that ignores `stream: true`), fall back to `parseResponse`.
- **OpenAI-compatible / Grok SSE** (`OpenAiCompatibleClient`):
  - Send `"stream": true` and `"stream_options": { "include_usage": true }` when streaming.
  - Parse `data: { ... }` lines until `data: [DONE]`:
    - Accumulate `choices[0].delta.content` and call `onTextDelta(delta)`.
    - Accumulate `choices[0].delta.tool_calls` by `index` (`id`, `function.name`, `function.arguments`).
    - Capture final `usage` chunk when present.
  - Same non-2xx error handling and JSON fallback for proxies/local servers.
- **UI wiring (`TeacherRunner` → `SessionViewModel` → `LessonScene` / `SessionCardList` / `TranscriptList`)**:
  - Add `val streamingText: String = ""` to `TeacherRunner.RunState`.
  - In `TeachingAgent.run(...)`, pass `onTextDelta` to `client.completeStream(...)` (clearing `streamingText` at the start of each inner model call in a multi-tool turn, and when the turn finishes).
  - Throttle or coalesce UI state updates if needed (e.g. per chunk is fine on `MutableStateFlow` since Compose snapshots on frame ticks).
  - In `SessionCardList` and `TranscriptList`, when `running && streamingText.isNotBlank()`, render a live `TeacherExplanationBlock(streamingText)` (with a subtle typing cursor or pulse) instead of only `ThinkingCard`. Once the assistant message is persisted to `Session.messages`, `streamingText` clears cleanly with no flicker or duplicate card.

### B. Fast/Cheap Model Slot

- **Data model** (additive, backward-compatible defaults):
  - `ProviderSettings`: add `val fastModel: String = ""` (blank means "use primary `model`").
  - `SavedToken`: add `val fastModel: String = ""` so each saved provider profile remembers its fast model.
  - Helper on `ProviderSettings`: `fun backgroundModel(): String = fastModel.trim().ifBlank { model }`.
- **Wiring**:
  - Update `AppContainer.modelClient` or add `modelClient(settings, apiKey, modelOverride = settings.model)` so `TeacherRunner` builds:
    - `teacherClient = clientFor(provider, apiKey)` (uses `provider.model`)
    - `backgroundClient = if (provider.backgroundModel() == provider.model) teacherClient else clientFor(provider.copy(model = provider.backgroundModel()), apiKey)`
  - Use `backgroundClient` for `ContextCompactor`, `GraphExtractor`, and `StepDebriefer` (including `retryDebrief`).
  - Use `teacherClient` for `TeachingAgent`.
- **Settings UI** (`SettingsScreen` / `SettingsViewModel`):
  - Add an optional **"Fast model (optional)"** text field below the primary model field with helpful placeholder hints per provider (e.g. `claude-haiku-4-5`, `gpt-4o-mini`, `grok-3-mini`) and a short caption: *"Used for debriefs, knowledge extraction, and compaction. Leave blank to use the main model."*

## 5. Risks & Mitigations

| Risk | Mitigation |
| --- | --- |
| Some OpenAI-compatible proxies reject `stream_options` | If a streaming request returns 400 mentioning `stream_options` (or fails before first chunk), retry once without `stream_options` or fall back to non-streaming `complete()`. |
| Tool-call JSON arrives split across many SSE chunks | Buffer `arguments` string per tool-call index and parse with `json.parseToJsonElement` only after stream ends; default to `{}` if blank. |
| Duplicate teacher bubble when stream ends and message saves | Clear `streamingText` atomically in the same state transition or right before persisting the assistant message, and keep `streamingText` hidden when `!running`. |
| User enters an invalid `fastModel` | Background tasks already catch errors gracefully (`debriefError` / non-fatal extraction), and error messages should name the model that failed. |

## 6. Phases (each ends green: `./gradlew :shared:testAndroidHostTest`)

1. **SSE parsers (pure, unit tested).** Add `AnthropicSseParser` and `OpenAiSseParser` (pure line-by-line state machines) with comprehensive tests for text deltas, split tool-call JSON, usage chunks, `[DONE]`, and malformed/partial chunks.
2. **Client streaming + `TeacherRunner` wiring.** Add `ModelClient.completeStream`, wire Ktor streaming in both clients (with JSON fallback), add `streamingText` to `RunState`, and test in `TeacherRunnerTest` / `TeachingAgentTest`.
3. **Live streaming UI.** Render streaming text in `SessionCardList` and `TranscriptList` (used by both `LessonScene` and `SessionScreen`).
4. **Fast/Cheap model slot.** Add `fastModel` to `ProviderSettings` / `SavedToken`, route `GraphExtractor` / `StepDebriefer` / `ContextCompactor` to `backgroundClient`, add Settings UI field, and test in `ProviderSettingsTest`, `SettingsViewModelTest`, and `TeacherRunnerTest`.
