// PhoneMic (ไมค์มือถือ) — ตัวรับเสียงฝั่งคอม: หาคอม (UDP), ทางตรง (TCP), ทางเน็ต (ตัวกลางสบายใจ), รหัส 6 หลัก
using System;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Net.WebSockets;
using System.Text;
using System.Threading;

namespace SabaijaiMic
{
    public interface ILink { void SendText(string s); void Close(); bool Local { get; } }

    public class Session
    {
        public readonly ILink Link; readonly Engine E;
        public string Nonce = Proto.RandomHex(16), PhoneId, PhoneName, Via;
        public bool Authed, Muted, Paused, Closed;
        public byte LastType; public string Why;   // v2.19 ชนิดเสียงล่าสุด · เหตุที่ปิดสาย (จดลงบันทึก)
        public volatile bool Asking;
        public DateTime LastRx = DateTime.UtcNow;
        public Session(Engine e, ILink l) { E = e; Link = l; }
        public void SendHello() { Nonce = Proto.RandomHex(16); Send(Json.Make("t", "hello", "pc", E.S.pc, "name", E.S.name, "nonce", Nonce, "v", Proto.Version)); }
        public void Send(string s) { try { Link.SendText(s); } catch (Exception ex) { Close("คอมส่งข้อความหามือถือไม่ได้ (" + ex.Message + ")"); } }
        public void Close(string why = null) { if (Closed) return; Closed = true; Why = why; try { Link.Close(); } catch { } E.SessionClosed(this); }
        public void OnText(string s)
        {
            LastRx = DateTime.UtcNow;
            var j = Json.Parse(s); string t = Json.Str(j, "t");
            if (t == null) return;
            if (t == "hi") { SendHello(); return; }
            if (t == "ping") { int d = E.TestPongDelayMs; if (d > 0) Engine.Later(d, () => Send("{\"t\":\"pong\"}")); else Send("{\"t\":\"pong\"}"); return; }
            if (t == "testslow" && Engine.TestCmds) { int ms; int.TryParse(Json.Str(j, "ms") ?? "0", out ms); E.TestPongDelayMs = ms; E.Log("ทดสอบ: ตอบช้า " + ms + " ms"); return; }
            if (t == "mute") { Muted = Json.Bool(j, "on"); return; }
            if (t == "pause") { Paused = Json.Bool(j, "on"); return; }
            if (t == "auth" || t == "ask") E.HandleAuth(this, t, j);
        }
        public void OnAudio(byte[] p) { LastRx = DateTime.UtcNow; if (Authed) E.Audio(this, p); }
    }

    public class Settings
    {
        public string pc { get; set; }
        public string key { get; set; }
        public string name { get; set; }
        public List<PhoneInfo> phones { get; set; }
        public List<string> blocked { get; set; }
        /// <summary>หน้าตา: "auto" = ตาม Windows, "light", "dark" · ภาษา: "th" / "en" (v2.0)</summary>
        public string theme { get; set; }
        public string lang { get; set; }
        /// <summary>v2.9 ไมค์หลัก "ปกติ" ตอนมือถือไม่ได้ส่งเสียง (id อุปกรณ์) · "" = เลือกเอง · "cable" = ใช้ไมค์มือถือตลอด (ไม่สลับ)</summary>
        public string normalMic { get; set; }
        /// <summary>v2.17 ลำโพงที่ใช้จริง และตัวที่ย้ายไปพักตอนลำโพงนั้นปิดอยู่ (กันเสียงคอมเข้าไมค์)</summary>
        public string speaker { get; set; }
        public string parked { get; set; }
        public Settings() { phones = new List<PhoneInfo>(); blocked = new List<string>(); }
    }
    public class PhoneInfo { public string id { get; set; } public string name { get; set; } public string last { get; set; } }

    public class Engine
    {
        public Settings S;
        public readonly string Dir;
        public readonly JitterBuffer Jb = new JitterBuffer();
        public volatile Session Active;
        public volatile bool RelayOk; public volatile string RelayError = "กำลังเชื่อมต่อ";
        public volatile string Code, CodeError; public DateTime CodeExpiry;
        volatile float level;
        long lastSpeechTicks;
        public long LastSpeechTicks { get { return Interlocked.Read(ref lastSpeechTicks); } }
        public float Level
        {
            get { return level; }
            set
            {
                if (value >= 0.12f) Interlocked.Exchange(ref lastSpeechTicks, DateTime.UtcNow.Ticks);
                level = value;
            }
        }
        public Func<string, bool> AskApprove = name => false;
        public string RelayBase = Proto.RelayBase, CodeBase = Proto.CodeBase;
        public int TcpPort = Proto.TcpPort, UdpPort = Proto.DiscoveryPort;
        readonly object lk = new object();
        readonly List<Session> sessions = new List<Session>();
        volatile Session relaySession; ClientWebSocket ws; readonly object wsLock = new object();
        volatile bool stop; TcpListener tcp; UdpClient udp;
        readonly AutoResetEvent codeNow = new AutoResetEvent(false);

        public Engine(string dir) { Dir = dir; Directory.CreateDirectory(dir); Load(); }

        public void Log(string s)
        {
            try { lock (lk) File.AppendAllText(Path.Combine(Dir, "log_" + DateTime.Now.ToString("yyyyMM") + ".txt"), DateTime.Now.ToString("dd HH:mm:ss ") + s + "\r\n", Encoding.UTF8); } catch { }
        }
        string SettingsPath { get { return Path.Combine(Dir, "settings.json"); } }
        void Load()
        {
            try { if (File.Exists(SettingsPath)) S = Json.Deserialize<Settings>(File.ReadAllText(SettingsPath, Encoding.UTF8)); } catch { S = null; }
            if (S == null) S = new Settings();
            if (S.phones == null) S.phones = new List<PhoneInfo>(); if (S.blocked == null) S.blocked = new List<string>();
            bool dirty = false;
            if (string.IsNullOrEmpty(S.pc)) { S.pc = Proto.RandomHex(8); dirty = true; }
            if (string.IsNullOrEmpty(S.key)) { S.key = Proto.RandomHex(16); dirty = true; }
            if (string.IsNullOrEmpty(S.name)) { S.name = Environment.MachineName; dirty = true; }
            if (dirty) Save();
        }
        public void Save() { lock (lk) { try { File.WriteAllText(SettingsPath, Json.Serialize(S), Encoding.UTF8); } catch (Exception ex) { Log("บันทึกไม่ได้: " + ex.Message); } } }

        public static List<string> LocalIps()
        {
            var r = new List<string>();
            try
            {
                foreach (var ni in NetworkInterface.GetAllNetworkInterfaces())
                {
                    if (ni.OperationalStatus != OperationalStatus.Up || ni.NetworkInterfaceType == NetworkInterfaceType.Loopback) continue;
                    foreach (var a in ni.GetIPProperties().UnicastAddresses)
                        if (a.Address.AddressFamily == AddressFamily.InterNetwork && !a.Address.ToString().StartsWith("169.254.")) r.Add(a.Address.ToString());
                }
            }
            catch { }
            return r;
        }
        public string QrText() { return "SBJMIC1;" + S.pc + ";" + S.key + ";" + TcpPort + ";" + string.Join(",", LocalIps().ToArray()) + ";" + S.name; }

        public void Start()
        {
            Log("เริ่ม v" + Proto.Version + " ชื่อคอม " + S.name);
            Thread(UdpLoop); Thread(TcpLoop); Thread(RelayLoop); Thread(CodeLoop); Thread(Watchdog); Thread(UpdateLoop);
        }
        public void Stop()
        {
            stop = true;
            try { if (tcp != null) tcp.Stop(); } catch { }
            try { if (udp != null) udp.Close(); } catch { }
            try { if (ws != null) ws.Abort(); } catch { }
            lock (lk) foreach (var s in sessions.ToArray()) try { s.Link.Close(); } catch { }
        }
        static void Thread(ThreadStart f) { var t = new Thread(f); t.IsBackground = true; t.Start(); }
        public static void Later(int ms, Action f) { Thread(() => { System.Threading.Thread.Sleep(ms); try { f(); } catch { } }); }
        /// <summary>v2.19 ทดสอบเท่านั้น (คอมจำลองเปิด): ให้มือถือสั่งคอมตอบช้าได้ เพื่อจำลอง Wi-Fi ช้า</summary>
        public static bool TestCmds; public volatile int TestPongDelayMs;

        // ---------- หาคอม ----------
        void UdpLoop()
        {
            while (!stop)
            {
                try
                {
                    udp = new UdpClient(); udp.Client.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.ReuseAddress, true);
                    udp.Client.Bind(new IPEndPoint(IPAddress.Any, UdpPort));
                    while (!stop)
                    {
                        var from = new IPEndPoint(IPAddress.Any, 0);
                        byte[] b = udp.Receive(ref from);
                        if (Encoding.ASCII.GetString(b) != Proto.DiscoveryAsk) continue;
                        byte[] r = Encoding.UTF8.GetBytes(Json.Make("t", "here", "pc", S.pc, "name", S.name, "port", TcpPort, "v", Proto.Version));
                        udp.Send(r, r.Length, from);
                    }
                }
                catch (Exception ex) { if (!stop) { Log("UDP: " + ex.Message); System.Threading.Thread.Sleep(3000); } }
                finally { try { udp.Close(); } catch { } }
            }
        }

        // ---------- ทางตรง ----------
        class TcpLink : ILink
        {
            readonly TcpClient c; readonly NetworkStream ns; readonly object wl = new object();
            public TcpLink(TcpClient c) { this.c = c; ns = c.GetStream(); }
            public bool Local { get { return true; } }
            public void SendText(string s) { var b = Encoding.UTF8.GetBytes(s); lock (wl) Proto.WriteFrame(ns, 0, b, b.Length); }
            public void Close() { try { c.Close(); } catch { } }
            public byte[] Read(out byte kind) { return Proto.ReadFrame(ns, out kind); }
        }
        void TcpLoop()
        {
            while (!stop)
            {
                try
                {
                    tcp = new TcpListener(IPAddress.Any, TcpPort); tcp.Start();
                    while (!stop)
                    {
                        var c = tcp.AcceptTcpClient(); c.NoDelay = true;
                        Thread(() => ServeTcp(c));
                    }
                }
                catch (Exception ex) { if (!stop) { Log("TCP: " + ex.Message); System.Threading.Thread.Sleep(3000); } }
                finally { try { tcp.Stop(); } catch { } }
            }
        }
        void ServeTcp(TcpClient c)
        {
            var link = new TcpLink(c); var s = new Session(this, link);
            lock (lk) sessions.Add(s);
            try
            {
                c.ReceiveTimeout = 20000;
                s.SendHello();
                while (!s.Closed)
                {
                    byte kind; byte[] d = link.Read(out kind);
                    if (kind == 0) s.OnText(Encoding.UTF8.GetString(d)); else if (kind == 1) s.OnAudio(d);
                }
            }
            catch (EndOfStreamException) { s.Close("มือถือปิดสายเอง (หยุดไมค์ หรือเปลี่ยนไปต่อทางอื่น)"); }
            catch (Exception ex) { s.Close("สาย Wi-Fi/USB ขาด (" + Short(ex) + ")"); }
            s.Close("มือถือปิดสายเอง");
        }

        // ---------- ทางเน็ต ----------
        class RelayLink : ILink
        {
            readonly Engine e; public RelayLink(Engine e) { this.e = e; }
            public bool Local { get { return false; } }
            public void SendText(string s) { e.WsSend(s); }
            public void Close() { }
        }
        void WsSend(string s)
        {
            lock (wsLock)
            {
                var w = ws; if (w == null || w.State != WebSocketState.Open) throw new IOException("ไม่ได้ต่อเน็ต");
                w.SendAsync(new ArraySegment<byte>(Encoding.UTF8.GetBytes(s)), WebSocketMessageType.Text, true, CancellationToken.None).Wait(5000);
            }
        }
        void RelayLoop()
        {
            try { ServicePointManager.SecurityProtocol |= SecurityProtocolType.Tls12; } catch { }
            int wait = 2;
            while (!stop)
            {
                var w = new ClientWebSocket();
                try
                {
                    w.Options.KeepAliveInterval = TimeSpan.FromSeconds(20);
                    if (!w.ConnectAsync(new Uri(RelayBase + Proto.Room(S.key) + "/ws?role=pc"), CancellationToken.None).Wait(15000)) throw new TimeoutException("หมดเวลา");
                    ws = w; RelayOk = true; RelayError = null; wait = 2;
                    Log("ต่อทางเน็ตได้");
                    var buf = new byte[65536]; var ms = new MemoryStream(); DateTime lastPing = DateTime.UtcNow;
                    while (!stop && w.State == WebSocketState.Open)
                    {
                        var task = w.ReceiveAsync(new ArraySegment<byte>(buf), CancellationToken.None);
                        while (!task.Wait(1000))
                        {
                            if (stop) return;
                            if ((DateTime.UtcNow - lastPing).TotalSeconds > 25) { lastPing = DateTime.UtcNow; try { WsSend("ping"); } catch { } }
                        }
                        var r = task.Result;
                        if (r.MessageType == WebSocketMessageType.Close) break;
                        ms.Write(buf, 0, r.Count);
                        if (!r.EndOfMessage) continue;
                        byte[] msg = ms.ToArray(); ms.SetLength(0);
                        if (r.MessageType == WebSocketMessageType.Text) RelayText(Encoding.UTF8.GetString(msg)); else RelayAudio(msg);
                    }
                }
                catch (Exception ex) { RelayError = "ต่อเน็ตไม่ได้ (" + Short(ex) + ")"; }
                RelayOk = false; ws = null;
                var rs = relaySession; if (rs != null) rs.Close("ทางอินเทอร์เน็ตของคอมหลุด" + (RelayError != null ? " (" + RelayError + ")" : ""));
                try { w.Abort(); w.Dispose(); } catch { }
                if (stop) return;
                if (RelayError == null) RelayError = "หลุดจากเน็ต กำลังต่อใหม่";
                for (int i = 0; i < wait && !stop; i++) System.Threading.Thread.Sleep(1000);
                wait = Math.Min(wait * 2, 30);
            }
        }
        static string Short(Exception ex) { while (ex.InnerException != null) ex = ex.InnerException; return ex.Message; }
        void RelayText(string s)
        {
            if (s == "pong") return;
            var j = Json.Parse(s);
            if (Json.Str(j, "t") == "peer")
            {
                if (!Json.Bool(j, "on")) { var old = relaySession; if (old != null) old.Close("มือถือออกจากทางอินเทอร์เน็ต"); }
                return;
            }
            if (Json.Str(j, "t") == "hi")
            {
                var old = relaySession; if (old != null) old.Close("มือถือต่อทางอินเทอร์เน็ตใหม่");
                var ns = new Session(this, new RelayLink(this)); relaySession = ns; lock (lk) sessions.Add(ns);
            }
            var rs = relaySession; if (rs != null) rs.OnText(s);
        }
        void RelayAudio(byte[] b) { var rs = relaySession; if (rs != null) rs.OnAudio(b); }

        // ---------- จับคู่ ----------
        public void HandleAuth(Session s, string t, Dictionary<string, object> j)
        {
            string pid = Json.Str(j, "phone"), pname = Json.Str(j, "pname") ?? "โทรศัพท์", via = Json.Str(j, "via") ?? (s.Link.Local ? "wifi" : "net");
            if (string.IsNullOrEmpty(pid)) { s.Send(Json.Make("t", "no", "why", "bad")); return; }
            bool known = Proto.SameText(Json.Str(j, "mac"), Proto.Mac(S.key, s.Nonce));
            if (t == "auth" && !known) { s.Send(Json.Make("t", "no", "why", "badkey")); Log("กุญแจผิดจาก " + pname); return; }
            // v2.15: มือถือรุ่นใหม่กว่าคอม → เช็กหน้าเว็บทันที (คอมจะอัปเดตตามเองตอนมือถือไม่ได้ส่งเสียง)
            string pv = Json.Str(j, "v"); if (Proto.Newer(pv, Proto.Version)) { Log("มือถือเป็น v" + pv + " ใหม่กว่าคอม → เช็กอัปเดต"); CheckUpdateNow(); }
            bool blocked; lock (lk) blocked = S.blocked.Contains(pid);
            if (t == "ask" || blocked)
            {
                if (t == "ask" && !s.Link.Local) { s.Send(Json.Make("t", "no", "why", "denied")); return; }
                Log("ขออนุญาต: " + pname + (blocked ? " (เคยลบไว้)" : ""));
                bool yes = false;
                s.Asking = true; // ระหว่างรอคนกดอนุญาต ไม่ตัดสายเพราะเงียบ
                try { yes = AskApprove(pname + (blocked ? L.T(" (เคยลบออกจากรายการ)", " (previously removed)") : "")); } catch { }
                s.Asking = false; s.LastRx = DateTime.UtcNow;
                if (!yes) { s.Send(Json.Make("t", "no", "why", "denied")); Log("ไม่อนุญาต " + pname); return; }
                lock (lk) S.blocked.Remove(pid);
            }
            s.PhoneId = pid; s.PhoneName = pname; s.Via = via; s.Authed = true;
            lock (lk)
            {
                var p = S.phones.Find(x => x.id == pid);
                if (p == null) { p = new PhoneInfo { id = pid }; S.phones.Add(p); }
                p.name = pname; p.last = DateTime.Now.ToString("yyyy-MM-dd HH:mm");
            }
            Save();
            string ips = string.Join(",", LocalIps().ToArray());
            if (t == "ask") s.Send(Json.Make("t", "welcome", "key", S.key, "pc", S.pc, "name", S.name, "ips", ips, "port", TcpPort));
            else s.Send(Json.Make("t", "ok", "name", S.name, "ips", ips, "port", TcpPort));
            var prev = Active;
            Active = s;
            Jb.Reset(s.Link.Local ? 40 : 160);
            if (prev != null && prev != s && prev.PhoneId != pid) prev.Send(Json.Make("t", "taken", "by", pname));
            Log("รับเสียงจาก " + pname + " ทาง " + via);
            // v2.19: มือถือเครื่องเดิมต่อเข้ามาใหม่ทั้งที่สายเดิมยังไม่ปิด = สายเดิมค้าง → ปิดทิ้งและจดไว้
            if (prev != null && prev != s && prev.PhoneId == pid) { Log("  (สายเดิมทาง " + prev.Via + " ค้างอยู่ มือถือเลยต่อใหม่)"); prev.Close("มีสายใหม่แทน"); }
        }
        public void Audio(Session s, byte[] p)
        {
            if (s != Active) return;
            // v2.19: มือถือสลับชนิดเสียงเอง (Wi-Fi ช้า = แบบเบา) → จด + ปรับที่พักเสียงให้พอดี
            if (p.Length > 0 && p[0] != s.LastType)
            {
                if (s.LastType != 0 && s.Link.Local) Log(p[0] == Proto.AudioAdpcm24 ? "Wi-Fi ช้า มือถือเปลี่ยนไปส่งเสียงแบบเบา" : "Wi-Fi ดีขึ้น มือถือกลับมาส่งเสียงแบบเต็ม");
                s.LastType = p[0];
                if (s.Link.Local) Jb.Reset(p[0] == Proto.AudioAdpcm24 ? 120 : 40);
            }
            short[] pcm = Proto.DecodeAudio(p);
            int peak = 0; foreach (short v in pcm) { int a = v < 0 ? -v : v; if (a > peak) peak = a; }
            Level = Math.Max(Level * 0.88f, Proto.Loud(peak));
            Jb.Push(pcm);
        }
        public void SessionClosed(Session s)
        {
            lock (lk) sessions.Remove(s);
            if (relaySession == s) relaySession = null;
            if (Active == s) { Active = null; Jb.Reset(40); Log("มือถือหลุด/หยุด: " + s.PhoneName + " ทาง " + s.Via + (string.IsNullOrEmpty(s.Why) ? "" : " — " + s.Why)); }
        }
        /// <summary>v2.19: เดิม 8 วิ สั้นไปตอน Wi-Fi/เน็ตช้า (ตัดสายทิ้งทั้งที่ยังใช้ได้) → 15 วิ</summary>
        public const int DeadSec = 15;
        void Watchdog()
        {
            while (!stop)
            {
                System.Threading.Thread.Sleep(1000);
                Session[] all; lock (lk) all = sessions.ToArray();
                foreach (var s in all) if (!s.Asking && (DateTime.UtcNow - s.LastRx).TotalSeconds > DeadSec) s.Close("ไม่ได้ยินอะไรจากมือถือ " + DeadSec + " วินาที");
                if (Active == null) level *= 0.5f; // Decay is not a speech sample.
            }
        }
        public void RemovePhone(string id)
        {
            lock (lk) { S.phones.RemoveAll(x => x.id == id); if (!S.blocked.Contains(id)) S.blocked.Add(id); }
            Save();
            var a = Active; if (a != null && a.PhoneId == id) { a.Send(Json.Make("t", "no", "why", "removed")); a.Close(); }
        }
        public void Rename(string name) { if (string.IsNullOrEmpty(name)) return; S.name = name.Trim(); Save(); codeNow.Set(); }
        public void NewCode() { codeNow.Set(); }

        // ---------- เช็กเวอร์ชันใหม่ (ทุก 6 ชม.) ----------
        public volatile string LatestVersion;
        public string VersionUrl = "https://arak99.github.io/kumremote/mic/version.json";
        readonly AutoResetEvent updNow = new AutoResetEvent(false); DateTime lastUpd = DateTime.MinValue;
        /// <summary>กดปุ่ม "เช็กอัปเดต": ถามหน้าเว็บทันที คืนเลขรุ่นล่าสุด (null = เช็กไม่ได้)</summary>
        public string CheckNow()
        {
            try
            {
                using (var wc = new WebClient { Encoding = Encoding.UTF8 })
                {
                    var j = Json.Parse(wc.DownloadString(VersionUrl + "?t=" + DateTime.UtcNow.Ticks));
                    string v = Json.Str(j, "pc"); if (v != null) { LatestVersion = v; lastUpd = DateTime.UtcNow; }
                    return v;
                }
            }
            catch { return null; }
        }
        /// <summary>เปิดหน้าต่างขึ้นมาดู → เช็กเวอร์ชันใหม่ (ไม่ถี่กว่า 10 นาที)</summary>
        public void CheckUpdateNow() { lastUpd = DateTime.MinValue; updNow.Set(); }
        public void CheckUpdateSoon() { if ((DateTime.UtcNow - lastUpd).TotalMinutes >= 10) updNow.Set(); }
        void UpdateLoop()
        {
            System.Threading.Thread.Sleep(5000);
            while (!stop)
            {
                lastUpd = DateTime.UtcNow;
                try
                {
                    using (var wc = new WebClient { Encoding = Encoding.UTF8 })
                    {
                        var j = Json.Parse(wc.DownloadString(VersionUrl + "?t=" + DateTime.UtcNow.Ticks));
                        string v = Json.Str(j, "pc"); if (v != null) LatestVersion = v;
                    }
                }
                catch { }
                updNow.WaitOne(TimeSpan.FromHours(1));
            }
        }

        // ---------- รหัส 6 หลัก ----------
        void CodeLoop()
        {
            var rnd = new Random();
            while (!stop)
            {
                bool ok = false;
                for (int tries = 0; tries < 5 && !ok && !stop; tries++)
                {
                    string c = rnd.Next(100000, 1000000).ToString();
                    try
                    {
                        var req = (HttpWebRequest)WebRequest.Create(CodeBase + c);
                        req.Method = "POST"; req.ContentType = "application/json"; req.Timeout = 15000;
                        byte[] body = Encoding.UTF8.GetBytes(Json.Make("pc", S.pc, "name", S.name, "key", S.key, "port", TcpPort, "ips", string.Join(",", LocalIps().ToArray()), "v", Proto.Version));
                        using (var st = req.GetRequestStream()) st.Write(body, 0, body.Length);
                        using (var resp = (HttpWebResponse)req.GetResponse()) { }
                        Code = c; CodeExpiry = DateTime.Now.AddMinutes(10); CodeError = null; ok = true;
                    }
                    catch (WebException ex)
                    {
                        var hr = ex.Response as HttpWebResponse;
                        if (hr != null && (int)hr.StatusCode == 409) continue;
                        CodeError = L.T("ต้องใช้อินเทอร์เน็ตเพื่อขอรหัส", "Internet required for codes"); Code = null;
                        break;
                    }
                    catch (Exception) { CodeError = L.T("ต้องใช้อินเทอร์เน็ตเพื่อขอรหัส", "Internet required for codes"); Code = null; break; }
                }
                codeNow.WaitOne(ok ? TimeSpan.FromMinutes(9) : TimeSpan.FromSeconds(20));
            }
        }
    }

    // ที่พักเสียงกันกระตุก
    public class JitterBuffer
    {
        readonly short[] buf = new short[48000 * 2]; int r, w, count, target = 1920; bool playing;
        readonly object lk = new object();
        public void Reset(int targetMs) { lock (lk) { r = w = count = 0; playing = false; target = targetMs * 48; } }
        public int Buffered { get { lock (lk) return count; } }
        public void Push(short[] s)
        {
            lock (lk)
            {
                foreach (short v in s) { buf[w] = v; w = (w + 1) % buf.Length; if (count < buf.Length) count++; else r = (r + 1) % buf.Length; }
                int max = target + 4800; // เกินเป้า 100ms → ทิ้งของเก่า กันเสียงช้า
                if (count > max) { int drop = count - target; r = (r + drop) % buf.Length; count -= drop; }
            }
        }
        public void Pull(short[] dst, int n)
        {
            lock (lk)
            {
                if (!playing && count >= target) playing = true;
                if (!playing || count < n) { Array.Clear(dst, 0, n); if (count < n) playing = false; return; }
                for (int i = 0; i < n; i++) { dst[i] = buf[r]; r = (r + 1) % buf.Length; }
                count -= n;
            }
        }
    }
}
