"""The radio and what came out of it, and the three traps (which also stand in the world at this size)."""
from contents import *
from cloths import twine_round
from PIL import Image, ImageDraw, ImageFilter
import art as AR
import tools
from tools import met, pla
from raw import rings

REG.clear()


def idx_uv(o, nv, aspect, k):
    """the whole picture over a sheet"""
    uv = o.data.uv_layers['src'].data; n = max(l.vertex_index for l in o.data.loops) // (nv + 1)
    for l, q in zip(o.data.loops, uv): i, j = divmod(l.vertex_index, nv + 1); q.uv = (i / n, j / nv)
    o['aspect'] = aspect; return isl(o, k)


def drawn(name, col_, dat, bump=0.0006, dirt=None, wear=None):
    """a picture and beside it its height (red), roughness (green) and metal (blue)"""
    def fn(g): d = sep(g, g.img(dat, g.coord('src'), True)); n = nz(g, 60, 5); return dict(col=g.img(col_, g.coord('src')), rough=g.m('ADD', d[1], g.m('MULTIPLY', g.m('SUBTRACT', n, 0.5), 0.25), clamp=True), metal=d[2], h=d[0])
    return mk(name, fn, bump=bump, dirt=dirt, wear=wear)


# ------------------------------------------------------------------ the radio
def radio_art():
    W, H = 760, 1280; a = AR.Art(W, H, '#8d9092', ss=1); d = AR.Art(W, H, '#808c80', ss=1); f = lambda h, r, m: '#%02x%02x%02x' % (h, r, m); d.rect(0, 0, W, H, f(150, 118, 0)); a.rect(0, 0, W, H, '#3a3c40')
    x0, y0, x1, y1 = 44, 60, 716, 380; a.rect(x0, y0, x1, y1, '#0d0c0b', r=18); d.rect(x0, y0, x1, y1, f(70, 60, 0), r=18); gx0, gy0, gx1, gy1 = 70, 86, 690, 300; a.rect(gx0, gy0, gx1, gy1, '#c9851f', r=8); d.rect(gx0, gy0, gx1, gy1, f(60, 14, 0), r=8)
    for i in range(12): a.rect(gx0 + i * 8, gy0 + i * 5, gx1 - i * 8, gy1 - i * 5, '#ffcf6a0e', r=8)
    ink = '#2a1405'; X = lambda q: gx0 + 40 + (q - 87) / 22 * (gx1 - gx0 - 80)
    for i in range(23): q = 87 + i; big = q in (88, 92, 96, 100, 104, 108); a.line([(X(q), 206), (X(q), 170 if big else 188)], ink, 5 if big else 3); (a.text(X(q), 144, str(q), 'oswald', 44, ink) if big else None)
    a.line([(gx0 + 24, 206), (gx1 - 24, 206)], ink, 4); a.text(gx0 + 60, 262, 'FM', 'archivo', 40, ink); a.text(gx1 - 74, 262, 'MHz', 'oswald', 36, ink); [a.line([(X(87) + k * 27, 250), (X(87) + k * 27, 272)], '#2a140566', 3) for k in range(4, 18)]
    a.line([(X(97.3), gy0 + 4), (X(97.3), gy1 - 4)], '#c01a10', 8); a.text(x0 + 24, 342, 'HALDEN', 'archivo', 38, '#c9ccd0', 'lm'); a.text(x1 - 80, 342, 'POCKET FM', 'cond', 30, '#9a9da2', 'rm'); a.ell(x1 - 36, 342, 11, 11, '#8a1810')
    r = 13.5; n = 0
    for j in range(23):
        for i in range(20):
            x, y = 74 + i * 33 + (16.5 if j % 2 else 0), 452 + j * 32
            if x < 716: a.ell(x, y, r, r, '#050505'); d.ell(x, y, r, r, f(6, 200, 0))
    a.rect(0, 1206, W, 1212, '#16171a'); d.rect(0, 1206, W, 1212, f(90, 120, 0)); im = a.done().convert('RGB'); q = np.asarray(im, np.float32); fr = AR.fractal(W, H, 5, 3, 6)[..., None]; q = q * (0.86 + 0.24 * fr); sc = Image.new('L', (W, H), 0); dr = ImageDraw.Draw(sc); rn = random.Random(4)
    for _ in range(70): x, y, t, l = rn.random() * W, rn.random() * H, rn.uniform(-.5, .5) + rn.choice((0, 1.4)), rn.uniform(10, 120); dr.line([(x, y), (x + math.cos(t) * l, y + math.sin(t) * l)], fill=rn.randint(30, 110), width=rn.choice((1, 1, 2)))
    m = np.asarray(sc, np.float32)[..., None] / 255; q = q * (1 - m) + np.array([150, 150, 148.]) * m; A, B = os.path.join(ART, 'radio_c.png'), os.path.join(ART, 'radio_d.png'); Image.fromarray(np.clip(q, 0, 255).astype(np.uint8)).save(A); d.done().convert('RGB').filter(ImageFilter.GaussianBlur(1.2)).save(B); return A, B


@item
def radio():
    p = Item('radio', 7); W, D, H = 0.070, 0.024, 0.116; bk = pla('rdb', '#1b1b1d', 0.52, '#6e6e70', 0.6); gr = pla('rdg', '#3a3c40', 0.48, '#8c8e90', 0.6); cr = met('rdc', '#c2c4c6', 0.16, 1, 0.03, 0.5); ru = pla('rdr', '#141415', 0.8, None, 0.6); A, B = radio_art()
    front = bx((W, 0.0118, H), (0, -0.0061, H / 2), gr, b=0.0042, seg=3); back = bx((W, 0.0118, H), (0, 0.0061, H / 2), bk, b=0.0042, seg=3); p.add(front, back); pw, ph = W - 0.0068, H - 0.0068; e = lambda q: 0.0009 * max(0, 1 - min(q, 1 - q) / 0.02) ** 2
    pn = sheet(lambda u, v: ((u - .5) * pw, -0.01212 - 0.0005 + e(u) + e(v), H / 2 + (v - .5) * ph), 16, 20, drawn('rdp', A, B, 0.0011, dirt=D_(0.5, 0.004, 0.3, '#4a4030')), (1, 1)); p.add(idx_uv(pn, 20, pw / ph, 1.5))
    def wheel(r, t, n):
        o = lathe([(0, 0), (r - 0.0008, 0), (r, 0.0006), (r, t - 0.0006), (r - 0.0008, t), (0, t)], look=ru, n=n * 4)
        for v in o.data.vertices:
            q = math.hypot(v.co.x, v.co.y)
            if q > r * 0.9: a = math.atan2(v.co.y, v.co.x); k = 1 - 0.045 * (math.cos(a * n) < 0); v.co.x *= k; v.co.y *= k
        return o
    for r, z, n in ((0.0125, 0.088, 26), (0.0095, 0.060, 20)):
        M = T(W / 2 - r + 0.0030, 0.0032, z) @ R(90, 0, 0); hi = apply(wheel(r, 0.0062, n), M); lo = apply(lathe([(0, 0), (r, 0), (r, 0.0062), (0, 0.0062)], look=ru, n=18), M); p.sculpt(hi, 0, low=lo)
    p.add(bx((0.0016, 0.0074, 0.021), (W / 2 + 0.0001, 0.0001, 0.088), gr, b=0.0006), apply(lathe([(0.0014, 0.0012), (0.0032, 0.0012), (0.0036, 0)], look=cr, n=12), T(-W / 2, -0.004, 0.092) @ R(0, -90, 0)), apply(cy(0.0016, 0.0006, (0, 0, 0.0006), look_of('hole', color='#050505', rough=1.0), n=8, b=0), T(-W / 2, -0.004, 0.092) @ R(0, -90, 0)))
    z = H + 0.0016; p.add(bx((0.009, 0.0070, 0.0042), (-0.0290, 0.0060, H + 0.0010), bk, b=0.0009), bx((0.0052, 0.0064, 0.0026), (0.0270, 0.0060, H + 0.0004), bk, b=0.0006), lay_x([(0.0022, -0.0265), (0.0022, 0.000), (0.0018, 0.0002), (0.0018, 0.012), (0.0014, 0.0122), (0.0014, 0.0230), (0.0022, 0.0236), (0.0024, 0.0262), (0.0016, 0.0278), (0, 0.0280)], cr, 10, 0.0060, z))    # the aerial, pushed in and folded down
    cd = look('rdcord', scan='hessian_230', size=0.03, color='#1d1d20', rough=0.95, dirt=D_(0.6, 0.002, 0.4, '#5a5040')); L0 = Vector((-W / 2 + 0.002, 0.0062, 0.108)); lug = apply(lathe([(0.0014, 0), (0.0026, 0.0004), (0.0026, 0.0024), (0.0014, 0.0028)], look=cr, n=10), T(L0.x - 0.0035, L0.y, L0.z) @ R(90, 0, 0)); p.add(lug)
    P = curve([L0 + Vector((-0.003, 0, 0.0005)), (-0.0415, 0.008, 0.094), (-0.0465, 0.012, 0.050), (-0.0500, 0.008, 0.014), (-0.0560, -0.006, 0.0018), (-0.0660, -0.030, 0.0016), (-0.0560, -0.052, 0.0016), (-0.0370, -0.044, 0.0016), (-0.0420, -0.022, 0.0017), (-0.0480, -0.004, 0.008), (-0.0450, 0.006, 0.046), (-0.0410, 0.004, 0.092), L0 + Vector((-0.003, -0.001, 0.0002))], 6); p.add(tube(P, 0.0015, cd, 5), apply(bx((0.0060, 0.0044, 0.0080), (0, 0, 0), ru, b=0.0010), T(-0.0438, 0.0062, 0.072) @ R(0, -6, 0)))
    p.ship(512, hold='box', ao=0.012, icon=dict(az=-24, el=16))


def lay_x(prof, lk, n, y, z): return apply(lathe(prof[::1], look=lk, n=n), T(0, y, z) @ R(0, 90, 0))


@item
def earphones():
    p = Item('earphones', 10); wh = pla('epw', '#d9d4c6', 0.45, None, 0.55, '#6a5a40'); si = pla('eps', '#8f9092', 0.55, None, 0.6); go_ = met('epj', '#c8a050', 0.18, 1, 0, 0.4); bl = pla('epb', '#2a2a2c', 0.5, None, 0.4); r = 0.00115; Q = []
    n = 36; turns = 2.7
    for i in range(int(turns * n) + 1): t = i / n; a = t * math.tau + 2.2; R0 = 0.031 + 0.0045 * N3(t * 1.7, 3) + 0.0016 * t; Q.append(Vector((-0.012 + 0.004 * N3(t, 8) + R0 * 1.08 * math.cos(a), 0.010 + 0.004 * N3(t, 5) + R0 * 0.92 * math.sin(a), r + 0.0016 * t + 0.0010 * max(0, N3(t * 3, 2)))))
    d0 = (Q[0] - Q[1]).normalized(); lead = curve([Q[0] + d0 * 0.030 + Vector((0.004, 0.0, 0)), Q[0] + d0 * 0.014 + Vector((0.001, 0, 0)), Q[0]], 5); d1 = (Q[-1] - Q[-2]).normalized(); y_ = Vector((0.030, -0.030, r + 0.0008)); tail = curve([Q[-1], Q[-1] + d1 * 0.016 + Vector((0, 0, -0.0010)), y_ + Vector((-0.010, 0.006, 0.0002)), y_], 6); tail = [Vector(q) for q in tail]; path = [Vector(q) for q in (*lead[:-1], *Q, *tail[1:])]
    for q in path: q.z = max(q.z, r)
    p.add(tube(path, r, wh, 5)); jd = (path[0] - path[2]).normalized(); jd.z = 0; Mj = T(path[0].x, path[0].y, 0.0030) @ jd.to_track_quat('Z', 'Y').to_matrix().to_4x4()
    p.add(apply(lathe([(0.0012, -0.004), (0.0022, -0.002), (0.0030, 0.0), (0.0030, 0.0125), (0.0024, 0.0135)], look=wh, n=12), Mj), apply(lathe([(0.0024, 0.0135), (0.00175, 0.0137), (0.00175, 0.0186)], look=go_, n=10), Mj), apply(lathe([(0.00178, 0.0186), (0.00178, 0.0191)], look=bl, n=10), Mj), apply(lathe([(0.00175, 0.0191), (0.00175, 0.0226)], look=go_, n=10), Mj), apply(lathe([(0.00178, 0.0226), (0.00178, 0.0231)], look=bl, n=10), Mj), apply(lathe([(0.00175, 0.0231), (0.00175, 0.0244), (0.0011, 0.0252), (0.0017, 0.0262), (0.0010, 0.0276), (0, 0.0279)], look=go_, n=10), Mj))
    yd = (tail[-1] - tail[-3]).normalized(); p.add(apply(bx((0.0052, 0.0036, 0.0105), (0, 0, 0.002), wh, b=0.0012, seg=2), T(y_.x, y_.y, 0.0021) @ yd.to_track_quat('Z', 'Y').to_matrix().to_4x4()))
    for s, B, dr in ((1, (0.056, -0.010, 0.0062), (0.75, 0.55, 0.05)), (-1, (0.046, -0.054, 0.0062), (0.55, -0.72, 0.08))):
        d = Vector(dr).normalized(); B = Vector(B); st = B + Vector((-0.0035 * d.y * s - d.x * 0.004, 0.0035 * d.x * s - d.y * 0.004, 0)); w = [Vector(q) for q in curve([y_ + yd * 0.006, y_ + yd * 0.014 + Vector((0, 0.004 * s, 0)), (y_ + st) / 2 + Vector((0.006, 0.006 * s, -0.001)), st + Vector((-0.010 * d.x, -0.010 * d.y, -0.0040)), st], 5)]; [setattr(q, 'z', max(q.z, 0.0009)) for q in w]; p.add(tube(w, 0.0009, wh, 5))
        M = T(*B) @ d.to_track_quat('Z', 'Y').to_matrix().to_4x4(); p.add(apply(lathe([(0, -0.0068), (0.0034, -0.0066), (0.0050, -0.0052), (0.0054, -0.0020), (0.0050, 0.0010), (0.0036, 0.0034), (0.0024, 0.0046), (0.0024, 0.0060)], look=wh, n=16), M), apply(lathe([(0.0044, -0.00672), (0.0040, -0.00705), (0, -0.0071)][::-1], look=met('epc', '#a8aaac', 0.25, 1, 0), n=14), M), apply(lathe([(0.0026, 0.0052), (0.0050, 0.0046), (0.0062, 0.0056), (0.0060, 0.0076), (0.0046, 0.0104), (0.0028, 0.0120), (0.0018, 0.0119), (0.0016, 0.0100), (0, 0.0098)], look=si, n=16), M), apply(lathe([(0.0010, -0.0055), (0.0017, -0.004), (0.0019, 0.003)], look=wh, n=8), T(*st) @ (Vector((d.x, d.y, 0.5))).normalized().to_track_quat('Z', 'Y').to_matrix().to_4x4()))
    p.ship(512, hold='small', ao=0.006, icon=dict(az=-14, el=54))


# ------------------------------------------------------------------ the note
def note_art():
    W, H = 1000, 1420; a = AR.Art(W, H, '#e2d6b2'); rn = random.Random(8); y0, dy = 196, 62
    for i in range(20): a.line([(0, y0 + i * dy), (W, y0 + i * dy + 1)], '#5f86b0c0', 3.4)
    a.line([(122, 0), (124, H)], '#c0483ec0', 3.6); T_ = ['To whoever was listening.', '', 'The serum is from Ines,', 'she has two.', 'The seeds are from my wife,', 'who would want them', 'in the ground.', 'Biscuit ate the biscuits.', '', 'Shut the door behind you.', '', '                          - W.P.']
    im = a.done().convert('RGBA'); L_ = Image.new('L', im.size, 0); f = AR.font('hand', 78); d = ImageDraw.Draw(L_)
    for i, t in enumerate(T_):
        x = 158 + rn.uniform(-8, 10); y = y0 + i * dy * 1.0 + 0.0
        for ch in t: d.text((x, y + rn.uniform(-2.4, 2.4)), ch, font=f, fill=rn.randint(176, 235), anchor='ls'); x += f.getlength(ch) + rn.uniform(-0.8, 1.2)
    m = np.asarray(L_, np.float32) / 255; g = AR.fractal(W, H, 260, 5, 2); m = m * np.clip(0.45 + g * 0.9, 0, 1); sm = np.asarray(L_.filter(ImageFilter.GaussianBlur(9)), np.float32) / 255; m = np.clip(m + sm * 0.16 * AR.fractal(W, H, 7, 9, 3), 0, 1); q = np.asarray(im.convert('RGB'), np.float32); q = q * (1 - m[..., None]) + np.array([62, 62, 68.]) * m[..., None]
    pw = Image.new('L', (520, 520), 0); e = ImageDraw.Draw(pw); e.polygon([(260, 262), (322, 296), (368, 372), (346, 424), (298, 418), (260, 404), (222, 418), (174, 424), (152, 372), (198, 296)], fill=255); e.ellipse((146, 330, 232, 426), fill=255); e.ellipse((288, 330, 374, 426), fill=255); e.ellipse((206, 258, 314, 360), fill=255)   # the paw of a middling dog
    for cx, cy_, rx, ry in ((132, 266, 36, 54), (208, 176, 38, 60), (312, 176, 38, 60), (388, 266, 36, 54)): e.ellipse((cx - rx, cy_ - ry, cx + rx, cy_ + ry), fill=255); e.ellipse((cx - 8 + (cx - 260) * .09, cy_ - ry - 34, cx + 8 + (cx - 260) * .09, cy_ - ry - 10), fill=200)
    pw = pw.rotate(24, resample=Image.BICUBIC).resize((400, 400), Image.LANCZOS).filter(ImageFilter.GaussianBlur(3)); M = np.zeros((H, W), np.float32); x, y = 580, 985; M[y:y + 400, x:x + 400] = np.asarray(pw, np.float32) / 255; dg = Image.fromarray((M * 255).astype(np.uint8)); drag = np.asarray(Image.fromarray((np.roll(np.asarray(dg), (26, -34), (0, 1)))).filter(ImageFilter.GaussianBlur(14)), np.float32) / 255; fr = AR.fractal(W, H, 34, 11, 5); M = np.clip(np.clip(M * 1.5 - (1 - fr) * 0.95, 0, 1) * 0.85 + drag * fr * 0.32, 0, 0.9)
    q = q * (1 - M[..., None]) + np.array([86, 62, 40.]) * M[..., None]; A = os.path.join(ART, 'walts_note.png'); AR.finish(Image.fromarray(np.clip(q, 0, 255).astype(np.uint8)).convert('RGBA'), 'walts_note', scuff=0.10, stain=0.45, fade=0.08, crease=0.5, path=A); return A


@item
def walts_note():
    p = Item('walts_note', 6); W, L_ = 0.148, 0.210; pic = note_art(); D1 = D_(0.4, 0.003, 0.3, '#7a6444'); lk = printed('wn', pic, under=('#d9cfae', 0.95, 0), rough=0.9, fibre=0.35, crinkle=0.35, dirt=D1); bk_ = look('wnb', color='#e2d8b8', rough=0.94, mottle=0.08, dirt=D1)
    fold = [0.0, 0.345, 0.672, 1.0]; ang = [math.radians(-19), 0.0, math.radians(27)]                 # folded in three, opened again, and it remembers
    def spine(v):
        s = (v - .5) * L_; a, b = (fold[1] - .5) * L_, (fold[2] - .5) * L_; y, z = s, 0.0
        if s < a: q = a - s; y, z = a - q * math.cos(ang[0]), q * math.sin(-ang[0]) * (1 - 0.30 * q / (L_ / 3))
        if s > b: q = s - b; y, z = b + q * math.cos(ang[2]), q * math.sin(ang[2]) * (1 - 0.22 * q / (L_ / 3))
        return y, z
    def f(u, v, up=0.0): y, z = spine(v); x = (u - .5) * W; ed = max(0, abs(u - .5) - .36) / .14; return (x * (1 - 0.004 * ed), y + 0.0008 * N3(u * 4, 3), max(0.0002, z + 0.0012 + 0.0011 * N3(u * 3.2, v * 4.4, 6) + 0.0022 * ed ** 2 * (0.6 + N3(v * 3, u * 2, 9)) + 0.0010 * math.exp(-((v - .345) / .008) ** 2) + 0.0010 * math.exp(-((v - .672) / .008) ** 2)) + up)
    hi = idx_uv(sheet(lambda u, v: f(u, v, 0.0003), 60, 110, lk, (1, 1)), 110, W / L_, 1.0)
    vs = [0, .08, .17, .26, .335, .345, .355, .43, .51, .59, .662, .672, .682, .76, .84, .92, 1.0]; lo = idx_uv(sheet(lambda u, v: f(u, vs[round(v * 16)], 0.0003), 12, 16, lk, (1, 1)), 16, W / L_, 1.0)
    for l, q in zip(lo.data.loops, lo.data.uv_layers['src'].data): i, j = divmod(l.vertex_index, 17); q.uv = (i / 12, vs[j])
    under = sheet(lambda u, v: f(1 - u, vs[round(v * 16)], 0.0), 12, 16, bk_, (W, L_)); under['boost'] = 0.4; p.sculpt(hi, 0, low=lo); p.add(under); p.ship(512, hold='flat', ao=0.01, icon=dict(az=-16, el=52))


# ------------------------------------------------------------------ wire netting, shared by the traps
NET = (0.050, 0.0433)                                                                    # one tile: two meshes of 25 mm
def net_look():
    """chicken wire: a tile of hexagons, the upright sides twisted; its alpha is the wire"""
    N, M = 384, 332; w, h = NET; yy, xx = np.mgrid[0:M, 0:N]; X, Y = (xx + .5) / N * w, (1 - (yy + .5) / M) * h; best = np.full((M, N), 9.0); hgt = np.zeros((M, N)); a = 0.025; s = h / 3 * 0.98
    segs = []
    for i in range(-1, 4):
        for j in range(-1, 3):
            cx, cy_ = a * (i + 0.5 * (j % 2)), h / 2 * j; t = h / 2; e = t * 0.30; segs += [((cx, cy_ - e), (cx, cy_ + e), 1), ((cx, cy_ + e), (cx + a / 2, cy_ + t - e), 0), ((cx, cy_ + e), (cx - a / 2, cy_ + t - e), 0)]
    for (x0, y0), (x1, y1), tw in segs:
        dx, dy = x1 - x0, y1 - y0; l2 = dx * dx + dy * dy; k = np.clip(((X - x0) * dx + (Y - y0) * dy) / l2, 0, 1); px, py = X - x0 - k * dx, Y - y0 - k * dy; r = 0.00062
        if tw: ph = k * math.pi * 3.0; o = 0.00055 * np.cos(ph); dd = np.minimum(np.abs(px - o), np.abs(px + o)); dd = np.hypot(dd, np.where((k <= 0) | (k >= 1), py, 0)); q = np.sqrt(np.clip(1 - (dd / r) ** 2, 0, 1)) * (1 + 0.3 * np.sin(ph) * np.sign(px))
        else: dd = np.hypot(px, py); q = np.sqrt(np.clip(1 - (dd / r) ** 2, 0, 1))
        d = dd - r; best = np.minimum(best, d); hgt = np.maximum(hgt, q)
    al = np.clip(0.5 - best / (w / N) / 1.4, 0, 1); f = sum(np.sin(math.tau * (a_ * xx / N + b_ * yy / M) + c_) for a_, b_, c_ in ((1, 1, 0.3), (2, -1, 1.7), (3, 2, 4.0), (1, -3, 2.2), (5, 1, 0.9), (4, -4, 3.1))) / 6; ru = np.clip(f * 2.4 - 0.35, 0, 1)[..., None]; c = np.array([140, 143, 140.]) * (0.80 + 0.35 * hgt[..., None]); c = c * (1 - ru) + np.array([104, 70, 44.]) * ru
    H_ = np.pad(hgt * 0.00062, 1, 'wrap'); gx = (H_[1:-1, 2:] - H_[1:-1, :-2]) / (2 * w / N); gy = (H_[:-2, 1:-1] - H_[2:, 1:-1]) / (2 * h / M); n = np.dstack([-gx, -gy, np.ones_like(gx)]); n /= np.linalg.norm(n, axis=2, keepdims=True); P = [os.path.join(kit.WORK, 'net_' + k + '.png') for k in 'anr']
    Image.fromarray(np.dstack([np.clip(c, 0, 255), al * 255]).astype(np.uint8), 'RGBA').save(P[0]); Image.fromarray(((n * .5 + .5) * 255).astype(np.uint8)).save(P[1]); Image.fromarray(np.dstack([np.full((M, N), 255), 105 + 120 * ru[..., 0], 220 - 190 * ru[..., 0]]).astype(np.uint8)).save(P[2])
    kit.ship_maps('it_wire_net', *P, alpha=True); kit.material('it_wire_net', maps='it_wire_net', alpha='blend', two_sided=True); return bpy.data.materials.get('it_wire_net') or bpy.data.materials.new('it_wire_net')


def net(fn, nu, nv, uvf, lk):
    """a piece of netting; uvf(u, v) -> metres on the flat net"""
    o = sheet(fn, nu, nv, lk, (1, 1)); uv = o.data.uv_layers['src']
    for l, q in zip(o.data.loops, uv.data): i, j = divmod(l.vertex_index, nv + 1); a, b = uvf(i / nu, j / nv); q.uv = (a / NET[0], b / NET[1])
    uv.name = 'bake'; [setattr(q, 'use_smooth', True) for q in o.data.polygons]; return o


brass = lambda: met('snbr', '#b98c3a', 0.24, 1.0, 0, 0.5, '#e2c074', 0.4, 0.0005, 0.002, '#3a2410')
def cord_look(name, a='#6a5230', b='#a88a58', c='#cdb488'): return mk(name, lambda g: (lambda f: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', f, 0.6), g.m('MULTIPLY', nz(g, 30, 4), 0.4)), ((0.34, a), (0.5, b), (0.66, c))), rough=0.95, h=f))(nz(g, 1.0, 3, 0.6, g.coord('src'), stretch=(2600, 260, 1))), bump=0.0006, dirt=dict(color='#3a2814', k=0.8, dist=0.004, haze=0.35))


@item
def snare():
    p = Item('snare', 6); L_ = 0.350; r0 = 0.0112; cut = 0.235
    pale = mk('snw', lambda g: (lambda n: dict(col=ramp3(g, n, ((0.33, '#8a6a42'), (0.5, '#c09a68'), (0.66, '#dcc096'))), rough=0.8, h=n))(g.m('ADD', g.m('MULTIPLY', nz(g, 1.0, 5, 0.6, stretch=(210, 210, 9)), 0.75), g.m('MULTIPLY', nz(g, 26, 4), 0.25))), bump=0.0010, dirt=dict(color='#3a2a18', k=0.7, dist=0.006, haze=0.4)); bark = look('snb', scan='bark_brown_02', size=0.16, tint='#b0a08c', rough=0.96, dirt=dict(color='#1c140c', k=0.6, dist=0.004, haze=0.3), bump=0.7)
    def rad(a, z):
        t = z / 0.034; k = math.floor(t); f = t - k; s = 0.0
        for q, w_ in ((k, 1 - f), (k + 1, f)): h = (a + q * 1.93 + 0.7 * N3(q * 3.1)) % (math.tau / 6) - math.tau / 12; s += w_ * (math.cos(math.tau / 12) / math.cos(h))                      # each stroke of the knife leaves a flat
        r = r0 * (1.0 + 0.05 * N3(z * 9, 4)); r = r * (s * 1.02 if z < cut + 0.012 * math.sin(a * 2 + 1) + 0.006 * N3(a * 2, 7) else 1.10 + 0.05 * noise.fractal(Vector((math.cos(a) * 3, math.sin(a) * 3, z * 60)), 1.0, 2.0, 4)); return r * min(1.0, 0.10 + (z / 0.062) ** 0.85) if z < 0.062 else r
    ax = lambda z: (0.0030 * math.sin(z * 9), 0.0022 * N3(z * 7, 2))
    def body(nu, nv): o = sheet(lambda u, v: (lambda a, z: (ax(z)[0] + rad(a, z) * math.cos(a), ax(z)[1] + rad(a, z) * math.sin(a), z))(u * math.tau, v * L_), nu, nv, pale, (math.tau * r0, L_)); o.data.materials.append(bark); [setattr(q, 'material_index', 1) for q in o.data.polygons if q.center.z > cut + 0.012 * math.sin(math.atan2(q.center.y, q.center.x) * 2 + 1)]; return o
    hi, lo = body(110, 260), body(12, 22); hi = shadesm(hi); top = sheet(lambda u, v: (lambda a, q: (ax(L_)[0] + q * rad(a, L_) * math.cos(a), ax(L_)[1] + q * rad(a, L_) * math.sin(a), L_ + 0.0009 * (1 - q)))(u * math.tau, 1 - v), 12, 2, rings('snr', tone=('#8a6a42', '#c09a68', '#dcc096')), (0.03, 0.01)); p.sculpt(hi, 0, low=lo); p.add(top); br = brass(); r = 0.0011; zt = 0.304; c = Vector(ax(zt)).to_3d()
    wr = [c + Vector((math.cos(t) * (r0 * 1.12 + r), math.sin(t) * (r0 * 1.12 + r), zt - 0.006 + 0.0026 * t / math.tau + 0.0006 * math.sin(t * 2.3))) for t in np.linspace(math.pi * 0.5, math.tau * 4 + math.pi * 0.5 - 1.2, 58)]; p.add(tube(wr, r, br, 5)); C = Vector((0.108, 0.0, 0.262)); Rl = 0.056; E = C + Vector((-Rl * math.cos(0.55), 0, Rl * math.sin(0.55))); A = wr[-1]
    arm = curve([A, A + Vector((0.010, -0.0005, 0.0010)), (A + E) / 2 + Vector((0, -0.0010, 0.0035)), E + Vector((-0.006, 0, 0.002))], 7); p.add(*twine_round(arm, 0.0016, br, 2, 4)); d = Vector((0.55, 0, -0.84)).normalized()
    eye = [E + Vector((0.0052 * math.cos(t), 0.0010 * math.sin(t * .5), 0.0052 * math.sin(t))) for t in np.linspace(0, math.tau, 15)[:-1]]; p.add(tube(eye, r, br, 5, closed=True)); loop = [C + Vector((-(Rl + 0.0018 * math.sin(3 * t + 1)) * math.cos(t), 0.0016 * math.sin(2 * t) + 0.0012 * (t / math.tau), (Rl + 0.0022 * math.sin(2 * t)) * math.sin(t))) for t in np.linspace(0.55, 0.55 + math.tau, 45)]; p.add(tube(loop + [loop[-1] + Vector((-0.010, 0.003, 0.012))], r, br, 5))
    kn = [E + Vector((-0.004, 0, 0.0014)) + Vector((0.0004 * k, 0.0026 * math.cos(k * 1.1), 0.0026 * math.sin(k * 1.1))) for k in np.linspace(-6, 6, 26)]; p.add(tube(kn, r * 0.9, br, 5)); tg = [A - Vector((0, 0, 0.010)), A + Vector((0.004, -0.010, -0.014)), A + Vector((0.001, -0.014, -0.024)), A + Vector((-0.004, -0.010, -0.030))]; p.add(tube(curve([wr[0], wr[0] + Vector((-0.006, 0.002, -0.004)), wr[0] + Vector((-0.012, -0.002, -0.014)), wr[0] + Vector((-0.010, -0.004, -0.024))], 4), r, br, 5)); p.ship(512, hold='long', ao=0.012, icon=dict(az=-24, el=12))


def shadesm(o): [setattr(q, 'use_smooth', True) for q in o.data.polygons]; return o


# ------------------------------------------------------------------ the box
@item
def box_trap():
    p = Item('box_trap', 2.4); rn = random.Random(12); W, L_, H, t = 0.350, 0.700, 0.350, 0.016; wd = [look('btw%d' % i, scan='rough_wood', size=0.72, tint=c, rough=0.9, dirt=dict(color='#3a2a18', k=0.6, dist=0.012, haze=0.4), wear=dict(color='#d8c4a0', rough=0.95, r=0.0018, k=0.35), bump=1.3) for i, c in enumerate(('#d8bc94', '#b9a284', '#c8b49a'))]; st = met('btn', '#5a4a40', 0.6, 0.7, 0.5); nails = []; hy = -L_ / 2 + 0.007; hz = H - t - 0.002
    def pl(size, at, g, k=0.0012): o = bx([s - (0.002 if i != g else rn.uniform(0, 0.006)) for i, s in enumerate(size)], at, rn.choice(wd), (0, 0, 0), b=0.0015, grain=g, seg=1); apply(o, T(*at) @ R(*[rn.uniform(-.5, .5) if i == int(np.argmin(size)) else 0 for i in range(3)]) @ T(*[-q for q in at])); return o
    def nail(x, y, z, ax_): nails.append(apply(lathe([(0.0044, 0), (0.0040, 0.0009), (0, 0.0012)], look=st, n=7), T(x, y, z) @ {'z': R(0, 0, 0), 'x': R(0, 90, 0), '-x': R(0, -90, 0), 'y': R(-90, 0, 0), '-y': R(90, 0, 0)}[ax_]))
    b = [pl((W - 0.01, 0.045, 0.018), (0, y, 0.009), 0) for y in (-0.26, 0.26)]; b += [pl((0.112, L_ - 0.03, t), (x, 0, 0.018 + t / 2), 1) for x in (-0.113, 0, 0.113)]; hs = (H - t - 0.018) / 3
    for s in (1, -1):
        for k in range(3):
            b.append(pl((t, L_ - 0.032, hs), (s * (W / 2 - t / 2), 0, 0.018 + hs * (k + .5)), 1)); [nail(s * (W / 2 - 0.0008), y, 0.018 + hs * (k + .5) + rn.uniform(-.015, .015), 'x' if s > 0 else '-x') for y in (-0.318, 0.318)]
        b += [pl((0.024, 0.024, H - 2 * t - 0.02), (s * (W / 2 - t - 0.012), y, 0.018 + t + (H - 2 * t - 0.02) / 2), 2) for y in (-0.318, 0.318)]
    for x in (-0.1155, 0, 0.1155): b.append(pl((0.1145, t, H - 0.004), (x, L_ / 2 - t / 2, (H - 0.004) / 2), 2)); [nail(x + rn.uniform(-.03, .03), L_ / 2 - 0.0008, z, 'y') for z in (0.030, 0.325)]
    for y in (-0.290, -0.200, 0.180, 0.270): b.append(pl((W, 0.089, t), (0, y, H - t / 2), 0)); [nail(x, y + rn.uniform(-.02, .02), H - 0.0010, 'z') for x in (-0.160, 0.160)]
    b += [pl((0.022, 0.296, 0.012), (s * 0.1625, -0.0110, H - t + 0.0085), 1) for s in (1, -1)]; [nail(s * 0.1625, y, H - t + 0.0137, 'z') for s in (1, -1) for y in (-0.12, 0.0, 0.10)]; [nail(x, y, 0.018 + t - 0.0008, 'z') for x in (-0.113, 0, 0.113) for y in (-0.26, 0.26)]
    p.add(*b, *nails); nails = []; lk = net_look(); p.clear('body', net(lambda u, v: ((u - .5) * 0.330, -0.160 + 0.305 * v, H - t + 0.0012 - 0.010 * math.sin(math.pi * u) * math.sin(math.pi * v)), 6, 6, lambda u, v: (u * 0.330, v * 0.305), lk))
    le = look('btl', scan='brown_leather', size=0.12, tint='#8a6a4c', rough=0.75, dirt=D_(0.6, 0.003, 0.4)); d = [pl((0.1125, 0.014, 0.316), (x, hy - 0.0085 - 0.0075, 0.014 + 0.158), 2) for x in (-0.1135, 0, 0.1135)]; d += [pl((0.330, 0.012, 0.036), (0, hy - 0.0085 - 0.0205, z), 0) for z in (0.075, 0.245)]; [nail(x + s * 0.02, hy - 0.0348, z + 0.006 * s, '-y') for x in (-0.1135, 0, 0.1135) for z in (0.075, 0.245) for s in (1, -1)]; body_nails = []
    for x in (-0.100, 0.100):                                                           # hinges cut from a belt
        d += [bx((0.034, 0.0034, 0.052), (x, hy - 0.0170 - 0.0066, hz - 0.024), le, b=0.0008), sheet(lambda u, v, x=x: (x + (u - .5) * 0.034, hy - 0.0236 + 0.018 * (1 - math.cos(v * math.pi / 2)) - 0.0, hz + 0.002 + 0.0165 * math.sin(v * math.pi / 2)), 2, 5, le, (0.034, 0.03), thick=0.0030)]; [nail(x + s * 0.008, hy - 0.0254, hz - 0.034, '-y') for s in (1, -1)]; body_nails.append(bx((0.034, 0.040, 0.0034), (x, hy + 0.0130, H + 0.0013), le, b=0.0008)); body_nails += [apply(lathe([(0.0044, 0), (0.0040, 0.0009), (0, 0.0012)], look=st, n=7), T(x + s * 0.008, hy + 0.022, H + 0.0028)) for s in (1, -1)]
    cd = cord_look('btc'); d.append(tube(curve([(-0.018, hy - 0.0350, 0.082), (-0.014, hy - 0.044, 0.070), (0.0, hy - 0.047, 0.058), (0.014, hy - 0.044, 0.070), (0.018, hy - 0.0350, 0.082)], 4), 0.0030, cd, 6)); p.add(*body_nails); p.part('door', *d, *nails, at=(0, hy, hz), shift=T(0, -0.50, 0))
    sr = 0.0072; Ls = 0.258; sx, sy, sz = -Ls / 2, -0.245, H + sr + 0.0008; bark = look('bts', scan='bark_brown_02', size=0.16, tint='#a89478', rough=0.95, dirt=dict(color='#1c140c', k=0.6, dist=0.004, haze=0.3), bump=0.6); n = 14; S_ = [tube([(sx + Ls * i / n, sy + 0.0016 * N3(i * .5, 3), sz + 0.0010 * N3(i * .5, 7)) for i in range(n + 1)], [sr * (1 + 0.10 * N3(i * .8, 5)) * (0.62 if i == n - 2 else 1) for i in range(n + 1)], bark, 9)]
    S_ += [tube([(sx + 0.150 + 0.0046 * k / 10, sy + (sr + 0.0016) * math.cos(k / 10 * math.tau), sz + (sr + 0.0016) * math.sin(k / 10 * math.tau)) for k in range(41)], 0.0017, cd, 5), tube(curve([(sx + 0.1684, sy - 0.0088, sz), (sx + 0.176, sy - 0.022, H + 0.0022), (sx + 0.150, sy - 0.046, H + 0.0020), (sx + 0.100, sy - 0.040, H + 0.0020), (sx + 0.086, sy - 0.018, H + 0.0021)], 4), 0.0017, cd, 5)]; p.part('stick', *S_, at=(sx, sy, sz), shift=T(0, -0.55, 0.25)); p.ship(1024, hold='two', ao=0.05, centre=False, icon=dict(az=-34, el=22, pose=dict(door=(None, (-65, 0, 0)), stick=((0.115, -0.500, 0.0), (0, -90, 0)))))


@item
def fish_trap():
    p = Item('fish_trap', 4); R0, L_ = 0.173, 0.800; zc = R0 + 0.0024; y0, y1 = -L_ / 2, L_ / 2; rod = met('ftr', '#77756e', 0.5, 0.85, 0.35, 0.7, '#a8a8a0', 0.3, 0.0010, 0.006, '#3a4028', 24); lk = net_look(); ring = lambda y, r, w_, n=30, s=0: tube([(r * math.cos(a) * (1 + 0.006 * math.sin(2 * a + s)), y + 0.0020 * math.sin(3 * a + s), zc + r * math.sin(a)) for a in np.linspace(0, math.tau, n + 1)[:-1]], w_, rod, 5, closed=True)
    ys = (y0, -0.135, 0.135, y1); p.add(*[ring(y, R0, 0.0026, 30, i) for i, y in enumerate(ys)]); fi, fr = -0.165, 0.055; p.add(ring(fi, fr, 0.0020, 16, 2)); da = [math.radians(a) for a in (45, 135, 225, 315)]; p.add(*[tube([(R0 * 0.985 * math.cos(a), y, zc + R0 * 0.985 * math.sin(a)) for y in (y0, 0, y1)], 0.0021, rod, 5) for a in da]); p.add(*[tube([(R0 * math.cos(a), y0, zc + R0 * math.sin(a)), (fr * math.cos(a), fi, zc + fr * math.sin(a))], 0.0015, rod, 4) for a in [x + math.pi / 4 for x in da]])
    nx = round(math.tau * R0 / NET[0]) * NET[0]; b_ = lambda a, v: R0 - 0.0045 * math.sin(math.pi * ((v * 3) % 1)) * (0.6 + 0.4 * math.sin(a * 5 + v * 9))
    skin = net(lambda u, v: (b_(u * math.tau, v) * math.cos(u * math.tau - math.pi / 2), y0 + L_ * v, zc + b_(u * math.tau, v) * math.sin(u * math.tau - math.pi / 2)), 30, 12, lambda u, v: (u * nx, v * L_), lk); sl = math.hypot(R0 - fr, fi - y0); tot = sl * R0 / (R0 - fr); sa = R0 / tot
    fun = net(lambda u, v: (lambda a, r: (r * math.cos(a), y0 + (fi - y0) * v, zc + r * math.sin(a)))(u * math.tau - math.pi / 2, R0 + (fr - R0) * v), 24, 4, lambda u, v: ((tot - sl * v) * math.cos(u * math.tau * sa), (tot - sl * v) * math.sin(u * math.tau * sa)), lk); end = net(lambda u, v: (lambda a, r: (r * math.cos(a), y1 - 0.004 * (1 - v), zc + r * math.sin(a)))(u * math.tau, R0 * v), 24, 2, lambda u, v: (R0 * v * math.cos(u * math.tau), R0 * v * math.sin(u * math.tau)), lk); p.clear('body', skin, fun, end)
    tie = met('ftt', '#8f8a7a', 0.45, 0.9, 0.3); rn = random.Random(3)
    for y in ys:                                                                        # wire that ties the net to the hoops
        for k in range(5): a = k * math.tau / 5 + rn.uniform(0, 1.0) + y; c = Vector((R0 * math.cos(a), y, zc + R0 * math.sin(a))); u = Vector((math.cos(a), 0, math.sin(a))); w = Vector((-math.sin(a), 0, math.cos(a))); p.add(tube([c + (u * math.cos(q) + Vector((0, 1, 0)) * math.sin(q)) * 0.0038 + w * (0.0022 * q / math.tau - 0.002) for q in np.linspace(0, math.tau * 2, 13)], 0.0009, tie, 3, caps=False))
    g = bx((0.030, 0.0016, 0.014), (0.0, y1 + 0.003, zc + 0.055), met('ftg', '#8a8a84', 0.4, 0.9, 0.3), b=0.0004); hk = tube(curve([(0.0, y1 + 0.004, zc + 0.060), (0.004, y1 + 0.010, zc + 0.080), (0.0, y1 + 0.008, zc + 0.100), (-0.004, y1 + 0.004, zc + 0.092)], 4), 0.0014, rod, 5); p.add(g, hk); rp = cord_look('ftp', '#4a4a34', '#8a8058', '#b8ac84'); rr = 0.0052; zt = zc + R0; Q = curve([(0.0, 0.1290, zt + 0.0065), (0.014, 0.108, zt + 0.020), (0.046, 0.070, zt + 0.0060), (0.092, 0.030, zt - 0.0205), (0.118, 0.052, zt - 0.0420), (0.098, 0.105, zt - 0.0235), (0.052, 0.128, zt + 0.0040), (0.016, 0.142, zt + 0.0150), (-0.004, 0.1420, zt + 0.0060), (-0.010, 0.1350, zt - 0.0075), (-0.004, 0.1270, zt - 0.0060), (0.004, 0.1290, zt + 0.0060)], 6)
    p.sculpt(join(twine_round(Q, rr, rp, 3, 7)), 0, low=tube(Q[::2] + [Q[-1]], rr * 1.04, rp, 6)); kn = [Vector((0.006, 0.133, zt + 0.0100)) + Vector((0.0070 * math.cos(q), 0.0062 * math.sin(q), 0.0035 * math.sin(q * 1.5 + 1))) for q in np.linspace(0, math.tau * 1.6, 22)]; p.sculpt(join(twine_round(kn, rr * 0.9, rp, 3, 6)), 0, low=tube(kn[::2] + [kn[-1]], rr * 0.95, rp, 6)); p.ship(512, hold='two', ao=0.03, centre=False, icon=dict(az=-40, el=18))


if __name__ == '__main__': go()
