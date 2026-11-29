// ไมค์มือถือ v1.0 — โปรแกรมฝั่งคอม Windows: หน้าต่าง, ติดตั้ง, ไอคอนมุมขวาล่าง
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
        public const string AppName = "ไมค์มือถือ";
        public const string ExeName = "ไมค์มือถือ_v" + Proto.Version + ".exe";
        public const string AppPage = "https://arak99.github.io/kumremote/mic/";
        public static string Dir { get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), AppName); } }
        public static string Self { get { return Process.GetCurrentProcess().MainModule.FileName; } }

        [STAThread]
        public static int Main(string[] args)
        {
            try { ServicePointManager.SecurityProtocol |= SecurityProtocolType.Tls12; } catch { }
            if (args.Length > 0 && args[0] == "/install-admin") return Installer.AdminInstall();
            if (args.Length > 0 && args[0] == "/uninstall-admin") return Installer.AdminUninstall();
            bool created;
            var mutex = new Mutex(true, "Local\\SabaijaiMic", out created);
            var showEv = new EventWaitHandle(false, EventResetMode.AutoReset, "Local\\SabaijaiMicShow");
            if (!created) { showEv.Set(); return 0; }
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            bool tray = args.Length > 0 && args[0] == "/tray";
            var f = new MainForm(tray, showEv);
            Application.Run(f);
            GC.KeepAlive(mutex);
            return 0;
        }
    }

    public static class Installer
    {
        const string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";
        const string PackUrl = "https://download.vb-audio.com/Download_CABLE/VBCABLE_Driver_Pack45.zip";
        const string FwTcp = "ไมค์มือถือ (TCP 47821)", FwUdp = "ไมค์มือถือ (UDP 47820)";
        static string AdminDone { get { return Path.Combine(Program.Dir, "ติดตั้งส่วนของ Windows แล้ว.txt"); } }
        static string InstalledExe { get { return Path.Combine(Program.Dir, Program.ExeName); } }

        public static bool CableReady() { return WaveOutPlayer.FindDevice(WaveOutPlayer.CableIn) >= 0; }
        public static bool NeedsAdmin() { return !CableReady() || !File.Exists(AdminDone); }
        public static bool RunningInstalled() { return string.Equals(Path.GetFullPath(Program.Self), Path.GetFullPath(InstalledExe), StringComparison.OrdinalIgnoreCase); }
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
                "โฟลเดอร์ของโปรแกรม \"ไมค์มือถือ\" — ใช้มือถือเป็นไมโครโฟนของคอมเครื่องนี้\r\n" +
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
            Shortcut(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Programs), Program.AppName + ".lnk"));
            Shortcut(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), Program.AppName + ".lnk"));
            foreach (var f in Directory.GetFiles(Program.Dir, "ไมค์มือถือ_v*.exe"))
                if (!string.Equals(f, InstalledExe, StringComparison.OrdinalIgnoreCase)) try { File.Delete(f); } catch { }
            return null;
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

    public class MainForm : Form
    {
        readonly Engine eng; readonly WaveOutPlayer player; readonly NotifyIcon tray; readonly EventWaitHandle showEv;
        readonly System.Windows.Forms.Timer ui = new System.Windows.Forms.Timer();
        readonly Font fBig, fMid, fNorm, fSmall;
        Panel setupPanel; Label setupText; Button setupBtn;
        Label statusText, statusDetail, codeText, codeSub, nameText, netText, micText; Panel meter; PictureBox qr;
        FlowLayoutPanel phoneList; CheckBox auto; Button micBtn;
        string lastQr, lastPhones; bool reallyClose, hiddenStart; Icon icoIdle, icoOn;
        float meterLevel;

        public MainForm(bool startHidden, EventWaitHandle ev)
        {
            showEv = ev; hiddenStart = startHidden;
            string ff = FontFamilyExists("Leelawadee UI") ? "Leelawadee UI" : "Tahoma";
            fBig = new Font(ff, 15f, FontStyle.Bold); fMid = new Font(ff, 12f, FontStyle.Bold); fNorm = new Font(ff, 10.5f); fSmall = new Font(ff, 9f);
            Text = Program.AppName + " v" + Proto.Version; Font = fNorm; BackColor = Color.White;
            FormBorderStyle = FormBorderStyle.FixedSingle; MaximizeBox = false; StartPosition = FormStartPosition.CenterScreen;
            ClientSize = new Size(560, 700); AutoScaleMode = AutoScaleMode.Dpi;
            icoIdle = MakeIcon(Color.FromArgb(120, 120, 130)); icoOn = MakeIcon(Color.FromArgb(22, 163, 74)); Icon = icoOn;

            eng = new Engine(Program.Dir);
            player = new WaveOutPlayer(eng.Jb);
            eng.AskApprove = name => (bool)Invoke(new Func<bool>(() => Ask(name)));
            Build();
            tray = new NotifyIcon { Icon = icoIdle, Text = Program.AppName, Visible = true };
            var menu = new ContextMenuStrip();
            menu.Items.Add("เปิดหน้าต่างไมค์มือถือ", null, (s, e) => ShowMe());
            menu.Items.Add("ปิดโปรแกรม (มือถือจะต่อไม่ได้)", null, (s, e) => { reallyClose = true; Close(); });
            menu.Items.Add(new ToolStripSeparator());
            menu.Items.Add("ถอนการติดตั้ง…", null, (s, e) => DoUninstall());
            tray.ContextMenuStrip = menu;
            tray.DoubleClick += (s, e) => ShowMe();
            tray.BalloonTipClicked += (s, e) => ShowMe();

            eng.Start(); player.Start();
            var t = new Thread(() => { while (true) { showEv.WaitOne(); try { BeginInvoke(new Action(ShowMe)); } catch { } } }); t.IsBackground = true; t.Start();
            ui.Interval = 150; ui.Tick += (s, e) => Refresh2(); ui.Start();
        }
        static bool FontFamilyExists(string n) { foreach (var f in FontFamily.Families) if (f.Name == n) return true; return false; }

        protected override void SetVisibleCore(bool value)
        {
            if (hiddenStart && !IsHandleCreated) { CreateHandle(); value = false; hiddenStart = false; }
            base.SetVisibleCore(value);
        }
        void ShowMe() { Show(); WindowState = FormWindowState.Normal; Activate(); BringToFront(); }

        protected override void OnFormClosing(FormClosingEventArgs e)
        {
            if (!reallyClose && e.CloseReason == CloseReason.UserClosing)
            {
                e.Cancel = true; Hide();
                tray.ShowBalloonTip(4000, Program.AppName, "ยังทำงานอยู่ที่ไอคอนไมค์มุมขวาล่าง — มือถือต่อได้ตามปกติ (คลิกขวาที่ไอคอนเพื่อปิดจริง)", ToolTipIcon.Info);
                return;
            }
            eng.Stop(); player.Stop(); tray.Visible = false; base.OnFormClosing(e);
        }

        Label L(Control parent, string t, Font f, Color c, int x, int y, int w, int h)
        {
            var l = new Label { Text = t, Font = f, ForeColor = c, Location = new Point(x, y), Size = new Size(w, h), BackColor = Color.Transparent };
            parent.Controls.Add(l); return l;
        }
        Button B(Control parent, string t, int x, int y, int w, int h, EventHandler click)
        {
            var b = new Button { Text = t, Location = new Point(x, y), Size = new Size(w, h), FlatStyle = FlatStyle.System, Font = fNorm };
            b.Click += click; parent.Controls.Add(b); return b;
        }

        void Build()
        {
            var ink = Color.FromArgb(30, 30, 40); var soft = Color.FromArgb(100, 100, 115);
            L(this, "🎤 ไมค์มือถือ", fBig, ink, 16, 10, 300, 32);
            L(this, "v" + Proto.Version, fSmall, soft, 480, 18, 70, 20);

            setupPanel = new Panel { Location = new Point(12, 46), Size = new Size(536, 92), BackColor = Color.FromArgb(255, 247, 214) };
            Controls.Add(setupPanel);
            setupText = L(setupPanel, "", fNorm, ink, 10, 8, 516, 44);
            setupBtn = B(setupPanel, "ติดตั้งให้เลย", 10, 52, 220, 32, (s, e) => DoInstall());

            var st = new Panel { Location = new Point(12, 146), Size = new Size(536, 96), BackColor = Color.FromArgb(244, 246, 250) };
            Controls.Add(st);
            statusText = L(st, "", fMid, ink, 12, 8, 512, 28);
            statusDetail = L(st, "", fSmall, soft, 12, 36, 512, 22);
            meter = new Panel { Location = new Point(12, 64), Size = new Size(512, 18), BackColor = Color.FromArgb(225, 228, 235) };
            meter.Paint += (s, e) => {
                int w = (int)(meter.Width * Math.Min(1f, meterLevel * 1.6f));
                using (var br = new SolidBrush(Color.FromArgb(34, 197, 94))) e.Graphics.FillRectangle(br, 0, 0, w, meter.Height);
            };
            typeof(Panel).GetProperty("DoubleBuffered", System.Reflection.BindingFlags.NonPublic | System.Reflection.BindingFlags.Instance).SetValue(meter, true, null);
            st.Controls.Add(meter);

            L(this, "ต่อมือถือเครื่องใหม่", fMid, ink, 16, 252, 300, 26);
            qr = new PictureBox { Location = new Point(16, 282), Size = new Size(200, 200), SizeMode = PictureBoxSizeMode.Zoom, BackColor = Color.White };
            Controls.Add(qr);
            L(this, "1. ลงแอป \"ไมค์มือถือ\" ในมือถือ Android", fSmall, ink, 228, 282, 320, 20);
            var link = new LinkLabel { Text = Program.AppPage, Location = new Point(244, 302), Size = new Size(300, 20), Font = fSmall };
            link.LinkClicked += (s, e) => { try { Process.Start(Program.AppPage); } catch { } }; Controls.Add(link);
            L(this, "2. ในแอปแตะ \"เพิ่มคอม\" แล้วเลือก: สแกน QR นี้ · พิมพ์รหัส · หรือแตะชื่อคอมนี้ (ถ้าอยู่ Wi-Fi/สาย USB เดียวกัน)", fSmall, ink, 228, 326, 320, 52);
            codeText = L(this, "", new Font(fBig.FontFamily, 22f, FontStyle.Bold), ink, 228, 380, 320, 40);
            codeSub = L(this, "", fSmall, soft, 230, 420, 200, 20);
            B(this, "รหัสใหม่", 440, 416, 104, 28, (s, e) => { eng.NewCode(); eng.Code = null; });
            nameText = L(this, "", fSmall, ink, 230, 452, 210, 20);
            B(this, "เปลี่ยนชื่อ", 440, 448, 104, 28, (s, e) => Rename());
            netText = L(this, "", fSmall, soft, 16, 488, 530, 20);

            L(this, "มือถือที่ใช้เป็นไมค์ได้", fMid, ink, 16, 514, 300, 26);
            phoneList = new FlowLayoutPanel { Location = new Point(16, 542), Size = new Size(530, 66), AutoScroll = true, FlowDirection = FlowDirection.TopDown, WrapContents = false };
            Controls.Add(phoneList);

            micText = L(this, "", fSmall, ink, 16, 616, 330, 22);
            micBtn = B(this, "ตั้งเป็นไมค์หลักของคอม", 350, 612, 196, 28, (s, e) => { AudioDevices.MakeCableDefaultMic(); });
            auto = new CheckBox { Text = "เปิดเองตอนเปิดคอม", Location = new Point(16, 648), Size = new Size(240, 26), Font = fSmall };
            auto.Click += (s, e) => { try { Installer.AutoStart = auto.Checked; } catch { } };
            Controls.Add(auto);
            B(this, "ซ่อนไว้มุมขวาล่าง", 270, 646, 150, 30, (s, e) => Close());
            B(this, "ปิดโปรแกรม", 426, 646, 120, 30, (s, e) => {
                if (MessageBox.Show("ปิดโปรแกรมแล้วมือถือจะใช้เป็นไมค์ไม่ได้จนกว่าจะเปิดใหม่\nปิดเลยไหม?", Program.AppName, MessageBoxButtons.YesNo, MessageBoxIcon.Question) == DialogResult.Yes) { reallyClose = true; Close(); }
            });
        }

        void Refresh2()
        {
            bool cable = player.DeviceOk || Installer.CableReady();
            bool installed = Installer.IsInstalled();
            if (!installed)
            {
                setupPanel.Visible = true;
                setupText.Text = !cable ? "ยังไม่ได้ติดตั้งไมค์เสมือนบนคอมนี้ (ต้องมีครั้งเดียว ใช้ฟรี) — กดปุ่มแล้ว Windows จะถามให้กด Yes 1 ครั้ง"
                                         : "ติดตั้งให้ครบอีกนิด (เปิดทางให้มือถือเชื่อมเข้ามา + เปิดเองตอนเปิดคอม) — Windows จะถามให้กด Yes 1 ครั้ง";
            }
            else setupPanel.Visible = false;

            var a = eng.Active;
            meterLevel = a != null && !a.Muted ? eng.Level : 0;
            if (a != null)
            {
                string via = a.Via == "usb" ? "สาย USB" : a.Via == "hotspot" ? "ฮอตสปอตมือถือ" : a.Via == "net" || !a.Link.Local ? "อินเทอร์เน็ต" : "Wi-Fi";
                statusText.Text = a.Muted ? "🔇 " + a.PhoneName + " ปิดเสียงอยู่" : "🟢 กำลังรับเสียงจาก " + a.PhoneName;
                statusText.ForeColor = a.Muted ? Color.FromArgb(180, 83, 9) : Color.FromArgb(21, 128, 61);
                statusDetail.Text = "ต่อทาง " + via + (cable ? " · โปรแกรมอื่นเลือกไมค์ \"CABLE Output\" (หรือไมค์หลักของคอม)" : " · ⚠️ ยังไม่มีไมค์เสมือน เสียงยังไม่เข้าคอม");
                tray.Icon = icoOn; tray.Text = "ไมค์มือถือ: รับเสียงจาก " + Trunc(a.PhoneName, 30);
            }
            else
            {
                statusText.Text = "⚪ ยังไม่มีมือถือส่งเสียงมา"; statusText.ForeColor = Color.FromArgb(70, 70, 85);
                statusDetail.Text = "เปิดแอปไมค์มือถือ แล้วแตะ \"เปิดไมค์ให้คอม\"";
                tray.Icon = icoIdle; tray.Text = "ไมค์มือถือ: รอมือถือ";
            }
            meter.Invalidate();

            string q = eng.QrText();
            if (q != lastQr) { lastQr = q; var old = qr.Image; qr.Image = QrBitmap(q); if (old != null) old.Dispose(); }
            string c = eng.Code;
            if (c != null) { codeText.Text = "รหัส " + c.Substring(0, 3) + " " + c.Substring(3); codeSub.Text = "ใช้ได้ถึง " + eng.CodeExpiry.ToString("HH:mm") + " แล้วเปลี่ยนเอง"; }
            else { codeText.Text = eng.CodeError != null ? "รหัส —" : "รหัส …"; codeSub.Text = eng.CodeError ?? "กำลังขอรหัส"; }
            nameText.Text = "ชื่อคอมนี้: " + eng.S.name;
            netText.Text = eng.RelayOk ? "🌐 ต่ออินเทอร์เน็ตแล้ว — มือถืออยู่ที่ไหนก็ต่อได้ (ไม่ต้องอยู่ Wi-Fi เดียวกัน)"
                                       : "🌐 ยังต่ออินเทอร์เน็ตไม่ได้ — ตอนนี้ใช้ได้เฉพาะ Wi-Fi / สาย USB / ฮอตสปอตเดียวกัน";
            string ps = Json.Serialize(eng.S.phones);
            if (ps != lastPhones) { lastPhones = ps; FillPhones(); }
            bool def = false; try { def = AudioDevices.CableIsDefaultMic(); } catch { }
            micText.Text = !cable ? "ไมค์หลักของคอม: — (ยังไม่มีไมค์เสมือน)" : def ? "✓ ไมค์มือถือเป็นไมค์หลักของคอมแล้ว" : "ไมค์หลักของคอมตอนนี้ยังเป็นตัวอื่น";
            micBtn.Visible = cable && !def;
            try { if (installed) auto.Checked = Installer.AutoStart; auto.Enabled = installed; } catch { }
        }
        static string Trunc(string s, int n) { return s.Length > n ? s.Substring(0, n) : s; }

        void FillPhones()
        {
            phoneList.Controls.Clear();
            if (eng.S.phones.Count == 0) { phoneList.Controls.Add(new Label { Text = "ยังไม่มี — ต่อครั้งแรกแล้วจะขึ้นที่นี่", AutoSize = true, Font = fSmall, ForeColor = Color.Gray }); return; }
            foreach (var p in eng.S.phones.ToArray())
            {
                var row = new Panel { Size = new Size(500, 30) };
                row.Controls.Add(new Label { Text = "📱 " + p.name + "   (ล่าสุด " + p.last + ")", Location = new Point(0, 6), Size = new Size(400, 22), Font = fSmall });
                string id = p.id, nm = p.name;
                var b = new Button { Text = "ลบ", Location = new Point(410, 0), Size = new Size(70, 28), FlatStyle = FlatStyle.System, Font = fSmall };
                b.Click += (s, e) => {
                    if (MessageBox.Show("ลบ \"" + nm + "\" ออก? มือถือเครื่องนี้จะใช้เป็นไมค์ไม่ได้ จนกว่าจะกดอนุญาตใหม่", Program.AppName, MessageBoxButtons.YesNo) == DialogResult.Yes) eng.RemovePhone(id);
                };
                row.Controls.Add(b); phoneList.Controls.Add(row);
            }
        }

        static Bitmap QrBitmap(string text)
        {
            bool[,] m = Qr.Encode(text); int n = m.GetLength(0), q = 4, s = 6;
            var bmp = new Bitmap((n + q * 2) * s, (n + q * 2) * s);
            using (var g = Graphics.FromImage(bmp))
            {
                g.Clear(Color.White);
                for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) if (m[y, x]) g.FillRectangle(Brushes.Black, (x + q) * s, (y + q) * s, s, s);
            }
            return bmp;
        }

        static Icon MakeIcon(Color c)
        {
            var b = new Bitmap(32, 32);
            using (var g = Graphics.FromImage(b))
            {
                g.SmoothingMode = SmoothingMode.AntiAlias;
                using (var br = new SolidBrush(c)) { g.FillEllipse(br, 0, 0, 32, 32); }
                using (var w = new SolidBrush(Color.White)) using (var pen = new Pen(Color.White, 2.5f))
                {
                    g.FillRectangle(w, 12, 6, 8, 13); g.FillEllipse(w, 12, 2, 8, 8); g.FillEllipse(w, 12, 15, 8, 8);
                    g.DrawArc(pen, 8, 9, 16, 16, 0, 180); g.DrawLine(pen, 16, 25, 16, 29);
                }
            }
            return Icon.FromHandle(b.GetHicon());
        }

        bool Ask(string name)
        {
            ShowMe();
            using (var f = new Form { Text = Program.AppName, FormBorderStyle = FormBorderStyle.FixedDialog, StartPosition = FormStartPosition.CenterScreen, TopMost = true, ClientSize = new Size(440, 170), MinimizeBox = false, MaximizeBox = false, Font = fNorm })
            {
                var l = new Label { Text = "มือถือ \"" + name + "\" ขอใช้เป็นไมค์ของคอมนี้\nอนุญาตไหม?", Location = new Point(16, 16), Size = new Size(410, 60), Font = fMid };
                var t = new Label { Location = new Point(16, 80), Size = new Size(410, 22), Font = fSmall, ForeColor = Color.Gray };
                var yes = new Button { Text = "อนุญาต", DialogResult = DialogResult.Yes, Location = new Point(16, 112), Size = new Size(200, 40), FlatStyle = FlatStyle.System };
                var no = new Button { Text = "ไม่อนุญาต", DialogResult = DialogResult.No, Location = new Point(226, 112), Size = new Size(200, 40), FlatStyle = FlatStyle.System };
                f.Controls.AddRange(new Control[] { l, t, yes, no }); f.AcceptButton = yes; f.CancelButton = no;
                int left = 60; t.Text = "ไม่ตอบภายใน " + left + " วิ = ไม่อนุญาต";
                var tm = new System.Windows.Forms.Timer { Interval = 1000 };
                tm.Tick += (s, e) => { left--; t.Text = "ไม่ตอบภายใน " + left + " วิ = ไม่อนุญาต"; if (left <= 0) { f.DialogResult = DialogResult.No; f.Close(); } };
                tm.Start();
                var r = f.ShowDialog(this); tm.Stop();
                return r == DialogResult.Yes;
            }
        }

        void Rename()
        {
            using (var f = new Form { Text = "เปลี่ยนชื่อคอม", FormBorderStyle = FormBorderStyle.FixedDialog, StartPosition = FormStartPosition.CenterParent, ClientSize = new Size(380, 120), MinimizeBox = false, MaximizeBox = false, Font = fNorm })
            {
                var tb = new TextBox { Text = eng.S.name, Location = new Point(16, 16), Size = new Size(348, 30), MaxLength = 40 };
                var ok = new Button { Text = "บันทึก", DialogResult = DialogResult.OK, Location = new Point(16, 60), Size = new Size(170, 40), FlatStyle = FlatStyle.System };
                var cancel = new Button { Text = "ยกเลิก", DialogResult = DialogResult.Cancel, Location = new Point(194, 60), Size = new Size(170, 40), FlatStyle = FlatStyle.System };
                f.Controls.AddRange(new Control[] { tb, ok, cancel }); f.AcceptButton = ok; f.CancelButton = cancel;
                if (f.ShowDialog(this) == DialogResult.OK && tb.Text.Trim().Length > 0) { eng.Rename(tb.Text.Trim().Replace(";", " ")); lastQr = null; }
            }
        }

        void DoInstall()
        {
            setupBtn.Enabled = false; setupBtn.Text = "กำลังติดตั้ง…"; setupText.Text = "กำลังติดตั้ง ถ้า Windows ถาม ให้กด Yes (ใช้เวลาไม่ถึง 1 นาที)";
            string err = null;
            var th = new Thread(() => { try { err = Installer.Install(); } catch (Exception ex) { err = ex.Message; } });
            th.Start();
            while (th.IsAlive) { Application.DoEvents(); Thread.Sleep(50); }
            setupBtn.Enabled = true; setupBtn.Text = "ติดตั้งให้เลย";
            if (err == "REBOOT")
            {
                if (MessageBox.Show("ติดตั้งไมค์เสมือนแล้ว แต่ Windows ต้องรีสตาร์ท 1 ครั้งถึงจะใช้ได้\nรีสตาร์ทเลยไหม?", Program.AppName, MessageBoxButtons.YesNo) == DialogResult.Yes)
                    Process.Start(new ProcessStartInfo("shutdown", "/r /t 5") { CreateNoWindow = true, UseShellExecute = false });
                Installer.AutoStart = true;
                return;
            }
            if (err != null) { MessageBox.Show(err, Program.AppName); return; }
            if (!Installer.RunningInstalled())
            {
                reallyClose = true;
                eng.Stop(); player.Stop(); tray.Visible = false;
                Process.Start(Path.Combine(Program.Dir, Program.ExeName));
                Environment.Exit(0);
            }
        }

        void DoUninstall()
        {
            if (MessageBox.Show("ถอนไมค์มือถือออกจากคอมนี้?\n(ลบโปรแกรม, ไมค์เสมือน, การเปิดเองตอนเปิดคอม — Windows จะถาม Yes 1 ครั้ง)", Program.AppName, MessageBoxButtons.YesNo, MessageBoxIcon.Warning) != DialogResult.Yes) return;
            eng.Stop(); player.Stop(); tray.Visible = false;
            Installer.Uninstall();
            MessageBox.Show("ถอนการติดตั้งแล้ว (ควรรีสตาร์ทคอม 1 ครั้ง)", Program.AppName);
            reallyClose = true; Environment.Exit(0);
        }
    }
}
