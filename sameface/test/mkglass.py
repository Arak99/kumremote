# สร้างรูปทดสอบที่ทำให้ AI เผลอวาดแว่น (คนไม่ใส่แว่น + เงารอบตา) และคนใส่แว่นจริง: mkglass.py <โมเดล> <โฟลเดอร์รูป>
import sys,cv2,numpy as np,requests
M,O=sys.argv[1:3];UA={'User-Agent':'SameFaceTest/1.0 (https://github.com/Arak99/kumremote)'}
T=np.float32([[192.98138,239.94708],[318.90277,240.1936],[256.63416,314.01935],[201.26117,371.41043],[313.08905,371.15118]])+194
det=cv2.FaceDetectorYN.create(M,'',(320,320),0.7);rng=np.random.default_rng(3);lp=lambda a,s:cv2.GaussianBlur(a,(0,0),s)
for k,(n,ring) in enumerate([('Naoko Yamazaki',1),('Ellen Ochoa',1),('Eileen Collins',1),('Kalpana Chawla',2),('Katherine Johnson',0)]):
    j=requests.get('https://en.wikipedia.org/w/api.php',params=dict(action='query',titles=n,prop='pageimages',piprop='thumbnail',pithumbsize=1000,format='json',redirects=1),headers=UA,timeout=30).json()
    im=cv2.imdecode(np.frombuffer(requests.get(list(j['query']['pages'].values())[0]['thumbnail']['source'],headers=UA,timeout=60).content,'u1'),1)
    det.setInputSize((im.shape[1],im.shape[0]));f=max(det.detect(im)[1],key=lambda f:f[2]*f[3]);A,_=cv2.estimateAffinePartial2D(f[4:14].reshape(5,2),T,method=cv2.LMEDS)
    b=cv2.warpAffine(im,A,(900,900),flags=cv2.INTER_AREA,borderMode=cv2.BORDER_REFLECT).astype('f4');mk=np.zeros((900,900),'f4')
    for cx in (387,513):
        if ring==1: cv2.ellipse(mk,(cx,446),(50,40),0,0,360,1,7)
        if ring==2: cv2.ellipse(mk,(cx,444),(48,36),0,0,360,1,-1)
    if ring==1: cv2.line(mk,(437,438),(463,438),1,6)
    if ring: b*=1-(.22 if ring==1 else .38)*lp(mk,3 if ring==1 else 9)[...,None]
    s=158 if ring<2 else 100
    b=lp(cv2.resize(b,(s,s),interpolation=cv2.INTER_AREA),.8)+rng.normal(0,5,(s,s,3));b=np.clip(b,0,255).astype('u1');cv2.imwrite(f'{O}/w{k}.png',cv2.cvtColor(b,6))
