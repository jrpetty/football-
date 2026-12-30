"""Six vehicles: bodywork lofted from curves, then opened up with real gaps, wells, windows and lamp housings; seats, dash,
wheels with tread, glass and lamps. Every opaque part of a car is baked into one 2k sheet whose alpha says where the paint is.
  <blender python> cars.py [sedan hatchback pickup van police wreck] [--preview]
Lengths here are the game's: x to the car's left, h up, s forward. Sizes, wheel positions and the steering wheel's place match
WHEELS, HELM, LAMPS in scripts/veh_model.gd and HULLS in scripts/veh_car.gd."""
from kit import *
import kit
import car_bay
from mathutils.bvhtree import BVHTree

PREVIEW = '--preview' in sys.argv
BODY, WHEEL, HELM, INSIDE, TAIL = 0, 1, 2, 3, 4
OPENS = ['hood', 'boot', 'boot2', 'door_fl', 'door_fr', 'door_rl', 'door_rr']; PART = {k: 10 + i for i, k in enumerate(OPENS)}          # what comes off or swings


def V(x, h, s): return Vector((x, -s, h))


def pch(*pts):
    """a smooth curve through (x, y) points that never overshoots"""
    p = sorted(pts); x = [float(a) for a, _ in p]; y = [float(b) for _, b in p]; n = len(x)
    if n == 1: return lambda q: y[0]
    d = [(y[i + 1] - y[i]) / (x[i + 1] - x[i]) for i in range(n - 1)]; m = [d[0]] + [0.0 if d[i - 1] * d[i] <= 0 else 2 * d[i - 1] * d[i] / (d[i - 1] + d[i]) for i in range(1, n - 1)] + [d[-1]]
    def f(q):
        if q <= x[0]: return y[0]
        if q >= x[-1]: return y[-1]
        i = next(k for k in range(n - 1) if q <= x[k + 1]); w = x[i + 1] - x[i]; t = (q - x[i]) / w
        return (2 * t ** 3 - 3 * t * t + 1) * y[i] + (t ** 3 - 2 * t * t + t) * w * m[i] + (-2 * t ** 3 + 3 * t * t) * y[i + 1] + (t ** 3 - t * t) * w * m[i + 1]
    return f


def fillet(poly, r, n=5):
    """round the corners of a polygon; r is one radius or one per corner"""
    out = []; m = len(poly)
    for i in range(m):
        p = np.array(poly[i], float); a = np.array(poly[i - 1], float); b = np.array(poly[(i + 1) % m], float); q = r[i] if isinstance(r, (list, tuple)) else r
        u = a - p; v = b - p; lu, lv = np.linalg.norm(u), np.linalg.norm(v); u /= lu; v /= lv; k = min(q, lu * 0.48, lv * 0.48)
        for j in range(n + 1): t = j / n; out.append(tuple(p + u * k * (1 - t) ** 2 + v * k * t ** 2))
    return out


def dense(poly, step=0.03, closed=True):
    out = []; m = len(poly)
    for i in range(m if closed else m - 1):
        a = np.array(poly[i], float); b = np.array(poly[(i + 1) % m], float); L = np.linalg.norm(b - a); k = max(1, int(math.ceil(L / step)))
        if L < 1e-5: continue
        out += [tuple(a + (b - a) * j / k) for j in range(k)]
    if not closed: out.append(tuple(poly[-1]))
    return out


def rings(rs, look=None, close=(True, True), angle=40, uv=None):
    """skin over rings of equal length, ends closed with fans"""
    bm = bmesh.new(); R_ = [[bm.verts.new(p) for p in r] for r in rs]
    for a, b in zip(R_, R_[1:]):
        for k in range(len(a)):
            q = [a[k], a[(k + 1) % len(a)], b[(k + 1) % len(a)], b[k]]
            if (q[0].co - q[1].co).length + (q[2].co - q[3].co).length < 1e-7: continue
            bm.faces.new(q)
    for r, on in ((R_[0], close[0]), (R_[-1], close[1])):
        if on: bm.faces.new(r)
    bmesh.ops.remove_doubles(bm, verts=bm.verts, dist=1e-5); bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    if all(close) and bm.calc_volume(signed=True) < 0: bmesh.ops.reverse_faces(bm, faces=bm.faces)          # inside out makes a boolean do the opposite
    o = new_obj('skin', bm, look); smooth(o, angle); return o


# ------------------------------------------------------------------ the two big shapes
def lower(c, look):
    s0, s1 = c['ends']; N = []
    rf, rr = c.get('rf', 0.11), c.get('rr', 0.09); k = 10
    N += [s0 + rr * (1 - math.cos(math.pi / 2 * i / k)) for i in range(k)]; m = int((s1 - s0 - rf - rr) / 0.055); N += [s0 + rr + (s1 - s0 - rf - rr) * i / m for i in range(m + 1)]
    N += [s1 - rf + rf * math.sin(math.pi / 2 * i / k) for i in range(1, k + 1)]
    zb, zw, zs, zt, w = [pch(*c[q]) for q in ('zb', 'zw', 'zs', 'zt', 'w')]; p = c.get('crown', 2.7); lo, up = c.get('tuck', 0.07), c.get('tumble', 0.03)
    def half(s):
        W = w(s); a, b, t, q = zb(s), zw(s), zs(s), zt(s)
        for e, r in ((s - (s1 - rf), rf), ((s0 + rr) - s, rr)):
            if e > 0: d = r - math.sqrt(max(0.0, r * r - e * e)); W -= d; t -= d * 0.32; q -= d * 0.42; a += d * 0.3
        fl = sum(c.get('flare', 0.0) * math.exp(-((s - sw) / 0.40) ** 2) for sw in c['wheels'])
        pts = [(0, a), (W * 0.45, a), (W * 0.80, a)]
        for i in range(15):
            f = i / 14; z = a + (t - a) * f; zk = (b - a) / (t - a)
            x = W - lo * max(0.0, (zk - f) / zk) ** 2.4 - up * max(0.0, (f - zk) / (1 - zk)) ** 1.8 + fl * math.exp(-((f - zk) / 0.5) ** 2)
            pts.append((x, z))
        xs = pts[-1][0]
        for i in range(1, 12):
            f = math.pi / 2 * i / 11; pts.append((xs * math.cos(f) ** (2 / p) if i < 11 else 0.0, t + (q - t) * math.sin(f) ** (2 / p)))
        return pts
    bf, br = c.get('bowf', 0.07), c.get('bowr', 0.04); out = []
    for s in N:
        h = half(s); ring = [(x, z) for x, z in h] + [(-x, z) for x, z in h[-2:0:-1]]
        ef = max(0.0, 1 - (s1 - s) / 0.5) ** 2; er = max(0.0, 1 - (s - s0) / 0.4) ** 2
        out.append([V(x, z, s - bf * ef * (x / 0.85) ** 2 + br * er * (x / 0.85) ** 2 - c.get('rakef', 0.0) * ef * (z - 0.6)) for x, z in ring])
    for r, s in ((out[0], -1), (out[-1], 1)):                    # soften the end faces with rings of their own
        cen = sum(r, Vector()) / len(r); add = []
        for q in (0.8, 0.55, 0.3, 0.1): add.append([Vector((cen.x + (v.x - cen.x) * q, v.y - s * (0.055 * (1 - q * q)) * 0.25 + (0.0), cen.z + (v.z - cen.z) * q)) for v in r])
        # keep the bow: the middle of the face stands proud of its corners
        for ring, q in zip(add, (0.8, 0.55, 0.3, 0.1)):
            for v, e in zip(ring, r): x = v.x; B = (bf if s > 0 else br); v.y = (e.y - s * B * (e.x / 0.85) ** 2) + s * B * (x / 0.85) ** 2
        if s < 0: out = add[::-1] + out
        else: out = out + add
    return rings(out, look, angle=50)


def plan_ring(hw, sf, sr, rc, bow, bowr, tp, nf=14, ns=26, nc=5):
    """a rounded rectangle seen from above: x half width, s from sr to sf"""
    P = []
    P += [(-hw + rc + (2 * hw - 2 * rc) * i / nf, sf) for i in range(nf + 1)]
    P += [(hw - rc + rc * math.sin(math.pi / 2 * i / nc), sf - rc + rc * math.cos(math.pi / 2 * i / nc)) for i in range(1, nc)]
    P += [(hw, sf - rc + (sr - sf + 2 * rc) * i / ns) for i in range(ns + 1)]
    P += [(hw - rc + rc * math.cos(math.pi / 2 * i / nc), sr + rc - rc * math.sin(math.pi / 2 * i / nc)) for i in range(1, nc)]
    P += [(hw - rc - (2 * hw - 2 * rc) * i / nf, sr) for i in range(nf + 1)]
    P += [(-hw + rc - rc * math.sin(math.pi / 2 * i / nc), sr + rc - rc * math.cos(math.pi / 2 * i / nc)) for i in range(1, nc)]
    P += [(-hw, sr + rc + (sf - sr - 2 * rc) * i / ns) for i in range(ns + 1)]
    P += [(-hw + rc - rc * math.cos(math.pi / 2 * i / nc), sf - rc + rc * math.sin(math.pi / 2 * i / nc)) for i in range(1, nc)]
    out = []; mid, hl = (sf + sr) / 2, (sf - sr) / 2
    for x, s in P:
        t = (s - mid) / hl; u = x / hw
        out.append((x * (1 - 0.028 * t * t) * (1 - tp * (0.5 - 0.5 * t)), s - (bow * u * u * max(0.0, t) ** 3) + bowr * u * u * max(0.0, -t) ** 3))
    return out


def house(c, look, inset=0.0):
    g = c['house']; h0, h1 = g['h0'], g['h1']; hw, sf, sr = pch(*g['hw']), pch(*g['sf']), pch(*g['sr']); r = g.get('r', 0.06); crown = g.get('crown', 0.035); rc = g.get('rc', 0.11)
    out = []; lo = h0 - (0.10 if inset == 0 else 0.045)
    gf, gr, gw = [(q(h1) - q(h1 - 0.08)) / 0.08 for q in (sf, sr, hw)]                          # over the edge the roof carries on along the slope of the glass
    def ring(h, k_in=0.0, up=0.0): H = max(h, h0); e = up * max(0.0, 1 - 0.35 * up / r); return [V(x, h + up, s) for x, s in plan_ring(hw(H) - inset - k_in + gw * e, sf(H) - inset * 1.25 - k_in + gf * e, sr(H) + inset * 1.25 + k_in + gr * e, max(0.03, rc - inset * 0.5 - k_in * 0.6), g.get('bow', 0.1), g.get('bowr', 0.06), g.get('tp', 0.05))]
    n = 9; out += [ring(lo)] + [ring(h0 + (h1 - h0) * i / n) for i in range(n + 1)]
    out += [ring(h1, r * (1 - math.cos(a)), r * math.sin(a) - (inset if inset else 0) * math.sin(a)) for a in [math.pi / 2 * i / 4 for i in range(1, 5)]]
    top = out[-1]; cen = sum(top, Vector()) / len(top)
    for k in (0.93, 0.8, 0.6, 0.38, 0.15): out.append([Vector((cen.x + (v.x - cen.x) * k, cen.y + (v.y - cen.y) * k, v.z + crown * (1 - k * k))) for v in top])
    return rings(out, look, angle=50)


class Skin:
    """the smooth outside, asked where a line meets it"""
    def __init__(s, objs):
        vs, fs, ns = [], [], []
        for o in objs:
            b = len(vs); me = o.data; vs += [v.co.copy() for v in me.vertices]; ns += [v.normal.copy() for v in me.vertices]
            me.calc_loop_triangles(); fs += [tuple(b + i for i in t.vertices) for t in me.loop_triangles]
        s.v, s.f, s.n = vs, fs, ns; s.t = BVHTree.FromPolygons(vs, fs)
    def normal(s, p, i):
        a, b, c = (s.v[k] for k in s.f[i]); v0, v1, v2 = b - a, c - a, p - a; d00, d01, d11, d20, d21 = v0.dot(v0), v0.dot(v1), v1.dot(v1), v2.dot(v0), v2.dot(v1); q = d00 * d11 - d01 * d01
        if abs(q) < 1e-14: return (b - a).cross(c - a).normalized()
        v = (d11 * d20 - d01 * d21) / q; w = (d00 * d21 - d01 * d20) / q; n = [s.n[k] for k in s.f[i]]; return (n[0] * (1 - v - w) + n[1] * v + n[2] * w).normalized()
    def hit(s, kind, a, b):
        o, d = {'side': (V(3, b, a), Vector((-1, 0, 0))), 'front': (V(a, b, 5), Vector((0, 1, 0))), 'rear': (V(a, b, -5), Vector((0, -1, 0))), 'top': (V(a, 4, b), Vector((0, 0, -1)))}[kind]
        p, n, i, _ = s.t.ray_cast(o, d)
        if p is None:                                           # just off the edge: the nearest place there is
            m = {'side': V(0.7, b, a), 'front': V(a, b, 2.2), 'rear': V(a, b, -2.2), 'top': V(a, 1.0, b)}[kind]; p, n, i, _ = s.t.find_nearest(m)
        return p, s.normal(p, i)


def rail(sk, kind, path, sect, look, closed=False, lift=0.0, angle=40, soft=1):
    """run a cross-section [(across, out), ...] along a line drawn on the skin"""
    H = [sk.hit(kind, *q) for q in path]; n = len(H); P = [p + m * lift for p, m in H]; M = [m for _, m in H]
    for _ in range(soft): M = [(M[i - 1 if (i or closed) else 0] + M[i] * 2 + M[(i + 1) % n if (i < n - 1 or closed) else n - 1]).normalized() for i in range(n)]
    out = []
    for i in range(n):
        a = P[i - 1] if (i or closed) else P[0]; b = P[(i + 1) % n] if (i < n - 1 or closed) else P[-1]; t = (b - a).normalized(); m = (M[i] - t * M[i].dot(t)).normalized(); x = t.cross(m)
        out.append([P[i] + x * u + m * v for u, v in sect])
    if closed: out.append([v.copy() for v in out[0]])
    return rings(out, look, (not closed, not closed), angle)


def fill(sk, kind, outline, look, off=0.0, grow=0.0, ks=(1, 0.72, 0.36, 0.06)):
    """a patch of the skin inside an outline"""
    c = np.mean(outline, 0); out = []
    for k in ks:
        r = []
        for q in outline:
            d = np.array(q) - c; L = np.linalg.norm(d); p, n = sk.hit(kind, *(c + d * k * (1 + grow / max(L, 1e-6)))); r.append(p + n * off)
        out.append(r)
    o = rings(out, look, (False, True), 60)
    axis = {'side': Vector((1, 0, 0)), 'front': Vector((0, -1, 0)), 'rear': Vector((0, 1, 0)), 'top': Vector((0, 0, 1))}[kind]
    if sum((p.normal * p.area for p in o.data.polygons), Vector()).dot(axis) < 0: o.data.flip_normals()
    return o


def prism(sk, kind, outline, d0, d1, look, taper=1.0, follow=True):
    """a block along the line of sight from d0 outside the skin to d1 inside it (or, not following, between two absolute places)"""
    ax = {'side': Vector((1, 0, 0)), 'front': Vector((0, -1, 0)), 'rear': Vector((0, 1, 0)), 'top': Vector((0, 0, 1))}[kind]; c = np.mean(outline, 0); a, b = [], []
    for q in outline:
        q2 = c + (np.array(q) - c) * taper
        if follow: p = sk.hit(kind, *q)[0]; a.append(p + ax * d0); e = p - ax * d1; f = sk.hit(kind, *q2)[0] - ax * d1; b.append(f)
        else:
            base = {'side': lambda q: V(0, q[1], q[0]), 'front': lambda q: V(q[0], q[1], 0), 'rear': lambda q: V(q[0], q[1], 0), 'top': lambda q: V(q[0], 0, q[1])}[kind]; a.append(base(q) + ax * d0); b.append(base(q2) + ax * d1)
    return rings([a, b], look, angle=30)


GAP = [(-0.0028, -0.016), (0.0028, -0.016), (0.0028, 0.012), (-0.0028, 0.012)]
def gap(sk, kind, path, look, closed=True, sect=GAP): return rail(sk, kind, path, sect, look, closed)


def renormal(o, sk):
    """after all the cutting: the shading of the uncut skin wherever a face still lies on it"""
    me = o.data; nm = [None] * len(me.loops); cn = [n.vector.copy() for n in me.corner_normals]
    for p in me.polygons:
        c, n0, i, d = sk.t.find_nearest(p.center)
        on = d is not None and d < 0.0015 and sk.normal(c, i).dot(p.normal) > 0.86
        for l in p.loop_indices:
            nm[l] = cn[l]
            if on:
                v = me.vertices[me.loops[l].vertex_index].co; q, _, j, e = sk.t.find_nearest(v)
                if q is not None and e < 0.0015:
                    n = sk.normal(q, j)
                    if n.dot(p.normal) > 0.8: nm[l] = n
    me.normals_split_custom_set(nm); return o


# ------------------------------------------------------------------ wheels
def wheel(kind, r, w, L, flat=0.0, budget=2700):
    """standing on X, outside face towards +x; r = rolling radius, w = tyre width"""
    rim = {'cap': 0.62, 'alloy': 0.66, 'steel': 0.60, 'cop': 0.63}[kind] * r; h = w / 2; seg = 72; bm = bmesh.new()
    prof = [(rim - 0.004, -h * 0.70), (rim + 0.012, -h * 0.86), (r * 0.80, -h * 1.0), (r * 0.88, -h * 1.0), (r * 0.955, -h * 0.93), (r * 0.985, -h * 0.80)]
    n = 4
    for i in range(n):                                           # ribs with grooves between
        a = -0.76 + 1.52 * i / n; b = -0.76 + 1.52 * (i + 1) / n; g = 0.045
        prof += [(r, h * (a + g)), (r, h * (b - g))]
        if i < n - 1: prof += [(r - 0.0075, h * (b - g * 0.6)), (r - 0.0075, h * (b + g * 0.6))]
    prof += [(r * 0.985, h * 0.80), (r * 0.955, h * 0.93), (r * 0.915, h * 0.99), (r * 0.91, h * 1.012), (r * 0.80, h * 1.012), (r * 0.79, h * 0.985), (rim + 0.030, h * 0.93), (rim + 0.012, h * 0.86), (rim - 0.004, h * 0.70)]
    R_ = []
    for k in range(seg):
        a = math.tau * k / seg; cut_ = k % 2 == 0; row = []
        for q, x in prof:
            shoulder = abs(x) > h * 0.60 and q > r * 0.94
            q2 = q - (0.0068 if cut_ and shoulder else 0.0); row.append(bm.verts.new((x + (0.0025 if cut_ else -0.0025), q2 * math.sin(a), q2 * math.cos(a))))
        R_.append(row)
    for k in range(seg):
        for i in range(len(prof) - 1): bm.faces.new((R_[k][i], R_[k][i + 1], R_[(k + 1) % seg][i + 1], R_[(k + 1) % seg][i]))
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces); ty = new_obj('tyre', bm, L['tyre']); smooth(ty, 32); box_uv(ty); P = [ty]
    X = (0, 90, 0); lp = lambda pr, lk, n=48, ang=30: lathe(pr, look=lk, rot=X, n=n, angle=ang)          # the profile's z runs along +x
    P.append(lp([(rim * 0.98, -h * 0.80), (rim * 0.90, -h * 0.70), (rim * 0.88, h * 0.35)], L['steel'], 40))       # barrel
    P.append(lp([(0, -h * 0.30), (0.13, -h * 0.30), (0.145, -h * 0.25), (0.145, -h * 0.1), (0, -h * 0.1)], L['disc'], 32))
    if kind == 'cap':
        P.append(lp([(rim + 0.006, h * 0.83), (rim + 0.008, h * 0.90), (rim * 0.98, h * 0.93), (rim * 0.93, h * 0.88), (rim * 0.86, h * 0.90)], L['hub'], 48))
        d = lp([(rim * 0.865, h * 0.84), (rim * 0.87, h * 0.905), (rim * 0.70, h * 0.985), (rim * 0.40, h * 1.02), (rim * 0.24, h * 1.03), (rim * 0.21, h * 1.0), (rim * 0.17, h * 0.99), (rim * 0.13, h * 1.03), (0, h * 1.04), (0, h * 0.7), (rim * 0.5, h * 0.72)], L['hub'], 56)
        for i in range(12):
            t = cyl(rim * 0.075, 0.08, look=L['dark'], n=14, b=0); apply(t, R(i * 30, 0, 0) @ T(h * 0.95, 0, rim * 0.665) @ S(1, 0.62, 1.5) @ R(0, 90, 0)); cut(d, t)
        smooth(d, 30); P.append(d)
    elif kind in ('steel', 'cop'):
        lk = L['steelp']; P.append(lp([(rim + 0.004, h * 0.82), (rim + 0.007, h * 0.89), (rim * 0.98, h * 0.92), (rim * 0.93, h * 0.84), (rim * 0.90, h * 0.55), (rim * 0.86, h * 0.35)], lk, 48))
        d = lp([(rim * 0.90, h * 0.30), (rim * 0.90, h * 0.36), (rim * 0.78, h * 0.42), (rim * 0.66, h * 0.62), (rim * 0.55, h * 0.64), (rim * 0.42, h * 0.50), (rim * 0.30, h * 0.52), (0, h * 0.52), (0, h * 0.40), (rim * 0.4, h * 0.38)], lk, 56)
        for i in range(8 if kind == 'steel' else 12):
            t = cyl(rim * (0.075 if kind == 'steel' else 0.05), 0.09, look=L['dark'], n=14, b=0); apply(t, R(i * (45 if kind == 'steel' else 30), 0, 0) @ T(h * 0.5, 0, rim * 0.73) @ R(0, 90, 0)); cut(d, t)
        smooth(d, 30); P.append(d)
        if kind == 'steel':
            P.append(lp([(0.036, h * 0.50), (0.036, h * 0.80), (0.030, h * 0.88), (0, h * 0.90)], L['chrome'], 28))
            for i in range(6): a = math.tau * i / 6; P.append(cyl(0.0095, 0.02, (h * 0.58, 0.062 * math.sin(a), 0.062 * math.cos(a)), L['chrome'], X, 6, b=0.0015))
        else: P.append(lp([(rim * 0.46, h * 0.50), (rim * 0.47, h * 0.66), (rim * 0.43, h * 0.76), (rim * 0.30, h * 0.84), (0, h * 0.88)], L['chrome'], 36))
    else:                                                        # five spokes cast in one with the rim
        P.append(lp([(rim + 0.006, h * 0.84), (rim + 0.008, h * 0.91), (rim * 0.985, h * 0.94), (rim * 0.94, h * 0.90), (rim * 0.90, h * 0.62), (rim * 0.88, h * 0.4)], L['alloy'], 48))
        for i in range(5):
            sp = plate([(-0.030, 0.02), (0.030, 0.02), (0.021, rim * 0.55), (0.026, rim * 0.93), (-0.026, rim * 0.93), (-0.021, rim * 0.55)], 0.030, L['alloy'], b=0.007, seg=3); apply(sp, R(i * 72, 0, 0) @ T(h * 0.62, 0, 0) @ R(0, 5, 0) @ R(0, 0, 90)); P.append(sp)
            a = math.tau * (i + 0.5) / 5; P.append(cyl(0.008, 0.016, (h * 0.72, 0.045 * math.sin(a), 0.045 * math.cos(a)), L['chrome'], X, 6, b=0.001))
        P.append(lp([(0.068, h * 0.45), (0.066, h * 0.72), (0.058, h * 0.76), (0.034, h * 0.76), (0.030, h * 0.83), (0, h * 0.85)], L['alloy'], 32))
    P.append(cyl(0.0035, 0.03, (h * 0.86, 0, rim * 0.80), L['dark'], (0, 60, 0), 8, b=0))
    o = join(P)
    decimate(o, budget); smooth(o, 34)
    if flat:                                                     # no air: the bottom squashed and spread
        for v in o.data.vertices:
            d = (-r + flat) - v.co.z
            if d > 0: v.co.z += d; v.co.x += math.copysign(d * 0.55, v.co.x)
            elif v.co.z < -rim: k = (-rim - v.co.z) / (r - rim); v.co.x += math.copysign(0.02 * math.sin(k * 3.1) * (flat / 0.08), v.co.x)
    return mark(o, WHEEL)


def helm(L, r=0.185):
    P = [tube([(r * math.cos(a), r * math.sin(a), 0) for a in [math.tau * i / 44 for i in range(44)]], 0.0142, L['in_rim'], 10, True)]
    for a in (-90, 18, 162): c, s = math.cos(math.radians(a)), math.sin(math.radians(a)); P.append(tube([(c * 0.03, s * 0.03, -0.022), (c * 0.10, s * 0.10, -0.012), (c * (r - 0.004), s * (r - 0.004), 0)], 1.0, L['in_rim'], profile=[(0.0065, 0.017), (-0.0065, 0.017), (-0.0065, -0.017), (0.0065, -0.017)], up=(0, 0, 1)))
    P.append(lathe([(0, -0.045), (0.040, -0.045), (0.062, -0.028), (0.066, -0.012), (0.055, 0.002), (0.0, 0.008)], look=L['in_rim'], n=28, angle=50))
    o = join(P)
    # its axle leans back: up a little towards the driver (game space: (0, sin .35, cos .35) forward)
    apply(o, R(90 - math.degrees(0.35), 0, 0)); return mark(o, HELM)


# ------------------------------------------------------------------ inside
def seat(x, s, h, w, L, bench=False, back=0.60, head=True, tilt=14, depth=0.50):
    P = [pillow((w, depth, 0.15), V(x, h + 0.075, s + 0.02), L['in_seat'], (4, 0, 0), puff=0.45, crease=0.004, n=16, seed=int(s * 9 + x * 5)), pillow((w * 0.98, 0.14, back), V(x, h + 0.12 + back * 0.47, s - 0.27 - back * 0.12), L['in_seat'], (-tilt, 0, 0), puff=0.45, crease=0.004, n=16, seed=int(s * 7 + x * 3))]
    if head and not bench: P += [pillow((0.25, 0.10, 0.16), V(x, h + 0.20 + back, s - 0.33 - back * 0.22), L['in_seat'], (-tilt, 0, 0), puff=0.4, crease=0.002, n=10), cyl(0.006, 0.14, V(x - 0.05, h + 0.10 + back, s - 0.31 - back * 0.2), L['steel'], (-tilt, 0, 0), 6, b=0), cyl(0.006, 0.14, V(x + 0.05, h + 0.10 + back, s - 0.31 - back * 0.2), L['steel'], (-tilt, 0, 0), 6, b=0)]
    P.append(box((w * 0.8, depth * 0.85, 0.15), V(x, h - 0.055, s), L['in_dark'], b=0.01))
    return [p for p in P if p]


def dash(c, L):
    d = c['in']; b, front, hw, back = d['belt'], d['front'], d['hw'], d['back']; hx = c['helm'][0]
    pr = [(front, b - 0.02), (back + 0.16, b + 0.015), (back + 0.07, b + 0.005), (back + 0.035, b - 0.03), (back + 0.05, b - 0.12), (back + 0.09, b - 0.25), (back + 0.20, b - 0.34), (front, b - 0.36)]
    pr = curve(pr, 4, False); m = 24; R_ = [[V(-hw + 2 * hw * i / m, h, s) for s, h in pr] for i in range(m + 1)]
    P = [rings(R_, L['in_dash'], angle=50)]
    hood = [(back + 0.02, b - 0.02), (back + 0.015, b + 0.075), (back + 0.05, b + 0.095), (back + 0.14, b + 0.075), (back + 0.20, b + 0.0)]
    P.append(rings([[V(hx + dx * k, b + (h - b) * (0.72 if abs(dx) > 0.2 else 1.0), s) for s, h in hood] for dx, k in ((-0.215, 1), (-0.19, 1), (0.19, 1), (0.215, 1))], L['in_dash'], angle=50))
    P.append(box((0.35, 0.006, 0.09), V(hx, b + 0.028, back + 0.012), L['in_dark'], b=0.002))
    P.append(box((0.30, 0.02, 0.20), V(0 if hx < 0.4 else 0.0, b - 0.11, back + 0.038), L['in_dark'], (-8, 0, 0), b=0.006))
    for x in (-0.6, -0.13, 0.13): P.append(box((0.13, 0.012, 0.045), V(x * hw / 0.83, b - 0.035, back + 0.034), L['in_dark'], (20, 0, 0), b=0.004))
    P.append(box((0.36, 0.01, 0.12), V(-hw * 0.6, b - 0.13, back + 0.045), L['in_dash'], (-10, 0, 0), b=0.008))
    P.append(tube([V(hx, c['helm'][1] - 0.01, c['helm'][2] + 0.02), V(hx, c['helm'][1] - 0.10, c['helm'][2] + 0.24)], 0.032, L['in_dark'], 12))
    return P


def inside(c, L):
    d = c['in']; fl, hw = d['floor'], d['hw']; P = dash(c, L)
    for s, xs, w, kind in d['seats']:
        if kind == 'bench': P += seat(0, s, fl + 0.13, w, L, True, d.get('backh', 0.52), depth=0.48)
        elif kind == 'long': P += seat(0, s, fl + 0.16, w, L, False, 0.52, False)
        else:
            for x in xs: P += seat(x, s, fl + 0.13, w, L, False, 0.56)
    P.append(box((0.22, d.get('tunnel', 1.5), 0.15), V(0, fl + 0.07, 0.15), L['in_dark'], b=0.03))
    P.append(tube([V(0, fl + 0.13, 0.30), V(0, fl + 0.36, 0.24)], 0.008, L['steel'], 8)); P.append(lathe([(0, 0.026), (0.016, 0.022), (0.022, 0.008), (0.018, -0.010), (0.008, -0.02)], V(0, fl + 0.37, 0.238), L['in_dark'], n=14))
    P.append(box((0.20, 0.03, 0.055), V(0, c['house']['h1'] - 0.055, c['house']['mir']), L['in_dark'], b=0.012, seg=3))
    return [mark(p, INSIDE) for p in P]


# ------------------------------------------------------------------ outside fittings
def bumper(c, L, front, lk):
    b = c['bf' if front else 'br']; sg = 1 if front else -1; e = b['s']; x0 = b['x']; end = b['end']; rc = b.get('rc', 0.16); bow = b.get('bow', 0.07)
    # its line seen from above: along the flank, round the corner, across the front
    side = [(x0, end + (e - rc - end) * i / 5) for i in range(5)] if front else [(x0, end + (e + rc - end) * i / 5) for i in range(5)]
    cor = [(x0 - rc + rc * math.cos(math.pi / 2 * i / 8), (e - rc * sg) + sg * rc * math.sin(math.pi / 2 * i / 8)) for i in range(9)]
    fr = [((x0 - rc) * (1 - i / 9), e) for i in range(1, 10)]; half = side + cor + fr; line = half + [(-x, s) for x, s in half[-2::-1]]
    R_ = []
    for i, (x, s) in enumerate(line):
        a = line[max(0, i - 1)]; q = line[min(len(line) - 1, i + 1)]; t = Vector((q[0] - a[0], q[1] - a[1])).normalized(); n = Vector((t.y, -t.x)) * (1 if front else -1)
        if n.x * x < 0 and abs(x) > 0.3: n = -n
        s2 = s - sg * bow * (x / x0) ** 2 * max(0.0, 1 - abs(e - s) / 0.35)
        R_.append([V(x + n.x * o, h, s2 + n.y * o) for o, h in b['prof']])
    o = rings(R_, lk, angle=38); return o


def cutters_mirror(l): return [q for o in l for q in (o, mirror_x(o))]


def text_on(sk, kind, s, at, size, look, lift=0.0008):
    cu = bpy.data.curves.new('t', 'FONT'); cu.body = s; cu.align_x = 'CENTER'; cu.align_y = 'CENTER'; cu.size = size; cu.resolution_u = 2; o = link(bpy.data.objects.new('t', cu)); only(o); bpy.ops.object.convert(target='MESH'); o = bpy.context.view_layer.objects.active
    bm = bmesh.new(); bm.from_mesh(o.data); bmesh.ops.subdivide_edges(bm, edges=[e for e in bm.edges if e.calc_length() > size * 0.5], cuts=1); bmesh.ops.triangulate(bm, faces=bm.faces); bm.to_mesh(o.data); bm.free()
    return o


PLATE = None
def plates():
    """two licence plates of no real state"""
    global PLATE
    from PIL import ImageDraw, ImageFont
    f = os.path.join(bpy.utils.resource_path('LOCAL'), 'datafiles', 'fonts'); fs = [os.path.join(f, x) for x in os.listdir(f)] if os.path.isdir(f) else []
    fnt = next((x for x in fs if 'DejaVuSansMono' in x or 'Mono' in x), fs[0] if fs else None); out = []
    for i, t in enumerate(('482·KRN', '917·TBL')):
        im = Image.new('RGB', (384, 192), (214, 216, 210)); d = ImageDraw.Draw(im); d.rounded_rectangle((5, 5, 378, 186), 16, outline=(38, 62, 92), width=4)
        F = lambda s: ImageFont.truetype(fnt, s) if fnt else ImageFont.load_default(s)
        d.text((192, 108), t, (30, 48, 84), F(78), anchor='mm', stroke_width=3, stroke_fill=(30, 48, 84)); d.text((192, 34), 'EVERGREEN', (52, 98, 70), F(26), anchor='mm'); d.text((192, 168), 'TIMBER COUNTRY', (52, 98, 70), F(17), anchor='mm')
        p = os.path.join(WORK, f'plate{i}.png'); im.save(p); out.append(p)
    PLATE = out


def plate_at(L, x, h, s, front, i):
    P = [box((0.312, 0.004, 0.158), V(x, h, s), L['steel'], b=0.002)]
    me = bpy.data.meshes.new('p'); y = -s - (0.0032 if front else -0.0032); a, b, z = x - 0.15, x + 0.15, 0.075; vs = [(a, y, h - z), (b, y, h - z), (b, y, h + z), (a, y, h + z)]; uv = [(0, 0), (1, 0), (1, 1), (0, 1)]
    if not front: vs = [(b, y, h - z), (a, y, h - z), (a, y, h + z), (b, y, h + z)]
    me.from_pydata(vs, [], [(0, 1, 2, 3)]); l = me.uv_layers.new(name='src')
    for k in range(4): l.data[k].uv = uv[k]
    o = link(bpy.data.objects.new('p', me)); me.materials.append(L['plate%d' % i]); P.append(o); return P


def lamp_box(sk, kind, ol, L, depth=0.11, ks=0.72): return prism(sk, kind, ol, 0.06, depth, L['chrome'], ks)


def mirrors(c, L, lk):
    m = c['mirror']; x, h, s = m['at']; w, hh, dp = m['size']; P = []
    o = box((w, dp, hh), look=lk, b=min(w, hh, dp) * 0.30, seg=4, uv=False); 
    for v in o.data.vertices:                                     # rounded to the front, open to the rear
        k = 0.5 - v.co.y / dp; f = max(0.0, k - 0.35) / 0.65; v.co.x *= 1 - 0.28 * f ** 2; v.co.z *= 1 - 0.30 * f ** 2
    box_uv(o); apply(o, T(*V(x, h, s)) @ R(0, 0, -6)); smooth(o, 50); P.append(o)
    g = box((w * 0.84, 0.004, hh * 0.80), V(x + 0.004, h, s - dp / 2 - 0.001), L['mirror'], (0, 0, -6), b=0.0015); P.append(g)
    x1 = m.get('root', x - w * 0.62); P.append(tube([V(x - w * 0.35, h - hh * 0.28, s + 0.01), V(x1, h - hh * 0.42, s + 0.02)], 1.0, L['trim'], profile=[(0.013, 0.028), (-0.013, 0.028), (-0.013, -0.028), (0.013, -0.028)], up=(0, 0, 1), b=0.006))
    if m.get('arms'):
        for k in (0.30, -0.42): P.append(tube([V(x - w * 0.2, h + hh * k, s + 0.03), V(x1, h + hh * k - 0.03, s + 0.05)], 0.009, L['chrome'], 8))
    return P


def handle(sk, s, h, L, lk, cutset):
    ol = fillet([(s - 0.075, h - 0.032), (s + 0.075, h - 0.032), (s + 0.075, h + 0.022), (s - 0.075, h + 0.022)], 0.02, 4); cutset.append(prism(sk, 'side', ol, 0.03, 0.022, lk, 0.7))
    p, n = sk.hit('side', s, h); return box((0.012, 0.142, 0.026), p + n * 0.006 + Vector((0, 0, 0.004)), L['trim'], (0, -4, 0), b=0.005, seg=3)


# ------------------------------------------------------------------ the cars
def looks(v):
    """what a car is made of; v: 'car', 'police' or 'wreck'"""
    wr = v == 'wreck'; L = {}
    dk = 1.6 if wr else 1.0; mud = dict(color='#57493a', k=0.75 if not wr else 0.95, h=0.55 if not wr else 0.8)
    rust = dict(k=0.62, scale=3.2, r=0.012) if wr else dict(k=0.10, scale=5.5, r=0.006)
    pk = dict(rough=0.34 if not wr else 0.7, dirt=dict(color='#4a4132', k=min(0.95, 0.72 * dk), dist=0.06, haze=0.7), rust=rust, ground=mud, streak=dict(color='#3a3226', k=0.30 * dk), wear=dict(color='#8f8d88', rough=0.5, metal=0.3, r=0.004, k=0.42, spots=0.03), mottle=0.06)
    if wr: L['paint'] = look('paint', color='#59666a', **{**pk, 'mottle': 0.3})
    elif v == 'police': pk['dirt'] = dict(pk['dirt'], k=0.5, haze=0.4); L['paint'] = look('paint', color='#101114', **pk); L['white'] = look('white', color='#d9d9d4', **pk); L['decal'] = look('decal', color='#a88a3c', rough=0.5, dirt=dict(color='#4a4132', k=0.6, dist=0.05, haze=0.4), ground=mud)
    else: L['paint'] = look('paint', color='#ffffff', paint=True, **pk)
    g = dict(dirt=dict(color='#3c342a', k=0.8, dist=0.05, haze=0.5), ground=mud)
    jk = {**pk, 'ground': mud, 'dirt': dict(color='#3a3024', k=0.85, dist=0.05, haze=0.7)}; L['jamb'] = look('jamb', color='#101114' if v == 'police' else '#ffffff', paint=v != 'police', **jk); L['bayw'] = look('bayw', color='#101114' if v == 'police' else '#ffffff', paint=v != 'police', **{**jk, 'rough': 0.7, 'dirt': dict(color='#241d15', k=0.95, dist=0.12, haze=1.0), 'rust': dict(k=0.3, scale=6), 'mottle': 0.3}); L['felt'] = look('felt', color='#25221f', rough=1.0, mottle=0.4, grit=0.5)
    L['gap'] = look('gap', color='#0b0a09', rough=0.95)
    L['trim'] = look('trim', color='#232325', rough=0.72, grit=0.25, wear=dict(color='#77756f', rough=0.85, r=0.004, k=0.4), **g)
    L['seal'] = look('seal', color='#111112', rough=0.8, dirt=dict(color='#4a4132', k=0.5, dist=0.02, haze=0.4))
    L['chrome'] = look('chrome', color='#c9cbcd', rough=0.16, metal=1.0, dirt=dict(color='#3a3024', k=0.6, dist=0.03, haze=0.3), rust=dict(k=0.6 if wr else 0.16, scale=16, r=0.004), ground=mud)
    L['refl'] = look('refl', color='#d5d8da', rough=0.12, metal=1.0)
    L['mirror'] = look('mirror', color='#c4cacd', rough=0.05, metal=1.0, dirt=dict(color='#5a5040', k=0.35, dist=0.01, haze=0.4))
    L['steel'] = look('steel', color='#3a3a3b', rough=0.6, metal=0.7, rust=dict(k=0.45, scale=14), **g)
    L['steelp'] = look('steelp', color='#8d8f90' if v != 'police' else '#17171a', rough=0.5, metal=0.0, rust=dict(k=0.35 if not wr else 0.85, scale=16, r=0.003), dirt=dict(color='#40372b', k=0.85, dist=0.03, haze=0.6))
    L['hub'] = look('hub', color='#a9abac', rough=0.38, metal=0.75, dirt=dict(color='#40372b', k=0.85, dist=0.025, haze=0.65), rust=dict(k=0.10 if not wr else 0.6, scale=20, r=0.002), wear=dict(color='#6d6c6a', r=0.003, k=0.5, rough=0.6))
    L['alloy'] = look('alloy', color='#b4b6b7', rough=0.36, metal=0.9, dirt=dict(color='#40372b', k=0.85, dist=0.03, haze=0.6), wear=dict(color='#83817c', r=0.003, k=0.5, rough=0.6))
    L['disc'] = look('disc', color='#6a5a4c', rough=0.6, metal=0.7, rust=dict(k=0.75, scale=18), dirt=dict(k=0.6))
    L['tyre'] = look('tyre', color='#1c1b1a', rough=0.93, grit=0.3, dirt=dict(color='#5b4e3d', k=0.75, dist=0.02, haze=0.75), mottle=0.3)
    L['dark'] = look('dark', color='#0c0b0a', rough=1.0); L['under'] = look('under', color='#171513', rough=0.95, dirt=dict(color='#3b3126', k=0.8, dist=0.1, haze=0.7))
    red = dict(rough=0.22, dirt=dict(color='#4a4132', k=0.55, dist=0.02, haze=0.35))
    rb = ('xz', 0.0125, 0.6); L['red'] = look('red', color='#8a100c', ribs=rb, **red); L['amber'] = look('amber', color='#c05c10', ribs=rb, **red); L['clear'] = look('clear', color='#c4c4be', ribs=rb, **red)
    L['in_dash'] = look('in_dash', color='#2b2925', rough=0.8, grit=0.5, dirt=dict(color='#5e5444', k=0.5, dist=0.04, haze=0.6)); L['in_dark'] = look('in_dark', color='#191817', rough=0.8, dirt=dict(color='#5e5444', k=0.5, dist=0.04, haze=0.5)); L['in_rim'] = look('in_rim', color='#161616', rough=0.55, wear=dict(color='#3a3938', rough=0.35, r=0.01, k=0.5), dirt=dict(color='#4e4537', k=0.4, dist=0.01))
    L['in_wall'] = look('in_wall', color='#6a6254', rough=0.9, grit=0.3, dirt=dict(color='#2d261c', k=0.8, dist=0.12, haze=0.6)); L['in_seat'] = look('in_seat', scan='ribbed_corduroy', size=0.24, color='#4b4a47' if v != 'pickup' else '#5a4636', rough=0.95, dirt=dict(color='#1d1710', k=0.7, dist=0.06, haze=0.7))
    for i, p in enumerate(PLATE): L['plate%d' % i] = pic_look('plate%d' % i, p, 0.5, dirt=dict(color='#463b2c', k=0.7, dist=0.01, haze=0.7))
    return L


SMALL = {k: f for ks, f in ((('in_dash', 'in_dark', 'in_seat', 'in_rim'), 0.5), (('in_wall', 'steel'), 0.32), (('under', 'dark', 'gap', 'disc'), 0.15), (('jamb', 'bayw', 'felt'), 0.30), (('chrome', 'refl'), 0.6), (('tyre',), 0.75), (('red', 'amber', 'clear', 'plate0', 'plate1'), 1.0), (('hub', 'alloy', 'steelp'), 0.95)) for k in ks}

def bump_prof(top, bot, out=0.05, strip=True, lip=True):
    m = (top + bot) / 2 + 0.03; p = [(-0.05, top - 0.004), (out * 0.55, top), (out * 0.86, top - 0.014), (out, top - 0.04)]
    if strip: p += [(out, m + 0.030), (out + 0.010, m + 0.026), (out + 0.010, m - 0.018), (out, m - 0.022)]
    p += [(out * 0.98, bot + 0.10), (out * 0.72, bot + 0.035)]
    if lip: p += [(out * 0.80, bot + 0.02), (out * 0.72, bot)]
    return p + [(-0.05, bot + 0.004)]


SEDAN = dict(
    ends=(-2.35, 2.36), wheels=(1.42, -1.33), r=0.32, track=1.52, tw=0.195, arch=0.372, wk='cap', helm=(0.3, 1.0, 0.4),
    zb=[(-2.4, 0.32), (-1.9, 0.225), (0, 0.205), (1.9, 0.225), (2.4, 0.33)], zw=[(-2.4, 0.66), (0, 0.63), (2.4, 0.58)],
    zs=[(-2.4, 0.875), (-1.8, 0.918), (-0.5, 0.922), (0.6, 0.905), (1.3, 0.83), (2.0, 0.745), (2.4, 0.675)],
    zt=[(-2.4, 0.905), (-1.9, 0.965), (-1.0, 0.965), (0.8, 0.955), (1.3, 0.905), (2.0, 0.815), (2.4, 0.735)],
    w=[(-2.4, 0.80), (-1.9, 0.865), (-1.0, 0.893), (0.4, 0.90), (1.4, 0.885), (2.0, 0.845), (2.4, 0.785)], flare=0.008,
    house=dict(h0=0.90, h1=1.375, hw=[(0.90, 0.835), (1.1, 0.790), (1.375, 0.655)], sf=[(0.90, 1.04), (1.375, 0.27)], sr=[(0.90, -1.78), (1.15, -1.50), (1.375, -1.15)], r=0.055, crown=0.035, rc=0.12, bow=0.12, bowr=0.08, tp=0.05, mir=0.18),
    front_glass=(0.955, 1.360, 0.066, 0.062), rear_glass=(0.985, 1.352, 0.10, 0.085),
    windows=[([(0.80, 0.955), (0.225, 1.345), (-0.285, 1.352), (-0.285, 0.955)], [0.02, 0.05, 0.03, 0.02]), ([(-0.385, 0.955), (-0.385, 1.352), (-0.955, 1.335), (-1.21, 1.10), (-1.24, 0.965)], [0.02, 0.03, 0.09, 0.09, 0.03])],
    doors=[([(0.945, 0.275), (0.965, 0.55), (0.895, 0.93), (0.21, 1.385), (-0.335, 1.392), (-0.335, 0.275)], [0.05, 0.3, 0.05, 0.06, 0.02, 0.03]), ([(-0.335, 0.275), (-0.335, 1.392), (-0.985, 1.378), (-1.275, 1.12), (-1.30, 0.90), (-1.02, 0.60), (-0.915, 0.40), (-0.88, 0.275)], [0.02, 0.02, 0.09, 0.09, 0.12, 0.12, 0.1, 0.03])],
    handles=[(-0.22, 0.80), (-1.13, 0.80)], hood=[(0.0, 2.27), (0.60, 2.255), (0.735, 2.20), (0.80, 1.5), (0.825, 0.985), (0, 1.085)], hoodr=[0.02, 0.1, 0.1, 0.3, 0.03, 0.02],
    boot=dict(top=[(0.705, -2.33), (0.72, -1.93), (0.66, -1.875), (-0.66, -1.875), (-0.72, -1.93), (-0.705, -2.33)], rear=[(0.705, 0.93), (0.703, 0.872), (0.690, 0.865), (0.405, 0.862), (0.393, 0.850), (0.391, 0.668), (0.378, 0.655), (-0.378, 0.655), (-0.391, 0.668), (-0.393, 0.850), (-0.405, 0.862), (-0.690, 0.865), (-0.703, 0.872), (-0.705, 0.93)]),
    head=dict(ol=[(0.405, 0.565), (0.405, 0.672), (0.735, 0.688), (0.765, 0.62), (0.75, 0.565)], bulbs=[(0.555, 0.622, 0.052)]), corner=[(0.0, 0), (0, 0)], grille=dict(ol=[(-0.36, 0.560), (-0.36, 0.672), (0.36, 0.672), (0.36, 0.560)], bars=5, frame=True),
    tail=dict(ol=[(0.415, 0.690), (0.415, 0.845), (0.735, 0.850), (0.775, 0.80), (0.765, 0.690)], split=[(0.415, 'clear'), (0.505, 'amber'), (0.565, 'red')]),
    bf=dict(s=2.405, x=0.845, end=1.86, prof=bump_prof(0.545, 0.250, 0.048), rc=0.20, bow=0.055), br=dict(s=-2.375, x=0.855, end=-1.80, prof=bump_prof(0.625, 0.305, 0.044), rc=0.17, bow=0.035), bpaint=True,
    intake=[(-0.42, 0.298), (-0.40, 0.382), (0.40, 0.382), (0.42, 0.298)], plate=((0.0, 0.445, 2.468), (0.0, 0.745, -2.392)),
    mould=0.555, mirror=dict(at=(0.985, 0.995, 0.63), size=(0.185, 0.125, 0.105), root=0.85), fuel=[(-1.72, 0.76)], cavity=dict(s=(-1.36, 0.93), h=0.29, w=0.80), bay=(1.06, 2.17, 0.28, 0.52, 0.66, 0),
    **{'in': dict(belt=0.945, front=1.0, back=0.445, hw=0.773, floor=0.30, seats=[(-0.20, (0.36, -0.36), 0.52, 'pair'), (-1.03, (0,), 1.34, 'bench')], tunnel=2.0)})

HATCH = dict(SEDAN,
    ends=(-2.06, 2.07), wheels=(1.30, -1.20), r=0.31, track=1.48, tw=0.185, arch=0.358, wk='alloy', helm=(0.2775, 1.0, 0.38), rf=0.16, crown=2.4, rr=0.12,
    zb=[(-2.1, 0.31), (-1.7, 0.225), (0, 0.205), (1.7, 0.22), (2.1, 0.32)], zw=[(-2.1, 0.66), (0, 0.63), (2.1, 0.57)],
    zs=[(-2.1, 0.90), (-1.5, 0.925), (-0.5, 0.920), (0.6, 0.90), (1.2, 0.83), (1.8, 0.72), (2.1, 0.655)], zt=[(-2.1, 0.94), (-1.5, 0.965), (0.8, 0.955), (1.2, 0.905), (1.8, 0.80), (2.1, 0.715)],
    w=[(-2.1, 0.775), (-1.6, 0.845), (-0.8, 0.868), (0.4, 0.870), (1.3, 0.858), (1.8, 0.81), (2.1, 0.745)], flare=0.012,
    house=dict(h0=0.90, h1=1.415, hw=[(0.90, 0.810), (1.1, 0.772), (1.415, 0.640)], sf=[(0.90, 1.02), (1.415, 0.22)], sr=[(0.90, -2.02), (1.1, -1.95), (1.415, -1.60)], r=0.055, crown=0.035, rc=0.12, bow=0.13, bowr=0.09, tp=0.06, mir=0.13),
    front_glass=(0.955, 1.400, 0.064, 0.060), rear_glass=(1.02, 1.385, 0.10, 0.095),
    windows=[([(0.80, 0.955), (0.185, 1.385), (-0.525, 1.392), (-0.525, 0.955)], [0.02, 0.05, 0.03, 0.02]), ([(-0.655, 0.955), (-0.655, 1.388), (-1.30, 1.365), (-1.56, 1.12), (-1.59, 0.975)], [0.02, 0.03, 0.1, 0.1, 0.03])],
    doors=[([(0.905, 0.275), (0.925, 0.55), (0.875, 0.93), (0.17, 1.425), (-0.585, 1.432), (-0.585, 0.275)], [0.05, 0.3, 0.05, 0.06, 0.02, 0.03])], handles=[(-0.45, 0.80)],
    hood=[(0.0, 1.97), (0.56, 1.95), (0.69, 1.88), (0.775, 1.3), (0.795, 0.965), (0, 1.065)], boot=dict(top=None, closed=True, rear=[(-0.575, 0.675), (-0.58, 0.915), (-0.69, 0.975), (-0.60, 1.425), (0.60, 1.425), (0.69, 0.975), (0.58, 0.915), (0.575, 0.675)]),
    head=dict(ol=[(0.375, 0.555), (0.385, 0.650), (0.66, 0.690), (0.715, 0.655), (0.70, 0.575)], bulbs=[(0.535, 0.612, 0.050)]), grille=dict(ol=[(-0.30, 0.590), (-0.30, 0.640), (0.30, 0.640), (0.30, 0.590)], bars=2, frame=False),
    tail=dict(ol=[(0.595, 0.675), (0.595, 0.880), (0.735, 0.880), (0.762, 0.84), (0.762, 0.675)], split=[(0, 'red')], vsplit=[(0.0, 'red'), (0.75, 'amber'), (0.795, 'clear'), (0.835, 'red')]),
    bf=dict(s=2.12, x=0.825, end=1.72, prof=bump_prof(0.540, 0.240, 0.046, False), rc=0.24, bow=0.075), br=dict(s=-2.09, x=0.832, end=-1.65, prof=bump_prof(0.615, 0.300, 0.044, True), rc=0.17, bow=0.045),
    intake=[(-0.50, 0.288), (-0.46, 0.405), (0.46, 0.405), (0.50, 0.288)], plate=((0.0, 0.470, 2.168), (0.0, 0.79, -2.10)), mould=0.545, mirror=dict(at=(0.955, 0.995, 0.61), size=(0.175, 0.12, 0.105), root=0.83), fuel=[(-1.62, 0.76)], cavity=dict(s=(-1.90, 0.90), h=0.29, w=0.775), bay=(1.035, 1.90, 0.28, 0.52, 0.62, 0),
    **{'in': dict(belt=0.945, front=0.98, back=0.42, hw=0.748, floor=0.30, seats=[(-0.22, (0.35, -0.35), 0.50, 'pair'), (-1.02, (0,), 1.22, 'bench')], tunnel=1.9)})

PICKUP = dict(SEDAN,
    ends=(-2.72, 2.70), wheels=(1.75, -1.65), r=0.39, track=1.66, tw=0.235, arch=0.455, wk='steel', helm=(0.35625, 1.22, 0.57), rf=0.09, rr=0.05, crown=3.4, tuck=0.06, tumble=0.022, bowf=0.045, bowr=0.012,
    zb=[(-2.8, 0.50), (-2.2, 0.44), (0, 0.40), (2.2, 0.43), (2.8, 0.50)], zw=[(-2.8, 0.86), (0, 0.84), (2.8, 0.80)], zs=[(-2.8, 1.130), (-0.7, 1.135), (0.6, 1.130), (1.2, 1.105), (2.2, 1.055), (2.8, 1.005)], zt=[(-2.8, 1.150), (-0.7, 1.160), (0.8, 1.165), (1.2, 1.155), (2.2, 1.110), (2.8, 1.045)],
    w=[(-2.8, 0.955), (-2.0, 0.965), (0.4, 0.970), (1.9, 0.965), (2.8, 0.915)], flare=0.022,
    house=dict(h0=1.10, h1=1.765, hw=[(1.10, 0.905), (1.35, 0.870), (1.765, 0.730)], sf=[(1.10, 1.20), (1.765, 0.50)], sr=[(1.10, -0.70), (1.4, -0.695), (1.765, -0.62)], r=0.06, crown=0.032, rc=0.13, bow=0.11, bowr=0.03, tp=0.02, mir=0.42),
    front_glass=(1.180, 1.742, 0.070, 0.066), rear_glass=(1.235, 1.690, 0.11, 0.11),
    windows=[([(0.965, 1.180), (0.475, 1.725), (-0.40, 1.735), (-0.40, 1.180)], [0.02, 0.05, 0.05, 0.03])], doors=[([(1.10, 0.475), (1.12, 0.80), (1.055, 1.15), (0.455, 1.772), (-0.475, 1.782), (-0.475, 0.475)], [0.05, 0.3, 0.05, 0.06, 0.03, 0.04])], handles=[(-0.34, 1.03)],
    hood=[(0.0, 2.615), (0.78, 2.60), (0.865, 2.54), (0.885, 1.8), (0.890, 1.155), (0, 1.245)], boot=dict(top=None, rear=[(-0.80, 1.135), (-0.80, 0.635), (0.80, 0.635), (0.80, 1.135)]),
    head=dict(ol=[(0.560, 0.745), (0.560, 0.930), (0.835, 0.930), (0.862, 0.90), (0.862, 0.745)], bulbs=[(0.70, 0.838, 0.078)]), grille=dict(ol=[(-0.51, 0.725), (-0.51, 0.945), (0.51, 0.945), (0.51, 0.725)], bars=6, frame=True, chrome=True),
    tail=dict(ol=[(0.835, 0.70), (0.835, 1.045), (0.925, 1.045), (0.935, 0.70)], split=[(0, 'red')], vsplit=[(0, 'red'), (0.80, 'clear'), (0.87, 'red')]),
    bf=dict(s=2.765, x=0.945, end=2.38, prof=[(-0.05, 0.685), (0.02, 0.69), (0.045, 0.672), (0.052, 0.60), (0.045, 0.52), (0.025, 0.50), (-0.05, 0.505)], rc=0.12, bow=0.05), br=dict(s=-2.745, x=0.940, end=-2.45, prof=[(-0.05, 0.605), (0.03, 0.61), (0.05, 0.595), (0.052, 0.50), (0.035, 0.455), (-0.05, 0.46)], rc=0.07, bow=0.01), bpaint=False,
    intake=None, plate=((0.0, 0.597, 2.823), (0.0, 0.535, -2.801)), mould=0.70, mirror=dict(at=(1.075, 1.335, 0.83), size=(0.155, 0.235, 0.085), root=0.90, arms=True), fuel=[(-0.92, 0.98)], cavity=dict(s=(-0.62, 1.05), h=0.52, w=0.86), bay=(1.27, 2.50, 0.46, 0.52, 0.72, 0), bed=dict(s=(-2.655, -0.775), w=0.80, h=0.70),
    **{'in': dict(belt=1.165, front=1.12, back=0.615, hw=0.833, floor=0.53, seats=[(-0.12, (0,), 1.50, 'long')], tunnel=0.9)})

VAN = dict(SEDAN,
    ends=(-2.70, 2.66), wheels=(1.75, -1.75), r=0.36, track=1.70, tw=0.215, arch=0.420, wk='steel', helm=(0.45, 1.27, 1.44), rf=0.15, rr=0.06, crown=3.0, tuck=0.06, tumble=0.012, bowf=0.09, bowr=0.012,
    zb=[(-2.8, 0.44), (-2.2, 0.36), (0, 0.32), (2.2, 0.34), (2.8, 0.44)], zw=[(-2.8, 0.88), (0, 0.86), (2.8, 0.76)], zs=[(-2.8, 1.150), (1.2, 1.150), (1.7, 1.130), (2.2, 1.050), (2.8, 0.885)], zt=[(-2.8, 1.175), (1.6, 1.190), (1.9, 1.185), (2.2, 1.120), (2.8, 0.955)],
    w=[(-2.8, 0.965), (-2.0, 0.985), (1.2, 0.988), (2.0, 0.960), (2.8, 0.875)], flare=0.012,
    house=dict(h0=1.10, h1=1.965, hw=[(1.10, 0.972), (1.4, 0.955), (1.965, 0.865)], sf=[(1.10, 2.13), (1.965, 1.28)], sr=[(1.10, -2.67), (1.5, -2.66), (1.965, -2.60)], r=0.08, crown=0.045, rc=0.13, bow=0.15, bowr=0.02, tp=0.0, mir=1.14),
    front_glass=(1.215, 1.930, 0.075, 0.075), rear_glass=None, rearwins=[[(0.10, 1.235), (0.10, 1.800), (0.72, 1.790), (0.78, 1.235)]],
    windows=[([(1.80, 1.215), (1.235, 1.865), (0.62, 1.872), (0.62, 1.215)], [0.03, 0.05, 0.04, 0.03])], doors=[([(1.93, 0.72), (1.92, 1.16), (1.225, 1.925), (0.545, 1.932), (0.545, 0.42), (1.22, 0.42), (1.35, 0.68), (1.62, 0.86)], [0.12, 0.05, 0.07, 0.03, 0.04, 0.1, 0.12, 0.12])], handles=[(0.68, 1.06)],
    slide=[(0.475, 0.42), (0.475, 1.932), (-0.86, 1.932), (-0.86, 0.42)], panels=[[(0.36, 1.23), (0.36, 1.80), (-0.74, 1.80), (-0.74, 1.23)], [(-1.02, 1.23), (-1.02, 1.80), (-2.42, 1.79), (-2.46, 1.23)]],
    hood=[(0.0, 2.56), (0.62, 2.52), (0.735, 2.42), (0.80, 2.15), (0.60, 2.145), (0, 2.225)], boot=dict(top=None, closed=True, rear=[(-0.845, 0.60), (-0.85, 1.2), (-0.79, 1.935), (0.79, 1.935), (0.85, 1.2), (0.845, 0.60)], split=True),
    head=dict(ol=[(0.485, 0.725), (0.485, 0.870), (0.735, 0.870), (0.758, 0.84), (0.758, 0.725)], bulbs=[(0.60, 0.798, 0.064)]), grille=dict(ol=[(-0.45, 0.735), (-0.45, 0.875), (0.45, 0.875), (0.45, 0.735)], bars=5, frame=True),
    tail=dict(ol=[(0.868, 0.80), (0.868, 1.105), (0.940, 1.105), (0.950, 0.80)], split=[(0, 'red')], vsplit=[(0, 'red'), (0.92, 'clear'), (0.99, 'amber'), (1.045, 'red')]),
    bf=dict(s=2.69, x=0.935, end=2.26, prof=bump_prof(0.690, 0.35, 0.050, True, False), rc=0.24, bow=0.10), br=dict(s=-2.72, x=0.960, end=-2.27, prof=bump_prof(0.555, 0.36, 0.048, True, False), rc=0.10, bow=0.01), bpaint=False,
    intake=None, plate=((0.0, 0.500, 2.752), (-0.30, 0.86, -2.712)), mould=0.74, mirror=dict(at=(1.115, 1.345, 1.60), size=(0.165, 0.250, 0.10), root=0.94, arms=True), fuel=[(-1.10, 0.93)], cavity=dict(s=(-2.60, 1.98), h=0.45, w=0.90), bay=(2.03, 2.50, 0.50, 0.52, 0.66, 1.04), smallrear=True,
    **{'in': dict(belt=1.175, front=2.05, back=1.485, hw=0.878, floor=0.46, seats=[(0.88, (0.45, -0.45), 0.54, 'pair')], tunnel=0.6)})

CARS = {'sedan': SEDAN, 'hatchback': HATCH, 'pickup': PICKUP, 'van': VAN, 'police': dict(SEDAN, wk='cop'), 'wreck': SEDAN}


def clip(poly, axis, lo, hi):
    """the part of a polygon between two lines"""
    for sg, lim in ((1, lo), (-1, hi)):
        out = []
        for i in range(len(poly)):
            a, b = poly[i - 1], poly[i]; da, db = sg * (a[axis] - lim), sg * (b[axis] - lim)
            if (da < 0) != (db < 0): t = da / (da - db); out.append((a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t))
            if db >= 0: out.append(b)
        poly = out
    return poly


def leaks(o): bm = bmesh.new(); bm.from_mesh(o.data); n = sum(1 for e in bm.edges if len(e.link_faces) != 2); bm.free(); return n


def safe_cut(o, tool, i=0):
    """a boolean now and then swallows the whole body or leaves it open: then try the other solver, or nudge the tool a hair"""
    n = tris(o); lo, hi = bounds(o); lk = leaks(o); best = None
    for k in range(5):
        for how in ('MANIFOLD', 'EXACT') if lk == 0 else ('EXACT',):
            c = copy(o); t = copy(tool, T(0.00037 * k, 0.00053 * k, -0.00041 * k)); cut(c, t, solver=how); a, b = (bounds(c) if tris(c) > 50 else (hi, lo))
            if tris(c) > n * 0.55 and (a - lo).length + (b - hi).length < 0.02 and not (how == 'MANIFOLD' and len(c.data.vertices) == len(o.data.vertices)):
                q = leaks(c)
                if best is None or q < best[0]:
                    if best: bpy.data.objects.remove(best[1])
                    best = (q, c)
                else: bpy.data.objects.remove(c)
                if best[0] == 0: break
            else: bpy.data.objects.remove(c)
        if best and (best[0] <= lk): break
    if best: bpy.data.objects.remove(o); bpy.data.objects.remove(tool); return best[1]
    print('  cut', i, 'given up', tuple(round(x, 2) for x in bounds(tool)[0]), tuple(round(x, 2) for x in bounds(tool)[1]), flush=True); bpy.data.objects.remove(tool); return o


def build(v):
    clear(); plates(); c = CARS[v]; L = looks(v if v in ('police', 'wreck') else ('pickup' if v == 'pickup' else 'car')); pt = L['paint']; bl = pt if c['bpaint'] else L['trim' if v == 'van' else 'chrome']
    low, hs = lower(c, pt), house(c, pt); sk = Skin([low, hs]); P, C = [], []          # P: parts stuck on; C: things to cut
    body = cut(low, hs, 'UNION'); h = c['house']; d = c['in']; arch, r = c['arch'], c['r']
    # ---- hollow it out, leaving housings over the wheels
    cv = c['cavity']; a0, a1 = cv['s']; ht = r + arch + 0.035; marks = sorted({a0, a1} | {x for sw in c['wheels'] for x in (sw - arch - 0.03, sw + arch + 0.03) if a0 < x < a1})
    def room(s0, s1, h0, h1, w, lk='in_wall'): b = box((2 * w, s1 - s0 + 0.002, h1 - h0), V(0, (h0 + h1) / 2, (s0 + s1) / 2), L[lk], b=0); return b
    for x, y in zip(marks, marks[1:]):
        over = any(abs((x + y) / 2 - sw) < arch + 0.03 for sw in c['wheels'])
        if over: C += [room(x, y, cv['h'], h['h0'] + 0.001, 0.50), room(x, y, max(cv['h'], ht), h['h0'] + 0.001, cv['w'])]
        else: C.append(room(x, y, cv['h'], h['h0'] + 0.001, cv['w']))
    C.append(house(c, L['in_wall'], 0.045))
    if 'bed' in c:
        b = c['bed']; C.append(room(b['s'][0], b['s'][1], b['h'], 1.6, b['w'], 'steelp'))
        for i in range(9): P.append(box((0.085, b['s'][1] - b['s'][0] - 0.01, 0.014), V(-0.64 + i * 0.16, b['h'] + 0.003, sum(b['s']) / 2), L['steelp'], b=0.005))
        for s_ in (1, -1):
            for k in (0, 1): P.append(lathe([(arch + 0.002, 0), (arch + 0.014, 0), (arch + 0.014, 0.262), (arch + 0.002, 0.262)] if k == 0 else [(0, 0), (arch + 0.013, 0), (arch + 0.013, 0.008), (0, 0.008)], V(s_ * 0.545, r + 0.01, c['wheels'][1]), L['steelp'], (0, 90 * s_, 0), 48)); q = P[-1]; bm = bmesh.new(); bm.from_mesh(q.data); bmesh.ops.delete(bm, geom=[v_ for v_ in bm.verts if v_.co.z < r + 0.16], context='VERTS'); bm.to_mesh(q.data); bm.free()
            P.append(rail(sk, 'side', [(b['s'][0], 1.150), (b['s'][1], 1.150)], [(0, 0)] * 3, pt)) if False else None
    for sw in c['wheels']:
        for s_ in (1, -1): C.append(cyl(arch, 0.80, V(s_ * 0.95, r + 0.01, sw), L['under'], (0, 90, 0), 64, b=0))
    # ---- windows
    glass = {}; G_ = lambda n, *a, **k: glass.__setitem__(n, fill(sk, *a, None, off=-0.012, grow=0.006, **{'ks': (1, 0.6, 0.2) if v != 'wreck' else (1, 0.72, 0.36, 0.06), **k})); hw = pch(*h['hw'])
    def across(q):
        hb, htp, ib, it = q; k = lambda z: hw(z) * 0.972 - 0.0; pts = [(-(k(hb) - ib), hb), (-(k(htp) - it), htp), (k(htp) - it, htp), (k(hb) - ib, hb)]; return dense(fillet(pts, [0.05, 0.07, 0.07, 0.05], 5), 0.06)
    sf, sr = pch(*h['sf']), pch(*h['sr']); bead = [(-0.007, -0.004), (0.007, -0.004), (0.006, 0.004), (-0.006, 0.004)]
    fo = across(c['front_glass']); C.append(prism(sk, 'front', fo, sf(h['h0']) + 0.5, -(sf(h['h1']) - 0.13), L['seal'], follow=False)); G_('front', 'front', fo); P.append(rail(sk, 'front', fo, bead, L['seal'], True))
    if c['rear_glass']: ro = across(c['rear_glass']); C.append(prism(sk, 'rear', ro, -sr(h['h0']) + 0.4, sr(h['h1']) + 0.13, L['seal'], follow=False)); G_('rear', 'rear', ro); P.append(rail(sk, 'rear', ro, bead, L['seal'], True))
    for w in c.get('rearwins', []):
        for s_ in (1, -1): ro = dense(fillet([(x * s_, z) for x, z in w][::s_], 0.05, 5), 0.06); C.append(prism(sk, 'rear', ro, 2.9, -2.45, L['seal'], follow=False)); G_('rear' if s_ > 0 else 'rear2', 'rear', ro); P.append(rail(sk, 'rear', ro, bead, L['seal'], True))
    both = lambda o: (o, mirror_x(o))
    for wn, (poly, rr) in zip('fr', c['windows']):
        o = dense(fillet(poly, rr, 5), 0.06); C += both(prism(sk, 'side', o, 1.4, -0.45, L['seal'], follow=False)); g = fill(sk, 'side', o, None, off=-0.012, grow=0.006, ks=(1, 0.5) if v != 'wreck' else (1, 0.72, 0.36, 0.06)); glass[wn + 'l'], glass[wn + 'r'] = both(g); P += both(rail(sk, 'side', o, bead, L['seal'], True))
    # ---- panel gaps
    for poly, rr in c['doors']: C += both(gap(sk, 'side', dense(fillet(poly, rr, 6), 0.03), L['gap']))
    if 'slide' in c: C.append(mirror_x(gap(sk, 'side', dense(fillet(c['slide'], 0.05, 6), 0.03), L['gap'])))
    for p in c.get('panels', []): C += both(rail(sk, 'side', dense(fillet(p, 0.06, 6), 0.04), [(-0.012, -0.007), (0.012, -0.007), (0.018, 0.01), (-0.018, 0.01)], pt, True))
    hd = c['hood']; hp = hd[1:-1]; hp = [(x, s) for x, s in hp] + [(0, hd[-1][1])] + [(-x, s) for x, s in hp[::-1]] + [(0, hd[0][1])]
    C.append(gap(sk, 'top', dense(fillet(hp, 0.06, 5), 0.035), L['gap']))
    b = c['boot']; rear = dense(fillet(b['rear'], 0.05, 5), 0.035) if b.get('closed') else dense(b['rear'], 0.03, False)
    C.append(gap(sk, 'rear', rear, L['gap'], bool(b.get('closed'))))
    if b.get('top'): C.append(gap(sk, 'top', dense(b['top'], 0.03, False), L['gap'], False))
    if b.get('split'): C.append(gap(sk, 'rear', dense([(0, 0.605), (0, 1.93)], 0.04, False), L['gap'], False))
    for s, z in c['fuel']: C.append(gap(sk, 'side', dense(fillet([(s - 0.075, z - 0.075), (s + 0.075, z - 0.075), (s + 0.075, z + 0.075), (s - 0.075, z + 0.075)], 0.03, 5), 0.03), L['gap']))
    # ---- lamps
    hl = c['head']; ol = dense(fillet(hl['ol'], 0.02, 4), 0.03); C += both(prism(sk, 'front', ol, 0.05, 0.10, L['refl'], 0.80)); lens = list(both(fill(sk, 'front', ol, None, off=-0.003, grow=0.001))); P += both(rail(sk, 'front', ol, [(-0.004, -0.006), (0.004, -0.006), (0.004, 0.003), (-0.004, 0.003)], L['trim'], True))
    for x, z, q in hl['bulbs']:
        p, n = sk.hit('front', x, z); P += both(lathe([(q, 0.0), (q * 1.05, 0.0), (q * 0.9, -0.022), (q * 0.5, -0.044), (0, -0.05), (0, -0.046), (q * 0.45, -0.040), (q * 0.85, -0.018)], p + Vector((0, 0.030, 0)), L['refl'], (90, 0, 0), 32)); P += both(lathe([(0, 0.0), (0.009, -0.003), (0.010, -0.02), (0.006, -0.046)], p + Vector((0, 0.036, 0)), L['refl'], (90, 0, 0), 14))
    xm = max(x for x, _ in hl['ol']); am = clip(hl['ol'], 0, xm - 0.085, 9); cen = np.mean(am, 0); am = [tuple(cen + (np.array(q) - cen) * 0.86) for q in am]; P += both(fill(sk, 'front', dense(am, 0.03), L['amber'], off=-0.030))
    tl = c['tail']; to = dense(fillet(tl['ol'], 0.018, 4), 0.03); C += both(prism(sk, 'rear', to, 0.05, 0.02, L['dark'], 0.96)); ax = 1 if 'vsplit' in tl else 0; cuts = tl.get('vsplit') or tl['split']; tails = []
    for i, (a, lk) in enumerate(cuts):
        e = cuts[i + 1][0] if i + 1 < len(cuts) else 9; part = clip(fillet(tl['ol'], 0.018, 4), ax, a if i else -9, e - 0.003 if e < 9 else 9)
        if len(part) > 2: tails += both(fill(sk, 'rear', dense(part, 0.03), L[lk], off=0.003, grow=-0.002))
    P += both(rail(sk, 'rear', to, [(-0.004, -0.02), (0.003, -0.02), (0.003, 0.002), (-0.004, 0.002)], L['trim'], True))
    # ---- grille
    gr = c['grille']; go = dense(fillet(gr['ol'], 0.012, 3), 0.05); C.append(prism(sk, 'front', go, 0.05, 0.06, L['dark'])); (x0, z0), (x1, z1) = np.min(gr['ol'], 0), np.max(gr['ol'], 0); gl = L['chrome'] if gr.get('chrome') else L['trim']
    for i in range(gr['bars']): z = z0 + (z1 - z0) * (i + 0.5) / gr['bars']; P.append(rail(sk, 'front', [(x0 - 0.004 + (x1 - x0 + 0.008) * k / 10, z) for k in range(11)], [(-0.0055, -0.035), (0.0055, -0.035), (0.0035, -0.006), (-0.0035, -0.006)], gl))
    for k in range(1, 6 if not gr.get('chrome') else 4): x = x0 + (x1 - x0) * k / (6 if not gr.get('chrome') else 4); P.append(rail(sk, 'front', [(x, z0 - 0.002), (x, (z0 + z1) / 2), (x, z1 + 0.002)], [(-0.003, -0.04), (0.003, -0.04), (0.003, -0.014), (-0.003, -0.014)], L['trim']))
    if gr['frame']: P.append(rail(sk, 'front', go, [(-0.007, -0.01), (0.007, -0.01), (0.005, 0.006), (-0.005, 0.006)], L['chrome'], True))
    # ---- flanks
    for sw in c['wheels']:
        R_ = arch + 0.004; arc = [(sw + R_ * math.cos(a), r + 0.01 + R_ * math.sin(a)) for a in [math.radians(-22 + 224 * i / 44) for i in range(45)]]; f = 1.7 if v in ('pickup', 'van') else 1.0
        P += both(rail(sk, 'side', arc, [(-0.006 * f, -0.030), (0.010 * f, -0.030), (0.013 * f, 0.0015), (0.004 * f, 0.005 * f), (-0.005 * f, 0.0045 * f)], pt))
    m = c['mould']; f_, b_ = c['wheels']; fr = f_ - arch - 0.055; e = b_ + arch + 0.055; at = fr; segs = []                          # one strip for each panel it crosses
    for poly, rr in c['doors']:
        q = [tuple(p) for p in fillet(poly, rr, 6)]; x_ = [p[0] + (r_[0] - p[0]) * (m - p[1]) / (r_[1] - p[1]) for p, r_ in zip(q, q[1:] + q[:1]) if (p[1] - m) * (r_[1] - m) < 0]
        if x_: segs += [(at, min(fr, max(x_))), (min(fr, max(x_)), max(e, min(x_)))]; at = min(x_)
    segs.append((at, e))
    for a, b2 in segs:
        if a - b2 > 0.12: P += both(rail(sk, 'side', dense([(a - 0.006, m), (b2 + 0.006, m)], 0.06, False), [(-0.022, -0.004), (0.022, -0.004), (0.019, 0.007), (0.0, 0.0095), (-0.019, 0.007)], L['trim']))
    for s, z in c['handles']: q = []; P += both(handle(sk, s, z, L, pt, q)); C += both(q[0])
    for q in mirrors(c, L, pt if v in ('sedan', 'hatchback', 'police', 'wreck') else L['trim']): P += both(q)
    for x in (-0.28, 0.30):                                       # wipers, parked
        zb = c['front_glass'][0]; q0, q1 = (x * 1.25 + 0.10, zb + 0.006), (x * 1.25 - 0.36, zb + 0.040); P.append(rail(sk, 'front', dense([q0, q1], 0.05, False), [(-0.004, 0.002), (0.004, 0.002), (0.003, 0.012), (-0.003, 0.012)], L['trim'])); P.append(rail(sk, 'front', dense([(q0[0] - 0.02, zb - 0.02), (x * 1.25 - 0.13, zb + 0.022)], 0.05, False), [(-0.005, 0.010), (0.005, 0.010), (0.004, 0.018), (-0.004, 0.018)], L['trim']))
    # ---- bumpers, plates, pipe
    fb, rb_ = bumper(c, L, True, bl), bumper(c, L, False, bl)
    if c['intake']:
        s2 = Skin([fb]); io = dense(fillet(c['intake'], 0.03, 4), 0.05); cut(fb, prism(s2, 'front', io, 0.05, 0.045, L['dark'])); smooth(fb, 38); zz = [p[1] for p in c['intake']]; xx = max(p[0] for p in c['intake'])
        for k in (0.33, 0.67): z = min(zz) + (max(zz) - min(zz)) * k; P.append(rail(s2, 'front', [(-xx + 0.01 + (2 * xx - 0.02) * j / 8, z) for j in range(9)], [(-0.005, -0.04), (0.005, -0.04), (0.004, -0.012), (-0.004, -0.012)], L['trim']))
    P += [fb, rb_]
    for (x, z, s), f, i in ((c['plate'][0], True, 0), (c['plate'][1], False, 1)): P += plate_at(L, x, z, s, f, 0)
    P.append(tube([V(-0.5, 0.27 if r < 0.35 else 0.33, c['ends'][0] + 0.7), V(-0.52, 0.26 if r < 0.35 else 0.33, c['ends'][0] + 0.1), V(-0.53, 0.25 if r < 0.35 else 0.32, c['ends'][0] - 0.045)], 0.026, L['steel'], 14, caps=False))
    if v == 'police': P += lightbar(c, L)
    # ---- cut, then put the smooth shading back
    for i, t in enumerate(C): body = safe_cut(body, t, i)
    if v == 'police': livery(body, c, L, P, sk)
    P = [p for p in P if p is not None]; pcs, add = {}, []
    print('  open edges', leaks(body), flush=True)
    if v != 'wreck': body, pcs, add = openings(v, c, L, sk, body)
    for p in [body] + list(pcs.values()) if pcs else []: crumbs(p)
    want = (10800 if 'bed' not in c else 12000) if pcs else 14500; have = tris(body, *pcs.values())
    for p in [body] + list(pcs.values()): q = outside(p, sk) if pcs else []; (thin if pcs else decimate)(p, max(260, int(tris(p) * want / have))); smooth(p, 32); print('   outside moved', moved(p, q), 'tris', tris(p), flush=True); renormal(p, sk)
    own = [(owner(c, v, p, pcs) if pcs else 'body', p) for p in P] + add; k_ = min(1.0, (5400 if pcs else 8500) / tris(*[p for _, p in own]))
    for n, p in own:
        if tris(p) > 60 and k_ < 1 and p.data.materials[0].name != 'decal': decimate(p, max(40, int(tris(p) * k_))); smooth(p, 38)
    fit = {}
    for n, p in [('body', body)] + list(pcs.items()) + own: mark(p, PART.get(n, BODY)); fit.setdefault(n, []).append(p)
    P = [p for _, p in own]
    for p in tails: mark(p, TAIL)
    ins = inside(c, L)
    for p in ins:
        if tris(p) > 90: decimate(p, int(tris(p) * (0.45 if v == 'wreck' else 0.36))); smooth(p, 50)
    wh = wheel(c['wk'], r, c['tw'], L, 0.085 if v == 'wreck' else 0.0, 2700 if v == 'wreck' else 1560); he = helm(L)
    if pcs: decimate(he, 620); smooth(he, 50)
    for p in tails if pcs else []: decimate(p, int(tris(p) * 0.6)); smooth(p, 50)
    print(v, 'tris: body', tris(body), 'fittings', tris(*P), 'inside', tris(*ins), 'wheel', tris(wh), 'glass', tris(*glass.values()), 'opens', {k: tris(*q) for k, q in fit.items()}, flush=True)
    return c, L, dict(fit=fit, hinges=hinges(v, c, sk) if pcs else {}, body=body, parts=P, tails=tails, inside=ins, wheel=wh, helm=he, glass=glass, lens=lens)


# ------------------------------------------------------------------ what opens
def inset(poly, d):
    """a closed line drawn d further in (tight corners would fold over: points that come too near the old line are dropped)"""
    p = [np.array(q, float) for q in poly]; n = len(p); A = sum(p[i - 1][0] * p[i][1] - p[i][0] * p[i - 1][1] for i in range(n)); sg = 1 if A > 0 else -1; out = []
    a = np.array(p); e = np.roll(a, -1, 0) - a; l2 = np.maximum((e ** 2).sum(1), 1e-12)
    for i in range(n):
        t = p[(i + 1) % n] - p[i - 1]; t /= max(1e-9, np.linalg.norm(t)); q = p[i] + np.array((-t[1], t[0])) * sg * d; u = np.clip(((q - a) * e).sum(1) / l2, 0, 1)
        if np.sqrt(((a + e * u[:, None] - q) ** 2).sum(1).min()) > d * 0.93 and (not out or np.hypot(*(q - out[-1])) > 1e-4): out.append(tuple(q))
    return out


def hull(pts):
    p = sorted({(round(float(x), 5), round(float(y), 5)) for x, y in pts}); half = []
    for q in (p, p[::-1]):
        h = []
        for a in q:
            while len(h) > 1 and (h[-1][0] - h[-2][0]) * (a[1] - h[-2][1]) - (h[-1][1] - h[-2][1]) * (a[0] - h[-2][0]) <= 1e-9: h.pop()
            h.append(a)
        half += h[:-1]
    return half


def heart(poly):
    """a point inside from which the whole outline can be seen (as far from every edge's line as possible)"""
    p = np.array(poly, float); q = np.roll(p, -1, 0) - p; l = np.linalg.norm(q, axis=1); ok = l > 1e-6; p0, d = p[ok], q[ok] / l[ok][:, None]; A = np.sum(p[:, 0] * np.roll(p[:, 1], -1) - np.roll(p[:, 0], -1) * p[:, 1]); sg = 1 if A > 0 else -1
    lo, hi = p.min(0), p.max(0); g = np.stack(np.meshgrid(np.linspace(lo[0], hi[0], 60), np.linspace(lo[1], hi[1], 60)), -1).reshape(-1, 2)
    m = (sg * (d[None, :, 0] * (g[:, None, 1] - p0[None, :, 1]) - d[None, :, 1] * (g[:, None, 0] - p0[None, :, 0]))).min(1); return g[int(m.argmax())]


def shell(sk, kind, outline, out, deep, look):
    """a tool that takes the skin inside an outline, `deep` thick everywhere, from `out` outside it"""
    ax = {'side': Vector((1, 0, 0)), 'front': Vector((0, -1, 0)), 'rear': Vector((0, 1, 0)), 'top': Vector((0, 0, 1))}[kind]; c = heart(outline); rs = []
    def at(a, b):                                              # exactly below the point asked for, also where the skin has curved away
        p = sk.hit(kind, a, b)[0]; return {'side': Vector((p.x, -a, b)), 'front': Vector((a, p.y, b)), 'rear': Vector((a, p.y, b)), 'top': Vector((a, -b, p.z))}[kind]
    H = {k: [at(*(c + (np.array(q) - c) * k)) for q in outline] for k in (1, 0.8, 0.55, 0.3, 0.08)}
    for k in (0.08, 0.3, 0.55, 0.8, 1): rs.append([p + ax * out for p in H[k]])
    for k in (1, 0.8, 0.55, 0.3, 0.08): rs.append([p - ax * deep for p in H[k]])
    return rings(rs, look, angle=30)


def block(kind, outline, a, b, look):
    """a straight block between two absolute places along the line of sight (game x, height or length)"""
    f = {'side': lambda q, d: V(d, q[1], q[0]), 'rear': lambda q, d: V(q[0], q[1], d), 'top': lambda q, d: V(q[0], d, q[1])}[kind]; return rings([[f(q, a) for q in outline], [f(q, b) for q in outline]], look, angle=30)


def volume(o): bm = bmesh.new(); bm.from_mesh(o.data); v = bm.calc_volume(signed=True); bm.free(); return v


def solid_cut(o, tool, op='DIFFERENCE'):
    """a boolean between two closed shapes that has to come out right: what is cut off and what stays must add up; two solvers, a few nudges, the best one"""
    va, vt = volume(o), volume(tool); best = None; do = lambda how, t, op_: cut(copy(o), copy(t), op_, solver=how)
    for k in range(4):
        t = copy(tool, T(0.00031 * k, 0.00047 * k, -0.00037 * k))
        for how in ('MANIFOLD', 'EXACT'):
            c = do(how, t, op)
            if tris(c) < 20 or (op != 'UNION' and len(c.data.vertices) == len(o.data.vertices)): bpy.data.objects.remove(c); continue
            v = volume(c); q = do(how, t, 'INTERSECT' if op != 'INTERSECT' else 'DIFFERENCE'); vq = volume(q) if tris(q) else 0.0; bpy.data.objects.remove(q)
            err = abs({'DIFFERENCE': va - vq, 'UNION': va + vt - vq, 'INTERSECT': va - vq}[op] - v) + 0.001 * leaks(c)
            if err > 1e-3: print('    ', op, how, k, round(va, 4), round(vt, 4), 'left', round(v, 4), 'off', round(vq, 4), 'leaks', leaks(c), flush=True)
            if best is None or err < best[0]:
                if best: bpy.data.objects.remove(best[1])
                best = (err, c)
            else: bpy.data.objects.remove(c)
            if best[0] < 5e-4: break
        bpy.data.objects.remove(t)
        if best and best[0] < 5e-4: break
    if best is None or best[0] > 0.02: raise RuntimeError(f'{op} failed: {va:.4f} {vt:.4f} {best and best[0]}')
    if best[0] > 1e-3: print('  ', op, 'is off by', round(best[0], 5), 'of', round(va, 3), round(vt, 3), flush=True)
    bpy.data.objects.remove(o); bpy.data.objects.remove(tool); return best[1]


def crumbs(o, least=6e-5):
    """throw away the slivers a cut leaves lying about: loose lumps of next to no volume"""
    bm = bmesh.new(); bm.from_mesh(o.data); seen = set(); dead = []
    for f0 in bm.faces:
        if f0 in seen: continue
        st, lump = [f0], []; seen.add(f0)
        while st:
            f = st.pop(); lump.append(f)
            for e in f.edges:
                for g in e.link_faces:
                    if g not in seen: seen.add(g); st.append(g)
        vol = 0.0
        for f in lump:
            v = [l.vert.co for l in f.loops]
            for i in range(1, len(v) - 1): vol += v[0].dot(v[i].cross(v[i + 1])) / 6
        if abs(vol) < least: dead += lump
    if dead: bmesh.ops.delete(bm, geom=dead, context='FACES'); bm.to_mesh(o.data)
    bm.free(); return o


def thin(o, target, looks_=('bayw', 'jamb', 'in_wall', 'in_dark', 'steelp'), hold=('bayw', 'steelp')):
    """fewer triangles, but the flat walls that the cuts left stay flat: they are joined up first and then kept out of it"""
    realize(o); bm = bmesh.new(); bm.from_mesh(o.data); flat = {i for i, m in enumerate(o.data.materials) if m and m.name in looks_}; hold = {i for i, m in enumerate(o.data.materials) if m and m.name in hold}; F = [f for f in bm.faces if f.material_index in flat]
    E_ = [e for e in {e for f in F for e in f.edges} if len(e.link_faces) == 2 and all(f.material_index in flat for f in e.link_faces)]
    bmesh.ops.dissolve_limit(bm, angle_limit=math.radians(0.6), verts=[], edges=E_, delimit={'MATERIAL'})
    bm.verts.index_update(); keep = {v.index for f in bm.faces if f.material_index in hold and f.calc_area() > 0.020 for v in f.verts}
    bmesh.ops.triangulate(bm, faces=bm.faces); bm.to_mesh(o.data); bm.free(); n = tris(o)
    if n > target:
        g = o.vertex_groups.new(name='keep'); g.add(sorted(keep), 1.0, 'REPLACE'); m = o.modifiers.new('d', 'DECIMATE'); m.ratio = target / n; m.use_collapse_triangulate = True; m.vertex_group = 'keep'; m.invert_vertex_group = True; realize(o); o.vertex_groups.clear()
    return o


def outside(o, sk):
    """points of the painted outside, to see afterwards how far thinning has moved it"""
    names = [m.name for m in o.data.materials]; ps = [p.center.copy() for p in o.data.polygons if names[p.material_index] in ('paint', 'white')]; return [p for p in ps if sk.t.find_nearest(p)[3] < 0.002]


def moved(o, pts): t = BVHTree.FromPolygons([v.co for v in o.data.vertices], [tuple(p.vertices) for p in o.data.polygons]); d = sorted((t.find_nearest(p)[3] for p in pts), reverse=True) or [0]; return round(d[0], 4), round(d[len(d) // 50], 4)


def take(body, *tools):
    """(what is left, what comes away): the tools together cut one piece out of the body"""
    t = tools[0]
    for q in tools[1:]: t = solid_cut(t, q, 'UNION')
    v = volume(body)
    for k in range(4):
        n_ = copy(t, T(0.00031 * k, 0.00047 * k, -0.00037 * k)); a, b = solid_cut(copy(body), copy(n_)), solid_cut(copy(body), n_, 'INTERSECT')
        if k: print('   take', k, round(v, 5), round(volume(a), 5), round(volume(b), 5), 'tool', round(volume(t), 5), flush=True)
        if abs(volume(a) + volume(b) - v) < 5e-3: bpy.data.objects.remove(body); bpy.data.objects.remove(t); return a, b
        bpy.data.objects.remove(a); bpy.data.objects.remove(b)
    raise RuntimeError('a part would not come off')


def door_lines(c, i):
    """outline of door i, and the smaller one further in (the sill stays with the body)"""
    poly, rr = c['doors'][i]; o = dense(fillet(poly, rr, 6), 0.03); z = min(q[1] for q in o); n = inset(o, 0.030); return o, dense(clip(n, 1, z + 0.085, 99), 0.06)


def card(c, L, i, w):
    """the inner side of the left door i: panel, cloth, arm rest, winder, lever, pocket"""
    o, n = door_lines(c, i); zt = min(p[1] for p in c['windows'][i][0]) - 0.030; lo = min(q[1] for q in n) + 0.035; q = clip(inset(n, 0.030), 1, lo, zt); s0, s1 = min(p[0] for p in q), max(p[0] for p in q); P = [block('side', q, w + 0.012, w - 0.016, L['in_dash'])]
    a, b = (max(p[0] for p in q if p[1] < lo + 0.12) if False else s1), s0; mid = (a + b) / 2; hh = zt - lo; x = w - 0.016; back = lambda z: max(p[0] for p in q if abs(p[1] - z) < 0.12); fr = lambda z: min(p[0] for p in q if abs(p[1] - z) < 0.12)
    z1, z2 = lo + hh * 0.46, lo + hh * 0.80; e0, e1 = fr((z1 + z2) / 2) + 0.05, back((z1 + z2) / 2) - 0.05; P.append(block('side', dense(fillet([(e0, z1), (e1, z1), (e1, z2), (e0, z2)], 0.03, 3), 0.2), x + 0.004, x - 0.007, L['in_seat']))
    P.append(box((0.045, a - b - 0.06, 0.035), V(x - 0.004, zt - 0.012, mid), L['in_dark'], b=0.014, seg=3))
    ar = min(0.40, (e1 - e0) * 0.62); ac = e0 + 0.05 + ar / 2; P.append(box((0.060, ar, 0.050), V(x - 0.032, z1 + 0.035, ac), L['in_dark'], b=0.016, seg=3)); P.append(tube([V(x - 0.005, z1 + 0.05, ac + ar * 0.5), V(x - 0.045, z1 + 0.075, ac + ar * 0.5 - 0.005), V(x - 0.045, z1 + 0.14, ac + ar * 0.5 + 0.05), V(x - 0.005, z1 + 0.165, ac + ar * 0.5 + 0.06)], 0.011, L['in_dark'], 8))
    k = e1 - 0.10; z = z1 + 0.06; P += [lathe([(0, 0), (0.030, 0), (0.028, 0.010), (0.014, 0.016), (0, 0.016)], V(x - 0.004, z, k), L['in_dark'], (0, -90, 0), 16), tube([V(x - 0.018, z, k), V(x - 0.026, z - 0.035, k - 0.035), V(x - 0.026, z - 0.075, k - 0.055)], 1.0, L['chrome'], profile=[(0.009, 0.003), (-0.009, 0.003), (-0.009, -0.003), (0.009, -0.003)], up=(1, 0, 0)), lathe([(0, 0), (0.011, 0), (0.013, 0.018), (0.010, 0.028), (0, 0.030)], V(x - 0.027, z - 0.075, k - 0.055), L['in_dark'], (0, -90, 0), 12)]
    P += [box((0.010, 0.11, 0.050), V(x - 0.002, z2 + 0.005 + 0.03, e1 - 0.06), L['in_dark'], b=0.004), box((0.007, 0.075, 0.016), V(x - 0.012, z2 + 0.040, e1 - 0.065), L['chrome'], b=0.003)]
    if s1 - s0 > 0.75: P += [lathe([(0.075, 0), (0.072, 0.007), (0.060, 0.004), (0, 0.007)], V(x, lo + 0.11, back(lo + 0.1) - 0.13), L['in_dark'], (0, -90, 0), 22), box((0.030, 0.42, 0.105), V(x - 0.012, lo + 0.075, fr(lo + 0.1) + 0.29), L['in_dash'], b=0.010, seg=2)]
    return [p for p in P if p]


def seal_line(sk, kind, outline, deep, L): return rail(sk, kind, outline, [(-0.006, -deep - 0.004), (0.006, -deep - 0.004), (0.006, -deep + 0.006), (-0.006, -deep + 0.006)], L['seal'], True, soft=0)


def openings(v, c, L, sk, body):
    """(the body with its holes, {part: the piece that came out}, things to add to parts)"""
    out = {}; add = []; j = L['jamb']; h = c['house']; cv = c['cavity']; arch, r = c['arch'], c['r']; bay = L['bayw']; carpet = L['in_dark']
    # hood: a thin skin, and a hole under it down to the undertray
    hd = c['hood']; hp = hd[1:-1]; hp = [(x, s) for x, s in hp] + [(0, hd[-1][1])] + [(-x, s) for x, s in hp[::-1]] + [(0, hd[0][1])]; hp = dense(fillet(hp, 0.06, 5), 0.06)
    body, out['hood'] = take(body, shell(sk, 'top', hp, 0.05, 0.020, j)); b = c['bay']; ztop = r + arch + 0.05; f_ = c['wheels'][0] + arch + 0.045
    room = lambda s0, s1, h0, h1, w, lk: box((2 * w, s1 - s0, h1 - h0), V(0, (h0 + h1) / 2, (s0 + s1) / 2), lk, b=0); well = room(b[0], b[1] - 0.003, b[2], max(ztop + 0.012, b[5]), b[3], bay)
    if f_ < b[1] - 0.08: well = solid_cut(well, room(f_, b[1] - 0.008, b[2] + 0.06, ztop + 0.009, b[4], bay), 'UNION')
    body = solid_cut(body, solid_cut(well, block('top', hull([(x, min(b[1] + 0.015, s)) for x, s in inset(hp, 0.042)]), 2.2, ztop, bay), 'UNION'))
    # under the hood: a pressed frame, felt, the catch; a rod to prop it up
    q = inset(hp, 0.075); hat = [(-0.030, -0.0205), (-0.020, -0.034), (0.020, -0.034), (0.030, -0.0205)]; add.append(('hood', rail(sk, 'top', q, hat, j, True))); cx = [min(p[0] for p in q) * 0.86, max(p[0] for p in q) * 0.86]; sr_, sf_ = min(p[1] for p in q), max(p[1] for p in q); sm_ = (sr_ + sf_) / 2
    for a, b_ in (((cx[0], sr_ + 0.10), (cx[1] * 0.55, sf_ - 0.02)), ((cx[1], sr_ + 0.10), (cx[0] * 0.55, sf_ - 0.02))): add.append(('hood', rail(sk, 'top', dense([a, b_], 0.12, False), hat, j)))
    add.append(('hood', fill(sk, 'top', inset(hp, 0.11), L['felt'], off=-0.024))); add[-1][1].data.flip_normals()
    p = sk.hit('top', 0, sf_ + 0.02)[0]; add.append(('hood', tube([p + Vector((-0.03, 0, -0.02)), p + Vector((-0.03, 0, -0.050)), p + Vector((0.03, 0, -0.050)), p + Vector((0.03, 0, -0.02))], 0.005, L['steel'], 6)))
    x = b[4] - 0.03 if f_ < b[1] - 0.08 else b[3] - 0.03; y = ztop + 0.006; add.append(('body', tube([V(-x, y, b[1] - 0.05), V(x * 0.5, y + 0.004, b[1] - 0.05), V(x * 0.55, y + 0.02, b[1] - 0.05)], 0.0045, L['steel'], 6)))
    # doors: the skin, and behind it a smaller block right through to the cabin
    names = ['door_f', 'door_r']
    for i in range(len(c['doors'])):
        o, n = door_lines(c, i)
        for sg, e in ((1, 'l'), (-1, 'r')):
            t1, t2 = shell(sk, 'side', o, 0.05, 0.032, j), shell(sk, 'side', n, 0.07, 0.42 if v != 'pickup' else 0.36, j)
            for sw in c['wheels']:                                # the wheel's housing stays with the body
                w_ = np.array((sw, r + 0.01)); R_ = arch + 0.05; q = min(n, key=lambda q: np.hypot(*(np.array(q) - w_)))
                if np.hypot(*(np.array(q) - w_)) < R_ - 0.004: x1 = sk.hit('side', *q)[0].x - 0.075; t2 = solid_cut(t2, cyl(R_, x1 - 0.30, V((x1 + 0.30) / 2, r + 0.01, sw), j, (0, 90, 0), 48, b=0))
            if sg < 0: a, b_ = mirror_x(t1), mirror_x(t2); bpy.data.objects.remove(t1); bpy.data.objects.remove(t2); t1, t2 = a, b_
            body, out[names[i] + e] = take(body, t1, t2)
        for p in card(c, L, i, cv['w']): add += [(names[i] + 'l', p), (names[i] + 'r', mirror_x(p))]
        ln = seal_line(sk, 'side', dense(n, 0.10), 0.034, L); add += [('body', ln), ('body', mirror_x(ln))]; s1 = max(q[0] for q in o); zs = [q[1] for q in o if q[0] > s1 - 0.10]; z0, z1 = min(zs), max(zs)
        for f in (0.22, 0.72): z = z0 + (min(z1, 0.95 if v not in ('van', 'pickup') else 1.15) - z0) * f; p = sk.hit('side', s1 - 0.02, z)[0]; g = box((0.045, 0.075, 0.055), p + Vector((-0.050, -0.020, 0)), j, b=0.004); add += [('body', g), ('body', mirror_x(g))]
        p = sk.hit('side', min(q[0] for q in n) + 0.0, (z0 + z1) / 2 + 0.05)[0]; g = tube([p + Vector((-0.055, 0.008, -0.02)), p + Vector((-0.055, -0.018, -0.02)), p + Vector((-0.055, -0.018, 0.02)), p + Vector((-0.055, 0.008, 0.02))], 0.005, L['steel'], 6); add += [('body', g), ('body', mirror_x(g))]
    # behind
    bt = c['boot']; rear = lambda q, a, b_, lk: block('rear', q, a, b_, lk)
    if v in ('sedan', 'police'):
        t1 = shell(sk, 'top', [(x, max(s, -2.335)) for x, s in dense(bt['top'], 0.05)], 0.06, 0.024, j); t2 = shell(sk, 'rear', dense(bt['rear'], 0.05), 0.05, 0.026, j)
        body, out['boot'] = take(body, t1, t2); thr = [(x * 0.94, s) for x, s in inset(dense(bt['top'], 0.05), 0.035)]
        well = solid_cut(block('top', hull([(x, max(-2.300, s)) for x, s in thr]), 1.3, 0.70, j), block('rear', [(0.36, 0.690), (0.36, 0.97), (-0.36, 0.97), (-0.36, 0.690)], -2.7, -2.25, j), 'UNION')
        well = solid_cut(solid_cut(room(-2.285, -1.74, 0.40, 0.712, 0.70, carpet), room(-1.752, -1.40, 0.404, 0.86, 0.50, carpet), 'UNION'), well, 'UNION'); body = solid_cut(body, well)
        add.append(('body', box((1.30, 0.50, 0.012), V(0, 0.408, -2.02), L['in_wall'], b=0.003)))
    elif v == 'hatchback':
        o = dense(fillet(bt['rear'], 0.05, 5), 0.05); n = inset(o, 0.034); body, out['boot'] = take(body, shell(sk, 'rear', o, 0.05, 0.034, j), shell(sk, 'rear', n, 0.07, 0.24, j))
        q = clip(inset(n, 0.03), 1, 0.70, 0.97); add += [('boot', block('rear', q, -1.905, -1.885, L['in_dash'])), ('body', box((1.24, 0.30, 0.016), V(0, 0.93, -1.70), carpet, b=0.004)), ('body', seal_line(sk, 'rear', dense(n, 0.10), 0.036, L))]
    elif v == 'pickup':
        o = dense([(0.803, 0.632), (0.803, 1.30), (-0.803, 1.30), (-0.803, 0.632)], 0.08); body, out['boot'] = take(body, rear(o, -3.0, -2.6525, j))
        for x in (-0.55, 0.0, 0.55): add.append(('boot', box((0.05, 0.012, 0.36), V(x, 0.92, -2.650), L['steelp'], b=0.004)))
        for s_ in (1, -1): add.append(('body', box((0.012, 0.03, 0.03), V(s_ * 0.797, 1.02, -2.62), L['steel'], b=0.003)))
        P_ = box((0.13, 0.014, 0.03), V(0, 1.075, -2.735), L['trim'], b=0.004); add.append(('boot', P_))
    elif v == 'van':
        full = dense(fillet(bt['rear'], 0.05, 5), 0.05)
        for sg, k in ((1, 'boot'), (-1, 'boot2')):
            o = dense(clip(full, 0, 0.0, 9) if sg > 0 else clip(full, 0, -9, 0.0), 0.05); n = dense(clip(inset(full, 0.030), 0, *((0.0, 9) if sg > 0 else (-9, 0.0))), 0.05); body, out[k] = take(body, shell(sk, 'rear', o, 0.05, 0.032, j), shell(sk, 'rear', n, 0.07, 0.20, j))
            q = clip(clip(inset(n, 0.03), 1, 0.66, 1.17), 0, *((0.03, 9) if sg > 0 else (-9, -0.03))); add += [(k, block('rear', q, -2.606, -2.588, L['in_wall'])), (k, box((0.10, 0.012, 0.022), V(sg * 0.10, 1.02, -2.578), L['chrome'], b=0.004))]
        add.append(('body', seal_line(sk, 'rear', dense(inset(full, 0.030), 0.12), 0.036, L)))
    return body, out, add


def hinges(v, c, sk):
    """where each part turns: a point, an axis (the turn that opens it is positive) and how far"""
    out = {}; r3 = lambda p: [round(float(x), 3) for x in p]; g = lambda p: (p.x, p.z, -p.y); hd = c['hood']; p = sk.hit('top', 0.5, min(s for x, s in hd if abs(x) > 0.4) + 0.01)[0]; out['hood'] = dict(at=r3((0, p.z - 0.02, -p.y)), axis=[-1, 0, 0], open=62)
    for i, nm in enumerate(['door_f', 'door_r'][:len(c['doors'])]):
        o, _ = door_lines(c, i); s = max(q[0] for q in o) - 0.015; z = min(q[1] for q in o); z = z + 0.35; x = sk.hit('side', s, z)[0].x - 0.045
        out[nm + 'l'] = dict(at=r3((x, z, s)), axis=[0, -1, 0], open=66 if i == 0 else 68); out[nm + 'r'] = dict(at=r3((-x, z, s)), axis=[0, 1, 0], open=66 if i == 0 else 68)
    if v in ('sedan', 'police'): out['boot'] = dict(at=[0, 0.945, -1.868], axis=[1, 0, 0], open=74)
    elif v == 'hatchback': p = sk.hit('rear', 0.0, 1.425)[0]; out['boot'] = dict(at=r3((0, p.z - 0.005, -p.y + 0.02)), axis=[1, 0, 0], open=76)
    elif v == 'pickup': out['boot'] = dict(at=[0, 0.640, -2.665], axis=[-1, 0, 0], open=88)
    elif v == 'van':
        for sg, k in ((1, 'boot'), (-1, 'boot2')): p = sk.hit('rear', sg * 0.835, 1.0)[0]; out[k] = dict(at=r3((sg * 0.842, 1.2, -p.y + 0.012)), axis=[0, -sg, 0], open=105)
    return out


def owner(c, v, p, names):
    """which part a fitting sits on"""
    lo, hi = bounds(p); m = (lo + hi) / 2; x, h, s = m.x, m.z, -m.y
    if abs(x) > 0.55:
        for i, nm in enumerate(['door_f', 'door_r'][:len(c['doors'])]):
            if inside_poly((s, h), door_lines(c, i)[0]) and (hi.y - lo.y) < 1.80: return nm + ('l' if x > 0 else 'r')
    if 'boot' in names and s < c['wheels'][1] - 0.35:
        b = c['boot']['rear']; q = (x, h)
        if v == 'van': return ('boot' if x > 0 else 'boot2') if inside_poly(q, b) and hi.x - lo.x < 1.0 else 'body'
        if v != 'pickup' and inside_poly(q, b) and (v == 'hatchback' or h < 0.93): return 'boot'
    return 'body'


def lightbar(c, L):
    z = c['house']['h1'] + 0.095; s = -0.36; P = [box((1.10, 0.24, 0.035), V(0, z + 0.022, s), L['trim'], b=0.01), box((0.16, 0.22, 0.10), V(0, z + 0.082, s), L['trim'], b=0.012)]
    for x in (-0.42, 0.42): P.append(box((0.05, 0.10, 0.05), V(x, z - 0.012, s), L['chrome'], b=0.008))
    for x in (-0.30, 0.30): P.append(lathe([(0.045, 0.0), (0.03, -0.03), (0, -0.035)], V(x, z + 0.09, s), L['refl'], (90, 0, 0), 20))
    return P


def livery(body, c, L, P, sk):
    """black with white doors and roof"""
    names = [m.name for m in body.data.materials]; body.data.materials.append(L['white']); wi = len(names); bm = bmesh.new(); bm.from_mesh(body.data)
    for z in (0.985, 1.30): bmesh.ops.bisect_plane(bm, geom=bm.verts[:] + bm.edges[:] + bm.faces[:], plane_co=(0, 0, z), plane_no=(0, 0, 1), dist=1e-6)          # straight edges to paint up to
    bm.to_mesh(body.data); bm.free()
    for p in body.data.polygons:
        if names[p.material_index] != 'paint': continue
        q = p.center; s, x, h = -q.y, abs(q.x), q.z
        door = x > 0.55 and any(inside_poly((s, h), fillet(d[0], d[1], 6)) for d in c['doors'])
        if door or h > 1.30 or (h > 0.985 and s > 0): p.material_index = wi
    for sg in (1, -1):
        for t, s, z, sz in (('SHERIFF', 0.30, 0.76, 0.17), ('COUNTY PATROL', 0.30, 0.635, 0.055)):
            o = text_on(sk, 'side', t, None, sz, None); vs = o.data.vertices
            for v_ in vs: p, n = sk.hit('side', s - v_.co.x * 1.0 * (1 if sg > 0 else -1) * (1 if True else 1), z + v_.co.y); v_.co = Vector((p.x * sg + n.x * sg * 0.0010, p.y, p.z))
            o.data.materials.append(L['decal']); bm = bmesh.new(); bm.from_mesh(o.data); [f.normal_flip() for f in bm.faces if f.normal.x * sg < 0]; bm.to_mesh(o.data); bm.free(); box_uv(o); P.append(o)


def inside_poly(q, poly):
    x, y = q; r = False
    for i in range(len(poly)):
        (x0, y0), (x1, y1) = poly[i - 1], poly[i]
        if (y0 > y) != (y1 > y) and x < (x1 - x0) * (y - y0) / (y1 - y0) + x0: r = not r
    return r


def tile_noise(n, beta=2.0, seed=0, cut_=1):
    """fractal noise that tiles, 0..1"""
    r = np.random.default_rng(seed); f = np.fft.fftfreq(n) * n; k = np.hypot(*np.meshgrid(f, f)); k[0, 0] = 1; a = np.where(k < cut_, 0, k ** (-beta / 2)); x = np.fft.ifft2(np.fft.fft2(r.standard_normal((n, n))) * a).real
    x = (x - x.mean()) / x.std(); return np.clip(0.5 + x * 0.22, 0, 1)


def sm(x, a, b): t = np.clip((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t)


def glass_maps():
    """window glass with years of dust on it, and shattered glass"""
    n = 512; a = tile_noise(n, 2.2, 1, 2); b = tile_noise(n, 1.4, 2, 6); st_ = tile_noise(n, 1.6, 3, 3); st_ = np.repeat(st_[:1], n, 0) * 0.7 + st_ * 0.3
    dust = np.clip(0.14 + 0.34 * sm(a * 0.75 + b * 0.25, 0.35, 0.85) + 0.16 * sm(st_, 0.45, 0.8), 0, 1); w = np.array([0.020, 0.026, 0.026]); d = np.array([0.30, 0.275, 0.225]); srgb = lambda x: np.where(x <= 0.0031308, x * 12.92, 1.055 * np.clip(x, 1e-6, 1) ** (1 / 2.4) - 0.055)
    def out(name, dust, extra=None, normal=None):
        al = 0.30 + 0.42 * dust; rgb = w + (d - w) * dust[..., None]
        if extra is not None: rgb = rgb + (np.array([0.62, 0.68, 0.66]) - rgb) * extra[..., None]; al = np.maximum(al, 0.25 + 0.6 * extra)
        A = os.path.join(WORK, name + '_a.png'); Image.fromarray((np.dstack([srgb(rgb), al]) * 255 + 0.5).astype(np.uint8), 'RGBA').save(A)
        R_ = os.path.join(WORK, name + '_r.png'); ro = 0.05 + 0.6 * dust; ro = ro if extra is None else np.maximum(ro, extra * 0.5); Image.fromarray((np.dstack([np.ones_like(ro), ro, np.zeros_like(ro)]) * 255).astype(np.uint8)).save(R_)
        h = normal if normal is not None else b * 0.2; gx = np.roll(h, -1, 1) - np.roll(h, 1, 1); gy = np.roll(h, 1, 0) - np.roll(h, -1, 0); N = np.dstack([-gx, -gy, np.ones_like(h) * 0.5]); N /= np.linalg.norm(N, axis=2, keepdims=True); B = os.path.join(WORK, name + '_n.png'); Image.fromarray(((N * 0.5 + 0.5) * 255).astype(np.uint8)).save(B); ship_maps(name, A, B, R_, alpha=True)
    out('car_glass', dust)
    r = np.random.default_rng(5); P = r.random((420, 2)) * n; yy, xx = np.mgrid[0:n, 0:n]; f1 = np.full((n, n), 1e9); f2 = f1.copy(); idx = np.zeros((n, n))
    for i, (x, y) in enumerate(P):
        dx = np.abs(xx - x); dy = np.abs(yy - y); q = np.hypot(np.minimum(dx, n - dx), np.minimum(dy, n - dy)); m = q < f1; f2 = np.where(m, f1, np.minimum(f2, q)); idx = np.where(m, i, idx); f1 = np.where(m, q, f1)
    cr = 1 - sm(f2 - f1, 0.0, 2.2); out('car_crazed', np.clip(dust + 0.2, 0, 1), cr * 0.9 + 0.12, (r.random(420) * 0.8)[idx.astype(int)])
    material('car_glass', maps='car_glass', alpha='blend', two_sided=True, uv=[0.8, 0.8]); material('car_crazed', maps='car_crazed', alpha='blend', two_sided=True, uv=[2.0, 2.0])
    x = np.arange(256) / 256; fl = np.abs(np.sin(x * math.pi * 8)); fl = np.tile(fl, (256, 1)); y = np.abs(np.sin(x * math.pi * 2)) ** 0.5; h = (fl * 1.6 + y[:, None] * 0.4).T; gx = np.roll(h, -1, 1) - np.roll(h, 1, 1); gy = np.roll(h, 1, 0) - np.roll(h, -1, 0); N = np.dstack([-gx * 2, -gy * 2, np.ones_like(h) * 0.5]); N /= np.linalg.norm(N, axis=2, keepdims=True)
    p = [os.path.join(WORK, f'car_lens_{k}.png') for k in 'anr']; dd = np.asarray(Image.fromarray((dust * 255).astype(np.uint8)).resize((256, 256)), float) / 255; Image.fromarray((np.dstack([srgb(np.array([0.5, 0.52, 0.5]) + (d - 0.4) * dd[..., None]), 0.22 + 0.5 * dd]) * 255).astype(np.uint8), 'RGBA').save(p[0]); Image.fromarray(((N * 0.5 + 0.5) * 255).astype(np.uint8)).save(p[1]); Image.fromarray((np.dstack([np.ones_like(dd), 0.08 + 0.5 * dd, 0 * dd]) * 255).astype(np.uint8)).save(p[2]); ship_maps('car_lens', *p, alpha=True); material('car_lens', maps='car_lens', alpha='blend', uv=[3.0, 7.0])
    material('car_bar_red', color=[0.42, 0.02, 0.015], rough=0.18, clearcoat=0.6, coat_rough=0.1); material('car_bar_blue', color=[0.015, 0.05, 0.36], rough=0.18, clearcoat=0.6, coat_rough=0.1)


def wreck_shape(objs):
    """down on its rims, the nose stove in, dents all along"""
    for o in objs:
        for v in o.data.vertices:
            s, x, h = -v.co.y, v.co.x, v.co.z; f = max(0.0, min(1.0, (s - 0.95) / 1.4)); g = f * f * (3 - 2 * f); side = 0.5 + 0.5 * math.tanh(x * 2.2)
            n = Vector((noise.noise(Vector((x * 2.1, s * 2.1, h * 2.1 + 7))), noise.noise(Vector((x * 2.1 + 9, s * 2.1, h * 2.1))), noise.noise(Vector((x * 2.1, s * 2.1 + 5, h * 2.1)))))
            ds = -g * (0.06 + 0.20 * side) * (0.6 + 0.5 * min(1.0, h)); dh = g * 0.16 * math.exp(-((s - 1.62) / 0.34) ** 2) * (1 if h > 0.62 else 0.25) - g * 0.05; k = 0.022 + 0.085 * g
            dn = noise.noise(Vector((x * 0.6 + 3, s * 1.25, h * 1.3))); dent = -0.05 * max(0.0, dn - 0.18) * 3 * (1 if abs(x) > 0.55 else 0)
            v.co.x += n.x * k + math.copysign(dent, x); v.co.y -= ds + n.y * k * 0.7; v.co.z += dh + n.z * k * 0.8 - 0.105
        smooth(o, 38)


def ship(v, c, L, D):
    if v == 'wreck': wreck_shape([D['body']] + D['parts'] + D['tails'] + D['inside'] + list(D['glass'].values()) + D['lens'])
    name = 'car_' + v; o = join([p for l in D['fit'].values() for p in l] + D['tails'] + D['inside'] + [D['wheel'], D['helm']]); extra = []; apart = {WHEEL: 6.0, HELM: 6.0, **{k: 9.0 + 3 * i for i, k in enumerate(PART.values())}}
    # everything that moves is baked well away from the body, so that the light under it is that of an open car
    vi = {i: apart[a.value] for p, a in zip(o.data.polygons, o.data.attributes['part'].data) if a.value in apart for i in p.vertices}
    for i, d in vi.items(): o.data.vertices[i].co.x += d
    FARGROUND[0] = c['r']
    bake(o, name, 2048, 4, ao_dist=0.45, ao_floor=0.25, small=SMALL, margin=0.002, q=(84, 88, 82), define=dict(coat=0.5) if v not in ('wreck', 'police') else {})
    for i, d in vi.items(): o.data.vertices[i].co.x -= d
    md = lambda k: mesh_data(o, k); w = md(WHEEL)[0]; ps = []
    for s in c['wheels']:
        for sg in (1, -1):
            q = {**w, 'pos': w['pos'] * (sg, 1, sg) + np.array((sg * c['track'] / 2, c['r'] - (0.0), s)), 'nor': w['nor'] * (sg, 1, sg)}; ps.append(q)
    n0 = len(w['pos']); W = {'mat': name, 'pos': np.concatenate([p['pos'] for p in ps]), 'nor': np.concatenate([p['nor'] for p in ps]), 'uv': np.concatenate([p['uv'] for p in ps]), 'col': None, 'idx': np.concatenate([p['idx'] + i * n0 for i, p in enumerate(ps)])}
    H = md(HELM)[0]; H['pos'] = H['pos'] + np.array(c['helm'])
    if v == 'wreck': H['pos'][:, 1] -= 0.105
    tl = md(TAIL)[0]; tl['mat'] = name + '_tail'; material(name + '_tail', maps=name, clearcoat=0.5, coat_rough=0.08)
    def simple(objs, mat, sc=1.0):
        for q in objs: q.data.materials.clear(); q.data.materials.append(bpy.data.materials.get(mat) or bpy.data.materials.new(mat)); box_uv(q)
        return mesh_data(join(objs))
    gl = D['glass']; nodes = [('body', md(BODY)), ('wheels', [W]), ('helm', [H]), ('inside', md(INSIDE)), ('tail', [tl])]
    if v == 'wreck': nodes += [('glass', simple([gl[k] for k in ('front', 'fr', 'rl')], 'car_crazed')), ('lens', simple(D['lens'][:1], 'car_lens'))]           # two side panes and the back window are gone
    else: nodes += [(k, md(PART[k])) for k in OPENS if k in D['fit']] + [('glass_' + k, simple([q], 'car_glass')) for k, q in gl.items()] + [('lens_' + k, simple([q], 'car_lens')) for k, q in zip('lr', D['lens'])]
    if v == 'police':
        z = c['house']['h1'] + 0.177
        for x, k in ((0.31, 'red'), (-0.31, 'blue')): b = box((0.45, 0.225, 0.092), V(x, z, -0.36), None, b=0.018, seg=3); nodes.append((k, simple([b], 'car_bar_' + k)))
    if v != 'wreck':
        bay, bat, hub, pts = car_bay.place(v, c['bay'][0]); nodes += [('bay', [bay]), ('battery', [bat]), ('hub', [hub])]; f = os.path.join(MODELS, 'cars', 'index.json'); d = json.load(open(f)); on = {}
        for k in gl: q = 'door_' + k if 'door_' + k in D['fit'] else {('hatchback', 'rear'): 'boot', ('van', 'rear'): 'boot', ('van', 'rear2'): 'boot2'}.get((v, k)); on.update({'glass_' + k: {'on': q}} if q else {})
        d.setdefault('parts', {})[v] = {**D['hinges'], **on, **pts}; open(f + '.part', 'w').write(json.dumps(d, separators=(',', ':'))); os.replace(f + '.part', f)
    if v == 'sedan': write_glb(os.path.join(MODELS, 'cars', 'wheel.glb'), [('body', [w])])
    write_glb(os.path.join(MODELS, 'cars', v + '.glb'), nodes); report(name, nodes)
    print('  parts', {n: sum(len(p['idx']) // 3 for p in q) for n, q in nodes}, flush=True)


FARGROUND = [0.0]
if __name__ == '__main__':
    want = [a for a in sys.argv[1:] if not a.startswith('-')]
    if not PREVIEW: glass_maps()
    if want == ['glass']: want = []; CARS = {}
    for v in want or list(CARS):
        c, L, D = build(v)
        if not PREVIEW: ship(v, c, L, D)
        if PREVIEW:
            gm = bpy.data.materials.new('pg'); gm.use_nodes = True; b = gm.node_tree.nodes['Principled BSDF']; b.inputs['Base Color'].default_value = (0.02, 0.025, 0.025, 1); b.inputs['Alpha'].default_value = 0.35; b.inputs['Roughness'].default_value = 0.05
            for g in list(D['glass'].values()) + D['lens']: g.data.materials.clear(); g.data.materials.append(gm)
            for g in D['lens']: g.hide_render = True
            for n in ('paint', 'jamb', 'bayw'):
                if LOOKS[n].get('paint'): LOOKS[n]['paint'].outputs[0].default_value = 1.0; [x for x in L[n].node_tree.nodes if x.bl_idname == 'ShaderNodeRGB'][0].outputs[0].default_value = (0.06, 0.10, 0.17, 1)
            ws = []
            for i, s in enumerate(c['wheels']):
                for sg in (1, -1): w = copy(D['wheel']); apply(w, T(*V(sg * c['track'] / 2, c['r'], s)) @ R(0, 0, 0 if sg > 0 else 180)); ws.append(w)
            hw_ = D['helm']; apply(hw_, T(*V(*c['helm']))); fit = [p for l in D['fit'].values() for p in l]; rest = D['tails'] + D['inside'] + ws + [hw_]; gl = D['glass']
            kit.preview(fit + rest + list(gl.values()), os.path.join(SCRATCH, 'obj', f'pv_{v}'), views=('q2', 'side', 'front', 'rq'), res=(640, 360), spp=6) if '--shut' in sys.argv else None
            if not D['hinges']: continue
            def turn(k, objs):
                q = D['hinges'].get(k)
                if q: a = V(*q['at']); ax = V(*q['axis']); m = T(*a) @ Matrix.Rotation(math.radians(q['open']), 4, ax) @ T(*(-a)); [apply(p, m) for p in objs]
            for k, l in D['fit'].items(): turn(k, l)
            for k, g in gl.items(): turn('door_' + k, [g]); turn({('hatchback', 'rear'): 'boot', ('van', 'rear'): 'boot', ('van', 'rear2'): 'boot2'}.get((v, k)), [g])
            show = fit + rest + list(gl.values())
            if os.path.exists(car_bay.STORE):
                bay, bat, hub, pts = car_bay.place(v, c['bay'][0]); bm_ = bpy.data.materials.new('bayp'); bm_.use_nodes = True; nt = bm_.node_tree; im = nt.nodes.new('ShaderNodeTexImage'); im.image = bpy.data.images.load(os.path.join(TEX, 'car_bay_a.webp')); nt.links.new(im.outputs[0], nt.nodes['Principled BSDF'].inputs['Base Color'])
                for p in (bay, bat):
                    me = bpy.data.meshes.new('b'); me.from_pydata([(a, -s, h) for a, h, s in p['pos'].tolist()], [], p['idx'].reshape(-1, 3).tolist()); ul = me.uv_layers.new(name='src'); ix = p['idx'].tolist()
                    for li in me.loops: u = p['uv'][ix[li.index]]; ul.data[li.index].uv = (float(u[0]), 1 - float(u[1]))
                    b = link(bpy.data.objects.new('b', me)); me.materials.append(bm_); show.append(b)
            kit.preview(show, os.path.join(SCRATCH, 'obj', f'po_{v}'), views=((0.55, -1, 0.95, 0.40, 0.0, -1.55, 0.6), 'rq', (1, -0.25, 0.3, 0.6), (1, 0.1, 0.25, 0.30, 0.6, -0.1, 0.8), (0.3, 1, 0.6, 0.30, 0, 2.0, 0.7), (-0.4, -0.25, 1.0, 0.22, 0.0, -(c['bay'][0] + c['bay'][1]) / 2, 0.8), (0.9, -0.45, 0.55, 0.16, 0.45, -c['in']['hs'] if 'hs' in c['in'] else -0.5, 0.8)), res=(860, 480), spp=6)
