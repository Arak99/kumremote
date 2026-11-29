// PhoneMic (ไมค์มือถือ) — ให้ Chrome / Edge ใช้ "ไมค์หลักของ Windows" (= ไมค์มือถือ)
// ถ้าเคยเลือกไมค์ตัวอื่นไว้ในเบราว์เซอร์ (เช่น WO Mic) เบราว์เซอร์จะไม่ตามไมค์หลักของ Windows
// วิธีแก้: ล้างค่าที่เลือกไว้ในไฟล์ Preferences ของแต่ละโปรไฟล์ (ทำได้ตอนเบราว์เซอร์ปิดอยู่เท่านั้น) แล้วสำรองไฟล์เดิมไว้ก่อน
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Text;
using System.Text.RegularExpressions;

namespace SabaijaiMic
{
    public static class BrowserMic
    {
        public class Browser { public string Name, Exe, UserData; }
        public static readonly Browser[] All = {
            new Browser { Name = "Chrome", Exe = "chrome", UserData = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), @"Google\Chrome\User Data") },
            new Browser { Name = "Edge", Exe = "msedge", UserData = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), @"Microsoft\Edge\User Data") },
        };
        static readonly Regex Ranking = new Regex("(\"audio_input\"\\s*:\\s*\\{[^{}]*?\"user_preference_ranking\"\\s*:\\s*)\\[[^\\]]*\\]");
        static readonly Regex DefDev = new Regex("(\"default_audio_capture_device\"\\s*:\\s*)\"[^\"]*\"");

        public static List<string> Profiles(Browser b)
        {
            var r = new List<string>();
            try
            {
                if (!Directory.Exists(b.UserData)) return r;
                foreach (var d in Directory.GetDirectories(b.UserData))
                {
                    string n = Path.GetFileName(d);
                    if (n != "Default" && !n.StartsWith("Profile ")) continue;
                    string p = Path.Combine(d, "Preferences"); if (File.Exists(p)) r.Add(p);
                }
            }
            catch { }
            return r;
        }

        /// <summary>ไมค์ที่เบราว์เซอร์เลือกใช้อันดับแรก (id) — ใช้รายการใหม่ (ranking) ก่อน ถ้าไม่มีค่อยดูค่าเก่า</summary>
        public static string FirstChoice(string json)
        {
            var m = Ranking.Match(json);
            if (m.Success)
            {
                string list = json.Substring(m.Index + m.Groups[1].Length, m.Length - m.Groups[1].Length);
                var first = Regex.Match(list, "\"([^\"]*)\"");
                if (first.Success) return first.Groups[1].Value;
                return ""; // มีรายการแต่ว่าง = ใช้ค่าเริ่มต้น
            }
            var d = DefDev.Match(json);
            if (d.Success) return Regex.Match(d.Value, ":\\s*\"([^\"]*)\"").Groups[1].Value;
            return "";
        }

        /// <summary>เบราว์เซอร์ "ใช้ไมค์ตัวอื่นที่เสียบอยู่จริง" ไหม → คืนชื่อไมค์ตัวนั้น (null = ไม่มีปัญหา)
        /// ไม่เตือนถ้า: ใช้ค่าเริ่มต้น, ใช้ไมค์มือถือ, หรือ id ที่ไม่รู้จัก/ถอดไปแล้ว (เบราว์เซอร์จะใช้ตัวถัดไปเอง)</summary>
        public static string PinnedTo(string json, string cableId, IDictionary<string, string> active)
        {
            string f = FirstChoice(json);
            if (f == "" || f == "default" || f == "communications" || f == (cableId ?? "\u0001")) return null;
            string name;
            if (active != null && active.TryGetValue(f, out name) && f != cableId) return name;
            return null;
        }

        /// <summary>ล้างการเลือกไมค์ → กลับไปใช้ "ค่าเริ่มต้น" (ไมค์หลักของ Windows) แก้เฉพาะ 2 จุดนี้ ส่วนอื่นของไฟล์ไม่แตะ</summary>
        public static string Unpin(string json)
        {
            json = Ranking.Replace(json, "$1[]");
            json = DefDev.Replace(json, "$1\"\"");
            return json;
        }

        public static bool Running(Browser b) { try { return Process.GetProcessesByName(b.Exe).Length > 0; } catch { return false; } }

        public class Need { public Browser B; public string Mic; }

        /// <summary>รายชื่อไมค์ที่เสียบอยู่ (id → ชื่อ)</summary>
        public static Dictionary<string, string> ActiveMics()
        {
            var r = new Dictionary<string, string>();
            try { foreach (var d in AudioDevices.List(AudioDevices.Capture)) if (d.Id != null) r[d.Id] = d.Name; } catch { }
            return r;
        }

        /// <summary>เบราว์เซอร์ไหนใช้ไมค์ตัวอื่นอยู่จริง</summary>
        public static List<Need> NeedFix(string cableId, IDictionary<string, string> active)
        {
            var r = new List<Need>();
            foreach (var b in All)
                foreach (var p in Profiles(b))
                {
                    try { string mic = PinnedTo(File.ReadAllText(p, Encoding.UTF8), cableId, active); if (mic != null) { r.Add(new Need { B = b, Mic = mic }); break; } } catch { }
                }
            return r;
        }

        /// <summary>บันทึก id ที่เบราว์เซอร์เลือกไว้ (ไว้ตรวจปัญหา — ไม่มีข้อมูลส่วนตัว)</summary>
        public static string Describe(string cableId)
        {
            var sb = new StringBuilder("cable=" + cableId);
            foreach (var b in All) foreach (var p in Profiles(b)) { try { sb.Append(" | " + b.Name + "/" + Path.GetFileName(Path.GetDirectoryName(p)) + "=" + FirstChoice(File.ReadAllText(p, Encoding.UTF8))); } catch { } }
            return sb.ToString();
        }

        /// <summary>แก้ทุกโปรไฟล์ของเบราว์เซอร์นี้ (ต้องปิดเบราว์เซอร์อยู่) คืนจำนวนไฟล์ที่แก้</summary>
        public static int Fix(Browser b, string cableId, IDictionary<string, string> active)
        {
            if (Running(b)) return -1;
            int n = 0;
            foreach (var p in Profiles(b))
            {
                try
                {
                    string s = File.ReadAllText(p, Encoding.UTF8);
                    if (PinnedTo(s, cableId, active) == null) continue;
                    File.Copy(p, p + ".before-PhoneMic.bak", true);
                    File.WriteAllText(p, Unpin(s), new UTF8Encoding(false));
                    n++;
                }
                catch { }
            }
            return n;
        }
    }
}
