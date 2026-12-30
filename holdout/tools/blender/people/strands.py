"""The hair atlas: eight locks of real strands, rendered in Cycles.
hairA  r light and shade within the lock, g each strand's own tone,
       b which way the strand's surface leans (half = straight at you), a cover
Columns: 0 1 thick locks, 2 3 looser locks, 4 stray hairs, 5 wavy, 6 curls, 7 beard"""
import bpy, numpy as np
from common import *
bpy.ops.wm.read_factory_settings(use_empty=True)
rs = np.random.RandomState(3); sc = bpy.context.scene; NP = 40; RES = 1024
def lock(k, n, spread, tip, wave=0., freq=3., kink=.0, short=.35, rad=.0045):
    """n strands in column k; the column is 1 wide and 8 tall, root at the top"""
    out = []; ncl = max(3, n // 28); cx = rs.uniform(-spread, spread, ncl); cl = rs.uniform(1 - short, 1, ncl); cp = rs.uniform(0, 6.28, ncl)
    for i in range(n):
        c = rs.randint(ncl); t = np.linspace(0, 1, NP); L = min(1., cl[c] * rs.uniform(.86, 1.06)); x0 = rs.uniform(-spread, spread); d0 = rs.uniform(-1, 1)
        pull = sm(.05, .85, t) * rs.uniform(.65, .97); x = x0 * (1 - pull) + (cx[c] * (1 - t * (1 - tip)) + rs.normal(0, .02)) * pull
        w = wave * sm(0, .3, t); x = x + w * np.sin(t * freq * 6.28 + cp[c] + rs.normal(0, .25)) + kink * np.cumsum(rs.normal(0, 1, NP)) * .02 + rs.normal(0, .03) * t ** 3
        z = d0 * .22 * np.sqrt(np.maximum(0, 1 - (x / (spread + .08)) ** 2)) + w * .8 * np.cos(t * freq * 6.28 + cp[c]); y = 3.96 - t * L * 7.86
        out.append((np.stack([np.clip(x, -.47, .47) + k - 3.5, y, z], 1), rs.rand(), rad * rs.uniform(.75, 1.25)))
    return out
S = lock(0, 560, .40, .5) + lock(1, 480, .38, .35, short=.5) + lock(2, 250, .38, .75, short=.55) + lock(3, 170, .40, .9, short=.6) + lock(4, 34, .36, 1., short=.6, rad=.0038) \
  + lock(5, 380, .30, .6, wave=.10, freq=2.6, short=.4) + lock(6, 300, .18, .8, wave=.21, freq=6.5, short=.3) + lock(7, 260, .38, .9, kink=.5, short=.75, rad=.0062)
cu = bpy.data.hair_curves.new('h'); cu.add_curves([NP] * len(S)); P = np.concatenate([s[0] for s in S]).astype(np.float32)
cu.attributes['position'].data.foreach_set('vector', P.ravel())
t = np.tile(np.linspace(0, 1, NP), len(S)); r = np.repeat([s[2] for s in S], NP) * (1 - .75 * sm(.55, 1, t)); a = cu.attributes.get('radius') or cu.attributes.new('radius', 'FLOAT', 'POINT'); a.data.foreach_set('value', r.astype(np.float32))
a = cu.attributes.new('tone', 'FLOAT', 'CURVE'); a.data.foreach_set('value', np.array([s[1] for s in S], np.float32))
ob = bpy.data.objects.new('h', cu); sc.collection.objects.link(ob)
ca = bpy.data.objects.new('c', bpy.data.cameras.new('c')); ca.data.type = 'ORTHO'; ca.data.ortho_scale = 8; ca.location = (0, 0, 5); sc.collection.objects.link(ca); sc.camera = ca
sc.render.engine = 'CYCLES'; sc.render.film_transparent = True; sc.render.resolution_x = sc.render.resolution_y = RES; sc.render.threads_mode = 'FIXED'; sc.render.threads = 2; sc.view_settings.view_transform = 'Raw'; sc.render.image_settings.file_format = 'OPEN_EXR'; sc.render.image_settings.color_mode = 'RGBA'; sc.cycles_curves.shape = 'THICK'
def shot(kind, samples):
    m = bpy.data.materials.new(kind); m.use_nodes = True; nt = m.node_tree; nt.nodes.clear(); o = nt.nodes.new('ShaderNodeOutputMaterial'); cu.materials.clear(); cu.materials.append(m)
    if kind == 'data':
        e = nt.nodes.new('ShaderNodeEmission'); at = nt.nodes.new('ShaderNodeAttribute'); at.attribute_name = 'tone'; ge = nt.nodes.new('ShaderNodeNewGeometry'); s = nt.nodes.new('ShaderNodeSeparateXYZ'); nt.links.new(ge.outputs['Normal'], s.inputs[0])
        mp = nt.nodes.new('ShaderNodeMath'); mp.operation = 'MULTIPLY_ADD'; mp.inputs[1].default_value = .5; mp.inputs[2].default_value = .5; nt.links.new(s.outputs['X'], mp.inputs[0])
        cb = nt.nodes.new('ShaderNodeCombineXYZ'); nt.links.new(at.outputs['Fac'], cb.inputs[0]); nt.links.new(mp.outputs[0], cb.inputs[1]); cb.inputs[2].default_value = 1; nt.links.new(cb.outputs[0], e.inputs['Color']); nt.links.new(e.outputs[0], o.inputs['Surface'])
    else:
        d = nt.nodes.new('ShaderNodeBsdfDiffuse'); d.inputs['Color'].default_value = (.8, .8, .8, 1); nt.links.new(d.outputs[0], o.inputs['Surface'])
        w = bpy.data.worlds.new('w'); sc.world = w; w.use_nodes = True; w.node_tree.nodes['Background'].inputs[0].default_value = (1, 1, 1, 1)
    sc.cycles.samples = samples; f = f'{OUT}/st_{kind}.exr'; sc.render.filepath = f; bpy.ops.render.render(write_still=True); i = bpy.data.images.load(f); i.colorspace_settings.name = 'Non-Color'; return np.array(i.pixels[:], np.float32).reshape(RES, RES, 4)[::-1]
D = shot('data', 32); A = shot('lit', 40)
al = D[..., 3:]; un = np.maximum(al, 1e-3); tone, lean, lit = D[..., :1] / un, D[..., 1:2] / un, A[..., :1] / np.maximum(A[..., 3:], 1e-3)
im = np.concatenate([np.clip(lit / np.percentile(lit[al > .5], 92), 0, 1), tone, lean], -1) * (al > .02); im = dilate(np.ascontiguousarray(im, np.float32), (al[..., 0] > .02).astype(np.uint8), 24)
a = Image = None
from PIL import Image
x = np.concatenate([im, np.clip(al * 1.15, 0, 1)], -1); Image.fromarray((np.clip(x, 0, 1) * 255 + .5).astype(np.uint8)).save(ART + '/hairA.webp', quality=80, alpha_quality=70, method=6, exact=True)
print('hairA', os.path.getsize(ART + '/hairA.webp') // 1024, 'KB; cover by column', [round(float(al[:, k * 128:k * 128 + 128].mean()), 2) for k in range(8)])
Image.fromarray((np.concatenate([x[..., :1] * x[..., 3:], x[..., 1:2] * x[..., 3:], x[..., 3:]], 1).repeat(3, 2).clip(0, 1) * 255).astype(np.uint8)).save(OUT + '/st.jpg')
