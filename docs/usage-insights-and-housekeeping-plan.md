# Token Usage Insights, Cache-Hit Meter & Docs Cleanup (plan)

Status: planned. Suggested branch: `feat/usage-insights` (from `main`).

## 1. Goal

Give learners clear visibility into token spend and prompt-caching savings, and bring project documentation up to date with `main`:

1. **Per-session and total usage tracking**: accumulate provider-reported `TokenUsage` (`input`, `output`, `cacheRead`, `cacheWrite`, `requests`) across teaching, extraction, debriefing, and compaction.
2. **Usage & cache-hit UI**: display a compact, unobtrusive usage summary in `SessionSummary` and `SettingsScreen` (including cache-hit percentage).
3. **Docs & housekeeping**: update `README.md` and `docs/inspiration.md` to accurately reflect implemented features (context compaction, prompt caching, roadmap DAG, debriefs, usage tracking).

## 2. What already exists (reuse, do not rebuild)

| Need | Already in the code |
| --- | --- |
| Provider usage parsing | `TokenUsage(input, output, cacheRead, cacheWrite)` on `ModelReply` in `ModelClient.kt`, parsed in `AnthropicClient` & `OpenAiCompatibleClient` |
| Last input token anchor | `Session.lastInputTokens: Int?` in `domain/Session.kt` |
| Session summary UI | `SessionSummary.kt` (`ui/session/SessionSummary.kt`) |
| Settings screen | `SettingsScreen.kt`, `SettingsViewModel.kt` |

## 3. Gaps

1. `TokenUsage` is currently used only to update `Session.lastInputTokens` — cumulative input, output, cache-read, and cache-write totals are discarded.
2. Background calls (`GraphExtractor`, `StepDebriefer`, `ContextCompactor`) do not roll their `TokenUsage` into the session totals.
3. No UI surfaces token counts or cache-hit rate.
4. `README.md` and `docs/inspiration.md` still state that context compaction and prompt-cache controls are not implemented.

## 4. Design & Decisions

### A. Usage Accumulation (`domain/Session.kt`)

- Add an additive, backward-compatible data class:
  ```kotlin
  @Serializable
  data class SessionUsage(
      val inputTokens: Long = 0,
      val outputTokens: Long = 0,
      val cacheReadTokens: Long = 0,
      val cacheWriteTokens: Long = 0,
      val requests: Int = 0,
  ) {
      val totalTokens: Long get() = inputTokens + outputTokens + cacheReadTokens + cacheWriteTokens
      val cacheHitRatio: Float?
          get() {
              val denom = inputTokens + cacheReadTokens
              return if (denom > 0L && (cacheReadTokens > 0L || cacheWriteTokens > 0L)) {
                  cacheReadTokens.toFloat() / denom.toFloat()
              } else null
          }
  }
  // Session gains: val usage: SessionUsage = SessionUsage()
  ```
- Helper `SessionUsage.plus(usage: TokenUsage?): SessionUsage` (increments `requests` by 1 and adds non-null token counts).
- Accumulate into `session.usage` in:
  - `TeachingAgent` (every `client.complete` call)
  - `GraphExtractor` (return `usage: TokenUsage?` alongside extracted graph)
  - `StepDebriefer` (return `usage: TokenUsage?` on debrief result)
  - `ContextCompactor` (add compaction call usage onto returned `Session`)

### B. Usage UI

- **Pure formatter** (`ui/session/UsageFormat.kt`, unit tested):
  - Compact formatting: `12.4k in · 1.8k out · 74% cached` (omit cache % when `cacheHitRatio == null`).
- **Session Summary** (`SessionSummary.kt` / `SessionScreen.kt`):
  - Add a subtle "Token usage" row showing the formatted session totals and request count when `session.usage.requests > 0`.
- **Settings Screen** (`SettingsScreen.kt`):
  - Add a small **"Usage across sessions"** summary card (derived by summing `sessions.map { it.usage }`) showing total tokens, total requests, and overall cache-hit rate.

### C. Docs & Housekeeping

- Update `README.md`:
  - Remove outdated "what we do not have yet (context compaction and cache controls)" wording.
  - Mention the roadmap DAG, step lessons, debriefs, and usage summary.
- Update `docs/inspiration.md`:
  - Update the token-use comparison table so Compaction, Prompt Caching, and Usage/Cache-hit Meter reflect their implemented status.

## 5. Risks & Mitigations

| Risk | Mitigation |
| --- | --- |
| OpenAI-compatible local servers return `usage = null` | Still increment `requests`; hide token counts when `totalTokens == 0` so the UI doesn't show misleading zeros. |
| Anthropic vs OpenAI cache token semantics differ (OpenAI includes `cached_tokens` inside `prompt_tokens`, Anthropic reports `cache_read_input_tokens` separately) | Normalize in `OpenAiCompatibleClient.parseResponse` (or document clearly in `TokenUsage` KDoc so `input` is always uncached input tokens across both providers). Add unit tests in `ProviderMappingTest`. |

## 6. Phases (each ends green: `./gradlew :shared:testAndroidHostTest`)

1. **Usage model & normalization.** Add `SessionUsage` to `Session`, ensure `TokenUsage.input` is consistently uncached input across Anthropic and OpenAI-compatible parsers, and add unit tests.
2. **Accumulate across all callers.** Wire `SessionUsage` accumulation into `TeachingAgent`, `GraphExtractor`, `StepDebriefer`, `ContextCompactor`, and `TeacherRunner`; verify in `TeacherRunnerTest` and `TeachingAgentTest`.
3. **UI display.** Add `UsageFormat.kt` (unit tested) and show usage in `SessionSummary` and `SettingsScreen`.
4. **Docs update.** Update `README.md` and `docs/inspiration.md`.
