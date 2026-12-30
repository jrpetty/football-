"""Bread, meat, fish, mushrooms, dishes, and dry goods in bags, boxes and drums."""
from contents import *
import labels1 as LB


def heap(p, objs, target, name='body', rays=60, k=1.0, two=False, **kw):
    """many fine things baked onto one thinned skin of what can be seen of them"""
    hi = join(flat(objs)); lo = copy(hi); prune(lo, rays, two=two); thin(lo, target); return p.sculpt(hi, 0, name, low=lo, k=k, **kw)


def stand(*objs): lo, hi = bounds(*flat(objs)); [apply(o, T(0, 0, -lo.z)) for o in flat(objs)]; return objs


# ------------------------------------------------------------------ bread
def crust(name='crust', stops=((0.32, '#5a2c0e'), (0.48, '#94571f'), (0.66, '#c08a48')), flour=0.0, topz=None):
    def fn(g):
        n = g.m('ADD', g.m('MULTIPLY', nz(g, 26, 5, 0.6), 0.6), g.m('MULTIPLY', nz(g, 220, 5, 0.65), 0.4)); z = sep(g, g.coord())[2]
        if topz: n = g.m('SUBTRACT', g.m('ADD', n, 0.10), g.m('MULTIPLY', g.ramp(z, topz[0], topz[1]), 0.22))
        c = ramp3(g, n, stops); bl = g.ramp(voro(g, 240), 0.22, 0.10); c = g.mix(g.m('MULTIPLY', bl, 0.35), c, lin('#d0a060')); r_ = 0.55
        if flour: f = g.m('MULTIPLY', g.ramp(g.m('ADD', nz(g, 40, 6, 0.7), g.m('MULTIPLY', nz(g, 600, 3), 0.25)), 0.56, 0.74), flour); c = g.mix(f, c, lin('#e6dcc6')); r_ = g.lerp(f, 0.55, 0.95)
        return dict(col=c, rough=r_, h=g.m('ADD', nz(g, 160, 6, 0.65), g.m('MULTIPLY', bl, 0.5)))
    return mk(name, fn, bump=0.0012)


def crumb(name='crumb', a='#c9a86c', b='#ecdcb4', mould=0.0):
    def fn(g):
        w = warp(g, g.coord(), 90, 0.004); p1 = g.ramp(voro(g, 330, vec=w), 0.34, 0.16); p2 = g.m('MULTIPLY', g.ramp(voro(g, 130, vec=w), 0.27, 0.15), g.ramp(nz(g, 40, 3), 0.42, 0.56)); p_ = g.m('MAXIMUM', g.m('MULTIPLY', p1, 0.6), p2); c = g.mix(nz(g, 60, 4), lin(a), lin(b)); c = g.mix(g.m('MULTIPLY', p_, 0.65), c, lin('#a07a42')); h = g.m('MULTIPLY', p_, -1.0); r_ = 0.92
        if mould:
            n = g.m('ADD', nz(g, 26, 5, 0.6), g.m('MULTIPLY', nz(g, 400, 4), 0.18)); f = g.ramp(n, 0.585, 0.62); c = g.mix(f, c, ramp3(g, n, [(0.59, '#d9dccb'), (0.63, '#8fa58c'), (0.70, '#4a6a58'), (0.78, '#2c4238')])); h = g.m('ADD', h, g.m('MULTIPLY', f, 1.6)); h = g.m('ADD', h, g.m('MULTIPLY', nz(g, 900, 3), f))
        return dict(col=c, rough=r_, h=h)
    return mk(name, fn, bump=0.0022)


def loaf_outline(w=0.100, h=0.105, n=9, sd=0):
    """the cut face of a tin loaf: straight sides, a shoulder that has spilled over, a domed top"""
    half = curve([(0.0, 0.0), (w * 0.40, 0.0), (w * 0.455, 0.004), (w * 0.470, h * 0.30), (w * 0.475, h * 0.56), (w * 0.505, h * 0.66), (w * 0.500, h * 0.80), (w * 0.38, h * 0.945), (w * 0.18, h * 0.99), (0.0, h)], 4); r = [(x, z) for x, z in half]; return r + [(-x, z) for x, z in r[-2:0:-1]]


def slab_of(outline, x0, x1, crust_, crumb_, nx=2, sd=0, wob=0.001, ends=(True, True), dome=0.0):
    """bread between two cuts across x"""
    bm = bmesh.new(); uvl = bm.loops.layers.uv.new('src'); m = len(outline); rows = []
    for i in range(nx + 1):
        t = i / nx; x = x0 + (x1 - x0) * t; k = 1.0
        if dome: k = min(1.0, (max(0.0, 1 - (1 - min(1, (x1 - x) / dome)) ** 2.4)) ** 0.42) if x > x1 - dome else 1.0
        rows.append([bm.verts.new((x, y * (0.10 + 0.90 * k) + wob * N3(x * 30, y * 40, z * 40 + sd), 0.5 * max(z0_[1] for z0_ in outline) * (1 - k) * 0.55 + z * (1 - 0.55 * (1 - k)) + wob * 2.2 * N3(x * 22 + 5, y * 30, sd))) for y, z in outline])
    for i in range(nx):
        for k in range(m): f = bm.faces.new((rows[i][k], rows[i + 1][k], rows[i + 1][(k + 1) % m], rows[i][(k + 1) % m])); f.smooth = True; f.material_index = 0
    for row, on in ((rows[0], ends[0]), (rows[-1], ends[1])):
        if on: c = bm.verts.new(sum((v.co for v in row), Vector()) / m); [setattr(bm.faces.new((row[k], row[(k + 1) % m], c)), 'material_index', 1) for k in range(m)]
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces); o = new_obj('loaf', bm, crust_); o.data.materials.append(crumb_); box_uv(o, 1); return smooth(o, 60)


@item
def bread():
    p = Item('bread', 9); a, b = crust(topz=(0.05, 0.10)), crumb(); ol = loaf_outline(); p.add(slab_of(ol, -0.030, 0.085, a, b, 26, 1, 0.0016, dome=0.022))
    s1 = slab_of(loaf_outline(sd=1), -0.0065, 0.0065, a, b, 1, 4); apply(s1, T(-0.052, -0.004, 0.0) @ R(0, -14, 5)); s2 = slab_of(loaf_outline(), -0.0065, 0.0065, a, b, 1, 9); apply(s2, T(-0.090, -0.030, 0.0068) @ R(0, 90, 62) @ T(0, 0, -0.05)); stand(s1); p.add(s1, s2); r = random.Random(2); p.add([apply(ico(r.uniform(0.0010, 0.0024), 1, b, (1, 1, 0.7)), T(-0.075 + r.gauss(0, 0.03), -0.06 + r.gauss(0, 0.02), 0.001)) for _ in range(9)]); p.ship(512, hold='small', ao=0.03, icon=dict(az=-38, el=30))


@item
def bread_fresh():
    p = Item('bread_fresh', 7); cr = crust('crustf', ((0.30, '#4a200a'), (0.46, '#8a4c18'), (0.66, '#bf8240')), flour=0.95); ear = crust('crusto', ((0.30, '#9a6224'), (0.5, '#c79048'), (0.68, '#e2bc7c')))
    cuts = [((-0.062, -0.030), (0.045, -0.052)), ((-0.075, 0.012), (0.075, -0.012)), ((-0.048, 0.052), (0.062, 0.030))]
    def seg(x, y, a, b): d = (b[0] - a[0], b[1] - a[1]); L2 = d[0] ** 2 + d[1] ** 2; t = max(0, min(1, ((x - a[0]) * d[0] + (y - a[1]) * d[1]) / L2)); return math.hypot(x - a[0] - d[0] * t, y - a[1] - d[1] * t), t
    o = ball(lambda a, t: ((math.sin(math.pi * t) ** 0.62) * 0.098 * (1 + 0.035 * N3(math.cos(a) * 1.5, math.sin(a) * 1.5, 3)), (0.052 - math.cos(math.pi * t) * 0.052 if t > 0.5 else 0.052 - 0.052 * abs(math.cos(math.pi * t)) ** 0.42) + 0.010 * math.exp(-((t - 1) / 0.35) ** 2)), cr, 150, 110); o.data.materials.append(ear)
    for v in o.data.vertices:
        if v.co.z < 0.03: continue
        x, y = v.co.x, v.co.y
        for a, b in cuts: d, t = seg(x, y, a, b); w = 0.0105 * math.sin(math.pi * min(1, max(0, t * 0.92 + 0.04))) ** 0.6; v.co.z += -0.0085 * math.exp(-(d / max(w * 0.62, 1e-4)) ** 2) + 0.0052 * math.exp(-((d - w * 1.25) / (w * 0.42 + 1e-4)) ** 2)
    puffed(o, 0.0014, 42, 3); [setattr(f, 'material_index', 1) for f in o.data.polygons if f.center.z > 0.03 and any((lambda q: q[0] < 0.0085 * math.sin(math.pi * min(1, max(0, q[1] * 0.92 + 0.04))) ** 0.6)(seg(f.center.x, f.center.y, a, b)) for a, b in cuts)]
    p.sculpt(o, 1900); p.ship(512, hold='two', ao=0.03, cage=0.003, icon=dict(az=-28, el=38))


# ------------------------------------------------------------------ meat
def meat_look(kind):
    raw, rot = kind == 'raw', kind == 'rot'
    def fn(g):
        uv = sep(g, g.coord('src')); q = g.m('POWER', g.m('MAXIMUM', g.m('SINE', g.m('MULTIPLY', uv[1], math.pi)), 0.0001), 0.35); a = g.m('COSINE', g.m('SUBTRACT', g.m('MULTIPLY', uv[0], math.tau), 1.9)); c3 = g.coord(); wob = g.m('MULTIPLY', g.m('SUBTRACT', nz(g, 60, 4), 0.5), 0.16)
        rim = g.m('MULTIPLY', g.ramp(g.m('ADD', q, wob), 0.865, 0.895), g.ramp(g.m('ADD', a, wob), -0.35, -0.15)); f1 = g.ramp(g.m('ABSOLUTE', g.m('SUBTRACT', nz(g, 34, 3, 0.5), 0.5)), 0.022, 0.010); f2 = g.m('MULTIPLY', g.ramp(g.m('ABSOLUTE', g.m('SUBTRACT', nz(g, 115, 5, 0.65), 0.5)), 0.026, 0.006), g.ramp(nz(g, 45, 3), 0.44, 0.60)); fat = g.m('MAXIMUM', rim, g.m('MAXIMUM', g.m('MULTIPLY', f1, 0.9), g.m('MULTIPLY', f2, 0.75)))
        gr = nz(g, 1.0, 5, 0.65, stretch=(170, 620, 170)); n = g.m('ADD', g.m('MULTIPLY', nz(g, 48, 5), 0.55), g.m('MULTIPLY', gr, 0.45))
        if raw: c = ramp3(g, n, [(0.33, '#5c0e10'), (0.47, '#8a1a1a'), (0.64, '#b03a34')]); c = g.mix(fat, c, ramp3(g, nz(g, 90, 4), [(0.35, '#d9b89a'), (0.65, '#efdcc4')])); return dict(col=c, rough=g.lerp(fat, 0.24, 0.36), h=g.m('ADD', gr, g.m('MULTIPLY', fat, 0.6)))
        c = ramp3(g, n, [(0.32, '#2c130a'), (0.47, '#5c2c14'), (0.65, '#94582c')]); c = g.mix(g.m('MULTIPLY', fat, 0.8), c, ramp3(g, nz(g, 90, 4), [(0.35, '#a86a28'), (0.65, '#d8a860')])); s = sep(g, warp(g, c3, 30, 0.006)); bar = g.ramp(g.m('SINE', g.m('MULTIPLY', g.m('ADD', s[0], g.m('MULTIPLY', s[1], 0.45)), math.tau / 0.019)), 0.50, 0.80); bar = g.m('MULTIPLY', bar, g.ramp(nz(g, 50, 5), 0.36, 0.52)); bar = g.m('MULTIPLY', bar, g.ramp(q, 0.99, 0.93)); c = g.mix(g.m('MULTIPLY', bar, 0.92), c, lin('#150b07'))
        return dict(col=c, rough=g.lerp(bar, 0.30, 0.55), h=g.m('SUBTRACT', g.m('ADD', gr, g.m('MULTIPLY', nz(g, 260, 5, 0.7), 0.9)), g.m('MULTIPLY', bar, 1.1)))
    return mk('meat' + kind, fn, bump=0.0016 if raw else 0.0020)


def chop(kind, s=1.0):
    def f(a, t):
        q = max(0, math.sin(math.pi * t)) ** 0.35; R0 = 0.056 * (1 + 0.16 * math.cos(a - 0.3) + 0.10 * math.cos(2 * a + 0.8) + 0.05 * math.cos(3 * a) + 0.025 * N3(math.cos(a) * 3, math.sin(a) * 3)); c = math.cos(math.pi * t); return R0 * q, -math.copysign(abs(c) ** 0.40, c) * 0.0135 * (1 + 0.10 * math.cos(a + 2)) + 0.0022 * N3(math.cos(a) * q * 3, math.sin(a) * q * 3, 1.0)
    o = ball(f, meat_look(kind), 110, 70); puffed(o, 0.0013, 60, 2)
    bl = mk('bone' + kind, lambda g: dict(col=g.mix(g.ramp(nz(g, 70, 5), 0.48, 0.64), ramp3(g, nz(g, 60, 4), [(0.35, '#cdb99a'), (0.65, '#e8dcc6')] if kind == 'raw' else [(0.35, '#8a6034'), (0.65, '#c09a64')]), lin('#a04a3c' if kind == 'raw' else '#3c1e0e')), rough=0.42, h=nz(g, 200, 5)), bump=0.0007)
    b = tube(curve([(-0.030, 0.018, 0.001), (-0.062, 0.030, 0.003), (-0.092, 0.034, 0.002), (-0.116, 0.030, 0.0)], 6), [0.0078, 0.0076, 0.0072, 0.0070, 0.0066, 0.0064, 0.0062, 0.0060, 0.0060, 0.0060, 0.0062, 0.0064, 0.0067, 0.0070, 0.0074, 0.0078, 0.0080, 0.0078, 0.0070], bl, 14, profile=[(math.cos(math.tau * i / 14) * 0.75, math.sin(math.tau * i / 14) * 1.25) for i in range(14)]); return o, b


@item
def raw_meat(): p = Item('raw_meat', 9); o, b = chop('raw'); stand(o, b); p.sculpt(o, 1300); p.add(b); p.ship(512, hold='small', ao=0.02, icon=dict(az=-24, el=48))
@item
def cooked_meat(): p = Item('cooked_meat', 9); o, b = chop('done'); [apply(x, S(0.95, 0.93, 1.08)) for x in (o, b)]; stand(o, b); p.sculpt(o, 1300); p.add(b); p.ship(512, hold='small', ao=0.02, icon=dict(az=-24, el=48))


@item
def jerky():
    p = Item('jerky', 8); r = random.Random(4); m = mk('jerk', lambda g: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 1.0, 6, 0.65, g.coord('src'), stretch=(420, 60, 1)), 0.6), g.m('MULTIPLY', nz(g, 60, 4), 0.4)), [(0.33, '#1c0a06'), (0.47, '#431a0e'), (0.60, '#6e3018'), (0.72, '#9a5a34')]), rough=g.m('ADD', 0.28, g.m('MULTIPLY', nz(g, 120, 4), 0.4)), h=g.m('ADD', nz(g, 1.0, 6, 0.7, g.coord('src'), stretch=(520, 50, 1)), g.m('MULTIPLY', g.ramp(nz(g, 900, 2), 0.62, 0.70), 0.8))), bump=0.0022, dirt=dict(color='#c4b08c', k=0.12, dist=0.004, haze=0.4)); hs = []
    los = []
    for i in range(7):
        L_, w = r.uniform(0.105, 0.150), r.uniform(0.022, 0.032); sd = i * 7.7
        def f(u, v, L_=L_, w=w, sd=sd):
            e = 1 - 0.55 * max(0, abs(v - .5) * 2 - 0.80) / 0.20; x = (u - .5) * w * e * (1 + 0.45 * N3(v * 5, u * 2, sd)) + 0.006 * N3(v * 2.2, 3, sd); tw = 0.42 * N3(v * 1.7, 7, sd); z = 0.0050 * noise.fractal(Vector((v * 5, u * 1.6, sd)), 1.0, 2.0, 4) + 0.004 * math.sin(v * 6 + sd); return (x * math.cos(tw), (v - .5) * L_, z + x * math.sin(tw))
        o = sheet(f, 14, 60, m, (w, L_), 0.0036); puffed(o, 0.0009, 180, sd); M = T(r.uniform(-0.030, 0.030), r.uniform(-0.034, 0.034) * (1 - i / 9), 0.004 + 0.0042 * max(0, i - 1)) @ R(r.uniform(-3, 3), r.uniform(-3, 3), 78 + r.uniform(-34, 34)); hs.append(apply(o, M)); los.append(apply(sheet(f, 4, 15, m, (w, L_), 0.0036), M))
    stand(*hs, *los); p.sculpt(join(hs), 0, low=prune(join(los), 60)); p.ship(512, hold='small', ao=0.02, cage=0.0025, icon=dict(az=-24, el=46))


# ------------------------------------------------------------------ fish
def fish_look(done):
    def fn(g):
        uv = g.coord('src'); s = sep(g, uv); u, v = s[0], s[1]; up = g.m('ADD', g.m('MULTIPLY', g.m('SINE', g.m('MULTIPLY', u, math.tau)), 0.5), 0.5); n = g.m('MULTIPLY', g.m('SUBTRACT', nz(g, 60, 5), 0.5), 0.28); body = g.ramp(v, 0.795, 0.780); sc = voro(g, 1.0, vec=comb(g, g.m('MULTIPLY', u, 62), g.m('MULTIPLY', v, 74), 0.0), rnd=0.35); scl = g.m('MULTIPLY', g.ramp(sc, 0.25, 0.62), body)
        gill = g.ramp(g.m('ABSOLUTE', g.m('SUBTRACT', v, g.m('SUBTRACT', 0.800, g.m('MULTIPLY', g.m('MULTIPLY', g.m('SUBTRACT', up, 0.45), g.m('SUBTRACT', up, 0.45)), 0.22)))), 0.007, 0.002); mouth = g.m('MULTIPLY', g.ramp(g.m('ABSOLUTE', g.m('SUBTRACT', up, 0.40)), 0.040, 0.010), g.ramp(v, 0.930, 0.945))
        sp = g.m('MULTIPLY', g.m('MULTIPLY', g.ramp(voro(g, 1.0, vec=comb(g, g.m('MULTIPLY', u, 30), g.m('MULTIPLY', v, 40), 3.0)), 0.30, 0.20), g.ramp(up, 0.52, 0.64)), 1.0)
        if not done:
            c = ramp3(g, g.m('ADD', up, n), [(0.10, '#d6d0c0'), (0.34, '#b5b1a2'), (0.50, '#b8806e'), (0.60, '#8d8a66'), (0.76, '#5a6038'), (0.96, '#2c3420')]); c = g.mix(g.m('MULTIPLY', scl, 0.40), c, lin('#2a2c22')); c = g.mix(g.m('MULTIPLY', sp, 0.85), c, lin('#17170f')); c = g.mix(g.m('MAXIMUM', gill, mouth), c, lin('#2a100c')); return dict(col=c, rough=g.m('ADD', 0.15, g.m('MULTIPLY', nz(g, 90, 4), 0.14)), metal=g.m('MULTIPLY', g.ramp(up, 0.75, 0.35), 0.35), h=g.m('SUBTRACT', g.m('MULTIPLY', scl, -0.8), g.m('MULTIPLY', g.m('MAXIMUM', gill, mouth), 3.0)))
        c = ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 55, 6, 0.65), 0.75), g.m('MULTIPLY', up, 0.18)), [(0.30, '#c88f44'), (0.44, '#a8651f'), (0.56, '#6a3611'), (0.70, '#241008')]); c = g.mix(g.m('MULTIPLY', scl, 0.30), c, lin('#2c1408')); bar = g.ramp(g.m('SINE', g.m('MULTIPLY', g.m('ADD', v, g.m('MULTIPLY', up, 0.10)), math.tau * 7.5)), 0.72, 0.92); c = g.mix(g.m('MULTIPLY', bar, 0.85), c, lin('#120805')); pe = g.m('MULTIPLY', g.ramp(g.m('ADD', nz(g, 34, 5, 0.6), g.m('MULTIPLY', g.m('ABSOLUTE', g.m('SUBTRACT', v, 0.5)), -0.15)), 0.535, 0.55), body); fl = nz(g, 1.0, 4, 0.6, comb(g, g.m('MULTIPLY', u, 8), g.m('ADD', g.m('MULTIPLY', v, 60), g.m('MULTIPLY', g.m('ABSOLUTE', g.m('SUBTRACT', up, 0.5)), 16)), 0.0)); c = g.mix(pe, c, ramp3(g, fl, [(0.35, '#c79a68'), (0.5, '#e8d2ae'), (0.65, '#f2e6cc')])); c = g.mix(g.m('MAXIMUM', gill, mouth), c, lin('#160a06')); return dict(col=c, rough=g.lerp(pe, 0.32, 0.45), h=g.m('ADD', g.m('SUBTRACT', g.m('MULTIPLY', nz(g, 300, 5, 0.7), 0.9), g.m('MULTIPLY', g.m('MAXIMUM', gill, mouth), 2.0)), g.m('MULTIPLY', pe, g.m('SUBTRACT', g.m('MULTIPLY', fl, 2.2), 2.4))))
    return mk('fish' + ('c' if done else 'r'), fn, bump=0.0009)


def fish(done, L_=0.255):
    P = curve([(0.0, 0.0115, 0.0045), (0.12, 0.0120, 0.0060), (0.30, 0.0235, 0.0125), (0.50, 0.0325, 0.0180), (0.66, 0.0340, 0.0195), (0.80, 0.0300, 0.0180), (0.90, 0.0215, 0.0135), (0.965, 0.0125, 0.0085), (1.0, 0.0030, 0.0025)], 8); ts = [q[0] for q in P]
    def at(t): i = max(1, min(len(P) - 1, next((k for k, x in enumerate(ts) if x >= t), len(P) - 1))); a, b = P[i - 1], P[i]; k = (t - a[0]) / max(1e-6, b[0] - a[0]); return a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k
    def f(a, t): h, w = at(t); s = math.sin(a); return 0, t * L_, w * math.cos(a) * (1 - 0.25 * max(0, s) ** 3), h * (s if s > 0 else s * 1.02) + 0.004 * math.sin(t * 3)
    b = ball(f, fish_look(done), 84, 130); fin = mk('fin' + str(done), lambda g: (lambda s: dict(col=g.mix(g.ramp(s[1], 0.0, 0.8), *(map(lin, ('#6a6a48', '#a08c6c')) if not done else map(lin, ('#5a3010', '#1c0c06')))), rough=0.35, h=g.m('SINE', g.m('MULTIPLY', s[0], 130))))(sep(g, g.coord('src'))), bump=0.0006); out = []
    def finn(pts, tips, seed, k=1.0):
        n = 14; o = sheet(lambda u, v: tuple(Vector(np.array(curve(pts, 8))[int(round(u * (8 * (len(pts) - 1))))]).lerp(Vector(np.array(curve(tips, 8))[int(round(u * (8 * (len(tips) - 1))))]), v) + Vector((0.0016 * math.sin(u * 19 + seed) * v, 0, 0))), 8 * (len(pts) - 1), 4, fin); uv = o.data.uv_layers['src'].data; u0, v0 = min(q.uv.x for q in uv), min(q.uv.y for q in uv)
        for q in uv: q.uv = (q.uv.x - u0, q.uv.y - v0)
        out.append(o)
    r = 1.0 if not done else 0.72
    finn([(0, -0.010, 0.004), (0, 0.0, 0.002), (0, 0.011, 0.004)], [(0.002, -0.036 * r, -0.036 * r), (0.001, 0.0, -0.022 * r), (-0.002, 0.036 * r, -0.038 * r)], 1); finn([(0, 0.0315, 0.135), (0, 0.034, 0.150), (0, 0.034, 0.168)], [(0.003, 0.046, 0.116), (0.003, 0.056, 0.132), (0.002, 0.050, 0.158)], 2); finn([(0, -0.021, 0.074), (0, -0.0245, 0.084), (0, -0.028, 0.094)], [(0.002, -0.038, 0.056), (0.002, -0.042, 0.068), (0, -0.038, 0.084)], 3); finn([(0.006, -0.030, 0.128), (0.008, -0.031, 0.136), (0.009, -0.030, 0.142)], [(0.013, -0.046, 0.106), (0.013, -0.049, 0.118), (0.012, -0.042, 0.132)], 4); finn([(0.0165, -0.012, 0.186), (0.0170, -0.015, 0.188), (0.0165, -0.018, 0.189)], [(0.022, -0.014, 0.152), (0.022, -0.026, 0.154), (0.020, -0.034, 0.164)], 5)
    hh, ww = at(0.915); ey = [ico(0.0052, 3, look_of('eye0', color='#b8a45c' if not done else '#d8d0bc', rough=0.12, metal=0.3 if not done else 0), (0.55, 1, 1)), ico(0.0033, 2, look_of('eye1', color='#0a0a0a' if not done else '#b8ac94', rough=0.05), (0.62, 1, 1))]; apply(ey[0], T(ww * 0.86, 0.0062, 0.915 * L_)); apply(ey[1], T(ww * 0.86 + 0.0013, 0.0062, 0.9155 * L_)); al = [b] + out + ey
    # laid on its side, back away from us, the head to the left, tail a little up
    bow = lambda v: Vector((v.x, v.y + 0.010 * (v.z / L_ - 0.5) ** 2 * 4, v.z)); [deform(o, bow) for o in al]; [apply(o, T(0, 0, 0) @ R(0, 0, 180) @ T(-L_ / 2, 0, 0) @ Matrix(((0, 0, 1, 0), (0, -1, 0, 0), (1, 0, 0, 0), (0, 0, 0, 1)))) for o in al]; [apply(o, R(180, 0, 0) @ R(180, 0, 0)) for o in al]; return al


@item
def raw_fish():
    p = Item('raw_fish', 8); al = fish(False); lo = bounds(al[0])[0].z; [apply(o, T(0, 0, -lo - 0.0015)) for o in al]; [deform(o, lambda v: Vector((v.x, v.y, max(v.z, 0.0004)))) for o in al]; p.sculpt(al[0], 1700, k=1.2); p.add(al[1:]); p.ship(512, hold='small', ao=0.02, define=dict(two_sided=True), icon=dict(az=-16, el=52))


@item
def cooked_fish():
    p = Item('cooked_fish', 8); al = fish(True); lo = bounds(al[0])[0].z; [apply(o, T(0, 0, -lo - 0.0015)) for o in al]; [deform(o, lambda v: Vector((v.x, v.y, max(v.z, 0.0004)))) for o in al]; puffed(al[0], 0.0011, 70, 4); p.sculpt(al[0], 1700, k=1.2); p.add(al[1:]); lem = mk('lem', lambda g: (lambda s: (lambda q, a: dict(col=g.mix(g.ramp(q, 0.80, 0.84), g.mix(g.m('MULTIPLY', g.ramp(g.m('ABSOLUTE', g.m('SINE', g.m('MULTIPLY', a, 4.5))), 0.22, 0.08), g.ramp(q, 0.05, 0.12)), ramp3(g, nz(g, 260, 4), [(0.35, '#d8b83c'), (0.65, '#ecd878')]), lin('#f0ead0')), g.mix(g.ramp(q, 0.92, 0.95), lin('#efe8cc'), lin('#d8a81c'))), rough=0.22, h=nz(g, 300, 3)))(g.m('DIVIDE', g.m('SQRT', g.m('ADD', g.m('MULTIPLY', s[0], s[0]), g.m('MULTIPLY', s[1], s[1]))), 0.021), g.m('ARCTAN2', s[1], s[0])))(sep(g, g.coord('src'))), bump=0.0006)
    for x, y, z, rx, ry in ((0.030, -0.004, 0.0405, 6, 8), (0.002, 0.002, 0.0400, -4, -10)):
        o = lathe([(0, -0.0018), (0.0205, -0.0018), (0.021, 0), (0.0205, 0.0018), (0, 0.0018)], look=lem, n=26); uv = o.data.uv_layers['src'].data
        for l in o.data.loops: c = o.data.vertices[l.vertex_index].co; uv[l.index].uv = (c.x, c.y)
        p.add(apply(o, T(x, y, z) @ R(rx, ry, 0)))
    p.ship(512, hold='small', ao=0.02, define=dict(two_sided=True), icon=dict(az=-16, el=52))


# ------------------------------------------------------------------ gone off
@item
def rotten_food():
    p = Item('rotten_food', 8); a = scan_in('food_apple_01', (0.074, None, None), target=None); s0 = kit.LOOKS[a.data.materials[0].name]; g = s0['g']; b = grey(g, s0['col']); c = ramp3(g, g.m('ADD', g.m('MULTIPLY', b, 0.4), g.m('MULTIPLY', nz(g, 40, 5), 0.6)), [(0.25, '#170c06'), (0.40, '#3c2110'), (0.60, '#6a4420')]); n = g.m('ADD', nz(g, 30, 5, 0.62), g.m('MULTIPLY', nz(g, 500, 3), 0.15)); f = g.ramp(n, 0.60, 0.635); c = g.mix(f, c, ramp3(g, n, [(0.60, '#c9cdb8'), (0.66, '#8a9c84'), (0.74, '#4f6a5a')])); s0['col'] = c; g.put(s0['bsdf'].inputs['Base Color'], c); s0['rough'] = g.lerp(f, 0.32, 0.98); g.put(s0['bsdf'].inputs['Roughness'], s0['rough'])
    def sag(v): q = v.z / 0.074; w = math.exp(-((v.x - 0.026) ** 2 + (v.y + 0.020) ** 2 + (v.z - 0.045) ** 2) / 0.0005); return Vector((v.x * (1.06 - 0.1 * q) - 0.013 * w, v.y * (1.05 - 0.1 * q) + 0.010 * w, v.z * (0.80 - 0.06 * N3(v.x * 30, v.y * 30))))
    deform(a, sag); puffed(a, 0.0022, 60, 5); apply(a, T(0.036, 0.012, 0) @ R(0, 0, 30)); decimate(a, 900); a2, b2 = crust('crustm', ((0.32, '#3c2410'), (0.48, '#6a4a24'), (0.66, '#8a7044'))), crumb('crumbm', '#a8925c', '#cdbd8c', mould=1.0); sl = slab_of(loaf_outline(0.092, 0.098), -0.0065, 0.0065, a2, b2, 1, 9); apply(sl, T(-0.034, -0.004, 0.012) @ R(0, 78, -24) @ T(0, 0, -0.049)); lo = bounds(sl)[0].z; apply(sl, T(0, 0, 0.002 - lo))
    sm = mk('slime', lambda g: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 50, 5), 0.7), g.m('MULTIPLY', nz(g, 260, 4), 0.3)), [(0.33, '#1c1408'), (0.5, '#4a3a18'), (0.66, '#6f6a34')]), rough=0.14, h=nz(g, 130, 5)), bump=0.0016); pud = ball(lambda a, t: (math.sin(math.pi * t) ** 0.4 * 0.058 * (1 + 0.42 * N3(math.cos(a) * 1.6, math.sin(a) * 1.6, 2)), 0.0018 - math.cos(math.pi * t) * 0.0020), sm, 60, 16); apply(pud, T(0.010, -0.018, 0) @ S(1.3, 0.8, 1)); r = random.Random(7); ch = [apply(chunk(r.uniform(0.005, 0.011), r.uniform(0.004, 0.008), 0.0045, sm, i, 3, 0.7, 0.35), T(r.uniform(-0.02, 0.05), -0.036 + r.uniform(-0.016, 0.012), 0.004) @ R(0, 0, r.random() * 360)) for i in range(7)]
    fly = look_of('fly', color='#0c0c0e', rough=0.25); wg = look_of('wing', color='#8a8a88', rough=0.2); fl = []
    for x, y, z, h in ((-0.030, -0.012, 0.0185, 40), (0.030, 0.000, 0.0615, 200)): fl += [apply(q, T(x, y, z) @ R(0, 0, h)) for q in (ico(0.0022, 2, fly, (1.7, 1, 1)), apply(ico(0.0014, 2, fly), T(0.0044, 0, 0.0003)), apply(ico(0.003, 1, wg, (1, 0.4, 0.05)), T(-0.002, 0.0016, 0.0022) @ R(0, 0, -20)), apply(ico(0.003, 1, wg, (1, 0.4, 0.05)), T(-0.002, -0.0016, 0.0022) @ R(0, 0, 20)))]
    thin(pud, 500); [thin(c, 70) for c in ch]; [thin(o, 60) for o in flat([fl])]; thin(sl, 700); p.add(a, sl, pud, ch, fl); p.ship(512, hold='small', ao=0.03, icon=dict(az=-26, el=42))


# ------------------------------------------------------------------ out of the wood
def chanterelle(s, sd, lean=0.0):
    m = mk('chant', lambda g: (lambda t: dict(col=g.mix(g.m('MULTIPLY', g.ramp(nz(g, 60, 6, 0.7), 0.58, 0.72), 0.6), ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 45, 5), 0.6), g.m('MULTIPLY', t[1], 0.3)), [(0.30, '#e8c070'), (0.46, '#d8942a'), (0.64, '#c4761a')]), lin('#7a4a1c')), rough=0.55, h=nz(g, 260, 5)))(sep(g, g.coord('src'))), bump=0.0007, dirt=dict(color='#7a3c0c', k=0.6, dist=0.005, haze=0))
    # up the stem, out over the ridged underside to the wavy rim, back in over the hollow top
    C = curve([(0.0, 0.0), (0.0055, 0.001), (0.0075, 0.012), (0.0085, 0.026), (0.0135, 0.036), (0.0230, 0.0455), (0.0285, 0.0520), (0.0290, 0.0545), (0.0260, 0.0535), (0.0170, 0.0485), (0.0075, 0.0425), (0.0, 0.0405)], 6); n = len(C) - 1; nu = 120; bm = bmesh.new(); uvl = bm.loops.layers.uv.new('src'); rows = []
    for j, (rr, z) in enumerate(C):
        t = j / n; out = max(0, min(1, (z - 0.026) / 0.026)); row = []
        for i in range(nu):
            a = math.tau * i / nu; lob = 1 + out * (0.16 * N3(math.cos(a) * 1.3 + sd, math.sin(a) * 1.3, 1) + 0.07 * math.sin(5 * a + sd)); w = out ** 2 * (0.0055 * math.sin(3 * a + sd) + 0.0035 * math.sin(7 * a + sd * 2)); gl = 0.0011 * math.sin(a * 26 + 2.0 * math.sin(3 * a + sd) + z * 50) * max(0, min(1, (z - 0.016) / 0.012)) * (1 if t < 0.60 else 0) * (1 if t < 0.52 else (0.60 - t) / 0.08); row.append(bm.verts.new(((rr * lob + gl) * math.cos(a) + 0.004 * math.sin(z * 50 + sd), (rr * lob + gl) * math.sin(a), z + w * (rr / 0.029))))
        rows.append(row)
    for j in range(n):
        for i in range(nu):
            q = [rows[j][i], rows[j][(i + 1) % nu], rows[j + 1][(i + 1) % nu], rows[j + 1][i]]
            f = bm.faces.new(q); f.smooth = True
            for l, u in zip(f.loops, ((i, j), (i + 1, j), (i + 1, j + 1), (i, j + 1))): l[uvl].uv = (u[0] / nu, u[1] / n)
    bmesh.ops.remove_doubles(bm, verts=bm.verts, dist=1e-6); o = new_obj('chant', bm, m); [setattr(q, 'use_smooth', True) for q in o.data.polygons]; return apply(o, S(s))


@item
def mushroom():
    p = Item('mushroom', 9); a = chanterelle(1.25, 0.4); apply(a, T(-0.026, 0.004, 0.030) @ R(68, 0, -38) @ T(0, 0, -0.02)); b = chanterelle(1.0, 2.6); apply(b, T(0.026, 0.006, 0.026) @ R(-58, 14, 28) @ T(0, 0, -0.03)); c = chanterelle(0.72, 5.0); apply(c, T(0.012, -0.034, 0.016) @ R(76, 20, 60) @ T(0, 0, -0.02))
    for o in (a, b, c): apply(o, T(0, 0, -bounds(o)[0].z)); p.sculpt(o, 1050)
    p.ship(512, hold='small', ao=0.02, cage=0.0015, icon=dict(az=-20, el=34))


def amanita(s, sd, open_=1.0):
    capm = mk('acap', lambda g: (lambda t: dict(col=g.mix(g.m('MULTIPLY', g.ramp(nz(g, 90, 6, 0.7), 0.60, 0.70), 0.4), ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 40, 5), 0.5), g.m('MULTIPLY', t[1], 0.5)), [(0.35, '#c4702a'), (0.55, '#a02c12'), (0.75, '#7a120c')]), lin('#4a1208')), rough=0.24, h=nz(g, 160, 4)))(sep(g, g.coord('src'))), bump=0.0004); wh = mk('awart', lambda g: dict(col=ramp3(g, nz(g, 160, 5), [(0.35, '#b8a87c'), (0.65, '#e2d8bc')]), rough=0.9, h=nz(g, 500, 4)), bump=0.0010); st = mk('astem', lambda g: dict(col=ramp3(g, nz(g, 1.0, 5, 0.6, stretch=(150, 150, 30)), [(0.33, '#a8946a'), (0.5, '#d2c6a4'), (0.66, '#e6dcc4')]), rough=0.75, h=nz(g, 1.0, 5, 0.6, stretch=(260, 260, 40))), bump=0.0012, dirt=dict(color='#5a4426', k=0.5, dist=0.01, haze=0.4)); gl = mk('agill', lambda g: dict(col=ramp3(g, nz(g, 60, 4), [(0.35, '#bfae84'), (0.65, '#e2d6b4')]), rough=0.7), dirt=dict(color='#5a4426', k=0.9, dist=0.003, haze=0))
    R_c, hc = 0.034, 0.017 * (2 - open_); cp = ball(lambda a, t: (R_c * math.sin(math.pi / 2 * min(1, (1 - t) / 0.9)) ** 0.9 * (1 + 0.03 * N3(math.cos(a) * 2, math.sin(a) * 2, sd)) if t > 0.1 else R_c * (0.96 * t / 0.1 + 0.0001), 0.070 + hc * math.cos(math.pi / 2 * min(1, (1 - t) / 0.9)) ** 1.0 if t > 0.1 else 0.0705 - 0.0015 * t / 0.1), capm, 48, 30)
    gls = [apply(bx((0.020, 0.0007, 0.0065), (0.0235, 0, 0), gl, b=0), T(0, 0, 0.0685) @ R(0, 0, i * 360 / 64)) for i in range(64)]; un = lathe([(0.005, 0.0705), (R_c * 0.97, 0.0705)], look=gl, n=40); stem = tube(curve([(0, 0, 0.0), (0.001, 0, 0.012), (0.0015, 0.001, 0.035), (0, 0, 0.071)], 6), [0.0115, 0.0128, 0.0130, 0.0120, 0.0105, 0.0092, 0.0084, 0.0080, 0.0077, 0.0075, 0.0073, 0.0071, 0.0070, 0.0069, 0.0068, 0.0067, 0.0067, 0.0067, 0.0070], st, 22)
    ring = sheet(lambda u, v: ((0.0068 + 0.0105 * v ** 0.8 + 0.001 * math.sin(u * math.tau * 9) * v) * math.cos(u * math.tau), (0.0068 + 0.0105 * v ** 0.8 + 0.001 * math.sin(u * math.tau * 9) * v) * math.sin(u * math.tau), 0.052 - 0.011 * v ** 1.5 + 0.0012 * math.sin(u * math.tau * 9) * v), 72, 6, st, (0.08, 0.02), 0.0007); r = random.Random(int(sd * 10)); w = []
    for k in range(46):
        a, q = r.random() * math.tau, math.sqrt(r.random()) * 0.94; t = 1 - 0.9 * math.asin(min(1, q ** (1 / 0.9))) / (math.pi / 2); rr = R_c * q; z = 0.070 + hc * math.cos(math.asin(min(1, q ** (1 / 0.9)))); o = chunk(r.uniform(0.0012, 0.0030), r.uniform(0.0012, 0.0026), 0.0013, wh, k, 2, 0.8, 0.35); w.append(apply(o, T(rr * math.cos(a), rr * math.sin(a), z) @ R(0, 0, math.degrees(a)) @ R(0, math.degrees(math.asin(q)) * 0.62, 0)))
    vol = [apply(chunk(0.0024, 0.0018, 0.0014, wh, k, 2, 0.8, 0.3), T(math.cos(k * 0.7) * 0.0125, math.sin(k * 0.7) * 0.0125, 0.010 + 0.006 * (k // 9)) @ R(0, 0, k * 40)) for k in range(18)]; out = [cp, un, stem, ring] + gls + w + vol; return [apply(o, S(s)) for o in out]


@item
def mushroom_odd():
    p = Item('mushroom_odd', 9); a = amanita(1.0, 1.1); [apply(o, T(-0.020, 0.006, 0.030) @ R(78, 0, -52) @ T(0, 0, -0.045)) for o in a]; lo = min(bounds(o)[0].z for o in a); [apply(o, T(0, 0, -lo)) for o in a]; b = amanita(0.80, 3.0, 0.4); [apply(o, T(0.030, 0.004, 0.024) @ R(66, 0, 34) @ T(0, 0, -0.045)) for o in b]; lo = min(bounds(o)[0].z for o in b); [apply(o, T(0, 0, -lo)) for o in b]
    heap(p, a, 2000, rays=70); heap(p, b, 1500, rays=70); p.ship(512, hold='small', ao=0.02, cage=0.001, define=dict(two_sided=True), icon=dict(az=-14, el=36))


@item
def mushroom_skewer():
    p = Item('mushroom_skewer', 9); m = mk('grilled', lambda g: (lambda t: dict(col=g.mix(g.ramp(nz(g, 60, 6, 0.65), 0.52, 0.62), ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 60, 5), 0.6), g.m('MULTIPLY', nz(g, 300, 4), 0.3)), [(0.30, '#5a3014'), (0.44, '#9a6028'), (0.62, '#d0a058')]), lin('#1c0e07')), rough=0.26, h=nz(g, 240, 6, 0.7)))(sep(g, g.coord('src'))), bump=0.0014); wd = look('stick', scan='rough_wood', size=0.4, tint='#e2c79a', rough=0.8, dirt=D_(0.6, 0.004, 0.4, '#3a2412')); p.add(tube([(-0.125, 0, 0.018), (0.105, 0, 0.018), (0.125, 0, 0.018)], [0.0019, 0.0019, 0.0003], wd, 7)); hs = []; r = random.Random(3); x = -0.070
    for i in range(6):
        s = r.uniform(0.92, 1.12); w = 0.0195 * s
        def f(a, t, s=s, i=i):
            if t < 0.30: q = t / 0.30; return 0.0075 * s * min(1, q * 8), 0.014 * q
            if t < 0.46: q = (t - 0.30) / 0.16; return (0.0075 + 0.0110 * q) * s, 0.014 - 0.0028 * math.sin(q * 3.0)
            q = (t - 0.46) / 0.54; return 0.0190 * s * math.cos(q * math.pi / 2) ** 0.62 * (1 + 0.08 * N3(math.cos(a) * 1.7, math.sin(a) * 1.7, i)), 0.0125 + 0.0135 * math.sin(q * math.pi / 2)
        o = ball(f, m, 48, 44); puffed(o, 0.0014, 90, i * 3); apply(o, T(x, 0, 0.018) @ R(r.random() * 360, 0, 0) @ R(0, 90 + r.uniform(-12, 12), 0) @ T(0, 0, -0.012)); hs.append(o); x += 0.0275
    for o in hs: p.sculpt(o, 420)
    zz = bounds(*hs)[0].z; gr = bits(0.06, 0, 1); [apply(o, T(0, 0, -zz)) for q in p.parts.values() for o in q['low']]; [apply(o, T(0, 0, -zz)) for o in hs]; p.ship(512, hold='long', ao=0.02, cage=0.0015, icon=dict(az=-30, el=36))


@item
def berries():
    p = Item('berries', 10); r = random.Random(5); bl = mk('blue', lambda g: dict(col=g.mix(g.ramp(nz(g, 130, 5, 0.65), 0.38, 0.62), lin('#161a33'), lin('#5d6a92')), rough=g.m('ADD', 0.35, g.m('MULTIPLY', nz(g, 130, 5), 0.4)), h=nz(g, 700, 3)), bump=0.0002); bk = mk('black', lambda g: dict(col=ramp3(g, nz(g, 120, 4), [(0.34, '#0c060c'), (0.52, '#26091a'), (0.68, '#54142c')]), rough=0.16)); lf = mk('bleaf', lambda g: (lambda s: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 130, 5), 0.7), g.m('MULTIPLY', g.ramp(g.m('ABSOLUTE', s[0]), 0.02, 0.0), 0.2)), [(0.33, '#23401a'), (0.5, '#41662a'), (0.7, '#7c8f44')]), rough=0.55, h=nz(g, 240, 4)))(sep(g, g.coord('src'))), bump=0.0008); objs = []
    def blue(i):
        s = r.uniform(0.0060, 0.0082); o = ball(lambda a, t: ((math.sin(math.pi * t) * s if t < 0.88 else math.sin(math.pi * 0.88) * s * (1 + 0.12 * math.sin(5 * a) * (t < 0.96)) * (1 - (t - 0.88) / 0.12) ** 0.7), (-math.cos(math.pi * t) * s * 0.88 if t < 0.88 else -math.cos(math.pi * 0.88) * s * 0.88 - 0.0014 * math.sin((t - 0.88) / 0.12 * math.pi / 2) + (0.0012 if 0.88 < t < 0.92 else 0))), bl, 30, 30); return o
    def black(i):
        out = [ico(0.0066, 2, bk, (1, 1, 1.15))]
        for k in range(46): z = 1 - 2 * (k + 0.5) / 46; q = math.sqrt(1 - z * z); a = k * 2.39996; out.append(apply(ico(0.0025, 2, bk), T(q * math.cos(a) * 0.0068, q * math.sin(a) * 0.0068, z * 0.0082)))
        return join(out)
    def ball_lo(rz, k=1.0): return ball(lambda a, t: (math.sin(math.pi * t) * rz, -math.cos(math.pi * t) * rz * k), bl, 9, 6)
    his, los, A = [], [], []
    for i in range(26):
        q = i % 3 == 0; h = black(i) if q else blue(i); l = thin(ball_lo(0.0083, 1.18), 110) if q else ball_lo(max(v.co.xy.length for v in h.data.vertices), 0.90); M = T(r.gauss(0, 0.012), r.gauss(0, 0.012), 0.02 + i * 0.010) @ R(r.random() * 360, r.random() * 360, 0); apply(h, M); apply(l, M); his.append(h); los.append(l); A.append(corners(l))
    settle(los, frames=90, cone=(0.033, 0.3)); [apply(h, follow(a_, l)) for h, l, a_ in zip(his, los, A)]; lv = []; z = bounds(*his)[0].z; [apply(o, T(0, 0, -z)) for o in his + los]
    for i, (x, y, rz) in enumerate(((-0.030, -0.020, 130), (0.034, 0.010, -70), (0.004, 0.036, 20))): q = apply(leafy(lambda v: 0.040 if v is None else 0.0125 * math.sin(math.pi * min(1, v * 0.96 + 0.04)) ** 0.75 * (1 + 0.10 * math.sin(v * 60)), lf, bend=0.35, cup=0.25, wave=0.12, nu=6, nv=16, seed=i, vein=0.1), R(14, 0, rz)); lv.append(apply(q, T(x, y, 0.0004 - bounds(q)[0].z)))
    p.sculpt(join(his), 0, low=prune(join(los), 60)); p.add(lv); p.ship(512, hold='small', ao=0.015, cage=0.0022, define=dict(two_sided=True), icon=dict(az=-20, el=46))


def grain(lk):
    """a pointed seed out of eight faces, smooth"""
    bm = bmesh.new(); P = [(1, 0, -.15), (0, 1, -.15), (-1, 0, -.15), (0, -1, -.15)]; v = [bm.verts.new(q) for q in P]; a, b = bm.verts.new((0, 0, 1.25)), bm.verts.new((0, 0, -1))
    for i in range(4): bm.faces.new((v[i], v[(i + 1) % 4], a)); bm.faces.new((v[(i + 1) % 4], v[i], b))
    o = new_obj('grain', bm, lk); [setattr(p, 'use_smooth', True) for p in o.data.polygons]; return o


@item
def wheat():
    p = Item('wheat', 7); r = random.Random(8); st = mk('straw', lambda g: dict(col=ramp3(g, nz(g, 1.0, 4, 0.6, stretch=(300, 300, 30)), [(0.33, '#96752c'), (0.5, '#c2a052'), (0.66, '#dcc484')]), rough=0.6)); kn = mk('grainw', lambda g: dict(col=ramp3(g, nz(g, 240, 4), [(0.33, '#8a5c1c'), (0.5, '#bc8c38'), (0.66, '#dab870')]), rough=0.55), dirt=dict(color='#5a3a10', k=0.6, dist=0.004, haze=0)); tw = look_of('twine', color='#8a6c42', rough=0.95); parts = []
    for i in range(13):
        a, q = i * 2.4, 0.0105 * math.sqrt(i / 13); ln = 0.30 * r.uniform(0.88, 1.06); sp = r.uniform(0.6, 1.5); b0 = Vector((-math.cos(a) * q * 1.6, -math.sin(a) * q * 1.6, 0)); m = Vector((math.cos(a) * q, math.sin(a) * q, 0.12)); d = Vector((math.cos(a) * 0.28 * sp * (0.3 + q / 0.0105), math.sin(a) * 0.28 * sp * (0.3 + q / 0.0105), 1)).normalized(); e = m + d * (ln - 0.12); drop = Vector((d.x, d.y, 0)) * 0.05; P = curve([b0, m, m.lerp(e, 0.5), e, e + d * 0.02 + drop * 0.3], 3); parts.append(tube(P[::2] + [P[-1]] if len(P) % 2 == 0 else P[::2], 0.0014, st, 3, caps=False)); e2 = Vector(P[-1]); d2 = (e2 - Vector(P[-3])).normalized(); d3 = (d2 + drop * 4).normalized(); side = d3.orthogonal().normalized(); s2 = d3.cross(side); el = r.uniform(0.055, 0.072)
        for k in range(18):
            t = k / 17; a2 = (k % 2) * math.pi + (0.5 if k % 4 < 2 else -0.5); c = e2 + d3 * el * t + drop * t * t * 0.5; o_ = side * math.cos(a2) + s2 * math.sin(a2); w = 0.0036 * (1 - 0.5 * abs(t - 0.35)); g_ = grain(kn); M = Matrix((o_, d3.cross(o_), d3)).transposed().to_4x4(); parts.append(apply(g_, T(*(c + o_ * 0.0028)) @ M @ R(0, 18, 0) @ S(w * 0.72, w * 0.85, 0.0060)))
            if k % 3 == 0: tip = c + d3 * r.uniform(0.030, 0.045) + o_ * 0.013; parts.append(tube([c + o_ * 0.003, tip], [0.00035, 0.0001], st, 3, caps=False))
    for z in (0.112, 0.1165, 0.121): parts.append(tube([(0.0135 * math.cos(t), 0.0135 * math.sin(t), z + 0.001 * math.sin(t * 2)) for t in np.linspace(0, math.tau, 19)[:-1]], 0.0019, tw, 5, closed=True))
    parts += [tube(curve([(0, -0.0135, 0.116), (0.006, -0.018, 0.112), (0.012, -0.018, 0.098), (0.010, -0.019, 0.086)], 3), 0.0015, tw, 5), tube(curve([(0, -0.0135, 0.116), (-0.007, -0.019, 0.110), (-0.010, -0.018, 0.094)], 3), 0.0015, tw, 5)]
    for o in parts: apply(o, R(0, 0, -58) @ R(-90, 0, 0) @ T(0, 0, -0.18))
    lo = bounds(*parts)[0].z
    for o in parts: deform(o, lambda v: Vector((v.x, v.y, (v.z - lo) * 0.62)))
    p.add(parts); p.ship(512, hold='long', ao=0.02, define=dict(two_sided=True), icon=dict(az=0, el=60), budget=9000)


# ------------------------------------------------------------------ on a plate, in a tin
def dish_plate(R=0.098): return lathe([(r * R / 0.098, z) for r, z in ((0, 0.0030), (0.050, 0.0030), (0.053, 0.0), (0.057, 0.0), (0.060, 0.0030), (0.070, 0.0085), (0.092, 0.0135), (0.0965, 0.0138), (0.0980, 0.0148), (0.0970, 0.0158), (0.0920, 0.0152), (0.0695, 0.0102), (0.0590, 0.0050), (0, 0.0048))], look=enamel_look('enamelp', rz=(0.0137, 0.0140)), n=44)


@item
def omelette():
    p = Item('omelette', 9); p.add(dish_plate()); e = mk('omel', lambda g: dict(col=g.mix(g.m('MULTIPLY', g.ramp(g.m('ADD', g.m('MULTIPLY', nz(g, 42, 6, 0.62), 0.8), g.m('MULTIPLY', nz(g, 260, 4), 0.2)), 0.46, 0.60), 0.85), ramp3(g, nz(g, 70, 5), [(0.34, '#d08a1e'), (0.5, '#e8b03c'), (0.66, '#f2cb68')]), lin('#8a4a16')), rough=0.34, h=g.m('ADD', nz(g, 130, 5), g.m('MULTIPLY', g.ramp(voro(g, 210), 0.3, 0.05), 0.7))), bump=0.0016); inn = mk('omeli', lambda g: dict(col=ramp3(g, nz(g, 130, 5), [(0.34, '#d89a2a'), (0.5, '#efc75c'), (0.66, '#f6dd94')]), rough=0.25, h=nz(g, 200, 5)), bump=0.0022)
    # a disc folded in half: seen as a lip over a lip
    def f(u, v, up): t = (u * 2 - 1); w = math.sqrt(max(0, 1 - abs(t) ** 2.3)); x = t * 0.076; y = -0.034 + v * w * 0.064 * (1 if up else 1.10); fold = math.exp(-v / 0.10); z = (0.0245 if up else 0.0060) - (0.0125 if up else 0) * fold - 0.006 * max(0, v - 0.75) * up * 2 + 0.0055 * noise.fractal(Vector((x * 26, y * 26, 3 + up)), 1.0, 2.0, 4) * (0.4 + v) - 0.012 * (1 - w) * up; return (x, -y, z)
    top, bot = sheet(lambda u, v: f(u, v, 1), 90, 50, e, (1, 1), 0.0052), sheet(lambda u, v: f(u, v, 0), 90, 50, e, (1, 1), 0.0045); fill = [apply(chunk(0.0085, 0.0065, 0.0048, inn, i, 3, 0.7, 0.3), T(-0.058 + i * 0.0085, -0.027 * math.sqrt(max(0, 1 - ((-0.058 + i * 0.0085) / 0.072) ** 2)) + 0.004 * math.sin(i * 3), 0.0140)) for i in range(15)]; r = random.Random(3)
    ck = [apply(ico(0.0046, 3, mk('hamb', lambda g: dict(col=ramp3(g, nz(g, 160, 4), [(0.35, '#a84a34'), (0.65, '#d88a70')]), rough=0.3)), (1, 1, 0.8)), T(-0.05 + i * 0.017, -0.033 * math.sqrt(max(0, 1 - ((-0.05 + i * 0.017) / 0.072) ** 2)), 0.0165)) for i in range(7)]; hb = [apply(o, T(0, 0.006, 0.0285)) for o in bits(0.046, 40, 4, 0.0)]; hi = [top, bot] + fill + ck
    bv = BVHTree.FromObject(top, bpy.context.evaluated_depsgraph_get())
    for o in hb: c = (bounds(o)[0] + bounds(o)[1]) / 2; h = bv.ray_cast(Vector((c.x, c.y, 1)), Vector((0, 0, -1)))[0]; apply(o, T(0, 0, (h.z if h else 0.02) - c.z + 0.0004))
    heap(p, hi + hb, 2300); p.ship(512, hold='flat', ao=0.03, cage=0.0015, icon=dict(az=-20, el=48))


@item
def pumpkin_pie():
    p = Item('pumpkin_pie', 8); fo = look('tinpan', color='#a9aaa6', rough=0.34, metal=1.0, dirt=D_(0.6, 0.004, 0.4)); cr = crust('pcrust', ((0.32, '#8a4c18'), (0.48, '#bc8038'), (0.66, '#dcb070'))); fi = mk('pfill', lambda g: dict(col=g.mix(g.ramp(nz(g, 60, 5), 0.56, 0.70), ramp3(g, nz(g, 34, 5), [(0.34, '#7a3408'), (0.5, '#a04c10'), (0.66, '#b8621c')]), lin('#5a2408')), rough=0.26, h=g.m('ADD', nz(g, 60, 4), g.m('MULTIPLY', nz(g, 500, 3), 0.25))), bump=0.0008); fc = mk('pcut', lambda g: dict(col=ramp3(g, nz(g, 140, 5, 0.65), [(0.34, '#a8500f'), (0.5, '#c86c1e'), (0.66, '#da8a3a')]), rough=0.45, h=nz(g, 300, 5)), bump=0.0012); A0, A1 = -118.0, -72.0
    pan = lathe([(0, 0.0012), (0.076, 0.0012), (0.078, 0), (0.081, 0.0006), (0.098, 0.030), (0.1035, 0.0315), (0.1045, 0.0305), (0.1035, 0.0325), (0.0975, 0.0312), (0.0800, 0.0022), (0, 0.0022)], look=fo, n=60); [setattr(v, 'co', Vector((v.co.x * (1 + 0.004 * math.sin(math.atan2(v.co.y, v.co.x) * 60) * (v.co.z > 0.004)), v.co.y * (1 + 0.004 * math.sin(math.atan2(v.co.y, v.co.x) * 60) * (v.co.z > 0.004)), v.co.z))) for v in pan.data.vertices]; p.add(pan)
    def sweep(pr, look_, nn=150, caps=None):
        """a cross-section turned round from A1 to A0 the long way; the two cut faces wear `caps`"""
        bm = bmesh.new(); rows = []
        for i in range(nn + 1): a = math.radians(A1 + (360 + A0 - A1) * i / nn); rows.append([bm.verts.new((*(lambda q: (q[0] * math.cos(a), q[0] * math.sin(a), q[1]))(pr(a, r_, z)),)) for r_, z in PR])
        m = len(PR)
        for i in range(nn):
            for k in range(m): f = bm.faces.new((rows[i][k], rows[i + 1][k], rows[i + 1][(k + 1) % m], rows[i][(k + 1) % m])); f.smooth = True
        for row in (rows[0], rows[-1]): bm.faces.new(row).material_index = 1 if caps else 0
        bmesh.ops.recalc_face_normals(bm, faces=bm.faces); o = new_obj('sw', bm, look_); o.data.materials.append(caps) if caps else None; box_uv(o, 1); return smooth(o, 60)
    PR = [(0.0006, 0.0065), (0.079, 0.0065), (0.0915, 0.0285), (0.0880, 0.0305), (0.070, 0.0312), (0.045, 0.0305), (0.022, 0.0300), (0.0006, 0.0298)]; fill = sweep(lambda a, r_, z: (r_, z + (0.0008 * N3(math.cos(a) * r_ * 60, math.sin(a) * r_ * 60, 1) if z > 0.02 else 0)), fi, 120, fc)
    PR = [(0.0004, 0.0024), (0.0795, 0.0024), (0.0965, 0.0310), (0.1000, 0.0345), (0.0985, 0.0395), (0.0935, 0.0400), (0.0900, 0.0355), (0.0895, 0.0300), (0.0785, 0.0066), (0.0004, 0.0066)]; crs = sweep(lambda a, r_, z: (r_ + (0.0035 * math.sin(a * 42) if z > 0.033 else 0), z + (0.0022 * math.cos(a * 42) if z > 0.033 else 0) + (0.0010 * N3(math.cos(a) * 9, math.sin(a) * 9, z * 60) if z > 0.03 else 0)), cr, 300, cr); crk = [apply(q, T(0, 0, 0)) for q in ()]
    p.sculpt(fill, 500, k=1.1); p.sculpt(crs, 1500); r = random.Random(4); p.add([apply(ico(r.uniform(0.0010, 0.0024), 1, cr, (1.2, 1, 0.7)), T(0.001 + math.cos(math.radians(-95 + r.uniform(-18, 18))) * (q := r.uniform(0.03, 0.074)), math.sin(math.radians(-95 + r.uniform(-18, 18))) * q, 0.0030)) for _ in range(16)]); p.ship(512, hold='two', ao=0.03, cage=0.002, icon=dict(az=-18, el=48))


# ------------------------------------------------------------------ cheese
@item
def cheese():
    p = Item('cheese', 9); ch = mk('chees', lambda g: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 30, 5), 0.6), g.m('MULTIPLY', nz(g, 400, 3), 0.25)), [(0.30, '#b8761a'), (0.42, '#d89a30'), (0.58, '#e8b650')]), rough=g.m('ADD', 0.24, g.m('MULTIPLY', nz(g, 50, 5), 0.3)), h=g.m('ADD', nz(g, 90, 6, 0.65), g.m('MULTIPLY', g.ramp(nz(g, 200, 5, 0.7), 0.36, 0.30), -1.0))), bump=0.0015); rn = mk('rind', lambda g: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 60, 6, 0.65), 0.7), g.m('MULTIPLY', nz(g, 400, 3), 0.3)), [(0.33, '#5a3a14'), (0.48, '#8f6426'), (0.66, '#b89048')]), rough=0.7, h=nz(g, 170, 6, 0.7)), bump=0.0016); R0, H, w = 0.125, 0.058, 38
    ol = [(0, 0)] + [(R0 * math.sin(math.radians(a)), R0 * math.cos(math.radians(a))) for a in np.linspace(-w / 2, w / 2, 14)]; bm = bmesh.new(); nz_ = 14; bmv = []
    o = plate([(x, y) for x, y in ol], H, ch, b=0.0012, seg=1, rot=(-90, 0, 0)); lo, hi = bounds(o); apply(o, T(0, 0, -lo.z)); m = o.modifiers.new('r', 'REMESH'); m.mode = 'VOXEL'; m.voxel_size = 0.0014; realize(o); [setattr(q, 'use_smooth', True) for q in o.data.polygons]; o.data.materials.clear(); o.data.materials.append(ch); o.data.materials.append(rn); sg = 1 if abs(bounds(o)[1].y) > abs(bounds(o)[0].y) else -1
    for f in o.data.polygons: q = f.center.xy.length; f.material_index = 1 if q > R0 - 0.0016 or ((f.center.z > H - 0.0012 or f.center.z < 0.0012) and q > R0 - 0.0045) else 0
    puffed(o, 0.0011, 40, 3); box_uv(o, 1); lab = sheet(lambda u, v: (lambda x, y: (x, y, H + 0.0008 + 0.0009 * N3(u * 4, v * 4, 1) + 0.0022 * max(0, u - 0.86) / 0.14))((u - 0.5) * 0.058, 0.087 * sg + (v - 0.5) * 0.0348), 16, 8, printed('lab', LB.cheese_l(), rough=0.5, fibre=0.4, dirt=D_(0.4, 0.004, 0.4, '#7a5a24')), (1, 1)); uv = lab.data.uv_layers['src'].data; u0, v0 = min(q.uv.x for q in uv), min(q.uv.y for q in uv)
    for q in uv: q.uv = (q.uv.x - u0, q.uv.y - v0)
    lab['aspect'] = 700 / 420; isl(lab, 1.7); tr = T(0, 0, 0) @ R(0, 0, 180 if sg > 0 else 0); apply(o, R(0, 0, 0)); p.sculpt(o, 700); p.add(lab); r = random.Random(6); p.add([apply(chunk(r.uniform(0.002, 0.005), 0.003, 0.002, ch, i, 1, 0.7, 0.3), T(r.uniform(-0.03, 0.03), r.uniform(-0.012, 0.02), 0.0016)) for i in range(6)]); p.ship(512, hold='small', ao=0.03, cage=0.002, icon=dict(az=32, el=36))


# ------------------------------------------------------------------ bags of film, foil and paper
def bag(front, back, w, h, d, seal=0.011, crimp=True, lumps=0.0, lscale=60, seed=1, nx=110, nz=150, wr=0.0030, low=0.0, power=2.6, foot=0.0, keep=None, rag=0.0):
    """a pillow bag standing up: x across, z up, its picture on the front (-y) and another on the back. `low` moves the filling down; `foot` flattens the bottom so it can stand"""
    out = []
    for side, lk in ((-1, front), (1, back)):
        def f(u, v, side=side):
            x = u * 2 - 1; vz = v * h; q = (vz - seal) / (h - 2 * seal); q = max(0.0, min(1.0, q)); e = 1 - abs(x) ** power; vv = 1 - abs(2 * q ** (1 + low) - 1) ** (power + 0.4); fat = (max(0, e) * max(0, vv)) ** 0.52; edge = min(q, 1 - q) * (h - 2 * seal); wk = math.exp(-edge / 0.032) * min(1, edge / 0.004); r_ = wr * wk * (math.sin(x * 21 + 2.3 * N3(x * 2, seed)) + 0.6 * math.sin(x * 37 + seed)); sidew = math.exp(-(1 - abs(x)) * w / 2 / 0.018) * min(1, (1 - abs(x)) * w / 2 / 0.003); r_ += wr * 0.8 * sidew * math.sin(vz * 210 + 3 * N3(vz * 30, seed)); bd_ = min(edge + seal, vz, h - vz, (1 - abs(x)) * w / 2); y = side * (fat * d / 2 + r_ * fat + 0.0009 * min(1, bd_ / 0.0015)) + r_ * 0.35 * (1 - fat); y += side * fat * (0.0035 * N3(x * 2.4 + seed, vz * 22, side) + lumps * noise.fractal(Vector((x * w * lscale / 2, vz * lscale, side + seed)), 1.0, 2.0, 3)); xx = x * w / 2 * (1 - 0.115 * (d / 0.06) * fat ** 0.7 * 0 - 0.07 * max(0, vv) ** 0.5) + 0.0018 * N3(vz * 24, seed, x); y += 0.0022 * math.sin(x * 6 + seed) * math.exp(-(h - vz) / 0.02) + 0.0016 * math.sin(x * 8 + 2) * math.exp(-vz / 0.02); return (xx, y, vz)
        o = sheet(f, nx, nz, lk, (1, 1)); uv = o.data.uv_layers['src'].data; u0, v0 = min(q.uv.x for q in uv), min(q.uv.y for q in uv)
        for q in uv: q.uv = (q.uv.x - u0 if side < 0 else 1 - (q.uv.x - u0), q.uv.y - v0)
        if side > 0: o.data.flip_normals()
        out.append(o)
    a = join(out); bm = bmesh.new(); bm.from_mesh(a.data); bmesh.ops.remove_doubles(bm, verts=[v for v in bm.verts if v.is_boundary], dist=0.0004); bm.to_mesh(a.data); bm.free(); return a


def film(name, art, rough=0.24, metal=0.0, seal=0.05, pitch=95, vertical=True, grain=0.0, gs=300, **k):
    """printed film with crimped seals at both ends"""
    m = printed(name, art, rough=rough, metal=metal, dirt=D_(0.35, 0.004, 0.3, '#5a4a34'), wear=dict(color='#cfc8b8', rough=0.5, r=0.001, k=0.18), **k); L_ = kit.LOOKS[name]; g = L_['g']; s = sep(g, g.coord('src')); e = g.m('MAXIMUM', g.ramp(s[1], seal, seal - 0.004), g.ramp(s[1], 1 - seal, 1 - seal + 0.004)); h = g.m('MULTIPLY', g.m('SINE', g.m('MULTIPLY', s[0 if vertical else 1], pitch * math.tau)), e)
    if grain: h = g.m('ADD', h, g.m('MULTIPLY', g.m('SUBTRACT', 1.0, e), g.m('MULTIPLY', voro(g, gs), -grain)))
    b = g.add('ShaderNodeBump'); b.inputs['Strength'].default_value = 1.0; b.inputs['Distance'].default_value = 0.0008; g.put(b.inputs['Height'], h); old = [l.from_socket for l in g.nt.links if l.to_socket == L_['bsdf'].inputs['Normal']]
    if old: g.put(b.inputs['Normal'], old[0])
    g.put(L_['bsdf'].inputs['Normal'], b.outputs[0]); return m


@item
def chips():
    p = Item('chips', 8); a = bag(film('fr', LB.chips(), 0.22, 0.25, 0.045, 70), film('bk', LB.chips_back(), 0.22, 0.25, 0.045, 70), 0.152, 0.205, 0.066, wr=0.0038, lumps=0.0012, lscale=34, seed=3); p.sculpt(a, 1700); p.ship(512, hold='bag', ao=0.02, cage=0.002, icon=dict(az=-22, el=12), res_a=1024 if False else None)


@item
def rice():
    p = Item('rice', 8); a = bag(film('fr', LB.rice(), 0.30, 0, 0.04, 60, grain=1.4, gs=420), film('bk', LB.rice_back(), 0.30, 0, 0.04, 60, grain=1.4, gs=420), 0.118, 0.165, 0.052, wr=0.0026, lumps=0.0016, lscale=44, low=0.55, seed=5, power=3.2); p.sculpt(a, 1500); p.ship(512, hold='bag', ao=0.02, cage=0.002, icon=dict(az=-24, el=14))


@item
def pasta():
    p = Item('pasta', 8); a = bag(film('fr', LB.pasta(), 0.20, 0, 0.04, 60), film('bk', LB.pasta_back(), 0.26, 0, 0.04, 60), 0.125, 0.205, 0.060, wr=0.0026, lumps=0.0020, lscale=60, low=0.35, seed=7, power=3.0); p.sculpt(a, 1700); p.ship(512, hold='bag', ao=0.02, cage=0.002, icon=dict(az=-22, el=12))


@item
def mre():
    p = Item('mre', 7); f = film('fr', LB.mre(), 0.42, 0, 0.045, 70, crinkle=0.3); bk = mk('mreb', lambda g: dict(col=ramp3(g, nz(g, 30, 5), [(0.35, '#7a6644'), (0.65, '#8f7a56')]), rough=0.45, h=nz(g, 60, 5)), bump=0.0006, dirt=D_(0.4, 0.004, 0.3)); a = bag(f, bk, 0.165, 0.250, 0.046, seal=0.013, wr=0.0034, seed=9, power=4.2, lumps=0.0010, lscale=30)
    for v in a.data.vertices:                                                        # the boxes and pouches inside press through
        x, z = v.co.x, v.co.z; q = max(0, min(1, (0.5 * 0.046 - abs(v.co.y)) / 0.02)); s = -1 if v.co.y < 0 else 1; w = max(0, min(1, abs(v.co.y) / 0.010)); b1 = 1 / (1 + math.exp((abs(x + 0.020) - 0.046) / 0.0022)) / (1 + math.exp((abs(z - 0.085) - 0.052) / 0.0022)); b2 = 1 / (1 + math.exp((abs(x - 0.022) - 0.040) / 0.0022)) / (1 + math.exp((abs(z - 0.172) - 0.036) / 0.0022)); v.co.y += s * w * (0.0050 * b1 + 0.0036 * b2)
    apply(a, R(-90, 0, 0)); apply(a, T(0, 0, -bounds(a)[0].z)); p.sculpt(a, 1800); p.ship(512, hold='flat', ao=0.02, cage=0.002, icon=dict(az=-24, el=52))


def brick(id, art, W, H, w, d, h, rects, top, hold='box', bump_=0.0016, seed=1, **k):
    """a paper bag of something fine: square, soft-edged, its top folded over and glued down"""
    p = Item(id, 9); lk = printed('lab', art, rough=0.85, fibre=0.6, crinkle=0.30, dirt=D_(0.45, 0.005, 0.45, '#5a4a30'), wear=dict(color='#e2ddd0', rough=0.9, r=0.0012, k=0.35)); q = {s: (x0 / W, 1 - y1 / H, x1 / W, 1 - y0 / H) for s, (x0, y0, x1, y1) in rects.items()}; o = carton(w, d, h, lk, q, b=0, sub=30)
    for v in o.data.vertices:
        x, y, z = v.co.x / (w / 2), v.co.y / (d / 2), v.co.z / h * 2 - 1; r4 = lambda *a: sum(abs(t) ** 8 for t in a) ** (1 / 8); m = max(1e-6, r4(x, y, z)); s = max(abs(x), abs(y), abs(z)) / m; bul = (1 - x * x) * (1 - z * z) * (abs(y) > 0.99) * 0.0035 * np.sign(y); bx_ = (1 - y * y) * (1 - z * z) * (abs(x) > 0.99) * 0.0025 * np.sign(x); cr = bump_ * noise.fractal(Vector((v.co.x * 46 + seed, v.co.y * 46, v.co.z * 46)), 1.0, 2.0, 4); v.co = Vector((x * s * w / 2 + bx_ + cr, y * s * d / 2 + bul + cr, (z * s + 1) / 2 * h + 0.6 * cr))
    lo = bounds(o)[0].z; apply(o, T(0, 0, -lo)); deform(o, lambda v: Vector((v.x, v.y, max(0, v.z)))); fl = sheet(lambda u, v: ((u - 0.5) * w * 0.985, (v - 0.5) * d * 0.62 - d * 0.06, h - 0.0010 + 0.0022 * (0.4 + v) + 0.0009 * noise.fractal(Vector((u * 5, v * 3, seed)), 1.0, 2.0, 3)), 40, 12, look_of('flap', color=top, rough=0.88, dirt=D_(0.5, 0.004, 0.4, '#5a4a30')), (w, d), 0.0011); p.sculpt(o, 900); p.add(thin(fl, 160)); p.ship(512, hold=hold, ao=0.015, cage=0.003, icon=dict(az=-28, el=22)); return p


@item
def sugar(): brick('sugar', LB.sugar(), 1024, 640, 0.082, 0.056, 0.128, dict(front=(0, 0, 410, 640), right=(424, 0, 700, 640), back=(704, 0, 1024, 640), left=(424, 0, 700, 640), top=(10, 4, 400, 80), bottom=(10, 560, 400, 636)), '#a92a3a')
@item
def flour(): brick('flour', LB.flour(), 1024, 640, 0.086, 0.060, 0.134, dict(front=(0, 0, 420, 640), right=(424, 0, 700, 640), back=(704, 0, 1024, 640), left=(424, 0, 700, 640), top=(720, 380, 1010, 620), bottom=(720, 380, 1010, 620)), '#d3c39c', bump_=0.0022, seed=4)


def boxed(id, art, W, H, w, d, h, rects, dents=(), **k):
    p = Item(id, 8); lk = printed('lab', art, rough=0.42, fibre=0.15, crinkle=0.12, under=('#a08a64', 0.9, 0.0), dirt=D_(0.45, 0.005, 0.35, '#4a3a24'), wear=dict(color='#b09a74', rough=0.9, r=0.0010, k=0.55)); q = {s: (x0 / W, 1 - y1 / H, x1 / W, 1 - y0 / H) for s, (x0, y0, x1, y1) in rects.items()}; o = carton(w, d, h, lk, q, b=0, sub=36)
    for v in o.data.vertices:
        x, y, z = v.co.x / (w / 2), v.co.y / (d / 2), v.co.z / h * 2 - 1; v.co.y += np.sign(y) * (abs(y) > .99) * (1 - x * x) * (1 - z ** 4) * 0.0022; v.co += Vector((N3(v.co.x * 12, v.co.y * 12, v.co.z * 12), N3(v.co.x * 12, v.co.z * 12, 5), 0)) * 0.0010
        for at, dr, dp, r in dents: v.co += Vector(dr).normalized() * dp * math.exp(-((v.co - Vector(at)).length / r) ** 2)
    smooth(o, 40); lines = []; bk = bpy.data.materials['lab']; p.sculpt(o, 500); return p


@item
def cereal():
    w, d, h = 0.186, 0.0585, 0.2657; p = boxed('cereal', LB.cereal(), 1310, 1024, w, d, h, dict(front=(0, 0, 560, 800), right=(566, 0, 742, 800), back=(748, 0, 1308, 800), left=(566, 0, 742, 800), top=(0, 810, 560, 986), bottom=(780, 820, 1290, 1000)), [((w / 2, -d / 2, h), (-1, 0.6, -1), 0.010, 0.020), ((-w / 2, -d / 2, 0.0), (1, 0.5, 0.3), 0.006, 0.014), ((0.03, -d / 2, 0.13), (0, 1, 0), 0.0035, 0.030)]); p.ship(512, hold='box', ao=0.02, cage=0.003, icon=dict(az=-26, el=14))


@item
def crackers():
    w, h = 0.130, 0.190; d = 0.060; p = boxed('crackers', LB.crackers(), 1024, 1024, w, d, h, dict(front=(0, 0, 520, 760), right=(526, 0, 766, 760), back=(0, 0, 520, 760), left=(526, 0, 766, 760), top=(90, 790, 610, 1000), bottom=(780, 100, 1010, 900)), [((-w / 2, -d / 2, h), (1, 0.6, -1), 0.008, 0.017), ((w / 2, -d / 2, 0.05), (-1, 1, 0), 0.0035, 0.016)]); p.ship(512, hold='box', ao=0.02, cage=0.003, icon=dict(az=-28, el=18))


@item
def oats():
    p = Item('oats', 8); r = 0.0495; h = math.tau * r * 580 / 1024; lab = band([(r, 0.0035)] + [(r - 0.0004 * math.sin(i), 0.0035 + (h - 0.001) * i / 8) for i in range(1, 8)] + [(r, h + 0.0025)], printed('lab', LB.oats(), rough=0.55, fibre=0.35, crinkle=0.15, dirt=D_(0.5, 0.005, 0.4, '#4a3a24'), wear=dict(color='#e2d6ba', rough=0.9, r=0.001, k=0.3)), n=44, k=1.25); cd = look_of('cdrim', color='#a8926a', rough=0.9, dirt=D_(0.6, 0.003, 0.4), mottle=0.2); plz = look_of('oatlid', color='#c9c0a4', rough=0.35, dirt=D_(0.5, 0.004, 0.35))
    foot = lathe([(0, 0.0030), (r - 0.003, 0.0030), (r - 0.002, 0.0), (r + 0.0010, 0.0), (r + 0.0012, 0.0036), (r, 0.0042)], look=cd, n=44); z = h + 0.0010; ld = lathe([(r + 0.0004, z - 0.0070), (r + 0.0020, z - 0.0068), (r + 0.0020, z + 0.0020), (r + 0.0008, z + 0.0032), (r - 0.0030, z + 0.0032), (r - 0.0042, z + 0.0012), (0, z + 0.0012)], look=plz, n=44); dented([lab, foot, ld], ((-0.034, -0.034, 0.050), (1, 1, 0.1), 0.0045, 0.018)); p.add(lab, foot, ld); p.ship(512, hold='can', ao=0.02, icon=dict(az=-14, el=20))


def dented(objs, *ds):
    for o in objs:
        realize(o)
        for v in o.data.vertices:
            for at, d, k, r in ds: v.co += Vector(d).normalized() * k * math.exp(-((v.co - Vector(at)).length / r) ** 2)
        o.data.update()
    return objs


@item
def salt():
    p = Item('salt', 9); r = 0.0400; h = math.tau * r * 520 / 1024; lab = band([(r, 0.0030)] + [(r, 0.0030 + (h - 0.001) * i / 6) for i in range(1, 6)] + [(r, h + 0.0020)], printed('lab', LB.salt(), rough=0.5, fibre=0.3, crinkle=0.12, dirt=D_(0.5, 0.005, 0.35, '#8a8a88'), wear=dict(color='#cfc8b8', rough=0.9, r=0.001, k=0.3)), n=42, k=1.25); cd = look_of('cdrim', color='#bcb298', rough=0.9, dirt=D_(0.6, 0.003, 0.4), mottle=0.2); al = L('steel'); z = h + 0.0030
    foot = lathe([(0, 0.0030), (r - 0.003, 0.0028), (r - 0.002, 0.0), (r + 0.0009, 0.0), (r + 0.0011, 0.0032), (r, 0.0038)], look=cd, n=42); top = lathe([(r, z - 0.0042), (r + 0.0010, z - 0.0036), (r + 0.0009, z), (r - 0.0014, z), (r - 0.0022, z - 0.0022), (0, z - 0.0022)], look=look_of('ptop', color='#1f3f7a', rough=0.6, dirt=D_(0.5, 0.003, 0.4, '#cfc8b8')), n=42)
    sp = [bx((0.017, 0.013, 0.0007), (0, -0.0235, z - 0.0018), al, b=0), apply(plate([(-0.0070, 0), (0.0070, 0), (0.0078, 0.0125), (-0.0078, 0.0125)], 0.0006, al, b=0), T(0, -0.0205, z - 0.0018) @ R(38, 0, 0)), bx((0.0006, 0.0085, 0.0070), (0.0072, -0.0245, z + 0.0010), al, b=0), bx((0.0006, 0.0085, 0.0070), (-0.0072, -0.0245, z + 0.0010), al, b=0)]; gr = mk('saltg', lambda g: dict(col=ramp3(g, nz(g, 900, 2), [(0.35, '#b8b6b0'), (0.65, '#eceae6')]), rough=0.4)); rr = random.Random(2); sl = [bx((0.0008, 0.0008, 0.0008), (rr.gauss(0, 0.007), -0.020 + rr.gauss(0, 0.006), z - 0.0018), gr, (rr.random() * 90, 0, rr.random() * 90), b=0) for _ in range(26)]; dented([lab, foot, top], ((0.030, -0.026, 0.028), (-1, 0.9, 0), 0.003, 0.014)); p.add(lab, foot, top, sp, sl); p.ship(512, hold='can', ao=0.015, icon=dict(az=-14, el=26))


@item
def chocolate():
    p = Item('chocolate', 9); w, L_ = 0.076, 0.150; ch = mk('choc', lambda g: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 45, 5), 0.7), g.m('MULTIPLY', nz(g, 400, 3), 0.2)), [(0.30, '#2c130a'), (0.44, '#451f10'), (0.60, '#5e2e18')]), rough=0.34, h=nz(g, 90, 4)), bump=0.0003, dirt=dict(color='#8a6a50', k=0.25, dist=0.003, haze=0.6)); fo = mk('cfoil', lambda g: dict(col=ramp3(g, nz(g, 60, 5), [(0.35, '#a89c84'), (0.65, '#cfc4a8')]), rough=0.26, metal=1.0, h=g.m('ADD', nz(g, 70, 5, 0.6), g.m('MULTIPLY', voro(g, 130, 'DISTANCE_TO_EDGE'), 1.2))), bump=0.0022); sq = []
    for j in range(6):
        for i in range(3):
            if j == 5 and i == 2: continue
            sq.append(bx((0.0232, 0.0232, 0.0085), ((i - 1) * 0.0240, -L_ / 2 + 0.014 + j * 0.0240, 0.00475), ch, b=0.0022, seg=1))
    sq.append(bx((0.0705, 0.1405 if False else 0.118, 0.0050), (0, -0.0140, 0.0030), ch, b=0.0008)); sq.append(bx((0.047, 0.026, 0.0050), (-0.012, 0.0560, 0.0030), ch, b=0.0008)); W2 = w / 2; cut_ = 0.016
    def wrapf(r0, th, look_, y0, y1, jag, seed, amp, art=False):
        """paper round the bar: x across the top, round the edges and flat below"""
        per = [(-0.004, 0.0), (-W2 + 0.0015, 0.0), (-W2, 0.0015), (-W2, 0.0080), (-W2 + 0.0018, 0.0098), (0, 0.0101), (W2 - 0.0018, 0.0098), (W2, 0.0080), (W2, 0.0015), (W2 - 0.0015, 0.0), (0.004, 0.0)]; C = curve(per, 2 if art else 6); acc = [0.0]
        for i in range(1, len(C)): acc.append(acc[-1] + math.dist(C[i], C[i - 1]))
        def f(u, v): i = int(round(u * (len(C) - 1))); x, z = C[i]; e = y1 + jag * (0.5 * N3(u * 9, seed) + 0.6 * N3(u * 26, seed + 3)); y = y0 + (e - y0) * v; n = Vector((x, z - 0.005)).normalized() if abs(x) > W2 - 0.002 else Vector((0, 1 if z > 0.005 else -1)); k = th + amp * abs(noise.fractal(Vector((x * 70, y * 70, z * 70 + seed)), 1.0, 2.0, 3)) + (0.006 * max(0, v - 0.88) / 0.12 * (0.5 + N3(u * 14, 2)) * (z > 0.005) if jag else 0); return (x + n.x * k, y, max(0.0001, z + n.y * k))
        return sheet(f, len(C) - 1, 9 if art else 40, look_, (1, 1)), C, acc
    foil, _, _ = wrapf(0, 0.0003, fo, -L_ / 2 - 0.001, 0.045, 0.012, 3, 0.0010); pr = printed('lab', LB.choco(), rough=0.5, fibre=0.4, crinkle=0.2, dirt=D_(0.4, 0.004, 0.35, '#7a5a34'), wear=dict(color='#9a7a5a', rough=0.9, r=0.001, k=0.3)); slv, C, acc = wrapf(0, 0.0010, pr, -L_ / 2 + 0.002, 0.024, 0.0, 5, 0.0003, True); uv = slv.data.uv_layers['src'].data; u0, v0 = min(q.uv.x for q in uv), min(q.uv.y for q in uv)
    for l in slv.data.loops: c = slv.data.vertices[l.vertex_index].co; q = uv[l.index]; vv = q.uv.y - v0; q.uv = ((0.25 + c.x / w * 0.485) if c.z > 0.0035 else (0.75 - c.x / w * 0.485), 0.02 + 0.96 * vv)
    slv['aspect'] = 2.0; isl(slv, 1.3); end = pillow((w * 0.98, 0.014, 0.008), (0, -L_ / 2 - 0.0005, 0.0050), fo, puff=0.4, crease=0.003, n=10, seed=2); r = random.Random(3); cr = [apply(chunk(r.uniform(0.001, 0.003), 0.002, 0.0012, ch, i, 1, 0.7, 0.3), T(0.030 + r.gauss(0, 0.008), 0.064 + r.gauss(0, 0.006), 0.0012)) for i in range(6)]; heap(p, sq, 700, rays=50, k=0.9); p.add(thin(foil, 700), slv, end, cr); p.ship(512, hold='flat', ao=0.012, cage=0.001, define=dict(two_sided=True), icon=dict(az=-26, el=50))


if __name__ == '__main__': go()
