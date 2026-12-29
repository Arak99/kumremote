// ทดสอบเสียงจริงบน Windows: ส่งเสียง 1kHz เข้า "CABLE Input" ด้วย WaveOutPlayer แล้วอัดกลับจาก "CABLE Output"
using System; using System.Runtime.InteropServices; using System.Threading; using SabaijaiMic;
class AudioTest {
  [StructLayout(LayoutKind.Sequential)] struct WAVEFORMATEX { public ushort wFormatTag, nChannels; public uint nSamplesPerSec, nAvgBytesPerSec; public ushort nBlockAlign, wBitsPerSample, cbSize; }
  [StructLayout(LayoutKind.Sequential)] struct WAVEHDR { public IntPtr lpData; public uint dwBufferLength, dwBytesRecorded; public IntPtr dwUser; public uint dwFlags, dwLoops; public IntPtr lpNext, reserved; }
  [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)] struct WAVEINCAPS { public ushort wMid, wPid; public uint vDriverVersion; [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 32)] public string szPname; public uint dwFormats; public ushort wChannels, wReserved1; }
  [DllImport("winmm.dll")] static extern int waveInGetNumDevs();
  [DllImport("winmm.dll", CharSet = CharSet.Unicode)] static extern int waveInGetDevCapsW(IntPtr id, ref WAVEINCAPS c, int size);
  [DllImport("winmm.dll")] static extern int waveInOpen(out IntPtr h, IntPtr dev, ref WAVEFORMATEX f, IntPtr cb, IntPtr inst, int flags);
  [DllImport("winmm.dll")] static extern int waveInPrepareHeader(IntPtr h, IntPtr hdr, int size);
  [DllImport("winmm.dll")] static extern int waveInAddBuffer(IntPtr h, IntPtr hdr, int size);
  [DllImport("winmm.dll")] static extern int waveInStart(IntPtr h);
  [DllImport("winmm.dll")] static extern int waveInReset(IntPtr h);
  static int pass=0, fail=0;
  static void Ok(bool c, string n){ if(c){pass++;Console.WriteLine("PASS "+n);} else {fail++;Console.WriteLine("FAIL "+n);} }
  static void Main(){
    // v2.17 ลำโพงปิด → เสียงคอมห้ามเข้าไมค์ (จำลองรายการของคอมร้านจริง 29/12/2026)
    var S = new AudioDevices.Dev { Id = "s", Name = "Headphones (S2025)" }; var SH = new AudioDevices.Dev { Id = "sh", Name = "Headset (S2025 Hands-Free)" }; var PH = new AudioDevices.Dev { Id = "ph", Name = "Speakers (A73 Hands-Free HF Audio)" };
    var C1 = new AudioDevices.Dev { Id = "c1", Name = "CABLE Input (VB-Audio Virtual Cable)" }; var C2 = new AudioDevices.Dev { Id = "c2", Name = "CABLE In 16ch (VB-Audio Virtual Cable)" }; var C3 = new AudioDevices.Dev { Id = "c3", Name = "Speakers (VB-Audio Virtual Cable)" }; var R = new AudioDevices.Dev { Id = "r", Name = "Realtek Digital Output (Realtek(R) Audio)" };
    var on = new System.Collections.Generic.List<AudioDevices.Dev> { C2, C1, PH, SH, S, R }; var off = new System.Collections.Generic.List<AudioDevices.Dev> { C2, C1, PH, R };
    var g = new SpeakerGuard(); Ok(g.Step(on, "s") == null && g.Speaker == "s", "guard: speaker in use, nothing to do");
    Ok(g.Step(off, "c1") == "r" && g.Parked == "r", "guard: speaker off -> away from the mic cable, not to the phone"); Ok(g.Step(off, "r") == null, "guard: stays parked"); Ok(g.Step(on, "r") == "s" && g.Parked == "", "guard: speaker back -> sound goes back"); Ok(g.Step(on, "s") == null, "guard: settled");
    Ok(g.Step(off, "c2") == "r", "guard: 16ch cable too"); Ok(g.Step(on, "s") == null && g.Parked == "" && g.Speaker == "s", "guard: Windows switched back by itself");
    g.Step(off, "c1"); Ok(g.Step(on, "sh") == null && g.Speaker == "sh", "guard: the user's own choice wins"); g = new SpeakerGuard { Speaker = "s" }; Ok(g.Step(on, "c1") == "s", "guard: already leaking while the speaker is on");
    Ok(new SpeakerGuard().Step(new System.Collections.Generic.List<AudioDevices.Dev> { C1, C3, PH }, "c3") == "ph", "guard: call speaker only as last choice"); g = new SpeakerGuard(); Ok(g.Step(new System.Collections.Generic.List<AudioDevices.Dev> { C1, C2 }, "c1") == null && g.Leaking, "guard: no real speaker -> says so"); Ok(g.Step(on, null) == null, "guard: no default");
    Ok(WaveOutPlayer.FindCable() >= 0, "virtual cable input found (waveOut)");
    foreach (var d in AudioDevices.List(AudioDevices.Capture)) Console.WriteLine("capture: " + d.Name);
    foreach (var d in AudioDevices.List(AudioDevices.Render)) Console.WriteLine("render: " + d.Name);
    Ok(AudioDevices.MakeCableDefaultMic() && AudioDevices.CableIsDefaultMic(), "set CABLE Output as default mic");
    int inDev = -1; int n = waveInGetNumDevs();
    for (int i = 0; i < n; i++) { var c = new WAVEINCAPS(); waveInGetDevCapsW((IntPtr)i, ref c, Marshal.SizeOf(c)); Console.WriteLine("wavein " + i + ": " + c.szPname); if (c.szPname.StartsWith("CABLE Output")) inDev = i; }
    Ok(inDev >= 0, "CABLE Output found (waveIn)"); if (inDev < 0) { Console.WriteLine("passed="+pass+" failed="+fail); return; }
    var jb = new JitterBuffer(); jb.Reset(40); var player = new WaveOutPlayer(jb); player.Start();
    bool stop = false; long t = 0;
    var feeder = new Thread(() => { var s = new short[960]; while (!stop) { while (jb.Buffered < 4800) { for (int i = 0; i < 960; i++, t++) s[i] = (short)(12000 * Math.Sin(2 * Math.PI * 1000 * t / 48000.0)); jb.Push(s); } Thread.Sleep(1); } });
    feeder.IsBackground = true; feeder.Start();
    Thread.Sleep(1500); Ok(player.DeviceOk, "player opened CABLE Input: " + player.Error);
    var f = new WAVEFORMATEX { wFormatTag = 1, nChannels = 1, nSamplesPerSec = 48000, wBitsPerSample = 16, nBlockAlign = 2, nAvgBytesPerSec = 96000 };
    IntPtr h; int rc = waveInOpen(out h, (IntPtr)inDev, ref f, IntPtr.Zero, IntPtr.Zero, 0);
    if (rc != 0) { Console.WriteLine("48k mono rc=" + rc + " → ลองผ่าน WAVE_MAPPER"); rc = waveInOpen(out h, (IntPtr)(-1), ref f, IntPtr.Zero, IntPtr.Zero, 0); }
    Ok(rc == 0, "open CABLE Output for recording rc=" + rc);
    int len = 48000 * 2 * 2; IntPtr data = Marshal.AllocHGlobal(len); int hs = Marshal.SizeOf(typeof(WAVEHDR));
    IntPtr hdr = Marshal.AllocHGlobal(hs); Marshal.StructureToPtr(new WAVEHDR { lpData = data, dwBufferLength = (uint)len }, hdr, false);
    waveInPrepareHeader(h, hdr, hs); waveInAddBuffer(h, hdr, hs); waveInStart(h); Thread.Sleep(2300); waveInReset(h);
    var got = (WAVEHDR)Marshal.PtrToStructure(hdr, typeof(WAVEHDR)); int ns = (int)got.dwBytesRecorded / 2; var rec = new short[ns]; Marshal.Copy(data, rec, 0, ns);
    double sum = 0; int cross = 0; for (int i = ns / 4; i < ns; i++) { sum += (double)rec[i] * rec[i]; if (i > 0 && (rec[i - 1] < 0) != (rec[i] < 0)) cross++; }
    double rms = Math.Sqrt(sum / Math.Max(1, ns * 3 / 4)); double hz = cross / 2.0 / ((ns * 3 / 4) / 48000.0);
    Console.WriteLine("recorded=" + ns + " rms=" + rms.ToString("0") + " freq~" + hz.ToString("0") + "Hz");
    Ok(ns > 48000 && rms > 2000, "sound comes out of CABLE Output (rms " + rms.ToString("0") + ")");
    // วัดละเอียด: พลังที่ 1kHz เทียบทั้งหมด (Goertzel) + ช่วงเงียบ (เสียงขาด)
    int st0 = ns / 4, len2 = ns - st0; Func<double, double> gz = fq => { double w = 2 * Math.PI * fq / 48000, cw = 2 * Math.Cos(w), s0 = 0, s1 = 0, s2 = 0; for (int i = st0; i < ns; i++) { s0 = rec[i] + cw * s1 - s2; s2 = s1; s1 = s0; } return (s1 * s1 + s2 * s2 - cw * s1 * s2) / len2; };
    double tot = sum / len2 * len2 / 2.0, p1k = gz(1000); 
    int gaps = 0, run = 0; for (int i = st0; i < ns; i++) { if (Math.Abs((int)rec[i]) < 50) { run++; if (run == 96) gaps++; } else run = 0; }
    double best = 0, bestF = 0; for (int fq = 100; fq <= 6000; fq += 50) { double pw = gz(fq); if (pw > best) { best = pw; bestF = fq; } }
    Console.WriteLine("goertzel: strongest=" + bestF + "Hz  share1k=" + (p1k / Math.Max(1, tot) * 100).ToString("0.0") + "%  silentGaps(2ms+)=" + gaps);
    int show = st0; var sb = new System.Text.StringBuilder(); for (int i = 0; i < 48; i++) sb.Append(rec[show + i] + " "); Console.WriteLine("samples: " + sb);
    Ok(bestF == 1000, "strongest frequency is 1kHz (" + bestF + ")");
    Ok(gaps == 0, "no dropouts (" + gaps + ")");
    stop = true; player.Stop();
    Console.WriteLine("passed="+pass+" failed="+fail);
  }
}
