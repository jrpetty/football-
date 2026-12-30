"""Hairstyles as cards combed over the base head, fitted to each person by the
game. python groom.py -> src/art/people/hair.bin and hair.json (what is where)
Per point, 12 bytes: x y z int16 (1/16000 m), normal octahedral 2 x int8,
nearest corner of the body mesh uint16, half width uint8 (0.1 mm), 0.
hair.json: style -> [first point, [[points, column, shade, flags], ...]]"""
import json, bpy
from mathutils import Vector
from mathutils.bvhtree import BVHTree
from scipy.spatial import cKDTree
from common import *
H, G = game(); nv = H['nv']; P = G['P'][:nv].astype(np.float64); T = G['L0'].reshape(-1, 3)
nn = nv + H['nt']; W = np.zeros((nv, 28)); [np.add.at(W, (np.arange(nv), G['wi'].reshape(4, nn)[k, :nv]), G['ww'].reshape(4, nn)[k, :nv] / 255) for k in range(4)]
head = W[:, [5, 20, 27]].sum(1); ear = G['ear'] / 255
NV = vnormals(P[G['rep']], G['rep'][T].astype(int))
arm = W[:, [7, 8, 9, 11, 12, 13] + list(range(21, 27))].sum(1)
tb = T[(P[T][:, :, 1] > 1.2).all(1)]; bvh = BVHTree.FromPolygons([Vector(v) for v in P], tb.tolist())
hv = np.where((P[:, 1] > 1.2))[0]; near = cKDTree(P[hv])
C0 = np.array([0, 1.705, -.012]); top = P[head > .5][:, 1].max(); print('crown', top, 'back', P[head > .5][:, 2].min())
def surf(q):
    r = bvh.find_nearest(Vector(q)); s = np.array(r[0]); d, i = near.query(q, k=6); n = norm((NV[hv[i]] / np.maximum(d, .002)[:, None]).sum(0)); f = np.array(r[1]); return s, n, float((q - s) @ (n if (q - s) @ f >= 0 or r[3] > .01 else f))
def push(q, lift):
    for _ in range(2):
        s, n, d = surf(q)
        if d < lift: q = q + n * (lift - d)
    return q, n
# ---- where hair grows: height of the hairline by the angle from straight ahead
A_ = np.array([0, .35, .6, .85, 1.1, 1.35, 1.52, 1.7, 1.9, 2.2, 2.7, 3.15])
LINE = dict(m=np.array([1.745, 1.747, 1.743, 1.727, 1.706, 1.684, 1.660, 1.688, 1.672, 1.640, 1.610, 1.603]), f=np.array([1.744, 1.743, 1.738, 1.722, 1.702, 1.683, 1.666, 1.685, 1.664, 1.632, 1.605, 1.598]))
def ang(p): return abs(np.arctan2(p[..., 0], p[..., 2] - C0[2]))
def above(p, sex): return p[..., 1] - np.interp(ang(p), A_, LINE[sex])
def roots(n, sex, rs, lo=.0, hi=1., w=lambda p: 1.):
    t = T[(head[T] > .5).all(1) & (ear[T] < .2).all(1)]; a, b, c = P[t[:, 0]], P[t[:, 1]], P[t[:, 2]]; ar = np.linalg.norm(np.cross(b - a, c - a), axis=1); out = np.zeros((0, 3)); k = 0
    cand = rs.choice(len(t), 60000, p=ar / ar.sum()); u = rs.rand(60000, 2); u = np.where(u.sum(1, keepdims=True) > 1, 1 - u, u); q = a[cand] + (b - a)[cand] * u[:, :1] + (c - a)[cand] * u[:, 1:]
    e = above(q, sex); q = q[(e > lo) & (e < hi)]; q = q[rs.rand(len(q)) < np.array([w(v) for v in q])] if w(q[0]) is not 1. else q
    # spread evenly: greedy, farthest first from a pool
    d = np.full(len(q), 9.); i = 0; got = []
    for _ in range(min(n, len(q))): got.append(i); d = np.minimum(d, np.linalg.norm(q - q[i], axis=1)); i = int(d.argmax())
    return q[got]
CARDS = {}
def add(style, pts, nor, w, col, shade, flag=0): CARDS.setdefault(style, []).append((np.array(pts), np.array(nor), np.array(w), col, shade, flag))
def comb(style, q, flow, L, M, w, col, lift, rs, flag=0, shade=1., grav=0., taper=.0, off0=.001):
    s, n, d = surf(q); q = s + n * off0; pts, nor, ws = [q], [n], [w * .9]; st = L / (M - 1); prev = None
    for k in range(1, M):
        t = k / (M - 1); f = norm(np.asarray(flow(q, n, t), float)); 
        if prev is not None: f = norm(prev * .45 + f * .55)
        f = f - n * (f @ n) * (1 if lift(t) is not None else 0) if True else f; f = norm(f); prev = f; l = lift(t); q2 = q + f * st
        s, n2, d = surf(q2)
        if d < l: q2, n2 = push(q2, l)
        elif grav == 0 or d < .012: q2 = q2 + n2 * (l - d) * .75
        q, n = q2, n2; pts.append(q); nor.append(n); ws.append(w * (1 - taper * t))
    add(style, pts, nor, ws, col, shade, flag)
def lay(t, a, b): return a + (b - a) * t
WH = np.array([.008, 1.785, -.055])   # the crown's whorl
def short(style, seed, sex='m', length=.05, up=.35, side=.0, fringe=1., n=270):
    rs = np.random.RandomState(seed)
    def flow(q, n, t):
        o = norm((q - WH) * [1, .4, 1]); h = np.clip((q[1] - 1.70) / .07, 0, 1); fr = np.clip((q[2] + .01) / .07, 0, 1)
        return o * (.8 + .4 * h) + np.array([side * h * (.6 + fr), -.95 * (1 - h) + .1 * h, fringe * fr * h * .9 - (1 - fr) * .25]) + rs.normal(0, .16, 3) * [1, .6, 1]
    for layer, (m, hgt, ln, cols, ww) in enumerate(((int(n * .55), .003, .85, (1, 2), .0105), (int(n * .3), .0075, 1.0, (2, 3), .009), (int(n * .15), .011, 1.1, (3, 3, 4), .008))):
        for q in roots(m, sex, rs, lo=.001 if layer == 0 else .008):
            e = float(above(q, sex)); h = np.clip((q[1] - 1.71) / .06, 0, 1); k = .42 + .58 * np.clip(e / .055, 0, 1); f = .25 + .75 * h
            L = length * ln * k * rs.uniform(.8, 1.2); hh = hgt * f * (length / .05) ** .5
            comb(style, q, flow, L, 5, ww * rs.uniform(.85, 1.15), rs.choice(cols), lambda t: .0015 + hh * np.sin(min(1, .25 + t * (1. - .2 * up)) * np.pi * .75) * (1 + up * h * t), rs, shade=.62 + .16 * layer + .2 * rs.rand(), flag=layer)
def parting(part, sex, rs, m):
    # roots along both sides of the parting, so it is a line and not a gap
    out = []
    while len(out) < m:
        a = rs.uniform(-1.0, 1.15); z = C0[2] + .1 * np.sin(a); x = part * np.clip((z + .08) / .1, 0, 1) + rs.choice([-1, 1]) * rs.uniform(.0008, .005)
        s = surf(np.array([x, C0[1] + .1 * np.cos(a), z]))[0]
        if float(above(s, sex)) > .001: out.append(s)
    return out
def fall(style, seed, sex='f', length=.33, part=.022, wave=.0, n=230, vol=1., tuck=1.25, bangs=False):
    rs = np.random.RandomState(seed)
    for layer, (m, hgt, cols, ww) in enumerate(((int(n * .5), .004, (0, 0, 1), .0165), (int(n * .32), .010, (1, 2, 2), .015), (int(n * .18), .015, (3, 3, 4), .0125))):
        for q in list(roots(m, sex, rs, lo=.002 if layer == 0 else .01)) + parting(part, sex, rs, (34, 26, 0)[layer]):
            s = 1 if q[0] > part * np.clip((q[2] + .08) / .1, 0, 1) else -1; ph = rs.rand() * 6.28; a0 = ang(q); jit = rs.normal(0, .1, 3); fringe = bangs and a0 < .7 and q[1] > 1.735
            def flow(q, n, t):
                h = np.clip((q[1] - 1.70) / .08, 0, 1); a = ang(q); d = np.array([s * (.25 + 1.0 * h), -.8 + .45 * h, -.35 * h - .15])
                if fringe: return np.array([.25 * s, -1, .3]) + jit
                if q[1] > 1.60 and a < tuck: d = np.array([s * 1.1, -.55, -1.25 * np.clip((tuck - a) / .5, .15, 1)])     # round the face, never down it
                if q[1] < 1.66: d = np.array([-s * .06 * (q[1] < 1.5), -1, .02 if q[2] > -.02 else .06])
                return d + jit * (1 - h) + wave * np.array([np.sin(q[1] * 75 + ph), 0, np.cos(q[1] * 75 + ph)])
            L = (.055 if fringe else length * rs.uniform(.82, 1.06) + (q[1] - 1.72) * .5); body = lambda t, h=hgt: .002 + vol * h * np.sin(min(1, .15 + t * 2.2) * np.pi * .6)
            def lift(t): return body(t) + (.014 if pts_y[0] < 1.545 else 0)
            pts_y = [2.]
            def flow2(q, n, t): pts_y[0] = q[1]; return flow(q, n, t)
            comb(style, q, flow2, L, 6 if fringe else 12, ww * rs.uniform(.85, 1.2), 5 if wave > .15 and rs.rand() < .6 else rs.choice(cols), lift, rs, grav=0 if fringe else 1, shade=.6 + .16 * layer + .22 * rs.rand(), flag=layer, taper=.15)
def back(style, seed, tie, n=150):
    rs = np.random.RandomState(seed); tie = np.array(tie)
    for layer, (m, hgt, cols, ww) in enumerate(((int(n * .7), .0025, (0, 0, 1), .0145), (int(n * .3), .006, (1, 2, 3), .0125))):
        for q in roots(m, 'f', rs, lo=.001):
            L = np.linalg.norm(q - tie) * 1.22; j = rs.normal(0, .05, 3); comb(style, q, lambda q, n, t: norm(tie - q) + j, L, 7, ww * rs.uniform(.85, 1.15), rs.choice(cols), lambda t: .0015 + hgt * np.sin(min(1, .2 + t) * np.pi * .8) + .006 * sm(.75, 1, t), rs, shade=.64 + .18 * layer + .2 * rs.rand(), flag=layer, taper=.35)
    for q in roots(14, 'f', rs, lo=-.001, hi=.008): j = rs.normal(0, .35, 3); comb(style, q, lambda q, n, t: np.array([0, -1, -.2]) + j, .05, 5, .008, 4, lambda t: .002 + .006 * t, rs, shade=.9, flag=2)
def curls(style, seed, n=330, r=1.):
    rs = np.random.RandomState(seed)
    for layer, (m, hgt, L, ww) in enumerate(((int(n * .45), .004, .034, .012), (int(n * .35), .013, .040, .0125), (int(n * .2), .021, .040, .0115))):
        for q in roots(m, 'm', rs, lo=.001 if layer == 0 else .010):
            e = np.clip(float(above(q, 'm')) / .04, .3, 1); a = rs.rand() * 6.28; b = rs.uniform(.8, 1.6) * rs.choice([-1, 1]); s, n0, _ = surf(q); u = norm(np.cross(n0, [0, 1, .3])); v = np.cross(n0, u); h0 = hgt * e * r
            add_p, add_n, wd = [], [], []
            for k in range(6): t = k / 5; an = a + b * t * 2.6; rr = L * r * e * .42; p = s + n0 * (.002 + h0 * (.35 + .65 * np.sin(t * np.pi * .8)) + .006 * t) + (u * np.cos(an) + v * np.sin(an)) * rr * t ** .7; p, nn_ = push(p, .002 + h0 * .5); add_p.append(p); add_n.append(norm(n0 + norm(p - s) * .5)); wd.append(ww * rs.uniform(.9, 1.1))
            add(style, add_p, add_n, wd, rs.choice([6, 6, 5]), .5 + .2 * layer + .25 * rs.rand(), layer)
def tail(style, seed, tie, L, n=34, wave=.02):
    rs = np.random.RandomState(seed); tie = np.array(tie)
    for i in range(n):
        a = rs.rand() * 6.28; r = .006 + .014 * rs.rand() ** .6; ph = rs.rand() * 6.28; pts, nor, ws = [], [], []; l = L * rs.uniform(.78, 1.05)
        for k in range(9):
            t = k / 8; sw = np.sin(min(1, t * 1.7) * np.pi * .55) * (1 - .35 * t); c = tie + np.array([0, -t * l + .018 * np.sin(min(1, t * 2.5) * np.pi), -.012 - .045 * np.sin(min(1, t * 1.5) * np.pi * .62)]); p = c + np.array([np.cos(a), 0, np.sin(a)]) * r * (.35 + 1.3 * sw) + wave * np.array([np.sin(t * 7 + ph), 0, np.cos(t * 7 + ph)]) * t * .4
            p, _ = push(p, .012 if p[1] < 1.54 else .003); pts.append(p); nor.append(norm(np.array([np.cos(a), .1, np.sin(a) - .35]))); ws.append(.013 * (.7 + .5 * sw))
        add(style, pts, nor, ws, rs.choice([0, 1, 2, 5]), .62 + .35 * rs.rand(), 1)
def knot(style, seed, c, R):
    rs = np.random.RandomState(seed); c = np.array(c)
    for i in range(30):
        ax_ = norm(rs.normal(0, 1, 3) * [.5, .5, 1]); u = norm(np.cross(ax_, [.3, 1, .1])); v = np.cross(ax_, u); a0 = rs.rand() * 6.28; r = R * rs.uniform(.88, 1.06); off = rs.uniform(-.35, .35); pts, nor = [], []
        for k in range(8): a = a0 + k * .42; d = (u * np.cos(a) + v * np.sin(a)) * np.sqrt(1 - off * off) + ax_ * off; pts.append(c + d * r * [1, .88, .85]); nor.append(d)
        add(style, pts, nor, [.0105] * 8, rs.choice([0, 1, 1]), .55 + .45 * rs.rand(), 1)
def crest(style, seed):
    rs = np.random.RandomState(seed)
    for i in range(120):
        t = rs.rand(); a = -.55 + t * 2.75; q = np.array([rs.normal(0, .008), C0[1] + .1 * np.cos(a), C0[2] + .02 - .1 * np.sin(a) * -1 * -1]); q[2] = C0[2] + .1 * np.sin(-a); s, n, _ = surf(q); L = .058 * (1 - .45 * abs(t - .4)) * rs.uniform(.8, 1.12); d = norm(n + np.array([rs.normal(0, .13), .25, -.35 * t + rs.normal(0, .1)])); sd = norm(np.array([1, 0, rs.normal(0, .5)]))
        pts = [s + d * L * k / 4 + np.array([0, 0, -.012]) * (k / 4) ** 2 for k in range(5)]; add(style, pts, [sd * rs.choice([-1, 1])] * 5, [.0115, .012, .0115, .010, .008], rs.choice([0, 1, 2, 3]), .55 + .4 * rs.rand(), 1)
def beard(style, seed, n, L, where, cols=(7, 7, 2)):
    rs = np.random.RandomState(seed); t = T[(head[T] > .3).all(1) & (P[T][:, :, 1] < 1.70).all(1) & (P[T][:, :, 2] > -.01).all(1) & (G['lip'][T] < 60).all(1)]; a, b, c = P[t[:, 0]], P[t[:, 1]], P[t[:, 2]]; ar = np.linalg.norm(np.cross(b - a, c - a), axis=1)
    k = rs.choice(len(t), 30000, p=ar / ar.sum()); u = rs.rand(30000, 2); u = np.where(u.sum(1, keepdims=True) > 1, 1 - u, u); q = a[k] + (b - a)[k] * u[:, :1] + (c - a)[k] * u[:, 1:]; q = q[where(q)]; got = [0]; d = np.full(len(q), 9.)
    for _ in range(min(n, len(q)) - 1): d = np.minimum(d, np.linalg.norm(q - q[got[-1]], axis=1)); got.append(int(d.argmax()))
    for i, r in enumerate(q[got]):
        lip = r[1] > 1.6165; chin = np.clip((1.605 - r[1]) / .03, 0, 1) * np.clip((.045 - abs(r[0])) / .03, 0, 1); j = rs.normal(0, .12, 3); s = np.sign(r[0]) or 1
        fl = (lambda q, n, t: np.array([s * .95, -.62, -.1]) + j) if lip else (lambda q, n, t: np.array([-.12 * s * chin, -1, .12 + .25 * chin]) + j)
        ll = (.013 if lip else L * (.55 + .75 * chin)) * rs.uniform(.8, 1.2); lay_ = i % 3; comb(style, r, fl, ll, 4, (.005 if lip else .0062) * rs.uniform(.85, 1.15), rs.choice(cols), lambda t: .0007 + (.0016 + .0022 * lay_) * (1 if not lip else .7) * np.sin(min(1, .2 + t * .8) * np.pi * .8) + .3 * ll * chin * t * (L > .025), rs, shade=.6 + .12 * lay_ + .2 * rs.rand(), flag=lay_)
def cheek_line(q): a = abs(q[:, 0]); return np.where(a < .024, 1.602, 1.600 + (a - .024) * 1.15 + np.clip((.04 - q[:, 2]) * .4, 0, .03))
full = lambda q: (q[:, 1] < cheek_line(q)) & (q[:, 1] > 1.552) & (q[:, 2] > .012 + .0 * q[:, 1]) & ~((abs(q[:, 1] - 1.609) < .0115) & (abs(q[:, 0]) < .027))
stache = lambda q: (q[:, 1] > 1.6172) & (q[:, 1] < 1.6325 - abs(q[:, 0]) * .25) & (abs(q[:, 0]) < .030) & (q[:, 2] > .09)
sides = lambda q: (abs(q[:, 0]) > .023) & (abs(q[:, 0]) < .031) & (q[:, 1] < 1.619) & (q[:, 1] > 1.585) & (q[:, 2] > .07)
import time; t0 = time.time()
short('short', 1); short('short2', 2, length=.036, up=.7, fringe=.4); short('side', 3, length=.075, side=.9, fringe=.35, up=.5, n=220); short('shortf', 4, 'f', length=.075, side=-.5, fringe=.9, up=.1, n=230); print('short', round(time.time() - t0), flush=True)
fall('long', 5); fall('long2', 6, wave=.34, vol=1.25, part=-.02, length=.30, n=250); fall('bob', 7, length=.17, bangs=True, vol=1.1, n=230); fall('longm', 8, 'm', length=.21, part=.0, wave=.2, n=190, vol=.8); print('long', round(time.time() - t0), flush=True)
TIE = (0, 1.722, -.118); back('ponytail', 9, TIE); tail('ponytail', 10, TIE, .26); TB = (0, 1.765, -.098); back('bun', 11, TB); knot('bun', 12, (0, 1.782, -.112), .031)
curls('curly', 13); curls('afro', 14, n=420, r=1.65); crest('mohawk', 15)
beard('beard', 16, 330, .024, lambda q: full(q) | stache(q)); beard('beard2', 17, 330, .052, lambda q: full(q) | stache(q)); beard('goatee', 18, 130, .020, lambda q: (full(q) & (abs(q[:, 0]) < .026)) | stache(q) | sides(q)); beard('mustache', 19, 60, .02, stache)
buf = bytearray(); idx = {}; tot = 0
def octa(n): n = n / np.abs(n).sum(-1, keepdims=True); o = n[:, :2].copy(); m = n[:, 2] < 0; o[m] = (1 - np.abs(n[m][:, [1, 0]])) * np.where(n[m][:, :2] >= 0, 1, -1); return np.round(o * 127).astype(np.int8)
for s, L in CARDS.items():
    first = tot; meta = []
    for p, n, w, c, sh, fl in sorted(L, key=lambda c: c[5]):
        vid = hv[near.query(p)[1]]; r = np.zeros(len(p), [('p', '<i2', 3), ('o', 'i1', 2), ('v', '<u2'), ('w', 'u1'), ('z', 'u1')]); r['p'] = np.round(p * 16000).clip(-32767, 32767); r['o'] = octa(norm(n)); r['v'] = vid; r['w'] = np.round(w * 1e4).clip(1, 255); buf += r.tobytes(); tot += len(p); meta.append([len(p), int(c), round(float(sh), 2), int(fl)])
    idx[s] = [first, meta]; print(s, len(L), 'cards', sum(2 * (m[0] - 1) for m in meta), 'triangles')
open(ART + '/hair.bin', 'wb').write(buf); json.dump(idx, open(ART + '/hair.json', 'w'), separators=(',', ':')); print(len(buf) // 1024, 'KB', os.path.getsize(ART + '/hair.json') // 1024, 'KB', round(time.time() - t0), 's')
