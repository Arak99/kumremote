// SameFace v1.1 — ส่วนคำนวณล้วน (ไม่แตะหน้าจอ) ใช้ทั้งใน worker, หน้าเว็บ และชุดทดสอบ
export const FFHQ = [[192.98138, 239.94708], [318.90277, 240.1936], [256.63416, 314.01935], [201.26117, 371.41043], [313.08905, 371.15118]];

// ---------- หาใบหน้า (YuNet) ----------
export function yunetDecode(out, size, thr) {
  const res = [];
  for (const s of [8, 16, 32]) {
    const cls = out['cls_' + s].data, obj = out['obj_' + s].data, bb = out['bbox_' + s].data, kp = out['kps_' + s].data, cols = size / s;
    for (let i = 0; i < cls.length; i++) {
      const sc = Math.sqrt(Math.min(1, Math.max(0, cls[i])) * Math.min(1, Math.max(0, obj[i])));
      if (sc < thr) continue;
      const c = i % cols, r = (i / cols) | 0, w = Math.exp(bb[i * 4 + 2]) * s, h = Math.exp(bb[i * 4 + 3]) * s;
      const cx = (c + bb[i * 4]) * s, cy = (r + bb[i * 4 + 1]) * s, pts = [];
      for (let k = 0; k < 5; k++) pts.push([(kp[i * 10 + k * 2] + c) * s, (kp[i * 10 + k * 2 + 1] + r) * s]);
      res.push({ x: cx - w / 2, y: cy - h / 2, w, h, score: sc, pts });
    }
  }
  return res;
}
export function nms(list, thr = 0.3) {
  const keep = [];
  for (const f of [...list].sort((a, b) => b.score - a.score)) {
    if (!keep.some((k) => {
      const iw = Math.min(f.x + f.w, k.x + k.w) - Math.max(f.x, k.x), ih = Math.min(f.y + f.h, k.y + k.h) - Math.max(f.y, k.y);
      if (iw <= 0 || ih <= 0) return false;
      const I = iw * ih, a = f.w * f.h, b = k.w * k.h;
      return I / (a + b - I) > thr || I / Math.min(a, b) > 0.6;   // หน้าเดียวกันที่เจอซ้ำจากคนละช่อง
    })) keep.push(f);
  }
  return keep;
}
// ย้าย+หมุน+ย่อขยาย (ไม่บิดหน้า) จาก 5 จุดบนหน้าไปกรอบมาตรฐาน 512 → {a,b,e,f}: X=a·x−b·y+e, Y=b·x+a·y+f
export function similarity(src, dst) {
  const n = src.length; let mx = 0, my = 0, ux = 0, uy = 0;
  for (let i = 0; i < n; i++) { mx += src[i][0]; my += src[i][1]; ux += dst[i][0]; uy += dst[i][1]; }
  mx /= n; my /= n; ux /= n; uy /= n;
  let p = 0, q = 0, v = 0;
  for (let i = 0; i < n; i++) { const x = src[i][0] - mx, y = src[i][1] - my, X = dst[i][0] - ux, Y = dst[i][1] - uy; p += x * X + y * Y; q += x * Y - y * X; v += x * x + y * y; }
  const a = p / v, b = q / v;
  return { a, b, e: ux - a * mx + b * my, f: uy - b * mx - a * my };
}
export function invert({ a, b, e, f }) { const d = a * a + b * b, A = a / d, B = -b / d; return { a: A, b: B, e: -(A * e - B * f), f: -(B * e + A * f) }; }
export const toCanvas = (m, k = 1) => [m.a * k, m.b * k, -m.b * k, m.a * k, m.e * k, m.f * k];   // ใช้กับ setTransform
export const eyeDist = (f) => Math.hypot(f.pts[0][0] - f.pts[1][0], f.pts[0][1] - f.pts[1][1]);

// ---------- แบ่งช่อง ----------
export function windows(len, size, step) {   // ตำแหน่งเริ่มของแต่ละช่อง ช่องสุดท้ายชิดขอบ
  if (len <= size) return [0];
  const r = []; for (let p = 0; ; p += step) { if (p + size >= len) { r.push(len - size); break; } r.push(p); }
  return r;
}
export const reflect = (i, n) => { if (n === 1) return 0; const p = 2 * (n - 1); i = ((i % p) + p) % p; return i < n ? i : p - i; };

// ---------- รอยขีด ----------
export function dilate(m, w, h, r) {   // ขยายขอบรอยออกอีก r จุด (กรอบสี่เหลี่ยม สองทาง)
  const t = new Uint8Array(w * h), o = new Uint8Array(w * h);
  for (let y = 0; y < h; y++) { let last = -1e9; const nx = new Int32Array(w); let nn = 1e9; for (let x = w - 1; x >= 0; x--) { if (m[y * w + x]) nn = x; nx[x] = nn; } for (let x = 0; x < w; x++) { if (m[y * w + x]) last = x; if (x - last <= r || nx[x] - x <= r) t[y * w + x] = 1; } }
  for (let x = 0; x < w; x++) { let last = -1e9; const nx = new Int32Array(h); let nn = 1e9; for (let y = h - 1; y >= 0; y--) { if (t[y * w + x]) nn = y; nx[y] = nn; } for (let y = 0; y < h; y++) { if (t[y * w + x]) last = y; if (y - last <= r || nx[y] - y <= r) o[y * w + x] = 1; } }
  return o;
}
// เผื่อขอบรอย: รอบคิ้ว ตา ปาก เผื่อน้อยที่สุด (เผื่อมากแล้วคิ้วหาย หน้าไม่เหมือน) ที่อื่นเผื่อเพิ่มอีก 1 จุดให้รอยหายสนิท
export function growMask(m, w, h, faces, r) {
  const near = dilate(m, w, h, r), out = dilate(m, w, h, r + 1);
  for (const f of faces) {
    const d = eyeDist(f), mid = [(f.pts[3][0] + f.pts[4][0]) / 2, (f.pts[3][1] + f.pts[4][1]) / 2];
    for (const [cx, cy, R] of [[f.pts[0][0], f.pts[0][1], d * 0.52], [f.pts[1][0], f.pts[1][1], d * 0.52], [...mid, d * 0.5]])
      for (let y = Math.max(0, Math.floor(cy - R)); y <= Math.min(h - 1, cy + R); y++) for (let x = Math.max(0, Math.floor(cx - R)); x <= Math.min(w - 1, cx + R); x++) if ((x - cx) ** 2 + (y - cy) ** 2 <= R * R) out[y * w + x] = near[y * w + x];
  }
  return out;
}
// แยกรอยเป็นจุดๆ ตัดจุดจิ๋ว และตัดรอยเล็กๆ ที่อยู่ในตา/ปากพอดี (มักเป็นประกายตา ฟัน ไม่ใช่รอยขีด — ลบแล้วหน้าเปลี่ยน)
export function cleanMask(m, w, h, faces, minPx) {
  const lab = new Int32Array(w * h), st = new Int32Array(w * h), out = new Uint8Array(w * h); let id = 0, count = 0, area = 0;
  const zones = []; for (const f of faces) { const d = eyeDist(f); for (const k of [0, 1]) zones.push([f.pts[k][0], f.pts[k][1], d * 0.34, d * 0.24]); zones.push([(f.pts[3][0] + f.pts[4][0]) / 2, (f.pts[3][1] + f.pts[4][1]) / 2, d * 0.55, d * 0.3]); }
  for (let s = 0; s < m.length; s++) {
    if (!m[s] || lab[s]) continue;
    let top = 0, n = 0, x0 = w, x1 = 0, y0 = h, y1 = 0; st[top++] = s; lab[s] = ++id; const px = [];
    while (top) {
      const i = st[--top], x = i % w, y = (i / w) | 0; px.push(i); n++;
      if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y;
      for (let dy = -1; dy <= 1; dy++) for (let dx = -1; dx <= 1; dx++) { const X = x + dx, Y = y + dy; if (X < 0 || Y < 0 || X >= w || Y >= h) continue; const j = Y * w + X; if (m[j] && !lab[j]) { lab[j] = id; st[top++] = j; } }
    }
    if (n < minPx) continue;
    if (zones.some(([cx, cy, rx, ry]) => x0 >= cx - rx && x1 <= cx + rx && y0 >= cy - ry && y1 <= cy + ry)) continue;
    count++; area += n; for (const i of px) out[i] = 1;
  }
  return { mask: out, count, area };
}

// ---------- เบลอ (กล่อง 3 รอบ ≈ เกาส์) ----------
export function blur(src, w, h, sigma) {
  let a = Float32Array.from(src), b = new Float32Array(w * h);
  const ideal = Math.sqrt((12 * sigma * sigma) / 3 + 1), r = Math.max(1, Math.round((ideal - 1) / 2)), k = 1 / (2 * r + 1);
  for (let p = 0; p < 3; p++) {
    for (let y = 0; y < h; y++) { const o = y * w; let s = 0; for (let i = -r; i <= r; i++) s += a[o + Math.min(w - 1, Math.max(0, i))]; for (let x = 0; x < w; x++) { b[o + x] = s * k; s += a[o + Math.min(w - 1, x + r + 1)] - a[o + Math.max(0, x - r)]; } }
    for (let x = 0; x < w; x++) { let s = 0; for (let i = -r; i <= r; i++) s += b[Math.min(h - 1, Math.max(0, i)) * w + x]; for (let y = 0; y < h; y++) { a[y * w + x] = s * k; s += b[Math.min(h - 1, y + r + 1) * w + x] - b[Math.max(0, y - r) * w + x]; } }
  }
  return a;
}

// ---------- หน้า: เก็บ "ความต่าง" ระหว่างหน้าที่ AI ซ่อมกับหน้าเดิม ----------
//   ใช้เฉพาะความสว่าง สีผิวมาจากรูปเดิมเสมอ · แถบ "เหมือนเดิม ↔ ชัด" = ใส่ความต่างนี้กี่ %
//   ผลวัดกับรูปหน้าจริง 16 คน (test/identity.py): ใส่เต็ม 100% ชัดสุดแต่เหมือนน้อยสุด · 50% ชัดขึ้นมากและยังเหมือนใกล้รูปเดิม → ใช้เป็นค่าเริ่มต้น
export const DEFAULT_T = 50;
export function faceDiff(o, g, S) {
  const n = S * S, d = new Int16Array(n);
  for (let i = 0, j = 0; i < n; i++, j += 4) d[i] = Math.round((0.299 * (g[j] - o[j]) + 0.587 * (g[j + 1] - o[j + 1]) + 0.114 * (g[j + 2] - o[j + 2])) * 64);
  return d;
}
export function mixFace(o, d, feather, t, out) {
  const k = t / 6400;
  for (let i = 0, j = 0; i < d.length; i++, j += 4) { const v = d[i] * k; out[j] = o[j] + v; out[j + 1] = o[j + 1] + v; out[j + 2] = o[j + 2] + v; out[j + 3] = feather[i]; }
  return out;
}
export function featherMask(S) {   // กลืนขอบหน้าเข้ากับรูป
  const m = new Uint8ClampedArray(S * S), smooth = (x) => { x = Math.min(1, Math.max(0, x)); return x * x * (3 - 2 * x); };
  for (let y = 0; y < S; y++) for (let x = 0; x < S; x++) { const u = (x / S - 0.5) / 0.47, v = (y / S - 0.52) / 0.48, r = Math.pow(u * u * u * u + v * v * v * v, 0.25); m[y * S + x] = 255 * smooth((1 - r) / 0.25); }
  return m;
}

// ---------- กัน AI วาดแว่นเอง (กรอบหน้ามาตรฐาน 512) ----------
//   ต้นเหตุ: รอบตาคล้ำ/มีเงา GFPGAN เข้าใจว่าเป็นกรอบแว่น · วิธี: ตรวจเส้นแว่นในหน้าที่ซ่อมแล้ว ถ้าเจอ เกลี่ยเงาใต้ตาให้เรียบก่อนแล้วซ่อมใหม่
//   ค่าทั้งหมดหาจาก test/guard.py (หน้าคนจริง 26 คน ทั้งใส่และไม่ใส่แว่น)
const EYES = [[193, 240], [319, 240]], F = 512;
export function lumaOf(d) { const y = new Float32Array(F * F); for (let i = 0, j = 0; i < y.length; i++, j += 4) y[i] = 0.299 * d[j] + 0.587 * d[j + 1] + 0.114 * d[j + 2]; return y; }
const quant = (a, q) => { const s = Float32Array.from(a).sort(), p = (s.length - 1) * q, i = Math.floor(p); return s[i] + (s[Math.min(s.length - 1, i + 1)] - s[i]) * (p - i); };
export function glassesScore(rgba) {   // [เส้นพาดสันจมูก, เส้นใต้ตา] ยิ่งมากยิ่งเหมือนมีแว่น
  const y = blur(lumaOf(rgba), F, F, 1), R = 6, x0 = 140, x1 = 372, y0 = 205, y1 = 328, w = x1 - x0, h = y1 - y0, el = [];
  for (let dy = -R; dy <= R; dy++) for (let dx = -R; dx <= R; dx++) if (dx * dx + dy * dy <= R * R + 1) el.push(dx, dy);
  const di = new Float32Array(w * h), cl = new Float32Array(w * h);
  for (let r = 0; r < h; r++) for (let c = 0; c < w; c++) { let m = -1; for (let k = 0; k < el.length; k += 2) { const v = y[(y0 + r + el[k + 1]) * F + x0 + c + el[k]]; if (v > m) m = v; } di[r * w + c] = m; }
  for (let r = 0; r < h; r++) for (let c = 0; c < w; c++) { let m = 1e9; for (let k = 0; k < el.length; k += 2) { const C = c + el[k], Q = r + el[k + 1]; if (C < 0 || Q < 0 || C >= w || Q >= h) continue; const v = di[Q * w + C]; if (v < m) m = v; } cl[r * w + c] = m; }
  const col = (a, b, t, e) => { const o = []; for (let x = a; x < b; x++) { let m = 0; for (let q = t; q < e; q++) m = Math.max(m, cl[(q - y0) * w + x - x0] - y[q * F + x]); o.push(m); } return o; };
  return [quant(col(240, 272, 222, 264), 0.5), Math.max(...EYES.map(([cx]) => quant(col(cx - 32, cx + 33, 264, 312), 0.35)))];
}
export const glassesBad = (q) => Math.max(q[0] / 9, q[1] / 24);   // เกิน 1 = มีแว่น
const inEl = (x, y, cx, cy, rx, ry) => ((x - cx) / rx) ** 2 + ((y - cy) / ry) ** 2 <= 1;
function makeMask(fn, s) { const m = new Float32Array(F * F); for (let y = 0; y < F; y++) for (let x = 0; x < F; x++) m[y * F + x] = fn(x, y) ? 1 : 0; return s ? blur(m, F, F, s) : m; }
const zoneHard = (x, y) => y >= 221 && !EYES.some(([cx, cy]) => inEl(x, y, cx, cy, 43, 19)) && (EYES.some(([cx, cy]) => inEl(x, y, cx, cy + 10, 62, 60)) || (x >= 225 && x <= 287 && y <= 268));
let zSoft, zSkin, zLast;
export const lastMask = () => (zLast ||= makeMask((x, y) => !EYES.some(([cx, cy]) => inEl(x, y, cx, cy, 37, 17)) && (EYES.some(([cx, cy]) => inEl(x, y, cx, cy + 6, 84, 64)) || (x >= 80 && x <= 432 && y >= 215 && y <= 262)), 5));
export function flattenEyes(rgba, k, both) {   // เกลี่ยเงาใต้ตา/สันจมูกด้วยสีผิวรอบๆ คงตาและคิ้วไว้ → {rgba, fill (ความสว่างที่เติม)}
  zSoft ||= makeMask(zoneHard, 5); zSkin ||= makeMask((x, y) => y >= 215 && !zoneHard(x, y) && !EYES.some(([cx, cy]) => inEl(x, y, cx, cy, 56, 30)), 0);
  const n = F * F, wt = blur(zSkin, F, F, 22), out = new Uint8ClampedArray(rgba), fill = new Float32Array(n), t = new Float32Array(n), L = [0.299, 0.587, 0.114];
  for (let c = 0; c < 3; c++) { for (let i = 0; i < n; i++) t[i] = rgba[i * 4 + c] * zSkin[i]; const b = blur(t, F, F, 22); for (let i = 0; i < n; i++) { if (zSoft[i] < 0.002) continue; let d = b[i] / (wt[i] + 1e-3) - rgba[i * 4 + c]; if (!both && d < 0) d = 0; d *= zSoft[i] * k; const v = rgba[i * 4 + c] + d; out[i * 4 + c] = v; fill[i] += (Math.min(255, Math.max(0, v)) - rgba[i * 4 + c]) * L[c]; } }
  return { rgba: out, fill };
}
// ความต่างของหน้าแบบไม่มีแว่น ที่ขนาด S (fill/mask เป็นขนาด 512)
export function altDiff(o, g, S, fill, mask) {
  const d = faceDiff(o, g, S), q = F / S;
  for (let y = 0; y < S; y++) { const v = Math.max(0, Math.min(F - 1.001, (y + 0.5) * q - 0.5)), a = v | 0, fy = v - a; for (let x = 0; x < S; x++) { const u = Math.max(0, Math.min(F - 1.001, (x + 0.5) * q - 0.5)), b = u | 0, fx = u - b, i = a * F + b, w0 = (1 - fx) * (1 - fy), w1 = fx * (1 - fy), w2 = (1 - fx) * fy, w3 = fx * fy, k = y * S + x; let z = d[k] - 64 * (fill[i] * w0 + fill[i + 1] * w1 + fill[i + F] * w2 + fill[i + F + 1] * w3); if (mask) z *= 1 - (mask[i] * w0 + mask[i + 1] * w1 + mask[i + F] * w2 + mask[i + F + 1] * w3); d[k] = z; } }
  return d;
}
