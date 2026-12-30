"""Workshop for the machines: shapes with bevels, metre UVs and a surface name, gathered into parts and moving pieces,
then shaded per vertex (shade, edge, grime, heat) and written as .glb. Coordinates are the game's own: x right, y up,
z towards the front, metres. Run with Blender's python (bpy for bmesh and the ray tree)."""
import json, math, os, struct, random
import bpy, bmesh
import numpy as np
from mathutils import Vector as V, Matrix, Quaternion
from mathutils.bvhtree import BVHTree

LAYERS = {n: i for i, n in enumerate('steel rust paint zinc timber brick concrete rubber brass cast rock panel rope earth melt lamp'.split())}
PALS = {n: i for i, n in enumerate('none green red ochre blue cream grey primer black pale brown olive white amber sky dun'.split())}
rnd = random.Random(1)
TAU = math.tau

def surf(s):
    """'paint:green' -> layer * 16 + palette"""
    a, _, b = s.partition(':'); return LAYERS[a] * 16 + PALS[b or 'none']

def frame(d, up=(0, 1, 0)):
    """matrix whose y axis runs along d"""
    y = V(d).normalized(); u = V(up)
    if abs(y.dot(u)) > 0.97: u = V((0, 0, 1)) if abs(y.z) < 0.9 else V((1, 0, 0))
    x = y.cross(u).normalized(); z = x.cross(y).normalized()
    return Matrix((x, y, z)).transposed()

class Model:
    def __init__(s, name):
        s.name = name; s.bags = {'body': []}; s.pivot = {'body': V((0, 0, 0))}; s.parent = {}; s.bag = 'body'; s.pt = 0; s.names = ['base']
        s.heat = 0.0; s.dirt = 0.0; s.edge = 1.0; s.wear = 1.0
        rnd.seed(sum(map(ord, name)))
    # -- where things go
    def part(s, name=''):
        """what follows flies in as one piece when the machine is put up"""
        s.bag = 'body'; s.pt += 1; s.names.append(name); return s
    def move(s, name, pivot, parent=None):
        """what follows turns or slides about `pivot` (given in machine space)"""
        s.bag = 'mv_' + name; s.bags.setdefault(s.bag, []); s.pivot[s.bag] = V(pivot); s.parent[s.bag] = 'mv_' + parent if parent else None; return s
    def fixed(s): s.bag = 'body'; return s
    # -- taking a bmesh in
    def add(s, bm, mat, M=None, grain='y', uv='box', uvscale=1.0, inset=0.022, smooth=38, long=0.75, heat=None, off=None, edge=1.0):
        """M places the shape; UVs are projected in the shape's own axes, `grain` being the way v runs"""
        bm.normal_update()
        if inset:
            fs = [f for f in bm.faces if len(f.verts) == 4 and min(f.edges[0].calc_length(), f.edges[1].calc_length()) > inset * 3.4]
            if fs: bmesh.ops.inset_individual(bm, faces=fs, thickness=inset, use_even_offset=True)
        for k in range(3):
            le = [e for e in bm.edges if e.calc_length() > long * 1.5]
            if not le: break
            bmesh.ops.subdivide_edges(bm, edges=le, cuts=1, use_grid_fill=True)
        bm.normal_update()
        L = bm.loops.layers.uv.active
        if uv == 'box' or L is None:
            L = L or bm.loops.layers.uv.new('UVMap')
            ox, oy = off if off is not None else (rnd.random() * 7, rnd.random() * 7)
            for f in bm.faces:
                n = f.normal; a = max(range(3), key=lambda i: abs(n[i]))
                g = {'x': 0, 'y': 1, 'z': 2}[grain]
                if a == g: u, v = [i for i in range(3) if i != a]
                else: v = g; u = 3 - a - g
                for l in f.loops: l[L].uv = ((l.vert.co[u] * uvscale + ox), (l.vert.co[v] * uvscale + oy))
        bmesh.ops.triangulate(bm, faces=[f for f in bm.faces if len(f.verts) > 4])
        M4 = (M if M is not None else Matrix.Identity(4))
        if len(M4) == 3: M4 = M4.to_4x4()
        flip = M4.to_3x3().determinant() < 0
        vs = np.array([M4 @ v.co for v in bm.verts], np.float64).reshape(-1, 3); bm.verts.index_update()
        faces = []; uvs = []
        for f in bm.faces:
            ls = list(f.loops)
            if flip: ls.reverse()
            tris = [(0, 1, 2)] if len(ls) == 3 else [(0, 1, 2), (0, 2, 3)]
            for t in tris:
                faces.append([ls[i].vert.index for i in t]); uvs.append([tuple(ls[i][L].uv) for i in t])
        bm.free()
        if not faces: return
        s.bags[s.bag].append(dict(v=vs, f=np.array(faces), uv=np.array(uvs), id=surf(mat), pt=s.pt, smooth=smooth, heat=s.heat if heat is None else heat, dirt=s.dirt, edge=s.edge * s.wear * edge, who=s.names[-1] if s.bag == 'body' else s.bag))
    # -- shapes
    def box(s, size, at, mat, rot=(0, 0, 0), b=0.008, grain=None, seg=1, M=None, taper=None, **k):
        bm = bmesh.new(); bmesh.ops.create_cube(bm, size=1.0)
        for v in bm.verts:
            v.co = V((v.co.x * size[0], v.co.y * size[1], v.co.z * size[2]))
            if taper and v.co.y > 0: v.co.x *= taper[0]; v.co.z *= taper[1]
        b = min(b, min(size) * 0.3)
        if b > 0.0008: bmesh.ops.bevel(bm, geom=bm.edges[:] , offset=b, segments=seg, affect='EDGES', profile=0.5)
        g = grain or 'xyz'[max(range(3), key=lambda i: size[i])]
        k.setdefault('inset', 0.02 if min(sorted(size)[1:]) > 0.09 else 0)
        R = rot_m(rot); s.add(bm, mat, (M or Matrix.Identity(4)) @ Matrix.Translation(at) @ R.to_4x4(), grain=g, **k)
    def prism(s, outline, depth, at, mat, rot=(0, 0, 0), b=0.006, holes=(), M=None, grain='y', **k):
        """an outline in x, y pushed along z (middle at z = 0)"""
        bm = bmesh.new(); vs = [bm.verts.new((p[0], p[1], -depth / 2)) for p in outline]; f = bm.faces.new(vs)
        r = bmesh.ops.extrude_face_region(bm, geom=[f]); bmesh.ops.translate(bm, verts=[v for v in r['geom'] if isinstance(v, bmesh.types.BMVert)], vec=(0, 0, depth))
        bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
        if b > 0.0008: bmesh.ops.bevel(bm, geom=[e for e in bm.edges if e.calc_face_angle(0) > 0.5], offset=min(b, depth * 0.3), segments=1, affect='EDGES')
        k.setdefault('inset', 0)
        s.add(bm, mat, (M or Matrix.Identity(4)) @ Matrix.Translation(at) @ rot_m(rot).to_4x4(), grain=grain, **k)
    def lathe(s, prof, at, mat, axis='y', n=28, cap=True, M=None, a0=0.0, a1=TAU, **k):
        """prof: (radius, height) from bottom to top, turned round the axis"""
        bm = bmesh.new(); L = bm.loops.layers.uv.new('UVMap'); full = abs(a1 - a0 - TAU) < 1e-6; m = n if full else n + 1
        rows = [[bm.verts.new((r * math.sin(a0 + (a1 - a0) * i / n), y, r * math.cos(a0 + (a1 - a0) * i / n))) for i in range(m)] if r > 1e-5 else [bm.verts.new((0, y, 0))] for r, y in prof]
        ox, oy = rnd.random() * 5, rnd.random() * 5; d = 0.0; ds = [0.0]
        for i in range(1, len(prof)): d += math.hypot(prof[i][0] - prof[i - 1][0], prof[i][1] - prof[i - 1][1]); ds.append(d)
        for j in range(len(prof) - 1):
            A, B = rows[j], rows[j + 1]; ra = max(prof[j][0], prof[j + 1][0], 0.02); w = max(round((a1 - a0) * ra / 0.2), 1) * 0.2 / n
            for i in range(n):
                i2 = (i + 1) % m if full else i + 1
                q = [(A[i if len(A) > 1 else 0], i, j), (A[i2 if len(A) > 1 else 0], i + 1, j), (B[i2 if len(B) > 1 else 0], i + 1, j + 1), (B[i if len(B) > 1 else 0], i, j + 1)]
                qq = []
                for t in q:
                    if not any(t[0] is u[0] for u in qq): qq.append(t)
                if len(qq) < 3: continue
                f = bm.faces.new([t[0] for t in qq])
                for l, t in zip(f.loops, qq): l[L].uv = (t[1] * w + ox, ds[t[2]] + oy)
        k.setdefault('inset', 0); k.setdefault('long', 9)
        R = {'y': Matrix.Identity(3), 'x': Matrix.Rotation(-math.pi / 2, 3, 'Z'), 'z': Matrix.Rotation(math.pi / 2, 3, 'X')}[axis] if isinstance(axis, str) else frame(axis)
        s.add(bm, mat, (M or Matrix.Identity(4)) @ Matrix.Translation(at) @ R.to_4x4(), uv='own', **k)
    def cyl(s, r, h, at, mat, axis='y', n=20, b=0.006, r2=None, hole=0.0, **k):
        """a drum, disc, pipe or shaft with its middle at `at`"""
        r2 = r if r2 is None else r2; b = min(b, h * 0.3, r * 0.3); H = h / 2
        p = [(hole, -H), (r - b, -H), (r, -H + b), (r2, H - b), (r2 - b, H), (hole, H)]
        if hole > 0: p.append((hole, -H))
        s.lathe(p, at, mat, axis, n, **k)
    def bar(s, p0, p1, w, h=None, mat='paint:grey', kind='box', t=0.008, up=(0, 1, 0), b=0.004, ext=0.0, roll=0.0, **k):
        """a length of section from p0 to p1. kind: box, tube (round), rod, L, C, I, T"""
        p0, p1 = V(p0), V(p1); d = p1 - p0; l = d.length + ext * 2; h = w if h is None else h; mid = (p0 + p1) / 2
        M = Matrix.Translation(mid) @ (frame(d, up) @ Matrix.Rotation(roll, 3, 'Y')).to_4x4(); W, H = w / 2, h / 2
        if kind == 'box': return s.box((w, l, h), (0, 0, 0), mat, M=M, b=b, grain='y', **k)
        if kind in ('tube', 'rod'): return s.lathe([(0, -l / 2), (W - b, -l / 2), (W, -l / 2 + b), (W, l / 2 - b), (W - b, l / 2), (0, l / 2)], (0, 0, 0), mat, n=k.pop('n', 10), M=M, long=k.pop('long', 0.9), edge=k.pop('edge', 0.12), **k) if W > 0.02 else s.lathe([(W, -l / 2), (W, l / 2)], (0, 0, 0), mat, n=k.pop('n', 6), M=M, long=k.pop('long', 1.2), edge=k.pop('edge', 0.1), **k)
        o = {'L': [(-W, -H), (W, -H), (W, -H + t), (-W + t, -H + t), (-W + t, H), (-W, H)],
             'C': [(-W, -H), (W, -H), (W, -H + t), (-W + t, -H + t), (-W + t, H - t), (W, H - t), (W, H), (-W, H)],
             'I': [(-W, -H), (W, -H), (W, -H + t), (t / 2, -H + t), (t / 2, H - t), (W, H - t), (W, H), (-W, H), (-W, H - t), (-t / 2, H - t), (-t / 2, -H + t), (-W, -H + t)],
             'T': [(-W, H), (-W, H - t), (-t / 2, H - t), (-t / 2, -H), (t / 2, -H), (t / 2, H - t), (W, H - t), (W, H)]}[kind]
        # the outline lies in x, y and is pushed along z: turn z to the bar's length
        s.prism(o, l, (0, 0, 0), mat, M=M @ Matrix.Rotation(-math.pi / 2, 4, 'X'), b=0, grain='z', **k)
    def tube(s, pts, r, mat, n=8, closed=False, ends=True, sub=6, **k):
        """round stuff along a smooth path: hoses, cables, bent pipe. Points are joined by a curve through them"""
        P = [V(p) for p in pts]; path = curve(P, closed, sub) if (len(P) > 2 or closed) and sub > 1 else P
        s.sweep(path, [(r * math.cos(a), r * math.sin(a)) for a in [TAU * i / n for i in range(n)]], mat, closed, ends, u_len=TAU * r, **{'edge': 0.12, **k})
    def sweep(s, path, sec, mat, closed=False, ends=True, u_len=None, up=None, vscale=1.0, voff=None, **k):
        bm = bmesh.new(); L = bm.loops.layers.uv.new('UVMap'); m = len(sec); N = len(path); rows = []; d = 0; ds = []
        x = None; per = [0.0]
        for i in range(m): per.append(per[-1] + math.dist(sec[i], sec[(i + 1) % m]))
        for i, p in enumerate(path):
            a = path[i - 1] if i or closed else path[0]; c = path[(i + 1) % N] if i < N - 1 or closed else path[-1]; t = (c - a).normalized()
            if up is not None: x = t.cross(V(up)).normalized()
            else:
                if x is None: x = t.cross(V((0, 1, 0)) if abs(t.y) < 0.9 else V((1, 0, 0)))
                x = (x - t * x.dot(t)).normalized()
            y = x.cross(t); rows.append([bm.verts.new(p + x * q[0] + y * q[1]) for q in sec]); ds.append(d); d += (path[(i + 1) % N] - p).length
        ox, oy = rnd.random() * 5, (rnd.random() * 5 if voff is None else voff)
        for i in range(N if closed else N - 1):
            A, B = rows[i], rows[(i + 1) % N]; v0 = ds[i]; v1 = ds[i + 1] if i + 1 < N else d
            for j in range(m):
                f = bm.faces.new([A[j], A[(j + 1) % m], B[(j + 1) % m], B[j]])
                for l, uv in zip(f.loops, [(per[j], v0), (per[j + 1], v0), (per[j + 1], v1), (per[j], v1)]): l[L].uv = (uv[0] + ox, uv[1] * vscale + oy)
        if ends and not closed:
            for r in (rows[0][::-1], rows[-1]):
                f = bm.faces.new(r)
                for l in f.loops: l[L].uv = (l.vert.co.x + l.vert.co.z, l.vert.co.y)
        bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
        k.setdefault('inset', 0); k.setdefault('long', 9); s.add(bm, mat, uv='own', **k)
    def sheet(s, outline_fn, nu, nv, mat, thick=0.0, **k):
        """a surface p(u, v) for u, v in 0..1; both faces"""
        bm = bmesh.new(); L = bm.loops.layers.uv.new('UVMap')
        g = [[bm.verts.new(outline_fn(i / nu, j / nv)) for i in range(nu + 1)] for j in range(nv + 1)]
        lu = sum((g[0][i + 1].co - g[0][i].co).length for i in range(nu)); lv = sum((g[j + 1][0].co - g[j][0].co).length for j in range(nv)); ox, oy = rnd.random() * 5, rnd.random() * 5
        for j in range(nv):
            for i in range(nu):
                f = bm.faces.new([g[j][i], g[j][i + 1], g[j + 1][i + 1], g[j + 1][i]])
                for l, (a, b_) in zip(f.loops, [(i, j), (i + 1, j), (i + 1, j + 1), (i, j + 1)]): l[L].uv = (a / nu * lu + ox, b_ / nv * lv + oy)
        bm.normal_update()
        if thick:
            r = bmesh.ops.solidify(bm, geom=bm.faces[:], thickness=thick)
        else:
            d = bmesh.ops.duplicate(bm, geom=bm.faces[:]); fs = [f for f in d['geom'] if isinstance(f, bmesh.types.BMFace)]
            bmesh.ops.reverse_faces(bm, faces=fs); 
            for v in {v for f in fs for v in f.verts}: v.co -= v.normal * 0.0
        k.setdefault('inset', 0); k.setdefault('long', 9); s.add(bm, mat, uv='own', **k)
    def corrugated(s, w, h, at, mat='zinc', rot=(0, 0, 0), pitch=0.076, amp=0.009, bend=0.0, M=None, **k):
        n = max(4, int(w / pitch * 4)); R = (M or Matrix.Identity(4)) @ Matrix.Translation(at) @ rot_m(rot).to_4x4()
        s.sheet(lambda u, v: R @ V(((u - 0.5) * w, (v - 0.5) * h, amp * math.sin(u * w / pitch * TAU) + bend * (math.cos((v - 0.5) * math.pi) - 0.6))), n, 3, mat, smooth=70, **k)
    # -- small things that make it real
    def bolt(s, at, d=(0, 1, 0), r=0.012, mat='steel', washer=True):
        M = Matrix.Translation(at) @ frame(d).to_4x4() @ Matrix.Rotation(rnd.random() * TAU, 4, 'Y')
        if washer and r > 0.0115: s.lathe([(r * 1.7, 0), (r * 1.6, r * 0.25), (0, r * 0.25)], (0, 0, 0), mat, n=8, M=M, smooth=30)
        s.lathe([(r * 1.12, 0), (r * 1.08, r * 1.0), (0, r * 1.1)], (0, 0, 0), mat, n=6, M=M, smooth=20)
    def bolts(s, pts, d=(0, 1, 0), r=0.012, mat='steel', **k):
        for p in pts: s.bolt(p, d, r, mat, **k)
    def ring_bolts(s, at, R, n, d=(0, 1, 0), r=0.012, mat='steel', a0=0.0, **k):
        F = frame(d)
        for i in range(n):
            a = a0 + TAU * i / n; s.bolt(V(at) + F @ V((R * math.cos(a), 0, R * math.sin(a))), d, r, mat, **k)
    def rivets(s, p0, p1, n, d, r=0.009, mat='paint:grey'):
        for i in range(n):
            p = V(p0).lerp(V(p1), i / max(1, n - 1)); s.lathe([(r, 0), (r * 0.8, r * 0.45), (0, r * 0.7)], p, mat, axis=tuple(d), n=6, smooth=80)
    def weld(s, p0, p1, r=0.007, mat='steel'):
        p0, p1 = V(p0), V(p1); l = (p1 - p0).length; n = max(2, int(l / 0.03))
        path = [p0.lerp(p1, i / n) + V((rnd.uniform(-1, 1), rnd.uniform(-1, 1), rnd.uniform(-1, 1))) * r * 0.25 for i in range(n + 1)]
        s.sweep(path, [(r * math.cos(a), r * math.sin(a)) for a in [TAU * i / 5 for i in range(5)]], mat, smooth=60)
    def belt(s, a, ra, b, rb, w, mat='rubber', t=0.009, seg=14):
        """a flat belt round two pulleys whose axles lie along x; a, b their middles. v runs along it, so it can scroll"""
        a, b = V(a), V(b); d = b - a; L = math.hypot(d.y, d.z); th = math.atan2(d.y, d.z); al = math.asin((ra - rb) / L); pts = []
        for i in range(seg + 1): g = th + math.pi / 2 - al * -1 * 0 + (math.pi) * i / seg; g = th + math.pi / 2 - al + (math.pi + 2 * al) * i / seg; pts.append(a + V((0, math.sin(g) * (ra + t / 2), math.cos(g) * (ra + t / 2))))
        for i in range(seg + 1): g = th - math.pi / 2 + al + (math.pi - 2 * al) * i / seg; pts.append(b + V((0, math.sin(g) * (rb + t / 2), math.cos(g) * (rb + t / 2))))
        s.sweep(pts, [(-t / 2, -w / 2), (t / 2, -w / 2), (t / 2, w / 2), (-t / 2, w / 2)], mat, closed=True, up=(1, 0, 0), smooth=50)
    def chain(s, p0, p1, link=0.05, r=0.006, sag=0.0, mat='rust'):
        p0, p1 = V(p0), V(p1); n = max(2, int((p1 - p0).length / (link * 0.72)))
        pts = [p0.lerp(p1, i / n) - V((0, sag * 4 * (i / n) * (1 - i / n), 0)) for i in range(n + 1)]
        for i in range(n):
            a, b = pts[i], pts[i + 1]; F = frame(b - a); q = F @ Matrix.Rotation(math.pi / 2 * (i % 2), 3, 'Y'); c = (a + b) / 2; h = link / 2; w = link * 0.27
            s.tube([c + q @ V((w * math.cos(k * TAU / 8), h * 0.92 * math.sin(k * TAU / 8), 0)) for k in range(8)], r, mat, n=4, closed=True, sub=1, smooth=80)
    def spoked(s, at, R, w, mat, spokes=6, axis='x', rim=0.05, hub=0.07, n=36, bore='steel', curved=True):
        """a cast flywheel or band wheel"""
        s.lathe([(R - rim, -w / 2), (R - 0.006, -w / 2), (R, -w / 2 + 0.006), (R, w / 2 - 0.006), (R - 0.006, w / 2), (R - rim, w / 2), (R - rim * 1.12, w / 2 - 0.012), (R - rim * 1.12, -w / 2 + 0.012), (R - rim, -w / 2)], at, mat, axis, n, smooth=40)
        s.lathe([(0.0, -w * 0.72), (hub * 0.8, -w * 0.72), (hub, -w * 0.6), (hub, w * 0.6), (hub * 0.8, w * 0.72), (0.0, w * 0.72)], at, mat, axis, 16)
        s.cyl(hub * 0.45, w * 1.7, at, bore, axis, 12)
        A = {'x': (V((0, 1, 0)), V((0, 0, 1)), V((1, 0, 0))), 'y': (V((1, 0, 0)), V((0, 0, 1)), V((0, 1, 0))), 'z': (V((1, 0, 0)), V((0, 1, 0)), V((0, 0, 1)))}[axis]; at = V(at)
        for i in range(spokes):
            a = TAU * i / spokes; rs = [hub * 0.85, (hub + R) * 0.5, R - rim * 0.9]; pts = [at + A[0] * (r * math.cos(a + g)) + A[1] * (r * math.sin(a + g)) for r, g in zip(rs, (0, 0.09 if curved else 0, 0))]
            path = curve(pts, False, 4); m = len(path)
            sec = [(rim * 0.42 * math.cos(q), w * 0.22 * math.sin(q)) for q in [TAU * j / 8 for j in range(8)]]
            s.sweep(path, sec, mat, up=A[2], ends=False, smooth=80)
    def pulley(s, at, R, w, mat='cast', axis='x', groove=True, n=26):
        g = R * 0.8 if groove else R
        s.lathe([(0, -w / 2), (R, -w / 2), (R, -w * 0.36), (g, -w * 0.12), (g, w * 0.12), (R, w * 0.36), (R, w / 2), (0, w / 2)], at, mat, axis, n, smooth=30)
        s.lathe([(0, w / 2), (R * 0.35, w / 2), (R * 0.33, w / 2 + 0.02), (0, w / 2 + 0.02)], at, 'steel', axis, 12)
    def gauge(s, at, d, r=0.05):
        F = frame(d); s.lathe([(0, 0), (r, 0), (r, 0.03), (r * 0.9, 0.036), (r * 0.88, 0.028), (0, 0.028)], at, 'brass', axis=tuple(d), n=18)
        s.lathe([(0, 0.0285), (r * 0.86, 0.0285)], at, 'lamp:cream', axis=tuple(d), n=18)
        q = V(at) + V(d) * 0.031; s.box((r * 0.06, r * 0.75, 0.002), (0, r * 0.25, 0), 'paint:black', M=Matrix.Translation(q) @ (F @ Matrix.Rotation(math.pi / 2, 3, 'X') @ Matrix.Rotation(0.7, 3, 'Z')).to_4x4(), b=0)
    def bearing(s, at, r=0.05, axis='x', mat='cast', foot=0.09):
        """a pillow block: the shaft runs through at `at`, it stands on a surface `foot` below"""
        w = r * 1.6; M = Matrix.Translation(at) @ (Matrix.Identity(4) if axis == 'x' else Matrix.Rotation(math.pi / 2, 4, 'Y'))
        s.lathe([(0, -w / 2), (r * 1.5, -w / 2), (r * 1.55, -w / 2 + 0.005), (r * 1.55, w / 2 - 0.005), (r * 1.5, w / 2), (0, w / 2)], (0, 0, 0), mat, 'x', 18, M=M)
        s.box((w * 0.9, foot, r * 3.0), (0, -foot / 2, 0), mat, M=M, b=0.008, taper=(1.0, 0.75)); s.box((w * 1.05, 0.022, r * 5.0), (0, -foot + 0.011, 0), mat, M=M, b=0.005)
        for z in (-1, 1): s.bolt(M @ V((0, -foot + 0.022, z * r * 2.0)), (0, 1, 0), 0.011)
        s.lathe([(0, 0), (0.007, 0), (0.007, 0.018), (0.004, 0.024), (0, 0.024)], M @ V((0, r * 1.5, 0)), 'brass', n=6)
    def motor(s, at, r=0.16, l=0.42, axis='x', mat='paint:blue', foot=True):
        M = Matrix.Translation(at) @ (Matrix.Identity(4) if axis == 'x' else Matrix.Rotation(math.pi / 2, 4, 'Y'))
        s.lathe([(0, -l / 2), (r * 0.55, -l / 2), (r * 0.9, -l * 0.42), (r * 0.94, -l * 0.36), (r * 0.94, l * 0.36), (r * 0.9, l * 0.42), (r * 0.5, l / 2), (0, l / 2)], (0, 0, 0), mat, 'x', 24, M=M)
        for i in range(18):
            a = TAU * i / 18
            if math.cos(a) < -0.75: continue
            s.box((l * 0.66, r * 0.16, 0.007), (0, r * 1.0, 0), mat, M=M @ Matrix.Rotation(a, 4, 'X'), b=0.002, inset=0)
        s.box((l * 0.34, r * 0.55, r * 0.75), (0, r * 0.95, r * 0.35), mat, M=M @ Matrix.Rotation(0.5, 4, 'X'), b=0.01)
        if foot:
            for x in (-0.24, 0.24): s.box((0.05, 0.03, r * 2.3), (x * l, -r * 1.06, 0), mat, M=M, b=0.006); s.bolts([M @ V((x * l, -r * 1.06 + 0.015, z * r)) for z in (-1, 1)], r=0.01)
    def ladder(s, p0, p1, w=0.36, mat='paint:ochre', side=(1, 0, 0), step=0.28):
        p0, p1, q = V(p0), V(p1), V(side) * w / 2; n = int((p1 - p0).length / step)
        for k in (-1, 1): s.bar(p0 + q * k, p1 + q * k, 0.035, mat=mat, kind='tube', n=8)
        for i in range(1, n + 1): c = p0.lerp(p1, (i - 0.3) / n); s.bar(c - q, c + q, 0.022, mat='steel', kind='tube', n=6)
    def planks(s, w, l, at, n, mat='timber', t=0.045, axis='z', M=None, gap=0.012, sag=0.004):
        """a deck: n boards side by side"""
        bw = w / n
        for i in range(n):
            x = (i + 0.5) * bw - w / 2; dl = rnd.uniform(-0.03, 0.03); sz = (bw - gap, t, l + dl) if axis == 'z' else (l + dl, t, bw - gap); p = (at[0] + x, at[1] + rnd.uniform(-sag, sag), at[2]) if axis == 'z' else (at[0], at[1] + rnd.uniform(-sag, sag), at[2] + x)
            s.box(sz, p, mat, b=0.006, M=M, rot=(rnd.uniform(-0.004, 0.004), rnd.uniform(-0.006, 0.006), 0), inset=0)
    def rock(s, r, at, mat='rock:none', seed=0, squash=0.8, sub=2, rough=0.22):
        rg = random.Random(seed); bm = bmesh.new(); bmesh.ops.create_icosphere(bm, subdivisions=sub, radius=1.0)
        cuts = [(V((rg.uniform(-1, 1), rg.uniform(-1, 1), rg.uniform(-1, 1))).normalized(), rg.uniform(0.55, 0.9)) for _ in range(9)]
        for v in bm.verts:
            for n, d in cuts:
                k = v.co.dot(n) - d
                if k > 0: v.co -= n * k * 0.93
            v.co *= 1 + rg.uniform(-rough, rough) * 0.25; v.co = V((v.co.x * r, v.co.y * r * squash, v.co.z * r))
        s.add(bm, mat, Matrix.Translation(at), inset=0, smooth=28, uvscale=1.0)

    def chunk(s, r, at, mat='rock:none', seed=0, cuts=11, b=0.05, flat=0.8):
        """a lump as it breaks: a block with its corners knocked off along flat faces, the edges a little worn"""
        rg = random.Random(seed); bm = bmesh.new(); bmesh.ops.create_cube(bm, size=2.0)
        for _ in range(cuts):
            n = V((rg.gauss(0, 1), rg.gauss(0, 1), rg.gauss(0, 1))).normalized(); d = rg.uniform(0.62, 0.92)
            g = bm.verts[:] + bm.edges[:] + bm.faces[:]
            c = bmesh.ops.bisect_plane(bm, geom=g, plane_co=n * d, plane_no=n, clear_outer=True)
            e = [x for x in c['geom_cut'] if isinstance(x, bmesh.types.BMEdge)]
            if len(e) > 2: bmesh.ops.contextual_create(bm, geom=e)
        bmesh.ops.dissolve_degenerate(bm, dist=0.06, edges=bm.edges[:])
        if b: bmesh.ops.bevel(bm, geom=[e for e in bm.edges if len(e.link_faces) == 2 and e.calc_face_angle(0) > 0.35], offset=b, segments=1, affect='EDGES', clamp_overlap=True)
        q = Matrix.Rotation(rg.uniform(0, 6.28), 3, 'Y')
        for v in bm.verts: c = q @ v.co; v.co = V((c.x * r, c.y * r * flat, c.z * r * rg.uniform(0.98, 1.02)))
        s.add(bm, mat, Matrix.Translation(at), inset=0, smooth=16, uvscale=1.0)

def rot_m(r):
    return Quaternion((0, 1, 0), r[1]).to_matrix() @ Quaternion((1, 0, 0), r[0]).to_matrix() @ Quaternion((0, 0, 1), r[2]).to_matrix()

def curve(P, closed=False, sub=6):
    """Catmull-Rom through the points"""
    n = len(P); out = []
    for i in range(n if closed else n - 1):
        p = [P[(i + k) % n] if closed else P[min(max(i + k, 0), n - 1)] for k in (-1, 0, 1, 2)]
        for j in range(sub):
            t = j / sub; out.append(0.5 * ((2 * p[1]) + (p[2] - p[0]) * t + (2 * p[0] - 5 * p[1] + 4 * p[2] - p[3]) * t * t + (3 * p[1] - p[0] - 3 * p[2] + p[3]) * t ** 3))
    if not closed: out.append(P[-1])
    return out

def arc(c, r, a0, a1, n, plane='yz', x=0.0):
    out = []
    for i in range(n + 1):
        a = a0 + (a1 - a0) * i / n; p, q = r * math.sin(a), r * math.cos(a)
        out.append({'yz': (x, c[0] + p, c[1] + q), 'xy': (c[0] + q, c[1] + p, x), 'xz': (c[0] + q, x, c[1] + p)}[plane])
    return out

# ------------------------------------------------------------------ shading per vertex, and out
def normals(v, f, smooth):
    """area-weighted corner normals, split where faces meet at more than `smooth` degrees"""
    p = v[f]; fn = np.cross(p[:, 1] - p[:, 0], p[:, 2] - p[:, 0]); ar = np.linalg.norm(fn, axis=1); u = fn / np.maximum(ar, 1e-12)[:, None]
    at = {}
    for i, t in enumerate(f):
        for q in t: at.setdefault(q, []).append(i)
    lim = math.cos(math.radians(smooth)); out = np.zeros((len(f), 3, 3))
    for q, fs in at.items():
        fs = np.array(sorted(set(fs))); U = u[fs]; w = (U @ U.T >= lim) * ar[fs][None]; n = w @ U; n /= np.maximum(np.linalg.norm(n, axis=1), 1e-12)[:, None]
        for i, k in enumerate(fs):
            for c in np.nonzero(f[k] == q)[0]: out[k, c] = n[i]
    return out, u, ar

DIRS = None
def dirs(n=40):
    global DIRS
    if DIRS is None:
        DIRS = []
        for i in range(n):
            z = (i + 0.5) / n; a = i * 2.399963; r = math.sqrt(1 - z * z); DIRS.append((r * math.cos(a), r * math.sin(a), z, z))
    return DIRS

def finish(m, ground=0.0, reach=0.7, mud=0.35):
    """per bag: welded arrays with shade, edge, grime, heat"""
    # everything together casts the shade
    vs = []; fs = []; o = 0
    for bag, items in m.bags.items():
        for it in items: vs.append(it['v']); fs.append(it['f'] + o); o += len(it['v'])
    allv = np.concatenate(vs); allf = np.concatenate(fs); tree = BVHTree.FromPolygons([V(p) for p in allv], [tuple(int(i) for i in t) for t in allf], epsilon=0.0)
    out = {}
    for bag, items in m.bags.items():
        P, NN, UV, U2, C, IX = [], [], [], [], [], []; base = 0; piv = m.pivot[bag]
        for it in items:
            v, f = it['v'], it['f']; cn, fu, ar = normals(v, f, it['smooth'])
            # edge: how sharply the surface turns outwards at a vertex
            at = {}
            for i, t in enumerate(f):
                for q in t: at.setdefault(int(q), []).append(i)
            cen = v[f].mean(1); edge = {}
            for q, k in at.items():
                U = fu[k]; mn = float((U @ U.T).min()); n = (U * ar[k][:, None]).sum(0); n /= max(1e-9, np.linalg.norm(n)); conv = float(((cen[k] - v[q]) @ n).mean())
                edge[q] = (1.0 if mn < 0.8 else (0.55 if mn < 0.93 else 0.0)) * (1.0 if conv < -1e-6 else 0.0) * it['edge']
            shade = {}; key = {}
            for i, t in enumerate(f):
                for c in range(3):
                    q = int(t[c]); n = cn[i, c]; kn = (q, round(n[0], 2), round(n[1], 2), round(n[2], 2), round(it['uv'][i, c, 0], 4), round(it['uv'][i, c, 1], 4))
                    if kn not in key:
                        ks = (q, kn[1], kn[2], kn[3])
                        if ks not in shade:
                            nv = V(n); x = nv.orthogonal().normalized(); y = nv.cross(x); org = V(v[q]) + nv * 0.006; hit = 0.0; tot = 0.0
                            for dx, dy, dz, w in dirs():
                                d = x * dx + y * dy + nv * dz; r = tree.ray_cast(org, d, reach); tot += w
                                if r[0] is not None: hit += w * (1.0 - r[3] / reach) ** 0.6
                                elif d.y < -0.05 and org.y > ground and (org.y - ground) / -d.y < reach: hit += w * 0.7
                            shade[ks] = 1.0 - min(1.0, hit / tot * 1.15)
                        ao = shade[ks]; h = v[q][1] - ground
                        g = max(0.0, (1 - ao) ** 1.5 * 0.55) + mud * math.exp(-max(h, 0) / 0.28) + max(0.0, n[1]) * 0.10 + it['dirt']
                        key[kn] = base + len(P) if False else len(P); P.append(v[q] - np.array(piv)); NN.append(n); UV.append(it['uv'][i, c]); U2.append((it['id'], it['pt'])); C.append((ao, edge[q], min(1.0, g), it['heat']))
                    IX.append(key[kn])
        if P: out[bag] = dict(P=np.array(P, np.float32), N=np.array(NN, np.float32), UV=np.array(UV, np.float32), U2=np.array(U2, np.float32), C=np.clip(np.array(C, np.float32), 0, 1), I=np.array(IX, np.uint32))
    return out

def glb(path, nodes):
    """nodes: [(name, arrays or None, translation, parent or None)]"""
    js = {'asset': {'version': '2.0', 'generator': 'rekindle auto'}, 'scene': 0, 'scenes': [{'nodes': []}], 'nodes': [], 'meshes': [], 'accessors': [], 'bufferViews': [], 'materials': [{'name': 'worn'}], 'buffers': []}
    blob = bytearray(); at = {}
    def acc(a, typ, comp, tgt):
        while len(blob) % 4: blob.append(0)
        js['bufferViews'].append({'buffer': 0, 'byteOffset': len(blob), 'byteLength': a.nbytes, 'target': tgt}); blob.extend(a.tobytes())
        d = {'bufferView': len(js['bufferViews']) - 1, 'componentType': comp, 'count': len(a), 'type': typ}
        if comp == 5121: d['normalized'] = True
        if typ == 'VEC3' and comp == 5126: d['min'] = [float(x) for x in a.min(0)]; d['max'] = [float(x) for x in a.max(0)]
        js['accessors'].append(d); return len(js['accessors']) - 1
    for name, g, pos, par in nodes:
        nd = {'name': name, 'translation': [float(x) for x in pos]}
        if g is not None:
            t = {'POSITION': acc(g['P'], 'VEC3', 5126, 34962), 'NORMAL': acc(g['N'], 'VEC3', 5126, 34962), 'TEXCOORD_0': acc(g['UV'], 'VEC2', 5126, 34962), 'TEXCOORD_1': acc(g['U2'], 'VEC2', 5126, 34962), 'COLOR_0': acc((g['C'] * 255 + 0.5).astype(np.uint8), 'VEC4', 5121, 34962)}
            js['meshes'].append({'name': name, 'primitives': [{'attributes': t, 'indices': acc(g['I'], 'SCALAR', 5125, 34963), 'material': 0}]}); nd['mesh'] = len(js['meshes']) - 1
        at[name] = len(js['nodes']); js['nodes'].append(nd)
    for name, g, pos, par in nodes:
        if par: js['nodes'][at[par]].setdefault('children', []).append(at[name])
        else: js['scenes'][0]['nodes'].append(at[name])
    while len(blob) % 4: blob.append(0)
    js['buffers'] = [{'byteLength': len(blob)}]; j = json.dumps(js, separators=(',', ':')).encode(); j += b' ' * (-len(j) % 4)
    with open(path, 'wb') as f:
        f.write(struct.pack('<4sII', b'glTF', 2, 28 + len(j) + len(blob))); f.write(struct.pack('<I4s', len(j), b'JSON') + j); f.write(struct.pack('<I4s', len(blob), b'BIN\0') + bytes(blob))

def export(m, folder, **k):
    a = finish(m, **k); nodes = []
    order = [b for b in m.bags if m.parent.get(b) is None] + [b for b in m.bags if m.parent.get(b)]
    for b in order:
        p = m.pivot[b] - (m.pivot[m.parent[b]] if m.parent.get(b) else V((0, 0, 0))); nodes.append((b, a.get(b), p, m.parent.get(b)))
    glb(os.path.join(folder, m.name + '.glb'), nodes)
    # what flies in when it is built: middle and size of each part of the body
    body = a['body']; parts = []; pt = body['U2'][:, 1].astype(int)
    for i in range(pt.max() + 1):
        q = body['P'][pt == i]
        if len(q) == 0: parts.append([0, 0, 0, 0.1]); continue
        lo, hi = q.min(0), q.max(0); c = (lo + hi) / 2; parts.append([round(float(x), 3) for x in c] + [round(float(np.linalg.norm(hi - lo)), 2)])
    pj = os.path.join(folder, 'parts.json'); d = json.load(open(pj)) if os.path.exists(pj) else {}
    d[m.name] = {'parts': parts}; json.dump(d, open(pj, 'w'), separators=(',', ':'))
    if os.environ.get('WHO'):
        c = {}
        for b in m.bags.values():
            for it in b: c[it['who']] = c.get(it['who'], 0) + len(it['f'])
        print(sorted(((n, w) for w, n in c.items()), reverse=True)[:14])
    tris = sum(len(x['I']) // 3 for x in a.values()); print('%-12s %6d triangles, %d parts, moving: %s' % (m.name, tris, len(parts), ', '.join(b[3:] for b in m.bags if b != 'body')), flush=True)
    return a
