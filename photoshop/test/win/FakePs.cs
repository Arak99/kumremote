// Photoshop ปลอม (ชื่อไฟล์ Photoshop.exe) ไว้ทดสอบบน Windows:
//  - รับการลากเฉพาะ "ไฟล์จริง" (CF_HDROP) เหมือน Photoshop · ของอย่างอื่น (ไฟล์เสมือนของ Chrome) → ปฏิเสธ (ป้ายแดง)
//  - เปิดด้วยชื่อไฟล์ (ตัวที่ 2) → จด ARG แล้วออก เหมือน Photoshop ส่งต่อให้ตัวที่เปิดอยู่
using System; using System.IO; using System.Linq; using System.Threading; using System.Windows.Forms; using System.Drawing;
static class FakePs {
  static string LogP = @"C:\fakeps\log.txt";
  static bool TextMode;
  static void Log(string s) { Directory.CreateDirectory(@"C:\fakeps"); File.AppendAllText(LogP, DateTime.Now.ToString("HH:mm:ss.fff") + " " + s + "\r\n"); }
  [STAThread] static void Main(string[] a) {
    // --text = โปรแกรมปลอมที่รับแค่ตัวหนังสือ (เช่น โปรแกรมจด)
    TextMode = a.Length > 0 && a[0] == "--text";
    if (TextMode) { LogP = @"C:\fakeps\notes.txt"; a = new string[0]; }
    bool first; var mx = new Mutex(true, TextMode ? "FakeNotesOIP" : "FakePhotoshopOIP", out first);
    if (a.Length > 0) Log("ARG:" + a[0]);
    if (!first) return;
    Application.EnableVisualStyles();
    var f = new Form { Text = TextMode ? "Fake Notes (text only)" : "Adobe Photoshop 2027 (fake)", StartPosition = FormStartPosition.Manual, Location = new Point(640, 80), Size = new Size(380, 520), AllowDrop = true, BackColor = Color.FromArgb(40, 40, 40) };
    var lab = new Label { Dock = DockStyle.Fill, ForeColor = Color.White, Text = "FAKE PHOTOSHOP\r\ndrop here", TextAlign = ContentAlignment.MiddleCenter, Font = new Font("Segoe UI", 14) };
    f.Controls.Add(lab); lab.AllowDrop = false;
    DragEventHandler enter = (s, e) => {
      var fm = e.Data.GetFormats();
      bool files = TextMode ? e.Data.GetDataPresent(DataFormats.UnicodeText) : e.Data.GetDataPresent(DataFormats.FileDrop);
      e.Effect = files ? DragDropEffects.Copy : DragDropEffects.None;
      Log((files ? "ENTER-FILES " : "ENTER-REJECT ") + string.Join("|", fm));
    };
    f.DragEnter += enter;
    f.DragOver += (s, e) => { e.Effect = (TextMode ? e.Data.GetDataPresent(DataFormats.UnicodeText) : e.Data.GetDataPresent(DataFormats.FileDrop)) ? DragDropEffects.Copy : DragDropEffects.None; };
    f.DragDrop += (s, e) => {
      if (TextMode) { Log("TEXT:" + e.Data.GetData(DataFormats.UnicodeText)); lab.Text = "GOT TEXT"; return; }
      var fs = e.Data.GetData(DataFormats.FileDrop) as string[];
      Log("HDROP:" + (fs == null ? "" : string.Join("|", fs)) + " at " + e.X + "," + e.Y);
      lab.Text = "GOT FILE\r\n" + (fs == null ? "" : Path.GetFileName(fs[0]));
    };
    Log("START pid=" + System.Diagnostics.Process.GetCurrentProcess().Id);
    Application.Run(f);
  }
}
