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
$dir = 'C:\Users\Public\Documents\Arak Lab Tools\12 AdobeQuiet ทดสอบ'; [void](New-Item -ItemType Directory -Force $dir); Copy-Item adobequiet\src\* $dir -Recurse -Force
$ps1 = "$dir\app\AdobeQuiet.ps1"; $lab = "$dir\logs\AdobeQuiet.log"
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
function Names { @(Get-Process | ForEach-Object { $_.Name }) }
function StartAll { foreach ($k in 'core','ccx','node','ads','other','gc') { Start-Process $fake[$k] }; Start-Sleep 1 }
function Val($k,$n) { if (Test-Path $k) { (Get-Item $k).GetValue($n) } }
function Shot($f) { Add-Type -AssemblyName System.Drawing,System.Windows.Forms; $b=[Windows.Forms.Screen]::PrimaryScreen.Bounds; $i=New-Object Drawing.Bitmap $b.Width,$b.Height; $g=[Drawing.Graphics]::FromImage($i); $g.CopyFromScreen(0,0,0,0,$i.Size); $i.Save("$PWD\out\$f"); $g.Dispose(); $i.Dispose() }

"== setup" | Add-Content $log
if (-not (Get-Process explorer -EA 0)) { Start-Process explorer.exe; Start-Sleep 5 }
Start-Process explorer.exe 'C:\Windows\Web'; Start-Sleep 5
StartAll; Start-Process $fake.cc; Start-Process $fake.ps; Start-Sleep 2; $ex0 = @(Get-Process explorer -EA 0).Id
$r = Run Setup; Ok ($r -eq 0) "setup exit 0 (got $r)"
$n = Names; Ok (-not ('Photoshop','CoreSync','CCXProcess','Adobe Desktop Service','Creative Cloud' | Where-Object { $n -notcontains $_ })) 'setup closes nothing: Photoshop, CoreSync and helpers all still running'
Ok (-not ((icacls $fake.core) -match 'DENY')) 'CoreSync file permissions untouched'
Ok ([bool](Get-Process node -EA 0 | Where-Object { $_.Path -like 'C:\othernode*' })) 'other node untouched'; Ok ($n -contains 'AGSService') 'Adobe genuine service untouched'
Ok ((Val "$cu\Explorer\StartupApproved\Run" 'CCXProcess')[0] -eq 3) 'startup HKCU off'; Ok ((Val "$lm\Explorer\StartupApproved\Run" 'Adobe CCXProcess')[0] -eq 3) 'startup HKLM off'; Ok ((Val $ap 'Adobe Creative Cloud')[0] -eq 3) 'startup HKLM32 off'
Ok ($null -eq (Val "$cu\Explorer\StartupApproved\Run" 'LINE')) 'LINE startup untouched'; Ok ($null -eq (Val "$lm\Explorer\StartupApproved\Run" 'AdobeGCInvoker-1.0')) 'GCInvoker untouched'
$bl = "$lm\Shell Extensions\Blocked"; $bn = (Get-Item $bl).GetValueNames(); Ok ($bn -contains $idA) 'CoreSync overlay blocked'; Ok ($bn -contains $idB) 'Adobe OS Extension blocked'; Ok ($bn -notcontains $idX) 'other extension untouched'
Ok ((Get-ScheduledTask 'Launch Adobe CCXProcess').State -eq 'Disabled') 'CCX task disabled'; Ok ((Get-ScheduledTask 'Adobe Acrobat Update Task').State -ne 'Disabled') 'Acrobat update task untouched'
$ex1 = @(Get-Process explorer -EA 0).Id; Ok ($ex1.Count -gt 0 -and -not ($ex1 | Where-Object { $_ -in $ex0 })) 'explorer restarted'
Start-Sleep 4; $w = @((New-Object -ComObject Shell.Application).Windows() | ForEach-Object { $_.Document.Folder.Self.Path }); Ok ($w -contains 'C:\Windows\Web') "open folder came back ($($w -join ','))"
$desk = [Environment]::GetFolderPath('DesktopDirectory'); $lnk = @(Get-ChildItem $desk -Filter *.lnk | ForEach-Object Name); Ok (($lnk -match 'ปิดแล้วปิดจริง').Count -eq 1 -and ($lnk -match 'ตัวที่ค้างเบื้องหลัง').Count -eq 1) "shortcuts: $($lnk -join ' | ')"
$sf = "$cu\Explorer\StartupApproved\StartupFolder"
Ok ((Val $ap 'Acrobat Assistant 8.0')[0] -eq 3 -and (Val "$cu\Explorer\StartupApproved\Run" 'Adobe Acrobat Synchronizer')[0] -eq 3) 'Acrobat startup off (2)'; Ok ((Val "$cu\Explorer\StartupApproved\Run" 'ACDSeeCommanderUltimate18')[0] -eq 3 -and (Val $sf 'Helper.lnk')[0] -eq 3) 'ACDSee startup off (registry + Startup folder)'; Ok ($null -eq (Val $sf 'Mine.lnk')) 'other Startup shortcut untouched'; Ok ((Get-ScheduledTask 'ACDSee Helper').State -eq 'Disabled') 'ACDSee task disabled'
"== Acrobat and ACDSee" | Add-Content $log
Get-Process Photoshop,'Creative Cloud' -EA 0 | Stop-Process -Force; [void](Run Close)
function Up($ks) { foreach ($k in $ks) { Start-Process $x[$k] }; Start-Sleep 2 }
function Down { foreach ($k in $x.Keys) { Get-Process ([IO.Path]::GetFileNameWithoutExtension($x[$k])) -EA 0 | Stop-Process -Force }; Start-Sleep 1 }
Up 'acro','tray','coll','cef','acds','intouch'; [void](Run Close); $n = Names; Ok ($n -contains 'Acrobat' -and $n -contains 'AcroCEF' -and $n -contains 'ACDSeeUltimate18' -and $n -contains 'ACDSeeInTouch2') 'both open with windows: nothing closed'
[void](Get-Process Acrobat).CloseMainWindow(); Start-Sleep 2; Ok ((Names) -contains 'Acrobat') 'fake Acrobat lingers after its window is closed'; [void](Run Close); $n = Names; Ok (-not ('Acrobat','acrotray','AdobeCollabSync','AcroCEF' | Where-Object { $n -contains $_ }) -and $n -contains 'ACDSeeUltimate18' -and $n -contains 'ACDSeeInTouch2') 'Acrobat leftovers closed, open ACDSee kept'
[void](Get-Process ACDSeeUltimate18).CloseMainWindow(); Start-Sleep 2; Up 'acro'; [void](Run Close); $n = Names; Ok ($n -notcontains 'ACDSeeUltimate18' -and $n -notcontains 'ACDSeeInTouch2' -and $n -contains 'Acrobat') 'ACDSee leftovers closed, open Acrobat kept'; Down
Copy-Item out\b.exe $x.acro -Force; Copy-Item out\b.exe $x.acds -Force; Up 'acro','acds','cef'; [void](Run Close); $n = Names; Ok ($n -contains 'Acrobat' -and $n -contains 'AcroCEF' -and $n -contains 'ACDSeeUltimate18') 'no window but working (printing/converting): not closed'; Down; Copy-Item out\w.exe $x.acro -Force; Copy-Item out\w.exe $x.acds -Force
Up 'acro','acds'; Down; Up 'acro','acds'; $n = Names; Ok ($n -contains 'Acrobat' -and $n -contains 'ACDSeeUltimate18') 'both programs still open normally afterwards'; Down
Up 'tray','coll','intouch'; $ex2 = @(Get-Process explorer).Id; [void](Run Setup); $n = Names; Ok ($n -notcontains 'acrotray' -and $n -notcontains 'ACDSeeInTouch2') 'setup itself closes leftovers'; Ok (-not (Compare-Object $ex2 @(Get-Process explorer).Id)) 'folders not restarted when already set up (Arak PC case)'
"== setup twice keeps original backup" | Add-Content $log
$r = Run Setup; Ok ($r -eq 0) 'second setup exit 0'; Ok (@(Get-ChildItem $desk -Filter *.lnk | Where-Object Name -match 'Adobe|Creative').Count -eq 2) 'no duplicate shortcuts'
"== close" | Add-Content $log
Get-Process Photoshop -EA 0 | Stop-Process -Force; Start-Sleep 1; [void](Run Close)
StartAll; Start-Process $fake.ps; Start-Sleep 2; $r = Run Close; $n = Names; Ok ($r -eq 0 -and $n -contains 'CoreSync' -and $n -contains 'Adobe Desktop Service' -and $n -contains 'Photoshop') 'Photoshop open: CoreSync, helper and Photoshop all kept'
Get-Process Photoshop -EA 0 | Stop-Process -Force; Start-Sleep 1; $r = Run Close; Ok ((Names) -notcontains 'Adobe Desktop Service') 'Photoshop closed: all closed'
StartAll; Start-Process $fake.inst; Start-Sleep 1; $r = Run Close; Ok ($r -eq 3 -and (Names) -contains 'CoreSync') 'installing: nothing closed'; Get-Process Setup -EA 0 | Stop-Process -Force; [void](Run Close)
"== every Adobe program stays open" | Add-Content $log
$all = [ordered]@{ 'Photoshop'="$pf\Adobe Photoshop 2027\Photoshop.exe"; 'Illustrator'="$pf\Adobe Illustrator 2027\Support Files\Contents\Windows\Illustrator.exe"; 'AfterFX'="$pf\Adobe After Effects 2027\Support Files\AfterFX.exe"; 'Adobe Premiere Pro'="$pf\Adobe Premiere Pro 2027\Adobe Premiere Pro.exe"; 'Adobe Premiere Pro (Beta)'="$pf\Adobe Premiere Pro (Beta)\Adobe Premiere Pro (Beta).exe"; 'Adobe Media Encoder'="$pf\Adobe Media Encoder 2027\Adobe Media Encoder.exe"; 'Bridge'="$pf\Adobe Bridge 2027\Bridge.exe"; 'lightroom'="$pf\Adobe Lightroom CC\lightroom.exe"; 'Acrobat'="$pf\Acrobat DC\Acrobat\Acrobat.exe" }
foreach ($k in $all.Keys) { foreach ($src in $(if ($k -eq 'Acrobat') { ,'w' } else { 'w','h' })) {   # w = มีหน้าต่าง, h = ไม่มีหน้าต่าง (กำลัง Render)
  [void](New-Item -ItemType Directory -Force (Split-Path $all[$k])); Copy-Item "out\$src.exe" $all[$k] -Force
  Start-Process $all[$k]; StartAll; Start-Sleep 2; [void](Run Close); $n = Names
  Ok ($n -contains $k -and $n -contains 'Adobe Desktop Service' -and $n -contains 'CoreSync') "$k ($(if($src -eq 'w'){'window'}else{'no window'})): stays open, its helper and CoreSync kept"
  Get-Process $k -EA 0 | Stop-Process -Force; Start-Sleep 1 } }
[void](Run Close); Copy-Item out\w.exe $fake.ps -Force
foreach ($k in $all.Keys) { Copy-Item out\w.exe $all[$k] -Force; Start-Process $all[$k] }; Start-Sleep 3; [void](Run Setup); $n = Names; Ok (-not ($all.Keys | Where-Object { $n -notcontains $_ })) 'setup with all 9 programs open: none closed'
foreach ($k in $all.Keys) { Get-Process $k -EA 0 | Stop-Process -Force }; [void](Run Close)
"== open wrapper" | Add-Content $log
$p = Run Open -NoWait; Start-Sleep 8; StartAll; Ok ((Names) -contains 'Creative Cloud' -and -not $p.HasExited) 'CC open, waiter alive'
Start-Sleep 12; Ok ((Names) -contains 'CoreSync') 'nothing closed while window is open'
[void](Get-Process 'Creative Cloud').CloseMainWindow(); Start-Sleep 3; Ok ((Names) -contains 'Creative Cloud') 'fake CC hides in background like the real one'
[void]$p.WaitForExit(40000); $n = Names; Ok ($p.HasExited -and $n -notcontains 'Creative Cloud' -and $n -notcontains 'CoreSync' -and $n -notcontains 'Adobe Desktop Service') 'window closed: everything really closed, waiter gone'
$p = Run Open -NoWait; Start-Sleep 6; StartAll; Start-Process $fake.ps; Start-Sleep 2; [void](Get-Process 'Creative Cloud').CloseMainWindow(); [void]$p.WaitForExit(40000); $n = Names; Ok ($n -notcontains 'Creative Cloud' -and $n -contains 'CoreSync' -and $n -contains 'Photoshop') 'CC window closed while Photoshop open: only Creative Cloud closed'; Get-Process Photoshop -EA 0 | Stop-Process -Force; Start-Sleep 1; [void](Run Close)
"== undo" | Add-Content $log
[void](Run Setup)
$r = Run Undo; Ok ($r -eq 0) "undo exit 0 (got $r)"
Ok ($null -eq (Val "$cu\Explorer\StartupApproved\Run" 'CCXProcess')) 'HKCU startup restored'; Ok ((Val $ap 'Adobe Creative Cloud')[0] -eq 2) 'HKLM32 original value restored'; $bn = (Get-Item $bl).GetValueNames(); Ok ($bn -notcontains $idA -and $bn -notcontains $idB) 'explorer parts restored'
Ok ((Get-ScheduledTask 'Launch Adobe CCXProcess').State -ne 'Disabled') 'task restored'; Ok ($null -eq (Val "$cu\Explorer\StartupApproved\StartupFolder" 'Helper.lnk') -and $null -eq (Val $ap 'Acrobat Assistant 8.0') -and (Get-ScheduledTask 'ACDSee Helper').State -ne 'Disabled') 'Acrobat + ACDSee restored'; Start-Process $fake.core -EA 0; Start-Sleep 1; Ok ((Names) -contains 'CoreSync') 'CoreSync can start again after undo'; Ok (-not (Get-ChildItem $desk -Filter *.lnk | Where-Object Name -match 'ปิดแล้วปิดจริง|ที่ค้างเบื้องหลัง')) 'shortcuts removed'
"== real double-click of the .bat + screenshots" | Add-Content $log
Start-Process $fake.ps; Start-Process $x.tray; Start-Process $x.intouch; Start-Process $x.acds; Start-Sleep 2; Copy-Item $lab out\AdobeQuiet.log; Get-ChildItem $dir -Filter '1 *.bat' | ForEach-Object { Start-Process $_.FullName }; Start-Sleep 8; Shot 'setup_question.png'
Add-Type 'using System;using System.Runtime.InteropServices;public class M{[DllImport("user32.dll")]public static extern bool SetCursorPos(int x,int y);[DllImport("user32.dll")]public static extern void mouse_event(uint f,uint x,uint y,uint d,IntPtr e);}'
Add-Type -AssemblyName UIAutomationClient,UIAutomationTypes
$A = [Windows.Automation.AutomationElement]; $T = [Windows.Automation.TreeScope]
function Dlg { $A::RootElement.FindAll($T::Descendants, (New-Object Windows.Automation.AndCondition((New-Object Windows.Automation.PropertyCondition($A::NameProperty,'AdobeQuiet v1.4')),(New-Object Windows.Automation.PropertyCondition($A::ClassNameProperty,'#32770'))))) | Select-Object -First 1 }
function DlgText { $d = Dlg; if ($d) { (@($d.FindAll($T::Descendants, [Windows.Automation.Condition]::TrueCondition)) | ForEach-Object { $_.Current.Name }) -join ' ' } }
function Press($n) { $d = Dlg; if ($d) { $b = $d.FindFirst($T::Descendants, (New-Object Windows.Automation.PropertyCondition($A::NameProperty,$n))); if ($b) { $c = $b.Current.BoundingRectangle; [void][M]::SetCursorPos([int]($c.X+$c.Width/2),[int]($c.Y+$c.Height/2)); Start-Sleep -Milliseconds 300; [M]::mouse_event(2,0,0,0,[IntPtr]::Zero); Start-Sleep -Milliseconds 80; [M]::mouse_event(4,0,0,0,[IntPtr]::Zero); return $true } }; return $false }
Ok ((DlgText) -match 'ทำเลยไหม') 'bat opens the question box'; Ok (Press 'Yes') 'Yes button pressed'
for ($i=0; $i -lt 40 -and "$(DlgText)" -notmatch 'เรียบร้อย'; $i++) { Start-Sleep 1 }
Shot 'setup_done.png'; $dt = "$(DlgText)"; Ok ($dt -match 'เรียบร้อย' -and $dt -match 'จะไม่เปิดเอง' -and $dt -notmatch 'ไม่สำเร็จ|ไม่เจอ|ยังอยู่') 'result box shown after the real click'; [void](Press 'OK')
Ok ((Names) -contains 'Photoshop') 'Photoshop still open at the end'
Copy-Item $lab out\AdobeQuiet_full.log
$f = (Select-String $log -Pattern '^FAIL').Count; $q = (Select-String $log -Pattern '^PASS').Count; Add-Content $log "TOTAL: $q pass, $f fail"; Get-Content $log
