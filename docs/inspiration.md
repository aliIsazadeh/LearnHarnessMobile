# Inspiration

This app is inspired by the desktop agent harness [learnharness](https://github.com/amosblomqvist/learnharness) by Amos Blomqvist.

LearnHarness (mobile) is an independent Kotlin Multiplatform reimplementation of those teaching ideas for Android and iOS. It shares no source with that repository. The desktop app remains the reference for the method: probe, plan a minimal path, teach one reasoning step at a time, check each step, then keep what landed in a knowledge graph.

The theory behind the desktop tutor is in that repo at `docs/teaching-methodology.md`. Its teaching prompts live under `src/agent/prompts/`. This app’s shorter prompts are in `shared/src/commonMain/kotlin/com/esum/learnfarmore/agent/TeachingPrompt.kt` and `PracticePrompt.kt`.

## Token use

The desktop app spends a lot of engineering on context cost. This app copies only the small pieces that fit a phone session.

| Desktop (`docs/compaction-accounting.md` and related settings) | This app |
| --- | --- |
| Compaction summarizes older turns and keeps a recent tail | Not implemented. Teaching history is sent in full after the probe handoff. |
| Prompt-cache retention (short / long) and a session cost / cache-hit meter | Not implemented. |
| Strong, Cheap, and Vision model slots | One model per provider. |
| Side questions kept short so they do not bloat the lesson | Not implemented. |
| Graph extraction in token-budgeted batches | Extraction runs after every 3 passed checks, or when the plan is done, and only on messages not yet extracted (`GraphExtractor`). |
| | After probing, the teacher sees a summary, not the probe chat (`Session.modelMessages`). |
| | The system prompt includes at most the latest 120 graph propositions. |
| | Style instructions ask for short phone messages. Anthropic output is capped at 4096 tokens. |

## Depth of teaching

The desktop tutor is told to plan as deep as the subject needs, probe with a binary search toward the learner’s edge, prefer Socratic steps when the learner can reason, and raise practice difficulty after clean success.

This app has the same shape in a shorter form:

- Probe until both “what they hold” and the concrete goal are clear, then hand off (`probe_done`).
- Plan the smallest set of steps. Skip what they already hold and anything the goal does not need.
- One reasoning step at a time, a check after each step, repair before building further.
- Foundations stated plainly when an idea cannot be derived. Optional prediction before the explanation.
- Confidence on every answer. A correct guess is not treated as held.
- Practice poses problems that do not name the target idea, with one hint after a miss.

The prompts now carry a short form of the desktop depth rules. The probe starts near the hard end of the goal and jumps up after a confident, well-reasoned answer. Teaching is Socratic when the learner can reason to the step, and a check prefers a new case. Practice moves one notch harder after a confident success with no hint, and one notch easier after a miss or a hint. There is still no editable prompt override, no research or demo tools, and no stored difficulty notch. The model follows these rules from the prompt. A harder lesson still starts with a harder goal.
