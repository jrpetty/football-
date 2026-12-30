"""Things to read, seeds, small belongings."""
from contents import *
from cloths import twine_round
import labels3 as LB
import produce

REG.clear()


def paged(name='pages', col='#d8cdb0', dark='#8f8160', pitch=2600):
    """the cut edge of a wad of paper: fine lines along the sheets, a thumbed brown towards the corners"""
    def fn(g):
        x, y, z = sep(g, g.coord())[:3]; n = nz(g, 1.0, 3, 0.6, stretch=(6, 6, pitch)); c = g.mix(g.ramp(n, 0.36, 0.64), lin(dark), lin(col)); c = g.mix(g.m('MULTIPLY', g.ramp(nz(g, 40, 5), 0.5, 0.7), 0.35), c, lin('#7a6038')); return dict(col=c, rough=0.95, h=n)
    return mk(name, fn, bump=0.0004, dirt=dict(color='#4a3a22', k=0.35, dist=0.004, haze=0.3))


def folio(p, id, art, W, H, T_, spans, th=0.0005, over=0.0, inset=0.0015, spine=0.0, f=None, nx=18, ny=10, board='#8a7a5a', page='#d8cdb0', rough=0.36, lift=None, k=1.5, pitch=2600, **pk):
    """a closed book lying on its back, its head away from us. spans = (back, spine, front) widths in the picture; f bends the whole of it, lift the front cover alone"""
    b, s, fr = spans; tot = b + s + fr; hw = W / 2; P = [(hw - W * i / nx, 0.0, b * i / nx / tot) for i in range(nx + 1)]; ns = 8
    P += [(-hw - spine * math.sin(math.pi * i / ns) if spine >= 0 else -hw + spine * -math.sin(math.pi * i / ns), T_ * i / ns, (b + s * i / ns) / tot) for i in range(1, ns)] if T_ > 0.002 else []
    P += [(-hw + W * i / nx, T_, (b + s + fr * i / nx) / tot) for i in range(nx + 1)]; m = len(P) - 1; f = f or (lambda v: v); lift = lift or (lambda x, y: 0.0)
    def pt(i, v, d=0.0):
        x, z, _ = P[i]; y = (v - .5) * H; front = i > nx + ns - 1; back = i <= nx
        z += (d if back else -d if front else 0); x += 0 if (back or front) else d
        return f(Vector((x, y, z + (lift(x / W + .5, v) if front else 0.0))))
    lk = printed(id + 'c', art, under=('#cfc6b0', 0.9, 0.0), rough=rough, crinkle=0.15, dirt=D_(0.45, 0.004, 0.3, '#4a3c26'), wear=dict(color='#cdc4ae', rough=0.9, r=0.0012, k=0.35), **pk); out = sheet(lambda u, v: pt(int(round(u * m)), v), m, ny, lk, (1, 1)); uv = out.data.uv_layers['src'].data
    for l, q in zip(out.data.loops, uv): i, j = divmod(l.vertex_index, ny + 1); q.uv = (P[i][2], j / ny)
    out['aspect'] = 1.0 * (2 * W + max(T_, 0.002)) / H; isl(out, k); bd = look(id + 'b', color=board, rough=0.9, dirt=D_(0.4, 0.004, 0.3)); inn = sheet(lambda u, v: pt(m - int(round(u * m)), v, th), m, max(4, ny // 2), bd, (2 * W, H)); inn['boost'] = 0.35
    rim = []
    for v in (0, 1): rim.append(sheet(lambda u, w, v=v: pt(int(round((u if v else 1 - u) * m)), v, th * (1 - w) if v else th * (1 - w)), m, 1, bd, (2 * W, th)))
    for i in (0, m): rim.append(sheet(lambda u, w, i=i: pt(i, u if i else 1 - u, th * (1 - w)), ny, 1, bd, (H, th)))
    pg = paged(id + 'p', page, pitch=pitch); w2 = W - over - inset; n = 12
    blk = box((w2, H - over * 2 - inset * 2 * (over > 0) - 0.0006, T_ - th * 2 - 0.0001), (0, 0, 0), pg, b=0); bm = bmesh.new(); bm.from_mesh(blk.data); [bmesh.ops.bisect_plane(bm, geom=bm.verts[:] + bm.edges[:] + bm.faces[:], plane_co=(-w2 / 2 + w2 * i / n, 0, 0), plane_no=(1, 0, 0)) for i in range(1, n)]; bm.to_mesh(blk.data); bm.free()
    for v in blk.data.vertices: u = (v.co.x + hw) / W; v.co = f(Vector((v.co.x - (over + inset) / 2 * (1 if over == 0 else 0) + (-0.0004), v.co.y, v.co.z + T_ / 2 + (0.5 * lift(min(1, u), v.co.y / H + .5) if v.co.z > 0 else 0.0))))
    blk['boost'] = 0.6; o = [out, inn, *rim, blk]; z = min(bounds(x)[0].z for x in o); [apply(x, T(0, 0, -z)) for x in o]; p.add(*o); return o


def curl(a, tw=0.0, W=0.2, H=0.27): return lambda v: Vector((v.x, v.y, v.z + a * (max(0, v.x / W + 0.1) ** 2) + a * 0.35 * (max(0, -v.x / W)) ** 2 + tw * v.x * v.y / W / H * 4))


@item
def magazine():
    p = Item('magazine', 6); folio(p, 'mg', LB.magazine(), 0.200, 0.264, 0.0046, (760, 0.001, 760), th=0.00018, spine=0.0008, f=curl(0.010, 0.0012), lift=lambda x, v: 0.014 * max(0, x - 0.55) ** 2 * 4.6 * (1.25 - v), nx=22, ny=14, rough=0.24, page='#d9d3c4', pitch=1600)
    [p.add(tb([(-0.1006, y - 0.006, 0.0022), (-0.1012, y - 0.0055, 0.0024), (-0.1012, y + 0.0055, 0.0024), (-0.1006, y + 0.006, 0.0022)], 0.0003, 'steel', 5)) for y in (-0.06, 0.06)]; p.ship(512, hold='flat', ao=0.02, icon=dict(az=-20, el=58), define=dict(two_sided=True))
@item
def book_firearms():
    p = Item('book_firearms', 6); folio(p, 'gm', LB.guns_mag(), 0.200, 0.264, 0.0052, (760, 0.001, 760), th=0.00018, spine=0.0008, f=curl(0.006, -0.0016), lift=lambda x, v: 0.020 * max(0, x - 0.5) ** 2 * 4 * max(0, 0.75 - v), nx=22, ny=14, rough=0.24, page='#d9d3c4', pitch=1600); p.ship(512, hold='flat', ao=0.02, icon=dict(az=22, el=58), define=dict(two_sided=True))
@item
def novel():
    p = Item('novel', 6); folio(p, 'nv', LB.b_novel(), 0.106, 0.174, 0.028, (620, 170, 620), th=0.0004, spine=-0.0030, f=curl(0.004, 0.0010, 0.106, 0.174), lift=lambda x, v: 0.020 * max(0, x - 0.35) ** 2 * (1.2 - 0.5 * v), nx=16, ny=12, rough=0.30, page='#cdbb90'); p.ship(512, hold='flat', ao=0.02, icon=dict(az=30, el=42))
@item
def book_carpentry():
    p = Item('book_carpentry', 6); folio(p, 'cb', LB.b_carp(), 0.190, 0.262, 0.0215, (700, 110, 700), th=0.0022, over=0.0025, spine=0.0030, nx=8, ny=4, rough=0.42, f=lambda v: v); p.ship(512, hold='flat', ao=0.02, icon=dict(az=28, el=44))
@item
def book_engineering():
    p = Item('book_engineering', 6); folio(p, 'eb', LB.b_eng(), 0.196, 0.262, 0.042, (720, 170, 720), th=0.0026, over=0.003, spine=0.0050, nx=8, ny=4, rough=0.36); tabs = [box((0.016, 0.010, 0.0002), (0.1005, y, z), look("tab" + c, color=c, rough=0.8), b=0) for y, z, c in ((0.07, 0.030, '#e8c83a'), (0.02, 0.022, '#d8584a'), (-0.05, 0.013, '#6ab04a'))]; p.add(*tabs); p.ship(512, hold='flat', ao=0.02, icon=dict(az=30, el=40))
@item
def book_firstaid():
    p = Item('book_firstaid', 6); folio(p, 'fb', LB.b_aid(), 0.140, 0.200, 0.016, (700, 90, 700), th=0.0005, spine=-0.0010, f=curl(0.006, 0.0022, 0.14, 0.20), lift=lambda x, v: 0.014 * max(0, x - 0.4) ** 2 * 2.4 * (1.1 - v), nx=16, ny=12, rough=0.62); p.ship(512, hold='flat', ao=0.02, icon=dict(az=-24, el=48))
@item
def book_scavenging():
    p = Item('book_scavenging', 6); folio(p, 'sb', LB.b_scav(), 0.150, 0.226, 0.018, (660, 84, 660), th=0.0005, spine=-0.0012, f=curl(0.005, -0.0016, 0.15, 0.226), lift=lambda x, v: 0.018 * max(0, x - 0.45) ** 2 * 2.6 * (0.3 + v), nx=16, ny=12, rough=0.34); p.ship(512, hold='flat', ao=0.02, icon=dict(az=26, el=48))


# ------------------------------------------------------------------ seeds
def packet(k, tilt=0):
    p = Item('seeds_' + k, 6); W, H = 0.081, 0.114; sd = len(k); lk = printed('sd', LB.VER['seed_' + k](), under=('#d9ceb0', 0.95, 0.0), rough=0.62, fibre=0.5, crinkle=0.5, dirt=D_(0.4, 0.003, 0.4, '#5a4526')); nx, ny = 32, 20
    def f(u, v):
        s = u * 2 if u <= .5 else 2 - u * 2; top = u <= .5; x = (s - .5) * W; y = (v - .5) * H; e = max(0, 1 - abs(2 * s - 1) ** 3.5) * max(0, 1 - abs(2 * v - 1) ** 5); low = math.exp(-((v - 0.26) / 0.22) ** 2); z = e * (0.0018 + 0.0042 * low) * (1 if top else -0.45); z += e * 0.0011 * N3(x * 90, y * 90, sd) * low + 0.0009 * N3(x * 26, y * 26, sd + 3)
        return x, y - 0.0010 * e * math.copysign(1, v - .5), z + 0.0022 + 0.004 * max(0, v - 0.82) ** 1.2 * (3 if k in ('corn', 'hemp', 'tomato') else 1)
    o = sheet(f, nx, ny, lk, (1, 1)); uv = o.data.uv_layers['src'].data
    for l, q in zip(o.data.loops, uv): i, j = divmod(l.vertex_index, ny + 1); q.uv = (i / nx, j / ny)
    o['aspect'] = 2 * W / H; isl(o, 1.0); apply(o, T(0, 0, -bounds(o)[0].z)); p.add(o); p.ship(512, hold='flat', ao=0.01, icon=dict(az=-16, el=62, roll=4))


for _k in LB.SEEDS:
    def _f(k=_k): packet(k)
    REG['seeds_' + _k] = _f
for _f in list(REG.values()): _f.__module__ = __name__


@item
def seeds_potato():
    p = Item('seeds_potato', 7); r = random.Random(4); his = []
    sp = mk('spudskin', lambda g: dict(col=ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 60, 6, 0.65), 0.7), g.m('MULTIPLY', nz(g, 9, 3), 0.3)), ((0.36, '#5a4124'), (0.47, '#94713f'), (0.60, '#b8975c'))), rough=0.85, h=g.m('ADD', nz(g, 160, 5), g.m('MULTIPLY', nz(g, 700, 2), 0.4))), bump=0.0012, dirt=dict(color='#3a2a18', k=0.8, dist=0.004, haze=0.6)); shoot = look('shoot', color='#b9a6a0', rough=0.6, dirt=D_(0.3, 0.003, 0.2, '#6a7a3a')); tip = look('shoott', color='#7a4a6a', rough=0.6)
    for i, (x, y, a, s) in enumerate(((-0.036, 0.006, 20, 1.0), (0.034, 0.016, -30, 0.92), (0.004, -0.036, 75, 0.84))):
        o = ico(0.026, 5, sp, (1.32 * s, 1.0 * s, 0.86 * s)); puffed(o, 0.005, 26, i * 7); eyes = []
        for _ in range(7): d = Vector((r.uniform(-1, 1), r.uniform(-1, 1), r.uniform(-.2, 1))).normalized(); eyes.append(d)
        for v in o.data.vertices:
            q = v.co.normalized()
            for d in eyes: v.co -= q * 0.0022 * math.exp(-((q - d).length / 0.13) ** 2)
        spr = []
        for d in eyes[:4]:
            i_ = min(range(len(o.data.vertices)), key=lambda j: (o.data.vertices[j].co.normalized() - d).length); c = o.data.vertices[i_].co.copy(); L_ = r.uniform(0.007, 0.016); w = Vector((r.uniform(-.4, .4), r.uniform(-.4, .4), 0.7)); pts_ = [c - d * 0.001 + (d * t + w * t * t * 0.6) * L_ for t in np.linspace(0, 1, 5)]; spr += [tube(pts_, [0.0022, 0.0021, 0.0019, 0.0017, 0.0010], shoot, 6)]; [spr.append(ico(0.0014, 1, tip, (1, 1, 1.3))) or apply(spr[-1], T(*(pts_[-1] + Vector((r.uniform(-.001, .001), r.uniform(-.001, .001), 0.0004)))) ) for _ in range(2)]
        M = T(x, y, 0) @ R(0, 0, a); [apply(q, M) for q in [o, *spr]]; dz = -bounds(o)[0].z; [apply(q, T(0, 0, dz)) for q in [o, *spr]]; p.sculpt(o, 420); p.add(*spr)
    tag = sheet(lambda u, v: (-0.046 + u * 0.062, -0.074 + v * 0.036, 0.0012 + 0.0035 * u * u + 0.0012 * math.sin(u * 5 + v)), 8, 4, printed('tg', LB.spud_tag(), under=('#bfa878', 0.95, 0), rough=0.9, fibre=0.6, crinkle=0.4, dirt=D_(0.4, 0.003, 0.4)), (1, 1)); uv = tag.data.uv_layers['src'].data
    for l, q in zip(tag.data.loops, uv): i, j = divmod(l.vertex_index, 5); q.uv = (i / 8, j / 4)
    tag['aspect'] = 0.062 / 0.036; isl(tag, 1.5); m = tag.modifiers.new('s', 'SOLIDIFY'); m.thickness = 0.0006; m.offset = -1; apply(tag, R(0, 0, 7)); st = twine_round(curve([(-0.042, -0.060, 0.003), (-0.052, -0.050, 0.004), (-0.056, -0.028, 0.010), (-0.066, -0.004, 0.018), (-0.050, 0.010, 0.030), (-0.030, 0.004, 0.0475)], 4), 0.0011, look_of('tw', color='#a88a58', rough=1.0), 2, 4); p.add(tag, *st); p.ship(512, hold='two', ao=0.02, icon=dict(az=-14, el=36), define=dict(two_sided=True))


# ------------------------------------------------------------------ belongings
@item
def cigarettes():
    p = Item('cigarettes', 6); W, D, H = 0.055, 0.0225, 0.087; a = LB.smokes(); lk = printed('sm', a, under=('#d8d2c2', 0.9, 0), rough=0.34, crinkle=0.15, dirt=D_(0.35, 0.002, 0.3, '#5a4a30'), wear=dict(color='#d8d2c2', rough=0.9, r=0.0006, k=0.3)); inn = look('smi', color='#d6d0be', rough=0.9, dirt=D_(0.5, 0.004, 0.3)); foil = look('foil', color='#b8b4a8', rough=0.35, metal=0.8, dirt=D_(0.4, 0.003, 0.2)); u = lambda x: x / 840; v = lambda y: 1 - y / 512; ts = 0.0005
    def wall(pts_, uvs, k=1.4):
        bm = bmesh.new(); L_ = bm.loops.layers.uv.new('src'); f = bm.faces.new([bm.verts.new(q) for q in pts_]); [setattr(l[L_], 'uv', q) for l, q in zip(f.loops, uvs)]; o = new_obj('w', bm, lk); m = o.modifiers.new('s', 'SOLIDIFY'); m.thickness = ts; m.offset = -1; o['aspect'] = 840 / 512; return isl(o, k)
    hw, hd = W / 2, D / 2; hf, hb = H * 0.70, H * 0.80                               # the cut runs from low in front to high behind
    vf = lambda z: 1 - 512 / 512 * (1 - z / H); r1 = [wall([(-hw, -hd, 0), (hw, -hd, 0), (hw, -hd, hf), (-hw, -hd, hf)], [(0, vf(0)), (u(330), vf(0)), (u(330), vf(hf)), (0, vf(hf))]), wall([(hw, hd, 0), (-hw, hd, 0), (-hw, hd, hb), (hw, hd, hb)], [(0, vf(0)), (u(330), vf(0)), (u(330), vf(hb)), (0, vf(hb))], 0.7)]
    for s in (1, -1): q = [(s * hw, -hd * s, 0), (s * hw, hd * s, 0), (s * hw, hd * s, hb if s > 0 else hf), (s * hw, -hd * s, hf if s > 0 else hb)]; r1.append(wall(q, [(u(336 if True else 0), vf(0)), (u(470), vf(0)), (u(470), vf(q[2][2])), (u(336), vf(q[3][2]))], 1.0))
    inner = [bx((W - 0.0022, 0.0004, 0.020), (0, -hd + 0.0010, hf + 0.004), inn, b=0), bx((0.0004, D - 0.002, 0.016), (-hw + 0.001, 0, hf + 0.003), inn, b=0), bx((0.0004, D - 0.002, 0.016), (hw - 0.001, 0, hf + 0.003), inn, b=0), bx((W - 0.002, D - 0.002, 0.0005), (0, 0, 0.0004), inn, b=0), sheet(lambda a_, b_: ((a_ - .5) * (W - 0.004), hd - 0.0016 - 0.0006 * N3(a_ * 9, b_ * 5), hb - 0.012 + b_ * 0.014 + 0.0025 * N3(a_ * 14, 3)), 12, 3, foil, (W, 0.02))]; p.add(*r1, *inner)
    hl = H - hb; e = []; lf = H - hf                                                 # the lid, modelled shut, its hinge at the back
    e += [wall([(-hw, -hd, hf), (hw, -hd, hf), (hw, -hd, H), (-hw, -hd, H)], [(0, vf(hf)), (u(330), vf(hf)), (u(330), 1), (0, 1)]), wall([(hw, hd, hb), (-hw, hd, hb), (-hw, hd, H), (hw, hd, H)], [(0, vf(hb)), (u(330), vf(hb)), (u(330), 1), (0, 1)], 0.7), wall([(-hw, -hd, H), (hw, -hd, H), (hw, hd, H), (-hw, hd, H)], [(u(480), v(134)), (u(810), v(134)), (u(810), v(0)), (u(480), v(0))])]
    for s in (1, -1): q = [(s * hw, -hd * s, hf if s > 0 else hb), (s * hw, hd * s, hb if s > 0 else hf), (s * hw, hd * s, H), (s * hw, -hd * s, H)]; e.append(wall(q, [(u(336), vf(q[0][2])), (u(470), vf(q[1][2])), (u(470), 1), (u(336), 1)], 1.0))
    M = T(0, hd, hb) @ R(-118, 0, 0) @ T(0, -hd, -hb); [apply(realize(o) or o, M) for o in e]; p.part('lid', *e, at=(0, hd, hb)); cork = mk('cork', lambda g: dict(col=g.mix(g.ramp(voro(g, 900), 0.1, 0.4), lin('#e0b878'), lin('#b87a34')), rough=0.85), bump=0.0002); wh = look('cigp', color='#dedad0', rough=0.95); fl = look('filt', color='#d8ccb0', rough=1.0); r = random.Random(3); n = 0
    for row, (m, y) in enumerate(((7, -0.0068), (6, 0.0), (7, 0.0068))):
        for i in range(m):
            if (row, i) in ((0, 2), (0, 3), (1, 5), (2, 0), (0, 6), (1, 2)): continue
            n += 1; x = (i - (m - 1) / 2) * 0.00755; z = hf + 0.0145 + r.uniform(-0.001, 0.0012) + (0.012 if (row, i) == (0, 1) else 0.004 if (row, i) == (0, 4) else 0); c = [lathe([(0.0039, z - 0.056), (0.0039, z - 0.024)], (x, y, 0), wh, n=9), lathe([(0.00395, z - 0.024), (0.00395, z), (0.0037, z + 0.0001)], (x, y, 0), cork, n=9), lathe([(0.0037, z + 0.0001), (0, z - 0.0002)], (x, y, 0), fl, n=9)]; [q.__setitem__('boost', b_) for q, b_ in zip(c, (0.25, 0.8, 0.8))]; p.part(f'c{n}', *c, at=(x, y, z - 0.080))
    p.ship(512, hold='small', ao=0.01, icon=dict(az=-24, el=26))


@item
def playing_cards():
    p = Item('playing_cards', 6); a = LB.cards(); lk = printed('pc', a, under=('#d8d2c2', 0.9, 0), rough=0.32, crinkle=0.1, dirt=D_(0.35, 0.002, 0.3, '#5a4a30'), wear=dict(color='#d8d2c2', rough=0.9, r=0.0007, k=0.35)); U = lambda x0, y0, x1, y1: (x0 / 1024, 1 - y1 / 720, x1 / 1024, 1 - y0 / 720); bk = U(780, 370, 1010, 700); sd = U(258, 362, 318, 708)
    b = carton(0.065, 0.0200, 0.092, lk, dict(front=U(0, 360, 250, 710), back=bk, right=sd, left=sd, top=U(330, 362, 700, 438), bottom=U(330, 362, 700, 438)), b=0.0006); b['aspect'] = 1024 / 720; isl(b, 1.3); apply(b, T(-0.034, 0.014, 0.010) @ R(-90, 0, 0) @ T(0, 0, -0.046)); apply(b, T(-0.034, 0.014, 0) @ R(0, 0, 9) @ T(0.034, -0.014, 0)); p.add(b)
    for i, (x0, y0, x, y, z, rz, tip) in enumerate(((768, 0, 0.030, 0.018, 0.0008, 24, 0), (512, 0, 0.036, 0.006, 0.0014, 4, 0.0), (256, 0, 0.041, -0.006, 0.0020, -14, 0), (0, 0, 0.022, -0.026, 0.0032, -34, 0.0))):
        r_ = U(x0 + 2, y0 + 2, x0 + 248, y0 + 348); o = sheet(lambda u, v: ((u - .5) * 0.063, (v - .5) * 0.088, z + 0.0020 * (u - .5) ** 2 * 4 + 0.0012 * (v - .5) ** 2 * 4), 6, 6, lk, (1, 1)); uv = o.data.uv_layers['src'].data
        for l, q in zip(o.data.loops, uv): c, d = divmod(l.vertex_index, 7); q.uv = (r_[0] + (r_[2] - r_[0]) * c / 6, r_[1] + (r_[3] - r_[1]) * d / 6)
        o['aspect'] = 1024 / 720; isl(o, 1.7); m = o.modifiers.new('s', 'SOLIDIFY'); m.thickness = 0.00035; m.offset = -1; apply(realize(o) or o, T(x, y, 0) @ R(0, 0, rz)); p.add(o)
    p.ship(512, hold='small', ao=0.01, icon=dict(az=-8, el=60))


@item
def car_keys():
    p = Item('car_keys', 7); st = L('steel'); br = L('brass'); pk = look('kblk', color='#17181a', rough=0.48, dirt=D_(0.55, 0.002, 0.4, '#6a5a44'), wear=dict(color='#5a5a5c', rough=0.55, r=0.0006, k=0.4)); lg = look('klogo', color='#a8a8a4', rough=0.3, metal=0.9)
    ring = [tube([(0.0135 * math.cos(t) * (1 + 0.02 * t / 12.5), 0.0135 * math.sin(t), 0.0012 + 0.0013 * t / 12.5) for t in np.linspace(0, 4 * math.pi, 45)], 0.00075, st, 6)]
    def key(L_, w, lk, seed, head, th=0.0021):
        r = random.Random(seed); T_ = [(0, 0)]; n = 9; bl = [(0.0, w / 2)] + [(0.004 + (L_ - 0.008) * i / n + (0.0007 if j else -0.0007), w / 2 - (r.uniform(0.0004, 0.0030) if i % 1 == 0 else 0)) for i in range(n) for j in (0, 1)] + [(L_ - 0.0015, w * 0.10), (L_, 0), (L_ - 0.002, -w * 0.32), (L_ - 0.004, -w / 2), (0, -w / 2)]; b = plate(bl, th, lk, b=0.00025, seg=1, rot=(-90, 0, 0)); g = bx((L_ * 0.86, 0.0014, 0.0005), (L_ * 0.43, -w * 0.14, th / 2 - 0.0001), look_of('grv', color='#3a3a3a', rough=0.6, metal=0.6), b=0); return [b, g]
    k1 = key(0.043, 0.0088, st, 3, None, 0.0024); hd = plate([(-0.044 + x, y) for x, y in curve([(0.0, -0.0085), (0.0, 0.0085), (0.006, 0.0125), (0.024, 0.0135), (0.038, 0.0105), (0.045, 0.0055), (0.045, -0.0055), (0.038, -0.0105), (0.024, -0.0135), (0.006, -0.0125)], 4, True)], 0.0085, pk, b=0.0022, seg=2, rot=(-90, 0, 0), holes=[[(-0.0385 + 0.0035 * math.cos(t), 0.0035 * math.sin(t)) for t in np.linspace(0, math.tau, 12, endpoint=False)]]); bt = [bx((0.0085, 0.0080, 0.0012), (-0.026, 0.0, 0.0044), look_of('kbt', color='#2b2d30', rough=0.75), b=0.0005), bx((0.0085, 0.0080, 0.0012), (-0.0150, 0.0, 0.0044), look_of('kbt', color='#2b2d30', rough=0.75), b=0.0005), bx((0.004, 0.0008, 0.0002), (-0.026, 0, 0.0051), lg, b=0), bx((0.004, 0.0008, 0.0002), (-0.015, 0, 0.0051), lg, b=0), bx((0.0008, 0.004, 0.0002), (-0.015, 0, 0.0051), lg, b=0)]
    M = R(0, 0, -62) @ T(0.0385 + 0.0135, 0, 0.0043); [apply(o, M) for o in [*k1, hd, *bt]]
    k2 = key(0.030, 0.0082, br, 9, None); h2 = plate(curve([(-0.0225, 0), (-0.019, 0.0105), (-0.010, 0.0125), (-0.0025, 0.0095), (0.0012, 0.0045), (0.0012, -0.0045), (-0.0025, -0.0095), (-0.010, -0.0125), (-0.019, -0.0105)], 4, True), 0.0021, br, b=0.0004, seg=1, rot=(-90, 0, 0), holes=[[(-0.0175 + 0.0030 * math.cos(t), 0.0030 * math.sin(t)) for t in np.linspace(0, math.tau, 12, endpoint=False)]]); [apply(o, R(0, 0, -112) @ T(0.0175 + 0.0135, 0, 0.0030) @ R(0, 3, 0)) for o in [*k2, h2]]
    lea = look('fobl', scan='brown_leather', size=0.12, tint='#b06a3a', rough=0.7, dirt=D_(0.6, 0.004, 0.3), wear=dict(color='#c89a68', rough=0.85, r=0.001, k=0.4)); fob = plate(curve([(0.0135, 0.0055), (0.022, 0.0095), (0.052, 0.0135), (0.066, 0.0080), (0.069, 0), (0.066, -0.0080), (0.052, -0.0135), (0.022, -0.0095), (0.0135, -0.0055)], 4, True), 0.0030, lea, b=0.0008, seg=1, rot=(-90, 0, 0)); rv = cy(0.0022, 0.0040, (0.0215, 0, 0), 'brass', n=10, b=0.0005); stt = tube(curve([(0.024, 0.0070, 0.0016), (0.052, 0.0108, 0.0016), (0.0635, 0.006, 0.0016), (0.066, 0, 0.0016), (0.0635, -0.006, 0.0016), (0.052, -0.0108, 0.0016), (0.024, -0.0070, 0.0016)], 4), 0.0003, look_of('sti', color='#d8c49a', rough=1.0), 4); [apply(o, R(0, 0, 88) @ T(0, 0, 0.0022)) for o in (fob, rv, stt)]
    p.add(*ring, *k1, hd, *bt, *k2, h2, fob, rv, stt); p.ship(512, hold='small', ao=0.006, icon=dict(az=0, el=66, roll=-20))


@item
def zombie_tissue():
    p = Item('zombie_tissue', 6); cap_ = look('cupcap', color='#c4501c', rough=0.42, dirt=D_(0.5, 0.003, 0.3), wear=dict(color='#d89068', rough=0.6, r=0.001, k=0.3)); r, H = 0.0300, 0.066
    fl = mk('flesh', lambda g: dict(col=g.mix(g.ramp(nz(g, 150, 5, 0.65), 0.47, 0.56), ramp3(g, nz(g, 60, 6, 0.65), ((0.38, '#2c1210'), (0.47, '#6a2a24'), (0.55, '#8a6a52'), (0.64, '#7f8a5c'))), lin('#1c1a10')), rough=g.lerp(nz(g, 80, 3), 0.12, 0.42), h=g.m('ADD', nz(g, 90, 6, 0.65), g.m('MULTIPLY', voro(g, 260, 'SMOOTH_F1'), 0.8))), bump=0.004, dirt=dict(color='#150806', k=0.7, dist=0.006, haze=0.1, rough=0.25))
    def f(a, t): z = 0.0028 + 0.5 * (t + 1) * 0.031; q = math.sqrt(max(0, 1 - abs(t) ** 6)); return (r - 0.0015) * q * (0.94 + 0.06 * N3(math.cos(a) * 1.4, math.sin(a) * 1.4, t * 2)), z + (0.006 * N3(math.cos(a) * 1.2, math.sin(a) * 1.2, 4) if t > 0 else 0)
    hi = ball(f, fl, 160, 90); lo = copy(hi); thin(lo, 700); vein = [tube(curve([(0.022 * math.cos(b + k * .4), 0.022 * math.sin(b + k * .4), 0.030 + 0.008 * math.sin(k * 2 + b)) for k in range(4)], 4), 0.0011, look_of('vein', color='#2a1830', rough=0.25), 5) for b in (4.0, 1.2)]; p.part('liquid', at=(0, 0, 0.0028)); p.sculpt(hi, 0, 'liquid', low=lo); p.part('liquid', *vein)
    lab = band([(r + 0.0005, 0.012), (r + 0.0012, 0.045)], printed('zl', tissue_label(), under=('#cfcabc', 0.9, 0), rough=0.7, fibre=0.4, crinkle=0.4, dirt=D_(0.4, 0.003, 0.4)), n=26, arc=210, k=1.5); lid = lathe([(0, H + 0.0006), (r - 0.004, H + 0.0006), (r - 0.0035, H + 0.0022), (r + 0.0012, H + 0.0026), (r + 0.0028, H + 0.0008), (r + 0.0030, H - 0.0095), (r + 0.0014, H - 0.0098), (r + 0.0014, H - 0.002)], look=cap_, n=36); rib = [apply(bx((0.0011, 0.0009, 0.0085), (0, 0, 0), cap_, b=0), R(0, 0, k * 10) @ T(r + 0.0030, 0, H - 0.0050)) for k in range(36)]; p.add(lab); p.part('lid', lid, *rib, at=(0, 0, H - 0.0098))
    p.clear('body', lathe([(0, 0.0005), (r - 0.003, 0.0), (r - 0.0006, 0.0018), (r + 0.0014, H - 0.010), (r + 0.0008, H - 0.001), (r - 0.0004, H - 0.0014), (r + 0.0002, H - 0.010), (r - 0.0016, 0.0030), (0, 0.0024)], look=cm('it_pet'), n=36)); p.ship(512, hold='small', ao=0.01, icon=dict(az=-8, el=20))


def tissue_label():
    f = os.path.join(ART, 'tissue.png'); a = LB.Art(900, 270, '#e4e0d2'); a.rect(0, 0, 900, 62, '#c4501c'); a.text(20, 32, 'BIOHAZARD', 'archivo', 46, '#ffffff', 'lm'); a.text(880, 32, 'KEEP COLD', 'condb', 38, '#ffffff', 'rm'); [a.line([(20, y), (880, y)], '#8a8a84', 2) for y in (128, 192, 252)]; a.text(24, 104, 'SPECIMEN', 'cond', 22, '#4a4a46', 'lm'); a.text(180, 98, 'arm, male, ~40', 'hand', 58, '#1f2f6a', 'lm'); a.text(24, 168, 'DATE', 'cond', 22, '#4a4a46', 'lm'); a.text(180, 164, 'day 9 - STILL TWITCHES', 'hand', 56, '#1f2f6a', 'lm'); a.text(24, 230, 'DO NOT OPEN', 'hand', 60, '#a3201a', 'lm'); LB.finish(a.done(), '', scuff=0.3, stain=0.5, fade=0.05, crease=0.3, path=f); return f


@item
def radio_parts():
    p = Item('radio_parts', 7); al = L('galv'); blk = L('black'); cu = look('cuw', color='#a85a2c', rough=0.35, metal=0.9, dirt=D_(0.6, 0.0015, 0.3)); bk = look('bake', color='#3a1c10', rough=0.35, dirt=D_(0.5, 0.003, 0.4), wear=dict(color='#6a4028', rough=0.5, r=0.0008, k=0.3)); W, D, H = 0.150, 0.088, 0.024; ch = [plate([(-W / 2, 0), (-W / 2, H), (W / 2, H), (W / 2, 0), (W / 2 - 0.0014, 0), (W / 2 - 0.0014, H - 0.0014), (-W / 2 + 0.0014, H - 0.0014), (-W / 2 + 0.0014, 0)], D, al, b=0)]; p.add(*ch)
    for x, y in ((-0.066, -0.036), (0.066, -0.036), (-0.066, 0.036), (0.066, 0.036)): p.add(lt([(0.0036, 0), (0.0034, 0.0016), (0.0018, 0.0026), (0, 0.0027)], (x, y, H), 'steel', n=10))
    gl = []                                                                                 # a tube in its socket
    for x, y, s in ((-0.050, 0.016, 1.0), (-0.018, 0.024, 0.84)):
        p.add(lt([(0.0135 * s, H), (0.0135 * s, H + 0.006), (0.0118 * s, H + 0.0075), (0.0112 * s, H + 0.018), (0, H + 0.018)], (x, y, 0), bk, n=18)); z = H + 0.018; p.add(bx((0.008 * s, 0.006 * s, 0.022 * s), (x, y, z + 0.016 * s), look_of('anode', color='#3a3a3c', rough=0.6, metal=0.6), b=0.001), *[cy(0.0004, 0.030 * s, (x + dx * s, y, z + 0.015 * s), 'steel', n=5, b=0) for dx in (-0.006, 0.006)], cy(0.0065 * s, 0.0008, (x, y, z + 0.030 * s), 'white', n=14, b=0), lt([(0.0070 * s, z + 0.0405 * s), (0.0045 * s, z + 0.0445 * s), (0, z + 0.0455 * s)], (x, y, 0), look_of('getter', color='#8a8a8c', rough=0.15, metal=1.0), n=16)); gl.append(lathe([(0.0108 * s, z - 0.001), (0.0128 * s, z + 0.004 * s), (0.0130 * s, z + 0.030 * s), (0.0105 * s, z + 0.039 * s), (0.0050 * s, z + 0.0455 * s), (0.0016 * s, z + 0.0475 * s), (0, z + 0.0515 * s)], (x, y, 0), cm('it_glass'), n=20))
    p.clear('body', *gl); cx = 0.040; core = [cy(0.0125, 0.056, (cx, 0.018, H + 0.029), look_of('former', color='#c0b290', rough=0.8, dirt=D_(0.5, 0.004, 0.3)), n=20, b=0.0006), tube([(cx + 0.0133 * math.cos(t), 0.018 + 0.0133 * math.sin(t), H + 0.008 + 0.040 * t / (math.tau * 22)) for t in np.linspace(0, math.tau * 22, 22 * 14)], 0.00095, cu, 5, caps=False)]; c1 = join(core); c0 = lathe([(0, H + 0.0572), (0.0125, H + 0.0572), (0.0126, H + 0.0495), (0.0141, H + 0.0485), (0.0141, H + 0.0072), (0.0126, H + 0.0062), (0.0125, H)][::-1], (cx, 0.018, 0), cu, n=22); p.sculpt(c1, 0, low=c0)
    for i in range(9): p.add(plate([(0.019 * math.cos(t), 0.019 * math.sin(t)) for t in np.linspace(0.1, math.pi - 0.1, 12)], 0.0006, al, b=0, rot=(0, 0, 90), at=(0.004 + i * 0.0026 - 0.010, -0.020, H + 0.004)))
    p.add(bx((0.028, 0.004, 0.026), (0.000, -0.0405, H + 0.013), al, b=0.0006), bx((0.028, 0.0015, 0.026), (0.000, -0.002, H + 0.013), al, b=0.0006), cy(0.0026, 0.05, (0.0, -0.030, H + 0.010), 'steel', (90, 0, 0), n=8)); kn = [lt([(0, 0), (0.013, 0), (0.0125, 0.013), (0.0105, 0.0145), (0, 0.0145)], (0.0, -0.045, H + 0.010), bk, (90, 0, 0), 24), bx((0.0010, 0.0006, 0.010), (0.004, -0.0597, H + 0.0165), 'white', (0, 32, 0), b=0)]; p.add(*kn)
    r = random.Random(5)
    for i, (x, y, l, c, bands) in enumerate(((0.062, -0.018, 0.013, '#b89a6a', ('#5a2a14', '#1a1a1a', '#b8301c', '#b8963a')), (0.062, -0.028, 0.011, '#b89a6a', ('#b8301c', '#b8301c', '#5a2a14', '#b8963a')), (0.030, -0.030, 0.016, '#2a3a6a', ()), (-0.052, -0.026, 0.020, '#b8862c', ()))):
        rr = 0.0024 if i < 2 else 0.0040; p.add(cy(rr, l, (x, y, H + rr + 0.001), look_of('rs' + c, color=c, rough=0.45), (0, 90, 0), n=10, b=0.0008), tb(bend([(x - l * .95, y, H), (x - l * .95, y, H + rr + 0.001), (x + l * .95, y, H + rr + 0.001), (x + l * .95, y, H)], 0.002, 2), 0.00035, 'steel', 4)); [p.add(cy(rr + 0.0001, 0.0012, (x - l * .32 + k * l * .2, y, H + rr + 0.001), look_of('rs' + b_, color=b_, rough=0.45), (0, 90, 0), n=10, b=0)) for k, b_ in enumerate(bands)]
    for c, a in (('#8a1c14', 0), ('#17181a', 1), ('#b89a2c', 2)): p.add(tb(curve([(-0.070 + a * .004, -0.010 + a * 0.012, H * .5), (-0.082, -0.016 + a * .010, 0.016), (-0.092, -0.030 + a * .012, 0.006), (-0.086 + a * 0.010, -0.052 - a * .003, 0.0014 + a * 0.0005), (-0.058 + a * 0.016, -0.060 + a * 0.002, 0.0014)], 4), 0.0011, look_of('wi' + c, color=c, rough=0.5, dirt=D_(0.4, 0.003, 0.3)), 5))
    p.ship(512, hold='two', ao=0.02, icon=dict(az=-24, el=34))


if __name__ == '__main__': go()
