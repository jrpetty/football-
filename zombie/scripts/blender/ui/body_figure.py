"""The figure in the health window: one of the game's own people as a plain cast, seen as in a mirror, and two soft
masks that say which pixel belongs to which part of the body.
  python body_figure.py <person_rest.npz> <out dir>      -> body.png, body_mask_a.png (head torso armL), _b (armR legL legR)
"""
import sys, bpy, numpy as np, math
src, out = sys.argv[1], sys.argv[2]
z = np.load(src, allow_pickle=True); P, G = z["P"], z["G"]; tri = z["lv"][z["T"]].reshape(-1, 3); N = z["N"]; loops = z["T"]
bpy.ops.wm.read_factory_settings(use_empty=True)
sc = bpy.context.scene
# game space: x left, y up, z ahead -> blender x, -z, y ; mirrored in x so that the left hand is on the left
V = np.stack([-P[:, 0], -P[:, 2], P[:, 1]], 1); tri = tri[:, ::-1]
me = bpy.data.meshes.new("b"); me.from_pydata(V.tolist(), [], tri.tolist()); me.update()
ln = N[loops].reshape(-1, 3, 3)[:, ::-1].reshape(-1, 3); ln = np.stack([-ln[:, 0], -ln[:, 2], ln[:, 1]], 1)
for p in me.polygons: p.use_smooth = True
me.normals_split_custom_set(ln.tolist())
ob = bpy.data.objects.new("b", me); sc.collection.objects.link(ob)
W = G / np.maximum(G.sum(1, keepdims=True), 1e-6)
part = {"a": [[3, 4], [0, 1, 2, 17], [5, 6, 7]], "b": [[8, 9, 10], [11, 12, 13], [14, 15, 16]]}
for k, rows in part.items():
    at = me.color_attributes.new("m" + k, "FLOAT_COLOR", "POINT")
    c = np.ones((len(P), 4), np.float32)
    for i, r in enumerate(rows): c[:, i] = W[:, r].sum(1)
    at.data.foreach_set("color", c.ravel())
def mat(name, build):
    m = bpy.data.materials.new(name); m.use_nodes = True; nt = m.node_tree; nt.nodes.clear(); o = nt.nodes.new("ShaderNodeOutputMaterial"); build(nt, o); return m
def clay(nt, o):
    b = nt.nodes.new("ShaderNodeBsdfPrincipled"); b.inputs["Base Color"].default_value = (.42, .42, .41, 1); b.inputs["Roughness"].default_value = .62
    ao = nt.nodes.new("ShaderNodeAmbientOcclusion"); ao.inputs["Distance"].default_value = .06; ao.inputs["Color"].default_value = (.46, .46, .45, 1)
    nt.links.new(ao.outputs["Color"], b.inputs["Base Color"]); nt.links.new(b.outputs[0], o.inputs[0])
def ids(k):
    def f(nt, o):
        a = nt.nodes.new("ShaderNodeVertexColor"); a.layer_name = "m" + k; e = nt.nodes.new("ShaderNodeEmission")
        nt.links.new(a.outputs[0], e.inputs[0]); nt.links.new(e.outputs[0], o.inputs[0])
    return f
cam = bpy.data.objects.new("c", bpy.data.cameras.new("c")); sc.collection.objects.link(cam); sc.camera = cam
cam.data.type = "ORTHO"; cam.data.ortho_scale = 1.86; cam.location = (0, -4, .885); cam.rotation_euler = (math.pi / 2, 0, 0)
def light(loc, e, size, col):
    l = bpy.data.lights.new("l", "AREA"); l.energy = e; l.size = size; l.color = col; o = bpy.data.objects.new("l", l); sc.collection.objects.link(o)
    o.location = loc; d = np.array([0, 0, 1.0]) - np.array(loc); o.rotation_euler = (math.acos(d[2] / np.linalg.norm(d)) + math.pi, 0, math.atan2(d[1], d[0]) - math.pi / 2) if False else (0, 0, 0)
    t = o.constraints.new("TRACK_TO"); t.target = aim; t.track_axis = "TRACK_NEGATIVE_Z"; t.up_axis = "UP_Y"
aim = bpy.data.objects.new("aim", None); aim.location = (0, 0, 1.0); sc.collection.objects.link(aim)
light((-2.2, -2.4, 2.6), 150, 1.4, (1, .97, .92)); light((2.6, 1.0, 1.8), 210, .7, (.8, .9, 1)); light((-2.2, 1.6, 1.2), 90, .7, (.8, .9, 1)); light((1.5, -3, .4), 24, 2, (1, 1, 1))
sc.render.engine = "CYCLES"; sc.cycles.device = "CPU"; sc.render.threads_mode = "FIXED"; sc.render.threads = 2
sc.render.film_transparent = True; sc.render.resolution_x = 560; sc.render.resolution_y = 1000; sc.render.image_settings.color_mode = "RGBA"
def shot(m, path, n, view):
    me.materials.clear(); me.materials.append(m); sc.cycles.samples = n; sc.cycles.use_denoising = n > 16; sc.view_settings.view_transform = view; sc.render.filepath = path
    bpy.ops.render.render(write_still=True)
shot(mat("clay", clay), out + "/body.png", 48, "Standard")
for k in "ab": shot(mat(k, ids(k)), out + "/body_mask_%s.png" % k, 8, "Raw")
