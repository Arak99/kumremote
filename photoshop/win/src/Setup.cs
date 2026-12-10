// DragOriginal — ติดตั้ง / ถอนการติดตั้ง / หน้าต่างสถานะ
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Reflection;
using System.Text;
using System.Windows.Forms;
using Microsoft.Win32;

namespace OpenInPs
{
    static class Setup
    {
        // ---------- ข้อความ ----------
        public static string Lang = "th";
        static readonly Dictionary<string, string[]> Tx = new Dictionary<string, string[]>
        {
            { "tag", new[] { "ลากรูปจากเว็บไปที่ไหนก็ได้ ได้ไฟล์ต้นฉบับตัวใหญ่สุด", "Drag web pictures anywhere, get the original file" } },
            { "desktop", new[] { "เดสก์ท็อป", "the desktop" } },
            { "folder", new[] { "โฟลเดอร์", "a folder" } },
            { "langBtn", new[] { "English", "ไทย" } },
            { "themeBtn", new[] { "สว่าง/มืด", "Light/Dark" } },
            { "s1ok", new[] { "ติดตั้งตัวช่วยบนคอมแล้ว (v{0})", "PC helper installed (v{0})" } },
            { "s1bad", new[] { "ติดตั้งตัวช่วยไม่สำเร็จ", "PC helper install failed" } },
            { "s2ok", new[] { "เจอ {0}", "Found {0}" } },
            { "s2bad", new[] { "ไม่เจอ Photoshop ในคอมนี้ (ลากไปที่อื่นยังใช้ได้)", "Photoshop not found (other places still work)" } },
            { "s2badD", new[] { "คลิกขวา › เปิดใน Photoshop ใช้ได้เมื่อมี Photoshop", "Right-click › Open in Photoshop needs Photoshop" } },
            { "s3wait", new[] { "ใส่ส่วนเสริมใน Chrome — ทำครั้งเดียว", "Add the extension to Chrome — once only" } },
            { "s3ok", new[] { "ส่วนเสริมใน Chrome เชื่อมต่อแล้ว (v{0})", "Chrome extension connected (v{0})" } },
            { "s3steps", new[] {
                "Chrome ไม่ยอมให้โปรแกรมใส่ส่วนเสริมเอง ต้องกดเองครั้งเดียว (อัปเดตครั้งต่อไปไม่ต้องทำอีก):\n" +
                "①  ในหน้า \"ส่วนขยาย\" ของ Chrome เปิดสวิตช์ \"โหมดนักพัฒนาซอฟต์แวร์\" (มุมขวาบน)\n" +
                "②  กดปุ่มซ้ายสุดแถวบน \"โหลดส่วนขยายที่คลายการแพคแล้ว\" (Load unpacked)\n" +
                "③  ที่ช่อง \"โฟลเดอร์\" ด้านล่างของหน้าต่างที่ขึ้นมา กด Ctrl+V แล้วกด \"เลือกโฟลเดอร์\"\n" +
                "     (คัดลอกที่อยู่โฟลเดอร์ไว้ให้แล้ว)",
                "Chrome does not let programs add extensions by themselves, so this needs your clicks once (updates won't):\n" +
                "①  On Chrome's \"Extensions\" page, turn on \"Developer mode\" (top right)\n" +
                "②  Click the first button on the top left, \"Load unpacked\"\n" +
                "③  In the \"Folder\" box at the bottom of the window that opens, press Ctrl+V, then \"Select Folder\"\n" +
                "     (the folder address is already copied for you)" } },
            { "s3ready", new[] {
                "พร้อมใช้แล้ว:\n• ลากรูปจากเว็บไปปล่อยที่ไหนก็ได้ — เดสก์ท็อป โฟลเดอร์ Photoshop โปรแกรมอื่น ช่องอัปโหลดของเว็บอื่น ได้ไฟล์ต้นฉบับตัวใหญ่สุด\n• Photoshop: มีเอกสาร = ใส่ลงเอกสาร · ไม่มีเอกสาร = เปิดเป็นไฟล์ใหม่ · หรือคลิกขวาที่รูป › \"เปิดใน Photoshop\"\n• รูปที่ส่งเข้าโปรแกรมเก็บสำเนาไว้ใน Downloads\\รูปต้นฉบับจากเว็บ\n• ตั้งค่า/รูปล่าสุด/อัปเดต: กดไอคอนส่วนเสริมใน Chrome",
                "Ready:\n• Drag a web picture anywhere — desktop, folders, Photoshop, other programs, other sites\u2019 upload boxes — and get the original, largest file\n• Photoshop: onto a document = placed in it · no document = new file · or right-click › \"Open in Photoshop\"\n• Images sent to programs are also kept in Downloads\\รูปต้นฉบับจากเว็บ\n• Settings / recent images / updates: click the extension icon in Chrome" } },
            { "openExt", new[] { "เปิดหน้าส่วนขยายใน Chrome", "Open Chrome's Extensions page" } },
            { "copyPath", new[] { "คัดลอกที่อยู่โฟลเดอร์อีกครั้ง", "Copy the folder address again" } },
            { "copied", new[] { "คัดลอกแล้ว ✓", "Copied ✓" } },
            { "uninstall", new[] { "ถอนการติดตั้ง", "Uninstall" } },
            { "help", new[] { "วิธีใช้ / ประวัติเวอร์ชัน", "Help / version history" } },
            { "close", new[] { "ปิดหน้าต่างนี้", "Close this window" } },
            { "unQ", new[] { "ถอน DragOriginal ออกจากคอมนี้?\n\nรูปที่เก็บไว้จะไม่ถูกลบ", "Remove DragOriginal from this PC?\n\nSaved images are not deleted." } },
            { "unDone", new[] { "ลบตัวช่วยบนคอมแล้ว\n\nเหลืออีกขั้นเดียว: ในหน้าส่วนขยายของ Chrome กด \"นำออก\" ที่ DragOriginal", "The PC helper was removed.\n\nOne last step: on Chrome's Extensions page, click \"Remove\" on DragOriginal." } },
            { "noChrome", new[] { "เปิด Chrome ไม่ได้ — เปิด Chrome แล้วพิมพ์ chrome://extensions ในช่องที่อยู่", "Could not start Chrome — open Chrome and type chrome://extensions in the address bar" } },
            { "tipDrop", new[] { "ปล่อยเพื่อวางไฟล์ต้นฉบับตัวใหญ่สุด", "Release to drop the original, largest file" } },
            { "tipLoading", new[] { "กำลังโหลดรูปตัวใหญ่สุด…", "Downloading the largest version…" } },
        };
        public static string T(string k, params object[] a)
        {
            string[] v; if (!Tx.TryGetValue(k, out v)) return k;
            var s = v[Lang == "en" ? 1 : 0];
            return a.Length > 0 ? string.Format(s, a) : s;
        }

        // ---------- ติดตั้ง ----------
        public class Result { public bool Ok; public string Error; public bool Updated; }

        public static string InstalledVersion()
        {
            try { return File.ReadAllText(Path.Combine(App.InstallDir, "version.txt")).Trim(); } catch { return null; }
        }
        public static bool IsInstalledSelf()
        {
            try { return string.Equals(Path.GetFullPath(Assembly.GetExecutingAssembly().Location), Path.GetFullPath(App.InstalledExe), StringComparison.OrdinalIgnoreCase); } catch { return false; }
        }

        static readonly string[] Browsers = { @"Google\Chrome", @"Chromium", @"Microsoft\Edge", @"BraveSoftware\Brave-Browser" };
        const string UninstKey = @"Software\Microsoft\Windows\CurrentVersion\Uninstall\OpenInPhotoshop";

        public static Result Install()
        {
            var r = new Result();
            try
            {
                string dir = App.InstallDir;
                Directory.CreateDirectory(dir);
                r.Updated = InstalledVersion() != null;
                // 1) ตัวโปรแกรม
                string self = Assembly.GetExecutingAssembly().Location;
                if (!IsInstalledSelf())
                {
                    if (File.Exists(App.InstalledExe))
                    {
                        try { File.Delete(App.InstalledExe); }
                        catch { File.Move(App.InstalledExe, Path.Combine(dir, "OpenInPhotoshop.old." + DateTime.Now.Ticks + ".exe")); } // กำลังทำงานอยู่ → ย้ายออกก่อน
                    }
                    File.Copy(self, App.InstalledExe, true);
                }
                foreach (var old in Directory.GetFiles(dir, "OpenInPhotoshop.old.*.exe")) { try { File.Delete(old); } catch { } }
                // 2) ไฟล์ส่วนเสริม Chrome
                ExtractExt();
                // 3) บอก Chrome ว่าตัวช่วยอยู่ไหน
                var man = new Dictionary<string, object>
                {
                    { "name", App.HostName }, { "description", "DragOriginal helper (Arak Lab Tools)" },
                    { "path", App.InstalledExe }, { "type", "stdio" },
                    { "allowed_origins", new[] { "chrome-extension://" + App.ExtId + "/" } }
                };
                File.WriteAllText(App.ManifestPath, App.Json.Serialize(man), new UTF8Encoding(false));
                foreach (var b in Browsers)
                    using (var k = Registry.CurrentUser.CreateSubKey(@"Software\" + b + @"\NativeMessagingHosts\" + App.HostName)) k.SetValue("", App.ManifestPath);
                // 4) รายการใน "แอปที่ติดตั้ง" ของ Windows
                using (var k = Registry.CurrentUser.CreateSubKey(UninstKey))
                {
                    k.SetValue("DisplayName", Shortcuts.Title + " (Chrome)");
                    k.SetValue("DisplayVersion", App.Version);
                    k.SetValue("Publisher", "Arak Lab Tools");
                    k.SetValue("DisplayIcon", App.InstalledExe);
                    k.SetValue("InstallLocation", dir);
                    k.SetValue("UninstallString", "\"" + App.InstalledExe + "\" /uninstall");
                    k.SetValue("QuietUninstallString", "\"" + App.InstalledExe + "\" /uninstall /quiet");
                    k.SetValue("URLInfoAbout", App.Site);
                    k.SetValue("NoModify", 1, RegistryValueKind.DWord);
                    k.SetValue("NoRepair", 1, RegistryValueKind.DWord);
                    k.SetValue("EstimatedSize", (int)(DirSize(dir) / 1024), RegistryValueKind.DWord);
                }
                File.WriteAllText(Path.Combine(dir, "version.txt"), App.Version);
                // 5) ทางลัด "DragOriginal v{เวอร์ชัน}" (เดสก์ท็อป/Start/แถบงาน) — อัปเดตแล้วเปลี่ยนชื่อตาม
                Shortcuts.Update();
                File.WriteAllText(Path.Combine(dir, "นี่คืออะไร.txt"),
                    "DragOriginal v" + App.Version + " (เดิมชื่อ Open in Photoshop) — Arak Lab Tools\r\n" +
                    "ตัวช่วยของส่วนเสริม Chrome: ลากรูปจากเว็บไปที่ไหนก็ได้ ได้ไฟล์ต้นฉบับตัวใหญ่สุด\r\n" +
                    "extension\\ = ไฟล์ส่วนเสริม (Chrome โหลดจากโฟลเดอร์นี้) · OpenInPhotoshop.exe = ตัวช่วย/ตัวติดตั้ง\r\n" +
                    "ถอนการติดตั้ง: การตั้งค่า Windows › แอป › แอปที่ติดตั้ง › DragOriginal v" + App.Version + "\r\n" + App.Site + "\r\n", Encoding.UTF8);
                r.Ok = true;
                App.Log("install v" + App.Version + (r.Updated ? " (update)" : ""));
            }
            catch (Exception e) { r.Error = e.Message; App.Log("install ERR " + e); }
            return r;
        }

        static long DirSize(string d) { try { return new DirectoryInfo(d).GetFiles("*", SearchOption.AllDirectories).Sum(f => f.Length); } catch { return 0; } }

        static void ExtractExt()
        {
            var asm = Assembly.GetExecutingAssembly();
            using (var s = asm.GetManifestResourceStream("ext.zip"))
            {
                if (s == null) throw new InvalidOperationException("extension files missing in this program");
                var dir = App.ExtDir;
                if (Directory.Exists(dir)) foreach (var f in Directory.GetFiles(dir, "*", SearchOption.AllDirectories)) { try { File.Delete(f); } catch { } }
                Directory.CreateDirectory(dir);
                using (var z = new ZipArchive(s, ZipArchiveMode.Read))
                {
                    foreach (var en in z.Entries)
                    {
                        if (string.IsNullOrEmpty(en.Name)) continue;
                        var dest = Path.GetFullPath(Path.Combine(dir, en.FullName.Replace('/', '\\')));
                        if (!dest.StartsWith(Path.GetFullPath(dir), StringComparison.OrdinalIgnoreCase)) continue;
                        Directory.CreateDirectory(Path.GetDirectoryName(dest));
                        using (var i = en.Open()) using (var o = File.Create(dest)) i.CopyTo(o);
                    }
                }
            }
        }

        // ---------- ถอนการติดตั้ง ----------
        public static bool Uninstall(bool quiet)
        {
            if (!quiet && MessageBox.Show(T("unQ"), App.Name, MessageBoxButtons.YesNo, MessageBoxIcon.Question) != DialogResult.Yes) return false;
            try
            {
                foreach (var b in Browsers) { try { Registry.CurrentUser.DeleteSubKeyTree(@"Software\" + b + @"\NativeMessagingHosts\" + App.HostName, false); } catch { } }
                try { Registry.CurrentUser.DeleteSubKeyTree(UninstKey, false); } catch { }
                Shortcuts.Remove();
                string dir = App.InstallDir;
                if (Directory.Exists(dir))
                {
                    foreach (var f in Directory.GetFiles(dir, "*", SearchOption.AllDirectories)) { try { File.Delete(f); } catch { } }
                    try { Directory.Delete(dir, true); } catch { }
                    if (Directory.Exists(dir))
                    {
                        // ไฟล์ที่ยังทำงานอยู่ (ตัวช่วยเอง) → ลบตามหลังเมื่อปิดแล้ว
                        var cmd = Path.Combine(Path.GetTempPath(), "OpenInPhotoshop_remove.cmd");
                        File.WriteAllText(cmd, "@echo off\r\nfor /l %%i in (1,1,60) do (\r\n  rmdir /s /q \"" + dir + "\" 2>nul\r\n  if not exist \"" + dir + "\" goto done\r\n  timeout /t 2 /nobreak >nul\r\n)\r\n:done\r\ndel \"%~f0\"\r\n", Encoding.Default);
                        Process.Start(new ProcessStartInfo("cmd.exe", "/c \"" + cmd + "\"") { CreateNoWindow = true, UseShellExecute = false, WindowStyle = ProcessWindowStyle.Hidden });
                    }
                }
                if (!quiet)
                {
                    OpenChromeExtensions();
                    MessageBox.Show(T("unDone"), App.Name, MessageBoxButtons.OK, MessageBoxIcon.Information);
                }
                return true;
            }
            catch (Exception e) { App.Log("uninstall ERR " + e); if (!quiet) MessageBox.Show(e.Message, App.Name); return false; }
        }

        public static bool OpenChromeExtensions()
        {
            try { Process.Start(new ProcessStartInfo("chrome.exe", "chrome://extensions/") { UseShellExecute = true }); return true; }
            catch { return false; }
        }

        // ---------- หน้าต่าง ----------
        static Dictionary<string, object> LoadPrefs()
        {
            try { return App.Json.Deserialize<Dictionary<string, object>>(File.ReadAllText(Path.Combine(App.InstallDir, "setup.json"))); } catch { return new Dictionary<string, object>(); }
        }
        public static void SavePref(string k, string v)
        {
            try { var p = LoadPrefs(); p[k] = v; File.WriteAllText(Path.Combine(App.InstallDir, "setup.json"), App.Json.Serialize(p)); } catch { }
        }

        public static void ShowWindow(Result res)
        {
            var p = LoadPrefs(); object o;
            Lang = p.TryGetValue("lang", out o) ? Convert.ToString(o) : (System.Globalization.CultureInfo.CurrentUICulture.TwoLetterISOLanguageName == "th" ? "th" : "en");
            string theme = p.TryGetValue("theme", out o) ? Convert.ToString(o) : "auto";
            var f = new SetupForm(res, theme, false);
            Application.Run(f);
        }

        public static void Shot(string path, bool en, bool dark, bool connected)
        {
            Lang = en ? "en" : "th";
            using (var f = new SetupForm(new Result { Ok = true }, dark ? "dark" : "light", true))
            {
                f.ForceConnected = connected; f.Recheck();
                f.StartPosition = FormStartPosition.Manual; f.Location = new Point(-5000, -5000);
                f.Show(); f.Refresh(); Application.DoEvents();
                using (var bmp = new Bitmap(f.Width, f.Height)) { f.DrawToBitmap(bmp, new Rectangle(0, 0, f.Width, f.Height)); bmp.Save(path, System.Drawing.Imaging.ImageFormat.Png); }
            }
        }
    }

    // ---------- หน้าต่างติดตั้ง/สถานะ ----------
    class SetupForm : Form
    {
        class Pal { public Color Bg, Card, Border, Ink, Soft, Accent, AccentInk, Ok, Warn, Bad, BtnBg; }
        Pal P;
        string theme; readonly Setup.Result res; readonly bool shot;
        public bool ForceConnected;
        float K = 1f;
        readonly Timer poll = new Timer { Interval = 1000 };
        Ps.Info ps; bool connected; string extVer = "";
        Button bLang, bTheme, bOpen, bCopy, bUn, bHelp, bClose;

        public SetupForm(Setup.Result res, string theme, bool shot)
        {
            this.res = res; this.theme = theme; this.shot = shot;
            Text = App.Name + " v" + App.Version;
            FormBorderStyle = FormBorderStyle.FixedSingle; MaximizeBox = false; StartPosition = FormStartPosition.CenterScreen;
            AutoScaleMode = AutoScaleMode.Dpi; AutoScaleDimensions = new SizeF(96, 96);
            ClientSize = new Size(640, 560);
            Font = new Font("Leelawadee UI", 9.5f);
            DoubleBuffered = true;
            try { Icon = Icon.ExtractAssociatedIcon(Assembly.GetExecutingAssembly().Location); } catch { }
            ps = Ps.Find();
            Build();
            poll.Tick += (s, e) => { if (CheckConnected()) Repaint(); };
            if (!shot) poll.Start();
            Shown += (s, e) =>
            {
                if (shot) return;
                // ติดตั้งเสร็จครั้งแรกและยังไม่เชื่อมต่อ → คัดลอกที่อยู่ + เปิดหน้าส่วนขยายให้เลย
                if (res != null && res.Ok && !connected) { CopyPath(); Setup.OpenChromeExtensions(); }
            };
        }

        bool Dark()
        {
            if (theme == "dark") return true; if (theme == "light") return false;
            try { using (var k = Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Themes\Personalize")) { var v = k == null ? null : k.GetValue("AppsUseLightTheme"); return v is int && (int)v == 0; } } catch { return false; }
        }
        void SetPal()
        {
            P = Dark()
                ? new Pal { Bg = Color.FromArgb(14, 19, 26), Card = Color.FromArgb(23, 30, 40), Border = Color.FromArgb(40, 50, 64), Ink = Color.FromArgb(232, 237, 243), Soft = Color.FromArgb(160, 171, 186), Accent = Color.FromArgb(77, 163, 255), AccentInk = Color.FromArgb(8, 24, 44), Ok = Color.FromArgb(52, 211, 153), Warn = Color.FromArgb(251, 191, 36), Bad = Color.FromArgb(248, 113, 113), BtnBg = Color.FromArgb(34, 44, 58) }
                : new Pal { Bg = Color.FromArgb(244, 246, 249), Card = Color.White, Border = Color.FromArgb(226, 231, 237), Ink = Color.FromArgb(15, 23, 42), Soft = Color.FromArgb(91, 100, 114), Accent = Color.FromArgb(31, 120, 232), AccentInk = Color.White, Ok = Color.FromArgb(15, 159, 110), Warn = Color.FromArgb(180, 83, 9), Bad = Color.FromArgb(220, 38, 38), BtnBg = Color.FromArgb(236, 241, 247) };
        }

        bool CheckConnected()
        {
            bool was = connected;
            try
            {
                if (ForceConnected) { connected = true; extVer = App.Version; }
                else if (File.Exists(App.HelloFile))
                {
                    var lines = File.ReadAllLines(App.HelloFile);
                    connected = lines.Length > 1 && lines[1].Trim().Length > 0; extVer = connected ? lines[1].Trim() : "";
                }
            }
            catch { }
            return connected != was;
        }

        Button Btn(string text, bool primary, EventHandler click)
        {
            var b = new Button { Text = text, FlatStyle = FlatStyle.Flat, AutoSize = false, Height = 34, Cursor = Cursors.Hand, TabStop = true };
            b.FlatAppearance.BorderSize = 0;
            b.Tag = primary;
            b.Click += click;
            return b;
        }
        void StyleBtn(Button b)
        {
            bool primary = (bool)b.Tag;
            b.BackColor = primary ? P.Accent : P.BtnBg; b.ForeColor = primary ? P.AccentInk : P.Ink;
            b.FlatAppearance.MouseOverBackColor = primary ? ControlPaint.Light(P.Accent, 0.1f) : ControlPaint.Dark(P.BtnBg, 0.03f);
            b.Font = new Font(Font, primary ? FontStyle.Bold : FontStyle.Regular);
        }

        void Build()
        {
            CheckConnected();
            bLang = Btn("", false, (s, e) => { Setup.Lang = Setup.Lang == "en" ? "th" : "en"; Setup.SavePref("lang", Setup.Lang); Repaint(); });
            bTheme = Btn("", false, (s, e) => { theme = Dark() ? "light" : "dark"; Setup.SavePref("theme", theme); Repaint(); });
            bOpen = Btn("", true, (s, e) => { CopyPath(); if (!Setup.OpenChromeExtensions()) MessageBox.Show(Setup.T("noChrome"), App.Name); });
            bCopy = Btn("", false, (s, e) => { CopyPath(); bCopy.Text = Setup.T("copied"); var t = new Timer { Interval = 1800 }; t.Tick += (a, b) => { t.Stop(); t.Dispose(); bCopy.Text = Setup.T("copyPath"); }; t.Start(); });
            bUn = Btn("", false, (s, e) => { if (Setup.Uninstall(false)) Close(); });
            bHelp = Btn("", false, (s, e) => { try { Process.Start(App.Site); } catch { } });
            bClose = Btn("", false, (s, e) => Close());
            foreach (var b in new[] { bLang, bTheme, bOpen, bCopy, bUn, bHelp, bClose }) Controls.Add(b);
            bLang.SetBounds(442, 22, 84, 30); bTheme.SetBounds(532, 22, 90, 30);
            bOpen.SetBounds(40, 452, 270, 36); bCopy.SetBounds(318, 452, 250, 36);
            bUn.SetBounds(18, 512, 130, 32); bHelp.SetBounds(156, 512, 200, 32); bClose.SetBounds(480, 512, 142, 32);
            KeyPreview = true;
            KeyDown += (s, e) => { if (e.KeyCode == Keys.Escape) Close(); if (e.KeyCode == Keys.F5) { ps = Ps.Find(); CheckConnected(); Repaint(); } };
            Repaint();
        }

        void Repaint()
        {
            SuspendLayout();
            SetPal();
            BackColor = P.Bg;
            bLang.Text = Setup.T("langBtn"); bTheme.Text = Setup.T("themeBtn");
            bOpen.Text = Setup.T("openExt"); bCopy.Text = Setup.T("copyPath");
            bUn.Text = Setup.T("uninstall"); bHelp.Text = Setup.T("help"); bClose.Text = Setup.T("close");
            foreach (var b in new[] { bLang, bTheme, bOpen, bCopy, bUn, bHelp, bClose }) StyleBtn(b);
            bOpen.Tag = !connected; StyleBtn(bOpen);
            ResumeLayout();
            Invalidate();
        }

        public void Recheck() { CheckConnected(); Repaint(); }
        void CopyPath() { try { Clipboard.SetText(App.ExtDir); } catch { } }

        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; g.SmoothingMode = SmoothingMode.AntiAlias; g.TextRenderingHint = System.Drawing.Text.TextRenderingHint.ClearTypeGridFit;
            float k = g.DpiX / 96f; K = k;
            Func<int, int> S = v => (int)(v * k);
            using (var ink = new SolidBrush(P.Ink)) using (var soft = new SolidBrush(P.Soft))
            using (var fTitle = new Font("Leelawadee UI", 15f, FontStyle.Bold)) using (var fB = new Font("Leelawadee UI", 10.5f, FontStyle.Bold)) using (var fS = new Font("Leelawadee UI", 9f))
            {
                // หัว
                try { using (var ic = Icon.ExtractAssociatedIcon(Assembly.GetExecutingAssembly().Location)) g.DrawIcon(new Icon(ic, S(44), S(44)), new Rectangle(S(20), S(16), S(44), S(44))); } catch { }
                g.DrawString(App.Name, fTitle, ink, S(74), S(14));
                g.DrawString("v" + App.Version + "  ·  " + Setup.T("tag"), fS, soft, S(76), S(46));

                // แถว 1: ตัวช่วย
                bool ok1 = res == null || res.Ok;
                Card(g, S(18), S(80), S(604), S(64));
                Dot(g, S(36), S(100), ok1 ? P.Ok : P.Bad, ok1 ? "✓" : "!");
                g.DrawString(ok1 ? Setup.T("s1ok", App.Version) : Setup.T("s1bad"), fB, ink, S(70), S(90));
                g.DrawString(ok1 ? App.InstallDir : (res.Error ?? ""), fS, soft, new RectangleF(S(70), S(114), S(540), S(20)), new StringFormat { Trimming = StringTrimming.EllipsisPath, FormatFlags = StringFormatFlags.NoWrap });

                // แถว 2: Photoshop
                Card(g, S(18), S(154), S(604), S(64));
                Dot(g, S(36), S(174), ps.Found ? P.Ok : P.Warn, ps.Found ? "✓" : "!");
                g.DrawString(ps.Found ? Setup.T("s2ok", ps.Name) : Setup.T("s2bad"), fB, ink, S(70), S(164));
                g.DrawString(ps.Found ? ps.Path : Setup.T("s2badD"), fS, soft, new RectangleF(S(70), S(188), S(540), S(20)), new StringFormat { Trimming = StringTrimming.EllipsisPath, FormatFlags = StringFormatFlags.NoWrap });

                // แถว 3: ส่วนเสริมใน Chrome (ความสูงคงที่ ไม่ยืดหด)
                Card(g, S(18), S(228), S(604), S(272));
                Dot(g, S(36), S(248), connected ? P.Ok : P.Accent, connected ? "✓" : "3");
                g.DrawString(connected ? Setup.T("s3ok", extVer) : Setup.T("s3wait"), fB, ink, S(70), S(238));
                g.DrawString(connected ? Setup.T("s3ready") : Setup.T("s3steps"), fS, connected ? ink : soft, new RectangleF(S(40), S(272), S(570), S(170)));
            }
        }
        void Card(Graphics g, int x, int y, int w, int h)
        {
            using (var path = Round(new Rectangle(x, y, w, h), (int)(12 * K))) using (var b = new SolidBrush(P.Card)) using (var pen = new Pen(P.Border))
            { g.FillPath(b, path); g.DrawPath(pen, path); }
        }
        void Dot(Graphics g, int x, int y, Color c, string s)
        {
            int d = (int)(24 * K);
            using (var b = new SolidBrush(c)) g.FillEllipse(b, x - d / 2, y - d / 2, d, d);
            using (var f = new Font("Segoe UI", 9.5f, FontStyle.Bold)) using (var w = new SolidBrush(Color.White))
                g.DrawString(s, f, w, new RectangleF(x - d / 2, y - d / 2, d, d), new StringFormat { Alignment = StringAlignment.Center, LineAlignment = StringAlignment.Center });
        }
        static GraphicsPath Round(Rectangle r, int rad)
        {
            var p = new GraphicsPath(); int d = rad * 2;
            p.AddArc(r.X, r.Y, d, d, 180, 90); p.AddArc(r.Right - d, r.Y, d, d, 270, 90);
            p.AddArc(r.Right - d, r.Bottom - d, d, d, 0, 90); p.AddArc(r.X, r.Bottom - d, d, d, 90, 90); p.CloseFigure();
            return p;
        }
        protected override void OnFormClosed(FormClosedEventArgs e) { poll.Stop(); base.OnFormClosed(e); }
    }
}
