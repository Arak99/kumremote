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
            try
            {
                path = Host.Place(st.Tid, st.Folder, st.ByDate, st.Name);
                var eff = DropFile(path, st.DropAt.Value);
                HideTip();
                App.Log("dropped " + path + " effect=" + eff);
                Host.Event("dropped", new Dictionary<string, object> { { "token", st.Token }, { "path", path }, { "effect", eff.ToString() } });
                var wins = Ps.Windows(); if (wins.Count > 0) Ps.Front(wins[0]);
            }
            catch (Exception e)
            {
                HideTip();
                App.Log("deliver ERR " + e);
                Host.Event("dropError", new Dictionary<string, object> { { "token", st.Token }, { "message", e.Message }, { "path", path } });
            }
            states.Remove(st.Token);
        }

        // "ลากไฟล์จริง" ลงที่จุด pt ทันที (ปุ่มเมาส์ปล่อยอยู่แล้ว → Windows วางทันทีที่ตำแหน่งตัวชี้)
        // ต้องให้หน้าต่างเล็กๆ ของเราเป็นหน้าต่างหลักก่อน ไม่งั้น Windows ไม่ส่งการขยับเมาส์ให้ (การลากจะค้าง)
        public static DragDropEffects DropFile(string path, Point pt)
        {
            var back = Cursor.Position;
            bool move = Math.Abs(back.X - pt.X) > 2 || Math.Abs(back.Y - pt.Y) > 2;
            if (move) W.SetCursorPos(pt.X, pt.Y);
            var scr = Screen.FromPoint(pt).Bounds;
            var src = new Form { FormBorderStyle = FormBorderStyle.None, ShowInTaskbar = false, StartPosition = FormStartPosition.Manual, Location = new Point(scr.Left, scr.Top), Size = new Size(2, 2), Opacity = 0.01, TopMost = true, Text = "Open in Photoshop drop" };
            bool running = true, cancelled = false;
            var nudge = new System.Threading.Thread(() =>
            {
                // ขยับเมาส์ 1 จุดแล้วกลับ → Windows ทำการวางทันที (ผู้ใช้ไม่รู้สึก) · ค้างเกิน 5 วิ → ยกเลิกเอง
                for (int i = 0; i < 125 && running; i++)
                {
                    System.Threading.Thread.Sleep(40);
                    if (!running) return;
                    W.SetCursorPos(pt.X + 1, pt.Y); W.SetCursorPos(pt.X, pt.Y);
                }
                if (running) { cancelled = true; W.keybd_event(0x1B, 0, 0, UIntPtr.Zero); W.keybd_event(0x1B, 0, 2, UIntPtr.Zero); }
            }) { IsBackground = true };
            try
            {
                src.Show();
                bool fg = W.ForceForeground(src.Handle);
                App.Log("drop: foreground=" + fg + " at " + pt);
                var data = new DataObject();
                var files = new StringCollection(); files.Add(path);
                data.SetFileDropList(files);
                data.SetData("Preferred DropEffect", new MemoryStream(BitConverter.GetBytes((int)DragDropEffects.Copy)));
                nudge.Start();
                var eff = src.DoDragDrop(data, DragDropEffects.Copy | DragDropEffects.Link);
                if (cancelled) throw new TimeoutException("Windows did not finish the drop");
                return eff;
            }
            finally
            {
                running = false;
                if (move) W.SetCursorPos(back.X, back.Y);
                try { src.Close(); src.Dispose(); } catch { }
            }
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
            void Place() { var p = Cursor.Position; Location = new Point(p.X + 18, p.Y + 22); }
        }
    }
}
