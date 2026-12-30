"""What grows: fruit, roots, ears, mushrooms, herbs. Scans from Poly Haven where there is one, the rest sculpted here."""
from shapes import *


@item
def apple():
    p = Item('apple'); a = scan_in('food_apple_01', (0.078, None, None), target=1500); p.add(a); p.ship(512, hold='small', ao=0.02, icon=dict(el=22))


def root_look(g, base='#c65a14', dark='#8a3a0c', pale='#e08a3a'):
    xyz = sep(g, g.coord()); n = nz(g, 55, 6, 0.6); rings = nz(g, 1.0, 5, 0.65, stretch=(40, 260, 40)); c = ramp3(g, g.m('ADD', g.m('MULTIPLY', n, 0.6), g.m('MULTIPLY', rings, 0.4)), [(0.30, dark), (0.48, base), (0.68, pale)])
    cr = g.ramp(nz(g, 1.0, 4, 0.7, stretch=(55, 420, 55)), 0.60, 0.70); c = g.mix(g.m('MULTIPLY', cr, 0.75), c, lin('#5a2a12')); soil = g.ramp(nz(g, 38, 7, 0.7), 0.56, 0.74); c = g.mix(g.m('MULTIPLY', soil, 0.55), c, lin('#3a2716'))
    return dict(col=c, rough=g.m('ADD', 0.42, g.m('MULTIPLY', soil, 0.4)), h=g.m('SUBTRACT', g.m('MULTIPLY', rings, 0.7), g.m('MULTIPLY', cr, 0.9)))


@item
def carrot():
    p = Item('carrot'); r = random.Random(3); k = mk('carrot', root_look, bump=0.0009); gr = mk('stem', lambda g: dict(col=ramp3(g, nz(g, 90, 4), [(0.3, '#3f5a1c'), (0.7, '#7d9440')]), rough=0.6)); lf = mk('frond', lambda g: dict(col=ramp3(g, nz(g, 70, 4), [(0.3, '#27401a'), (0.7, '#5c7a2c')]), rough=0.75), wear=dict(color='#8a7a3a', k=0.3, r=0.001))
    def one(x, rot, s, sd):
        def f(a, t):
            y = t; rr = (1 - (1 - min(1, y * 14)) ** 2) ** 0.5 * (0.0035 + 0.0155 * y ** 0.62) * (1 - max(0, y - 0.955) * 13); rr *= 1 + 0.05 * N3(math.cos(a) * 1.4, math.sin(a) * 1.4, y * 9 + sd) + 0.03 * N3(sd, y * 46, math.cos(a)); return rr, y * 0.165
        o = ball(f, k, 40, 90); deform(o, lambda v: Vector((v.x + 0.007 * math.sin(v.z * 17 + sd), v.y + 0.005 * math.sin(v.z * 26 + sd), v.z))); st = []
        for i in range(7):
            a = i * 2.4 + sd; l = r.uniform(0.028, 0.075); q = Vector((math.cos(a) * 0.0055, math.sin(a) * 0.0055, 0.160)); d = Vector((math.cos(a) * 0.45, math.sin(a) * 0.45, 1)).normalized(); e = q + d * l + Vector((0, 0.01, 0)) * r.uniform(-1, 1); st.append(tube(curve([q, q + d * l * 0.5, e], 3), [0.0026 - 0.0012 * j / 6 for j in range(7)], gr, 6))
            if l > 0.045:
                for j in range(9):
                    t = 0.45 + 0.55 * j / 8; b = q.lerp(e, t); o2 = leafy(lambda v, L_=r.uniform(0.012, 0.020): L_ if v is None else 0.0026 * math.sin(math.pi * min(1, v * 0.9 + 0.08)) * (1.0 + 0.6 * math.sin(v * 21)), lf, bend=r.uniform(0.2, 1.4), nu=2, nv=5, seed=j); st.append(apply(o2, T(*b) @ R(r.uniform(10, 70), 0, j * 137 + sd * 50)))
        return [apply(q, T(x, 0, 0) @ R(0, 0, rot) @ S(s) @ T(0, 0.08, 0.016) @ R(90, 0, 0)) for q in [o] + st]
    a = one(-0.018, 8, 1.0, 1.7); b = one(0.024, -9, 0.86, 5.1); hi = join([a[0], b[0]]); lo, _ = bounds(hi); p.sculpt(hi, 900); p.add(a[1:], b[1:]); p.ship(512, hold='small', ao=0.02, define=dict(two_sided=True), icon=dict(az=-40, el=42))


@item
def potato():
    p = Item('potato', 10); a = scan_in('sweet_potato', None, target=1400); s0 = kit.LOOKS[a.data.materials[0].name]; g = s0['g']; b = grey(g, s0['col']); c = ramp3(g, b, [(0.05, '#3a2a18'), (0.16, '#7a5c36'), (0.34, '#a8875a')]); soil = g.ramp(nz(g, 60, 6, 0.7), 0.52, 0.70); c = g.mix(g.m('MULTIPLY', soil, 0.55), c, lin('#4a3622')); s0['col'] = c; g.put(s0['bsdf'].inputs['Base Color'], c); s0['rough'] = g.m('ADD', 0.72, g.m('MULTIPLY', soil, 0.2)); g.put(s0['bsdf'].inputs['Roughness'], s0['rough'])
    b2 = copy(a); apply(a, T(-0.030, 0, 0.028) @ R(90, 0, 14) @ S(1.02, 0.94, 0.98) @ T(0, 0, -0.05)); apply(b2, T(0.032, 0.012, 0.026) @ R(90, 100, -30) @ S(0.92, 0.88, 0.74) @ T(0, 0, -0.05)); p.add(a, b2); [apply(o, T(0, 0, -bounds(o)[0].z)) for o in (a, b2)]; p.ship(512, hold='small', ao=0.03, icon=dict(az=-20, el=34))


@item
def baked_potato():
    p = Item('baked_potato', 9); sk = mk('skin', lambda g: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 45, 6, 0.65), 0.7), g.m('MULTIPLY', nz(g, 260, 3), 0.3)), [(0.28, '#20130a'), (0.45, '#5a3a1e'), (0.62, '#8a6238'), (0.8, '#a37c4c')]), rough=0.78, h=g.m('ADD', nz(g, 130, 5, 0.7), g.m('MULTIPLY', nz(g, 700, 2), 0.3))), bump=0.0014)
    fl = mk('flesh', lambda g: dict(col=ramp3(g, nz(g, 120, 6, 0.7), [(0.25, '#c49a4c'), (0.45, '#e6cf96'), (0.7, '#f0e4bd')]), rough=0.72, h=nz(g, 210, 6, 0.75)), bump=0.0030); bt = mk('butter', lambda g: dict(col=ramp3(g, nz(g, 60, 3), [(0.3, '#e0b440'), (0.7, '#f0d272')]), rough=0.16)); fo = L('foil')
    def f(a, t):
        z = -math.cos(math.pi * t); r = math.sin(math.pi * t) ** 0.86; x = 1 + 0.07 * N3(math.cos(a) * 1.3, math.sin(a) * 1.3, z * 1.7 + 4); return r * 0.031 * x, z * 0.053
    o = ball(f, sk, 72, 60); apply(o, R(90, 0, 0)); deform(o, lambda v: Vector((v.x * 1.06, v.y, v.z * 0.90)))
    # the cut along the top, pushed open, the flesh heaped up in it
    def open_(v):
        w = math.exp(-(v.y / 0.036) ** 4); g_ = math.exp(-(v.x / 0.0090) ** 2) * w
        if v.z > 0: v.z += 0.004 * w * math.exp(-((abs(v.x) - 0.015) / 0.006) ** 2) - 0.020 * g_; v.x += math.copysign(0.0055, v.x) * w * math.exp(-(v.x / 0.012) ** 2) if abs(v.x) > 1e-6 else 0
        return v
    deform(o, open_); m = ball(lambda a, t: ((math.sin(math.pi * t) ** 0.7) * 0.0135 * (1 + 0.22 * N3(math.cos(a) * 2, math.sin(a) * 2, t * 14)), -math.cos(math.pi * t) * 0.037), fl, 40, 60); apply(m, T(0, 0, 0.0235) @ R(90, 0, 0)); puffed(m, 0.0032, 130, 2, 5)
    b = bx((0.013, 0.015, 0.006), (0, 0, 0), bt, b=0.002, seg=3); wobble(b, 0.0010, 90, 3); apply(b, T(0.001, -0.004, 0.0375) @ R(7, -5, 24)); dr = ball(lambda a, t: (math.sin(math.pi * t) * 0.013 * (1 + 0.35 * N3(math.cos(a) * 2, math.sin(a) * 2, 1.0)), -math.cos(math.pi * t) * 0.0016), bt, 26, 10); apply(dr, T(0.002, -0.005, 0.0352))
    p.sculpt(o, 1300); p.sculpt(m, 700); p.add(b, dr); r = random.Random(4); gn = look_of('chive', color='#4c7a2a', rough=0.5); p.add([cy(0.0011, 0.0028, (r.uniform(-0.010, 0.010), r.uniform(-0.024, 0.024), 0.0378 + r.uniform(0, 0.001)), gn, (r.uniform(0, 90), 0, r.uniform(0, 360)), 6, 0) for _ in range(16)])
    p.ship(512, hold='small', ao=0.02, icon=dict(az=-48, el=40))


LIB['foil'] = dict(color='#b9bab8', rough=0.28, metal=1.0)


@item
def corn():
    p = Item('corn', 9); r = random.Random(2); H = 0.165; rows, per = 16, 40
    ker = mk('kernel', lambda g: dict(col=g.mix(g.m('MULTIPLY', g.ramp(nz(g, 26, 4), 0.55, 0.75), 0.4), g.mix(g.ramp(sep(g, g.coord('src'))[1], 0.0, 0.55), lin('#a8761c'), hsv(g, ramp3(g, nz(g, 46, 5), [(0.28, '#d79a1a'), (0.5, '#ecc03a'), (0.75, '#f3d873')]), 0.5, 1.0, 1.0)), lin('#c98a1c')), rough=0.26))
    prof = lambda t: 0.0225 * (1 - (max(0, 0.10 - t) / 0.10) ** 2 * 0.30) * (1 - max(0, t - 0.55) ** 2 * 1.9) * (1 if t < 0.985 else 0.6)
    ks = []
    for i in range(rows):
        for j in range(per):
            t = (j + 0.5 + 0.10 * math.sin(i * 2.1)) / per; a = math.tau * (i + 0.12 * math.sin(j * 0.35 + i * 0.3)) / rows; rr = prof(t); w = math.tau * rr / rows * 0.50; h = H / per * 0.54; miss = t > 0.93 and r.random() < 0.45
            if miss: continue
            o = ico(1.0, 2, ker); s = r.uniform(0.94, 1.04); deform(o, lambda v: Vector((math.copysign(abs(v.x) ** 0.72, v.x) * w, math.copysign(abs(v.y) ** 0.72, v.y) * h, v.z * 0.0052 * s * (0.55 if t > 0.9 else 1)))); uv = o.data.uv_layers['src'].data
            for l in o.data.loops: uv[l.index].uv.y = max(0, min(1, o.data.vertices[l.vertex_index].co.z / 0.0052 * 0.5 + 0.5))
            ks.append(apply(o, R(0, 0, math.degrees(a)) @ T(rr, 0, t * H) @ R(0, 90, 0) @ R(0, 0, 90)))
    core = lathe([(0, 0)] + [(prof(t) * 0.99, t * H) for t in np.linspace(0, 1, 12)] + [(0, H + 0.002)], look=look_of('cob', color='#c9a860', rough=0.9), n=32); hi = join(ks + [core]); low = lathe([(0, -0.001)] + [(prof(t) + 0.0040 * (0.6 if t > 0.92 else 1), t * H) for t in np.linspace(0, 1, 14)] + [(0.006, H + 0.003), (0, H + 0.004)], look=None, n=24)
    hu = mk('husk', lambda g: dict(col=g.mix(g.ramp(sep(g, g.coord('src'))[1], 0.25, 1.0), g.mix(nz(g, 40, 3), lin('#a8b06a'), lin('#7f8f42')), ramp3(g, nz(g, 1.0, 4, 0.6, g.coord('src'), stretch=(60, 3, 1)), [(0.36, '#3f5620'), (0.50, '#6f8a3a'), (0.64, '#b0a662')])), rough=0.7, h=nz(g, 1.0, 3, 0.6, g.coord('src'), stretch=(70, 1.5, 1))), bump=0.0008); sl = look_of('silk', color='#7a5226', rough=0.7); lv = []
    for i, (a, bend, l) in enumerate(((20, -0.75, 0.150), (100, -2.1, 0.135), (185, -0.55, 0.160), (262, -2.5, 0.125), (320, -1.3, 0.14))):
        o = leafy(lambda v, l=l: l if v is None else 0.0215 * (1 - v ** 2.6) ** 0.8 * (0.75 + 0.6 * min(1, v * 3)) + 0.0006, hu, bend=0.0, cup=0.0, nu=8, nv=16, seed=i)
        def fit(v, a=math.radians(a), b=bend, l=l):                 # wrapped round the foot of the cob, then falling away
            t = v.y / l; th = a + v.x / 0.0262; free = max(0.0, t - 0.16); rr = 0.0262 + 0.0006 * i; z = v.y * 1.0; dr = 0.0
            ang = b * free ** 1.0 * -1.0; k = min(1.0, free * 3.0); out_ = 0; s = l * free
            if abs(ang) > 1e-4: out_ = s * (1 - math.cos(ang)) / ang; zz = l * 0.16 * min(1, t / 0.16) + s * math.sin(ang) / ang
            else: zz = z
            th = a + v.x / 0.0262 * (1 - 0.45 * k); foot = min(1.0, 0.42 + 0.58 * min(1, max(0, t) / 0.14) ** 0.6); return Vector((math.cos(th) * (rr * foot + out_), math.sin(th) * (rr * foot + out_), zz - 0.010 + 0.0015 * math.sin(t * 13 + i)))
        lv.append(deform(o, fit))
    stalk = lathe([(0, -0.040), (0.0085, -0.040), (0.0090, -0.030), (0.0080, -0.012), (0.018, -0.003), (0.024, 0.004)], look=hu, n=12); silk = [tube(curve([(math.cos(a) * 0.004, math.sin(a) * 0.004, H - 0.004), (math.cos(a) * 0.010, math.sin(a) * 0.010, H + 0.012), (math.cos(a) * r.uniform(0.012, 0.026), math.sin(a) * 0.022, H + r.uniform(0.012, 0.024))], 2), 0.0005, sl, 3) for a in [r.random() * 6.3 for _ in range(12)]]
    allp = [hi, low, stalk] + lv + silk; lay = T(0, 0.0, 0.0) @ R(0, 0, -62) @ R(-86, 0, 0) @ R(0, 0, 40); [apply(o, lay) for o in allp]; p.sculpt(hi, 0, low=low, k=1.25); p.add(stalk, lv, silk); lo, _ = bounds(*[o for o in allp if o is not hi]); p.ship(512, hold='small', ao=0.02, cage=0.0035, define=dict(two_sided=True), icon=dict(az=-20, el=42))


@item
def tomato():
    p = Item('tomato', 9); k = mk('tom', lambda g: dict(col=g.mix(g.ramp(g.m('ADD', sep(g, g.coord())[2], g.m('MULTIPLY', nz(g, 30, 4), 0.030)), 0.058, 0.085), ramp3(g, nz(g, 24, 5, 0.6), [(0.34, '#74130a'), (0.50, '#9c1d0e'), (0.66, '#b8431c')]), lin('#b5561c')), rough=g.m('ADD', 0.14, g.m('MULTIPLY', g.ramp(nz(g, 70, 6, 0.7), 0.4, 0.65), 0.30)), h=nz(g, 420, 3)), bump=0.0003, dirt=dict(color='#4a2c18', k=0.35, dist=0.01, haze=0.5)); gr = mk('calyx', lambda g: dict(col=ramp3(g, nz(g, 150, 4), [(0.3, '#2c4418'), (0.7, '#5f7a30')]), rough=0.7))
    def one(s, sd):
        def f(a, t):
            ph_ = math.pi * t; z = -math.cos(ph_); lob = 1 + 0.035 * math.cos(5 * a + sd) * (0.4 + 0.6 * t) + 0.03 * math.cos(2 * a + sd * 2); r = math.sin(ph_) ** 0.92 * 0.0365 * lob; dimp = 0.008 * math.exp(-(r / 0.013) ** 2) if t > 0.5 else -0.003 * math.exp(-(r / 0.012) ** 2); return r, z * 0.0285 - dimp
        o = ball(f, k, 36, 22); top = 0.0205; q = [tube(curve([(0, 0, top - 0.002), (0.001, 0.001, top + 0.006), (0.005, 0.002, top + 0.012)], 3), [0.0022, 0.0020, 0.0019, 0.0018, 0.0018, 0.0020, 0.0024], gr, 7)]
        for i in range(5): q.append(apply(leafy(lambda v: 0.021 if v is None else 0.0030 * math.sin(math.pi * min(1, v * 0.80 + 0.20)) ** 0.8, gr, bend=[-0.6, 0.5, -0.9, 0.9, 0.1][i], cup=0.5, nu=2, nv=6, seed=i, vein=0.3), T(0, 0, top + 0.0035) @ R(6, 0, i * 72 + sd * 31)))
        return [apply(x, S(s)) for x in [o] + q]
    a = one(1.0, 0.4); b = one(0.86, 2.0); lo = bounds(a[0])[0].z; [apply(x, T(-0.030, 0, -lo) @ R(0, 0, 20)) for x in a]; [apply(x, R(38, 24, 0)) for x in b]; lo = bounds(b[0])[0].z; [apply(x, T(0.038, -0.012, -lo)) for x in b]
    p.add(a, b); p.ship(512, hold='small', ao=0.02, define=dict(two_sided=True), icon=dict(az=-20, el=32), budget=7000)


@item
def cabbage():
    p = Item('cabbage', 6); r = random.Random(5)
    def vein(g):
        s = sep(g, g.coord('src')); u, v = s[0], s[1]; x = g.m('SUBTRACT', u, 0.5); ax = g.m('ABSOLUTE', x); mid = g.ramp(ax, 0.045, 0.0); wv = g.m('ADD', g.m('SUBTRACT', v, g.m('MULTIPLY', ax, 0.95)), g.m('MULTIPLY', nz(g, 5, 3, 0.5, g.coord('src')), 0.05)); side = g.ramp(g.m('ABSOLUTE', g.m('SUBTRACT', g.m('FRACT', g.m('MULTIPLY', wv, 6.5)), 0.5)), 0.075, 0.0); side = g.m('MULTIPLY', side, g.ramp(ax, 0.48, 0.2)); net = g.ramp(voro(g, 26, 'DISTANCE_TO_EDGE', g.coord('src')), 0.05, 0.0); vn = g.m('MAXIMUM', mid, g.m('MAXIMUM', g.m('MULTIPLY', side, 0.75), g.m('MULTIPLY', net, 0.28)))
        c = ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 14, 5), 0.6), g.m('MULTIPLY', g.ramp(v, 0.0, 1.0), 0.4)), [(0.25, '#a8b86a'), (0.5, '#6d8f3e'), (0.75, '#3f6a2c')]); c = g.mix(vn, c, lin('#cfd8a0')); hole = g.ramp(nz(g, 60, 5, 0.7), 0.70, 0.74); c = g.mix(g.m('MULTIPLY', hole, 0.8), c, lin('#6a5a2a')); return dict(col=c, rough=g.m('ADD', 0.42, g.m('MULTIPLY', nz(g, 40, 4), 0.2)), h=g.m('ADD', g.m('MULTIPLY', vn, 0.9), g.m('MULTIPLY', nz(g, 60, 4), 0.35)))
    k = mk('cab', vein, bump=0.0022, dirt=dict(color='#3c4a20', k=0.35, dist=0.02, haze=0.0)); hs = []; ls = []
    core = ball(lambda a, t: (math.sin(math.pi * t) * 0.070 * (1 + 0.03 * N3(math.cos(a) * 1.5, math.sin(a) * 1.5, t * 3)), -math.cos(math.pi * t) * 0.064), k, 40, 24); ls.append(core)
    for i in range(10):
        # each leaf hugs the head from its foot upwards; the outer ones turn away at the rim
        outer = i >= 6; R0 = 0.072 + 0.0016 * i; az = i * 137.5 + 20; sp = 1.15 if not outer else 1.25; top = 2.75 if not outer else r.uniform(1.75, 2.1)
        def f(u, v, i=i, outer=outer, R0=R0, sp=sp, top=top):
            uu = (u - 0.5) * 2; th = 0.28 + v * (top - 0.28) + 0.02 * math.sin(uu * 5 + i); wd = sp * (math.sin(math.pi * min(1, 0.16 + 0.84 * v * (1.0 if outer else 0.92))) ** 0.55); ph_ = uu * wd * (0.9 if v < 0.5 else 0.9 - (v - 0.5) * 0.4); e = max(abs(uu) ** 3, v ** 5) ; rr = R0 + (0.030 * e + 0.010 * e * math.sin(uu * 9 + v * 11 + i) if outer else 0.004 * e + 0.0016 * math.sin(uu * 8 + i)) + 0.0014 * N3(uu * 4, v * 5, i)
            s_ = math.sin(th); return (rr * s_ * math.sin(ph_), -rr * s_ * math.cos(ph_) , -rr * 0.93 * math.cos(th))
        o = sheet(f, 14, 14, k); uv = o.data.uv_layers['src'].data; u0, v0 = min(q.uv.x for q in uv), min(q.uv.y for q in uv)
        for q in uv: q.uv = (q.uv.x - u0, q.uv.y - v0)
        ls.append(apply(o, R(0, 0, az)))
    st = lathe([(0, -0.078), (0.013, -0.078), (0.015, -0.070), (0.020, -0.060)], look=look_of('stump', color='#b9b47c', rough=0.8), n=12); al = join(ls + [st]); lo = bounds(al)[0].z; apply(al, R(12, 0, 0)); prune(al, rays=70, reach=0.5, two=True); p.add(al); p.ship(512, hold='two', ao=0.04, define=dict(two_sided=True), icon=dict(az=-25, el=34))


@item
def pumpkin():
    p = Item('pumpkin', 5)
    def lk(g):
        c = g.coord(); s = sep(g, c); a = g.m('ARCTAN2', s[1], s[0]); rib = g.m('ABSOLUTE', g.m('SINE', g.m('MULTIPLY', a, 6))); n = nz(g, 18, 6, 0.65); col = ramp3(g, g.m('ADD', g.m('MULTIPLY', rib, 0.45), g.m('MULTIPLY', n, 0.55)), [(0.30, '#7a3208'), (0.46, '#b4560f'), (0.60, '#cd741c'), (0.74, '#d99a4c')]); wart = g.ramp(nz(g, 95, 7, 0.75), 0.56, 0.64); col = g.mix(g.m('MULTIPLY', wart, 0.6), col, lin('#a88650')); gn = g.ramp(g.m('ADD', s[2], g.m('MULTIPLY', n, 0.05)), 0.165, 0.20); col = g.mix(g.m('MULTIPLY', gn, 0.5), col, lin('#6a6a28')); soil = g.ramp(g.m('ADD', s[2], g.m('MULTIPLY', n, 0.16)), 0.135, 0.06); col = g.mix(g.m('MULTIPLY', soil, 0.5), col, lin('#4a3520')); return dict(col=col, rough=g.m('ADD', 0.36, g.m('MULTIPLY', n, 0.25)), h=g.m('ADD', g.m('MULTIPLY', wart, 0.7), g.m('MULTIPLY', nz(g, 160, 4), 0.25)))
    k = mk('pump', lk, bump=0.0014, dirt=dict(color='#5a2a0c', k=0.4, dist=0.02, haze=0)); st = mk('pstem', lambda g: dict(col=ramp3(g, nz(g, 1.0, 5, 0.6, stretch=(120, 120, 25)), [(0.25, '#3c3418'), (0.55, '#7a7038'), (0.8, '#a89a62')]), rough=0.85, h=nz(g, 1.0, 4, 0.6, stretch=(160, 160, 20))), bump=0.002)
    def f(a, t):
        z = -math.cos(math.pi * t); rr = math.sin(math.pi * t) ** 0.75; rib = abs(math.sin(a * 6 + 0.25 * N3(math.cos(a) * 2, math.sin(a) * 2))) ** 0.55; R_ = 0.105 * (0.90 + 0.10 * rib) * (1 + 0.03 * math.cos(a + 1)); r = rr * R_; d = 0.022 * math.exp(-(r / 0.034) ** 2) if t > 0.5 else -0.014 * math.exp(-(r / 0.04) ** 2); return r, 0.083 + z * 0.083 * (1 + 0.04 * rib * rr) - d
    o = ball(f, k, 108, 40); s = tube(curve([(0, 0, 0.140), (0.002, 0, 0.158), (0.010, 0.003, 0.178), (0.024, 0.006, 0.190)], 4), [0.017, 0.013, 0.0105, 0.0095, 0.009, 0.0085, 0.0085, 0.0085, 0.0088, 0.0095, 0.0105, 0.0115, 0.012], st, profile=[(math.cos(math.tau * i / 20) * (1 + 0.13 * math.cos(5 * math.tau * i / 20)), math.sin(math.tau * i / 20) * (1 + 0.13 * math.cos(5 * math.tau * i / 20))) for i in range(20)])
    p.sculpt(o, 2000); p.add(s); p.ship(512, hold='two', ao=0.05, icon=dict(az=-30, el=24))


@item
def egg():
    p = Item('egg', 10); k = mk('shell', lambda g: dict(col=g.mix(g.m('MULTIPLY', g.ramp(nz(g, 330, 5, 0.7), 0.58, 0.66), 0.65), ramp3(g, nz(g, 40, 4), [(0.3, '#b98c66'), (0.7, '#d0a883')]), lin('#8a5a38')), rough=0.55, h=g.m('MULTIPLY', nz(g, 1600, 2), 0.6)), bump=0.00015); w = mk('shellw', lambda g: dict(col=ramp3(g, nz(g, 40, 4), [(0.3, '#d8cbb4'), (0.7, '#e8dfcd')]), rough=0.55, h=g.m('MULTIPLY', nz(g, 1600, 2), 0.6)), bump=0.00015)
    def one(m, at, rot):
        o = ball(lambda a, t: (0.0215 * math.sin(math.pi * t) * (1 - 0.16 * -math.cos(math.pi * t) * 0.9), -math.cos(math.pi * t) * 0.0285), m, 24, 16); apply(o, R(*rot)); return apply(o, T(at[0], at[1], -bounds(o)[0].z))
    p.add(one(k, (-0.027, 0.006), (78, 0, 25)), one(w, (0.022, 0.016), (84, 0, -50)), one(k, (0.004, -0.026), (80, 0, 100))); p.ship(256, hold='small', ao=0.02, icon=dict(el=34))


if __name__ == '__main__': go()
