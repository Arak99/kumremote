// Open in Photoshop — เรียกใช้ Windows โดยตรง
using System;
using System.Runtime.InteropServices;
using System.Text;

namespace OpenInPs
{
    static class W
    {
        [StructLayout(LayoutKind.Sequential)] public struct POINT { public int X, Y; }
        [StructLayout(LayoutKind.Sequential)] public struct RECT { public int L, T, R, B; public int W { get { return R - L; } } public int H { get { return B - T; } } }

        public const int GA_ROOT = 2, GW_HWNDPREV = 3, GWL_EXSTYLE = -20, SW_RESTORE = 9;
        public const int WS_EX_TOPMOST = 0x8, WS_EX_TRANSPARENT = 0x20, WS_EX_TOOLWINDOW = 0x80, WS_EX_LAYERED = 0x80000, WS_EX_NOACTIVATE = 0x8000000;
        public const uint SWP_NOSIZE = 1, SWP_NOMOVE = 2, SWP_NOACTIVATE = 0x10, SWP_SHOWWINDOW = 0x40, SWP_NOOWNERZORDER = 0x200;
        public static readonly IntPtr HWND_TOP = IntPtr.Zero, HWND_TOPMOST = new IntPtr(-1);
        public const int VK_LBUTTON = 1, VK_RBUTTON = 2, VK_MBUTTON = 4;

        [DllImport("user32.dll")] public static extern bool GetCursorPos(out POINT p);
        [DllImport("user32.dll")] public static extern bool SetCursorPos(int x, int y);
        [DllImport("user32.dll")] public static extern IntPtr WindowFromPoint(POINT p);
        [DllImport("user32.dll")] public static extern IntPtr GetAncestor(IntPtr h, int flags);
        [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
        [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out RECT r);
        [DllImport("user32.dll")] public static extern bool IsWindowVisible(IntPtr h);
        [DllImport("user32.dll")] public static extern bool IsWindow(IntPtr h);
        [DllImport("user32.dll")] public static extern bool IsIconic(IntPtr h);
        [DllImport("user32.dll")] public static extern IntPtr GetWindow(IntPtr h, int cmd);
        [DllImport("user32.dll")] public static extern int GetWindowLong(IntPtr h, int idx);
        [DllImport("user32.dll")] public static extern bool SetWindowPos(IntPtr h, IntPtr after, int x, int y, int cx, int cy, uint flags);
        [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
        [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
        [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr h, int cmd);
        [DllImport("user32.dll")] public static extern bool BringWindowToTop(IntPtr h);
        [DllImport("user32.dll")] public static extern bool AttachThreadInput(uint a, uint b, bool attach);
        [DllImport("kernel32.dll")] public static extern uint GetCurrentThreadId();
        [DllImport("user32.dll")] public static extern bool AllowSetForegroundWindow(int pid);
        [DllImport("user32.dll")] public static extern short GetAsyncKeyState(int vk);
        [DllImport("user32.dll")] public static extern void keybd_event(byte vk, byte scan, uint flags, UIntPtr extra);
        [DllImport("user32.dll")] public static extern IntPtr SetFocus(IntPtr h);
        [StructLayout(LayoutKind.Sequential)] struct MI { public int dx, dy, data, flags, time; public IntPtr extra; }
        [StructLayout(LayoutKind.Sequential)] struct INPUT { public int type; public MI mi; }
        [DllImport("user32.dll", SetLastError = true)] static extern uint SendInput(uint n, INPUT[] i, int size);
        // ส่งการขยับ/กดเมาส์แบบเดียวกับเมาส์จริง
        public const int MOVE = 1, LEFTDOWN = 2, LEFTUP = 4;
        public static bool Mouse(int flags, int dx = 0, int dy = 0)
        {
            var i = new INPUT { type = 0, mi = new MI { dx = dx, dy = dy, flags = flags } };
            return SendInput(1, new[] { i }, Marshal.SizeOf(typeof(INPUT))) == 1;
        }

        // ทำให้หน้าต่างของเราเป็นหน้าต่างหลัก (Windows ไม่ให้โปรแกรมเบื้องหลังจับเมาส์ ถ้าไม่ได้อยู่หน้า)
        public static bool ForceForeground(IntPtr h)
        {
            var fg = GetForegroundWindow();
            if (fg == h) return true;
            uint pid; uint fgThread = GetWindowThreadProcessId(fg, out pid), me = GetCurrentThreadId();
            bool att = fgThread != 0 && fgThread != me && AttachThreadInput(me, fgThread, true);
            BringWindowToTop(h); SetForegroundWindow(h); SetFocus(h);
            if (att) AttachThreadInput(me, fgThread, false);
            if (GetForegroundWindow() == h) return true;
            // ทางสำรอง: แตะปุ่ม Alt (Windows ยอมให้เปลี่ยนหน้าต่างหลักหลังมีการกดปุ่ม)
            keybd_event(0x12, 0, 0, UIntPtr.Zero); keybd_event(0x12, 0, 2, UIntPtr.Zero);
            SetForegroundWindow(h);
            return GetForegroundWindow() == h;
        }
        [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
        [DllImport("user32.dll")] public static extern bool SetProcessDpiAwarenessContext(IntPtr v);
        [DllImport("user32.dll", CharSet = CharSet.Unicode)] public static extern int GetWindowText(IntPtr h, StringBuilder sb, int max);
        public delegate bool EnumProc(IntPtr h, IntPtr l);
        [DllImport("user32.dll")] public static extern bool EnumWindows(EnumProc f, IntPtr l);
        [DllImport("dwmapi.dll")] public static extern int DwmGetWindowAttribute(IntPtr h, int attr, out int v, int size);
        [DllImport("dwmapi.dll")] public static extern int DwmGetWindowAttribute(IntPtr h, int attr, out RECT v, int size);
        [DllImport("shell32.dll")] public static extern int SHGetKnownFolderPath([MarshalAs(UnmanagedType.LPStruct)] Guid id, uint flags, IntPtr token, out IntPtr path);
        [DllImport("ole32.dll")] public static extern void CoTaskMemFree(IntPtr p);

        public static bool ButtonsDown()
        {
            return (GetAsyncKeyState(VK_LBUTTON) & 0x8000) != 0 || (GetAsyncKeyState(VK_RBUTTON) & 0x8000) != 0 || (GetAsyncKeyState(VK_MBUTTON) & 0x8000) != 0;
        }

        public static bool Cloaked(IntPtr h)
        {
            try { int v; return DwmGetWindowAttribute(h, 14, out v, 4) == 0 && v != 0; } catch { return false; }
        }

        // ขอบหน้าต่างที่เห็นจริง (ไม่รวมเงา)
        public static RECT Frame(IntPtr h)
        {
            RECT r;
            try { if (DwmGetWindowAttribute(h, 9, out r, Marshal.SizeOf(typeof(RECT))) == 0 && r.W > 0) return r; } catch { }
            GetWindowRect(h, out r);
            return r;
        }

        public static string Downloads()
        {
            try
            {
                IntPtr p;
                if (SHGetKnownFolderPath(new Guid("374DE290-123F-4565-9164-39C4925E467B"), 0, IntPtr.Zero, out p) == 0)
                {
                    string s = Marshal.PtrToStringUni(p); CoTaskMemFree(p);
                    if (!string.IsNullOrEmpty(s)) return s;
                }
            }
            catch { }
            return System.IO.Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "Downloads");
        }

        // ตัวช่วย (แผ่นรับรูป) ใช้พิกัดจริงทุกจอ · หน้าต่างติดตั้งใช้แบบทั้งระบบ (WinForms ขยายตามให้เอง)
        public static void DpiAware(bool perMonitor)
        {
            if (perMonitor) { try { if (SetProcessDpiAwarenessContext(new IntPtr(-4))) return; } catch { } }
            try { SetProcessDPIAware(); } catch { }
        }
    }
}
