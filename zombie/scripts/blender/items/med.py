"""Medicine and care."""
from contents import *
from cloths import *
import labels2 as LB
import packs
from packs import cup, column

REG.clear()
gz = lambda: weave('gauzew', '#dcd8cc', scan='hessian_380', size=0.045, stain=None, k=0.35, bump=0.0002)


def flat_label(art, w, h, name='lab', under=('#c9c4b4', 0.8, 0.0), k=1.5, nx=16, ny=12, f=None, **kw):
    """printed paper lying on z = 0, its foot towards -y"""
    lk = printed(name, art, under=under, **{**dict(rough=0.6, fibre=0.3, crinkle=0.3, dirt=D_(0.4, 0.004, 0.35, '#5a4a30')), **kw}); o = sheet(lambda u, v: ((u - .5) * w, (v - .5) * h, 0.0) if f is None else f(u, v), nx, ny, lk, (1, 1)); uv = o.data.uv_layers['src'].data; u0, v0 = min(q.uv.x for q in uv), min(q.uv.y for q in uv)
    for q in uv: q.uv = (q.uv.x - u0, q.uv.y - v0)
    o['aspect'] = w / h; return isl(o, k)


@item
def rag():
    p = Item('rag', 7); m = weave('ragw', '#b7aa92', stain='#6a4a2c', size=0.16, k=0.6, blood=None); o = folded_strip(0.105, 0.070, 5, m, 0.0062, 3, 0.0055, 34)
    def f(v): return Vector((v.x + 0.010 * N3(v.y * 16, v.z * 60, 2), v.y + 0.010 * N3(v.x * 16, v.z * 50, 8) + v.x * 0.12, v.z + 0.010 * max(0, N3(v.x * 22, v.y * 22, 5)) * (0.4 + v.z / 0.03)))
    subsurf(o, 1); deform(o, f); r = random.Random(2)
    for v in o.data.vertices:                                                       # torn ends of the thread
        if abs(v.co.y) > 0.033: v.co.y += 0.0022 * N3(v.co.x * 900, v.co.z * 900, 1)
    tail = sheet(lambda u, v: (0.048 + v * 0.052, (u - .5) * 0.052 * (1 - 0.3 * v) + 0.010 * math.sin(v * 3), 0.0016 + 0.0045 * abs(N3(u * 3, v * 5, 3)) + 0.012 * max(0, 0.4 - v)), 20, 26, m, (0.06, 0.07)); th = look_of('thr', color='#b7aa92', rough=1.0); fr = [tube(curve([(0.100 + r.uniform(-.004, .004), 0.010 + r.uniform(-0.016, 0.016), 0.0030), (0.108 + r.uniform(-.004, .006), 0.010 + r.uniform(-0.022, 0.022), 0.0022), (0.115 + r.uniform(-.006, .008), 0.012 + r.uniform(-0.028, 0.028), 0.0006)], 3), 0.0003, th, 3) for _ in range(16)]
    hi = join([o, tail]); apply(hi, T(0, 0, -bounds(hi)[0].z)); lo = copy(hi); prune(lo, 50, two=True); thin(lo, 2300); p.sculpt(hi, 0, low=lo); p.add(fr); p.ship(512, hold='cloth', ao=0.02, cage=0.0015, define=dict(two_sided=True), icon=dict(az=-28, el=40))


@item
def bandage():
    p = Item('bandage', 8); m = gz(); o = roll(0.004, 0.0215, 0.070, m, 10, 0.052, 2, 30, 14); apply(o, T(0.004, 0.014, 0.0)); p.sculpt(o, 0, low=prune(copy(o), 40, two=True) and None or None) if False else None; core = lathe([(0, -0.0335), (0.020, -0.0335), (0.0205, 0.0335), (0, 0.0335)], look=look_of('gzc', color='#c4beac', rough=1), n=20, rot=(0, 90, 0)); apply(core, T(0.004, 0.014, 0.0219)); thin(o, 1700); p.add(o, core)
    f = lambda u, v: ((u - .5) * 0.100, (v - .5) * 0.0684, 0.0058 * (1 - abs(2 * u - 1) ** 5) * (1 - abs(2 * v - 1) ** 5) + 0.0016 + 0.0014 * noise.fractal(Vector((u * 7, v * 5, 1)), 1.0, 2.0, 3) + 0.004 * max(0, u - 0.9) * 10 * 0.5); lab = flat_label(LB.gauze(), 0.100, 0.0684, k=1.4, nx=34, ny=24, f=f, rough=0.42, crinkle=0.5); apply(lab, T(-0.002, -0.050, 0) @ R(0, 0, 7)); bk = sheet(lambda u, v: ((u - .5) * 0.1, (v - .5) * 0.0684, 0.0004), 2, 2, look_of('pkb', color='#cfcabc', rough=0.7), (.1, .07)); apply(bk, T(-0.002, -0.050, 0) @ R(0, 0, 7)); p.add(lab, bk); p.ship(512, hold='small', ao=0.02, define=dict(two_sided=True), icon=dict(az=-24, el=40))


@item
def disinfectant():
    p = Item('disinfectant', 8); br = look('pbrown', color='#3a1d0e', rough=0.30, dirt=D_(0.5, 0.004, 0.35, '#6a5a44'), wear=dict(color='#6a4428', rough=0.5, r=0.001, k=0.25)); r = 0.0365; H = 0.150; lab = band([(r + 0.0003, 0.0125), (r + 0.0003, 0.0125 + 0.1025)], printed('lab', LB.peroxide(), under=('#3a1d0e', 0.4, 0.0), rough=0.5, fibre=0.25, crinkle=0.25, dirt=D_(0.45, 0.004, 0.4, '#5a4a30')), n=40, k=1.3)
    body = lathe([(0, 0.004), (0.028, 0.003), (0.032, 0.0), (0.0355, 0.0015), (r, 0.006), (r, 0.118), (0.0350, 0.127), (0.0290, 0.137), (0.0185, 0.1435), (0.0140, 0.147), (0.0134, 0.149), (0.0158, 0.1495), (0.0158, 0.1515), (0.0130, 0.152), (0.0130, 0.163), (0.0112, 0.163), (0.0112, 0.150)], look=br, n=40); p.add(lab, body); c = [apply(q, S(1.02, 1.02, 1.0)) for q in flat(pet_cap_(L('plwhite'), 0.1525))]; p.part('lid', c, at=(0, 0, 0.1525), shift=T(0.2, 0, 0)); lq = lathe([(0, 0.0052), (0.030, 0.0052), (0.0335, 0.012), (0.0335, 0.105), (0, 0.105)], look=look_of('clearl', color='#8a7a6a', rough=0.08), n=20); lq['boost'] = 0.2; p.part('liquid', lq, at=(0, 0, 0.0052), shift=T(0.3, 0, 0)); p.ship(512, hold='bottle', ao=0.02, icon=dict(az=-6, el=14))


def pet_cap_(lk, z): return packs.pet_cap(lk, z)
packs.pet_cap.__defaults__ = (0.1935, 30)


def ribbed(r, z, h, lk, n=42, dome=0.0):
    """a push-and-turn cap"""
    o = lathe([(r - 0.0010, z), (r, z + 0.0006), (r - 0.0004, z + h - 0.0022), (r - 0.0022, z + h), (r * 0.72, z + h), (r * 0.70, z + h - 0.0008), (0, z + h - 0.0008 + dome)], look=lk, n=n); return [o, [apply(bx((0.0010, 0.0010, h * 0.76), (0, 0, 0), lk, b=0), R(0, 0, i * 360 / n) @ T(0, -r + 0.0001, z + h * 0.46)) for i in range(n)], lathe([(r - 0.0024, z + h - 0.004), (r - 0.0018, z), (r - 0.0010, z)], look=lk, n=n)]


def pills(R0, z0, z1, one, n, seed=1):
    """a jarful: those against the wall and those on top, on a dark core"""
    r = random.Random(seed); out = []; used = []
    for i in range(n * 12):
        if len(used) >= n: break
        a, z = r.random() * math.tau, r.uniform(z0 + 0.003, z1 - 0.002); q = a * R0
        if any(math.hypot((q - u + math.pi * R0) % (math.tau * R0) - math.pi * R0, z - v) < one.d * 0.80 for u, v in used): continue
        used.append((q, z)); o = one(i, r); out.append(apply(o, T(math.cos(a) * (R0 - one.t), math.sin(a) * (R0 - one.t), z) @ R(0, 0, math.degrees(a)) @ R_(r.uniform(-90, 90), 0, 0) @ R_(0, 90 + r.uniform(-24, 24), 0)))
    for i, (x, y) in enumerate(dots(R0 * 0.92, 26, one.d * 0.85, seed + 3, 0.95)): out.append(apply(one(i, r), T(x, y, z1 + r.uniform(-0.002, 0.001)) @ R_(r.uniform(-28, 28), r.uniform(-28, 28), r.random() * 360)))
    return out


def tablet(rr, th, lk, line=True):
    def one(i, r): return lathe([(0, -th / 2 - 0.0004), (rr * 0.8, -th / 2 - 0.0001), (rr, -th / 2 + 0.0008), (rr, th / 2 - 0.0008), (rr * 0.8, th / 2 + 0.0001), (0, th / 2 + 0.0004)], look=lk, n=16)
    one.d = rr * 2; one.t = th * 0.75; return one


def caplet(l, rr, a_, b_=None):
    def one(i, r):
        o = tube([(-l / 2, 0, 0), (-l / 2 + rr * 0.12, 0, 0), (-l / 2 + rr * 0.45, 0, 0), (-l / 2 + rr, 0, 0), (-0.0002, 0, 0), (0.0002, 0, 0), (l / 2 - rr, 0, 0), (l / 2 - rr * 0.45, 0, 0), (l / 2 - rr * 0.12, 0, 0), (l / 2, 0, 0)], [rr * k for k in (0.12, 0.48, 0.84, 1.0, 1.0, 0.96 if b_ else 1.0, 0.96 if b_ else 1.0, 0.80, 0.46, 0.10)], a_, 12)
        if b_: o.data.materials.append(b_); [setattr(f, 'material_index', 1) for f in o.data.polygons if f.center.x > 0]
        return o
    one.d = rr * 2.5; one.t = rr; return one


def pillbottle(p, art, shell, cap_, one, r=0.0245, H=0.078, n=170, level=0.72, loose=3, lab_h=None, z0=0.012, arc=360, lk=None, cap_r=None, seed=1, az=-6, aspect=None):
    lh = lab_h or 0.042; lab = band([(r + 0.0003, z0), (r + 0.0003, z0 + lh)], printed('lab', art, rough=0.45, fibre=0.25, crinkle=0.2, dirt=D_(0.4, 0.004, 0.35, '#5a4a30')), n=40 if arc == 360 else 26, arc=float(arc), k=1.4); p.add(lab); cr = cap_r or r * 0.93; z = H - 0.018; O = [(0, 0.0030), (r * 0.78, 0.0025), (r * 0.86, 0.0), (r * 0.96, 0.0010), (r, 0.0045), (r, H - 0.0225), (r * 0.985, H - 0.0205), (cr * 0.90, H - 0.0175), (cr * 0.90, H - 0.0030), (cr * 0.84, H - 0.0030), (cr * 0.84, H - 0.018)]
    if isinstance(shell, str): p.clear('body', lathe(O, look=cm(shell), n=36))
    else: p.add(lathe(O + [(r - 0.0014, H - 0.024), (r - 0.0014, 0.006), (0, 0.0044)], look=shell, n=36))
    p.part('lid', ribbed(cr, z, 0.0165, cap_), at=(0, 0, z), shift=T(0.2, 0, 0)); R0 = r - 0.0018; top = 0.0046 + (H - 0.026) * level; hi = join(pills(R0, 0.0046, top, one, n, seed) + [column(R0 - one.t * 1.3, 0.005, top - 0.001, one.core, 24, 3)]); low = column(R0, 0.0046, top + 0.0006, None, 30, 4); p.sculpt(hi, 0, 'liquid', at=(0, 0, 0.0046), shift=T(0.3, 0, 0), low=low, k=0.9); rr = random.Random(seed + 5); q = []
    for i in range(loose): o = one(i, rr); apply(o, T(r + 0.012 + 0.008 * i, -0.012 - 0.010 * (i % 2) + 0.004 * i, 0) @ R(0, 0, 40 + 63 * i)); apply(o, T(0, 0, -bounds(o)[0].z)); q.append(o)
    p.add(q); p.ship(512, hold='bottle', ao=0.015, cage=0.0025, centre=not loose, icon=dict(az=az, el=20)); return p


@item
def painkillers():
    p = Item('painkillers', 9); one = caplet(0.0165, 0.0034, look_of('capl', color='#dcd8ce', rough=0.42)); one.core = look_of('pcore', color='#8a8478', rough=0.9); pillbottle(p, LB.painkill(), L('plwhite'), L('plred'), one, r=0.0250, H=0.092, lab_h=0.0605, z0=0.0085, n=60, level=0.6)
@item
def antibiotics():
    p = Item('antibiotics', 9); one = caplet(0.0180, 0.0032, look_of('cred', color='#a3221c', rough=0.22), look_of('cyel', color='#d8a82c', rough=0.22)); one.core = look_of('pcore', color='#3a1408', rough=0.9); pillbottle(p, LB.rx(), 'it_amber', L('plwhite'), one, r=0.0180, H=0.078, arc=246, lab_h=0.0317, z0=0.0135, n=60, level=0.66, cap_r=0.0185, loose=2, seed=4)
@item
def vitamins():
    p = Item('vitamins', 9); one = tablet(0.0050, 0.0050, mk('vit', lambda g: dict(col=g.mix(g.ramp(nz(g, 900, 2), 0.60, 0.64), lin('#c8641c'), lin('#7a3408')), rough=0.5))); one.core = look_of('pcore', color='#5a2408', rough=0.9); pillbottle(p, LB.vits(), 'it_pet', L('plwhite') if False else look('plyel', color='#d8a41c', rough=0.34, dirt=D_(0.5, 0.003, 0.3, '#4a3020')), one, r=0.0270, H=0.098, lab_h=0.0580, z0=0.0115, arc=300, n=120, level=0.86)


@item
def splint():
    p = Item('splint', 7); wd = look('slat', scan='plywood', size=0.6, tint='#dcc49c', rough=0.85, dirt=D_(0.6, 0.006, 0.4, '#4a3622'), wear=dict(color='#cdb48c', rough=0.9, r=0.002, k=0.4)); r = random.Random(3)
    for i, (y, rz) in enumerate(((-0.016, 1.4), (0.017, -1.0))): o = bx((0.34, 0.027, 0.0055), (0, y, 0.0060 + 0.004 * i), wd, (0, 0, rz), b=0.0012, grain=0); wobble(o, 0.0012, 9, i); p.add(o)
    m = weave('strap', '#c9c0aa', scan='hessian_380', size=0.06, stain='#8a6a44', k=0.5)
    for x, tw, w in ((-0.105, 4, 0.034), (0.0, -3, 0.030), (0.108, 6, 0.036)):
        for lay in range(3):
            k = lay * 0.0011; off = (lay - 1) * 0.006
            def f(u, v, k=k, off=off, lay=lay, w=w): a = v * math.tau; cy_, sy = math.cos(a), math.sin(a); s = 5.0; ny = math.copysign(abs(cy_) ** (2 / s), cy_) * (0.0325 + k); nz_ = math.copysign(abs(sy) ** (2 / s), sy) * (0.0080 + k) + 0.0080; return (off + (u - .5) * w * (1 + 0.05 * math.sin(a * 2 + lay)) + 0.004 * math.sin(a + lay), ny, nz_ + 0.0006 * N3(u * 7, v * 12, lay))
            o = sheet(f, 3, 26, m, (w, 0.09)); p.add(apply(o, T(x, 0, 0) @ R(0, 0, tw + (lay - 1) * 5)))
        kn = [apply(chunk(0.0075, 0.0055, 0.0045, m, 3, 3, 0.8, 0.2), T(x, -0.004, 0.0195) @ R(0, 0, tw))]
        for sg in (1, -1): kn.append(apply(sheet(lambda u, v, sg=sg: (sg * (0.004 + v * 0.040), (u - .5) * 0.011 * (0.5 + 0.8 * v) + 0.010 * v * v * sg, 0.0195 + 0.003 * math.sin(v * 3) - 0.0035 * v), 4, 8, m, (0.011, 0.04)), T(x, -0.004, 0) @ R(0, 0, tw + 40 * sg)))
        p.add(kn)
    lo = bounds(*[o for q in p.parts.values() for o in q['low']])[0].z; p.ship(512, hold='long', ao=0.015, define=dict(two_sided=True), icon=dict(az=-32, el=40))


ST_ = lambda: look('surg', color='#c4c5c3', rough=0.20, metal=1.0, dirt=D_(0.45, 0.003, 0.2, '#2a241c'), wear=dict(color='#dadbd8', rough=0.15, metal=1, r=0.0006, k=0.3))


def scissorlike(L_, jaw, m, spread=9, w=0.0060, tip=0.30, lock=True):
    """needle holder: two crossed arms with finger rings, joined by a screw; lies flat along +y"""
    out = []; piv = L_ * 0.68
    for s in (1, -1):
        P = [(0.0, piv + jaw), (0.0004 * s, piv + jaw * 0.5), (0.0010 * s, piv), (0.0035 * s, piv - 0.018), (0.0075 * s, piv - 0.055), (0.0100 * s, 0.018)]; q = curve(P, 5); n = len(q); r = [0.0016 + 0.0014 * min(1, i / 8) if i < 10 else 0.0030 - 0.0010 * (i - 10) / (n - 10) for i in range(n)]; out.append(tube([(x, y, 0.0036 + 0.0011 * s) for x, y in q], r, m, 8, profile=[(math.cos(math.tau * k / 8), math.sin(math.tau * k / 8) * 0.75) for k in range(8)], up=(1, 0, 0))); out.append(tube([(0.0165 * s + 0.0095 * math.cos(t), 0.008 + 0.0125 * math.sin(t), 0.0036 + 0.0011 * s) for t in np.linspace(0, math.tau, 19)[:-1]], 0.0021, m, 7, closed=True))
        if lock: out.append(bx((0.0085, 0.0045, 0.0016), (0.0050 * s, 0.026, 0.0036 + 0.0008 * s), m, b=0))
    out.append(lathe([(0, 0.0072), (0.0022, 0.0072), (0.0030, 0.0062), (0.0030, 0.0006), (0, 0.0002)], (0, piv, 0), look=m, n=12)); return out


def tweezer(m, L_=0.092, w=0.0085, gap=0.0052):
    out = []
    for s in (1, -1):
        def f(u, v, s=s): y = v * L_; wd = w * (1 - 0.86 * max(0, v - 0.60) / 0.40) * (0.80 + 0.2 * min(1, v / 0.1)); z = s * (gap * math.sin(min(1, v / 0.72) * math.pi / 2) * (1 - max(0, v - 0.70) / 0.30 * 0.86) + 0.0006); return ((u - .5) * wd, y, z)
        out.append(sheet(f, 6, 30, m, (w, L_), 0.0011 * -s if False else 0.0011))
    out.append(bx((w * 0.82, 0.010, 0.0030), (0, 0.004, 0.0), m, b=0.0012)); return out


@item
def tweezers():
    p = Item('tweezers', 10); m = ST_(); t = tweezer(m, 0.095); gr = [bx((0.0062, 0.0007, 0.0004), (0, 0.040 + i * 0.0024, 0.0069 - i * 0.00004), L('dark'), b=0) for i in range(9)]; [apply(o, R(0, 0, 0)) for o in t]; g2 = []
    for o in t: apply(o, T(0, 0, 0.0065))
    p.add(t); lo = bounds(*t)[0].z; [apply(o, R(0, 0, -50) @ T(0, -0.047, -lo)) for o in t]; p.ship(256, hold='pinch', ao=0.01, define=dict(two_sided=True), icon=dict(az=-20, el=42))


@item
def suture_kit():
    p = Item('suture_kit', 7); st = L('steel'); tr = lathe([(0, 0.0012), (0.060, 0.0012), (0.066, 0.0), (0.070, 0.004), (0.076, 0.0155), (0.0800, 0.0175), (0.0805, 0.0168), (0.0802, 0.0186), (0.0755, 0.0170), (0.0690, 0.0052), (0.062, 0.0026), (0, 0.0024)], look=ST_(), n=44)
    for v in tr.data.vertices: k = 2.6; x, y = v.co.x, v.co.y; r = math.hypot(x, y); a = math.atan2(y, x); q = (abs(math.cos(a)) ** k + abs(math.sin(a)) ** k) ** (-1 / k); v.co.x, v.co.y = x * q * 1.30, y * q * 0.82
    cl = weave('drape', '#2f5f86', scan='cotton_jersey', size=0.10, k=0.3); dr = sheet(lambda u, v: ((u - .5) * 0.150, (v - .5) * 0.088, 0.0036 + 0.0018 * abs(noise.fractal(Vector((u * 6, v * 5, 1)), 1.0, 2.0, 3)) + 0.011 * max(0, abs(v - .5) - 0.40) * 10 * 0.6), 26, 16, cl, (0.15, 0.09)); m = ST_(); nh = scissorlike(0.128, 0.030, m); [apply(o, T(-0.030, -0.028, 0.0055) @ R(0, 0, -62) @ T(0, -0.050, 0)) for o in nh]; tw = tweezer(m, 0.098); [apply(o, T(-0.018, 0.018, 0.0125) @ R(0, 0, -74) @ T(0, -0.048, 0)) for o in tw]
    ndl = tube([(0.034 + 0.0095 * math.cos(t), -0.020 + 0.0095 * math.sin(t), 0.0072) for t in np.linspace(0.2, 3.5, 14)], [0.00055] * 12 + [0.0004, 0.0001], m, 6); th = tube(curve([(0.0433, -0.0181, 0.0072), (0.046, -0.008, 0.0074), (0.030, -0.002, 0.0074), (0.040, -0.030, 0.0076), (0.056, -0.026, 0.0074), (0.052, -0.006, 0.0074), (0.066, -0.004, 0.0072)], 5), 0.00035, look_of('nylon', color='#0e0e12', rough=0.3), 4)
    pk = [apply(flat_label(LB.suture(), 0.050, 0.0357, k=1.7, nx=8, ny=6, f=lambda u, v: ((u - .5) * 0.05, (v - .5) * 0.0357, 0.0010 + 0.0010 * noise.noise(Vector((u * 4, v * 4, 2))))), T(0.050, 0.020, 0.0078) @ R(0, 0, -12)), apply(flat_label(LB.suture(), 0.050, 0.0357, k=0.9, nx=4, ny=4), T(0.046, 0.014, 0.0070) @ R(0, 0, 9))]; p.add(tr, dr, nh, tw, ndl, th, pk); p.ship(512, hold='flat', ao=0.015, define=dict(two_sided=True), icon=dict(az=-24, el=48))


@item
def serum():
    p = Item('serum', 10); r = 0.0145; O = [(0, 0.0014), (r * 0.8, 0.0008), (r * 0.9, 0.0), (r, 0.0016), (r, 0.040), (r * 0.95, 0.0435), (0.0082, 0.0480), (0.0074, 0.0500), (0.0074, 0.0530), (0.0098, 0.0538), (0.0098, 0.0575), (0.0064, 0.0575), (0.0064, 0.050)]; lab = band([(r + 0.0002, 0.0085), (r + 0.0002, 0.0085 + 0.0235)], printed('lab', LB.serum_l(), rough=0.75, fibre=0.5, crinkle=0.2, dirt=D_(0.4, 0.003, 0.4, '#6a5a3a')), n=20, arc=180.0, k=1.9); p.add(lab); rub = look_of('stopper', color='#6a6e70', rough=0.8); al = look('crimp', color='#b4b6b8', rough=0.28, metal=1.0, dirt=D_(0.4, 0.002, 0.2))
    p.part('lid', lathe([(0.0066, 0.050), (0.0066, 0.0576), (0.0098, 0.0577), (0.0098, 0.0595), (0, 0.0595)], look=rub, n=22), lathe([(0.0092, 0.0530), (0.0103, 0.0534), (0.0103, 0.0594), (0.0094, 0.0602), (0.0050, 0.0602), (0.0048, 0.0597)], look=al, n=30), at=(0, 0, 0.0530), shift=T(0.1, 0, 0)); p.clear('body', lathe(O, look=cm('it_glass'), n=30)); q = r - 0.0011; p.clear('liquid', lathe([(0, 0.0024), (q * 0.86, 0.0024), (q, 0.0040), (q, 0.0345), (q - 0.0006, 0.0342), (0, 0.0340)], look=cm('it_serum'), n=28), at=(0, 0, 0.0024))
    # a syringe beside it
    pl = L('plwhite'); m = ST_(); sy = []; sy.append(lathe([(0.0056, 0.0), (0.0056, 0.0006), (0.0030, 0.0008), (0.0026, 0.0106), (0, 0.0106)], look=pl, n=14)); sy.append(cy(0.0016, 0.072, (0, 0, -0.024), pl, n=8, b=0)); sy.append(cy(0.0085, 0.0016, (0, 0, -0.060), pl, n=18, b=0)); sy.append(lathe([(0.0050, 0.0), (0.0114, -0.0001), (0.0114, 0.0014), (0.0058, 0.0016)], look=pl, n=18)); sy.append(cy(0.0046, 0.006, (0, 0, 0.018), look_of('plunge', color='#1a1a1a', rough=0.6), n=16, b=0.0008)); sy.append(lathe([(0.0022, 0.0585), (0.0030, 0.0590), (0.0026, 0.0660), (0.0008, 0.0680)], look=look_of('hub', color='#2f7a4a', rough=0.4), n=12)); sy.append(cy(0.0004, 0.026, (0, 0, 0.080), m, n=6, b=0)); mk_ = [bx((0.0002, 0.0030 if i % 5 else 0.0045, 0.0003), (0, 0, 0), L('dark'), b=0) for i in range(11)]
    for i, o in enumerate(mk_): apply(o, T(0, -0.0057, 0.020 + i * 0.0034) @ R(0, 0, 90))
    lay = T(0.033, 0.004, 0.0115) @ R(0, 0, 24) @ R(-90, 0, 0) @ T(0, 0, -0.012); [apply(o, lay) for o in sy + mk_]; p.add(sy, mk_); br = lathe([(0.0056, 0.0), (0.0056, 0.055), (0.0024, 0.0585)], look=cm('it_glass'), n=18); p.clear('body', apply(br, lay)); p.ship(512, hold='pinch', ao=0.01, icon=dict(az=-10, el=24))


@item
def poultice():
    p = Item('poultice', 8); m = weave('poulw', '#c9bd9c', scan='hessian_230', size=0.09, stain='#6a7a34', k=0.5); tw = look_of('twine2', color='#8f7448', rough=1.0)
    def f(a, t):
        z = -math.cos(math.pi * t); pl_ = 1 + (0.06 * math.sin(a * 11 + 1.5 * math.sin(a * 3)) + 0.04 * math.sin(a * 19 + 2)) * max(0, t - 0.35) * 1.5; return 0.038 * math.sin(math.pi * min(0.93, t)) ** 0.75 * pl_ * (1 + 0.06 * N3(math.cos(a), math.sin(a), 3)), 0.022 + z * 0.022 + (0.012 * max(0, t - 0.7) / 0.3) ** 1.0 * 1.0
    b = ball(f, m, 130, 70); ruff = sheet(lambda u, v: (lambda a, r_, z: (r_ * math.cos(a), r_ * math.sin(a), z))(u * math.tau, (0.0095 + 0.030 * v ** 1.4) * (1 + 0.20 * v * math.sin(u * math.tau * 9 + math.sin(u * 12)) + 0.05 * math.sin(u * math.tau * 19)), 0.046 + 0.022 * v - 0.014 * v ** 3 + 0.007 * v * math.sin(u * math.tau * 7 + 2) + (0.010 * v * max(0, math.cos(u * math.tau * 2 + 0.7)))), 160, 26, m, (0.12, 0.04)); hb = mk('sage', lambda g: dict(col=ramp3(g, nz(g, 200, 5), [(0.33, '#2c3c18'), (0.5, '#4f6a2c'), (0.66, '#7c8c4c')]), rough=0.7, h=nz(g, 500, 4)), bump=0.0008); r = random.Random(3)
    lv = [apply(leafy(lambda v, L_=r.uniform(0.018, 0.030): L_ if v is None else L_ * 0.22 * math.sin(math.pi * min(1, v * 0.95 + .05)), hb, bend=r.uniform(0.2, 1.0), cup=0.3, nu=4, nv=8, seed=i), T(0, 0, 0.054) @ R(r.uniform(35, 75), 0, i * 47)) for i in range(9)]; cord = [twine_round([(0.0112 * math.cos(t), 0.0112 * math.sin(t), z_ + 0.0006 * math.sin(t * 3)) for t in np.linspace(0, math.tau, 30)], 0.0014, tw) for z_ in (0.0440, 0.0465, 0.0490)] + [twine_round(curve([(0, -0.0115, 0.0465), (0.006, -0.020, 0.044), (0.014, -0.030, 0.030), (0.012, -0.0405, 0.014)], 8), 0.0014, tw), twine_round(curve([(0, -0.0115, 0.0465), (-0.008, -0.022, 0.046), (-0.012, -0.030, 0.034)], 8), 0.0014, tw)]
    p.sculpt(b, 900); p.sculpt(ruff, 800); p.add(lv, [thin(join(flat(c)), 260) for c in cord]); p.ship(512, hold='small', ao=0.015, cage=0.002, define=dict(two_sided=True), icon=dict(az=-18, el=30))


@item
def herbs():
    p = Item('herbs', 8); r = random.Random(6); pl = mk('plantain', lambda g: (lambda s: dict(col=g.mix(g.m('MULTIPLY', g.ramp(g.m('ABSOLUTE', g.m('SINE', g.m('MULTIPLY', s[0], 330))), 0.30, 0.10), 0.55), ramp3(g, nz(g, 70, 5), [(0.33, '#2a4418'), (0.5, '#4c6c2a'), (0.66, '#7c9444')]), lin('#a8b478')), rough=0.6, h=g.m('SUBTRACT', nz(g, 140, 4), g.ramp(g.m('ABSOLUTE', g.m('SINE', g.m('MULTIPLY', s[0], 330))), 0.4, 0.1))))(sep(g, g.coord('src'))), bump=0.0010); st = mk('hstem', lambda g: dict(col=ramp3(g, nz(g, 90, 4), [(0.33, '#5a6a30'), (0.66, '#93a058')]), rough=0.7)); fl = mk('yarrow', lambda g: dict(col=ramp3(g, nz(g, 300, 3), [(0.34, '#bcb8a4'), (0.5, '#dedac8'), (0.66, '#ece9dc')]), rough=0.8)); fe = mk('fern', lambda g: dict(col=ramp3(g, nz(g, 100, 4), [(0.33, '#33491f'), (0.66, '#67803a')]), rough=0.7)); parts = []
    for i in range(7):
        L_ = r.uniform(0.085, 0.125); w = L_ * 0.21; o = leafy(lambda v, L_=L_, w=w: L_ if v is None else max(0.0012, w * math.sin(math.pi * min(1, max(0, (v - 0.14) / 0.86)) ** 0.85) ** 0.9), pl, bend=r.uniform(-0.5, 0.7), cup=0.22, wave=0.05, nu=6, nv=12, seed=i, vein=0.15); parts.append(apply(o, T(r.uniform(-0.004, 0.004), 0.0, 0.004 + 0.0022 * i) @ R(r.uniform(2, 9), r.uniform(-24, 24), -46 + i * 14 + r.uniform(-4, 4)) @ T(0, 0.004, 0)))
    for i in range(6):
        a = -28 + i * 12 + r.uniform(-4, 4); L_ = r.uniform(0.150, 0.185); M = T(0, 0, 0.018 + 0.003 * (i % 3)) @ R(r.uniform(3, 8), 0, a); P = curve([(0, -0.040, 0), (0, 0, 0), (0.004 * math.sin(i), L_ * 0.5, 0.004), (0, L_, 0.006)], 5); parts.append(apply(tube(P, 0.0012, st, 4), M))
        for k in range(13):
            q = k / 13; ang = k * 2.4; rr = 0.021 * math.sqrt(q + 0.05); top = Vector((rr * math.cos(ang), L_ + 0.010 - rr * 0.35 + r.uniform(-0.001, 0.002), 0.006 + rr * math.sin(ang))); parts.append(apply(tube([(0, L_ - 0.012, 0.005), tuple(top)], 0.0004, st, 3, caps=False), M)); parts += [apply(ico(r.uniform(0.0020, 0.0031), 1, fl, (1, 0.62, 1)), M @ T(top.x + r.uniform(-.0025, .0025), top.y, top.z + r.uniform(-.0025, .0025))) for _ in range(2)]
        for k in range(5): y = 0.02 + k * 0.022; parts += [apply(leafy(lambda v: 0.026 if v is None else 0.0036 * math.sin(math.pi * v) * (1 + 0.6 * math.sin(v * 50)), fe, bend=0.5, cup=0.2, nu=2, nv=6, seed=k), M @ T(0.001, y, 0.002) @ R(18, 0, s_ * (52 + k * 5))) for s_ in ((1, -1) if k % 2 else (1,))]
    tw = look_of('twine2', color='#8f7448', rough=1.0); parts += [tube([(0.0105 * math.cos(t), -0.004 + y, 0.0145 + 0.0125 * math.sin(t)) for t in np.linspace(0, math.tau, 17)[:-1]], 0.0014, tw, 5, closed=True) for y in (0, 0.0028, 0.0056)]; lo = bounds(*parts)[0].z
    for o in parts: apply(o, T(0, 0, -lo)); deform(o, lambda v: Vector((v.x, v.y, v.z if v.z < 0.010 else 0.010 + (v.z - 0.010) * 0.8)))
    p.add(parts); p.ship(512, hold='small', ao=0.015, define=dict(two_sided=True), icon=dict(az=-30, el=54), budget=7000)


@item
def soap():
    p = Item('soap', 9)
    def fn(g):
        s = sep(g, g.coord()); c = ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 40, 5), 0.7), g.m('MULTIPLY', nz(g, 260, 3), 0.2)), [(0.30, '#3f6a4a'), (0.45, '#5f8f66'), (0.62, '#86b088')]); fl = g.ramp(nz(g, 420, 3, 0.6), 0.66, 0.70); c = g.mix(g.m('MULTIPLY', fl, 0.6), c, lin('#2f4a24')); cr = g.m('MULTIPLY', g.ramp(voro(g, 70, 'DISTANCE_TO_EDGE', warp(g, g.coord(), 60, 0.006)), 0.035, 0.0), g.ramp(nz(g, 30, 3), 0.48, 0.60)); c = g.mix(g.m('MULTIPLY', cr, 0.6), c, lin('#2a3a24')); return dict(col=c, rough=g.m('ADD', 0.22, g.m('MULTIPLY', nz(g, 60, 5), 0.35)), h=g.m('SUBTRACT', nz(g, 60, 4), g.m('MULTIPLY', cr, 1.2)))
    m = mk('soapm', fn, bump=0.0009, dirt=dict(color='#3a3a24', k=0.35, dist=0.006, haze=0.1)); im = Art_letters(); b = pillow((0.082, 0.052, 0.024), (0, 0, 0), m, puff=0.36, crease=0.0010, n=90, seed=2, power=5.0); W, H = im.size; px = np.asarray(im.convert('L'), float) / 255
    for v in b.data.vertices:
        x, y, z = v.co
        if z > 0.004: u, w = (x / 0.082 + 0.5), (0.5 - y / 0.052); v.co.z -= 0.0013 * px[min(H - 1, max(0, int(w * H))), min(W - 1, max(0, int(u * W)))]
        v.co.z -= 0.0040 * math.exp(-((x - 0.010) ** 2 / 0.0009 + (y + 0.004) ** 2 / 0.0004)) * (z > 0); v.co.x *= 1 - 0.05 * max(0, y / 0.026)
    apply(b, T(0.002, -0.004, 0.0150) @ R(3, 0, 9)); wr = flat_label(LB.soap_w(), 0.128, 0.091, k=1.0, nx=60, ny=44, f=lambda u, v: ((u - .5) * 0.128, (v - .5) * 0.091, 0.0006 + 0.0022 * abs(noise.fractal(Vector((u * 9, v * 7, 4)), 1.0, 2.0, 4)) + 0.020 * max(0, u - 0.80) * 3.2 + 0.016 * max(0, 0.16 - v) * 4 * (0.5 + u) + 0.018 * max(0, v - 0.84) * 4 * (1 - u))); apply(wr, R(0, 0, -7)); p.sculpt(b, 700, k=1.2); p.add(thin(wr, 700)); r = random.Random(4); sud = look_of('sud', color='#dfe6dc', rough=0.12); p.add([apply(ico(r.uniform(0.0006, 0.0017), 1, sud), T(0.010 + r.gauss(0, 0.012), -0.006 + r.gauss(0, 0.007), 0.0262)) for _ in range(0)]); p.ship(512, hold='small', ao=0.015, cage=0.0015, define=dict(two_sided=True), icon=dict(az=-24, el=44))


def Art_letters():
    a = LB.Art(820, 520, '#000000'); a.text(410, 210, 'TIMBER', 'slab', 150, '#ffffff', w=600); a.text(410, 350, 'CREEK', 'slab', 130, '#ffffff', w=500); return a.done().convert('RGB').filter(LB.ImageFilter.GaussianBlur(3))


@item
def plaster():
    p = Item('plaster', 9); lk = printed('box', LB.plaster_box(), rough=0.45, fibre=0.2, crinkle=0.15, dirt=D_(0.45, 0.004, 0.35, '#5a4a30'), wear=dict(color='#cfc4a8', rough=0.9, r=0.0009, k=0.5)); q = lambda x0, y0, x1, y1: (x0 / 1024, 1 - y1 / 620, x1 / 1024, 1 - y0 / 620); w, h, d = 0.098, 0.070, 0.0305; o = carton(w, d, h, lk, dict(front=q(0, 0, 560, 400), back=q(0, 0, 560, 400), right=q(566, 0, 740, 400), left=q(566, 0, 740, 400), top=q(0, 406, 560, 580), bottom=q(760, 20, 1010, 600)), b=0.0006); apply(o, T(0, 0.012, 0)); p.add(o)
    fab = mk('fabric', lambda g: (lambda s: dict(col=g.mix(g.ramp(voro(g, 1.0, vec=comb(g, g.m('MULTIPLY', s[0], 330), g.m('MULTIPLY', s[1], 330), 0), rnd=0.0), 0.24, 0.16), ramp3(g, nz(g, 200, 4), [(0.34, '#b07a50'), (0.66, '#cf9c70')]), lin('#7a4c2c')), rough=0.85, h=nz(g, 900, 3)))(sep(g, g.coord('src'))), bump=0.0003, dirt=D_(0.4, 0.002, 0.3)); pad = weave('pad', '#e4dfd2', scan='hessian_380', size=0.03, k=0.2, bump=0.0001)
    def strip(x, y, rz, face, L_=0.062, W=0.0185, curl=0.0):
        def f(u, v): t = abs(2 * v - 1) * L_ / 2; e = max(0, t - (L_ / 2 - W / 2)); wd = math.sqrt(max(0, (W / 2) ** 2 - e * e)) * 2; pd = 0.0011 * (1 / (1 + math.exp((abs(v - .5) * L_ - 0.0095) / 0.0008))); return ((u - .5) * wd, (v - .5) * L_, 0.0006 + pd * (0.4 if abs(u - .5) > 0.46 else 1) + curl * (abs(v - .5) * 2) ** 3)
        s = sheet(f, 8, 46, fab, (W, L_), 0.0004); out = [s]
        if face: out.append(bx((W * 0.98, 0.019, 0.0010), (0, 0, 0.0020), pad, b=0))
        return [apply(o_, T(x, y, 0) @ R(0, 0, rz)) for o_ in out]
    p.add(strip(-0.020, -0.022, 68, False, curl=0.002), strip(0.026, -0.024, 118, True, curl=0.004)); p.ship(512, hold='box', ao=0.015, define=dict(two_sided=True), icon=dict(az=-20, el=28))


@item
def burn_cream():
    p = Item('burn_cream', 8); L_, r = 0.128, 0.0170; lk = printed('lab', LB.burn(), rough=0.30, metal=0.0, crinkle=0.5, dirt=D_(0.4, 0.004, 0.3, '#4a4a48'), wear=dict(color='#b4b6b8', rough=0.35, metal=0.9, r=0.0008, k=0.35)); n, m = 60, 70; bm = bmesh.new(); uvl = bm.loops.layers.uv.new('src'); rows = []
    for i in range(m + 1):
        t = i / m; x = -L_ / 2 + t * L_; k = max(0, (t - 0.10) / 0.90); w = r + (math.pi * r / 2 - r) * k; hh = r * (1 - k ** 1.5) * 0.94 + 0.0009; row = []
        for j in range(n + 1):
            a = -math.pi / 2 - math.tau * j / n; dent = 0.0040 * math.exp(-((x - 0.024) / 0.013) ** 2) * max(0, math.sin(a)) ** 2 + 0.0016 * noise.fractal(Vector((x * 60, math.cos(a) * 2, math.sin(a))), 1.0, 2.0, 3) * (0.2 + k) * (1 - k ** 6); s = math.sin(a); c = math.cos(a); row.append(bm.verts.new((x, c * w, s * max(0.0009, hh - dent))))
        rows.append(row)
    for i in range(m):
        for j in range(n):
            f = bm.faces.new((rows[i][j], rows[i][j + 1], rows[i + 1][j + 1], rows[i + 1][j])); f.smooth = True
            for l, (u, v) in zip(f.loops, ((i, j), (i, j + 1), (i + 1, j + 1), (i + 1, j))): l[uvl].uv = (u / m * 0.94, v / n)
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces); o = new_obj('tube', bm, lk); fold = [bx((0.0090, math.pi * r - 0.001, 0.0026), (L_ / 2 - 0.002, 0, 0.0004), look('talu', color='#c4c6c6', rough=0.32, metal=0.9, dirt=D_(0.4, 0.003, 0.3)), b=0.0008)] + [bx((0.0003, math.pi * r - 0.001, 0.0003), (L_ / 2 - 0.005 + i * 0.0014, 0, 0.0018), L('dark'), b=0) for i in range(5)]; cap_ = L('plwhite'); nk = lathe([(r * 0.98, 0), (r * 0.90, 0.0030), (0.0070, 0.0065), (0.0056, 0.0070), (0.0056, 0.0135), (0.0026, 0.0135), (0.0024, 0.004)], look=cap_, n=26, rot=(0, -90, 0)); apply(nk, T(-L_ / 2 + 0.0005, 0, 0))
    lid = [lathe([(0.0088, 0), (0.0082, 0.0145), (0.0074, 0.0155), (0, 0.0155)], look=look_of('bcap', color='#1b6d8c', rough=0.34, dirt=D_(0.5, 0.002, 0.3)), n=26)] + [apply(bx((0.0008, 0.0008, 0.0125), (0, 0, 0), bpy.data.materials['bcap'], b=0), R(0, 0, i * 15) @ T(0, -0.0086, 0.0070)) for i in range(24)]; [apply(q, T(-L_ / 2 - 0.0064, 0, 0) @ R(0, -90, 0)) for q in lid]; lo = -r * 0.94 - 0.0009; up = T(0, 0, -lo); [apply(q, up) for q in [o, nk] + fold + lid]; deform(o, lambda v: Vector((v.x, v.y, max(0.0002, v.z)))); tilt = R(0, 0, 0); p.sculpt(o, 900, k=1.3); p.add(nk, fold); p.part('lid', lid, at=(-L_ / 2 - 0.0064, 0, r * 0.94 + 0.0009), shift=T(0, 0, 0.1)); p.ship(512, hold='flat', ao=0.012, cage=0.002, icon=dict(az=-24, el=66))


@item
def toilet_paper():
    p = Item('toilet_paper', 7); m = mk('tissue', lambda g: (lambda s: dict(col=ramp3(g, nz(g, 60, 5), [(0.34, '#cfcbc0'), (0.66, '#e6e3da')]), rough=1.0, h=g.m('ADD', g.m('MULTIPLY', g.m('ADD', g.m('SINE', g.m('MULTIPLY', g.m('ADD', s[0], s[1]), 1050)), g.m('SINE', g.m('MULTIPLY', g.m('SUBTRACT', s[0], s[1]), 1050))), 0.35), g.m('MULTIPLY', nz(g, 700, 3), 0.4))))(sep(g, g.coord('src'))), bump=0.0006, dirt=dict(color='#8a7a5a', k=0.35, dist=0.012, haze=0.3)); edge = mk('tissuee', lambda g: (lambda s: dict(col=g.mix(g.ramp(g.m('SINE', g.m('MULTIPLY', g.m('SQRT', g.m('ADD', g.m('MULTIPLY', s[0], s[0]), g.m('MULTIPLY', s[1], s[1]))), 5200)), -0.3, 0.6), lin('#a9a498'), lin('#dedace')), rough=1.0, h=g.m('SINE', g.m('MULTIPLY', g.m('SQRT', g.m('ADD', g.m('MULTIPLY', s[0], s[0]), g.m('MULTIPLY', s[1], s[1]))), 5200))))(sep(g, g.coord())), bump=0.0005, dirt=dict(color='#8a7a5a', k=0.5, dist=0.008, haze=0.35)); cd = look_of('core', color='#94795a', rough=0.95, dirt=D_(0.6, 0.004, 0.3)); r, H, c = 0.052, 0.100, 0.0205
    side = lathe([(r - 0.0012, 0.0006), (r, 0.003), (r, H * 0.5), (r, H - 0.003), (r - 0.0012, H - 0.0006)], look=m, n=52); ends = [lathe([(c, 0.0), (r - 0.0012, 0.0006)], look=edge, n=52), lathe([(r - 0.0012, H - 0.0006), (r - 0.012, H + 0.0006), (c + 0.004, H - 0.0010), (c, H - 0.0024)], look=edge, n=52)]; core = lathe([(c, 0.0), (c, H - 0.0014), (c - 0.0011, H - 0.0014), (c - 0.0011, 0.0)], look=cd, n=30)
    ta = math.radians(-128); L_ = 0.092
    def f(u, v):                                                                      # the loose end hangs down and lies out on the table
        s = v * L_; z = (u - .5) * (H - 0.002) + H / 2; a = ta - 0.5 + min(1, s / 0.035) * 0.5; return ((r + 0.0006) * math.cos(a) - max(0, s - 0.035) * math.sin(a) + 0.004 * math.sin(max(0, s - .035) * 60) * math.cos(a), (r + 0.0006) * math.sin(a) + max(0, s - 0.035) * math.cos(a) * 0.985 + 0.004 * math.sin(max(0, s - 0.035) * 60) * math.sin(a), z + 0.0015 * N3(v * 4, u * 3, 1) + (0.0012 * N3(u * 60, 3) if v > 0.98 else 0))
    tail = sheet(f, 18, 24, m, (H, L_)); p.add(side, ends, core, tail); p.ship(512, hold='small', ao=0.02, define=dict(two_sided=True), icon=dict(az=10, el=30))


@item
def sewing_kit():
    p = Item('sewing_kit', 8); W, D, H = 0.112, 0.078, 0.026; tin = look('stin', color='#7a2430', rough=0.38, wear=dict(color='#a8a6a0', rough=0.35, metal=0.9, r=0.0014, k=0.5, spots=0.04), dirt=D_(0.5, 0.005, 0.35), rust=dict(k=0.10, scale=20)); inn = look('stini', color='#b0a890', rough=0.4, metal=0.7, dirt=D_(0.6, 0.006, 0.35), rust=dict(k=0.08, scale=20))
    def shell(z0, z1, w, d, t=0.0012, rad=0.012, look1=tin, look2=inn):
        ol = [(sx * (w / 2 - rad) + rad * math.cos(a), sy * (d / 2 - rad) + rad * math.sin(a)) for sx, sy, a0 in ((1, 1, 0), (-1, 1, 90), (-1, -1, 180), (1, -1, 270)) for a in np.radians(np.linspace(a0, a0 + 90, 6))]; q = lambda k, z: [((x - math.copysign(k, x)) if abs(x) > k else x, (y - math.copysign(k, y)) if abs(y) > k else y, z) for x, y in ol]; bm = bmesh.new(); rows = [[bm.verts.new(c) for c in q(k, z)] for k, z in ((0.0015, z0), (0, z0 + 0.0015), (0, z1), (t, z1), (t, z0 + 0.0016), (t + 0.001, z0 + 0.0012))]; n = len(ol)
        for i in range(len(rows) - 1):
            for k in range(n): f = bm.faces.new((rows[i][k], rows[i][(k + 1) % n], rows[i + 1][(k + 1) % n], rows[i + 1][k])); f.smooth = True; f.material_index = 1 if i >= 3 else 0
        bm.faces.new(rows[0][::-1]); bm.faces.new(rows[-1]).material_index = 1; bmesh.ops.recalc_face_normals(bm, faces=bm.faces); o = new_obj('shell', bm, look1); o.data.materials.append(look2); box_uv(o, 1); return smooth(o, 40)
    p.add(shell(0, H, W, D)); ld = shell(0, 0.0125, W + 0.0030, D + 0.0030); rose = []; gd = look_of('gold', color='#c79a3a', rough=0.4, dirt=D_(0.4, 0.002, 0.3))
    rose.append(tube([(0.036 * math.cos(t) * (1.18), 0.023 * math.sin(t), 0) for t in np.linspace(0, math.tau, 41)[:-1]], 0.0005, gd, 4, closed=True)); [rose.append(tube([(x + r_ * math.cos(t), y + r_ * math.sin(t) * (1 if k else 1), 0) for t in np.linspace(0, math.tau, 15)[:-1]], 0.0005, gd, 4, closed=True)) for k, (x, y, r_) in enumerate(((0, 0, 0.005), (0.0085, 0, 0.0045), (-0.0085, 0, 0.0045), (0.0042, 0.0075, 0.0045), (-0.0042, 0.0075, 0.0045), (0.0042, -0.0075, 0.0045), (-0.0042, -0.0075, 0.0045)))]
    for o in rose: apply(o, T(0, 0, -0.0001)); ld_all = [ld] + rose
    hx = (0, D / 2 + 0.0015, H - 0.001); [apply(o, T(0, D / 2 + 0.0015, H - 0.001) @ R(-108, 0, 0) @ T(0, -(D / 2 + 0.0015), 0.0125) @ R(0, 180, 0)) for o in ld_all]; p.part('lid', ld_all, at=hx)
    cols = ('#a3241c', '#1f3f7a', '#d8a82c', '#2f6a35', '#dcd8cc', '#1c1b1a'); wd = look('spool', color='#b89464', rough=0.6, dirt=D_(0.5, 0.003, 0.3))
    for i, c in enumerate(cols):
        x, y = -0.042 + (i % 3) * 0.0205, 0.018 - (i // 3) * 0.0215; th = mk(f'th{i}', lambda g, c=c: (lambda s: dict(col=g.mix(g.ramp(g.m('SINE', g.m('MULTIPLY', s[2], math.tau / 0.0007)), -0.6, 0.5), [q * 0.5 for q in lin(c)], lin(c)), rough=0.55, h=g.m('SINE', g.m('MULTIPLY', s[2], math.tau / 0.0007))))(sep(g, g.coord())), bump=0.0003); s = [lathe([(0, 0), (0.0088, 0), (0.0088, 0.0022), (0.0060, 0.0036)], look=wd, n=20), lathe([(0.0070 - 0.0004 * (i % 2), 0.0034), (0.0080, 0.0060), (0.0081, 0.0170), (0.0070, 0.0196)], look=th, n=22), lathe([(0.0060, 0.0194), (0.0088, 0.0208), (0.0088, 0.0230), (0.0028, 0.0230), (0.0028, 0.018), (0, 0.018)], look=wd, n=20)]; p.add([apply(o, T(x, y, 0.0014)) for o in s])
    st = ST_(); thm = lathe([(0.0092, 0), (0.0094, 0.0008), (0.0088, 0.0012), (0.0072, 0.0150), (0.0050, 0.0185), (0, 0.0195)], look=mk('thimble', lambda g: dict(col='#b4b2ac', rough=0.3, metal=1.0, h=g.m('MULTIPLY', g.ramp(voro(g, 720, rnd=0.2), 0.42, 0.25), -1)), bump=0.0005, dirt=dict(color='#2a241c', k=0.6, dist=0.002, haze=0.2)), n=24); apply(thm, T(0.034, -0.021, 0.0014)); cdm = look_of('ncard', color='#d8cba8', rough=0.9, dirt=D_(0.4, 0.003, 0.4)); card = apply(bx((0.036, 0.030, 0.0008), (0, 0, 0), cdm, b=0), T(0.034, 0.014, 0.0125) @ R(14, -6, 8)); nd = [apply(tube([(0, -0.016, 0), (0, 0.014, 0), (0, 0.017, 0)], [0.0006, 0.0005, 0.0001], st, 5), T(0.034, 0.014, 0.0135) @ R(14, -6, 8) @ T(-0.012 + i * 0.006, 0, 0)) for i in range(5)]
    def button(x, y, z, r_, c, rx=0): bt = look_of('btn' + c[1:], color=c, rough=0.3); o = lathe([(0, 0.0012), (r_ * 0.7, 0.0010), (r_ * 0.8, 0.0020), (r_, 0.0014), (r_, 0.0002), (0, 0)], look=bt, n=18); return [apply(q, T(x, y, z) @ R(rx, 8, 0)) for q in [o] + [cy(r_ * 0.12, 0.0004, (math.cos(a) * r_ * 0.28, math.sin(a) * r_ * 0.28, 0.0013), L('dark'), n=6, b=0) for a in (0.8, 2.4, 3.9, 5.5)]]
    p.add(thm, card, nd, button(0.014, -0.025, 0.0016, 0.0065, '#5a3a24', 10), button(0.022, -0.012, 0.0016, 0.0055, '#cfc8b4', -8), button(0.049, -0.008, 0.0016, 0.0048, '#1f3a5a', 12)); p.ship(512, hold='box', ao=0.012, icon=dict(az=-24, el=40), budget=6000)


@item
def can_opener():
    p = Item('can_opener', 8); st = ST_(); red = look('gripr', color='#8a1c16', rough=0.42, dirt=D_(0.6, 0.003, 0.35), wear=dict(color='#b4584a', rough=0.6, r=0.0014, k=0.35)); L_ = 0.155
    for s in (1, -1):                                                                 # two bars, dipped handles, crossing at the rivet
        P = curve([(-0.004 * s, 0.030, 0), (0.0, 0.0, 0), (0.006 * s, -0.030, 0), (0.0125 * s, -0.070, 0), (0.013 * s, -0.120, 0)], 6); pr = [(math.cos(math.tau * k / 12) * 1.0, math.sin(math.tau * k / 12) * 0.40) for k in range(12)]; z = 0.0095 + 0.0014 * s; p.add(tube([(x, y, z) for x, y, _ in P], 0.0056, st, profile=pr, up=(1, 0, 0))); Q = P[9:]; m = len(Q); p.add(tube([(x, y, z) for x, y, _ in Q], [0.0066 + 0.0022 * math.sin(math.pi * min(1, i / (m - 1) * 0.9 + 0.1)) for i in range(m)], red, profile=[(math.cos(math.tau * k / 14) * 1.0, math.sin(math.tau * k / 14) * 0.62) for k in range(14)], up=(1, 0, 0)))
    p.add(lathe([(0, 0.0165), (0.0030, 0.0162), (0.0046, 0.0145), (0.0046, 0.0040), (0, 0.0030)], look=st, n=16)); whl = [bx((0.0010, 0.0022, 0.0030), (0, 0, 0), st, b=0) for _ in range(24)]; [apply(o, T(0.0065, 0.024, 0.0050) @ R(0, 0, i * 15) @ T(0, 0.0072, 0)) for i, o in enumerate(whl)]; p.add(cy(0.0070, 0.0032, (0.0065, 0.024, 0.0050), st, n=24, b=0.0004), whl, cy(0.0028, 0.016, (0.0065, 0.024, 0.0100), st, n=12, b=0.0004)); cut_ = lathe([(0, 0.0006), (0.0080, 0.0006), (0.0098, 0.0), (0.0080, -0.0008), (0, -0.0008)], look=st, n=26); p.add(apply(cut_, T(-0.0085, 0.026, 0.0062) @ R(0, 14, 0)), cy(0.0022, 0.008, (-0.0085, 0.026, 0.0080), st, n=10, b=0.0004))
    key = plate([(x, z) for x, z in [(0.026 * math.copysign(abs(math.cos(t)) ** 0.9, math.cos(t)) * (0.55 + 0.45 * abs(math.cos(t))), 0.0085 * math.copysign(abs(math.sin(t)) ** 0.9, math.sin(t)) * (0.55 + 0.75 * abs(math.cos(t)) ** 2)) for t in np.linspace(0, math.tau, 41)[:-1]]], 0.0026, st, b=0.0008, seg=1, rot=(90, 0, 0), holes=[[(sx * 0.0175 + 0.0036 * math.cos(t), 0.0036 * math.sin(t)) for t in np.linspace(0, math.tau, 13)[:-1]] for sx in (1, -1)]); p.add(apply(key, T(0.0065, 0.024, 0.0192) @ R(0, 0, 24))); al = p.parts['body']['low']; lo = bounds(*al)[0].z; [apply(o, R(0, 0, -34) @ T(0, 0.045, -lo)) for o in al]; p.ship(512, hold='small', ao=0.012, icon=dict(az=-8, el=52))


if __name__ == '__main__': go()
