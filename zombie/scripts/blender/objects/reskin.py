"""What the player builds, and the settlement's houses: the first models are honest carpentry (boards, posts, nails, sheets)
but smooth and flat. This takes every one of their parts and makes it the real thing in the same place: boards with worn
edges cut from a sheet of photographed timber, panels as rows of boards, corrugated iron that is corrugated, logs with bark,
steel with rust, and the shade that gathers between them. Nodes, names and origins stay.

    python reskin.py trims            the shared maps
    python reskin.py [pieces|town|name ...] [--preview]"""
from proplib import *
import struct, colorsys

W_, PK, BM, BK = 2.56, 0.16, 0.11, 0.36                                  # the timber sheet: metres across, a plank, a beam, a log
KINDS = {'plank': (0, 1, 2, 3), 'mid': (4, 5, 6), 'dark': (7, 8, 9), 'beam': (0, 1), 'beamdark': (2, 3)}


def endgrain():
    """sawn ends: rings about a heart that is off to one side, with cracks"""
    n = 128; im = np.zeros((n, n * 16, 3), np.float32); rg = np.random.default_rng(3)
    for i in range(16):
        y, x = np.mgrid[0:n, 0:n] / n - 0.5; cx, cy_ = rg.uniform(-0.8, 0.8), rg.uniform(0.2, 1.1) * rg.choice([-1, 1]); a = np.arctan2(y - cy_, x - cx); r = np.hypot(x - cx, y - cy_) * (1 + 0.03 * np.sin(a * 5 + i)); f = rg.uniform(9, 17); w = 0.5 + 0.5 * np.sin((r * f + 0.12 * np.sin(a * 23)) * math.tau); w = w ** 2.2; c = np.array([0.50, 0.40, 0.28]) * (1 - 0.26 * w[..., None]); s = rg.normal(0, 0.05, (n, n)); c *= 1 + s[..., None]
        for _ in range(rg.integers(1, 4)): a0 = rg.uniform(-math.pi, math.pi); k = np.abs(np.angle(np.exp(1j * (a - a0)))) * r; c *= 1 - 0.65 * np.clip(1 - k / 0.012, 0, 1)[..., None] * (rg.random() * 0.6 + 0.4)
        im[:, i * n:(i + 1) * n] = c * rg.uniform(0.62, 1.0) * np.array([1, rg.uniform(0.94, 1.0), rg.uniform(0.85, 0.98)])
    p = os.path.join(WORK, 'endgrain.png'); Image.fromarray((im.clip(0, 1) * 255).astype(np.uint8)).save(p); return p


def mend(x, cut_, lap, n):
    x = x[:, cut_:-cut_]; w = np.linspace(0, 1, lap)[None, :, None]; w = w * w * (3 - 2 * w); y = x[:, :-lap].copy(); y[:, :lap] = x[:, :lap] * w + x[:, -lap:] * (1 - w); return np.dstack([np.asarray(Image.fromarray(y[..., c].astype(np.float32)).resize((n, y.shape[0]), Image.LANCZOS)) for c in range(3)])


def trims():
    """the timber sheet is laid together from photographed boards, one to a strip, each running round by itself"""
    N = 2048; px = N / W_; get = {}
    def maps(asset):
        if asset not in get:
            d = ph(asset, '2k', 'tex'); fs = {f.split('.')[0]: os.path.join(d, f) for f in os.listdir(d)}; im = lambda k: np.asarray(Image.open(fs[k]).convert('RGB').resize((N, N), Image.LANCZOS), np.float32) / 255; A, n, R_ = im('Diffuse'), im('nor_gl') * 2 - 1, im('arm')
            if asset in ('old_planks_02', 'wood_planks_grey', 'japanese_cedar_bark'): A, R_ = np.rot90(A), np.rot90(R_); n = np.rot90(n); n = np.dstack([-n[..., 1], n[..., 0], n[..., 2]])
            l = A.mean(2).mean(1); k = l - np.convolve(np.pad(l, 40, 'wrap'), np.ones(81) / 81, 'same')[40:-40]; g = [i for i in np.argsort(k) if k[i] < -0.02]; cuts = []
            for i in g:
                if all(min(abs(i - c), N - abs(i - c)) > N // 16 for c in cuts): cuts.append(int(i))
            get[asset] = (A, n, R_, sorted(cuts))
        return get[asset]
    wp = 'wood_planks'
    def strip(asset, k, h, sat=1.0, tint='#ffffff', val=1.0, shift=0, flip=False, span=None):
        A, n, R_, cuts = maps(asset)
        if span: y0, y1 = int(span[0] * N), int(span[1] * N)
        else: y0, y1 = cuts[k % (len(cuts) - 1)] + 9, cuts[k % (len(cuts) - 1) + 1] - 9
        if asset == wp:                                          # these are laid end to end: take the joint out and heal the place
            q = A[y0:y1].mean(2).mean(0); q = q - np.convolve(np.pad(q, 60, 'wrap'), np.ones(121) / 121, 'same')[60:-60]; c0 = int(np.argmin(q)); A, n, R_ = (mend(np.roll(x[y0:y1], -c0, 1), 24, 260, N) for x in (A, n, R_)); y0, y1 = 0, y1 - y0
        H = round(h * px); rs = lambda x: np.dstack([np.asarray(Image.fromarray(np.roll(x[y0:y1, :, c], shift, 1)).resize((N, H), Image.LANCZOS)) for c in range(3)]); a, nn, r_ = rs(A), rs(n), rs(R_); l = (a @ np.array([0.3, 0.59, 0.11], np.float32))[..., None]; a = (l + (a - l) * sat) * np.array([int(tint[i:i + 2], 16) / 255 for i in (1, 3, 5)], np.float32) * val; e = np.minimum(np.arange(H), H - 1 - np.arange(H)) / px; w = np.exp(-(e / 0.0022) ** 2)[:, None, None]; a = a * (1 - 0.45 * w); nn[..., 1] += np.where(np.arange(H) < H / 2, 1, -1)[:, None] * 0.35 * w[..., 0]
        if flip: a, nn, r_ = a[:, ::-1], nn[:, ::-1] * np.array([-1, 1, 1]), r_[:, ::-1]
        return a, nn, np.dstack([r_[..., 0], np.clip(r_[..., 1], 0.6, 1.0), np.zeros_like(r_[..., 0])])
    bp, op, wg, rw = 'brown_planks_09', 'old_planks_02', 'wood_planks_grey', 'rough_wood'
    rows = [strip(bp, 1, PK, 0.95, '#f2dcbc'), strip(bp, 3, PK, 1.1, '#ecd0a8', 0.95, 500), strip(wp, 2, PK, 0.52, '#fdf0dc', 1.3), strip(wp, 5, PK, 0.5, '#f4e6d0', 1.12, 900, True), strip(bp, 2, PK, 0.45, '#d8d4cc', 0.9, 300), strip(op, 2, PK, 0.7, '#f4ece0', 1.35), strip(op, 4, PK, 0.8, '#e8dccb', 1.2, 700, True), strip(op, 1, PK, 1.0, '#d2b896', 0.85, 1200), strip(wg, 1, PK, 0.6, '#e6cdb0', 1.15), strip(wp, 4, PK, 0.5, '#b09a80', 0.85, 300, True)]
    rows += [strip(rw, 0, BM, 0.9, '#e6cfab', 1.15, 0, False, (0.10, 0.21)), strip(rw, 0, BM, 0.7, '#dccbb0', 1.05, 600, True, (0.55, 0.66)), strip(rw, 0, BM, 0.9, '#9c8064', 0.95, 200, False, (0.30, 0.41)), strip(op, 3, BM, 0.9, '#b09a80', 0.95, 400), strip('japanese_cedar_bark', 0, BK, 0.9, '#f0e2d4', 1.05, 0, False, (0.1, 0.5))]
    e = np.asarray(Image.open(endgrain()).convert('RGB').resize((round(16 * PK * px), round(PK * px)), Image.LANCZOS), np.float32) / 255; hh = np.zeros(e.shape, np.float32); g = e.mean(2); hh[..., 0] = -np.gradient(g, axis=1) * 2.5; hh[..., 1] = np.gradient(g, axis=0) * 2.5; hh[..., 2] = 1; rows.append((e, hh, np.dstack([np.ones_like(g), np.full_like(g, 0.95), np.zeros_like(g)])))
    A, n, R_ = (np.vstack([r[i] for r in rows]) for i in range(3)); fit = lambda x: np.dstack([np.asarray(Image.fromarray(x[..., c].astype(np.float32)).resize((N, N), Image.LANCZOS)) for c in range(3)]); print('timbers', A.shape, {k: len(v[3]) for k, v in get.items()}, A.mean((0, 1)).round(2), flush=True); A, n, R_ = fit(A), fit(n), fit(R_); n /= np.maximum(np.linalg.norm(n, axis=2, keepdims=True), 1e-6); p = [os.path.join(WORK, f'timbers_{k}.png') for k in 'anr']
    for q, x in zip(p, (A, n * 0.5 + 0.5, R_)): Image.fromarray((np.clip(x, 0, 1) * 255 + 0.5).astype(np.uint8)).save(q)
    ship_maps('timbers', *p)
    # flat steel, galvanised and rusty; painted steel; sacking; earth and stone
    clear(); q = sheet(lambda u, v: (u * 1.7 - 0.1, 0, v * 1.7 - 0.1), 8, 8, look('pt_', color='#ffffff', paint=True, lum=0.33, rough=0.5, peel=dict(scan='rust_coarse_01', size=1.6, k=0.34, scale=9, edge=0.0, tint='#b8a08c'), dirt=dict(color='#3b3429', k=0.5, dist=0.03, haze=0.45), streak=dict(color='#5a3a24', k=0.25), mottle=0.15), (1.7, 1.7)); tile([q], 'paintt', 1.28, 1024)
    for nm, asset, k in (('steelt', 'rusty_metal_sheet', dict(sat=0.62, val=1.0)), ('rustt', 'rusty_metal_05', dict(sat=0.62, val=0.85)), ('cloth', 'hessian_230', dict(sat=0.0, white=0.72)), ('soil', 'farm_soil', dict(sat=0.9, val=0.9)), ('stone', 'rock_wall_10', dict(sat=0.6, val=1.0))):
        d = ph(asset, '1k', 'tex'); fs = {f.split('.')[0]: os.path.join(d, f) for f in os.listdir(d)}; a = np.asarray(Image.open(fs['Diffuse']).convert('RGB').resize((512, 512) if nm == 'cloth' else (1024, 1024), Image.LANCZOS), np.float32) / 255; l = a @ np.array([0.3, 0.59, 0.11], np.float32); a = l[..., None] + (a - l[..., None]) * k['sat']; a = a * k.get('val', 1.0)
        if 'white' in k: a = a / a.mean() * k['white']
        p = os.path.join(WORK, nm + '_a.png'); Image.fromarray((np.clip(a, 0, 1) * 255 + 0.5).astype(np.uint8)).save(p); ship_maps(nm, p, fs['nor_gl'], fs['arm'], res=512 if nm == 'cloth' else None)
    write_credits()


def mats():
    w = lambda maps, size, **k: dict(maps=maps, uv=[1 / (size if not isinstance(size, tuple) else size[0]), 1 / (size if not isinstance(size, tuple) else size[1])], wall=True, **k)
    for n, d in {'pc_timber': w('timbers', W_, grime=0.45), 'pc_steel': w('steelt', 1.6, grime=0.5), 'pc_rust': w('rustt', 1.25, grime=0.35), 'pc_paint': w('paintt', 1.28, grime=0.5, masked=True), 'pc_cloth': w('cloth', 0.27, grime=0.4), 'pc_soil': w('soil', 1.6, grime=0.15), 'pc_stone': w('stone', 1.4, grime=0.4),
                 'pc_concrete': w('concrete', 2.0, grime=0.7), 'pc_brick': w('brick_red', 1.3, grime=0.7), 'pc_siding': w('siding', 2.4, grime=0.7, masked=True), 'pc_glass': dict(maps='car_glass', alpha='blend', two_sided=True, uv=[0.9, 0.9])}.items(): material(n, **d)


# ------------------------------------------------------------------ reading what is there
CT = {5126: np.float32, 5125: np.uint32, 5123: np.uint16, 5121: np.uint8}; CN = {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3, 'VEC4': 4}


def read(path):
    b = subprocess.run(['git', '-C', GODOT, 'show', 'a89e154:./' + os.path.relpath(path, GODOT)], capture_output=True, check=True).stdout; n = struct.unpack('<I', b[12:16])[0]; j = json.loads(b[20:20 + n]); bn = b[20 + n + 8:]
    def acc(i):
        a = j['accessors'][i]; v = j['bufferViews'][a['bufferView']]; c = CN[a['type']]; dt = CT[a['componentType']]; o = v.get('byteOffset', 0) + a.get('byteOffset', 0); st = v.get('byteStride') or c * np.dtype(dt).itemsize
        if st == c * np.dtype(dt).itemsize: return np.frombuffer(bn, dt, a['count'] * c, o).reshape(-1, c)
        return np.stack([np.frombuffer(bn, dt, c, o + k * st) for k in range(a['count'])])
    out = {}
    def mat(nd):
        if 'matrix' in nd: return np.array(nd['matrix'], float).reshape(4, 4).T
        m = np.eye(4); q = nd.get('rotation', [0, 0, 0, 1]); x, y, z, w = q; m[:3, :3] = np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)], [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)], [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]]) * np.array(nd.get('scale', [1, 1, 1])); m[:3, 3] = nd.get('translation', [0, 0, 0]); return m
    order = []
    def walk(i, M, home, base):
        nd = j['nodes'][i]; M = M @ mat(nd)
        if nd.get('name'):
            home = nd['name'] + ('' if nd['name'] not in out else f'#{len(order)}'); base = M.copy(); out[home] = dict(name=nd['name'], at=M[:3, 3].copy(), parts=[]); order.append(home)
        if 'mesh' in nd:
            L_ = np.linalg.inv(base) @ M
            for p in j['meshes'][nd['mesh']]['primitives']:
                pos = acc(p['attributes']['POSITION']).astype(np.float64) @ L_[:3, :3].T + L_[:3, 3]; idx = acc(p['indices']).reshape(-1).astype(np.int64) if 'indices' in p else np.arange(len(pos)); uv = acc(p['attributes']['TEXCOORD_0']).astype(np.float32) if 'TEXCOORD_0' in p['attributes'] else np.zeros((len(pos), 2), np.float32); nor = acc(p['attributes']['NORMAL']).astype(np.float64) @ L_[:3, :3].T
                if np.linalg.det(L_[:3, :3]) < 0: idx = idx.reshape(-1, 3)[:, ::-1].reshape(-1)
                out[home]['parts'].append(dict(mat=j['materials'][p['material']]['name'], pos=pos, nor=nor, uv=uv, idx=idx.reshape(-1, 3)))
        for c in nd.get('children', []): walk(c, M, home, base)
    for i in j['scenes'][0]['nodes']: walk(i, np.eye(4), 'root', np.eye(4))
    return out


def split(p):
    """connected pieces of a part: (welded points, triangles, their source corners)"""
    k = np.round(p['pos'], 4); u, inv = np.unique(k, axis=0, return_inverse=True); inv = inv.reshape(-1); f = inv[p['idx']]; par = np.arange(len(u))
    def root(a):
        while par[a] != a: par[a] = par[par[a]]; a = par[a]
        return a
    for a, b, c in f: ra, rb, rc = root(a), root(b), root(c); par[rb] = ra; par[root(c)] = ra
    lab = np.array([root(a) for a in f[:, 0]]); out = []
    for l in np.unique(lab): t = lab == l; vs, fi = np.unique(f[t], return_inverse=True); out.append((u[vs], fi.reshape(-1, 3), p['idx'][t]))
    return out


def as_box(v, f):
    """centre, three axes and the sizes, if it is a box"""
    if len(v) != 8 or len(f) != 12: return None
    d = v - v[0]; l = np.linalg.norm(d, axis=1); o = [i for i in np.argsort(l) if i]
    for a in range(len(o)):
        for b in range(a + 1, len(o)):
            for c in range(b + 1, len(o)):
                e = d[[o[a], o[b], o[c]]]; q = np.linalg.norm(e, axis=1); n = e / q[:, None]
                if abs(n[0] @ n[1]) < 0.01 and abs(n[0] @ n[2]) < 0.01 and abs(n[1] @ n[2]) < 0.01:
                    if np.linalg.norm(d - (e[0] + e[1] + e[2]), axis=1).min() < 2e-3: return v.mean(0), n, q
    return None


# ------------------------------------------------------------------ making it again
class Mesh:
    """faces with their own UVs, look and tint, gathered into one Blender mesh with one bevel"""
    def __init__(s): s.v = []; s.f = []; s.uv = []; s.m = []; s.c = []; s.w = []
    def quad(s, base, idx, uvs, m, c): s.f.append([base + i for i in idx]); s.uv.append(uvs); s.m.append(m); s.c.append(c)


def hx(h): return tuple(lin(h))


FAM = [('woodDark', 'dark'), ('woodFloor', 'mid'), ('wood', 'plank'), ('bark', 'log'), ('roofMetal', 'corr'), ('factoryPanel', 'corrp'), ('metalRust', 'rust'), ('metalDark', 'iron'), ('steelBrushed', 'steel'), ('metal', 'steel'), ('concrete', 'conc'), ('brick', 'brick'), ('siding', 'siding'), ('rock', 'stone'), ('soil', 'soil'), ('mud', 'soil'), ('sand', 'sand'), ('fabric', 'cloth'), ('rubber', 'rubber'), ('plasticBlack', 'black'), ('plasticWhite', 'white')]
PAINTS = {'sidingBlue': '#8a9aa2', 'sidingYellow': '#b9a878', 'sidingWhite': '#c4bfb2', 'sidingGreen': '#8a9a80'}


def dull(c, k): l = sum(c) / 3; return tuple((l + (x - l) * k) * 0.82 for x in c)


def family(name):
    n = name.split('_', 1)[1] if name[0] == 'm' and name[1].isdigit() else name; t = (1.0, 1.0, 1.0)
    if '_tint_' in n: t = hx('#' + n.split('_tint_')[1][:6])
    if n.startswith('flat_'): return 'paint', dull(hx('#%06x' % int(n.split('_')[1])), 0.75)
    for k, f in FAM:
        if n.startswith(k): return f, (hx(PAINTS[n]) if n in PAINTS else tuple(x * 0.52 for x in t) if f == 'cloth' and t[0] > t[1] > t[2] + 0.1 else dull(t, 0.45) if f == 'cloth' else t)          # sacking is brown, washing is any colour
    return None, t


def frame(n):
    """a right-handed set of axes"""
    n = np.array(n); return n if np.linalg.det(n) > 0 else np.array([n[0], n[1], -n[2]])


COARSE = False                                                       # a whole house: longer facets


def board(M, c, n, q, kind, tint, r, seg=0.55, loose=True):
    """one length of timber: grain along its longest side, its faces cut from the sheet, its ends from the row of sawn ends"""
    o = np.argsort(-q); n = frame(n[o]); q = q[o].copy(); big = q[2] > 0.065 and q[1] < 0.26; ks = KINDS[('beamdark' if kind == 'dark' else 'beam') if big else kind]; k = ks[r.randrange(len(ks))]
    if big: v1 = W_ - 10 * PK - k * BM; h = BM
    else: v1 = W_ - k * PK; h = PK
    v0 = v1 - h; u0 = r.uniform(0, W_); ns = max(1, min(8, int(math.ceil(q[0] / (1.6 if COARSE else seg))))); tt = np.array(tint) ** 0.6 * r.uniform(0.82, 1.12) * np.array([1, r.uniform(0.96, 1.0), r.uniform(0.90, 1.0)]); fl = r.random() < 0.5; b = len(M.v); hs = q / 2; sh = 0.0012 if loose else 0.0
    warp = [r.uniform(-1, 1) * sh * min(1, q[0]) for _ in range(ns + 1)]; e0, e1 = (r.uniform(-0.003, 0.003), r.uniform(-0.003, 0.003)) if loose and q[0] > 0.4 else (0, 0); w = min(0.0028 if not big else 0.0045, q[2] * 0.3); cr = [(-1, -1), (1, -1), (1, 1), (-1, 1)]
    for i in range(ns + 1):
        x = -hs[0] + q[0] * i / ns + (e0 if i == 0 else e1 if i == ns else 0)
        for a, d in cr: M.v.append(c + n[0] * x + n[1] * a * hs[1] + n[2] * (d * hs[2] + (warp[i] if q[2] < 0.06 else 0)))
    span = lambda s, j: (v0 + h * (0.5 + (s if not fl else -s) * 0.5)) if j else 0
    off = [r.uniform(0, max(0.0, h - q[2])) for _ in range(2)]
    for i in range(ns):
        ua, ub = u0 + q[0] * i / ns, u0 + q[0] * (i + 1) / ns
        for j in range(4):                                       # four sides: 0 and 2 are the wide ones (d fixed), 1 and 3 the narrow
            a, bb_ = b + i * 4 + j, b + i * 4 + (j + 1) % 4; f = [a, bb_, bb_ + 4, a + 4]
            if j % 2 == 0: va, vb = (v0, v0 + h) if fl ^ (j == 0) else (v0 + h, v0)
            else: t0 = v0 + off[j // 2]; va, vb = t0, t0 + min(q[2], h)
            uv = [(ua, va), (ua, vb), (ub, vb), (ub, va)]; M.f.append(f[::-1]); M.uv.append(uv[::-1]); M.m.append('pc_timber'); M.c.append(tuple(tt)); M.w.append(w)
    for i, s in ((0, -1), (ns, 1)):
        k = r.randrange(16); d = min(1.0, q[2] / PK); e = min(1.0, q[1] / PK); y0 = r.uniform(0, 1 - d) * PK; f = [b + i * 4 + j for j in range(4)]; uv = [(k * PK + PK * e * a, y0 + PK * d * z) for a, z in ((0, 0), (1, 0), (1, 1), (0, 1))]
        if s > 0: f, uv = f[::-1], uv[::-1]
        M.f.append(f[::-1] if 0 else f); M.uv.append(uv); M.m.append('pc_timber'); M.c.append(tuple(tt)); M.w.append(w)


def planks(M, c, n, q, kind, tint, r):
    """a wide thin sheet of wood was a drawing of boards: lay the boards"""
    o = np.argsort(-q); n = n[o]; q = q[o]
    if q[2] > 0.09 or q[1] <= 0.27: return board(M, c, n, q, kind, tint, r)
    m = max(2, round(q[1] / 0.15)); w = q[1] / m
    for i in range(m): board(M, c + n[1] * (-q[1] / 2 + w * (i + 0.5)) + n[2] * r.uniform(-0.0012, 0.0012), n, np.array([q[0], w - 0.003, q[2]]), kind, tint, r, 0.8)


def block(M, c, n, q, mat, tint, w):
    """a plain box: UVs in metres, up the way the thing stands"""
    n = frame(n); b = len(M.v); hs = q / 2; cs = [(x, y, z) for x in (-1, 1) for y in (-1, 1) for z in (-1, 1)]
    for s in cs: M.v.append(c + n[0] * s[0] * hs[0] + n[1] * s[1] * hs[1] + n[2] * s[2] * hs[2])
    for ax in range(3):
        for sg in (-1, 1):
            ids = [i for i, s in enumerate(cs) if s[ax] == sg]; p = np.array([M.v[b + i] for i in ids]); nn = n[ax] * sg; ctr = p.mean(0); u = np.cross([0, 1, 0], nn) if abs(nn[1]) < 0.9 else np.array([1.0, 0, 0]); u /= np.linalg.norm(u); v = np.cross(nn, u); an = np.arctan2((p - ctr) @ v, (p - ctr) @ u); od = np.argsort(an); M.f.append([b + ids[k] for k in od]); M.uv.append([(float(p[k] @ u), float(p[k] @ v)) for k in od]); M.m.append(mat); M.c.append(tint); M.w.append(w)


def corrugated(M, c, n, q, mat, tint, r):
    """a sheet of wavy iron, the waves running down the slope"""
    o = np.argsort(q); n, q = n[o], q[o]                         # thickness first
    up = [abs(n[1][1]), abs(n[2][1])]; run = 1 if up[0] > up[1] + 0.05 else 2 if up[1] > up[0] + 0.05 else (1 if q[1] < q[2] else 2); acr = 3 - run; L_, A = q[run], q[acr]; per = 0.076; k = max(3, round(A / per)); amp = min(0.009, max(0.006, q[0] * 0.5)); nn = n[0]
    if nn[1] < -0.01: nn = -nn
    ns = max(1, int(math.ceil(L_ / 1.6))); rows = [i / ns for i in range(ns + 1)]; tint = (*tint, 0.62)          # its ends touch other things: keep that shade light and short
    if L_ > 0.3 and not COARSE: rows = [0.0, 0.03 / L_] + rows[1:-1] + [1 - 0.03 / L_, 1.0]; ns += 2
    sp = 3 if COARSE else 4; m = k * sp; sag = [r.uniform(-0.002, 0.002) for _ in range(ns + 1)]; ph_ = r.random() * 7
    for side in (1, -1):
        b = len(M.v); t = 0.0012 * side
        for i in range(ns + 1):
            for jx in range(m + 1): x = -A / 2 + A * jx / m; h = amp * math.sin(jx / sp * math.tau); M.v.append(c + n[run] * (-L_ / 2 + L_ * rows[i]) + n[acr] * x + nn * (h + t + sag[i]))
        for i in range(ns):
            for jx in range(m):
                a = b + i * (m + 1) + jx; f = [a, a + 1, a + m + 2, a + m + 1]; uv = [(x * A / m + ph_, rows[y] * L_ + ph_) for x, y in ((jx, i), (jx + 1, i), (jx + 1, i + 1), (jx, i + 1))]
                e1, e2 = M.v[f[1]] - M.v[f[0]], M.v[f[3]] - M.v[f[0]]
                if np.cross(e1, e2) @ nn * side < 0: f, uv = f[::-1], uv[::-1]
                M.f.append(f); M.uv.append(uv); M.m.append(mat); M.c.append(tint); M.w.append(0)
    # the cut edge joins the two faces: one thing, whoever takes it apart
    b1, b2 = len(M.v) - 2 * (ns + 1) * (m + 1), len(M.v) - (ns + 1) * (m + 1); ring = [(0, j) for j in range(m)] + [(i, m) for i in range(ns)] + [(ns, j) for j in range(m, 0, -1)] + [(i, 0) for i in range(ns, 0, -1)]; mid = c
    for k, (i, j) in enumerate(ring):
        i2, j2 = ring[(k + 1) % len(ring)]; p, q_ = i * (m + 1) + j, i2 * (m + 1) + j2; f = [b1 + p, b1 + q_, b2 + q_, b2 + p]; e = M.v[f[1]] - M.v[f[0]]; o_ = (M.v[f[0]] + M.v[f[1]]) / 2 - mid
        if np.cross(e, M.v[f[3]] - M.v[f[0]]) @ o_ < 0: f = f[::-1]
        M.f.append(f); M.uv.append([(ph_, ph_), (ph_ + 0.01, ph_), (ph_ + 0.01, ph_ + 0.002), (ph_, ph_ + 0.002)]); M.m.append(mat); M.c.append((*(np.array(tint[:3]) * 0.6), tint[3])); M.w.append(0)


def generic(M, v, f, mat, tint, w=0.0, log=False, r=None, sawn=False):
    """any other shape, as it is: UVs by the way each face looks, or round the trunk of a log"""
    b = len(M.v); M.v += list(v); c = v.mean(0); e, ax = np.linalg.eigh(np.cov((v - c).T)); fn = np.cross(v[f[:, 1]] - v[f[:, 0]], v[f[:, 2]] - v[f[:, 0]]); fa = np.linalg.norm(fn, axis=1) + 1e-12; dn = np.abs((fn / fa[:, None]) @ ax); k_ = int(np.argmax([(fa * ((dn[:, i] < 0.12) | (dn[:, i] > 0.97))).sum() + e[i] * 1e-3 for i in range(3)])); a = ax[:, k_]; s = ax[:, (k_ + 1) % 3]; t = np.cross(a, s); u0 = r.uniform(0, 2) if r else 0; v0, vh = (W_ - (r.randrange(10) + 1) * PK, PK) if sawn else (PK, BK)
    rad = np.linalg.norm((v - c) - np.outer((v - c) @ a, a), axis=1); staves = sawn and rad.max() > 0.16; an_ = np.unique(np.round(np.arctan2((v - c) @ t, (v - c) @ s)[rad > rad.max() * 0.5], 2)); sg = math.tau / max(3, len(an_)); a0 = float(an_[0]) if len(an_) else 0.0
    for tr in f:
        p = v[tr]; nn = np.cross(p[1] - p[0], p[2] - p[0]); l = np.linalg.norm(nn)
        if l < 1e-10: continue
        nn /= l
        if log:
            if abs(nn @ a) > 0.8: k = int(u0 * 7) % 16; R_ = max(np.linalg.norm((v - c) - np.outer((v - c) @ a, a), axis=1).max(), 0.01); uv = [(k * PK + PK * (0.5 + 0.48 * float((x - c) @ s) / R_), PK * (0.5 + 0.48 * float((x - c) @ t) / R_)) for x in p]
            elif staves:                                         # a tank: a stave to every side
                q = p.mean(0) - c; m_ = math.floor(((math.atan2(float(q @ t), float(q @ s)) - a0) / sg) % len(an_)); vk = W_ - ((m_ * 7) % 10 + 1) * PK; uv = []
                for x in p: d_ = ((math.atan2(float((x - c) @ t), float((x - c) @ s)) - a0) / sg - m_ + len(an_) / 2) % len(an_) - len(an_) / 2; uv.append((u0 + m_ * 0.37 + float((x - c) @ a), vk + PK * (0.03 + 0.94 * min(1, max(0, d_)))))
            else:
                an = [abs(math.atan2(float((x - c) @ t), float((x - c) @ s))) / math.pi for x in p]; uv = [(u0 + float((x - c) @ a), v0 + vh * (0.03 + 0.94 * y)) for x, y in zip(p, an)]
        else:
            u = np.cross([0, 1, 0], nn) if abs(nn[1]) < 0.75 else np.array([1.0, 0, 0]); u /= np.linalg.norm(u); vv = np.cross(nn, u); uv = [(float(x @ u), float(x @ vv)) for x in p]
        M.f.append([b + i for i in tr]); M.uv.append(uv); M.m.append(mat); M.c.append(tint); M.w.append(w)


def nail(M, v, r):
    """a nail or bolt head: a low six-sided dome where the old ball or pin showed"""
    c = v.mean(0); e, ax = np.linalg.eigh(np.cov((v - c).T)); return c, ax


SOLID = dict(iron=('pc_steel', (0.20, 0.20, 0.20)), steel=('pc_steel', (0.86, 0.88, 0.88)), rust=('pc_rust', (1.0, 0.95, 0.9)), conc=('pc_concrete', (1, 1, 1)), brick=('pc_brick', (1, 1, 1)), siding=('pc_siding', None), stone=('pc_stone', (1, 1, 1)), soil=('pc_soil', (1, 1, 1)), sand=('pc_soil', (1.9, 1.75, 1.5)), cloth=('pc_cloth', None), rubber=('pc_paint', (0.018, 0.017, 0.016)), black=('pc_paint', (0.02, 0.02, 0.02)), white=('pc_paint', (0.60, 0.58, 0.52)), paint=('pc_paint', None))


def remake(nodes, id):
    r = random.Random(sum(map(ord, id))); out = {}
    for h, nd in nodes.items():
        M = Mesh(); keep = []
        for p in nd['parts']:
            fam, tint = family(p['mat']); fixed = fam is None
            if fixed: keep.append(p); continue
            for v, f, src in split(p):
                bxs = as_box(v, f); ext = v.max(0) - v.min(0); t2 = tuple(np.array(tint))
                if id == 'metal_wall_door' and ext.max() < 0.06 and abs(v.mean(0)[0]) < 0.45 and v.mean(0)[1] < 2.0: continue      # a bolt left hanging in the doorway
                if id.startswith('metal_wall') and fam == 'steel' and ext.max() < 0.04: v = v - np.array([0, 0, 0.011 * np.sign(v.mean(0)[2])]); bxs = as_box(v, f)      # bolts sit on the sheet, not on the ribs
                if fam in ('corr', 'corrp') and bxs is not None and sorted(bxs[2])[1] < 0.05 and max(bxs[2]) > 0.25: continue      # the ribs that stood for waves: the sheet has real ones now
                if fam in ('plank', 'mid', 'dark', 'log') and bxs is not None: planks(M, *bxs, 'dark' if fam == 'dark' else 'plank' if fam == 'plank' and r.random() < 0.80 else 'mid', t2, r); continue
                if fam in ('plank', 'mid', 'dark'): generic(M, v, f, 'pc_timber', tuple(np.array(t2) * (0.5 if fam == 'dark' else 0.95)), 0.0, True, r, True); continue
                if fam == 'log': generic(M, v, f, 'pc_timber', (0.95, 0.95, 0.95), 0.0, True, r); continue
                if fam in ('corr', 'corrp') and bxs is not None and min(bxs[2]) < 0.075 and sorted(bxs[2])[1] > 0.25:
                    if fam == 'corrp': corrugated(M, *bxs, 'pc_paint', tuple(np.array(t2) * r.uniform(0.85, 1.05)), r)
                    else: old = r.random() < 0.22; corrugated(M, *bxs, 'pc_rust' if old else 'pc_steel', tuple(np.clip(np.array(t2) ** 0.8 * r.uniform(0.72, 0.98), 0, 1)), r)
                    continue
                if fam in ('corr', 'corrp'): fam_ = 'steel'
                else: fam_ = fam
                mt, base = SOLID[fam_]; k = r.uniform(0.88, 1.08); col = tuple(np.clip((np.array(base) * (np.array(t2) if fam_ not in ('iron',) else 1)) if base else np.array(t2) * (1 if fam_ in ('siding', 'paint') else 1.25), 0, 2) * k)
                if fam == 'iron' and bxs is not None and max(bxs[2]) > 0.8 and abs(frame(bxs[1])[int(np.argmax(bxs[2]))][1]) < 0.5: bxs = (bxs[0], bxs[1], bxs[2] - 0.004)      # a beam let in between its posts: no two faces in one plane
                if bxs is not None: mn = min(bxs[2]); block(M, *bxs, mt, col, 0 if mn < 0.006 else {'conc': 0.012, 'brick': 0.004, 'siding': 0.0, 'stone': 0.01}.get(fam_, min(0.004, mn * 0.2)))
                else: generic(M, v, f, mt, col, 0.0, False, r)
        out[h] = (M, keep)
    return out


def build(M, name):
    """the gathered faces as a Blender object (y up turned to z up), bevelled, with a tint layer"""
    bm = bmesh.new(); vs = [bm.verts.new((p[0], -p[2], p[1])) for p in M.v]; uvl = bm.loops.layers.uv.new('src'); cl = bm.loops.layers.float_color.new('tint'); bw = bm.edges.layers.float.new('bevel_weight_edge'); names = sorted(set(M.m)); mi = {n: i for i, n in enumerate(names)}; top = max(M.w + [1e-6])
    for f, uv, m, c, w in zip(M.f, M.uv, M.m, M.c, M.w):
        try: q = bm.faces.new([vs[i] for i in f])
        except ValueError: continue
        q.material_index = mi[m]; q.smooth = True
        for l, t in zip(q.loops, uv): l[uvl].uv = t; l[cl] = (*c[:3], c[3] if len(c) > 3 else 1.0)
        if w:
            for e in q.edges: e[bw] = w / top
    for e in bm.edges:                                           # only true corners are cut
        if e[bw] and len(e.link_faces) == 2 and e.link_faces[0].normal.length and e.calc_face_angle(0) < 0.6: e[bw] = 0.0
    bm.normal_update()
    for e in bm.edges:
        if e[bw] and len(e.link_faces) == 2 and e.calc_face_angle(0) < 0.6: e[bw] = 0.0
    me = bpy.data.meshes.new(name); bm.to_mesh(me); bm.free(); o = link(bpy.data.objects.new(name, me)); [me.materials.append(bpy.data.materials.get(n) or bpy.data.materials.new(n)) for n in names]
    if max(M.w + [0]): b = o.modifiers.new('b', 'BEVEL'); b.width = top; b.segments = 1; b.limit_method = 'WEIGHT'; b.harden_normals = True; b.use_clamp_overlap = True; b.offset_type = 'OFFSET'; realize(o)
    only(o); bpy.ops.object.shade_smooth_by_angle(angle=math.radians(38)) if not max(M.w + [0]) else None
    return o


def shade(objs, dist=0.35, spp=24, lo=0.30):
    """what little light gets between the boards, kept on the corners of the mesh"""
    sc = bpy.context.scene; sc.world = sc.world or bpy.data.worlds.new('w'); sc.world.light_settings.distance = dist; sc.cycles.samples = spp; only(*objs); [setattr(x, 'hide_render', x not in objs) for x in sc.objects]
    for o in objs: a = o.data.color_attributes.new('ao', 'FLOAT_COLOR', 'CORNER'); o.data.color_attributes.active_color = a
    for m in {m for o in objs for m in o.data.materials}:
        if not m.use_nodes: m.use_nodes = True
    bpy.ops.object.bake(type='AO', target='VERTEX_COLORS', use_clear=True)
    for o in objs:
        n = len(o.data.loops); a = np.empty(n * 4, np.float32); o.data.color_attributes['ao'].data.foreach_get('color', a); a = a.reshape(n, 4)[:, 0]; t = np.empty(n * 4, np.float32); o.data.color_attributes['tint'].data.foreach_get('color', t); t = t.reshape(n, 4); vi = np.empty(n, np.int32); o.data.loops.foreach_get('vertex_index', vi)
        low = np.where(t[:, 3] < 0.99, t[:, 3], lo); s = low + (1 - low) * np.clip(a, 0, 1) ** 0.8; t[:, :3] *= s[:, None]; t[:, 3] = 0.5; o.data.color_attributes['tint'].data.foreach_set('color', t.reshape(-1).astype(np.float32))


def prims(o):
    """arrays per material, y up"""
    me = o.data; me.calc_loop_triangles(); n = len(me.loops); g = lambda c, a, k, t=np.float32: (lambda x: (c.foreach_get(a, x), x.reshape(-1, k))[1])(np.empty(len(c) * k, t)); co = g(me.vertices, 'co', 3); vi = g(me.loops, 'vertex_index', 1, np.int32)[:, 0]; nr = g(me.corner_normals, 'vector', 3); uv = g(me.uv_layers['src'].data, 'uv', 2); cl = g(me.color_attributes['tint'].data, 'color', 4); tl = g(me.loop_triangles, 'loops', 3, np.int32); tm = g(me.loop_triangles, 'material_index', 1, np.int32)[:, 0]; out = []
    for i, m in enumerate(me.materials):
        t = tl[tm == i]
        if not len(t): continue
        l = np.unique(t); mp = np.zeros(n, np.int64); mp[l] = np.arange(len(l)); P = co[vi[l]]; N = nr[l]; key = np.round(np.hstack([P * 1e4, N * 60, uv[l] * 2e3, cl[l] * 200])).astype(np.int64); _, fi, inv = np.unique(key, axis=0, return_index=True, return_inverse=True); l = l[fi]; P, N = co[vi[l]], nr[l]
        out.append({'mat': m.name, 'pos': np.stack([P[:, 0], P[:, 2], -P[:, 1]], 1).astype(np.float32), 'nor': np.stack([N[:, 0], N[:, 2], -N[:, 1]], 1).astype(np.float32), 'uv': np.stack([uv[l][:, 0], -uv[l][:, 1]], 1).astype(np.float32), 'col': np.clip(cl[l], 0, 1).astype(np.float32), 'idx': inv.reshape(-1)[mp[t]].astype(np.uint32).reshape(-1)})
    return out


def one(folder, id, pv=False):
    global COARSE; COARSE = folder == 'town'
    path = os.path.join(MODELS, folder, id + '.glb'); clear(); nodes = read(path); new = remake(nodes, id); objs = {}
    for h, (M, keep) in new.items():
        if M.f: o = build(M, h.replace('#', '_')); a = nodes[h]['at']; apply(o, T(a[0], -a[2], a[1])); objs[h] = o
    shade(list(objs.values())); n0 = sum(len(p['idx']) for nd in nodes.values() for p in nd['parts'])
    if pv: return look_(objs, id, n0)
    out = []; n1 = 0
    for h, nd in nodes.items():
        ps = []
        if h in objs: a = nd['at']; apply(objs[h], T(-a[0], a[2], -a[1])); ps = prims(objs[h])
        for p in new[h][1]: ps.append({'mat': p['mat'], 'pos': p['pos'].astype(np.float32), 'nor': p['nor'].astype(np.float32), 'uv': p['uv'], 'col': None, 'idx': p['idx'].reshape(-1).astype(np.uint32)})
        n1 += sum(len(p['idx']) // 3 for p in ps); out.append([nd['name'], ps or None, [float(x) for x in nd['at']]])
    write_glb(path, out); print(f'{folder}/{id}: {n0} -> {n1} tris', flush=True)


def look_(objs, id, n0):
    """a quick picture with the real maps"""
    D = json.load(open(os.path.join(GODOT, 'assets/tex/obj/materials.json')))
    for m in {m for o in objs.values() for m in o.data.materials}:
        d = D.get(m.name); nt = m.node_tree; b = next(n for n in nt.nodes if n.type == 'BSDF_PRINCIPLED'); A = nt.nodes.new('ShaderNodeTexImage'); A.image = bpy.data.images.load(os.path.join(GODOT, 'assets/tex/obj', d['maps'] + '_a.webp'), check_existing=True); A.image.alpha_mode = 'CHANNEL_PACKED'; mp = nt.nodes.new('ShaderNodeMapping'); u = nt.nodes.new('ShaderNodeUVMap'); u.uv_map = 'src'; nt.links.new(u.outputs[0], mp.inputs[0]); mp.inputs['Scale'].default_value = (*d['uv'], 1); nt.links.new(mp.outputs[0], A.inputs[0]); c = nt.nodes.new('ShaderNodeVertexColor'); c.layer_name = 'tint'; x = nt.nodes.new('ShaderNodeVectorMath')
        if d.get('masked'): x.operation = 'MULTIPLY_ADD'; k = nt.nodes.new('ShaderNodeCombineXYZ'); [nt.links.new(A.outputs[1], k.inputs[i]) for i in range(3)]; nt.links.new(c.outputs[0], x.inputs[0]); nt.links.new(k.outputs[0], x.inputs[1]); nt.links.new(A.outputs[0], x.inputs[2])
        else: x.operation = 'MULTIPLY'; nt.links.new(A.outputs[0], x.inputs[0]); nt.links.new(c.outputs[0], x.inputs[1])
        nt.links.new(x.outputs[0], b.inputs['Base Color']); N = nt.nodes.new('ShaderNodeTexImage'); N.image = bpy.data.images.load(os.path.join(GODOT, 'assets/tex/obj', d['maps'] + '_n.webp'), check_existing=True); N.image.colorspace_settings.name = 'Non-Color'; nt.links.new(mp.outputs[0], N.inputs[0]); nm = nt.nodes.new('ShaderNodeNormalMap'); nm.uv_map = 'src'; nt.links.new(N.outputs[0], nm.inputs[1]); nt.links.new(nm.outputs[0], b.inputs['Normal']); b.inputs['Roughness'].default_value = 0.8 if 'steel' not in m.name else 0.5
    out = os.path.join(SCRATCH, 'obj', 'pp', id); L_ = list(objs.values()); preview(L_, out, ('quarter', 'q2') if 'wall' not in id else ('quarter', 'rq'), (520, 440), 14, 0.95, 2); print(id, n0, '->', tris(*L_), flush=True)


if __name__ == '__main__':
    a = sys.argv[1:]; pv = '--preview' in a; a = [x for x in a if not x.startswith('--')]; kit.THREADS = THREADS
    if 'trims' in a: trims(); mats(); a.remove('trims'); a = a or [None]
    if 'mats' in a: mats(); a.remove('mats'); a = a or [None]
    all_ = {f: [k for k in json.load(open(os.path.join(MODELS, f, 'index.json'))) if not k.startswith('crop')] for f in ('pieces', 'town')}
    for f, ids in all_.items():
        for k in ids:
            if a != [None] and (not a or f in a or k in a): one(f, k, pv)
