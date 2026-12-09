// Open in Photoshop — ส่วนที่อยู่ในหน้าเว็บ: หาตัวรูปใต้เมาส์ + จับตอนเริ่มลาก + ป้ายบอกสถานะ
(function () {
  'use strict';
  if (window.__oipLoaded) return;
  window.__oipLoaded = true;
  const R = globalThis.OIPRules;
  let lastCtx = null;      // จุดที่คลิกขวาล่าสุด
  let dragOn = true;       // ตั้งค่า "ลากไปปล่อยใน Photoshop"
  let dragToken = null;
  let lastDown = null;     // จุดที่กดเมาส์ล่าสุด (จุดเริ่มลาก)

  try {
    chrome.storage.local.get({ drag: true }, (s) => { dragOn = s.drag !== false; });
    chrome.storage.onChanged.addListener((c) => { if (c.drag) dragOn = c.drag.newValue !== false; });
  } catch (e) {}

  // ---------- หารูปใต้จุด ----------
  function bgUrl(el) {
    try {
      const b = getComputedStyle(el).backgroundImage;
      const m = b && b.match(/url\(["']?(.*?)["']?\)/);
      return m ? R.abs(m[1], location.href) : null;
    } catch (e) { return null; }
  }

  function area(el) { const r = el.getBoundingClientRect(); return r.width * r.height; }

  function imageAt(x, y, target) {
    const seen = [];
    const add = (el) => { if (el && !seen.includes(el)) seen.push(el); };
    if (target) {
      if (target.tagName === 'IMG') add(target);
      else if (target.querySelectorAll) {
        // ลิงก์/กรอบที่ห่อรูปไว้ (เช่น Pinterest, ตาราง Instagram)
        const inner = target.querySelectorAll('img');
        if (inner.length === 1) add(inner[0]);
      }
    }
    let stack = [];
    try { stack = document.elementsFromPoint(x, y); } catch (e) {}
    for (const el of stack) {
      if (el.tagName === 'IMG') add(el);
      else if (el.tagName === 'VIDEO' && el.poster) add(el);
      else if (el.tagName === 'CANVAS') continue;
    }
    // รูปที่ใส่เป็นพื้นหลัง (บางเว็บ)
    if (!seen.length) for (const el of stack.slice(0, 6)) if (bgUrl(el) && area(el) > 2500) { add(el); break; }
    // เลือกรูปที่ใหญ่บนจอที่สุด (ตัดไอคอนเล็กๆ ออก)
    const imgs = seen.filter((el) => area(el) >= 400 || el === target);
    imgs.sort((a, b) => area(b) - area(a));
    return imgs[0] || seen[0] || null;
  }

  // สร้างรายการ URL ใหญ่สุด → เล็กสุด ของรูปหนึ่งรูป
  function candidatesFor(el, hint) {
    const base = location.href, list = [];
    const push = (u, why) => { const a = u && R.abs(u, base); if (a && !/^javascript:/i.test(a)) list.push({ url: a, why }); };
    if (el) {
      // ลิงก์ที่ห่อรูปและชี้ไปไฟล์รูปโดยตรง = มักเป็นตัวเต็ม
      const a = el.closest && el.closest('a[href]');
      if (a) {
        const iu = R.imgurlFromLink(a.href);
        if (iu) push(iu, 'link');
        else if (/\.(jpe?g|png|gif|webp|avif|bmp|tiff?)(\?|#|$)/i.test(a.pathname || '')) push(a.href, 'link');
      }
      for (const k of ['data-full', 'data-fullsrc', 'data-full-src', 'data-original', 'data-hires', 'data-large', 'data-large-file', 'data-zoom', 'data-zoom-image', 'data-old-hires', 'data-orig-file', 'data-src-large']) {
        const v = el.getAttribute && el.getAttribute(k);
        if (v && !/^\s*\{/.test(v)) push(v, 'attr');
      }
      // Amazon: data-a-dynamic-image = {"url":[w,h],...}
      const dyn = el.getAttribute && el.getAttribute('data-a-dynamic-image');
      if (dyn) { try { const o = JSON.parse(dyn); Object.keys(o).sort((x, y) => o[y][0] - o[x][0]).forEach((u) => push(u, 'attr')); } catch (e) {} }
      if (el.tagName === 'IMG') {
        const sets = [];
        const pic = el.parentElement && el.parentElement.tagName === 'PICTURE' ? el.parentElement : null;
        if (pic) for (const s of pic.querySelectorAll('source[srcset]')) sets.push(...R.parseSrcset(s.getAttribute('srcset'), base));
        sets.push(...R.parseSrcset(el.getAttribute('srcset') || el.getAttribute('data-srcset'), base));
        sets.sort((x, y) => y.w - x.w);
        for (const s of sets) push(s.url, 'srcset');
        push(el.currentSrc, 'shown');
        push(el.getAttribute('data-src') || el.getAttribute('data-lazy-src'), 'attr');
        push(el.src, 'shown');
      } else if (el.tagName === 'VIDEO') {
        push(el.poster, 'poster');
      } else {
        push(bgUrl(el), 'background');
      }
    }
    if (hint) push(hint, 'menu');
    const full = R.expand(list);
    const shown = el && el.tagName === 'IMG' ? { w: el.naturalWidth || 0, h: el.naturalHeight || 0 } : null;
    const gthumb = full.length && full.every((c) => R.isGoogleThumb(c.url) || /^data:/.test(c.url));
    return { cands: full, shown, googleThumb: !!gthumb };
  }

  // blob: / data: อ่านได้จากในหน้าเว็บเท่านั้น
  async function inlineData(url) {
    const r = await fetch(url);
    const b = await r.blob();
    return await new Promise((ok, no) => { const fr = new FileReader(); fr.onload = () => ok(fr.result); fr.onerror = no; fr.readAsDataURL(b); });
  }

  async function collect(srcUrl) {
    let el = null;
    if (lastCtx && Date.now() - lastCtx.t < 60000) el = imageAt(lastCtx.x, lastCtx.y, lastCtx.target);
    const res = candidatesFor(el, srcUrl);
    for (const c of res.cands) if (/^blob:/.test(c.url)) { try { c.data = await inlineData(c.url); } catch (e) {} }
    res.found = !!el || !!srcUrl;
    res.page = location.href;
    return res;
  }

  // จำรูปที่กดเมาส์ไว้ (ตอนเริ่มลาก หน้าเว็บอาจเลื่อนไปแล้ว)
  addEventListener('pointerdown', (e) => {
    if (e.button !== 0 || !dragOn) { lastDown = null; return; }
    let el = null;
    try { el = imageAt(e.clientX, e.clientY, e.target && e.target.nodeType === 1 ? e.target : null); } catch (er) {}
    lastDown = { el, t: Date.now() };
  }, true);

  addEventListener('contextmenu', (e) => {
    lastCtx = { x: e.clientX, y: e.clientY, target: e.target, t: Date.now() };
  }, true);

  // ---------- ลากรูป ----------
  addEventListener('dragstart', (e) => {
    if (!dragOn) return;
    const t = e.target;
    // ลากตัวหนังสือที่เลือกไว้ → ไม่ยุ่ง
    if (t && t.nodeType === 3) return;
    // ตัวที่ถูกลาก = รูปตรงที่กดเมาส์ไว้ตอนแรก
    const el = (lastDown && lastDown.el && lastDown.el.isConnected && Date.now() - lastDown.t < 10000 ? lastDown.el : null) || imageAt(e.clientX, e.clientY, t && t.nodeType === 1 ? t : null);
    if (!el) return;
    const res = candidatesFor(el, null);
    if (!res.cands.length) return;
    dragToken = Math.random().toString(36).slice(2) + Date.now().toString(36);
    const tok = dragToken;
    // blob: ต้องอ่านในหน้า (แบบไม่รอ)
    const blobs = res.cands.filter((c) => /^blob:/.test(c.url));
    Promise.all(blobs.map(async (c) => { try { c.data = await inlineData(c.url); } catch (er) {} })).finally(() => {
      try { chrome.runtime.sendMessage({ type: 'dragStart', token: tok, cands: res.cands, shown: res.shown, googleThumb: res.googleThumb, page: location.href }); } catch (er) {}
    });
  }, true);

  addEventListener('dragend', (e) => {
    if (!dragToken) return;
    const tok = dragToken; dragToken = null;
    let eff = 'none';
    try { eff = e.dataTransfer ? e.dataTransfer.dropEffect : 'none'; } catch (er) {}
    try { chrome.runtime.sendMessage({ type: 'dragEnd', token: tok, dropEffect: eff, sx: e.screenX, sy: e.screenY }); } catch (er) {}
  }, true);

  // ---------- ป้ายสถานะมุมขวาล่าง ----------
  let toastHost = null, toastTimer = null;
  function toast(m) {
    if (window.top !== window) return;
    if (!toastHost) {
      toastHost = document.createElement('div');
      toastHost.style.cssText = 'all:initial;position:fixed;z-index:2147483647;right:16px;bottom:16px;';
      const sh = toastHost.attachShadow({ mode: 'open' });
      sh.innerHTML = `<style>
        .t{font:13px/1.45 "Segoe UI","Leelawadee UI",Tahoma,sans-serif;min-width:260px;max-width:380px;border-radius:12px;padding:12px 14px 12px 12px;
           display:flex;gap:10px;align-items:flex-start;box-shadow:0 8px 28px rgba(0,0,0,.28);border:1px solid var(--bd);background:var(--bg);color:var(--fg)}
        .t.light{--bg:#fff;--fg:#0f172a;--soft:#5b6472;--bd:#e4e8ec;--btn:#eef2f7}
        .t.dark{--bg:#151c25;--fg:#e8edf3;--soft:#a6b0bd;--bd:#2a3442;--btn:#223042}
        .i{width:22px;height:22px;flex:none;border-radius:50%;display:grid;place-items:center;font-size:13px;color:#fff;margin-top:1px}
        .busy .i{background:#1f78e8}.ok .i{background:#0f9f6e}.warn .i{background:#b45309}.err .i{background:#dc2626}
        .busy .i::after{content:"";width:10px;height:10px;border:2px solid #fff;border-right-color:transparent;border-radius:50%;animation:s .8s linear infinite}
        @keyframes s{to{transform:rotate(360deg)}}
        .b{flex:1;min-width:0}.h{font-weight:600}.d{color:var(--soft);font-size:12px;margin-top:2px;word-break:break-word}
        .a{margin-top:8px;display:flex;gap:6px;flex-wrap:wrap}
        button{font:inherit;font-size:12px;border:0;border-radius:7px;padding:4px 10px;background:var(--btn);color:var(--fg);cursor:pointer}
        button:hover{filter:brightness(.95)}
        .x{background:none;padding:0 2px;color:var(--soft);font-size:16px;line-height:1}
      </style><div class="t light"><div class="i"></div><div class="b"><div class="h"></div><div class="d"></div><div class="a"></div></div><button class="x" title="ปิด">×</button></div>`;
      sh.querySelector('.x').onclick = () => { toastHost.remove(); };
      toastHost.addEventListener('mouseenter', () => clearTimeout(toastTimer));
      toastHost.addEventListener('mouseleave', () => arm(4000));
    }
    if (!toastHost.isConnected) (document.body || document.documentElement).appendChild(toastHost);
    const sh = toastHost.shadowRoot, box = sh.querySelector('.t');
    const dark = m.theme === 'dark' || (m.theme !== 'light' && matchMedia('(prefers-color-scheme: dark)').matches);
    box.className = 't ' + (dark ? 'dark ' : 'light ') + (m.state || 'busy');
    sh.querySelector('.i').textContent = m.state === 'ok' ? '✓' : m.state === 'err' ? '!' : m.state === 'warn' ? '!' : '';
    sh.querySelector('.h').textContent = m.title || '';
    sh.querySelector('.d').textContent = m.detail || '';
    sh.querySelector('.x').title = m.closeLabel || 'ปิด';
    const a = sh.querySelector('.a'); a.innerHTML = '';
    for (const act of m.actions || []) {
      const b = document.createElement('button'); b.textContent = act.label;
      b.onclick = () => { try { chrome.runtime.sendMessage({ type: 'action', action: act.id, arg: act.arg }); } catch (e) {} };
      a.appendChild(b);
    }
    a.style.display = (m.actions || []).length ? 'flex' : 'none';
    clearTimeout(toastTimer);
    if (m.state !== 'busy') arm(m.state === 'ok' ? 6000 : 12000);
  }
  function arm(ms) { clearTimeout(toastTimer); toastTimer = setTimeout(() => { if (toastHost) toastHost.remove(); }, ms); }

  chrome.runtime.onMessage.addListener((m, s, reply) => {
    if (m.type === 'collect') { collect(m.srcUrl).then(reply, (e) => reply({ cands: [], error: String(e) })); return true; }
    if (m.type === 'toast') { toast(m); reply(true); }
    if (m.type === 'ping') reply('pong');
  });
})();
