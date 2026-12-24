// SameFace v1.1 — หน้าจอ
import { TEXT, VERSION, HISTORY } from './text_v1.1.js';
import * as C from './core_v1.1.js';
import { CACHE } from './models_v1.1.js';
const $ = (id) => document.getElementById(id), root = document.documentElement, qs = new URLSearchParams(location.search), DEV = /^(localhost|127\.0\.0\.1)$/.test(location.hostname);
const mobile = matchMedia('(pointer:coarse)').matches;
let store = {}; try { store = JSON.parse(localStorage.getItem('sameface') || '{}'); } catch { /* */ }
const keepSet = (o) => { Object.assign(store, o); try { localStorage.setItem('sameface', JSON.stringify(store)); } catch { /* */ } };
let T = TEXT[root.lang] || TEXT.th;

// ---------- สถานะ ----------
const S = { mode: 'empty', src: null, name: '', res: null, t: C.DEFAULT_T, mix: 0, view: -1, pos: 50, scr: true, usedScr: true, saved: true, gpu: null, msg: ['s_empty'], prog: 0, cached: false, size: 4, exp: null, grown: null };
const DONE = () => S.mode === 'done' || S.mode === 'grow';   // grow = กำลังขยายก่อนบันทึก
const STEPS = ['find', 'clean', 'sharp', 'face'], W8 = { find: 0.2, clean: 0.2, sharp: 0.25, face: 0.35 };
let steps = {}, worker = null, feathers = {};
const resetSteps = () => { steps = Object.fromEntries(STEPS.map((k) => [k, { state: 'wait', frac: 0 }])); S.prog = 0; };
resetSteps();
const say = (k, ...a) => { S.msg = [k, ...a]; paintStatus(); };
const tr = (k, a) => { const v = T[k]; return typeof v === 'function' ? v(...a) : v; };
const set = (el, s) => { if (el.textContent !== s) el.textContent = s; };

// ---------- วาดข้อความ/ปุ่ม (แก้เฉพาะที่เปลี่ยน ไม่สร้างหน้าใหม่) ----------
for (const k of STEPS) { const li = document.createElement('li'); li.innerHTML = '<span class="dot"></span><b></b><small></small>'; li.id = 'st_' + k; $('steps').append(li); }
function paintStatus() { const e = $('status'); set(e, tr(S.msg[0], S.msg.slice(1))); e.classList.toggle('bad', S.msg[0].startsWith('e_')); }
const MB = (n) => Math.round(n / 1e6);
function paintSteps() {
  for (const k of STEPS) {
    const li = $('st_' + k), s = steps[k]; let t = T.wait;
    if (s.state === 'load') t = T.load(MB(s.got), Math.max(1, MB(s.total))); else if (s.state === 'prep') t = T.prep; else if (s.state === 'run') t = T.run(Math.round(s.frac * 100));
    else if (s.state === 'done') t = k === 'find' ? T.d_find(s.spots) : k === 'clean' ? T.d_clean : k === 'sharp' ? T.d_sharp(s.ow, s.oh) : T.d_face(s.n, s.clean);
    else if (s.state === 'skip') t = s.why === 'off' ? T.k_off : T['k_none_' + k];
    li.className = s.state === 'done' || s.state === 'skip' ? 'ok' : s.state === 'wait' ? '' : 'on'; set(li.children[1], T[k]); set(li.children[2], t);
  }
}
function paintButtons() {
  const m = S.mode, mb = $('mainBtn');
  const work = m === 'busy' || m === 'grow'; mb.disabled = m === 'empty' || work; mb.classList.toggle('busy', work);
  set($('mainTxt'), m === 'busy' ? T.busy(Math.round(S.prog * 100)) : m === 'grow' ? (S.job === 'glass' ? T.glassing(Math.round(S.prog * 100)) : T.growing(Math.round(S.prog * 100), T['z' + S.size])) : m === 'done' ? T.save : T.main);
  $('fill').style.transform = `scaleX(${work ? S.prog : 0})`;
  set($('b1'), T.change); $('b1').disabled = m === 'empty' || work;
  set($('b2'), m === 'busy' ? T.stop : m === 'grow' ? (S.job === 'glass' ? T.stop : T.stopGrow) : m === 'done' ? T.copy : T.rotate); $('b2').disabled = m === 'empty';
  const has = m === 'done' && S.res.faces.length > 0;
  $('tR').disabled = !has; $('mR').disabled = m !== 'done'; $('resetBtn').disabled = m !== 'done';
  $('scr').disabled = work; $('againBtn').disabled = !(m === 'done' && S.scr !== S.usedScr);
  for (const b of $('variants').children) b.disabled = !has;
  set($('labB'), DONE() ? T.before : ''); set($('labA'), DONE() ? T.after : ''); paintSize();
}
// ---------- ขนาดตอนบันทึก ----------
const SIZES = [0, 2, 4], sizeBtn = {};
for (const z of SIZES) { const b = document.createElement('button'); b.type = 'button'; b.className = 'sz'; b.setAttribute('role', 'radio'); b.append(document.createElement('span'), document.createElement('small')); b.onclick = () => { S.size = z; paintSize(); }; $('size').append(b); sizeBtn[z] = b; }
function target(z) { const r = S.res; if (!r) return null; const long = Math.max(r.ow, r.oh), want = z === 0 ? Math.min(Math.max(S.src.width, S.src.height), Math.max(long, mobile ? 4096 : 6000)) : z * 1024, k = want / long; return [Math.round(r.ow * k), Math.round(r.oh * k), k]; }
function paintSize() { for (const z of SIZES) { const b = sizeBtn[z], t = target(z); set(b.firstChild, T['z' + z]); set(b.lastChild, t ? `${t[0]} × ${t[1]}` : ''); b.disabled = S.mode !== 'done'; b.setAttribute('aria-checked', String(S.size === z)); } }
const curT = () => (S.view >= 0 && S.res ? S.res.faces[S.view].t : S.t);
function setT(v) { if (S.view >= 0) S.res.faces[S.view].t = v; else { S.t = v; S.res?.faces.forEach((f) => { f.t = v; }); } }
function paintAdj() {
  const t = curT(); set($('tLab'), S.view >= 0 ? T.faceOne(S.view + 1) : T.faceAll); set(document.querySelector('.note'), S.view >= 0 ? T.vnote1 : T.vnote);
  const f = S.view >= 0 && S.res ? S.res.faces[S.view] : null; set($('glLab'), f ? T.glassOne(S.view + 1) : T.glassAll); $('glass').checked = !!f?.clean; $('glass').disabled = !f || S.mode !== 'done';
  $('tR').value = t; $('mR').value = S.mix; set($('tOut'), t + '%'); set($('mOut'), S.mix + '%'); $('scr').checked = S.scr;
  [...$('variants').children].forEach((b) => b.setAttribute('aria-checked', String(+b.dataset.v === t)));
}
function paintViews() { [...$('views').children].forEach((b) => b.setAttribute('aria-pressed', String(+b.dataset.i === S.view))); }
function paintText() {
  T = TEXT[root.lang] || TEXT.th; document.title = `SameFace v${VERSION} — ${T.title}`;
  const alias = { sharp: 'sharpEnd' };
  for (const e of document.querySelectorAll('[data-t]')) set(e, T[alias[e.dataset.t] || e.dataset.t]);
  set($('hint'), mobile ? T.emptyHintM : T.emptyHint); if (mobile) set(document.querySelector('.big'), T.emptyBigM);
  set($('langBtn'), T.lang); $('langBtn').setAttribute('aria-label', T.langA); set($('themeBtn'), root.dataset.theme === 'dark' ? T.toLight : T.toDark); $('verBtn').setAttribute('aria-label', T.verA + ' v' + VERSION);
  $('knob').setAttribute('aria-label', T.cmp); set($('gpu'), S.gpu === null ? T.gpuq : S.gpu ? T.gpu1 : T.gpu0);
  [...$('variants').children].forEach((b) => set(b.lastChild, T['v' + b.dataset.v]));
  [...$('views').children].forEach((b) => { if (+b.dataset.i < 0) set(b, T.whole); else b.setAttribute('aria-label', T.faceN(+b.dataset.i + 1)); });
  set($('verLine'), T.verLine(VERSION)); set($('updBtn'), T.upd); set($('updGo'), T.u_go); $('how').replaceChildren(...T.how.map((s) => Object.assign(document.createElement('li'), { textContent: s }))); set($('cred'), T.cred);
  $('hist').replaceChildren(...HISTORY.flatMap((h) => { const p = document.createElement('p'), u = document.createElement('ul'); p.textContent = `v${h.v} (${new Date(h.d + 'T00:00').toLocaleDateString(root.lang === 'th' ? 'th-TH' : 'en-GB', { day: 'numeric', month: 'short', year: 'numeric' })})`; u.style.cssText = 'margin:0;padding-left:20px'; u.append(...(h[root.lang] || h.th).map((s) => Object.assign(document.createElement('li'), { textContent: s }))); return [p, u]; }));
  if (S.newer) set($('updTxt'), T.u_new(S.newer));
  paintStatus(); paintSteps(); paintButtons(); paintAdj();
}
for (const v of [25, 50, 75, 100]) { const b = document.createElement('button'), c = document.createElement('canvas'); b.type = 'button'; b.className = 'vr'; b.dataset.v = v; b.setAttribute('role', 'radio'); c.width = c.height = 144; b.append(c, document.createElement('span')); b.onclick = () => { setT(v); adj(); }; $('variants').append(b); }

// ---------- จัดขนาดรูปบนจอ ----------
function layout() {
  const m = $('mount'), st = $('stage'); if (S.mode === 'empty') { m.style.width = m.style.height = ''; return; }
  const c = S.res || S.src, w = S.res ? c.ow : c.width, h = S.res ? c.oh : c.height, W = st.clientWidth - 52, H = st.clientHeight - 36, k = Math.min(W / w, H / h);
  S.pw = Math.max(40, Math.round(w * k)); S.ph = Math.max(40, Math.round(h * k)); m.style.width = S.pw + 'px'; m.style.height = S.ph + 'px'; zoom();
}
function zoom() {
  let k = 1, x = 0, y = 0;
  if (S.view >= 0 && S.res) {
    const [bx, by, bw, bh] = S.res.faces[S.view].box, q = S.pw / S.res.ow, z = Math.max(bw, bh) * 1.7 * q; k = Math.max(1, Math.min(S.pw, S.ph) / z);
    x = Math.min(0, Math.max(S.pw - S.pw * k, S.pw / 2 - (bx + bw / 2) * q * k)); y = Math.min(0, Math.max(S.ph - S.ph * k, S.ph / 2 - (by + bh / 2) * q * k));
  }
  S.z = [k, x]; $('zoom').style.transform = `translate(${x}px,${y}px) scale(${k})`; split();
}
function split() {
  const on = DONE(), b = $('before'); $('bar').hidden = !on; $('pic').classList.toggle('cmp', on);
  if (!on) { b.style.clipPath = ''; return; }
  const [k, x] = S.z || [1, 0], px = (S.pos / 100 * S.pw - x) / k; b.style.clipPath = `inset(0 ${Math.max(0, S.pw - px)}px 0 0)`;
  $('bar').style.left = S.pos + '%'; $('knob').setAttribute('aria-valuenow', Math.round(S.pos));
}
new ResizeObserver(layout).observe($('stage'));
{ const p = $('pic'); let down = false; const mv = (e) => { const r = p.getBoundingClientRect(); S.pos = Math.min(100, Math.max(0, (e.clientX - r.left) / r.width * 100)); split(); };
  p.addEventListener('pointerdown', (e) => { if (!DONE() || e.button) return; down = true; p.setPointerCapture(e.pointerId); mv(e); }); p.addEventListener('pointermove', (e) => down && mv(e)); for (const n of ['pointerup', 'pointercancel']) p.addEventListener(n, () => { down = false; });
  $('knob').addEventListener('keydown', (e) => { const d = { ArrowLeft: -2, ArrowDown: -2, ArrowRight: 2, ArrowUp: 2, Home: -100, End: 100 }[e.key]; if (d) { e.preventDefault(); S.pos = Math.min(100, Math.max(0, S.pos + d)); split(); } }); }

// ---------- รูปเข้า ----------
async function open(file) {
  if (S.mode === 'busy' || S.mode === 'grow') return;
  let bmp; try { bmp = await createImageBitmap(file, { imageOrientation: 'from-image' }); } catch { say('e_file'); return; }
  S.name = (file.name || 'photo').replace(/\.[^.]+$/, ''); setSrc(bmp);
}
function setSrc(bmp) {
  freeRes(); if (S.src && S.src !== bmp) S.src.close?.(); S.src = bmp; S.mode = 'ready'; S.view = -1; S.t = C.DEFAULT_T; S.mix = 0; S.pos = 50; S.saved = true; resetSteps();
  const k = Math.min(1, 2560 / Math.max(bmp.width, bmp.height)), b = $('before'); b.width = Math.round(bmp.width * k); b.height = Math.round(bmp.height * k); const x = b.getContext('2d'); x.imageSmoothingQuality = 'high'; x.fillStyle = '#fff'; x.fillRect(0, 0, b.width, b.height); x.drawImage(bmp, 0, 0, b.width, b.height);
  $('empty').hidden = true; $('pic').hidden = false; $('views').replaceChildren(); clearVariants();
  layout(); say(S.cached ? 's_ready' : 's_first'); paintButtons(); paintSteps(); paintAdj();
}
function freeRes() { dropGrown(); if (!S.res) return; S.res.base.close(); S.res.enh.close(); S.res = null; const a = $('after'); a.width = a.height = 1; }
function clearVariants() { for (const b of $('variants').children) { const c = b.firstChild; c.getContext('2d').clearRect(0, 0, c.width, c.height); } }
const pick = () => { $('file').value = ''; $('file').click(); };
$('file').onchange = (e) => e.target.files[0] && open(e.target.files[0]);
$('empty').onclick = pick; $('pickBtn').onclick = (e) => { e.stopPropagation(); pick(); };
addEventListener('paste', (e) => { const f = [...(e.clipboardData?.files || [])].find((f) => f.type.startsWith('image/')); if (f) open(f); });
{ let n = 0; const off = () => { n = 0; document.body.classList.remove('drag'); };
  addEventListener('dragenter', (e) => { e.preventDefault(); n++; document.body.classList.add('drag'); }); addEventListener('dragleave', () => { if (--n <= 0) off(); }); addEventListener('dragover', (e) => e.preventDefault());
  addEventListener('drop', (e) => { e.preventDefault(); off(); const f = e.dataTransfer.files[0]; if (f) open(f); else if (S.mode !== 'busy' && S.mode !== 'grow') say('e_file'); }); }
async function rotate() { const s = S.src, c = document.createElement('canvas'); c.width = s.height; c.height = s.width; const x = c.getContext('2d'); x.translate(c.width, 0); x.rotate(Math.PI / 2); x.drawImage(s, 0, 0); setSrc(await createImageBitmap(c)); }

// ---------- ฟื้นฟู ----------
function makeWorker() {
  worker = new Worker(new URL('./worker_v1.1.js', import.meta.url), { type: 'module' }); worker.onmessage = ({ data }) => on(data); worker.onerror = (e) => { e.preventDefault?.(); if (S.mode === 'busy') fail('other', e.message); };
  const init = { t: 'init', gpu: S.gpu, keep: !mobile && (navigator.deviceMemory || 4) >= 8 }; if (DEV && window.__models) init.models = window.__models; if (DEV && window.__only) init.only = window.__only; worker.postMessage(init);
}
const gpuReady = (async () => {
  let ok = false; try { const a = await navigator.gpu?.requestAdapter({ powerPreference: 'high-performance' }); ok = !!a && !(a.info?.isFallbackAdapter ?? a.isFallbackAdapter); if (DEV && qs.get('ep')) ok = qs.get('ep') === 'gpu'; } catch { /* */ }
  S.gpu = ok; set($('gpu'), ok ? T.gpu1 : T.gpu0);
  // ไม่มีการ์ดจอ → เปิดใช้ตัวประมวลผลหลายแกน (ต้องเปิดหน้าใหม่ 1 ครั้ง ทำก่อนที่คนใช้จะใส่รูปเท่านั้น)
  if (!ok && !crossOriginIsolated && 'serviceWorker' in navigator && isSecureContext) {
    try {
      const r = await navigator.serviceWorker.register('coi-sw.js', { scope: './' }), w = r.installing || r.waiting; if (w) await new Promise((q) => { w.addEventListener('statechange', () => w.state === 'activated' && q()); setTimeout(q, 3000); });
      if (S.mode === 'empty' && !sessionStorage.getItem('sf-coi')) { sessionStorage.setItem('sf-coi', '1'); location.reload(); }
    } catch { /* ใช้แกนเดียวต่อไป */ }
  }
})();
async function start() {
  if (S.mode !== 'ready' && S.mode !== 'done') return;
  S.mode = 'busy'; S.view = -1; S.usedScr = S.scr; resetSteps(); freeRes(); $('views').replaceChildren(); clearVariants(); layout(); paintButtons(); paintSteps(); say('s_busy');
  await gpuReady; if (S.mode !== 'busy') return; if (!S.gpu) say('s_slow');
  if (!worker) makeWorker();
  try { navigator.storage?.persist?.(); } catch { /* */ }
  const bmp = await createImageBitmap(S.src); if (S.mode !== 'busy') return bmp.close();
  worker.postMessage({ t: 'run', bmp, scratch: S.scr, maxWork: S.gpu ? (mobile ? 1024 : 1600) : 900, maxOut: mobile ? 3072 : 6000 }, [bmp]);
}
function stop() { worker?.terminate(); worker = null; S.mode = 'ready'; resetSteps(); layout(); split(); say('s_stop'); paintButtons(); paintSteps(); }
function fail(code, info) { console.warn('SameFace', code, info); worker?.terminate(); worker = null; S.mode = 'ready'; resetSteps(); layout(); say('e_' + (T['e_' + code] ? code : 'other')); paintButtons(); paintSteps(); }
function on(m) {
  if (m.t === 'note') { console.info('SameFace', m.text); return; } if (m.t === 'cached') { S.cached = true; return; }
  if (S.mode === 'grow') {
    if (m.t === 'step' && m.step === 'grow') { S.prog = m.state === 'load' ? 0.3 * m.got / m.total : m.state === 'run' ? Math.max(S.prog, m.frac) : S.prog; paintButtons(); }
    else if (m.t === 'fail') S.exp?.reject(m); else if (m.t === 'grown') S.exp?.resolve(m.bmp); else if (m.t === 'alt') S.exp?.resolve(m.diff);
    return;
  }
  if (S.mode !== 'busy') return;
  if (m.t === 'step') {
    const s = steps[m.step], was = s.state; Object.assign(s, m); if (m.state === 'load') s.loaded = true;
    if (m.state === 'run' && was === 'done') return;
    const f = (x) => (x.state === 'done' || x.state === 'skip' ? 1 : x.state === 'load' ? 0.7 * x.got / x.total : x.state === 'prep' ? (x.loaded ? 0.7 : 0) : x.state === 'run' ? (x.loaded ? 0.7 + 0.3 * x.frac : x.frac) : 0);
    S.prog = Math.min(0.99, Math.max(S.prog, STEPS.reduce((a, k) => a + W8[k] * f(steps[k]), 0))); paintSteps(); paintButtons();
  } else if (m.t === 'fail') fail(m.code, m.info);
  else if (m.t === 'done') {
    S.res = m; for (const f of m.faces) f.t = S.t; S.mode = 'done'; S.size = target(4)[2] <= 1.4 ? 4 : 2;   // ขนาดที่บันทึกได้ทันทีไม่ต้องรอขยาย
    S.saved = false; S.pos = 50; const a = $('after'); a.width = m.ow; a.height = m.oh; window.__times = { times: m.times, eps: m.eps, faces: m.faces.length, spots: m.spots, eye: m.faces.map((f) => Math.round(f.eye)), glass: m.faces.map((f) => [f.q, f.q2 || 0, f.clean]) }; console.info('SameFace', JSON.stringify(window.__times));
    render(); buildViews(); buildVariants(); layout(); paintButtons(); paintAdj(); if (m.faces.some((f) => f.eye < 14)) say('s_small'); else say('s_done', m.ow, m.oh);
  }
}
const feather = (s) => (feathers[s] ||= C.featherMask(s)); let fc = null;
function faceCanvas(f, t) { fc ||= document.createElement('canvas'); if (fc.width !== f.S) fc.width = fc.height = f.S; const x = fc.getContext('2d', { willReadFrequently: true }), id = x.createImageData(f.S, f.S); C.mixFace(f.o, f.clean && f.alt ? f.alt : f.diff, feather(f.S), t, id.data); x.putImageData(id, 0, 0); return fc; }
function render() {
  const r = S.res; if (!r) return; const x = $('after').getContext('2d'); x.setTransform(1, 0, 0, 1, 0, 0); x.globalAlpha = 1; x.imageSmoothingQuality = 'high'; x.drawImage(r.enh, 0, 0);
  for (const f of r.faces) { x.setTransform(...C.toCanvas(f.m)); x.drawImage(faceCanvas(f, f.t), 0, 0); }
  x.setTransform(1, 0, 0, 1, 0, 0); if (S.mix) { x.globalAlpha = S.mix / 100; x.drawImage(r.base, 0, 0); x.globalAlpha = 1; }
}
let raf = 0; const adj = () => { S.saved = false; dropGrown(); paintAdj(); if (!raf) raf = requestAnimationFrame(() => { raf = 0; render(); }); };
function buildViews() {
  const mk = (i) => { const b = document.createElement('button'); b.type = 'button'; b.className = 'vw' + (i >= 0 ? ' f' : ''); b.dataset.i = i; b.onclick = () => { S.view = i; paintViews(); zoom(); paintAdj(); if (i >= 0) buildVariants(i); }; return b; };
  const list = [mk(-1)]; list[0].textContent = T.whole;
  S.res.faces.forEach((f, i) => { const b = mk(i), c = document.createElement('canvas'); c.width = c.height = 80; const [x, y, w, h] = f.box, z = Math.max(w, h) * 1.25; const cx = c.getContext('2d'); cx.imageSmoothingQuality = 'high'; cx.drawImage(S.res.base, x + w / 2 - z / 2, y + h / 2 - z / 2, z, z, 0, 0, 80, 80); b.append(c); b.setAttribute('aria-label', T.faceN(i + 1)); list.push(b); });
  $('views').replaceChildren(...(S.res.faces.length ? list : [])); paintViews();
}
function buildVariants(i = 0) { const f = S.res.faces[i]; if (!f) return; for (const b of $('variants').children) { const x = b.firstChild.getContext('2d'); x.imageSmoothingQuality = 'high'; x.fillStyle = '#888'; x.fillRect(0, 0, 144, 144); const c = faceCanvas(f, +b.dataset.v), q = f.S / 512; x.drawImage(c, 106 * q, 130 * q, 300 * q, 300 * q, 0, 0, 144, 144); } }

// ---------- รูปออก ----------
const toBlob = (c, type, q) => new Promise((r) => c.toBlob(r, type, q));
function dropGrown() { if (S.grown) { S.grown.c.width = 1; S.grown = null; } }
// ได้ผืนรูปตามขนาดที่เลือก: ย่อ/ขยายนิดเดียว = ปรับขนาดธรรมดา · ขยายมาก = ให้ Real-ESRGAN ขยายอีกรอบให้คม
async function sized() {
  if (raf) { cancelAnimationFrame(raf); raf = 0; render(); }
  const a = $('after'), [w, h, k] = target(S.size); if (k === 1) return a; if (S.grown?.w === w) return S.grown.c;
  const c = document.createElement('canvas'); c.width = w; c.height = h; const x = c.getContext('2d'); x.imageSmoothingQuality = 'high';
  if (k <= 1.4) x.drawImage(a, 0, 0, w, h);
  else {
    S.mode = 'grow'; S.job = 'size'; S.prog = 0; paintButtons(); paintAdj(); say('s_grow', T['z' + S.size]); if (!worker) makeWorker();
    try { const bmp = await createImageBitmap(a), out = await new Promise((resolve, reject) => { S.exp = { resolve, reject }; worker.postMessage({ t: 'grow', bmp, ow: w, oh: h }, [bmp]); }); x.drawImage(out, 0, 0); out.close(); }
    finally { S.exp = null; S.mode = 'done'; paintButtons(); paintAdj(); }
  }
  dropGrown(); S.grown = { w, c }; return c;
}
async function setGlass(on) {
  const i = S.view, f = S.res?.faces[i]; if (!f || S.mode !== 'done') return;
  if (on && !f.alt) {
    S.mode = 'grow'; S.job = 'glass'; S.prog = 0; paintButtons(); paintAdj(); say('s_glass'); if (!worker) makeWorker();
    try { f.alt = await new Promise((resolve, reject) => { S.exp = { resolve, reject }; worker.postMessage({ t: 'glass', o: f.o, S: f.S, i }); }); say('s_glassed'); }
    catch (e) { on = false; growErr(e?.code === 'stop' ? { code: 'stop' } : e); }
    finally { S.exp = null; S.mode = 'done'; paintButtons(); }
  }
  f.clean = on; adj(); buildVariants(i);
}
$('glass').onchange = (e) => setGlass(e.target.checked);
function stopGrow() { const e = S.exp; worker?.terminate(); worker = null; e?.reject({ code: 'stop' }); }
const growErr = (e) => { if (e?.code === 'stop') say(S.job === 'glass' ? 's_done' : 's_growstop', S.res?.ow, S.res?.oh); else { console.warn('SameFace', e); say('e_' + (T['e_' + e?.code] ? e.code : 'memory')); } };
async function save() {
  let c; try { c = await sized(); } catch (e) { return growErr(e); }
  const b = await toBlob(c, 'image/jpeg', 0.95); if (!b) return say('e_memory'); const n = `${S.name}_SameFace_v${VERSION}${S.size ? '_' + S.size + 'K' : ''}.jpg`, a = document.createElement('a'); a.href = URL.createObjectURL(b); a.download = n; a.click(); setTimeout(() => URL.revokeObjectURL(a.href), 60000); S.saved = true; say('s_saved');
}
async function copy() { let c; try { c = await sized(); } catch (e) { return growErr(e); } say('copying'); try { await navigator.clipboard.write([new ClipboardItem({ 'image/png': toBlob(c, 'image/png') })]); say('s_copied'); } catch { say('e_copy'); } }
$('mainBtn').onclick = () => (S.mode === 'done' ? save() : start()); $('b1').onclick = pick; $('b2').onclick = () => (S.mode === 'busy' ? stop() : S.mode === 'grow' ? stopGrow() : S.mode === 'done' ? copy() : S.mode === 'ready' && rotate());
$('tR').oninput = (e) => { setT(+e.target.value); adj(); }; $('mR').oninput = (e) => { S.mix = +e.target.value; adj(); };
$('scr').onchange = (e) => { S.scr = e.target.checked; paintButtons(); if (S.mode === 'done' && S.scr !== S.usedScr) say('s_redo'); }; $('againBtn').onclick = start; $('resetBtn').onclick = () => { setT(C.DEFAULT_T); S.mix = 0; adj(); };
addEventListener('beforeunload', (e) => { if (S.mode === 'busy' || S.mode === 'grow' || (S.mode === 'done' && !S.saved)) e.preventDefault(); });

// ---------- ภาษา / จอ / เกี่ยวกับ / อัปเดต ----------
$('langBtn').onclick = () => { root.lang = root.lang === 'th' ? 'en' : 'th'; keepSet({ lang: root.lang }); paintText(); };
const themeMeta = () => { document.querySelector('meta[name=theme-color]').content = root.dataset.theme === 'dark' ? '#0F1D28' : '#DCE3E7'; };
$('themeBtn').onclick = () => { root.dataset.theme = root.dataset.theme === 'dark' ? 'light' : 'dark'; keepSet({ theme: root.dataset.theme }); themeMeta(); set($('themeBtn'), root.dataset.theme === 'dark' ? T.toLight : T.toDark); };
matchMedia('(prefers-color-scheme:dark)').addEventListener('change', (e) => { if (!store.theme) { root.dataset.theme = e.matches ? 'dark' : 'light'; themeMeta(); paintText(); } });
async function used() { try { const c = await caches.open(CACHE); let n = 0; for (const k of await c.keys()) n += (await (await c.match(k)).blob()).size; return n; } catch { return 0; } }
async function about() { set($('updMsg'), ''); set($('wipeMsg'), ''); $('dlg').showModal(); const n = await used(); set($('storeTxt'), T.store(MB(n))); $('wipeBtn').disabled = !n || S.mode === 'busy' || S.mode === 'grow'; }
$('aboutBtn').onclick = $('verBtn').onclick = about; $('dlg').addEventListener('click', (e) => { if (e.target === $('dlg')) $('dlg').close(); });
$('wipeBtn').onclick = async () => { await caches.delete(CACHE); S.cached = false; if (worker && S.mode !== 'busy') { worker.terminate(); worker = null; } set($('storeTxt'), T.store(0)); set($('wipeMsg'), T.wiped); $('wipeBtn').disabled = true; };
const newer = (a, b) => { const x = a.split('.').map(Number), y = b.split('.').map(Number); return x[0] > y[0] || (x[0] === y[0] && x[1] > y[1]); };
async function check() { const r = await fetch('version.json?t=' + Date.now(), { cache: 'no-store' }); if (!r.ok) throw 0; const v = (await r.json()).version; if (newer(v, VERSION)) { S.newer = v; set($('updTxt'), T.u_new(v)); $('upd').hidden = false; return v; } return null; }
$('updBtn').onclick = async () => { set($('updMsg'), T.u_chk); try { const v = await check(); set($('updMsg'), v ? T.u_new(v) : T.u_ok); if (v) $('dlg').close(); } catch { set($('updMsg'), T.u_err); } };
$('updGo').onclick = () => { location.href = location.pathname + '?v=' + S.newer; };
check().catch(() => {});
let lastCheck = Date.now(); document.addEventListener('visibilitychange', () => { if (!document.hidden && Date.now() - lastCheck > 18e5) { lastCheck = Date.now(); check().catch(() => {}); } });   // เปิดหน้าค้างไว้ก็รู้ว่ามีรุ่นใหม่

themeMeta(); paintText(); paintAdj(); layout();
used().then((n) => { S.cached = n > 1.5e8; if (S.mode === 'ready') say(S.cached ? 's_ready' : 's_first'); });
window.__ready = true;
