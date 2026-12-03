# CLAUDE.md

Guidance for AI coding agents (Claude Code or similar) working in this repo, and for agents setting CrushLauncher up on someone's TV.

CrushLauncher is a minimal, ad-free home launcher for Android TV, built for the Nvidia Shield. Kotlin, Jetpack Compose for TV. Package `com.crushlauncher`, minSdk 26, target/compile SDK 35.

## Two jobs, two places to look

- **Installing it on a TV for someone:** follow `docs/SHIELD_SETUP.md`, section 14 ("For AI agents"). It has checks, expected output and stop points. Do not improvise around it.
- **Changing the code:** read on.

## Build and test

Needs JDK 17 and the Android SDK (`ANDROID_HOME`, or the default Android Studio location). Use PowerShell on Windows.

```
.\gradlew.bat :app:testDebugUnitTest      # unit tests (app/src/test)
.\gradlew.bat :app:assembleDebug          # debug APK
```

Release builds are signed with a keystore that is not in the repo (`keystore.properties`, `*.jks`: gitignored, never commit them, never print them).

## Layout

`app/src/main/java/com/crushlauncher/`:

- `MainActivity`, `HomeViewModel`: entry point and home state.
- `apps/`: app list, tiles, ordering, hide/manage.
- `content/`: rows from Android TV channels (`tvprovider/`) and feeds.
- `ui/`: Compose screens (`home`, `settings`, `setup`, `widgets`, `theme`).
- `media/`: music channel, now-playing, audio visualisers, Spotify handoff.
- `dream/`: custom screensavers.
- `update/`: in-app updates from GitHub Releases.
- `data/Prefs.kt`: all settings.

Other folders: `scripts/` (deploy and release helpers), `tools/claude-hub/` (optional local Node hub that shows Claude Code session status on the TV, no dependencies), `docs/`.

## Conventions

- The UI is dense and curated: small sizing, no hero art, simple list rows, soft motion. Match the surrounding screens instead of introducing new patterns.
- Everything must work with a D-pad remote. Every new control needs a focus state and a sensible focus order.
- Keep the app ad-free and quiet: no analytics, no tracking, no new network calls beyond what exists (weather, tickers, update check) unless asked.
- Prefer existing helpers and the platform over new dependencies.
- Add a small unit test next to logic that has a branch, a parser or arithmetic (see `app/src/test`).
- Typeface is Geist (OFL). Keep its licence file in `app/src/main/assets/licenses/`.

## Testing on a device: safety rules

- Prefer an Android TV emulator (API 30 matches the Shield). Start it with `-no-window` for headless runs. A fresh install opens the setup screen, not Home.
- **Never run Gradle connected/instrumented tasks** (`connected*AndroidTest`, baseline profile generation) while a real TV is in `adb devices`. They target every device, and a failed run can uninstall the launcher there and wipe its settings. Run `adb disconnect <ip>:5555` first, or set `ANDROID_SERIAL=emulator-5554`.
- Do not wake, install on, or change settings of someone's TV unless they asked. ADB can wake the TV over HDMI-CEC. Tell them before the first command.
- Do not run `simpleperf` on a Shield. It can crash the system.
- Never uninstall `com.google.android.tvlauncher`. Uninstalling CrushLauncher erases its settings (backup is off): ask first.
- Start the launcher with `am start -n com.crushlauncher/.MainActivity`. Do not test with `input keyevent HOME`: some Shields remap Home.
- After a key press the app may be asleep (7 s idle) and the next D-pad key only wakes it. Send wake and action in one command, and take a screenshot before pressing OK, since OK launches whatever is focused.

## Releasing

`.\scripts\release.ps1 -Version 1.2.3` tags the commit and pushes the tag. GitHub Actions builds the signed APK, and `scripts/publish-release.ps1` copies it to the public releases repo (`bmchong90/CrushLauncher-releases`), where installed launchers look for updates. Release only when the user asks. Versions are `MAJOR.MINOR.PATCH`, and the working tree must be clean.

## Git

Work on a branch, not `main`. Do not push, open a PR, tag or release unless the user asks. Never commit secrets (keystores, tokens, `.env`, `local.properties`). This repo is public: keep personal details such as IP addresses, emails and device names out of code, docs and commit messages.
