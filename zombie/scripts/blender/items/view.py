"""Look at finished items: contact sheets and the inventory icons, both rendered from the shipped .glb and maps.
  view.py --sheet=NAME [--res=400] [--cols=4] [--open] ids...      a sheet to judge by
  view.py --icons ids...                                            128 px icons into the staging folder
  view.py --iconsheet=NAME ids...                                   the icons at 48 and 128 px on the inventory's grey"""
import bpy, json, math, os, sys
import numpy as np
from mathutils import Vector, Matrix, Euler
from PIL import Image, ImageDraw, ImageFont
SCRATCH = os.environ.get('REKINDLE_SCRATCH', '/tmp/claude-0/s/444904958188/scratchpad'); HERE = os.path.dirname(os.path.abspath(__file__)); GODOT = os.path.normpath(os.path.join(HERE, '..', '..', '..', 'godot'))
STAGE = os.path.join(SCRATCH, 'items', 'stage'); SHEETS = os.path.join(SCRATCH, 'items', 'sheets'); ICONS = os.path.join(STAGE, 'icons'); os.makedirs(ICONS, exist_ok=True); os.makedirs(SHEETS, exist_ok=True); THREADS = int(os.environ.get('THREADS', '2'))
args = [a for a in sys.argv[1:] if not a.startswith('--')]; opt = {a[2:].split('=')[0]: (a.split('=') + [True])[1] for a in sys.argv[1:] if a.startswith('--')}
IDX = json.load(open(os.path.join(STAGE, 'index.json'))) if os.path.exists(os.path.join(STAGE, 'index.json')) else {}


def defs():
    d = {}
    for base, f in ((os.path.join(GODOT, 'assets/tex/obj'), 'materials.json'), (os.path.join(GODOT, 'assets/tex/items'), 'materials.json'), (os.path.join(STAGE, 'tex'), 'materials.json')):
        p = os.path.join(base, f)
        if os.path.exists(p):
            for k, v in json.load(open(p)).items(): d[k] = {**v, '_dir': base}
    return d
DEFS = defs()


def material(name):
    key = 'v_' + name; m = bpy.data.materials.get(key)
    if m: return m
    m = bpy.data.materials.new(key); m.use_nodes = True; nt = m.node_tree; nt.nodes.clear(); out = nt.nodes.new('ShaderNodeOutputMaterial'); b = nt.nodes.new('ShaderNodeBsdfPrincipled'); nt.links.new(b.outputs[0], out.inputs[0]); d = DEFS.get(name, {})
    c = d.get('color', [1, 1, 1]); b.inputs['Base Color'].default_value = (*c, 1); b.inputs['Roughness'].default_value = d.get('rough', 0.6); b.inputs['Metallic'].default_value = d.get('metal', 0.0)
    if 'maps' in d:
        f = lambda k: os.path.join(d['_dir'], f"{d['maps']}_{k}.webp"); uv = nt.nodes.new('ShaderNodeUVMap')
        def img(k, data): n = nt.nodes.new('ShaderNodeTexImage'); n.image = bpy.data.images.load(f(k), check_existing=True); n.image.colorspace_settings.name = 'Non-Color' if data else 'sRGB'; nt.links.new(uv.outputs[0], n.inputs[0]); return n
        a = img('a', False); r = img('r', True); n = img('n', True); s = nt.nodes.new('ShaderNodeSeparateColor'); nt.links.new(r.outputs[0], s.inputs[0]); nm = nt.nodes.new('ShaderNodeNormalMap'); nt.links.new(n.outputs[0], nm.inputs[1])
        mx = nt.nodes.new('ShaderNodeMix'); mx.data_type = 'RGBA'; mx.blend_type = 'MULTIPLY'; mx.inputs[0].default_value = 0.45; g = nt.nodes.new('ShaderNodeCombineColor'); [nt.links.new(s.outputs[0], g.inputs[i]) for i in range(3)]; nt.links.new(a.outputs[0], mx.inputs[6]); nt.links.new(g.outputs[0], mx.inputs[7])
        nt.links.new(mx.outputs[2], b.inputs['Base Color']); nt.links.new(nm.outputs[0], b.inputs['Normal'])
        if 'rough' not in d: nt.links.new(s.outputs[1], b.inputs['Roughness'])
        if 'metal' not in d: nt.links.new(s.outputs[2], b.inputs['Metallic'])
        if d.get('alpha') in ('scissor', 'blend'): nt.links.new(a.outputs[1], b.inputs['Alpha'])
        if 'emission' in d: b.inputs['Emission Color'].default_value = (*d['emission'], 1); b.inputs['Emission Strength'].default_value = d.get('energy', 1.0)
    if d.get('clearcoat'): b.inputs['Coat Weight'].default_value = d['clearcoat']; b.inputs['Coat Roughness'].default_value = d.get('coat_rough', 0.2)
    if d.get('alpha') == 'blend' and not d.get('maps'):                              # what glass.gdshader does: clear face on, tinted at the rim, highlights on top
        p = d.get('params', {}); lw = nt.nodes.new('ShaderNodeLayerWeight'); lw.inputs[0].default_value = 0.5; pw = nt.nodes.new('ShaderNodeMath'); pw.operation = 'POWER'; pw.inputs[1].default_value = 2.4; nt.links.new(lw.outputs[1], pw.inputs[0])
        mr = nt.nodes.new('ShaderNodeMapRange'); mr.inputs[3].default_value = p.get('body', d.get('opacity', 0.2)); mr.inputs[4].default_value = p.get('rim', 0.7); nt.links.new(pw.outputs[0], mr.inputs[0]); tr = nt.nodes.new('ShaderNodeBsdfTransparent'); df = nt.nodes.new('ShaderNodeBsdfDiffuse'); df.inputs[0].default_value = (*p.get('tint', c), 1)
        x = nt.nodes.new('ShaderNodeMixShader'); nt.links.new(mr.outputs[0], x.inputs[0]); nt.links.new(tr.outputs[0], x.inputs[1]); nt.links.new(df.outputs[0], x.inputs[2]); gl = nt.nodes.new('ShaderNodeBsdfGlossy'); gl.inputs['Roughness'].default_value = p.get('rough', 0.06); fr = nt.nodes.new('ShaderNodeFresnel'); fr.inputs[0].default_value = 1.45
        y = nt.nodes.new('ShaderNodeMixShader'); nt.links.new(fr.outputs[0], y.inputs[0]); nt.links.new(x.outputs[0], y.inputs[1]); nt.links.new(gl.outputs[0], y.inputs[2]); nt.links.new(y.outputs[0], out.inputs[0])
    return m


def path_of(id):
    p = os.path.join(STAGE, 'models', id + '.glb')
    if os.path.exists(p): return p
    u = IDX.get(id, {}).get('use')
    for q in ([os.path.join(GODOT, 'assets/models', u + '.glb')] if u else []) + [os.path.join(GODOT, 'assets/models/items', id + '.glb')]:
        if os.path.exists(q): return q


def load(id):
    before = set(bpy.data.objects); bpy.ops.import_scene.gltf(filepath=path_of(id)); new = [o for o in bpy.data.objects if o not in before]; ob = []
    for o in new:
        if o.type != 'MESH': continue
        for i, m in enumerate(o.data.materials): o.data.materials[i] = material(m.name.split('.')[0])
        ob.append(o)
    bpy.context.view_layer.update(); return new, ob


def pts(ob):
    P = []
    for o in ob: a = np.empty(len(o.data.vertices) * 3, np.float32); o.data.vertices.foreach_get('co', a); m = np.array(o.matrix_world); P.append(a.reshape(-1, 3) @ m[:3, :3].T + m[:3, 3])
    return np.concatenate(P)


def studio(film):
    sc = bpy.context.scene; sc.render.engine = 'CYCLES'; sc.render.threads_mode = 'FIXED'; sc.render.threads = THREADS; sc.cycles.use_denoising = True; sc.cycles.max_bounces = 4; sc.cycles.transparent_max_bounces = 12; sc.render.film_transparent = film; sc.view_settings.view_transform = 'Standard'
    w = bpy.data.worlds.new('w'); sc.world = w; w.use_nodes = True; nt = w.node_tree; nt.nodes.clear(); ow = nt.nodes.new('ShaderNodeOutputWorld'); bg = nt.nodes.new('ShaderNodeBackground'); nt.links.new(bg.outputs[0], ow.inputs[0]); tc = nt.nodes.new('ShaderNodeTexCoord'); sx = nt.nodes.new('ShaderNodeSeparateXYZ'); nt.links.new(tc.outputs[0], sx.inputs[0]); r = nt.nodes.new('ShaderNodeValToRGB'); mr = nt.nodes.new('ShaderNodeMapRange'); mr.inputs[1].default_value = -1; nt.links.new(sx.outputs[2], mr.inputs[0]); nt.links.new(mr.outputs[0], r.inputs[0])
    e = r.color_ramp.elements; e[0].color = (0.10, 0.09, 0.08, 1); e[0].position = 0.40; e[1].color = (0.62, 0.66, 0.72, 1); e[1].position = 0.75; nt.links.new(r.outputs[0], bg.inputs[0]); bg.inputs[1].default_value = 0.75


def lights(c, r, view):
    """key from the upper left of the picture, a thin rim from behind on the right"""
    f = -view; right = f.cross(Vector((0, 0, 1))).normalized(); up = right.cross(f).normalized(); out = []
    for name, d, e, size in (('key', (-right * 0.9 + up * 1.15 + view * 0.9), 30, 1.6), ('fill', (right * 1.2 + up * 0.1 + view * 1.0), 5, 2.4), ('rim', (right * 1.0 + up * 0.9 - view * 1.1), 34, 0.9)):
        l = bpy.data.lights.new(name, 'AREA'); l.energy = e * (r * 3) ** 2; l.size = size * r; l.color = (1.0, 0.95, 0.88) if name == 'key' else (0.86, 0.92, 1.0); o = bpy.data.objects.new(name, l); bpy.context.scene.collection.objects.link(o); o.location = c + d.normalized() * r * 4.2; o.rotation_euler = (c - o.location).to_track_quat('-Z', 'Y').to_euler(); out.append(o)
    return out


def shoot(id, res, spp, film, path, az=None, el=None, roll=None, dist=1.0, floor=False, opened=False, zoom=None, posed=None):
    bpy.ops.wm.read_factory_settings(use_empty=True); studio(film); sc = bpy.context.scene; new, ob = load(id); ic = IDX.get(id, {}).get('_icon', {})
    az = ic.get('az', -28) if az is None else az; el = ic.get('el', 24) if el is None else el; roll = ic.get('roll', 0) if roll is None else roll
    if opened:
        for o in new:
            if o.name.startswith('lid'): o.rotation_mode = 'XYZ'; o.rotation_euler = (math.radians(-100), 0, 0) if opened == 'hinge' else o.rotation_euler
        bpy.context.view_layer.update()
    if ic.get('pose') and (film if posed is None else posed):                          # a trap is shown set: node -> (place or None, turn in degrees)
        mv = {}
        for o in new: k_ = o.name.split('.')[0]; mv[k_] = o
        for k_, (at_, rt_) in ic['pose'].items():
            o = mv[k_]; o.rotation_mode = 'XYZ'; o.rotation_euler = [math.radians(q) for q in rt_]; o.location = at_ if at_ else o.location
        bpy.context.view_layer.update()
    if film and ic.get('short'):                                                       # long thin things: their middle drawn shorter than it is
        a_, b_, k_ = ic['short']; w_ = b_ - a_
        for o in ob:
            m_ = o.matrix_world.copy(); i_ = m_.inverted()
            for v in o.data.vertices: q = m_ @ v.co; q.x = q.x if q.x < a_ else a_ + (q.x - a_) * k_ if q.x < b_ else q.x - w_ * (1 - k_); v.co = i_ @ q
            o.data.update()
    if ic.get('turn'):
        t = Euler([math.radians(x) for x in ic['turn']]).to_matrix().to_4x4()
        for o in new:
            if o.parent is None: o.matrix_world = t @ o.matrix_world
        bpy.context.view_layer.update()
    P = pts(ob); lo, hi = Vector(P.min(0)), Vector(P.max(0)); c = (lo + hi) / 2; r = max((hi - lo).length / 2, 1e-4); a, e = math.radians(az), math.radians(el); view = Vector((math.sin(a) * math.cos(e), -math.cos(a) * math.cos(e), math.sin(e)))
    cam = bpy.data.objects.new('cam', bpy.data.cameras.new('cam')); sc.collection.objects.link(cam); sc.camera = cam; cam.data.lens = 85; D = r * 6.2; cam.location = c + view * D; q = (-view).to_track_quat('-Z', 'Y'); cam.rotation_euler = (q.to_matrix() @ Euler((0, 0, math.radians(roll))).to_matrix()).to_euler(); cam.data.clip_start = r * 0.1; cam.data.clip_end = r * 60
    # fill the frame: move and scale the picture to the item's own outline
    bpy.context.view_layer.update(); M = np.array(cam.matrix_world.inverted()); Q = P @ M[:3, :3].T + M[:3, 3]; s = cam.data.lens / cam.data.sensor_width; x = Q[:, 0] / -Q[:, 2] * s; y = Q[:, 1] / -Q[:, 2] * s; w = max(x.max() - x.min(), y.max() - y.min()) * (1.05 if film else 1.22) / (zoom or ic.get('zoom', 1.0)); cam.data.lens /= w; cam.data.shift_x = (x.max() + x.min()) / 2 / w; cam.data.shift_y = (y.max() + y.min()) / 2 / w
    lights(c, r, view)
    if floor:
        f = bpy.data.objects.new('fl', bpy.data.meshes.new('fl')); sc.collection.objects.link(f); k = r * 40; f.data.from_pydata([(-k, -k, lo.z - 0.0002), (k, -k, lo.z - 0.0002), (k, k, lo.z - 0.0002), (-k, k, lo.z - 0.0002)], [], [(0, 1, 2, 3)]); m = bpy.data.materials.new('fl'); m.use_nodes = True; b = m.node_tree.nodes.get('Principled BSDF') or m.node_tree.nodes.new('ShaderNodeBsdfPrincipled'); o_ = m.node_tree.nodes.get('Material Output') or m.node_tree.nodes.new('ShaderNodeOutputMaterial'); m.node_tree.links.new(b.outputs[0], o_.inputs[0]); b.inputs['Base Color'].default_value = (0.13, 0.105, 0.085, 1); b.inputs['Roughness'].default_value = 0.55; f.data.materials.append(m)
    sc.render.resolution_x = sc.render.resolution_y = res; sc.cycles.samples = spp; sc.render.image_settings.file_format = 'PNG'; sc.render.image_settings.color_mode = 'RGBA' if film else 'RGB'; sc.render.filepath = path; bpy.ops.render.render(write_still=True); return Image.open(path)


DARK = 0.34
def icon(id):
    im = shoot(id, 512, 24, True, os.path.join(STAGE, '_i.png')).convert('RGBA'); a = np.asarray(im, np.float32) / 255; al = a[..., 3:4]; c = a[..., :3]
    c = np.clip(c, 0, 1); l_ = float((c @ np.array([0.2126, 0.7152, 0.0722], np.float32) * al[..., 0]).sum() / max(al.sum(), 1))          # dark things are exposed a little longer, or they vanish in a dark slot
    if l_ < DARK: c = c ** max(0.66, math.log(DARK) / math.log(max(l_, 1e-3)))
    im = Image.fromarray((np.dstack([c, al]) * 255 + 0.5).astype(np.uint8), 'RGBA'); b = im.getchannel('A').point(lambda v: 255 if v > 10 else 0).getbbox(); im = im.crop(b)
    p = np.asarray(im, np.float32); p[..., :3] *= p[..., 3:4] / 255; im = Image.fromarray(p.round().astype(np.uint8), 'RGBA'); k = 122 / max(im.size); im = im.resize((max(1, round(im.width * k)), max(1, round(im.height * k))), Image.LANCZOS); p = np.asarray(im, np.float32).copy(); q = np.maximum(p[..., 3:4], 1) / 255; p[..., :3] = np.clip(p[..., :3] / q, 0, 255); im = Image.fromarray(p.astype(np.uint8), 'RGBA')
    o = Image.new('RGBA', (128, 128), (0, 0, 0, 0)); o.paste(im, ((128 - im.width) // 2, (128 - im.height) // 2)); f = os.path.join(ICONS, id + '.png'); o.save(f + '.part', 'PNG', optimize=True); os.replace(f + '.part', f)


if __name__ == '__main__':
    F_ = ImageFont.load_default(13)
    if 'all' in opt: args = list(IDX)
    if 'icons' in opt:
        for a in args: icon(a)
    elif 'iconsheet' in opt:
        n = 14; W = 64; H = 66; k = (len(args) + n - 1) // n; im = Image.new('RGB', (n * W, k * H), (38, 37, 34)); d = ImageDraw.Draw(im)
        for i, a in enumerate(args):
            f = os.path.join(ICONS, a + '.png')
            if not os.path.exists(f): continue
            q = Image.open(f).resize((48, 48), Image.LANCZOS); x, y = i % n * W + 8, i // n * H + 3; d.rectangle((x - 4, y - 1, x + 52, y + 50), fill=(52, 50, 46)); im.paste(q, (x, y), q); d.text((x - 6, y + 51), a[:11], font=ImageFont.load_default(9), fill=(150, 145, 130))
        im = im.resize((im.width * 2, im.height * 2), Image.NEAREST) if opt.get('x2') else im; im.save(os.path.join(SHEETS, str(opt['iconsheet']) + '.png'))
    else:
        R_ = int(opt.get('res', 400)); n = int(opt.get('cols', 4)); ims = []
        for a in args:
            id, *mod = a.split('@'); kw = {}
            for m in mod:
                if m == 'open': kw['opened'] = 'hinge'
                elif m == 'set': kw['posed'] = True
                elif m.startswith('az'): kw['az'] = float(m[2:])
                elif m.startswith('el'): kw['el'] = float(m[2:])
                elif m.startswith('z'): kw['zoom'] = float(m[1:])
            if path_of(id) is None: print('no model', id); continue
            im = shoot(id, R_, int(opt.get('spp', 10)), False, os.path.join(STAGE, '_s.png'), floor=True, **kw).convert('RGB').copy(); ImageDraw.Draw(im).text((5, 4), f"{a} {IDX.get(id, {}).get('tris', '')}", font=F_, fill=(255, 220, 120)); ims.append(im)
        im = Image.new('RGB', (R_ * min(n, len(ims)), R_ * ((len(ims) + n - 1) // n)))
        for i, q in enumerate(ims): im.paste(q, (R_ * (i % n), R_ * (i // n)))
        im.save(os.path.join(SHEETS, str(opt.get('sheet', 'sheet')) + '.jpg'), quality=90)
