# AdobeQuiet v1.4 - Arak Lab Tools
# ทำให้ Creative Cloud, Acrobat และ ACDSee ทำงานเฉพาะตอนที่ผู้ใช้เปิดเอง
# ไม่ลบไฟล์ของ Adobe ไม่แตะระบบตรวจสิทธิ์ (AdobeGCClient / AGS) และคืนค่าเดิมได้ทุกอย่าง
param(
  [ValidateSet('Setup','Undo','Close','Open','AdminOn','AdminOff')][string]$Mode = 'Setup',
  [switch]$Quiet
)
$ErrorActionPreference = 'Stop'
$Version   = '1.4'
$Title     = "AdobeQuiet v$Version"
$Root      = Split-Path -Parent $PSScriptRoot
$LogFile   = Join-Path $Root 'logs\AdobeQuiet.log'
$StateDir  = Join-Path $env:LOCALAPPDATA 'AdobeQuiet'
$PlanFile  = Join-Path $StateDir 'plan.json'
$UserBack  = Join-Path $StateDir 'backup-user.json'
$AdminBack = Join-Path $StateDir 'backup-admin.json'
$CcExe     = 'C:\Program Files\Adobe\Adobe Creative Cloud\ACC\Creative Cloud.exe'
$PsExe     = Join-Path $env:SystemRoot 'System32\WindowsPowerShell\v1.0\powershell.exe'
$Blocked   = 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Shell Extensions\Blocked'
$StartRx   = 'Adobe Creative Cloud|CCXProcess|CCLibrary|CoreSync|Adobe Desktop Service|acrotray|Acrobat Assistant|AdobeCollabSync|Acrobat Synchronizer|\\ACD Systems\\|ACDSee|ACDInTouch'
$ShellRx   = '\\CoreSyncExtension\\|\\Adobe Sync\\|CoreSync|\\Adobe OS Extension\\|AdobeExplorerExtension'
$LinkOpen  = "Creative Cloud (ปิดแล้วปิดจริง) v$Version.lnk"
$LinkClose = "ปิดตัวที่ค้างเบื้องหลัง (Adobe + ACDSee) v$Version.lnk"
Add-Type -AssemblyName System.Windows.Forms

function Log([string]$m) {
  $line = '{0}  [{1}] {2}' -f (Get-Date).ToString('yyyy-MM-dd HH:mm:ss', [Globalization.CultureInfo]::InvariantCulture), $Mode, $m
  for ($i = 0; $i -lt 5; $i++) {
    try { [void](New-Item -ItemType Directory -Force (Split-Path $LogFile)); [IO.File]::AppendAllText($LogFile, $line + "`r`n", [Text.UTF8Encoding]::new($true)); return } catch { Start-Sleep -Milliseconds 200 }
  }
}
function Box([string]$text, [string]$buttons = 'OK', [string]$icon = 'Information') {
  Log "BOX: $($text -replace '\s*\r?\n\s*',' / ')"
  if ($Quiet) { if ($buttons -eq 'YesNo') { return 'Yes' } else { return 'OK' } }
  $f = New-Object System.Windows.Forms.Form; $f.TopMost = $true
  try { return [string][System.Windows.Forms.MessageBox]::Show($f, $text, $Title, $buttons, $icon) } finally { $f.Dispose() }
}
function Read-List($file) { if (Test-Path -LiteralPath $file) { return @((Get-Content -Raw -Encoding UTF8 -LiteralPath $file | ConvertFrom-Json) | ForEach-Object { $_ }) } ; return @() }
function Save-List($file, $list) { [void](New-Item -ItemType Directory -Force (Split-Path $file)); ConvertTo-Json -InputObject @($list) -Depth 5 | Set-Content -LiteralPath $file -Encoding UTF8 }

# ---------- รายการเปิดเองตอนเข้าวินโดวส์ (วิธีเดียวกับปุ่ม Disable ใน Task Manager) ----------
function Get-StartupItems($p) {   # ชื่อ -> คำสั่ง (ทั้งในรีจิสทรีและโฟลเดอร์ Startup)
  $h = [ordered]@{}
  if ($p.Run -and (Test-Path $p.Run)) { $k = Get-Item $p.Run; foreach ($n in $k.GetValueNames()) { if ($n) { $h[$n] = [string]$k.GetValue($n) } } }
  if ($p.Dir -and (Test-Path -LiteralPath $p.Dir)) { foreach ($l in Get-ChildItem -LiteralPath $p.Dir -File -Force) { $t = ''; if ($l.Extension -eq '.lnk') { try { $t = (New-Object -ComObject WScript.Shell).CreateShortcut($l.FullName).TargetPath } catch {} }; $h[$l.Name] = $t } }
  return $h
}
function Disable-Startup($pairs) {
  foreach ($p in $pairs) {
    $items = Get-StartupItems $p
    foreach ($n in @($items.Keys)) {
      if ("$n $($items[$n])" -notmatch $StartRx) { continue }
      $old = $null
      if (Test-Path $p.Approved) { $old = (Get-Item $p.Approved).GetValue($n) } else { [void](New-Item -Path $p.Approved -Force) }
      if ($old -and ($old[0] % 2) -eq 1) { Log "startup: '$n' ปิดอยู่แล้ว"; continue }
      $new = [byte[]](@(3,0,0,0) + [BitConverter]::GetBytes([DateTime]::Now.ToFileTime()))
      [void](New-ItemProperty -Path $p.Approved -Name $n -PropertyType Binary -Value $new -Force)
      Log "startup: ปิด '$n'"
      [pscustomobject]@{ kind = 'startup'; key = $p.Approved; name = $n; old = $(if ($old) { [BitConverter]::ToString($old) } else { '' }) }
    }
  }
}
function Restore-Startup($items) {
  foreach ($i in $items) {
    if ($i.kind -ne 'startup' -or -not (Test-Path $i.key)) { continue }
    if ($i.old) { [void](New-ItemProperty -Path $i.key -Name $i.name -PropertyType Binary -Value ([byte[]]($i.old -split '-' | ForEach-Object { [Convert]::ToByte($_, 16) })) -Force) }
    else { Remove-ItemProperty -Path $i.key -Name $i.name -ErrorAction SilentlyContinue }
    Log "startup: คืนค่า '$($i.name)'"
  }
}
$SA = 'SOFTWARE\Microsoft\Windows\CurrentVersion'
$UserPairs  = @(
  @{ Run = "HKCU:\$SA\Run"; Approved = "HKCU:\$SA\Explorer\StartupApproved\Run" },
  @{ Dir = [Environment]::GetFolderPath('Startup'); Approved = "HKCU:\$SA\Explorer\StartupApproved\StartupFolder" })
$AdminPairs = @(
  @{ Run = "HKLM:\$SA\Run"; Approved = "HKLM:\$SA\Explorer\StartupApproved\Run" },
  @{ Run = 'HKLM:\SOFTWARE\WOW6432Node\Microsoft\Windows\CurrentVersion\Run'; Approved = "HKLM:\$SA\Explorer\StartupApproved\Run32" },
  @{ Dir = [Environment]::GetFolderPath('CommonStartup'); Approved = "HKLM:\$SA\Explorer\StartupApproved\StartupFolder" })

# ---------- ส่วนของ Adobe ที่ฝังใน File Explorer ----------
function Find-ShellParts {
  $found = @{}
  $add = { param($id, $from)
    if ("$id" -notmatch '^\{[0-9A-Fa-f-]{36}\}$') { return }
    foreach ($b in 'SOFTWARE\Classes\CLSID', 'SOFTWARE\Classes\WOW6432Node\CLSID') {
      $sub = [Microsoft.Win32.Registry]::LocalMachine.OpenSubKey("$b\$id\InprocServer32")
      if ($sub) { $dll = [string]$sub.GetValue(''); $sub.Close(); if ($dll -match $ShellRx) { $found["$id".ToUpper()] = "$from -> $dll" } }
    }
  }
  $lm = [Microsoft.Win32.Registry]::LocalMachine
  $places = @('SOFTWARE\Microsoft\Windows\CurrentVersion\Explorer\ShellIconOverlayIdentifiers')
  foreach ($c in '*','AllFilesystemObjects','Directory','Directory\Background','Folder','Drive') {
    foreach ($h in 'ContextMenuHandlers','PropertySheetHandlers','CopyHookHandlers','DragDropHandlers') { $places += "SOFTWARE\Classes\$c\shellex\$h" }
  }
  foreach ($p in $places) {
    $k = $lm.OpenSubKey($p); if (-not $k) { continue }
    foreach ($s in $k.GetSubKeyNames()) { $sk = $k.OpenSubKey($s); $v = [string]$sk.GetValue(''); $sk.Close(); & $add $v "$p\$s"; & $add $s "$p\$s" }
    $k.Close()
  }
  try {   # เมนูคลิกขวาแบบ Windows 11 ลงทะเบียนเป็นแพ็กเกจ
    foreach ($pkg in (Get-AppxPackage | Where-Object { "$($_.Name) $($_.Publisher)" -match 'Adobe' })) {
      $mf = Join-Path $pkg.InstallLocation 'AppxManifest.xml'
      if (-not (Test-Path -LiteralPath $mf)) { continue }
      $x = [xml](Get-Content -Raw -Encoding UTF8 -LiteralPath $mf)
      foreach ($c in $x.SelectNodes("//*[local-name()='Class']")) { if ($c.Path -match $ShellRx) { $id = "{$($c.Id.Trim('{}').ToUpper())}"; $found[$id] = "$($pkg.Name) -> $($c.Path)" } }
    }
  } catch { Log "อ่านรายการแพ็กเกจไม่ได้: $($_.Exception.Message)" }
  return $found
}
function Log-Survey {   # จดไว้ใช้หาต่อ ไม่แก้อะไร
  $lm = [Microsoft.Win32.Registry]::LocalMachine; $o = @{}
  foreach ($p in 'SOFTWARE\Microsoft\Windows\CurrentVersion\Explorer\ShellIconOverlayIdentifiers','SOFTWARE\Classes\*\shellex\ContextMenuHandlers','SOFTWARE\Classes\AllFilesystemObjects\shellex\ContextMenuHandlers','SOFTWARE\Classes\Directory\shellex\ContextMenuHandlers','SOFTWARE\Classes\Directory\Background\shellex\ContextMenuHandlers','SOFTWARE\Classes\Folder\shellex\ContextMenuHandlers') {
    $k = $lm.OpenSubKey($p); if (-not $k) { continue }
    foreach ($n in $k.GetSubKeyNames()) { $sk = $k.OpenSubKey($n); $v = [string]$sk.GetValue(''); $sk.Close()
      foreach ($id in $v, $n) { if ($id -match '^\{[0-9A-Fa-f-]{36}\}$') { $c = $lm.OpenSubKey("SOFTWARE\Classes\CLSID\$id\InprocServer32"); if ($c) { $d = [string]$c.GetValue(''); $c.Close(); if ($d -and $d -notmatch '(?i)\\Windows\\') { $o[$d] = "$n" } } } } }
    $k.Close()
  }
  Log "สำรวจ: ตัวที่ฝังในหน้าต่างโฟลเดอร์ (ไม่ใช่ของ Windows) = $(($o.Keys | Sort-Object | ForEach-Object { "$($o[$_].Trim()) -> $_" }) -join ' | ')"
  $e = @(Get-Process explorer -ErrorAction SilentlyContinue | Select-Object -First 1); $mod = @(); try { $mod = @($e[0].Modules | ForEach-Object { $_.FileName }) } catch {}
  Log "สำรวจ: explorer โหลด $($mod.Count) ไฟล์ ที่ไม่ใช่ของ Windows = $(($mod | Where-Object { $_ -notmatch '(?i)^C:\\Windows\\|\\WindowsApps\\Microsoft' } | Sort-Object -Unique) -join ' | ')"
  $st = foreach ($p in $UserPairs + $AdminPairs) { $it = Get-StartupItems $p; foreach ($n in $it.Keys) { $v = $null; if (Test-Path $p.Approved) { $v = (Get-Item $p.Approved).GetValue($n) }; "$n=$(if ($v -and ($v[0] % 2) -eq 1) { 'ปิด' } else { 'เปิด' })" } }
  Log "สำรวจ: รายการเปิดเองตอนเปิดคอม = $($st -join ', ')"
  Log "สำรวจ: บริการ = $((Get-Service -ErrorAction SilentlyContinue | Where-Object { "$($_.Name) $($_.DisplayName)" -match 'Adobe|Acrobat|ACDSee|ACD Systems' } | ForEach-Object { "$($_.DisplayName) [$($_.Status)]" }) -join ', ')"
}
function Get-LoadedParts {
  $r = @()
  foreach ($e in @(Get-Process explorer -ErrorAction SilentlyContinue)) { try { $r += @($e.Modules | Where-Object { $_.FileName -match $ShellRx } | ForEach-Object { $_.FileName }) } catch {} }
  return @($r | Sort-Object -Unique)
}
function Restart-Explorer {
  $open = @()
  try { $open = @((New-Object -ComObject Shell.Application).Windows() | ForEach-Object { try { if ($_.FullName -match 'explorer\.exe$') { $_.Document.Folder.Self.Path } } catch {} } | Where-Object { $_ } | Sort-Object -Unique) } catch {}
  Log "เปิด File Explorer ใหม่ (โฟลเดอร์ที่เปิดอยู่ $($open.Count) อัน)"
  $sid = (Get-Process -Id $PID).SessionId
  Get-Process explorer -ErrorAction SilentlyContinue | Where-Object { $_.SessionId -eq $sid } | Stop-Process -Force -ErrorAction SilentlyContinue
  for ($i = 0; $i -lt 10; $i++) { Start-Sleep -Milliseconds 500; if (Get-Process explorer -ErrorAction SilentlyContinue) { break } }
  if (-not (Get-Process explorer -ErrorAction SilentlyContinue)) { Start-Process explorer.exe }
  Start-Sleep -Seconds 3
  foreach ($p in $open) { Start-Process explorer.exe -ArgumentList "`"$p`"" }
}

# ---------- ปิดตัวที่ค้าง ----------
$CcNames     = 'Creative Cloud','Creative Cloud Helper','CreativeCloudHelper','Creative Cloud UI Helper'
$HelperNames = $CcNames + @('CoreSync','Adobe Desktop Service','AdobeDesktopService','CCXProcess','CCLibrary','AdobeIPCBroker','Adobe CEF Helper','AdobeCEFHelper','AdobeNotificationClient')
$BusyNames   = 'Adobe Installer','AdobeInstaller','HDHelper','Adobe Update Helper'
function Test-Installing { return [bool]@(Get-Process -ErrorAction SilentlyContinue | Where-Object { $BusyNames -contains $_.Name -or "$($_.Path)" -match '\\Adobe Desktop Common\\HDBox\\' }).Count }
# โปรแกรมทำงานของ Adobe: ห้ามปิดทุกตัว นับว่าเปิดอยู่แม้ไม่มีหน้าต่าง (เช่น กำลัง Render)
$script:AcrobatIdle = $false
$AppNames = [ordered]@{ '^Photoshop' = 'Photoshop'; '^Illustrator' = 'Illustrator'; '^(AfterFX|aerender)' = 'After Effects'; '^Adobe Premiere Pro' = 'Premiere Pro'; '^Adobe Media Encoder' = 'Media Encoder'; '^Bridge$|^Adobe Bridge' = 'Bridge'; '^Lightroom' = 'Lightroom'; '^(Acrobat|AcroRd32)$' = 'Acrobat'; '^InDesign' = 'InDesign'; '^Adobe Audition' = 'Audition'; '^(Animate|Dreamweaver|Character Animator|InCopy|XD)$' = '' }
function Get-OpenAdobeApps {
  $r = @()
  foreach ($p in @(Get-Process -ErrorAction SilentlyContinue)) {
    if ($HelperNames -contains $p.Name -or $BusyNames -contains $p.Name) { continue }
    $path = "$($p.Path)"
    if ($path -and $path -notmatch '\\Adobe') { continue }
    $hit = $AppNames.Keys | Where-Object { $p.Name -match $_ } | Select-Object -First 1
    if ($hit -and $AppNames[$hit] -eq 'Acrobat' -and $p.MainWindowHandle -eq 0 -and $script:AcrobatIdle) { continue }
    if ($hit) { $r += $(if ($AppNames[$hit]) { $AppNames[$hit] } else { $p.Name }) }
    elseif ($p.MainWindowHandle -ne 0 -and $path -match '^C:\\Program Files( \(x86\))?\\Adobe\\' -and $path -notmatch '\\Adobe Creative Cloud|\\Adobe Sync\\|\\Acrobat') { $r += $p.Name }
  }
  return @($r | Sort-Object -Unique)
}
# Acrobat / ACDSee: ปิดเฉพาะเมื่อไม่มีหน้าต่างเปิดอยู่ และไม่ได้กำลังทำงาน (พิมพ์ แปลงไฟล์ ฯลฯ)
$Groups = @(
  @{ name = 'Acrobat'; test = { param($p) @('Acrobat','AcroRd32','acrodist','acrotray','AdobeCollabSync','AcrobatNotificationClient','FullTrustNotifier','AcroCEF','RdrCEF') -contains $p.Name }; windowless = 'acrotray','AdobeCollabSync','AcrobatNotificationClient','FullTrustNotifier','AcroCEF','RdrCEF' },
  @{ name = 'ACDSee';  test = { param($p) "$($p.Path)" -match '\\ACD Systems\\' }; windowless = @() })
function Get-GroupState($g) {
  $list = { @(Get-Process -ErrorAction SilentlyContinue | Where-Object { & $g.test $_ }) }
  $a = & $list
  if (-not $a.Count) { return @{ state = 'none'; ps = @() } }
  if (@($a | Where-Object { $_.MainWindowHandle -ne 0 -and $g.windowless -notcontains $_.Name }).Count) { return @{ state = 'open'; ps = $a } }
  $t0 = @{}; foreach ($x in $a) { try { $t0[$x.Id] = $x.TotalProcessorTime.TotalMilliseconds } catch {} }
  Start-Sleep -Seconds 3
  $used = 0; $b = & $list
  foreach ($x in $b) { try { $n = $x.TotalProcessorTime.TotalMilliseconds; $used += $(if ($t0.ContainsKey($x.Id)) { $n - $t0[$x.Id] } else { 1000 }) } catch {} }
  if (@($b | Where-Object { $_.MainWindowHandle -ne 0 -and $g.windowless -notcontains $_.Name }).Count) { return @{ state = 'open'; ps = $b } }
  if ($used -gt 200) { return @{ state = 'working'; ps = $b } }
  return @{ state = 'leftover'; ps = $b }
}
function Close-Groups {
  $res = @{ count = 0; kept = @(); left = @(); idle = @() }
  foreach ($g in $Groups) {
    $s = Get-GroupState $g
    $desc = ($s.ps | ForEach-Object { '{0}({1:N0}MB)' -f $_.Name, ($_.WorkingSet64/1MB) }) -join ', '
    Log "$($g.name): $($s.state) $desc"
    if ($s.state -eq 'open')    { $res.kept += "$($g.name) เปิดหน้าต่างอยู่ จึงไม่แตะ" }
    if ($s.state -eq 'working') { $res.kept += "$($g.name) กำลังทำงานอยู่ จึงไม่แตะ" }
    if ($s.state -ne 'leftover') { continue }
    $ErrorActionPreference = 'Continue'   # ขอให้ปิดดีๆ ก่อน แล้วค่อยบังคับ
    foreach ($x in $s.ps) { [void](& "$env:SystemRoot\System32\taskkill.exe" /PID $x.Id 2>&1) }
    $ErrorActionPreference = 'Stop'
    Start-Sleep -Seconds 2
    foreach ($round in 1, 2) {
      foreach ($x in @(Get-Process -ErrorAction SilentlyContinue | Where-Object { & $g.test $_ })) { try { Stop-Process -Id $x.Id -Force } catch { Log "ปิด $($x.Name) ไม่ได้: $($_.Exception.Message)" } }
      Start-Sleep -Milliseconds 700
    }
    $still = @(Get-Process -ErrorAction SilentlyContinue | Where-Object { & $g.test $_ } | ForEach-Object { $_.Name } | Sort-Object -Unique)
    $res.count += @($s.ps).Count - $still.Count; $res.left += $still
  }
  return $res
}
function Close-Helpers {
  if (Test-Installing) { Log 'กำลังติดตั้ง/อัปเดต ไม่ปิด'; return @{ state = 'busy'; count = 0; left = @(); apps = @() } }
  $apps = @(Get-OpenAdobeApps)
  $pick = { @(Get-Process -ErrorAction SilentlyContinue | Where-Object {
      if ($apps.Count) { $CcNames -contains $_.Name }
      else { $HelperNames -contains $_.Name -or ($_.Name -eq 'node' -and "$($_.Path)" -match '\\Adobe\\') } }) }
  $seen = @{}
  for ($round = 0; $round -lt 4; $round++) {   # ปิดหลายรอบ เพราะบางตัวปลุกกันเอง
    $ps = & $pick; if (-not $ps.Count) { break }
    foreach ($x in $ps) { $seen[$x.Id] = $x.Name; try { Stop-Process -Id $x.Id -Force } catch { Log "ปิด $($x.Name) ไม่ได้: $($_.Exception.Message)" } }
    Start-Sleep -Milliseconds 1200
  }
  $left = @((& $pick) | ForEach-Object { $_.Name } | Sort-Object -Unique)
  Log "ปิดแล้ว $($seen.Count) ตัว: $(($seen.Values | Sort-Object -Unique) -join ', ') | ยังเหลือ: $($left -join ', ') | โปรแกรม Adobe ที่เปิดอยู่: $($apps -join ', ')"
  return @{ state = 'ok'; count = $seen.Count; left = $left; apps = $apps }
}
function Test-CcWindow { return [bool]@(Get-Process -Name 'Creative Cloud','Creative Cloud UI Helper' -ErrorAction SilentlyContinue | Where-Object { $_.MainWindowHandle -ne 0 }).Count }

function Invoke-Admin([string]$m) {
  $a = "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File `"$PSCommandPath`" -Mode $m"
  if ($Quiet) { $a += ' -Quiet' }
  try { $p = Start-Process $PsExe -Verb RunAs -ArgumentList $a -WindowStyle Hidden -PassThru -Wait; return ($p.ExitCode -eq 0) } catch { Log "ไม่ได้สิทธิ์ผู้ดูแล: $($_.Exception.Message)"; return $false }
}
function Set-Links([bool]$on) {
  $desk = [Environment]::GetFolderPath('DesktopDirectory')
  foreach ($d in $desk, $Root) { Get-ChildItem -LiteralPath $d -Filter '*.lnk' -ErrorAction SilentlyContinue | Where-Object { $_.Name -like 'Creative Cloud (ปิดแล้วปิดจริง) v*' -or $_.Name -like 'ปิด Adobe ที่ค้างเบื้องหลัง v*' -or $_.Name -like 'ปิดตัวที่ค้างเบื้องหลัง (Adobe + ACDSee) v*' } | Remove-Item -Force }
  if (-not $on) { return }
  $tmp = Join-Path $env:TEMP 'AdobeQuiet.lnk'
  foreach ($l in @(@($LinkOpen, 'Open'), @($LinkClose, 'Close'))) {
    $s = (New-Object -ComObject WScript.Shell).CreateShortcut($tmp)
    $s.TargetPath = $PsExe; $s.WindowStyle = 7
    $s.Arguments = "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File `"$PSCommandPath`" -Mode $($l[1])"
    if (Test-Path -LiteralPath $CcExe) { $s.IconLocation = $(if ($l[1] -eq 'Open') { "$CcExe,0" } else { "$env:SystemRoot\System32\shell32.dll,27" }) }
    $s.Save(); Move-Item -LiteralPath $tmp -Destination (Join-Path $desk $l[0]) -Force   # WScript.Shell เขียนชื่อไทยเองไม่ได้ทุกเครื่อง
  }
}

try {
  switch ($Mode) {
    'AdminOn' {
      $done = @(Read-List $AdminBack)
      $done += @(Disable-Startup $AdminPairs); Save-List $AdminBack $done
      if (-not (Test-Path $Blocked)) { [void](New-Item -Path $Blocked -Force) }
      foreach ($i in (Read-List $PlanFile)) {
        if ("$($i.id)" -notmatch '^\{[0-9A-F-]{36}\}$') { continue }
        if ((Get-Item $Blocked).GetValueNames() -contains $i.id) { Log "explorer: ปิดอยู่แล้ว $($i.id)"; continue }
        [void](New-ItemProperty -Path $Blocked -Name $i.id -PropertyType String -Value "$Title" -Force)
        $done += [pscustomobject]@{ kind = 'blocked'; name = $i.id }; Save-List $AdminBack $done
        Log "explorer: ปิด $($i.id) $($i.from)"
      }
      foreach ($t in @(Get-ScheduledTask -ErrorAction SilentlyContinue | Where-Object { $_.State -ne 'Disabled' -and "$($_.TaskName) $(($_.Actions | ForEach-Object { $_.Execute }) -join ' ')" -match $StartRx })) {
        [void](Disable-ScheduledTask -TaskName $t.TaskName -TaskPath $t.TaskPath)
        $done += [pscustomobject]@{ kind = 'task'; name = $t.TaskName; path = $t.TaskPath }; Save-List $AdminBack $done
        Log "task: ปิด $($t.TaskPath)$($t.TaskName)"
      }
      exit 0
    }
    'AdminOff' {
      $done = @(Read-List $AdminBack)
      Restore-Startup $done
      foreach ($i in $done) {
        if ($i.kind -eq 'blocked') { Remove-ItemProperty -Path $Blocked -Name $i.name -ErrorAction SilentlyContinue; Log "explorer: คืนค่า $($i.name)" }
        if ($i.kind -eq 'task') { [void](Enable-ScheduledTask -TaskName $i.name -TaskPath $i.path -ErrorAction SilentlyContinue); Log "task: คืนค่า $($i.name)" }
      }
      if (Test-Path $AdminBack) { Remove-Item -LiteralPath $AdminBack -Force }
      exit 0
    }
    'Setup' {
      $parts = Find-ShellParts
      $have = @(); if (Test-Path $Blocked) { $have = @((Get-Item $Blocked).GetValueNames()) }
      $fresh = @($parts.Keys | Where-Object { $have -notcontains $_ })
      $q = "ให้ Creative Cloud, Acrobat และ ACDSee ทำงานเฉพาะตอนที่คุณเปิดเอง`n`n" +
           "กด Yes แล้วจะทำดังนี้`n" +
           "1. ไม่ให้ 3 โปรแกรมนี้เปิดเองตอนเปิดคอม`n" +
           "2. ปิด Acrobat และ ACDSee ที่ค้างอยู่เบื้องหลัง`n    (ถ้าเปิดหน้าต่างหรือกำลังทำงานอยู่ จะไม่แตะ)`n"
      if ($fresh.Count) { $q += "3. ตัด Creative Cloud ออกจากหน้าต่างโฟลเดอร์`n`nก่อนกด: หน้าต่างโฟลเดอร์จะปิดแล้วเปิดใหม่ 1 ครั้ง`nถ้ากำลังก๊อปไฟล์อยู่ ให้รอก๊อปเสร็จก่อน`n" }
      $q += "`nเปิดรูปและไฟล์ PDF ได้เหมือนเดิม`n`nทำเลยไหม"
      if ((Box $q 'YesNo' 'Question') -ne 'Yes') { Log 'ผู้ใช้ยกเลิก'; exit 0 }
      Log "ก่อนทำ: Adobe ที่ทำงานอยู่ = $((Get-Process | Where-Object { $HelperNames -contains $_.Name } | ForEach-Object { '{0}({1:N0}MB)' -f $_.Name, ($_.WorkingSet64/1MB) }) -join ', ')"
      Log "ก่อนทำ: อยู่ใน File Explorer = $((Get-LoadedParts) -join ' | ')"
      Log-Survey
      $u = @(Read-List $UserBack); $u += @(Disable-Startup $UserPairs); Save-List $UserBack $u
      Save-List $PlanFile @($parts.Keys | ForEach-Object { [pscustomobject]@{ id = $_; from = $parts[$_] } })
      $admin = Invoke-Admin 'AdminOn'
      if ($admin -and $fresh.Count) { Restart-Explorer }
      $g = Close-Groups
      Set-Links $true
      $still = @(Get-LoadedParts)
      Log "หลังทำ: อยู่ใน File Explorer = $($still -join ' | ') | พบ $($parts.Count) ส่วน | admin=$admin"
      if (-not $admin) { [void](Box "ทำได้บางส่วน เพราะยังไม่ได้กด Yes ในหน้าต่างขออนุญาตของ Windows`n`nดับเบิลคลิกไฟล์เดิมอีกครั้ง แล้วกด Yes" 'OK' 'Warning'); exit 2 }
      $m = "เรียบร้อย`n`n3 โปรแกรมนี้จะไม่เปิดเองตอนเปิดคอมแล้ว`n"
      $m += $(if ($g.count) { "ปิดตัวที่ค้างแล้ว $($g.count) ตัว`n" } else { "ไม่มี Acrobat หรือ ACDSee ค้างให้ปิด`n" })
      foreach ($x in $g.kept) { $m += "$x`n" }
      if ($g.left.Count) { $m += "ยังปิดไม่ได้: $($g.left -join ', ')`n" }
      if ($still.Count) { $m += "ส่วนของ Adobe ในหน้าต่างโฟลเดอร์ยังอยู่ แจ้ง Claude ได้เลย`n" }
      $m += "`nปุ่มบนเดสก์ท็อป 2 อัน`n- Creative Cloud (ปิดแล้วปิดจริง) ใช้เปิดตอนจะอัปเดต`n- ปิดตัวที่ค้างเบื้องหลัง (Adobe + ACDSee) กดเมื่อไรก็ได้"
      [void](Box $m); exit 0
    }
    'Undo' {
      if ((Box "คืนค่า Creative Cloud, Acrobat และ ACDSee กลับเป็นเหมือนก่อนใช้ AdobeQuiet`nและลบปุ่ม 2 อันบนเดสก์ท็อป`n`nหน้าต่างโฟลเดอร์จะปิดแล้วเปิดใหม่ 1 ครั้ง`nถ้ากำลังก๊อปไฟล์อยู่ ให้รอก๊อปเสร็จก่อน`n`nทำเลยไหม" 'YesNo' 'Question') -ne 'Yes') { exit 0 }
      if ((Test-Path $AdminBack) -and -not (Invoke-Admin 'AdminOff')) { [void](Box "ยังไม่ได้คืนค่า เพราะยังไม่ได้กด Yes ในหน้าต่างขออนุญาตของ Windows" 'OK' 'Warning'); exit 2 }
      Restore-Startup (Read-List $UserBack)
      foreach ($f in $UserBack, $PlanFile) { if (Test-Path $f) { Remove-Item -LiteralPath $f -Force } }
      Set-Links $false; Restart-Explorer
      [void](Box 'คืนค่าเดิมครบแล้ว'); exit 0
    }
    'Close' {
      $g = Close-Groups
      $script:AcrobatIdle = -not ($g.kept -match '^Acrobat')
      $c = Close-Helpers
      $n = $c.count + $g.count
      $m = $(if ($n) { "ปิดตัวที่ค้างแล้ว $n ตัว" } elseif ($c.apps.Count -or $g.kept.Count -or $c.state -eq 'busy') { 'ยังไม่ได้ปิดอะไร' } else { 'ไม่มีอะไรค้างอยู่' })
      $why = @($g.kept)
      if ($c.state -eq 'busy') { $why += 'Adobe กำลังติดตั้งหรืออัปเดตอยู่ จึงไม่แตะ Creative Cloud' }
      $oth = @($c.apps | Where-Object { $_ -ne 'Acrobat' }); if ($oth.Count) { $why += "$($oth -join ', ') เปิดอยู่ จึงไม่แตะตัวที่โปรแกรมนี้ใช้" }
      if ($why.Count) { $m += "`n`n$($why -join "`n")" }
      $left = @($c.left) + @($g.left); if ($left.Count) { $m += "`n`nยังปิดไม่ได้: $($left -join ', ')" }
      [void](Box $m); if ($c.state -eq 'busy') { exit 3 }; exit 0
    }
    'Open' {
      $made = $false; $mx = [Threading.Mutex]::new($true, 'Local\AdobeQuietOpen', [ref]$made)
      if (-not (Test-Path -LiteralPath $CcExe)) { [void](Box 'หา Creative Cloud ในเครื่องไม่เจอ' 'OK' 'Warning'); exit 4 }
      Start-Process -FilePath $CcExe; Log 'เปิด Creative Cloud'
      if (-not $made) { exit 0 }   # มีตัวรอปิดอยู่แล้ว
      $t = [Diagnostics.Stopwatch]::StartNew()
      while (-not (Test-CcWindow)) { if ($t.Elapsed.TotalSeconds -gt 120) { Log 'ไม่เห็นหน้าต่าง Creative Cloud ใน 120 วิ จึงไม่ปิดอะไร'; exit 5 }; Start-Sleep 1 }
      Log 'เห็นหน้าต่างแล้ว รอผู้ใช้ปิด'
      $gone = 0
      while ($gone -lt 4) { Start-Sleep 2; if ((Test-CcWindow) -or (Test-Installing)) { $gone = 0 } else { $gone++ } }
      Log 'ผู้ใช้ปิดหน้าต่างแล้ว'
      [void](Close-Helpers); exit 0
    }
  }
} catch {
  Log "ผิดพลาด: $($_.Exception.Message) @ $($_.InvocationInfo.ScriptLineNumber)"
  if ($Mode -notlike 'Admin*') { [void](Box "ทำไม่สำเร็จ`n$($_.Exception.Message)`n`nบอก Claude ให้ดูไฟล์บันทึกได้เลย" 'OK' 'Error') }
  exit 1
}
