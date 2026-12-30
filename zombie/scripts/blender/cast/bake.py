"""bake.py <name> <cast dir> <godot out dir> : converted body -> LOD meshes, region masks, packed textures.

  <name>.bin    three LODs, each: position, normal, tangent, uv, (bone A, bone B, weight, 0), indices
  <name>_a.webp colour + roughness (alpha);  <name>_n.webp normal map xy + cavity;  <name>_m.webp skin / top / trousers / hair
  and an entry in cast.json: sizes, eyes, mouth, joint offsets, mean colours of each region (tinting is relative to them)
"""
import bpy, sys, os, json
import numpy as np
from PIL import Image, ImageFilter
name, d, out = sys.argv[1:4]
os.makedirs(out, exist_ok=True)
CFG = json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'cast_config.json')))[name]
z = np.load(os.path.join(d, name + '_rest.npz')); P, T, lv, uv, N, G, fit = (z[k] for k in ('P', 'T', 'lv', 'uv', 'N', 'G', 'fit'))
F = lv[T].reshape(-1, 3); FU = uv[T].reshape(-1, 3, 2); FN = N[T].reshape(-1, 3, 3)

# ------------------------------------------------ meshes
def tangents(p, n, u, idx):
    a, b, c = p[idx[:, 0]], p[idx[:, 1]], p[idx[:, 2]]; ua, ub, uc = u[idx[:, 0]], u[idx[:, 1]], u[idx[:, 2]]
    e1, e2 = b - a, c - a; d1, d2 = ub - ua, uc - ua; r = d1[:, 0] * d2[:, 1] - d2[:, 0] * d1[:, 1]; r = np.where(np.abs(r) < 1e-12, 1e-12, r)
    t = (e1 * d2[:, 1:] - e2 * d1[:, 1:]) / r[:, None]; bt = (e2 * d1[:, :1] - e1 * d2[:, :1]) / r[:, None]
    area = np.linalg.norm(np.cross(e1, e2), axis=1)[:, None]
    t = t / np.maximum(np.linalg.norm(t, axis=1), 1e-9)[:, None] * area; bt = bt / np.maximum(np.linalg.norm(bt, axis=1), 1e-9)[:, None] * area
    TT = np.zeros_like(p); BB = np.zeros_like(p)
    for k in range(3): np.add.at(TT, idx[:, k], t); np.add.at(BB, idx[:, k], bt)
    TT -= n * (n * TT).sum(1)[:, None]; l = np.linalg.norm(TT, axis=1); bad = l < 1e-9
    TT[bad] = np.cross(n[bad], [0.0, 0.0, 1.0]); TT /= np.maximum(np.linalg.norm(TT, axis=1), 1e-9)[:, None]
    w = np.sign((np.cross(n, TT) * BB).sum(1)); w[w == 0] = 1
    return np.concatenate([TT, w[:, None]], 1)
def two(g):
    o = np.argsort(-g, 1); a, b = o[:, 0], o[:, 1]; wa = np.take_along_axis(g, o[:, :1], 1)[:, 0]; wb = np.take_along_axis(g, o[:, 1:2], 1)[:, 0]
    return a, b, wb / np.maximum(wa + wb, 1e-9)
def pack(p, n, u, g, tri):               # one vertex per distinct (vertex, uv); p, g per vertex, n and u per corner
    key = np.concatenate([tri.reshape(-1, 1).astype(float), np.round(u.reshape(-1, 2), 6)], 1)
    _, first, inv = np.unique(key, axis=0, return_index=True, return_inverse=True); inv = inv.ravel()
    vi = tri.reshape(-1)[first]; nn = np.zeros((len(first), 3)); np.add.at(nn, inv, n.reshape(-1, 3)); nn /= np.maximum(np.linalg.norm(nn, axis=1), 1e-9)[:, None]
    uu = u.reshape(-1, 2)[first]; idx = inv.reshape(-1, 3); pp = p[vi]
    tg = tangents(pp, nn, uu, idx); a, b, w = two(g[vi])
    uv2 = np.stack([uu[:, 0], 1 - uu[:, 1]], 1)
    return pp, nn, tg, uv2, np.stack([a, b, w, np.zeros(len(a))], 1), idx[:, ::-1]      # Godot winds the other way round

_, winv = np.unique(np.round(P, 5), axis=0, return_inverse=True); winv = winv.ravel(); nu = winv.max() + 1
first = np.zeros(nu, int); first[winv] = np.arange(len(P))
bpy.ops.wm.read_factory_settings(use_empty=True)
def lod(tris):
    me = bpy.data.meshes.new('x'); f = winv[F]; ok = (f[:, 0] != f[:, 1]) & (f[:, 1] != f[:, 2]) & (f[:, 0] != f[:, 2])
    me.from_pydata(P[first].tolist(), [], f[ok].tolist()); u = me.uv_layers.new(); u.data.foreach_set('uv', FU[ok].reshape(-1)); me.shade_smooth()
    o = bpy.data.objects.new('x', me); bpy.context.scene.collection.objects.link(o)
    for b in range(18):
        vg = o.vertex_groups.new(name=str(b)); w = G[first][:, b]
        for i in np.nonzero(w > 0.004)[0]: vg.add([int(i)], float(w[i]), 'REPLACE')
    m = o.modifiers.new('d', 'DECIMATE'); m.ratio = tris / ok.sum(); m.use_collapse_triangulate = True
    e = o.evaluated_get(bpy.context.evaluated_depsgraph_get()); q = e.to_mesh(); q.calc_loop_triangles()
    p = np.array([v.co for v in q.vertices]); g = np.zeros((len(p), 18))
    for v in q.vertices:
        for x in v.groups: g[v.index, x.group] = x.weight
    g /= np.maximum(g.sum(1, keepdims=True), 1e-6)
    L = np.array([t.loops for t in q.loop_triangles]); V = np.array([t.vertices for t in q.loop_triangles])
    uu = np.empty(len(q.loops) * 2); q.uv_layers[0].data.foreach_get('uv', uu); uu = uu.reshape(-1, 2)
    nn = np.empty(len(q.loops) * 3); q.corner_normals.foreach_get('vector', nn); nn = nn.reshape(-1, 3)
    return pack(p, nn[L], uu[L], g, V)
lods = [pack(P, FN, FU, G, F), lod(3000), lod(900)]
info = []
with open(os.path.join(out, name + '.bin'), 'wb') as fo:
    for l in lods:
        info.append([len(l[0]), len(l[5]) * 3])
        for a in l[:5]: fo.write(a.astype('<f4').tobytes())
        fo.write(l[5].astype('<i4').tobytes())

# ------------------------------------------------ what each texel is
R = 1024
alb = Image.open(os.path.join(d, 'tex', name + '_albedo.png')).convert('RGB'); small = np.asarray(alb.resize((R, R), Image.BOX)).astype(float) / 255
pos = np.full((R, R, 3), np.nan); bone = np.full((R, R), -1)
VB = np.stack([G[:, [0, 1, 2]].sum(1), G[:, [3, 4]].sum(1), G[:, 5:11].sum(1), G[:, 11:17].sum(1)], 1).argmax(1)
for f in range(len(F)):
    q = FU[f] * [R, -R] + [0, R]; lo = np.maximum(np.floor(q.min(0)).astype(int) - 1, 0); hi = np.minimum(np.ceil(q.max(0)).astype(int) + 1, R - 1)
    xs, ys = np.meshgrid(np.arange(lo[0], hi[0] + 1) + .5, np.arange(lo[1], hi[1] + 1) + .5)
    A, B, Cc = q; det = (B[1] - Cc[1]) * (A[0] - Cc[0]) + (Cc[0] - B[0]) * (A[1] - Cc[1])
    if abs(det) < 1e-9: continue
    a = ((B[1] - Cc[1]) * (xs - Cc[0]) + (Cc[0] - B[0]) * (ys - Cc[1])) / det; b = ((Cc[1] - A[1]) * (xs - Cc[0]) + (A[0] - Cc[0]) * (ys - Cc[1])) / det; c = 1 - a - b
    m = (a > -.02) & (b > -.02) & (c > -.02)
    if not m.any(): continue
    pp = P[F[f]]; Y, X = ys[m].astype(int), xs[m].astype(int)
    pos[Y, X] = a[m][:, None] * pp[0] + b[m][:, None] * pp[1] + c[m][:, None] * pp[2]
    bone[Y, X] = np.bincount(VB[F[f]], minlength=4).argmax()
used = bone >= 0
lin = np.where(small <= .04045, small / 12.92, ((small + .055) / 1.055) ** 2.4)
M = np.array([[.4124, .3576, .1805], [.2126, .7152, .0722], [.0193, .1192, .9505]]); xyz = lin @ M.T / [.9505, 1, 1.089]
ff = np.where(xyz > .008856, np.cbrt(xyz), 7.787 * xyz + 16 / 116); lab = np.stack([116 * ff[..., 1] - 16, 500 * (ff[..., 0] - ff[..., 1]), 200 * (ff[..., 1] - ff[..., 2])], -1)
x, y, zz = np.abs(pos[..., 0]), pos[..., 1], pos[..., 2]
ey = CFG['eyes'][0][1]; mo = CFG['mouth'][1]
cheek = used & (bone == 1) & (y > mo + .02) & (y < ey - .015) & (x < .05) & (x > .015) & (zz > .05)
sk = np.median(lab[cheek], 0)
dist = np.sqrt(((lab - sk) ** 2 * [.12, 1, 1]).sum(-1)); like = 1 - np.clip((dist - CFG.get('skin_near', 9)) / 7, 0, 1)
cut = CFG['sleeve']; waist = CFG['waist']; boot = CFG['boot']; neck = CFG['neck']
arm, leg, head, trunk = bone == 2, bone == 3, bone == 1, bone == 0
face = head & (y < CFG['hairline'] - (x / .075) ** 2 * CFG.get('hair_side', .05)) & (zz > .0)
skin = np.where(arm & (y < cut), 1.0, 0.0)
skin = np.where((head | trunk) & (y > neck), like, skin); skin = np.where(face & (y > neck + .02), np.maximum(like, .85 if not CFG.get('fringe') else like), skin)
skin = np.where((head | trunk) & (y > neck - .12) & (y <= neck) & (x < CFG['open_x']) & (zz > 0), like, skin)
if CFG.get('bare'): skin = np.where(trunk & (y > waist), np.maximum(skin, like), skin)
ears = head & (np.abs(y - ey + .015) < .035) & (zz < .03) & (zz > -.05); skin = np.where(ears, np.maximum(skin, like), skin)
hair = np.where(head & (y > mo + (.0 if CFG.get('bob') else .02)), 1 - skin, 0.0) if not CFG.get('bald') else np.where(head & (y > mo) & ~face, 1 - like, 0.0)
hair = np.where(y < neck + .025, 0, hair)
for ex in [CFG['mouth']] + CFG['eyes']:             # lips and eyes are nobody's hair colour
    hair = np.where((zz > .03) & (np.hypot((pos[..., 0] - ex[0]) / 1.5, y - ex[1]) < .02), 0, hair)
pants = np.where((leg | (trunk & (y < waist))) & (y > boot), 1.0, 0.0)
hem = CFG.get('hem', waist)
if hem < waist:                    # an untucked shirt hangs over the trousers: tell them apart by colour
    band = (leg | trunk) & (y > hem) & (y < waist); top_ref = np.median(lab[trunk & (y > waist + .05) & (y < 1.35)], 0); leg_ref = np.median(lab[leg & (y > .55) & (y < .8)], 0)
    dt = ((lab - top_ref) ** 2 * [.3, 1, 1]).sum(-1); dl = ((lab - leg_ref) ** 2 * [.3, 1, 1]).sum(-1); pants = np.where(band, (dl < dt) * 1.0, pants)
top = np.where((arm & (y >= cut)) | trunk | (head & (y < neck + .025)) | leg, 1.0, 0.0) * (1 - pants) * (1 - skin) * (y > min(hem, waist) - .01)
if 'inner' in CFG:                  # what shows at the open front is another garment: leave its colour alone
    i = CFG['inner']; top = np.where((x < i['x']) & (zz > 0) & (((lab[..., 0] > i['l']) & (np.hypot(lab[..., 1], lab[..., 2]) < i['c'])) if i['bright'] else (np.hypot(lab[..., 1], lab[..., 2]) < i['c'])), 0, top)
mask = np.nan_to_num(np.stack([skin, top, pants, hair], -1)); mask[~used] = 0
# spread over the seams so that mip levels do not bleed black in
def spread(a, u, it=10):
    a = a.copy(); u = u.copy()
    for _ in range(it):
        s = np.zeros_like(a); c = np.zeros(u.shape)
        for dy, dx in ((0, 1), (0, -1), (1, 0), (-1, 0), (1, 1), (-1, -1), (1, -1), (-1, 1)):
            r = np.roll(a, (dy, dx), (0, 1)); ru = np.roll(u, (dy, dx), (0, 1)); s += r * ru[..., None]; c += ru
        n = ~u & (c > 0); a[n] = s[n] / c[n][:, None]; u |= n
    return a
mask = spread(mask, used)
# channel by channel: shrinking an RGBA image multiplies the colours by alpha, and here alpha is just another mask
ch = [Image.fromarray((np.clip(mask[..., i], 0, 1) * 255).astype(np.uint8), 'L').filter(ImageFilter.GaussianBlur(1.2)).resize((512, 512), Image.BOX) for i in range(4)]
mi = Image.merge('RGBA', ch); mi.save(os.path.join(out, name + '_m.png'))
mean = {}
for i, k in enumerate(('skin', 'top', 'pants', 'hair')):
    w = mask[..., i] * used; mean[k] = [round(float(v), 4) for v in (lin * w[..., None]).sum((0, 1)) / max(w.sum(), 1)]

# ------------------------------------------------ packed textures
orm = np.asarray(Image.open(os.path.join(d, 'tex', name + '_orm.png')).convert('RGB').resize(alb.size)); nm = np.asarray(Image.open(os.path.join(d, 'tex', name + '_normal.png')).convert('RGB').resize(alb.size))
a = np.dstack([np.asarray(alb), orm[..., 1]]); Image.fromarray(a, 'RGBA').save(os.path.join(out, name + '_a.webp'), quality=93, method=5, exact=True)
Image.fromarray(np.dstack([nm[..., :2], orm[..., 0]])).save(os.path.join(out, name + '_n.webp'), quality=94, method=5)
J = os.path.join(out, 'cast.%s.json' % name)
json.dump({'lods': info, 'eyes': CFG['eyes'], 'mouth': CFG['mouth'], 'eye_r': CFG.get('eye_r', [.0135, .0065]), 'fit': [round(float(v), 4) for v in fit], 'mean': mean, 'female': CFG.get('female', False), 'dead': CFG.get('dead', False), 'cut': cut, 'boot': boot, 'waist': waist, 'orm_r': [int(orm[..., 0].min()), int(orm[..., 0].max())]}, open(J, 'w'))
# a picture of the mask for checking
v = mask[..., 0:1] * [1, .6, .5] + mask[..., 1:2] * [.2, .5, 1] + mask[..., 2:3] * [.2, .8, .3] + mask[..., 3:4] * [.9, .1, .9]
os.makedirs(os.path.join(d, 'chk', 'tex'), exist_ok=True); Image.fromarray((np.clip(v * (.35 + small.mean(-1, keepdims=True)), 0, 1) * 255).astype(np.uint8)).save(os.path.join(d, 'chk', 'tex', name + '_albedo.png'))
np.savez(os.path.join(d, 'chk', name + '_rest.npz'), **{k: z[k] for k in z.files})
print('BAKE', name, info, 'mean', mean, 'metal', orm[..., 2].mean().round(1), 'rough', orm[..., 1].mean().round(1), 'ao', orm[..., 0].min(), orm[..., 0].max(), os.path.getsize(os.path.join(out, name + '_a.webp')) // 1024, os.path.getsize(os.path.join(out, name + '_n.webp')) // 1024)
