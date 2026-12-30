# The plant atlases: leafy sprays, conifer boughs and a sheet of grass, weeds
# and litter, modelled leaf by leaf and photographed flat.
#   land_leaf.webp    2 x 2 sprays, stalk at the bottom middle of each cell
#   land_needle.webp  2 boughs side by side, stalk at the bottom middle
#   land_grass.webp   4 x 2 tufts, roots along the bottom edge
#   <name>N.webp      normals (x, y, z)
#   python plants.py [leaf needle grass]
import sys

import numpy as np

from kit import *

TAU = 2 * np.pi


def bez(a, b, c, n):
    t = np.linspace(0, 1, n)[:, None]
    return (1 - t) ** 2 * np.asarray(a, float) + 2 * t * (1 - t) * np.asarray(b, float) + t * t * np.asarray(c, float)


def ortho_basis(d, up):
    """Rotation taking +y to d and +z as near to up as it goes."""
    d = d / np.linalg.norm(d)
    x = np.cross(d, up)
    x /= np.linalg.norm(x) + 1e-9
    z = np.cross(x, d)
    return np.stack([x, d, z], 1)


def bake(name, w, h, scale, spp=40, ao=0.08, ao_k=0.6, q=80, qn=70, floor=0.0, alpha_q=70, boost=1.0):
    col, nh, aom = shoot(scale, (w, h), spp=spp, ao=ao)
    a = np.clip(col[..., 3], 0, 1)
    k = np.maximum(a, 1e-4)[..., None]
    c = col[..., :3] / k
    o = np.clip(aom[..., 0] / k[..., 0], 0, 1)
    c = c * (1 - ao_k * (1 - o))[..., None] * boost
    n = nh[..., :3] / k
    n[..., 2] = np.sqrt(np.clip(1 - n[..., 0] ** 2 - n[..., 1] ** 2, 0.02, 1))
    n = n * 0.5 + 0.5
    # what is cut away takes the colour of what is near, so no halo in the mips
    c, n = spread(a, c), spread(a, n)
    print(name, 'cover %.2f' % (a > 0.45).mean(), 'mean', (srgb(c[a > 0.5]).mean(0) * 255).round())
    show(name + '_look', np.where(a[..., None] > 0.45, srgb(c), 0.32))
    save('land_' + name, np.concatenate([srgb(c), a[..., None]], -1), q=q, alpha_q=alpha_q)
    save('land_' + name + 'N', n, q=qn, size=(w // 2, h // 2))


def spread(a, c):
    """Fill where alpha is low from its surroundings, coarse to fine."""
    w = (a > 0.5).astype(float)
    pyr = [(c * w[..., None], w)]
    while min(pyr[-1][1].shape) > 2:
        p, ww = pyr[-1]
        f = lambda x: (x[0::2, 0::2] + x[1::2, 0::2] + x[0::2, 1::2] + x[1::2, 1::2]) / 4
        pyr.append((f(p), f(ww)))
    out = pyr[-1][0] / np.maximum(pyr[-1][1], 1e-6)[..., None]
    for p, ww in reversed(pyr[:-1]):
        up = out.repeat(2, 0).repeat(2, 1)
        k = np.clip(ww * 4, 0, 1)[..., None]
        out = p / np.maximum(ww, 1e-6)[..., None] * k + up * (1 - k)
    return out


# ------------------------------------------------------------------ leaves
def spray(S, rng, ox, oy, kind, L=0.95, width=0.45, nside=8, leafsize=0.080, cols=(), twig='#6a5842', fill=1.0):
    """One leafy branch end, L long, growing up from (ox, oy)."""
    lib = [leaf(kind, rows=16, cols=8, fold=rng.uniform(0.1, 0.5), curl=rng.uniform(0.05, 0.6), rng=rng) for _ in range(8)]
    main = bez((0, 0, 0), (rng.normal(0, 0.05), L * 0.5, 0.05), (rng.normal(0, 0.06), L * 0.90, 0), 14)
    lines = [(main, 0.011, 0.004)]
    for i in range(nside):
        t = 0.09 + 0.79 * i / max(1, nside - 1)
        p = main[int(t * 13)]
        side = -1 if i % 2 else 1
        a = side * rng.uniform(0.55, 1.1) * (1 - 0.35 * t)
        ln = width * (1.05 - 0.62 * t) * rng.uniform(0.62, 1.12)
        d = np.array([np.sin(a), np.cos(a), rng.normal(0, 0.14)])
        q = bez(p, p + d * ln * 0.55, p + d * ln + np.array([0, ln * 0.18, -0.02]), 9)
        lines.append((q, 0.0065, 0.0028))
        if ln > 0.26:
            for sd in (-1, 1):
                p2 = q[4 if sd > 0 else 5]
                a2 = a + sd * rng.uniform(0.6, 0.9)
                d2 = np.array([np.sin(a2), np.cos(a2), rng.normal(0, 0.12)])
                lines.append((bez(p2, p2 + d2 * ln * 0.25, p2 + d2 * ln * 0.48, 6), 0.004, 0.0022))
    O = np.array([ox, oy, 0])
    tc = lin(twig)
    for P, r0, r1 in lines:
        V, F = tube(P + O, np.linspace(r0, r1, len(P)), 6)
        S.add(V, F, tc * rng.uniform(0.85, 1.15))
    C = [lin(c) for c in cols]
    depth = 0
    for li, (P, r0, r1) in enumerate(lines):
        seg = np.linalg.norm(np.diff(P, axis=0), axis=1).sum()
        n = max(3, int(seg / 0.030 * fill))
        for j in range(n + 1):
            t = (j + 0.5) / (n + 0.5) if li else 0.12 + 0.88 * (j + 0.5) / (n + 0.5)
            t = min(1, t)
            f = t * (len(P) - 1)
            i0 = min(int(f), len(P) - 2)
            p = P[i0] + (P[i0 + 1] - P[i0]) * (f - i0)
            d = P[i0 + 1] - P[i0]
            d /= np.linalg.norm(d)
            side = 1 if j % 2 else -1
            a = side * rng.uniform(0.55, 1.15) if j < n else rng.normal(0, 0.2)
            c, s = np.cos(a), np.sin(a)
            dd = np.array([d[0] * c + d[1] * s, -d[0] * s + d[1] * c, rng.normal(-0.05, 0.28)])
            R = ortho_basis(dd, np.array([rng.normal(0, 0.42), rng.normal(0.1, 0.35), 1]))
            V, F, T = lib[rng.integers(8)]
            sz = leafsize * rng.uniform(0.72, 1.15) * (0.85 + 0.25 * (1 - t))
            col = C[rng.integers(len(C))] * rng.uniform(0.72, 1.3)
            young = smooth(0.8, 1, t) * 0.25
            col = mix(col, col * np.array([1.35, 1.2, 0.8]), young)
            z = 0.012 + 0.05 * rng.random()
            S.add((R @ (V * sz).T).T + p + O + [0, 0, z], F, T * col)


def leafs():
    rng = np.random.default_rng(5)
    reset()
    S = Soup()
    g = ['#4c6a30', '#587636', '#3e5828', '#6c8a44', '#54703a', '#7a9048']
    spray(S, rng, -0.5, -0.99, 'oval', cols=g)
    spray(S, rng, 0.5, -0.99, 'lobed', cols=g, leafsize=0.095, nside=8)
    spray(S, rng, -0.5, 0.01, 'round', cols=g, leafsize=0.072, nside=9, width=0.45)
    spray(S, rng, 0.5, 0.01, 'oval', cols=g, leafsize=0.076, nside=9, width=0.44)
    S.obj('leaves')
    bake('leaf', 1024, 1024, 2.0, ao=0.14, ao_k=0.92, q=80, boost=1.2)


# ------------------------------------------------------------------ needles
def bough(S, rng, ox, L=1.94, W=0.60, cols=()):
    """A fir bough 2 units long, growing up from (ox, -1): a spine, side
    shoots in pairs, side shoots of their own, all furred with needles."""
    O = np.array([ox, -0.98, 0])
    main = bez((0, 0, 0), (rng.normal(0, 0.03), L * 0.5, 0.03), (rng.normal(0, 0.04), L * 0.985, 0), 24)
    shoots = [(main, 0.010, 0.003)]
    n = 19
    for i in range(n):
        t = 0.05 + 0.86 * i / (n - 1)
        for sd in (-1, 1):
            f = t * 23 + rng.uniform(-0.5, 0.5)
            i0 = int(np.clip(f, 0, 22))
            p = main[i0] + (main[i0 + 1] - main[i0]) * np.clip(f - i0, 0, 1)
            env = W * (smooth(-0.12, 0.2, t) * (1.05 - t) ** 0.7 + 0.06) * rng.uniform(0.82, 1.1)
            a = sd * rng.uniform(0.72, 0.98) * (1.08 - 0.3 * t)
            d = np.array([np.sin(a), np.cos(a), rng.normal(0, 0.10)])
            q = bez(p, p + d * env * 0.55, p + d * env + np.array([0, env * 0.16, rng.normal(0, 0.03)]), 9)
            shoots.append((q, 0.0042, 0.002))
            if env > 0.16:
                for k in range(int(env / 0.075)):
                    u = 0.28 + 0.62 * k / max(1, int(env / 0.075))
                    for s2 in (-1, 1):
                        pp = q[int(u * 8)]
                        a2 = a + s2 * rng.uniform(0.6, 0.85)
                        d2 = np.array([np.sin(a2), np.cos(a2), rng.normal(0, 0.12)])
                        ln = env * 0.40 * (1.1 - u)
                        shoots.append((bez(pp, pp + d2 * ln * 0.5, pp + d2 * ln, 5), 0.0028, 0.0016))
    C = [lin(c) for c in cols]
    N, NP, NR, NS, NC = [], [], [], [], []
    for P, r0, r1 in shoots:
        V, F = tube(P + O, np.linspace(r0, r1, len(P)), 5)
        S.add(V, F, lin('#54442e') * rng.uniform(0.8, 1.1))
        seg = np.linalg.norm(np.diff(P, axis=0), axis=1).sum()
        m = int(seg / 0.0046)
        t = np.sort(rng.random(m)) * (len(P) - 1.001)
        i0 = t.astype(int)
        p = P[i0] + (P[i0 + 1] - P[i0]) * (t - i0)[:, None]
        d = P[i0 + 1] - P[i0]
        d /= np.linalg.norm(d, axis=1)[:, None]
        col = C[rng.integers(len(C))] * rng.uniform(0.85, 1.15)
        tip = (t / (len(P) - 1)) ** 4
        for k in range(m):
            sd = rng.choice([-1, 1])
            a = sd * rng.uniform(0.35, 1.0)
            c, s = np.cos(a), np.sin(a)
            dd = np.array([d[k][0] * c + d[k][1] * s, -d[k][0] * s + d[k][1] * c, rng.uniform(-0.35, 0.55)])
            NP.append(p[k] + O)
            NR.append(ortho_basis(dd, np.array([rng.normal(0, 0.5), rng.normal(0, 0.5), 1])))
            NS.append(rng.uniform(0.036, 0.056) * (1 - 0.3 * tip[k]))
            NC.append(col * rng.uniform(0.75, 1.2) * mix(np.ones(3), np.array([1.35, 1.35, 0.85]), tip[k]))
    # a needle: a flat keeled blade
    y = np.linspace(0, 1, 4)
    w = np.array([0.075, 0.095, 0.085, 0.015])
    V = np.concatenate([np.stack([-w, y, 0 * y], 1), np.stack([0 * w, y, 0 * y + 0.03], 1), np.stack([w, y, 0 * y], 1)])
    F = np.array([[a + b * 4, a + 4 + b * 4, a + 5 + b * 4, a + 1 + b * 4] for a in range(3) for b in range(2)])
    S.scatter([(V, F, np.repeat(np.tile(0.8 + 0.3 * y, 3)[:, None], 3, 1))], np.array(NP), np.array(NR), np.array(NS), np.array(NC))


def needles():
    rng = np.random.default_rng(9)
    reset()
    S = Soup()
    g = ['#3f5c34', '#4a6a3a', '#38522f', '#527242']
    bough(S, rng, -0.5, cols=g)
    bough(S, rng, 0.5, W=0.57, cols=g)
    S.obj('needles')
    bake('needle', 1024, 1024, 2.0, ao=0.07, ao_k=0.75, q=78)


# ------------------------------------------------------------------ grass sheet
def blade_up(S, rng, x, y, z, h, lean, w, col, root=0.42, seed=False, curlz=0.1):
    t = np.linspace(0, 1, 9)
    P = np.stack([x + lean * h * t ** 2.1, y + h * t * (1 - 0.16 * abs(lean) * t), z + curlz * h * t ** 2 * rng.normal()], -1)
    ww = w * (1 - t ** 2.4) * (0.7 + 0.6 * np.minimum(1, t * 3)) + 0.0008
    d = np.gradient(P, axis=0)[:, :2]
    d /= np.linalg.norm(d, axis=1)[:, None]
    nx = np.stack([d[:, 1], -d[:, 0], 0 * t], -1)
    tw = rng.normal(0, 0.5) + rng.normal(0, 0.7) * t
    sx = nx * np.cos(tw)[:, None] + np.array([0, 0, 1]) * np.sin(tw)[:, None]
    V = np.concatenate([P - sx * ww[:, None], P + [0, 0, 0.0], P + sx * ww[:, None]])
    V[9:18, 2] -= ww * 0.35
    F = np.array([[a + b * 9, a + 9 + b * 9, a + 10 + b * 9, a + 1 + b * 9] for a in range(8) for b in range(2)])
    k = root + (1 - root) * smooth(0, 0.65, t)
    tint = np.tile(k, 3)[:, None] * mix(np.ones((27, 3)), np.array([1.25, 1.12, 0.8]), np.tile(t ** 3 * 0.8, 3))
    S.add(V, F, tint * col)
    if seed:
        tip = P[-1]
        dd = P[-1] - P[-3]
        dd /= np.linalg.norm(dd)
        for i in range(26):
            u = i / 25
            for sd in (-1, 1):
                a = sd * rng.uniform(0.25, 0.6)
                e = np.array([dd[0] * np.cos(a) + dd[1] * np.sin(a), -dd[0] * np.sin(a) + dd[1] * np.cos(a), rng.normal(0, 0.2)])
                R = ortho_basis(e, np.array([0, 0, 1.0]))
                V2, F2, T2 = leaf('long', rows=4, cols=2, curl=0)
                S.add((R @ (V2 * [1.5, 1, 1] * 0.045 * (1 - 0.6 * u)).T).T + tip - dd * h * 0.03 + dd * u * h * 0.26, F2, lin('#b8a070') * rng.uniform(0.75, 1.15))


def cell(i):
    return -1.5 + (i % 4), (0.0 if i < 4 else -1.0)


def grass():
    rng = np.random.default_rng(17)
    reset()
    S = Soup()
    lush = [lin(c) for c in ('#5f7d34', '#6c8a3a', '#527030', '#7a9444')]
    dry = [lin(c) for c in ('#a3935a', '#b4a266', '#8c8250', '#c0ae78')]

    def tuft(i, n, hmin, hmax, cols, spread=0.30, lean=0.55, w=0.0082, seeds=0, mixdry=0.12):
        cx, cy = cell(i)
        for k in range(n):
            u = rng.normal(0, 0.42)
            u = np.clip(u, -1, 1)
            h = rng.uniform(hmin, hmax) * (1 - 0.35 * abs(u))
            ln = np.clip(u * lean + rng.normal(0, 0.22), -0.75, 0.75)
            x = cx + u * spread
            # keep the tip inside the cell
            if k < seeds:
                ln *= 0.4
            ln = np.clip(ln, (cx - 0.47 - x) / h, (cx + 0.47 - x) / h)
            c = dry if rng.random() < mixdry else cols
            blade_up(S, rng, x, cy + 0.004, rng.normal(0, 0.12), h, ln, w * rng.uniform(0.7, 1.25), c[rng.integers(len(c))] * rng.uniform(0.82, 1.15), seed=k < seeds)

    tuft(0, 120, 0.35, 0.92, lush)
    tuft(1, 135, 0.25, 0.75, lush, spread=0.36, lean=0.7, mixdry=0.2)
    tuft(2, 90, 0.35, 0.72, lush, mixdry=0.4, seeds=16, lean=0.35)
    tuft(3, 110, 0.3, 0.85, dry, mixdry=1)

    # 4: dock: long broad leaves from the root, a rusty seed spike
    cx, cy = cell(4)
    lib = [leaf('long', rows=18, cols=8, fold=0.35, curl=-0.15), leaf('long', rows=18, cols=8, fold=0.2, curl=0.25)]
    for k in range(26):
        a = np.clip(rng.normal(0, 0.62), -1.15, 1.15)
        V, F, T = lib[k % 2]
        L = rng.uniform(0.38, 0.68) * (1 - 0.18 * abs(a))
        R = ortho_basis(np.array([np.sin(a), np.cos(a), rng.normal(0, 0.2)]), np.array([rng.normal(0, 0.6), 0, 1]))
        X = V * [1.15, 1, 1] * L
        X[:, 0] += np.sin(a) * 0.10 * (V[:, 1] ** 2) * L
        k_ = 0.5 + 0.5 * smooth(0, 0.5, V[:, 1])
        S.add((R @ X.T).T + [cx + rng.normal(0, 0.03), cy + 0.005, rng.normal(0, 0.06)], F, T * k_[:, None] * lin(['#55762f', '#648238', '#7a7a34'][k % 3]) * rng.uniform(0.85, 1.15))
    for sx in (-0.05, 0.07):
        P = bez((cx + sx * 0.3, cy, 0.05), (cx + sx, cy + 0.45, 0.07), (cx + sx * 2.2, cy + rng.uniform(0.82, 0.93), 0.05), 14)
        V, F = tube(P, np.linspace(0.007, 0.003, 14), 5)
        S.add(V, F, lin('#7a5a34'))
        for k in range(170):
            t = rng.uniform(0.42, 1)
            p = P[int(t * 13)]
            v, f = ico(1)
            S.add(v * [0.011, 0.012, 0.009] * rng.uniform(0.7, 1.2) + p + rng.normal(0, 0.017 * (1.4 - t), 3), f, lin(['#8a4c2a', '#6e3e24', '#a0623a'][k % 3]))

    # 5: thistle and nettle: upright stems with toothed leaves in pairs
    cx, cy = cell(5)
    for s_ in range(5):
        x0 = cx + (s_ - 2) * 0.12 + rng.normal(0, 0.02)
        H_ = rng.uniform(0.55, 0.9) * (1 - 0.12 * abs(s_ - 2))
        P = bez((x0, cy, 0), (x0 + rng.normal(0, 0.03), cy + H_ * 0.5, 0.02), (x0 + (s_ - 2) * 0.045, cy + H_, 0.02), 16)
        V, F = tube(P, np.linspace(0.008, 0.003, 16), 6)
        S.add(V, F, lin('#5f7238'))
        for k in range(12):
            t = 0.12 + 0.86 * k / 11
            p = P[int(t * 15)]
            for sd in (-1, 1):
                a = sd * rng.uniform(0.95, 1.4) * (1 - 0.35 * t)
                V, F, T = leaf('oval', rows=18, cols=6, fold=0.25, curl=rng.uniform(0.1, 0.6))
                X = V * [0.85, 1, 1]
                tooth = 1 - 0.16 * (np.arange(19) % 2)
                X[:, 0] *= np.repeat(tooth, 7)
                L = 0.19 * (1.05 - 0.6 * t) * rng.uniform(0.85, 1.15)
                R = ortho_basis(np.array([np.sin(a), np.cos(a), rng.normal(0, 0.4)]), np.array([rng.normal(0, 0.5), 0.35, 1]))
                S.add((R @ (X * L).T).T + p, F, T * lin(['#4c6c30', '#5a7a38', '#44622c'][k % 3]) * (0.55 + 0.5 * t) * rng.uniform(0.85, 1.15))

    # 6: a low mat: clover, dandelion, short blades
    tuft(6, 60, 0.12, 0.34, lush, spread=0.42, lean=0.9, w=0.008)
    cx, cy = cell(6)
    for k in range(120):
        x = cx + rng.uniform(-0.42, 0.42)
        h = rng.uniform(0.06, 0.30) * (1 - (abs(x - cx) / 0.5) ** 2 * 0.6)
        P = bez((x * 0.8 + cx * 0.2, cy, 0), (x, cy + h * 0.6, 0.02), (x, cy + h, rng.normal(0.03, 0.06)), 5)
        V, F = tube(P, np.full(5, 0.0025), 4)
        S.add(V, F, lin('#5a7a3a') * 0.7)
        t0 = rng.uniform(0, TAU)
        R = ortho_basis(np.array([rng.normal(0, 0.3), 1, rng.normal(0, 0.4)]), np.array([rng.normal(0, 0.4), 0.8, 1]))
        c = lin(['#4c7a34', '#5c8a40', '#43702f'][k % 3]) * rng.uniform(0.8, 1.15) * (0.6 + h * 1.6)
        for q in range(3):
            V, F, T = leaf('round', rows=6, cols=4, curl=0.15)
            S.add((R @ (rotz(t0 + q * TAU / 3) @ (V * 0.036).T)).T + P[-1], F, T * c)
    for k in range(5):
        x = cx + rng.uniform(-0.3, 0.3)
        h = rng.uniform(0.28, 0.44)
        P = bez((x, cy, 0.03), (x, cy + h * 0.6, 0.06), (x + rng.normal(0, 0.03), cy + h, 0.06), 6)
        V, F = tube(P, np.full(6, 0.004), 5)
        S.add(V, F, lin('#8a9a5a'))
        for q in range(46):
            a = q * 2.399
            r = 0.030 * np.sqrt((q + 1) / 46)
            V, F, T = leaf('long', rows=3, cols=2, curl=0.4)
            R = ortho_basis(np.array([np.cos(a), np.sin(a) * 0.75, 0.55]), np.array([0, 0, 1.0]))
            S.add((R @ (V * [1.6, 1, 1] * 0.026).T).T + P[-1] + [np.cos(a) * r * 0.5, np.sin(a) * r * 0.4, 0.01 + 0.012 * (1 - r / 0.03)], F, lin('#d8a820') * rng.uniform(0.85, 1.1))

    # 7: litter seen from above: leaves, twigs, straw
    cx, cy = cell(7)
    cy += 0.5
    from ground import straw, twigs, pal
    def disc(m, z):
        a, r = rng.uniform(0, TAU, m), 0.44 * np.sqrt(rng.random(m))
        return np.stack([cx + np.cos(a) * r, cy + np.sin(a) * r, rng.uniform(0, z, m)], -1)
    m = 30
    P = disc(m, 0.05)
    R = np.array([ortho_basis(np.array([np.cos(a), np.sin(a), rng.normal(0, 0.15)]), np.array([rng.normal(0, 0.3), rng.normal(0, 0.3), 1])) for a in rng.uniform(0, TAU, m)])
    S.scatter([leaf(k, rows=14, cols=6, fold=rng.uniform(0, 0.5), curl=rng.uniform(-0.3, 0.6)) for k in ('oval', 'lobed', 'round', 'oval', 'lobed')], P, R, rng.uniform(0.045, 0.085, m), pal(rng, m, ['#7a5630', '#8a6a3c', '#604226', '#805630', '#6e5c38'], 0.14))
    m = 7
    P = disc(m, 0.02) * [0.7, 0.7, 1] + [cx * 0.3, cy * 0.3, 0]
    S.scatter(twigs(rng), P, rotz(rng.uniform(0, TAU, m)), np.stack([rng.uniform(0.12, 0.2, m), rng.uniform(0.18, 0.4, m), np.full(m, 0.2)], -1), pal(rng, m, ['#5e4a34', '#75604a'], 0.1))
    m = 45
    P = disc(m, 0.03) * [0.92, 0.92, 1] + [cx * 0.08, cy * 0.08, 0]
    S.scatter(straw(rng), P, rotz(rng.uniform(0, TAU, m)), np.stack([np.full(m, 0.13), rng.uniform(0.06, 0.14, m), np.full(m, 0.1)], -1), pal(rng, m, ['#b89e68', '#a08650', '#8a7244'], 0.1))
    S.obj('grass')
    bake('grass', 2048, 1024, 4.0, ao=0.06, ao_k=0.55, q=76, qn=60)


SETS = dict(leaf=leafs, needle=needles, grass=grass)
if __name__ == '__main__':
    for k in sys.argv[1:] or SETS:
        SETS[k]()
