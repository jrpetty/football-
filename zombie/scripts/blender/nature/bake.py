"""Orthographic bakes with Cycles: a heap of geometry in, a flat picture of its colour, alpha, normal and openness out."""
import os, sys, math
import numpy as np
import bpy
from mathutils import Matrix, Vector


def reset(samples=16):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    sc = bpy.context.scene
    sc.render.engine = 'CYCLES'; sc.cycles.device = 'CPU'; sc.cycles.samples = samples; sc.cycles.use_denoising = False
    sc.cycles.use_adaptive_sampling = False; sc.cycles.max_bounces = 0; sc.cycles.transparent_max_bounces = 64
    sc.cycles.pixel_filter_type = 'BLACKMAN_HARRIS'; sc.cycles.filter_width = 1.2
    sc.render.film_transparent = True; sc.view_settings.view_transform = 'Raw'
    sc.render.image_settings.file_format = 'PNG'; sc.render.image_settings.color_mode = 'RGBA'; sc.render.image_settings.color_depth = '16'
    sc.render.dither_intensity = 0; sc.render.threads_mode = 'FIXED'; sc.render.threads = int(os.environ.get('THREADS', '3'))
    sc.world = bpy.data.worlds.new('w'); sc.world.use_nodes = True
    return sc


def img(path, data):
    i = bpy.data.images.load(path, check_existing=True); i.colorspace_settings.name = 'Non-Color' if data else 'sRGB'
    return i


def material(name, diff, nor=None, alpha=False, wood=0.0, tint=None):
    """an emission material with three faces, picked by node_group value: 0 colour, 1 normal, 2 openness, 3 wood mask"""
    m = bpy.data.materials.new(name); m.use_nodes = True; nt = m.node_tree; nt.nodes.clear(); N = nt.nodes.new; L = nt.links.new
    out = N('ShaderNodeOutputMaterial'); em = N('ShaderNodeEmission'); em.name = 'EM'
    uv = N('ShaderNodeUVMap'); d = N('ShaderNodeTexImage'); d.image = img(diff, False); d.interpolation = 'Cubic'; L(uv.outputs[0], d.inputs[0])
    col = d.outputs[0]
    if tint:
        mx = N('ShaderNodeMix'); mx.data_type = 'RGBA'; mx.blend_type = 'MULTIPLY'; mx.inputs[0].default_value = 1.0; L(col, mx.inputs[6]); mx.inputs[7].default_value = (*tint, 1); col = mx.outputs[2]
    gm = N('ShaderNodeNewGeometry'); nn = gm.outputs['Normal']
    if nor:
        t = N('ShaderNodeTexImage'); t.image = img(nor, True); L(uv.outputs[0], t.inputs[0]); nm = N('ShaderNodeNormalMap'); nm.inputs[0].default_value = 1.0; L(t.outputs[0], nm.inputs[1]); nn = nm.outputs[0]
    # world normal -> camera space is done afterwards in numpy; here only packed to 0..1
    a = N('ShaderNodeVectorMath'); a.operation = 'MULTIPLY_ADD'; a.inputs[1].default_value = (.5, .5, .5); a.inputs[2].default_value = (.5, .5, .5); L(nn, a.inputs[0])
    ao = N('ShaderNodeAmbientOcclusion'); ao.samples = 3; ao.name = 'AO'; ao.inputs['Distance'].default_value = 0.35
    w = N('ShaderNodeValue'); w.outputs[0].default_value = wood
    m['src'] = {}; src = [col, a.outputs[0], ao.outputs['AO'], w.outputs[0]]
    if alpha:
        tr = N('ShaderNodeBsdfTransparent'); mix = N('ShaderNodeMixShader'); mth = N('ShaderNodeMath'); mth.operation = 'GREATER_THAN'; mth.inputs[1].default_value = 0.35
        L(d.outputs[1], mth.inputs[0]); L(mth.outputs[0], mix.inputs[0]); L(tr.outputs[0], mix.inputs[1]); L(em.outputs[0], mix.inputs[2]); L(mix.outputs[0], out.inputs[0])
    else:
        L(em.outputs[0], out.inputs[0])
    return m, src


MATS = {}


def mat(name, *a, **k):
    MATS[name] = material(name, *a, **k); return MATS[name][0]


def face(i):
    for m, src in MATS.values():
        nt = m.node_tree; e = nt.nodes['EM']
        for l in list(e.inputs[0].links): nt.links.remove(l)
        nt.links.new(src[i], e.inputs[0])


def mesh(name, m, material_, M=None):
    """numpy mesh -> object; M: 4x4 applied first (y-up data is fine: the caller chooses the frame)"""
    P = m['P'].astype(np.float64); N = m['N'].astype(np.float64)
    if M is not None:
        P = P @ M[:3, :3].T + M[:3, 3]; N = N @ M[:3, :3].T
    me = bpy.data.meshes.new(name); nv = len(P); nf = len(m['F'])
    me.vertices.add(nv); me.vertices.foreach_set('co', P.astype(np.float32).ravel())
    me.loops.add(nf * 3); me.loops.foreach_set('vertex_index', m['F'].astype(np.int32).ravel())
    me.polygons.add(nf); me.polygons.foreach_set('loop_start', np.arange(0, nf * 3, 3, dtype=np.int32))
    if 'UV' in m:
        uv = m['UV'][m['F'].ravel()].copy(); uv[:, 1] = 1.0 - uv[:, 1]
        me.uv_layers.new(name='UVMap'); me.uv_layers[0].data.foreach_set('uv', uv.astype(np.float32).ravel())
    me.materials.append(material_); me.update(calc_edges=True); me.validate()
    me.normals_split_custom_set_from_vertices(N / np.maximum(1e-9, np.linalg.norm(N, axis=1, keepdims=True)))
    o = bpy.data.objects.new(name, me); bpy.context.scene.collection.objects.link(o)
    return o


def ortho(eye, look, up, w, h, near=0.01, far=100.0):
    sc = bpy.context.scene
    cam = sc.camera
    if cam is None:
        cam = bpy.data.objects.new('cam', bpy.data.cameras.new('cam')); sc.collection.objects.link(cam); sc.camera = cam
    cam.data.type = 'ORTHO'; cam.data.clip_start = near; cam.data.clip_end = far; cam.data.ortho_scale = max(w, h)
    z = -Vector(look).normalized(); x = Vector(up).cross(z).normalized(); y = z.cross(x)
    R = Matrix((x, y, z)).transposed()
    cam.matrix_world = Matrix.Translation(Vector(eye)) @ R.to_4x4()
    return np.array(R)


def shoot(tmp, px, py):
    sc = bpy.context.scene
    sc.render.resolution_x = px; sc.render.resolution_y = py; sc.render.resolution_percentage = 100
    sc.render.filepath = tmp; bpy.ops.render.render(write_still=True)
    im = bpy.data.images.load(tmp, check_existing=False); im.colorspace_settings.name = 'Non-Color'; im.alpha_mode = 'STRAIGHT'
    a = np.empty(px * py * 4, np.float32); im.pixels.foreach_get(a); bpy.data.images.remove(im)
    return a.reshape(py, px, 4)[::-1]


def picture(tmp, px, py, R, want=(0, 1, 2, 3)):
    """-> dict: rgb linear, a, n (camera space, x right y up z to the viewer), ao, wood"""
    o = {}
    for i in want:
        face(i); bpy.context.scene.cycles.samples = {0: 20, 1: 10, 2: 14, 3: 6}[i]
        p = shoot(tmp, px, py)
        if i == 0: o['rgb'] = p[..., :3]; o['a'] = p[..., 3]
        elif i == 1:
            n = (p[..., :3] * 2 - 1) @ R; o['n'] = n / np.maximum(1e-6, np.linalg.norm(n, axis=2, keepdims=True))
        elif i == 2: o['ao'] = p[..., 0]
        else: o['wood'] = p[..., 0]
    return o


def bleed(c, a, n=64):
    """spread colour outwards into the empty pixels so that mipmaps do not pull in black"""
    c = c.copy(); w = (a > 0.5).astype(np.float32); c = c * w[..., None]
    out = c.copy(); ow = w.copy(); lev = [(c, w)]
    while min(c.shape[:2]) > 1:
        H, W = c.shape[0] // 2 * 2, c.shape[1] // 2 * 2
        c = (c[0:H:2, 0:W:2] + c[1:H:2, 0:W:2] + c[0:H:2, 1:W:2] + c[1:H:2, 1:W:2]); w = (w[0:H:2, 0:W:2] + w[1:H:2, 0:W:2] + w[0:H:2, 1:W:2] + w[1:H:2, 1:W:2])
        s = np.maximum(w, 1e-9); k = np.minimum(w, 1.0); c = c / s[..., None] * k[..., None]; w = k; lev.append((c, w))
    c, w = lev[-1]; f = c / np.maximum(w, 1e-9)[..., None]
    for c, w in lev[-2::-1]:
        u = np.repeat(np.repeat(f, 2, 0), 2, 1); H, W = c.shape[:2]
        u = np.pad(u, ((0, max(0, H - u.shape[0])), (0, max(0, W - u.shape[1])), (0, 0)), mode='edge')[:H, :W]
        m = np.minimum(w, 1.0)[..., None]; f = np.where(m > 0, c / np.maximum(w, 1e-9)[..., None] * m + u * (1 - m), u)
    return f


def srgb(x):
    x = np.clip(x, 0, 1); return np.where(x <= 0.0031308, x * 12.92, 1.055 * np.power(x, 1 / 2.4) - 0.055)


def save(path, rgba):
    from PIL import Image
    a = (np.clip(rgba, 0, 1) * 255 + 0.5).astype(np.uint8)
    Image.fromarray(a, {1: 'L', 3: 'RGB', 4: 'RGBA'}[a.shape[2] if a.ndim == 3 else 1]).save(path)
