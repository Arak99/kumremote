import {chromium} from 'playwright';import fs from 'fs';
const url=process.argv[2],outf=process.argv[3];const flags=(process.env.CHROME_FLAGS||'').split(' ').filter(Boolean);
const b=await chromium.launch({channel:'chrome',headless:true,args:['--enable-unsafe-webgpu',...flags]});const p=await b.newPage();p.setDefaultTimeout(0);
p.on('console',m=>{const t=m.text();if(m.type()==='error')log('  console:'+t.slice(0,300))});
const L=[];const log=s=>{console.log(s);L.push(s);fs.writeFileSync(outf,L.join('\n'))};
await p.goto(url);await p.waitForFunction('window.ready');log('chrome '+b.version()+' coi='+await p.evaluate('crossOriginIsolated')+' cores='+await p.evaluate('navigator.hardwareConcurrency')+' gpu='+JSON.stringify(await p.evaluate('gpu()')));
const M=[['yunet.onnx',{input:['img',[1,3,640,640],0,255]}],['esr_general.onnx',{INPUT:['img',[1,3,192,192],0,1]}],['esr_plus.onnx',{INPUT:['img',[1,3,128,128],0,1]}],['scratch.onnx',{input:['img',[1,1,512,512],-1,1]}],
['lama.onnx',{image:['img',[1,3,512,512],0,1],mask:['mask',[1,1,512,512]]}],['lama_web256.onnx',{image:['img',[1,3,256,256],0,1],mask:['mask',[1,1,256,256]]}],['gfpgan.onnx',{input:['img',[1,3,512,512],-1,1]}]];
import {execSync} from 'child_process';
const names=JSON.parse(fs.readFileSync(process.argv[4]));
for(const [f,feeds] of M){const nf={};const ks=Object.keys(feeds);names[f].forEach((n,i)=>nf[n]=feeds[n]||feeds[ks[i]]);
 for(const ep of ['wasm','webgpu']){const r=await Promise.race([p.evaluate(([f,x,e])=>probe(f,x,e),[f,nf,ep]).catch(e=>({ep,err:'page:'+String(e).slice(0,200)})),new Promise(r=>setTimeout(()=>r({ep,err:'timeout 15m'}),900000))]);log(f+' '+JSON.stringify(r))}}
await b.close();
