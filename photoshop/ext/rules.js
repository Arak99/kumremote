// Open in Photoshop — กติกาหา "รูปใหญ่สุด" ของแต่ละเว็บ (ใช้ทั้งในหน้าเว็บและในชุดทดสอบ)
(function (root) {
  'use strict';

  const IMG_EXT = /\.(jpe?g|png|gif|webp|avif|bmp|tiff?|heic|jfif)(?:[?#]|$)/i;

  function abs(u, base) {
    try { return new URL(u, base).href; } catch (e) { return null; }
  }

  // แตก srcset → [{url, w}] เรียงใหญ่ไปเล็ก (x → คูณ 1000 ไว้เทียบกันได้)
  function parseSrcset(s, base) {
    if (!s) return [];
    const out = [];
    // แยกด้วย "," ที่ตามด้วยช่องว่าง/ตัวบอกขนาด (กัน URL ที่มี , อยู่ข้างใน)
    const parts = s.trim().split(/,\s+(?=\S)/);
    for (const p of parts) {
      const m = p.trim().match(/^(\S+)(?:\s+(\d+(?:\.\d+)?)([wx]))?$/);
      if (!m) continue;
      const url = abs(m[1].replace(/,$/, ''), base);
      if (!url) continue;
      let w = 0;
      if (m[3] === 'w') w = parseFloat(m[2]);
      else if (m[3] === 'x') w = parseFloat(m[2]) * 1000;
      out.push({ url, w });
    }
    out.sort((a, b) => b.w - a.w);
    return out;
  }

  // ทางขยายรูปของแต่ละเว็บ → คืนรายการ URL ที่น่าจะใหญ่กว่า (ใหญ่สุดก่อน) ไม่รวม URL เดิม
  function upgrades(u) {
    let url;
    try { url = new URL(u); } catch (e) { return []; }
    const h = url.hostname, p = url.pathname, out = [];
    const add = (x) => { if (x && x !== u && !out.includes(x)) out.push(x); };

    // Pinterest: /236x/ /474x/ /736x/ → /originals/ (นามสกุลจริงอาจไม่ใช่ .jpg) → สำรอง 1200x / 736x
    if (/(^|\.)pinimg\.com$/.test(h)) {
      const m = p.match(/^\/(\d+x\d*|\d+x|originals)\/(.+?)(\.\w+)$/);
      if (m && m[1] !== 'originals') {
        for (const ext of [m[3], '.png', '.jpg', '.gif', '.webp']) add(`${url.origin}/originals/${m[2]}${ext}`);
        add(`${url.origin}/1200x/${m[2]}${m[3]}`);
        add(`${url.origin}/736x/${m[2]}${m[3]}`);
      }
    }
    // X / Twitter: name=small/medium → orig
    if (h === 'pbs.twimg.com' && p.startsWith('/media/')) {
      const v = new URL(u); v.searchParams.set('name', 'orig'); add(v.href);
      const v2 = new URL(u); v2.searchParams.set('name', '4096x4096'); add(v2.href);
    }
    // Wikimedia: /thumb/a/ab/File.jpg/220px-File.jpg → /a/ab/File.jpg
    if (h === 'upload.wikimedia.org') {
      const m = p.match(/^(.*)\/thumb\/(.+?)\/[^/]+$/);
      if (m) add(`${url.origin}${m[1]}/${m[2]}`);
    }
    // Google (รูปจาก googleusercontent / ggpht): =w400-h300-... หรือ =s220 → =s0 (ขนาดจริง)
    if (/(googleusercontent\.com|ggpht\.com)$/.test(h)) {
      const m = u.match(/^(.*?)=([swh]\d+[^/?#]*)$/);
      if (m) add(`${m[1]}=s0`);
      else if (/\/s\d+(-[a-z0-9-]+)?\//.test(p)) add(u.replace(/\/s\d+(-[a-z0-9-]+)?\//, '/s0/'));
    }
    // Shopee: ..._tn → ตัดออก
    if (/susercontent\.com$/.test(h) && /_tn$/.test(p)) add(u.replace(/_tn(?=$|[?#])/, ''));
    // Lazada / Alibaba: xxx.jpg_200x200q80.jpg_.webp → xxx.jpg
    {
      const m = u.match(/^(.*?\.(?:jpe?g|png))_[^/]*$/i);
      if (m && /(alicdn\.com|lazcdn\.com|slatic\.net)$/.test(h)) add(m[1]);
    }
    // WordPress: name-300x200.jpg → name.jpg
    if (/\/wp-content\/uploads\//.test(p)) {
      const m = u.match(/^(.*)-\d+x\d+(\.\w+)(\?.*)?$/);
      if (m) add(m[1] + m[2]);
      if (url.search && /[?&](w|resize|fit)=/.test(url.search)) add(u.split('?')[0]);
    }
    // Shopify: name_300x.jpg / name_300x300.jpg / ?width=300
    if (/cdn\.shopify\.com$/.test(h) || /\/cdn\/shop\//.test(p)) {
      const m = u.match(/^(.*?)_(?:\d+x\d*|\d*x\d+|pico|icon|thumb|small|compact|medium|large|grande)(?:@\dx)?(\.\w+)(\?.*)?$/);
      if (m) add(m[1] + m[2]);
      if (url.searchParams.has('width')) { const v = new URL(u); v.searchParams.delete('width'); v.searchParams.delete('height'); add(v.href); }
    }
    // Amazon: ._AC_SX300_.jpg → .jpg
    if (/media-amazon\.com$|images-amazon\.com$/.test(h)) {
      const m = u.match(/^(.*\/[^/.]+)\.[^/]*_\.(\w+)$/);
      if (m) add(`${m[1]}.${m[2]}`);
    }
    return out;
  }

  // Google รูปภาพ: รูปย่อของ Google (encrypted-tbn) ไม่ใช่ต้นฉบับ
  function isGoogleThumb(u) {
    return /^https?:\/\/encrypted-tbn\d*\.gstatic\.com\//.test(u || '');
  }

  // ลิงก์แบบ Google ที่ซ่อน URL รูปจริงไว้ใน imgurl=
  function imgurlFromLink(href) {
    try {
      const v = new URL(href);
      const iu = v.searchParams.get('imgurl') || v.searchParams.get('mediaurl') || v.searchParams.get('img_url');
      return iu ? abs(iu) : null;
    } catch (e) { return null; }
  }

  function looksImage(u) {
    if (!u) return false;
    if (/^data:image\//.test(u) || /^blob:/.test(u)) return true;
    try { const v = new URL(u); return IMG_EXT.test(v.pathname) || /pinimg|fbcdn|cdninstagram|twimg|googleusercontent|gstatic|susercontent/.test(v.hostname); } catch (e) { return false; }
  }

  // รวมรายการ: ของแต่ละ URL ใส่ทางขยายก่อน แล้วตามด้วยตัวมันเอง · ไม่ซ้ำ
  function expand(list) {
    const out = [];
    const push = (u, why) => { if (u && !out.some((x) => x.url === u)) out.push({ url: u, why }); };
    for (const it of list) {
      if (!it || !it.url) continue;
      if (!/^(blob:|data:)/.test(it.url)) for (const up of upgrades(it.url)) push(up, 'bigger');
      push(it.url, it.why || 'page');
    }
    return out;
  }

  root.OIPRules = { parseSrcset, upgrades, expand, looksImage, imgurlFromLink, isGoogleThumb, abs };
})(typeof globalThis !== 'undefined' ? globalThis : this);
