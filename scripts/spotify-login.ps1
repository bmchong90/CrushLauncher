<#
.SYNOPSIS
  Links CrushLauncher to your Spotify account. Run on the PC; the TV needs no browser.
.EXAMPLE
  .\scripts\spotify-login.ps1 -ClientId <your client id> -Ip 192.168.1.50
  .\scripts\spotify-login.ps1 -ClientId <your client id> -Emulator
.NOTES
  Needs a Spotify app (developer.spotify.com/dashboard) with the redirect URI http://127.0.0.1:8888/callback.
  Tokens are never printed or saved on the PC; they go straight to the launcher over ADB.
#>
param(
    [Parameter(Mandatory = $true)][string]$ClientId,
    [string]$Ip,
    [int]$Port = 5555,
    [switch]$Emulator
)

$ErrorActionPreference = 'Stop'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$Redirect = 'http://127.0.0.1:8888/callback'
$Scopes = 'user-read-playback-state user-modify-playback-state user-read-currently-playing playlist-read-private playlist-read-collaborative user-read-recently-played user-library-read'

function Fail([string]$Message) {
    Write-Host "FAILED: $Message" -ForegroundColor Red
    exit 1
}

function ConvertTo-Base64Url([byte[]]$Bytes) {
    [Convert]::ToBase64String($Bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}

if ($ClientId -notmatch '^[A-Za-z0-9]{16,64}$') { Fail 'The client id looks wrong (expected letters and digits only).' }
if (-not $Emulator -and -not $Ip) { Fail 'Pass -Ip <the Shield address>, or -Emulator to use the running emulator.' }

# Find adb: ANDROID_HOME, then the default SDK location, then PATH.
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
$adb = Join-Path $sdk 'platform-tools\adb.exe'
if (-not (Test-Path $adb)) {
    $found = Get-Command adb -ErrorAction SilentlyContinue
    if ($found) { $adb = $found.Source } else { Fail "adb not found. Set ANDROID_HOME to your Android SDK folder." }
}

# PKCE: a random verifier, its SHA-256 as the challenge, and a random state to tie the callback to this run.
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
$bytes = New-Object byte[] 64
$rng.GetBytes($bytes)
$verifier = ConvertTo-Base64Url $bytes
$sha = [Security.Cryptography.SHA256]::Create()
$challenge = ConvertTo-Base64Url ($sha.ComputeHash([Text.Encoding]::ASCII.GetBytes($verifier)))
$stateBytes = New-Object byte[] 16
$rng.GetBytes($stateBytes)
$state = ConvertTo-Base64Url $stateBytes

$query = @(
    'response_type=code',
    "client_id=$ClientId",
    "redirect_uri=$([Uri]::EscapeDataString($Redirect))",
    "scope=$([Uri]::EscapeDataString($Scopes))",
    'code_challenge_method=S256',
    "code_challenge=$challenge",
    "state=$state"
) -join '&'

$listener = New-Object System.Net.HttpListener
$listener.Prefixes.Add('http://127.0.0.1:8888/')
try { $listener.Start() } catch { Fail 'Port 8888 is in use. Close whatever uses it and try again.' }

function Send-Page($Context, [int]$Status, [string]$Text) {
    $html = [Text.Encoding]::UTF8.GetBytes("<html><body style='font-family:sans-serif;background:#111;color:#eee;padding:3em'><h2>$Text</h2></body></html>")
    $Context.Response.StatusCode = $Status
    $Context.Response.ContentType = 'text/html; charset=utf-8'
    $Context.Response.OutputStream.Write($html, 0, $html.Length)
    $Context.Response.Close()
}

$code = $null
try {
    Write-Host 'Opening the Spotify sign-in page in your browser...'
    Start-Process "https://accounts.spotify.com/authorize?$query"

    $deadline = (Get-Date).AddMinutes(3)
    while (-not $code) {
        $remaining = [int]($deadline - (Get-Date)).TotalMilliseconds
        if ($remaining -le 0) { Fail 'Timed out waiting for the sign-in (3 minutes).' }
        $pending = $listener.GetContextAsync()
        if (-not $pending.Wait($remaining)) { Fail 'Timed out waiting for the sign-in (3 minutes).' }
        $ctx = $pending.Result
        if ($ctx.Request.Url.AbsolutePath -ne '/callback') { Send-Page $ctx 404 'Not found'; continue }
        $q = $ctx.Request.QueryString
        if ($q['state'] -ne $state) { Send-Page $ctx 400 'State mismatch. Close this tab and run the script again.'; Fail 'The sign-in answer did not match this run (state mismatch).' }
        if ($q['error']) { Send-Page $ctx 400 'Spotify sign-in was not completed.'; Fail "Spotify answered: $($q['error'])" }
        if (-not $q['code']) { Send-Page $ctx 400 'No code received.'; Fail 'Spotify sent no authorization code.' }
        $code = $q['code']
        Send-Page $ctx 200 'Signed in. You can close this tab and return to the terminal.'
    }
} finally {
    $listener.Stop()
    $listener.Close()
}

try {
    $tokens = Invoke-RestMethod -Method Post -Uri 'https://accounts.spotify.com/api/token' `
        -ContentType 'application/x-www-form-urlencoded' `
        -Body @{ grant_type = 'authorization_code'; code = $code; redirect_uri = $Redirect; client_id = $ClientId; code_verifier = $verifier }
} catch {
    Fail "Spotify refused the code exchange. Check the client id and that the redirect URI $Redirect is added to your Spotify app."
}
$refresh = $tokens.refresh_token
if (-not $refresh -or $refresh -notmatch '^[A-Za-z0-9_.~+/=-]{20,600}$') { Fail 'Spotify returned no usable refresh token.' }

if ($Emulator) {
    $target = @('-e')
} else {
    $address = "${Ip}:$Port"
    & $adb connect $address | Out-Null
    $target = @('-s', $address)
}

# The token passed the pattern above, so it is safe to pass to the device shell unquoted.
$out = (& $adb @target shell am broadcast -n com.crushlauncher/.media.SpotifyHandoffReceiver `
        -a com.crushlauncher.SPOTIFY_HANDOFF --es clientId $ClientId --es refreshToken $refresh) -join "`n"
$refresh = $null
$tokens = $null

if ($out -match 'result=1') {
    Write-Host 'SUCCESS: Spotify is linked. Open CrushLauncher on the TV; the now-playing pill appears in the live strip.' -ForegroundColor Green
} elseif ($out -match 'result=2') {
    Fail 'The launcher rejected the values. Update CrushLauncher to a build that includes Spotify and try again.'
} else {
    Fail 'Could not reach the launcher over ADB. Check that the TV is connected (adb devices) and that this CrushLauncher build includes Spotify.'
}
