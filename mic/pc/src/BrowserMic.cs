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

        /// <summary>ไฟล์นี้มีการเลือกไมค์เฉพาะไว้ไหม (ที่ไม่ใช่ cableId)</summary>
        public static bool Pinned(string json, string cableId)
        {
            var m = Ranking.Match(json);
            if (m.Success)
            {
                string list = json.Substring(m.Index + m.Groups[1].Length, m.Length - m.Groups[1].Length);
                var first = Regex.Match(list, "\"([^\"]*)\"");
                if (first.Success && first.Groups[1].Value != "default" && first.Groups[1].Value != (cableId ?? "")) return true;
            }
            var d = DefDev.Match(json);
            if (d.Success)
            {
                string v = Regex.Match(d.Value, ":\\s*\"([^\"]*)\"").Groups[1].Value;
                if (v != "" && v != "default" && v != (cableId ?? "")) return true;
            }
            return false;
        }

        /// <summary>ล้างการเลือกไมค์ → กลับไปใช้ "ค่าเริ่มต้น" (ไมค์หลักของ Windows) แก้เฉพาะ 2 จุดนี้ ส่วนอื่นของไฟล์ไม่แตะ</summary>
        public static string Unpin(string json)
        {
            json = Ranking.Replace(json, "$1[]");
            json = DefDev.Replace(json, "$1\"\"");
            return json;
        }

        public static bool Running(Browser b) { try { return Process.GetProcessesByName(b.Exe).Length > 0; } catch { return false; } }

        /// <summary>เบราว์เซอร์ไหนยังเลือกไมค์ตัวอื่นไว้</summary>
        public static List<Browser> NeedFix(string cableId)
        {
            var r = new List<Browser>();
            foreach (var b in All)
                foreach (var p in Profiles(b))
                {
                    try { if (Pinned(File.ReadAllText(p, Encoding.UTF8), cableId)) { r.Add(b); break; } } catch { }
                }
            return r;
        }

        /// <summary>แก้ทุกโปรไฟล์ของเบราว์เซอร์นี้ (ต้องปิดเบราว์เซอร์อยู่) คืนจำนวนไฟล์ที่แก้</summary>
        public static int Fix(Browser b, string cableId)
        {
            if (Running(b)) return -1;
            int n = 0;
            foreach (var p in Profiles(b))
            {
                try
                {
                    string s = File.ReadAllText(p, Encoding.UTF8);
                    if (!Pinned(s, cableId)) continue;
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
