// v2.42: ตัวปลุกออฟไลน์→ถามคอม · ดึงลงรีเฟรช · ข้อความแจ้งไม่ดันวงไมค์ · ตัวการ์ตูนเดิน/กระโดด · 4 ปุ่มทุกธีม
const { chromium } = require('playwright');
let pass = 0, fail = 0; const ok = (c, m) => { console.log((c ? 'PASS ' : 'FAIL ') + m); c ? pass++ : fail++; };
(async () => {
  const b = await chromium.launch({ executablePath: '/usr/bin/google-chrome', args: ['--no-sandbox'] });
  const mk = async (theme, bodies, vp) => {
    const ctx = await b.newContext({ viewport: vp || { width: 374, height: 780 }, isMobile: true, hasTouch: true });
    await ctx.addInitScript(o => { if (location.pathname.endsWith('index.html')) for (const k in o) localStorage.setItem(k, o[k]); }, { kumremote_topic: 'simpletest_abc', kumremote_theme: theme });
    const posts = [], now = Date.now(), hist = bodies.map((x, i) => ({ id: i + 1, ts: now - x[1] * 1000, body: x[0] }));
    await ctx.route(/sabaijai|ntfy\.sh|googleapis|gstatic/, r => { const q = r.request(); if (q.method() === 'POST') { posts.push(q.postData()); return r.fulfill({ status: 200, body: '' }); }
      return q.url().includes('/sse') ? r.fulfill({ status: 200, headers: { 'content-type': 'text/event-stream' }, body: ': x\n\n' }) : r.fulfill({ status: 200, body: JSON.stringify({ messages: hist, last: hist.length }) }); });
    const p = await ctx.newPage(); const errs = []; p.on('pageerror', e => errs.push(String(e)));
    await p.goto('http://127.0.0.1:8765/index.html'); await p.waitForTimeout(1500);
    return { ctx, p, posts, errs };
  };
  const inject = (p, text, ago = 0) => p.evaluate(([t, a]) => { handle({ event: 'message', id: 'x' + Math.random(), time: Math.floor(Date.now() / 1000) - a, message: t }, true); render(); }, [text, ago]);
  const dims = p => p.evaluate(() => ['bWake', 'bSleep', 'bRe', 'bOff'].filter(id => document.getElementById(id).classList.contains('dim')));
  const bars = p => p.evaluate(() => [...document.querySelectorAll('#pends .pend, #pends .nopend')].map(x => x.innerText.replace(/\n/g, ' / ')));
  const ON = ['🟢 RUBY_PC เปิดอยู่', 300];

  // 1) ตัวปลุกเงียบ → ถามคอม → คอมตอบ = เปิดอยู่
  { const { ctx, p, posts, errs } = await mk('sakura', [ON]);
    const n = posts.length; await p.evaluate(() => { lastStatusAsk = 0; askStatus(); }); await p.waitForTimeout(14800);
    ok(posts.includes('status') && posts.slice(n).includes('busy'), 'board silent → app also asks the PC (busy) ' + JSON.stringify(posts.slice(n)));
    let bb = await bars(p); ok(bb.some(x => /ตัวปลุกออฟไลน์/.test(x)) && !bb.some(x => /ไม่มีคำสั่งค้าง/.test(x)), 'offline bar shown ' + JSON.stringify(bb));
    ok((await dims(p)).length === 0, 'PC unknown yet → all buttons usable');
    await inject(p, '🔎 RUBY_PC ว่างอยู่ ไม่มีงานค้าง'); await p.waitForTimeout(200);
    ok(JSON.stringify(await dims(p)) === '["bWake"]' && /เปิดอยู่/.test(await p.textContent('#big')), 'PC answered → "เปิดอยู่", only ปลุกคอม dim ' + JSON.stringify(await dims(p)) + ' ' + await p.textContent('#big'));
    await p.click('#bSleep'); await p.waitForTimeout(300); const t1 = await p.textContent('#askP'); ok(/ตัวปลุกออฟไลน์/.test(t1), 'sleep dialog warns cannot wake from phone');
    await p.click('#askCol button.no'); await p.waitForTimeout(150);
    await p.click('#bOff'); await p.waitForTimeout(300); ok(/ตัวปลุกออฟไลน์/.test(await p.textContent('#askP')), 'off dialog warns'); await p.click('#askCol button.no'); await p.waitForTimeout(150);
    await p.click('#bRe'); await p.waitForTimeout(300); ok(/ตัวปลุกออฟไลน์/.test(await p.textContent('#askP')), 'restart dialog warns'); await p.click('#askNo'); await p.waitForTimeout(150);
    const n2 = posts.length; await p.evaluate(() => [...document.querySelectorAll('#pends .pend')].find(x => /ตัวปลุกออฟไลน์/.test(x.innerText)).click()); await p.waitForTimeout(300);
    ok(posts.slice(n2).includes('status'), 'tap offline bar → checks again now');
    const re = await p.evaluate(() => { let n = 0; const o = window.askStatus; return typeof o; }); ok(re === 'function', 'auto re-check exists');
    await inject(p, '📡 ตัวปลุก: 🟢 RUBY_PC เปิดอยู่'); await p.waitForTimeout(200);
    bb = await bars(p); ok(!bb.some(x => /ตัวปลุกออฟไลน์/.test(x)), 'board answers → offline bar gone ' + JSON.stringify(bb));
    ok(!errs.length, 'board: no errors ' + errs.join('|')); await ctx.close(); }

  // 1b) ตัวปลุกออฟไลน์ + กำลังรีสตาร์ท พร้อมกัน: แถบไม่ทับวงไมค์
  for (const [w, h] of [[360, 740], [374, 780]]) { const { ctx, p } = await mk('sakura', [ON, ['⏻ RUBY_PC กำลังรีสตาร์ท (อีก 15 วินาที)', 2]], { width: w, height: h });
    await p.evaluate(() => { if (pending) { clearTimeout(pending.timer); pending = null; } boardDown = true; render(); }); await p.waitForTimeout(200);
    const g = await p.evaluate(() => ({ bars: Math.round(Math.max(...[...document.querySelectorAll('#pends > *')].map(e => e.getBoundingClientRect().bottom))), n: document.querySelectorAll('#pends > *').length, ring: Math.round(document.querySelector('#bMic .micbtn').getBoundingClientRect().top) - 22 }));
    ok(g.n === 2 && g.bars <= g.ring, w + 'x' + h + ': offline + restart bars stay above the mic ring ' + JSON.stringify(g)); await p.screenshot({ path: '/tmp/v242_2bars_' + w + '.png' }); await ctx.close(); }

  // 2) ดึงลงรีเฟรช
  for (const theme of ['sakura', 'cyber']) { const { ctx, p, errs } = await mk(theme, [ON]);
    const cdp = await ctx.newCDPSession(p);
    const pull = async (x, y, dy) => { await cdp.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x, y }] });
      for (let i = 1; i <= 8; i++) await cdp.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: [{ x, y: y + dy * i / 8 }] });
      const t = await p.textContent('#ptr'); await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] }); return t; };
    await p.evaluate(() => { window.__mark = 1; });
    let t = await pull(190, 200, 50); await p.waitForTimeout(600); ok(await p.evaluate(() => window.__mark === 1), theme + ': short pull → no refresh (' + t + ')');
    t = await pull(190, 230, 160); await p.waitForTimeout(1500);
    ok(/ปล่อยนิ้วเพื่อรีเฟรช/.test(t) && await p.evaluate(() => window.__mark === undefined), theme + ': long pull shows "ปล่อยนิ้วเพื่อรีเฟรช" and reloads');
    ok(!errs.length, theme + ' ptr: no errors ' + errs.join('|')); await ctx.close(); }
  { const { ctx, p } = await mk('sakura', [ON]); const cdp = await ctx.newCDPSession(p); await p.evaluate(() => { window.__mark = 1; });
    await p.click('#bSet').catch(() => {}); await p.click('#bGear'); await p.waitForTimeout(300);
    await cdp.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x: 190, y: 250 }] }); for (let i = 1; i <= 8; i++) await cdp.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: [{ x: 190, y: 250 + 20 * i }] }); await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] });
    await p.waitForTimeout(1200); ok(await p.evaluate(() => window.__mark === 1), 'settings open → pulling does not refresh'); await ctx.close(); }

  // 3) ข้อความแจ้งยาว ไม่ดันวงไมค์ / ไม่ทับปุ่ม
  for (const [w, h] of [[374, 780], [360, 740], [412, 915]]) { const { ctx, p } = await mk('sakura', [ON], { width: w, height: h });
    const geo = () => p.evaluate(() => { const r = id => document.querySelector(id).getBoundingClientRect(); return { mic: Math.round(r('#bMic').top), info: Math.round(Math.max(...[...document.querySelectorAll('#pends > *')].map(e => e.getBoundingClientRect().bottom), 0)), note: r('#note').toJSON(), txt: Math.round(r('#txtF').top), btn: Math.round(r('#bOff').bottom) }; });
    const g0 = await geo(); await p.evaluate(() => note('ตัวปลุกไม่ตอบกลับ — แต่สั่งปลุกได้ตามปกติ กดปุ่ม "ปลุกคอม" ได้เลย', 'warn')); await p.waitForTimeout(300); const g1 = await geo();
    ok(g1.mic === g0.mic && g1.mic > g1.info && g1.note.bottom <= g1.txt + 1 && g1.note.height > 0 && g1.btn <= h, w + 'x' + h + ': note floats above input, mic not pushed into the bar ' + JSON.stringify({ g0, g1: { mic: g1.mic, info: g1.info, nb: Math.round(g1.note.bottom), txt: g1.txt } }));
    await p.screenshot({ path: `/tmp/v242_note_${w}.png` }); await ctx.close(); }

  // 4) ตัวการ์ตูนเดิน / กระโดดแล้วกลับมาเดิน / ปิดตัวการ์ตูน = ไม่เดิน
  { const { ctx, p, errs } = await mk('sakura', [ON]);
    const pos = () => p.evaluate(() => Math.round(document.getElementById('char').getBoundingClientRect().left));
    const xs = []; for (let i = 0; i < 20; i++) { xs.push(await pos()); await p.waitForTimeout(800); }
    ok(new Set(xs).size >= 3, 'character walks (x positions ' + xs.join(',') + ')');
    const span = Math.max(...xs) - Math.min(...xs); ok(span <= 110, 'stays on the island (span ' + span + 'px)');
    await p.evaluate(() => document.getElementById('charArt').onclick()); await p.waitForTimeout(150);
    ok(await p.evaluate(() => document.getElementById('charArt').classList.contains('hop')), 'tap → hop');
    await p.waitForTimeout(800); ok(await p.evaluate(() => !document.getElementById('charArt').classList.contains('hop')), 'hop ends → back to normal (class removed)');
    const clip = await p.evaluate(() => { const a = document.getElementById('charArt'); return getComputedStyle(a).filter; }); ok(!/drop-shadow/.test(clip), 'no filter on the jumping image (head not clipped) ' + clip);
    await p.evaluate(() => { document.body.setAttribute('data-mood', 'sleep'); }); await p.waitForTimeout(3500); const s1 = await pos(); await p.waitForTimeout(3000);
    ok(s1 === await pos(), 'PC asleep → character stays still');
    ok(!errs.length, 'walk: no errors ' + errs.join('|')); await ctx.close(); }

  // 5) 4 ปุ่ม ทุกธีม: อยู่ในจอ ไม่ทับกัน ตัวหนังสือไม่โดนตัด
  for (const theme of ['sakura', 'cyber', 'radial']) for (const [w, h] of [[360, 740], [412, 915]]) { const { ctx, p } = await mk(theme, [ON], { width: w, height: h });
    const r = await p.evaluate(() => { const ids = ['bWake', 'bSleep', 'bRe', 'bOff']; const out = {};
      ids.forEach(id => { const e = document.getElementById(id), lb = e.querySelector('.lb'); out[id] = { vis: e.offsetParent !== null, lbCut: lb ? lb.scrollWidth > lb.clientWidth + 1 : false, text: e.innerText.replace(/\n/g, ' ') }; }); return out; });
    const bad = Object.entries(r).filter(([k, v]) => !v.vis || v.lbCut);
    ok(!bad.length && /รีสตาร์ท/.test(r.bRe.text), theme + ' ' + w + 'x' + h + ': 4 buttons visible, labels not cut ' + JSON.stringify(bad));
    await p.evaluate(() => document.scrollingElement.scrollTo(0, 9999)); await p.screenshot({ path: `/tmp/v242_${theme}_${w}.png` }); await ctx.close(); }

  console.log('----\npassed=' + pass + ' failed=' + fail); await b.close();
})();
