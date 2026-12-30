"""Try hand poses: python pose_hand.py <workdir> <out.png> name[,name...]   (poses below; the same numbers live in arms.gd)"""
import bpy, sys, math, numpy as np
d, out, which = sys.argv[1:4]
z = np.load(d + '/hand.npz', allow_pickle=True); P, F, UV, W, B = z['P'], z['F'], z['UV'], z['W'], z['B']; FN = ['index', 'middle', 'ring', 'little', 'thumb']; J = {k: z['J_' + k] for k in FN}
def rx(a): c, s = math.cos(a), math.sin(a); return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])
def rz(a): c, s = math.cos(a), math.sin(a); return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])
def arc(a, b):
    a = a / np.linalg.norm(a); b = b / np.linalg.norm(b); v = np.cross(a, b); c = a @ b; K = np.array([[0, -v[2], v[1]], [v[2], 0, -v[0]], [-v[1], v[0], 0]]); return np.eye(3) + K + K @ K / (1 + c)
RAD = [.0083, .0085, .0080, .0070]
def wrap(f, cx, cy, r):              # bend a finger round a rod lying across the palm: every bone lies against it
    q = J[FN[f]]; p = q[0][:2].copy(); a = 0; res = []
    for j in range(3):
        l = np.linalg.norm(q[j + 1] - q[j]); v = np.array([cx, cy]) - p; D = np.linalg.norm(v); dd = r + RAD[f] * (1 - .1 * j)
        base = math.atan2(v[0], -v[1]); ang = base - (math.asin(min(1, dd / D)) if D > 1e-6 else 0)
        if ang < a - .6: ang += 2 * math.pi
        ang = min(max(ang, a - .05), a + [1.6, 1.85, 1.25][j]); res.append(ang - a); a = ang; p = p + l * np.array([math.sin(a), -math.cos(a)])
    return res
def pose(spec):
    n = 17; R = [np.eye(3)] * n; T = [np.zeros(3)] * n
    for f in range(4):
        q = J[FN[f]]; s = spec['f'][f]; p = q[0].copy(); a = 0
        for j in range(3):
            a += s[j]; r = rx(s[3] if len(s) > 3 else 0) @ rz(a) @ arc(q[j + 1] - q[j], np.array([0, -1., 0])); b = 2 + f * 3 + j; R[b] = r; T[b] = p - r @ q[j]; p = p + r @ (q[j + 1] - q[j])
    q = J['thumb']; p = q[0].copy(); prev = np.eye(3)
    for j in range(3):
        t = np.array(spec['t'][j], float); cur = prev @ (q[j + 1] - q[j]); r = arc(cur, t) @ prev; b = 14 + j
        if j == 0 and 'roll' in spec: ax = t / np.linalg.norm(t); c, s = math.cos(spec['roll']), math.sin(spec['roll']); K = np.array([[0, -ax[2], ax[1]], [ax[2], 0, -ax[0]], [-ax[1], ax[0], 0]]); r = (np.eye(3) + s * K + (1 - c) * K @ K) @ r
        R[b] = r; T[b] = p - r @ q[j]; p = p + r @ (q[j + 1] - q[j]); prev = r
    R = np.array(R); T = np.array(T); return sum((np.einsum('nij,nj->ni', R[B[:, k]], P) + T[B[:, k]]) * W[:, k:k + 1] for k in range(4))
def rod(r, cy=-.086, idx=None, cx=None):
    cx = .0205 + r if cx is None else cx; f = [wrap(i, cx, cy, r) + [[-.02, 0, .03, .07][i]] for i in range(4)]
    if idx: f[0] = idx
    return f, (cx, cy, r)
POSES = {}
f, h = rod(.0165); POSES['grip'] = dict(f=f, t=[(.62, -.62, .48), (.72, -.62, -.30), (.42, -.62, -.66)], roll=.5, h=h)
f, h = rod(.012); POSES['thin'] = dict(f=f, t=[(.62, -.62, .48), (.68, -.62, -.38), (.30, -.60, -.74)], roll=.5, h=h)
f, h = rod(.0165, idx=[.22, .28, .2, .02]); POSES['pistol'] = dict(f=f, t=[(.60, -.60, .52), (.66, -.74, -.05), (.55, -.82, -.1)], roll=.45, h=h)
POSES['fist'] = dict(f=[[1.45, 1.75, 1.05, -.01], [1.5, 1.78, 1.05, .01], [1.5, 1.78, 1.05, .05], [1.5, 1.75, 1.0, .10]], t=[(.62, -.60, .5), (.62, -.55, -.52), (.18, -.42, -.88)], roll=.6, h=None)
POSES['open'] = dict(f=[[.10, .16, .12, -.03], [.06, .14, .12, 0], [.10, .16, .12, .05], [.18, .2, .14, .12]], t=[(.30, -.62, .72), (.24, -.76, .60), (.16, -.88, .45)], roll=.2, h=None)
POSES['support'] = dict(f=[[.55, .85, .55, -.03], [.6, .9, .55, 0], [.65, .95, .6, .04], [.72, .95, .6, .09]], t=[(.42, -.6, .68), (.50, -.76, .42), (.52, -.84, .18)], roll=.35, h=None)
POSES['rest'] = dict(f=[[.35, .45, .25, -.02], [.42, .55, .3, 0], [.5, .6, .32, .04], [.58, .6, .32, .09]], t=[(.40, -.72, .57), (.44, -.82, .36), (.40, -.88, .24)], roll=.3, h=None)
if __name__ == '__main__':
    from mathutils import Matrix
    names = which.split(','); bpy.ops.wm.read_factory_settings(use_empty=True); sc = bpy.context.scene
    import glob
    mat = bpy.data.materials.new('m'); mat.use_nodes = True; nt = mat.node_tree; bs = nt.nodes['Principled BSDF']; im = nt.nodes.new('ShaderNodeTexImage'); im.image = bpy.data.images.load(glob.glob(d + '/hand_albedo_*.png')[0]); nt.links.new(im.outputs[0], bs.inputs['Base Color']); bs.inputs['Roughness'].default_value = .55
    nmp = nt.nodes.new('ShaderNodeNormalMap'); ni = nt.nodes.new('ShaderNodeTexImage'); ni.image = bpy.data.images.load(glob.glob(d + '/hand_normal_*.png')[0]); ni.image.colorspace_settings.name = 'Non-Color'; nt.links.new(ni.outputs[0], nmp.inputs[1]); nt.links.new(nmp.outputs[0], bs.inputs['Normal'])
    wood = bpy.data.materials.new('w'); wood.use_nodes = True; wood.node_tree.nodes['Principled BSDF'].inputs['Base Color'].default_value = (.12, .13, .15, 1)
    KF = (P[F][:, :, 1] < .07).all(1); CW = .24; views = [Matrix.Rotation(a, 4, 'Z') for a in (math.radians(90), math.radians(-90), math.radians(0), math.radians(200))]
    for r, nm in enumerate(names):
        p = pose(POSES[nm]); q = np.stack([p[:, 0], p[:, 2], -p[:, 1]], 1)      # look at it fingers up
        q[:, 1] *= -1; q = q * [-1, 1, 1]; q = np.stack([p[:, 0], -p[:, 2], -p[:, 1]], 1)
        m = bpy.data.meshes.new(nm); m.from_pydata(q.tolist(), [], F[KF].tolist()); u = m.uv_layers.new(); u.data.foreach_set('uv', UV[KF].reshape(-1)); m.materials.append(mat); m.polygons.foreach_set('use_smooth', [True] * int(KF.sum()))
        for v, V in enumerate(views):
            o = bpy.data.objects.new(nm, m); sc.collection.objects.link(o); o.matrix_world = Matrix.Translation((v * CW, 0, -r * .30)) @ V
            h = POSES[nm]['h']
            if h:
                bpy.ops.mesh.primitive_cylinder_add(radius=h[2], depth=.3); c = bpy.context.object; c.data.materials.append(wood); c.matrix_world = o.matrix_world @ Matrix.Translation((h[0], 0, -h[1])) @ Matrix.Rotation(math.pi / 2, 4, 'X')
    sc.render.engine = 'CYCLES'; sc.cycles.samples = 12; sc.cycles.use_denoising = True; sc.view_settings.view_transform = 'Standard'; w = bpy.data.worlds.new('w'); sc.world = w; w.use_nodes = True; w.node_tree.nodes['Background'].inputs[1].default_value = .8
    s = bpy.data.objects.new('s', bpy.data.lights.new('s', 'SUN')); s.data.energy = 2.4; s.rotation_euler = (.8, 0, -.6); sc.collection.objects.link(s)
    cam = bpy.data.objects.new('c', bpy.data.cameras.new('c')); sc.collection.objects.link(cam); sc.camera = cam; cam.data.type = 'ORTHO'; n = len(names); wd = CW * 4; hd = .3 * n
    cam.data.ortho_scale = max(wd, hd); cam.location = (CW * 1.5, -3, -.3 * (n - 1) / 2 + .04); cam.rotation_euler = (math.pi / 2, 0, 0); sc.render.resolution_x = 1400; sc.render.resolution_y = int(1400 * hd / wd)
    if hd > wd: cam.data.ortho_scale = hd
    sc.render.filepath = out; bpy.ops.render.render(write_still=True)
