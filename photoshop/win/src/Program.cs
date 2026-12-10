// DragOriginal (เดิม Open in Photoshop) — โปรแกรมเดียวทำทุกอย่าง
//   ชื่อภายใน (โฟลเดอร์ OpenInPhotoshop, host com.araklab.openinphotoshop, OpenInPhotoshop.exe) คงไว้ ให้อัปเดตจาก v1.0 ได้โดยไม่ต้องติดตั้งส่วนเสริมใหม่: ตัวติดตั้ง + ตัวช่วยของส่วนเสริม Chrome + ตัวถอนการติดตั้ง
//   (ไม่ใส่อะไร)                 หน้าต่างติดตั้ง / สถานะ
//   /install [/quiet] [/update]  ติดตั้ง (หรืออัปเดต) เงียบๆ
//   /uninstall [/quiet]          ถอนการติดตั้ง
//   chrome-extension://…         Chrome เรียกเป็นตัวช่วย (native messaging)
using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text;
using System.Threading;
using System.Web.Script.Serialization;
using System.Windows.Forms;

namespace OpenInPs
{
    static class App
    {
        public const string Version = "2.1";
        public const string Name = "DragOriginal";
        public const string HostName = "com.araklab.openinphotoshop";
        public const string ExtId = "mckehnjkokfamgikmfnpcahnofolfcip";
        public const string Site = "https://arak99.github.io/kumremote/photoshop/";
        public const string FolderName = "รูปต้นฉบับจากเว็บ";

        public static string InstallDir { get { return Environment.GetEnvironmentVariable("OIP_INSTALL_DIR") ?? Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "OpenInPhotoshop"); } }
        public static string InstalledExe { get { return Path.Combine(InstallDir, "OpenInPhotoshop.exe"); } }
        public static string ExtDir { get { return Path.Combine(InstallDir, "extension"); } }
        public static string ManifestPath { get { return Path.Combine(InstallDir, HostName + ".json"); } }
        public static string HelloFile { get { return Path.Combine(InstallDir, "last_hello.txt"); } }
        public static string DefaultFolder { get { return Path.Combine(W.Downloads(), FolderName); } }

        public static readonly JavaScriptSerializer Json = new JavaScriptSerializer { MaxJsonLength = int.MaxValue, RecursionLimit = 64 };

        static readonly object logLock = new object();
        public static void Log(string s)
        {
            try
            {
                lock (logLock)
                {
                    Directory.CreateDirectory(InstallDir);
                    string p = Path.Combine(InstallDir, "log.txt");
                    if (File.Exists(p) && new FileInfo(p).Length > 300 * 1024) { File.Delete(p + ".old"); File.Move(p, p + ".old"); }
                    File.AppendAllText(p, DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss.fff") + "  " + s + "\r\n", Encoding.UTF8);
                }
            }
            catch { }
        }

        public static bool Newer(string a, string b)
        {
            var x = (a ?? "0").Split('.'); var y = (b ?? "0").Split('.');
            for (int i = 0; i < Math.Max(x.Length, y.Length); i++)
            {
                int p = 0, q = 0; if (i < x.Length) int.TryParse(x[i], out p); if (i < y.Length) int.TryParse(y[i], out q);
                if (p != q) return p > q;
            }
            return false;
        }

        [STAThread]
        static int Main(string[] args)
        {
            var a = args.Select(s => s.ToLowerInvariant()).ToList();
            bool host = args.Any(s => s.StartsWith("chrome-extension://", StringComparison.OrdinalIgnoreCase)) || a.Contains("--parent-window") || a.Contains("/host");
            W.DpiAware(host);
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            try
            {
                if (host) return Host.Run();
                bool quiet = a.Contains("/quiet");
                if (a.Contains("/uninstall")) return Setup.Uninstall(quiet) ? 0 : 1;
                if (a.Contains("/install")) { var r = Setup.Install(); if (!quiet) Setup.ShowWindow(r); return r.Ok ? 0 : 1; }
                if (a.Contains("/shot")) { Setup.Shot(args[a.IndexOf("/shot") + 1], a.Contains("/en"), a.Contains("/dark"), a.Contains("/connected")); return 0; }
                // ดับเบิลคลิก: ยังไม่ได้ติดตั้ง / รุ่นนี้ใหม่กว่า → ติดตั้ง แล้วโชว์หน้าต่าง
                Setup.Result res = null;
                if (!Setup.IsInstalledSelf() || Newer(Version, Setup.InstalledVersion()) || !File.Exists(InstalledExe)) res = Setup.Install();
                Setup.ShowWindow(res);
                return 0;
            }
            catch (Exception e)
            {
                Log("FATAL " + e);
                if (!host) MessageBox.Show(e.Message, Name, MessageBoxButtons.OK, MessageBoxIcon.Error);
                return 2;
            }
        }
    }
}
