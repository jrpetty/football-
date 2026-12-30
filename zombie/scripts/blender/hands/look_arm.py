"""Look at hand and sleeve together: python look_arm.py <workdir> <out.png> <sleeve.npz>[,<sleeve.npz>...]"""
import bpy, sys, math, glob, numpy as np
from mathutils import Matrix
sys.argv = sys.argv[:]; d, out, sl = sys.argv[1:4]; sys.path.insert(0, __file__.rsplit('/', 1)[0]); argv = sys.argv; sys.argv = ['x', d, out, 'grip']; import pose_hand as ph; sys.argv = argv
bpy.ops.wm.read_factory_settings(use_empty=True); sc = bpy.context.scene
def mat(n, col, r, alb=None, nm=None):
    m = bpy.data.materials.new(n); m.use_nodes = True; nt = m.node_tree; b = nt.nodes['Principled BSDF']; b.inputs['Base Color'].default_value = (*col, 1); b.inputs['Roughness'].default_value = r
    if alb: i = nt.nodes.new('ShaderNodeTexImage'); i.image = bpy.data.images.load(alb); nt.links.new(i.outputs[0], b.inputs['Base Color'])
    if nm: i = nt.nodes.new('ShaderNodeTexImage'); i.image = bpy.data.images.load(nm); i.image.colorspace_settings.name = 'Non-Color'; q = nt.nodes.new('ShaderNodeNormalMap'); nt.links.new(i.outputs[0], q.inputs[1]); nt.links.new(q.outputs[0], b.inputs['Normal'])
    return m
skin = mat('skin', (.5, .3, .2), .55, glob.glob(d + '/hand_albedo_*.png')[0], glob.glob(d + '/hand_normal_*.png')[0]); cloth = mat('cloth', (.12, .16, .22), .9)
def add(v, f, m, M, uv=None):
    me = bpy.data.meshes.new('m'); me.from_pydata([(a[0], -a[2], -a[1]) for a in v], [], f.tolist()); me.materials.append(m); me.polygons.foreach_set('use_smooth', [True] * len(me.polygons))
    if uv is not None: u = me.uv_layers.new(); u.data.foreach_set('uv', uv.reshape(-1))
    o = bpy.data.objects.new('o', me); sc.collection.objects.link(o); o.matrix_world = M
n = 0; hp = ph.pose(ph.POSES['grip']); KF = (ph.P[ph.F][:, :, 1] < .07).all(1)
for f in sl.split(','):
    z = np.load(f)
    for a in (90, 0, 200):
        M = Matrix.Translation((n * .2, 0, 0)) @ Matrix.Rotation(math.radians(a), 4, 'Z'); add(hp, ph.F[KF], skin, M, ph.UV[KF]); add(z['P'], z['F'], cloth, M); n += 1
sc.render.engine = 'CYCLES'; sc.cycles.samples = 10; sc.cycles.use_denoising = True; sc.view_settings.view_transform = 'Standard'; w = bpy.data.worlds.new('w'); sc.world = w; w.use_nodes = True; w.node_tree.nodes['Background'].inputs[1].default_value = .7
s = bpy.data.objects.new('s', bpy.data.lights.new('s', 'SUN')); s.data.energy = 2.6; s.rotation_euler = (.8, 0, -.8); sc.collection.objects.link(s)
c = bpy.data.objects.new('c', bpy.data.cameras.new('c')); sc.collection.objects.link(c); sc.camera = c; c.data.type = 'ORTHO'; c.data.ortho_scale = .2 * n; c.location = (.1 * (n - 1), -3, -.15); c.rotation_euler = (math.pi / 2, 0, 0)
sc.render.resolution_x = 240 * n; sc.render.resolution_y = 780; sc.render.filepath = out; bpy.ops.render.render(write_still=True)
