"""Boots, gloves, hats, masks and armour."""
from folds import *
from tools import met, pla
from garb import patch_, rib_look, neck_tag
import tools, garb

REG.clear()


def hide_look(name, stops, pat=None, rough=0.55, grain=700, bump=0.0012, wear='#a88a62', wk=0.45, dk=0.6, dc='#4a3a26', crease=0.6, dist=0.012):
    """tanned leather: cloudy dye, fine grain, soft creases; `pat` drawn from the side (length, height)"""
    def fn(g):
        n = g.m('ADD', g.m('MULTIPLY', nz(g, 16, 6, 0.62), 0.75), g.m('MULTIPLY', nz(g, 130, 4), 0.25)); col = ramp3(g, n, stops); gr = voro(g, grain); cr = g.m('ABSOLUTE', g.m('SUBTRACT', nz(g, 24, 4, 0.6, warp(g, g.coord(), 30, 0.02)), 0.5)); h = g.m('ADD', g.m('MULTIPLY', gr, 0.35), g.m('MULTIPLY', g.ramp(cr, 0.0, 0.05), crease * 0.5)); col = g.mix(g.ramp(cr, 0.03, 0.0), col, g.mix(1.0, col, (0.72, 0.72, 0.72), 'MULTIPLY'))
        if pat: s = sep(g, g.coord('src')); v = comb(g, g.m('ADD', g.m('DIVIDE', s[0], pat.w), 0.5), g.m('ADD', g.m('DIVIDE', s[1], pat.h), 0.5)); im = bpy.data.images.load(os.path.join(ART, pat.name + '_c.png'), check_existing=True); t = g.add('ShaderNodeTexImage', image=im); t.extension = 'CLIP'; g.put(t.inputs[0], v); col = g.mix(t.outputs[1], col, t.outputs[0]); hh = g.img(os.path.join(ART, pat.name + '_h.png'), v, True); hh.node.extension = 'EXTEND'; h = g.m('ADD', h, g.m('MULTIPLY', grey(g, hh), 1.6))
        return dict(col=col, rough=g.m('ADD', rough - 0.12, g.m('MULTIPLY', n, 0.25)), h=h)
    return mk(name, fn, bump=bump, dirt=dict(color=dc, k=dk, dist=dist, haze=0.35), wear=dict(color=wear, rough=min(1, rough + .2), r=0.0024, k=wk) if wear else None)


def boot(sec, upper, sole, lining, foot, sole_h=0.022, heel=0.0, welt=0.0045, top_in=0.050, slump=0.0, seed=1, toe_look=None):
    """sec: rings from the toe to the shaft's rim, each (front/top f, z; sole/back f, z; half width). Standing with the toe at -y, heel at y = 0.
    Returns (fine upper, coarse upper, other parts, at(i, x) -> a point on the front line of ring i, x to the side)"""
    K = [tuple(q) for q in sec]; n0 = len(K) - 1
    def ring_pt(q, a, k=1.0):
        tf, tz, bf, bz, w = q; c, s = math.cos(a), math.sin(a); pw = 2.5 if s > 0 else 3.6; u = math.copysign(abs(s) ** (2 / pw), s); v = math.copysign(abs(c) ** (2 / pw), c); cf, cz = (tf + bf) / 2, (tz + bz) / 2; return Vector((v * w * k, -(cf + (tf - bf) / 2 * u * k), cz + (tz - bz) / 2 * u * (k if abs(tz - bz) > 0.03 else 1)))
    def build(sub, m, fine):
        R_ = curve(K, sub); bm = bmesh.new(); uvl = bm.loops.layers.uv.new('src'); rows = []
        for i, q in enumerate(R_):
            row = []
            for j in range(m):
                a = math.tau * j / m; p = ring_pt(q, a); 
                if slump: t = i / (len(R_) - 1); k = max(0, t - 0.55) / 0.45; p += Vector((math.cos(a), -math.sin(a) * .7, 0)) * slump * math.sin(k * 15 + 1.5 * N3(math.cos(a), math.sin(a), seed)) * k ** 0.5
                p += Vector((math.cos(a), -math.sin(a), 0)) * 0.0016 * N3(p.x * 22, p.y * 22, p.z * 22 + seed); row.append(bm.verts.new(p))
            rows.append(row)
        for A, B in zip(rows, rows[1:]):
            for j in range(m): f = bm.faces.new((A[j], A[(j + 1) % m], B[(j + 1) % m], B[j])); f.smooth = True
        bm.faces.new(rows[0][::-1]); bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
        for f in bm.faces:
            for l in f.loops: l[uvl].uv = (-l.vert.co.y, l.vert.co.z)
        return new_obj('upper', bm, upper), R_[-1]
    hi, last = build(9, 72, True); lo, _ = build(2 if n0 < 11 else 1, 16, False); ex = []; bk = K[-2]; Of = [Vector(q) for q in curve(foot, 3, True)]
    def mid(y):
        X = [a.x + (b.x - a.x) * (y - a.y) / (b.y - a.y) for a, b in zip(Of, Of[1:] + Of[:1]) if (a.y > y) != (b.y > y)]; return (max(X) + min(X)) / 2 if X else 0.0
    last_ = lambda v: Vector((v.x + mid(min(0.284, max(0.002, -v.y))) * max(0.0, min(1.0, 1.35 - v.z / 0.085)), v.y, v.z)); deform(hi, last_); deform(lo, last_)
    drop = lambda k, dz: (last[0], last[1] - dz, last[2], last[3] - dz, last[4]); R2 = [(last, 1.0), (last, 0.93), (drop(0, top_in * .5), 0.90), (drop(0, top_in), 0.86)]; m = 16; bm = bmesh.new(); rows = [[bm.verts.new(ring_pt(q, math.tau * j / m, k) + Vector((0, 0, 0.0022 if i in (0, 1) and False else 0))) for j in range(m)] for i, (q, k) in enumerate(R2)]
    for A, B in zip(rows, rows[1:]):
        for j in range(m): f = bm.faces.new((A[j], A[(j + 1) % m], B[(j + 1) % m], B[j])); f.smooth = True
    bm.faces.new(rows[-1]); inn = new_obj('lining', bm, lining); box_uv(inn); 
    if inn.data.polygons[-1].normal.z < 0: inn.data.flip_normals()
    inn['boost'] = 0.6; ex.append(inn); O = [Vector(q) for q in curve(foot, 3, True)]; c = sum(O, Vector((0, 0))) / len(O); bm = bmesh.new(); uvl = bm.loops.layers.uv.new('src'); lv = [(-0.0030, 0.0), (0.0, 0.0030), (0.0, sole_h - 0.004), (0.0010, sole_h - 0.002), (0.0, sole_h), (-0.0060, sole_h + 0.0010), (-0.0150, sole_h + 0.0020)]; rows = []
    for d, z in lv:
        row = []
        for i, q in enumerate(O):
            nrm = (O[(i + 1) % len(O)] - O[i - 1]).normalized(); nrm = Vector((nrm.y, -nrm.x)); nrm = nrm if (q - c).dot(nrm) > 0 else -nrm; k = q + nrm * (welt + d); arch = heel * max(0, 1 - ((q.y - 0.098) / 0.026) ** 4) if heel and abs(q.y - 0.098) < 0.026 else 0; toeup = 0.012 * max(0, (q.y - 0.21) / 0.08) ** 2; row.append(bm.verts.new((k.x, -k.y, max(z, arch) + toeup)))
        rows.append(row)
    n = len(O); per = [0.0]; [per.append(per[-1] + (O[(i + 1) % n] - O[i]).length) for i in range(n)]
    for j, (A, B) in enumerate(zip(rows, rows[1:])):
        for i in range(n):
            f = bm.faces.new((A[i], A[(i + 1) % n], B[(i + 1) % n], B[i])); f.smooth = True
            for l, (a, b) in zip(f.loops, ((i, lv[j][1]), (i + 1, lv[j][1]), (i + 1, lv[j + 1][1]), (i, lv[j + 1][1]))): l[uvl].uv = (per[a], b)
    fb = bm.faces.new(rows[0][::-1]); ft = bm.faces.new(rows[-1]); bmesh.ops.triangulate(bm, faces=[fb, ft]); bmesh.ops.recalc_face_normals(bm, faces=bm.faces); so = new_obj('sole', bm, sole); smooth(so, 45); ex.append(so); bt = BVHTree.FromObject(hi, bpy.context.evaluated_depsgraph_get())
    def at(t, x, lift=0.0015):
        """t: along the rings 0..1; x: metres to the side of the front line, on the surface"""
        Q = curve(K, 9); q = Q[min(len(Q) - 1, int(t * (len(Q) - 1)))]; w = q[4]; s = math.copysign(min(0.999, abs(x) / w), x); a = math.acos(s); p = ring_pt(q, a); c_ = Vector((0, -(q[0] + q[2]) / 2, (q[1] + q[3]) / 2)); d = (p - c_).normalized(); h = bt.find_nearest(p); return h[0] + h[1] * lift
    return hi, lo, ex, at


def laces(at, ts, x, lk, r=0.0019, eye=None, bow=True, seed=1, flat_=False):
    o = []; e = eye or met_('eyel', '#8a7a52')
    for i, t in enumerate(ts):
        for s in (1, -1):
            p = at(t, s * x, 0.0006); q = at(t, s * (x + 0.004), 0.0006); n = (p - at(t, s * x, -0.004)).normalized(); o.append(apply(lathe([(0.0016, 0.0006), (0.0032, 0.0013), (0.0042, 0)], look=e, n=6), T(*p) @ n.to_track_quat('Z', 'Y').to_matrix().to_4x4()))
        if i < len(ts) - 1:
            for s in (1, -1): a, b = at(t, s * x, 0.0012), at(ts[i + 1], -s * x, 0.0012); m = at((t + ts[i + 1]) / 2, 0.0, 0.0042 + (0.0016 if s > 0 else 0)); o.append(tube(curve([a, a.lerp(m, .5) + (m - a.lerp(b, .5)) * .3, m, m.lerp(b, .5) + (m - a.lerp(b, .5)) * .3, b], 1), r, lk, 4, caps=False))
    if bow:
        t = ts[-1]; m = at(t, 0, 0.006); a, b = at(t, x, 0.0012), at(t, -x, 0.0012); o.append(tube(curve([a, m, b], 4), r, lk, 5)); o.append(apply(ico(r * 2.6, 1, lk, (1.2, 0.9, 0.9)), T(*(m + Vector((0, -0.001, 0)))))); 
        for s in (1, -1): d = Vector((s, 0, 0)); o.append(tube(curve([m, m + d * 0.016 + Vector((0, -0.010, 0.006)), m + d * 0.034 + Vector((0, -0.016, -0.008)), m + d * 0.030 + Vector((0, -0.017, -0.022)), m + d * 0.012 + Vector((0, -0.011, -0.008)), m], 3), r * 0.9, lk, 4)); o.append(tube(curve([m, m + d * 0.010 + Vector((0, -0.012, -0.010)), m + d * 0.016 + Vector((0, -0.018, -0.034)), m + d * (0.020 + 0.004 * s) + Vector((0, -0.024, -0.056))], 3), r * 0.9, lk, 4))
    return o


def pair(p, make, gap=0.062, turn=5, budget=None, icon=None, back=0.012, ao=0.03, hold='two'):
    """left and right, not quite side by side"""
    H, Lw = [], []
    for s in (1, -1):
        hi, lo, ex = make(s); M = T(s * gap, back * s, 0) @ R(0, 0, turn * s) @ (S(-1, 1, 1) if s < 0 else Matrix())
        for o in flat([hi, lo, ex]):
            apply(o, M)
            if s < 0: o.data.flip_normals()
        H.append(hi); Lw.append(lo); p.add(ex)
    p.sculpt(join(H), 0, low=join(Lw)); z = min(bounds(o)[0].z for o in p.parts['body']['low']); p.ship(512, hold=hold, ao=ao, cage=0.004, define=dict(two_sided=True), icon=icon or dict(az=-38, el=22), budget=budget)


FOOT = lambda L_=0.292, b=1.0: [(0.0, -0.004), (0.026 * b, 0.004), (0.034 * b, 0.034), (0.032 * b, 0.080), (0.034 * b, 0.130), (0.046 * b, 0.185), (0.050 * b, 0.222), (0.040 * b, L_ * 0.905), (0.014 * b, L_ - 0.004), (-0.012 * b, L_ - 0.006), (-0.036 * b, L_ * 0.89), (-0.046 * b, 0.222), (-0.042 * b, 0.180), (-0.032 * b, 0.130), (-0.032 * b, 0.080), (-0.034 * b, 0.034), (-0.026 * b, 0.004)]


def sole_look(name, c, thread=None, pitch=0.012, side_line=None, rough=0.85, dc='#6a5840', lug=1.0):
    def fn(g):
        s = sep(g, g.coord('src')); n = nz(g, 40, 5); base = lin(c); col = g.mix(n, [q * 0.65 for q in base], [min(1, q * 1.4) for q in base]); lugs = g.m('MULTIPLY', g.ramp(g.m('SINE', g.m('MULTIPLY', s[0], math.tau / pitch)), -0.2, 0.2), g.ramp(s[1], 0.0125, 0.0115)); h = g.m('MULTIPLY', lugs, lug); col = g.mix(g.m('MULTIPLY', g.m('SUBTRACT', g.ramp(s[1], 0.0125, 0.0115), lugs), 0.55 * lug), col, (0.01, 0.01, 0.009))
        if thread: t = g.m('MULTIPLY', g.ramp(g.m('SINE', g.m('MULTIPLY', s[0], math.tau / 0.0052)), -0.5, -0.1), g.m('MULTIPLY', g.ramp(s[1], 0.0200, 0.0206), 1.0)); t = g.m('MULTIPLY', t, g.ramp(s[1], 0.0236, 0.0230)); col = g.mix(t, col, lin(thread)); h = g.m('ADD', h, g.m('MULTIPLY', t, 0.6))
        if side_line: t = g.m('MULTIPLY', g.ramp(s[1], side_line[1], side_line[1] + 0.0004), g.ramp(s[1], side_line[2], side_line[2] - 0.0004)); col = g.mix(t, col, lin(side_line[0]))
        return dict(col=col, rough=rough, h=h)
    return mk(name, fn, bump=0.0020, dirt=dict(color=dc, k=0.75, dist=0.008, haze=0.45), wear=dict(color='#8a8478', rough=0.95, r=0.0018, k=0.3))


WORK = [(0.284, 0.044, 0.285, 0.028, 0.014), (0.277, 0.062, 0.280, 0.024, 0.034), (0.258, 0.077, 0.262, 0.022, 0.045), (0.230, 0.083, 0.228, 0.022, 0.049), (0.200, 0.087, 0.188, 0.022, 0.0475), (0.170, 0.099, 0.142, 0.022, 0.044), (0.144, 0.116, 0.092, 0.022, 0.039), (0.126, 0.134, 0.042, 0.021, 0.0365), (0.116, 0.150, 0.002, 0.021, 0.0360), (0.112, 0.166, -0.004, 0.050, 0.0360), (0.112, 0.182, 0.000, 0.092, 0.037), (0.114, 0.200, 0.000, 0.138, 0.040), (0.117, 0.216, -0.005, 0.182, 0.043), (0.118, 0.228, -0.007, 0.222, 0.0445)]


@item
def boots():
    p = Item('boots', 4); q = Pat('wbt', 0.66, 0.50, 1300); o = '#e0c890'; X = lambda f, z: (f, z); dk = '#5a3a1c'; q.groove(curve([X(0.222, 0.018), X(0.214, 0.050), X(0.200, 0.080), X(0.190, 0.10)], 6), 0.002, 60); [q.stitch(curve([X(0.225 + d, 0.018), X(0.217 + d, 0.050), X(0.203 + d, 0.080), X(0.193 + d, 0.10)], 6), o) for d in (0, 0.004)]; A = curve([X(0.150, 0.018), X(0.140, 0.052), X(0.142, 0.084), X(0.136, 0.110)], 6); q.groove(A, 0.002, 60); [q.stitch([(a - d, b) for a, b in A], o) for d in (0.003, 0.007)]; B = curve([X(-0.02, 0.092), X(0.030, 0.086), X(0.056, 0.060), X(0.062, 0.018)], 6); q.groove(B, 0.002, 60); q.stitch([(a - 0.003, b - 0.002) for a, b in B], o); C_ = curve([X(0.136, 0.108), X(0.098, 0.140), X(0.094, 0.170), X(0.096, 0.232)], 6); q.groove(C_, 0.002, 60); q.stitch([(a - 0.0035, b) for a, b in C_], o); q.fill([X(-0.05, 0.200), X(0.20, 0.206), X(0.20, 0.25), X(-0.05, 0.25)], '#4a2c14'); q.groove([X(-0.05, 0.200), X(0.20, 0.206)], 0.002, 60)
    [q.groove(curve([X(0.160 + d, 0.108 - d * .8), X(0.156 + d, 0.080), X(0.164 + d, 0.052)], 5), 0.0016, 45, '#00000030') for d in (0, 0.012, 0.022)]; im = Image.new('L', (q.W, q.H), 0); px, py = q.p(0.262, 0.060); f = AR.fractal(q.W, q.H, 40, 3, 5); yy, xx = np.mgrid[0:q.H, 0:q.W]; r_ = np.hypot((xx - px) / (0.020 * q.k), (yy - py) / (0.015 * q.k)); m = np.clip((1.0 - r_ + (f - .5) * 1.4) * 6, 0, 1); q.done(); c = Image.open(os.path.join(ART, 'wbt_c.png')); a = np.asarray(c, np.float32).copy(); a[..., :3] = a[..., :3] * (1 - m[..., None]) + np.array([150, 150, 148.]) * m[..., None]; a[..., 3] = np.maximum(a[..., 3], m * 255); Image.fromarray(a.astype(np.uint8), 'RGBA').save(os.path.join(ART, 'wbt_c.png'))
    up = hide_look('wbu', ((0.34, '#7a4e22'), (0.5, '#a8743a'), (0.66, '#c4935a')), q, 0.72, dc='#4a3822', dk=0.75); so = sole_look('wbs', '#2a2420', '#e0c890'); li = cl('wbl', 'rough_linen', 0.06, '#6a5a40', dk=0.6); lc = look_of('wblc', color='#5a3a1a', rough=0.9, dirt=D_(0.5, 0.002, 0.3)); tn = hide_look('wbt', ((0.34, '#5a3818'), (0.5, '#7a5028'), (0.66, '#946a3c')), None, 0.8)
    def make(s): hi, lo, ex, at = boot(WORK, up, so, li, FOOT(), heel=0.010, seed=3 + s); ts = [0.40, 0.49, 0.58, 0.67, 0.76, 0.85, 0.93]; tg = sheet(lambda u, v: at(0.38 + 0.62 * v, (u - .5) * 0.026 * (1 - 0.55 * max(0, (v - .86) / .14) ** 2), 0.0012) + Vector((0, -0.004 * max(0, v - .86) / .14, 0.018 * max(0, v - 0.90) / 0.10 * (1 - 0.35 * (2 * u - 1) ** 2))), 4, 10, tn, (0.03, 0.13), thick=0.0030); return hi, lo, ex + [tg] + laces(at, ts, 0.0140, lc, 0.0019)
    pair(p, make, 0.064, 6, 6200)


@item
def leather_boots():
    p = Item('leather_boots', 4); q = Pat('hbt', 0.70, 0.62, 1300); o = '#c8b088'; X = lambda f, z: (f, z)
    def whip(P, d=0.0042):
        q.groove(P, 0.0018, 70); L_ = [0]; [L_.append(L_[-1] + math.dist(a, b)) for a, b in zip(P, P[1:])]; n = int(L_[-1] / 0.0075)
        for i in range(n): t = (i + .5) / n * L_[-1]; k = next(k for k in range(1, len(L_)) if L_[k] >= t); a, b = Vector(P[k - 1]), Vector(P[k]); c = a.lerp(b, (t - L_[k - 1]) / max(1e-6, L_[k] - L_[k - 1])); d_ = (b - a).normalized(); n_ = Vector((-d_.y, d_.x)); u, v = c + n_ * d + d_ * 0.0016, c - n_ * d - d_ * 0.0016; q.a.line([q.p(*u), q.p(*v)], o, 0.0014 * q.k); ImageDraw.Draw(q.hi).line([q.p(*u), q.p(*v)], fill=215, width=int(0.0016 * q.k))
    whip(curve([X(0.236, 0.010), X(0.226, 0.050), X(0.206, 0.085), X(0.18, 0.11)], 6)); whip(curve([X(0.120, 0.014), X(0.104, 0.060), X(0.096, 0.110), X(0.070, 0.140), X(0.056, 0.200), X(0.052, 0.31)], 6)); q.done(); up = hide_look('hbu', ((0.34, '#3a2110'), (0.5, '#5f3a1e'), (0.66, '#80542f')), q, 0.62, grain=420, bump=0.0018, wear='#a07a50', dk=0.65); so = sole_look('hbs', '#6a4a2a', '#c8b088', lug=0.0, rough=0.8); fr = mk('hbf', lambda g: (lambda n: dict(col=ramp3(g, n, ((0.32, '#6a5638'), (0.5, '#b09a72'), (0.68, '#e0d2b0'))), rough=0.98, h=n))(nz(g, 1.0, 5, 0.7, warp(g, g.coord('src'), 40, 0.01), stretch=(420, 110, 1))), bump=0.0050, dirt=dict(color='#2a1c10', k=0.5, dist=0.008, haze=0.2)); cd = look('hbc', scan='hessian_230', size=0.05, color='#8a7046', rough=1.0, dirt=D_(0.7, 0.003, 0.4))
    SEC = [(0.280, 0.036, 0.281, 0.022, 0.016), (0.272, 0.054, 0.276, 0.018, 0.036), (0.250, 0.069, 0.256, 0.016, 0.047), (0.222, 0.077, 0.220, 0.016, 0.0505), (0.192, 0.085, 0.180, 0.016, 0.0485), (0.164, 0.099, 0.134, 0.016, 0.045), (0.142, 0.118, 0.086, 0.016, 0.0405), (0.128, 0.138, 0.040, 0.015, 0.0385), (0.120, 0.156, 0.001, 0.015, 0.0380), (0.118, 0.174, -0.005, 0.052, 0.0385), (0.121, 0.196, -0.004, 0.098, 0.0415), (0.127, 0.222, -0.008, 0.156, 0.0465), (0.132, 0.250, -0.014, 0.214, 0.0510), (0.134, 0.272, -0.017, 0.266, 0.0530)]
    def make(s):
        hi, lo, ex, at = boot(SEC, up, so, fr, FOOT(0.288, 1.02), sole_h=0.016, heel=0.0, welt=0.0040, seed=6 + s, slump=0.0032, top_in=0.04); bt = BVHTree.FromObject(hi, bpy.context.evaluated_depsgraph_get()); w = []
        def loop(z, tilt, r=0.0026, c0=-0.055, k=1):
            P = []
            for a in np.linspace(0, math.tau, 21)[:-1]: d = Vector((math.cos(a), math.sin(a), 0)); c = Vector((0, c0, z)); far = c + d * 0.2 + Vector((0, 0, -math.sin(a) * -tilt)); h = bt.ray_cast(far, (c + Vector((0, 0, math.sin(a) * tilt)) - far).normalized())[0]; P.append((h if h else far) + d * r * 0.7)
            return tube(P, r, cd, 5, closed=True)
        w += [loop(z, t) for z, t in ((0.124, 0.034), (0.131, 0.030), (0.172, 0.016), (0.178, 0.018), (0.226, 0.010), (0.232, 0.008))]; f = w[2]; kn = Vector((0.044 * 1.0, -0.075, 0.176)); w += [apply(ico(0.0062, 1, cd, (1, 1, 0.8)), T(*kn)), tube(curve([kn, kn + Vector((0.006, -0.006, -0.014)), kn + Vector((0.004, -0.012, -0.036))], 3), 0.0022, cd, 5), tube(curve([kn, kn + Vector((0.007, 0.004, -0.012)), kn + Vector((0.006, 0.008, -0.030))], 3), 0.0022, cd, 5)]
        cu = []
        for fine in (1, 0):
            n, m = (150, 30) if fine else (18, 5)
            def g(u, v): a = u * math.tau; d = Vector((math.cos(a), math.sin(a), 0)); top = SEC[-1]; b = Vector((math.cos(a) * (top[4] + 0.002), -(top[0] + top[2]) / 2 + math.sin(a) * ((top[0] - top[2]) / 2 + 0.002), 0.269)); t = v * math.pi * 1.25 - 0.5; r = 0.014 * (1 + 0.3 * N3(math.cos(a) * 3, math.sin(a) * 3, v * 3)); return b + d * (r * math.sin(t) * 0.9 - 0.002) + Vector((0, 0, r * math.cos(t) * 1.35 - 0.006))
            cu.append(sheet(g, n, m, fr, (0.34, 0.05)))
        ra = random.Random(s + 4); w.append(tufts([(lambda a, t: (Vector((math.cos(a) * (SEC[-1][4] + 0.010 + 0.004 * math.sin(t)), -(SEC[-1][0] + SEC[-1][2]) / 2 + math.sin(a) * ((SEC[-1][0] - SEC[-1][2]) / 2 + 0.010 + 0.004 * math.sin(t)), 0.268 + 0.012 * math.cos(t))), Vector((math.cos(a), math.sin(a), 0.7 * math.cos(t)))))(ra.uniform(0, math.tau), ra.uniform(-1.0, 2.6)) for _ in range(60)], fr, 0.011, 0.0026))
        puffed(cu[0], 0.0036, 170, 3, 3); return join([hi, cu[0]]), join([lo, cu[1]]), ex + w
    pair(p, make, 0.068, 7, 6200)


@item
def sneakers():
    p = Item('sneakers', 4); q = Pat('snk', 0.66, 0.40, 1300); X = lambda f, z: (f, z); w_, n_ = '#e4e0d4', '#1c2e4a'; q.fill(curve([X(0.300, 0.0), X(0.300, 0.062), X(0.268, 0.070), X(0.236, 0.055), X(0.222, 0.0)], 5), w_); q.fill(curve([X(-0.02, 0.00), X(-0.02, 0.085), X(0.022, 0.082), X(0.050, 0.060), X(0.062, 0.0)], 5), n_)
    q.fill([X(0.074, 0.058), X(0.112, 0.074), X(0.106, 0.056), X(0.176, 0.036), X(0.122, 0.034), X(0.128, 0.050)], n_)
    q.fill(curve([X(0.19, 0.078), X(0.150, 0.082), X(0.112, 0.098), X(0.118, 0.128), X(0.2, 0.12)], 5), n_)
    for P in ([X(0.300, 0.062), X(0.268, 0.070), X(0.236, 0.055), X(0.222, 0.0)], [X(-0.02, 0.085), X(0.022, 0.082), X(0.050, 0.060), X(0.062, 0.0)], [X(0.19, 0.078), X(0.150, 0.082), X(0.112, 0.098), X(0.118, 0.128)]): c = curve(P, 6); q.groove(c, 0.0018, 60); q.stitch(shift(c, 0.0026), '#f4f0e4'); q.stitch(shift(c, -0.0026), '#c8c4b8')
    [q.groove(curve([X(0.196 + d, 0.080), X(0.190 + d, 0.055), X(0.198 + d, 0.034)], 5), 0.0014, 45, '#00000030') for d in (0, 0.012)]; q.done()
    up = hide_look('snu', ((0.34, '#b8b2a2'), (0.5, '#d8d3c5'), (0.66, '#ece8dc')), q, 0.55, grain=900, bump=0.0009, wear='#c8bca0', wk=0.25, dk=0.7, dc='#6a5a42', crease=0.35); so = sole_look('sns', '#d8d2c2', None, 0.006, ('#a3322a', 0.0125, 0.0165), 0.8, '#5a4a34', lug=0.6); li = cl('snl', 'terry_cloth', 0.10, '#22304a', dk=0.5); lc = look_of('snlc', color='#e0dccc', rough=0.9, dirt=D_(0.6, 0.002, 0.45, '#6a5a42')); tn = cl('snt', 'scuba_suede', 0.06, '#d8d3c5', rough=0.9)
    SEC = [(0.286, 0.040, 0.287, 0.030, 0.014), (0.279, 0.052, 0.282, 0.026, 0.034), (0.258, 0.063, 0.264, 0.025, 0.045), (0.230, 0.071, 0.230, 0.025, 0.0475), (0.202, 0.080, 0.190, 0.025, 0.0455), (0.174, 0.093, 0.144, 0.025, 0.0415), (0.150, 0.107, 0.094, 0.025, 0.0375), (0.130, 0.120, 0.044, 0.024, 0.0355), (0.118, 0.128, 0.001, 0.024, 0.0350), (0.112, 0.126, -0.004, 0.056, 0.0345), (0.108, 0.120, 0.004, 0.094, 0.0345)]
    def make(s): hi, lo, ex, at = boot(SEC, up, so, li, FOOT(0.294, 1.0), sole_h=0.025, heel=0.0, welt=0.0035, seed=12 + s, top_in=0.034); ts = [0.42, 0.51, 0.60, 0.69, 0.78]; tg = sheet(lambda u, v: at(0.40 + 0.48 * v, (u - .5) * 0.030 * (1 - 0.55 * max(0, (v - .84) / .16) ** 2), 0.0010) + Vector((0, 0.004 * max(0, v - .8) * 5, 0.022 * max(0, v - 0.80) * 5 * (1 - 0.35 * (2 * u - 1) ** 2))), 4, 10, tn, (0.03, 0.10), thick=0.0050); return hi, lo, ex + [tg] + laces(at, ts, 0.0150, lc, 0.0021, met_('sney', '#c8c8c0'))
    pair(p, make, 0.062, -5, 6000, icon=dict(az=-40, el=26))


@item
def rubber_boots():
    p = Item('rubber_boots', 3); o = scan_in('rubber_boots', None, target=6000); lo, hi = bounds(o); c = (lo.x + hi.x) / 2; bm = bmesh.new(); bm.from_mesh(o.data); bmesh.ops.delete(bm, geom=[v for v in bm.verts if v.co.x > c], context='VERTS'); bm.to_mesh(o.data); bm.free(); lo, hi = bounds(o); d = hi - lo; apply(o, S(0.350 / d.z) @ T(-(lo.x + hi.x) / 2, -(lo.y + hi.y) / 2, -lo.z)); lo, hi = bounds(o); print('rubber', hi - lo); p.add(o); p.ship(512, hold='two', ao=0.04, define=dict(two_sided=True), icon=dict(az=-38, el=20))


@item
def gloves():
    p = Item('gloves', 4); o = scan_in('garden_gloves_01', None, target=3200); lo, hi = bounds(o); d = hi - lo; print('gloves', d); p.add(o); p.ship(512, hold='cloth', ao=0.02, define=dict(two_sided=True), icon=dict(az=-24, el=46))


GLOVE = [(-0.040, -0.120), (0.036, -0.120), (0.034, -0.080), (0.038, -0.046), (0.062, -0.026), (0.086, 0.004), (0.094, 0.030), (0.084, 0.042), (0.070, 0.034), (0.052, 0.012), (0.043, 0.014), (0.0435, 0.050), (0.044, 0.088), (0.035, 0.098), (0.0255, 0.090), (0.0225, 0.046), (0.0195, 0.046), (0.0185, 0.098), (0.0095, 0.112), (0.0000, 0.100), (-0.0020, 0.046), (-0.0050, 0.046), (-0.0070, 0.090), (-0.0165, 0.101), (-0.0250, 0.090), (-0.0240, 0.040), (-0.0270, 0.039), (-0.0320, 0.066), (-0.0410, 0.076), (-0.0490, 0.066), (-0.0470, 0.024), (-0.0460, -0.020), (-0.0420, -0.066)]


@item
def leather_gloves():
    p = Item('leather_gloves', 5); q = Pat('lgl', 0.24, 0.28, 1100); o = '#c8a878'
    for P in ([(0.034, 0.010), (0.028, -0.030), (0.022, -0.062)], [(0.010, 0.012), (0.007, -0.030), (0.004, -0.062)], [(-0.016, 0.008), (-0.014, -0.030), (-0.012, -0.062)]): c = curve(P, 6); q.raised([*shift(c, 0.0014), *shift(c, -0.0014)[::-1]], 60); [q.stitch(shift(c, k), o) for k in (0.0030, -0.0030)]
    q.groove([(-0.06, -0.080), (0.06, -0.078)], 0.0022, 70); q.stitch([(-0.06, -0.077), (0.06, -0.075)], o); [q.groove(curve([(a, b), (a + 0.012, b + 0.002), (a + 0.022, b)], 4), 0.0012, 35, '#00000028') for a, b in ((-0.044, 0.052), (-0.020, 0.066), (0.003, 0.072), (0.027, 0.062))]; q.done(); m = hide_look('lgu', ((0.34, '#6a3c1a'), (0.5, '#93602f'), (0.66, '#b07e48')), q, 0.58, grain=700, bump=0.0014, wear='#c8a070', dk=0.55, dist=0.008); fr = mk('lgf', lambda g: (lambda n: dict(col=ramp3(g, n, ((0.32, '#6a5638'), (0.5, '#b8a27a'), (0.68, '#e6dabc'))), rough=0.98, h=n))(nz(g, 1.0, 5, 0.7, warp(g, g.coord('src'), 40, 0.01), stretch=(420, 110, 1))), bump=0.0050, dirt=dict(color='#2a1c10', k=0.5, dist=0.008, haze=0.2))
    def one(sd, mir): dsp = lambda x, y, h: 0.0022 * wrinkle(x * 2.2, y * 2.2, sd); a = puffy(GLOVE, 0.024, m, 0.0030, 0.0125, dsp); b = puffy(GLOVE, 0.024, m, 0.0074, 0.0125, dsp, sm=1); cf, cl_ = cowl([(-0.052, -0.114, 0.009), (-0.018, -0.118, 0.012), (0.018, -0.118, 0.012), (0.048, -0.114, 0.009)], [0.012, 0.015, 0.015, 0.012], fr, sd, 90, 40, 0.2, 0.75, (9, 7)); puffed(cf, 0.0030, 170, 3, 3); r = (join([a, cf]), join([b, cl_])); [(apply(x, S(-1, 1, 1)), x.data.flip_normals()) for x in r if mir]; return r
    a1, b1 = one(3, False); a2, b2 = one(9, True); M1, M2 = T(0.066, 0.012, 0) @ R(0, 0, -13), T(-0.062, -0.008, 0) @ R(0, 0, 9); [apply(o, M1) for o in (a1, b1)]; [apply(o, M2) for o in (a2, b2)]; lo = join([b1, b2]); z = bounds(lo)[0].z; hi = join([a1, a2]); [apply(o, T(0, 0, -z)) for o in (lo, hi)]; p.sculpt(hi, 0, low=lo); p.ship(512, hold='cloth', ao=0.02, cage=0.0065, define=dict(two_sided=True), icon=dict(az=-18, el=56))


# ------------------------------------------------------------------ heads
@item
def beanie():
    p = Item('beanie', 4); n = 56
    def ln(name, c, up_=1.0):
        def fn(g): s = sep(g, g.coord('src')); r = g.m('SINE', g.m('MULTIPLY', s[0], math.tau * n)); v = g.m('ABSOLUTE', g.m('SINE', g.m('ADD', g.m('MULTIPLY', s[1], math.pi * 34), g.m('MULTIPLY', g.m('ABSOLUTE', r), 1.2)))); mg = nz(g, 800, 3, 0.7); h = g.m('ADD', g.m('MULTIPLY', g.m('ADD', r, 1.0), 0.55), g.m('MULTIPLY', g.m('MULTIPLY', v, g.ramp(r, -0.4, 0.3)), 0.4)); b = lin(c); col = g.mix(g.m('ADD', g.m('MULTIPLY', h, 0.55), g.m('MULTIPLY', mg, 0.4)), [x * 0.18 for x in b], [min(1, x * 1.5) for x in b]); return dict(col=col, rough=0.99, h=g.m('ADD', h, g.m('MULTIPLY', mg, 0.25)))
        return mk(name, fn, bump=0.0030, dirt=dict(color='#2a2014', k=0.35, dist=0.010, haze=0.2))
    c = '#b5561f'; k1, k2 = ln('bnk1', c), ln('bnk2', c); pro = curve([(0.985, 0.030), (0.99, 0.062), (0.95, 0.092), (0.80, 0.117), (0.52, 0.132), (0.22, 0.136), (0.05, 0.131)], 6); cf = curve([(0.96, 0.050), (1.01, 0.0535), (1.055, 0.048), (1.075, 0.030), (1.065, 0.010), (1.02, 0.000), (0.95, 0.002)], 5)
    def mkd(P, m, nv, lk, seed, w=(0.108, 0.094)):
        def f(u, v): a = u * math.tau; i = min(len(P) - 2, int(v * (len(P) - 1))); t = v * (len(P) - 1) - i; r, z = P[i][0] * (1 - t) + P[i + 1][0] * t, P[i][1] * (1 - t) + P[i + 1][1] * t; k = 1 + 0.05 * N3(math.cos(a) * 1.5, math.sin(a) * 1.5, seed + z * 9) + (0.05 * math.sin(a * 9 + 3 * N3(z * 9, seed)) * max(0, (0.7 - r)) if r < 0.7 else 0); zz = z * (1 + 0.10 * math.cos(a + 0.6) * (z / 0.13) ** 2) + 0.007 * N3(math.cos(a) * 2, math.sin(a) * 2, z * 14 + seed) * min(1, z / 0.03); return (w[0] * r * k * math.cos(a) + 0.018 * (z / 0.13) ** 2, w[1] * r * k * math.sin(a), max(0, zz))
        o = sheet(f, m, nv, lk, (1, 1)); uv = o.data.uv_layers['src'].data
        for l, q in zip(o.data.loops, uv): i, j = divmod(l.vertex_index, nv + 1); q.uv = (i / m, j / nv)
        return o
    p.sculpt(mkd(pro, 260, 60, k1, 2), 0, low=mkd(pro, 32, 12, k1, 2)); p.sculpt(mkd(cf, 260, 40, k2, 5), 0, low=mkd(cf, 32, 8, k2, 5)); z = lambda x, y: 0.0; lb = garb.patch_('NORTHFORK', 0, 0, lambda x, y: 0.0, '#2a2622', '#d8c8a0', 0.036, 0.018); w0, w1 = 0.108 * 1.078, 0.094 * 1.078; deform(lb, lambda v: Vector((w0 * math.sin(v.x / w0) * 1.0 + 0.002, -(w1 + 0.0028) * math.cos(v.x / w0), 0.026 + v.y))); p.add(lb); p.ship(512, hold='cloth', ao=0.02, cage=0.005, define=dict(two_sided=True), icon=dict(az=-20, el=18))


@item
def fur_hat():
    p = Item('fur_hat', 4); fur = lambda n, a, b, c, st=(380, 70, 1): mk(n, lambda g: (lambda v: dict(col=ramp3(g, v, ((0.32, a), (0.5, b), (0.68, c))), rough=0.98, h=v))(nz(g, 1.0, 5, 0.7, warp(g, g.coord('src'), 34, 0.014), stretch=st)), bump=0.0070, dirt=dict(color='#1c120a', k=0.5, dist=0.010, haze=0.2)); f1 = fur('fh1', '#2a1a0e', '#6a482a', '#b08c5e'); le = hide_look('fhl', ((0.34, '#3a2212'), (0.5, '#5c3a20'), (0.66, '#7c5432')), None, 0.65, grain=420, dk=0.4); A, B = 0.112, 0.128
    cr = lambda m, nv: ball(lambda a, t: (lambda e: ((1 + 0.03 * N3(math.cos(a) * 2, math.sin(a) * 2, t * 4)) * math.cos(e) ** 0.55, 0.050 + 0.096 * math.sin(e)))(t * math.pi / 2), le, m, nv); c_ = []
    for m, nv in ((120, 40), (24, 7)): o = cr(m, nv); apply(o, S(A * 0.97, B * 0.97, 1)); c_.append(o)
    def bandf(m, nv, k0):
        def g(u, v): a = u * math.tau; t = v * math.tau; r = 0.021 * (1 + 0.28 * N3(math.cos(a) * 3, math.sin(a) * 3, math.sin(t) + 2)); d = Vector((math.cos(a), math.sin(a) * B / A, 0)); fr = max(0, -math.sin(a)) ** 2; return d * (A + r * math.cos(t) * 0.80) + Vector((0, 0, 0.036 + 0.020 * fr + r * math.sin(t) * (1.70 + 0.55 * fr)))
        return sheet(g, m, nv, f1, (math.tau * A, 0.16))
    b1, b2 = bandf(240, 70, 1), bandf(30, 9, 1); ears = []
    for m, nv in ((60, 60), (8, 9)):
        for s in (1, -1): q = sheet(lambda u, v, s=s: (lambda a, e, w, r: Vector((s * (A * 0.98 * math.cos(e) ** .6 + 0.014 + r), (u - .5) * w + 0.012, 0.052 + 0.104 * math.sin(e))))(0, v * 1.32, 0.115 * (1 - 0.55 * v ** 1.6), 0.013 * math.sin(math.pi * u) ** 0.5 * (1 - 0.3 * v)), m, nv, f1, (0.10, 0.14)); ears.append(q)
    for o in (b1, *ears[:2]): puffed(o, 0.0052, 120, 3, 3)
    lo = b2; p.sculpt(c_[0], 0, low=c_[1]); p.sculpt(b1, 0, low=b2); [p.sculpt(h_, 0, low=l_) for h_, l_ in zip(ears[:2], ears[2:])]; ra = random.Random(5); p.add(tufts([(lambda a, t: (Vector((math.cos(a), math.sin(a) * B / A, 0)) * (A + 0.017 * math.cos(t)) + Vector((0, 0, 0.040 + 0.020 * max(0, -math.sin(a)) ** 2 + 0.036 * math.sin(t))), Vector((math.cos(a) * math.cos(t), math.sin(a) * math.cos(t), math.sin(t)))))(ra.uniform(0, math.tau), ra.uniform(-0.45, 1.5)) for _ in range(260)], f1, 0.0125, 0.0026), tufts([(lambda s_, u, v: (Vector((s_ * (A * 0.98 * math.cos(v * 1.32) ** .6 + 0.026), (u - .5) * 0.115 * (1 - 0.55 * v ** 1.6) + 0.012, 0.052 + 0.104 * math.sin(v * 1.32))), Vector((s_ * 0.8, (u - .5) * 1.6, 0.5))))(ra.choice((1, -1)), ra.random(), ra.random()) for _ in range(110)], f1, 0.0115, 0.0025)); cd = look('fhc', scan='hessian_230', size=0.05, color='#7a5a34', rough=1.0, dirt=D_(0.6, 0.003, 0.3)); k = Vector((0, 0.010, 0.158)); p.add(*[tube(curve([(s * 0.066, 0.012, 0.150), (s * 0.034, 0.010, 0.1570), k], 4), 0.0024, cd, 5) for s in (1, -1)], apply(ico(0.0055, 1, cd), T(*k)), *[tube(curve([k, k + Vector((s * 0.018, -0.012, 0.004)), k + Vector((s * 0.026, -0.030, -0.004)), k + Vector((s * 0.022, -0.050, -0.010))], 3), 0.0022, cd, 5) for s in (1, -1)]); z = min(bounds(lo)[0].z, 0.0); p.ship(512, hold='cloth', ao=0.025, cage=0.009, define=dict(two_sided=True), icon=dict(az=-26, el=18))


CLEAR['it_visor'] = dict(color=[0.60, 0.66, 0.70], rough=0.05, alpha='blend', opacity=0.24, two_sided=True, shader='items/glass.gdshader', params=dict(tint=[0.42, 0.48, 0.52], body=0.12, rim=0.62, rough=0.06))
@item
def helmet():
    p = Item('helmet', 3); sh = look('hms', color='#14181e', rough=0.28, dirt=D_(0.5, 0.010, 0.35, '#6a5c48'), wear=dict(color='#6a6e72', rough=0.6, r=0.0030, k=0.30, spots=0.03)); rb = pla('hmr', '#101112', 0.75, None, 0.5); pad = cl('hmp', 'scuba_suede', 0.08, '#22252a', rough=0.95); A, B, AP = 0.122, 0.146, 0.262
    rim = lambda a: (lambda f: 0.150 * f + (1 - f) * (0.030 + 0.012 * max(0, math.sin(a))))(1 / (1 + math.exp((math.sin(a) + 0.42) / 0.045)))
    def rad(z): return math.sqrt(max(0, 1 - ((z - 0.118) / (AP - 0.118)) ** 2.4)) if z > 0.118 else 1 - 0.10 * ((0.118 - z) / 0.118) ** 2
    def pt(a, z, k=1.0): r = rad(z) * k; return Vector((A * r * math.cos(a), B * r * math.sin(a), z))
    def f(u, v): a = u * math.tau; z0 = rim(a); e = v * math.pi / 2; z = z0 + (AP - z0) * math.sin(e) ** (0.92); return pt(a, min(z, AP - 1e-5))
    out = sheet(f, 48, 12, sh, (0.8, 0.3)); inn = sheet(lambda u, v: Vector(f(1 - u, v)) * 0.955 + Vector((0, 0, 0.004)), 32, 6, pad, (0.8, 0.3)); inn['boost'] = 0.4; tr = tube([pt(a, rim(a), 1.008) for a in np.linspace(0, math.tau, 61)[:-1]], 0.0042, rb, 6, closed=True); o = [out, inn, tr]
    vis = lambda k: sheet(lambda u, v: (lambda a, z: Vector((A * k * 1.09 * math.cos(a), B * k * (1.13 + 0.10 * (1 - v) * max(0, -math.sin(a))) * math.sin(a), z)))(math.radians(180 + 4 + 172 * u), 0.012 + 0.030 * (1 - math.sin(math.pi * u)) + v * (0.158 - 0.030 * (1 - math.sin(math.pi * u)))), 26, 4, cm('it_visor'), (1, 1)); vs = vis(1.0); ed = tube([vs.data.vertices[i * 5 + 4].co + Vector((0, 0, 0.001)) for i in range(27)], 1.0, rb, up=(0, 0, 1), profile=[(0.0075, 0.0030), (0.0075, -0.0030), (-0.0075, -0.0030), (-0.0075, 0.0030)]); ed2 = tube([vs.data.vertices[i * 5].co.copy() for i in range(27)], 0.0022, rb, 5); o += [ed, ed2]; mt = met('hmm', '#8a8c8e', 0.35, 1, 0.05)
    for s in (1, -1): o += [apply(lathe([(0.0200, 0), (0.0200, 0.004), (0.0170, 0.0065), (0.0085, 0.0070), (0.0075, 0.0095), (0, 0.0095)], look=rb, n=20), T(s * (A * 1.075), -0.012, 0.112) @ R(0, 90 * s, 0)), bx((0.004, 0.046, 0.026), (s * (A * 1.095), -0.028, 0.118), rb, b=0.0012), apply(cy(0.0050, 0.0012, (0, 0, 0), mt, n=8, b=0), T(s * (A * 1.075 + 0.0100), -0.012, 0.112) @ R(0, 90, 0))]
    ng = sheet(lambda u, v: (lambda a: Vector((A * (0.965 + 0.05 * math.sin(math.pi * v)) * math.cos(a), B * (0.965 + 0.05 * math.sin(math.pi * v)) * math.sin(a), 0.046 - 0.044 * v)))(math.radians(20 + 140 * u)), 16, 3, pad, (0.4, 0.05)); m = ng.modifiers.new('s', 'SOLIDIFY'); m.thickness = 0.010; m.offset = -1; realize(ng); o.append(ng); wb = weave('hmw', '#1c1e20', size=0.08); bk = pla('hmb', '#17181a', 0.5); o += [tube(curve([(s * A * 0.90, -0.020, 0.045), (s * A * 0.86, -0.050, 0.020), (s * 0.052, -0.088, 0.006), (0, -0.096, 0.0035)], 4), 1.0, wb, up=(0, 0.3, 1), profile=[(0.0090, 0.0009), (0.0090, -0.0009), (-0.0090, -0.0009), (-0.0090, 0.0009)]) for s in (1, -1)] + [bx((0.030, 0.024, 0.007), (0.040, -0.092, 0.0060), bk, (0, 0, 14), b=0.002)]
    q = os.path.join(ART, 'police_h.png'); a = AR.Art(700, 200, '#14181e'); a.text(350, 100, 'POLICE', 'archivo', 150, '#e4e6e8', w=640); AR.finish(a.done(), '', scuff=0.45, stain=0.1, fade=0.03, path=q)
    def lf(u, v): a_ = math.radians(270 + (u - .5) * 62); z = 0.186 + v * 0.032; w = pt(a_, z, 1.0); return w + Vector((math.cos(a_), math.sin(a_), 0.5)).normalized() * 0.0012
    lb = sheet(lf, 12, 3, printed('hml', q, rough=0.3), (1, 1)); uv = lb.data.uv_layers['src'].data
    for l, k in zip(lb.data.loops, uv): i, j = divmod(l.vertex_index, 4); k.uv = (i / 12, j / 3)
    lb['aspect'] = 3.5; isl(lb, 1.4); p.add(o, lb); p.clear('body', vs); p.ship(512, hold='two', ao=0.03, define=dict(two_sided=True), icon=dict(az=-32, el=14), budget=5000)


@item
def dust_mask():
    p = Item('dust_mask', 6); q = Pat('dms', 0.16, 0.16, 900); q.text(0.0, -0.016, 'N95', 'archivo', 0.011, '#2a4a8a'); q.text(0, -0.027, 'BREATHWELL 8200', 'condb', 0.0062, '#2a4a8a'); q.text(0, -0.0345, 'LOT 0614', 'cond', 0.0046, '#2a4a8a'); q.done(0.3); O = curve([(0, 0.066), (0.020, 0.056), (0.044, 0.030), (0.056, -0.006), (0.050, -0.038), (0.026, -0.058), (0, -0.064), (-0.026, -0.058), (-0.050, -0.038), (-0.056, -0.006), (-0.044, 0.030), (-0.020, 0.056)], 5, True); n = len(O)
    def f(u, v):
        i = u * n; k = int(i) % n; t = i - int(i); e = Vector(O[k][:2]).lerp(Vector(O[(k + 1) % n][:2]), t); r = v; z = 0.044 * (1 - r ** 2.3) ** 0.72 if r < 1 else 0; z += 0.0024 * math.exp(-((r - 0.66) / 0.035) ** 2) + 0.0016 * math.exp(-((r - 0.80) / 0.03) ** 2); nose = 0.010 * max(0, e.y / 0.066) ** 3 * r; return (e.x * r, e.y * r, max(0, z + nose * (1 - abs(r - .75) * 1.6) * (1 if r < 0.98 else .4)) + 0.0008 * N3(e.x * r * 30, e.y * r * 30))
    m = cl('dmc', 'polar_fleece', 0.06, '#dedbd0', q, rough=0.95, bump=0.0006, dc='#8a7a5c', dk=0.5, lo=0.8, hi=1.08, nk=0.5); hi = sheet(f, 180, 60, m, (1, 1)); lo = sheet(f, 30, 9, m, (1, 1))
    for o in (hi, lo):
        for l, t in zip(o.data.loops, o.data.uv_layers['src'].data): c = o.data.vertices[l.vertex_index].co; t.uv = (c.x, c.y)
    p.sculpt(hi, 0, low=lo); ins = sheet(lambda u, v: Vector(f(1 - u, v)) * 0.985 - Vector((0, 0, 0.0008)), 20, 4, look_of('dmi', color='#c8c0ac', rough=0.98, dirt=D_(0.5, 0.006, 0.4)), (0.1, 0.1)); ins['boost'] = 0.4; lip = tube([(x * 1.02, y * 1.02, 0.0016) for x, y in O[::2]], 0.0022, look_of('dml', color='#d8d4c6', rough=0.95, dirt=D_(0.5, 0.004, 0.4)), 5, closed=True); bt = BVHTree.FromObject(hi, bpy.context.evaluated_depsgraph_get()); z = lambda x, y: (lambda h: h.z if h else 0.002)(bt.ray_cast(Vector((x, y, 1)), Vector((0, 0, -1)))[0]); al = met_('dma', '#b8babc'); nc = strip([(-0.030, 0.026), (-0.016, 0.040), (0, 0.045), (0.016, 0.040), (0.030, 0.026)], [(-0.034, 0.030), (-0.018, 0.045), (0, 0.050), (0.018, 0.045), (0.034, 0.030)], z, al, [(0, 0.0003), (0.1, 0.0014), (0.9, 0.0014), (1, 0.0003)], 14, 0, noise_=0)
    el = look_of('dme', color='#c9a93a', rough=0.7, dirt=D_(0.4, 0.002, 0.4)); st = [(s * 0.053, y, 0.0035) for s in (1, -1) for y in (0.008, -0.022)]; o = [tube(curve([(-0.053, 0.008, 0.0035), (-0.078, 0.030, 0.0030), (-0.070, 0.084, 0.0024), (-0.010, 0.104, 0.0024), (0.056, 0.092, 0.0024), (0.082, 0.040, 0.0030), (0.053, 0.008, 0.0035)], 6), 1.0, el, up=(0, 0, 1), profile=[(0.0008, 0.0026), (0.0008, -0.0026), (-0.0008, -0.0026), (-0.0008, 0.0026)]), tube(curve([(-0.053, -0.022, 0.0035), (-0.084, -0.020, 0.0030), (-0.100, 0.020, 0.0024), (-0.086, 0.064, 0.0050), (-0.030, 0.082, 0.0050), (0.040, 0.076, 0.0050), (0.092, 0.050, 0.0050), (0.098, 0.004, 0.0024), (0.080, -0.026, 0.0030), (0.053, -0.022, 0.0035)], 5), 1.0, el, up=(0, 0, 1), profile=[(0.0008, 0.0026), (0.0008, -0.0026), (-0.0008, -0.0026), (-0.0008, 0.0026)])]; sg = met_('dmg', '#c8c8c4'); o += [bx((0.0060, 0.0009, 0.0009), (x, y, z(x * .96, y) + 0.0006), sg, b=0) for x, y, _ in st]; p.add(ins, lip, nc, o); p.ship(512, hold='small', ao=0.015, cage=0.003, define=dict(two_sided=True), icon=dict(az=-16, el=40))


# ------------------------------------------------------------------ armour
VEST = [(-0.052, 0.205), (-0.075, 0.232), (-0.125, 0.228), (-0.128, 0.170), (-0.108, 0.120), (-0.112, 0.086), (-0.150, 0.066), (-0.168, 0.050), (-0.170, -0.090), (-0.166, -0.180), (-0.140, -0.222), (0.0, -0.232), (0.140, -0.222), (0.166, -0.180), (0.170, -0.090), (0.168, 0.050), (0.150, 0.066), (0.112, 0.086), (0.108, 0.120), (0.128, 0.170), (0.125, 0.228), (0.075, 0.232), (0.052, 0.205), (0.034, 0.168), (0.0, 0.156), (-0.034, 0.168)]
def panel(p, lk, T_, seed, D=0.030, dsp=None, back=None, z=0.0, outline=VEST, lowstep=0.036):
    f = dsp or (lambda x, y, h: 0.0030 * wrinkle(x, y, seed)); a = puffy(outline, T_, lk, 0.0060, D, f, back=back); b = puffy(outline, T_, lk, lowstep, D, f, sm=3, back=back); [apply(o, T(0, 0, z)) for o in (a, b)]; return a, b


@item
def police_vest():
    p = Item('police_vest', 3); nv = dict(rough=0.92, dk=0.5, dc='#5a4c38', nk=1.0, lo=0.6, hi=1.35, wear=dict(color='#5a6068', rough=0.95, r=0.0022, k=0.4)); q = Pat('pvs', 0.40, 0.52, 1300); b = Pat('x', 0.1, 0.1, 100); O = [tuple(v) for v in curve(VEST, 6, True)]; c0 = '#0c0f14'; q.stitch(closed(inset2(O, 0.010)), '#3a4250'); q.stitch(closed(inset2(O, 0.014)), '#3a4250'); q.groove(closed(inset2(O, 0.012)), 0.0020, 45); q.done(); m = cl('pvc', 'hessian_380', 0.045, '#1a202a', q, **nv); m2 = cl('pvb', 'hessian_380', 0.045, '#161a22', None, **nv); a2, b2 = panel(p, m2, 0.024, 4, z=0.0); [apply(o, T(0.010, 0.022, 0) @ S(1.02, 1.02, 1)) for o in (a2, b2)]; a1, b1 = panel(p, m, 0.036, 9, z=0.020); lo = join([b1, b2]); prune(lo, 60); hi = join([a1, a2]); p.sculpt(hi, 0, low=lo); bt = BVHTree.FromObject(hi, bpy.context.evaluated_depsgraph_get()); z = lambda x, y: (lambda h: h.z if h else 0.02)(bt.ray_cast(Vector((x, y, 1)), Vector((0, 0, -1)))[0])
    f = os.path.join(ART, 'police_v.png'); a = AR.Art(900, 260, '#12161d'); a.rect(8, 8, 892, 252, None, '#3a4048', 5); a.text(450, 134, 'POLICE', 'archivo', 200, '#dfe2e4', w=820); AR.finish(a.done(), '', scuff=0.35, stain=0.25, fade=0.05, path=f)
    def lay_(f_, x, y, w, h, nm, nx=8, ny=4, dz=0.0016): o = sheet(lambda u, v: (x + (u - .5) * w, y + (v - .5) * h, 0), nx, ny, printed(nm, f_, rough=0.75, fibre=0.7, dirt=D_(0.4, 0.003, 0.4)), (1, 1)); uv = o.data.uv_layers['src'].data; [setattr(k, 'uv', (divmod(l.vertex_index, ny + 1)[0] / nx, divmod(l.vertex_index, ny + 1)[1] / ny)) for l, k in zip(o.data.loops, uv)]; o['aspect'] = w / h; isl(o, 1.5); return deform(o, lambda v: Vector((v.x, v.y, z(v.x, v.y) + dz)))
    p.add(lay_(f, 0, 0.076, 0.205, 0.060, 'pvl')); wb = cl('pvw', 'hessian_380', 0.03, '#10141a', rough=0.9, dk=0.4, dc='#5a4c38'); nk = pla('pvk', '#101216', 0.5, '#4a4e54', 0.4); web = [strip([(-0.150, y - 0.0125), (0, y - 0.0125), (0.150, y - 0.0125)], [(-0.150, y + 0.0125), (0, y + 0.0125), (0.150, y + 0.0125)], z, wb, [(0, 0.0008), (0.06, 0.0034), (0.94, 0.0034), (1, 0.0008)], 16, 0) for y in (0.020, -0.022, -0.064)]; p.add(web)
    def pouch(x, y, w, d, h, fl=True): zz = z(x, y); a_ = pillow((w, d, h), (x, y, zz + h * 0.30), m2, puff=0.32, crease=0.003, n=16, seed=int(x * 99) % 7, power=6.0); b_ = pillow((w, d, h), (x, y, zz + h * 0.30), m2, puff=0.32, crease=0.003, n=6, seed=int(x * 99) % 7, power=6.0); p.sculpt(a_, 0, low=b_); fl_ = strip([(x - w * .47, y + d * .46), (x + w * .47, y + d * .46)], [(x - w * .47, y - d * .10), (x + w * .47, y - d * .10)], lambda X, Y: zz + h * 0.80 * (1 - (abs(X - x) / (w * .55)) ** 6) ** .5 * (1 - (abs(Y - y) / (d * .56)) ** 6) ** .5, m2, [(-0.08, -0.008), (0, 0.0024), (0.5, 0.0040), (1.0, 0.0030)], 6, 0.0016); sn = apply(lathe([(0.0062, 0), (0.0058, 0.0014), (0.0030, 0.0022), (0, 0.0022)], look=nk, n=12), T(x, y + d * 0.02, zz + h * 0.80 + 0.0036)); return [fl_, sn]
    p.add([pouch(x, -0.132, 0.072, 0.100, 0.044) for x in (-0.094, -0.012)], pouch(0.082, -0.140, 0.090, 0.082, 0.036)); rb = curve([(0.098, 0.205, 0), (0.098, 0.150, 0), (0.094, 0.110, 0)], 5); p.add([strip([(s * 0.082, 0.228), (s * 0.080, 0.150)], [(s * 0.118, 0.226), (s * 0.112, 0.150)], z, wb, [(0, 0.0010), (0.08, 0.0040), (0.92, 0.0040), (1, 0.0010)], 6, 0) for s in (1, -1)], [bx((0.044, 0.018, 0.0065), (s * 0.097, 0.148, z(s * 0.097, 0.148) + 0.004), nk, b=0.0015) for s in (1, -1)], tag(z, 0.096, 0.030, 0.050, 0.022, neck_tag('LEVEL IIIA', 'SIZE L', '#c8c4b4', '#1a1a1a', 'vtag'), name='vtag', dz=0.0050)); p.ship(512, hold='two', ao=0.03, cage=0.008, define=dict(two_sided=True), icon=dict(az=-18, el=58), budget=5500)


def inset2(P, d):
    """a closed outline drawn in along its own normals"""
    c = Vector((sum(a for a, *_ in P) / len(P), sum(q[1] for q in P) / len(P))); n = len(P); out = []; A = sum(P[i][0] * P[(i + 1) % n][1] - P[(i + 1) % n][0] * P[i][1] for i in range(n)); s = 1 if A > 0 else -1
    for i in range(n): t = (Vector(P[(i + 1) % n][:2]) - Vector(P[i - 1][:2])).normalized(); out.append((P[i][0] - t.y * d * s, P[i][1] + t.x * d * s))
    return out


@item
def scrap_armor():
    p = Item('scrap_armor', 3); m = hide_look('sal', ((0.34, '#3a2212'), (0.5, '#5c3a20'), (0.66, '#7a5230')), None, 0.65, grain=380, bump=0.0020, dk=0.6); a2, b2 = panel(p, m, 0.018, 4, D=0.016); [apply(o, T(-0.008, 0.024, 0) @ S(1.03, 1.02, 1)) for o in (a2, b2)]; a1, b1 = panel(p, m, 0.022, 7, D=0.018, z=0.014); lo = join([b1, b2]); prune(lo, 60); hi = join([a1, a2]); p.sculpt(hi, 0, low=lo); bt = BVHTree.FromObject(hi, bpy.context.evaluated_depsgraph_get()); z = lambda x, y: (lambda h: h.z if h else 0.012)(bt.ray_cast(Vector((x, y, 1)), Vector((0, 0, -1)))[0])
    f = os.path.join(ART, 'sign.png'); a = AR.Art(800, 700, '#a3211b'); a.text(560, 330, 'STOP', 'archivo', 400, '#e8e4da', rot=8); a.line([(0, 60), (800, 0)], '#e8e4da', 34); AR.finish(a.done(), '', scuff=0.9, stain=0.5, fade=0.15, path=f); k = dict(wear=dict(color='#8a8c8a', rough=0.4, metal=0.9, r=0.0024, k=0.55), dirt=dict(color='#3a2414', k=0.6, dist=0.008, haze=0.3)); sg = printed('sas', f, under=('#8a7a6a', 0.55, 0.7), rough=0.42, metal=0.2, crinkle=0.2, **k); g1 = met('sa1', '#84888a', 0.42, 0.9, 0.06, 0.6, '#b8baba', 0.45, 0.002, scale=9); g2 = look('sa2', scan='rusty_metal_sheet', size=0.35, rough=0.62, metal=0.6, dirt=D_(0.5, 0.006, 0.3), wear=dict(color='#8c8a86', rough=0.4, metal=1, r=0.002, k=0.4)); g3 = look('sa3', color='#4a5f4a', rough=0.5, dirt=D_(0.6, 0.006, 0.4), wear=dict(color='#7a6a5c', rough=0.6, metal=0.6, r=0.002, k=0.6, spots=0.2), rust=dict(k=0.30, scale=12)); rv = met('sar', '#9a9c9a', 0.35, 1, 0.10); o = []
    def plate_(P, lk, h0, bow, rz=0, pic=False, hem=0.0026):
        n_ = len(P); c = Vector((sum(q[0] for q in P) / n_, sum(q[1] for q in P) / n_)); q = plate(P, 0.0024, lk, b=0, rot=(90, 0, 0)); 
        if sum(1 for v in q.data.vertices if abs(v.co.y - P[0][1]) < 1e-4) == 0: apply(q, S(1, -1, 1)); q.data.flip_normals()
        x0, x1 = min(a for a, _ in P), max(a for a, _ in P); y0, y1 = min(b for _, b in P), max(b for _, b in P); bm = bmesh.new(); bm.from_mesh(q.data)
        for t in np.linspace(x0, x1, 9)[1:-1]: bmesh.ops.bisect_plane(bm, geom=bm.verts[:] + bm.edges[:] + bm.faces[:], plane_co=(t, 0, 0), plane_no=(1, 0, 0))
        for t in np.linspace(y0, y1, 5)[1:-1]: bmesh.ops.bisect_plane(bm, geom=bm.verts[:] + bm.edges[:] + bm.faces[:], plane_co=(0, t, 0), plane_no=(0, 1, 0))
        bm.to_mesh(q.data); bm.free(); zt = lambda x, y: h0 + bow * (1 - ((x - c.x) / ((x1 - x0) / 2)) ** 2) + 0.0014 * N3(x * 26, y * 26, h0 * 99); deform(q, lambda v: Vector((v.x, v.y, v.z + zt(v.x, v.y)))); smooth(q, 30)
        if pic: uv = q.data.uv_layers['src'].data; [setattr(t, 'uv', ((q.data.vertices[l.vertex_index].co.x - x0) / (x1 - x0), (q.data.vertices[l.vertex_index].co.y - y0) / (y1 - y0))) for l, t in zip(q.data.loops, uv)]
        o.append(q); R_ = inset2([*P], 0.010); o.extend(apply(lathe([(0.0056, 0), (0.0052, 0.0022), (0.0034, 0.0040), (0, 0.0046)], look=rv, n=9), T(x, y, zt(x, y) + 0.0011)) for x, y in R_)
    H = z(0, 0); plate_([(-0.128, 0.052), (-0.118, 0.092), (0.014, 0.112), (0.026, 0.030), (-0.010, 0.000), (-0.132, 0.004)], sg, H + 0.004, 0.008, pic=True); plate_([(0.012, 0.104), (0.104, 0.094), (0.134, 0.050), (0.132, -0.028), (0.040, -0.036), (0.006, 0.020)], g1, H + 0.009, 0.008); plate_([(-0.140, 0.008), (0.050, 0.014), (0.058, -0.092), (-0.030, -0.104), (-0.142, -0.090)], g2, H + 0.010, 0.010); plate_([(0.030, -0.024), (0.140, -0.018), (0.146, -0.110), (0.024, -0.120)], g3, H + 0.015, 0.006); plate_([(-0.146, -0.082), (0.146, -0.096), (0.142, -0.188), (0.020, -0.206), (-0.138, -0.190)], g1, H + 0.005, 0.012); st = hide_look('sab', ((0.34, '#2a180c'), (0.5, '#432814'), (0.66, '#5a3a20')), None, 0.6, grain=600)
    for s in (1, -1): o += [strip([(s * 0.084, 0.226), (s * 0.080, 0.112)], [(s * 0.112, 0.224), (s * 0.104, 0.112)], z, st, [(0, 0.0012), (0.1, 0.0042), (0.9, 0.0042), (1, 0.0012)], 6, 0), apply(tube([(0.018 * a, 0.012 * b, 0) for a, b in ((-1, -1), (1, -1), (1, 1), (-1, 1))], 0.0020, rv, 5, closed=True), T(s * 0.094, 0.160, z(s * 0.094, 0.160) + 0.0060)), bx((0.0024, 0.026, 0.0024), (s * 0.094, 0.162, z(s * 0.094, 0.160) + 0.0072), rv, b=0)]
    p.add(o); p.ship(512, hold='two', ao=0.03, cage=0.006, define=dict(two_sided=True), icon=dict(az=-18, el=58), budget=5500)


if __name__ == '__main__': go()
