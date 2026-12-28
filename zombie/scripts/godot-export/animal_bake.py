#!/usr/bin/env python3
"""Sculpts and animates the wildlife for the Godot port and writes godot/data/animal_*.

    python3 animal_bake.py <godot/data dir> [species ...]      (needs numpy, scikit-image, fast-simplification)

Every animal is a set of rounded shapes (bones, muscles) melted into one smooth body, meshed finely, reduced to a
few thousand triangles, and painted per vertex. It is posed by a small skeleton; every clip is baked here as one
row of 3x4 matrices per frame, which the vertex shader reads (shaders/animal.gdshader). Feet are placed by inverse
kinematics: in a gait, a foot on the ground travels back at exactly the speed the body travels forward, so a clip
played at (distance walked / stride) never slides.

Model space: metres, +Z is where the animal looks, +Y up, +X its left.
"""
import json, math, sys, os
import numpy as np
from skimage import measure
import fast_simplification

FAR = 9.0
def v3(*a): return np.array(a, dtype=np.float64)

# ---------------------------------------------------------------- sculpting
class Shape:
    """a rounded cone (p0,r0)-(p1,r1) or an ellipsoid; sx flattens it sideways"""
    def __init__(s, bone, p0, p1=None, r0=0.05, r1=None, k=0.05, sx=1.0, rad=None, rx=0.0, soft=None):
        s.bone = bone; s.p0 = v3(*p0); s.p1 = v3(*(p1 if p1 is not None else p0)); s.r0 = r0; s.r1 = r0 if r1 is None else r1
        s.k = k; s.sx = sx; s.rad = None if rad is None else v3(*rad); s.rx = rx; s.soft = soft
    def bounds(s, m):
        if s.rad is not None:
            r = np.full(3, max(s.rad)); return s.p0 - r - m, s.p0 + r + m
        r = max(s.r0, s.r1); return np.minimum(s.p0, s.p1) - r - m, np.maximum(s.p0, s.p1) + r + m
    def dist(s, P):
        if s.rad is not None:
            q = P - s.p0
            if s.rx:
                c, n = math.cos(-s.rx), math.sin(-s.rx)
                q = np.stack([q[..., 0], c * q[..., 1] - n * q[..., 2], n * q[..., 1] + c * q[..., 2]], -1)
            a = np.sqrt(((q / s.rad) ** 2).sum(-1)); b = np.sqrt(((q / s.rad ** 2) ** 2).sum(-1))
            return np.where(b > 1e-9, a * (a - 1.0) / np.maximum(b, 1e-9), -min(s.rad))
        mx = s.p0[0]
        q = P.copy(); q[..., 0] = (q[..., 0] - mx) / s.sx + mx
        a = q - s.p0; ba = s.p1 - s.p0; L2 = ba @ ba
        t = np.clip((a @ ba) / L2, 0, 1) if L2 > 1e-12 else np.zeros(a.shape[:-1])
        d = np.sqrt(((a - t[..., None] * ba) ** 2).sum(-1)) - (s.r0 + (s.r1 - s.r0) * t)
        return d * (1.0 if s.sx >= 1.0 else (0.5 + 0.5 * s.sx))

def smin(a, b, k):
    h = np.maximum(k - np.abs(a - b), 0.0) / k
    return np.minimum(a, b) - h * h * k * 0.25

def field(shapes, P):
    d = np.full(P.shape[:-1], FAR)
    for s in shapes: d = smin(d, s.dist(P), s.k)
    return d

def mirror(shapes):
    """every shape off the middle line gets its twin on the right; bone names ending in L become R"""
    out = []
    for s in shapes:
        out.append(s)
        if abs(s.p0[0]) > 1e-6 or abs(s.p1[0]) > 1e-6:
            t = Shape.__new__(Shape); t.__dict__.update(s.__dict__)
            t.p0 = s.p0 * [-1, 1, 1]; t.p1 = s.p1 * [-1, 1, 1]
            t.bone = s.bone[:-1] + 'R' if s.bone.endswith('L') else s.bone
            out.append(t)
    return out

def sculpt(shapes, vox, tris, keep=None):
    lo = np.min([s.bounds(0.03)[0] for s in shapes], 0); hi = np.max([s.bounds(0.03)[1] for s in shapes], 0)
    n = np.ceil((hi - lo) / vox).astype(int) + 1
    G = np.full(n, FAR, dtype=np.float64)
    ax = [lo[i] + np.arange(n[i]) * vox for i in range(3)]
    for s in shapes:
        a, b = s.bounds(s.k + 2.5 * vox)
        i0 = np.clip(np.floor((a - lo) / vox).astype(int), 0, n - 1); i1 = np.clip(np.ceil((b - lo) / vox).astype(int) + 1, 1, n)
        sl = tuple(slice(i0[i], i1[i]) for i in range(3))
        P = np.stack(np.meshgrid(*[ax[i][sl[i]] for i in range(3)], indexing='ij'), -1)
        G[sl] = smin(G[sl], s.dist(P), s.k)
    V, F, _, _ = measure.marching_cubes(G, 0.0, spacing=(vox,) * 3)
    V = V + lo
    V2, F2 = V.astype(np.float32), F.astype(np.int32)
    for step in (4, 2, 1):
        V2, F2 = fast_simplification.simplify(V2, F2, target_count=tris * step, agg=5.0)
    V2, F2 = np.array(V2), np.array(F2)
    V2 = V2.astype(np.float64)
    # settle every vertex exactly on the surface and take its normal from the shape itself
    for _ in range(2):
        d, N = grad(shapes, V2); V2 = V2 - N * d[:, None]
    d, N = grad(shapes, V2)
    # outward winding, seen counter-clockwise (the writer turns it round for Godot)
    a, b, c = V2[F2[:, 0]], V2[F2[:, 1]], V2[F2[:, 2]]
    fn = np.cross(b - a, c - a); flip = (fn * (N[F2[:, 0]] + N[F2[:, 1]] + N[F2[:, 2]])).sum(1) < 0
    F2[flip] = F2[flip][:, ::-1]
    return V2, N, F2

def grad(shapes, V, e=0.0015):
    d = field(shapes, V); g = np.zeros_like(V)
    for i in range(3):
        o = np.zeros(3); o[i] = e
        g[:, i] = field(shapes, V + o) - field(shapes, V - o)
    return d, g / np.maximum(np.linalg.norm(g, axis=1, keepdims=True), 1e-9)

def occlusion(shapes, V, N):
    o = np.zeros(len(V))
    for h, w in ((0.03, 0.3), (0.08, 0.4), (0.18, 0.3)):
        o += w * np.clip(field(shapes, V + N * h) / h, 0, 1)
    return 0.45 + 0.55 * o

def weights(shapes, V, bones):
    """how much each bone carries a vertex: by how near the vertex is to that bone's shapes"""
    names = list(bones); W = np.zeros((len(V), len(names)))
    D = np.stack([s.dist(V) for s in shapes], 1); m = D.min(1)
    for i, s in enumerate(shapes):
        soft = s.soft if s.soft else 0.016
        W[:, names.index(s.bone)] = np.maximum(W[:, names.index(s.bone)], np.exp(-(D[:, i] - m) / soft))
    return W

# ---------------------------------------------------------------- hand-built parts
def tube(path, radii, seg=6, cap=True):
    P = np.array(path, float); V = []; F = []; N = []
    up = v3(0, 0, 1)
    for i in range(len(P)):
        t = P[min(i + 1, len(P) - 1)] - P[max(i - 1, 0)]; t /= np.linalg.norm(t)
        a = np.cross(t, up) if abs(t @ up) < 0.95 else np.cross(t, v3(1, 0, 0)); a /= np.linalg.norm(a); b = np.cross(t, a)
        for j in range(seg):
            w = j / seg * math.tau; n = a * math.cos(w) + b * math.sin(w)
            V.append(P[i] + n * radii[i]); N.append(n)
    for i in range(len(P) - 1):
        for j in range(seg):
            a, b = i * seg + j, i * seg + (j + 1) % seg; F += [[a, b, a + seg], [b, b + seg, a + seg]]
    if cap:
        e = len(V); V.append(P[-1]); t = P[-1] - P[-2]; N.append(t / np.linalg.norm(t))
        F += [[(len(P) - 1) * seg + j, (len(P) - 1) * seg + (j + 1) % seg, e] for j in range(seg)]
    V, N, F = np.array(V), np.array(N), np.array(F)
    return V, N, orient(V, N, F)

def orient(V, N, F):
    fn = np.cross(V[F[:, 1]] - V[F[:, 0]], V[F[:, 2]] - V[F[:, 0]])
    fl = (fn * (N[F[:, 0]] + N[F[:, 1]] + N[F[:, 2]])).sum(1) < 0
    F = F.copy(); F[fl] = F[fl][:, ::-1]; return F

def ball(c, r, seg=8, rings=5):
    V = []; F = []; r = np.broadcast_to(np.array(r, float), (3,))
    for i in range(rings + 1):
        a = i / rings * math.pi
        for j in range(seg):
            b = j / seg * math.tau; V.append([math.sin(a) * math.cos(b), math.cos(a), math.sin(a) * math.sin(b)])
    for i in range(rings):
        for j in range(seg):
            a, b = i * seg + j, i * seg + (j + 1) % seg
            if i > 0: F.append([a, b, a + seg])
            if i < rings - 1: F.append([b, b + seg, a + seg])
    N = np.array(V); V = N * r + np.array(c); N = N / r; N /= np.linalg.norm(N, axis=1, keepdims=True)
    return V, N, orient(V, N, np.array(F))

def ear(base, tip, front, width, cup, n=7, m=6, point=1.0):
    """a cupped leaf from base to tip; `front` is where its hollow faces. Two skins: outer, then inner."""
    base, tip, front = v3(*base), v3(*tip), v3(*front); ax = tip - base; L = np.linalg.norm(ax); ax = ax / L
    front = front - ax * (front @ ax); front /= np.linalg.norm(front); side = np.cross(ax, front)
    parts = []
    for skin in (0, 1):
        V = []
        for i in range(n + 1):
            t = i / n; w = width * (math.sin(math.pi * min(1, t ** 0.62 * 0.96 + 0.04)) ** 0.85 * (1 - 0.15 * point * t) + 0.35 * (1 - t) ** 3)
            for j in range(m + 1):
                u = j / m * 2 - 1; a = u * 1.25 * cup
                V.append(base + ax * (L * t) + side * (w * 0.5 * math.sin(a) / math.sin(1.25 * cup)) - front * (w * 0.5 * (math.cos(a) - 0.55) + (0.0 if skin else 0.0035)))
        V = np.array(V); F = []
        for i in range(n):
            for j in range(m):
                a = i * (m + 1) + j; F += [[a, a + 1, a + m + 1], [a + 1, a + m + 2, a + m + 1]]
        F = np.array(F); N = np.zeros_like(V)
        fn = np.cross(V[F[:, 1]] - V[F[:, 0]], V[F[:, 2]] - V[F[:, 0]])
        for q in range(3): np.add.at(N, F[:, q], fn)
        N /= np.maximum(np.linalg.norm(N, axis=1, keepdims=True), 1e-9)
        want = -front if skin == 0 else front
        N *= np.sign((N @ want).mean())
        parts.append((V, N, orient(V, N, F)))
    return parts

class Model:
    """the pieces of one animal: position, normal, colour (sRGB) + tint share, uv (fur length, gloss), look, weights"""
    def __init__(s, bones): s.bones = bones; s.P = []; s.N = []; s.C = []; s.U = []; s.L = []; s.W = []; s.F = []; s.n = 0
    def add(s, V, N, F, col, fur=0.0, gloss=0.0, look=0.0, bone=None, W=None, tint=0.0):
        n = len(V); s.P.append(V); s.N.append(N); s.F.append(F + s.n); s.n += n
        col = np.broadcast_to(np.array(col, float), (n, 3)); s.C.append(np.concatenate([col, np.broadcast_to(tint, (n,))[:, None]], 1))
        s.U.append(np.stack([np.broadcast_to(fur, (n,)), np.broadcast_to(gloss, (n,))], 1)); s.L.append(np.broadcast_to(look, (n,)).copy())
        if W is None: W = np.zeros((n, len(s.bones))); W[:, list(s.bones).index(bone)] = 1
        s.W.append(W)
    def done(s):
        P, N, C, U, L, W, F = [np.concatenate(x) for x in (s.P, s.N, s.C, s.U, s.L, s.W, s.F)]
        idx = np.argsort(-W, 1)[:, :3]; w = np.take_along_axis(W, idx, 1); w[w < 0.04 * w[:, :1]] = 0; w /= w.sum(1, keepdims=True)
        idx[w <= 0] = 0
        return dict(P=P, N=N, C=np.clip(C, 0, 1), U=U, L=L, I=idx, W=w, F=F)

# ---------------------------------------------------------------- posing
def T(p): m = np.eye(4); m[:3, 3] = p; return m
def RX(a): c, s = math.cos(a), math.sin(a); m = np.eye(4); m[1:3, 1:3] = [[c, -s], [s, c]]; return m
def RY(a): c, s = math.cos(a), math.sin(a); m = np.eye(4); m[0, 0] = c; m[0, 2] = s; m[2, 0] = -s; m[2, 2] = c; return m
def RZ(a): c, s = math.cos(a), math.sin(a); m = np.eye(4); m[0:2, 0:2] = [[c, -s], [s, c]]; return m
def ang(d): return math.atan2(d[2], d[1])       # the angle of a direction in the side view, as RX turns it
def lerp(a, b, t): return a + (b - a) * t
def ss(a, b, x): t = min(1, max(0, (x - a) / (b - a))); return t * t * (3 - 2 * t)
def wave(t, k=1, o=0.0): return math.sin(math.tau * (t * k + o))

LEGS = ('foreL', 'foreR', 'hindL', 'hindR')
SEG = {'fore': ('upper', 'fore', 'cannon', 'hoof'), 'hind': ('thigh', 'shank', 'meta', 'paw')}
def legbones(leg): side = leg[-1]; return [n + side for n in SEG[leg[:4]]]
QUAD = ['pelvis', 'spine', 'chest', 'neck1', 'neck2', 'head', 'jaw', 'earL', 'earR', 'tail1', 'tail2'] + [b for l in LEGS for b in legbones(l)]

class Quad:
    """a four-legged skeleton. J holds the rest position of every joint."""
    def __init__(s, J): s.J = {k: v3(*p) for k, p in J.items()}; s.glide = .24; s.maxglide = .13; s.worst = {}
    def rest(s, leg, i):
        p = s.J[(('shoulder', 'elbow', 'carpus', 'fetlockF', 'toeF') if leg[:4] == 'fore' else ('hip', 'stifle', 'hock', 'fetlockH', 'toeH'))[i]]
        return p * (v3(1, 1, 1) if leg[-1] == 'L' else v3(-1, 1, 1))
    def pose(s, bob=0.0, surge=0.0, pitch=0.0, flex=0.0, sway=0.0, roll=0.0, neck=(0, 0, 0), neckyaw=0.0, headyaw=0.0, headroll=0.0, jaw=0.0, ears=(0, 0), earturn=(0, 0),
             tail=(0, 0), tailyaw=0.0, feet=None, heel=None, fold=None, G=None, twist=None, splay=None, squash=1.0):
        """feet: leg -> (dz, y[, dx]) of the toe from its rest place, or None for a hanging leg;
        fold: leg -> how folded the carpus is in a swing (radians); heel: leg -> how far the heel is lifted"""
        J = s.J; M = {}
        mid = (J['pelvis'] + J['chest']) * 0.5
        root = T(v3(sway, bob, surge)) @ T(mid) @ RZ(roll) @ RX(pitch) @ T(-mid)
        # flex > 0 rounds the back: rump and chest tuck under
        M['spine'] = root @ T(v3(0, abs(flex) * 0.06 * np.sign(flex), 0))
        M['pelvis'] = M['spine'] @ T(J['spine']) @ RX(-flex * 0.55) @ T(-J['spine'])
        M['chest'] = M['spine'] @ T(J['spine']) @ RX(flex * 0.45) @ T(-J['spine'])
        M['neck1'] = M['chest'] @ T(J['neck1']) @ RY(neckyaw * 0.5) @ RX(neck[0]) @ T(-J['neck1'])
        M['neck2'] = M['neck1'] @ T(J['neck2']) @ RY(neckyaw * 0.5) @ RX(neck[1]) @ T(-J['neck2'])
        M['head'] = M['neck2'] @ T(J['head']) @ RY(headyaw) @ RZ(headroll) @ RX(neck[2]) @ T(-J['head'])
        M['jaw'] = M['head'] @ T(J['jaw']) @ RX(jaw) @ T(-J['jaw'])
        for i, e in enumerate('LR'):
            p = J['ear'] * (v3(1, 1, 1) if e == 'L' else v3(-1, 1, 1))
            M['ear' + e] = M['head'] @ T(p) @ RX(ears[i]) @ RY(earturn[i] * (1 if e == 'L' else -1)) @ T(-p)
        M['tail1'] = M['pelvis'] @ T(J['tail1']) @ RY(tailyaw) @ RX(tail[0]) @ T(-J['tail1'])
        M['tail2'] = M['tail1'] @ T(J['tail2']) @ RY(tailyaw) @ RX(tail[1]) @ T(-J['tail2'])
        for leg in LEGS:
            s._leg(M, leg, feet[leg] if feet else (0, 0), (heel or {}).get(leg, 0.0), (fold or {}).get(leg, 0.0))
            if splay and leg in splay:
                h = (M['chest' if leg[0] == 'f' else 'pelvis'] @ np.append(s.rest(leg, 0), 1))[:3]
                R = T(h) @ RZ(splay[leg]) @ T(-h)
                for b in legbones(leg): M[b] = R @ M[b]
        if G is not None: M = {k: G @ m for k, m in M.items()}
        return M
    def _leg(s, M, leg, foot, heel, fold):
        R = [s.rest(leg, i) for i in range(5)]
        names = legbones(leg); hind = leg[0] == 'h'
        par = M['pelvis' if hind else 'chest']
        r0 = (par @ np.append(R[0], 1))[:3]
        toe = R[4] + v3(foot[2] if len(foot) > 2 else 0.0, 0, foot[0]); toe[1] = R[4][1] + foot[1]
        L = [np.linalg.norm((R[i + 1] - R[i])[1:]) for i in range(3)]
        # the shoulder blade (and the hip a little) glides after the foot
        g = s.glide * (toe[2] - (R[4][2] - R[0][2]) - r0[2]); r0 = r0 + v3(0, 0, np.clip(g, -s.maxglide, s.maxglide))
        # the pastern: turned about the toe as the heel lifts, and further when the leg would not reach
        best = None
        for i in range(41):
            hh = heel + (i + 1) // 2 * (.04 if i % 2 else -.04)
            p = (RX(hh) @ np.append(R[3] - R[4], 0))[:3]; q = toe + p - r0
            short = math.hypot(q[1], q[2]) - sum(L) * .996
            if best is None or short < best[0] - 1e-6: best = (short, hh, p)
            if short <= 0: break
        heel = best[1]; fet = toe + best[2]
        x = r0[0]; tx = toe[0]
        a = r0.copy(); a[0] = 0; c = fet.copy(); c[0] = 0
        d = c - a; D = np.linalg.norm(d); u = d / max(D, 1e-9)
        if hind:
            # stifle and hock open and close together, as the tendons make them
            lo, hi = 0.35, math.pi - 0.02
            def chain(al):
                d0 = v3(0, -1, 0); t1 = (RX(math.pi - al) @ np.append(d0, 0))[:3]
                k = d0 * L[0]; h = k + t1 * L[1]; f = h + d0 * L[2]
                return k, h, f
            if np.linalg.norm(chain(hi)[2]) < D: al = hi
            else:
                for _ in range(30):
                    al = (lo + hi) / 2
                    if np.linalg.norm(chain(al)[2]) < D: lo = al
                    else: hi = al
            k, h, f = chain(al)
            # the plane chain runs from the hip; turn it onto the line hip -> fetlock
            turn = ang(u) - ang(f); Rm = RX(turn)[:3, :3]
            j1 = a + Rm @ k; j2 = a + Rm @ h; j3 = a + Rm @ f
        else:
            e = math.sqrt(L[1] ** 2 + L[2] ** 2 + 2 * L[1] * L[2] * math.cos(fold))
            e = max(e, D - L[0] + 1e-4) if D - L[0] > e else e
            e = min(e, L[1] + L[2])
            cosA = np.clip((L[0] ** 2 + D * D - e * e) / (2 * L[0] * max(D, 1e-9)), -1, 1)
            A = math.acos(cosA)                                   # the elbow points back
            j1 = a + (RX(A) @ np.append(u, 0))[:3] * L[0]
            w = c - j1; W = np.linalg.norm(w); w /= max(W, 1e-9)
            cosB = np.clip((L[1] ** 2 + W * W - L[2] ** 2) / (2 * L[1] * max(W, 1e-9)), -1, 1)
            B = math.acos(cosB)                                   # the carpus folds forward
            j2 = j1 + (RX(-B) @ np.append(w, 0))[:3] * L[1]
            j3 = j2 + (c - j2) / max(np.linalg.norm(c - j2), 1e-9) * L[2]
        if foot[1] == 0.0:                                        # only a foot on the ground has to be where it says
            er = np.linalg.norm(j3 - c); s.reach_err = max(getattr(s, 'reach_err', 0), er)
            if er > s.worst.get(leg, (0, 0))[0]: s.worst[leg] = (round(er, 3), round(foot[0], 2))
        pts = [a, j1, j2, j3]
        for i in range(3):
            q = ang(pts[i + 1] - pts[i]) - ang(R[i + 1] - R[i])
            t = [0, 0.35, 0.7, 1.0][i]
            o = pts[i].copy(); o[0] = lerp(x, tx, t)
            M[names[i]] = T(o) @ RX(q) @ T(-R[i])
        o = pts[3].copy(); o[0] = tx
        M[names[3]] = T(o) @ RX(heel) @ T(-R[3])

def gait(ph, duty, exc, lift, peak=0.45, slope=1.0, heel=(0.6, 1.2)):
    """where one foot is at phase ph: (dz, y, heel, swing 0..1). On the ground it moves back linearly."""
    ph %= 1.0
    if ph < duty:
        u = ph / duty; return exc * (0.5 - u), 0.0, heel[0] * ss(0.62, 1.0, u) ** 1.3, 0.0
    u = (ph - duty) / (1 - duty); m = -exc * (1 - duty) / duty * slope
    h00 = 2 * u**3 - 3 * u**2 + 1; h10 = u**3 - 2 * u**2 + u; h01 = -2 * u**3 + 3 * u**2; h11 = u**3 - u**2
    z = h00 * -0.5 * exc + h10 * m + h01 * 0.5 * exc + h11 * m
    w = u ** (math.log(0.5) / math.log(peak))
    y = lift * math.sin(math.pi * w) ** 1.25
    hl = heel[0] * (1 - ss(0, 0.25, u)) + heel[1] * math.sin(math.pi * min(1, u * 1.15)) ** 1.0 * (1 - ss(0.55, 0.95, u))
    return z, y, hl, math.sin(math.pi * u)

class Clips:
    def __init__(s, bones, J): s.bones = bones; s.rows = []; s.index = {}; s.piv = J
    def add(s, name, fn, frames, dur=0.0, stride=0.0, loop=True):
        s.index[name] = dict(row=len(s.rows), n=frames, dur=round(dur, 4), stride=round(stride, 4), loop=loop)
        for i in range(frames + (1 if loop else 0)):
            t = i / frames if loop else i / (frames - 1)
            M = fn(t % 1.0 if loop else t)
            s.rows.append(np.stack([M[b][:3, :4] for b in s.bones]).reshape(-1))

# ---------------------------------------------------------------- painting
def mixc(c, col, w): return c + (np.array(col, float) - c) * np.clip(w, 0, 1)[:, None]
def sm(a, b, x): t = np.clip((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t)
def blotch(V, f, seed=0.0):
    """soft random patches, 0..1"""
    r = np.random.RandomState(int(seed * 100) + 3); o = np.zeros(len(V))
    for i in range(6):
        k = r.normal(size=3); k *= f * (0.6 + 0.8 * r.rand()) / np.linalg.norm(k); o += np.sin(V @ k + r.rand() * 6.28)
    return np.clip(o / 5.0 + 0.5, 0, 1)
def sph(V, c, r, mirror_x=True):
    q = V.copy()
    if mirror_x: q[:, 0] = np.abs(q[:, 0])
    return 1 - np.linalg.norm(q - np.array(c), axis=1) / r

# ---------------------------------------------------------------- deer
HD = (0, -.055, .012)            # the head sits this much lower and further out than it was first drawn
def hd(p): return (p[0] + HD[0], p[1] + HD[1], p[2] + HD[2])
DEER_J = dict(pelvis=(0, .86, -.44), spine=(0, .86, -.04), chest=(0, .84, .32), neck1=(0, .90, .42), neck2=(0, 1.105, .60), head=hd((0, 1.36, .735)), jaw=hd((0, 1.345, .80)), ear=hd((.045, 1.425, .725)),
    tail1=(0, .93, -.66), tail2=(0, .83, -.73), shoulder=(.092, .80, .37), elbow=(.092, .585, .305), carpus=(.088, .345, .335), fetlockF=(.086, .105, .322), toeF=(.086, 0, .368),
    hip=(.085, .84, -.43), stifle=(.092, .62, -.27), hock=(.085, .405, -.56), fetlockH=(.084, .11, -.505), toeH=(.084, 0, -.455))

def deer(male):
    S = [
        Shape('chest', (0, .775, .27), rad=(.138, .205, .26), k=.08, soft=.05), Shape('chest', (0, .665, .43), r0=.085, k=.09, soft=.05),
        Shape('spine', (0, .775, -.07), rad=(.148, .172, .36), k=.09, soft=.05), Shape('pelvis', (0, .835, -.44), rad=(.122, .148, .225), k=.09, soft=.05),
        Shape('spine', (0, .945, .27), (0, .925, -.34), .042, .05, k=.08, soft=.05),
        Shape('neck1', (0, .845, .40), (0, 1.10, .585), .128, .082, k=.10, sx=.74, soft=.04), Shape('neck1', (0, .77, .455), (0, 1.02, .57), .085, .055, k=.08, sx=.8, soft=.04),
        Shape('neck2', (0, 1.10, .585), (0, 1.355, .715), .082, .060, k=.05, sx=.8, soft=.03),
        Shape('head', (0, 1.392, .765), rad=(.056, .06, .088), k=.035, rx=.25, soft=.014), Shape('head', (0, 1.385, .81), (0, 1.322, 1.005), .048, .027, k=.035, sx=.8, soft=.012),
        Shape('head', (0, 1.322, .99), rad=(.026, .024, .03), k=.02), Shape('head', (.030, 1.408, .815), r0=.020, k=.028),       # brow
        Shape('jaw', (0, 1.340, .79), (0, 1.292, .975), .034, .017, k=.022, sx=.8, soft=.010), Shape('head', (.024, 1.352, .80), r0=.03, k=.03),
        Shape('pelvis', (.062, .84, -.46), (.075, .70, -.36), .118, .085, k=.06, sx=.55, soft=.035),
        Shape('thighL', (.078, .77, -.42), (.088, .615, -.285), .100, .056, k=.06, sx=.56, soft=.03), Shape('thighL', (.074, .76, -.53), (.082, .61, -.43), .072, .042, k=.06, sx=.6, soft=.03),
        Shape('shankL', (.088, .615, -.29), (.086, .425, -.535), .058, .024, k=.035, sx=.8, soft=.016), Shape('shankL', (.085, .52, -.455), (.085, .425, -.58), .020, .013, k=.025),
        Shape('metaL', (.085, .415, -.565), (.084, .13, -.505), .0215, .0145, k=.02, sx=.9, soft=.012), Shape('metaL', (.085, .418, -.585), r0=.016, k=.02), Shape('metaL', (.084, .112, -.505), r0=.0195, k=.012),
        Shape('pawL', (.084, .105, -.503), (.084, .045, -.478), .016, .0165, k=.012, soft=.008), Shape('pawL', (.094, .032, -.468), (.093, .010, -.440), .0145, .0105, k=.006, soft=.008), Shape('pawL', (.074, .032, -.468), (.075, .010, -.440), .0145, .0105, k=.006, soft=.008),
        Shape('chest', (.078, .90, .285), (.096, .735, .40), .072, .066, k=.06, sx=.5, soft=.03), Shape('upperL', (.094, .74, .405), (.094, .60, .315), .064, .044, k=.05, sx=.62, soft=.025),
        Shape('foreL', (.092, .595, .305), (.088, .36, .333), .047, .025, k=.035, sx=.85, soft=.015), Shape('foreL', (.092, .59, .275), r0=.024, k=.035),
        Shape('foreL', (.088, .348, .338), r0=.0235, k=.015), Shape('cannonL', (.088, .335, .333), (.086, .125, .322), .0175, .0130, k=.016, soft=.01), Shape('cannonL', (.086, .107, .322), r0=.0185, k=.012),
        Shape('hoofL', (.086, .102, .324), (.086, .045, .348), .0155, .016, k=.012, soft=.008), Shape('hoofL', (.096, .032, .356), (.095, .010, .384), .0142, .0102, k=.006, soft=.008), Shape('hoofL', (.076, .032, .356), (.077, .010, .384), .0142, .0102, k=.006, soft=.008),
        Shape('tail1', (0, .925, -.64), (0, .845, -.715), .026, .032, k=.03, sx=1.0, soft=.02), Shape('tail2', (0, .845, -.715), (0, .755, -.748), .032, .010, k=.03, soft=.02),
    ]
    for q in S:
        if q.bone in ('head', 'jaw'): q.p0 = q.p0 + v3(*HD); q.p1 = q.p1 + v3(*HD)
        if q.bone == 'neck2': q.p1 = q.p1 + v3(*HD)
    if male:       # a heavier neck
        S += [Shape('neck1', (0, .80, .43), (0, 1.12, .60), .118, .088, k=.08, sx=.74, soft=.04), Shape('neck2', (0, 1.08, .60), (0, 1.30, .71), .09, .058, k=.06, sx=.8, soft=.03)]
    S = mirror(S)
    V, N, F = sculpt(S, .0085, 3000)
    m = Model(QUAD); W = weights(S, V, QUAD); ao = occlusion(S, V, N)
    V0 = V; hw = sm(1.12, 1.24, V[:, 1]) * sm(.5, .6, V[:, 2]); V = V - np.array(HD) * hw[:, None]         # paint in the first drawing's place
    x = np.abs(V[:, 0]); y = V[:, 1]; z = V[:, 2]
    c = np.tile(np.array([.455, .365, .28]), (len(V), 1))
    c = mixc(c, (.31, .245, .19), sm(.86, 1.0, y) * sm(.62, .2, np.abs(z)) * .8)                  # darker along the back
    c = mixc(c, (.385, .30, .225), blotch(V, 16) * .5)
    c = mixc(c, (.52, .43, .335), sm(.5, .3, y) * .7)                                              # legs pale to tan
    belly = sm(.1, -.7, N[:, 1]) * sm(.55, .66, y) * (np.abs(z) < .62) * (y < .9)
    c = mixc(c, (.80, .74, .63), belly * .95)
    c = mixc(c, (.78, .71, .60), sm(.03, -.35, N[:, 0] * np.sign(V[:, 0])) * sm(.35, .5, y) * (y < .78) * .8)   # inside of the legs
    c = mixc(c, (.84, .79, .70), sm(-.62, -.67, z) * sm(.62, .74, y) * sm(-.1, -.5, N[:, 2]) * sm(.075, .04, x))        # rump
    c = mixc(c, (.78, .71, .60), sm(.0, .35, N[:, 2] - .6 * N[:, 1]) * sm(1.32, 1.24, y) * sm(1.10, 1.2, y) * sm(.045, .02, x) * (z > .6))         # throat
    tail = z < -.66; under = sm(.2, -.4, N[:, 2] * -1 + 0.0 * y); c = mixc(c, (.90, .87, .80), tail * (y < .93) * sm(.35, -.1, -N[:, 2]))
    c = mixc(c, (.29, .22, .165), tail * sm(.35, .8, -N[:, 2]) * .6)
    head = y > 1.27; mz = z * .93 - y * .35                                                       # along the face
    c = mixc(c, (.34, .27, .21), head * sm(.03, .015, x) * sm(.80, .84, z) * sm(1.0, .93, z) * (N[:, 1] > .2) * .7)
    c = mixc(c, (.74, .67, .56), head * sm(.945, .955, z) * sm(.985, .972, z) * .85)                # pale ring behind the nose
    c = mixc(c, (.76, .69, .58), head * sm(.0, -.6, N[:, 1]) * (z > .76) * .9)                       # chin
    c = mixc(c, (.045, .038, .035), head * sm(.988, .998, z) * sm(1.302, 1.312, y))                                       # nose
    c = mixc(c, (.70, .62, .50), sm(0, .45, sph(V, (.05, 1.402, .823), .036)) * .8)                # eye ring
    c = mixc(c, (.12, .10, .085), sm(.052, .044, y))                                               # hooves
    c *= ao[:, None]
    fur = np.full(len(V), .016); fur = np.where(y < .55, .005, fur); fur = np.where(head, .005, fur); fur = np.where((z > .4) & (y > .78) & (y < 1.27), .022, fur)
    fur = np.where((z < -.6) & (y > .7), .03, fur); fur = np.where(tail, .032, fur); fur = np.where(y < .075, 0, fur); fur = np.where(head & (z > .95), .0015, fur)
    gloss = np.where(head & (z > .99) & (y > 1.30), .6, np.where(y < .05, .35, 0.0))
    look = np.clip(sm(.82, 1.36, y) * sm(.36, .62, z), 0, 1)
    V = V0; n0 = len(m.P); m.add(V, N, F, c, fur, gloss, look, W=W, tint=np.where(y < .06, 0, .9))
    for sx in (1, -1):
        e = 'earL' if sx > 0 else 'earR'
        a, b = ear((sx * .040, 1.425, .728), (sx * .150, 1.535, .690), (sx * .35, .25, 1.0), .078, .95)
        for k, (v, n, f) in enumerate((a, b)):
            t = np.linalg.norm(v - np.array((sx * .040, 1.425, .728)), axis=1) / .16
            col = np.tile((.39, .31, .24), (len(v), 1)) if k == 0 else mixc(np.tile((.72, .62, .53), (len(v), 1)), (.34, .27, .21), sm(.65, 1, t))
            col = mixc(col, (.16, .11, .08), sm(.8, 1.0, t))
            m.add(v, n, f, col * (1 if k == 0 else .85), .006 if k == 0 else .012, 0, 1, bone=e, tint=.8 if k == 0 else 0)
        v, n, f = ball((sx * .0445, 1.404, .826), (.0135, .0155, .0165), 10, 6); m.add(v, n, f, (.028, .017, .012), 0, 1, 1, bone='head')
        v, n, f = ball((sx * .0445, 1.4175, .826), (.0165, .0065, .019), 8, 4); m.add(v, n, f, (.22, .155, .10), .002, 0, 1, bone='head')     # lid
        v, n, f = ball((sx * .0125, 1.322, 1.0155), (.0065, .005, .005), 6, 3); m.add(v, n, f, (.012, .01, .01), 0, .3, 1, bone='head')
    if male:
        horn = (.62, .52, .38)
        for sx in (1, -1):
            beam = [(.030, 1.440, .755), (.052, 1.490, .735), (.105, 1.560, .700), (.165, 1.640, .690), (.205, 1.735, .735), (.205, 1.815, .815), (.180, 1.850, .885)]
            beam = [(p[0] * sx, p[1], p[2]) for p in beam]
            v, n, f = tube(beam, [.0165, .0135, .0125, .0115, .010, .0075, .003], 7)
            def hc(v): t = np.linalg.norm(v - np.array(beam[0]), axis=1); return mixc(np.tile(horn, (len(v), 1)) * .55, (.80, .74, .62), sm(.05, .45, t)) * (.85 + .3 * blotch(v, 90)[:, None])
            m.add(v, n, f, hc(v), 0, .3, 1, bone='head')
            for i, tip, r in ((2, (.060, 1.655, .800), .009), (3, (.115, 1.800, .770), .009), (4, (.190, 1.900, .770), .008), (1, (.030, 1.555, .800), .0075)):
                b = v3(*beam[i]); q = v3(tip[0] * sx, tip[1], tip[2]); mid = (b + q) / 2 + v3(0, -.012, .018)
                v, n, f = tube([b, mid, q], [r, r * .8, r * .22], 6); m.add(v, n, f, hc(v), 0, .3, 1, bone='head')
            v, n, f = ball((sx * .031, 1.446, .754), (.021, .011, .021), 8, 4); m.add(v, n, f, np.array(horn) * .5, 0, .1, 1, bone='head')
    for i in range(n0 + 1, len(m.P)): m.P[i] = m.P[i] + np.array(HD)
    return m.done()

def quad_clips(Q, P):
    """the clips a deer and a wolf share, tuned by the dictionary P"""
    C = Clips(QUAD, Q); z4 = {l: (0, 0) for l in LEGS}; stand = P.get('stand', z4)
    nk = P['neck']; tl = P['tail']
    def add_gait(name, stride, off, dutyF, dutyH, liftF, liftH, foldF, fn, frames=32, slope=1.0, zF=0.0, zH=0.0, heelF=(.55, 1.5), heelH=(.6, 1.0), glide=(.30, .16)):
        def f(t, extra=0.0):
            feet = {}; heel = {}; fold = {}
            for l in LEGS:
                hind = l[0] == 'h'; d = dutyH if hind else dutyF
                z, y, hl, sw = gait(t + off[l], d, stride * d, liftH if hind else liftF, .42 if hind else .5, slope, heelH if hind else heelF)
                feet[l] = (z + (zH if hind else zF), y); heel[l] = hl; fold[l] = foldF * (sw ** .8) if not hind else 0
            q = fn(t); q['bob'] += extra; return Q.pose(feet=feet, heel=heel, fold=fold, **q)
        # sink the body just as much as it takes for every standing foot to reach
        keep = Q.glide, Q.maxglide; Q.glide, Q.maxglide = glide
        extra = [0.0]; f0 = f; f = lambda t: f0(t, extra[0])
        for k in range(14):
            Q.reach_err = 0; Q.worst = {}
            for i in range(frames): f(i / frames)
            if Q.reach_err < .003 or k == 13: break
            extra[0] -= .005
        C.add(name, f, frames, stride=stride); Q.glide, Q.maxglide = keep
        if extra[0] < 0: print('   %s: body lowered %.0f mm, %.0f mm short %s' % (name, -extra[0] * 1000, Q.reach_err * 1000, Q.worst))
    walk = {'hindL': 0, 'foreL': -.25, 'hindR': -.5, 'foreR': -.75}
    trot = {'hindL': 0, 'foreR': 0.0, 'hindR': .5, 'foreL': .5}
    g = P['gallop_off']
    add_gait('walk', P['walk'], walk, .62, .63, P['lift'], P['lift'] * .8, 1.25, lambda t: dict(bob=P['walk_bob'] + .008 * wave(t, 2, .1), sway=.010 * wave(t, 1, .1), roll=.025 * wave(t, 1, .35), pitch=.012 * wave(t, 2, .3),
        neck=(nk['walk'][0] + .045 * wave(t, 2, .15), nk['walk'][1] + .02 * wave(t, 2, .05), nk['walk'][2] - .05 * wave(t, 2, .15)), ears=P['ears'], tail=(tl['walk'][0] + .05 * wave(t, 2), tl['walk'][1]), tailyaw=.10 * wave(t, 1), headyaw=.03 * wave(t, 1)))
    add_gait('trot', P['trot'], trot, .40, .40, P['lift'] * 1.5, P['lift'] * 1.1, 1.6, lambda t: dict(bob=P['trot_bob'] + .024 * wave(t, 2, -.02), pitch=.015 * wave(t, 2, .2), roll=.02 * wave(t, 1, .2),
        neck=(nk['trot'][0] + .03 * wave(t, 2, .3), nk['trot'][1], nk['trot'][2] - .03 * wave(t, 2, .3)), ears=P['ears'], tail=(tl['trot'][0] + .08 * wave(t, 2, .2), tl['trot'][1]), tailyaw=.08 * wave(t, 1)), slope=.9)
    def gal(t):
        fx = wave(t, 1, P['flex_o'])            # +1 gathered (rounded back), -1 stretched out
        return dict(bob=P['gal_bob'] + P['gal_hop'] * wave(t, 2, P['hop_o']), pitch=P['gal_pitch'] * wave(t, 1, P['pitch_o']), flex=P['flex'] * fx, surge=.0,
            neck=(nk['gallop'][0] + .16 * wave(t, 1, P['pitch_o'] + .5), nk['gallop'][1] - .06 * fx, nk['gallop'][2] + .05 * fx), ears=P['ears_back'], tail=(tl['gallop'][0] + .15 * wave(t, 1, .3), tl['gallop'][1] + .1 * wave(t, 1, .1)), tailyaw=.06 * wave(t, 1, .2))
    add_gait('gallop', P['gallop'], g, P['gal_duty'], P['gal_duty'], P['lift'] * 2.6, P['lift'] * 2.0, 2.0, gal, slope=.42, zF=P.get('gal_zF', 0), zH=P.get('gal_zH', 0), heelF=(.7, 1.9), heelH=(.75, 1.5), glide=(.42, .24))
    return C, stand

def bell(a, b, x): return math.sin(math.pi * min(1, max(0, (x - a) / (b - a)))) ** 2

def deer_clips():
    Q = Quad(DEER_J)
    P = dict(neck=dict(walk=(.10, .05, .02), trot=(-.05, -.05, .06), gallop=(.28, .16, -.16)), tail=dict(walk=(.05, .05), trot=(.55, .25), gallop=(1.75, .35)), ears=(0, 0), ears_back=(-.55, -.55),
        walk=1.30, trot=2.45, gallop=4.7, lift=.085, walk_bob=-.022, trot_bob=-.012, gal_bob=.0, gal_hop=.055, hop_o=-.44, gal_pitch=.13, pitch_o=-.35, flex=.40, flex_o=-.60, gal_duty=.155,
        gallop_off={'hindL': 0.0, 'hindR': -.07, 'foreL': -.42, 'foreR': -.52}, gal_zF=.02, gal_zH=.10)
    C, _ = quad_clips(Q, P)
    st = {'foreL': (.03, 0), 'foreR': (-.05, 0), 'hindL': (-.06, 0), 'hindR': (.05, 0)}
    fl = lambda t, a: (bell(a, a + .05, t) + .7 * bell(a + .06, a + .10, t))
    C.add('idle', lambda t: Q.pose(bob=-.010 + .003 * wave(t, 2), sway=.012 * wave(t), roll=.012 * wave(t), neck=(-.04 + .02 * wave(t, 2, .2), .02, .04 + .03 * wave(t, 1, .4)), headyaw=.10 * wave(t, 1, .2), neckyaw=.06 * wave(t, 1, .1),
        ears=(-.45 * fl(t, .22), -.45 * fl(t, .61)), earturn=(.5 * bell(.5, .75, t), .6 * bell(.1, .4, t)), tail=(.05, .05), tailyaw=.55 * (fl(t, .35) - fl(t, .8)), feet=st), 96, 6.0)
    # one forefoot forward, muzzle in the grass, tearing and chewing
    gz = {'foreL': (.20, 0), 'foreR': (-.10, 0), 'hindL': (-.10, 0), 'hindR': (.08, 0)}
    def graze(t):
        tug = bell(.10, .16, t) + bell(.30, .36, t) + bell(.55, .61, t) + bell(.78, .84, t)
        return Q.pose(bob=-.045, pitch=.07, neck=(1.60 + .02 * wave(t, 2), .52 - .07 * tug, -.62 + .10 * tug), neckyaw=.10 * wave(t), headyaw=.12 * wave(t, 1, .15), jaw=.10 * max(0, wave(t, 14)) + .1 * tug,
            ears=(-.2 - .4 * fl(t, .45), -.2 - .4 * fl(t, .9)), earturn=(.4, .4 + .5 * bell(.2, .5, t)), tail=(.03, .05), tailyaw=.6 * (fl(t, .2) - fl(t, .68)), feet=gz)
    C.add('graze', graze, 112, 7.0)
    C.add('alert', lambda t: Q.pose(bob=.006, neck=(-.28, -.10, .30), headyaw=.02 * wave(t), ears=(.12, .12), earturn=(-.35 + .2 * bell(.3, .5, t), -.35 + .25 * bell(.6, .9, t)), tail=(.5, .1), tailyaw=.1 * fl(t, .5), feet=st), 48, 3.0)
    def hit(t):
        k = math.exp(-t * 4) * ss(0, .12, t); return Q.pose(bob=-.10 * k, pitch=-.10 * k, roll=.08 * k, flex=.35 * k, neck=(-.35 * k, -.2 * k, .3 * k), ears=(-.6 * k, -.6 * k), tail=(.6 * k, 0), feet=st)
    C.add('hit', hit, 18, .55, loop=False)
    die_clip(C, Q, st, h=.135, legs=.55, neckdroop=(.10, .10), tailp=(.2, .2))
    return C

def die_clip(C, Q, st, h, legs, neckdroop, tailp, name='die', dur=1.5):
    mid = (Q.J['pelvis'] + Q.J['chest']) * .5; cy = mid[1] - .06
    def die(t):
        k = ss(0, .42, t); r = ss(.26, .74, t); s = ss(.6, 1, t); bounce = .03 * bell(.70, .84, t)
        # the legs give, the body goes down and over onto its side, the neck follows
        down = cy * .42 * k * (1 - r)
        feet = {}; heel = {}; fold = {}
        for i, l in enumerate(LEGS):
            hind = l[0] == 'h'; up = l[-1] == 'L'
            zz = (.10 if hind else -.12) * k + (-.10 if hind else .16) * s * (1 if up else .4)
            lift = down * (1 - r) + (.10 + .05 * i) * bell(.3, .8, t) + r * (.16 if up else .11)
            feet[l] = (st[l][0] * (1 - k) + zz, lift); heel[l] = .7 * r; fold[l] = .9 * k * (1 - .45 * s)
        a = -math.pi / 2 * r
        G = T(v3(.16 * r, cy * (1 - r) + (h + bounce) * r - 0, 0)) @ RZ(a) @ T(v3(0, -cy, 0)) @ T(v3(0, -down * (1 - r), 0))
        dr = s
        return Q.pose(pitch=.10 * bell(0, .5, t), roll=0, neck=(.35 * k - .30 * r, .15 * k - .1 * s, .1), neckyaw=-neckdroop[0] * 2 * dr, headyaw=-neckdroop[1] * dr, ears=(-.4 * k, -.4 * k), tail=tailp, jaw=.12 * s,
            feet=feet, heel=heel, fold=fold, splay={'foreL': -legs * .42 * s, 'hindL': -legs * .42 * s, 'foreR': .04 * s, 'hindR': .04 * s}, G=G)
    C.add(name, die, 40, dur, loop=False)

# ---------------------------------------------------------------- wolf
WOLF_J = dict(pelvis=(0, .66, -.36), spine=(0, .67, -.02), chest=(0, .64, .26), neck1=(0, .69, .33), neck2=(0, .795, .47), head=(0, .88, .575), jaw=(0, .853, .615), ear=(.046, .955, .585),
    tail1=(0, .69, -.51), tail2=(0, .52, -.62), shoulder=(.080, .64, .29), elbow=(.085, .435, .222), carpus=(.080, .205, .243), fetlockF=(.080, .052, .232), toeF=(.083, 0, .300),
    hip=(.070, .65, -.35), stifle=(.082, .45, -.215), hock=(.077, .245, -.465), fetlockH=(.079, .055, -.42), toeH=(.081, 0, -.350))

def paw(bone, x, z, top):
    r = [Shape(bone, (x, top, z - .066), (x + .001, .030, z - .030), .023, .025, k=.02, soft=.01)]
    for dx, dz in ((-.021, -.012), (-.008, .002), (.009, .002), (.023, -.013)):
        r.append(Shape(bone, (x + dx * .7, .026, z - .030), (x + dx, .0135, z + dz), .0125, .0115, k=.008, soft=.01))
    return r

def wolf():
    S = [
        Shape('chest', (0, .585, .215), rad=(.112, .165, .205), k=.07, soft=.045), Shape('chest', (0, .54, .335), r0=.070, k=.07, soft=.04),
        Shape('spine', (0, .600, -.06), rad=(.108, .125, .29), k=.08, soft=.05), Shape('pelvis', (0, .635, -.355), rad=(.092, .110, .165), k=.08, soft=.045),
        Shape('spine', (0, .715, .20), (0, .70, -.28), .045, .045, k=.07, soft=.05),
        Shape('neck1', (0, .655, .31), (0, .765, .455), .125, .104, k=.08, sx=.86, soft=.04), Shape('neck2', (0, .765, .455), (0, .868, .565), .104, .078, k=.05, sx=.92, soft=.03),
        Shape('neck2', (.035, .80, .545), r0=.062, k=.05, soft=.025),                                                                                                # the ruff under the cheeks
        Shape('head', (0, .905, .622), rad=(.066, .058, .080), k=.03, rx=.12, soft=.014), Shape('head', (.036, .876, .632), r0=.038, k=.035, soft=.014),
        Shape('head', (0, .896, .675), (0, .872, .800), .040, .0255, k=.03, sx=.88, soft=.012), Shape('head', (0, .886, .802), rad=(.0185, .0155, .018), k=.012),
        Shape('head', (.026, .925, .662), r0=.017, k=.022),
        Shape('pelvis', (.055, .64, -.37), (.068, .55, -.30), .090, .068, k=.05, sx=.6, soft=.03),
        Shape('thighL', (.066, .60, -.34), (.080, .452, -.225), .082, .046, k=.05, sx=.62, soft=.025), Shape('thighL', (.064, .58, -.42), (.075, .47, -.33), .055, .034, k=.045, sx=.65, soft=.025),
        Shape('shankL', (.080, .45, -.225), (.078, .262, -.44), .045, .0195, k=.03, sx=.85, soft=.014), Shape('shankL', (.077, .36, -.38), (.077, .262, -.478), .017, .012, k=.02),
        Shape('metaL', (.077, .252, -.468), (.079, .075, -.425), .0195, .0165, k=.018, soft=.011), Shape('metaL', (.077, .262, -.482), r0=.0145, k=.014),
        Shape('chest', (.066, .68, .235), (.082, .58, .315), .066, .058, k=.05, sx=.55, soft=.03), Shape('upperL', (.082, .585, .305), (.086, .455, .235), .056, .041, k=.045, sx=.68, soft=.022),
        Shape('foreL', (.086, .445, .222), (.081, .222, .242), .038, .021, k=.03, sx=.88, soft=.014), Shape('foreL', (.086, .447, .198), r0=.022, k=.03),
        Shape('foreL', (.080, .210, .247), r0=.0205, k=.014), Shape('cannonL', (.080, .195, .242), (.080, .075, .232), .0185, .0175, k=.015, soft=.01),
        Shape('tail1', (0, .690, -.49), (0, .53, -.61), .032, .050, k=.04, soft=.03), Shape('tail2', (0, .53, -.61), (0, .30, -.665), .050, .016, k=.04, soft=.03),
    ] + paw('hoofL', .083, .285, .07) + paw('pawL', .081, -.365, .07)
    JAW = [Shape('jaw', (0, .846, .625), (0, .842, .775), .030, .0165, k=.02, sx=.80, soft=.01), Shape('jaw', (.022, .853, .635), r0=.020, k=.02)]
    S = mirror(S); JAW = mirror(JAW)
    V, N, F = sculpt(S, .0072, 3000); Vj, Nj, Fj = sculpt(JAW, .004, 220)
    m = Model(QUAD); ao = occlusion(S, V, N)
    def paint(V, N, jaw=False):
        x = np.abs(V[:, 0]); y = V[:, 1]; z = V[:, 2]
        c = np.tile(np.array([.475, .45, .415]), (len(V), 1))
        c = mixc(c, (.385, .37, .35), blotch(V, 20) * .7)
        back = sm(.61, .74, y + .03 * blotch(V, 30)) * sm(.40, .10, np.abs(z + .02) - .20)
        c = mixc(c, (.215, .21, .205), back * .85 * sm(-.2, .5, N[:, 1] + .25 * blotch(V, 40, 2)))
        c = mixc(c, (.27, .255, .24), sm(.18, .30, z) * sm(.56, .63, z * 0 + y) * sm(.50, .38, z) * .55)              # a darker cape over the shoulders
        c = mixc(c, (.735, .69, .61), sm(.05, -.65, N[:, 1]) * (y > .40) * (z < .6) * .85)
        c = mixc(c, (.575, .54, .48), sm(.46, .33, y) * (z > -.52) * .9)                                                # legs buff
        c = mixc(c, (.68, .65, .59), sm(-.05, -.5, N[:, 0] * np.sign(V[:, 0])) * sm(.52, .4, y) * (z > -.52) * .7)
        c = mixc(c, (.34, .30, .26), sm(.30, .8, N[:, 2]) * sm(.40, .30, y) * sm(.16, .24, y) * (z > .1) * .55)            # the dark line down the forelegs
        tail = (z < -.50) & (y < .72)
        c = mixc(c, (.42, .385, .34), tail * .8); c = mixc(c, (.20, .185, .175), tail * np.clip(sm(.2, -.7, N[:, 2]) * .65 + sm(.38, .32, y), 0, 1) * .9)
        h = z > .54; f = sm(.555, .60, z)
        c = mixc(c, (.375, .34, .305), f * sm(.885, .915, y) * sm(.80, .70, z) * .9)                                    # crown and bridge
        c = mixc(c, (.55, .485, .41), f * sm(.02, .035, x) * sm(.905, .885, y + .25 * (z - .66)) * .8)                 # tawny sides of the muzzle
        c = mixc(c, (.80, .765, .70), f * np.clip(sm(.878, .860, y - .0 * z) + sm(.045, .06, x) * sm(.90, .87, y), 0, 1) * .95)   # cheeks and lips
        c = mixc(c, (.80, .765, .70), sm(.3, .8, N[:, 2]) * sm(.60, .56, z) * sm(.45, .5, z) * sm(.80, .74, y) * .6)   # throat
        c = mixc(c, (.78, .73, .65), sm(.4, 1, sph(V, (.036, .943, .672), .024)) * .8)                                  # pale spot over each eye
        c = mixc(c, (.10, .085, .075), sm(.15, .7, sph(V, (.0385, .918, .683), .022)))
        if not jaw: c = mixc(c, (.035, .03, .03), sm(.797, .804, z) * sm(.868, .876, y))
        fur = np.full(len(V), .030); fur = np.where((z > .26) & (z < .60), .046, fur); fur = np.where(y < .42, .012, fur); fur = np.where(y < .2, .006, fur)
        fur = np.where(tail, .055 * sm(.24, .34, y) + .02, fur); fur = np.where(h & (z > .60), .014, fur); fur = np.where(h & (z > .665), .0045, fur); fur = np.where(h & (z > .79), 0, fur)
        fur = np.where(back > .4, np.maximum(fur, .040), fur)
        gloss = np.where(h & (z > .803) & (y > .875) & (not jaw), .65, 0)
        look = np.clip(sm(.60, .88, y) * sm(.32, .53, z), 0, 1)
        return c, fur, gloss, look
    c, fur, gloss, look = paint(V, N); c *= ao[:, None]
    mouth = sm(-.55, -.85, N[:, 1]) * (V[:, 2] > .675) * (V[:, 2] < .795) * (V[:, 1] < .872); c = mixc(c, (.25, .08, .075), mouth); gloss = np.maximum(gloss, mouth * .5); fur = np.where(mouth > .2, 0, fur)
    m.add(V, N, F, c, fur, gloss, look, W=weights(S, V, QUAD), tint=np.where(V[:, 1] < .03, .4, .9))
    c, fur, gloss, look = paint(Vj, Nj, True)
    c = mixc(np.tile((.70, .665, .61), (len(Vj), 1)), (.13, .11, .10), sm(.10, .45, Nj[:, 1]) * sm(.6, .45, Nj[:, 1])); c = mixc(c, (.30, .09, .085), sm(.45, .7, Nj[:, 1]))
    m.add(Vj, Nj, Fj, c, np.where(Nj[:, 1] < 0, .004, 0), sm(.4, .7, Nj[:, 1]) * .5, 1, bone='jaw', tint=.5)
    v, n, f = ball((0, .861, .72), (.0145, .0075, .062), 8, 6); m.add(v, n, f, (.52, .20, .19), 0, .55, 1, bone='jaw')      # tongue
    ivory = (.86, .82, .70)
    for sx in (1, -1):
        v, n, f = tube([(sx * .0125, .866, .782), (sx * .0135, .852, .785), (sx * .0135, .842, .781)], [.0042, .0034, .0008], 5); m.add(v, n, f, ivory, 0, .6, 1, bone='head')
        v, n, f = tube([(sx * .0115, .852, .768), (sx * .0125, .866, .771), (sx * .0125, .875, .768)], [.0040, .0032, .0008], 5); m.add(v, n, f, ivory, 0, .6, 1, bone='jaw')
        for i in range(4):
            zz = .752 - i * .019; v, n, f = tube([(sx * (.0165 + i * .0025), .868, zz), (sx * (.0165 + i * .0025), .858, zz)], [.0045, .0012], 4); m.add(v, n, f, ivory, 0, .5, 1, bone='head')
            zz = .744 - i * .019; v, n, f = tube([(sx * (.0145 + i * .0025), .853, zz), (sx * (.0145 + i * .0025), .863, zz)], [.0042, .0012], 4); m.add(v, n, f, ivory, 0, .5, 1, bone='jaw')
        e = 'earL' if sx > 0 else 'earR'
        for k, (v, n, f) in enumerate(ear((sx * .043, .935, .590), (sx * .072, 1.052, .578), (sx * .45, .05, 1.0), .072, 1.0, point=2.2)):
            t = np.linalg.norm(v - np.array((sx * .043, .935, .590)), axis=1) / .12
            col = mixc(np.tile((.45, .365, .285), (len(v), 1)), (.20, .175, .155), sm(.55, 1, t)) if k == 0 else mixc(np.tile((.70, .63, .54), (len(v), 1)), (.36, .30, .25), sm(.7, 1, t))
            m.add(v, n, f, col, .012 if k == 0 else .016, 0, 1, bone=e, tint=.7)
        v, n, f = ball((sx * .0355, .9175, .6845), (.0092, .0092, .0092), 10, 6); m.add(v, n, f, (.62, .40, .10), 0, .95, 1, bone='head')
        v, n, f = ball((sx * .0385, .9180, .6905), (.0043, .0046, .0042), 8, 5); m.add(v, n, f, (.01, .01, .01), 0, 1, 1, bone='head')
        v, n, f = ball((sx * .0350, .9262, .6825), (.0125, .0052, .0125), 8, 4); m.add(v, n, f, (.16, .135, .115), .002, 0, 1, bone='head')
        v, n, f = ball((sx * .0075, .888, .8175), (.0045, .0040, .0035), 6, 3); m.add(v, n, f, (.008, .007, .007), 0, .3, 1, bone='head')
    return m.done()

def wolf_clips():
    Q = Quad(WOLF_J)
    P = dict(neck=dict(walk=(.16, .10, -.12), trot=(.12, .08, -.14), gallop=(.30, .16, -.26)), tail=dict(walk=(-.05, .05), trot=(.15, .15), gallop=(.85, .30)), ears=(0, 0), ears_back=(-.5, -.5),
        walk=1.12, trot=1.80, gallop=3.45, lift=.075, walk_bob=-.018, trot_bob=-.012, gal_bob=-.008, gal_hop=.040, hop_o=-.44, gal_pitch=.12, pitch_o=-.35, flex=.52, flex_o=-.60, gal_duty=.165,
        gallop_off={'hindL': 0.0, 'hindR': -.08, 'foreL': -.43, 'foreR': -.53}, gal_zF=.01, gal_zH=.08)
    C, _ = quad_clips(Q, P)
    st = {'foreL': (.025, 0), 'foreR': (-.03, 0), 'hindL': (-.05, 0), 'hindR': (.04, 0)}
    fl = lambda t, a: (bell(a, a + .06, t) + .7 * bell(a + .07, a + .12, t))
    C.add('idle', lambda t: Q.pose(bob=-.010 + .003 * wave(t, 3), sway=.008 * wave(t), neck=(.02 + .03 * wave(t, 1, .2), .02, .05 + .03 * wave(t, 2, .4)), headyaw=.16 * wave(t, 1, .2), neckyaw=.12 * wave(t, 1, .1), ears=(-.35 * fl(t, .3), -.35 * fl(t, .7)),
        jaw=.10 + .05 * wave(t, 14), tail=(-.04, .04), tailyaw=.14 * wave(t, 2), feet=st), 96, 6.0)
    # head low, back up, teeth out
    th = {'foreL': (.06, 0, .02), 'foreR': (.02, 0, -.02), 'hindL': (-.10, 0), 'hindR': (-.02, 0)}
    C.add('threat', lambda t: Q.pose(bob=-.055 + .004 * wave(t, 4), pitch=.03, flex=.10, sway=.012 * wave(t, 2), neck=(.38 + .02 * wave(t, 4), .22, -.52), headyaw=.05 * wave(t, 1), ears=(-.55, -.55), earturn=(-.2, -.2), jaw=.20 + .05 * wave(t, 8),
        tail=(.30, .15), tailyaw=.08 * wave(t, 2), feet=th), 48, 2.4)
    Q.reach_err = 0
    walk = {'hindL': 0, 'foreL': -.25, 'hindR': -.5, 'foreR': -.75}
    def stalk(t):
        feet = {}; heel = {}; fold = {}
        for l in LEGS:
            hind = l[0] == 'h'; z, y, hl, sw = gait(t + walk[l], .66, 1.0 * .66, .06, .5, 1.0, (.5, 1.2)); feet[l] = (z, y); heel[l] = hl; fold[l] = 1.2 * sw if not hind else 0
        return Q.pose(bob=-.115 + .008 * wave(t, 2), pitch=.04, sway=.010 * wave(t), roll=.03 * wave(t, 1, .3), neck=(.52, .16, -.52 - .03 * wave(t, 2)), ears=(.05, .05), tail=(-.05, .0), tailyaw=.05 * wave(t), feet=feet, heel=heel, fold=fold)
    C.add('stalk', stalk, 32, stride=1.0)
    # a spring forward off the hind legs, jaws shut on the last third, and back
    def bite(t):
        k = bell(0, .30, t); j = ss(.18, .42, t) * (1 - ss(.55, .95, t)); s = ss(.42, .47, t)
        shake = math.sin(t * 60) * bell(.46, .75, t)
        feet = {'foreL': (.10 * j, .14 * bell(.2, .6, t)), 'foreR': (.02 * j, .20 * bell(.2, .62, t)), 'hindL': (-.16 * j - .05, 0), 'hindR': (-.08 * j, 0)}
        return Q.pose(bob=-.07 * k + .015 * j, surge=.11 * j - .03 * k, pitch=-.24 * j + .08 * k, flex=.22 * k - .10 * j, neck=(.30 * k - .12 * j, .10, -.22 - .15 * j * (1 - s)), neckyaw=.10 * shake, headroll=.35 * shake, ears=(-.6, -.6), jaw=.72 * bell(.12, .47, t) + .10,
            tail=(.35, .2), feet=feet, fold={'foreL': 1.0 * bell(.2, .6, t), 'foreR': 1.1 * bell(.2, .62, t)})
    C.add('bite', bite, 32, .75, loop=False)
    C.add('howl', lambda t: (lambda u: Q.pose(bob=-.02 * u, pitch=-.03 * u, neck=(-.30 * u, -.42 * u, -.72 * u), ears=(-.55 * u, -.55 * u), jaw=.30 * u * (1 - .25 * wave(t, 3)), tail=(-.05, 0), feet=st))(ss(0, .16, t) * (1 - ss(.86, 1, t))), 56, 4.2, loop=False)
    def eat(t):
        tug = bell(.12, .22, t) + bell(.42, .52, t) + bell(.70, .82, t)
        return Q.pose(bob=-.10, pitch=.13, neck=(1.10 - .16 * tug, .35, -.25 + .12 * tug), neckyaw=.18 * wave(t), headroll=.35 * wave(t, 3) * tug, headyaw=.12 * wave(t, 1, .3), jaw=.18 * max(0, wave(t, 9)), ears=(-.3, -.3), tail=(-.02, 0), tailyaw=.1 * wave(t, 1), feet=th)
    C.add('eat', eat, 80, 4.0)
    rs = {'foreL': (.17, .0), 'foreR': (.14, .0), 'hindL': (.20, 0, .03), 'hindR': (.17, 0, -.03)}
    C.add('rest', lambda t: Q.pose(bob=-.385 + .004 * wave(t, 2), pitch=-.05, neck=(-.05, -.02, .10 + .02 * wave(t, 1)), headyaw=.12 * wave(t, 1, .1), neckyaw=.1 * wave(t), ears=(-.35 * fl(t, .3), 0), jaw=.05, tail=(.45, .15), tailyaw=.35, feet=rs, heel={'foreL': .9, 'foreR': .9}), 64, 5.0)
    def hit(t):
        k = math.exp(-t * 4) * ss(0, .12, t); return Q.pose(bob=-.09 * k, pitch=-.08 * k, roll=.12 * k, flex=.3 * k, neck=(-.2 * k, -.2 * k, .3 * k), headyaw=.7 * k, ears=(-.7 * k, -.7 * k), jaw=.5 * k, tail=(-.2 * k, -.2 * k), feet=st)
    C.add('hit', hit, 18, .5, loop=False)
    die_clip(C, Q, st, h=.105, legs=.5, neckdroop=(.10, .05), tailp=(.1, .1), dur=1.3)
    return C

# ---------------------------------------------------------------- rabbit
RABBIT_J = dict(pelvis=(0, .125, -.095), spine=(0, .140, -.01), chest=(0, .112, .080), neck1=(0, .128, .105), neck2=(0, .145, .125), head=(0, .158, .142), jaw=(0, .152, .170), ear=(.013, .200, .142),
    tail1=(0, .110, -.160), tail2=(0, .118, -.180), shoulder=(.030, .112, .082), elbow=(.032, .064, .050), carpus=(.028, .030, .078), fetlockF=(.027, .012, .088), toeF=(.027, 0, .108),
    hip=(.040, .115, -.075), stifle=(.054, .076, -.010), hock=(.046, .026, -.112), fetlockH=(.046, .011, -.050), toeH=(.046, 0, -.012))

def rabbit():
    S = [
        Shape('pelvis', (0, .112, -.078), rad=(.060, .072, .086), k=.03, soft=.022), Shape('spine', (0, .112, -.01), rad=(.054, .062, .085), k=.04, soft=.022), Shape('chest', (0, .102, .062), rad=(.046, .054, .062), k=.035, soft=.018),
        Shape('neck1', (0, .118, .090), (0, .148, .128), .042, .032, k=.025, soft=.012), Shape('neck2', (0, .145, .122), r0=.031, k=.02, soft=.012),
        Shape('head', (0, .172, .158), rad=(.0275, .029, .037), k=.014, rx=.35, soft=.007), Shape('head', (0, .164, .182), (0, .156, .200), .0195, .0125, k=.012, soft=.007), Shape('head', (.012, .157, .180), r0=.013, k=.012, soft=.007),
        Shape('jaw', (0, .150, .168), (0, .147, .190), .012, .008, k=.010, soft=.005),
        Shape('thighL', (.044, .085, -.058), rad=(.026, .046, .052), k=.022, soft=.012), Shape('shankL', (.053, .070, -.018), (.048, .030, -.095), .018, .011, k=.014, soft=.008),
        Shape('metaL', (.047, .018, -.108), (.046, .0135, -.050), .0110, .0105, k=.008, soft=.006), Shape('pawL', (.046, .0125, -.050), (.046, .0095, -.014), .0110, .0080, k=.008, soft=.006),
        Shape('upperL', (.030, .100, .075), (.032, .066, .055), .022, .014, k=.016, soft=.009), Shape('foreL', (.031, .064, .053), (.028, .032, .077), .0118, .0085, k=.010, soft=.006),
        Shape('cannonL', (.028, .030, .078), (.027, .014, .088), .0082, .0080, k=.006, soft=.005), Shape('hoofL', (.027, .011, .088), (.027, .0078, .106), .0085, .0068, k=.006, soft=.005),
        Shape('tail1', (0, .108, -.158), (0, .122, -.180), .016, .019, k=.012, soft=.008),
    ]
    S = mirror(S); V, N, F = sculpt(S, .0026, 1800); m = Model(QUAD); ao = occlusion(S, V, N) * .5 + .5
    x = np.abs(V[:, 0]); y = V[:, 1]; z = V[:, 2]
    c = np.tile(np.array([.49, .435, .365]), (len(V), 1)); c = mixc(c, (.35, .31, .265), blotch(V, 120) * .55); c = mixc(c, (.30, .25, .20), sm(.13, .18, y) * sm(.11, .06, z) * .5)
    c = mixc(c, (.86, .83, .77), sm(-.1, -.65, N[:, 1]) * (y > .03) * .95); c = mixc(c, (.56, .44, .33), sm(.09, .115, z) * sm(.16, .14, y) * sm(.3, -.2, N[:, 2]) * .8)           # rusty nape
    c = mixc(c, (.92, .90, .86), (z < -.160) * sm(-.4, .4, N[:, 2] * -1 + .3)); c = mixc(c, (.66, .58, .48), sm(.035, .02, y) * .7)
    c = mixc(c, (.80, .74, .65), sm(.1, .6, sph(V, (.0225, .1785, .168), .0145)) * .85); c = mixc(c, (.80, .75, .67), (z > .150) * sm(.158, .150, y))
    c = mixc(c, (.55, .36, .32), sm(.5, .9, sph(V, (0, .162, .213), .009, False)))
    c *= ao[:, None]
    fur = np.where(y < .035, .003, .011); fur = np.where(z > .14, .004, fur); fur = np.where(z > .19, .001, fur); fur = np.where(z < -.158, .014, fur)
    m.add(V, N, F, c, fur, 0, np.clip(sm(.105, .15, z), 0, 1), W=weights(S, V, QUAD), tint=.9)
    for sx in (1, -1):
        e = 'earL' if sx > 0 else 'earR'
        for k, (v, n, f) in enumerate(ear((sx * .012, .194, .146), (sx * .028, .292, .112), (sx * .55, .1, 1.0), .032, 1.05, point=.4)):
            t = np.linalg.norm(v - np.array((sx * .012, .194, .146)), axis=1) / .105
            col = mixc(np.tile((.46, .385, .305), (len(v), 1)), (.17, .14, .12), sm(.82, 1, t)) if k == 0 else mixc(np.tile((.66, .54, .48), (len(v), 1)), (.47, .40, .34), sm(.75, 1, t))
            m.add(v, n, f, col, .003, 0, 1, bone=e, tint=.7)
        v, n, f = ball((sx * .0228, .1790, .1690), (.0060, .0068, .0070), 10, 6); m.add(v, n, f, (.035, .02, .015), 0, 1, 1, bone='head')
    return m.done()

def rabbit_clips():
    Q = Quad(RABBIT_J); Q.glide = .5; C = Clips(QUAD, Q); st = {l: (0, 0) for l in LEGS}
    fl = lambda t, a: (bell(a, a + .04, t) + .7 * bell(a + .05, a + .09, t))
    tw = lambda t: .035 * wave(t, 24) * (.4 + .6 * bell(.0, .6, t))
    C.add('idle', lambda t: Q.pose(bob=.002 * wave(t, 6), neck=(-.05, 0, .04 + tw(t)), headyaw=.15 * wave(t), ears=(-.30 - .5 * fl(t, .3), -.30 - .4 * fl(t, .7)), earturn=(.5 * bell(.4, .7, t), .7 * bell(.1, .35, t)), tail=(.1, 0), feet=st), 96, 6.0)
    C.add('graze', lambda t: Q.pose(bob=-.006, pitch=.16, neck=(.45, .25, .12 + .05 * wave(t, 18)), headyaw=.25 * wave(t, 1, .1), neckyaw=.15 * wave(t), ears=(-.55 - .4 * fl(t, .5), -.50), earturn=(.4, .4 * bell(.2, .5, t)), feet={'foreL': (.012, 0), 'foreR': (-.004, 0), 'hindL': (0, 0), 'hindR': (0, 0)}), 96, 5.0)
    up = {'foreL': (-.030, .072), 'foreR': (-.026, .068), 'hindL': (.006, 0), 'hindR': (0, 0)}
    C.add('alert', lambda t: Q.pose(bob=.030, surge=-.020, pitch=-.72, neck=(.22, .15, .22 + tw(t)), headyaw=.06 * wave(t), ears=(.22, .22), earturn=(-.2 + .4 * bell(.3, .6, t), -.2 + .4 * bell(.6, .9, t)), feet=up, fold={'foreL': 1.3, 'foreR': 1.3}), 48, 3.0)
    def hopper(name, stride, dh, df, lift, off, hop, flex, pit, slope):
        Q.reach_err = 0
        def f(t):
            feet = {}; heel = {}; fold = {}
            for l in LEGS:
                hind = l[0] == 'h'; d = dh if hind else df
                z, y, hl, sw = gait(t + off[l], d, stride * d, lift * (1.0 if hind else .9), .5, slope, (.9, 1.3)); feet[l] = (z + (.02 if hind else 0), y); heel[l] = hl; fold[l] = 1.3 * sw if not hind else 0
            air = max(0, math.sin(math.tau * (t - .10)))
            return Q.pose(bob=hop * air - .004, flex=flex * math.cos(math.tau * (t - .86)), pitch=pit * math.sin(math.tau * (t - .42)), neck=(-.10 - pit * .8 * math.sin(math.tau * (t - .42)), 0, .05), ears=(-.75, -.75), earturn=(.6, .6), tail=(.4, 0), feet=feet, heel=heel, fold=fold)
        C.add(name, f, 32, stride=stride)
        if Q.reach_err > .006: print('   rabbit %s: a leg is %.0f mm short' % (name, Q.reach_err * 1000))
    hopper('hop', .48, .32, .30, .030, {'hindL': 0, 'hindR': -.02, 'foreL': -.52, 'foreR': -.60}, .034, .35, .26, .7)
    hopper('run', 1.55, .15, .13, .055, {'hindL': 0, 'hindR': -.03, 'foreL': -.46, 'foreR': -.58}, .065, .75, .30, .35)
    def hit(t):
        k = math.exp(-t * 4) * ss(0, .12, t); return Q.pose(bob=.05 * bell(0, .6, t), roll=.3 * k, flex=.4 * k, neck=(-.3 * k, 0, .2 * k), ears=(-.8, -.8), feet=st)
    C.add('hit', hit, 14, .4, loop=False)
    die_clip(C, Q, st, h=.052, legs=.35, neckdroop=(.12, .10), tailp=(.2, 0), dur=.9)
    return C

# ---------------------------------------------------------------- birds
BIRD = ['body', 'neck', 'head', 'jaw', 'tail', 'foldL', 'foldR', 'wing1L', 'wing1R', 'wing2L', 'wing2R', 'shankL', 'tarsL', 'toesL', 'shankR', 'tarsR', 'toesR']
HEN_J = dict(body=(0, .205, 0), neck1=(0, .250, .070), head=(0, .345, .108), jaw=(0, .345, .125), tail=(0, .245, -.095), wing=(.062, .245, .050), wrist=(.170, .245, .045),
    knee=(.036, .150, .018), ankle=(.040, .082, -.016), toe=(.040, .012, .004))
CROW_J = dict(body=(0, .150, 0), neck1=(0, .195, .060), head=(0, .235, .092), jaw=(0, .228, .110), tail=(0, .125, -.085), wing=(.036, .185, .040), wrist=(.215, .185, .060),
    knee=(.026, .108, .004), ankle=(.029, .052, -.024), toe=(.029, .009, .0))

def panel(pts, thick=.0012, crown=0.0):
    """a feather: outline points (closed, flat or curved) as a thin two-sided fan strip. pts: list of (left, right) pairs along its length"""
    A = np.array([p[0] for p in pts], float); B = np.array([p[1] for p in pts], float); n = len(A)
    M = (A + B) / 2; t = np.gradient(M, axis=0); nn = np.cross(B - A, t); nn /= np.maximum(np.linalg.norm(nn, axis=1, keepdims=True), 1e-9)
    if nn[:, 1].sum() < 0: nn = -nn
    M = M + nn * crown; V = []; N = []; F = []
    for sgn in (1, -1):
        o = len(V)
        for q in range(n):
            for p, l in ((A[q], 0), (M[q], 1), (B[q], 2)): V.append(p + nn[q] * thick * sgn); N.append(nn[q] * sgn)
        for q in range(n - 1):
            for l in (0, 1): a = o + q * 3 + l; F += [[a, a + 1, a + 3], [a + 1, a + 4, a + 3]]
    V, N, F = np.array(V), np.array(N), np.array(F); return V, N, orient(V, N, F)

def feather(root, tip, w, up, bend=0.0, crown=.15, n=5):
    root, tip, up = v3(*root), v3(*tip), v3(*up); ax = tip - root; L = np.linalg.norm(ax); ax /= L; side = np.cross(ax, up); side /= np.linalg.norm(side); up = np.cross(side, ax)
    pts = []
    for i in range(n + 1):
        t = i / n; ww = w * .5 * (.55 + .9 * t if t < .5 else 1.0) * (1.0 if t < .72 else math.sqrt(max(0.02, 1 - ((t - .72) / .28) ** 2)))
        c = root + ax * L * t + up * bend * L * t * t; pts.append((c - side * ww, c + side * ww))
    return panel(pts, crown=w * crown)

def bird_mesh(J, S, tris, paint, wing, vox=.0032):
    S = mirror(S); V, N, F = sculpt(S, vox, tris); m = Model(BIRD); ao = occlusion(S, V, N) * .6 + .4
    c, fur, gloss, look, tint = paint(V, N, None); m.add(V, N, F, c * ao[:, None], fur, gloss, look, W=weights(S, V, BIRD), tint=tint)
    for sx, sd in ((1, 'L'), (-1, 'R')):
        for bone, (v, n, f), key in wing(sx):
            c, fur, gloss, look, tint = paint(v, n, key); m.add(v, n, f, c, 0, gloss, 0, bone=bone + sd if bone not in ('tail', 'head', 'jaw', 'body', 'neck') else bone, tint=tint)
        # toes and claws
        t = v3(*J['toe']) * (sx, 1, 1); big = J['toe'][1] > .010
        for a, l in ((-.55, .034), (0, .042), (.55, .034), (math.pi, .020)):
            d = v3(math.sin(a), 0, math.cos(a)); l *= 1.0 if big else .82; r = .0040 if big else .0032
            v, n, f = tube([t + d * .002 + (0, -.002, 0), t + d * l * .55 + (0, -t[1] + r * 1.1, 0), t + d * l * .92 + (0, -t[1] + r * .8, 0), t + d * l * 1.18 + (0, -t[1] + .001, 0)], [r * 1.15, r, r * .8, .0006], 5)
            c, fur, gloss, look, tint = paint(v, n, 'leg'); m.add(v, n, f, c, 0, gloss, 0, bone='toes' + sd, tint=0)
    return m.done()

def spread_wing(J, sx, inner, hand, chord, prim, key='wing'):
    """the open wing: coverts as one smooth panel, flight feathers fanned out behind it"""
    a = v3(*J['wing']) * (sx, 1, 1); b = v3(*J['wrist']) * (sx, 1, 1); out = []
    for t in np.linspace(.02, 1, inner):
        r = lerp(a, b, t) + (0, -.002, -.004); q = r + v3(sx * (.10 * t - .03) * chord, -.004, -chord * (.92 + .10 * math.sin(t * 3))); out.append(('wing1', feather(r, q, chord * .38, (0, 1, 0), -.03), key))
    for i in range(hand):
        t = i / (hand - 1); th = lerp(.12, 1.42, t ** .85); L = prim * (.74 + .26 * math.sin(math.pi * min(1, .18 + .62 * t)))
        r = b + v3(sx * .035 * t, 0, .010 * t - .006); q = r + v3(sx * math.sin(th) * L, .002 + .010 * t, -math.cos(th) * L); out.append(('wing2', feather(r, q, chord * (.30 - .10 * t), (0, 1, 0), .07 * t), key))
    out.append(('wing1', panel([(a + (0, .004, .016), a + (0, .003, -chord * .52)), (lerp(a, b, .5) + (0, .007, .016), lerp(a, b, .5) + (0, .004, -chord * .50)), (b + (0, .005, .012), b + (sx * .01, .003, -chord * .46))], .003, .006), 'cover'))
    out.append(('wing2', panel([(b + (0, .005, .012), b + (0, .003, -chord * .46)), (b + (sx * prim * .22, .005, .010), b + (sx * prim * .20, .003, -chord * .34)), (b + (sx * prim * .46, .004, -.002), b + (sx * prim * .42, .003, -chord * .18))], .003, .004), 'cover'))
    return out

def crow():
    S = [
        Shape('body', (0, .148, -.004), rad=(.047, .050, .092), k=.03, rx=-.42, soft=.02), Shape('body', (0, .168, .048), r0=.044, k=.03, soft=.02),
        Shape('neck', (0, .185, .055), (0, .225, .085), .040, .031, k=.025, soft=.012), Shape('head', (0, .239, .100), rad=(.0265, .0265, .034), k=.014, soft=.008),
        Shape('body', (0, .125, -.075), (0, .110, -.120), .030, .014, k=.025, soft=.02),
        Shape('shankL', (.026, .112, .0), (.029, .062, -.020), .021, .0075, k=.014, soft=.008), Shape('tarsL', (.029, .054, -.024), (.029, .010, .0), .0040, .0042, k=.004, soft=.004),
        Shape('foldL', (.040, .165, .035), (.036, .125, -.085), .024, .012, k=.012, sx=.55, soft=.010),
    ]
    def wing(sx):
        r = spread_wing(CROW_J, sx, 9, 9, .150, .275)
        # folded: long feathers lying along the back
        for i in range(6):
            t = i / 5; r.append(('fold', feather((sx * (.050 - .010 * t), .172 - .030 * t, .020 - .035 * t), (sx * (.020 - .004 * t), .108 + .010 * t, -.150 - .035 * (1 - t)), .034, (sx * 1.0, .75, 0), -.02), 'wing'))
        if sx > 0:
            for i in range(7):
                a = (i - 3) / 3; r.append(('tail', feather((a * .010, .124 + .002 * abs(a), -.085), (a * .046, .078 - .004 * abs(a), -.245 + .018 * abs(a)), .034, (a * .25, 1, .3), -.03), 'wing'))
            v = tube([(0, .240, .126), (0, .2385, .148), (0, .232, .168), (0, .2255, .176)], [.0118, .0098, .0055, .001], 8); r.append(('head', v, 'beak'))
            v = tube([(0, .2325, .122), (0, .2305, .146), (0, .2265, .168)], [.0085, .0068, .001], 7); r.append(('jaw', v, 'beak'))
        r.append(('head', ball((sx * .0225, .2445, .112), (.0040, .0048, .0048), 8, 5), 'eye'))
        return r
    def paint(V, N, key):
        n = len(V); c = np.tile(np.array([.085, .088, .105]), (n, 1)); g = np.full(n, .42)
        if key is None:
            c = mixc(c, (.105, .115, .155), sm(.0, .9, N[:, 1])); c = mixc(c, (.13, .125, .125), blotch(V, 160) * .4)
            legs = (V[:, 1] < .060); c = mixc(c, (.075, .070, .068), legs); return c, np.where(V[:, 2] < -.05, 0, .0045), np.where(legs, .3, g), 0, 0
        if key == 'eye': return np.tile((.02, .015, .012), (n, 1)), 0, 1, 1, 0
        if key == 'beak': return np.tile((.095, .092, .095), (n, 1)), 0, .62, 1, 0
        if key == 'leg': return np.tile((.075, .070, .068), (n, 1)), 0, .3, 0, 0
        if key == 'cover': c = mixc(c, (.11, .12, .165), np.full(n, .8))
        e = np.zeros(n); e[np.arange(n) % 3 != 1] = 1; c = c * (1 - .30 * e[:, None] * (key == 'wing')); return c, 0, np.where(e > 0, .35, .5), 0, 0
    return bird_mesh(CROW_J, S, 1100, paint, wing)

HENS = dict(hen_red=dict(body=(.43, .275, .175), dark=(.27, .165, .105), light=(.56, .39, .24), tail=(.14, .115, .11), neck=(.52, .345, .20)),
    hen_white=dict(body=(.74, .725, .69), dark=(.60, .575, .53), light=(.82, .81, .78), tail=(.72, .70, .67), neck=(.77, .74, .685)),
    hen_speckled=dict(body=(.30, .29, .29), dark=(.12, .12, .125), light=(.72, .71, .69), tail=(.10, .10, .11), neck=(.60, .58, .55)))
def hens():
    S = [
        Shape('body', (0, .205, -.010), rad=(.072, .076, .112), k=.04, rx=-.12, soft=.025), Shape('body', (0, .195, .055), r0=.062, k=.04, soft=.025),
        Shape('body', (0, .245, -.070), (0, .290, -.120), .050, .024, k=.045, soft=.025), Shape('neck', (0, .235, .068), (0, .325, .100), .052, .026, k=.045, soft=.018),
        Shape('head', (0, .352, .112), rad=(.0215, .0235, .029), k=.014, soft=.008),
        Shape('shankL', (.038, .165, .010), (.040, .092, -.012), .036, .0105, k=.025, soft=.012), Shape('tarsL', (.040, .082, -.016), (.040, .012, .004), .0058, .0060, k=.004, soft=.004),
        Shape('foldL', (.060, .230, .045), (.056, .200, -.060), .036, .020, k=.014, sx=.45, soft=.010),
    ]
    red = (.55, .12, .10)
    def wing(sx):
        r = spread_wing(HEN_J, sx, 6, 6, .105, .115)
        for i in range(5):
            t = i / 4; r.append(('fold', feather((sx * (.079 - .004 * t), .238 - .030 * t, .015 - .02 * t), (sx * (.058 - .004 * t), .212 - .018 * t, -.112 + .012 * t), .036, (sx, .35, 0), -.03), 'wing'))
        if sx > 0:
            for i in range(9):
                a = (i - 4) / 4; r.append(('tail', feather((a * .016, .262, -.090), (a * .055, .385 - .055 * abs(a), -.175 - .012 * (1 - abs(a))), .046, (a * .6, .35, 1), -.10 - .05 * (1 - abs(a))), 'tail'))
            pts = []
            for i in range(9):          # the comb: a row of points
                t = i / 8; z = .134 - .058 * t; h = .0105 + .012 * abs(math.sin(t * math.pi * 3.0)) * (1 - .3 * abs(t - .4)); y = .3705 + .006 * math.sin(t * math.pi); pts.append(((0, y - .006, z), (0, y + h, z - .004 * t)))
            r.append(('head', panel(pts, .0026), 'red'))
            r.append(('head', tube([(0, .349, .134), (0, .3465, .147), (0, .340, .158)], [.0085, .0060, .0008], 7), 'beak')); r.append(('jaw', tube([(0, .3415, .132), (0, .339, .144), (0, .3365, .151)], [.0060, .0044, .0008], 6), 'beak'))
        r.append(('head', ball((sx * .0065, .322, .130), (.0050, .0125, .0065), 8, 5), 'red')); r.append(('head', ball((sx * .0168, .3515, .120), (.0058, .0105, .0105), 8, 5), 'red'))
        r.append(('head', ball((sx * .0200, .3565, .1185), (.0040, .0046, .0046), 8, 5), 'eye'))
        return r
    out = []
    for name, K in HENS.items():
        def paint(V, N, key, K=K, name=name):
            n = len(V); y = V[:, 1]; z = V[:, 2]; sp = name == 'hen_speckled'
            if key == 'red': return np.tile(red, (n, 1)), 0, .35, 1, 0
            if key == 'eye': return np.tile((.03, .02, .015), (n, 1)), 0, 1, 1, 0
            if key == 'beak': return np.tile((.70, .52, .26), (n, 1)), 0, .45, 1, 0
            if key == 'leg': return np.tile((.64, .52, .33), (n, 1)), 0, .3, 0, 0
            c = np.tile(np.array(K['body']), (n, 1))
            if key is None:
                scal = np.sin(z * 260 + np.sin(y * 190) * 1.3) * np.sin(y * 230 + np.sin(np.abs(V[:, 0]) * 160)); c = mixc(c, K['dark'], sm(.1, .8, scal) * (.8 if sp else .45)); c = mixc(c, K['light'], sm(-.3, -.9, scal) * (.8 if sp else .35))
                c = mixc(c, K['neck'], sm(.255, .30, y) * (z > .03)); c = mixc(c, K['light'], sm(-.1, -.8, N[:, 1]) * .4)
                legs = y < .088; c = mixc(c, (.64, .52, .33), legs); return c, np.where(legs, 0, np.where(y > .33, .003, .010)), np.where(legs, .3, 0), np.clip(sm(.25, .33, y) * (z > .02), 0, 1) * 0, np.where(legs, 0, .8)
            base = K['tail'] if key == 'tail' else K['body']; c = np.tile(np.array(base), (n, 1)); e = np.arange(n) % 3 != 1; r = (np.arange(n) // 3) % 6 / 5.0
            c = mixc(c, K['dark'], e * .55); c = mixc(c, K['light'] if sp else K['dark'], sm(.7, 1, r) * .5); return c, 0, .15, 0, .8
        out.append((name, bird_mesh(HEN_J, S, 1100, paint, wing, .0040)))
    return out

class Bird:
    def __init__(s, J): s.J = {k: v3(*p) for k, p in J.items()}
    def pose(s, bob=0, surge=0, pitch=0, roll=0, neck=(0, 0), nkslide=(0, 0), headyaw=0, headroll=0, headpitch=0, jaw=0, tail=0, tailspread=1.0, open=0.0, flap=(0, 0), wpitch=0, sweep=0, wscale=1.0, feet=None, heel=None, tuck=None, G=None, tilt=0):
        J = s.J; M = {}; hinge = J['body']
        B = T(v3(0, bob, surge)) @ T(hinge) @ RZ(roll) @ RX(pitch) @ T(-hinge); M['body'] = B
        M['neck'] = B @ T(v3(0, nkslide[1], nkslide[0]) * .5) @ T(J['neck1']) @ RY(headyaw * .35) @ RX(neck[0]) @ T(-J['neck1'])
        M['head'] = M['neck'] @ T(v3(0, nkslide[1], nkslide[0]) * .5) @ T(J['head']) @ RY(headyaw * .65) @ RZ(headroll) @ RX(neck[1] + headpitch) @ T(-J['head'])
        M['jaw'] = M['head'] @ T(J['jaw']) @ RX(jaw) @ T(-J['jaw'])
        M['tail'] = B @ T(J['tail']) @ RX(tail) @ np.diag([tailspread, 1, 1, 1]) @ T(-J['tail'])
        for d, sx in (('L', 1), ('R', -1)):
            w = J['wing'] * (sx, 1, 1); q = J['wrist'] * (sx, 1, 1); k = max(open, 1e-4) * wscale if open > 0 else 0.0; f = 1.0 if open <= 0 else 0.0
            M['fold' + d] = B @ T(w) @ RZ(sx * tilt) @ np.diag([f, f, f, 1.0]) @ T(-w)
            M['wing1' + d] = B @ T(w) @ RX(wpitch) @ RY(sx * sweep) @ RZ(sx * flap[0]) @ np.diag([k, k, k, 1.0]) @ T(-w)
            M['wing2' + d] = M['wing1' + d] @ T(q) @ RY(sx * sweep * -.8) @ RZ(sx * flap[1]) @ T(-q)
            kn = J['knee'] * (sx, 1, 1); an = J['ankle'] * (sx, 1, 1); to = J['toe'] * (sx, 1, 1); L1 = np.linalg.norm((an - kn)[1:]); L2 = np.linalg.norm((to - an)[1:])
            if tuck is not None:
                a = B @ T(kn) @ RX(tuck[0]) @ T(-kn); b = a @ T(an) @ RX(tuck[1]) @ T(-an); M['shank' + d] = a; M['tars' + d] = b; M['toes' + d] = b @ T(to) @ RX(tuck[2]) @ T(-to); continue
            ft = (feet or {}).get(d, (0, 0)); hl = (heel or {}).get(d, 0.0)
            k0 = (B @ np.append(kn, 1))[:3]; e = to + v3(0, ft[1], ft[0]); g = .35 * (e[2] - to[2] - (k0[2] - kn[2])); k0 = k0 + v3(0, 0, np.clip(g, -.03, .03))
            dv = (e - k0); dv[0] = 0; D = min(np.linalg.norm(dv), (L1 + L2) * .999); u = dv / max(np.linalg.norm(dv), 1e-9)
            A = math.acos(np.clip((L1 * L1 + D * D - L2 * L2) / (2 * L1 * D), -1, 1)); ja = k0 + (RX(A) @ np.append(u, 0))[:3] * L1; je = k0 + u * D        # the ankle bends back
            if (ja - k0)[2] * 0 + ang(ja - k0) < ang(u) - 1e-6: pass
            s.err = max(getattr(s, 'err', 0), (np.linalg.norm(dv) - D) if ft[1] == 0 else 0)
            M['shank' + d] = T(ja) @ RX(ang(ja - k0) - ang(an - kn)) @ T(-an); M['tars' + d] = T(je) @ RX(ang(je - ja) - ang(to - an)) @ T(-to); M['toes' + d] = T(je) @ RX(hl) @ T(-to)
            for bn, x in (('shank', an[0]), ('tars', to[0]), ('toes', to[0])): M[bn + d][0, 3] = 0
        if G is not None: M = {k: G @ m for k, m in M.items()}
        return M

def bird_walk(R, C, name, stride, duty, lift, frames=24, bob=.006, thrust=.022, open=0.0, pitch=0.0, wing=None, nk=(0, 0)):
    R.err = 0; low = [0.0]
    def f(t):
        feet = {}; heel = {}
        for d, o in (('L', 0.0), ('R', .5)):
            z, y, h, sw = gait(t + o, duty, stride * duty, lift, .45, .8, (.7, 1.1)); feet[d] = (z, y); heel[d] = h
        # the head stays where it is while the body walks on under it, then darts forward: twice a stride
        u = (t * 2 + .1) % 1.0; sl = thrust * (.5 - u / .75) if u < .75 else thrust * (-.5 + ss(.75, 1, u))
        q = dict(bob=bob * wave(t, 2, .2) - .006 + low[0], roll=.05 * wave(t, 1, .1), pitch=pitch, nkslide=(sl, 0), neck=nk, tail=.05 * wave(t, 2), feet=feet, heel=heel)
        if wing: q.update(wing(t))
        return R.pose(**q)
    for _ in range(12):
        R.err = 0
        for i in range(frames): f(i / frames)
        if R.err < .0015: break
        low[0] -= .003
    C.add(name, f, frames, stride=stride)
    if R.err > .0015: print('   %s: a leg is %.0f mm short' % (name, R.err * 1000))

def crow_clips():
    R = Bird(CROW_J); C = Clips(BIRD, None); jerk = lambda t, k: (lambda n: [.9, -.6, .15, 1.1, -.95, -.1, .5, -1.1][int(n) % 8] + ([.9, -.6, .15, 1.1, -.95, -.1, .5, -1.1][(int(n) + 1) % 8] - [.9, -.6, .15, 1.1, -.95, -.1, .5, -1.1][int(n) % 8]) * ss(.78, 1, n % 1))(t * k)
    C.add('idle', lambda t: R.pose(bob=.001 * wave(t, 4), headyaw=jerk(t, 8) * .8, headroll=.18 * wave(t, 2), headpitch=.12 * wave(t, 3), tail=.25 * (bell(.4, .44, t) + bell(.45, .49, t))), 96, 5.0)
    def peck(t):
        p = bell(.08, .22, t) + bell(.24, .36, t) + bell(.58, .72, t) + .55 * bell(.80, .9, t); p = min(1, p); lo = ss(0, .06, t) * (1 - ss(.92, 1, t))
        return R.pose(bob=-.010 * p, pitch=.35 * lo + .55 * p, neck=(.35 * lo + .55 * p, .15 + .1 * p), headyaw=.5 * wave(t, 1) * (1 - p), headpitch=.1 * p, jaw=.15 * p, tail=-.2 * p)
    C.add('peck', peck, 72, 3.2)
    def hop(t):
        a = max(0, math.sin(math.tau * t)) if t < .5 else 0; land = bell(.48, .72, t); z = .16
        fz = lerp(-.08, .08, ss(.02, .5, t)) if t < .5 else lerp(.08, -.08, (t - .5) / .5)
        return R.pose(bob=.045 * a - .012 * land, pitch=.12 * a, headpitch=-.1 * a, tail=.2 * a, feet={'L': (fz, .040 * a), 'R': (fz - .008, .040 * a)}, heel={'L': .8 * a, 'R': .8 * a})
    C.add('hop', hop, 24, stride=.32)
    bird_walk(R, C, 'walk', .24, .62, .020, bob=.004, thrust=.020)
    tk = (1.15, -2.3, .9)
    def fly(t):
        a = math.cos(math.tau * t); b = math.cos(math.tau * (t - .17)); return R.pose(bob=.145 - .016 * wave(t, 1, .25), pitch=.40 + .03 * wave(t), neck=(-.30, -.10), open=1.0, wpitch=-.42 + .16 * wave(t, 1, .25), flap=(.18 + .62 * a, -.06 + .50 * b + .12), sweep=.10 * wave(t, 1, .25), tuck=tk, tail=-.12, tailspread=1.1)
    C.add('fly', fly, 20, .235)
    C.add('glide', lambda t: R.pose(bob=.145 + .004 * wave(t), pitch=.40, roll=.05 * wave(t), neck=(-.30, -.10), open=1.0, wpitch=-.40, flap=(.16 + .03 * wave(t, 2), .08), sweep=-.04, tuck=tk, tail=-.14, tailspread=1.35, headyaw=.3 * wave(t, 1, .3)), 32, 2.4)
    def flare(t): a = math.cos(math.tau * t); b = math.cos(math.tau * (t - .17)); return R.pose(bob=.10, pitch=-.35, neck=(.25, .10), open=1.0, wpitch=-.55, flap=(.30 + .75 * a, .10 + .5 * b), sweep=-.25, tuck=(.1, .1, -.3), tail=.55, tailspread=1.9)
    C.add('flare', flare, 18, .20)
    C.add('caw', lambda t: (lambda p: R.pose(bob=-.004 * p, pitch=.22 * p, neck=(.18 * p, -.25 * p), nkslide=(.018 * p, 0), jaw=.42 * p, tail=.25 * p, headyaw=.1))(bell(.02, .30, t) + bell(.34, .62, t) + bell(.66, .94, t)), 48, 1.7, loop=False)
    def die(t):
        k = ss(0, .6, t); return R.pose(open=.9, flap=(.25 * (1 - k) + .02 + .1 * bell(.6, .8, t), .1), wpitch=-.42, sweep=.35 * k, neck=(-.4 * k, .3), headyaw=1.0 * k, jaw=.2 * k, tuck=(1.0, -1.6, .8), pitch=.42, G=T(v3(0, .045 * k - .11 * k, 0)) @ RZ(.18 * k))
    C.add('die', die, 24, .6, loop=False)
    return C

def hen_clips():
    R = Bird(HEN_J); C = Clips(BIRD, None); seq = [.7, -.5, .1, .9, -.8, .3, -1.0, .4]
    jerk = lambda t, k, o=0: (lambda n: seq[int(n + o) % 8] + (seq[(int(n) + 1 + o) % 8] - seq[int(n + o) % 8]) * ss(.82, 1, n % 1))(t * k)
    C.add('idle', lambda t: R.pose(bob=.001 * wave(t, 3), headyaw=jerk(t, 8) * .75, headroll=.10 * jerk(t, 8, 3), nkslide=(.006 * jerk(t, 8, 1), .004 * jerk(t, 8, 5)), tail=.08 * bell(.4, .5, t)), 96, 5.5)
    def peck(t):
        p = min(1, bell(.06, .16, t) + bell(.18, .28, t) + bell(.32, .42, t) + bell(.66, .76, t) + bell(.80, .90, t)); lo = ss(0, .05, t) * (1 - ss(.93, 1, t)) * (1 - .8 * bell(.44, .64, t))
        return R.pose(bob=-.014 * lo - .010 * p, pitch=.42 * lo + .30 * p, neck=(.55 * lo + .52 * p, .10 * lo), nkslide=(.012 * lo + .020 * p, -.01 * lo - .008 * p), headyaw=.4 * jerk(t, 6) * (1 - p) * .6, jaw=.12 * p, tail=.05)
    C.add('peck', peck, 96, 3.6)
    def scratch(t):
        k = bell(0, .5, t) if t < .5 else 0; b = t * 4 % 1; z = lerp(.045, -.05, b); w = ss(0, .1, t) * (1 - ss(.9, 1, t)); L = t < .5
        ft = (z * w, .012 * w * (1 - b) + .001); return R.pose(bob=-.010 * w, pitch=.25 * w, roll=(-.10 if L else .10) * w * min(1, abs(t - .5) * 12), neck=(.25 * w, .15 * w), headyaw=(.35 if L else -.35) * w, feet={'L' if L else 'R': ft}, tail=.05)
    C.add('scratch', scratch, 64, 2.2)
    bird_walk(R, C, 'walk', .27, .60, .032, bob=.004, thrust=.034)
    bird_walk(R, C, 'run', .46, .40, .045, bob=.008, thrust=.020, pitch=.16, nk=(.12, -.1), wing=lambda t: dict(tilt=.16 + .10 * wave(t, 2)))
    def flap(t): a = math.cos(math.tau * t); b = math.cos(math.tau * (t - .18)); return R.pose(bob=.05, pitch=-.25, neck=(-.1, .1), open=1.0, wpitch=-.35, flap=(.25 + .75 * a, .5 * b), sweep=-.1, tuck=(.45, -.2, .5), jaw=.3, tail=.2, tailspread=1.3)
    C.add('flap', flap, 16, .16)
    C.add('sit', lambda t: R.pose(bob=-.112 + .0015 * wave(t, 2), headyaw=jerk(t, 4) * .4, nkslide=(-.012, -.018), neck=(-.12, .08), tuck=(1.05, -2.5, 1.45), tail=-.05), 64, 6.0)
    def die(t):
        k = ss(.1, .55, t); return R.pose(open=.0, neck=(.5 * k, .3 * k), headyaw=.4 * k, jaw=.2, tilt=.25 * k, tuck=(.4 * k, .5 * k, -.6 * k), G=T(v3(.06 * k, .075 * k + .19 * (1 - k), 0)) @ RZ(-1.45 * k) @ T(v3(0, -.19, 0)))
    C.add('die', die, 24, .7, loop=False)
    return C

# ---------------------------------------------------------------- writing
def write(outdir, items):
    idx = {}; blob = bytearray()
    def put(a):
        o = len(blob); blob.extend(a.tobytes()); return o
    for name, m, clips in items:
        e = dict(nv=len(m['P']), nt=len(m['F']))
        e['pos'] = put(m['P'].astype('<f4')); e['nrm'] = put(m['N'].astype('<f4'))
        e['col'] = put((m['C'] * 255 + .5).astype('u1')); e['uv'] = put(np.concatenate([m['U'], m['L'][:, None], np.zeros((len(m['P']), 1))], 1).astype('<f4'))
        e['bone'] = put(np.concatenate([m['I'], np.zeros((len(m['P']), 1))], 1).astype('<f4')); e['wt'] = put(np.concatenate([m['W'], np.zeros((len(m['P']), 1))], 1).astype('<f4'))
        e['idx'] = put(m['F'][:, ::-1].astype('<i4'))                    # Godot's front faces run clockwise
        e['neck'] = NECK[name]; lo, hi = m['P'].min(0), m['P'].max(0); e['size'] = [round(float(q), 3) for q in hi - lo]
        e['rig'] = clips
        idx[name] = e
        print('%-10s %5d vertices %5d triangles' % (name, e['nv'], e['nt']))
    rigs = {}
    for r, C in RIGS.items():
        R = np.stack(C.rows).astype('<f4'); w = R.shape[1] // 4
        rigs[r] = dict(bones=len(C.bones), w=w, h=len(R), data=put(R), clips=C.index)
        print('%-10s %d bones, %d frames' % (r, len(C.bones), len(R)))
    open(os.path.join(outdir, 'animal_bodies.bin'), 'wb').write(blob)
    json.dump(dict(models=idx, rigs=rigs), open(os.path.join(outdir, 'animal_bodies.json'), 'w'), separators=(',', ':'))
    print('%.2f MB' % (len(blob) / 1e6))

RIGS = {}
NECK = {}
def main():
    out = sys.argv[1]; items = []
    def reg(rig, clips, J, *models):
        RIGS[rig] = clips
        for n, m in models: NECK[n] = [float(q) for q in J['neck1']]; items.append((n, m, rig))
    reg('deer', deer_clips(), DEER_J, ('doe', deer(False)), ('stag', deer(True)))
    reg('wolf', wolf_clips(), WOLF_J, ('wolf', wolf()))
    reg('rabbit', rabbit_clips(), RABBIT_J, ('rabbit', rabbit()))
    reg('crow', crow_clips(), CROW_J, ('crow', crow()))
    reg('hen', hen_clips(), HEN_J, *hens())
    write(out, items)
if __name__ == '__main__': main()
