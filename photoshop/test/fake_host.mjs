#!/usr/bin/env node
// ตัวช่วยปลอม (Linux) ไว้ทดสอบส่วนเสริม: ทำตามโปรโตคอลเดียวกับ OpenInPhotoshop.exe แต่ "เปิด Photoshop" = จดลงไฟล์
import fs from 'node:fs'; import path from 'node:path';
const OUT = process.env.OIP_FAKE_DIR || '/tmp/oipfake';
fs.mkdirSync(OUT + '/tmp', { recursive: true });
const log = (o) => fs.appendFileSync(OUT + '/log.jsonl', JSON.stringify(o) + '\n');
let buf = Buffer.alloc(0);
const drags = {};
function send(m) { const b = Buffer.from(JSON.stringify(m)); const l = Buffer.alloc(4); l.writeUInt32LE(b.length); process.stdout.write(Buffer.concat([l, b])); }
function place(tid, name) {
  const dir = OUT + '/saved'; fs.mkdirSync(dir, { recursive: true });
  let p = path.join(dir, name); let i = 2; while (fs.existsSync(p)) p = path.join(dir, name.replace(/(\.\w+)$/, ` (${i++})$1`));
  fs.renameSync(path.join(OUT, 'tmp', tid), p); return p;
}
function deliver(st) {
  if (!st.dropped || !st.ready || st.done) return;
  st.done = true;
  const p = place(st.tid, st.name);
  log({ cmd: 'DROPPED', path: p });
  send({ event: 'dropped', token: st.token, path: p });
}
function handle(m) {
  log({ cmd: m.cmd, keys: Object.keys(m).filter((k) => k !== 'data') });
  const r = { id: m.id, ok: true };
  switch (m.cmd) {
    case 'hello': Object.assign(r, { version: process.env.OIP_FAKE_VER || JSON.parse(fs.readFileSync(new URL('../ext/manifest.json', import.meta.url))).version, ps: { found: true, name: 'Adobe Photoshop 2027 (fake)', path: 'C:\\fake\\Photoshop.exe' }, defaultFolder: OUT + '/saved', folder: OUT + '/saved' }); break;
    case 'chunk': fs[m.seq === 0 ? 'writeFileSync' : 'appendFileSync'](path.join(OUT, 'tmp', m.tid), Buffer.from(m.data, 'base64')); break;
    case 'saveOpen': { const p = place(m.tid, m.name); log({ cmd: 'OPENED', path: p }); r.path = p; r.how = 'sent'; break; }
    case 'dragStart': drags[m.token] = { token: m.token }; break;
    case 'dragFile': { const st = drags[m.token]; if (st) { st.tid = m.tid; st.name = m.name; st.ready = true; deliver(st); } break; }
    case 'dragFail': break;
    case 'dragEnd': { const st = drags[m.token]; const ps = process.env.OIP_FAKE_PS_UNDER !== '0' && m.dropEffect === 'none'; r.photoshop = !!(st && ps); if (st && ps) { st.dropped = true; if (!st.ready) send({ event: 'dropWait', token: m.token }); deliver(st); } break; }
    case 'exists': r.exists = Object.fromEntries((m.paths || []).map((p) => [p, fs.existsSync(p)])); break;
    case 'reveal': case 'open': case 'openFolder': log({ cmd: m.cmd.toUpperCase(), path: m.path }); break;
    case 'pickFolder': r.path = OUT + '/picked'; break;
    default: r.ok = false; r.error = 'unknown';
  }
  send(r);
}
process.stdin.on('data', (d) => {
  buf = Buffer.concat([buf, d]);
  while (buf.length >= 4) { const n = buf.readUInt32LE(0); if (buf.length < 4 + n) break; const m = JSON.parse(buf.subarray(4, 4 + n)); buf = buf.subarray(4 + n); handle(m); }
});
process.stdin.on('end', () => process.exit(0));
