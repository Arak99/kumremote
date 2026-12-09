// เมาส์จริง (SendInput) + ถ่ายภาพหน้าจอ ไว้ทดสอบการลากจาก Chrome ไป Photoshop ปลอม
//   move x y · drag x1 y1 x2 y2 shot.png · shot out.png
using System; using System.Runtime.InteropServices; using System.Threading; using System.Drawing; using System.Windows.Forms;
static class MouseTool {
  [StructLayout(LayoutKind.Sequential)] struct MI { public int dx, dy, data, flags, time; public IntPtr extra; }
  [StructLayout(LayoutKind.Sequential)] struct IN { public int type; public MI mi; } // 40 ไบต์บน 64 บิต (ต้องตรงกับ Windows ไม่งั้น SendInput ไม่ทำงาน)
  [DllImport("user32.dll", SetLastError = true)] static extern uint SendInput(uint n, IN[] i, int size);
  [DllImport("user32.dll")] static extern bool SetCursorPos(int x, int y);
  [DllImport("user32.dll")] static extern bool SetProcessDPIAware();
  [DllImport("user32.dll", CharSet = CharSet.Unicode)] static extern IntPtr FindWindow(string cls, string title);
  [DllImport("user32.dll")] static extern bool SetWindowPos(IntPtr h, IntPtr after, int x, int y, int cx, int cy, uint f);
  delegate bool EnumProc(IntPtr h, IntPtr l);
  [DllImport("user32.dll")] static extern bool PostMessage(IntPtr h, uint m, IntPtr w, IntPtr l);
  [DllImport("user32.dll")] static extern bool EnumWindows(EnumProc f, IntPtr l);
  [DllImport("user32.dll", CharSet = CharSet.Unicode)] static extern int GetWindowText(IntPtr h, System.Text.StringBuilder sb, int n);
  [DllImport("user32.dll")] static extern bool IsWindowVisible(IntPtr h);
  static void Btn(int flag) { var i = new IN { type = 0, mi = new MI { flags = flag } }; if (SendInput(1, new[] { i }, Marshal.SizeOf(typeof(IN))) != 1) Console.WriteLine("SendInput failed size=" + Marshal.SizeOf(typeof(IN)) + " err=" + Marshal.GetLastWin32Error()); }
  static void Move(int x, int y) { SetCursorPos(x, y); var i = new IN { type = 0, mi = new MI { flags = 1 } }; SendInput(1, new[] { i }, Marshal.SizeOf(typeof(IN))); }
  static void Shot(string p) { var b = Screen.PrimaryScreen.Bounds; using (var bmp = new Bitmap(b.Width, b.Height)) { using (var g = Graphics.FromImage(bmp)) g.CopyFromScreen(0, 0, 0, 0, b.Size); bmp.Save(p); } }
  [STAThread] static int Main(string[] a) {
    SetProcessDPIAware();
    if (a[0] == "move") { SetCursorPos(int.Parse(a[1]), int.Parse(a[2])); return 0; }
    if (a[0] == "shot") { Shot(a[1]); return 0; }
    // movewin x y [bottom] : ย้าย Photoshop ปลอม (และส่งไปอยู่ใต้หน้าต่างอื่น)
    // under x y : ย้าย Photoshop ปลอมไปไว้ใต้หน้าต่าง Chrome พอดี (Chrome บังบางส่วน)
    if (a[0] == "under") {
      var ps = FindWindow(null, "Adobe Photoshop 2027 (fake)"); IntPtr chrome = IntPtr.Zero;
      EnumWindows((h, l) => { var sb = new System.Text.StringBuilder(256); GetWindowText(h, sb, 256); if (sb.ToString().Contains("OIP test page") && IsWindowVisible(h)) { chrome = h; return false; } return true; }, IntPtr.Zero);
      SetWindowPos(chrome, IntPtr.Zero, 0, 0, 0, 0, 0x1 | 0x2 | 0x10); // Chrome ขึ้นบนสุด (ไม่แย่งโฟกัส)
      SetWindowPos(ps, chrome, int.Parse(a[1]), int.Parse(a[2]), 0, 0, 0x1 | 0x10);
      Console.WriteLine("ps=" + ps + " chrome=" + chrome); return chrome == IntPtr.Zero ? 1 : 0;
    }
    // place <ชื่อบางส่วน> x y w h · close <ชื่อบางส่วน>
    if (a[0] == "place" || a[0] == "close") {
      IntPtr w = IntPtr.Zero;
      EnumWindows((h, l) => { var sb = new System.Text.StringBuilder(256); GetWindowText(h, sb, 256); if (sb.ToString().Contains(a[1]) && IsWindowVisible(h)) { w = h; return false; } return true; }, IntPtr.Zero);
      if (w == IntPtr.Zero) { Console.WriteLine("window not found: " + a[1]); return 1; }
      if (a[0] == "close") { PostMessage(w, 0x10, IntPtr.Zero, IntPtr.Zero); return 0; }
      SetWindowPos(w, IntPtr.Zero, int.Parse(a[2]), int.Parse(a[3]), int.Parse(a[4]), int.Parse(a[5]), 0x10 | 0x40);
      return 0;
    }
    // click x y : คลิกซ้ายจริง 1 ครั้ง · raise <ชื่อบางส่วน> : ยกหน้าต่างขึ้นบน (ไม่แย่งโฟกัส)
    if (a[0] == "click") { Move(int.Parse(a[1]), int.Parse(a[2])); Thread.Sleep(100); Btn(2); Thread.Sleep(60); Btn(4); Thread.Sleep(200); return 0; }
    if (a[0] == "raise") {
      IntPtr w = IntPtr.Zero;
      EnumWindows((h, l) => { var sb = new System.Text.StringBuilder(256); GetWindowText(h, sb, 256); if (sb.ToString().Contains(a[1]) && IsWindowVisible(h)) { w = h; return false; } return true; }, IntPtr.Zero);
      if (w == IntPtr.Zero) { Console.WriteLine("window not found: " + a[1]); return 1; }
      SetWindowPos(w, IntPtr.Zero, 0, 0, 0, 0, 0x1 | 0x2 | 0x10); return 0;
    }
    if (a[0] == "movewin") { var h = FindWindow(null, "Adobe Photoshop 2027 (fake)"); bool bottom = a.Length > 3; SetWindowPos(h, bottom ? new IntPtr(1) : IntPtr.Zero, int.Parse(a[1]), int.Parse(a[2]), 0, 0, 0x1 | 0x10 | (bottom ? 0u : 0x4u)); return h == IntPtr.Zero ? 1 : 0; }
    if (a[0] == "drag") {
      int x1 = int.Parse(a[1]), y1 = int.Parse(a[2]), x2 = int.Parse(a[3]), y2 = int.Parse(a[4]);
      Move(x1, y1); Thread.Sleep(300);
      Btn(2); Thread.Sleep(150);                       // ปุ่มซ้ายลง
      for (int i = 1; i <= 6; i++) { Move(x1 + i * 3, y1 + i * 2); Thread.Sleep(30); } // เริ่มลาก
      for (int i = 1; i <= 40; i++) { Move(x1 + (x2 - x1) * i / 40, y1 + (y2 - y1) * i / 40); Thread.Sleep(35); }
      for (int i = 0; i < 8; i++) { Move(x2 + (i % 2), y2); Thread.Sleep(60); }
      if (a.Length > 5) Shot(a[5]);
      Btn(4);                                          // ปล่อย
      Thread.Sleep(200);
      return 0;
    }
    return 1;
  }
}
