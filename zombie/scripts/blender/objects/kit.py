"""Shared tools for the object models: Poly Haven scans in, bevelled and worn meshes built, textures baked, and
.glb + .webp + material definitions written into the Godot project.

Run any script in this folder with Blender's Python module:  <blender python> <script>.py [names...]
Blender space is Z up; glTF/Godot (x, y, z) = Blender (x, z, -y). Meshes carry only material names: their maps and
numbers are in assets/tex/obj/materials.json, which scripts/mats.gd reads next to assets/materials.json.
"""
import bpy, bmesh, json, math, os, random, struct, subprocess, sys
import numpy as np
from mathutils import Vector, Matrix, Euler, noise
from PIL import Image

SCRATCH = os.environ.get('REKINDLE_SCRATCH', '/tmp/claude-0/s/444904958188/scratchpad')     # downloads and working files: never the repo
HERE = os.path.dirname(os.path.abspath(__file__))
GODOT = os.path.normpath(os.path.join(HERE, '..', '..', '..', 'godot'))
MODELS = os.path.join(GODOT, 'assets', 'models')
TEX = os.path.join(GODOT, 'assets', 'tex', 'obj')
WORK = os.path.join(SCRATCH, 'obj', 'work')
os.makedirs(TEX, exist_ok=True); os.makedirs(WORK, exist_ok=True)
THREADS = int(os.environ.get('THREADS', '3'))
random.seed(7)


# ------------------------------------------------------------------ scene
def clear():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    sc = bpy.context.scene
    sc.render.engine = 'CYCLES'; sc.cycles.device = 'CPU'; sc.render.threads_mode = 'FIXED'; sc.render.threads = THREADS
    LOOKS.clear(); FINE[0] = 1.0


def link(o):
    bpy.context.scene.collection.objects.link(o); return o


def only(*objs):
    bpy.ops.object.select_all(action='DESELECT')
    for o in objs: o.select_set(True)
    bpy.context.view_layer.objects.active = objs[0]


def apply(o, matrix=None):
    """bake the object's transform (and an extra matrix) into its mesh"""
    m = (matrix or Matrix()) @ o.matrix_world
    if o.data.users > 1: o.data = o.data.copy()
    o.data.transform(m)
    if m.determinant() < 0: o.data.flip_normals()
    o.parent = None; o.matrix_world = Matrix(); return o


def join(objs, name=None):
    objs = [o for o in objs if o is not None]
    for o in objs: realize(o)
    only(*objs)
    if len(objs) > 1: bpy.ops.object.join()
    o = bpy.context.view_layer.objects.active
    if name: o.name = name
    return o


def realize(o):
    """apply modifiers"""
    if o.modifiers:
        only(o)
        for m in list(o.modifiers):
            if m.type == 'ARMATURE' or not m.show_viewport: o.modifiers.remove(m); continue
            bpy.ops.object.modifier_apply(modifier=m.name)
    return apply(o)


def copy(o, matrix=None):
    c = o.copy(); c.data = o.data.copy(); link(c)
    if matrix is not None: apply(c, matrix)
    return c


def bounds(*objs):
    p = np.concatenate([verts(o) for o in objs]); return Vector(p.min(0)), Vector(p.max(0))


def verts(o):
    a = np.empty(len(o.data.vertices) * 3, np.float32); o.data.vertices.foreach_get('co', a); a = a.reshape(-1, 3)
    m = np.array(o.matrix_world); return a @ m[:3, :3].T + m[:3, 3]


def tris(*objs): return sum(sum(len(p.vertices) - 2 for p in o.data.polygons) for o in objs)


def decimate(o, target):
    realize(o); n = tris(o)
    if n > target:
        m = o.modifiers.new('d', 'DECIMATE'); m.ratio = target / n; m.use_collapse_triangulate = True; realize(o)
    return o


def smooth(o, angle=40):
    only(o); bpy.ops.object.shade_smooth_by_angle(angle=math.radians(angle)); return o


def T(x=0, y=0, z=0): return Matrix.Translation((x, y, z))
def R(x=0, y=0, z=0): return Euler((math.radians(x), math.radians(y), math.radians(z))).to_matrix().to_4x4()
def S(x, y=None, z=None): return Matrix.Diagonal((x, x if y is None else y, x if z is None else z, 1))


# ------------------------------------------------------------------ Poly Haven
def ph(asset, res='1k', kind='gltf'):
    d = os.path.join(SCRATCH, 'ph', f'{asset}_{res}')
    want = os.path.join(d, asset + '.gltf') if kind == 'gltf' else d
    if not os.path.exists(want) or (kind == 'tex' and not any(f.startswith('Diffuse') for f in os.listdir(d))):
        subprocess.run([sys.executable, os.path.join(SCRATCH, 'ph.py'), asset, res, kind], check=True, stdout=subprocess.DEVNULL)
    credit(asset)
    return want


_credits = set()
def credit(asset): _credits.add(asset)


def scan(asset, res='1k', keep=None, drop=None):
    """import a scanned model; returns its mesh objects with transforms applied"""
    before = set(bpy.data.objects)
    bpy.ops.import_scene.gltf(filepath=ph(asset, res))
    new = [o for o in bpy.data.objects if o not in before]
    out = []
    for o in [o for o in new if o.type == 'MESH']:
        if (keep and not any(k in o.name for k in keep)) or (drop and any(k in o.name for k in drop)): continue
        m = o.matrix_world.copy(); o.parent = None; o.matrix_world = m; apply(o); out.append(o)
    for o in new:
        if o not in out: bpy.data.objects.remove(o)
    return out


def scan_maps(mat):
    """the picture files behind an imported material: (colour, normal, occlusion-roughness-metal)"""
    col = nor = orm = None
    for n in mat.node_tree.nodes:
        if n.type != 'TEX_IMAGE' or n.image is None: continue
        f = bpy.path.abspath(n.image.filepath) or n.image.filepath_raw
        l = os.path.basename(f).lower()
        if 'nor' in l: nor = f
        elif '_arm' in l or '_rough' in l or '_metal' in l.replace(l.split('_')[0], '', 1) and 'diff' not in l: orm = f
        elif 'diff' in l or 'col' in l: col = f
    return col, nor, orm


# ------------------------------------------------------------------ building shapes
_rnd = random.Random(3)


def new_obj(name, bm, look=None):
    me = bpy.data.meshes.new(name); bm.to_mesh(me); bm.free()
    o = link(bpy.data.objects.new(name, me))
    if look is not None: me.materials.append(look)
    return o


def bevel(o, w, seg=2, angle=35, clamp=True):
    m = o.modifiers.new('b', 'BEVEL'); m.width = w; m.segments = seg; m.limit_method = 'ANGLE'; m.angle_limit = math.radians(angle)
    m.use_clamp_overlap = clamp; m.harden_normals = False; m.miter_outer = 'MITER_ARC'
    return realize(o)


def box(size, at=(0, 0, 0), look=None, rot=(0, 0, 0), b=0.004, seg=2, grain=None, uv=True, taper=None):
    """a bevelled box; `at` is its centre. taper=(axis, k): the +axis end is scaled by k"""
    bm = bmesh.new(); bmesh.ops.create_cube(bm, size=1.0)
    for v in bm.verts: v.co = Vector((v.co.x * size[0], v.co.y * size[1], v.co.z * size[2]))
    if taper:
        ax, k = taper
        for v in bm.verts:
            if v.co[ax] > 0:
                for i in range(3):
                    if i != ax: v.co[i] *= k
    o = new_obj('box', bm, look)
    if b > 0: bevel(o, min(b, min(size) * 0.45), seg)
    smooth(o, 35)
    if uv: box_uv(o, grain)
    apply(o, T(*at) @ R(*rot)); return o


def cyl(r, h, at=(0, 0, 0), look=None, rot=(0, 0, 0), n=20, b=0.002, seg=2, r2=None, cap=True):
    """a cylinder (or cone) standing on Z, centred at `at`"""
    p = [(r, -h / 2), (r if r2 is None else r2, h / 2)]
    if cap: p = [(0, -h / 2)] + p + [(0, h / 2)]
    o = lathe(p, look=look, n=n, b=b, seg=seg); apply(o, T(*at) @ R(*rot)); return o


def lathe(profile, at=(0, 0, 0), look=None, rot=(0, 0, 0), n=24, b=0.0, seg=2, arc=360, angle=35):
    """turn a profile [(radius, z), ...] about Z; its UVs run round it and along it in metres"""
    bm = bmesh.new(); uvl = bm.loops.layers.uv.new('src'); rings = []
    full = arc >= 360; m = n if full else n + 1
    s = [0.0]
    for i in range(1, len(profile)): s.append(s[-1] + math.dist(profile[i], profile[i - 1]))
    rr = max(p[0] for p in profile)
    for r, z in profile:
        if r <= 1e-6: rings.append([bm.verts.new((0, 0, z))])
        else: rings.append([bm.verts.new((r * math.cos(math.radians(arc) * k / n), r * math.sin(math.radians(arc) * k / n), z)) for k in range(m)])
    ox, oy = _rnd.random() * 3, _rnd.random() * 3
    for i in range(len(rings) - 1):
        a, c = rings[i], rings[i + 1]
        for k in range(n):
            k2 = (k + 1) % m if full else k + 1
            quad = [a[k] if len(a) > 1 else a[0], a[k2] if len(a) > 1 else None, c[k2] if len(c) > 1 else c[0], c[k] if len(c) > 1 else None]
            uv = [(k, s[i]), (k + 1, s[i]), (k + 1, s[i + 1]), (k, s[i + 1])]
            q = [(v, t) for v, t in zip(quad, uv) if v is not None]
            if len({v for v, t in q}) < 3: continue
            f = bm.faces.new([v for v, t in q]); f.smooth = True
            for l, (v, t) in zip(f.loops, q): l[uvl].uv = (t[0] / n * math.tau * rr * arc / 360 + ox, t[1] + oy)
    o = new_obj('lathe', bm, look)
    if b > 0: bevel(o, b, seg, angle)
    smooth(o, angle); apply(o, T(*at) @ R(*rot)); return o


def tube(path, r, look=None, n=12, closed=False, b=None, caps=True, up=None, profile=None):
    """a tube (or any closed 2D profile) along a path of points; r may be a list, one per point"""
    P = [Vector(p) for p in path]; bm = bmesh.new(); uvl = bm.loops.layers.uv.new('src'); rings = []; s = [0.0]
    rad = r if isinstance(r, (list, tuple)) else [r] * len(P)
    for i in range(1, len(P)): s.append(s[-1] + (P[i] - P[i - 1]).length)
    d0 = ((P[1] - P[-1]) if closed else (P[1] - P[0])).normalized()
    u = Vector(up) if up else d0.orthogonal(); u = (u - d0 * u.dot(d0)).normalized()
    prof = profile or [(math.cos(math.tau * k / n), math.sin(math.tau * k / n)) for k in range(n)]
    m = len(prof); per = [0.0]
    for k in range(1, m + 1): per.append(per[-1] + math.dist(prof[k % m], prof[k - 1]))
    for i, p in enumerate(P):
        a = P[(i - 1) % len(P)] if (i > 0 or closed) else None; c = P[(i + 1) % len(P)] if (i < len(P) - 1 or closed) else None
        din = (p - a).normalized() if a is not None else None; dout = (c - p).normalized() if c is not None else None
        d = ((din or dout) + (dout or din)).normalized()
        u = (u - d * u.dot(d)).normalized(); w = d.cross(u)
        k_ = 1.0 / max(0.5, math.sqrt(max(0.0, (1 + (din.dot(dout) if din and dout else 1)) / 2)))      # mitre
        side = (dout - din) if din and dout and (dout - din).length > 1e-4 else None
        ring = []
        for q in prof:
            off = u * q[0] * rad[i] + w * q[1] * rad[i]
            if side is not None: sn = side.normalized(); off += sn * off.dot(sn) * (k_ - 1)
            ring.append(bm.verts.new(p + off))
        rings.append(ring)
    ox, oy = _rnd.random() * 3, _rnd.random() * 3; rm = max(rad)
    for i in range(len(rings) if closed else len(rings) - 1):
        a, c = rings[i], rings[(i + 1) % len(rings)]; s1 = s[i + 1] if i + 1 < len(s) else s[-1] + (P[0] - P[-1]).length
        for k in range(m):
            f = bm.faces.new((a[k], a[(k + 1) % m], c[(k + 1) % m], c[k])); f.smooth = True
            for l, t in zip(f.loops, ((per[k], s[i]), (per[k + 1], s[i]), (per[k + 1], s1), (per[k], s1))): l[uvl].uv = (t[0] * rm + ox, t[1] + oy)
    if caps and not closed:
        for ring, flip in ((rings[0], True), (rings[-1], False)):
            f = bm.faces.new(ring[::-1] if flip else ring)
            for l in f.loops: l[uvl].uv = (l.vert.co.x + ox, l.vert.co.z + l.vert.co.y + oy)
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    o = new_obj('tube', bm, look)
    if b: bevel(o, b, 2, 50)
    return smooth(o, 45)


def plate(outline, depth, look=None, b=0.002, seg=2, axis='y', at=(0, 0, 0), rot=(0, 0, 0), holes=(), grain=None, angle=35):
    """extrude a 2D outline (x, z) by `depth` along Y (centred), bevelled; holes are cut with a boolean"""
    bm = bmesh.new(); f = bm.faces.new([bm.verts.new((p[0], -depth / 2, p[1])) for p in outline])
    ext = bmesh.ops.extrude_face_region(bm, geom=[f])
    for v in ext['geom']:
        if isinstance(v, bmesh.types.BMVert): v.co.y += depth
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces); o = new_obj('plate', bm, look)
    for h in holes: cut(o, plate(h, depth * 3, b=0))
    if b > 0: bevel(o, b, seg, angle)
    smooth(o, 30); box_uv(o, grain); apply(o, T(*at) @ R(*rot)); return o


def cut(o, tool, op='DIFFERENCE', keep=False, solver='EXACT'):
    realize(o); realize(tool)
    if o.data.materials and not tool.data.materials: tool.data.materials.append(o.data.materials[0])
    m = o.modifiers.new('c', 'BOOLEAN'); m.operation = op; m.object = tool; m.solver = solver
    only(o); bpy.ops.object.modifier_apply(modifier=m.name)
    if not keep: bpy.data.objects.remove(tool)
    return o


def arc_pts(cx, cz, r, a0, a1, n):
    return [(cx + r * math.cos(math.radians(a0 + (a1 - a0) * i / n)), cz + r * math.sin(math.radians(a0 + (a1 - a0) * i / n))) for i in range(n + 1)]


def curve(pts, n=6, closed=False):
    """Catmull-Rom through points of any dimension"""
    P = [np.array(p, float) for p in pts]; out = []; L = len(P)
    for i in range(L if closed else L - 1):
        a, b, c, d = (P[(i + k) % L] if closed else P[min(max(i + k, 0), L - 1)] for k in (-1, 0, 1, 2))
        for k in range(n):
            t = k / n; out.append(tuple(0.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t ** 3)))
    if not closed: out.append(tuple(P[-1]))
    return out


def pillow(size, at=(0, 0, 0), look=None, rot=(0, 0, 0), puff=0.5, crease=0.012, n=22, seed=0, sag=0.0, power=4.0, seam=0.0):
    """a stuffed cushion: a superellipsoid pinched at its corners, with folds"""
    bm = bmesh.new(); uvl = bm.loops.layers.uv.new('src'); grid = {}
    sx, sy, sz = (s / 2 for s in size); ox, oy = _rnd.random() * 3, _rnd.random() * 3
    for side in (1, -1):
        for i in range(n + 1):
            for j in range(n + 1):
                u = -1 + 2 * i / n; v = -1 + 2 * j / n
                edge = i in (0, n) or j in (0, n)
                if side < 0 and edge: grid[side, i, j] = grid[1, i, j]; continue
                h = max(0.0, (1 - abs(u) ** power) * (1 - abs(v) ** power)) ** puff
                k = 1 - 0.05 * (abs(u) * abs(v)) ** 2 * 1.0
                bow = 1 - 0.045 * (1 - v * v) * abs(u) ** 6 ; bow2 = 1 - 0.045 * (1 - u * u) * abs(v) ** 6
                p = Vector((u * sx * k * bow, v * sy * k * bow2, side * sz * h))
                f = noise.noise(Vector((u * 2.1 + seed * 9.7, v * 2.1, side * 2.0 + seed))) + 0.55 * noise.noise(Vector((u * 5 + seed, v * 5 + 4, side + seed * 3.1)))
                rad = max(abs(u), abs(v)); wr = noise.noise(Vector((math.atan2(v, u) * 4.5, seed + side, 0.4))) * rad ** 3
                p.z += side * (f * crease + wr * crease * 1.3) * min(1.0, h * 2.2)
                p.z -= sag * (1 - (u * u + v * v) * 0.5) if side > 0 else 0
                grid[side, i, j] = bm.verts.new(p)
    for side in (1, -1):
        for i in range(n):
            for j in range(n):
                q = [grid[side, i, j], grid[side, i + 1, j], grid[side, i + 1, j + 1], grid[side, i, j + 1]]
                t = [(i, j), (i + 1, j), (i + 1, j + 1), (i, j + 1)]
                if side < 0: q.reverse(); t.reverse()
                f = bm.faces.new(q); f.smooth = True
                for l, w in zip(f.loops, t): l[uvl].uv = (w[0] / n * size[0] + ox + (3 if side < 0 else 0), w[1] / n * size[1] + oy)
    o = new_obj('pillow', bm, look)
    for p in o.data.polygons: p.use_smooth = True
    apply(o, T(*at) @ R(*rot)); return o


def sheet(fn, nu, nv, look=None, size=(1, 1), thick=0.0):
    """a surface from fn(u, v) -> (x, y, z), u and v in 0..1; UVs in metres by `size`"""
    bm = bmesh.new(); uvl = bm.loops.layers.uv.new('src'); ox, oy = _rnd.random() * 3, _rnd.random() * 3
    g = [[bm.verts.new(fn(i / nu, j / nv)) for j in range(nv + 1)] for i in range(nu + 1)]
    for i in range(nu):
        for j in range(nv):
            f = bm.faces.new((g[i][j], g[i + 1][j], g[i + 1][j + 1], g[i][j + 1])); f.smooth = True
            for l, w in zip(f.loops, ((i, j), (i + 1, j), (i + 1, j + 1), (i, j + 1))): l[uvl].uv = (w[0] / nu * size[0] + ox, w[1] / nv * size[1] + oy)
    o = new_obj('sheet', bm, look)
    if thick:
        m = o.modifiers.new('s', 'SOLIDIFY'); m.thickness = thick; m.offset = -1; realize(o)
    for p in o.data.polygons: p.use_smooth = True
    return o


def wobble(o, amp, scale=1.0, seed=0.0, axis=None):
    """push vertices about a little: nothing real is quite straight"""
    for v in o.data.vertices:
        q = v.co * scale + Vector((seed, seed * 1.7, -seed))
        d = Vector((noise.noise(q), noise.noise(q + Vector((7, 0, 0))), noise.noise(q + Vector((0, 9, 0))))) * amp
        if axis is not None: d = Vector([d[i] if i in axis else 0 for i in range(3)])
        v.co += d
    return o


def subsurf(o, lv=1):
    m = o.modifiers.new('s', 'SUBSURF'); m.levels = lv; m.render_levels = lv; return realize(o)


def mirror_x(o): return copy(o, Matrix.Diagonal((-1, 1, 1, 1)))


def box_uv(o, grain=None, layer='src', jitter=True):
    """UVs in metres, projected along each face's main axis; the V direction follows `grain` (0, 1, 2; default the longest side)"""
    me = o.data; d = o.dimensions if len(me.vertices) else (1, 1, 1)
    if grain is None: grain = max(range(3), key=lambda i: d[i])
    if layer not in me.uv_layers: me.uv_layers.new(name=layer)
    uv = me.uv_layers[layer].data; ox, oy = (_rnd.random() * 3, _rnd.random() * 3) if jitter else (0, 0)
    for p in me.polygons:
        n = p.normal; ax = max(range(3), key=lambda i: abs(n[i]))
        if ax == grain: a, b = [i for i in range(3) if i != ax]
        else: b = grain; a = [i for i in range(3) if i not in (ax, grain)][0]
        for li in p.loop_indices:
            c = me.vertices[me.loops[li].vertex_index].co; uv[li].uv = (c[a] + ox + ax * 0.37, c[b] + oy)
    return o


# ------------------------------------------------------------------ looks: worn materials, for baking
LOOKS = {}
FINE = [1.0]                    # how much finer the noise of wear and dirt is than on furniture (held things: about 5)
# textures whose grain runs across the picture; `src` UVs run V along the grain, so these are turned
ACROSS = {'black_walnut_veneer_02', 'black_walnut_veneer_01', 'european_walnut_veneer_05', 'natural_walnut_veneer', 'walnut_veneer_02', 'american_walnut_veneer', 'dark_wood', 'wood_table_worn', 'plywood', 'oak_wood_planks', 'coated_pine', 'stained_pine', 'wood_peeling_paint_weathered', 'fine_grained_wood',
          'blue_painted_planks', 'green_rough_planks', 'wooden_planks', 'wood_floor_worn', 'old_wood_floor', 'weathered_plank_siding', 'laminate_floor_02', 'painted_metal_shutter'}


class G:
    """a node tree with short names"""
    def __init__(s, nt): s.nt = nt
    def add(s, t, **k):
        n = s.nt.nodes.new(t)
        for a, v in k.items(): setattr(n, a, v)
        return n
    def put(s, sock, v):
        if isinstance(v, bpy.types.NodeSocket): s.nt.links.new(v, sock)
        elif v is not None:
            if hasattr(sock.default_value, '__len__') and not hasattr(v, '__len__'): v = [v] * len(sock.default_value)
            if hasattr(v, '__len__') and len(v) == 3 and len(sock.default_value) == 4: v = (*v, 1)
            sock.default_value = v
    def m(s, op, a, b=None, c=None, clamp=False):
        n = s.add('ShaderNodeMath', operation=op, use_clamp=clamp)
        for i, v in enumerate((a, b, c)):
            if v is not None: s.put(n.inputs[i], v)
        return n.outputs[0]
    def mix(s, f, a, b, mode='MIX'):
        n = s.add('ShaderNodeMix', data_type='RGBA', blend_type=mode); s.put(n.inputs[0], f); s.put(n.inputs[6], a); s.put(n.inputs[7], b); return n.outputs[2]
    def lerp(s, f, a, b):
        n = s.add('ShaderNodeMix', data_type='FLOAT'); s.put(n.inputs[0], f); s.put(n.inputs[2], a); s.put(n.inputs[3], b); return n.outputs[0]
    def ramp(s, v, lo, hi, a=0.0, b=1.0):
        n = s.add('ShaderNodeMapRange', interpolation_type='SMOOTHSTEP'); s.put(n.inputs[0], v); n.inputs[1].default_value = lo; n.inputs[2].default_value = hi
        n.inputs[3].default_value = a; n.inputs[4].default_value = b; return n.outputs[0]
    def coord(s, layer=None):
        if layer: return s.add('ShaderNodeUVMap', uv_map=layer).outputs[0]
        return s.add('ShaderNodeNewGeometry').outputs['Position']
    def noise(s, scale, detail=4, rough=0.6, vec=None, dist=0.0, stretch=None):
        v = vec or s.coord()
        if stretch:
            q = s.add('ShaderNodeVectorMath', operation='MULTIPLY'); s.put(q.inputs[0], v); q.inputs[1].default_value = stretch; v = q.outputs[0]
        n = s.add('ShaderNodeTexNoise'); s.put(n.inputs['Vector'], v); n.inputs['Scale'].default_value = scale * FINE[0]; n.inputs['Detail'].default_value = detail
        n.inputs['Roughness'].default_value = rough; n.inputs['Distortion'].default_value = dist; return n.outputs[0]
    def img(s, path, vec, data=False):
        i = bpy.data.images.load(path, check_existing=True); i.colorspace_settings.name = 'Non-Color' if data else 'sRGB'
        n = s.add('ShaderNodeTexImage', image=i); s.put(n.inputs[0], vec); return n.outputs[0]
    def ao(s, dist, inside=False, samples=4):
        n = s.add('ShaderNodeAmbientOcclusion', samples=samples, inside=inside); n.inputs['Distance'].default_value = dist; return n.outputs['AO']
    def edge(s, r, samples=3):
        """0 on flats, up to 1 where an edge turns within r (convex and concave alike)"""
        b = s.add('ShaderNodeBevel', samples=samples); b.inputs['Radius'].default_value = r
        g = s.add('ShaderNodeNewGeometry'); d = s.add('ShaderNodeVectorMath', operation='DOT_PRODUCT')
        s.put(d.inputs[0], b.outputs[0]); s.put(d.inputs[1], g.outputs['Normal']); return s.m('SUBTRACT', 1.0, d.outputs['Value'], clamp=True)
    def rgb(s, c):
        n = s.add('ShaderNodeSeparateColor'); s.put(n.inputs[0], c); return n.outputs


def lin(c):
    """'#rrggbb' or sRGB triple in 0..1 -> linear"""
    if isinstance(c, str): c = [int(c[i:i + 2], 16) / 255 for i in (1, 3, 5)]
    return tuple(x / 12.92 if x <= 0.04045 else ((x + 0.055) / 1.055) ** 2.4 for x in c)


def look(name, scan=None, size=None, color=None, tint=None, sat=1.0, val=1.0, rough=None, rough_mul=1.0, rough_add=0.0, metal=None, bump=1.0, turn=0.0,
         wear=None, dirt=None, rust=None, ground=None, streak=None, mottle=0.0, res='1k', emit=None, grit=0.0, paint=None, lum=None, ribs=None, peel=None):
    """a material made to be baked.
      scan    a Poly Haven texture set, `size` metres to the tile (default its real size); `turn` degrees
      color   a flat sRGB colour instead (with `rough`, `metal`); with a scan: recolour it, keeping its light and dark
      tint    multiply (sRGB)
      wear    dict(color, rough, metal, r=edge radius, k=amount) what shows where edges are rubbed
      dirt    dict(color, k, dist) grime in corners; ground dict(color, k, h) mud from the floor up; streak dict(color, k) runs down
      rust    dict(k, scale) patches of rust, thicker in corners and at edges"""
    mt = bpy.data.materials.new(name); mt.use_nodes = True; nt = mt.node_tree; nt.nodes.clear(); g = G(nt)
    R_ = rough if rough is not None else 0.6; M_ = metal if metal is not None else 0.0
    bsdf = g.add('ShaderNodeBsdfPrincipled'); out = g.add('ShaderNodeOutputMaterial'); nt.links.new(bsdf.outputs[0], out.inputs[0])
    nrm = None
    if scan:
        d = ph(scan, res, 'tex'); fs = {f.split('.')[0]: os.path.join(d, f) for f in os.listdir(d)}
        size = size or json.load(open(os.path.join(SCRATCH, 'ph_textures.json')))[scan]['dimensions'][0] / 1000
        mp = g.add('ShaderNodeMapping'); g.put(mp.inputs[0], g.coord('src')); mp.inputs['Scale'].default_value = (1 / size, 1 / size, 1); mp.inputs['Rotation'].default_value = (0, 0, math.radians(turn + (90 if scan in ACROSS else 0)))
        v = mp.outputs[0]; col = g.img(fs['Diffuse'], v)
        if sat != 1.0 or val != 1.0:
            h = g.add('ShaderNodeHueSaturation'); h.inputs['Saturation'].default_value = sat; h.inputs['Value'].default_value = val; g.put(h.inputs['Color'], col); col = h.outputs[0]
        if color is not None:
            bw = g.add('ShaderNodeRGBToBW'); g.put(bw.inputs[0], col); k = g.m('MULTIPLY', bw.outputs[0], 1.0 / (lum or 0.3)); k = g.m('ADD', 0.45, g.m('MULTIPLY', k, 0.55))
            c2 = g.add('ShaderNodeVectorMath', operation='SCALE'); c2.inputs[0].default_value = lin(color); g.put(c2.inputs['Scale'], k); col = c2.outputs[0]
        if 'arm' in fs:
            a = g.rgb(g.img(fs['arm'], v, True)); rs = a[1]; ms = a[2]
            R_ = g.m('ADD', g.m('MULTIPLY', rs, rough_mul), rough_add, clamp=True) if rough is None else g.m('MULTIPLY', g.m('ADD', 0.6, g.m('MULTIPLY', rs, 0.6)), rough, clamp=True)
            if metal is None: M_ = ms
        if 'nor_gl' in fs and bump:
            n = g.add('ShaderNodeNormalMap', uv_map='src'); n.inputs['Strength'].default_value = bump; g.put(n.inputs[1], g.img(fs['nor_gl'], v, True)); nrm = n.outputs[0]
    else:
        rgb = g.add('ShaderNodeRGB'); rgb.outputs[0].default_value = (*lin(color or (0.5, 0.5, 0.5)), 1); col = rgb.outputs[0]
        R_ = g.m('ADD', R_, g.m('MULTIPLY', g.m('SUBTRACT', g.noise(9, 6, 0.65), 0.5), 0.25), clamp=True)
    pv = None
    if paint:                                                  # whatever the paint covers is told apart from what lies on it (see bake)
        pv = g.add('ShaderNodeValue'); pv.outputs[0].default_value = 1.0; col = g.mix(pv.outputs[0], (0, 0, 0), col)
    if peel:                                                   # dict(scan, size, k, scale, color): paint flaked off what is under it, curling at the edges
        pd = ph(peel['scan'], res, 'tex'); pf = {f.split('.')[0]: os.path.join(pd, f) for f in os.listdir(pd)}; ps = peel.get('size', 1.0)
        pm = g.add('ShaderNodeMapping'); g.put(pm.inputs[0], g.coord('src')); pm.inputs['Scale'].default_value = (1 / ps, 1 / ps, 1); pm.inputs['Rotation'].default_value = (0, 0, math.radians(90 if peel['scan'] in ACROSS else 0)); uc = g.img(pf['Diffuse'], pm.outputs[0])
        if peel.get('tint'): uc = g.mix(1.0, uc, lin(peel['tint']), 'MULTIPLY')
        sc_ = peel.get('scale', 5.0); st2 = peel.get('stretch', (1, 1, 1)); n1 = g.noise(sc_ * 0.22, 3, 0.5, stretch=st2); n2 = g.noise(sc_, 8, 0.7, stretch=st2); e_ = g.edge(peel.get('r', 0.006))
        q = g.m('ADD', g.m('ADD', g.m('MULTIPLY', n2, 0.62), g.m('MULTIPLY', n1, 0.38)), g.m('MULTIPLY', e_, peel.get('edge', 0.35))); th = 0.70 - peel.get('k', 0.3) * 0.32
        pf_ = g.ramp(q, th, th + 0.018); rim = g.m('SUBTRACT', g.ramp(q, th - 0.03, th), pf_)
        col = g.mix(pf_, col, uc); R_ = g.lerp(pf_, R_, 0.9)
        b = g.add('ShaderNodeBump'); b.inputs['Strength'].default_value = 0.8; b.inputs['Distance'].default_value = 0.0012; g.put(b.inputs['Height'], g.m('SUBTRACT', g.m('ADD', 1.0, g.m('MULTIPLY', rim, 0.6)), pf_)); g.put(b.inputs['Normal'], nrm); nrm = b.outputs[0]
    if tint: col = g.mix(1.0, col, lin(tint), 'MULTIPLY')
    if mottle: col = g.mix(mottle, col, g.mix(1.0, col, g.mix(g.ramp(g.noise(5, 5), 0.3, 0.7), (0.35, 0.35, 0.35), (1.45, 1.45, 1.45)), 'MULTIPLY'))
    if grit:
        b = g.add('ShaderNodeBump'); b.inputs['Strength'].default_value = grit; b.inputs['Distance'].default_value = 0.002; g.put(b.inputs['Height'], g.noise(420, 3)); g.put(b.inputs['Normal'], nrm); nrm = b.outputs[0]
    if ribs:                                                   # (axis, pitch, strength): moulded flutes
        xy = g.add('ShaderNodeSeparateXYZ'); g.put(xy.inputs[0], g.coord()); w_ = None
        for ax in ribs[0]:
            q = g.m('ABSOLUTE', g.m('SINE', g.m('MULTIPLY', xy.outputs['xyz'.index(ax)], math.pi / ribs[1]))); w_ = q if w_ is None else g.m('MULTIPLY', w_, q)
        b = g.add('ShaderNodeBump'); b.inputs['Strength'].default_value = ribs[2]; b.inputs['Distance'].default_value = ribs[1] * 0.4; g.put(b.inputs['Height'], w_); g.put(b.inputs['Normal'], nrm); nrm = b.outputs[0]
        col = g.mix(g.ramp(w_, 0.0, 0.5, 0.45, 0.0), col, (0.01, 0.005, 0.005))
    br = g.noise(23, 7, 0.68)                                  # what breaks up every edge of wear and dirt
    if dirt:
        k = dirt.get('k', 0.6); a = g.m('SUBTRACT', 1.0, g.ao(dirt.get('dist', 0.06)))
        f = g.ramp(g.m('ADD', a, g.m('MULTIPLY', g.m('SUBTRACT', br, 0.5), 0.55)), 0.12, 0.75); f = g.m('MULTIPLY', f, k)
        haze = g.m('MULTIPLY', g.ramp(g.noise(3.1, 6, 0.62), 0.42, 0.78), k * dirt.get('haze', 0.3)); f = g.m('MAXIMUM', f, haze)
        col = g.mix(f, col, lin(dirt.get('color', '#2a241c'))); R_ = g.lerp(f, R_, dirt.get('rough', 0.92)); M_ = g.lerp(f, M_, 0.0)
    if streak:
        s_ = g.ramp(g.noise(11, 5, 0.6, stretch=(1, 1, 0.045)), 0.5, 0.8); f = g.m('MULTIPLY', s_, streak.get('k', 0.4)); col = g.mix(f, col, lin(streak.get('color', '#2b2219'))); R_ = g.lerp(f, R_, 0.9)
    if rust:
        a = g.m('SUBTRACT', 1.0, g.ao(0.05)); e = g.edge(rust.get('r', 0.01)); n_ = g.noise(rust.get('scale', 7), 8, 0.68)
        f = g.ramp(g.m('ADD', n_, g.m('ADD', g.m('MULTIPLY', a, 0.3), g.m('MULTIPLY', e, 0.7))), 0.86 - rust.get('k', 0.3) * 0.5, 0.95 - rust.get('k', 0.3) * 0.5)
        rc = g.mix(g.noise(31, 6, 0.7), lin('#2c1509'), lin('#7a3f1c')); halo = g.m('MULTIPLY', g.ramp(g.m('ADD', n_, g.m('MULTIPLY', a, 0.3)), 0.6 - rust.get('k', 0.3) * 0.5, 0.95 - rust.get('k', 0.3) * 0.5), 0.35)
        col = g.mix(halo, col, lin('#5b3a22')); col = g.mix(f, col, rc); R_ = g.lerp(f, R_, 0.88); M_ = g.lerp(f, M_, 0.15)
        b = g.add('ShaderNodeBump'); b.inputs['Strength'].default_value = 0.35; b.inputs['Distance'].default_value = 0.004; g.put(b.inputs['Height'], g.m('SUBTRACT', g.m('MULTIPLY', f, g.noise(90, 5)), g.m('MULTIPLY', f, 0.6))); g.put(b.inputs['Normal'], nrm); nrm = b.outputs[0]
    if wear:
        e = g.edge(wear.get('r', 0.004)); k = wear.get('k', 0.6)
        f = g.ramp(g.m('MULTIPLY', e, g.m('ADD', 0.15, g.m('MULTIPLY', br, 1.9))), 0.16 / max(k, 0.05) * 0.45, 0.5 / max(k, 0.05) * 0.45)
        spots = wear.get('spots', 0.0)
        if spots: f = g.m('MAXIMUM', f, g.ramp(g.noise(48, 5, 0.75), 0.74 - spots * 0.18, 0.78 - spots * 0.18))
        col = g.mix(f, col, lin(wear.get('color', '#8a8a88'))); R_ = g.lerp(f, R_, wear.get('rough', 0.4)); M_ = g.lerp(f, M_, wear.get('metal', 0.0))
    if ground:
        z = g.add('ShaderNodeSeparateXYZ'); g.put(z.inputs[0], g.coord()); hgt = ground.get('h', 0.3)
        f = g.ramp(g.m('ADD', g.m('DIVIDE', z.outputs[2], hgt), g.m('MULTIPLY', g.m('SUBTRACT', br, 0.5), 1.4)), 1.0, 0.0); f = g.m('MULTIPLY', f, ground.get('k', 0.6))
        col = g.mix(f, col, lin(ground.get('color', '#4a3d2c'))); R_ = g.lerp(f, R_, 0.95); M_ = g.lerp(f, M_, 0.0)
    g.put(bsdf.inputs['Base Color'], col); g.put(bsdf.inputs['Roughness'], R_); g.put(bsdf.inputs['Metallic'], M_)
    if nrm is not None: g.put(bsdf.inputs['Normal'], nrm)
    LOOKS[name] = {'g': g, 'bsdf': bsdf, 'out': out, 'col': col, 'rough': R_, 'metal': M_, 'paint': pv}
    return mt


def pic_look(name, path, rough=0.6, metal=0.0, dirt=None, wear=None):
    """a picture on the 'src' UVs (0..1), with the usual dirt over it"""
    mt = look(name, color='#ffffff', rough=rough, metal=metal, tint='#ffffff', dirt=dirt, wear=wear); L = LOOKS[name]; g = L['g']
    im = g.img(path, g.coord('src'))
    for l in list(g.nt.links):                                 # put the picture where the flat colour was
        if l.from_node.bl_idname == 'ShaderNodeRGB': s = l.to_socket; g.nt.links.remove(l); g.nt.links.new(im, s)
    return mt


def scan_look(mat):
    """make an imported scan's own material bakeable, for mixing scans with built parts"""
    c, n, a = scan_maps(mat); name = mat.name; nt = mat.node_tree; nt.nodes.clear(); g = G(nt)
    bsdf = g.add('ShaderNodeBsdfPrincipled'); out = g.add('ShaderNodeOutputMaterial'); nt.links.new(bsdf.outputs[0], out.inputs[0])
    v = g.coord('src')
    def val(x): q = g.add('ShaderNodeValue'); q.outputs[0].default_value = x; return q.outputs[0]
    if c: col = g.img(c, v)
    else: q = g.add('ShaderNodeRGB'); q.outputs[0].default_value = (0.25, 0.25, 0.25, 1); col = q.outputs[0]
    arm = g.rgb(g.img(a, v, True)) if a else (None, val(0.5), val(0.0))
    if n: nm = g.add('ShaderNodeNormalMap', uv_map='src'); g.put(nm.inputs[1], g.img(n, v, True)); g.put(bsdf.inputs['Normal'], nm.outputs[0])
    for k, x in (('Base Color', col), ('Roughness', arm[1]), ('Metallic', arm[2])): g.put(bsdf.inputs[k], x)
    LOOKS[name] = {'g': g, 'bsdf': bsdf, 'out': out, 'col': col, 'rough': arm[1], 'metal': arm[2]}
    return mat


def unwrap(o, margin=0.004, angle=60, small=None):
    """a fresh 'bake' UV layer packed into the unit square"""
    me = o.data
    if 'src' not in me.uv_layers and len(me.uv_layers): me.uv_layers[0].name = 'src'
    if 'bake' in me.uv_layers: me.uv_layers.remove(me.uv_layers['bake'])
    l = me.uv_layers.new(name='bake'); me.uv_layers.active = l; l.active_render = True
    only(o); bpy.ops.object.mode_set(mode='EDIT'); bpy.ops.mesh.select_all(action='SELECT')
    bpy.ops.uv.smart_project(angle_limit=math.radians(angle), island_margin=margin, area_weight=0.0, correct_aspect=True, scale_to_bounds=False)
    bpy.ops.uv.select_all(action='SELECT')
    bpy.ops.uv.average_islands_scale()
    if small:                                                  # {look name: scale}: less of the sheet for what is hardly seen
        bpy.ops.object.mode_set(mode='OBJECT'); lay = me.uv_layers['bake'].data; names = [m.name if m else '' for m in me.materials]
        for p in me.polygons:
            f = small.get(names[p.material_index])
            if f:
                for i in p.loop_indices: lay[i].uv = lay[i].uv * f
        bpy.ops.object.mode_set(mode='EDIT'); bpy.ops.mesh.select_all(action='SELECT'); bpy.ops.uv.select_all(action='SELECT')
    bpy.ops.uv.pack_islands(margin=margin, rotate=True)
    bpy.ops.object.mode_set(mode='OBJECT'); return o


def bake(o, name, res=1024, spp=12, ao_dist=0.25, ao_floor=0.35, extra=(), unwrapped=False, margin=0.004, q=None, define=None, small=None):
    """bake every look on `o` into one set of maps assets/tex/obj/<name>_{a,n,r}.webp and give it one material `name`.
    `extra`: other objects that should cast occlusion but are not baked."""
    if not unwrapped: unwrap(o, margin, small=small)
    sc = bpy.context.scene; sc.cycles.samples = spp; sc.cycles.use_denoising = False; sc.render.bake.margin = max(4, res // 128)
    if sc.world is None: sc.world = bpy.data.worlds.new('w')
    for x in bpy.context.scene.objects: x.hide_render = not (x is o or x in extra)
    for i, m in enumerate(o.data.materials):
        if m is None: o.data.materials[i] = next(x for x in o.data.materials if x)
    mats = [m for m in o.data.materials]; tg = {}
    for m in {m.name: m for m in mats}.values():
        L = LOOKS[m.name]; g = L['g']
        if 'tex' not in L:
            L['tex'] = g.add('ShaderNodeTexImage'); L['em'] = g.add('ShaderNodeEmission'); cc = L['cc'] = g.add('ShaderNodeCombineColor')
            a = g.ramp(g.ao(ao_dist, samples=5), 0.0, 1.0, ao_floor, 1.0); g.put(cc.inputs[0], a); g.put(cc.inputs[1], L['rough']); g.put(cc.inputs[2], L['metal'])
            uvn = g.add('ShaderNodeUVMap', uv_map='bake')
        g.nt.nodes.active = L['tex']; L['tex'].select = True
        tg[m.name] = L
    paths = {}; pvs = [L['paint'] for L in tg.values() if L.get('paint')]
    for kind in (('a', 'p') if pvs else ('a',)) + ('r', 'n'):
        for v in pvs: v.outputs[0].default_value = 0.0 if kind == 'a' else 1.0
        im = bpy.data.images.new(f'{name}_{kind}', res, res, alpha=False, float_buffer=False); im.colorspace_settings.name = 'sRGB' if kind in 'ap' else 'Non-Color'
        for L in tg.values():
            L['tex'].image = im; nt = L['g'].nt
            if kind == 'n': nt.links.new(L['bsdf'].outputs[0], L['out'].inputs[0])
            else: L['g'].put(L['em'].inputs[0], L['col'] if kind in 'ap' else L['cc'].outputs[0]); nt.links.new(L['em'].outputs[0], L['out'].inputs[0])
        only(o); sc.cycles.samples = spp if kind != 'n' else 4
        bpy.ops.object.bake(type='NORMAL' if kind == 'n' else 'EMIT', use_clear=True)
        p = os.path.join(WORK, f'{name}_{kind}.png'); im.filepath_raw = p; im.file_format = 'PNG'; im.save(); paths[kind] = p; bpy.data.images.remove(im)
    if pvs:                                                    # colour: what is not paint; alpha: how much paint shows
        a = np.asarray(Image.open(paths['a']).convert('RGB'), np.float32) / 255; b = np.asarray(Image.open(paths['p']).convert('RGB'), np.float32) / 255
        ln = lambda x: np.where(x <= 0.04045, x / 12.92, ((x + 0.055) / 1.055) ** 2.4)
        k = np.clip((ln(b) - ln(a)).mean(2), 0, 1); Image.fromarray((np.dstack([a, k]) * 255 + 0.5).astype(np.uint8), 'RGBA').save(paths['a'])
    ship_maps(name, paths['a'], paths['n'], paths['r'], res, alpha=bool(pvs))
    material(name, **({'paint': True} if pvs else {}), **(define or {}))
    me = o.data; me.materials.clear(); me.materials.append(bpy.data.materials.get(name) or bpy.data.materials.new(name))
    for p in me.polygons: p.material_index = 0
    for l in list(me.uv_layers):
        if l.name != 'bake': me.uv_layers.remove(l)
    return o


# ------------------------------------------------------------------ writing out
IMPORT = '''[remap]

importer="texture"
type="CompressedTexture2D"

[deps]

source_file="res://%s"

[params]

compress/mode=2
compress/high_quality=false
compress/lossy_quality=0.7
compress/hdr_compression=1
compress/normal_map=%d
compress/channel_pack=0
mipmaps/generate=true
mipmaps/limit=-1
roughness/mode=%d
roughness/src_normal=""
process/fix_alpha_border=true
process/premult_alpha=false
process/normal_map_invert_y=false
process/hdr_as_srgb=false
process/hdr_clamp_exposure=false
process/size_limit=0
detect_3d/compress_to=0
'''


def write_import(path, normal=False):
    rel = os.path.relpath(path, GODOT)
    if not os.path.exists(path + '.import'):
        open(path + '.import', 'w').write(IMPORT % (rel, 1 if normal else 0, 1 if normal else 0))


def ship_maps(name, col, nor, orm, res=None, tint=None, alpha=False, q=(88, 92, 86)):
    """copy a set of pictures into the project as <name>_{a,n,r}.webp"""
    for k, f, qq in (('a', col, q[0]), ('n', nor, q[1]), ('r', orm, q[2])):
        if f is None: continue
        im = Image.open(f); im = im.convert('RGBA' if (k == 'a' and alpha) else 'RGB'); ex = {'exact': True, 'alpha_quality': 90} if im.mode == 'RGBA' else {}
        if res and im.width > res: im = im.resize((res, res * im.height // im.width), Image.LANCZOS)
        p = os.path.join(TEX, f'{name}_{k}.webp'); im.save(p + '.part', 'WEBP', quality=qq, method=5, **ex); os.replace(p + '.part', p); write_import(p, k == 'n')


_defs = None
def material(name, **k):
    """a Godot material: maps default to tex/obj/<name>_{a,n,r}.webp. keys: a, n, r, color, rough, metal, uv, alpha
    ('scissor'|'blend'), opacity, two_sided, emission, energy, normal, clearcoat, paint (car paint: the instance colour only
    where the maps' alpha says so)"""
    p = os.path.join(TEX, 'materials.json'); d = json.load(open(p)) if os.path.exists(p) else {}
    if 'maps' not in k and os.path.exists(os.path.join(TEX, f'{name}_a.webp')): k = {'maps': name, **k}
    if k.get('maps') is None: k.pop('maps', None)
    for f in ('color', 'emission'):                             # the game reads lists of numbers, not '#rrggbb'
        if isinstance(k.get(f), str): k[f] = [round(int(k[f].lstrip('#')[i:i + 2], 16) / 255, 3) for i in (0, 2, 4)]
    d[name] = k; open(p + '.part', 'w').write(json.dumps(dict(sorted(d.items())), indent=1)); os.replace(p + '.part', p)


def write_credits():
    p = os.path.join(TEX, '.sources.json'); d = set(json.load(open(p))) if os.path.exists(p) else set()
    json.dump(sorted(d | _credits), open(p, 'w'))


def mark(o, n):
    """remember which part these faces belong to, through joins and bakes"""
    a = o.data.attributes.get('part') or o.data.attributes.new('part', 'INT', 'FACE'); a.data.foreach_set('value', [n] * len(o.data.polygons)); return o


def mesh_data(o, part=None):
    """one primitive per material: game-space arrays (of one marked part)"""
    dg = bpy.context.evaluated_depsgraph_get(); ev = o.evaluated_get(dg); me = ev.to_mesh(); me.calc_loop_triangles()
    nl = len(me.loops); co = np.empty(len(me.vertices) * 3, np.float32); me.vertices.foreach_get('co', co); co = co.reshape(-1, 3)
    m = np.array(o.matrix_world, np.float32); co = co @ m[:3, :3].T + m[:3, 3]
    vi = np.empty(nl, np.int32); me.loops.foreach_get('vertex_index', vi)
    no = np.empty(nl * 3, np.float32); me.corner_normals.foreach_get('vector', no); no = no.reshape(-1, 3) @ np.linalg.inv(m[:3, :3]); no /= np.maximum(np.linalg.norm(no, axis=1, keepdims=True), 1e-9)
    uv = np.zeros((nl, 2), np.float32)
    if len(me.uv_layers):
        a = np.empty(nl * 2, np.float32); (me.uv_layers.active or me.uv_layers[0]).data.foreach_get('uv', a); uv = a.reshape(-1, 2).copy(); uv[:, 1] = 1 - uv[:, 1]
    col = None
    if 'Col' in me.color_attributes:
        ca = me.color_attributes['Col']; a = np.empty(len(ca.data) * 4, np.float32); ca.data.foreach_get('color', a); a = a.reshape(-1, 4); col = a if ca.domain == 'CORNER' else a[vi]
    nt = len(me.loop_triangles); tl = np.empty(nt * 3, np.int32); me.loop_triangles.foreach_get('loops', tl); tm = np.empty(nt, np.int32); me.loop_triangles.foreach_get('material_index', tm); tl = tl.reshape(-1, 3)
    if part is not None:
        pi = np.empty(nt, np.int32); me.loop_triangles.foreach_get('polygon_index', pi); pa = np.empty(len(me.polygons), np.int32); me.attributes['part'].data.foreach_get('value', pa); ok = pa[pi] == part; tl = tl[ok]; tm = tm[ok]; nt = len(tl)
    co = co[vi]; names = [x.name if x else 'none' for x in me.materials] or ['none']; ev.to_mesh_clear(); out = []
    conv = lambda a: np.stack([a[:, 0], a[:, 2], -a[:, 1]], 1)
    for k, nm in enumerate(names):
        t = tl[tm == k].reshape(-1)
        if len(t) == 0: continue
        cols = [conv(co[t]), conv(no[t]), uv[t]] + ([col[t]] if col is not None else [])
        key = np.round(np.concatenate([cols[0] * 2e4, cols[1] * 500, cols[2] * 2e4] + ([cols[3] * 255] if col is not None else []), 1)).astype(np.int64)
        _, first, inv = np.unique(key, axis=0, return_index=True, return_inverse=True); inv = inv.reshape(-1)
        order = np.argsort(first); rank = np.empty_like(order); rank[order] = np.arange(len(order)); first = first[order]; inv = rank[inv]
        tri = inv.reshape(-1, 3); tri = tri[(tri[:, 0] != tri[:, 1]) & (tri[:, 1] != tri[:, 2]) & (tri[:, 0] != tri[:, 2])]
        out.append({'mat': nm, 'pos': cols[0][first], 'nor': cols[1][first], 'uv': cols[2][first], 'col': cols[3][first] if col is not None else None, 'idx': tri.reshape(-1)})
    return out


def write_glb(path, nodes):
    """nodes: [(name, prims or None, [x, y, z] or None, children-list or None)] in game space, under one unnamed root"""
    j = {'asset': {'version': '2.0', 'generator': 'rekindle objects'}, 'scene': 0, 'scenes': [{'nodes': [0]}], 'nodes': [{'name': 'root', 'children': []}], 'meshes': [], 'materials': [], 'accessors': [], 'bufferViews': []}
    buf = bytearray(); mats = {}
    def acc(a, comp, typ, target, mm=False):
        while len(buf) % 4: buf.append(0)
        j['bufferViews'].append({'buffer': 0, 'byteOffset': len(buf), 'byteLength': a.nbytes, 'target': target}); buf.extend(a.tobytes())
        d = {'bufferView': len(j['bufferViews']) - 1, 'componentType': comp, 'count': len(a), 'type': typ}
        if mm: d['min'] = a.min(0).tolist(); d['max'] = a.max(0).tolist()
        j['accessors'].append(d); return len(j['accessors']) - 1
    def add(name, prims, at, kids, parent):
        n = {}
        if name: n['name'] = name
        if at is not None: n['translation'] = [float(x) for x in at]
        if prims:
            ps = []
            for p in prims:
                if p['mat'] not in mats: mats[p['mat']] = len(j['materials']); j['materials'].append({'name': p['mat'], 'pbrMetallicRoughness': {}})
                at_ = {'POSITION': acc(p['pos'].astype(np.float32), 5126, 'VEC3', 34962, True), 'NORMAL': acc(p['nor'].astype(np.float32), 5126, 'VEC3', 34962), 'TEXCOORD_0': acc(p['uv'].astype(np.float32), 5126, 'VEC2', 34962)}
                if p.get('col') is not None: at_['COLOR_0'] = acc(p['col'].astype(np.float32), 5126, 'VEC4', 34962)
                big = len(p['pos']) > 65535
                ps.append({'attributes': at_, 'indices': acc(p['idx'].astype(np.uint32 if big else np.uint16), 5125 if big else 5123, 'SCALAR', 34963), 'material': mats[p['mat']]})
            j['meshes'].append({'primitives': ps, **({'name': name} if name else {})}); n['mesh'] = len(j['meshes']) - 1
        j['nodes'].append(n); me = len(j['nodes']) - 1; j['nodes'][parent].setdefault('children', []).append(me)
        for c in kids or []: add(*(list(c) + [None] * (4 - len(c))), me)
    for n in nodes: add(*(list(n) + [None] * (4 - len(n))), 0)
    if not j['nodes'][0]['children']: del j['nodes'][0]['children']
    while len(buf) % 4: buf.append(0)
    j['buffers'] = [{'byteLength': len(buf)}]
    js = json.dumps(j, separators=(',', ':')).encode(); js += b' ' * (-len(js) % 4)
    with open(path + '.part', 'wb') as f:
        f.write(struct.pack('<III', 0x46546C67, 2, 12 + 8 + len(js) + 8 + len(buf))); f.write(struct.pack('<II', len(js), 0x4E4F534A)); f.write(js); f.write(struct.pack('<II', len(buf), 0x004E4942)); f.write(buf)
    os.replace(path + '.part', path)                           # in one step: an editor or import running meanwhile never sees half a file


def report(name, nodes):
    lo = np.min([p['pos'].min(0) for n in nodes if n[1] for p in n[1]], 0); hi = np.max([p['pos'].max(0) for n in nodes if n[1] for p in n[1]], 0)
    print(f"SHIPPED {name}: {sum(len(p['idx']) // 3 for n in nodes if n[1] for p in n[1])} tris, {[round(float(x), 3) for x in lo]} .. {[round(float(x), 3) for x in hi]}", flush=True)


# ------------------------------------------------------------------ more shapes
def loft(sections, look=None, n=28, power=2.6, caps=True, axis='y', angle=45, uvscale=1.0):
    """skin over cross-sections across Y: each (y, z centre, width, height[, x centre, power, lean]); lean tips the section about X (degrees)"""
    bm = bmesh.new(); uvl = bm.loops.layers.uv.new('src'); rings = []; s = [0.0]; per = []
    prev = None
    for q in sections:
        y, z, w, h = q[:4]; xc = q[4] if len(q) > 4 else 0.0; pw = (q[5] if len(q) > 5 and q[5] else power); ln = math.radians(q[6]) if len(q) > 6 else 0.0; ring = []
        for k in range(n):
            a = math.tau * k / n; c, d = math.cos(a), math.sin(a)
            px = math.copysign(abs(c) ** (2 / pw), c) * w / 2; pz = math.copysign(abs(d) ** (2 / pw), d) * h / 2
            ring.append(bm.verts.new((xc + px, y - pz * math.sin(ln), z + pz * math.cos(ln))))
        c = Vector((xc, y, z))
        if prev is not None: s.append(s[-1] + (c - prev).length)
        prev = c; rings.append(ring); per.append(math.pi * (w + h) / 2)
    ox, oy = _rnd.random() * 3, _rnd.random() * 3; pm = sum(per) / len(per)
    for i in range(len(rings) - 1):
        a, c = rings[i], rings[i + 1]
        for k in range(n):
            f = bm.faces.new((a[k], a[(k + 1) % n], c[(k + 1) % n], c[k])); f.smooth = True
            for l, t in zip(f.loops, ((k, i), (k + 1, i), (k + 1, i + 1), (k, i + 1))): l[uvl].uv = ((t[0] / n * pm + ox) * uvscale, (s[t[1]] + oy) * uvscale)
    if caps:
        for ring in (rings[0], rings[-1]):
            f = bm.faces.new(ring)
            for l in f.loops: l[uvl].uv = (l.vert.co.x + ox, l.vert.co.z + oy)
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    o = new_obj('loft', bm, look)
    if axis == 'z': apply(o, R(90, 0, 0) @ S(1, 1, 1))
    return smooth(o, angle)


def smooth_sections(S_, n=5):
    """fill in between loft sections (all of one length) with a Catmull-Rom curve"""
    return [tuple(p) for p in curve(S_, n)]


def blade(st, look=None, grind=0.45, edge=0.0003):
    """a knife or axe blade standing on Z. stations (z, y spine, y edge, thickness): flat to `grind` of the width, then hollowed to the edge"""
    bm = bmesh.new(); rows = []
    for z, ys, ye, t in st:
        g = ys + (ye - ys) * grind; g2 = ys + (ye - ys) * 0.93
        rows.append([(t / 2, ys), (t / 2, g), (t * 0.13 + edge, g2), (edge, ye), (-edge, ye), (-t * 0.13 - edge, g2), (-t / 2, g), (-t / 2, ys)])
    V_ = [[bm.verts.new((x, y, z)) for x, y in r] for r, (z, _, _, _) in zip(rows, st)]
    for i in range(len(V_) - 1):
        for k in range(8): bm.faces.new((V_[i][k], V_[i][(k + 1) % 8], V_[i + 1][(k + 1) % 8], V_[i + 1][k]))
    bm.faces.new(V_[0]); bm.faces.new(V_[-1]); bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    bmesh.ops.remove_doubles(bm, verts=bm.verts, dist=1e-5)
    o = new_obj('blade', bm, look); box_uv(o, 2); return smooth(o, 12)


def wrap(r, z0, z1, look=None, pitch=0.02, thick=0.0016, n=28, rough=0.0006, flat=1.0, seed=0):
    """tape or cloth wound round a handle: r is a number or a function of z giving (rx, ry, cx, cy)"""
    bm = bmesh.new(); uvl = bm.loops.layers.uv.new('src'); m = max(4, int((z1 - z0) / pitch * 6)); rows = []
    for i in range(m + 1):
        z = z0 + (z1 - z0) * i / m; rx, ry, cx, cy = r(z) if callable(r) else (r, r, 0, 0); row = []
        for k in range(n):
            a = math.tau * k / n; ph_ = ((z - z0) / pitch - k / n) % 1.0
            h = thick * (0.35 + 0.65 * min(1.0, ph_ / 0.12) * (1 - 0.25 * ph_)) + rough * noise.noise(Vector((math.cos(a) * 3, math.sin(a) * 3, z * 90 + seed)))
            row.append(bm.verts.new((cx + (rx + h) * math.cos(a), cy + (ry + h) * math.sin(a), z)))
        rows.append(row)
    for i in range(m):
        for k in range(n):
            f = bm.faces.new((rows[i][k], rows[i][(k + 1) % n], rows[i + 1][(k + 1) % n], rows[i + 1][k])); f.smooth = True
            for l, t in zip(f.loops, ((k, i), (k + 1, i), (k + 1, i + 1), (k, i + 1))): l[uvl].uv = (t[0] / n * 0.1, t[1] / m * (z1 - z0) + t[0] / n * pitch)
    for row in (rows[0], rows[-1]):
        f = bm.faces.new(row)
        for l in f.loops: l[uvl].uv = (l.vert.co.x, l.vert.co.y)
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    return smooth(new_obj('wrap', bm, look), 50)


def preview(objs, path, views=('quarter', 'side', 'front', 'rear'), res=(960, 540), spp=20, dist=1.0, sheet=2, sun=3.0):
    """quick pictures of what is being built, before any baking"""
    sc = bpy.context.scene; lo, hi = bounds(*objs); c = (lo + hi) / 2; rad = (hi - lo).length / 2
    for x in sc.objects: x.hide_render = x not in objs
    w = bpy.data.worlds.new('pw'); sc.world = w; w.use_nodes = True; nt = w.node_tree; bg = nt.nodes.get('Background') or nt.nodes.new('ShaderNodeBackground'); bg.inputs[0].default_value = (0.55, 0.65, 0.8, 1); bg.inputs[1].default_value = 0.8
    fl = link(bpy.data.objects.new('floor', bpy.data.meshes.new('floor'))); fl.data.from_pydata([(-30, -30, lo.z), (30, -30, lo.z), (30, 30, lo.z), (-30, 30, lo.z)], [], [(0, 1, 2, 3)])
    fm = bpy.data.materials.new('fm'); fm.diffuse_color = (0.2, 0.2, 0.2, 1); fm.use_nodes = True; b = fm.node_tree.nodes.get('Principled BSDF'); b.inputs['Base Color'].default_value = (0.12, 0.115, 0.11, 1); b.inputs['Roughness'].default_value = 0.8; fl.data.materials.append(fm)
    ld = bpy.data.lights.new('sun', 'SUN'); ld.energy = sun; ld.angle = 0.05; lo_ = link(bpy.data.objects.new('sun', ld)); lo_.rotation_euler = (math.radians(48), 0, math.radians(35))
    cam = link(bpy.data.objects.new('cam', bpy.data.cameras.new('cam'))); cam.data.lens = 45; sc.camera = cam; sc.render.resolution_x, sc.render.resolution_y = res; sc.cycles.samples = spp; sc.cycles.use_denoising = True; sc.view_settings.view_transform = 'AgX'
    V_ = {'quarter': (-0.75, -1, 0.42), 'side': (1, 0, 0.12), 'front': (0, -1, 0.15), 'rear': (0.15, 1, 0.25), 'rq': (0.8, 1, 0.5), 'left': (-1, 0, 0.12), 'top': (0.01, 0.0, 1), 'q2': (0.8, -1, 0.35), 'low': (-0.6, -1, 0.05)}; shots = []
    for v in views:
        vw = V_[v] if isinstance(v, str) else v[:3]; d = Vector(vw).normalized(); k = dist if isinstance(v, str) else v[3]; tgt = c if isinstance(v, str) or len(v) < 7 else Vector(v[4:7])
        cam.location = tgt + d * rad * 2.55 * k; cam.rotation_euler = (tgt - cam.location).to_track_quat('-Z', 'Y').to_euler(); p = f'{path}_{len(shots)}.png'; sc.render.filepath = p; bpy.ops.render.render(write_still=True); shots.append(Image.open(p).convert('RGB'))
    n = sheet; W, H = res; im = Image.new('RGB', (W * n, H * ((len(shots) + n - 1) // n)))
    for i, s in enumerate(shots): im.paste(s, (W * (i % n), H * (i // n)))
    im.save(path + '.png'); [os.remove(f'{path}_{i}.png') for i in range(len(shots))]
    for o in (fl, lo_, cam): bpy.data.objects.remove(o)


def tile(objs, name, size, res=2048, spp=4, lap=0.12, ao_dist=0.12, ao_floor=0.25, q=(86, 90, 84), define=None):
    """bake a flat stretch of modelled surface (seen from -y, x across, z up, starting at the origin) into a set of maps that
    tiles every `size` metres. The shapes have to repeat by themselves; noise is blended over the seam."""
    W, H = size if isinstance(size, tuple) else (size, size); src = join(objs); sc = bpy.context.scene; sc.render.bake.use_selected_to_active = False
    if sc.world is None: sc.world = bpy.data.worlds.new('w')
    ex = 1 + lap; me = bpy.data.meshes.new('tp'); me.from_pydata([(0, -0.5, 0), (W * ex, -0.5, 0), (W * ex, -0.5, H * ex), (0, -0.5, H * ex)], [], [(0, 1, 2, 3)]); uv = me.uv_layers.new(name='bake')
    for i, t in enumerate(((0, 0), (1, 0), (1, 1), (0, 1))): uv.data[i].uv = t
    pl = link(bpy.data.objects.new('tp', me)); pm = bpy.data.materials.new('tp'); pm.use_nodes = True; me.materials.append(pm); tn = pm.node_tree.nodes.new('ShaderNodeTexImage'); pm.node_tree.nodes.active = tn
    for x in sc.objects: x.hide_render = x not in (pl, src)
    tg = {m.name: LOOKS[m.name] for m in src.data.materials}; n_ = int(res * ex); pvs = [L['paint'] for L in tg.values() if L.get('paint')]; out = {}
    for L in tg.values():
        g = L['g']; L['em'] = g.add('ShaderNodeEmission'); cc = L['cc'] = g.add('ShaderNodeCombineColor'); g.put(cc.inputs[0], g.ramp(g.ao(ao_dist, samples=6), 0.0, 1.0, ao_floor, 1.0)); g.put(cc.inputs[1], L['rough']); g.put(cc.inputs[2], L['metal'])
    b = sc.render.bake; b.use_selected_to_active = True; b.cage_extrusion = 0.0; b.max_ray_distance = 0.0; b.margin = 0; sc.cycles.use_denoising = False
    def cross(x, n, ax):                                        # x: float picture, blended over its last `lap` with its first
        x = np.moveaxis(x, ax, 0); k = len(x) - n; w = np.linspace(0, 1, k); w = (w * w * (3 - 2 * w)).reshape(-1, *([1] * (x.ndim - 1))); y = x[:n].copy(); y[:k] = x[:k] * w + x[n:n + k] * (1 - w); return np.moveaxis(y, 0, ax)
    for kind in (('a', 'p') if pvs else ('a',)) + ('r', 'n'):
        for v in pvs: v.outputs[0].default_value = 0.0 if kind == 'a' else 1.0
        im = bpy.data.images.new('t', n_, n_, alpha=False, float_buffer=True); im.colorspace_settings.name = 'Non-Color'; tn.image = im
        for L in tg.values():
            nt = L['g'].nt
            if kind == 'n': nt.links.new(L['bsdf'].outputs[0], L['out'].inputs[0])
            else: L['g'].put(L['em'].inputs[0], L['col'] if kind in 'ap' else L['cc'].outputs[0]); nt.links.new(L['em'].outputs[0], L['out'].inputs[0])
        only(pl); src.select_set(True); sc.cycles.samples = spp if kind != 'n' else 4
        bpy.ops.object.bake(type='NORMAL' if kind == 'n' else 'EMIT', use_clear=True, use_selected_to_active=True, cage_extrusion=0.0)
        a = np.empty(n_ * n_ * 4, np.float32); im.pixels.foreach_get(a); a = a.reshape(n_, n_, 4)[::-1, :, :3]; out[kind] = cross(cross(a[::-1], res, 0), res, 1)[::-1]; bpy.data.images.remove(im)
    sr = lambda x: np.where(x <= 0.0031308, x * 12.92, 1.055 * np.clip(x, 1e-6, 1) ** (1 / 2.4) - 0.055); sv = lambda x, k: (Image.fromarray((np.clip(x, 0, 1) * 255 + 0.5).astype(np.uint8)).save(os.path.join(WORK, f'{name}_{k}.png')), os.path.join(WORK, f'{name}_{k}.png'))[1]
    N = out['n'] * 2 - 1; N /= np.maximum(np.linalg.norm(N, axis=2, keepdims=True), 1e-6)
    A = np.dstack([sr(out['a']), np.clip((out['p'] - out['a']).mean(2), 0, 1)]) if pvs else sr(out['a'])
    ship_maps(name, sv(A, 'a'), sv(N * 0.5 + 0.5, 'n'), sv(out['r'], 'r'), alpha=bool(pvs)); u = [round(1 / W, 5), round(1 / H, 5)]
    if define is not None: material(name, uv=u, **({'paint': True} if pvs else {}), **define)
    return u
