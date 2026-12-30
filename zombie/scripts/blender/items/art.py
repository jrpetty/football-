"""Printed things: a small poster-maker on PIL. No brand on any of these exists.
Fonts are open ones (SIL OFL / Apache) taken from the Fontsource packages on npm when first needed; they never go in the repo."""
import os, json, math, random, io, tarfile, urllib.request
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter, ImageChops

SCRATCH = os.environ.get('REKINDLE_SCRATCH', '/tmp/claude-0/s/444904958188/scratchpad')
NPM = os.path.join(SCRATCH, 'items', 'npm'); ART = os.path.join(SCRATCH, 'items', 'art'); os.makedirs(ART, exist_ok=True)
F = dict(bebas=('bebas-neue', 400), oswald=('oswald', 600), oswaldr=('oswald', 400), lobster=('lobster', 400), pacifico=('pacifico', 400), slab=('alfa-slab-one', 400), abril=('abril-fatface', 400), play=('playfair-display', 700), playr=('playfair-display', 400),
         rye=('rye', 400), bangers=('bangers', 400), marker=('permanent-marker', 400), stencil=('stardos-stencil', 700), ops=('black-ops-one', 400), kaushan=('kaushan-script', 400), archivo=('archivo-black', 400), narrow=('archivo-narrow', 400), narrowb=('archivo-narrow', 700),
         type=('special-elite', 400), anton=('anton', 400), right=('righteous', 400), fredoka=('fredoka', 700), hand=('caveat', 700), chango=('chango', 400), cond=('roboto-condensed', 400), condb=('roboto-condensed', 700), lucky=('luckiest-guy', 400), hewitt=('cooper-hewitt', 700),
         bowlby=('bowlby-one', 400), ultra=('ultra', 400), yellow=('yellowtail', 400), oleo=('oleo-script', 700), playball=('playball', 400), crete=('crete-round', 400), bevan=('bevan', 400), passion=('passion-one', 700))
_fc = {}


def font(name, size):
    pkg, wt = F[name]; d = os.path.join(NPM, pkg)
    if not os.path.isdir(d):
        t = json.load(urllib.request.urlopen(f'https://registry.npmjs.org/@fontsource/{pkg}/latest'))['dist']['tarball']; os.makedirs(d)
        with tarfile.open(fileobj=io.BytesIO(urllib.request.urlopen(t).read())) as z:
            for m in z.getmembers():
                if m.isfile() and m.name.endswith('.woff2'): os.makedirs(os.path.join(d, 'files'), exist_ok=True); open(os.path.join(d, 'files', os.path.basename(m.name)), 'wb').write(z.extractfile(m).read())
    k = (name, int(size))
    if k not in _fc: _fc[k] = ImageFont.truetype(os.path.join(d, 'files', f'{pkg}-latin-{wt}-normal.woff2'), max(4, int(size)))
    return _fc[k]


def col(c, a=255):
    if isinstance(c, str): c = tuple(int(c[i:i + 2], 16) for i in (1, 3, 5)) + ((int(c[7:9], 16),) if len(c) == 9 else ())
    return tuple(c) if len(c) == 4 else (*c, a)


def thin_(*cs): return any(c and col(c)[3] < 255 for c in cs)


LOREM = {
    'legal': 'KEEP IN A COOL, DRY PLACE. REFRIGERATE UNUSED PORTION IN A SEPARATE CONTAINER. DO NOT USE IF CONTAINER IS SWOLLEN, LEAKING OR DAMAGED. SATISFACTION GUARANTEED OR WRITE TO US WITH THE LOT NUMBER ON THE LID. DISTRIBUTED BY CEDAR VALLEY GROCERS CO-OP, HOLLIS CREEK, OREGON. PRODUCT OF U.S.A.',
}


class Art:
    """a picture painted at twice its size, so that every edge is smooth"""
    def __init__(s, w, h, bg='#ffffff', ss=2): s.w, s.h, s.k = w, h, ss; s.im = Image.new('RGBA', (w * ss, h * ss), col(bg)); s.d = ImageDraw.Draw(s.im); s.r = random.Random(w * 7 + h)
    def _(s, *v): return [x * s.k for x in v]
    def glaze(s, how, *a, **k):
        """see-through colours are laid over what is there, not punched into it"""
        keep = s.im, s.d; s.im = Image.new('RGBA', keep[0].size, (0, 0, 0, 0)); s.d = ImageDraw.Draw(s.im); getattr(s, how)(*a, **k, _raw=True); l = s.im; s.im, s.d = keep; s.im.alpha_composite(l); return s
    def rect(s, x0, y0, x1, y1, c=None, o=None, w=2, r=0, _raw=False):
        if not _raw and thin_(c, o): return s.glaze('rect', x0, y0, x1, y1, c, o, w, r)
        b = s._(x0, y0, x1, y1); a = dict(fill=col(c) if c else None, outline=col(o) if o else None, width=int(w * s.k))
        s.d.rounded_rectangle(b, r * s.k, **a) if r else s.d.rectangle(b, **a); return s
    def ell(s, cx, cy, rx, ry=None, c=None, o=None, w=2, _raw=False):
        if not _raw and thin_(c, o): return s.glaze('ell', cx, cy, rx, ry, c, o, w)
        ry = ry or rx; s.d.ellipse(s._(cx - rx, cy - ry, cx + rx, cy + ry), fill=col(c) if c else None, outline=col(o) if o else None, width=int(w * s.k)); return s
    def poly(s, pts, c=None, o=None, w=2, _raw=False):
        if not _raw and thin_(c, o): return s.glaze('poly', pts, c, o, w)
        p = [tuple(s._(*q)) for q in pts]
        if c: s.d.polygon(p, fill=col(c))
        if o: s.d.line(p + [p[0]], fill=col(o), width=int(w * s.k), joint='curve')
        return s
    def line(s, pts, c, w=2, _raw=False):
        if not _raw and thin_(c): return s.glaze('line', pts, c, w)
        s.d.line([tuple(s._(*q)) for q in pts], fill=col(c), width=max(1, int(w * s.k)), joint='curve'); return s
    def arc(s, cx, cy, r, a0, a1, c, w=2): s.d.arc(s._(cx - r, cy - r, cx + r, cy + r), a0, a1, fill=col(c), width=int(w * s.k)); return s
    def star(s, cx, cy, r, n=5, k=0.45, c='#ffffff', rot=-90, o=None): return s.poly([(cx + math.cos(math.radians(rot + 180 * i / n)) * r * (1 if i % 2 == 0 else k), cy + math.sin(math.radians(rot + 180 * i / n)) * r * (1 if i % 2 == 0 else k)) for i in range(2 * n)], c, o)
    def width(s, t, f, size, track=0): return font(f, size * s.k).getlength(t) / s.k + track * len(t)
    def fit(s, t, f, size, w, track=0):
        while size > 5 and s.width(t, f, size, track) > w: size -= max(0.5, size * 0.02)
        return size
    def text(s, x, y, t, f='archivo', size=24, c='#000000', a='mm', w=None, track=0, stroke=0, sc='#ffffff', shadow=None, rot=0, squeeze=1.0, box=None):
        """box=(w, h): stretch the lettering to fill a box"""
        if w: size = s.fit(t, f, size, w, track)
        ft = font(f, size * s.k)
        if rot or squeeze != 1.0 or box:
            b = ft.getbbox(t, stroke_width=int(stroke * s.k)); W, H = b[2] - b[0] + 8, b[3] - b[1] + 8; l = Image.new('RGBA', (W, H), (0, 0, 0, 0)); ImageDraw.Draw(l).text((4 - b[0], 4 - b[1]), t, font=ft, fill=col(c), stroke_width=int(stroke * s.k), stroke_fill=col(sc))
            if box: l = l.resize((int(box[0] * s.k), int(box[1] * s.k)), Image.LANCZOS)
            elif squeeze != 1.0: l = l.resize((max(1, int(W * squeeze)), H), Image.LANCZOS)
            if rot: l = l.rotate(rot, expand=True, resample=Image.BICUBIC)
            dx = {'l': 0, 'm': l.width / 2, 'r': l.width}[a[0]]; s.im.alpha_composite(l, (max(0, int(x * s.k - dx)), max(0, int(y * s.k - l.height / 2)))); return size
        if track:
            tw = s.width(t, f, size, track) - track; cx = x - {'l': 0, 'm': tw / 2, 'r': tw}[a[0]]
            for ch in t: s.text(cx, y, ch, f, size, c, 'l' + a[1], stroke=stroke, sc=sc, shadow=shadow); cx += s.width(ch, f, size) + track
            return size
        if shadow: s.d.text(tuple(s._(x + shadow[0], y + shadow[1])), t, font=ft, fill=col(shadow[2]), anchor=a, stroke_width=int(stroke * s.k), stroke_fill=col(shadow[2]))
        s.d.text(tuple(s._(x, y)), t, font=ft, fill=col(c), anchor=a, stroke_width=int(stroke * s.k), stroke_fill=col(sc)); return size
    def arctext(s, cx, cy, r, t, f, size, c, mid=-90, track=0, inside=False, stroke=0, sc='#ffffff'):
        ft = font(f, size * s.k); tw = sum(ft.getlength(ch) / s.k + track for ch in t); a = mid - math.degrees(tw / r) / 2 * (1 if not inside else -1)
        for ch in t:
            w = ft.getlength(ch) / s.k + track; da = math.degrees(w / r) * (1 if not inside else -1); m = math.radians(a + da / 2); H = int(size * s.k * 2.2); l = Image.new('RGBA', (H, H), (0, 0, 0, 0))
            ImageDraw.Draw(l).text((H / 2, H / 2), ch, font=ft, fill=col(c), anchor='mm', stroke_width=int(stroke * s.k), stroke_fill=col(sc)); l = l.rotate(-math.degrees(m) - 90 + (180 if inside else 0), resample=Image.BICUBIC)
            s.im.alpha_composite(l, (max(0, int((cx + math.cos(m) * r) * s.k - H / 2)), max(0, int((cy + math.sin(m) * r) * s.k - H / 2)))); a += da
        return s
    def para(s, x, y, w, t, f='cond', size=9, c='#222222', lead=1.18, just=False, maxh=None):
        """set running text; returns the y below it"""
        ft = font(f, size * s.k); y0 = y
        for par in t.split('\n'):
            line = []
            for wd in par.split(' ') + [None]:
                if wd is not None and ft.getlength(' '.join(line + [wd])) <= w * s.k: line.append(wd); continue
                if maxh and y + size - y0 > maxh: return y
                if just and wd is not None and len(line) > 1:
                    gap = (w * s.k - sum(ft.getlength(q) for q in line)) / (len(line) - 1); cx = x * s.k
                    for q in line: s.d.text((cx, y * s.k), q, font=ft, fill=col(c)); cx += ft.getlength(q) + gap
                else: s.d.text((x * s.k, y * s.k), ' '.join(line), font=ft, fill=col(c))
                y += size * lead; line = [wd]
        return y
    def barcode(s, x, y, w, h, bg='#ffffff', num=None):
        num = num or ''.join(str(s.r.randint(0, 9)) for _ in range(12)); s.rect(x, y, x + w, y + h, bg); L = ['0001101', '0011001', '0010011', '0111101', '0100011', '0110001', '0101111', '0111011', '0110111', '0001011']
        bits = '101' + ''.join(L[int(q)] for q in num[:6]) + '01010' + ''.join(''.join('1' if b == '0' else '0' for b in L[int(q)]) for q in num[6:]) + '101'; m = w * 0.08; u = (w - 2 * m) / len(bits)
        for i, b in enumerate(bits):
            if b == '1': s.rect(x + m + i * u, y + h * 0.06, x + m + (i + 1) * u - 0.05, y + h * (0.94 if i < 3 or 44 < i < 50 or i > 91 else 0.80), '#111111')
        s.text(x + w * 0.30, y + h * 0.89, num[1:6], 'condb', h * 0.15, '#111111'); s.text(x + w * 0.70, y + h * 0.89, num[6:11], 'condb', h * 0.15, '#111111'); return s
    def nutrition(s, x, y, w, h, cal=130, rows=None, bg='#ffffff', c='#111111'):
        s.rect(x, y, x + w, y + h, bg, c, 1.2); p = w * 0.05; z = min(h / 15.5, w / 10.5); s.text(x + p, y + z * 1.0, 'Nutrition Facts', 'archivo', z * 1.5, c, 'lm', w - 2 * p); s.line([(x + p, y + z * 1.9), (x + w - p, y + z * 1.9)], c, z * 0.10)
        s.text(x + p, y + z * 2.4, 'Serving Size 1/2 cup (130g)', 'cond', z * 0.75, c, 'lm', w - 2 * p); s.line([(x + p, y + z * 3.1), (x + w - p, y + z * 3.1)], c, z * 0.5); s.text(x + p, y + z * 4.0, 'Calories', 'condb', z * 1.1, c, 'lm'); s.text(x + w - p, y + z * 4.0, str(cal), 'archivo', z * 1.3, c, 'rm'); s.line([(x + p, y + z * 4.8), (x + w - p, y + z * 4.8)], c, z * 0.25)
        for i, (a, b) in enumerate(rows or [('Total Fat 1g', '1%'), ('Sodium 460mg', '20%'), ('Total Carb 29g', '11%'), ('  Dietary Fiber 5g', '18%'), ('  Total Sugars 12g', ''), ('Protein 6g', '12%'), ('Vitamin D 0mcg', '0%'), ('Calcium 52mg', '4%'), ('Iron 1.9mg', '10%')]):
            yy = y + z * (5.5 + i * 1.0); s.text(x + p, yy, a, 'condb' if a[0] != ' ' else 'cond', z * 0.78, c, 'lm'); s.text(x + w - p, yy, b, 'condb', z * 0.78, c, 'rm'); s.line([(x + p, yy + z * 0.5), (x + w - p, yy + z * 0.5)], c, z * 0.05)
        return s
    def photo(s, path, x0, y0, x1, y1, mask=None, fit='cover', blend=1.0, fx=None):
        """put a picture in a box; mask: 'ell' or a radius"""
        im = Image.open(path).convert('RGBA') if isinstance(path, str) else path.convert('RGBA'); W, H = int((x1 - x0) * s.k), int((y1 - y0) * s.k); r = (max if fit == 'cover' else min)(W / im.width, H / im.height); im = im.resize((max(1, int(im.width * r)), max(1, int(im.height * r))), Image.LANCZOS)
        if fit == 'cover': l = (im.width - W) // 2; t = (im.height - H) // 2; im = im.crop((l, t, l + W, t + H)); px, py = int(x0 * s.k), int(y0 * s.k)
        else: px, py = int(x0 * s.k + (W - im.width) / 2), int(y0 * s.k + (H - im.height) / 2)
        if fx: im = fx(im)
        if mask is not None:
            m = Image.new('L', im.size, 0); q = ImageDraw.Draw(m); q.ellipse((0, 0, im.width - 1, im.height - 1), fill=255) if mask == 'ell' else q.rounded_rectangle((0, 0, im.width - 1, im.height - 1), mask * s.k, fill=255); im.putalpha(ImageChops.multiply(im.getchannel('A'), m))
        base = Image.new('RGBA', s.im.size, (0, 0, 0, 0)); base.paste(im, (px, py)); s.im.alpha_composite(base); return s
    def grad(s, x0, y0, x1, y1, c0, c1, horizontal=False):
        W, H = int((x1 - x0) * s.k), int((y1 - y0) * s.k); t = np.linspace(0, 1, W if horizontal else H); t = np.tile(t, (H, 1)) if horizontal else np.tile(t[:, None], (1, W)); a, b = np.array(col(c0), float), np.array(col(c1), float)
        s.im.alpha_composite(Image.fromarray((a + (b - a) * t[..., None]).round().astype(np.uint8), 'RGBA'), (int(x0 * s.k), int(y0 * s.k))); return s
    def rays(s, cx, cy, r, n, c, a0=0):
        for i in range(n): a = math.radians(a0 + 360 * i / n); b = math.radians(a0 + 360 * (i + 0.5) / n); s.poly([(cx, cy), (cx + r * math.cos(a), cy + r * math.sin(a)), (cx + r * math.cos(b), cy + r * math.sin(b))], c)
        return s
    def paste(s, other, x, y, w=None): im = other.done() if isinstance(other, Art) else other; w = w or im.width; im = im.resize((int(w * s.k), int(w * s.k * im.height / im.width)), Image.LANCZOS); s.im.alpha_composite(im, (int(x * s.k), int(y * s.k))); return s
    def done(s): return s.im.resize((s.w, s.h), Image.LANCZOS)
    def save(s, name, **k): return finish(s.done(), name, **k)


def fractal(w, h, scale, seed=0, octaves=5, stretch=(1, 1)):
    """cloudy noise 0..1"""
    r = np.random.RandomState(seed); out = np.zeros((h, w), np.float32); amp = 1.0; tot = 0
    for o in range(octaves):
        n = scale * 2 ** o; gx, gy = max(2, int(w / max(w, h) * n * stretch[0]) + 1), max(2, int(h / max(w, h) * n * stretch[1]) + 1); im = Image.fromarray(r.rand(gy, gx).astype(np.float32)); out += np.asarray(im.resize((w, h), Image.BICUBIC)) * amp; tot += amp; amp *= 0.55
    out /= tot; lo, hi = np.percentile(out, [1, 99]); return np.clip((out - lo) / (hi - lo + 1e-6), 0, 1)


def finish(im, name, scuff=0.35, stain=0.25, fade=0.12, ink=0.05, tear=0.0, crease=0.0, seed=None, edge=0.0, warm='#e6d6b0', path=None):
    """three weeks of the world on a printed sheet: ink that is not quite even, rubbed high spots, stains, creases; alpha = print still there"""
    seed = seed if seed is not None else sum(map(ord, name)); w, h = im.size; a = np.asarray(im.convert('RGBA'), np.float32) / 255; c, al = a[..., :3].copy(), a[..., 3].copy(); r = np.random.RandomState(seed)
    c *= 1 + (fractal(w, h, 60, seed, 3)[..., None] - 0.5) * ink * 2                                     # uneven ink
    c = c * (1 - fade) + (0.62 + 0.3 * c.mean(2, keepdims=True)) * np.array(col(warm)[:3]) / 255 * fade    # sun and dust
    if stain: f = np.clip(fractal(w, h, 3, seed + 1, 6) - 0.62, 0, 1)[..., None] * 2.6 * stain; c = c * (1 - f) + c * np.array([0.55, 0.42, 0.27]) * f
    if scuff:
        s = fractal(w, h, 70, seed + 2, 4) * (0.55 + 0.45 * fractal(w, h, 4, seed + 3, 3)); f = np.clip((s - 0.71) * 6, 0, 1) * scuff; l = Image.new('L', (w, h), 0); d = ImageDraw.Draw(l); q = random.Random(seed)
        for _ in range(int(26 * scuff * 2)): x, y, t, n = q.random() * w, q.random() * h, q.random() * 6.3, q.uniform(0.02, 0.16) * w; d.line([(x, y), (x + math.cos(t) * n, y + math.sin(t) * n * 0.6)], fill=q.randint(60, 190), width=q.choice((1, 1, 1, 2)))
        f = np.maximum(f, np.asarray(l.filter(ImageFilter.GaussianBlur(0.5)), np.float32) / 255 * scuff * 1.4); paper = np.array([0.80, 0.77, 0.70]); f = np.clip(f, 0, 0.9)[..., None]; c = c * (1 - f) + paper * f
    if crease:
        l = Image.new('L', (w, h), 128); d = ImageDraw.Draw(l); q = random.Random(seed + 5)
        for _ in range(int(14 * crease)):
            x, y, t = q.random() * w, q.random() * h, q.random() * 6.3; p = [(x, y)]
            for _ in range(5): t += q.uniform(-0.5, 0.5); n = q.uniform(0.03, 0.10) * w; x += math.cos(t) * n; y += math.sin(t) * n; p.append((x, y))
            d.line(p, fill=q.choice((40, 230, 210)), width=q.choice((1, 2)), joint='curve')
        f = (np.asarray(l.filter(ImageFilter.GaussianBlur(0.7)), np.float32) / 255 - 0.5)[..., None] * 0.75 * crease; c = c + f
    if tear or edge:
        yy, xx = np.mgrid[0:h, 0:w]; m = np.minimum(np.minimum(xx, w - 1 - xx), np.minimum(yy, h - 1 - yy)) / min(w, h); n = fractal(w, h, 14, seed + 7, 5); big = fractal(w, h, 3, seed + 8, 3); lim = edge * n + tear * np.clip(big - 0.62, 0, 1) * 1.2 * (0.4 + n); al *= np.clip((m - lim) * min(w, h) / 1.5, 0, 1)
        rim = np.clip(1 - (m - lim) * min(w, h) / 5, 0, 1)[..., None] * (lim > 0.004)[..., None]; c = c * (1 - rim * 0.8) + np.array([0.80, 0.76, 0.68]) * rim * 0.8
    out = Image.fromarray((np.dstack([np.clip(c, 0, 1), np.clip(al, 0, 1)]) * 255 + 0.5).astype(np.uint8), 'RGBA'); p = path or os.path.join(ART, name + '.png'); out.save(p); return p
