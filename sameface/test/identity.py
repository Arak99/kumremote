# วัดว่า "หน้ายังเป็นคนเดิม" แค่ไหน: เอารูปหน้าชัด (รูปทางการ NASA) มาทำให้เบลอ แล้วซ่อม แล้วเทียบกับรูปจริงด้วยตัวจำหน้า SFace
import sys,os,io,json,cv2,numpy as np,requests,onnxruntime as ort
M,O=sys.argv[1:3]; UA={'User-Agent':'SameFaceTest/1.0 (https://github.com/Arak99/kumremote)'}
P=["Akihiko Hoshide","Soichi Noguchi","Koichi Wakata","Naoko Yamazaki","Kimiya Yui","Norishige Kanai","Eileen Collins","Jessica Watkins","Victor J. Glover","Sunita Williams","Kalpana Chawla","Ellen Ochoa","Edward Lu","Leroy Chiao","Christina Koch","Daniel M. Tani"]
T=np.float32([[192.98138,239.94708],[318.90277,240.1936],[256.63416,314.01935],[201.26117,371.41043],[313.08905,371.15118]])
g=ort.InferenceSession(M+'/gfpgan.onnx'); gi=g.get_inputs()[0].name
e=ort.InferenceSession(M+'/esr_dn50.onnx'); ei=e.get_inputs()[0].name
det=cv2.FaceDetectorYN.create(M+'/yunet.onnx','',(320,320),0.7); rec=cv2.FaceRecognizerSF.create(M+'/sface.onnx','')
def face(im):
    det.setInputSize((im.shape[1],im.shape[0])); r=det.detect(im)[1]
    return None if r is None else max(r,key=lambda f:f[2]*f[3])
def gfp(a): 
    x=(a[:,:,::-1].astype('f4')/127.5-1).transpose(2,0,1)[None]; y=g.run(None,{gi:x})[0][0]; return np.clip((y.transpose(1,2,0)[:,:,::-1]+1)*127.5,0,255).astype('f4')
def esr(a): 
    x=(a[:,:,::-1].astype('f4')/255).transpose(2,0,1)[None]; y=e.run(None,{ei:x})[0][0]; return np.clip(y.transpose(1,2,0)[:,:,::-1]*255,0,255).astype('f4')
lp=lambda a,s:cv2.GaussianBlur(a,(0,0),s)
res={}; rows={}
rng=np.random.default_rng(1)
for n in P:
    try:
        j=requests.get('https://en.wikipedia.org/w/api.php',params=dict(action='query',titles=n,prop='pageimages',piprop='thumbnail',pithumbsize=1000,format='json',redirects=1),headers=UA,timeout=30).json()
        u=list(j['query']['pages'].values())[0]['thumbnail']['source']; im=cv2.imdecode(np.frombuffer(requests.get(u,headers=UA,timeout=60).content,'u1'),1)
        f=face(im)
        if f is None: print('noface',n); continue
        A,_=cv2.estimateAffinePartial2D(f[4:14].reshape(5,2),T,method=cv2.LMEDS); gt=cv2.warpAffine(im,A,(512,512),flags=cv2.INTER_AREA,borderMode=cv2.BORDER_REFLECT)
        f0=face(gt)
        if f0 is None: continue
        feat=lambda x:rec.feature(rec.alignCrop(np.clip(x,0,255).astype('u1'),f0))
        F=feat(gt); print(n,im.shape,'eye px',round(float(np.hypot(*(f[4:6]-f[6:8])))),flush=True)
        for size in (48,72,112,176):   # ขนาดหน้าในรูปเก่า (พิกเซลของกรอบ 512)
            s=cv2.resize(gt,(size,size),interpolation=cv2.INTER_AREA).astype('f4'); s=lp(s,0.7)+rng.normal(0,6,s.shape); gray=(size in(72,176))
            s=np.clip(s,0,255).astype('u1')
            if gray: s=cv2.cvtColor(cv2.cvtColor(s,cv2.COLOR_BGR2GRAY),cv2.COLOR_GRAY2BGR)
            s=cv2.imdecode(cv2.imencode('.jpg',s,[1,82])[1],1)
            I=cv2.resize(s,(512,512),interpolation=cv2.INTER_CUBIC).astype('f4'); G=gfp(I); E=cv2.resize(esr(s),(512,512),interpolation=cv2.INTER_AREA)
            V={'original':I,'esr':E,'gfpgan100':G}
            for a in (.2,.35,.5,.65,.8): V[f'mix{int(a*100)}']=I+a*(G-I); V[f'emix{int(a*100)}']=E+a*(G-E)
            for sg in (4,8,16,32):
                for k in (.5,.75,1.): V[f'freq s{sg} k{int(k*100)}']=I+k*((G-lp(G,sg))-(I-lp(I,sg)))
            for kk,x in V.items(): res.setdefault(kk,{}).setdefault(size,[]).append(float(rec.match(F,feat(x),0)))
            if size in (72,112): rows.setdefault(size,[]).append(np.hstack([np.clip(x,0,255).astype('u1')[60:480,90:420] for x in (gt,I,E,V['freq s8 k100'],V['freq s16 k100'],V['mix50'],G)]))
    except Exception as ex: print('ERR',n,repr(ex)[:200])
sz=(48,72,112,176); print('\n%-14s'%'cosine↑',*['%7d'%s for s in sz],'   mean  worst')
for k,v in sorted(res.items(),key=lambda t:-np.mean([np.mean(t[1][s]) for s in sz])):
    print('%-14s'%k,*['%7.3f'%np.mean(v[s]) for s in sz],'%7.3f'%np.mean([np.mean(v[s]) for s in sz]),'%6.3f'%min(min(v[s]) for s in sz))
json.dump(res,open(O+'/identity.json','w'))
for s,r in rows.items(): cv2.imwrite(f'{O}/faces_{s}.jpg',np.vstack(r[:8]),[1,85])
