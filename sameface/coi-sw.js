// SameFace — ใช้เฉพาะเครื่องที่ไม่มีการ์ดจอ: เปิดให้เบราว์เซอร์ใช้ตัวประมวลผลหลายแกนพร้อมกัน (เร็วขึ้นหลายเท่า) ไม่เก็บและไม่ส่งข้อมูลใดๆ
self.addEventListener('install', () => self.skipWaiting());
self.addEventListener('activate', (e) => e.waitUntil(self.clients.claim()));
self.addEventListener('fetch', (e) => {
  const u = new URL(e.request.url); if (u.origin !== self.location.origin || e.request.method !== 'GET') return;
  e.respondWith(fetch(e.request, { cache: 'no-cache' }).then((r) => {
    if (r.status === 0 || r.status === 304) return r;
    const h = new Headers(r.headers); h.set('Cross-Origin-Opener-Policy', 'same-origin'); h.set('Cross-Origin-Embedder-Policy', 'require-corp'); h.set('Cross-Origin-Resource-Policy', 'same-origin');
    return new Response(r.body, { status: r.status, statusText: r.statusText, headers: h });
  }));
});
