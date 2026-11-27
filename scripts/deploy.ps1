<#
.SYNOPSIS
  Builds the signed release APK and installs it on a TV over the network (no GitHub release needed).
.EXAMPLE
  .\scripts\deploy.ps1 -Ip 192.168.1.50
#>
param(
    [Parameter(Mandatory = $true)][string]$Ip,
    [int]$Port = 5555
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot

# JDK: JAVA_HOME, else the newest jdk-17* under Program Files\Microsoft.
if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) {
    $jdk = Get-ChildItem (Join-Path $env:ProgramFiles 'Microsoft') -Directory -Filter 'jdk-17*' -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending | Select-Object -First 1
    if (-not $jdk) { throw 'No JDK 17 found. Set JAVA_HOME.' }
    $env:JAVA_HOME = $jdk.FullName
}

# Android SDK: ANDROID_HOME, else the default Android Studio location.
if (-not $env:ANDROID_HOME -or -not (Test-Path $env:ANDROID_HOME)) {
    $sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
    if (-not (Test-Path $sdk)) { throw 'Android SDK not found. Set ANDROID_HOME.' }
    $env:ANDROID_HOME = $sdk
}
$adb = Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe'
if (-not (Test-Path $adb)) { throw "adb not found at $adb" }

Push-Location $root
try {
    # Match the newest release tag, or Android refuses the install as a downgrade.
    $tag = git tag --list 'v*' --sort=-v:refname | Select-Object -First 1
    $version = if ($tag) { $tag.TrimStart('v') } else { '0.1.0' }
    & "$root\gradlew.bat" assembleRelease "-PcrushVersion=$version"
    if ($LASTEXITCODE -ne 0) { throw 'Gradle build failed.' }

    $apk = Get-ChildItem "$root\app\build\outputs\apk\release" -Filter '*.apk' | Select-Object -First 1
    if (-not $apk) { throw 'No APK was produced.' }
    if ($apk.Name -like '*unsigned*') {
        throw 'The release APK is unsigned. Create keystore.properties under .crushlauncher in your home folder, or set CRUSH_KEYSTORE_PROPERTIES.'
    }

    $target = "${Ip}:$Port"
    & $adb connect $target
    $devices = (& $adb devices) -join "`n"
    if ($devices -notmatch [regex]::Escape($target) + '\s+device') {
        throw "No device at $target. Enable network debugging on the TV and accept the prompt on screen."
    }

    $out = (& $adb -s $target install -r $apk.FullName) -join "`n"
    Write-Host $out
    if ($out -match 'INSTALL_FAILED_UPDATE_INCOMPATIBLE|signatures do not match') {
        throw "Signature mismatch: the TV has a build signed with a different key. Run 'adb -s $target uninstall com.crushlauncher' once (this clears launcher settings), then deploy again."
    }
    if ($out -notmatch 'Success') { throw 'adb install failed (see output above).' }
    Write-Host "Installed $($apk.Name) on $target."
    # An adb install leaves most of the app to the JIT until the TV's idle-time compile, so Home stutters for a while after
    # every deploy (frames of 150-500 ms on the Shield). Compiling it all now makes the build smooth from its first launch.
    & $adb -s $target shell cmd package compile -m speed -f com.crushlauncher | Out-Null
    Write-Host "Compiled ahead of time."
    # The install closes Crush; open it again so the restart is visibly deliberate.
    & $adb -s $target shell am start -n com.crushlauncher/.MainActivity | Out-Null
    Write-Host "Reopened Crush."
}
finally {
    Pop-Location
}
