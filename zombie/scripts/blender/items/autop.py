"""Car parts: what a breaker's yard or a parts counter still has."""
from contents import *
from cloths import weave, twine_round
import labels3 as LB, labels4 as L4
import packs, tools, made
from tools import met, pla, lay, put
from made import coil, hexbolt, hexnut, extr

REG.clear()
CLEAR['it_jug_green'] = dict(color=[0.42, 0.62, 0.34], rough=0.28, alpha='blend', opacity=0.42, two_sided=True, shader='items/glass.gdshader', params=dict(tint=[0.50, 0.66, 0.42], body=0.34, rim=0.82, rough=0.30))
CLEAR['it_coolant'] = dict(color=[0.16, 0.62, 0.05], rough=0.05, alpha='blend', opacity=0.80, shader='items/glass.gdshader', params=dict(tint=[0.14, 0.58, 0.05], body=0.72, rim=0.95, rough=0.05, glow=0.12))
CLEAR['it_glass_car'] = dict(color=[0.55, 0.68, 0.62], rough=0.04, alpha='blend', opacity=0.24, two_sided=True, shader='items/glass.gdshader', params=dict(tint=[0.36, 0.50, 0.44], body=0.16, rim=0.72, rough=0.04))


def prn(f, nu, nv, lk, aspect, k=1.4):
    """a printed sheet whose picture is laid out exactly, however coarse the mesh"""
    o = sheet(f, nu, nv, lk, (1, 1)); uv = o.data.uv_layers['src'].data
    for l, q in zip(o.data.loops, uv): i, j = divmod(l.vertex_index, nv + 1); q.uv = (i / nu, j / nv)
    o['aspect'] = aspect; return isl(o, k)


@item
def car_battery():
    p = Item('car_battery', 4); W, D, H = 0.240, 0.168, 0.162; pp = pla('btc', '#1b1c1e', 0.55, '#5a5a58', 0.6, '#6a5c48'); ld = pla('btl', '#26272a', 0.5, '#5f5f5c', 0.6, '#6a5c48'); pb = met('btp', '#8f9094', 0.42, 0.85, 0, 0.6, '#c4c4c6', 0.4, 0.0012, dc='#c8d0c4', haze=0.5); lw = printed('btlab', L4.carbatt(), rough=0.34, dirt=D_(0.5, 0.006, 0.4), wear=dict(color='#8a8a84', rough=0.6, r=0.0012, k=0.3))
    o = [bx((W, D, 0.018), (0, 0, 0.009), pp, b=0.004), bx((W - 0.008, D - 0.008, H - 0.044), (0, 0, 0.018 + (H - 0.044) / 2), pp, b=0.003), bx((W, D, 0.026), (0, 0, H - 0.015), ld, b=0.004), bx((W - 0.030, D * 0.52, 0.012), (0, 0.022, H + 0.003), ld, b=0.004)]
    o += [bx((0.0050, 0.004, H - 0.052), (x, s * (D / 2 - 0.0030), 0.078), pp, b=0.001) for s in (1,) for x in np.linspace(-0.105, 0.105, 13)] + [bx((0.004, 0.0050, H - 0.052), (s * (W / 2 - 0.0030), y, 0.078), pp, b=0.001) for s in (1, -1) for y in np.linspace(-0.066, 0.066, 9)]
    o += [bx((0.078, 0.034, 0.010), (x, 0.022, H + 0.012), ld, b=0.003) for x in (-0.050, 0.050)]
    for x, c in ((-0.092, '#a81f16'), (0.092, '#17181a')): o.append(lathe([(0.0165, H - 0.002), (0.0165, H + 0.002), (0.0150, H + 0.003), (0.0105, H + 0.003)], (x, -0.052, 0), look_of('btr' + c[1:], color=c, rough=0.5, dirt=D_(0.5, 0.004, 0.4, '#c8d0c4')), n=22))
    o.append(lathe([(0.0105, H + 0.002), (0.0100, H + 0.004), (0.0088, H + 0.0205), (0.0080, H + 0.0215), (0, H + 0.0215)], (0.092, -0.052, 0), pb, n=18)); fz = mk('btf', lambda g: dict(col=ramp3(g, nz(g, 260, 4), ((0.35, '#6a9a8c'), (0.5, '#b4ccc0'), (0.65, '#e4e8e0'))), rough=0.98, h=nz(g, 420, 4)), bump=0.0016); fu = lathe([(0.0096, H + 0.010), (0.0135, H + 0.0065), (0.0160, H + 0.0035), (0.0150, H + 0.0025)][::-1], (0.092, -0.052, 0), fz, n=20); puffed(fu, 0.0016, 180, 3); o.append(fu)
    cp = pla('btred', '#b02318', 0.42, '#d88a7a', 0.5); o += [lathe([(0.0140, H + 0.002), (0.0140, H + 0.018), (0.0125, H + 0.0235), (0.0080, H + 0.0260), (0, H + 0.0265)], (-0.092, -0.052, 0), cp, n=24)] + [apply(bx((0.0014, 0.0016, 0.013), (0, 0, 0), cp, b=0), T(-0.092, -0.052, H + 0.0105) @ R(0, 0, i * 30) @ T(0.0142, 0, 0)) for i in range(12)]
    o.append(prn(lambda u, v: ((u - .5) * 0.196, -(D / 2 - 0.0040) - 0.0010, 0.022 + v * 0.102), 2, 2, lw, 0.196 / 0.102, 1.5))
    st = weave('btstrap', '#2a2b2e', stain='#8a7a5c', size=0.12); S_ = curve([(-0.117, 0, H - 0.024), (-0.123, 0, H + 0.004), (-0.112, 0.003, H + 0.050), (-0.055, 0.008, H + 0.074), (0.006, 0.010, H + 0.066), (0.064, 0.008, H + 0.075), (0.112, 0.003, H + 0.046), (0.123, 0, H + 0.004), (0.117, 0, H - 0.024)], 4); o.append(tube(S_, 1.0, st, up=(0, 1, 0), profile=[(0.0110, 0.0011), (0.0110, -0.0011), (-0.0110, -0.0011), (-0.0110, 0.0011)])); o += [bx((0.0050, 0.030, 0.010), (s * 0.1195, 0, H - 0.026), ld, b=0.0015) for s in (1, -1)]; p.add(o); p.ship(512, hold='two', ao=0.03, icon=dict(az=-26, el=24))


def plug(gap=True):
    po = look_of('porc', color='#e6e2d6', rough=0.16, dirt=D_(0.5, 0.002, 0.25)); st = met('plst', '#b0b2b2', 0.3, 1, 0.02); th = met('plth', '#8a8c8c', 0.4, 1, 0.05); o = [lathe([(0, 0.0800), (0.0026, 0.0800), (0.0032, 0.0790), (0.0032, 0.0765), (0.0024, 0.0750), (0.0024, 0.0735), (0.0033, 0.0720), (0.0033, 0.0690)][::-1], look=st, n=14)]
    pr = [(0.0050, 0.0440), (0.0054, 0.0450)]; 
    for i in range(5): z = 0.0465 + i * 0.0035; pr += [(0.0054, z), (0.0046, z + 0.0008), (0.0046, z + 0.0016), (0.0054, z + 0.0024)]
    pr += [(0.0050, 0.0650), (0.0042, 0.0685), (0.0036, 0.0690)]; o.append(lathe(pr, look=po, n=18)); sh = lathe([(0.0098, 0.0310), (0.0104, 0.0316), (0.0104, 0.0398), (0.0098, 0.0404), (0.0068, 0.0415), (0.0056, 0.0445)], look=st, n=24)
    for v in sh.data.vertices:
        q = v.co.xy.length
        if q > 0.0095: a = math.atan2(v.co.y, v.co.x); k = math.cos(math.pi / 6) / math.cos((a % (math.pi / 3)) - math.pi / 6); v.co.x *= k; v.co.y *= k
    o += [smooth(sh, 25), lathe([(0.0066, 0.0275), (0.0092, 0.0278), (0.0096, 0.0290), (0.0092, 0.0308), (0.0066, 0.0310)], look=met('plga', '#a08a5a', 0.4, 1, 0), n=20)]; tr = [(0.0056, 0.0085)]
    for i in range(11): z = 0.0092 + i * 0.0016; tr += [(0.0068, z), (0.0060, z + 0.0008)]
    o.append(lathe([(0.0036, 0.0085)] + tr + [(0.0066, 0.0275)], look=th, n=18)); o.append(lathe([(0, 0.0058), (0.0012, 0.0058), (0.0012, 0.0075), (0.0026, 0.0082), (0.0030, 0.0092)], look=po, n=10)); o.append(tube([(0.0052, 0, 0.0092), (0.0052, 0, 0.0055), (0.0046, 0, 0.0046), (0.0, 0, 0.0045)], 0.0011, th, 5)); return o


def above(objs, z):
    """what stands in a box: only what shows"""
    out = []
    for o in objs:
        bm = bmesh.new(); bm.from_mesh(o.data); bmesh.ops.delete(bm, geom=[v for v in bm.verts if v.co.z < z], context='VERTS'); bm.to_mesh(o.data); n = len(bm.faces); bm.free()
        if n: out.append(o)
        else: bpy.data.objects.remove(o)
    return out


@item
def spark_plugs():
    p = Item('spark_plugs', 7); W, D, H = 0.050, 0.050, 0.094; f = L4.plugbox(); lk = printed('pbx', f, under=('#a88c62', 0.95, 0), rough=0.40, crinkle=0.2, dirt=D_(0.4, 0.003, 0.35), wear=dict(color='#c0ac84', rough=0.95, r=0.0009, k=0.4)); inn = look('pbi', color='#a89470', rough=0.95, dirt=D_(0.6, 0.006, 0.3)); iw, ih = 1000, 700; U = lambda x0, y0, x1, y1: (x0 / iw, 1 - y1 / ih, x1 / iw, 1 - y0 / ih); F_, S_, Tp = U(2, 2, 328, 458), U(342, 2, 668, 458), U(2, 472, 328, 698)
    M = T(-0.012, 0.022, 0) @ R(0, 0, 14); o = []
    def wall(a, b, r_):
        a, b = Vector(a), Vector(b); n = Vector((b.y - a.y, -(b.x - a.x), 0)).normalized(); q = prn(lambda u, v: a.lerp(b, u) + Vector((0, 0, v * H)) + n * 0.0005 * math.sin(u * 3), 2, 2, lk, iw / ih, 1.5); uv = q.data.uv_layers['src'].data
        for t in uv: t.uv = (r_[0] + t.uv.x * (r_[2] - r_[0]), r_[1] + t.uv.y * (r_[3] - r_[1]))
        i_ = sheet(lambda u, v: b.lerp(a, u) + Vector((0, 0, v * H)) - n * 0.0006, 1, 1, inn, (0.05, H)); i_['boost'] = 0.5; return [q, i_]
    x, y = W / 2, D / 2; o += wall((-x, -y, 0), (x, -y, 0), F_) + wall((x, -y, 0), (x, y, 0), S_) + wall((x, y, 0), (-x, y, 0), F_) + wall((-x, y, 0), (-x, -y, 0), S_)
    fl = prn(lambda u, v: ((u - .5) * W * 0.97, y + v * 0.020, H + 0.040 * v ** 0.85), 2, 5, lk, iw / ih, 1.2); uv = fl.data.uv_layers['src'].data
    for t in uv: t.uv = (Tp[2] - t.uv.x * (Tp[2] - Tp[0]), Tp[1] + t.uv.y * (Tp[3] - Tp[1]))
    o += [fl, sheet(lambda u, v: ((.5 - u) * W * 0.97, y + v * 0.020 - 0.0006, H + 0.040 * v ** 0.85 + 0.0003), 1, 5, inn, (0.05, 0.05)), bx((W, D, 0.001), (0, 0, 0.0006), inn, b=0)]
    for i, (dx, dy) in enumerate(((-0.011, -0.011), (0.011, 0.011), (-0.011, 0.011))): q = above(plug(), 0.050); [apply(t, T(dx, dy, 0.013 - 0.004 * i)) for t in q]; o += q + [lathe([(0.0090, 0.055), (0.0090, 0.0755)], (dx, dy, 0), inn, n=12)]
    [apply(q, M) for q in o]; q = plug(); lay(q, 0.018, -0.030, None, 196, 20); p.add(o, q); p.ship(512, hold='box', ao=0.015, define=dict(two_sided=True), icon=dict(az=-20, el=30), budget=5200)


@item
def fan_belt():
    p = Item('fan_belt', 5); rb = mk('fbr', lambda g: dict(col=ramp3(g, nz(g, 40, 5), ((0.35, '#131314'), (0.65, '#2a2a2a'))), rough=0.72, h=nz(g, 500, 3)), bump=0.0003, dirt=dict(color='#5a4c3a', k=0.4, dist=0.003, haze=0.35)); a, r = 0.150, 0.043; n = 14; P = []
    for i in range(n): t = i / (n - 1) * math.pi; P.append((a + r * math.sin(t), -r * math.cos(t)))
    P += [(a - 2 * a * i / 14, r - 0.010 * math.sin(math.pi * i / 14)) for i in range(1, 14)]
    for i in range(n): t = i / (n - 1) * math.pi; P.append((-a - r * math.sin(t) * 1.06, r * math.cos(t)))
    P += [(-a + 2 * a * i / 14, -r + 0.012 * math.sin(math.pi * i / 14)) for i in range(1, 14)]; w, t = 0.0215, 0.0050; prof = [(w / 2, 0.0022), (w / 2, 0)] + [(w / 2 - w * (i + 0.5) / 12, (-0.0028 if i % 2 else -0.0002) if 0 < i < 11 else -0.0004) for i in range(12)][0:12] + [(-w / 2, 0), (-w / 2, 0.0022)]
    b = tube([(x, y, w / 2 + 0.0007 * math.sin(x * 30)) for x, y in P], 1.0, rb, closed=True, up=(0, 0, 1), profile=prof); smooth(b, 30); lo, hi = bounds(b); apply(b, T(0, 0, -lo.z)); wt = look_of('fbt', color='#c8c4b8', rough=0.6); mk_ = sheet(lambda u, v: (0.075 + u * 0.060, -r - 0.0022 + 0.0105 * math.sin(math.pi * (0.75 + u * 0.18)) - 0.0010, 0.006 + v * 0.010), 6, 1, wt, (0.06, 0.01)); f = L4.beltcard(); lk = printed('fbc', f, under=('#b8a47c', 0.95, 0), rough=0.42, crinkle=0.35, dirt=D_(0.45, 0.004, 0.4), wear=dict(color='#d8c8a4', rough=0.95, r=0.0012, k=0.4)); inn = look('fbi', color='#b0a07c', rough=0.95, dirt=D_(0.6, 0.006, 0.35)); cw, cd, ch = 0.148, 0.094, 0.0265
    tp = prn(lambda u, v: ((u - .5) * cw, (v - .5) * cd, ch + 0.0018 * math.sin(u * 3.1) * math.sin(v * 3.1)), 6, 4, lk, 1000 / 640, 1.5); sl = [sheet(lambda u, v, s=s: ((u - .5) * cw * s, -s * cd / 2, v * ch), 1, 1, look_of('fbs', color='#b8371c', rough=0.45, dirt=D_(0.45, 0.004, 0.4), wear=dict(color='#d8c8a4', rough=0.95, r=0.0012, k=0.4)), (cw, ch)) for s in (1, -1)]; inside = [sheet(lambda u, v, s=s: ((.5 - u) * cw * s, -s * (cd / 2 - 0.0008), v * ch), 1, 1, inn, (cw, ch)) for s in (1, -1)] + [sheet(lambda u, v: ((.5 - u) * cw, (v - .5) * cd, ch - 0.0008), 1, 1, inn, (cw, cd)), bx((cw, cd, 0.0008), (0, 0, 0.0004), inn, b=0)]; [boost(q, 0.5) for q in inside]; p.add(b, tp, sl, inside); p.ship(512, hold='flat', ao=0.015, define=dict(two_sided=True), icon=dict(az=-24, el=36))


@item
def radiator():
    p = Item('radiator', 3); W, H, D = 0.620, 0.420, 0.050; cw, ch = 0.500, 0.372; z0 = 0.024
    def core(g):
        s = sep(g, g.coord()); per = 0.0105; z = g.m('FRACT', g.m('DIVIDE', s[2], per)); tb_ = g.ramp(g.m('ABSOLUTE', g.m('SUBTRACT', z, 0.5)), 0.30, 0.34); zz = g.m('ABSOLUTE', g.m('SUBTRACT', z, 0.5)); fin = g.m('ABSOLUTE', g.m('SUBTRACT', g.m('FRACT', g.m('ADD', g.m('DIVIDE', s[0], 0.0052), g.m('MULTIPLY', z, 0.5))), 0.5)); f = g.ramp(fin, 0.18, 0.05); bent = g.ramp(nz(g, 26, 5, 0.65), 0.60, 0.68); f = g.lerp(bent, f, g.m('MULTIPLY', nz(g, 300, 3), 0.9)); a = g.m('MAXIMUM', tb_, g.m('MULTIPLY', f, 0.80)); c = g.mix(a, lin('#17181a'), g.mix(g.ramp(nz(g, 8, 5), 0.42, 0.62), lin('#b8babb'), lin('#8c8a84'))); return dict(col=c, rough=0.45, metal=g.m('MULTIPLY', a, 0.85), h=a)
    cr = mk('rcore', core, bump=0.0016, dirt=dict(color='#5a4a36', k=0.3, dist=0.02, haze=0.30)); al = met('rchan', '#a4a7a8', 0.42, 0.95, 0.04, 0.6, '#cfd0d0', 0.4, 0.002, scale=8, dist=0.01); pl_ = pla('rtank', '#1c1d1f', 0.5, '#6a6864', 0.6, '#6a5a44'); o = [bx((cw + 0.01, 0.027, ch), (0, 0, z0 + ch / 2), cr, b=0), bx((cw + 0.02, 0.033, 0.014), (0, 0, z0 - 0.005), al, b=0.001), bx((cw + 0.02, 0.033, 0.014), (0, 0, z0 + ch + 0.005), al, b=0.001)]
    for s in (1, -1):
        x = s * (cw / 2 + 0.031); o += [bx((0.050, D - 0.004, H - 0.016), (x, 0, H / 2), pl_, b=0.010, seg=3), bx((0.010, D + 0.002, H - 0.004), (s * (cw / 2 + 0.006), 0, H / 2), al, b=0.0015)] + [bx((0.012, D + 0.0045, 0.008), (s * (cw / 2 + 0.006), 0, 0.016 + i * 0.0290), al, b=0.001) for i in range(14)] + [bx((0.0525, 0.030, 0.0035), (x, 0, 0.050 + i * 0.080), pl_, b=0.001) for i in range(5)] + [cy(0.0075, 0.018, (x, 0, zz), pl_, n=12, b=0.001) for zz in (0.004, H - 0.002)]
    hs = lambda x, z, l: [apply(lathe([(0.0150, 0), (0.0150, l - 0.010), (0.0168, l - 0.007), (0.0160, l), (0.0125, l), (0.0125, 0.004), (0, 0.004)], look=pl_, n=20), T(x, -D / 2 + 0.004, z) @ R(90, 0, 0))]; o += hs(-cw / 2 - 0.031, H - 0.070, 0.044) + hs(cw / 2 + 0.031, 0.070, 0.044); rh = pla('rhose', '#141414', 0.7, '#3a3a38', 0.5); hz = tube(curve([(-cw / 2 - 0.031, -D / 2 - 0.016, H - 0.070), (-cw / 2 - 0.031, -D / 2 - 0.040, H - 0.070), (-cw / 2 - 0.026, -D / 2 - 0.058, H - 0.086), (-cw / 2 - 0.020, -D / 2 - 0.060, H - 0.112)], 5), 0.0185, rh, 14); o += [hz, apply(lathe([(0.0192, 0), (0.0200, 0.001), (0.0200, 0.010), (0.0192, 0.011)], look=met('rclamp', '#b4b6b6', 0.3, 1, 0.05), n=20), T(-cw / 2 - 0.031, -D / 2 - 0.020, H - 0.070) @ R(90, 0, 0))]
    o += [lathe([(0.0170, 0), (0.0170, 0.014), (0.0195, 0.016)], (cw / 2 + 0.031, 0, H - 0.010), pl_, n=20), lathe([(0.0200, 0), (0.0225, 0.001), (0.0225, 0.009), (0.0205, 0.012), (0, 0.0125)], (cw / 2 + 0.031, 0, H + 0.004), met('rcap', '#a8a6a0', 0.32, 1, 0.12), n=22), bx((0.054, 0.012, 0.006), (cw / 2 + 0.031, 0, H + 0.010), bpy.data.materials['rcap'], (0, 0, 30), b=0.001)]; p.add(o); p.ship(512, hold='two', ao=0.02, icon=dict(az=-26, el=14))


@item
def car_tire():
    p = Item('car_tire', 3); C_ = math.tau * 0.320; u26, u30 = C_ / 78, C_ / 65; R0, W, RR = 0.320, 0.200, 0.200; hw = W / 2; pic = os.path.join(ART, 'tyrewall.png'); L4.tyrewall()
    side = curve([(RR + 0.006, 0.070), (RR + 0.014, 0.083), (RR + 0.030, 0.093), (RR + 0.055, 0.0985), (RR + 0.075, 0.0965), (RR + 0.095, 0.0885), (RR + 0.108, 0.080), (RR + 0.1155, 0.071)], 3); top = [(R0 - 0.0045 + 0.0045 * (1 - (z / 0.071) ** 2), z) for z in (0.066, 0.060)]
    def tread(a, z, r):
        """how deep the pattern goes at this place"""
        d = 0; az = abs(z)
        for g_ in (0.015, 0.041): d = max(d, 1 - max(0, abs(az - g_) - 0.0036) / 0.0010)
        u = a * R0
        if az < 0.0115: k = (u + z * 0.9) % u30; d = max(d, 0.75 * (1 - max(0, abs(k - 0.015) - 0.0011) / 0.0006))
        elif az < 0.0375: k = (u + (az - 0.015) * 1.3 * (1 if z > 0 else -1)) % u26; d = max(d, 0.9 * (1 - max(0, abs(k - 0.013) - 0.0016) / 0.0007))
        else: k = (u - (az - 0.041) * 0.45) % u26; d = max(d, 0.9 * (1 - max(0, abs(k - 0.012) - 0.0021) / 0.0008)); k2 = (u - (az - 0.041) * 0.45 + 0.012) % u26; d = max(d, 0.45 * (1 - max(0, abs(k2 - 0.012) - 0.0006) / 0.0005) if az > 0.047 else 0)
        return max(0.0, min(1.0, d)) * 0.0062
    def fn(g):
        s = sep(g, g.coord()); rr = g.m('SQRT', g.m('ADD', g.m('MULTIPLY', s[0], s[0]), g.m('MULTIPLY', s[1], s[1]))); an = g.m('DIVIDE', g.m('ARCTAN2', s[1], s[0]), -math.tau); im = g.img(pic, comb(g, an, g.m('DIVIDE', g.m('SUBTRACT', rr, RR + 0.036), 0.052)), True); im.node.extension = 'CLIP' if False else 'REPEAT'; m = g.m('MULTIPLY', grey(g, im), g.m('MULTIPLY', g.ramp(rr, RR + 0.0355, RR + 0.0365), g.ramp(rr, RR + 0.0885, RR + 0.0875))); m = g.m('MULTIPLY', m, g.ramp(s[2], 0.080, 0.084)); n = nz(g, 14, 6, 0.62); con = g.m('ADD', 0.5, g.m('MULTIPLY', g.m('SINE', g.m('MULTIPLY', rr, 2600)), 0.5)); c = ramp3(g, n, ((0.34, '#19191a'), (0.5, '#262625'), (0.66, '#3a3834'))); c = g.mix(g.m('MULTIPLY', m, 0.35), c, lin('#4a4945')); tw = g.ramp(rr, R0 - 0.0075, R0 - 0.0040); c = g.mix(g.m('MULTIPLY', tw, 0.55), c, ramp3(g, nz(g, 30, 5), ((0.35, '#3a3835'), (0.65, '#5a5650')))); return dict(col=c, rough=g.m('SUBTRACT', 0.90, g.m('MULTIPLY', m, 0.12)), h=g.m('ADD', g.m('MULTIPLY', m, 1.0), g.m('MULTIPLY', con, 0.05)))
    ty = mk('tyrer', fn, bump=0.0011, dirt=dict(color='#6a5c46', k=0.75, dist=0.010, haze=0.30))
    pr_side = side; full = pr_side + [(R0 - 0.0015, 0.0)] ; N = 1100; M_ = 64; pf = lambda k: k
    prof = [(r, -z) for r, z in side] ; fine = [(r, -z) for r, z in side]; zs = np.linspace(-0.070, 0.070, 131); fine += [(R0 - 0.0045 * (z / 0.071) ** 4 * 1.0 - 0.0008 * (z / 0.05) ** 2, z) for z in zs]; fine += [(r, z) for r, z in side[::-1]]
    bm = bmesh.new(); rows = []; nn = 720
    for r, z in fine: ph_ = abs(z) <= 0.0701; rows.append([bm.verts.new(((r - (tread(math.tau * k / nn, z, r) if ph_ else 0)) * math.cos(math.tau * k / nn), (r - (tread(math.tau * k / nn, z, r) if ph_ else 0)) * math.sin(math.tau * k / nn), z)) for k in range(nn)])
    for a_, b_ in zip(rows, rows[1:]):
        for k in range(nn): f = bm.faces.new((a_[k], a_[(k + 1) % nn], b_[(k + 1) % nn], b_[k])); f.smooth = True
    hi = new_obj('tyre', bm, ty); box_uv(hi); low = [(r, -z) for r, z in side[::2]] + [(R0 - 0.0040, -0.066), (R0 - 0.0006, -0.040), (R0, 0.0), (R0 - 0.0006, 0.040), (R0 - 0.0040, 0.066)] + [(r, z) for r, z in side[::2][::-1]]; lo = lathe(low, look=ty, n=52, angle=60); bpy.data.objects.remove(lo); nb = len(side[::2]); tr = sector(low[nb - 1:len(low) - nb + 1], 52, 13, ty, 2.4); inn_ = sector(low[:nb], 52, 13, ty, 0.8); wall = lathe(low[len(low) - nb:], look=ty, n=52, angle=60)
    for l, t in zip(wall.data.loops, wall.data.uv_layers['src'].data): c = wall.data.vertices[l.vertex_index].co; t.uv = (c.x, c.y)
    isl(wall, 1.15)
    for q in (tr, inn_, wall): p.sculpt(hi, 0, low=q)
    st = met('rim', '#9a9d9f', 0.42, 0.85, 0.10, 0.6, '#c8caca', 0.4, 0.002, scale=9, dist=0.012, dc='#3a2c1e', haze=0.35); dk = look_of('rimd', color='#1a1612', rough=0.95); rim = sector([(0.176, -0.076), (0.186, -0.080), (RR + 0.004, -0.0815), (RR + 0.010, -0.0790), (RR + 0.0125, -0.0740)], 52, 4, st, 0.6); well = sector([(RR + 0.0125, 0.0740), (RR + 0.012, 0.0800), (RR + 0.007, 0.0830), (RR + 0.0005, 0.0805), (RR - 0.003, 0.0740), (RR - 0.006, 0.0560), (RR - 0.022, 0.0500), (RR - 0.024, 0.020), (RR - 0.020, -0.060), (0.186, -0.080)], 52, 4, st, 0.8)
    dsc = lathe([(0.176, 0.012), (0.170, 0.020), (0.152, 0.0265), (0.138, 0.0420), (0.122, 0.0470), (0.106, 0.0430), (0.094, 0.0310), (0.082, 0.0270), (0.044, 0.0270), (0.038, 0.0300), (0.0325, 0.0300), (0.0325, 0.0240), (0.040, 0.0210), (0.082, 0.0210), (0.096, 0.0250), (0.108, 0.0370), (0.122, 0.0410), (0.136, 0.0360), (0.150, 0.0205), (0.168, 0.0130), (0.176, 0.012)][::-1], look=st, n=40)
    for k in range(10): a = math.tau * k / 10; t = cyl(0.0140, 0.08, (0.1235 * math.cos(a), 0.1235 * math.sin(a), 0.040), st, n=8, b=0); cut(dsc, t)
    for k in range(5): a = math.tau * (k + .5) / 5; t = cyl(0.0072, 0.06, (0.0570 * math.cos(a), 0.0570 * math.sin(a), 0.024), st, n=10, b=0); cut(dsc, t)
    smooth(dsc, 35); box_uv(dsc); wt = [bx((0.030, 0.0050, 0.016), ((RR - 0.002) * math.cos(2.2), (RR - 0.002) * math.sin(2.2), 0.079), met('wgt', '#7a7a7c', 0.5, 0.8, 0), (0, 0, math.degrees(2.2) + 90), b=0.0015)]; val = tube([(0.180, 0, 0.052), (0.170, 0, 0.066), (0.166, 0, 0.083)], [0.0058, 0.0046, 0.0036], pla('valv', '#141414', 0.6), 8); [apply(val, R(0, 0, 40))]; p.add(rim, well, dsc, wt, val); p.ship(1024, hold='two', ao=0.04, cage=0.008, icon=dict(az=-20, el=38), budget=5600)


@item
def brake_pads():
    p = Item('brake_pads', 5); f = L4.padbox(); lk = printed('bpb', f, under=('#a88c62', 0.95, 0), rough=0.42, crinkle=0.3, dirt=D_(0.45, 0.005, 0.4), wear=dict(color='#c0ac84', rough=0.95, r=0.0012, k=0.45)); iw, ih = 1024, 800; U = lambda x0, y0, x1, y1: (x0 / iw, 1 - y1 / ih, x1 / iw, 1 - y0 / ih); b = carton(0.150, 0.070, 0.078, lk, dict(front=U(2, 2, 688, 358), back=U(2, 2, 688, 358), right=U(702, 2, 1018, 358), left=U(702, 2, 1018, 358), top=U(2, 372, 688, 688), bottom=U(300, 400, 380, 440)), b=0.0008, sub=3, wob=0.0014); b['aspect'] = iw / ih; isl(b, 1.6); put(b, -0.004, 0.045, 0, 6); pl_ = met('bpp', '#2a2c2e', 0.5, 0.6, 0.12, 0.6, '#8a8c8c', 0.45, 0.0014); fr = mk('bpf', lambda g: dict(col=g.mix(g.ramp(voro(g, 900), 0.22, 0.12), ramp3(g, nz(g, 60, 5), ((0.35, '#2a2a2b'), (0.65, '#4a4846'))), lin('#a8865a')), rough=0.92, h=nz(g, 500, 4)), bump=0.0010, dirt=D_(0.4, 0.004, 0.4), wear=dict(color='#6a6866', rough=0.8, r=0.0014, k=0.3)); sh = met('bps', '#b4b6b4', 0.3, 1, 0.04)
    def pad():
        ol = [(-0.052, -0.004), (-0.046, -0.022), (-0.030, -0.027), (0.030, -0.027), (0.046, -0.022), (0.052, -0.004), (0.064, -0.002), (0.064, 0.010), (0.052, 0.012), (0.046, 0.022), (0.022, 0.0265), (0.010, 0.0315), (-0.010, 0.0315), (-0.022, 0.0265), (-0.046, 0.022), (-0.052, 0.012), (-0.064, 0.010), (-0.064, -0.002)]; bk = plate(ol, 0.0052, pl_, b=0.0006, seg=1, rot=(90, 0, 0)); lo, hi = bounds(bk); apply(bk, T(0, 0, -lo.z)); fo = lambda x0, x1, c0, c1: loft([(0.0050, 0, x1 - x0, 0.0440, (x0 + x1) / 2, 14), (0.0115, 0, x1 - x0, 0.0440, (x0 + x1) / 2, 14), (0.0165, 0, x1 - x0 - c0 - c1, 0.0438, (x0 + x1) / 2 + (c0 - c1) / 2, 14)], fr, 16, 14, True, 'z', 30); q = [bk]
        for x0, x1, c0, c1 in ((-0.046, -0.0014, 0.007, 0.0), (0.0014, 0.046, 0.0, 0.007)): b_ = bx((x1 - x0, 0.0440, 0.0115), ((x0 + x1) / 2, 0, 0.0052 + 0.00575), fr, b=0.0006); deform(b_, lambda v, c0=c0, c1=c1, x0=x0, x1=x1: Vector((v.x + ((c0 if v.x < (x0 + x1) / 2 else -c1) if v.z > 0.010 else 0), v.y, v.z))); q.append(b_)
        q += [plate([(x * 0.86, z * 0.86) for x, z in ol[1:5] + ol[9:15]], 0.0006, sh, b=0, rot=(90, 0, 0), at=(0, 0, -0.0003))]; return q
    A = [put(pad(), -0.030, -0.030, 0.0010, 8), put(pad(), -0.024, -0.034, 0.0182, -5)]; c = pad(); [apply(q, T(0.066, -0.052, 0.0171) @ R(0, 0, 32) @ R(180, 0, 0)) for q in c]; d = pad(); [apply(q, T(0.092, 0.012, 0.0265) @ R(0, 0, -16) @ R(68, 0, 0)) for q in d]; p.add(b, A, c, d); z = bounds(*flat([A, c, d]))[0].z; p.ship(512, hold='box', ao=0.02, icon=dict(az=-22, el=34), budget=5000)


@item
def headlight():
    p = Item('headlight', 4); r = 0.089; ch = met('hlr', '#b8babc', 0.16, 1, 0.04, 0.5, '#e0e2e2', 0.3, 0.001); bk = met('hlb', '#6a6c70', 0.42, 0.9, 0.14, 0.6, '#a8aaac', 0.4, 0.002)
    def lens(g):
        s = sep(g, g.coord()); fx = g.m('ABSOLUTE', g.m('SINE', g.m('MULTIPLY', s[0], math.pi / 0.0098))); row = g.m('FRACT', g.m('DIVIDE', g.m('ADD', s[1], 0.1), 0.030)); rr = g.m('SQRT', g.m('ADD', g.m('MULTIPLY', s[0], s[0]), g.m('MULTIPLY', s[1], s[1]))); ce = g.ramp(rr, 0.020, 0.017); n = nz(g, 1.0, 3, 0.5, stretch=(90, 14, 1)); v = g.m('ADD', g.m('MULTIPLY', fx, 0.45), g.m('MULTIPLY', n, 0.75)); c = ramp3(g, v, ((0.30, '#7c868c'), (0.55, '#b6bfc2'), (0.90, '#eef2f0'))); c = g.mix(ce, c, lin('#c8ced0')); c = g.mix(g.ramp(rr, 0.068, 0.080), c, lin('#8a9296')); return dict(col=c, rough=0.10, metal=0.55, h=g.m('ADD', g.m('MULTIPLY', fx, 0.8), g.m('MULTIPLY', g.ramp(row, 0.02, 0.06), 0.4)))
    ln = mk('hll', lens, bump=0.0016, dirt=dict(color='#6a5c46', k=0.4, dist=0.006, haze=0.12)); o = [lathe([(0, 0.0125), (0.030, 0.0115), (0.055, 0.0085), (0.075, 0.0035), (0.0845, -0.0015)][::-1], look=ln, n=44), lathe([(0.0845, -0.0015), (0.0870, 0.0010), (0.0890, 0.0), (0.0895, -0.0040), (0.0870, -0.0100), (0.0830, -0.0110)][::-1], look=ch, n=44), lathe([(0.0830, -0.0110), (0.0800, -0.0180), (0.0680, -0.0360), (0.0500, -0.0520), (0.0320, -0.0620), (0.0200, -0.0660), (0.0195, -0.0720), (0.0, -0.0725)][::-1], look=bk, n=40)]; o += [apply(bx((0.012, 0.007, 0.0040), (0, 0, 0), bk, b=0.0012), R(0, 0, a) @ T(0, 0.084, -0.0130)) for a in (0, 120, 240)]; sk = pla('hls', '#1a1a1c', 0.5); o += [bx((0.030, 0.021, 0.022), (0, 0, -0.0820), sk, b=0.002)] + [tube(curve([(x, 0, -0.092), (x * 1.3, 0.004, -0.108), (x * 1.8 + 0.010, 0.022, -0.118), (x + 0.030, 0.056, -0.112 + abs(x)), (x + 0.040, 0.086 + x, -0.104)], 5), 0.0016, look_of('hlw' + c[1:], color=c, rough=0.45, dirt=D_(0.4, 0.002, 0.3)), 6) for x, c in ((-0.008, '#17181a'), (0, '#d8d4c8'), (0.008, '#a3201a'))]
    tl = -math.degrees(math.atan2(0.0895 - 0.021, 0.090)); M = R(0, 0, 0) @ R(52, 0, 0); [apply(q, M) for q in o]; lo = min(bounds(q)[0].z for q in o[:3]); [apply(q, T(0, 0, -lo)) for q in o]; 
    for q in o[-3:]: deform(q, lambda v: Vector((v.x, v.y, max(v.z, 0.0016))))
    q = bounds(o[6])[0].z
    if q < 0: [apply(t, T(0, 0, -q)) for t in o]
    p.add(o); gl = lathe([(0, 0.0132), (0.030, 0.0122), (0.055, 0.0092), (0.075, 0.0042), (0.0848, -0.0006)][::-1], look=cm('it_glass'), n=40); apply(gl, M); apply(gl, T(0, 0, -lo - (q if q < 0 else 0))); p.clear('body', gl); p.ship(512, hold='two', ao=0.02, icon=dict(az=-24, el=26))


@item
def car_window():
    p = Item('car_window', 3); W, H = 0.660, 0.400; rb = pla('cwr', '#161617', 0.7, '#3a3a38', 0.6, '#7a6a50'); K = [(-0.330, -0.200), (0.330, -0.200), (0.315, 0.060), (0.215, 0.200), (-0.270, 0.200), (-0.325, 0.120)]; ol = []
    for i, c in enumerate(K):
        a, b = Vector(K[i - 1]), Vector(K[(i + 1) % len(K)]); c = Vector(c); rr = (0.022, 0.022, 0.030, 0.050, 0.055, 0.050)[i]; p0, p1 = c + (a - c).normalized() * rr, c + (b - c).normalized() * rr; ol += [p0.lerp(c, t).lerp(c.lerp(p1, t), t) for t in np.linspace(0, 1, 6)]
    zz = lambda x, y: 0.0075 + 0.020 * (1 - (y / 0.2) ** 2) * 0.9 + 0.004 * (1 - (x / 0.33) ** 2); ring = []
    for a, b in zip(ol, ol[1:] + ol[:1]):
        m = max(1, int((b - a).length / 0.045)); ring += [a.lerp(b, i / m) for i in range(m)]
    p.add(tube([(q.x, q.y, zz(q.x, q.y)) for q in ring], 1.0, rb, closed=True, up=(0, 0, 1), profile=[(0.0058, -0.0060), (0.0070, 0.0), (0.0058, 0.0055), (0.0026, 0.0060), (0.0026, 0.0010), (-0.0026, 0.0010), (-0.0026, 0.0060), (-0.0058, 0.0055), (-0.0070, 0.0), (-0.0058, -0.0060)]))
    cen = Vector((0, 0)); bm = bmesh.new(); uvl = bm.loops.layers.uv.new('src'); L_ = []
    for k in (0.0, 0.34, 0.67, 1.0): L_.append([bm.verts.new((q.x * k, q.y * k, zz(q.x * k, q.y * k))) for q in ring] if k else [bm.verts.new((0, 0, zz(0, 0)))])
    n = len(ring)
    for a, b in zip(L_, L_[1:]):
        for i in range(n):
            v = [a[i % len(a)], a[(i + 1) % n % len(a)], b[(i + 1) % n], b[i]] if len(a) > 1 else [a[0], b[(i + 1) % n], b[i]]; f = bm.faces.new(v[::-1]); f.smooth = True
            for l in f.loops: l[uvl].uv = (l.vert.co.x / W + .5, l.vert.co.y / H + .5)
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces); g1 = new_obj('pane', bm, cm('it_glass_car'))
    if sum(q.normal.z for q in g1.data.polygons) < 0: g1.data.flip_normals()
    d = copy(g1); d.data.materials.clear(); d.data.materials.append(packs.decal('it_car_window_print', L4.panescrawl(), alpha='blend', rough=0.7, two_sided=True)); d.data.uv_layers['src'].name = 'bake'; apply(d, T(0, 0, 0.0012)); ch = met('cwc', '#9a9c9c', 0.35, 1, 0.1); p.add(*[bx((0.060, 0.012, 0.018), (x, -0.206, 0.0095), ch, b=0.002) for x in (-0.16, 0.16)]); p.clear('body', g1, d); p.ship(256, hold='two', ao=0.02, icon=dict(az=-18, el=52))


@item
def muffler():
    p = Item('muffler', 3); st = met('mfa', '#7c7a76', 0.52, 0.85, 0.42, 0.7, '#a8a6a0', 0.35, 0.002, scale=9, dist=0.012, dc='#3a2414', haze=0.35); hs = met('mfb', '#5a4a40', 0.75, 0.5, 0.75, 0.7, '#8a7a6c', 0.3, 0.002, scale=12, dist=0.01, dc='#2a180c'); dk = look_of('mfd', color='#0e0a08', rough=1.0); L_, w, h = 0.310, 0.180, 0.104; X = R(0, 0, 90); S_ = [(-L_ / 2 - 0.006, 0, w * .90, h * .84), (-L_ / 2 - 0.004, 0, w * 1.05, h * 1.09), (-L_ / 2 + 0.006, 0, w * 1.05, h * 1.09), (-L_ / 2 + 0.008, 0, w, h)] + [(y, 0, w - (0.006 if i % 2 else 0), h - (0.006 if i % 2 else 0)) for i, y in enumerate(np.linspace(-0.105, 0.105, 15))] + [(L_ / 2 - 0.008, 0, w, h), (L_ / 2 - 0.006, 0, w * 1.05, h * 1.09), (L_ / 2 + 0.004, 0, w * 1.05, h * 1.09), (L_ / 2 + 0.006, 0, w * .90, h * .84)]
    can_ = loft(S_, st, 36, 2.3, True, 'y', 40); o = [apply(can_, X)]
    for v in can_.data.vertices: v.co.z -= 0.0060 * math.exp(-((v.co.x - 0.06) ** 2 + (v.co.y + 0.05) ** 2) / 0.0012) * (v.co.z > 0)
    pi = lambda P, r, m=st: [tube(P, r, m, 16, caps=False), tube(P[-2:], r - 0.0016, dk, 14, caps=True) if False else None]; r = 0.0235; P1 = curve([(-L_ / 2 + 0.006, 0.030, 0.006), (-L_ / 2 - 0.040, 0.030, 0.006), (-L_ / 2 - 0.078, 0.026, 0.016), (-L_ / 2 - 0.118, 0.022, 0.032)], 5); P2 = curve([(L_ / 2 - 0.006, -0.034, -0.004), (L_ / 2 + 0.040, -0.034, -0.004), (L_ / 2 + 0.080, -0.036, -0.008), (L_ / 2 + 0.122, -0.040, -0.020)], 5)
    for P, m in ((P1, hs), (P2, st)): o.append(tube(P, r, m, 18, caps=False)); d = (Vector(P[-1]) - Vector(P[-2])).normalized(); e = Vector(P[-1]); q = d.to_track_quat('Z', 'Y').to_matrix().to_4x4(); o.append(apply(lathe([(0, -0.030), (r - 0.0022, -0.030), (r - 0.0022, 0.0), (r, 0.0)], look=dk if False else hs, n=18), T(*e) @ q)); o.append(apply(cy(r - 0.0030, 0.0004, (0, 0, -0.026), dk, n=16, b=0), T(*e) @ q))
    for x, y, z in ((-L_ / 2 - 0.007, 0.030, 0.006), (L_ / 2 + 0.007, -0.034, -0.004)): o.append(tube([(x, y + (r + 0.001) * math.cos(t), z + (r + 0.001) * math.sin(t)) for t in np.linspace(0, math.tau, 19)[:-1]], 0.0032, met('mfw', '#6a5a50', 0.6, 0.8, 0.2), 5, closed=True))
    cl = [(-L_ / 2 - 0.066, 0.028, 0.0125)]; zp = met('mfz', '#a8a698', 0.36, 1, 0.2); o += [tube([(c[0], c[1] + (r + 0.004) * math.cos(t), c[2] + (r + 0.004) * math.sin(t)) for t in np.linspace(-0.4, math.pi + 0.4, 13)], 0.0040, zp, 7) for c in cl] + [bx((0.014, 0.064, 0.005), (cl[0][0], cl[0][1], cl[0][2] - r - 0.002), zp, b=0.001)] + [apply(hexnut(0.0045, zp), T(cl[0][0], cl[0][1] + s * 0.0265, cl[0][2] - r + 0.0005)) for s in (1, -1)]; o += [tube(curve([(x, s * 0.086, 0.020), (x, s * 0.100, 0.030), (x, s * 0.104, 0.052), (x, s * 0.118, 0.056)], 4), 0.0048, hs, 7) for x, s in ((-0.08, 1), (0.09, 1))]
    z = bounds(*o)[0].z; p.add([apply(q, T(0, 0, -z)) for q in o]); p.ship(512, hold='two', ao=0.03, icon=dict(az=-30, el=24, roll=-12))


@item
def coolant():
    p = Item('coolant', 4); W, D, H = 0.182, 0.118, 0.292; M = Matrix(((1, 0, 0, 0), (0, 0, 1, 0), (0, 1, 0, 0), (0, 0, 0, 1))); nx = -0.036
    S_ = [(0.0, 0, W * .84, D * .80), (0.0025, 0, W * .92, D * .88), (0.010, 0, W * .985, D * .97), (0.024, 0, W, D), (0.044, 0, W * .985, D * .975), (0.170, 0, W * .985, D * .975), (0.184, 0, W, D), (0.202, 0, W * .985, D * .985, -0.001), (0.220, 0, W * .86, D * .90, -0.008), (0.236, 0, W * .60, D * .70, -0.022), (0.250, 0, 0.068, 0.062, nx + 0.004, 2.3), (0.258, 0, 0.0445, 0.0445, nx, 2.0), (0.268, 0, 0.0420, 0.0420, nx, 2.0)]
    sh = loft(S_, cm('it_jug_green'), 32, 4.6, True, 'y', 50); apply(sh, M); lk = printed('col', L4.coolantl(), rough=0.36, dirt=D_(0.4, 0.004, 0.35)); bt = BVHTree.FromObject(sh, bpy.context.evaluated_depsgraph_get()); w = 0.126
    def f(u, v): x, z = (u - .5) * w, 0.044 + v * w; h = bt.ray_cast(Vector((x, -1, z)), Vector((0, 1, 0)))[0]; return (x, (h.y if h else -D / 2) - 0.0008, z)
    fl = [bm_flip(sh)]; p.add(prn(f, 8, 2, lk, 1.0, 1.5)); han = tube(bend([(0.012, 0, 0.232), (0.034, 0, 0.268), (0.074, 0, 0.250), (0.082, 0, 0.196)], 0.020, 4), 1.0, cm('it_jug_green'), profile=[(0.0095 * math.cos(t), 0.0135 * math.sin(t)) for t in np.linspace(0, math.tau, 11)[:-1]], up=(0, 1, 0)); hx = pla('coc', '#d8d4c4', 0.42, None, 0.5); yl = pla('coy', '#d8b41c', 0.42, None, 0.5); c = [lathe([(0.0225, 0.2700), (0.0240, 0.2705), (0.0240, 0.2745), (0.0232, 0.2750), (0.0232, 0.2905), (0.0220, 0.2925), (0, 0.2925)], (nx, 0, 0), yl, n=30)] + [apply(bx((0.0009, 0.0012, 0.0150), (0, 0, 0), yl, b=0), T(nx, 0, 0.2828) @ R(0, 0, i * 15) @ T(0.0234, 0, 0)) for i in range(24)]
    p.part('lid', c, at=(nx, 0, 0.2700), shift=T(0.3, 0, 0)); in_ = [(max(0.0028, z), 0, w_ - 0.0052, h_ - 0.0052, *(rest[:1] or [0.0])) for z, _, w_, h_, *rest in S_[1:8]] + [(0.2085, 0, W * .93, D * .93, -0.004)]; lq = loft(in_, cm('it_coolant'), 28, 4.6, True, 'y', 50); apply(lq, M); bm_flip(lq); p.clear('body', sh, han); p.clear('liquid', lq, at=(0, 0, 0.0028)); p.ship(512, hold='jug', ao=0.02, icon=dict(az=-14, el=12))


def bm_flip(o):
    """normals outward after a mirrored transform"""
    bm = bmesh.new(); bm.from_mesh(o.data); bmesh.ops.recalc_face_normals(bm, faces=bm.faces); bm.to_mesh(o.data); bm.free(); return o


@item
def motor_oil():
    p = Item('motor_oil', 5); W, D = 0.104, 0.060; M = Matrix(((1, 0, 0, 0), (0, 0, 1, 0), (0, 1, 0, 0), (0, 0, 0, 1))); nx = -0.024; bd = pla('mob', '#1d1e20', 0.38, '#5a5a58', 0.55, '#5a4a30'); S_ = [(0.0, 0, W * .84, D * .78), (0.002, 0, W * .93, D * .90), (0.008, 0, W, D), (0.014, 0, W, D), (0.017, 0, W * .982, D * .965), (0.132, 0, W * .982, D * .965), (0.135, 0, W, D), (0.144, 0, W * .99, D * .985, -0.0005), (0.160, 0, W * .86, D * .92, -0.0065), (0.176, 0, W * .66, D * .80, -0.0150), (0.188, 0, 0.044, 0.041, nx + 0.001, 2.3), (0.194, 0, 0.0310, 0.0310, nx, 2.0), (0.200, 0, 0.0300, 0.0300, nx, 2.0)]
    b = loft(S_, bd, 30, 5.0, True, 'y', 45); bm_flip(apply(b, M)); lk = printed('mol', L4.motoroil(), rough=0.36, dirt=D_(0.5, 0.004, 0.4, '#2a1c0c')); bt = BVHTree.FromObject(b, bpy.context.evaluated_depsgraph_get()); w, h_ = 0.0860, 0.1075
    def f(u, v): x, z = (u - .5) * w, 0.0195 + v * h_; h = bt.ray_cast(Vector((x, -1, z)), Vector((0, 1, 0)))[0]; return (x, (h.y if h else -D / 2) - 0.0006, z)
    rib = [bx((0.030, 0.0022, 0.0022), (0.027, s * (D / 2 * 0.87), 0.152 + i * 0.0052), bd, (s * -9, 26, 0), b=0) for i in range(0) for s in (1, -1)]; lv = sheet(lambda u, v: (W / 2 * 0.982 + 0.0004, (u - .5) * 0.006, 0.022 + v * 0.105), 1, 1, look('mov', color='#8a6a3a', rough=0.35), (0.006, 0.1)); dp = look('modrip', color='#1a0f04', rough=0.12); dr = [apply(chunk(0.0030, 0.0016, 0.013, dp, 3, 2, 0.7, 0.2), T(nx - 0.014, -0.0150, 0.184)), tube(curve([(nx - 0.012, -0.0140, 0.196), (nx - 0.012, -0.0200, 0.186), (nx - 0.010, -0.0275, 0.172), (nx - 0.010, -0.0300, 0.160)], 4), [0.0016] * 8 + [0.0020] * 5, dp, 5)]; p.add(b, prn(f, 6, 2, lk, w / h_, 1.6), lv, dr[1:]); rd = pla('mor', '#b0261a', 0.4, None, 0.5)
    p.part('lid', [lathe([(0.0165, 0.2000), (0.0172, 0.2005), (0.0172, 0.2160), (0.0162, 0.2178), (0, 0.2178)], (nx, 0, 0), rd, n=26)] + [apply(bx((0.0008, 0.0010, 0.0130), (0, 0, 0), rd, b=0), T(nx, 0, 0.2085) @ R(0, 0, i * 15) @ T(0.0174, 0, 0)) for i in range(24)], at=(nx, 0, 0.2000)); p.ship(512, hold='bottle', ao=0.02, icon=dict(az=-16, el=14))


@item
def car_jack():
    p = Item('car_jack', 4); m = look('jka', color='#1d2022', rough=0.42, metal=0.3, dirt=D_(0.7, 0.008, 0.4, '#5a4632'), wear=dict(color='#7a7672', rough=0.42, metal=0.8, r=0.0018, k=0.45, spots=0.05), rust=dict(k=0.16, scale=16)); z_ = met('jkz', '#a8a698', 0.36, 1, 0.14); th = met('jkt', '#8a8880', 0.40, 1, 0.12, 0.7, dc='#1a140c'); A, w = 0.170, 0.036; hb, hm, ht = 0.018, 0.052, 0.086
    def arm(a, b, wd, sg):
        a, b = Vector(a), Vector(b); d = b - a; L_ = d.length; an = math.degrees(math.atan2(d.z, d.x)); t = 0.0028; h = 0.024; q = [bx((L_ + 0.016, t, h), (L_ / 2, s * wd / 2, 0), m, b=0.0008) for s in (1, -1)] + [bx((L_ - 0.044, wd, t), (L_ / 2, 0, sg * h / 2 - sg * t / 2), m, b=0)]; return [apply(k, T(*a) @ R(0, -an, 0)) for k in q]
    o = [bx((0.120, 0.074, 0.0040), (0, 0, 0.0020), m, b=0.0010), bx((0.078, 0.0030, 0.030), (0, 0.0250, 0.017), m, b=0.001), bx((0.078, 0.0030, 0.030), (0, -0.0250, 0.017), m, b=0.001)]
    for s in (1, -1): o += arm((s * 0.024, 0, hb), (s * A, 0, hm), w + 0.006, -1) + arm((s * 0.020, 0, ht), (s * A, 0, hm), w - 0.004, 1) + [cy(0.0068, w + 0.022, (s * 0.024, 0, hb), z_, (90, 0, 0), n=12, b=0.0012), cy(0.0068, w + 0.014, (s * 0.020, 0, ht), z_, (90, 0, 0), n=12, b=0.0012), cy(0.0110, w + 0.020, (s * A, 0, hm), z_, (90, 0, 0), n=14, b=0.0015)]
    o += [bx((0.064, 0.044, 0.024), (0, 0, ht + 0.004), m, b=0.002), bx((0.070, 0.048, 0.006), (0, 0, ht + 0.018), m, b=0.0015)] + [bx((0.0060, 0.048, 0.0060), (x, 0, ht + 0.0225), m, b=0.001) for x in (-0.030, -0.010, 0.010, 0.030)]; n = 46; pr = []; x0, x1 = -A - 0.026, A + 0.010
    for k in range(n * 2 + 1): pr.append((0.0066 if k % 2 else 0.0078, x0 + (x1 - x0) * k / (2 * n)))
    o += [apply(lathe([(0, x0)] + pr + [(0, x1)], look=th, n=12, angle=70), T(0, 0, hm) @ R(0, 90, 0)), cy(0.0125, 0.016, (A + 0.020, 0, hm), z_, (0, 90, 0), n=14, b=0.002)]; rg = [(A + 0.044 + 0.0165 * math.cos(t), 0.0165 * math.sin(t), hm) for t in np.linspace(0, math.tau, 17)[:-1]]; o.append(tube(rg, 0.0050, z_, 8, closed=True))
    hk = [(-0.150, 0, 0), (0.120, 0, 0), (0.148, 0.020, 0), (0.166, 0.052, 0)]; h = tube(bend([(-0.170, 0, 0), (-0.150, 0, 0), (0.100, 0, 0), (0.118, 0.040, 0), (0.190, 0.052, 0)], 0.018, 4), 0.0055, th, 9); o.append(apply(h, T(0, -0.068, 0.0056) @ R(0, 0, 3))); hc = tube([(-0.170, 0, 0), (-0.182, 0.004, 0), (-0.188, 0.014, 0), (-0.182, 0.022, 0)], 0.0052, th, 8); o.append(apply(hc, T(0, -0.068, 0.0056) @ R(0, 0, 3))); p.add(o); p.ship(512, hold='two', ao=0.02, icon=dict(az=-24, el=28), budget=5000)


@item
def tire_pump():
    p = Item('tire_pump', 3); bl = look('tpb', color='#a8291c', rough=0.36, dirt=D_(0.6, 0.008, 0.35, '#3a2a1c'), wear=dict(color='#8a8880', rough=0.4, metal=0.8, r=0.0018, k=0.4, spots=0.05)); st = met('tps', '#b0b2b2', 0.26, 1, 0.08); bk = pla('tpk', '#17181a', 0.55, '#4a4a48', 0.5); r = 0.0190; o = [bx((0.050, 0.180, 0.010), (0, 0, 0.012), bk, b=0.003, seg=2)]; o += [bx((0.052, 0.058, 0.0075), (0, s * 0.072, 0.0050), bk, b=0.002) for s in (1, -1)] + [bx((0.044, 0.004, 0.0030), (0, s * (0.050 + i * 0.011), 0.0185), bk, b=0) for s in (1, -1) for i in range(5)]
    o += [lathe([(0.026, 0.014), (0.027, 0.018), (0.027, 0.040), (0.0235, 0.046), (r + 0.001, 0.050)], look=bk, n=24), lathe([(r, 0.045), (r, 0.430)], look=bl, n=24), lathe([(r, 0.420), (r + 0.0035, 0.421), (r + 0.0035, 0.448), (r - 0.002, 0.456), (0.0085, 0.458), (0.0062, 0.459)], look=bk, n=24), cy(0.0058, 0.080, (0, 0, 0.494), st, n=12, b=0)]; wd = look('tpw', scan='oak_veneer_01', size=0.4, tint='#b98a58', rough=0.5, dirt=D_(0.6, 0.008, 0.45, '#2a1a0c'), wear=dict(color='#d8b484', rough=0.7, r=0.002, k=0.3)); o += [lathe([(0.0100, 0.520), (0.0125, 0.524), (0.0125, 0.556), (0.0100, 0.560), (0, 0.560)], look=st, n=16), apply(lathe([(0, -0.120), (0.0115, -0.119), (0.0150, -0.108), (0.0140, -0.060), (0.0118, -0.018), (0.0118, 0.018), (0.0140, 0.060), (0.0150, 0.108), (0.0115, 0.119), (0, 0.120)], look=wd, n=16), T(0, 0, 0.541) @ R(0, 90, 0) @ R(0, 0, 0))]
    gz = 0.062; gs = met('tpg', '#c4c6c4', 0.22, 1, 0.04); g_ = [lathe([(0, -0.012), (0.024, -0.012), (0.0270, -0.009), (0.0270, 0.004), (0.0255, 0.0065), (0.0230, 0.0065), (0.0225, 0.0030)], look=gs, n=28)]; dl = prn(lambda u, v: ((u - .5) * 0.046, (v - .5) * 0.046, 0.0034), 1, 1, printed('dial', dial(), rough=0.3), 1.0, 1.2); g_ += [dl]; [apply(q, T(0, -0.040, gz) @ R(66, 0, 0)) for q in g_]; o += g_ + [apply(cy(0.0085, 0.030, (0, 0, 0), bk, n=10, b=0.001), T(0, -0.026, gz - 0.010) @ R(70, 0, 0))]
    hs = pla('tph', '#1a1b1c', 0.6, None, 0.5); P = curve([(0.024, -0.004, 0.032), (0.050, -0.010, 0.034), (0.092, -0.020, 0.090), (0.104, -0.012, 0.220), (0.080, -0.002, 0.360), (0.030, -0.020, 0.420), (-0.034, -0.022, 0.400), (-0.072, -0.012, 0.300), (-0.060, -0.018, 0.190), (-0.032, -0.028, 0.140)], 7); o += [tube(P, 0.0052, hs, 8), cy(0.0075, 0.018, (0.030, -0.006, 0.032), st, (0, 90, 0), n=10, b=0.001)]; e = Vector(P[-1]); d = (e - Vector(P[-3])).normalized(); q = T(*e) @ d.to_track_quat('Z', 'Y').to_matrix().to_4x4(); o += [apply(lathe([(0.0060, -0.004), (0.0078, 0), (0.0078, 0.026), (0.0065, 0.034), (0.0040, 0.035), (0, 0.030)], look=gs, n=14), q), apply(bx((0.006, 0.034, 0.005), (0, 0.012, 0.024), gs, (30, 0, 0), b=0.0012), q)]; o.append(bx((0.030, 0.012, 0.010), (0.013, -0.018, 0.424), bk, b=0.002)); sk = sheet(lambda u, v: (lambda a: ((r + 0.0004) * math.cos(a), (r + 0.0004) * math.sin(a), 0.150 + v * 0.200))(-math.pi / 2 - 0.62 + u * 1.24), 8, 1, printed('tpl', pumpart(), rough=0.34, dirt=D_(0.4, 0.004, 0.35)), (1, 1)); uv = sk.data.uv_layers['src'].data
    for l, t in zip(sk.data.loops, uv): i, j = divmod(l.vertex_index, 2); t.uv = (i / 8, j)
    sk['aspect'] = 0.0236 / 0.200; isl(sk, 1.4); p.add(o, sk); p.clear('body', apply(lathe([(0.0232, 0.0055), (0.012, 0.0072), (0, 0.0076)], look=cm('it_glass'), n=20), T(0, -0.040, gz) @ R(66, 0, 0))); p.ship(512, hold='two', ao=0.02, icon=dict(az=-24, el=16), budget=5000)


def dial():
    q = os.path.join(ART, 'dial.png'); a = LB.Art(400, 400, '#e8e6dc'); c = 200; a.ell(c, c, 198, 198, '#f0eee4'); an = lambda v: math.radians(135 + 270 * v / 160)
    for v in range(0, 161, 5): r1 = 150 if v % 20 == 0 else 166; a.line([(c + math.cos(an(v)) * r1, c + math.sin(an(v)) * r1), (c + math.cos(an(v)) * 186, c + math.sin(an(v)) * 186)], '#a3201a' if v > 120 else '#17181a', 5 if v % 20 == 0 else 2.5)
    [a.text(c + math.cos(an(v)) * 118, c + math.sin(an(v)) * 118, str(v), 'condb', 36, '#17181a') for v in range(0, 161, 20)]; a.text(c, 270, 'PSI', 'archivo', 36, '#17181a'); g = an(6); a.line([(c - math.cos(g) * 30, c - math.sin(g) * 30), (c + math.cos(g) * 150, c + math.sin(g) * 150)], '#a3201a', 8); a.ell(c, c, 15, 15, '#17181a'); a.done().save(q); return q


def pumpart():
    q = os.path.join(ART, 'pumpl.png'); a = LB.Art(120, 1016, '#a8291c'); b = LB.Art(1016, 120, '#a8291c'); b.text(508, 60, 'RIDGELINE  ·  160 PSI', 'archivo', 64, '#f2e6c8', w=900); LB.finish(b.done().rotate(90, expand=True), '', scuff=0.4, stain=0.2, fade=0.05, path=q); return q


def tinshell(z0, z1, w, d, look1, look2, t=0.0010, rad=0.012, k_=6):
    """a pressed tin tray with round corners"""
    ol = [(sx * (w / 2 - rad) + rad * math.cos(a), sy * (d / 2 - rad) + rad * math.sin(a)) for sx, sy, a0 in ((1, 1, 0), (-1, 1, 90), (-1, -1, 180), (1, -1, 270)) for a in np.radians(np.linspace(a0, a0 + 90, k_))]; q = lambda k, z: [(x - math.copysign(k, x), y - math.copysign(k, y), z) for x, y in ol]; bm = bmesh.new(); rows = [[bm.verts.new(c) for c in q(k, z)] for k, z in ((0.0015, z0), (0, z0 + 0.0015), (0, z1), (t, z1), (t, z0 + 0.0016), (t + 0.001, z0 + 0.0012))]; n = len(ol)
    for i in range(len(rows) - 1):
        for k in range(n): f = bm.faces.new((rows[i][k], rows[i][(k + 1) % n], rows[i + 1][(k + 1) % n], rows[i + 1][k])); f.smooth = True; f.material_index = 1 if i >= 3 else 0
    bm.faces.new(rows[0][::-1]); bm.faces.new(rows[-1]).material_index = 1; bmesh.ops.recalc_face_normals(bm, faces=bm.faces); o = new_obj('shell', bm, look1); o.data.materials.append(look2); box_uv(o, 1); return smooth(o, 40)


@item
def patch_kit():
    p = Item('patch_kit', 7); W, D, H = 0.112, 0.074, 0.024; tin = look('pkt', color='#1f5a34', rough=0.4, wear=dict(color='#a8a6a0', rough=0.35, metal=0.9, r=0.0014, k=0.55, spots=0.04), dirt=D_(0.5, 0.005, 0.35), rust=dict(k=0.10, scale=20)); inn = look('pki', color='#b4ac94', rough=0.4, metal=0.7, dirt=D_(0.6, 0.006, 0.35), rust=dict(k=0.10, scale=20)); p.add(tinshell(0, H, W, D, tin, inn)); ld = tinshell(0, 0.010, W + 0.003, D + 0.003, tin, inn); art = printed('pka', L4.patchtin(), under=('#9a9a92', 0.4, 0.9), rough=0.36, dirt=D_(0.4, 0.003, 0.3)); w2, d2 = W - 0.010, (W - 0.010) * 520 / 800; lab = prn(lambda u, v: ((u - .5) * w2, (v - .5) * d2, 0.0004), 1, 1, art, 800 / 520, 1.7); apply(ld, R(180, 0, 0)); q = [ld, lab]; M = T(-0.004, -0.0615, 0.0) @ R(0, 0, 5) @ R(20, 0, 0); [apply(x, M) for x in q]; z = bounds(ld)[0].z; [apply(x, T(0, 0, -z)) for x in q]; p.part('lid', q, at=(0, -0.0615, 0))
    rb = mk('pkr', lambda g: dict(col='#1a1a1b', rough=0.75, h=g.m('SINE', g.m('MULTIPLY', sep(g, g.coord())[0], 5200))), bump=0.0003, dirt=D_(0.4, 0.002, 0.4)); og = look('pko', color='#c4501c', rough=0.6, dirt=D_(0.4, 0.002, 0.3)); fo = look('pkf', color='#b8babc', rough=0.3, metal=0.9)
    def patch(x, y, z, r_, tilt, rz, sq=False): e = [(r_ * math.copysign(abs(math.cos(t)) ** (0.6 if sq else 1), math.cos(t)) * (1.35 if sq else 1), r_ * math.copysign(abs(math.sin(t)) ** (0.6 if sq else 1), math.sin(t))) for t in np.linspace(0, math.tau, 25)[:-1]]; a = plate(e, 0.0011, og, b=0, rot=(90, 0, 0)); b = plate([(u * 0.74, v * 0.74) for u, v in e], 0.0012, rb, b=0, rot=(90, 0, 0), at=(0, 0, 0.0009)); return [apply(t, T(x, y, z) @ R(tilt, tilt * .4, rz)) for t in (a, b)]
    p.add(patch(-0.034, 0.014, 0.0050, 0.0155, 5, 0), patch(-0.030, 0.012, 0.0090, 0.0150, -6, 40), patch(-0.036, -0.014, 0.0065, 0.0110, 8, 20, True), patch(-0.026, -0.006, 0.0125, 0.0120, 10, 0)); ct = printed('pkc', L4.cement_t(), rough=0.34, crinkle=0.4, dirt=D_(0.4, 0.003, 0.3), wear=dict(color='#b4b6b8', rough=0.35, metal=0.9, r=0.0008, k=0.35)); L_, r_ = 0.058, 0.0090; n = 14
    def tb_(u, v): a = -math.pi / 2 - math.tau * v; k = max(0, (u - 0.15) / 0.85); ww = r_ + (math.pi * r_ / 2 - r_) * k; hh = r_ * (1 - k ** 1.6) * 0.92 + 0.0008; return (u * L_, math.cos(a) * ww, math.sin(a) * hh)
    t = prn(lambda u, v: tb_(u, (v + 0.5) % 1.0 if v < 1 else 0.5), 14, 24, ct, 500 / 220 * 0.9, 1.6); cp = lathe([(0.0032, -0.002), (0.0032, -0.0050), (0.0052, -0.0052), (0.0048, -0.0140), (0, -0.0145)][::-1], look=pla('pkcap', '#17181a', 0.45), n=14); sh = lathe([(r_, 0), (0.0032, -0.0022)][::-1], look=fo, n=16); [apply(x, R(0, 90, 0)) for x in (cp, sh)]; tt = [t, cp, sh]; [apply(x, T(-0.004, 0.012, 0.0125) @ R(0, 3, -7)) for x in tt]; p.add(tt, bx((0.0055, math.pi * r_, 0.0020), (0, 0, 0), fo, b=0) and [])
    bf = mk('pkb', lambda g: (lambda v: dict(col=g.mix(v, lin('#8a8c8c'), lin('#2a2c2c')), rough=0.35, metal=0.95, h=g.m('MULTIPLY', v, -1.0)))(g.ramp(voro(g, 330, rnd=0.15), 0.40, 0.28)), bump=0.0016); p.add(bx((0.044, 0.020, 0.0016), (0.026, -0.018, 0.0060), bf, (0, -6, 9), b=0.0003), patch(0.074, 0.010, 0.0008, 0.0150, 0, 0)); p.ship(512, hold='box', ao=0.012, define=dict(two_sided=True), icon=dict(az=-20, el=40), budget=5000)


@item
def jumper_cables():
    p = Item('jumper_cables', 4); C = {'r': pla('jcr', '#a81f16', 0.45, None, 0.5), 'k': pla('jck', '#1a1b1c', 0.5, None, 0.5)}; r = 0.0048; o = []; st = met('jcs', '#a8a698', 0.34, 1, 0.12); cu = met('jcc', '#b8743c', 0.32, 1, 0.05)
    def clamp(c):
        """jaws along +x, handles back along -x, lying on its side"""
        q = []; g = C[c]
        for s in (1, -1):
            q.append(plate([(-0.010, s * 0.0030), (-0.012, s * 0.0110), (0.012, s * 0.0135), (0.034, s * 0.0095), (0.046, s * 0.0020), (0.044, s * 0.0005), (0.030, s * 0.0040), (0.010, s * 0.0048)], 0.0120, st, b=0.0006, seg=1, rot=(90, 0, 0))); q += [bx((0.0022, 0.0030, 0.0110), (0.024 + 0.0052 * i, s * (0.0036 - 0.0008 * i), 0), cu, (0, 0, 45), b=0) for i in range(4)]
            h = tube(curve([(0.004, s * 0.0105, 0), (-0.014, s * 0.0128, 0), (-0.040, s * 0.0180, 0), (-0.066, s * 0.0200, 0)], 4), 1.0, g, up=(0, 0, 1), profile=[(0.0085, 0.0028), (0.0060, 0.0044), (-0.0060, 0.0044), (-0.0085, 0.0028), (-0.0085, -0.0028), (-0.0060, -0.0040), (0.0060, -0.0040), (0.0085, -0.0028)]); q.append(h)
        q += [cy(0.0042, 0.0180, (0, 0, 0), st, n=12, b=0.0008), tube([(0.0060 * math.cos(t), 0.0060 * math.sin(t), -0.0050 + 0.010 * t / (math.tau * 3)) for t in np.linspace(0, math.tau * 3, 25)], 0.0011, st, 4)]; lo = bounds(*q)[0].z; return [apply(t, T(0, 0, -lo)) for t in q]
    ends = {('r', 0): (0.040, -0.150, -58), ('k', 0): (-0.018, -0.158, -84), ('r', 1): (0.112, -0.118, -34), ('k', 1): (-0.082, -0.136, -112)}
    for k, (c, sd, dz) in enumerate((('r', 3, 0.0), ('k', 8, 0.0))):
        P = coil(0.078 + (0.0095 if c == 'k' else 0), r, 1, 3, sd, jit=0.30); P = [Vector((q.x + 0.0025 * (c == 'k'), q.y + 0.018, q.z * 1.0 + (0.0 if c == 'r' else 0.0002))) for q in P]; a = math.radians(-70 if c == 'r' else -110); M = R(0, 0, math.degrees(a)); P = [M @ (q - Vector((0, 0.018, 0))) + Vector((0, 0.018, 0)) for q in P]
        for e in (0, 1):
            x, y, rz = ends[(c, e)]; d = Vector((math.cos(math.radians(rz)), math.sin(math.radians(rz)), 0)); b = Vector((x, y, 0.0085)); back = b - d * 0.060; tail = [back - d * 0.024, back, b - d * 0.030]; s0, s1 = (P[0], (P[0] - P[4]).normalized()) if e == 0 else (P[-1], (P[-1] - P[-5]).normalized()); T_ = curve([s0, s0 + s1 * 0.030 + Vector((0, 0, -0.004 if e else 0.003))] + tail, 6)[1:]; T_ = [Vector(q) for q in T_]; P2 = (T_[::-1], None) if e == 0 else (None, T_)
            if e == 0: P = T_[::-1] + P
            else: P = P + T_
            q = clamp(c); [apply(t, T(x, y, 0) @ R(0, 0, rz)) for t in q]; o += q
        P = [Vector((q.x, q.y, max(q.z, r))) for q in P]; o.append(tube(P[::3] + [P[-1]], r, C[c], 7))
    tie = pla('jct', '#c8a01c', 0.5)
    for a in (35, 145): c = Vector((0.0830 * math.cos(math.radians(a)), 0.018 + 0.0830 * math.sin(math.radians(a)), 0.0150)); u = Vector((math.cos(math.radians(a)), math.sin(math.radians(a)), 0)); w = Vector((-u.y, u.x, 0)); o.append(tube([c + u * 0.0165 * math.cos(t) + Vector((0, 0, 0.0170 * math.sin(t))) for t in np.linspace(0, math.tau, 13)[:-1]], 1.0, tie, closed=True, up=tuple(w), profile=[(0.0050, 0.0008), (0.0050, -0.0008), (-0.0050, -0.0008), (-0.0050, 0.0008)]))
    z = bounds(*o)[0].z; p.add([apply(q, T(0, 0, -z)) for q in o]); p.ship(512, hold='two', ao=0.015, icon=dict(az=-14, el=48), budget=6000)


if __name__ == '__main__': go()
