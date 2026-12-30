"""Turns a generated, textured character (A-pose GLB) into a game body.

  <blender python> convert.py <name> <model.glb> <out dir> [--rig other.glb] [--tris 9000]

The game draws every body from baked clips over an 18-bone skeleton whose rest pose hangs the arms straight down and the
legs straight under the hips (characters/data/body.json). So: read the mesh and its auto-rig weights (or borrow them from
a rigged model in the same pose), swing the limbs into that rest pose, fit the segments to the game's joints, give each
vertex the two game bones that move it best, and write LODs plus the textures.
"""
import bpy, sys, os, json, math
import numpy as np
A = [a for a in sys.argv[1:] if not a.startswith('--')]
def opt(k, d=None):
    return sys.argv[sys.argv.index('--' + k) + 1] if '--' + k in sys.argv else d
name, src, out = A[0], A[1], A[2]
os.makedirs(out, exist_ok=True)

MIX = {'Hips':0,'Spine':1,'Spine1':1,'Spine2':2,'Neck':3,'Head':3,'HeadTop_End':3,'headfront':3,
       'LeftShoulder':2,'LeftArm':5,'LeftForeArm':6,'LeftHand':7,'LeftHandMiddle4':7,'RightShoulder':2,'RightArm':8,'RightForeArm':9,'RightHand':10,'RightHandMiddle4':10,
       'LeftUpLeg':11,'LeftLeg':12,'LeftFoot':13,'LeftToeBase':13,'LeftToe_End':13,'RightUpLeg':14,'RightLeg':15,'RightFoot':16,'RightToeBase':16,'RightToe_End':16}

def load(path):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=path)
    ob = [o for o in bpy.data.objects if o.type == 'MESH' and not o.name.startswith('Icosphere')][0]
    arm = [o for o in bpy.data.objects if o.type == 'ARMATURE']
    M = np.array(ob.matrix_world)
    me = ob.data
    n = len(me.vertices)
    co = np.empty(n * 3); me.vertices.foreach_get('co', co); co = co.reshape(-1, 3) @ M[:3, :3].T + M[:3, 3]
    W = np.zeros((n, 18)); J = {}
    if arm:
        a = arm[0]
        for b in a.data.bones: J[b.name.split(':')[-1]] = np.array(a.matrix_world @ b.head_local)
        gi = {g.index: MIX.get(g.name.split(':')[-1], 0) for g in ob.vertex_groups}
        for v in me.vertices:
            for g in v.groups: W[v.index, gi[g.group]] += g.weight
        W /= np.maximum(W.sum(1, keepdims=True), 1e-6)
    return ob, co, W, J, bool(arm)

def to_game(p):      # blender (x, -y forward, z up) -> game (x, y up, z forward); left arm is +x in both
    return np.stack([p[..., 0], p[..., 2], -p[..., 1]], -1)

rig = opt('rig')
if rig:
    _, rco, rW, rJ, _ = load(rig); rg = to_game(rco)
ob, co, W, J, rigged = load(src)
me = ob.data
g = to_game(co)
H = float(opt('height', 1.76))
lo, hi = g.min(0), g.max(0)
k = H / (hi[1] - lo[1])
def norm(p, l, kk): q = p.copy(); q[..., 1] -= l[1]; return q * kk
g = norm(g, lo, k)
g[:, 0] -= np.median(g[g[:, 1] > H * 0.9][:, 0])          # the head sits over the middle
if not rigged:
    assert rig, 'no rig in this model: pass --rig'
    rl, rh = rg.min(0), rg.max(0); rk = H / (rh[1] - rl[1]); rg = norm(rg, rl, rk)
    # nearest vertex of the rigged model, arms matched by how far along their span they are
    sx = (np.abs(g[:, 0]).max()) / np.abs(rg[:, 0]).max()
    ga = g / np.array([sx, 1, 1])
    for i in range(0, len(g), 512):
        d = ((ga[i:i + 512, None] - rg[None]) ** 2).sum(-1); j = np.argpartition(d, 4, 1)[:, :4]
        w = 1 / (np.take_along_axis(d, j, 1) + 1e-5); W[i:i + 512] = (rW[j] * w[..., None]).sum(1) / w.sum(1)[:, None]
    J = {n: to_game(p) for n, p in rJ.items()}
    for n in J: J[n] = norm(J[n], rl, rk) * np.array([sx, 1, 1])
else:
    J = {n: norm(to_game(p), lo, k) for n, p in J.items()}
np.savez(os.path.join(out, name + '_a.npz'), g=g, W=W)

# faces and uvs
me.calc_loop_triangles()
T = np.empty(len(me.loop_triangles) * 3, int); me.loop_triangles.foreach_get('loops', T)
lv = np.empty(len(me.loops), int); me.loops.foreach_get('vertex_index', lv)
uv = np.empty(len(me.loops) * 2); me.uv_layers[0].data.foreach_get('uv', uv); uv = uv.reshape(-1, 2)
ln = np.empty(len(me.loops) * 3); me.corner_normals.foreach_get('vector', ln); ln = ln.reshape(-1, 3)
Rw = np.array(ob.matrix_world)[:3, :3]; ln = to_game(ln @ Rw.T); ln /= np.linalg.norm(ln, axis=1, keepdims=True)

# ---- swing the limbs to the rest pose
def rot_between(a, b):
    a = a / np.linalg.norm(a); b = b / np.linalg.norm(b); v = np.cross(a, b); c = a @ b
    K = np.array([[0, -v[2], v[1]], [v[2], 0, -v[0]], [-v[1], v[0], 0]]); return np.eye(3) + K + K @ K / (1 + c)
# where this person's shoulder and hip joints really are; the game carries the difference to its own skeleton (`fit`)
FREE = opt('free', '')
SHX = float(opt('shoulder', 0.165)); HPX = float(opt('hip', 0.095))
limb = {}                                      # bone -> (R, t): x' = R x + t
for i in range(18): limb[i] = (np.eye(3), np.zeros(3))
DOWN = np.array([0, -1.0, 0])
def centre(y0, y1, sel):                        # mean position of the selected vertices in a height band
    m = sel & (g[:, 1] > y0) & (g[:, 1] < y1); return g[m].mean(0)
info = {}
_ed = np.empty(len(me.edges) * 2, int); me.edges.foreach_get('vertices', _ed); _ed = _ed.reshape(-1, 2)
_, _inv = np.unique(np.round(co, 5), axis=0, return_inverse=True); _inv = _inv.ravel()
_nb = [[] for _ in range(_inv.max() + 1)]
for _a, _b in _ed:
    _d = float(np.linalg.norm(g[_a] - g[_b])); _nb[_inv[_a]].append((_inv[_b], _d)); _nb[_inv[_b]].append((_inv[_a], _d))
def geodesic(seeds):
    import heapq
    D = np.full(len(_nb), 9.0); h = []
    for i in set(_inv[seeds].tolist()): D[i] = 0; h.append((0.0, i))
    heapq.heapify(h)
    while h:
        d0, i = heapq.heappop(h)
        if d0 > D[i]: continue
        for j, w in _nb[i]:
            if d0 + w < D[j]: D[j] = d0 + w; heapq.heappush(h, (d0 + w, j))
    return D[_inv]
for side, (ua, fa, hn, s) in {'Left': (5, 6, 7, 1.0), 'Right': (8, 9, 10, -1.0)}.items():
    armw = W[:, [ua, fa, hn]].sum(1) > 0.6
    pts = g[armw]
    # the arm's own axis from its flesh, not from the auto-rig's guess: principal direction of upper and lower halves
    tip = pts[np.argsort(pts[:, 0] * s)[-30:]].mean(0)
    wr = J[side + 'Hand']; el = J[side + 'ForeArm']
    d = wr - el; d /= np.linalg.norm(d)
    def ring(p, d, r=0.03):
        q = pts - p; m = np.abs(q @ d) < r; return pts[m].mean(0) if m.sum() > 6 else p
    el = ring(el, d); wr = ring(wr, d)
    # the shoulder joint sits a little under the top of the shoulder; the elbow partway along the arm as a person's is
    near = g[(np.abs(g[:, 0] * s - SHX - 0.008) < 0.03) & (g[:, 1] > 1.2)]
    # borrowed weights bleed on to the clothes beside an arm and would drag them out like a web when it lifts. The arm's
    # own skin is reached from the elbow straight along it; the shirt beside it only by way of the shoulder and back down
    ax0 = np.array([s * SHX, near[:, 1].max() - 0.05, 0.0]); v = ax0 - el; L = np.linalg.norm(v); v = v / L
    full = W[:, [ua, fa, hn]].sum(1); q = g - el; along = q @ v; off = np.linalg.norm(q - np.outer(along, v), axis=1)
    r0 = np.median(off[(np.abs(along) < 0.03) & (full > 0.9)])
    geo = geodesic(np.nonzero((np.abs(along) < 0.03) & (off < r0 * 1.5))[0])
    out_ = (along > 0.04) & (geo > 1.25 * np.hypot(np.maximum(along, 0), np.maximum(0, off - r0)) + 0.05) & (full > 0)
    def seg(p0, p1): e_ = p1 - p0; t_ = np.clip((g - p0) @ e_ / (e_ @ e_), 0, 1); return np.linalg.norm(g - p0 - t_[:, None] * e_, axis=1)
    thick = np.minimum(seg(ax0, el), np.minimum(seg(el, wr), seg(wr, tip + (tip - wr) * 0.3) - 0.04))
    out_ |= (thick > max(r0 * 1.6, 0.05)) & (full > 0) & (W[:, hn] < 0.25)
    if side == FREE: out_[:] = False           # an arm grown out of all shape keeps everything that hangs on it
    # and those are let go gradually toward the shoulder, where cloth and arm really are one
    keep = np.clip((along - L * 0.72) / (L * 0.4), 0, 1)
    moved = np.where(out_, full * (1 - keep), 0)
    for bb in (ua, fa, hn): W[:, bb] = np.where(out_, W[:, bb] * keep, W[:, bb])
    hi_ = np.clip((g[:, 1] - 1.12) / 0.12, 0, 1); W[:, 2] += moved * hi_; W[:, 1] += moved * (1 - hi_)
    W /= np.maximum(W.sum(1, keepdims=True), 1e-9)
    sh = np.array([s * SHX, near[:, 1].max() - 0.05, near[near[:, 1] > near[:, 1].max() - 0.12][:, 2].mean()])
    L1, L2 = np.linalg.norm(el - sh), np.linalg.norm(wr - el); f = 0.532 * (L1 + L2)
    el = sh + (el - sh) * f / L1 if f < L1 else el + (wr - el) * (f - L1) / L2
    d1 = el - sh; d2 = wr - el; d3 = tip - wr
    R1, R2 = rot_between(d1, DOWN), rot_between(d2, DOWN)
    R3 = rot_between(d3 / np.linalg.norm(d3) * 0.5 + d2 / np.linalg.norm(d2) * 0.5, DOWN)
    S = np.array([s * 0.168, 1.45, 0.0]); E = np.array([s * 0.168, 1.16, 0.0]); Wp = np.array([s * 0.168, 0.905, 0.0])
    k1 = 0.29 / np.linalg.norm(d1); k2 = 0.255 / np.linalg.norm(d2)
    info[side] = [round(float(x), 3) for x in (k1, k2, np.linalg.norm(d3))]
    A1 = np.diag([1, k1, 1]) @ R1; A2 = np.diag([1, k2, 1]) @ R2; A3 = R3 * min(1.08, 0.2 / np.linalg.norm(d3))
    # the hand hangs with its palm to the thigh: thumb forward
    limb[ua] = (A1, S - A1 @ sh); limb[fa] = (A2, E - A2 @ el); limb[hn] = (A3, Wp - A3 @ wr)
for side, (ul, ll, ft, s) in {'Left': (11, 12, 13, 1.0), 'Right': (14, 15, 16, -1.0)}.items():
    legw = W[:, [ul, ll, ft]].sum(1) > 0.6
    hip = np.array([s * 0.088, 0.93, 0.0]); kn = centre(0.46, 0.54, legw); an = centre(0.10, 0.16, legw)
    hp = np.array([s * HPX, 0.93, kn[2] * 0.3])
    d1 = kn - hp; d2 = an - kn
    R1, R2 = rot_between(d1, DOWN), rot_between(d2, DOWN)
    K = np.array([s * 0.088, 0.5, 0.0]); An = np.array([s * 0.088, 0.085, 0.0])
    k1 = 0.43 / np.linalg.norm(d1); an2 = an.copy(); L2 = np.linalg.norm(d2); k2 = (0.5 - an[1]) / L2
    A1 = np.diag([1, k1, 1]) @ R1; A2 = np.diag([1, k2, 1]) @ R2
    # the foot: turned to point straight ahead, sole flat on the ground
    foot = g[W[:, ft] > 0.6]; toe = foot[foot[:, 2] > np.quantile(foot[:, 2], .9)].mean(0); heel = foot[foot[:, 2] < np.quantile(foot[:, 2], .1)].mean(0)
    yaw = math.atan2(toe[0] - heel[0], toe[2] - heel[2]); c_, s_ = math.cos(-yaw), math.sin(-yaw)
    A3 = np.array([[c_, 0, s_], [0, 1, 0], [-s_, 0, c_]])
    top = np.array([s * 0.088, an[1], 0.0])
    limb[ul] = (A1, hip - A1 @ hp); limb[ll] = (A2, K - A2 @ kn); limb[ft] = (A3, top - A3 @ an)
    info[side + 'leg'] = [round(float(x), 3) for x in (k1, k2, yaw)]
# blend the affine maps per vertex, with the auto-rig's weights smoothed a little over the mesh
E_ = set()
ed = np.empty(len(me.edges) * 2, int); me.edges.foreach_get('vertices', ed); ed = ed.reshape(-1, 2)
# weld seams: vertices at the same place move together
key = np.round(co, 5); _, inv = np.unique(key, axis=0, return_inverse=True); inv = inv.ravel(); nu = inv.max() + 1
def weld(X):
    S = np.zeros((nu, X.shape[1])); np.add.at(S, inv, X); c = np.bincount(inv)[:, None]; return S / c
def smooth(X, it):
    X = weld(X); a, b = inv[ed[:, 0]], inv[ed[:, 1]]
    for _ in range(it):
        S = X.copy(); c = np.ones((nu, 1)); np.add.at(S, a, X[b]); np.add.at(S, b, X[a]); np.add.at(c, a, 1.0); np.add.at(c, b, 1.0); X = S / c
    return X[inv]
Ws = smooth(W, 5); Ws /= Ws.sum(1, keepdims=True)
Ms = np.stack([limb[i][0] for i in range(18)]); ts = np.stack([limb[i][1] for i in range(18)])
P = np.einsum('vb,bij,vj->vi', Ws, Ms, g) + Ws @ ts
vn = np.zeros_like(g)
Bm = np.einsum('vb,bij->vij', Ws, Ms)
inv_t = np.linalg.inv(Bm).transpose(0, 2, 1)
N = np.einsum('lij,lj->li', inv_t[lv], ln); N /= np.linalg.norm(N, axis=1, keepdims=True)

# ---- the game's skinning: the best two of 18 bones for each vertex, from the limb it belongs to and its height there
def sm(a, b, x): t = np.clip((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t)
y = P[:, 1]
G = np.zeros((len(P), 18))
torso = Ws[:, [0, 1, 2, 3, 4]].sum(1)
head = sm(1.485, 1.56, y)
chest = sm(1.13, 1.3, y); belly = sm(0.99, 1.1, y)
G[:, 3] = head; G[:, 2] = (1 - head) * chest; G[:, 1] = (1 - head) * (1 - chest) * belly; G[:, 0] = (1 - head) * (1 - chest) * (1 - belly)
G *= torso[:, None]
for ua, fa, hn in ((5, 6, 7), (8, 9, 10)):
    w = Ws[:, [ua, fa, hn]].sum(1); e = sm(1.215, 1.105, y); h = sm(0.94, 0.875, y)
    G[:, ua] = w * (1 - e); G[:, fa] = w * e * (1 - h); G[:, hn] = w * e * h
for ul, ll, ft in ((11, 12, 13), (14, 15, 16)):
    w = Ws[:, [ul, ll, ft]].sum(1); e = sm(0.58, 0.42, y); h = sm(0.15, 0.075, y)
    G[:, ul] = w * (1 - e); G[:, ll] = w * e * (1 - h); G[:, ft] = w * e * h
# a little life for the jaw: the chin and lower lip follow it part of the way
chin = sm(float(opt('mouth', 1.6)) + 0.004, float(opt('mouth', 1.6)) - 0.02, y) * sm(0.0, 0.05, P[:, 2]) * sm(1.5, 1.53, y) * sm(0.075, 0.045, np.abs(P[:, 0]))
G[:, 4] = G[:, 3] * chin * 0.55; G[:, 3] -= G[:, 4]
G = smooth(G, 1)
o = np.argsort(-G, 1); a = o[:, 0]; b = o[:, 1]
wa = np.take_along_axis(G, o[:, :1], 1)[:, 0]; wb = np.take_along_axis(G, o[:, 1:2], 1)[:, 0]
wB = wb / np.maximum(wa + wb, 1e-9)

np.savez(os.path.join(out, name + '_rest.npz'), P=P, T=T, lv=lv, uv=uv, N=N, a=a, b=b, w=wB, G=G, fit=np.array([SHX - 0.168, HPX - 0.088]))
print('CONVERT', name, 'verts', len(P), 'tris', len(T) // 3, 'fit', info, 'bbox', P.min(0).round(3), P.max(0).round(3))

# ---- textures
os.makedirs(os.path.join(out, 'tex'), exist_ok=True)
mat = me.materials[0]
for nd in mat.node_tree.nodes:
    if nd.type != 'TEX_IMAGE': continue
    im = nd.image
    tgt = [l.to_socket.name + '|' + l.to_node.type for l in mat.node_tree.links if l.from_node == nd]
    kind = 'albedo' if any('Base Color' in t for t in tgt) else ('normal' if any('NORMAL_MAP' in t for t in tgt) else 'orm')
    im.filepath_raw = os.path.join(out, 'tex', name + '_' + kind + '.png'); im.file_format = 'PNG'; im.save()
    print('  tex', kind, tuple(im.size), tgt)
