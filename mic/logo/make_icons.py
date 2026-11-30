# โลโก้ PhoneMic v1.9 — สร้างไอคอนทุกขนาดจากแบบเดียว: python3 mic/logo/make_icons.py (ต้องมี rsvg-convert + Pillow)
# ไอคอน Android 8+ (res/drawable/ic_launcher_fg.xml, ic_stat_mic.xml) และโลโก้ในโปรแกรมคอม (pc/src/Ui.cs MicGlyph) วาดแบบเดียวกันด้วยโค้ด
import subprocess, math
from PIL import Image
# สีตามสถานะ: (บนซ้าย, ล่างขวา)
PAL = {'on': ('#22C55E', '#0E7490'), 'pause': ('#FBBF24', '#C2410C'), 'idle': ('#B4BAC4', '#5B6372')}
def body(c1, c2, shadow=True):
    W = 'stroke="#fff" stroke-linecap="round" fill="none"'
    sh = '<rect x="25.5" y="15" width="40" height="76" rx="11" fill="#000" opacity=".16" filter="url(#b)"/>' if shadow else ''
    return f'''<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="{c1}"/><stop offset="1" stop-color="{c2}"/></linearGradient>
<linearGradient id="sh" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#fff" stop-opacity=".22"/><stop offset=".55" stop-color="#fff" stop-opacity="0"/></linearGradient>
<filter id="b" x="-20%" y="-20%" width="140%" height="140%"><feGaussianBlur stdDeviation="2"/></filter></defs>
<rect width="100" height="100" rx="24" fill="url(#g)"/><rect width="100" height="100" rx="24" fill="url(#sh)"/>
{sh}<rect x="24" y="12" width="40" height="76" rx="11" fill="#fff"/>
<rect x="37.5" y="27" width="13" height="25" rx="6.5" fill="{c2}"/>
<path d="M34 44 a10 10 0 0 0 20 0" stroke="{c2}" stroke-linecap="round" fill="none" stroke-width="4.5"/>
<path d="M44 54 v7" stroke="{c2}" stroke-linecap="round" stroke-width="4.5"/>
<rect x="38" y="77" width="12" height="3.5" rx="1.75" fill="{c2}" opacity=".45"/>
<path d="M72 38 a15 15 0 0 1 0 24" {W} stroke-width="5.5"/>
<path d="M80 30 a26 26 0 0 1 0 40" {W} stroke-width="5.5" opacity=".7"/>'''
def svg(state='on', shadow=True):
    c1, c2 = PAL[state]
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="100" height="100" viewBox="0 0 100 100">{body(c1,c2,shadow)}</svg>'
def png(out, size, state='on'):
    open('/tmp/_phonemic_icon.svg', 'w').write(svg(state, size >= 48))
    subprocess.run(['rsvg-convert', '-w', str(size), '-h', str(size), '/tmp/_phonemic_icon.svg', '-o', out], check=True)
if __name__ == '__main__':
    import os
    M = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    open(M + '/logo/PhoneMic_logo.svg', 'w').write(svg())
    png(M + '/icon-192.png', 192); png(M + '/logo/PhoneMic_logo_512.png', 512)
    sizes = [16, 20, 24, 32, 40, 48, 64, 128, 256]; ims = []
    for sz in sizes: png('/tmp/_pm%d.png' % sz, sz); ims.append(Image.open('/tmp/_pm%d.png' % sz).convert('RGBA'))
    ims[-1].save(M + '/pc/app.ico', format='ICO', sizes=[(sz, sz) for sz in sizes], append_images=ims[:-1])
    res = M + '/android/app/src/main/res'
    for d, sz in {'mdpi': 48, 'hdpi': 72, 'xhdpi': 96, 'xxhdpi': 144, 'xxxhdpi': 192}.items(): png(f'{res}/mipmap-{d}/ic_launcher.png', sz)
    png(res + '/drawable-nodpi/logo.png', 192)
    print('ok')
