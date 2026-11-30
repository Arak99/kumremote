// สบายใจ (KumRemote) service worker v1.2
//   หน้าแอป/สคริปต์: โหลดจากเน็ตก่อนเสมอ (no-cache) จะได้เวอร์ชันใหม่ทันทีหลังอัปเดต ถ้าไม่มีเน็ตค่อยใช้ที่เก็บไว้
//   1.2 (30/11/2026, แอป v2.41): ภาพ/ฟอนต์ในโฟลเดอร์ sakura/ และไอคอน ใช้ที่เก็บในมือถือก่อน (ชื่อไฟล์มีเลขเวอร์ชัน เปลี่ยนเมื่อไหร่ชื่อก็เปลี่ยน)
//       → รีเฟรชแล้วภาพพื้นขึ้นทันที ไม่เห็นพื้นม่วงเปล่าแวบ
const CACHE = 'kumremote-v2.43';
const STATIC = /\/sakura\/.+\.(jpg|png|woff2)$|\/icon-[^/]+\.png$/;
self.addEventListener('install', (e) => { self.skipWaiting(); });
self.addEventListener('activate', (e) => { e.waitUntil(caches.keys().then((ks) => Promise.all(ks.filter((k) => k !== CACHE).map((k) => caches.delete(k)))).then(() => self.clients.claim())); });   // ลบที่เก็บของเวอร์ชันเก่า
self.addEventListener('fetch', (e) => {
  const url = new URL(e.request.url);
  if (e.request.method !== 'GET' || url.origin !== self.location.origin) return;
  if (STATIC.test(url.pathname)) {
    e.respondWith(caches.match(e.request, { ignoreSearch: true }).then((hit) => hit || fetch(e.request).then((res) => {
      if (res.ok) { const copy = res.clone(); caches.open(CACHE).then((c) => c.put(e.request, copy)).catch(() => {}); }
      return res;
    })));
    return;
  }
  e.respondWith(
    fetch(e.request, { cache: 'no-cache' }).then((res) => {
      const copy = res.clone();
      caches.open(CACHE).then((c) => c.put(e.request, copy)).catch(() => {});
      return res;
    }).catch(() => caches.match(e.request, { ignoreSearch: true }))
  );
});
