// คอมจำลองทางเน็ต (Node) สำหรับทดสอบแอป Android ผ่านตัวกลางจริง: node fake_pc_relay.mjs <key> <วินาที>
import crypto from "node:crypto";
const key = process.argv[2], secs = +process.argv[3] || 600;
const room = crypto.createHash("sha256").update("sbjmic-room:" + key).digest("hex").slice(0, 32);
const url = "wss://sabaijai.arak-tattoo.workers.dev/mic/" + room + "/ws?role=pc";
let frames = 0, bytes = 0, nonce = "", authed = false, ws;
const log = (s) => console.log(new Date().toISOString().slice(11, 19) + " " + s);
function open() {
  ws = new WebSocket(url); ws.binaryType = "arraybuffer";
  ws.onopen = () => log("relay open");
  ws.onclose = () => { log("relay closed"); setTimeout(open, 2000); };
  ws.onmessage = (e) => {
    if (typeof e.data !== "string") { frames++; bytes += e.data.byteLength; const t = new Uint8Array(e.data)[0]; if (frames % 50 === 1) log(`audio type=${t} frames=${frames} bytes=${bytes}`); return; }
    if (e.data === "pong") return;
    const j = JSON.parse(e.data);
    if (j.t === "peer") { log("peer " + j.on); if (!j.on) authed = false; return; }
    if (j.t === "hi") { nonce = crypto.randomBytes(16).toString("hex"); ws.send(JSON.stringify({ t: "hello", pc: "e2e0e2e0e2e0e2e0", name: "FAKE-PC", nonce, v: "1.0" })); return; }
    if (j.t === "auth") {
      const mac = crypto.createHmac("sha256", key).update(nonce).digest("hex");
      authed = mac === j.mac; log(`auth ${j.pname} via=${j.via} ok=${authed}`);
      ws.send(JSON.stringify(authed ? { t: "ok", name: "FAKE-PC", ips: "" } : { t: "no", why: "badkey" })); return;
    }
    if (j.t === "ping") { ws.send('{"t":"pong"}'); return; }
  };
}
open();
setInterval(() => { try { ws.send("ping"); } catch {} }, 20000);
setTimeout(() => { log(`TOTAL relay audio frames=${frames} bytes=${bytes}`); process.exit(0); }, secs * 1000);
