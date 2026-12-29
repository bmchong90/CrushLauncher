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

Other folders: `scripts/` (deploy and release helpers), `tools/claude-hub/` (optional local Node hub that shows Claude Code and Codex session status on the TV, no dependencies), `docs/`.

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

## Optional features: setup

Each is optional. Ask the user before you set one up. Full steps are in `docs/SHIELD_SETUP.md`; this is the short version for agents.

### Music from any app (default, no account)

One command lets the launcher see what is playing in YouTube, Spotify, Stremio and others (section 12):

```
adb -s <ip>:5555 shell cmd notification allow_listener com.crushlauncher/com.crushlauncher.media.MediaAccessService
```

Settings > Music then says "Can see what is playing". It only asks which media is playing and never reads notifications.

### Spotify (optional, section 11)

Needs Spotify Premium, the Spotify app on the TV, and a PC. The Shield has no browser, so the login runs on the PC.

1. The user creates an app at developer.spotify.com/dashboard and adds the redirect URI `http://127.0.0.1:8888/callback` (exactly that, not `localhost`). The Client ID is not secret but does not go in the repo.
2. Check `adb devices` lists the TV.
3. Run `.\scripts\spotify-login.ps1 -ClientId <client id> -Ip <tv-ip>` (`-Emulator` for the emulator). A browser opens and the user signs in and approves. It prints `SUCCESS` or `FAILED: <reason>`.
4. In Settings > Music, set Source to Spotify. The now-playing pill appears in the live strip.

Never type the user's Spotify password, and never ask for, print or save tokens: the script sends them straight to the launcher over ADB. While the Spotify app is in development mode, only accounts added in the Spotify dashboard (User Management) can sign in.

### Agents hub (optional, section 13)

Shows what the user's Claude Code and Codex sessions are doing (working, needs input, done) on the TV. A Node hub on the PC gets events from hooks and the TV reads it over the home network. The hooks start the hub when it is not running, without a window. Details and exactly what is sent: `tools/claude-hub/README.md`.

1. Run `node tools/claude-hub/setup.js --dry-run` and show the user what it will change. With their OK, run it with `--yes` (`--privacy on` for project names and status only). It installs a copy in `~/.crushlauncher/claude-hub/app`, so rerun it after changing the hub's code.
2. Add a firewall rule for TCP 47821, private profile, remote address = the TV only. This needs an elevated PowerShell, so the user may have to run it.
3. Codex: the user approves the hooks once with `/hooks`. New sessions pick the hooks up; running ones do not.
4. On the TV, open Settings > Home > Top bar > Activity. Turn on "Show sessions", enter `<pc-ip>:47821` and the token from `~/.crushlauncher/claude-hub/token`.

Never print the token or `hook-secret` in chat. The user reads the token from the file and types it on the TV. Undo: `node tools/claude-hub/setup.js --uninstall`, `Remove-NetFirewallRule -DisplayName claude-hub`. Test the hub's code with `node tools/claude-hub/test.js`.

## News and wallpapers: how they work and how to change them

### News (the headlines above the rows)

- Code: `content/feed/`. `FeedModel.kt` holds the default sources, `FeedParsers.kt` the RSS/Atom, Bluesky and Reddit parsers, `FeedSettings.kt` the sources screen.
- A source has an id, name, `type` (`rss`, `bluesky` or `reddit`), `value` (feed URL, Bluesky handle or `whats-hot`, or subreddit) and a category (Canada, World, Tech, AI & Design, Balanced, Social, or Other). The list is stored as JSON in the `feed.sources` pref.
- **A user changes it on the TV:** Settings > Home > Rows > News sources. Add a source by type, category, name and value, hide a category or a single source, hold OK on a source to hide or remove it, and press OK to pick one up and reorder it. Settings > Home > News > "Load new articles" refetches now. "Top of Home" in Rows chooses News or Nothing for when no music plays.
- **A developer changes the defaults:** edit `DEFAULT_FEED_SOURCES` in `FeedModel.kt` (a one-line `rss(id, name, url, category)` each). Use a new, stable `id`. A user's saved list is not overwritten unless it is exactly the old default list (`OLD_DEFAULT_IDS`), so default changes only reach people who never edited their sources. Parsers never throw, so a bad feed just yields no items. Add or adjust a parser test in `app/src/test` when you touch `FeedParsers.kt`.
- Only add sources whose terms allow reading their public feed. No scraping or paywalled content.

### Wallpapers

There are three different things called wallpaper:

1. **Home background** (`ui/settings/Wallpaper.kt`). Six gradient presets (Midnight, Dusk, Ocean, Forest, Ember, Slate) or a custom image URL. The user sets it at Settings > Look > Background: pick a preset, or enter an `https://` image URL (http and other schemes are rejected). It is stored in the `wallpaper.value` pref as `preset:<id>` or the URL, and anything unrecognised falls back to Midnight. A developer adds a preset by adding a `WallpaperPreset(id, name, [dark, light])` to `WallpaperPresets`.
2. **Music wallpaper** (`media/viz/`). Shown above the rows while music plays. The user turns it on and chooses it at Settings > Music > "Music wallpaper" > Wallpaper: Drift Mag Archive, City drive (video), Aurora, and several YouTube channels (Rambalac, Ryan Celsius, Retro Footage, Retro Television Demo Videos, Retro Tuner Scene), or "All Wallpapers" to rotate. Registered in `Visualizers.kt`.
3. **Screensaver** (`dream/`). Chosen in Android's Screen saver settings (pick CrushLauncher), then Settings > Screensaver in the launcher. "Now Playing" shows album art.

To add video content for developers:
- City drive clips are Mixkit (Mixkit Free License) in `VideoWall.kt`: add `mixkit(<id>, "<what it shows>")` to `WallClips`. Clips must be H.264 MP4, 1280x720.
- YouTube channels are lists of video ids in `YouTubeWall.kt` (`WalkVideos`, `CelsiusVideos`, `CinematicVideos`, `PromoVideos`, `TunerVideos`). Only add videos that allow embedding, check the embed works, and keep the licence in mind. The app embeds the player and does not download anything.
- A new wallpaper type is a `Viz(id, name) { ... }` entry in `Visualizers.kt`.

## Releasing

`.\scripts\release.ps1 -Version 1.2.3` tags the commit and pushes the tag. GitHub Actions builds the signed APK, and `scripts/publish-release.ps1` copies it to the public releases repo (`bmchong90/CrushLauncher-releases`), where installed launchers look for updates. Release only when the user asks. Versions are `MAJOR.MINOR.PATCH`, and the working tree must be clean.

## Git

Work on a branch, not `main`. Do not push, open a PR, tag or release unless the user asks. Never commit secrets (keystores, tokens, `.env`, `local.properties`). This repo is public: keep personal details such as IP addresses, emails and device names out of code, docs and commit messages.
