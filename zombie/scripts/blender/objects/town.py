"""Dress the town: reads the buildings as they were first exported (plain boxes), gives every surface a scanned or baked skin with
continuous metric UVs, a colour per house and height-dependent grime, and adds trim, gutters, sills, panelled doors and so on.
Node names, places and pivots stay; nothing added is solid or stands in a room or a doorway.
  python3 town.py            (numpy only; doors come from parts/doors.glb, see doors.py)"""
import json, math, os, random, struct, sys
import numpy as np
from assemble import load, acc, prims, merge, write, git, GODOT, W

UP = 1


class Bag:
    """boxes and shapes gathered by material; vertex colour: paint in rgb, height up the wall in a"""
    def __init__(s, y0=0.0, h=3.0): s.d = {}; s.y0, s.h = y0, h
    def add(s, mat, P, N, U, I, col=(1, 1, 1), a=None):
        P = np.asarray(P, float); d = s.d.setdefault(mat, []); al = np.clip((P[:, 1] - s.y0) / s.h, 0, 1) if a is None else np.full(len(P), a, float)
        d.append((P, np.asarray(N, float), np.asarray(U, float), np.asarray(I, np.int64), np.concatenate([np.tile(np.asarray(col, float), (len(P), 1)), al[:, None]], 1)))
    def quad(s, mat, a, b, c, d, col=(1, 1, 1), uv=None, al=None):
        """corners in turn, seen from outside counter-clockwise; UVs in metres"""
        P = np.array([a, b, c, d], float); n = np.cross(P[1] - P[0], P[3] - P[0]); n /= max(np.linalg.norm(n), 1e-9)
        if uv is None: uv = planar(P, n)
        s.add(mat, P, np.tile(n, (4, 1)), uv, [0, 1, 2, 0, 2, 3], col, al)
    def box(s, mat, c, size, col=(1, 1, 1), rot=None, skip=(), grain=None, al=None, bev=0.0):
        """an upright box (or turned by a 3x3 matrix); UVs run in world metres along its faces, V along `grain` if given"""
        c = np.asarray(c, float); h = np.asarray(size, float) / 2; M = np.eye(3) if rot is None else rot
        for ax in range(3):
            for sg in (1, -1):
                if (ax, sg) in skip: continue
                u, v = (ax + 1) % 3, (ax + 2) % 3; q = []
                for a, b in ((-1, -1), (1, -1), (1, 1), (-1, 1)):
                    p = np.zeros(3); p[ax] = sg * h[ax]; p[u] = a * h[u] * (1 if sg > 0 else -1); p[v] = b * h[v]; q.append(p)
                L = np.array(q); P = L @ M.T + c; n = M[:, ax] * sg
                if grain is None and rot is None: uv = planar(P, n)
                else:
                    g = grain if grain is not None else int(np.argmax(size)); o = [k for k in range(3) if k != ax]
                    if ax == g: uv = L[:, o] + c[o].sum()
                    else: w = [k for k in o if k != g][0]; uv = np.stack([L[:, g] + c[g], L[:, w] + c.sum() * 0.37], 1)        # boards run along U
                s.add(mat, P, np.tile(n, (4, 1)), uv, [0, 1, 2, 0, 2, 3], col, al)
    def rod(s, mat, path, r, col=(1, 1, 1), n=8, prof=None, up=(0, 1, 0), closed_ends=True):
        """a pipe or moulding along a path"""
        P = [np.asarray(p, float) for p in path]; pr = prof if prof is not None else [(r * math.cos(math.tau * k / n), r * math.sin(math.tau * k / n)) for k in range(n)]; m = len(pr); R = []; dist = 0.0
        for i, p in enumerate(P):
            t = (P[min(i + 1, len(P) - 1)] - P[max(i - 1, 0)]); t /= np.linalg.norm(t); u = np.asarray(up, float); u = u - t * u.dot(t)
            if np.linalg.norm(u) < 1e-3: u = np.array([1.0, 0, 0]) - t * t[0]
            u /= np.linalg.norm(u); w = np.cross(t, u); dist += np.linalg.norm(p - P[max(i - 1, 0)]); R.append((np.array([p + w * a + u * b for a, b in pr]), dist))
        for (A, d0), (B, d1) in zip(R, R[1:]):
            per = 0.0
            for k in range(m):
                k2 = (k + 1) % m; e = np.linalg.norm(A[k2] - A[k]); q = np.array([A[k], A[k2], B[k2], B[k]]); nn = np.cross(q[1] - q[0], q[3] - q[0]); L = np.linalg.norm(nn)
                if L < 1e-9: continue
                nn /= L
                if prof is None:
                    ca, cb = A.mean(0), B.mean(0); N = np.array([A[k] - ca, A[k2] - ca, B[k2] - cb, B[k] - cb]); N /= np.maximum(np.linalg.norm(N, axis=1, keepdims=True), 1e-9)
                else: N = np.tile(nn, (4, 1))
                if (nn * ((A[k] + A[k2]) / 2 - A.mean(0))).sum() < 0: q = q[::-1]; N = (N if prof is None else -N)[::-1]
                s.add(mat, q, N, [(d0, per), (d0, per + e), (d1, per + e), (d1, per)] if (nn * ((A[k] + A[k2]) / 2 - A.mean(0))).sum() >= 0 else [(d1, per), (d1, per + e), (d0, per + e), (d0, per)], [0, 1, 2, 0, 2, 3], col); per += e
        if closed_ends:
            for (A, _), t in ((R[0], P[0] - P[1]), (R[-1], P[-1] - P[-2])):
                t = t / np.linalg.norm(t); c = A.mean(0); idx = []
                for k in range(m): a, b = k + 1, (k + 1) % m + 1; idx += ([0, a, b] if np.cross(A[k] - c, A[(k + 1) % m] - c).dot(t) > 0 else [0, b, a])
                V = np.vstack([c[None], A]); s.add(mat, V, np.tile(t, (m + 1, 1)), planar(V, t), idx, col)
    def mesh(s, mat, p, M=None, at=(0, 0, 0), col=(1, 1, 1), a=None):
        P = p['pos'].astype(float); N = p['nor'].astype(float)
        if M is not None: P, N = P @ M.T, N @ M.T
        s.add(mat, P + np.asarray(at, float), N, p['uv'], p['idx'], col, a)
    def prims(s):
        out = []
        for m, l in s.d.items():
            off = np.cumsum([0] + [len(x[0]) for x in l[:-1]]); out.append({'mat': m, 'pos': np.concatenate([x[0] for x in l]), 'nor': np.concatenate([x[1] for x in l]), 'uv': np.concatenate([x[2] for x in l]), 'col': np.concatenate([x[4] for x in l]), 'idx': np.concatenate([x[3] + o for x, o in zip(l, off)])})
        return out


def planar(P, n):
    """world-metre UVs on the plane a face lies in: V up walls (glTF's V runs down, so it is negated)"""
    a = np.abs(n)
    if a[1] > 0.8: return P[:, [0, 2]]
    if a[1] > 0.05:                                              # a slope: V along its fall
        h = np.array([n[0], 0, n[2]]); h /= np.linalg.norm(h); t = np.array([-h[2], 0, h[0]]); f = np.cross(n, t); return np.stack([P @ t, P @ f * (1 if f[1] < 0 else -1)], 1)
    return np.stack([P[:, 2] * (-1 if n[0] > 0 else 1), -P[:, 1]], 1) if a[0] > a[2] else np.stack([P[:, 0] * (1 if n[2] > 0 else -1), -P[:, 1]], 1)


def boxes(p):
    """the plain boxes a primitive was built from: [(lo, hi, vertices)] in its order"""
    P, I = p['pos'], p['idx'].reshape(-1, 3); out = []; k = 0
    while k < len(I): v = P[I[k:k + 12].reshape(-1)]; out.append((v.min(0), v.max(0), v)); k += 12
    return out


hexc = lambda h: tuple((lambda x: x / 12.92 if x <= 0.04045 else ((x + 0.055) / 1.055) ** 2.4)(int(h[i:i + 2], 16) / 255) for i in (1, 3, 5))
PAINT = {'sidingWhite': ['#cfccbf', '#c6c4b8', '#b9b5a4', '#cdc7b0', '#b6bab4', '#a9a08c'], 'sidingBlue': ['#8d999c', '#77868c', '#9ba39f', '#6b7a7e', '#8a8f8c', '#a4a79c'], 'sidingGreen': ['#7f8674', '#6b7464', '#8c907c', '#59645a', '#747361', '#6a5f50'], 'sidingYellow': ['#b9a67a', '#a89468', '#bfae86', '#96755a', '#8a5a48', '#a39a80']}
TRIM = ['#d9d6cb', '#d2cdbd', '#e0ddd2', '#c9c4b4']; DARK = ['#3a2c22', '#2f3a33', '#33383f', '#4a2620', '#2b2723']; DOOR = ['#5a2a22', '#2f4038', '#2f3d4c', '#5b4632', '#7a7466', '#3c2a20']
WALL = {'m374': '#d9d4c6', 'm375': '#b9bfae', 'm376': '#c4b48c', 'm377': '#cdbf9f', 'm378': '#ccb6a4', 'm379': '#aeb6bc'}
HERE = os.path.dirname(os.path.abspath(__file__)); TEX = os.path.join(GODOT, 'assets', 'tex', 'obj')


def skins():
    """the materials these surfaces use"""
    p = os.path.join(TEX, 'materials.json'); d = json.load(open(p)); W_ = lambda maps, u, v=None, **k: {'maps': maps, 'wall': True, 'uv': [round(1 / u, 4), round(1 / (v or u), 4)], **k}
    d.update({'tw_siding': W_('siding', 2.4, masked=True), 'tw_board': W_('board', 1.2, masked=True, grime=0.7), 'tw_brick_old': W_('brick_old', 1.9), 'tw_brick_red': W_('brick_red', 1.4), 'tw_block': W_('block', 2.0), 'tw_concrete': W_('concrete', 2.0),
              'tw_shingle': W_('shingle', 2.4, 16 * 0.142, grime=0.55), 'tw_floor_wood': W_('floor_wood', 2.0, grime=0.5), 'tw_floor_tile': W_('floor_tile', 1.8, grime=0.5), 'tw_plaster': W_('plaster', 2.0, grime=0.55), 'tw_cedar': W_('cedar', 1.8, grime=0.8), 'tw_planks': W_('planks', 2.0, grime=0.8), 'tw_sheet': W_('sheet', 2.7, grime=0.8),
              'tw_metal': W_('board', 1.2, masked=True, grime=0.9, normal=0.3), 'tw_door': {**W_('doors', 1.0, masked=True, grime=0.35)}, 'tw_glass': {'maps': 'car_glass', 'alpha': 'blend', 'two_sided': True, 'uv': [0.9, 0.9]}, 'tw_sign': {'maps': 'signs', 'rough': 0.55, 'metal': 0.0}})
    json.dump(dict(sorted(d.items())), open(p, 'w'), indent=1)


def reskin(B, p, mat, col=(1, 1, 1), a=None):
    P, N = p['pos'].astype(float), p['nor'].astype(float); U = np.zeros((len(P), 2)); key = np.round(N, 2); uq, inv = np.unique(key, axis=0, return_inverse=True); inv = inv.reshape(-1)
    for k, n in enumerate(uq): m = inv == k; U[m] = planar(P[m], n / max(np.linalg.norm(n), 1e-9))
    B.add(mat, P, N, U, p['idx'], col, a)


SIGNS = {'supermarket': ('HOLLIS FOODS', '#7a2420', '#e8e2d0'), 'police': ('COUNTY SHERIFF', '#1f2c42', '#d8d2bd'), 'clinic': ('VALLEY CLINIC', '#d8d6cc', '#2b5a5c'), 'hardware': ('TIMBER & TOOL', '#2e4430', '#e2c878'), 'gas_station': ('CEDAR CREEK FUEL', '#c9bd98', '#8a2a1e'), 'warehouse_small': ('MILL STORE 2', '#5c5a52', '#d9d4c4')}


def sign_maps():
    """hand-lettered fascia signs, one strip each, weathered"""
    from PIL import Image, ImageDraw, ImageFont, ImageFilter
    import glob
    f = next(iter(glob.glob('/usr/share/fonts/**/*Condensed-Bold.ttf', recursive=True) + glob.glob('/usr/share/fonts/**/*Bold*.ttf', recursive=True) + glob.glob(os.path.join(os.environ.get('REKINDLE_SCRATCH', '/tmp/claude-0/s/444904958188/scratchpad'), 'blender/env/**/fonts/*.ttf'), recursive=True)), None)
    H = 164; im = Image.new('RGB', (2048, H * 6), (90, 90, 90)); d = ImageDraw.Draw(im)
    for i, (t, bg, fg) in enumerate(SIGNS.values()):
        d.rectangle((0, i * H, 2048, i * H + H), fill=bg); d.rectangle((14, i * H + 12, 2034, i * H + H - 13), outline=fg, width=4); s = 112
        while True:
            ft = ImageFont.truetype(f, s) if f else ImageFont.load_default(s); w = d.textlength(t, font=ft)
            if w < 1500: break
            s -= 6
        x = 1024 - (w + (len(t) - 1) * 14) / 2
        for c in t: d.text((x, i * H + H / 2), c, font=ft, fill=fg, anchor='lm'); x += d.textlength(c, font=ft) + 14
    a = np.asarray(im, np.float32) / 255; g = np.asarray(Image.open(os.path.join(TEX, 'grime.webp')).convert('RGB').resize((2048, 2048)), np.float32)[: H * 6] / 255; g2 = np.asarray(Image.open(os.path.join(TEX, 'grime.webp')).convert('RGB').resize((1024, 1024)), np.float32); g2 = np.tile(g2, (1, 2, 1))[: H * 6] / 255
    y = (np.arange(H * 6) % H / H)[:, None]; rust = np.clip((g[..., 0] * 0.6 + g2[..., 2] * 0.55 - 0.66) * 9, 0, 1); dirt = np.clip(0.25 + (g2[..., 1] - 0.4) * 1.3 + (1 - y) * 0.15, 0, 0.75); a = a * (1 - dirt[..., None] * 0.6) + np.array([0.23, 0.2, 0.15]) * dirt[..., None] * 0.6; rc = np.array([0.30, 0.16, 0.085]) * (0.6 + g2[..., 2:3] * 0.8); a = a * (1 - rust[..., None]) + rc * rust[..., None]
    Image.fromarray((np.clip(a, 0, 1) * 255).astype(np.uint8)).save(os.path.join(TEX, 'signs_a.webp'), 'WEBP', quality=88); h = -rust * 0.6 + g2[..., 2] * 0.12; gx = np.roll(h, -1, 1) - np.roll(h, 1, 1); gy = np.roll(h, 1, 0) - np.roll(h, -1, 0); N = np.dstack([-gx, -gy, np.full_like(h, 0.6)]); N /= np.linalg.norm(N, axis=2, keepdims=True)
    Image.fromarray(((N * 0.5 + 0.5) * 255).astype(np.uint8)).save(os.path.join(TEX, 'signs_n.webp'), 'WEBP', quality=88); Image.fromarray((np.dstack([np.ones_like(h), 0.5 + 0.4 * np.maximum(rust, dirt), np.zeros_like(h)]) * 255).astype(np.uint8)).save(os.path.join(TEX, 'signs_r.webp'), 'WEBP', quality=86)
    imp = open(os.path.join(TEX, 'board_a.webp.import')).read(); impn = open(os.path.join(TEX, 'board_n.webp.import')).read()
    for k in 'anr':
        q = os.path.join(TEX, f'signs_{k}.webp.import')
        if not os.path.exists(q):
            t = (impn if k == 'n' else imp).split('[params]')[1]; open(q, 'w').write('[remap]\n\nimporter="texture"\ntype="CompressedTexture2D"\n\n[deps]\n\nsource_file="res://assets/tex/obj/signs_%s.webp"\n\n[params]' % k + t)


def frame_mat(axis, side):
    """a local frame on a wall: x along it, y up, z out of it. axis 'x': the wall runs along x and faces +-z"""
    return np.array([[side, 0, 0], [0, 1, 0], [0, 0, side]], float).T if axis == 'x' else np.array([[0, 0, -side], [0, 1, 0], [side, 0, 0]], float).T


class Wall:
    """draws on one side of a wall: local (along, up, out) from a point on its face"""
    def __init__(s, B, axis, side, at): s.B, s.M, s.at = B, frame_mat(axis, side), np.asarray(at, float)
    def p(s, v): return s.M @ np.asarray(v, float) + s.at
    def box(s, mat, c, size, col, **k):
        back = s.M[:, 2]; ax = int(np.argmax(np.abs(back))); k['skip'] = ((ax, -int(np.sign(back[ax]))),) if c[2] - size[2] / 2 < 0.001 else (); c = s.p(c); sz = np.abs(s.M @ np.asarray(size, float)); g = k.pop('grain', None); gr = None if g is None else int(np.argmax(np.abs(s.M @ np.eye(3)[g])))
        if g == 1 or k.pop('mid', False): k['skip'] = (*k.get('skip', ()), (gr, 1), (gr, -1))
        s.B.box(mat, c, sz, col, grain=gr, **k)
    def rod(s, mat, path, r, col, **k): s.B.rod(mat, [s.p(q) for q in path], r, col, **k)


def window(B, I, w, b, trim, out, ww, wh, comm):
    """boards round the opening outside, a sill with a nose, a sash between; casing and stool inside"""
    ax, y0 = w['axis'], w['y']; c = [w['cx'], y0, w['cz']]; oc = list(c); oc[2 if ax == 'x' else 0] += out * 0.10; O = Wall(B, ax, out, oc); cw = 0.095 if not comm else 0.05; th = 0.022 if not comm else 0.012; m = 'tw_board' if not comm else 'tw_metal'
    O.box(m, (0, wh + cw / 2 + 0.005, th / 2), (ww + 2 * cw + 0.05, cw + 0.02, th), trim, grain=0, al=0.8)
    if not comm: O.box(m, (0, wh + cw + 0.022, 0.024), (ww + 2 * cw + 0.09, 0.022, 0.048), trim, grain=0, al=0.8)
    for s in (1, -1): O.box(m, (s * (ww / 2 + cw / 2), wh / 2 - 0.01, th / 2), (cw, wh + 0.03, th), trim, grain=1, al=0.6)
    O.box(m, (0, -0.028, 0.022), (ww + 2 * cw + 0.06, 0.045, 0.085), trim, grain=0, al=0.5); O.box(m, (0, -0.085, 0.012), (ww + 2 * cw, 0.07, 0.018), trim, grain=0, al=0.5)
    # the sash: rails and stiles set back in the opening
    S = Wall(B, ax, out, c); f = 0.045; z = 0.026
    if ww < 2:
        for y in (0.035, wh / 2, wh - 0.03): S.box(m, (0, y, z), (ww, f if y != wh / 2 else 0.036, 0.03), trim, grain=0, al=0.6, mid=True)
        for s in (1, -1): S.box(m, (s * (ww / 2 - 0.02), wh / 2, z), (0.04, wh, 0.03), trim, grain=1, al=0.6)
    ic = list(c); ic[2 if ax == 'x' else 0] -= out * 0.10; J = Wall(I, ax, -out, ic); tc = hexc('#cfc8b6') if not comm else hexc('#6b6256')
    for s in (1, -1): J.box('tw_board', (s * (ww / 2 + 0.035), wh / 2, 0.007), (0.07, wh + 0.02, 0.014), tc, grain=1, al=0.6)
    J.box('tw_board', (0, wh + 0.04, 0.008), (ww + 0.16, 0.08, 0.016), tc, grain=0, al=0.7); J.box('tw_board', (0, -0.012, 0.022), (ww + 0.18, 0.024, 0.044), tc, grain=0, al=0.5); J.box('tw_board', (0, -0.055, 0.006), (ww + 0.12, 0.06, 0.012), tc, grain=0, al=0.5)


def gutter(B, a, b, out, col, downs, ground, wall_at):
    """a K-profile gutter from a to b (its back edge), with downpipes at the given ends"""
    a, b = np.asarray(a, float), np.asarray(b, float); o = np.asarray(out, float); t = (b - a) / np.linalg.norm(b - a)
    pr = [(0.0, 0.0), (0.0, -0.10), (0.075, -0.10), (0.095, -0.055), (0.115, -0.045), (0.118, 0.0), (0.108, 0.0), (0.105, -0.036), (0.082, -0.050), (0.066, -0.090), (0.008, -0.090), (0.008, 0.0)]
    for (u0, v0), (u1, v1) in zip(pr, pr[1:] + pr[:1]):
        q = [a + o * u0 + np.array([0, v0, 0]), b + o * u0 + np.array([0, v0, 0]), b + o * u1 + np.array([0, v1, 0]), a + o * u1 + np.array([0, v1, 0])]; n = np.cross(q[1] - q[0], q[3] - q[0]); want = np.array([0, 0, 0]) + o * -(v1 - v0) + np.array([0, (u1 - u0), 0])
        if n.dot(want) < 0: q = q[::-1]
        B.quad('tw_metal', *q, col=col, al=0.6)
    for e, s in ((a, 1), (b, -1)): B.box('tw_metal', e + o * 0.055 + np.array([0, -0.05, 0]) + t * s * 0.001, np.abs(t) * 0.003 + np.abs(o) * 0.11 + np.array([0, 0.1, 0]), col, al=0.6)
    L = np.linalg.norm(b - a); k = max(2, int(L / 1.2))
    for i in range(k): B.box('tw_metal', a + t * L * (i + 0.5) / k + o * 0.055 + np.array([0, -0.004, 0]), np.abs(t) * 0.018 + np.abs(o) * 0.115 + np.array([0, 0.004, 0]), col, al=0.6)
    for d in downs:
        p = (a if d == 0 else b) + t * (0.12 if d == 0 else -0.12); y = p[1]; w = wall_at(p); r_ = [(-0.038, -0.028), (0.038, -0.028), (0.038, 0.028), (-0.038, 0.028)]
        path = [p + o * 0.055 + np.array([0, -0.09, 0]), p + o * 0.055 + np.array([0, -0.16, 0]), np.array([w[0], y - 0.52, w[2]]) + o * 0.045, np.array([w[0], ground + 0.24, w[2]]) + o * 0.045, np.array([w[0], ground + 0.10, w[2]]) + o * 0.24]
        B.rod('tw_metal', path, 0.035, col, prof=r_, up=t)
        for h in (0.35, 0.75): B.box('tw_metal', np.array([w[0], ground + 0.24 + (y - 0.52 - ground - 0.24) * h, w[2]]) + o * 0.04, np.abs(t) * 0.11 + np.abs(o) * 0.075 + np.array([0, 0.03, 0]), col, al=0.4)


def wall_boxes(B, I, b, bx, base, mat, col):
    """baseboards along the rooms' walls and casings round bare inner doorways"""
    f, c = b['floorY'], b['ceilY']; heads = [q for q in bx if q[0][1] > f + 2.05 and q[1][1] > c - 0.02]; feet = [q for q in bx if abs(q[0][1] - f) < 0.02]; cas = hexc('#c9c1ad') if mat else hexc('#6a4c33')
    for lo, hi, _ in feet:
        s = hi - lo; ax = 0 if s[0] >= s[2] else 2; o = 2 - ax; L = s[ax]
        if L < 0.12: continue
        for sg in (1, -1): p = (lo + hi) / 2; p[1] = f + 0.055; p[o] = (hi if sg > 0 else lo)[o] + sg * 0.006; z = np.zeros(3); z[ax] = L; z[1] = 0.11; z[o] = 0.012; I.box('tw_board', p, z, base, grain=ax, al=0.35, skip=((o, -sg), (1, -1)))
    for lo, hi, _ in heads:
        s = hi - lo; ax = 0 if s[0] >= s[2] else 2; o = 2 - ax; L = s[ax]
        if not 0.85 < L < 1.95 or any(np.all(q[0][[ax, o]] <= hi[[ax, o]] - 0.02) and np.all(q[1][[ax, o]] >= lo[[ax, o]] + 0.02) and q[1][ax] - q[0][ax] < L + 0.05 for q in feet): continue
        for sg in (1, -1):
            q0 = (lo + hi) / 2; q0[o] = (hi if sg > 0 else lo)[o] + sg * 0.008
            for e in (1, -1): p = q0.copy(); p[ax] += e * (L / 2 + 0.036); p[1] = (f + lo[1]) / 2; z = np.zeros(3); z[ax] = 0.075; z[1] = lo[1] - f; z[o] = 0.017; I.box('tw_board', p, z, cas, grain=1, al=0.5, skip=((o, -sg), (1, 1), (1, -1)))
            p = q0.copy(); p[1] = lo[1] + 0.04; z = np.zeros(3); z[ax] = L + 0.15; z[1] = 0.08; z[o] = 0.019; I.box('tw_board', p, z, cas, grain=ax, al=0.7, skip=((o, -sg),))
        p = (lo + hi) / 2                                        # the jamb lining
        for e in (1, -1): q = p.copy(); q[ax] += e * (L / 2 - 0.006); q[1] = (f + lo[1]) / 2; z = np.zeros(3); z[ax] = 0.012; z[1] = lo[1] - f; z[o] = s[o] + 0.004; I.box('tw_board', q, z, cas, grain=1, al=0.5)


def porch(E, b, lo, hi, trim, r):
    """a deck of real boards on a skirted frame, with steps down from it"""
    f = hi[1]; c = (lo + hi) / 2; s = hi - lo; ax = 0 if s[0] > s[2] else 2; o = 2 - ax; sg = np.sign(c[o] - (b['z'] if o == 2 else b['x'])); th = 0.035; W4 = (1, 1, 1); wood = hexc('#a79a88')
    E.box('tw_concrete', (c[0], lo[1] + (s[1] - 0.09) / 2, c[2]), (s[0] - 0.08, s[1] - 0.09, s[2] - 0.08), (0.45, 0.42, 0.38), al=0.1)
    n = int(round(s[o] / 0.142))
    for i in range(n):
        p = c.copy(); p[o] = lo[o] + s[o] * (i + 0.5) / n; p[1] = f - th / 2 + r.uniform(-0.002, 0.002); z = np.zeros(3); z[ax] = s[ax] + 0.05 + r.uniform(-0.015, 0.02); z[1] = th; z[o] = s[o] / n - 0.007; q = r.uniform(0.82, 1.1); E.box('tw_cedar', p, z, tuple(min(1, v * q) for v in (0.95, 0.93, 0.9)), grain=ax, al=0.5)
    front_ = (hi if sg > 0 else lo)[o]                             # the skirt: a rim board and lattice of uprights below
    for face, a2, L, at in ((o, ax, s[ax], front_), (ax, o, s[o], lo[ax]), (ax, o, s[o], hi[ax])):
        dr = sg if face == o else (-1 if at == lo[ax] else 1); p = c.copy(); p[face] = at + dr * 0.012; p[1] = f - th - 0.075; z = np.zeros(3); z[a2] = L; z[1] = 0.15; z[face] = 0.024; E.box('tw_board', p, z, trim, grain=a2, al=0.5); k = int(L / 0.135)
        for i in range(k): q = p.copy(); q[a2] = c[a2] - L / 2 + L * (i + 0.5) / k; q[1] = (f - th - 0.15 + lo[1] + 0.02) / 2; z = np.zeros(3); z[a2] = 0.085; z[1] = max(0.05, f - th - 0.15 - lo[1]); z[face] = 0.016; E.box('tw_board', q, z, trim, grain=1, al=0.12, skip=((1, 1), (1, -1), (face, -dr)))
    drop = 0.45
    for i in (1, 2):                                             # steps
        y = f - drop * i / 3; p = c.copy(); p[o] = front_ + sg * (0.16 + 0.29 * (i - 1)); p[1] = y - 0.02; z = np.zeros(3); z[ax] = 1.25; z[1] = 0.04; z[o] = 0.30; E.box('tw_cedar', p, z, (0.92, 0.9, 0.87), grain=ax, al=0.4); p = p.copy(); p[o] -= sg * 0.02; p[1] = (y - 0.04 + f - drop - 0.25) / 2; z = np.zeros(3); z[ax] = 1.18; z[1] = y - 0.04 - (f - drop - 0.25); z[o] = 0.22; E.box('tw_board', p, z, trim, grain=ax, al=0.15)


def porch_roof(E, b, lo, hi, trim, metal, ground):
    c = (lo + hi) / 2; s = hi - lo; ax = 0 if s[0] > s[2] else 2; o = 2 - ax; sg = np.sign(c[o] - (b['z'] if o == 2 else b['x'])); y0, rise = hi[1] + 0.03, 0.30; L = s[ax] / 2 + 0.06
    near = c[o] - sg * (s[o] / 2 - 0.0); far = c[o] + sg * (s[o] / 2 + 0.12)
    def P(a, v, y): p = np.zeros(3); p[ax] = c[ax] + a; p[o] = v; p[1] = y; return p
    q = [P(-L, far, y0), P(L, far, y0), P(L, near, y0 + rise), P(-L, near, y0 + rise)]; n = np.cross(q[1] - q[0], q[3] - q[0]); q = q if n[1] > 0 else [q[1], q[0], q[3], q[2]]; E.quad('tw_shingle', *q, col=(0.52, 0.50, 0.46), al=0.55)
    e = [P(-L, far, y0 - 0.03), P(L, far, y0 - 0.03), P(L, far, y0), P(-L, far, y0)]; n = np.cross(e[1] - e[0], e[3] - e[0]); E.quad('tw_shingle', *(e if n[o] * sg > 0 else e[::-1]), col=(0.4, 0.38, 0.35), al=0.5)
    for a in (-L, L):                                            # its gable-side cheeks
        t = [P(a, far, y0 - 0.03), P(a, near, y0 - 0.03), P(a, near, y0 + rise), P(a, far, y0)]; n = np.cross(t[1] - t[0], t[3] - t[0]); E.quad('tw_board', *(t if n[ax] * a > 0 else t[::-1]), col=trim, al=0.8)
    for a, w in ((0, 0),): p = P(0, far - sg * 0.05, (lo[1] + hi[1]) / 2 - 0.02); z = np.zeros(3); z[ax] = 2 * L; z[1] = 0.17; z[o] = 0.022; E.box('tw_board', p + (np.eye(3)[o] * sg * 0.03), z, trim, grain=ax, al=0.8)
    d = np.zeros(3); d[o] = sg; post = lambda p: P((-1.4 if p[ax] < c[ax] else 1.4), c[o] + sg * (s[o] / 2 - 0.05), 0) if True else None
    gutter(E, P(-L, far + sg * 0.005, y0 - 0.02), P(L, far + sg * 0.005, y0 - 0.02), d, metal, (), ground, post)


def front(E, I, d, out, trim, dark, comm, f, r):
    """casing, threshold and a light by an outer door"""
    ax, w = d['axis'], d['width']; c = [d['cx'], f, d['cz']]; oc = list(c); oc[2 if ax == 'x' else 0] += out * 0.13; O = Wall(E, ax, out, oc); m = 'tw_board' if not comm else 'tw_metal'; ew = w / 2 + 0.08
    for s in (1, -1): O.box(m, (s * (w / 2 + 0.045), 1.1, -0.125), (0.075, 2.2, 0.22), trim, grain=1, al=0.45)
    O.box(m, (0, 2.225, -0.125), (w + 0.16, 0.10, 0.22), trim, grain=0, al=0.7)
    if not comm:
        for s in (1, -1): O.box(m, (s * (ew + 0.045), 1.14, 0.0), (0.09, 2.30, 0.03), trim, grain=1, al=0.5)
        O.box(m, (0, 2.345, 0.0), (2 * ew + 0.26, 0.11, 0.036), trim, grain=0, al=0.8); O.box(m, (0, 2.412, 0.01), (2 * ew + 0.32, 0.024, 0.06), trim, grain=0, al=0.8)
        O.box('tw_metal', (ew + 0.26, 1.82, -0.01), (0.10, 0.14, 0.025), (0.05, 0.05, 0.05), al=0.6); O.rod('tw_metal', [(ew + 0.26, 1.86, 0.0), (ew + 0.26, 1.90, 0.07), (ew + 0.26, 1.86, 0.10)], 0.008, (0.05, 0.05, 0.05), n=6); O.box('tw_metal', (ew + 0.26, 1.83, 0.10), (0.115, 0.012, 0.115), (0.05, 0.05, 0.05), al=0.6)
        O.box('tw_metal', (ew + 0.26, 1.77, 0.10), (0.075, 0.11, 0.075), (0.75, 0.70, 0.55), al=0.6); O.box('tw_metal', (ew + 0.26, 1.71, 0.10), (0.095, 0.012, 0.095), (0.05, 0.05, 0.05), al=0.6)
    O.box('tw_metal', (0, 0.008, -0.10), (w + 0.02, 0.016, 0.24), (0.35, 0.33, 0.30), grain=0, al=0.3); ic = list(c); ic[2 if ax == 'x' else 0] -= out * 0.10; K = Wall(I, ax, -out, ic); tc = hexc('#c9c1ad') if not comm else hexc('#5a5248')
    for s in (1, -1): K.box('tw_board', (s * (w / 2 + 0.04), 1.1, 0.03), (0.085, 2.2, 0.018), tc, grain=1, al=0.5)
    K.box('tw_board', (0, 2.24, 0.03), (w + 0.18, 0.085, 0.02), tc, grain=0, al=0.7)


def chimney(B, lo, hi, r):
    c = (lo + hi) / 2; s = hi - lo; y = hi[1]
    for dy, g, h in ((-0.22, 0.06, 0.075), (-0.145, 0.11, 0.075), (0.035, 0.17, 0.07)): B.box('tw_brick_old' if dy < 0 else 'tw_concrete', (c[0], y + dy, c[2]), (s[0] + g, h, s[2] + g), (1, 1, 1), al=0.9)
    for x in (-0.15, 0.15): B.rod('tw_brick_red', [(c[0] + x, y + 0.05, c[2]), (c[0] + x, y + 0.34, c[2])], 0.105, (0.9, 0.62, 0.45), n=14); B.rod('tw_metal', [(c[0] + x, y + 0.341, c[2]), (c[0] + x, y + 0.345, c[2])], 0.08, (0.01, 0.01, 0.01), n=12)


def plant(B, lo, hi, big):
    """an air handler: panels, louvres, a fan, a duct"""
    c = (lo + hi) / 2; s = hi - lo; g = hexc('#a9a698'); B.box('tw_metal', c, s, g, al=0.5)
    for x in (-1, 1): B.box('tw_metal', (c[0] + x * s[0] * 0.25, c[1], c[2]), (0.02, s[1] - 0.06, s[2] + 0.016), g, al=0.5); B.box('tw_metal', (c[0] + x * (s[0] / 2 - 0.02), c[1], c[2]), (0.05, s[1] + 0.01, s[2] + 0.02), g, al=0.4)
    n = int(s[1] * 0.6 / 0.07)
    for i in range(n): a = 0.6; M = np.array([[1, 0, 0], [0, math.cos(a), -math.sin(a)], [0, math.sin(a), math.cos(a)]]); [B.box('tw_metal', (c[0], c[1] - s[1] * 0.3 + i * 0.07 + 0.03, c[2] + sg * (s[2] / 2 + 0.006)), (s[0] * 0.42, 0.075, 0.006), hexc('#8b887c'), rot=M if sg > 0 else M.T, al=0.5) for sg in (1, -1)]
    if big: B.rod('tw_metal', [(c[0], hi[1], c[2]), (c[0], hi[1] + 0.14, c[2])], 0.48, hexc('#8b887c'), n=24); B.rod('tw_metal', [(c[0], hi[1] + 0.142, c[2]), (c[0], hi[1] + 0.145, c[2])], 0.43, (0.02, 0.02, 0.02), n=24); [B.box('tw_metal', (c[0], hi[1] + 0.15, c[2]), (0.9, 0.012, 0.02), g, rot=np.array([[math.cos(a), 0, math.sin(a)], [0, 1, 0], [-math.sin(a), 0, math.cos(a)]]), al=0.5) for a in (0, 0.785, 1.571, 2.356)]
    B.box('tw_board', (c[0], lo[1] + 0.04, c[2]), (s[0] + 0.12, 0.08, s[2] + 0.12), hexc('#6a645a'), al=0.3)


def sign(B, b, lo, hi):
    c = (lo + hi) / 2; s = hi - lo; ax = 0 if s[0] > s[2] else 2; o = 2 - ax; sg = np.sign(c[o] - (b['z'] if o == 2 else b['x'])); i = list(SIGNS).index(b['kind']); B.box('tw_metal', c, s, hexc('#57524a'), al=0.6); L = s[ax]; h = s[1]
    def P(a, y): p = c.copy(); p[ax] += a; p[1] += y; p[o] = (hi if sg > 0 else lo)[o] + sg * 0.012; return p
    k = 1 if (ax == 0) == (sg > 0) else -1; v0, v1 = i / 6, (i + 1) / 6; m = 0.02; B.quad('tw_sign', P(-k * (L / 2 - m), -h / 2 + m), P(k * (L / 2 - m), -h / 2 + m), P(k * (L / 2 - m), h / 2 - m), P(-k * (L / 2 - m), h / 2 - m), uv=np.array([(0, v1), (1, v1), (1, v0), (0, v0)], float), al=0.6)
    for a in (-0.32, 0, 0.32): p = P(a * L, h / 2 + 0.05); e = np.zeros(3); e[o] = sg; B.rod('tw_metal', [p - e * 0.1, p + np.array([0, 0.18, 0]) + e * 0.05, p + np.array([0, 0.2, 0]) + e * 0.35], 0.014, (0.06, 0.06, 0.06), n=6); B.rod('tw_metal', [p + np.array([0, 0.22, 0]) + e * 0.33, p + np.array([0, 0.10, 0]) + e * 0.42], 0.075, (0.08, 0.10, 0.08), n=12)


def canopy(ps):
    """over the pumps: a banded fascia, a ribbed ceiling with lights, clad columns on kerbs"""
    B = Bag(3.2, 5.0); g = hexc('#b9b4a4'); red = hexc('#7d3226')
    for p in ps:
        for lo, hi, _ in boxes(p):
            c, s = (lo + hi) / 2, hi - lo
            if s[0] > 5:
                B.box('tw_metal', c, s, g, al=0.75)
                for y, h, col, o in ((lo[1] + 0.10, 0.10, red, 0.012), (hi[1] - 0.13, 0.05, red, 0.012), (hi[1] + 0.01, 0.05, hexc('#6d685d'), 0.03), (lo[1] + 0.02, 0.05, hexc('#6d685d'), 0.02)): B.box('tw_metal', (c[0], y, c[2]), (s[0] + 2 * o, h, s[2] + 2 * o), col, al=0.7)
                for i in range(int(s[0] / 0.4)): B.box('tw_metal', (lo[0] + 0.2 + i * 0.4, lo[1] - 0.008, c[2]), (0.03, 0.016, s[2] - 0.1), g, al=0.6)
                for x in (-0.3, 0, 0.3):
                    for z in (-0.25, 0.25): B.box('tw_metal', (c[0] + x * s[0], lo[1] - 0.04, c[2] + z * s[2]), (0.62, 0.08, 0.62), hexc('#8f8b80'), al=0.6); B.box('tw_metal', (c[0] + x * s[0], lo[1] - 0.082, c[2] + z * s[2]), (0.5, 0.006, 0.5), hexc('#cfccc0'), al=0.6)
            else:
                B.box('tw_metal', c, s, g); B.box('tw_metal', (c[0], lo[1] + 0.55, c[2]), (s[0] + 0.05, 1.1, s[2] + 0.05), red)
                for x in (-1, 1):
                    for z in (-1, 1): B.box('tw_metal', (c[0] + x * s[0] / 2, c[1], c[2] + z * s[2] / 2), (0.03, s[1], 0.03), hexc('#8f8b80'))
                B.box('tw_concrete', (c[0], lo[1] + 0.07, c[2]), (s[0] + 0.5, 0.16, s[2] + 0.5), (1, 1, 1), al=0.3)
    return B.prims()


def corners(E, b, y0, y1, trim, mat='tw_board', w=0.115, t=0.022, out=0.10):
    X, Z, w2, d2 = b['x'], b['z'], b['w'] / 2 + out, b['d'] / 2 + out
    for sx in (1, -1):
        for sz in (1, -1): E.box(mat, (X + sx * (w2 + t / 2), (y0 + y1) / 2, Z + sz * (d2 + t - w / 2)), (t, y1 - y0, w), trim, grain=1); E.box(mat, (X + sx * (w2 - w / 2), (y0 + y1) / 2, Z + sz * (d2 + t / 2)), (w, y1 - y0, t), trim, grain=1)


def gable(E, R_, b, trim, metal, ground, r, wallc, sid):
    """a pitched house: corner boards, water table, frieze, soffits, fascias, rakes, ridge, gutters and pipes, vents and a meter"""
    X, Z, w, d, f, top = b['x'], b['z'], b['w'], b['d'], b['floorY'], b['ceilY']; al = w >= d; span, ln = (d, w) if al else (w, d); rise = span * (0.45 if b['kind'] == 'barn' else 0.32); ov, le = 0.45, 0.4; hs = span / 2 + ov; ang = math.atan2(rise, hs); G_ = lambda a, y, c: np.array([X + a, y, Z + c]) if al else np.array([X + c, y, Z + a])
    dv = lambda a, y, c: np.abs(np.array([a, y, c]) if al else np.array([c, y, a])); gr = 0 if al else 2; bm = 'tw_board'; brick = not sid
    if not brick or b['kind'] in ('cabin', 'barn'): corners(E, b, f - 0.05, top, trim)
    for sg in (1, -1):                                           # along the eaves
        E.box(bm, G_(0, f - 0.09, sg * (span / 2 + 0.115)), dv(ln + 0.24, 0.13, 0.03), trim, grain=gr, al=0.12)
        E.box(bm, G_(0, top - 0.17, sg * (span / 2 + 0.113)), dv(ln + 0.2, 0.17, 0.024), trim, grain=gr, al=0.92)
        ye = top + 0.05 - 0.07 / math.cos(ang); q = [G_(-ln / 2 - le, ye, sg * hs), G_(ln / 2 + le, ye, sg * hs), G_(ln / 2 + le, ye, sg * (span / 2 + 0.09)), G_(-ln / 2 - le, ye, sg * (span / 2 + 0.09))]; n = np.cross(q[1] - q[0], q[3] - q[0]); R_.quad(bm, *(q if n[1] < 0 else q[::-1]), col=trim, al=0.9)
        R_.box(bm, G_(0, top + 0.035, sg * (hs + 0.012)), dv(ln + 2 * le, 0.175, 0.024), trim, grain=gr, al=0.9)
        o = np.sign(G_(0, 0, sg) - G_(0, 0, 0)) * (np.array([0, 0, 1]) if al else np.array([1, 0, 0])); wa = lambda p, sg=sg: G_(math.copysign(ln / 2 + 0.04, (p[0] - X) if al else (p[2] - Z)), 0, sg * (span / 2 + 0.10))
        if b['kind'] != 'barn': gutter(E, G_(-ln / 2 - le, top + 0.115, sg * (hs + 0.026)), G_(ln / 2 + le, top + 0.115, sg * (hs + 0.026)), o, metal, (0,) if r.random() < 0.55 else (0, 1), ground, wa)
    sl = math.hypot(hs, rise)
    for e in (1, -1):                                            # the gable ends
        E.box(bm, G_(e * (ln / 2 + 0.115), f - 0.09, 0), dv(0.03, 0.13, span + 0.24), trim, grain=2 - gr, al=0.12); E.box(bm, G_(e * (ln / 2 + 0.113), top + 0.0, 0), dv(0.024, 0.17, span + 0.2), trim, grain=2 - gr, al=0.9)
        for sg in (1, -1):
            a = np.array([0, math.cos(ang), 0]); u = G_(0, -math.sin(ang), sg * math.cos(ang)) - G_(0, 0, 0); nn = G_(0, math.cos(ang), sg * math.sin(ang)) - G_(0, 0, 0); xa = G_(1, 0, 0) - G_(0, 0, 0); M = np.stack([xa, nn, u], 1); M = M if np.linalg.det(M) > 0 else np.stack([-xa, nn, u], 1); mid = G_(e * (ln / 2 + le + 0.012), top + rise / 2 + 0.05 - 0.02, sg * hs / 2)
            R_.box(bm, mid, (0.024, 0.19, sl + 0.02), trim, rot=M, grain=2, al=0.9); R_.box('tw_metal', mid + nn * 0.092 - xa * e * 0.03, (0.10, 0.008, sl + 0.02), metal, rot=M, grain=2, al=0.7)
            q0, q1 = G_(e * (ln / 2 + le), top + 0.05 - 0.078 / math.cos(ang), sg * hs), G_(e * (ln / 2 + le), top + 0.05 + rise - 0.078 / math.cos(ang), 0); dd = xa * -e * (le - 0.06); q = [q0, q1, q1 + dd, q0 + dd]; n = np.cross(q[1] - q[0], q[3] - q[0]); R_.quad(bm, *(q if n[1] < 0 else q[::-1]), col=trim, al=0.9)
        if b['kind'] != 'barn':                                  # a louvred vent
            y = top + rise * 0.52; hw, hh = 0.24, 0.32; xo = e * (ln / 2 + 0.045); R_.box(bm, G_(xo + e * 0.02, y, 0), dv(0.05, 2 * hh + 0.14, 2 * hw + 0.14), trim, grain=1, al=0.8); R_.box('tw_metal', G_(xo + e * 0.047, y, 0), dv(0.004, 2 * hh, 2 * hw), (0.01, 0.01, 0.01), al=0.8)
            for i in range(8): R_.box(bm, G_(xo + e * 0.058, y - hh + 0.04 + i * 0.08, 0), dv(0.026, 0.05, 2 * hw), trim, grain=2 - gr, al=0.8)
    for sg in (1, -1):                                           # ridge
        u = G_(0, -math.sin(ang), sg * math.cos(ang)) - G_(0, 0, 0); nn = G_(0, math.cos(ang), sg * math.sin(ang)) - G_(0, 0, 0); xa = G_(1, 0, 0) - G_(0, 0, 0); M = np.stack([xa, nn, u], 1); M = M if np.linalg.det(M) > 0 else np.stack([-xa, nn, u], 1); met = b['kind'] in ('cabin', 'barn')
        R_.box('tw_shingle' if not met else 'tw_metal', G_(0, top + rise + 0.05 + 0.07 / math.cos(ang), 0) + u * 0.075 - nn * 0.004, (ln + 2 * le + 0.02, 0.022, 0.16), (0.5, 0.49, 0.46) if not met else metal, rot=M, al=0.55)
    if b['kind'] in ('house', 'house_l'):
        for i in range(2): a, c = r.uniform(-0.32, 0.32) * ln, r.choice([1, -1]) * r.uniform(0.22, 0.6) * hs; y = top + 0.05 + rise * (1 - abs(c) / hs); R_.rod('tw_metal', [G_(a, y, c), G_(a, y + r.uniform(0.32, 0.5), c)], 0.035 if i else 0.05, (0.10, 0.10, 0.10) if i else metal, n=10); R_.box('tw_metal', G_(a, y + 0.075, c), dv(0.2, 0.03, 0.2), (0.12, 0.12, 0.12), al=0.5)
        e = r.choice([1, -1]); c = r.choice([1, -1]) * (span / 2 - 0.55); x = e * (ln / 2 + 0.10)       # the electricity meter and its mast
        if not any(abs(((q['cx'] - X) if al else (q['cz'] - Z)) - e * ln / 2) < 0.1 and abs(((q['cz'] - Z) if al else (q['cx'] - X)) - c) < 0.95 for q in b['_open']):
            g = hexc('#8d8c84'); xa = G_(1, 0, 0) - G_(0, 0, 0); E.box('tw_metal', G_(x + e * 0.055, f + 1.25, c), dv(0.11, 0.42, 0.26), g); E.rod('tw_metal', [G_(x + e * 0.10, f + 1.32, c), G_(x + e * 0.17, f + 1.32, c)], 0.085, g, n=18); E.rod('tw_metal', [G_(x + e * 0.17, f + 1.32, c), G_(x + e * 0.195, f + 1.32, c)], 0.07, (0.12, 0.13, 0.13), n=18)
            E.rod('tw_metal', [G_(x + e * 0.05, f + 1.45, c), G_(x + e * 0.05, top + 0.1, c)], 0.022, g, n=8); E.rod('tw_metal', [G_(x + e * 0.05, f + 1.05, c), G_(x + e * 0.05, ground - 0.1, c)], 0.018, g, n=8)


def parapet(E, R_, b, trim, metal, ground, r, wallc, sid):
    """a flat-roofed block: coping, a cornice band, a plinth, scuppers with pipes, a wall pack light"""
    X, Z, w, d, f, top = b['x'], b['z'], b['w'], b['d'], b['floorY'], b['ceilY']; y = top + 0.85; cap = hexc('#6d685d')
    for c, s in (((X, y + 0.02, Z + d / 2 + 0.05), (w + 0.42, 0.05, 0.34)), ((X, y + 0.02, Z - d / 2 - 0.05), (w + 0.42, 0.05, 0.34)), ((X + w / 2 + 0.05, y + 0.021, Z), (0.34, 0.05, d + 0.42)), ((X - w / 2 - 0.05, y + 0.021, Z), (0.34, 0.05, d + 0.42))): R_.box('tw_metal', c, s, cap, al=0.8)
    for sz in (1, -1): R_.box('tw_concrete', (X, top + 0.06, Z + sz * (d / 2 + 0.155)), (w + 0.36, 0.14, 0.09), (0.8, 0.78, 0.74), al=0.85); E.box('tw_concrete', (X, f - 0.06, Z + sz * (d / 2 + 0.12)), (w + 0.28, 0.16, 0.05), (0.8, 0.78, 0.74), al=0.1)
    for sx in (1, -1): R_.box('tw_concrete', (X + sx * (w / 2 + 0.155), top + 0.06, Z), (0.09, 0.14, d + 0.40), (0.8, 0.78, 0.74), al=0.85); E.box('tw_concrete', (X + sx * (w / 2 + 0.12), f - 0.06, Z), (0.05, 0.16, d + 0.28), (0.8, 0.78, 0.74), al=0.1)
    for sx in (1, -1):
        for t in (-0.36, 0.36):
            z = Z + t * d; x = X + sx * (w / 2 + 0.10)
            if any(abs(q['cx'] - x) < 0.3 and abs(q['cz'] - z) < 1.6 for q in b['_open']): continue
            E.box('tw_metal', (x + sx * 0.11, top - 0.12, z), (0.18, 0.24, 0.26), metal, al=0.8); E.rod('tw_metal', [(x + sx * 0.09, top - 0.24, z), (x + sx * 0.09, ground + 0.26, z), (x + sx * 0.28, ground + 0.12, z)], 0.05, metal, n=10)
            for h in (0.3, 0.7): E.box('tw_metal', (x + sx * 0.05, f + (top - f) * h, z), (0.10, 0.035, 0.15), metal, al=0.5)


def export(path, name, blds):                                 # normals are bytes: smaller, and Godot reads them (strict glTF tools may not)
    j = {'asset': {'version': '2.0', 'generator': 'rekindle objects'}, 'scene': 0, 'scenes': [{'nodes': [0]}], 'nodes': [{'name': name or 'root', 'children': []}], 'meshes': [], 'materials': [], 'accessors': [], 'bufferViews': []}; buf = bytearray(); mats = {}; seen = {}
    def a_(a, c, t, tg, mm=False, norm=False, stride=0):
        a = np.ascontiguousarray(a)
        while len(buf) % 4: buf.append(0)
        j['bufferViews'].append({'buffer': 0, 'byteOffset': len(buf), 'byteLength': a.nbytes, 'target': tg, **({'byteStride': stride} if stride else {})}); buf.extend(a.tobytes()); d = {'bufferView': len(j['bufferViews']) - 1, 'componentType': c, 'count': len(a), 'type': t}
        if norm: d['normalized'] = True
        if mm: d['min'] = a.min(0).tolist(); d['max'] = a.max(0).tolist()
        j['accessors'].append(d); return len(j['accessors']) - 1
    def add(n, parent):
        e = {}; j['nodes'].append(e); me = len(j['nodes']) - 1; j['nodes'][parent].setdefault('children', []).append(me)
        if n['name']: e['name'] = n['name']
        if n['at'] is not None: e['matrix'] = n['at']
        if n.get('extras'): e['extras'] = n['extras']
        if n['prims'] and id(n['prims']) in seen: e['mesh'] = seen[id(n['prims'])]
        elif n['prims']:
            ps = []
            for p in n['prims']:
                if p['mat'] not in mats: mats[p['mat']] = len(j['materials']); j['materials'].append({'name': p['mat'], 'pbrMetallicRoughness': {}})
                t = {'POSITION': a_(p['pos'].astype(np.float32), 5126, 'VEC3', 34962, True), 'NORMAL': a_(np.concatenate([np.round(np.clip(p['nor'], -1, 1) * 127), np.zeros((len(p['nor']), 1))], 1).astype(np.int8), 5120, 'VEC3', 34962, norm=True, stride=4), 'TEXCOORD_0': a_(p['uv'].astype(np.float32), 5126, 'VEC2', 34962)}
                if p.get('col') is not None: t['COLOR_0'] = a_((np.clip(p['col'], 0, 1) * 255 + 0.5).astype(np.uint8), 5121, 'VEC4', 34962, norm=True)
                big = len(p['pos']) > 65535; ps.append({'attributes': t, 'indices': a_(p['idx'].astype(np.uint32 if big else np.uint16), 5125 if big else 5123, 'SCALAR', 34963), 'material': mats[p['mat']]})
            j['meshes'].append({'primitives': ps}); e['mesh'] = seen[id(n['prims'])] = len(j['meshes']) - 1
        for c in n['kids']: add(c, me)
    for b in blds: add(b, 0)
    while len(buf) % 4: buf.append(0)
    j['buffers'] = [{'byteLength': len(buf)}]; js = json.dumps(j, separators=(',', ':')).encode(); js += b' ' * (-len(js) % 4)
    with open(path + '.part', 'wb') as f: f.write(struct.pack('<III', 0x46546C67, 2, 28 + len(js) + len(buf)) + struct.pack('<II', len(js), 0x4E4F534A) + js + struct.pack('<II', len(buf), 0x004E4942) + bytes(buf))
    os.replace(path + '.part', path)


def main():
    skins(); sign_maps(); J, bn = load(git('assets/world/town.glb')); T = json.loads(git('assets/world/town.json')); D, db = load(open(os.path.join(HERE, 'parts', 'doors.glb'), 'rb').read()); leaf = {n['name']: prims(D, db, n['mesh'])[0] for n in D['nodes'] if 'mesh' in n}
    N = J['nodes']; blds = {b['id']: b for b in T['buildings']}; doors = {d['id']: d for d in T['doors']}; wins = {w['id']: w for w in T['windows']}; tris0 = tris1 = 0
    mats = {}
    def collect(i, M=np.zeros(3)):
        """primitives below a node, moved to its place"""
        n = N[i]; m = n.get('matrix'); t = M + (np.array(m[12:15]) if m else 0); out = []
        if m and (abs(m[0] - 1) > 1e-4): raise SystemExit('a turned node in town.glb')
        if 'mesh' in n:
            for p in prims(J, bn, n['mesh']): p['pos'] = p['pos'] + t; out.append(p)
        for c in n.get('children', []): out += collect(c, t)
        return out
    def node(name, at=None, rot=None, ps=None, kids=()): return {'name': name, 'at': at, 'rot': rot, 'prims': ps, 'kids': list(kids)}
    out = []; root = J['scenes'][0]['nodes'][0]
    if len(J['scenes'][0]['nodes']) != 1: print('roots', len(J['scenes'][0]['nodes']))
    for bi in N[root].get('children', []):
        bn_ = N[bi]
        if not str(bn_.get('name', '')).startswith('b'): out.append(node(None, kids=[node(None, ps=[q]) for q in canopy(collect(bi))])); continue
        b = blds[int(bn_['name'][1:])]; r = random.Random(b['id'] * 31 + 5); k = b['kind']; comm = k not in ('house', 'house_l', 'cabin', 'barn'); f, ce = b['floorY'], b['ceilY']; ground = f - (0.15 if comm else 0.45)
        X, Z, w2, d2 = b['x'], b['z'], b['w'] / 2, b['d'] / 2; E, I, RF = Bag(ground, ce - ground), Bag(f, ce - f), Bag(ground, ce - ground); kids = []; ext = roof = inte = None; b['_open'] = [q for q in T['doors'] + T['windows'] if q['building'] == b['id']]
        for c in bn_.get('children', []):
            nm = N[c].get('name') or ''
            if nm.startswith('win'):
                at = np.array(N[c]['matrix'][12:15]); q = prims(J, bn, N[c]['mesh'])[0]; e = q['pos'].max(0) - q['pos'].min(0); wd = wins[int(nm[3:])]; wd['ww'], wd['wh'] = float(max(e[0], e[2])), float(e[1]); q['mat'] = 'tw_glass'; q['uv'] = q['pos'][:, [0, 1]] * 1.0 + at[[0, 1]] + at[2]
                kids.append((c, {**node(nm, N[c]['matrix'], None, [q]), 'extras': N[c].get('extras')}))
            elif nm.startswith('door'):
                d = doors[int(nm[4:])]; lk = N[c]['children']; old = prims(J, bn, N[lk[0]]['mesh'])[0]; kind = {'m8_woodDark': 'ext', 'm146_wood': 'int', 'm38_glassDirty': 'shop'}[old['mat']]; lw = 2 * float(N[lk[0]]['matrix'][12]); sc = lw / (0.96 if kind != 'shop' else 1.8); L = Bag(0, 2.2); col = hexc(r.choice(DOOR)) if kind == 'ext' else hexc(r.choice(['#bdb39c', '#a89a80', '#8a6f52', '#b5afa0']))
                key = (kind, col, round(sc, 2)); p = dict(leaf[kind]); p['pos'] = p['pos'] * np.array([sc, 1, 1], np.float32); L.mesh('tw_door', p, col=col); ps = L.prims()
                if kind == 'shop':
                    G_ = Bag()
                    for s in (0.25, 0.75): G_.quad('tw_glass', (lw * s - 0.42, 0.22, 0), (lw * s + 0.42, 0.22, 0), (lw * s + 0.42, 2.05, 0), (lw * s - 0.42, 2.05, 0))
                    ps += G_.prims()
                ps = mats.setdefault(key, ps); kids.append((c, node(nm, N[c]['matrix'], None, ps)))
            elif nm.endswith('_roof'): roof = c
            elif nm.endswith('_int'): inte = c
            else: ext = c
        # ---- colours of this house
        ep = collect(ext); rp = collect(roof); ip = collect(inte); names = {p['mat'].split('_', 1)[1] for p in ep}; sid = next((x for x in names if x.startswith('siding')), None); wallc = hexc(r.choice(PAINT[sid])) if sid else (1, 1, 1)
        trim = hexc(r.choice(TRIM)) if not comm else hexc('#4b443b'); dark = hexc(r.choice(DARK)) if r.random() < 0.6 and not comm else trim; metal = hexc(r.choice(['#c9c6bb', '#b8b4a6', '#6b5a48'])); W4 = (1, 1, 1); wm = {'brick': 'tw_brick_red', 'brickRed': 'tw_brick_old', 'concrete': 'tw_block', 'wood': 'tw_cedar', 'woodDark': 'tw_planks'}
        wood_wall = k in ('cabin', 'barn'); vol = {}
        for p in ep:
            m = p['mat'].split('_', 1)[1]
            if m.startswith('siding'): reskin(E, p, 'tw_siding', wallc)
            elif m == 'concrete':                                  # the foundation comes first; what stands on it are block walls
                for i, (lo, hi, _) in enumerate(boxes(p)): fd = lo[1] < f - 0.6; E.box('tw_concrete' if fd else 'tw_block', (lo + hi) / 2, hi - lo, W4 if fd else hexc(['#b9b5a6', '#a7ab9f', '#c2b89e'][b['id'] % 3]))
            elif m in ('brick', 'brickRed'): reskin(E, p, wm[m])
            elif m == 'plasticWhite':
                for lo, hi, _ in boxes(p): E.box('tw_board' if not comm else 'tw_metal', (lo + hi) / 2, hi - lo, trim, grain=int(np.argmax(hi - lo)), al=0.6)
            elif m == 'woodDark':
                for lo, hi, _ in boxes(p):
                    s = hi - lo
                    if wood_wall and max(s[0], s[2]) > 0.3 and min(s[0], s[2]) < 0.105 and s[1] > 0.1: E.box('tw_planks', (lo + hi) / 2, s, W4)
                    else:
                        E.box('tw_board' if not comm else 'tw_metal', (lo + hi) / 2, s, dark if s[1] > 1 else trim, grain=int(np.argmax(s)), al=0.55)
                        if s[0] < 0.13 and s[2] < 0.13 and s[1] > 2.3 and not comm:      # a porch post: base and capital
                            for y, h, g in ((lo[1] + 0.09, 0.18, 0.17), (hi[1] - 0.06, 0.10, 0.17), (hi[1] - 0.16, 0.05, 0.15)): E.box('tw_board', ((lo[0] + hi[0]) / 2, y, (lo[2] + hi[2]) / 2), (g, h, g), dark, al=0.5)
            elif m == 'wood':
                for lo, hi, _ in boxes(p):
                    s = hi - lo
                    if hi[1] < f + 0.02 and s[1] > 0.2: porch(E, b, lo, hi, trim, r)
                    else: E.box('tw_cedar', (lo + hi) / 2, s, W4)
            elif m == 'roofShingle':
                for lo, hi, _ in boxes(p):                         # the porch roof: a shallow pitch over the flat board
                    E.box('tw_board', (lo + hi) / 2, hi - lo, trim, grain=int(np.argmax(hi - lo)), al=0.9); porch_roof(E, b, lo, hi, trim, metal, ground)
        for wd in [wins[int(N[c]['name'][3:])] for c in bn_['children'] if (N[c].get('name') or '').startswith('win')]:
            o = np.sign(wd['cz'] - Z) if wd['axis'] == 'x' else np.sign(wd['cx'] - X); window(E, I, wd, b, trim, o, wd['ww'], wd['wh'], comm)
        for c, nd in kids:
            if nd['name'].startswith('door'):
                d = doors[int(nd['name'][4:])]; ax = d['axis']; off = (d['cz'] - Z) if ax == 'x' else (d['cx'] - X)
                if abs(abs(off) - (d2 if ax == 'x' else w2)) < 0.02: front(E, I, d, np.sign(off), trim, dark, comm, f, r)
        for p in rp:
            m = p['mat'].split('_', 1)[1]
            if m == 'roofShingle': reskin(RF, p, 'tw_shingle', hexc(['#b9b4ab', '#a5a7a8', '#b3a595', '#9ba093'][b['id'] % 4]), 0.55)
            elif m == 'roofMetal' and not comm: reskin(RF, p, 'tw_sheet', W4, 0.55)
            elif m == 'roofMetal': reskin(RF, p, 'tw_concrete', hexc('#8a8780'), 0.3)
            elif m.startswith('siding'): reskin(RF, p, 'tw_siding', wallc, 0.75)
            elif m == 'brickRed' and not comm:
                bs = boxes(p); ch = [q for q in bs if q[1][0] - q[0][0] < 0.8 and q[1][2] - q[0][2] < 0.8 and len(bs) and q[1][1] > ce + 1.0]
                P_ = p['pos']; P_[:, 1] = np.where(P_[:, 1] < ce + 0.05, ce + 0.05, P_[:, 1])      # none of the stack shows through the ceiling
                reskin(RF, p, 'tw_brick_old', W4, 0.8); [chimney(RF, q[0], q[1], r) for q in ch[-1:]]
            elif m in wm and comm: reskin(RF, p, wm[m], hexc(['#b9b5a6', '#a7ab9f', '#c2b89e'][b['id'] % 3]) if m == 'concrete' else W4, 0.85)
            elif m in ('wood', 'woodDark'):
                if wood_wall and len(p['idx']) != 72: reskin(RF, p, 'tw_cedar' if k == 'cabin' else 'tw_planks', W4, 0.75)
                else: [RF.box('tw_board', (lo + hi) / 2, hi - lo, trim, grain=int(np.argmax(hi - lo)), al=0.9) for lo, hi, _ in boxes(p)]
            elif m in ('metal', 'metalDark'): [plant(RF, lo, hi, m == 'metal') for lo, hi, _ in boxes(p)]
            elif m == 'factoryGrey': [sign(RF, b, lo, hi) for lo, hi, _ in boxes(p)]
            else: raise SystemExit('roof material ' + m)
        (gable if not comm or k == 'barn' else parapet)(E, RF, b, trim, metal, ground, r, wallc, sid)
        base = hexc('#c9c1ad') if not comm else hexc('#3a3733')
        for p in ip:
            m = p['mat'].split('_', 1)[0]; full = p['mat'].split('_', 1)[1]
            if full == 'woodFloor': reskin(I, p, 'tw_floor_wood', W4, 0.5)
            elif full == 'tile': reskin(I, p, 'tw_floor_tile', W4, 0.5)
            elif m == 'm374': reskin(I, p, 'tw_plaster', hexc(WALL['m374']), 0.62)
            elif full.startswith('plaster'): reskin(I, p, 'tw_plaster', hexc(WALL[m])); wall_boxes(E, I, b, boxes(p), base, True, None)
            elif full == 'wood': reskin(I, p, 'tw_cedar', W4)
            elif full == 'concrete':
                for lo, hi, _ in boxes(p): fl = hi[1] < f + 0.02; I.box('tw_concrete' if fl else 'tw_block', (lo + hi) / 2, hi - lo, W4 if fl else hexc('#a9a698'), al=0.5 if fl else None)
            elif full == 'metalDark': reskin(I, p, 'tw_sheet', W4, 0.6)
            else: raise SystemExit('inside material ' + full)
        nd = node(bn_['name'], kids=[q for _, q in kids] + [node(None, kids=[node(None, ps=[q]) for q in E.prims()]), node(N[roof]['name'], kids=[node(None, ps=[q]) for q in RF.prims()]), node(N[inte]['name'], kids=[node(None, kids=[node(None, ps=[q]) for q in I.prims()])])]); out.append(nd)
        tris1 += sum(len(q['idx']) // 3 for B in (E, I, RF) for q in B.prims())
    export(os.path.join(W, 'town.glb'), N[root].get('name'), out); print('town', len(out), 'buildings', tris1, 'tris without doors and panes', os.path.getsize(os.path.join(W, 'town.glb')) // 1024, 'kB')


if __name__ == '__main__': main()
