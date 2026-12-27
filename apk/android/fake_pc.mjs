// คอมร้าน + ตัวปลุกปลอม (ใช้ในชุดทดสอบ): ฟังช่องทางตัวกลางจริง แล้วตอบแบบเดียวกับ KumCom v2.16 / บอร์ด v2.16 / KumPad
//   music … → 🎵 · status → 📡 · sleep → 😴 · wake → ⚡ · busy → 🔎 · restart/shutdown → ⏻ (อีก 15 วินาที) · cancel → ↩️
//   bright N / dim on|off → 💡 · pcscreen [on|off] → 🔆/🌑 · pcshot → ภาพจริง (JPEG เล็ก) แบ่งชิ้นในช่อง <topic>-shot แล้ว 📸 <id> <จำนวน>
//   sleepdone busy N [off] → 🌙 ตั้งแล้ว
// node fake_pc.mjs <topic> <วินาที>
const [topic, secs] = [process.argv[2], +(process.argv[3] || 900)];
const B = "https://sabaijai.arak-tattoo.workers.dev/t/" + topic;
const end = Date.now() + secs * 1000;
let since = (await (await fetch(B + "/sub?since=-1")).json()).last;
let bri = 100, dim = true, scr = "on";
// JPEG 160x90 (ภาพหน้าจอปลอม)
const JPG = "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";
const pub = (body, t = B) => fetch(t + "/pub", { method: "POST", body });
// v3.2 เหมือนของจริงที่ใช้มานาน: ช่องภาพมีชิ้นเก่าค้างเต็ม 200 ชิ้น → แอปต้องยังได้ภาพใหม่
let vol = 40;
(async () => { for (let i = 0; i < 220; i += 10) await Promise.all(Array.from({ length: 10 }, (_, k) => pub(`old${(i + k) % 9} ${i + k} QUFB`, B + "-shot").catch(() => {}))); console.log("old picture pieces ready"); })();
console.log("fake pc listening", topic, "since", since);
while (Date.now() < end) {
  try {
    const j = await (await fetch(`${B}/sub?since=${since}&wait=25`)).json();
    for (const m of j.messages) {
      since = m.id;
      const b = m.body.trim(); let reply = null;
      if (/^music vol( \d+)?$/.test(b)) { if (b !== "music vol") vol = +b.slice(10); reply = `🎵 เสียงคอมอยู่ที่ ${vol}%`; }
      else if (/^music /.test(b)) { const c = b.slice(6); reply = c.startsWith("play ") ? "🎵 RUBY_PC เปิดเพลง: " + c.slice(5) + " (ทดสอบ)" : "🎵 RUBY_PC เพลง: " + c + " ✓"; }
      else if (b === "status") reply = "📡 สถานะ RUBY_PC (ทดสอบ)\n🟢 เปิดอยู่";
      else if (b === "sleep") reply = "😴 RUBY_PC กำลัง Sleep (ทดสอบ)";
      else if (b === "wake") reply = "⚡ ส่งสัญญาณปลุก RUBY_PC แล้ว รอสักครู่ (ทดสอบ)";
      else if (b === "busy") reply = "🔎 RUBY_PC ว่างอยู่ ไม่มีงานค้าง";
      else if (b === "restart") reply = "⏻ RUBY_PC กำลังรีสตาร์ท (อีก 15 วินาที) - แตะแถบในแอปเพื่อยกเลิก";
      else if (b === "shutdown") reply = "⏻ RUBY_PC กำลังปิดเครื่อง (อีก 15 วินาที) - แตะแถบในแอปเพื่อยกเลิก";
      else if (b === "cancel") reply = "↩️ RUBY_PC ยกเลิกแล้ว: การปิดเครื่อง — คอมเปิดอยู่ตามปกติ";
      else if (/^bright \d+$/.test(b)) { bri = +b.slice(7); reply = `💡 จอตัวปลุก: ${bri}% · หรี่เอง: ${dim ? "เปิด" : "ปิด"}`; }
      else if (/^dim (on|off)$/.test(b)) { dim = b.endsWith("on"); reply = `💡 จอตัวปลุก: ${bri}% · หรี่เอง: ${dim ? "เปิด" : "ปิด"}`; }
      else if (/^sleepdone off$/.test(b)) reply = "🌙 ยกเลิกแล้ว: ไม่หลับเมื่อเสร็จ (ทดสอบ)";
      else if (/^pcscreen( (on|off))?$/.test(b)) { if (b !== "pcscreen") { scr = b.slice(9); await new Promise((r) => setTimeout(r, 3500)); }   /* v2.61 ช้าเหมือนคอมจริง → ถ่ายภาพปุ่ม "กำลังปิดจอ" ได้ */ reply = scr === "on" ? "🔆 จอคอมเปิดอยู่ (ทดสอบ)" : "🌑 จอคอมดับแล้ว (ทดสอบ)"; }
      else if (b === "pcshot") {
        const id = "t" + Date.now().toString(36), half = Math.ceil(JPG.length / 2);
        await pub(`${id} 0 ${JPG.slice(0, half)}`, B + "-shot"); await pub(`${id} 1 ${JPG.slice(half)}`, B + "-shot");
        reply = `📸 ${id} 2`;
      }
      else if (/^sleepdone busy \d+( off)?$/.test(b)) reply = `🌙 ตั้งแล้ว: จะ ${b.endsWith(" off") ? "ปิดเครื่อง" : "Sleep"} เมื่อคอมทำงานเสร็จ แล้วว่าง ${b.split(" ")[2]} นาที (เตือนก่อน 60 วินาที แตะแถบในแอปเพื่อยกเลิก)`;
      if (!reply) continue;
      await pub(reply);
      console.log("got", b.slice(0, 40), "→", reply.split("\n")[0]);
    }
    since = Math.max(since, j.last);
  } catch (e) { console.log("err", e.message); await new Promise((r) => setTimeout(r, 2000)); }
}
