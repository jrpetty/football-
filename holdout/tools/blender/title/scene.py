"""The title picture: people on the wall at dusk, the dead coming out of the fog.
  python scene.py CASTDIR OUTDIR LAYER [width] [samples]      LAYER: front | back
CASTDIR is what export.cjs wrote. Writes OUTDIR/LAYER.npz (rgba, depth)."""
import bpy, sys, json, base64, os, math, random, time
import numpy as np
from mathutils import Vector
CAST, OUT, LAYER = sys.argv[1:4]; W = int(sys.argv[4]) if len(sys.argv) > 4 else 960; SPP = int(sys.argv[5]) if len(sys.argv) > 5 else 48
H = W * 9 // 16; os.makedirs(OUT, exist_ok=True); T0 = time.time()
ART = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../../src/art/people'))
bpy.ops.wm.read_factory_settings(use_empty=True); S = bpy.context.scene; D = bpy.data
MATS = json.load(open(CAST + '/mats.json')); arr = lambda s, t=np.float32: np.frombuffer(base64.b64decode(s), t)
CLOTH = {'cloth', 'clothDS', 'plaid', 'camo', 'denim', 'leather', 'knit'}
def image(path, srgb, flip=False):
    key = path + str(srgb)
    if key in D.images: return D.images[key]
    im = D.images.load(path); im.name = key; im.colorspace_settings.name = 'sRGB' if srgb else 'Non-Color'
    if flip: a = np.empty(im.size[0] * im.size[1] * 4, np.float32); im.pixels.foreach_get(a); im.pixels.foreach_set(a.reshape(im.size[1], im.size[0], 4)[::-1].ravel()); im.update()
    return im
class N:
    """a small wrapper to lay out shader nodes"""
    def __init__(s, name):
        s.m = D.materials.new(name); s.m.use_nodes = True; s.t = s.m.node_tree; s.t.nodes.clear(); s.out = s.t.nodes.new('ShaderNodeOutputMaterial')
    def n(s, kind, **k):
        q = s.t.nodes.new('ShaderNode' + kind)
        for a, v in k.items():
            if a.startswith('i_'): q.inputs[int(a[2:]) if a[2:].isdigit() else a[2:].replace('_', ' ')].default_value = v
            else: setattr(q, a, v)
        return q
    def l(s, a, b): s.t.links.new(a, b)
    def tex(s, im, uv='uv', scale=1):
        u = s.n('UVMap', uv_map=uv); t = s.n('TexImage', image=im); s.l(u.outputs[0], t.inputs[0]); return t
    def mul(s, a, b, f=1.): q = s.n('Mix', data_type='RGBA', blend_type='MULTIPLY'); q.inputs[0].default_value = f; s.l(a, q.inputs[6]); s.l(b, q.inputs[7]); return q.outputs[2]
made = {}
def material(key, d, body):
    k = (key, body)
    if k in made: return made[k]
    n = N(key + ('_body' if body else '')); b = n.n('BsdfPrincipled'); n.l(b.outputs[0], n.out.inputs[0]); made[k] = n.m
    vc = n.n('VertexColor', layer_name='col'); col = vc.outputs[0]; t = MATS.get(key); c = (d['color'] or [1, 1, 1])
    b.inputs['Roughness'].default_value = d['rough']; b.inputs['Metallic'].default_value = d['metal']; b.inputs['Specular IOR Level'].default_value = .35
    if c != [1, 1, 1]: r = n.n('RGB'); r.outputs[0].default_value = (*c, 1); col = n.mul(col, r.outputs[0])
    if t and t.get('map') and os.path.exists(f'{CAST}/{key}_map.png'):
        m = n.tex(image(f'{CAST}/{key}_map.png', True, not t['map']['up'])); col = n.mul(col, m.outputs[0])
        if d['alpha']: n.l(m.outputs[1], b.inputs['Alpha'])
        if t.get('normal') and not body: nm = n.n('NormalMap', uv_map='uv'); q = n.tex(image(f'{CAST}/{key}_normal.png', False, not t['normal']['up'])); n.l(q.outputs[0], nm.inputs[1]); n.l(nm.outputs[0], b.inputs['Normal'])
    if body and key in CLOTH:
        f = n.tex(image(ART + ('/foldH.webp' if key in ('denim', 'leather') else '/foldS.webp'), False), 'body'); sp = n.n('SeparateColor'); n.l(f.outputs[0], sp.inputs[0]); cm = n.n('CombineColor', i_2=.62); n.l(sp.outputs[0], cm.inputs[0]); n.l(sp.outputs[1], cm.inputs[1])
        nm = n.n('NormalMap', uv_map='body'); n.l(cm.outputs[0], nm.inputs[1]); n.l(nm.outputs[0], b.inputs['Normal']); g = n.n('CombineColor'); [n.l(sp.outputs[2], g.inputs[i]) for i in range(3)]; col = n.mul(col, g.outputs[0], .8); b.inputs['Sheen Weight'].default_value = .25
    if body and key == 'skin':
        f = n.tex(image(ART + '/skinC.webp', True), 'body'); col = n.mul(col, f.outputs[0], .7); g = n.n('Gamma', i_1=.8); n.l(col, g.inputs[0]); col = g.outputs[0]; b.inputs['Subsurface Weight'].default_value = .12; b.inputs['Subsurface Scale'].default_value = .01; b.inputs['Roughness'].default_value = .5
    if key == 'strand':
        f = n.tex(image(ART + '/hairA.webp', False)); n.l(f.outputs[1], b.inputs['Alpha']); b.inputs['Roughness'].default_value = .4
    if d['emissive'] and max(d['emissive']) > 0: b.inputs['Emission Color'].default_value = (*d['emissive'], 1); b.inputs['Emission Strength'].default_value = 5 if 'Red' in key else 1.5
    if d['opacity'] < 1: b.inputs['Alpha'].default_value = d['opacity']
    n.l(col, b.inputs['Base Color']); return n.m
def load(name):
    J = json.load(open(f'{CAST}/{name}.json')); out = []
    for q in J['things'][0]['meshes']:
        p = arr(q['p']).reshape(-1, 3); p = p[:, [0, 2, 1]] * [1, -1, 1]; nor = arr(q['n']).reshape(-1, 3)[:, [0, 2, 1]] * [1, -1, 1]
        uv = arr(q['uv']).reshape(-1, 2) if q['uv'] else np.zeros((len(p), 2), np.float32); c = arr(q['c']).reshape(-1, 3) if q['c'] else np.ones((len(p), 3), np.float32); body = arr(q['b']).reshape(-1, 4)[:, :2] if q['b'] else None
        for part in q['parts']:
            i = arr(part['i'], np.uint32).reshape(-1, 3)
            if not len(i): continue
            groups = [(i, False)]
            if body is not None: on = (body[i][:, :, 0] > 5e-4).all(1); groups = [(i[on], True), (i[~on], False)]
            for t, bo in groups:
                if not len(t): continue
                u, inv = np.unique(t, return_inverse=True); t = inv.reshape(-1, 3).astype(np.int32); me = D.meshes.new(name + part['mat']); me.vertices.add(len(u)); me.vertices.foreach_set('co', p[u].astype(np.float32).ravel()); me.loops.add(t.size); me.loops.foreach_set('vertex_index', t.ravel()); me.polygons.add(len(t)); me.polygons.foreach_set('loop_start', np.arange(0, t.size, 3, dtype=np.int32)); me.polygons.foreach_set('loop_total', np.full(len(t), 3, np.int32))
                l = me.uv_layers.new(name='uv'); l.data.foreach_set('uv', uv[u][t.ravel()].astype(np.float32).ravel())
                if bo: l = me.uv_layers.new(name='body'); l.data.foreach_set('uv', body[u][t.ravel()].astype(np.float32).ravel())
                a = me.color_attributes.new('col', 'FLOAT_COLOR', 'POINT'); a.data.foreach_set('color', np.hstack([c[u], np.ones((len(u), 1), np.float32)]).astype(np.float32).ravel()); me.update(); me.polygons.foreach_set('use_smooth', np.ones(len(t), bool)); me.normals_split_custom_set_from_vertices(nor[u].tolist()); me.materials.append(material(part['mat'], J['mats'][part['mat']], bo)); out.append(me)
    return out
def put(meshes, at, rot=0, s=1.):
    e = D.objects.new('e', None); S.collection.objects.link(e); e.location = at; e.rotation_euler = (0, 0, rot) if not hasattr(rot, '__len__') else rot; e.scale = (s,) * 3
    for m in meshes: o = D.objects.new(m.name, m); o.parent = e; S.collection.objects.link(o)
    return e
def plain(name, col, rough=.8, metal=0, em=None, es=1.):
    n = N(name); b = n.n('BsdfPrincipled'); b.inputs['Base Color'].default_value = (*col, 1); b.inputs['Roughness'].default_value = rough; b.inputs['Metallic'].default_value = metal; n.l(b.outputs[0], n.out.inputs[0])
    if em: b.inputs['Emission Color'].default_value = (*em, 1); b.inputs['Emission Strength'].default_value = es
    return n.m
def surface(name, key, tint, scale, rough=.85, bump=1.):
    # a game texture laid on by world position
    n = N(name); b = n.n('BsdfPrincipled'); t = MATS[key]; co = n.n('TexCoord'); mp = n.n('Mapping'); mp.inputs[3].default_value = (scale,) * 3; n.l(co.outputs[3 if bump > 0 else 0], mp.inputs[0])
    im = n.n('TexImage', image=image(f'{CAST}/{key}_map.png', True, not t['map']['up']), projection='BOX', projection_blend=.3); n.l(mp.outputs[0], im.inputs[0]); r = n.n('RGB'); r.outputs[0].default_value = (*tint, 1); c = n.mul(im.outputs[0], r.outputs[0]); oi = n.n('ObjectInfo'); hs = n.n('HueSaturation'); mr = n.n('MapRange', i_3=.65, i_4=1.25); n.l(oi.outputs['Random'], mr.inputs[0]); n.l(mr.outputs[0], hs.inputs[2]); n.l(c, hs.inputs[4]); n.l(hs.outputs[0], b.inputs['Base Color'])
    bp = n.n('Bump', i_Strength=.6, i_Distance=.02); bw = n.n('RGBToBW'); n.l(im.outputs[0], bw.inputs[0]); n.l(bw.outputs[0], bp.inputs['Height']); n.l(bp.outputs[0], b.inputs['Normal']); b.inputs['Roughness'].default_value = rough; n.l(b.outputs[0], n.out.inputs[0]); return n.m
def box(size, at, rot=(0, 0, 0), mat=None, bevel=.008):
    x, y, z = (v / 2 for v in size); me = D.meshes.new('box'); me.from_pydata([(i * x, j * y, k * z) for i in (-1, 1) for j in (-1, 1) for k in (-1, 1)], [], [(0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)])
    o = D.objects.new('box', me); o.location = at; o.rotation_euler = rot; S.collection.objects.link(o); m = o.modifiers.new('b', 'BEVEL'); m.width = bevel; m.segments = 2; o.data.materials.append(mat); return o
def lamp(kind, at, col, power, size=.3, to=None, **k):
    l = D.lights.new('l', kind); l.color = col; l.energy = power; o = D.objects.new('l', l); S.collection.objects.link(o); o.location = at
    if kind in ('POINT', 'SPOT'): l.shadow_soft_size = size
    if kind == 'AREA': l.size = size
    if kind == 'SUN': l.angle = size
    for a, v in k.items(): setattr(l, a, v)
    if to: o.rotation_euler = (Vector(to) - Vector(at)).to_track_quat('-Z', 'Y').to_euler()
    return o
R = random.Random(7); PI = math.pi; GROUND = -2.05; SUN = (13, 90, 9)
cam = D.objects.new('cam', D.cameras.new('cam')); S.collection.objects.link(cam); S.camera = cam; cam.location = (0, -5.3, 1.95); cam.data.lens = 33; cam.rotation_euler = (Vector((.25, 12, 1.5)) - cam.location).to_track_quat('-Z', 'Y').to_euler(); cam.data.dof.use_dof = True; cam.data.dof.focus_distance = 5.4 if LAYER == 'front' else 24; cam.data.dof.aperture_fstop = 2.8 if LAYER == 'front' else 2.2
# dusk: a low red sun behind the city, a cold sky above
n = S.world = D.worlds.new('w'); n.use_nodes = True; t = n.node_tree; bg = t.nodes['Background']; tc = t.nodes.new('ShaderNodeTexCoord'); sx = t.nodes.new('ShaderNodeSeparateXYZ'); rp = t.nodes.new('ShaderNodeValToRGB'); t.links.new(tc.outputs[0], sx.inputs[0]); t.links.new(sx.outputs[2], rp.inputs[0]); t.links.new(rp.outputs[0], bg.inputs[0])
el = rp.color_ramp.elements; el[0].position = 0; el[0].color = (.62, .235, .085, 1); el[1].position = 1; el[1].color = (.02, .035, .06, 1)
for p, c in ((.06, (.52, .2, .09)), (.16, (.24, .13, .10)), (.32, (.075, .078, .095))): e = el.new(p); e.color = (*c, 1)
bg.inputs[1].default_value = .8
lamp('SUN', SUN, (1, .42, .17), 5.5, .02, to=(1, 0, 0))
wood = surface('w', 'planks', (.42, .34, .28), .55); beam = surface('wb', 'wood', (.24, .19, .155), .9); tin = surface('tin', 'corrugated', (.33, .32, .32), .8, .5); rust = surface('ru', 'rust', (.34, .27, .24), .7, .7); sack = surface('sk', 'canvas', (.50, .42, .30), 1.6); iron = plain('iron', (.09, .085, .08), .45, .9)
if LAYER == 'front':
    # the wall walk: a deck, a parapet of whatever was to hand, sandbags, wire
    for i in range(26): box((.46, 3.6, .05), (-6 + i * .48, -.6, -.03 + R.uniform(-.006, .006)), (0, 0, R.uniform(-.01, .01)), wood)
    x = -7.2
    while x < 7.5:
        w = R.choice([.24, .28, .34, .9]); h = R.uniform(.62, .92) if x > -1.2 else R.uniform(.56, .78)
        if w == .9: box((w, .02, h + .05), (x + w / 2, .74, h / 2 - .1), (R.uniform(-.03, .03), R.uniform(-.03, .03), 0), R.choice([tin, rust]), .002)
        else: box((w - .015, .04, h + .2), (x + w / 2, .70 + R.uniform(-.015, .015), h / 2 - .1), (R.uniform(-.02, .02), R.uniform(-.045, .045), 0), wood)
        x += w
    for z in (.2, .62): box((15, .05, .11), (0, .655, z), (0, R.uniform(-.006, .006), 0), beam)
    for i in range(8): box((.12, .12, 1.5 + (i % 3 == 0) * 1.4), (-6.6 + i * 1.85, .6, .45 + (i % 3 == 0) * .7), (0, 0, R.uniform(-.1, .1)), beam)
    def bag(at, r):
        bpy.ops.mesh.primitive_cube_add(size=1, location=at, rotation=(R.uniform(-.06, .06), R.uniform(-.06, .06), r)); o = bpy.context.object; o.scale = (.5, .27, .15); q = o.modifiers.new('s', 'SUBSURF'); q.levels = q.render_levels = 3; q.subdivision_type = 'CATMULL_CLARK'
        tx = D.textures.get('bagn') or D.textures.new('bagn', 'CLOUDS'); tx.noise_scale = .16; d = o.modifiers.new('d', 'DISPLACE'); d.texture = tx; d.strength = .05; d.texture_coords = 'GLOBAL'; o.data.materials.append(sack)
        for p in o.data.polygons: p.use_smooth = True
    for row, (a, b) in enumerate(((-5.6, -3.4), (-5.4, -3.8), (-5.2, -4.4))):
        x = a
        while x < b: bag((x + R.uniform(-.02, .02), .36, .07 + row * .125), R.uniform(-.1, .1)); x += .42
    # barbed wire along the top
    cu = D.curves.new('wire', 'CURVE'); cu.dimensions = '3D'; cu.bevel_depth = .0035; sp = cu.splines.new('POLY'); m = 3200; sp.points.add(m - 1)
    for i in range(m): a = i * .2 + .8 * math.sin(i * .013); sp.points[i].co = (-7.2 + i * 14.6 / m + .05 * math.sin(a * .5), .74 + .13 * math.cos(a), .93 + .13 * math.sin(a) + .03 * math.sin(i * .011) + (0 if i * 14.6 / m > 6 else -.12), 1)
    o = D.objects.new('wire', cu); o.data.materials.append(iron); S.collection.objects.link(o)
    # a string of bulbs from post to post
    pts = [(-6.6 + i * 1.85, .6, 2.52) for i in range(0, 8, 3)]; glow = plain('bulb', (1, .8, .5), .4, 0, (1, .55, .2), 26); cu = D.curves.new('cord', 'CURVE'); cu.dimensions = '3D'; cu.bevel_depth = .006
    for a, b in zip(pts, pts[1:]):
        sp = cu.splines.new('POLY'); sp.points.add(30)
        for i in range(31):
            t = i / 30; p = [a[k] + (b[k] - a[k]) * t for k in range(3)]; p[2] -= .3 * 4 * t * (1 - t); sp.points[i].co = (*p, 1)
            if i % 5 == 3:
                bpy.ops.mesh.primitive_uv_sphere_add(radius=.032, location=(p[0], p[1], p[2] - .05)); bpy.context.object.data.materials.append(glow); lamp('POINT', (p[0], p[1] - .06, p[2] - .07), (1, .55, .22), 5, .04)
    o = D.objects.new('cord', cu); o.data.materials.append(iron); S.collection.objects.link(o)
    put(load('leader'), (.5, .0, 0), PI - .95); put(load('scout'), (1.38, .0, 0), PI + .12); put(load('hand'), (2.14, -.3, 0), PI + .5)
    lamp('AREA', (-3.2, -4.2, 2.2), (1, .5, .2), 62, 1.4, to=(1.5, 0, 1)); lamp('AREA', (6, 4.5, 3.2), (1, .4, .16), 420, 1.5, to=(1.6, 0, 1.2)); lamp('AREA', (-1.5, 4.0, 3.6), (.5, .62, .95), 60, 2.5, to=(1.6, 0, 1.2))
else:
    bpy.ops.mesh.primitive_grid_add(x_subdivisions=200, y_subdivisions=200, size=220, location=(0, 90, GROUND)); g = bpy.context.object; g.data.materials.append(surface('dirt', 'dirt', (.55, .45, .36), .22)); tx = D.textures.new('hill', 'CLOUDS'); tx.noise_scale = 7; d = g.modifiers.new('d', 'DISPLACE'); d.texture = tx; d.strength = .7; d.mid_level = .5; d.texture_coords = 'GLOBAL'
    dead = [load(f'dead{i}') for i in range(14)]; placed = []; count = 0
    while count < 260:
        y = 5.2 + 62 * R.random() ** 1.75; x = R.uniform(-1, 1) * (3.5 + y * .62) + 1
        if any((x - a) ** 2 + (y - b) ** 2 < (.62 + y * .008) ** 2 for a, b in placed): continue
        placed.append((x, y)); i = R.randrange(14); put(dead[i], (x, y, GROUND - .05), R.gauss(0, .22) - math.atan2(x - 1, y + 4) * .8, R.uniform(.93, 1.07) * (1.22 if i % 5 == 4 else 1)); count += 1
    wr = [load('wreck0'), load('wreck1'), load('bus')]
    for k, x, y, r in ((0, -7.5, 15, .7), (1, 9.5, 18, 2.2), (2, -13, 31, .35), (0, 15, 34, 1.2), (1, -4, 40, 2.6), (2, 21, 52, -.5)): put(wr[k], (x, y, GROUND), r)
    tr = [load('dead0t'), load('dead1t'), load('pine0'), load('pine1')]
    for i in range(46): s = R.choice([-1, 1]); y = R.uniform(14, 95); put(tr[R.choice([0, 1, 1, 2, 3])], (s * (10 + y * .42 + R.uniform(0, 22)), y, GROUND - .1), R.uniform(0, 6), R.uniform(.9, 1.6))
    # poles with slack wires, along the old road
    pole = plain('pole', (.05, .045, .04), .8)
    for i in range(7): y = 13 + i * 13; box((.18, .18, 8.5), (-6 - i * .8, y, GROUND + 4.2), (R.uniform(-.05, .05), R.uniform(-.07, .07), 0), pole); [box((w_, .1, .12), (-6 - i * .8, y, GROUND + h_), (0, R.uniform(-.06, .06) + (.35 if i == 1 and h_ < 8 else 0), 0), pole) for w_, h_ in ((2.0, 8.3), (1.5, 7.6))]; [box((.05, .05, .16), (-6 - i * .8 + o_, y, GROUND + 8.44), (0, 0, 0), pole) for o_ in (-.9, -.45, .45, .9)]
    # the city: blocks with their tops torn off
    dark = surface('city', 'concrete', (.16, .15, .16), .08); fire = plain('fire', (0, 0, 0), 1, 0, (1, .3, .06), 14); win = plain('win', (0, 0, 0), 1, 0, (1, .5, .16), 3)
    for i in range(74):
        y = R.uniform(105, 250); x = R.uniform(-.75, .8) * y; hub = math.exp(-((x / y - .02) / .22) ** 2); h = (R.uniform(5, 12) + hub * R.choice([2, 5, 9, 14, 24])) * y / 150; w = R.uniform(4.5, 10) * y / 150; dd = R.uniform(6, 12); ro = R.uniform(-.2, .2); lean = R.choice([0, 0, 0, 0, .07, -.09]); box((w, dd, h), (x, y, GROUND + h / 2), (0, lean, ro), dark, .05)
        for k in range(R.randrange(2, 7)): a = R.uniform(.12, .4) * w; hh = R.uniform(.8, 5); box((a, dd * R.uniform(.3, .9), hh), (x + R.uniform(-.5, .5) * (w - a), y, GROUND + h + hh / 2 - .2), (0, lean + R.uniform(-.05, .05), ro), dark, .02)
        for k in range(R.randrange(0, 3)): box((.9, .1, .7), (x + R.uniform(-.4, .4) * w, y - dd / 2 - .06, GROUND + R.uniform(3, h * .8)), (0, 0, ro), R.choice([fire, win, win]), .01)
    for a, b, h in ((-22, 128, 30), (34, 142, 35)): box((.5, .5, h), (a, b, h / 2), (0, .02, 0), pole); box((26, .4, .5), (a + 7, b, h - 3), (0, .05, .3), pole)
    # what burns out there
    for x, y, p in ((-10, 24, 900), (12, 30, 1100), (3, 47, 2200), (-19, 44, 1500)): lamp('POINT', (x, y, GROUND + .9), (1, .36, .09), p, .5)
S.render.engine = 'CYCLES'; C = S.cycles; C.device = 'CPU'; C.samples = SPP; C.use_denoising = True; C.denoiser = 'OPENIMAGEDENOISE'; C.max_bounces = 5; C.diffuse_bounces = 2; C.transparent_max_bounces = 24; C.sample_clamp_indirect = 4; C.use_adaptive_sampling = True; C.adaptive_threshold = .02
S.render.threads_mode = 'FIXED'; S.render.threads = int(os.environ.get('THREADS', 2)); S.render.resolution_x = W; S.render.resolution_y = H; S.render.film_transparent = True; S.view_layers[0].use_pass_z = True; S.view_settings.view_transform = 'Raw' if 'Raw' in [v.identifier for v in S.view_settings.bl_rna.properties['view_transform'].enum_items] else 'Standard'
S.render.image_settings.media_type = 'MULTI_LAYER_IMAGE'; S.render.image_settings.file_format = 'OPEN_EXR_MULTILAYER'; S.render.image_settings.color_depth = '16'; S.render.filepath = f'{OUT}/{LAYER}.exr'; print('scene', round(time.time() - T0), 's', len(D.objects), 'objects', flush=True); bpy.ops.render.render(write_still=True); print('render', round(time.time() - T0), 's', flush=True)
