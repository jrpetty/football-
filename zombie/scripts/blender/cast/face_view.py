"""face_view.py <out.png> <cast dir> <names,...> : every face straight on with a millimetre grid, to read off eyes and mouth."""
import bpy, sys, os, math
import numpy as np
out, d, names = sys.argv[1:4]; names = names.split(',')
bpy.ops.wm.read_factory_settings(use_empty=True); sc = bpy.context.scene
sc.render.engine = 'CYCLES'; sc.cycles.samples = 12; sc.cycles.use_denoising = True; sc.view_settings.view_transform = 'Standard'
W = bpy.data.worlds.new('w'); sc.world = W; W.use_nodes = True; W.node_tree.nodes['Background'].inputs[0].default_value = (1, 1, 1, 1); W.node_tree.nodes['Background'].inputs[1].default_value = 1.2
w = .24; h = .3
for n, name in enumerate(names):
    z = np.load(os.path.join(d, name + '_rest.npz')); P = z['P']; T = z['T']; lv = z['lv']; uv = z['uv']; F = lv[T].reshape(-1, 3)
    q = np.stack([P[:, 0] + n * w, -P[:, 2], P[:, 1]], -1)
    keep = (P[F][:, :, 1].min(1) > 1.45) & (np.abs(P[F][:, :, 0]).max(1) < .118)
    me = bpy.data.meshes.new('x'); me.from_pydata(q.tolist(), [], F[keep].tolist()); u = me.uv_layers.new(); u.data.foreach_set('uv', uv[T].reshape(-1, 3, 2)[keep].ravel())
    m = bpy.data.materials.new('m'); m.use_nodes = True; nt = m.node_tree; ti = nt.nodes.new('ShaderNodeTexImage'); ti.image = bpy.data.images.load(os.path.join(d, 'tex', name + '_albedo.png')); nt.links.new(ti.outputs[0], nt.nodes['Principled BSDF'].inputs['Base Color']); nt.nodes['Principled BSDF'].inputs['Roughness'].default_value = .9
    me.materials.append(m); me.shade_smooth(); sc.collection.objects.link(bpy.data.objects.new('x', me))
cam = bpy.data.objects.new('c', bpy.data.cameras.new('c')); sc.collection.objects.link(cam); sc.camera = cam
cam.data.type = 'ORTHO'; cam.data.ortho_scale = w * len(names); cam.location = (w * (len(names) - 1) / 2, -4, 1.62); cam.rotation_euler = (math.pi / 2, 0, 0)
R = 330; sc.render.resolution_x = R * len(names); sc.render.resolution_y = int(R * h / w); sc.render.filepath = out; bpy.ops.render.render(write_still=True)
from PIL import Image, ImageDraw
im = Image.open(out).convert('RGB'); D = ImageDraw.Draw(im); s = R / w
for k in range(0, 31):
    y = 1.62 + h / 2 - k * .01; yy = int(k * .01 * s); D.line((0, yy, im.width, yy), fill=(0, 90, 255) if round(y * 100) % 5 == 0 else (90, 170, 230), width=1)
    if round(y * 100) % 5 == 0: D.text((2, yy + 1), '%.2f' % y, fill=(255, 0, 0))
for n in range(len(names)):
    for k in range(-11, 12):
        x = int((n + .5) * R + k * .01 * s); D.line((x, 0, x, im.height), fill=(0, 90, 255) if k % 5 == 0 else (90, 170, 230), width=1)
im.save(out)
