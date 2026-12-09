# วาดไอคอน Open in Photoshop (ของเราเอง ไม่ใช่โลโก้ Adobe): กรอบรูป + ลูกศรเข้า บนสี่เหลี่ยมมุมมนสีฟ้า
from PIL import Image, ImageDraw
import sys, os
out = sys.argv[1]
def make(n):
    S = 512
    im = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    # พื้นไล่สี
    g = Image.new('RGBA', (S, S))
    gd = ImageDraw.Draw(g)
    for y in range(S):
        t = y / S
        c = (int(20 + 10 * t), int(110 - 40 * t), int(230 - 60 * t), 255)
        gd.line([(0, y), (S, y)], fill=c)
    m = Image.new('L', (S, S), 0)
    ImageDraw.Draw(m).rounded_rectangle([16, 16, S - 16, S - 16], radius=112, fill=255)
    im.paste(g, (0, 0), m)
    # กรอบรูป
    d.rounded_rectangle([96, 140, 416, 400], radius=36, outline=(255, 255, 255, 255), width=30)
    # ภูเขา + พระอาทิตย์
    d.polygon([(128, 372), (215, 262), (275, 330), (318, 286), (386, 372)], fill=(255, 255, 255, 255))
    d.ellipse([300, 178, 352, 230], fill=(255, 214, 102, 255))
    # ลูกศรลงมุมขวาบน (ส่งเข้า)
    d.ellipse([330, 56, 470, 196], fill=(255, 255, 255, 255))
    d.rectangle([362, 114, 410, 138], fill=(20, 100, 220, 255))
    d.polygon([(404, 92), (444, 126), (404, 160)], fill=(20, 100, 220, 255))
    return im.resize((n, n), Image.LANCZOS)
for n in (16, 32, 48, 128, 256):
    make(n).save(os.path.join(out, f'icon{n}.png'))
make(256).save(os.path.join(out, 'app.ico'), sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])
