"""bake_cards.py <fir|pine|leaf> : whole limbs of the scanned trees, seen from above and from the side, baked to an
atlas of cards (colour + alpha; normal x/y, openness, wood), with the bend of each limb fitted to a small grid.
  -> $OUT/<name>_a.png, <name>_n.png, <name>.json      run with Blender's python; needs scipy on PYTHONPATH"""
import sys, os, json
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np
import bake
from limbs import cut
from gltfnp import sub

PH = os.environ.get('PH', '/tmp/claude-0/s/444904958188/scratchpad/ph') + '/'
OUT = os.environ.get('OUT', '/tmp/claude-0/s/444904958188/scratchpad/nature/bake'); os.makedirs(OUT, exist_ok=True)
SPEC = {
    'fir': {'src': 'fir_tree_01', 'parts': ('bark', 'twig', 'trunk_%s', 'twig_diff', 'twig_nor_gl', 'bark_diff', 'bark_nor_gl'), 'size': (4096, 2048), 'dens': 470,
            'pick': [('b', 18), ('b', 35), ('a', 21), ('a', 135), ('a', 108), ('b', 28), ('a', 7), ('c', 17), ('c', 27)], 'scale': 1.0, 'dilate': 1.25, 'level': False},
    'pine': {'src': 'pine_tree_01', 'parts': ('bark', 'twig', 'trunk_%s', 'twig_diff', 'twig_nor_gl', 'bark_diff', 'bark_nor_gl'), 'size': (4096, 2048), 'dens': 470,
             'pick': [('a', 45), ('a', 12), ('a', 34), ('a', 47), ('b', 25), ('b', 0), ('a', 33)], 'scale': 1.0, 'dilate': 1.2, 'level': False},
    'leaf': {'src': 'tree_small_02', 'parts': ('branches', 'leaves', 'trunk', 'leaves_diff', 'leaves_nor_gl', 'branch_diff', 'branch_nor_gl'), 'size': (4096, 2048), 'dens': 640,
             'pick': [('', 8), ('', 10), ('', 14), ('', 18), ('', 12), ('', 28), ('', 16), ('', 27)], 'scale': 1.55, 'dilate': 1.0, 'level': True,
             'wood_tint': (0.62, 0.66, 0.68)},
}
NX, NY = 5, 2      # cells of a top card along and across


def frame(q, level):
    b = q['base']; d = q['tip'] - b
    x = d / np.linalg.norm(d) if level else np.array([d[0], 0, d[2]]) / np.hypot(d[0], d[2])
    y = np.cross([0, 1, 0], x); y = y / np.linalg.norm(y); z = np.cross(x, y)      # x along, y across, z up; right-handed
    M = np.eye(4); M[0, :3] = x; M[1, :3] = y; M[2, :3] = z
    if np.linalg.det(M[:3, :3]) < 0: M[1, :3] *= -1
    M[:3, 3] = -M[:3, :3] @ b
    return M


def pack(sizes, W, H, pad=8):
    """shelf packing, tallest first -> positions or None"""
    o = sorted(range(len(sizes)), key=lambda i: -sizes[i][1]); pos = [None] * len(sizes); x = y = sh = 0
    for i in o:
        w, h = sizes[i][0] + pad, sizes[i][1] + pad
        if x + w > W: x = 0; y += sh; sh = 0
        if y + h > H or w > W: return None
        pos[i] = (x, y); x += w; sh = max(sh, h)
    return pos


def main(name):
    sp = SPEC[name]; src = sp['src']; W, H = sp['size']; k = sp['scale']; pa = sp['parts']; tex = PH + src + '_tex/'
    T_ = lambda n: next(tex + n + '_2k.' + e for e in ('png', 'jpg') if os.path.exists(tex + n + '_2k.' + e))
    limbs = []; cache = {}
    for nd, i in sp['pick']:
        if nd not in cache:
            node = '%s_%sLOD0' % (src, nd + '_' if nd else ''); tr = pa[2] % nd if '%' in pa[2] else pa[2]
            cache.clear(); cache[nd] = cut(PH + '%s_1k/%s.gltf' % (src, src), node, src + '_' + pa[0], src + '_' + pa[1], src + '_' + tr, **({'min_len': 0.3, 'reach': 0.16, 'on_trunk': 0.04} if name == 'leaf' else {'reach': 0.2}))
        B, T, K, L = cache[nd]; q = L[i]; M = frame(q, sp['level']); M[:3] *= k
        wood = sub(B, q['bark']); green = sub(T, q['twig'])
        limbs.append((M, wood, green, q))
    # extents
    info = []
    for M, wood, green, q in limbs:
        P = np.concatenate([wood['P'], green['P']]) @ M[:3, :3].T + M[:3, 3]
        lo = np.percentile(P, 0.05, axis=0) - 0.015; hi = np.percentile(P, 99.95, axis=0) + 0.015; lo[0] = min(lo[0], -0.01)
        info.append((lo, hi, P))
    d = sp['dens']
    while True:
        sizes = []
        for lo, hi, P in info:
            e = hi - lo; sizes += [(int(e[1] * d), int(e[0] * d)), (int(e[2] * d), int(e[0] * d))]
        pos = pack(sizes, W, H)
        if pos: break
        d *= 0.985
    print(name, 'density', round(d), 'px/m')
    A = np.zeros((H, W, 4), np.float32); N = np.zeros((H, W, 4), np.float32); js = []
    for n, ((M, wood, green, q), (lo, hi, P)) in enumerate(zip(limbs, info)):
        bake.reset(); bake.MATS.clear()
        mb = bake.mat('bark', T_(pa[5]), T_(pa[6]), wood=1.0, tint=sp.get('wood_tint')); mt = bake.mat('twig', T_(pa[3]), T_(pa[4]))
        bake.mesh('b', wood, mb, M); bake.mesh('t', green, mt, M)
        c = (lo + hi) / 2; e = hi - lo; card = {}
        for v, (eye, look, right) in enumerate((((c[0], c[1], hi[2] + 1), (0, 0, -1), (1, -1.0)), ((c[0], lo[1] - 1, c[2]), (0, 1, 0), (2, -1.0)))):
            w, h = sizes[n * 2 + v]; R = bake.ortho(eye, look, (1, 0, 0), e[right[0]], e[0]); p = bake.picture(os.path.join(OUT, name + '_tmp.png'), w, h, R)
            a = p['a']; a = np.clip(a * sp['dilate'], 0, 1)
            # the cut at half must cover as much as the soft picture does
            g = 1.0; want = a.mean()
            for _ in range(20):
                have = (a * g > 0.5).mean(); g *= (want / max(have, 1e-4)) ** 0.5
            a = np.clip(a * g, 0, 1)
            x, y = pos[n * 2 + v]
            A[y:y + h, x:x + w, :3] = p['rgb']; A[y:y + h, x:x + w, 3] = a
            m = (p['a'] > 0.02)[..., None]
            N[y:y + h, x:x + w] = np.where(m, np.stack([p['n'][..., 0] * .5 + .5, p['n'][..., 1] * .5 + .5, p['ao'], p['wood']], -1), 0)
            card[v] = [x / W, y / H, (x + w) / W, (y + h) / H]
        # heights of the top card's grid, sideways drift of the side card's
        S = P[np.random.default_rng(1).choice(len(P), min(len(P), 60000), replace=False)]
        gx = np.linspace(lo[0], hi[0], NX + 1); gy = np.linspace(hi[1], lo[1], NY + 1)     # across: left of the picture is +y
        sx, sy = (hi[0] - lo[0]) / NX * 0.6, (hi[1] - lo[1]) / NY * 0.5
        pts = P[:len(wood['P'])]
        def fit(qx, qy, ax):
            r = np.zeros(len(qx))
            for i, (a_, b_) in enumerate(zip(qx, qy)):
                wt = np.exp(-((S[:, 0] - a_) / sx) ** 2 - (0 if b_ is None else ((S[:, 1] - b_) / sy) ** 2)) + 1e-9
                r[i] = (wt * S[:, ax]).sum() / wt.sum()
            return r
        X, Y = np.meshgrid(gx, gy, indexing='ij')
        Z = fit(X.ravel(), Y.ravel(), 2).reshape(NX + 1, NY + 1); Z[0] = 0.0
        D = fit(gx, [None] * len(gx), 1); D[0] = 0.0
        # the wood itself: centre and radius along x
        path = []
        lim = wood['P'] @ M[:3, :3].T + M[:3, 3]; n0 = limb_core(q, wood, M)
        for a_ in np.linspace(0, 0.62, 5):
            xx = a_ * hi[0]; s = n0[np.abs(n0[:, 0] - xx) < hi[0] * 0.07]
            if len(s) < 3: break
            m_ = s.mean(0); r = float(np.sqrt(((s[:, 1:] - m_[1:]) ** 2).sum(1)).mean()); path.append([float(xx), float(m_[1]), float(m_[2]), r])
        # which cells of the grid are empty
        x0, y0 = pos[n * 2]; w, h = sizes[n * 2]; fill = []
        for i in range(NX):
            for j in range(NY):
                r0 = int(h - (i + 1) * h / NX); r1 = int(h - i * h / NX); c0 = int(j * w / NY); c1 = int((j + 1) * w / NY)
                fill.append(float((A[y0 + r0:y0 + r1, x0 + c0:x0 + c1, 3] > 0.5).mean()))
        js.append({'src': sp['pick'][n], 'len': float(hi[0]), 'lo': lo.tolist(), 'hi': hi.tolist(), 'top': card[0], 'side': card[1], 'z': Z.tolist(), 'd': D.tolist(), 'path': path, 'fill': fill,
                   'tris': len(green['F'])})
        print(n, sp['pick'][n], 'len', round(float(hi[0]), 2), 'fill', np.round(fill, 2).tolist(), flush=True)
    mask = A[..., 3]
    A[..., :3] = bake.bleed(A[..., :3], mask); N = np.where(mask[..., None] > 0.02, N, 0); N = bake.bleed(N, (mask > 0.02).astype(np.float32))
    bake.save(os.path.join(OUT, name + '_a.png'), np.concatenate([bake.srgb(A[..., :3]), mask[..., None]], -1)); bake.save(os.path.join(OUT, name + '_n.png'), N)
    json.dump({'dens': d, 'nx': NX, 'ny': NY, 'protos': js}, open(os.path.join(OUT, name + '.json'), 'w'))
    os.remove(os.path.join(OUT, name + '_tmp.png'))


def limb_core(q, wood, M):
    """the points of the limb's own stem (its biggest loose piece), in the card's frame"""
    from gltfnp import parts
    n, l = parts(wood['P'], wood['F']); P = wood['P'] @ M[:3, :3].T + M[:3, 3]
    r = np.array([np.linalg.norm(P[l == i], axis=1).min() - 0.2 * np.ptp(P[l == i][:, 0]) for i in range(n)])
    return P[l == int(r.argmin())]


if __name__ == '__main__':
    for n in sys.argv[1:]: main(n)
