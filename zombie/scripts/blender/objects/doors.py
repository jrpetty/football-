"""Door leaves for the town, hung at x = 0 and reaching to x = width: a panelled front door, a plainer inside door and an
aluminium shop door. Written to parts/doors.glb beside this script, for town.py.   <blender python> doors.py"""
from kit import *
import kit


def knob(x, h, look, side):
    y = 0.026 * side
    return [lathe([(0, 0.0), (0.030, 0.0), (0.031, 0.003), (0.027, 0.007), (0.012, 0.010), (0.011, 0.028), (0.020, 0.034), (0.0275, 0.044), (0.0275, 0.052), (0.021, 0.062), (0, 0.065)], (x, y, h), look, (90 if side < 0 else -90, 0, 0), 20)]


def panelled(w, L, rows, t=0.044, H=2.155, stile=0.115, cols=2):
    """stiles and rails, with raised panels set back between them; rows: [(bottom, top)]"""
    P = [box((stile, t, H), (s * (w / 2 - stile / 2), 0, H / 2), L, b=0.004, grain=2) for s in (1, -1)]
    edges = [0.0] + [q for r in rows for q in r] + [H]
    for a, b in zip(edges[::2], edges[1::2]): P.append(box((w - 2 * stile + 0.002, t - 0.001, b - a), (0, 0, (a + b) / 2), L, b=0.004, grain=0))
    m = 0.095; iw = (w - 2 * stile - (cols - 1) * m) / cols
    for a, b in rows:
        for k in range(cols - 1): P.append(box((m, t - 0.001, b - a + 0.002), (-w / 2 + stile + iw * (k + 1) + m * (k + 0.5), 0, (a + b) / 2), L, b=0.004, grain=2))
        for k in range(cols):
            x = -w / 2 + stile + iw * (k + 0.5) + m * k; P.append(box((iw + 0.01, 0.012, b - a + 0.01), (x, 0, (a + b) / 2), L, b=0, grain=2))
            for s in (1, -1):
                q = box((iw - 0.05, 0.012, b - a - 0.05), (x, s * 0.011, (a + b) / 2), L, b=0.0, grain=2)
                for v in q.data.vertices:
                    if (v.co.y - s * 0.011) * s > 0: v.co.x = x + (v.co.x - x) * (1 - 0.05 / iw); v.co.z = (a + b) / 2 + (v.co.z - (a + b) / 2) * (1 - 0.05 / (b - a))
                P.append(q)
    return P


def main():
    clear()
    common = dict(dirt=dict(color='#2e261c', k=0.75, dist=0.03, haze=0.35), mottle=0.15)
    ext = look('ext', scan='rough_wood', size=0.9, color='#ffffff', paint=True, lum=0.33, rough=0.5, bump=0.35, peel=dict(scan='weathered_brown_planks', size=0.8, k=0.34, scale=8, edge=0.5, r=0.006, stretch=(1, 1, 0.35), tint='#a89c8c'), ground=dict(color='#3f3527', k=0.5, h=0.45), **common)
    inn = look('inn', scan='white_planks_clean', size=1.0, color='#ffffff', paint=True, lum=0.6, rough=0.5, bump=0.2, wear=dict(color='#8a7356', rough=0.8, r=0.004, k=0.45, spots=0.05), ground=dict(color='#4a3f30', k=0.35, h=0.4), **common)
    al = look('al', color='#5a5148', rough=0.42, metal=0.8, wear=dict(color='#a7a39c', rough=0.35, metal=1, r=0.003, k=0.4), dirt=dict(color='#2e261c', k=0.7, dist=0.03, haze=0.4)); brass = look('brass', color='#8f7444', rough=0.38, metal=1.0, dirt=dict(color='#241a0e', k=0.8, dist=0.012, haze=0.4), wear=dict(color='#c9ab6c', rough=0.25, metal=1, r=0.003, k=0.4)); dk = look('dk', color='#141210', rough=0.9)
    st_ = look('steel', color='#6e6a64', rough=0.45, metal=0.9, rust=dict(k=0.3, scale=20), dirt=dict(k=0.6, dist=0.01))
    out = []
    e = panelled(0.96, ext, [(0.24, 0.78), (0.93, 1.56), (1.69, 2.03)]); e += knob(0.40, 1.0, brass, -1) + knob(0.40, 1.0, brass, 1)
    for s in (1, -1): e += [lathe([(0, 0), (0.026, 0), (0.024, 0.006), (0.014, 0.010), (0, 0.011)], (0.40, s * 0.0235, 1.16), brass, (-90 * s, 0, 0), 18), box((0.86, 0.004, 0.17), (0, s * 0.0235, 0.10), brass, b=0.0015)]
    e.append(box((0.26, 0.006, 0.05), (0, -0.0235, 0.855), brass, b=0.003)); e.append(box((0.20, 0.004, 0.028), (0, -0.0262, 0.855), dk, b=0.001))
    for z in (0.22, 1.08, 1.92): e += [cyl(0.0065, 0.10, (-0.483, 0.022, z), brass, n=10, b=0.001)]
    i = panelled(0.96, inn, [(0.22, 0.88), (1.04, 2.02)], t=0.036, stile=0.12); i += knob(0.40, 1.0, brass, -1) + knob(0.40, 1.0, brass, 1)
    for z in (0.22, 1.92): i += [cyl(0.006, 0.09, (-0.483, 0.018, z), brass, n=10, b=0.001)]
    g = []; W = 1.80
    for x in (-W / 2 + 0.03, W / 2 - 0.03, -0.028, 0.028): g.append(box((0.055, 0.045, 2.155), (x, 0, 1.0775), al, b=0.002))
    for s in (1, -1):
        x = s * W / 4; ww = W / 2 - 0.085
        for z, h in ((0.12, 0.24), (2.09, 0.13), (1.02, 0.05)): g.append(box((ww + 0.01, 0.042, h), (x, 0, z), al, b=0.002))
        for q in (1, -1): g.append(tube([(s * 0.075, q * 0.022, 0.86), (s * 0.075, q * 0.062, 0.88), (s * 0.075, q * 0.062, 1.22), (s * 0.075, q * 0.022, 1.24)], 0.011, st_, 10))
    parts = []
    for k, (l, w) in enumerate(((e, 0.96), (i, 0.96), (g, W))): o = join(l); mark(o, k); [setattr(v.co, 'y', v.co.y + k * 3) for v in o.data.vertices]; parts.append(o)
    o = join(parts); smooth(o, 35); bake(o, 'doors', 2048, 5, ao_dist=0.08, margin=0.002, define={})
    nodes = []
    for k, (n, w) in enumerate((('ext', 0.96), ('int', 0.96), ('shop', W))): p = mesh_data(o, k)[0]; p['pos'] = p['pos'] + np.array((w / 2, 0, k * 3)); nodes.append((n, [p]))
    os.makedirs(os.path.join(HERE, 'parts'), exist_ok=True); write_glb(os.path.join(HERE, 'parts', 'doors.glb'), nodes); report('doors', nodes); write_credits()


main()
