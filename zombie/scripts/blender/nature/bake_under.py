"""bake_under.py : the pictures for everything knee-high, out of Poly Haven's scanned plants, in one atlas.
Grass clumps, nettles and seed heads are seen from the side; low rosettes from above; fern fronds are cut from their
scan.  -> $OUT/under_a.png, under_n.png, under.json (name -> rect, size in metres)"""
import sys, os, json, glob
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np
from PIL import Image
import bake
from gltfnp import Gltf

PH = os.environ.get('PH', '/tmp/claude-0/s/444904958188/scratchpad/ph') + '/'
OUT = os.environ.get('OUT', '/tmp/claude-0/s/444904958188/scratchpad/nature/bake')
W, H = 4096, 2048
rng = np.random.default_rng(5)


def T_(a, n): return next(PH + '%s_tex/%s_2k.%s' % (a, n, e) for e in ('png', 'jpg') if os.path.exists(PH + '%s_tex/%s_2k.%s' % (a, n, e)))


def with_alpha(a):
    """colour and cut-out of a scan in one file, which is what the bake material reads"""
    p = OUT + '/_%s.png' % a
    if not os.path.exists(p):
        d = Image.open(T_(a, 'Diffuse')).convert('RGB'); m = Image.open(T_(a, 'Alpha')); m = Image.fromarray((np.asarray(m).astype(np.float32) / (65535 if m.mode.startswith('I') else 255) * 255).astype(np.uint8)); d.putalpha(m.resize(d.size)); d.save(p)
    return p


class Src:
    c = {}
    def __new__(cls, a):
        if a not in cls.c:
            g = Gltf(glob.glob(PH + a + '_1k/*.gltf')[0]); d = {}
            for n in g.nodes():
                for m, p in g.prims(n).items(): q = g.load(p); q['P'] = q['P'] - [(q['P'][:, 0].min() + q['P'][:, 0].max()) / 2, 0, (q['P'][:, 2].min() + q['P'][:, 2].max()) / 2]; d[n.replace(a + '_', '').replace('_LOD0', '')] = q
            cls.c[a] = d
        return cls.c[a]


def put(a, n, x, z, s, yaw, lean=0.0, y=0.0):
    m = Src(a)[n]
    if a not in bake.MATS: bake.mat(a, with_alpha(a), T_(a, 'nor_gl'), alpha=True)
    c, d = np.cos(yaw), np.sin(yaw); R = np.array([[c, 0, d], [0, 1, 0], [-d, 0, c]]); t = np.array([[1, 0, 0], [0, np.cos(lean), -np.sin(lean)], [0, np.sin(lean), np.cos(lean)]]); M = np.eye(4); M[:3, :3] = t @ R * s; M[:3, 3] = (x, y, z)
    bake.mesh('p', m, bake.MATS[a][0], M)


def clump(spec, w, depth, n, s0, s1, edge=.6):
    """n scanned clumps in a row w metres wide, smaller at its ends so that a card has no hard sides"""
    for i in range(n):
        a, k = spec[int(rng.integers(len(spec)))]; x = (i + rng.uniform(.2, .8)) / n - .5; f = 1 - (1 - edge) * (abs(x) * 2) ** 2; put(a, k, x * w * .74, rng.uniform(-.5, .5) * depth, rng.uniform(s0, s1) * f, rng.uniform(0, 6.283), rng.normal(0, .08))


G1 = 'grass_medium_01'; G2 = 'grass_medium_02'; BE = 'grass_bermuda_01'
SIDE = {   # name: width, height, builder
    'grass0': (.80, .46, lambda: (clump([(G1, 'large_a'), (G1, 'large_b'), (G1, 'large_c'), (G1, 'mid_a')], .8, .22, 9, 1.5, 2.1), clump([(G1, 'tall_a'), (G1, 'tall_b'), (G2, 'c')], .8, .1, 4, 1.1, 1.5))),
    'grass1': (.80, .60, lambda: (clump([(G2, 'd'), (G2, 'c'), (G2, 'b')], .8, .22, 9, 1.5, 2.2), clump([(G1, 'mid_a'), (G1, 'large_b')], .8, .2, 5, 1.4, 1.8))),
    'grass2': (.80, .78, lambda: (clump([(G2, 'e'), (G2, 'd')], .8, .22, 6, 1.4, 1.9), clump([(G1, 'tall_a'), (G1, 'tall_b'), (G1, 'tall_c')], .8, .2, 7, 1.7, 2.3), clump([(G1, 'mid_a'), (G2, 'b')], .8, .2, 5, 1.5, 2.0))),
    'grass3': (.80, .30, lambda: clump([(G1, 'small_a'), (G1, 'small_b'), (G1, 'mid_c'), (G1, 'mid_b')], .8, .22, 14, 1.2, 1.8)),
    'nettle': (.80, .95, lambda: clump([('nettle_plant', 'medium_a'), ('nettle_plant', 'tall_a'), ('nettle_plant', 'tall_b'), ('nettle_plant', 'medium_b')], .8, .3, 9, 3.4, 4.6)),
}
SO = 'shrub_sorrel_01'
def patch(spec, r, n, s0, s1):
    for i in range(n):
        a, k = spec[int(rng.integers(len(spec)))]; q = np.sqrt((i + .5) / n) * r; t = i * 2.4; put(a, k, q * np.cos(t), q * np.sin(t), rng.uniform(s0, s1), rng.uniform(0, 6.283), 0, rng.uniform(0, .02))
TOP = {
    'sorrel': (.60, lambda: patch([(SO, x) for x in 'abcdef'], .24, 60, 1.5, 2.3)),
    'dock': (.60, lambda: patch([('weed_plant_02', x) for x in 'abcde'], .16, 7, 1.0, 1.6)),
    'dandelion': (.50, lambda: patch([('dandelion_01', x) for x in 'ce'], .10, 4, 1.1, 1.6)),
    'celandine': (.60, lambda: patch([('celandine_01', x) for x in 'abe'], .18, 9, .9, 1.4)),
}


def main():
    A = np.zeros((H, W, 4), np.float32); N = np.zeros((H, W, 4), np.float32); js = {}; px = 1000; x = 0; y = 0; row = 0
    def place(w, h):
        nonlocal x, y, row
        if x + w > W: x = 0; y += row + 8; row = 0
        r = (x, y); x += w + 8; row = max(row, h); assert y + h <= H, 'atlas full'
        return r
    def bakeit(name, w, h, eye, look, up, R_):
        nonlocal A, N
        d = px if name.startswith('grass') else 950; pw, ph = int(w * d), int(h * d); X, Y = place(pw, ph); R = bake.ortho(eye, look, up, w, h); p = bake.picture(OUT + '/under_tmp.png', pw, ph, R, (0, 1, 2)); a = p['a']; g = 1.0; want = a.mean()
        for _ in range(20): g *= (want / max((a * g > .5).mean(), 1e-4)) ** .5
        a = np.clip(a * g, 0, 1); A[Y:Y + ph, X:X + pw, :3] = p['rgb']; A[Y:Y + ph, X:X + pw, 3] = a; N[Y:Y + ph, X:X + pw] = np.stack([p['n'][..., 0] * .5 + .5, p['n'][..., 1] * .5 + .5, p['ao'], p['a'] * 0], -1) * (p['a'] > .02)[..., None]
        js[name] = {'rect': [X / W, Y / H, (X + pw) / W, (Y + ph) / H], 'size': [w, h]}; print(name, pw, ph, 'cover', round(float((a > .5).mean()), 3), flush=True)
    for name, (w, h, f) in SIDE.items():
        bake.reset(); bake.MATS.clear(); f(); bakeit(name, w, h, (0, h / 2, 5), (0, 0, -1), (0, 1, 0), 0)
    for name, (w, f) in TOP.items():
        bake.reset(); bake.MATS.clear(); f(); bakeit(name, w, w, (0, 5, 0), (0, -1, 0), (0, 0, -1), 0)
    # fern fronds: boxes in the scan's own picture (0..1), root at the bottom; every frond is stood upright
    d = np.asarray(Image.open(with_alpha('fern_02'))).astype(np.float32) / 255; nm = np.asarray(Image.open(T_('fern_02', 'nor_gl')).convert('RGB')).astype(np.float32) / 255
    from scipy.ndimage import label, find_objects
    lb, k = label(d[..., 3] > .4); ob = find_objects(lb); size = [(lb[o] == i + 1).sum() for i, o in enumerate(ob)]; best = sorted(range(k), key=lambda i: -size[i])[:5]; n = 0
    for i in best:
        o = ob[i]; m = (lb[o] == i + 1); c = d[o][..., :3]; ph = 900; pw = max(120, int(ph * m.shape[1] / m.shape[0])); 
        if m.shape[0] < m.shape[1]: continue
        rs = lambda a: np.stack([np.asarray(Image.fromarray(a[..., j].astype(np.float32)).resize((pw, ph), Image.LANCZOS)) for j in range(a.shape[-1])], -1)
        c = np.where(c <= .04045, c / 12.92, ((c + .055) / 1.055) ** 2.4); c = rs(bake.bleed(c, m.astype(np.float32))); al = rs((d[o][..., 3] * m)[..., None])[..., 0]; nn = rs(nm[o]); X, Y = place(pw, ph)
        A[Y:Y + ph, X:X + pw, :3] = c; A[Y:Y + ph, X:X + pw, 3] = np.clip(al, 0, 1); rib = np.abs(np.linspace(-1, 1, pw))[None]; N[Y:Y + ph, X:X + pw] = np.stack([nn[..., 0], nn[..., 1], np.broadcast_to(.55 + .45 * np.clip(rib * 3, 0, 1), (ph, pw)), al * 0], -1)
        js['frond%d' % n] = {'rect': [X / W, Y / H, (X + pw) / W, (Y + ph) / H], 'size': [pw / ph, 1.0]}; print('frond', n, pw, ph); n += 1
    mk = A[..., 3]; A[..., :3] = bake.bleed(A[..., :3], mk); N = bake.bleed(N, (mk > .02).astype(np.float32)); N[..., 3] = 0
    bake.save(OUT + '/under_a.png', np.concatenate([bake.srgb(A[..., :3]), mk[..., None]], -1)); bake.save(OUT + '/under_n.png', N); json.dump(js, open(OUT + '/under.json', 'w'))


main()
