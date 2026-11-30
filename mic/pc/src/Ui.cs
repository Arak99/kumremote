// PhoneMic (ไมค์มือถือ) — ชิ้นส่วนหน้าตาแบบทันสมัย (วาดเอง): การ์ดมุมมน, ปุ่มแบน, สวิตช์, ป้าย, แถบเสียง, ช่องรหัส
using System;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Text;
using System.Windows.Forms;

namespace SabaijaiMic
{
    public static class Theme
    {
        public static readonly Color Bg = Color.FromArgb(243, 245, 249), Card = Color.White, Border = Color.FromArgb(228, 231, 238);
        public static readonly Color Ink = Color.FromArgb(17, 24, 39), Soft = Color.FromArgb(107, 114, 128), Faint = Color.FromArgb(156, 163, 175);
        public static readonly Color Green = Color.FromArgb(22, 163, 74), GreenDark = Color.FromArgb(21, 128, 61), GreenSoft = Color.FromArgb(220, 252, 231);
        public static readonly Color Blue = Color.FromArgb(37, 99, 235), BlueSoft = Color.FromArgb(219, 234, 254);
        public static readonly Color Amber = Color.FromArgb(180, 83, 9), AmberSoft = Color.FromArgb(254, 243, 199);
        public static readonly Color Red = Color.FromArgb(220, 38, 38), RedSoft = Color.FromArgb(254, 226, 226);
        public static readonly Color Gray = Color.FromArgb(241, 243, 247);
        public static string FontName = "Segoe UI";
        public static Font F(float size, FontStyle st = FontStyle.Regular) { return new Font(FontName, size, st, GraphicsUnit.Point); }

        public static GraphicsPath Round(RectangleF r, float rad)
        {
            var p = new GraphicsPath(); float d = rad * 2;
            if (rad <= 0) { p.AddRectangle(r); return p; }
            p.AddArc(r.X, r.Y, d, d, 180, 90); p.AddArc(r.Right - d, r.Y, d, d, 270, 90);
            p.AddArc(r.Right - d, r.Bottom - d, d, d, 0, 90); p.AddArc(r.X, r.Bottom - d, d, d, 90, 90);
            p.CloseFigure(); return p;
        }
        public static void Smooth(Graphics g) { g.SmoothingMode = SmoothingMode.AntiAlias; g.TextRenderingHint = TextRenderingHint.ClearTypeGridFit; g.PixelOffsetMode = PixelOffsetMode.HighQuality; }
    }

    /// <summary>การ์ดพื้นขาวมุมมน (ลูกข้างในควรใช้ BackColor = Fill)</summary>
    public class Card : Panel
    {
        public Color Fill = Theme.Card, Line = Theme.Border; public int Radius = 16;
        public Card() { SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.UserPaint | ControlStyles.ResizeRedraw, true); BackColor = Theme.Bg; }
        protected override void OnPaint(PaintEventArgs e)
        {
            Theme.Smooth(e.Graphics);
            using (var p = Theme.Round(new RectangleF(0.5f, 0.5f, Width - 1.5f, Height - 1.5f), Radius))
            using (var b = new SolidBrush(Fill)) using (var pen = new Pen(Line))
            { e.Graphics.FillPath(b, p); if (Line != Color.Empty && Line.A > 0) e.Graphics.DrawPath(pen, p); }
        }
    }

    public enum BtnKind { Primary, Secondary, Ghost, Danger, Link }

    /// <summary>ปุ่มแบนมุมมน มีสีตอนชี้/กด</summary>
    public class FlatBtn : Control
    {
        public BtnKind Kind = BtnKind.Primary; bool hover, down;
        public Color Accent = Theme.Green;
        public FlatBtn() { SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.UserPaint | ControlStyles.SupportsTransparentBackColor | ControlStyles.ResizeRedraw, true); Cursor = Cursors.Hand; Font = Theme.F(10.5f, FontStyle.Bold); }
        protected override void OnMouseEnter(EventArgs e) { hover = true; Invalidate(); base.OnMouseEnter(e); }
        protected override void OnMouseLeave(EventArgs e) { hover = down = false; Invalidate(); base.OnMouseLeave(e); }
        protected override void OnMouseDown(MouseEventArgs e) { down = true; Invalidate(); base.OnMouseDown(e); }
        protected override void OnMouseUp(MouseEventArgs e) { down = false; Invalidate(); base.OnMouseUp(e); }
        protected override void OnTextChanged(EventArgs e) { Invalidate(); base.OnTextChanged(e); }
        protected override void OnEnabledChanged(EventArgs e) { Invalidate(); base.OnEnabledChanged(e); }
        static Color Mix(Color a, Color b, float t) { return Color.FromArgb((int)(a.R + (b.R - a.R) * t), (int)(a.G + (b.G - a.G) * t), (int)(a.B + (b.B - a.B) * t)); }
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; Theme.Smooth(g);
            Color fill, fg, line = Color.Empty;
            switch (Kind)
            {
                case BtnKind.Primary: fill = Accent; fg = Color.White; break;
                case BtnKind.Secondary: fill = Theme.Gray; fg = Theme.Ink; break;
                case BtnKind.Danger: fill = Color.White; fg = Theme.Red; line = Color.FromArgb(252, 202, 202); break;
                case BtnKind.Link: fill = Color.Empty; fg = Theme.Blue; break;
                default: fill = Color.White; fg = Theme.Ink; line = Theme.Border; break;
            }
            if (fill != Color.Empty)
            {
                Color f = fill;
                if (down) f = Mix(fill, Color.Black, 0.12f); else if (hover) f = Kind == BtnKind.Primary ? Mix(fill, Color.Black, 0.07f) : Mix(fill, Color.FromArgb(200, 205, 215), 0.25f);
                if (!Enabled) f = Mix(f, Color.White, 0.5f);
                using (var p = Theme.Round(new RectangleF(0.5f, 0.5f, Width - 1.5f, Height - 1.5f), Math.Min(10, Height / 2f)))
                using (var b = new SolidBrush(f)) { g.FillPath(b, p); if (line != Color.Empty) using (var pen = new Pen(line)) g.DrawPath(pen, p); }
            }
            if (Kind == BtnKind.Link && hover) fg = Color.FromArgb(29, 78, 216);
            TextRenderer.DrawText(g, Text, Font, ClientRectangle, Enabled ? fg : Theme.Faint, TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter | TextFormatFlags.EndEllipsis);
        }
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
            Color track = !Enabled ? Color.FromArgb(229, 231, 235) : on ? Theme.Green : Color.FromArgb(209, 213, 219);
            using (var p = Theme.Round(new RectangleF(0, 0, Width - 1, Height - 1), (Height - 1) / 2f)) using (var b = new SolidBrush(track)) g.FillPath(b, p);
            float d = Height - 6; float x = on ? Width - d - 4 : 3;
            using (var b = new SolidBrush(Color.White)) g.FillEllipse(b, x, 3, d, d);
        }
    }

    /// <summary>ป้ายเล็กมุมมน มีจุดสีนำหน้าได้</summary>
    public class Pill : Control
    {
        public Color Fill = Theme.Gray, Fg = Theme.Ink, Dot = Color.Empty;
        public Pill() { SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.UserPaint | ControlStyles.SupportsTransparentBackColor, true); Font = Theme.F(9.5f, FontStyle.Bold); Height = 28; }
        protected override void OnTextChanged(EventArgs e) { FitWidth(); Invalidate(); base.OnTextChanged(e); }
        public void FitWidth() { var sz = TextRenderer.MeasureText(Text ?? "", Font); Width = sz.Width + 24 + (Dot != Color.Empty ? 14 : 0); }
        public void Set(string t, Color fill, Color fg, Color dot) { if (t == Text && fill == Fill && fg == Fg && dot == Dot) return; Fill = fill; Fg = fg; Dot = dot; Text = t; FitWidth(); Invalidate(); }
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; Theme.Smooth(g);
            using (var p = Theme.Round(new RectangleF(0, 0, Width - 1, Height - 1), (Height - 1) / 2f)) using (var b = new SolidBrush(Fill)) g.FillPath(b, p);
            int x = 12;
            if (Dot != Color.Empty) { using (var b = new SolidBrush(Dot)) g.FillEllipse(b, x, Height / 2 - 4, 8, 8); x += 14; }
            TextRenderer.DrawText(g, Text, Font, new Rectangle(x, 0, Width - x - 8, Height), Fg, TextFormatFlags.VerticalCenter | TextFormatFlags.Left | TextFormatFlags.EndEllipsis);
        }
    }

    /// <summary>แถบเสียงแบบแท่งเลื่อน (ประวัติ ~2 วินาที)</summary>
    public class Meter : Control
    {
        readonly float[] hist = new float[48]; int pos; public bool Active; public Color Bar = Theme.Green;
        public Meter() { SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.UserPaint | ControlStyles.SupportsTransparentBackColor, true); }
        public void Push(float v) { hist[pos] = Math.Max(0, Math.Min(1, v)); pos = (pos + 1) % hist.Length; Invalidate(); }
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; Theme.Smooth(g);
            int n = hist.Length; float gap = 4, w = (Width - gap * (n - 1)) / n;
            for (int i = 0; i < n; i++)
            {
                float v = hist[(pos + i) % n];
                float h = Math.Max(4, (float)Math.Sqrt(v) * Height * 1.1f); if (h > Height) h = Height;
                float x = i * (w + gap), y = (Height - h) / 2f;
                Color c = Active ? Color.FromArgb(90 + (int)(165 * Math.Min(1, v * 2 + 0.2)), Bar) : Color.FromArgb(214, 218, 226);
                using (var p = Theme.Round(new RectangleF(x, y, w, h), w / 2f)) using (var b = new SolidBrush(c)) g.FillPath(b, p);
            }
        }
    }

    /// <summary>รหัส 6 หลักเป็นช่องๆ</summary>
    public class CodeBoxes : Control
    {
        string code = "";
        public string Code { get { return code; } set { code = value ?? ""; Invalidate(); } }
        public CodeBoxes() { SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.UserPaint | ControlStyles.SupportsTransparentBackColor, true); Font = Theme.F(20f, FontStyle.Bold); }
        protected override void OnPaint(PaintEventArgs e)
        {
            var g = e.Graphics; Theme.Smooth(g);
            float gap = 8, mid = 12, w = (Width - gap * 4 - mid) / 6f;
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
