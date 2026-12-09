// DragOriginal — ตัวช่วยที่ Chrome เรียก (native messaging): รับไฟล์ เก็บ เปิด และรับรูปที่ลากมา
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Net;
using System.Text;
using System.Threading;
using System.Windows.Forms;

namespace OpenInPs
{
    static class Host
    {
        static Stream stdout;
        static readonly object outLock = new object();
        public static Form Ui;                     // หน้าต่างซ่อน (เธรดหน้าจอ) สำหรับแผ่นรับรูป/ลากวาง
        static readonly string TempDir = Path.Combine(Path.GetTempPath(), "OpenInPhotoshop");

        public static int Run()
        {
            App.Log("host start v" + App.Version + " args=" + string.Join(" ", Environment.GetCommandLineArgs().Skip(1)));
            try { Directory.CreateDirectory(TempDir); foreach (var f in Directory.GetFiles(TempDir)) if (File.GetLastWriteTime(f) < DateTime.Now.AddHours(-2)) File.Delete(f); } catch { }
            stdout = Console.OpenStandardOutput();
            var stdin = Console.OpenStandardInput();
            Ui = new Form { ShowInTaskbar = false, FormBorderStyle = FormBorderStyle.None, Size = new System.Drawing.Size(1, 1), StartPosition = FormStartPosition.Manual, Location = new System.Drawing.Point(-32000, -32000), Opacity = 0 };
            var h = Ui.Handle; // สร้างหน้าต่างไว้ก่อน
            var reader = new Thread(() =>
            {
                try
                {
                    while (true)
                    {
                        var m = ReadMsg(stdin);
                        if (m == null) break;
                        Ui.BeginInvoke(new Action(() => Handle(m)));
                    }
                }
                catch (Exception e) { App.Log("read " + e.Message); }
                try { Ui.BeginInvoke(new Action(() => { Drag.CleanupAll(); Application.ExitThread(); })); } catch { }
            }) { IsBackground = true };
            reader.Start();
            Application.Run();
            App.Log("host exit");
            return 0;
        }

        static Dictionary<string, object> ReadMsg(Stream s)
        {
            var lb = ReadN(s, 4);
            if (lb == null) return null;
            int len = BitConverter.ToInt32(lb, 0);
            if (len <= 0 || len > 200 * 1024 * 1024) throw new IOException("bad length " + len);
            var body = ReadN(s, len);
            if (body == null) return null;
            return App.Json.Deserialize<Dictionary<string, object>>(Encoding.UTF8.GetString(body));
        }
        static byte[] ReadN(Stream s, int n)
        {
            var b = new byte[n]; int got = 0;
            while (got < n) { int r = s.Read(b, got, n - got); if (r <= 0) return null; got += r; }
            return b;
        }

        public static void Send(Dictionary<string, object> m)
        {
            var body = Encoding.UTF8.GetBytes(App.Json.Serialize(m));
            lock (outLock)
            {
                stdout.Write(BitConverter.GetBytes(body.Length), 0, 4);
                stdout.Write(body, 0, body.Length);
                stdout.Flush();
            }
        }
        public static void Event(string name, Dictionary<string, object> m)
        {
            m["event"] = name;
            try { Send(m); } catch (Exception e) { App.Log("event " + e.Message); }
        }

        public static string S(Dictionary<string, object> m, string k) { object v; return m.TryGetValue(k, out v) && v != null ? Convert.ToString(v) : null; }
        static bool B(Dictionary<string, object> m, string k, bool def) { object v; return m.TryGetValue(k, out v) && v is bool ? (bool)v : def; }

        static void Handle(Dictionary<string, object> m)
        {
            var cmd = S(m, "cmd");
            var r = new Dictionary<string, object>();
            object id; if (m.TryGetValue("id", out id)) r["id"] = id;
            try
            {
                Do(cmd, m, r);
                if (!r.ContainsKey("ok")) r["ok"] = true;
            }
            catch (Exception e)
            {
                App.Log(cmd + " ERR " + e);
                r["ok"] = false; r["error"] = "exception"; r["message"] = e.Message;
            }
            if (r.ContainsKey("__async")) return; // ตอบทีหลังเอง
            try { Send(r); } catch (Exception e) { App.Log("send " + e.Message); }
        }

        // ---------- ที่เก็บไฟล์ ----------
        public static string TargetFolder(string folder, bool byDate)
        {
            string f = string.IsNullOrWhiteSpace(folder) ? App.DefaultFolder : folder;
            if (byDate) f = Path.Combine(f, DateTime.Now.ToString("yyyy-MM-dd"));
            Directory.CreateDirectory(f);
            return f;
        }
        static string SafeName(string n)
        {
            n = n ?? "img.png";
            foreach (var c in Path.GetInvalidFileNameChars()) n = n.Replace(c, '_');
            return n.Length > 120 ? n.Substring(n.Length - 120) : n;
        }
        public static string Unique(string folder, string name)
        {
            name = SafeName(name);
            string p = Path.Combine(folder, name);
            string b = Path.GetFileNameWithoutExtension(name), e = Path.GetExtension(name);
            for (int i = 2; File.Exists(p); i++) p = Path.Combine(folder, b + " (" + i + ")" + e);
            return p;
        }
        public static string TempOf(string tid)
        {
            if (string.IsNullOrEmpty(tid) || tid.Any(c => !char.IsLetterOrDigit(c))) throw new ArgumentException("bad tid");
            return Path.Combine(TempDir, tid + ".part");
        }
        public static string Place(string tid, string folder, bool byDate, string name)
        {
            var tmp = TempOf(tid);
            if (!File.Exists(tmp)) throw new FileNotFoundException("file not received");
            var dest = Unique(TargetFolder(folder, byDate), name);
            File.Move(tmp, dest);
            return dest;
        }
        static readonly string[] ImgExt = { ".jpg", ".jpeg", ".png", ".gif", ".bmp", ".tif", ".tiff", ".psd", ".webp", ".avif" };
        static string CheckImage(string path)
        {
            if (string.IsNullOrEmpty(path)) throw new ArgumentException("no path");
            path = Path.GetFullPath(path);
            if (!ImgExt.Contains(Path.GetExtension(path).ToLowerInvariant())) throw new ArgumentException("not an image file");
            return path;
        }

        // ---------- คำสั่ง ----------
        static void Do(string cmd, Dictionary<string, object> m, Dictionary<string, object> r)
        {
            switch (cmd)
            {
                case "hello":
                    {
                        var ps = Ps.Find();
                        if (S(m, "lang") == "en" || S(m, "lang") == "th") Setup.Lang = S(m, "lang");
                        r["version"] = App.Version;
                        r["ps"] = new Dictionary<string, object> { { "found", ps.Found }, { "path", ps.Path }, { "name", ps.Name }, { "running", ps.Running } };
                        r["folder"] = string.IsNullOrWhiteSpace(S(m, "folder")) ? App.DefaultFolder : S(m, "folder");
                        r["defaultFolder"] = App.DefaultFolder;
                        try { Directory.CreateDirectory(App.InstallDir); File.WriteAllText(App.HelloFile, DateTime.Now.ToString("o") + "\n" + S(m, "ext"), Encoding.UTF8); } catch { }
                        break;
                    }
                case "chunk":
                    {
                        var tmp = TempOf(S(m, "tid"));
                        var data = Convert.FromBase64String(S(m, "data") ?? "");
                        int seq = Convert.ToInt32(m["seq"]);
                        using (var f = new FileStream(tmp, seq == 0 ? FileMode.Create : FileMode.Append, FileAccess.Write)) f.Write(data, 0, data.Length);
                        break;
                    }
                case "saveOpen":
                    {
                        var path = Place(S(m, "tid"), S(m, "folder"), B(m, "byDate", true), S(m, "name"));
                        r["path"] = path;
                        App.Log("saveOpen " + path);
                        string err; var how = Ps.Open(path, out err);
                        if (err != null) { r["ok"] = false; r["error"] = err; } else r["how"] = how;
                        break;
                    }
                case "open":
                    {
                        var path = CheckImage(S(m, "path"));
                        if (!File.Exists(path)) { r["ok"] = false; r["error"] = "missing"; break; }
                        string err; var how = Ps.Open(path, out err);
                        if (err != null) { r["ok"] = false; r["error"] = err; } else r["how"] = how;
                        break;
                    }
                case "exists":
                    {
                        var res = new Dictionary<string, object>();
                        object o; if (m.TryGetValue("paths", out o) && o is System.Collections.IEnumerable)
                            foreach (var p in (System.Collections.IEnumerable)o) { var s = Convert.ToString(p); if (!string.IsNullOrEmpty(s)) res[s] = File.Exists(s); }
                        r["exists"] = res;
                        break;
                    }
                case "reveal":
                    {
                        var path = Path.GetFullPath(S(m, "path"));
                        if (File.Exists(path)) Process.Start("explorer.exe", "/select,\"" + path + "\"");
                        else { r["ok"] = false; r["error"] = "missing"; }
                        break;
                    }
                case "openFolder":
                    {
                        string f = string.IsNullOrWhiteSpace(S(m, "folder")) ? App.DefaultFolder : S(m, "folder");
                        if (B(m, "byDate", true)) { var today = Path.Combine(f, DateTime.Now.ToString("yyyy-MM-dd")); if (Directory.Exists(today)) f = today; }
                        Directory.CreateDirectory(f);
                        Process.Start("explorer.exe", "\"" + f + "\"");
                        r["path"] = f;
                        break;
                    }
                case "pickFolder":
                    {
                        using (var d = new FolderBrowserDialog())
                        {
                            d.Description = S(m, "lang") == "en" ? "Choose the folder to keep images in" : "เลือกโฟลเดอร์เก็บรูป";
                            d.ShowNewFolderButton = true;
                            var cur = S(m, "folder"); d.SelectedPath = string.IsNullOrWhiteSpace(cur) ? App.DefaultFolder : cur;
                            using (var owner = new Form { TopMost = true, ShowInTaskbar = false, Opacity = 0, StartPosition = FormStartPosition.CenterScreen, Size = new System.Drawing.Size(1, 1) })
                            {
                                owner.Show(); W.SetForegroundWindow(owner.Handle);
                                r["path"] = d.ShowDialog(owner) == DialogResult.OK ? d.SelectedPath : null;
                            }
                        }
                        break;
                    }
                case "dragStart": Drag.Start(S(m, "token"), S(m, "scope")); break;
                case "dragFile": Drag.FileReady(S(m, "token"), S(m, "tid"), S(m, "name"), S(m, "folder"), B(m, "byDate", true), S(m, "url")); break;
                case "dragFail": Drag.Fail(S(m, "token")); break;
                case "dragEnd": r["photoshop"] = Drag.End(S(m, "token"), S(m, "dropEffect")); break;
                case "underCursor": { string p; r["photoshop"] = Ps.UnderCursor(out p); r["proc"] = p; break; }
                case "update": Update(S(m, "url"), S(m, "version"), r); break;
                case "uninstall": r["ok"] = Setup.Uninstall(true); break;
                case "ping": r["version"] = App.Version; break;
                default: r["ok"] = false; r["error"] = "unknown command"; break;
            }
        }

        // โหลดตัวติดตั้งรุ่นใหม่ แล้วให้มันติดตั้งทับเงียบๆ (ส่วนเสริมจะรีโหลดตัวเองต่อ)
        static void Update(string url, string ver, Dictionary<string, object> r)
        {
            if (string.IsNullOrEmpty(url) || !(url.StartsWith("https://arak99.github.io/") || url.StartsWith("https://raw.githubusercontent.com/Arak99/") || url.StartsWith("http://127.0.0.1:")))
                throw new ArgumentException("bad update url");
            ServicePointManager.SecurityProtocol = (SecurityProtocolType)3072;
            var tmp = Path.Combine(TempDir, "OpenInPhotoshop_v" + (ver ?? "new") + ".exe");
            using (var wc = new WebClient()) wc.DownloadFile(url + (url.Contains("?") ? "&" : "?") + "t=" + DateTime.Now.Ticks, tmp);
            var head = new byte[2]; using (var f = File.OpenRead(tmp)) f.Read(head, 0, 2);
            if (head[0] != 'M' || head[1] != 'Z' || new FileInfo(tmp).Length < 20000) throw new InvalidDataException("downloaded file is not a program");
            var p = Process.Start(new ProcessStartInfo(tmp, "/install /quiet /update") { UseShellExecute = false, CreateNoWindow = true });
            if (!p.WaitForExit(120000)) throw new TimeoutException("installer did not finish");
            r["exit"] = p.ExitCode;
            r["ok"] = p.ExitCode == 0;
            if (p.ExitCode != 0) r["message"] = "installer exit " + p.ExitCode;
            App.Log("update to " + ver + " exit " + p.ExitCode);
        }
    }
}
