// เว็บจำลองสำหรับทดสอบอัปเดต: node serve.mjs <โฟลเดอร์> <พอร์ต>
import http from 'node:http'; import fs from 'node:fs'; import path from 'node:path';
const [dir, port] = process.argv.slice(2);
http.createServer((q, s) => { const f = path.join(dir, decodeURIComponent(q.url.split('?')[0])); if (fs.existsSync(f) && fs.statSync(f).isFile()) fs.createReadStream(f).pipe(s); else { s.writeHead(404); s.end(); } }).listen(+port, '127.0.0.1');
