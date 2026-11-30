// v2.39: ไม่กะพริบธีม · ปิด/แสดงตัวการ์ตูน · เอฟเฟกต์ซากุระเดินต่อเองถ้าหยุด
const { chromium } = require('playwright');
let pass = 0, fail = 0; const ok = (c, m) => { console.log((c ? 'PASS ' : 'FAIL ') + m); c ? pass++ : fail++; };
(async () => {
  const b = await chromium.launch({ executablePath: '/usr/bin/google-chrome', args: ['--no-sandbox'] });
  const mk = async (ls, slowJs) => {
    const ctx = await b.newContext({ viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true });
    await ctx.addInitScript(o => { if (location.pathname.endsWith('index.html')) for (const k in o) localStorage.setItem(k, o[k]); }, Object.assign({ kumremote_topic: 'simpletest_abc' }, ls));
    await ctx.route(/sabaijai|ntfy\.sh/, r => r.request().url().includes('/sse') ? r.fulfill({ status: 200, headers: { 'content-type': 'text/event-stream' }, body: ': x\n\n' }) : r.fulfill({ status: 200, body: JSON.stringify({ messages: [{ id: 1, ts: Date.now() - 60000, body: '🟢 RUBY_PC เปิดอยู่' }], last: 1 }) }));
    if (slowJs) await ctx.route(/characters\.js/, async r => { await new Promise(z => setTimeout(z, 1500)); r.continue(); });
    const p = await ctx.newPage(); const errs = []; p.on('pageerror', e => errs.push(String(e))); return { ctx, p, errs };
  };
  // 1) ธีมถูกตั้งแต่ก่อนสคริปต์หลักโหลด
  for (const th of ['sakura', 'radial', 'cyber']) {
    const { ctx, p } = await mk({ kumremote_theme: th }, true);
    await p.goto('http://127.0.0.1:8765/index.html', { waitUntil: 'commit' });
    await p.waitForFunction(() => document.body, null, { timeout: 3000 }); await p.waitForTimeout(400);
    const early = await p.evaluate(() => ({ th: document.body.getAttribute('data-theme'), main: typeof setTheme }));
    ok(early.th === th && early.main === 'undefined', 'no flash: theme ' + th + ' set before app script ' + JSON.stringify(early));
    await ctx.close();
  }
  // 2) สวิตช์ตัวการ์ตูน
  { const { ctx, p, errs } = await mk({ kumremote_theme: 'sakura' });
    await p.goto('http://127.0.0.1:8765/index.html'); await p.waitForTimeout(1500);
    const vis = () => p.evaluate(() => getComputedStyle(document.getElementById('char')).visibility);
    ok(await vis() === 'visible', 'char visible by default');
    await p.click('#bGear'); await p.waitForTimeout(300); await p.evaluate(() => setTab('char')); await p.waitForTimeout(200);
    ok(await p.getAttribute('#swChar', 'aria-checked') === 'true', 'switch shows on');
    await p.click('#swChar'); await p.waitForTimeout(200);
    ok(await vis() === 'hidden' && await p.getAttribute('#swChar', 'aria-checked') === 'false', 'switch off → char hidden');
    await p.reload(); await p.waitForTimeout(1500); ok(await vis() === 'hidden', 'still hidden after reload');
    for (const th of ['cyber', 'radial']) { await p.evaluate(t => setTheme(t), th); await p.waitForTimeout(200); ok(await vis() === 'hidden', 'hidden in theme ' + th); }
    await p.click('#bGear'); await p.waitForTimeout(300); await p.evaluate(() => setTab('char')); await p.click('#swChar'); await p.waitForTimeout(200);
    ok(await vis() === 'visible', 'switch on → char back');
    ok(!errs.length, 'char: no errors ' + errs.join('|')); await ctx.close(); }
  // 3) เอฟเฟกต์หยุดแล้วเดินต่อเอง
  { const { ctx, p, errs } = await mk({ kumremote_theme: 'sakura' });
    await p.goto('http://127.0.0.1:8765/index.html'); await p.waitForTimeout(1500);
    const snap = () => p.evaluate(() => document.querySelector('canvas.fx').toDataURL().length + ':' + document.querySelector('canvas.fx').toDataURL().slice(-200));
    const a1 = await snap(); await p.waitForTimeout(300); const a2 = await snap(); ok(a1 !== a2, 'fx animating');
    await p.evaluate(() => { window._raf = requestAnimationFrame; window.requestAnimationFrame = () => 0; });   // ทำให้ลูปหลุด
    await p.waitForTimeout(600); await p.evaluate(() => { window.requestAnimationFrame = window._raf; });
    const s1 = await snap(); await p.waitForTimeout(250); const s2 = await snap();
    ok(s1 === s2, 'fx stuck (simulated)');
    await p.waitForTimeout(3200); const r1 = await snap(); await p.waitForTimeout(300); const r2 = await snap();
    ok(r1 !== r2, 'fx resumes by itself');
    // วิ่งซ้อนไหม: นับเฟรมต่อวินาทีเทียบปกติ
    const fps = await p.evaluate(() => new Promise(z => { let n = 0; const c = document.querySelector('canvas.fx'), ctx2 = c.getContext('2d'), o = ctx2.clearRect.bind(ctx2); ctx2.clearRect = function () { n++; return o.apply(null, arguments); }; setTimeout(() => z(n), 1000); }));
    ok(fps > 20 && fps < 75, 'one loop only (frames/s ' + fps + ')');
    ok(!errs.length, 'fx: no errors ' + errs.join('|')); await ctx.close(); }
  // 4) v2.41 พอดีจอ = ล็อก / จอเล็ก = เลื่อนได้ · ตัวการ์ตูนภาพวาด+ภาพรองขึ้นตั้งแต่แรก
  for (const [th, w, h] of [['sakura', 384, 854], ['sakura', 360, 740], ['sakura', 412, 915], ['sakura', 320, 480], ['cyber', 390, 844], ['radial', 390, 844], ['cyber', 320, 480]]) {
    const { ctx, p, errs } = await mk({ kumremote_theme: th }); await p.setViewportSize({ width: w, height: h });
    await p.goto('http://127.0.0.1:8765/index.html'); await p.waitForTimeout(1500);
    const r = await p.evaluate(() => { const fit = document.documentElement.classList.contains('fit'); window.scrollTo(0, 400); document.body.scrollTop = 400;
      const moved = Math.max(scrollY, document.body.scrollTop, document.documentElement.scrollTop); const g = document.getElementById('bOff').getBoundingClientRect();
      return { fit, moved, offBottom: Math.round(g.bottom), ih: innerHeight }; });
    if (r.fit) ok(r.moved === 0 && r.offBottom <= r.ih, th + ' ' + w + 'x' + h + ': fits → locked, buttons visible ' + JSON.stringify(r));
    else ok(r.moved > 0, th + ' ' + w + 'x' + h + ': too tall → scrolls ' + JSON.stringify(r));
    if (th === 'sakura' && w >= 360 && h >= 740) ok(r.fit, th + ' ' + w + 'x' + h + ': normal phone = locked');
    ok(!errs.length, 'fit: no errors ' + errs.join('|')); await ctx.close();
  }
  { const { ctx, p } = await mk({ kumremote_theme: 'sakura' }, true);
    await p.goto('http://127.0.0.1:8765/index.html', { waitUntil: 'commit' }); await p.waitForFunction(() => document.body, null, { timeout: 3000 }); await p.waitForTimeout(400);
    const e = await p.evaluate(() => ({ art: document.body.getAttribute('data-art'), bg: getComputedStyle(document.body).backgroundImage.split('url(').length - 1, main: typeof setTheme }));
    ok(e.art === '1' && e.bg === 2 && e.main === 'undefined', 'early: drawn character + blurred placeholder before scripts ' + JSON.stringify(e));
    await ctx.close(); }
  console.log('----\npassed=' + pass + ' failed=' + fail); await b.close();
})();
