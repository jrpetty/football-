"""The body as points in texture space: every texel's place, direction and
part, 3D noise to paint with, and height -> normals. Set SURF_SIZE first."""
import os, bpy
from common import *
S = int(os.environ.get('SURF_SIZE', 1024)); rs = np.random.RandomState(5)
B = body(); H, G = game()
bpy.ops.wm.read_factory_settings(use_empty=True)
o = make_mesh('b', B['M'], B['fv'], B['ft'], B['VT']); m = o.modifiers.new('s', 'SUBSURF'); m.levels = 2
me = bpy.data.meshes.new_from_object(o.evaluated_get(bpy.context.evaluated_depsgraph_get())); P, T, L, U = read_mesh(me)
N = vnormals(P, T); uvc = U[L]; ci = np.arange(len(L) * 3).reshape(-1, 3)
im, cov = raster(S, T, uvc.reshape(-1, 2), np.concatenate([P, N], 1), ci)
tu, tv = frames(P, T, uvc)
tb, _ = raster(S, ci, uvc.reshape(-1, 2), np.repeat(np.concatenate([tu, tv], 1), 3, 0), ci)
gm = np.zeros((H['nv'], 2), np.float32); gm[:, 0] = G['lip'] / 255; gm[:, 1] = G['ear'] / 255
gw = np.zeros((H['nv'], 28)); nn = H['nv'] + H['nt']
for k in range(4): np.add.at(gw, (np.arange(H['nv']), G['wi'].reshape(4, nn)[k, :H['nv']]), G['ww'].reshape(4, nn)[k, :H['nv']] / 255)
att = np.concatenate([gm, gw[:, [5, 20, 27]].sum(1, keepdims=True), gw[:, [4]], gw[:, [9, 21, 22, 23, 13, 24, 25, 26]].sum(1, keepdims=True), gw[:, [8, 12]].sum(1, keepdims=True), gw[:, [7, 11]].sum(1, keepdims=True), gw[:, 14:20].sum(1, keepdims=True), gw[:, [16, 19]].sum(1, keepdims=True)], 1)
mk, _ = raster(S, G['L0'].reshape(-1, 3), G['UV'], att); mk = dilate(mk, _, 6)
I = np.where(cov.ravel() > 0)[0]; X = im.reshape(-1, 6)[I]; p, n = X[:, :3], norm(X[:, 3:]); lu, lv = np.linalg.norm(tb.reshape(-1, 6)[I][:, :3], axis=1), np.linalg.norm(tb.reshape(-1, 6)[I][:, 3:], axis=1)
lip, ear, head, neck, hand, fore, upper, leg, foot = mk.reshape(-1, 9)[I].T
x, y, z = p.T; ax = abs(x); print('texels', len(I), flush=True)
assert np.isfinite(X).all()
def h3(a, b, c, s):
    h = (a * 374761393 + b * 668265263 + c * 1274126177 + s * 974634777).astype(np.int64) & 0xffffffff; h = ((h ^ (h >> 13)) * 1274126177) & 0xffffffff; return ((h ^ (h >> 16)) & 0xffffff) / 16777215.
def vn(q, s=0):
    i = np.floor(q).astype(np.int64); f = q - i; f = f * f * (3 - 2 * f); r = 0
    for a in (0, 1):
        for b in (0, 1):
            for c in (0, 1): r = r + h3(i[:, 0] + a, i[:, 1] + b, i[:, 2] + c, s) * (f[:, 0] if a else 1 - f[:, 0]) * (f[:, 1] if b else 1 - f[:, 1]) * (f[:, 2] if c else 1 - f[:, 2])
    return r.astype(np.float32)
def fbm(q, o=4, s=0): return sum(vn(q * 2.03 ** k + k * 7.3, s + k) * .5 ** k for k in range(o)) / (2 - .5 ** (o - 1))
def ridge(q, o=3, s=0): return sum((1 - abs(2 * vn(q * 2.07 ** k + k * 3.1, s + k) - 1)) * .5 ** k for k in range(o)) / (2 - .5 ** (o - 1))
g = lambda a, b=0, s=1: np.exp(-((a - b) / s) ** 2)
def full(v, fill=0): f = np.full(S * S, fill, np.float32); f[I] = v; return f.reshape(S, S)
def seg(q, a, b):  # distance to a polyline and place along it
    best = np.full(len(q), 9., np.float32); at = np.zeros(len(q), np.float32); m = len(a) - 1 if b is None else 1
    pts = a if b is None else [a, b]
    for i in range(m):
        A, C = np.array(pts[i]), np.array(pts[i + 1]); d = C - A; t = np.clip(((q - A) @ d) / (d @ d), 0, 1); r = np.linalg.norm(q - A - t[:, None] * d, axis=1); k = r < best; best[k] = r[k]; at[k] = (i + t[k]) / m
    return best, at
face = head * sm(.015, .06, z); mir = np.stack([ax, y, z], 1)
E = np.array([.0307, 1.6839, .0913]); sd = np.where(x < 0, 40., 0.)
q3 = p
def nmap(h, im_, cov_, extra=1.):
    h = full(h); f = im_; du = np.zeros_like(h); dv = np.zeros_like(h); c = cov_ > 0
    a = c & np.roll(c, 1, 1) & np.roll(c, -1, 1); du[a] = ((np.roll(h, -1, 1) - np.roll(h, 1, 1)) * S / 2)[a]; b = c & np.roll(c, 1, 0) & np.roll(c, -1, 0); dv[b] = (-(np.roll(h, -1, 0) - np.roll(h, 1, 0)) * S / 2)[b]
    v = np.stack([-du.ravel()[I] / lu * extra, -dv.ravel()[I] / lv * extra, np.ones(len(I))], 1); return norm(v)
def out(name, cols, q, pad=16, fill=None):
    print(name, 'bad', (~np.isfinite(cols)).sum(), cols.min(0), cols.max(0)); assert np.isfinite(cols).all()
    a = np.zeros((S, S, cols.shape[1]), np.float32); a.reshape(-1, cols.shape[1])[I] = cols; a = dilate(a, cov, pad)
    c = cov.copy()
    if fill is not None: e = (dilate(np.repeat(cov[..., None].astype(np.float32), 1, 2), cov, pad)[..., 0] == 0); a[e] = fill
    save(name, a, q)
