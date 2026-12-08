# Margin

**Jot down a thought about anything you read on your Android phone, without leaving the page.** Hold the side button, type, press back: you're still in the article. Margin saves your note with the app, the link, the time and a screenshot, as a plain markdown file in a folder you own.

**No internet permission, no account, no cloud.** Your notes never pass through anyone's server, and they open in Obsidian or any text editor.

<!-- TODO: a 10–15 second GIF here: reading an article, side button, the note bar, typing, back, the note open in Obsidian.
     Use a test article and no private apps. Save as docs/media/demo.gif. -->
<!-- ![Margin in action](docs/media/demo.gif) -->

> **Status: early.** Used daily, but tested on one phone only (Samsung Galaxy A55, Android 17). Needs Android 14 or newer. Read [Is it for you?](#is-it-for-you) before installing.

## Why

Most thoughts you have while reading on your phone are lost. Writing one down means leaving the article, finding a notes app, and pasting a link that loses the place you were at. Highlights stay stuck inside each reading app, and bookmarks keep the link but not the thought.

Margin keeps **your thought, the link, the place and a screenshot together**, in a file that's yours. You can read it on the phone, in Obsidian on your laptop, or with any text editor.

## What it does

- **Summon it over any app.** Margin is your phone's digital assistant, so holding the side button opens a small note bar on top of what you're reading. The article stays visible and keeps scrolling behind it.
- **Write and go.** The cursor is already in the note field. Send, add another note if you like, then press back to return to exactly where you were.
- **Context comes along by itself:**
  - the app you were reading in;
  - the time;
  - the link, when the app shares one (browsers do; some news apps don't);
  - a fresh screenshot for every note.
- **Share a link to Margin** from apps that don't give the assistant a link. It opens the same note bar.
- **One note per article.** Notes on the same article are kept together in one markdown file, each with its own screenshot.
- **An overview on the phone:**
  - your articles, newest first;
  - each article's notes;
  - edit, move and delete;
  - Undo, and a 30-day "Recently deleted" with Restore.
- **Private screens stay private.** Notes made over common banking, payment, investing, government, login, password-manager and insurance apps get no screenshot. The status bar is cropped off every screenshot.
- **Works offline, syncs with [Syncthing](https://syncthing.net).** Edit a note on your laptop and the change shows up on the phone. When both sides changed the same note before syncing, Margin merges the two versions note by note. It only asks you when the same text was changed differently.
- **A setup checklist** shows every setting Margin depends on, whether it's right, and a button to fix it. Phone updates can quietly undo settings, so it re-checks each time.

**Not built yet** (see [Roadmap](#roadmap)): reading the text off screenshots, dictation, and search.

## What makes it different

- **No internet permission at all.** Margin itself *cannot* send your notes anywhere. Android enforces this, not a promise. Getting files to your laptop is your sync app's job.
- **Plain files, no lock-in.** Markdown with a small YAML header, the same format Obsidian uses. If you delete Margin, your notes stay exactly where they are.
- **No account, no cloud of ours, no tracking.**

## How it compares

| If you now… | What you lose | With Margin |
| --- | --- | --- |
| **Highlight in a reading app** | The highlight stays inside that one app, and only works in apps that support it | One place for notes from every app, in files you keep |
| **Bookmark or save the link for later** | The thought you had while reading | The thought, the link and a screenshot of where you were |
| **Switch to a notes app** | Your place in the article, and it takes long enough that you often don't bother | A few seconds, over the article, and back where you were |
| **Take a screenshot** | Your thought, and the link; it gets lost among your photos | Both, filed per article |

## What a note looks like

One folder per article, holding the note and its screenshots:

```
Documents/Margin/
└── 2026-11-04 example-com - 0832/
    ├── 2026-11-04 example-com - 0832.md
    ├── 083241-6D0F.png
    └── 091502-R8T0.png
```

```markdown
---
id: 01JC8Z3K7Q2M4V9T6B1R5X0H8N
margin_format: 1
title:
publication: example.com
source_app: Chrome
source_package: com.android.chrome
url: https://example.com/why-cities-need-trees
author:
published:
first_captured: 2026-11-04T08:32:41+01:00
last_captured: 2026-11-04T09:15:02+01:00
captures: 2
tags: []
---

## 08:32
<!-- capture: 01JC8Z4M2P8R1T5V7X9Y3B6D0F at 2026-11-04T08:32:41+01:00 -->

Shade lowers street temperature by up to 5 degrees? Compare with our street.

![screenshot](083241-6D0F.png)

## 09:15
<!-- capture: 01JC8ZB1C3E5G7J9K2M4P6R8T0 at 2026-11-04T09:15:02+01:00 -->

The maintenance cost argument is weaker than it sounds.

[Link to this spot](https://example.com/why-cities-need-trees#costs)

![screenshot](091502-R8T0.png)
```

The folder is named after the date, the website and the time of the first note. When you share a link to Margin instead, the page title it receives fills `title:` and replaces the time in the name. `author:` and `published:` are left for you to fill in.

The `<!-- capture: … -->` lines are invisible in Obsidian's reading view. Margin uses them to find each note, so you're free to add your own text, headings and tags around them: Margin leaves them alone.

## Is it for you?

Margin probably suits you if you read a lot on an Android phone, keep notes in Obsidian or plain files, and like owning your data. Before installing, know that:

- **It needs Android 14 or newer.** It has only been tested on a Samsung Galaxy A55. On other phones the summon gesture and battery settings differ, and some setup buttons open Samsung-specific screens.
- **It becomes your digital assistant.** Android allows one. If you use Gemini or another assistant through that gesture, Margin takes its place (the Gemini app itself keeps working).
- **It asks for "All files access",** so it can change notes your sync app brought in from the laptop. That's one reason it isn't on Google Play, which allows this permission only for a few kinds of apps, such as file managers.
- **It's sideloaded:** you install the APK from this page yourself.
- **A few setup texts quote Dutch menu names**, as the test phone shows them. English ones are on the roadmap.

## Install

1. **Download:** on your phone, open [Releases](../../releases), and under the newest release tap the `.apk` file in *Assets*.
2. **Install:** open the downloaded file. The first time, Android asks whether your browser (or file manager) may install apps; allow it. You can switch that off again afterwards.
3. **Check it's really from us** (optional, recommended).

   <details>
   <summary>How to check the signature</summary>

   The APK's signing certificate must have this SHA-256 fingerprint:

   ```
   CE:89:28:F6:C4:5A:F4:6B:27:D4:90:DC:2E:7B:6C:A2:0C:FA:3C:8E:B0:0A:0C:0C:29:29:B5:DF:32:AC:BC:FE
   ```

   Check it with `apksigner verify --print-certs margin.apk` (Android SDK). On the phone, apps such as [AppVerifier](https://github.com/soupslurpr/AppVerifier) do the same check. Each release also lists the APK's SHA-256 checksum.
   </details>

4. **Open Margin and follow its setup checklist:**
   - make Margin the digital assistant;
   - on Samsung, set "press and hold the side button" to the assistant;
   - allow All files access and notifications;
   - set battery to unrestricted.
5. **Sync (optional):**
   1. Install [Syncthing-Fork](https://f-droid.org/packages/com.github.catfriend1.syncthingfork/) from F-Droid on the phone, and [Syncthing](https://syncthing.net/downloads/) on your computer.
   2. Pair them.
   3. Share the phone's `Documents/Margin` folder.
   4. In that folder's settings in Syncthing, add the line `.*.tmp` under *Ignore Patterns*. Margin first writes each note to a temporary file with that kind of name; this keeps those half-written files from syncing.
   
   To save battery, Syncthing-Fork can sync on a schedule instead of all the time (*Run conditions → Run according to time schedule*).

## Questions

**Can I use it with Obsidian?** Yes; that's how it's used daily. Sync `Documents/Margin` to your computer and make that folder part of your Obsidian vault (or open it as a vault of its own). Notes, screenshots and links show up as normal. You can edit notes and add your own text and tags in Obsidian; the changes sync back, and Margin merges them with notes you made on the phone in the meantime.

**Do I need Syncthing?** No. Margin only writes a folder on the phone. Any app that syncs a folder works, or none at all if you only read your notes on the phone.

**Does it use much battery?** Margin itself does nothing until you summon it, apart from retrying a note that couldn't be saved yet. Syncing is your sync app's work; Syncthing-Fork can sync on a schedule to save battery.

## Stop using it

- **Get your old assistant back:** in Android's *Default apps* settings, choose another *Digital assistant app* (for example Gemini). On Samsung, check that the side button still opens the assistant you want.
- **Uninstall Margin** like any other app. Your notes in `Documents/Margin/` stay where they are, because they are your files. What Margin kept in its own storage (notes still waiting, the 30-day bin) is deleted; see [PRIVACY.md](PRIVACY.md#removing-margin-and-your-data).

## Build it yourself

You need a JDK (17 or newer) and the Android SDK (platform 37). The app builds with Java 17 and the core library with Java 21; Gradle downloads a missing one by itself.

```
./gradlew :core:test            # the core library's tests (JUnit, on your computer)
./gradlew :app:assembleDebug    # a debug APK, signed with Android's debug key
```

Every downloaded library is checked against `gradle/verification-metadata.xml`. See [CONTRIBUTING.md](CONTRIBUTING.md) for how the code is organised and how to propose changes.

## Roadmap

- **Text from screenshots:** read on the phone (ML Kit), shown as a quote under each note.
- **Dictation**, on the phone: English first, Dutch later.
- **Search and filters** across notes, quotes and tags.
- **Other phones:** setup that works beyond Samsung, and texts in English.
- **Margin on Windows:** the same note bar on the laptop, writing into the same folder.

## Privacy and security

- [PRIVACY.md](PRIVACY.md): what Margin stores, what each permission is for, and how your notes could still leave the phone.
- [SECURITY.md](SECURITY.md): how to report a security problem privately.

## Licence

Margin is free software under the [GNU General Public License v3.0 or later](LICENSE). You may use, study, change and share it. If you share a changed version, it must stay open under the same licence.
