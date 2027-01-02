// PhoneMic (ไมค์มือถือ) v1.0 — โปรแกรมฝั่งคอม Windows: หน้าต่าง, ติดตั้ง, ไอคอนมุมขวาล่าง
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.IO.Compression;
using System.Net;
using System.Security.Cryptography.X509Certificates;
using System.Linq;
using System.Text;
using System.Threading;
using System.Windows.Forms;
using Microsoft.Win32;

namespace SabaijaiMic
{
    public static class Program
    {
        public const string AppName = "PhoneMic";
        public const string OldName = "ไมค์มือถือ"; // ชื่อเดิม v1.0–1.2 (ย้ายข้อมูลมาให้เอง)
        public const string ExeName = "PhoneMic_v" + Proto.Version + ".exe";
        public static string OldDir { get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), OldName); } }
        public const string AppPage = "https://arak99.github.io/kumremote/mic/";
        public static string Dir { get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), AppName); } }
        public static string Self { get { return Process.GetCurrentProcess().MainModule.FileName; } }

        [STAThread]
        public static int Main(string[] args)
        {
            try { ServicePointManager.SecurityProtocol |= SecurityProtocolType.Tls12; } catch { }
            if (args.Length > 0 && args[0] == "/install-admin") return Installer.AdminInstall();
            if (args.Length > 0 && args[0] == "/uninstall-admin") return Installer.AdminUninstall();
            string me = Process.GetCurrentProcess().ProcessName;
            // เปิดเวอร์ชันใหม่ = ปิดเวอร์ชันเก่าที่ยังเปิดอยู่ให้เอง
            foreach (var p in Process.GetProcesses())
            {
                try { if (p.Id != Process.GetCurrentProcess().Id && (p.ProcessName.StartsWith("ไมค์มือถือ_v") || p.ProcessName.StartsWith("PhoneMic_v")) && p.ProcessName != me) { p.Kill(); p.WaitForExit(5000); } } catch { }
            }
            bool created;
            var mutex = new Mutex(true, "Local\\SabaijaiMic", out created);
            var showEv = new EventWaitHandle(false, EventResetMode.AutoReset, "Local\\SabaijaiMicShow");
            if (!created)
            {
                try { created = mutex.WaitOne(3000); } catch (AbandonedMutexException) { created = true; }
                if (!created) { showEv.Set(); return 0; }
            }
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            bool tray = args.Length > 0 && (args[0] == "/tray" || args[0] == "/autoupdated"); // v2.15 อัปเดตเองตอนซ่อนอยู่ → เปิดกลับแบบซ่อน
            Installer.MigrateOldName();
            // ติดตั้งแล้ว (ไม่ต้องใช้สิทธิ์ผู้ดูแล) แต่เปิดจากที่อื่น/เวอร์ชันใหม่ → ย้ายเข้าที่ + อัปเดตการเปิดเอง เงียบๆ
            string note = null;
            try
            {
                if (!Installer.NeedsAdmin() && !Installer.UpToDate())
                {
                    string err = Installer.Install();
                    if (err == null && !Installer.RunningInstalled())
                    {
                        mutex.ReleaseMutex(); mutex.Close();
                        Process.Start(Installer.InstalledExe, args.Length > 0 && args[0] == "/autoupdated" ? "/autoupdated" : tray ? "/tray" : "/updated");
                        return 0;
                    }
                    if (err == null) note = "UPDATED";
                }
            }
            catch { }
            if (args.Length > 0 && (args[0] == "/updated" || args[0] == "/autoupdated")) note = "UPDATED";
            try { Installer.PlaceShortcuts(false); } catch { } // ทางลัดชื่อเก่า → เปลี่ยนเป็น "PhoneMic v" + รุ่นนี้
            var f = new MainForm(tray, showEv, note);
            Application.Run(f);
            GC.KeepAlive(mutex);
            return 0;
        }
    }

    public static class Installer
    {
        const string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";
        const string PackUrl = "https://download.vb-audio.com/Download_CABLE/VBCABLE_Driver_Pack45.zip";
        const string FwTcp = "PhoneMic (TCP 47821)", FwUdp = "PhoneMic (UDP 47820)";
        const string OldFwTcp = "ไมค์มือถือ (TCP 47821)", OldFwUdp = "ไมค์มือถือ (UDP 47820)";
        static string AdminDone { get { return Path.Combine(Program.Dir, "ติดตั้งส่วนของ Windows แล้ว.txt"); } }
        public static string InstalledExe { get { return Path.Combine(Program.Dir, Program.ExeName); } }

        public static bool CableReady() { return WaveOutPlayer.FindCable() >= 0; }
        public static bool NeedsAdmin() { return !CableReady() || !File.Exists(AdminDone); }
        public static bool RunningInstalled() { return string.Equals(Path.GetFullPath(Program.Self), Path.GetFullPath(InstalledExe), StringComparison.OrdinalIgnoreCase); }
        /// <summary>ย้ายจากชื่อเดิม "ไมค์มือถือ" (v1.0–1.2): ข้อมูล/กุญแจ (มือถือไม่ต้องจับคู่ใหม่), ไมค์เสมือน, ลบเปิดเองและทางลัดชื่อเดิม</summary>
        public static void MigrateOldName()
        {
            try
            {
                string od = Program.OldDir;
                if (!Directory.Exists(od)) return;
                Directory.CreateDirectory(Program.Dir);
                foreach (var f in Directory.GetFiles(od))
                {
                    string n = Path.GetFileName(f);
                    if (n.EndsWith(".exe", StringComparison.OrdinalIgnoreCase)) continue;
                    string dst = Path.Combine(Program.Dir, n);
                    if (!File.Exists(dst)) File.Copy(f, dst);
                }
                string ovb = Path.Combine(od, "VBCABLE"), nvb = Path.Combine(Program.Dir, "VBCABLE");
                if (Directory.Exists(ovb) && !Directory.Exists(nvb))
                {
                    Directory.CreateDirectory(nvb);
                    foreach (var f in Directory.GetFiles(ovb)) File.Copy(f, Path.Combine(nvb, Path.GetFileName(f)), true);
                }
                using (var k = Registry.CurrentUser.CreateSubKey(RunKey)) k.DeleteValue(Program.OldName, false);
                try { File.Delete(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Programs), Program.OldName + ".lnk")); } catch { }
                try { File.Delete(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), Program.OldName + ".lnk")); } catch { }
                Log("ย้ายข้อมูลจากชื่อเดิม \"" + Program.OldName + "\" แล้ว");
                // ลบโฟลเดอร์เดิม (ลองซ้ำเผื่อตัวเก่ายังปิดไม่เสร็จ)
                new Thread(() => { for (int t = 0; t < 10; t++) { try { Directory.Delete(od, true); return; } catch { Thread.Sleep(2000); } } }) { IsBackground = true }.Start();
            }
            catch (Exception ex) { Log("ย้ายข้อมูลชื่อเดิมไม่ครบ: " + ex.Message); }
        }

        public static bool UpToDate()
        {
            if (!RunningInstalled()) return false;
            try { using (var k = Registry.CurrentUser.OpenSubKey(RunKey)) { var v = k == null ? null : k.GetValue(Program.AppName) as string; return v != null && v.IndexOf(Program.ExeName, StringComparison.OrdinalIgnoreCase) >= 0; } }
            catch { return false; }
        }
        public static bool IsInstalled() { return File.Exists(InstalledExe) && File.Exists(AdminDone) && CableReady(); }

        public static bool AutoStart
        {
            get { using (var k = Registry.CurrentUser.OpenSubKey(RunKey)) return k != null && k.GetValue(Program.AppName) != null; }
            set
            {
                using (var k = Registry.CurrentUser.CreateSubKey(RunKey))
                    if (value) k.SetValue(Program.AppName, "\"" + InstalledExe + "\" /tray"); else k.DeleteValue(Program.AppName, false);
            }
        }

        static void Log(string s) { try { File.AppendAllText(Path.Combine(Program.Dir, "ติดตั้ง_log.txt"), DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss ") + s + "\r\n", Encoding.UTF8); } catch { } }

        // ขั้นตอนที่ต้องใช้สิทธิ์ผู้ดูแล (Windows ถาม Yes ครั้งเดียว)
        public static int AdminInstall()
        {
            Directory.CreateDirectory(Program.Dir);
            try
            {
                string oldSpeaker = AudioDevices.DefaultId(AudioDevices.Render);
                if (!CableReady())
                {
                    string pd = Path.Combine(Program.Dir, "VBCABLE");
                    Directory.CreateDirectory(pd);
                    string zip = Path.Combine(pd, "VBCABLE_Driver_Pack45.zip");
                    Log("โหลด VB-CABLE");
                    using (var wc = new WebClient()) wc.DownloadFile(PackUrl, zip);
                    foreach (var f in Directory.GetFiles(pd)) if (!f.EndsWith(".zip")) File.Delete(f);
                    ZipFile.ExtractToDirectory(zip, pd);
                    string setup = Path.Combine(pd, Environment.Is64BitOperatingSystem ? "VBCABLE_Setup_x64.exe" : "VBCABLE_Setup.exe");
                    if (!File.Exists(setup)) throw new Exception("ไม่พบตัวติดตั้งใน VB-CABLE");
                    TrustPublisher(pd, setup);
                    Log("ติดตั้ง VB-CABLE");
                    var p = Process.Start(new ProcessStartInfo(setup, "-i -h") { UseShellExecute = false, WorkingDirectory = pd });
                    if (!p.WaitForExit(180000)) Log("ตัวติดตั้งช้าเกิน 3 นาที"); else Log("ตัวติดตั้ง VB-CABLE จบ code=" + p.ExitCode);
                    for (int i = 0; i < 20 && !CableReady(); i++) Thread.Sleep(1000);
                    if (!CableReady())
                    {
                        // ทางที่สอง: ลงไดรเวอร์เองด้วยวิธีของ Windows
                        string inf = Path.Combine(pd, Environment.Is64BitOperatingSystem ? "vbMmeCable64_win10.inf" : "vbMmeCable_win7.inf");
                        if (File.Exists(inf)) { string err = Driver.Install(inf, Log); if (err != null) Log("ลงไดรเวอร์เองไม่ได้: " + err); }
                        for (int i = 0; i < 20 && !CableReady(); i++) Thread.Sleep(1000);
                    }
                    // VB-CABLE ชอบตั้งตัวเองเป็นลำโพงหลัก → คืนลำโพงเดิม
                    if (oldSpeaker != null && AudioDevices.DefaultId(AudioDevices.Render) != oldSpeaker) AudioDevices.SetDefault(oldSpeaker);
                }
                Netsh("advfirewall firewall delete rule name=\"" + FwTcp + "\"");
                Netsh("advfirewall firewall delete rule name=\"" + FwUdp + "\"");
                Netsh("advfirewall firewall add rule name=\"" + FwTcp + "\" dir=in action=allow protocol=TCP localport=47821 profile=any");
                Netsh("advfirewall firewall add rule name=\"" + FwUdp + "\" dir=in action=allow protocol=UDP localport=47820 profile=any");
                // v2.9: ไม่ตั้งไมค์มือถือเป็นไมค์หลักค้างไว้แล้ว (เดิมทำให้โปรแกรมอัดเสียงได้แต่ความเงียบตอนมือถือไม่ได้ส่ง) — โปรแกรมสลับให้เองเฉพาะตอนส่งเสียง
                File.WriteAllText(AdminDone, "ติดตั้งไมค์เสมือน (VB-CABLE) + ไฟร์วอลล์ แล้ว " + DateTime.Now + "\r\n", Encoding.UTF8);
                Log("ส่วนของ Windows เสร็จ ไมค์เสมือนพร้อม=" + CableReady());
                return CableReady() ? 0 : 3;
            }
            catch (Exception ex) { Log("ผิดพลาด: " + ex); return 2; }
        }

        static void TrustPublisher(string dir, string setup)
        {
            var files = new List<string>(Directory.GetFiles(dir, "*.cat")); files.Add(setup);
            foreach (var f in files)
            {
                try
                {
                    var c = new X509Certificate2(X509Certificate.CreateFromSignedFile(f));
                    // เชื่อถือเฉพาะผู้ผลิต VB-Audio (Vincent Burel) — ไม่เพิ่มใบรับรองของคนอื่น
                    if (c.Subject.IndexOf("BUREL", StringComparison.OrdinalIgnoreCase) < 0) continue;
                    bool have = false;
                    var chk = new X509Store(StoreName.TrustedPublisher, StoreLocation.LocalMachine); chk.Open(OpenFlags.ReadOnly);
                    foreach (var x in chk.Certificates) if (x.Thumbprint == c.Thumbprint) have = true;
                    chk.Close(); if (have) continue;
                    var st = new X509Store(StoreName.TrustedPublisher, StoreLocation.LocalMachine);
                    st.Open(OpenFlags.ReadWrite); st.Add(c); st.Close();
                    Log("เชื่อถือผู้ผลิต: " + c.Subject);
                }
                catch (Exception ex) { Log("อ่านลายเซ็นไม่ได้ " + Path.GetFileName(f) + ": " + ex.Message); }
            }
        }

        static void Netsh(string a)
        {
            try { var p = Process.Start(new ProcessStartInfo("netsh", a) { UseShellExecute = false, CreateNoWindow = true }); p.WaitForExit(15000); } catch (Exception ex) { Log("netsh: " + ex.Message); }
        }

        public static int AdminUninstall()
        {
            Netsh("advfirewall firewall delete rule name=\"" + OldFwTcp + "\"");
            Netsh("advfirewall firewall delete rule name=\"" + OldFwUdp + "\"");
            Netsh("advfirewall firewall delete rule name=\"" + FwTcp + "\"");
            Netsh("advfirewall firewall delete rule name=\"" + FwUdp + "\"");
            string pd = Path.Combine(Program.Dir, "VBCABLE");
            string setup = Path.Combine(pd, Environment.Is64BitOperatingSystem ? "VBCABLE_Setup_x64.exe" : "VBCABLE_Setup.exe");
            if (File.Exists(setup)) { var p = Process.Start(new ProcessStartInfo(setup, "-u -h") { UseShellExecute = false, WorkingDirectory = pd }); p.WaitForExit(180000); }
            string inf = Path.Combine(pd, Environment.Is64BitOperatingSystem ? "vbMmeCable64_win10.inf" : "vbMmeCable_win7.inf");
            try { if (File.Exists(inf)) Driver.Remove(inf); } catch { }
            return 0;
        }

        // ติดตั้งทั้งหมด: คัดลอกโปรแกรม, ขอสิทธิ์ (ถ้าต้อง), ตั้งเปิดเอง, ทางลัด
        public static string Install()
        {
            Directory.CreateDirectory(Program.Dir);
            if (!RunningInstalled()) File.Copy(Program.Self, InstalledExe, true);
            File.WriteAllText(Path.Combine(Program.Dir, "นี่คืออะไร.txt"),
                "โฟลเดอร์ PhoneMic สำหรับใช้โทรศัพท์เป็นไมโครโฟนของคอมพิวเตอร์\r\n" +
                Program.ExeName + " คือโปรแกรม ส่วน settings.json เก็บชื่อคอมพิวเตอร์ กุญแจและรายการโทรศัพท์ โปรดเก็บไฟล์นี้เป็นความลับ ไฟล์ log_*.txt เก็บบันทึกการทำงาน\r\n" +
                "VB-CABLE เป็นไมโครโฟนเสมือนจาก vb-audio.com ที่ปรากฏใน Windows ในชื่อ CABLE Output\r\n" +
                "หากต้องการถอนการติดตั้ง ให้คลิกขวาที่ไอคอนไมโครโฟนบนแถบงานแล้วเลือกถอนการติดตั้ง\r\nดาวน์โหลดแอปสำหรับโทรศัพท์ที่ " + Program.AppPage + "\r\n", Encoding.UTF8);
            if (NeedsAdmin())
            {
                Process p;
                try { p = Process.Start(new ProcessStartInfo(InstalledExe, "/install-admin") { Verb = "runas", UseShellExecute = true }); }
                catch (System.ComponentModel.Win32Exception) { return L.T("Windows ต้องได้รับอนุญาตก่อนติดตั้ง โปรดเลือก Yes", "Select Yes when Windows requests permission to install."); }
                p.WaitForExit();
                if (p.ExitCode == 2) return L.T("ติดตั้งไม่สำเร็จ ดูรายละเอียดใน ", "Installation failed. See ") + Path.Combine(Program.Dir, "ติดตั้ง_log.txt");
                if (p.ExitCode == 3) return "REBOOT";
            }
            AutoStart = true;
            try { string id = null; var d = AudioDevices.Find(AudioDevices.Capture, AudioDevices.CableOut); if (d != null) id = d.Id; var act = BrowserMic.ActiveMics(); foreach (var n in BrowserMic.NeedFix(id, act)) BrowserMic.Fix(n.B, id, act); } catch { }
            PlaceShortcuts();
            CleanOld();
            return null;
        }

        // ลบโปรแกรมเวอร์ชันเก่าในโฟลเดอร์ (ลองซ้ำเผื่อตัวเก่ายังปิดไม่เสร็จ)
        static void CleanOld()
        {
            new Thread(() =>
            {
                for (int t = 0; t < 10; t++)
                {
                    bool left = false;
                    foreach (var f in Directory.GetFiles(Program.Dir, "PhoneMic_v*.exe"))
                        if (!string.Equals(f, InstalledExe, StringComparison.OrdinalIgnoreCase)) { try { File.Delete(f); } catch { left = true; } }
                    foreach (var f in Directory.GetFiles(Program.Dir, "*.download")) try { File.Delete(f); } catch { }
                    if (!left) return; Thread.Sleep(2000);
                }
            }) { IsBackground = true }.Start();
        }

        /// <summary>โหลดเวอร์ชันใหม่จากหน้าเว็บมาไว้ในโฟลเดอร์ แล้วคืนที่อยู่ไฟล์ (null = ไม่สำเร็จ)</summary>
        public static string Download(string ver)
        {
            string name = "PhoneMic_v" + ver + ".exe";
            string tmp = Path.Combine(Program.Dir, name + ".download"), dst = Path.Combine(Program.Dir, name);
            using (var wc = new WebClient()) wc.DownloadFile(Program.AppPage + Uri.EscapeDataString(name), tmp);
            if (new FileInfo(tmp).Length < 50000) { File.Delete(tmp); return null; }
            if (File.Exists(dst)) File.Delete(dst);
            File.Move(tmp, dst);
            return dst;
        }

        /// <summary>v2.11 กฎ Lab: ชื่อทางลัดมีเลขรุ่น เช่น "PhoneMic v2.11" — อัปเดตแล้วเปลี่ยนชื่อตัวเดิม (ไม่สร้างซ้ำ)</summary>
        public static string LnkName { get { return Program.AppName + " v" + Proto.Version + ".lnk"; } }
        static bool OurLnk(string name) { return name == Program.AppName + ".lnk" || name.StartsWith(Program.AppName + " v", StringComparison.OrdinalIgnoreCase); }
        static void PlaceShortcut(string dir, bool create)
        {
            try
            {
                if (!Directory.Exists(dir)) return;
                string want = Path.Combine(dir, LnkName); bool have = File.Exists(want);
                foreach (var f in Directory.GetFiles(dir, Program.AppName + "*.lnk"))
                {
                    string n = Path.GetFileName(f);
                    if (string.Equals(n, LnkName, StringComparison.OrdinalIgnoreCase) || !OurLnk(n)) continue;
                    if (!have) { try { File.Move(f, want); have = true; } catch { } }   // เปลี่ยนชื่อตัวเดิม
                    else try { File.Delete(f); } catch { }                              // มีตัวใหม่แล้ว = ตัวซ้ำ
                }
                if (have || create) Shortcut(want);                                      // ชี้ไปโปรแกรมรุ่นใหม่
            }
            catch { }
        }
        static string TaskbarDir { get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), @"Microsoft\Internet Explorer\Quick Launch\User Pinned\TaskBar"); } }
        /// <param name="create">ตอนติดตั้ง = สร้างถ้ายังไม่มี · ตอนเปิดโปรแกรม = แค่เปลี่ยนชื่อตัวที่มี (คนลบทางลัดเองก็ไม่สร้างกลับ)</param>
        public static void PlaceShortcuts(bool create = true)
        {
            PlaceShortcut(Environment.GetFolderPath(Environment.SpecialFolder.Programs), create);
            PlaceShortcut(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), create);
            // กล่องของโปรแกรมใน Documents\Arak Lab Tools\05 … (กฎ Lab ข้อ 9) → มีกล่องแล้ว ใส่ทางลัดชื่อมีเลขรุ่นไว้ในกล่องด้วย
            try
            {
                string lab = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments), "Arak Lab Tools");
                if (Directory.Exists(lab)) foreach (var box in Directory.GetDirectories(lab, "05 *")) PlaceShortcut(box, true);
            }
            catch { }
            // แถบงาน: ปักหมุดไว้ → ชี้ไปรุ่นใหม่ (เดิมชี้ไฟล์รุ่นเก่าที่ถูกลบ = ไอคอนเสีย) · ไม่เปลี่ยนชื่อไฟล์หมุด (Windows อาจหลุดหมุด)
            // ชื่อที่เห็นบนแถบงานตอนเปิดอยู่ = ชื่อหน้าต่าง "PhoneMic v2.11"
            try { if (Directory.Exists(TaskbarDir)) foreach (var f in Directory.GetFiles(TaskbarDir, Program.AppName + "*.lnk")) if (OurLnk(Path.GetFileName(f))) Shortcut(f); } catch { }
        }
        static void Shortcut(string lnk)
        {
            try
            {
                var t = Type.GetTypeFromProgID("WScript.Shell"); object sh = Activator.CreateInstance(t);
                object sc = t.InvokeMember("CreateShortcut", System.Reflection.BindingFlags.InvokeMethod, null, sh, new object[] { lnk });
                var st = sc.GetType();
                st.InvokeMember("TargetPath", System.Reflection.BindingFlags.SetProperty, null, sc, new object[] { InstalledExe });
                st.InvokeMember("WorkingDirectory", System.Reflection.BindingFlags.SetProperty, null, sc, new object[] { Program.Dir });
                st.InvokeMember("Description", System.Reflection.BindingFlags.SetProperty, null, sc, new object[] { "ใช้โทรศัพท์เป็นไมโครโฟนของคอมพิวเตอร์" });
                st.InvokeMember("Save", System.Reflection.BindingFlags.InvokeMethod, null, sc, null);
            }
            catch { }
        }

        public static void Uninstall()
        {
            try { var p = Process.Start(new ProcessStartInfo(Program.Self, "/uninstall-admin") { Verb = "runas", UseShellExecute = true }); p.WaitForExit(); } catch { }
            AutoStart = false;
            foreach (var dir in new[] { Environment.GetFolderPath(Environment.SpecialFolder.Programs), Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory) })
                try { foreach (var f in Directory.GetFiles(dir, Program.AppName + "*.lnk")) if (OurLnk(Path.GetFileName(f))) File.Delete(f); } catch { }
            Process.Start(new ProcessStartInfo("cmd.exe", "/c timeout /t 3 /nobreak >nul & rmdir /s /q \"" + Program.Dir + "\"") { CreateNoWindow = true, UseShellExecute = false });
        }
    }

    /// <summary>หน้าต่างหลัก (v2.0: หน้าตาใหม่แบบกะทัดรัด, สว่าง/มืด, ไทย/English)</summary>
    public class MainForm : Form
    {
        readonly Engine eng; readonly WaveOutPlayer player; readonly NotifyIcon tray; readonly EventWaitHandle showEv;
        readonly System.Windows.Forms.Timer ui = new System.Windows.Forms.Timer();
        public Engine Eng { get { return eng; } }
        Label standby; Card banner, hero, phCard, chkCard, pairCard; Label bannerText; FlatBtn bannerBtn;
        Panel ring; Label kicker, stTitle, stSub; Meter meter; Pill viaPill, netPill;
        Pick2 langBtn, themeBtn; PictureBox qr; CodeBoxes codeBox; Label codeSub, nameText, micState, brState; FlatBtn micBtn, gearBtn;
        FlowLayoutPanel phoneList; Toggle autoT; Label verLbl;
        string lastQr, lastPhones, bannerMode, note; bool reallyClose, hiddenStart; Icon icoIdle, icoOn, icoPause;
        int stState = -1;

        const int W = 946, Pad = 20, LW = 556, Top0 = 124, HBody = 470;
        static int RX { get { return Pad + LW + 12; } }
        static int RW { get { return W - Pad - RX; } }
        static string T(string th, string en) { return L.T(th, en); }

        public MainForm(bool startHidden, EventWaitHandle ev, string updatedNote)
        {
            showEv = ev; hiddenStart = startHidden; note = updatedNote;
            Theme.LoadFonts();
            Text = Program.AppName + " v" + Proto.Version; // ชื่อบนแถบงาน/Alt+Tab มีเลขรุ่น
            FormBorderStyle = FormBorderStyle.FixedSingle; MaximizeBox = false; StartPosition = FormStartPosition.CenterScreen;
            AutoScaleMode = AutoScaleMode.None; DoubleBuffered = true; KeyPreview = true;
            int ts = Math.Max(16, SystemInformation.SmallIconSize.Width); // ขนาดไอคอนมุมขวาล่างจริงของจอนี้
            icoIdle = MicGlyph.MakeIcon(Color.FromArgb(120, 125, 135), ts); icoOn = MicGlyph.MakeIcon(Color.FromArgb(22, 163, 74), ts); icoPause = MicGlyph.MakeIcon(Color.FromArgb(217, 119, 6), ts);
            Icon = MicGlyph.MakeIcon(Color.FromArgb(22, 163, 74), 32);

            eng = new Engine(Program.Dir);
            player = new WaveOutPlayer(eng.Jb);
            eng.AskApprove = name => (bool)Invoke(new Func<bool>(() => Ask(name)));
            tray = new NotifyIcon { Icon = icoIdle, Text = Program.AppName + " v" + Proto.Version, Visible = true };
            tray.MouseClick += (s, e) => { if (e.Button == MouseButtons.Left) ShowMe(); };
            tray.BalloonTipClicked += (s, e) => ShowMe();
            ApplyLook(false);
            Microsoft.Win32.SystemEvents.UserPreferenceChanged += OnSysPref;

            eng.Start(); player.Start();
            if (showEv != null) { var t = new Thread(() => { while (true) { showEv.WaitOne(); try { BeginInvoke(new Action(ShowMe)); } catch { } } }); t.IsBackground = true; t.Start(); }
            ui.Interval = 50; ui.Tick += (s, e) => Refresh2(); ui.Start();
            if (note != null) Shown += (s, e) => tray.ShowBalloonTip(4000, Program.AppName, note == "UPDATED" ? T("อัปเดตเป็น v" + Proto.Version + " แล้ว", "Updated to v" + Proto.Version) : note, ToolTipIcon.Info);
            Refresh2();
        }

        // ---------- หน้าตา: สว่าง/มืด + ภาษา ----------
        bool WantDark() { string t = eng.S.theme ?? "auto"; return t == "dark" || (t != "light" && Theme.WindowsDark()); }
        void OnSysPref(object s, Microsoft.Win32.UserPreferenceChangedEventArgs e)
        {
            if ((eng.S.theme ?? "auto") == "auto" && WantDark() != Theme.Dark) try { BeginInvoke(new Action(() => ApplyLook(true))); } catch { }
        }
        /// <summary>เปลี่ยนหน้าตา/ภาษา (ใช้ในชุดทดสอบด้วย)</summary>
        public void SetLook(string theme, string lang)
        {
            if (theme != null) eng.S.theme = theme; if (lang != null) eng.S.lang = lang; eng.Save(); ApplyLook(true);
        }
        void ApplyLook(bool rebuild)
        {
            L.En = eng.S.lang == "en";
            Theme.Apply(WantDark());
            // v2.3: หยุดวาดจอระหว่างสร้างหน้าต่างใหม่ แล้ววาดทีเดียวตอนเสร็จ → ไม่กระพริบ/ไม่เห็นหน้าต่างว่างแวบ
            bool freeze = rebuild && IsHandleCreated;
            if (freeze) SendMessage(Handle, WM_SETREDRAW, IntPtr.Zero, IntPtr.Zero);
            SuspendLayout();
            // v2.21: เปลี่ยนภาษาหรือโหมด = หน้าต่างอยู่ที่เดิม ขนาดเดิม เลื่อนค้างไว้ตรงไหนอยู่ตรงนั้น (เดิมหดแล้วขยายใหม่เมื่อจอตั้งขยายไว้ และเด้งกลับบนสุด)
            var keepScroll = new Point(-AutoScrollPosition.X, -AutoScrollPosition.Y);
            keepSize = rebuild && IsHandleCreated;
            if (keepSize) AutoScrollPosition = Point.Empty;
            if (rebuild) { var old = new List<Control>(); foreach (Control c in Controls) old.Add(c); Controls.Clear(); foreach (var c in old) c.Dispose(); }
            BackColor = Theme.Bg; ForeColor = Theme.Ink; Font = Theme.F(10f);
            Tag = null; lastQr = null; lastPhones = null; stState = -1; tick = 0;
            Build();
            using (var g = Graphics.FromHwnd(IntPtr.Zero)) dpi = g.DpiX / 96f;
            if (dpi != 1f) Scale(new SizeF(dpi, dpi));
            AutoScroll = true;
            var area = (IsHandleCreated ? Screen.FromControl(this) : Screen.PrimaryScreen).WorkingArea;
            Size = new Size(Math.Min(Width, area.Width), Math.Min(Height, area.Height));
            BuildTrayMenu();
            ResumeLayout();
            if (keepSize) { keepSize = false; if (keepScroll != Point.Empty) AutoScrollPosition = keepScroll; }
            if (IsHandleCreated) Theme.TitleBar(Handle);
            if (rebuild) Refresh2();
            if (freeze)
            {
                SendMessage(Handle, WM_SETREDRAW, (IntPtr)1, IntPtr.Zero);
                RedrawWindow(Handle, IntPtr.Zero, IntPtr.Zero, 0x0001 | 0x0004 | 0x0080 | 0x0100 | 0x0400); // INVALIDATE|ERASE|ALLCHILDREN|UPDATENOW|FRAME
            }
        }
        bool keepSize;
        protected override void SetBoundsCore(int x, int y, int width, int height, BoundsSpecified specified) { if (!keepSize) base.SetBoundsCore(x, y, width, height, specified); }
        const int WM_SETREDRAW = 0x000B;
        [System.Runtime.InteropServices.DllImport("user32.dll")] static extern IntPtr SendMessage(IntPtr h, int msg, IntPtr w, IntPtr l);
        [System.Runtime.InteropServices.DllImport("user32.dll")] static extern bool RedrawWindow(IntPtr h, IntPtr rc, IntPtr rgn, uint flags);
        protected override void OnHandleCreated(EventArgs e) { base.OnHandleCreated(e); Theme.TitleBar(Handle); }

        internal ContextMenuStrip TrayMenu { get { return tray.ContextMenuStrip; } }
        void BuildTrayMenu()
        {
            var menu = new ContextMenuStrip();
            menu.Items.Add(T("เปิดหน้าต่าง PhoneMic", "Open PhoneMic"), null, (s, e) => ShowMe());
            menu.Items.Add(T("ออกจากโปรแกรม", "Quit PhoneMic"), null, (s, e) => {
                if (Prompt(Notice.Quit)) { reallyClose = true; Close(); }
            });
            menu.Items.Add(new ToolStripSeparator());
            menu.Items.Add(T("ถอนการติดตั้ง PhoneMic", "Uninstall PhoneMic"), null, (s, e) => DoUninstall());
            MenuColors.Style(menu);
            var old = tray.ContextMenuStrip; tray.ContextMenuStrip = menu; if (old != null) old.Dispose();
        }

        protected override void SetVisibleCore(bool value)
        {
            if (hiddenStart && !IsHandleCreated) { CreateHandle(); value = false; hiddenStart = false; }
            base.SetVisibleCore(value);
        }
        // v2.6: เปิดหน้าต่างกลับให้แน่นอน — ตั้งเป็นปกติก่อนแสดง (ไม่ให้ Windows ส่ง "ย่ออยู่" มาจนโปรแกรมซ่อนตัวเองซ้ำ) + ยกเลิกตัวจับเวลาซ่อนที่ค้าง
        bool showing;
        void ShowMe()
        {
            showing = true;
            try
            {
                if (hideTimer != null) hideTimer.Stop();
                if (WindowState == FormWindowState.Minimized) WindowState = FormWindowState.Normal;
                Show(); WindowState = FormWindowState.Normal;
                if (Visible == false) Visible = true;
                Activate(); BringToFront();
                TopMost = true; TopMost = false; // ขึ้นหน้าสุดแม้ Windows กันไม่ให้โปรแกรมเบื้องหลังแย่งหน้าจอ
            }
            finally { showing = false; }
            eng.CheckUpdateSoon();
        }
        protected override void OnActivated(EventArgs e) { base.OnActivated(e); if (eng != null) eng.CheckUpdateSoon(); }
        protected override void OnKeyDown(KeyEventArgs e)
        {
            if (e.KeyCode == Keys.Escape) { HideToTray(); e.Handled = true; }
            else if (e.KeyCode == Keys.F5) { tick = 0; lastQr = null; e.Handled = true; }
            base.OnKeyDown(e);
        }

        // กด X หรือ ย่อ (_) = ย่อหน้าต่างลงไปซ่อนที่ไอคอนมุมขวาล่าง (โปรแกรมยังทำงาน) · ปิดจริงได้ที่คลิกขวาไอคอน
        bool toldHidden; System.Windows.Forms.Timer hideTimer;
        void HideToTray()
        {
            if (showing) return;
            if (WindowState != FormWindowState.Minimized) WindowState = FormWindowState.Minimized; // ให้เห็นหน้าต่างหดลง
            if (hideTimer != null) hideTimer.Stop();
            var t = new System.Windows.Forms.Timer { Interval = 300 };
            hideTimer = t;
            t.Tick += (s, e) => { t.Stop(); t.Dispose(); if (hideTimer == t) hideTimer = null; if (WindowState == FormWindowState.Minimized) Hide(); }; // ถ้าระหว่างนั้นเปิดกลับแล้ว ไม่ซ่อน
            t.Start();
            if (!toldHidden) { toldHidden = true; tray.ShowBalloonTip(4000, Program.AppName, T("PhoneMic ยังรับการเชื่อมต่ออยู่ คลิกไอคอนบนแถบงานเพื่อเปิดหน้าต่าง", "PhoneMic is still running. Click its taskbar icon to reopen it."), ToolTipIcon.Info); }
        }
        protected override void WndProc(ref Message m)
        {
            // ปุ่มย่อ (_) → หดลงไปซ่อนที่มุมขวาล่าง
            if (m.Msg == 0x0112 && ((int)m.WParam & 0xFFF0) == 0xF020 && !reallyClose) { HideToTray(); return; }
            base.WndProc(ref m);
        }
        protected override void OnResize(EventArgs e)
        {
            base.OnResize(e);
            if (WindowState == FormWindowState.Minimized && Visible && tray != null && !showing) HideToTray();
        }
        protected override void OnFormClosing(FormClosingEventArgs e)
        {
            if (!reallyClose && e.CloseReason == CloseReason.UserClosing)
            {
                e.Cancel = true; HideToTray();
                return;
            }
            try { RestoreNormalMic(); } catch { } // v2.9: ปิดโปรแกรมจริง → คืนไมค์หลักเดิม
            Microsoft.Win32.SystemEvents.UserPreferenceChanged -= OnSysPref;
            eng.Stop(); player.Stop(); tray.Visible = false; base.OnFormClosing(e);
        }

        // ---------- ชิ้นส่วนช่วยสร้าง ----------
        Label Lbl(Control parent, string t, Font f, Color c, int x, int y, int w, int h, ContentAlignment al = ContentAlignment.TopLeft)
        {
            // ภาษาไทยมีสระ/วรรณยุกต์เหนือบรรทัด → เผื่อที่บน-ล่าง และจัดกลางแนวตั้งสำหรับบรรทัดเดียว
            if (al == ContentAlignment.TopLeft) al = ContentAlignment.MiddleLeft;
            var l = parent == chkCard ? new DeviceLabel() : new Label();
            l.Text = t; l.Font = f; l.ForeColor = c; l.SetBounds(x, y, w, h);
            l.TextAlign = al; l.AutoEllipsis = true; l.UseMnemonic = false;
            var card = parent as Card; l.BackColor = card != null ? card.Fill : parent.BackColor;
            parent.Controls.Add(l); return l;
        }
        static FlatBtn Btn(Control parent, string t, BtnKind k, int x, int y, int w, int h, EventHandler click)
        {
            var b = new FlatBtn { Text = t, Kind = k, Location = new Point(x, y), Size = new Size(w, h), Font = Theme.F(10f, FontStyle.Bold) };
            var card = parent as Card; b.BackColor = card != null ? card.Fill : parent.BackColor;
            b.Click += click; parent.Controls.Add(b); return b;
        }
        static Card NewCard(Control parent, int x, int y, int w, int h)
        {
            var c = new Card { Location = new Point(x, y), Size = new Size(w, h), Radius = 12, Fill = Theme.Card, Line = Theme.Border }; c.BackColor = parent.BackColor; parent.Controls.Add(c); return c;
        }
        static Panel Line(Control parent, int x, int y, int w) { var l = new Panel { Location = new Point(x, y), Size = new Size(w, 1), BackColor = Theme.Border }; parent.Controls.Add(l); l.BringToFront(); return l; }

        float dpi = 1f;
        void Build()
        {
            // ---- หัว: โลโก้ ชื่อ รุ่น สถานะเน็ต | สว่าง/มืด เช็กอัปเดต ตั้งค่า ----
            var logo = new Panel { Location = new Point(Pad, 14), Size = new Size(30, 30), BackColor = Theme.Bg };
            logo.Paint += (s, e) => MicGlyph.Draw(e.Graphics, new RectangleF(0, 0, 29, 29), Color.FromArgb(22, 163, 74));
            Controls.Add(logo);
            var title = Lbl(this, "PhoneMic", Theme.F(13f, FontStyle.Bold), Theme.Ink, Pad + 38, 14, 100, 34);
            title.AutoSize = false; title.AutoEllipsis = false;
            verLbl = Lbl(this, "v" + Proto.Version, Theme.F(9f), Theme.Faint, title.Right + 2, 18, 54, 26);
            netPill = new Pill { BackColor = Theme.Bg, Width = 164, Height = 28, Font = Theme.F(9f, FontStyle.Bold), Location = new Point(verLbl.Right + 6, 15) }; Controls.Add(netPill);
            gearBtn = Btn(this, "", BtnKind.Ghost, W - Pad - 30, 14, 30, 30, (s, e) => ShowSettingsMenu());
            gearBtn.Glyph = "gear"; gearBtn.Name = "gearBtn";
            updBtn = Btn(this, "", BtnKind.Ghost, W - Pad - 66, 14, 30, 30, (s, e) => CheckUpdateClick());
            updBtn.Glyph = "refresh"; updBtn.Name = "updBtn";
            // v2.21: แบบเดียวกับ FreeTurn — สองช่องเท่ากัน เห็นทั้งสองตัวเลือก ขนาดคงที่ กดแล้วไม่มีอะไรขยับ
            themeBtn = new Pick2 { Name = "themeBtn", Items = new[] { "@sun", "@moon" }, Sel = Theme.Dark ? 1 : 0, BackColor = Theme.Bg, Size = new Size(72, 30), Location = new Point(W - Pad - 66 - 6 - 72, 14) };
            themeBtn.Picked += i => BeginInvoke((Action)(() => SetLook(i == 1 ? "dark" : "light", null))); Controls.Add(themeBtn);
            langBtn = new Pick2 { Name = "langBtn", Items = new[] { "ไทย", "English" }, Sel = L.En ? 1 : 0, BackColor = Theme.Bg, Size = new Size(140, 30), Location = new Point(themeBtn.Left - 8 - 140, 14) };
            langBtn.Picked += i => BeginInvoke((Action)(() => SetLook(null, i == 1 ? "en" : "th"))); Controls.Add(langBtn);
            var tip = new ToolTip();
            tip.SetToolTip(langBtn, T("ภาษา", "Language"));
            tip.SetToolTip(updBtn, T("ตรวจสอบการอัปเดต", "Check for updates")); tip.SetToolTip(gearBtn, T("การตั้งค่า", "Settings"));
            tip.SetToolTip(themeBtn, T("โหมดสว่างหรือโหมดมืด", "Light or dark mode"));
            updMsg = Lbl(this, "", Theme.F(9f, FontStyle.Bold), Theme.GreenDark, 390, 14, langBtn.Left - 10 - 390, 30, ContentAlignment.MiddleRight);

            // ---- แถบแจ้ง (ติดตั้ง/อัปเดต) ----
            standby = Lbl(this, T("ภาพรวมการเชื่อมต่อ", "Connection overview"), Theme.F(13f, FontStyle.Bold),
                Theme.Ink, Pad, 58, W - Pad * 2, 54, ContentAlignment.MiddleLeft);
            banner = NewCard(this, Pad, 58, W - Pad * 2, 54); banner.Fill = Theme.AmberSoft; banner.Line = Color.Empty; banner.Visible = false;
            bannerText = Lbl(banner, "", Theme.F(10f, FontStyle.Bold), Theme.Amber, 16, 3, W - Pad * 2 - 208, 48, ContentAlignment.MiddleLeft);
            bannerBtn = Btn(banner, T("ติดตั้ง", "Install now"), BtnKind.Primary, W - Pad * 2 - 174, 8, 160, 38, (s, e) => BannerClick());

            // ---- ซ้าย: การ์ดสถานะสีเขียวเข้ม ----
            hero = NewCard(this, Pad, Top0, LW, 150); hero.Fill = Theme.Hero; hero.Line = Color.Empty; hero.Radius = 14;
            ring = new Panel { Location = new Point(16, 16), Size = new Size(44, 44), BackColor = Theme.Hero };
            ring.Paint += (s, e) => PaintRing(e.Graphics);
            hero.Controls.Add(ring);
            kicker = Lbl(hero, "", Theme.F(9f, FontStyle.Bold), Theme.Live, 72, 8, LW - 260, 26);
            stTitle = Lbl(hero, "", Theme.F(13f, FontStyle.Bold), Color.White, 72, 36, LW - 88, 31);
            stSub = Lbl(hero, "", Theme.F(9f), Color.FromArgb(190, 215, 215), 72, 68, LW - 88, 42);
            viaPill = new Pill { BackColor = Theme.Hero, Location = new Point(LW - 168, 8), Height = 26, Width = 152, Font = Theme.F(9f, FontStyle.Bold) }; hero.Controls.Add(viaPill); viaPill.BringToFront();
            meter = new Meter { Location = new Point(16, 112), Size = new Size(LW - 32, 28), BackColor = Theme.Hero };
            hero.Controls.Add(meter);

            // ---- ซ้าย: มือถือของคุณ ----
            phCard = NewCard(this, Pad, Top0 + 162, LW, 148);
            Lbl(phCard, T("โทรศัพท์ของคุณ", "Your phones"), Theme.F(9f, FontStyle.Bold), Theme.Soft, 16, 8, 300, 26);
            phoneList = new FlowLayoutPanel { Location = new Point(8, 36), Size = new Size(LW - 16, 104), AutoScroll = true, FlowDirection = FlowDirection.TopDown, WrapContents = false, BackColor = Theme.Card };
            phCard.Controls.Add(phoneList);

            // ---- ซ้าย: เช็กไมค์ 3 อย่าง ----
            chkCard = NewCard(this, Pad, Top0 + 322, LW, 148);
            Lbl(chkCard, T("ไมโครโฟนหลัก", "Default microphone"), Theme.F(10f), Theme.Soft, 16, 4, 160, 40);
            micState = Lbl(chkCard, "", Theme.F(10f, FontStyle.Bold), Theme.GreenDark, 182, 2, LW - 282, 44, ContentAlignment.MiddleRight);
            tip.SetToolTip(micState, T("Windows ใช้โทรศัพท์เป็นไมโครโฟนหลักขณะส่งเสียง และเปลี่ยนกลับโดยอัตโนมัติเมื่อหยุดส่งเสียง", "Windows uses the phone as the default microphone while it sends audio and restores your usual microphone afterwards."));
            micBtn = Btn(chkCard, T("เปลี่ยน", "Change"), BtnKind.Link, LW - 16 - 76, 6, 76, 36, (s, e) => PickNormalMic());
            tip.SetToolTip(micBtn, T("เลือกไมโครโฟนสำหรับใช้เมื่อโทรศัพท์ไม่ได้ส่งเสียง", "Choose the microphone to use when the phone is idle."));
            Lbl(chkCard, "Chrome / Edge", Theme.F(10f), Theme.Soft, 16, 54, 160, 40);
            brState = Lbl(chkCard, "", Theme.F(10f, FontStyle.Bold), Theme.GreenDark, 182, 52, LW - 282, 44, ContentAlignment.MiddleRight);
            brBtn = Btn(chkCard, T("แก้ไข", "Fix"), BtnKind.Link, LW - 16 - 76, 56, 76, 36, (s, e) => FixBrowsers());
            Lbl(chkCard, T("เปิด PhoneMic เมื่อเริ่ม Windows", "Start with Windows"), Theme.F(10f), Theme.Soft, 16, 102, 320, 40);
            autoT = new Toggle { Location = new Point(LW - 16 - 36, 112), Size = new Size(36, 20), BackColor = Theme.Card };
            autoT.Changed += (s, e) => { try { Installer.AutoStart = autoT.Checked; autoOn = autoT.Checked; } catch { } };
            chkCard.Controls.Add(autoT);
            Line(chkCard, 16, 48, LW - 32); Line(chkCard, 16, 98, LW - 32);

            // ---- ขวา: เพิ่มมือถือเครื่องใหม่ ----
            pairCard = NewCard(this, RX, Top0, RW, HBody);
            Lbl(pairCard, T("เพิ่มโทรศัพท์", "Add a new phone"), Theme.F(10f, FontStyle.Bold), Theme.Ink, 16, 12, RW - 32, 30);
            Lbl(pairCard, T("เปิด PhoneMic บนโทรศัพท์แล้วเลือกสแกนรหัส QR", "On your phone, tap Scan the QR code."), Theme.F(9f), Theme.Soft, 16, 44, RW - 32, 26);
            qr = new PictureBox { Size = new Size(196, 196), Location = new Point((RW - 196) / 2, 74), SizeMode = PictureBoxSizeMode.Zoom, BackColor = Color.White, Cursor = Cursors.Hand };
            qr.Click += (s, e) => ZoomQr(); tip.SetToolTip(qr, T("คลิกเพื่อขยายเต็มจอ", "Click to show full screen"));
            pairCard.Controls.Add(qr);
            Lbl(pairCard, T("คลิกเพื่อขยายรหัส QR", "Click to enlarge the QR code"), Theme.F(9f), Theme.Faint, 16, 274, RW - 32, 24, ContentAlignment.MiddleCenter);
            Lbl(pairCard, T("หรือป้อนรหัสนี้บนโทรศัพท์", "Or type this code in the app"), Theme.F(9f), Theme.Soft, 16, 304, RW - 32, 26);
            codeBox = new CodeBoxes { Location = new Point(16, 334), Size = new Size(RW - 32, 44), BackColor = Theme.Card, Font = Theme.F(13f, FontStyle.Bold) }; pairCard.Controls.Add(codeBox);
            codeSub = Lbl(pairCard, "", Theme.F(9f), Theme.Faint, 16, 380, RW - 128, 40);
            Btn(pairCard, T("รหัสใหม่", "New code"), BtnKind.Link, RW - 16 - 96, 382, 96, 36, (s, e) => { eng.Code = null; eng.NewCode(); });
            Line(pairCard, 16, 421, RW - 32);
            nameText = Lbl(pairCard, "", Theme.F(10f), Theme.Ink, 16, 423, RW - 128, 44);
            Btn(pairCard, T("เปลี่ยนชื่อ", "Rename"), BtnKind.Link, RW - 16 - 96, 426, 96, 36, (s, e) => Rename());
            tip.SetToolTip(nameText, T("หากใช้ Wi-Fi เดียวกันหรือสาย USB ให้แตะชื่อคอมพิวเตอร์ในแอป", "On the same Wi-Fi network or connected by USB, tap this computer in the app."));

            // ---- ล่าง ----
            int fy = Top0 + HBody + 10;
            Lbl(this, T("เมื่อปิดหน้าต่าง PhoneMic จะยังทำงานอยู่ หากต้องการออกจากโปรแกรม ให้คลิกขวาที่ไอคอนบนแถบงาน", "Closing this window keeps PhoneMic running. To quit, right-click the taskbar icon."), Theme.F(9f), Theme.Faint, Pad, fy, W - Pad * 2 - 190, 34);
            Btn(this, T("ดาวน์โหลดแอปโทรศัพท์", "Get the phone app"), BtnKind.Link, W - Pad - 180, fy, 180, 34, (s, e) => { try { Process.Start(Program.AppPage); } catch { } });
            ClientSize = new Size(W, fy + 34 + 12);
        }

        void PaintRing(Graphics g)
        {
            Theme.Smooth(g);
            Color c = stState == 1 ? Theme.Live : stState == 2 ? Theme.Pause : Theme.Idle;
            using (var pen = new Pen(c, 2f)) g.DrawEllipse(pen, 1, 1, 41, 41);
            // ไมค์
            using (var b = new SolidBrush(c)) using (var p = Theme.Round(new RectangleF(18.5f, 10, 7, 13), 3.5f)) g.FillPath(b, p);
            using (var pen = new Pen(c, 2f) { StartCap = LineCap.Round, EndCap = LineCap.Round })
            { g.DrawArc(pen, 14, 13, 16, 15, 0, 180); g.DrawLine(pen, 22, 28, 22, 32); }
        }

        void ShowSettingsMenu()
        {
            var m = SettingsMenu();
            m.Show(gearBtn, new Point(gearBtn.Width - m.PreferredSize.Width, gearBtn.Height + 4));
        }

        internal ContextMenuStrip SettingsMenu()
        {
            var m = new ContextMenuStrip();
            var look = new ToolStripMenuItem(T("รูปแบบ", "Appearance"));
            foreach (var o in new[] { new[] { "auto", T("ตาม Windows", "Same as Windows") }, new[] { "light", T("สว่าง", "Light") }, new[] { "dark", T("มืด", "Dark") } })
            { string k = o[0]; var it = new ToolStripMenuItem(o[1], null, (s, e) => SetLook(k, null)) { Checked = (eng.S.theme ?? "auto") == k }; look.DropDownItems.Add(it); }
            var lang = new ToolStripMenuItem(T("ภาษา", "Language"));
            foreach (var o in new[] { new[] { "th", "ไทย" }, new[] { "en", "English" } })
            { string k = o[0]; var it = new ToolStripMenuItem(o[1], null, (s, e) => SetLook(null, k)) { Checked = (eng.S.lang ?? "th") == k }; lang.DropDownItems.Add(it); }
            m.Items.Add(look); m.Items.Add(lang);
            m.Items.Add(new ToolStripSeparator());
            m.Items.Add(T("ประวัติเวอร์ชัน", "Version history"), null, (s, e) => ShowChangelog());
            m.Items.Add(T("แอปสำหรับโทรศัพท์และวิธีใช้งาน", "Phone app and help"), null, (s, e) => { try { Process.Start(Program.AppPage); } catch { } });
            m.Items.Add(new ToolStripSeparator());
            m.Items.Add(T("ถอนการติดตั้ง PhoneMic", "Uninstall PhoneMic"), null, (s, e) => DoUninstall());
            MenuColors.Style(m);
            return m;
        }

        internal void ShowChangelog()
        {
            string txt = "";
            try { using (var st = System.Reflection.Assembly.GetExecutingAssembly().GetManifestResourceStream("Changelog")) if (st != null) using (var r = new StreamReader(st, Encoding.UTF8)) txt = r.ReadToEnd(); } catch { }
            if (txt == "") txt = Program.AppPage;
            bool thai = T("ไทย", "en") == "ไทย";   // ประวัติมีทั้งไทยและอังกฤษ โชว์เฉพาะภาษาที่เลือก
            txt = string.Join("\r\n", Array.FindAll(txt.Replace("\r\n", "\n").Split('\n'), l => !l.StartsWith("- ") || System.Text.RegularExpressions.Regex.IsMatch(l, "[\u0E00-\u0E7F]") == thai)).Replace("**", "");
            using (var f = new Form { Text = T("ประวัติ PhoneMic v", "PhoneMic version history v") + Proto.Version, StartPosition = FormStartPosition.CenterParent, ClientSize = new Size(640, 480), BackColor = Theme.Card, Font = Theme.F(10f), MinimizeBox = false, ShowIcon = false, KeyPreview = true })
            {
                var tb = new TextBox { Multiline = true, ReadOnly = true, ScrollBars = ScrollBars.Vertical, Dock = DockStyle.Fill, Text = txt, BorderStyle = BorderStyle.None, BackColor = Theme.Card, ForeColor = Theme.Ink, Font = Theme.F(10f) };
                f.ClientSize = new Size(Math.Min(640, Screen.FromControl(this).WorkingArea.Width - 32), Math.Min(480, Screen.FromControl(this).WorkingArea.Height - 64));
                var pad = new Panel { Dock = DockStyle.Fill, Padding = new Padding(16), BackColor = Theme.Card }; pad.Controls.Add(tb);
                f.Controls.Add(pad); f.KeyDown += (s, e) => { if (e.KeyCode == Keys.Escape) f.Close(); };
                f.HandleCreated += (s, e) => Theme.TitleBar(f.Handle);
                tb.Select(0, 0); f.ShowDialog(this);
            }
        }

        FlatBtn updBtn; Label updMsg; DateTime updMsgUntil;
        void CheckUpdateClick()
        {
            updBtn.Enabled = false; updMsg.ForeColor = Theme.Soft; updMsg.Text = T("กำลังตรวจสอบ", "Checking");
            string v = null; var th = new Thread(() => { v = eng.CheckNow(); }); th.Start();
            while (th.IsAlive) { Application.DoEvents(); Thread.Sleep(30); }
            updBtn.Enabled = true;
            if (v == null) { updMsg.ForeColor = Theme.Amber; updMsg.Text = T("ตรวจสอบอินเทอร์เน็ต", "Check your internet connection"); }
            else if (Proto.Newer(v, Proto.Version)) { updMsg.ForeColor = Theme.GreenDark; updMsg.Text = T("พร้อมอัปเดตเป็น v" + v, "Update to v" + v + " available"); }
            else { updMsg.ForeColor = Theme.GreenDark; updMsg.Text = T("ใช้เวอร์ชันล่าสุดแล้ว (v" + Proto.Version + ")", "✓ You have the latest version (v" + Proto.Version + ")"); }
            updMsgUntil = DateTime.Now.AddSeconds(8); tick = 0;
        }
        int tick; bool cable, installed, isDefault, autoOn, brPending; string brNeed = "";
        FlatBtn brBtn;

        string brLastDesc;
        static string CableId() { try { var d = AudioDevices.Find(AudioDevices.Capture, AudioDevices.CableOut); return d == null ? null : d.Id; } catch { return null; } }

        void FixBrowsers()
        {
            string id = CableId(); var act = BrowserMic.ActiveMics();
            var still = new List<string>(); int fixedN = 0;
            foreach (var n in BrowserMic.NeedFix(id, act)) { int r = BrowserMic.Fix(n.B, id, act); if (r < 0) still.Add(n.B.Name); else fixedN += r; }
            if (still.Count > 0)
            {
                brPending = true;
                string names = string.Join(T(" และ ", " and "), still.ToArray()), w = string.Join("/", still.ToArray());
                Prompt(Notice.Browsers, names, w);
            }
            else if (fixedN > 0) tray.ShowBalloonTip(4000, Program.AppName, T("Chrome และ Edge จะใช้ไมโครโฟนของโทรศัพท์เมื่อเปิดอีกครั้ง", "Chrome and Edge will use the phone microphone when reopened."), ToolTipIcon.Info);
            tick = 0;
        }
        void CheckBrowsers()
        {
            string id = CableId(); var act = BrowserMic.ActiveMics();
            var need = BrowserMic.NeedFix(id, act);
            if (brPending)
            {
                if (need.Count == 0) brPending = false; // ไม่ต้องแก้แล้ว
                else
                {
                    bool any = false; int fixedN = 0;
                    foreach (var n in need) { int r = BrowserMic.Fix(n.B, id, act); if (r < 0) any = true; else fixedN += r; }
                    if (!any) { brPending = false; if (fixedN > 0) tray.ShowBalloonTip(4000, Program.AppName, T("Chrome และ Edge จะใช้ไมโครโฟนของโทรศัพท์เมื่อเปิดอีกครั้ง", "Chrome and Edge will use the phone microphone when reopened."), ToolTipIcon.Info); need = BrowserMic.NeedFix(id, act); }
                }
            }
            var names = new List<string>(); string mic = null;
            foreach (var n in need) { names.Add(n.B.Name); if (mic == null) mic = n.Mic; }
            brNeed = string.Join(" + ", names.ToArray()); brMic = mic;
            try { string desc = BrowserMic.Describe(id); if (desc != brLastDesc) { brLastDesc = desc; eng.Log("เบราว์เซอร์: " + desc); } } catch { }
        }
        string brMic;

        static void SetText(Label l, string t, Color c) { if (l.Text != t) l.Text = t; if (l.ForeColor != c) l.ForeColor = c; }

        public static int QuietSeconds = 60;
        Session quietPhone;
        DateTime quietSince;
        readonly DateTime startedAt = DateTime.UtcNow;
        bool? defaultAtStartup;
        internal static bool HoldDefault(bool updated, bool wasDefault, double seconds)
        {
            return updated && wasDefault && seconds < 20;
        }
        internal static bool CanUpdate(bool sending, double quiet, double sinceSpeech)
        {
            return sinceSpeech >= 10 && (!sending || quiet >= QuietSeconds);
        }

        bool UpdateReady()
        {
            var phone = eng.Active;
            bool sending = phone != null && !phone.Muted && !phone.Paused;
            DateTime now = DateTime.UtcNow;
            if (!sending || quietPhone != phone || eng.Level >= 0.12f) quietSince = now;
            quietPhone = sending ? phone : null;
            double sinceSpeech = (now - new DateTime(eng.LastSpeechTicks)).TotalSeconds;
            return CanUpdate(sending, Math.Min(sinceSpeech, (now - quietSince).TotalSeconds), sinceSpeech);
        }

        void Refresh2()
        {
            // ของที่เช็กช้า (อุปกรณ์เสียง/ไฟล์/รีจิสทรี) ทำวินาทีละครั้ง
            if (tick++ % 20 == 0)
            {
                cable = player.DeviceOk || Installer.CableReady();
                installed = TestNoRealUpdate || Installer.IsInstalled();
                try { isDefault = cable && AudioDevices.CableIsDefaultMic(); } catch { isDefault = false; }
                try { autoOn = installed && Installer.AutoStart; } catch { autoOn = false; }
            }
            if (cable && !defaultAtStartup.HasValue) defaultAtStartup = isDefault;
            if (tick % 10 == 5) GuardSpeaker();
            if (tick % 60 == 1) { try { CheckBrowsers(); } catch { } }
            bool ready = UpdateReady();
            string upd = eng.LatestVersion;
            if (!installed)
            {
                bannerMode = "install";
                SetText(bannerText, !cable ? T("ติดตั้งไมโครโฟนเสมือนบนคอมพิวเตอร์เครื่องนี้ เลือก Yes เมื่อ Windows ขออนุญาต", "Install the virtual microphone. Select Yes when Windows asks for permission.")
                                           : T("ตั้งค่าการเชื่อมต่อโทรศัพท์และเปิดโปรแกรมเมื่อเริ่ม Windows เลือก Yes เมื่อ Windows ขออนุญาต", "Allow phone connections and start PhoneMic with Windows. Select Yes when prompted."), Theme.Amber);
                if (bannerBtn.Enabled) bannerBtn.Text = T("ติดตั้ง", "Install now");
                banner.Fill = Theme.AmberSoft;
            }
            else if (Proto.Newer(upd, Proto.Version))
            {
                bannerMode = "update";
                SetText(bannerText, T("มีเวอร์ชันใหม่ v" + upd + " (เวอร์ชันปัจจุบัน v" + Proto.Version + ")", "New version v" + upd + " (you have v" + Proto.Version + ")"), Theme.GreenDark);
                if (bannerBtn.Enabled) bannerBtn.Text = T("อัปเดต", "Update now");
                banner.Fill = Theme.GreenSoft;
            }
            else bannerMode = null;
            // Recheck after downloading in case speech has resumed.
            if (bannerMode == "update")
            {
                if (!ready) SetText(bannerText, T("PhoneMic จะอัปเดตเป็น v" + upd + " เมื่อไม่มีเสียงพูด", "PhoneMic will install v" + upd + " after a quiet period."), Theme.GreenDark);
                else if (autoUpdTried != upd && bannerBtn.Enabled && tick > 20) { autoUpdTried = upd; DoUpdate(true); }
            }
            bannerText.BackColor = banner.Fill; bannerBtn.BackColor = banner.Fill; bannerBtn.Accent = bannerMode == "update" ? Theme.Green : Theme.Amber;
            banner.Visible = bannerMode != null;
            standby.Visible = bannerMode == null;

            if (updBtn.Enabled && updMsg.Text != "" && DateTime.Now > updMsgUntil) updMsg.Text = "";
            // หัว: สถานะเน็ต
            if (eng.RelayOk) netPill.Set(T("ออนไลน์", "Online"), Theme.GreenSoft, Theme.GreenDark, Theme.Green);
            else netPill.Set(T("เฉพาะ Wi-Fi และ USB", "Wi-Fi and USB only"), Theme.AmberSoft, Theme.Amber, Color.FromArgb(245, 158, 11));

            // สถานะ
            var a = eng.Active;
            int state = a == null ? 0 : (a.Muted || a.Paused) ? 2 : 1;
            if (state != stState) { stState = state; ring.Invalidate(); }
            Color rc = state == 1 ? Theme.Live : state == 2 ? Theme.Pause : Theme.Idle;
            if (a != null)
            {
                string via = a.Via == "usb" ? T("สาย USB", "USB cable") : a.Via == "hotspot" ? T("ฮอตสปอตโทรศัพท์", "Phone hotspot") : (a.Via == "net" || !a.Link.Local) ? T("อินเทอร์เน็ต", "Internet") : "Wi-Fi";
                SetText(kicker, a.Paused ? T("พักการส่งเสียง", "Paused") : a.Muted ? T("ปิดเสียงชั่วคราว", "Muted") : T("กำลังรับเสียง", "Receiving"), rc);
                SetText(stTitle, a.Paused ? T("แอปอื่นกำลังใช้ไมโครโฟน", "Another app is using the microphone") : a.Muted ? T("โทรศัพท์ปิดเสียงอยู่", "The phone is muted") : a.PhoneName, Color.White);
                SetText(stSub, !cable ? T("เลือก “ติดตั้ง” เพื่อให้คอมพิวเตอร์รับเสียงผ่านไมโครโฟนเสมือน", "Click Install now to receive audio through the virtual microphone.")
                    : a.Paused ? T(a.PhoneName + " จะส่งเสียงอีกครั้งเมื่อแอปอื่นหยุดใช้ไมโครโฟน", a.PhoneName + " will resume when the microphone is available.")
                    : a.Muted ? a.PhoneName : T("แอปที่ใช้ไมโครโฟนหลักของ Windows จะรับเสียงจากโทรศัพท์", "Apps using the Windows default microphone receive audio from your phone."), Color.FromArgb(190, 215, 215));
                viaPill.Set(via, Color.FromArgb(40, 70, 75), Color.FromArgb(220, 235, 235), Color.Empty);
                viaPill.Visible = true;
                tray.Icon = state == 1 ? icoOn : icoPause; tray.Text = Trunc("PhoneMic v" + Proto.Version + ": " + a.PhoneName, 60);
            }
            else
            {
                SetText(kicker, T("พร้อมใช้งาน", "Ready"), rc);
                SetText(stTitle, T("รอโทรศัพท์", "Waiting for a phone"), Color.White);
                SetText(stSub, T("เปิด PhoneMic บนโทรศัพท์แล้วแตะปุ่มไมโครโฟน", "Open PhoneMic on your phone and tap the microphone."), Color.FromArgb(190, 215, 215));
                viaPill.Visible = false;
                tray.Icon = icoIdle; tray.Text = "PhoneMic v" + Proto.Version + ": " + T("รอโทรศัพท์", "waiting for a phone");
            }
            meter.Bar = rc; meter.Active = state == 1;
            meter.Push(state == 1 ? eng.Level : 0);

            // QR + รหัส
            string q = eng.QrText();
            if (q != lastQr) { lastQr = q; var old = qr.Image; qr.Image = QrBitmap(q, 8); if (old != null) old.Dispose(); }
            string c = eng.Code;
            codeBox.Code = c ?? "";
            if (c != null) { var left = eng.CodeExpiry - DateTime.Now; if (left.TotalSeconds < 0) left = TimeSpan.Zero; codeSub.Text = T("รหัสจะเปลี่ยนใน ", "Changes in ") + (int)left.TotalMinutes + ":" + left.Seconds.ToString("00"); }
            else codeSub.Text = eng.CodeError != null ? T("ต้องใช้อินเทอร์เน็ตเพื่อขอรหัส", "Internet required for codes") : T("กำลังขอรหัส", "Getting a code");
            nameText.Text = T("คอมพิวเตอร์  ", "PC name  ") + eng.S.name;

            string ps = Json.Serialize(eng.S.phones) + (a == null ? "" : a.PhoneId + a.Paused + a.Muted);
            if (ps != lastPhones) { lastPhones = ps; FillPhones(); }

            // v2.9: ไมค์หลักสลับเอง — ส่งเสียงอยู่ = ไมค์มือถือ, ไม่ได้ส่ง = ไมค์ปกติของคอม
            bool sending = a != null && !a.Muted && !a.Paused;
            AutoMic(sending);
            if (!cable) SetText(micState, T("ยังไม่มีไมโครโฟนเสมือน", "No virtual mic yet"), Theme.Faint);
            else if (eng.S.normalMic == "cable") SetText(micState, T("ใช้โทรศัพท์เสมอ", "Always use the phone mic"), Theme.Soft);
            else if (isDefault && !sending && noOtherMic) SetText(micState, T("โทรศัพท์เป็นไมโครโฟนเพียงตัวเดียว", "Phone mic only"), Theme.GreenDark);
            else if (isDefault) SetText(micState, sending ? T("ไมโครโฟนของโทรศัพท์", "✓ Phone mic (while sending)") : T("กำลังคืนค่าไมโครโฟนหลัก", "Restoring default microphone"), Theme.GreenDark);
            else
            {
                var prefix = T("ไมโครโฟนปกติ ", "Normally: ");
                var name = prefix + normalName;
                if (TextRenderer.MeasureText(name, micState.Font).Width > micState.Width) name = prefix + ShortMic(normalName);
                SetText(micState, name, Theme.Soft);
            }
            micBtn.Visible = cable;
            if (brPending) SetText(brState, T("ปิด " + (brNeed == "" ? "เบราว์เซอร์" : brNeed) + " เพื่อแก้ไขการตั้งค่า", "Close " + (brNeed == "" ? "the browser" : brNeed) + " to apply the change"), Theme.Amber);
            else if (brNeed == "") SetText(brState, T("ไมโครโฟนของโทรศัพท์", "✓ Phone mic"), Theme.GreenDark);
            else SetText(brState, brNeed + T(" ใช้ ", " uses ") + ShortMic(brMic), Theme.Amber);
            brBtn.Visible = brNeed != "" && !brPending;
            autoT.Enabled = installed; if (installed && tick % 20 == 1) autoT.Checked = autoOn;
        }
        // ---------- v2.17 กันเสียงวิดีโอ/เพลงของคอมไหลเข้าไมค์ (เช็กทุกครึ่งวินาที) ----------
        SpeakerGuard guard; bool toldGuard, toldLeak;
        void GuardSpeaker()
        {
            if (!cable) return;
            try
            {
                if (guard == null) guard = new SpeakerGuard { Speaker = eng.S.speaker ?? "", Parked = eng.S.parked ?? "" };
                string cur = AudioDevices.DefaultId(AudioDevices.Render); if (cur == null) return;
                if (cur == guard.Speaker && guard.Parked == "") return;   // ปกติ: ใช้ลำโพงเดิมอยู่ ไม่ต้องไล่ดูทั้งรายการ
                var all = AudioDevices.List(AudioDevices.Render); string to = guard.Step(all, cur);
                if (to != null)
                {
                    bool leak = false; string from = "", name = ""; foreach (var d in all) { if (d.Id == cur) { from = d.Name; leak = AudioDevices.IsCable(d); } if (d.Id == to) name = d.Name; }
                    bool ok = AudioDevices.SetDefault(to); eng.Log("ลำโพงหลัก: " + from + " → " + name + (ok ? "" : " (ไม่สำเร็จ)"));
                    if (ok && leak && !toldGuard) { toldGuard = true; tray.ShowBalloonTip(5000, Program.AppName, T("PhoneMic ป้องกันเสียงจากคอมพิวเตอร์เข้าสู่ไมโครโฟนชั่วคราว และจะคืนค่าเมื่อเปิดลำโพง", "PhoneMic is blocking computer audio from the mic until the speaker is on."), ToolTipIcon.Info); }
                }
                if (guard.Leaking && !toldLeak) { toldLeak = true; eng.Log("ลำโพงหลัก: ไม่มีลำโพงตัวอื่น เสียงคอมจะเข้าไมค์"); tray.ShowBalloonTip(5000, Program.AppName, T("ไม่พบลำโพงอื่น เสียงจากคอมพิวเตอร์อาจเข้าสู่ไมโครโฟน โปรดหยุดเล่นสื่อหรือเชื่อมต่อลำโพงก่อนพูด", "No other speaker is available. Pause media or connect a speaker to keep computer audio out of the microphone."), ToolTipIcon.Warning); }
                if (!guard.Leaking) toldLeak = false;
                if ((eng.S.speaker ?? "") != guard.Speaker || (eng.S.parked ?? "") != guard.Parked) { eng.S.speaker = guard.Speaker; eng.S.parked = guard.Parked; eng.Save(); }
            }
            catch { }
        }
        // ---------- v2.9 สลับไมค์หลักเอง ----------
        DateTime notSendingSince = DateTime.MinValue; bool micWantCable; int lastMicApply = -100; string normalName = ""; bool noOtherMic;
        void AutoMic(bool sending)
        {
            if (!cable) return;
            bool want;
            if (eng.S.normalMic == "cable") want = true;
            else if (sending) { notSendingSince = DateTime.MinValue; want = true; }
            else
            {
                if (notSendingSince == DateTime.MinValue) notSendingSince = DateTime.Now;
                // สายหลุดแป๊บเดียว (ต่อใหม่ไม่กี่วิ) ไม่ต้องสลับไปมา → รอ 5 วิ ก่อนคืนไมค์ปกติ
                want = HoldDefault(note == "UPDATED", defaultAtStartup == true, (DateTime.UtcNow - startedAt).TotalSeconds) || (micWantCable && (DateTime.Now - notSendingSince).TotalSeconds < 5);
            }
            bool changed = want != micWantCable; micWantCable = want;
            if (!changed && tick - lastMicApply < 10) return; // เช็กซ้ำทุก ~3 วิ เผื่อ Windows/คนเปลี่ยนเอง
            lastMicApply = tick;
            try
            {
                var cab = AudioDevices.Find(AudioDevices.Capture, AudioDevices.CableOut); if (cab == null) return;
                string cur = AudioDevices.DefaultId(AudioDevices.Capture);
                var norm = AudioDevices.NormalMic(eng.S.normalMic);
                normalName = norm == null ? L.T("ไม่มีไมโครโฟนอื่น", "no other mic") : norm.Name;
                if (want) { if (cur != cab.Id) { AudioDevices.SetDefault(cab.Id); isDefault = true; } }
                else
                {
                    // ไม่ได้ส่ง: คนเลือกไมค์ตัวอื่นเองใน Windows → จำเป็นไมค์ปกติตัวใหม่
                    if (cur != null && cur != cab.Id && norm != null && cur != norm.Id && eng.S.normalMic != cur) { eng.S.normalMic = cur; eng.Save(); norm = AudioDevices.NormalMic(cur); if (norm != null) normalName = norm.Name; }
                    if (cur == cab.Id && norm != null) AudioDevices.SetDefault(norm.Id);
                    isDefault = norm == null && cur == cab.Id; // คอมไม่มีไมค์ตัวอื่น → ใช้ไมค์มือถือต่อไป
                    noOtherMic = norm == null;
                }
            }
            catch { }
        }
        void RestoreNormalMic()
        {
            if (eng.S.normalMic == "cable") return;
            var cab = AudioDevices.Find(AudioDevices.Capture, AudioDevices.CableOut); var norm = AudioDevices.NormalMic(eng.S.normalMic);
            if (cab != null && norm != null && AudioDevices.DefaultId(AudioDevices.Capture) == cab.Id) AudioDevices.SetDefault(norm.Id);
        }
        void PickNormalMic()
        {
            MicrophoneMenu().Show(micBtn, new Point(0, micBtn.Height));
        }

        internal ContextMenuStrip MicrophoneMenu()
        {
            var m = new ContextMenuStrip();
            var head = new ToolStripMenuItem(T("เมื่อโทรศัพท์ไม่ได้ส่งเสียง", "When the phone is idle")) { Enabled = false }; m.Items.Add(head);
            var cur = AudioDevices.NormalMic(eng.S.normalMic);
            foreach (var d in AudioDevices.List(AudioDevices.Capture))
            {
                if (d.Name != null && d.Name.StartsWith("CABLE", StringComparison.OrdinalIgnoreCase)) continue;
                var id = d.Id;
                var it = new ToolStripMenuItem(d.Name) { Checked = eng.S.normalMic != "cable" && cur != null && cur.Id == id };
                it.Click += (s, e) => { eng.S.normalMic = id; eng.Save(); micWantCable = !micWantCable; lastMicApply = -100; };
                m.Items.Add(it);
            }
            m.Items.Add(new ToolStripSeparator());
            var always = new ToolStripMenuItem(T("ใช้ไมโครโฟนของโทรศัพท์เสมอ", "Always use the phone mic")) { Checked = eng.S.normalMic == "cable" };
            always.Click += (s, e) => { eng.S.normalMic = eng.S.normalMic == "cable" ? "" : "cable"; eng.Save(); micWantCable = !micWantCable; lastMicApply = -100; };
            m.Items.Add(always);
            MenuColors.Style(m);
            return m;
        }
        static string ShortMic(string m) { if (string.IsNullOrEmpty(m)) return L.T("ไมโครโฟนอื่น", "another mic"); int i = m.IndexOf(" ("); if (i > 0) m = m.Substring(0, i); return m; }
        static string Trunc(string s, int n) { return s.Length > n ? s.Substring(0, n) : s; }

        internal ContextMenuStrip PhoneMenu(string id, string name)
        {
            var m = new ContextMenuStrip();
            m.Items.Add(T("ลบ \"" + name + "\" ออก", "Remove \"" + name + "\""), null, (s2, e2) => {
                if (Prompt(Notice.Remove, name)) eng.RemovePhone(id);
            });
            MenuColors.Style(m);
            return m;
        }

        // Keep the same controls and scroll position when only the session changes.
        readonly List<Action<Session>> phoneStates = new List<Action<Session>>();
        string phoneRows;
        void FillPhones()
        {
            var phones = eng.S.phones.ToArray();
            var rows = Json.Serialize(phones.Select(p => new { p.id, p.name }).ToArray());
            var act = eng.Active;
            if (phoneList.Controls.Count > 0 && rows == phoneRows)
            {
                foreach (var update in phoneStates) update(act);
                return;
            }
            phoneRows = rows;
            phoneStates.Clear();
            int keepY = -phoneList.AutoScrollPosition.Y; // v2.2: สร้างรายชื่อใหม่แล้วอยู่ที่เดิม ไม่เด้งขึ้นบน
            phoneList.SuspendLayout();
            foreach (Control old in phoneList.Controls.Cast<Control>().ToArray()) old.Dispose();
            phoneList.Controls.Clear();
            if (phones.Length == 0)
                phoneList.Controls.Add(new Label { Text = T("โทรศัพท์ที่เชื่อมต่อแล้วจะปรากฏที่นี่", "Connected phones will appear here."), Size = new Size(phoneList.Width - 32, 48), Font = Theme.F(10f), ForeColor = Theme.Faint, BackColor = Theme.Card, Margin = new Padding(8, 6, 0, 0) });
            int rw = (int)(phoneList.Width / dpi) - (phones.Length > 2 ? 22 : 4);
            foreach (var p in phones)
            {
                Color bg = Theme.Card;
                var row = new Card { Size = new Size(rw, 48), Radius = 8, Fill = bg, Line = Color.Empty, BackColor = Theme.Card, Margin = new Padding(0, 1, 0, 1) };
                Color dotC = Theme.Border;
                var dot = new Panel { Location = new Point(10, 20), Size = new Size(8, 8), BackColor = bg };
                dot.Paint += (s, e) => { Theme.Smooth(e.Graphics); using (var b = new SolidBrush(dotC)) e.Graphics.FillEllipse(b, 0, 0, 7, 7); };
                row.Controls.Add(dot);
                var nm = Lbl(row, p.name, Theme.F(10f, FontStyle.Bold), Theme.Ink, 26, 2, rw - 276, 44, ContentAlignment.MiddleLeft);
                var state = Lbl(row, "", Theme.F(9f), Theme.Faint, nm.Right + 6, 2, rw - nm.Right - 44, 44);
                string id = p.id, name = p.name;
                var more = Btn(row, "", BtnKind.Link, rw - 32, 10, 28, 28, null);
                more.Glyph = "more"; more.Fore = Theme.Faint;
                more.Click += (s, e) => PhoneMenu(id, name).Show(more, new Point(0, more.Height));
                Action<Session> update = session => {
                    bool live = session != null && session.PhoneId == id;
                    bool paused = live && (session.Paused || session.Muted);
                    row.Fill = live ? Theme.RowHi : Theme.Card;
                    foreach (Control child in row.Controls) child.BackColor = row.Fill;
                    dotC = !live ? Theme.Border : paused ? Theme.Pause : Color.FromArgb(16, 185, 129);
                    dot.Invalidate();
                    string st = live ? (session.Paused ? T("แอปอื่นใช้ไมโครโฟน", "Microphone in use") : session.Muted ? T("ปิดเสียงอยู่", "Muted") : T("กำลังใช้งาน", "In use")) : T("ใช้ล่าสุด ", "Last used ") + p.last;
                    SetText(state, st, !live ? Theme.Faint : paused ? Theme.Amber : Theme.GreenDark);
                };
                phoneStates.Add(update);
                update(act);
                if (dpi != 1f) row.Scale(new SizeF(dpi, dpi));
                phoneList.Controls.Add(row);
            }
            phoneList.ResumeLayout();
            if (keepY > 0) phoneList.AutoScrollPosition = new Point(0, keepY);
        }

        static Bitmap QrBitmap(string text, int s)
        {
            bool[,] m = Qr.Encode(text); int n = m.GetLength(0), q = 3;
            var bmp = new Bitmap((n + q * 2) * s, (n + q * 2) * s);
            using (var g = Graphics.FromImage(bmp))
            {
                g.Clear(Color.White);
                for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) if (m[y, x]) g.FillRectangle(Brushes.Black, (x + q) * s, (y + q) * s, s, s);
            }
            return bmp;
        }

        static int TextHeight(Label label)
        {
            return TextRenderer.MeasureText(label.Text, label.Font, new Size(label.Width, int.MaxValue),
                TextFormatFlags.WordBreak | TextFormatFlags.NoPrefix).Height + 6;
        }

        internal void ZoomQr()
        {
            // One opaque full-screen window. Everything inside is stacked from measured heights, so nothing can overlap.
            var bounds = Screen.FromControl(this).Bounds;
            var zoom = new Form { Name = "zoomQr", FormBorderStyle = FormBorderStyle.None, AutoScaleMode = AutoScaleMode.None,
                StartPosition = FormStartPosition.Manual, Bounds = bounds, BackColor = Color.FromArgb(10, 28, 34), ShowInTaskbar = false, KeyPreview = true };
            var image = QrBitmap(eng.QrText(), 16);
            var refresh = new System.Windows.Forms.Timer { Interval = 500 };
            int pad = Math.Max(8, Math.Min((int)(24 * dpi), bounds.Height / 30));
            int width = Math.Min(bounds.Width - 2 * pad, Math.Min((int)(740 * dpi), Math.Max(360, bounds.Height)));
            int inner = width - 2 * pad;
            Color ink = Color.FromArgb(15, 35, 45);
            var card = new Panel { Name = "zoomCard", BackColor = Color.White, Width = width };
            zoom.Controls.Add(card);
            var title = Lbl(card, T("สแกนรหัส QR ด้วย PhoneMic", "Scan with PhoneMic"), Theme.F(13f, FontStyle.Bold), ink, pad, pad, inner, 1, ContentAlignment.MiddleCenter);
            var code = Lbl(card, eng.Code ?? "------", Theme.F(20f, FontStyle.Bold), ink, pad, 0, inner, 1, ContentAlignment.MiddleCenter);
            var hint = Lbl(card, T("คลิกที่ใดก็ได้เพื่อปิด", "Click anywhere to close"), Theme.F(10f), Color.FromArgb(62, 78, 90), pad, 0, inner, 1, ContentAlignment.MiddleCenter);
            foreach (Label l in new[] { title, code, hint }) l.Height = TextHeight(l);
            int side = Math.Max(1, Math.Min(inner, bounds.Height - 7 * pad - title.Height - code.Height - hint.Height));
            var picture = new PictureBox { Image = image, SizeMode = PictureBoxSizeMode.Zoom, Bounds = new Rectangle((width - side) / 2, title.Bottom + pad, side, side) };
            card.Controls.Add(picture);
            code.Top = picture.Bottom + pad;
            hint.Top = code.Bottom + pad;
            card.Height = hint.Bottom + pad;
            card.Location = new Point((bounds.Width - width) / 2, Math.Max(0, (bounds.Height - card.Height) / 2));
            EventHandler close = (s, e) => zoom.Close();
            foreach (Control c in card.Controls) c.Click += close;
            card.Click += close; zoom.Click += close;
            zoom.KeyDown += (s, e) => zoom.Close();
            refresh.Tick += (s, e) => { string now = eng.Code ?? "------"; if (code.Text != now) code.Text = now; };
            refresh.Start();
            zoom.FormClosing += (s, e) => { refresh.Stop(); picture.Image = null; };
            zoom.Disposed += (s, e) => { refresh.Dispose(); image.Dispose(); };
            zoom.Show(this);
        }

        void FitDialog(Form dialog, int height)
        {
            var screen = Screen.FromControl(this).WorkingArea;
            dialog.AutoScroll = true;
            dialog.ClientSize = new Size(Math.Min(dialog.ClientSize.Width, screen.Width - 32), Math.Min(height, screen.Height - 64));
        }

        internal enum Notice { Quit, Browsers, Remove, DownloadError, InstallError, Restart, Uninstall, Removed }

        internal bool Prompt(Notice kind, string name = "", string w = "")
        {
            string message = name, action = null;
            switch (kind)
            {
                case Notice.Quit:
                    message = T("เมื่อปิด PhoneMic โทรศัพท์จะหยุดส่งเสียงจนกว่าจะเปิดโปรแกรมอีกครั้ง\nต้องการออกจากโปรแกรมหรือไม่", "Your phone will stop sending audio until you reopen PhoneMic.\nQuit now?");
                    action = T("ออกจากโปรแกรม", "Quit");
                    break;
                case Notice.Browsers:
                    message = T(name + " ยังเปิดอยู่ โปรดปิดทุกหน้าต่างของ " + w + " เพื่อให้ PhoneMic แก้ไขการตั้งค่าโดยอัตโนมัติ", name + " is running. Close every " + w + " window so PhoneMic can apply the change.");
                    break;
                case Notice.Remove:
                    message = T("ลบ \"" + name + "\" ออกจากรายการหรือไม่\nหากต้องการใช้อีกครั้ง ต้องอนุญาตให้โทรศัพท์เครื่องนี้เชื่อมต่อใหม่", "Remove \"" + name + "\"?\nThis phone can't be used as a mic until you allow it again");
                    action = T("ลบ", "Remove");
                    break;
                case Notice.Restart:
                    message = T("ติดตั้งไมโครโฟนเสมือนแล้ว Windows ต้องเริ่มระบบใหม่ก่อนใช้งาน\nต้องการเริ่มระบบใหม่ทันทีหรือไม่", "Restart Windows to finish installing the virtual microphone.\nRestart now?");
                    action = T("เริ่มระบบใหม่", "Restart");
                    break;
                case Notice.Uninstall:
                    message = T("ต้องการถอนการติดตั้ง PhoneMic หรือไม่\nWindows จะขออนุญาตลบโปรแกรม ไมโครโฟนเสมือน และการตั้งค่าเริ่มโปรแกรมอัตโนมัติ", "Uninstall PhoneMic?\nWindows will request permission to remove the app, virtual microphone and startup setting.");
                    action = T("ถอนการติดตั้ง", "Uninstall");
                    break;
                case Notice.Removed:
                    message = T("ถอนการติดตั้งแล้ว โปรดเริ่มคอมพิวเตอร์ใหม่", "PhoneMic was removed. Restart your computer.");
                    break;
            }
            bool danger = kind == Notice.Remove || kind == Notice.Uninstall;
            bool owned = Visible && WindowState != FormWindowState.Minimized;
            var area = (owned ? Screen.FromControl(this) : Screen.FromPoint(Cursor.Position)).WorkingArea;
            int margin = (int)(22 * dpi), gap = (int)(12 * dpi);
            int width = Math.Min((int)(510 * dpi), area.Width - 32);
            int inner = width - margin * 2;
            using (var dialog = new Form {
                Text = Program.AppName, BackColor = Theme.Card, ForeColor = Theme.Ink, Font = Theme.F(10f),
                FormBorderStyle = FormBorderStyle.FixedDialog, MaximizeBox = false, MinimizeBox = false,
                ShowIcon = false, ShowInTaskbar = !owned, KeyPreview = true, AutoScaleMode = AutoScaleMode.None,
                StartPosition = owned ? FormStartPosition.CenterParent : FormStartPosition.CenterScreen
            })
            {
                dialog.HandleCreated += (s, e) => Theme.TitleBar(dialog.Handle);
                var text = Lbl(dialog, message, dialog.Font, Theme.Ink, margin, margin, inner, 1);
                text.AutoEllipsis = false;
                text.Height = TextHeight(text);
                int y = text.Bottom + margin;
                int h = Math.Max((int)(42 * dpi), dialog.Font.Height + gap);
                int bw = Math.Min((int)(164 * dpi), (inner - gap) / 2);
                var ok = Btn(dialog, action ?? T("ตกลง", "OK"), danger ? BtnKind.Danger : BtnKind.Primary,
                    width - margin - bw, y, bw, h, (s, e) => dialog.DialogResult = DialogResult.OK);
                FlatBtn cancel = null;
                if (action != null)
                    cancel = Btn(dialog, T("ยกเลิก", "Cancel"), BtnKind.Secondary, ok.Left - gap - bw, y, bw, h,
                        (s, e) => dialog.DialogResult = DialogResult.Cancel);
                dialog.KeyDown += (s, e) => {
                    if (e.KeyCode == Keys.Escape) dialog.DialogResult = DialogResult.Cancel;
                    else if (e.KeyCode == Keys.Enter) dialog.DialogResult = cancel != null && cancel.Focused ? DialogResult.Cancel : DialogResult.OK;
                    else return;
                    e.SuppressKeyPress = true;
                };
                dialog.AutoScroll = true;
                dialog.ClientSize = new Size(width, Math.Min(ok.Bottom + margin, area.Height - 64));
                dialog.ActiveControl = danger ? cancel : ok;
                return (owned ? dialog.ShowDialog(this) : dialog.ShowDialog()) == DialogResult.OK;
            }
        }

        internal bool Ask(string name)
        {
            ShowMe();
            using (var f = new Form { Text = Program.AppName, FormBorderStyle = FormBorderStyle.FixedDialog, StartPosition = FormStartPosition.CenterScreen, TopMost = true, ClientSize = new Size(440, 176), MinimizeBox = false, MaximizeBox = false, BackColor = Theme.Card, Font = Theme.F(10f), ShowIcon = false })
            {
                f.HandleCreated += (s, e) => Theme.TitleBar(f.Handle);
                var ic = new Panel { Location = new Point(20, 20), Size = new Size(40, 40), BackColor = Theme.Card };
                ic.Paint += (s, e) => MicGlyph.Draw(e.Graphics, new RectangleF(0, 0, 39, 39), Color.FromArgb(22, 163, 74));
                var l = new Label { Text = T("\"" + name + "\" ขอเป็นไมโครโฟนของคอมพิวเตอร์เครื่องนี้", "\"" + name + "\" wants to be this PC's mic"), Location = new Point(74, 16), Size = new Size(350, 48), Font = Theme.F(13f, FontStyle.Bold), ForeColor = Theme.Ink, BackColor = Theme.Card, UseMnemonic = false };
                var t = new Label { Location = new Point(74, 66), Size = new Size(350, 22), Font = Theme.F(10f), ForeColor = Theme.Soft, BackColor = Theme.Card };
                var yes = new FlatBtn { Text = T("อนุญาต", "Allow"), Kind = BtnKind.Primary, Location = new Point(20, 112), Size = new Size(194, 42), BackColor = Theme.Card, Font = Theme.F(10f, FontStyle.Bold) };
                var no = new FlatBtn { Text = T("ไม่อนุญาต", "Don't allow"), Kind = BtnKind.Ghost, Location = new Point(226, 112), Size = new Size(194, 42), BackColor = Theme.Card, Font = Theme.F(10f, FontStyle.Bold) };
                yes.Click += (s, e) => { f.DialogResult = DialogResult.Yes; f.Close(); };
                no.Click += (s, e) => { f.DialogResult = DialogResult.No; f.Close(); };
                f.Controls.AddRange(new Control[] { ic, l, t, yes, no });
                int left = 60; Func<string> msg = () => T("ระบบจะปฏิเสธคำขอใน " + left + " วินาที", "Request expires in " + left + " seconds"); t.Text = msg();
                l.Height = TextHeight(l);
                t.Top = l.Bottom + 8;
                t.Height = TextHeight(t);
                yes.Height = no.Height = Math.Max(42, yes.Font.Height + 16);
                yes.Top = no.Top = t.Bottom + 16;
                FitDialog(f, yes.Bottom + 20);
                var tm = new System.Windows.Forms.Timer { Interval = 1000 };
                tm.Tick += (s, e) => { left--; t.Text = msg(); if (left <= 0) { f.DialogResult = DialogResult.No; f.Close(); } };
                tm.Start();
                var r = f.ShowDialog(this); tm.Dispose();
                return r == DialogResult.Yes;
            }
        }

        internal void Rename()
        {
            using (var f = new Form { Text = T("เปลี่ยนชื่อคอมพิวเตอร์", "Rename this PC"), FormBorderStyle = FormBorderStyle.FixedDialog, StartPosition = FormStartPosition.CenterParent, ClientSize = new Size(380, 140), MinimizeBox = false, MaximizeBox = false, BackColor = Theme.Card, Font = Theme.F(10f), ShowIcon = false })
            {
                f.HandleCreated += (s, e) => Theme.TitleBar(f.Handle);
                var l = new Label { Text = T("ชื่อนี้จะปรากฏในแอปบนโทรศัพท์", "This name appears in the phone app."), Location = new Point(18, 12), Size = new Size(344, 22), ForeColor = Theme.Soft, BackColor = Theme.Card };
                var tb = new TextBox { Text = eng.S.name, Location = new Point(18, 38), Size = new Size(344, 30), MaxLength = 40, Font = Theme.F(10f), BackColor = Theme.Gray, ForeColor = Theme.Ink, BorderStyle = BorderStyle.FixedSingle };
                var ok = new FlatBtn { Text = T("บันทึก", "Save"), Kind = BtnKind.Primary, Location = new Point(18, 84), Size = new Size(168, 38), BackColor = Theme.Card };
                var cancel = new FlatBtn { Text = T("ยกเลิก", "Cancel"), Kind = BtnKind.Ghost, Location = new Point(194, 84), Size = new Size(168, 38), BackColor = Theme.Card };
                ok.Click += (s, e) => { f.DialogResult = DialogResult.OK; f.Close(); };
                cancel.Click += (s, e) => { f.DialogResult = DialogResult.Cancel; f.Close(); };
                f.Controls.AddRange(new Control[] { l, tb, ok, cancel });
                l.Height = TextHeight(l);
                tb.Top = l.Bottom + 8;
                ok.Height = cancel.Height = Math.Max(38, ok.Font.Height + 16);
                ok.Top = cancel.Top = tb.Bottom + 16;
                FitDialog(f, ok.Bottom + 18);
                tb.KeyDown += (s, e) => { if (e.KeyCode == Keys.Enter) { f.DialogResult = DialogResult.OK; f.Close(); } else if (e.KeyCode == Keys.Escape) f.Close(); };
                if (f.ShowDialog(this) == DialogResult.OK && tb.Text.Trim().Length > 0) { eng.Rename(tb.Text.Trim().Replace(";", " ")); lastQr = null; }
            }
        }

        void BannerClick()
        {
            if (bannerMode == "update") { DoUpdate(); return; }
            DoInstall();
        }

        void RunBusy(string busyText, Func<string> work, Action<string> done)
        {
            bannerBtn.Enabled = false; bannerBtn.Text = busyText;
            string err = null;
            var th = new Thread(() => { try { err = work(); } catch (Exception ex) { err = ex.Message; } });
            th.Start();
            while (th.IsAlive) { Application.DoEvents(); Thread.Sleep(30); }
            bannerBtn.Enabled = true;
            done(err);
        }

        string autoUpdTried; public static bool TestNoRealUpdate; public static string TestLastUpdate;
        void DoUpdate(bool auto = false)
        {
            string ver = eng.LatestVersion, path = null;
            if (!auto && (DateTime.UtcNow - new DateTime(eng.LastSpeechTicks)).TotalSeconds < 10) {
                updMsg.Text = T("รอให้ไม่มีเสียงพูด 10 วินาที", "Wait for 10 seconds of silence");
                updMsgUntil = DateTime.Now.AddSeconds(5);
                return;
            }
            if (TestNoRealUpdate) { TestLastUpdate = (auto ? "auto " : "click ") + ver; return; } // ชุดทดสอบ: ไม่โหลดจริง
            RunBusy(T("กำลังดาวน์โหลด v" + ver, "Downloading v" + ver), () => { path = Installer.Download(ver); return path == null ? T("ดาวน์โหลดไม่สำเร็จ โปรดลองอีกครั้ง", "Download failed. Try again.") : null; }, err =>
            {
                if (err != null) { if (auto) SetText(bannerText, T("อัปเดตอัตโนมัติไม่สำเร็จ คลิกเพื่อลองอีกครั้ง", "Automatic update failed. Click to try again."), Theme.Amber); else Prompt(Notice.DownloadError, err); return; }
                // Speech can resume while the download is in progress.
                if (auto ? !UpdateReady() : (DateTime.UtcNow - new DateTime(eng.LastSpeechTicks)).TotalSeconds < 10)
                {
                    autoUpdTried = null;
                    return;
                }
                reallyClose = true; eng.Stop(); player.Stop(); tray.Visible = false;
                Process.Start(path, auto && !Visible ? "/autoupdated" : "/updated");
                Environment.Exit(0);
            });
        }

        void DoInstall()
        {
            bannerText.Text = T("กำลังติดตั้ง โปรดเลือก Yes เมื่อ Windows ขออนุญาต", "Installing. Select Yes when Windows asks for permission.");
            RunBusy(T("กำลังติดตั้ง", "Installing"), Installer.Install, err =>
            {
                if (err == "REBOOT")
                {
                    Installer.AutoStart = true;
                    if (Prompt(Notice.Restart))
                        Process.Start(new ProcessStartInfo("shutdown", "/r /t 5") { CreateNoWindow = true, UseShellExecute = false });
                    return;
                }
                if (err != null) { Prompt(Notice.InstallError, err); return; }
                if (!Installer.RunningInstalled())
                {
                    reallyClose = true; eng.Stop(); player.Stop(); tray.Visible = false;
                    Process.Start(Installer.InstalledExe);
                    Environment.Exit(0);
                }
            });
        }

        void DoUninstall()
        {
            if (!Prompt(Notice.Uninstall)) return;
            eng.Stop(); player.Stop(); tray.Visible = false;
            Installer.Uninstall();
            Prompt(Notice.Removed);
            reallyClose = true; Environment.Exit(0);
        }
    }
}
