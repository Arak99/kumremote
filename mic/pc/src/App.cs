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
            bool tray = args.Length > 0 && args[0] == "/tray";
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
                        Process.Start(Installer.InstalledExe, tray ? "/tray" : "/updated");
                        return 0;
                    }
                    if (err == null) note = "อัปเดตเป็น v" + Proto.Version + " แล้ว";
                }
            }
            catch { }
            if (args.Length > 0 && args[0] == "/updated") note = "อัปเดตเป็น v" + Proto.Version + " แล้ว";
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
                AudioDevices.MakeCableDefaultMic();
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
                catch (System.ComponentModel.Win32Exception) { return "ยังไม่ได้ติดตั้ง — ต้องกด Yes ตอน Windows ถาม"; }
                p.WaitForExit();
                if (p.ExitCode == 2) return "ติดตั้งไม่สำเร็จ ดูรายละเอียดใน " + Path.Combine(Program.Dir, "ติดตั้ง_log.txt");
                if (p.ExitCode == 3) return "REBOOT";
            }
            AutoStart = true;
            try { string id = null; var d = AudioDevices.Find(AudioDevices.Capture, AudioDevices.CableOut); if (d != null) id = d.Id; var act = BrowserMic.ActiveMics(); foreach (var n in BrowserMic.NeedFix(id, act)) BrowserMic.Fix(n.B, id, act); } catch { }
            Shortcut(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Programs), Program.AppName + ".lnk"));
            Shortcut(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), Program.AppName + ".lnk"));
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
            try { File.Delete(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Programs), Program.AppName + ".lnk")); } catch { }
            try { File.Delete(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), Program.AppName + ".lnk")); } catch { }
            Process.Start(new ProcessStartInfo("cmd.exe", "/c timeout /t 3 /nobreak >nul & rmdir /s /q \"" + Program.Dir + "\"") { CreateNoWindow = true, UseShellExecute = false });
        }
    }

    /// <summary>หน้าต่างหลัก (v1.1 ออกแบบใหม่)</summary>
    public class MainForm : Form
    {
        readonly Engine eng; readonly WaveOutPlayer player; readonly NotifyIcon tray; readonly EventWaitHandle showEv;
        readonly System.Windows.Forms.Timer ui = new System.Windows.Forms.Timer();
        public Engine Eng { get { return eng; } }
        Card banner, stCard, phCard, setCard, pairCard; Label bannerText; FlatBtn bannerBtn;
        Panel stIcon; Label stTitle, stSub, stHint; Meter meter; Pill viaPill, netPill, verPill, micPill;
        PictureBox qr; CodeBoxes codeBox; Label codeSub, nameText; FlatBtn newCodeBtn, renameBtn, micBtn;
        FlowLayoutPanel phoneList; Toggle autoT;
        string lastQr, lastPhones, bannerMode, note; bool reallyClose, hiddenStart; Icon icoIdle, icoOn, icoPause;
        int stState = -1;

        const int W = 980, Pad = 24, ColL = 560;

        public MainForm(bool startHidden, EventWaitHandle ev, string updatedNote)
        {
            showEv = ev; hiddenStart = startHidden; note = updatedNote;
            foreach (var ff in FontFamily.Families) if (ff.Name == "Leelawadee UI") Theme.FontName = "Leelawadee UI";
            Text = Program.AppName; Font = Theme.F(10f); BackColor = Theme.Bg;
            FormBorderStyle = FormBorderStyle.FixedSingle; MaximizeBox = false; StartPosition = FormStartPosition.CenterScreen;
            AutoScaleMode = AutoScaleMode.Dpi; DoubleBuffered = true;
            int ts = Math.Max(16, SystemInformation.SmallIconSize.Width); // ขนาดไอคอนมุมขวาล่างจริงของจอนี้
            icoIdle = MicGlyph.MakeIcon(Color.FromArgb(120, 125, 135), ts); icoOn = MicGlyph.MakeIcon(Theme.Green, ts); icoPause = MicGlyph.MakeIcon(Color.FromArgb(217, 119, 6), ts);
            Icon = MicGlyph.MakeIcon(Theme.Green, 32);

            eng = new Engine(Program.Dir);
            player = new WaveOutPlayer(eng.Jb);
            eng.AskApprove = name => (bool)Invoke(new Func<bool>(() => Ask(name)));
            Build();
            tray = new NotifyIcon { Icon = icoIdle, Text = Program.AppName, Visible = true };
            var menu = new ContextMenuStrip();
            menu.Items.Add("เปิดหน้าต่าง PhoneMic", null, (s, e) => ShowMe());
            menu.Items.Add("ปิดโปรแกรม (มือถือจะต่อไม่ได้)", null, (s, e) => {
                if (MessageBox.Show("ปิดโปรแกรมแล้วมือถือจะใช้เป็นไมค์ไม่ได้จนกว่าจะเปิดใหม่\nปิดเลยไหม?", Program.AppName, MessageBoxButtons.YesNo, MessageBoxIcon.Question) == DialogResult.Yes) { reallyClose = true; Close(); }
            });
            menu.Items.Add(new ToolStripSeparator());
            menu.Items.Add("ถอนการติดตั้ง…", null, (s, e) => DoUninstall());
            tray.ContextMenuStrip = menu;
            tray.MouseClick += (s, e) => { if (e.Button == MouseButtons.Left) ShowMe(); };
            tray.BalloonTipClicked += (s, e) => ShowMe();

            eng.Start(); player.Start();
            if (showEv != null) { var t = new Thread(() => { while (true) { showEv.WaitOne(); try { BeginInvoke(new Action(ShowMe)); } catch { } } }); t.IsBackground = true; t.Start(); }
            ui.Interval = 50; ui.Tick += (s, e) => Refresh2(); ui.Start();
            if (note != null) Shown += (s, e) => tray.ShowBalloonTip(4000, Program.AppName, note, ToolTipIcon.Info);
            Refresh2();
        }

        protected override void SetVisibleCore(bool value)
        {
            if (hiddenStart && !IsHandleCreated) { CreateHandle(); value = false; hiddenStart = false; }
            base.SetVisibleCore(value);
        }
        void ShowMe() { Show(); if (WindowState == FormWindowState.Minimized) WindowState = FormWindowState.Normal; WindowState = FormWindowState.Normal; Activate(); BringToFront(); eng.CheckUpdateSoon(); }
        protected override void OnActivated(EventArgs e) { base.OnActivated(e); if (eng != null) eng.CheckUpdateSoon(); }

        // กด X หรือ ย่อ (_) = ย่อหน้าต่างลงไปซ่อนที่ไอคอนมุมขวาล่าง (โปรแกรมยังทำงาน) · ปิดจริงได้ที่คลิกขวาไอคอน
        bool toldHidden;
        void HideToTray()
        {
            if (WindowState != FormWindowState.Minimized) WindowState = FormWindowState.Minimized; // ให้เห็นหน้าต่างหดลง
            var t = new System.Windows.Forms.Timer { Interval = 300 };
            t.Tick += (s, e) => { t.Stop(); t.Dispose(); Hide(); };
            t.Start();
            if (!toldHidden) { toldHidden = true; tray.ShowBalloonTip(4000, Program.AppName, "ซ่อนไว้ที่ไอคอนไมค์มุมขวาล่าง — ยังทำงานอยู่ มือถือต่อได้ตามปกติ", ToolTipIcon.Info); }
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
            if (WindowState == FormWindowState.Minimized && Visible && tray != null) HideToTray();
        }
        protected override void OnFormClosing(FormClosingEventArgs e)
        {
            if (!reallyClose && e.CloseReason == CloseReason.UserClosing)
            {
                e.Cancel = true; HideToTray();
                return;
            }
            eng.Stop(); player.Stop(); tray.Visible = false; base.OnFormClosing(e);
        }

        // ---------- ชิ้นส่วนช่วยสร้าง ----------
        static Label Lbl(Control parent, string t, Font f, Color c, int x, int y, int w, int h, ContentAlignment al = ContentAlignment.TopLeft)
        {
            // ภาษาไทยมีสระ/วรรณยุกต์เหนือบรรทัด → เผื่อที่บน-ล่าง และจัดกลางแนวตั้งสำหรับบรรทัดเดียว
            if (h <= 34 && al == ContentAlignment.TopLeft) al = ContentAlignment.MiddleLeft;
            var l = new Label { Text = t, Font = f, ForeColor = c, Location = new Point(x, y - 3), Size = new Size(w, h + 6), TextAlign = al, AutoEllipsis = true };
            var card = parent as Card; l.BackColor = card != null ? card.Fill : parent.BackColor;
            parent.Controls.Add(l); return l;
        }
        static FlatBtn Btn(Control parent, string t, BtnKind k, int x, int y, int w, int h, EventHandler click)
        {
            var b = new FlatBtn { Text = t, Kind = k, Location = new Point(x, y), Size = new Size(w, h) };
            var card = parent as Card; b.BackColor = card != null ? card.Fill : parent.BackColor;
            if (k == BtnKind.Link) b.Font = Theme.F(10f, FontStyle.Bold);
            b.Click += click; parent.Controls.Add(b); return b;
        }
        static Card NewCard(Control parent, int x, int y, int w, int h)
        {
            var c = new Card { Location = new Point(x, y), Size = new Size(w, h) }; c.BackColor = parent.BackColor; parent.Controls.Add(c); return c;
        }

        void Build()
        {
            // หัว
            var logo = new Panel { Location = new Point(Pad, 18), Size = new Size(40, 40), BackColor = Theme.Bg };
            logo.Paint += (s, e) => MicGlyph.Draw(e.Graphics, new RectangleF(0, 0, 39, 39), Theme.Green);
            Controls.Add(logo);
            Lbl(this, "PhoneMic", Theme.F(18f, FontStyle.Bold), Theme.Ink, Pad + 50, 12, 150, 34);
            Lbl(this, "ใช้มือถือเป็นไมโครโฟนของคอมเครื่องนี้", Theme.F(9.5f), Theme.Soft, Pad + 52, 46, 420, 20);
            verPill = new Pill { Location = new Point(Pad + 204, 20), BackColor = Theme.Bg }; verPill.Set("v" + Proto.Version, Theme.Gray, Theme.Soft, Color.Empty); Controls.Add(verPill);
            netPill = new Pill { BackColor = Theme.Bg }; Controls.Add(netPill);
            updBtn = Btn(this, "เช็กอัปเดต", BtnKind.Link, Pad + 262, 20, 96, 28, (s, e) => CheckUpdateClick());
            updMsg = Lbl(this, "", Theme.F(9f, FontStyle.Bold), Theme.GreenDark, Pad + 362, 24, 260, 20);

            // แถบแจ้ง (ติดตั้ง/อัปเดต)
            banner = NewCard(this, Pad, 76, W - Pad * 2, 60); banner.Fill = Theme.AmberSoft; banner.Line = Color.FromArgb(253, 230, 138);
            bannerText = Lbl(banner, "", Theme.F(10.5f, FontStyle.Bold), Theme.Amber, 18, 8, W - Pad * 2 - 260, 44, ContentAlignment.MiddleLeft);
            bannerBtn = Btn(banner, "ติดตั้งให้เลย", BtnKind.Primary, W - Pad * 2 - 226, 12, 210, 36, (s, e) => BannerClick());

            int top = 76;
            // ---- ซ้าย: สถานะ ----
            stCard = NewCard(this, Pad, top, ColL - Pad, 214);
            stIcon = new Panel { Location = new Point(22, 22), Size = new Size(56, 56), BackColor = Theme.Card };
            stIcon.Paint += (s, e) => MicGlyph.Draw(e.Graphics, new RectangleF(0, 0, 55, 55), stState == 1 ? Theme.Green : stState == 2 ? Color.FromArgb(217, 119, 6) : Color.FromArgb(203, 208, 216));
            stCard.Controls.Add(stIcon);
            stTitle = Lbl(stCard, "", Theme.F(15f, FontStyle.Bold), Theme.Ink, 92, 20, ColL - Pad - 110, 32);
            stSub = Lbl(stCard, "", Theme.F(10f), Theme.Soft, 93, 52, ColL - Pad - 230, 24);
            viaPill = new Pill { BackColor = Theme.Card }; stCard.Controls.Add(viaPill);
            meter = new Meter { Location = new Point(22, 96), Size = new Size(ColL - Pad - 44, 56), BackColor = Theme.Card };
            stCard.Controls.Add(meter);
            stHint = Lbl(stCard, "", Theme.F(9.5f), Theme.Soft, 22, 166, ColL - Pad - 44, 40);

            // ---- ซ้าย: มือถือ ----
            phCard = NewCard(this, Pad, top + 230, ColL - Pad, 176);
            Lbl(phCard, "มือถือที่ใช้เป็นไมค์ได้", Theme.F(12f, FontStyle.Bold), Theme.Ink, 22, 16, 300, 26);
            phoneList = new FlowLayoutPanel { Location = new Point(14, 48), Size = new Size(ColL - Pad - 28, 118), AutoScroll = true, FlowDirection = FlowDirection.TopDown, WrapContents = false, BackColor = Theme.Card };
            phCard.Controls.Add(phoneList);

            // ---- ซ้าย: ตั้งค่า ----
            setCard = NewCard(this, Pad, top + 422, ColL - Pad, 160);
            Lbl(setCard, "เปิดเองตอนเปิดคอม", Theme.F(10.5f, FontStyle.Bold), Theme.Ink, 22, 18, 300, 24);
            Lbl(setCard, "ไอคอนไมค์จะอยู่มุมขวาล่าง มือถือต่อได้ทันที", Theme.F(9f), Theme.Soft, 22, 40, 330, 20);
            autoT = new Toggle { Location = new Point(ColL - Pad - 70, 24), BackColor = Theme.Card };
            autoT.Changed += (s, e) => { try { Installer.AutoStart = autoT.Checked; autoOn = autoT.Checked; } catch { } };
            setCard.Controls.Add(autoT);
            Lbl(setCard, "ไมค์หลักของคอม", Theme.F(10.5f, FontStyle.Bold), Theme.Ink, 22, 72, 160, 24);
            micPill = new Pill { Location = new Point(170, 70), BackColor = Theme.Card }; setCard.Controls.Add(micPill);
            Lbl(setCard, "Chrome / Edge", Theme.F(10.5f, FontStyle.Bold), Theme.Ink, 22, 116, 150, 24);
            brPill = new Pill { Location = new Point(170, 114), BackColor = Theme.Card }; setCard.Controls.Add(brPill);
            brBtn = Btn(setCard, "แก้ให้", BtnKind.Primary, ColL - Pad - 132, 110, 110, 34, (s, e) => FixBrowsers());
            micBtn = Btn(setCard, "ตั้งเป็นไมค์หลัก", BtnKind.Secondary, ColL - Pad - 182, 66, 160, 34, (s, e) => { try { AudioDevices.MakeCableDefaultMic(); tick = 0; } catch { } });

            // ---- ขวา: ต่อมือถือ ----
            int rx = ColL + 16, rw = W - rx - Pad;
            pairCard = NewCard(this, rx, top, rw, 582);
            Lbl(pairCard, "ต่อมือถือเครื่องใหม่", Theme.F(12f, FontStyle.Bold), Theme.Ink, 22, 16, rw - 44, 26);
            Lbl(pairCard, "ในแอป PhoneMic บนมือถือ แตะ \"สแกน QR\"", Theme.F(9.5f), Theme.Soft, 22, 42, rw - 44, 20);
            qr = new PictureBox { Size = new Size(236, 236), Location = new Point((rw - 236) / 2, 70), SizeMode = PictureBoxSizeMode.Zoom, BackColor = Color.White, Cursor = Cursors.Hand };
            qr.Click += (s, e) => ZoomQr();
            pairCard.Controls.Add(qr);
            Lbl(pairCard, "คลิกที่ QR เพื่อขยายเต็มจอ", Theme.F(9f), Theme.Faint, 22, 310, rw - 44, 18, ContentAlignment.MiddleCenter);
            Lbl(pairCard, "หรือพิมพ์รหัสนี้ในแอป (ใช้ได้แม้อยู่คนละที่)", Theme.F(9.5f), Theme.Soft, 22, 340, rw - 44, 20);
            codeBox = new CodeBoxes { Location = new Point(22, 366), Size = new Size(rw - 44, 54), BackColor = Theme.Card }; pairCard.Controls.Add(codeBox);
            codeSub = Lbl(pairCard, "", Theme.F(9f), Theme.Soft, 22, 428, rw - 150, 22, ContentAlignment.MiddleLeft);
            newCodeBtn = Btn(pairCard, "รหัสใหม่", BtnKind.Link, rw - 120, 424, 98, 28, (s, e) => { eng.Code = null; eng.NewCode(); });
            var line = new Panel { Location = new Point(22, 462), Size = new Size(rw - 44, 1), BackColor = Theme.Border }; pairCard.Controls.Add(line);
            nameText = Lbl(pairCard, "", Theme.F(10f), Theme.Ink, 22, 474, rw - 150, 22, ContentAlignment.MiddleLeft);
            renameBtn = Btn(pairCard, "เปลี่ยนชื่อ", BtnKind.Link, rw - 120, 470, 98, 28, (s, e) => Rename());
            Lbl(pairCard, "อยู่ Wi-Fi / สาย USB เดียวกัน? แตะชื่อคอมนี้ในแอปได้เลย", Theme.F(9f), Theme.Soft, 22, 502, rw - 44, 20);

            // ---- ปุ่มล่าง ----
            Btn(this, "โหลดแอปมือถือ", BtnKind.Ghost, Pad, top + 598, 150, 38, (s, e) => { try { Process.Start(Program.AppPage); } catch { } });
            Btn(this, "ซ่อนไว้มุมขวาล่าง", BtnKind.Secondary, W - Pad - 190, top + 598, 190, 38, (s, e) => HideToTray());
            Lbl(this, "ปิดโปรแกรมจริง: คลิกขวาที่ไอคอนไมค์มุมขวาล่าง", Theme.F(9f), Theme.Faint, Pad + 166, top + 607, 360, 20);
            ClientSize = new Size(W, top + 598 + 38 + Pad);
        }

        // เลื่อนทุกอย่างลงเมื่อมีแถบแจ้ง
        void Relayout(bool showBanner)
        {
            if (banner.Visible == showBanner && Tag != null) return;
            Tag = 1;
            int shift = showBanner ? 72 : 0;
            banner.Visible = showBanner;
            foreach (Control c in Controls)
            {
                if (c == banner || c.Top < 70) continue;
                if (c.Tag == null) c.Tag = c.Top;
                c.Top = (int)c.Tag + shift;
            }
            ClientSize = new Size(W, 76 + 598 + 38 + Pad + shift);
        }

        FlatBtn updBtn; Label updMsg; DateTime updMsgUntil;
        void CheckUpdateClick()
        {
            updBtn.Enabled = false; updBtn.Text = "กำลังเช็ก…"; updMsg.Text = "";
            string v = null; var th = new Thread(() => { v = eng.CheckNow(); }); th.Start();
            while (th.IsAlive) { Application.DoEvents(); Thread.Sleep(30); }
            updBtn.Enabled = true; updBtn.Text = "เช็กอัปเดต";
            if (v == null) { updMsg.ForeColor = Theme.Amber; updMsg.Text = "เช็กไม่ได้ — ไม่มีเน็ต"; }
            else if (Proto.Newer(v, Proto.Version)) { updMsg.ForeColor = Theme.Blue; updMsg.Text = "มีรุ่นใหม่ v" + v + " — กดปุ่มฟ้าด้านล่าง"; }
            else { updMsg.ForeColor = Theme.GreenDark; updMsg.Text = "✓ เป็นรุ่นล่าสุดแล้ว (v" + Proto.Version + ")"; }
            updMsgUntil = DateTime.Now.AddSeconds(8); tick = 0;
        }
        int tick; bool cable, installed, isDefault, autoOn, brPending; string brNeed = "";
        Pill brPill; FlatBtn brBtn;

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
                MessageBox.Show(string.Join(" และ ", still.ToArray()) + " เปิดอยู่ — ปิดหน้าต่าง " + string.Join("/", still.ToArray()) + " ให้หมดก่อน แล้วโปรแกรมจะแก้ให้เองทันที (ไม่ต้องกดอีก)", Program.AppName);
            }
            else if (fixedN > 0) tray.ShowBalloonTip(4000, Program.AppName, "เรียบร้อย — Chrome / Edge จะใช้ไมค์มือถือ (เปิดใหม่ได้เลย)", ToolTipIcon.Info);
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
                    if (!any) { brPending = false; if (fixedN > 0) tray.ShowBalloonTip(4000, Program.AppName, "เรียบร้อย — Chrome / Edge จะใช้ไมค์มือถือ (เปิดใหม่ได้เลย)", ToolTipIcon.Info); need = BrowserMic.NeedFix(id, act); }
                }
            }
            var names = new List<string>(); string mic = null;
            foreach (var n in need) { names.Add(n.B.Name); if (mic == null) mic = n.Mic; }
            brNeed = string.Join(" + ", names.ToArray()); brMic = mic;
            try { string desc = BrowserMic.Describe(id); if (desc != brLastDesc) { brLastDesc = desc; eng.Log("เบราว์เซอร์: " + desc); } } catch { }
        }
        string brMic;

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
            if (tick % 60 == 1) { try { CheckBrowsers(); } catch { } }
            string upd = eng.LatestVersion;
            if (!installed) { bannerMode = "install"; bannerText.Text = !cable ? "ยังไม่ได้ติดตั้งไมค์เสมือนบนคอมนี้ (ครั้งเดียว ใช้ฟรี) — กดปุ่มแล้ว Windows จะถามให้กด Yes 1 ครั้ง" : "ติดตั้งให้ครบอีกนิด (เปิดทางให้มือถือเชื่อมเข้ามา + เปิดเองตอนเปิดคอม) — Windows จะถาม Yes 1 ครั้ง"; if (bannerBtn.Enabled) bannerBtn.Text = "ติดตั้งให้เลย"; banner.Fill = Theme.AmberSoft; banner.Line = Color.FromArgb(253, 230, 138); bannerText.ForeColor = Theme.Amber; }
            else if (Proto.Newer(upd, Proto.Version)) { bannerMode = "update"; bannerText.Text = "มีเวอร์ชันใหม่ v" + upd + " (ตอนนี้ v" + Proto.Version + ") — กดปุ่มเดียว ไม่ต้องกด Yes"; if (bannerBtn.Enabled) bannerBtn.Text = "อัปเดตเลย"; banner.Fill = Theme.BlueSoft; banner.Line = Color.FromArgb(191, 219, 254); bannerText.ForeColor = Color.FromArgb(30, 64, 175); }
            else bannerMode = null;
            bannerText.BackColor = banner.Fill; bannerBtn.BackColor = banner.Fill; bannerBtn.Accent = bannerMode == "update" ? Theme.Blue : Theme.Green;
            Relayout(bannerMode != null);

            if (updMsg.Text != "" && DateTime.Now > updMsgUntil) updMsg.Text = "";
            // หัว: สถานะเน็ต
            if (eng.RelayOk) netPill.Set("ออนไลน์ — มือถือต่อได้จากทุกที่", Theme.GreenSoft, Theme.GreenDark, Theme.Green);
            else netPill.Set("ไม่มีเน็ต — ต่อได้เฉพาะ Wi-Fi / สาย USB เดียวกัน", Theme.AmberSoft, Theme.Amber, Color.FromArgb(245, 158, 11));
            netPill.Location = new Point(W - Pad - netPill.Width, 24);

            // สถานะ
            var a = eng.Active;
            int state = a == null ? 0 : (a.Muted || a.Paused) ? 2 : 1;
            if (state != stState) { stState = state; stIcon.Invalidate(); }
            if (a != null)
            {
                string via = a.Via == "usb" ? "สาย USB" : a.Via == "hotspot" ? "ฮอตสปอตมือถือ" : (a.Via == "net" || !a.Link.Local) ? "อินเทอร์เน็ต" : "Wi-Fi";
                stTitle.Text = a.Paused ? "พักไว้ — มือถือใช้ไมค์กับแอปอื่นอยู่" : a.Muted ? "มือถือปิดเสียงชั่วคราว" : "กำลังรับเสียงจากมือถือ";
                stTitle.ForeColor = state == 1 ? Theme.GreenDark : Theme.Amber;
                stSub.Text = a.PhoneName;
                viaPill.Set("ทาง " + via, state == 1 ? Theme.GreenSoft : Theme.AmberSoft, state == 1 ? Theme.GreenDark : Theme.Amber, Color.Empty);
                viaPill.Visible = true; viaPill.Location = new Point(stCard.Width - 22 - viaPill.Width, 52);
                stHint.Text = cable ? "ทุกโปรแกรมในคอมได้ยินเสียงนี้ (Zoom, Discord, เว็บ, อัดเสียง, พิมพ์ด้วยเสียง) — ไม่ต้องตั้งค่าอะไรเพิ่ม"
                                    : "⚠️ ยังไม่มีไมค์เสมือน — เสียงยังไม่เข้าคอม กด \"ติดตั้งให้เลย\" ด้านบน";
                tray.Icon = state == 1 ? icoOn : icoPause; tray.Text = Trunc("PhoneMic: " + a.PhoneName, 60);
            }
            else
            {
                stTitle.Text = "รอมือถือ"; stTitle.ForeColor = Theme.Ink;
                stSub.Text = "เปิดแอป PhoneMic ในมือถือ แล้วแตะ \"เปิดไมค์ให้คอม\"";
                viaPill.Visible = false;
                stHint.Text = "ต่อได้ทั้ง Wi-Fi, สาย USB, ฮอตสปอตมือถือ หรืออยู่คนละที่ผ่านอินเทอร์เน็ต — แอปเลือกทางที่ดีที่สุดเอง";
                tray.Icon = icoIdle; tray.Text = "PhoneMic: รอมือถือ";
            }
            meter.Active = state == 1;
            meter.Push(state == 1 ? eng.Level : 0);

            // QR + รหัส
            string q = eng.QrText();
            if (q != lastQr) { lastQr = q; var old = qr.Image; qr.Image = QrBitmap(q, 8); if (old != null) old.Dispose(); }
            string c = eng.Code;
            codeBox.Code = c ?? "";
            if (c != null) { var left = eng.CodeExpiry - DateTime.Now; if (left.TotalSeconds < 0) left = TimeSpan.Zero; codeSub.Text = "รหัสนี้ใช้ได้อีก " + (int)left.TotalMinutes + ":" + left.Seconds.ToString("00") + " นาที (เปลี่ยนเอง)"; }
            else codeSub.Text = eng.CodeError ?? "กำลังขอรหัส…";
            nameText.Text = "ชื่อคอมนี้:  " + eng.S.name;

            string ps = Json.Serialize(eng.S.phones) + (a == null ? "" : a.PhoneId);
            if (ps != lastPhones) { lastPhones = ps; FillPhones(); }

            bool def = isDefault;
            if (!cable) micPill.Set("ยังไม่มีไมค์เสมือน", Theme.Gray, Theme.Soft, Color.Empty);
            else if (def) micPill.Set("✓ ไมค์มือถือ", Theme.GreenSoft, Theme.GreenDark, Color.Empty);
            else micPill.Set("ยังเป็นไมค์ตัวอื่น", Theme.AmberSoft, Theme.Amber, Color.Empty);
            micBtn.Visible = cable && !def;
            if (brPending) brPill.Set("ปิด " + (brNeed == "" ? "เบราว์เซอร์" : brNeed) + " แล้วแก้ให้เอง", Theme.AmberSoft, Theme.Amber, Color.Empty);
            else if (brNeed == "") brPill.Set("✓ ใช้ไมค์มือถือ", Theme.GreenSoft, Theme.GreenDark, Color.Empty);
            else brPill.Set(brNeed + " ใช้ " + ShortMic(brMic), Theme.AmberSoft, Theme.Amber, Color.Empty);
            brBtn.Visible = brNeed != "" && !brPending;
            autoT.Enabled = installed; if (installed && tick % 20 == 1) autoT.Checked = autoOn;
        }
        static string ShortMic(string m) { if (string.IsNullOrEmpty(m)) return "ไมค์ตัวอื่น"; int i = m.IndexOf(" ("); if (i > 0) m = m.Substring(0, i); return m.Length > 18 ? m.Substring(0, 18) + "…" : m; }
        static string Trunc(string s, int n) { return s.Length > n ? s.Substring(0, n) : s; }

        void FillPhones()
        {
            phoneList.SuspendLayout();
            phoneList.Controls.Clear();
            var act = eng.Active;
            if (eng.S.phones.Count == 0)
                phoneList.Controls.Add(new Label { Text = "ยังไม่มี — ต่อครั้งแรกแล้วจะขึ้นที่นี่", AutoSize = true, Font = Theme.F(9.5f), ForeColor = Theme.Faint, BackColor = Theme.Card, Margin = new Padding(8, 8, 0, 0) });
            foreach (var p in eng.S.phones.ToArray())
            {
                bool live = act != null && act.PhoneId == p.id;
                var row = new Card { Size = new Size(phoneList.Width - 26, 50), Radius = 12, Fill = live ? Theme.GreenSoft : Theme.Gray, Line = Color.Empty, BackColor = Theme.Card, Margin = new Padding(6, 3, 0, 3) };
                Lbl(row, p.name, Theme.F(10.5f, FontStyle.Bold), Theme.Ink, 14, 5, row.Width - 120, 20);
                Lbl(row, live ? "กำลังใช้อยู่" : "ใช้ล่าสุด " + p.last, Theme.F(8.5f), live ? Theme.GreenDark : Theme.Soft, 14, 26, row.Width - 120, 16);
                string id = p.id, nm = p.name;
                Btn(row, "ลบ", BtnKind.Danger, row.Width - 72, 8, 60, 30, (s, e) => {
                    if (MessageBox.Show("ลบ \"" + nm + "\" ออก?\nมือถือเครื่องนี้จะใช้เป็นไมค์ไม่ได้ จนกว่าจะกดอนุญาตใหม่", Program.AppName, MessageBoxButtons.YesNo) == DialogResult.Yes) eng.RemovePhone(id);
                });
                phoneList.Controls.Add(row);
            }
            phoneList.ResumeLayout();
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
                var l = new Label { Text = "ส่องด้วยแอป PhoneMic (สแกน QR) · คลิกที่ไหนก็ได้เพื่อปิด", Font = Theme.F(12f, FontStyle.Bold), ForeColor = Theme.Ink, TextAlign = ContentAlignment.MiddleCenter, Location = new Point(0, size - 10), Size = new Size(size, 50) };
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
            using (var f = new Form { Text = Program.AppName, FormBorderStyle = FormBorderStyle.FixedDialog, StartPosition = FormStartPosition.CenterScreen, TopMost = true, ClientSize = new Size(460, 200), MinimizeBox = false, MaximizeBox = false, BackColor = Color.White, Font = Theme.F(10f) })
            {
                var ic = new Panel { Location = new Point(22, 22), Size = new Size(44, 44), BackColor = Color.White };
                ic.Paint += (s, e) => MicGlyph.Draw(e.Graphics, new RectangleF(0, 0, 43, 43), Theme.Blue);
                var l = new Label { Text = "\"" + name + "\" ขอใช้เป็นไมค์ของคอมนี้", Location = new Point(80, 20), Size = new Size(360, 52), Font = Theme.F(13f, FontStyle.Bold), ForeColor = Theme.Ink, BackColor = Color.White };
                var t = new Label { Location = new Point(80, 74), Size = new Size(360, 22), Font = Theme.F(9.5f), ForeColor = Theme.Soft, BackColor = Color.White };
                var yes = new FlatBtn { Text = "อนุญาต", Kind = BtnKind.Primary, Location = new Point(22, 130), Size = new Size(200, 46), BackColor = Color.White };
                var no = new FlatBtn { Text = "ไม่อนุญาต", Kind = BtnKind.Ghost, Location = new Point(238, 130), Size = new Size(200, 46), BackColor = Color.White };
                yes.Click += (s, e) => { f.DialogResult = DialogResult.Yes; f.Close(); };
                no.Click += (s, e) => { f.DialogResult = DialogResult.No; f.Close(); };
                f.Controls.AddRange(new Control[] { ic, l, t, yes, no });
                int left = 60; t.Text = "ถ้าไม่ตอบภายใน " + left + " วินาที = ไม่อนุญาต";
                var tm = new System.Windows.Forms.Timer { Interval = 1000 };
                tm.Tick += (s, e) => { left--; t.Text = "ถ้าไม่ตอบภายใน " + left + " วินาที = ไม่อนุญาต"; if (left <= 0) { f.DialogResult = DialogResult.No; f.Close(); } };
                tm.Start();
                var r = f.ShowDialog(this); tm.Stop();
                return r == DialogResult.Yes;
            }
        }

        void Rename()
        {
            using (var f = new Form { Text = "เปลี่ยนชื่อคอม", FormBorderStyle = FormBorderStyle.FixedDialog, StartPosition = FormStartPosition.CenterParent, ClientSize = new Size(400, 150), MinimizeBox = false, MaximizeBox = false, BackColor = Color.White, Font = Theme.F(10.5f) })
            {
                var l = new Label { Text = "ชื่อนี้จะขึ้นในแอปมือถือ", Location = new Point(20, 14), Size = new Size(360, 22), ForeColor = Theme.Soft, BackColor = Color.White };
                var tb = new TextBox { Text = eng.S.name, Location = new Point(20, 40), Size = new Size(360, 30), MaxLength = 40, Font = Theme.F(12f) };
                var ok = new FlatBtn { Text = "บันทึก", Kind = BtnKind.Primary, Location = new Point(20, 90), Size = new Size(176, 42), BackColor = Color.White };
                var cancel = new FlatBtn { Text = "ยกเลิก", Kind = BtnKind.Ghost, Location = new Point(204, 90), Size = new Size(176, 42), BackColor = Color.White };
                ok.Click += (s, e) => { f.DialogResult = DialogResult.OK; f.Close(); };
                cancel.Click += (s, e) => { f.DialogResult = DialogResult.Cancel; f.Close(); };
                f.Controls.AddRange(new Control[] { l, tb, ok, cancel });
                tb.KeyDown += (s, e) => { if (e.KeyCode == Keys.Enter) { f.DialogResult = DialogResult.OK; f.Close(); } };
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

        void DoUpdate()
        {
            string ver = eng.LatestVersion, path = null;
            RunBusy("กำลังโหลด…", () => { path = Installer.Download(ver); return path == null ? "โหลดไม่สำเร็จ ลองใหม่อีกครั้ง" : null; }, err =>
            {
                if (err != null) { MessageBox.Show(err, Program.AppName); return; }
                reallyClose = true; eng.Stop(); player.Stop(); tray.Visible = false;
                Process.Start(path, "/updated");
                Environment.Exit(0);
            });
        }

        void DoInstall()
        {
            bannerText.Text = "กำลังติดตั้ง ถ้า Windows ถาม ให้กด Yes (ไม่ถึง 1 นาที)";
            RunBusy("กำลังติดตั้ง…", Installer.Install, err =>
            {
                if (err == "REBOOT")
                {
                    Installer.AutoStart = true;
                    if (MessageBox.Show("ติดตั้งไมค์เสมือนแล้ว แต่ Windows ต้องรีสตาร์ท 1 ครั้งถึงจะใช้ได้\nรีสตาร์ทเลยไหม?", Program.AppName, MessageBoxButtons.YesNo) == DialogResult.Yes)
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
            if (MessageBox.Show("ถอน PhoneMic ออกจากคอมนี้?\n(ลบโปรแกรม, ไมค์เสมือน, การเปิดเองตอนเปิดคอม — Windows จะถาม Yes 1 ครั้ง)", Program.AppName, MessageBoxButtons.YesNo, MessageBoxIcon.Warning) != DialogResult.Yes) return;
            eng.Stop(); player.Stop(); tray.Visible = false;
            Installer.Uninstall();
            MessageBox.Show("ถอนการติดตั้งแล้ว (ควรรีสตาร์ทคอม 1 ครั้ง)", Program.AppName);
            reallyClose = true; Environment.Exit(0);
        }
    }
}
