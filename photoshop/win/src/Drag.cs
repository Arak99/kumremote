// Open in Photoshop — ลากรูปจาก Chrome ไปปล่อยใน Photoshop
// ทำงานแบบนี้:
//  1) เริ่มลากรูปใน Chrome → ส่วนเสริมบอก "dragStart" → วาง "แผ่นใส" บางๆ ทับหน้าต่าง Photoshop (อยู่ใต้หน้าต่างอื่นที่บังอยู่)
//     แผ่นใสรับการลากของ Chrome ได้ → ตัวชี้เมาส์ขึ้น "คัดลอก" แทนป้ายแดง
//  2) ระหว่างนั้นส่วนเสริมโหลดรูปตัวใหญ่สุดส่งมา ("dragFile")
//  3) ปล่อยบนแผ่นใส → เก็บแผ่นใส แล้ว "ลากไฟล์จริง" (CF_HDROP เหมือนลากจากเดสก์ท็อป) ลงจุดเดิมทันที
//     Photoshop ได้ไฟล์จริง: มีเอกสาร = ใส่ลงเอกสาร · ไม่มีเอกสาร = เปิดเป็นไฟล์ใหม่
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
            public Point? DropAt; public string Tid, Name, Folder; public bool ByDate = true; public bool Ready, Failed, Done;
        }
        static readonly Dictionary<string, State> states = new Dictionary<string, State>();
        static State active;                       // การลากที่กำลังเกิดขึ้นตอนนี้
        static readonly Dictionary<IntPtr, Sheet> sheets = new Dictionary<IntPtr, Sheet>();
        static Timer tick;
        static Tip tip;

        public static void Start(string token)
        {
            if (string.IsNullOrEmpty(token)) return;
            foreach (var old in states.Values.Where(s => s.DropAt == null).ToList()) Forget(old);
            var st = new State { Token = token };
            states[token] = st; active = st;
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
            var wins = Ps.Windows();
            foreach (var h in sheets.Keys.ToList()) if (!wins.Contains(h)) { sheets[h].Dispose(); sheets.Remove(h); }
            foreach (var h in wins)
            {
                Sheet sh;
                if (!sheets.TryGetValue(h, out sh)) { sh = new Sheet(h); sheets[h] = sh; }
                sh.Follow();
            }
        }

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

        public static void FileReady(string token, string tid, string name, string folder, bool byDate)
        {
            State st;
            if (!states.TryGetValue(token ?? "", out st)) { try { File.Delete(Host.TempOf(tid)); } catch { } return; }
            st.Tid = tid; st.Name = name; st.Folder = folder; st.ByDate = byDate; st.Ready = true;
            if (st.DropAt != null) Later(10, () => Deliver(st));
        }

        public static void Fail(string token)
        {
            State st;
            if (!states.TryGetValue(token ?? "", out st)) return;
            st.Failed = true;
            if (st.DropAt != null) { HideTip(); Forget(st); }
        }

        // จบการลากใน Chrome (ปล่อยที่ไหนก็ได้) → true = ปล่อยใน Photoshop
        public static bool End(string token, string dropEffect)
        {
            State st;
            if (!states.TryGetValue(token ?? "", out st)) return false;
            if (active == st) { active = null; HideSheets(); if (tick != null) tick.Stop(); }
            if (st.DropAt != null) return true;
            // ทางสำรอง (แผ่นใสวางไม่ทัน): Photoshop ไม่รับ แต่เมาส์อยู่บน Photoshop → ส่งไฟล์จริงให้เลย
            string proc;
            if (dropEffect == "none" && Ps.UnderCursor(out proc))
            {
                st.DropAt = Cursor.Position;
                App.Log("drop fallback (dragend over Photoshop) at " + st.DropAt);
                Later(80, () => Deliver(st)); // ตอบส่วนเสริมก่อน แล้วค่อยส่งไฟล์
                return true;
            }
            Forget(st);
            return false;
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
            string path = null;
            try { path = Host.Place(st.Tid, st.Folder, st.ByDate, st.Name); }
            catch (Exception e)
            {
                HideTip();
                App.Log("deliver ERR " + e);
                Host.Event("dropError", new Dictionary<string, object> { { "token", st.Token }, { "message", e.Message } });
                states.Remove(st.Token);
                return;
            }
            DropFile(path, st.DropAt.Value, (eff, err) =>
            {
                HideTip();
                App.Log("dropped " + path + " effect=" + eff + (err != null ? " err=" + err : ""));
                if (err == null && eff != DragDropEffects.None)
                {
                    Host.Event("dropped", new Dictionary<string, object> { { "token", st.Token }, { "path", path }, { "effect", eff.ToString() } });
                    var wins = Ps.Windows(); if (wins.Count > 0) Ps.Front(wins[0]);
                }
                else
                {
                    // ทางสุดท้าย: เปิดไฟล์ใน Photoshop ตรงๆ (ได้ไฟล์ใหม่ แต่ไม่ได้ใส่ลงเอกสารที่เปิดอยู่)
                    string oerr; Ps.Open(path, out oerr);
                    Host.Event(oerr == null ? "dropped" : "dropError", new Dictionary<string, object> { { "token", st.Token }, { "path", path }, { "effect", "open" }, { "message", err ?? "Photoshop did not accept the drop" } });
                }
            });
            states.Remove(st.Token);
        }

        // "ลากไฟล์จริง" ลงที่จุด pt — เหมือนลากไฟล์จากเดสก์ท็อปไปปล่อย:
        //  วางปุ่มใสเล็กๆ ของเราไว้ใต้ตัวชี้ → กดเมาส์ลงบนปุ่มนั้น (กดแทนผู้ใช้) → เริ่มลากไฟล์จริง → ปุ่มหลบไป → ปล่อยเมาส์ → Photoshop ได้ไฟล์
        //  (Windows ยอมเริ่มลากเฉพาะตอนปุ่มเมาส์กดอยู่ และหน้าต่างของเราต้องเป็นตัวที่ถูกกด)
        public static void DropFile(string path, Point pt, Action<DragDropEffects, string> done)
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
                var data = new DataObject();
                var files = new StringCollection(); files.Add(path);
                data.SetFileDropList(files);
                data.SetData("Preferred DropEffect", new MemoryStream(BitConverter.GetBytes((int)DragDropEffects.Copy)));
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
                BackColor = Color.FromArgb(31, 120, 232); Opacity = 0.01; Text = "Open in Photoshop drop";
            }
            protected override CreateParams CreateParams { get { var cp = base.CreateParams; cp.ExStyle |= W.WS_EX_TOOLWINDOW; return cp; } }
        }

        // ---------- แผ่นใสทับ Photoshop ----------
        class Sheet : Form
        {
            readonly IntPtr target;
            public Sheet(IntPtr target)
            {
                this.target = target;
                FormBorderStyle = FormBorderStyle.None; ShowInTaskbar = false; StartPosition = FormStartPosition.Manual;
                BackColor = Color.FromArgb(31, 120, 232); AllowDrop = true; Text = "Open in Photoshop drop sheet";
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
