"""What the item scripts share: an item is a few named nodes (body, liquid, lid ...) modelled in Blender space (z up, front
towards -y, metres), baked into one set of maps and written as assets/models/items/<id>.glb.

Everything is written to a staging folder in the scratch first; publish.py moves finished batches into the project.
The mesh builders and worn looks come from ../objects (kit.py, proplib.py)."""
import os, sys
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'objects'))
from proplib import *
import kit, proplib, time

IT = os.path.join(SCRATCH, 'items'); STAGE = os.path.join(IT, 'stage'); SM = os.path.join(STAGE, 'models'); ST = os.path.join(STAGE, 'tex'); ART = os.path.join(IT, 'art')
for d in (SM, ST, ART, os.path.join(IT, 'work')): os.makedirs(d, exist_ok=True)
kit.TEX = ST; kit.WORK = os.path.join(IT, 'work'); proplib.WORK = kit.WORK; kit.write_import = lambda *a: None
kit.THREADS = int(os.environ.get('THREADS', '2'))
INDEX = os.path.join(STAGE, 'index.json')
C3 = np.array([[1, 0, 0], [0, 0, 1], [0, -1, 0]], float)                # Blender -> game


# ------------------------------------------------------------------ looks written as node functions
def mk(name, fn, dirt=None, wear=None, bump=0.001, disp=None):
    """a look from fn(g) -> dict(col, rough, metal=0, h=height in units of `bump` metres, nrm)"""
    m = bpy.data.materials.get(name)
    if m is not None and name in kit.LOOKS: return m
    mt = bpy.data.materials.new(name); mt.use_nodes = True; nt = mt.node_tree; nt.nodes.clear(); g = G(nt)
    bsdf = g.add('ShaderNodeBsdfPrincipled'); out = g.add('ShaderNodeOutputMaterial'); nt.links.new(bsdf.outputs[0], out.inputs[0])
    d = fn(g); col, R_, M_, h, nrm = d['col'], d.get('rough', 0.6), d.get('metal', 0.0), d.get('h'), d.get('nrm'); sock = bpy.types.NodeSocket
    if not isinstance(col, sock): q = g.add('ShaderNodeRGB'); q.outputs[0].default_value = (*(lin(col) if isinstance(col, str) else col), 1); col = q.outputs[0]
    def val(x):
        if isinstance(x, sock): return x
        q = g.add('ShaderNodeValue'); q.outputs[0].default_value = x; return q.outputs[0]
    R_, M_ = val(R_), val(M_)
    if h is not None:
        b = g.add('ShaderNodeBump'); b.inputs['Strength'].default_value = 1.0; b.inputs['Distance'].default_value = bump; g.put(b.inputs['Height'], h)
        if nrm is not None: g.put(b.inputs['Normal'], nrm)
        nrm = b.outputs[0]
    br = g.noise(23, 7, 0.68)
    if dirt:
        k = dirt.get('k', 0.6); a = g.m('SUBTRACT', 1.0, g.ao(dirt.get('dist', 0.01)))
        f = g.ramp(g.m('ADD', a, g.m('MULTIPLY', g.m('SUBTRACT', br, 0.5), 0.55)), 0.12, 0.75); f = g.m('MULTIPLY', f, k)
        f = g.m('MAXIMUM', f, g.m('MULTIPLY', g.ramp(g.noise(3.1, 6, 0.62), 0.42, 0.78), k * dirt.get('haze', 0.3)))
        col = g.mix(f, col, lin(dirt.get('color', '#2a241c'))); R_ = g.lerp(f, R_, dirt.get('rough', 0.92)); M_ = g.lerp(f, M_, 0.0)
    if wear:
        e = g.edge(wear.get('r', 0.0015)); k = wear.get('k', 0.6); f = g.ramp(g.m('MULTIPLY', e, g.m('ADD', 0.15, g.m('MULTIPLY', br, 1.9))), 0.16 / k * 0.45, 0.5 / k * 0.45)
        if wear.get('spots'): f = g.m('MAXIMUM', f, g.ramp(g.noise(48, 5, 0.75), 0.74 - wear['spots'] * 0.18, 0.78 - wear['spots'] * 0.18))
        col = g.mix(f, col, lin(wear.get('color', '#8a8a88'))); R_ = g.lerp(f, R_, wear.get('rough', 0.5)); M_ = g.lerp(f, M_, wear.get('metal', 0.0))
    g.put(bsdf.inputs['Base Color'], col); g.put(bsdf.inputs['Roughness'], R_); g.put(bsdf.inputs['Metallic'], M_)
    if nrm is not None: g.put(bsdf.inputs['Normal'], nrm)
    kit.LOOKS[name] = {'g': g, 'bsdf': bsdf, 'out': out, 'col': col, 'rough': R_, 'metal': M_, 'paint': None}
    return mt


_look0 = kit.look
def look(name, **k):
    """kit's look, made once per item"""
    m = bpy.data.materials.get(name); return m if m is not None and name in kit.LOOKS else _look0(name, **k)


def ramp3(g, v, stops):
    """colour ramp: [(pos, '#rrggbb'), ...]"""
    n = g.add('ShaderNodeValToRGB'); g.put(n.inputs[0], v); el = n.color_ramp.elements
    while len(el) < len(stops): el.new(0.5)
    for e, (p, c) in zip(el, stops): e.position = p; e.color = (*(lin(c) if isinstance(c, str) else c), 1)
    return n.outputs[0]


def voro(g, scale, feature='F1', vec=None, out='Distance', rnd=1.0, stretch=None):
    v = vec or g.coord()
    if stretch: q = g.add('ShaderNodeVectorMath', operation='MULTIPLY'); g.put(q.inputs[0], v); q.inputs[1].default_value = stretch; v = q.outputs[0]
    n = g.add('ShaderNodeTexVoronoi', feature=feature); g.put(n.inputs['Vector'], v); n.inputs['Scale'].default_value = scale; n.inputs['Randomness'].default_value = rnd; return n.outputs[out]


def sep(g, v): n = g.add('ShaderNodeSeparateXYZ'); g.put(n.inputs[0], v); return n.outputs
def comb(g, x, y, z=0.0):
    n = g.add('ShaderNodeCombineXYZ')
    for i, v in enumerate((x, y, z)): g.put(n.inputs[i], v)
    return n.outputs[0]
def warp(g, v, scale, amp):
    """a coordinate pushed about by noise (amp in the coordinate's units)"""
    n = g.add('ShaderNodeTexNoise'); g.put(n.inputs['Vector'], v); n.inputs['Scale'].default_value = scale; n.inputs['Detail'].default_value = 3
    a = g.add('ShaderNodeVectorMath', operation='SUBTRACT'); g.put(a.inputs[0], n.outputs[1]); a.inputs[1].default_value = (0.5, 0.5, 0.5)
    b = g.add('ShaderNodeVectorMath', operation='SCALE'); g.put(b.inputs[0], a.outputs[0]); b.inputs['Scale'].default_value = amp
    c = g.add('ShaderNodeVectorMath', operation='ADD'); g.put(c.inputs[0], v); g.put(c.inputs[1], b.outputs[0]); return c.outputs[0]
def nz(g, scale, detail=5, rough=0.6, vec=None, stretch=None):
    """noise at `scale` per metre whatever FINE says"""
    f = FINE[0]; FINE[0] = 1.0; o = g.noise(scale, detail, rough, vec, 0.0, stretch); FINE[0] = f; return o
def hsv(g, c, h=0.5, s=1.0, v=1.0):
    n = g.add('ShaderNodeHueSaturation'); g.put(n.inputs['Hue'], h); g.put(n.inputs['Saturation'], s); g.put(n.inputs['Value'], v); g.put(n.inputs['Color'], c); return n.outputs[0]
def phmap(g, asset, size, which='Diffuse', layer='src', turn=0, res='1k', vec=None):
    d = ph(asset, res, 'tex'); f = [os.path.join(d, x) for x in os.listdir(d) if x.startswith(which)][0]; mp = g.add('ShaderNodeMapping'); g.put(mp.inputs[0], vec or g.coord(layer)); mp.inputs['Scale'].default_value = (1 / size, 1 / size, 1); mp.inputs['Rotation'].default_value = (0, 0, math.radians(turn))
    return g.img(f, mp.outputs[0], which != 'Diffuse')
def phnor(g, asset, size, k=1.0, **kw):
    n = g.add('ShaderNodeNormalMap', uv_map='src'); n.inputs['Strength'].default_value = k; g.put(n.inputs[1], phmap(g, asset, size, 'nor_gl', **kw)); return n.outputs[0]
def grey(g, c): n = g.add('ShaderNodeRGBToBW'); g.put(n.inputs[0], c); return n.outputs[0]


def printed(name, path, under=None, rough=0.55, sheen=None, dirt=None, wear=None, crinkle=0.0, fibre=0.0, metal=0.0, gloss_noise=0.12, tint=None):
    """a printed picture (its alpha: where the print still is) on the 'src' UVs over `under` = (colour, rough, metal)"""
    def fn(g):
        im = bpy.data.images.load(path, check_existing=True); n = g.add('ShaderNodeTexImage', image=im); n.extension = 'EXTEND'; g.put(n.inputs[0], g.coord('src')); col, a = n.outputs[0], n.outputs[1]
        R_ = g.m('ADD', rough, g.m('MULTIPLY', g.m('SUBTRACT', g.noise(14, 6, 0.65), 0.5), gloss_noise * 2), clamp=True); M_ = metal; h = None
        if tint: col = g.mix(1.0, col, lin(tint), 'MULTIPLY')
        if fibre: h = g.m('MULTIPLY', nz(g, 1800, 3), fibre)
        if crinkle: c = g.m('MULTIPLY', g.noise(26, 5, 0.6, dist=1.2), crinkle * 8); h = c if h is None else g.m('ADD', h, c)
        if under: col = g.mix(a, lin(under[0]), col); R_ = g.lerp(a, under[1], R_); M_ = g.lerp(a, under[2], metal); e = g.m('MULTIPLY', a, 0.4); h = e if h is None else g.m('ADD', h, e)
        return dict(col=col, rough=R_, metal=M_, h=h)
    return mk(name, fn, dirt=dirt, wear=wear, bump=0.0003)


# ------------------------------------------------------------------ islands of their own for things that are printed or rolled
def isl(o, k=1.0):
    """keep this object's 'src' UVs as they are laid out (scaled to `k` times the usual texel size) when the sheet is packed"""
    o['isl'] = k; return o


def boost(o, k): o['boost'] = k; return o


def band(profile, look, n=40, a0=90.0, arc=360.0, k=1.0, at=(0, 0, 0)):
    """a label round a turned body: profile [(r, z), ...]; the picture's middle faces -y"""
    bm = bmesh.new(); uvl = bm.loops.layers.uv.new('src'); z0, z1 = profile[0][1], profile[-1][1]; s = [0.0]
    for i in range(1, len(profile)): s.append(s[-1] + math.dist(profile[i], profile[i - 1]))
    rows = [[bm.verts.new((r * math.cos(math.radians(a0 + (360 - arc) / 2 + arc * i / n)), r * math.sin(math.radians(a0 + (360 - arc) / 2 + arc * i / n)), z)) for i in range(n + 1)] for r, z in profile]
    for j in range(len(rows) - 1):
        for i in range(n):
            f = bm.faces.new((rows[j][i], rows[j][i + 1], rows[j + 1][i + 1], rows[j + 1][i])); f.smooth = True
            for l, (u, v) in zip(f.loops, ((i, j), (i + 1, j), (i + 1, j + 1), (i, j + 1))): l[uvl].uv = (u / n, s[v] / s[-1])
    o = new_obj('band', bm, look); w = math.tau * max(p[0] for p in profile) * arc / 360; o['aspect'] = w / s[-1]; isl(o, k); smooth(o, 60); return apply(o, T(*at))


def quad_uv(o, face_test, rect=(0, 0, 1, 1), axes=(0, 2), flip=False):
    """lay the picture part `rect` flat over the faces where face_test(polygon) holds, across the object's own box"""
    lo, hi = bounds(o); uv = o.data.uv_layers['src'].data
    for p in o.data.polygons:
        if not face_test(p): continue
        for li in p.loop_indices:
            c = o.data.vertices[o.data.loops[li].vertex_index].co; u = (c[axes[0]] - lo[axes[0]]) / (hi[axes[0]] - lo[axes[0]]); v = (c[axes[1]] - lo[axes[1]]) / (hi[axes[1]] - lo[axes[1]])
            if flip: u = 1 - u
            uv[li].uv = (rect[0] + u * (rect[2] - rect[0]), rect[1] + v * (rect[3] - rect[1]))
    return o


def carton(w, d, h, look, rects, b=0.0008, sub=0, wob=0.0):
    """a printed box w x d x h standing on z = 0; rects: front right back left top bottom -> (u0, v0, u1, v1) of the picture"""
    bm = bmesh.new(); bmesh.ops.create_cube(bm, size=1.0)
    for v in bm.verts: v.co = Vector((v.co.x * w, v.co.y * d, (v.co.z + 0.5) * h))
    if sub: bmesh.ops.subdivide_edges(bm, edges=bm.edges[:], cuts=sub, use_grid_fill=True)
    uvl = bm.loops.layers.uv.new('src')
    for f in bm.faces:
        n = f.normal; s = 'front' if n.y < -.5 else 'back' if n.y > .5 else 'right' if n.x > .5 else 'left' if n.x < -.5 else 'top' if n.z > .5 else 'bottom'; r = rects[s]
        for l in f.loops:
            c = l.vert.co; x, y, z = c.x / w + .5, c.y / d + .5, c.z / h
            u, v = {'front': (x, z), 'back': (1 - x, z), 'right': (y, z), 'left': (1 - y, z), 'top': (x, y), 'bottom': (x, 1 - y)}[s]; l[uvl].uv = (r[0] + u * (r[2] - r[0]), r[1] + v * (r[3] - r[1]))
    o = new_obj('carton', bm, look)
    if wob: wobble(o, wob, 14, 2.3)
    if b: m = o.modifiers.new('b', 'BEVEL'); m.width = b; m.segments = 2; m.limit_method = 'ANGLE'; m.angle_limit = math.radians(50); m.harden_normals = True; realize(o)
    return smooth(o, 50)


# ------------------------------------------------------------------ the item
class Item:
    def __init__(s, id, fine=8.0): clear(); FINE[0] = fine; s.id = id; s.parts = {}; s.order = []; s.t0 = time.time()
    def part(s, name, *objs, at=None, shift=None):
        """named node; `at` its origin (Blender space); `shift` a matrix that moves it out of the way while baking"""
        q = s.parts.setdefault(name, dict(low=[], clear=[], at=None, shift=Matrix(), hi=[]))
        if name not in s.order: s.order.append(name)
        q['low'] += flat(objs)
        if at is not None: q['at'] = at
        if shift is not None: q['shift'] = shift
        return s
    def add(s, *objs): return s.part('body', *objs)
    def clear(s, name, *objs, at=None):
        """parts that are not baked: glass, water"""
        s.part(name, at=at); s.parts[name]['clear'] += flat(objs); return s
    def sculpt(s, hi, target, name='body', at=None, shift=None, low=None, k=1.0):
        """a fine mesh whose detail is baked onto a thinned copy of itself (or onto `low`)"""
        realize(hi); lo_ = low or copy(hi)
        if low is None: thin(lo_, target)
        lo_['boost'] = k; s.part(name, lo_, at=at, shift=shift); lo_['hi'] = hi.name; hi.hide_render = True; return lo_

    def ship(s, res=512, spp=6, hold='can', ao=0.03, ao_floor=0.35, define=None, icon=None, budget=None, q=(84, 86, 80), cage=0.002, margin=5, centre=True, res_a=None):
        allo = [o for q_ in s.parts.values() for o in q_['low'] + q_['clear']]
        for o in allo: realize(o)
        hs = [bpy.data.objects[o['hi']] for q_ in s.parts.values() for o in q_['low'] if o.get('hi')]; nf = outward([o for q_ in s.parts.values() for o in q_['low']]); nh = outward(hs) if nf and hs else 0
        if nf: print('   turned outward', nf, 'faces,', nh, 'of the sculpt')
        lo, hi = bounds(*allo); off = Vector((-(lo.x + hi.x) / 2 if centre else 0, -(lo.y + hi.y) / 2 if centre else 0, -lo.z)); size = hi - lo
        name = 'it_' + s.id + ('_set' if 'it_' + s.id in CLEAR else ''); groups = []; k = 0
        # every low mesh gets islands, moved to where it is baked, and a mark for its node and its group
        lows = []
        for i, nm in enumerate(s.order):
            q_ = s.parts[nm]
            for o in q_['low']:
                h = o.get('hi'); islands(o); mark(o, i); a = o.data.attributes.get('grp') or o.data.attributes.new('grp', 'INT', 'FACE'); gi = 0
                if h: groups.append((bpy.data.objects[h], q_['shift'])); gi = len(groups)
                a.data.foreach_set('value', [gi] * len(o.data.polygons)); apply(o, q_['shift']); lows.append(o)
        for h, sh in groups: h.hide_render = False; apply(h, sh)
        if lows:
            for o in lows: ra = o.data.attributes.get('rep') or o.data.attributes.new('rep', 'INT', 'FACE'); ra.data.foreach_set('value', [int(o.get('rep', 1))] * len(o.data.polygons))
            low = join(lows, name); pack(low, margin / res)
            if budget and tris(low) > budget: print('   over budget', tris(low), budget)
            bake_all(low, [h for h, _ in groups], name, res, spp, ao, ao_floor, q, cage, res_a); kit.material(name, maps=name, **({'two_sided': True} if s.id in BOTH else {}), **(define or {}))
            turned(low); me = low.data; me.materials.clear(); me.materials.append(bpy.data.materials.get(name) or bpy.data.materials.new(name))
            for p in me.polygons: p.material_index = 0
            for l in list(me.uv_layers):
                if l.name != 'bake': me.uv_layers.remove(l)
        nodes = []; conv = lambda v: np.array((v[0], v[2], -v[1]), np.float32); nt = 0
        for i, nm in enumerate(s.order):
            q_ = s.parts[nm]; ps = []
            if q_['low']:
                M = np.array(q_['shift'].inverted()); Rg = C3 @ M[:3, :3] @ C3.T; tg = C3 @ M[:3, 3]; ps = mesh_data(low, i)
                for x in ps: x['pos'] = (x['pos'] @ Rg.T + tg).astype(np.float32); x['nor'] = (x['nor'] @ Rg.T).astype(np.float32)
            for o in q_['clear']: ps += mesh_data(o)
            at = Vector(q_['at']) if q_['at'] is not None else -off
            for x in ps: x['pos'] = x['pos'] - conv(at); nt += len(x['idx']) // 3
            nodes.append((nm, ps, [float(v) for v in conv(at + off)]))
        kit.write_glb(os.path.join(SM, s.id + '.glb'), nodes)
        d = json.load(open(INDEX)) if os.path.exists(INDEX) else {}; d[s.id] = {'size': [round(size.x, 4), round(size.z, 4), round(size.y, 4)], 'hold': hold, 'tris': nt, **({'_icon': icon} if icon else {})}
        json.dump(d, open(INDEX, 'w'), indent=0); kit.write_credits()
        kb = sum(os.path.getsize(os.path.join(ST, f'{name}_{k_}.webp')) for k_ in 'anr') / 1024 if lows else 0
        print(f"SHIPPED {s.id}: {nt} tris [{' '.join(s.order)}] {[round(x, 3) for x in size]} maps {kb:.0f} KB glb {os.path.getsize(os.path.join(SM, s.id + '.glb')) / 1024:.0f} KB, {time.time() - s.t0:.0f} s", flush=True)


def outward(objs):
    """the game does not draw a face seen from behind: turn round every loose piece that is mostly seen from its back"""
    from mathutils.bvhtree import BVHTree
    V, F, own, comps = [], [], [], []
    for o in objs:
        me = o.data; base = len(V); V += [o.matrix_world @ v.co for v in me.vertices]; up = list(range(len(me.vertices)))
        def root(i):
            while up[i] != i: up[i] = up[up[i]]; i = up[i]
            return i
        seen = {}
        for v in me.vertices: k = tuple(round(c, 6) for c in v.co); up[root(v.index)] = root(seen.setdefault(k, v.index))
        for e in me.edges: a, b = root(e.vertices[0]), root(e.vertices[1]); up[a] = b
        ids = {}
        for p in me.polygons:
            r = root(p.vertices[0])
            if r not in ids: ids[r] = len(comps); comps.append([o, [], 0, 0])
            comps[ids[r]][1].append(p.index); F.append([base + i for i in p.vertices]); own.append(ids[r])
    if not F: return 0
    t = BVHTree.FromPolygons(V, F); lo = Vector([min(v[i] for v in V) for i in range(3)]); hi = Vector([max(v[i] for v in V) for i in range(3)]); c = (lo + hi) / 2; R_ = (hi - lo).length / 2
    for i in range(50):
        z = 1 - (i + 0.5) / 50 * 1.8; a = i * 2.39996; d = Vector((math.sqrt(max(0, 1 - z * z)) * math.cos(a), math.sqrt(max(0, 1 - z * z)) * math.sin(a), z)); u = d.orthogonal().normalized(); w = d.cross(u)
        for x in range(28):
            for y in range(28):
                h = t.ray_cast(c + d * R_ * 2 + (u * (x - 13.5) + w * (y - 13.5)) * R_ / 14, -d)
                if h[0] is None: continue
                f = F[h[2]]; n = (V[f[1]] - V[f[0]]).cross(V[f[2]] - V[f[0]]) if len(f) == 3 else h[1]; comps[own[h[2]]][2 if n.dot(d) > 0 else 3] += 1
    k = 0
    for o in objs:
        bad = [i for q in comps if q[0] == o and q[3] > 3 and q[3] > 1.5 * q[2] for i in q[1]]
        if not bad: continue
        k += len(bad); bm = bmesh.new(); bm.from_mesh(o.data); bm.faces.ensure_lookup_table(); bmesh.ops.reverse_faces(bm, faces=[bm.faces[i] for i in bad]); bm.to_mesh(o.data); bm.free(); o.data.update()
    return k


def turned(low):
    """wheels: a piece of the ring marked `rep` was baked once; here it is set round the z axis as often as it says"""
    a = np.empty(len(low.data.polygons), np.int32); low.data.attributes['rep'].data.foreach_get('value', a)
    if a.max() < 2: return
    bm = bmesh.new(); bm.from_mesh(low.data); bm.faces.ensure_lookup_table(); allv = []
    for n in sorted(set(a.tolist()) - {1}):
        src = [bm.faces[i] for i in np.nonzero(a == n)[0]]; allv += list({v for f in src for v in f.verts})
        for k in range(1, n): d = bmesh.ops.duplicate(bm, geom=src)['geom']; v = [x for x in d if isinstance(x, bmesh.types.BMVert)]; bmesh.ops.rotate(bm, verts=v, cent=(0, 0, 0), matrix=Matrix.Rotation(math.tau * k / n, 3, 'Z')); allv += v
        bm.faces.ensure_lookup_table()
    bmesh.ops.remove_doubles(bm, verts=allv, dist=2e-5); bm.to_mesh(low.data); bm.free(); low.data.update()


def sector(prof, n, rep, look, k=1.0):
    """1/rep of a ring turned from `prof` ((r, z), outside from below upwards), n segments in the whole ring"""
    m = n // rep; rm = max(r for r, _ in prof); arc = [0.0]; [arc.append(arc[-1] + math.dist(a, b)) for a, b in zip(prof, prof[1:])]; bm = bmesh.new(); uvl = bm.loops.layers.uv.new('src'); V = [[bm.verts.new((r * math.cos(math.tau * i / n), r * math.sin(math.tau * i / n), z)) for r, z in prof] for i in range(m + 1)]
    for i in range(m):
        for j in range(len(prof) - 1):
            f = bm.faces.new((V[i][j], V[i + 1][j], V[i + 1][j + 1], V[i][j + 1])); f.smooth = True
            for l, (a, b) in zip(f.loops, ((i, j), (i + 1, j), (i + 1, j + 1), (i, j + 1))): l[uvl].uv = (math.tau * rm * a / n, arc[b])
    o = new_obj('sector', bm, look); o['rep'] = rep; isl(o, k); return o


def thin(o, target):
    n = tris(o)
    if n > target:
        m = o.modifiers.new('d', 'DECIMATE'); m.ratio = target / n; m.use_collapse_triangulate = True; realize(o)
        for p in o.data.polygons: p.use_smooth = True
    return o


def islands(o):
    """a 'bake' layer for one object: its own laid-out UVs if it is marked, else a fresh unwrap; both in metres"""
    me = o.data
    if 'src' not in me.uv_layers:
        if len(me.uv_layers): me.uv_layers[0].name = 'src'
        else: box_uv(o)
    if 'bake' in me.uv_layers: me.uv_layers.remove(me.uv_layers['bake'])
    l = me.uv_layers.new(name='bake'); me.uv_layers.active = l; l.active_render = True; only(o)
    if o.get('isl'):
        n = len(me.loops); a = np.empty(n * 2, np.float32); me.uv_layers['src'].data.foreach_get('uv', a); a = a.reshape(-1, 2); a[:, 0] *= o.get('aspect', 1.0); me.uv_layers['bake'].data.foreach_set('uv', a.reshape(-1))
        k = float(o['isl'])
    else:
        bpy.ops.object.mode_set(mode='EDIT'); bpy.ops.mesh.select_all(action='SELECT'); bpy.ops.uv.smart_project(angle_limit=math.radians(float(o.get('angle', 62))), island_margin=0.0, area_weight=0.0, correct_aspect=True, scale_to_bounds=False); bpy.ops.object.mode_set(mode='OBJECT'); k = float(o.get('boost', 1.0))
    a = me.attributes.get('boost') or me.attributes.new('boost', 'FLOAT', 'FACE'); a.data.foreach_set('value', [k] * len(me.polygons)); return o


def pack(o, margin):
    me = o.data; only(o); bpy.ops.object.mode_set(mode='EDIT'); bpy.ops.mesh.select_all(action='SELECT'); bpy.ops.uv.select_all(action='SELECT'); bpy.ops.uv.average_islands_scale(); bpy.ops.object.mode_set(mode='OBJECT')
    b = np.empty(len(me.polygons), np.float32); me.attributes['boost'].data.foreach_get('value', b); n = len(me.loops); uv = np.empty(n * 2, np.float32); lay = me.uv_layers['bake'].data; lay.foreach_get('uv', uv); uv = uv.reshape(-1, 2)
    tot = np.empty(len(me.polygons), np.int32); me.polygons.foreach_get('loop_total', tot); uv *= np.repeat(b, tot)[:, None]; lay.foreach_set('uv', uv.reshape(-1))
    bpy.ops.object.mode_set(mode='EDIT'); bpy.ops.mesh.select_all(action='SELECT'); bpy.ops.uv.select_all(action='SELECT'); bpy.ops.uv.pack_islands(margin=margin, margin_method='FRACTION', rotate=True, rotate_method='CARDINAL'); bpy.ops.object.mode_set(mode='OBJECT'); return o


def bake_all(low, his, name, res, spp, ao_dist, ao_floor, q, cage, res_a=None):
    sc = bpy.context.scene; sc.cycles.use_denoising = False
    if sc.world is None: sc.world = bpy.data.worlds.new('w')
    # the low mesh taken apart by group: 0 bakes itself, the others take from their fine mesh
    grp = np.empty(len(low.data.polygons), np.int32); low.data.attributes['grp'].data.foreach_get('value', grp); jobs = []
    for gi in sorted(set(grp.tolist())):
        c = copy(low); bm = bmesh.new(); bm.from_mesh(c.data); bm.faces.ensure_lookup_table(); bmesh.ops.delete(bm, geom=[f for f in bm.faces if grp[f.index] != gi], context='FACES'); bm.to_mesh(c.data); bm.free(); c.data.uv_layers.active = c.data.uv_layers['bake']; jobs.append((c, his[gi - 1] if gi else None))
    low.hide_render = True; src = [h or c for c, h in jobs]
    for x in sc.objects: x.hide_render = x not in src
    tg = {}
    for o in src:
        for i, m in enumerate(o.data.materials):
            if m is None: o.data.materials[i] = next(x for x in o.data.materials if x)
        for m in o.data.materials: tg[m.name] = kit.LOOKS[m.name]
    for L_ in tg.values():
        g = L_['g']; L_['tex'] = g.add('ShaderNodeTexImage'); L_['em'] = g.add('ShaderNodeEmission'); cc = L_['cc'] = g.add('ShaderNodeCombineColor')
        a = g.ramp(g.ao(ao_dist, samples=5), 0.0, 1.0, ao_floor, 1.0); g.put(cc.inputs[0], a); g.put(cc.inputs[1], L_['rough']); g.put(cc.inputs[2], L_['metal'])
    tm = bpy.data.materials.new('target'); tm.use_nodes = True; tt = tm.node_tree.nodes.new('ShaderNodeTexImage'); tm.node_tree.nodes.active = tt; out = {}
    for c, h in jobs:
        if h: c.data.materials.clear(); c.data.materials.append(tm); [setattr(p, 'material_index', 0) for p in c.data.polygons]
    mask = {}
    for kind in 'arn':
        rs = res_a if (kind == 'a' and res_a) else res; acc = None; al = None
        for c, h in jobs:
            im = bpy.data.images.new('b', rs, rs, alpha=True, float_buffer=True); im.colorspace_settings.name = 'Non-Color'; tt.image = im
            for L_ in tg.values():
                nt = L_['g'].nt; L_['tex'].image = im; nt.nodes.active = L_['tex']; L_['tex'].select = True
                if kind == 'n': nt.links.new(L_['bsdf'].outputs[0], L_['out'].inputs[0])
                else: L_['g'].put(L_['em'].inputs[0], L_['col'] if kind == 'a' else L_['cc'].outputs[0]); nt.links.new(L_['em'].outputs[0], L_['out'].inputs[0])
            sc.cycles.samples = spp if kind != 'n' else 4; sc.render.bake.margin = 0; c.hide_render = False
            if h: only(c); h.hide_set(False); h.select_set(True); bpy.context.view_layer.objects.active = c; bpy.ops.object.bake(type='NORMAL' if kind == 'n' else 'EMIT', use_clear=True, use_selected_to_active=True, cage_extrusion=cage, max_ray_distance=cage * 2.5, margin=0); c.hide_render = True
            else: only(c); bpy.ops.object.bake(type='NORMAL' if kind == 'n' else 'EMIT', use_clear=True, use_selected_to_active=False, margin=0)
            a = np.empty(rs * rs * 4, np.float32); im.pixels.foreach_get(a); a = a.reshape(rs, rs, 4)[::-1]; bpy.data.images.remove(im); w = a[..., 3:4] > 0.5
            if kind == 'r': mask[c.name] = w                                                  # a normal bake calls every pixel covered: take the mask of the pass before
            if kind == 'n': w = mask[c.name]
            if acc is None: acc = np.where(w, a[..., :3], 0); al = w.copy()
            else: acc = np.where(w, a[..., :3], acc); al |= w
        acc = spread(acc, al[..., 0], max(8, rs // 32)); sr = lambda x: np.where(x <= 0.0031308, x * 12.92, 1.055 * np.clip(x, 1e-6, 1) ** (1 / 2.4) - 0.055)
        if kind == 'a': acc = sr(acc)
        if kind == 'n': N = acc * 2 - 1; N /= np.maximum(np.linalg.norm(N, axis=2, keepdims=True), 1e-6); acc = N * 0.5 + 0.5
        p = os.path.join(kit.WORK, f'{name}_{kind}.png'); Image.fromarray((np.clip(acc, 0, 1) * 255 + 0.5).astype(np.uint8)).save(p); out[kind] = p
    kit.ship_maps(name, out['a'], out['n'], out['r'], q=q)
    for c, h in jobs: bpy.data.objects.remove(c)


def spread(a, m, n):
    """grow what is baked outwards, then fill the rest with its mean"""
    a = a.copy(); m = m.copy()
    for _ in range(n):
        s = np.zeros_like(a); c = np.zeros(m.shape, np.float32)
        for dy, dx in ((0, 1), (0, -1), (1, 0), (-1, 0), (1, 1), (1, -1), (-1, 1), (-1, -1)):
            mm = np.roll(m, (dy, dx), (0, 1)); s += np.roll(a, (dy, dx), (0, 1)) * mm[..., None]; c += mm
        new = (~m) & (c > 0); a[new] = s[new] / c[new][:, None]; m |= new
    if m.any(): a[~m] = a[m].mean(0)
    return a


def clear_mat(name, **k):
    """a see-through material without maps; `shader` parameters for glass.gdshader go in `params`"""
    m = bpy.data.materials.get(name) or bpy.data.materials.new(name); kit.material(name, maps=None, **k); return m


CLEAR = dict(
    it_glass=dict(color=[0.6, 0.7, 0.67], rough=0.06, alpha='blend', opacity=0.12, two_sided=True, shader='items/glass.gdshader', params=dict(tint=[0.42, 0.52, 0.49], body=0.035, rim=0.52, rough=0.05)),
    it_pet=dict(color=[0.66, 0.76, 0.84], rough=0.12, alpha='blend', opacity=0.11, two_sided=True, shader='items/glass.gdshader', params=dict(tint=[0.50, 0.60, 0.68], body=0.035, rim=0.42, rough=0.13)),
    it_glass_brown=dict(color=[0.16, 0.055, 0.012], rough=0.07, alpha='blend', opacity=0.72, two_sided=True, shader='items/glass.gdshader', params=dict(tint=[0.13, 0.042, 0.008], body=0.62, rim=0.97, rough=0.06)),
    it_glass_green=dict(color=[0.03, 0.10, 0.035], rough=0.07, alpha='blend', opacity=0.66, two_sided=True, shader='items/glass.gdshader', params=dict(tint=[0.02, 0.075, 0.025], body=0.55, rim=0.96, rough=0.06)),
    it_amber=dict(color=[0.72, 0.20, 0.02], rough=0.16, alpha='blend', opacity=0.52, two_sided=True, shader='items/glass.gdshader', params=dict(tint=[0.66, 0.17, 0.015], body=0.40, rim=0.90, rough=0.16)),
    it_water=dict(color=[0.3, 0.42, 0.47], rough=0.03, alpha='blend', opacity=0.32, shader='items/glass.gdshader', params=dict(tint=[0.20, 0.31, 0.35], body=0.20, rim=0.72, rough=0.03, spec=0.15)),
    it_murk=dict(color=[0.20, 0.112, 0.028], rough=0.05, alpha='blend', opacity=0.93, shader='items/glass.gdshader', params=dict(tint=[0.092, 0.048, 0.012], body=0.94, rim=0.99, rough=0.05, spec=0.1)),
    it_whiskey=dict(color=[0.2, 0.045, 0.004], rough=0.03, alpha='blend', opacity=0.8, shader='items/glass.gdshader', params=dict(tint=[0.082, 0.021, 0.0015], body=0.82, rim=0.96, rough=0.03, spec=0.1)),
    it_serum=dict(color=[0.20, 0.62, 0.30], rough=0.03, alpha='blend', opacity=0.70, shader='items/glass.gdshader', params=dict(tint=[0.09, 0.38, 0.16], body=0.60, rim=0.92, rough=0.03, glow=0.25, spec=0.15)),
    it_petrol=dict(color=[0.55, 0.36, 0.06], rough=0.03, alpha='blend', opacity=0.55, shader='items/glass.gdshader', params=dict(tint=[0.52, 0.33, 0.05], body=0.45, rim=0.9, rough=0.03, spec=0.15)),
    it_foil_clear=dict(color=[0.86, 0.88, 0.88], rough=0.18, alpha='blend', opacity=0.16, two_sided=True, shader='items/glass.gdshader', params=dict(tint=[0.80, 0.83, 0.84], body=0.07, rim=0.45, rough=0.18)),
)
def cm(name): return clear_mat(name, **CLEAR[name])


# solid parts that are also seen from behind: through a clear container, or past an open edge
BOTH = set('water_bottle dirty_water empty_bottle bourbon serum coolant jar berry_jam preserved_veg antibiotics vitamins painkillers instant_coffee peanut_butter milk molotov lighter zombie_tissue can_opener electronics rotor muffler book_engineering book_carpentry book_scavenging book_firstaid wrench stone copper_ore bauxite sulfur iron_ore gold_ore gas_can_empty walts_note rubber cheese'.split())
REG = {}
def item(f): REG[f.__name__] = f; return f


def go(argv=None):
    argv = sys.argv[1:] if argv is None else argv; want = [a for a in argv if not a.startswith('-')]
    for n in want or [k for k, f in REG.items() if f.__module__ == '__main__']:
        try: REG[n]()
        except Exception: import traceback; print('FAILED', n); traceback.print_exc()
