# Margin — notes for AI coding tools and contributors

Margin is an Android app: while reading in any app, you summon a small note bar (it is the phone's digital assistant), type a thought, and Margin saves it with the source app, URL and a screenshot as plain markdown in `Documents/Margin`. Read `docs/PRD.md` first: it describes what Margin does, the note format and the rules that keep notes safe.

## Modules

- `:core`: plain Kotlin, no Android. The note format, grouping, saving rules, sync-conflict merge. Tested with JUnit on any computer.
- `:app`: the Android app (Jetpack Compose). minSdk 34, targetSdk 37.

## How we work

- **The PRD is living.** When a change alters what Margin does, update `docs/PRD.md` in the same change. Code never quietly drifts from the PRD: either the code follows the PRD, or the PRD changes first.
- **`:core` is written test-first** with JUnit: write the failing test, then the code. Run `./gradlew :core:test`.
- **Don't guess Android or Samsung behaviour** (settings labels, intents, what an app hands over). Check the official documentation or test it on a real device, and write down what you found and where.
- **Logs never hold note content.** No note text, link, title, folder or file path in `Log.*` calls: logs can be read over adb and end up in bug reports. Release builds strip `Log.v/d/i` (`app/proguard-rules.pro`); warnings and errors stay, so keep them to what failed and why.
- **Notes belong to the user.** Margin never writes to a file without a Margin id, writes notes whole (temporary file, then swap), and re-checks a file's fingerprint before replacing it. Keep these rules when changing anything that writes files.
- **Small commits,** each with its tests passing.
- **Never commit** signing keys, `keystore.properties`, `local.properties`, or anyone's notes and screenshots. Test fixtures use made-up text.
- **Dependencies are verified.** After changing a library version, regenerate `gradle/verification-metadata.xml` (`./gradlew --write-verification-metadata sha256 --refresh-dependencies --no-configuration-cache :core:test :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest :app:lintDebug`) and review the diff.
- **Markdown style:** never hard-wrap paragraphs or list items; keep each on one line.
