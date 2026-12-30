"""hand.npz + sleeve_x.npz + fabric photos -> godot/assets/arms/{arm.bin, arm.json, *.webp}
    python export_arms.py <workdir> <polyhaven dir> <godot/assets/arms>
One right arm, metres, wrist at 0: fingers -y, palm +x, thumb +z. The left one is its mirror image, made in the game.
Bones: 0 forearm at the wrist, 1 hand, 2..13 fingers, 14..16 thumb, 17 mid forearm, 18 forearm at the elbow, 19 upper arm."""
import sys, os, glob, json, math, numpy as np
from PIL import Image
d, ph, out = sys.argv[1:4]; os.makedirs(out, exist_ok=True); ELB = .262
h = np.load(d + '/hand.npz', allow_pickle=True); P, F, UV, W, B = h['P'], h['F'], h['UV'], h['W'], h['B']
def smooth(x): x = np.clip(x, 0, 1); return x * x * (3 - 2 * x)
def normals(P, F):
    n = np.zeros_like(P); a, b, c = P[F[:, 0]], P[F[:, 1]], P[F[:, 2]]; fn = np.cross(b - a, c - a)
    for k in range(3): np.add.at(n, F[:, k], fn)
    return n / np.maximum(np.linalg.norm(n, axis=1, keepdims=True), 1e-12)
def chain(y):                          # how the forearm's turn is shared out along it, and the bend at the elbow
    y = np.asarray(y, float); m = np.zeros((len(y), 20)); t = np.clip(y / ELB, 0, 1); e = smooth((y - ELB + .045) / .09)
    m[:, 0] = np.clip(1 - 2 * t, 0, 1); m[:, 17] = 1 - np.abs(2 * t - 1); m[:, 18] = np.clip(2 * t - 1, 0, 1); m[:, :19] *= (1 - e)[:, None]; m[:, 19] = e; return m
def top4(m): b = np.argsort(-m, 1)[:, :4]; w = np.take_along_axis(m, b, 1); return b, w / w.sum(1, keepdims=True)
# ---- the bare arm: past the scan's elbow it is carried on to the shoulder from the open edge
M = np.zeros((len(P), 20)); np.put_along_axis(M, B, W, 1); hw = M[:, 0].copy(); M[:, 0] = 0; M += chain(P[:, 1]) * hw[:, None]
keep = ~(P[F][:, :, 1] > P[:, 1].max() - .016).any(1); F = F[keep]; UV = UV[keep]; top = P[F].reshape(-1, 3)[:, 1].max(); e = {}      # without the scan's lid
for t in F:
    for a, b in ((t[0], t[1]), (t[1], t[2]), (t[2], t[0])): e[(a, b)] = e.get((a, b), 0) + 1
rim = [k for k in e if (k[1], k[0]) not in e]; nxt = dict(rim); print('open edges', len(rim))
loops = []; left = set(nxt)
while left:
    s = left.pop(); L = [s]; c = nxt.get(s)
    while c is not None and c in left: left.discard(c); L.append(c); c = nxt.get(c)
    loops.append(L)
loop = max(loops, key=len); print('loops', [len(l) for l in loops], 'rim y', P[loop, 1].min().round(3), P[loop, 1].max().round(3))
cuv = {}
for t, u in zip(F, UV):
    for k in range(3): cuv.setdefault(int(t[k]), u[k])
c0 = P[loop].mean(0); prev = list(loop); P2 = list(P); M2 = list(M); F2 = [list(t) for t in F]; UV2 = [u for u in UV]
for r in range(1, 9):
    y = top + .004 + r * .03; k = min(1, r / 7); cur = []
    for i in loop:
        q = P[i] - c0; a = math.atan2(q[2], q[0]); R = math.hypot(q[0], q[2]); rr = R * (1 - k) + .046 * k; cc = c0 * (1 - k)
        P2.append(np.array([cc[0] + rr * math.cos(a), y, cc[2] + rr * math.sin(a)])); M2.append(chain([y])[0]); cur.append(len(P2) - 1); cuv[cur[-1]] = cuv[i]
    n = len(loop)
    for j in range(n):
        a, b, c, e_ = prev[j], prev[(j + 1) % n], cur[j], cur[(j + 1) % n]
        for t in ((b, a, c), (b, c, e_)): F2.append(list(t)); UV2.append(np.array([cuv[v] for v in t]))
    prev = cur
P2 = np.array(P2); M2 = np.array(M2); F2 = np.array(F2); UV2 = np.array(UV2)
def pack(P, N, F, UV, M, flip=False):   # split by texture corner, add tangents and the rest-pose map (angle, height)
    key = {}; vi = []; vu = []; idx = np.zeros_like(F)
    for t in range(len(F)):
        for k in range(3):
            c = (int(F[t, k]), round(float(UV[t, k, 0]), 5), round(float(UV[t, k, 1]), 5)); j = key.get(c)
            if j is None: j = key[c] = len(vi); vi.append(c[0]); vu.append(UV[t, k])
            idx[t, k] = j
    vi = np.array(vi); vu = np.array(vu); p = P[vi]; n = N[vi]; T = np.zeros_like(p); BT = np.zeros_like(p)
    e1 = p[idx[:, 1]] - p[idx[:, 0]]; e2 = p[idx[:, 2]] - p[idx[:, 0]]; d1 = vu[idx[:, 1]] - vu[idx[:, 0]]; d2 = vu[idx[:, 2]] - vu[idx[:, 0]]; de = d1[:, 0] * d2[:, 1] - d2[:, 0] * d1[:, 1]; de = np.where(np.abs(de) < 1e-14, 1e-14, de)[:, None]
    t = (e1 * d2[:, 1:2] - e2 * d1[:, 1:2]) / de; b = (e2 * d1[:, 0:1] - e1 * d2[:, 0:1]) / de; ar = np.linalg.norm(np.cross(e1, e2), axis=1)[:, None]
    for k in range(3): np.add.at(T, idx[:, k], t * ar); np.add.at(BT, idx[:, k], b * ar)
    T -= n * (T * n).sum(1, keepdims=True); L = np.linalg.norm(T, axis=1, keepdims=True); T = np.where(L > 1e-9, T / np.maximum(L, 1e-9), np.cross(n, [0, 1, 0])); s = np.sign((np.cross(n, T) * BT).sum(1)); s[s == 0] = 1
    bb, ww = top4(M[vi]); rest = np.stack([np.arctan2(p[:, 2], p[:, 0]) / (2 * math.pi), p[:, 1]], 1)
    return dict(p=p, n=n, t=np.concatenate([T, s[:, None]], 1), uv=vu, uv2=rest, b=bb, w=ww, i=idx)
N2 = normals(P2, F2); vol = np.einsum('ij,ij->i', P[F[:, 0]], np.cross(P[F[:, 1]], P[F[:, 2]])).sum(); print('winding', 'out' if vol > 0 else 'in')
UV2 = UV2.copy(); UV2[..., 1] = 1 - UV2[..., 1]      # Blender counts up, the engine down
hand = pack(P2, N2, F2, UV2, M2)
under = (P2[F2][:, :, 1] < .05).any(1); order = np.argsort(~under, kind='stable'); hand['i'] = hand['i'][order]; cut = int(under.sum())      # first the part a sleeve leaves bare
# ---- the sleeve, with a hem turned in at the cuff
z = np.load(d + '/sleeve_x.npz'); Q, FQ, UQ = z['P'], z['F'], z['UV']; NQ = normals(Q, np.concatenate([FQ[:, [0, 1, 2]], FQ[:, [0, 2, 3]]])); e = set()
for q in FQ:
    for k in range(4): e.add((q[k], q[(k + 1) % 4]))
rim = dict((a, b) for a, b in e if (b, a) not in e); low = [a for a in rim if Q[a, 1] < .1]; s = low[0]; L = [s]; c = rim[s]
while c != s: L.append(c); c = rim[c]
qv = {}
for q, u in zip(FQ, UQ):
    for k in range(4): qv.setdefault(int(q[k]), u[k])
QQ = list(Q); FF = [list(q) for q in FQ]; UU = [u for u in UQ]; c = Q[L].mean(0); prev = L
for inn, up in ((.0013, -.0009), (.0022, .0004), (.0024, .022)):
    cur = []
    for i in L:
        o_ = Q[i] - c; o_[1] = 0; o_ /= np.linalg.norm(o_); QQ.append(Q[i] - o_ * inn + [0, up, 0]); cur.append(len(QQ) - 1); qv[cur[-1]] = qv[i] - [0, up]
    for j in range(len(L)): a, b, c_, d_ = prev[j], prev[(j + 1) % len(L)], cur[(j + 1) % len(L)], cur[j]; FF.append([b, a, d_, c_]); UU.append(np.array([qv[b], qv[a], qv[d_], qv[c_]]))
    prev = cur
Q = np.array(QQ); FF = np.array(FF); UU = np.array(UU); T = np.concatenate([FF[:, [0, 1, 2]], FF[:, [0, 2, 3]]]); U = np.concatenate([UU[:, [0, 1, 2]], UU[:, [0, 2, 3]]])
NQ = normals(Q, T); mid = Q.copy(); mid[:, 1] = 0; outw = (NQ * (Q - [Q[:, 0].mean(), 0, Q[:, 2].mean()]) * [1, 0, 1]).sum(1).mean(); print('sleeve winding', 'out' if outw > 0 else 'in', 'cuff y', Q[:, 1].min().round(4))
if outw < 0: T = T[:, ::-1]; U = U[:, ::-1]; NQ = -NQ
sleeve = pack(Q, NQ, T, U, chain(Q[:, 1])); mini = float(qv[L[0]][1]); sleeve['uv2'][:, 1] = sleeve['uv'][:, 1] - mini      # height along the cloth from the cuff
def cavity(p, r=.02):                  # how far a spot lies in a fold: its height against the cloth round it
    ax = np.stack([np.interp(p[:, 1], cy, cx_) for cx_ in (gx, gz)], 1); rad = np.hypot(p[:, 0] - ax[:, 0], p[:, 2] - ax[:, 1]); out_ = np.zeros(len(p))
    for k in range(0, len(p), 1500): D = ((p[k:k + 1500, None] - p[None]) ** 2).sum(2); w = np.exp(-D / (r * r * .5)); out_[k:k + 1500] = rad[k:k + 1500] - (w * rad).sum(1) / w.sum(1)
    return np.clip(.62 + out_ / .009, 0, 1)
cy = np.linspace(0, .5, 26); near = [np.abs(sleeve['p'][:, 1] - v).argsort()[:200] for v in cy]; gx = [sleeve['p'][n, 0].mean() for n in near]; gz = [sleeve['p'][n, 2].mean() for n in near]
hand['c'] = np.ones(len(hand['p'])); sleeve['c'] = cavity(sleeve['p'])
if vol < 0: hand['i'] = hand['i'][:, ::-1]
blob = b''; meta = {'hand_cut': cut, 'joints': {k: h['J_' + k].round(6).tolist() for k in ('index', 'middle', 'ring', 'little', 'thumb')}}
for nm, m in (('hand', hand), ('sleeve', sleeve)):
    meta[nm] = {'verts': len(m['p']), 'tris': len(m['i']), 'at': len(blob)}
    for k, ty in (('p', 'f4'), ('n', 'f4'), ('t', 'f4'), ('uv', 'f4'), ('uv2', 'f4'), ('w', 'f4'), ('c', 'f4'), ('b', 'i4'), ('i', 'i4')): blob += np.ascontiguousarray(m[k]).astype('<' + ty).tobytes()
open(out + '/arm.bin', 'wb').write(blob); json.dump(meta, open(out + '/arm.json', 'w')); print(meta['hand'], meta['sleeve'], len(blob))
# ---- pictures
def sv(im, n, s, q=88): im.convert('RGB').resize((s, s), Image.LANCZOS).save('%s/%s.webp' % (out, n), quality=q, method=6)
g = lambda n: Image.open(glob.glob(d + '/hand_%s_*.png' % n)[0]); print('hand pictures', g('albedo').size, g('normal').size)
sv(g('albedo'), 'hand_a', 2048 if g('albedo').size[0] >= 2048 else 1024, 90); sv(g('normal'), 'hand_n', 2048 if g('normal').size[0] >= 2048 else 1024, 92); sv(g('orm'), 'hand_r', 1024)
def tile(a, m):                        # fade the far edges into the near ones
    n = a.shape[0] - m; k = (np.arange(m) / m)[:, None, None]; b = a[:n].copy(); b[:m] = a[:m] * k + a[n:] * (1 - k); a = b; b = a[:, :n].copy(); k = k.transpose(1, 0, 2); b[:, :m] = a[:, :m] * k + a[:, n:] * (1 - k); return b
for a, nm, crop in (('polar_fleece', 'fleece', None), ('jogging_melange', 'melange', None), ('fabric_leather_02', 'leather', (430, 100, 1010, 680)), ('gingham_check', 'plaid', None), ('terlenka', 'weave', None)):
    I = Image.open(glob.glob('%s/%s_1k/Diffuse.*' % (ph, a))[0]).convert('L'); K = Image.open(glob.glob('%s/%s_1k/nor_gl.*' % (ph, a))[0]).convert('RGB'); A = np.asarray(I, float)[..., None]; K = np.asarray(K, float)
    if crop: x0, y0, x1, y1 = crop; A = tile(A[y0:y1, x0:x1], 90); K = tile(K[y0:y1, x0:x1], 90)
    if nm == 'plaid': A = np.clip((A - 35) / 190, 0, 1) ** .8 * 150 + 22
    else: A = np.clip((A / A.mean() - 1) * (1.6 if nm != 'leather' else 1.25) + 1, .1, 1.95) * 128
    sv(Image.fromarray(np.repeat(np.clip(A, 0, 255), 3, 2).astype('u1')), nm + '_a', 512); sv(Image.fromarray(K.astype('u1')), nm + '_n', 512, 90)
