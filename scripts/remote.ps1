# Use this terminal as a TV remote over adb (the emulator window's own remote can ignore key presses).
# Arrows, Enter = OK, Esc or Backspace = Back, H = Home, M = long-press OK (menu), Q = quit.
param([string]$Device = 'emulator-5554')
$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
$keys = @{ UpArrow = '19'; DownArrow = '20'; LeftArrow = '21'; RightArrow = '22'; Enter = '23'; Escape = '4'; Backspace = '4'; H = '3'; M = '--longpress 23' }
Write-Host 'Remote ready: arrows, Enter = OK, Esc = Back, H = Home, M = menu, Q = quit'
while ($true) {
    $k = [Console]::ReadKey($true).Key.ToString()
    if ($k -eq 'Q') { break }
    if ($keys.ContainsKey($k)) { & $adb -s $Device shell "input keyevent $($keys[$k])" }
}
