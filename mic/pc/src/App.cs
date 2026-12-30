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
                "โฟลเดอร์ของโปรแกรม \"PhoneMic\" (ไมค์มือถือ) — ใช้มือถือเป็นไมโครโฟนของคอมเครื่องนี้\r\n" +
                Program.ExeName + " = ตัวโปรแกรม · settings.json = ชื่อคอม/กุญแจ/รายชื่อมือถือ (ห้ามส่งให้คนอื่น) · log_*.txt = บันทึก\r\n" +
                "VBCABLE = ไมค์เสมือนฟรีจาก vb-audio.com (ที่ทำให้คอมเห็นมือถือเป็นไมค์ \"CABLE Output\")\r\n" +
                "ถอนการติดตั้ง: คลิกขวาไอคอนไมค์มุมขวาล่าง → ถอนการติดตั้ง\r\nแอปมือถือ: " + Program.AppPage + "\r\n", Encoding.UTF8);
            if (NeedsAdmin())
            {
                Process p;
                try { p = Process.Start(new ProcessStartInfo(InstalledExe, "/install-admin") { Verb = "runas", UseShellExecute = true }); }
                catch (System.ComponentModel.Win32Exception) { return L.T("ยังไม่ได้ติดตั้ง — ต้องกด Yes ตอน Windows ถาม", "Not installed — click Yes when Windows asks"); }
                p.WaitForExit();
                if (p.ExitCode == 2) return L.T("ติดตั้งไม่สำเร็จ ดูรายละเอียดใน ", "Install failed — details in ") + Path.Combine(Program.Dir, "ติดตั้ง_log.txt");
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
                st.InvokeMember("Description", System.Reflection.BindingFlags.SetProperty, null, sc, new object[] { "ใช้มือถือเป็นไมค์ของคอม" });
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
        Card banner, hero, phCard, chkCard, pairCard; Label bannerText; FlatBtn bannerBtn;
        Panel ring; Label kicker, stTitle, stSub; Meter meter; Pill viaPill, netPill;
        FlatBtn langBtn; PictureBox qr; CodeBoxes codeBox; Label codeSub, nameText, micState, brState; FlatBtn micBtn, themeBtn, gearBtn;
        FlowLayoutPanel phoneList; Toggle autoT; Label verLbl;
        string lastQr, lastPhones, bannerMode, note; bool reallyClose, hiddenStart; Icon icoIdle, icoOn, icoPause;
        int stState = -1;

        const int W = 820, Pad = 18, LW = 486, Top0 = 58, HBody = 352;
        static int RX { get { return Pad + LW + 12; } }
        static int RW { get { return W - Pad - RX; } }
        static string T(string th, string en) { return L.T(th, en); }

        public MainForm(bool startHidden, EventWaitHandle ev, string updatedNote)
        {
            showEv = ev; hiddenStart = startHidden; note = updatedNote;
            Theme.LoadFonts();
            Text = Program.AppName + " v" + Proto.Version; // ชื่อบนแถบงาน/Alt+Tab มีเลขรุ่น
            FormBorderStyle = FormBorderStyle.FixedSingle; MaximizeBox = false; StartPosition = FormStartPosition.CenterScreen;
            AutoScaleMode = AutoScaleMode.Dpi; DoubleBuffered = true; KeyPreview = true;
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
            if (rebuild) { var old = new List<Control>(); foreach (Control c in Controls) old.Add(c); Controls.Clear(); foreach (var c in old) c.Dispose(); }
            BackColor = Theme.Bg; ForeColor = Theme.Ink; Font = Theme.F(9.5f);
            Tag = null; lastQr = null; lastPhones = null; stState = -1; tick = 0;
            Build();
            BuildTrayMenu();
            ResumeLayout();
            if (IsHandleCreated) Theme.TitleBar(Handle);
            if (rebuild) Refresh2();
            if (freeze)
            {
                SendMessage(Handle, WM_SETREDRAW, (IntPtr)1, IntPtr.Zero);
                RedrawWindow(Handle, IntPtr.Zero, IntPtr.Zero, 0x0001 | 0x0004 | 0x0080 | 0x0100 | 0x0400); // INVALIDATE|ERASE|ALLCHILDREN|UPDATENOW|FRAME
            }
        }
        const int WM_SETREDRAW = 0x000B;
        [System.Runtime.InteropServices.DllImport("user32.dll")] static extern IntPtr SendMessage(IntPtr h, int msg, IntPtr w, IntPtr l);
        [System.Runtime.InteropServices.DllImport("user32.dll")] static extern bool RedrawWindow(IntPtr h, IntPtr rc, IntPtr rgn, uint flags);
        protected override void OnHandleCreated(EventArgs e) { base.OnHandleCreated(e); Theme.TitleBar(Handle); }

        void BuildTrayMenu()
        {
            var menu = new ContextMenuStrip();
            menu.Items.Add(T("เปิดหน้าต่าง PhoneMic", "Open PhoneMic"), null, (s, e) => ShowMe());
            menu.Items.Add(T("ปิดโปรแกรม (มือถือจะต่อไม่ได้)", "Quit (phones can't connect)"), null, (s, e) => {
                if (MessageBox.Show(T("ปิดโปรแกรมแล้วมือถือจะใช้เป็นไมค์ไม่ได้จนกว่าจะเปิดใหม่\nปิดเลยไหม?", "Phones can't be used as a mic until you open PhoneMic again.\nQuit now?"), Program.AppName, MessageBoxButtons.YesNo, MessageBoxIcon.Question) == DialogResult.Yes) { reallyClose = true; Close(); }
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
            if (!toldHidden) { toldHidden = true; tray.ShowBalloonTip(4000, Program.AppName, T("ซ่อนไว้ที่ไอคอนไมค์มุมขวาล่าง — ยังทำงานอยู่ มือถือต่อได้ตามปกติ", "Hidden in the corner of the taskbar — still running, phones can connect"), ToolTipIcon.Info); }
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
        static readonly System.Collections.Generic.Dictionary<Label, Font> baseFont = new System.Collections.Generic.Dictionary<Label, Font>();
        static void FitText(Label l)
        {
            Font bf; if (!baseFont.TryGetValue(l, out bf) || l.Width <= 0) return;
            float sz = bf.Size; Font f = bf; string txt = l.Text ?? "";
            var flags = TextFormatFlags.WordBreak | TextFormatFlags.NoPadding;
            while (sz > bf.Size - 2.5f)
            {
                var need = TextRenderer.MeasureText(txt, f, new Size(l.Width, int.MaxValue), flags);
                if (need.Width <= l.Width && need.Height <= l.Height - 2) break;
                sz -= 0.5f; f = new Font(bf.FontFamily, sz, bf.Style);
            }
            if (Math.Abs(l.Font.Size - f.Size) > 0.01f) l.Font = f;
        }
        static Label Lbl(Control parent, string t, Font f, Color c, int x, int y, int w, int h, ContentAlignment al = ContentAlignment.TopLeft)
        {
            // ภาษาไทยมีสระ/วรรณยุกต์เหนือบรรทัด → เผื่อที่บน-ล่าง และจัดกลางแนวตั้งสำหรับบรรทัดเดียว
            if (h <= 34 && al == ContentAlignment.TopLeft) al = ContentAlignment.MiddleLeft;
            var l = new Label { Text = t, Font = f, ForeColor = c, Location = new Point(x, y - 3), Size = new Size(w, h + 6), TextAlign = al, AutoEllipsis = true, UseMnemonic = false };
            var card = parent as Card; l.BackColor = card != null ? card.Fill : parent.BackColor;
            // v2.12: ข้อความยาวเกินกรอบ → ตัวหนังสือเล็กลงให้อ่านได้ครบ (ไม่ตัดเป็น "…") · ยังยาวเกิน = "…" + ชี้เมาส์ดูเต็ม
            baseFont[l] = f; l.Disposed += (s, e) => baseFont.Remove(l); l.TextChanged += (s, e) => FitText(l); l.Resize += (s, e) => FitText(l); FitText(l);
            parent.Controls.Add(l); return l;
        }
        static FlatBtn Btn(Control parent, string t, BtnKind k, int x, int y, int w, int h, EventHandler click)
        {
            var b = new FlatBtn { Text = t, Kind = k, Location = new Point(x, y), Size = new Size(w, h), Font = Theme.F(9f, FontStyle.Bold) };
            var card = parent as Card; b.BackColor = card != null ? card.Fill : parent.BackColor;
            b.Click += click; parent.Controls.Add(b); return b;
        }
        static Card NewCard(Control parent, int x, int y, int w, int h)
        {
            var c = new Card { Location = new Point(x, y), Size = new Size(w, h), Radius = 12, Fill = Theme.Card, Line = Theme.Border }; c.BackColor = parent.BackColor; parent.Controls.Add(c); return c;
        }
        static Panel Line(Control parent, int x, int y, int w) { var l = new Panel { Location = new Point(x, y), Size = new Size(w, 1), BackColor = Theme.Border }; parent.Controls.Add(l); l.BringToFront(); return l; }

        void Build()
        {
            // ---- หัว: โลโก้ ชื่อ รุ่น สถานะเน็ต | สว่าง/มืด เช็กอัปเดต ตั้งค่า ----
            var logo = new Panel { Location = new Point(Pad, 14), Size = new Size(30, 30), BackColor = Theme.Bg };
            logo.Paint += (s, e) => MicGlyph.Draw(e.Graphics, new RectangleF(0, 0, 29, 29), Color.FromArgb(22, 163, 74));
            Controls.Add(logo);
            var title = Lbl(this, "PhoneMic", Theme.F(13f, FontStyle.Bold), Theme.Ink, Pad + 38, 14, 100, 28);
            title.AutoSize = true; title.AutoEllipsis = false;
            verLbl = Lbl(this, "v" + Proto.Version, Theme.F(8f), Theme.Faint, title.Right + 2, 17, 40, 22);
            netPill = new Pill { BackColor = Theme.Bg, Height = 24, Font = Theme.F(8.5f, FontStyle.Bold), Location = new Point(verLbl.Right + 6, 17) }; Controls.Add(netPill);
            gearBtn = Btn(this, "", BtnKind.Ghost, W - Pad - 30, 14, 30, 30, (s, e) => ShowSettingsMenu());
            gearBtn.Glyph = "gear"; gearBtn.Name = "gearBtn";
            updBtn = Btn(this, "", BtnKind.Ghost, W - Pad - 66, 14, 30, 30, (s, e) => CheckUpdateClick());
            updBtn.Glyph = "refresh"; updBtn.Name = "updBtn";
            themeBtn = Btn(this, Theme.Dark ? T("สว่าง", "Light") : T("มืด", "Dark"), BtnKind.Ghost, W - Pad - 66 - 84, 14, 78, 30, (s, e) => SetLook(Theme.Dark ? "light" : "dark", null));
            themeBtn.Glyph = Theme.Dark ? "sun" : "moon"; themeBtn.Font = Theme.F(8.5f, FontStyle.Bold); themeBtn.Name = "themeBtn";
            // v2.4: ปุ่มเปลี่ยนภาษาอยู่ข้างนอก (Arak ขอ) — บอกภาษาที่จะเปลี่ยนไป กดครั้งเดียว
            langBtn = Btn(this, L.En ? "ไทย" : "English", BtnKind.Ghost, themeBtn.Left - 6 - 76, 14, 76, 30, (s, e) => SetLook(null, L.En ? "th" : "en"));
            langBtn.Font = Theme.F(8.5f, FontStyle.Bold); langBtn.Name = "langBtn";
            var tip = new ToolTip();
            tip.SetToolTip(langBtn, L.En ? "เปลี่ยนเป็นภาษาไทย" : "Switch to English");
            tip.SetToolTip(updBtn, T("เช็กอัปเดต", "Check for updates")); tip.SetToolTip(gearBtn, T("ตั้งค่า", "Settings"));
            tip.SetToolTip(themeBtn, Theme.Dark ? T("เปลี่ยนเป็นโหมดสว่าง", "Switch to light mode") : T("เปลี่ยนเป็นโหมดมืด", "Switch to dark mode"));
            updMsg = Lbl(this, "", Theme.F(8.5f, FontStyle.Bold), Theme.GreenDark, langBtn.Left - 248, 18, 240, 22, ContentAlignment.MiddleRight);

            // ---- แถบแจ้ง (ติดตั้ง/อัปเดต) ----
            banner = NewCard(this, Pad, Top0, W - Pad * 2, 44); banner.Fill = Theme.AmberSoft; banner.Line = Color.Empty; banner.Visible = false;
            bannerText = Lbl(banner, "", Theme.F(9f, FontStyle.Bold), Theme.Amber, 14, 6, W - Pad * 2 - 200, 32, ContentAlignment.MiddleLeft);
            bannerBtn = Btn(banner, T("ติดตั้งให้เลย", "Install now"), BtnKind.Primary, W - Pad * 2 - 170, 7, 160, 30, (s, e) => BannerClick());

            // ---- ซ้าย: การ์ดสถานะสีเขียวเข้ม ----
            hero = NewCard(this, Pad, Top0, LW, 112); hero.Fill = Theme.Hero; hero.Line = Color.Empty; hero.Radius = 14;
            ring = new Panel { Location = new Point(16, 16), Size = new Size(44, 44), BackColor = Theme.Hero };
            ring.Paint += (s, e) => PaintRing(e.Graphics);
            hero.Controls.Add(ring);
            kicker = Lbl(hero, "", Theme.F(8f, FontStyle.Bold), Theme.Live, 72, 13, LW - 72 - 150, 16);
            stTitle = Lbl(hero, "", Theme.F(12f, FontStyle.Bold), Color.White, 72, 30, LW - 72 - 16, 22);
            stSub = Lbl(hero, "", Theme.F(8.5f), Color.FromArgb(190, 215, 215), 73, 53, LW - 90, 16);
            viaPill = new Pill { BackColor = Theme.Hero, Height = 22, Font = Theme.F(8f, FontStyle.Bold) }; hero.Controls.Add(viaPill); viaPill.BringToFront();
            meter = new Meter { Location = new Point(16, 74), Size = new Size(LW - 32, 30), BackColor = Theme.Hero };
            hero.Controls.Add(meter);

            // ---- ซ้าย: มือถือของคุณ ----
            phCard = NewCard(this, Pad, Top0 + 122, LW, 112);
            Lbl(phCard, T("มือถือของคุณ", "Your phones"), Theme.F(8.5f, FontStyle.Bold), Theme.Soft, 16, 10, 300, 18);
            phoneList = new FlowLayoutPanel { Location = new Point(8, 32), Size = new Size(LW - 16, 72), AutoScroll = true, FlowDirection = FlowDirection.TopDown, WrapContents = false, BackColor = Theme.Card };
            phCard.Controls.Add(phoneList);

            // ---- ซ้าย: เช็กไมค์ 3 อย่าง ----
            chkCard = NewCard(this, Pad, Top0 + 244, LW, 108);
            Lbl(chkCard, T("ไมค์หลักของคอม", "PC default mic"), Theme.F(9f), Theme.Soft, 16, 4, 120, 30);
            micState = Lbl(chkCard, "", Theme.F(9f, FontStyle.Bold), Theme.GreenDark, LW - 16 - 250, 4, 250, 30, ContentAlignment.MiddleRight);
            tip.SetToolTip(micState, T("ตอนมือถือส่งเสียง ไมค์หลักของ Windows เป็นไมค์มือถือ · เลิกส่งแล้วคืนไมค์ปกติเอง (โปรแกรมอัดเสียง/Phone Link ใช้ได้ตามปกติ)", "While the phone sends, Windows' default mic is the phone · afterwards your normal mic comes back by itself"));
            micBtn = Btn(chkCard, T("เปลี่ยน", "Change"), BtnKind.Link, LW - 16 - 64, 6, 64, 26, (s, e) => PickNormalMic());
            tip.SetToolTip(micBtn, T("เลือกไมค์ที่ใช้ตอนมือถือไม่ได้ส่งเสียง", "Choose the mic used when the phone isn't sending"));
            Lbl(chkCard, "Chrome / Edge", Theme.F(9f), Theme.Soft, 16, 38, 200, 30);
            brState = Lbl(chkCard, "", Theme.F(9f, FontStyle.Bold), Theme.GreenDark, LW - 16 - 300, 38, 300, 30, ContentAlignment.MiddleRight);
            brBtn = Btn(chkCard, T("แก้ให้", "Fix it"), BtnKind.Link, LW - 16 - 64, 40, 64, 26, (s, e) => FixBrowsers());
            Lbl(chkCard, T("เปิดเองตอนเปิดคอม", "Start with Windows"), Theme.F(9f), Theme.Soft, 16, 72, 250, 30);
            autoT = new Toggle { Location = new Point(LW - 16 - 36, 78), Size = new Size(36, 20), BackColor = Theme.Card };
            autoT.Changed += (s, e) => { try { Installer.AutoStart = autoT.Checked; autoOn = autoT.Checked; } catch { } };
            chkCard.Controls.Add(autoT);
            Line(chkCard, 16, 36, LW - 32); Line(chkCard, 16, 70, LW - 32);

            // ---- ขวา: เพิ่มมือถือเครื่องใหม่ ----
            pairCard = NewCard(this, RX, Top0, RW, HBody);
            Lbl(pairCard, T("เพิ่มมือถือเครื่องใหม่", "Add a new phone"), Theme.F(10.5f, FontStyle.Bold), Theme.Ink, 16, 12, RW - 32, 22);
            Lbl(pairCard, T("ในแอป PhoneMic แตะ \"สแกน QR\"", "In the PhoneMic app, tap \"Scan QR\""), Theme.F(8.5f), Theme.Soft, 16, 35, RW - 32, 16);
            qr = new PictureBox { Size = new Size(140, 140), Location = new Point((RW - 140) / 2, 58), SizeMode = PictureBoxSizeMode.Zoom, BackColor = Color.White, Cursor = Cursors.Hand };
            qr.Click += (s, e) => ZoomQr(); tip.SetToolTip(qr, T("คลิกเพื่อขยายเต็มจอ", "Click to show full screen"));
            pairCard.Controls.Add(qr);
            Lbl(pairCard, T("คลิกที่ QR เพื่อขยาย", "Click the QR to enlarge"), Theme.F(7.5f), Theme.Faint, 16, 201, RW - 32, 14, ContentAlignment.MiddleCenter);
            Lbl(pairCard, T("หรือพิมพ์รหัสในแอป (คนละที่ก็ได้)", "Or type this code in the app"), Theme.F(8.5f), Theme.Soft, 16, 222, RW - 32, 16);
            codeBox = new CodeBoxes { Location = new Point(16, 244), Size = new Size(RW - 32, 38), BackColor = Theme.Card, Font = Theme.F(14f, FontStyle.Bold) }; pairCard.Controls.Add(codeBox);
            codeSub = Lbl(pairCard, "", Theme.F(8f), Theme.Faint, 16, 288, RW - 112, 18);
            Btn(pairCard, T("รหัสใหม่", "New code"), BtnKind.Link, RW - 16 - 80, 285, 80, 24, (s, e) => { eng.Code = null; eng.NewCode(); });
            Line(pairCard, 16, 314, RW - 32);
            nameText = Lbl(pairCard, "", Theme.F(9f), Theme.Ink, 16, 320, RW - 112, 22);
            Btn(pairCard, T("เปลี่ยนชื่อ", "Rename"), BtnKind.Link, RW - 16 - 80, 319, 80, 24, (s, e) => Rename());
            tip.SetToolTip(nameText, T("อยู่ Wi-Fi / สาย USB เดียวกัน? แตะชื่อคอมนี้ในแอปได้เลย", "Same Wi-Fi or USB cable? Tap this computer's name in the app"));

            // ---- ล่าง ----
            int fy = Top0 + HBody + 10;
            Lbl(this, T("กด ✕ = ซ่อนไว้มุมขวาล่าง โปรแกรมยังทำงาน · ปิดจริง: คลิกขวาไอคอนมุมขวาล่าง", "✕ hides PhoneMic in the taskbar corner — it keeps running · To quit: right-click the tray icon"), Theme.F(8f), Theme.Faint, Pad, fy, W - Pad * 2 - 160, 22);
            Btn(this, T("โหลดแอปมือถือ", "Get the phone app"), BtnKind.Link, W - Pad - 150, fy - 2, 150, 26, (s, e) => { try { Process.Start(Program.AppPage); } catch { } });
            ClientSize = new Size(W, fy + 22 + 12);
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
            var m = new ContextMenuStrip();
            var look = new ToolStripMenuItem(T("หน้าตา", "Appearance"));
            foreach (var o in new[] { new[] { "auto", T("ตาม Windows", "Same as Windows") }, new[] { "light", T("สว่าง", "Light") }, new[] { "dark", T("มืด", "Dark") } })
            { string k = o[0]; var it = new ToolStripMenuItem(o[1], null, (s, e) => SetLook(k, null)) { Checked = (eng.S.theme ?? "auto") == k }; look.DropDownItems.Add(it); }
            var lang = new ToolStripMenuItem(T("ภาษา", "Language"));
            foreach (var o in new[] { new[] { "th", "ไทย" }, new[] { "en", "English" } })
            { string k = o[0]; var it = new ToolStripMenuItem(o[1], null, (s, e) => SetLook(null, k)) { Checked = (eng.S.lang ?? "th") == k }; lang.DropDownItems.Add(it); }
            m.Items.Add(look); m.Items.Add(lang);
            m.Items.Add(new ToolStripSeparator());
            m.Items.Add(T("มีอะไรใหม่ (ประวัติเวอร์ชัน)", "What's new (version history)"), null, (s, e) => ShowChangelog());
            m.Items.Add(T("โหลดแอปมือถือ / วิธีใช้", "Phone app and help"), null, (s, e) => { try { Process.Start(Program.AppPage); } catch { } });
            m.Items.Add(new ToolStripSeparator());
            m.Items.Add(T("ถอนการติดตั้ง PhoneMic", "Uninstall PhoneMic"), null, (s, e) => DoUninstall());
            MenuColors.Style(m);
            m.Show(gearBtn, new Point(gearBtn.Width - m.PreferredSize.Width, gearBtn.Height + 4));
        }

        void ShowChangelog()
        {
            string txt = "";
            try { using (var st = System.Reflection.Assembly.GetExecutingAssembly().GetManifestResourceStream("Changelog")) if (st != null) using (var r = new StreamReader(st, Encoding.UTF8)) txt = r.ReadToEnd(); } catch { }
            if (txt == "") txt = Program.AppPage;
            bool thai = T("ไทย", "en") == "ไทย";   // ประวัติมีทั้งไทยและอังกฤษ โชว์เฉพาะภาษาที่เลือก
            txt = string.Join("\r\n", Array.FindAll(txt.Replace("\r\n", "\n").Split('\n'), l => !l.StartsWith("- ") || System.Text.RegularExpressions.Regex.IsMatch(l, "[\u0E00-\u0E7F]") == thai)).Replace("**", "");
            using (var f = new Form { Text = T("มีอะไรใหม่ — PhoneMic v", "What's new — PhoneMic v") + Proto.Version, StartPosition = FormStartPosition.CenterParent, ClientSize = new Size(640, 480), BackColor = Theme.Card, Font = Theme.F(9.5f), MinimizeBox = false, ShowIcon = false, KeyPreview = true })
            {
                var tb = new TextBox { Multiline = true, ReadOnly = true, ScrollBars = ScrollBars.Vertical, Dock = DockStyle.Fill, Text = txt, BorderStyle = BorderStyle.None, BackColor = Theme.Card, ForeColor = Theme.Ink, Font = Theme.F(9.5f) };
                var pad = new Panel { Dock = DockStyle.Fill, Padding = new Padding(16), BackColor = Theme.Card }; pad.Controls.Add(tb);
                f.Controls.Add(pad); f.KeyDown += (s, e) => { if (e.KeyCode == Keys.Escape) f.Close(); };
                f.HandleCreated += (s, e) => Theme.TitleBar(f.Handle);
                tb.Select(0, 0); f.ShowDialog(this);
            }
        }

        // เลื่อนทุกอย่างลงเมื่อมีแถบแจ้ง
        void Relayout(bool showBanner)
        {
            if (banner.Visible == showBanner && Tag != null) return;
            Tag = 1;
            int shift = showBanner ? 52 : 0;
            banner.Visible = showBanner;
            foreach (Control c in Controls)
            {
                if (c == banner || c.Top < Top0 - 4) continue;
                if (c.Tag == null) c.Tag = c.Top;
                c.Top = (int)c.Tag + shift;
            }
            ClientSize = new Size(W, Top0 + HBody + 10 + 22 + 12 + shift);
        }

        FlatBtn updBtn; Label updMsg; DateTime updMsgUntil;
        void CheckUpdateClick()
        {
            updBtn.Enabled = false; updMsg.ForeColor = Theme.Soft; updMsg.Text = T("กำลังเช็ก", "Checking");
            string v = null; var th = new Thread(() => { v = eng.CheckNow(); }); th.Start();
            while (th.IsAlive) { Application.DoEvents(); Thread.Sleep(30); }
            updBtn.Enabled = true;
            if (v == null) { updMsg.ForeColor = Theme.Amber; updMsg.Text = T("เช็กไม่ได้ — ไม่มีเน็ต", "Couldn't check — no internet"); }
            else if (Proto.Newer(v, Proto.Version)) { updMsg.ForeColor = Theme.GreenDark; updMsg.Text = T("มีรุ่นใหม่ v" + v + " — กดปุ่มด้านล่าง", "New version v" + v + " — use the button below"); }
            else { updMsg.ForeColor = Theme.GreenDark; updMsg.Text = T("✓ เป็นรุ่นล่าสุดแล้ว (v" + Proto.Version + ")", "✓ You have the latest version (v" + Proto.Version + ")"); }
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
                MessageBox.Show(T(names + " เปิดอยู่ — ปิดหน้าต่าง " + w + " ให้หมดก่อน แล้วโปรแกรมจะแก้ให้เองทันที (ไม่ต้องกดอีก)", names + " is open — close every " + w + " window and PhoneMic fixes it right away (no need to click again)"), Program.AppName);
            }
            else if (fixedN > 0) tray.ShowBalloonTip(4000, Program.AppName, T("เรียบร้อย — Chrome / Edge จะใช้ไมค์มือถือ (เปิดใหม่ได้เลย)", "Done — Chrome / Edge will use the phone mic (you can open them again)"), ToolTipIcon.Info);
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
                    if (!any) { brPending = false; if (fixedN > 0) tray.ShowBalloonTip(4000, Program.AppName, T("เรียบร้อย — Chrome / Edge จะใช้ไมค์มือถือ (เปิดใหม่ได้เลย)", "Done — Chrome / Edge will use the phone mic (you can open them again)"), ToolTipIcon.Info); need = BrowserMic.NeedFix(id, act); }
                }
            }
            var names = new List<string>(); string mic = null;
            foreach (var n in need) { names.Add(n.B.Name); if (mic == null) mic = n.Mic; }
            brNeed = string.Join(" + ", names.ToArray()); brMic = mic;
            try { string desc = BrowserMic.Describe(id); if (desc != brLastDesc) { brLastDesc = desc; eng.Log("เบราว์เซอร์: " + desc); } } catch { }
        }
        string brMic;

        static void SetText(Label l, string t, Color c) { if (l.Text != t) l.Text = t; if (l.ForeColor != c) l.ForeColor = c; }

        void Refresh2()
        {
            // ของที่เช็กช้า (อุปกรณ์เสียง/ไฟล์/รีจิสทรี) ทำวินาทีละครั้ง
            if (tick++ % 20 == 0)
            {
                cable = player.DeviceOk || Installer.CableReady();
                installed = Installer.IsInstalled();
                try { isDefault = cable && AudioDevices.CableIsDefaultMic(); } catch { isDefault = false; }
                try { autoOn = installed && Installer.AutoStart; } catch { autoOn = false; }
            }
            if (tick % 10 == 5) GuardSpeaker();
            if (tick % 60 == 1) { try { CheckBrowsers(); } catch { } }
            string upd = eng.LatestVersion;
            if (!installed)
            {
                bannerMode = "install";
                SetText(bannerText, !cable ? T("ติดตั้งไมค์เสมือนบนคอมนี้ก่อน (ครั้งเดียว ฟรี) — Windows จะถามให้กด Yes 1 ครั้ง", "Install the virtual mic on this PC first (once, free) — Windows asks you to click Yes once")
                                           : T("ติดตั้งให้ครบอีกนิด (ให้มือถือเชื่อมเข้ามาได้ + เปิดเองตอนเปิดคอม) — Windows จะถาม Yes 1 ครั้ง", "Finish setup (let phones connect + start with Windows) — Windows asks you to click Yes once"), Theme.Amber);
                if (bannerBtn.Enabled) bannerBtn.Text = T("ติดตั้งให้เลย", "Install now");
                banner.Fill = Theme.AmberSoft;
            }
            else if (Proto.Newer(upd, Proto.Version))
            {
                bannerMode = "update";
                SetText(bannerText, T("มีเวอร์ชันใหม่ v" + upd + " (ตอนนี้ v" + Proto.Version + ") — กดปุ่มเดียว ไม่ต้องกด Yes", "New version v" + upd + " (you have v" + Proto.Version + ") — one click, no Yes needed"), Theme.GreenDark);
                if (bannerBtn.Enabled) bannerBtn.Text = T("อัปเดตเลย", "Update now");
                banner.Fill = Theme.GreenSoft;
            }
            else bannerMode = null;
            // v2.15: คอมอัปเดตเองเหมือนมือถือ — ทำตอนมือถือไม่ได้ส่งเสียง (ไมค์ไม่ตัดกลางคัน) · ลองรุ่นละครั้ง ไม่สำเร็จเหลือปุ่มให้กดเอง
            if (bannerMode == "update")
            {
                var a0 = eng.Active; bool sendingNow = a0 != null && !a0.Muted && !a0.Paused;
                if (sendingNow) SetText(bannerText, T("มีเวอร์ชันใหม่ v" + upd + " — จะอัปเดตเองตอนมือถือหยุดส่งเสียง (หรือกดปุ่มเพื่ออัปเดตตอนนี้)", "New version v" + upd + " — updates by itself when the phone stops sending (or click to update now)"), Theme.GreenDark);
                else if (autoUpdTried != upd && bannerBtn.Enabled && tick > 20) { autoUpdTried = upd; DoUpdate(true); }
            }
            bannerText.BackColor = banner.Fill; bannerBtn.BackColor = banner.Fill; bannerBtn.Accent = bannerMode == "update" ? Theme.Green : Theme.Amber;
            Relayout(bannerMode != null);

            if (updMsg.Text != "" && DateTime.Now > updMsgUntil) updMsg.Text = "";
            // หัว: สถานะเน็ต
            if (eng.RelayOk) netPill.Set(T("ออนไลน์", "Online"), Theme.GreenSoft, Theme.GreenDark, Theme.Green);
            else netPill.Set(T("ไม่มีเน็ต — ต่อได้เฉพาะ Wi-Fi / สาย USB", "Offline — Wi-Fi / USB only"), Theme.AmberSoft, Theme.Amber, Color.FromArgb(245, 158, 11));
            // ข้อความผลเช็กอัปเดตอยู่ระหว่างป้ายเน็ตกับปุ่มภาษา ไม่ทับกัน
            int ux = netPill.Right + 8; if (updMsg.Left != ux) { updMsg.Left = ux; updMsg.Width = Math.Max(40, langBtn.Left - 8 - ux); }

            // สถานะ
            var a = eng.Active;
            int state = a == null ? 0 : (a.Muted || a.Paused) ? 2 : 1;
            if (state != stState) { stState = state; ring.Invalidate(); }
            Color rc = state == 1 ? Theme.Live : state == 2 ? Theme.Pause : Theme.Idle;
            if (a != null)
            {
                string via = a.Via == "usb" ? T("สาย USB", "USB cable") : a.Via == "hotspot" ? T("ฮอตสปอตมือถือ", "Phone hotspot") : (a.Via == "net" || !a.Link.Local) ? T("อินเทอร์เน็ต", "Internet") : "Wi-Fi";
                SetText(kicker, a.Paused ? T("พักไว้ชั่วคราว", "Paused") : a.Muted ? T("ปิดเสียงชั่วคราว", "Muted") : T("กำลังรับเสียง", "Receiving"), rc);
                SetText(stTitle, a.Paused ? T("มือถือใช้ไมค์กับแอปอื่นอยู่", "The phone's mic is busy with another app") : a.Muted ? T("มือถือปิดเสียงไว้", "The phone is muted") : a.PhoneName, Color.White);
                SetText(stSub, !cable ? T("⚠ ยังไม่มีไมค์เสมือน — เสียงยังไม่เข้าคอม กด \"ติดตั้งให้เลย\" ด้านบน", "⚠ No virtual mic yet — sound isn't reaching the PC. Click \"Install now\" above")
                    : a.Paused ? T(a.PhoneName + " · แอปนั้นเลิกใช้แล้ว จะส่งต่อเอง", a.PhoneName + " · resumes when that app is done")
                    : a.Muted ? a.PhoneName : T("ทุกโปรแกรมในคอมได้ยินเสียงนี้ (Zoom, Discord, เว็บ, พิมพ์ด้วยเสียง)", "Every app on this PC hears it (Zoom, Discord, web, voice typing)"), Color.FromArgb(190, 215, 215));
                viaPill.Set(via, Color.FromArgb(40, 70, 75), Color.FromArgb(220, 235, 235), Color.Empty);
                viaPill.Visible = true; viaPill.Location = new Point(hero.Width - 16 - viaPill.Width, 8); viaPill.BringToFront();
                tray.Icon = state == 1 ? icoOn : icoPause; tray.Text = Trunc("PhoneMic v" + Proto.Version + ": " + a.PhoneName, 60);
            }
            else
            {
                SetText(kicker, T("พร้อมใช้งาน", "Ready"), rc);
                SetText(stTitle, T("รอมือถือ", "Waiting for a phone"), Color.White);
                SetText(stSub, T("เปิดแอป PhoneMic ในมือถือ แล้วแตะปุ่มไมค์ · ต่อได้ทั้ง Wi-Fi, สาย USB, คนละที่", "Open PhoneMic on the phone and tap the mic"), Color.FromArgb(190, 215, 215));
                viaPill.Visible = false;
                tray.Icon = icoIdle; tray.Text = "PhoneMic v" + Proto.Version + ": " + T("รอมือถือ", "waiting for a phone");
            }
            meter.Bar = rc; meter.Active = state == 1;
            meter.Push(state == 1 ? eng.Level : 0);

            // QR + รหัส
            string q = eng.QrText();
            if (q != lastQr) { lastQr = q; var old = qr.Image; qr.Image = QrBitmap(q, 8); if (old != null) old.Dispose(); }
            string c = eng.Code;
            codeBox.Code = c ?? "";
            if (c != null) { var left = eng.CodeExpiry - DateTime.Now; if (left.TotalSeconds < 0) left = TimeSpan.Zero; codeSub.Text = T("เปลี่ยนเองใน ", "Changes in ") + (int)left.TotalMinutes + ":" + left.Seconds.ToString("00"); }
            else codeSub.Text = eng.CodeError ?? T("กำลังขอรหัส", "Getting a code");
            nameText.Text = T("ชื่อคอม  ", "PC name  ") + eng.S.name;

            string ps = Json.Serialize(eng.S.phones) + (a == null ? "" : a.PhoneId + a.Paused);
            if (ps != lastPhones) { lastPhones = ps; FillPhones(); }

            // v2.9: ไมค์หลักสลับเอง — ส่งเสียงอยู่ = ไมค์มือถือ, ไม่ได้ส่ง = ไมค์ปกติของคอม
            bool sending = a != null && !a.Muted && !a.Paused;
            AutoMic(sending);
            if (!cable) SetText(micState, T("ยังไม่มีไมค์เสมือน", "No virtual mic yet"), Theme.Faint);
            else if (eng.S.normalMic == "cable") SetText(micState, T("ไมค์มือถือตลอด (ไม่สลับ)", "Phone mic always (no switching)"), Theme.Soft);
            else if (isDefault && !sending && noOtherMic) SetText(micState, T("✓ ไมค์มือถือ (คอมไม่มีไมค์ตัวอื่น)", "✓ Phone mic (no other mic on this PC)"), Theme.GreenDark);
            else if (isDefault) SetText(micState, sending ? T("✓ ไมค์มือถือ (ตอนส่งเสียง)", "✓ Phone mic (while sending)") : T("ไมค์มือถือ — กำลังคืนไมค์ปกติ", "Phone mic — switching back"), Theme.GreenDark);
            else SetText(micState, T("ปกติ: ", "Normally: ") + normalName, Theme.Soft);
            micBtn.Visible = cable;
            micState.Width = micBtn.Visible ? 334 - 68 : 334; micState.Left = (micBtn.Visible ? micBtn.Left - 4 : LW - 16) - micState.Width;
            if (brPending) SetText(brState, T("ปิด " + (brNeed == "" ? "เบราว์เซอร์" : brNeed) + " แล้วแก้ให้เอง", "Close " + (brNeed == "" ? "the browser" : brNeed) + " and it's fixed"), Theme.Amber);
            else if (brNeed == "") SetText(brState, T("✓ ไมค์มือถือ", "✓ Phone mic"), Theme.GreenDark);
            else SetText(brState, brNeed + T(" ใช้ ", " uses ") + ShortMic(brMic), Theme.Amber);
            brBtn.Visible = brNeed != "" && !brPending;
            brState.Width = brBtn.Visible ? 300 - 68 : 300; brState.Left = (brBtn.Visible ? brBtn.Left - 4 : LW - 16) - brState.Width;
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
                    if (ok && leak && !toldGuard) { toldGuard = true; tray.ShowBalloonTip(5000, Program.AppName, T("ลำโพงปิดอยู่ เลยกันเสียงคอมไม่ให้เข้าไมค์ให้แล้ว · เปิดลำโพงเมื่อไหร่ เสียงกลับไปเอง", "Your speaker is off, so PC sound is being kept out of the mic. It goes back when the speaker is on."), ToolTipIcon.Info); }
                }
                if (guard.Leaking && !toldLeak) { toldLeak = true; eng.Log("ลำโพงหลัก: ไม่มีลำโพงตัวอื่น เสียงคอมจะเข้าไมค์"); tray.ShowBalloonTip(5000, Program.AppName, T("คอมไม่มีลำโพงตัวอื่น เสียงวิดีโอ/เพลงจะเข้าไมค์ด้วย · หยุดวิดีโอหรือต่อลำโพงก่อนพูด", "This PC has no other speaker, so its sound goes into the mic. Pause it or connect a speaker first."), ToolTipIcon.Warning); }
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
                want = micWantCable && (DateTime.Now - notSendingSince).TotalSeconds < 5;
            }
            bool changed = want != micWantCable; micWantCable = want;
            if (!changed && tick - lastMicApply < 10) return; // เช็กซ้ำทุก ~3 วิ เผื่อ Windows/คนเปลี่ยนเอง
            lastMicApply = tick;
            try
            {
                var cab = AudioDevices.Find(AudioDevices.Capture, AudioDevices.CableOut); if (cab == null) return;
                string cur = AudioDevices.DefaultId(AudioDevices.Capture);
                var norm = AudioDevices.NormalMic(eng.S.normalMic);
                normalName = norm == null ? L.T("ไม่มีไมค์ตัวอื่น", "no other mic") : norm.Name;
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
            var m = new ContextMenuStrip();
            var head = new ToolStripMenuItem(T("ไมค์ตอนมือถือไม่ได้ส่งเสียง:", "Mic when the phone isn't sending:")) { Enabled = false }; m.Items.Add(head);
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
            var always = new ToolStripMenuItem(T("ใช้ไมค์มือถือตลอด (ไม่สลับ — แบบเดิม)", "Always use the phone mic (no switching — old way)")) { Checked = eng.S.normalMic == "cable" };
            always.Click += (s, e) => { eng.S.normalMic = eng.S.normalMic == "cable" ? "" : "cable"; eng.Save(); micWantCable = !micWantCable; lastMicApply = -100; };
            m.Items.Add(always);
            MenuColors.Style(m);
            m.Show(micBtn, new Point(0, micBtn.Height));
        }
        static string ShortMic(string m) { if (string.IsNullOrEmpty(m)) return L.T("ไมค์ตัวอื่น", "another mic"); int i = m.IndexOf(" ("); if (i > 0) m = m.Substring(0, i); return m; } // v2.14 ไม่ตัดชื่อเป็น "…" (ช่องข้อความย่อตัวหนังสือเอง)
        static string Trunc(string s, int n) { return s.Length > n ? s.Substring(0, n) : s; }

        void FillPhones()
        {
            int keepY = -phoneList.AutoScrollPosition.Y; // v2.2: สร้างรายชื่อใหม่แล้วอยู่ที่เดิม ไม่เด้งขึ้นบน
            phoneList.SuspendLayout();
            foreach (Control old in phoneList.Controls.Cast<Control>().ToArray()) old.Dispose();
            phoneList.Controls.Clear();
            var act = eng.Active;
            if (eng.S.phones.Count == 0)
                phoneList.Controls.Add(new Label { Text = T("ยังไม่มี — ต่อครั้งแรกแล้วจะขึ้นที่นี่", "None yet — phones show up here after they connect"), AutoSize = true, Font = Theme.F(9f), ForeColor = Theme.Faint, BackColor = Theme.Card, Margin = new Padding(8, 6, 0, 0) });
            int rw = phoneList.Width - (eng.S.phones.Count > 2 ? 22 : 4);
            foreach (var p in eng.S.phones.ToArray())
            {
                bool live = act != null && act.PhoneId == p.id;
                Color bg = live ? Theme.RowHi : Theme.Card;
                var row = new Card { Size = new Size(rw, 34), Radius = 8, Fill = bg, Line = Color.Empty, BackColor = Theme.Card, Margin = new Padding(0, 1, 0, 1) };
                Color dotC = live ? (act.Paused || act.Muted ? Theme.Pause : Color.FromArgb(16, 185, 129)) : Theme.Border;
                var dot = new Panel { Location = new Point(10, 13), Size = new Size(8, 8), BackColor = bg };
                dot.Paint += (s, e) => { Theme.Smooth(e.Graphics); using (var b = new SolidBrush(dotC)) e.Graphics.FillEllipse(b, 0, 0, 7, 7); };
                row.Controls.Add(dot);
                var nm = Lbl(row, p.name, Theme.F(9.5f, FontStyle.Bold), Theme.Ink, 26, 6, 10, 22); nm.AutoSize = true; nm.AutoEllipsis = false;
                if (nm.Width > rw - 200) { nm.AutoSize = false; nm.Width = rw - 200; nm.AutoEllipsis = true; }
                string st = live ? (act.Paused ? T("พักไว้ — แอปอื่นใช้ไมค์", "Paused — mic busy") : act.Muted ? T("ปิดเสียงอยู่", "Muted") : T("กำลังใช้", "In use")) : T("ใช้ล่าสุด ", "Last used ") + p.last;
                Lbl(row, st, Theme.F(8f), live ? (act.Paused || act.Muted ? Theme.Amber : Theme.GreenDark) : Theme.Faint, nm.Right + 6, 6, rw - nm.Right - 44, 22);
                string id = p.id, name = p.name;
                var more = Btn(row, "", BtnKind.Link, rw - 32, 3, 28, 28, null);
                more.Glyph = "more"; more.Fore = Theme.Faint;
                more.Click += (s, e) => {
                    var m = new ContextMenuStrip();
                    m.Items.Add(T("ลบ \"" + name + "\" ออก", "Remove \"" + name + "\""), null, (s2, e2) => {
                        if (MessageBox.Show(T("ลบ \"" + name + "\" ออก?\nมือถือเครื่องนี้จะใช้เป็นไมค์ไม่ได้ จนกว่าจะกดอนุญาตใหม่", "Remove \"" + name + "\"?\nThis phone can't be used as a mic until you allow it again"), Program.AppName, MessageBoxButtons.YesNo) == DialogResult.Yes) eng.RemovePhone(id);
                    });
                    MenuColors.Style(m); m.Show(more, new Point(0, more.Height));
                };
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

        void ZoomQr()
        {
            var scr = Screen.FromControl(this).WorkingArea;
            int size = Math.Min(scr.Width, scr.Height) - 120;
            using (var f = new Form { FormBorderStyle = FormBorderStyle.None, StartPosition = FormStartPosition.CenterScreen, BackColor = Color.White, Size = new Size(size, size + 60), TopMost = true, ShowInTaskbar = false, KeyPreview = true })
            {
                var pb = new PictureBox { Image = QrBitmap(eng.QrText(), 16), SizeMode = PictureBoxSizeMode.Zoom, Location = new Point(20, 20), Size = new Size(size - 40, size - 40), Cursor = Cursors.Hand };
                var l = new Label { Text = T("ส่องด้วยแอป PhoneMic (สแกน QR) · คลิกที่ไหนก็ได้เพื่อปิด", "Scan with the PhoneMic app · click anywhere to close"), Font = Theme.F(12f, FontStyle.Bold), ForeColor = Color.FromArgb(15, 23, 42), TextAlign = ContentAlignment.MiddleCenter, Location = new Point(0, size - 10), Size = new Size(size, 50) };
                f.Controls.Add(pb); f.Controls.Add(l);
                EventHandler close = (s, e) => f.Close();
                pb.Click += close; l.Click += close; f.Click += close; f.KeyDown += (s, e) => f.Close(); f.Deactivate += close;
                f.ShowDialog(this);
                pb.Image.Dispose();
            }
        }

        bool Ask(string name)
        {
            ShowMe();
            using (var f = new Form { Text = Program.AppName, FormBorderStyle = FormBorderStyle.FixedDialog, StartPosition = FormStartPosition.CenterScreen, TopMost = true, ClientSize = new Size(440, 176), MinimizeBox = false, MaximizeBox = false, BackColor = Theme.Card, Font = Theme.F(9.5f), ShowIcon = false })
            {
                f.HandleCreated += (s, e) => Theme.TitleBar(f.Handle);
                var ic = new Panel { Location = new Point(20, 20), Size = new Size(40, 40), BackColor = Theme.Card };
                ic.Paint += (s, e) => MicGlyph.Draw(e.Graphics, new RectangleF(0, 0, 39, 39), Color.FromArgb(22, 163, 74));
                var l = new Label { Text = T("\"" + name + "\" ขอใช้เป็นไมค์ของคอมนี้", "\"" + name + "\" wants to be this PC's mic"), Location = new Point(74, 16), Size = new Size(350, 48), Font = Theme.F(12f, FontStyle.Bold), ForeColor = Theme.Ink, BackColor = Theme.Card, UseMnemonic = false };
                var t = new Label { Location = new Point(74, 66), Size = new Size(350, 22), Font = Theme.F(9f), ForeColor = Theme.Soft, BackColor = Theme.Card };
                var yes = new FlatBtn { Text = T("อนุญาต", "Allow"), Kind = BtnKind.Primary, Location = new Point(20, 112), Size = new Size(194, 42), BackColor = Theme.Card, Font = Theme.F(10f, FontStyle.Bold) };
                var no = new FlatBtn { Text = T("ไม่อนุญาต", "Don't allow"), Kind = BtnKind.Ghost, Location = new Point(226, 112), Size = new Size(194, 42), BackColor = Theme.Card, Font = Theme.F(10f, FontStyle.Bold) };
                yes.Click += (s, e) => { f.DialogResult = DialogResult.Yes; f.Close(); };
                no.Click += (s, e) => { f.DialogResult = DialogResult.No; f.Close(); };
                f.Controls.AddRange(new Control[] { ic, l, t, yes, no });
                int left = 60; Func<string> msg = () => T("ถ้าไม่ตอบภายใน " + left + " วินาที = ไม่อนุญาต", "No answer in " + left + " seconds = don't allow"); t.Text = msg();
                var tm = new System.Windows.Forms.Timer { Interval = 1000 };
                tm.Tick += (s, e) => { left--; t.Text = msg(); if (left <= 0) { f.DialogResult = DialogResult.No; f.Close(); } };
                tm.Start();
                var r = f.ShowDialog(this); tm.Stop();
                return r == DialogResult.Yes;
            }
        }

        void Rename()
        {
            using (var f = new Form { Text = T("เปลี่ยนชื่อคอม", "Rename this PC"), FormBorderStyle = FormBorderStyle.FixedDialog, StartPosition = FormStartPosition.CenterParent, ClientSize = new Size(380, 140), MinimizeBox = false, MaximizeBox = false, BackColor = Theme.Card, Font = Theme.F(10f), ShowIcon = false })
            {
                f.HandleCreated += (s, e) => Theme.TitleBar(f.Handle);
                var l = new Label { Text = T("ชื่อนี้จะขึ้นในแอปมือถือ", "This name shows in the phone app"), Location = new Point(18, 12), Size = new Size(344, 22), ForeColor = Theme.Soft, BackColor = Theme.Card };
                var tb = new TextBox { Text = eng.S.name, Location = new Point(18, 38), Size = new Size(344, 30), MaxLength = 40, Font = Theme.F(11f), BackColor = Theme.Gray, ForeColor = Theme.Ink, BorderStyle = BorderStyle.FixedSingle };
                var ok = new FlatBtn { Text = T("บันทึก", "Save"), Kind = BtnKind.Primary, Location = new Point(18, 84), Size = new Size(168, 38), BackColor = Theme.Card };
                var cancel = new FlatBtn { Text = T("ยกเลิก", "Cancel"), Kind = BtnKind.Ghost, Location = new Point(194, 84), Size = new Size(168, 38), BackColor = Theme.Card };
                ok.Click += (s, e) => { f.DialogResult = DialogResult.OK; f.Close(); };
                cancel.Click += (s, e) => { f.DialogResult = DialogResult.Cancel; f.Close(); };
                f.Controls.AddRange(new Control[] { l, tb, ok, cancel });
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
            if (TestNoRealUpdate) { TestLastUpdate = (auto ? "auto " : "click ") + ver; return; } // ชุดทดสอบ: ไม่โหลดจริง
            RunBusy(T("กำลังโหลดรุ่นใหม่ v" + ver + " — เสร็จแล้วติดตั้งให้เอง", "Downloading v" + ver + " — it installs by itself when done"), () => { path = Installer.Download(ver); return path == null ? T("โหลดไม่สำเร็จ ลองใหม่อีกครั้ง", "Download failed — try again") : null; }, err =>
            {
                if (err != null) { if (auto) SetText(bannerText, T("อัปเดตเองไม่สำเร็จ (เน็ต?) — กดปุ่มเพื่อลองอีกครั้ง", "Automatic update failed (internet?) — click to try again"), Theme.Amber); else MessageBox.Show(err, Program.AppName); return; }
                reallyClose = true; eng.Stop(); player.Stop(); tray.Visible = false;
                Process.Start(path, auto && !Visible ? "/autoupdated" : "/updated");
                Environment.Exit(0);
            });
        }

        void DoInstall()
        {
            bannerText.Text = T("กำลังติดตั้ง ถ้า Windows ถาม ให้กด Yes (ไม่ถึง 1 นาที)", "Installing — click Yes if Windows asks (under a minute)");
            RunBusy(T("กำลังติดตั้ง — ถ้า Windows ถาม ให้กด Yes", "Installing — click Yes if Windows asks"), Installer.Install, err =>
            {
                if (err == "REBOOT")
                {
                    Installer.AutoStart = true;
                    if (MessageBox.Show(T("ติดตั้งไมค์เสมือนแล้ว แต่ Windows ต้องรีสตาร์ท 1 ครั้งถึงจะใช้ได้\nรีสตาร์ทเลยไหม?", "The virtual mic is installed, but Windows needs one restart before it works.\nRestart now?"), Program.AppName, MessageBoxButtons.YesNo) == DialogResult.Yes)
                        Process.Start(new ProcessStartInfo("shutdown", "/r /t 5") { CreateNoWindow = true, UseShellExecute = false });
                    return;
                }
                if (err != null) { MessageBox.Show(err, Program.AppName); return; }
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
            if (MessageBox.Show(T("ถอน PhoneMic ออกจากคอมนี้?\n(ลบโปรแกรม, ไมค์เสมือน, การเปิดเองตอนเปิดคอม — Windows จะถาม Yes 1 ครั้ง)", "Remove PhoneMic from this PC?\n(Removes the app, the virtual mic and start with Windows — Windows asks for Yes once)"), Program.AppName, MessageBoxButtons.YesNo, MessageBoxIcon.Warning) != DialogResult.Yes) return;
            eng.Stop(); player.Stop(); tray.Visible = false;
            Installer.Uninstall();
            MessageBox.Show(T("ถอนการติดตั้งแล้ว (ควรรีสตาร์ทคอม 1 ครั้ง)", "Uninstalled (restart the PC once)"), Program.AppName);
            reallyClose = true; Environment.Exit(0);
        }
    }
}
