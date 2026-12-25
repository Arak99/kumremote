import math,cairosvg
from shapely.geometry import Point,Polygon,LineString,box
from shapely import affinity as A
O=(54,54)
def rr(x,y,w,h,r): return box(x+r,y+r,x+w-r,y+h-r).buffer(r,quad_segs=24)
def rot(g,a,c): return A.rotate(g,a,origin=c)
v=lambda g:rot(g,9,(64,60)); p=lambda g:rot(g,-9,(44,50))
card=v(rr(50,48.5,30,24,5)); gap=v(rr(47.4,45.9,35.2,29.2,7.6))
x,y,w,h=28,37.5,31,25
frame=rr(x,y,w,h,5); mt=Polygon([(x-2,y+h+2),(x-2,y+h*.78),(x+w*.33,y+h*.42),(x+w*.58,y+h*.72),(x+w*.72,y+h*.58),(x+w+2,y+h*.88),(x+w+2,y+h+2)]).intersection(frame)
sun=Point(x+w*.7,y+h*.27).buffer(w*.105,quad_segs=16)
photo=p(frame).difference(gap); mt=p(mt).difference(gap); sun=p(sun).difference(gap)
s=1.2; pl=v(A.translate(A.scale(Polygon([(-3.6,-5.4),(-3.6,5.4),(5.4,0)]),s,s,origin=(0,0)),64.2,60.5).buffer(.9*s,quad_segs=12))
def arc(a,b,r=28,wd=4.4):
    P=lambda t,q=r:(54+q*math.cos(math.radians(t)),54+q*math.sin(math.radians(t)))
    l=LineString([P(a+(b-a)*i/60) for i in range(61)]).buffer(wd/2,cap_style='flat').union(Point(P(a)).buffer(wd/2,quad_segs=16)); H=wd*1.35; t=math.radians(b); X,Y=P(b)
    n=(math.cos(t),math.sin(t)); g=(-math.sin(t),math.cos(t))
    return l.union(Polygon([(X+n[0]*H,Y+n[1]*H),(X-n[0]*H,Y-n[1]*H),(X+g[0]*H*1.5,Y+g[1]*H*1.5)]).buffer(.8,quad_segs=8))
arrows=[arc(228,316),arc(66,136)]
def d(g):
    out=''
    for q in (g.geoms if hasattr(g,'geoms') else [g]):
        if q.area<.3: continue
        for ring in [q.exterior,*q.interiors]: c=list(ring.simplify(.015).coords)[:-1]; out+='M'+'L'.join(f'{a:.2f},{b:.2f}' for a,b in c)+'Z'
    return out
L=[(photo,'#FFFFFF'),(mt,'#4B2BB8'),(sun,'#FFC21A')]+[(a,'#FFFFFF') for a in arrows]+[(card,'#FFC21A'),(pl,'#2A1770')]
R=''+__import__('os').path.dirname(__import__('os').path.dirname(__import__('os').path.abspath(__file__)))+'/app/src/main/res/drawable/'
open(R+'ic_fg.xml','w').write('<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n    <!-- การ์ดรูปถ่ายกับการ์ดวิดีโอในวงหมุน (สร้างจาก tools/icon.py) -->\n'+''.join(f'    <path android:fillColor="{c}" android:pathData="{d(g)}"/>\n' for g,c in L)+'</vector>\n')
open(R+'ic_bg.xml','w').write('<shape xmlns:android="http://schemas.android.com/apk/res/android"><gradient android:angle="315" android:startColor="#4F7BFF" android:endColor="#7A3FF0" /></shape>\n')
far=max(math.dist((54,54),q) for g,_ in L for pp in (g.geoms if hasattr(g,'geoms') else [g]) for q in pp.exterior.coords); print('ไกลสุดจากกลาง',round(far,1),'(วงกลมตัดที่ 36)')
G='<linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#4F7BFF"/><stop offset="1" stop-color="#7A3FF0"/></linearGradient>'
B=''.join(f'<path fill="{c}" d="{d(g)}"/>' for g,c in L)
open('/tmp/final.svg','w').write(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 18 72 72" width="512" height="512">{G}<rect x="18" y="18" width="72" height="72" rx="17" fill="url(#g)"/>{B}</svg>')
cairosvg.svg2png(url='/tmp/final.svg',write_to='/tmp/freeturn_icon.png')
