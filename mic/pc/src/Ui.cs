// PhoneMic (ไมค์มือถือ) — ชิ้นส่วนหน้าตาแบบทันสมัย (วาดเอง): การ์ดมุมมน, ปุ่มแบน, สวิตช์, ป้าย, แถบเสียง, ช่องรหัส
using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Text;
using System.Windows.Forms;

namespace SabaijaiMic
{
    /// <summary>ชุดสี (สว่าง/มืด) + ฟอนต์ IBM Plex Sans Thai ที่ฝังในโปรแกรม (v2.0)</summary>
    public static class Theme
    {
        public static bool Dark;
        public static Color Bg, Card, Border, Ink, Soft, Faint, Gray, RowHi;
        public static Color Green, GreenDark, GreenSoft, Blue, BlueSoft, Amber, AmberSoft, Red, RedSoft;
        // การ์ดสถานะสีเขียวเข้ม (เหมือนกันทั้งสองโหมด)
        public static readonly Color Hero = Color.FromArgb(11, 52, 58), Live = Color.FromArgb(52, 211, 153), Pause = Color.FromArgb(251, 191, 36), Idle = Color.FromArgb(148, 163, 184);
        static Theme() { Apply(false); }
        public static void Apply(bool dark)
        {
            Dark = dark;
            if (dark)
            {
                Bg = Color.FromArgb(11, 15, 20); Card = Color.FromArgb(19, 26, 34); Border = Color.FromArgb(35, 45, 58); Gray = Color.FromArgb(27, 36, 48); RowHi = Color.FromArgb(17, 42, 38);
                Ink = Color.FromArgb(232, 237, 243); Soft = Color.FromArgb(166, 176, 189); Faint = Color.FromArgb(167, 180, 195);
                Green = Color.FromArgb(52, 211, 153); GreenDark = Color.FromArgb(110, 231, 183); GreenSoft = Color.FromArgb(17, 48, 40);
                Blue = Color.FromArgb(96, 165, 250); BlueSoft = Color.FromArgb(23, 37, 64);
                Amber = Color.FromArgb(251, 191, 36); AmberSoft = Color.FromArgb(51, 38, 14);
                Red = Color.FromArgb(248, 113, 113); RedSoft = Color.FromArgb(60, 24, 24);
            }
            else
            {
                Bg = Color.FromArgb(244, 246, 248); Card = Color.White; Border = Color.FromArgb(228, 232, 236); Gray = Color.FromArgb(241, 244, 247); RowHi = Color.FromArgb(241, 251, 246);
                Ink = Color.FromArgb(15, 23, 42); Soft = Color.FromArgb(64, 81, 98); Faint = Color.FromArgb(81, 95, 112);
                Green = Color.FromArgb(8, 122, 88); GreenDark = Color.FromArgb(6, 113, 79); GreenSoft = Color.FromArgb(231, 248, 240);
                Blue = Color.FromArgb(37, 99, 235); BlueSoft = Color.FromArgb(219, 234, 254);
                Amber = Color.FromArgb(180, 83, 9); AmberSoft = Color.FromArgb(254, 243, 199);
                Red = Color.FromArgb(220, 38, 38); RedSoft = Color.FromArgb(254, 226, 226);
            }
        }
        /// <summary>Windows ตั้งให้แอปเป็นโหมดมืดไหม</summary>
        public static bool WindowsDark()
        {
            try { using (var k = Microsoft.Win32.Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Themes\Personalize")) { var v = k == null ? null : k.GetValue("AppsUseLightTheme"); return v is int && (int)v == 0; } } catch { return false; }
        }
        [System.Runtime.InteropServices.DllImport("dwmapi.dll")] static extern int DwmSetWindowAttribute(IntPtr h, int attr, ref int val, int size);
        /// <summary>แถบหัวหน้าต่างสีเข้มตามโหมด (Windows 10 20H1+ / 11)</summary>
        public static void TitleBar(IntPtr h) { try { int v = Dark ? 1 : 0; if (DwmSetWindowAttribute(h, 20, ref v, 4) != 0) DwmSetWindowAttribute(h, 19, ref v, 4); } catch { } }

        public static string FontName = "Segoe UI";
        static System.Drawing.Text.PrivateFontCollection pfc; static FontFamily plex;
        [System.Runtime.InteropServices.DllImport("gdi32.dll")] static extern IntPtr AddFontMemResourceEx(IntPtr pb, uint cb, IntPtr pdv, ref uint pcFonts);
        /// <summary>โหลดฟอนต์ที่ฝังใน exe (PlexReg/PlexBold) — ไม่มีก็ใช้ Leelawadee UI ของ Windows</summary>
        public static void LoadFonts()
        {
            if (plex != null) return;
            try
            {
                pfc = new System.Drawing.Text.PrivateFontCollection();
                foreach (var name in new[] { "PlexReg", "PlexBold" })
                {
                    using (var st = System.Reflection.Assembly.GetExecutingAssembly().GetManifestResourceStream(name))
                    {
                        if (st == null) continue;
                        var data = new byte[st.Length]; st.Read(data, 0, data.Length);
                        IntPtr mem = System.Runtime.InteropServices.Marshal.AllocCoTaskMem(data.Length); // ไม่คืนหน่วยความจำ: ฟอนต์ต้องอยู่ตลอดโปรแกรม
                        System.Runtime.InteropServices.Marshal.Copy(data, 0, mem, data.Length);
                        pfc.AddMemoryFont(mem, data.Length);
                        uint n = 0; AddFontMemResourceEx(mem, (uint)data.Length, IntPtr.Zero, ref n);
                    }
                }
                if (pfc.Families.Length > 0) { plex = pfc.Families[0]; FontName = plex.Name; return; }
            }
            catch { }
            foreach (var ff in FontFamily.Families) if (ff.Name == "Leelawadee UI") FontName = "Leelawadee UI";
        }
        public static Font F(float size, FontStyle st = FontStyle.Regular)
        {
            if (plex != null) try { return new Font(plex, size, st, GraphicsUnit.Point); } catch { }
            return new Font(FontName, size, st, GraphicsUnit.Point);
        }

        /// <summary>เลื่อนตัวหนังสือลงให้อยู่กลางปุ่มตามที่ตาเห็น (ฟอนต์เผื่อที่ใต้บรรทัดไว้มาก คำจึงลอยสูง)</summary>
        public static int Sink(Font f) { var e = InkOf("E", f); return (int)Math.Round(e.Line / 2f - (e.Box.Top + e.Box.Height / 2f)); }
        public struct InkInfo { public RectangleF Box; public int Line; }
        static readonly Dictionary<string, InkInfo> inks = new Dictionary<string, InkInfo>();
        /// <summary>กรอบของตัวหนังสือที่เห็นจริง เมื่อวาดที่มุม (0,0) วัดจากภาพจริงของเครื่องนั้น (จำไว้ วัดครั้งเดียว)</summary>
        public static InkInfo InkOf(string s, Font f)
        {
            string key = s + "|" + f.Name + "|" + f.Size + "|" + f.Style; InkInfo k; if (inks.TryGetValue(key, out k)) return k;
            var fl = TextFormatFlags.NoPadding | TextFormatFlags.SingleLine; const int M = 8;
            var z = TextRenderer.MeasureText(s, f, new Size(999, 999), fl);
            using (var b = new Bitmap(z.Width + M * 2, z.Height + M * 2))
            {
                using (var g = Graphics.FromImage(b)) { g.Clear(Color.White); TextRenderer.DrawText(g, s, f, new Point(M, M), Color.Black, fl); }
                int l = b.Width, t = b.Height, r = -1, d = -1;
                for (int y = 0; y < b.Height; y++) for (int x = 0; x < b.Width; x++) if (b.GetPixel(x, y).G < 150) { l = Math.Min(l, x); r = Math.Max(r, x); t = Math.Min(t, y); d = Math.Max(d, y); }
                k.Line = z.Height; k.Box = r < 0 ? new RectangleF(0, 0, z.Width, z.Height) : new RectangleF(l - M, t - M, r - l + 1, d - t + 1);
            }
            return inks[key] = k;
        }
        public static GraphicsPath Round(RectangleF r, float rad)
        {
            var p = new GraphicsPath(); float d = rad * 2;
            if (rad <= 0) { p.AddRectangle(r); return p; }
            p.AddArc(r.X, r.Y, d, d, 180, 90); p.AddArc(r.Right - d, r.Y, d, d, 270, 90);
            p.AddArc(r.Right - d, r.Bottom - d, d, d, 0, 90); p.AddArc(r.X, r.Bottom - d, d, d, 90, 90);
            p.CloseFigure(); return p;
        }
        public static void Smooth(Graphics g) { g.SmoothingMode = SmoothingMode.AntiAlias; g.TextRenderingHint = TextRenderingHint.ClearTypeGridFit; g.PixelOffsetMode = PixelOffsetMode.HighQuality; }
        public static Color A(int a, Color c) { return Color.FromArgb(a, c); }
        public static Color Mix(Color a, Color b, float t) { return Color.FromArgb((int)(a.R + (b.R - a.R) * t), (int)(a.G + (b.G - a.G) * t), (int)(a.B + (b.B - a.B) * t)); }
    }

    /// <summary>สีของเมนูคลิกขวา/เมนูตั้งค่า ให้เข้ากับโหมดสว่าง/มืด</summary>
    public class MenuColors : ProfessionalColorTable
    {
        public override Color ToolStripDropDownBackground { get { return Theme.Card; } }
        public override Color ImageMarginGradientBegin { get { return Theme.Card; } }
        public override Color ImageMarginGradientMiddle { get { return Theme.Card; } }
        public override Color ImageMarginGradientEnd { get { return Theme.Card; } }
        public override Color MenuBorder { get { return Theme.Border; } }
        public override Color MenuItemBorder { get { return Theme.Gray; } }
        public override Color MenuItemSelected { get { return Theme.Gray; } }
        public override Color MenuItemSelectedGradientBegin { get { return Theme.Gray; } }
        public override Color MenuItemSelectedGradientEnd { get { return Theme.Gray; } }
        public override Color MenuItemPressedGradientBegin { get { return Theme.Gray; } }
        public override Color MenuItemPressedGradientEnd { get { return Theme.Gray; } }
        public override Color SeparatorDark { get { return Theme.Border; } }
        public override Color SeparatorLight { get { return Theme.Border; } }
        public override Color CheckBackground { get { return Theme.GreenSoft; } }
        public override Color CheckSelectedBackground { get { return Theme.GreenSoft; } }
        public override Color CheckPressedBackground { get { return Theme.GreenSoft; } }
        public static void Style(ToolStripDropDown m)
        {
            m.Renderer = new MenuLook();
            m.BackColor = Theme.Card; m.ForeColor = Theme.Ink; m.Font = Theme.F(10f);
            foreach (ToolStripItem it in m.Items) { it.ForeColor = Theme.Ink; if (it is ToolStripMenuItem) it.Padding = new Padding(4, 5, 4, 5); var mi = it as ToolStripMenuItem; if (mi != null && mi.HasDropDownItems) Style(mi.DropDown); }
        }
    }

    /// <summary>การ์ดพื้นขาวมุมมน (ลูกข้างในควรใช้ BackColor = Fill)</summary>
    public class Card : Panel
    {
        Color fill = Theme.Card; public Color Fill { get { return fill; } set { if (fill == value) return; fill = value; Invalidate(); } }
        public Color Line = Theme.Border; public int Radius = 16;
        public Card() { SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.UserPaint | ControlStyles.ResizeRedraw, true); BackColor = Theme.Bg; }
        protected override void OnPaint(PaintEventArgs e)
        {
            Theme.Smooth(e.Graphics);
            using (var p = Theme.Round(new RectangleF(0.5f, 0.5f, Width - 1.5f, Height - 1.5f), Radius))
            using (var b = new SolidBrush(Fill)) using (var pen = new Pen(Line))
            { e.Graphics.FillPath(b, p); if (Line != Color.Empty && Line.A > 0) e.Graphics.DrawPath(pen, p); }
        }
    }

    // Align the visible ink with the centre of the switch, including Thai combining marks.
    public class DeviceLabel : Label
    {
        protected override void OnPaint(PaintEventArgs e)
        {
            if (String.IsNullOrEmpty(Text)) return;
            var ink = Theme.InkOf(Text, Font);
            int y = (int)Math.Round((Height - ink.Box.Height) / 2f - ink.Box.Top);
            var flags = TextFormatFlags.NoPadding | TextFormatFlags.SingleLine | TextFormatFlags.NoPrefix | TextFormatFlags.EndEllipsis;
            if (TextAlign == ContentAlignment.MiddleRight) flags |= TextFormatFlags.Right;
            TextRenderer.DrawText(e.Graphics, Text, Font, new Rectangle(0, y, Width, ink.Line), ForeColor, flags);
        }
    }

    public enum BtnKind { Primary, Secondary, Ghost, Danger, Link }

    /// <summary>ปุ่มแบนมุมมน มีสีตอนชี้/กด</summary>
    public partial class FlatBtn : Control
    {
        public BtnKind Kind = BtnKind.Primary; bool hover, down;
        public Color Accent = Theme.Green;
        public FlatBtn() { SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.UserPaint | ControlStyles.SupportsTransparentBackColor | ControlStyles.ResizeRedraw, true); Cursor = Cursors.Hand; Font = Theme.F(10f, FontStyle.Bold); }
        protected override void OnMouseEnter(EventArgs e) { hover = true; Invalidate(); base.OnMouseEnter(e); }
        protected override void OnMouseLeave(EventArgs e) { hover = down = false; Invalidate(); base.OnMouseLeave(e); }
        protected override void OnMouseDown(MouseEventArgs e) { down = true; Invalidate(); base.OnMouseDown(e); }
        protected override void OnMouseUp(MouseEventArgs e) { down = false; Invalidate(); base.OnMouseUp(e); }
        protected override void OnTextChanged(EventArgs e) { Invalidate(); base.OnTextChanged(e); }
        protected override void OnEnabledChanged(EventArgs e) { Invalidate(); base.OnEnabledChanged(e); }
        static Color Mix(Color a, Color b, float t) { return Theme.Mix(a, b, t); }
        /// <summary>ไอคอนนำหน้าข้อความ: "moon" "sun" "refresh" "gear" "more"</summary>
        public string Glyph;
        /// <summary>สีตัวหนังสือ/ไอคอนเอง (ว่าง = ตามชนิดปุ่ม)</summary>
        public Color Fore = Color.Empty;
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; Theme.Smooth(g);
            Color fill, fg, line = Color.Empty;
            switch (Kind)
            {
                case BtnKind.Primary: fill = Accent; fg = Theme.Dark ? Color.FromArgb(6, 48, 42) : Color.White; break;
                case BtnKind.Secondary: fill = Theme.Gray; fg = Theme.Ink; break;
                case BtnKind.Danger: fill = Color.FromArgb(220, 38, 38); fg = Color.White; break;
                case BtnKind.Link: fill = Color.Empty; fg = Theme.Green; break;
                default: fill = Theme.Card; fg = Theme.Ink; line = Theme.Border; break;
            }
            if (fill != Color.Empty)
            {
                Color f = fill;
                if (down) f = Mix(fill, Theme.Dark ? Color.White : Color.Black, 0.12f); else if (hover) f = Kind == BtnKind.Primary ? Mix(fill, Color.Black, 0.07f) : Mix(fill, Theme.Dark ? Color.White : Color.FromArgb(200, 205, 215), Theme.Dark ? 0.08f : 0.25f);
                if (!Enabled) f = Mix(f, Theme.Card, 0.5f);
                using (var p = Theme.Round(new RectangleF(0.5f, 0.5f, Width - 1.5f, Height - 1.5f), Math.Min(10, Height / 2f)))
                using (var b = new SolidBrush(f)) { g.FillPath(b, p); if (line != Color.Empty) using (var pen = new Pen(line)) g.DrawPath(pen, p); }
            }
            if (Kind == BtnKind.Link && hover) fg = Theme.GreenDark;
            if (Fore != Color.Empty) fg = hover ? Theme.Ink : Fore;
            var rc = ClientRectangle;
            if (Glyph != null)
            {
                bool only = string.IsNullOrEmpty(Text); int gw = 16;
                int tw = only ? 0 : TextRenderer.MeasureText(Text, Font).Width;
                int x0 = only ? (Width - gw) / 2 : (Width - gw - 4 - tw) / 2;
                DrawGlyph(g, Glyph, new RectangleF(x0, (Height - gw) / 2f, gw, gw), Enabled ? fg : Theme.Faint);
                if (only) return;
                rc = new Rectangle(x0 + gw + 4, Theme.Sink(Font), tw + 4, Height);
                TextRenderer.DrawText(g, Text, Font, rc, Enabled ? fg : Theme.Faint, TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.NoPadding);
                return;
            }
            rc.Y += Theme.Sink(Font);
            TextRenderer.DrawText(g, Text, Font, rc, Enabled ? fg : Theme.Faint, (Kind == BtnKind.Link ? TextFormatFlags.Right | TextFormatFlags.NoPadding : TextFormatFlags.HorizontalCenter) | TextFormatFlags.VerticalCenter | TextFormatFlags.EndEllipsis);
        }
    }

    public partial class FlatBtn
    {
        /// <summary>ไอคอนเส้นบางแบบเดียวกันทั้งโปรแกรม (กรอบ 16×16)</summary>
        public static void DrawGlyph(Graphics g, string kind, RectangleF r, Color c)
        {
            float s = r.Width / 24f; float ox = r.X, oy = r.Y;
            Func<float, float, PointF> P = (x, y) => new PointF(ox + x * s, oy + y * s);
            using (var pen = new Pen(c, 2f * s) { StartCap = LineCap.Round, EndCap = LineCap.Round, LineJoin = LineJoin.Round })
            using (var b = new SolidBrush(c))
            {
                switch (kind)
                {
                    case "sun":
                        g.DrawEllipse(pen, ox + 8 * s, oy + 8 * s, 8 * s, 8 * s);
                        for (int i = 0; i < 8; i++) { double a = i * Math.PI / 4; float cs = (float)Math.Cos(a), sn = (float)Math.Sin(a); g.DrawLine(pen, P(12 + cs * 7, 12 + sn * 7), P(12 + cs * 9.5f, 12 + sn * 9.5f)); }
                        break;
                    case "moon":
                        using (var m = new GraphicsPath())
                        {
                            m.AddArc(ox + 3 * s, oy + 3 * s, 18 * s, 18 * s, 0, 270);
                            m.AddArc(ox + 10.136f * s, oy + 1.136f * s, 12.728f * s, 12.728f * s, 225, -180);
                            m.CloseFigure(); g.DrawPath(pen, m);
                        }
                        break;
                    case "refresh":
                        g.DrawArc(pen, ox + 4 * s, oy + 4 * s, 16 * s, 16 * s, 20, 290);
                        g.DrawLine(pen, P(20, 4), P(20, 10)); g.DrawLine(pen, P(20, 10), P(14, 10));
                        break;
                    case "gear":
                        g.DrawLine(pen, P(4, 7), P(13, 7)); g.DrawLine(pen, P(18, 7), P(20, 7)); g.DrawEllipse(pen, ox + 13 * s, oy + 4.5f * s, 5 * s, 5 * s);
                        g.DrawLine(pen, P(4, 17), P(7, 17)); g.DrawLine(pen, P(12, 17), P(20, 17)); g.DrawEllipse(pen, ox + 7 * s, oy + 14.5f * s, 5 * s, 5 * s);
                        break;
                    case "more":
                        for (int i = 0; i < 3; i++) g.FillEllipse(b, ox + (5 + i * 7) * s - 1.6f * s, oy + 12 * s - 1.6f * s, 3.2f * s, 3.2f * s);
                        break;
                }
            }
        }
    }

    /// <summary>เลือกหนึ่งในสอง แบบเดียวกับ FreeTurn: สองช่องกว้างเท่ากัน แผ่นสีเลื่อนไปอยู่ใต้ตัวที่ใช้
    /// ขนาดคงที่ทุกภาษา · Items ที่ขึ้นต้น "@" = ไอคอน (เช่น "@sun")</summary>
    public class Pick2 : Control
    {
        static readonly Dictionary<string, float> from = new Dictionary<string, float>(); // ตำแหน่งแผ่นก่อนสร้างหน้าต่างใหม่ → เลื่อนต่อจากเดิม
        public string[] Items = { "", "" }; public int Sel; public event Action<int> Picked;
        float at = -1; System.Windows.Forms.Timer slide; DateTime t0; float a0; int over = -1;
        public Pick2() { SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.UserPaint | ControlStyles.SupportsTransparentBackColor | ControlStyles.ResizeRedraw, true); Cursor = Cursors.Hand; Font = Theme.F(9f, FontStyle.Bold); }
        public static Color Track { get { return Theme.Mix(Theme.Card, Theme.Green, 0.18f); } }
        /// <summary>เลือกช่อง 0 หรือ 1 (เลือกช่องเดิม = ไม่ทำอะไร)</summary>
        public void Pick(int i) { if (i == Sel || i < 0 || i > 1) return; from[Name] = Sel; if (Picked != null) Picked(i); }
        protected override void OnMouseUp(MouseEventArgs e) { base.OnMouseUp(e); if (e.Button == MouseButtons.Left && ClientRectangle.Contains(e.Location)) Pick(e.X * 2 < Width ? 0 : 1); }
        protected override void OnMouseMove(MouseEventArgs e) { base.OnMouseMove(e); int o = e.X * 2 < Width ? 0 : 1; if (o != over) { over = o; Invalidate(); } }
        protected override void OnMouseLeave(EventArgs e) { base.OnMouseLeave(e); over = -1; Invalidate(); }
        protected override void Dispose(bool d) { if (d && slide != null) { slide.Dispose(); slide = null; } base.Dispose(d); }
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; Theme.Smooth(g);
            if (at < 0)
            {
                at = Sel; float f;
                if (from.TryGetValue(Name, out f))
                {
                    from.Remove(Name); if (f != Sel) { at = a0 = f; t0 = DateTime.Now; }
                    slide = new System.Windows.Forms.Timer { Interval = 15 };
                    slide.Tick += (s, v) => { float k = Math.Min(1f, (float)(DateTime.Now - t0).TotalMilliseconds / 160f); at = a0 + (Sel - a0) * k * (2 - k); if (k >= 1) { at = Sel; slide.Stop(); } Invalidate(); };
                    if (at != Sel) slide.Start();
                }
            }
            float h = Height, w = Width, m = h / 15f, half = w / 2f;
            using (var p = Theme.Round(new RectangleF(0, 0, w - 1, h - 1), (h - 1) / 2f)) using (var b = new SolidBrush(Track)) g.FillPath(b, p);
            using (var p = Theme.Round(new RectangleF(half * at + m, m, half - 1 - 2 * m, h - 1 - 2 * m), (h - 1 - 2 * m) / 2f)) using (var b = new SolidBrush(Theme.Green)) g.FillPath(b, p);
            for (int i = 0; i < 2; i++)
            {
                float lit = i == 0 ? 1 - at : at; // แผ่นสีอยู่ใต้ช่องนี้แค่ไหน สีตัวหนังสือตามแผ่น อ่านออกตลอดตอนเลื่อน
                Color c = lit >= 0.5f ? (Theme.Dark ? Color.FromArgb(6, 48, 42) : Color.White) : over == i ? Theme.Green : Theme.Ink;
                // กลางช่องตามภาพจริง: รางกว้าง w-1 สูง h-1
                float cx = half * i + (half - 1) / 2f, cy = (h - 1) / 2f;
                if (Items[i].StartsWith("@")) { float s = h * 16f / 30f; FlatBtn.DrawGlyph(g, Items[i].Substring(1), new RectangleF(cx - s / 2, cy - s / 2, s, s), c); }
                else
                {
                    // ซ้ายขวา: กลางของคำนั้น · บนล่าง: ใช้ตัว E เป็นหลักทั้งสองคำ ฐานบรรทัดจึงตรงกันเสมอ
                    var k = Theme.InkOf(Items[i], Font).Box; var cap = Theme.InkOf("E", Font).Box;
                    TextRenderer.DrawText(g, Items[i], Font, new Point((int)Math.Round(cx + 0.5f - k.Left - k.Width / 2), (int)Math.Round(cy + 0.5f + h / 80f - cap.Top - cap.Height / 2)), c, TextFormatFlags.NoPadding | TextFormatFlags.SingleLine);
                }
            }
        }
    }

    /// <summary>เมนู: ลูกศรเมนูย่อยสีเดียวกับตัวหนังสือ (โหมดมืดเห็นชัด)</summary>
    public class MenuLook : ToolStripProfessionalRenderer
    {
        public MenuLook() : base(new MenuColors()) { RoundedEdges = false; }
        protected override void OnRenderArrow(ToolStripArrowRenderEventArgs e) { e.ArrowColor = Theme.Ink; base.OnRenderArrow(e); }
    }
    /// <summary>สวิตช์เปิด/ปิด</summary>
    public class Toggle : Control
    {
        bool on; public event EventHandler Changed;
        public bool Checked { get { return on; } set { if (on != value) { on = value; Invalidate(); } } }
        public Toggle() { SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.UserPaint | ControlStyles.SupportsTransparentBackColor, true); Size = new Size(46, 26); Cursor = Cursors.Hand; }
        protected override void OnClick(EventArgs e) { if (!Enabled) return; on = !on; Invalidate(); if (Changed != null) Changed(this, e); base.OnClick(e); }
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; Theme.Smooth(g);
            Color track = !Enabled ? Theme.Gray : on ? Theme.Green : Theme.Dark ? Color.FromArgb(84, 98, 115) : Color.FromArgb(134, 146, 158);
            using (var p = Theme.Round(new RectangleF(0, 0, Width - 1, Height - 1), (Height - 1) / 2f)) using (var b = new SolidBrush(track)) g.FillPath(b, p);
            float d = Height - 6; float x = on ? Width - d - 4 : 3;
            using (var b = new SolidBrush(Color.White)) g.FillEllipse(b, x, 3, d, d);
        }
    }

    /// <summary>ป้ายเล็กมุมมน มีจุดสีนำหน้าได้</summary>
    public class Pill : Control
    {
        public Color Fill = Theme.Gray, Fg = Theme.Ink, Dot = Color.Empty;
        public Pill() { SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.UserPaint | ControlStyles.SupportsTransparentBackColor, true); Font = Theme.F(10f, FontStyle.Bold); Height = 28; }
        protected override void OnTextChanged(EventArgs e) { Invalidate(); base.OnTextChanged(e); }
        public void Set(string t, Color fill, Color fg, Color dot) { if (t == Text && fill == Fill && fg == Fg && dot == Dot) return; Fill = fill; Fg = fg; Dot = dot; Text = t; Invalidate(); }
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; Theme.Smooth(g);
            using (var p = Theme.Round(new RectangleF(0, 0, Width - 1, Height - 1), (Height - 1) / 2f)) using (var b = new SolidBrush(Fill)) g.FillPath(b, p);
            int content = TextRenderer.MeasureText(Text, Font).Width + (Dot == Color.Empty ? 0 : 14);
            int x = Math.Max(4, (Width - content) / 2);
            if (Dot != Color.Empty) { using (var b = new SolidBrush(Dot)) g.FillEllipse(b, x, (Height - 1) / 2f - 4, 8, 8); x += 14; }
            TextRenderer.DrawText(g, Text, Font, new Rectangle(x, Theme.Sink(Font), Width - x - 8, Height), Fg, TextFormatFlags.VerticalCenter | TextFormatFlags.Left | TextFormatFlags.EndEllipsis);
        }
    }

    /// <summary>แถบเสียงแบบแท่งเลื่อน (ประวัติ ~2.8 วิ) — v2.1: มีเสียง = แท่งสูงสีสด, เงียบ = จุดเล็กจางๆ ต่างกันชัด</summary>
    public class Meter : Control
    {
        readonly float[] hist = new float[56]; int pos; public bool Active; public Color Bar = Theme.Live, Rest = Color.FromArgb(70, 255, 255, 255);
        public Meter() { SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.UserPaint | ControlStyles.SupportsTransparentBackColor, true); }
        public void Push(float v) { hist[pos] = Math.Max(0, Math.Min(1, v)); pos = (pos + 1) % hist.Length; Invalidate(); }
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; Theme.Smooth(g);
            int n = hist.Length; float w = 4f, gap = (Width - 1 - w * n) / (n - 1), minH = 4f;
            for (int i = 0; i < n; i++)
            {
                float v = Active ? hist[(pos + i) % n] : 0;
                bool loud = v > 0.12f;
                float h = loud ? Math.Max(minH, v * Height) : minH;
                float x = i * (w + gap), y = (Height - h) / 2f;
                Color c = !Active ? Rest : loud ? Color.FromArgb(150 + (int)(105 * Math.Min(1, v * 1.4f)), Bar) : Color.FromArgb(80, Bar);
                using (var p = Theme.Round(new RectangleF(x, y, w, h), w / 2f)) using (var b = new SolidBrush(c)) g.FillPath(b, p);
            }
        }
    }

    /// <summary>รหัส 6 หลักเป็นช่องๆ</summary>
    public class CodeBoxes : Control
    {
        string code = "";
        public string Code { get { return code; } set { string v = value ?? ""; if (v == code) return; code = v; Invalidate(); } }
        public CodeBoxes() { SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.UserPaint | ControlStyles.SupportsTransparentBackColor, true); Font = Theme.F(20f, FontStyle.Bold); }
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; Theme.Smooth(g);
            float gap = 8, mid = 12, w = (Width - 1 - gap * 4 - mid) / 6f;
            for (int i = 0; i < 6; i++)
            {
                float x = i * (w + gap) + (i >= 3 ? mid - gap : 0) + (i >= 3 ? gap : 0) - (i >= 3 ? gap : 0);
                if (i >= 3) x = 3 * (w + gap) - gap + mid + (i - 3) * (w + gap);
                var r = new RectangleF(x, 0, w, Height - 1);
                using (var p = Theme.Round(r, 10)) using (var b = new SolidBrush(Theme.Gray)) using (var pen = new Pen(Theme.Border)) { g.FillPath(b, p); g.DrawPath(pen, p); }
                string ch = i < code.Length ? code.Substring(i, 1) : "•";
                TextRenderer.DrawText(g, ch, Font, Rectangle.Round(r), i < code.Length ? Theme.Ink : Theme.Faint, TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter);
            }
        }
    }

    /// <summary>โลโก้ PhoneMic (v1.9): มือถือสีขาวมีไมค์ + คลื่นเสียง บนพื้นสี่เหลี่ยมมนไล่สี — สีพื้นบอกสถานะ
    /// แบบเดียวกับ mic/logo/PhoneMic_logo.svg (พิกัดในกรอบ 100×100)</summary>
    public static class MicGlyph
    {
        /// <summary>สีตามสถานะ: เขียว = ส่งเสียงอยู่, ส้ม = พัก/ปิดเสียง, เทา = รอมือถือ</summary>
        public static Color[] Pair(Color state)
        {
            if (state.R > 200 && state.G < 160) return new[] { Color.FromArgb(251, 191, 36), Color.FromArgb(194, 65, 12) };
            if (Math.Abs(state.R - state.G) < 25 && Math.Abs(state.G - state.B) < 25) return new[] { Color.FromArgb(180, 186, 196), Color.FromArgb(91, 99, 114) };
            return new[] { Color.FromArgb(34, 197, 94), Color.FromArgb(14, 116, 144) };
        }
        static GraphicsPath RR(float x, float y, float w, float h, float r)
        {
            var p = new GraphicsPath(); float d = r * 2;
            p.AddArc(x, y, d, d, 180, 90); p.AddArc(x + w - d, y, d, d, 270, 90);
            p.AddArc(x + w - d, y + h - d, d, d, 0, 90); p.AddArc(x, y + h - d, d, d, 90, 90); p.CloseFigure(); return p;
        }
        public static void Draw(Graphics g, RectangleF r, Color state)
        {
            Theme.Smooth(g);
            var c = Pair(state); Color c1 = c[0], c2 = c[1];
            var st = g.Save();
            g.TranslateTransform(r.X, r.Y); g.ScaleTransform(r.Width / 100f, r.Height / 100f);
            bool big = r.Width >= 40;
            using (var bg = RR(0, 0, 100, 100, 24))
            {
                using (var lb = new LinearGradientBrush(new PointF(0, 0), new PointF(100, 100), c1, c2)) g.FillPath(lb, bg);
                using (var gl = new LinearGradientBrush(new PointF(0, -1), new PointF(0, 101), Color.White, Color.White))
                {
                    gl.InterpolationColors = new ColorBlend { Colors = new[] { Color.FromArgb(56, 255, 255, 255), Color.FromArgb(0, 255, 255, 255), Color.FromArgb(0, 255, 255, 255) }, Positions = new[] { 0f, 0.56f, 1f } };
                    g.FillPath(gl, bg);
                }
            }
            if (big) using (var p = RR(25.5f, 15, 40, 76, 11)) using (var b = new SolidBrush(Color.FromArgb(32, 0, 0, 0))) g.FillPath(b, p);
            using (var p = RR(24, 12, 40, 76, 11)) g.FillPath(Brushes.White, p);
            using (var b = new SolidBrush(c2)) using (var p = RR(37.5f, 27, 13, 25, 6.5f)) g.FillPath(b, p);
            using (var pen = new Pen(c2, 4.5f) { StartCap = LineCap.Round, EndCap = LineCap.Round })
            {
                g.DrawArc(pen, 34, 34, 20, 20, 0, 180);
                g.DrawLine(pen, 44, 54, 44, 61);
            }
            if (big) using (var b = new SolidBrush(Color.FromArgb(115, c2))) using (var p = RR(38, 77, 12, 3.5f, 1.75f)) g.FillPath(b, p);
            using (var w1 = new Pen(Color.White, 5.5f) { StartCap = LineCap.Round, EndCap = LineCap.Round })
            using (var w2 = new Pen(Color.FromArgb(179, 255, 255, 255), 5.5f) { StartCap = LineCap.Round, EndCap = LineCap.Round })
            {
                g.DrawArc(w1, 63 - 15, 50 - 15, 30, 30, -53.13f, 106.26f);
                g.DrawArc(w2, 63.39f - 26, 50 - 26, 52, 52, -50.29f, 100.58f);
            }
            g.Restore(st);
        }
        /// <summary>ไอคอนขนาดจริงของจอ (มุมขวาล่าง 16/20/24 จุดตามการขยายจอ) — วาดตรงขนาด ไม่ย่อจากรูปใหญ่ จะได้คม</summary>
        public static Icon MakeIcon(Color c, int size = 32)
        {
            var b = new Bitmap(size, size, System.Drawing.Imaging.PixelFormat.Format32bppArgb);
            using (var g = Graphics.FromImage(b)) { g.Clear(Color.Transparent); Draw(g, new RectangleF(0, 0, size, size), c); }
            return Icon.FromHandle(b.GetHicon());
        }
    }
}
