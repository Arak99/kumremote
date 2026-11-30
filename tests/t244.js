// v2.44: หน้า "คอมร้าน" (จอคอม · ภาพหน้าจอ · เพลง · ทัชแพด) + คำสั่งเสียงเพลง/จอคอม — คอมจำลองตอบ
const { chromium } = require('playwright'); const fs = require('fs');
let pass = 0, fail = 0; const ok = (c, m) => { console.log((c ? 'PASS ' : 'FAIL ') + m); c ? pass++ : fail++; };
const B64 = fs.readFileSync('/tmp/fake_shot.jpg').toString('base64'), half = Math.ceil(B64.length / 2);
(async () => {
  const b = await chromium.launch({ executablePath: '/usr/bin/google-chrome', args: ['--no-sandbox'] });
  const mk = async (theme, bodies, extra = {}) => {
    const ctx = await b.newContext({ viewport: { width: 374, height: 780 }, isMobile: true, hasTouch: true, deviceScaleFactor: 2, userAgent: extra.ua });
    await ctx.addInitScript(o => { if (location.pathname.endsWith('index.html')) for (const k in o) localStorage.setItem(k, o[k]); }, { kumremote_topic: 'simpletest_abc', kumremote_theme: theme });
    const posts = [], nav = [], now = Date.now(), hist = bodies.map((x, i) => ({ id: i + 1, ts: now - x[1] * 1000, body: x[0] }));
    await ctx.route(/youtube\.com/, r => { nav.push(r.request().url()); r.fulfill({ status: 200, body: 'yt' }); });
    await ctx.route(/sabaijai|ntfy\.sh|googleapis|gstatic/, r => { const q = r.request(); if (q.method() === 'POST') { posts.push(q.postData()); return r.fulfill({ status: 200, body: '' }); }
      if (q.url().includes('-shot/sub')) return r.fulfill({ status: 200, body: JSON.stringify({ messages: [{ id: 1, ts: now, body: 'old 0 xxx' }, { id: 2, ts: now, body: 'abc 1 ' + B64.slice(half) }, { id: 3, ts: now, body: 'abc 0 ' + B64.slice(0, half) }], last: 3 }) });
      return q.url().includes('/sse') ? r.fulfill({ status: 200, headers: { 'content-type': 'text/event-stream' }, body: ': x\n\n' }) : r.fulfill({ status: 200, body: JSON.stringify({ messages: hist, last: hist.length }) }); });
    const p = await ctx.newPage(); const errs = []; p.on('pageerror', e => errs.push(String(e)));
    await p.goto('http://127.0.0.1:8765/index.html'); await p.waitForTimeout(1500);
    return { ctx, p, posts, nav, errs };
  };
  const inject = (p, text) => p.evaluate(t => { handle({ event: 'message', id: 'x' + Math.random(), time: Math.floor(Date.now() / 1000), message: t }, true); render(); }, text);
  const tx = (p, s) => p.evaluate(s => document.querySelector(s).textContent, s);
  const ON = ['🟢 RUBY_PC เปิดอยู่', 300], OFF = ['😴 RUBY_PC กำลัง Sleep', 600];
  const overflowX = p => p.evaluate(() => { const e = document.scrollingElement; const sh = document.querySelector('#pcVeil .sheet'); return e.scrollWidth > e.clientWidth + 1 || (sh && sh.scrollWidth > sh.clientWidth + 1); });

  for (const theme of ['cyber', 'radial', 'sakura']) {
    const { ctx, p, posts, nav, errs } = await mk(theme, [ON]);
    const hb = await p.evaluate(() => { const r = document.getElementById('bPc').getBoundingClientRect(); return { w: r.width, x: r.right, vis: !!document.getElementById('bPc').offsetParent }; });
    ok(hb.vis && hb.w >= 40 && hb.x <= 374, theme + ': คอมร้าน button visible in header ' + JSON.stringify(hb));
    let n = posts.length; await p.click('#bPc'); await p.waitForTimeout(300);
    ok(posts.slice(n).includes('pcscreen'), theme + ': opening sheet asks screen state');
    ok(!/สถานะจอ/.test(await tx(p, '#log')), theme + ': the silent ask is not in recent list');
    await inject(p, '🌑 จอคอมดับอยู่ (ดับมา 5 นาที)'); await p.waitForTimeout(150);
    ok(/จอดับอยู่/.test(await tx(p, '#pcScrSt')) && (await tx(p, '#bScr')) === 'เปิดจอคอม', theme + ': screen off → status + button "เปิดจอคอม"');
    ok(/เปิดอยู่ · จอดับ/.test(await tx(p, '#big')), theme + ': main shows "เปิดอยู่ · จอดับ": ' + await tx(p, '#big'));
    if (theme === 'cyber') await p.screenshot({ path: '/home/claude/shots/pc_sheet_' + theme + '.png' });
    ok(!/จอคอม/.test(await tx(p, '#log')), theme + ': screen reports not in recent list');
    n = posts.length; await p.click('#bScr'); await p.waitForTimeout(250);
    ok(posts.slice(n).includes('pcscreen on') && /กำลังเปิดจอ/.test(await tx(p, '#pcScrSt')), theme + ': tap → sends "pcscreen on", shows waiting');
    await inject(p, '🔆 จอคอมเปิดแล้ว'); await p.waitForTimeout(150);
    ok(/จอเปิดอยู่/.test(await tx(p, '#pcScrSt')) && (await tx(p, '#bScr')) === 'ปิดจอคอม', theme + ': screen on → "ปิดจอคอม"');
    // ภาพหน้าจอ
    const box0 = await p.evaluate(() => document.getElementById('shotBox').getBoundingClientRect().height);
    n = posts.length; await p.click('#bShot'); await p.waitForTimeout(200);
    ok(posts.slice(n).includes('pcshot'), theme + ': ดูภาพหน้าจอ sends pcshot');
    await inject(p, '📸 abc 2'); await p.waitForTimeout(900);
    const img = await p.evaluate(() => { const i = document.getElementById('shotImg'); return { w: i.naturalWidth, has: document.getElementById('shotBox').classList.contains('has'), h: document.getElementById('shotBox').getBoundingClientRect().height }; });
    ok(img.w === 960 && img.has, theme + ': screenshot assembled from 2 pieces (in any order) ' + JSON.stringify(img));
    ok(Math.abs(img.h - box0) < 1, theme + ': picture box keeps the same size before/after');
    ok(/\d\d:\d\d · แตะ/.test(await tx(p, '#shotAt')), theme + ': shows picture time');
    // เพลง
    await p.fill('#musIn', 'คิดถึง'); n = posts.length; await p.click('#bMusPc'); await p.waitForTimeout(200);
    ok(posts.slice(n).includes('music play คิดถึง'), theme + ': เล่นที่คอมร้าน sends "music play คิดถึง"');
    await inject(p, '🎵 กำลังเล่น: คิดถึง - Bodyslam (YouTube)'); await p.waitForTimeout(150);
    ok(/กำลังเล่น: คิดถึง/.test(await tx(p, '#musSt')), theme + ': PC music reply shown');
    n = posts.length; await p.click('#mctl button[data-m="next"]'); await p.click('#mctl button[data-m="down"]'); await p.waitForTimeout(250);
    ok(posts.slice(n).join() === 'music next,music down', theme + ': ⏭ 🔉 send next/down ' + posts.slice(n));
    ok(!(await overflowX(p)), theme + ': nothing sticks out sideways');
    await p.evaluate(() => document.querySelector('#pcVeil .sheet').scrollTop = 0);
    await p.screenshot({ path: '/home/claude/shots/pc_sheet2_' + theme + '.png' });
    await p.evaluate(() => document.querySelector('#pcVeil .sheet').scrollTop = 9999); await p.waitForTimeout(100);
    await p.screenshot({ path: '/home/claude/shots/pc_sheet3_' + theme + '.png' });
    await p.click('#shotBox'); await p.waitForTimeout(200);
    ok(await p.evaluate(() => document.getElementById('shotFull').classList.contains('show')), theme + ': tap picture → big view');
    if (theme === 'cyber') await p.screenshot({ path: '/home/claude/shots/shot_full.png' });
    await p.click('#sfClose'); await p.waitForTimeout(100);
    // มือถือ: YouTube
    await p.click('#bMusPhone'); await p.waitForTimeout(600);
    ok(nav.some(u => /youtube\.com\/results\?search_query=%E0%B8%84/.test(u)), theme + ': 📱 opens YouTube search (non-Android = web) ' + nav[0]);
    ok(!errs.length, theme + ': no errors ' + errs.join('|')); await ctx.close();
  }
  // คอมสลีป: ปุ่มคอมจาง ไม่ส่ง · เพลงในมือถือยังได้ · Android → เปิดแอป
  { const { ctx, p, posts, errs } = await mk('sakura', [OFF], { ua: 'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36' });
    let n = posts.length; await p.click('#bPc'); await p.waitForTimeout(300);
    ok(!posts.slice(n).includes('pcscreen'), 'sleeping: does not ask the PC');
    ok(/ปลุกคอมก่อน/.test(await tx(p, '#pcWhy')) && await p.evaluate(() => document.getElementById('pcScrBox').classList.contains('dim')), 'sleeping: reason shown + PC parts dim');
    await p.click('#bScr'); await p.click('#bShot'); await p.fill('#musIn', 'abc'); await p.click('#bMusPc'); await p.waitForTimeout(200);
    ok(posts.length === n, 'sleeping: PC buttons send nothing');
    await p.screenshot({ path: '/home/claude/shots/pc_sleep_sakura.png' });
    const u = await p.evaluate(() => [ytUrl('คิดถึง', false), ytUrl('คิดถึง', true), ytUrl('', false)]);
    ok(/^intent:\/\/www\.youtube\.com\/results\?search_query=.+package=com\.google\.android\.youtube;S\.browser_fallback_url=https/.test(u[0]), 'Android: YouTube app intent with web fallback');
    ok(/^intent:\/\/music\.youtube\.com\/search\?q=.+package=com\.google\.android\.apps\.youtube\.music/.test(u[1]), 'Android: YouTube Music app intent');
    ok(/^intent:\/\/www\.youtube\.com\/#Intent/.test(u[2]), 'no song name → opens YouTube home');
    await p.click('#musApp button[data-a="music"]'); ok(await p.evaluate(() => localStorage.getItem('kumremote_musapp')) === 'music', 'app choice remembered');
    ok(!errs.length, 'sleep: no errors ' + errs.join('|')); await ctx.close(); }
  // เสียง/พิมพ์
  { const { ctx, p, posts, nav, errs } = await mk('cyber', [ON]);
    const say = t => p.evaluate(t => handleHeard(t, KumVoice.parse(t)), t);
    await say('เปิดเพลง คิดถึง'); await p.waitForTimeout(200);
    ok(await p.evaluate(() => !!document.getElementById('mPhone') && !!document.getElementById('mPc')), 'voice "เปิดเพลง คิดถึง" → buttons: in phone / at PC');
    for (const th of ['cyber', 'radial', 'sakura']) {   // ปุ่มเพลงบรรทัดเดียว: ปุ่มหลักอยู่ที่เดิม (เทียบกับข้อความบรรทัดเดียวปกติ)
      await p.evaluate(th => { document.body.setAttribute('data-theme', th); heard('ได้ยินว่า: <b>สวัสดี</b>'); }, th); await p.waitForTimeout(150);
      const y1 = await p.evaluate(() => document.getElementById('bOff').getBoundingClientRect().bottom);
      await say('เปิดเพลง คิดถึงเธอทุกวันเลยนะคนดี'); await p.waitForTimeout(150);
      const y2 = await p.evaluate(() => document.getElementById('bOff').getBoundingClientRect().bottom);
      ok(Math.abs(y2 - y1) <= 4 && y2 <= 780, th + ': music buttons do not push main buttons (' + y1 + ' → ' + y2 + ')');
      await p.screenshot({ path: '/home/claude/shots/voice_music_' + th + '.png' });
    }
    await p.evaluate(() => document.body.setAttribute('data-theme', 'cyber')); await say('เปิดเพลง คิดถึง'); await p.waitForTimeout(150);
    let n = posts.length; await p.click('#mPc'); await p.waitForTimeout(200); ok(posts.slice(n).includes('music play คิดถึง'), '"เล่นที่คอมร้าน" button sends to PC');
    n = posts.length; await say('เปิดเพลง ลาบูบู้ ที่คอม'); await p.waitForTimeout(200); ok(posts.slice(n).includes('music play ลาบูบู้'), 'voice "... ที่คอม" → PC directly');
    n = posts.length; await say('ปิดจอคอม'); await p.waitForTimeout(200); ok(posts.slice(n).includes('pcscreen off'), 'voice ปิดจอคอม → pcscreen off');
    await inject(p, 'pcscreen off'); await inject(p, 'music play ลาบูบู้'); await inject(p, 'pcshot'); await p.waitForTimeout(100);
    const lg = await tx(p, '#log'); ok(/สั่งปิดจอคอม/.test(lg) && /เพลงที่คอม: ลาบูบู้/.test(lg) && !/pcshot|ขอภาพ/.test(lg), 'recent list: "สั่งปิดจอคอม", "เพลงที่คอม: ลาบูบู้", picture request hidden: ' + lg);
    n = posts.length; await say('เพลงต่อไป'); await p.waitForTimeout(200); ok(posts.slice(n).includes('music next'), 'voice เพลงต่อไป → music next');
    n = posts.length; await say('ดูหน้าจอคอม'); await p.waitForTimeout(300); ok(posts.slice(n).includes('pcshot') && await p.evaluate(() => document.getElementById('pcVeil').classList.contains('show')), 'voice ดูหน้าจอคอม → opens sheet + asks picture');
    await p.click('#pcX'); await p.waitForTimeout(100);
    // คอมไม่ตอบ
    await say('ปิดจอคอม'); await p.waitForTimeout(15600);
    ok(/ตัวบนคอมอาจยังไม่ใช่รุ่นใหม่/.test(await tx(p, '#note')), 'PC silent 15s → says honestly the PC side needs update: ' + await tx(p, '#note'));
    // v2.45 ข้อความจริงจากคอม
    await p.click('#bPc'); await p.waitForTimeout(200); await p.click('#bScr'); await p.waitForTimeout(150);
    await inject(p, '🔆 จอคอมติดกลับเอง — จอรุ่นนี้ปลุกตัวเองหลังดับ (แก้ได้ที่เมนูของจอ: ปิด "ค้นหาสัญญาณเอง / Auto Source")'); await p.waitForTimeout(150);
    ok((await tx(p, '#pcScrSt')) === 'มีคนใช้คอมอยู่' && /น่าจะมีคนใช้คอมอยู่/.test(await tx(p, '#note')) && !/Auto Source/.test(await tx(p, '#note')), 'screen bounced back → told honestly: [' + await tx(p, '#pcScrSt') + '] ' + JSON.stringify(await p.evaluate(() => [state, stateSince, pcScr, Date.now()/1000])) + ' ' + await tx(p, '#note'));
    await inject(p, '🔆 จอคอมติดกลับ — มีคนใช้คอมอยู่ จอเลยติด'); await p.waitForTimeout(150);
    ok((await tx(p, '#pcScrSt')) === 'มีคนใช้คอมอยู่' && (await tx(p, '#note')) === 'มีคนใช้คอมอยู่ จอเลยติด', 'v2.46 new KumPad says someone is using the PC: ' + await tx(p, '#note'));
    await p.click('#bShot'); await p.waitForTimeout(150);
    await inject(p, '🖥️⚠ RUBY_PC ทำคำสั่งนี้ไม่ได้: ยังไม่มีใครล็อกอินคอม — ล็อกอินที่ร้านก่อน'); await p.waitForTimeout(150);
    ok(/ล็อกอินที่ร้านก่อน/.test(await tx(p, '#note')) && (await tx(p, '#shotAt')) === 'ทำไม่ได้' && !(await p.evaluate(() => document.getElementById('shotBox').classList.contains('busy'))), 'PC cannot do it → stop waiting + reason: ' + await tx(p, '#note'));
    await inject(p, '🌑 จอคอมดับอยู่'); await p.evaluate(() => { state = 'off'; render(); }); await p.waitForTimeout(100);
    ok(await p.evaluate(() => state) === 'off', 'screen report does not mark the PC as on');
    ok(!errs.length, 'voice: no errors ' + errs.join('|')); await ctx.close(); }
  await b.close(); console.log(`\n${pass} passed, ${fail} failed`); process.exit(fail ? 1 : 0);
})();
