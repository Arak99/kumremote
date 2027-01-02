# BackgroundOff v1.9 (ชื่อเดิม AdobeQuiet) - Arak Lab Tools
# ทำให้ Creative Cloud, Acrobat และ ACDSee ทำงานเฉพาะตอนที่ผู้ใช้เปิดเอง
# ไม่ลบไฟล์ของ Adobe ไม่แตะระบบตรวจสิทธิ์ (AdobeGCClient / AGS) และคืนค่าเดิมได้ทุกอย่าง
param(
  [ValidateSet('Setup','Undo','Close','Open','AdminOn','AdminOff')][string]$Mode = 'Setup',
  [switch]$Quiet
)
$ErrorActionPreference = 'Stop'
$Version   = '1.9'
$Title     = "BackgroundOff v$Version"
$Root      = Split-Path -Parent $PSScriptRoot
$LogFile   = Join-Path $Root 'logs\BackgroundOff.log'
$StateDir  = Join-Path $env:LOCALAPPDATA 'BackgroundOff'
$OldState  = Join-Path $env:LOCALAPPDATA 'AdobeQuiet'   # ชื่อเดิมก่อน v1.8
$PlanFile  = Join-Path $StateDir 'plan.json'
$UserBack  = Join-Path $StateDir 'backup-user.json'
$AdminBack = Join-Path $StateDir 'backup-admin.json'
$CcExe     = 'C:\Program Files\Adobe\Adobe Creative Cloud\ACC\Creative Cloud.exe'
$PsExe     = Join-Path $env:SystemRoot 'System32\WindowsPowerShell\v1.0\powershell.exe'
$Blocked   = 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Shell Extensions\Blocked'
$StartRx   = 'Adobe Creative Cloud|CCXProcess|CCLibrary|CoreSync|Adobe Desktop Service|acrotray|Acrobat Assistant|AdobeCollabSync|Acrobat Synchronizer|\\ACD Systems\\|ACDSee|ACDInTouch|Adobe Acrobat Update Task'
$ShellRx   = '\\CoreSyncExtension\\|\\Adobe Sync\\|CoreSync|\\Adobe OS Extension\\|AdobeExplorerExtension'
$AutoSrc   = Join-Path $PSScriptRoot 'BackgroundOffAuto.cs'
$AutoExe   = Join-Path $StateDir "BackgroundOffAuto-$Version.exe"
$TaskName  = 'BackgroundOff Auto'
$BgNames   = 'Creative Cloud','Creative Cloud Helper','Creative Cloud UI Helper','CoreSync','Adobe Desktop Service','CCXProcess','CCLibrary','AdobeIPCBroker','Adobe CEF Helper','AdobeNotificationClient','Acrobat','acrotray','AdobeCollabSync','AcroCEF'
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

# ---------- ปิดตัวที่ค้างเอง (BackgroundOffAuto.cs) ----------
function Install-Auto {
  [void](New-Item -ItemType Directory -Force $StateDir)
  Remove-Auto
  Add-Type -TypeDefinition (Get-Content -Raw -Encoding UTF8 -LiteralPath $AutoSrc) -ReferencedAssemblies 'System.dll','System.Core.dll' -OutputAssembly $AutoExe -OutputType WindowsApplication
  $act = New-ScheduledTaskAction -Execute $AutoExe -Argument "`"$LogFile`""
  $trg = New-ScheduledTaskTrigger -Once -At (Get-Date).AddMinutes(1) -RepetitionInterval (New-TimeSpan -Minutes 2)
  $set = New-ScheduledTaskSettingsSet -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries -StartWhenAvailable -MultipleInstances IgnoreNew -ExecutionTimeLimit (New-TimeSpan -Minutes 2)
  $who = New-ScheduledTaskPrincipal -UserId "$env:USERDOMAIN\$env:USERNAME" -LogonType Interactive -RunLevel Limited
  [void](Register-ScheduledTask -TaskName $TaskName -Action $act -Trigger $trg -Settings $set -Principal $who -Description "$Title - Arak Lab Tools: ปิด Creative Cloud, Acrobat, ACDSee ที่ค้างเบื้องหลังหลังใช้เสร็จ (ยกเลิกได้จากไฟล์ 2 คืนค่าเดิม)" -Force)
}
function Move-OldName {   # ย้ายของจากชื่อเดิม จะได้คืนค่าเดิมได้ครบ ไม่เหลือชื่อเก่า
  if (Test-Path -LiteralPath $OldState) {
    [void](New-Item -ItemType Directory -Force $StateDir)
    foreach ($n in 'plan.json','backup-user.json','backup-admin.json') { $o = Join-Path $OldState $n; $d = Join-Path $StateDir $n; if ((Test-Path -LiteralPath $o) -and -not (Test-Path -LiteralPath $d)) { Copy-Item -LiteralPath $o -Destination $d } }
    Remove-Auto
    Remove-Item -LiteralPath $OldState -Recurse -Force -ErrorAction SilentlyContinue
  }
  $ol = Join-Path $Root 'logs\AdobeQuiet.log'
  if (Test-Path -LiteralPath $ol) { try { [IO.File]::WriteAllText($LogFile, [IO.File]::ReadAllText($ol) + $(if (Test-Path -LiteralPath $LogFile) { [IO.File]::ReadAllText($LogFile) } else { '' }), [Text.UTF8Encoding]::new($true)); Remove-Item -LiteralPath $ol -Force } catch { Log "ย้ายบันทึกเก่าไม่ได้: $($_.Exception.Message)" } }
}
function Remove-Auto {
  foreach ($tn in $TaskName, 'AdobeQuiet Auto') { if (Get-ScheduledTask -TaskName $tn -ErrorAction SilentlyContinue) { Stop-ScheduledTask -TaskName $tn -ErrorAction SilentlyContinue; Unregister-ScheduledTask -TaskName $tn -Confirm:$false } }
  Get-Process -Name 'BackgroundOffAuto*','AdobeQuietAuto*' -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue
  Start-Sleep -Milliseconds 300
  foreach ($x in @(Get-ChildItem -LiteralPath $StateDir -Filter 'BackgroundOffAuto*.exe' -ErrorAction SilentlyContinue)) { Remove-Item -LiteralPath $x.FullName -Force -ErrorAction SilentlyContinue }
  foreach ($n in 'auto-state.txt','auto-hot.txt') { Remove-Item -LiteralPath (Join-Path $StateDir $n) -Force -ErrorAction SilentlyContinue }
}
function Close-Now { if (-not (Test-Path -LiteralPath $AutoExe)) { return 0 }; $p = Start-Process $AutoExe -ArgumentList "`"$LogFile`" now" -PassThru; [void]$p.Handle; if ($p.WaitForExit(60000)) { return $p.ExitCode }; return 0 }

function Invoke-Admin([string]$m) {
  $a = "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File `"$PSCommandPath`" -Mode $m"
  if ($Quiet) { $a += ' -Quiet' }
  try { $p = Start-Process $PsExe -Verb RunAs -ArgumentList $a -WindowStyle Hidden -PassThru -Wait; return ($p.ExitCode -eq 0) } catch { Log "ไม่ได้สิทธิ์ผู้ดูแล: $($_.Exception.Message)"; return $false }
}
function Remove-OldLinks {   # ปุ่มเสริมของ v1.0-1.4 ไม่ต้องใช้แล้ว
  $n = 0
  foreach ($d in [Environment]::GetFolderPath('DesktopDirectory'), $Root) { foreach ($l in @(Get-ChildItem -LiteralPath $d -Filter '*.lnk' -ErrorAction SilentlyContinue | Where-Object { $_.Name -like 'Creative Cloud (ปิดแล้วปิดจริง) v*' -or $_.Name -like 'ปิด Adobe ที่ค้างเบื้องหลัง v*' -or $_.Name -like 'ปิดตัวที่ค้างเบื้องหลัง (Adobe + ACDSee) v*' })) { Remove-Item -LiteralPath $l.FullName -Force; $n++ } }
  if ($n) { Log "เอาปุ่มเสริมออกจากเดสก์ท็อป $n อัน" }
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
      # Adobe Acrobat Update Service: ตัวอัปเดตเบื้องหลังของ Acrobat (ผู้ใช้อัปเดตเองจาก Creative Cloud)
      $sv = Get-Service -Name 'AdobeARMservice' -ErrorAction SilentlyContinue
      if ($sv -and "$($sv.StartType)" -ne 'Disabled') {
        $done += [pscustomobject]@{ kind = 'service'; name = $sv.Name; start = "$($sv.StartType)" }; Save-List $AdminBack $done
        Set-Service -Name $sv.Name -StartupType Disabled
        Stop-Service -Name $sv.Name -Force -ErrorAction SilentlyContinue
        Log "service: ปิด $($sv.DisplayName) = $((Get-Service $sv.Name).Status)"
      }
      exit 0
    }
    'AdminOff' {
      $done = @(Read-List $AdminBack)
      Restore-Startup $done
      foreach ($i in $done) {
        if ($i.kind -eq 'blocked') { Remove-ItemProperty -Path $Blocked -Name $i.name -ErrorAction SilentlyContinue; Log "explorer: คืนค่า $($i.name)" }
        if ($i.kind -eq 'task') { [void](Enable-ScheduledTask -TaskName $i.name -TaskPath $i.path -ErrorAction SilentlyContinue); Log "task: คืนค่า $($i.name)" }
        if ($i.kind -eq 'service') { Set-Service -Name $i.name -StartupType $i.start -ErrorAction SilentlyContinue; if ($i.start -eq 'Automatic') { Start-Service -Name $i.name -ErrorAction SilentlyContinue }; Log "service: คืนค่า $($i.name)" }
      }
      if (Test-Path $AdminBack) { Remove-Item -LiteralPath $AdminBack -Force }
      exit 0
    }
    'Setup' {
      $parts = Find-ShellParts
      $have = @(); if (Test-Path $Blocked) { $have = @((Get-Item $Blocked).GetValueNames()) }
      $fresh = @($parts.Keys | Where-Object { $have -notcontains $_ })
      $q = "ให้ Creative Cloud, Acrobat และ ACDSee ปิดจริงหลังใช้เสร็จ`nกดครั้งนี้ครั้งเดียว แล้วไม่ต้องกดอะไรอีก`n`n" +
           "กด Yes แล้วจะเป็นแบบนี้`n" +
           "1. 3 โปรแกรมนี้ไม่เปิดเองตอนเปิดคอม และปิดตัวอัปเดตเบื้องหลังของ Acrobat`n    (ต่อไปอัปเดต Acrobat เองจาก Creative Cloud)`n" +
           "2. ปิดหน้าต่างโปรแกรมแล้ว ตัวที่ค้างเบื้องหลังจะปิดเองในไม่กี่นาที`n    (ถ้าเปิดใช้อยู่ หรือกำลังโหลด พิมพ์ แปลงไฟล์ จะไม่แตะ)`n" +
           "3. เปิดจากไอคอนเดิมของโปรแกรมได้เลย ไม่ต้องใช้ปุ่มเสริม`n"
      if ($fresh.Count) { $q += "4. ตัด Creative Cloud ออกจากหน้าต่างโฟลเดอร์`n`nก่อนกด: หน้าต่างโฟลเดอร์จะปิดแล้วเปิดใหม่ 1 ครั้ง`nถ้ากำลังก๊อปไฟล์อยู่ ให้รอก๊อปเสร็จก่อน`n" }
      $q += "`nทำเลยไหม"
      if ((Box $q 'YesNo' 'Question') -ne 'Yes') { Log 'ผู้ใช้ยกเลิก'; exit 0 }
      Log "ก่อนทำ: ตัวที่ทำงานอยู่ = $((Get-Process | Where-Object { $BgNames -contains $_.Name -or "$($_.Path)" -match '\\ACD Systems\\' } | ForEach-Object { '{0}({1:N0}MB)' -f $_.Name, ($_.WorkingSet64/1MB) }) -join ', ')"
      Log "ก่อนทำ: อยู่ใน File Explorer = $((Get-LoadedParts) -join ' | ')"
      Move-OldName
      Log-Survey
      $u = @(Read-List $UserBack); $u += @(Disable-Startup $UserPairs); Save-List $UserBack $u
      Save-List $PlanFile @($parts.Keys | ForEach-Object { [pscustomobject]@{ id = $_; from = $parts[$_] } })
      $admin = Invoke-Admin 'AdminOn'
      if ($admin -and $fresh.Count) { Restart-Explorer }
      Install-Auto
      $closed = Close-Now
      Remove-OldLinks
      $auto = [bool](Get-ScheduledTask -TaskName $TaskName -ErrorAction SilentlyContinue)
      $still = @(Get-LoadedParts)
      Log "หลังทำ: อยู่ใน File Explorer = $($still -join ' | ') | พบ $($parts.Count) ส่วน | admin=$admin | ปิดเองอัตโนมัติ=$auto"
      if (-not $admin) { [void](Box "ทำได้บางส่วน เพราะยังไม่ได้กด Yes ในหน้าต่างขออนุญาตของ Windows`n`nดับเบิลคลิกไฟล์เดิมอีกครั้ง แล้วกด Yes" 'OK' 'Warning'); exit 2 }
      $m = "เรียบร้อย`n`n3 โปรแกรมนี้จะไม่เปิดเองตอนเปิดคอมแล้ว`n"
      $m += "ปิดหน้าต่างโปรแกรมแล้ว ตัวที่ค้างจะปิดเอง ไม่ต้องกดอะไรอีก`n"
      if ($closed) { $m += "`nตอนนี้ปิดตัวที่ค้างไปแล้ว $closed ตัว`n" }
      if (-not $auto) { $m = "ตั้งให้ปิดเองไม่สำเร็จ บอก Claude ได้เลย`n" }
      if ($still.Count) { $m += "ส่วนของ Adobe ในหน้าต่างโฟลเดอร์ยังอยู่ แจ้ง Claude ได้เลย`n" }
      [void](Box $m); exit 0
    }
    'Undo' {
      if ((Box "คืนค่า Creative Cloud, Acrobat และ ACDSee กลับเป็นเหมือนก่อนใช้ BackgroundOff`nและเลิกปิดตัวที่ค้างให้เอง`n`nหน้าต่างโฟลเดอร์จะปิดแล้วเปิดใหม่ 1 ครั้ง`nถ้ากำลังก๊อปไฟล์อยู่ ให้รอก๊อปเสร็จก่อน`n`nทำเลยไหม" 'YesNo' 'Question') -ne 'Yes') { exit 0 }
      Move-OldName
      if ((Test-Path $AdminBack) -and -not (Invoke-Admin 'AdminOff')) { [void](Box "ยังไม่ได้คืนค่า เพราะยังไม่ได้กด Yes ในหน้าต่างขออนุญาตของ Windows" 'OK' 'Warning'); exit 2 }
      Restore-Startup (Read-List $UserBack)
      foreach ($f in $UserBack, $PlanFile) { if (Test-Path $f) { Remove-Item -LiteralPath $f -Force } }
      Remove-Auto; Remove-OldLinks; Restart-Explorer
      [void](Box 'คืนค่าเดิมครบแล้ว'); exit 0
    }
    'Close' { [void](Close-Now); exit 0 }                                                       # ปุ่มเก่าที่ยังค้างบนเดสก์ท็อป
    'Open'  { if (Test-Path -LiteralPath $CcExe) { Start-Process -FilePath $CcExe }; exit 0 }
  }
} catch {
  Log "ผิดพลาด: $($_.Exception.Message) @ $($_.InvocationInfo.ScriptLineNumber)"
  if ($Mode -notlike 'Admin*') { [void](Box "ทำไม่สำเร็จ`n$($_.Exception.Message)`n`nบอก Claude ให้ดูไฟล์บันทึกได้เลย" 'OK' 'Error') }
  exit 1
}
