// PhoneMic (ไมค์มือถือ) — ส่งเสียงเข้าไมค์เสมือน (VB-CABLE) + ตั้งไมค์หลักของ Windows
using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;
using System.Threading;

namespace SabaijaiMic
{
    public class WaveOutPlayer
    {
        [StructLayout(LayoutKind.Sequential)] struct WAVEFORMATEX { public ushort wFormatTag, nChannels; public uint nSamplesPerSec, nAvgBytesPerSec; public ushort nBlockAlign, wBitsPerSample, cbSize; }
        [StructLayout(LayoutKind.Sequential)] struct WAVEHDR { public IntPtr lpData; public uint dwBufferLength, dwBytesRecorded; public IntPtr dwUser; public uint dwFlags, dwLoops; public IntPtr lpNext, reserved; }
        [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)] struct WAVEOUTCAPS { public ushort wMid, wPid; public uint vDriverVersion; [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 32)] public string szPname; public uint dwFormats; public ushort wChannels, wReserved1; public uint dwSupport; }
        [DllImport("winmm.dll")] static extern int waveOutGetNumDevs();
        [DllImport("winmm.dll", CharSet = CharSet.Unicode)] static extern int waveOutGetDevCapsW(IntPtr id, ref WAVEOUTCAPS c, int size);
        [DllImport("winmm.dll")] static extern int waveOutOpen(out IntPtr h, IntPtr dev, ref WAVEFORMATEX f, IntPtr cb, IntPtr inst, int flags);
        [DllImport("winmm.dll")] static extern int waveOutPrepareHeader(IntPtr h, IntPtr hdr, int size);
        [DllImport("winmm.dll")] static extern int waveOutUnprepareHeader(IntPtr h, IntPtr hdr, int size);
        [DllImport("winmm.dll")] static extern int waveOutWrite(IntPtr h, IntPtr hdr, int size);
        [DllImport("winmm.dll")] static extern int waveOutReset(IntPtr h);
        [DllImport("winmm.dll")] static extern int waveOutClose(IntPtr h);
        [DllImport("winmm.dll")] static extern int timeBeginPeriod(int ms);
        [DllImport("winmm.dll")] static extern int timeEndPeriod(int ms);
        const int CALLBACK_EVENT = 0x50000;

        public const string CableIn = "CABLE Input";
        const int Bufs = 6, Samples = 480; // 6 x 10ms (ปลุกด้วย event ทุกครั้งที่ Windows เล่นจบหนึ่งก้อน)
        readonly JitterBuffer jb; volatile bool stop; Thread th;
        public volatile bool DeviceOk; public volatile string Error;

        public WaveOutPlayer(JitterBuffer jb) { this.jb = jb; }

        public static int FindDevice(string prefix)
        {
            int n = waveOutGetNumDevs();
            for (int i = 0; i < n; i++)
            {
                var c = new WAVEOUTCAPS();
                if (waveOutGetDevCapsW((IntPtr)i, ref c, Marshal.SizeOf(c)) == 0 && c.szPname != null && c.szPname.StartsWith(prefix, StringComparison.OrdinalIgnoreCase)) return i;
            }
            return -1;
        }

        /// <summary>ทางเข้าของไมค์เสมือน: ปกติชื่อ "CABLE Input (VB-Audio…)" บางเครื่องชื่อ "Speakers (VB-Audio Virtual Cable)" — ไม่เอาตัว 16 ช่อง</summary>
        public static int FindCable()
        {
            int n = waveOutGetNumDevs(), alt = -1;
            for (int i = 0; i < n; i++)
            {
                var c = new WAVEOUTCAPS();
                if (waveOutGetDevCapsW((IntPtr)i, ref c, Marshal.SizeOf(c)) != 0 || c.szPname == null) continue;
                if (c.szPname.StartsWith(CableIn, StringComparison.OrdinalIgnoreCase)) return i;
                if (c.szPname.IndexOf("VB-Audio Virtual", StringComparison.OrdinalIgnoreCase) >= 0 && c.szPname.IndexOf("16 Ch", StringComparison.OrdinalIgnoreCase) < 0) alt = i;
            }
            return alt;
        }

        public void Start() { th = new Thread(Run); th.IsBackground = true; th.Priority = ThreadPriority.AboveNormal; th.Start(); }
        public void Stop() { stop = true; }

        void Run()
        {
            while (!stop)
            {
                int dev = FindCable();
                if (dev < 0) { DeviceOk = false; Error = "ไม่พบไมค์เสมือน"; Thread.Sleep(2000); continue; }
                try { Play(dev); } catch (Exception ex) { Error = ex.Message; }
                DeviceOk = false;
                Thread.Sleep(1000);
            }
        }

        void Play(int dev)
        {
            var f = new WAVEFORMATEX { wFormatTag = 1, nChannels = 1, nSamplesPerSec = 48000, wBitsPerSample = 16, nBlockAlign = 2, nAvgBytesPerSec = 96000, cbSize = 0 };
            IntPtr h;
            var ev = new AutoResetEvent(false);
            int rc = waveOutOpen(out h, (IntPtr)dev, ref f, ev.SafeWaitHandle.DangerousGetHandle(), IntPtr.Zero, CALLBACK_EVENT);
            if (rc != 0) throw new Exception("เปิดไมค์เสมือนไม่ได้ (" + rc + ")");
            int hs = Marshal.SizeOf(typeof(WAVEHDR)); int flagsOff = (int)Marshal.OffsetOf(typeof(WAVEHDR), "dwFlags");
            var hdrs = new IntPtr[Bufs]; var datas = new IntPtr[Bufs];
            var tmp = new short[Samples];
            try
            {
                for (int i = 0; i < Bufs; i++)
                {
                    datas[i] = Marshal.AllocHGlobal(Samples * 2);
                    var hd = new WAVEHDR { lpData = datas[i], dwBufferLength = Samples * 2 };
                    hdrs[i] = Marshal.AllocHGlobal(hs); Marshal.StructureToPtr(hd, hdrs[i], false);
                    waveOutPrepareHeader(h, hdrs[i], hs);
                    Marshal.Copy(new short[Samples], 0, datas[i], Samples);
                    waveOutWrite(h, hdrs[i], hs);
                }
                DeviceOk = true; Error = null;
                timeBeginPeriod(1);
                int idleChecks = 0;
                while (!stop)
                {
                    bool any = false;
                    for (int i = 0; i < Bufs; i++)
                    {
                        if ((Marshal.ReadInt32(hdrs[i], flagsOff) & 1) == 0) continue; // WHDR_DONE
                        jb.Pull(tmp, Samples);
                        Marshal.Copy(tmp, 0, datas[i], Samples);
                        if (waveOutWrite(h, hdrs[i], hs) != 0) throw new Exception("ไมค์เสมือนหาย");
                        any = true;
                    }
                    if (!any) ev.WaitOne(20);
                    if (++idleChecks > 1500) { idleChecks = 0; if (FindCable() != dev) throw new Exception("อุปกรณ์เปลี่ยน"); }
                }
            }
            finally
            {
                timeEndPeriod(1);
                waveOutReset(h);
                for (int i = 0; i < Bufs; i++) { if (hdrs[i] != IntPtr.Zero) { waveOutUnprepareHeader(h, hdrs[i], hs); Marshal.FreeHGlobal(hdrs[i]); } if (datas[i] != IntPtr.Zero) Marshal.FreeHGlobal(datas[i]); }
                waveOutClose(h);
                ev.Close();
            }
        }
    }

    // รายชื่อลำโพง/ไมค์ของ Windows และการตั้งค่าหลัก
    public static class AudioDevices
    {
        [StructLayout(LayoutKind.Sequential)] struct PROPERTYKEY { public Guid fmtid; public int pid; }
        [StructLayout(LayoutKind.Sequential)] struct PROPVARIANT { public short vt, r1, r2, r3; public IntPtr p; public IntPtr p2; }
        [ComImport, Guid("BCDE0395-E52F-467C-8E3D-C4579291692E")] class MMDeviceEnumeratorCo { }
        [ComImport, Guid("A95664D2-9614-4F35-A746-DE8DB63617E6"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface IMMDeviceEnumerator
        {
            [PreserveSig] int EnumAudioEndpoints(int flow, int mask, out IMMDeviceCollection c);
            [PreserveSig] int GetDefaultAudioEndpoint(int flow, int role, out IMMDevice d);
        }
        [ComImport, Guid("0BD7A1BE-7A1A-44DB-8397-CC5392387B5E"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface IMMDeviceCollection { [PreserveSig] int GetCount(out int n); [PreserveSig] int Item(int i, out IMMDevice d); }
        [ComImport, Guid("D666063F-1587-4E43-81F1-B948E807363F"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface IMMDevice
        {
            [PreserveSig] int Activate(ref Guid iid, int ctx, IntPtr p, out IntPtr o);
            [PreserveSig] int OpenPropertyStore(int stgm, out IPropertyStore ps);
            [PreserveSig] int GetId([MarshalAs(UnmanagedType.LPWStr)] out string id);
            [PreserveSig] int GetState(out int st);
        }
        [ComImport, Guid("886d8eeb-8cf2-4446-8d02-cdba1dbdcf99"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface IPropertyStore
        {
            [PreserveSig] int GetCount(out int n);
            [PreserveSig] int GetAt(int i, out PROPERTYKEY k);
            [PreserveSig] int GetValue(ref PROPERTYKEY k, out PROPVARIANT v);
        }
        [ComImport, Guid("870af99c-171d-4f9e-af0d-e63df40c2bc9")] class PolicyConfigCo { }
        [ComImport, Guid("f8679f50-850a-41cf-9c72-430f290290c8"), InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
        interface IPolicyConfig
        {
            [PreserveSig] int GetMixFormat(string a, IntPtr b);
            [PreserveSig] int GetDeviceFormat(string a, int b, IntPtr c);
            [PreserveSig] int ResetDeviceFormat(string a);
            [PreserveSig] int SetDeviceFormat(string a, IntPtr b, IntPtr c);
            [PreserveSig] int GetProcessingPeriod(string a, int b, IntPtr c, IntPtr d);
            [PreserveSig] int SetProcessingPeriod(string a, IntPtr b);
            [PreserveSig] int GetShareMode(string a, IntPtr b);
            [PreserveSig] int SetShareMode(string a, IntPtr b);
            [PreserveSig] int GetPropertyValue(string a, IntPtr b, IntPtr c);
            [PreserveSig] int SetPropertyValue(string a, IntPtr b, IntPtr c);
            [PreserveSig] int SetDefaultEndpoint([MarshalAs(UnmanagedType.LPWStr)] string id, int role);
            [PreserveSig] int SetEndpointVisibility(string a, int b);
        }
        [DllImport("ole32.dll")] static extern int PropVariantClear(ref PROPVARIANT v);

        public const int Render = 0, Capture = 1;
        public const string CableOut = "CABLE Output";

        public class Dev { public string Id, Name; }

        public static List<Dev> List(int flow)
        {
            var r = new List<Dev>();
            var en = (IMMDeviceEnumerator)new MMDeviceEnumeratorCo();
            IMMDeviceCollection c; if (en.EnumAudioEndpoints(flow, 1, out c) != 0) return r;
            int n; c.GetCount(out n);
            var key = new PROPERTYKEY { fmtid = new Guid("a45c254e-df1c-4efd-8020-67d146a850e0"), pid = 14 };
            for (int i = 0; i < n; i++)
            {
                IMMDevice d; if (c.Item(i, out d) != 0) continue;
                string id; d.GetId(out id);
                string name = "";
                IPropertyStore ps;
                if (d.OpenPropertyStore(0, out ps) == 0)
                {
                    PROPVARIANT v;
                    if (ps.GetValue(ref key, out v) == 0) { if (v.vt == 31) name = Marshal.PtrToStringUni(v.p); PropVariantClear(ref v); }
                }
                r.Add(new Dev { Id = id, Name = name });
            }
            return r;
        }
        public static string DefaultId(int flow)
        {
            try { var en = (IMMDeviceEnumerator)new MMDeviceEnumeratorCo(); IMMDevice d; if (en.GetDefaultAudioEndpoint(flow, 0, out d) != 0) return null; string id; d.GetId(out id); return id; }
            catch { return null; }
        }
        public static Dev Find(int flow, string prefix)
        {
            foreach (var d in List(flow)) if (d.Name != null && d.Name.StartsWith(prefix, StringComparison.OrdinalIgnoreCase)) return d;
            return null;
        }
        public static bool SetDefault(string id)
        {
            var pc = (IPolicyConfig)new PolicyConfigCo();
            bool ok = true;
            for (int role = 0; role < 3; role++) ok &= pc.SetDefaultEndpoint(id, role) == 0;
            return ok;
        }
        /// <summary>v2.17 ทางเข้าของสายไมค์เสมือน (ไม่ใช่ลำโพงจริง) — ชื่อต่างกันตามวิธีติดตั้ง</summary>
        public static bool IsCable(Dev d) { return d != null && d.Name != null && (d.Name.StartsWith("CABLE", StringComparison.OrdinalIgnoreCase) || d.Name.IndexOf("VB-Audio Virtual Cable", StringComparison.OrdinalIgnoreCase) >= 0); }
        // ไมค์มือถือเป็นไมค์หลักอยู่ไหม
        public static bool CableIsDefaultMic()
        {
            var d = Find(Capture, CableOut); if (d == null) return false;
            return d.Id == DefaultId(Capture);
        }
        /// <summary>v2.9 ไมค์ "ปกติ" ของคอม (ไม่ใช่ไมค์มือถือ): ตัวที่เลือกไว้ถ้ายังเสียบอยู่ ไม่งั้นตัวแรกที่ใช้ได้</summary>
        public static Dev NormalMic(string pref)
        {
            Dev first = null;
            foreach (var d in List(Capture))
            {
                if (d.Name != null && d.Name.StartsWith("CABLE", StringComparison.OrdinalIgnoreCase)) continue;
                if (d.Id == pref) return d;
                if (first == null) first = d;
            }
            return first;
        }
        public static bool MakeCableDefaultMic()
        {
            var d = Find(Capture, CableOut); if (d == null) return false;
            return SetDefault(d.Id);
        }
    }

    /// <summary>v2.17 กันเสียงคอม (วิดีโอ/เพลง) ไหลเข้าไมค์: ปิดลำโพงบลูทูธแล้ว Windows ชอบเลื่อนไปใช้สายไมค์เสมือนเป็นลำโพงหลัก
    /// → ย้ายไปลำโพงจริงตัวอื่นทันที และพอลำโพงเดิมกลับมา ก็คืนให้เอง · ตัดสินล้วนๆ ไม่แตะเครื่อง (ทดสอบได้)</summary>
    public class SpeakerGuard
    {
        public string Speaker = "", Parked = "";   // ลำโพงที่คนใช้จริง · ตัวที่เราย้ายไปพักไว้
        public bool Leaking;                       // เสียงคอมยังเข้าไมค์อยู่ เพราะไม่มีลำโพงตัวอื่นเลย
        static bool Call(AudioDevices.Dev d) { return d.Name != null && (d.Name.IndexOf("Hands-Free", StringComparison.OrdinalIgnoreCase) >= 0 || d.Name.StartsWith("Headset (", StringComparison.OrdinalIgnoreCase)); }
        /// <summary>คืน id ที่ต้องตั้งเป็นลำโพงหลัก หรือ null = ไม่ต้องทำอะไร</summary>
        public string Step(List<AudioDevices.Dev> all, string cur)
        {
            Leaking = false; AudioDevices.Dev c = null, spk = null;
            foreach (var d in all) { if (d.Id == cur) c = d; if (d.Id == Speaker && !AudioDevices.IsCable(d)) spk = d; }
            if (c == null) return null;
            if (!AudioDevices.IsCable(c))
            {
                if (Parked != "" && cur == Parked) { if (spk == null || spk.Id == cur) return null; Parked = ""; return spk.Id; }   // ลำโพงเดิมกลับมาแล้ว
                Speaker = cur; Parked = ""; return null;                                                                            // คนเลือกเอง / Windows สลับให้ถูกแล้ว
            }
            if (spk != null) { Parked = ""; return spk.Id; }
            // ลำโพงที่ใช้โทร (Hands-Free ของมือถือ/หูฟัง) ไว้ท้ายสุด: เสียงแย่ และอาจไปดังในมือถือ
            AudioDevices.Dev best = null, call = null;
            foreach (var d in all) { if (AudioDevices.IsCable(d)) continue; if (Call(d)) { if (call == null) call = d; } else if (best == null) best = d; }
            if (best == null) best = call;
            if (best == null) { Leaking = true; return null; }
            Parked = best.Id; return best.Id;
        }
    }
}
