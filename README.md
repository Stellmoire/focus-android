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
