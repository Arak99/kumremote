// เซิร์ฟเวอร์ทดสอบ: node serve.mjs <root> <port> [coi]
import http from 'http';import fs from 'fs';import path from 'path';
const [rt,port,coi]=process.argv.slice(2),root=path.resolve(rt);const T={html:'text/html; charset=utf-8',js:'text/javascript',mjs:'text/javascript',css:'text/css',wasm:'application/wasm',json:'application/json',png:'image/png',jpg:'image/jpeg',svg:'image/svg+xml',woff2:'font/woff2',onnx:'application/octet-stream',webmanifest:'application/manifest+json',txt:'text/plain; charset=utf-8',md:'text/plain; charset=utf-8'};
http.createServer((q,r)=>{let p=path.join(root,decodeURIComponent(new URL(q.url,'http://x').pathname));if(!p.startsWith(root)){r.writeHead(403).end();return}
if(fs.existsSync(p)&&fs.statSync(p).isDirectory())p+='/index.html';if(!fs.existsSync(p)){r.writeHead(404).end();return}
const st=fs.statSync(p),h={'content-type':T[p.split('.').pop()]||'application/octet-stream','access-control-allow-origin':'*','accept-ranges':'bytes','cache-control':'no-cache'};
if(coi){h['cross-origin-opener-policy']='same-origin';h['cross-origin-embedder-policy']='require-corp';h['cross-origin-resource-policy']='cross-origin'}
const m=/bytes=(\d+)-(\d*)/.exec(q.headers.range||'');if(m){const a=+m[1],b=m[2]?+m[2]:st.size-1;h['content-range']=`bytes ${a}-${b}/${st.size}`;h['content-length']=b-a+1;r.writeHead(206,h);fs.createReadStream(p,{start:a,end:b}).pipe(r);return}
h['content-length']=st.size;r.writeHead(200,h);fs.createReadStream(p).pipe(r)}).listen(+port,()=>console.log('up',port));
