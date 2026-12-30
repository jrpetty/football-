"""Cartridges, home-made weapons, hand tools and the things that go with cars."""
from contents import *
from cloths import weave, folded_strip, twine_round
import labels3 as LB
import packs

REG.clear()


def met(name, color, rough=0.35, metal=1.0, rust=0.05, k=0.5, wear='#c9c7c0', wk=0.35, r=0.0008, dist=0.004, dc='#2a241c', scale=20, haze=0.22):
    return look(name, color=color, rough=rough, metal=metal, dirt=dict(color=dc, k=k, dist=dist, haze=haze), wear=dict(color=wear, rough=rough * 0.85, metal=metal, r=r, k=wk) if wear else None, rust=dict(k=rust, scale=scale, r=0.003) if rust else None)
def cart_(name, scale=1.0, **k): return look(name, **k)
def pla(name, color, rough=0.45, wear=None, k=0.5, dc='#5a4a36', **kw): return look(name, color=color, rough=rough, dirt=dict(color=dc, k=k, dist=0.004, haze=0.3), wear=dict(color=wear, rough=min(1, rough + 0.25), r=0.0009, k=0.35) if wear else None, **kw)
def lay(o, x, y, z=None, rz=0, rx=0):
    """turn something modelled upright so that it lies on the table"""
    objs = flat([o]); [apply(q, R(0, 0, rz) @ R(rx, 0, 0) @ R(0, 90, 0)) for q in objs]; lo, hi = bounds(*objs); [apply(q, T(x - (lo.x + hi.x) / 2, y - (lo.y + hi.y) / 2, -lo.z if z is None else z - lo.z)) for q in objs]; return objs
def put(o, x, y, z=0.0, rz=0): objs = flat([o]); [apply(q, T(x, y, z) @ R(0, 0, rz)) for q in objs]; return objs
def cased(o): return join(flat([o]))


# ------------------------------------------------------------------ cartridges
BR = lambda: met('cbrass', '#b98a44', 0.26, 1.0, 0, 0.45, '#e0bd78', 0.35, 0.0005, 0.0015, '#3a240c')
CU = lambda: met('ccop', '#b0663a', 0.24, 1.0, 0, 0.35, '#d89a70', 0.3, 0.0005, 0.0015, '#3a1c0c')


def r9(n=16):
    b, c = BR(), CU(); return [lathe([(0, 0.0006), (0.0022, 0.0006), (0.0024, 0.0001), (0.0044, 0), (0.00497, 0.0004), (0.00497, 0.0012), (0.0043, 0.0017), (0.0043, 0.0025), (0.0049, 0.0032), (0.00482, 0.01915), (0.0046, 0.01925)], look=b, n=n), lathe([(0.0046, 0.01900), (0.00451, 0.0215), (0.0041, 0.0250), (0.0031, 0.0279), (0.0018, 0.0293), (0, 0.0297)], look=c, n=n)]
def r308(n=16):
    b, c, l = BR(), CU(), met('clead', '#6f6e6c', 0.5, 0.7, 0, 0.4, None); return [lathe([(0, 0.0006), (0.0027, 0.0006), (0.0030, 0.0001), (0.0054, 0), (0.0060, 0.0005), (0.0060, 0.0013), (0.0052, 0.0019), (0.0052, 0.0028), (0.00597, 0.0038), (0.00577, 0.0396), (0.0045, 0.0437), (0.00436, 0.0511), (0.0041, 0.0512)], look=b, n=n), lathe([(0.0041, 0.0508), (0.00391, 0.0540), (0.0037, 0.0585), (0.0029, 0.0650)], look=c, n=n), lathe([(0.0029, 0.0650), (0.0018, 0.0688), (0.0010, 0.0702), (0, 0.0706)], look=l, n=n)]
def r12(n=24):
    b, h = BR(), pla('hull', '#8f1a14', 0.38, '#b8584a', 0.4, '#3a1c10'); pr = [(0.0098, 0.0150), (0.01005, 0.0162), (0.01005, 0.0672), (0.0096, 0.0690), (0.0084, 0.0698), (0.0074, 0.0692), (0, 0.0668)]; o = lathe(pr, look=h, n=n)
    for v in o.data.vertices:                                                      # the star crimp
        q = math.hypot(v.co.x, v.co.y)
        if v.co.z > 0.0666 and q < 0.0083: a = math.atan2(v.co.y, v.co.x); v.co.z += 0.0008 * math.cos(6 * a) * (q / 0.0083)
    rib = lathe([(0.0101, 0.0162), (0.0101, 0.0163)], look=h, n=3); bpy.data.objects.remove(rib); return [lathe([(0, 0.0006), (0.0030, 0.0006), (0.0032, 0.0002), (0.0100, 0), (0.0111, 0.0005), (0.0111, 0.0017), (0.0103, 0.0022), (0.0103, 0.0155), (0.0100, 0.0162)], look=b, n=n), cy(0.0029, 0.0004, (0, 0, 0.0004), met('prim', '#c0b8a0', 0.3, 1, 0), n=10, b=0), o]


def ammo(id, art, one, w, d, h, stand_, lie, icon):
    p = Item(id, 6); lk = printed('ab', art, under=('#a88c62', 0.95, 0), rough=0.42, crinkle=0.2, dirt=D_(0.4, 0.003, 0.3, '#4a3a24'), wear=dict(color='#b89c70', rough=0.95, r=0.0009, k=0.4)); W, H = 1024, 720; U = lambda x0, y0, x1, y1: (x0 / W, 1 - y1 / H, x1 / W, 1 - y0 / H)
    b = carton(w, d, h, lk, dict(front=U(2, 2, 698, 298), back=U(2, 2, 698, 298), right=U(708, 2, 1022, 298), left=U(708, 2, 1022, 298), top=U(2, 308, 698, 718), bottom=U(708, 308, 1022, 718)), b=0.0007, sub=3, wob=0.0010); b['aspect'] = W / H; isl(b, 1.6); put(b, 0, d * 0.5 + 0.004, 0, 5); p.add(b)
    for i, (x, y) in enumerate(stand_): p.add(put(one(), x, y, 0, i * 77))
    for i, (x, y, rz) in enumerate(lie): p.add(lay(one(), x, y, None, rz, i * 50))
    p.ship(512, hold='box', ao=0.012, icon=icon)


@item
def ammo_9mm(): ammo('ammo_9mm', LB.am_9(), r9, 0.112, 0.066, 0.046, [(0.028, -0.012), (0.040, -0.016), (0.034, -0.026), (0.047, -0.006)], [(-0.022, -0.016, 160), (-0.004, -0.024, 205), (-0.036, -0.030, 130), (0.010, -0.036, 190)], dict(az=-22, el=34))
@item
def ammo_shells(): ammo('ammo_shells', LB.am_12(), r12, 0.128, 0.076, 0.055, [(0.030, -0.018), (0.054, -0.014)], [(-0.032, -0.022, 172), (-0.022, -0.048, 200), (0.042, -0.048, 158)], dict(az=-22, el=34))
@item
def ammo_rifle(): ammo('ammo_rifle', LB.am_308(), r308, 0.128, 0.076, 0.055, [(0.040, -0.012), (0.053, -0.020)], [(-0.030, -0.014, 176), (-0.018, -0.032, 190), (-0.034, -0.050, 168), (0.040, -0.046, 150)], dict(az=-22, el=34))


# ------------------------------------------------------------------ long arms
@item
def bolt():
    p = Item('bolt', 6); sh = pla('carbon', '#1c1d1f', 0.42, '#4a4a4a', 0.4); st = met('bhead', '#b4b3ae', 0.22, 1, 0.02); r = 0.0044; L_ = 0.44; o = [lathe([(0, -L_ / 2), (r, -L_ / 2), (r, L_ / 2), (0, L_ / 2)], look=sh, n=12)]; o.append(lathe([(r + 0.0001, L_ / 2 - 0.030), (r + 0.0001, L_ / 2 - 0.075)][::-1], look=pla('bcrest', '#c4501c', 0.4), n=12))
    o += [lathe([(r, L_ / 2 - 0.001), (r * 1.1, L_ / 2 + 0.002), (r * 0.8, L_ / 2 + 0.010), (r * 0.72, L_ / 2 + 0.030), (0.0012, L_ / 2 + 0.040), (0, L_ / 2 + 0.043)], look=st, n=10)]
    for k in range(3):
        a = 90 + 120 * k; b = plate([(0.0025, L_ / 2 + 0.007), (0.0150, L_ / 2 + 0.006), (0.0130, L_ / 2 + 0.012), (0.0016, L_ / 2 + 0.038), (0.0016, L_ / 2 + 0.030), (0.0075, L_ / 2 + 0.014), (0.0032, L_ / 2 + 0.014)], 0.0008, st, b=0.0002, seg=1); apply(b, R(0, 0, a)); o.append(b)
        f = plate(curve([(0.0040, -L_ / 2 + 0.020), (0.0165, -L_ / 2 + 0.022), (0.0172, -L_ / 2 + 0.034), (0.0040, -L_ / 2 + 0.088)], 3, True), 0.0009, pla('vane' + 'ab'[k > 0], ('#d8d4c6', '#c4501c')[k > 0], 0.55, None, 0.35), b=0); apply(f, R(0, 0, a) @ T(0.0002, 0, 0)); o.append(f)
    o.append(lathe([(r * 1.0, -L_ / 2 + 0.004), (r * 1.08, -L_ / 2 - 0.004), (r * 0.9, -L_ / 2 - 0.009), (0, -L_ / 2 - 0.009)][::-1], look=pla('nock', '#c4501c', 0.4), n=10)); [apply(q, R(0, 90, 0) @ R(0, 0, 60)) for q in o]; z = bounds(*o)[0].z; p.add(*[apply(q, T(0, 0, -z)) for q in o]); p.ship(512, hold='long', ao=0.01, icon=dict(az=0, el=70, roll=-45, short=(-0.10, 0.14, 0.30)))


def shaft(path, r, lk, n=12): return tube(path, r, lk, n)
ash = lambda name='ash', tint='#c9a878': look(name, scan='oak_veneer_01', size=0.5, tint=tint, val=1.0, rough=0.55, wear=dict(color='#e0c698', rough=0.75, r=0.002, k=0.3), dirt=dict(color='#3a2814', k=0.7, dist=0.01, haze=0.5), bump=0.9)


@item
def spear():
    p = Item('spear', 5); b = mk('pole', lambda g: (lambda n: dict(col=ramp3(g, n, ((0.34, '#6a4c2c'), (0.47, '#a07c4e'), (0.62, '#c4a274'))), rough=0.75, h=n))(g.m('ADD', g.m('MULTIPLY', nz(g, 1.0, 5, 0.6, stretch=(7, 130, 130)), 0.7), g.m('MULTIPLY', nz(g, 30, 5), 0.3))), bump=0.0014, dirt=dict(color='#2e2012', k=0.7, dist=0.008, haze=0.5)); L_ = 1.30; n = 30; P = []; rr = []
    for i in range(n + 1): t = i / n; x = -0.86 + L_ * t; P.append((x, 0.006 * N3(t * 3, 1), 0.006 * N3(t * 3, 9))); rr.append(0.0150 - 0.0025 * t + 0.0008 * N3(t * 14, 4) + (0.0022 * math.exp(-((t - 0.37) / 0.012) ** 2) + 0.0018 * math.exp(-((t - 0.71) / 0.012) ** 2)))
    pole = tube(P, rr, b, 12); st = met('kblade', '#b9b7b1', 0.24, 1, 0.08, 0.5); bl = blade([(0.0, -0.013, 0.013, 0.0024), (0.07, -0.0145, 0.0150, 0.0023), (0.13, -0.0130, 0.0150, 0.0021), (0.165, -0.0085, 0.0115, 0.0018), (0.188, -0.0030, 0.0055, 0.0014), (0.200, 0.0010, 0.0015, 0.0009)], st, grind=0.4); apply(bl, T(0.40, 0, 0.0045) @ R(0, 90, 0) @ R(0, 0, 90) @ R(0, 0, 0)); tang = bx((0.10, 0.018, 0.0024), (0.385, 0, 0.0128), st, b=0.0004); cord = look_of('cord', scan='hessian_230', size=0.05, color='#7a6440', rough=1.0, dirt=D_(0.8, 0.003, 0.4)); wr = []
    for x0, x1, m in ((0.335, 0.375, 13), (0.395, 0.437, 14)): wr.append(tube([(x0 + (x1 - x0) * i / (m * 12), 0.0168 * math.cos(math.tau * i / 12), 0.0020 + (0.0178 + 0.0007 * N3(i * .4)) * math.sin(math.tau * i / 12)) for i in range(m * 12 + 1)], 0.0016, cord, 5))
    hi = join(wr); lo = [lathe([(0.0150, x0 - 0.002), (0.0186, x0), (0.0186, x1), (0.0150, x1 + 0.002)], look=cord, n=14) for x0, x1 in ((0.335, 0.375), (0.395, 0.437))]; [apply(q, T(0, 0, 0.0020) @ R(0, 90, 0)) for q in lo]; lo = join(lo); p.sculpt(hi, 0, low=lo); tail = tube(curve([(0.34, -0.016, 0.004), (0.325, -0.024, -0.004), (0.300, -0.026, -0.012), (0.285, -0.022, -0.0145)], 4), 0.0016, cord, 5); tp = look_of('dtape', color='#8f9190', rough=0.4, metal=0.3, dirt=D_(0.6, 0.003, 0.4), mottle=0.2); w = wrap(0.0160, 0, 0.09, tp, pitch=0.024, thick=0.0012, n=16); apply(w, T(-0.52, 0.003, 0.002) @ R(0, 90, 0))
    p.add(pole, bl, tang, tail, w); p.ship(512, hold='long', ao=0.015, cage=0.0035, icon=dict(az=0, el=66, roll=-45, short=(-0.80, 0.26, 0.16)))


@item
def steel_axe():
    p = Item('steel_axe', 5); st = met('ahead', '#5e6064', 0.42, 1, 0.05, 0.55, '#a8a8a6', 0.45, 0.0015); ed = met('aedge', '#c6c5c0', 0.18, 1, 0.0, 0.25, None); hd = ash()
    S_ = [(-0.040, 0.030, 0.030), (-0.040, -0.028, 0.030), (-0.018, 0.032, 0.036), (0.018, 0.032, 0.036)]
    bm = bmesh.new(); st_ = [(-0.050, 0.026, -0.024, 0.030), (-0.040, 0.028, -0.026, 0.034), (0.0, 0.031, -0.030, 0.037), (0.030, 0.033, -0.034, 0.030), (0.062, 0.042, -0.052, 0.019), (0.092, 0.055, -0.076, 0.011), (0.112, 0.060, -0.088, 0.0062)]; rows = []
    for x, z1, z0, t in st_: rows.append([bm.verts.new((x, s * t / 2 * (1 - 0.18 * abs(2 * q - 1) ** 3), z0 + (z1 - z0) * q)) for s, q in ((-1, 0), (-1, .35), (-1, .7), (-1, 1), (1, 1), (1, .7), (1, .35), (1, 0))])
    for a, b in zip(rows, rows[1:]):
        for k in range(8): bm.faces.new((a[k], a[(k + 1) % 8], b[(k + 1) % 8], b[k]))
    bm.faces.new(rows[0]); bm.faces.new(rows[-1]); bmesh.ops.recalc_face_normals(bm, faces=bm.faces); head = new_obj('head', bm, st); bevel(head, 0.0022, 2, 40); box_uv(head); smooth(head, 35)
    bm = bmesh.new(); m = 12; E = []                                              # the ground edge, a bow
    for i in range(m + 1): q = i / m; z = -0.088 + 0.148 * q; bow = 1 - abs(2 * q - 1) ** 2.2; E.append([bm.verts.new(v) for v in ((0.1115, -0.0031 * (1 - 0.18 * abs(2 * q - 1) ** 3), z), (0.1115, 0.0031 * (1 - 0.18 * abs(2 * q - 1) ** 3), z), (0.124 + 0.016 * bow, 0, z * (1.0 + 0.07 * abs(2 * q - 1))))])
    for a, b in zip(E, E[1:]): bm.faces.new((a[0], b[0], b[2], a[2])); bm.faces.new((a[2], b[2], b[1], a[1]))
    bm.faces.new(E[0]); bm.faces.new(E[-1]); bmesh.ops.recalc_face_normals(bm, faces=bm.faces); edge = new_obj('edge', bm, ed); box_uv(edge); smooth(edge, 40)
    secs = [(-0.70, -0.012, 0.030, 0.044, 0.012), (-0.685, -0.008, 0.034, 0.050, 0.010), (-0.65, 0.000, 0.027, 0.040, 0.004), (-0.58, 0.006, 0.025, 0.035, 0.0), (-0.46, 0.006, 0.026, 0.036), (-0.30, 0.0, 0.027, 0.039), (-0.16, -0.002, 0.027, 0.042), (-0.06, 0, 0.024, 0.044), (0.040, 0, 0.022, 0.046)]
    han = loft([(y, x if len(s) else x, w, h) for y, x, w, h, *s in secs], hd, 16, 2.3); [apply(o, T(0, 0, 0) @ R(0, 90, 0)) for o in ()]
    apply(han, Matrix(((0, 0, 1, 0), (1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 0, 1)))); wd = plate([(0.012, -0.001), (0.012, 0.001), (-0.014, 0.0016), (-0.014, -0.0016)], 0.004, 'x' and st, b=0, rot=(-90, 0, 0), at=(0, 0, 0.041)); tp = look_of('gtape', color='#23211f', rough=0.9, dirt=D_(0.6, 0.003, 0.5, '#6a5a44')); g = wrap(lambda z: (0.0195, 0.0150, 0.004, 0), -0.60, -0.42, tp, pitch=0.022, thick=0.0012, n=16)
    o = [head, edge, han, wd, g]; M = R(0, 0, -90) @ Matrix(((0, 0, 0, 0), (0, 0, 0, 0), (0, 0, 0, 0), (0, 0, 0, 1))) if False else Matrix(((0, 0, 1, 0), (1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 0, 1)))
    [apply(q, M) for q in o]; z = bounds(*o)[0].z; p.add(*[apply(q, T(0.30, 0, -z)) for q in o]); p.ship(512, hold='long', ao=0.02, icon=dict(az=0, el=84, roll=-45, short=(-0.10, 0.20, 0.45)))


@item
def shovel():
    """a round-point digging shovel; built along x with the fists of the held model at x = 0.03 and -0.075, blade at +x, hollow side up"""
    p = Item('shovel', 4); X0, XB, L_ = -0.17, 0.735, 0.295; hd = ash('ashs', '#a99a80')
    def w_(v): a = 0.080 + 0.026 * min(1, v / 0.22) ** 0.6; return a if v < 0.42 else 0.106 * max(0.0, 1 - ((v - 0.42) / 0.58) ** 2.15) ** 0.62
    def top(u, v): y = u * w_(v); g = math.exp(-(y / 0.0155) ** 2) * max(0.0, 1 - v / 0.46) ** 0.8; return Vector((XB + v * L_, y, -0.0100 + 0.026 * (abs(y) / 0.106) ** 2 * (1 - 0.35 * v) + 0.0205 * g + v * L_ * 0.17 + 0.012 * v * v + 0.0012 * N3(y * 22, v * 5, 4) + (-0.0030 * math.exp(-(((v - 0.96) / 0.03) ** 2 + ((u - 0.3) / 0.5) ** 2)))))
    def bfn(g):
        s = sep(g, g.coord('src')); x, y = s[0], s[1]; n = nz(g, 26, 6, 0.62); m = nz(g, 90, 5, 0.6); sc = nz(g, 1.0, 4, 0.6, stretch=(40, 900, 40)); rim = g.m('ADD', g.ramp(x, 0.150, 0.275), g.m('MULTIPLY', g.m('SUBTRACT', n, 0.5), 0.9)); br = g.ramp(rim, 0.30, 0.75); pat = ramp3(g, n, ((0.34, '#2c2723'), (0.5, '#4a443e'), (0.66, '#5f4a38'))); st = g.mix(sc, lin('#7d8082'), lin('#c4c6c6')); col = g.mix(br, pat, st); e = g.m('ADD', g.m('ADD', g.m('MULTIPLY', n, 0.9), g.m('MULTIPLY', m, 0.35)), g.m('MULTIPLY', g.ramp(x, 0.215, 0.02), 0.34)); ea = g.ramp(e, 0.845, 0.905); soil = ramp3(g, m, ((0.34, '#2a1e13'), (0.5, '#46331f'), (0.66, '#6a5033'))); col = g.mix(ea, col, soil)
        return dict(col=col, rough=g.lerp(ea, g.lerp(br, 0.62, 0.30), 0.98), metal=g.lerp(ea, g.lerp(br, 0.55, 1.0), 0.0), h=g.m('ADD', g.m('MULTIPLY', ea, g.m('ADD', 0.8, g.m('MULTIPLY', m, 1.6))), g.m('MULTIPLY', sc, 0.10)))
    bl = mk('shblade', bfn, bump=0.0022, dirt=dict(color='#4a3722', k=0.55, dist=0.014, haze=0.15), wear=dict(color='#d6d8d8', rough=0.25, metal=1, r=0.0012, k=0.5)); sk = met('shsock', '#4c4742', 0.55, 0.7, 0.22, 0.6, '#9a9c9c', 0.45, 0.0016)
    def shell(nu, nv, lk):
        bm = bmesh.new(); uvl = bm.loops.layers.uv.new('src'); T_ = 0.0024; rows = [[], []]
        for side in (0, 1): rows[side] = [[bm.verts.new(top(min(1, max(-1, i / nu * 2 - 1)), min(v, 0.9985)) - Vector((0, 0, T_ * side * (1 if 0 < i < nu and v < 0.99 else 0.35)))) for i in range(nu + 1)] for v in (1 - (1 - j / nv) ** 1.7 for j in range(nv + 1))]
        def f(vs):
            q = bm.faces.new(vs); q.smooth = True
            for l in q.loops: l[uvl].uv = (l.vert.co.x - XB, l.vert.co.y)
        for j in range(nv):
            for i in range(nu): f((rows[0][j][i], rows[0][j + 1][i], rows[0][j + 1][i + 1], rows[0][j][i + 1])); f((rows[1][j][i], rows[1][j][i + 1], rows[1][j + 1][i + 1], rows[1][j + 1][i]))
            f((rows[0][j][0], rows[1][j][0], rows[1][j + 1][0], rows[0][j + 1][0])); f((rows[0][j][nu], rows[0][j + 1][nu], rows[1][j + 1][nu], rows[1][j][nu]))
        for i in range(nu): f((rows[0][0][i], rows[0][0][i + 1], rows[1][0][i + 1], rows[1][0][i])); f((rows[0][nv][i], rows[1][nv][i], rows[1][nv][i + 1], rows[0][nv][i + 1]))
        bmesh.ops.recalc_face_normals(bm, faces=bm.faces); return smooth(new_obj('blade', bm, lk), 60)
    p.add(shell(16, 14, bl)); o = []
    for s in (1, -1): o.append(tube([top(s * k, 0.0) + Vector((-0.0015, 0, 0.0035)) for k in (0.30, 0.55, 0.80, 0.985)], 1.0, sk, up=(0, 0, 1), profile=[(0.0040, 0.0060), (0.0040, -0.0060), (-0.0040, -0.0044), (-0.0040, 0.0044)]))              # the turned steps
    M = Matrix(((0, 0, 1, 0), (1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 0, 1)))                                                     # a loft along y laid along x
    lay_ = lambda S_, lk, n, pw: (lambda q: (apply(q, Matrix(((0, 1, 0, 0), (-1, 0, 0, 0), (0, 0, 1, 0), (0, 0, 0, 1)))), q)[1])(loft([(x, z, w, h) for x, z, w, h in S_], lk, n, pw))
    han = lay_([(X0, 0, 0.022, 0.022), (X0 + 0.004, 0, 0.032, 0.032), (X0 + 0.016, 0, 0.0375, 0.0375), (X0 + 0.06, 0, 0.0365, 0.0365), (0.10, 0, 0.0345, 0.0345), (0.36, 0, 0.0355, 0.0355), (0.530, 0, 0.0365, 0.0365), (0.560, 0, 0.0365, 0.0365)], hd, 14, 2.0); so = lay_([(0.520, 0, 0.0400, 0.0400), (0.521, 0, 0.0412, 0.0412), (0.60, 0, 0.0400, 0.0400), (0.68, 0.0005, 0.0400, 0.0360), (0.735, 0.0020, 0.0460, 0.0270), (0.790, 0.0085, 0.0420, 0.0200), (0.850, 0.0205, 0.0240, 0.0110)], sk, 16, 2.3); rv = met('shriv', '#8a8c8c', 0.4, 1, 0.1); o += [han, so, apply(lathe([(0.0052, 0), (0.0046, 0.0020), (0, 0.0030)], look=rv, n=9), T(0.560, 0, 0.0200)), apply(lathe([(0.0052, 0), (0.0046, 0.0020), (0, 0.0030)], look=rv, n=9), T(0.560, 0, -0.0198) @ R(180, 0, 0))]
    p.add(o); p.ship(1024, hold='long', ao=0.03, icon=dict(az=0, el=84, roll=-45, short=(-0.44, 0.08, 0.30)), budget=4000)
    q = copy(bpy.data.objects['it_shovel']); apply(q, Matrix(((0, -1, 0, 0), (0, 0, -1, 0), (1, 0, 0, 0), (0, 0, 0, 1)))); kit.write_glb(os.path.join(SM, 'held_shovel.glb'), [(None, kit.mesh_data(q))]); print('held shovel', [round(v, 3) for b in bounds(q) for v in b])


@item
def steel_pickaxe():
    p = Item('steel_pickaxe', 5); st = met('phead', '#5e6064', 0.42, 1, 0.06, 0.55, '#b4b3ae', 0.5, 0.0018); hd = ash('ash2', '#c4a070'); S_ = []
    for i in range(15):
        t = i / 14 * 2 - 1; x = t * 0.27; z = -0.062 * t * t; w = 0.036 - 0.018 * abs(t) ** 1.2; h = 0.034 - 0.020 * abs(t) ** 1.4
        if t > 0.72: q = (t - 0.72) / 0.28; w, h = w * (1 + 1.5 * q), max(0.0024, h * (1 - 0.88 * q))                       # chisel end
        if t < -0.6: q = (-0.6 - t) / 0.4; w, h = w * (1 - 0.86 * q), h * (1 - 0.84 * q)                               # point
        S_.append((x, z, w, h))
    head = loft(S_, st, 12, 4.0); eye = bx((0.056, 0.070, 0.052), (0, 0, -0.002), st, b=0.010, seg=2, taper=None); secs = [(-0.80, 0, 0.034, 0.044), (-0.785, 0, 0.036, 0.047), (-0.70, 0, 0.030, 0.038), (-0.45, 0, 0.030, 0.039), (-0.20, 0, 0.033, 0.045), (-0.04, 0, 0.038, 0.056), (0.030, 0, 0.041, 0.060)]; han = loft([(y, x, w, h) for y, x, w, h in secs], hd, 14, 2.4); apply(han, R(90, 0, 0) @ R(0, 0, 0)); lo, hi = bounds(han)
    if hi.z > 0.2: apply(han, S(1, 1, -1)); 
    flip = bounds(han); han.data.flip_normals() if flip[1].z < 0.2 and False else None; col = bx((0.050, 0.060, 0.010), (0, 0, -0.031), st, b=0.003); tp = look_of('gtape', color='#23211f', rough=0.9, dirt=D_(0.6, 0.003, 0.5, '#6a5a44')); g = wrap(lambda z: (0.0160, 0.0205, 0, 0), -0.74, -0.58, tp, pitch=0.022, thick=0.0012, n=16)
    o = [head, eye, han, col, g]; bmn = bmesh.new(); bmn.from_mesh(han.data); bmesh.ops.recalc_face_normals(bmn, faces=bmn.faces); bmn.to_mesh(han.data); bmn.free()
    M = Matrix(((0, 0, 1, 0), (0, 1, 0, 0), (-1, 0, 0, 0), (0, 0, 0, 1))); [apply(q, M) for q in o]; z = bounds(*o)[0].z; p.add(*[apply(q, T(0.36, 0, -z)) for q in o]); p.ship(512, hold='long', ao=0.02, icon=dict(az=0, el=84, roll=-45, short=(-0.16, 0.24, 0.45)))


@item
def crossbow():
    p = Item('crossbow', 5); wd = look('cbw', scan='black_walnut_veneer_02', size=0.5, tint='#b08a68', rough=0.45, dirt=D_(0.6, 0.006, 0.4), wear=dict(color='#a88460', rough=0.75, r=0.0018, k=0.4), bump=0.6); bk = met('cbk', '#26282a', 0.5, 0.2, 0.04, 0.5, '#8a8a86', 0.4, 0.0010); lim = pla('limb', '#2b2f28', 0.45, '#5a5e50', 0.5); stg = look_of('strg', color='#8a2a1c', rough=0.9); al = met('cbal', '#8d8f90', 0.32, 1, 0.0)
    st = plate(curve([(-0.36, -0.076), (-0.362, 0.006), (-0.30, 0.014), (-0.20, 0.006), (-0.10, 0.012), (0.02, 0.014), (0.24, 0.014), (0.335, 0.010), (0.338, -0.010), (0.30, -0.020), (0.14, -0.024), (0.03, -0.024), (-0.055, -0.028), (-0.085, -0.044), (-0.108, -0.100), (-0.138, -0.108), (-0.152, -0.096), (-0.140, -0.040), (-0.155, -0.026), (-0.215, -0.030), (-0.29, -0.060)], 4, True), 0.040, wd, b=0.0075, seg=2); pad = bx((0.014, 0.043, 0.086), (-0.368, 0, -0.035), look_of('padr', color='#1b1a19', rough=0.95, dirt=D_(0.6, 0.004, 0.5, '#6a5a44')), b=0.005)
    rail = plate([(-0.0135, 0), (0.0135, 0), (0.0125, 0.010), (0.0032, 0.010), (0, 0.0072), (-0.0032, 0.010), (-0.0125, 0.010)], 0.40, bk, b=0.0004, seg=1); apply(rail, T(0.138, 0, 0.013) @ R(0, 0, 90)); hs = bx((0.098, 0.034, 0.030), (-0.070, 0, 0.026), bk, b=0.005, seg=2); rs = bx((0.090, 0.012, 0.008), (-0.068, 0, 0.044), bk, b=0.001); o = [st, pad, rail, hs, rs]
    scp = [lt([(0, 0), (0.0150, 0), (0.0165, 0.003), (0.0165, 0.026), (0.0125, 0.040), (0.0125, 0.100), (0.0155, 0.118), (0.0155, 0.136), (0.0140, 0.139), (0.0130, 0.139), (0.0130, 0.134), (0, 0.134)], (-0.148, 0, 0.072), bk, (0, 90, 0), 18), lt([(0, 0.0004), (0.0128, 0.0004), (0.0128, 0.0)][::-1], (-0.0135, 0, 0.072), look_of('lens', color='#1a2438', rough=0.05), (0, 90, 0), 18), cy(0.0070, 0.012, (-0.085, 0, 0.090), bk, n=12), cy(0.0070, 0.012, (-0.085, -0.0175, 0.072), bk, (90, 0, 0), n=12), bx((0.010, 0.022, 0.028), (-0.102, 0, 0.060), bk, b=0.003), bx((0.010, 0.022, 0.028), (-0.062, 0, 0.060), bk, b=0.003)]; o += scp
    ris = plate(curve([(-0.070, 0.0), (-0.050, 0.020), (0.0, 0.026), (0.050, 0.020), (0.070, 0.0), (0.050, -0.010), (0, -0.012), (-0.050, -0.010)], 3, True), 0.030, bk, b=0.004, seg=2, rot=(-90, 0, 0)); apply(ris, T(0.330, 0, 0.010) @ R(0, 0, -90)); o.append(ris); stp = tube(bend([(0.345, -0.032, 0.004), (0.415, -0.040, 0.0), (0.430, 0, -0.002), (0.415, 0.040, 0.0), (0.345, 0.032, 0.004)], 0.03, 5), 0.0042, bk, 8); o.append(stp)
    tips = []
    for s in (1, -1):
        for dz in (0.008, -0.004): L_ = curve([(0.336, s * 0.045, 0.010 + dz), (0.322, s * 0.12, 0.010 + dz), (0.275, s * 0.20, 0.010 + dz), (0.215, s * 0.255, 0.010 + dz)], 5); o.append(tube(L_, [1.0 - 0.35 * i / (len(L_) - 1) for i in range(len(L_))], lim, up=(0, 0, 1), profile=[(0.0044, 0.0040), (0.0044, -0.0040), (-0.0044, -0.0040), (-0.0044, 0.0040)]))
        o += [lt([(0.002, -0.007), (0.026, -0.007), (0.026, -0.005), (0.0225, -0.003), (0.0225, 0.003), (0.026, 0.005), (0.026, 0.007), (0.002, 0.007)], (0.212, s * 0.255, 0.014), al, n=22), cy(0.004, 0.030, (0.212, s * 0.255, 0.012), 'steel', n=8)]; tips.append((0.188, s * 0.262, 0.018))
    nk = (-0.022, 0, 0.026); o += [tube([tips[0], nk], 0.0013, stg, 5), tube([nk, tips[1]], 0.0013, stg, 5), tube([(0.236, 0.250, 0.010), (0.200, -0.232, 0.010)], 0.0011, stg, 5), tube([(0.236, -0.250, 0.013), (0.200, 0.232, 0.013)], 0.0011, stg, 5), tube([(nk[0] + 0.02, 0.013, nk[2] - 0.0002), nk, (nk[0] + 0.02, -0.013, nk[2])], 0.0017, look_of('serv', color='#1a1a1a', rough=0.8), 6)]
    o += [tube(bend([(-0.058, 0, -0.024), (-0.056, 0, -0.056), (0.002, 0, -0.056), (0.006, 0, -0.022)], 0.014, 4), 0.0030, bk, 6), tube(curve([(-0.022, 0, -0.020), (-0.026, 0, -0.034), (-0.020, 0, -0.046)], 3), 0.0024, 'steel' and L('steel'), 6)]
    sh = pla('carbon', '#1c1d1f', 0.42, '#4a4a4a', 0.4); o.append(tube([(-0.015, 0, 0.0268), (0.392, 0, 0.0268)], 0.0044, sh, 8)); o.append(lt([(0.0044, 0), (0.0042, 0.008), (0, 0.030)], (0.392, 0, 0.0268), met('bhead', '#b4b3ae', 0.22, 1, 0.02), (0, 90, 0), 8)); vn = [pla('vane' + 'ab'[k > 0], ('#d8d4c6', '#c4501c')[k > 0], 0.55, None, 0.35) for k in range(3)]
    for k in range(3): f = plate([(0.0, 0.0040), (0.004, 0.0150), (0.016, 0.0155), (0.062, 0.0040)], 0.0009, vn[k], b=0); apply(f, T(0.0, 0, 0.0268) @ R(90 * (k - 1), 0, 0)); o.append(f)
    z = bounds(*o)[0].z; p.add(*[apply(q, T(0, 0, -z)) for q in o]); p.ship(512, hold='two', ao=0.02, icon=dict(az=-38, el=44, roll=-26), budget=6500)


@item
def molotov():
    p = Item('molotov', 6); cl = weave('mrag', '#a89c84', size=0.10, stain='#6a5428', k=0.6); r = 0.0360; pr = [(0, 0.006), (0.020, 0.004), (0.030, 0.0), (0.034, 0.0012), (r, 0.005), (r, 0.120), (0.0340, 0.136), (0.0250, 0.156), (0.0160, 0.172), (0.0135, 0.186), (0.0132, 0.226), (0.0152, 0.228), (0.0152, 0.236), (0.0128, 0.238), (0.0104, 0.236), (0.0104, 0.190)]
    p.clear('body', lathe(pr, look=cm('it_glass_green'), n=32)); zt = 0.118; p.clear('liquid', lathe([(0, 0.0075), (0.026, 0.0062), (0.0335, 0.0095), (0.0338, zt), (0, zt + 0.0002)], look=cm('it_petrol'), n=30), at=(0, 0, 0.0062)); lb = band([(r + 0.0003, 0.030), (r + 0.0003, 0.098)], printed('ml', LB_old(), under=('#b8a678', 0.95, 0), rough=0.7, fibre=0.5, crinkle=0.5, dirt=D_(0.5, 0.003, 0.5)), n=24, arc=230, k=1.0); p.add(lb)
    hi = sheet(lambda u, v: (lambda t, a: (lambda q, c: (q * math.cos(a) * c[1] + c[0], q * math.sin(a) * c[1] - 0.002 * t, 0.190 + t * 0.105 - 0.055 * max(0, t - 0.62) ** 1.4 * 3.6))((0.0100 + 0.0035 * N3(math.cos(a) * 2, math.sin(a) * 2, t * 6)) * (1.0 if t < 0.45 else 1.0 + 2.4 * (t - 0.45) ** 1.1), (0.055 * max(0, t - 0.55) ** 1.3, 1.0 + 0.30 * math.sin(a * 5 + t * 6) * min(1, t * 1.6))))(v, u * math.tau), 90, 80, cl, (0.10, 0.12)); lo = copy(hi); thin(lo, 1100); p.sculpt(hi, 0, low=lo); wick = sheet(lambda u, v: ((u - .5) * 0.016 + 0.003 * N3(v * 4, 1), 0.004 * N3(v * 3, 7) + 0.002 * math.sin(u * 6), 0.200 - v * 0.110), 5, 14, cl, (0.02, 0.10)); p.add(wick)
    tp = look_of('dtape', color='#8f9190', rough=0.4, metal=0.3, dirt=D_(0.6, 0.003, 0.4), mottle=0.2); w = wrap(0.0142, 0.200, 0.232, tp, pitch=0.014, thick=0.0012, n=18); p.add(w); p.ship(512, hold='bottle', ao=0.015, define=dict(two_sided=True), icon=dict(az=-10, el=12, roll=-14))


def LB_old():
    f = os.path.join(ART, 'molo.png'); a = LB.Art(900, 420, '#d8caa0'); a.rect(16, 16, 884, 404, None, '#5a2a14', 6); a.text(450, 110, 'PINE HOLLOW', 'slab', 90, '#5a2a14', w=700); a.text(450, 210, 'Apple Brandy', 'lobster', 100, '#8f2418'); a.text(450, 310, '70 PROOF   -   750 ML', 'condb', 50, '#5a2a14'); LB.finish(a.done(), '', scuff=0.8, stain=0.7, fade=0.2, crease=0.7, tear=0.4, path=f); return f


@item
def pipe_bomb():
    p = Item('pipe_bomb', 6); g = met('gpipe', '#8c8f8e', 0.48, 0.9, 0.22, 0.65, '#b4b3ae', 0.35, 0.0010, scale=12); ci = met('ccap', '#5b5d5e', 0.6, 0.8, 0.25, 0.7, '#a8a7a2', 0.35, 0.0012, scale=12); r = 0.0168; L_ = 0.150; o = [cy(r, L_, (0, 0, 0), g, (0, 90, 0), n=24, b=0.0008)]
    for s in (1, -1):
        o.append(lathe([(0, 0.0), (0.017, 0.0), (0.0205, 0.0020), (0.0212, 0.006), (0.0212, 0.0185), (0.0230, 0.0195), (0.0230, 0.0255), (0.0218, 0.0268), (r, 0.0268)], (0, 0, 0), ci, n=24)); apply(o[-1], T(s * (L_ / 2 + 0.006), 0, 0) @ R(0, -90 * s, 0)); th = lathe([(r + 0.0002, i * 0.0011) if i % 2 else (r - 0.0006, i * 0.0011) for i in range(9)], look=g, n=24); apply(th, T(s * (L_ / 2 - 0.0225), 0, 0) @ R(0, -90 * s, 0)); o.append(th)
    tp = look_of('btape', color='#161616', rough=0.45, dirt=D_(0.5, 0.003, 0.4, '#6a5a44')); w = wrap(lambda z: (r + 0.0045, r + 0.0035, 0, 0), -0.026, 0.024, tp, pitch=0.019, thick=0.0014, n=22); apply(w, R(0, 90, 0)); o.append(w); nl = met('nailb', '#8e8c86', 0.35, 1, 0.12); rr = random.Random(3)
    for i in range(9): a = math.tau * i / 9 + rr.uniform(-.1, .1); x = rr.uniform(-0.006, 0.006); o += [apply(q, R(math.degrees(a), 0, 0) @ T(x, 0, r + 0.0024) @ R(0, 90 * (1 if i % 2 else -1), 0) @ T(0, 0, -0.040)) for q in (lathe([(0, 0.0), (0.0042, 0.0002), (0.0042, 0.0012), (0.0019, 0.0020), (0.0019, 0.076), (0, 0.082)], look=nl, n=8),)]
    fu = look_of('fuse', color='#8a9a4a', rough=0.95, dirt=D_(0.5, 0.002, 0.3)); F = curve([(L_ / 2 + 0.006, 0.0, 0.0), (L_ / 2 + 0.022, -0.002, 0.004), (L_ / 2 + 0.040, -0.014, -0.004), (L_ / 2 + 0.038, -0.034, -0.016), (L_ / 2 + 0.016, -0.046, -0.0205), (L_ / 2 - 0.010, -0.050, -0.0205)], 5); o += twine_round(F, 0.0019, fu, 2, 5); o.append(cy(0.0030, 0.004, (L_ / 2 + 0.0075, 0, 0), look_of('epoxy', color='#b8b09a', rough=0.5), (0, 90, 0), n=10)); z = bounds(*o)[0].z; p.add(*[apply(q, T(0, 0, -z)) for q in o]); p.ship(512, hold='long', ao=0.012, icon=dict(az=-14, el=44, roll=-32))


# ------------------------------------------------------------------ hand tools
def scanned(id, asset, size, target, hold, icon, rot=0, pose=None, res=512, dull=None, **k):
    p = Item(id, 6); o = scan_in(asset, size, target=target, rot=rot)
    if pose is not None: apply(o, pose)
    if dull: dullscan(o, *dull)
    apply(o, T(0, 0, -bounds(o)[0].z)); p.add(o); p.ship(res, hold=hold, ao=0.02, icon=icon, **k); return p


@item
def saw(): scanned('saw', 'handsaw_wood', None, 2200, 'long', dict(az=0, el=78, roll=-38), pose=R(-90, 0, 0) @ R(0, 0, 90))
@item
def screwdriver(): scanned('screwdriver', 'flathead_screwdriver', None, 1500, 'long', dict(az=0, el=74, roll=-42), pose=R(0, 90, 0))
@item
def wrench(): scanned('wrench', 'adjustable_wrench', None, 2200, 'long', dict(az=0, el=74, roll=-42), pose=R(0, 90, 0) @ R(0, 0, 90))


@item
def fishing_rod():
    p = Item('fishing_rod', 5); bl = pla('rodb', '#1d2f2a', 0.28, None, 0.35); ck = mk('corkg', lambda g: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 260, 5, 0.65), 0.7), g.m('MULTIPLY', voro(g, 420), 0.25)), ((0.30, '#5a3a1c'), (0.42, '#a87a4a'), (0.58, '#caa272'))), rough=0.9, h=nz(g, 500, 4)), bump=0.0006, dirt=dict(color='#2e2012', k=0.7, dist=0.006, haze=0.55)); al = met('ral', '#8d8f90', 0.3, 1, 0.0); bk = pla('rbk', '#1c1c1e', 0.4, '#6a6a68', 0.5); rd = pla('rrd', '#8f1f18', 0.35); o = []; x0 = -0.86; tip = 0.94
    f = lambda x: 0.045 * max(0, (x + 0.2) / 1.14) ** 2.2; P = [(x, 0, f(x)) for x in np.linspace(-0.46, tip, 18)]; o.append(tube(P, [0.0068 - 0.0056 * (i / 17) ** 0.8 for i in range(18)], bl, 8)); prof = [(0, 0), (0.0115, 0.0), (0.0130, 0.003), (0.0130, 0.010), (0.0120, 0.014), (0.0128, 0.10), (0.0140, 0.19), (0.0118, 0.215), (0.0100, 0.218)]; g1 = lathe(prof, (x0, 0, 0), ck, (0, 90, 0), 14); se = lathe([(0.0102, 0.0), (0.0102, 0.105), (0.0128, 0.108), (0.0128, 0.122), (0.0102, 0.125), (0.0102, 0.135)], (x0 + 0.216, 0, 0), bk, (0, 90, 0), 14); g2 = lathe([(0.0102, 0), (0.0125, 0.006), (0.0128, 0.03), (0.0100, 0.062), (0.0072, 0.068)], (x0 + 0.349, 0, 0), ck, (0, 90, 0), 14); bt = lathe([(0, -0.004), (0.0125, -0.004), (0.0135, 0.0), (0.0135, 0.012), (0.0118, 0.012)], (x0, 0, 0), bk, (0, 90, 0), 14); o += [g1, se, g2, bt]
    rx = x0 + 0.275                                                                 # the reel hangs beside it as it lies: turned flat
    re = [bx((0.062, 0.012, 0.0035), (rx, 0, -0.0120), al, b=0.001), tube(curve([(rx, 0, -0.012), (rx + 0.004, 0, -0.034), (rx + 0.002, 0, -0.050)], 4), [0.0052] * 9, bk, 8), lt([(0, -0.024), (0.014, -0.024), (0.0185, -0.018), (0.0195, 0.002), (0.0225, 0.006), (0.0225, 0.010), (0.0, 0.010)], (rx - 0.002, 0, -0.066), bk, (0, 90, 0), 18), lt([(0.0165, 0.010), (0.0215, 0.012), (0.0215, 0.015), (0.0160, 0.017), (0.0160, 0.033), (0.0215, 0.035), (0.0205, 0.038), (0.0080, 0.040), (0.0080, 0.044), (0, 0.044)], (rx - 0.002, 0, -0.066), al, (0, 90, 0), 20), lt([(0.0163, 0.0172), (0.0190, 0.019), (0.0190, 0.031), (0.0163, 0.0328)], (rx - 0.002, 0, -0.066), look_of('line', color='#b8c0a0', rough=0.5), (0, 90, 0), 18), tube(curve([(rx + 0.012, 0.022, -0.066), (rx + 0.026, 0.026, -0.080), (rx + 0.030, 0.0, -0.096), (rx + 0.026, -0.026, -0.080), (rx + 0.012, -0.022, -0.066)], 4), 0.0011, al, 5), tube(bend([(rx - 0.008, -0.014, -0.066), (rx - 0.008, -0.034, -0.066), (rx + 0.018, -0.040, -0.052)], 0.006, 3), 0.0026, al, 6), lt([(0, -0.006), (0.0060, -0.005), (0.0066, 0.002), (0.0050, 0.012), (0, 0.013)], (rx + 0.019, -0.044, -0.052), rd, (90, 0, 0), 12)]; o += re; gd = []
    for x, q in ((-0.22, 0.0115), (0.10, 0.0085), (0.38, 0.0062), (0.62, 0.0048), (0.80, 0.0038), (0.935, 0.0028)): z = f(x); s = 0.0068 - 0.0056 * ((x + 0.46) / 1.40) ** 0.8; gd.append((x, 0, z - s - q * 1.25)); o += [tube([(x, q * math.cos(t), z - s - q * 1.25 + q * math.sin(t)) for t in np.linspace(0, math.tau, 13)[:-1]], 0.0007, al, 4, closed=True), tube([(x - q * 1.4, 0, z - s), (x, 0, z - s - q * 0.25)], 0.0007, al, 4), lathe([(s + 0.0005, -0.005), (s + 0.0009, 0), (s + 0.0005, 0.005)], (x - q * 1.2, 0, z), rd, (0, 90, 0), 8)]
    o.append(tube([(rx + 0.028, 0, -0.052), *gd, (0.90, -0.02, f(0.9) - 0.03), (0.70, -0.030, -0.02), (0.46, -0.028, -0.030)], 0.00045, look_of('line', color='#b8c0a0', rough=0.5), 3)); fl = lt([(0, 0), (0.003, 0.004), (0.0085, 0.016), (0.0090, 0.022), (0.0060, 0.032), (0.0016, 0.038), (0.0013, 0.056), (0, 0.056)], (0.46, -0.028, -0.030), rd, (0, -84, 6), 12); o += [fl, lathe([(0.0092, 0.0205), (0.0092, 0.0245)], (0.46, -0.028, -0.030), pla('flw', '#d8d4c6', 0.4), (0, -84, 6), 12)]
    [apply(q, R(-78, 0, 0)) for q in o]; z = bounds(*o)[0].z; p.add(*[apply(q, T(0, 0, -z)) for q in o]); p.ship(512, hold='long', ao=0.012, icon=dict(az=0, el=70, roll=-45, short=(-0.44, 0.92, 0.22)), budget=4200)


# ------------------------------------------------------------------ small things
def dcell(k=1.4):
    r, H = 0.0171, 0.0615; al = met('bat_al', '#b0aea8', 0.3, 1, 0.02); br = met('bat_br', '#c09a50', 0.3, 1, 0.02); return [band([(r, 0.0022), (r, 0.0572)], printed('bt', LB.batt(), under=('#a8a69e', 0.35, 1.0), rough=0.34, metal=0.0, dirt=D_(0.4, 0.002, 0.3)), n=30, k=k), lathe([(0, 0.0004), (0.0135, 0.0004), (0.0140, 0.0), (0.0162, 0.0), (r, 0.0010), (r, 0.0022)], look=al, n=30), lathe([(r, 0.0572), (r - 0.0003, 0.0584), (0.0150, 0.0587), (0.0140, 0.0578), (0.0060, 0.0580)], look=al, n=30), lathe([(0.0062, 0.0580), (0.0060, 0.0610), (0.0050, H), (0, H)], look=br, n=18)]


@item
def battery(): p = Item('battery', 6); a = put(dcell(), -0.014, 0.012, 0, 6); b = lay(dcell(), 0.016, -0.020, None, 24, 0); p.add(a, b); p.ship(512, hold='small', ao=0.01, icon=dict(az=-14, el=28))


@item
def lighter():
    p = Item('lighter', 6); H = 0.052; al = met('lgm', '#a9a8a4', 0.26, 1, 0.03); rd = pla('lgr', '#a81f16', 0.4); bk = pla('lgk', '#c4a21c', 0.35); ov = lambda k, zs: loft([(z, 0, 0.0245 * k, 0.0125 * k) for z in zs], None, 24, 2.4, axis='z')
    def body(k, zs, lk, caps=True): o = loft([(z, 0, 0.0245 * k_, 0.0125 * k_) for z, k_ in zs], lk, 26, 2.4, caps); apply(o, Matrix(((1, 0, 0, 0), (0, 0, 1, 0), (0, 1, 0, 0), (0, 0, 0, 1)))); bmn = bmesh.new(); bmn.from_mesh(o.data); bmesh.ops.recalc_face_normals(bmn, faces=bmn.faces); bmn.to_mesh(o.data); bmn.free(); return o
    p.clear('body', body(1, [(0.0, 0.94), (0.0010, 1.0), (H, 1.0)], cm('it_lighter'))); p.clear('liquid', body(1, [(0.0024, 0.84), (0.0034, 0.88), (H * 0.62, 0.88)], cm('it_petrol')), at=(0, 0, 0.0024)); cap = body(1, [(H - 0.0008, 0.99), (H + 0.0062, 0.985), (H + 0.0080, 0.94)], bk); base = body(1, [(-0.0002, 0.90), (0.0014, 0.95)], bk); tb1 = tube([(0.003, 0, 0.004), (0.003, 0, H)], 0.0011, look_of('lgt', color='#d8d6cc', rough=0.5), 6); z = H + 0.0080
    hood = [bx((0.0130, 0.0004, 0.0135), (-0.0040, s * 0.0050, z + 0.0058), al, b=0) for s in (1, -1)] + [bx((0.0004, 0.0100, 0.0135), (-0.0105, 0, z + 0.0058), al, b=0), bx((0.0065, 0.0100, 0.0004), (-0.0072, 0, z + 0.0126), al, b=0)]; wh = [lathe([(0.0014, -0.0040), (0.0040, -0.0040), (0.0043, -0.0034), (0.0043, 0.0034), (0.0040, 0.0040), (0.0014, 0.0040)], look=met('lgw', '#4a4a4a', 0.5, 0.8, 0.0), n=22)]; [apply(q, T(0.0016, 0, z + 0.0060) @ R(90, 0, 0)) for q in wh]; teeth = [apply(bx((0.0006, 0.0074, 0.0008), (0, 0, 0), met('lgw2', '#7a7a78', 0.4, 1, 0), b=0), T(0.0016, 0, z + 0.0060) @ R(0, k * 24, 0) @ T(0.0043, 0, 0)) for k in range(15)]; btn = plate([(0.0050, z), (0.0118, z), (0.0118, z + 0.0026), (0.0060, z + 0.0050)], 0.0086, rd, b=0.0006, seg=1); nz_ = cy(0.0012, 0.006, (-0.0062, 0, z + 0.003), 'brass', n=8, b=0)
    p.add(cap, base, tb1, *hood, *wh, *teeth, btn, nz_); p.ship(256, hold='small', ao=0.006, icon=dict(az=-26, el=14, roll=-20))


CLEAR['it_lighter'] = dict(color=[0.05, 0.28, 0.42], rough=0.08, alpha='blend', opacity=0.55, two_sided=True, shader='items/glass.gdshader', params=dict(tint=[0.04, 0.26, 0.40], body=0.45, rim=0.92, rough=0.08))


def gascan(id, empty):
    p = Item(id, 4); rd = look('gcr', color='#a01d13' if not empty else '#93291c', rough=0.42, dirt=D_(0.6, 0.012, 0.4 if not empty else 0.6, '#4a3a28'), wear=dict(color='#c4685a', rough=0.65, r=0.0025, k=0.35), mottle=0.10 if not empty else 0.25); yl = look('gcy', color='#c9a11c', rough=0.42, dirt=D_(0.6, 0.006, 0.35, '#4a3a28')); bk = look('gck', color='#1a1a1a', rough=0.5, dirt=D_(0.5, 0.005, 0.35, '#5a4a38')); W, D, H = 0.240, 0.145, 0.220
    o = pillow((W, D, H), (0, 0, 0), rd, puff=0.10, crease=0.0, n=6, power=7.0) if False else None; secs = [(0.0, 0.91), (0.006, 0.965), (0.018, 1.0), (0.165, 0.995), (0.190, 0.965), (0.208, 0.88), (0.216, 0.74)]
    body = loft([(z, 0, W * k, D * k) for z, k in secs], rd, 40, 6.0); M = Matrix(((1, 0, 0, 0), (0, 0, 1, 0), (0, 1, 0, 0), (0, 0, 0, 1))); apply(body, M); bmn = bmesh.new(); bmn.from_mesh(body.data); bmesh.ops.recalc_face_normals(bmn, faces=bmn.faces); bmn.to_mesh(body.data); bmn.free()
    for v in body.data.vertices:                                                   # pressed ribs along the sides
        if abs(v.co.y) > D * 0.44 and 0.03 < v.co.z < 0.17 and False: pass
    han = tube(bend([(-0.082, 0, 0.206), (-0.086, 0, 0.262), (0.030, 0, 0.262), (0.034, 0, 0.206)], 0.022, 4), [0.0125] * 12, rd, 12); ring = [lathe([(0.0275, 0.205), (0.0275, 0.226), (0.0265, 0.228), (0.0215, 0.228), (0.0215, 0.215), (0, 0.213)], (0.078, 0, 0), rd, n=22)]; ribs = [bx((0.200 - 0.0 * i, 0.0035, 0.006), (0, s * (D / 2 - 0.0002), 0.026 + i * 0.0), rd, b=0.0015) for s in (1, -1) for i in range(1)] + [bx((0.200, 0.0035, 0.006), (0, s * (D / 2 - 0.0006), 0.178), rd, b=0.0015) for s in (1, -1)]
    lab = sheet(lambda u, v: ((u - .5) * 0.176, -D / 2 - 0.0007 + 0.0010 * abs(2 * u - 1) ** 6, 0.040 + v * 0.126), 8, 6, printed('gl', LB.gascan(), under=('#8a1a10', 0.5, 0), rough=0.4, dirt=D_(0.5, 0.006, 0.4, '#4a3a28')), (1, 1)); uv = lab.data.uv_layers['src'].data
    for l, q in zip(lab.data.loops, uv): i, j = divmod(l.vertex_index, 7); q.uv = (i / 8, j / 6)
    lab['aspect'] = 0.176 / 0.126 * 1.0; isl(lab, 1.6); col = [lathe([(0.0225, 0.226), (0.0305, 0.226), (0.0318, 0.229), (0.0318, 0.243), (0.0300, 0.246), (0.0150, 0.247)], (0, 0, 0), bk, n=24), [apply(bx((0.0018, 0.0016, 0.014), (0, 0, 0), bk, b=0), T(0, 0, 0.236) @ R(0, 0, k * 20) @ T(0.0320, 0, 0)) for k in range(18)]]; sp = [tube(curve([(0, 0, 0.244), (0, 0, 0.272), (0.022, 0, 0.306), (0.062, 0, 0.336)], 5), [0.0155 - 0.0065 * i / 15 for i in range(16)], yl, 14), apply(lathe([(0.0098, 0), (0.0105, 0.003), (0.0105, 0.020), (0.0085, 0.022), (0, 0.022)], look=bk, n=14), T(0.058, 0, 0.333) @ R(0, 53, 0))]
    vent = lathe([(0.009, 0.212), (0.009, 0.224), (0.0075, 0.226), (0, 0.226)], (-0.100, 0, -0.012), bk, n=12)
    if not empty: [apply(q, T(0.078, 0, 0)) for q in flat([col, sp])]; p.add(body, han, ring, ribs, lab, vent); p.part('lid', *flat([col, sp]), at=(0.078, 0, 0.226)); p.ship(512, hold='jug', ao=0.04, icon=dict(az=-20, el=16)); return
    o = flat([body, han, ring, ribs, lab, vent]); dark = lathe([(0.0212, 0.2135), (0, 0.2132)], (0.078, 0, 0), look_of('gcd', color='#120a08', rough=0.6), n=16); o.append(dark); [apply(q, R(-90, 0, 0) @ R(0, 0, 0)) for q in o]; [apply(q, R(0, 0, 14)) for q in o]; c2 = flat([col, sp]); [apply(q, R(0, 90, 0)) for q in c2]; lo, hi = bounds(*c2); [apply(q, T(0.02, -0.055, 0) @ R(0, 0, 200) @ T(-(lo.x + hi.x) / 2, -(lo.y + hi.y) / 2, -lo.z)) for q in c2]; lo, hi = bounds(*o); [apply(q, T(0, 0.10 - lo.y, -lo.z)) for q in o]; lo, hi = bounds(*c2); [apply(q, T(0.0, 0.080 - hi.y, 0)) for q in c2]
    p.add(*o); p.part('lid', *c2, at=(0, 0.0, 0)); p.ship(512, hold='jug', ao=0.04, icon=dict(az=-22, el=40))


@item
def gas_can(): gascan('gas_can', False)
@item
def gas_can_empty(): gascan('gas_can_empty', True)


@item
def repair_kit():
    p = Item('repair_kit', 5); rd = look('rkr', color='#9a2216', rough=0.42, dirt=D_(0.6, 0.008, 0.4, '#3a2a1c'), wear=dict(color='#8a8880', rough=0.45, metal=0.8, r=0.0018, k=0.45), rust=dict(k=0.10, scale=12)); st = met('rks', '#a5a39d', 0.32, 1, 0.08); W, D, H = 0.310, 0.110, 0.170; o = [bx((W, D, H * 0.62), (0, 0, H * 0.31), rd, b=0.006, seg=2), bx((W + 0.004, D + 0.004, H * 0.375), (0, 0, H * 0.8125), rd, b=0.008, seg=2), bx((W + 0.0045, D + 0.0045, 0.005), (0, 0, H * 0.632), rd, b=0.0012)]
    for x in (-0.095, 0.095): o += [bx((0.026, 0.004, 0.040), (x, -D / 2 - 0.0030, H * 0.62), st, b=0.0012), bx((0.020, 0.006, 0.010), (x, -D / 2 - 0.0060, H * 0.52), st, b=0.0015), cy(0.0020, 0.028, (x, -D / 2 - 0.0055, H * 0.73), st, (0, 90, 0), n=8, b=0)]
    o += [tube(bend([(-0.062, 0, H), (-0.062, 0, H + 0.036), (0.062, 0, H + 0.036), (0.062, 0, H)], 0.014, 4), 0.0045, st, 8), cy(0.0095, 0.088, (0, 0, H + 0.036), look_of('rkg', color='#1a1a1a', rough=0.75, dirt=D_(0.5, 0.004, 0.4, '#5a4a38')), (0, 90, 0), n=14, b=0.002)] + [bx((0.022, 0.030, 0.004), (x, 0, H + 0.001), st, b=0.001) for x in (-0.062, 0.062)]
    lab = sheet(lambda u, v: ((u - .5) * 0.150, -D / 2 - 0.0008, 0.018 + v * 0.077), 3, 3, printed('rl', LB.repairk(), under=('#8a1a10', 0.5, 0), rough=0.4, dirt=D_(0.5, 0.006, 0.4, '#3a2a1c')), (1, 1)); uv = lab.data.uv_layers['src'].data
    for l, q in zip(lab.data.loops, uv): i, j = divmod(l.vertex_index, 4); q.uv = (i / 3, j / 3)
    lab['aspect'] = 0.150 / 0.077; isl(lab, 2.0); w = scan_in('combination_wrench', (0.19, None, None), target=700); lo, hi = bounds(w); d = hi - lo
    if d.y > d.x: apply(w, R(0, 0, 90))
    apply(w, S(0.19 / max(d))); apply(w, T(0.02, -0.095, 0.0) @ R(0, 0, 8)); apply(w, T(0, 0, -bounds(w)[0].z)); tr = duct(0.028, 0.0195, 0.019, 'el', '#161616'); put(tr, -0.105, -0.098, 0, 20); p.add(*o, lab, w, tr); p.ship(512, hold='two', ao=0.03, icon=dict(az=-24, el=22))


def duct(R0, R1, w, name='dt', color='#8f9291', metal=0.35):
    """a roll of tape lying flat"""
    tp = mk(name + 'side', lambda g: (lambda s: dict(col=g.mix(g.ramp(nz(g, 1.0, 3, 0.6, comb(g, g.m('SQRT', g.m('ADD', g.m('MULTIPLY', s[0], s[0]), g.m('MULTIPLY', s[1], s[1]))), 0.0, 0.0), (1600, 1, 1)), 0.4, 0.6), [c * 0.55 for c in lin(color)], lin(color)), rough=0.55, metal=metal * 0.6))(sep(g, g.coord())), dirt=D_(0.6, 0.004, 0.4, '#5a4a36')); fc = look(name + 'f', color=color, rough=0.36, metal=metal, dirt=D_(0.5, 0.004, 0.35, '#5a4a36'), mottle=0.15); cd = look(name + 'c', color='#a88c62', rough=0.95, dirt=D_(0.6, 0.004, 0.4))
    n = 40; end = sheet(lambda u, v: (lambda a, r: (r * math.cos(a), r * math.sin(a), v * w))(-1.9 - u * 0.35, R0 + 0.0002 + 0.006 * max(0, u - 0.25) ** 1.6), 10, 2, fc, (0.012, w)); return [lathe([(R1, 0.0), (R0 - 0.0006, 0.0), (R0, 0.0005)], look=tp, n=n), lathe([(R0, 0.0005), (R0, w - 0.0005)], look=fc, n=n), lathe([(R0, w - 0.0005), (R0 - 0.0006, w), (R1, w)], look=tp, n=n), lathe([(R1 + 0.0001, w), (R1 - 0.0004, w + 0.0002), (R1 - 0.0016, w + 0.0002), (R1 - 0.0016, -0.0), (R1, 0.0)], look=cd, n=n), end]


@item
def water_filter():
    p = Item('water_filter', 6); bl = pla('wfb', '#1d5672', 0.4, '#5a8a9c', 0.5); wh = pla('wfw', '#cfcfc6', 0.42, None, 0.5); hs = look_of('hose', color='#3a7f9c', rough=0.3, dirt=D_(0.5, 0.003, 0.35, '#5a4a36')); r = 0.0340; o = [band([(r, 0.030), (r, 0.120)], printed('wf', LB.filterl(), under=('#c8c8c0', 0.5, 0), rough=0.4, dirt=D_(0.45, 0.003, 0.4, '#5a4a30')), n=34, k=1.4), lathe([(0, 0.0), (0.026, 0.0), (0.030, 0.002), (r + 0.0034, 0.006), (r + 0.0034, 0.028), (r + 0.0012, 0.031), (r - 0.001, 0.031)], look=bl, n=34), lathe([(r - 0.001, 0.119), (r + 0.0012, 0.119), (r + 0.0034, 0.122), (r + 0.0034, 0.143), (0.030, 0.149), (0.016, 0.154), (0.0100, 0.156), (0.0085, 0.158), (0.0085, 0.166), (0.0098, 0.168), (0.0070, 0.176), (0.0070, 0.1795), (0, 0.1795)], look=bl, n=34)]
    o += [apply(bx((0.0022, 0.0024, 0.019), (0, 0, 0), bl, b=0), T(0, 0, z) @ R(0, 0, k * 20) @ T(r + 0.0038, 0, 0)) for k in range(18) for z in (0.017, 0.1325)]; o += [lt([(0.0085, 0), (0.0085, 0.010), (0.0070, 0.012), (0.0070, 0.018), (0.0082, 0.020), (0.0055, 0.028), (0, 0.028)], (r + 0.001, 0, 0.0165), wh, (0, 90, 0), 14)]; H = curve([(r + 0.020, 0, 0.0165), (r + 0.046, -0.004, 0.0160), (r + 0.062, -0.030, 0.008), (r + 0.034, -0.058, 0.0052), (-0.010, -0.066, 0.0052), (-0.055, -0.050, 0.0052), (-0.070, -0.012, 0.0052)], 6); o.append(tube(H, 0.0052, hs, 10)); fl = lt([(0.0052, 0), (0.0095, 0.003), (0.0095, 0.028), (0.0060, 0.032), (0, 0.032)], tuple(Vector(H[-1]) + Vector((0, 0, 0.0043))), wh, (-90, 0, 12), 14); o.append(fl); p.add(*o); p.ship(512, hold='jug', ao=0.015, icon=dict(az=-14, el=22))


if __name__ == '__main__': go()
