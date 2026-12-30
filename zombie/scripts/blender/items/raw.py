"""What comes out of the ground, the woods and the furnace: wood, stone, ores, powders, ingots, hides, cloth."""
from contents import *
from cloths import weave, folded_strip, roll, twine_round
import labels3 as LB
import tools
from tools import met, pla, lay, put
import foods
from PIL import ImageFilter

REG.clear()


# ------------------------------------------------------------------ wood
def rings(name, cx=0.0, cz=0.0, ax=(1, 2), tone=('#8a6236', '#c49a62', '#dcb884')):
    """end grain: rings about the pith, darker heart, cracks running out"""
    def fn(g):
        s = sep(g, warp(g, g.coord(), 14, 0.012)); a, b = g.m('SUBTRACT', s[ax[0]], cx), g.m('SUBTRACT', s[ax[1]], cz); d = g.m('SQRT', g.m('ADD', g.m('MULTIPLY', a, a), g.m('MULTIPLY', b, b))); w = g.m('MULTIPLY', g.m('ADD', g.m('SINE', g.m('MULTIPLY', d, 1450)), 1.0), 0.5); an = g.m('ARCTAN2', a, b); ck = g.m('MULTIPLY', g.ramp(nz(g, 1.0, 2, 0.5, comb(g, g.m('MULTIPLY', an, 3.4), 0.0, 0.0)), 0.60, 0.63), g.ramp(d, 0.012, 0.045)); c = ramp3(g, g.m('ADD', g.m('MULTIPLY', w, 0.55), g.m('MULTIPLY', nz(g, 90, 5), 0.5)), ((0.18, tone[0]), (0.5, tone[1]), (0.85, tone[2])))
        c = g.mix(g.ramp(d, 0.040, 0.012), c, [x * 0.55 for x in lin(tone[0])]); c = g.mix(ck, c, lin('#2a1a0c')); return dict(col=c, rough=0.9, h=g.m('SUBTRACT', g.m('MULTIPLY', w, 0.35), g.m('MULTIPLY', ck, 1.5)))
    return mk(name, fn, bump=0.0012, dirt=dict(color='#3a2814', k=0.5, dist=0.01, haze=0.5))


@item
def log():
    p = Item('log', 3); L_, R0 = 0.42, 0.075; bk = look('barkl', scan='bark_brown_02', size=0.55, rough=0.97, dirt=dict(color='#1c140c', k=0.7, dist=0.012, haze=0.3), bump=1.6); wd = mk('cambium', lambda g: dict(col=ramp3(g, nz(g, 1.0, 5, 0.6, stretch=(6, 60, 60)), ((0.34, '#7a5228'), (0.5, '#b58a52'), (0.64, '#cfa870'))), rough=0.8, h=nz(g, 1.0, 5, 0.6, stretch=(8, 90, 90))), bump=0.0012); en = rings('ring1')
    def rad(a, x): return R0 * (1 + 0.05 * math.sin(a * 2 + x * 3) + 0.07 * N3(math.cos(a) * 1.5, math.sin(a) * 1.5, x * 5)) + 0.0055 * noise.fractal(Vector((math.cos(a) * 5, math.sin(a) * 5, x * 16)), 1.0, 2.0, 4)
    bare = lambda a, x: 1 / (1 + math.exp((math.hypot((a - 1.9 - 0.25 * N3(x * 12, 3)) / 0.42, (x - 0.12) / (0.085 + 0.02 * N3(a * 3, 8))) - 1) / 0.035))
    n, m = 120, 130
    def f(u, v): a = u * math.tau; x = (v - .5) * L_; b = bare(a, x); r = rad(a, x) - 0.006 * b; return (x, r * math.cos(a), r * math.sin(a))
    o = sheet(f, n, m, bk, (math.tau * R0, L_)); o.data.materials.append(wd)
    for q in o.data.polygons: c = q.center; a = math.atan2(c.z, c.y) % math.tau; q.material_index = 1 if bare(a, c.x) > 0.5 else 0
    ends = []
    for s in (1, -1): e = sheet(lambda u, v, s=s: (lambda a, q: (s * (L_ / 2 + 0.0014 * N3(q * math.cos(a) * 60, q * math.sin(a) * 60, s)), q * rad(a, s * L_ / 2) * math.cos(a), q * rad(a, s * L_ / 2) * math.sin(a)))(u * math.tau * s, v), 48, 8, en, (0.4, R0)); ends.append(e)
    stub = lathe([(0.020, -0.02), (0.0165, 0.012), (0.0150, 0.030), (0.0140, 0.034), (0, 0.035)], look=bk, n=14); puffed(stub, 0.0015, 90, 3); apply(stub, T(-0.095, 0, 0) @ R(-52, 14, 0) @ T(0, 0, R0)); cp = lathe([(0.0142, 0.0342), (0, 0.0352)], look=rings('ring2'), n=14); apply(cp, T(-0.095, 0, 0) @ R(-52, 14, 0) @ T(0, 0, R0)); bm = bmesh.new(); bm.from_mesh(o.data); bmesh.ops.recalc_face_normals(bm, faces=bm.faces); bm.to_mesh(o.data); bm.free()
    hi = [o, *ends]; z = bounds(*hi)[0].z; [apply(q, T(0, 0, -z)) for q in hi + [stub, cp]]; lo = sheet(f, 28, 14, bk, (1, 1)); apply(lo, T(0, 0, -z)); bm = bmesh.new(); bm.from_mesh(lo.data); bmesh.ops.recalc_face_normals(bm, faces=bm.faces); bm.to_mesh(lo.data); bm.free(); p.sculpt(o, 0, low=lo); p.add([thin(e, 90) for e in ends], stub, cp); p.ship(512, hold='two', ao=0.03, cage=0.010, icon=dict(az=-32, el=30))


@item
def plank():
    p = Item('plank', 3); L_, W, H = 0.60, 0.115, 0.024; wd = look('plk', scan='rough_wood', size=0.72, tint='#e2c49a', rough=0.88, dirt=dict(color='#4a3218', k=0.5, dist=0.01, haze=0.45), wear=dict(color='#e0c290', rough=0.95, r=0.0018, k=0.35), bump=1.3); en = rings('ringp', cx=0.01, cz=-0.09, tone=('#8a6236', '#c49a62', '#d8b47e')); o = box((L_, W, H), (0, 0, H / 2), wd, b=0.0018, seg=1, grain=0); bm = bmesh.new(); bm.from_mesh(o.data); [bmesh.ops.bisect_plane(bm, geom=bm.verts[:] + bm.edges[:] + bm.faces[:], plane_co=(x, 0, 0), plane_no=(1, 0, 0)) for x in np.linspace(-L_ / 2 + 0.06, L_ / 2 - 0.06, 9)]; bm.to_mesh(o.data); bm.free(); o.data.materials.append(en)
    for q in o.data.polygons:
        if abs(q.normal.x) > 0.9: q.material_index = 1
    deform(o, lambda v: Vector((v.x, v.y + 0.004 * (v.x / L_ * 2) ** 2, v.z + 0.0075 * (v.x / L_ * 2) ** 2 + 0.010 * v.x * v.y / L_ / W + 0.0012 * N3(v.x * 9, v.y * 20)))); st = met('pln', '#5a4a40', 0.6, 0.7, 0.5); nl = [lathe([(0.0042, 0), (0.0040, 0.0009), (0, 0.0012)], (x, y, H + z), st, n=9) for x, y, z in ((-0.255, 0.030, 0.0052), (-0.252, -0.028, 0.0062))]; ho = [cy(0.0024, 0.0003, (0.262, y, H + 0.0062), look_of('hole', color='#120c06', rough=1.0), n=9, b=0) for y in (0.026, -0.030)]; p.add(o, *nl, *ho); p.ship(512, hold='long', ao=0.02, icon=dict(az=-20, el=40, roll=-24))


@item
def leaves():
    p = Item('leaves', 6); r = random.Random(7); cs = [('#3a5420', '#5f7a2e', '#8a9a48'), ('#6a4a18', '#a8782a', '#c8a048'), ('#5a2e14', '#8a4a1e', '#a86a34'), ('#4a5a24', '#7f8434', '#b0a04c')]
    lk = [mk(f'lf{i}', lambda g, c=c: (lambda s: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 90, 5), 0.75), g.m('MULTIPLY', g.ramp(g.m('ABSOLUTE', s[0]), 0.0016, 0.0), 0.22)), ((0.32, c[0]), (0.5, c[1]), (0.70, c[2]))), rough=0.65, h=nz(g, 260, 4)))(sep(g, g.coord('src'))), bump=0.0010) for i, c in enumerate(cs)]; tw = look('twig', scan='bark_brown_02', size=0.2, rough=0.95, dirt=D_(0.6, 0.004, 0.3), sat=0.8); out = []
    for i in range(26):
        L_ = r.uniform(0.055, 0.092); kind = i % 3; ol = (lambda v, L_=L_: L_ if v is None else L_ * 0.30 * math.sin(math.pi * min(1, v * 0.97 + 0.03)) ** 0.7 * (1 + 0.10 * math.sin(v * 70))) if kind else (lambda v, L_=L_: L_ if v is None else L_ * 0.34 * math.sin(math.pi * min(1, v * 0.97 + 0.03)) ** 0.6 * (0.72 + 0.40 * abs(math.sin(v * 11 + 0.4)))); a = r.random() * math.tau; q = 0.085 * math.sqrt(r.random()); z = 0.012 + 0.052 * (1 - (q / 0.09) ** 1.5) * (0.3 + 0.7 * i / 26); o = leafy(ol, lk[r.randrange(4)], bend=r.uniform(-0.9, 0.7), cup=r.uniform(-0.3, 0.4), wave=0.18, nu=4, nv=8, seed=i, vein=0.10); out.append(apply(o, T(q * math.cos(a), q * math.sin(a), z) @ R(r.uniform(-28, 28), r.uniform(-28, 28), r.random() * 360)))
    for i in range(7):
        a = r.random() * 180; L_ = r.uniform(0.13, 0.22); P = [Vector(((t - .5) * L_, 0.010 * N3(t * 3, i), 0.010 * N3(t * 3, i, 5))) for t in np.linspace(0, 1, 6)]; M = T(r.uniform(-.02, .02), r.uniform(-.03, .03), 0.012 + 0.0085 * i) @ R(r.uniform(-6, 6), r.uniform(-10, 10), a); out.append(apply(tube(P, [0.0036 - 0.0018 * t for t in np.linspace(0, 1, 6)], tw, 5), M)); b = P[3]; out.append(apply(tube([b, b + Vector((0.016, 0.018, 0.006)), b + Vector((0.040, 0.030, 0.012))], [0.0020, 0.0016, 0.0009], tw, 4), M))
    z = bounds(*out)[0].z; p.add([apply(o, T(0, 0, -z)) for o in out]); p.ship(512, hold='two', ao=0.02, define=dict(two_sided=True), icon=dict(az=-20, el=44))


@item
def hemp():
    p = Item('hemp', 6); r = random.Random(3); st = mk('hstem', lambda g: dict(col=ramp3(g, nz(g, 1.0, 4, 0.6, stretch=(300, 300, 20)), ((0.34, '#4a6424'), (0.5, '#7a9040'), (0.66, '#a3ac64'))), rough=0.7), dirt=dict(color='#3a3418', k=0.5, dist=0.006, haze=0.3)); lf = mk('hleaf', lambda g: (lambda s: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 90, 5), 0.8), g.m('MULTIPLY', g.ramp(g.m('ABSOLUTE', s[0]), 0.0010, 0.0), 0.2)), ((0.32, '#25421a'), (0.48, '#3f6428'), (0.70, '#7d9448'))), rough=0.6, h=nz(g, 300, 4)))(sep(g, g.coord('src'))), bump=0.0008); tw = look_of('twine', color='#8a6c42', rough=0.95); out = []
    def palm(s, sd):
        L = []
        for k, (a, l) in enumerate(((-64, .42), (-40, .68), (-19, .90), (0, 1.0), (19, .90), (40, .68), (64, .42))): ln = 0.082 * s * l; o = leafy(lambda v, ln=ln: ln if v is None else ln * 0.095 * math.sin(math.pi * min(1, v * 0.95 + 0.05)) ** 0.8 * (1 + 0.22 * math.sin(v * 52)), lf, bend=0.6 + 0.3 * l, cup=0.35, nu=2, nv=4, seed=sd + k); L.append(apply(o, R(0, 0, a)))
        return join(L)
    for i in range(7):
        a, q = i * 2.4, 0.012 * math.sqrt(i / 7); ln = r.uniform(0.40, 0.50); d = Vector((math.cos(a) * 0.16 * (q / 0.012), math.sin(a) * 0.16 * (q / 0.012), 1)).normalized(); P = [Vector((-math.cos(a) * q, -math.sin(a) * q, 0)), Vector((math.cos(a) * q * .8, math.sin(a) * q * .8, 0.14))]; P += [P[1] + d * (ln - 0.14) * t for t in (0.33, 0.66, 1.0)]; out.append(tube(P, [0.0048, 0.0044, 0.0038, 0.0030, 0.0016], st, 6))
        for k in range(5 if i % 2 else 4):
            t = 0.35 + 0.65 * k / 4; b = P[1] + d * (ln - 0.14) * t; h = a + k * 2.1; e = Vector((math.cos(h), math.sin(h), 0.55)).normalized(); s = 0.75 + 0.35 * (1 - t) + r.uniform(-.1, .1); c = b + e * 0.026 * s; out.append(tube([b, c], [0.0011, 0.0008], st, 3, caps=False)); o = palm(s, i * 9 + k); out.append(apply(o, T(*c) @ R(0, 0, math.degrees(h) - 90) @ R(24, r.uniform(-20, 20), 0)))
    for z in (0.128, 0.134, 0.140, 0.146): out.append(tube([(0.0165 * math.cos(t), 0.0165 * math.sin(t), z + 0.001 * math.sin(t * 2)) for t in np.linspace(0, math.tau, 13)[:-1]], 0.0028, tw, 4, closed=True))
    for o in out: apply(o, R(0, 0, -62) @ R(-90, 0, 0) @ T(0, 0, -0.24))
    lo = bounds(*out)[0].z; [deform(o, lambda v: Vector((v.x, v.y, (v.z - lo) * 0.45))) for o in out]; print('hemp', tris(*out)); p.add(out); p.ship(512, hold='long', ao=0.03, define=dict(two_sided=True), icon=dict(az=0, el=62))


# ------------------------------------------------------------------ stone and ore
def rocks(id, fn, parts, icon=None, bump=0.004, hold='small', res=512, extra=None, dirt=None):
    """a few scanned stones wearing a mineral: fn(g, light) -> dict like mk's, light the scan's own light and dark"""
    p = Item(id, 5); out = []
    for asset, size, at, rot, target in parts:
        o = scan_in(asset, None, target=None); nm = o.data.materials[0].name; s0 = kit.LOOKS[nm]
        if not s0.get('done'):
            g = s0['g']; b = grey(g, s0['col']); d = fn(g, b); s0['done'] = True; s0['col'] = d['col']; g.put(s0['bsdf'].inputs['Base Color'], d['col'])
            for k, sock in (('rough', 'Roughness'), ('metal', 'Metallic')):
                if k in d: s0[k] = d[k]; g.put(s0['bsdf'].inputs[sock], d[k])
            if not isinstance(s0['rough'], bpy.types.NodeSocket): v = g.add('ShaderNodeValue'); v.outputs[0].default_value = s0['rough']; s0['rough'] = v.outputs[0]
            if 'metal' in d and not isinstance(s0['metal'], bpy.types.NodeSocket): v = g.add('ShaderNodeValue'); v.outputs[0].default_value = s0['metal']; s0['metal'] = v.outputs[0]
            if d.get('h') is not None:
                bn = g.add('ShaderNodeBump'); bn.inputs['Distance'].default_value = bump; g.put(bn.inputs['Height'], d['h']); old = [l.from_socket for l in g.nt.links if l.to_socket == s0['bsdf'].inputs['Normal']]
                if old: g.put(bn.inputs['Normal'], old[0])
                g.put(s0['bsdf'].inputs['Normal'], bn.outputs[0])
        lo, hi = bounds(o); apply(o, S(size / max(hi - lo))); apply(o, R(*rot)); lo, hi = bounds(o); apply(o, T(at[0] - (lo.x + hi.x) / 2, at[1] - (lo.y + hi.y) / 2, -lo.z - 0.002)); decimate(o, target); out.append(o)
    z = bounds(*out)[0].z; [apply(o, T(0, 0, -z)) for o in out]; p.add(out)
    if extra: p.add(extra(p))
    p.ship(res, hold=hold, ao=0.03, icon=icon or dict(az=-24, el=34)); return p


TRIO = [('rock_07', 0.105, (-0.014, 0.014, 0), (0, 0, 20), 900), ('stone_01', 0.060, (0.044, -0.020, 0), (20, 0, 110), 420), ('rock_09', 0.046, (-0.028, -0.044, 0), (0, 30, 200), 340)]
TRIO2 = [('rock_09', 0.105, (0.004, 0.016, 0), (0, 0, 140), 900), ('rock_07', 0.062, (-0.046, -0.022, 0), (0, 40, 40), 420), ('stone_01', 0.044, (0.034, -0.040, 0), (60, 0, 10), 320)]
lum = lambda g, b, k=1.0: g.m('ADD', g.m('MULTIPLY', b, k), g.m('MULTIPLY', nz(g, 60, 5), 0.5))


@item
def stone(): rocks('stone', lambda g, b: dict(col=ramp3(g, lum(g, b, 0.9), ((0.28, '#6a6252'), (0.48, '#a39a84'), (0.72, '#d0c8b2'))), rough=0.95, h=g.m('ADD', nz(g, 240, 5), g.m('MULTIPLY', g.ramp(voro(g, 120), 0.25, 0.1), -0.6))), [('stone_01', 0.135, (0, 0.010, 0), (0, 0, 30), 1300), ('rock_07', 0.046, (0.056, -0.044, 0), (30, 0, 0), 320)], bump=0.0020)


@item
def iron_ore():
    def fn(g, b): n = nz(g, 26, 6, 0.62); f = g.ramp(n, 0.50, 0.56); m = g.ramp(nz(g, 34, 6, 0.65, warp(g, g.coord(), 20, 0.03)), 0.57, 0.61); c = g.mix(f, ramp3(g, lum(g, b, 0.8), ((0.28, '#2a1612'), (0.48, '#5e2c1e'), (0.72, '#8f4a30'))), ramp3(g, lum(g, b, 0.8), ((0.28, '#5a3418'), (0.48, '#9a5a24'), (0.72, '#c08a48')))); return dict(col=g.mix(m, c, lin('#6e6a68')), rough=g.lerp(m, 0.92, 0.38), metal=g.m('MULTIPLY', m, 0.85), h=g.m('ADD', nz(g, 180, 5), g.m('MULTIPLY', m, 0.4)))
    rocks('iron_ore', fn, TRIO)
@item
def copper_ore():
    def fn(g, b): n = nz(g, 22, 6, 0.62, warp(g, g.coord(), 14, 0.03)); f = g.ramp(n, 0.51, 0.545); m = g.ramp(g.m('ABSOLUTE', g.m('SUBTRACT', nz(g, 15, 4, 0.6, warp(g, g.coord(), 26, 0.02)), 0.5)), 0.022, 0.010); c = g.mix(f, ramp3(g, lum(g, b, 0.8), ((0.28, '#2c2620'), (0.48, '#5a4c3e'), (0.72, '#8a7a66'))), ramp3(g, g.m('ADD', g.m('MULTIPLY', voro(g, 260), 0.8), g.m('MULTIPLY', nz(g, 120, 5), 0.5)), ((0.30, '#0f3a30'), (0.48, '#24705a'), (0.68, '#66b094')))); return dict(col=g.mix(m, c, lin('#c4703a')), rough=g.lerp(m, 0.85, 0.30), metal=g.m('MULTIPLY', m, 0.95), h=g.m('ADD', nz(g, 180, 5), g.m('MULTIPLY', f, 0.7)))
    rocks('copper_ore', fn, TRIO2)
@item
def gold_ore():
    def fn(g, b): m = g.ramp(g.m('ABSOLUTE', g.m('SUBTRACT', nz(g, 13, 5, 0.62, warp(g, g.coord(), 30, 0.025)), 0.5)), 0.020, 0.011); m2 = g.ramp(nz(g, 120, 5, 0.7), 0.63, 0.66); m = g.m('MAXIMUM', m, g.m('MULTIPLY', m2, g.ramp(nz(g, 20, 3), 0.5, 0.56))); c = g.mix(g.ramp(nz(g, 20, 5), 0.52, 0.58), ramp3(g, lum(g, b, 0.8), ((0.28, '#8a7e6a'), (0.48, '#c4bba6'), (0.72, '#e6e0d0'))), ramp3(g, lum(g, b, 0.8), ((0.28, '#4a3828'), (0.48, '#7a624a'), (0.72, '#a08a6a')))); return dict(col=g.mix(m, c, lin('#d8a02c')), rough=g.lerp(m, 0.60, 0.24), metal=m, h=g.m('ADD', nz(g, 180, 5), g.m('MULTIPLY', m, 0.8)))
    rocks('gold_ore', fn, TRIO)
@item
def bauxite():
    def fn(g, b): v = voro(g, 105, rnd=1.0); d = g.ramp(v, 0.42, 0.34); q = nz(g, 40, 5); c = g.mix(g.m('MULTIPLY', d, g.ramp(nz(g, 24, 3), 0.40, 0.48)), ramp3(g, lum(g, b, 0.8), ((0.28, '#6a2c14'), (0.48, '#a8502a'), (0.72, '#c87a4a'))), ramp3(g, q, ((0.36, '#8a3418'), (0.48, '#c89a6a'), (0.62, '#e0cba4')))); return dict(col=c, rough=0.95, h=g.m('ADD', g.m('MULTIPLY', d, 0.9), g.m('MULTIPLY', nz(g, 200, 4), 0.4)))
    rocks('bauxite', fn, TRIO2, bump=0.0035)
@item
def sulfur():
    def fn(g, b): f = g.ramp(nz(g, 24, 5, 0.6), 0.60, 0.645); c = ramp3(g, g.m('ADD', g.m('MULTIPLY', b, 0.5), g.m('MULTIPLY', nz(g, 90, 6, 0.68), 0.75)), ((0.34, '#a88a10'), (0.50, '#dcc020'), (0.68, '#f0e060'))); return dict(col=g.mix(f, c, ramp3(g, nz(g, 100, 4), ((0.35, '#6a6656'), (0.65, '#a8a48e')))), rough=g.lerp(nz(g, 60, 4), 0.35, 0.85), h=g.m('ADD', nz(g, 200, 5), g.m('MULTIPLY', voro(g, 170), 1.0)))
    rocks('sulfur', fn, TRIO, bump=0.0030)


def lump(size, lk, seed, cuts=11, jag=0.10):
    """a stone broken along flat faces"""
    r = random.Random(seed); bm = bmesh.new(); bmesh.ops.create_icosphere(bm, subdivisions=3, radius=1.0)
    for v in bm.verts: v.co = Vector((v.co.x * size[0], v.co.y * size[1], v.co.z * size[2]))
    for _ in range(cuts):
        d = Vector((r.gauss(0, 1), r.gauss(0, 1), r.gauss(0, 1))).normalized(); s = Vector((d.x * size[0], d.y * size[1], d.z * size[2])).length; k = bmesh.ops.bisect_plane(bm, geom=bm.verts[:] + bm.edges[:] + bm.faces[:], plane_co=d * s * r.uniform(0.62, 0.86), plane_no=d, clear_outer=True); ed = [e for e in k['geom_cut'] if isinstance(e, bmesh.types.BMEdge)]
        if ed: bmesh.ops.contextual_create(bm, geom=ed)
    o = new_obj('lump', bm, lk); m = o.modifiers.new('t', 'TRIANGULATE'); realize(o); box_uv(o); return smooth(o, 22)


@item
def coal():
    p = Item('coal', 6); m = mk('coalm', lambda g: (lambda v, n: dict(col=ramp3(g, n, ((0.34, '#08080a'), (0.5, '#17171a'), (0.68, '#34343a'))), rough=g.m('ADD', 0.16, g.m('MULTIPLY', g.ramp(n, 0.42, 0.58), 0.55)), h=g.m('ADD', g.m('MULTIPLY', v, 1.0), g.m('MULTIPLY', nz(g, 1.0, 5, 0.6, stretch=(60, 60, 460)), 0.5))))(voro(g, 85, 'F1', warp(g, g.coord(), 60, 0.01)), nz(g, 50, 6, 0.65)), bump=0.0045, wear=dict(color='#5a5a60', rough=0.3, r=0.0014, k=0.35), dirt=dict(color='#3a3632', k=0.35, dist=0.006, haze=0.3)); out = []; r = random.Random(4)
    for i, (x, y, s) in enumerate(((-0.022, 0.018, 0.040), (0.034, 0.012, 0.031), (0.004, -0.030, 0.027), (-0.048, -0.026, 0.018), (0.052, -0.030, 0.015), (0.000, 0.010, 0.026))): o = lump((s, s * r.uniform(.75, .95), s * r.uniform(.6, .8)), m, i + 5, 10); apply(o, R(r.uniform(-20, 20), r.uniform(-20, 20), r.random() * 360)); apply(o, T(x, y, -bounds(o)[0].z + (0.036 if i == 5 else 0) - 0.001)); out.append(o)
    p.add([thin(o, 330) for o in out]); [smooth(o, 26) for o in out]; p.ship(512, hold='small', ao=0.025, icon=dict(az=-24, el=36))


@item
def charcoal():
    p = Item('charcoal', 5); m = mk('charm', lambda g: (lambda gr, ck: dict(col=g.mix(g.m('MULTIPLY', g.ramp(nz(g, 40, 6, 0.65), 0.56, 0.66), 0.6), ramp3(g, gr, ((0.34, '#0a0a0b'), (0.5, '#1c1b1c'), (0.68, '#3c3a3a'))), lin('#8a8680')), rough=0.85, h=g.m('SUBTRACT', gr, g.m('MULTIPLY', ck, 0.9))))(nz(g, 1.0, 5, 0.62, g.coord('src'), stretch=(150, 9, 1)), g.ramp(voro(g, 1.0, 'DISTANCE_TO_EDGE', g.coord('src'), stretch=(75, 34, 1)), 0.06, 0.0)), bump=0.0032); en = mk('charend', lambda g: dict(col=ramp3(g, nz(g, 120, 5), ((0.35, '#0c0c0d'), (0.65, '#2c2b2b'))), rough=0.7, h=nz(g, 160, 4)), bump=0.002); r = random.Random(2); out = []
    for i, (x, y, L_, q, rz, ry, z) in enumerate(((0.0, 0.026, 0.120, 0.0190, 12, 0, 0), (0.006, -0.014, 0.100, 0.0170, -16, 0, 0), (-0.010, 0.006, 0.110, 0.0165, 64, 5, 0.034), (0.050, -0.044, 0.045, 0.0150, 40, 0, 0), (-0.056, -0.034, 0.038, 0.0140, -50, 0, 0))):
        f = lambda u, v, sd=i: (lambda a, s: ((v - .5) * L_ + 0.004 * N3(math.cos(a) * 2, math.sin(a) * 2, sd) * (abs(v - .5) > 0.49), s * math.cos(a), s * math.sin(a)))(u * math.tau, q * (1 + 0.16 * N3(math.cos(u * math.tau) * 1.6, math.sin(u * math.tau) * 1.6, v * 2 + sd * 3) - (0.18 if 0.2 < u < 0.45 and i % 2 else 0)))
        o = sheet(f, 16, 5, m, (math.tau * q, L_)); bm = bmesh.new(); bm.from_mesh(o.data); bmesh.ops.remove_doubles(bm, verts=bm.verts, dist=1e-5); ho = bmesh.ops.holes_fill(bm, edges=[e for e in bm.edges if e.is_boundary], sides=40)
        for fc in ho['faces']: fc.material_index = 1; fc.smooth = False
        bmesh.ops.recalc_face_normals(bm, faces=bm.faces); bm.to_mesh(o.data); bm.free(); o.data.materials.append(en); apply(o, R(0, 0, rz) @ R(0, ry, 0)); apply(o, T(x, y, -bounds(o)[0].z + z)); out.append(smooth(o, 50))
    p.add(out); p.ship(512, hold='small', ao=0.02, icon=dict(az=-20, el=40))


@item
def quartz():
    p = Item('quartz', 5); r = random.Random(6); m = mk('qz', lambda g: (lambda z, n: dict(col=g.mix(g.ramp(z, 0.012, 0.060), ramp3(g, n, ((0.34, '#8a7a68'), (0.5, '#c0b4a4'), (0.66, '#ddd6cc'))), ramp3(g, n, ((0.34, '#b4bcc0'), (0.5, '#d8dcdc'), (0.66, '#f2f3f0')))), rough=g.m('ADD', 0.07, g.m('MULTIPLY', g.ramp(n, 0.5, 0.62), 0.25)), h=nz(g, 1.0, 3, 0.5, stretch=(80, 80, 700))))(sep(g, g.coord())[2], nz(g, 36, 6, 0.65)), bump=0.0005, dirt=dict(color='#6a5840', k=0.45, dist=0.012, haze=0.1), wear=dict(color='#ffffff', rough=0.2, r=0.001, k=0.3)); base = lump((0.050, 0.040, 0.018), mk('qzb', lambda g: dict(col=ramp3(g, nz(g, 50, 6), ((0.34, '#4a4036'), (0.5, '#7a6c5c'), (0.66, '#a8987f'))), rough=0.92, h=nz(g, 150, 5)), bump=0.003), 3, 8); apply(base, T(0, 0, 0.012)); out = [base]
    for i in range(17):
        a = i * 2.4; q = 0.036 * math.sqrt(i / 17); ln = r.uniform(0.045, 0.078) * (1.12 - q / 0.05); w = ln * r.uniform(0.17, 0.24); tilt = 58 * (q / 0.036) * r.uniform(0.7, 1.1); bm = bmesh.new(); R1 = [bm.verts.new((w * math.cos(math.tau * k / 6) * (1 + 0.14 * (k % 2)), w * math.sin(math.tau * k / 6), -0.004)) for k in range(6)]; R2 = [bm.verts.new((v.co.x * 0.94, v.co.y * 0.94, ln * (0.70 + 0.06 * r.random()))) for v in R1]; tp = bm.verts.new((w * 0.2 * r.uniform(-1, 1), w * 0.2 * r.uniform(-1, 1), ln))
        for k in range(6): bm.faces.new((R1[k], R1[(k + 1) % 6], R2[(k + 1) % 6], R2[k])); bm.faces.new((R2[k], R2[(k + 1) % 6], tp))
        o = new_obj('qx', bm, m); bevel(o, w * 0.05, 1, 20); box_uv(o); smooth(o, 15); out.append(apply(o, T(q * math.cos(a), q * math.sin(a) * 0.8, 0.018) @ R(0, 0, math.degrees(a)) @ R(0, tilt, 0) @ R(0, 0, r.random() * 60)))
    z = bounds(*out)[0].z; [apply(o, T(0, 0, -z)) for o in out]; p.add(out); p.ship(512, hold='small', ao=0.02, icon=dict(az=-20, el=26))


# ------------------------------------------------------------------ powders
def powder_look(name, stops, scale=900, rough=0.95, bump=0.0009, spark=None):
    def fn(g): n = g.m('ADD', g.m('MULTIPLY', nz(g, scale, 3), 0.6), g.m('MULTIPLY', nz(g, 40, 5), 0.4)); return dict(col=ramp3(g, n, stops), rough=rough, h=n)
    return mk(name, fn, bump=bump)


def mound(R0, H, lk, seed=1, n=70, target=420, flat_=0.0):
    """a poured heap with a loose foot"""
    def f(a, q): r_ = q * R0 * (1 + 0.10 * N3(math.cos(a) * 1.3, math.sin(a) * 1.3, seed)); s = max(0.0, 1 - q ** 1.25); return (r_ * math.cos(a), r_ * math.sin(a), H * s * (1 - flat_ * s) + 0.0030 * N3(r_ * math.cos(a) * 60, r_ * math.sin(a) * 60, seed) * (1 - q))
    hi = sheet(lambda u, v: f(u * math.tau, v), n, n // 2, lk, (math.tau * R0 * .6, R0)); lo = sheet(lambda u, v: f(u * math.tau, v), 26, 7, lk, (1, 1)); return hi, lo


def open_sack(id, lk, fill, w, d, h, seed, label=None, icon=None, hold='bag', stitch=None):
    """a small sack standing open, its mouth rolled down, full to the brim"""
    p = Item(id, 6); lk, fill = lk(), fill(); n, m = 150, 90; prof = [(0.80, 0.0), (0.97, 0.05), (1.03, 0.22), (1.0, 0.55), (0.93, 0.80), (0.94, 0.90), (1.02, 0.965), (1.06, 0.99), (1.10, 0.975), (1.11, 0.93), (1.09, 0.88), (1.07, 0.865)]; C = curve([(a, 0, b) for a, b in prof], 4)
    def f(u, v):
        a = u * math.tau; i = v * (len(C) - 1); j = min(len(C) - 2, int(i)); t = i - j; k = C[j][0] * (1 - t) + C[j + 1][0] * t; z = (C[j][2] * (1 - t) + C[j + 1][2] * t) * h; pw = 2.7; c, s = math.cos(a), math.sin(a); q = (abs(c) ** pw + abs(s) ** pw) ** (-1 / pw); fold = 0.030 * math.sin(a * 9 + 2.4 * N3(c, s, z * 9)) * (0.4 + 0.9 * abs(z / h - 0.5)) + 0.055 * N3(c * 2.3, s * 2.3, z * 16 + seed) + 0.020 * N3(c * 7, s * 7, z * 40 + seed); k *= 1 + fold
        return (c * q * k * w / 2, s * q * k * d / 2, max(0.0, z + 0.006 * N3(c * 2, s * 2, seed) * (z / h)))
    hi = sheet(f, n, m, lk, (math.pi * (w + d) / 2, h * 1.35)); lo = sheet(f, 40, 15, lk, (1, 1)); fh, fl = mound(min(w, d) * 0.54, h * 0.10, fill, seed, 110); [apply(o, T(0, 0, h * 0.90) @ S(w / min(w, d), d / min(w, d), 1)) for o in (fh, fl)]; bot = sheet(lambda u, v: ((u - .5) * w * .8, (v - .5) * d * .8, 0.0006), 2, 2, lk, (w, d)); p.sculpt(hi, 0, low=lo); p.add(bot); p.sculpt(fh, 0, low=fl)
    if label:
        def g(u, v): x = (u - .5) * label[1]; z = label[3] + v * label[2]; bt = g.bt.ray_cast(Vector((x, -1, z)), Vector((0, 1, 0)))[0]; return (x, (bt.y if bt else -d / 2) - 0.0011, z)
        g.bt = BVHTree.FromObject(lo, bpy.context.evaluated_depsgraph_get()); L_ = sheet(g, 14, 10, printed('skl', label[0], under=('#d8ceb0', 0.95, 0), rough=0.8, fibre=0.5, crinkle=0.3, dirt=D_(0.4, 0.003, 0.4)), (1, 1)); uv = L_.data.uv_layers['src'].data
        for l, q in zip(L_.data.loops, uv): i, j = divmod(l.vertex_index, 11); q.uv = (i / 14, j / 10)
        L_['aspect'] = label[1] / label[2]; isl(L_, 1.3); p.add(L_)
    r = random.Random(seed); sp = [apply(chunk(r.uniform(0.0012, 0.0030), 0.002, 0.0014, fill, i, 1, 0.7, 0.3), T((w * .5 + r.uniform(-.02, .018)) * (1 if i % 2 else -1) * r.uniform(.4, 1), -d / 2 - r.uniform(0.004, 0.024), 0.0008)) for i in range(9)]; p.add(sp); p.ship(512, hold=hold, ao=0.02, cage=0.004, define=dict(two_sided=True), icon=icon or dict(az=-22, el=34)); return p


def tagart(name, t, sub, bg='#d8ceb0', fg='#2a2620', W=520, H=360, f='stencil', accent='#8f2418'):
    q = os.path.join(ART, name + '.png'); a = LB.Art(W, H, bg); a.rect(14, 14, W - 14, H - 14, None, fg, 6); a.text(W / 2, H * .40, t, f, H * .34, fg, w=W * .82); a.text(W / 2, H * .72, sub, 'condb', H * .13, accent, w=W * .82); LB.finish(a.done(), '', scuff=0.4, stain=0.4, fade=0.1, crease=0.5, path=q); return q


@item
def sand(): open_sack('sand', lambda: look('sackl', scan='hessian_230', size=0.10, tint='#cdb48a', rough=1.0, dirt=D_(0.7, 0.006, 0.4, '#5a4428')), lambda: powder_look('sandp', ((0.36, '#8a6c40'), (0.5, '#c0a06a'), (0.64, '#dcc292'))), 0.150, 0.110, 0.130, 3)
@item
def silica(): open_sack('silica', lambda: look('sackp', color='#b8a684', rough=0.92, mottle=0.12, dirt=D_(0.5, 0.005, 0.35, '#5a4428'), wear=dict(color='#d0c2a2', rough=0.95, r=0.0014, k=0.4)), lambda: powder_look('silp', ((0.36, '#b8bcbe'), (0.5, '#dcdedd'), (0.64, '#f6f6f4')), rough=0.6), 0.120, 0.088, 0.125, 7, (tagart('silica_l', 'SILICA', 'SiO2  -  WEAR A MASK', '#e4e0d2', '#1f3a5a'), 0.076, 0.050, 0.030))


@item
def alumina():
    p = Item('alumina', 5); w = pla('pailw', '#c9c8c0', 0.42, '#e0dfd8', 0.6); r0, r1, H = 0.062, 0.072, 0.120; pr = [(0, 0.003), (r0 - 0.004, 0.003), (r0, 0.0), (r0 + 0.001, 0.004), (r1 - 0.002, H - 0.030), (r1 + 0.0025, H - 0.028), (r1 + 0.0025, H - 0.024), (r1 - 0.001, H - 0.022), (r1, H - 0.004), (r1 + 0.0035, H - 0.003), (r1 + 0.0035, H), (r1 - 0.0020, H), (r1 - 0.0045, H - 0.030)]; p.add(lathe(pr, look=w, n=36)); st = L('steel'); hd = [(0.0765 * math.cos(t), -0.030 * math.sin(t) - 0.0, H - 0.016 - 0.050 * math.sin(t)) for t in np.linspace(0, math.pi, 15)]; p.add(tube([(0.074, 0, H - 0.0165)] + hd[1:-1] + [(-0.074, 0, H - 0.0165)], 0.0013, st, 6), *[cy(0.0065, 0.004, (s * 0.0755, 0, H - 0.0165), w, (0, 90, 0), n=12) for s in (1, -1)]); gr = tube(hd[5:10], 0.0042, look_of('plg', color='#1f1f20', rough=0.6), 8); p.add(gr); po = powder_look('alp', ((0.36, '#c4c4c2'), (0.5, '#e4e4e2'), (0.64, '#fafaf8')), 1200); h, l = mound(r1 - 0.0035, 0.026, po, 5, 110, flat_=0.1); [apply(o, T(0, 0, H - 0.022)) for o in (h, l)]; p.sculpt(h, 0, 'liquid', at=(0, 0, 0.004), shift=T(0, 0, 0.3), low=l)
    k = lambda z: r0 + 0.001 + (r1 - r0 - 0.003) * (z - 0.004) / (H - 0.034) + 0.0004; p.add(band([(k(0.014), 0.014), (k(0.074), 0.074)], printed('all', tagart('alumina_l', 'ALUMINA', 'Al2O3   REFINED   2 KG', '#f0eee6', '#9a3a14', 700, 320, 'archivo', '#2a2a2a'), under=('#c9c8c0', 0.5, 0), rough=0.45, dirt=D_(0.4, 0.004, 0.35)), n=20, arc=118, k=1.6)); p.ship(512, hold='jug', ao=0.02, icon=dict(az=-14, el=30))


@item
def gunpowder():
    p = Item('gunpowder', 6); r, H = 0.038, 0.090; tin = met('gpt', '#8a8272', 0.42, 0.9, 0.22, 0.6, '#c0b8a4', 0.4); p.add(band([(r + 0.0004, 0.004), (r + 0.0004, H - 0.004)], printed('gpl', LB.powder(), under=('#7a7264', 0.45, 0.9), rough=0.55, dirt=D_(0.5, 0.004, 0.5, '#2a1f14')), n=36, k=1.4), lathe([(0, 0.002), (r - 0.003, 0.002), (r - 0.001, 0.0), (r + 0.0014, 0.0015), (r + 0.0004, 0.004)], look=tin, n=36), lathe([(r + 0.0004, H - 0.004), (r + 0.0014, H - 0.0015), (r + 0.0004, H), (r - 0.0016, H - 0.0010), (r - 0.0018, H - 0.026)], look=tin, n=36)); po = mk('gpp', lambda g: dict(col=ramp3(g, voro(g, 620, out='Color') and nz(g, 700, 3), ((0.36, '#0a0a0b'), (0.5, '#1e1e20'), (0.66, '#48484c'))), rough=0.45, h=g.m('MULTIPLY', voro(g, 620), -1.0)), bump=0.0016); h, l = mound(r - 0.0015, 0.010, po, 5, 110); [apply(o, T(0, 0, H - 0.020)) for o in (h, l)]; p.sculpt(h, 0, 'liquid', at=(0, 0, 0.003), shift=T(0, 0, 0.3), low=l); h2, l2 = mound(0.032, 0.0115, po, 9, 110); [apply(o, T(0.040, -0.046, 0) @ S(1.15, 0.8, 1)) for o in (h2, l2)]; p.sculpt(h2, 0, low=l2); rr = random.Random(4); p.add([apply(chunk(rr.uniform(0.0008, 0.0020), 0.0014, 0.0010, po, i, 1, 0.7, 0.3), T(0.030 + rr.gauss(0, 0.030), -0.052 + rr.gauss(0, 0.014), 0.0006)) for i in range(16)])
    ld = lathe([(0, 0.0030), (r - 0.004, 0.0030), (r - 0.002, 0.0044), (r + 0.0018, 0.0044), (r + 0.0024, 0.0030), (r + 0.0024, -0.0060), (r + 0.0018, -0.0062), (r + 0.0016, 0.0020)], look=tin, n=32); p.part('lid', apply(ld, T(-0.046, -0.044, 0.0068) @ R(0, 0, 0)), at=(0, 0, H)); p.ship(512, hold='can', ao=0.015, define=dict(two_sided=True), icon=dict(az=-14, el=32))


# ------------------------------------------------------------------ out of the furnace
def ingot(id, name, stops, rough, metal, mark_, size=(0.170, 0.070, 0.040), pits=0.6, two=False, patina=None, dirt=0.5, notch=0):
    p = Item(id, 5); L_, W, H = size; pic = os.path.join(ART, id + '_st.png'); a = LB.Art(800, 300, '#000000', ss=1); [a.text(400, 110 if len(mark_) > 1 else 150, mark_[0], 'archivo', 150, '#ffffff', w=700)] and (a.text(400, 235, mark_[1], 'type', 70, '#ffffff', w=700) if len(mark_) > 1 else None); a.done().convert('RGB').filter(ImageFilter.GaussianBlur(1.6)).save(pic); lx, ly = L_ * 0.62, L_ * 0.62 * 300 / 800; zt = H
    def fn(g):
        s = sep(g, g.coord()); n = nz(g, 40, 6, 0.65); c = ramp3(g, g.m('ADD', g.m('MULTIPLY', n, 0.7), g.m('MULTIPLY', nz(g, 9, 3), 0.3)), stops); im = g.img(pic, comb(g, g.m('ADD', g.m('DIVIDE', s[0], lx), 0.5), g.m('ADD', g.m('DIVIDE', s[1], ly), 0.5)), True); im.node.extension = 'CLIP'; st = g.m('MULTIPLY', grey(g, im), g.ramp(s[2], zt - 0.006, zt - 0.004)); pit = g.ramp(voro(g, 210), 0.20, 0.10); pit = g.m('MULTIPLY', pit, g.ramp(nz(g, 30, 3), 0.48, 0.56))
        c = g.mix(g.m('MULTIPLY', st, 0.55), c, [q * 0.25 for q in lin(stops[0][1])]); c = g.mix(g.m('MULTIPLY', pit, 0.7), c, [q * 0.3 for q in lin(stops[0][1])]); R_ = g.m('ADD', rough, g.m('MULTIPLY', g.m('SUBTRACT', n, 0.5), 0.5), clamp=True); M_ = metal
        if patina: f = g.ramp(nz(g, 26, 6, 0.68), 0.60 - patina[1] * 0.2, 0.66 - patina[1] * 0.2); c = g.mix(f, c, ramp3(g, nz(g, 120, 5), ((0.35, patina[0]), (0.65, patina[2])))); R_ = g.lerp(f, R_, 0.88); M_ = g.lerp(f, metal, 0.1)
        fl = g.m('SINE', g.m('MULTIPLY', sep(g, warp(g, g.coord(), 9, 0.03))[0], 420)); return dict(col=c, rough=R_, metal=M_, h=g.m('SUBTRACT', g.m('ADD', g.m('MULTIPLY', nz(g, 90, 6, 0.65), 1.0), g.m('MULTIPLY', fl, 0.05)), g.m('ADD', g.m('MULTIPLY', st, 1.5), g.m('MULTIPLY', pit, 1.0 * pits))))
    m = mk(name, fn, bump=0.0014, dirt=dict(color='#1c1610', k=dirt, dist=0.004, haze=0.15), wear=dict(color=stops[2][1], rough=rough * 0.7, metal=metal, r=0.0022, k=0.4))
    bm = bmesh.new(); bmesh.ops.create_cube(bm, size=1.0); bmesh.ops.subdivide_edges(bm, edges=bm.edges[:], cuts=22, use_grid_fill=True)
    for v in bm.verts:
        x, y, z = v.co * 2; k = lambda q: 0.5 * (1.0 - 0.10 * (z + 1)); z1 = (z + 1) / 2; dish = -0.0030 * (1 - x ** 4) * (1 - y ** 4) if z > 0.98 else 0; nt = -0.012 * notch * math.exp(-((abs(x) - 0.42) / 0.07) ** 2) * (z > 0.98) ; tp = 1 - 0.17 * z1; tl = 1 - 0.09 * z1; m8 = (abs(x) ** 10 + abs(y) ** 10 + abs(z) ** 10) ** 0.1; s = max(abs(x), abs(y), abs(z)) / max(m8, 1e-6); v.co = Vector((x * s * L_ / 2 * tl, y * s * W / 2 * tp, (z * s + 1) / 2 * H + dish + nt)); v.co += Vector((N3(v.co.x * 40, v.co.y * 40, v.co.z * 40 + 3), N3(v.co.x * 40, v.co.y * 40, 7 + v.co.z * 40), 0.8 * N3(v.co.x * 34, v.co.y * 34, 1))) * 0.0010
    o = new_obj('ingot', bm, m); [setattr(q, 'use_smooth', True) for q in o.data.polygons]; box_uv(o); p.sculpt(o, 620); p.ship(512, hold='two', ao=0.02, cage=0.003, icon=dict(az=-30, el=34)); return p


@item
def iron_ingot(): ingot('iron_ingot', 'feI', ((0.36, '#2e2c2b'), (0.5, '#4a4745'), (0.66, '#716d69')), 0.58, 0.85, ('IRON', 'HC FOUNDRY'), patina=('#4a2210', 0.45, '#8a4a22'))
@item
def copper_ingot(): ingot('copper_ingot', 'cuI', ((0.36, '#6a2e18'), (0.5, '#a8542c'), (0.66, '#d07a4a')), 0.36, 1.0, ('COPPER', '99.5'), patina=('#2c5a4a', 0.10, '#5a9a80'))
@item
def steel_ingot(): ingot('steel_ingot', 'stI', ((0.36, '#5a6068'), (0.5, '#868c92'), (0.66, '#b4b8bc')), 0.30, 1.0, ('STEEL', 'GRADE 1045'), pits=0.3, patina=('#3a2a40', 0.06, '#5a4a6a'))
@item
def gold_ingot(): ingot('gold_ingot', 'auI', ((0.36, '#a8741c'), (0.5, '#dca638'), (0.66, '#f6cf6a')), 0.22, 1.0, ('GOLD', '999.9  1 KG'), size=(0.112, 0.052, 0.024), pits=0.25, dirt=0.3)
@item
def aluminium_ingot(): ingot('aluminium_ingot', 'alI', ((0.36, '#9a9c9e'), (0.5, '#c0c2c3'), (0.66, '#dedfdf')), 0.34, 1.0, ('AL', '99.7'), size=(0.180, 0.066, 0.034), pits=0.5, dirt=0.35, notch=1)


# ------------------------------------------------------------------ skins and cloth
@item
def hide():
    p = Item('hide', 5); fur = mk('fur', lambda g: (lambda s, st: dict(col=g.mix(g.m('MULTIPLY', g.ramp(g.m('ADD', g.m('ABSOLUTE', s[0]), g.m('MULTIPLY', st, 0.020)), 0.040, 0.018), 0.62), g.mix(g.ramp(g.m('ADD', g.m('ABSOLUTE', s[0]), g.m('MULTIPLY', nz(g, 9, 4), 0.10)), 0.21, 0.30), ramp3(g, st, ((0.32, '#3a2412'), (0.5, '#7a5230'), (0.68, '#b08a5a'))), ramp3(g, st, ((0.32, '#8a7250'), (0.5, '#c4ac84'), (0.68, '#e4d6b8')))), lin('#2a180c')), rough=0.95, h=st))(sep(g, g.coord('src')), g.m('ADD', g.m('MULTIPLY', nz(g, 1.0, 4, 0.62, warp(g, g.coord('src'), 9, 0.035), stretch=(170, 15, 1)), 0.72), g.m('MULTIPLY', nz(g, 14, 5), 0.28))), bump=0.0045, dirt=dict(color='#2a1a0c', k=0.4, dist=0.01, haze=0.35)); sk = mk('skinside', lambda g: dict(col=ramp3(g, nz(g, 18, 6, 0.65), ((0.34, '#a07a5a'), (0.5, '#cdae8a'), (0.66, '#e2cdb0'))), rough=0.75, h=nz(g, 60, 5)), bump=0.0015); K = [(0, .47), (.055, .46), (.085, .40), (.10, .34), (.17, .335), (.27, .38), (.33, .36), (.32, .31), (.24, .25), (.195, .16), (.19, 0), (.205, -.14), (.24, -.22), (.32, -.30), (.335, -.36), (.27, -.375), (.17, -.315), (.10, -.33), (.04, -.36), (.022, -.46), (0, -.475)]
    ol = [(x, y) for x, y, _ in curve([(x, y, 0) for x, y in K], 5)]; ys = [q[1] for q in ol]
    N = 110; bm = bmesh.new(); uvl = bm.loops.layers.uv.new('src'); poly = [Vector((x, y)) for x, y in ol] + [Vector((-x, y)) for x, y in ol[::-1]]
    from mathutils.geometry import delaunay_2d_cdt
    r = random.Random(5); B = [q for i, q in enumerate(poly) if (q - poly[i - 1]).length > 1e-5]; seg = []
    for a, b in zip(B, B[1:] + B[:1]):
        m = max(1, int((b - a).length / 0.012)); seg += [a.lerp(b, i / m) for i in range(m)]
    seg = [q + Vector((N3(q.x * 40, q.y * 40, 1), N3(q.x * 40, q.y * 40, 5))) * 0.006 for q in seg]; ins = lambda q: sum(((a.y > q.y) != (b.y > q.y)) and (q.x < (b.x - a.x) * (q.y - a.y) / (b.y - a.y + 1e-12) + a.x) for a, b in zip(seg, seg[1:] + seg[:1])) % 2
    def build(step):
        bd = seg if step < 0.02 else seg[::3]; P = list(bd); G_ = np.arange(-0.5, 0.5, step)
        for i, x in enumerate(G_):
            for y in G_ + (step / 2 if i % 2 else 0):
                q = Vector((x, y))
                if ins(q) and min((q - b).length for b in bd) > step * 0.6: P.append(q)
        V, E, F = delaunay_2d_cdt(P, [(i, (i + 1) % len(bd)) for i in range(len(bd))], [], 1, 1e-6)[:3]; return V, F
    def z(q): d = min((q - b).length for b in seg[::2]); e = math.exp(-d / 0.035); return 0.012 + 0.012 * N3(q.x * 5, q.y * 5, 2) + 0.007 * N3(q.x * 13, q.y * 13, 4) + 0.050 * e * max(0, N3(q.x * 6 + 3, q.y * 6, 9)) + 0.012 * max(0, 1 - abs(q.x) / 0.06) * math.exp(-(q.y / 0.4) ** 2)
    def surf(step, lk, dz, flip):
        V, F = build(step); bm = bmesh.new(); u = bm.loops.layers.uv.new('src'); vs = [bm.verts.new((q.x * 0.82, q.y * 0.86, z(q) + dz)) for q in V]
        for f in F:
            fc = bm.faces.new([vs[i] for i in (f if not flip else f[::-1])]); fc.smooth = True
            for l in fc.loops: l[u].uv = (l.vert.co.x, l.vert.co.y)
        return new_obj('hide', bm, lk)
    hi = surf(0.010, fur, 0, False); lo = surf(0.034, fur, 0, False); un = surf(0.034, sk, -0.0035, True); un['boost'] = 0.45; zz = bounds(un)[0].z; [apply(o, T(0, 0, -zz)) for o in (hi, lo, un)]; p.sculpt(hi, 0, low=lo); p.add(un); p.ship(1024, hold='cloth', ao=0.03, cage=0.010, define=dict(two_sided=True), icon=dict(az=-24, el=56))


@item
def leather():
    p = Item('leather', 5); lt_ = look('lthr', scan='brown_leather', size=0.22, tint='#d8b088', val=1.15, rough=0.62, dirt=dict(color='#2a1608', k=0.5, dist=0.006, haze=0.35), wear=dict(color='#c89a68', rough=0.8, r=0.002, k=0.35)); o = roll(0.010, 0.034, 0.240, lt_, 6, 0.110, 3, 30, 16); o.data.name = 'l'; m = o.modifiers.new('s', 'SOLIDIFY'); m.thickness = 0.0022; m.offset = 0; realize(o); z = bounds(o)[0].z; apply(o, T(0, 0, -z)); lo = prune(copy(o), 60, two=False); thin(lo, 1900); p.sculpt(o, 0, low=lo); cd = look_of('lcord', color='#3a2414', rough=0.7); r = 0.0372
    for x in (-0.062, 0.058): p.add(tube([(x + 0.003 * math.sin(t), r * math.sin(t), 0.0355 + r * math.cos(t)) for t in np.linspace(0, math.tau, 25)[:-1]], 0.0021, cd, 6, closed=True), tube(curve([(x, 0.004, 0.0725), (x + 0.012, -0.010, 0.0745), (x + 0.020, -0.026, 0.0660), (x + 0.018, -0.040, 0.0480)], 4), 0.0018, cd, 5), tube(curve([(x, 0.004, 0.0725), (x - 0.010, -0.014, 0.0745), (x - 0.012, -0.030, 0.0640)], 4), 0.0018, cd, 5), ico(0.0042, 2, cd, (1.3, 1, 0.8)) and apply(ico(0.0042, 2, cd, (1.3, 1, 0.8)), T(x, 0.002, 0.0735)))
    p.ship(512, hold='cloth', ao=0.02, cage=0.003, icon=dict(az=-28, el=36))


@item
def cloth():
    p = Item('cloth', 5); m = mk('clothw', lambda g: (lambda c, s: dict(col=g.mix(g.m('MULTIPLY', g.ramp(g.m('SINE', g.m('MULTIPLY', s[0], math.tau / 0.036)), 0.80, 0.86), 0.85), g.mix(g.ramp(grey(g, c), 0.05, 0.6), lin('#7d7460'), lin('#cfc6ae')), lin('#3a5a7a')), rough=0.95, nrm=phnor(g, 'rough_linen', 0.12, 1.0), h=nz(g, 40, 4)))(phmap(g, 'rough_linen', 0.12), sep(g, g.coord('src'))), bump=0.0005, dirt=dict(color='#4a3a26', k=0.5, dist=0.008, haze=0.35)); o = folded_strip(0.230, 0.180, 9, m, 0.0062, 3, 0.0038, 40); subsurf(o, 1); deform(o, lambda v: Vector((v.x, v.y + 0.0016 * N3(v.x * 30, v.z * 90), v.z + 0.004 * N3(v.x * 9, v.y * 9, 3) * (0.3 + v.z / 0.05)))); apply(o, T(0, 0, -bounds(o)[0].z)); lo = prune(copy(o), 60, two=True); thin(lo, 1900); p.sculpt(o, 0, low=lo); p.ship(512, hold='cloth', ao=0.02, cage=0.002, define=dict(two_sided=True), icon=dict(az=-28, el=36))


if __name__ == '__main__': go()
