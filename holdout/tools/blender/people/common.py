"""Shared by the people scripts: the base body in the game's pose, texture
painting in its layout, and saving. Run with Blender's Python (pip install bpy).
WORK holds the outputs of tools/human (bake.pkl, levels.json) and raster.so."""
import os, sys, ctypes, pickle, json
import numpy as np
WORK = os.environ.get('WORK', os.getcwd())
sys.path.insert(0, WORK + '/human')
OUT = WORK + '/blend/out'
ART = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../../src/art/people'))
os.makedirs(ART, exist_ok=True); os.makedirs(OUT, exist_ok=True)
_l = ctypes.CDLL(WORK + '/blend/raster.so')
fp = np.ctypeslib.ndpointer(np.float32, flags='C'); ip = np.ctypeslib.ndpointer(np.int32, flags='C'); up = np.ctypeslib.ndpointer(np.uint8, flags='C')
_l.raster.argtypes = [ctypes.c_int, ctypes.c_int, ip, fp, fp, ctypes.c_int, ip, fp, up]
_l.dilate.argtypes = [ctypes.c_int, ctypes.c_int, fp, up, ctypes.c_int, up]
def raster(n, tri, uv, at, corner=None, im=None, cov=None):
    at = np.ascontiguousarray(at if at.ndim == 2 else at[:, None], np.float32); k = at.shape[1]
    tri = np.ascontiguousarray(tri, np.int32); corner = tri if corner is None else np.ascontiguousarray(corner, np.int32)
    if im is None: im = np.zeros((n, n, k), np.float32); cov = np.zeros((n, n), np.uint8)
    _l.raster(n, len(tri), tri, np.ascontiguousarray(uv, np.float32), at, k, corner, im, cov)
    return im, cov
def dilate(im, cov, steps=12):
    n, _, k = im.shape; c = cov.copy(); _l.dilate(n, k, im, c, steps, np.zeros_like(c)); return im
norm = lambda v: v / np.maximum(np.linalg.norm(v, axis=-1, keepdims=True), 1e-12)
sm = lambda a, b, x: (lambda t: t * t * (3 - 2 * t))(np.clip((x - a) / (b - a), 0, 1))

def body():
    """verts (posed), quads as vertex ids, quads as uv ids, uv table, weights, for the male and female base."""
    from mh import load_obj
    _, VT, F = load_obj()
    d = pickle.load(open(WORK + '/human/bake.pkl', 'rb'))
    q = [(v, t) for g, v, t in F if g == 'body']
    fv = np.array([v if len(v) == 4 else v + v[-1:] for v, _ in q]); ft = np.array([t if len(t) == 4 else t + t[-1:] for _, t in q])
    return dict(M=d['B']['male'][:13380], F=d['B']['female'][:13380], fv=fv, ft=ft, VT=np.array(VT), d=d)

def make_mesh(name, V, fv, ft, VT, link=True):
    import bpy
    me = bpy.data.meshes.new(name)
    # Blender is z-up: x, -z, y
    me.from_pydata([(v[0], -v[2], v[1]) for v in V], [], [list(dict.fromkeys(f)) for f in fv.tolist()])
    uv = me.uv_layers.new(name='uv')
    L = [t for f, tt in zip(fv.tolist(), ft.tolist()) for t in (tt if len(set(f)) == 4 else tt[:3])]
    uv.data.foreach_set('uv', VT[L].astype(np.float32).ravel()); me.update()
    ob = bpy.data.objects.new(name, me)
    if link: bpy.context.scene.collection.objects.link(ob)
    return ob
def read_mesh(me):
    """positions (game axes), triangles by vertex, triangles by loop, loop uvs, loop normals"""
    n = len(me.vertices); P = np.empty(n * 3, np.float32); me.vertices.foreach_get('co', P); P = P.reshape(-1, 3)
    me.calc_loop_triangles(); m = len(me.loop_triangles)
    T = np.empty(m * 3, np.int32); me.loop_triangles.foreach_get('vertices', T)
    L = np.empty(m * 3, np.int32); me.loop_triangles.foreach_get('loops', L)
    U = np.empty(len(me.loops) * 2, np.float32); me.uv_layers[0].data.foreach_get('uv', U)
    return np.stack([P[:, 0], P[:, 2], -P[:, 1]], 1), T.reshape(-1, 3), L.reshape(-1, 3), U.reshape(-1, 2)
def vnormals(P, T):
    n = np.zeros_like(P); a, b, c = P[T[:, 0]], P[T[:, 1]], P[T[:, 2]]; f = np.cross(b - a, c - a)
    for k in range(3): np.add.at(n, T[:, k], f)
    return norm(n)
def frames(P, T, uvc):
    """per-corner tangent (dP/du) and bitangent (dP/dv), one per triangle"""
    a, b, c = P[T[:, 0]], P[T[:, 1]], P[T[:, 2]]; ua, ub, uc = uvc[:, 0], uvc[:, 1], uvc[:, 2]
    e1, e2 = b - a, c - a; d1, d2 = ub - ua, uc - ua; r = d1[:, 0] * d2[:, 1] - d2[:, 0] * d1[:, 1]; r = np.where(abs(r) < 1e-14, 1e-14, r)[:, None]
    return (e1 * d2[:, 1:2] - e2 * d1[:, 1:2]) / r, (e2 * d1[:, 0:1] - e1 * d2[:, 0:1]) / r
def blur(im, r):
    """gaussian-ish, per channel (three box passes)"""
    from numpy import cumsum
    r = int(max(1, r)); x = im.astype(np.float32)
    for ax in (0, 1):
        for _ in range(3):
            p = np.concatenate([np.repeat(np.take(x, [0], ax), r + 1, ax), x, np.repeat(np.take(x, [-1], ax), r, ax)], ax)
            c = cumsum(p, ax, dtype=np.float64); n = x.shape[ax]
            x = ((np.take(c, np.arange(2 * r + 1, 2 * r + 1 + n), ax) - np.take(c, np.arange(0, n), ax)) / (2 * r + 1)).astype(np.float32)
    return x
def save(name, im, q=88, lossless=False):
    from PIL import Image
    im = np.clip(im, 0, 1); a = Image.fromarray((im * 255 + .5).astype(np.uint8)); f = f'{ART}/{name}.webp'
    a.save(f, quality=q, method=6, lossless=lossless, exact=True); print(name, a.size, os.path.getsize(f) // 1024, 'KB')
def game():
    """the game's own body: dict of arrays, by the names in humandata.js"""
    H = json.load(open(OUT + '/game.json')); raw = open(OUT + '/game.raw', 'rb').read(); g = {}
    for p in H['parts']: g[p['n']] = np.frombuffer(raw, np.dtype(p['t']), p['l'], p['o']).copy()
    n = H['nv'] + H['nt'] + 10; H['n'] = n; g['P'] = g['pos'].reshape(3, n).T / H['q']; g['PF'] = g['P'] + g['d:F'].reshape(3, n).T / H['q']
    g['UV'] = g['uv'].reshape(2, -1).T / 65535.; return H, g
