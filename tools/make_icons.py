from PIL import Image, ImageFilter, ImageDraw
import numpy as np, os

SRC = 'tools/logo-source.png'
RES = 'app/src/main/res'
DENS = ['mdpi', 'hdpi', 'xhdpi', 'xxhdpi', 'xxxhdpi']
MULT = dict(zip(DENS, [1, 1.5, 2, 3, 4]))

logo = Image.open(SRC).convert('RGBA')
bbox = logo.getchannel('A').point(lambda v: 255 if v > 8 else 0).getbbox()
logo = logo.crop(bbox)
LW, LH = logo.size
A = np.array(logo.getchannel('A')).astype(float) / 255
ys, xs = np.mgrid[0:LH, 0:LW]
cxm = (A * xs).sum() / A.sum(); cym = (A * ys).sum() / A.sum()
CX, CY = (cxm + LW / 2) / 2, (cym + LH / 2) / 2
RMAX = np.sqrt((xs - CX) ** 2 + (ys - CY) ** 2)[A > 0.15].max()

def put(canvas_size, scale, layer):
    S = canvas_size
    w, h = max(1, round(LW * scale)), max(1, round(LH * scale))
    im = layer.resize((w, h), Image.LANCZOS)
    c = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    ox, oy = round(S / 2 - CX * scale), round(S / 2 - CY * scale)
    c.alpha_composite(im, (ox, oy)) if ox >= 0 and oy >= 0 else c.paste(im, (ox, oy), im)
    return c

def foreground(S, rfrac, shadow=True):
    scale = rfrac * S / RMAX
    fg = put(S, scale, logo)
    if shadow:
        al = fg.getchannel('A')
        blur = al.filter(ImageFilter.GaussianBlur(S * 0.012))
        off = Image.new('L', (S, S), 0); off.paste(blur, (0, round(S * 0.014)))
        sh = Image.new('RGBA', (S, S), (10, 105, 92, 0))
        sh.putalpha(off.point(lambda v: int(v * 0.30)))
        sh.alpha_composite(fg); fg = sh
    return fg

def gradient_bg(S):
    t = (np.add.outer(np.arange(S), np.arange(S)) / (2.0 * (S - 1)))[..., None]
    c0 = np.array([247, 255, 252.]); c1 = np.array([200, 241, 230.])
    img = c0 + (c1 - c0) * t
    yy, xx = np.mgrid[0:S, 0:S]
    d = np.sqrt((xx - S * 0.25) ** 2 + (yy - S * 0.18) ** 2) / (S * 0.55)
    g = np.clip(1 - d, 0, 1)[..., None] ** 2 * 0.55
    img = img + (255 - img) * g
    out = np.dstack([img, np.full((S, S, 1), 255.)]).clip(0, 255).astype(np.uint8)
    return Image.fromarray(out, 'RGBA')

def shape_mask(S, kind):
    k = 4; B = S * k
    if kind == 'circle':
        m = Image.new('L', (B, B), 0); ImageDraw.Draw(m).ellipse((0, 0, B - 1, B - 1), fill=255)
    elif kind == 'rounded':
        m = Image.new('L', (B, B), 0); ImageDraw.Draw(m).rounded_rectangle((0, 0, B - 1, B - 1), radius=int(B * 0.22), fill=255)
    else:
        yy, xx = np.mgrid[0:B, 0:B]
        u = (xx - (B - 1) / 2) / (B / 2); v = (yy - (B - 1) / 2) / (B / 2)
        m = Image.fromarray((((np.abs(u) ** 4 + np.abs(v) ** 4) <= 1) * 255).astype(np.uint8), 'L')
    return m.resize((S, S), Image.LANCZOS)

def legacy(S, kind, rfrac=0.43):
    bg = gradient_bg(S); bg.alpha_composite(foreground(S, rfrac))
    bg.putalpha(shape_mask(S, kind)); return bg

def mono(S, rfrac=0.31):
    scale = rfrac * S / RMAX
    rgb = np.array(logo.convert('RGB')).astype(float)
    lum = (0.2126 * rgb[..., 0] + 0.7152 * rgb[..., 1] + 0.0722 * rgb[..., 2])
    sel = A > 0.5
    lo, hi = np.percentile(lum[sel], 2), np.percentile(lum[sel], 98)
    ln = np.clip((lum - lo) / (hi - lo), 0, 1)
    na = A * (0.50 + 0.50 * ln)
    m = np.zeros((LH, LW, 4), np.uint8); m[..., 3] = (na * 255).astype(np.uint8)
    return put(S, scale, Image.fromarray(m, 'RGBA'))

def stat(S):
    sc = S * 0.92 / LW
    m = np.zeros((LH, LW, 4), np.uint8); m[..., :3] = 255
    m[..., 3] = (np.clip((A - 0.08) / 0.5, 0, 1) * 255).astype(np.uint8)
    im = Image.fromarray(m, 'RGBA').resize((round(LW * sc), round(LH * sc)), Image.LANCZOS)
    c = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    c.alpha_composite(im, ((S - im.width) // 2, (S - im.height) // 2)); return c

def save(img, path):
    os.makedirs(os.path.dirname(path), exist_ok=True); img.save(path, optimize=True)

for d in DENS:
    m = MULT[d]
    save(foreground(round(108 * m), 0.31), f'{RES}/mipmap-{d}/ic_launcher_foreground.png')
    save(mono(round(108 * m)), f'{RES}/mipmap-{d}/ic_launcher_monochrome.png')
    save(legacy(round(48 * m), 'rounded'), f'{RES}/mipmap-{d}/ic_launcher.png')
    save(legacy(round(48 * m), 'circle'), f'{RES}/mipmap-{d}/ic_launcher_round.png')
    save(stat(round(24 * m)), f'{RES}/drawable-{d}/ic_stat_thurble.png')

big = Image.new('RGBA', (512, 512), (0, 0, 0, 0))
sc = 512 * 0.92 / max(LW, LH)
im = logo.resize((round(LW * sc), round(LH * sc)), Image.LANCZOS)
big.alpha_composite(im, ((512 - im.width) // 2, (512 - im.height) // 2))
save(big, f'{RES}/drawable-nodpi/thurble_logo.png')

play = gradient_bg(512); play.alpha_composite(foreground(512, 0.43)); play = play.convert('RGB')
os.makedirs('store', exist_ok=True)
play.save('store/ic_launcher-playstore.png', optimize=True)

os.makedirs(f'{RES}/drawable', exist_ok=True)
os.makedirs(f'{RES}/mipmap-anydpi-v26', exist_ok=True)
open(f'{RES}/drawable/ic_launcher_background.xml', 'w').write('''<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path android:pathData="M0,0h108v108h-108z">
        <aapt:attr name="android:fillColor">
            <gradient
                android:type="linear"
                android:startX="0"
                android:startY="0"
                android:endX="108"
                android:endY="108">
                <item android:offset="0" android:color="#FFF7FFFC" />
                <item android:offset="1" android:color="#FFC8F1E6" />
            </gradient>
        </aapt:attr>
    </path>
    <path android:pathData="M27,19m-34,0a34,34 0,1 1,68 0a34,34 0,1 1,-68 0">
        <aapt:attr name="android:fillColor">
            <gradient
                android:type="radial"
                android:centerX="27"
                android:centerY="19"
                android:gradientRadius="34">
                <item android:offset="0" android:color="#8CFFFFFF" />
                <item android:offset="1" android:color="#00FFFFFF" />
            </gradient>
        </aapt:attr>
    </path>
</vector>
''')
adaptive = '''<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@mipmap/ic_launcher_foreground" />
    <monochrome android:drawable="@mipmap/ic_launcher_monochrome" />
</adaptive-icon>
'''
for n in ('ic_launcher', 'ic_launcher_round'):
    open(f'{RES}/mipmap-anydpi-v26/{n}.xml', 'w').write(adaptive)

# preview
cell = 288; W = cell * 4 + 50 * 5
sheet = Image.new('RGBA', (W, cell * 2 + 150), (236, 244, 242, 255))
fg432 = foreground(432, 0.31); bg432 = gradient_bg(432); bg432.alpha_composite(fg432)
crop = bg432.crop((72, 72, 360, 360))
for i, kind in enumerate(['circle', 'squircle', 'rounded']):
    t = crop.copy(); t.putalpha(shape_mask(cell, kind)); sheet.alpha_composite(t, (50 + i * (cell + 50), 50))
mm = mono(432).crop((72, 72, 360, 360))
tile = Image.new('RGBA', (cell, cell), (36, 52, 50, 255)); tint = Image.new('RGBA', (cell, cell), (170, 240, 222, 255))
tint.putalpha(mm.getchannel('A')); tile.alpha_composite(tint); tile.putalpha(shape_mask(cell, 'circle'))
sheet.alpha_composite(tile, (50 + 3 * (cell + 50), 50))
leg = legacy(192, 'rounded'); sheet.alpha_composite(leg, (50, 50 + cell + 40))
leg = legacy(192, 'circle'); sheet.alpha_composite(leg, (50 + 242, 50 + cell + 40))
p = play.resize((192, 192), Image.LANCZOS).convert('RGBA'); sheet.alpha_composite(p, (50 + 484, 50 + cell + 40))
st = Image.new('RGBA', (192, 192), (40, 40, 48, 255)); st.alpha_composite(stat(96).resize((96, 96)), (48, 48)); sheet.alpha_composite(st, (50 + 726, 50 + cell + 40))
sheet.convert('RGB').save('store/preview.png')
print('done', LW, LH, round(RMAX))
