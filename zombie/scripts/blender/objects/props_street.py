"""What stands about outdoors: containers, poles, fences, street furniture, camp things."""
from proplib import *
from props_shop import boards, nails, arc_and


@prop
def dumpster(p):
    m = L('green'); r = random.Random(2); X = 0.93; t = 0.012
    # a front-loading bin: the front leans out, the back is higher
    prof = [(-0.40, 0.14), (-0.60, 0.42), (-0.60, 1.16), (0.58, 1.44), (0.58, 0.14)]                # (y, z) of the sides, front first
    side = lambda x: plate([(a, b) for a, b in prof], t, m, b=0.002, rot=(0, 0, 90), at=(x, 0, 0))
    p.add([side(s * X) for s in (1, -1)]); q = lambda a, b, x0=-X, x1=X, th=t, k=m: slab(a, b, x0, x1, th, k); p.add([q(prof[i], prof[j]) for i, j in ((0, 1), (1, 2), (3, 4), (4, 0))])
    ribs = [slab((prof[1][0] - 0.018, 0.46), (prof[2][0] - 0.018, 1.13), x - 0.035, x + 0.035, 0.035, m) for x in (-0.62, 0, 0.62)] + [bb((min(s * X, s * (X + 0.03)), y - 0.035, 0.20), (max(s * X, s * (X + 0.03)), y + 0.035, 1.12 + y * 0.24), m, b=0.006) for s in (1, -1) for y in (-0.30, 0.42)]
    rim = [slab((-0.625, 1.135), (-0.625, 1.185), -0.955, 0.955, 0.045, m), slab((0.60, 1.42), (0.60, 1.465), -0.955, 0.955, 0.04, m)] + [slab((-0.62, 1.16), (0.60, 1.448), min(s * 0.925, s * 0.958), max(s * 0.925, s * 0.958), 0.045, m) for s in (1, -1)]
    pk = [hollow(bb((min(s * 0.932, s * 0.96) if 0 else s * 0.945 - 0.015, -0.33, 0.62), (s * 0.945 + 0.015, 0.40, 0.80), m, b=0.003), (s * 0.945 - 0.05, -0.40, 0.645), (s * 0.945 + 0.05, 0.47, 0.775), L('iron')) for s in (1, -1)]
    p.add(ribs, rim, pk, bb((-0.80, -0.50, 0.10), (0.80, -0.42, 0.16), m, b=0.004) if 0 else None, [bb((x - 0.05, -0.38, 0.10), (x + 0.05, 0.54, 0.145), 'iron', b=0.004) for x in (-0.7, 0.7)])
    for x in (-0.76, 0.76):
        for y in (-0.30, 0.44): p.add(cy(0.055, 0.045, (x, y, 0.055), 'rubber', (0, 90, 0), 16, 0.006), [bb((x + s * 0.032 - 0.003, y - 0.03, 0.045), (x + s * 0.032 + 0.003, y + 0.03, 0.145), 'steel', b=0) for s in (1, -1)])
    for k, x0, x1 in (('lid', -0.955, -0.008), ('lid2', 0.008, 0.955)):
        a, b_ = (-0.635, 1.195), (0.60, 1.490); f = lambda u, v, x0=x0, x1=x1: (x0 + (x1 - x0) * u, a[0] + (b_[0] - a[0]) * v, a[1] + (b_[1] - a[1]) * v + 0.012 * math.sin(math.pi * u) * (0.6 + 0.4 * math.sin(v * 5)) - 0.010 * (1 - v) * abs(2 * u - 1) + (0.014 if any(abs(u - c) < 0.045 for c in (0.2, 0.5, 0.8)) and 0.06 < v < 0.93 else 0)); s = sheet(f, 30, 8, L('lidp'), (0.95, 1.27), thick=0.014)
        p.part(k, (0, 0.60, 1.492), 'x', -(150 if k == 'lid' else 135), s, cy(0.013, 0.90, ((x0 + x1) / 2, 0.605, 1.488), 'iron', (0, 90, 0), 10), bb(((x0 + x1) / 2 - 0.09, -0.645 + 0.005, 1.188), ((x0 + x1) / 2 + 0.09, -0.61, 1.204), 'black', b=0.003))
    p.add([bb((x - 0.02, 0.58, 1.43), (x + 0.02, 0.61, 1.51), 'iron', b=0.003) for x in (-0.94, 0, 0.94)], sticker('noparking', 0.17, 0.20, (-0.31, -0.6085, 0.96)), sticker('haul', 0.26, 0.21, (0.32, -0.6085, 0.90), (0, 2, 0)))
    b = scan_in('trashbag', (0.55, 0.55, 0.50), (-0.50, 0.08, 0.17), 20, target=800); p.inside(b, copy(b, T(0.95, 0.12, 0.05)), copy(b, T(0.45, -0.12, 0.10)), bx((0.4, 0.3, 0.26), (0.1, 0.25, 0.30), 'card', (12, 20, 30), b=0.004)); return dict(budget=7500, ao=0.4)


LIB['lidp'] = dict(color='#1f2321', rough=0.55, dirt=D_(0.8, 0.05, 0.55, '#5a4f3a'), wear=dict(color='#4a4c48', rough=0.7, r=0.006, k=0.4), mottle=0.2)


def slab(a, b, x0, x1, th, look_):
    """a plate across x between two (y, z) points"""
    a, b = Vector((0, *a)), Vector((0, *b)); d = b - a; ang = math.degrees(math.atan2(d.z, d.y)); o = bx((x1 - x0, d.length + th * 0.9, th), (0, 0, 0), look_, b=min(0.004, th * 0.3)); return apply(o, T((x0 + x1) / 2, (a.y + b.y) / 2, (a.z + b.z) / 2) @ R(ang, 0, 0))


@prop
def streetlight(p):
    g = L('pole'); p.add(lt([(0.0, 0.0), (0.285, 0.0), (0.285, 0.10), (0.262, 0.30), (0.25, 0.315), (0.0, 0.315)], (0, 0, 0), 'concrete', n=16, angle=30)); p.add(bx((0.30, 0.30, 0.022), (0, 0, 0.326), 'rusty', b=0.003), [lt([(0, 0), (0.024, 0), (0.024, 0.018), (0.012, 0.019), (0.012, 0.045), (0, 0.046)], (x, y, 0.337), 'rusty', n=6) for x in (-0.115, 0.115) for y in (-0.115, 0.115)])
    pts = [(0, 0, 0.33), (0, 0, 2.5), (0, 0, 5.0), (0, 0, 7.05)]; p.add(tube(pts, [0.098, 0.088, 0.077, 0.066], g, 14, caps=False)); arm = curve([(0, 0.0, 7.02), (0, -0.04, 7.42), (0, -0.28, 7.72), (0, -0.85, 7.92), (0, -1.55, 8.0)], 5); p.add(tube(arm, [0.052 - 0.018 * i / (len(arm) - 1) for i in range(len(arm))], g, 10), lt([(0.085, 0), (0.085, 0.05), (0.06, 0.075), (0.0, 0.08)], (0, 0, 7.02), g, n=14))
    p.add(bb((-0.05, -0.108, 0.62), (0.05, -0.085, 0.86), g, b=0.004), lt([(0, 0), (0.008, 0), (0.007, 0.006), (0, 0.007)], (0, -0.108, 0.84), 'steel', (90, 0, 0), 6), bb((0.085, -0.04, 1.95), (0.17, 0.04, 2.2), g, b=0.004) if 0 else None, sticker('polenum', 0.07, 0.07, (0, -0.1003, 1.6)))
    hd = loft([(-1.42, 8.0, 0.09, 0.08), (-1.55, 8.01, 0.17, 0.11), (-1.75, 8.015, 0.26, 0.15), (-2.02, 8.01, 0.31, 0.165), (-2.22, 8.0, 0.27, 0.13), (-2.33, 7.985, 0.14, 0.07)], L('lamphead'), 18, 2.3); p.add(hd, cy(0.022, 0.05, (0, -1.68, 8.105), 'black', n=10))
    ln = lt([(0.128, 0.030), (0.124, 0.0), (0.108, -0.035), (0.075, -0.062), (0.035, -0.075), (0, -0.078)], (0, 0, 0), look_of('lens_', color='#b9b39a', rough=0.18, dirt=D_(0.5, 0.05, 0.5, '#6b5f42')), n=18); apply(ln, T(0, -2.05, 7.952) @ S(1.0, 1.22, 1)); p.part('lamp', (0, -2.05, 7.93), None, 0, ln); p.glow['lamp'] = dict(keep=True); return dict(budget=1700, ao=0.5, small={'pole': 1.0})


LIB['pole'] = dict(LIB['galv'], color='#7c807e', rust=dict(k=0.30, scale=5), ground=dict(color='#5a3a24', k=0.55, h=0.9), streak=dict(color='#5a4430', k=0.35)); LIB['lamphead'] = dict(LIB['galv'], color='#8e908c')


@prop
def fence_wood(p):
    w = L('fence'); r = random.Random(12); x = -1.2; n = 16; e = 2.4 / n
    for i in range(n):
        h = 1.78 + r.uniform(-0.035, 0.03) - (0.10 if r.random() < 0.06 else 0); c = 0.028; q = plate([(-e / 2 + 0.004, 0.03 + r.uniform(0, 0.03)), (e / 2 - 0.004, 0.03 + r.uniform(0, 0.03)), (e / 2 - 0.004, h - c), (e / 2 - 0.004 - c, h), (-e / 2 + 0.004 + c, h), (-e / 2 + 0.004, h - c)], 0.017, w, b=0.0012, seg=1, grain=2); p.add(apply(q, T(x + e * (i + 0.5), 0.030 + r.uniform(-0.002, 0.002) - 0.0, 0) @ R(r.uniform(-0.3, 0.3), r.uniform(-0.6, 0.6), 0)))
    p.add([bb((-1.2, -0.012, z), (1.2, 0.020, z + 0.085), w, b=0.003, grain=0) for z in (0.30, 0.92, 1.50)], bb((1.10, -0.075 + 0.0, 0.0), (1.19, 0.012, 1.845), w, b=0.005, grain=2), nails([(-1.2 + e * (i + 0.5) + d, 0.0395, z + 0.04) for i in range(n) for z in (0.30, 1.50) for d in (-0.035,)], 'y')); [apply(o, S(1, -1, 1)) for o in p.all()]; return dict(budget=1300, ao=0.3)


LIB['fence'] = dict(scan='weathered_planks', size=1.3, tint='#cfc4b4', rough=0.95, dirt=D_(0.8, 0.04, 0.4), ground=dict(color='#3c3a24', k=0.65, h=0.45), streak=dict(color='#2f2a22', k=0.35), mottle=0.25)


@prop
def fence_chain(p):
    g = 'galv'; p.add([tb([(x, 0, 0), (x, 0, 1.90)], 0.030 if abs(x) > 1 else 0.022, g, 12, caps=False) for x in (-1.225, 1.225)], [lt([(0.033, 0), (0.034, 0.02), (0.022, 0.032), (0, 0.036)], (x, 0, 1.90), g, n=12) for x in (-1.225, 1.225)], tb([(-1.21, 0, 1.86), (1.21, 0, 1.86)], 0.021, g, 10, caps=False), [tb([(x, 0, z - 0.018), (x, 0, z + 0.018)], 0.034, g, 12) for x in (-1.225, 1.225) for z in (0.25, 0.95, 1.65)])
    me = sheet(lambda u, v: (-1.2 + 2.4 * u, 0.012 * math.sin(u * 7) * math.sin(v * 5 + 1), 0.03 + 1.82 * v), 10, 6, bpy.data.materials.new('chainlink'), (2.4, 1.82)); uv = me.data.uv_layers['src'].data
    for l in me.data.loops: c = me.data.vertices[l.vertex_index].co; uv[l.index].uv = (c.x / 0.30, c.z / 0.30)
    p.glass('body', me); chain(); return dict(res=512, budget=1500)


def chain():
    """woven wire: a tile of 30 cm with alpha"""
    n = 512; k = 5; y, x = np.mgrid[0:n, 0:n] / n * k; best = np.full((n, n), 9.0); hz = np.zeros((n, n)); ang = np.zeros((n, n))
    for s in (1, -1):
        d = (x + s * y + 0.5) % 1.0 - 0.5; dd = np.abs(d) / math.sqrt(2) / k * 0.30; over = np.cos((x - s * y) * math.pi) * s; h = np.sqrt(np.clip(0.0022 ** 2 - dd ** 2, 0, None)); m = (h > 0) & ((over > 0) | (hz == 0)); hz = np.where(m, h, hz); best = np.minimum(best, dd); ang = np.where(m, np.sign(d) * s * dd / 0.0022, ang); 
        if s == 1: dir_ = np.zeros((n, n, 2)); 
        dir_[m] = np.array([1, s]) / math.sqrt(2) * 1.0
    a = np.clip((0.0024 - best) / 0.0004, 0, 1); rn = np.random.default_rng(1).random((n, n)); from PIL import ImageFilter
    rust = np.asarray(Image.fromarray((np.random.default_rng(4).random((32, 32)) * 255).astype(np.uint8)).resize((n, n), Image.BICUBIC), np.float32) / 255; rk = np.clip((rust - 0.52) * 5, 0, 1)[..., None]; col = np.array([0.50, 0.51, 0.51]) * (0.82 + 0.25 * rn[..., None]); col = col * (1 - rk) + np.array([0.33, 0.19, 0.11]) * (0.7 + 0.5 * rn[..., None]) * rk
    w = WORK; A = os.path.join(w, 'chainlink_a.png'); Image.fromarray((np.dstack([col, a]) * 255).clip(0, 255).astype(np.uint8), 'RGBA').save(A); t = ang * 0.9; nx = t * dir_[..., 0]; ny = t * dir_[..., 1]; nz = np.sqrt(np.clip(1 - nx ** 2 - ny ** 2, 0.05, 1)); Nn = os.path.join(w, 'chainlink_n.png'); Image.fromarray((np.dstack([nx * 0.5 + 0.5, ny * 0.5 + 0.5, nz * 0.5 + 0.5]) * 255).clip(0, 255).astype(np.uint8)).save(Nn); Rr = os.path.join(w, 'chainlink_r.png'); Image.fromarray((np.dstack([np.ones((n, n)), 0.45 + 0.45 * rk[..., 0], 0.8 * (1 - rk[..., 0])]) * 255).astype(np.uint8)).save(Rr); ship_maps('chainlink', A, Nn, Rr, alpha=True); material('chainlink', alpha='scissor', two_sided=True)


@prop
def hydrant(p): p.add(scan_in('fire_hydrant', (None, None, 0.83), keep=['_aged'], target=4600)); return dict(ao=0.2)


@prop
def mailbox(p):
    w = L('greywood'); m = L('mailgrey'); p.add(bb((-0.045, -0.02, 0.0), (0.045, 0.07, 1.06), w, b=0.005, grain=2), bb((-0.045, -0.20, 0.99), (0.045, 0.22, 1.045), w, b=0.004, grain=1), apply(bx((0.05, 0.36, 0.045), (0, 0, 0), w, b=0.003, grain=1), T(0, -0.10, 0.88) @ R(-42, 0, 0)))
    n = 14; arch = [(-0.080, 1.05)] + [(0.080 * math.cos(a), 1.165 + 0.085 * math.sin(a)) for a in np.linspace(math.pi, 0, n)] + [(0.080, 1.05)]
    def shell(y0, y1, k=1.0, th=0.0): return sheet(lambda u, v: (arch[round(u * (len(arch) - 1))][0] * k, y0 + (y1 - y0) * v, 1.05 + (arch[round(u * (len(arch) - 1))][1] - 1.05) * k), len(arch) - 1, 4, m, (0.4, 0.5), thick=0.003)
    p.add(shell(-0.236, 0.235), bb((-0.080, -0.236, 1.046), (0.080, 0.235, 1.052), m, b=0.001), plate(arch, 0.006, m, b=0.001, at=(0, 0.238, 0)), [shell(y, y + 0.008, 1.025) for y in (-0.232, 0.225)], bb((0.0805, -0.10, 1.115), (0.083, 0.06, 1.145), 'white', b=0) if 0 else sticker_side())
    d = plate([(x * 1.03, 1.05 + (z - 1.05) * 1.03) for x, z in arch], 0.008, m, b=0.002); p.part('door', (0, -0.243, 1.05), 'x', 98, apply(d, T(0, -0.244, 0)), [bb((-0.012, -0.262, 1.222), (0.012, -0.244, 1.236), m, b=0.002)], sheet(lambda u, v: (arch[round(u * (len(arch) - 1))][0] * 1.03, -0.241 + 0.018 * v, 1.05 + (arch[round(u * (len(arch) - 1))][1] - 1.05) * 1.03), len(arch) - 1, 1, m, (0.4, 0.02), thick=0.002))
    p.part('flag', (0.086, 0.06, 1.13), 'x', -90, plate([(-0.10, 1.118), (0.068, 1.118), (0.068, 1.140), (-0.045, 1.140), (-0.045, 1.196), (-0.10, 1.196)], 0.004, L('red'), b=0.0008, rot=(0, 0, 90), at=(0.086, 0, 0)), lt([(0, 0), (0.010, 0), (0.009, 0.004), (0, 0.005)], (0.088, 0.06, 1.129), 'steel', (0, 90, 0), 10)); p.inside([bx((0.10, 0.20, 0.003), (0.0, -0.08 + i * 0.015, 1.056 + i * 0.004), ('paper', 'cream', 'paper')[i], (0, 0, i * 9 - 7), b=0) for i in range(3)], sticker('news', 0.13, 0.17, (0, -0.08, 1.0675), (-90, 0, 4))); return dict(res=512, budget=2200, ao=0.12)


def sticker_side(): return apply(sticker('exit', 0.12, 0.05, (0, 0, 0)), T(-0.0808, 0.03, 1.125) @ R(0, 0, -90))


LIB['mailgrey'] = dict(color='#6e7274', rough=0.5, metal=0.4, wear=dict(color='#9a9a98', rough=0.45, metal=0.9, r=0.003, k=0.4), dirt=D_(0.7, 0.03, 0.4), rust=dict(k=0.24, scale=12))


@prop
def utility_pole(p):
    w = L('polewood'); st = 'galv'; p.add(tube([(0, 0, 0), (0.01, 0, 3), (-0.01, 0.01, 6.5), (0, 0, 9.30)], [0.155, 0.143, 0.125, 0.108], w, 14), lt([(0.112, 0), (0.108, 0.02), (0, 0.035)], (0, 0, 9.29), st, n=12))
    for z, y in ((8.95, -0.135), (8.15, -0.140)): L_ = 1.2 if z > 8.5 else 0.95; p.add(bb((-L_, y - 0.05, z - 0.06), (L_, y + 0.045, z + 0.06), L('greywood'), b=0.006, grain=0), [tb([(s * 0.62, y - 0.045, z - 0.02), (s * 0.03, y - 0.03, z - 0.62)], 0.014, st, 6) for s in (1, -1)], [lt([(0.0, 0), (0.016, 0), (0.016, 0.10), (0.042, 0.105), (0.050, 0.13), (0.034, 0.145), (0.052, 0.165), (0.044, 0.19), (0.030, 0.20), (0.034, 0.235), (0.020, 0.25), (0, 0.252)], (x, y, z + 0.055), look_of('insul', color='#3f5a4e', rough=0.12, dirt=D_(0.6, 0.02, 0.5, '#5a4d3a')), n=12) for x in ((-L_ + 0.08, -0.45, 0.45, L_ - 0.08))], cy(0.012, 0.36, (0, y + 0.10, z), st, (90, 0, 0), 8))
    can = [lt([(0, 0), (0.18, 0), (0.205, 0.015), (0.21, 0.03), (0.21, 0.66), (0.225, 0.67), (0.225, 0.70), (0.19, 0.735), (0, 0.76)], (0.0, 0.42, 6.55), L('office'), n=20)] + [bb((-0.03, 0.10, z), (0.03, 0.24, z + 0.06), st, b=0.003) for z in (6.7, 7.1)] + [lt([(0, 0), (0.03, 0), (0.04, 0.02), (0.022, 0.035), (0.036, 0.055), (0.020, 0.07), (0.032, 0.09), (0.018, 0.12), (0, 0.13)], (x, 0.42 + dy, 7.29), 'cream', n=10) for x, dy in ((-0.09, 0.0), (0.09, 0.0))] + [lt([(0, 0), (0.028, 0), (0.034, 0.02), (0.02, 0.04), (0, 0.05)], (x, 0.205, 7.05), 'cream', (90, 0, 0), 10) for x in (-0.07, 0, 0.07)]; p.add(can, sticker('danger', 0.16, 0.12, (0, 0.2085, 6.85)))
    p.add([tb(curve([(x * 0.6, 0.42, 7.41), (x * 1.6, 0.2, 7.9), (x * 3.5, -0.1, 8.25)], 4), 0.006, 'black', 5) for x in (-0.14, 0.14)], tb([(0.115, 0.09, 0.15), (0.105, 0.088, 3.0), (0.09, 0.08, 6.6)], 0.008, 'steel', 5), tb([(-0.15, -0.02, 0.0), (-0.148, -0.02, 2.6)], 0.025, 'galv', 8), sticker('danger', 0.17, 0.13, (0, -0.1525, 1.95)), [bb((-0.045, -0.150, 1.55 + i * 0.05), (0.045, -0.146, 1.59 + i * 0.05), 'steel', b=0) for i in range(2)], [tb([(s * 0.12, -0.0, z), (s * 0.24, -0.0, z), (s * 0.24, 0.0, z + 0.02)], 0.009, 'rusty', 6) for i, z in enumerate(np.arange(2.9, 6.3, 0.42)) for s in ((1 if i % 2 else -1),)]); return dict(budget=3800, ao=0.5)


LIB['polewood'] = dict(scan='weathered_planks', size=1.6, tint='#9a8672', rough=0.95, dirt=D_(0.8, 0.06, 0.4), ground=dict(color='#2f2a1c', k=0.7, h=1.2), streak=dict(color='#241d16', k=0.45), mottle=0.3)


@prop
def bench(p):
    w = L('benchwood'); ir = 'iron'
    for x in (-0.78, 0.78):
        leg = curve([(x, -0.27, 0.0), (x, -0.26, 0.10), (x, -0.235, 0.36), (x, -0.20, 0.41), (x, 0.05, 0.39), (x, 0.13, 0.40), (x, 0.20, 0.60), (x, 0.265, 0.84)], 4); back = curve([(x, 0.13, 0.39), (x, 0.17, 0.22), (x, 0.26, 0.0)], 4); arm = curve([(x, -0.225, 0.40), (x, -0.27, 0.52), (x, -0.24, 0.62), (x, -0.05, 0.63), (x, 0.205, 0.635)], 4); prof = [(0.022, 0.012), (-0.022, 0.012), (-0.022, -0.012), (0.022, -0.012)]; p.add([tube(q, 1.0, L(ir), profile=prof, b=0.003, up=(0, 0, 1) if q is arm else (0, 1, 0)) for q in (leg, back, arm)], [bx((0.05, 0.08, 0.012), (x, y, 0.006), ir, b=0.002) for y in (-0.27, 0.255)])
    p.add([bx((1.80, 0.082, 0.034), (0, -0.205 + i * 0.094, 0.432 - 0.006 * i), w, b=0.006, grain=0) for i in range(4)], [apply(bx((1.80, 0.030, 0.088), (0, 0, 0), w, b=0.006, grain=0), T(0, 0.155 + i * 0.030, 0.545 + i * 0.115) @ R(-15, 0, 0)) for i in range(3)], tb([(-0.78, 0.03, 0.19), (0.78, 0.03, 0.19)], 0.010, ir, 8) if 0 else None, [lt([(0, 0), (0.008, 0), (0.006, 0.004), (0, 0.005)], (x, -0.205 + i * 0.094, 0.449 - 0.006 * i), 'steel', n=8) for x in (-0.78, 0.78) for i in range(4)]); return dict(budget=2800)


LIB['benchwood'] = dict(scan='rough_wood', size=1.0, color='#5a4632', rough=0.8, wear=dict(color='#a08a6c', rough=0.95, r=0.006, k=0.6, spots=0.12), dirt=D_(0.8, 0.04, 0.4), mottle=0.2)


@prop
def tire_pile(p):
    t = scan_in('old_tyre', (0.62, None, 0.62), target=1000); lo, hi = bounds(t); apply(t, T(0, 0, -0.31)); r = random.Random(4); w = (hi - lo).y
    lay = lambda x, y, z, a, tilt=0, ax=0: copy(t, T(x, y, z) @ R(tilt * math.cos(ax), tilt * math.sin(ax), a) @ R(90, 0, 0)); p.add(lay(-0.36, 0.28, w / 2 + 0.01, 10), lay(-0.34, 0.27, w * 1.5 + 0.01, 70), lay(-0.37, 0.30, w * 2.5 + 0.01, 160), lay(0.36, 0.24, w / 2 + 0.01, 200), lay(0.34, 0.20, w * 1.5 + 0.015, 30, 4), lay(0.02, -0.34, w / 2 + 0.01, 90), copy(t, T(0.05, -0.02, 0.33) @ R(-24, 0, 6)), lay(0.12, 0.05, w * 2.9 + 0.07, 60, 16, 1.0)); bpy.data.objects.remove(t); return dict(budget=7000, ao=0.3)


@prop
def trash_bags(p):
    b = scan_in('trashbag', (0.56, 0.52, 0.55), target=1050); q = [copy(b, T(x, y, z) @ R(tx, ty, a) @ S(k)) for x, y, z, a, k, tx, ty in ((-0.31, 0.22, 0, 20, 1.0, 0, 0), (0.27, 0.24, 0, 140, 1.05, 0, 0), (-0.02, -0.26, 0, 250, 1.0, 0, 0), (0.02, 0.10, 0.13, 80, 0.92, 6, -4), (-0.36, -0.28, 0, 310, 0.72, 8, 0))]; bpy.data.objects.remove(b); p.add(q, apply(bx((0.40, 0.28, 0.02), (0, 0, 0), 'card', b=0.003), T(0.33, -0.33, 0.015) @ R(0, 3, 24)), tin('chili', (0.42, -0.16, 0.037), rot=(90, 0, 30)), tin('peas', (0.20, -0.47, 0.037), rot=(90, 0, 100)), bottle((-0.12, -0.50, 0.036), 0.034, 0.24, '#2f4020', rot=(0, 90, 40)), sticker('news', 0.26, 0.32, (0.42, -0.06, 0.004), (-90, 0, 40))); return dict(budget=5200, ao=0.3)


@prop
def gas_pump(p):
    w, rd, bk = L('pumpw'), L('pumpr'), 'black'; p.add(bx((0.95, 0.60, 0.14), (0, 0, 0.07), 'concrete', b=0.012), bb((-0.36, -0.215, 0.14), (0.36, 0.215, 1.50), w, b=0.012, seg=2), bb((-0.42, -0.255, 1.50), (0.42, 0.255, 1.80), rd, b=0.018, seg=2), [bb((s * 0.355 - 0.02, -0.225, 0.14), (s * 0.355 + 0.02, 0.225, 1.50), 'steel', b=0.004) for s in (1, -1)])
    for f in (-1, 1):
        q = [bb((-0.29, -0.226, 1.02), (0.29, -0.212, 1.40), bk, b=0.006), bb((-0.25, -0.2275, 1.21), (0.25, -0.222, 1.37), look_of('lcdp', color='#2a3328', rough=0.08, dirt=D_(0.5, 0.05, 0.6, '#5a5244')), b=0), [bx((0.13, 0.012, 0.07), (x, -0.232, 1.105), k, b=0.004) for x, k in ((-0.18, 'cream'), (0.0, 'yellow'), (0.18, 'red'))], bb((-0.29, -0.222, 0.26), (0.29, -0.212, 0.92), w, b=0.003), louvres_(-0.2, 0.2, 0.32, -0.223), sticker('caution', 0.16, 0.13, (0.17, -0.2228, 0.80)), sticker('grade', 0.32, 0.16, (-0.09, -0.2228, 0.66)), sticker('readout', 0.48, 0.17, (0, -0.2300, 1.293))]; [apply(o, R(0, 0, 0 if f < 0 else 180)) for o in flat(q)]; p.add(q)
    pl(); s = [sticker('exit', 0.01, 0.01, (0, 0, 0))] if 0 else []; p.add(sign_('REGULAR'), s)
    for s in (1, -1):                                            # holster, nozzle and hose on each side
        x = s * 0.375; nz = [tb([(x + s * 0.03, -0.06, 0.96), (x + s * 0.034, 0.02, 1.10), (x + s * 0.034, 0.06, 1.13)], [0.018, 0.020, 0.018], bk, 8), tb([(x + s * 0.030, -0.06, 0.965), (x + s * 0.020, -0.075, 0.88), (x + s * 0.012, -0.075, 0.82)], [0.013, 0.012, 0.011], 'steel', 8), tb(bend([(x + s * 0.034, -0.03, 1.02), (x + s * 0.036, 0.045, 0.98), (x + s * 0.036, 0.085, 1.10)], 0.02), 0.005, 'steel', 6), bb((min(x, x + s * 0.03), -0.12, 0.76), (max(x, x + s * 0.03), 0.0, 0.98), bk, b=0.006)]; hose = curve([(x + s * 0.034, 0.065, 1.13), (x + s * 0.066, 0.14, 1.04), (x + s * 0.080, 0.19, 0.55), (x + s * 0.082, 0.13, 0.33), (x + s * 0.075, 0.05, 0.40), (x + s * 0.045, 0.06, 0.95), (x + s * 0.030, 0.10, 1.40), (x + s * 0.0, 0.12, 1.53)], 5); p.add(nz, tb(hose, 0.0135, 'rubber', 7))
    return dict(budget=5500)


def louvres_(x0, x1, z, y): return [bb((x0, y - 0.0015, z + i * 0.022), (x1, y + 0.002, z + i * 0.022 + 0.010), 'dark', b=0) for i in range(8)]


def sign_(t): return [bb((-0.36, s * 0.2565 - 0.0015, 1.55), (0.36, s * 0.2565 + 0.0015, 1.75), 'cream', b=0.001) for s in (1, -1)] + [apply(sticker('coffee', 0.0001, 0.0001, (0, 0, 0)), T(0, 0, 1.6)) if 0 else None] + [apply(sticker('fuel', 0.62, 0.19, (0, -0.2585, 1.65)), R(0, 0, a)) for a in (0, 180)]


LIB['pumpw'] = dict(LIB['enamel'], color='#c4bfae', rust=dict(k=0.26, scale=7), ground=dict(color='#4a3a28', k=0.6, h=0.45)); LIB['pumpr'] = dict(LIB['red'], color='#7d2c20', rust=dict(k=0.18, scale=8), mottle=0.15)


@prop
def road_barrier(p):
    prof = [(-0.31, 0.0), (0.31, 0.0), (0.31, 0.075), (0.155, 0.255), (0.095, 0.80), (0.085, 0.81), (-0.085, 0.81), (-0.095, 0.80), (-0.155, 0.255), (-0.31, 0.075)]; o = plate(prof, 2.98, L('barrier'), b=0.014, seg=2, angle=20); bm = bmesh.new(); bm.from_mesh(o.data); bmesh.ops.subdivide_edges(bm, edges=[e for e in bm.edges if abs(e.verts[0].co.y - e.verts[1].co.y) > 1], cuts=24); bm.to_mesh(o.data); bm.free(); apply(o, R(0, 0, 90)); r = random.Random(6)
    for v in o.data.vertices:
        q = v.co; k = noise.noise(q * 3.1) + 0.6 * noise.noise(q * 9); edge = min(1, max(0, (abs(q.y) + 0.0) * 0 + (1 if q.z > 0.76 or abs(q.y) > 0.28 else 0))); q += Vector((0, -math.copysign(1, q.y) if abs(q.y) > 0.02 else 0, -1 if q.z > 0.4 else 0)) * max(0, k - 0.25) * 0.035 * edge
    smooth(o, 40); p.add(o, [bb((x - 0.14, -0.30, 0.0), (x + 0.14, 0.30, 0.05), 'dark', b=0) for x in (-0.8, 0.8)] if 0 else None, [tb(arc_and(x, -0.02, 0.808, 0.05, 0.0), 0.008, 'rusty', 6) for x in (-0.75, 0.75)], [apply(sticker('caution', 0.42, 0.13, (0, 0, 0)), T(x, -0.1285, 0.52) @ R(-6.2, 0, 0)) for x in (-0.6, 0.6)], [bb((s * 1.485 - 0.012, -0.03, z), (s * 1.485 + 0.005, 0.03, z + 0.05), 'rusty', b=0.002) for s in (1, -1) for z in (0.25, 0.6)]); return dict(budget=2400, ao=0.35)


LIB['barrier'] = dict(LIB['concrete'], wear=dict(color='#8f897c', rough=0.98, r=0.018, k=0.55), streak=dict(color='#3a352b', k=0.6), ground=dict(color='#3f3526', k=0.7, h=0.30))


@prop
def sandbags(p):
    r = random.Random(11); c = L('sack'); z = 0.0
    for row in range(5):
        n = 4 if row % 2 == 0 else 3; w = 0.42; deep = (2 if row < 2 else 1); d = 0.32 if deep == 2 else 0.36
        for i in range(n):
            for k in range(deep):
                x = (i - (n - 1) / 2) * 0.385 + r.uniform(-0.012, 0.012); y = (k - (deep - 1) / 2) * 0.27 + r.uniform(-0.012, 0.012); q = pillow((w * r.uniform(0.96, 1.05), d, 0.165), (0, 0, 0), c, puff=0.36, crease=0.013, n=8, seed=row * 7 + i * 3 + k, power=4.5); apply(q, T(x, y, z + 0.082) @ R(r.uniform(-3, 3), r.uniform(-4, 4), r.uniform(-6, 6))); p.add(q)
                for v in q.data.vertices: v.co.z = max(v.co.z, 0.004)
                p.add(apply(crumple((0, 0, 0), 0.05, 0.09, 0.05, c, i, 5), T(x + 0.215, y, z + 0.055)) if r.random() < 0.6 and i == n - 1 else None)
        z += 0.128
    return dict(budget=8000, ao=0.25)


def stones(r):
    """round river stones"""
    out = []; look_ = look_of('riverstone', scan='rock_face_03', size=0.55, tint='#b8b2a6', rough=0.95, dirt=D_(0.7, 0.04, 0.5, '#1a1612'), mottle=0.3)
    for i in range(4):
        bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=3, radius=0.10); o = bpy.context.object; o.data.materials.append(look_); seed = Vector((i * 7.3, i * 2.1, 0))
        for v in o.data.vertices: n_ = v.co.normalized(); q = Vector((abs(n_.x) ** 0.8 * math.copysign(1, n_.x), abs(n_.y) ** 0.85 * math.copysign(1, n_.y), abs(n_.z) ** 0.8 * math.copysign(1, n_.z))); v.co = q * 0.10 * (1 + 0.24 * noise.noise(n_ * 1.6 + seed) + 0.07 * noise.noise(n_ * 4.5 + seed)); v.co.z *= 0.72
        decimate(o, 300); box_uv(o); smooth(o, 55); out.append(o)
    return out


@prop
def campfire(p):
    r = random.Random(9); ss = stones(r)
    for i in range(11): a = math.tau * i / 11 + r.uniform(-0.05, 0.05); k = r.uniform(0.85, 1.25); q = copy(ss[i % len(ss)], T(math.cos(a) * 0.385, math.sin(a) * 0.385, -0.02) @ R(r.uniform(-20, 20), r.uniform(-20, 20), r.uniform(0, 360)) @ S(k, k * r.uniform(0.8, 1.1), k * r.uniform(0.8, 1.1))); lo, hi = bounds(q); apply(q, T(0, 0, -lo.z - 0.015)); p.add(q)
    [bpy.data.objects.remove(o) for o in ss]; p.add(sheet(lambda u, v: ((v * 0.36) * math.cos(u * math.tau), (v * 0.36) * math.sin(u * math.tau), 0.035 * (1 - v) + 0.012 * noise.noise(Vector((math.cos(u * math.tau) * v * 7, math.sin(u * math.tau) * v * 7, 0))) + 0.004), 20, 6, L('ash'), (1, 0.4)))
    for i in range(7): a = math.tau * i / 7 + 0.3; ln = r.uniform(0.40, 0.46); path = [(math.cos(a) * 0.26, math.sin(a) * 0.26, 0.02), (math.cos(a) * 0.13 + 0.01, math.sin(a) * 0.13, ln * 0.5), (-math.cos(a) * 0.012, -math.sin(a) * 0.012, ln - 0.03)]; o = tube(curve(path, 4), [0.030 - 0.0012 * k for k in range(9)], L('charwood'), 8); wobble(o, 0.010, 22, i * 2.1); p.add(o)
    p.add([tb([(r.uniform(-0.2, 0.2), r.uniform(-0.2, 0.2), 0.035) for _ in range(2)], 0.012, L('char'), 6) for _ in range(6)]); em = [wobble(bx((0.05, 0.045, 0.035), (r.uniform(-0.09, 0.09), r.uniform(-0.09, 0.09), 0.045), look_of('ember', color='#5a1c08', rough=1.0), (r.uniform(0, 40), r.uniform(0, 40), r.uniform(0, 90)), b=0.008), 0.01, 30, i) for i in range(9)]; p.part('embers', (0, 0, 0.045), None, 0, em); p.glow['embers'] = dict(keep=True, emission='#ff5a14', energy=1.6); return dict(res=512, budget=5200, ao=0.2)


LIB['charwood'] = dict(scan='bark_brown_02', size=0.5, tint='#5a4a40', rough=1.0, dirt=dict(color='#0d0b0a', k=0.95, dist=0.12, haze=0.8)) if 0 else dict(scan='rough_wood', size=0.4, tint='#4a3a2c', rough=1.0, dirt=dict(color='#0d0b0a', k=0.95, dist=0.12, haze=0.85), mottle=0.4)


@prop
def rain_collector(p):
    w = L('timber'); st = 'steel'; p.add([bb((sx * 0.45 - 0.035, sy * 0.45 - 0.035, 0.0), (sx * 0.45 + 0.035, sy * 0.45 + 0.035, 1.52), w, b=0.004, grain=2) for sx in (1, -1) for sy in (1, -1)], [bb((-0.485, s * 0.45 - 0.05 if s > 0 else -0.50, z), (0.485, -0.40 if s < 0 else 0.485, z + 0.075), w, b=0.004, grain=0) if 0 else bb((-0.48, s * 0.41 - 0.014, z), (0.48, s * 0.41 + 0.014, z + 0.075), w, b=0.003, grain=0) for s in (1, -1) for z in (0.26, 1.40)], [bb((s * 0.41 - 0.014, -0.44, z), (s * 0.41 + 0.014, 0.44, z + 0.075), w, b=0.003, grain=1) for s in (1, -1) for z in (0.26, 1.40)], [bb((-0.44, -0.44 + i * 0.147, 0.335), (0.44, -0.44 + i * 0.147 + 0.138, 0.360), w, b=0.003, grain=0) for i in range(6)])
    p.add(dullscan(scan_in('Barrel_02', (None, None, 0.80), (0, 0, 0.36), 0, target=2200)), tb([(0, -0.235, 0.47), (0, -0.30, 0.47)], 0.012, 'brass', 8), tb([(0, -0.29, 0.47), (0, -0.295, 0.43)], 0.010, 'brass', 8), bx((0.045, 0.008, 0.012), (0, -0.275, 0.492), 'red', b=0.002))
    c = drape(L('canvas'), (1.06, 1.06), (0, 0, 1.60), [], 26, 45, 0, thick=0.004, stiff=5, pins=lambda v: abs(v.x) > 0.47 and abs(v.y) > 0.47, mass=0.5)
    for v in c.data.vertices: v.co.z = max(v.co.z, 1.17 + 0.6 * max(0, math.hypot(v.co.x, v.co.y) - 0.12)); v.co.x = max(-0.495, min(0.495, v.co.x)); v.co.y = max(-0.495, min(0.495, v.co.y))
    p.add(c, [cy(0.006, 0.05, (sx * 0.45, sy * 0.45, 1.54), st, n=6) for sx in (1, -1) for sy in (1, -1)]); return dict(budget=6000, ao=0.3)


@prop
def sleeping_bag(p):
    a = pillow((0.74, 1.92, 0.20), (0, -0.04, 0.09), L('bagout'), puff=0.30, crease=0.018, n=26, seed=3, power=5)
    for v in a.data.vertices: v.co.z = max(0.004, v.co.z + 0.008 * math.sin(v.co.y * 34) * (1 if v.co.z > 0.09 else 0)); v.co.x *= 1 - 0.16 * max(0, -v.co.y - 0.2)
    fl = sheet(lambda u, v: (0.02 + (u - 0.5) * 0.60 - 0.10 * v, 0.30 + v * 0.42, 0.185 + 0.018 * math.sin(v * math.pi) + 0.006 * noise.noise(Vector((u * 6, v * 6, 2)))), 12, 8, L('baglin'), (0.6, 0.42), thick=0.012); p.add(a, fl, pillow((0.50, 0.30, 0.12), (0.02, 0.79, 0.15), L('plaid'), (4, 0, 6), puff=0.42, crease=0.02, n=14, seed=6), tb([(-0.345 + 0.0, 0.62, 0.095), (-0.366, 0.0, 0.10), (-0.335, -0.70, 0.095)], 0.005, 'brass', 5), sheet(lambda u, v: ((u - 0.5) * 0.76, (v - 0.5) * 2.0, 0.014 + 0.004 * math.sin(v * 60)), 4, 40, L('matgrey'), (0.76, 2.0), thick=0.010)); return dict(budget=5200, ao=0.2)


LIB['bagout'] = dict(scan='denim_fabric', size=0.5, color='#4a5334', rough=0.8, dirt=D_(0.7, 0.05, 0.45)); LIB['baglin'] = dict(scan='terry_cloth', size=0.4, color='#8a4a2a', rough=1.0, dirt=D_(0.7, 0.05, 0.4)); LIB['matgrey'] = dict(color='#4a5560', rough=0.95, dirt=D_(0.8, 0.04, 0.5))


@prop
def traffic_cone(p):
    o = 'orange'; p.add(bx((0.36, 0.36, 0.030), (0, 0, 0.015), 'rubber', b=0.010, seg=2), lt([(0.150, 0.028), (0.146, 0.045), (0.128, 0.052), (0.120, 0.075), (0.092, 0.30), (0.0945, 0.302), (0.074, 0.46), (0.0715, 0.462), (0.033, 0.70), (0.030, 0.714), (0.022, 0.715), (0.020, 0.69), (0.0, 0.66)], (0, 0, 0), o, n=26, angle=28)); q = lt([(0.0945, 0.304), (0.0748, 0.458)], (0, 0, 0), L('reflect'), n=26); apply(q, S(1.004, 1.004, 1)); p.add(q); return dict(res=512, budget=900, ao=0.12)


LIB['reflect'] = dict(color='#b9b7ad', rough=0.35, dirt=D_(0.8, 0.03, 0.6), wear=dict(color='#8a5a40', rough=0.7, r=0.004, k=0.5, spots=0.2))


@prop
def pallet(p):
    w = L('timber'); r = random.Random(8); e = 1.0 / 7; p.add([bb((-0.6 + r.uniform(0, 0.006), -0.5 + i * e + 0.012, 0.122), (0.6 - r.uniform(0, 0.006), -0.5 + (i + 1) * e - 0.012 + (0.006 if i in (0, 6) else 0), 0.142 + r.uniform(-0.001, 0.002)), w, b=0.002, grain=0) for i in range(7)], [bb((x - 0.05, -0.5, 0.100), (x + 0.05, 0.5, 0.122), w, b=0.002, grain=1) for x in (-0.545, 0, 0.545)], [bb((x - 0.05, y - 0.05, 0.020), (x + 0.05, y + 0.05, 0.100), w, b=0.003, grain=1) for x in (-0.545, 0, 0.545) for y in (-0.445, 0, 0.445)], [bb((x - 0.05, -0.5, 0.0), (x + 0.05, 0.5, 0.020), w, b=0.002, grain=1) for x in (-0.545, 0, 0.545)], nails([(x + d, -0.5 + (i + 0.5) * e, 0.1425) for x in (-0.545, 0, 0.545) for i in range(7) for d in (-0.02, 0.02)], 'z')); return dict(budget=1900, ao=0.12)


if __name__ == '__main__': run(sys.argv[1:])
