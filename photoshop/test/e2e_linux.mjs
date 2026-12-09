// ทดสอบส่วนเสริมบน Linux ด้วย Chromium จริง + ตัวช่วยปลอม: คลิกขวา, ลากวาง, ป้าย, หน้าต่างส่วนเสริม
import { chromium } from 'playwright';
import fs from 'node:fs'; import path from 'node:path'; import crypto from 'node:crypto'; import http from 'node:http';
const ROOT = path.resolve(path.dirname(new URL(import.meta.url).pathname), '..');
const EXT = path.join(ROOT, 'ext'), FIX = path.join(ROOT, 'test/fixtures');
const OUT = process.env.OUT || '/tmp/oipshots';
const ID = 'mckehnjkokfamgikmfnpcahnofolfcip';
const FAKE = '/tmp/oipfake';
fs.rmSync(FAKE, { recursive: true, force: true }); fs.mkdirSync(FAKE, { recursive: true }); fs.mkdirSync(OUT, { recursive: true });
const UD = fs.mkdtempSync('/tmp/oipud-');
fs.mkdirSync(UD + '/NativeMessagingHosts', { recursive: true });
fs.writeFileSync(UD + '/NativeMessagingHosts/com.araklab.openinphotoshop.json', JSON.stringify({ name: 'com.araklab.openinphotoshop', description: 'fake', path: path.join(ROOT, 'test/fake_host.mjs'), type: 'stdio', allowed_origins: [`chrome-extension://${ID}/`] }));
let pass = 0, fail = 0; const ok = (c, m) => { console.log((c ? 'PASS ' : 'FAIL ') + m); c ? pass++ : fail++; };
const srv = http.createServer((q, s) => {
  const f = path.join(FIX, decodeURIComponent(q.url.split('?')[0]) === '/' ? 'index.html' : decodeURIComponent(q.url.split('?')[0]));
  if (!fs.existsSync(f) || fs.statSync(f).isDirectory()) { s.writeHead(404); return s.end('no'); }
  const ext = path.extname(f); s.writeHead(200, { 'content-type': { '.html': 'text/html', '.jpg': 'image/jpeg', '.webp': 'image/webp', '.avif': 'image/avif', '.svg': 'image/svg+xml' }[ext] || 'application/octet-stream' });
  fs.createReadStream(f).pipe(s);
}).listen(8931);
const md5 = (b) => crypto.createHash('md5').update(b).digest('hex');
const logs = () => fs.existsSync(FAKE + '/log.jsonl') ? fs.readFileSync(FAKE + '/log.jsonl', 'utf8').trim().split('\n').map((l) => JSON.parse(l)) : [];
async function waitFor(fn, ms = 15000) { const t = Date.now(); while (Date.now() - t < ms) { const v = fn(); if (v) return v; await new Promise((r) => setTimeout(r, 150)); } return null; }

const ctx = await chromium.launchPersistentContext(UD, { channel: 'chromium', headless: true, args: [`--disable-extensions-except=${EXT}`, `--load-extension=${EXT}`], env: { ...process.env, OIP_FAKE_DIR: FAKE }, viewport: { width: 900, height: 1200 } });
let [sw] = ctx.serviceWorkers(); if (!sw) sw = await ctx.waitForEvent('serviceworker');
ok(sw.url().includes(ID), 'extension loaded with fixed id ' + sw.url());
const page = await ctx.newPage();
await page.goto('http://127.0.0.1:8931/');
await page.waitForLoadState('networkidle');

async function menuOn(sel, srcUrl, { useOverlay } = {}) {
  const el = await page.$(sel); const b = await el.boundingBox();
  await page.mouse.click(b.x + b.width / 2, b.y + b.height / 2, { button: 'right' });
  const n = logs().length;
  await sw.evaluate(async ([src]) => {
    const [tab] = await chrome.tabs.query({ url: 'http://127.0.0.1:8931/*' });
    await globalThis.__oip.openFromMenu({ menuItemId: 'oip-open', srcUrl: src, frameId: 0, pageUrl: tab.url }, tab);
  }, [srcUrl]);
  return logs().slice(n);
}
function savedOf(entries, kind = 'OPENED') { const e = entries.find((x) => x.cmd === kind); return e && e.path; }

// 1) srcset → ไฟล์ต้นฉบับตัวใหญ่สุด ไบต์ตรงกัน
let l = await menuOn('#a', 'http://127.0.0.1:8931/small.webp');
let p = savedOf(l);
ok(p && md5(fs.readFileSync(p)) === md5(fs.readFileSync(FIX + '/big.jpg')), 'right-click srcset image → original big.jpg bytes identical: ' + p);
await page.waitForTimeout(300);
await page.screenshot({ path: OUT + '/toast_opened.png', clip: { x: 400, y: 1050, width: 500, height: 150 } });
// 2) webp อย่างเดียว → PNG ขนาดเต็ม
l = await menuOn('#b', 'http://127.0.0.1:8931/only.webp');
p = savedOf(l);
let dim = p && await sw.evaluate(async (b64) => { const r = await fetch('data:image/png;base64,' + b64); const bm = await createImageBitmap(await r.blob()); return [bm.width, bm.height]; }, fs.readFileSync(p).toString('base64'));
ok(p && p.endsWith('.png') && fs.readFileSync(p).subarray(1, 4).toString() === 'PNG' && dim && dim[0] === 1200 && dim[1] === 800, 'webp → lossless PNG 1200x800: ' + p + ' ' + dim);
// 3) รูปที่มีแผ่นบัง (แบบ Instagram) คลิกขวาบนแผ่นบัง → ได้ big2.jpg
l = await menuOn('#cov', null);
p = savedOf(l);
ok(p && md5(fs.readFileSync(p)) === md5(fs.readFileSync(FIX + '/big2.jpg')), 'right-click overlay over image (Instagram-like) → largest srcset big2.jpg: ' + p);
// 4) WordPress -300x200 → ตัวเต็ม
l = await menuOn('#d', 'http://127.0.0.1:8931/wp-content/uploads/photo-300x200.jpg');
p = savedOf(l);
ok(p && md5(fs.readFileSync(p)) === md5(fs.readFileSync(FIX + '/wp-content/uploads/photo.jpg')), 'WordPress thumbnail → full photo.jpg: ' + p);
// 5) SVG → ไม่ส่ง + ป้ายแจ้ง
l = await menuOn('#e', 'http://127.0.0.1:8931/logo.svg');
ok(!savedOf(l), 'SVG not sent to Photoshop');
await page.waitForTimeout(300);
const toastText = await page.evaluate(() => { const h = [...document.querySelectorAll('div')].find((d) => d.shadowRoot); return h ? h.shadowRoot.textContent : ''; });
ok(/SVG/.test(toastText), 'SVG toast shown: ' + toastText.slice(0, 80));
await page.screenshot({ path: OUT + '/toast_svg.png', clip: { x: 400, y: 1050, width: 500, height: 150 } });
// 6) AVIF → PNG
l = await menuOn('#f', 'http://127.0.0.1:8931/pic.avif');
p = savedOf(l);
ok(p && p.endsWith('.png'), 'AVIF → PNG: ' + p);
// 7) ลากรูปแล้วปล่อย "บน Photoshop" (ตัวช่วยปลอมบอกว่าใต้เมาส์คือ Photoshop)
let n = logs().length;
await page.dragAndDrop('#a', '#drop');
let dropped = await waitFor(() => logs().slice(n).find((x) => x.cmd === 'DROPPED'));
ok(dropped && md5(fs.readFileSync(dropped.path)) === md5(fs.readFileSync(FIX + '/big.jpg')), 'drag image → dropped original big.jpg: ' + (dropped && dropped.path));
const seq = logs().slice(n).map((x) => x.cmd).join(',');
ok(/dragStart/.test(seq) && /dragEnd/.test(seq) && /dragFile/.test(seq), 'drag message sequence: ' + seq);
await page.waitForTimeout(400);
await page.screenshot({ path: OUT + '/toast_dropped.png', clip: { x: 400, y: 1050, width: 500, height: 150 } });
// 8) ลากไปที่อื่น (ไม่ใช่ Photoshop) → ไม่เก็บไฟล์
n = logs().length;
const before = fs.readdirSync(FAKE + '/saved').length;
await sw.evaluate(() => chrome.storage.local.set({}));
process.env.OIP_FAKE_PS_UNDER = '0';
// เปลี่ยนตัวช่วยปลอมไม่ได้ระหว่างรัน → ใช้ dropEffect copy แทน (ปล่อยในที่ที่รับ)
await page.evaluate(() => { const d = document.getElementById('drop'); d.addEventListener('dragover', (e) => e.preventDefault()); d.addEventListener('drop', (e) => e.preventDefault()); });
await page.dragAndDrop('#c', '#drop');
await page.waitForTimeout(1500);
ok(!logs().slice(n).some((x) => x.cmd === 'DROPPED') && fs.readdirSync(FAKE + '/saved').length === before, 'drag dropped inside the web page → nothing sent, no file kept');
// 8b) ลากรูปไปปล่อยในช่องอัปโหลดของเว็บอื่น (iframe คนละเว็บ) ที่รับเฉพาะไฟล์ → ต้องได้ไฟล์ต้นฉบับ
{
  // (Playwright ลากเข้ากรอบคนละเว็บไม่ได้ → บน Linux ใช้กรอบเว็บเดียวกันแต่คนละหน้า · กรอบคนละเว็บทดสอบด้วยเมาส์จริงบน Windows)
  await page.evaluate(() => { document.getElementById('up').src = '/upload.html'; });
  await page.waitForTimeout(1200);
  const up = page.frames().find((f) => f.url().includes('upload.html'));
  await page.evaluate(() => window.scrollTo(0, 0));
  await page.waitForTimeout(200);
  const ib = await (await page.$('#up')).boundingBox();
  const ab = await (await page.$('#a')).boundingBox();
  await page.mouse.move(ab.x + ab.width / 2, ab.y + ab.height / 2);
  await page.mouse.down();
  await page.mouse.move(ab.x + ab.width / 2 + 20, ab.y + ab.height / 2 + 10, { steps: 5 });
  await page.mouse.move(ib.x + ib.width / 2, ib.y + ib.height / 2, { steps: 15 });
  await page.mouse.up();
  const got = await waitFor(() => null, 1).then(async () => { for (let i = 0; i < 40; i++) { const g = await up.evaluate(() => window.got); if (g) return g; await new Promise((r) => setTimeout(r, 200)); } return null; });
  ok(got && got.size === fs.statSync(FIX + '/big.jpg').size && got.type === 'image/jpeg', 'drop into another site\'s files-only upload box → original big.jpg as a file: ' + JSON.stringify(got));
}
// 9) ปิดตั้งค่า "ลากไปปล่อย" → ไม่ยุ่งกับการลาก
await sw.evaluate(() => chrome.storage.local.set({ drag: false }));
await page.waitForTimeout(200);
n = logs().length;
await page.dragAndDrop('#b', '#drop');
await page.waitForTimeout(800);
ok(!logs().slice(n).some((x) => x.cmd === 'dragStart'), 'drag setting off → no dragStart sent');
await sw.evaluate(() => chrome.storage.local.set({ drag: true }));
// 10) หน้าต่างส่วนเสริม: ภาพ ไทย/อังกฤษ สว่าง/มืด
const pop = await ctx.newPage();
await pop.setViewportSize({ width: 390, height: 900 });
for (const [lang, theme] of [['th', 'light'], ['en', 'light'], ['th', 'dark'], ['en', 'dark']]) {
  await sw.evaluate(([a, b]) => chrome.storage.local.set({ lang: a, theme: b }), [lang, theme]);
  await pop.goto(`chrome-extension://${ID}/popup.html`);
  await pop.waitForTimeout(900);
  await pop.screenshot({ path: `${OUT}/popup_${lang}_${theme}.png`, fullPage: true });
}
const txt = await pop.textContent('#stH');
ok(/Ready|พร้อม/.test(txt), 'popup status ready: ' + txt);
const rows = await pop.$$('#recent .it');
ok(rows.length >= 5, 'popup recent rows: ' + rows.length);
// สลับภาษาแล้วยังอยู่ที่เดิม (เลื่อนลงก่อน)
await pop.setViewportSize({ width: 390, height: 500 });
await pop.evaluate(() => window.scrollTo(0, 250));
const y0 = await pop.evaluate(() => scrollY);
await pop.evaluate(() => document.querySelector('#sLang button[data-v=th]').click());
await pop.waitForTimeout(200);
const [y1, maxY] = await pop.evaluate(() => [scrollY, document.documentElement.scrollHeight - innerHeight]);
ok(y0 > 0 && y1 === Math.min(y0, maxY), `switch language keeps scroll position ${y0} → ${y1} (max ${maxY})`);
console.log(`\n${pass} pass, ${fail} fail`);
await ctx.close(); srv.close();
process.exit(fail ? 1 : 0);
