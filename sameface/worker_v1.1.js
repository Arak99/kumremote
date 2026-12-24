// SameFace v1.1 — ตัวทำงานเบื้องหลัง (หน้าเว็บไม่ค้างระหว่างทำ)
// ลำดับ: หาหน้า → หารอยขีด → ลบรอยขีด (LaMa) → เพิ่มความชัดทั้งรูป (Real-ESRGAN) → ซ่อมหน้า (GFPGAN) แล้วเพิ่มความชัดหน้านั้น
import * as ort from './ort/ort.webgpu.min.mjs';
import * as C from './core_v1.1.js';
import { MODELS as REAL, CACHE } from './models_v1.1.js';

ort.env.wasm.wasmPaths = new URL('./ort/', import.meta.url).href;
ort.env.logLevel = 'error';
let MODELS = REAL, useGpu = false, keep = false, only = {}; const live = {};
const post = (m, t) => self.postMessage(m, t || []);
const canvas = (w, h) => new OffscreenCanvas(w, h);
const ctx2d = (c, read) => { const x = c.getContext('2d', { willReadFrequently: !!read }); x.imageSmoothingQuality = 'high'; return x; };
class Fail extends Error { constructor(code, info) { super(code + (info ? ': ' + info : '')); this.code = code; } }

// ---------- โหลดตัวช่วย ----------
const hex = (b) => [...new Uint8Array(b)].map((x) => x.toString(16).padStart(2, '0')).join('');
async function download(src, onp) {
  const buf = new Uint8Array(src.size); let got = 0, tries = 0;
  while (got < src.size) {
    try {
      const r = await fetch(src.url, got ? { headers: { Range: `bytes=${got}-` } } : {});
      if (!r.ok) throw new Error('http ' + r.status);
      if (got && r.status !== 206) got = 0;
      const rd = r.body.getReader();
      for (;;) { const { done, value } = await rd.read(); if (done) break; if (got + value.length > src.size) throw new Error('size'); buf.set(value, got); got += value.length; onp(got); }
      if (got < src.size) throw new Error('cut');
    } catch (e) { if (++tries > 4) throw e; await new Promise((r) => setTimeout(r, 800 * tries)); }   // เน็ตหลุดกลางทาง ต่อจากเดิม
  }
  return buf;
}
async function modelBytes(name, step) {
  let cache = null; try { cache = await caches.open(CACHE); } catch { /* โหมดส่วนตัว: ใช้ได้แต่ไม่เก็บ */ }
  for (const s of MODELS[name]) { const hit = await cache?.match('https://sameface.local/' + s.sha); if (hit) { const b = new Uint8Array(await hit.arrayBuffer()); if (b.length === s.size) return b; } }
  let last;
  for (const s of MODELS[name]) {
    try {
      let t = 0; const show = (g, force) => { const n = performance.now(); if (force || n - t > 120) { t = n; post({ t: 'step', step, state: 'load', got: g, total: s.size }); } };
      show(0, true); const b = await download(s, show); show(s.size, true);
      if (hex(await crypto.subtle.digest('SHA-256', b)) !== s.sha) throw new Error('sha');
      try { await cache?.put('https://sameface.local/' + s.sha, new Response(b, { headers: { 'content-type': 'application/octet-stream' } })); post({ t: 'cached' }); } catch { post({ t: 'nospace' }); }
      return b;
    } catch (e) { last = e; }
  }
  throw new Fail('download', String(last));
}
async function session(name, step, forceCpu) {
  if (live[name]) return live[name];
  const bytes = await modelBytes(name, step);
  post({ t: 'step', step, state: 'prep' });
  const gpu = useGpu && !forceCpu && only[name] !== 'wasm'; let s;
  // Real-ESRGAN: ชื่อขนาดเข้า/ออกในไฟล์ซ้ำกัน ทำให้การ์ดจอใช้ที่เก็บผิดขนาด → ใช้การเรียงข้อมูลแบบ NCHW
  const make = (ep) => ort.InferenceSession.create(bytes, { executionProviders: [ep === 'webgpu' && name === 'esr' ? { name: ep, preferredLayout: 'NCHW' } : ep], graphOptimizationLevel: 'all', logSeverityLevel: 3 });
  if (gpu) { try { s = await make('webgpu'); s.ep = 'webgpu'; } catch (e) { post({ t: 'note', text: name + ' gpu create: ' + e }); } }
  if (!s) { try { s = await make('wasm'); s.ep = 'wasm'; } catch (e) { throw new Fail('memory', String(e)); } }
  return (live[name] = s);
}
async function drop(name) { const s = live[name]; if (s && !keep) { delete live[name]; try { await s.release(); } catch { /* */ } } }
// รันโมเดล ถ้าการ์ดจอล้มกลางทาง ลองใหม่ด้วยตัวประมวลผลหลัก
async function run(name, step, feeds) {
  const s = await session(name, step), f = {};
  const build = () => { const keys = Object.keys(feeds); s.inputNames.forEach((n, i) => { const [d, dims] = feeds[n] || feeds[keys[i]]; f[n] = new ort.Tensor('float32', d, dims); }); };
  build();
  try { return await s.run(f); } catch (e) {
    if (s.ep !== 'webgpu') throw new Fail('memory', String(e));
    post({ t: 'note', text: name + ' gpu run: ' + e }); delete live[name]; try { await s.release(); } catch { /* */ }
    only[name] = 'wasm'; const c = await session(name, step, true); build(); return c.run(f);
  }
}
const first = (r) => r[Object.keys(r)[0]].data;
const prog = (step, frac) => post({ t: 'step', step, state: 'run', frac });

// ---------- ขั้นตอน ----------
async function findFaces(W, w, h) {
  const S = 640, views = [[0, 0, Math.max(w, h)]];
  if (Math.max(w, h) > 900) { const z = Math.round(Math.max(w, h) / 2), st = Math.round(z * 0.75); for (const y of C.windows(h, z, st)) for (const x of C.windows(w, z, st)) views.push([x, y, z]); }   // รูปหมู่: ส่องใกล้ๆ ทีละส่วน หาหน้าเล็ก
  const c = canvas(S, S), x = ctx2d(c, true), all = [];
  for (let i = 0; i < views.length; i++) {
    const [ox, oy, z] = views[i], k = S / z;
    x.fillStyle = '#000'; x.fillRect(0, 0, S, S); x.drawImage(W, -ox * k, -oy * k, w * k, h * k);
    const p = x.getImageData(0, 0, S, S).data, d = new Float32Array(3 * S * S), n = S * S;
    for (let a = 0, j = 0; a < n; a++, j += 4) { d[a] = p[j + 2]; d[n + a] = p[j + 1]; d[2 * n + a] = p[j]; }
    for (const f of C.yunetDecode(await run('yunet', 'find', { input: [d, [1, 3, S, S]] }), S, i ? 0.8 : 0.65)) all.push({ x: f.x / k + ox, y: f.y / k + oy, w: f.w / k, h: f.h / k, score: f.score, pts: f.pts.map(([a, b]) => [a / k + ox, b / k + oy]) });
    prog('find', 0.25 * (i + 1) / views.length);
  }
  await drop('yunet');
  return C.nms(all).filter((f) => C.eyeDist(f) >= 5).sort((a, b) => b.w * b.h - a.w * a.h).slice(0, 24);
}
async function findScratches(px, w, h, faces) {
  const T = 512, pad = 48, xs = C.windows(w, T, T - 2 * pad), ys = C.windows(h, T, T - 2 * pad), prob = new Float32Array(w * h), wt = new Float32Array(w * h), g = new Float32Array(w * h);
  for (let i = 0, j = 0; i < g.length; i++, j += 4) g[i] = ((0.299 * px[j] + 0.587 * px[j + 1] + 0.114 * px[j + 2]) / 255 - 0.5) / 0.5;
  let k = 0;
  for (const oy of ys) for (const ox of xs) {
    const d = new Float32Array(T * T);
    for (let y = 0; y < T; y++) { const Y = C.reflect(oy + y, h) * w; for (let x = 0; x < T; x++) d[y * T + x] = g[Y + C.reflect(ox + x, w)]; }
    const o = first(await run('scratch', 'find', { input: [d, [1, 1, T, T]] }));
    for (let y = 0; y < T && oy + y < h; y++) for (let x = 0; x < T && ox + x < w; x++) { const e = Math.min(x + 1, y + 1, T - x, T - y, pad), i = (oy + y) * w + ox + x; prob[i] += o[y * T + x] * e; wt[i] += e; }
    prog('find', 0.25 + 0.75 * ++k / (xs.length * ys.length));
  }
  await drop('scratch');
  const m = new Uint8Array(w * h); for (let i = 0; i < m.length; i++) m[i] = prob[i] / wt[i] >= 0.4 ? 1 : 0;
  const c = C.cleanMask(m, w, h, faces, 6); c.mask = C.growMask(c.mask, w, h, faces, Math.max(1, Math.round(Math.max(w, h) / 500))); return c;
}
async function fillScratches(px, mask, w, h) {
  const T = 512, m = 64, xs = C.windows(w, T, T - 2 * m), ys = C.windows(h, T, T - 2 * m), left = Uint8Array.from(mask), jobs = [];
  for (const oy of ys) for (const ox of xs) jobs.push([ox, oy]);
  let k = 0;
  for (const [ox, oy] of jobs) {
    const x0 = ox ? m : 0, y0 = oy ? m : 0, x1 = ox + T >= w ? T : T - m, y1 = oy + T >= h ? T : T - m; let any = false;
    for (let y = y0; y < y1 && oy + y < h && !any; y++) for (let x = x0; x < x1 && ox + x < w; x++) if (left[(oy + y) * w + ox + x]) { any = true; break; }
    if (any) {
      const n = T * T, im = new Float32Array(3 * n), mk = new Float32Array(n);
      for (let y = 0; y < T; y++) { const Y = C.reflect(oy + y, h) * w; for (let x = 0; x < T; x++) { const i = Y + C.reflect(ox + x, w), q = y * T + x; if (left[i]) mk[q] = 1; else for (let c = 0; c < 3; c++) im[c * n + q] = px[i * 4 + c] / 255; } }
      const o = first(await run('lama', 'clean', { image: [im, [1, 3, T, T]], mask: [mk, [1, 1, T, T]] }));
      for (let y = y0; y < y1 && oy + y < h; y++) for (let x = x0; x < x1 && ox + x < w; x++) { const i = (oy + y) * w + ox + x; if (!left[i]) continue; const q = y * T + x; for (let c = 0; c < 3; c++) px[i * 4 + c] = o[c * n + q]; left[i] = 0; }
    }
    prog('clean', ++k / jobs.length);
  }
  await drop('lama');
}
// Real-ESRGAN x4 ทีละช่อง วาดลงผืนผลลัพธ์ขนาด ow×oh
async function sharpen(px, w, h, out, ow, oh, step, onFrac) {
  const T = 256, p = 14, xs = C.windows(w, T, T - 2 * p), ys = C.windows(h, T, T - 2 * p), n = T * T, x2 = ctx2d(out), tc = canvas(T * 4, T * 4), tx = ctx2d(tc), id = tx.createImageData(T * 4, T * 4), kx = ow / w, ky = oh / h; id.data.fill(255); let k = 0;
  for (const oy of ys) for (const ox of xs) {
    const d = new Float32Array(3 * n);
    for (let y = 0; y < T; y++) { const Y = C.reflect(oy + y, h) * w; for (let x = 0; x < T; x++) { const i = (Y + C.reflect(ox + x, w)) * 4, q = y * T + x; d[q] = px[i] / 255; d[n + q] = px[i + 1] / 255; d[2 * n + q] = px[i + 2] / 255; } }
    const o = first(await run('esr', step, { input: [d, [1, 3, T, T]] })), N = n * 16, D = id.data;
    for (let i = 0, j = 0; i < N; i++, j += 4) { D[j] = o[i] * 255; D[j + 1] = o[N + i] * 255; D[j + 2] = o[2 * N + i] * 255; }
    tx.putImageData(id, 0, 0);
    const l = ox ? p - 1 : 0, t = oy ? p - 1 : 0, r = Math.min(ox + T >= w ? T : T - p + 1, w - ox), b = Math.min(oy + T >= h ? T : T - p + 1, h - oy);
    x2.drawImage(tc, l * 4, t * 4, (r - l) * 4, (b - t) * 4, (ox + l) * kx, (oy + t) * ky, (r - l) * kx, (b - t) * ky);
    onFrac?.(++k / (xs.length * ys.length));
  }
}
// ส่งหน้า 512 ให้ GFPGAN → หน้า 512 ที่ซ่อมแล้ว
async function repair(rgba, step) {
  const n = 512 * 512, d = new Float32Array(3 * n), g = new Uint8ClampedArray(4 * n);
  for (let a = 0, j = 0; a < n; a++, j += 4) for (let c = 0; c < 3; c++) d[c * n + a] = rgba[j + c] / 127.5 - 1;
  const o = first(await run('gfpgan', step, { input: [d, [1, 3, 512, 512]] }));
  for (let a = 0, j = 0; a < n; a++, j += 4) { for (let c = 0; c < 3; c++) g[j + c] = (o[c * n + a] + 1) * 127.5; g[j + 3] = 255; }
  return g;
}
// ซ่อมใหม่แบบไม่ให้มีแว่น: ลองทีละวิธีจนตรวจไม่เจอเส้นแว่น ถ้ายังเจอ ใช้เนื้อรูปเดิมรอบตาแทน
async function repairNoGlasses(rgba, step) {
  let best = null;
  for (const [k, both] of [[0.7, false], [1, false], [0.7, true]]) { const f = C.flattenEyes(rgba, k, both), g = await repair(f.rgba, step), q = C.glassesScore(g), bad = Math.max(q[0] / 6, q[1] / 15); if (!best || bad < best.bad) best = { bad, q, g, fill: f.fill }; if (bad <= 1) break; }
  best.mask = C.glassesBad(best.q) > 1 ? C.lastMask() : null; return best;
}
async function upFace(rgba, S, step) { const G = canvas(S, S); if (S === 512) ctx2d(G).putImageData(new ImageData(rgba, 512, 512), 0, 0); else await sharpen(rgba, 512, 512, G, S, S, step); return ctx2d(G, true).getImageData(0, 0, S, S).data; }
async function noGlasses({ o, S, i }) {   // คนใช้กดเอาแว่นออกเอง
  const a = canvas(S, S), b = canvas(512, 512), bx = ctx2d(b, true); ctx2d(a).putImageData(new ImageData(o, S, S), 0, 0); bx.drawImage(a, 0, 0, 512, 512);
  prog('grow', 0.1); const r = await repairNoGlasses(bx.getImageData(0, 0, 512, 512).data, 'grow'); prog('grow', 0.7); await drop('gfpgan');
  const g = await upFace(r.g, S, 'grow'); await drop('esr'); const d = C.altDiff(o, g, S, r.fill, r.mask); post({ t: 'alt', i, diff: d }, [d.buffer]);
}
async function fixFaces(W, B, E, faces, scale) {
  const res = [], big = faces.length <= 6;
  for (let i = 0; i < faces.length; i++) {
    const f = faces[i], M = C.similarity(f.pts, C.FFHQ), A = canvas(512, 512), ax = ctx2d(A, true);
    ax.setTransform(...C.toCanvas(M)); ax.drawImage(W, 0, 0); ax.setTransform(1, 0, 0, 1, 0, 0);
    const p = ax.getImageData(0, 0, 512, 512).data; f.g = await repair(p, 'face'); f.M = M;
    // เจอเส้นแว่น → ทำแบบไม่มีแว่นไว้ด้วย · ถ้าเกลี่ยเงาแล้วเส้นยังเข้มมาก = ใส่แว่นจริง ไม่ไปยุ่ง
    f.q = C.glassesScore(f.g); if (C.glassesBad(f.q) > 1) { f.alt = await repairNoGlasses(p, 'face'); f.real = f.alt.q[1] > 50; }
    prog('face', (i + 1) / faces.length * 0.7);
  }
  await drop('gfpgan');
  for (let i = 0; i < faces.length; i++) {
    const f = faces[i], outScale = scale / Math.hypot(f.M.a, f.M.b), S = outScale > 1.25 && big && useGpu ? 1024 : 512;   // หน้าใหญ่เก็บละเอียดขึ้น (ไม่มีการ์ดจอ: ข้าม จะได้ไม่รอนาน)
    const O = canvas(S, S), ox = ctx2d(O, true); ox.setTransform(...C.toCanvas({ a: f.M.a / scale, b: f.M.b / scale, e: f.M.e, f: f.M.f }, S / 512)); ox.drawImage(B, 0, 0); ox.globalAlpha = 0.5; ox.drawImage(E, 0, 0);   // เนื้อหน้าเดิม: ครึ่งรูปเดิม ครึ่งที่ลดจุดรบกวนแล้ว
    const o = ox.getImageData(0, 0, S, S), diff = C.faceDiff(o.data, await upFace(f.g, S, 'face'), S), alt = f.alt ? C.altDiff(o.data, await upFace(f.alt.g, S, 'face'), S, f.alt.fill, f.alt.mask) : null, inv = C.invert(f.M);
    res.push({ S, o: o.data, diff, alt, clean: !!alt && !f.real, q: f.q.map(Math.round), q2: f.alt?.q.map(Math.round), m: { a: inv.a * scale * 512 / S, b: inv.b * scale * 512 / S, e: inv.e * scale, f: inv.f * scale }, box: [f.x * scale, f.y * scale, f.w * scale, f.h * scale], eye: C.eyeDist(f) });
    prog('face', 0.7 + 0.3 * (i + 1) / faces.length);
  }
  return res;
}

async function restore({ bmp, scratch, maxWork, maxOut }) {
  const t0 = performance.now(), T = {}; let tm = t0; const lap = (n) => { const x = performance.now(); T[n] = Math.round(x - tm); tm = x; };
  const long = Math.max(bmp.width, bmp.height), k = Math.min(1, maxWork / long), w = Math.max(1, Math.round(bmp.width * k)), h = Math.max(1, Math.round(bmp.height * k));
  const scale = Math.max(1, Math.min(4, Math.min(maxOut, Math.max(4096, long)) / Math.max(w, h))), ow = Math.round(w * scale), oh = Math.round(h * scale);
  const W = canvas(w, h), wx = ctx2d(W, true); wx.fillStyle = '#fff'; wx.fillRect(0, 0, w, h); wx.drawImage(bmp, 0, 0, w, h);
  const B = canvas(ow, oh), bx = ctx2d(B); bx.fillStyle = '#fff'; bx.fillRect(0, 0, ow, oh); bx.drawImage(bmp, 0, 0, ow, oh); bmp.close();
  prog('find', 0);
  const faces = await findFaces(W, w, h); lap('faces');
  const id = wx.getImageData(0, 0, w, h); let spots = 0;
  if (scratch) {
    const s = await findScratches(id.data, w, h, faces); spots = s.count; lap('find');
    post({ t: 'step', step: 'find', state: 'done', spots });
    if (spots) {
      await fillScratches(id.data, s.mask, w, h); wx.putImageData(id, 0, 0);
      const P = canvas(w, h), a = new Float32Array(w * h); for (let i = 0; i < a.length; i++) a[i] = s.mask[i] * 255;   // แปะเฉพาะตรงรอย ที่เหลือใช้เนื้อรูปเดิมเต็มความละเอียด
      const sm = C.blur(a, w, h, 1), pd = new ImageData(new Uint8ClampedArray(id.data), w, h); for (let i = 0; i < a.length; i++) pd.data[i * 4 + 3] = Math.min(255, sm[i] * 1.6);
      ctx2d(P).putImageData(pd, 0, 0); bx.drawImage(P, 0, 0, ow, oh); lap('clean');
      post({ t: 'step', step: 'clean', state: 'done', spots });
    } else post({ t: 'step', step: 'clean', state: 'skip', why: 'none' });
  } else { post({ t: 'step', step: 'find', state: 'skip', why: 'off' }); post({ t: 'step', step: 'clean', state: 'skip', why: 'off' }); }
  const E = canvas(ow, oh);
  await sharpen(id.data, w, h, E, ow, oh, 'sharp', (f) => prog('sharp', f)); lap('sharp');
  post({ t: 'step', step: 'sharp', state: 'done', ow, oh });
  let fr = [];
  if (faces.length) { fr = await fixFaces(W, B, E, faces, scale); lap('face'); post({ t: 'step', step: 'face', state: 'done', n: fr.length, clean: fr.filter((f) => f.clean).length }); } else post({ t: 'step', step: 'face', state: 'skip', why: 'none' });
  await drop('esr');
  const base = B.transferToImageBitmap(), enh = E.transferToImageBitmap();
  T.total = Math.round(performance.now() - t0);
  post({ t: 'done', ow, oh, w, h, base, enh, faces: fr, spots, times: T, eps: Object.fromEntries(Object.entries(live).map(([k2, v]) => [k2, v.ep])) }, [base, enh, ...fr.flatMap((f) => [f.o.buffer, f.diff.buffer, ...(f.alt ? [f.alt.buffer] : [])])]);
}

async function grow({ bmp, ow, oh }) {   // ขยายรูปที่ฟื้นฟูแล้วอีกรอบให้คมตามขนาดที่เลือก
  const w = bmp.width, h = bmp.height, c = canvas(w, h), x = ctx2d(c, true); x.drawImage(bmp, 0, 0); bmp.close();
  const px = x.getImageData(0, 0, w, h).data, O = canvas(ow, oh); await sharpen(px, w, h, O, ow, oh, 'grow', (f) => prog('grow', f)); await drop('esr');
  const out = O.transferToImageBitmap(); post({ t: 'grown', bmp: out }, [out]);
}
self.onmessage = async ({ data: m }) => {
  if (m.t === 'init') { useGpu = m.gpu; keep = m.keep; if (m.models) MODELS = m.models; if (m.only) only = m.only; ort.env.wasm.numThreads = self.crossOriginIsolated ? Math.max(1, Math.min(8, (navigator.hardwareConcurrency || 2) - 1)) : 1; return; }
  if (m.t === 'glass') { try { await noGlasses(m); } catch (e) { post({ t: 'fail', code: e.code || 'other', info: String(e?.stack || e).slice(0, 600) }); } return; }
  if (m.t === 'grow') { try { await grow(m); } catch (e) { post({ t: 'fail', code: e.code || 'other', info: String(e?.stack || e).slice(0, 600) }); } return; }
  if (m.t === 'run') { try { await restore(m); } catch (e) { post({ t: 'fail', code: e.code || 'other', info: String(e?.stack || e).slice(0, 600) }); } }
};
