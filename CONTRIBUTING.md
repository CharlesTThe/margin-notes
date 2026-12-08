# Contributing to Margin

Thanks for your interest. Margin is a small project maintained by one person, so please **open an issue before starting on anything bigger than a small fix**. That way we can agree on the approach before you spend time on it.

## Ways to help

- **Try it on another phone** and report what works and what doesn't: the summon gesture, the setup checklist, battery behaviour. Margin has only been tested on a Samsung Galaxy A55, so this is the most useful help right now.
- **Report bugs** as issues. Please don't paste real notes or screenshots of what you were reading; a made-up example is enough.
- **Fix something** from the issues, or improve the docs.

Security problems go through [SECURITY.md](SECURITY.md), not public issues.

## How the code is organised

See [docs/architecture.md](docs/architecture.md). In short:
- **`core/`** is plain Kotlin with no Android. It holds the note format, grouping, saving, editing and the sync-conflict merge, and has fast JUnit tests on your computer.
- **`app/`** is the Android app (Jetpack Compose). It holds the assistant service, the note bar, the screens and the setup checklist.

The product decisions, data model and permissions are in [docs/PRD.md](docs/PRD.md).

## Building and testing

```
./gradlew :core:test                         # core tests
./gradlew :app:testDebugUnitTest :app:lintDebug
./gradlew :app:assembleDebug                 # installable debug APK
```

The same commands run on every pull request (`.github/workflows/ci.yml`), together with CodeQL code scanning.

## Rules of the road

- **`core/` is written test-first.** A change to note handling comes with a test that fails before it and passes after.
- **Don't guess Android or phone-maker behaviour** (settings screens, intents, labels). Check the official documentation or try it on a device. Write down what you found, in the code comment or the PRD.
- **The PRD is living.** If your change alters what Margin does, update [docs/PRD.md](docs/PRD.md) in the same pull request.
- **Never lose a note.** Every write follows the rules in the PRD's Data model:
  - write whole or not at all;
  - re-read and check before replacing;
  - never touch a file without a Margin id;
  - keep deleted things for 30 days.
- **No internet permission, no analytics, no tracking libraries.** Margin's privacy promise depends on it.
- **Logs never hold note content:** no note text, links, titles, folder names or file paths in `Log.*` calls. Logs can be read over adb and end up in bug reports.
- **New or updated libraries:** the build checks every download against `gradle/verification-metadata.xml`. After changing a dependency, record its checksums again:

  ```
  ./gradlew --write-verification-metadata sha256 --refresh-dependencies --no-configuration-cache :core:test :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest :app:lintDebug
  ```

  Then review the changed lines in your pull request.
- **Small commits** that each build and pass the tests.
- **Never commit** signing keys, `keystore.properties`, real notes or screenshots.

## Licence

By contributing, you agree that your contribution is licensed under the [GNU GPL v3.0 or later](LICENSE), like the rest of Margin.
