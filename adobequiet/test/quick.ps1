# ทดสอบเฉพาะจุด: บริการอัปเดตของ Acrobat
[void](New-Item -ItemType Directory -Force out); $log = "$PWD\out\result.txt"
function Ok($c, $n) { $l = $(if ($c) { "PASS $n" } else { "FAIL $n" }); $l; Add-Content $log $l -Encoding UTF8 }
Set-Content out\s.cs 'using System.ServiceProcess;class S:ServiceBase{protected override void OnStart(string[] a){}static void Main(){Run(new S());}}'
& 'C:\Windows\Microsoft.NET\Framework64\v4.0.30319\csc.exe' /nologo /out:C:\armsvc.exe /r:System.ServiceProcess.dll out\s.cs
foreach ($n in 'AdobeARMservice','AdobeUpdateService') { [void](New-Service -Name $n -BinaryPathName 'C:\armsvc.exe' -StartupType Automatic -DisplayName "Fake $n"); Start-Service $n }
$dir = 'C:\Users\Public\Documents\Arak Lab Tools\12 BackgroundOff'; [void](New-Item -ItemType Directory -Force $dir); Copy-Item adobequiet\src\* $dir -Recurse -Force
function Run($m) { $p = Start-Process powershell.exe "-NoProfile -ExecutionPolicy Bypass -File `"$dir\app\AdobeQuiet.ps1`" -Mode $m -Quiet" -PassThru -WindowStyle Hidden; [void]$p.Handle; [void]$p.WaitForExit(120000); $p.ExitCode }
function SvState($n) { $s = Get-Service $n; "$($s.Status)/$($s.StartType)" }
Ok ((SvState AdobeARMservice) -eq 'Running/Automatic') 'before: running'
$r = Run Setup; Ok ($r -eq 0) "setup exit $r"; Ok ((SvState AdobeARMservice) -eq 'Stopped/Disabled') "Acrobat Update Service stopped and off ($(SvState AdobeARMservice))"; Ok ((SvState AdobeUpdateService) -eq 'Running/Automatic') 'Creative Cloud update service untouched'
$r = Run Setup; Ok ($r -eq 0 -and (SvState AdobeARMservice) -eq 'Stopped/Disabled') 'setup again is fine'
$r = Run Undo; Ok ($r -eq 0 -and (SvState AdobeARMservice) -eq 'Running/Automatic') "undo brings it back ($(SvState AdobeARMservice))"
Copy-Item "$dir\logs\AdobeQuiet.log" out\quick.log; Add-Content $log 'DONE'
