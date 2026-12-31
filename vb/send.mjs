#!/usr/bin/env node
// Sends one release note, sealed so that only its reader can open it. Needs only Node and git push access to this repository.
// node vb/send.mjs <id> <version> --th "..." --th "..." --en "..." --short-th "..." --short-en "..." [--date YYYY-MM-DD] [--dry]
import {randomBytes,createCipheriv,publicEncrypt,constants} from 'node:crypto';import {gzipSync} from 'node:zlib';
import {execFileSync} from 'node:child_process';import {mkdtempSync,appendFileSync,rmSync} from 'node:fs';import {tmpdir} from 'node:os';import {join,dirname} from 'node:path';import {fileURLToPath} from 'node:url';
const LOCK=`-----BEGIN PUBLIC KEY-----
MIIBojANBgkqhkiG9w0BAQEFAAOCAY8AMIIBigKCAYEAmBqgHKdau7BSzrsEkf16
IjznPzXItAX7iRc7zYOXqazNAXU9flz7AclZG5WlQYnY6RG1gxQ1Ap9raIXNGD0w
h28kf5rVjhwJPFpFbqjV2Uglah7cReSJZ6w+JpsvumB0e9z32pP+ay9Jj/Io8Mm+
MN8k4WFVLmMoO56Pnsruex+jwW2vdvS9c5uqgrGx2Xqz7QatC9ih/lM9DE2jE9mP
ElAmUF707F85PjFD8M0DNHvPyUmPlu89HCzYFJTql9uhFiBydvQTGX1GBbC19rJu
rDRl6mqFmkjPRahdAktnuvrp4yVa8sBMZwhk4oxNIqjCNjPjzZZwEwp0G+hZ4rVX
xicx/arTYD7eQnAD0jTiHjzFyHRZHhECPqDHvrcprHuZ6f7G8LxolkGZ1ves98Av
NF4MJ6DW97ZxDP/MxOQd4dGwHsi+OOH6BSlYxBt8GaCvp0xrBqnHF/SqBF7oEkkL
tOjZudz48OBYBnptQd6nHIaCKIukKR4yE21YZBNQtyQRAgMBAAE=
-----END PUBLIC KEY-----`;
const o={th:[],en:[],'short-th':'','short-en':''},rest=[],stop=m=>{console.error(m);process.exit(1)};
for(let a=process.argv.slice(2),i=0;i<a.length;i++){if(!a[i].startsWith('--')){rest.push(a[i]);continue}const k=a[i].slice(2);if(k==='dry'){o.dry=true;continue}if(!['th','en','short-th','short-en','date','repo'].includes(k)||a[i+1]===undefined)stop('unknown or empty option '+a[i]);const v=a[++i];if(Array.isArray(o[k]))o[k].push(v);else o[k]=v}
const [app,v]=rest,date=o.date||new Date(Date.now()+7*36e5).toISOString().slice(0,10),x={app,v,date,short:{th:o['short-th'],en:o['short-en']},full:{th:o.th,en:o.en}};
if(rest.length!==2||!/^[a-z0-9-]{1,40}$/.test(app)||!/^\d{1,4}(\.\d{1,4}){1,3}$/.test(v))stop('give an id and a version like 2.19');
if(!/^20\d\d-\d\d-\d\d$/.test(date)||isNaN(Date.parse(date))||Date.parse(date)>Date.now()+2*864e5)stop('date like 2026-12-31, not in the future');
if(!o.th.length||!o['short-th'])stop('--th and --short-th are needed');
if([o.th,o.en].some(l=>l.length>40||l.some(t=>!t.trim()||t.length>1500))||[o['short-th'],o['short-en']].some(t=>t.length>300))stop('at most 40 lines of 1500 letters, short text 300');
const key=randomBytes(32),n=randomBytes(12),c=createCipheriv('aes-256-gcm',key,n),z=gzipSync(JSON.stringify(x),{level:9});
const line=Buffer.concat([publicEncrypt({key:LOCK,padding:constants.RSA_PKCS1_OAEP_PADDING,oaepHash:'sha256'},key),n,c.update(z),c.final(),c.getAuthTag()]).toString('base64');
if(line.length>24000)stop('too long, shorten the text');
if(o.dry){console.log('ready, not sent:',app,v,date);process.exit()}
const git=(d,...a)=>execFileSync('git',a,{cwd:d,encoding:'utf8',stdio:['ignore','pipe','pipe']}).trim(),here=dirname(fileURLToPath(import.meta.url));
const url=o.repo||git(here,'remote','get-url','origin');let why='',sent=false;
for(let i=0;i<5&&!sent;i++){const d=mkdtempSync(join(tmpdir(),'send-'));
 try{git(tmpdir(),'clone','-q','--depth','1','--filter=blob:none','--sparse',url,d);git(d,'sparse-checkout','set','vb');appendFileSync(join(d,'vb/in.txt'),line+'\n');git(d,'add','vb/in.txt');
  if(git(d,'diff','--cached','--name-only')!=='vb/in.txt')throw Error('something else would go with it');
  git(d,'-c','user.name=Claude','-c','user.email=noreply@anthropic.com','commit','-qm','vb: update data');git(d,'push','-q','origin','HEAD:main');sent=true}
 catch(e){why=String(e.stderr||e.message);if(!/rejected|fetch first|non-fast-forward/.test(why))break}
 finally{rmSync(d,{recursive:true,force:true})}}
if(sent)console.log('sent',app,v);else stop('not sent: '+why.trim()+'\nThe release itself is not affected. Say so in the report.');
