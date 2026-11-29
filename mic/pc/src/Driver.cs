// PhoneMic (ไมค์มือถือ) — ลงไดรเวอร์ไมค์เสมือนเอง (วิธีเดียวกับ devcon ของ Microsoft) ใช้เมื่อตัวติดตั้งของ VB-CABLE ไม่ทำงานแบบเงียบ
using System;
using System.IO;
using System.Runtime.InteropServices;
using System.Text;
using System.Text.RegularExpressions;

namespace SabaijaiMic
{
    public static class Driver
    {
        [StructLayout(LayoutKind.Sequential)] struct SP_DEVINFO_DATA { public int cbSize; public Guid ClassGuid; public int DevInst; public IntPtr Reserved; }
        [DllImport("setupapi.dll", CharSet = CharSet.Unicode, SetLastError = true)] static extern bool SetupDiGetINFClass(string inf, out Guid cls, StringBuilder name, int size, out int req);
        [DllImport("setupapi.dll", SetLastError = true)] static extern IntPtr SetupDiCreateDeviceInfoList(ref Guid cls, IntPtr hwnd);
        [DllImport("setupapi.dll", CharSet = CharSet.Unicode, SetLastError = true)] static extern bool SetupDiCreateDeviceInfo(IntPtr set, string name, ref Guid cls, string desc, IntPtr hwnd, int flags, ref SP_DEVINFO_DATA d);
        [DllImport("setupapi.dll", CharSet = CharSet.Unicode, SetLastError = true)] static extern bool SetupDiSetDeviceRegistryProperty(IntPtr set, ref SP_DEVINFO_DATA d, int prop, byte[] buf, int size);
        [DllImport("setupapi.dll", SetLastError = true)] static extern bool SetupDiCallClassInstaller(int fn, IntPtr set, ref SP_DEVINFO_DATA d);
        [DllImport("setupapi.dll", SetLastError = true)] static extern bool SetupDiDestroyDeviceInfoList(IntPtr set);
        [DllImport("setupapi.dll", CharSet = CharSet.Unicode, SetLastError = true)] static extern IntPtr SetupDiGetClassDevs(ref Guid cls, string enumr, IntPtr hwnd, int flags);
        [DllImport("setupapi.dll", SetLastError = true)] static extern bool SetupDiEnumDeviceInfo(IntPtr set, int i, ref SP_DEVINFO_DATA d);
        [DllImport("setupapi.dll", CharSet = CharSet.Unicode, SetLastError = true)] static extern bool SetupDiGetDeviceRegistryProperty(IntPtr set, ref SP_DEVINFO_DATA d, int prop, out int type, byte[] buf, int size, out int req);
        [DllImport("newdev.dll", CharSet = CharSet.Unicode, SetLastError = true)] static extern bool UpdateDriverForPlugAndPlayDevices(IntPtr hwnd, string hwid, string inf, int flags, out bool reboot);

        const int DICD_GENERATE_ID = 1, SPDRP_HARDWAREID = 1, DIF_REGISTERDEVICE = 0x19, DIF_REMOVE = 0x05, INSTALLFLAG_FORCE = 1, DIGCF_PRESENT = 2;

        /// <summary>หา hardware id ตัวแรกจากไฟล์ inf (ส่วน [Manufacturer] → รายการรุ่น)</summary>
        public static string HardwareId(string inf)
        {
            string[] lines = File.ReadAllLines(inf);
            string models = null; string section = null;
            foreach (string raw in lines)
            {
                string l = raw.Split(';')[0].Trim(); if (l.Length == 0) continue;
                var m = Regex.Match(l, @"^\[(.+)\]$");
                if (m.Success) { section = m.Groups[1].Value.Trim(); continue; }
                if (section != null && section.Equals("Manufacturer", StringComparison.OrdinalIgnoreCase) && models == null)
                {
                    var parts = l.Split('=');
                    if (parts.Length == 2)
                    {
                        var p = parts[1].Split(',');
                        string baseName = p[0].Trim();
                        models = baseName;
                        for (int i = 1; i < p.Length; i++) { string dec = p[i].Trim(); if (dec.StartsWith("NTamd64", StringComparison.OrdinalIgnoreCase)) models = baseName + "." + dec; }
                    }
                }
            }
            if (models == null) return null;
            section = null;
            foreach (string raw in lines)
            {
                string l = raw.Split(';')[0].Trim(); if (l.Length == 0) continue;
                var m = Regex.Match(l, @"^\[(.+)\]$");
                if (m.Success) { section = m.Groups[1].Value.Trim(); continue; }
                if (section != null && section.Equals(models, StringComparison.OrdinalIgnoreCase))
                {
                    var parts = l.Split('='); if (parts.Length != 2) continue;
                    var p = parts[1].Split(',');
                    if (p.Length >= 2) return Resolve(lines, p[1].Trim());
                }
            }
            return null;
        }

        // แทน %ชื่อ% ด้วยค่าจากส่วน [Strings]
        static string Resolve(string[] lines, string v)
        {
            if (!(v.StartsWith("%") && v.EndsWith("%") && v.Length > 2)) return v;
            string key = v.Substring(1, v.Length - 2), section = null;
            foreach (string raw in lines)
            {
                string l = raw.Split(';')[0].Trim(); if (l.Length == 0) continue;
                var m = Regex.Match(l, @"^\[(.+)\]$");
                if (m.Success) { section = m.Groups[1].Value.Trim(); continue; }
                if (section != null && section.Equals("Strings", StringComparison.OrdinalIgnoreCase))
                {
                    int eq = l.IndexOf('='); if (eq < 0) continue;
                    if (l.Substring(0, eq).Trim().Equals(key, StringComparison.OrdinalIgnoreCase)) return l.Substring(eq + 1).Trim().Trim('"');
                }
            }
            return v;
        }

        public static string Install(string inf, Action<string> log)
        {
            string hwid = HardwareId(inf);
            if (hwid == null || hwid.Contains("%")) return "อ่าน hardware id จาก inf ไม่ได้ (" + hwid + ")";
            log("ลงไดรเวอร์เอง: " + Path.GetFileName(inf) + " id=" + hwid);
            Guid cls; var name = new StringBuilder(64); int req;
            if (!SetupDiGetINFClass(inf, out cls, name, 64, out req)) return "GetINFClass ผิดพลาด " + Marshal.GetLastWin32Error();
            if (!Exists(cls, hwid))
            {
                IntPtr set = SetupDiCreateDeviceInfoList(ref cls, IntPtr.Zero);
                if (set == new IntPtr(-1)) return "CreateDeviceInfoList ผิดพลาด " + Marshal.GetLastWin32Error();
                try
                {
                    var d = new SP_DEVINFO_DATA(); d.cbSize = Marshal.SizeOf(d);
                    if (!SetupDiCreateDeviceInfo(set, name.ToString(), ref cls, null, IntPtr.Zero, DICD_GENERATE_ID, ref d)) return "CreateDeviceInfo ผิดพลาด " + Marshal.GetLastWin32Error();
                    byte[] ids = Encoding.Unicode.GetBytes(hwid + "\0\0");
                    if (!SetupDiSetDeviceRegistryProperty(set, ref d, SPDRP_HARDWAREID, ids, ids.Length)) return "SetHardwareId ผิดพลาด " + Marshal.GetLastWin32Error();
                    if (!SetupDiCallClassInstaller(DIF_REGISTERDEVICE, set, ref d)) return "RegisterDevice ผิดพลาด " + Marshal.GetLastWin32Error();
                }
                finally { SetupDiDestroyDeviceInfoList(set); }
            }
            bool reboot;
            if (!UpdateDriverForPlugAndPlayDevices(IntPtr.Zero, hwid, inf, INSTALLFLAG_FORCE, out reboot)) return "UpdateDriver ผิดพลาด " + Marshal.GetLastWin32Error();
            log("ลงไดรเวอร์เองสำเร็จ" + (reboot ? " (Windows ขอรีสตาร์ท)" : ""));
            return null;
        }

        static bool Exists(Guid cls, string hwid) { return Each(cls, hwid, null) > 0; }

        static int Each(Guid cls, string hwid, Func<IntPtr, SP_DEVINFO_DATA, bool> act)
        {
            int n = 0;
            IntPtr set = SetupDiGetClassDevs(ref cls, null, IntPtr.Zero, 0);
            if (set == new IntPtr(-1)) return 0;
            try
            {
                for (int i = 0; ; i++)
                {
                    var d = new SP_DEVINFO_DATA(); d.cbSize = Marshal.SizeOf(d);
                    if (!SetupDiEnumDeviceInfo(set, i, ref d)) break;
                    var buf = new byte[2048]; int type, req;
                    if (!SetupDiGetDeviceRegistryProperty(set, ref d, SPDRP_HARDWAREID, out type, buf, buf.Length, out req)) continue;
                    string ids = Encoding.Unicode.GetString(buf, 0, Math.Max(0, req));
                    foreach (string id in ids.Split('\0')) if (id.Equals(hwid, StringComparison.OrdinalIgnoreCase)) { n++; if (act != null) act(set, d); break; }
                }
            }
            finally { SetupDiDestroyDeviceInfoList(set); }
            return n;
        }

        public static int Remove(string inf)
        {
            string hwid = HardwareId(inf); if (hwid == null) return 0;
            Guid cls; var name = new StringBuilder(64); int req;
            if (!SetupDiGetINFClass(inf, out cls, name, 64, out req)) return 0;
            return Each(cls, hwid, (set, d) => SetupDiCallClassInstaller(DIF_REMOVE, set, ref d));
        }
    }
}
