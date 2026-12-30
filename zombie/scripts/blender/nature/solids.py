"""solids.py : boulders, stones, stumps and fallen trunks from Poly Haven scans, thinned for the game (solids.glb) with
their scanned pictures (solid_<set>_a: colour + openness, _n: normal x y, roughness). Run with Blender's python.
Sizes are at scale 1; the ground is at y = 0. rock0..3 stand in for veg.json's variants 14, 16, 18, 20, whose collision
is a circle 0.9 m across the middle; log0, log1 for 22 and 23, lying along x."""
import glob, os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import numpy as np, bpy
from PIL import Image
from gltfnp import Gltf
from glbw import write
PH = os.environ.get('PH', '/tmp/claude-0/s/444904958188/scratchpad/ph') + '/'; A = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', '..', 'godot', 'assets', 'nature')
S1, S2, ST, L2, L1 = 'rock_moss_set_01', 'rock_moss_set_02', 'tree_stump_01', 'dead_tree_trunk_02', 'dead_tree_trunk'
SETS = {S1: ('rock', .125, .75), S2: ('stone', .125, .75), ST: ('stump', .10, .85), L2: ('log', .10, .85), L1: ('trunk', .11, .85)}
#      name: source, node, size wanted (x, y, z) or None, sink, triangles near / far
MAKE = {'rock0': (S1, 'rock03', (2.05, 1.25, 2.0), .16, 2600, 420), 'rock1': (S1, 'rock04', (2.0, 1.75, 1.95), .2, 3000, 460), 'rock2': (S1, 'rock06', (1.95, 1.15, 2.2), .14, 2600, 420), 'rock3': (S1, 'rock02', (2.15, 1.45, 2.25), .2, 2600, 420),
        'stone0': (S2, 'rock08', (.62, .27, .50), .05, 320, 60), 'stone1': (S2, 'rock11', (.46, .30, .40), .06, 320, 60), 'stone2': (S2, 'rock12', (.36, .17, .33), .03, 220, 40), 'stump0': (ST, None, (1.02, .42, 1.12), .09, 1800, 260),
        'log0': (L2, None, (5.5, .74, .74), .12, 2600, 380), 'log1': (L1, None, (3.8, .50, .50), .07, 1800, 260), 'log2': (L2, None, (2.7, .30, .30), .05, 900, 140)}


def thin(m, n):
    """Blender's collapse decimation, keeping the picture's seams"""
    bpy.ops.wm.read_factory_settings(use_empty=True); me = bpy.data.meshes.new('m'); P, F = m['P'], m['F']
    K, inv = np.unique(np.round(P, 6), axis=0, return_inverse=True); inv = inv.ravel(); F2 = inv[F]; ok = (F2[:, 0] != F2[:, 1]) & (F2[:, 1] != F2[:, 2]) & (F2[:, 0] != F2[:, 2]); F = F[ok]; F2 = F2[ok]
    me.from_pydata(K.tolist(), [], F2.tolist()); uv = m['UV'][F.ravel()]; me.uv_layers.new(name='u'); me.uv_layers[0].data.foreach_set('uv', uv.astype(np.float32).ravel()); me.update()
    o = bpy.data.objects.new('m', me); bpy.context.scene.collection.objects.link(o); bpy.context.view_layer.objects.active = o; k = o.modifiers.new('d', 'DECIMATE'); k.ratio = min(1, n / len(F2)); k.use_collapse_triangulate = True
    e = o.evaluated_get(bpy.context.evaluated_depsgraph_get()).to_mesh(); e.calc_loop_triangles(); t = np.empty(len(e.loop_triangles) * 3, np.int32); e.loop_triangles.foreach_get('loops', t); vi = np.empty(len(e.loops), np.int32); e.loops.foreach_get('vertex_index', vi); co = np.empty(len(e.vertices) * 3, np.float32); e.vertices.foreach_get('co', co); co = co.reshape(-1, 3); u = np.empty(len(e.loops) * 2, np.float32); e.uv_layers[0].data.foreach_get('uv', u); u = u.reshape(-1, 2)
    p = co[vi[t]]; uu = u[t]; f = vi[t].reshape(-1, 3); q = co[f]; fn = np.cross(q[:, 1] - q[:, 0], q[:, 2] - q[:, 0]); vn = np.zeros_like(co)
    for i in range(3): np.add.at(vn, f[:, i], fn)
    vn /= np.maximum(1e-12, np.linalg.norm(vn, axis=1, keepdims=True)); full = np.concatenate([p, uu, vn[vi[t]]], 1); _, ix, inv = np.unique(np.round(full, 5), axis=0, return_index=True, return_inverse=True); full = full[ix]
    return full[:, :3], full[:, 5:8], full[:, 3:5], inv.ravel().reshape(-1, 3)


def tex(a, n, size): p = next(PH + '%s_tex/%s_2k.%s' % (a, n, e) for e in ('jpg', 'png') if os.path.exists(PH + '%s_tex/%s_2k.%s' % (a, n, e))); return np.asarray(Image.open(p).convert('RGB').resize((size, size), Image.LANCZOS)).astype(np.float32) / 255


out = {}
for name, (a, node, size, sink, n0, n1) in MAKE.items():
    g = Gltf(glob.glob(PH + a + '_1k/*.gltf')[0]); nd = next(n for n in g.nodes() if node is None or n.endswith(node)); m = g.load(next(iter(g.prims(nd).values()))); P = m['P'].astype(float)
    if name.startswith('log') and np.ptp(P[:, 2]) > np.ptp(P[:, 0]): P = P[:, [2, 1, 0]] * [1, 1, -1]
    lo, hi = P.min(0), P.max(0); P = (P - (lo + hi) / 2) / (hi - lo) * np.array(size); P[:, 1] += size[1] / 2 - sink
    if name.startswith('log'): P[:, 1] = P[:, 1]
    for l, n in enumerate((n0, n1)):
        p, nn, u, f = thin({'P': P, 'UV': m['UV'], 'F': m['F']}, n); up = np.clip(nn[:, 1], 0, 1); C = np.stack([np.clip(.55 + (p[:, 1] + sink) / size[1] * .9, 0, 1), up * 0, up * 0 + .5, up * 0], -1)
        out['%s_l%d' % (name, l)] = (SETS[a][0], {'P': p, 'N': nn, 'U': u, 'V': np.stack([up, up * 0], -1), 'C': C, 'I': f}); print(name, l, len(f), flush=True)
write(A + '/solids.glb', out)
for a, (k, lum, sat) in SETS.items():
    s = 2048 if k == 'rock' else 1024; c = tex(a, 'Diffuse', s); c = np.where(c <= .04045, c / 12.92, ((c + .055) / 1.055) ** 2.4); y = (c @ np.float32([.2126, .7152, .0722]))[..., None]; print(k, 'mean', c.mean((0, 1)).round(3)); c = (y + (c - y) * sat) * lum / y.mean()
    c = np.clip(c, 0, 1); c = np.where(c <= .0031308, c * 12.92, 1.055 * c ** (1 / 2.4) - .055)
    try: ao = tex(a, 'AO', s)[..., :1]
    except StopIteration: ao = c[..., :1] * 0 + 1
    nn = tex(a, 'nor_gl', s); r = tex(a, 'Rough', s)
    for q, x, mode in (('a', np.concatenate([c, ao], -1), 'RGBA'), ('n', np.concatenate([nn[..., :2], r[..., :1]], -1), 'RGB')): Image.fromarray((np.clip(x, 0, 1) * 255 + .5).astype(np.uint8), mode).save('%s/solid_%s_%s.webp' % (A, k, q), quality=86, method=5)
