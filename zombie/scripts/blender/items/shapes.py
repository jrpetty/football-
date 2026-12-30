"""Grown and crumpled shapes used by several item scripts."""
from ilib import *

N3 = lambda x, y=0.0, z=0.0: noise.noise(Vector((x, y, z)))
def fbm(p, o=4, k=0.5): return noise.fractal(Vector(p), 1.0, 2.0, o) if k == 0.5 else noise.hetero_terrain(Vector(p), 1.0, 2.0, o, 0.5)


def ball(fn, look, nu=64, nv=40, z0=-1.0, z1=1.0):
    """a sphere whose point is fn(angle, t) -> (r, z), t from 0 (bottom) to 1 (top); smooth, seamless"""
    bm = bmesh.new(); uvl = bm.loops.layers.uv.new('src'); rows = []
    for j in range(nv + 1):
        t = j / nv
        if j in (0, nv): r, z = fn(0.0, t)[:2]; rows.append([bm.verts.new((0, 0, z))]); continue
        row = []
        for i in range(nu): a = math.tau * i / nu; q = fn(a, t); r, z = q[:2]; dx, dy = (q[2], q[3]) if len(q) > 2 else (0, 0); row.append(bm.verts.new((math.cos(a) * r + dx, math.sin(a) * r + dy, z)))
        rows.append(row)
    for j in range(nv):
        A, B = rows[j], rows[j + 1]
        for i in range(nu):
            k = (i + 1) % nu; v = [A[i % len(A)], A[k % len(A)], B[k % len(B)], B[i % len(B)]]; uv = [(i, j), (i + 1, j), (i + 1, j + 1), (i, j + 1)]; q = [(p, t) for n_, (p, t) in enumerate(zip(v, uv)) if not (len(A) == 1 and n_ == 1) and not (len(B) == 1 and n_ == 3)]
            f = bm.faces.new([p for p, t in q]); f.smooth = True
            for l, (p, t) in zip(f.loops, q): l[uvl].uv = (t[0] / nu, t[1] / nv)
    return new_obj('ball', bm, look)


def deform(o, fn):
    """move every vertex: fn(Vector) -> Vector"""
    for v in o.data.vertices: v.co = fn(v.co.copy())
    o.data.update(); return o


def puffed(o, amp, scale, seed=0.0, octaves=4):
    """push out and in along the normals by noise"""
    nn = [v.normal.copy() for v in o.data.vertices]
    for v, n in zip(o.data.vertices, nn): v.co += n * amp * noise.fractal(v.co * scale + Vector((seed, seed * 1.3, -seed)), 1.0, 2.0, octaves)
    o.data.update(); return o


def ico(r, sub=4, look=None, scale=(1, 1, 1)):
    bm = bmesh.new(); bmesh.ops.create_icosphere(bm, subdivisions=sub, radius=r); uvl = bm.loops.layers.uv.new('src')
    for f in bm.faces:
        f.smooth = True
        for l in f.loops: c = l.vert.co / r; l[uvl].uv = (math.atan2(c.y, c.x) / math.tau + 0.5, c.z * 0.5 + 0.5)
    for v in bm.verts: v.co = Vector((v.co.x * scale[0], v.co.y * scale[1], v.co.z * scale[2]))
    return new_obj('ico', bm, look)


def leafy(outline, look, bend=0.0, cup=0.0, nu=6, nv=10, wave=0.0, seed=0, twist=0.0, vein=0.0):
    """a leaf lying along +y from the origin: outline(t) -> half width at t 0..1 with length outline.L; curls down by `bend` (radians over its length)"""
    L_ = outline(None); r = random.Random(seed); ph_ = r.random() * 9
    def f(u, v):
        w = outline(v); x = (u * 2 - 1) * w; a = bend * v; y = L_ * v if abs(bend) < 1e-3 else L_ / bend * math.sin(a); z = 0 if abs(bend) < 1e-3 else -L_ / bend * (1 - math.cos(a)); lift = cup * abs(u * 2 - 1) ** 1.6 * w + wave * abs(u * 2 - 1) ** 2 * w * math.sin(v * 17 + ph_ + (3 if u > .5 else 0)) - vein * w * math.exp(-((u - 0.5) / 0.07) ** 2); x2 = x * math.cos(twist * v) - lift * math.sin(twist * v); l2 = x * math.sin(twist * v) + lift * math.cos(twist * v)
        return (x2, y + l2 * math.sin(a), z + l2 * math.cos(a))
    o = sheet(f, nu, nv, look, (1, 1)); uv = o.data.uv_layers['src'].data; u0, v0 = min(q.uv.x for q in uv), min(q.uv.y for q in uv)
    for q in uv: q.uv = (q.uv.x - u0, q.uv.y - v0)
    return o


def scatter(fn, n, seed=1): r = random.Random(seed); return [x for i in range(n) for x in flat([fn(i, r)])]


def settle(objs, look=None, frames=60, floor=0.0, box_=None, cone=None, gravity=9.81, margin=0.0004, extra=()):
    """let loose things fall and come to rest (rigid bodies); box_=(w, d, h): inside walls. Returns the objects where they lie"""
    sc = bpy.context.scene; bpy.ops.rigidbody.world_add(); sc.rigidbody_world.point_cache.frame_end = frames; sc.rigidbody_world.substeps_per_frame = 20; sc.rigidbody_world.solver_iterations = 20
    fl = bx((3, 3, 0.1), (0, 0, floor - 0.05), 'dark', b=0); walls = [fl] + list(extra)
    if box_: w, d, h = box_; walls += [bx((0.02, d + 0.1, h * 6), (s * (w / 2 + 0.01), 0, h * 3), 'dark', b=0) for s in (1, -1)] + [bx((w + 0.1, 0.02, h * 6), (0, s * (d / 2 + 0.01), h * 3), 'dark', b=0) for s in (1, -1)]
    if cone: r, h = cone; t = lathe([(r, 0), (r, h), (r + 0.01, h), (r + 0.01, 0)], look=L('dark'), n=32); walls.append(t)
    for o in walls: only(o); bpy.ops.rigidbody.object_add(type='PASSIVE'); o.rigid_body.collision_shape = 'MESH' if o is not fl else 'BOX'; o.rigid_body.friction = 0.7; o.rigid_body.collision_margin = margin
    for o in objs:
        c = (bounds(o)[0] + bounds(o)[1]) / 2; o.data.transform(T(*-c)); o.location = c; only(o); bpy.ops.rigidbody.object_add(type='ACTIVE'); b = o.rigid_body; b.collision_shape = 'CONVEX_HULL'; b.mass = 0.05; b.friction = 0.7; b.restitution = 0.05; b.linear_damping = 0.15; b.angular_damping = 0.3; b.use_margin = True; b.collision_margin = margin
    for f in range(1, frames + 1): sc.frame_set(f)
    dg = bpy.context.evaluated_depsgraph_get(); M = [o.evaluated_get(dg).matrix_world.copy() for o in objs]
    for o in objs + walls: only(o); bpy.ops.rigidbody.object_remove()
    for o, m in zip(objs, M): o.matrix_world = m; apply(o)
    keep = set(extra); [bpy.data.objects.remove(o) for o in walls if o not in keep]; bpy.ops.rigidbody.world_remove(); sc.frame_set(1); return objs


def corners(o): return np.array([list(v.co) for v in o.data.vertices][:: max(1, len(o.data.vertices) // 40)])
def follow(a, o):
    """the turn and shift that took the points `a` of an object to where they are now"""
    b = corners(o); ca, cb = a.mean(0), b.mean(0); U, _, Vt = np.linalg.svd((a - ca).T @ (b - cb)); D = np.diag([1, 1, np.sign(np.linalg.det(Vt.T @ U.T))]); Q = Vt.T @ D @ U.T; M = Matrix(Q.tolist()).to_4x4(); M.translation = Vector(cb - Q @ ca); return M


def prune(o, rays=40, eps=8e-4, seed=1, reach=0.4, two=False): return prune_set([o], rays, eps, seed, reach, two)[0]


def prune_set(objs, rays=40, eps=8e-4, seed=1, reach=0.4, two=False):
    """drop triangles that no eye outside can see (hidden layers of heaps and folds); each is tried at its middle and near its corners"""
    from mathutils.bvhtree import BVHTree
    r = random.Random(seed); dirs = []; V, F, B = [], [], []
    while len(dirs) < rays:
        d = Vector((r.gauss(0, 1), r.gauss(0, 1), r.gauss(0, 1))).normalized()
        if d.z > -0.35: dirs.append(d)
    for o in objs:
        realize(o); bm = bmesh.new(); bm.from_mesh(o.data); bmesh.ops.triangulate(bm, faces=[f for f in bm.faces if len(f.verts) > 3]); bm.faces.ensure_lookup_table(); bm.normal_update(); k = len(V); bm.verts.index_update(); V += [v.co.copy() for v in bm.verts]; F += [[k + v.index for v in f.verts] for f in bm.faces]; B.append(bm)
    t = BVHTree.FromPolygons(V, F)
    for o, bm in zip(objs, B):
        dead = []
        for f in bm.faces:
            n = f.normal; seen = False; c = f.calc_center_median()
            for q in [c] + [c.lerp(v.co, 0.8) for v in f.verts]:
                for d in dirs:
                    k = d.dot(n)
                    if k <= 0.02 and not (two and k < -0.02): continue
                    if t.ray_cast(q + n * (eps if k > 0 else -eps) + d * eps, d, reach)[0] is None: seen = True; break
                if seen: break
            if not seen: dead.append(f)
        bmesh.ops.delete(bm, geom=dead, context='FACES'); bm.to_mesh(o.data); bm.free()
    return objs
