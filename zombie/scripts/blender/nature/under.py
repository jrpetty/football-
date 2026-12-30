"""under.py : meshes of everything knee-high (under.glb), from the pictures of bake_under.py, the fir limbs and the bark
tiles. Same vertex layout as trees.py. <name>_l0 near, <name>_l1 further off."""
import json, math, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np
import trees
from trees import Mesh, Limbs, LIB, frame, conifer, stick, limb, tube, fir, FULL, mini
from glbw import write
OUT = trees.OUT; A = trees.A; J = json.load(open(OUT + '/under.json')); PAD = .0008


def strip(m, name, spine, right, widths, up, shade, ph, sway=1.0, across=1, fold=0.0, g0=.1):
    """a picture laid along a spine (root first): right = unit vectors across, widths = half widths"""
    u0, v0, u1, v1 = J[name]['rect']; u0 += PAD; u1 -= PAD; n = len(spine); P = []; U = []; N = []; C = []; V = []; I = []; k = across + 1
    T = np.gradient(np.asarray(spine), axis=0); T /= np.linalg.norm(T, axis=1, keepdims=True)
    for i in range(n):
        for j in range(k):
            f = j / across * 2 - 1; nn = np.cross(right[i], T[i]); nn = nn if nn @ up > 0 else -nn; P.append(spine[i] + right[i] * widths[i] * f + nn * fold * abs(f) * widths[i]); t = i / (n - 1); U.append([u0 + (u1 - u0) * (f * .5 + .5), v1 + (v0 - v1) * t])
            N.append(nn * .6 + up * .6 + right[i] * f * .25); C.append([shade(t), g0 + (1 - g0) * t, ph, 1]); V.append([0, sway])
    for i in range(n - 1):
        for j in range(across): a = i * k + j; I += [(a, a + 1, a + k), (a + 1, a + k + 1, a + k)]
    m.add(P, N, U, C, I, V)


def fern(seed, n, L, kinds):
    rng = np.random.default_rng(seed); near, far = Mesh(), Mesh()
    for i in range(n):
        inner = i / n; az = i * 2.4 + rng.normal(0, .25); l = L * rng.uniform(.75, 1.1) * (.72 + .28 * inner); up = np.interp(inner, [0, .5, 1], [.55, .95, 1.3]) + rng.normal(0, .08); droop = rng.uniform(1.1, 1.6) * (1.0 if inner < .7 else .7); k = 'frond%d' % rng.choice(kinds); w = l * J[k]['size'][0] * .5 * 1.12; ph = rng.random()
        def make(m, seg, wide, across, fold):
            s = [np.array([math.cos(az), 0, math.sin(az)]) * .025]; r = []; W = []; a = up; e = np.array([-math.sin(az), 0, math.cos(az)]); tw = rng.normal(0, .15)
            for q in range(seg):
                a_ = up - droop * ((q + .5) / seg) ** 1.35; s.append(s[-1] + l / seg * np.array([math.cos(az) * math.cos(a_), math.sin(a_), math.sin(az) * math.cos(a_)]))
            for q in range(seg + 1): r.append((e + np.array([0, tw * q / seg, 0])) / np.linalg.norm(e + np.array([0, tw * q / seg, 0]))); W.append(w * wide)
            strip(m, k, np.array(s), r, W, np.array([0, 1., 0]), lambda t: .25 + .75 * min(1, t * 1.7), ph, .8, across, fold, .05)
        st = rng.bit_generator.state; make(near, 6, 1, 2, .22)
        if i % 4 != 3 or n < 9: rng.bit_generator.state = st; make(far, 2, 1.25, 1, 0)
    return near, far


def clump(name, n, seed, scale=1.0, lean=.22, segs=2):
    """pictures seen from the side: cards standing round a middle, leaning out"""
    rng = np.random.default_rng(seed); near, far = Mesh(), Mesh(); w, h = np.array(J[name]['size']) * scale
    for i in range(n):
        a = i * math.pi / n + rng.normal(0, .15); r = np.array([math.cos(a), 0, math.sin(a)]); f = np.array([-math.sin(a), 0, math.cos(a)]) * (1 if i % 2 else -1); o = f * w * .10; ph = rng.random()
        def make(m, seg, sc): t = np.linspace(0, 1, seg + 1); sp = [o + np.array([0, h * q * sc, 0]) + f * lean * h * q ** 1.6 for q in t]; strip(m, name, np.array(sp), [r] * (seg + 1), [w * .5 * sc] * (seg + 1), np.array([0, 1., 0]), lambda q: .3 + .7 * min(1, q * 1.6), ph, 1.0, 1, 0, 0)
        make(near, segs, 1.0)
        if i < 2: make(far, 1, 1.12)
    return near, far


def rosette(name, seed, rise, scale=1.0):
    """a picture seen from above, on a low dome that meets the ground at its rim"""
    rng = np.random.default_rng(seed); near, far = Mesh(), Mesh(); w = J[name]['size'][0] * scale; u0, v0, u1, v1 = J[name]['rect']
    for m, k in ((near, 4), (far, 2)):
        g = np.linspace(-1, 1, k + 1); P = []; N = []; U = []; C = []; V = []; I = []
        for i, a in enumerate(g):
            for j, b in enumerate(g):
                d = min(1, math.hypot(a, b)); P.append([a * w / 2, .012 + rise * (1 - d ** 2) + (rng.uniform(-.012, .02) if k == 4 else 0), b * w / 2]); N.append([a * .5, 1, b * .5]); U.append([u0 + (u1 - u0) * (a * .5 + .5), v0 + (v1 - v0) * (b * .5 + .5)]); C.append([.55 + .45 * d, .15, .5, 1]); V.append([0, .2])
        for i in range(k):
            for j in range(k): q = i * (k + 1) + j; I += [(q, q + 1, q + k + 1), (q + 1, q + k + 2, q + k + 1)]
        m.add(P, N, U, C, I, V)
    return near, far


def fallen(seed, l, r):
    """a dead branch lying on the ground"""
    near, far = Mesh(), Mesh(); 
    for m, f, s in ((near, 2, 5), (far, 0, 3)): limb(m, np.random.default_rng(seed), np.array([-l / 2, r * .6, 0]), 0, .0, l, r, f, 1.0, s)
    for m in (near, far):
        for P in m.P: P[:, 1] = np.maximum(P[:, 1] * .45, .004 + .25 * r) - r * .15          # settled
        for V in m.V: V[:, 1] = 0
        for C in m.C: C[:, 1] = 0
    return near, far


def main():
    LIB['fir'] = Limbs('fir'); out = {}
    def add(name, mat, nf): out[name + '_l0'] = (mat, nf[0]); out[name + '_l1'] = (mat, nf[1]); print(name, nf[0].tris, nf[1].tris)
    add('fern0', 'under', fern(1, 17, .92, [0, 1, 2])); add('fern1', 'under', fern(2, 13, .72, [0, 1, 2, 4])); add('fern2', 'under', fern(3, 9, .50, [3, 4]))
    add('nettle', 'under', clump('nettle', 4, 5)); add('tall', 'under', clump('grass2', 4, 6, 1.25, .35))
    for i, (k, r) in enumerate((('sorrel', .07), ('dock', .09), ('dandelion', .05), ('celandine', .09))): add(k, 'under', rosette(k, i, r))
    # a young fir is a grown one's top: built eight metres tall, then shrunk
    small = dict(px=[-.1, 0, .06, .2, .5, .8, 1.0], pr=[.6, .85, 1.0, .92, .62, .30, .08])
    for i, (h, w, r, s) in enumerate(((1.9, 2.5, .62, 81), (1.25, 2.9, .72, 82), (.75, 3.2, .85, 83))):
        n, f, _ = conifer(8.0, .085, s, 'fir', .03, w, r, 5, dict(fir(dead=0, fill=3, big=9, smax=2.6, trunk={'flare': 0, 'base_h': .2, 'lean': .04}), **small)); k = h / 8.0
        for m in (n, f): m.P = [np.asarray(p) * k for p in m.P]
        add('sapling%d' % i, 'fir', (n, f))
    for i, (l, r) in enumerate(((2.6, .040), (1.7, .026), (1.0, .015))): add('branch%d' % i, 'dead', fallen(90 + i, l, r))
    write(A + '/under.glb', out)


main()
