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

const ctx = await chromium.launchPersistentContext(path.join(process.env.TEMP, 'oip-ud'), { headless: false, args: [`--disable-extensions-except=${EXT}`, `--load-extension=${EXT}`, '--window-position=0,0', '--window-size=620,740'], viewport: null });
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

const ss = await sw.evaluate(() => chrome.storage.local.get('recent'));
ok((ss.recent || []).filter((r) => r.how === 'drag').length >= 2, 'recent list has the dragged images');
console.log('--- fake Photoshop log ---\n' + pslog());
console.log(`\n${pass} pass, ${fail} fail`);
await ctx.close(); srv.close();
process.exit(fail ? 1 : 0);
