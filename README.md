# FOCUS Android

Native Android reading lab. Early interactive alpha, Russian UI.

- Immersion: self-paced pages, adjustable type size and saved position.
- Focus: single-word RSVP with a fixed red recognition point, normalized adaptive timing, optional 15-second breaks at paragraph boundaries, adjustable WPM and sentence rewind.
- Hybrid: switch between pages and RSVP at the same word position.
- Study: local notes and free recall for a book.
- Reading Lab: independent demonstration passage and comprehension questions with "Не помню" and confidence categories. Open recall is exported for human review, not auto-graded.
- Library: UTF-8 TXT import through Android's document picker and pasted text; local progress and session statistics.

Android 8.0+ (API 26), native Java/Android Views, no WebView, no Internet permission, no analytics or account required. Texts, notes and results remain in app-private storage unless exported by the user. No personal manuscript or experimental records are included in this public repository.

## Build
JDK 17, Android SDK 35, Gradle 8.9:
```sh
gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```
APK: app/build/outputs/apk/debug/app-debug.apk

## Status / next steps
This is an alpha, not a validated reading intervention. Real-device UI/timing checks are required. Initial import is TXT/paste only. EPUB/DOCX/PDF, full 4-open/16-closed research batteries, partial recall scoring, delayed recall, and durable export/backup remain future work.

## Alpha 03
The service menu exports and restores a local versioned JSON backup of books, notes, position, settings and up to 500 reading sessions. Restore replaces the current library only after validation and staging. Backup files are not encrypted; keep them private. Diagnostics are stored locally and shared only by explicit user action. Session checkpoints are persisted every 25 RSVP words, when changing pages and on backgrounding; recovery after abrupt termination can lose the last checkpoint interval. The RSVP timing and reader layout are unchanged.

## Alpha 04 — visual refresh
Native dark UI inspired by the FOCUS in-chat prototypes: red O wordmark, app icon, mode cards, library progress, statistics cards and Reading Lab cover. The RSVP word positioning, timing, font-fitting and break algorithm are unchanged. This is a visual/stability preview; it does not introduce new import formats or a full research battery.

### Permanent signing status
The CI workflow supports a PKCS#12 signing store (alias focus) from repository Actions secrets FOCUS_SIGNING_P12 and FOCUS_SIGNING_PASSWORD. These must be provisioned by the repository owner via Settings → Secrets and variables → Actions. Keep the signing store and password in secure private storage; never commit them. A signed artifact is emitted only when both secrets are present. Until then debug previews have different certificates, and installing over an earlier debug build is not guaranteed. Export a backup from Alpha 03 or later before uninstalling. A permanent signing key cannot retroactively match a previous debug key.

## Alpha 05 — adaptive launcher icon
Android 8+ adaptive launcher icon, with independent full-bleed graphite background and foreground wordmark inside the adaptive safe area. Android 13+ monochrome layer supports themed icons on compatible launchers. Both icon and roundIcon use the adaptive resource. Reader and reading engine are unchanged.

## Alpha 06 — importable Reading Lab packages
Use Reading Lab → Импорт задания JSON. See examples/lab-example.json. UTF-8 JSON with format "focus-lab", version 1, stable id, title, optional text, reading settings (mode Focus/Immersion, wpm 200–550 step 25, autoBreaks boolean), and 1–100 questions. Open questions must precede choice/survey items. Choice questions have category memory/understanding, options, and a zero-based correctIndex; unknown and confidence are supplied by the app. Survey items have options but no correct answer. Empty text creates a questionnaire without reading. Open answers use ordinary Android editable text fields and support keyboard dictation if the installed IME supports it. The app does not request microphone access or store audio. Imported packages and quiz drafts are local; completed answers are exported as focus-lab-result JSON. The latest result is retained; export each result to preserve it. Quiz answers and current open text resume, but interrupted reading restarts. Existing library backup does not include imported lab packages or their drafts; retain original JSON files and export results separately. The JSON is data only, not executable code. Correct answers are hidden in the UI until completion, not encrypted in the file.

## Alpha 07 — persistent Reading Lab
Reading Lab now archives completed JSON results (including the built-in demo and the most recent Alpha 06 result), supports individual result and history-bundle imports, and compares modes using question-weighted scores and time-weighted speed. Missing metrics are excluded from their own denominator. Historical summary files may omit individual answers. The UI shows that limitation. Personal historical data is not committed to this repository.

The import format for a batch is {"format":"focus-lab-history","version":1,"results":[...]} where each result uses focus-lab-result version 1. Stable result IDs prevent repeated imports; conflicting IDs are rejected. Reading checkpoints preserve position, elapsed counters, current speed, and break schedule every 25 words, on page changes and backgrounding. Resuming begins paused in RSVP. The latest interval may be lost after a sudden crash. Time outside the app between saved reading sessions is excluded from reconstructed elapsed time; interruptions can affect experimental validity. Lab reading statistics are kept in Lab results rather than the ordinary reading-session archive. Quiz drafts preserve selected choices, confidence and partial recall as well as open text.

Reading Lab → Резервная копия Reading Lab exports a separate private, unencrypted JSON backup of imported assignments, unfinished trials and result history. Restore merges with existing data and rejects conflicts. It does not replace the ordinary library backup. Bounded to 24 MiB and 1000 archived results. Large archives may take time on mobile. No personal data is sent to GitHub. Results do not establish clinical or causal conclusions. Delayed recall scheduling and automatic assessment of open text remain future work.

The RSVP engine, word drawing and playback timing are unchanged. The permanent APK signature is still required for in-place upgrades; do not uninstall a prior version before exporting any available backup and reports.

## Alpha 08 — library
Import TXT, EPUB (unencrypted reflowable spine), FB2 (main body), DOCX (main document paragraphs and heading styles), and text-layer PDF (page navigation). Imports stay on device. Embedded raster covers are used when available in EPUB/FB2, otherwise a generated format tile is shown. Author/title metadata, editable collection, sorting, title/author filtering, literal in-book search (up to 100 matches), section navigation, bookmarks with short quotes and notes, and share/delete actions are supported. Existing books remain compatible; their metadata can be edited. The ordinary library backup preserves new fields. Reading Lab backup is still separate.

Import bounds: 32 MiB source, 64 MiB total decompressed ZIP, 5 MiB UTF-8 extracted text, 2000 sections/pages. No archive files are written to arbitrary paths. EPUB DRM/encryption, scanned PDFs/OCR, password-protected documents, FB2.ZIP, complex layout, embedded media, exact page fidelity, PDF outlines and DOCX footnotes are not supported. PDF extraction uses PDFBox-Android 2.0.27.0; HTML/XML conversion uses jsoup 1.18.3. Format conversion is text-first, not a document renderer. Device tests are required for PDF extraction and UI. RSVP engine, timing and word rendering unchanged.

## Alpha 09 — personal reading profiles
Three independently editable presets: Classic, Fiction and Study. Service → Профили чтения selects and edits them; the reader's Книга menu switches profiles and enters full screen. Presets store speed, page size, RSVP maximum font size, RSVP typeface, reading surface theme, accent, center guides, adaptation strength and break interval/duration. Personal profiles are included in library backups. Reading Lab uses the classic rhythm and task-defined speed/rest switch independently; personal preferences are not overwritten by experiments.

The original ReadingEngine is unchanged. At 100% strength the scheduler calls the original duration function; 0% is uniform, and 100–200% interpolates toward normalized squared weights. All strengths preserve the theoretical mean speed; real timing depends on the device and pauses. The maximum word font is fitted once per view size to the longest word; changing orientation or profile can refit it. Full screen hides Android bars and the header, retains explicit pause/navigation and exit controls, and is available for normal reading, not controlled Lab tests. Profile switching pauses RSVP. Visual and lifecycle checks on actual Android are still required.

## Alpha 10 — reading coach and delayed recall

Reading Lab → Персональная программа provides separate fiction/study advice. Tag each completed result in its report and rate comfort (1–5) and fatigue (0–4); missing ratings remain missing. An optional assignment field "genre" accepts "fiction", "study" or "other". The local rule engine uses up to five recent distinct task IDs at the latest eligible nominal RSVP speed, with actual WPM within 20%, at least 8 closed questions and at least two questions in each category per task. It does not treat ordinary reading WPM as an RSVP target. New reports record speed changes even if the original speed is restored. Historical reports with only initial/final speed cannot detect intermediate changes. At least three qualifying tasks are needed; task IDs proxy for distinct texts, not verified equivalent difficulty. More data may be necessary. Scores are question-weighted. A trial increase of 25 WPM requires at least 80% (fiction) or 85% (study) in all three score measures, all comfort/fatigue ratings, average comfort >=4 and no high fatigue. Low scores or high fatigue/low comfort support a trial decrease of 25 WPM. Delayed scored recall can block an increase. These are conservative product heuristics, not validated clinical/scientific thresholds or estimates of an optimum. The user must explicitly apply a recommendation; manual controls and ReadingEngine remain unchanged. The next training cycle is generated per genre from the current evidence.

After a new completed reading assignment, a deterministic linked follow-up package is created with dueAt = completion + 24 hours. Optional "delayedQuestions" follows the same question schema as "questions" and can contain distinct open/closed questions; absent it, three free-recall prompts are generated without original text. Delayed checks are accessible only when due and archived separately (not included in immediate score aggregates). Actual elapsed hours are shown. Prior feedback/re-reading, text differences and a late retest can confound results; open recall is not automatically graded. Historical summaries without the original task cannot reconstruct delayed questions. In-app scheduling only, no notification or background alarm yet. Lab backups include delayed packages, their drafts, results and rating metadata; no personal history is uploaded. Old backups remain supported. Device/lifecycle testing still required.

## Beta 01 preview — stabilization and reminders

Opt in from Reading Lab → Отложенная память. Android 13+ asks for notification permission. The app uses inexact local alarms, with rescheduling after launch, reboot and clock change; no exact-alarm permission, network access or private reading details in notifications. Delivery can be delayed by Android battery policies or force-stop. Completed trials are excluded and each pending trial is notified once. The date at which a test unlocks remains independent of the alarm. Detailed immediate answers are hidden by default while a delayed test is pending; showing or exporting them can bias recall.

The preview debug APK has package io.github.stellmoire.focus.beta and label FOCUS Beta so it can be installed alongside prior Alpha releases without uninstalling them. Storage is separate: export/import library and Reading Lab backups as supported by the old version. Alpha 06 only exports the latest Lab result separately and does not have the full Lab backup feature. Preview builds use the CI debug signature, which may change between builds. Do not rely on in-place upgrades for this preview; retain private backups. The normal release package and optional persistent-signing workflow remain unchanged. No signing key is committed. This is a beta candidate, not a fully device-validated production release.

Device acceptance checklist: import five formats, read/pause/resume each mode, change speed/theme/profile, use full-screen and exit, create bookmarks, restore library to a fresh beta install, import old Lab reports, restore incomplete Lab trial and finish it, check delayed test gating and notification permission, complete a real 24-hour follow-up, and verify manual speed control. Automated tests cover parser, timing, archive, coach and reminder planning, not Android notification delivery or on-device UI.

## ATLAS Literature exchange
Reading Lab accepts an assignment file or explicitly pasted JSON. The app does not read the clipboard automatically. Optional focus-lab v1 field `recallPolicy` accepts `standard` (default, existing behavior) or `none` (no automatic delayed exercise; cannot be combined with delayedQuestions). A questionnaire without reading text never creates delayed recall. Detailed answers are hidden only if the corresponding delayed package actually exists and is not completed. Existing experiments and reading engine are unchanged. ATLAS can use its own optional recall and import the existing result file or copied JSON. No network permissions, signing or library storage changes.

### Контекстный словарь
Reading Lab v1 принимает необязательный массив `glossary` из максимум 200 статей с полями `term`, `label`, `definition` (200/200/1000 символов). В обычном и полноэкранном режиме чтения кнопка «Словарь · объяснить слово» доступна без сети; в Immersion можно выделить слово и выбрать «Объяснить». Активный таймер останавливается на время выбора и словарного диалога, RSVP возвращается на паузе. Личный словарь (до 500 слов) сохраняется локально и доступен с главного экрана. Пока не включён в существующие JSON-резервные копии; не удаляйте приложение без отдельного сохранения нужных заметок. Запрос помощнику показывает короткий фрагмент текущей страницы только при совпадении запроса, требует явного выбора приложения или копирования. Gemini может отсутствовать среди получателей, тогда используйте копирование. Сетевые права и подпись не менялись.
