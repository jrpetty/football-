"""Pictures for people's walls, and rugs. The paintings and photographs are made from views of our own valley and our own
townsfolk (test_live_shots.gd --views=walls), the rest is drawn here.   python house_art.py <dir with the views> <out dir>"""
import sys, math, random
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont, ImageOps, ImageEnhance
src, out = sys.argv[1], sys.argv[2]; font = sys.argv[3] if len(sys.argv) > 3 else None
C = 512; rng = np.random.default_rng(4); random.seed(4)

def noise(w, h, step, amp):
    n = Image.fromarray((rng.random((max(2, h // step), max(2, w // step))) * 255).astype(np.uint8)).resize((w, h), Image.BICUBIC)
    return (np.asarray(n).astype(float) / 255 - .5) * amp

def crop(name, box, size):
    i = Image.open(f'{src}/w_{name}.png').convert('RGB'); W, H = i.size
    return i.crop((int(box[0] * W), int(box[1] * H), int(box[2] * W), int(box[3] * H))).resize(size, Image.LANCZOS)

def oil(im, r=4, warm=1.0):
    """dabs of paint laid along the edges of what is there, large ones first"""
    a = np.asarray(ImageEnhance.Contrast(ImageEnhance.Color(im).enhance(1.55)).enhance(1.25)).astype(float); h, w = a.shape[:2]
    g = np.asarray(im.convert('L').filter(ImageFilter.GaussianBlur(3))).astype(float); gy, gx = np.gradient(g)
    cv = Image.fromarray(np.clip(np.asarray(im.filter(ImageFilter.GaussianBlur(14))).astype(float) * .85, 0, 255).astype(np.uint8)); d = ImageDraw.Draw(cv)
    for rad, n in ((r * 2.6, 1500), (r * 1.5, 5200), (r * .8, 11000)):
        for _ in range(n):
            x, y = int(rng.integers(w)), int(rng.integers(h)); t = math.atan2(gx[y, x], -gy[y, x]) if abs(gx[y, x]) + abs(gy[y, x]) > .4 else rng.normal(0, .5)
            l = rad * (2.0 + rng.random() * 1.6); c = np.clip(a[y, x] * np.array([1.04, 1.0, .93]) ** warm + rng.normal(0, 9), 0, 255).astype(int)
            dx, dy = math.cos(t) * l, math.sin(t) * l
            d.line([(x - dx, y - dy), (x + dx, y + dy)], fill=tuple(int(v) for v in c), width=max(1, int(rad)))
    b = np.asarray(cv).astype(float); e = np.asarray(cv.convert('L').filter(ImageFilter.EMBOSS)).astype(float) - 128      # the ridges of the paint
    b += e[..., None] * .22 + noise(w, h, 60, 14)[..., None]
    return Image.fromarray(np.clip(b * np.array([.97, .93, .82]), 0, 255).astype(np.uint8))       # old varnish

def photo(im, tone='colour'):
    if tone == 'sepia':
        g = np.asarray(ImageOps.autocontrast(im.convert('L'))).astype(float)[..., None] / 255; a = (g ** .9) * np.array([236, 214, 178]) + (1 - g) * np.array([42, 30, 22])
    else:
        a = np.asarray(ImageEnhance.Contrast(im).enhance(1.12)).astype(float) * np.array([1.06, .98, .84]) + np.array([14, 10, 12])
    h, w = a.shape[:2]; yy, xx = np.mgrid[0:h, 0:w]; v = 1 - .35 * (((xx / w - .5) ** 2 + (yy / h - .5) ** 2) * 2) ** 1.3
    a = a * v[..., None] + noise(w, h, 2, 9)[..., None] + noise(w, h, 90, 16)[..., None]
    return Image.fromarray(np.clip(a, 0, 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(.5))

def mount(im, size, edge=34, col=(226, 219, 203)):
    m = Image.new('RGB', size, col); a = np.asarray(m).astype(float) + noise(*size, 3, 7)[..., None] + noise(*size, 80, 12)[..., None]; m = Image.fromarray(np.clip(a, 0, 255).astype(np.uint8))
    i = im.resize((size[0] - 2 * edge, size[1] - 2 * edge), Image.LANCZOS); d = ImageDraw.Draw(m); d.rectangle((edge - 3, edge - 3, size[0] - edge + 2, size[1] - edge + 2), fill=(168, 160, 144)); m.paste(i, (edge, edge)); return m

def stitch():
    """HOME SWEET HOME, in cross stitch"""
    n = 64; g = Image.new('RGB', (n, n * 3 // 4), (222, 212, 190)); d = ImageDraw.Draw(g); red, blue, green, gold = (158, 38, 40), (48, 66, 118), (58, 100, 54), (196, 146, 44)
    W, H = g.size; F = {'H': '101101111101101', 'O': '111101101101111', 'M': '10001110111010110001', 'E': '111100110100111', 'S': '111100111001111', 'W': '10001101011101110001', 'T': '111010010010010'}
    def word(s, y, c):
        ws = [5 if ch in 'MW' else 3 for ch in s]; bits = {'M': ['10001', '11011', '10101', '10001', '10001'], 'W': ['10001', '10001', '10101', '11011', '10001']}
        x = (W - sum(ws) - len(s) + 1) // 2
        for ch, w in zip(s, ws):
            rows = bits[ch] if ch in bits else [F[ch][i * 3:i * 3 + 3] for i in range(5)]
            for j, r in enumerate(rows):
                for i, b in enumerate(r):
                    if b == '1': g.putpixel((x + i, y + j), c)
            x += w + 1
    word('HOME', 7, red); word('SWEET', 15, blue); word('HOME', 23, red)
    for x in range(2, W - 2):
        for y in (2, H - 3):
            g.putpixel((x, y), green if x % 4 else red)
    for y in range(2, H - 2):
        for x in (2, W - 3): g.putpixel((x, y), green if y % 4 else red)
    hx, hy = W // 2 - 6, 33
    for y in range(9):
        for x in range(13):
            if y < 4 and abs(x - 6) <= y * 2: g.putpixel((hx + x, hy + y), red)
            elif 4 <= y and 1 <= x <= 11: g.putpixel((hx + x, hy + y), gold if (x in (5, 6, 7) and y > 5) else blue)
    for t in (12, 50):
        for y in range(9):
            for x in range(-(y // 2), y // 2 + 1): g.putpixel((t + x, 33 + y), green)
    k = 8; big = g.resize((W * k, H * k), Image.NEAREST); a = np.asarray(big).astype(float); yy, xx = np.mgrid[0:H * k, 0:W * k]; u, v = xx % k, yy % k
    x1 = np.abs(u - v) < 1.6; x2 = np.abs(u + v - (k - 1)) < 1.6; bg = (np.abs(a - np.array([222, 212, 190])).sum(-1) < 4)
    s = np.where(bg, .90 + .10 * ((u % 4 < 3) & (v % 4 < 3)), np.where(x1 | x2, 1.08, .62)); a = a * s[..., None] + noise(W * k, H * k, 2, 10)[..., None] + noise(W * k, H * k, 70, 12)[..., None]
    return Image.fromarray(np.clip(a, 0, 255).astype(np.uint8))

def calendar():
    w, h = 384, 512; m = Image.new('RGB', (w, h), (232, 228, 216)); m.paste(photo(crop('lake', (.1, .15, .95, .85), (w, 216))), (0, 0)); d = ImageDraw.Draw(m)
    f = lambda s: ImageFont.truetype(font, s) if font else ImageFont.load_default(s)
    d.rectangle((0, 216, w, 262), fill=(150, 44, 34)); d.text((w // 2, 239), 'OCTOBER', font=f(32), fill=(240, 232, 214), anchor='mm')
    for i, s in enumerate('MTWTFSS'): d.text((30 + i * 54, 280), s, font=f(17), fill=(110, 104, 94), anchor='mm')
    for k in range(31):
        x, y = 30 + ((k + 2) % 7) * 54, 312 + ((k + 2) // 7) * 40; d.text((x, y), str(k + 1), font=f(20), fill=(60, 56, 50) if (k + 2) % 7 < 5 else (160, 50, 40), anchor='mm')
        if k < 16:                                      # crossed off, until they stop
            j = lambda: random.uniform(-3, 3); d.line((x - 14 + j(), y - 11 + j(), x + 14 + j(), y + 11 + j()), fill=(26, 40, 110), width=3); d.line((x + 14 + j(), y - 11 + j(), x - 14 + j(), y + 11 + j()), fill=(26, 40, 110), width=3)
        if k == 21: d.ellipse((x - 19, y - 16, x + 19, y + 16), outline=(190, 30, 30), width=3)
    a = np.asarray(m).astype(float) + noise(w, h, 70, 14)[..., None]; return Image.fromarray(np.clip(a, 0, 255).astype(np.uint8))

def drawing():
    """what is stuck on the fridge: a dog, a tree, a very blue sky"""
    w, h = 512, 384; m = Image.new('RGB', (w, h), (238, 235, 226)); d = ImageDraw.Draw(m)
    def wax(p, c, t=6):
        for a, b in zip(p, p[1:]):
            n = max(2, int(math.dist(a, b) / 6)); last = a
            for i in range(1, n + 1):
                q = (a[0] + (b[0] - a[0]) * i / n + random.uniform(-2.5, 2.5), a[1] + (b[1] - a[1]) * i / n + random.uniform(-2.5, 2.5)); d.line((*last, *q), fill=tuple(int(v + random.uniform(-16, 16)) for v in c), width=random.randint(t - 2, t + 1)); last = q
    def scrub(x0, y0, x1, y1, c, g=9):
        y = y0; k = 0
        while y < y1: wax([(x0, y), (x1, y + g / 2)] if k % 2 == 0 else [(x1, y), (x0, y + g / 2)], c); y += g; k += 1
    scrub(8, 8, w - 8, 60, (70, 130, 210)); scrub(8, 336, w - 8, 376, (70, 150, 60)); scrub(392, 210, 420, 340, (120, 74, 40), 8)
    for k in range(46): t = random.uniform(0, 6.28); r = random.uniform(10, 66); wax([(406, 160), (406 + math.cos(t) * r, 160 + math.sin(t) * r * .8)], (60, 140, 54))
    br = (134, 86, 44); scrub(120, 230, 260, 285, br, 8)
    for x in (128, 156, 226, 252): wax([(x, 284), (x + 3, 338)], br, 9)
    for k in range(40): t = k * .157; wax([(288 + math.cos(t) * 30, 212 + math.sin(t) * 26), (288 + math.cos(t + .16) * 30, 212 + math.sin(t + .16) * 26)], br)
    scrub(268, 196, 310, 230, br, 7); wax([(268, 196), (250, 232)], (80, 50, 26), 11); wax([(122, 236), (84, 190), (92, 180)], br, 8); d.ellipse((292, 200, 301, 209), fill=(20, 20, 20)); d.ellipse((312, 212, 324, 222), fill=(20, 20, 20)); wax([(300, 228), (316, 230)], (170, 40, 40), 4); wax([(306, 230), (310, 246), (316, 230)], (220, 90, 110), 7)
    if font: d.text((60, 96), 'BISCUIT', font=ImageFont.truetype(font, 46), fill=(200, 40, 40))
    a = np.asarray(m).astype(float) + noise(w, h, 90, 10)[..., None]; return Image.fromarray(np.clip(a, 0, 255).astype(np.uint8))

# eight to a sheet, each in its own 512 square (the frames know how much of the square is theirs)
sheet = Image.new('RGB', (C * 4, C * 2), (30, 28, 26)); L = (512, 384); T = (384, 512)
face = lambda n, t: mount(photo(crop(n, (.36, .27, .64, .70), (316, 444)), t), T)
cells = [oil(crop('lake', (.0, .12, 1, .92), L)), oil(crop('cabin', (.12, .1, .92, .75), L)), oil(crop('wood', (.0, .05, .9, .75), L), 5), face('face2', 'sepia'), face('face0', 'colour'), stitch(), calendar(), drawing()]
for k, c in enumerate(cells):
    x, y = k % 4 * C, k // 4 * C; sheet.paste(c.resize((C, C), Image.LANCZOS), (x, y))
sheet.save(f'{out}/pictures_a.webp', quality=90, method=6)

# ---- rugs: three, woven here
def rug(n, base, a, b, c, w=1024, h=640):
    u = np.arange(w) / 8; v = np.arange(h) / 8; U, V = np.meshgrid(np.floor(u), np.floor(v)); X = np.minimum(U, w / 8 - 1 - U); Y = np.minimum(V, h / 8 - 1 - V); E = np.minimum(X, Y); im = np.zeros((h, w, 3)) + base
    def put(mask, col): im[mask] = col
    if n < 2:
        put(E < 14, a); put((E >= 2) & (E < 3), c); put((E >= 11) & (E < 12), c); put((E >= 5) & (E < 9) & (((U + V) % 8 < 2) | ((U - V) % 8 < 2)), b); put((E >= 14) & (E < 15), b)
        cx, cy = w / 16 - .5, h / 16 - .5; D = np.abs(U - cx) / 1.35 + np.abs(V - cy)
        for r, col in ((30, a), (28, base), (24, b), (22, a), (14, c), (12, base), (6, a), (3, c)): put((D < r) & (E >= 15), col)
        put((E >= 16) & (D > 33) & ((U * 3 + V * 5) % 19 < 1.5), c); put((E >= 16) & (D > 33) & ((U * 5 - V * 3) % 23 < 1.5), b)
    else:
        S = (V + np.abs((U % 16) - 8) * .75) % 20
        for lo, hi, col in ((0, 4, a), (4, 6, c), (6, 11, base), (11, 13, b), (13, 17, a), (17, 18, c)): put((S >= lo) & (S < hi), col)
        put(E < 3, b)
    yy, xx = np.mgrid[0:h, 0:w]; weave = .86 + .14 * np.sin(xx * math.pi / 2) * np.sin(yy * math.pi / 2 + (xx // 4 % 2) * math.pi)
    im = im * weave[..., None] * (1 + noise(w, h, 3, .16))[..., None]
    wear = np.clip(noise(w, h, 130, 1.4) + noise(w, h, 40, .5), 0, 1)[..., None]; im = im * (1 - wear * .45) + np.array([120, 104, 82]) * wear * .45; dirt = np.clip(noise(w, h, 90, 1.5), 0, .5)[..., None]; im *= 1 - dirt * .7
    im[:, :5] *= .6; im[:, -5:] *= .6
    return Image.fromarray(np.clip(im, 0, 255).astype(np.uint8))
s = Image.new('RGB', (1024, 1920))
for k, r in enumerate([rug(0, (112, 30, 28), (38, 40, 62), (176, 140, 84), (206, 188, 150)), rug(1, (70, 82, 72), (128, 62, 40), (186, 158, 104), (212, 202, 176)), rug(2, (150, 128, 96), (96, 48, 36), (52, 56, 60), (206, 190, 158))]): s.paste(r, (0, k * 640))
s.save(f'{out}/rugs_a.webp', quality=88, method=6)
g = np.asarray(s.convert('L')).astype(float); yy, xx = np.mgrid[0:1920, 0:1024]; H = np.sin(xx * math.pi / 2) * np.sin(yy * math.pi / 2 + (xx // 4 % 2) * math.pi) * 1.0 + g / 80; gy, gx = np.gradient(H); N = np.dstack([-gx * .9, gy * .9, np.ones_like(gx)]); N /= np.linalg.norm(N, axis=2, keepdims=True)
Image.fromarray(np.clip((N * .5 + .5) * 255, 0, 255).astype(np.uint8)).save(f'{out}/rugs_n.webp', quality=88, method=6)
