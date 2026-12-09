// Open in Photoshop — หา / เปิด / ดึง Photoshop ขึ้นมา
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using Microsoft.Win32;

namespace OpenInPs
{
    static class Ps
    {
        public class Info { public bool Found; public string Path; public string Name; public bool Running; }

        static bool IsPsName(string n) { return string.Equals(n, "Photoshop", StringComparison.OrdinalIgnoreCase); }

        public static Process[] Running()
        {
            try { return Process.GetProcesses().Where(p => { try { return IsPsName(p.ProcessName); } catch { return false; } }).ToArray(); }
            catch { return new Process[0]; }
        }

        public static Info Find()
        {
            var i = new Info();
            foreach (var p in Running())
            {
                try { i.Path = p.MainModule.FileName; i.Running = true; break; } catch { i.Running = true; }
            }
            if (i.Path == null) i.Path = FromRegistry();
            if (i.Path == null) i.Path = FromFolders();
            i.Found = i.Path != null && File.Exists(i.Path);
            if (i.Found) i.Name = NameOf(i.Path);
            return i;
        }

        static string NameOf(string exe)
        {
            try
            {
                string dir = new DirectoryInfo(System.IO.Path.GetDirectoryName(exe)).Name; // "Adobe Photoshop 2027"
                if (dir.IndexOf("Photoshop", StringComparison.OrdinalIgnoreCase) >= 0) return dir;
                var v = FileVersionInfo.GetVersionInfo(exe);
                return string.IsNullOrEmpty(v.ProductName) ? "Photoshop" : v.ProductName;
            }
            catch { return "Photoshop"; }
        }

        static string FromRegistry()
        {
            foreach (var root in new[] { Registry.CurrentUser, Registry.LocalMachine })
            {
                try
                {
                    using (var k = root.OpenSubKey(@"SOFTWARE\Microsoft\Windows\CurrentVersion\App Paths\Photoshop.exe"))
                    {
                        var v = k == null ? null : k.GetValue("") as string;
                        if (!string.IsNullOrEmpty(v)) { v = v.Trim('"'); if (File.Exists(v)) return v; }
                    }
                }
                catch { }
            }
            try
            {
                using (var k = Registry.LocalMachine.OpenSubKey(@"SOFTWARE\Adobe\Photoshop"))
                {
                    if (k != null)
                    {
                        foreach (var ver in k.GetSubKeyNames().OrderByDescending(s => { double d; double.TryParse(s, System.Globalization.NumberStyles.Any, System.Globalization.CultureInfo.InvariantCulture, out d); return d; }))
                        {
                            using (var s = k.OpenSubKey(ver))
                            {
                                var ap = s == null ? null : s.GetValue("ApplicationPath") as string;
                                if (!string.IsNullOrEmpty(ap)) { var exe = System.IO.Path.Combine(ap, "Photoshop.exe"); if (File.Exists(exe)) return exe; }
                            }
                        }
                    }
                }
            }
            catch { }
            return null;
        }

        static string FromFolders()
        {
            var roots = new List<string> { Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), @"C:\Program Files", @"D:\Program Files" };
            var found = new List<string>();
            foreach (var r in roots.Distinct())
            {
                try
                {
                    var adobe = System.IO.Path.Combine(r, "Adobe");
                    if (!Directory.Exists(adobe)) continue;
                    foreach (var d in Directory.GetDirectories(adobe, "Adobe Photoshop*"))
                    {
                        var exe = System.IO.Path.Combine(d, "Photoshop.exe");
                        if (File.Exists(exe)) found.Add(exe);
                    }
                }
                catch { }
            }
            // ปีใหม่สุดก่อน ("Adobe Photoshop 2027" > "2026"; "(Beta)" ไว้ท้าย)
            return found.OrderBy(p => p.IndexOf("Beta", StringComparison.OrdinalIgnoreCase) >= 0 ? 1 : 0).ThenByDescending(p => p, StringComparer.OrdinalIgnoreCase).FirstOrDefault();
        }

        // เปิดไฟล์ใน Photoshop → "sent" (ส่งให้ตัวที่เปิดอยู่) / "starting" (กำลังเปิด Photoshop)
        public static string Open(string file, out string error)
        {
            error = null;
            var i = Find();
            if (!i.Found) { error = "noPhotoshop"; return null; }
            var psi = new ProcessStartInfo(i.Path, "\"" + file + "\"") { UseShellExecute = false, WorkingDirectory = System.IO.Path.GetDirectoryName(i.Path) };
            try { W.AllowSetForegroundWindow(-1); } catch { }
            Process.Start(psi);
            if (i.Running) { Activate(3000); return "sent"; }
            return "starting";
        }

        // หน้าต่างหลักของ Photoshop ที่มองเห็น (เรียงใหญ่ → เล็ก)
        public static List<IntPtr> Windows()
        {
            var pids = new HashSet<uint>(Running().Select(p => (uint)p.Id));
            var list = new List<IntPtr>();
            if (pids.Count == 0) return list;
            W.EnumWindows((h, l) =>
            {
                uint pid; W.GetWindowThreadProcessId(h, out pid);
                if (!pids.Contains(pid)) return true;
                if (!W.IsWindowVisible(h) || W.IsIconic(h) || W.Cloaked(h)) return true;
                var r = W.Frame(h);
                if (r.W < 160 || r.H < 120) return true;
                list.Add(h);
                return true;
            }, IntPtr.Zero);
            return list.OrderByDescending(h => { var r = W.Frame(h); return (long)r.W * r.H; }).ToList();
        }

        public static bool IsPsWindow(IntPtr h, out string proc)
        {
            proc = null;
            try
            {
                var root = W.GetAncestor(h, W.GA_ROOT);
                uint pid; W.GetWindowThreadProcessId(root == IntPtr.Zero ? h : root, out pid);
                if (pid == 0) return false;
                proc = Process.GetProcessById((int)pid).ProcessName;
                return IsPsName(proc);
            }
            catch { return false; }
        }

        public static bool UnderCursor(out string proc)
        {
            W.POINT p; W.GetCursorPos(out p);
            return IsPsWindow(W.WindowFromPoint(p), out proc);
        }

        // ดึงหน้าต่าง Photoshop ขึ้นมาหน้าสุด
        public static void Activate(int waitMs)
        {
            var until = DateTime.Now.AddMilliseconds(waitMs);
            do
            {
                var ws = Windows();
                if (ws.Count > 0) { Front(ws[0]); return; }
                System.Threading.Thread.Sleep(150);
            } while (DateTime.Now < until);
        }

        public static void Front(IntPtr h)
        {
            try
            {
                if (W.IsIconic(h)) W.ShowWindow(h, W.SW_RESTORE);
                var fg = W.GetForegroundWindow();
                uint dummy; uint fgThread = W.GetWindowThreadProcessId(fg, out dummy), me = W.GetCurrentThreadId();
                bool att = fgThread != 0 && fgThread != me && W.AttachThreadInput(me, fgThread, true);
                W.BringWindowToTop(h); W.SetForegroundWindow(h);
                if (att) W.AttachThreadInput(me, fgThread, false);
            }
            catch { }
        }
    }
}
