"""scatter.py : where the small things grow. Reads the world's own data (splat, heights, trees, buildings, roads) and
writes  assets/nature/ground_mask.png  (R grass, G needle litter, B damp, A broad tone) for the ground and grass
shaders, and  under.bin / under_index.bin / under.json : ready-made MultiMesh buffers
(12 floats a plant), per kind, sorted by map cell."""
import json, math, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np
from PIL import Image
from scipy.ndimage import gaussian_filter, map_coordinates, distance_transform_edt, zoom
G = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', '..', 'godot'); D = G + '/data/'; W = G + '/assets/world/'; A = G + '/assets/nature/'
rng = np.random.default_rng(20261111); HALF = 400.0; N = 1024; PX = 800 / N
world = json.load(open(D + 'world.json')); town = json.load(open(W + 'town.json')); hn = world['terrain']['n']
H = np.fromfile(D + 'height.bin', np.float32 if os.path.getsize(D + 'height.bin') == hn * hn * 4 else np.uint16).astype(np.float64).reshape(hn, hn)
S = np.fromfile(D + 'splat.bin', np.uint8).reshape(N, N, 4) / 255.0; F = np.fromfile(D + 'forest.bin', np.uint8).reshape(201, 201) / 255.0
veg = np.fromfile(D + 'veg.bin', np.float32).reshape(-1, 6)


def height(x, z):
    fx = np.clip((x + HALF) / 2.5, 0, hn - 1.001); fz = np.clip((z + HALF) / 2.5, 0, hn - 1.001); i = fx.astype(int); j = fz.astype(int); u = fx - i; v = fz - j; a, b, c, d = H[j, i], H[j, i + 1], H[j + 1, i], H[j + 1, i + 1]
    return np.where(u + v < 1, a + (b - a) * u + (c - a) * v, d + (c - d) * (1 - u) + (b - d) * (1 - v))


def normal(x, z, e=.4):
    n = np.stack([height(x - e, z) - height(x + e, z), np.full(len(x), 2 * e), height(x, z - e) - height(x, z + e)], -1); return n / np.linalg.norm(n, axis=1, keepdims=True)


def noise(scale, seed, oct=4):
    """smooth noise over the map, 0..1, features about `scale` metres wide"""
    r = np.random.default_rng(seed); o = np.zeros((N, N)); amp = 1.0; tot = 0
    for _ in range(oct): o += amp * gaussian_filter(r.normal(size=(N, N)), max(.6, scale / PX / 3), mode='wrap') * max(.6, scale / PX / 3); tot += amp ** 2; amp *= .55; scale /= 2.2
    o = (o - o.mean()) / o.std(); return np.clip(o * .22 + .5, 0, 1)


def at(a, x, z): return map_coordinates(a, [(z + HALF) / PX - .5, (x + HALF) / PX - .5], order=1, mode='nearest')


cx = (np.arange(N) + .5) * PX - HALF; X, Z = np.meshgrid(cx, cx); Y = height(X.ravel(), Z.ravel()).reshape(N, N); ny = normal(X.ravel(), Z.ravel(), 1.5)[:, 1].reshape(N, N); slope = 1 - ny
kind = veg[:, 5].astype(int); tr = veg[kind <= 10]; con = veg[kind <= 5]
near = np.ones((N, N), bool); near[np.clip(((tr[:, 2] + HALF) / PX).astype(int), 0, N - 1), np.clip(((tr[:, 0] + HALF) / PX).astype(int), 0, N - 1)] = False; dt = distance_transform_edt(near) * PX
cn = np.zeros((N, N)); np.add.at(cn, (np.clip(((con[:, 2] + HALF) / PX).astype(int), 0, N - 1), np.clip(((con[:, 0] + HALF) / PX).astype(int), 0, N - 1)), con[:, 3]); shade = gaussian_filter(cn, 5.5 / PX) * (5.5 / PX) ** 2 * 6.28; shade = 1 - np.exp(-shade * .9)
n8, n25, n3, n90 = noise(8, 1), noise(25, 2), noise(3, 3), noise(90, 4)
road, dirt, floor, sand = (S[..., i] for i in range(4)); lake = world['water']; dl = np.hypot(X - lake['x'], Z - lake['z'])
concave = gaussian_filter(Y, 9 / PX) - Y; damp = np.clip(.42 + concave * .22 + (n25 - .5) * .9 + .35 * np.exp(-np.maximum(0, dl - 66) / 14), 0, 1)
inside = np.zeros((N, N), bool)
for b in town['buildings']: inside |= (np.abs(X - b['x']) < b['w'] / 2 + .3) & (np.abs(Z - b['z']) < b['d'] / 2 + .3)
litter = np.clip(np.maximum(floor * .9, np.clip(shade * 1.5 - .35, 0, 1)) + (n8 - .5) * .5, 0, 1); litter = np.where(np.maximum(road, sand) > .3, 0, litter)
patch = np.clip((n8 * .6 + n3 * .4 - .28) * 3.2, 0, 1)
grass = np.clip((1 - litter * 1.15), 0, 1) * (.35 + .65 * patch) * (1 - np.clip((dirt - .3) / .45, 0, 1)) * (1 - np.clip(sand * 2, 0, 1)) * (1 - np.clip(road * 3, 0, 1)) * np.clip((.36 - slope) / .10, 0, 1); grass = np.maximum(grass, 0); grass[inside] = 0
tone = np.clip(n90 * .6 + n25 * .4, 0, 1)
os.makedirs(A, exist_ok=True); Image.fromarray((np.stack([grass, litter, damp, tone], -1) * 255 + .5).astype(np.uint8), 'RGBA').save(A + 'ground_mask.png')

# ------------------------------------------------------------------ plants
boxes = np.array([b[:6] for b in world['boxes']], float); doors = np.array([[d['cx'], d['cz']] for d in town['doors']]); circ = np.array([[c[0], c[1], c[2]] if isinstance(c[2], (int, float)) else [0, 0, 0] for c in world['circles']], float)
from scipy.spatial import cKDTree
trees_ = cKDTree(tr[:, [0, 2]]); vegk = cKDTree(veg[:, [0, 2]]); doork = cKDTree(doors); ores = cKDTree(np.array([[o['x'], o['z']] for o in world['ores']]))


def blocked(x, z, m):
    """inside or against a wall, a car, a crate"""
    o = np.zeros(len(x), bool); y = height(x, z)
    for b in boxes:
        s = (x > b[0] - m) & (x < b[3] + m) & (z > b[2] - m) & (z < b[5] + m)
        if s.any(): o |= s & (b[1] < y + 1.2) & (b[4] > y + .05)
    return o


def grow(density, dens_map, clump_scale, seed, clear=.35, box=.25, cl=1.0, wade=False):
    """positions with `density` a square metre where the map is 1; clump_scale > 0 gathers them"""
    m = np.clip(dens_map, 0, 1)
    if clump_scale: c = noise(clump_scale, seed, 2); m = m * np.clip((c - .5 + .12 * cl) * 6 * cl, 0, 1) ** 1.2 * 2.2
    n = rng.poisson(density * m * PX * PX); j, i = np.nonzero(n); k = n[j, i]; j = np.repeat(j, k); i = np.repeat(i, k); x = (i + rng.random(len(i))) * PX - HALF; z = (j + rng.random(len(j))) * PX - HALF
    d, q = vegk.query(np.stack([x, z], -1)); ok = (d > clear) & (np.abs(x) < 397) & (np.abs(z) < 397); x, z = x[ok], z[ok]; d, _ = trees_.query(np.stack([x, z], -1)); ok = d > clear + .35; x, z = x[ok], z[ok]
    ok = ~blocked(x, z, box); ok &= wade | (np.hypot(x - lake['x'], z - lake['z']) > 85) | (height(x, z) > lake['level'] + .12); ok &= ores.query(np.stack([x, z], -1))[0] > 2.6; return x[ok], z[ok]


def walls(per_m, seed):
    """along the foot of the walls, where nobody mows any more, but not in front of the doors"""
    r = np.random.default_rng(seed); xs = []; zs = []
    for b in town['buildings']:
        for ax in (0, 1):
            for s in (-1, 1):
                l = b['w'] if ax == 0 else b['d']; n = r.poisson(l * per_m); t = r.uniform(-.5, .5, n) * l; o = r.uniform(.28, .9, n) ** 1.3 + .12; f = (b['d'] if ax == 0 else b['w']) / 2 + o
                xs.append(b['x'] + (t if ax == 0 else s * f)); zs.append(b['z'] + (s * f if ax == 0 else t))
    x = np.concatenate(xs); z = np.concatenate(zs); ok = (doork.query(np.stack([x, z], -1))[0] > 1.7) & (at(road, x, z) < .05); x, z = x[ok], z[ok]; ok = ~blocked(x, z, .14); return x[ok], z[ok]


free = np.where((road > .02) | (dirt > .45) | (sand > .3) | inside | (slope > .30), 0, 1.0); wild = free * np.clip((np.maximum(np.abs(X) - 152, np.abs(Z) - 122)) / 6, 0, 1); shadeg = np.clip(litter * 1.1, 0, 1) * wild; edge = np.clip(1 - np.abs(litter - .45) * 3, 0, 1) * wild; open_ = grass * free
out = {}; count = {}
def place(name, x, z, s0, s1, tilt, sink=.0, l0=16, l1=45, face=None):
    n = len(x); y = height(x, z); s = rng.uniform(s0, s1, n); a = rng.uniform(0, 2 * np.pi, n); up = np.array([[0, 1., 0]]) * (1 - tilt) + normal(x, z) * tilt; up /= np.linalg.norm(up, axis=1, keepdims=True); f = np.stack([np.cos(a), a * 0, np.sin(a)], -1); f -= up * (f * up).sum(1, keepdims=True); f /= np.linalg.norm(f, axis=1, keepdims=True); r = np.cross(up, f)
    s = s[:, None]; M = np.concatenate([np.stack([f * s, up * s, -r * s], -1), np.stack([x, y - sink, z], -1)[..., None]], -1)       # rows of a 3x4 matrix, columns right/up/back
    out.setdefault(name, []).append(M.astype(np.float32).reshape(-1, 12)); count[name] = count.get(name, 0) + n


moist = .35 + .65 * np.clip((damp - .3) * 2.2, 0, 1)
x, z = grow(.46, shadeg * moist, 11, 11, .35, .25, .8); k = rng.random(len(x)); place('fern0', x[k < .45], z[k < .45], .75, 1.25, .35, .02); place('fern1', x[(k >= .45) & (k < .8)], z[(k >= .45) & (k < .8)], .75, 1.25, .35, .02); place('fern2', x[k >= .8], z[k >= .8], .7, 1.3, .5, .01)
x, z = grow(.024, np.maximum(edge, shadeg * .45), 0, 0, 1.4, .8); k = rng.integers(0, 3, len(x))
for i in range(3): place('sapling%d' % i, x[k == i], z[k == i], .8, 1.3, 0, .02)
x, z = grow(.13, np.maximum(shadeg, edge * .5), 0, 0, .5); k = rng.choice(3, len(x), p=[.2, .35, .45])
for i in range(3): place('branch%d' % i, x[k == i], z[k == i], .8, 1.25, 1.0, .0)
x, z = grow(.30, shadeg * moist, 6, 12, .3); place('sorrel', x, z, .9, 1.7, 1.0, .01)
x, z = grow(.12, np.maximum(edge, open_ * .3) * moist, 7, 13, .3); place('celandine', x, z, .8, 1.4, 1.0, .01)
x, z = grow(.07, open_ * (1 - floor), 9, 14, .3); place('dock', x, z, .8, 1.5, 1.0, .01); x, z = grow(.07, open_ * (1 - floor), 9, 15, .3); place('dandelion', x, z, .7, 1.2, 1.0, .0)
x, z = grow(.07, np.maximum(edge * moist, open_ * np.clip(damp * 2 - 1, 0, 1)), 8, 16, .5, .3); place('nettle', x, z, .7, 1.25, .1, .02); x, z = walls(.20, 21); place('nettle', x, z, .55, 1.1, 0, .02)
x, z = grow(.0042, shadeg, 0, 0, 1.6, 1.0); place('stump0', x, z, .7, 1.35, .25, .03)
x, z = grow(.0055, np.maximum(shadeg, edge * .5), 0, 0, 1.8, 1.4); place('log2', x, z, .75, 1.35, 1.0, .02)
stony = np.maximum(np.clip((slope - .08) / .12, 0, 1) * (slope < .5) * wild * .8, np.clip(1 - np.abs(dl - 63) / 5, 0, 1)) * (road < .02) * (~inside); x, z = grow(.13, np.maximum(stony, shadeg * .16), 5, 23, .5, .2, wade=True); k = rng.integers(0, 3, len(x))
for i in range(3): place('stone%d' % i, x[k == i], z[k == i], .35, 1.3, .8, .0)
rim = (dl < 90) * np.clip(1 - np.abs(Y - lake['level'] - .02) / .34, 0, 1) * (~inside); x, z = grow(3.2, rim, 4, 24, .3, .3, .7, wade=True); place('tall', x, z, .75, 1.5, .0, .06)          # sedge at the water's edge
verge = np.clip(1 - np.abs(distance_transform_edt(road < .3) * PX - 2.6) / 1.4, 0, 1) * (sand < .1) * (~inside) * (slope < .3)
x, z = grow(.10, open_, 10, 17, .4); place('tall', x, z, .7, 1.25, .1, .02); x, z = walls(.55, 22); place('tall', x, z, .45, .95, 0, .02); x, z = grow(.16, verge, 5, 18, .3); place('tall', x, z, .45, .9, .1, .02)

CELL = 12.5; K = 64; blob = []; index = []; js = {'cell': CELL, 'k': K, 'kinds': []}; off = 0          # plants of a kind lie row by row of cells: a run of cells is one slice
for name, L in out.items():
    M = np.concatenate(L); M = M[rng.permutation(len(M))]; c = np.clip(np.floor((M[:, [3, 11]] + HALF) / CELL).astype(int), 0, K - 1); key = c[:, 1] * K + c[:, 0]; o = np.argsort(key, kind='stable'); blob.append(M[o]); index.append(np.concatenate([[0], np.cumsum(np.bincount(key, minlength=K * K))]) + off); js['kinds'].append(name); off += len(M)
np.concatenate(blob).astype('<f4').tofile(A + 'under.bin'); np.concatenate(index).astype('<i4').tofile(A + 'under_index.bin'); json.dump(js, open(A + 'under.json', 'w'))
print(count, 'total', off, round(off * 48 / 1e6, 2), 'MB; litter', litter.mean().round(3), 'grass', grass.mean().round(3))
Image.fromarray((np.concatenate([np.concatenate([grass, litter], 1), np.concatenate([damp, tone], 1)], 0) * 255).astype(np.uint8)).save(os.environ.get('LOOK', '/dev/null') or '/dev/null', 'PNG')
