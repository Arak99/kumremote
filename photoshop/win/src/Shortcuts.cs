// DragOriginal — ทางลัด (เดสก์ท็อป / Start / แถบงาน) มีเลขเวอร์ชันในชื่อ เช่น "DragOriginal v2.1"
// อัปเดตแล้ว "เปลี่ยนชื่อ" ทางลัดเดิมให้ตรงเวอร์ชันใหม่ (ไม่สร้างซ้ำ) · ทางลัดที่ผู้ใช้ลบเองแล้ว ไม่สร้างกลับมา
using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Text;
using Microsoft.Win32;

namespace OpenInPs
{
    static class Shortcuts
    {
        const string FlagKey = @"Software\Arak Lab Tools\DragOriginal";
        public static string Title { get { return "DragOriginal v" + App.Version; } }
        static string LnkName { get { return Title + ".lnk"; } }

        static string Desktop { get { return Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory); } }
        static string StartMenu { get { return Environment.GetFolderPath(Environment.SpecialFolder.Programs); } }
        static string TaskBar { get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), @"Microsoft\Internet Explorer\Quick Launch\User Pinned\TaskBar"); } }

        [DllImport("shell32.dll")] static extern void SHChangeNotify(int e, uint f, IntPtr a, IntPtr b);
        const int SHCNE_RENAMEITEM = 0x1, SHCNE_UPDATEITEM = 0x2000, SHCNE_ASSOCCHANGED = 0x08000000; const uint SHCNF_PATHW = 0x5, SHCNF_IDLIST = 0;

        static object Shell() { return Activator.CreateInstance(Type.GetTypeFromProgID("WScript.Shell")); }
        static object Lnk(object sh, string p) { return sh.GetType().InvokeMember("CreateShortcut", BindingFlags.InvokeMethod, null, sh, new object[] { p }); }
        static object Get(object o, string n) { return o.GetType().InvokeMember(n, BindingFlags.GetProperty, null, o, null); }
        static void Set(object o, string n, object v) { o.GetType().InvokeMember(n, BindingFlags.SetProperty, null, o, new[] { v }); }

        // ทางลัดของเราไหม: ชื่อขึ้นต้น DragOriginal / Open in Photoshop หรือชี้มาที่ตัวช่วยของเรา
        static bool Ours(object sh, string p)
        {
            var n = Path.GetFileNameWithoutExtension(p);
            if (n.StartsWith("DragOriginal", StringComparison.OrdinalIgnoreCase) || n.StartsWith("Open in Photoshop", StringComparison.OrdinalIgnoreCase)) return true;
            try { return string.Equals(Path.GetFullPath((string)Get(Lnk(sh, p), "TargetPath")), Path.GetFullPath(App.InstalledExe), StringComparison.OrdinalIgnoreCase); } catch { return false; }
        }

        static void Write(object sh, string p)
        {
            var l = Lnk(sh, p);
            Set(l, "TargetPath", App.InstalledExe);
            Set(l, "Arguments", "");
            Set(l, "WorkingDirectory", App.InstallDir);
            Set(l, "IconLocation", App.InstalledExe + ",0");
            Set(l, "Description", Title + " — ลากรูปจากเว็บไปที่ไหนก็ได้ ได้ไฟล์ต้นฉบับ (Arak Lab Tools)");
            l.GetType().InvokeMember("Save", BindingFlags.InvokeMethod, null, l, null);
        }

        static IEnumerable<string> Lnks(string dir)
        {
            try { return Directory.Exists(dir) ? Directory.GetFiles(dir, "*.lnk") : new string[0]; } catch { return new string[0]; }
        }

        // ทำหลังติดตั้ง/อัปเดตทุกครั้ง · คืนรายการที่ทำ (ไว้ลง log)
        public static string Update()
        {
            var done = new List<string>();
            try
            {
                var sh = Shell();
                bool first;
                using (var k = Registry.CurrentUser.CreateSubKey(FlagKey)) first = k.GetValue("ShortcutsMade") == null;
                // เดสก์ท็อป + Start: เปลี่ยนชื่อของเดิม / ติดตั้งครั้งแรกสร้างให้
                foreach (var dir in new[] { Desktop, StartMenu })
                {
                    var mine = Lnks(dir).Where(p => Ours(sh, p)).ToList();
                    var dest = Path.Combine(dir, LnkName);
                    foreach (var p in mine)
                    {
                        if (string.Equals(p, dest, StringComparison.OrdinalIgnoreCase)) continue;
                        if (File.Exists(dest)) { File.Delete(p); done.Add("remove extra " + p); }
                        else { File.Move(p, dest); done.Add("rename " + Path.GetFileName(p) + " → " + LnkName); Notify(SHCNE_RENAMEITEM, p, dest); }
                    }
                    if (File.Exists(dest)) { Write(sh, dest); Notify(SHCNE_UPDATEITEM, dest, null); }
                    else if (first) { Write(sh, dest); done.Add("create " + dest); Notify(SHCNE_UPDATEITEM, dest, null); }
                }
                // แถบงาน: ห้ามเปลี่ยนชื่อไฟล์ (ปุ่มที่ปักไว้จะเสีย) → เปลี่ยน "ชื่อที่แสดง" ผ่าน desktop.ini แทน
                foreach (var p in Lnks(TaskBar).Where(p => Ours(sh, p)))
                {
                    Write(sh, p);
                    SetDisplayName(TaskBar, Path.GetFileName(p), Title);
                    done.Add("taskbar name → " + Title);
                }
                using (var k = Registry.CurrentUser.CreateSubKey(FlagKey)) k.SetValue("ShortcutsMade", 1, RegistryValueKind.DWord);
                SHChangeNotify(SHCNE_ASSOCCHANGED, SHCNF_IDLIST, IntPtr.Zero, IntPtr.Zero);
            }
            catch (Exception e) { done.Add("ERR " + e.Message); }
            var s = string.Join(" · ", done);
            App.Log("shortcuts: " + (s.Length > 0 ? s : "no change"));
            return s;
        }

        public static void Remove()
        {
            try
            {
                var sh = Shell();
                foreach (var dir in new[] { Desktop, StartMenu, TaskBar })
                    foreach (var p in Lnks(dir).Where(p => Ours(sh, p)))
                    {
                        try { File.Delete(p); } catch { }
                        if (dir == TaskBar) SetDisplayName(TaskBar, Path.GetFileName(p), null);
                    }
                try { Registry.CurrentUser.DeleteSubKeyTree(FlagKey, false); } catch { }
                SHChangeNotify(SHCNE_ASSOCCHANGED, SHCNF_IDLIST, IntPtr.Zero, IntPtr.Zero);
            }
            catch { }
        }

        static void Notify(int ev, string a, string b)
        {
            IntPtr pa = Marshal.StringToHGlobalUni(a), pb = b == null ? IntPtr.Zero : Marshal.StringToHGlobalUni(b);
            try { SHChangeNotify(ev, SHCNF_PATHW, pa, pb); } finally { Marshal.FreeHGlobal(pa); if (pb != IntPtr.Zero) Marshal.FreeHGlobal(pb); }
        }

        // desktop.ini [LocalizedFileNames] file.lnk=ชื่อที่แสดง (name == null = ลบรายการของเรา) · เก็บของเดิมไว้ทั้งหมด
        public static void SetDisplayName(string dir, string file, string name)
        {
            try
            {
                var ini = Path.Combine(dir, "desktop.ini");
                var lines = File.Exists(ini) ? File.ReadAllLines(ini).ToList() : new List<string>();
                int sec = lines.FindIndex(l => l.Trim().Equals("[LocalizedFileNames]", StringComparison.OrdinalIgnoreCase));
                if (sec < 0) { if (name == null) return; lines.Add("[LocalizedFileNames]"); sec = lines.Count - 1; }
                int end = lines.FindIndex(sec + 1, l => l.TrimStart().StartsWith("["));
                if (end < 0) end = lines.Count;
                int at = -1;
                for (int i = sec + 1; i < end; i++)
                    if (lines[i].Split('=')[0].Trim().Equals(file, StringComparison.OrdinalIgnoreCase)) { at = i; break; }
                if (name == null) { if (at < 0) return; lines.RemoveAt(at); }
                else if (at >= 0) lines[at] = file + "=" + name;
                else lines.Insert(end, file + "=" + name);
                if (File.Exists(ini)) File.SetAttributes(ini, FileAttributes.Normal);
                File.WriteAllLines(ini, lines, Encoding.Unicode);
                File.SetAttributes(ini, FileAttributes.Hidden | FileAttributes.System);
                // ให้ Explorer อ่าน desktop.ini ของโฟลเดอร์นี้ (ต้องมีป้าย ระบบ/อ่านอย่างเดียว ที่โฟลเดอร์)
                var da = File.GetAttributes(dir);
                if ((da & (FileAttributes.System | FileAttributes.ReadOnly)) == 0) File.SetAttributes(dir, da | FileAttributes.ReadOnly);
                Notify(SHCNE_UPDATEITEM, Path.Combine(dir, file), null);
            }
            catch (Exception e) { App.Log("desktop.ini ERR " + e.Message); }
        }
    }
}
