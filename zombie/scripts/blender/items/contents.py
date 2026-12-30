"""What is in cans, jars and bowls: fine meshes of the food's surface, its level at z = 0 inside a circle of radius R, and the
thin skin (`cap`) their detail is baked onto."""
from shapes import *
from mathutils.bvhtree import BVHTree


def dots(R, n, d, seed=1, k=1.0):
    """up to n points inside R at least d apart"""
    r = random.Random(seed); P = []
    for _ in range(n * 60):
        if len(P) >= n: break
        a, q = r.random() * math.tau, R * k * math.sqrt(r.random()); x, y = q * math.cos(a), q * math.sin(a)
        if all((x - u) ** 2 + (y - v) ** 2 > d * d for u, v in P): P.append((x, y))
    return P


def coin(r, h, look, dome=0.0, n=28, wob=0.05, seed=0):
    return ball(lambda a, t: ((min(1.0, (0.5 - abs(t - 0.5)) / 0.38)) * r * (1 + wob * N3(math.cos(a) * 1.4, math.sin(a) * 1.4, seed)), (-h / 2 if t < 0.38 else h / 2 if t > 0.62 else (t - 0.5) / 0.24 * h) + dome * (1 - ((0.5 - abs(t - 0.5)) / 0.38 if t > .62 else 1) ** 2)), look, n, 16)


def chunk(sx, sy, sz, look, seed=0, sub=4, k=0.55, rough=0.10):
    o = ico(1.0, sub, look); f = lambda x: math.copysign(abs(x) ** k, x)
    for v in o.data.vertices:
        c = v.co.copy(); n = 1 + rough * noise.fractal(c * 1.7 + Vector((seed * 3.1, seed, 0)), 1.0, 2.0, 4); v.co = Vector((f(c.x) * sx * n, f(c.y) * sy * n, f(c.z) * sz * n))
    return o


def sauce(R, look, amp=0.0004, seed=0, z=0.0, n=64):
    o = sheet(lambda u, v: ((u - .5) * 2.1 * R, (v - .5) * 2.1 * R, z + amp * noise.fractal(Vector(((u - .5) * R * 260, (v - .5) * R * 260, seed)), 1.0, 2.0, 3)), n, n, look, (2.1 * R, 2.1 * R)); return o


def cap(hi, R, target=700, look=None, nr=26, na=64, z0=-0.004, rim=None, edge=0.0):
    """a skin over what lies in a circle, seen from above"""
    t = BVHTree.FromObject(hi, bpy.context.evaluated_depsgraph_get()); bm = bmesh.new(); rows = []
    def zat(x, y): h = t.ray_cast(Vector((x, y, 1.0)), Vector((0, 0, -1)))[0]; return h.z if h is not None else z0
    rows.append([bm.verts.new((0, 0, zat(0, 0)))])
    for i in range(1, nr + 1):
        r = R * (i / nr) ** 0.9; q = r if i < nr else R - 1e-4; rows.append([bm.verts.new((r * math.cos(math.tau * k / na), r * math.sin(math.tau * k / na), (zat(q * math.cos(math.tau * k / na), q * math.sin(math.tau * k / na)) if not (rim is not None and i == nr) else rim) - (edge if i == nr else 0))) for k in range(na)])
    for i in range(nr):
        A, B = rows[i], rows[i + 1]
        for k in range(na):
            f = bm.faces.new((A[0], B[k], B[(k + 1) % na]) if i == 0 else (A[k], B[k], B[(k + 1) % na], A[(k + 1) % na])); f.smooth = True
    o = new_obj('cap', bm, look); thin(o, target); box_uv(o, 1); return o


# ------------------------------------------------------------------ looks of food
def wet(name, stops, scale=60, rough=0.18, bump=0.0004, bs=300, oil=None, fleck=None, detail=5):
    def fn(g):
        c = ramp3(g, nz(g, scale, detail, 0.62), stops); R_ = g.m('ADD', rough, g.m('MULTIPLY', nz(g, scale * 2, 4), 0.12)); h = nz(g, bs, 4)
        if fleck: f = g.ramp(nz(g, fleck[1], 3, 0.6), fleck[2], fleck[2] + 0.03); c = g.mix(f, c, lin(fleck[0])); h = g.m('ADD', h, f)
        if oil: d = voro(g, oil[1]); f = g.m('MULTIPLY', g.ramp(d, 0.42, 0.36), g.ramp(nz(g, 40, 3), 0.40, 0.55)); ring = g.m('MULTIPLY', f, g.ramp(d, 0.28, 0.38)); c = g.mix(g.m('MULTIPLY', f, 0.45), c, lin(oil[0])); c = g.mix(g.m('MULTIPLY', ring, 0.5), c, lin('#3a1c08')); R_ = g.lerp(f, R_, 0.06)
        return dict(col=c, rough=R_, h=h)
    return mk(name, fn, bump=bump)


def c_beans(R):
    b = mk('bean', lambda g: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 90, 3), 0.7), g.m('MULTIPLY', nz(g, 400, 4), 0.3)), [(0.34, '#8a3c14'), (0.5, '#b4602a'), (0.66, '#cf8a4c')]), rough=0.17, h=nz(g, 700, 3)), bump=0.0003); s = wet('bsauce', [(0.35, '#7a200a'), (0.5, '#9c3210'), (0.65, '#b4481a')], 50, 0.10, 0.0006); out = [sauce(R, s, 0.0006)]; r = random.Random(3)
    for i, (x, y) in enumerate(dots(R, 150, 0.0072, 5, 0.97)):
        o = ico(1.0, 3, b); q = r.uniform(0.92, 1.12); deform(o, lambda v: Vector((v.x * 0.0072 * q, v.y * 0.0046 * q - 0.0016 * (1 - v.x * v.x) + 0.0010, v.z * 0.0042 * q))); out.append(apply(o, T(x, y, r.uniform(-0.0022, 0.0020)) @ R_(r.uniform(-28, 28), r.uniform(-28, 28), r.random() * 360)))
    return join(out)
R_ = lambda a, b, c: Euler((math.radians(a), math.radians(b), math.radians(c))).to_matrix().to_4x4()


def c_soup(R):
    s = wet('broth', [(0.34, '#a8741c'), (0.5, '#c4922e'), (0.66, '#d8ac4c')], 45, 0.07, 0.0002, oil=('#e8c468', 190), fleck=('#4c6a20', 420, 0.66)); nd = mk('noodle', lambda g: dict(col=ramp3(g, nz(g, 60, 3), [(0.35, '#d8b868'), (0.65, '#ecd698')]), rough=0.22)); ch = mk('chick', lambda g: dict(col=ramp3(g, nz(g, 1.0, 5, 0.6, stretch=(300, 90, 90)), [(0.34, '#b08a5c'), (0.5, '#d2b488'), (0.66, '#e2cfae')]), rough=0.45, h=nz(g, 1.0, 5, 0.65, stretch=(500, 120, 120))), bump=0.0008); out = [sauce(R, s, 0.0003)]; r = random.Random(9)
    for i in range(int(20 * (R / 0.035) ** 1.5)):
        a, q = r.random() * 6.3, R * 0.85 * math.sqrt(r.random()); x, y = q * math.cos(a), q * math.sin(a); h = r.random() * 6.3; P = []; z = r.uniform(-0.0010, 0.0008)
        for k in range(9): P.append((x, y, z + 0.0012 * math.sin(k * 0.9 + i))); h += r.uniform(-0.8, 0.8); x += math.cos(h) * 0.0042; y += math.sin(h) * 0.0042
        k = [q_ for q_ in P if math.hypot(q_[0], q_[1]) < R * 0.96]
        if len(k) > 3: out.append(tube(curve(k, 3), 0.00125, nd, 7))
    for i, (x, y) in enumerate(dots(R, 5 if R < 0.05 else 11, 0.015, 7, 0.8)): out.append(apply(chunk(0.0062, 0.0050, 0.0040, ch, i), T(x, y, 0.0004) @ R_(20 * math.sin(i), 15, i * 70)))
    for i, (x, y) in enumerate(dots(R, 6 if R < 0.05 else 14, 0.012, 11, 0.85)): out.append(apply(coin(0.0048, 0.0035, carrot_coin(), seed=i, n=20), T(x, y, 0.0008) @ R_(r.uniform(-20, 20), r.uniform(-20, 20), 0)))
    return join(out)


def carrot_coin():
    def fn(g):
        v = sep(g, g.coord('src'))[1]; d = g.m('ABSOLUTE', g.m('SUBTRACT', v, 0.5)); r = g.m('ADD', g.m('SUBTRACT', 0.5, d), g.m('MULTIPLY', g.m('SUBTRACT', nz(g, 300, 3), 0.5), 0.10)); c = ramp3(g, r, [(0.0, '#d8862c'), (0.14, '#d07a22'), (0.20, '#e29a48'), (0.25, '#c4600f'), (0.38, '#b4520c')]); return dict(col=c, rough=0.24, h=nz(g, 500, 3))
    return mk('ccoin', fn, bump=0.0003)


def c_corn(R):
    k = mk('ckern', lambda g: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 75, 3), 0.75), g.m('MULTIPLY', nz(g, 320, 3), 0.25)), [(0.33, '#cf9414'), (0.5, '#e8b830'), (0.67, '#f2d468')]), rough=0.17, h=nz(g, 500, 3)), bump=0.0003); s = wet('cwater', [(0.35, '#8a7024'), (0.65, '#b89a40')], 40, 0.05, 0.0002); out = [sauce(R, s, 0.0002, z=-0.0022)]; r = random.Random(4)
    for i, (x, y) in enumerate(dots(R, 260, 0.0062, 6, 0.97)):
        o = ico(1.0, 3, k); q = r.uniform(0.9, 1.12); deform(o, lambda v: Vector((math.copysign(abs(v.x) ** 0.7, v.x) * 0.0040 * q * (1 - 0.30 * v.y), math.copysign(abs(v.y) ** 0.75, v.y) * 0.0048 * q, math.copysign(abs(v.z) ** 0.8, v.z) * 0.0030 * q - 0.0010 * math.exp(-(v.x ** 2 + (v.y - 0.3) ** 2) / 0.1) * (v.z > 0)))); out.append(apply(o, T(x, y, r.uniform(-0.0026, 0.0014)) @ R_(r.uniform(-50, 50), r.uniform(-50, 50), r.random() * 360)))
    return join(out)


def c_peach(R):
    def fn(g):
        s = sep(g, g.coord('src')); c = ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 70, 5), 0.8), g.m('MULTIPLY', nz(g, 1.0, 4, 0.6, stretch=(200, 200, 60)), 0.2)), [(0.32, '#d07a1c'), (0.48, '#e69c34'), (0.66, '#f0b95c')]); red = g.ramp(nz(g, 50, 4), 0.56, 0.68); c = g.mix(g.m('MULTIPLY', red, 0.55), c, lin('#c4501c')); return dict(col=c, rough=0.10, h=nz(g, 240, 4))
    p = mk('peach', fn, bump=0.0005); s = wet('syrup', [(0.35, '#b8781c'), (0.65, '#d49a38')], 30, 0.04, 0.0001); out = [sauce(R, s, 0.0001, z=-0.001)]
    for i, (x, y, rx, ry, rz) in enumerate(((-0.40, 0.18, 14, -16, 20), (0.42, 0.30, -14, 20, 140), (0.10, -0.46, 22, 6, 260))):
        o = ball(lambda a, t: (math.sin(math.pi * t) ** 0.85 * 0.0265 * (1 - 0.10 * math.exp(-((a - 1.2) / 0.22) ** 2)), -math.cos(math.pi * t) * 0.0165 if t > 0.5 else -0.002), p, 40, 26); hol = R_(180, 0, 0) if i == 1 else Matrix()
        if i == 1:
            o = ball(lambda a, t: (math.sin(math.pi / 2 * t / 0.6) * 0.0258, -math.cos(math.pi / 2 * t / 0.6) * 0.0165) if t < 0.6 else ((1 - (t - 0.6) / 0.4) * 0.0258, 0.0016 - 0.0095 * math.exp(-((1 - (t - 0.6) / 0.4) / 0.42) ** 2) * (1 + 0.25 * math.sin(a * 9))), p, 44, 34); hol = Matrix()
        k = R / 0.035; out.append(apply(o, T(x * R, y * R, -0.0065 if i != 1 else 0.001) @ R_(rx, ry, rz) @ S(0.92 * k)))
    return join(out)


def c_tuna(R):
    t = mk('tuna', lambda g: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 130, 5), 0.6), g.m('MULTIPLY', nz(g, 1.0, 5, 0.65, stretch=(700, 130, 300)), 0.4)), [(0.33, '#8a5c40'), (0.48, '#b98c6c'), (0.64, '#d6b699')]), rough=0.34, h=g.m('ADD', nz(g, 1.0, 5, 0.65, stretch=(900, 140, 400)), nz(g, 260, 4))), bump=0.0010); s = wet('brine', [(0.35, '#8a6a48'), (0.65, '#b0906a')], 40, 0.04, 0.0002); out = [sauce(R, s, 0.0002, z=-0.0014)]; r = random.Random(8)
    for i, (x, y) in enumerate(dots(R, 46, 0.0085, 3, 0.93)): out.append(apply(chunk(r.uniform(0.006, 0.013), r.uniform(0.004, 0.008), 0.0034, t, i, 4, 0.5, 0.30), T(x, y, r.uniform(-0.0024, 0.0004)) @ R_(r.uniform(-9, 9), r.uniform(-9, 9), 30 + r.uniform(-50, 50))))
    return join(out)


def c_dog(R):
    t = mk('dogm', lambda g: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 85, 5), 0.6), g.m('MULTIPLY', nz(g, 500, 4), 0.4)), [(0.33, '#3a1c10'), (0.48, '#5e3420'), (0.64, '#85553a')]), rough=0.30, h=g.m('ADD', nz(g, 420, 5, 0.7), nz(g, 150, 3))), bump=0.0011); s = wet('jelly', [(0.35, '#4a2a14'), (0.65, '#7a4c26')], 60, 0.04, 0.0012, 120); out = [sauce(R, s, 0.0016, z=0.0004)]; r = random.Random(12)
    for i, (x, y) in enumerate(dots(R, 24, 0.0125, 3, 0.86)): out.append(apply(chunk(0.0078, 0.0068, 0.0058, t, i, 4, 0.42, 0.14), T(x, y, r.uniform(-0.0032, 0.0008)) @ R_(r.uniform(-30, 30), r.uniform(-30, 30), r.random() * 180)))
    return join(out)


def beef(): return mk('beef', lambda g: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 110, 5), 0.6), g.m('MULTIPLY', nz(g, 1.0, 5, 0.65, stretch=(700, 160, 160)), 0.4)), [(0.33, '#341a10'), (0.47, '#5c3521'), (0.62, '#87583a')]), rough=0.30, h=nz(g, 1.0, 5, 0.65, stretch=(900, 200, 200))), bump=0.0012)
def spud(): return mk('spud', lambda g: dict(col=ramp3(g, nz(g, 120, 5, 0.65), [(0.33, '#c49a4c'), (0.5, '#dcbc72'), (0.67, '#ead59c')]), rough=0.36, h=nz(g, 300, 5)), bump=0.0008)
def pea(): return mk('pea', lambda g: dict(col=ramp3(g, nz(g, 130, 3), [(0.35, '#4a6a1c'), (0.65, '#7f9c38')]), rough=0.28, h=nz(g, 700, 2)), bump=0.0004)
def herb(): return look_of('herbbit', color='#35521c', rough=0.5)
def bits(R, n, seed, z=0.0012):
    r = random.Random(seed); return [apply(leafy(lambda v: 0.0042 if v is None else 0.0011 * math.sin(math.pi * v), herb(), bend=r.uniform(-1, 1), nu=2, nv=4), T(x, y, z) @ R_(0, 0, r.random() * 360)) for x, y in dots(R, n, 0.004, seed, 0.92)]


def onto(out, objs, R, n, d, seed, z, tilt=25, k=0.9):
    """scatter: objs(i, r) makes one; laid down in turn, higher the later"""
    r = random.Random(seed)
    for i, (x, y) in enumerate(dots(R, n, d, seed, k)): out.append(apply(objs(i, r), T(x, y, r.uniform(*z)) @ R_(r.uniform(-tilt, tilt), r.uniform(-tilt, tilt), r.random() * 360)))
    return out


def c_stew(R):
    s = wet('gravy', [(0.34, '#3a1808'), (0.5, '#5c2a0e'), (0.66, '#7a4018')], 40, 0.09, 0.0006, oil=('#a8681c', 150), fleck=('#2a1408', 500, 0.64)); out = [sauce(R, s, 0.0008)]
    onto(out, lambda i, r: chunk(r.uniform(0.0085, 0.0115), 0.0088, 0.0082, beef(), i, 4, 0.5, 0.16), R, 13, 0.021, 3, (-0.003, 0.002), 30, 0.84); onto(out, lambda i, r: chunk(r.uniform(0.0075, 0.0105), 0.0082, 0.0075, spud(), i + 40, 4, 0.42, 0.07), R, 10, 0.024, 8, (-0.003, 0.002), 30, 0.84); onto(out, lambda i, r: coin(r.uniform(0.0066, 0.0088), 0.0050, carrot_coin(), seed=i), R, 14, 0.017, 21, (0.0, 0.003), 26, 0.86); onto(out, lambda i, r: ico(0.0036, 3, pea()), R, 26, 0.009, 31, (0.000, 0.003), 0, 0.9)
    return join(out + bits(R, 34, 4, 0.0016))


def c_veg(R):
    s = wet('vbroth', [(0.34, '#a03c0c'), (0.5, '#bf5a16'), (0.66, '#d07c2c')], 45, 0.08, 0.0004, oil=('#e8a03c', 170), fleck=('#3f5a1c', 420, 0.65)); out = [sauce(R, s, 0.0005)]; cb = mk('cabbit', lambda g: dict(col=ramp3(g, nz(g, 120, 4), [(0.35, '#6f8a34'), (0.65, '#b4c070')]), rough=0.3)); tm = mk('tombit', lambda g: dict(col=ramp3(g, nz(g, 120, 4), [(0.35, '#8a1a0a'), (0.65, '#bf3a18')]), rough=0.16))
    onto(out, lambda i, r: chunk(0.0062, 0.0062, 0.0060, spud(), i + 40, 4, 0.40, 0.05), R, 16, 0.016, 8, (-0.002, 0.002), 30); onto(out, lambda i, r: coin(r.uniform(0.0060, 0.0082), 0.0042, carrot_coin(), seed=i), R, 18, 0.015, 21, (0.0, 0.003), 26); onto(out, lambda i, r: chunk(0.0070, 0.0055, 0.0040, tm, i, 3, 0.6, 0.2), R, 11, 0.018, 27, (-0.001, 0.002), 20)
    onto(out, lambda i, r: leafy(lambda v: 0.024 if v is None else 0.0050 * math.sin(math.pi * min(1, v * 0.9 + .1)) ** 0.6, cb, bend=r.uniform(-1.5, 1.5), cup=0.3, wave=0.3, nu=5, nv=12, seed=i), R, 14, 0.015, 41, (0.001, 0.004), 12, 0.7); onto(out, lambda i, r: ico(0.0036, 3, pea()), R, 26, 0.009, 31, (0.0005, 0.003), 0)
    return join(out + bits(R, 30, 4, 0.0016))


def c_fishstew(R):
    s = wet('chowder', [(0.34, '#b49a68'), (0.5, '#cdb888'), (0.66, '#dccda4')], 40, 0.12, 0.0006, oil=('#d8a83c', 170), fleck=('#5a6a2c', 420, 0.65)); out = [sauce(R, s, 0.0006)]
    fl = mk('fflesh', lambda g: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 100, 4), 0.5), g.m('MULTIPLY', nz(g, 1.0, 5, 0.6, stretch=(420, 90, 90)), 0.5)), [(0.35, '#c4a68a'), (0.5, '#e0cdb8'), (0.65, '#efe4d4')]), rough=0.30, h=nz(g, 1.0, 5, 0.6, stretch=(560, 60, 60))), bump=0.0016); sk = look_of('fskin', color='#5a5c54', rough=0.2, metal=0.3)
    def piece(i, r): a = chunk(r.uniform(0.012, 0.016), 0.0085, 0.0062, fl, i, 4, 0.55, 0.16); return a if i % 2 else join([a, apply(chunk(0.0125, 0.0014, 0.0058, sk, i, 3, 0.5, 0.1), T(0, 0.0080, 0))])
    onto(out, piece, R, 9, 0.026, 5, (-0.001, 0.003), 18, 0.78); onto(out, lambda i, r: chunk(0.0095, 0.0082, 0.0075, spud(), i + 40, 4, 0.42, 0.07), R, 9, 0.024, 9, (-0.003, 0.002), 30, 0.84); onto(out, lambda i, r: coin(r.uniform(0.0055, 0.0075), 0.004, carrot_coin(), seed=i), R, 8, 0.02, 21, (0.0, 0.002), 26, 0.86)
    dill = look_of('dill', color='#4c6a24', rough=0.5); r = random.Random(3)
    for x, y in dots(R, 26, 0.008, 14, 0.9): h = r.random() * 6.3; out += [tube([(x, y, 0.0022), (x + 0.007 * math.cos(h + b), y + 0.007 * math.sin(h + b), 0.0026)], 0.00035, dill, 4) for b in (-0.5, -0.2, 0.1, 0.4)]
    return join(out)


def c_rice(R):
    k = mk('ricek', lambda g: dict(col=ramp3(g, nz(g, 220, 3), [(0.33, '#c9bfa6'), (0.5, '#e2dbc8'), (0.67, '#f0ebdd')]), rough=0.30, h=nz(g, 900, 2)), bump=0.0002); dome = lambda q: 0.013 * (1 - (q / R) ** 2) ** 0.7 if q < R else 0; b = sauce(R, look_of('riceb', color='#a89a7c', rough=0.6), 0.0004)
    for v in b.data.vertices: v.co.z += dome(math.hypot(v.co.x, v.co.y)) - 0.0022 + 0.0022 * N3(v.co.x * 90, v.co.y * 90, 1)
    r = random.Random(6); base = ico(1.0, 2, k); deform(base, lambda v: Vector((v.x * 0.0034, v.y * 0.00095, v.z * 0.00095))); out = [b]; bm = bmesh.new(); uvl = bm.loops.layers.uv.new('src'); vs = [v.co.copy() for v in base.data.vertices]; fs = [tuple(p.vertices) for p in base.data.polygons]
    for i, (x, y) in enumerate(dots(R, 2600, 0.00205, 2, 0.985)):
        m = T(x, y, dome(math.hypot(x, y)) + r.uniform(-0.0016, 0.0014) + 0.0022 * N3(x * 90, y * 90, 1)) @ R_(r.uniform(-30, 30), r.uniform(-30, 30), r.random() * 360) @ S(r.uniform(0.85, 1.1)); q = [bm.verts.new(m @ c) for c in vs]
        for f in fs: bm.faces.new([q[j] for j in f]).smooth = True
    o = new_obj('grains', bm, k); bpy.data.objects.remove(base); o.data.uv_layers.new(name='src') if 'src' not in o.data.uv_layers else None; return join([b, o])


def fusillo(look, L_=0.034, r=0.0044, turns=2.6, seed=0, bend_=0.0):
    """one spiral of pasta along x"""
    n = 40; bm = bmesh.new(); uvl = bm.loops.layers.uv.new('src'); rows = []; prof = []
    for k in range(3):
        a = math.tau * k / 3; prof += [(a - 0.62, 0.42), (a - 0.24, 0.80), (a, 1.0), (a + 0.14, 0.96), (a + 0.18, 0.70), (a + 0.30, 0.42)]
    for i in range(n + 1):
        t = i / n; tw = turns * math.tau * t; x = (t - 0.5) * L_; q = 1 - 0.25 * max(0, abs(t - .5) * 2 - .85) / .15; cy_ = bend_ * (1 - (2 * t - 1) ** 2); rows.append([bm.verts.new((x, cy_ + math.cos(a + tw) * r * s * q, math.sin(a + tw) * r * s * q)) for a, s in prof])
    m = len(prof)
    for i in range(n):
        for k in range(m):
            f = bm.faces.new((rows[i][k], rows[i][(k + 1) % m], rows[i + 1][(k + 1) % m], rows[i + 1][k])); f.smooth = True
            for l, t in zip(f.loops, ((k, i), (k + 1, i), (k + 1, i + 1), (k, i + 1))): l[uvl].uv = (t[0] / m, t[1] / n)
    for row in (rows[0], rows[-1]): bm.faces.new(row)
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces); return smooth(new_obj('fus', bm, look), 50)


def penne(look, dark=None, L_=0.036, r=0.0046, low=False, bend_=0.0):
    """a cut and ridged tube of pasta along x; low: a plain one to bake it on"""
    n, m = (8, 3) if low else (40, 12); bm = bmesh.new(); uvl = bm.loops.layers.uv.new('src'); rows = []; ri = r * 0.70
    P = [(-1, ri, 1)] + [(-1 + 2 * i / m, r, 0) for i in range(m + 1)] + [(1, ri, 1)]; P = [(-1, ri * 0.1, 2)] + P + [(1, ri * 0.1, 2)]
    for t, q, inn in P:
        rw = []
        for k in range(n): a = math.tau * k / n; rr = q * (1 + (0.045 * math.cos(20 * a) if not low and not inn else 0)); x = t * (L_ / 2 - (0.0012 if inn == 2 else 0)) + (0.0036 * math.cos(a) * (1 if t > 0 else -1) * (abs(t) == 1) * (q / r)); rw.append(bm.verts.new((x, rr * math.sin(a) + bend_ * (1 - t * t), rr * math.cos(a))))
        rows.append(rw)
    for i in range(len(rows) - 1):
        for k in range(n):
            f = bm.faces.new((rows[i][k], rows[i][(k + 1) % n], rows[i + 1][(k + 1) % n], rows[i + 1][k])); f.smooth = True; f.material_index = 1 if (i in (0, len(rows) - 2)) and dark else 0
            for l, (u, v) in zip(f.loops, ((k, i), (k + 1, i), (k + 1, i + 1), (k, i + 1))): l[uvl].uv = (u / n * math.tau * r, v / len(rows) * L_)
    for rw in (rows[0], rows[-1]): bm.faces.new(rw).material_index = 1 if dark else 0
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces); o = new_obj('penne', bm, look)
    if dark: o.data.materials.append(dark)
    return smooth(o, 50)


def c_pasta(R, low=None):
    """penne in tomato sauce with grated cheese; what it is baked on goes into the list `low`"""
    s = wet('ragu', [(0.34, '#5a1207'), (0.5, '#82200d'), (0.66, '#a03c1a')], 110, 0.30, 0.0022, 240, oil=('#c4501c', 170)); pt = mk('pastac', lambda g: dict(col=g.mix(g.ramp(nz(g, 60, 5, 0.65), 0.52, 0.60), ramp3(g, nz(g, 80, 4), [(0.35, '#cf9c44'), (0.5, '#e2ba66'), (0.65, '#eecf8c')]), lin('#a83c1c')), rough=0.26, h=nz(g, 300, 4)), bump=0.0004, dirt=dict(color='#6a1c0a', k=0.8, dist=0.004, haze=0.1, rough=0.3)); ch = look_of('grated', color='#e6d49a', rough=0.5); dk = look_of('pdark', color='#5a1c0a', rough=0.4)
    dome = lambda q: 0.015 * (1 - min(1, q / R) ** 2) ** 0.8; b = sauce(R, s, 0.0012, z=0.0)
    for v in b.data.vertices: v.co.z += dome(math.hypot(v.co.x, v.co.y)) * 0.80 + 0.002 * N3(v.co.x * 60, v.co.y * 60, 2)
    out = [b]; r = random.Random(15); lo = [cap(b, R, 260, nr=8, na=28, z0=0)]
    for i, (x, y) in enumerate(dots(R, 30, 0.0165, 4, 0.76)):
        M = T(x, y, dome(math.hypot(x, y)) + r.uniform(0.0000, 0.0030)) @ R_(0, r.uniform(-16, 16), r.random() * 360) @ R_(r.random() * 360, 0, 0); q = r.uniform(-.002, .002); out.append(apply(penne(pt, dk, bend_=q), M)); lo.append(apply(penne(pt, bend_=q, low=True), M))
    for x, y in dots(R, 9, 0.022, 10, 0.60): o = chunk(0.012, 0.009, 0.0036, s, r.random() * 9, 4, 0.9, 0.7); out.append(apply(o, T(x, y, dome(math.hypot(x, y)) + 0.0036) @ R_(0, 0, r.random() * 360)))
    for x, y in dots(R, 90, 0.004, 17, 0.50): out.append(apply(bx((r.uniform(0.004, 0.009), 0.0009, 0.0006), (0, 0, 0), ch, b=0), T(x, y, dome(math.hypot(x, y)) + 0.0058) @ R_(r.uniform(-20, 20), r.uniform(-20, 20), r.random() * 360)))
    if low is not None: low += lo
    return join(out + [apply(q, T(0, 0, dome(q.location.length) + 0.006)) for q in bits(R, 14, 4, 0.0)])


def c_porridge(R):
    p = mk('oatmush', lambda g: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 150, 5, 0.65), 0.6), g.m('MULTIPLY', nz(g, 45, 3), 0.4)), [(0.33, '#a88a5c'), (0.48, '#c9b084'), (0.64, '#ddcaa4')]), rough=0.30, h=g.m('ADD', nz(g, 240, 5, 0.65), g.m('MULTIPLY', g.ramp(voro(g, 210), 0.5, 0.0), 0.8))), bump=0.0014); su = mk('bsugar', lambda g: dict(col=ramp3(g, nz(g, 500, 3), [(0.35, '#4a2408'), (0.65, '#8a5220')]), rough=0.4, h=nz(g, 1400, 2)), bump=0.0008); b = sauce(R, p, 0.0002, n=110)
    for v in b.data.vertices: x, y, z = v.co; q = math.hypot(x, y) / R; v.co.z = 0.004 * (1 - q * q) + 0.0042 * noise.fractal(Vector((x * 60, y * 60, 3)), 1.0, 2.0, 4) + 0.0016 * N3(x * 210, y * 210, 5) - 0.006 * math.exp(-((x - 0.022) ** 2 / 0.00022 + (y + 0.010) ** 2 / 0.0005)) + 0.003 * math.exp(-((x + 0.002) ** 2 / 0.00006 + (y + 0.010) ** 2 / 0.0007))
    r = random.Random(3); out = [b]; heap = chunk(0.013, 0.011, 0.0042, su, 3, 4, 0.9, 0.35); out.append(apply(heap, T(-0.018, 0.010, 0.0062)))
    fl = mk('oatflake', lambda g: dict(col=ramp3(g, nz(g, 200, 4), [(0.35, '#b89a68'), (0.65, '#e0cda4')]), rough=0.45))
    for i, (x, y) in enumerate(dots(R, 130, 0.0056, 8, 0.96)): out.append(apply(coin(0.0030, 0.0009, fl, n=12, wob=0.3, seed=i), T(x, y, 0.004 * (1 - (x * x + y * y) / R / R) + 0.0042 * noise.fractal(Vector((x * 60, y * 60, 3)), 1.0, 2.0, 4) + 0.0003) @ R_(r.uniform(-25, 25), r.uniform(-25, 25), 0)))
    return join(out)


# ------------------------------------------------------------------ what it is in
def enamel_look(name='enamelw', base='#d9d5c8', rim='#1f3560', rz=(0.0535, 0.0565)):
    """white enamel on steel, a dark rim, chipped down to rusty iron"""
    def fn(g):
        c = g.coord(); s = sep(g, c); n = nz(g, 40, 6, 0.65); col = g.mix(g.ramp(nz(g, 24, 5), 0.42, 0.62), lin(base), lin('#cdc7b4')); col = g.mix(g.ramp(s[2], rz[0], rz[0] + 0.0010), col, lin(rim)); sp = g.ramp(nz(g, 300, 3, 0.6), 0.70, 0.73); col = g.mix(g.m('MULTIPLY', sp, 0.6), col, lin(rim))
        e = g.edge(0.0022); f = g.ramp(g.m('ADD', g.m('MULTIPLY', e, 1.4), g.m('MULTIPLY', nz(g, 85, 6, 0.7), 1.0)), 0.98, 1.0); ch = g.ramp(nz(g, 62, 5, 0.62), 0.695, 0.70); f = g.m('MAXIMUM', f, ch); halo = g.m('MAXIMUM', g.ramp(nz(g, 62, 5, 0.62), 0.675, 0.70), 0.0); col = g.mix(g.m('MULTIPLY', halo, 0.6), col, lin('#6a4a30')); col = g.mix(f, col, ramp3(g, nz(g, 260, 4), [(0.35, '#1a1512'), (0.65, '#4a2c1a')])); return dict(col=col, rough=g.lerp(f, g.m('ADD', 0.14, g.m('MULTIPLY', n, 0.16)), 0.8), h=g.m('SUBTRACT', 1.0, f))
    return mk(name, fn, bump=0.0003, dirt=dict(color='#5a4428', k=0.45, dist=0.012, haze=0.35))


def bowl(R=0.078, H=0.056, look=None, n=44):
    """a rolled-rim enamel bowl; the content fills it to z = 0.044 at radius 0.072"""
    k = look or enamel_look(rz=(H - 0.0045, H)); p = [(0.0, 0.0030), (0.026, 0.0030), (0.030, 0.0), (0.034, 0.0), (0.036, 0.0032), (0.050, 0.0075), (0.063, 0.0180), (0.0715, 0.034), (0.0750, H - 0.004), (0.0785, H - 0.0022), (0.0790, H - 0.0006), (0.0775, H + 0.0004), (0.0745, H - 0.0010), (0.0705, 0.035), (0.0620, 0.0195), (0.049, 0.0092), (0.030, 0.0052), (0.0, 0.0048)]
    return lathe([(r * R / 0.079, z) for r, z in p], look=k, n=n)
