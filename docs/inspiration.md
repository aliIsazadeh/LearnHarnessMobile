# Inspiration

This app is inspired by the desktop agent harness [learnharness](https://github.com/amosblomqvist/learnharness) by Amos Blomqvist.

LearnHarness (mobile) is an independent Kotlin Multiplatform reimplementation of those teaching ideas for Android and iOS. It shares no source with that repository. The desktop app remains the reference for the method: probe, plan a minimal DAG roadmap, teach one reasoning step at a time, check each step, review a post-step debrief, and keep what landed in a knowledge graph.

The theory behind the desktop tutor is in that repo at `docs/teaching-methodology.md`. Its teaching prompts live under `src/agent/prompts/`. This app’s shorter prompts are in `shared/src/commonMain/kotlin/com/esum/learnfarmore/agent/TeachingPrompt.kt` and `PracticePrompt.kt`.

## Token use

The desktop app spends a lot of engineering on context cost. This app implements the pieces that keep mobile sessions fast and transparent without cluttering the UI.

| Desktop (`docs/compaction-accounting.md` and related settings) | This app |
| --- | --- |
| Compaction summarizes older turns and keeps a recent tail | Implemented (`ContextCompactor`). Summarizes older turns into `Session.contextSummary`, advances `Session.contextFrom`, keeps a recent tail snapped to safe user/assistant/tool boundaries, and recovers automatically on provider context-overflow errors while keeping the full transcript on device. |
| Prompt-cache retention (short / long) and a session cost / cache-hit meter | Prompt caching and usage/cache-hit summaries are implemented. Prompts split stable doctrine (`PromptParts.stable`) from dynamic session state (`PromptParts.dynamic`), with Anthropic `ephemeral` cache breakpoints on the stable block and last tool and prefix-stable ordering for OpenAI-compatible automatic caching. Provider-reported `SessionUsage` is accumulated across teaching, extraction, debriefing, and compaction and shown with cache-hit percentage in `SessionSummary` and **Settings**. Configurable short/long cache TTL and dollar cost estimates are not implemented. |
| Strong, Cheap, and Vision model slots | One model per provider. |
| Side questions kept short so they do not bloat the lesson | Not implemented. |
| Graph extraction in token-budgeted batches | Extraction runs after every 3 passed checks, when a step run closes, or when the plan is done, and only on messages not yet extracted (`GraphExtractor`), referencing at most the latest 40 existing graph propositions. |
| | After probing, the teacher sees a summary, not the probe chat (`Session.modelMessages`). |
| | Instead of dumping the full knowledge graph into every prompt, the prober queries prior knowledge on demand via `list_sessions` and `list_propositions` (`GraphLookup`). |
| | Style instructions ask for short phone messages. Anthropic output is capped at 4096 tokens. |

## Depth of teaching

The desktop tutor is told to plan as deep as the subject needs, probe with a binary search toward the learner’s edge, prefer Socratic steps when the learner can reason, and raise practice difficulty after clean success.

This app has the same shape in a shorter form:

- Probe until both “what they hold” and the concrete goal are clear, then hand off (`probe_done`).
- Plan the smallest DAG of steps (`depends_on`) matching the goal's breadth, skipping what they already hold.
- One reasoning step at a time, a check after each step, repair before building further, and a focused post-step debrief (`StepDebriefer`) combining deterministic mastery/calibration stats with a short AI coaching note.
- Foundations stated plainly when an idea cannot be derived. Optional prediction before the explanation.
- Confidence on every answer. A correct guess is not treated as held.
- Practice poses problems that do not name the target idea, with one hint after a miss.

The prompts now carry a short form of the desktop depth rules. The probe starts near the hard end of the goal and jumps up after a confident, well-reasoned answer. Teaching is Socratic when the learner can reason to the step, and a check prefers a new case. Practice moves one notch harder after a confident success with no hint, and one notch easier after a miss or a hint. There is still no editable prompt override, no research or demo tools, and no stored difficulty notch. The model follows these rules from the prompt. A harder lesson still starts with a harder goal.
