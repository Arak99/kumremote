// ทดสอบของจริงทั้งเส้นทาง: โหลดตัวช่วยจาก Hugging Face ในเบราว์เซอร์จริง แล้วฟื้นฟูรูปจริง: node real.mjs <url> <โฟลเดอร์รูป> <out> <cpu|gpu>
import {chromium} from 'playwright';import fs from 'fs';import path from 'path';
const [url,dir,out,ep]=process.argv.slice(2);fs.mkdirSync(out,{recursive:true});const L=[];const log=s=>{console.log(s);L.push(s);fs.writeFileSync(out+'/log.txt',L.join('\n'))};
const b=await chromium.launchPersistentContext('/tmp/sfprofile',{channel:'chrome',headless:true,acceptDownloads:true,viewport:{width:1366,height:768},locale:'th-TH',args:['--enable-unsafe-webgpu',...(process.env.CHROME_FLAGS||'').split(' ').filter(Boolean)]});
const p=await b.newPage();p.setDefaultTimeout(0);p.on('console',m=>log('  ['+m.type()+'] '+m.text().slice(0,400)));p.on('pageerror',e=>log('  PAGEERR '+e));
await p.goto(url+'?ep='+ep);await p.waitForFunction('window.__ready');log('chrome '+b.browser()?.version()+' coi='+await p.evaluate('crossOriginIsolated')+' gpu='+JSON.stringify(await p.evaluate(async()=>{const a=await navigator.gpu?.requestAdapter();return a?{v:a.info?.vendor,a:a.info?.architecture,fb:a.info?.isFallbackAdapter}:null})));
let bad=0;
for(const f of fs.readdirSync(dir).sort()){const n=path.parse(f).name;const t0=Date.now();await p.evaluate(()=>{window.__times=null});await p.setInputFiles('#file',path.join(dir,f));await p.waitForSelector('#pic:not([hidden])');await p.waitForTimeout(300);await p.click('#mainBtn');
 await p.waitForFunction(()=>window.__times||document.getElementById('status').className.includes('bad'));
 log(`${n}: ${Math.round((Date.now()-t0)/1000)}s ${JSON.stringify(await p.evaluate('window.__times'))} | ${await p.textContent('#status')} | ${(await p.$$eval('.steps small',x=>x.map(e=>e.textContent))).join(' / ')}`);
 if(!await p.evaluate('window.__times')){bad++;await p.screenshot({path:`${out}/${n}_fail.png`});continue}
 await p.waitForTimeout(500);await p.screenshot({path:`${out}/${n}_screen.png`});const [d]=await Promise.all([p.waitForEvent('download'),p.click('#mainBtn')]);await d.saveAs(`${out}/${n}_out.jpg`);
 const faces=(await p.$$('.vw.f')).length;
 if(faces&&n!=='g'){await p.click('.vw.f');await p.evaluate(()=>{document.getElementById('adv').open=true;document.querySelector('.panel').scrollTop=9999});await p.waitForTimeout(300);await p.screenshot({path:`${out}/${n}_face.png`});
  if(n==='c'){log('  กดเอาแว่นออกเอง: ก่อน='+await p.isChecked('#glass'));const t=Date.now();await p.click('#glass');await p.waitForFunction(()=>!document.getElementById('mainBtn').disabled);log('  หลัง='+await p.isChecked('#glass')+' '+(Date.now()-t)+'ms | '+await p.textContent('#status'))}
  if(n==='b'||n==='w0'){await p.click('.sz:nth-of-type(3)');const t=Date.now();const g=p.waitForEvent('download');await p.click('#mainBtn');const e=await g;await e.saveAs(`${out}/${n}_4K.jpg`);log('  4K '+(Date.now()-t)+'ms '+e.suggestedFilename())}
  await p.click('.vr[data-v="100"]');await p.waitForTimeout(400);await p.screenshot({path:`${out}/${n}_face100.png`})}}
log(bad?'FAIL '+bad:'ALL OK');await b.close();process.exit(bad?1:0);
