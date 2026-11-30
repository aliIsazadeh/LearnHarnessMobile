# Roadmap and step lessons (plan)

Status: plan only, no code yet. Branch: `feat/roadmap-lessons` (from `feat/answer-feedback`, which is not on `main` yet).

## 1. Goal

Make a session feel like a Duolingo path:

1. The learner sees a **roadmap**: a winding path of plan steps. They are on, say, step 3 of 9. The count can change as the teacher re-plans.
2. **Continue** opens that step. They read one short idea and answer questions. The teacher may keep asking until the step has landed, including extra questions to repair a gap.
3. When the step ends, an AI **debrief** says how confident they were and how much they hold on this step.
4. A second **Continue** returns to the roadmap, which now shows what is next and a percentage.
5. **Retry** sits on the debrief, to redo the step with fresh questions.

Vocabulary used below: *session* = the whole goal (existing `Session`). *Step* = one `PlanStep`. *Step run* = one sitting on one step (new). A retry is a new run of the same step.

## 2. What already exists (reuse, do not rebuild)

| Need | Already in the code |
| --- | --- |
| Plan with ids, deps, status | `Session.plan: List<PlanStep>`; `set_plan` / `set_step_status` tools; ids and status survive a re-plan (`TeachingAgent.setPlan`) |
| Plan progress | `planProgressFraction`, `progressLabel`, `sessionProgressFraction` |
| Confidence on every answer | `LearnerAnswer.confidence` (GUESS / UNSURE / CONFIDENT) |
| Instant verdict on multiple choice | `LearnerAnswer.correct`, `answerFeedback()` |
| Question UI | `SessionCardList`, `ActiveQuestionCard`, `AnswerDock`, `Composer`, `ThinkingCard`, `ErrorPanel` |
| Post-turn AI call pattern | `GraphExtractor` (separate prompt, one tool, runs inside `TeacherRunner.teach`) |
| Turn orchestration that survives leaving the screen | `TeacherRunner` + `RunState` |
| Derived state from messages | `Session.status()`, `pendingQuestion()`, `transcript()`, `trail()` |
| Practice from held ideas | `newPracticeSession`, `shakyPropositionIds` |
| Backward-compatible JSON | `Json { ignoreUnknownKeys; encodeDefaults }`, so new fields with defaults are safe for old saved data |

The force-directed `GraphScreen` is the **knowledge** graph. The roadmap is a different screen and does not replace it.

## 3. Gaps

1. **No step boundary.** The teacher runs on from step 3 into step 4 in one chain of up to 8 model calls. Nothing stops it, so there is nowhere to show a debrief or the roadmap. This is the main change.
2. **Questions are not tied to steps.** There is no way to ask "how did step 3 go?".
3. **No per-step result**, only `DONE`.
4. **No debrief call, no mastery number.**
5. **No retry** of a step.
6. **No roadmap screen**; `PlanStrip` is a chip row.
7. Navigation is `Home -> Session`; there is no scene inside a session.

## 4. Flow

```mermaid
stateDiagram-v2
    [*] --> Probing: new session
    Probing --> Planning: probe_done
    Planning --> Roadmap: set_plan saved
    Roadmap --> InStep: Continue (new step run)
    InStep --> InStep: question answered, teacher asks more
    InStep --> Roadmap: back (run stays open, shows Resume)
    InStep --> Debrief: teacher marks step done
    Debrief --> Roadmap: Continue
    Debrief --> InStep: Retry (new run, attempt + 1)
    Roadmap --> Complete: all steps done and acknowledged
    Complete --> [*]
```

The stage is **derived from stored data** (like `Session.status()`), so killing the app mid-debrief returns to the debrief.

## 5. Decisions

| Topic | Decision | Why / alternative |
| --- | --- | --- |
| Where the stage lives | One `SessionRoute`; inside it an `AnimatedContent` switches `Roadmap / Lesson / Debrief` | Process-death safe, no extra back-stack bugs. Alt: three routes; more redirect code. |
| Who ends a step | Teacher, by `set_step_status done` (existing tool). The app then **gates**: no more teacher calls until the learner continues | Reuses the tool. Prompt-only "please stop" is not reliable, so the gate is code. |
| Step boundaries | Stored `StepRun(fromMessage, toMessage)` ranges over the append-only message list | No new `LhMessage` type, so the three provider mappings stay untouched. Start marker messages are hidden in `transcript()`. |
| Numbers vs AI text | **Percent is computed in the app** from graded answers and confidence. AI writes only the narrative and a coarse level | Models make up numbers. Free-text answers are ungraded, so the AI level is the fallback when a step has no graded answers. |
| Debrief call | Separate `StepDebriefer` call (own prompt, tool `record_step_debrief`), run after the teacher turn and after extraction | Focused, less flattering than the teacher who has the whole chat. Costs one small call per step. Alt: fold into a `finish_step` tool, cheaper but biased. |
| Debrief when AI fails | Show the deterministic stats at once; narrative has a retry; never block "Continue" | Stats do not wait for the network. |
| Roadmap shape | Linear winding path in plan order. `dependsOn` only decides locked / open | Plan is a DAG in the model, but Duolingo is linear and the prompt asks for ordered steps. |
| Old sessions | One path, no flag. Sessions with a plan open on the roadmap; the active step starts a run at the current tail | Two code paths would rot. Classic chat stays as "Open as chat" and for practice sessions. |
| Retry | Appends a new run; step goes back to ACTIVE; teacher gets the last debrief's gaps and must use new cases and a new angle. Later steps keep their status | Truncating history is risky with sync. Cost: longer context (see 9). |
| Probe | Shown as a start node ("Find your starting point") before the plan exists | The path is never empty. |

## 6. Data model (all additive, defaults keep old JSON valid)

```kotlin
@Serializable data class StepRun(
    val stepId: String,
    val attempt: Int = 1,
    val fromMessage: Int,            // index of the hidden start marker
    val toMessage: Int? = null,      // set when the teacher marks the step done
    val startedAt: Long,
    val completedAt: Long? = null,
    val debrief: StepDebrief? = null,
    val acknowledged: Boolean = false, // learner pressed Continue on the debrief
)

@Serializable data class StepDebrief(
    val summary: String,
    val knowledge: Knowledge,        // SOLID / PARTIAL / SHAKY (AI)
    val strengths: List<String> = emptyList(),
    val gaps: List<String> = emptyList(),
    val nextTip: String = "",
)
// Session gains: val stepRuns: List<StepRun> = emptyList()
```

Derived (pure functions, unit tested):

- `Session.lessonStage(): LessonStage` = `Probing | Roadmap | InStep(run) | Debrief(run) | Complete`.
- `Session.currentStep(): PlanStep?` = ACTIVE step, else first PENDING with all deps DONE.
- `Session.runMessages(run)` and `Session.transcript(json, run)`: the step's slice, for the lesson view and the debriefer.
- `StepStats` from a run: answered, correct, confident-wrong, guessed-right, `mastery: Float?`, `calibration`.
- `roadmapNodes(session): List<RoadmapNode>` with `state: DONE | CURRENT | OPEN | LOCKED`, mastery ring value, attempts.

### Mastery

Per graded answer in the latest run of a step:

| Answer | Weight |
| --- | --- |
| correct, CONFIDENT | 1.0 |
| correct, UNSURE | 0.7 |
| correct, GUESS | 0.4 (a lucky guess is not held; same rule as the prompt) |
| wrong, GUESS or UNSURE, or "I don't know" | 0.1 |
| wrong, CONFIDENT | 0.0 and flagged as a likely misconception |

`mastery` is the mean. Calibration label: *overconfident* if any confident-wrong; *underconfident* if two or more correct answers were guess/unsure; otherwise *well calibrated*. Ungraded answers are excluded; if nothing is graded, show the AI level mapped to a coarse label, not a percent.

Two percentages on screen, never mixed: **path progress** (`done / steps`, existing function) in the roadmap header, and **step mastery** on each node and in the debrief.

## 7. Agent changes

**`TeachingAgent`**
- `run()` stops when the session is between steps (`Debrief`), in addition to the existing `status() != NeedsTeacher` check.
- In `apply`: a successful `set_step_status done` for the open run closes it (`toMessage`, `completedAt`). Any `ask_question` in the same reply is rejected with an error result ("Step finished. Stop.").
- A cap of questions per step (default 6): above it the prompt says "wrap up now" and the app closes the run itself, with low mastery, so a stuck teacher cannot loop.
- Practice sessions are unaffected.

**`TeachingPrompt`** (note: this file has uncommitted edits on the working tree; commit or merge them before touching it)
- New "Current step" section injected by the app: step id, title, attempt, questions asked so far, last debrief gaps on a retry, one-line summaries of earlier steps.
- Rules: teach **only** this step; one idea, then checks; repair a gap with new cases before moving on; when the check lands call `set_step_status done` and write no more; never open the next step.
- Replace "Finish when the goal feels obviously true... say session complete" with: on the last step, recap in two or three sentences.

**`StepDebriefer`** (new, modeled on `GraphExtractor`)
- Input: the run's transcript slice, the computed `StepStats`, the step title. Output: `record_step_debrief` tool call.
- Prompt: honest, plain, second person, max about 60 words for the summary, name one concrete strength and one concrete gap, never invent a percent, say when confidence and correctness disagree.

**`TeacherRunner.teach`** order after the teacher turn: extract graph (also trigger when a run just closed, so "ideas added" is ready) -> debrief if the closed run has none -> save. The three calls run one after another; the UI shows the stats immediately and fills in the narrative.

Free win: because each step has a summary, `modelMessages()` can later send earlier steps as their debrief summary instead of full chat. That is real context compaction and fixes the retry growth. Not in v1.

## 8. UI

**Roadmap scene** (`ui/roadmap/RoadmapScene.kt`)
- Header: goal, `NN%` path progress, thin bar.
- `LazyColumn` path: node x-offset is `amplitude * sin(i * 0.9)`; connectors drawn on a `Canvas`; auto-scrolls to the current node. Works for 9 or 20 steps and animates when a re-plan adds or removes nodes.
- Nodes: Start (probe), Steps (done = check + mastery ring, current = pulsing, locked = dim), Goal at the end.
- Tap current: bottom card with title, attempt, **Continue** (or **Resume**). Tap done: sheet with last debrief, mastery, **Retry**, **Review** (read-only slice). Tap locked: short "Finish step N first".
- Sticky bottom bar: **Continue** for the current step, always one tap away.

**Lesson scene** (`ui/lesson/LessonScene.kt`)
- Reuses `SessionCardList` and the answer components on the run's transcript slice.
- Top: close (back to roadmap, run stays open), step title, "N answered" and a streak of right/wrong dots. No fake total, because the AI decides the count.
- v2: one card at a time with a bottom Check / Continue bar for the full Duolingo feel; the scrolling feed stays as an option next to the existing Chat / Cards switch.
- Error and missing-key handling stay the existing panels.

**Debrief scene** (`ui/lesson/DebriefScene.kt`)
- Hero: mastery ring and one-word level.
- Chips: answered, correct, confident-wrong, lucky guesses; calibration line.
- AI card: summary, strength, gap, next tip. Skeleton while loading, retry link on failure.
- "Ideas added" list (from the graph) with a link to the graph.
- Buttons: primary **Continue** (marks `acknowledged`, goes to roadmap, next node pulses), secondary **Retry step**.
- Last step: **Complete** state with the whole-path summary and "Practice shaky ideas" (existing `newPracticeSession`).

**Home and navigation**
- Home row opens the roadmap for sessions with a plan or a probe in progress; practice sessions still open the classic screen. Row shows `Step 3 of 9 · 33%`.
- `SessionViewModel` gains `startStep`, `retryStep`, `acknowledgeDebrief`, `scene`. Classic `SessionScreen` shows "Back to roadmap" instead of a dead **Continue** between steps.

## 9. Risks

| Risk | Mitigation |
| --- | --- |
| Each answer waits for a model call; Duolingo is instant | MCQ verdict is already local. v2: let the teacher send two or three questions per call. |
| Teacher ignores the stop rule | Code gate plus question cap; prompt is only the first line of defense. |
| Teacher never calls `done` | Cap closes the run. |
| Re-plan removes or renames the active step | Close the run, map to nothing, roadmap re-derives; test it. |
| Retry grows the chat | Accept in v1; compaction from debriefs in v2. |
| Debrief fails or is slow | Stats first, narrative later, never blocks **Continue**. |
| Races: extraction and debrief both save the session | Keep them sequential in v1 (same as today's extractor). |
| Sync across devices | Whole-session replace by `updatedAt`; new fields have defaults; older app versions ignore them. Bump `updatedAt` on every run change. |
| Old in-progress sessions | Derive stage from `plan` and statuses; first Continue opens a run at the tail. |

## 10. Phases (each ends green: `./gradlew :shared:testAndroidHostTest`)

1. **Domain and pure logic.** `StepRun`, `StepDebrief`, `lessonStage`, `currentStep`, slice, `StepStats`, mastery, `roadmapNodes`. Tests: stage per state, old sessions, re-plan cases, mastery table, slice bounds.
2. **Agent and prompt.** Gate, question cap, "Current step" prompt, `StepDebriefer`, runner order. Tests with the fake client in `TeachingAgentTest` style: stops after done, rejects extra question, retry run, debrief failure fallback, cap.
3. **Roadmap scene and routing.** Layout math (pure, tested), scene, Home row text, `SessionViewModel` scene state.
4. **Lesson scene.** Slice-based reuse of cards, header, resume, back.
5. **Debrief, retry, complete.** Scene, retry action, final summary, practice link.
6. **Polish.** Animations, haptics, one-card focus mode, batched questions, debrief-based compaction, accessibility labels and talkback order.

## 11. Open questions (defaults in bold)

1. Does "session" in your description mean one step sitting? **Yes: one session = one path; one sitting = one step run.**
2. On Retry, should the old attempt's score be kept? **No: the node shows the latest attempt; the debrief of each attempt is stored.**
3. Should later done steps reset when an earlier step is retried? **No, in v1.**
4. Can the learner skip ahead to a locked step? **No.**
5. Show the percent as mastery of the latest step, or also a running average? **Path progress in the header, step mastery on nodes.**
6. Keep the Chat / Cards switch inside a lesson? **Yes, in v1; focus mode is v2.**
