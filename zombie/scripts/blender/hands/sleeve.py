"""A sleeve over the scanned arm: a tube of cloth, longer than the arm, pushed up it by the cuff in Blender's cloth
simulation so that it falls into real folds.   python sleeve.py <workdir>   -> <workdir>/sleeve.npz (dense) + sleeve.png"""
import bpy, sys, math, numpy as np
d = sys.argv[1]; tag = sys.argv[2] if len(sys.argv) > 2 else ''; EXTRA = float(sys.argv[3]) if len(sys.argv) > 3 else .05; BEND = float(sys.argv[4]) if len(sys.argv) > 4 else 8.
z = np.load(d + '/hand.npz', allow_pickle=True); P = z['P']; ELB = .262; TOP = .50
N, M = 44, 78
def prof(y):                          # the arm's outline at a height: radius for every direction
    a = np.linspace(0, 2 * math.pi, N, endpoint=False); yy = min(max(y, .012), ELB - .02); s = P[np.abs(P[:, 1] - yy) < .012][:, [0, 2]]; c = (s.max(0) + s.min(0)) / 2
    q = s - c; r = np.array([np.max(q @ [math.cos(t), math.sin(t)]) for t in a])            # support function: cloth never dips into hollows
    if y > ELB - .02: k = min(1, (y - ELB + .02) / .2); r = r * (1 - k) + .054 * k; c = c * (1 - k)
    return c, r
cy = np.linspace(.0, TOP, 26); cs = [prof(v) for v in cy]
def at(y): i = np.clip((y - cy[0]) / (cy[1] - cy[0]), 0, len(cy) - 1.001); j = int(i); f = i - j; return cs[j][0] * (1 - f) + cs[j + 1][0] * f, cs[j][1] * (1 - f) + cs[j + 1][1] * f
ang = np.linspace(0, 2 * math.pi, N, endpoint=False); dirs = np.stack([np.cos(ang), np.sin(ang)], 1)
def tube(ys, ease, src): return np.concatenate([np.insert(at(s)[0] + dirs * (at(s)[1] + e)[:, None], 1, y, axis=1) for y, e, s in zip(ys, ease, src)])
def quads(m): i = np.arange(m - 1)[:, None] * N + np.arange(N); j = np.arange(m - 1)[:, None] * N + (np.arange(N) + 1) % N; return np.stack([i, j, j + N, i + N], -1).reshape(-1, 4)
bpy.ops.wm.read_factory_settings(use_empty=True); sc = bpy.context.scene
def obj(n, v, f): m = bpy.data.meshes.new(n); m.from_pydata([(a[0], a[2], a[1]) for a in v], [], f.tolist()); o = bpy.data.objects.new(n, m); sc.collection.objects.link(o); return o
# the arm it lies on, carried on straight past the wrist so that nothing catches on the hand
ys = np.linspace(-.16, TOP + .02, 60); arm = obj('arm', tube(ys, np.zeros(60), np.maximum(ys, .012)), quads(60)); arm.modifiers.new('c', 'COLLISION'); arm.collision.thickness_outer = .0015; arm.collision.cloth_friction = 6
# EXTRA: this much more cloth than arm
ys = np.linspace(.014 - EXTRA, TOP, M); u = np.linspace(0, 1, M); ease = .0065 + .0075 * np.sin(np.clip(u * 1.15, 0, 1) * math.pi) ** .7
ease[:4] = .0032; ease[4:9] = np.linspace(.0032, ease[9], 5)
rng = np.random.default_rng(5); v = tube(ys, ease, np.maximum(ys, .012))
f1 = np.sin(ang[None, :] * 2 + u[:, None] * 9 + 1.3) * np.sin(u[:, None] * 47 + np.sin(ang)[None] * 2.1) * .0016 * np.clip((u[:, None] - .1) * 8, 0, 1); v[:, [0, 2]] += (dirs[None] * f1[..., None]).reshape(-1, 2)
cl = obj('cloth', v, quads(M))
ul = cl.data.uv_layers.new(name='weave'); circ = .27; step = (TOP + EXTRA) / (M - 1)      # the weave, in metres of cloth
for p_ in cl.data.polygons:
    k0 = [cl.data.loops[l].vertex_index for l in p_.loop_indices]; seam = max(i % N for i in k0) == N - 1 and min(i % N for i in k0) == 0
    for l, i in zip(p_.loop_indices, k0): ul.data[l].uv = ((N if seam and i % N == 0 else i % N) / N * circ, (i // N) * step)
g = cl.vertex_groups.new(name='pin'); g.add(list(range(0, 4 * N)), 1, 'REPLACE'); g.add(list(range((M - 3) * N, M * N)), 1, 'REPLACE')
cl.shape_key_add(name='b'); k = cl.shape_key_add(name='up')
for i in range(4 * N): k.data[i].co.z += EXTRA
k.value = 0; k.keyframe_insert('value', frame=1); k.value = 1; k.keyframe_insert('value', frame=46)
c = cl.modifiers.new('cloth', 'CLOTH'); s = c.settings; s.quality = 7; s.mass = .25; s.tension_stiffness = 40; s.compression_stiffness = 40; s.shear_stiffness = 12; s.bending_stiffness = BEND; s.bending_damping = 2; s.tension_damping = 12; s.compression_damping = 12; s.air_damping = 3; s.vertex_group_mass = 'pin'; s.pin_stiffness = 1
s.effector_weights.gravity = .25; c.collision_settings.distance_min = .0015; c.collision_settings.collision_quality = 3; c.collision_settings.use_self_collision = True; c.collision_settings.self_distance_min = .003
sc.frame_start = 1; sc.frame_end = 62; c.point_cache.frame_start = 1; c.point_cache.frame_end = 62
import time; t0 = time.time()
for fr in range(1, 63): sc.frame_set(fr)
print('SIM %.0fs' % (time.time() - t0))
sm = cl.modifiers.new('sm', 'SMOOTH'); sm.iterations = 3; sm.factor = .4; ss = cl.modifiers.new('ss', 'SUBSURF'); ss.levels = 1; ss.render_levels = 1
ev = cl.evaluated_get(bpy.context.evaluated_depsgraph_get()); q = np.array([w.co for w in ev.data.vertices])[:, [0, 2, 1]]
FQ = np.array([list(f.vertices) for f in ev.data.polygons]); LU = np.array([[ev.data.uv_layers[0].data[l].uv[:] for l in f.loop_indices] for f in ev.data.polygons]); np.savez(d + '/sleeve%s.npz' % tag, P=q, F=FQ, UV=LU, N=N, M=M)
if 'x' in tag: sys.exit()
arm.hide_render = False; sc.frame_set(62)
for o in (cl, arm): o.data.polygons.foreach_set('use_smooth', [True] * len(o.data.polygons))
m = bpy.data.materials.new('m'); m.use_nodes = True; m.node_tree.nodes['Principled BSDF'].inputs['Base Color'].default_value = (.12, .16, .22, 1); cl.data.materials.append(m); cl.rotation_euler = (0, 0, 0)
from mathutils import Matrix
for i in range(1, 3):
    o = cl.copy(); 
    me = bpy.data.meshes.new_from_object(ev); me.polygons.foreach_set('use_smooth', [True] * len(me.polygons)); me.materials.append(m); o = bpy.data.objects.new('v%d' % i, me); sc.collection.objects.link(o); o.matrix_world = Matrix.Translation((i * .2, 0, 0)) @ Matrix.Rotation(i * 2.1, 4, 'Z')
sc.render.engine = 'CYCLES'; sc.cycles.samples = 12; sc.cycles.use_denoising = True; sc.view_settings.view_transform = 'Standard'; w = bpy.data.worlds.new('w'); sc.world = w; w.use_nodes = True; w.node_tree.nodes['Background'].inputs[1].default_value = .6
l = bpy.data.objects.new('s', bpy.data.lights.new('s', 'SUN')); l.data.energy = 3; l.rotation_euler = (1.0, 0, -.9); sc.collection.objects.link(l)
cam = bpy.data.objects.new('c', bpy.data.cameras.new('c')); sc.collection.objects.link(cam); sc.camera = cam; cam.data.type = 'ORTHO'; cam.data.ortho_scale = .66; cam.location = (.2, -3, .22); cam.rotation_euler = (math.pi / 2, 0, 0)
sc.render.resolution_x = 1000; sc.render.resolution_y = 900; sc.render.filepath = d + '/sleeve%s.png' % tag; bpy.ops.render.render(write_still=True)
