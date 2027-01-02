// BackgroundOff - ตัวเช็กอัตโนมัติ (Task Scheduler เรียกทุก 2 นาที เช็กเสร็จแล้วจบ ไม่ค้างเบื้องหลัง)
// ปิดเฉพาะตัวที่ "ค้าง": ไม่มีหน้าต่างเปิดอยู่ + ไม่ได้กำลังทำงาน + เจอแบบนี้ 2 รอบติดกัน
// v1.9: ตัวของ Creative Cloud ที่หมุนกินเครื่องค้างราว 10 นาทีโดยไม่ได้โหลดหรือเขียนอะไร ปิดเฉพาะตัวนั้น แม้โปรแกรม Adobe เปิดอยู่
// ใช้: BackgroundOffAuto.exe <ไฟล์บันทึก> [now]   (now = ปิดเลยไม่รอรอบสอง, exit code = จำนวนที่ปิด)
using System; using System.Collections.Generic; using System.Diagnostics; using System.Globalization; using System.IO;
using System.Linq; using System.Runtime.InteropServices; using System.Text; using System.Text.RegularExpressions; using System.Threading;

static class Auto {
  delegate bool EnumProc(IntPtr h, IntPtr l);
  [DllImport("user32.dll")] static extern bool EnumWindows(EnumProc f, IntPtr l);
  [DllImport("user32.dll")] static extern bool IsWindowVisible(IntPtr h);
  [DllImport("user32.dll")] static extern IntPtr GetWindow(IntPtr h, uint c);
  [DllImport("user32.dll")] static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
  [DllImport("kernel32.dll")] static extern IntPtr OpenProcess(uint a, bool i, int pid);
  [DllImport("kernel32.dll")] static extern bool CloseHandle(IntPtr h);
  [DllImport("kernel32.dll", CharSet = CharSet.Unicode)] static extern bool QueryFullProcessImageName(IntPtr h, uint f, StringBuilder s, ref uint n);
  [DllImport("kernel32.dll")] static extern bool GetProcessTimes(IntPtr h, out long c, out long e, out long k, out long u);
  [StructLayout(LayoutKind.Sequential)] struct IO { public ulong rc, wc, oc, rb, wb, ob; }
  [DllImport("kernel32.dll")] static extern bool GetProcessIoCounters(IntPtr h, out IO c);

  class P { public int Id; public string Name, Path = ""; public bool Win; public long Cpu, Start; public ulong Written; }
  class G { public string Name; public Func<P, bool> Mine; public Func<P, bool> Main; public bool Ask; }
  class S { public int Streak, Back; public string Last = "none"; public DateTime Seen = DateTime.MinValue, Pause = DateTime.MinValue; }

  static readonly string[] CcUi = { "Creative Cloud", "Creative Cloud UI Helper" };
  static readonly string[] CcHelp = { "Creative Cloud Helper", "CreativeCloudHelper", "CoreSync", "Adobe Desktop Service", "AdobeDesktopService", "CCXProcess", "CCLibrary", "AdobeIPCBroker", "Adobe CEF Helper", "AdobeCEFHelper", "AdobeNotificationClient" };
  static readonly string[] Inst = { "Adobe Installer", "AdobeInstaller", "HDHelper", "Adobe Update Helper" };
  static readonly string[] AcroMain = { "Acrobat", "AcroRd32", "acrodist" };
  static readonly string[] AcroHelp = { "acrotray", "AdobeCollabSync", "AcrobatNotificationClient", "FullTrustNotifier", "AcroCEF", "RdrCEF" };
  static readonly Regex Apps = new Regex(@"^(Photoshop|Illustrator|AfterFX|aerender|Adobe Premiere Pro|Adobe Media Encoder|Bridge$|Adobe Bridge|Lightroom|InDesign|Adobe Audition|Animate$|Dreamweaver$|Character Animator$|InCopy$|XD$)", RegexOptions.IgnoreCase);
  static bool In(string[] a, string n) { return a.Any(x => string.Equals(x, n, StringComparison.OrdinalIgnoreCase)); }
  static bool Has(string s, string t) { return s.IndexOf(t, StringComparison.OrdinalIgnoreCase) >= 0; }

  static string LogPath, Dir;
  static void Log(string m) {
    string line = DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss", CultureInfo.InvariantCulture) + "  [Auto] " + m + "\r\n";
    for (int i = 0; i < 5; i++) {
      try {
        Directory.CreateDirectory(Path.GetDirectoryName(LogPath));
        if (File.Exists(LogPath) && new FileInfo(LogPath).Length > 1000000) { var a = File.ReadAllLines(LogPath); File.WriteAllLines(LogPath, a.Skip(a.Length - 1500).ToArray(), new UTF8Encoding(true)); }
        File.AppendAllText(LogPath, line, new UTF8Encoding(true)); return;
      } catch { Thread.Sleep(200); }
    }
  }

  static List<P> Snap() {
    var win = new HashSet<int>();
    EnumWindows((h, l) => { if (IsWindowVisible(h) && GetWindow(h, 4) == IntPtr.Zero) { uint p; GetWindowThreadProcessId(h, out p); win.Add((int)p); } return true; }, IntPtr.Zero);
    int me = Process.GetCurrentProcess().SessionId; var r = new List<P>();
    foreach (var q in Process.GetProcesses()) {
      try {
        bool inst = In(Inst, q.ProcessName) || string.Equals(q.ProcessName, "Setup", StringComparison.OrdinalIgnoreCase);
        if (q.SessionId != me && !inst) continue;
        var p = new P { Id = q.Id, Name = q.ProcessName, Win = win.Contains(q.Id) };
        IntPtr h = OpenProcess(0x1000, false, q.Id);
        if (h != IntPtr.Zero) {
          uint n = 1024; var sb = new StringBuilder(1024); if (QueryFullProcessImageName(h, 0, sb, ref n)) p.Path = sb.ToString();
          long c, e, k, u; if (GetProcessTimes(h, out c, out e, out k, out u)) { p.Cpu = (k + u) / 10000; p.Start = c; }
          IO io; if (GetProcessIoCounters(h, out io)) p.Written = io.wb;
          CloseHandle(h);
        }
        r.Add(p);
      } catch { } finally { q.Dispose(); }
    }
    return r;
  }

  // โปรแกรมทำงานของ Adobe ที่เปิดอยู่ (นับแม้ไม่มีหน้าต่าง เช่น กำลัง Render) · Acrobat นับเมื่อมีหน้าต่าง
  static bool AppOpen(List<P> a) {
    return a.Any(p => (Apps.IsMatch(p.Name) && (p.Path == "" || Has(p.Path, "\\Adobe"))) || (In(AcroMain, p.Name) && p.Win)
      || (p.Win && Has(p.Path, "\\Adobe\\") && Has(p.Path, "\\Program Files") && !Has(p.Path, "\\Common Files\\") && !Has(p.Path, "\\Adobe Creative Cloud") && !Has(p.Path, "\\Adobe Sync\\") && !Has(p.Path, "\\Acrobat") && !In(CcHelp, p.Name)));
  }
  static bool Installing(List<P> a) {
    return a.Any(p => In(Inst, p.Name) || Has(p.Path, "\\Adobe Desktop Common\\HDBox\\") || (string.Equals(p.Name, "Setup", StringComparison.OrdinalIgnoreCase) && p.Path == ""));
  }
  static bool CcWindow(List<P> a) { return a.Any(p => p.Win && In(CcUi, p.Name)); }

  static readonly G[] Groups = {
    new G { Name = "Creative Cloud", Mine = p => In(CcUi, p.Name), Main = p => true },
    new G { Name = "ตัวช่วย Adobe", Mine = p => In(CcHelp, p.Name) || (string.Equals(p.Name, "node", StringComparison.OrdinalIgnoreCase) && Has(p.Path, "\\Adobe\\")), Main = p => false },
    new G { Name = "Acrobat", Mine = p => In(AcroMain, p.Name) || In(AcroHelp, p.Name), Main = p => In(AcroMain, p.Name), Ask = true },
    new G { Name = "ACDSee", Mine = p => Has(p.Path, "\\ACD Systems\\"), Main = p => true, Ask = true } };

  static string Blocked(G g, List<P> a) {   // null = ไม่มีใครใช้อยู่
    if (a.Any(p => g.Mine(p) && g.Main(p) && p.Win)) return "open";
    if (g == Groups[0] && Installing(a)) return "working";
    if (g == Groups[1]) { if (CcWindow(a) || AppOpen(a)) return "open"; if (Installing(a)) return "working"; }
    return null;
  }

  static Dictionary<string, S> Load(string f) {
    var d = Groups.ToDictionary(g => g.Name, g => new S());
    try { foreach (var l in File.ReadAllLines(f)) { var c = l.Split('|'); if (c.Length == 6 && d.ContainsKey(c[0])) d[c[0]] = new S { Last = c[1], Streak = int.Parse(c[2]), Back = int.Parse(c[3]), Seen = new DateTime(long.Parse(c[4])), Pause = new DateTime(long.Parse(c[5])) }; } } catch { }
    return d;
  }

  [STAThread] static int Main(string[] args) {
    Dir = Path.GetDirectoryName(typeof(Auto).Assembly.Location); LogPath = args.Length > 0 ? args[0] : Path.Combine(Dir, "auto.log");
    bool now = args.Contains("now"), made; int closed = 0;
    using (var mx = new Mutex(true, "Local\\BackgroundOffAuto", out made)) {
      if (!made && !(now && mx.WaitOne(15000))) return 0;
      try { closed = Work(now); } catch (Exception e) { Log("ผิดพลาด: " + e.Message); return 0; } finally { mx.ReleaseMutex(); }
    }
    return closed;
  }

  static int Work(bool now) {
    string sf = Path.Combine(Dir, "auto-state.txt"); var st = Load(sf); var t = DateTime.Now; int closed = 0;
    var a = Snap(); if (!now) { int h = Hot(a, t); if (h > 0) { closed += h; Thread.Sleep(700); a = Snap(); } }
    var res = new Dictionary<G, string>();
    foreach (var g in Groups) res[g] = !a.Any(g.Mine) ? "none" : (Blocked(g, a) ?? "?");
    if (res.Values.Contains("?")) {
      Thread.Sleep(now ? 3000 : 5000);
      var b = Snap(); var old = a.ToDictionary(p => p.Id);
      Func<Func<P, bool>, bool> busy = m => {
        long cpu = 0; ulong w = 0;
        foreach (var p in b.Where(m)) { P o; if (!old.TryGetValue(p.Id, out o) || o.Name != p.Name) { cpu += 1000; continue; } cpu += p.Cpu - o.Cpu; w += p.Written - o.Written; }
        return cpu > 200 || w > 512 * 1024;
      };
      foreach (var g in Groups.Where(x => res[x] == "?").ToList()) {
        // Creative Cloud กับตัวช่วยโหลดอัปเดตร่วมกัน ต้องเงียบทั้งคู่
        bool work = g.Name == "Acrobat" || g.Name == "ACDSee" ? busy(g.Mine) : busy(p => Groups[0].Mine(p) || Groups[1].Mine(p));
        res[g] = !b.Any(g.Mine) ? "none" : (Blocked(g, b) ?? (work ? "working" : "leftover"));
      }
      a = b;
    }
    foreach (var g in Groups) {
      var s = st[g.Name]; string r = res[g];
      if (r != s.Last && !(r == "none" && s.Last == "closed")) Log(g.Name + ": " + (r == "none" ? "ไม่มี" : r == "open" ? "ใช้งานอยู่" : r == "working" ? "ไม่มีหน้าต่างแต่กำลังทำงาน" : "ค้างอยู่") + " " + string.Join(", ", a.Where(g.Mine).Select(p => p.Name + (p.Win ? "*" : "")).Distinct()));
      if (r == "open") s.Back = 0;
      if (r != "leftover") { s.Streak = 0; if (!(r == "none" && s.Last == "closed")) s.Last = r; s.Seen = t; continue; }
      s.Streak = (t - s.Seen).TotalMinutes < 15 ? s.Streak + 1 : 1; s.Seen = t;
      if (s.Last == "closed") { s.Back++; if (s.Back >= 4) { s.Back = 0; s.Pause = t.AddHours(1); Log(g.Name + ": กลับมาเองหลังปิดหลายรอบ พักไว้ 1 ชั่วโมง"); } }
      s.Last = "leftover";
      if (!now && (s.Streak < 2 || t < s.Pause)) continue;
      closed += Close(g); s.Streak = 0; s.Last = "closed";
    }
    File.WriteAllLines(sf, st.Select(k => string.Join("|", new[] { k.Key, k.Value.Last, k.Value.Streak.ToString(), k.Value.Back.ToString(), k.Value.Seen.Ticks.ToString(), k.Value.Pause.Ticks.ToString() })).ToArray(), new UTF8Encoding(false));
    return closed;
  }

  // ตัวที่หมุนค้าง: เทียบเวลา CPU กับรอบก่อน (ห่างกัน ~2 นาที) เกิน 35% ของ 1 คอร์ และแทบไม่เขียนข้อมูล ติดกัน 5 รอบ = ปิดเฉพาะตัวนั้น
  static int Hot(List<P> a, DateTime t) {
    string f = Path.Combine(Dir, "auto-hot.txt"); var old = new Dictionary<string, string[]>(); var kills = new List<long>(); long prev = 0; bool told = false; int n = 0;
    try {
      foreach (var l in File.ReadAllLines(f)) {
        var c = l.Split('|');
        if (c[0] == "time") prev = long.Parse(c[1]);
        else if (c[0] == "kill") { long k = long.Parse(c[1]); if (t.Ticks - k < TimeSpan.TicksPerHour) kills.Add(k); }
        else if (c[0] == "told") told = true;
        else if (c[0] == "p" && c.Length == 6) old[c[1] + "|" + c[2]] = c;
      }
    } catch { old.Clear(); }
    double ms = (t - new DateTime(prev)).TotalMilliseconds; bool skip = CcWindow(a) || Installing(a) || ms < 5000 || ms > 600000;
    var o = new List<string>();
    foreach (var p in a.Where(x => x.Start != 0 && !In(Inst, x.Name) && (Groups[0].Mine(x) || Groups[1].Mine(x)))) {
      string[] c; int streak = 0; double pct = 0;
      if (!skip && old.TryGetValue(p.Id + "|" + p.Start, out c)) {
        pct = (p.Cpu - long.Parse(c[3])) * 100.0 / ms; double mb = (p.Written - (double)ulong.Parse(c[4])) / 1048576;
        if (pct >= 35 && mb < 5) streak = int.Parse(c[5]) + 1;
      }
      if (streak >= 5) {
        string what = p.Name + " หมุนค้างกินเครื่อง " + pct.ToString("0", CultureInfo.InvariantCulture) + "% ของ 1 คอร์";
        if (kills.Count >= 3) { if (!told) Log("ตัวที่หมุนค้าง: " + what + " กลับมาค้างอีกหลังปิด 3 ครั้งใน 1 ชั่วโมง พักไว้ก่อน"); told = true; streak = 4; }
        else try {
          using (var q = Process.GetProcessById(p.Id)) if (q.ProcessName == p.Name) { q.Kill(); q.WaitForExit(3000); }
          kills.Add(t.Ticks); n++; Log("ตัวที่หมุนค้าง: ปิด " + what + " แล้ว" + (AppOpen(a) ? " (โปรแกรม Adobe ที่เปิดอยู่ไม่ถูกแตะ)" : "")); continue;
        } catch (Exception e) { Log("ตัวที่หมุนค้าง: ปิด " + p.Name + " ไม่ได้: " + e.Message); streak = 0; }
      }
      o.Add("p|" + p.Id + "|" + p.Start + "|" + p.Cpu + "|" + p.Written + "|" + streak);
    }
    o.Insert(0, "time|" + t.Ticks); o.AddRange(kills.Select(k => "kill|" + k)); if (told && kills.Count >= 3) o.Add("told|1");
    try { File.WriteAllLines(f, o.ToArray(), new UTF8Encoding(false)); } catch { }
    return n;
  }

  static int Close(G g) {
    var a = Snap(); if (Blocked(g, a) != null) { Log(g.Name + ": เพิ่งถูกเปิด ไม่ปิด"); return 0; }   // เช็กอีกครั้งก่อนลงมือ
    var ids = new HashSet<int>(a.Where(g.Mine).Select(p => p.Id)); string names = string.Join(", ", a.Where(g.Mine).Select(p => p.Name).Distinct());
    if (g.Ask) {   // ขอให้ปิดดีๆ ก่อน
      foreach (var id in ids) try { using (var k = Process.Start(new ProcessStartInfo(Environment.SystemDirectory + "\\taskkill.exe", "/PID " + id) { CreateNoWindow = true, UseShellExecute = false })) k.WaitForExit(3000); } catch { }
      Thread.Sleep(1500);
    }
    for (int round = 0; round < 4; round++) {
      a = Snap(); if (Blocked(g, a) != null) { Log(g.Name + ": เพิ่งถูกเปิด หยุดปิด"); break; }
      var m = a.Where(g.Mine).ToList(); if (m.Count == 0) break;
      foreach (var p in m) { ids.Add(p.Id); try { using (var q = Process.GetProcessById(p.Id)) if (q.ProcessName == p.Name) q.Kill(); } catch (ArgumentException) { } catch (Exception e) { if (round == 3) Log("ปิด " + p.Name + " ไม่ได้: " + e.Message); } }
      Thread.Sleep(700);
    }
    var left = Snap().Where(g.Mine).ToList(); int n = Math.Max(0, ids.Count - left.Count);
    Log(g.Name + ": ปิดตัวที่ค้างแล้ว " + n + " ตัว (" + names + ")" + (left.Count > 0 ? " ยังเหลือ: " + string.Join(", ", left.Select(p => p.Name).Distinct()) : ""));
    return n;
  }
}
