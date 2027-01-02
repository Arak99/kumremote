// ถ่ายภาพหน้าต่างโปรแกรมจริงบน Windows (ใช้ตรวจหน้าตา): UiShot.exe <โฟลเดอร์ผล> <exe ที่สร้าง>
using System; using System.Drawing; using System.Drawing.Imaging; using System.IO; using System.Threading; using System.Windows.Forms; using SabaijaiMic;
class UiShot {
  class DummyLink : ILink { public bool L; public void SendText(string s) {} public void Close() {} public bool Local { get { return L; } } }
  static MainForm f; static string outDir;
  [System.Runtime.InteropServices.DllImport("user32.dll")] static extern IntPtr SendMessage(IntPtr h, int msg, IntPtr w, IntPtr l);
  static void Pump(int ms, float level) { var end = DateTime.Now.AddMilliseconds(ms); var r = new Random(1); while (DateTime.Now < end) { if (level >= 0) f.Eng.Level = (float)(level * (0.35 + 0.65 * r.NextDouble())); Application.DoEvents(); Thread.Sleep(20); } }
  static void Inspect(Control parent, string state) {
    var seen = new System.Collections.Generic.List<Control>();
    foreach (Control c in parent.Controls) {
      if (!c.Visible) continue;
      foreach (var other in seen)
        if (c.Bounds.IntersectsWith(other.Bounds))
          Console.WriteLine("FAIL overlap " + state + " " + c + " " + c.Bounds + " with " + other + " " + other.Bounds);
      seen.Add(c);
      var boxes = c as CodeBoxes;
      if (boxes != null && boxes.Code.Length > 0) {
        var digit = TextRenderer.MeasureText("8", c.Font);
        if (digit.Width > (c.Width - 30) / 6 || digit.Height > c.Height) Console.WriteLine("FAIL code " + state);
      }
      if (c is Toggle) {
        Control label = null;
        foreach (Control item in parent.Controls)
          if (item is DeviceLabel && item.Top <= c.Top && item.Bottom >= c.Bottom) label = item;
        if (label == null || Math.Abs(label.Top + label.Height / 2f - c.Top - c.Height / 2f) > 1)
          Console.WriteLine("FAIL switch centre " + state);
      }
      // Editable and scrolling text boxes have their own viewport.
      if (!(c is TextBox) && !String.IsNullOrEmpty(c.Text)) {
        var flags = TextFormatFlags.NoPrefix | (c is Label ? TextFormatFlags.WordBreak : TextFormatFlags.SingleLine);
        if (c is DeviceLabel) flags = TextFormatFlags.SingleLine | TextFormatFlags.NoPrefix | TextFormatFlags.NoPadding;
        int width = c.ClientSize.Width - c.Padding.Horizontal;
        var btn = c as FlatBtn;
        if (btn != null && !String.IsNullOrEmpty(btn.Glyph)) width -= 22;
        if (c is Pill) width -= ((Pill)c).Dot == Color.Empty ? 24 : 38;
        var need = TextRenderer.MeasureText(c.Text, c.Font, new Size(Math.Max(1, width), int.MaxValue), flags);
        if (need.Width > width || need.Height > c.ClientSize.Height - c.Padding.Vertical)
          Console.WriteLine("FAIL text " + state + " " + c.Text + " needs " + need + " in " + c.Bounds);
      }
      Inspect(c, state);
    }
  }
  static void Shot(string name, Form window = null) {
    var target = window ?? f;
    Inspect(target, name);
    using (var b = new Bitmap(target.Width, target.Height)) {
      target.DrawToBitmap(b, new Rectangle(Point.Empty, b.Size));
      b.Save(Path.Combine(outDir, name), ImageFormat.Png);
    }
    Console.WriteLine("saved " + name + " " + target.Size + " font=" + Theme.FontName);
  }
  static void Zoom(string name) {
    string old = f.Eng.Code;
    if (old == null) f.Eng.Code = "123456";
    f.ZoomQr(); Pump(400, -1);
    if (old == null && f.Eng.Code == "123456") f.Eng.Code = null;
    var zoom = Application.OpenForms["zoomQr"];
    if (zoom == null) { Console.WriteLine("FAIL missing zoom window"); return; }
    Shot(name, zoom); zoom.Close(); Pump(200, -1);
  }
  static void Check(bool ok, string message) { Console.WriteLine((ok ? "PASS " : "FAIL ") + message); }
  // กึ่งกลางของสิ่งที่เห็นจริงในแต่ละช่อง เทียบกับกลางช่อง (จุดจอ)
  static RectangleF Ink(Bitmap b, Rectangle r, Color back) {
    int l = int.MaxValue, t = int.MaxValue, rr = -1, bb = -1;
    for (int y = r.Top; y < r.Bottom; y++) for (int x = r.Left; x < r.Right; x++) { var p = b.GetPixel(x, y); if (Math.Abs(p.R - back.R) + Math.Abs(p.G - back.G) + Math.Abs(p.B - back.B) < 150) continue; l = Math.Min(l, x); rr = Math.Max(rr, x); t = Math.Min(t, y); bb = Math.Max(bb, y); }
    return rr < 0 ? RectangleF.Empty : new RectangleF(l, t, rr - l + 1, bb - t + 1);
  }
  static void Centre(string state) {
    foreach (string name in new[] { "langBtn", "themeBtn" }) {
      var c = (Pick2)f.Controls.Find(name, true)[0]; float[] foot = new float[2];
      using (var b = new Bitmap(c.Width, c.Height)) {
        c.DrawToBitmap(b, new Rectangle(Point.Empty, b.Size));
        for (int i = 0; i < 2; i++) {
          bool word = name == "langBtn"; int side = word ? 13 : 9, edge = word ? 4 : 6; // เลี่ยงมุมโค้งของแผ่น
          var cell = new Rectangle(i * c.Width / 2 + side, edge, c.Width / 2 - side * 2, c.Height - edge * 2);
          var ink = Ink(b, cell, i == c.Sel ? Theme.Green : Pick2.Track);
          float dx = ink.Left + ink.Width / 2 - (i * c.Width / 2f + c.Width / 4f), dy = ink.Top + ink.Height / 2 - c.Height / 2f;
          if (c.Items[i] == "English") { var cap = Ink(b, new Rectangle((int)ink.Left, 4, 6, c.Height - 8), i == c.Sel ? Theme.Green : Pick2.Track); dy = cap.Top + cap.Height / 2 - c.Height / 2f; }
          Check(ink.Width > 0 && Math.Abs(dx) <= 1f && Math.Abs(dy) <= (word && i == 0 ? 1.5f : 1f), "centred " + name + " " + c.Items[i] + " " + state + " dx=" + dx + " dy=" + dy + " ink=" + ink);
          // ฐานตัวหนังสือ: แถวล่างสุดของ "ไทย" และของ "E" ตัวแรก
          foot[i] = Ink(b, new Rectangle((int)ink.Left, 4, 7, c.Height - 8), i == c.Sel ? Theme.Green : Pick2.Track).Bottom;
        }
      }
      if (name == "langBtn") Check(Math.Abs(foot[0] - foot[1]) <= 1, "same baseline " + state + " " + foot[0] + " / " + foot[1]);
    }
  }
  static void Places(Control p, System.Collections.Generic.List<string> to) { foreach (Control c in p.Controls) { to.Add(c.GetType().Name + " " + c.Bounds); Places(c, to); } }
  static void KeepsPlace(string state) {
    f.SetLook(null, "th"); Pump(400, -1); var a = new System.Collections.Generic.List<string>(); Places(f, a); var wa = f.Bounds;
    f.SetLook(null, "en"); Pump(400, -1); var b = new System.Collections.Generic.List<string>(); Places(f, b); var wb = f.Bounds;
    var moved = new System.Collections.Generic.List<string>(); for (int i = 0; i < Math.Min(a.Count, b.Count); i++) if (a[i] != b[i]) moved.Add(a[i] + " -> " + b[i]);
    Check(a.Count > 20 && a.Count == b.Count && moved.Count == 0 && wa == wb, "language switch keeps every place " + state + " n=" + a.Count + "/" + b.Count + " window " + wa + "/" + wb + " moved: " + String.Join("; ", moved.ToArray()));
  }
  static void Modal(string name, Action open) {
    bool captured = false;
    using (var timer = new System.Windows.Forms.Timer { Interval = 220 }) {
      timer.Tick += (s, e) => {
        var win = Form.ActiveForm;
        if (win == null || win == f || !win.Modal)
          foreach (Form item in Application.OpenForms) if (item != f && item.Modal && item.Visible) { win = item; break; }
        if (win == null || win == f || !win.Modal) return;
        timer.Stop();
        try { Shot(name + ".png", win); captured = true; }
        finally { win.DialogResult = DialogResult.Cancel; win.Close(); }
      };
      timer.Start();
      open();
    }
    Check(captured, "modal " + name);
  }
  static void MenuShot(string name, ToolStripDropDown m) {
    Pump(160, -1);
    if (!m.Visible) { Console.WriteLine("FAIL missing menu " + name); return; }
    var seen = new System.Collections.Generic.List<Rectangle>();
    foreach (ToolStripItem it in m.Items) {
      if (!it.Available) continue;
      foreach (var other in seen) if (it.Bounds.IntersectsWith(other)) Console.WriteLine("FAIL menu overlap " + name);
      seen.Add(it.Bounds);
      if (String.IsNullOrEmpty(it.Text)) continue;
      var size = TextRenderer.MeasureText(it.Text, it.Font, Size.Empty, TextFormatFlags.SingleLine | TextFormatFlags.NoPadding);
      if (size.Width > it.Width || size.Height > it.Height) Console.WriteLine("FAIL menu text " + name + " " + it.Text);
    }
    using (var bitmap = new Bitmap(m.Width, m.Height)) {
      m.DrawToBitmap(bitmap, new Rectangle(Point.Empty, m.Size));
      bitmap.Save(Path.Combine(outDir, name + ".png"), ImageFormat.Png);
    }
    int index = 0;
    foreach (ToolStripItem item in m.Items) {
      var child = item as ToolStripMenuItem;
      if (child == null || !child.HasDropDownItems) continue;
      child.ShowDropDown();
      MenuShot(name + "_" + ++index, child.DropDown);
      child.HideDropDown();
    }
  }
  static void Menu(string name, ContextMenuStrip m) {
    try { m.Show(f, new Point(80, 60)); MenuShot(name, m); }
    finally { m.Close(); }
  }
  static void Dialogs() {
    const string phone = "Samsung Galaxy S24 Ultra";
    foreach (var theme in new[] { "light", "dark" }) foreach (var lang in new[] { "th", "en" }) {
      var key = "ui_" + theme + "_" + lang + "_";
      f.SetLook(theme, lang); Pump(400, -1);
      Shot(key + "home.png");
      Menu(key + "tray", f.TrayMenu);
      using (var m = f.SettingsMenu()) Menu(key + "settings", m);
      using (var m = f.MicrophoneMenu()) Menu(key + "microphones", m);
      using (var m = f.PhoneMenu("p1", phone)) Menu(key + "phone", m);
      Modal(key + "approval", () => f.Ask(phone));
      Modal(key + "rename", f.Rename);
      Modal(key + "history", f.ShowChangelog);
      foreach (MainForm.Notice kind in Enum.GetValues(typeof(MainForm.Notice))) {
        string arg = kind == MainForm.Notice.Remove ? phone : kind == MainForm.Notice.Browsers ? "Chrome" :
          kind == MainForm.Notice.DownloadError ? L.T("ดาวน์โหลดไม่สำเร็จ โปรดลองอีกครั้ง", "Download failed. Try again.") :
          L.T("ติดตั้งไม่สำเร็จ", "Installation failed.");
        Modal(key + kind, () => f.Prompt(kind, arg, "Chrome"));
      }
      Zoom(key + "zoom.png");
    }
  }
  static void Timing() {
    Check(!MainForm.CanUpdate(true, 59.99, 90) && MainForm.CanUpdate(true, 60, 90), "60 seconds of quiet");
    Check(!MainForm.CanUpdate(false, 0, 9.99) && MainForm.CanUpdate(false, 0, 10), "recent speech after disconnect");
    Check(MainForm.HoldDefault(true, true, 19.99) && !MainForm.HoldDefault(true, true, 20)
      && !MainForm.HoldDefault(true, false, 0) && !MainForm.HoldDefault(false, true, 0), "post-update default grace");
  }
  static void Click(string name) { foreach (Control c in f.Controls.Find(name, true)) if (c is Pick2) { ((Pick2)c).Pick(1 - ((Pick2)c).Sel); return; } else c.GetType().GetMethod("OnClick", System.Reflection.BindingFlags.NonPublic | System.Reflection.BindingFlags.Instance).Invoke(c, new object[] { EventArgs.Empty }); }
  [STAThread] static void Main(string[] a) {
    Application.SetUnhandledExceptionMode(UnhandledExceptionMode.CatchException);
    Application.ThreadException += (o, e) => Console.WriteLine("FAIL crash " + e.Exception);
    try { Run(a); Console.WriteLine("PASS screen test reached the end"); Environment.Exit(0); }
    catch (Exception ex) { Console.WriteLine("FAIL crash " + ex); Environment.Exit(1); }
  }
  static void Run(string[] a) {
    outDir = a[0]; Directory.CreateDirectory(outDir);
    Application.EnableVisualStyles(); Timing();
    // โปรไฟล์ Chrome ปลอมที่เลือกไมค์ตัวอื่นไว้ (ให้เห็นแถว Chrome / Edge แบบต้องแก้)
    try { var cd = System.IO.Path.Combine(BrowserMic.All[0].UserData, "Default"); Directory.CreateDirectory(cd); File.WriteAllText(System.IO.Path.Combine(cd, "Preferences"), "{\"media\":{\"audio_input\":{\"user_preference_ranking\":[\"{0.0.1.00000000}.{womic}\"]}}}"); } catch {}
    f = new MainForm(false, null, null); f.Show(); Pump(4000, -1);
    Shot("ui_1_first_run.png");
    if (a.Length > 1 && File.Exists(a[1])) { Directory.CreateDirectory(Program.Dir); File.Copy(a[1], Installer.InstalledExe, true); try { Installer.AutoStart = true; } catch {} }
    f.Eng.S.phones.Add(new PhoneInfo { id = "p1", name = "Samsung Galaxy S24 Ultra", last = "2026-11-29 17:40" });
    f.Eng.S.phones.Add(new PhoneInfo { id = "p2", name = "Xiaomi Redmi Note 13", last = "2026-11-28 21:05" });
    Pump(1500, -1); Shot("ui_2_idle.png"); Zoom("zoom_th.png");
    var s = new Session(f.Eng, new DummyLink { L = true }) { PhoneId = "p1", PhoneName = "Samsung Galaxy S24 Ultra", Via = "wifi", Authed = true };
    f.Eng.Active = s; Pump(3000, 0.02f); Shot("ui_3a_receiving_silent.png");
    s.Muted = true; Pump(400, 0); Shot("ui_muted.png"); s.Muted = false;
    s.Via = "usb"; Pump(3000, 0.5f); Shot("ui_3_receiving_usb_voice.png"); s.Via = "wifi";
    var s2 = new Session(f.Eng, new DummyLink { L = false }) { PhoneId = "p2", PhoneName = "Xiaomi Redmi Note 13", Via = "net", Authed = true, Paused = true };
    f.Eng.Active = s2; Pump(2000, 0.5f); Shot("ui_4_paused_internet.png");
    // v2.9: ไมค์หลักสลับเอง — ส่งเสียงอยู่ = ไมค์มือถือ, เลิกส่ง 5 วิ = คืนไมค์ปกติ
    try {
      var cab = AudioDevices.Find(AudioDevices.Capture, AudioDevices.CableOut);
      var norm = AudioDevices.NormalMic(null);
      if (cab == null) Console.WriteLine("INFO automic: no VB-CABLE on this machine");
      else {
        f.Eng.Active = s; Pump(2500, 0.5f);
        Console.WriteLine((AudioDevices.DefaultId(AudioDevices.Capture) == cab.Id ? "PASS" : "FAIL") + " automic: phone sending -> default mic is phone mic");
        f.Eng.Active = null; Pump(2000, -1);
        Console.WriteLine((AudioDevices.DefaultId(AudioDevices.Capture) == cab.Id ? "PASS" : "FAIL") + " automic: short drop (2 s) keeps phone mic (no flapping)");
        Pump(5500, -1);
        if (norm == null) Console.WriteLine("INFO automic: no other mic on this machine to switch back to");
        else Console.WriteLine((AudioDevices.DefaultId(AudioDevices.Capture) == norm.Id ? "PASS" : "FAIL") + " automic: stopped -> back to normal mic " + norm.Name);
        Shot("ui_13_normal_mic_row.png");
      }
    } catch (Exception ex) { Console.WriteLine("FAIL automic: " + ex.Message); }
    // v2.15: คอมอัปเดตเอง — ระหว่างมือถือส่งเสียงห้ามอัปเดต (ไมค์ไม่ตัด) · หยุดส่งแล้วอัปเดตเองทันที
    try {
      MainForm.TestNoRealUpdate = true; MainForm.TestLastUpdate = null;
      f.Eng.Active = s; f.Eng.LatestVersion = "99.0"; Pump(2500, 0.5f);
      Console.WriteLine((MainForm.TestLastUpdate == null ? "PASS" : "FAIL") + " auto-update waits while the phone is sending (" + (MainForm.TestLastUpdate ?? "none") + ")");
      Shot("ui_14_update_waits.png");
      f.Eng.Active = null; Pump(2500, -1);
      Check(MainForm.TestLastUpdate == null, "speech blocks update after disconnect");
      Pump(8500, -1);
      Console.WriteLine((MainForm.TestLastUpdate == "auto 99.0" ? "PASS" : "FAIL") + " auto-update starts by itself when the phone stops (" + (MainForm.TestLastUpdate ?? "none") + ")");
      MainForm.QuietSeconds = 2;
      f.Eng.Active = s; MainForm.TestLastUpdate = null; f.Eng.LatestVersion = "99.1";
      Pump(1200, 0.02f);
      Check(MainForm.TestLastUpdate == null, "quiet interval not complete");
      f.Eng.Level = 0.12f; Pump(3000, 0.02f);
      Check(MainForm.TestLastUpdate == null, "threshold resets quiet time and speech blocks installation");
      Pump(8000, 0.02f);
      Check(MainForm.TestLastUpdate == "auto 99.1", "quiet phone can keep sending during automatic update");
      MainForm.QuietSeconds = 60; f.Eng.Active = null;
      f.Eng.LatestVersion = null; Pump(800, -1);
    } catch (Exception ex) { Console.WriteLine("FAIL auto-update: " + ex.Message); }
    // v2.11 กฎ Lab: ทางลัดชื่อมีเลขรุ่น — ตัวเดิม (ชื่อเก่า/รุ่นเก่า) ต้องถูกเปลี่ยนชื่อ ไม่สร้างซ้ำ
    try {
      string desk = Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory);
      foreach (var f0 in Directory.GetFiles(desk, "PhoneMic*.lnk")) File.Delete(f0);
      File.WriteAllText(Path.Combine(desk, "PhoneMic v2.9.lnk"), "x"); File.WriteAllText(Path.Combine(desk, "PhoneMic.lnk"), "x");
      Installer.PlaceShortcuts(false);
      var left = Directory.GetFiles(desk, "PhoneMic*.lnk");
      bool ok = left.Length == 1 && Path.GetFileName(left[0]) == Installer.LnkName;
      Console.WriteLine((ok ? "PASS" : "FAIL") + " shortcut renamed to '" + Installer.LnkName + "' (files: " + string.Join(", ", Array.ConvertAll(left, Path.GetFileName)) + ")");
      Console.WriteLine((f.Text.Contains("v" + Proto.Version) ? "PASS" : "FAIL") + " window title has version: " + f.Text);
      foreach (var f0 in left) File.Delete(f0);
      string box = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments), "Arak Lab Tools", "05 PhoneMic");
      bool made = !Directory.Exists(box); Directory.CreateDirectory(box);
      Installer.PlaceShortcuts(false);
      Console.WriteLine((File.Exists(Path.Combine(box, Installer.LnkName)) ? "PASS" : "FAIL") + " shortcut in the Lab box: " + box);
      if (made) Directory.Delete(box, true); else File.Delete(Path.Combine(box, Installer.LnkName));
    } catch (Exception ex) { Console.WriteLine("FAIL shortcut: " + ex.Message); }
    // กด X → ต้องย่อลงไปซ่อน ไม่ปิดโปรแกรม
    f.Eng.Active = null; Pump(500, -1);
    f.Close(); Pump(1500, -1);
    Console.WriteLine((!f.IsDisposed && !f.Visible ? "PASS" : "FAIL") + " close button hides to tray (disposed=" + f.IsDisposed + " visible=" + f.Visible + ")");
    f.WindowState = FormWindowState.Normal; f.Show(); Pump(800, -1);
    SendMessage(f.Handle, 0x0112, (IntPtr)0xF020, IntPtr.Zero); Pump(1500, -1); // กดปุ่มย่อจริง
    Console.WriteLine((!f.IsDisposed && !f.Visible ? "PASS" : "FAIL") + " minimize hides to tray");
    f.Show(); f.WindowState = FormWindowState.Normal; Pump(800, -1);
    Console.WriteLine((f.Visible && f.WindowState == FormWindowState.Normal ? "PASS" : "FAIL") + " can show again");
    Shot("ui_5_after_reopen.png");
    // v2.6: เปิดกลับด้วยทางจริง (คลิกไอคอนมุมขวาล่าง / เปิดโปรแกรมซ้ำ = ShowMe) หลังซ่อนด้วยปุ่มย่อ และหลังกด X
    var showMe = typeof(MainForm).GetMethod("ShowMe", System.Reflection.BindingFlags.NonPublic | System.Reflection.BindingFlags.Instance);
    SendMessage(f.Handle, 0x0112, (IntPtr)0xF020, IntPtr.Zero); Pump(1500, -1);
    showMe.Invoke(f, null); Pump(2000, -1);
    Console.WriteLine((f.Visible && f.WindowState == FormWindowState.Normal ? "PASS" : "FAIL") + " tray click / second launch shows window after minimize (visible=" + f.Visible + " state=" + f.WindowState + ")");
    f.Close(); Pump(1500, -1);
    showMe.Invoke(f, null); Pump(2000, -1);
    Console.WriteLine((f.Visible && f.WindowState == FormWindowState.Normal ? "PASS" : "FAIL") + " tray click / second launch shows window after X (visible=" + f.Visible + " state=" + f.WindowState + ")");
    SendMessage(f.Handle, 0x0112, (IntPtr)0xF020, IntPtr.Zero); Pump(100, -1); showMe.Invoke(f, null); Pump(2000, -1);
    Console.WriteLine((f.Visible && f.WindowState == FormWindowState.Normal ? "PASS" : "FAIL") + " show right after minimize is not hidden again by the old timer (visible=" + f.Visible + ")");
    Click("updBtn"); Pump(1500, -1); Shot("ui_6_check_update.png");
    // v2.0: โหมดมืด + ภาษาอังกฤษ
    f.SetLook("dark", "th"); f.Eng.Active = s; Pump(2500, 0.5f); Shot("ui_7_dark_receiving.png");
    f.Eng.Active = s2; Pump(1500, 0.5f); Shot("ui_8_dark_paused.png");
    f.Eng.Active = null; Pump(1000, -1); Shot("ui_9_dark_idle.png");
    f.SetLook("light", "en"); f.Eng.Active = s; Pump(2500, 0.5f); Shot("ui_10_english_receiving.png");
    f.SetLook("dark", "en"); f.Eng.Active = null; Pump(1500, -1); Shot("ui_11_dark_english_idle.png"); Zoom("zoom_en.png");
    Console.WriteLine((f.Controls.Find("themeBtn", false).Length == 1 ? "PASS" : "FAIL") + " rebuilt after theme change");
    Click("langBtn"); Pump(800, -1);
    Console.WriteLine((L.En == false ? "PASS" : "FAIL") + " language button outside switches language");
    Shot("ui_12_after_lang_button.png");
    foreach (string look in new[] { "light", "dark" }) { f.SetLook(look, "th"); Pump(500, -1); Centre(look + " th"); f.SetLook(look, "en"); Pump(500, -1); Centre(look + " en"); KeepsPlace(look); }
    Click("langBtn"); Pump(60, -1); Shot("ui_15_sliding.png"); Pump(500, -1);
    Dialogs();
    f.SetLook("auto", "th"); Pump(500, -1);
  }
}
