# How Margin is built

A short map for people reading the code. *Why* Margin works this way (the data model, the rules that keep notes safe, permissions) is in [PRD.md](PRD.md).

## The big picture

```
 Reading app ──(Android's assistant hand-over: app, link, screenshot, screen text)──▶ Margin
                                                                                       │
                       private storage (outbox) ◀── saved here first ──────────────────┤
                                                                                       ▼
                                                                    Documents/Margin/<article>/<note>.md + .png
                                                                                       │
                                                          sync app (e.g. Syncthing) ◀──┘──▶ laptop folder, Obsidian
```

Margin only ever writes one folder of plain files. Everything else (the overview, the index) is rebuilt from those files, so the files always win.

## Two modules

### `core/`: plain Kotlin, no Android

All the logic that decides what goes into a note file lives here, tested with JUnit on your computer (`./gradlew :core:test`).

| Area | Files |
| --- | --- |
| **Note format:** reading and writing a note without changing anything you wrote | `NoteDocument`, `Frontmatter`, `CaptureParts`, `Lines`, `MarginFormat`, `Ulid` |
| **Where a capture goes:** grouping into articles; folder and file names | `CapturePlanner`, `Grouping`, `Naming`, `SourceApps`, `UrlCleaner` |
| **Saving safely:** outbox first, then written whole, re-read and fingerprint-checked before replacing | `Outbox`, `CaptureSaver`, `CaptureWriter`, `NoteStore` |
| **Edit, move, delete,** and the 30-day bin | `NoteEditor`, `Bin` |
| **The folder and the overview:** scanning notes, the index's interface, conflict copies shown once | `NotesFolder`, `NoteIndex`, `Overview`, `ArticleView` |
| **Sync conflicts:** merging two versions of a note capture by capture, and asking only when a text differs | `SyncMerge`, `ConflictMerger` |
| **Setup and notices:** the checklist's rules and texts | `SetupChecklist`, `SetupMemory`, `WaitingNotice`, `SummonCheck` |
| **Feedback** on Margin itself | `Feedback` |

### `app/`: the Android app

| Package | What it does |
| --- | --- |
| `capture` | `MarginAssistantService` (Margin as the digital assistant) and `CaptureSession`, which receives Android's hand-over and shows `CaptureBar` above the keyboard. `CaptureContext` turns the hand-over into source, link, screenshot (status bar cropped, black ones dropped, none for apps on the no-screenshot list) and screen text. `ShareActivity` is "Share to Margin" |
| `home`, `overview` | The Compose screens: home with the article list, setup, bin and "before you switch phones"; the article screen with edit, move, delete and sync-conflict choices. `Opener` opens a note's link (web links only) or its source app |
| `index` | `SqliteIndexStore`: the index (a copy the overview reads; search will use it later) in Android's SQLite, in private storage, rebuilt from the files |
| `setup` | Live checks of phone settings (`PhoneChecks`, `SpeechCheck`), the fix buttons (`Fixes`), and the reminder after a system update (`BootReceiver`) |
| `waiting` | Background retries of notes that couldn't reach the folder (`RetryWorker`, via WorkManager) and their notification |
| `feedback` | The Feedback layer: pick a part of the screen, write, save into `_margin-feedback/` |

`Margin.kt` wires it together: the notes folder `Documents/Margin`, the outbox, the bin, the merger and the index, all in one place.

## Things worth knowing

- **No internet permission,** on purpose: see [PRIVACY.md](../PRIVACY.md). Don't add dependencies that need it.
- **Android behaviour is tested on a real phone,** not assumed. Comments that say "proven on the A55" mean exactly that. On other phones, it is unknown until someone tests it.
- **The release build** is shrunk by R8, and informational log lines are stripped (`app/proguard-rules.pro`).
- **Signing:** without the maintainer's `~/.margin/keystore.properties`, debug builds use Android's debug key and release builds come out unsigned. See `app/build.gradle.kts`.
