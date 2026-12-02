<#
.SYNOPSIS
  Copies a finished release from the private repo to the public CrushLauncher-releases repo, where installed launchers look for updates.
  release.ps1 runs this after pushing a tag; run it alone to retry or to copy an older release.
.EXAMPLE
  .\scripts\publish-release.ps1 -Version 1.2.3
#>
param(
    [Parameter(Mandatory = $true)][string]$Version,
    [int]$WaitMinutes = 20
)
$ErrorActionPreference = 'Stop'

if ($Version -notmatch '^\d+\.\d+\.\d+$') { throw "Version must look like 1.2.3 (got '$Version')." }
$tag = "v$Version"
$private = 'bmchong90/CrushLauncher'
$public = 'bmchong90/CrushLauncher-releases'

# Windows PowerShell turns a native command's stderr into a terminating error under 'Stop', so relax it here.
function Test-Release([string]$Repo) { $ErrorActionPreference = 'Continue'; gh release view $tag -R $Repo *> $null; $LASTEXITCODE -eq 0 }

if (Test-Release $public) { Write-Host "$tag is already public."; return }

# CI creates the private release as its last step, so its existence means the signed APK is ready.
Write-Host "Waiting for GitHub Actions to publish $tag (up to $WaitMinutes min)..."
$deadline = (Get-Date).AddMinutes($WaitMinutes)
while ($true) {
    if (Test-Release $private) { break }
    if ((Get-Date) -gt $deadline) { throw "No release $tag after $WaitMinutes min. Check https://github.com/$private/actions, then rerun this script." }
    Start-Sleep -Seconds 20
}

$dir = Join-Path ([IO.Path]::GetTempPath()) "crush-release-$Version"
Remove-Item -Recurse -Force $dir -ErrorAction SilentlyContinue
New-Item -ItemType Directory $dir | Out-Null
try {
    gh release download $tag -R $private -p '*.apk' -D $dir
    if ($LASTEXITCODE -ne 0) { throw 'Downloading the APK failed.' }
    $apk = Get-ChildItem $dir -Filter *.apk | Select-Object -First 1
    if (-not $apk) { throw "Release $tag has no APK." }
    $notes = Join-Path $dir 'notes.md'
    gh release view $tag -R $private --json body -q .body | Set-Content -Encoding utf8 $notes

    gh release create $tag $apk.FullName -R $public --title "CrushLauncher $Version" --notes-file $notes
    if ($LASTEXITCODE -ne 0) { throw 'Creating the public release failed.' }
    Write-Host "Published: https://github.com/$public/releases/tag/$tag"
}
finally {
    Remove-Item -Recurse -Force $dir -ErrorAction SilentlyContinue
}
