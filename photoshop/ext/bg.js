// Open in Photoshop — ตัวหลักของส่วนเสริม (เบื้องหลัง)
import { t, CHANGELOG } from './i18n.js';
import './rules.js';

const VERSION = chrome.runtime.getManifest().version;
const HOST = 'com.araklab.openinphotoshop';
const SITE = 'https://arak99.github.io/kumremote/photoshop/';
const UPDATE_URL = SITE + 'version.json';
const DEF = { lang: '', theme: 'auto', drag: true, scope: 'all', byDate: true, folder: '' };
const MAX_BYTES = 300 * 1024 * 1024;

// ---------- ตั้งค่า ----------
async function settings() {
  const s = await chrome.storage.local.get(DEF);
  if (!s.lang) s.lang = (chrome.i18n.getUILanguage() || '').toLowerCase().startsWith('th') ? 'th' : 'en';
  return s;
}
const L = async (key, vars) => t((await settings()).lang, key, vars);

// ---------- เมนูคลิกขวา ----------
async function makeMenu() {
  const s = await settings();
  await chrome.contextMenus.removeAll();
  chrome.contextMenus.create({ id: 'oip-open', title: t(s.lang, 'menu'), contexts: ['image', 'link', 'page', 'frame', 'video'] });
}
chrome.runtime.onInstalled.addListener(async () => {
  await makeMenu();
  injectAll();
  chrome.alarms.create('oip-update', { periodInMinutes: 360, delayInMinutes: 1 });
  warm();
});
chrome.runtime.onStartup.addListener(() => { makeMenu(); warm(); });
chrome.storage.onChanged.addListener((c) => { if (c.lang) makeMenu(); });

// ใส่ตัวจับในแท็บที่เปิดอยู่แล้ว (ไม่ต้องรีโหลดหน้าเว็บ)
async function injectAll() {
  const tabs = await chrome.tabs.query({});
  for (const tab of tabs) {
    if (!/^https?:|^file:/.test(tab.url || '')) continue;
    chrome.scripting.executeScript({ target: { tabId: tab.id, allFrames: true }, files: ['rules.js', 'content.js'] }).catch(() => {});
  }
}

// ---------- ตัวช่วยบนคอม (native messaging) ----------
const H = { port: null, seq: 0, pend: new Map(), info: null, lastErr: '' };
function connect() {
  if (H.port) return H.port;
  const p = chrome.runtime.connectNative(HOST);
  H.port = p;
  p.onMessage.addListener(onHostMsg);
  p.onDisconnect.addListener(() => {
    H.lastErr = (chrome.runtime.lastError && chrome.runtime.lastError.message) || 'exited';
    for (const x of H.pend.values()) x.rej(new Error(H.lastErr));
    H.pend.clear();
    if (H.port === p) H.port = null;
    H.info = null;
  });
  return p;
}
function call(cmd, args = {}, ms = 30000) {
  return new Promise((res, rej) => {
    let p;
    try { p = connect(); } catch (e) { return rej(e); }
    const id = ++H.seq;
    const tm = setTimeout(() => { H.pend.delete(id); rej(new Error('timeout')); }, ms);
    H.pend.set(id, { res: (m) => { clearTimeout(tm); res(m); }, rej: (e) => { clearTimeout(tm); rej(e); } });
    try { p.postMessage(Object.assign({ id, cmd }, args)); } catch (e) { H.pend.delete(id); clearTimeout(tm); rej(e); }
  });
}
function hostErrKind(e) {
  const m = String((e && e.message) || e);
  if (/not found|forbidden|Specified native messaging host/i.test(m)) return 'noHost';
  return 'hostErr';
}
async function hello() {
  try {
    const s = await settings();
    const r = await call('hello', { ext: VERSION, folder: s.folder, byDate: s.byDate, lang: s.lang }, 8000);
    H.info = r; return r;
  } catch (e) { H.info = null; return { ok: false, error: hostErrKind(e), message: String(e.message || e) }; }
}
function warm() { hello().catch(() => {}); }

// ---------- โหลดรูปใหญ่สุด ----------
function kindOf(u8) {
  const b = (i) => u8[i];
  const s = (a, n) => String.fromCharCode(...u8.subarray(a, a + n));
  if (u8.length < 12) return null;
  if (b(0) === 0xff && b(1) === 0xd8 && b(2) === 0xff) return 'jpg';
  if (b(0) === 0x89 && s(1, 3) === 'PNG') return 'png';
  if (s(0, 4) === 'GIF8') return 'gif';
  if (s(0, 4) === 'RIFF' && s(8, 4) === 'WEBP') return 'webp';
  if (s(4, 4) === 'ftyp') {
    const brand = s(8, 4);
    if (/avi[fs]/.test(brand)) return 'avif';
    if (/hei[cx]|hevc|mif1|msf1/.test(brand)) return 'heic';
  }
  if (b(0) === 0x42 && b(1) === 0x4d) return 'bmp';
  if ((s(0, 4) === 'II*\0') || (s(0, 4) === 'MM\0*')) return 'tiff';
  if (s(0, 4) === '8BPS') return 'psd';
  if (b(0) === 0 && b(1) === 0 && b(2) === 1 && b(3) === 0) return 'ico';
  const head = s(0, Math.min(400, u8.length)).trim().toLowerCase();
  if (head.startsWith('<svg') || (head.startsWith('<?xml') && head.includes('<svg'))) return 'svg';
  return null;
}
const KEEP = { jpg: 'jpg', png: 'png', gif: 'gif', bmp: 'bmp', tiff: 'tif', psd: 'psd' };
const CONVERT = { webp: 'WebP', avif: 'AVIF', ico: 'ICO' };

let refRule = 0;
async function fetchBytes(url, signal, referer) {
  if (/^data:/.test(url)) { const r = await fetch(url); return new Uint8Array(await r.arrayBuffer()); }
  let ruleId = 0;
  if (referer) {
    try {
      ruleId = 9000 + (++refRule % 500);
      const host = new URL(url).hostname;
      await chrome.declarativeNetRequest.updateSessionRules({ removeRuleIds: [ruleId], addRules: [{ id: ruleId, priority: 1,
        action: { type: 'modifyHeaders', requestHeaders: [{ header: 'referer', operation: 'set', value: referer }] },
        condition: { requestDomains: [host], tabIds: [chrome.tabs.TAB_ID_NONE], resourceTypes: ['xmlhttprequest', 'other'] } }] });
    } catch (e) { ruleId = 0; }
  }
  try {
    const r = await fetch(url, { credentials: 'include', signal, cache: 'force-cache' });
    if (!r.ok) { const e = new Error('HTTP ' + r.status); e.status = r.status; throw e; }
    const len = +r.headers.get('content-length') || 0;
    if (len > MAX_BYTES) throw new Error('too big');
    return new Uint8Array(await r.arrayBuffer());
  } finally {
    if (ruleId) chrome.declarativeNetRequest.updateSessionRules({ removeRuleIds: [ruleId] }).catch(() => {});
  }
}

async function dims(blob) {
  try {
    const bm = await createImageBitmap(blob, { colorSpaceConversion: 'none', premultiplyAlpha: 'none' });
    const d = { w: bm.width, h: bm.height, bm };
    return d;
  } catch (e) { return { w: 0, h: 0, bm: null }; }
}

async function toPng(bm) {
  const c = new OffscreenCanvas(bm.width, bm.height);
  c.getContext('2d').drawImage(bm, 0, 0);
  const b = await c.convertToBlob({ type: 'image/png' });
  return new Uint8Array(await b.arrayBuffer());
}

async function thumbOf(bm) {
  try {
    const k = Math.min(1, 96 / Math.max(bm.width, bm.height));
    const c = new OffscreenCanvas(Math.max(1, Math.round(bm.width * k)), Math.max(1, Math.round(bm.height * k)));
    c.getContext('2d').drawImage(bm, 0, 0, c.width, c.height);
    const b = await c.convertToBlob({ type: 'image/jpeg', quality: 0.75 });
    return 'data:image/jpeg;base64,' + b64(new Uint8Array(await b.arrayBuffer()));
  } catch (e) { return ''; }
}

// ลองทีละ URL (ใหญ่สุดก่อน) → ได้ไฟล์แรกที่เป็นรูปจริง
async function fetchBest(cands, page, signal, onProgress) {
  let lastErr = '', lastKind = null;
  for (const c of cands) {
    if (signal && signal.aborted) throw new Error('aborted');
    let u8 = null;
    try {
      if (c.data) u8 = await fetchBytes(c.data, signal);
      else if (/^blob:/.test(c.url)) continue;
      else {
        try { u8 = await fetchBytes(c.url, signal); }
        catch (e) { if (e.status === 403 || e.status === 401) u8 = await fetchBytes(c.url, signal, page); else throw e; }
      }
    } catch (e) { if (signal && signal.aborted) throw e; lastErr = String(e.message || e); continue; }
    const k = kindOf(u8);
    if (!k) { lastErr = 'not an image'; continue; }
    if (k === 'svg' || k === 'heic') { lastKind = k; continue; }
    if (onProgress) onProgress(u8.length);
    return { u8, kind: k, url: c.url, why: c.why };
  }
  const e = new Error(lastErr || 'no image');
  e.kind = lastKind;
  throw e;
}

// เตรียมไฟล์ให้ Photoshop: JPG/PNG/… ใช้ต้นฉบับ · WebP/AVIF → PNG
async function prepare(got) {
  const blob = new Blob([got.u8]);
  const d = await dims(blob);
  let bytes = got.u8, ext = KEEP[got.kind], converted = null;
  if (!ext) {
    if (!d.bm) throw Object.assign(new Error('decode'), { kind: got.kind });
    bytes = await toPng(d.bm); ext = 'png'; converted = CONVERT[got.kind] || got.kind.toUpperCase();
  }
  const thumb = d.bm ? await thumbOf(d.bm) : '';
  if (d.bm) d.bm.close();
  return { bytes, ext, converted, w: d.w, h: d.h, thumb, url: got.url, kind: got.kind };
}

function siteOf(page, url) {
  try {
    const h = new URL(page || url).hostname.replace(/^www\.|^m\./, '');
    if (/^[\d.]+$|^\[|^localhost$/.test(h)) return 'web';
    const parts = h.split('.');
    const known = ['instagram', 'facebook', 'pinterest', 'google', 'twitter', 'x', 'threads', 'tiktok', 'shopee', 'lazada', 'behance', 'deviantart', 'artstation', 'reddit'];
    for (const k of known) if (parts.includes(k)) return k;
    return (parts.length > 2 && parts[parts.length - 2].length <= 3 ? parts[parts.length - 3] : parts[parts.length - 2]) || 'web';
  } catch (e) { return 'web'; }
}
function fileName(prep, page) {
  const d = new Date(), p = (n) => String(n).padStart(2, '0');
  let base = '';
  try { base = decodeURIComponent(new URL(prep.url).pathname.split('/').pop() || ''); } catch (e) {}
  base = base.replace(/\.[a-z0-9]{2,5}$/i, '').replace(/[^\w\-฀-๿]+/g, '_').replace(/^_+|_+$/g, '').slice(0, 40);
  if (!base || /^(image|img|file|media|download|\d{1,3})$/i.test(base)) base = 'img';
  return `${siteOf(page, prep.url)}_${p(d.getHours())}${p(d.getMinutes())}${p(d.getSeconds())}_${base}.${prep.ext}`;
}
function b64(u8) {
  let s = '';
  for (let i = 0; i < u8.length; i += 0x8000) s += String.fromCharCode.apply(null, u8.subarray(i, i + 0x8000));
  return btoa(s);
}
function human(n) { return n >= 1048576 ? (n / 1048576).toFixed(1) + ' MB' : Math.max(1, Math.round(n / 1024)) + ' KB'; }

// ส่งไฟล์ให้ตัวช่วยเป็นท่อนๆ (ท่อนละ 3 MB)
async function sendFile(bytes) {
  const tid = 'f' + Date.now().toString(36) + Math.random().toString(36).slice(2, 7);
  const CH = 3 * 1024 * 1024;
  for (let i = 0, n = 0; i < bytes.length || n === 0; i += CH, n++) {
    await call('chunk', { tid, seq: n, data: b64(bytes.subarray(i, i + CH)) }, 30000);
    if (i + CH >= bytes.length) break;
  }
  return tid;
}

// ---------- ป้ายในหน้าเว็บ ----------
async function toast(tabId, m) {
  if (tabId == null || tabId < 0) return;
  const s = await settings();
  m.theme = s.theme; m.closeLabel = t(s.lang, 'close');
  chrome.tabs.sendMessage(tabId, Object.assign({ type: 'toast' }, m), { frameId: 0 }).catch(() => {});
}
function detailOf(lang, prep) {
  const parts = [];
  if (prep.w) parts.push(`${prep.w}×${prep.h}`);
  parts.push(prep.ext.toUpperCase());
  parts.push(human(prep.bytes.length));
  let d = parts.join(' · ');
  d += ' — ' + (prep.converted ? t(lang, 't_converted', { from: prep.converted }) : t(lang, 't_original'));
  return d;
}

// ---------- รายการรูปล่าสุด ----------
async function addRecent(item) {
  const { recent = [] } = await chrome.storage.local.get('recent');
  recent.unshift(item);
  await chrome.storage.local.set({ recent: recent.slice(0, 12) });
}

// ---------- คลิกขวา › เปิดใน Photoshop ----------
async function openFromMenu(info, tab) {
  const s = await settings(), lang = s.lang, tabId = tab ? tab.id : -1;
  toast(tabId, { state: 'busy', title: t(lang, 't_finding') });
  let col = null;
  try { col = await chrome.tabs.sendMessage(tabId, { type: 'collect', srcUrl: info.srcUrl || null }, { frameId: info.frameId || 0 }); } catch (e) {}
  let cands = (col && col.cands) || [];
  if (!cands.length && info.srcUrl) cands = globalThis.OIPRules.expand([{ url: info.srcUrl, why: 'menu' }]);
  if (!cands.length) return toast(tabId, { state: 'warn', title: t(lang, 't_noImage'), detail: t(lang, 't_noImageD') });
  let prep;
  try {
    const got = await fetchBest(cands, info.pageUrl || (tab && tab.url), null, (n) => toast(tabId, { state: 'busy', title: t(lang, 't_loading', { size: human(n) }) }));
    prep = await prepare(got);
  } catch (e) {
    if (e.kind) return toast(tabId, { state: 'err', title: t(lang, 't_unsupported', { type: e.kind.toUpperCase() }), detail: t(lang, 't_unsupportedD', { type: e.kind.toUpperCase() }) });
    return toast(tabId, { state: 'err', title: t(lang, 't_fetchFail'), detail: t(lang, 't_fetchFailD', { why: String(e.message || e) }) });
  }
  const name = fileName(prep, info.pageUrl || (tab && tab.url));
  const detail = detailOf(lang, prep) + (col && col.googleThumb ? '\n' + t(lang, 't_gthumbD') : '');
  let r;
  try {
    const tid = await sendFile(prep.bytes);
    r = await call('saveOpen', { tid, name, folder: s.folder, byDate: s.byDate }, 60000);
  } catch (e) {
    if (hostErrKind(e) === 'noHost') return saveWithoutHost(tabId, lang, prep, name);
    return toast(tabId, { state: 'err', title: t(lang, 't_hostErr'), detail: String(e.message || e) });
  }
  if (!r.ok && r.error === 'noPhotoshop') {
    await addRecent(recentItem(prep, r.path, 'menu', info.pageUrl));
    return toast(tabId, { state: 'warn', title: t(lang, 't_noPs'), detail: t(lang, 't_noPsD', { path: r.path }), actions: [{ id: 'show', arg: r.path, label: t(lang, 'a_show') }] });
  }
  if (!r.ok) return toast(tabId, { state: 'err', title: t(lang, 't_hostErr'), detail: r.message || r.error });
  await addRecent(recentItem(prep, r.path, 'menu', info.pageUrl));
  const title = col && col.googleThumb ? t(lang, 't_gthumb') : r.how === 'starting' ? t(lang, 't_starting') : t(lang, 't_opened');
  toast(tabId, { state: col && col.googleThumb ? 'warn' : 'ok', title, detail, actions: [{ id: 'show', arg: r.path, label: t(lang, 'a_show') }] });
}
function recentItem(prep, path, how, page) {
  return { path, w: prep.w, h: prep.h, ext: prep.ext, size: prep.bytes.length, converted: prep.converted, thumb: prep.thumb, how, site: siteOf(page, prep.url), time: Date.now() };
}
async function saveWithoutHost(tabId, lang, prep, name) {
  const d = new Date(), p = (n) => String(n).padStart(2, '0');
  const sub = `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
  const url = 'data:application/octet-stream;base64,' + b64(prep.bytes);
  chrome.downloads.download({ url, filename: `รูปต้นฉบับจากเว็บ/${sub}/${name}`, saveAs: false, conflictAction: 'uniquify' }).catch(() => {});
  toast(tabId, { state: 'warn', title: t(lang, 't_noHost'), detail: t(lang, 't_noHostD'), actions: [{ id: 'setup', label: t(lang, 'a_setup') }] });
}

chrome.contextMenus.onClicked.addListener((info, tab) => { if (info.menuItemId === 'oip-open') openFromMenu(info, tab); });

// ---------- ลากรูปไปปล่อยใน Photoshop ----------
// ตอนเริ่มลาก: บอกตัวช่วยให้วางแผ่นรับรูปบน Photoshop + โหลดรูปใหญ่สุดมารอ
const drags = new Map(); // token → {tabId, abort, prep, ready}
async function onDragStart(m, tabId) {
  const s = await settings();
  if (!s.drag) return;
  const st = { tabId, abort: new AbortController(), page: m.page, googleThumb: m.googleThumb, t: Date.now() };
  drags.set(m.token, st);
  for (const [k, v] of drags) if (Date.now() - v.t > 600000) drags.delete(k);
  call('dragStart', { token: m.token, scope: s.scope }, 8000).catch((e) => { st.hostErr = hostErrKind(e); });
  st.prepPromise = (async () => {
    const got = await fetchBest(m.cands, m.page, st.abort.signal);
    const prep = await prepare(got);
    prep.name = fileName(prep, m.page);
    st.prep = prep;
    return prep;
  })();
  st.prepPromise.catch(() => {});
  try {
    const prep = await st.prepPromise;
    if (st.ended && !st.wanted) return; // ลากไปที่อื่น ไม่ต้องส่ง
    if (st.web) return;                 // ปล่อยลงหน้าเว็บอื่น → ส่งเป็นไฟล์ในหน้าเว็บเอง
    const tid = await sendFile(prep.bytes);
    await call('dragFile', { token: m.token, tid, name: prep.name, folder: s.folder, byDate: s.byDate, url: prep.url }, 30000);
  } catch (e) {
    st.failed = e;
    if (st.abort.signal.aborted) return;
    call('dragFail', { token: m.token }, 5000).catch(() => {});
    if (st.wanted) failToast(st, e);
  }
}
async function failToast(st, e) {
  const lang = (await settings()).lang;
  if (e && e.kind) return toast(st.tabId, { state: 'err', title: t(lang, 't_unsupported', { type: e.kind.toUpperCase() }), detail: t(lang, 't_unsupportedD', { type: e.kind.toUpperCase() }) });
  if (hostErrKind(e) === 'noHost' || st.hostErr === 'noHost') return toast(st.tabId, { state: 'warn', title: t(lang, 't_noHost'), detail: t(lang, 't_noHostD'), actions: [{ id: 'setup', label: t(lang, 'a_setup') }] });
  toast(st.tabId, { state: 'err', title: t(lang, 't_fetchFail'), detail: t(lang, 't_fetchFailD', { why: String((e && e.message) || e) }) });
}
async function onDragEnd(m) {
  const st = drags.get(m.token);
  if (!st) return;
  st.ended = true;
  let r = null;
  if (!st.web) { try { r = await call('dragEnd', { token: m.token, dropEffect: m.dropEffect }, 5000); } catch (e) {} }
  // ตัวช่วยบอกว่าปล่อยในโปรแกรมอื่น → รอผล 'dropped' · ปล่อยในหน้าเว็บอื่น → หน้านั้นจัดการ · ไม่ใช่ทั้งคู่ → ยกเลิกการโหลด
  if (r && r.photoshop) { st.wanted = true; if (st.failed) failToast(st, st.failed); return; }
  setTimeout(() => {
    if (st.wanted || st.web) return;
    st.abort.abort(); drags.delete(m.token);
  }, 400);
}
const MIME = { jpg: 'image/jpeg', png: 'image/png', gif: 'image/gif', bmp: 'image/bmp', tif: 'image/tiff', psd: 'image/vnd.adobe.photoshop' };
async function getDragFile(m) {
  const st = drags.get(m.token);
  if (!st || !st.prepPromise) return { ok: false, message: 'not found' };
  st.web = true; st.wanted = true;
  const prep = await st.prepPromise;
  return { ok: true, name: prep.name, mime: MIME[prep.ext] || 'application/octet-stream', b64: b64(prep.bytes) };
}
async function webDropped(m, tabId) {
  const st = drags.get(m.token);
  const lang = (await settings()).lang;
  if (!st || !st.prep) return;
  if (m.handled === false) {
    toast(tabId, { state: 'warn', title: t(lang, 't_webIgnored'), detail: t(lang, 't_webIgnoredD') });
    drags.delete(m.token);
    return;
  }
  await addRecent(Object.assign(recentItem(st.prep, '', 'drag', st.page), { name: st.prep.name, target: 'web' }));
  toast(tabId, { state: 'ok', title: t(lang, 't_droppedWeb'), detail: detailOf(lang, st.prep) });
  drags.delete(m.token);
}

// เหตุการณ์จากตัวช่วย
async function onHostMsg(m) {
  if (m.id && H.pend.has(m.id)) { const p = H.pend.get(m.id); H.pend.delete(m.id); p.res(m); return; }
  if (!m.event) return;
  const st = m.token ? drags.get(m.token) : null;
  const lang = (await settings()).lang;
  if (m.event === 'dropWait' && st) {
    st.wanted = true;
    if (st.failed) failToast(st, st.failed);
    else toast(st.tabId, { state: 'busy', title: t(lang, 't_waitFile') });
  }
  if (m.event === 'dropped' && st) {
    st.wanted = true;
    const prep = st.prep;
    if (prep) {
      const where = m.where || m.path;
      await addRecent(Object.assign(recentItem(prep, where, 'drag', st.page), { target: m.target || '' }));
      const title = st.googleThumb ? t(lang, 't_gthumb')
        : m.effect === 'open' ? t(lang, 't_opened')
        : m.effect === 'text' ? t(lang, 't_droppedText', { app: m.target || '?' })
        : t(lang, 't_droppedTo', { app: m.target || '?' });
      toast(st.tabId, { state: st.googleThumb || m.effect === 'text' ? 'warn' : 'ok', title, detail: m.effect === 'text' ? t(lang, 't_droppedTextD') : detailOf(lang, prep) + (st.googleThumb ? '\n' + t(lang, 't_gthumbD') : ''), actions: where && m.effect !== 'text' ? [{ id: 'show', arg: where, label: t(lang, 'a_show') }] : [] });
    }
    drags.delete(m.token);
  }
  if (m.event === 'dropRefused' && st) {
    toast(st.tabId, { state: 'warn', title: t(lang, 't_refused', { app: m.target || '?' }), detail: t(lang, 't_refusedD'), actions: m.path ? [{ id: 'show', arg: m.path, label: t(lang, 'a_show') }] : [] });
    drags.delete(m.token);
  }
  if (m.event === 'dropError' && st) {
    toast(st.tabId, { state: 'err', title: t(lang, 't_hostErr'), detail: m.message || '' });
    drags.delete(m.token);
  }
}

// ---------- อัปเดต ----------
function newer(a, b) {
  const x = String(a).split('.').map(Number), y = String(b).split('.').map(Number);
  for (let i = 0; i < Math.max(x.length, y.length); i++) { if ((x[i] || 0) !== (y[i] || 0)) return (x[i] || 0) > (y[i] || 0); }
  return false;
}
async function checkUpdate() {
  const r = await fetch(UPDATE_URL + '?t=' + Date.now(), { cache: 'no-store' });
  const j = await r.json();
  const avail = newer(j.version, VERSION) ? j : null;
  await chrome.storage.local.set({ updateAvail: avail, updateChecked: Date.now() });
  chrome.action.setBadgeText({ text: avail ? 'NEW' : '' });
  if (avail) chrome.action.setBadgeBackgroundColor({ color: '#1f78e8' });
  return avail;
}
chrome.alarms.onAlarm.addListener((a) => { if (a.name === 'oip-update') checkUpdate().catch(() => {}); });
async function doUpdate(info) {
  const j = info || (await checkUpdate()) || null;
  const exe = j ? j.exe : `OpenInPhotoshop_v${VERSION}.exe`;
  const r = await call('update', { url: SITE + exe, version: j ? j.version : VERSION }, 240000);
  if (!r.ok) throw new Error(r.message || r.error || 'failed');
  await chrome.storage.local.set({ updateAvail: null });
  chrome.action.setBadgeText({ text: '' });
  setTimeout(() => chrome.runtime.reload(), 400);
  return r;
}

// ---------- ข้อความจากหน้าเว็บ / หน้าต่างส่วนเสริม ----------
chrome.runtime.onMessage.addListener((m, sender, reply) => {
  const tabId = sender.tab ? sender.tab.id : -1;
  const run = (p) => { p.then((x) => reply(x === undefined ? { ok: true } : x), (e) => reply({ ok: false, error: hostErrKind(e), message: String((e && e.message) || e) })); return true; };
  switch (m.type) {
    case 'dragStart': onDragStart(m, tabId); return false;
    case 'dragEnd': onDragEnd(m); return false;
    case 'claimDrop': { const st = drags.get(m.token); if (st) { st.web = true; st.wanted = true; call('dragFail', { token: m.token }, 3000).catch(() => {}); } return false; }
    case 'getDragFile': return run(getDragFile(m));
    case 'webDropped': webDropped(m, tabId); return false;
    case 'webDropFailed': { const st = drags.get(m.token); if (st) failToast(Object.assign({}, st, { tabId }), st.failed || new Error(m.message)); return false; }
    case 'action':
      if (m.action === 'show') call('reveal', { path: m.arg }).catch(() => {});
      if (m.action === 'setup') chrome.tabs.create({ url: SITE });
      return false;
    case 'status': return run(hello());
    case 'reveal': return run(call('reveal', { path: m.path }));
    case 'openAgain': return run(call('open', { path: m.path }, 20000));
    case 'exists': return run(call('exists', { paths: m.paths }, 8000));
    case 'openFolder': return run((async () => { const s = await settings(); return call('openFolder', { folder: s.folder, byDate: s.byDate }); })());
    case 'pickFolder': return run((async () => {
      const s = await settings();
      const r = await call('pickFolder', { folder: s.folder, lang: s.lang }, 600000);
      if (r.ok && r.path) await chrome.storage.local.set({ folder: r.path });
      return r;
    })());
    case 'checkUpdate': return run(checkUpdate().then((a) => ({ ok: true, avail: a })));
    case 'update': return run(doUpdate(m.info));
    case 'uninstall': return run((async () => {
      try { await call('uninstall', {}, 20000); } catch (e) {}
      chrome.management.uninstallSelf({ showConfirmDialog: false });
    })());
    case 'changelog': reply(CHANGELOG); return false;
  }
  return false;
});

// ให้ชุดทดสอบเรียกได้
globalThis.__oip = { openFromMenu, onDragStart, onDragEnd, hello, call, checkUpdate, fetchBest, prepare, kindOf, fileName, newer, drags };
