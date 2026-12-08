# Security

Margin holds your private thoughts and screenshots of what you read, so security problems matter. Thank you for reporting them responsibly.

## Reporting a vulnerability

**Please don't open a public issue for a security problem.** Report it privately through GitHub instead:
1. Go to this repository's **Security** tab.
2. Click **Report a vulnerability**.

If that button isn't there, open an issue that only asks for a private way to reach the maintainer. Put no details in it.

Please include:
- what an attacker could do, and what they need for it (another app on the phone, a crafted note file arriving through sync, a shared link, physical access…);
- steps to reproduce it, and the Margin version and Android version;
- a proof of concept if you have one.

**What to expect:** Margin is maintained by one person in their spare time.
- The aim is to reply within **14 days**.
- When a problem is confirmed, it gets fixed in a new release, and you're credited in the release notes unless you'd rather not be.
- Please wait for the fix, or **90 days** from your report, whichever comes first, before you publish details.

## Supported versions

Only the latest release gets security fixes.

## What's in scope

- **The Margin app**, including:
  - the parts other apps can start: the main screen, the share target (and whatever text or links are shared into it), and the services Android uses for the assistant;
  - how it handles files arriving through sync (notes, screenshots, sync-conflict copies), including malicious links in a synced note;
  - what other apps on the phone with storage or photo access could read;
  - links it opens;
  - what it writes to logs.
- **The build:** the Gradle build, dependency verification (`gradle/verification-metadata.xml`) and the release signing setup, including a leaked or misused signing key.

## Out of scope

- Problems in Android, the sync app (Syncthing, Syncthing-Fork) or cloud storage. Please report those to their makers.
- An attacker who already controls the phone (root, malware with accessibility access) or has the unlocked phone in hand.
- Debug builds; only release builds are supported.

## How Margin is protected

- **No internet permission:** Margin itself makes no network connections (see [PRIVACY.md](PRIVACY.md) for the ways your notes can still leave the phone).
- **Release APKs are built and signed by the maintainer on their own computer**, not by GitHub. The signing certificate's SHA-256 fingerprint is in the [README](README.md#install), and each release lists its APK's checksum.
- **Every downloaded library is checked** against recorded checksums, and the build refuses one that differs.
- **Every change runs the tests on GitHub, and CodeQL code scanning runs on every change and weekly.**
- **Notes from outside are treated as untrusted:**
  - links in notes open only if they are web links (`http`/`https`);
  - screenshot names that point outside the article's folder are ignored;
  - sync-conflict copies are merged only beside their own note.
