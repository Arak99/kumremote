// v2.38: "ตั้งแต่…" = เวลาที่สถานะเปลี่ยนครั้งแรก ไม่เลื่อนตามรายงานซ้ำ
const { chromium } = require('playwright');
let pass = 0, fail = 0; const ok = (c, m) => { console.log((c ? 'PASS ' : 'FAIL ') + m); c ? pass++ : fail++; };
const hhmm = t => { const d = new Date(t); return ('0' + d.getHours()).slice(-2) + ':' + ('0' + d.getMinutes()).slice(-2); };
(async () => {
  const b = await chromium.launch({ executablePath: '/usr/bin/google-chrome', args: ['--no-sandbox'] });
  const run = async (name, bodies, live, fn) => {
    const ctx = await b.newContext({ viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true });
    const now = Date.now(); const hist = bodies.map((x, i) => ({ id: i + 1, ts: now - x[1] * 1000, body: x[0] }));
    await ctx.route(/sabaijai|ntfy\.sh/, r => { const q = r.request();
      return q.url().includes('/sse') ? r.fulfill({ status: 200, headers: { 'content-type': 'text/event-stream' }, body: ': x\n\n' }) : r.fulfill({ status: 200, body: q.url().includes('/sub') ? JSON.stringify({ messages: hist, last: hist.length }) : '' }); });
    const p = await ctx.newPage(); const errs = []; p.on('pageerror', e => errs.push(String(e)));
    await p.goto('http://127.0.0.1:8765/index.html'); await p.waitForTimeout(300);
    await p.fill('#setupIn', 'https://ntfy.sh/sincetest_abc'); await p.click('#setupBtn'); await p.waitForTimeout(1500);
    await fn(p, now);
    ok(!errs.length, name + ': no page errors ' + errs.join(' | '));
    await ctx.close();
  };
  const since = p => p.evaluate(() => document.getElementById('since').textContent);
  await run('repeat off', [['🟢 RUBY_PC เปิดอยู่', 7200], ['⚫ RUBY_PC หลับ/ปิดอยู่', 3600], ['📡 RUBY_PC: ⚫ หลับ/ปิดอยู่', 1800], ['📡 RUBY_PC: ⚫ หลับ/ปิดอยู่', 60]], false, async (p, now) => {
    const s = await since(p); ok(s === 'ตั้งแต่ ' + hhmm(now - 3600 * 1000), 'off reported 3 times → since = first off ' + s + ' (want ' + hhmm(now - 3600 * 1000) + ')');
  });
  await run('repeat on', [['⚫ RUBY_PC หลับ/ปิดอยู่', 5000], ['🟢 RUBY_PC เปิดอยู่', 1200], ['📡 RUBY_PC: 🟢 เปิดอยู่', 600], ['📡 RUBY_PC: 🟢 เปิดอยู่', 30]], false, async (p, now) => {
    const s = await since(p); ok(s === 'ตั้งแต่ ' + hhmm(now - 1200 * 1000), 'on reported 3 times → since = first on ' + s);
  });
  await run('yesterday', [['⚫ RUBY_PC หลับ/ปิดอยู่', 30 * 3600], ['📡 RUBY_PC: ⚫ หลับ/ปิดอยู่', 60]], false, async (p, now) => {
    const s = await since(p); ok(/^ตั้งแต่ (เมื่อวาน|\d+\/\d+) \d\d:\d\d$/.test(s), 'older than today → shows day too: ' + s);
  });
  await b.close();
  console.log(`\n${pass} pass, ${fail} fail`); process.exit(fail ? 1 : 0);
})();
