"""The player's own hand and forearm: from a scanned right arm (glb) to a skinned mesh the game can pose.
    python rig_hand.py <hand.glb> <workdir>
Writes <workdir>/hand.npz: P N UV F(corner) W(4) B(4) joints, in the hand's own frame, metres:
wrist at 0, fingers toward -y, palm toward +x, thumb toward +z, and textures hand_{albedo,normal,orm}.png."""
import bpy, sys, os, math, numpy as np
from mathutils import Vector
from mathutils.bvhtree import BVHTree
path, out = sys.argv[1:3]; os.makedirs(out, exist_ok=True)
SC = 0.475; WR = np.array([0.02, 0.0, 0.075])          # the scan's units: scale to metres, where the wrist is (x, z)
# joints read off a grid over the back of the hand: (x, z), knuckle to tip
J2 = {'index': [(-.030, .262), (-.044, .350), (-.047, .400), (-.047, .450)], 'middle': [(.015, .268), (.023, .358), (.028, .418), (.030, .474)],
      'ring': [(.052, .255), (.077, .335), (.093, .392), (.101, .444)], 'little': [(.090, .232), (.130, .297), (.150, .333), (.168, .369)],
      'thumb': [(-.040, .118), (-.092, .180), (-.132, .223), (-.177, .258)]}
bpy.ops.wm.read_factory_settings(use_empty=True); bpy.ops.import_scene.gltf(filepath=path)
o = [x for x in bpy.data.objects if x.type == 'MESH' and not x.name.startswith('Ico')][0]
for im, nm in zip(bpy.data.images, ('albedo', 'orm', 'normal')):
    im.filepath_raw = os.path.join(out, 'hand_%s_%s.png' % (nm, im.name)); im.file_format = 'PNG'; im.save()
bpy.context.view_layer.objects.active = o; o.select_set(True)
bpy.ops.object.parent_clear(type='CLEAR_KEEP_TRANSFORM'); bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
me = o.data
bpy.ops.object.mode_set(mode='EDIT'); bpy.ops.mesh.select_all(action='SELECT'); bpy.ops.mesh.remove_doubles(threshold=1e-5); bpy.ops.object.mode_set(mode='OBJECT')
co = np.array([v.co for v in me.vertices]); bvh = BVHTree.FromPolygons([tuple(c) for c in co], [tuple(p.vertices) for p in me.polygons])
def mid(x, z):                                          # the middle of the flesh under a point on the grid
    a = bvh.ray_cast(Vector((x, -1, z)), Vector((0, 1, 0)))[0]; b = bvh.ray_cast(Vector((x, 1, z)), Vector((0, -1, 0)))[0]
    return None if a is None else np.array([x, (a.y + b.y) / 2, z])
def joint(x, z):
    q = [mid(x + dx, z + dz) for dx in (-.006, 0, .006) for dz in (-.006, 0, .006)]; q = [v for v in q if v is not None]; m = np.mean(q, 0); return np.array([x, m[1], z])
WR = joint(WR[0], WR[2])
def fr(p): p = (np.asarray(p, float) - WR) * SC; return np.stack([p[..., 1], -p[..., 2], -p[..., 0]], -1)
J = {}
for k, v in J2.items():
    q = [joint(*a) for a in v[:3]]; tip = np.array([v[3][0], 2 * q[2][1] - q[1][1] if k != 'thumb' else q[2][1] + (q[2][1] - q[1][1]) * .8, v[3][1]])
    # the knuckle's pivot sits a little under the back of the hand
    J[k] = fr(np.array(q + [tip]))
co = fr(co)
for v, c in zip(me.vertices, co): v.co = c
base_y = co[:, 1].max(); print('FOREARM', base_y.round(3), 'HAND', co[:, 1].min().round(3))
fore = fr(joint(.0, -.44)); fore[1] = base_y
for k, v in J.items(): print(k, v.round(4).tolist())
print('elbow end', fore.round(3))
# ---- an armature only to borrow Blender's bone-heat weights
arm = bpy.data.armatures.new('a'); ao = bpy.data.objects.new('a', arm); bpy.context.scene.collection.objects.link(ao)
bpy.ops.object.select_all(action='DESELECT'); ao.select_set(True); bpy.context.view_layer.objects.active = ao; bpy.ops.object.mode_set(mode='EDIT')
def bone(n, a, b): e = arm.edit_bones.new(n); e.head = a; e.tail = b
bone('fore', fore, (0, .004, 0))
for i, k in enumerate(('index', 'middle', 'ring', 'little')):
    s = np.array([0, -.012, [.012, .004, -.004, -.011][i]]); bone('palm.' + k, s, J[k][0])
    for j in range(3): bone('%s%d' % (k, j), J[k][j], J[k][j + 1])
bone('palm.thumb', (0, -.008, .012), J['thumb'][0])
for j in range(3): bone('thumb%d' % j, J['thumb'][j], J['thumb'][j + 1])
bpy.ops.object.mode_set(mode='OBJECT'); bpy.ops.object.select_all(action='DESELECT'); o.select_set(True); ao.select_set(True); bpy.context.view_layer.objects.active = ao
bpy.ops.object.parent_set(type='ARMATURE_AUTO')
NAMES = ['fore', 'hand'] + ['%s%d' % (k, j) for k in ('index', 'middle', 'ring', 'little', 'thumb') for j in range(3)]
W = np.zeros((len(co), len(NAMES)))
gi = {g.index: ('hand' if g.name.startswith('palm') else g.name) for g in o.vertex_groups}
for v in me.vertices:
    for g in v.groups: W[v.index, NAMES.index(gi[g.group])] += g.weight
bad = W.sum(1) < 1e-4; print('unweighted', bad.sum(), 'of', len(W))
W /= np.maximum(W.sum(1, keepdims=True), 1e-9)
# the wrist: a wide, even bend
y = co[:, 1]; k = np.clip((y + .012) / .036, 0, 1); k = k * k * (3 - 2 * k); hf = W[:, 0] + W[:, 1]; W[:, 0] = np.where(y > -.05, hf * k, 0); W[:, 1] = hf - W[:, 0]
ed = np.array([e.vertices[:] for e in me.edges]); deg = np.bincount(ed.ravel(), minlength=len(co))[:, None]
for _ in range(2):
    n = np.zeros_like(W); np.add.at(n, ed[:, 0], W[ed[:, 1]]); np.add.at(n, ed[:, 1], W[ed[:, 0]]); W = W * .5 + .5 * n / np.maximum(deg, 1)
B = np.argsort(-W, 1)[:, :4]; w4 = np.take_along_axis(W, B, 1); w4 /= w4.sum(1, keepdims=True)
me.calc_loop_triangles(); F = np.array([t.vertices[:] for t in me.loop_triangles]); L = np.array([t.loops[:] for t in me.loop_triangles])
uv = np.array([d.uv[:] for d in me.uv_layers.active.data])[L]
np.savez(os.path.join(out, 'hand.npz'), P=co, F=F, UV=uv, W=w4, B=B, names=np.array(NAMES), fore=fore, **{'J_' + k: v for k, v in J.items()})
print('HAND', len(co), len(F))
