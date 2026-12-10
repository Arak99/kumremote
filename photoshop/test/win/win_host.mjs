// ทดสอบตัวช่วยจริง (OpenInPhotoshop.exe) บน Windows: โปรโตคอล + เปิดใน Photoshop + "ลากไฟล์จริงลงจุดเดิม"
import { spawn, execFileSync } from 'node:child_process';
import fs from 'node:fs'; import path from 'node:path'; import crypto from 'node:crypto';
const EXE = process.argv[2], MOUSE = process.argv[3], FIX = process.argv[4];
const PSLOG = 'C:\\fakeps\\log.txt';
let pass = 0, fail = 0; const ok = (c, m) => { console.log((c ? 'PASS ' : 'FAIL ') + m); c ? pass++ : fail++; };
const md5 = (b) => crypto.createHash('md5').update(b).digest('hex');
const pslog = () => fs.existsSync(PSLOG) ? fs.readFileSync(PSLOG, 'utf8') : '';
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
async function waitFor(fn, ms = 10000) { const t = Date.now(); while (Date.now() - t < ms) { const v = fn(); if (v) return v; await sleep(150); } return null; }

const h = spawn(EXE, ['chrome-extension://mckehnjkokfamgikmfnpcahnofolfcip/'], { stdio: ['pipe', 'pipe', 'inherit'] });
let buf = Buffer.alloc(0); const waiters = new Map(); const events = [];
h.stdout.on('data', (d) => {
  buf = Buffer.concat([buf, d]);
  while (buf.length >= 4) { const n = buf.readUInt32LE(0); if (buf.length < 4 + n) break; const m = JSON.parse(buf.subarray(4, 4 + n).toString('utf8')); buf = buf.subarray(4 + n);
    if (m.id && waiters.has(m.id)) { waiters.get(m.id)(m); waiters.delete(m.id); } else events.push(m); }
});
let seq = 0;
function call(cmd, args = {}, ms = 20000) { return new Promise((res) => { const id = ++seq; const tm = setTimeout(() => { waiters.delete(id); console.log('TIMEOUT ' + cmd); res({ ok: false, error: 'timeout' }); }, ms); waiters.set(id, (m) => { clearTimeout(tm); res(m); }); const b = Buffer.from(JSON.stringify({ id, cmd, ...args })); const l = Buffer.alloc(4); l.writeUInt32LE(b.length); h.stdin.write(Buffer.concat([l, b])); }); }
async function sendFile(file) { const tid = 'f' + Date.now(); const b = fs.readFileSync(file); const CH = 3 * 1024 * 1024; for (let i = 0, s = 0; i < b.length; i += CH, s++) await call('chunk', { tid, seq: s, data: b.subarray(i, i + CH).toString('base64') }); return tid; }

const hello = await call('hello', { ext: '2.1' });
ok(hello.ok && hello.version === '2.1', 'hello → version ' + hello.version);
ok(hello.ps && hello.ps.found && /Photoshop\.exe$/i.test(hello.ps.path), 'finds Photoshop: ' + JSON.stringify(hello.ps));
console.log('default folder: ' + hello.defaultFolder);

// คลิกขวา › เปิดใน Photoshop
let tid = await sendFile(path.join(FIX, 'big.jpg'));
let r = await call('saveOpen', { tid, name: 'web_120000_big.jpg', byDate: true });
ok(r.ok && fs.existsSync(r.path) && md5(fs.readFileSync(r.path)) === md5(fs.readFileSync(path.join(FIX, 'big.jpg'))), 'saveOpen saved original bytes: ' + r.path + ' how=' + r.how);
ok(/รูปต้นฉบับจากเว็บ\\\d{4}-\d\d-\d\d\\web_120000_big\.jpg$/.test(r.path || ''), 'saved in Downloads\\รูปต้นฉบับจากเว็บ\\date\\');
ok(await waitFor(() => pslog().includes('ARG:' + r.path)), 'Photoshop got the file path as argument');
tid = await sendFile(path.join(FIX, 'big.jpg'));
const r2 = await call('saveOpen', { tid, name: 'web_120000_big.jpg', byDate: true });
ok(r2.ok && / \(2\)\.jpg$/.test(r2.path), 'same name → numbered copy: ' + r2.path);
const miss = await call('open', { path: 'C:\\nope\\x.jpg' });
ok(!miss.ok && miss.error === 'missing', 'open missing file → error missing');
const bad = await call('open', { path: 'C:\\Windows\\notepad.exe' });
ok(!bad.ok, 'open non-image refused');
const ex = await call('exists', { paths: [r.path, 'C:\\nope\\x.jpg'] });
ok(ex.exists[r.path] === true && ex.exists['C:\\nope\\x.jpg'] === false, 'exists');

// เมาส์อยู่บน Photoshop ปลอมไหม
execFileSync(MOUSE, ['move', '830', '340']);
let u = await call('underCursor');
ok(u.photoshop === true, 'cursor over fake Photoshop → underCursor true (' + u.proc + ')');
execFileSync(MOUSE, ['move', '200', '700']);
u = await call('underCursor');
ok(u.photoshop === false, 'cursor elsewhere → false (' + u.proc + ')');

// หัวใจ: ปล่อยแล้ว "ลากไฟล์จริงลงจุดเดิม" (ปุ่มเมาส์ปล่อยแล้ว) → Photoshop ปลอมต้องได้ CF_HDROP
// ของจริง: ตอนเริ่มลาก หน้าต่างที่ใช้งานอยู่คือ Chrome (ต้นทาง) — ในเทสต์นี้ไม่มี Chrome จึงให้หน้าต่างอื่น (เทอร์มินัล) เป็นต้นทางแทน
// ไม่ใช่ Photoshop ปลอม (ไม่งั้นตัวช่วยจะคิดว่าปล่อยกลับลงต้นทาง)
{
  const { spawn } = await import('node:child_process');
  spawn('C:\\fakenotes\\Notes.exe', ['--text'], { detached: true, stdio: 'ignore' }).unref();
  await new Promise((r) => setTimeout(r, 2500));
  try { execFileSync(MOUSE, ['place', 'Fake Notes', '20', '20', '300', '250']); } catch (e) { console.log('place notes failed'); }
  execFileSync(MOUSE, ['click', '170', '150']);   // หน้าต่างที่ใช้งาน = Notes (แทน Chrome) ไม่บัง Photoshop ปลอม
}
execFileSync(MOUSE, ['move', '830', '340']);
const before = pslog().length;
await call('dragStart', { token: 't1' });
tid = await sendFile(path.join(FIX, 'big2.jpg'));
await call('dragFile', { token: 't1', tid, name: 'web_120001_big2.jpg', byDate: true });
const e1 = await call('dragEnd', { token: 't1', dropEffect: 'none' });
ok(e1.photoshop === true, 'dragEnd over Photoshop → photoshop true');
let ev = await waitFor(() => events.find((x) => x.event === 'dropped' && x.token === 't1'));
ok(ev && fs.existsSync(ev.path), 'dropped event: ' + JSON.stringify(ev));
let got = await waitFor(() => { const m = pslog().slice(before).match(/HDROP:(.+?) at/); return m && m[1]; });
ok(got && ev && got === ev.path && md5(fs.readFileSync(got)) === md5(fs.readFileSync(path.join(FIX, 'big2.jpg'))), 'INSTANT FILE DROP works: fake Photoshop received real file ' + got);

// ปล่อยก่อนไฟล์มาถึง → รอ แล้วส่งเมื่อไฟล์มา
execFileSync(MOUSE, ['click', '170', '150']);   // หลังส่งไฟล์ Photoshop ถูกยกขึ้นมา → ให้ Notes เป็นต้นทางอีกครั้ง
execFileSync(MOUSE, ['move', '830', '340']);
const b2 = pslog().length;
await call('dragStart', { token: 't2' });
const e2 = await call('dragEnd', { token: 't2', dropEffect: 'none' });
ok(e2.photoshop === true && await waitFor(() => events.find((x) => x.event === 'dropWait' && x.token === 't2'), 3000), 'drop before file ready → dropWait');
execFileSync(MOUSE, ['move', '300', '700']); // ผู้ใช้ขยับเมาส์ไปแล้ว
tid = await sendFile(path.join(FIX, 'mid.jpg'));
await call('dragFile', { token: 't2', tid, name: 'web_120002_mid.jpg', byDate: true });
got = await waitFor(() => { const m = pslog().slice(b2).match(/HDROP:(.+?) at/); return m && m[1]; });
ok(got && /mid\.jpg$/.test(got), 'late file still dropped at the original point: ' + got);

// ปล่อยที่อื่น → ไม่ส่ง และลบไฟล์ชั่วคราว
execFileSync(MOUSE, ['move', '200', '700']);
await call('dragStart', { token: 't3', scope: 'ps' });
tid = await sendFile(path.join(FIX, 'mid.jpg'));
await call('dragFile', { token: 't3', tid, name: 'web_120003_mid.jpg', byDate: true });
const e3 = await call('dragEnd', { token: 't3', dropEffect: 'none' });
ok(e3.photoshop === false, 'drop elsewhere → photoshop false');
const tmpLeft = fs.existsSync(path.join(process.env.TEMP, 'OpenInPhotoshop', tid + '.part'));
ok(!tmpLeft, 'temp file removed when not dropped on Photoshop');
// อัปเดตปุ่มเดียว: ตัวช่วยโหลดตัวติดตั้งแล้วติดตั้งทับเงียบๆ
if (process.argv[5]) {
  const up = await call('update', { url: process.argv[5], version: '2.1' }, 150000);
  ok(up.ok && up.exit === 0, 'update from URL → installer exit 0: ' + JSON.stringify(up));
  const bad = await call('update', { url: 'https://evil.example.com/x.exe', version: '9' });
  ok(!bad.ok, 'update refuses other websites');
}
try { execFileSync(MOUSE, ['close', 'Fake Notes']); } catch (e) {}
console.log('--- fake Photoshop log ---\n' + pslog());
console.log(`\n${pass} pass, ${fail} fail`);
h.stdin.end();
process.exit(fail ? 1 : 0);
