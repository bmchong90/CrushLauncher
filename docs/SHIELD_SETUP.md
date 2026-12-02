# CrushLauncher on an Nvidia Shield TV

CrushLauncher is a custom home screen for Android TV. You install it from the APK file on the public Releases page: https://github.com/bmchong90/CrushLauncher-releases/releases

This guide uses ADB, a command-line tool, from a Windows PC. Run every command in PowerShell, from the folder where you saved the APK.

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
