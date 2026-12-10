# Spaced Repetition (Daily Review) & Mid-Step Side Questions (plan)

Status: planned. Suggested branch: `feat/spaced-repetition-and-tangents` (from `main`).

## 1. Goal

Turn the Knowledge Graph from a passive archive into an active retention engine, and let learners clarify side questions without derailing a lesson:

1. **Spaced Repetition / Daily Review**: track review scheduling on each `Proposition` based on practice outcomes and learner confidence, and surface a **"Due for review"** card on `HomeScreen` that launches a targeted practice session.
2. **Mid-Step Side Question ("Ask a tangent")**: let learners open a lightweight bottom sheet during any lesson step to ask a quick clarifying question without appending to `Session.messages` or consuming the step's question cap.

## 2. What already exists (reuse, do not rebuild)

| Need | Already in the code |
| --- | --- |
| Knowledge graph propositions | `Proposition`, `KnowledgeGraph` (`domain/KnowledgeGraph.kt`), `GraphRepository` |
| Practice sessions & targets | `SessionKind.PRACTICE`, `PracticeResult(propositionId, outcome)`, `newPracticeSession(...)`, `practiceTargets` |
| Confidence on answers | `Confidence` (`GUESS`, `UNSURE`, `CONFIDENT`) on `LearnerAnswer` |
| Home screen & progress | `HomeScreen.kt`, `HomeProgress.kt` |
| Sync across devices | `SyncMerge.kt` (merges graphs by proposition id) |
| Backward-compatible JSON | `Json { ignoreUnknownKeys = true; encodeDefaults = true }` |

## 3. Gaps

1. `Proposition` only stores `createdAt` and `evidence` — no `lastReviewedAt`, `nextReviewAt`, `intervalDays`, or `easeFactor`.
2. `HomeScreen` only offers ad-hoc practice for shaky ideas; there is no time-based "Due for review" queue.
3. Completing a `PracticeResult` in a practice session does not update any scheduling state on the underlying `Proposition`.
4. Asking a clarifying question mid-step currently goes into the main composer, which appends to `Session.messages`, grows context, and can confuse the step's teaching loop.

## 4. Design & Decisions

### A. Spaced Repetition on `Proposition`

- **Data model** (additive, defaults keep all existing graphs valid):
  ```kotlin
  @Serializable
  data class ReviewState(
      val lastReviewedAt: Long? = null,
      val nextReviewAt: Long? = null,
      val intervalDays: Double = 0.0,
      val easeFactor: Double = 2.5,
      val reviewCount: Int = 0,
  )
  // Proposition gains: val review: ReviewState = ReviewState()
  ```
- **Pure scheduler** (`domain/ReviewScheduler.kt`, unit tested):
  - Default initial review due: `createdAt + 1 day` (when `review.nextReviewAt == null`, a proposition becomes due 24h after it was first learned, unless `reviewCount > 0`).
  - SM-2–inspired update function `nextReviewState(current: ReviewState, outcome: PracticeOutcome, confidence: Confidence?, now: Long): ReviewState`:
    - Quality score `q` (0–5):
      - `PASSED + CONFIDENT` (or null confidence) → `q = 5` (strong interval growth: 1d → 4d → `interval * ease`)
      - `PASSED + UNSURE` → `q = 4` (moderate growth: 1d → 3d → `interval * ease * 0.85`)
      - `PASSED + GUESS` → `q = 3` (conservative: keep short interval, e.g. 1–2 days, slight ease dip)
      - `FAILED` → `q = 1` (reset interval to 1 day, lower ease clamped to `>= 1.3`)
    - Clamp max interval (e.g. 180 days) and update `lastReviewedAt = now`, `nextReviewAt = now + (intervalDays * DAY_MS)`, `reviewCount + 1`.
  - Query helper: `KnowledgeGraph.dueForReview(now: Long, limit: Int = 8): List<Proposition>` sorted by most overdue first (`nextReviewAt ?: (createdAt + DAY_MS)` ascending).
- **Updating `ReviewState` when practice runs**:
  - In `TeacherRunner` (or `TeachingAgent` when `record_practice_result` tool is applied), update the matching `Proposition`'s `review` state using the latest `LearnerAnswer.confidence` in that practice turn and persist the graph via `graph.save(...)`.
- **Sync merge** (`SyncMerge.kt`):
  - When merging two versions of the same proposition `id` across devices, keep the `ReviewState` with the newer `lastReviewedAt` (or higher `reviewCount` on tie).
- **HomeScreen UI**:
  - Show a compact **"Due for review"** banner/card near the top of `HomeScreen` when `dueCount > 0` (e.g. *"5 ideas due for review"* + primary **Review now** button).
  - Tapping **Review now** creates a `SessionKind.PRACTICE` session targeting `graph.dueForReview(clock(), limit = 5).map { it.id }` and navigates directly to it.

### B. Mid-Step Side Question ("Ask a tangent")

- **Agent helper** (`agent/TangentResponder.kt`):
  - Single-turn stateless `ModelClient.complete(...)` (or `completeStream`) with NO tools and a concise system prompt:
    - *"The learner is mid-lesson on step `<stepTitle>` (goal: `<goal>`). Answer their quick side question in 2–4 plain sentences. Do not quiz them or advance the lesson."*
  - Pass only the tangent's local mini-thread (kept in memory in `SessionViewModel` for the current open sheet; cleared when dismissed).
  - Never modifies `Session.messages`, `StepRun`, or `KnowledgeGraph`.
- **UI** (`LessonScene.kt`):
  - Add a subtle **"Ask a side question"** icon button (`HelpOutline` / `QuestionAnswer`) in the lesson top bar (or next to the composer).
  - Opens a `ModalBottomSheet` where the learner can ask 1–3 quick follow-ups and close back to the exact spot in the lesson.

## 5. Risks & Mitigations

| Risk | Mitigation |
| --- | --- |
| Brand-new users see "Due for review" immediately after finishing a session | Set initial due time to `createdAt + 24h`, so newly learned ideas surface the next day, not 10 seconds later. |
| Sync overwrites newer review state with older one | Explicitly merge `Proposition.review` by `lastReviewedAt` in `SyncMerge.kt` and add a unit test. |
| Side-question sheet fails when API key is missing | Reuse `friendlyError(e)` and show inline error + Settings shortcut inside the sheet. |

## 6. Phases (each ends green: `./gradlew :shared:testAndroidHostTest`)

1. **Review model & scheduler.** Add `ReviewState` to `Proposition`, implement `ReviewScheduler` and `KnowledgeGraph.dueForReview`, update `SyncMerge`, and add unit tests (`ReviewSchedulerTest`, `SyncMergeTest`).
2. **Practice-to-graph feedback loop.** Wire `record_practice_result` in `TeachingAgent`/`TeacherRunner` to update `Proposition.review` with the learner's confidence and persist the graph; test in `PracticeAgentTest` and `TeacherRunnerTest`.
3. **Home Daily Review card.** Surface due count + **Review now** action on `HomeScreen` and test in `HomeUiLogicTest`.
4. **Mid-step side-question sheet.** Implement `TangentResponder`, state in `SessionViewModel`, and the `ModalBottomSheet` trigger in `LessonScene`, plus unit tests for prompt/isolation (confirming `Session.messages` stays untouched).
