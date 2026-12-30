"""Cut a scanned tree into its primary limbs: every limb with the side shoots, twigs and needles that hang on it."""
import numpy as np
from scipy.spatial import cKDTree
from gltfnp import Gltf, parts, sub


def tri_part(m):
    n, l = parts(m['P'], m['F'])
    return n, l, l[m['F'][:, 0]]


def cut(path, node, bark, twig, trunk, min_len=0.5, reach=0.25, on_trunk=None):
    """on_trunk: limbs are the pieces that start this close to the trunk's surface (for trees that fork);
    otherwise those that start near its middle. Needles further than `reach` from any wood are dropped."""
    g = Gltf(path); pr = g.prims(node)
    B = g.load(pr[bark]); T = g.load(pr[twig]); K = g.load(pr[trunk])
    # the trunk's centre line, by height
    ys = np.linspace(K['P'][:, 1].min(), K['P'][:, 1].max(), 60); cen = []
    for a, b in zip(ys[:-1], ys[1:]):
        s = K['P'][(K['P'][:, 1] >= a) & (K['P'][:, 1] <= b)]
        cen.append(s[:, [0, 2]].mean(0) if len(s) else (cen[-1] if cen else np.zeros(2)))
    cen = np.array(cen); cy = (ys[:-1] + ys[1:]) / 2
    axis = lambda y: np.stack([np.interp(y, cy, cen[:, 0]), np.interp(y, cy, cen[:, 1])], -1)
    n, l, fl = tri_part(B)
    # per part: base = the vertex nearest the trunk's middle, tip = the vertex furthest from the base
    order = np.argsort(l); st = np.searchsorted(l[order], np.arange(n + 1))
    base = np.zeros((n, 3)); tip = np.zeros((n, 3)); bd = np.zeros(n); L = np.zeros(n)
    ktree = cKDTree(K['P']) if on_trunk else None
    for i in range(n):
        p = B['P'][order[st[i]:st[i + 1]]]
        d = ktree.query(p)[0] if on_trunk else np.linalg.norm(p[:, [0, 2]] - axis(p[:, 1]), axis=1); j = d.argmin(); base[i] = p[j]; bd[i] = d[j]
        e = np.linalg.norm(p - p[j], axis=1); k = e.argmax(); tip[i] = p[k]; L[i] = e[k]
    prim = np.where((bd < (on_trunk or 0.32)) & (L > min_len))[0]
    lab = np.full(n, -1); lab[prim] = prim
    # side shoots join the limb nearest to their base; a few rounds, for shoots on shoots
    for _ in range(4):
        done = lab >= 0
        if done.all(): break
        vs = np.where(done[l])[0]; tree = cKDTree(B['P'][vs]); todo = np.where(~done)[0]
        for i in todo:
            p = B['P'][order[st[i]:st[i + 1]]]; d, j = tree.query(p); k = d.argmin()
            if d[k] < 0.06: lab[i] = lab[l[vs[j[k]]]]
    left = np.where(lab < 0)[0]
    tree = cKDTree(B['P'][lab[l] >= 0]); src = np.where(lab[l] >= 0)[0]
    for i in left:
        p = B['P'][order[st[i]:st[i + 1]]]; d, j = tree.query(p); lab[i] = lab[l[src[j[d.argmin()]]]]
    # needles and twigs: by the middle of each loose part
    tn, tl, tfl = tri_part(T)
    c = np.zeros((tn, 3)); cnt = np.bincount(tl, minlength=tn)
    for k in range(3): c[:, k] = np.bincount(tl, T['P'][:, k], tn) / cnt
    d, j = cKDTree(B['P']).query(c)
    tlab = np.where(d < reach, lab[l[j]], -1)
    out = []
    for i in prim:
        out.append({'base': base[i], 'tip': tip[i], 'len': L[i], 'bark': np.where(lab[fl] == i)[0], 'twig': np.where(tlab[tfl] == i)[0], 'axis': axis(base[i][1])})
    return B, T, K, out


if __name__ == '__main__':
    import sys
    B, T, K, L = cut(*sys.argv[1:6])
    print(len(L), 'limbs')
    for q in sorted(L, key=lambda q: q['base'][1]):
        print(q['base'].round(2), 'len', round(q['len'], 2), 'rise', round(float(q['tip'][1] - q['base'][1]), 2), 'bark', len(q['bark']), 'twig', len(q['twig']))
