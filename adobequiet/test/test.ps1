# ทดสอบบน Windows จริงในคลาวด์ ด้วย Adobe ปลอม (รันด้วย Windows PowerShell 5.1)
$ErrorActionPreference = 'Continue'
[void](New-Item -ItemType Directory -Force out); $log = "$PWD\out\result.txt"
function Ok($c, $n) { $l = $(if ($c) { "PASS $n" } else { "FAIL $n" }); $l; Add-Content $log $l -Encoding UTF8 }
$csc = 'C:\Windows\Microsoft.NET\Framework64\v4.0.30319\csc.exe'
Set-Content out\w.cs 'using System;using System.Windows.Forms;class P{[STAThread]static void Main(string[] a){var f=new Form{Text="Fake "+AppDomain.CurrentDomain.FriendlyName};f.FormClosing+=(s,e)=>{e.Cancel=true;f.Hide();};Application.Run(f);}}'
Set-Content out\h.cs 'class P{static void Main(){System.Threading.Thread.Sleep(-1);}}'
& $csc /nologo /target:winexe /out:out\w.exe /r:System.Windows.Forms.dll out\w.cs; & $csc /nologo /target:winexe /out:out\h.exe out\h.cs
Set-Content out\b.cs 'class P{static void Main(){while(true){}}}'; & $csc /nologo /target:winexe /out:out\b.exe out\b.cs
$pf = 'C:\Program Files\Adobe'; $pfx = 'C:\Program Files (x86)'
$fake = @{ cc = "$pf\Adobe Creative Cloud\ACC\Creative Cloud.exe"; ps = "$pf\Adobe Photoshop 2027\Photoshop.exe"; core = "$pfx\Adobe\Adobe Sync\CoreSync\CoreSync.exe"; ccx = "$pf\Adobe Creative Cloud Experience\CCXProcess.exe"; node = "$pf\Adobe Creative Cloud Experience\libs\node.exe"; ads = "$pfx\Common Files\Adobe\Adobe Desktop Common\ADS\Adobe Desktop Service.exe"; inst = "$pfx\Common Files\Adobe\Adobe Desktop Common\HDBox\Setup.exe"; other = "C:\othernode\node.exe"; gc = "$pfx\Common Files\Adobe\AdobeGCClient\AGSService.exe" }
foreach ($k in $fake.Keys) { [void](New-Item -ItemType Directory -Force (Split-Path $fake[$k])); Copy-Item $(if ($k -in 'cc','ps') { 'out\w.exe' } else { 'out\h.exe' }) $fake[$k] }
$dir = 'C:\Users\Public\Documents\Arak Lab Tools\12 BackgroundOff ทดสอบ'; [void](New-Item -ItemType Directory -Force $dir); Copy-Item adobequiet\src\* $dir -Recurse -Force
$ps1 = "$dir\app\BackgroundOff.ps1"; $lab = "$dir\logs\BackgroundOff.log"
$cu = 'HKCU:\SOFTWARE\Microsoft\Windows\CurrentVersion'; $lm = 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion'; $lm32 = 'HKLM:\SOFTWARE\WOW6432Node\Microsoft\Windows\CurrentVersion'
foreach ($k in "$cu\Run","$lm\Run","$lm32\Run") { if (-not (Test-Path $k)) { [void](New-Item $k -Force) } }
Set-ItemProperty "$cu\Run" 'CCXProcess' $fake.ccx; Set-ItemProperty "$lm\Run" 'Adobe CCXProcess' $fake.ccx; Set-ItemProperty "$lm32\Run" 'Adobe Creative Cloud' $fake.cc
Set-ItemProperty "$cu\Run" 'LINE' 'C:\line.exe'; Set-ItemProperty "$lm\Run" 'AdobeGCInvoker-1.0' 'C:\Program Files (x86)\Common Files\Adobe\AdobeGCClient\AGCInvokerUtility.exe'
$ap = "$lm\Explorer\StartupApproved\Run32"; if (-not (Test-Path $ap)) { [void](New-Item $ap -Force) }; [void](New-ItemProperty $ap 'Adobe Creative Cloud' -PropertyType Binary -Value ([byte[]](2,0,0,0,0,0,0,0,0,0,0,0)) -Force)
[void](schtasks /create /tn 'Launch Adobe CCXProcess' /tr "'$($fake.ccx)'" /sc daily /st 04:42 /f); [void](schtasks /create /tn 'Adobe Acrobat Update Task' /tr 'C:\arm.exe' /sc daily /st 04:42 /f)
$acd = 'C:\Program Files\ACD Systems\ACDSee Ultimate\18.0'
$x = [ordered]@{ acro = "$pf\Acrobat DC\Acrobat\Acrobat.exe"; tray = "$pf\Acrobat DC\Acrobat\acrotray.exe"; coll = "$pf\Acrobat DC\Acrobat\AdobeCollabSync.exe"; cef = "$pf\Acrobat DC\Acrobat\acrocef_1\AcroCEF.exe"; acds = "$acd\ACDSeeUltimate18.exe"; intouch = "$acd\ACDSeeInTouch2.exe" }
foreach ($k in $x.Keys) { [void](New-Item -ItemType Directory -Force (Split-Path $x[$k])); Copy-Item $(if ($k -in 'acro','acds') { 'out\w.exe' } else { 'out\h.exe' }) $x[$k] }
Set-ItemProperty "$lm32\Run" 'Acrobat Assistant 8.0' $x.tray; Set-ItemProperty "$cu\Run" 'Adobe Acrobat Synchronizer' $x.coll; Set-ItemProperty "$cu\Run" 'ACDSeeCommanderUltimate18' $x.intouch
$sd = [Environment]::GetFolderPath('Startup'); $sl = (New-Object -ComObject WScript.Shell).CreateShortcut("$sd\Helper.lnk"); $sl.TargetPath = $x.intouch; $sl.Save(); $sl = (New-Object -ComObject WScript.Shell).CreateShortcut("$sd\Mine.lnk"); $sl.TargetPath = 'C:\Windows\notepad.exe'; $sl.Save()
[void](schtasks /create /tn 'ACDSee Helper' /tr "'$($x.intouch)'" /sc daily /st 04:42 /f)
$idA='{11111111-AAAA-4AAA-8AAA-111111111111}'; $idB='{22222222-BBBB-4BBB-8BBB-222222222222}'; $idX='{33333333-CCCC-4CCC-8CCC-333333333333}'
function Reg($id,$dll){ [void](New-Item "HKLM:\SOFTWARE\Classes\CLSID\$id\InprocServer32" -Force -Value $dll) }
Reg $idA 'C:\Program Files (x86)\Common Files\Adobe\CoreSyncExtension\CoreSync_x64.dll'; Reg $idB 'C:\Program Files\Common Files\Adobe\Adobe OS Extension\AdobeExplorerExtension.dll'; Reg $idX 'C:\other\drive.dll'
$ov = "$lm\Explorer\ShellIconOverlayIdentifiers"; [void](New-Item "$ov\   AccExtIco1" -Force -Value $idA); [void](New-Item "$ov\ OtherIco" -Force -Value $idX)
$hk = [Microsoft.Win32.Registry]::LocalMachine.CreateSubKey('SOFTWARE\Classes\*\shellex\ContextMenuHandlers\AdobeExt'); $hk.SetValue('', $idB); $hk.Close()
function Run($m, [switch]$NoWait) { $a = "-NoProfile -ExecutionPolicy Bypass -File `"$ps1`" -Mode $m -Quiet"; if ($NoWait) { return Start-Process powershell.exe $a -PassThru -WindowStyle Hidden }; $p = Start-Process powershell.exe $a -PassThru -WindowStyle Hidden; if (-not $p.WaitForExit(120000)) { $p.Kill(); return 'timeout' }; return $p.ExitCode }
$exe = "$env:LOCALAPPDATA\BackgroundOff\BackgroundOffAuto-1.6.exe"; $tk = 'BackgroundOff Auto'
function Auto { $p = Start-Process $exe "`"$lab`" now" -PassThru; [void]$p.Handle; [void]$p.WaitForExit(60000); return $p.ExitCode }
function Tick { $p = Start-Process $exe "`"$lab`"" -PassThru; [void]$p.WaitForExit(60000) }
function Names { @(Get-Process | ForEach-Object { $_.Name }) }
function StartAll { foreach ($k in 'core','ccx','node','ads','other','gc') { Start-Process $fake[$k] }; Start-Sleep 1 }
function Val($k,$n) { if (Test-Path $k) { (Get-Item $k).GetValue($n) } }
function Shot($f) { Add-Type -AssemblyName System.Drawing,System.Windows.Forms; $b=[Windows.Forms.Screen]::PrimaryScreen.Bounds; $i=New-Object Drawing.Bitmap $b.Width,$b.Height; $g=[Drawing.Graphics]::FromImage($i); $g.CopyFromScreen(0,0,0,0,$i.Size); $i.Save("$PWD\out\$f"); $g.Dispose(); $i.Dispose() }

"== setup" | Add-Content $log
$desk = [Environment]::GetFolderPath('DesktopDirectory'); foreach ($o in 'Creative Cloud (ปิดแล้วปิดจริง) v1.3.lnk','ปิด Adobe ที่ค้างเบื้องหลัง v1.3.lnk') { [IO.File]::WriteAllText("$desk\$o", 'x') }
if (-not (Get-Process explorer -EA 0)) { Start-Process explorer.exe; Start-Sleep 5 }
Start-Process explorer.exe 'C:\Windows\Web'; Start-Sleep 5
StartAll; Start-Process $fake.cc; Start-Process $fake.ps; Start-Sleep 2; $ex0 = @(Get-Process explorer -EA 0).Id
$old = "$env:LOCALAPPDATA\AdobeQuiet"; [void](New-Item -ItemType Directory -Force $old); $idO = '{44444444-DDDD-4DDD-8DDD-444444444444}'; $b0 = "$lm\Shell Extensions\Blocked"; if (-not (Test-Path $b0)) { [void](New-Item $b0 -Force) }; Set-ItemProperty $b0 $idO 'AdobeQuiet v1.3'
[IO.File]::WriteAllText("$old\backup-admin.json", '[{"kind":"blocked","name":"' + $idO + '"}]'); Copy-Item out\h.exe "$old\AdobeQuietAuto-1.5.exe"; [void](schtasks /create /tn 'AdobeQuiet Auto' /tr "'$old\AdobeQuietAuto-1.5.exe'" /sc minute /mo 2 /f); Start-Process "$old\AdobeQuietAuto-1.5.exe"
$r = Run Setup; Ok ($r -eq 0) "setup exit 0 (got $r)"
Ok (-not (Get-ScheduledTask 'AdobeQuiet Auto' -EA 0) -and -not (Test-Path $old) -and -not (Get-Process AdobeQuietAuto* -EA 0)) 'old name (AdobeQuiet) task, files and process cleaned up'; Ok ((Get-Content -Raw "$env:LOCALAPPDATA\BackgroundOff\backup-admin.json") -match '44444444') 'settings made under the old name are remembered'
$n = Names; Ok (-not ('Photoshop','CoreSync','CCXProcess','Adobe Desktop Service','Creative Cloud' | Where-Object { $n -notcontains $_ })) 'setup with Photoshop + Creative Cloud open closes nothing'
Ok (-not ((icacls $fake.core) -match 'DENY')) 'CoreSync file permissions untouched'
Ok ([bool](Get-Process node -EA 0 | Where-Object { $_.Path -like 'C:\othernode*' })) 'other node untouched'; Ok ($n -contains 'AGSService') 'Adobe genuine service untouched'
Ok ((Val "$cu\Explorer\StartupApproved\Run" 'CCXProcess')[0] -eq 3) 'startup HKCU off'; Ok ((Val "$lm\Explorer\StartupApproved\Run" 'Adobe CCXProcess')[0] -eq 3) 'startup HKLM off'; Ok ((Val $ap 'Adobe Creative Cloud')[0] -eq 3) 'startup HKLM32 off'
Ok ($null -eq (Val "$cu\Explorer\StartupApproved\Run" 'LINE')) 'LINE startup untouched'; Ok ($null -eq (Val "$lm\Explorer\StartupApproved\Run" 'AdobeGCInvoker-1.0')) 'GCInvoker untouched'
$bl = "$lm\Shell Extensions\Blocked"; $bn = (Get-Item $bl).GetValueNames(); Ok ($bn -contains $idA) 'CoreSync overlay blocked'; Ok ($bn -contains $idB) 'Adobe OS Extension blocked'; Ok ($bn -notcontains $idX) 'other extension untouched'
Ok ((Get-ScheduledTask 'Launch Adobe CCXProcess').State -eq 'Disabled') 'CCX task disabled'; Ok ((Get-ScheduledTask 'Adobe Acrobat Update Task').State -ne 'Disabled') 'Acrobat update task untouched'
$ex1 = @(Get-Process explorer -EA 0).Id; Ok ($ex1.Count -gt 0 -and -not ($ex1 | Where-Object { $_ -in $ex0 })) 'explorer restarted'
Start-Sleep 4; $w = @((New-Object -ComObject Shell.Application).Windows() | ForEach-Object { $_.Document.Folder.Self.Path }); Ok ($w -contains 'C:\Windows\Web') "open folder came back ($($w -join ','))"
$lnk = @(Get-ChildItem $desk -Filter *.lnk | ForEach-Object Name); Ok (-not ($lnk -match 'ปิดแล้วปิดจริง|ที่ค้างเบื้องหลัง')) 'old extra desktop buttons removed'
$t = Get-ScheduledTask $tk -EA 0; Ok ($t -and "$($t.Triggers[0].Repetition.Interval)" -eq 'PT2M' -and "$($t.Principal.RunLevel)" -eq 'Limited') 'auto task registered: every 2 min, not admin'; Ok (-not (Get-Process BackgroundOffAuto* -EA 0)) 'our checker is not left running'; [void](Disable-ScheduledTask $tk)
$sf = "$cu\Explorer\StartupApproved\StartupFolder"
Ok ((Val $ap 'Acrobat Assistant 8.0')[0] -eq 3 -and (Val "$cu\Explorer\StartupApproved\Run" 'Adobe Acrobat Synchronizer')[0] -eq 3) 'Acrobat startup off (2)'; Ok ((Val "$cu\Explorer\StartupApproved\Run" 'ACDSeeCommanderUltimate18')[0] -eq 3 -and (Val $sf 'Helper.lnk')[0] -eq 3) 'ACDSee startup off (registry + Startup folder)'; Ok ($null -eq (Val $sf 'Mine.lnk')) 'other Startup shortcut untouched'; Ok ((Get-ScheduledTask 'ACDSee Helper').State -eq 'Disabled') 'ACDSee task disabled'
"== Acrobat and ACDSee" | Add-Content $log
Get-Process Photoshop,'Creative Cloud' -EA 0 | Stop-Process -Force; [void](Auto)
function Up($ks) { foreach ($k in $ks) { Start-Process $x[$k] }; Start-Sleep 2 }
function Down { foreach ($k in $x.Keys) { Get-Process ([IO.Path]::GetFileNameWithoutExtension($x[$k])) -EA 0 | Stop-Process -Force }; Start-Sleep 1 }
Up 'acro','tray','coll','cef','acds','intouch'; [void](Auto); $n = Names; Ok ($n -contains 'Acrobat' -and $n -contains 'AcroCEF' -and $n -contains 'ACDSeeUltimate18' -and $n -contains 'ACDSeeInTouch2') 'both open with windows: nothing closed'
[void](Get-Process Acrobat).CloseMainWindow(); Start-Sleep 2; Ok ((Names) -contains 'Acrobat') 'fake Acrobat lingers after its window is closed'; [void](Auto); $n = Names; Ok (-not ('Acrobat','acrotray','AdobeCollabSync','AcroCEF' | Where-Object { $n -contains $_ }) -and $n -contains 'ACDSeeUltimate18' -and $n -contains 'ACDSeeInTouch2') 'Acrobat leftovers closed, open ACDSee kept'
[void](Get-Process ACDSeeUltimate18).CloseMainWindow(); Start-Sleep 2; Up 'acro'; [void](Auto); $n = Names; Ok ($n -notcontains 'ACDSeeUltimate18' -and $n -notcontains 'ACDSeeInTouch2' -and $n -contains 'Acrobat') 'ACDSee leftovers closed, open Acrobat kept'; Down
Copy-Item out\b.exe $x.acro -Force; Copy-Item out\b.exe $x.acds -Force; Up 'acro','acds','cef'; [void](Auto); $n = Names; Ok ($n -contains 'Acrobat' -and $n -contains 'AcroCEF' -and $n -contains 'ACDSeeUltimate18') 'no window but working (printing/converting): not closed'; Down; Copy-Item out\w.exe $x.acro -Force; Copy-Item out\w.exe $x.acds -Force
Up 'acro','acds'; Down; Up 'acro','acds'; $n = Names; Ok ($n -contains 'Acrobat' -and $n -contains 'ACDSeeUltimate18') 'both programs still open normally afterwards'; Down
[void](Disable-ScheduledTask $tk); Up 'tray','coll','intouch'; $ex2 = @(Get-Process explorer).Id; [void](Run Setup); $n = Names; Ok ($n -notcontains 'acrotray' -and $n -notcontains 'ACDSeeInTouch2') 'setup itself closes leftovers'; Ok (-not (Compare-Object $ex2 @(Get-Process explorer).Id)) 'folders not restarted when already set up (Arak PC case)'
"== setup twice keeps original backup" | Add-Content $log
$r = Run Setup; Ok ($r -eq 0) 'second setup exit 0'; Ok (@(Get-ScheduledTask | Where-Object TaskName -like 'BackgroundOff*').Count -eq 1 -and @(Get-ChildItem "$env:LOCALAPPDATA\BackgroundOff" -Filter *.exe).Count -eq 1) 'one task, one checker file'; [void](Disable-ScheduledTask $tk)
"== close" | Add-Content $log
Get-Process Photoshop -EA 0 | Stop-Process -Force; Start-Sleep 1; [void](Auto)
StartAll; Start-Process $fake.ps; Start-Sleep 2; $r = Auto; $n = Names; Ok ($r -eq 0 -and $n -contains 'CoreSync' -and $n -contains 'Adobe Desktop Service' -and $n -contains 'Photoshop') 'Photoshop open: CoreSync, helper and Photoshop all kept'
Get-Process Photoshop -EA 0 | Stop-Process -Force; Start-Sleep 1; $r = Auto; Ok ((Names) -notcontains 'Adobe Desktop Service') 'Photoshop closed: all closed'
StartAll; Start-Process $fake.inst; Start-Sleep 1; $r = Auto; Ok ($r -eq 0 -and (Names) -contains 'CoreSync') 'installing: nothing closed'; Get-Process Setup -EA 0 | Stop-Process -Force; [void](Auto)
"== every Adobe program stays open" | Add-Content $log
$all = [ordered]@{ 'Photoshop'="$pf\Adobe Photoshop 2027\Photoshop.exe"; 'Illustrator'="$pf\Adobe Illustrator 2027\Support Files\Contents\Windows\Illustrator.exe"; 'AfterFX'="$pf\Adobe After Effects 2027\Support Files\AfterFX.exe"; 'Adobe Premiere Pro'="$pf\Adobe Premiere Pro 2027\Adobe Premiere Pro.exe"; 'Adobe Premiere Pro (Beta)'="$pf\Adobe Premiere Pro (Beta)\Adobe Premiere Pro (Beta).exe"; 'Adobe Media Encoder'="$pf\Adobe Media Encoder 2027\Adobe Media Encoder.exe"; 'Bridge'="$pf\Adobe Bridge 2027\Bridge.exe"; 'lightroom'="$pf\Adobe Lightroom CC\lightroom.exe"; 'Acrobat'="$pf\Acrobat DC\Acrobat\Acrobat.exe" }
foreach ($k in $all.Keys) { foreach ($src in $(if ($k -eq 'Acrobat') { ,'w' } else { 'w','h' })) {   # w = มีหน้าต่าง, h = ไม่มีหน้าต่าง (กำลัง Render)
  [void](New-Item -ItemType Directory -Force (Split-Path $all[$k])); Copy-Item "out\$src.exe" $all[$k] -Force
  Start-Process $all[$k]; StartAll; Start-Sleep 2; [void](Auto); $n = Names
  Ok ($n -contains $k -and $n -contains 'Adobe Desktop Service' -and $n -contains 'CoreSync') "$k ($(if($src -eq 'w'){'window'}else{'no window'})): stays open, its helper and CoreSync kept"
  Get-Process $k -EA 0 | Stop-Process -Force; Start-Sleep 1 } }
[void](Auto); Copy-Item out\w.exe $fake.ps -Force
foreach ($k in $all.Keys) { Copy-Item out\w.exe $all[$k] -Force; Start-Process $all[$k] }; Start-Sleep 3; [void](Run Setup); [void](Disable-ScheduledTask $tk); $n = Names; Ok (-not ($all.Keys | Where-Object { $n -notcontains $_ })) 'setup with all 9 programs open: none closed'
foreach ($k in $all.Keys) { Get-Process $k -EA 0 | Stop-Process -Force }; [void](Auto)
"== two sightings, downloads, respawn" | Add-Content $log
Down; Remove-Item "$env:LOCALAPPDATA\BackgroundOff\auto-state.txt" -EA 0
Start-Process $fake.cc; StartAll; Start-Sleep 2; Tick; Tick; Tick; $n = Names; Ok ($n -contains 'Creative Cloud' -and $n -contains 'CoreSync') 'Creative Cloud window open: 3 checks, nothing closed'
[void](Get-Process 'Creative Cloud').CloseMainWindow(); Start-Sleep 2; Tick; Ok ((Names) -contains 'Creative Cloud') 'window closed: 1st check only notes it'; Tick; Tick; $n = Names; Ok ($n -notcontains 'Creative Cloud' -and $n -notcontains 'CoreSync' -and $n -notcontains 'Adobe Desktop Service') 'window closed: closed by itself on the next checks'
Set-Content out\d.cs 'using System.IO;class P{static void Main(){var f=Path.GetTempFileName();var b=new byte[262144];while(true){using(var s=new FileStream(f,FileMode.Create)){s.Write(b,0,b.Length);}System.Threading.Thread.Sleep(250);}}}'; & $csc /nologo /target:winexe /out:out\d.exe out\d.cs
Copy-Item out\d.exe $fake.ads -Force; Start-Process $fake.cc; Start-Sleep 1; Start-Process $fake.ads; Start-Sleep 1; [void](Get-Process 'Creative Cloud').CloseMainWindow(); Start-Sleep 1; Tick; Tick; Tick; $n = Names; Ok ($n -contains 'Creative Cloud' -and $n -contains 'Adobe Desktop Service') 'still downloading after window closed: not closed'; Get-Process 'Adobe Desktop Service','Creative Cloud' -EA 0 | Stop-Process -Force; Start-Sleep 1; Copy-Item out\h.exe $fake.ads -Force
Start-Process $fake.cc; Start-Process $fake.ps; StartAll; Start-Sleep 1; [void](Get-Process 'Creative Cloud').CloseMainWindow(); Start-Sleep 1; Tick; Tick; Tick; $n = Names; Ok ($n -notcontains 'Creative Cloud' -and $n -contains 'CoreSync' -and $n -contains 'Photoshop') 'Photoshop open: Creative Cloud itself closes, helpers stay'
Get-Process Photoshop -EA 0 | Stop-Process -Force; Start-Sleep 1; Tick; Tick; Tick; Ok ((Names) -notcontains 'CoreSync') 'after Photoshop is closed: helpers close by themselves'
Remove-Item "$env:LOCALAPPDATA\BackgroundOff\auto-state.txt" -EA 0; for ($i=0; $i -lt 14; $i++) { if ((Names) -notcontains 'CCXProcess') { Start-Process $fake.ccx; Start-Sleep 1 }; Tick }; Ok ((Get-Content $lab -Encoding UTF8 | Select-String 'พักไว้ 1 ชั่วโมง').Count -ge 1 -and (Names) -contains 'CCXProcess') 'something keeps coming back: stops fighting it'; Get-Process CCXProcess -EA 0 | Stop-Process -Force
"== really automatic: nobody presses anything" | Add-Content $log
Remove-Item "$env:LOCALAPPDATA\BackgroundOff\auto-state.txt" -EA 0; [void](Enable-ScheduledTask $tk); Up 'acro','tray','cef','acds','intouch'; Start-Process $fake.cc; StartAll; Start-Sleep 150; $n = Names; Ok ($n -contains 'Acrobat' -and $n -contains 'ACDSeeUltimate18' -and $n -contains 'Creative Cloud') '2.5 min with windows open: Windows ran the checker, nothing closed'
$t0 = Get-Date; foreach ($k in 'Acrobat','ACDSeeUltimate18','Creative Cloud') { [void](Get-Process $k).CloseMainWindow() }
while (((Get-Date) - $t0).TotalSeconds -lt 420) { $n = Names; if (-not ('Acrobat','acrotray','AcroCEF','ACDSeeUltimate18','ACDSeeInTouch2','Creative Cloud','CoreSync','Adobe Desktop Service','CCXProcess' | Where-Object { $n -contains $_ })) { break }; Start-Sleep 5 }
$sec = [int]((Get-Date) - $t0).TotalSeconds; Ok ($sec -lt 420) "all leftovers of all 3 programs closed by themselves in $sec seconds"; Start-Sleep 3; Ok (-not (Get-Process BackgroundOffAuto* -EA 0)) 'checker not left in background'; [void](Disable-ScheduledTask $tk)
"== undo" | Add-Content $log
[void](Run Setup)
$r = Run Undo; Ok ($r -eq 0) "undo exit 0 (got $r)"
Ok ($null -eq (Val "$cu\Explorer\StartupApproved\Run" 'CCXProcess')) 'HKCU startup restored'; Ok ((Val $ap 'Adobe Creative Cloud')[0] -eq 2) 'HKLM32 original value restored'; $bn = (Get-Item $bl).GetValueNames(); Ok ($bn -notcontains $idA -and $bn -notcontains $idB) 'explorer parts restored'; Ok ($bn -notcontains $idO) 'undo also restores what the old name had changed'
Ok ((Get-ScheduledTask 'Launch Adobe CCXProcess').State -ne 'Disabled') 'task restored'; Ok ($null -eq (Val "$cu\Explorer\StartupApproved\StartupFolder" 'Helper.lnk') -and $null -eq (Val $ap 'Acrobat Assistant 8.0') -and (Get-ScheduledTask 'ACDSee Helper').State -ne 'Disabled') 'Acrobat + ACDSee restored'; Start-Process $fake.core -EA 0; Start-Sleep 1; Ok ((Names) -contains 'CoreSync') 'CoreSync can start again after undo'; Ok (-not (Get-ChildItem $desk -Filter *.lnk | Where-Object Name -match 'ปิดแล้วปิดจริง|ที่ค้างเบื้องหลัง')) 'shortcuts removed'; Ok (-not (Get-ScheduledTask $tk -EA 0) -and -not (Test-Path $exe)) 'auto task and checker removed'
"== real double-click of the .bat + screenshots" | Add-Content $log
Start-Process $fake.ps; Start-Process $x.tray; Start-Process $x.intouch; Start-Process $x.acds; Start-Sleep 2; Copy-Item $lab out\BackgroundOff.log; Get-ChildItem $dir -Filter '1 *.bat' | ForEach-Object { Start-Process $_.FullName }; Start-Sleep 8; Shot 'setup_question.png'
Add-Type 'using System;using System.Runtime.InteropServices;public class M{[DllImport("user32.dll")]public static extern bool SetCursorPos(int x,int y);[DllImport("user32.dll")]public static extern void mouse_event(uint f,uint x,uint y,uint d,IntPtr e);}'
Add-Type -AssemblyName UIAutomationClient,UIAutomationTypes
$A = [Windows.Automation.AutomationElement]; $T = [Windows.Automation.TreeScope]
function Dlg { $A::RootElement.FindAll($T::Descendants, (New-Object Windows.Automation.AndCondition((New-Object Windows.Automation.PropertyCondition($A::NameProperty,'BackgroundOff v1.6')),(New-Object Windows.Automation.PropertyCondition($A::ClassNameProperty,'#32770'))))) | Select-Object -First 1 }
function DlgText { $d = Dlg; if ($d) { (@($d.FindAll($T::Descendants, [Windows.Automation.Condition]::TrueCondition)) | ForEach-Object { $_.Current.Name }) -join ' ' } }
function Press($n) { $d = Dlg; if ($d) { $b = $d.FindFirst($T::Descendants, (New-Object Windows.Automation.PropertyCondition($A::NameProperty,$n))); if ($b) { $c = $b.Current.BoundingRectangle; [void][M]::SetCursorPos([int]($c.X+$c.Width/2),[int]($c.Y+$c.Height/2)); Start-Sleep -Milliseconds 300; [M]::mouse_event(2,0,0,0,[IntPtr]::Zero); Start-Sleep -Milliseconds 80; [M]::mouse_event(4,0,0,0,[IntPtr]::Zero); return $true } }; return $false }
Ok ((DlgText) -match 'ทำเลยไหม') 'bat opens the question box'; Ok (Press 'Yes') 'Yes button pressed'
for ($i=0; $i -lt 40 -and "$(DlgText)" -notmatch 'เรียบร้อย'; $i++) { Start-Sleep 1 }
Shot 'setup_done.png'; $dt = "$(DlgText)"; Ok ($dt -match 'เรียบร้อย' -and $dt -match 'ไม่ต้องกดอะไรอีก' -and $dt -notmatch 'ไม่สำเร็จ|ไม่เจอ|ยังอยู่') 'result box shown after the real click'; [void](Press 'OK')
Ok ((Names) -contains 'Photoshop') 'Photoshop still open at the end'
Copy-Item $lab out\BackgroundOff_full.log
$f = (Select-String $log -Pattern '^FAIL').Count; $q = (Select-String $log -Pattern '^PASS').Count; Add-Content $log "TOTAL: $q pass, $f fail"; Get-Content $log
