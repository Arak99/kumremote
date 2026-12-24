# หาวิธีกัน AI "ใส่ของที่ไม่มีในรูปเดิม" (แว่น): ทำหน้าเบลอ/ตาคล้ำหลายแบบ ให้ GFPGAN ซ่อม แล้วเทียบวิธีกันต่างๆ
import sys,cv2,numpy as np,requests,onnxruntime as ort
M,O=sys.argv[1:3]; UA={'User-Agent':'SameFaceTest/1.0 (https://github.com/Arak99/kumremote)'}
from pathlib import Path
src=(Path(__file__).parent/'identity.py').read_text(); P=eval(src[src.index('P=[')+2:src.index(']',src.index('P=['))+1])
T=np.float32([[192.98138,239.94708],[318.90277,240.1936],[256.63416,314.01935],[201.26117,371.41043],[313.08905,371.15118]])
g=ort.InferenceSession(M+'/gfpgan.onnx');gi=g.get_inputs()[0].name
det=cv2.FaceDetectorYN.create(M+'/yunet.onnx','',(320,320),0.7);rec=cv2.FaceRecognizerSF.create(M+'/sface.onnx','')
def face(im):
    det.setInputSize((im.shape[1],im.shape[0]));r=det.detect(im)[1];return None if r is None else max(r,key=lambda f:f[2]*f[3])
def gfp(a):
    y=g.run(None,{gi:(a[:,:,::-1].astype('f4')/127.5-1).transpose(2,0,1)[None]})[0][0];return np.clip((y.transpose(1,2,0)[:,:,::-1]+1)*127.5,0,255).astype('f4')
lp=lambda a,s:cv2.GaussianBlur(a,(0,0),s); Y=lambda a:a@np.float32([.114,.587,.299])
EY=((193,240),(319,240))
def bh(y,k=13): return cv2.morphologyEx(y.astype('f4'),cv2.MORPH_BLACKHAT,cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(k,k)))
def score(img):   # เส้นบางสีเข้มต่อเนื่องที่สันจมูก (คานแว่น) + ใต้ตา (ขอบล่าง)
    y=lp(Y(img),1.0); b=bh(y); br=np.median(b[222:264,240:272].max(0)); lo=[np.percentile(b[264:312,cx-32:cx+33].max(0),35) for cx,_ in EY]
    return float(br),float(max(lo)),float(min(lo))
def zone():   # ใต้ตา + สันจมูก (ไม่แตะผม/ขมับ)
    z=np.zeros((512,512),'f4')
    for cx,cy in EY: cv2.ellipse(z,(cx,cy+10),(62,60),0,0,360,1,-1)
    cv2.rectangle(z,(225,222),(287,268),1,-1); z[:221]=0
    for cx,cy in EY: cv2.ellipse(z,(cx,cy),(43,19),0,0,360,0,-1)
    return z
ZH=zone(); ZS=lp(ZH,5)
def last():
    z=np.zeros((512,512),'f4')
    for cx,cy in EY: cv2.ellipse(z,(cx,cy+6),(84,64),0,0,360,1,-1)
    cv2.rectangle(z,(80,215),(432,262),1,-1)
    for cx,cy in EY: cv2.ellipse(z,(cx,cy),(37,17),0,0,360,0,-1)
    return lp(z,5)
ZL=last()
def flat(I,k,both=False):
    m=np.ones((512,512),'f4')-ZH; m[:215]=0
    for cx,cy in EY: cv2.ellipse(m,(cx,cy),(56,30),0,0,360,0,-1)
    S=lp(I*m[...,None],22)/(lp(m,22)[...,None]+1e-3); d=S-I
    if not both: d=np.maximum(d,0)
    return I+d*ZS[...,None]*k
hit=lambda q:q[0]>9 or q[1]>24
bad=lambda q:max(q[0]/9,q[1]/24)
def evid(I,G,px):   # รูปเดิมมีเส้นแว่นชัดเท่าที่ควรเห็นถ้าใส่แว่นจริงไหม
    a=score(I);e=score(lp(G,.55*px)); return max(a[0]/max(e[0],1),a[1]/max(e[1],1))
SC=[];res={};rows=[];rng=np.random.default_rng(2)
GL=['Anthony Fauci','Katherine Johnson','Ruth Bader Ginsburg','Francis Collins','Clarence Thomas','Samuel Alito','Stephen Breyer','Harold Varmus','Steven Chu','Merrick Garland']
for n in P+GL:
  try:
    j=requests.get('https://en.wikipedia.org/w/api.php',params=dict(action='query',titles=n,prop='pageimages',piprop='thumbnail',pithumbsize=1000,format='json',redirects=1),headers=UA,timeout=30).json()
    im=cv2.imdecode(np.frombuffer(requests.get(list(j['query']['pages'].values())[0]['thumbnail']['source'],headers=UA,timeout=60).content,'u1'),1);f=face(im)
    if f is None: continue
    A,_=cv2.estimateAffinePartial2D(f[4:14].reshape(5,2),T,method=cv2.LMEDS);gt=cv2.warpAffine(im,A,(512,512),flags=cv2.INTER_AREA,borderMode=cv2.BORDER_REFLECT);f0=face(gt)
    if f0 is None: continue
    feat=lambda x:rec.feature(rec.alignCrop(np.clip(x,0,255).astype('u1'),f0));F=feat(gt)
    for mode in (('real',) if n in GL else ('plain','socket','ring')):
      for size in (56,90,140):
        b=gt.astype('f4').copy(); mk=np.zeros((512,512),'f4')
        for cx in (193,319):
            if mode=='socket': cv2.ellipse(mk,(cx,250),(48,36),0,0,360,1,-1)
            if mode=='ring': cv2.ellipse(mk,(cx,252),(50,40),0,0,360,1,7)
        if mode=='ring': cv2.line(mk,(243,244),(269,244),1,6)
        if mode in ('socket','ring'): b*=1-(.38 if mode=='socket' else .22)*lp(mk,9 if mode=='socket' else 3)[...,None]
        s=lp(cv2.resize(b,(size,size),interpolation=cv2.INTER_AREA),.8)+rng.normal(0,5,(size,size,3)); s=np.clip(s,0,255).astype('u1'); s=cv2.cvtColor(cv2.cvtColor(s,6),8)
        I=cv2.resize(s,(512,512),interpolation=cv2.INTER_CUBIC).astype('f4');G=gfp(I); dY=(Y(G)-Y(I))[...,None]
        px=512/size; sc=score(G); ev=evid(I,G,px); V={'t50':I+.5*dY}; D=dY; used='-'; best=None
        if hit(sc):
            for nm,k,bo in (('A',.7,False),('B',1.,False),('C',.7,True)):
                I2=flat(I,k,bo);G2=gfp(I2);q=score(G2);d2=(Y(G2)-Y(I2))[...,None]
                if best is None or bad(q)<bad(best[1]): best=(d2,q,nm,I2,G2)
                if not hit(q): break
            D,q,used,I2,G2=best
            if hit(q): D=D*(1-ZL[...,None]); used+='+ปิด'
            tl=[cv2.cvtColor(cv2.cvtColor(gt,6),8),I,G,I2,G2,V['t50'],I+.5*D,I+D]; R=[]
            for i,t in enumerate(tl):
                t=np.clip(t,0,255).astype('u1')[130:430,90:420].copy(); tx={1:'%d'%size,2:'%d/%d e%.2f'%(sc[0],sc[1],ev),4:'%d/%d %s'%(q[0],q[1],used.replace('ปิด','X'))}.get(i)
                if tx: cv2.putText(t,tx,(4,292),0,1.0,(0,0,255),3)
                R.append(t)
            rows.append((mode,np.hstack(R)))
        V['new50']=I+.5*D; SC.append((n,mode,size,'hit' if hit(sc) else '-',used,'ev %.2f'%ev))
        for k,x in V.items(): res.setdefault(k,{}).setdefault((mode,size),[]).append(float(rec.match(F,feat(x),0)))
    print(n,flush=True)
  except Exception as e: print('ERR',n,repr(e)[:200])
ks=sorted(next(iter(res.values())));print('%-9s'%'',*['%s%d'%(m[:4],s) for m,s in ks])
for k,v in res.items(): print('%-9s'%k,*['%8.3f'%np.mean(v[q]) for q in ks],' mean %.3f'%np.mean([np.mean(v[q]) for q in ks]))
for m in ('plain','socket','ring','real'):
    r=[x for q,x in rows if q==m]
    for i in range(0,len(r),8): cv2.imwrite(f'{O}/{m}_{i//8}.jpg',cv2.resize(np.vstack(r[i:i+8]),None,fx=.6,fy=.6,interpolation=cv2.INTER_AREA),[1,85])

for r in SC: print(*r)
