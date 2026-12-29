# CrushLauncher on an Nvidia Shield TV

CrushLauncher is a custom home screen for Android TV. You install it from the APK file on the public Releases page: https://github.com/bmchong90/CrushLauncher-releases/releases

This guide uses ADB, a command-line tool, from a Windows PC. Run every command in PowerShell, from the folder where you saved the APK.

> AI agent (Claude Code or similar) doing this setup for someone? Follow section 14: it is the same steps with checks and stop points.

## 1. What you need

1. A Windows PC on the same network as the Shield.
2. ADB, which comes with Android platform-tools. If the Android SDK is installed, ADB is already at `%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe`. Otherwise, download "SDK Platform-Tools" from developer.android.com and unzip it.
3. The CrushLauncher APK, named `CrushLauncher-<version>.apk`, from the Releases page above.

If `adb` is not recognized, use the full path with `&` in front:

```
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" version
```

From here on, `adb` means that command.

## 2. Turn on developer mode on the Shield

1. Open Settings > Device Preferences > About.
2. Scroll to "Build" and press OK on the remote 7 times, until it says you are a developer.
3. Go back to Settings > Device Preferences > Developer options.
4. Turn on "Network debugging".
5. Note the Shield's IP address. It is shown in Developer options, and also under Settings > Network & Internet > (your network).

## 3. Connect from the PC

1. Connect to the Shield:

```
adb connect <shield-ip>:5555
```

2. The TV shows an "Allow USB debugging?" prompt. Tick "Always allow from this computer", then choose Allow.
3. Check the connection:

```
adb devices
```

The Shield should be listed with the word `device`. If it says `unauthorized`, see the troubleshooting section.

## 4. Install CrushLauncher

1. Install the APK:

```
adb install -r CrushLauncher-<version>.apk
```

2. Open the launcher once, without changing anything else:

```
adb shell am start -n com.crushlauncher/.MainActivity
```

3. The first start shows a short setup (city, stocks, content permission, music, extras, look). Every step can be skipped.
4. Confirm that it shows your apps and that you can move around with the remote.

## 5. Allow content rows

1. During setup, or right after it, the launcher asks for permission to read TV listings. Choose Allow.
2. This is how it shows "continue watching" and recommendations from YouTube and other apps.
3. If you dismissed the prompt, open the launcher's Settings > Content rows and choose "Grant access". Or grant the permission from the PC:

```
adb shell pm grant com.crushlauncher android.permission.READ_TV_LISTINGS
```

## 6. Make it the Home screen

Android TV has no setting for choosing a launcher. Instead, the stock launcher is disabled (not uninstalled).

> **Warning:** Do section 4 first. Only disable the stock launcher after CrushLauncher opens correctly. Keep the undo command in section 7 handy before you continue.

1. Confirm the stock launcher's package name:

```
adb shell pm list packages | findstr tvlauncher
```

Expected result: `com.google.android.tvlauncher`

2. Disable the stock launcher:

```
adb shell pm disable-user --user 0 com.google.android.tvlauncher
```

3. Press the Home button on the remote. CrushLauncher should open.

## 7. Undo: go back to the stock launcher

1. Re-enable the stock launcher:

```
adb shell pm enable com.google.android.tvlauncher
```

2. Press Home.

This also fixes a black screen on Home. That can happen if CrushLauncher was uninstalled while the stock launcher was disabled. ADB keeps working in that situation, so you can run this command to recover.

## 8. Updates

**One-time setup on the Shield:**

1. Go to Settings > Device Preferences > Security & restrictions > Unknown sources.
2. Turn on CrushLauncher.
3. Shortcut: the launcher's Settings > Updates screen has an "Allow installs" button that opens this page.

**Installing an update:**

1. When a new version is published, a dot appears on the Settings icon.
2. Select the icon. This opens Settings > Updates. Choose "Download and install", and confirm the system prompt.
3. Optional: "Automatic updates" on the same screen downloads new versions by itself. Android still asks you to confirm each install.

**Publishing a new version (repo owner only):**

1. From the repo folder, run:

```
.\scripts\release.ps1 -Version 1.2.3
```

This tags the current commit and pushes the tag. GitHub Actions builds the APK in a few minutes; the script waits for it, then copies the release to the public `bmchong90/CrushLauncher-releases` repo, which is where installed launchers look for updates. If that copy step fails, rerun it alone with `.\scripts\publish-release.ps1 -Version 1.2.3`.

2. Developer shortcut that skips GitHub. It builds and installs directly over the network:

```
.\scripts\deploy.ps1 -Ip <shield-ip>
```

## 9. Screensaver

1. Go to Settings > Device Preferences > Screen saver > Screen saver.
2. Choose CrushLauncher.
3. To pick which CrushLauncher screensaver is shown, open the launcher's own Settings > Screensaver.

## 10. Troubleshooting

- **`adb connect` fails, or `adb devices` says `unauthorized`:** Check that Network debugging is on (section 2) and that the PC and Shield are on the same network. Then accept the prompt on the TV, and run `adb connect` again.
- **Install fails with a signature mismatch:** An APK signed with a different key is already installed. Remove the old copy, then install again. This resets the launcher's settings:

```
adb uninstall com.crushlauncher
```

Then repeat step 4 of section 4.

- **Home still opens the old launcher:** The disable command did not run, or the package name is different. Repeat section 6, step 1, and check the name it prints.
- **Content rows are empty:** Grant the permission in section 5. Then open YouTube once, so it publishes its rows.
- **The Shield's IP address changed:** Reserve an address for the Shield in your router, or reconnect using the new address from section 2.

## 11. Spotify

This adds a small now-playing pill to the live strip, a full-screen player with a visualizer, and a background that follows the music. It needs Spotify Premium and the Spotify app installed on the Shield. The login happens on the PC, because the Shield has no browser.

1. Go to developer.spotify.com/dashboard and create an app. Add `http://127.0.0.1:8888/callback` as a redirect URI. Use exactly that address, not `localhost`. Copy the app's Client ID. The Client ID is not secret, but keep it out of the repository.
2. Check that the PC can reach the Shield (`adb devices` shows it, see section 3).
3. In the repository folder, run:

```
.\scripts\spotify-login.ps1 -ClientId <your client id> -Ip <shield-ip>
```

   For the emulator, use `-Emulator` instead of `-Ip`. A browser opens. Sign in to Spotify and approve. The script prints SUCCESS when the launcher has the link. It never prints or saves the tokens.
4. Open CrushLauncher on the Shield. The pill appears in the live strip. Press center on it to open the player. The play/pause key on the remote toggles playback while the pill is focused.

Notes:
- To start music without opening Spotify yourself, the launcher uses a Spotify Connect device. If none is active, it opens the Spotify app once, waits for it to appear, and then moves playback to it. If that fails, open Spotify once yourself and try again.
- Settings > Music has the link status, Unlink, and the switches for the pill, the home tint and sound-reactive visuals. Sound-reactive visuals ask for the audio permission. They use the sound the Shield is playing, never the microphone. If the device does not provide sound data, the visuals pulse at the track's tempo instead.
- To link a different account, run the script again.
- Pick "Now Playing" in Settings > Screensaver for a screensaver that shows the album art.
- Settings > Music > Source chooses between any app on the Shield (the default, next section), None and Spotify. An already linked Spotify stays selected until you change it.

## 12. Music from any app on the Shield

"Any app on this TV" is the default music source. It shows whatever is playing (YouTube, the Spotify app, Stremio and others) in the same card, player and home glow. It needs no Spotify account. Play, pause, next and previous go to the app that is playing.

### One-time command to allow it (Shield and other TVs without the screen)

Android ties media access to "notification access". The Shield has no screen to grant it, so run this once from your PC (after section 3):

```
adb shell cmd notification allow_listener com.crushlauncher/com.crushlauncher.media.MediaAccessService
```

Then open Settings > Music. It says "Can see what is playing". Start something playing in any app.

On TVs that do have the screen, Settings > Music shows "Allow access to see what's playing"; it opens that screen, where you switch on CrushLauncher.

Notes:
- The launcher only asks which media is playing. It does not read, keep or send any notification.
- Apps that publish no title are ignored. Apps that give no album art show a plain tile.
- To take the access away, switch it off in the notification access screen, or run `adb shell cmd notification disallow_listener com.crushlauncher/com.crushlauncher.media.MediaAccessService`.

## 13. Claude Code and Codex sessions on the TV (optional)

Shows what your Claude Code and Codex sessions are doing (working, needs input, done) beside the bar. A small hub runs on your PC, the agents report to it through hooks, and the TV reads it over your home network. The hub has no window: the first session starts it, and later ones start it again if it stopped. Only sessions on this PC show, not cloud ones. See `tools/claude-hub/README.md` for optional desktop monitoring, decision previews, and details on what is sent.

You need Node 22 or newer and this repository on the PC. Run the commands from the repository folder.

1. Install the hub. It lists what it will change and asks before doing it (`--dry-run` only lists). It copies the hub to `~/.crushlauncher/claude-hub/app`, adds the hooks to Claude Code and Codex (yours are kept, with a copy of each edited file), and removes the old `ClaudeHub` sign-in task that opened a window:

```
node tools\claude-hub\setup.js
```

   Add `--privacy on` to show only project names and status on the TV.
2. Let the TV in through the firewall. In an elevated PowerShell (private network profile only). If Windows asks whether to allow Node, choose Cancel: this rule is narrower. Never forward this port on your router.

```
New-NetFirewallRule -DisplayName "claude-hub" -Direction Inbound -Protocol TCP -LocalPort 47821 -RemoteAddress <shield-ip> -Profile Private -Action Allow
```

3. Codex only: open it in a terminal, type `/hooks` and approve the new hooks once. Then start new sessions; running ones keep the old settings. Sessions inside T3 Code use the same hooks (if you gave an agent its own home folder there, run setup again with `CLAUDE_CONFIG_DIR` or `CODEX_HOME` set to it).
4. On the TV, open Settings > Home > Top bar > Activity. Turn on "Show sessions", enter `<pc-ip>:47821` as the host and the token from `~/.crushlauncher/claude-hub/token`, then start a session and watch it appear.

After updating this repository, run setup again: the installed copy does not change by itself.

Troubleshooting:
- **Nothing shows:** open `http://localhost:47821/status` on the PC with the header `Authorization: Bearer <token>`. No answer or no sessions means the hooks are not running (steps 1 and 3). Sessions there but not on the TV means the firewall rule or the host/token on the TV.
- **The hub does not start:** run `node ~/.crushlauncher/claude-hub/app/hub.js` in a terminal to see the error.
- **New token:** delete `~/.crushlauncher/claude-hub/token`, run setup again, and enter the new token on the TV.
- **PC address changed:** reserve an address for the PC in your router, then update the host on the TV.
- **Remove it:** `node tools\claude-hub\setup.js --uninstall`, then `Remove-NetFirewallRule -DisplayName claude-hub` in an elevated PowerShell.

## 14. For AI agents: running this setup for someone

A runbook for a coding agent with a shell on the user's Windows PC. It covers sections 1 to 8 and 12, plus section 13 (Claude hub) if the user wants it (step 10). Section 11 (Spotify) stays with the user, see the end.

### Ground rules

- The user does everything on the TV itself: developer mode, network debugging, the "Allow debugging" prompt, looking at the screen. You cannot press the remote. Say exactly what to do and wait for "done".
- Run each step's check and compare it with the expected output before moving on. On anything else, stop and tell the user what you saw.
- Stop and ask the user first before you:
  - download anything (platform-tools, the APK): say the file, where it comes from and roughly how big it is;
  - change what the Home button opens (step 7). Only bring this up after the user has chosen "replace Home" in step 0;
  - allow app installs for updates (step 8);
  - uninstall CrushLauncher. This erases all launcher settings and they cannot be restored (backup is off).
- Never uninstall `com.google.android.tvlauncher`; at most disable it, and only with the user's yes in step 7. Never factory reset, never change other apps or system settings.
- ADB commands can wake the TV over HDMI-CEC. Tell the user before the first one.
- Never use `input keyevent HOME` as a test. Some Shields remap Home, so it proves nothing. Start the launcher with `am start`, and check Home with the resolve command in step 7 or by asking the user.
- Pass `-s <ip>:5555` to every adb command. Use PowerShell.

### Steps

**0. Ask how they want to use it.** Before anything else, ask:

> Do you want CrushLauncher as an app you open from your apps list, or do you want it to replace the Shield's home screen, so the Home button opens it?

- **As an app:** do steps 1 to 6, 8 and 9, and skip step 7. Nothing about Home changes. They open CrushLauncher from the Shield's apps row like any other app.
- **Replace Home:** do every step. Explain the two ways of doing it only when you reach step 7.

**1. Find adb.** Try `adb version`, then `& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" version`. If neither works, ask before downloading "SDK Platform-Tools for Windows" from developer.android.com, unzip it to `C:\platform-tools`, and run `$env:Path += ";C:\platform-tools"`. Expected: `Android Debug Bridge version ...`.

**2. Get the APK.** Ask before downloading. This finds the newest one and downloads it to the current folder:

```
$r = Invoke-RestMethod https://api.github.com/repos/bmchong90/CrushLauncher-releases/releases/latest
$a = $r.assets | Where-Object name -like '*.apk' | Select-Object -First 1
Invoke-WebRequest $a.browser_download_url -OutFile $a.name
```

Check: the file exists and its size matches `$a.size`.

**3. Shield side (the user does this).** Walk them through section 2 and get the IP address from them.

**4. Connect.** Run `adb connect <ip>:5555` and tell the user to accept the prompt on the TV, ticking "Always allow". Then run `adb devices`.
Expected: a line `<ip>:5555	device`. `unauthorized` means the prompt was not accepted: ask again, then reconnect. `failed to connect` means network debugging is off or the IP is wrong.

**5. Install and open.**

```
adb -s <ip>:5555 install -r <apk>
adb -s <ip>:5555 shell am start -n com.crushlauncher/.MainActivity
```

Expected: `Success`, and `adb -s <ip>:5555 shell pidof com.crushlauncher` prints a number. `INSTALL_FAILED_UPDATE_INCOMPATIBLE` means a copy signed with another key is installed: stop and ask (uninstalling erases its settings). `INSTALL_FAILED_VERSION_DOWNGRADE` means a newer version is already installed: say so and skip the install.
Ask the user to finish or skip the setup screens on the TV and confirm they can see their apps.

**6. Permissions.**

```
adb -s <ip>:5555 shell pm grant com.crushlauncher android.permission.READ_TV_LISTINGS
adb -s <ip>:5555 shell cmd notification allow_listener com.crushlauncher/com.crushlauncher.media.MediaAccessService
```

Expected: both print nothing. The first fills the content rows. The second lets the launcher see what is playing in any app; it only reads the media session, never notification text.

**7. Make it Home (only if they chose "replace Home" in step 0).** Android TV has no setting for picking a home screen. Explain both options and let the user pick:

- **A. Remap the Home button (changes nothing on the Shield's system).** The user installs a button-remapping app from the Play Store on the Shield, such as Button Mapper (by flar2), turns on its accessibility service when it asks, and sets the Home button to open CrushLauncher. This is all done on the TV, following that app's own instructions; you have nothing to run. Undo: remove the mapping or uninstall that app. Downside: the Shield's own home screen is still there, so it shows after a restart and wherever Android opens "home" by itself.
- **B. Switch off the stock launcher (what the repo owner uses).** One adb command disables the Shield's built-in launcher package, `com.google.android.tvlauncher`, so Android uses CrushLauncher as the only home screen. **Tell the user plainly before you run it:** this changes the Shield's system state. It switches off a built-in Google app, and that stays in place after restarts. Nothing is deleted, and one command undoes it. Get a clear yes, and show them the undo command (section 7) first.

For option A, the check is the user pressing Home and confirming that CrushLauncher opens. Then go to step 8.

For option B:

```
adb -s <ip>:5555 shell pm disable-user --user 0 com.google.android.tvlauncher
adb -s <ip>:5555 shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
```

Expected: the first prints `... new state: disabled-user`. The last line of the second is `com.crushlauncher/.MainActivity`. Ask the user to press Home and confirm CrushLauncher opens. If they see a black screen or anything else, undo straight away: `adb -s <ip>:5555 shell pm enable com.google.android.tvlauncher`.

**8. In-app updates (ask first).** This is the "Unknown sources" switch for CrushLauncher, so the launcher can install its own updates:

```
adb -s <ip>:5555 shell appops set com.crushlauncher REQUEST_INSTALL_PACKAGES allow
```

Check: `adb -s <ip>:5555 shell appops get com.crushlauncher REQUEST_INSTALL_PACKAGES` prints `allow`.

**9. Final check.** Report these to the user:

- `adb -s <ip>:5555 shell dumpsys package com.crushlauncher | findstr versionName` shows the version you installed.
- Option B only: the HOME resolve check from step 7 shows `com.crushlauncher/.MainActivity`.
- The user confirms that Settings > Music says "Can see what is playing" and, if they replaced Home, that Home opens CrushLauncher.

**10. Agents hub (only if they want Claude Code or Codex sessions on the TV; ask first).** Follow section 13. Run `node tools/claude-hub/setup.js --dry-run`, show the user what it lists, and run it with `--yes` only after they agree. Ask before the firewall rule too (it needs an elevated PowerShell, so the user may have to run it). The user approves the Codex hooks themselves with `/hooks`. Never print the token or `hook-secret` in chat: the user reads the token from `~/.crushlauncher/claude-hub/token` and types it on the TV (Settings > Home > Top bar > Activity), or you pass it only to the on-TV entry, never to any other service. Check: the hub answers `/status` with the bearer token, and the user sees a session appear on the TV. To undo: `node tools/claude-hub/setup.js --uninstall` and `Remove-NetFirewallRule -DisplayName claude-hub`.

Then tell the user what changed on their Shield and how to undo it: nothing (app only), the remap in their button app (option A), or `pm enable com.google.android.tvlauncher` (option B, section 7). Also tell them that updates show up as a dot on the launcher's Settings icon, and that the Shield's IP can change (reserving it in the router stops that).

### Spotify

Linking an account needs the repo owner to add the user's Spotify email to their Spotify developer app, then a sign-in in the user's own browser (section 11). The user types their own Spotify password. Never type it, and never ask for or print tokens. If the user has the owner's Client ID and `spotify-login.ps1`, you may run the script for them. It prints `SUCCESS` or `FAILED: <reason>`.
