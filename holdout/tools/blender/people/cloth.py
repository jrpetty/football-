"""Clothes: a shirt and trousers cut from the body, let out to a tailor's
shape, then simulated while the figure lowers its arms and straightens its
elbows and knees, so creases gather where they do on people.
python cloth.py KIND [levels] -> out/cloth_<kind>.npz and a picture."""
import sys, bpy, bmesh, numpy as np, time
from mathutils import Vector
from common import *
KIND = sys.argv[1] if len(sys.argv) > 1 else 'soft'; LV = int(sys.argv[2]) if len(sys.argv) > 2 else 1
CFG = {
  # loose shirt with loose trousers
  'soft': dict(off=.008, grow=.055, mass=.2, bend=.3, stiff=15, leg=.09, slv=.062, hang=1.03, rise=.035),
  # jacket with jeans
  'heavy': dict(off=.012, grow=.06, mass=.4, bend=3., stiff=30, leg=.08, slv=.07, hang=1.07, rise=.045, off2=.005),
}[KIND]
N1, N2, N3 = 8, 42, 62
bpy.ops.wm.read_factory_settings(use_empty=True)
B = body(); V = B['M'].copy(); sc = bpy.context.scene
W = np.zeros((13380, 28)); W[B['d']['VI']] = B['d']['W']
GR = lambda *b: W[:, list(b)].sum(1)
fore = {1: GR(8, 9, 21, 22, 23), -1: GR(12, 13, 24, 25, 26)}; up_ = {1: GR(7) + fore[1], -1: GR(11) + fore[-1]}
shin = {1: GR(15, 16), -1: GR(18, 19)}; thigh = {1: GR(14) + shin[1], -1: GR(17) + shin[-1]}
def pose(X, w, k):
    """k 1: arms out, elbows and knees bent; 0: the bind pose. w: (fore, upper, shin, thigh) weights for these points"""
    X = X.copy()
    def rot(X, m, c, ax, a):
        d = X - c; ca, sa = np.cos(a), np.sin(a)
        if ax == 0: R = np.stack([d[:, 0], d[:, 1] * ca - d[:, 2] * sa, d[:, 1] * sa + d[:, 2] * ca], 1)
        else: R = np.stack([d[:, 0] * ca - d[:, 1] * sa, d[:, 0] * sa + d[:, 1] * ca, d[:, 2]], 1)
        return X + (R + c - X) * m[:, None]
    for s in (1, -1):
        f, u, sh, th = (w[q][s] for q in range(4))
        X = rot(X, f, np.array([.19 * s, 1.15, 0]), 0, -.95 * k); X = rot(X, u, np.array([.17 * s, 1.43, 0]), 2, .24 * s * k)
        X = rot(X, sh, np.array([.1 * s, .49, 0]), 0, .55 * k); X = rot(X, th, np.array([.095 * s, .93, 0]), 0, -.4 * k)
    return X
STEPS = 6
z_up = lambda X: np.stack([X[:, 0], -X[:, 2], X[:, 1]], 1).astype(np.float32).ravel()
def animate(ob, frames_co):
    """shape keys run through the poses, arms out to bind"""
    ob.shape_key_add(name='b'); ks = []
    for i, co in enumerate(frames_co): k = ob.shape_key_add(name=f'k{i}'); k.data.foreach_set('co', z_up(co)); ks.append(k)
    for i, k in enumerate(ks):
        f = [N1 + (N2 - N1) * (i + d) / (len(ks) - 1) for d in (-1, 0, 1)]
        for q, v in zip(f, (0, 1, 0)):
            if i == 0 and v == 0 and q < N1: k.value = 1; k.keyframe_insert('value', frame=0); continue
            if i == len(ks) - 1 and q > N2: k.value = 1; k.keyframe_insert('value', frame=N3 + 10); continue
            k.value = v; k.keyframe_insert('value', frame=q)
        for fc in [c for l in ob.data.shape_keys.animation_data.action.layers for s in l.strips for cb in s.channelbags for c in cb.fcurves]:
            for kp in fc.keyframe_points: kp.interpolation = 'LINEAR'
hand = GR(9, 21, 22, 23, 13, 24, 25, 26); head = GR(5, 20, 27); arm = up_[1] + up_[-1]; leg = thigh[1] + thigh[-1]; y = V[:, 1]
WS = (fore, up_, shin, thigh)
fk = (hand[B['fv']] < .6).any(1) & (head[B['fv']] < .9).any(1)
ob = make_mesh('body', V, B['fv'][fk], B['ft'][fk], B['VT']); animate(ob, [pose(V, WS, 1 - i / (STEPS - 1)) for i in range(STEPS)])
c = ob.modifiers.new('c', 'COLLISION'); ob.collision.thickness_outer = .002; ob.collision.cloth_friction = 10
def let_out(Q, reg):
    Q = Q.copy()
    if reg == 'legs':
        for s in (1, -1):
            m = sm(.80, .62, Q[:, 1]) * (Q[:, 0] * s > 0); cx = .098 * s; d = np.stack([Q[:, 0] - cx, Q[:, 2] + .01], 1); r = np.linalg.norm(d, axis=1)
            want = np.maximum(r, CFG['leg']); k = 1 + (want / r - 1) * m; Q[:, 0] = cx + d[:, 0] * k; Q[:, 2] = -.01 + d[:, 1] * k
        inner = (abs(Q[:, 0]) < .012) & (Q[:, 1] < .82); Q[inner, 0] = np.sign(Q[inner, 0] + 1e-9) * .012
    else:
        a = abs(Q[:, 0]); isarm = sm(.145, .165, a) * sm(1.42, 1.3, Q[:, 1])
        for s in (1, -1):
            m = isarm * (Q[:, 0] * s > 0); cx = .197 * s; d = np.stack([Q[:, 0] - cx, Q[:, 2]], 1); r = np.linalg.norm(d, axis=1)
            want = np.maximum(r, CFG['slv'] - .012 * sm(1.1, .93, Q[:, 1])); k = 1 + (want / r - 1) * m; Q[:, 0] = cx + d[:, 0] * k; Q[:, 2] = d[:, 1] * k
        t = np.arctan2(Q[:, 2] + .01, Q[:, 0]); r = np.hypot(Q[:, 0], Q[:, 2] + .01); b = ((t / np.pi + 1) * 24).astype(int) % 48; ch = np.zeros(48)
        sel = (isarm < .1) & (abs(Q[:, 1] - 1.27) < .05); np.maximum.at(ch, b[sel], r[sel]); ch = np.where(ch == 0, np.median(ch[ch > 0]), ch); ch = (np.roll(ch, 1) + ch * 2 + np.roll(ch, -1)) / 4
        m = (1 - isarm) * sm(1.3, 1.18, Q[:, 1]); want = np.maximum(r, ch[b] * CFG['hang']); k = 1 + (want / r - 1) * m; Q[:, 0] *= k; Q[:, 2] = -.01 + (Q[:, 2] + .01) * k
    return Q
def garment(name, keep, pin, lift):
    off = CFG['off'] if name == 'top' else CFG.get('off2', CFG['off'])
    f = keep[B['fv']].all(1); g = make_mesh(name, V, B['fv'][f], B['ft'][f], B['VT'])
    al = g.data.attributes.new('w', 'FLOAT_COLOR', 'POINT'); al2 = g.data.attributes.new('w2', 'FLOAT_COLOR', 'POINT')
    al.data.foreach_set('color', np.stack([fore[1], fore[-1], up_[1], up_[-1]], 1).astype(np.float32).ravel()); al2.data.foreach_set('color', np.stack([shin[1], shin[-1], thigh[1], thigh[-1]], 1).astype(np.float32).ravel())
    bm = bmesh.new(); bm.from_mesh(g.data); bmesh.ops.delete(bm, geom=[v for v in bm.verts if not v.link_faces], context='VERTS'); bm.to_mesh(g.data); bm.free()
    m = g.modifiers.new('s', 'SUBSURF'); m.levels = LV
    dg = bpy.context.evaluated_depsgraph_get(); me = bpy.data.meshes.new_from_object(g.evaluated_get(dg)); g.modifiers.clear(); g.data = me
    n = len(me.vertices); a = np.empty(n * 4, np.float32); me.attributes['w'].data.foreach_get('color', a); a = a.reshape(-1, 4); b = np.empty(n * 4, np.float32); me.attributes['w2'].data.foreach_get('color', b); b = b.reshape(-1, 4)
    P, T, L, U = read_mesh(me); N = vnormals(P, T); off = off * (1 + .7 * sm(1.34, 1.42, P[:, 1:2]) * sm(.1, .14, abs(P[:, :1]))); Q = P + N * off
    ed = np.empty(len(me.edges) * 2, np.int32); me.edges.foreach_get('vertices', ed); ed = ed.reshape(-1, 2); deg = np.bincount(ed.ravel(), minlength=n)[:, None]
    def relax(Q, it, k=.5):
        for _ in range(it):
            s = np.zeros_like(Q); np.add.at(s, ed[:, 0], Q[ed[:, 1]]); np.add.at(s, ed[:, 1], Q[ed[:, 0]]); Q = Q * (1 - k) + s / deg * k
            h = ((Q - P) * N).sum(1, keepdims=True); Q = Q + N * np.maximum(0, off * .8 - h)
        return Q
    Q = relax(let_out(relax(Q, 30), name), 12 * LV)
    w = pin(Q); ws = ({1: a[:, 0], -1: a[:, 1]}, {1: a[:, 2], -1: a[:, 3]}, {1: b[:, 0], -1: b[:, 1]}, {1: b[:, 2], -1: b[:, 3]})
    up = np.zeros_like(Q); up[:, 1] = lift(Q)
    me.vertices.foreach_set('co', z_up(pose(Q, ws, 1))); me.update()
    animate(g, [pose(Q + up * i / (STEPS - 1), ws, 1 - i / (STEPS - 1)) for i in range(STEPS)])
    vg = g.vertex_groups.new(name='pin')
    for i in np.where(w > 0)[0]: vg.add([int(i)], float(w[i]), 'REPLACE')
    cl = g.modifiers.new('cloth', 'CLOTH'); s = cl.settings
    s.quality = 6 + 3 * (LV - 1); s.mass = CFG['mass']; s.air_damping = 1.2
    s.tension_stiffness = s.compression_stiffness = CFG['stiff']; s.shear_stiffness = CFG['stiff'] * .3; s.bending_stiffness = CFG['bend']
    s.tension_damping = s.compression_damping = s.shear_damping = 6; s.bending_damping = .6
    s.shrink_min = s.shrink_max = -CFG['grow']; s.vertex_group_mass = 'pin'; s.pin_stiffness = 1
    k = cl.collision_settings; k.collision_quality = 2; k.distance_min = .0025; k.use_self_collision = False; cl.point_cache.frame_end = N3
    return g, P, Q
top, P1, Q1 = garment('top', (y > .905) & (y < 1.53) & ((arm > .5) | (y > .93)) & (head < .3) & (leg < .97) & (hand < .97),
    lambda Q: np.where((Q[:, 1] > 1.485) & (abs(Q[:, 0]) < .11), 1., np.where((Q[:, 1] < .925) & (abs(Q[:, 0]) > .15), .9, np.where((Q[:, 1] < .95) & (abs(Q[:, 0]) < .15), .8, 0))),
    lambda Q: np.where(abs(Q[:, 0]) > .15, CFG['rise'] * sm(1.0, .92, Q[:, 1]), CFG['rise'] * .8 * sm(1.05, .95, Q[:, 1])))
legs, P2, Q2 = garment('legs', (y > .07) & (y < 1.06) & (arm < .3),
    lambda Q: np.where(Q[:, 1] > 1.03, 1., np.where(Q[:, 1] < .085, .9, 0)), lambda Q: CFG['rise'] * 1.3 * sm(.2, .08, Q[:, 1]))
print('verts', len(P1), len(P2), flush=True); t = time.time(); sc.frame_end = N3
for f in range(0, N3 + 1):
    sc.frame_set(f)
    if f % 15 == 0: print('frame', f, round(time.time() - t), 's', flush=True)
dg = bpy.context.evaluated_depsgraph_get(); res = {}
for g, P0, Q0, n in ((top, P1, Q1, 'top'), (legs, P2, Q2, 'legs')):
    me = bpy.data.meshes.new_from_object(g.evaluated_get(dg)); Q, T, L, U = read_mesh(me)
    res.update({n + 'P0': P0, n + 'Q0': Q0, n + 'P': Q, n + 'T': T, n + 'L': L, n + 'U': U}); print(n, np.linalg.norm(Q - Q0, axis=1).mean())
np.savez(f'{OUT}/cloth_{KIND}.npz', **res)
sc.render.engine = 'CYCLES'; sc.cycles.samples = 20; sc.cycles.use_denoising = True; sc.render.resolution_x = 1100; sc.render.resolution_y = 1000
for g, col in ((top, (.25, .3, .36, 1)), (legs, (.1, .13, .2, 1)), (ob, (.6, .4, .3, 1))):
    if g is not ob: s = g.modifiers.new('v', 'SUBSURF'); s.render_levels = 1
    m = bpy.data.materials.new(g.name); m.use_nodes = True; bs = m.node_tree.nodes['Principled BSDF']; bs.inputs['Base Color'].default_value = col; bs.inputs['Roughness'].default_value = .85
    g.data.materials.clear(); g.data.materials.append(m); g.data.polygons.foreach_set('use_smooth', [True] * len(g.data.polygons))
wd = bpy.data.worlds.new('w'); sc.world = wd; wd.use_nodes = True; bg = wd.node_tree.nodes['Background']; bg.inputs[0].default_value = (.4, .45, .5, 1); bg.inputs[1].default_value = .4
def aim(o, at): o.rotation_euler = (Vector(at) - o.location).to_track_quat('-Z', 'Y').to_euler()
ld = bpy.data.lights.new('k', 'AREA'); ld.energy = 110; ld.size = .7; lo = bpy.data.objects.new('k', ld); lo.location = (2.0, -1.2, 2.3); sc.collection.objects.link(lo); aim(lo, (0, 0, 1))
ca = bpy.data.objects.new('c', bpy.data.cameras.new('c')); ca.location = (.7, -3.2, 1.2); aim(ca, (0, 0, .8)); ca.data.lens = 58; sc.collection.objects.link(ca); sc.camera = ca
sc.render.filepath = f'{OUT}/cloth_{KIND}.png'; bpy.ops.render.render(write_still=True)
