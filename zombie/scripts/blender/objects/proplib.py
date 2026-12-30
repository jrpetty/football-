"""What the furniture and prop scripts share: a prop with named moving parts, worn looks, printed things, clutter and cloth.

A prop is modelled in Blender space, front towards -y, standing on z = 0. Every moving part is told where its hinge or
runner is and how far it goes; everything is baked opened up, so that the insides get their own light and dirt, and written
closed: assets/models/props/<id>.glb (one merged mesh, no insides) and, if anything moves, <id>_open.glb (a node per part,
origin on the hinge). parts.json says how each part moves, for whoever animates it."""
from kit import *
import kit

PROPS = os.path.join(MODELS, 'props')
SIZES = json.load(open(os.path.join(HERE, 'prop_bounds.json')))          # the boxes of the first models: collision is baked from them
TURN = {'x': lambda a: R(a, 0, 0), 'y': lambda a: R(0, 0, a), 'z': lambda a: R(0, -a, 0)}      # game axes, in Blender's


class Prop:
    def __init__(s, id): clear(); s.id = id; s.parts = {'body': dict(objs=[], glass=[], at=(0, 0, 0), axis=None, by=0)}; s.glow = {}; s.empty = {}
    def part(s, name, at, axis, by, *objs):
        """a moving part: hinge or runner at `at`; axis 'x' 'y' 'z' (degrees about the game's axes) or 'slide' (metres to the front)"""
        q = s.parts.setdefault(name, dict(objs=[], glass=[], at=at, axis=axis, by=by)); q['objs'] += flat(objs); return s
    def add(s, *objs): s.parts['body']['objs'] += flat(objs); return s
    def inside(s, *objs): return s.part('inside', (0, 0, 0), None, 0, *objs)
    def glass(s, name, *objs): s.parts[name]['glass'] += flat(objs); return s
    def baked(s, name, by): s.parts[name]['bake'] = by; return s                # where a part stands while its light is caught, if not wide open
    def shift(s, q, show=False):
        a = q['at']; by = q['by'] if show else q.get('bake', q['by']); return Matrix() if not q['axis'] else (T(0, -by, 0) if q['axis'] == 'slide' else T(*a) @ TURN[q['axis']](by) @ T(-a[0], -a[1], -a[2]))
    def all(s, names=None): return [o for k, q in s.parts.items() if names is None or k in names for o in q['objs'] + q['glass']]
    def ship(s, res=1024, spp=6, budget=None, define=None, name=None, margin=0.003, preview_to=None, small=None, ao=0.25, folder=PROPS):
        name = name or 'prop_' + s.id; order = [k for k in s.parts if s.parts[k]['objs']]; lo, hi = bounds(*s.all()); g = SIZES.get(s.id)
        if g:                                                      # game box -> Blender
            a, b = Vector((g[0][0], -g[1][2], g[0][1])), Vector((g[1][0], -g[0][2], g[1][1])); d = [round(max(abs(lo[i] - a[i]), abs(hi[i] - b[i])), 3) for i in range(3)]
            if max(d) > 0.03: print(f'  {s.id}: box differs by {d}: {[round(x, 3) for x in lo]}..{[round(x, 3) for x in hi]} for {[round(x, 3) for x in a]}..{[round(x, 3) for x in b]}', flush=True)
        if preview_to: return s.look_at(preview_to)
        objs = []; whole = []
        for i, k in enumerate(order): q = s.parts[k]; o = join(q['objs']); mark(o, i); apply(o, s.shift(q)); objs.append(o)
        o = join(objs)
        if budget: decimate_keep(o, budget)
        bake(o, name, res, spp, ao_dist=ao, margin=margin, define={**(define or {})}, small=small); conv = lambda v: np.array((v[0], v[2], -v[1]), np.float32); nodes = []; merged = {}
        for i, k in enumerate(order):
            q = s.parts[k]; M = np.array(s.shift(q).inverted()); C = np.array([[1, 0, 0], [0, 0, 1], [0, -1, 0]], float); Rg = C @ M[:3, :3] @ C.T; tg = C @ M[:3, 3]; ps = mesh_data(o, i)
            for x in ps: x['pos'] = (x['pos'] @ Rg.T + tg).astype(np.float32); x['nor'] = (x['nor'] @ Rg.T).astype(np.float32)
            for gl in q['glass']: ps += mesh_data(gl)
            if k in s.glow:
                mt = f'{name}_{k}'; material(mt, maps=name, **s.glow[k])
                for x in ps:
                    if x['mat'] == name: x['mat'] = mt
            at = conv(q['at']); nodes.append([k, [{**x, 'pos': x['pos'] - at} for x in ps], [float(v) for v in at]])
            if k != 'inside':
                for x in ps: m_ = name if (x['mat'].startswith(name) and not s.glow.get(k, {}).get('keep')) else x['mat']; merged.setdefault(m_, []).append(x)
        os.makedirs(folder, exist_ok=True); one = []
        for m_, l in merged.items():
            off = np.cumsum([0] + [len(x['pos']) for x in l[:-1]]); one.append({'mat': m_, 'pos': np.concatenate([x['pos'] for x in l]), 'nor': np.concatenate([x['nor'] for x in l]), 'uv': np.concatenate([x['uv'] for x in l]), 'col': None, 'idx': np.concatenate([x['idx'] + f for x, f in zip(l, off)])})
        write_glb(os.path.join(folder, s.id + '.glb'), [('body', one)]); report(s.id, [('body', one)]); mv = {k: q for k, q in s.parts.items() if q['axis']}
        if mv or 'inside' in s.parts or s.glow:
            top = [n for n in nodes if n[0] in ('body', 'inside')]; kids = [n for n in nodes if n[0] not in ('body', 'inside')] + [[k, None, [float(v) for v in conv(v_)]] for k, v_ in s.empty.items()]
            write_glb(os.path.join(folder, s.id + '_open.glb'), top + kids); print('   open:', ' '.join(n[0] for n in nodes), sum(len(x['idx']) // 3 for n in nodes for x in n[1]), 'tris', flush=True)
            p = os.path.join(folder, 'parts.json'); d = json.load(open(p)) if os.path.exists(p) else {}
            d[s.id] = {**{k: {'axis': q['axis'], 'open': q['by']} for k, q in mv.items()}, **{k: {'material': f'{name}_{k}'} for k in s.glow if k not in mv}}
            for k in s.glow:
                if k in mv: d[s.id][k]['material'] = f'{name}_{k}'
            for k in s.empty: d[s.id][k] = {'marker': True}
            json.dump(dict(sorted(d.items())), open(p, 'w'), indent=1)
        write_credits()
    def look_at(s, to):
        """closed and open, side by side, without baking"""
        for k, q in s.parts.items():
            for o in q['glass']:
                if not o.data.materials: o.data.materials.append(pane())
        a = s.all([k for k in s.parts if k != 'inside']); n = tris(*a); preview(a, to + '_c', ('q2',), (520, 440), 10, 1.12, 1); mv = any(q['axis'] for q in s.parts.values())
        if mv:
            for q in s.parts.values():
                for o in q['objs'] + q['glass']: apply(o, s.shift(q, True))
            preview(s.all(), to + '_o', ('quarter',), (520, 440), 10, 1.0, 1)
        ims = [Image.open(to + x + '.png') for x in (('_c', '_o') if mv else ('_c',))]; im = Image.new('RGB', (520 * len(ims), 440)); [im.paste(x, (520 * i, 0)) for i, x in enumerate(ims)]; im.save(to + '.png'); [os.remove(to + x + '.png') for x in (('_c', '_o') if mv else ('_c',))]
        print(s.id, n, 'tris closed,', tris(*s.all()), 'in all', flush=True)


def flat(l):
    out = []
    for x in l: out += flat(x) if isinstance(x, (list, tuple)) else ([x] if x is not None else [])
    return out


def decimate_keep(o, target): return decimate(o, target)


def pane():
    m = bpy.data.materials.get('pv_glass')
    if m is None:
        m = bpy.data.materials.new('pv_glass'); m.use_nodes = True; b = m.node_tree.nodes.get('Principled BSDF'); b.inputs['Alpha'].default_value = 0.35; b.inputs['Roughness'].default_value = 0.1
    return m


# ------------------------------------------------------------------ shapes
def bx(size, at=(0, 0, 0), look=None, rot=(0, 0, 0), b=0.003, grain=None, taper=None, seg=1):
    """a box with one soft chamfer: cheap, but it catches the light like a rounded edge"""
    if isinstance(look, str): look = L(look)
    if min(size) < 0.004: b = 0
    if seg > 1 or b == 0: return box(size, at, look, rot, b, seg, grain, True, taper)
    o = box(size, (0, 0, 0), look, (0, 0, 0), 0, 1, grain, True, taper); m = o.modifiers.new('b', 'BEVEL'); m.width = min(b, min(size) * 0.45); m.segments = 1; m.limit_method = 'ANGLE'; m.angle_limit = math.radians(35); m.harden_normals = True
    for p in o.data.polygons: p.use_smooth = True
    realize(o); apply(o, T(*at) @ R(*rot)); return o


def bb(lo, hi, look=None, **k): return bx([b - a for a, b in zip(lo, hi)], [(a + b) / 2 for a, b in zip(lo, hi)], look, **k)


def cy(r, h, at=(0, 0, 0), look=None, rot=(0, 0, 0), n=14, b=0.0015, r2=None):
    if isinstance(look, str): look = L(look)
    return cyl(r, h, at, look, rot, n, b, 1, r2)


def tb(path, r, look=None, n=8, **k): return tube(path, r, L(look) if isinstance(look, str) else look, n, **k)


def lt(profile, at=(0, 0, 0), look=None, rot=(0, 0, 0), n=20, **k): return lathe(profile, at, L(look) if isinstance(look, str) else look, rot, n, **k)


def hollow(o, lo, hi, look, b=0.0):
    """take a box out of a solid; what is laid bare wears `look`"""
    t = bx([b_ - a for a, b_ in zip(lo, hi)], [(a + b_) / 2 for a, b_ in zip(lo, hi)], look, b=b); realize(o); m = o.modifiers.new('c', 'BOOLEAN'); m.operation = 'DIFFERENCE'; m.object = t; m.solver = 'EXACT'; m.material_mode = 'TRANSFER'
    only(o); bpy.ops.object.modifier_apply(modifier=m.name); bpy.data.objects.remove(t); return smooth(o, 35)


def bend(pts, r=0.02, n=4):
    """round the corners of a path"""
    P = [Vector(p) for p in pts]; out = [P[0]]
    for a, b, c in zip(P, P[1:], P[2:]):
        u, w = (a - b), (c - b); k = min(r, u.length * 0.49, w.length * 0.49); s, e = b + u.normalized() * k, b + w.normalized() * k
        for i in range(n + 1): t = i / n; out.append(s * (1 - t) ** 2 + b * 2 * t * (1 - t) + e * t * t)
    return [tuple(p) for p in out + [P[-1]]]


def handle(x, z, l, y, look='steel', upright=False, r=0.0045, out=0.028):
    """a bent bar pull on a front face at y"""
    d = (0, 0, 1) if upright else (1, 0, 0); e = lambda s, o: (x + d[0] * s * l / 2, y - o, z + d[2] * s * l / 2); return tb(bend([e(-1, 0), e(-1, out), e(1, out), e(1, 0)], 0.012), r, look, 8)


def button(x, z, y, look='brass', r=0.014): return lt([(0, 0), (r * 0.55, 0), (r * 0.5, 0.010), (r, 0.016), (r * 0.92, 0.024), (0, 0.027)], (x, y, z), look, (90, 0, 0), 14)


def leaf(x0, x1, z0, z1, y, look, t=0.018, stile=0.055, flat_=False, grain=2, inset=0.006):
    """a cupboard door in the xz plane, its face at y (looking to -y): frame and recessed panel, or a plain slab"""
    w, h, cx, cz = x1 - x0, z1 - z0, (x0 + x1) / 2, (z0 + z1) / 2
    if flat_: return [bx((w, t, h), (cx, y + t / 2, cz), look, b=0.002, grain=grain)]
    out = [bx((stile, t, h), (x, y + t / 2, cz), look, b=0.002, grain=2) for x in (x0 + stile / 2, x1 - stile / 2)] + [bx((w - 2 * stile + 0.001, t - 0.0006, stile), (cx, y + t / 2, z), look, b=0.002, grain=0) for z in (z0 + stile / 2, z1 - stile / 2)]
    return out + [bx((w - 2 * stile + 0.008, t - 2 * inset, h - 2 * stile + 0.008), (cx, y + t / 2, cz), look, b=0, grain=grain)]


def tray(x0, x1, z0, z1, y0, y1, look, t=0.010):
    """an open drawer box behind a front at y0"""
    zb = z0 + 0.012; return [bb((x0, y0, z0), (x0 + t, y1, z1), look, b=0.0012), bb((x1 - t, y0, z0), (x1, y1, z1), look, b=0.0012), bb((x0 + t, y1 - t, z0), (x1 - t, y1, z1), look, b=0), bb((x0 + t, y0, z0), (x1 - t, y0 + t, z1), look, b=0), bb((x0 + t, y0 + t, zb - 0.005), (x1 - t, y1 - t, zb), look, b=0)]


# ------------------------------------------------------------------ looks
D_ = lambda k=0.7, dist=0.04, haze=0.35, color='#33291c': dict(color=color, k=k, dist=dist, haze=haze)
LIB = dict(
    enamel=dict(color='#d6d2c3', rough=0.30, wear=dict(color='#5a4636', rough=0.7, r=0.004, k=0.35, spots=0.05), dirt=D_(0.75, 0.05), streak=dict(color='#5a4a34', k=0.22), rust=dict(k=0.13, scale=9), mottle=0.10),
    porcelain=dict(color='#dad7cc', rough=0.16, dirt=D_(0.8, 0.07, 0.30, '#4a3f28'), streak=dict(color='#6b5a38', k=0.25), mottle=0.08),
    liner=dict(color='#cbc8ba', rough=0.5, dirt=D_(0.9, 0.08, 0.5, '#3a3520'), mottle=0.2),
    chrome=dict(color='#b9b7b1', rough=0.20, metal=1.0, dirt=D_(0.7, 0.015), rust=dict(k=0.14, scale=30)),
    steel=dict(color='#8e8c87', rough=0.36, metal=1.0, dirt=D_(0.65, 0.02), wear=dict(color='#b5b3ad', rough=0.28, metal=1, r=0.003, k=0.4), rust=dict(k=0.10, scale=22)),
    galv=dict(color='#8b8e8d', rough=0.55, metal=0.85, dirt=D_(0.6, 0.03), rust=dict(k=0.24, scale=8), mottle=0.35),
    rusty=dict(color='#6a4632', rough=0.9, metal=0.1, dirt=D_(0.6, 0.04), rust=dict(k=0.9, scale=6)),
    iron=dict(color='#26272a', rough=0.55, metal=0.0, wear=dict(color='#77736c', rough=0.45, metal=0.9, r=0.003, k=0.45), dirt=D_(0.6, 0.03, 0.4, '#4a3f30'), rust=dict(k=0.18, scale=14)),
    brass=dict(color='#8a6c3a', rough=0.40, metal=1.0, dirt=dict(color='#20180c', k=0.85, dist=0.01, haze=0.4), wear=dict(color='#c4a566', rough=0.28, metal=1, r=0.002, k=0.4)),
    black=dict(color='#1d1c1b', rough=0.5, dirt=D_(0.5, 0.03, 0.45, '#4f4738'), wear=dict(color='#4a4744', rough=0.6, r=0.003, k=0.35)),
    grey=dict(color='#6f6e69', rough=0.55, dirt=D_(0.7, 0.03), wear=dict(color='#96948c', rough=0.6, r=0.003, k=0.3)),
    rubber=dict(color='#1b1a19', rough=0.92, dirt=D_(0.75, 0.04, 0.55, '#5a4d3a')),
    cream=dict(color='#c9c0a4', rough=0.45, dirt=D_(0.75, 0.03, 0.4), wear=dict(color='#8f8770', rough=0.6, r=0.003, k=0.3)),
    red=dict(color='#8a2418', rough=0.42, dirt=D_(0.6, 0.03, 0.35), wear=dict(color='#6e6a64', rough=0.45, metal=0.8, r=0.003, k=0.45)),
    cab=dict(color='#c3bda9', rough=0.5, wear=dict(color='#6b5238', rough=0.8, r=0.004, k=0.5, spots=0.10), dirt=D_(0.8, 0.04, 0.35), ground=dict(color='#3f3526', k=0.5, h=0.25), mottle=0.12),
    cabin=dict(scan='plywood', size=1.2, tint='#cbb79a', rough=0.75, dirt=D_(0.8, 0.10, 0.45), bump=0.5),
    ply=dict(scan='plywood', size=1.2, tint='#d6c6ac', rough=0.8, dirt=D_(0.7, 0.06, 0.4), wear=dict(color='#a08a6a', rough=0.9, r=0.004, k=0.4)),
    top=dict(color='#7d7464', rough=0.34, mottle=0.35, wear=dict(color='#3d3226', rough=0.8, r=0.005, k=0.45), dirt=D_(0.6, 0.05, 0.4)),
    oak=dict(scan='oak_veneer_01', size=1.1, tint='#d9bd94', val=0.95, rough=0.5, wear=dict(color='#c2a67c', rough=0.8, r=0.004, k=0.4), dirt=D_(0.75, 0.05, 0.3), bump=0.6),
    walnut=dict(scan='black_walnut_veneer_02', size=1.1, tint='#b89a84', rough=0.42, wear=dict(color='#94714f', rough=0.8, r=0.004, k=0.45), dirt=D_(0.75, 0.05, 0.3), bump=0.6),
    pine=dict(scan='coated_pine', size=1.0, tint='#e8d2ae', rough=0.55, wear=dict(color='#c9ad84', rough=0.85, r=0.004, k=0.4), dirt=D_(0.8, 0.05, 0.35)),
    timber=dict(scan='rough_wood', size=1.0, tint='#cbb596', rough=0.9, wear=dict(color='#b49a78', rough=0.95, r=0.005, k=0.35), dirt=D_(0.85, 0.05, 0.4), mottle=0.25),
    greywood=dict(scan='weathered_planks', size=1.2, rough=0.95, dirt=D_(0.8, 0.05, 0.4), mottle=0.2),
    linen=dict(scan='rough_linen', size=0.5, sat=0.35, tint='#d8ceb8', rough=0.95, dirt=D_(0.7, 0.09, 0.5, '#5a4a30')),
    ticking=dict(scan='cotton_jersey', size=0.4, color='#b9ae98', rough=0.95, dirt=D_(0.75, 0.09, 0.6, '#5a4327')),
    wool=dict(scan='wool_boucle', size=0.6, rough=1.0, dirt=D_(0.6, 0.08, 0.35)),
    olive=dict(scan='hessian_380', size=0.35, color='#4f5538', rough=1.0, dirt=D_(0.7, 0.08, 0.4)),
    canvas=dict(scan='hessian_230', size=0.4, color='#8a7a58', rough=1.0, dirt=D_(0.8, 0.07, 0.45)),
    sack=dict(scan='hessian_230', size=0.35, tint='#cdbb98', rough=1.0, dirt=D_(0.85, 0.06, 0.5), ground=dict(color='#3f3526', k=0.6, h=0.3)),
    denim=dict(scan='denim_fabric', size=0.4, tint='#a9b2c4', rough=1.0, dirt=D_(0.6, 0.05, 0.3)),
    towel=dict(scan='terry_cloth', size=0.4, color='#8f9a94', rough=1.0, dirt=D_(0.6, 0.05, 0.4)),
    plaid=dict(scan='gingham_check', size=0.5, tint='#b98a78', rough=1.0, dirt=D_(0.6, 0.05, 0.3)),
    flower=dict(scan='floral_jacquard', size=0.7, sat=0.6, rough=1.0, dirt=D_(0.6, 0.08, 0.4)),
    leather=dict(scan='brown_leather', size=0.7, tint='#c9b09a', wear=dict(color='#a88a66', rough=0.8, r=0.01, k=0.5), dirt=D_(0.6, 0.05, 0.3)),
    concrete=dict(scan='concrete_wall_006', size=1.6, val=1.4, sat=0.4, rough=0.95, dirt=D_(0.7, 0.08, 0.4), ground=dict(color='#3f3526', k=0.6, h=0.2), streak=dict(color='#3a352b', k=0.4)),
    paper=dict(color='#c9c2ab', rough=0.95, dirt=D_(0.5, 0.02, 0.45, '#6b5a3a')),
    card=dict(color='#9a7a52', rough=0.95, mottle=0.2, dirt=D_(0.7, 0.05, 0.45), wear=dict(color='#b89a70', rough=0.95, r=0.003, k=0.4)),
    dark=dict(color='#0c0b0a', rough=0.9), white=dict(color='#cfccc2', rough=0.5, dirt=D_(0.6, 0.03, 0.4)), skinpot=dict(color='#7a4a34', rough=0.9, dirt=D_(0.8, 0.04, 0.5)),
    olivepaint=dict(color='#434a34', rough=0.6, wear=dict(color='#77736c', rough=0.45, metal=0.8, r=0.003, k=0.4), dirt=D_(0.7, 0.04, 0.4), rust=dict(k=0.2, scale=9)),
    green=dict(color='#2f4a36', rough=0.55, wear=dict(color='#77736c', rough=0.5, metal=0.7, r=0.004, k=0.35), dirt=D_(0.75, 0.06, 0.4), rust=dict(k=0.26, scale=6), ground=dict(color='#40351f', k=0.6, h=0.35), streak=dict(color='#33251a', k=0.4)),
    locker=dict(color='#4d5f55', rough=0.5, wear=dict(color='#77736c', rough=0.5, metal=0.7, r=0.003, k=0.45), dirt=D_(0.7, 0.04, 0.35), rust=dict(k=0.18, scale=9), mottle=0.1),
    office=dict(color='#7b7565', rough=0.5, wear=dict(color='#77736c', rough=0.5, metal=0.7, r=0.003, k=0.45), dirt=D_(0.7, 0.04, 0.35), rust=dict(k=0.14, scale=9), mottle=0.1),
    gunmetal=dict(color='#262c28', rough=0.5, wear=dict(color='#77736c', rough=0.5, metal=0.7, r=0.004, k=0.45), dirt=D_(0.6, 0.04, 0.35), rust=dict(k=0.16, scale=9), mottle=0.1),
    medic=dict(color='#ccccc2', rough=0.38, wear=dict(color='#77736c', rough=0.5, metal=0.7, r=0.003, k=0.4), dirt=D_(0.75, 0.05, 0.35), rust=dict(k=0.2, scale=9)),
    shop=dict(color='#bdbab0', rough=0.45, wear=dict(color='#77736c', rough=0.5, metal=0.7, r=0.003, k=0.4), dirt=D_(0.75, 0.06, 0.4), rust=dict(k=0.12, scale=9)),
    orange=dict(color='#b8481c', rough=0.55, dirt=D_(0.7, 0.05, 0.5), wear=dict(color='#c98a68', rough=0.7, r=0.005, k=0.4), ground=dict(color='#3f3526', k=0.6, h=0.2)),
    foam=dict(color='#a89058', rough=1.0, dirt=D_(0.6, 0.04, 0.5)), bag=dict(color='#141413', rough=0.34, dirt=D_(0.6, 0.05, 0.4, '#5a4d3a')), bluebag=dict(color='#1f2a3a', rough=0.36, dirt=D_(0.6, 0.05, 0.4, '#5a4d3a')),
    yellow=dict(color='#b08a1c', rough=0.55, wear=dict(color='#77736c', rough=0.5, metal=0.7, r=0.004, k=0.45), dirt=D_(0.7, 0.05, 0.4), rust=dict(k=0.3, scale=8)), blue=dict(color='#2c4a68', rough=0.5, wear=dict(color='#77736c', rough=0.5, metal=0.7, r=0.004, k=0.45), dirt=D_(0.7, 0.05, 0.4), rust=dict(k=0.3, scale=7), ground=dict(color='#40351f', k=0.5, h=0.25)),
    stone=dict(scan='rock_wall_10', size=1.0, rough=0.95, dirt=D_(0.8, 0.06, 0.4)), ash=dict(color='#4a4742', rough=1.0, mottle=0.6), char=dict(color='#141210', rough=1.0, mottle=0.5, grit=0.6),
)


def L(name, **k):
    """a look from the library, made when first asked for; keywords change it (and need their own name: 'cab:blue')"""
    m = bpy.data.materials.get(name)
    if m is not None and name in kit.LOOKS: return m
    return look(name, **{**LIB[name.split(':')[0]], **k})


# ------------------------------------------------------------------ printed things
CELLS = {}
def prints():
    """one picture with every label, note and dial (nothing on it is a real brand)"""
    from PIL import ImageDraw, ImageFont
    import glob
    path = os.path.join(WORK, 'prints.png'); N, g = 2048, 256; im = Image.new('RGB', (N, N), '#b8b09a'); d = ImageDraw.Draw(im); rnd = random.Random(5)
    fs = sorted(glob.glob('/usr/share/fonts/**/*.ttf', recursive=True) + glob.glob(os.path.join(SCRATCH, 'blender/env/**/fonts/**/*.ttf'), recursive=True)); bold = next((f for f in fs if 'Bold' in f and 'Oblique' not in f), fs[0] if fs else None); reg = next((f for f in fs if 'Sans' in f and 'Bold' not in f and 'Oblique' not in f and 'Mono' not in f), bold)
    ft = lambda s, b=True: ImageFont.truetype(bold if b else reg, s) if bold else ImageFont.load_default(s)
    def fit(t, w, s, b=True):
        while s > 8 and d.textlength(t, font=ft(s, b)) > w: s -= 2
        return ft(s, b)
    k = [0]
    def cell(name, w=1, h=1):
        while True:
            c, r = k[0] % 8, k[0] // 8
            if c + w <= 8 and all((c + i, r + j) not in used for i in range(w) for j in range(h)): break
            k[0] += 1
        for i in range(w):
            for j in range(h): used.add((c + i, r + j))
        k[0] = 0 if (w, h) != (1, 1) else k[0]
        x, y = c * g, r * g; CELLS[name] = ((x + 2) / N, 1 - (y + h * g - 2) / N, (x + w * g - 2) / N, 1 - (y + 2) / N); return x, y, w * g, h * g
    used = set(); txt = lambda x, y, t, f, c, a='mm': d.text((x, y), t, font=f, fill=c, anchor=a)
    goods = [('beans', 'HOLLIS', 'BAKED BEANS', '#7a2a1c', '#e6d8b0', 'oval'), ('soup', 'Miller\'s', 'TOMATO SOUP', '#a8321f', '#efe6cc', 'half'), ('corn', 'VALLEY', 'SWEET CORN', '#2f5a34', '#e3b53a', 'band'), ('peas', 'VALLEY', 'GARDEN PEAS', '#e6e0c8', '#3d6b36', 'band'), ('chili', 'RED BLUFF', 'CHILI', '#2a1a14', '#c8492a', 'oval'), ('tuna', 'NORTH SOUND', 'TUNA', '#24466b', '#d9dfe0', 'band'), ('peach', 'HOLLIS', 'PEACHES', '#d08a3a', '#5a2a16', 'oval'), ('oats', 'CEDAR MILL', 'ROLLED OATS', '#c9b78c', '#7a2a1c', 'half'),
             ('flakes', 'SUNUP', 'CORN FLAKES', '#d8a528', '#7a2418', 'half'), ('rice', 'LONG GRAIN', 'RICE', '#dfe0d8', '#2f4f7a', 'band'), ('pasta', 'Bellini', 'SPAGHETTI', '#2b4a78', '#e8dcb8', 'half'), ('soap', 'BRIGHT', 'WASHING POWDER', '#2a6a9a', '#f0f0ea', 'burst'), ('crackers', 'PLAIN', 'CRACKERS', '#a8321f', '#e8dcb8', 'oval'), ('dogfood', 'RANGER', 'DOG FOOD', '#5a3a1c', '#e0c890', 'burst'), ('coffee', 'LOGGER\'S', 'COFFEE', '#1d2a22', '#c9a050', 'oval'), ('milk', 'VALLEY', 'MILK', '#e8e8e0', '#2a4a7a', 'half')]
    for n, b, t, bg, fg, st in goods:
        x, y, w, h = cell(n); d.rectangle((x, y, x + w, y + h), fill=bg)
        if st == 'oval': d.ellipse((x + 22, y + 60, x + w - 22, y + 170), fill=fg); c1 = bg
        elif st == 'half': d.rectangle((x, y + 40, x + w, y + 140), fill=fg); c1 = bg
        elif st == 'band': d.rectangle((x, y + 74, x + w, y + 164), fill=fg); c1 = bg
        else:
            pts = []
            for i in range(24): a = math.tau * i / 24; q = 118 if i % 2 else 92; pts.append((x + w / 2 + math.cos(a) * q, y + 112 + math.sin(a) * q * 0.75))
            d.polygon(pts, fill=fg); c1 = bg
        cy_ = {'oval': 115, 'half': 90, 'band': 119, 'burst': 112}[st]; txt(x + w / 2, y + cy_ - 18, b, fit(b, 180, 34), c1); txt(x + w / 2, y + cy_ + 22, t, fit(t, 190, 24), c1); txt(x + w / 2, y + 222, 'NET WT 15 OZ', ft(13, False), fg); d.line((x, y + 8, x + w, y + 8), fill=fg, width=5); d.line((x, y + h - 10, x + w, y + h - 10), fill=fg, width=4)
        for i in range(10): d.line((x + 14, y + 182 + i * 3, x + 14 + rnd.randint(20, 50), y + 182 + i * 3), fill=fg)
    x, y, w, h = cell('note'); d.rectangle((x, y, x + w, y + h), fill='#d8d2b8')
    for i in range(14): d.line((x, y + 26 + i * 17, x + w, y + 26 + i * 17), fill='#a9b4bd')
    for i, t in enumerate(('Gone to Aunt Carol\'s.', 'Took the truck.', 'If you get this,', 'DON\'T wait here.', 'Water in the tub.', '     - D.')): d.text((x + 16, y + 22 + i * 34), t, font=ft(22, False), fill='#26303f')
    x, y, w, h = cell('calendar'); d.rectangle((x, y, x + w, y + h), fill='#dcd8ca'); d.rectangle((x, y, x + w, y + 90), fill='#5a7a6a'); d.polygon([(x, y + 90), (x + 70, y + 30), (x + 120, y + 70), (x + 180, y + 20), (x + w, y + 90)], fill='#2f4a3a'); txt(x + w / 2, y + 106, 'OCTOBER', ft(20), '#5a2a1a')
    for i in range(31):
        cx, cz = x + 26 + (i + 2) % 7 * 34, y + 134 + (i + 2) // 7 * 24; txt(cx, cz, str(i + 1), ft(14, False), '#2a2a2a')
        if i < 13: d.line((cx - 9, cz - 9, cx + 9, cz + 9), fill='#a02a1a', width=2); d.line((cx - 9, cz + 9, cx + 9, cz - 9), fill='#a02a1a', width=2)
    x, y, w, h = cell('drawing'); d.rectangle((x, y, x + w, y + h), fill='#d9d5c5'); d.rectangle((x, y + 190, x + w, y + h), fill='#7a9a4a'); d.polygon([(x + 50, y + 120), (x + 110, y + 70), (x + 170, y + 120)], outline='#a03020', width=5); d.rectangle((x + 60, y + 120, x + 160, y + 196), outline='#3a4a8a', width=5); d.ellipse((x + 196, y + 20, x + 240, y + 64), fill='#d8a828')
    for i in range(3): cx = x + 185 + i * 24; d.ellipse((cx - 7, y + 140, cx + 7, y + 154), outline='#222', width=2); d.line((cx, y + 154, cx, y + 182), fill='#222', width=2); d.line((cx, y + 182, cx - 7, y + 198), fill='#222', width=2); d.line((cx, y + 182, cx + 7, y + 198), fill='#222', width=2)
    x, y, w, h = cell('news'); d.rectangle((x, y, x + w, y + h), fill='#c4bda6'); txt(x + w / 2, y + 22, 'THE CREEK HERALD', fit('THE CREEK HERALD', 230, 26), '#1c1a17'); d.line((x + 10, y + 40, x + w - 10, y + 40), fill='#222', width=2); txt(x + w / 2, y + 62, 'STAY IN YOUR HOMES', fit('STAY IN YOUR HOMES', 230, 24), '#1c1a17'); d.rectangle((x + 14, y + 84, x + 130, y + 160), fill='#77726a')
    for c in range(3):
        for i in range(24):
            yy = y + 86 + i * 7
            if c < 2 and i < 11: continue
            d.line((x + 14 + c * 80, yy, x + 14 + c * 80 + rnd.randint(52, 70), yy), fill='#55504a', width=2)
    x, y, w, h = cell('form'); d.rectangle((x, y, x + w, y + h), fill='#cfcabb'); txt(x + w / 2, y + 22, 'WORK ORDER', ft(20), '#222')
    for i in range(10): d.rectangle((x + 14, y + 44 + i * 20, x + w - 14, y + 62 + i * 20), outline='#777'); d.line((x + 20, y + 54 + i * 20, x + 20 + rnd.randint(30, 150), y + 54 + i * 20), fill='#33405a', width=2)
    x, y, w, h = cell('dial'); d.rectangle((x, y, x + w, y + h), fill='#1c1b1a')
    for r_ in range(2):
        d.rectangle((x + 12, y + 30 + r_ * 110, x + w - 12, y + 110 + r_ * 110), fill='#c9b98a')
        for i in range(23): xx = x + 22 + i * 9.6; d.line((xx, y + 60 + r_ * 110, xx, y + (76 if i % 4 else 84) + r_ * 110), fill='#2a2018', width=2)
        for i, t in enumerate(('54 60 70 80 100 120 160', '88 92 96 100 104 108')[r_].split()): txt(x + 26 + i * (204 / (6 - r_)), y + 46 + r_ * 110, t, ft(14), '#2a2018')
    x, y, w, h = cell('knobring'); d.rectangle((x, y, x + w, y + h), fill='#d6d2c3'); d.ellipse((x + 60, y + 60, x + 196, y + 196), outline='#2a2a2a', width=2)
    for i, t in enumerate(('OFF', 'LO', '2', '4', '6', '8', 'HI')): a = -math.pi / 2 + i * math.tau / 7; txt(x + 128 + math.cos(a) * 96, y + 128 + math.sin(a) * 96, t, ft(24), '#2a2a2a' if i else '#a02a1a')
    x, y, w, h = cell('clock'); d.rectangle((x, y, x + w, y + h), fill='#1a1a1a'); d.ellipse((x + 20, y + 20, x + 236, y + 236), fill='#d9d4c0', outline='#111', width=6); [txt(x + 128 + math.cos(i * math.tau / 12 - math.pi / 2) * 86, y + 128 + math.sin(i * math.tau / 12 - math.pi / 2) * 86, str(i or 12), ft(24), '#1a1a1a') for i in range(12)]; d.line((x + 128, y + 128, x + 170, y + 92), fill='#111', width=7); d.line((x + 128, y + 128, x + 106, y + 48), fill='#111', width=5)
    for n, t, bg, fg in (('danger', ('DANGER', 'HIGH VOLTAGE'), '#c9c4b4', '#a8241a'), ('caution', ('CAUTION', 'FLAMMABLE'), '#c79a24', '#1a1a1a'), ('aid', ('FIRST', 'AID'), '#d8d6cc', '#a8241a'), ('exit', ('CO. PROPERTY', 'LOCKER 14'), '#b9b4a0', '#2a2a2a')):
        x, y, w, h = cell(n); d.rectangle((x, y, x + w, y + h), fill=bg); d.rectangle((x + 10, y + 10, x + w - 10, y + h - 10), outline=fg, width=6); txt(x + w / 2, y + 88, t[0], fit(t[0], 210, 58), fg); txt(x + w / 2, y + 168, t[1], fit(t[1], 210, 40), fg)
    x, y, w, h = cell('breakers', 1, 2); d.rectangle((x, y, x + w, y + h), fill='#cfcabb')
    for i, t in enumerate(('KITCHEN', 'STOVE', 'BEDRMS', 'BATH', 'LIVING', 'PUMP')): d.line((x + 8, y + 84 + i * 80, x + w - 8, y + 84 + i * 80), fill='#888'); d.text((x + 20, y + 30 + i * 80), t, font=ft(30, False), fill='#26303f')
    x, y, w, h = cell('keys', 2, 1); d.rectangle((x, y, x + w, y + h), fill='#a39c88')
    for r_ in range(5):
        for c in range(17): d.rounded_rectangle((x + 10 + c * 29, y + 14 + r_ * 46, x + 36 + c * 29, y + 54 + r_ * 46), 4, fill='#c9c3b0', outline='#6f6a5c'); txt(x + 19 + c * 29, y + 26 + r_ * 46, rnd.choice('QWERTYUIOPASDFGHJKLZXCVBNM1234567890'), ft(12, False), '#333')
    x, y, w, h = cell('wood_ad', 2, 1); d.rectangle((x, y, x + w, y + h), fill='#4a5a3a'); txt(x + w / 2, y + 90, 'TIMBER FESTIVAL', fit('TIMBER FESTIVAL', 470, 56), '#e0d2a0'); txt(x + w / 2, y + 160, 'OCT 14 - 16   CEDAR CREEK', ft(30), '#d8c890')
    x, y, w, h = cell('fuel', 2, 1); d.rectangle((x, y, x + w, y + h), fill='#d2ccb8'); d.rectangle((x, y + 150, x + w, y + h), fill='#8a2a1e'); txt(x + w / 2, y + 78, 'CEDAR CREEK FUEL', fit('CEDAR CREEK FUEL', 470, 60), '#8a2a1e'); txt(x + w / 2, y + 203, 'SELF SERVE  -  PAY FIRST', ft(32), '#d2ccb8')
    x, y, w, h = cell('grade', 2, 1); d.rectangle((x, y, x + w, y + h), fill='#24406a'); txt(x + 190, y + 90, 'REGULAR', ft(68), '#dcd8c8'); txt(x + 190, y + 165, 'UNLEADED', ft(46), '#dcd8c8'); d.rectangle((x + 372, y + 50, x + 484, y + 206), fill='#d8b02c'); txt(x + 428, y + 118, '87', ft(78), '#111'); txt(x + 428, y + 180, 'OCTANE', ft(20), '#111')
    x, y, w, h = cell('readout', 2, 1); d.rectangle((x, y, x + w, y + h), fill='#151716')
    for i, (t, a, b) in enumerate((('THIS SALE  $', '14', '37'), ('GALLONS', '12', '08'))):
        txt(x + 24, y + 28 + i * 126, t, ft(24), '#c9c4b0', 'lm')
        for q, ch in enumerate(' ' + a + b): xx = x + 150 + q * 68 + (18 if q > 2 else 0); d.rectangle((xx, y + 44 + i * 126, xx + 58, y + 118 + i * 126), fill='#d3cfbe'); txt(xx + 29, y + 81 + i * 126, ch, ft(58), '#171717')
        d.ellipse((x + 346, y + 104 + i * 126, x + 358, y + 116 + i * 126), fill='#d3cfbe')
    for n, t, bg, fg in (('haul', ('NO DUMPING', 'CREEK HAULING', '555-0142'), '#d0ccbc', '#2f5a3a'), ('polenum', ('PUD', '44 71', 'NO CLIMBING'), '#c9c5b6', '#1f1f1f'), ('noparking', ('NO', 'PARKING', 'ANY TIME'), '#d2cfc2', '#a02a1e'), ('batt', ('NORTHLINE', '12 V  60 Ah', 'KEEP FLAMES AWAY'), '#c9c7bd', '#8a241a'), ('hot', ('CAUTION', 'DO NOT OPEN', 'WHEN HOT'), '#c79a24', '#1a1a1a')):
        x, y, w, h = cell(n); d.rectangle((x, y, x + w, y + h), fill=bg); d.rectangle((x + 9, y + 9, x + w - 9, y + h - 9), outline=fg, width=5); [txt(x + w / 2, y + 62 + i * 66, q, fit(q, 206, 50), fg) for i, q in enumerate(t)]
    im.save(path); return path


def pl():
    """the look that carries the printed picture"""
    m = bpy.data.materials.get('prints')
    if m is not None and 'prints' in kit.LOOKS: return m
    p = os.path.join(WORK, 'prints.png')
    if not CELLS: prints()
    return pic_look('prints', p, rough=0.75, dirt=dict(color='#4a3d28', k=0.45, dist=0.03, haze=0.55), wear=dict(color='#cfc8b4', rough=0.9, r=0.002, k=0.4))


def sticker(cell, w, h, at, rot=(0, 0, 0), curl=0.0):
    """a printed sheet facing -y, its middle at `at`"""
    look_ = pl(); u0, v0, u1, v1 = CELLS[cell]; n = 5 if curl else 1; o = sheet(lambda u, v: ((u - 0.5) * w, -curl * max(0.0, 0.35 - v) ** 2 * 6 - curl * (u - 0.5) ** 2, (v - 0.5) * h), n, n, look_); uv = o.data.uv_layers['src'].data
    for l in o.data.loops: c = o.data.vertices[l.vertex_index].co; uv[l.index].uv = (u0 + (c.x / w + 0.5) * (u1 - u0), v0 + (c.z / h + 0.5) * (v1 - v0))
    # sheets face the viewer: turn the winding if it came out the other way
    if o.data.polygons[0].normal.y > 0: o.data.flip_normals()
    return apply(o, T(*at) @ R(*rot))


def pack(cell, w, h, d, at, rot=(0, 0, 0)):
    """a carton standing on `at` with the print on front and back"""
    o = bx((w, d, h), (0, 0, h / 2), pl(), b=0.0012); u0, v0, u1, v1 = CELLS[cell]; uv = o.data.uv_layers['src'].data
    for p in o.data.polygons:
        f = abs(p.normal.y) > 0.8
        for li in p.loop_indices:
            c = o.data.vertices[o.data.loops[li].vertex_index].co; s = -1 if p.normal.y > 0 else 1
            uv[li].uv = (u0 + (s * c.x / w + 0.5) * (u1 - u0) if f else u0 + (0.04 + 0.10 * (c.y / d + 0.5)) * (u1 - u0), v0 + min(1, max(0, c.z / h)) * (v1 - v0))
    return apply(o, T(*at) @ R(*rot))


def wrapuv(o, cell, z0, z1):
    u0, v0, u1, v1 = CELLS[cell]; uv = o.data.uv_layers['src'].data
    for p in o.data.polygons:
        a0 = math.atan2(p.center.y, p.center.x)
        for li in p.loop_indices:
            c = o.data.vertices[o.data.loops[li].vertex_index].co; a = math.atan2(c.y, c.x) - a0; a = a0 + (a + math.pi) % math.tau - math.pi; u = (a / math.tau * 2 + 0.5) % 2; t = (a0 / math.tau * 2 + 0.5) // 1
            uv[li].uv = (u0 + min(1, max(0, a / math.tau * 2 + 0.5 - t)) * (u1 - u0), v0 + min(1, max(0, (c.z - z0) / (z1 - z0))) * (v1 - v0))
    return o


def tin(cell, at, r=0.037, h=0.108, rot=(0, 0, 0), n=14):
    pl(); a = lathe([(r, 0.006), (r, h - 0.006)], look=pl(), n=n); wrapuv(a, cell, 0.006, h - 0.006); s = L('steel'); b = [lathe([(r - 0.003, 0.003), (r - 0.001, 0), (r + 0.0015, 0.002), (r, 0.0065)], look=s, n=n), lathe([(r, h - 0.0065), (r + 0.0015, h - 0.002), (r - 0.001, h), (r - 0.003, h - 0.003), (0, h - 0.003)], look=s, n=n)]
    return [apply(q, T(*at) @ R(*rot)) for q in [a] + b]


def jar(at, r=0.036, h=0.12, fill='#5a2a14', lid='steel', n=14, key='j'):
    return [lt([(0, 0), (r * 0.92, 0), (r, 0.006), (r, h * 0.76), (r * 0.78, h * 0.86), (r * 0.78, h * 0.9)], at, look_of(f'jar{key}', color=fill, rough=0.18, dirt=D_(0.5, 0.02, 0.5)), n=n), lt([(r * 0.84, h * 0.88), (r * 0.84, h), (0, h)], at, lid, n=n)]


def look_of(name, **k):
    m = bpy.data.materials.get(name)
    return m if m is not None and name in kit.LOOKS else look(name, **k)


def bottle(at, r=0.036, h=0.26, color='#26351c', n=14, rot=(0, 0, 0), key='g', neck=0.34):
    o = lt([(0, 0.004), (r * 0.7, 0), (r * 0.96, 0.004), (r, 0.012), (r, h * (0.92 - neck)), (r * 0.8, h * (1 - neck)), (r * 0.42, h * (1.08 - neck)), (r * 0.37, h * 0.93), (r * 0.46, h * 0.935), (r * 0.46, h * 0.97), (r * 0.36, h), (0, h * 0.995)], (0, 0, 0), look_of(f'btl{key}', color=color, rough=0.12, dirt=D_(0.6, 0.02, 0.5, '#6b6048')), n=n); return apply(o, T(*at) @ R(*rot))


def mug(at, look='white', r=0.041, h=0.095, rot=0):
    o = [lt([(0, 0.004), (r * 0.8, 0), (r * 0.95, 0.004), (r, 0.02), (r, h), (r - 0.005, h + 0.001), (r - 0.006, h * 0.45), (0, h * 0.42)], (0, 0, 0), look, n=18), tb(curve([(r - 0.002, 0, h * 0.8), (r + 0.026, 0, h * 0.74), (r + 0.028, 0, h * 0.36), (r - 0.002, 0, h * 0.24)], 4), 0.0048, look, 6)]; return [apply(q, T(*at) @ R(0, 0, rot)) for q in o]


def books(x0, x1, z, y, depth, rnd, h=(0.19, 0.27), looks=None, lean=0.1, gap=0.08):
    """a row of books from x0 to x1, spines at y; now and then one leans or lies flat"""
    looks = looks or [look_of(f'bk{i}', color=c, rough=0.75, dirt=D_(0.6, 0.02, 0.4), wear=dict(color='#9a8a6c', rough=0.9, r=0.003, k=0.5), mottle=0.15) for i, c in enumerate(('#4a1f18', '#1f3040', '#2f3a24', '#5a4426', '#6b6048', '#23201e', '#7a3a20', '#3a2a44'))]; pg = L('paper'); out = []; x = x0
    while x < x1 - 0.02:
        t = rnd.uniform(0.016, 0.052); hh = rnd.uniform(*h); dd = min(depth, rnd.uniform(0.13, 0.20))
        if x + t > x1: break
        if rnd.random() < gap: x += rnd.uniform(0.03, 0.10); continue
        c = rnd.choice(looks); a = rnd.uniform(5, 13) if rnd.random() < lean and x + t + hh * 0.24 < x1 else 0; g = [bx((t, 0.004, hh), (0, 0.002, hh / 2), c, b=0.0015), bx((0.003, dd, hh), (-t / 2 + 0.0015, dd / 2, hh / 2), c, b=0), bx((0.003, dd, hh), (t / 2 - 0.0015, dd / 2, hh / 2), c, b=0), bx((t - 0.006, dd - 0.006, hh - 0.007), (0, dd / 2 - 0.001, hh / 2), pg, b=0)]
        if rnd.random() < 0.5: g += [bx((t + 0.0008, 0.0008, 0.006), (0, -0.0002, hh * q), 'brass', b=0) for q in (0.18, 0.82)]
        q = T(x + t / 2 + (math.sin(math.radians(a)) * hh * 0.5 if a else 0), y + rnd.uniform(0, 0.02), z + (math.sin(math.radians(a)) * t / 2 if a else 0)) @ R(0, a, 0); out += [apply(m, q) for m in g]; x += t + 0.001 + (math.sin(math.radians(a)) * hh if a else 0)
    return out


def folded(at, w, d, n, look_, rnd, t=0.018, rot=0):
    """a pile of folded cloth"""
    out = []; z = 0.0
    for i in range(n):
        q = bx((w * rnd.uniform(0.92, 1.0), d * rnd.uniform(0.92, 1.0), t * 0.94), (0, 0, 0), look_, b=t * 0.42, seg=2); wobble(q, 0.004, 14, i * 3.1); out.append(apply(q, T(at[0] + rnd.uniform(-0.006, 0.006), at[1] + rnd.uniform(-0.006, 0.006), at[2] + z + t / 2) @ R(0, 0, rot + rnd.uniform(-3, 3)))); z += t
    return out


def crumple(at, w, d, h, look_, seed=0, n=18):
    """a heap of cloth thrown down"""
    o = pillow((w, d, h), (0, 0, 0), look_, puff=0.45, crease=h * 0.22, n=n, seed=seed, power=3)
    for v in o.data.vertices: q = v.co; q.z += h * 0.22 * noise.noise(Vector((q.x * 14 + seed, q.y * 14, 0.0))) + h * 0.1 * noise.noise(Vector((q.x * 34, q.y * 34 + seed, 1.0))); q.z = max(q.z, -h * 0.5)
    lo, _ = bounds(o); return apply(o, T(at[0], at[1], at[2] - lo.z))


def drape(look_, size, at, over, n=48, frames=50, rot=0, stiff=8.0, pins=None, thick=0.008, shrink=0.0, fric=20, mass=0.35, keep=None, wind=None):
    """cloth let fall over things: a sheet `size` metres, its middle at `at`"""
    w, d = size; m = max(8, int(n * d / w)); sc = bpy.context.scene; rd = random.Random(7)
    o = sheet(lambda u, v: ((u - 0.5) * w, (v - 0.5) * d, 0.003 * noise.noise(Vector((u * 9, v * 9, 0)))), n, m, look_, (w, d)); apply(o, T(*at) @ R(0, 0, rot)); cols = []
    for q in over:
        c = copy(q); cols.append(c); k = c.modifiers.new('c', 'COLLISION'); c.collision.thickness_outer = 0.006; c.collision.cloth_friction = fric; c.collision.damping = 0.8
    if pins:
        vg = o.vertex_groups.new(name='pin'); vg.add([v.index for v in o.data.vertices if pins(v.co)], 1.0, 'REPLACE')
    c = o.modifiers.new('cl', 'CLOTH'); s = c.settings; s.quality = 6; s.mass = mass; s.tension_stiffness = s.compression_stiffness = 25; s.shear_stiffness = 8; s.bending_stiffness = stiff * 0.05; s.air_damping = 1.5; s.shrink_min = shrink
    if pins: s.vertex_group_mass = 'pin'
    c.collision_settings.use_self_collision = True; c.collision_settings.self_distance_min = 0.005; c.collision_settings.distance_min = 0.006; c.collision_settings.collision_quality = 3; c.point_cache.frame_start = 1; c.point_cache.frame_end = frames; sc.frame_start = 1; sc.frame_end = frames
    for f in range(1, frames + 1): sc.frame_set(f)
    realize(o); [bpy.data.objects.remove(q) for q in cols]; sc.frame_set(1)
    if thick: k = o.modifiers.new('s', 'SOLIDIFY'); k.thickness = thick; k.offset = 1; realize(o)
    for p in o.data.polygons: p.use_smooth = True
    return o


def scan_in(asset, size=None, at=(0, 0, 0), rot=0, res='1k', keep=None, drop=None, target=None, flat_=True):
    """a scanned model as bakeable parts: turned, scaled to `size` (any None keeps proportion), standing at `at`, thinned to `target` triangles"""
    os_ = scan(asset, res, keep, drop); [scan_look(m) for m in {m.name: m for o in os_ for m in o.data.materials if m}.values() if m.name not in kit.LOOKS]
    for o in os_: o.data.uv_layers[0].name = 'src'
    o = join(os_); apply(o, R(0, 0, rot)); lo, hi = bounds(o); d = hi - lo
    if size: ks = [size[i] / d[i] if size[i] else None for i in range(3)]; m = [k for k in ks if k]; m = sum(m) / len(m); apply(o, S(*[k or m for k in ks]))
    lo, hi = bounds(o); apply(o, T(at[0] - (lo.x + hi.x) / 2, at[1] - (lo.y + hi.y) / 2, at[2] - lo.z))
    if target: decimate(o, target)
    return o


def dullscan(o, sat=0.5, val=0.6):
    """take the shout out of a scan's colours: years of sun and dirt"""
    for m in {m.name: m for m in o.data.materials if m}.values():
        q = kit.LOOKS[m.name]; g = q['g']; h = g.add('ShaderNodeHueSaturation'); h.inputs['Saturation'].default_value = sat; h.inputs['Value'].default_value = val; g.put(h.inputs['Color'], q['col']); q['col'] = h.outputs[0]; g.put(q['bsdf'].inputs['Base Color'], q['col'])
    return o


REG = {}
def prop(f): REG[f.__name__] = f; return f


def run(argv):
    pv = '--preview' in argv; want = [a for a in argv if not a.startswith('--')]; out = os.path.join(SCRATCH, 'obj', 'pp'); os.makedirs(out, exist_ok=True)
    for n in want or [k for k, f in REG.items() if f.__module__ == '__main__']:
        t = __import__('time').time(); p = Prop(n.rstrip('_')); k = REG[n](p) or {}
        p.ship(preview_to=os.path.join(out, p.id) if pv else None, **k); print(f'   {n}: {__import__("time").time() - t:.0f} s', flush=True)
