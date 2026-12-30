"""How the wardrobe is made: cloth folded into a pile (an exact surface that runs over the edges and under), pattern pieces
painted flat in metres (print, seams, pockets: colour and height), collars, cowls, soft shapes stuffed from an outline."""
from contents import *
from cloths import weave
import art as AR
from PIL import Image, ImageDraw, ImageFilter
from mathutils.geometry import delaunay_2d_cdt


# ------------------------------------------------------------------ a flat drawing of the garment, in metres
class Pat:
    def __init__(s, name, w, h, px=1100): s.name = name; s.w, s.h, s.k = w, h, px / w; s.W, s.H = px, int(px * h / w); s.a = AR.Art(s.W, s.H, '#00000000', ss=2); s.hi = Image.new('L', (s.W, s.H), 128); s.r = random.Random(sum(map(ord, name)))
    oy = 0.0
    def p(s, x, y): return ((x + s.w / 2) * s.k, (s.h / 2 - y - s.oy) * s.k)
    def raised(s, pts, amt=40, soft=1.2):
        """a piece of cloth sewn on: higher than what is round it, its edge shaded"""
        l = Image.new('L', s.hi.size, 0); ImageDraw.Draw(l).polygon([s.p(*q) for q in pts], fill=255); l = l.filter(ImageFilter.GaussianBlur(soft)); a = np.asarray(s.hi, np.float32) + np.asarray(l, np.float32) / 255 * amt; s.hi = Image.fromarray(np.clip(a, 0, 255).astype(np.uint8)); s.a.poly([s.p(*q) for q in pts], None, '#00000040', 0.0010 * s.k); return s
    def fill(s, pts, c): s.a.poly([s.p(*q) for q in pts], c); return s
    def groove(s, pts, w=0.0014, amt=60, c='#00000050'):
        l = Image.new('L', s.hi.size, 0); ImageDraw.Draw(l).line([s.p(*q) for q in pts], fill=255, width=max(1, int(w * s.k)), joint='curve'); l = l.filter(ImageFilter.GaussianBlur(w * s.k * 0.35)); a = np.asarray(s.hi, np.float32) - np.asarray(l, np.float32) / 255 * amt; s.hi = Image.fromarray(np.clip(a, 0, 255).astype(np.uint8))
        if c: s.a.line([s.p(*q) for q in pts], c, w * s.k)
        return s
    def stitch(s, pts, c='#d8d0b8', dash=0.0026, gap=0.0012, w=0.0007):
        """a row of stitches, each a little sunk at its ends"""
        d = ImageDraw.Draw(s.hi)
        for a, b in zip(pts, pts[1:]):
            n = max(1, int(math.dist(a, b) / (dash + gap)))
            for i in range(n):
                t0, t1 = i / n, (i + dash / (dash + gap)) / n; q = [(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t) for t in (t0, t1)]; s.a.line([s.p(*x) for x in q], c, w * s.k); d.line([s.p(*x) for x in q], fill=150, width=max(1, int(w * s.k)))
        return s
    def seam(s, pts, c='#d8d0b8', off=0.0028, two=True, amt=60, **k):
        s.groove(pts, amt=amt); 
        for o in ((off, off + 0.0042) if two else (off,)): s.stitch(shift(pts, o), c, **k)
        return s
    def text(s, x, y, t, f, size, c, w=None, **k): s.a.text(*s.p(x, y), t, f, size * s.k, c, w=w * s.k if w else None, **k); return s
    def done(s, scuff=0.0):
        im = s.a.done()
        if scuff: a = np.asarray(im, np.float32).copy(); f = AR.fractal(s.W, s.H, 90, 5, 4) * (0.6 + 0.4 * AR.fractal(s.W, s.H, 5, 6, 3)); a[..., 3] *= np.clip(1 - np.clip((f - 0.62) * 7, 0, 1) * scuff, 0, 1); im = Image.fromarray(a.astype(np.uint8), 'RGBA')
        c, h = os.path.join(ART, s.name + '_c.png'), os.path.join(ART, s.name + '_h.png'); a = np.asarray(im).copy(); 
        im.save(c); s.hi.filter(ImageFilter.GaussianBlur(0.8)).save(h); return s


def shift(pts, o):
    """a line moved sideways"""
    P = [Vector(q) for q in pts]; out = []
    for i, q in enumerate(P): d = (P[min(i + 1, len(P) - 1)] - P[max(i - 1, 0)]).normalized(); out.append((q.x - d.y * o, q.y + d.x * o))
    return out
def rect(x0, y0, x1, y1): return [(x0, y0), (x1, y0), (x1, y1), (x0, y1)]
def closed(P): return [*P, P[0]]
def arcp(cx, cy_, rx, ry, a0, a1, n=16): return [(cx + rx * math.cos(math.radians(a0 + (a1 - a0) * i / n)), cy_ + ry * math.sin(math.radians(a0 + (a1 - a0) * i / n))) for i in range(n + 1)]


_lum = {}
def lumr(asset):
    """dark and light of a scan (linear), so that any of them can be given a colour"""
    if asset not in _lum: d = ph(asset, '1k', 'tex'); f = [os.path.join(d, x) for x in os.listdir(d) if x.startswith('Diffuse')][0]; a = (np.asarray(Image.open(f).convert('RGB').resize((256, 256)), np.float32) / 255) ** 2.2 @ np.array([.2126, .7152, .0722]); _lum[asset] = [float(q) for q in np.percentile(a, [4, 96])]
    return _lum[asset]


def cl(name, scan, size, color=None, pat=None, base=None, lo=0.55, hi=1.25, rough=0.95, nk=1.0, bump=0.0016, fade=None, fuzz=0.0, dk=0.45, dc='#3a3020', wear=None, metal=0.0, sat=1.0, val=1.0, prnt=1.0, extra=None, coarse=0.15, turn=0):
    """cloth: a scanned weave given a colour (or a pattern `base(g, light)`), what is drawn on it, a little dirt"""
    a, b_ = lumr(scan)
    def fn(g):
        c = phmap(g, scan, size, turn=turn); l = g.ramp(grey(g, c), a, b_); n = nz(g, 9, 5, 0.6)
        if base: col = base(g, l)
        elif color: q = lin(color); col = g.mix(l, [x * lo for x in q], [min(1, x * hi) for x in q])
        else: col = hsv(g, c, 0.5, sat, val)
        if fade: col = g.mix(g.m('MULTIPLY', g.ramp(n, 0.44, 0.62), 0.5), col, lin(fade))
        R_ = rough; h = g.m('MULTIPLY', nz(g, 45, 4), coarse)
        if fuzz: h = g.m('ADD', h, g.m('MULTIPLY', nz(g, 900, 3), fuzz))
        if pat:
            s = sep(g, g.coord('src')); v = comb(g, g.m('ADD', g.m('DIVIDE', s[0], pat.w), 0.5), g.m('ADD', g.m('DIVIDE', s[1], pat.h), 0.5)); im = bpy.data.images.load(os.path.join(ART, pat.name + '_c.png'), check_existing=True); t = g.add('ShaderNodeTexImage', image=im); t.extension = 'CLIP'; g.put(t.inputs[0], v); ink = g.mix(1.0, t.outputs[0], g.mix(l, (0.80, 0.80, 0.80), (1.08, 1.08, 1.08)), 'MULTIPLY'); col = g.mix(g.m('MULTIPLY', t.outputs[1], prnt), col, ink); hh = g.img(os.path.join(ART, pat.name + '_h.png'), v, True); hh.node.extension = 'EXTEND'; h = g.m('ADD', h, grey(g, hh))
        d = dict(col=col, rough=R_, metal=metal, nrm=phnor(g, scan, size, nk, turn=turn), h=h)
        if extra: d = extra(g, d)
        return d
    return mk(name, fn, bump=bump, dirt=dict(color=dc, k=dk, dist=0.012, haze=0.30), wear=wear)


# ------------------------------------------------------------------ folded cloth
def wrinkle(x, y, seed, a=1.0):
    """long soft folds and a few sharp creases"""
    w = 0.55 * noise.fractal(Vector((x * 7 + seed, y * 9, seed * 1.7)), 1.0, 2.0, 3); q = Vector((x * 6.5 + 1.5 * N3(x * 4, y * 4, seed), y * 13 + 1.5 * N3(y * 4, x * 4, seed + 5), seed)); r = 1 - abs(noise.noise(q)) * 2.2; q2 = Vector((x * 15 + 3 * N3(x * 5, y * 5, seed + 9), y * 8, seed + 3)); r2 = 1 - abs(noise.noise(q2)) * 2.4; return a * (w + 0.75 * max(0, r) ** 3 - 0.45 * max(0, r2) ** 4)


def axis(h0, h1, r0, r1, n, m, under):
    a = [-(h0 - r0) - math.pi * r0 - under] + [-(h0 - r0) - math.pi * r0 * (1 - i / m) for i in range(m)]; c = list(np.linspace(-(h0 - r0), h1 - r1, n + 1)); b = [h1 - r1 + math.pi * r1 * (i + 1) / m for i in range(m)] + [h1 - r1 + math.pi * r1 + under]; return a + c + b


def slab(w, d, z1, lk, seed, rad, fine=True, wob=0.004, wr=0.0022, disp=None, at=(0, 0), rz=0.0, n=None, under=0.012, org=(0, 0), out=None):
    """one fold of cloth, its top at z1; rad: how round it is on the left, right, front and back; UVs in metres on the unfolded cloth.
    out(s, q): cloth coordinates where the garment ends or is cut away (returns True to leave out)"""
    rl, rr, rf, rb = rad; n = n or (120 if fine else 7); m = 14 if fine else 4; X = axis(w / 2, w / 2, rl, rr, n, m, under); Y = axis(d / 2, d / 2, rf, rb, n, m, under); ix0, ix1, iy0, iy1 = w / 2 - rl, w / 2 - rr, d / 2 - rf, d / 2 - rb; M = T(at[0], at[1], 0) @ R(0, 0, rz)
    def pos(s, q):
        ox = s + ix0 if s < -ix0 else s - ix1 if s > ix1 else 0.0; oy = q + iy0 if q < -iy0 else q - iy1 if q > iy1 else 0.0; e = math.hypot(ox, oy); bx_, by = s - ox, q - oy
        if e < 1e-9: x, y, z, N = s, q, z1, Vector((0, 0, 1))
        else:
            dx, dy = ox / e, oy / e; r = (rl if ox < 0 else rr) * dx * dx + (rf if oy < 0 else rb) * dy * dy; a = min(e / r, math.pi); ex = max(0.0, e - math.pi * r); k = r * math.sin(a) - ex; k += wob * N3(bx_ * 9 + seed, by * 9, seed * 2.3 + (3 if abs(ox) > abs(oy) else 0)) * math.sin(a) ** 0.5 if a < math.pi else 0; x, y, z = bx_ + dx * k, by + dy * k, z1 - r * (1 - math.cos(a)); N = Vector((dx * math.sin(a), dy * math.sin(a), math.cos(a)))
        v = Vector((x, y, z)); k = wr * wrinkle(s, q, seed) + (disp(s, q) if disp else 0.0); v += N * k * (1.0 if N.z > -0.3 else 0.2); return v
    bm = bmesh.new(); uvl = bm.loops.layers.uv.new('src'); G_ = [[bm.verts.new(M @ pos(s, q)) for q in Y] for s in X]
    for i in range(len(X) - 1):
        for j in range(len(Y) - 1):
            if out and out((X[i] + X[i + 1]) / 2, (Y[j] + Y[j + 1]) / 2): continue
            f = bm.faces.new((G_[i][j], G_[i + 1][j], G_[i + 1][j + 1], G_[i][j + 1])); f.smooth = True
            for l, (a, b) in zip(f.loops, ((i, j), (i + 1, j), (i + 1, j + 1), (i, j + 1))): l[uvl].uv = (X[a] + org[0], Y[b] + org[1])
    bmesh.ops.delete(bm, geom=[v for v in bm.verts if not v.link_faces], context='VERTS'); return new_obj('slab', bm, lk)


def pile(p, w, d, t, n, top, side, seed=1, disp=None, wr=0.0022, target=None, shrink=0.012, round_=True, sag=0.10, cage=0.006, lo_n=8, wob=0.004, back_open=False, z0=0.0, frw=None):
    """a garment folded into `n` layers, the last fold running over the front edge; returns a function giving the height of its top"""
    H = t * n; hi, lo = [], []; r = random.Random(seed); r_ = t * 0.52
    for k in range(n - 1):
        q = dict(at=(r.uniform(-.004, .004), (0.35 * H if round_ else 0.0) * 0.55 + r.uniform(-.003, .003)), rz=r.uniform(-1.2, 1.2), wob=wob, wr=wr * 0.8, disp=disp, org=(r.uniform(-.1, .1), r.uniform(-.1, .1))); a = (w - shrink * r.random(), d - (0.38 * H if round_ else 0.004) - 0.006 * r.random(), t * (k + 1), side, seed + k * 3 + 1, (r_,) * 4); hi.append(slab(*a, n=60, **q)); lo.append(slab(*a, fine=False, n=5, **q))
    a = (w, d, H, top, seed, (r_, r_, H * 0.50 if round_ else r_, r_)); q = dict(wob=wob, wr=wr, disp=disp); hi.append(slab(*a, **q)); lo.append(slab(*a, fine=False, n=lo_n, **q)); Hi, Lo = join(hi), join(lo)
    sg = lambda v: Vector((v.x, v.y, z0 + max(0.0, v.z) * (1 + sag * 1.6 * N3(v.x * 5, v.y * 5, seed) - 0.10 * (abs(v.x) / (w / 2)) ** 4 - (0.12 * max(0, v.y / (d / 2)) ** 4))))
    deform(Hi, sg); deform(Lo, sg); prune(Lo, 60); bt = BVHTree.FromObject(Hi, bpy.context.evaluated_depsgraph_get())
    if target: thin(Lo, target)
    p.sculpt(Hi, 0, low=Lo); p.cage = cage
    def z(x, y): h = bt.ray_cast(Vector((max(-w / 2 + r_, min(w / 2 - r_, x)), min(d / 2 - r_ * 1.3, y), 1)), Vector((0, 0, -1)))[0]; return h.z if h else z0 + H
    return z


def strip(pa, pb, z, lk, prof, nu=22, thick=0.0016, size=None, noise_=0.0008, seed=1):
    """cloth between two lines on the garment (each a function 0..1 -> (x, y)); prof: [(across 0..1, height), ...] or a function of u giving it"""
    A, B = (curve(q, 8) if len(q) < 30 else q for q in (pa, pb)); at = lambda P, u: (lambda i, t: Vector(P[i]).lerp(Vector(P[min(i + 1, len(P) - 1)]), t))(int(u * (len(P) - 1)), u * (len(P) - 1) % 1)
    P0 = prof(0) if callable(prof) else prof; nv = len(P0) - 1; L_ = sum(math.dist(A[i], A[i + 1]) for i in range(len(A) - 1)); W = sum(math.dist(a, b) for a, b in zip(P0, P0[1:]))
    def f(u, v): pr = prof(u) if callable(prof) else prof; k, h = pr[int(round(v * nv))]; q = at(A, u).lerp(at(B, u), k); return (q.x, q.y, z(q.x, q.y) + h + noise_ * N3(u * 9, v * 4, seed))
    o = sheet(f, nu, nv, lk, size or (L_, max(0.02, max(math.dist(a, b) for a, b in zip(A[::20], B[::20])))))
    if thick: m = o.modifiers.new('s', 'SOLIDIFY'); m.thickness = thick; m.offset = 0; realize(o)
    return smooth(o, 60)


NECK_IN = [(-0.010, -0.040), (-0.040, -0.022), (-0.058, 0.010), (-0.046, 0.042), (0.0, 0.054), (0.046, 0.042), (0.058, 0.010), (0.040, -0.022), (0.010, -0.040)]
def collar(z, lk, y, k=1.0, tip=(0.050, -0.105), spread=0.030, hh=0.017, nu=26, thick=0.0018, back=None):
    """a turned-down collar: stand, roll, leaf with its points"""
    N = [(x * k, y + b * k) for x, b in NECK_IN]; O = [(-tip[0] * k, y + tip[1] * k), (-0.074 * k - spread * 0.4, y - 0.030 * k), (-0.080 * k - spread * 0.35, y + 0.012 * k), (-0.056 * k - spread * 0.25, y + 0.048 * k + spread * 0.55), (0, y + 0.058 * k + spread)]; O = O + [(-a, b) for a, b in O[:-1][::-1]]
    def pr(u): f = 0.45 + 0.55 * math.sin(math.pi * u) ** 0.7; h = hh * f; return [(-0.10, 0.0012), (-0.04, h * 0.72), (0.05, h), (0.20, h * 0.86), (0.55, h * 0.42 + 0.002), (0.85, 0.0050), (1.0, 0.0034)]
    return strip(N, O, z, lk, pr, nu, thick)


def cowl(path, rad, lk, seed=1, nu=90, nv=40, amp=0.24, flat=0.85, low=(20, 9), gather=0.0):
    """a gathered roll of cloth along a path: hood lying down, scarf, waistband. (fine, coarse)"""
    P = [Vector(q) for q in curve(path, 10)]; m = len(P) - 1; Rr = [q[0] for q in curve([(r, 0) for r in rad], max(1, int(math.ceil(m / (len(rad) - 1)))))]
    def f(u, v):
        i = min(m - 1, int(u * m)); t = u * m - i; c = P[i].lerp(P[i + 1], t); d = (P[min(m, i + 2)] - P[max(0, i - 1)]).normalized(); s = d.cross(Vector((0, 0, 1))).normalized(); r = Rr[min(len(Rr) - 1, int(u * (len(Rr) - 1)))] * (min(1, math.sin(math.pi * min(max(u, 0.012), 0.988)) * 5) ** 0.5); a = v * math.tau; fo = 1 + amp * noise.noise(Vector((u * 5 + seed, math.cos(a) * 1.7, math.sin(a) * 1.7 + u * 3))) + amp * 0.55 * noise.noise(Vector((u * 13, math.cos(a) * 3 + seed, math.sin(a) * 3))) + gather * (max(0, 1 - abs(noise.noise(Vector((u * 3.2 + seed, math.cos(a) * 2.6, math.sin(a) * 2.6)))) * 3.4) ** 2 - 0.35); return c + (s * math.cos(a) + Vector((0, 0, 1)) * math.sin(a) * flat) * r * fo
    L_ = sum((a - b).length for a, b in zip(P, P[1:])); rm = max(rad); return sheet(f, nu, nv, lk, (L_, math.tau * rm)), sheet(f, *low, lk, (L_, math.tau * rm))


def dropped(z, pts, dz=0.0): return [(x, y, z(x, y) + dz) for x, y in pts]
def button(z, x, y, r=0.0055, look_=None, holes=4, dz=0.0014, tilt=(0, 0)):
    lk = look_ or look_of('btnw', color='#d8d0bc', rough=0.3, dirt=D_(0.4, 0.002, 0.2)); o = [lathe([(0, 0.0013), (r * 0.66, 0.0012), (r * 0.76, 0.0020), (r * 0.95, 0.0016), (r, 0.0006), (r * 0.9, 0.0)][::-1], look=lk, n=14)]
    if holes: o += [cy(r * 0.13, 0.0003, (r * 0.3 * math.cos(a), r * 0.3 * math.sin(a), 0.0015), look_of('bth', color='#2a241c', rough=0.9), n=5, b=0) for a in np.radians([45, 135, 225, 315][:holes])]
    return [apply(q, T(x, y, z(x, y) + dz) @ R(tilt[0], tilt[1], 20)) for q in o]
def rivets(z, pts, r=0.0040, c='#a8642e', dz=0.0008): lk = met_('rvt' + c[1:], c); return [apply(lathe([(r, 0), (r * 0.95, 0.0010), (r * 0.6, 0.0016), (r * 0.5, 0.0010), (0, 0.0010)], look=lk, n=12), T(x, y, z(x, y) + dz)) for x, y in pts]
def met_(name, c, rough=0.34): return look_of(name, color=c, rough=rough, metal=1.0, dirt=D_(0.5, 0.0015, 0.2), wear=dict(color='#e0d8c8', rough=rough * .8, metal=1, r=0.0006, k=0.35))


def zipper(z, P, w=0.012, tooth='#b8b4a8', tape='#1c1c1e', slider=None, step=0.0026, dz=0.0014, n_=None):
    """a zip along a line: two tapes, its teeth as one ribbed strip, the slider with its tab"""
    Q = [Vector(q) for q in (curve(P, 8) if len(P) < 12 else P)]; L_ = sum((a - b).length for a, b in zip(Q, Q[1:])); tp = look_of('zt' + tape[1:], color=tape, rough=0.8, dirt=D_(0.4, 0.002, 0.3)); th = tooth
    lk = bpy.data.materials.get('zz' + th[1:]) or mk('zz' + th[1:], lambda g: (lambda s: (lambda v: dict(col=g.mix(v, lin('#17150f'), lin(th)), rough=0.35, metal=g.m('MULTIPLY', v, 0.95), h=v))(g.ramp(g.m('SINE', g.m('MULTIPLY', s[0], math.tau / 0.0030)), -0.35, 0.25)))(sep(g, g.coord('src'))), bump=0.0010); ps = lambda dx, dzz: (lambda u, v: (lambda i, t: (lambda c, d: (c.x - d.y * (dx[0] + (dx[1] - dx[0]) * v), c.y + d.x * (dx[0] + (dx[1] - dx[0]) * v), z(c.x, c.y) + dzz(v)))(Q[i].lerp(Q[min(i + 1, len(Q) - 1)], t), (Q[min(i + 1, len(Q) - 1)] - Q[max(i - 1, 0) if i == len(Q) - 1 else i]).normalized()))(min(len(Q) - 1, int(u * (len(Q) - 1))), u * (len(Q) - 1) % 1))
    n = n_ or max(6, min(30, int(L_ / 0.012))); a = sheet(ps((-w / 2, w / 2), lambda v: dz * 0.6), n, 1, tp, (L_, w)); b = sheet(ps((-0.0024, 0.0024), lambda v: dz + 0.0010 * math.sin(math.pi * v)), n, 2, lk, (L_, 0.005)); uv = b.data.uv_layers['src'].data
    for l, q in zip(b.data.loops, uv): i, j = divmod(l.vertex_index, 3); q.uv = (i / n * L_, j / 2 * 0.005)
    out = [a, b]
    if slider is not None:
        k = slider * (len(Q) - 1); i = min(len(Q) - 2, int(k)); c = Q[i].lerp(Q[i + 1], k - i); d = (Q[i + 1] - Q[i]).normalized(); an = math.degrees(math.atan2(d.y, d.x)); m = met_('zs' + th[1:], th); out += [apply(o, T(c.x, c.y, z(c.x, c.y) + dz) @ R(0, 0, an)) for o in (bx((0.0110, 0.0085, 0.0034), (0, 0, 0.0020), m, b=0.001), bx((0.0200, 0.0052, 0.0012), (-0.0130, 0.0015, 0.0030), m, (0, 4, 12), b=0.0003), cy(0.0014, 0.0040, (-0.0040, 0, 0.0040), m, (90, 0, 0), n=6, b=0))]
    return out


def tufts(PN, lk, L_=0.014, w=0.0028, droop=0.5, seed=1):
    """locks of fur: narrow bent spikes standing out of a surface so that its outline is not a line; PN: (point, direction)"""
    r = random.Random(seed); bm = bmesh.new(); u = bm.loops.layers.uv.new('src')
    for p, n in PN:
        n = n.normalized(); t = Vector((r.gauss(0, 1), r.gauss(0, 1), r.gauss(0, 1))); t = (t - n * t.dot(n)).normalized(); b = n.cross(t); l = L_ * r.uniform(0.6, 1.2); d = (n * 0.55 + t * 0.75 + Vector((0, 0, -droop * r.random()))).normalized(); o = Vector((r.random(), r.random())); q = p - n * 0.002; m = q + (n * 0.75 + t * 0.35).normalized() * l * 0.5; V = [bm.verts.new(q + b * w), bm.verts.new(q - b * w), bm.verts.new(m + b * w * 0.7), bm.verts.new(m - b * w * 0.7), bm.verts.new(m + d * l * 0.6)]
        for f in ((0, 1, 3, 2), (2, 3, 4)):
            fc = bm.faces.new([V[k] for k in f]); fc.smooth = True
            for lp, k in zip(fc.loops, f): lp[u].uv = o + Vector(((w if k in (0, 2) else -w) if k < 4 else 0, (0, 0, l * .5, l * .5, l)[k]))
    return new_obj('tufts', bm, lk)


# ------------------------------------------------------------------ soft things cut from an outline
def inside(P, q): return sum(((a.y > q.y) != (b.y > q.y)) and (q.x < (b.x - a.x) * (q.y - a.y) / (b.y - a.y + 1e-12) + a.x) for a, b in zip(P, P[1:] + P[:1])) % 2
def resample(P, step):
    P = [Vector(q) for q in P]; out = []
    for a, b in zip(P, P[1:] + P[:1]): m = max(1, int(round((b - a).length / step))); out += [a.lerp(b, i / m) for i in range(m)]
    return out


def puffy(outline, T_, lk, step, D=None, disp=None, under=True, base=0.35, sm=6, lift=None, back=None):
    """something stuffed: an outline (x, y) swelling to T_ in the middle; D: how far in from the edge it reaches its full height"""
    O = [Vector(q[:2]) for q in (curve(outline, sm, True) if sm else outline)]; bd = resample(O, step); D = D or T_ * 0.9; lo = Vector((min(q.x for q in bd), min(q.y for q in bd))); hi = Vector((max(q.x for q in bd), max(q.y for q in bd))); P = list(bd); fineB = resample(O, max(step * 0.6, 0.003)); B = np.array([list(q) for q in fineB]); i = 0; x = lo.x
    dist = lambda q: float(np.sqrt(((B - np.array([q.x, q.y])) ** 2).sum(1).min()))
    while x < hi.x:
        y = lo.y + (step / 2 if i % 2 else 0)
        while y < hi.y:
            q = Vector((x + step * 0.13 * N3(x * 50, y * 50), y))
            if inside(bd, q) and dist(q) > step * 0.62: P.append(q)
            y += step
        x += step * 0.87; i += 1
    V, E, F = delaunay_2d_cdt(P, [(k, (k + 1) % len(bd)) for k in range(len(bd))], [], 1, 1e-7)[:3]; bm = bmesh.new(); u = bm.loops.layers.uv.new('src'); H = []; nb = len(bd)
    for q in V: d = min(1.0, dist(q) / D); H.append(T_ * math.sqrt(max(0.0, 1 - (1 - d) ** 2)))
    lf = lift or (lambda x, y: 0.0); mid = T_ * base; up = [bm.verts.new((q.x, q.y, mid + h * (1 - base) + (disp(q.x, q.y, h / T_) if disp else 0) * min(1, h / T_ * 2) + lf(q.x, q.y))) for q, h in zip(V, H)]; dn = [a if h < 1e-6 else bm.verts.new((q.x, q.y, mid - h * base + lf(q.x, q.y))) for a, q, h in zip(up, V, H)] if under else None
    for f in F:
        for W_, s in ((up, 1), (dn, -1)) if under else ((up, 1),):
            v = [W_[k] for k in f][::s]
            if len(set(v)) < 3: continue
            try: fc = bm.faces.new(v)
            except ValueError: continue
            fc.smooth = True; fc.material_index = 1 if (s < 0 and back) else 0
            for l in fc.loops: l[u].uv = (l.vert.co.x, l.vert.co.y)
    bm.normal_update()
    if sum(f.normal.z for f in bm.faces if f.calc_center_median().z > mid) < 0: bmesh.ops.reverse_faces(bm, faces=bm.faces)
    o = new_obj('puffy', bm, lk)
    if back: o.data.materials.append(back)
    return o


def tag(z, x, y, w=0.030, h=0.018, art=None, rz=0, dz=0.0014, name='tag0'):
    """the woven label at the neck"""
    f = art or neck_tag(); o = sheet(lambda u, v: ((u - .5) * w, (v - .5) * h, 0.0006 * math.sin(v * 3)), 1, 2, printed(name, f, rough=0.7, fibre=0.4), (1, 1)); uv = o.data.uv_layers['src'].data
    for l, q in zip(o.data.loops, uv): i, j = divmod(l.vertex_index, 3); q.uv = (i, j / 2)
    o['aspect'] = w / h; isl(o, 1.4); return apply(o, T(x, y, z(x, y) + dz) @ R(0, 0, rz))
def neck_tag(t='HOLLIS MILLS', s='L', c='#e4dfd0', f='#2a2a2a', name='ntag'):
    q = os.path.join(ART, name + '.png')
    if not os.path.exists(q): a = AR.Art(300, 180, c); a.text(150, 52, t, 'oleo', 44, f, w=260); a.text(150, 112, s, 'archivo', 52, f); a.text(150, 158, '100% COTTON  -  MADE IN USA', 'condb', 17, f, w=270); a.done().save(q)
    return q
