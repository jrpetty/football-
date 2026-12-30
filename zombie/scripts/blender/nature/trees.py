"""trees.py : grows the game's trees out of the baked limbs (bake_cards.py) and writes trees.glb. y up, metres.
Heights and trunk radii are those of assets/world/veg.json: the collision circles were made from them.
Vertex colour: r openness (0 deep inside the crown), g how far out on its limb (flutter), b a number per limb, a 1 for
leaf cards / 0 for wood. UV2: x moss, y how much the limb swings."""
import json, math, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np
from glbw import Mesh, write

OUT = os.environ.get('OUT', '/tmp/claude-0/s/444904958188/scratchpad/nature/bake')
A = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', '..', 'godot', 'assets', 'nature')
TAU = math.tau


def noise1(rng, n=6, span=1.0):
    a = rng.normal(size=(n, 2)) / np.arange(1, n + 1)[:, None]; return lambda t: sum(a[i, 0] * np.sin((i + 1) * t * TAU / span) + a[i, 1] * np.cos((i + 1) * t * TAU / span) for i in range(n))


class Trunk:
    def __init__(self, H, R, rng, lean=0.012, taper=0.92, top=0.02, flare=0.30, base_h=0.32, broken=False):
        self.H = H; self.R = R; self.top = top; self.taper = taper; self.flare = flare; self.base_h = base_h; self.rng = rng; self.broken = broken
        self.nx = noise1(rng, 4, H * 2.2); self.nz = noise1(rng, 4, H * 2.2); self.amp = lean * H; self.x0 = self.nx(0); self.z0 = self.nz(0)
        k = int(rng.integers(4, 7)); self.lobe = [(rng.uniform(0, TAU), rng.uniform(.5, 1.0), rng.uniform(5, 9)) for _ in range(k)]
        self.wob = [(rng.uniform(0, TAU), rng.uniform(.01, .035), i) for i in range(2, 6)]

    def c(self, y):
        y = np.asarray(y, float); k = np.clip(y / self.H, 0, 1) ** 1.3 * self.amp
        return np.stack([(self.nx(y) - self.x0) * k, y, (self.nz(y) - self.z0) * k], -1)

    def r(self, y):
        y = np.asarray(y, float); t = np.clip((y - 1.0) / (self.H - 1.0), 0, 1)
        return self.R * ((1 - t) ** self.taper * (1 - self.top / self.R) + self.top / self.R) if not self.broken else self.R * (1 - .35 * t)

    def ring(self, y, th):
        r = self.r(y) * np.ones_like(th)
        for ph, a, i in self.wob: r = r * (1 + a * np.sin(i * th + ph + y * .25))
        f = math.exp(-max(y, -.4) / self.base_h); lob = np.zeros_like(th)
        for ph, a, w in self.lobe: lob = np.maximum(lob, a * np.exp(-((np.angle(np.exp(1j * (th - ph)))) ** 2) * w))
        return r * (1 + f * self.flare * (.35 + .9 * lob))

    def mesh(self, m, sides, ys, tile, ao=None, moss=1.0):
        th = np.linspace(0, TAU, sides + 1); nu = max(1, round(TAU * self.R / tile)); P = []; U = []; C = []; V = []
        for y in ys:
            c = self.c(y); r = self.ring(y, th); P.append(np.stack([c[0] + r * np.cos(th), np.full_like(th, y), c[2] + r * np.sin(th)], -1))
            U.append(np.stack([th / TAU * nu, np.full_like(th, -y / tile)], -1)); a = 1.0 if ao is None else ao(y)
            C.append(np.stack([np.full_like(th, a), th * 0, th * 0 + .5, th * 0], -1))
            north = .5 + .5 * np.cos(th + 1.9); V.append(np.stack([np.clip(moss * (1.15 * math.exp(-max(y, 0) / .55) + .75 * north * math.exp(-max(y, 0) / 3.2)), 0, 1), th * 0], -1))
        P = np.array(P); n = len(ys); I = []
        N = normals_grid(P)
        for j in range(n - 1):
            for i in range(sides):
                a = j * (sides + 1) + i; b = a + 1; c_ = a + sides + 1; d = c_ + 1; I += [(a, c_, b), (b, c_, d)]
        m.add(P, N, U, C, I, V)
        return P


def normals_grid(P):
    du = np.roll(P[:, :-1], -1, 1) - np.roll(P[:, :-1], 1, 1); du = np.concatenate([du, du[:, :1]], 1)
    dv = np.gradient(P, axis=0); n = np.cross(dv, du); return n / np.maximum(1e-9, np.linalg.norm(n, axis=2, keepdims=True))


def tube(m, pts, rad, sides, tile, ao, phase, g0=0.0, g1=0.6, moss=0.0, sway=1.0):
    """a bent stick through pts"""
    pts = np.asarray(pts, float); n = len(pts); T = np.gradient(pts, axis=0); T /= np.maximum(1e-9, np.linalg.norm(T, axis=1, keepdims=True))
    ref = np.array([0, 1, 0.]) if abs(T[0][1]) < .9 else np.array([1., 0, 0]); P = []; N = []; U = []; C = []; V = []
    th = np.linspace(0, TAU, sides + 1); L = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(pts, axis=0), axis=1))]); nu = max(1, round(TAU * rad[0] / tile))
    for i in range(n):
        a = np.cross(T[i], ref); a /= np.linalg.norm(a); b = np.cross(T[i], a); d = np.cos(th)[:, None] * a + np.sin(th)[:, None] * b
        P.append(pts[i] + d * rad[i]); N.append(d); U.append(np.stack([th / TAU * nu, np.full_like(th, L[i] / tile)], -1)); t = i / max(1, n - 1)
        C.append(np.stack([np.full_like(th, ao(pts[i]) if callable(ao) else ao), np.full_like(th, g0 + (g1 - g0) * t), np.full_like(th, phase), th * 0], -1)); V.append(np.stack([np.clip(d[:, 1], 0, 1) * moss, np.full_like(th, sway)], -1))
    I = []
    for j in range(n - 1):
        for i in range(sides): a = j * (sides + 1) + i; b = a + 1; c = a + sides + 1; e = c + 1; I += [(a, b, c), (b, e, c)]
    m.add(P, N, U, C, I, V)


class Limbs:
    def __init__(self, name):
        d = json.load(open(os.path.join(OUT, name + '.json'))); self.p = d['protos']; self.nx = d['nx']; self.ny = d['ny']

    def cards(self, m, k, X, base, s, shade, phase, cx=5, cy=2, sx=5, side=True, top=True, sway=1.0, widen=1.0):
        """limb number k, its frame X (rows: along, across, up), its foot at base, scaled by s"""
        p = self.p[k]; lo, hi = np.array(p['lo']), np.array(p['hi']); Z = np.array(p['z']); D = np.array(p['d']); gx = np.linspace(0, self.nx, cx + 1); gy = np.linspace(0, self.ny, cy + 1)
        put = lambda q: base + (q * s) @ X
        if top:
            u0, v0, u1, v1 = p['top']; P = []; U = []; T = []
            for a in gx:
                for b in gy:
                    z = bil(Z, a, b); P.append([lo[0] + (hi[0] - lo[0]) * a / self.nx, (hi[1] + (lo[1] - hi[1]) * b / self.ny) * widen, z]); U.append([u0 + (u1 - u0) * b / self.ny, v1 + (v0 - v1) * a / self.nx]); T.append(a / self.nx)
            I = []
            for i in range(cx):
                for j in range(cy):
                    f = [p['fill'][ii * self.ny + jj] for ii in range(self.nx) for jj in range(self.ny) if gx[i] <= ii + .5 <= gx[i + 1] and gy[j] <= jj + .5 <= gy[j + 1]]
                    if f and max(f) < .012: continue
                    a = i * (cy + 1) + j; I += [(a, a + 1, a + cy + 1), (a + 1, a + cy + 2, a + cy + 1)]
            P = put(np.array(P)); C, N, V = shade(P, np.array(T), phase, X[2], sway); m.add(P, N, U, C, I, V)
        if side:
            u0, v0, u1, v1 = p['side']; P = []; U = []; T = []; gx = np.linspace(0, self.nx, sx + 1)
            for a in gx:
                y = np.interp(a, range(self.nx + 1), D)
                for b in (0, 1): P.append([lo[0] + (hi[0] - lo[0]) * a / self.nx, y, hi[2] + (lo[2] - hi[2]) * b]); U.append([u0 + (u1 - u0) * b, v1 + (v0 - v1) * a / self.nx]); T.append(a / self.nx)
            I = []
            for i in range(sx): a = i * 2; I += [(a, a + 1, a + 2), (a + 1, a + 3, a + 2)]
            P = put(np.array(P)); C, N, V = shade(P, np.array(T), phase, X[1], sway); m.add(P, N, U, C, I, V)

    def wood(self, m, k, X, base, s, ao, phase, sides=4, tile=1.0):
        p = np.array(self.p[k]['path'])
        if len(p) < 3: return
        tube(m, base + (p[:, :3] * s) @ X, np.maximum(p[:, 3] * s * 1.05, .006), sides, tile, ao, phase, 0, .6)


def bil(Z, a, b):
    i = min(int(a), Z.shape[0] - 2); j = min(int(b), Z.shape[1] - 2); u = a - i; v = b - j
    return Z[i, j] * (1 - u) * (1 - v) + Z[i + 1, j] * u * (1 - v) + Z[i, j + 1] * (1 - u) * v + Z[i + 1, j + 1] * u * v


def frame(az, pitch, roll=0.0):
    f = np.array([math.cos(az) * math.cos(pitch), math.sin(pitch), math.sin(az) * math.cos(pitch)]); y = np.cross([0, 1, 0.], f); y /= np.linalg.norm(y); z = np.cross(f, y)
    c, s = math.cos(roll), math.sin(roll); return np.array([f, y * c + z * s, z * c - y * s])


def shader(trunk, crown, y0, y1, dark=.30):
    """openness and shading normals: a crown lit as one body, darker towards its middle and underside"""
    def f(P, t, phase, up, sway):
        c = trunk.c(P[:, 1]); o = P - c; o[:, 1] = 0; d = np.linalg.norm(o, axis=1); R = np.maximum(.25, crown(np.clip(P[:, 1], y0, y1))); k = np.clip(d / R, 0, 1.15)
        ao = dark + (1 - dark) * np.clip((k - .08) / .8, 0, 1) ** 1.1; h = np.clip((P[:, 1] - y0) / (y1 - y0), 0, 1); ao = ao * (.72 + .28 * h)
        o = o / np.maximum(1e-3, d)[:, None]; n = o * .75 + np.array([0, .55, 0]) + up * (.55 if up[1] > .3 else 0)
        z = np.zeros(len(P)); return np.stack([ao, np.clip(t, 0, 1), z + phase, z + 1], -1), n, np.stack([z, z + sway], -1)
    return f


def conifer(H, R, seed, kind, y0f, reach, whorl, per, style):
    """returns (near mesh, far mesh)"""
    rng = np.random.default_rng(seed); L = LIB[kind]; T = Trunk(H, R, rng, **style.get('trunk', {})); y0 = H * y0f
    crown = lambda y: reach * np.interp((np.asarray(y) - y0) / (H - y0), style['px'], style['pr'])
    sh = shader(T, crown, y0 - 1.0, H, style.get('dark', .30)); woodao = lambda q: float(np.interp((q[1] - y0) / (H - y0), [-.12, .05, 1], [.95, .42, .5]))
    near, far = Mesh(), Mesh(); tile = style.get('tile', 1.0)
    ys = np.concatenate([[-.7, -.15, .12, .35, .7, 1.2, 2.2], np.linspace(3.6, H - .15, 9)]) if H > 6 else np.concatenate([[-.15, .05], np.linspace(.2, H - .04, 6)]); T.mesh(near, 18 if H > 6 else 6, ys, tile, lambda y: woodao((0, y, 0)))
    T.mesh(far, 7 if H > 6 else 4, [-.6, .1, .6, 2.5, H * .4, H * .7, H - .2] if H > 6 else [-.1, H * .5, H - .04], tile, lambda y: woodao((0, y, 0)))
    y = y0; az = rng.uniform(0, TAU); n = 0
    while y < H - .35:
        t = (y - y0) / (H - y0); step = whorl * (1 - .55 * t) * rng.uniform(.75, 1.25); cnt = max(3, int(round(per * (1 - .25 * t) + rng.uniform(-.8, .8)))); az += rng.uniform(.3, .9)
        for i in range(cnt):
            yy = y + rng.uniform(-.35, .35) * step; a = az + i * TAU / cnt + rng.normal(0, .22); want = float(crown(yy)) * rng.uniform(.72, 1.12)
            if yy > H - .3 or want < .12 or rng.random() < style.get('gap', 0) * (1 - t): continue
            k = int(rng.choice(style['low'] if t < .12 and 'low' in style else style['use'])); p = L.p[k]; s = want / p['len'] / max(.75, math.cos(p_rise(p)))
            s = float(np.clip(s, .16, style.get('smax', 1.7)))
            pitch = np.interp(t, [0, .35, .8, 1], style['pitch']) + rng.normal(0, .10) - p_rise(p) * style.get('level', .75); X = frame(a, pitch, rng.normal(0, .22))
            ry = float(T.r(yy)); base = T.c(yy) + X[0] * 0 + np.array([math.cos(a), 0, math.sin(a)]) * ry * .55; ph = rng.random(); n += 1
            big = s > style.get('big', .62)
            L.cards(near, k, X, base, s, sh, ph, 5 if big else 2, 2 if big else 1, 5 if big else 2)
            if big: L.wood(near, k, X, base, s, woodao, ph, 4 if s > .9 else 3, tile)
            L.cards(far, k, X, base, s * 1.08, sh, ph, 2, 1, 1, widen=1.18)
        # short limbs between the whorls hide the stem, as they do on a real tree
        for i in range(style.get('fill', 4)):
            yy = y + rng.uniform(0, 1) * step; want = float(crown(yy)) * rng.uniform(.38, .78)
            if yy > H - .6 or want < .3: continue
            k = int(rng.choice(style['use'])); s = want / L.p[k]['len']; a = rng.uniform(0, TAU); X = frame(a, np.interp(t, [0, .35, .8, 1], style['pitch']) + rng.normal(.1, .25) - p_rise(L.p[k]) * .6, rng.normal(0, .5)); ph = rng.random()
            b = T.c(yy) + np.array([math.cos(a), 0, math.sin(a)]) * float(T.r(yy)) * .5; L.cards(near, k, X, b, s, sh, ph, 2, 1, 1, side=i == 0)
            if i % 2 == 0: L.cards(far, k, X, b, s * 1.3, sh, ph, 1, 1, 1, side=i % 4 == 0, widen=1.25)
        y += step
    # the leader
    for i in range(3):
        k = int(style['use'][i % len(style['use'])]); L.cards(near, k, frame(i * 2.1, 1.35), T.c(H - .9), .42 * min(1.4, reach / 2.6), sh, .5, 2, 1, 2); L.cards(far, k, frame(i * 2.1, 1.35), T.c(H - .9), .42 * min(1.4, reach / 2.6), sh, .5, 1, 1, 1)
    # dead stubs and snags under the crown
    for i in range(style.get('dead', 14)):
        yy = rng.uniform(1.6, y0 + 1.2) if y0 > 2.5 else rng.uniform(.8, y0 + 1.5); a = rng.uniform(0, TAU); l = rng.uniform(.25, 1.3) * min(1, R / .32); r0 = rng.uniform(.012, .026)
        stick(near, rng, T.c(yy) + np.array([math.cos(a), 0, math.sin(a)]) * T.r(yy) * .85, a, rng.uniform(-.25, .35), l, r0, .8, tile)
    return near, far, n


def mini(H, R, seed, kind, y0f, reach, n, style):
    """what a far tree's shadow is cast with: a stick and a few dozen big flat limbs"""
    rng = np.random.default_rng(seed); L = LIB[kind]; T = Trunk(H, R, rng); y0 = H * y0f; m = Mesh(); crown = lambda y: reach * np.interp((np.asarray(y) - y0) / (H - y0), style['px'], style['pr'])
    sh = shader(T, crown, y0 - 1, H); T.mesh(m, 5, [-.4, .5, H * .5, H - .3], 1.0)
    for i in range(n):
        t = ((i + rng.random()) / n) ** 1.35; y = y0 + (H - y0) * t * .97; want = float(crown(y)) * rng.uniform(.8, 1.1); k = int(rng.choice(style['use'])); p = L.p[k]; s = max(.3, want / p['len'] / .85); a = i * 2.4 + rng.normal(0, .3)
        X = frame(a, np.interp(t, [0, .35, .8, 1], style['pitch']) - p_rise(p) * .7, rng.normal(0, .2)); L.cards(m, k, X, T.c(y), s * 1.05, sh, .5, 1, 1, 1, side=i % 3 == 0, widen=1.15)
    return m


def p_rise(p):
    z = np.array(p['z']); return math.atan2(float(z[-2:].mean()), p['len'] * .9)


def stick(m, rng, b, az, pitch, l, r0, ao, tile, sides=3, forks=1, moss=.35):
    d = frame(az, pitch)[0]; n = 4; q = [np.array(b, float)]
    for i in range(n - 1): d = d + rng.normal(0, .16, 3); d /= np.linalg.norm(d); q.append(q[-1] + d * l / (n - 1))
    tube(m, q, np.linspace(r0, r0 * .22, n), sides, tile, ao, .5, 0, .15, moss, .3)
    if forks and l > .5:
        i = int(rng.integers(1, 3)); stick(m, rng, q[i], az + rng.choice([-1, 1]) * rng.uniform(.5, 1.0), pitch + rng.normal(0, .3), l * .5, r0 * .55, ao, tile, sides, 0, moss)


def broadleaf(H, R, seed, reach, y0f, size, style):
    rng = np.random.default_rng(seed); L = LIB['leaf']; T = Trunk(H * .93, R, rng, lean=.03, taper=.75, top=.03, flare=.22, base_h=.22); y0 = H * y0f; near, far = Mesh(), Mesh(); tile = style['tile']
    crown = lambda y: reach * np.interp((np.asarray(y) - y0) / (H - y0), [0, .15, .4, .7, .92, 1.06], [.35, .75, 1.0, .82, .45, .15])
    def sh(P, t, phase, up, sway):
        c = T.c(np.clip(P[:, 1], 0, H)); mid = c.copy(); mid[:, 1] = y0 + (H - y0) * .42; o = P - mid; e = np.stack([o[:, 0] / reach, o[:, 1] / ((H - y0) * .58), o[:, 2] / reach], -1); d = np.linalg.norm(e, axis=1)
        ao = .34 + .66 * np.clip((d - .15) / .75, 0, 1); ao = ao * (.78 + .22 * np.clip((P[:, 1] - y0) / (H - y0), 0, 1)); n = e / np.maximum(1e-3, d)[:, None] + np.array([0, .35, 0]) + up * .35
        z = np.zeros(len(P)); return np.stack([ao, .35 + .65 * np.clip(t, 0, 1), z + phase, z + 1], -1), n, np.stack([z, z + sway], -1)
    wao = lambda q: float(np.interp((q[1] - y0) / (H - y0), [-.1, .1, 1], [1.0, .7, .8]))
    T.mesh(near, 14, np.concatenate([[-.6, -.12, .1, .3, .6, 1.1, 2.0], np.linspace(3, H * .92, 8)]), tile, lambda y: wao((0, y, 0)), .8); T.mesh(far, 6, [-.5, .1, .5, 2, H * .4, H * .65, H * .92], tile, lambda y: wao((0, y, 0)), .8)
    n = 0; prim = style['limbs']; az = rng.uniform(0, TAU)
    def cluster(p, d, s, near_too=True):
        nonlocal n
        k = int(rng.choice(style['use'])); a = math.atan2(d[2], d[0]) + rng.normal(0, .3); pi = math.asin(np.clip(d[1], -.95, .95)) * .7 + rng.normal(0, .25); X = frame(a, pi, rng.uniform(-.6, .6)); ph = rng.random(); n += 1
        s = s * rng.uniform(.8, 1.2); b = p - X[0] * s * .25
        L.cards(near, k, X, b, s, sh, ph, 2, 2, 2); L.cards(far, k, X, b, s * 1.12, sh, ph, 1, 1, 1, side=n % 2 == 0)
    for i in range(prim):
        f = (i + rng.uniform(.2, .8)) / prim; yy = y0 * .92 + (H * .88 - y0) * f; az += 2.4 + rng.normal(0, .3); up = np.interp(f, [0, 1], [.55, 1.15]) + rng.normal(0, .1); l = float(crown(yy + .5)) * rng.uniform(.8, 1.05) / max(.5, math.cos(up)) * .8
        b = T.c(yy); d = frame(az, up)[0]; q = [b]; nn = 5
        for j in range(nn - 1): d = d + rng.normal(0, .10, 3) + np.array([0, .03, 0]); d /= np.linalg.norm(d); q.append(q[-1] + d * l / (nn - 1))
        q = np.array(q); r0 = max(.02, float(T.r(yy)) * .5); ph = rng.random(); tube(near, q, np.linspace(r0, r0 * .25, nn), 5, tile, wao, ph, 0, .35); tube(far, q[::2], np.linspace(r0, r0 * .3, 3), 3, tile, wao, ph, 0, .35)
        cluster(q[-1], d, size)
        for j in range(style['sub']):
            t = rng.uniform(.3, .95); i0 = min(nn - 2, int(t * (nn - 1))); p = q[i0] + (q[i0 + 1] - q[i0]) * (t * (nn - 1) - i0); dd = d + rng.normal(0, .75, 3); dd[1] = abs(dd[1]) * .8; dd /= np.linalg.norm(dd); l2 = l * rng.uniform(.22, .42)
            e = p + dd * l2; mid = (p + e) / 2 + rng.normal(0, .05, 3); tube(near, [p, mid, e], [r0 * .35, r0 * .25, r0 * .1], 3, tile, wao, ph, .1, .5); cluster(e, dd, size * .9); cluster(mid, dd, size * .7)
    cluster(T.c(H * .92), np.array([.2, .9, .1]), size); cluster(T.c(H * .92), np.array([-.5, .8, -.3]), size)
    return near, far, n


def snag(H, R, seed, broken):
    rng = np.random.default_rng(seed); T = Trunk(H, R, rng, lean=.02, taper=.8, top=.04, flare=.3, broken=broken); near, far = Mesh(), Mesh(); tile = 1.0
    ys = [-.7, -.15, .12, .35, .7, 1.2, 2.2] + list(np.linspace(3.2, H * (.96 if broken else 1) - .1, 8)); P = T.mesh(near, 16, ys, tile, lambda y: 1.0, 1.2); T.mesh(far, 7, [-.6, .1, .6, 2.5, H * .5, H * .75, H * .98], tile, lambda y: 1.0, 1.2)
    if broken:      # a splintered top: the bark torn off at different heights, pale wood inside
        th = np.linspace(0, TAU, 17); r = float(T.r(ys[-1])); c = T.c(ys[-1]); up = rng.uniform(.05, .9, 17) * (np.sin(th * 1.5 + 1) * .4 + .7); up[-1] = up[0]; a = np.stack([c[0] + r * np.cos(th), np.full(17, ys[-1]), c[2] + r * np.sin(th)], -1); b = a * 1.0; b[:, 1] += up; b[:, [0, 2]] = c[[0, 2]] + (b[:, [0, 2]] - c[[0, 2]]) * .82
        inn = a * 1.0; inn[:, [0, 2]] = c[[0, 2]] + (inn[:, [0, 2]] - c[[0, 2]]) * .45; inn[:, 1] += rng.uniform(0, .25, 17); mid = np.repeat(c[None] + np.array([[0, .02, 0]]), 17, 0)
        Q = np.array([a, b, inn, mid]); N = np.stack([np.cos(th), th * 0 + .3, np.sin(th)], -1); I = []
        for j in range(3):
            for i in range(16): e = j * 17 + i; I += [(e, e + 17, e + 1), (e + 1, e + 17, e + 18)]
        near.add(Q, np.array([N, N, -N + [0, 1, 0], N * 0 + [0, 1, 0]]), np.stack([np.tile(th / TAU * 2, 4), Q[..., 1].ravel() / tile], -1), np.tile([.8, 0, .5, 0], (68, 1)), I); far.add(Q[:2], np.array([N, N]), np.stack([np.tile(th / TAU * 2, 2), Q[:2, :, 1].ravel()], -1), np.tile([.8, 0, .5, 0], (34, 1)), I[:32])
    n = 7 if broken else 26
    for i in range(n):
        f = (i + rng.random()) / n; yy = H * ((.35 + .55 * f) if broken else (.22 + .75 * f)); a = i * 2.4 + rng.normal(0, .4); l = rng.uniform(.3, 1.2) if broken else np.interp(f, [0, .3, 1], [1.6, 2.6, .6]) * rng.uniform(.35, 1.1)
        b = T.c(yy); r0 = float(T.r(yy)) * rng.uniform(.18, .3); st = np.random.default_rng(seed * 100 + i); pi = rng.uniform(-.1, .6)
        limb(near, st, b, a, pi, l + float(T.r(yy)), r0, 0 if broken else 2, tile); st = np.random.default_rng(seed * 100 + i); limb(far, st, b, a, pi, l + float(T.r(yy)), r0 * 1.2, 0, tile, 3)
    return near, far, n


def limb(m, rng, b, az, pitch, l, r0, forks, tile, sides=5):
    d = frame(az, pitch)[0]; n = 5; q = [np.array(b, float)]
    for i in range(n - 1): d = d + rng.normal(0, .18, 3); d /= np.linalg.norm(d); q.append(q[-1] + d * l / (n - 1))
    tube(m, q, np.linspace(r0, r0 * .3, n), sides, tile, .95, .5, 0, .2, .7, .4)
    for f in range(forks):
        i = int(rng.integers(1, n - 1)); limb(m, rng, q[i], az + (1 if f % 2 else -1) * rng.uniform(.45, 1.1), pitch + rng.normal(.1, .3), l * rng.uniform(.35, .6), r0 * .5, forks - 1, tile, max(3, sides - 1))


def bush(seed, r, h, n, kind, size):
    rng = np.random.default_rng(seed); near, far = Mesh(), Mesh(); L = LIB[kind]
    def sh(P, t, phase, up, sway):
        o = np.stack([P[:, 0] / r, P[:, 1] / h, P[:, 2] / r], -1); d = np.linalg.norm(o, axis=1); ao = .32 + .68 * np.clip((d - .25) / .7, 0, 1); z = np.zeros(len(P)); return np.stack([ao, .3 + .7 * t, z + phase, z + 1], -1), o / np.maximum(.01, d)[:, None] + [0, .4, 0] + up * .3, np.stack([z, z + sway], -1)
    for i in range(n):
        f = i / n; a = i * 2.4 + rng.normal(0, .3); e = math.asin(min(.98, .05 + f)) ; d = frame(a, e)[0]; tip = np.array([d[0] * r, d[1] * h, d[2] * r]) * rng.uniform(.75, 1.02); b = np.array([rng.normal(0, .12), -.03, rng.normal(0, .12)]); k = int(rng.choice(len(L.p))); v = tip - b; l = np.linalg.norm(v); v /= l; s = size * rng.uniform(.8, 1.2)
        X = frame(math.atan2(v[2], v[0]), math.asin(np.clip(v[1], -.99, .99)), rng.uniform(-.7, .7)); foot = tip - X[0] * s * L.p[k]['len'] * .95; ph = rng.random()
        tube(near, [b, b + (foot - b) * .5 + [0, .05, 0], foot + X[0] * .1], [.014, .011, .007], 3, 1.0, .5, ph, 0, .3); L.cards(near, k, X, foot, s, sh, ph, 2, 2, 2)
        L.cards(far, k, X, foot, s * 1.1, sh, ph, 1, 1, 1, side=i % 2 == 0)
    return near, far, n


LIB = {}
FULL = {'px': [-.1, 0, .06, .2, .5, .8, 1.0], 'pr': [.5, .72, 1.0, .97, .62, .28, .05]}
HIGH = {'px': [-.1, 0, .10, .3, .55, .8, 1.0], 'pr': [.25, .45, .85, 1.0, .74, .38, .06]}

fir = lambda **k: dict({'use': [0, 1, 2, 3, 4, 5, 6], 'low': [7, 8, 2, 6], 'pitch': [-.30, -.05, .35, .75], 'tile': 1.0, 'dead': 12}, **k)
pine = lambda **k: dict({'use': [0, 1, 2, 3, 4, 5, 6], 'pitch': [-.10, .10, .45, .8], 'tile': 1.0, 'dead': 22, 'gap': .05, 'smax': 1.5, 'level': .6}, **k)


def main():
    LIB.update({k: Limbs(k) for k in ('fir', 'pine', 'leaf')}); D = A + '/trees.glb'; out = {}; info = {}
    make = [
        ('v0', 'pine', lambda: conifer(22.15, .42, 11, 'pine', .40, 3.5, .80, 5.6, dict(pine(), px=[-.1, 0, .12, .35, .65, .88, 1], pr=[.35, .55, .85, 1, .8, .5, .15]))),
        ('v1', 'fir', lambda: conifer(26.15, .50, 12, 'fir', .30, 3.7, .60, 6.6, dict(fir(dead=26), **HIGH))),
        ('v2', 'pine', lambda: conifer(17.15, .32, 13, 'pine', .36, 3.1, .72, 5.4, dict(pine(), px=[-.1, 0, .12, .35, .65, .88, 1], pr=[.35, .6, .9, 1, .78, .48, .15]))),
        ('v3', 'fir', lambda: conifer(19.15, .40, 14, 'fir', .085, 3.1, .50, 6.6, dict(fir(), **FULL))),
        ('v4', 'fir', lambda: conifer(15.15, .30, 15, 'fir', .06, 2.9, .47, 6.4, dict(fir(pitch=[-.42, -.16, .25, .7]), **FULL))),
        ('v5', 'fir', lambda: conifer(23.15, .48, 16, 'fir', .11, 3.7, .56, 6.8, dict(fir(pitch=[-.45, -.2, .2, .7]), **FULL))),
        ('v6', 'leaf', lambda: broadleaf(13.0, .17, 21, 3.4, .30, .90, {'tile': 1.1, 'limbs': 22, 'sub': 6, 'use': [0, 1, 2, 3, 4, 5, 6, 7]})),
        ('v7', 'leaf', lambda: broadleaf(11.0, .14, 22, 3.1, .26, .86, {'tile': 1.1, 'limbs': 20, 'sub': 6, 'use': [0, 1, 2, 3, 4, 5, 6, 7]})),
        ('v8', 'leaf', lambda: broadleaf(15.0, .20, 23, 3.8, .34, .94, {'tile': 1.1, 'limbs': 25, 'sub': 6, 'use': [0, 1, 2, 3, 4, 5, 6, 7]})),
        ('v9', 'dead', lambda: snag(12.0, .28, 31, False)), ('v10', 'dead', lambda: snag(8.1, .40, 32, True)),
        ('v11', 'leaf', lambda: bush(41, 1.2, 1.5, 30, 'leaf', .55)), ('v12', 'leaf', lambda: bush(42, .92, 1.12, 24, 'leaf', .46)), ('v13', 'fir', lambda: bush(43, 1.25, 1.75, 26, 'fir', .40)),
    ]
    for name, mat, f in make:
        near, far, n = f(); out[name + '_l0'] = (mat, near); out[name + '_l1'] = (mat, far); p = near.done()['P']
        info[name] = {'mat': mat, 'l0': near.tris, 'l1': far.tris, 'n': n, 'lo': p.min(0).round(2).tolist(), 'hi': p.max(0).round(2).tolist()}; print(name, info[name])
    out['shadow_fir'] = ('fir', mini(19.15, .4, 71, 'fir', .1, 3.1, 100, dict(fir(), **FULL))); out['shadow_pine'] = ('pine', mini(22.15, .42, 72, 'pine', .4, 3.5, 60, dict(pine(), px=[-.1, 0, .12, .35, .65, .88, 1], pr=[.35, .55, .85, 1, .8, .5, .15])))
    out['shadow_leaf'] = ('leaf', broadleaf(13.0, .17, 73, 3.4, .30, 1.7, {'tile': 1.1, 'limbs': 14, 'sub': 1, 'use': list(range(8))})[1]); out['shadow_dead'] = ('dead', snag(12.0, .28, 31, False)[1])
    for k in ('fir', 'pine', 'leaf', 'dead'): print('shadow', k, out['shadow_' + k][1].tris)
    write(D, out); json.dump(info, open('%s/trees.json' % OUT, 'w'))


if __name__ == '__main__': main()
