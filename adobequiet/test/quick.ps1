# ทดสอบเฉพาะจุด: อัปเดตจาก v1.6 (ชื่อ AdobeQuiet) มา v1.8 (BackgroundOff) ต้องไม่เหลือชื่อเก่า และคืนค่าได้ครบ
[void](New-Item -ItemType Directory -Force out); $log = "$PWD\out\result.txt"
function Ok($c, $n) { $l = $(if ($c) { "PASS $n" } else { "FAIL $n" }); $l; Add-Content $log $l -Encoding UTF8 }
Set-Content out\s.cs 'using System.ServiceProcess;class S:ServiceBase{protected override void OnStart(string[] a){}static void Main(){Run(new S());}}'
Set-Content out\h.cs 'class P{static void Main(){System.Threading.Thread.Sleep(-1);}}'
$csc = 'C:\Windows\Microsoft.NET\Framework64\v4.0.30319\csc.exe'
& $csc /nologo /out:C:\armsvc.exe /r:System.ServiceProcess.dll out\s.cs; & $csc /nologo /target:winexe /out:out\h.exe out\h.cs
[void](New-Service -Name AdobeARMservice -BinaryPathName 'C:\armsvc.exe' -StartupType Automatic); Start-Service AdobeARMservice
$ad = 'C:\Program Files\Adobe\Acrobat DC\Acrobat'; [void](New-Item -ItemType Directory -Force $ad); Copy-Item out\h.exe "$ad\acrotray.exe"
$lm = 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion'; $id = '{11111111-AAAA-4AAA-8AAA-111111111111}'
[void](New-Item "HKLM:\SOFTWARE\Classes\CLSID\$id\InprocServer32" -Force -Value 'C:\Program Files (x86)\Common Files\Adobe\CoreSyncExtension\CoreSync_x64.dll'); [void](New-Item "$lm\Explorer\ShellIconOverlayIdentifiers\   AccExtIco1" -Force -Value $id)
$dir = 'C:\Users\Public\Documents\Arak Lab Tools\12 BackgroundOff'; [void](New-Item -ItemType Directory -Force $dir)
function Run($ps, $m) { $p = Start-Process powershell.exe "-NoProfile -ExecutionPolicy Bypass -File `"$dir\app\$ps`" -Mode $m -Quiet" -PassThru -WindowStyle Hidden; [void]$p.Handle; [void]$p.WaitForExit(120000); $p.ExitCode }
function Blk { $k = "$lm\Shell Extensions\Blocked"; (Test-Path $k) -and ((Get-Item $k).GetValueNames() -contains $id) }
# ติดตั้งรุ่นเก่าจริงจาก git (v1.6 = 8b44cf9)
git fetch -q --depth=1 origin 8b44cf91812b56e464860594a8c96dd70370f79e; git archive FETCH_HEAD adobequiet/src -o out\old.zip; if (-not (Test-Path out\old.zip)) { 'no old' | Add-Content $log }
Expand-Archive out\old.zip out\old; Copy-Item out\old\adobequiet\src\* $dir -Recurse -Force
$r = Run 'AdobeQuiet.ps1' Setup; Ok ($r -eq 0 -and (Get-ScheduledTask 'AdobeQuiet Auto' -EA 0) -and (Blk)) "old v1.6 installed like on Arak's PC (exit $r)"
# เอาไฟล์รุ่นใหม่วางทับแบบเดียวกับบนคอมร้าน
Remove-Item "$dir\app\*","$dir\*.bat" -Force; Copy-Item adobequiet\src\* $dir -Recurse -Force
$bat = @(Get-ChildItem $dir -Filter '1 *.bat'); Ok ($bat.Count -eq 1 -and (Get-Content $bat[0].FullName -Raw) -match 'BackgroundOff\.ps1') 'bat points to the new file'
Start-Process "$ad\acrotray.exe"; Start-Sleep 1
$r = Run 'BackgroundOff.ps1' Setup; Ok ($r -eq 0) "new setup exit $r"
Ok (-not (Get-Process acrotray -EA 0)) 'leftover closed by the new checker'
Ok ((Get-ScheduledTask 'BackgroundOff Auto' -EA 0) -and -not (Get-ScheduledTask 'AdobeQuiet Auto' -EA 0)) 'Windows task has the new name only'
Ok (-not (Test-Path "$env:LOCALAPPDATA\AdobeQuiet") -and (Test-Path "$env:LOCALAPPDATA\BackgroundOff\backup-admin.json")) 'remembered settings moved'
Ok (-not (Test-Path "$dir\logs\AdobeQuiet.log") -and (Get-Content "$dir\logs\BackgroundOff.log" -Raw -Encoding UTF8) -match 'AccExtIco1') 'log moved, old lines kept'
Ok (-not (Get-ChildItem $dir -Recurse | Where-Object Name -match 'AdobeQuiet')) 'no old name left in the folder'
Ok ((Get-Service AdobeARMservice).StartType -eq 'Disabled') 'Acrobat Update Service off'
[void](Disable-ScheduledTask 'BackgroundOff Auto'); $exe = "$env:LOCALAPPDATA\BackgroundOff\BackgroundOffAuto-1.9.exe"
function Tick { $p = Start-Process $exe "`"$dir\logs\BackgroundOff.log`"" -PassThru; [void]$p.WaitForExit(60000) }
foreach ($x in 'C:\Program Files\Adobe\Adobe Photoshop 2027\Photoshop.exe','C:\Program Files\Common Files\Adobe\CCH\Creative Cloud Helper.exe','C:\Program Files\Adobe\Adobe Creative Cloud\ACC\Creative Cloud.exe') { [void](New-Item -ItemType Directory -Force (Split-Path $x)); Copy-Item out\h.exe $x; Start-Process $x }; Start-Sleep 1
Tick; Tick; Tick; Ok ((Get-Process 'Creative Cloud Helper' -EA 0) -and (Get-Process Photoshop -EA 0) -and -not (Get-Process 'Creative Cloud' -EA 0)) 'Photoshop open: its helper is left alone, Creative Cloud itself closed'
# v1.9: ตัวที่หมุนค้าง
Set-Content out\spin.cs 'class P{static void Main(){while(true){}}}'
Set-Content out\load.cs 'class P{static void Main(){var b=new byte[1048576];var f=System.IO.Path.GetTempFileName();while(true){System.IO.File.WriteAllBytes(f,b);}}}'
& $csc /nologo /target:winexe /out:out\spin.exe out\spin.cs; & $csc /nologo /target:winexe /out:out\load.exe out\load.cs
$ads = 'C:\Program Files (x86)\Common Files\Adobe\ADS\Adobe Desktop Service.exe'; $cs = 'C:\Program Files (x86)\Adobe\Adobe Sync\CoreSync\CoreSync.exe'
foreach ($x in @('spin',$ads),@('load',$cs)) { [void](New-Item -ItemType Directory -Force (Split-Path $x[1])); Copy-Item "out\$($x[0]).exe" $x[1]; Start-Process $x[1] }
$hot = "$env:LOCALAPPDATA\BackgroundOff\auto-hot.txt"; Remove-Item $hot -EA 0; $ph = (Get-Process Photoshop).Id
1..5 | ForEach-Object { Tick; Start-Sleep 6 }; Ok ([bool](Get-Process 'Adobe Desktop Service' -EA 0)) 'stuck helper: not closed too early (5 checks)'
Tick; Start-Sleep 1; Ok (-not (Get-Process 'Adobe Desktop Service' -EA 0)) 'stuck helper: closed while Photoshop is open'
Ok ((Get-Process Photoshop -EA 0).Id -eq $ph) 'Photoshop untouched'
Ok ((Get-Process 'Creative Cloud Helper' -EA 0) -and (Get-Process CoreSync -EA 0)) 'quiet helper and a helper that is really writing data are left alone'
Start-Process $ads; $n = (Get-Date).Ticks; Add-Content $hot "kill|$n`r`nkill|$n"; 1..7 | ForEach-Object { Tick; Start-Sleep 6 }
Ok ([bool](Get-Process 'Adobe Desktop Service' -EA 0) -and (Get-Content "$dir\logs\BackgroundOff.log" -Raw -Encoding UTF8) -match 'พักไว้ก่อน') 'comes back stuck: stops after 3 closes in an hour'
Get-Process 'Adobe Desktop Service',CoreSync | Stop-Process -Force
Get-Process Photoshop | Stop-Process -Force; Start-Sleep 1; Tick; Tick; Tick; Ok (-not (Get-Process 'Creative Cloud Helper' -EA 0)) 'Photoshop closed: helper closes by itself'
$r = Run 'BackgroundOff.ps1' Undo; Ok ($r -eq 0 -and -not (Blk) -and (Get-Service AdobeARMservice).StartType -eq 'Automatic' -and -not (Get-ScheduledTask 'BackgroundOff Auto' -EA 0)) "undo restores everything, including what v1.6 changed (exit $r)"
Copy-Item "$dir\logs\BackgroundOff.log" out\quick.log; Add-Content $log 'DONE'
