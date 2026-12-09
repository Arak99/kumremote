// ทดสอบของจริงบน Windows: Chromium + ส่วนเสริม + ตัวช่วยที่ติดตั้งแล้ว + เมาส์จริงลากรูปไปปล่อยบน Photoshop ปลอม
import { chromium } from 'playwright';
import { execFileSync } from 'node:child_process';
import fs from 'node:fs'; import path from 'node:path'; import crypto from 'node:crypto'; import http from 'node:http';
const [EXT, MOUSE, FIX, OUT] = process.argv.slice(2);
const ID = 'mckehnjkokfamgikmfnpcahnofolfcip';
const PSLOG = 'C:\\fakeps\\log.txt';
let pass = 0, fail = 0; const ok = (c, m) => { console.log((c ? 'PASS ' : 'FAIL ') + m); c ? pass++ : fail++; };
const md5 = (b) => crypto.createHash('md5').update(b).digest('hex');
const pslog = () => fs.existsSync(PSLOG) ? fs.readFileSync(PSLOG, 'utf8') : '';
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
async function waitFor(fn, ms = 15000) { const t = Date.now(); while (Date.now() - t < ms) { const v = fn(); if (v) return v; await sleep(200); } return null; }
const srv = http.createServer((q, s) => { const u = decodeURIComponent(q.url.split('?')[0]); const f = path.join(FIX, u === '/' ? 'index.html' : u); if (!fs.existsSync(f) || fs.statSync(f).isDirectory()) { s.writeHead(404); return s.end(); } fs.createReadStream(f).pipe(s); }).listen(8933);

const ctx = await chromium.launchPersistentContext(path.join(process.env.TEMP, 'oip-ud'), { headless: false, env: { ...process.env, OIP_CLEAN_MS: '1500' }, args: [`--disable-extensions-except=${EXT}`, `--load-extension=${EXT}`, '--window-position=0,0', '--window-size=620,740'], viewport: null });
let [sw] = ctx.serviceWorkers(); if (!sw) sw = await ctx.waitForEvent('serviceworker');
ok(sw.url().includes(ID), 'extension loaded: ' + sw.url());
const page = ctx.pages()[0] || await ctx.newPage();
await page.goto('http://127.0.0.1:8933/');
await page.waitForLoadState('networkidle');
await sleep(1500);
const st = await sw.evaluate(() => globalThis.__oip.hello());
ok(st.ok && st.ps && st.ps.found, 'extension talks to installed helper: ' + JSON.stringify(st).slice(0, 200));

async function screenPos(sel) {
  return page.evaluate((s) => { const r = document.querySelector(s).getBoundingClientRect(); const bx = window.screenX + (window.outerWidth - window.innerWidth) / 2; const by = window.screenY + (window.outerHeight - window.innerHeight) - (window.outerWidth - window.innerWidth) / 2; return [Math.round(bx + r.left + r.width / 2), Math.round(by + r.top + r.height / 2)]; }, sel);
}
async function dragTo(sel, shot) {
  await page.bringToFront();
  const [x, y] = await screenPos(sel);
  console.log(`drag ${sel} from ${x},${y} → 830,340`);
  execFileSync(MOUSE, ['drag', String(x), String(y), '830', '340', shot]);
}

// ก) ปิดส่วนเสริมไว้ (ลากแบบเดิมของ Chrome) → Photoshop ปลอมต้องปฏิเสธเหมือนที่ Arak เจอ
await sw.evaluate(() => chrome.storage.local.set({ drag: false }));
await sleep(300);
let b0 = pslog().length;
await dragTo('#a', path.join(OUT, 'drag_without_ext.png'));
await sleep(1500);
const plain = pslog().slice(b0);
ok(/ENTER-REJECT/.test(plain) && !/HDROP/.test(plain), 'baseline: Chrome\'s own drag is rejected (virtual file) — ' + (plain.match(/ENTER-REJECT (.*)/) || [, ''])[1].slice(0, 160));

// ข) เปิดส่วนเสริม → ลาก #a (srcset ตัวเล็กบนจอ ตัวใหญ่ 2400px) ไปปล่อย → ต้องได้ไฟล์จริง big.jpg
await sw.evaluate(() => chrome.storage.local.set({ drag: true }));
await page.reload(); await page.waitForLoadState('networkidle'); await sleep(800);
b0 = pslog().length;
await dragTo('#a', path.join(OUT, 'drag_with_ext_over_ps.png'));
let got = await waitFor(() => { const m = pslog().slice(b0).match(/HDROP:(.+?) at/); return m && m[1]; });
ok(got && md5(fs.readFileSync(got)) === md5(fs.readFileSync(path.join(FIX, 'big.jpg'))), 'REAL DRAG: Chrome → fake Photoshop got the original big.jpg as a real file: ' + got);
await sleep(800);
execFileSync(MOUSE, ['shot', path.join(OUT, 'after_drop.png')]);
await page.screenshot({ path: path.join(OUT, 'page_after_drop.png') });

// ค) ลาก webp → ได้ PNG
b0 = pslog().length;
await dragTo('#b', path.join(OUT, 'drag_webp.png'));
got = await waitFor(() => { const m = pslog().slice(b0).match(/HDROP:(.+?) at/); return m && m[1]; });
ok(got && /\.png$/.test(got), 'REAL DRAG webp → PNG file: ' + got);

// ง) ลากภายในหน้าเว็บ (ไม่ไป Photoshop) ยังทำงานปกติ และไม่ส่งอะไร
await page.evaluate(() => { for (const id of ['drop2']) { const d = document.getElementById(id); window.__got = ''; d.addEventListener('dragover', (e) => e.preventDefault()); d.addEventListener('drop', (e) => { e.preventDefault(); window.__got = e.dataTransfer.getData('text/uri-list') || 'x'; }); } });
b0 = pslog().length;
let [dx, dy] = await screenPos('#drop2');
let [ax, ay] = await screenPos('#a');
execFileSync(MOUSE, ['drag', String(ax), String(ay), String(dx), String(dy), path.join(OUT, 'drag_in_page.png')]);
await sleep(1500);
ok(!!(await page.evaluate(() => window.__got)) && !/HDROP/.test(pslog().slice(b0)), 'drag inside the page still works and sends nothing to Photoshop');

// จ) Photoshop อยู่ "ใต้" Chrome (บังกันบางส่วน): ลากในหน้าเว็บตรงที่ Photoshop อยู่ข้างใต้ → ต้องลงหน้าเว็บ ไม่ใช่ Photoshop
console.log(execFileSync(MOUSE, ['under', '420', '80']).toString()); await sleep(600);
execFileSync(MOUSE, ['shot', path.join(OUT, 'ps_under_chrome.png')]);
await page.evaluate(() => { window.__got = ''; });
b0 = pslog().length;
execFileSync(MOUSE, ['drag', String(ax), String(ay), String(dx), String(dy), path.join(OUT, 'drag_in_page_ps_below.png')]);
await sleep(1500);
ok(!!(await page.evaluate(() => window.__got)) && !/HDROP/.test(pslog().slice(b0)), 'Photoshop under Chrome: dropping on the page still goes to the page');
// ฉ) ส่วนของ Photoshop ที่โผล่พ้น Chrome → ปล่อยตรงนั้นได้ไฟล์
b0 = pslog().length;
execFileSync(MOUSE, ['drag', String(ax), String(ay), '720', '400', path.join(OUT, 'drag_to_visible_part.png')]);
got = await waitFor(() => { const m = pslog().slice(b0).match(/HDROP:(.+?) at/); return m && m[1]; });
ok(!!got, 'Photoshop partly covered: dropping on its visible part works: ' + got);
execFileSync(MOUSE, ['movewin', '640', '80']);

// ---------- v2.0: ลากไปที่อื่นนอกจาก Photoshop ----------
const BIG = md5(fs.readFileSync(path.join(FIX, 'big.jpg')));
const DT = 'C:\\droptest';
fs.mkdirSync(DT, { recursive: true });
execFileSync(MOUSE, ['movewin', '1500', '80']);              // ย้าย Photoshop ปลอมออกไปพ้นจอ
async function openFolderWin() {
  // explorer.exe ตอบรหัส 1 เสมอแม้เปิดสำเร็จ → ใช้ spawn ไม่เช็กรหัส
  const { spawn: sp } = await import('node:child_process');
  sp('explorer.exe', [DT], { detached: true, stdio: 'ignore' }).unref(); await sleep(3000);
  try { execFileSync(MOUSE, ['place', 'droptest', '640', '80', '380', '520']); } catch (e) { console.log('place explorer failed: ' + e.message); }
  await sleep(800);
}
// ช) ลากไปปล่อยในโฟลเดอร์ (Explorer) → ได้ไฟล์ต้นฉบับในโฟลเดอร์ + ไม่มีสำเนาซ้ำใน Downloads
await openFolderWin();
execFileSync(MOUSE, ['shot', path.join(OUT, 'explorer_before.png')]);
let before = new Set(fs.readdirSync(DT));
await dragTo('#a', path.join(OUT, 'drag_to_folder.png'));
let newFile = await waitFor(() => fs.readdirSync(DT).find((f) => !before.has(f)), 10000);
ok(newFile && md5(fs.readFileSync(path.join(DT, newFile))) === BIG, 'drag to a folder (Explorer) → original big.jpg in the folder: ' + newFile);
await sleep(4000);
const savedDir = path.join(process.env.USERPROFILE, 'Downloads', 'รูปต้นฉบับจากเว็บ');
const dup = newFile && fs.existsSync(savedDir) && fs.readdirSync(savedDir, { recursive: true }).some((f) => String(f).endsWith(newFile));
ok(newFile && !dup, 'no duplicate copy kept in Downloads after dropping into a folder');
execFileSync(MOUSE, ['shot', path.join(OUT, 'after_folder_drop.png')]);
// ซ) "เฉพาะ Photoshop" → ลากไปโฟลเดอร์ = แบบเดิมของ Chrome (ไม่ใช่ไฟล์ตัวใหญ่)
await sw.evaluate(() => chrome.storage.local.set({ scope: 'ps' }));
await sleep(400);
before = new Set(fs.readdirSync(DT));
await dragTo('#a', path.join(OUT, 'drag_to_folder_ps_only.png'));
newFile = await waitFor(() => fs.readdirSync(DT).find((f) => !before.has(f)), 8000);
ok(newFile && md5(fs.readFileSync(path.join(DT, newFile))) !== BIG, 'scope "Photoshop only": folder gets Chrome\'s own file (not ours): ' + newFile);
await sw.evaluate(() => chrome.storage.local.set({ scope: 'all' }));
try { execFileSync(MOUSE, ['close', 'droptest']); } catch (e) {}
await sleep(800);
// ฌ) โปรแกรมที่รับแค่ตัวหนังสือ → ได้ลิงก์รูปตัวใหญ่สุด
const NOTES = 'C:\\fakeps\\notes.txt';
const { spawn } = await import('node:child_process');
spawn('C:\\fakenotes\\Notes.exe', ['--text'], { detached: true, stdio: 'ignore' }).unref();
await sleep(2500);
try { execFileSync(MOUSE, ['place', 'Fake Notes', '640', '80', '380', '520']); } catch (e) {}
const n0 = fs.existsSync(NOTES) ? fs.readFileSync(NOTES, 'utf8').length : 0;
await dragTo('#a', path.join(OUT, 'drag_to_text_app.png'));
const txt = await waitFor(() => { const t = fs.existsSync(NOTES) ? fs.readFileSync(NOTES, 'utf8').slice(n0) : ''; const m = t.match(/TEXT:(\S+)/); return m && m[1]; }, 10000);
ok(txt && /big\.jpg/.test(txt), 'text-only program gets the link to the largest image: ' + txt);
try { execFileSync(MOUSE, ['close', 'Fake Notes']); } catch (e) {}
// ญ) ลากไปช่องอัปโหลดของเว็บอื่น (กรอบคนละเว็บ ที่รับเฉพาะไฟล์ เหมือน GitHub)
await page.bringToFront(); await page.evaluate(() => window.scrollTo(0, 0)); await sleep(500);
const upf = page.frames().find((f) => f.url().includes('upload.html'));
// บันทึกว่าหน้าไหนเห็นอะไร (ไว้หาสาเหตุถ้าไม่ผ่าน)
const spy = () => { window.__ev = []; for (const t of ['dragstart', 'dragenter', 'dragover', 'drop', 'dragend']) addEventListener(t, (e) => { const l = window.__ev; if (t === 'dragover' && l.length && l[l.length - 1].startsWith('dragover')) return; l.push(t + ' types=' + Array.from(e.dataTransfer ? e.dataTransfer.types : []).join(',') + ' prevented=' + e.defaultPrevented + ' trusted=' + e.isTrusted + (t === 'dragend' ? ' effect=' + e.dataTransfer.dropEffect : '')); }, true); };
const tail = (s) => s.split(/\r?\n/).slice(-8).join('\n');
await page.evaluate(spy); if (upf) await upf.evaluate(spy);
const hostLog = path.join(process.env.LOCALAPPDATA, 'OpenInPhotoshop', 'log.txt');
{
  const [ux, uy] = await screenPos('#up');
  const [sx, sy] = await screenPos('#a');
  execFileSync(MOUSE, ['drag', String(sx), String(sy), String(ux), String(uy), path.join(OUT, 'drag_to_upload_box.png')]);
}
const g = await waitFor(() => null, 1).then(async () => { for (let i = 0; i < 40; i++) { const v = upf && await upf.evaluate(() => window.got); if (v) return v; await sleep(250); } return null; });
ok(g && g.size === fs.statSync(path.join(FIX, 'big.jpg')).size, 'drop into another site\'s upload box (files only, cross-origin frame) → original file: ' + JSON.stringify(g));
await page.screenshot({ path: path.join(OUT, 'page_after_upload.png') });
console.log('DBG source page: ' + JSON.stringify(await page.evaluate(() => window.__ev)));
if (upf) console.log('DBG upload frame: ' + JSON.stringify(await upf.evaluate(() => window.__ev)));
console.log('DBG host log:\n' + tail(fs.readFileSync(hostLog, 'utf8')));
// ฎ) ใช้จริงแบบที่พบบ่อย: เว็บอื่น (เช่น GitHub) เปิดอยู่อีกหน้าต่าง Chrome ข้างๆ → ลากไปปล่อยช่องอัปโหลดในหน้าต่างนั้น
{
  const [up2] = await Promise.all([ctx.waitForEvent('page'), page.evaluate(() => { window.open('http://localhost:8933/upload.html', 'up2', 'popup,left=640,top=80,width=380,height=520'); })]);
  await up2.waitForLoadState('load'); await sleep(1200);
  await up2.evaluate(spy);
  await page.bringToFront(); await page.evaluate(spy); await sleep(300);
  const [sx, sy] = await screenPos('#a');
  execFileSync(MOUSE, ['drag', String(sx), String(sy), '830', '340', path.join(OUT, 'drag_to_other_window.png')]);
  let g2 = null; for (let i = 0; i < 40 && !g2; i++) { g2 = await up2.evaluate(() => window.got); if (!g2) await sleep(250); }
  ok(g2 && g2.size === fs.statSync(path.join(FIX, 'big.jpg')).size, 'drop into an upload box in another Chrome window (like GitHub) → original file: ' + JSON.stringify(g2));
  console.log('DBG source page: ' + JSON.stringify(await page.evaluate(() => window.__ev)));
  console.log('DBG other window: ' + JSON.stringify(await up2.evaluate(() => window.__ev)));
  console.log('DBG host log:\n' + tail(fs.readFileSync(hostLog, 'utf8')));
  execFileSync(MOUSE, ['shot', path.join(OUT, 'after_other_window.png')]);
  await up2.close();
}
execFileSync(MOUSE, ['movewin', '640', '80']);

const ss = await sw.evaluate(() => chrome.storage.local.get('recent'));
ok((ss.recent || []).filter((r) => r.how === 'drag').length >= 2, 'recent list has the dragged images');
console.log('--- fake Photoshop log ---\n' + pslog());
console.log(`\n${pass} pass, ${fail} fail`);
await ctx.close(); srv.close();
process.exit(fail ? 1 : 0);
