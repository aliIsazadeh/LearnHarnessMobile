# One-Card Focus Mode, Haptics & Rich Text Rendering (plan)

Status: planned. Suggested branch: `feat/focus-mode-and-rich-text` (from `main`).

## 1. Goal

Make reading and answering on a phone feel crisp, distraction-free, and readable for technical subjects:

1. **One-Card Focus Mode** (v2 from `docs/roadmap-plan.md`): show one explanation or active question card at a time in `LessonScene` with a sticky bottom action bar and subtle haptics, while keeping existing `CARDS` and `CHAT` modes available.
2. **Rich Markdown & Code Rendering**: format teacher explanations and question prompts with bold, italic, inline code, fenced code blocks (monospace + horizontal scroll + copy button), and bullet/numbered lists—without pulling heavy platform-specific dependencies.

## 2. What already exists (reuse, do not rebuild)

| Need | Already in the code |
| --- | --- |
| Display mode toggle | `SessionDisplayMode` (`CHAT`, `CARDS`), `SessionModeSwitch` (`ui/session/components/SessionModeSwitch.kt`) |
| Lesson scene & slice | `LessonScene.kt` (`session.transcript(json, run)`), `SessionCardList.kt`, `QuestionStepCard.kt` |
| Local MCQ grading | `LearnerAnswer.correct`, `answerFeedback()` (`ui/session/AnswerFeedback.kt`) |
| Theme tokens & typography | `Theme.kt` (5 theme styles + 8 accents + `fontSize.scale`) |
| UI logic tests | `TranscriptAndLayoutTest`, `SessionViewModelAndDualModeTest`, `ThemeTokensTest` |

## 3. Gaps

1. `SessionDisplayMode` only has `CHAT` and `CARDS` (both are vertical scrolling feeds). There is no one-card-at-a-time Focus Mode.
2. No haptic feedback on MCQ selection, instant verdict, or step completion.
3. Teacher messages and question prompts render via plain `Text(text)` — markdown `**bold**`, `` `code` ``, fenced code blocks, and lists show raw syntax characters.

## 4. Design & Decisions

### A. Rich Text Renderer (`ui/components/RichText.kt`)

- Build a pure-Kotlin block + inline parser in `commonMain` (zero external libraries, 100% unit-testable):
  - **Block types** (`sealed interface RichBlock`):
    - `Paragraph(text: String)`
    - `CodeBlock(language: String, code: String)` (fenced with ```` ``` ````)
    - `BulletList(items: List<String>)` (`- ` or `* `)
    - `NumberedList(items: List<String>)` (`1. `, `2. `, ...)
    - `Heading(level: Int, text: String)` (`#`, `##`, `###`)
  - **Inline formatting** (`parseInlineMarkdown(text, colors): AnnotatedString`):
    - `**bold**` → `FontWeight.SemiBold` / `Bold`
    - `*italic*` or `_italic_` → `FontStyle.Italic`
    - `` `inline code` `` → `FontFamily.Monospace` + subtle `surfaceVariant` background highlight
  - **CodeBlock UI**:
    - Rounded `Surface(color = colors.surfaceVariant)` with optional language label, `Copy` icon button (`LocalClipboardManager`), and horizontally scrollable `FontFamily.Monospace` text.
  - **Unclosed fences while streaming**: if a fenced code block has no closing ```` ``` ```` yet, treat the rest of the text as an open `CodeBlock` so streaming never flickers raw backticks.
- Wire `RichText` into:
  - `TeacherExplanationBlock` (`SessionCardList.kt`)
  - `ActiveQuestionCard` / `AnsweredQuestionCard` prompt text (`QuestionStepCard.kt`)
  - Teacher bubbles in `TranscriptList` (`SessionScreen.kt`)
  - Debrief summary / strengths / gaps (`DebriefScene.kt`)

### B. One-Card Focus Mode (`SessionDisplayMode.FOCUS`)

- **Data model** (backward-compatible):
  - Add `FOCUS` to `SessionDisplayMode` (`FOCUS`, `CARDS`, `CHAT`). Keep existing default or let users pick in Settings and in `SessionModeSwitch`.
- **Focus Mode paging logic** (pure helper in `ui/lesson/FocusDeck.kt`, unit tested):
  - Group the run's `TranscriptItem`s into focus cards:
    - Each `TranscriptItem.Teacher` explanation paired with its following `TranscriptItem.Asked` (or standalone if no question yet), OR individual cards so each screen has one clear focal point.
    - Recommended: **one card per item** (explanation card → question card → next explanation/repair card), auto-advancing to the latest card when a new item arrives, with simple `< Previous` / `Next >` pill navigation and a compact card counter (`2 / 4`) so learners can always glance back at the explanation while answering!
  - Sticky bottom area:
    - When viewing an earlier explanation card: primary **Next** button to jump to the active question.
    - When viewing the active question card: `AnswerDock` (choices / input + confidence selector + **Check / Submit** button).
    - When viewing an answered MCQ with instant verdict: feedback banner + **Next** (or loading indicator if waiting on teacher).
- **Haptic feedback**:
  - Use Compose `LocalHapticFeedback.current` (`HapticFeedbackType.TextHandleMove` / `LongPress` — works on both Android and iOS in Compose Multiplatform):
    - Subtle tick on confidence / option selection.
    - Confirmation pulse on answer submission and step debrief arrival.

## 5. Risks & Mitigations

| Risk | Mitigation |
| --- | --- |
| Custom markdown parser mangles edge cases (e.g. underscores inside `snake_case` identifiers) | Only trigger `_italic_` on word boundaries; prefer `*italic*` and `**bold**`; add thorough unit tests with code identifiers, math expressions, and nested formatting. |
| Learner forgets the explanation while on the question card in Focus Mode | Keep a 1-tap "Back to explanation" / `<` pill at the top of the card, or attach the immediately preceding teacher explanation in a collapsible "Context" chip on the question card. |
| Three modes in `SessionModeSwitch` feel cramped on narrow screens | Use a compact 3-segment `SingleChoiceSegmentedButtonRow` with concise labels (`Focus`, `Cards`, `Chat`). |

## 6. Phases (each ends green: `./gradlew :shared:testAndroidHostTest`)

1. **Rich text parser & tests.** Implement `parseRichBlocks` and `parseInlineMarkdown` in `ui/components/RichText.kt` with unit tests covering code fences, unclosed fences, inline code, `snake_case`, bold/italic, and lists.
2. **Wire `RichText` into session & debrief UI.** Replace plain `Text` in teacher explanations, question prompts, and debrief cards; add copy-to-clipboard on code blocks.
3. **Focus Mode logic & UI.** Add `SessionDisplayMode.FOCUS`, pure `FocusDeck` state/paging helpers with unit tests, `FocusLessonView` composable in `LessonScene.kt`, and update `SessionModeSwitch` + Settings.
4. **Haptics & animations.** Add `AnimatedContent` slide transitions between focus cards and `LocalHapticFeedback` on interactions.
