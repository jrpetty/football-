# Trees, bushes and rocks.
#   Trees grow by space colonisation: a crown is shaped by hand from a few
#   lumps, filled with points, and the branches grow towards them until every
#   one is reached, thickening as they join. What is written is the skeleton
#   (limbs with radii) and where every leafy spray hangs; the game skins the
#   limbs and lays the cards, near and far copies from the same data.
#   Rocks are sculpted in high detail, then thinned to a game mesh that keeps
#   the sculpt's normals, hollows and moss.
#   python trees.py        -> trees.bin, rocks.bin
import json
import struct
import sys

import numpy as np
from scipy.spatial import cKDTree

from kit import *

TAU = 2 * np.pi
unit = lambda v: v / (np.linalg.norm(v, axis=-1, keepdims=True) + 1e-9)


def crown_points(rng, lumps, m, shell=0.55):
    """Points in a union of ellipsoids (x, y, z, rx, ry, rz), y up, mostly
    in the outer part."""
    L = np.array(lumps, float)
    lo = (L[:, :3] - L[:, 3:]).min(0)
    hi = (L[:, :3] + L[:, 3:]).max(0)
    out = []
    while sum(map(len, out)) < m:
        P = rng.uniform(lo, hi, (m * 3, 3))
        d = np.sqrt((((P[:, None] - L[None, :, :3]) / L[None, :, 3:]) ** 2).sum(-1)).min(1)
        keep = (d < 1) & (rng.random(len(P)) < np.where(d > shell, 1, 0.18))
        out.append(P[keep])
    return np.concatenate(out)[:m], L


def grow(rng, trunk, pts, step=0.2, reach=1.8, kill=0.42, wander=0.12, up=0.12, steps=160, low=0.55):
    nodes = [np.array(p, float) for p in trunk]
    parent = [-1] + list(range(len(trunk) - 1))
    pts = pts.copy()
    first = max(1, int(len(trunk) * low))
    for _ in range(steps):
        if not len(pts):
            break
        N = np.array(nodes)
        t = cKDTree(N[first:])
        d, i = t.query(pts)
        i += first
        alive = d > kill
        pts, d, i = pts[alive], d[alive], i[alive]
        near = d < reach
        if not near.any():
            reach *= 1.4
            if reach > 12:
                break
            continue
        grew = False
        for k in np.unique(i[near]):
            v = unit(pts[near & (i == k)] - N[k]).sum(0)
            v = unit(unit(v) + rng.normal(0, wander, 3) + np.array([0, up, 0]))
            q = N[k] + v * step
            if np.linalg.norm(N - q, axis=1).min() < step * 0.45:
                continue
            nodes.append(q)
            parent.append(int(k))
            grew = True
        if not grew:
            pts = pts[rng.random(len(pts)) > 0.3]
    return np.array(nodes), np.array(parent)


def thicken(parent, tip=0.011, power=2.35, base=None):
    n = len(parent)
    a = np.zeros(n)
    kids = [[] for _ in range(n)]
    for i, p in enumerate(parent):
        if p >= 0:
            kids[p].append(i)
    for i in range(n - 1, -1, -1):
        a[i] = sum(a[k] for k in kids[i]) if kids[i] else tip ** power
    r = a ** (1 / power)
    if base:
        r *= 1 + (base / r[0] - 1) * smooth(0.02, r[0] * 0.8, r)
    return r, kids


def limbs_of(P, r, kids, cut=0.02, tol=0.035):
    """Chains of nodes, each following its thickest child."""
    out = []
    stack = [(0, None)]
    while stack:
        i, frm = stack.pop()
        ch = [frm] if frm is not None else []
        while True:
            ch.append(i)
            k = sorted((q for q in kids[i] if r[q] >= cut), key=lambda q: -r[q])
            for q in k[1:]:
                stack.append((q, i))
            if not k:
                # a last thin point so the end tapers into the leaves
                rest = kids[i]
                if rest:
                    ch.append(max(rest, key=lambda q: r[q]))
                break
            i = k[0]
        if len(ch) > 1:
            X = P[ch].copy()
            R = r[ch].copy()
            if frm is not None:
                R[0] = min(R[0], R[1] * 1.5)
            if len(X) > 3:
                Y = X.copy()
                Y[1:-1] = (X[:-2] + 2 * X[1:-1] + X[2:]) / 4
                X = Y
            out.append(simplify(X, R, tol))
    return out


def simplify(X, R, tol):
    keep = {0, len(X) - 1}

    def cut(a, b):
        if b - a < 2:
            return
        d = X[b] - X[a]
        L = np.linalg.norm(d) + 1e-9
        q = X[a + 1:b] - X[a]
        e = np.linalg.norm(q - (q @ d / L ** 2)[:, None] * d, axis=1)
        k = int(e.argmax())
        if e[k] > tol + R[a + 1 + k] * 0.35:
            keep.add(a + 1 + k)
            cut(a, a + 1 + k)
            cut(a + 1 + k, b)
    cut(0, len(X) - 1)
    k = sorted(keep)
    return np.concatenate([X[k], R[k, None]], 1)


def sky(P, N, size, rng):
    """How much light reaches each spray: rays out of the crown through the
    others, thinning as they pass. 0 dark .. 1 open."""
    D = unit(rng.normal(size=(60, 3)))
    D[:, 1] = np.abs(D[:, 1]) * 1.1 - 0.15
    D = unit(D)
    out = np.zeros(len(P))
    w = 0
    rr = (size * 0.33) ** 2
    for d in D:
        q = P[None] - P[:, None]
        t = q @ d
        e2 = (q ** 2).sum(-1) - t * t
        hit = ((t > 0.12) & (e2 < rr[None])).sum(1)
        k = 0.35 + max(0, d[1])
        out += k * np.exp(-hit * 0.42)
        w += k
    return out / w


def broad(seed, h, trunk_h, lumps, cards, size=(0.95, 1.35), lean=(0.1, 0.05), base=0.2, cut=0.0142, tiles=(0, 1, 2, 3), droop=0.15, pts=900, kill=0.42):
    rng = np.random.default_rng(seed)
    A, L = crown_points(rng, lumps, pts)
    n = int(trunk_h / 0.2) + 1
    t = np.linspace(0, 1, n)
    f = lattice(rng)
    wob = np.stack([f(np.stack([t * 2.2, 0 * t, 0 * t + k], 1)) for k in (0.3, 4.1)], 1) * 0.09 * np.minimum(1, t * 3)[:, None]
    trunk = np.stack([lean[0] * t ** 1.5 + wob[:, 0], -0.12 + (trunk_h + 0.12) * t, lean[1] * t ** 1.5 + wob[:, 1]], 1)
    P, par = grow(rng, trunk, A, kill=kill)
    r, kids = thicken(par, base=base)
    limbs = limbs_of(P, r, kids, cut)
    # sprays: at every tip, then along thin wood, as many as asked for
    tips = [i for i in range(len(P)) if not kids[i]]
    thin = [i for i in range(len(P)) if kids[i] and r[i] < 0.034 and P[i, 1] > trunk_h * 0.7]
    rng.shuffle(thin)
    rng.shuffle(tips)
    at = (tips + thin)[:cards]
    at = np.array(at)
    p = P[at]
    d = unit(p - P[par[at]])
    # which lump it belongs to, and out from the middle of that
    e = (p[:, None] - L[None, :, :3]) / L[None, :, 3:]
    k = (e ** 2).sum(-1).argmin(1)
    outw = unit((p - L[k, :3]) / L[k, 3:] ** 2 + 1e-6)
    mid = (L[:, :3] * L[:, 3:].prod(1)[:, None]).sum(0) / L[:, 3:].prod(1).sum()
    whole = unit(p - mid + np.array([0, 0.4, 0]))
    dirs = unit(d * 0.55 + outw * 0.75 + rng.normal(0, 0.32, p.shape) + np.array([0, 0.12, 0]) - np.array([0, droop, 0]) * rng.random((len(p), 1)) * 2)
    # the leafy face looks up and out
    face = unit(outw * 0.55 + np.array([0, 0.75, 0]) + rng.normal(0, 0.42, p.shape))
    s = rng.uniform(*size, len(p))
    lightn = unit(outw * 0.75 + whole * 0.55 + np.array([0, 0.25, 0]))
    c = p + dirs * s[:, None] * 0.45
    o = sky(c, lightn, s, rng)
    o = np.clip((o - 0.04) / (np.percentile(o, 92) - 0.04), 0, 1)
    tile = rng.choice(tiles, len(p))
    order = np.argsort(-(o + rng.random(len(p)) * 0.9))  # outer sprays first: the far copy takes the head of the list
    C = [dict(p=p[i] - dirs[i] * s[i] * 0.12, d=dirs[i], u=face[i], n=lightn[i], l=s[i], w=s[i], b=rng.uniform(0.04, 0.3), t=int(tile[i]), s=0.42 + 0.60 * o[i]) for i in order]
    return dict(limbs=limbs, cards=C, roots=roots(rng, base, 6))


def roots(rng, base, n, spread=2.9):
    out = []
    a0 = rng.uniform(0, TAU)
    for i in range(n):
        a = a0 + i * TAU / n + rng.normal(0, 0.22)
        L = base * spread * rng.uniform(0.75, 1.25)
        c, s = np.cos(a), np.sin(a)
        q = np.array([[c * base * 0.25, base * 2.6, s * base * 0.25, base * 0.50],
                      [c * base * 0.85, base * 0.9, s * base * 0.85, base * 0.42],
                      [c * L * 0.62, base * 0.12, s * L * 0.62, base * 0.30],
                      [c * L + rng.normal(0, 0.03), -base * 0.32, s * L + rng.normal(0, 0.03), base * 0.12]])
        out.append(q)
    return out


def dead(seed, h, lumps, base=0.21):
    rng = np.random.default_rng(seed)
    A, L = crown_points(rng, lumps, 300, 0.3)
    n = int(h * 0.5 / 0.2)
    t = np.linspace(0, 1, n)
    trunk = np.stack([0.30 * t ** 2 + 0.05 * np.sin(t * 5), -0.12 + h * 0.5 * t, -0.12 * t + 0.05 * np.cos(t * 4)], 1)
    P, par = grow(rng, trunk, A, step=0.2, kill=0.4, wander=0.34, up=0.05, low=0.3)
    r, kids = thicken(par, tip=0.010, power=2.1, base=base)
    limbs = limbs_of(P, r, kids, 0.0135, 0.04)
    # snapped limbs: a few end thick
    for i in rng.choice(np.arange(1, len(limbs)), min(4, len(limbs) - 1), replace=False):
        if len(limbs[i]) > 3:
            limbs[i] = limbs[i][:max(2, len(limbs[i]) // 2)]
            limbs[i][-1, 3] = max(limbs[i][-1, 3], limbs[i][0, 3] * 0.55)
    return dict(limbs=limbs, cards=[], roots=roots(rng, base, 5))


def fir(seed, h, spread=0.27, base=0.19, whorls=17, low=0.13, sparse=0.0, droop=0.35):
    """A conifer: whorls of boughs, long and drooping below, short and rising
    at the top, some lost to wind and shade."""
    rng = np.random.default_rng(seed)
    t = np.linspace(0, 1, 12)
    f = lattice(rng)
    wob = np.stack([f(np.stack([t * 2, 0 * t, 0 * t + k], 1)) for k in (0.3, 4.1)], 1) * 0.05
    T = np.stack([wob[:, 0], -0.12 + (h + 0.02) * t, wob[:, 1], base * (1 - t) ** 0.85 + 0.012], 1)
    limbs = [T]
    cards = []
    y0 = low
    a0 = rng.uniform(0, TAU)
    lopsided = rng.uniform(0, TAU)
    for i in range(whorls):
        k = i / (whorls - 1)
        y = h * (y0 + (0.965 - y0) * k ** 0.94)
        R = h * spread * (1 - k) ** 0.80 * (1 + 0.10 * np.sin(i * 2.1 + seed)) + 0.40
        R *= 0.72 + 0.28 * smooth(0, 0.14, k)
        n = int(round(7.5 - 3.4 * k))
        a0 += 0.9 + rng.normal(0, 0.2)
        for j in range(n):
            a = a0 + j * TAU / n + rng.normal(0, 0.16)
            if rng.random() < sparse * (1.2 - k):
                if k < 0.5 and rng.random() < 0.7:
                    q = R * rng.uniform(0.2, 0.45)
                    cx = np.interp(y, T[:, 1], T[:, 0]); cz = np.interp(y, T[:, 1], T[:, 2])
                    limbs.append(np.array([[cx, y, cz, 0.022], [cx + np.cos(a) * q, y - q * 0.12, cz + np.sin(a) * q, 0.006]]))
                continue
            ln = R * rng.uniform(0.80, 1.16) * (1 + 0.12 * np.cos(a - lopsided))
            yy = y + rng.normal(0, h * 0.010)
            slope = -droop * (1 - k) ** 1.1 + 0.55 * k ** 1.6 + rng.normal(0, 0.06)
            d = unit(np.array([np.cos(a), slope, np.sin(a)]))
            cx = np.interp(yy, T[:, 1], T[:, 0]); cz = np.interp(yy, T[:, 1], T[:, 2])
            p = np.array([cx, yy, cz])
            nrm = unit(np.array([np.cos(a) * 0.85, 0.62, np.sin(a) * 0.85]))
            side = np.array([-np.sin(a), 0, np.cos(a)])
            up = unit(np.cross(side, d)) * -1
            up = up if up[1] > 0 else -up
            roll = rng.normal(0, 0.26)
            u = unit(up * np.cos(roll) + side * np.sin(roll))
            sh = 0.62 + 0.36 * k + rng.normal(0, 0.06)
            W = min(ln * 0.62, 0.95) * rng.uniform(0.9, 1.15) + 0.10
            cards.append(dict(p=p, d=d, u=u, n=nrm, l=ln, w=W, b=-0.10 - 0.10 * (1 - k), t=int(rng.integers(2)), s=sh))
            # a second sheet hanging under it gives the bough its depth
            if ln > 0.55:
                roll2 = rng.choice([-1, 1]) * rng.uniform(0.75, 1.15)
                u2 = unit(up * np.cos(roll2) + side * np.sin(roll2))
                d2 = unit(d + np.array([0, -0.13, 0]) + side * rng.normal(0, 0.12))
                cards.append(dict(p=p, d=d2, u=u2, n=nrm, l=ln * 0.90, w=W * 0.85, b=-0.06, t=int(rng.integers(2)), s=sh * 0.72))
    for j in range(3):  # the leader
        a = j * TAU / 3
        cards.append(dict(p=np.array([T[-1, 0], h * 0.93, T[-1, 2]]), d=unit(np.array([np.cos(a) * 0.12, 1, np.sin(a) * 0.12])), u=np.array([np.cos(a), 0, np.sin(a)]), n=np.array([0, 1.0, 0]), l=h * 0.115, w=0.34, b=0, t=j % 2, s=1.05))
    head = [c for c in cards if c['s'] > 0.5]
    rng.shuffle(head)
    ids = {id(c) for c in head}
    rest = [c for c in cards if id(c) not in ids]
    # the far copy takes the head of this list: the whole top, then the long boughs
    head.sort(key=lambda c: -c['l'] * rng.uniform(0.8, 1.2) - (9 if c['p'][1] > h * 0.62 else 0))
    return dict(limbs=limbs, cards=head + rest, roots=roots(rng, base, 5, 2.4))


def bush(seed, s, n, size=(0.55, 0.85), spreadout=1.0):
    rng = np.random.default_rng(seed)
    C = []
    stems = []
    for i in range(7):
        a = rng.uniform(0, TAU)
        q = rng.uniform(0.25, 0.5) * s
        stems.append(np.array([[np.cos(a) * 0.05, -0.05, np.sin(a) * 0.05, 0.016 * s], [np.cos(a) * q * 0.5, q * 0.8, np.sin(a) * q * 0.5, 0.011 * s], [np.cos(a) * q, q * 1.5, np.sin(a) * q, 0.005 * s]]))
    P, D, U, N, Z = [], [], [], [], []
    for i in range(n):
        u = 1 - (i + 0.5) / n * 1.02
        a = i * 2.39996 + rng.normal(0, 0.25)
        q = np.sqrt(max(0, 1 - u * u))
        o = np.array([q * np.cos(a), u, q * np.sin(a)])
        l = rng.uniform(*size) * s
        lump = 1 + 0.22 * np.sin(a * 2 + seed) + 0.12 * np.sin(a * 3 + seed * 2)
        base = o * np.array([0.42 * spreadout * lump, 0.34, 0.42 * spreadout * lump]) * s * rng.uniform(0.35, 1.0) + np.array([0, 0.16 * s, 0])
        d = unit(o * np.array([1, 0.75, 1]) + np.array([0, 0.45, 0]) + rng.normal(0, 0.25, 3))
        P.append(base); D.append(d); Z.append(l)
        U.append(unit(o * 0.6 + np.array([0, 0.8, 0]) + rng.normal(0, 0.45, 3)))
        N.append(unit(o * np.array([1, 0.9, 1]) + np.array([0, 0.45, 0])))
    P, D, Z = np.array(P), np.array(D), np.array(Z)
    o = sky(P + D * Z[:, None] * 0.5, np.array(N), Z, rng)
    o = np.clip((o - 0.04) / (np.percentile(o, 92) - 0.04), 0, 1)
    for i in np.argsort(-(o + rng.random(n) * 0.8)):
        C.append(dict(p=P[i], d=D[i], u=U[i], n=N[i], l=Z[i], w=Z[i], b=rng.uniform(0.05, 0.3), t=int(rng.integers(4)), s=0.44 + 0.58 * o[i]))
    return dict(limbs=stems, cards=C, roots=[])


TREES = dict(
    # a field oak: wide, heavy limbs, a crown in tiers
    oak=lambda: broad(5, 7.4, 2.3, [(0.2, 5.6, 0.1, 1.9, 1.5, 1.8), (2.0, 4.5, 0.5, 1.5, 1.0, 1.35), (-1.8, 4.7, 0.9, 1.45, 1.05, 1.4), (-0.6, 4.4, -1.9, 1.5, 1.0, 1.3), (0.9, 4.0, 2.0, 1.2, 0.8, 1.1), (1.2, 5.4, -1.3, 1.3, 1.0, 1.2)], 330, base=0.25, lean=(0.25, -0.1)),
    # a taller ash with an egg-shaped crown
    ash=lambda: broad(17, 8.6, 2.6, [(0, 5.2, 0, 1.6, 1.7, 1.55), (0.35, 7.2, -0.1, 1.15, 1.35, 1.1), (1.2, 4.4, 0.5, 1.05, 0.9, 1.0), (-1.15, 4.7, 0.3, 1.0, 1.05, 1.0), (0.0, 4.2, -1.2, 1.1, 0.85, 1.0), (-0.5, 6.4, 0.9, 1.0, 1.0, 0.9)], 310, base=0.215, lean=(-0.15, 0.2), size=(0.9, 1.25)),
    # a round maple
    maple=lambda: broad(29, 6.6, 1.9, [(0, 4.5, 0, 1.9, 1.75, 1.85), (1.3, 3.9, 0.9, 1.2, 1.0, 1.15), (-1.3, 4.0, -0.8, 1.2, 1.05, 1.15), (0.2, 5.6, -0.5, 1.2, 1.0, 1.2), (-0.7, 3.8, 1.4, 1.1, 0.9, 1.0)], 310, base=0.21, lean=(0.05, 0.12), size=(0.9, 1.25)),
    fir0=lambda: fir(11, 8.4, whorls=17),
    fir1=lambda: fir(23, 9.8, spread=0.225, whorls=20, base=0.205, sparse=0.10, low=0.16),
    fir2=lambda: fir(37, 6.6, spread=0.30, whorls=14, base=0.16, low=0.09, droop=0.28),
    snag=lambda: dead(3, 6.4, [(0, 4.8, 0, 1.6, 1.9, 1.5), (0.9, 3.4, -0.5, 1.5, 1.1, 1.3), (-0.8, 2.9, 0.6, 1.4, 0.8, 1.2)]),
    bush0=lambda: bush(3, 1.0, 46),
    bush1=lambda: bush(9, 1.08, 44, spreadout=1.25),
    bush2=lambda: bush(15, 0.8, 38, spreadout=1.1),
)


def pack():
    """trees.bin: a JSON index (length first), then int16 data."""
    idx, data = {}, []
    off = 0
    for k, make in TREES.items():
        t = make()
        L = t['limbs'] + t['roots']
        pts = np.concatenate(L)
        a = np.empty((len(pts), 4), np.int16)
        a[:, :3] = np.round(pts[:, :3] * 2000).clip(-32767, 32767)
        a[:, 3] = np.round(pts[:, 3] * 20000)
        c = np.array([[*(q['p'] * 2000), *(q['d'] * 32000), *(q['u'] * 32000), *(q['n'] * 32000), q['l'] * 8000, q['w'] * 8000, q['b'] * 8000, q['t'], q['s'] * 8000] for q in t['cards']]).reshape(-1, 17)
        c = np.round(c).clip(-32767, 32767).astype(np.int16)
        idx[k] = dict(o=off, limbs=[len(x) for x in t['limbs']], roots=[len(x) for x in t['roots']], cards=len(c))
        data += [a.ravel(), c.ravel()]
        off += a.size + c.size
        hh = max([x[:, 1].max() for x in t['limbs']] + [float((q['p'] + q['d'] * q['l'])[1]) for q in t['cards']])
        print(k, 'limbs', len(t['limbs']), 'pts', len(pts), 'cards', len(c), 'top %.1f' % hh, flush=True)
    j = json.dumps(idx, separators=(',', ':')).encode()
    j += b' ' * (-(len(j) + 4) % 4)
    b = struct.pack('<I', len(j)) + j + np.concatenate(data).tobytes()
    open(os.path.join(OUT, 'trees.bin'), 'wb').write(b)
    print('trees.bin', len(b) // 1024, 'KB')


# ------------------------------------------------------------------ rocks
def rock(seed, size, squash, faces, moss=1.0, cuts=11, strata=0.0):
    """Sculpt: split faces, chipped edges, cracks, then grain; thin it out."""
    rng = np.random.default_rng(seed)
    V, F = ico(7)
    V = V.copy()
    f = lattice(rng)
    N = unit(rng.normal(size=(cuts, 3)))
    N[:, 1] *= 0.8
    N = unit(N)
    D = rng.uniform(0.60, 0.92, cuts)
    # a soft minimum keeps a worn bevel on every edge
    q = np.stack([np.where(V @ n > 0.05, d / np.maximum(V @ n, 0.05), 9) for n, d in zip(N, D)] + [np.ones(len(V))], 1)
    kk = 26
    r = -np.log(np.exp(-kk * q).sum(1)) / kk
    edge = np.sort(q, 1)
    edge = edge[:, 1] - edge[:, 0]
    r += 0.10 * fbm(f, V * 1.3 + 2, 2)
    chip = np.clip(fbm(f, V * 6 + 4, 3), 0, None)
    r -= 0.035 * chip * smooth(0.14, 0.0, edge)
    ridg = 1 - np.abs(fbm(f, V * np.array([2.4, 3.1, 2.4]) + 7, 3)) * 1.6
    crack = smooth(0.90, 1.0, ridg)
    r -= 0.045 * crack
    if strata:
        r += strata * np.sin((V[:, 1] * 9 + fbm(f, V * 1.2, 2) * 1.2) * 2.4)
    r += 0.012 * fbm(f, V * 11 + 1, 4)
    P = V * r[:, None] * np.array([1, squash, rng.uniform(0.8, 0.95)]) * size
    P[:, 1] = np.maximum(P[:, 1], -0.34 * size * squash)
    P[:, 1] += 0.20 * size * squash
    X = P[:, [0, 2, 1]] * np.array([1, -1, 1])  # z up for Blender
    for o in list(bpy.data.objects):
        bpy.data.objects.remove(o)
    hi = mesh('hi', X, F, np.ones((len(X), 3)))
    # occlusion and hollows from the sculpt itself
    me = hi.data
    nrm = np.empty(len(X) * 3, np.float32)
    me.vertices.foreach_get('normal', nrm)
    nrm = nrm.reshape(-1, 3)
    lo = hi.copy()
    lo.data = hi.data.copy()
    bpy.context.scene.collection.objects.link(lo)
    m = lo.modifiers.new('d', 'DECIMATE')
    m.ratio = faces / len(F)
    dg = bpy.context.evaluated_depsgraph_get()
    ev = lo.evaluated_get(dg)
    em = ev.to_mesh()
    em.calc_loop_triangles()
    v = np.empty(len(em.vertices) * 3, np.float32)
    em.vertices.foreach_get('co', v)
    v = v.reshape(-1, 3)
    tr = np.empty(len(em.loop_triangles) * 3, np.int32)
    em.loop_triangles.foreach_get('vertices', tr)
    tr = tr.reshape(-1, 3)
    ev.to_mesh_clear()
    tree = cKDTree(X)
    d, i = tree.query(v, k=10)
    n = unit(nrm[i[:, :4]].mean(1))
    from mathutils.bvhtree import BVHTree
    from mathutils import Vector
    bvh = BVHTree.FromPolygons([Vector(p) for p in X[:, :]], F.tolist())
    rays = unit(rng.normal(size=(48, 3)))
    ao = np.zeros(len(v))
    for a in range(len(v)):
        w = 0
        for dr in rays:
            c = dr @ n[a]
            if c < 0.05:
                continue
            w += c
            hit = bvh.ray_cast(Vector(v[a] + n[a] * 0.02 * size), Vector(dr), size * 1.2)
            below = dr[2] < 0 and (v[a][2] / max(-dr[2], 1e-3)) < size * 1.2
            if hit[0] is None and not below:
                ao[a] += c
        ao[a] /= max(w, 1e-6)
    hollow = crack[i].mean(1)
    mossy = moss * smooth(0.45, 0.9, n[:, 2] + 0.35 * fbm(f, v / size * 2.3 + 3, 3)) * smooth(0.1, 0.5, ao)
    tone = 1 + 0.13 * fbm(f, v / size * 2 + 8, 3)
    tr = tr[:, :]
    return v[:, [0, 2, 1]] * [1, 1, -1], n[:, [0, 2, 1]] * [1, 1, -1], tr, np.clip(ao ** 0.8 * (1 - 0.45 * hollow), 0.12, 1), mossy, np.clip(tone, 0.7, 1.3)


ROCKS = dict(
    big=lambda: rock(4, 0.95, 0.72, 760),
    split=lambda: rock(21, 0.95, 0.82, 700, cuts=8, strata=0.012),
    mid=lambda: rock(8, 0.58, 0.70, 420),
    slab=lambda: rock(33, 0.62, 0.45, 380, cuts=9),
    small=lambda: rock(46, 0.30, 0.72, 170),
)


def packrocks():
    reset()
    idx, data = {}, []
    off = 0
    for k, make in ROCKS.items():
        v, n, t, ao, moss, tone = make()
        a = np.empty((len(v), 9), np.int16)
        a[:, :3] = np.round(v * 16000).clip(-32767, 32767)
        a[:, 3:6] = np.round(n * 32000)
        a[:, 6] = np.round(ao * 32000)
        a[:, 7] = np.round(moss.clip(0, 1) * 32000)
        a[:, 8] = np.round(tone * 16000)
        idx[k] = dict(o=off, v=len(v), t=len(t))
        t = t.astype(np.int16).ravel()
        data += [a.ravel(), t]
        off += a.size + t.size
        print(k, 'verts', len(v), 'tris', len(t) // 3, flush=True)
    j = json.dumps(idx, separators=(',', ':')).encode()
    j += b' ' * (-(len(j) + 4) % 4)
    b = struct.pack('<I', len(j)) + j + np.concatenate(data).tobytes()
    open(os.path.join(OUT, 'rocks.bin'), 'wb').write(b)
    print('rocks.bin', len(b) // 1024, 'KB')


if __name__ == '__main__':
    w = sys.argv[1:] or ['trees', 'rocks']
    if 'trees' in w:
        pack()
    if 'rocks' in w:
        packrocks()
