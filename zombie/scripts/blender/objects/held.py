"""What is held in first person (assets/models/held). In Blender space here: +Z up the handle, +Y away from the player
(the muzzle, the cutting edge), +X to the right; the right fist closes at (0, 0, 0.03), the left at (0, 0, -0.075)."""
from kit import *

OUT = os.path.join(MODELS, 'held'); ANCH = {}


def out(name, objs, anchors=(), extra=()):
    nodes = [(None, mesh_data(o)) for o in objs]
    a = {k: v for k, v in anchors}
    for k in ('muzzle', 'foreGrip', 'lens'):
        if k in a: nodes.append((k, None, a[k]))
    write_glb(os.path.join(OUT, name + '.glb'), nodes); report(name, nodes)
    p = os.path.join(OUT, 'index.json'); d = json.load(open(p)); keep = {k: v for k, v in d[name]['anchors'].items() if k.startswith('item:')}
    d[name] = {'anchors': {**keep, **{k: [round(float(x), 4) for x in v] for k, v in a.items()}}}; s = json.dumps(d, separators=(',', ':')); open(p, 'w').write(s)


def centre(o, z, dz=0.0):
    """middle and size of the cut through `o` at height z"""
    v = verts(o); e = np.empty(len(o.data.edges) * 2, np.int32); o.data.edges.foreach_get('vertices', e); e = e.reshape(-1, 2); a, b = v[e[:, 0]], v[e[:, 1]]
    k = (a[:, 2] - z) * (b[:, 2] - z) < 0; a, b = a[k], b[k]; p = a + (b - a) * ((z - a[:, 2]) / (b[:, 2] - a[:, 2]))[:, None]
    return (p.max(0) + p.min(0)) / 2, p.max(0) - p.min(0)


def slab(o, z):
    c, s = centre(o, z); print('   at %.3f centre %s size %s' % (z, np.round(c, 4), np.round(s, 4)))


def scanned(o, name, res=2048, define=None):
    c, n, a = scan_maps(o.data.materials[0]); ship_maps(name, c, n, a, res); material(name, **(define or {}))
    o.data.materials.clear(); o.data.materials.append(bpy.data.materials.get(name) or bpy.data.materials.new(name))
    for p in o.data.polygons: p.material_index = 0
    return o


def tool(asset, name, m, tri, grip=(0.03, -0.06), res=2048, **k):
    """a scanned tool stood on its handle: `m` turns and scales it, then the handle is centred between the two fists"""
    clear(); o = join(scan(asset, '2k')); apply(o, m); decimate(o, tri)
    c = (centre(o, grip[0])[0] + centre(o, grip[1])[0]) / 2; apply(o, T(-c[0], -c[1], 0))
    for z in (0.03, -0.075): slab(o, z)
    return scanned(o, name, res, k or None)


# ------------------------------------------------------------------ scans
def bat(): out('bat', [tool('baseball_bat', 'held_bat', T(0, 0, 0.135) @ S(0.94), 2700)])
def axe(): out('axe', [tool('wooden_axe_02', 'held_axe', T(0, 0, 0.2) @ R(0, 0, 180) @ S(1.14), 2300)])
def hammer(): out('hammer', [tool('cross_pein_hammer', 'held_hammer', T(0, 0, 0.055) @ R(0, 0, 90) @ S(1.25), 2200)])
def sledgehammer(): out('sledgehammer', [tool('sledgehammer_01', 'held_sledge', T(0, 0, 0.62) @ R(0, 0, 90) @ S(0.95), 2600)])
def crowbar(): out('crowbar', [tool('crowbar_01', 'held_crowbar', T(0, 0, 0.13) @ R(0, 0, 180) @ S(1.25), 2300)])
def machete(): out('machete', [tool('machete', 'held_machete', T(0, 0, 0.095) @ R(0, 0, 180) @ S(0.9), 3000)])
def pickaxe(): out('pickaxe', [tool('picke_dirty_01', 'held_pickaxe', T(0, 0, 0.22) @ R(0, 0, 90) @ S(0.86), 5000)])


def pistol():
    clear(); o = scan('service_pistol', '2k', keep=['_a'], drop=['bullet', 'magazine']); mag = scan('service_pistol', '2k', keep=['magazine_empty'])[0]
    o = join(o); apply(o, T(0, 0.005, -0.012) @ R(0, 0, 90)); bpy.data.objects.remove(mag)
    scanned(o, 'held_pistol'); lo, hi = bounds(o)
    out('pistol', [o], [('muzzle', (0, 0.049, -hi.y)), ('aim', (0, 0.066, 0)), ('rest', (0, 0.018, 0))])


def rifle():
    clear(); m = T(0, 0.295, -0.040) @ R(0, 0, 90)
    gun = join(scan('bolt_action_rifle_7_62', '2k', drop=['scope', 'wrap', 'bullet'])); apply(gun, m); decimate(gun, 7000); scanned(gun, 'held_rifle')
    clear_ = [o for o in scan('bolt_action_rifle_7_62', '2k', keep=['scope', 'wrap'])]
    acc_mats = [x for x in clear_[0].data.materials]; o = join(clear_); apply(o, m)
    glass_ = [i for i, x in enumerate(o.data.materials) if 'glass' in x.name][0]
    c, n, a = scan_maps(acc_mats[0]); ship_maps('held_rifle_kit', c, n, a, 1024); material('held_rifle_kit'); material('held_rifle_lens', maps='held_rifle_kit', color=[0.5, 0.55, 0.6], rough=0.06, metal=0.2)
    for i in range(len(o.data.materials)): nm = 'held_rifle_lens' if i == glass_ else 'held_rifle_kit'; o.data.materials[i] = bpy.data.materials.get(nm) or bpy.data.materials.new(nm)
    v = np.array([o.data.vertices[k].co for p in o.data.polygons if p.material_index == glass_ for k in p.vertices]); eye = (v.max(0) + v.min(0)) / 2; print('  scope at', eye)
    decimate(o, 5200); lo, hi = bounds(gun)
    out('rifle', [gun, o], [('muzzle', (0, 0.012, -hi.y)), ('foreGrip', (0, -0.024, -0.32)), ('aim', (eye[0], eye[2], 0)), ('rest', (0, 0.036, 0))])


# ------------------------------------------------------------------ modelled
def steel(name, c='#1d1e21', rough=0.38, k=0.55, r=0.0012, bare='#8b8c8e', **o):
    return look(name, color=c, rough=rough, metal=1.0, wear=dict(color=bare, rough=0.32, metal=1.0, r=r, k=k, spots=0.12), dirt=dict(color='#1a1510', k=0.5, dist=0.01, haze=0.6), mottle=0.35, **o)


def shotgun():
    clear(); FINE[0] = 5.0
    blued = steel('blued', '#1a1b1f', 0.34, 0.6); parker = steel('parker', '#232426', 0.55, 0.45); bright = look('bright', color='#a3a5a8', rough=0.28, metal=1.0, dirt=dict(color='#1c1712', k=0.5, dist=0.008))
    wood = look('walnut', scan='dark_wood', size=0.9, sat=0.82, val=1.25, tint='#f0dcc4', rough=0.42, res='2k', mottle=0.3, wear=dict(color='#8a5c38', rough=0.6, r=0.0025, k=0.45, spots=0.1), dirt=dict(color='#140b06', k=0.7, dist=0.012, haze=0.6), bump=0.5)
    rubber = look('rubber', color='#17171a', rough=0.9, dirt=dict(color='#3b342a', k=0.5, dist=0.01)); red = look('hull', color='#7e1512', rough=0.42, dirt=dict(k=0.4, dist=0.01)); brass = look('brass', color='#b08a45', rough=0.3, metal=1.0, dirt=dict(color='#2b1d0c', k=0.5, dist=0.006))
    P = []
    # receiver: a milled block with a rounded top, the back sloping into the stock
    side = [(-0.012, 0.012), (0.0, 0.006), (0.188, 0.006), (0.188, 0.066), (0.02, 0.066), (-0.004, 0.056), (-0.014, 0.036)]
    rec = plate([(y, z) for y, z in side], 0.034, blued, b=0.0); apply(rec, R(0, 0, 90))
    cut(rec, box((0.012, 0.072, 0.026), (0.016, 0.092, 0.045), b=0)); cut(rec, box((0.022, 0.09, 0.012), (0, 0.105, 0.004), b=0)); bevel(rec, 0.0045, 3, 40); smooth(rec, 40); box_uv(rec); P.append(rec)
    P += [cyl(0.0115, 0.074, (0.004, 0.092, 0.045), bright, (90, 0, 0), 24), box((0.003, 0.02, 0.006), (0.0148, 0.072, 0.047), bright, b=0.0008), box((0.018, 0.084, 0.0025), (0, 0.105, 0.0075), bright, b=0.0008)]
    for y, z in ((0.012, 0.016), (0.058, 0.014)): P.append(cyl(0.0032, 0.0352, (0, y, z), bright, (0, 90, 0), 14, b=0.0006))
    P.append(cyl(0.0042, 0.039, (0, -0.001, 0.024), parker, (0, 90, 0), 16, b=0.001))              # safety
    # barrel, bored, with a bead; magazine tube, cap, clamp
    P.append(lathe([(0.0088, 0.70), (0.0088, 0.7365), (0.0098, 0.7375), (0.0107, 0.7365), (0.0107, 0.40), (0.0122, 0.24), (0.0142, 0.19), (0.0142, 0.17)], (0, 0, 0.05), blued, (-90, 0, 0), 32, angle=30))
    P.append(cyl(0.0086, 0.004, (0, 0.70, 0.05), rubber, (90, 0, 0), 20, b=0))
    P += [cyl(0.0014, 0.004, (0, 0.728, 0.0620), brass, n=10, b=0), lathe([(0, 0.0632), (0.0019, 0.0640), (0.0024, 0.0655), (0.0019, 0.0672), (0, 0.0680)], (0, 0.728, 0), brass, n=14)]
    P.append(cyl(0.0117, 0.43, (0, 0.395, 0.0215), blued, (90, 0, 0), 28))
    cap = [(0, 0.640), (0.008, 0.640), (0.0125, 0.636)] + [p for i in range(6) for p in ((0.0136, 0.634 - i * 0.004), (0.0128, 0.6325 - i * 0.004))] + [(0.0136, 0.610), (0.0117, 0.608)]
    P.append(lathe(cap[::-1], (0, 0, 0.0215), blued, (-90, 0, 0), 32))
    ring = loft([(0.576, 0.036, 0.031, 0.058, 0, 2.2), (0.604, 0.036, 0.031, 0.058, 0, 2.2)], blued, 28); cut(ring, cyl(0.0108, 0.08, (0, 0.59, 0.05), rot=(90, 0, 0), b=0)); bevel(ring, 0.0015, 2, 40); P.append(ring)
    for s in (1, -1): P.append(box((0.0022, 0.18, 0.009), (s * 0.0128, 0.25, 0.026), bright, b=0.0006))
    # the pump: a grooved sleeve of the same walnut
    pr = [(0.0125, 0.0), (0.0185, 0.0), (0.0208, 0.006)]
    for i in range(9): a = 0.016 + i * 0.0165; pr += [(0.0222, a), (0.0222, a + 0.009), (0.0196, a + 0.0115), (0.0196, a + 0.014)]
    pr += [(0.0222, 0.166), (0.0214, 0.182), (0.0185, 0.187), (0.0125, 0.187)]
    pump = lathe([(r, 0.352 + z) for r, z in pr], (0, 0, 0), wood, (-90, 0, 0), 36, b=0.0009, seg=2, angle=25); apply(pump, T(0, 0, 0.0205) @ S(0.98, 1, 1.06)); P.append(pump)
    # stock
    st = smooth_sections([(0.003, 0.032, 0.0335, 0.056, 0, 3.6, 16), (-0.022, 0.014, 0.0320, 0.053, 0, 2.9, 36), (-0.052, -0.020, 0.0335, 0.047, 0, 2.3, 34), (-0.085, -0.040, 0.0355, 0.052, 0, 2.2, 12), (-0.135, -0.042, 0.0385, 0.073, 0, 2.25, 2), (-0.23, -0.046, 0.0410, 0.102, 0, 2.35, 0), (-0.372, -0.053, 0.0420, 0.131, 0, 2.5, -3)], 6)
    P.append(loft(st, wood, 32, angle=50))
    pad = smooth_sections([(-0.3725, -0.053, 0.0415, 0.130, 0, 2.5, -3), (-0.3790, -0.0533, 0.0420, 0.131, 0, 2.5, -3), (-0.3965, -0.0538, 0.0420, 0.131, 0, 2.5, -3), (-0.4040, -0.054, 0.0360, 0.124, 0, 2.5, -3)], 2)
    P += [loft(pad, rubber, 32, angle=50), loft([(-0.3712, -0.053, 0.0424, 0.1315, 0, 2.5, -3), (-0.3735, -0.053, 0.0424, 0.1315, 0, 2.5, -3)], look('spacer', color='#cfc9ba', rough=0.6, dirt=dict(k=0.6, dist=0.01)), 32)]
    for i in range(3): P.append(box((0.0428, 0.0016, 0.10), (0, -0.382 - i * 0.0055, -0.0535), look('groove%d' % i, color='#050505', rough=1.0), b=0))
    # guard and trigger
    g = curve([(0, 0.0, 0.004), (0, -0.004, -0.012), (0, 0.004, -0.029), (0, 0.026, -0.036), (0, 0.052, -0.030), (0, 0.066, -0.012), (0, 0.075, 0.004)], 6)
    P.append(tube(g, 0.0017, parker, up=(1, 0, 0), profile=[(-3.4, -0.75), (3.4, -0.75), (3.6, 0), (3.4, 0.75), (-3.4, 0.75), (-3.6, 0)]))
    P.append(box((0.012, 0.096, 0.007), (0, 0.032, 0.005), parker, b=0.002))
    P.append(tube(curve([(0, 0.034, 0.008), (0, 0.036, -0.006), (0, 0.030, -0.018), (0, 0.034, -0.027)], 5), [0.0034] * 15 + [0.0026], bright, up=(1, 0, 0), profile=[(-1.1, -0.7), (0, -1), (1.1, -0.7), (1.1, 0.8), (-1.1, 0.8)]))
    # shells on the side of the receiver, where the player sees them
    P.append(box((0.003, 0.115, 0.034), (-0.0188, 0.093, 0.037), parker, b=0.001))
    for i in range(4):
        y = 0.053 + i * 0.0265; P += [lathe([(0, 0.0), (0.0098, 0.0), (0.0104, 0.001), (0.0104, 0.0024), (0.0099, 0.003), (0.0099, 0.0155)], (-0.0305, y, 0.0078), brass, n=22), lathe([(0.0097, 0.0155), (0.0097, 0.060), (0.0085, 0.0622), (0.0, 0.0615)], (-0.0305, y, 0.0078), red, n=22), lathe([(0.0101, 0.026), (0.0112, 0.0265), (0.0112, 0.0395), (0.0101, 0.040)], (-0.0305, y, 0.0078), rubber, n=22)]
    o = decimate(join(P), 11500); bake(o, 'held_shotgun', 2048, 6, ao_dist=0.05)
    out('shotgun', [o], [('muzzle', (0, 0.05, -0.738)), ('foreGrip', (0, -0.004, -0.455)), ('aim', (0, 0.072, 0)), ('rest', (0, 0.0, 0))])


def knife():
    clear(); FINE[0] = 5.0
    st_ = look('blade', color='#a7a9ab', rough=0.34, metal=1.0, streak=dict(color='#4a4a48', k=0.35), dirt=dict(color='#2b1d12', k=0.5, dist=0.012, haze=0.45), wear=dict(color='#d6d8da', rough=0.2, metal=1.0, r=0.0009, k=0.7))
    wood = look('scale', scan='rosewood_veneer1', size=0.35, tint='#a89078', sat=0.6, rough=0.7, wear=dict(color='#8a5a3a', rough=0.6, r=0.0018, k=0.5), dirt=dict(color='#120a06', k=0.6, dist=0.008, haze=0.4))
    brass = look('rivet', color='#b59355', rough=0.35, metal=1.0, dirt=dict(color='#2a1c0c', k=0.6, dist=0.004))
    zs = [0.058, 0.07, 0.09, 0.12, 0.15, 0.175, 0.195, 0.212, 0.226, 0.238, 0.2445]
    sp = [-0.0125, -0.0135, -0.0140, -0.0142, -0.0140, -0.0130, -0.0110, -0.0075, -0.0030, 0.0030, 0.0075]; ed = [0.0100, 0.0170, 0.0185, 0.0190, 0.0190, 0.0185, 0.0178, 0.0165, 0.0145, 0.0115, 0.0080]
    P = [blade([(z, a, b, 0.0036 * (1 - max(0, (z - 0.15)) * 5.5)) for z, a, b in zip(zs, sp, ed)], st_, 0.42)]
    grip = [(-0.083, -0.0125), (-0.086, 0.0), (-0.082, 0.0135), (-0.066, 0.0165), (-0.045, 0.0125), (-0.02, 0.0105), (0.01, 0.0125), (0.035, 0.0105), (0.05, 0.0125), (0.0585, 0.0165), (0.0585, -0.0130), (0.03, -0.0125), (0.0, -0.0135), (-0.03, -0.0130), (-0.06, -0.0115), (-0.075, -0.0125)]
    ol = [(p[1], p[0]) for p in grip]; tang = plate(ol, 0.0036, st_, b=0.0005); apply(tang, R(0, 0, 90)); P.append(tang)
    for s in (1, -1):
        sc = plate([(y * 0.985, z) for y, z in ol if z < 0.055] + [], 0.0085, wood, b=0.0036, seg=4, grain=2); apply(sc, T(s * 0.0058, 0, 0) @ R(0, 0, 90)); P.append(sc)
    for z in (-0.062, -0.012, 0.038): P.append(cyl(0.0033, 0.0206, (0, 0, z), brass, (0, 90, 0), 16, b=0.0005))
    o = join(P); bake(o, 'held_knife', 1024, 16, ao_dist=0.03); out('knife', [o])


def pipe():
    clear(); FINE[0] = 5.0
    iron = look('iron', scan='rusty_metal_02', size=0.5, tint='#b7aea6', sat=0.85, metal=0.75, rough=0.62, res='2k', wear=dict(color='#8d8c8a', rough=0.35, metal=1.0, r=0.0015, k=0.6, spots=0.1), dirt=dict(color='#1c120b', k=0.6, dist=0.02))
    tee = look('tee', color='#2b2a2a', rough=0.62, metal=0.85, rust=dict(k=0.35, scale=26, r=0.002), wear=dict(color='#77767a', rough=0.4, metal=1.0, r=0.002, k=0.5), grit=0.4)
    cloth = look('cloth', scan='rough_linen', size=0.22, color='#4a4438', rough=0.95, dirt=dict(color='#15100b', k=0.7, dist=0.006, haze=0.7))
    r = 0.0166; P = [lathe([(0.0128, -0.10), (0.0128, -0.128), (r - 0.0008, -0.128), (r, -0.1265), (r, 0.455)], look=iron, n=30, angle=30), cyl(0.0126, 0.003, (0, 0, -0.105), look('hole', color='#070504', rough=1), n=18, b=0)]
    th = [(r + 0.0002, 0.44)]
    for i in range(9): th += [(r + 0.0002, 0.440 + i * 0.0023), (r - 0.0011, 0.44115 + i * 0.0023)]
    P.append(lathe(th, look=iron, n=30, angle=20))
    # a tee fitting on the end
    P.append(lathe([(0.0166, 0.456), (0.0215, 0.456), (0.0228, 0.458), (0.0228, 0.4665), (0.0212, 0.4685), (0.0200, 0.471), (0.0200, 0.515), (0.0212, 0.5175), (0.0228, 0.5195), (0.0228, 0.528), (0.0215, 0.530), (0.0168, 0.530), (0.0160, 0.505), (0, 0.505)], look=tee, n=32, angle=32))
    P.append(lathe([(0.0196, 0.0), (0.0196, 0.026), (0.0212, 0.0285), (0.0228, 0.0305), (0.0228, 0.039), (0.0215, 0.041), (0.0168, 0.041), (0.0160, 0.022), (0, 0.022)], (0, 0, 0.493), tee, (-90, 0, 0), 32, angle=32))
    P.append(wrap(r + 0.0004, -0.095, 0.115, cloth, 0.021, 0.0022, 30, 0.0011))
    o = join(P); bake(o, 'held_pipe', 1024, 16, ao_dist=0.05); out('pipe', [o])


def bat_nails():
    b = tool('baseball_bat', 'held_bat', T(0, 0, 0.135) @ S(0.94), 2700); bpy.context.view_layer.update()
    iron = look('nail', color='#5b5450', rough=0.5, metal=0.9, rust=dict(k=0.5, scale=60, r=0.001), wear=dict(color='#a3a3a5', rough=0.3, metal=1.0, r=0.0008, k=0.6)); rnd = random.Random(11); P = []
    def rad(z): c, s = centre(b, z, 0.01); return c, max(s[0], s[1]) / 2
    for i in range(17):
        z = 0.47 + (i % 6) * 0.046 + rnd.uniform(-0.012, 0.012); a = i * 137.5 + rnd.uniform(-14, 14); c, r = rad(z); L = 0.052 + rnd.uniform(-0.008, 0.014); tilt = rnd.uniform(-16, 16)
        n = lathe([(0, r - 0.02), (0.0019, r - 0.02), (0.0019, r + L - 0.008), (0.0004, r + L)], look=iron, n=8, angle=30)
        h = lathe([(0, -r - 0.0028), (0.0046, -r - 0.0024), (0.0048, -r - 0.0012), (0.0044, -r + 0.0002), (0, -r + 0.0002)], look=iron, n=12, angle=30)
        m = T(c[0], c[1], z) @ R(0, 0, a) @ R(0, 90 + tilt * 0.5, 0) @ R(tilt * 0.4, 0, 0)
        for q in (n, h): apply(q, m); P.append(q)
    # three turns of barbed wire
    pts = []
    for i in range(90): t = i / 89; z = 0.535 + t * 0.10; c, r = rad(z); a = t * math.tau * 3.4; k = r + 0.0016 + 0.0022 * abs(math.sin(a * 2.3 + 1)); pts.append((c[0] + math.cos(a) * k, c[1] + math.sin(a) * k, z + 0.004 * math.sin(a * 1.7)))
    P.append(tube(pts, 0.0011, iron, 6))
    for i in range(6, 88, 9):
        p = Vector(pts[i]); d = (Vector(pts[i + 1]) - p).normalized(); up = Vector((p.x, p.y, 0)).normalized()
        P.append(tube(curve([tuple(p + up * 0.012 + d * 0.004), tuple(p + up * 0.002 - d * 0.002), tuple(p + up * 0.003 + Vector((0, 0, 0.002))), tuple(p + up * 0.010 + Vector((0, 0, 0.012)) - d * 0.003)], 3), 0.0008, iron, 5))
    o = join(P); bake(o, 'held_nails', 512, 24, ao_dist=0.02, margin=0.006); out('bat_nails', [b, o])


def flashlight():
    clear(); FINE[0] = 5.0
    al = look('anod', color='#26272a', rough=0.42, metal=0.9, wear=dict(color='#a9abad', rough=0.35, metal=1.0, r=0.0012, k=0.6, spots=0.1), dirt=dict(color='#2a231a', k=0.5, dist=0.006))
    rub = look('rub', color='#151517', rough=0.85, dirt=dict(color='#4a4030', k=0.5, dist=0.004)); chrome = look('chrome', color='#d8dadc', rough=0.12, metal=1.0)
    # along +Y: tail at -0.139, lens at +0.137
    pr = [(0, -0.139), (0.0150, -0.139), (0.0172, -0.1365)] + [p for i in range(5) for p in ((0.0180, -0.134 + i * 0.0042), (0.0168, -0.1325 + i * 0.0042))] + [(0.0180, -0.112), (0.0180, -0.108), (0.0166, -0.1065)]
    a0 = -0.100
    for i in range(34): pr += [(0.0172, a0 + i * 0.0036), (0.0161, a0 + 0.0018 + i * 0.0036)]
    pr += [(0.0166, 0.026), (0.0166, 0.052), (0.0180, 0.054), (0.0180, 0.060), (0.0172, 0.062), (0.0186, 0.070), (0.0232, 0.088), (0.0245, 0.094)]
    for i in range(5): pr += [(0.0250, 0.097 + i * 0.0048), (0.0238, 0.0988 + i * 0.0048)]
    pr += [(0.0250, 0.122), (0.0252, 0.1345), (0.0244, 0.137), (0.0222, 0.1365), (0.0220, 0.131)]
    body = lathe(pr, look=al, rot=(-90, 0, 0), n=40, angle=28)
    refl = lathe([(0.0220, 0.131), (0.0205, 0.125), (0.0165, 0.114), (0.0095, 0.105), (0.0045, 0.103), (0, 0.103)], look=chrome, rot=(-90, 0, 0), n=32)
    P = [body, refl, box((0.011, 0.020, 0.005), (0, 0.040, 0.0170), rub, b=0.0022, seg=3), box((0.016, 0.028, 0.003), (0, 0.040, 0.0160), al, b=0.001)]
    P.append(tube([(0.0, -0.139, 0.006), (0.0, -0.1485, 0.006), (0.0, -0.1505, 0.0), (0.0, -0.1485, -0.006), (0.0, -0.139, -0.006)], 0.0013, al, 8))
    o = join(P); bake(o, 'held_flashlight', 1024, 16, ao_dist=0.03)
    material('obj_bulb', color=[1.0, 0.86, 0.62], rough=0.3, emission=[1.0, 0.8, 0.5], energy=1.6); material('obj_glass', color=[0.75, 0.82, 0.82], rough=0.05, alpha='blend', opacity=0.16)
    b = lathe([(0, 0.103), (0.0022, 0.104), (0.0026, 0.108), (0.0018, 0.1115), (0, 0.1125)], look=bpy.data.materials.new('obj_bulb'), rot=(-90, 0, 0), n=14); g = lathe([(0.0220, 0.1335), (0, 0.1340)], look=bpy.data.materials.new('obj_glass'), rot=(-90, 0, 0), n=32)
    out('flashlight', [o, b, g], [('lens', (0, 0, -0.136))])


def generic():
    clear(); FINE[0] = 5.0
    cv = look('canvas', scan='hessian_380', size=0.16, color='#6e6448', rough=0.95, dirt=dict(color='#1d160d', k=0.6, dist=0.02, haze=0.6), wear=dict(color='#a39a7c', rough=0.95, r=0.003, k=0.4)); st_ = look('strap', scan='hessian_380', size=0.09, color='#4b4230', rough=0.9, dirt=dict(k=0.6, dist=0.01)); br = look('buckle', color='#8a7a55', rough=0.4, metal=1.0, dirt=dict(k=0.6, dist=0.006))
    b = box((0.096, 0.062, 0.112), look=cv, b=0.016, seg=4); subsurf(b, 1); wobble(b, 0.0075, 26, 3); wobble(b, 0.003, 70, 8); box_uv(b, 2)
    flap = sheet(lambda u, v: ((u - 0.5) * 0.102, 0.030 + 0.006 * math.sin(v * 3) - (0.066 * max(0.0, 1 - v * 2.6)), 0.058 + 0.004 * math.sin(u * 9) * (1 - v) - 0.062 * max(0.0, v - 0.36) / 0.64 + 0.004 * math.sin(v * math.pi)), 18, 22, cv, (0.1, 0.13), 0.0026); wobble(flap, 0.003, 40, 5); box_uv(flap, 2)
    P = [b, flap]
    for s in (1, -1): P += [box((0.013, 0.0022, 0.075), (s * 0.026, 0.0395, 0.018), st_, b=0.0008), box((0.018, 0.004, 0.012), (s * 0.026, 0.0405, 0.0), br, b=0.0015)]
    o = join(P); bake(o, 'held_generic', 512, 24, ao_dist=0.05); out('generic', [o])


ALL = [bat, axe, hammer, sledgehammer, crowbar, machete, pickaxe, pistol, rifle, shotgun, knife, pipe, bat_nails, flashlight, generic]
if __name__ == '__main__':
    want = sys.argv[1:]
    for f in ALL:
        if not want or f.__name__ in want: f()
    write_credits()
