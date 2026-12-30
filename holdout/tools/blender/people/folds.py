"""Simulated clothes -> what the game keeps of them.
 foldS, foldH  r, g the tilt of the small folds, b how open to the light they are
 dirtM         r blood down the front, g blood sprayed, b mud
 ../people/folds.bin  how far each corner of the body mesh is pushed out or in
                      by the big folds: int8, 0.15 mm steps, soft then heavy"""
import sys, os, bpy
from scipy.spatial import cKDTree
os.environ['SURF_SIZE'] = sys.argv[1] if len(sys.argv) > 1 else '1024'
from surf import *
def lap(Q, ed, it, k=.5):
    n = len(Q); deg = np.maximum(np.bincount(ed.ravel(), minlength=n), 1)[:, None]
    for _ in range(it):
        s = np.stack([np.bincount(ed[:, 0], Q[ed[:, 1], a], n) + np.bincount(ed[:, 1], Q[ed[:, 0], a], n) for a in range(Q.shape[1])], 1); Q = Q * (1 - k) + s / deg * k
    return Q
def ao(Q, T, uvc, n=1024):
    """how open each point is, by Cycles, painted on the body's layout"""
    me = bpy.data.meshes.new('q'); me.from_pydata([(v[0], -v[2], v[1]) for v in Q], [], T.tolist()); uv = me.uv_layers.new(); uv.data.foreach_set('uv', uvc.reshape(-1, 2).astype(np.float32).ravel()); me.polygons.foreach_set('use_smooth', [True] * len(T)); me.update()
    o = bpy.data.objects.new('q', me); sc = bpy.context.scene; sc.collection.objects.link(o); bpy.context.view_layer.objects.active = o; o.select_set(True)
    i = bpy.data.images.new('ao', n, n, float_buffer=True); m = bpy.data.materials.new('m'); m.use_nodes = True; t = m.node_tree.nodes.new('ShaderNodeTexImage'); t.image = i; m.node_tree.nodes.active = t; me.materials.append(m)
    sc.render.engine = 'CYCLES'; sc.cycles.samples = 48; sc.render.threads_mode = 'FIXED'; sc.render.threads = 2
    w = bpy.data.worlds.new('w'); sc.world = w; w.light_settings.distance = .03
    bpy.ops.object.bake(type='AO', margin=4); a = np.array(i.pixels[:], np.float32).reshape(n, n, 4)[::-1, :, 0]; bpy.data.objects.remove(o); return a
disp = []; nv = H['nv']; UVg = G['UV']
for kind, name in (('soft', 'foldS'), ('heavy', 'foldH')):
    f = next(f for f in (f'{OUT}/fine_{kind}.npz', f'{OUT}/cloth_{kind}.npz') if os.path.exists(f)); z_ = np.load(f); print(kind, f)
    acc = np.zeros((S, S, 3), np.float32); acc[...] = (0, 0, 1); dv = np.zeros(nv)
    for part in ('legs', 'top'):
        Q, Q0, T, L, U = (z_[part + k].astype(np.float64 if k in ('P', 'Q0') else z_[part + k].dtype) for k in ('P', 'Q0', 'T', 'L', 'U')); uvc = U[L]
        ed = np.unique(np.sort(np.concatenate([T[:, [0, 1]], T[:, [1, 2]], T[:, [2, 0]]]), 1), axis=0); h = np.median(np.linalg.norm(Q[ed[:, 0]] - Q[ed[:, 1]], axis=1)); its = lambda r: max(1, int(2 * (r / h) ** 2))
        fine = lap(Q, ed, 1, .35); Qs = lap(Q, ed, its(.013)); Qb = lap(Q, ed, its(.055)); N1 = vnormals(fine, T); Ns = vnormals(Qs, T); Nb = vnormals(Qb, T)
        tu, tv = frames(Qs, T, uvc); ci = np.arange(len(T) * 3).reshape(-1, 3)
        at = np.concatenate([np.repeat(tu, 3, 0), np.repeat(tv, 3, 0), N1[T].reshape(-1, 3), Ns[T].reshape(-1, 3)], 1); m, cv = raster(S, ci, uvc.reshape(-1, 2), at, ci)
        tU, tV, n1, ns = (norm(m[..., k:k + 3]) for k in (0, 3, 6, 9)); w = np.maximum((n1 * ns).sum(-1), .2); a = ao(fine, T, uvc, S); cav = .55 + .45 * sm(.1, .92, blur(a[..., None], 2)[..., 0]); cav = np.where(a < .06, .8, cav); cav = blur(cav[..., None], 1)[..., 0]
        tl = lambda v: np.tanh(blur(v[..., None].astype(np.float32), 1)[..., 0] * sm(.03, .2, a) / .6) * .6
        img = np.stack([(n1 * tU).sum(-1) / w, (n1 * tV).sum(-1) / w, cav], -1).astype(np.float32); img[..., 0] = tl(img[..., 0]); img[..., 1] = tl(img[..., 1]); img = dilate(img * cv[..., None], cv, 10)
        k = np.ones((S, S), np.float32) if part == 'legs' else dilate((full(sm(.955, .995, y)))[..., None], cov, 8)[..., 0]
        has = dilate(cv[..., None].astype(np.float32), cv, 6)[..., 0] > 0; k = (k * has)[..., None]; acc = acc * (1 - k) + img * k
        # the big folds, for the mesh: sampled where the mesh's corners are
        d = ((Qs - Qb) * Nb).sum(1); loops = L.reshape(-1); tr = cKDTree(U[loops]); dd, j = tr.query(UVg); val = d[T.reshape(-1)[j]]; near = dd < .006; kk = np.ones(nv) if part == 'legs' else sm(.955, .995, G['P'][:nv, 1])
        dv = np.where(near, dv * (1 - kk) + val * kk, dv); print(part, 'edge', round(h * 1000, 1), 'mm; big folds', d.min().round(4), d.max().round(4), 'tilt', abs(img[..., :2]).max().round(2), abs(img[..., :2])[cv > 0].mean().round(3))
    rep = G['rep']; dv = dv[rep]; disp.append(np.clip(np.round(dv / .00015), -127, 127).astype(np.int8))
    save(name, np.stack([acc[..., 0] * .5 + .5, acc[..., 1] * .5 + .5, acc[..., 2]], -1), 88)
open(ART + '/folds.bin', 'wb').write(np.concatenate(disp).tobytes())
# ---------------------------------------------------------------- blood and mud
rs = np.random.RandomState(8); nn_ = fbm(p * 16, 4, 51); drip = vn(np.stack([p[:, 0] * 95, p[:, 1] * 5, p[:, 2] * 95], 1), 53)
def drops(k, m, r0, r1):
    c = p[rs.rand(len(p)) < k * m * lu * lv / S / S * 1e4]; r = r0 + (r1 - r0) * rs.rand(len(c)) ** 3; v = rs.rand(len(c)); dd, i = cKDTree(c).query(p, k=3, distance_upper_bound=r1 * 1.6); o = np.zeros(len(p))
    for j in range(3): ok = np.isfinite(dd[:, j]); o[ok] = np.maximum(o[ok], sm(1.25, .8, dd[ok, j] / r[i[ok, j]]) * (.35 + .6 * v[i[ok, j]]))
    return o
frt = sm(-.02, .04, z)
bib = np.exp(-((x + (fbm(p * 9, 2, 57) - .5) * .08) / .085) ** 2) * sm(.98, 1.46, y) * frt * (1 - .75 * sm(1.52, 1.6, y) * sm(.02, .05, abs(y - 1.598) + ax * .5)); A_ = bib * .85 + (nn_ - .5) * .9 + (drip - .45) * .55 * bib ** .5; A_ = np.maximum(np.clip(A_, 0, 1) * sm(.02, .2, bib), drops(.05, bib + .06, .0015, .007))
spots = [((.12, 1.30, .1), .10), ((-.09, 1.12, .1), .12), ((.2, 1.05, .02), .10), ((-.2, 1.2, 0), .09), ((.1, .72, .07), .13), ((-.1, .5, .05), .11), ((-.05, 1.28, -.12), .13)]
B_ = np.zeros(len(p))
for c, r in spots: dd = np.linalg.norm(p - np.array(c), axis=1) / r; B_ = np.maximum(B_, np.clip(1.15 - dd, 0, 1) + (nn_ - .5) * .8 * (dd < 1.4) + (drip - .5) * .4 * (dd < 1.2))
B_ = np.maximum(np.clip(B_, 0, 1), drops(.09, .5 + .5 * frt, .0012, .006))
low = sm(.55, .08, y); knee = g(y, .49, .06) * sm(0, .06, z); seat = g(y, .92, .07) * sm(-.02, -.09, z); elbow = g(y, 1.15, .045) * upper * sm(.0, -.05, z)
M_ = np.clip(low * .75 + knee * .7 + seat * .45 + elbow * .5 + .16 + (fbm(p * 22, 5, 61) - .5) * 1.1 + (vn(p * 230, 66) - .5) * .25, 0, 1)
out('dirtM', np.stack([A_, B_, M_], 1), 78, 8)
