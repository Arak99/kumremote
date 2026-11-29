import subprocess,sys,cv2,numpy as np,random,string
ok=0;bad=0
tests=["SBJMIC1;0123456789abcdef;"+"a"*32+";47821;192.168.1.121,192.168.42.10;RUBY-PC","hi","x"*10,"ทดสอบ ไมค์มือถือ","A"*100,"B"*180, "C"*213]
for i in range(20): tests.append(''.join(random.choice(string.ascii_letters+';,.:') for _ in range(random.randint(1,200))))
det=cv2.QRCodeDetector()
for t in tests:
    out=subprocess.run(["mono","/tmp/qrdump.exe",t],capture_output=True,text=True).stdout.split()
    n=len(out); img=np.full(((n+8)*8,(n+8)*8),255,np.uint8)
    for y,r in enumerate(out):
        for x,c in enumerate(r):
            if c=='1': img[(y+4)*8:(y+5)*8,(x+4)*8:(x+5)*8]=0
    d,_,_=det.detectAndDecode(img)
    if d==t: ok+=1
    else: bad+=1; print("FAIL",n,repr(t[:40]),repr(d[:40]))
print("qr ok",ok,"bad",bad)
