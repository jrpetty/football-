"""Made things: sheet, plate, bar and beam, fixings, coils, boards, motors, cans of fluid, bags of the trades."""
from contents import *
from cloths import weave, roll, twine_round
import labels3 as LB
import tools
from tools import met, pla, lay, put, duct
import foods, raw
from raw import tagart, mound

REG.clear()
MILL = lambda n='mill', rust=0.18: mk(n, lambda g: (lambda q, f: dict(col=g.mix(f, ramp3(g, q, ((0.34, '#26282b'), (0.5, '#3d4145'), (0.66, '#5e6266'))), ramp3(g, nz(g, 60, 5), ((0.35, '#4a2412'), (0.65, '#8a4c26')))), rough=g.lerp(f, g.m('ADD', 0.30, g.m('MULTIPLY', q, 0.35)), 0.92), metal=g.lerp(f, 0.85, 0.1), h=g.m('ADD', nz(g, 70, 5), g.m('MULTIPLY', f, 0.4))))(nz(g, 22, 6, 0.65), g.ramp(nz(g, 11, 7, 0.68), 0.66 - rust * 0.5, 0.72 - rust * 0.5)), bump=0.0006, dirt=dict(color='#1c1610', k=0.4, dist=0.006, haze=0.2), wear=dict(color='#a5a7a8', rough=0.28, metal=1, r=0.0020, k=0.5))
BRUSH = lambda n, a, b, c, rough=0.30, axis=0: mk(n, lambda g: (lambda s: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', s, 0.55), g.m('MULTIPLY', nz(g, 8, 4), 0.45)), ((0.36, a), (0.5, b), (0.64, c))), rough=g.m('ADD', rough, g.m('MULTIPLY', g.m('SUBTRACT', s, 0.5), 0.4)), metal=1.0, h=s))(nz(g, 1.0, 4, 0.6, stretch=((14, 900, 900) if axis == 0 else (900, 14, 900)))), bump=0.00025, dirt=dict(color='#3a352c', k=0.35, dist=0.004, haze=0.35), wear=dict(color=c, rough=0.2, metal=1, r=0.001, k=0.4))


def warped(o, fn, cuts=8):
    """cut a plate into strips both ways and bend it"""
    lo, hi = bounds(o); bm = bmesh.new(); bm.from_mesh(o.data)
    for ax in (0, 1):
        for t in np.linspace(lo[ax], hi[ax], cuts + 2)[1:-1]: co = [0, 0, 0]; no = [0, 0, 0]; co[ax] = t; no[ax] = 1; bmesh.ops.bisect_plane(bm, geom=bm.verts[:] + bm.edges[:] + bm.faces[:], plane_co=co, plane_no=no)
    bm.to_mesh(o.data); bm.free(); return deform(o, fn)


@item
def iron_plate():
    p = Item('iron_plate', 5); out = []
    for i, (x, y, rz) in enumerate(((0.004, 0.003, 3), (-0.004, -0.002, -4))): o = bx((0.200, 0.140, 0.0085), (0, 0, 0), MILL('mill' + str(i), 0.20 - 0.08 * i), b=0.0012); warped(o, lambda v, i=i: Vector((v.x, v.y, v.z + 0.0010 * N3(v.x * 14, v.y * 14, i * 5))), 5); out.append(apply(o, T(x, y, 0.0048 + 0.0095 * i) @ R(0, 0, rz)))
    p.add(out); p.add(chalk('HC 8', (0.050, -0.040, 0.0190), 0.06, 0.03, -4)); p.ship(512, hold='flat', ao=0.02, icon=dict(az=-28, el=40))


def chalk(t, at, w, h, rz, c='#d8d6cc'):
    """a hand-written mark in paint stick; its picture has holes, so it is kept a hair above and cut out by alpha of its own look"""
    q = os.path.join(ART, 'ch_' + re_(t) + '.png'); a = LB.Art(400, int(400 * h / w), '#3d4145'); a.text(200, a.h / 2, t, 'marker', a.h * .7, c, w=360, rot=2); LB.finish(a.done(), '', scuff=0.7, stain=0.3, fade=0, path=q); o = sheet(lambda u, v: ((u - .5) * w, (v - .5) * h, 0), 1, 1, printed('chalk' + re_(t), q, rough=0.6), (1, 1)); uv = o.data.uv_layers['src'].data
    for l, k in zip(o.data.loops, uv): i, j = divmod(l.vertex_index, 2); k.uv = (i, j)
    o['aspect'] = w / h; isl(o, 1.0); return apply(o, T(*at) @ R(0, 0, rz))
def re_(t): return ''.join(ch if ch.isalnum() else '_' for ch in t)


@item
def aluminium_sheet():
    p = Item('aluminium_sheet', 4); m = BRUSH('albr', '#a4a7a9', '#c4c6c7', '#e0e1e1'); out = []
    for i, (x, y, rz) in enumerate(((0, 0, 0), (0.005, -0.004, 2.5), (-0.004, 0.003, -3))): o = box((0.300, 0.200, 0.0014), (0, 0, 0), m, b=0); warped(o, lambda v, i=i: Vector((v.x, v.y, v.z + (0.022 * max(0, v.x / 0.15 - 0.35) ** 2 * (0.5 + 0.5 * max(0, -v.y / 0.1)) if i == 2 else 0) + 0.0012 * N3(v.x * 9, v.y * 9, i))), 10 if i == 2 else 3); out.append(apply(o, T(x, y, 0.0020 + 0.0036 * i) @ R(0, 0, rz)))
    p.add(out); p.ship(512, hold='flat', ao=0.02, define=dict(two_sided=True), icon=dict(az=-28, el=38))


@item
def sheet_metal():
    p = Item('sheet_metal', 3); g1 = look('shg', scan='rusty_metal_sheet', size=0.9, rough=0.62, metal=0.55, sat=0.8, val=1.15, dirt=dict(color='#2a1c10', k=0.4, dist=0.008, haze=0.25), wear=dict(color='#8c8a86', rough=0.4, metal=1, r=0.002, k=0.35)); g2 = met('shz', '#8b8e8e', 0.45, 0.85, 0.30, 0.6, '#b4b6b6', 0.4, 0.002, scale=9); out = []
    def rib(o, k, s): return warped(o, lambda v: Vector((v.x, v.y, v.z + k * (0.0085 * math.exp(-((abs(((v.x + 0.21) % 0.14) - 0.07)) / 0.010) ** 4)) + 0.0045 * N3(v.x * 7, v.y * 7, s) + (0.030 * max(0, v.x / 0.2 - 0.55) ** 2 * max(0, 0.4 - v.y / 0.13) * 2 if s == 2 else 0))), 27)
    for i, (m, x, y, rz) in enumerate(((g2, 0.006, 0.004, 4), (g1, -0.004, -0.004, -3))): o = box((0.400, 0.260, 0.0012), (0, 0, 0), m, b=0); rib(o, 1.0, i + 1); out.append(apply(o, T(x, y, 0.006 + 0.0080 * i) @ R(0, 0, rz)))
    z = bounds(*out)[0].z; [apply(o, T(0, 0, -z)) for o in out]; los = []
    for o in out: l = copy(o); thin(l, 850); p.sculpt(o, 0, low=l)
    p.ship(512, hold='flat', ao=0.03, cage=0.003, define=dict(two_sided=True), icon=dict(az=-26, el=42))


def rivet(r, at, lk): return lathe([(r, 0), (r * 0.94, r * 0.38), (r * 0.62, r * 0.68), (0, r * 0.80)], at, lk, n=10)


@item
def reinforced_plate():
    p = Item('reinforced_plate', 4); a, b = MILL('mra', 0.10), met('mrb', '#4d5155', 0.42, 0.9, 0.10, 0.6, '#a5a7a8', 0.5, 0.0018); o = [bx((0.230, 0.170, 0.0080), (0, 0, 0.0040), a, b=0.0012), bx((0.196, 0.136, 0.0080), (0, 0, 0.0120), b, b=0.0014)]; rv = met('riv', '#7a7c7e', 0.38, 1, 0.12, 0.6, '#c0c2c2', 0.5, 0.0012)
    for i in range(6):
        for y in (-0.055, 0.055): o.append(rivet(0.0065, (-0.085 + i * 0.034, y, 0.0160), rv))
    for y in (-0.018, 0.018): o += [rivet(0.0065, (x, y, 0.0160), rv) for x in (-0.085, 0.085)]
    for i in range(4): o += [rivet(0.0050, (s * 0.1065, -0.066 + i * 0.044, 0.0080), rv) for s in (1, -1)]
    p.add(o); p.ship(512, hold='flat', ao=0.02, icon=dict(az=-28, el=42))


@item
def iron_rod():
    p = Item('iron_rod', 5); m = MILL('mrod', 0.24); r = 0.0072; o = []; ys = ((-0.0150, r), (0, r), (0.0150, r), (-0.0075, r + 0.0130), (0.0078, r + 0.0130)); rn = random.Random(2)
    for i, (y, z) in enumerate(ys): L_ = 0.42 + rn.uniform(-.012, .012); o.append(cy(r, L_, (rn.uniform(-.008, .008), y, z), m, (0, 90, rn.uniform(-.7, .7)), n=12, b=0.0009))
    wr = met('tie', '#5a5a5a', 0.5, 0.9, 0.2); C = [(-0.0235, 0.006), (-0.0235, 0.012), (-0.015, 0.0285), (0.0155, 0.0285), (0.0235, 0.012), (0.0235, 0.006), (0.016, -0.0004), (-0.016, -0.0004)]
    for x in (-0.125, 0.130): o += [tube([(x + 0.0015 * k + 0.001 * math.sin(i), y, max(0.0005, z)) for i, (y, z) in enumerate(C)], 0.0009, wr, 4, closed=True) for k in (0, 1.4)] + [tube(curve([(x, -0.004, 0.0290), (x + 0.004, -0.009, 0.034), (x + 0.002, -0.015, 0.038)], 3), 0.0011, wr, 4)]
    p.add(o); p.ship(512, hold='long', ao=0.012, icon=dict(az=-24, el=40, roll=-24, short=(-0.10, 0.10, 0.45)))


@item
def steel_pipe():
    p = Item('steel_pipe', 5); g = met('spg', '#93979a', 0.38, 0.95, 0.06, 0.6, '#c4c6c6', 0.35, 0.0012, scale=10); i_ = met('spi', '#3a3c3e', 0.6, 0.8, 0.25, 0.8, None); r, L_ = 0.0260, 0.360; o = [apply(lathe([(r - 0.0036, -L_ / 2 + 0.0006), (r - 0.0006, -L_ / 2)] + [(r - (0.0009 if k % 2 else 0.0002), -L_ / 2 + 0.001 + 0.0017 * k) for k in range(12)] + [(r, -L_ / 2 + 0.024), (r, L_ / 2 - 0.024)] + [(r - (0.0009 if k % 2 else 0.0002), L_ / 2 - 0.0225 + 0.0017 * k) for k in range(12)] + [(r - 0.0006, L_ / 2), (r - 0.0036, L_ / 2 - 0.0006)], look=g, n=28), R(0, 90, 0)), apply(lathe([(r - 0.0036, L_ / 2 - 0.0006), (r - 0.0036, -L_ / 2 + 0.0006)], look=i_, n=28), R(0, 90, 0))]
    cp = apply(lathe([(r - 0.001, 0), (r + 0.0046, 0.0), (r + 0.0056, 0.002), (r + 0.0056, 0.040), (r + 0.0046, 0.042), (r - 0.001, 0.042)], look=met('spc', '#7a7e80', 0.45, 0.9, 0.12, 0.6), n=28), T(0.118, 0, 0) @ R(0, 90, 0)); o.append(cp); z = bounds(*o)[0].z; [apply(q, T(0, 0, -z)) for q in o]; st = sheet(lambda u, v: (lambda a: (-0.075 + (u - .5) * 0.110, -math.cos(a) * (r + 0.0003), math.sin(a) * (r + 0.0003) - z))((v - .5) * 1.1 + 0.4), 4, 6, printed('pst', tagart('pipe_l', 'SCH 40  2"', 'GRANITE PEAK TUBE  -  ASTM A53', '#e8e2ce', '#1f3a5a', 700, 180, 'archivo'), rough=0.6), (1, 1)); uv = st.data.uv_layers['src'].data
    for l, q in zip(st.data.loops, uv): i, j = divmod(l.vertex_index, 7); q.uv = (i / 4, j / 6)
    st['aspect'] = 700 / 180; isl(st, 1.2); p.add(o, st); p.ship(512, hold='long', ao=0.02, icon=dict(az=-30, el=30, roll=-20))


def extr(prof, L_, lk, b=0.0012): return apply(plate(prof, L_, lk, b=b, seg=1), R(0, 0, 90))


def ibeam(h, w, tw, tf, fil=0.004):
    P = [(w / 2, 0), (w / 2, tf), (tw / 2 + fil, tf), (tw / 2, tf + fil), (tw / 2, h - tf - fil), (tw / 2 + fil, h - tf), (w / 2, h - tf), (w / 2, h)]; return P + [(-x, z) for x, z in P[::-1]]


@item
def steel_beam():
    p = Item('steel_beam', 4); m = mk('prim', lambda g: (lambda n: dict(col=ramp3(g, n, ((0.34, '#4a1a10'), (0.5, '#74291a'), (0.66, '#8f3a26'))), rough=0.62, h=nz(g, 120, 4)))(nz(g, 16, 5)), bump=0.0004, dirt=dict(color='#2a2018', k=0.5, dist=0.010, haze=0.35), wear=dict(color='#7a7c7e', rough=0.4, metal=0.9, r=0.003, k=0.5, spots=0.10)); ct = BRUSH('cutb', '#6a6c6e', '#8c8e90', '#b0b2b2', 0.35, 1); L_ = 0.44; o = extr(ibeam(0.110, 0.086, 0.0070, 0.0095), L_, m); o.data.materials.append(ct)
    for q in o.data.polygons:
        if abs(q.normal.x) > 0.9: q.material_index = 1
    ho = [cy(0.0080, 0.0006, (x, s * 0.0036, 0.055), look_of('hol', color='#0c0a08', rough=1.0), (90, 0, 0), n=14, b=0) for x in (-0.185, -0.150, 0.185, 0.150) for s in (1, -1)]; st = sheet(lambda u, v: ((u - .5) * 0.150, -0.0040, 0.038 + v * 0.034), 1, 1, printed('bst', tagart('beam_l', 'S 4 x 7.7', 'HOLLIS STRUCTURAL', '#74291a', '#e8dcc0', 700, 160, 'stencil', '#e8dcc0'), rough=0.62), (1, 1)); uv = st.data.uv_layers['src'].data
    for l, q in zip(st.data.loops, uv): i, j = divmod(l.vertex_index, 2); q.uv = (i, j)
    st['aspect'] = 0.150 / 0.034; isl(st, 1.0); p.add(o, ho, st); p.ship(512, hold='two', ao=0.04, icon=dict(az=-34, el=26))


@item
def rail():
    p = Item('rail', 4); m = mk('railr', lambda g: (lambda s, n: dict(col=g.mix(g.m('MULTIPLY', g.ramp(s[2], 0.1395, 0.1405), g.ramp(g.m('ABSOLUTE', s[1]), 0.030, 0.026)), ramp3(g, n, ((0.34, '#2e1a10'), (0.5, '#5c3420'), (0.66, '#84502e'))), ramp3(g, nz(g, 1.0, 4, 0.6, stretch=(10, 500, 1)), ((0.35, '#8a8c8c'), (0.65, '#c0c2c0')))), rough=g.lerp(g.m('MULTIPLY', g.ramp(s[2], 0.1395, 0.1405), g.ramp(g.m('ABSOLUTE', s[1]), 0.030, 0.026)), 0.92, 0.20), metal=g.m('MULTIPLY', g.ramp(s[2], 0.1395, 0.1405), g.ramp(g.m('ABSOLUTE', s[1]), 0.030, 0.026)), h=nz(g, 90, 6, 0.65)))(sep(g, g.coord()), nz(g, 28, 6, 0.66)), bump=0.0010, dirt=dict(color='#1c120a', k=0.5, dist=0.012, haze=0.2)); L_ = 0.46; P = [(0.062, 0), (0.063, 0.008), (0.030, 0.016), (0.0110, 0.026), (0.0075, 0.045), (0.0075, 0.092), (0.012, 0.102), (0.030, 0.110), (0.0325, 0.114), (0.0325, 0.132), (0.027, 0.1395), (0.012, 0.1420)]; o = extr(P + [(-x, z) for x, z in P[::-1]], L_, m, 0.0010); ho = [cy(0.0115, 0.0008, (x, s * 0.0078, 0.068), look_of('hol', color='#0c0a08', rough=1.0), (90, 0, 0), n=14, b=0) for x in (-0.195, -0.120, 0.195, 0.120) for s in (1, -1)]
    sl = look('slee', scan='rough_wood', size=0.6, tint='#6a5a4a', val=0.75, rough=0.95, dirt=dict(color='#120e0a', k=0.7, dist=0.015, haze=0.5)); tie = bx((0.115, 0.300, 0.060), (0, 0, -0.036), sl, b=0.004, grain=1); pl = bx((0.110, 0.190, 0.007), (0, 0, -0.0030), met('tiep', '#4a3224', 0.8, 0.5, 0.6, 0.7, None), b=0.0015); sp = [bx((0.016, 0.026, 0.012), (x, s * 0.068, 0.010), met('spik', '#4a3224', 0.8, 0.5, 0.6, 0.7, '#7a6a5a'), b=0.003) for x, s in ((0.03, 1), (-0.03, -1), (0.03, -1), (-0.03, 1))]; allo = [o, *ho, tie, pl, *sp]; [apply(q, T(0, 0, 0.066)) for q in allo]; p.add(allo); p.ship(512, hold='two', ao=0.04, icon=dict(az=-32, el=28))


def weld(path, r, lk): return tube([Vector(q) + Vector((0, 0, 0)) for q in path], r, lk, 6)


@item
def modular_frame():
    p = Item('modular_frame', 4); m = met('mfr', '#5d6266', 0.42, 0.9, 0.10, 0.6, '#b0b2b2', 0.45, 0.0020, scale=9); w = met('wld', '#8a7a6a', 0.35, 1, 0.05, 0.6, None); A, B, t = 0.300, 0.220, 0.032; o = []; H = 0.200
    for z in (t / 2, H - t / 2):
        for y in (-B / 2 + t / 2, B / 2 - t / 2): o.append(bx((A, t, t), (0, y, z), m, b=0.003))
        for x in (-A / 2 + t / 2, A / 2 - t / 2): o.append(bx((t, B - 2 * t, t), (x, 0, z), m, b=0.003))
    for x in (-A / 2 + t / 2, A / 2 - t / 2):
        for y in (-B / 2 + t / 2, B / 2 - t / 2): o.append(bx((t, t, H - 2 * t), (x, y, H / 2), m, b=0.003))
    for x in (-A / 2 + t, A / 2 - t):
        for y in (-B / 2 + t, B / 2 - t):
            for z in (t, H - t): sy = -1 if y < 0 else 1; sx = -1 if x < 0 else 1; o.append(tube([(x + 0.0 * sx, y + sy * t * q, z) for q in (0, .25, .5, .75, 1)], [0.0034, 0.0042, 0.0034, 0.0042, 0.0034], w, 5)); o.append(tube([(x + sx * t * q, y, z) for q in (0, .25, .5, .75, 1)], [0.0034, 0.0042, 0.0034, 0.0042, 0.0034], w, 5))
    for s in (1, -1): o.append(apply(bx((0.300, 0.008, 0.020), (0, 0, 0), m, b=0.0015), T(0, s * (B / 2 - 0.006), H / 2) @ R(0, 32 * s, 0) @ S(0.86, 1, 1)))
    o += [apply(cy(0.0065, 0.0006, (0, 0, 0), look_of('hol', color='#0c0a08', rough=1.0), n=12, b=0), T(x, y, H + 0.0002)) for x in (-0.09, 0, 0.09) for y in (-B / 2 + t / 2, B / 2 - t / 2)]; p.add(o); p.ship(512, hold='two', ao=0.05, icon=dict(az=-32, el=26))


@item
def heavy_frame():
    p = Item('heavy_frame', 3); m = mk('girp', lambda g: (lambda n: dict(col=ramp3(g, n, ((0.34, '#8a5a10'), (0.5, '#b87e18'), (0.66, '#cf9a30'))), rough=0.52, h=nz(g, 90, 4)))(nz(g, 9, 5)), bump=0.0005, dirt=dict(color='#2a2018', k=0.65, dist=0.014, haze=0.40), wear=dict(color='#5a4a40', rough=0.6, metal=0.5, r=0.004, k=0.55, spots=0.18)); rv = met('grv', '#8a6a2c', 0.5, 0.5, 0.15, 0.6, '#a8a49a', 0.5, 0.002); L_, H, W = 0.62, 0.200, 0.130; o = []
    for z in (0.006, H - 0.006): o.append(bx((L_, W, 0.012), (0, 0, z), m, b=0.002))
    o.append(bx((L_, 0.010, H - 0.024), (0, 0, H / 2), m, b=0))
    for s in (1, -1):
        for z, q in ((0.012 + 0.020, 1), (H - 0.012 - 0.020, -1)): o += [bx((L_, 0.007, 0.040), (0, s * 0.0085, z), m, b=0.0012), bx((L_, 0.040, 0.007), (0, s * 0.025, z - q * 0.0165), m, b=0.0012)]
        for x in (-0.27, -0.09, 0.09, 0.27): o.append(bx((0.012, W / 2 - 0.010, H - 0.024), (x, s * (W / 4 + 0.001), H / 2), m, b=0.0015)); 
        for i in range(12): x = -0.286 + i * 0.052; o += [apply(rivet(0.0085, (0, 0, 0), rv), T(x, s * 0.0120, z) @ R(-90 * s if s > 0 else 90, 0, 0)) for z in (0.034, H - 0.034)]
    for i in range(10): o += [rivet(0.0085, (-0.279 + i * 0.062, y, H), rv) for y in (-0.045, 0.045)]
    p.add(o); p.ship(512, hold='two', ao=0.06, icon=dict(az=-32, el=26), budget=4800)


# ------------------------------------------------------------------ fixings
def hexbolt(L_, r, lk, thr=0.55):
    pr = [(0, 0.0), (r * 1.62, 0.0), (r * 1.62, r * 1.25), (r, r * 1.25), (r, r * 1.25 + L_ * (1 - thr))]; n = 9; z0 = r * 1.25 + L_ * (1 - thr); z1 = r * 1.25 + L_; pr += [(r * (1.0 if k % 2 == 0 else 0.84), z0 + (z1 - z0) * k / (2 * n)) for k in range(1, 2 * n + 1)] + [(r * 0.72, z1 + r * 0.2), (0, z1 + r * 0.2)]; o = lathe(pr, look=lk, n=12)
    for v in o.data.vertices:                                                      # the round head pressed to a hexagon
        q = v.co.xy.length
        if q > r * 1.3: a = math.atan2(v.co.y, v.co.x); k = math.cos(math.pi / 6) / math.cos((a % (math.pi / 3)) - math.pi / 6); v.co.x *= k * 1.08; v.co.y *= k * 1.08
    return smooth(o, 32)
def hexnut(r, lk):
    o = lathe([(r * 0.9, 0.0002), (r * 1.62, 0.0), (r * 1.66, r * 0.15), (r * 1.66, r * 1.35), (r * 1.62, r * 1.5), (r * 0.9, r * 1.48), (r * 0.82, r * 1.2), (r * 0.82, r * 0.3), (r * 0.9, 0.0002)], look=lk, n=12)
    for v in o.data.vertices:
        q = v.co.xy.length
        if q > r * 1.3: a = math.atan2(v.co.y, v.co.x); k = math.cos(math.pi / 6) / math.cos((a % (math.pi / 3)) - math.pi / 6); v.co.x *= k * 1.08; v.co.y *= k * 1.08
    return smooth(o, 32)


@item
def screws():
    p = Item('screws', 7); z_ = met('zinc', '#a8a698', 0.32, 1, 0.05, 0.55, '#d8d6cc', 0.35, 0.0006); y_ = met('zincy', '#b09a58', 0.34, 1, 0.04, 0.55, '#d8c88a', 0.35, 0.0006); r = random.Random(6); obs = []; A = []
    for i in range(16):
        lk = z_ if i % 3 else y_; o = hexbolt(r.choice((0.030, 0.034)), 0.0042, lk) if i % 2 == 0 else hexnut(0.0044, lk); lo, hi = bounds(o); apply(o, T(r.gauss(0, 0.014), r.gauss(0, 0.012), 0.02 + 0.016 * i) @ R(r.random() * 360, r.random() * 360, 0)); obs.append(o)
    settle(obs, frames=110, cone=(0.042, 0.4)); z = bounds(*obs)[0].z; [apply(o, T(0, 0, -z)) for o in obs]; p.add(obs); f = LB.boltbag(); lb = sheet(lambda u, v: ((u - .5) * 0.084, (v - .5) * 0.048, 0.0008 + 0.0012 * abs(N3(u * 3, v * 3, 2))), 6, 4, printed('bb', f, under=('#d8d2c2', 0.9, 0), rough=0.4, crinkle=0.3, dirt=D_(0.4, 0.003, 0.4)), (1, 1)); uv = lb.data.uv_layers['src'].data
    for l, q in zip(lb.data.loops, uv): i, j = divmod(l.vertex_index, 5); q.uv = (i / 6, j / 4)
    lb['aspect'] = 0.084 / 0.048; isl(lb, 1.5); apply(lb, T(-0.004, 0.040, 0) @ R(0, 0, 9)); p.add(lb); p.ship(512, hold='small', ao=0.008, icon=dict(az=-18, el=44), define=dict(two_sided=True), budget=6000)


@item
def nails():
    p = Item('nails', 6); lk = printed('nb', LB.nailbox(), under=('#8a7350', 0.95, 0), rough=0.85, fibre=0.5, crinkle=0.6, dirt=D_(0.5, 0.004, 0.45, '#3a2a18'), wear=dict(color='#cdb588', rough=0.95, r=0.0010, k=0.45)); inn = look('nbi', color='#9a8058', rough=0.95, dirt=D_(0.7, 0.008, 0.4)); W, H = 1024, 620; U = lambda x0, y0, x1, y1: (x0 / W, 1 - y1 / H, x1 / W, 1 - y0 / H); w, d, h = 0.092, 0.056, 0.064; out = []
    def wall(P, uvr, tear, sd, k=1.3):
        a, b, c = [Vector(q) for q in P]                                              # corner, along, up
        def f(u, v): t = v * (1 - tear * (0.35 + 0.65 * abs(N3(u * 5, sd))) * 1.0); q = a + (b - a) * u + (c - a) * t; n = (b - a).cross(c - a).normalized(); return q + n * (0.0016 * N3(u * 3, v * 3, sd) + 0.010 * max(0, v - 0.75) * (1 + N3(u * 4, sd + 2)) * 1.4)
        o = sheet(f, 12, 6, lk, (1, 1)); uv = o.data.uv_layers['src'].data
        for l, q in zip(o.data.loops, uv): i, j = divmod(l.vertex_index, 7); q.uv = (uvr[0] + (uvr[2] - uvr[0]) * i / 12, uvr[1] + (uvr[3] - uvr[1]) * j / 6)
        o['aspect'] = W / H; isl(o, k); i_ = sheet(lambda u, v: Vector(f(1 - u, v)) - (b - a).cross(c - a).normalized() * 0.0009, 12, 6, inn, (w, h)); i_['boost'] = 0.6; return [o, i_]
    fr, sd_, pl = U(4, 4, 556, 396), U(570, 4, 896, 396), U(4, 414, 556, 616); x, y = w / 2, d / 2
    out += wall(((-x, -y, 0), (x, -y, 0), (-x, -y, h)), fr, 0.30, 1) + wall(((x, y, 0), (-x, y, 0), (x, y, h)), pl, 0.0, 2, 0.7) + wall(((x, -y, 0), (x, y, 0), (x, -y, h)), sd_, 0.12, 3) + wall(((-x, y, 0), (-x, -y, 0), (-x, y, h)), sd_, 0.15, 4); out.append(bx((w, d, 0.001), (0, 0, 0.0006), inn, b=0)); fl = sheet(lambda u, v: ((u - .5) * w * 0.98, y + v * 0.034, h - 0.001 - 0.020 * v * v + 0.004 * math.sin(u * 5)), 6, 5, inn, (w, 0.03)); out.append(fl); M = T(-0.006, 0.030, 0) @ R(0, 0, 8); [apply(o, M) for o in out]
    nl = met('nail', '#9a9a96', 0.32, 1, 0.08, 0.5, '#c8c8c2', 0.3, 0.0005); r = random.Random(5)
    def nail(L_=0.070, n=6): return lathe([(0, 0.0), (0.0038, 0.0002), (0.0038, 0.0012), (0.0017, 0.0020), (0.0017, L_ - 0.006), (0, L_)], look=nl, n=n)
    for i in range(15): o = nail(); apply(o, M @ T((i % 5 - 2) * 0.0155 + r.uniform(-.004, .004), (i // 5 - 1) * 0.014 + r.uniform(-.003, .003), 0.066 + r.uniform(-0.012, 0.008)) @ R(r.uniform(-17, 17), r.uniform(-17, 17), 0) @ R(180, 0, 0)); out.append(o)
    for i in range(12): o = nail(); apply(o, R(0, 0, r.uniform(-55, 55) + (180 if i % 3 else 0)) @ R(0, 90 - 1.2, 0)); lo, hi = bounds(o); apply(o, T(r.gauss(0.010, 0.030) - (lo.x + hi.x) / 2, -0.024 - 0.030 * r.random() - (lo.y + hi.y) / 2, -lo.z + (0.0036 if i % 4 == 0 else 0))); out.append(o)
    p.add(out); p.ship(512, hold='box', ao=0.012, define=dict(two_sided=True), icon=dict(az=-20, el=36))


@item
def scrap_metal():
    p = Item('scrap_metal', 5); r = random.Random(9); a, b, c = MILL('sm1', 0.45), met('sm2', '#7f8384', 0.5, 0.9, 0.35, 0.7, '#b0b2b2', 0.4, 0.0015, scale=9), look('sm3', color='#3f5f7a', rough=0.5, dirt=D_(0.6, 0.006, 0.4), wear=dict(color='#7a6a5c', rough=0.6, metal=0.6, r=0.002, k=0.6, spots=0.2), rust=dict(k=0.35, scale=10)); out = []
    g = sheet(lambda u, v: ((u - .5) * 0.150 + 0.006 * N3(v * 4, 2), (v - .5) * 0.110, 0.010 + 0.030 * noise.fractal(Vector((u * 1.7, v * 1.5, 3)), 1.0, 2.0, 2) + 0.045 * max(0, u - 0.62) ** 1.3 * 2 + 0.016 * max(0, 0.25 - v) * 3), 12, 9, c, (0.15, 0.11)); m = g.modifiers.new('s', 'SOLIDIFY'); m.thickness = 0.0016; realize(g); smooth(g, 40); out.append(apply(g, T(0.004, 0.018, 0) @ R(0, 0, 14)))
    ge = lathe([(0.009, 0), (0.030, 0), (0.030, 0.011), (0.009, 0.011), (0.009, 0)], look=a, n=36); te = [apply(bx((0.0068, 0.0046, 0.010), (0, 0, 0), a, b=0.0008), R(0, 0, k * 20) @ T(0.0325, 0, 0.0055)) for k in range(18)]; out += [apply(o, T(-0.034, -0.026, 0.020) @ R(24, -14, 0)) for o in (ge, *te)]
    an = extr([(0, 0), (0.030, 0), (0.030, 0.003), (0.003, 0.003), (0.003, 0.030), (0, 0.030)], 0.150, a, 0.0005); out.append(apply(an, T(0.030, -0.018, 0.018) @ R(6, 12, 62))); pi = lathe([(0.0090, -0.05), (0.0125, -0.05), (0.0125, 0.05), (0.0090, 0.05), (0.0090, -0.05)], look=b, n=14); out.append(apply(pi, T(0.020, 0.030, 0.050) @ R(0, 78, 28))); sp = tube([(0.0085 * math.cos(t), 0.0085 * math.sin(t), 0.0052 * t / math.tau) for t in np.linspace(0, math.tau * 8, 81)], 0.0013, b, 4); out.append(apply(sp, T(0.062, -0.046, 0.0095) @ R(0, 90, -34))); out += [apply(hexbolt(0.030, 0.0050, b), T(-0.066, 0.030, 0.0085) @ R(0, 84, 200)), apply(hexnut(0.0056, b), T(0.030, -0.066, 0)), apply(hexnut(0.0050, a), T(-0.010, -0.070, 0))]; st = plate([(-0.05, -0.009), (0.05, -0.009), (0.05, 0.009), (-0.05, 0.009)], 0.0022, b, b=0, rot=(90, 0, 0), holes=[[(x + 0.0035 * math.cos(t), 0.0035 * math.sin(t)) for t in np.linspace(0, math.tau, 8, endpoint=False)] for x in (-0.038, 0.0, 0.038)]); warped(st, lambda v: Vector((v.x, v.y, v.z + 0.020 * (v.x / 0.05) ** 2)), 6); out.append(apply(st, T(-0.010, 0.034, 0.052) @ R(16, 6, -22)))
    z = bounds(*out)[0].z; [apply(o, T(0, 0, -max(z, -0.004) if False else -z)) for o in out]; p.add(out); p.ship(512, hold='two', ao=0.025, define=dict(two_sided=True), icon=dict(az=-22, el=38), budget=5000)


# ------------------------------------------------------------------ coils and rolls
@item
def duct_tape(): p = Item('duct_tape', 6); p.add([apply(o, R(0, 0, -30)) for o in duct(0.066, 0.038, 0.048)]); p.ship(512, hold='small', ao=0.02, define=dict(two_sided=True), icon=dict(az=-20, el=38))


def coil(R0, r, turns, layers, seed, flat_=1.0, z0=0.0, jit=0.30):
    """the path of a rope laid in rings"""
    P = []; n = 34; tot = turns * layers; rn = random.Random(seed)
    for i in range(tot * n + 1):
        t = i / n; k = min(int(t), tot - 1); f = t - k; ly, q = divmod(k, turns); q = q if ly % 2 == 0 else turns - 1 - q; q2 = min(k + 1, tot - 1); ly2, qq = divmod(q2, turns); qq = qq if ly2 % 2 == 0 else turns - 1 - qq; e = max(0, (f - 0.82) / 0.18); e = e * e * (3 - 2 * e); rr = R0 + r * 1.9 * (q * (1 - e) + qq * e); z = z0 + r + r * 1.72 * (ly * (1 - e) + ly2 * e); a = t * math.tau; P.append(Vector((rr * math.cos(a) + r * jit * N3(math.cos(a) * 2, math.sin(a) * 2, k * 1.3 + seed), rr * math.sin(a) + r * jit * N3(math.cos(a) * 2, 5, k * 1.7 + seed), z + r * jit * 0.5 * N3(math.sin(a) * 2, 9, k + seed))))
    return P


@item
def rope():
    p = Item('rope', 6); m = mk('ropem', lambda g: (lambda f: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', f, 0.6), g.m('MULTIPLY', nz(g, 30, 4), 0.4)), ((0.34, '#7a5a30'), (0.5, '#b8935a'), (0.66, '#d8ba84'))), rough=0.95, h=f))(nz(g, 1.0, 3, 0.6, g.coord('src'), stretch=(2600, 260, 1))), bump=0.0006, dirt=dict(color='#3a2814', k=0.8, dist=0.004, haze=0.35)); r = 0.0062; hi, lo = [], []; P = coil(0.062, r, 3, 3, 4); end = curve([P[-1], P[-1] + Vector((0.004, 0.030, -0.004)), P[-1] + Vector((-0.020, 0.066, -0.026)), Vector((P[-1].x - 0.060, P[-1].y + 0.050, r)), Vector((P[-1].x - 0.105, P[-1].y + 0.010, r))], 7); P2 = P + [Vector(q) for q in end[1:]]
    def pair(Q, step): hi.extend(twine_round(Q, r, m, 3, 7)); lo.append(tube(Q[::step] + [Q[-1]], r * 1.04, m, 6))
    pair(P2, 2)
    for a in (25, 205):                                                             # two lashings hold the hank
        c = Vector((0.0735 * math.cos(math.radians(a)), 0.0735 * math.sin(math.radians(a)), 0.0160)); u = Vector((math.cos(math.radians(a)), math.sin(math.radians(a)), 0)); w = Vector((-u.y, u.x, 0)); Q = [c + u * 0.0235 * math.cos(t) * (1 if abs(math.cos(t)) < .8 else .97) + Vector((0, 0, 1)) * max(-0.0145, 0.0215 * math.sin(t)) + w * (0.0062 * t / math.tau - 0.010) for t in np.linspace(0, math.tau * 3, 70)]; pair(Q, 3)
    for q in (P2[-1],): hi.append(apply(ico(0.0080, 2, m), T(*q))); lo.append(apply(ico(0.0080, 1, m), T(*q)))
    H, L_ = join(hi), join(lo); z = bounds(L_)[0].z; [apply(o, T(0, 0, -z)) for o in (H, L_)]; prune(L_, 60); print('rope', tris(L_)); p.sculpt(H, 0, low=L_); p.ship(512, hold='two', ao=0.015, cage=0.0022, icon=dict(az=-20, el=42))


@item
def cable():
    p = Item('cable', 6); m = pla('cabl', '#1a1b1d', 0.42, '#4a4a4a', 0.6); c2 = [pla('cc' + str(i), c, 0.4, None, 0.3) for i, c in enumerate(('#d8d4c8', '#1c1c1e', '#2f7a3a'))]; cu = met('cuc', '#b8683a', 0.28, 1, 0); r = 0.0056; P = coil(0.056, r, 3, 3, 7, jit=0.22); e = [Vector(q) for q in curve([P[-1], P[-1] + Vector((0.000, 0.028, -0.004)), P[-1] + Vector((-0.030, 0.058, -0.022)), Vector((P[-1].x - 0.075, P[-1].y + 0.048, r)), Vector((P[-1].x - 0.112, P[-1].y + 0.022, r))], 7)][1:]; P2 = P + e; o = [tube(P2[::2] + [P2[-1]], r, m, 7)]; q, d = P2[-1], (P2[-1] - P2[-3]).normalized(); s = Vector((-d.y, d.x, 0))
    for i, k in enumerate((-1, 0, 1)): a = q + s * 0.0026 * k; b = a + d * 0.014 + s * 0.004 * k; f = b + d * 0.012 + s * 0.005 * k + Vector((0, 0, 0.003 * (i == 1))); o += [tube([a, b, f], 0.0019, c2[i], 6), tube([f, f + d * 0.010 + s * 0.002 * k], 0.0011, cu, 6)]
    tp = pla('ctie', '#c4501c', 0.4)
    for a in (40, 160, 280): c = Vector((0.067 * math.cos(math.radians(a)), 0.067 * math.sin(math.radians(a)), 0.0150)); u = Vector((math.cos(math.radians(a)), math.sin(math.radians(a)), 0)); w = Vector((-u.y, u.x, 0)); o.append(tube([c + u * 0.0185 * math.cos(t) + Vector((0, 0, 0.0170 * math.sin(t))) for t in np.linspace(0, math.tau, 13)[:-1]], 1.0, tp, closed=True, up=tuple(w), profile=[(0.0024, 0.0006), (0.0024, -0.0006), (-0.0024, -0.0006), (-0.0024, 0.0006)])); o.append(bx((0.005, 0.005, 0.004), tuple(c + Vector((0, 0, 0.018))), tp, b=0.0008))
    z = bounds(*o)[0].z; p.add([apply(x, T(0, 0, -z)) for x in o]); p.ship(512, hold='two', ao=0.015, icon=dict(az=-20, el=42), budget=5000)


@item
def wire():
    p = Item('wire', 7); cu = mk('cuwire', lambda g: (lambda s: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', s, 0.5), g.m('MULTIPLY', nz(g, 60, 4), 0.5)), ((0.30, '#5a240e'), (0.5, '#b4602e'), (0.70, '#e09058'))), rough=0.28, metal=1.0, h=s))(g.m('ABSOLUTE', g.m('SINE', g.m('MULTIPLY', sep(g, warp(g, g.coord(), 30, 0.0012))[2], math.pi / 0.0019)))), bump=0.0011, dirt=dict(color='#1c0c06', k=0.5, dist=0.004, haze=0.15)); fl = look('spw', scan='plywood', size=0.4, tint='#d6c29a', rough=0.8, dirt=D_(0.6, 0.006, 0.4), wear=dict(color='#c8ac7c', rough=0.9, r=0.001, k=0.4)); r1, r2, H = 0.046, 0.036, 0.052; hole = lambda z0, z1: lathe([(0.0085, z1), (0.0085, z0)], look=look_of('hol', color='#17100a', rough=1.0), n=16)
    o = [lathe([(0.0085, 0), (r1 - 0.001, 0), (r1, 0.001), (r1, 0.005), (r1 - 0.001, 0.006), (r2, 0.006)], look=fl, n=36), lathe([(r2, 0.006), (r2 + 0.0015, 0.010), (r2 + 0.0010, H / 2), (r2 + 0.0018, H - 0.010), (r2, H - 0.006)], look=cu, n=36), lathe([(r2, H - 0.006), (r1 - 0.001, H - 0.006), (r1, H - 0.005), (r1, H - 0.001), (r1 - 0.001, H), (0.0085, H)], look=fl, n=36), hole(0, H)]; cs = met('cust', '#c4703a', 0.26, 1, 0); P = curve([(-0.010, -r2 - 0.0016, 0.020), (0.020, -r2 - 0.0060, 0.020), (0.048, -r2 - 0.012, 0.012), (0.066, -r2 - 0.030, 0.0010), (0.030, -r2 - 0.046, 0.0010), (-0.016, -r2 - 0.040, 0.0010), (-0.030, -r2 - 0.020, 0.0010), (-0.004, -r2 - 0.014, 0.0010), (0.012, -r2 - 0.028, 0.0022)], 6); o.append(tube(P, 0.00095, cs, 5)); lb = lathe([(0.0, H + 0.0004), (0.0, H + 0.0004)], look=fl, n=3) if False else None
    tg = sheet(lambda u, v: (lambda a, q: (q * math.cos(a), q * math.sin(a), H + 0.0004))(u * math.tau, 0.013 + 0.025 * (1 - v)), 30, 1, printed('wl', tagart_round(), under=('#c8b48a', 0.9, 0), rough=0.7, dirt=D_(0.4, 0.003, 0.4)), (1, 1)); uv = tg.data.uv_layers['src'].data
    for l, q in zip(tg.data.loops, uv): c = tg.data.vertices[l.vertex_index].co; q.uv = (0.5 + c.x / 0.078, 0.5 + c.y / 0.078)
    isl(tg, 1.4); tg['aspect'] = 1.0; p.add(o, tg); p.ship(512, hold='small', ao=0.015, icon=dict(az=-20, el=34))


def tagart_round():
    q = os.path.join(ART, 'wire_l.png'); a = LB.Art(420, 420, '#d8c79a'); a.ell(210, 210, 205, 205, '#d8c79a', '#8f2418', 8); a.arctext(210, 210, 140, 'HOLLIS ELECTRIC', 'archivo', 40, '#8f2418') if hasattr(a, 'arctext') else None; a.text(210, 330, '18 AWG', 'archivo', 46, '#2a2620'); a.text(210, 372, 'BARE COPPER', 'condb', 28, '#2a2620'); a.ell(210, 210, 62, 62, '#17100a'); LB.finish(a.done(), '', scuff=0.4, stain=0.4, fade=0.1, path=q); return q


@item
def rubber():
    p = Item('rubber', 5); rb = mk('rubb', lambda g: (lambda s: dict(col=ramp3(g, nz(g, 22, 5), ((0.34, '#141414'), (0.5, '#212120'), (0.66, '#35332f'))), rough=0.82, h=g.m('MULTIPLY', g.m('ABSOLUTE', g.m('SINE', g.m('MULTIPLY', s[0], math.pi / 0.0090))), 1.0)))(sep(g, g.coord())), bump=0.0018, dirt=dict(color='#5a4c3a', k=0.5, dist=0.006, haze=0.45)); o = roll(0.014, 0.046, 0.200, rb, 4, 0.085, 5, 30, 40); m = o.modifiers.new('s', 'SOLIDIFY'); m.thickness = 0.0062; m.offset = 0; realize(o); apply(o, T(0, 0, -bounds(o)[0].z)); lo = roll(0.014, 0.046, 0.200, rb, 4, 0.085, 5, 13, 2); m = lo.modifiers.new('s', 'SOLIDIFY'); m.thickness = 0.0062; m.offset = 0; realize(lo); apply(lo, T(0, 0, -bounds(lo)[0].z)); prune(lo, 60); smooth(lo, 50); p.sculpt(o, 0, low=lo); st = pla('strp', '#c4a21c', 0.55, None, 0.5); zc = bounds(lo)[1].z / 2
    for x in (-0.055, 0.055): p.add(tube([(x, (0.0525 + 0.0005) * math.sin(t), zc + 0.0525 * math.cos(t)) for t in np.linspace(0, math.tau, 25)[:-1]], 1.0, st, closed=True, up=(1, 0, 0), profile=[(0.0060, 0.0006), (0.0060, -0.0006), (-0.0060, -0.0006), (-0.0060, 0.0006)]), bx((0.016, 0.011, 0.0035), (x, 0, zc + 0.0535), met('buck', '#8a8c8c', 0.4, 1, 0.1), b=0.001))
    p.ship(512, hold='two', ao=0.02, cage=0.004, icon=dict(az=-30, el=28))


@item
def plastic():
    p = Item('plastic', 5); r = random.Random(3); out = []
    for i, (c, th, x, y, rz) in enumerate((('#1c1c1e', 0.0120, 0.004, 0, 2), ('#24548a', 0.0100, -0.006, 0.004, -4), ('#d4d2c8', 0.0125, 0.002, -0.004, 5), ('#b8321f', 0.0060, -0.012, 0.004, -9))):
        m = mk('pl' + str(i), lambda g, c=c: (lambda n, sc: dict(col=g.mix(g.m('MULTIPLY', sc, 0.35), ramp3(g, n, ((0.34, tuple(q * 0.82 for q in lin(c))), (0.66, tuple(min(1, q * 1.12) for q in lin(c))))), lin('#c8c4b8')), rough=g.m('ADD', 0.34, g.m('MULTIPLY', n, 0.25)), h=g.m('ADD', nz(g, 260, 2), g.m('MULTIPLY', sc, -0.6))))(nz(g, 30, 4), g.ramp(nz(g, 1.0, 3, 0.7, warp(g, g.coord(), 5, 0.08), stretch=(16, 420, 1)), 0.66, 0.70)), bump=0.0004, dirt=dict(color='#5a4c3a', k=0.35, dist=0.005, haze=0.35), wear=dict(color='#e0ddd2', rough=0.8, r=0.0014, k=0.35)); o = bx((0.170 - 0.012 * i, 0.115 - 0.006 * i, th), (0, 0, 0), m, b=0.0012); out.append((o, th, x, y, rz))
    z = 0
    for o, th, x, y, rz in out: warped(o, lambda v: Vector((v.x, v.y, v.z + 0.0012 * N3(v.x * 9, v.y * 9, z)))  , 2); apply(o, T(x, y, z + th / 2 + 0.0008) @ R(0, 0, rz)); z += th + 0.0006
    p.add([o for o, *_ in out]); p.add(chalk('HDPE', (0.006, -0.018, z + 0.0014), 0.062, 0.028, -9, '#e8e4d8')) if False else None; p.ship(512, hold='flat', ao=0.015, icon=dict(az=-28, el=36))


# ------------------------------------------------------------------ bags
def sackbag(id, art, back, w, h, d, seed, icon, lumps=0.0016):
    p = Item(id, 5); fr = printed('fr', art, rough=0.85, fibre=0.7, crinkle=0.35, dirt=D_(0.5, 0.008, 0.45, '#5a4c38'), wear=dict(color='#d8cdb4', rough=0.95, r=0.002, k=0.35)); bk = look('bk', color=back, rough=0.9, mottle=0.12, dirt=D_(0.5, 0.008, 0.45, '#5a4c38')); a = foods.bag(fr, bk, w, h, d, seal=0.016, wr=0.0050, lumps=lumps, lscale=26, seed=seed, power=3.4, low=0.25)
    st = look_of('sti', color='#d8d0ba', rough=1.0); p.sculpt(a, 1500); s = []
    for k in range(int(w / 0.011)): x = -w / 2 * 0.94 + k * 0.011; s.append(tube([(x, -0.0036, h - 0.014), (x + 0.0055, -0.0046, h - 0.0135), (x + 0.0085, -0.0036, h - 0.014)], 0.0009, st, 4, caps=False))
    p.add(s); p.ship(512, hold='bag', ao=0.03, cage=0.004, icon=icon); return p


@item
def concrete(): sackbag('concrete', LB.cementb(), '#ae9e80', 0.250, 0.340, 0.110, 3, dict(az=-24, el=14))
@item
def fertilizer(): sackbag('fertilizer', LB.fertb(), '#d8d4c6', 0.210, 0.290, 0.090, 8, dict(az=-24, el=14))


# ------------------------------------------------------------------ electrics
GRN = lambda n='pcb': mk(n, lambda g: (lambda s, v: dict(col=g.mix(g.ramp(v, 0.10, 0.04), lin('#0f3a22'), lin('#2a6a3c')), rough=0.38, h=g.ramp(v, 0.10, 0.04)))(sep(g, g.coord()), voro(g, 170, 'DISTANCE_TO_EDGE', None, 'Distance', 0.0)), bump=0.0002, dirt=dict(color='#6a5c44', k=0.35, dist=0.003, haze=0.4))


def board(w, d, th, art, seed=1):
    o = box((w, d, th), (0, 0, th / 2), look_of('pcbe', color='#5a5a34', rough=0.7), b=0); t = sheet(lambda u, v: ((u - .5) * w, (v - .5) * d, th + 0.0001), 1, 1, printed('pcba', art, rough=0.36, dirt=D_(0.35, 0.002, 0.4, '#7a6c50')), (1, 1)); uv = t.data.uv_layers['src'].data
    for l, q in zip(t.data.loops, uv): i, j = divmod(l.vertex_index, 2); q.uv = (i, j)
    t['aspect'] = w / d; isl(t, 1.2); return [o, t]


def pcbart(name, W, H, seed, bg='#12482a'):
    q = os.path.join(ART, name + '.png'); a = LB.Art(W, H, bg, ss=2); r = random.Random(seed); g = 20
    for i in range(int(W * H / 5200)):
        x, y = r.randrange(1, W // g) * g, r.randrange(1, H // g) * g; P = [(x, y)]
        for _ in range(r.randint(2, 5)): dx, dy = r.choice(((1, 0), (0, 1), (-1, 0), (0, -1), (1, 1), (-1, 1))); l = r.randrange(1, 6) * g; x, y = min(max(x + dx * l, g), W - g), min(max(y + dy * l, g), H - g); P.append((x, y))
        a.line(P, '#2f7a46', 5); [(a.ell(*c, 6.5, 6.5, '#c4a65a'), a.ell(*c, 2.5, 2.5, '#1a1408')) for c in (P[0], P[-1])]
    for x, y in ((26, 26), (W - 26, 26), (26, H - 26), (W - 26, H - 26)): a.ell(x, y, 15, 15, '#c4a65a'); a.ell(x, y, 8, 8, '#0c0c0c')
    [a.text(r.randrange(60, W - 60), r.randrange(40, H - 30), f'{r.choice("RCUQ")}{r.randint(1, 48)}', 'condb', 15, '#d8dccc') for _ in range(int(W * H / 14000))]; a.text(W * .5, H - 22, 'HC-2217 REV C', 'condb', 18, '#d8dccc'); LB.finish(a.done(), '', scuff=0.1, stain=0.15, fade=0, path=q); return q


def chip(w, d, h, at, rz=0, legs=7, t='HC2217'):
    bk = pla('chip', '#17181a', 0.42, None, 0.4); st = met('leg', '#b8b6ae', 0.3, 1, 0); o = [bx((w, d, h), (0, 0, h / 2 + 0.0006), bk, b=0.0004), cy(0.0009, 0.0002, (-w / 2 + 0.002, -d / 2 + 0.002, h + 0.0006), look_of('dot', color='#5a5a5a', rough=0.6), n=8, b=0)]
    for i in range(legs): x = -w / 2 + w * (i + .5) / legs; o += [bx((0.0009, 0.0024, 0.0006), (x, s * (d / 2 + 0.0008), 0.0008), st, b=0) for s in (1, -1)]
    M = T(*at) @ R(0, 0, rz); return [apply(q, M) for q in o]


def elcap(r, h, at, c='#1f2a4a', rot=(0, 0, 0)): sl = pla('ec' + c[1:], c, 0.35); al = met('ecal', '#b0b2b2', 0.35, 1, 0); M = T(*at) @ R(*rot); return [apply(lathe([(r * .96, 0), (r, 0.0006), (r * 0.9, 0.0016), (r, 0.0026), (r, h - 0.0006), (r * .94, h)], look=sl, n=14), M), apply(lathe([(r * .94, h), (0, h - 0.0002)], look=al, n=14), M), apply(sheet(lambda u, v: (r * 1.01 * math.cos(-1.9 + u * .6), r * 1.01 * math.sin(-1.9 + u * .6), 0.003 + v * (h - 0.004)), 2, 1, look_of('ecs', color='#c8ccd0', rough=0.5), (0.01, h)), M)]


@item
def circuit():
    p = Item('circuit', 7); W, D, t = 0.110, 0.078, 0.0016; o = board(W, D, t, pcbart('pcb1', 1100, 780, 4)); o += chip(0.022, 0.022, 0.0022, (-0.008, 0.008, t), 45, 9) + chip(0.019, 0.0068, 0.0032, (0.034, 0.020, t), 0, 7) + chip(0.019, 0.0068, 0.0032, (0.034, 0.004, t), 0, 7) + chip(0.010, 0.0050, 0.0016, (-0.038, -0.022, t), 90, 4); o += elcap(0.0042, 0.0110, (-0.044, 0.026, t)) + elcap(0.0042, 0.0110, (-0.034, 0.026, t)) + elcap(0.0050, 0.0130, (-0.042, 0.008, t), '#1a1a1a')
    bk = pla('hdr', '#1c1c1e', 0.45); gd = met('gpin', '#c8a24a', 0.25, 1, 0); o.append(bx((0.042, 0.0050, 0.0026), (0.026, -0.032, t + 0.0013), bk, b=0.0003)); o += [bx((0.0007, 0.0007, 0.0085), (0.0063 + k * 0.00254 * 1.02, y, t + 0.0068), gd, b=0) for k in range(16) for y in (-0.0333, -0.0307)]; bl = pla('trm', '#1f6a4a', 0.45); o += [bx((0.026, 0.0090, 0.0100), (-0.030, -0.0330, t + 0.005), bl, b=0.0006)] + [cy(0.0019, 0.0004, (-0.0385 + k * 0.0056, -0.0335, t + 0.0101), met('leg', '#b8b6ae', 0.3, 1, 0), n=8, b=0) for k in range(4)]; xt = met('xtal', '#c0c2c2', 0.25, 1, 0); o.append(bx((0.0110, 0.0046, 0.0034), (0.010, -0.014, t + 0.0019), xt, b=0.0014)); r = random.Random(3)
    for i in range(16): x, y = r.uniform(-0.048, 0.050), r.uniform(-0.024, 0.034); o.append(bx((0.0030, 0.0016, 0.0009), (x, y, t + 0.0005), look_of('smd' + str(i % 3), color=('#1a1a1a', '#b8a078', '#8a7a64')[i % 3], rough=0.5), (0, 0, 90 * (i % 2)), b=0))
    o += [bx((0.0030, 0.0030, 0.0040), (0.050, -0.012 + 0.007 * k, t + 0.002), look_of('led' + str(k), color=c, rough=0.2), b=0.0008) for k, c in enumerate(('#b8241c', '#c8a01c', '#2f8a3a'))]; p.add(o); p.ship(512, hold='flat', ao=0.008, icon=dict(az=-26, el=44), budget=4500)


@item
def electronics():
    p = Item('electronics', 5); a = scan_in('circuit_board', (0.150, None, None), target=1300); lo, hi = bounds(a); apply(a, T(0, 0, -lo.z + 0.002) @ R(0, 0, 12)); b = board(0.088, 0.058, 0.0016, pcbart('pcb2', 880, 580, 11, '#1a3f6a')) + chip(0.020, 0.0070, 0.0034, (-0.012, 0.010, 0.0016), 0, 7) + elcap(0.0056, 0.014, (0.026, 0.010, 0.0016)) + elcap(0.0044, 0.011, (0.014, -0.014, 0.0016), '#1a1a1a') + elcap(0.0044, 0.011, (0.026, -0.014, 0.0016), '#1a1a1a'); [apply(q, T(0.024, -0.042, 0.021) @ R(-6, -10, -24)) for q in b]; o = [a] + b; r = random.Random(4)
    rb = [('#8a1c14', 0), ('#c8a01c', 1), ('#1a1a1a', 2), ('#d8d4c8', 3), ('#24548a', 4)]
    for c, i in rb: o.append(tube(curve([(-0.052 + i * 0.003, -0.010, 0.012), (-0.070 + i * .003, -0.038 - i * .002, 0.026), (-0.044 + i * .004, -0.066 - i * 0.002, 0.004), (0.002 + i * .004, -0.074 + i * 0.003, 0.0016), (0.030, -0.082 + i * 0.006, 0.0016)], 5), 0.0011, look_of('rw' + c[1:], color=c, rough=0.45, dirt=D_(0.4, 0.002, 0.3)), 4))
    tr = [bx((0.030, 0.024, 0.026), (-0.052, 0.030, 0.026), look_of('trf', color='#c8b060', rough=0.6, dirt=D_(0.5, 0.004, 0.4)), (4, 0, 20), b=0.002), bx((0.036, 0.018, 0.030), (-0.052, 0.030, 0.026), met('trc', '#5a5c5e', 0.5, 0.9, 0.15), (4, 0, 20), b=0.001)]; o += tr; z = bounds(*o)[0].z; p.add([apply(q, T(0, 0, -z)) for q in o]); p.ship(512, hold='two', ao=0.02, icon=dict(az=-20, el=42), budget=5200)


@item
def stator():
    p = Item('stator', 5); cu = lambda: mk('cuwind', lambda g: (lambda s: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', s, 0.45), g.m('MULTIPLY', nz(g, 60, 4), 0.55)), ((0.30, '#5a200c'), (0.5, '#a8542a'), (0.70, '#d8844c'))), rough=0.30, metal=0.9, h=s))(g.m('ABSOLUTE', g.m('SINE', g.m('MULTIPLY', sep(g, g.coord('src'))[0], math.pi / 0.0016)))), bump=0.0010, dirt=dict(color='#1c0c06', k=0.6, dist=0.005, haze=0.15)); lam = mk('lam', lambda g: (lambda s: dict(col=ramp3(g, nz(g, 1.0, 2, 0.5, stretch=(1, 1, 900)), ((0.35, '#4a4d50'), (0.65, '#85898c'))), rough=0.42, metal=0.95, h=nz(g, 1.0, 2, 0.5, stretch=(1, 1, 900))))(0), bump=0.0005, dirt=dict(color='#2a1c10', k=0.5, dist=0.005, haze=0.3)); R1, R0, H, N = 0.062, 0.034, 0.050, 12; z0 = 0.020; c = cu(); o = [lathe([(R1 - 0.014, 0), (R1 - 0.0010, 0), (R1, 0.0008), (R1, H - 0.0008), (R1 - 0.0010, H), (R1 - 0.014, H), (R1 - 0.014, 0)], (0, 0, z0), lam, n=36)]
    for i in range(N):
        M = R(0, 0, i * 360 / N); o += [apply(bx((0.016, 0.0065, H), (0.043, 0, z0 + H / 2), lam, b=0.0004), M), apply(bx((0.0030, 0.0150, H), (R0 + 0.0014, 0, z0 + H / 2), lam, b=0.0006), M)]; w, h, x = 0.0072, H / 2 + 0.0100, 0.0425; loop = [Vector((x, w * math.copysign(abs(math.cos(t)) ** 0.6, math.cos(t)), z0 + H / 2 + h * math.copysign(abs(math.sin(t)) ** 0.42, math.sin(t)))) for t in np.linspace(0, math.tau, 17)[:-1]]; o.append(apply(tube(loop, 1.0, c, closed=True, up=(1, 0, 0), profile=[(0.0060, 0.0022), (0.0046, 0.0034), (-0.0046, 0.0034), (-0.0060, 0.0022), (-0.0060, -0.0026), (0.0060, -0.0026)]), M))
    for i, c_ in enumerate(('#8a1c14', '#1c1c1e', '#d8d4c8')): a = -1.3 + i * 0.22; o.append(tube(curve([(0.048 * math.cos(a), 0.048 * math.sin(a), z0 + H + 0.009), (0.060 * math.cos(a), 0.060 * math.sin(a), z0 + H + 0.013), (0.072 * math.cos(a), 0.072 * math.sin(a), z0 + 0.03), (0.080 * math.cos(a) + .01 * i, 0.080 * math.sin(a), 0.0016), (0.090 * math.cos(a) + 0.018 * i, 0.094 * math.sin(a), 0.0016)], 4), 0.0015, look_of('sw' + c_[1:], color=c_, rough=0.45), 5))
    z = bounds(*[q for q in o[:-3]])[0].z; [apply(q, T(0, 0, -z)) for q in o[:-3]]; p.add(o); p.ship(512, hold='two', ao=0.02, icon=dict(az=-14, el=40), budget=5200)


@item
def rotor():
    p = Item('rotor', 5); sh = BRUSH('shft', '#7a7d80', '#a8abad', '#d0d2d2', 0.24, 1); lam = mk('lamr', lambda g: dict(col=ramp3(g, nz(g, 1.0, 2, 0.5, stretch=(900, 1, 1)), ((0.35, '#4a4d50'), (0.65, '#8a8e90'))), rough=0.40, metal=0.95, h=nz(g, 1.0, 2, 0.5, stretch=(900, 1, 1))), bump=0.0005, dirt=dict(color='#3a2010', k=0.5, dist=0.004, haze=0.35)); al = met('alc', '#b4b6b6', 0.42, 1, 0.02, 0.6, '#d8dada', 0.4); r = 0.030; X = lambda pr, lk, n=28: apply(lathe(pr, look=lk, n=n), R(0, 90, 0)); o = [X([(0, -0.105), (0.0072, -0.105), (0.0080, -0.103), (0.0080, -0.066), (0.0105, -0.066), (0.0105, 0.060), (0.0080, 0.060), (0.0080, 0.096), (0.0060, 0.097), (0.0060, 0.118), (0.0052, 0.120), (0, 0.120)], sh, 18), X([(0.0105, -0.040), (r - 0.0006, -0.040), (r, -0.0394), (r, 0.0394), (r - 0.0006, 0.040), (0.0105, 0.040)], lam, 32), X([(0.014, 0.040), (r - 0.0014, 0.040), (r - 0.0014, 0.049), (0.016, 0.049), (0.014, 0.047)], al, 32), X([(0.014, -0.047), (0.016, -0.049), (r - 0.0014, -0.049), (r - 0.0014, -0.040), (0.014, -0.040)], al, 32)]
    for k in range(16): a = math.tau * k / 16; o.append(tube([(x, (r + 0.0001) * math.cos(a + x * 3.2), (r + 0.0001) * math.sin(a + x * 3.2)) for x in np.linspace(-0.0395, 0.0395, 5)], 0.0014, al, 4, caps=False)); o += [apply(bx((0.011, 0.0022, 0.012), (s * 0.0540, 0, 0.0225), al, b=0.0004), R(math.degrees(a), 0, 0)) for s in (1, -1) if k % 2 == 0]
    bl = X([(0.0082, 0.066), (0.0110, 0.066), (0.0118, 0.0672), (0.0118, 0.0748), (0.0110, 0.076), (0.0082, 0.076)], sh, 22), X([(0.0165, 0.0660), (0.0200, 0.066), (0.0200, 0.076), (0.0165, 0.0760), (0.0165, 0.0660)], sh, 26), X([(0.0118, 0.0675), (0.0165, 0.0675)][::-1], look_of('shld', color='#7a1c14', rough=0.6), 22), X([(0.0118, 0.0745), (0.0165, 0.0745)], look_of('shld', color='#7a1c14', rough=0.6), 22); o += list(bl); o.append(bx((0.020, 0.0032, 0.0032), (-0.088, 0, 0.0080), sh, b=0.0006)); z = bounds(*o)[0].z; p.add([apply(q, T(0, 0, -z)) for q in o]); p.ship(512, hold='two', ao=0.015, icon=dict(az=-30, el=28, roll=-10))


@item
def motor():
    p = Item('motor', 4); bl = look('mtb', color='#24506a', rough=0.45, dirt=D_(0.6, 0.008, 0.4, '#2a2018'), wear=dict(color='#7a7c7c', rough=0.45, metal=0.8, r=0.0018, k=0.45, spots=0.05)); sh = BRUSH('shft', '#7a7d80', '#a8abad', '#d0d2d2', 0.24, 1); r, L_ = 0.058, 0.120; zc = 0.078; X = lambda pr, lk, n=32: apply(lathe(pr, look=lk, n=n), T(0, 0, zc) @ R(0, 90, 0)); o = [X([(r, -L_ / 2), (r, L_ / 2)], bl), X([(0.012, L_ / 2 + 0.022), (0.026, L_ / 2 + 0.022), (0.030, L_ / 2 + 0.016), (0.052, L_ / 2 + 0.010), (r + 0.006, L_ / 2 + 0.004), (r + 0.007, L_ / 2 - 0.004), (r + 0.002, L_ / 2 - 0.006), (r, L_ / 2 - 0.006)][::-1], bl), X([(r, -L_ / 2 + 0.006), (r + 0.002, -L_ / 2 + 0.006), (r + 0.007, -L_ / 2 + 0.004), (r + 0.007, -L_ / 2 - 0.022), (r + 0.002, -L_ / 2 - 0.034), (0.030, -L_ / 2 - 0.038), (0, -L_ / 2 - 0.038)][::-1], bl), X([(0.0105, L_ / 2 + 0.018), (0.0105, L_ / 2 + 0.064), (0.0095, L_ / 2 + 0.066), (0, L_ / 2 + 0.066)], sh, 16), apply(bx((0.030, 0.0042, 0.0042), (L_ / 2 + 0.046, 0, zc + 0.0106), sh, b=0.0006), T(0, 0, 0))]
    for k in range(26):
        a = -45 + 270 * k / 25 + 0.0
        if 62 < a < 118: continue
        o.append(apply(bx((L_ - 0.018, 0.0030, 0.0095), (0, 0, r + 0.0036), bl, b=0.0007), T(0, 0, zc) @ R(a - 90, 0, 0)))
    dk = look_of('hol', color='#0c0a08', rough=1.0)
    for k in range(10): a = k * 36; o.append(apply(bx((0.0006, 0.0055, 0.018), (-L_ / 2 - 0.0365, 0, 0.040), dk, b=0), T(0, 0, zc) @ R(a, 0, 0)))
    o += [bx((0.062, 0.046, 0.034), (0.006, 0, zc + r + 0.014), bl, b=0.003, seg=2), bx((0.066, 0.050, 0.0050), (0.006, 0, zc + r + 0.0325), bl, b=0.0015)] + [cy(0.0028, 0.0025, (0.006 + x, y, zc + r + 0.036), 'steel', n=8, b=0.0005) for x in (-0.027, 0.027) for y in (-0.019, 0.019)] + [lathe([(0.0080, 0), (0.0080, 0.012), (0.0062, 0.014), (0.0062, 0.018)], (0, 0, 0), look_of('glnd', color='#1a1a1a', rough=0.5), n=12)]; apply(o[-1], T(0.006, -0.023, zc + r + 0.013) @ R(90, 0, 0)); o.append(tube(curve([(0.006, -0.040, zc + r + 0.013), (0.006, -0.062, zc + r + 0.008), (-0.004, -0.084, 0.046), (-0.030, -0.096, 0.0040), (-0.066, -0.092, 0.0040)], 5), 0.0040, look_of('mcb', color='#1c1c1e', rough=0.55, dirt=D_(0.4, 0.004, 0.4)), 8))
    for s in (1, -1): o += [bx((L_ * 0.86, 0.030, 0.0080), (0, s * 0.052, 0.0040), bl, b=0.0015), bx((L_ * 0.80, 0.0090, 0.040), (0, s * 0.044, 0.022), bl, (s * 14, 0, 0), b=0.0015)] + [cy(0.0060, 0.0006, (x, s * 0.056, 0.0082), dk, n=10, b=0) for x in (-0.036, 0.036)]
    pt = sheet(lambda u, v: (lambda a: ((u - .5) * 0.050 + 0.004, -(r + 0.0088) * math.cos(a), zc + (r + 0.0088) * math.sin(a)))((v - .5) * 0.52), 1, 5, printed('mpl', platep(), rough=0.35, metal=0.8, dirt=D_(0.5, 0.003, 0.4)), (1, 1)); uv = pt.data.uv_layers['src'].data
    for l, q in zip(pt.data.loops, uv): i, j = divmod(l.vertex_index, 6); q.uv = (i, j / 5)
    pt['aspect'] = 0.050 / 0.034; isl(pt, 1.4); p.add(o, pt); p.ship(512, hold='two', ao=0.03, icon=dict(az=-30, el=24), budget=5200)


def platep():
    q = os.path.join(ART, 'motor_l.png'); a = LB.Art(500, 340, '#b8b8b0'); a.rect(10, 10, 490, 330, None, '#1a1a1a', 4); a.text(250, 52, 'HOLLIS ELECTRIC', 'archivo', 40, '#1a1a1a', w=440); [a.text(28, 104 + i * 40, t, 'condb', 30, '#1a1a1a', 'lm') for i, t in enumerate(('HP 1/2     RPM 1725', 'VOLTS 115/230   PH 1', 'AMP 8.8/4.4   HZ 60', 'FR 56     S.F. 1.25', 'SER. HC-2217-0614'))]; LB.finish(a.done(), '', scuff=0.4, stain=0.3, fade=0, path=q); return q


@item
def computer():
    p = Item('computer', 4); gy = look('cpg', color='#6f7a74', rough=0.48, dirt=D_(0.6, 0.008, 0.4, '#2a2018'), wear=dict(color='#9a9a94', rough=0.45, metal=0.8, r=0.0018, k=0.45, spots=0.04)); W, H = 0.260, 0.170; P = [(-0.075, 0), (0.075, 0), (0.075, 0.028), (-0.030, H), (-0.075, H)]; b = plate([(-y, z) for y, z in P], W, gy, b=0.0035, seg=2); apply(b, R(0, 0, 90) if False else R(0, 0, -90)); lo, hi = bounds(b); fy = -0.075; a = math.degrees(math.atan2(H - 0.028, 0.105)); C = Vector((0, -0.0225 * 0 - 0.0225, (0.028 + H) / 2)); M0 = T(0, -0.0225, (0.028 + H) / 2) @ R(a, 0, 0)
    if sum(1 for v in b.data.vertices if v.co.z > H * .9 and v.co.y < -0.035) : apply(b, S(1, -1, 1)); b.data.flip_normals()
    f = panelart(); n = sheet(lambda u, v: ((u - .5) * 0.236, (v - .5) * 0.150, 0.0006), 1, 1, printed('cpp', f, rough=0.42, dirt=D_(0.45, 0.003, 0.35, '#2a2018')), (1, 1)); uv = n.data.uv_layers['src'].data
    for l, q in zip(n.data.loops, uv): i, j = divmod(l.vertex_index, 2); q.uv = (i, j)
    n['aspect'] = 0.236 / 0.150; isl(n, 1.3); o = [n]; st = met('cps', '#a8aaaa', 0.3, 1, 0.02); bk = pla('cpk', '#17181a', 0.42); X = lambda px: (px / 944 - .5) * 0.236; Y = lambda py: (0.5 - py / 600) * 0.150
    for cx, cy_ in ((130, 150), (330, 150)): o += [lathe([(0.0235, 0), (0.0235, 0.0045), (0.0225, 0.0060), (0.0205, 0.0060), (0.0205, 0.0010)], (X(cx), Y(cy_), 0.0006), bk, n=24)]
    for k in range(4): x = X(100 + k * 100); o += [cy(0.0050, 0.0030, (x, Y(330), 0.002), st, n=10, b=0.0006), tube([(x, Y(330), 0.003), (x, Y(330) + (0.0042 if k % 2 else -0.0042), 0.0155)], [0.0017, 0.0026], st, 7)]
    for k, c in enumerate(('#c8241c', '#d8a01c', '#2f9a3a', '#2f9a3a')): x = X(100 + k * 100); o += [lathe([(0.0062, 0), (0.0062, 0.0030), (0.0048, 0.0034)], (x, Y(450), 0.0006), st, n=14), lathe([(0.0048, 0.0030), (0.0046, 0.0060), (0.0028, 0.0084), (0, 0.0092)], (x, Y(450), 0.0006), look_of('lmp' + str(k), color=c, rough=0.18), n=12)]
    o += [lathe([(0.0145, 0), (0.0145, 0.0060), (0.0135, 0.0070), (0.0120, 0.0070)], (X(860), Y(480), 0.0006), look_of('ylw', color='#c8a01c', rough=0.45), n=22), lathe([(0.0085, 0.0060), (0.0085, 0.0120), (0.0135, 0.0130), (0.0140, 0.0165), (0.0110, 0.0195), (0, 0.0205)], (X(860), Y(480), 0.0006), look_of('estop', color='#b01c14', rough=0.35), n=20)]
    for cx, cy_, rz in ((560, 470, 30), (700, 470, -60)): o += [lathe([(0.0125, 0), (0.0120, 0.0100), (0.0105, 0.0115), (0, 0.0115)], (X(cx), Y(cy_), 0.0006), bk, n=20), apply(bx((0.0016, 0.0100, 0.0008), (0, 0.006, 0.0122), look_of('mrk', color='#e0dcd0', rough=0.5), b=0), T(X(cx), Y(cy_), 0) @ R(0, 0, rz))]
    o += [bx((0.0860, 0.0600, 0.0040), (X(690), Y(200), 0.0020), bk, b=0.0012)]; sc = sheet(lambda u, v: (X(690) + (u - .5) * 0.076, Y(200) + (v - .5) * 0.050, 0.0042), 1, 1, printed('scr', scrart(), rough=0.12), (1, 1)); uv = sc.data.uv_layers['src'].data
    for l, q in zip(sc.data.loops, uv): i, j = divmod(l.vertex_index, 2); q.uv = (i, j)
    sc['aspect'] = 0.076 / 0.050; isl(sc, 1.4); o.append(sc); o += [cy(0.0032, 0.0016, (sx * 0.112, sy * 0.069, 0.0010), st, n=8, b=0.0004) for sx in (1, -1) for sy in (1, -1)]; [apply(q, M0) for q in o]; sd = [tube(bend([(s * W / 2, -0.030, 0.100), (s * (W / 2 + 0.022), -0.030, 0.100), (s * (W / 2 + 0.022), 0.045, 0.100), (s * W / 2, 0.045, 0.100)], 0.008, 3), 0.0040, st, 7) for s in (1, -1)]; p.add(b, o, sd); p.ship(512, hold='two', ao=0.03, icon=dict(az=-22, el=22), budget=5200)


def panelart():
    q = os.path.join(ART, 'panel.png'); a = LB.Art(944, 600, '#5a645e'); a.rect(8, 8, 936, 592, None, '#d8d4c4', 3)
    for cx, t, v in ((130, 'VOLTS', 0.62), (330, 'AMPS', 0.28)):
        a.ell(cx, 150, 92, 92, '#e8e4d4', '#17181a', 6); [a.line([(cx + math.cos(math.radians(150 + 240 * i / 20)) * 78, 150 + math.sin(math.radians(150 + 240 * i / 20)) * 78), (cx + math.cos(math.radians(150 + 240 * i / 20)) * (62 if i % 5 == 0 else 70), 150 + math.sin(math.radians(150 + 240 * i / 20)) * (62 if i % 5 == 0 else 70))], '#a3201a' if i > 16 else '#1a1a1a', 3) for i in range(21)]; g = math.radians(150 + 240 * v); a.line([(cx, 150), (cx + math.cos(g) * 66, 150 + math.sin(g) * 66)], '#a3201a', 5); a.ell(cx, 150, 9, 9, '#1a1a1a'); a.text(cx, 200, t, 'condb', 26, '#1a1a1a')
    [a.text(100 + i * 100, 384, t, 'condb', 21, '#e8e4d4') for i, t in enumerate(('PUMP 1', 'PUMP 2', 'FAN', 'HEAT'))]; [a.text(100 + i * 100, 282, 'ON', 'condb', 18, '#e8e4d4') for i in range(4)]; [a.text(100 + i * 100, 502, t, 'condb', 21, '#e8e4d4') for i, t in enumerate(('FAULT', 'WAIT', 'RUN', 'GRID'))]; [a.text(x, 544, t, 'condb', 24, '#e8e4d4') for x, t in ((560, 'LOAD'), (700, 'FREQ'), (850, 'STOP'))]
    for x in (560, 700): [a.line([(x + math.cos(math.radians(t)) * 58, 470 + math.sin(math.radians(t)) * 58), (x + math.cos(math.radians(t)) * 68, 470 + math.sin(math.radians(t)) * 68)], '#e8e4d4', 3) for t in range(-210, 31, 30)]
    a.text(690, 354, 'HOLLIS ELECTRIC  MODEL 40', 'archivo', 24, '#e8e4d4', w=400); LB.finish(a.done(), '', scuff=0.4, stain=0.3, fade=0.03, path=q); return q


def scrart():
    q = os.path.join(ART, 'screen.png'); a = LB.Art(608, 400, '#06160c'); [a.line([(0, y), (608, y)], '#0a2414', 2) for y in range(0, 400, 8)]; [a.text(24, 40 + i * 50, t, 'type', 40, '#5fe08a', 'lm') for i, t in enumerate(('GRID    RUN', 'LOAD    43 %', 'FREQ    60.0', 'FUEL    ' + '#' * 7))]; P = [(24 + i * 14, 330 - 40 * math.sin(i * .5) * (1 if i % 9 else .3)) for i in range(41)]; a.line(P, '#5fe08a', 4); a.done().save(q); return q


@item
def battery_cell():
    p = Item('battery_cell', 5); W, D, H = 0.110, 0.046, 0.140; al = met('bcal', '#b0b2b2', 0.34, 1, 0.02); bl = pla('bcs', '#2a5a94', 0.36, '#8aa4c0', 0.45); lab = printed('bcl', cellart(), under=('#2a5a94', 0.4, 0), rough=0.34, dirt=D_(0.45, 0.004, 0.3, '#3a3020')); c = carton(W, D, H, lab, dict(front=(0, 0, 0.7, 1), back=(0, 0, 0.7, 1), right=(0.71, 0, 0.99, 1), left=(0.71, 0, 0.99, 1), top=(0.72, 0.02, 0.98, 0.1), bottom=(0.72, 0.02, 0.98, 0.1)), b=0.0025); c['aspect'] = 1000 / 890; isl(c, 1.3); o = [c, bx((W - 0.006, D - 0.006, 0.004), (0, 0, H + 0.0012), al, b=0.0010)]
    for x, cc, t in ((-0.034, '#a81f16', '+'), (0.034, '#17181a', '-')): o += [lathe([(0.0140, 0), (0.0140, 0.0035), (0.0120, 0.0045)], (x, 0, H + 0.003), look_of('bcr' + t, color=cc, rough=0.45), n=20), lathe([(0.0120, 0.0040), (0.0110, 0.0050), (0.0062, 0.0050), (0.0062, 0.0150), (0.0054, 0.0160), (0, 0.0160)], (x, 0, H + 0.003), al, n=16), apply(hexnut(0.0062, met('bcn', '#c0b48a', 0.32, 1, 0)), T(x, 0, H + 0.0085))]
    o += [lathe([(0.0070, 0), (0.0070, 0.0016), (0.0050, 0.0018), (0, 0.0010)], (0, 0, H + 0.0032), al, n=16)]; p.add(o); p.ship(512, hold='box', ao=0.02, icon=dict(az=-26, el=22))


def cellart():
    q = os.path.join(ART, 'cell.png'); a = LB.Art(1000, 890, '#24508a'); a.rect(0, 0, 700, 170, '#e8e4d4'); a.text(350, 88, 'VOLTEX', 'archivo', 120, '#24508a', w=560); a.text(350, 270, '3.2 V', 'archivo', 150, '#ffffff'); a.text(350, 390, '50 Ah   LiFePO4', 'condb', 64, '#ffffff'); a.poly([(330, 470), (400, 470), (365, 560), (430, 560), (300, 720), (335, 600), (275, 600)], '#f2c230'); a.text(350, 780, 'DO NOT SHORT  -  DO NOT PUNCTURE', 'condb', 34, '#e8e4d4'); a.barcode(730, 60, 240, 130); a.para(730, 240, 240, 'Charge at 3.65 V maximum. Keep the terminals covered. A dropped cell is a bad cell.', 'cond', 34, '#ffffff'); LB.finish(a.done(), '', scuff=0.4, stain=0.25, fade=0.03, path=q); return q


# ------------------------------------------------------------------ glass, fluids
@item
def glass():
    p = Item('glass', 5); W, D, t = 0.300, 0.230, 0.0040; ed = look_of('gle', color='#5a9a84', rough=0.15); cd = look('gcd', color='#a88c62', rough=0.95, dirt=D_(0.6, 0.005, 0.4), mottle=0.15); tp = look_of('mtape', color='#d8c48a', rough=0.75, dirt=D_(0.4, 0.004, 0.4)); z = 0.0044; o = [bx((W, 0.0006, t), (0, s * (D / 2), z + t / 2), ed, b=0) for s in (1, -1)] + [bx((0.0006, D, t), (s * W / 2, 0, z + t / 2), ed, b=0) for s in (1, -1)]
    for sx in (1, -1):
        for sy in (1, -1): L_ = 0.052; o += [apply(bx((L_, L_, 0.0022), (-L_ / 2 + 0.005, -L_ / 2 + 0.005, 0), cd, b=0), T(sx * W / 2, sy * D / 2, z + dz) @ R(0, 0, {(1, 1): 0, (-1, 1): 90, (-1, -1): 180, (1, -1): 270}[(sx, sy)])) for dz in (-0.0014, t + 0.0014)]; o += [bx((L_, 0.0022, t + 0.005), (sx * (W / 2 - L_ / 2 + 0.005), sy * (D / 2 + 0.0042), z + t / 2), cd, b=0), bx((0.0022, L_, t + 0.005), (sx * (W / 2 + 0.0042), sy * (D / 2 - L_ / 2 + 0.005), z + t / 2), cd, b=0)]
    dg = math.hypot(W, D); an = math.degrees(math.atan2(D, W)); o += [apply(sheet(lambda u, v: ((u - .5) * dg * 0.86, (v - .5) * 0.020, z + t + 0.0003 + k * 0.0002), 6, 1, tp, (dg, 0.02)), R(0, 0, a)) for k, a in enumerate((an, -an))]; p.add(o); cl = bx((W - 0.0002, D - 0.0002, t), (0, 0, z + t / 2), cm('it_glass'), b=0); p.clear('body', cl); p.ship(512, hold='flat', ao=0.012, define=dict(two_sided=True), icon=dict(az=-26, el=40))


def fluid(id, asset, art, tint, icon=None):
    p = Item(id, 3); o = scan_in(asset, (None, None, 0.47), target=2200); s0 = kit.LOOKS[o.data.materials[0].name]; g = s0['g']; q = g.rgb(s0['col']); paint = g.ramp(g.m('DIVIDE', q[1], g.m('MAXIMUM', q[0], 0.01)), 0.46, 0.24); v = g.m('ADD', g.m('MULTIPLY', q[0], 2.3), 0.22); c = g.mix(paint, s0['col'], g.mix(1.0, comb(g, v, v, v), lin(tint), 'MULTIPLY')); s0['col'] = c; g.put(s0['bsdf'].inputs['Base Color'], c); lo, hi = bounds(o)
    if (hi - lo).y > (hi - lo).x: apply(o, R(0, 0, 90))
    lo, hi = bounds(o); apply(o, T(-(lo.x + hi.x) / 2, -(lo.y + hi.y) / 2, -lo.z)); bt = BVHTree.FromObject(o, bpy.context.evaluated_depsgraph_get()); W = 0.205
    def f(u, v): x, z = (u - .5) * W, 0.085 + v * W; h = [bt.ray_cast(Vector((x + dx, -1, z + dz)), Vector((0, 1, 0)))[0] for dx in (-0.01, 0, 0.01) for dz in (-0.01, 0, 0.01)]; y = min([q.y for q in h if q] or [-0.08]); return (x, y - 0.0022, z)
    lb = sheet(f, 14, 14, printed('fl', art, under=(tint, 0.5, 0), rough=0.45, dirt=D_(0.5, 0.006, 0.4, '#2a2018'), wear=dict(color='#6a6a66', rough=0.5, metal=0.6, r=0.002, k=0.3)), (1, 1)); uv = lb.data.uv_layers['src'].data
    for l, q in zip(lb.data.loops, uv): i, j = divmod(l.vertex_index, 15); q.uv = (i / 14, j / 14)
    lb['aspect'] = 1.0; isl(lb, 1.5); p.add(o, lb); p.ship(512, hold='jug', ao=0.05, icon=icon or dict(az=-22, el=14)); return p


@item
def f_water(): fluid('f_water', 'metal_jerrycan', LB.fl_water(), '#2c62a0')
@item
def f_crude(): fluid('f_crude', 'metal_jerrycan', LB.fl_crude(), '#37342e')
@item
def f_fuel(): fluid('f_fuel', 'metal_jerrycan', LB.fl_fuel(), '#b0281c')


if __name__ == '__main__': go()
