# Shared helpers for the land art: tileable noise, instanced meshes built in
# numpy, and flat "data" renders (colour, normal + height, occlusion) in Cycles.
import math
import os
import sys

import bpy
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.environ.get('LAND_OUT', os.path.join(HERE, 'out'))
THREADS = int(os.environ.get('LAND_THREADS', '2'))
os.makedirs(OUT, exist_ok=True)


def lin(hex_or_rgb):
    """sRGB '#rrggbb' (or 0..255 triple) to linear floats."""
    if isinstance(hex_or_rgb, str):
        h = hex_or_rgb.lstrip('#')
        c = np.array([int(h[i:i + 2], 16) for i in (0, 2, 4)], float)
    else:
        c = np.asarray(hex_or_rgb, float)
    c = c / 255
    return np.where(c <= 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)


def srgb(a):
    a = np.clip(a, 0, 1)
    return np.where(a <= 0.0031308, a * 12.92, 1.055 * a ** (1 / 2.4) - 0.055)


def smooth(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def mix(a, b, t):
    t = np.asarray(t)
    if t.ndim and np.ndim(a) and np.shape(a)[-1:] == (3,) and t.shape[-1:] != (3,):
        t = t[..., None]
    elif t.ndim and np.ndim(b) and np.shape(b)[-1:] == (3,) and t.shape[-1:] != (3,):
        t = t[..., None]
    return a + (np.asarray(b) - a) * t


# ------------------------------------------------------------------ noise
def noise(n, rng, lo, hi=None, beta=1.6, aniso=(1, 1)):
    """Seamless noise on an n x n tile: features between lo and hi cycles per
    tile, energy falling as 1/f^beta. Mean 0, unit deviation."""
    hi = hi or n / 2
    fx = np.fft.fftfreq(n, 1 / n) * aniso[0]
    fy = np.fft.rfftfreq(n, 1 / n) * aniso[1]
    f = np.hypot(fx[:, None], fy[None, :])
    amp = np.where((f >= lo * 0.999) & (f <= hi), np.maximum(f, 1e-6) ** -beta, 0)
    ph = rng.uniform(0, 2 * np.pi, amp.shape)
    a = np.fft.irfft2(amp * np.exp(1j * ph) * rng.rayleigh(1, amp.shape), s=(n, n))
    a -= a.mean()
    return a / (a.std() + 1e-12)


def cells(n, count, rng, k=2, jitter=None):
    """Seamless Voronoi: distances to the k nearest of count points (in tile
    units) and the index of the nearest."""
    from scipy.spatial import cKDTree
    if jitter is None:
        P = rng.random((count, 2))
    else:
        g = int(round(math.sqrt(count)))
        P = (np.stack(np.meshgrid(np.arange(g), np.arange(g)), -1).reshape(-1, 2) + 0.5 + (rng.random((g * g, 2)) - 0.5) * jitter) / g
        P %= 1.0
    t = cKDTree(P, boxsize=1.0)
    u = (np.arange(n) + 0.5) / n
    Q = np.stack(np.meshgrid(u, u), -1).reshape(-1, 2)
    d, i = t.query(Q, k=k, workers=THREADS)
    return d.reshape(n, n, k), i.reshape(n, n, k), P


def blur(a, r):
    """Seamless gaussian blur, r in pixels."""
    n, m = a.shape
    fx = np.fft.fftfreq(n)[:, None]
    fy = np.fft.rfftfreq(m)[None, :]
    return np.fft.irfft2(np.fft.rfft2(a) * np.exp(-2 * (np.pi * r) ** 2 * (fx ** 2 + fy ** 2)), s=a.shape)


def sample(a, u, v):
    """Read tile a at tile coordinates (u along x, v along y), wrapping."""
    n = a.shape[0]
    x = np.asarray(u) % 1 * n - 0.5
    y = np.asarray(v) % 1 * n - 0.5
    i = np.floor(x).astype(int)
    j = np.floor(y).astype(int)
    fx = x - i
    fy = y - j
    if a.ndim == 3:
        fx = fx[..., None]
        fy = fy[..., None]
    g = lambda jj, ii: a[jj % n, ii % n]
    return (g(j, i) * (1 - fx) + g(j, i + 1) * fx) * (1 - fy) + (g(j + 1, i) * (1 - fx) + g(j + 1, i + 1) * fx) * fy


# ------------------------------------------------------------------ meshes
class Soup:
    """Many small meshes gathered into one, with a colour per vertex."""

    def __init__(self):
        self.v, self.f, self.c, self.n = [], [], [], 0

    def add(self, v, f, c):
        v = np.asarray(v, np.float32)
        self.v.append(v)
        self.f.append(np.asarray(f, np.int32) + self.n)
        c = np.asarray(c, np.float32)
        self.c.append(np.broadcast_to(c, v.shape) if c.ndim < 2 else c)
        self.n += len(v)

    def scatter(self, variants, pos, rot, scale, col, wrap=None, shade=None):
        """variants: [(verts, faces, tint)] tint per vertex or None. pos (m,3),
        rot (m,3,3), scale (m,) or (m,3), col (m,3). wrap: tile size, copies
        across the seams whatever pokes over them."""
        rng = np.random.default_rng(len(pos))
        which = rng.integers(0, len(variants), len(pos))
        scale = np.asarray(scale)
        if scale.ndim == 1:
            scale = np.repeat(scale[:, None], 3, 1)
        for k, (V, F, T) in enumerate(variants):
            idx = np.nonzero(which == k)[0]
            if not len(idx):
                continue
            V = np.asarray(V, float)
            F = np.asarray(F)
            R = rot[idx]
            P = pos[idx]
            SC = scale[idx]
            C = col[idx]
            if wrap:
                reach = np.linalg.norm(V, axis=1).max() * SC.max(1)
                PP, RR, SS, CC = [P], [R], [SC], [C]
                for dx in (-1, 0, 1):
                    for dy in (-1, 0, 1):
                        if not dx and not dy:
                            continue
                        Q = P + np.array([dx * wrap, dy * wrap, 0])
                        h = wrap / 2
                        ok = (np.abs(Q[:, 0]) < h + reach) & (np.abs(Q[:, 1]) < h + reach)
                        PP.append(Q[ok]); RR.append(R[ok]); SS.append(SC[ok]); CC.append(C[ok])
                P, R, SC, C = map(np.concatenate, (PP, RR, SS, CC))
            X = np.einsum('mij,mnj->mni', R, V[None] * SC[:, None, :]) + P[:, None, :]
            m, n = X.shape[:2]
            col_v = np.broadcast_to(C[:, None, :], X.shape).copy()
            if T is not None:
                col_v *= np.asarray(T)[None]
            f = (F[None] + (np.arange(m) * n)[:, None, None]).reshape(-1, F.shape[1])
            self.add(X.reshape(-1, 3), f, col_v.reshape(-1, 3))

    def obj(self, name, smooth_=True):
        V = np.concatenate(self.v)
        C = np.concatenate(self.c)
        quads = [f for f in self.f if f.shape[1] == 4]
        tris = [f for f in self.f if f.shape[1] == 3]
        parts = [np.concatenate(x) for x in (quads, tris) if x]
        return mesh(name, V, parts, C, smooth_)


def mesh(name, V, faces, C, smooth_=True):
    if not isinstance(faces, list):
        faces = [faces]
    me = bpy.data.meshes.new(name)
    me.vertices.add(len(V))
    me.vertices.foreach_set('co', np.asarray(V, np.float32).ravel())
    loops = np.concatenate([f.ravel() for f in faces]).astype(np.int32)
    counts = np.concatenate([np.full(len(f), f.shape[1], np.int32) for f in faces])
    starts = np.concatenate([[0], np.cumsum(counts)[:-1]]).astype(np.int32)
    me.loops.add(len(loops))
    me.loops.foreach_set('vertex_index', loops)
    me.polygons.add(len(counts))
    me.polygons.foreach_set('loop_start', starts)
    me.update(calc_edges=True)
    if smooth_:
        me.polygons.foreach_set('use_smooth', np.ones(len(counts), bool))
    a = me.color_attributes.new('Col', 'FLOAT_COLOR', 'POINT')
    a.data.foreach_set('color', np.concatenate([np.asarray(C, np.float32), np.ones((len(V), 1), np.float32)], 1).ravel())
    ob = bpy.data.objects.new(name, me)
    ob.data.materials.append(data_mat())
    bpy.context.scene.collection.objects.link(ob)
    return ob


def ground(H, T, C, name='ground'):
    """The heightfield H (n x n, seamless, metres) as a mesh a little larger
    than its tile of size T. C: colour n x n x 3."""
    n = H.shape[0]
    m = max(4, n // 32)
    i = np.arange(-m, n + m + 1)
    X, Y = np.meshgrid((i + 0.5) / n * T - T / 2, (i + 0.5) / n * T - T / 2)
    J, I = np.meshgrid(i % n, i % n, indexing='ij')
    V = np.stack([X, Y, H[J, I]], -1).reshape(-1, 3)
    w = len(i)
    a = (np.arange(w - 1)[:, None] * w + np.arange(w - 1)[None]).ravel()
    F = np.stack([a, a + 1, a + w + 1, a + w], 1)
    return mesh(name, V, F, C[J, I].reshape(-1, 3))


def rotz(a):
    a = np.asarray(a, float)
    c, s, o, l = np.cos(a), np.sin(a), np.zeros_like(a), np.ones_like(a)
    return np.stack([np.stack([c, -s, o], -1), np.stack([s, c, o], -1), np.stack([o, o, l], -1)], -2)


def rotx(a):
    a = np.asarray(a, float)
    c, s, o, l = np.cos(a), np.sin(a), np.zeros_like(a), np.ones_like(a)
    return np.stack([np.stack([l, o, o], -1), np.stack([o, c, -s], -1), np.stack([o, s, c], -1)], -2)


def roty(a):
    a = np.asarray(a, float)
    c, s, o, l = np.cos(a), np.sin(a), np.zeros_like(a), np.ones_like(a)
    return np.stack([np.stack([c, o, s], -1), np.stack([o, l, o], -1), np.stack([-s, o, c], -1)], -2)


# ------------------------------------------------------------------ modelled bits
_ico = {}


def ico(sub):
    if sub not in _ico:
        import bmesh
        bm = bmesh.new()
        bmesh.ops.create_icosphere(bm, subdivisions=sub, radius=1)
        V = np.array([v.co[:] for v in bm.verts])
        F = np.array([[v.index for v in f.verts] for f in bm.faces])
        bm.free()
        _ico[sub] = (V, F)
    return _ico[sub]


def lattice(rng, size=9):
    """Smooth 3D value noise as a function of points."""
    G = rng.normal(size=(size, size, size))

    def f(P):
        P = np.asarray(P)
        i = np.floor(P).astype(int)
        t = P - i
        t = t * t * (3 - 2 * t)
        r = 0
        for a in (0, 1):
            for b in (0, 1):
                for c in (0, 1):
                    w = np.where(a, t[..., 0], 1 - t[..., 0]) * np.where(b, t[..., 1], 1 - t[..., 1]) * np.where(c, t[..., 2], 1 - t[..., 2])
                    r = r + w * G[(i[..., 0] + a) % size, (i[..., 1] + b) % size, (i[..., 2] + c) % size]
        return r
    return f


def fbm(f, P, octaves=4, gain=0.5, lac=2.03):
    r, a = 0, 1
    for o in range(octaves):
        r = r + a * f(P * lac ** o + o * 1.7)
        a *= gain
    return r


def stone(rng, sub=3, cuts=7, flat=0.65, rough=0.05, round_=0.5):
    """A river or field stone: a ball split along a few planes, softened."""
    V, F = ico(sub)
    V = V.copy()
    N = rng.normal(size=(cuts, 3))
    N /= np.linalg.norm(N, axis=1)[:, None]
    D = rng.uniform(0.62, 0.95, cuts)
    k = np.ones(len(V))
    for nn, d in zip(N, D):
        s = V @ nn
        lim = np.where(s > d, d / np.maximum(s, 1e-6), 1)
        k = np.minimum(k, lim * (1 - round_ * 0.3) + round_ * 0.3 * np.minimum(1, lim + 0.12))
    f = lattice(rng)
    k *= 1 + 0.12 * fbm(f, V * 1.4 + 3, 2) + rough * fbm(f, V * 5 + 9, 3)
    P = V * k[:, None] * np.array([1, rng.uniform(0.65, 0.95), flat * rng.uniform(0.8, 1.15)])
    tint = 1 + 0.16 * fbm(f, V * 3 + 5, 3)
    return P, F, np.repeat(np.clip(tint, 0.6, 1.5)[:, None], 3, 1)


def leaf(kind='oval', rows=14, cols=6, fold=0.25, curl=0.3, rng=None, ragged=0.0):
    """A leaf 1 long, stalk at the origin, running along +y, face up. Returns
    verts, quads and a tint with the pale midrib and veins."""
    t = np.linspace(0, 1, rows + 1)
    if kind == 'oval':
        w = 0.27 * np.sin(np.pi * np.clip(t, 0, 1) ** 0.86) ** 0.85 * (1 - 0.15 * t)
    elif kind == 'lobed':
        env = 0.36 * np.sin(np.pi * t ** 1.25) ** 0.7
        w = env * (0.66 + 0.4 * np.abs(np.sin(t * np.pi * 4.2 + 0.4)) ** 0.8)
    elif kind == 'long':
        w = 0.13 * np.sin(np.pi * t ** 0.8) ** 0.8
    else:  # round, birch or alder
        w = 0.36 * np.sin(np.pi * t ** 0.7) ** 0.8
    w = np.maximum(w, 0.004)
    if ragged and rng is not None:
        w = w * (1 - ragged * rng.random(len(w)))
    s = np.linspace(-1, 1, cols + 1)
    X = w[:, None] * s[None]
    Y = np.repeat(t[:, None], cols + 1, 1) - 0.10 * np.abs(X)
    Z = np.abs(X) * fold - curl * (t[:, None] ** 2) * 0.5
    # quilted between the veins
    vein = np.cos((t[:, None] * 9 - np.abs(s)[None] * 2.2) * 2 * np.pi)
    Z = Z + 0.010 * vein * (1 - np.abs(s)[None])
    V = np.stack([X, Y, Z], -1).reshape(-1, 3)
    m = cols + 1
    a = (np.arange(rows)[:, None] * m + np.arange(cols)[None]).ravel()
    F = np.stack([a, a + 1, a + m + 1, a + m], 1)
    mid = np.exp(-(s[None] * cols * 0.9) ** 2) * (1 - 0.6 * t[:, None])
    tint = 0.96 + 0.025 * vein + 0.4 * mid
    tint = tint * (0.93 + 0.1 * np.abs(s)[None])
    return V, F, np.repeat(tint.reshape(-1, 1), 3, 1)


def tube(P, R, sides=5):
    """A tube through points P with radii R."""
    P = np.asarray(P, float)
    R = np.asarray(R, float)
    D = np.gradient(P, axis=0)
    D /= np.linalg.norm(D, axis=1)[:, None] + 1e-9
    ref = np.array([0.31, 0.17, 0.93])
    if abs(D.mean(0) @ ref) > 0.8 * np.linalg.norm(D.mean(0)):
        ref = np.array([0.9, 0.3, 0.1])
    A = np.cross(D, ref)
    A /= np.linalg.norm(A, axis=1)[:, None] + 1e-9
    B = np.cross(D, A)
    a = np.linspace(0, 2 * np.pi, sides, endpoint=False)
    V = P[:, None] + R[:, None, None] * (np.cos(a)[None, :, None] * A[:, None] + np.sin(a)[None, :, None] * B[:, None])
    n = len(P)
    i = np.arange(n - 1)[:, None] * sides
    j = np.arange(sides)[None]
    jj = (np.arange(sides)[None] + 1) % sides
    F = np.stack([i + j, i + jj, i + jj + sides, i + j + sides], -1).reshape(-1, 4)
    return V.reshape(-1, 3), F


# ------------------------------------------------------------------ rendering
def reset():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    s = bpy.context.scene
    s.render.engine = 'CYCLES'
    s.cycles.device = 'CPU'
    s.render.threads_mode = 'FIXED'
    s.render.threads = THREADS
    s.cycles.use_denoising = False
    s.cycles.max_bounces = 0
    s.cycles.transparent_max_bounces = 4
    s.view_settings.view_transform = 'Raw'
    s.render.image_settings.file_format = 'OPEN_EXR'
    s.render.image_settings.color_depth = '32'
    s.render.film_transparent = True
    s.cycles.pixel_filter_type = 'GAUSSIAN'
    s.cycles.filter_width = 1.5
    return s


def data_mat():
    """One material for everything; its emission shows the vertex colour, the
    normal with the height, or the occlusion, by the node named MODE."""
    m = bpy.data.materials.get('data')
    if m:
        return m
    m = bpy.data.materials.new('data')
    m.use_nodes = True
    nt = m.node_tree
    nt.nodes.clear()
    N = nt.nodes.new
    out = N('ShaderNodeOutputMaterial')
    em = N('ShaderNodeEmission')
    em.name = 'EM'
    nt.links.new(em.outputs[0], out.inputs[0])
    col = N('ShaderNodeVertexColor'); col.name = 'COL'; col.layer_name = 'Col'
    geo = N('ShaderNodeNewGeometry')
    sep = N('ShaderNodeSeparateXYZ')
    nt.links.new(geo.outputs['Normal'], sep.inputs[0])
    pos = N('ShaderNodeSeparateXYZ')
    nt.links.new(geo.outputs['Position'], pos.inputs[0])
    comb = N('ShaderNodeCombineXYZ'); comb.name = 'NH'
    nt.links.new(sep.outputs[0], comb.inputs[0])
    nt.links.new(sep.outputs[1], comb.inputs[1])
    nt.links.new(pos.outputs[2], comb.inputs[2])
    ao = N('ShaderNodeAmbientOcclusion'); ao.name = 'AO'
    ao.samples = 8
    return m


def shoot(T, res, spp=24, ao=0.08, z=4, size=None, cam=None):
    """Colour, normal + height and occlusion of the scene from straight above.
    Returns three res x res arrays, row 0 at the bottom (+y up), and alpha."""
    s = bpy.context.scene
    if cam is None:
        c = bpy.data.cameras.new('cam')
        c.type = 'ORTHO'
        c.ortho_scale = T
        c.clip_end = 50
        co = bpy.data.objects.new('cam', c)
        co.location = (0, 0, z)
        s.collection.objects.link(co)
        s.camera = co
    w, h = (res, res) if np.isscalar(res) else res
    s.render.resolution_x = w
    s.render.resolution_y = h
    s.render.resolution_percentage = 100
    m = data_mat()
    nt = m.node_tree
    em = nt.nodes['EM']
    got = {}
    for mode, src, n in (('col', nt.nodes['COL'].outputs[0], spp), ('nh', nt.nodes['NH'].outputs[0], spp), ('ao', nt.nodes['AO'].outputs[0], max(8, spp // 2))):
        if mode == 'ao':
            nt.nodes['AO'].inputs['Distance'].default_value = ao
        nt.links.new(src, em.inputs[0])
        s.cycles.samples = n
        p = os.path.join(OUT, f'_{os.getpid()}_{mode}.exr')
        s.render.filepath = p
        bpy.ops.render.render(write_still=True)
        im = bpy.data.images.load(p)
        a = np.empty(w * h * 4, np.float32)
        im.pixels.foreach_get(a)
        bpy.data.images.remove(im)
        os.remove(p)
        got[mode] = a.reshape(h, w, 4)
    return got['col'], got['nh'], got['ao']


def save(name, a, q=80, alpha_q=90, lossless=False, size=None):
    """Write an array (row 0 at the bottom) as WebP; values 0..1 as they are."""
    from PIL import Image
    b = (np.clip(a, 0, 1) * 255 + 0.5).astype(np.uint8)[::-1]
    im = Image.fromarray(b, 'RGBA' if b.shape[2] == 4 else 'RGB')
    if size:
        im = im.resize(size if isinstance(size, tuple) else (size, size), Image.LANCZOS)
    p = os.path.join(OUT, name + '.webp')
    im.save(p, quality=q, method=6, alpha_quality=alpha_q, lossless=lossless, exact=True)
    print(name, im.size, os.path.getsize(p) // 1024, 'KB', flush=True)
    return p


def show(name, a):
    from PIL import Image
    b = (np.clip(a, 0, 1) * 255 + 0.5).astype(np.uint8)[::-1]
    Image.fromarray(b[..., :3]).save(os.path.join(OUT, name + '.jpg'), quality=92)


def relight(col, nh, ao, sun=(0.5, 0.45, 0.6)):
    """A quick lit picture of a baked set, to look at."""
    s = np.array(sun) / np.linalg.norm(sun)
    nx, ny = nh[..., 0], nh[..., 1]
    nz = np.sqrt(np.clip(1 - nx * nx - ny * ny, 0.01, 1))
    d = np.clip(nx * s[0] + ny * s[1] + nz * s[2], 0, 1)
    return srgb(col[..., :3] * (d * 1.9 + 0.45)[..., None])
