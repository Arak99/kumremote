// คอมร้านปลอม (ใช้ในชุดทดสอบ): ฟังช่องทางตัวกลางจริง ได้ "music …" แล้วตอบ 🎵 แบบเดียวกับ KumPad
// node fake_pc.mjs <topic> <วินาที>
const [topic, secs] = [process.argv[2], +(process.argv[3] || 900)];
const B = "https://sabaijai.arak-tattoo.workers.dev/t/" + topic;
const end = Date.now() + secs * 1000;
let since = (await (await fetch(B + "/sub?since=-1")).json()).last;
console.log("fake pc listening", topic, "since", since);
while (Date.now() < end) {
  try {
    const j = await (await fetch(`${B}/sub?since=${since}&wait=25`)).json();
    for (const m of j.messages) {
      since = m.id;
      const b = m.body;
      if (!/^music /.test(b)) continue;
      const c = b.slice(6);
      const reply = c.startsWith("play ") ? "🎵 RUBY_PC เปิดเพลง: " + c.slice(5) + " (ทดสอบ)" : "🎵 RUBY_PC เพลง: " + c + " ✓";
      await fetch(B + "/pub", { method: "POST", body: reply });
      console.log("got", b, "→", reply);
    }
    since = Math.max(since, j.last);
  } catch (e) { console.log("err", e.message); await new Promise((r) => setTimeout(r, 2000)); }
}
