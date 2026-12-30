"""Cans, bottles, jars, cartons and bags of food and drink, with printed labels, things inside them and lids that come off."""
from contents import *
import labels1 as LB

LIB['tin'] = dict(color='#bdbcb6', rough=0.28, metal=1.0, dirt=D_(0.45, 0.003, 0.10), wear=dict(color='#d2d0ca', rough=0.22, metal=1, r=0.0008, k=0.3), rust=dict(k=0.015, scale=14))
LIB['plred'] = dict(color='#9c2118', rough=0.34, dirt=D_(0.5, 0.003, 0.3, '#4a3020'), wear=dict(color='#b8584a', rough=0.5, r=0.0008, k=0.3)); LIB['plwhite'] = dict(color='#d4d2ca', rough=0.36, dirt=D_(0.5, 0.003, 0.3, '#6a5a44')); LIB['plblue'] = dict(color='#1f4a86', rough=0.34, dirt=D_(0.5, 0.003, 0.3, '#3a3020')); LIB['plblack'] = dict(color='#1a1918', rough=0.36, dirt=D_(0.5, 0.003, 0.35, '#5a5040'), wear=dict(color='#4a4844', rough=0.5, r=0.0008, k=0.3)); LIB['plbrown'] = dict(color='#3a2015', rough=0.32, dirt=D_(0.5, 0.003, 0.3, '#5a4a3a'))


def dented(objs, *ds):
    """press dents into several shells at once: (point, inward direction, depth, radius)"""
    for o in objs:
        realize(o)
        for v in o.data.vertices:
            for at, d, k, r in ds: v.co += Vector(d).normalized() * k * math.exp(-((v.co - Vector(at)).length / r) ** 2)
        o.data.update()
    return objs


def stamp(text, r=0.034):
    """a steel lid: turned lines and an ink-jet date"""
    p = os.path.join(ART, f'lid_{abs(hash(text)) % 99999}.png'); a = LB.Art(300, 300, '#9c9b96'); rr = random.Random(5)
    for i in range(150, 2, -2): v = rr.randint(146, 164); a.ell(150, 150, i, i, None, (v, v, v - 4), 2)
    for i, t in enumerate(text.split('|')): a.text(150, 128 + i * 30, t, 'type', 25, '#1c1c22d0', rot=rr.uniform(-4, 4))
    LB.finish(a.done(), '', scuff=0.4, stain=0.15, fade=0.0, path=p); return p


def lid_disc(r, z, text, rings=(0.62, 0.90)):
    pr = [(0, z)]
    for q in rings: pr += [(r * q - 0.0009, z), (r * q, z - 0.0007), (r * q + 0.0009, z)]
    pr += [(r - 0.001, z), (r, z + 0.0004), (r, z - 0.0003), (0, z - 0.0009)]; o = lathe(pr, look=printed('lidm' + text, stamp(text), rough=0.30, metal=1.0, dirt=D_(0.5, 0.002, 0.35)), n=36); uv = o.data.uv_layers['src'].data
    for l in o.data.loops: c = o.data.vertices[l.vertex_index].co; uv[l.index].uv = (c.x / r / 2 + 0.5, c.y / r / 2 + 0.5)
    return o


def can(id, art, fill, r=0.0365, h=0.110, level=0.012, date='BEST BY|JUN 24 2026', residue='#7a2a10', dents=(), wall='#b9ad8c', n=40, target=750, icon=None, ribs=0):
    p = Item(id, 9); s = L('tin'); ins = look('tinin', color=wall, rough=0.34, metal=0.85, dirt=dict(color=residue, k=0.8, dist=0.02, haze=0.75, rough=0.25), rust=dict(k=0.0, scale=20)); e = r - 0.0015; a = art()
    foot = lathe([(0, 0.0024), (e - 0.005, 0.0024), (e - 0.0022, 0.0005), (e - 0.0004, 0), (e + 0.0012, 0.0006), (e + 0.0014, 0.0022), (e + 0.0004, 0.0036), (e + 0.0002, 0.0085)], look=s, n=n); top = lathe([(e + 0.0002, h - 0.0085), (e + 0.0004, h - 0.0036), (e + 0.0014, h - 0.0022), (e + 0.0012, h - 0.0006), (e - 0.0002, h), (e - 0.0012, h - 0.0008), (e - 0.0014, h - 0.0042)], look=s, n=n)
    zs = [0.0080, h - 0.0080] if not dents else list(np.linspace(0.0080, h - 0.0080, 12)); pr = [(e + 0.0004 - (0.0007 if ribs and i % 2 else 0), z) for i, z in enumerate(zs)]
    lab = band(pr, printed('lab', a, under=('#8e8d88', 0.35, 1.0), rough=0.48, fibre=0.3, crinkle=0.25, dirt=D_(0.5, 0.004, 0.35, '#3a2f20')), n=n, k=1.35); inn = lathe([(e - 0.0014, h - 0.0042), (e - 0.0010, h - 0.0085)] + [(e - 0.0010, z) for z in (np.linspace(h - 0.014, 0.010, 11) if dents else [])] + [(e - 0.0010, 0.0045), (e - 0.003, 0.0032), (0, 0.0032)], look=ins, n=n)
    dented([foot, lab, top], *dents); dented([inn], *[(a_, d_, k_ * 1.12 + 0.0004, r_ * 1.05) for a_, d_, k_, r_ in dents]); inn['boost'] = 0.7; foot['boost'] = 0.8; p.add(lab, foot, top, inn); z = h - 0.0036; ld = lid_disc(e - 0.0016, z, date); p.part('lid', ld, at=(0, e - 0.0016, z), shift=T(0, 0, 0.4)); hi = fill(e - 0.0014); zl = h - level; apply(hi, T(0, 0, zl)); top_ = h - 0.0062; deform(hi, lambda v: Vector((v.x, v.y, v.z if v.z < top_ - 0.002 else top_ - 0.002 * math.exp(-(v.z - top_ + 0.002) / 0.002)))); lo = cap(hi, e - 0.0014, target, nr=16, na=40, z0=zl - 0.003, edge=0.002); p.sculpt(hi, 0, 'liquid', at=(0, 0, 0.0034), shift=T(0, 0, 0.25), low=lo)
    p.ship(512, hold='can', ao=0.02, cage=0.005, icon=icon or dict(az=-6, el=20)); return p


D1 = [((0.030, -0.018, 0.034), (-1, 0.5, 0.1), 0.0042, 0.013)]; D2 = [((-0.033, -0.014, 0.085), (1, 0.4, -0.2), 0.0036, 0.011), ((0.02, 0.03, 0.05), (-0.6, -1, 0), 0.004, 0.015)]


@item
def canned_beans(): can('canned_beans', LB.beans, c_beans, dents=D1)
@item
def canned_soup(): can('canned_soup', LB.soup, c_soup, residue='#a87a2c', r=0.0335, h=0.102, date='BEST BY|FEB 02 2027')
@item
def canned_corn(): can('canned_corn', LB.corn_can, c_corn, residue='#a8842c', dents=D2, date='BEST BY|SEP 11 2026')
@item
def canned_peaches(): can('canned_peaches', LB.peach_can, c_peach, residue='#b8781c', level=0.016, date='BEST BY|JAN 30 2028')
@item
def dog_food(): can('dog_food', LB.dogfood, c_dog, r=0.0375, h=0.098, residue='#4a2814', dents=[((-0.034, -0.018, 0.022), (1, 0.5, 0.2), 0.004, 0.012)], date='BEST BY|OCT 08 2025')
@item
def canned_tuna(): can('canned_tuna', LB.tuna, c_tuna, r=0.0425, h=0.036, level=0.0105, residue='#9a7a58', date='BEST BY|DEC 19 2028', icon=dict(az=-6, el=34))


# ------------------------------------------------------------------ bottles
PET = [(0.0, 0.004), (0.012, 0.0035), (0.020, 0.0004), (0.027, 0.0), (0.0318, 0.004), (0.0325, 0.010), (0.0325, 0.018), (0.0306, 0.021), (0.0325, 0.024), (0.0325, 0.036), (0.0306, 0.039), (0.0325, 0.042), (0.0325, 0.056), *[(0.0314, z) for z in np.linspace(0.058, 0.106, 6)], (0.0325, 0.108), (0.0325, 0.118), (0.0304, 0.121), (0.0324, 0.124), (0.0318, 0.142), (0.0270, 0.162), (0.0190, 0.178), (0.0140, 0.187), (0.0132, 0.190), (0.0165, 0.1905), (0.0165, 0.1925), (0.0128, 0.193), (0.0128, 0.204)]


def pet_cap(look_, z=0.1935, n=30):
    o = lathe([(0.0150, z), (0.0150, z + 0.0025), (0.0147, z + 0.003), (0.0147, z + 0.0128), (0.0138, z + 0.0142), (0, z + 0.0144)], look=look_, n=n); q = [apply(bx((0.0006, 0.0010, 0.0098), (0, 0, 0), look_, b=0), R(0, 0, i * 360 / 30) @ T(0, -0.0149, z + 0.0080)) for i in range(30)]; return [o, q, lathe([(0.0136, z + 0.0132), (0.0136, z), (0.0147, z)], look=look_, n=n)]


def water_shell(p, crush=0.0, seed=1):
    sh = lathe(PET, look=cm('it_pet'), n=36)
    if crush: squash(sh, crush, seed)
    return sh


def squash(o, k, seed=1):
    def f(v): a = math.atan2(v.y, v.x); t = max(0, math.sin(max(0, min(1, v.z / 0.175)) * math.pi)); q = 1 + k * t * (0.7 * N3(math.cos(a) * 1.3 + seed, math.sin(a) * 1.3, v.z * 26) - 0.35 * max(0, math.cos(a - 0.9)) ** 3 * math.exp(-((v.z - 0.105) / 0.03) ** 2)); return Vector((v.x * q, v.y * q, v.z))
    return deform(o, f)


def bottle_item(id, liquid=None, crush=0.0, cap_='plwhite', scuffed=False, icon=None):
    p = Item(id, 9); lab = band([(0.03175, z) for z in (np.linspace(0.058, 0.106, 6) if crush else (0.0585, 0.1055))], printed('lab', LB.water(), rough=0.34, crinkle=0.35, tint='#b9ab90' if scuffed else None, dirt=D_(0.75 if scuffed else 0.35, 0.01, 0.5, '#4a3a22')), n=36, k=1.3); sh = water_shell(p, crush)
    if crush: squash(lab, crush)
    [setattr(v, 'co', Vector((v.co.x * 1.008, v.co.y * 1.008, v.co.z))) for v in lab.data.vertices] if crush else None; p.add(lab); p.part('lid', pet_cap(L(cap_)), at=(0, 0, 0.1935), shift=T(0.2, 0, 0)); p.clear('body', sh)
    if liquid:
        q = [(r_ - 0.0010, z + (0.0012 if z < 0.005 else 0)) for r_, z in PET if 0 < r_ and z <= 0.142]; q = [(0, q[0][1])] + q + [(0.0262, 0.1600), (0.0205, 0.1720), (0.0204, 0.1722), (0.0, 0.1720)]; lq = lathe(q, look=cm(liquid), n=36); p.clear('liquid', lq, at=(0, 0, 0.0045))
    p.ship(512, hold='bottle', ao=0.02, icon=icon or dict(az=-5, el=12)); return p


@item
def water_bottle(): bottle_item('water_bottle', 'it_water')
@item
def dirty_water(): bottle_item('dirty_water', 'it_murk', scuffed=True, crush=0.05)
@item
def empty_bottle(): bottle_item('empty_bottle', None, crush=0.16, cap_='plblue', icon=dict(az=-5, el=12, turn=(0, 48, 0)))


@item
def soda():
    p = Item('soda', 9); r = 0.0331; al = look('alu_', color='#b4b5b4', rough=0.26, metal=1.0, dirt=D_(0.4, 0.003, 0.25)); lab = band([(0.0262, 0.0072), (0.0315, 0.0125), (r, 0.0165)] + [(r, z) for z in np.linspace(0.024, 0.097, 9)] + [(0.0322, 0.1035), (0.0292, 0.1110), (0.0272, 0.1150)], printed('lab', LB.soda(), rough=0.26, metal=0.55, gloss_noise=0.08, dirt=D_(0.35, 0.003, 0.25, '#2a1a14')), n=40, k=1.35)
    foot = lathe([(0, 0.0085), (0.014, 0.0070), (0.0225, 0.0015), (0.0240, 0), (0.0252, 0.0012), (0.0262, 0.0072)], look=al, n=40); rim = lathe([(0.0272, 0.1150), (0.0268, 0.1175), (0.0278, 0.1195), (0.0278, 0.1212), (0.0268, 0.1220), (0.0258, 0.1212), (0.0254, 0.1165), (0.0246, 0.1150), (0.0238, 0.1158)], look=al, n=40)
    # the top plate with the mouth cut out of it, and what closes it
    mouth = [(0.0092 * math.cos(t) , -0.0125 + 0.0072 * math.sin(t)) for t in np.linspace(0, math.tau, 25)[:-1]]; bm = bmesh.new(); outer = [bm.verts.new((0.0238 * math.cos(t), 0.0238 * math.sin(t), 0.1158)) for t in np.linspace(0, math.tau, 41)[:-1]]; inner = [bm.verts.new((x, y, 0.1156)) for x, y in mouth]
    ed = [bm.edges.new((q[i], q[(i + 1) % len(q)])) for q in (outer, inner) for i in range(len(q))]; bmesh.ops.triangle_fill(bm, use_beauty=True, use_dissolve=False, edges=ed); bmesh.ops.recalc_face_normals(bm, faces=bm.faces); plate_ = new_obj('top', bm, al)
    if plate_.data.polygons[0].normal.z < 0: plate_.data.flip_normals()
    box_uv(plate_, 1); inn = lathe([(0.0238, 0.1155), (0.0262, 0.1130), (0.0318, 0.1020), *[(0.0326, z) for z in np.linspace(0.097, 0.024, 9)], (0.0318, 0.018), (0.024, 0.0085), (0, 0.0095)], look=look('sodain', color='#8a7a60', rough=0.4, metal=0.6), n=24); dented([lab], ((-0.028, -0.018, 0.045), (1, 0.6, 0), 0.0048, 0.013)); dented([inn], ((-0.028, -0.018, 0.045), (1, 0.6, 0), 0.0056, 0.0138)); inn['boost'] = 0.4; p.add(lab, foot, rim, plate_, inn)
    tear = plate([(x * 0.985, y * 0.985 - 0.0002) for x, y in mouth], 0.0006, al, b=0, rot=(-90, 0, 0)); apply(tear, S(1, -1, 1) if (bounds(tear)[0].y + bounds(tear)[1].y) > 0 else Matrix()); apply(tear, T(0, 0, 0.1154)); ring = [(0.0066 * math.copysign(abs(math.cos(t)) ** 0.8, math.cos(t)), 0.0085 + 0.0072 * math.copysign(abs(math.sin(t)) ** 0.8, math.sin(t))) for t in np.linspace(0, math.tau, 21)[:-1]]
    tab = plate([(0.0080 * math.copysign(abs(math.cos(t)) ** 0.75, math.cos(t)), 0.0035 + 0.0125 * math.copysign(abs(math.sin(t)) ** 0.7, math.sin(t))) for t in np.linspace(0, math.tau, 29)[:-1]], 0.0011, al, b=0.0004, seg=1, rot=(90, 0, 0), holes=[[(0.0052 * math.cos(t), 0.0095 + 0.0042 * math.sin(t)) for t in np.linspace(0, math.tau, 15)[:-1]]]); lo, hi = bounds(tab)
    if hi.y < -lo.y: apply(tab, S(1, -1, 1))
    apply(tab, T(0, 0, 0.1172)); riv = lathe([(0.0026, 0.1158), (0.0026, 0.1178), (0.0018, 0.1182), (0, 0.1182)], look=al, n=12); p.part('lid', tear, tab, riv, at=(0, -0.0050, 0.1158), shift=T(0, 0, 0.15))
    lq = lathe([(0, 0.0100), (0.0230, 0.0100), (0.0260, 0.021), (0.0260, 0.072), (0.0318, 0.080), (0.0318, 0.098), (0, 0.098)], look=look('cola', color='#1c0a05', rough=0.08), n=24); lq['boost'] = 0.25; p.part('liquid', lq, at=(0, 0, 0.0100), shift=T(0.3, 0, 0)); p.ship(512, hold='can', ao=0.015, icon=dict(az=-4, el=22))


def decal(name, path, res=512, **k):
    """a picture with holes, shipped as it is"""
    im = Image.open(path); im = im.resize((res, res * im.height // im.width), Image.LANCZOS); p = os.path.join(kit.WORK, name + '_d.png'); im.save(p); W, H = im.size; n = os.path.join(kit.WORK, name + '_dn.png'); Image.new('RGB', (16, 16), (128, 128, 255)).save(n); r = os.path.join(kit.WORK, name + '_dr.png'); Image.new('RGB', (16, 16), (255, 90, 0)).save(r); kit.ship_maps(name, p, n, r, alpha=True); kit.material(name, maps=name, **k); return bpy.data.materials.get(name) or bpy.data.materials.new(name)


@item
def milk():
    p = Item('milk', 9); O = [(0, 0.005), (0.018, 0.004), (0.026, 0.0), (0.0325, 0.0015), (0.0345, 0.007), (0.0345, 0.092), (0.0335, 0.104), (0.0270, 0.126), (0.0205, 0.146), (0.0190, 0.160), (0.0192, 0.172), (0.0212, 0.175), (0.0214, 0.1845), (0.0204, 0.187), (0.0186, 0.187)]
    pr = band([(0.0348, 0.0200), (0.0348, 0.0980)], decal('it_milk_print', LB.milk_print(), alpha='blend', rough=0.3), n=36); pr.data.uv_layers['src'].name = 'bake'; [setattr(l, 'use_smooth', True) for l in pr.data.polygons]; p.part('body'); lidm = look('foilcap', color='#a8aaad', rough=0.24, metal=1.0, dirt=D_(0.4, 0.002, 0.3)); red = look('redcap', color='#a3241c', rough=0.3, metal=0.7)
    c = lathe([(0.0222, 0.1755), (0.0226, 0.180), (0.0220, 0.1885), (0.0205, 0.1895), (0.0165, 0.1893), (0.0160, 0.1885), (0, 0.1885)], look=lidm, n=48)
    for v in c.data.vertices:
        if v.co.z < 0.1880: a = math.atan2(v.co.y, v.co.x); k = 1 + 0.022 * math.sin(a * 24) * (0.1895 - v.co.z) / 0.014; v.co.x *= k; v.co.y *= k
    p.part('lid', c, at=(0, 0, 0.1755)); p.clear('body', lathe(O + [(0.0172, 0.178), (0.0166, 0.160)], look=cm('it_glass'), n=36), pr); q = [(r_ - 0.0024, z + 0.0016) for r_, z in O[1:9]]; lq = lathe([(0, q[0][1])] + q + [(0.0176, 0.1540), (0.0168, 0.1535), (0, 0.1530)], look=look('milk_', color='#e4dfcf', rough=0.22), n=32); lq['boost'] = 0.4; p.part('liquid', lq, at=(0, 0, 0.0056), shift=T(0.2, 0, 0)); p.ship(256, hold='bottle', ao=0.02, icon=dict(az=-10, el=14))


@item
def bourbon():
    p = Item('bourbon', 8); O = [(0, 0.007), (0.026, 0.005), (0.036, 0.0), (0.0405, 0.002), (0.0425, 0.008), (0.0425, 0.150), (0.0410, 0.163), (0.0340, 0.178), (0.0215, 0.190), (0.0165, 0.200), (0.0150, 0.215), (0.0152, 0.240), (0.0175, 0.2425), (0.0178, 0.250), (0.0165, 0.2525), (0.0125, 0.2525)]
    f = band([(0.0428, 0.030), (0.0428, 0.030 + 0.0866)], printed('lab', LB.bourbon_l(), rough=0.62, fibre=0.7, dirt=D_(0.4, 0.004, 0.4, '#4a3a22')), n=18, arc=106.0, k=1.5); bk = band([(0.0428, 0.036), (0.0428, 0.036 + 0.078)], bpy.data.materials['lab'], n=16, arc=96.0, k=1.0); apply(bk, R(0, 0, 180))
    for o, u0, u1, v0, v1 in ((f, 0.0, 0.5, 0.0, 1.0), (bk, 0.515, 1.0, 0.0, 1.0)):
        o['aspect'] = o['aspect'] * 2 if o is f else o['aspect'] * 2.05
        for l in o.data.uv_layers['src'].data: l.uv = (u0 + l.uv.x * (u1 - u0), v0 + l.uv.y * (v1 - v0))
    strip = band([(0.0156, 0.203), (0.0156, 0.226)], look('strip', color='#6a2a14', rough=0.5, dirt=D_(0.4, 0.003, 0.4)), n=20); p.add(f, bk, strip); wood = look('knob', scan='dark_wood', size=0.12, tint='#c9a888', rough=0.5, dirt=D_(0.4, 0.003, 0.3)); cork = look('cork', color='#b08a5c', rough=0.95, mottle=0.5, grit=0.4)
    p.part('lid', lathe([(0.0195, 0.2535), (0.0200, 0.2545), (0.0200, 0.270), (0.0185, 0.2725), (0, 0.273)], look=wood, n=28), lathe([(0, 0.232), (0.0112, 0.232), (0.0118, 0.234), (0.0118, 0.2535), (0.0195, 0.2535)], look=cork, n=20), at=(0, 0, 0.2525), shift=T(0.2, 0, 0)); p.clear('body', lathe(O + [(0.0120, 0.244), (0.0118, 0.215), (0.0135, 0.200)], look=cm('it_glass'), n=40)); q = [(r_ - 0.0030, z + 0.003) for r_, z in O[1:6]]
    p.clear('liquid', lathe([(0, q[0][1])] + q[:-1] + [(0.0395, 0.150), (0.0378, 0.160), (0.0320, 0.1735), (0.0318, 0.1737), (0, 0.1735)], look=cm('it_whiskey'), n=40), at=(0, 0, 0.008)); p.ship(512, hold='bottle', ao=0.02, icon=dict(az=-10, el=12))


# ------------------------------------------------------------------ jars
def mason(p, lab=None, lid=True, open_=False, H=0.128, r=0.0400, label_w=95, lz=0.034):
    """a canning jar: glass, screw band and disc"""
    O = [(0, 0.005), (0.024, 0.0045), (0.031, 0.0), (0.0372, 0.0010), (r, 0.006), (r, H - 0.034), (r - 0.0012, H - 0.026), (0.0352, H - 0.018), (0.0335, H - 0.0155), (0.0335, H - 0.002), (0.0325, H), (0.0305, H)]; p.part('body')
    if lab: o = band([(r + 0.0003, lz), (r + 0.0003, lz + math.tau * r * label_w / 360 * 420 / 640)], printed('lab', lab, rough=0.8, fibre=0.9, crinkle=0.2, dirt=D_(0.5, 0.004, 0.5, '#5a4327')), n=16, arc=float(label_w), k=1.4); p.add(o)
    m = look('band_', color='#a89a6a', rough=0.32, metal=1.0, dirt=D_(0.6, 0.002, 0.35), rust=dict(k=0.16, scale=22)); d = look('disc_', color='#b4b2ab', rough=0.34, metal=1.0, dirt=D_(0.5, 0.003, 0.4), rust=dict(k=0.10, scale=22))
    if lid:
        z = H - 0.014; ring = lathe([(0.0342, z - 0.002), (0.0358, z - 0.0016), (0.0352, z), (0.0358, z + 0.002), (0.0350, z + 0.0035), (0.0358, z + 0.005), (0.0350, z + 0.0065), (0.0358, z + 0.008), (0.0356, z + 0.0142), (0.0346, z + 0.0156), (0.0295, z + 0.0156), (0.0290, z + 0.0150)], look=m, n=40); disc = lathe([(0.0300, z + 0.0150), (0.0265, z + 0.0150), (0.0255, z + 0.0156), (0.0180, z + 0.0156), (0.0170, z + 0.0150), (0, z + 0.0150)], look=d, n=36); p.part('lid', ring, disc, at=(0, 0, z - 0.002), shift=T(0.2, 0, 0))
    p.clear('body', lathe(O + [(0.0302, H - 0.014), (0.034, H - 0.020), (r - 0.0028, H - 0.030)], look=cm('it_glass'), n=40)); return O


@item
def jar(): p = Item('jar', 9); mason(p); p.ship(512, hold='can', ao=0.02, icon=dict(az=-5, el=18))


def column(r, z0, z1, look_, n=40, dz=8, top=None):
    """what fills a jar up to z1, against the glass"""
    return lathe([(0, z0), (r * 0.80, z0), (r, z0 + 0.006)] + [(r, z) for z in np.linspace(z0 + 0.014, z1 - 0.010, dz)] + [(r - 0.0008, z1 - 0.0035), (r - 0.0040, z1 - 0.0008), (r * 0.6, z1), (0, z1)], look=look_, n=n)


@item
def berry_jam():
    p = Item('berry_jam', 9); mason(p, LB.jam_l()); j = mk('jam', lambda g: dict(col=g.mix(g.ramp(voro(g, 520), 0.20, 0.12), ramp3(g, g.m('ADD', g.m('MULTIPLY', nz(g, 55, 5), 0.7), g.m('MULTIPLY', voro(g, 130), 0.5)), [(0.34, '#1c0410'), (0.55, '#3c0a1e'), (0.75, '#66142c')]), lin('#7a4a2c')), rough=0.14, h=g.m('ADD', nz(g, 160, 4), g.m('MULTIPLY', voro(g, 130), 0.8))), bump=0.0020); c = column(0.0368, 0.0062, 0.094, j); c['boost'] = 0.8; p.part('liquid', c, at=(0, 0, 0.0062), shift=T(0.3, 0, 0)); p.ship(512, hold='can', ao=0.02, icon=dict(az=-5, el=18))


@item
def preserved_veg():
    p = Item('preserved_veg', 9); mason(p, LB.veg_l(), label_w=88, lz=0.026); br = mk('vinegar', lambda g: dict(col=ramp3(g, nz(g, 60, 4), [(0.35, '#7a7038'), (0.65, '#a89c5a')]), rough=0.12)); r = random.Random(5); R0, z0, z1 = 0.0368, 0.0062, 0.096; out = [column(R0 - 0.0045, z0, z1 - 0.001, br, 40)]
    gb = mk('gbean', lambda g: dict(col=ramp3(g, nz(g, 90, 4), [(0.35, '#4a5c1c'), (0.65, '#8a9440')]), rough=0.25)); wax = mk('onionw', lambda g: dict(col=ramp3(g, nz(g, 90, 4), [(0.35, '#c4bc94'), (0.65, '#e2dcc0')]), rough=0.2)); ck = mk('ckern2', lambda g: dict(col=ramp3(g, nz(g, 75, 3), [(0.35, '#c8901c'), (0.65, '#e8c04c')]), rough=0.2)); used = []
    for i in range(420):
        a, z = r.random() * math.tau, r.uniform(z0 + 0.008, z1 - 0.006); q = (a * R0, z); k = i % 7; d = (0.0125, 0.0135, 0.008, 0.0115, 0.008, 0.008, 0.013)[k]
        if any(math.hypot((q[0] - u + math.pi * R0) % (math.tau * R0) - math.pi * R0, q[1] - v) < (d + e) * 0.43 for u, v, e in used): continue
        used.append((*q, d))
        if k in (0, 3): o = coin(0.0072 if k == 0 else 0.0060, 0.005, carrot_coin(), seed=i, n=20); m = R_(90 + r.uniform(-14, 14), 0, 90)
        elif k in (1, 6): o = tube([(0, 0, -0.013), (0, 0.0006, 0), (0, 0, 0.013)], 0.0033, gb, 10); m = R_(r.uniform(-70, 70), 0, 0)
        elif k == 5: o = ico(0.0058, 3, wax); m = Matrix()
        else: o = ico(1.0, 3, ck if k == 2 else pea()); apply(o, S(0.0040, 0.0046, 0.0052) if k == 2 else S(0.0040)); m = R_(r.uniform(-60, 60), 0, 0)
        out.append(apply(o, T(math.cos(a) * (R0 - 0.0042), math.sin(a) * (R0 - 0.0042), z) @ R(0, 0, math.degrees(a)) @ m))
    topv = c_veg_top(R0 - 0.002, z1); hi = join(out + topv); low = column(R0, z0, z1, None, 40, 7); p.sculpt(hi, 0, 'liquid', at=(0, 0, z0), shift=T(0.3, 0, 0), low=low); p.ship(512, hold='can', ao=0.02, cage=0.001, icon=dict(az=-5, el=18))


def c_veg_top(R, z): r = random.Random(2); return [apply(coin(0.0066, 0.004, carrot_coin(), seed=i, n=18), T(x, y, z - 0.002) @ R_(r.uniform(-25, 25), r.uniform(-25, 25), 0)) for i, (x, y) in enumerate(dots(R, 12, 0.012, 3, 0.8))]


@item
def peanut_butter():
    p = Item('peanut_butter', 9); r = 0.0385; H = 0.118; lab = band([(r + 0.0003, 0.020), (r + 0.0003, 0.020 + math.tau * r * 300 / 1024)], printed('lab', LB.peanut(), rough=0.36, crinkle=0.1, dirt=D_(0.4, 0.004, 0.35, '#4a3422')), n=40, k=1.35); p.add(lab)
    ld = L('plred'); cap_ = [lathe([(0.0352, H - 0.018), (0.0362, H - 0.0175), (0.0362, H - 0.002), (0.0350, H), (0.0300, H), (0.0290, H - 0.0008), (0, H - 0.0008)], look=ld, n=44), [apply(bx((0.0011, 0.0009, 0.0135), (0, 0, 0), ld, b=0), R(0, 0, i * 7.5) @ T(0, -0.0364, H - 0.0100)) for i in range(48)]]; p.part('lid', cap_, at=(0, 0, H - 0.018), shift=T(0.2, 0, 0))
    p.clear('body', lathe([(0, 0.003), (0.030, 0.0025), (0.034, 0), (0.0375, 0.002), (r, 0.007), (r, 0.088), (0.0365, 0.094), (0.0338, 0.0985), (0.0335, 0.115), (0.0318, 0.115), (0.0316, 0.099)], look=cm('it_pet'), n=40)); pb = mk('pb', lambda g: dict(col=g.mix(g.ramp(nz(g, 230, 3), 0.62, 0.66), ramp3(g, nz(g, 45, 5), [(0.34, '#8a5020'), (0.5, '#a8692e'), (0.66, '#bd8244')]), lin('#d0a068')), rough=0.32, h=g.m('ADD', g.m('MULTIPLY', nz(g, 60, 4), 1.0), g.m('MULTIPLY', g.ramp(nz(g, 230, 3), 0.55, 0.68), 0.5))), bump=0.0016)
    hi = column(0.0366, 0.0040, 0.090, pb, 80, 30); subsurf(hi, 1)
    for v in hi.data.vertices:
        if v.co.z > 0.080: q = v.co.xy.length; a = math.atan2(v.co.y, v.co.x); w = max(0, 1 - q / 0.034); v.co.z += (0.0030 * math.sin(a * 2 + q * 420) * w ** 0.4 + 0.004 * w ** 3 - 0.010 * math.exp(-((v.co.x - 0.012) ** 2 + (v.co.y + 0.008) ** 2) / 0.00009)) * (1 if q < 0.034 else 0)
    p.sculpt(hi, 700, 'liquid', at=(0, 0, 0.004), shift=T(0.3, 0, 0)); p.ship(512, hold='can', ao=0.02, icon=dict(az=-5, el=18))


@item
def instant_coffee():
    p = Item('instant_coffee', 9); r = 0.0360; H = 0.142; lab = band([(r + 0.0003, 0.030), (r + 0.0003, 0.030 + math.tau * r * 330 / 1024)], printed('lab', LB.instant(), rough=0.5, fibre=0.2, dirt=D_(0.4, 0.004, 0.35, '#5a4a34')), n=40, k=1.35); p.add(lab); ld = L('plbrown'); p.part('lid', lathe([(0.0340, H - 0.022), (0.0355, H - 0.0215), (0.0355, H - 0.003), (0.0335, H), (0.0, H)], look=ld, n=44), [apply(bx((0.0009, 0.0008, 0.016), (0, 0, 0), ld, b=0), R(0, 0, i * 9) @ T(0, -0.0356, H - 0.0120)) for i in range(40)], at=(0, 0, H - 0.022), shift=T(0.2, 0, 0))
    p.clear('body', lathe([(0, 0.004), (0.026, 0.0035), (0.030, 0), (0.0345, 0.001), (r, 0.006), (r, 0.096), (0.0345, 0.106), (0.0320, 0.1165), (0.0318, 0.138), (0.0300, 0.138), (0.0296, 0.117)], look=cm('it_glass'), n=40)); gr = mk('granule', lambda g: dict(col=ramp3(g, voro(g, 620, out='Color') if 0 else nz(g, 520, 4, 0.7), [(0.33, '#1c0d06'), (0.5, '#42220f'), (0.67, '#6e4020')]), rough=0.45, h=g.m('MULTIPLY', voro(g, 560), -1.4)), bump=0.0022); c = column(0.0338, 0.0050, 0.088, gr, 40, 5)
    for v in c.data.vertices:
        if v.co.z > 0.082: v.co.z += 0.005 * v.co.x / 0.034 + 0.0025 * N3(v.co.x * 60, v.co.y * 60, 1)
    p.part('liquid', c, at=(0, 0, 0.005), shift=T(0.3, 0, 0)); p.ship(512, hold='can', ao=0.02, icon=dict(az=-5, el=18))


# ------------------------------------------------------------------ cups
def cup(p, look_, r=0.041, h=0.092, handle=True, t=0.0030, flare=0.0, n=40):
    o = lathe([(0, 0.0035), (r * 0.62, 0.0035), (r * 0.66, 0.0), (r * 0.80, 0.0), (r * 0.93, 0.004), (r, 0.014), (r + flare, h - 0.0012), (r + flare - t * 0.3, h), (r + flare - t * 0.8, h - 0.0008), (r - t, h * 0.86), (r - t, 0.016), (r * 0.86, 0.0068), (0, 0.0058)], look=look_, n=n); q = [o]
    if handle: q.append(tube(curve([(r - 0.002, 0, h * 0.80), (r + 0.020, 0, h * 0.83), (r + 0.031, 0, h * 0.62), (r + 0.024, 0, h * 0.34), (r - 0.001, 0, h * 0.22)], 5), 0.0046, look_, 10, profile=[(math.cos(math.tau * i / 10) * 0.85, math.sin(math.tau * i / 10) * 1.35) for i in range(10)]))
    p.add(*q); return r - t


@item
def coffee():
    p = Item('coffee', 10); w = mk('china', lambda g: dict(col=g.mix(g.ramp(g.m('ABSOLUTE', g.m('SUBTRACT', sep(g, g.coord())[2], 0.0780)), 0.0017, 0.0014), ramp3(g, nz(g, 40, 5), [(0.35, '#c9c2ae'), (0.65, '#ddd8c8')]), lin('#2f5a44')), rough=0.16, h=g.m('MULTIPLY', nz(g, 900, 2), 0.2)), bump=0.0002, dirt=dict(color='#4a2c14', k=0.55, dist=0.012, haze=0.25), wear=dict(color='#8a7a62', k=0.25, r=0.0010)); ri = cup(p, w, 0.0425, 0.090, t=0.0042)
    c = mk('coffee_', lambda g: dict(col=g.mix(g.m('MULTIPLY', g.ramp(voro(g, 330), 0.30, 0.18), g.ramp(g.m('ADD', g.m('MULTIPLY', comb_r(g), 28), g.m('MULTIPLY', nz(g, 70, 3), 0.5)), 1.15, 1.32)), ramp3(g, nz(g, 50, 3), [(0.35, '#120703'), (0.65, '#241006')]), lin('#8a5a2c')), rough=0.05)); o = lathe([(0, 0.0070), (ri * 0.82, 0.0075), (ri + 0.0002, 0.018), (ri + 0.0002, 0.0750), (ri - 0.0012, 0.0744), (ri * 0.5, 0.0743), (0, 0.0743)], look=c, n=36); p.part('liquid', o, at=(0, 0, 0.0070), shift=T(0.3, 0, 0)); p.ship(512, hold='can', ao=0.03, icon=dict(az=24, el=32))


def comb_r(g):
    s = sep(g, g.coord()); x = g.m('SUBTRACT', s[0], 0.3); return g.m('SQRT', g.m('ADD', g.m('MULTIPLY', x, x), g.m('MULTIPLY', s[1], s[1])))


@item
def herbal_tea():
    p = Item('herbal_tea', 10); ri = cup(p, enamel_look(rz=(0.0785, 0.0815), rim='#2f4a34'), 0.0415, 0.080, t=0.0016, flare=0.001); c = mk('tea_', lambda g: dict(col=ramp3(g, nz(g, 50, 3), [(0.35, '#5a4a10'), (0.65, '#857224')]), rough=0.05)); hi = [lathe([(0, 0.066), (ri, 0.066)], look=c, n=48)]; lf = mk('tleaf', lambda g: dict(col=ramp3(g, nz(g, 180, 4), [(0.35, '#24380f'), (0.65, '#5a7a2c')]), rough=0.4)); r = random.Random(3)
    fl = look('tflow', color='#e6e0c8', rough=0.6); lay = [apply(leafy(lambda v, L_=r.uniform(0.014, 0.024): L_ if v is None else L_ * 0.20 * math.sin(math.pi * min(1, v * 0.92 + 0.06)) * (1 + 0.15 * math.sin(v * 40)), lf, bend=r.uniform(-0.3, 0.3), cup=0.2, nu=3, nv=7, seed=i), T(x, y, 0.0664 + 0.0002 * i) @ R(0, 0, r.random() * 360)) for i, (x, y) in enumerate(dots(ri, 7, 0.013, 3, 0.55))] + [apply(q, T(x, y, 0.0670) @ R(0, 0, i * 31)) for i, (x, y) in enumerate(dots(ri, 6, 0.013, 9, 0.72)) for q in [coin(0.0019, 0.0016, look_of('tcen', color='#c8961c', rough=0.8), 0.0008, 8, 0.1, i)] + [apply(leafy(lambda v: 0.0046 if v is None else 0.0010 * math.sin(math.pi * min(1, v * 0.8 + 0.2)) ** 0.5, fl, bend=0.3, nu=2, nv=3), R(0, 0, k * 40) @ T(0, 0.0014, 0)) for k in range(9)]]
    o = lathe([(0, 0.0062), (ri * 0.82, 0.0062), (ri + 0.0002, 0.016), (ri + 0.0002, 0.0665), (ri - 0.0012, 0.0660), (0, 0.0659)], look=c, n=32); p.part('liquid', o, lay, at=(0, 0, 0.0062), shift=T(0.3, 0, 0)); p.ship(512, hold='can', ao=0.03, define=dict(two_sided=True), icon=dict(az=24, el=34))


if __name__ == '__main__': go()
