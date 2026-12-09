// DragOriginal — ลากรูปจาก Chrome ไปปล่อยที่ไหนก็ได้ ได้ไฟล์ต้นฉบับ
// ทำงานแบบนี้:
//  1) เริ่มลากรูปใน Chrome → ส่วนเสริมบอก "dragStart" → วาง "แผ่นใส" บางๆ คลุมทั้งจอ เว้นรูตรงส่วนของ Chrome ที่มองเห็น
//     (โหมด "เฉพาะ Photoshop" = คลุมแค่หน้าต่าง Photoshop) · ตรง Chrome ไม่มีแผ่น → ลากในหน้าเว็บ/ไปหน้าต่าง Chrome อื่นทำงานเหมือนเดิม
//  2) ระหว่างนั้นส่วนเสริมโหลดรูปตัวใหญ่สุดส่งมา ("dragFile")
//  3) ปล่อยบนแผ่นใส → เก็บแผ่นใส แล้ว "ลากไฟล์จริง" (เหมือนลากจากโฟลเดอร์) ลงจุดเดิมทันที → โปรแกรมนั้นได้ไฟล์จริง
//     ปล่อยบนเดสก์ท็อป/โฟลเดอร์ → ได้ไฟล์ต้นฉบับตรงนั้น (ลบสำเนาของเราทิ้ง ไม่ให้ซ้ำ)
//     โปรแกรมรับแค่ตัวหนังสือ → ส่งลิงก์รูปแทน
using System;
using System.Collections.Generic;
using System.Collections.Specialized;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Windows.Forms;

namespace OpenInPs
{
    static class Drag
    {
        class State
        {
            public string Token; public DateTime Started = DateTime.Now; public DateTime? UpSince;
            public Point? DropAt; public string Tid, Name, Folder, Url, Scope = "all"; public bool ByDate = true; public bool Ready, Failed, Done;
            public IntPtr Source; public uint SourcePid;  // หน้าต่าง Chrome ที่เริ่มลาก
        }
        static readonly uint MyPid = (uint)System.Diagnostics.Process.GetCurrentProcess().Id;
        static readonly Dictionary<string, State> states = new Dictionary<string, State>();
        static State active;                       // การลากที่กำลังเกิดขึ้นตอนนี้
        static readonly Dictionary<IntPtr, Sheet> sheets = new Dictionary<IntPtr, Sheet>();
        static Timer tick;
        static Tip tip;

        public static void Start(string token, string scope)
        {
            if (string.IsNullOrEmpty(token)) return;
            foreach (var old in states.Values.Where(s => s.DropAt == null).ToList()) Forget(old);
            var st = new State { Token = token, Scope = scope == "ps" ? "ps" : "all" };
            st.Source = W.GetAncestor(W.GetForegroundWindow(), W.GA_ROOT);
            W.GetWindowThreadProcessId(st.Source, out st.SourcePid);
            states[token] = st; active = st;
            App.Log("dragStart scope=" + st.Scope + " source=" + ProcName(st.SourcePid) + " (" + ClassOf(st.Source) + ")");
            if (tick == null) { tick = new Timer { Interval = 60 }; tick.Tick += (s, e) => Track(); }
            tick.Start();
            Track();
        }

        // วาง/ย้ายแผ่นใสให้ตรงกับหน้าต่าง Photoshop ทุก 60 มิลลิวินาที ระหว่างลาก
        static void Track()
        {
            var st = active;
            if (st == null) { HideSheets(); tick.Stop(); return; }
            // ปลอดภัยไว้ก่อน: ปล่อยเมาส์นานแล้ว/ลากนานเกิน → เก็บแผ่นใส
            if (!W.ButtonsDown()) { if (st.UpSince == null) st.UpSince = DateTime.Now; }
            else st.UpSince = null;
            if ((st.UpSince != null && (DateTime.Now - st.UpSince.Value).TotalMilliseconds > 2500) || (DateTime.Now - st.Started).TotalMinutes > 3)
            {
                active = null; HideSheets(); tick.Stop(); return;
            }
            var wins = st.Scope == "ps" ? Ps.Windows() : new List<IntPtr> { IntPtr.Zero };   // Zero = แผ่นเต็มจอ
            foreach (var h in sheets.Keys.ToList()) if (!wins.Contains(h)) { sheets[h].Dispose(); sheets.Remove(h); }
            foreach (var h in wins)
            {
                Sheet sh;
                if (!sheets.TryGetValue(h, out sh)) { sh = new Sheet(h); sheets[h] = sh; }
                if (h == IntPtr.Zero) sh.FollowFull(st); else sh.Follow();
            }
        }

        static bool IsOurs(IntPtr h) { uint pid; W.GetWindowThreadProcessId(h, out pid); return pid == MyPid; }

        static void HideSheets()
        {
            foreach (var s in sheets.Values) s.Dispose();
            sheets.Clear();
            if (tip != null) tip.Hide();
        }
        public static void CleanupAll() { active = null; HideSheets(); foreach (var s in states.Values.ToList()) Forget(s); }

        static void Forget(State s)
        {
            states.Remove(s.Token);
            if (active == s) active = null;
            if (!s.Done && s.Tid != null) try { File.Delete(Host.TempOf(s.Tid)); } catch { }
        }

        public static void ShowTip(string text) { if (tip == null) tip = new Tip(); tip.Say(text); }
        public static void HideTip() { if (tip != null) tip.Hide(); }

        // ปล่อยบนแผ่นใส
        public static void DroppedOnSheet(Point pt)
        {
            var st = active;
            if (st == null) return;
            st.DropAt = pt; active = null;
            HideSheets(); tick.Stop();
            App.Log("drop on sheet at " + pt + " ready=" + st.Ready);
            // ต้องรอให้การลากของ Chrome จบก่อน แล้วค่อยลากไฟล์จริงของเราลงไป
            Later(80, () => Deliver(st));
        }
        static void Later(int ms, Action a)
        {
            var t = new Timer { Interval = ms };
            t.Tick += (s, e) => { t.Stop(); t.Dispose(); a(); };
            t.Start();
        }

        public static void FileReady(string token, string tid, string name, string folder, bool byDate, string url)
        {
            State st;
            if (!states.TryGetValue(token ?? "", out st)) { try { File.Delete(Host.TempOf(tid)); } catch { } return; }
            st.Tid = tid; st.Name = name; st.Folder = folder; st.ByDate = byDate; st.Url = url; st.Ready = true;
            if (st.DropAt != null) Later(10, () => Deliver(st));
        }

        public static void Fail(string token)
        {
            State st;
            if (!states.TryGetValue(token ?? "", out st)) return;
            st.Failed = true;
            if (st.DropAt != null) { HideTip(); Forget(st); }
        }

        // จบการลากใน Chrome (ปล่อยที่ไหนก็ได้) → true = ปล่อยในโปรแกรมอื่น (เราจะส่งไฟล์ให้)
        public static bool End(string token, string dropEffect)
        {
            State st;
            if (!states.TryGetValue(token ?? "", out st)) return false;
            if (active == st) { active = null; HideSheets(); if (tick != null) tick.Stop(); }
            if (st.DropAt != null) return true;
            // ทางสำรอง (แผ่นใสวางไม่ทัน / ตรงนั้นไม่มีแผ่นใส): โปรแกรมไม่รับ แต่เมาส์อยู่บนโปรแกรมอื่นที่ไม่ใช่ Chrome → ส่งไฟล์จริงให้เลย
            string proc;
            W.POINT cp; W.GetCursorPos(out cp);
            var under = W.GetAncestor(W.WindowFromPoint(cp), W.GA_ROOT);
            uint upid; W.GetWindowThreadProcessId(under, out upid);
            bool other = st.Scope == "ps" ? Ps.UnderCursor(out proc) : (upid != 0 && upid != st.SourcePid && upid != MyPid && !IsShellTray(under));
            App.Log("dragEnd effect=" + dropEffect + " under=" + ProcName(upid) + " (" + ClassOf(under) + ") source=" + ProcName(st.SourcePid) + " → " + (dropEffect == "none" && other ? "send" : "skip"));
            if (dropEffect == "none" && other)
            {
                st.DropAt = Cursor.Position;
                App.Log("drop fallback (dragend over another program) at " + st.DropAt);
                Later(80, () => Deliver(st)); // ตอบส่วนเสริมก่อน แล้วค่อยส่งไฟล์
                return true;
            }
            Forget(st);
            return false;
        }

        static string ProcName(uint pid)
        {
            try { return pid == 0 ? "-" : System.Diagnostics.Process.GetProcessById((int)pid).ProcessName; } catch { return pid.ToString(); }
        }

        static bool IsShellTray(IntPtr h)
        {
            var c = ClassOf(h);
            return c == "Shell_TrayWnd" || c == "Shell_SecondaryTrayWnd" || c == "NotifyIconOverflowWindow";
        }
        [System.Runtime.InteropServices.DllImport("user32.dll", CharSet = System.Runtime.InteropServices.CharSet.Unicode)]
        static extern int GetClassName(IntPtr h, System.Text.StringBuilder sb, int n);
        static string ClassOf(IntPtr h) { var sb = new System.Text.StringBuilder(128); GetClassName(h, sb, 128); return sb.ToString(); }

        // ข้อมูลของที่ที่ปล่อย: ชื่อโปรแกรม (ภาษาคน), เป็นเดสก์ท็อป/โฟลเดอร์ไหน
        class Target { public IntPtr Root; public string Proc = "", Name = "", Folder; public bool Explorer, Photoshop; }
        static Target TargetAt(Point pt)
        {
            var t = new Target();
            try
            {
                t.Root = W.GetAncestor(W.WindowFromPoint(new W.POINT { X = pt.X, Y = pt.Y }), W.GA_ROOT);
                uint pid; W.GetWindowThreadProcessId(t.Root, out pid);
                var p = System.Diagnostics.Process.GetProcessById((int)pid);
                t.Proc = p.ProcessName;
                t.Photoshop = string.Equals(t.Proc, "Photoshop", StringComparison.OrdinalIgnoreCase);
                var cls = ClassOf(t.Root);
                if (string.Equals(t.Proc, "explorer", StringComparison.OrdinalIgnoreCase))
                {
                    t.Explorer = true;
                    if (cls == "Progman" || cls == "WorkerW") { t.Folder = Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory); t.Name = Setup.T("desktop"); }
                    else { t.Folder = ExplorerFolder(t.Root); t.Name = t.Folder != null ? Path.GetFileName(t.Folder.TrimEnd('\\')) : Setup.T("folder"); if (string.IsNullOrEmpty(t.Name)) t.Name = t.Folder; }
                }
                else
                {
                    try { var d = p.MainModule.FileVersionInfo.FileDescription; t.Name = string.IsNullOrWhiteSpace(d) ? p.ProcessName : d.Trim(); } catch { t.Name = p.ProcessName; }
                    if (t.Photoshop) { var i = Ps.Find(); if (i.Found) t.Name = i.Name; }
                }
            }
            catch { }
            return t;
        }

        // โฟลเดอร์ที่หน้าต่าง Explorer เปิดอยู่ (ถามผ่าน Shell.Application)
        static string ExplorerFolder(IntPtr hwnd)
        {
            try
            {
                var bf = System.Reflection.BindingFlags.GetProperty;
                var im = System.Reflection.BindingFlags.InvokeMethod;
                var t = Type.GetTypeFromProgID("Shell.Application");
                object shell = Activator.CreateInstance(t);
                object wins = t.InvokeMember("Windows", im, null, shell, null);
                int n = Convert.ToInt32(wins.GetType().InvokeMember("Count", bf, null, wins, null));
                for (int i = 0; i < n; i++)
                {
                    object w = wins.GetType().InvokeMember("Item", im, null, wins, new object[] { i });
                    if (w == null) continue;
                    long h = Convert.ToInt64(w.GetType().InvokeMember("HWND", bf, null, w, null));
                    if (h != hwnd.ToInt64()) continue;
                    object doc = w.GetType().InvokeMember("Document", bf, null, w, null);
                    object folder = doc.GetType().InvokeMember("Folder", bf, null, doc, null);
                    object self = folder.GetType().InvokeMember("Self", bf, null, folder, null);
                    var path = Convert.ToString(self.GetType().InvokeMember("Path", bf, null, self, null));
                    if (Directory.Exists(path)) return path;
                }
            }
            catch (Exception e) { App.Log("explorer folder: " + e.Message); }
            return null;
        }

        static void Deliver(State st)
        {
            if (st.Done || st.DropAt == null) return;
            if (st.Failed) { HideTip(); Forget(st); return; }
            if (!st.Ready)
            {
                ShowTip(Setup.T("tipLoading"));
                Host.Event("dropWait", new Dictionary<string, object> { { "token", st.Token } });
                return; // จะมาอีกครั้งตอนไฟล์มาถึง
            }
            st.Done = true;
            states.Remove(st.Token);
            var pt = st.DropAt.Value;
            var tg = TargetAt(pt);
            string path = null;
            try { path = Host.Place(st.Tid, st.Folder, st.ByDate, st.Name); }
            catch (Exception e)
            {
                HideTip();
                App.Log("deliver ERR " + e);
                Host.Event("dropError", new Dictionary<string, object> { { "token", st.Token }, { "message", e.Message } });
                return;
            }
            App.Log("deliver " + path + " → " + tg.Proc + " (" + tg.Name + ")" + (tg.Folder != null ? " folder=" + tg.Folder : ""));
            var data = new DataObject();
            var files = new StringCollection(); files.Add(path);
            data.SetFileDropList(files);
            data.SetData("Preferred DropEffect", new MemoryStream(BitConverter.GetBytes((int)DragDropEffects.Copy)));
            DropData(data, pt, (eff, err) =>
            {
                App.Log("dropped " + path + " effect=" + eff + (err != null ? " err=" + err : ""));
                if (err == null && eff != DragDropEffects.None)
                {
                    HideTip();
                    string where = path;
                    if (tg.Explorer && tg.Folder != null)
                    {
                        // เดสก์ท็อป/โฟลเดอร์ได้ไฟล์ไปแล้ว → ลบสำเนาของเราทิ้ง (ไม่ให้ซ้ำ) เมื่อแน่ใจว่าก๊อปเสร็จ
                        var dest = Path.Combine(tg.Folder, Path.GetFileName(path));
                        where = dest;
                        CleanupAfterCopy(path, dest, 0);
                    }
                    Host.Event("dropped", new Dictionary<string, object> { { "token", st.Token }, { "path", path }, { "where", where }, { "effect", eff.ToString() }, { "target", tg.Name } });
                    if (!tg.Explorer && tg.Root != IntPtr.Zero) Ps.Front(tg.Root);
                    return;
                }
                if (tg.Photoshop)
                {
                    // Photoshop: เปิดไฟล์ตรงๆ แทน (ได้ไฟล์ใหม่)
                    HideTip();
                    string oerr; Ps.Open(path, out oerr);
                    Host.Event(oerr == null ? "dropped" : "dropError", new Dictionary<string, object> { { "token", st.Token }, { "path", path }, { "effect", "open" }, { "target", tg.Name }, { "message", err ?? "Photoshop did not accept the drop" } });
                    return;
                }
                // โปรแกรมไม่รับไฟล์ → ลองส่งเป็นลิงก์รูป (ตัวหนังสือ)
                if (!string.IsNullOrEmpty(st.Url) && st.Url.StartsWith("http"))
                {
                    var td = new DataObject();
                    td.SetData(DataFormats.UnicodeText, st.Url);
                    td.SetData(DataFormats.Text, st.Url);
                    td.SetData("UniformResourceLocatorW", new MemoryStream(System.Text.Encoding.Unicode.GetBytes(st.Url + "\0")));
                    DropData(td, pt, (eff2, err2) =>
                    {
                        HideTip();
                        App.Log("dropped text effect=" + eff2 + (err2 != null ? " err=" + err2 : ""));
                        if (err2 == null && eff2 != DragDropEffects.None)
                            Host.Event("dropped", new Dictionary<string, object> { { "token", st.Token }, { "path", path }, { "effect", "text" }, { "target", tg.Name } });
                        else
                            Host.Event("dropRefused", new Dictionary<string, object> { { "token", st.Token }, { "path", path }, { "target", tg.Name } });
                    });
                    return;
                }
                HideTip();
                Host.Event("dropRefused", new Dictionary<string, object> { { "token", st.Token }, { "path", path }, { "target", tg.Name } });
            });
        }

        // ลบสำเนาของเราเมื่อไฟล์ปลายทางก๊อปครบแล้ว (เช็ก 2, 6, 20, 60 วิ) · ไม่ครบ = เก็บไว้ (ปลอดภัยกว่า)
        static void CleanupAfterCopy(string ours, string dest, int round)
        {
            int[] waits = { 2000, 4000, 14000, 40000 };
            var envDelay = Environment.GetEnvironmentVariable("OIP_CLEAN_MS");
            int wait = waits[Math.Min(round, waits.Length - 1)];
            int d; if (envDelay != null && int.TryParse(envDelay, out d)) wait = d;
            Later(wait, () =>
            {
                try
                {
                    if (File.Exists(dest) && File.Exists(ours) && new FileInfo(dest).Length == new FileInfo(ours).Length)
                    {
                        File.Delete(ours);
                        App.Log("removed duplicate " + ours + " (now at " + dest + ")");
                        return;
                    }
                }
                catch (Exception e) { App.Log("cleanup " + e.Message); }
                if (round < 3) CleanupAfterCopy(ours, dest, round + 1);
                else App.Log("kept " + ours + " (destination not confirmed: " + dest + ")");
            });
        }

        // "ลากไฟล์จริง" ลงที่จุด pt — เหมือนลากไฟล์จากเดสก์ท็อปไปปล่อย:
        //  วางปุ่มใสเล็กๆ ของเราไว้ใต้ตัวชี้ → กดเมาส์ลงบนปุ่มนั้น (กดแทนผู้ใช้) → เริ่มลากไฟล์จริง → ปุ่มหลบไป → ปล่อยเมาส์ → Photoshop ได้ไฟล์
        //  (Windows ยอมเริ่มลากเฉพาะตอนปุ่มเมาส์กดอยู่ และหน้าต่างของเราต้องเป็นตัวที่ถูกกด)
        public static void DropData(DataObject data, Point pt, Action<DragDropEffects, string> done)
        {
            var back = Cursor.Position;
            bool moved = Math.Abs(back.X - pt.X) > 2 || Math.Abs(back.Y - pt.Y) > 2;
            if (W.ButtonsDown()) { done(DragDropEffects.None, "mouse button is held"); return; }
            if (moved) W.SetCursorPos(pt.X, pt.Y);
            var grip = new Grip();
            grip.Bounds = new Rectangle(pt.X - 12, pt.Y - 12, 24, 24);
            bool finished = false;
            Action<DragDropEffects, string> end = (eff, err) =>
            {
                if (finished) return; finished = true;
                try { grip.Close(); grip.Dispose(); } catch { }
                if (moved) W.SetCursorPos(back.X, back.Y);
                done(eff, err);
            };
            grip.MouseDown += (s, e) =>
            {
                if (e.Button != MouseButtons.Left) return;
                var scr = Screen.FromPoint(pt).Bounds;
                grip.Bounds = new Rectangle(scr.Left, scr.Top, 2, 2);       // หลบออกจากใต้ตัวชี้
                // ขยับนิดเดียวแล้วปล่อยเมาส์ (ทำในเธรดอื่น ระหว่างที่ Windows กำลังลาก)
                var t = new System.Threading.Thread(() =>
                {
                    System.Threading.Thread.Sleep(60);
                    W.Mouse(W.MOVE, 1, 0); System.Threading.Thread.Sleep(30);
                    W.Mouse(W.MOVE, -1, 0); System.Threading.Thread.Sleep(30);
                    W.Mouse(W.LEFTUP);
                    // กันค้าง: ถ้ายังไม่จบใน 4 วิ ยกเลิก
                    for (int i = 0; i < 100 && !finished; i++) System.Threading.Thread.Sleep(40);
                    if (!finished) { W.keybd_event(0x1B, 0, 0, UIntPtr.Zero); W.keybd_event(0x1B, 0, 2, UIntPtr.Zero); }
                }) { IsBackground = true };
                t.Start();
                DragDropEffects eff = DragDropEffects.None; string err = null;
                try { eff = grip.DoDragDrop(data, DragDropEffects.Copy | DragDropEffects.Link); }
                catch (Exception ex) { err = ex.Message; }
                end(eff, err);
            };
            grip.Show();
            W.ForceForeground(grip.Handle);
            // ต้องแน่ใจว่าใต้ตัวชี้คือปุ่มของเรา (ไม่งั้นการกดจะไปโดน Photoshop)
            var check = new Timer { Interval = 15 };
            int tries = 0;
            check.Tick += (s, e) =>
            {
                tries++;
                W.POINT p; W.GetCursorPos(out p);
                var h = W.GetAncestor(W.WindowFromPoint(p), W.GA_ROOT);
                if (h == grip.Handle && Math.Abs(p.X - pt.X) <= 2 && Math.Abs(p.Y - pt.Y) <= 2)
                {
                    check.Stop(); check.Dispose();
                    App.Log("drop: press at " + pt);
                    W.Mouse(W.LEFTDOWN);
                    // ถ้าการกดไม่มาถึงใน 1 วิ → ยกเลิก
                    var guard = new Timer { Interval = 1000 };
                    guard.Tick += (a, b) => { guard.Stop(); guard.Dispose(); if (!finished && grip.Visible && grip.Bounds.Width > 2) { W.Mouse(W.LEFTUP); end(DragDropEffects.None, "press did not arrive"); } };
                    guard.Start();
                }
                else if (tries > 40) { check.Stop(); check.Dispose(); end(DragDropEffects.None, "could not place the drop button under the pointer"); }
                else if (tries % 5 == 0) W.SetCursorPos(pt.X, pt.Y);
            };
            check.Start();
        }

        class Grip : Form
        {
            public Grip()
            {
                FormBorderStyle = FormBorderStyle.None; ShowInTaskbar = false; StartPosition = FormStartPosition.Manual; TopMost = true;
                BackColor = Color.FromArgb(31, 120, 232); Opacity = 0.01; Text = "DragOriginal drop";
            }
            protected override CreateParams CreateParams { get { var cp = base.CreateParams; cp.ExStyle |= W.WS_EX_TOOLWINDOW; return cp; } }
        }

        // ---------- แผ่นใส ----------
        class Sheet : Form
        {
            readonly IntPtr target;
            public Sheet(IntPtr target)
            {
                this.target = target;
                FormBorderStyle = FormBorderStyle.None; ShowInTaskbar = false; StartPosition = FormStartPosition.Manual;
                BackColor = Color.FromArgb(31, 120, 232); AllowDrop = true; Text = "DragOriginal drop sheet";
                Opacity = 0.01; // มองไม่เห็น แต่ยังรับการลากได้
                DragEnter += (s, e) => { e.Effect = Pick(e.AllowedEffect); ShowTip(Setup.T("tipDrop")); };
                DragOver += (s, e) => { e.Effect = Pick(e.AllowedEffect); ShowTip(Setup.T("tipDrop")); };
                DragLeave += (s, e) => HideTip();
                DragDrop += (s, e) => DroppedOnSheet(new Point(e.X, e.Y));
            }
            static DragDropEffects Pick(DragDropEffects allowed)
            {
                if ((allowed & DragDropEffects.Copy) != 0) return DragDropEffects.Copy;
                if ((allowed & DragDropEffects.Link) != 0) return DragDropEffects.Link;
                return allowed & DragDropEffects.Move;
            }
            protected override bool ShowWithoutActivation { get { return true; } }
            protected override CreateParams CreateParams
            {
                get { var cp = base.CreateParams; cp.ExStyle |= W.WS_EX_TOOLWINDOW | W.WS_EX_NOACTIVATE; return cp; }
            }

            // แผ่นเต็มจอ: อยู่บนทุกหน้าต่าง แต่ "เว้นรู" ตรงส่วนของหน้าต่าง Chrome (เบราว์เซอร์ต้นทาง ทุกหน้าต่าง) ที่มองเห็นจริงบนจอ
            //  → ลากในหน้าเว็บ/ไปหน้าต่าง Chrome อื่น = Chrome จัดการเองเหมือนเดิม (ส่วนเสริมส่งไฟล์ต้นฉบับให้หน้าเว็บนั้น)
            //  → ปล่อยที่อื่น (เดสก์ท็อป โฟลเดอร์ โปรแกรมอื่น หรือโปรแกรมที่เด้งขึ้นมาบัง Chrome ตอนชี้ปุ่มบนแถบงาน) = ตกลงบนแผ่น
            string lastSig = null; Rectangle lastVs = Rectangle.Empty; bool placed;
            public void FollowFull(State st)
            {
                var vs = SystemInformation.VirtualScreen;
                var sb = new System.Text.StringBuilder();
                var list = new List<Rectangle[]>();   // [rect, isSource]
                W.EnumWindows((h, l) =>
                {
                    if (!W.IsWindowVisible(h) || W.IsIconic(h) || W.Cloaked(h) || IsOurs(h)) return true;
                    var ex = W.GetWindowLong(h, W.GWL_EXSTYLE);
                    if ((ex & W.WS_EX_TOPMOST) != 0) return true;              // อยู่เหนือแผ่นอยู่แล้ว (รวมภาพที่ลากติดเมาส์)
                    var r = W.Frame(h); if (r.W < 8 || r.H < 8) return true;
                    uint pid; W.GetWindowThreadProcessId(h, out pid);
                    bool src = pid == st.SourcePid && ClassOf(h) != "SysDragImage";
                    list.Add(new[] { new Rectangle(r.L, r.T, r.W, r.H), src ? Rectangle.Empty : new Rectangle(1, 1, 1, 1) });
                    sb.Append(src ? 'S' : 'o').Append(r.L).Append(',').Append(r.T).Append(',').Append(r.W).Append(',').Append(r.H).Append(';');
                    return true;
                }, IntPtr.Zero);
                var sig = sb.ToString();
                if (sig != lastSig || vs != lastVs)
                {
                    // ไล่จากบนลงล่าง: ส่วนของ Chrome ที่ไม่มีหน้าต่างอื่นบังอยู่ = รู
                    var covered = new Region(Rectangle.Empty);
                    var hole = new Region(Rectangle.Empty);
                    foreach (var it in list)
                    {
                        var r = it[0];
                        if (it[1].IsEmpty) { var vis = new Region(r); vis.Exclude(covered); hole.Union(vis); vis.Dispose(); }
                        covered.Union(r);
                    }
                    var rg = new Region(new Rectangle(0, 0, vs.Width, vs.Height));
                    hole.Translate(-vs.Left, -vs.Top);
                    rg.Exclude(hole);
                    var old = Region; Region = rg; if (old != null) old.Dispose();
                    covered.Dispose(); hole.Dispose();
                    lastSig = sig;
                }
                if (!Visible) Show();
                if (!placed || vs != lastVs || !TopmostAbove())
                {
                    W.SetWindowPos(Handle, W.HWND_TOP, vs.Left, vs.Top, vs.Width, vs.Height, W.SWP_NOACTIVATE | W.SWP_SHOWWINDOW | W.SWP_NOOWNERZORDER);
                    placed = true; lastVs = vs;
                }
            }
            // หน้าต่างที่อยู่เหนือแผ่นเป็นหน้าต่างลอยค้าง (topmost) ทั้งหมดไหม (= แผ่นอยู่บนสุดของหน้าต่างธรรมดาแล้ว)
            bool TopmostAbove()
            {
                for (var h = W.GetWindow(Handle, W.GW_HWNDPREV); h != IntPtr.Zero; h = W.GetWindow(h, W.GW_HWNDPREV))
                {
                    if (!W.IsWindowVisible(h) || IsOurs(h)) continue;
                    if ((W.GetWindowLong(h, W.GWL_EXSTYLE) & W.WS_EX_TOPMOST) == 0) return false;
                }
                return true;
            }

            // อยู่เหนือ Photoshop พอดี แต่ใต้หน้าต่างอื่นที่บัง Photoshop อยู่ (ไม่บัง Chrome)
            public void Follow()
            {
                var r = W.Frame(target);
                IntPtr after = W.GetWindow(target, W.GW_HWNDPREV);
                while (after != IntPtr.Zero && sheets.Values.Any(s => s.IsHandleCreated && s.Handle == after)) after = W.GetWindow(after, W.GW_HWNDPREV);
                if (after == IntPtr.Zero || (W.GetWindowLong(after, W.GWL_EXSTYLE) & W.WS_EX_TOPMOST) != 0) after = W.HWND_TOP;
                if (!Visible) { Show(); }
                W.SetWindowPos(Handle, after, r.L, r.T, r.W, r.H, W.SWP_NOACTIVATE | W.SWP_SHOWWINDOW | W.SWP_NOOWNERZORDER);
            }
        }

        // ---------- ป้ายเล็กข้างตัวชี้เมาส์ ----------
        class Tip : Form
        {
            readonly Label lab;
            readonly Timer follow;
            public Tip()
            {
                FormBorderStyle = FormBorderStyle.None; ShowInTaskbar = false; StartPosition = FormStartPosition.Manual; TopMost = true;
                BackColor = Color.FromArgb(21, 28, 37); Padding = new Padding(10, 6, 10, 6); AutoSize = true; AutoSizeMode = AutoSizeMode.GrowAndShrink;
                lab = new Label { AutoSize = true, ForeColor = Color.White, Font = new Font("Leelawadee UI", 9.5f), BackColor = Color.Transparent };
                Controls.Add(lab);
                follow = new Timer { Interval = 30 };
                follow.Tick += (s, e) => Place();
                Opacity = 0.94;
            }
            protected override bool ShowWithoutActivation { get { return true; } }
            protected override CreateParams CreateParams
            {
                // คลิก/ลากทะลุได้ (ไม่ขวางการลาก)
                get { var cp = base.CreateParams; cp.ExStyle |= W.WS_EX_TOOLWINDOW | W.WS_EX_NOACTIVATE | W.WS_EX_TRANSPARENT | W.WS_EX_LAYERED | W.WS_EX_TOPMOST; return cp; }
            }
            public void Say(string s)
            {
                if (lab.Text != s) lab.Text = s;
                Place();
                if (!Visible) Show();
                follow.Start();
            }
            public new void Hide() { follow.Stop(); if (Visible) base.Hide(); }
            // อยู่ข้างตัวชี้ แต่ไม่ล้นขอบจอ (ชิดขวา/ล่าง → ย้ายไปอีกด้าน)
            void Place()
            {
                var p = Cursor.Position; var b = Screen.FromPoint(p).WorkingArea; var sz = Size;
                int x = p.X + 18, y = p.Y + 22;
                if (x + sz.Width > b.Right) x = p.X - 12 - sz.Width;
                if (y + sz.Height > b.Bottom) y = p.Y - 12 - sz.Height;
                Location = new Point(Math.Max(b.Left, x), Math.Max(b.Top, y));
            }
        }
    }
}
