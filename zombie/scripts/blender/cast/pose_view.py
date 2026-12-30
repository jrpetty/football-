"""pose_view.py <out.png> <cast dir> <name> [clip:frame,...] : renders a converted body in some of the game's own baked poses."""
import bpy, sys, os, json, math
import numpy as np
from mathutils import Vector
out, d, name = sys.argv[1:4]; clips = (sys.argv[4] if len(sys.argv) > 4 else 'rest,w0/walk:6,w0/attack:10,h0/idle:0').split(',')
D = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../../godot/characters/data/')
M = json.load(open(D + 'body.json')); piv = np.array(M['piv']).reshape(-1, 3)
tex = np.fromfile(D + 'body_clips.bin', np.float32).reshape(M['clipTex']['h'], M['clipTex']['w'], 4)
z = np.load(os.path.join(d, name + '_rest.npz')); P = z['P']; a = z['a']; b = z['b']; w = z['w'][:, None]; T = z['T']; lv = z['lv']; uv = z['uv']
def rot(q, v): u = q[:, :3]; return v + 2 * np.cross(u, np.cross(u, v) + q[:, 3:] * v)
def pose(c):
    if c == 'rest': return P
    r, k = c.split('/'); k, f = k.split(':'); i = M['rigs'][r]['clips'][k]; row = tex[i['y'] + int(f) % i['n'], i['x']:i['x'] + 36].reshape(18, 2, 4)
    Q = row[:, 0]; X = row[:, 1, :3]
    fx, fy = z['fit'][0], z['fit'][1]
    dx = np.zeros((18, 3)); dx[5:8, 0] = fx; dx[8:11, 0] = -fx; dx[11:14, 0] = fy; dx[14:17, 0] = -fy
    for i in range(5, 17): dx[i] = rot(Q[[2 if i < 11 else 0]], dx[[i]])[0]
    s = lambda B: rot(Q[B], P - piv[B]) + X[B] + dx[B]
    return s(a) * (1 - w) + s(b) * w
bpy.ops.wm.read_factory_settings(use_empty=True); sc = bpy.context.scene
sc.render.engine = 'CYCLES'; sc.cycles.samples = 16; sc.cycles.use_denoising = True
W = bpy.data.worlds.new('w'); sc.world = W; W.use_nodes = True; W.node_tree.nodes['Background'].inputs[0].default_value = (.55, .6, .68, 1); W.node_tree.nodes['Background'].inputs[1].default_value = .6
sun = bpy.data.objects.new('s', bpy.data.lights.new('s', 'SUN')); sun.data.energy = 3; sun.rotation_euler = (math.radians(50), 0, math.radians(-35)); sc.collection.objects.link(sun)
m = bpy.data.materials.new('m'); m.use_nodes = True; nt = m.node_tree; bs = nt.nodes['Principled BSDF']; ti = nt.nodes.new('ShaderNodeTexImage'); ti.image = bpy.data.images.load(os.path.join(d, 'tex', name + '_albedo.png')); nt.links.new(ti.outputs[0], bs.inputs['Base Color']); bs.inputs['Roughness'].default_value = .8
F = lv[T].reshape(-1, 3); n = 0
for c in clips:
    for yaw in (0.35, 2.2 if c == 'rest' else 1.57):
        p = pose(c); cy, sy = math.cos(yaw), math.sin(yaw)
        q = np.stack([p[:, 0] * cy + p[:, 2] * sy + n * 1.05, p[:, 0] * sy - p[:, 2] * cy, p[:, 1]], -1)
        me = bpy.data.meshes.new('x'); me.from_pydata(q.tolist(), [], F.tolist()); u = me.uv_layers.new(); u.data.foreach_set('uv', uv[T].ravel()); me.materials.append(m); me.shade_smooth()
        o = bpy.data.objects.new('x', me); sc.collection.objects.link(o); n += 1
cam = bpy.data.objects.new('c', bpy.data.cameras.new('c')); sc.collection.objects.link(cam); sc.camera = cam
cam.data.type = 'ORTHO'; WW = n * 1.05; cam.data.ortho_scale = WW; cam.location = (WW / 2 - .52, -8, .93); cam.rotation_euler = (math.pi / 2, 0, 0)
sc.render.resolution_x = min(1900, 240 * n); sc.render.resolution_y = int(sc.render.resolution_x * 2.0 / WW); sc.render.filepath = out; bpy.ops.render.render(write_still=True)
