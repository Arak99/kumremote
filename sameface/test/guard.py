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
def guard(I,G,sg,t0,t1,close):   # ตรงไหนที่ AI เปลี่ยนความสว่าง "ในระดับที่รูปเดิมมองเห็นได้" มากเกินไป = ของที่เติมเอง → ใช้รูปเดิม
    d=Y(G)-Y(I); d=d-lp(d,40); m=np.abs(lp(d,sg)); w=np.clip((m-t0)/(t1-t0),0,1)
    if close: w=cv2.dilate(w,np.ones((close,close)))
    w=lp(w.astype('f4'),3); return np.clip(1-w,0,1)
res={};rows=[];rng=np.random.default_rng(2)
for n in P:
  try:
    j=requests.get('https://en.wikipedia.org/w/api.php',params=dict(action='query',titles=n,prop='pageimages',piprop='thumbnail',pithumbsize=1000,format='json',redirects=1),headers=UA,timeout=30).json()
    im=cv2.imdecode(np.frombuffer(requests.get(list(j['query']['pages'].values())[0]['thumbnail']['source'],headers=UA,timeout=60).content,'u1'),1);f=face(im)
    if f is None: continue
    A,_=cv2.estimateAffinePartial2D(f[4:14].reshape(5,2),T,method=cv2.LMEDS);gt=cv2.warpAffine(im,A,(512,512),flags=cv2.INTER_AREA,borderMode=cv2.BORDER_REFLECT);f0=face(gt)
    if f0 is None: continue
    feat=lambda x:rec.feature(rec.alignCrop(np.clip(x,0,255).astype('u1'),f0));F=feat(gt)
    for mode in ('plain','socket','ring'):
      for size in (56,90,140):
        b=gt.astype('f4').copy(); mk=np.zeros((512,512),'f4')
        for cx in (193,319):
            if mode=='socket': cv2.ellipse(mk,(cx,250),(48,36),0,0,360,1,-1)
            if mode=='ring': cv2.ellipse(mk,(cx,252),(50,40),0,0,360,1,7)
        if mode=='ring': cv2.line(mk,(243,244),(269,244),1,6)
        if mode!='plain': b*=1-(.38 if mode=='socket' else .22)*lp(mk,9 if mode=='socket' else 3)[...,None]
        s=lp(cv2.resize(b,(size,size),interpolation=cv2.INTER_AREA),.8)+rng.normal(0,5,(size,size,3)); s=np.clip(s,0,255).astype('u1'); s=cv2.cvtColor(cv2.cvtColor(s,6),8)
        I=cv2.resize(s,(512,512),interpolation=cv2.INTER_CUBIC).astype('f4');G=gfp(I); dY=(Y(G)-Y(I))[...,None]
        V={'orig':I,'t50':I+.5*dY,'t100':I+dY}; tile=[cv2.cvtColor(cv2.cvtColor(gt,6),8),I,V['t50'],V['t100']]
        px=512/size
        for nm,(k,a,c,cl) in {'g1':(.8,10,22,0),'g2':(.8,7,16,9),'g3':(1.3,6,14,9)}.items():
            w=guard(I,G,max(2,k*px),a,c,cl)[...,None]; V[nm+'_50']=I+.5*w*dY; V[nm+'_100']=I+w*dY; tile+=[V[nm+'_100']] if nm!='g2' else [V[nm+'_50'],V[nm+'_100']]
            res.setdefault(nm+'_keep',{}).setdefault((mode,size),[]).append(float(w[150:400,120:392].mean()))
        for k,x in V.items(): res.setdefault(k,{}).setdefault((mode,size),[]).append(float(rec.match(F,feat(x),0)))
        if size==90 or (size==56 and mode=='socket'): rows.append((mode,np.hstack([np.clip(t,0,255).astype('u1')[130:430,90:420] for t in tile])))
    print(n,flush=True)
  except Exception as e: print('ERR',n,repr(e)[:200])
ks=sorted(next(iter(res.values())));print('%-9s'%'',*['%s%d'%(m[:4],s) for m,s in ks])
for k,v in res.items(): print('%-9s'%k,*['%8.3f'%np.mean(v[q]) for q in ks],' mean %.3f'%np.mean([np.mean(v[q]) for q in ks]))
for m in ('plain','socket','ring'):
    r=[x for q,x in rows if q==m]
    for i in range(0,len(r),8): cv2.imwrite(f'{O}/{m}_{i//8}.jpg',cv2.resize(np.vstack(r[i:i+8]),None,fx=.6,fy=.6,interpolation=cv2.INTER_AREA),[1,85])
