"""Cloth that is folded, rolled, knotted: sheets with painted pattern art, folded by an exact map, then slumped a little."""
from shapes import *


def weave(name, color, pitch=0.0011, scan='rough_linen', size=0.25, stain=None, sat=0.3, rough=0.95, k=0.5, bump=0.0004, blood=None):
    """plain cloth: a scanned weave, recoloured, with a few stains"""
    def fn(g):
        c = phmap(g, scan, size); b = grey(g, c); base = lin(color); col = g.mix(g.ramp(b, 0.05, 0.65), [x * 0.62 for x in base], [min(1, x * 1.18) for x in base]); n = nz(g, 24, 5, 0.62)
        if stain: f = g.ramp(n, 0.52, 0.68); col = g.mix(g.m('MULTIPLY', f, 0.55), col, lin(stain))
        if blood: f = g.ramp(nz(g, 30, 5, 0.6), 0.60, 0.64); col = g.mix(g.m('MULTIPLY', f, 0.85), col, lin(blood))
        return dict(col=col, rough=rough, nrm=phnor(g, scan, size, 0.8), h=nz(g, 60, 4))
    return mk(name, fn, bump=bump, dirt=dict(color='#4a3a26', k=k, dist=0.010, haze=0.35))


def folded_strip(L_, W, n, look_, gap=0.0035, seed=1, slump=0.0015, nu=20):
    """a band folded to and fro in `n` layers of length L_: concertina"""
    C = []; r_ = gap / 2
    for i in range(n):
        z = i * gap; a, b = (-L_ / 2, L_ / 2) if i % 2 == 0 else (L_ / 2, -L_ / 2); C += [(a + (b - a) * t, z) for t in np.linspace(0, 1, 16)]
        if i < n - 1: s = 1 if b > 0 else -1; C += [(b + s * r_ * math.sin(t), z + r_ - r_ * math.cos(t)) for t in np.linspace(0, math.pi, 8)[1:-1]]
    acc = [0.0]
    for i in range(1, len(C)): acc.append(acc[-1] + math.dist(C[i], C[i - 1]))
    m = len(C) - 1
    def f(u, v): i = int(round(v * m)); x, z = C[i]; w = noise.fractal(Vector((x * 30, u * W * 30, seed)), 1.0, 2.0, 3) * slump; k = z / (n * gap + 1e-6); return (x + 0.4 * w + 0.002 * N3(z * 300, seed) , (u - .5) * W + 0.0022 * N3(z * 260, seed + 4, x * 8), z + w * (0.3 + k) + gap)
    o = sheet(f, nu, m, look_, (W, acc[-1])); uv = o.data.uv_layers['src'].data; v0 = min(q.uv.y for q in uv)
    for q in uv: q.uv = (q.uv.x, acc[max(0, min(m, int(round((q.uv.y - v0) / acc[-1] * m))))])
    return o


def roll(r0, r1, w, look_, turns=9, tail=0.05, seed=1, n=26, nv=10):
    """a roll of bandage lying on its side along x, its loose end on the table"""
    m = turns * n; C = []
    for i in range(m + 1): t = i / m; a = t * turns * math.tau; r = r0 + (r1 - r0) * t; C.append((r * math.sin(a), -r * math.cos(a)))
    C += [(tail * t + 0.0, -r1 - 0.0004 + 0.004 * max(0, t - 0.7) ** 2 * 6) for t in np.linspace(0.06, 1, 14)]; k = len(C) - 1
    return sheet(lambda u, v: (lambda q: ((u - .5) * w + 0.0007 * N3(v * 60, seed), -q[0], q[1] + r1 + 0.0004 + 0.0004 * N3(v * 90, u * 3, seed)))(C[int(round(v * k))]), nv, k, look_, (w, turns * math.pi * (r0 + r1)))


def twine_round(P, r, look_, strands=3, n=5):
    """a cord of twisted strands along a path"""
    V = [Vector(p) for p in P]; out = []
    for s in range(strands):
        q = []; acc = 0
        for i, p in enumerate(V):
            d = (V[min(i + 1, len(V) - 1)] - V[max(i - 1, 0)]).normalized(); u = d.orthogonal().normalized(); w = d.cross(u); acc += (p - V[i - 1]).length if i else 0; a = acc / (r * 7) * math.tau + s * math.tau / strands; q.append(p + (u * math.cos(a) + w * math.sin(a)) * r * 0.5)
        out.append(tube(q, r * 0.55, look_, n, caps=False))
    return out
