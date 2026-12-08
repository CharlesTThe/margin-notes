# Margin — product requirements

Margin is a note bar for Android. While you read in any app, you summon it, type what you think (saying it comes with dictation, planned), and it saves your note with its source and a screenshot as a markdown file you own. This document describes version 1: what it does, how data moves through the system, and the rules that keep your notes safe.

**Status:** Margin is a personal project, built and tested on one phone: a Samsung Galaxy A55 on One UI 9.0 (Android 17). It uses only standard Android, so it should run on any Android 14+ phone, but other phones are not tested yet. Some setup screens are Samsung-specific.

## Problem and goal

People who read on their phone, in news apps, LinkedIn, newsletters and the browser, lose most of their reactions to what they read, because writing one down means leaving the article. Margin makes saving a thought take seconds without leaving the page, and keeps every thought tied to what prompted it.

**Version 1 works when:**

- Summoning the bar, writing one line and saving takes under 10 seconds, and you land back in the article exactly where you were.
- Every note carries its source app and time; most carry a screenshot; web pages carry their URL.
- No capture is lost: it is in its article's note on the phone the moment you save, and on your computer after the next sync. Until that sync, it exists only on the phone: a lost or reset phone takes it along.
- The notes are useful without Margin: any text editor or Obsidian can open them.
- You are still using it after four weeks of real reading, the point where most read-later tools are abandoned.

## Version 1 scope

Version 1 is capture plus an overview, on the phone only. Reading full articles inside Margin is deliberately out, because that is where every technical risk lives.

| Capability | Status | Why |
| --- | --- | --- |
| Summon a note bar over whatever app you are reading | Built | The core of the product |
| Type a note, with the cursor already in the note field | Built | An optional note gets skipped; a ready field gets used |
| A compact bar, a note field and a send button like a chat app's, sitting just above the keyboard, so the article stays readable and scrolls behind it | Built | A larger sheet covered almost the whole screen together with the keyboard |
| Send a note and keep the bar open, to add further notes on the same article; the phone's back button saves anything unsent and closes | Built | One article often prompts several thoughts, and one back press should close keyboard and bar together |
| Attach source app and time automatically | Built | The piece no existing app does |
| Attach the article's URL | Built, when the app offers it | Browsers do; many apps do not |
| Attach a screenshot of what you were reading, a fresh one for every note | Built | For apps that don't let you select text, the screenshot is the only record of what you read; a later note shows the part you scrolled to |
| Share an article's link to Margin | Built | Some apps hand the assistant no link, but they can share one; it opens the same bar. Shared text without a link is not taken |
| Screenshot privacy: status bar cropped off, black screenshots dropped, and a "no screenshot" list whose notes get no screenshot and whose screen text is not kept. The list is a broad default of banking, payment, investing, login, password-manager and insurance apps; messaging apps are deliberately not on it, so a thought about a chat can keep its screenshot | Built | Screenshots sync to your computer and their text becomes searchable |
| Overview: your articles newest first, each with its latest note and newest screenshot; an article's own screen shows its notes oldest first, each with its spot link, screenshot and quote | Built | Oldest first is the nearest Margin can get to the notes' place in the article |
| Open the source article from the overview | Built | Opens its URL (web links only), or the source app when there is no URL |
| Edit, delete or move a capture, with Undo right after a delete and "Recently deleted" (30 days, with Restore) on the home screen | Built | Fix a note, or regroup one that landed in the wrong article, without a computer |
| Sync conflicts merged by Margin | Built | See Data model, "Conflicts are merged" |
| Feedback on Margin itself: a Feedback button on Margin's screens; tap the part you mean (Bigger for the part around it, or Whole screen), type, save | Built | A friction log while using Margin, kept with a screenshot that outlines the part, in the synced folder |
| Setup checklist with live status and fix buttons | Built | Settings can be undone by firmware updates; see Permissions |
| Read the text out of the screenshot (OCR) | Planned | Makes the quote searchable and copyable |
| Dictate a note, turned into text on the phone | Planned | Easier than typing while reading |
| Search, and filter by source app | Planned | Margin must be useful without Obsidian |
| Crop the screenshot to the passage | Later | Useful, not needed to prove the idea |
| Read and highlight full articles inside Margin | No | Blocked in many news apps, and the riskiest part to build |
| Fetch articles behind a paywall from the phone | No | Your login lives inside the publisher's app |
| Tags, folders, spaced repetition | No | Margin offers no tagging of its own, but reads tags you add in Obsidian |
| Its own cloud or sync | No | A separate sync app carries the folder |
| Play Store release | No | Installed as an APK from GitHub Releases |

## Why it is shaped this way

Android treats every app as a sealed box: one app cannot read another's screen, files or logins. Margin can only use what Android, or the app you are reading in, chooses to hand over, and each design choice follows from that.

| What is true on Android | What it means for Margin |
| --- | --- |
| An app cannot read another app's screen, files or login sessions | Margin works with what Android or the reading app hands over, nothing more |
| Text selection is switched on by each app for its own screens; some news apps leave it off | You can't always select and share a passage; its text can then only be read off a screenshot |
| What the share sheet passes is up to the reading app: usually a link, sometimes text, never the screenshot | Sharing is a side entrance, not the main one |
| Your subscription session lives inside the publisher's app | Margin cannot fetch a paywalled article from the phone |
| Cloud apps such as OneDrive keep their files inside their own app on Android | Margin writes to a normal phone folder; a sync app carries it |
| Android has an official hook, the assistant role, that hands an app a screenshot and context | This is the door Margin is built around |

The same constraints explain why few tools like this exist: on iPhone, Safari can hand an app the rendered page; on Android no such hand-over exists, so most tools stop at the URL.

## Architecture at a glance

Margin has five parts around one folder:

```
  Android (assistant role)          the app you are reading
        │  screenshot, source app, URL, screen text
        ▼
  ┌─────────────────────── Margin on the phone ────────────────────────┐
  │ context collector → note bar → note writer → Documents/Margin/      │
  │                                     │                               │
  │                       index (private) ← overview, edit, move, bin   │
  └─────────────────────────────────────────────────────────────────────┘
        │  plain files
        ▼
  Sync app (Syncthing) ──► the same folder on your computer (Obsidian, any editor)
```

Read it top to bottom: Android hands context to Margin, Margin writes one folder, and the sync app keeps that folder the same on phone and computer, so you can read and edit your notes on either side.

## Data flow: one capture

You do three things: summon, write, save. Everything else is Android and Margin passing data along, and none of it leaves the phone until your sync app copies the finished files.

1. **Summon.** Holding the side button (on Samsung: set to the digital assistant) goes to Android, not to Margin. Android decides which app to wake: whichever holds the assistant role.
2. **Android asks the reading app.** Apps may volunteer a URL and a description of what is on screen to the assistant. Browsers do this; many apps do not. This is the only moment Margin learns anything from inside another app, and that app decides what it gives.
3. **The reading app answers, or stays silent.** Silence is normal: Margin then simply has no URL. Measured on the test phone: Chrome gives the article's URL; a Dutch news app and LinkedIn give none. All four apps tested gave their name and their on-screen text within about 15 ms of the summon.
4. **Android takes a screenshot** of the whole screen, without the bar on it, about 0.2–0.65 seconds after the summon, as long as the assistant's screen settings are on. At this point it is an image in memory, not yet a file.
5. **Android starts Margin and hands over the bundle:** the app's internal name (such as `com.linkedin.android`), the URL if any, the screenshot, and any on-screen text. Margin turns the internal name into a readable one and strips tracking codes from the URL.
6. **A small bar appears just above the keyboard,** over the article, with the cursor in the note field. The empty field says where the note goes, such as "Add to 11:40 · LinkedIn"; the article behind it still scrolls.
7. **You type** (dictation is planned), then tap send.
8. **Margin saves the capture, first in its private storage and then into the article's folder:** the screenshot as a `.png`, then the capture added to the end of the article's note, or a new folder and note if this is a new article. The note is written under a temporary name and swapped in when complete, so a half-written note never exists. The overview's index is updated too.
9. **The bar stays open for a next note,** which gets a fresh screenshot of the article as it is then (the bar and keyboard step aside for about half a second while Android takes it). The back button saves anything unsent and closes, and you are back in the article, exactly where you were, because you never left it.
10. **Later, in the background (planned),** on-device text recognition reads the text off the screenshot and Margin puts it under the screenshot as a quote. If the assistant handed over the screen's text directly, that text can be used instead.
11. **Your sync app** notices the new files and copies them to the same folder on your computer, where Margin's notes open in Obsidian or any editor.

## Data model

Everything Margin knows lives in one folder of plain files: one subfolder per article, holding one note with every capture you made on that article, plus its screenshots. Margin's internal database is only an index, kept in the app's private storage and rebuilt from those files, so deleting the app leaves your notes untouched.

```
Documents/Margin/
├── 2026-11-04 example-news - example-article-title/
│   ├── 2026-11-04 example-news - example-article-title.md
│   ├── 083241-6D0F.png
│   └── 091502-R8T0.png
└── 2026-11-04 linkedin - 1915/
    ├── 2026-11-04 linkedin - 1915.md
    └── 191533-K4Q2.png
```

**Names are for you, not for search.** Each folder and its note are named by date, source and article title, shortened and stripped of characters filenames don't allow, including a trailing space or full stop, which OneDrive refuses. The date is when you first captured from the article, so folders sort in reading order. When the title is unknown at the first capture (some apps hand over no URL or headline), the folder is named by date, source and time, and stays that way: Margin fills in `title` inside the note instead. Margin never renames a folder, because a sync app sees a rename as a deletion plus a new folder and can leave duplicates; renaming is something you do by hand. Names are plain slugs: lower case, accents dropped (`Één café` becomes `een-cafe`), anything other than a–z and 0–9 turned into a hyphen, the title part at most 50 characters and the source part at most 20, cut at a word boundary. That keeps the longest path, inside a synced folder on Windows, under Windows' 260-character limit. The title inside the note keeps its accents.

**Search reads the contents.** Margin's planned search covers the frontmatter, your notes and the extracted quotes, through its index; it never relies on filenames. Obsidian searches names and contents. So filenames help you browse, frontmatter lets programs filter ("all notes from one publication in November"), and the body is what you read.

**Each capture has its own id.** Under its time heading sits an invisible marker line holding that id and the full timestamp; Obsidian hides it in reading view. Margin finds a capture by this marker, never by its heading, so headings you type yourself are left alone. Screenshots are named after the capture's time to the second plus part of its id, so two captures never share a file. When a capture falls on a later date than the article's first, its heading shows the date too.

**Captures of the same article stay together.** A capture with a URL joins the article with that URL; a different URL always starts a new article. Without a URL, a capture in the same app within 30 minutes of that article's most recent capture joins it by default. The bar's empty field then says "Add to 11:40 · <app>" (the time of the article's first capture), and holding send starts a new article instead. A later capture that brings a URL fills in the article's empty `url`: a capture with a URL no article has yet, made in the same app within 30 minutes of an article without a URL, joins that article. An article that already has a different URL never takes it. The 30 minutes count from the article's latest capture, and exactly 30 minutes still joins. A capture can also be moved to another article later. A link shared to Margin follows the same rule, and the empty field shows the start of that article's last note so you can tell whether it is the right one; a shared link without a note fills the article's empty `url` and `title` and adds no capture block. If a new article would get a folder name that is already taken (same day, source and title, or untitled in the same minute), the second folder gets a number: `… - 0932 2`. A folder's source part is the website when there is a link (`nos-nl`), otherwise the app.

**Every link has two forms.** Margin removes tracking codes (`utm_…`, `fbclid`, `gclid`, LinkedIn's `trk` and `lipi`, and similar) and lower-cases the scheme and host. The article's `url` in the frontmatter also drops the `#…` part; it identifies the article, and grouping matches on it, so captures at different places in one article stay in one note. When a capture's link points at a specific place (it has a non-empty `#…` part), that capture's block also records it on its own line, `[Link to this spot](…)`, below your note and above the screenshot. A link without a `#…` part adds no such line, and a bare `#…` without a web address counts as no URL.

**Markdown with a YAML header, not pure YAML.** The block between the `---` lines is YAML: fields a program reads. Everything below it is markdown: what you read and edit. This combination is the standard for notes tools, Obsidian included, so files stay `.md`.

An article note with two captures. The `> …` quotes under the screenshots come from text recognition, which is planned and not built yet:

```markdown
---
id: 01JC8Z3K7Q2M4V9T6B1R5X0H8N
margin_format: 1
title: Example article title
publication: Example News
source_app: Example News
source_package: com.example.news
url: https://www.example.com/...
author:
published:
first_captured: 2026-11-04T08:32:41+01:00
last_captured: 2026-11-04T09:15:02+01:00
captures: 2
tags: []
---

## 08:32
<!-- capture: 01JC8Z4M2P8R1T5V7X9Y3B6D0F at 2026-11-04T08:32:41+01:00 -->

Your first note, exactly as typed (or, once dictation is built, dictated).

![screenshot](083241-6D0F.png)

> The text Margin read off the screenshot, with the app's top and bottom bars trimmed.

## 09:15
<!-- capture: 01JC8ZB1C3E5G7J9K2M4P6R8T0 at 2026-11-04T09:15:02+01:00 -->

A second thought, further into the same article.

[Link to this spot](https://www.example.com/...#paragraph-12)

![screenshot](091502-R8T0.png)

> The text it refers to.
```

| Field | What it holds | Filled by |
| --- | --- | --- |
| `id` | Permanent identifier of the article; never changes | Margin |
| `margin_format` | Version of the note format, so a later Margin can upgrade older notes | Margin |
| `title` | The article's headline | Margin when known, only while empty; you can edit it |
| `publication` | The publisher | Margin, from the URL or the app |
| `source_app` | The app you were reading in | Margin |
| `source_package` | That app's internal name, so Margin can reopen it when there is no URL | Margin |
| `url` | Link to the article, tracking codes and the `#…` part removed | Margin when available, only while empty |
| `author`, `published` | Byline and publication date | Later, from the full article |
| `first_captured`, `last_captured` | When you first and last captured from it | Margin |
| `captures` | How many captures the note holds, recounted from the blocks in the file | Margin |
| `tags` | Your own labels, added in Obsidian; Margin can filter on them | You |

The rules that keep this safe across phone, sync app and computer:

- **One folder per article,** named once and never renamed by Margin.
- **Saved on the phone first.** Sending keeps the capture in Margin's private storage at once, then writes into the folder; the bar says "Saved ✓", or "Saved on phone · not in your folder yet" when the folder could not be reached. If even the private save fails, the text comes back into the field. If the folder write fails (file access revoked, folder moved, storage full), the capture waits and Margin retries, with a notification giving the reason in plain words. A missing folder is recreated. Margin's private storage is never backed up (see Permissions), so a capture still waiting when the phone is lost or reset is lost, as is any note the sync app has not yet copied. Before switching or resetting the phone, check that nothing is waiting and that your sync app says the folder is up to date (the home screen lists these steps).
- **Written whole or not at all.** Margin writes the updated note under a hidden temporary name, starting with a dot and excluded from sync, and swaps it in when complete.
- **Re-read, then check before swapping.** Margin re-reads the note just before changing it, and checks right before the swap that the file has not changed in the meantime; if it has, it starts over. Edits you made on your computer are kept. "Not changed" means the same fingerprint (SHA-256) of the file's exact bytes, not the same modified time, which sync apps do not keep reliably.
- **Conflicts are merged, and only the undecidable is asked.** When phone and computer changed the same note before a sync, Syncthing keeps both, renaming the older `<name>.sync-conflict-<date>-<time>-<device>.md`. Margin merges a conflict copy that sits beside its own note, when it opens and when an article opens: every capture from either version is kept (a capture missing from one comes back rather than being lost); tags are joined; a frontmatter field only one side has is kept; the merged-away copy is kept in Margin's private storage for 30 days. When a capture's text, or your text above the notes, differs between the versions, Margin asks: the article's screen shows the newer and the older text, each with a Keep button, and nothing is merged until you choose. Margin does not guess which side changed a text: no earlier version it could record is reliably the one both sides started from, because Margin's own writes and the sync app's writes arrive at different moments. Until a merge is done, Margin shows, and edits, the copy with the latest note; a screenshot another copy still shows is never deleted.
- **A capture block** runs from the `##` heading directly above its marker line to just before the next capture's heading. Anything you type in between, your own headings included, belongs to the capture above it. Margin writes a new block as heading, marker, your note, the spot link, the screenshot, each left out when empty; the quote follows under the screenshot later.
- **Line endings are kept.** A note keeps the line endings it has; if it contains any Windows line ending, the lines Margin adds use Windows line endings too.
- **Never someone else's file.** If a file at a note's path has no Margin id, Margin does not write to it and reports it instead.
- **What Margin changes by itself:** the frontmatter fields it fills, new capture blocks at the end, and, once those are built, the quote under a screenshot and a dictation transcript in place of its placeholder. **Only when you ask, in Margin:** a capture's text, deleting a capture (its block and screenshot), and moving a capture to another article (both notes are rewritten). Your other text is never touched. How these work:
  - **Edit** replaces only your own text, which goes right under the marker line; the time heading, spot link, screenshot and quote stay. It is saved only if the note still has the text you started from: if your computer changed it meanwhile, nothing is saved and your text comes back in the dialog.
  - **Delete** keeps the capture and its screenshots in the bin first. If your computer changed that capture meanwhile, nothing is deleted.
  - **Move** places the capture by time in the other article, with `captures`, `first_captured` and `last_captured` recounted in both notes. A heading Margin wrote is written anew (with the date when the day differs); a heading you changed is kept. A screenshot whose name is taken there gets "-2". The capture leaves its old article only once the new one is seen to hold it. A move is written down before it starts, so one the phone stops half-way is finished the next time Margin opens; "A new article of its own" makes an article named by the capture's time and the app of the article it leaves.
  - **An article left with nothing** (no captures, none of your own text, no tags, no other files) goes to the bin whole, so no empty folder stays behind.
  - **A capture that appears twice** in one note (copied in Obsidian) is left alone; Margin asks you to remove one copy.
  - Only pictures in the article's own folder count as its screenshots; a link to a picture elsewhere is left as text.
- **Deleted is not gone at once.** Anything Margin deletes is kept in its private storage on this phone for 30 days: Undo right after a delete, and "Recently deleted" on the home screen with Restore, which puts the note back exactly as it was. It is not backed up, so a lost or reset phone loses it. Your sync app's trash can, or your cloud's recycle bin, is the long-term backup.
- **The files win.** When Margin opens, when you come back to it, and after every save, it rescans the folder, so edits from your computer show up on the phone. Notes without a Margin id are left out of the overview and named on the home screen, as are files Margin could not read (it then shows their last known version).
- **Feedback is kept apart.** Feedback on Margin itself goes into `_margin-feedback/` inside the notes folder, one markdown file per piece with its screenshot beside it; its frontmatter starts with `type: margin-feedback` and has no `id`, so it is never taken for a note, and the overview, the index and grouping skip that folder.
- **A format version.** `margin_format` lets a later Margin upgrade an older note, which it does only when it next writes to it.
- **Plain markdown only.** No Obsidian-specific syntax; in Obsidian, switch off "Use Wikilinks" so new links stay plain.

## Search (planned)

Search will run on a keyword index on the phone, built from the note files and never synced.

**The index.** A SQLite database in Margin's private storage, never in the synced folder: each device builds its own from the shared files, so nothing fights over a database file. It already exists for the overview: it holds a copy of every note file with its modified time, size and fingerprint. Search adds a full-text table over title, note and extracted quote. Deleting the index is harmless: Margin rebuilds it from the files.

**Keeping it current.** On save, the note just written is re-indexed immediately. On opening Margin and on coming back to it, a rescan compares each file's modified time and size with the index; changed files are read, and stored again only if their content really changed. Deleted files are removed; a renamed file is a removed one plus a new one. There is no folder watcher: Android does not promise to report files written by another app, so the rescan is what keeps the index correct.

**A query.** Your words are lower-cased and stripped of accents, then matched as word beginnings in the full-text table (SQLite FTS4 with the "unicode61" word splitter and accent removal). Filters on frontmatter fields such as source, date and tags are plain SQL. Results show newest first, grouped per article. File names play no part. Because compound words (common in Dutch and German) are the weak spot of a word index, Margin also runs a substring search when fewer than five results come back.

**Later:** typo tolerance; meaning-based search with an on-device embedding model; "related notes" shown on saving.

## Technology choices

### Reading text off screenshots (planned)

A screenshot is the easiest case there is for OCR: crisp, rendered text with no blur or angle. The plan is Google's ML Kit text recognition on the phone: free, instant, and the screenshot never leaves the phone. What it cannot do is tell the article apart from menus and captions around it, so Margin trims the app's top and bottom bars. Note that ML Kit comes under Google's own terms, not an open licence.

A cloud model (such as Claude) would understand layout better and could return only the paragraph you meant, at a fraction of a cent per screenshot, but the screenshot would leave the phone and Margin would need the internet permission. Margin has no internet permission, so that is out for the phone.

### Dictation (planned)

Margin uses only the phone's on-device speech recogniser, which runs inside the phone's speech service (Google's or Samsung's), not inside Margin; the audio is discarded. On the test phone that recogniser offers English but not Dutch. For languages the phone can't dictate offline, the fallback is to record the audio in Margin's private storage and transcribe it on the phone with Whisper, an open-source speech model (its "small" model is needed for good Dutch: about 470 MB and 850 MB of memory while it works). That fallback is postponed.

### Which sync app

Any app that carries `Documents/Margin` off the phone works. What decides between them is what happens when phone and computer both changed the same note before a sync: Margin needs both versions kept, so it can merge them (Data model, "Conflicts are merged").

| App | How it works | Pros | Cons |
| --- | --- | --- | --- |
| Syncthing (recommended) | Syncs phone and computer directly, encrypted, with no cloud in between; the folder on your computer can sit inside OneDrive or similar, so the cloud keeps a copy too | Keeps both versions of a conflict (the older renamed `….sync-conflict-<date>-<time>-<device>.md`); open source and free; optional trash can for replaced and deleted files | Phone and computer must be online at the same time; on Android it is the community's Syncthing-Fork, on F-Droid |
| FolderSync | Mirrors a phone folder to a cloud folder | Mature; works when the computer is off | Cannot keep both versions: on a conflict it skips the file, or keeps one side, so one side's changes are lost or stuck; closed source |
| Autosync for OneDrive | The same idea, OneDrive only | The simplest setup | Limits in the free version; conflict handling not checked |

Sources: [Syncthing, conflicting changes](https://docs.syncthing.net/users/syncing.html); [FolderSync FAQ](https://foldersync.io/docs/faq/sync/); [Syncthing-Fork on F-Droid](https://f-droid.org/packages/com.github.catfriend1.syncthingfork/).

**Syncthing-Fork and battery.** By default Syncthing-Fork pauses while the phone's power saving mode is on, so notes wait on the phone. In its settings, under "Run conditions", you can turn off "Respect Android battery saving setting" to keep syncing, or choose "Run according to time schedule" to sync for a few minutes at intervals and save battery.

## The door Margin comes in through

Android offers three ways for an app to appear over another and learn what you were looking at. Margin uses the **assistant role**, chosen after testing on the phone what each app hands over:

| App (tested) | Source app | URL | On-screen text | Screenshot |
| --- | --- | --- | --- | --- |
| A Dutch news app | Yes | No | The visible article paragraphs, as real text | The article, without the bar |
| Chrome | Yes | Yes, the clean article link | The whole page, including navigation | The article |
| LinkedIn feed | Yes | No | The post text plus menu labels | The feed |
| Gmail (inbox list) | Yes | No | The visible list of mails | The inbox |

|  | Assistant role (used) | Overlay (fallback, not built) | Notes role |
| --- | --- | --- | --- |
| What it is | Margin becomes the phone's default digital assistant, replacing Gemini | Margin draws its own window over other apps | Margin becomes the default notes app |
| How you summon it | On Samsung: hold the side button, set to the digital assistant | A Quick Settings tile | Only from system shortcuts, such as a stylus button |
| Screenshot | Taken by Android, no prompt | A screen recording you approve after every unlock | Only when the system itself opened Margin |
| Article URL | Only when the reading app hands one over | Only if you copied the link first | No |
| Main cost | Gemini is no longer your assistant for that gesture; Margin includes a small placeholder speech service to qualify | More permissions and the most code | Off on most phones, and no app can request it |

**What it takes on Android 17:** Margin must declare that it uses the assist data, screenshot and screen content (three switches in its assistant description plus the `READ_ASSIST_STRUCTURE_SCREEN_CONTENT` permission). Without them it receives nothing. An app that marks its screen as secure gives no screenshot or text.

## Permissions

Margin is built **without the internet permission**, and its private storage (waiting captures, kept screen text, deleted notes, settings, the index) is excluded from Android's Google Drive backup and from phone-to-phone transfer, so it cannot send your notes anywhere; getting files off the phone is the sync app's job. Android backs up every app's private storage by default; Margin turns this off because it would protect almost nothing (the notes themselves live in `Documents/Margin`, which that backup never covers) and restoring it onto a new phone could bring back stale waiting captures.

| Permission | What it unlocks | How you grant it |
| --- | --- | --- |
| Default digital assistant | Summoning, screenshot, source app, URL and screen text in one hand-over | Settings → Apps → Choose default apps → Digital assistant app |
| All files access | Changing notes in `Documents/Margin` that another app wrote, such as the sync app bringing in edits from your computer. Android lets Margin change its own files without it, but not files the sync app wrote | A settings toggle |
| Microphone | Dictation (planned) | The standard prompt |
| Notifications | A warning when a capture could not reach the folder, and a reminder to check settings after a system update; background work still runs without it | The standard prompt |
| Ignore battery optimisation | Retrying waiting captures in the background without Android stopping it | Android's one-tap "Allow" dialog, from the setup checklist |
| Run at start-up | A reminder to check settings after a system update | Nothing to grant |

All files access sounds broad, and on the Play Store it would need justifying. For an app you install yourself it is the simplest correct choice: it lets Margin write ordinary files that your sync app can see. The alternative, Android's folder picker, works but is slower and clumsier for a folder another app also writes to.

### Setup checklist

Margin opens with a checklist of every setting it depends on, each showing whether it is OK right now and a button to fix it. It re-checks every time Margin opens, because a firmware update can quietly undo settings.

| Setting | Margin can check it | The fix button |
| --- | --- | --- |
| Default digital assistant | Yes | Opens the default-assistant screen |
| Side button set to the digital assistant (Samsung) | No, Samsung offers no way to check | Opens Samsung's side-button page; asked again after system updates |
| The assistant's "use text from screen" and "use screenshot" settings | Yes (Android keeps them as `assist_structure_enabled` and `assist_screenshot_enabled`) | Opens the default-assistant screen, where the switch is |
| All files access | Yes | Opens Margin's file-access toggle |
| Microphone, notifications | Yes | The standard permission prompt; once refused, Margin's own settings page |
| English offline speech, for dictation (planned) | Yes | Asks Android to download the phone's offline English speech model |
| Margin exempt from battery optimisation | Yes | A one-tap system dialog |
| Syncthing-Fork installed | Yes (Margin lists it in its manifest, otherwise Android hides it) | Opens its F-Droid page |
| Syncthing-Fork exempt from battery optimisation | Yes | Opens Syncthing-Fork's app info page |
| Samsung "Never sleeping apps" | No, Samsung offers no way to check; counted as covered when the battery setting is Unrestricted | Opens Samsung's Battery screen with a one-line instruction |
| Documents/Margin exists and can be written to | Yes | Recreates the folder, or opens file access |
| `Documents/Margin` shared in Syncthing-Fork, with Margin's `.*.tmp` files ignored | No; a tick you set yourself | Opens Syncthing-Fork with a one-line instruction |

## Phone-agnostic

Every building block is standard Android, and the minimum is Android 14. What varies by maker is mostly settings and battery behaviour, so supporting another phone is mainly a matter of testing it, not of different code. Margin is so far tested only on a Samsung Galaxy A55 with One UI 9.0 (Android 17).

| Building block | Standard Android? | What varies by maker |
| --- | --- | --- |
| Assistant role | Yes | The gesture that summons it; on Samsung, hold the side button (holding home is taken by Circle to Search) |
| On-device dictation | Yes, if the phone has an on-device recogniser | Which languages it offers |
| Text recognition (OCR, planned) | Yes, to be shipped inside Margin | Nothing |
| Writing files | Yes | Nothing |
| Staying alive in the background | Yes | Samsung puts apps to sleep; setup sets Margin's battery to Unrestricted, and a firmware update can undo this |

## Roadmap

- **Version 1 on the phone:** OCR of screenshots, live dictation, search.
- **Beyond one phone:** fallbacks for phones other than Samsung, English setup texts throughout, support for sync apps other than Syncthing-Fork.
- **Margin on Windows:** the same tool on a laptop, reusing the plain-Kotlin `:core` module unchanged, so both devices follow the same note rules. Windows allows more than Android: the text you selected, the window's title and URL, and a screenshot of just that window.
- **Enrichment on a computer:** a background program that opens each captured URL in your own logged-in browser, keeps the article text in the note, and fills in author and date. A browser extension for highlighting on the web, writing into the same folder and format.

## Risks

| Risk | Likelihood | Response |
| --- | --- | --- |
| Phone lost or reset before the sync has run | Low | Waiting captures, the 30-day bin and any note not yet synced are lost. Margin deliberately keeps no Google backup; the sync app's copy on your computer is the protection, and the check before switching phones |
| The phone maker puts Margin or the sync app to sleep in the background | Medium | Unrestricted battery during setup; the checklist rechecks after firmware updates |
| The sync app pauses during power saving | Medium | Notes wait on the phone; change Syncthing-Fork's run conditions (see Which sync app) |
| A reading app marks its screen as secure | Low | Screenshots and screen text stop there; the note is still saved |
| Sync conflicts between phone and computer | Low | Margin re-reads a note before adding to it and checks again before saving; Syncthing keeps both copies of a conflict, Margin merges them by capture id and asks when a text differs |
| Losing the app's signing key, so updates require a reinstall | Low, high impact | The maintainer keeps a backup. Notes in Documents survive a reinstall, but Margin must be given file access again |
| Android updates break something over the years | Medium | Few dependencies; the notes outlive the app because they are plain files |

History of decisions is kept in the maintainer's working repository.
