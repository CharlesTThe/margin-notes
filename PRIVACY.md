# Privacy

**In one line:** Margin has no internet permission, collects nothing and sends nothing itself. Your notes are plain files in a folder on your phone; the sync app you choose copies them to your other devices.

## What Margin itself cannot do

Margin's app manifest doesn't ask for Android's `INTERNET` permission. Without it, Android blocks Margin from opening any network connection. This is enforced by Android, not just promised, and anyone can check it:
- on the phone: Settings → Apps → Margin → Permissions;
- in the APK: `aapt2 dump badging margin.apk`.

So Margin has no analytics, no crash reporting, no ads, no account and no server.

## What Margin stores, and where

| What | Where | How long |
| --- | --- | --- |
| **Your notes and their screenshots** | `Documents/Margin/` on the phone, one folder per article | Until you delete them. This is the folder your sync app copies |
| **Feedback you write about Margin itself** | `Documents/Margin/_margin-feedback/` | Until you delete it |
| **Notes waiting to be written** (for example while the folder can't be reached) | Margin's private storage | Until they are written into the folder |
| **Deleted notes** ("Recently deleted") | Margin's private storage | 30 days, so you can restore them |
| **The older copy left by a sync conflict**, after Margin merged it | Margin's private storage | 30 days |
| **The text Android hands over from the screen you were reading** | Margin's private storage, one small file per note | For now, until you uninstall Margin or clear its storage. It will become the quote under each note once text recognition is built; automatic clean-up comes with that work |
| **An index** of your notes (a copy the overview screen reads from; search will use it later) | Margin's private storage | Rebuilt from the files at any time; deleting it loses nothing |
| **Setup answers** (such as "the side button is set") | Margin's private storage | Until you uninstall Margin |

"Private storage" is space only Margin can read. Margin **turns off Android's cloud backup and phone-to-phone transfer** for it, so none of this goes to Google Drive or a new phone. The cost: if your phone is lost or reset, anything still waiting, the 30-day bin and the kept screen text are lost too. Your notes in `Documents/Margin/` are safe once your sync app has copied them.

## Screenshots and private apps

- Every note gets a screenshot of what you were reading, with the status bar (time, notifications) cropped off. Screenshots that come out black are dropped.
- **Notes made over banking, payment, investing, login, password-manager, government and insurance apps get no screenshot, and their screen text isn't kept.** The list of 71 common apps is in [`app/src/main/res/values/no_screenshot.xml`](app/src/main/res/values/no_screenshot.xml).
- That list is a best effort. It matches apps by their package name only, so an app that isn't on it still gets a screenshot. That includes your bank's website opened in a browser.
- Messaging and email apps are deliberately **not** on that list, so a thought about a chat or an email can keep its screenshot. Keep in mind that such a screenshot shows other people's messages, and it syncs wherever your notes go.

## What each permission is for

| Permission | Why Margin needs it |
| --- | --- |
| **Default digital assistant** (you choose it in Settings) | Lets you summon Margin over another app. Android then hands Margin the app's name, its link if the app shares one, a screenshot and the on-screen text. That is the only moment Margin learns anything from another app, and the app decides what it shares |
| **Use text and screenshots from the screen** (part of the assistant setting) | The screenshot and text above |
| **All files access** | Changing notes in `Documents/Margin` that another app wrote, such as your sync app bringing in edits from your laptop. Android doesn't allow this without it. Margin reads and writes only its own folder |
| **Microphone** | Dictation, once it's built. The setup checklist already asks for it; until dictation exists, Margin doesn't use it. Recognition will run on the phone, and audio won't be kept |
| **Notifications** | Telling you when a note couldn't reach the folder yet, and reminding you to check Margin's setup after a system update |
| **Ignore battery optimisation** | Retrying waiting notes in the background without Android stopping it |
| **Run at start-up** | Noticing a system update, which can undo settings, so Margin can remind you to check its setup |

Android's background-work library (WorkManager), which runs those retries, adds three permissions of its own that need no approval: keeping the phone awake while a retry runs, running as a foreground service, and **seeing whether the phone has a network connection**. The last one only lets the library check for a connection; it can't open one, so Margin still can't send anything.

## What Margin logs

Android keeps a system log that other apps can't read, but a computer connected over USB/adb can. Margin doesn't log your note text, links, titles or file paths; when something goes wrong it logs only the kind of error and where in Margin it happened. The release build removes informational log lines altogether. Warnings and errors remain, so problems can still be diagnosed.

## Ways your notes can still leave the phone

Margin sends nothing, but your notes are ordinary files, so other things can:
- **Your sync app or cloud folder.** Once your notes reach a sync app (we suggest [Syncthing](https://syncthing.net)) or a cloud folder, that service's privacy terms apply. Syncthing copies files directly between your own devices, encrypted, without a cloud in between.
- **Links you open.** Tapping a link in a note opens it in your browser, which then visits that website as usual.
- **Other apps on the phone.** Apps you've given access to all files can read `Documents/Margin/`. The screenshots there are ordinary images, so gallery apps and apps with photo access may see them too.
- **Screenshots or notes you share** from Margin or a file manager.

## Removing Margin and your data

- Uninstalling Margin deletes its private storage: waiting notes, the 30-day bin, the kept screen text, the index and the setup answers.
- Your notes in `Documents/Margin/` stay, because they are your files. Delete that folder yourself if you want them gone, and remember your sync app may have copies on your other devices.

## Questions

Open an issue on GitHub, or for anything sensitive, see [SECURITY.md](SECURITY.md).
