// PhoneMic (ไมค์มือถือ) — ข้อตกลงการคุยกันระหว่างมือถือกับคอม (ต้องตรงกับแอป Android)
//
// หาคอม (Wi-Fi/สาย USB/ฮอตสปอตเดียวกัน): มือถือส่ง UDP "SBJMIC1?" ไปพอร์ต 47820 → คอมตอบ {"t":"here","pc","name","port","v"}
// ทางตรง: TCP พอร์ต 47821 · แต่ละก้อน = [ชนิด 1 ไบต์: 0=JSON 1=เสียง][ยาว 2 ไบต์ LE][ข้อมูล]
// ทางเน็ต: wss://sabaijai.arak-tattoo.workers.dev/mic/<room>/ws?role=pc|phone (ตัวหนังสือ = JSON, ไบนารี = เสียง)
//          room = sha256("sbjmic-room:" + key) 32 ตัวแรก · มือถือส่ง {"t":"hi"} → คอมส่ง hello
// คุยกัน: คอม {"t":"hello","pc","name","nonce","v"} → มือถือ {"t":"auth","phone","pname","mac","via"}
//         (mac = HMAC-SHA256(กุญแจ, nonce) เป็น hex) หรือ {"t":"ask",...} (ทางตรงเท่านั้น = ขออนุญาตครั้งแรก)
//         → คอม {"t":"ok","name"} / {"t":"welcome","key","pc","name"} / {"t":"no","why"}
//         มือถือส่ง {"t":"ping"} ทุก 2 วิ → คอม {"t":"pong"} · {"t":"mute","on":bool} · {"t":"pause","on":bool} (แอปอื่นในมือถือใช้ไมค์ — v1.1)
// เสียง: [ชนิด][ลำดับ 2 ไบต์ LE][ข้อมูล] ชนิด 1 = PCM 16 บิต 48kHz โมโน · ชนิด 2 = IMA ADPCM 24kHz
//        (ADPCM: [ค่าเริ่ม int16][index][0][ครึ่งไบต์ ตัวล่างก่อน])
using System;
using System.IO;
using System.Security.Cryptography;
using System.Text;

namespace SabaijaiMic
{
    /// <summary>ภาษาของข้อความ: L.T("ไทย", "English") (v2.0)</summary>
    public static class L
    {
        public static bool En;
        public static string T(string th, string en) { return En ? en : th; }
    }

    public static class Proto
    {
        public const string Version = "2.15";
        /// <summary>ความดังสำหรับแถบเสียง 0..1 แบบเดซิเบล (-54 dB = 0, -6 dB = 1) — เหมือนแอปมือถือ</summary>
        public static float Loud(int peak) { if (peak <= 0) return 0; double db = 20 * Math.Log10(peak / 32768.0); return (float)Math.Max(0, Math.Min(1, (db + 54) / 48)); }
        public const int DiscoveryPort = 47820;
        public const int TcpPort = 47821;
        public const string DiscoveryAsk = "SBJMIC1?";
        public const string RelayBase = "wss://sabaijai.arak-tattoo.workers.dev/mic/";
        public const string CodeBase = "https://sabaijai.arak-tattoo.workers.dev/mic/code/";
        public const byte AudioPcm48 = 1, AudioAdpcm24 = 2;

        public static bool Newer(string a, string b)
        {
            if (string.IsNullOrEmpty(a)) return false;
            string[] x = a.Split('.'), y = (b ?? "0").Split('.');
            for (int i = 0; i < Math.Max(x.Length, y.Length); i++)
            {
                int p = 0, q = 0; if (i < x.Length) int.TryParse(x[i], out p); if (i < y.Length) int.TryParse(y[i], out q);
                if (p != q) return p > q;
            }
            return false;
        }

        public static string Hex(byte[] b) { var sb = new StringBuilder(b.Length * 2); foreach (byte x in b) sb.Append(x.ToString("x2")); return sb.ToString(); }
        public static string RandomHex(int bytes) { var b = new byte[bytes]; using (var r = RandomNumberGenerator.Create()) r.GetBytes(b); return Hex(b); }
        public static string Room(string key)
        {
            using (var s = SHA256.Create()) return Hex(s.ComputeHash(Encoding.UTF8.GetBytes("sbjmic-room:" + key))).Substring(0, 32);
        }
        public static string Mac(string key, string nonce)
        {
            using (var h = new HMACSHA256(Encoding.UTF8.GetBytes(key))) return Hex(h.ComputeHash(Encoding.UTF8.GetBytes(nonce)));
        }
        public static bool SameText(string a, string b)
        {
            if (a == null || b == null || a.Length != b.Length) return false;
            int d = 0; for (int i = 0; i < a.Length; i++) d |= a[i] ^ b[i]; return d == 0;
        }

        // ---- ก้อนข้อมูลทาง TCP ----
        public static void WriteFrame(Stream s, byte kind, byte[] data, int len)
        {
            var hdr = new byte[] { kind, (byte)(len & 0xff), (byte)(len >> 8) };
            var all = new byte[3 + len]; Buffer.BlockCopy(hdr, 0, all, 0, 3); Buffer.BlockCopy(data, 0, all, 3, len);
            s.Write(all, 0, all.Length);
        }
        static void ReadExact(Stream s, byte[] b, int n)
        {
            int got = 0;
            while (got < n) { int r = s.Read(b, got, n - got); if (r <= 0) throw new EndOfStreamException(); got += r; }
        }
        public static byte[] ReadFrame(Stream s, out byte kind)
        {
            var h = new byte[3]; ReadExact(s, h, 3);
            kind = h[0]; int len = h[1] | (h[2] << 8);
            var d = new byte[len]; ReadExact(s, d, len); return d;
        }

        // ---- IMA ADPCM ----
        static readonly int[] IndexTable = { -1, -1, -1, -1, 2, 4, 6, 8, -1, -1, -1, -1, 2, 4, 6, 8 };
        static readonly int[] StepTable = {
            7,8,9,10,11,12,13,14,16,17,19,21,23,25,28,31,34,37,41,45,50,55,60,66,73,80,88,97,107,118,130,143,157,173,190,209,230,253,279,307,
            337,371,408,449,494,544,598,658,724,796,876,963,1060,1166,1282,1411,1552,1707,1878,2066,2272,2499,2749,3024,3327,3660,4026,
            4428,4871,5358,5894,6484,7132,7845,8630,9493,10442,11487,12635,13899,15289,16818,18500,20350,22385,24623,27086,29794,32767 };

        public class AdpcmState { public int Pred; public int Index; }

        public static byte[] AdpcmEncode(short[] pcm, int n, AdpcmState st)
        {
            var o = new byte[4 + (n + 1) / 2];
            o[0] = (byte)(st.Pred & 0xff); o[1] = (byte)((st.Pred >> 8) & 0xff); o[2] = (byte)st.Index; o[3] = 0;
            for (int i = 0; i < n; i++)
            {
                int step = StepTable[st.Index], diff = pcm[i] - st.Pred, code = 0;
                if (diff < 0) { code = 8; diff = -diff; }
                int delta = step >> 3;
                if (diff >= step) { code |= 4; diff -= step; delta += step; }
                if (diff >= step >> 1) { code |= 2; diff -= step >> 1; delta += step >> 1; }
                if (diff >= step >> 2) { code |= 1; delta += step >> 2; }
                st.Pred += (code & 8) != 0 ? -delta : delta;
                if (st.Pred > 32767) st.Pred = 32767; if (st.Pred < -32768) st.Pred = -32768;
                st.Index += IndexTable[code]; if (st.Index < 0) st.Index = 0; if (st.Index > 88) st.Index = 88;
                if ((i & 1) == 0) o[4 + i / 2] = (byte)code; else o[4 + i / 2] |= (byte)(code << 4);
            }
            return o;
        }

        public static short[] AdpcmDecode(byte[] b, int off, int len)
        {
            int pred = (short)(b[off] | (b[off + 1] << 8)), index = b[off + 2];
            if (index > 88) index = 88;
            int n = (len - 4) * 2; var o = new short[n];
            for (int i = 0; i < n; i++)
            {
                int code = (b[off + 4 + i / 2] >> ((i & 1) * 4)) & 15, step = StepTable[index];
                int delta = step >> 3;
                if ((code & 4) != 0) delta += step; if ((code & 2) != 0) delta += step >> 1; if ((code & 1) != 0) delta += step >> 2;
                pred += (code & 8) != 0 ? -delta : delta;
                if (pred > 32767) pred = 32767; if (pred < -32768) pred = -32768;
                index += IndexTable[code]; if (index < 0) index = 0; if (index > 88) index = 88;
                o[i] = (short)pred;
            }
            return o;
        }

        // แปลงแพ็กเกตเสียงเป็น PCM 48kHz
        public static short[] DecodeAudio(byte[] p)
        {
            if (p.Length < 3) return new short[0];
            if (p[0] == AudioPcm48)
            {
                int n = (p.Length - 3) / 2; var o = new short[n];
                for (int i = 0; i < n; i++) o[i] = (short)(p[3 + i * 2] | (p[4 + i * 2] << 8));
                return o;
            }
            if (p[0] == AudioAdpcm24 && p.Length >= 7)
            {
                short[] s = AdpcmDecode(p, 3, p.Length - 3);
                var o = new short[s.Length * 2];
                for (int i = 0; i < s.Length; i++)
                {
                    int next = i + 1 < s.Length ? s[i + 1] : s[i];
                    o[i * 2] = s[i]; o[i * 2 + 1] = (short)((s[i] + next) / 2);
                }
                return o;
            }
            return new short[0];
        }
    }

    // JSON แบบง่าย (ใช้ของ .NET)
    public static class Json
    {
        static readonly System.Web.Script.Serialization.JavaScriptSerializer S = new System.Web.Script.Serialization.JavaScriptSerializer();
        public static string Make(params object[] kv)
        {
            var d = new System.Collections.Generic.Dictionary<string, object>();
            for (int i = 0; i + 1 < kv.Length; i += 2) d[(string)kv[i]] = kv[i + 1];
            return S.Serialize(d);
        }
        public static System.Collections.Generic.Dictionary<string, object> Parse(string s)
        {
            try { return S.Deserialize<System.Collections.Generic.Dictionary<string, object>>(s); } catch { return null; }
        }
        public static string Str(System.Collections.Generic.Dictionary<string, object> d, string k)
        {
            object v; if (d != null && d.TryGetValue(k, out v) && v != null) return Convert.ToString(v); return null;
        }
        public static bool Bool(System.Collections.Generic.Dictionary<string, object> d, string k)
        {
            object v; return d != null && d.TryGetValue(k, out v) && v is bool && (bool)v;
        }
        public static string Serialize(object o) { return S.Serialize(o); }
        public static T Deserialize<T>(string s) { return S.Deserialize<T>(s); }
    }
}
