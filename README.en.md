*[Français](README.md) · **English***

# InkTone

**An Android ebook reader with neural text-to-speech that highlights every word as it is spoken — and works entirely offline.**

[![CI](https://github.com/issa14/InkTone/actions/workflows/ci.yml/badge.svg)](https://github.com/issa14/InkTone/actions/workflows/ci.yml)
[![MIT licence](https://img.shields.io/badge/licence-MIT-blue.svg)](LICENSE)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-brightgreen.svg)](#requirements)
[![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF.svg)](https://kotlinlang.org)

<p align="center">
  <img src="docs/assets/narration.gif" alt="The sentence being read is highlighted, and each word as it is spoken" width="560">
  <br>
  <em>The highlight follows the voice, word by word.</em>
</p>

| Reading | Books | Narration | Reading calendar |
|:---:|:---:|:---:|:---:|
| ![Reading tab: current book, daily goal, recent books](docs/assets/reading-home.png) | ![Books tab](docs/assets/library.png) | ![Narration with word-level highlighting](docs/assets/narration.png) | ![Calendar of reading days](docs/assets/calendar.png) |

---

## What it is

InkTone reads your ebooks — EPUB, PDF, DRM-free Kindle, documents — and reads them **out loud**, with a neural voice running on the device and a highlight that stays in step with it, word by word.

Everything works without a connection: importing, reading, speech synthesis. Online services exist, but they are optional and off by default.

The project is built French-first — voices, interface, sentence segmentation — and also reads books in English, with an interface available in English.

## Features

**Read**
- EPUB, PDF, plain text and CBZ comics; FB2, DRM-free Kindle, Word, ODT, RTF, HTML and Markdown converted to EPUB on import
- Import from any folder on the device
- Continuous scrolling or paged mode, two-page spread in landscape
- The book's own layout honoured: embedded fonts, indents, lists, tables, writing direction; TTF and OTF fonts can be imported
- Adjustable text size, line height, margins, typeface and reading theme
- Reader-only brightness, independent of the system setting
- Bookmarks, annotations and highlights, full-text search, table of contents
- Adjustable tap zones, orientation and edge-swipe brightness
- Free character-level selection; "Define" in a pop-up, with offline dictionaries to download, or in the app of your choice; "Ask AI" hands the passage to your installed assistant
- Vocabulary notebook: the words you looked up, their sentence and spaced reviews
- Footnotes open in a pop-up, without leaving the page
- PDF: continuous scrolling or a two-page spread in landscape, chosen per book; a Text mode that reflows the content; built-in outline and thumbnails to jump to a page; text selection and highlighting; the file's own annotations shown

**Listen**
- On-device neural synthesis (Sherpa-ONNX) with **per-word timestamps**, so the highlight is genuinely synchronised — never interpolated
- Books in French or English: each book's language picks its voice, sentence segmentation and hyphenation
- Android system voices as a fallback; optional online Edge voices (France, Belgium, Switzerland, English and multilingual) for those who enable them
- Adjustable speed, voice pitch for system and Edge voices
- Custom pronunciation rules, whole-word if needed
- Narration continues with the screen off, controllable from the notification and the lock screen
- Sleep timer, or end of chapter
- Home-screen widget, Quick Settings tile and launcher shortcuts to resume without opening the app

**Organise**
- Four tabs: **Reading** (current book, daily goal, recent books), **Books**, **Notes**, **More**
- Series screen with progress and a per-volume view; genres, favourites, pinning
- Editable title, authors, series and volume; multiple selection
- Free notes, attached to a book or not, with quoted passages; annotations exported as HTML or Markdown, passages shared as an image
- Personal labels; a watched folder whose new books are imported automatically
- Filters, sorting and three display layouts
- OPDS catalogues (1 and 2) and websites to discover and import new books

**Track**
- Visual reading time and listening time counted separately
- Day streak, daily goal
- Calendar of reading days and a log of sessions
- Reading speed, per-book statistics, CSV and JSON export

**Comfort**
- Eye-rest reminder
- An accessibility preset that adjusts size, layout and contrast in one move
- Local backup and restore; optional Google Drive sync

## Installation

**Version 1.1.4 is available: [1.1.4](https://github.com/issa14/InkTone/releases/tag/v1.1.4)** — a signed APK that installs over earlier versions without losing the library. No Play Store listing yet.

Two things to know about this version: Google Drive sync unlinks itself after 7 days (the OAuth consent screen is still in "Testing" state on Google's side; this will be lifted before publication), and the APK only runs on `arm64-v8a`.

Otherwise, see [Building from source](#building-from-source).

### Requirements

| | |
|---|---|
| Android | 8.0 (API 26) or later |
| CPU | **`arm64-v8a` only** — the native speech code is built for that architecture alone. 32-bit devices and x86 emulators are not supported. |
| Storage | ~65 MB for the app, plus any neural voices downloaded separately |
| Connection | needed only to download a voice or a dictionary, browse an OPDS catalogue, or sync |

## Voices and models

Speech models are **not bundled with the app**: they are downloaded on demand from the settings screen ([ADR-018](docs/adr/ADR-018-voice-model-distribution.md)). The app remains usable without them, using Android's system voice.

Their licences are separate from the code's and **apply to any redistribution**:

| Model | Role | Licence |
|---|---|---|
| `fr_FR-siwis-medium` (Piper VITS) | French speech synthesis | **CC-BY-4.0**, attribution required |
| NeMo FastConformer CTC (NVIDIA) | forced alignment for word-level timing | **CC-BY-4.0**, attribution required |

If you distribute a build of InkTone, these obligations are yours. The reasoning behind these models — and the documented rejection of alternatives with disqualifying licences — is in [ADR-022](docs/adr/ADR-022-kokoro-tts-engine-piper-alternatives-rejected.md) and [ADR-031](docs/adr/ADR-031-licence-de-la-voix-francaise-upmc.md).

## Privacy

- **Nothing leaves the device by default.** Speech synthesis, reading and importing are all local.
- **No blanket storage access.** Files go exclusively through the Storage Access Framework; the `MANAGE_EXTERNAL_STORAGE` permission is absent, and CI checks that on every commit.
- **The app sends no crash reports**: no analytics or tracking SDK is bundled.
- **Online services are optional and disabled**: sync, OPDS catalogues, cloud voices.

The **local backup is end-to-end encrypted**: AES/GCM with a key derived through PBKDF2 from a password only you know. It is stored nowhere — **a lost password makes the backup permanently unreadable**, including to you.

A full account of what is collected, sent and stored is in the [privacy policy](PRIVACY.md) (in French).

## Project status

Version `1.1.4` was published on 26 December 2026 ([v1.1.4 release](https://github.com/issa14/InkTone/releases/tag/v1.1.4)), after `1.1.3` on 25 December, `1.1.2` on 20 December, `1.1.1` on 13 December, `1.1.0` on 3 December and `1.0.0` on 12 September 2026. The full list of changes is in the [changelog](CHANGELOG.md) (in French).

Known and accepted open points:

- **Instrumented tests do not execute in CI.** Room migrations, DAOs and Compose accessibility require an emulator or a physical device; they are run and verified manually before every sensitive merge. CI does **compile** them (the `assembleDebugAndroidTest` step), which keeps them runnable, and covers the build, JVM tests, architecture rules and the regression guards.
- **The OAuth consent screen for Google Drive sync is in "Testing" state** on Google's side: refresh tokens expire after 7 days there. Moving it to Production is planned before the Play release.
- **The Edge voices rely on an unofficial Microsoft API** ([ADR-024](docs/adr/ADR-024-edge-tts-optional-cloud-engine.md)). Never chosen by default, they may stop working without notice; some voices in the catalogue are already no longer rendered by the service. They are left out of the `play` variant published on the Play Store ([ADR-035](docs/adr/ADR-035-variante-play-sans-edge.md)).

This repository enforces a strict rule: no document claims a feature is finished without the commit, file or test that proves it. To find out where things actually stand, read the code and `git log` — never a summary.

## Building from source

> **Do this first.** `app/libs/sherpa-onnx-1.13.4.aar` is required to build but **is not versioned**. Rebuild it from the [sherpa-onnx v1.13.4 Android archive](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v1.13.4) using [`docs/legal/ESPEAK_NG_GPL_SOURCE.md`](docs/legal/ESPEAK_NG_GPL_SOURCE.md), then place it at that path.

```bash
git clone https://github.com/issa14/InkTone.git
cd InkTone
# drop app/libs/sherpa-onnx-1.13.4.aar in place (see instructions above)
./gradlew build          # compile, unit tests, architecture rules
./gradlew :app:installCompleteDebug
```

JDK 17 required.

`local.properties` (sync OAuth) is optional: without it the build stays green and Google Drive sync disables itself cleanly.

Useful commands:

```bash
./gradlew :domain:test                            # domain tests only
./gradlew :<module>:checkArchitectureRules        # one module's rules
bash scripts/check-no-emoji.sh                    # iconography guard
bash scripts/check-no-manage-external-storage.sh  # permissions guard
```

## Architecture

Multi-module Clean Architecture, MVI presentation, one immutable state per screen.

```
Presentation → Application → Domain ← Data ← Infrastructure
```

The `domain` module depends on neither Android, nor Room, nor Compose, nor any other module in the project. **This is not a review convention: every module applies a plugin that wires `checkArchitectureRules`, and a forbidden dependency fails `./gradlew build`.**

Stack: Kotlin, Jetpack Compose (Material 3), Readium, Sherpa-ONNX / ONNX Runtime through JNI, Room, Hilt, Media3.

The details — module breakdown, domain model, TTS pipeline — live in the Blueprint, which is authoritative. It is deliberately not summarised here: two sources would eventually diverge.

## Documentation

Project documentation is written in French.

| For | Go to |
|---|---|
| The architecture invariants (in French) | [`docs/blueprint/BLUEPRINT.md`](docs/blueprint/BLUEPRINT.md) |
| Architecture decisions and the alternatives ruled out | [`docs/adr/`](docs/adr/) |
| Contribution conventions | [CONTRIBUTING.md](CONTRIBUTING.md) |
| What each version brings | [CHANGELOG.md](CHANGELOG.md) |
| How data is handled | [PRIVACY.md](PRIVACY.md) |

## Contributing

Read [CONTRIBUTING.md](CONTRIBUTING.md) before opening a pull request. The essentials:

- Commit messages **in French, imperative mood** (`Corrige…`, `Ajoute…`).
- Every architecture decision goes through an **ADR** in `docs/adr/` — never deleted; a superseded ADR moves to `Superseded` status.
- Every Room migration ships with its test **in the same commit**.
- `./gradlew build` must stay green: it includes the architecture rules.

## Licences

InkTone's code is distributed under the **MIT licence** (see [LICENSE](LICENSE) and [ADR-026](docs/adr/ADR-026-licence-mit-ouverture-du-code.md)).

**Not** covered by that licence: the sherpa-onnx Kotlin bindings (Apache-2.0), the icon sets (Material Symbols under Apache-2.0, Lucide under ISC), and the speech models downloaded at runtime, whose attribution and share-alike obligations apply to any distribution.

The full detail is in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) — **read it before redistributing**.
