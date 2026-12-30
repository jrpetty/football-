"""What people wore: shirts, coats and trousers folded as one finds them in a drawer."""
from folds import *
from tools import met, pla

REG.clear()


def done(p, icon=None, ao=0.035, budget=None, cage=0.006, **k): p.ship(512, hold='cloth', ao=ao, cage=cage, define=dict(two_sided=True), icon=icon or dict(az=-24, el=44), budget=budget, **k)
def oval(cx, cy_, rx, rf, rb, n=40): return [(cx + rx * math.cos(a), cy_ + (rb if math.sin(a) > 0 else rf) * math.sin(a)) for a in np.linspace(-math.pi / 2, 1.5 * math.pi, n + 1)]


def neck_art(q, y, rx=0.074, rf=0.046, rb=0.016, inside_='#3a5a58', lab=None):
    """the inside of the back seen through the neck"""
    O = oval(0, y, rx, rf, rb, 40)[:-1]; q.fill(O, inside_); q.groove(closed(O), 0.003, 70, '#00000060')
    for k in range(5): q.a.poly([q.p(0 + (px) * (0.98 - k * .0), y + (py - y) * (1 - k * .10) - 0.0030 * (4 - k)) for px, py in O if py >= y - 0.05], '#00000016')
    return q


def ribbed_neck(z, y, lk, rx=0.074, rf=0.046, rb=0.016, w=0.017, h=0.0032, nu=40): return strip(oval(0, y, rx, rf, rb), oval(0, y, rx + w * 0.95, rf + w, rb + w * 0.7), z, lk, [(-0.05, 0.0002), (0.12, h), (0.5, h * 1.1), (0.88, h), (1.05, 0.0004)], nu, 0)


def rib_look(name, scan, size, color, pitch=0.0032, k=0.5, **kw):
    """ribbing: ridges across the band's run"""
    def ex(g, d): v = g.m('SINE', g.m('MULTIPLY', sep(g, g.coord('src'))[0], math.tau / pitch)); d['h'] = g.m('ADD', d['h'], g.m('MULTIPLY', v, k)); d['col'] = g.mix(g.ramp(v, -0.2, -0.95), d['col'], g.mix(1.0, d['col'], (0.45, 0.45, 0.45), 'MULTIPLY')); return d
    return cl(name, scan, size, color, extra=ex, **kw)


# ------------------------------------------------------------------ shirts
@item
def tshirt():
    p = Item('tshirt', 3); W, D = 0.262, 0.300; q = Pat('tsh', W + 0.08, D + 0.10); y = D / 2 - 0.058; neck_art(q, y, inside_='#3d605e'); q.oy = -0.036; c = '#ead9b0'; o = '#d98a44'; q.a.ell(*q.p(0, 0.004), 0.046 * q.k, 0.046 * q.k, o)
    for i, (x, h) in enumerate(((-0.066, .040), (-0.054, .058), (-0.042, .046), (0.044, .050), (0.057, .062), (0.069, .042))):
        for k in range(5): t = k / 5; ww = h * (0.07 + 0.20 * t); yy = -0.044 + h * (1 - t); q.fill([(x, yy + h * .05), (x + ww, yy - h * .18), (x - ww, yy - h * .18)], c)
    q.fill([(-0.032, -0.046), (-0.032, -0.014), (-0.040, -0.014), (0, 0.018), (0.040, -0.014), (0.032, -0.014), (0.032, -0.046)], c); q.fill(rect(-0.008, -0.046, 0.008, -0.020), '#42686a'); [q.fill(rect(sx * 0.020 - 0.006, -0.032, sx * 0.020 + 0.006, -0.020), '#42686a') for sx in (1, -1)]; q.fill(rect(0.018, 0.006, 0.026, 0.024), c); [q.fill(rect(-0.080 + 0.0, -0.0505 - i * 0.004, 0.080, -0.0490 - i * 0.004), c) for i in range(2)]
    f = AR.font; q.text(0, -0.072, 'HOLIDAY LODGE', 'slab', 0.022, c, w=0.165); q.text(0, -0.092, 'HOLLIS CREEK, OREGON  ·  EST. 1961', 'condb', 0.0085, c, w=0.160); [q.a.arctext(*q.p(0, -0.004), 0.060 * q.k, 'SUMMER OF NOBODY REMEMBERS', 'condb', 0.0092 * q.k, c)]; q.done(0.9); k = dict(rough=0.95, dc='#4a4030', dk=0.35, bump=0.0010); top = cl('tshc', 'cotton_jersey', 0.10, '#46706e', q, fade='#7a958e', **k); sd = cl('tshs', 'cotton_jersey', 0.10, '#46706e', None, fade='#7a958e', **k); z = pile(p, W, D, 0.0088, 4, top, sd, 3, wr=0.0028); p.add(ribbed_neck(z, y, rib_look('tshr', 'cotton_jersey', 0.10, '#4a7674', 0.0024, 0.35, **k)), tag(z, 0.0, y + 0.004)); done(p)


@item
def thermal_top():
    p = Item('thermal_top', 3); W, D = 0.262, 0.290; q = Pat('thm', W + 0.08, D + 0.10); y = D / 2 - 0.056; neck_art(q, y, 0.070, 0.044, 0.015, inside_='#9c927c'); q.fill(rect(-0.016, -0.052, 0.016, y - 0.044), '#cbbfa2'); q.raised(rect(-0.016, -0.052, 0.016, y - 0.044), 55); q.stitch(closed(rect(-0.014, -0.050, 0.014, y - 0.046)), '#efe8d4'); q.stitch([(-0.014, -0.040), (0.014, -0.040)], '#efe8d4'); [q.seam([(s * 0.082, y + 0.02), (s * 0.105, y - 0.05), (s * 0.128, y - 0.10)], '#c4b898', two=False, amt=35) for s in (1, -1)]; q.done(); k = dict(rough=0.95, dc='#5a4c34', dk=0.4, nk=1.6, lo=0.45, hi=1.2); top = cl('thmc', 'waffle_pique_cotton', 0.16, '#c8bc9e', q, **k); sd = cl('thms', 'waffle_pique_cotton', 0.16, '#c8bc9e', None, **k); z = pile(p, W, D, 0.0105, 4, top, sd, 7, wr=0.0026); p.add(ribbed_neck(z, y, rib_look('thmr', 'cotton_jersey', 0.10, '#cfc4a8', 0.0026, 0.5, dc='#5a4c34'), 0.070, 0.044, 0.015), tag(z, 0, y + 0.004, art=neck_tag('RIDGELINE', 'M', '#2f4a36', '#e8e2cc', 'ntag2'), name='tag2'), [button(z, 0, yy, 0.0052) for yy in (0.036, 0.004, -0.028)]); done(p)


def plaid(a='#8f1f1a', b='#4a0f10', c='#1a1212', l='#d8c49a', pitch=0.052):
    """a woven check: colours cross where the bands cross"""
    def base(g, lum_):
        s = sep(g, g.coord('src')); fr = lambda v, off=0.0: g.m('FRACT', g.m('ADD', g.m('DIVIDE', v, pitch), 100.25 + off)); bnd = lambda t: g.m('MULTIPLY', g.ramp(t, 0.005, 0.03), g.ramp(t, 0.50, 0.475)); u, v = bnd(fr(s[0])), bnd(fr(s[1])); lin_ = lambda t: g.m('MULTIPLY', g.ramp(g.m('ABSOLUTE', g.m('SUBTRACT', t, 0.75)), 0.022, 0.012), 1.0); k = g.m('MULTIPLY', g.m('ADD', u, v), 0.5); col = ramp3(g, k, ((0.0, a), (0.5, b), (1.0, c))); n = g.m('MULTIPLY', g.m('MAXIMUM', lin_(fr(s[0])), lin_(fr(s[1]))), 0.55); col = g.mix(n, col, lin(l)); tw = g.m('SINE', g.m('MULTIPLY', g.m('ADD', s[0], s[1]), math.tau / 0.0016)); return g.mix(1.0, col, g.mix(g.m('ADD', g.m('MULTIPLY', lum_, 0.7), g.m('MULTIPLY', tw, 0.15)), (0.62, 0.62, 0.62), (1.35, 1.32, 1.28)), 'MULTIPLY')
    return base


def placket(q, y0, y1, w=0.015, c='#d8c8a8', x=0.0): q.raised(rect(x - w, y0, x + w, y1), 50); [q.stitch([(x + s * (w - 0.0035), y0), (x + s * (w - 0.0035), y1)], c) for s in (1, -1)]
def pocket(q, x, y, w=0.062, h=0.070, c='#d8c8a8', point=0.012, two=True, amt=45):
    P = [(x - w / 2, y + h / 2), (x - w / 2, y - h / 2 + point), (x, y - h / 2 - point * 0.2), (x + w / 2, y - h / 2 + point), (x + w / 2, y + h / 2)]; q.raised(P, amt); q.stitch(inset(P[:], 0.0022), c); two and q.stitch(inset(P[:], 0.0060), c); return P
def flap(q, x, y, w=0.066, h=0.026, c='#d8c8a8', point=0.010, amt=55): P = [(x - w / 2, y), (x - w / 2, y - h + point * 0.6), (x, y - h - point * 0.4), (x + w / 2, y - h + point * 0.6), (x + w / 2, y)]; q.raised(P, amt); q.stitch(inset(P, 0.0022), c); return P
def inset(P, d):
    """an open polygon line drawn in from its edge"""
    cx, cy_ = sum(a for a, _ in P) / len(P), sum(b for _, b in P) / len(P); return [(x - math.copysign(min(d, abs(x - cx)), x - cx), y - math.copysign(min(d, abs(y - cy_)), y - cy_)) for x, y in P]


@item
def flannel_shirt():
    p = Item('flannel_shirt', 3); W, D = 0.262, 0.300; y = D / 2 - 0.066; q = Pat('fln', W + 0.08, D + 0.10); neck_art(q, y + 0.004, 0.058, 0.040, 0.050, '#4a1512'); placket(q, -0.21, y - 0.036); pocket(q, 0.070, 0.004); flap(q, 0.070, 0.041); q.done(); k = dict(base=plaid(), rough=0.98, fuzz=0.35, dc='#2a1a14', dk=0.4); top = cl('flnc', 'rough_linen', 0.11, None, q, **k); sd = cl('flns', 'rough_linen', 0.11, None, None, **k); z = pile(p, W, D, 0.0105, 4, top, sd, 11, wr=0.0026); bt = look_of('btnb', color='#cfc6b0', rough=0.25, dirt=D_(0.5, 0.002, 0.2)); p.add(collar(z, sd, y), [button(z, 0, yy, 0.0056, bt) for yy in (0.040, -0.062, -0.112)], button(z, 0.070, 0.0225, 0.0050, bt), tag(z, 0, y + 0.028, 0.026, 0.016, neck_tag('TIMBERJACK', 'XL', '#1a1a1c', '#d8b45a', 'ntag3'), name='tag3')); th = look_of('thr', color='#d8c8a8', rough=0.9); zz = z(0, -0.011); p.add([tube([(0.0004 * i, -0.011 + 0.001 * i, zz), (0.003 * math.cos(i * 2.1), -0.011 + 0.003 * math.sin(i * 2.1), zz + 0.0024), (0.0065 * math.cos(i * 2.1 + .4), -0.011 + 0.006 * math.sin(i * 2.1 + .4), zz + 0.0012)], 0.0003, th, 3) for i in range(3)]); done(p)


def knit(name, pat=None, c='#2f4a3a', pitch=0.0066, k=1.0, **kw):
    """stocking stitch: every stitch a V of two strands"""
    def fn(g):
        s = sep(g, warp(g, g.coord('src'), 26, 0.0022)); u = g.m('SUBTRACT', g.m('FRACT', g.m('ADD', g.m('DIVIDE', s[0], pitch), 50.5)), 0.5); au = g.m('ABSOLUTE', u); v = g.m('ADD', g.m('ADD', g.m('DIVIDE', s[1], pitch * 0.80), 50.0), g.m('MULTIPLY', au, 1.5)); fv = g.m('ABSOLUTE', g.m('SUBTRACT', g.m('FRACT', v), 0.5)); a = g.m('DIVIDE', g.m('SUBTRACT', au, 0.25), 0.25); H = g.m('MULTIPLY', g.m('SUBTRACT', 1.0, g.m('MULTIPLY', a, a)), g.m('SUBTRACT', 1.0, g.m('MULTIPLY', g.m('MULTIPLY', fv, fv), 3.2))); fz = nz(g, 1500, 3); base = lin(c); col = g.mix(g.m('ADD', g.m('MULTIPLY', H, 0.75), g.m('MULTIPLY', fz, 0.35)), [q * 0.25 for q in base], [min(1, q * 1.35) for q in base]); h = g.m('ADD', g.m('MULTIPLY', H, 1.0), g.m('MULTIPLY', fz, 0.22))
        if pat: im = bpy.data.images.load(os.path.join(ART, pat.name + '_c.png'), check_existing=True); t = g.add('ShaderNodeTexImage', image=im); t.extension = 'CLIP'; t.interpolation = 'Closest'; cv = comb(g, g.m('ADD', g.m('DIVIDE', s[0], pat.w), 0.5), g.m('ADD', g.m('DIVIDE', s[1], pat.h), 0.5)); g.put(t.inputs[0], cv); ink = g.mix(1.0, t.outputs[0], g.mix(H, (0.35, 0.35, 0.35), (1.15, 1.15, 1.15)), 'MULTIPLY'); col = g.mix(t.outputs[1], col, ink)
        return dict(col=col, rough=0.98, h=g.m('MULTIPLY', h, k))
    return mk(name, fn, bump=kw.pop('bump', 0.0030), dirt=dict(color='#2a2418', k=0.45, dist=0.012, haze=0.25), **kw)


@item
def sweater():
    p = Item('sweater', 3); W, D = 0.275, 0.290; P_ = 0.0066; y = D / 2 - 0.058; q = Pat('swt', P_ * 52, P_ * 0.8 * 76, 1040); q.fill(oval(0, y, 0.070, 0.044, 0.015, 40)[:-1], '#1c2c22'); cream, red = '#ddd2b4', '#9a3222'; cell = lambda i, j, c: q.fill(rect((i - .5) * P_, j * P_ * .8, (i + .5) * P_, (j + 1) * P_ * .8), c)
    for i in range(-26, 27):
        for j0, c in ((-20, cream), (16, cream)): (i % 2 == 0) and cell(i, j0, c); cell(i, j0 + (2 if j0 < 0 else -2), c)
        cell(i, -2 if False else -18, cream); 
        m = i % 12 - 6; [cell(i, j - 1, cream) for j in range(-8, 9) if abs(abs(m) - abs(j)) <= (0 if abs(j) > 5 else 0) and abs(j) <= 6 or (m == 0 and abs(j) <= 6 and j % 2 == 0) or (abs(m) + abs(j) <= 1)]; m2 = (i + 6) % 12 - 6; [cell(i, j - 1, red) for j in range(-3, 4) if abs(m2) + abs(j) <= 2]
        (i % 3 != 0) and cell(i, 11, red); (i % 3 != 0) and cell(i, -13, red); (i % 6 < 3) and cell(i, -24, red)
    [cell(i, j, cream) for i, j in ((7, 6), (7, 7), (8, 7))]; q.done(); top = knit('swtc', q); sd = knit('swts'); z = pile(p, W, D, 0.0155, 3, top, sd, 5, wr=0.0032, wob=0.006); rb = rib_look('swtr', 'wool_boucle', 0.06, '#2c4636', 0.0075, 1.0, bump=0.0026, dc='#2a2418'); p.add(ribbed_neck(z, y, rb, 0.066, 0.042, 0.014, 0.024, 0.0085)); done(p)


# ------------------------------------------------------------------ jackets
DEN = dict(rough=0.92, dc='#2a2620', dk=0.35, nk=1.2)
def denim(name, c, pat=None, fade='#6d87a4', size=0.16, **k): return cl(name, 'denim_fabric_03', size, c, pat, fade=fade, wear=dict(color='#9fb0c2', rough=0.95, r=0.0022, k=0.45), **{**DEN, **k})


@item
def denim_jacket():
    p = Item('denim_jacket', 3); W, D = 0.285, 0.310; y = D / 2 - 0.070; o = '#c98a3a'; q = Pat('dnj', W + 0.08, D + 0.10); neck_art(q, y + 0.004, 0.060, 0.042, 0.050, '#1a2436'); placket(q, -0.21, y - 0.038, 0.019, o); q.seam([(-0.18, 0.040), (0.18, 0.040)], o); [q.seam([(s * 0.036, 0.040), (s * 0.052, -0.06), (s * 0.060, -0.20)], o) for s in (1, -1)]; [q.seam([(s * 0.112, 0.040), (s * 0.098, -0.06), (s * 0.090, -0.20)], o) for s in (1, -1)]
    for s in (1, -1): pocket(q, s * 0.074, 0.006, 0.062, 0.066, o, two=False); flap(q, s * 0.074, 0.046, 0.070, 0.028, o, 0.014)
    for s in (1, -1): q.a.poly([q.p(s * 0.074 + math.cos(a) * 0.020, -0.045 + math.sin(a) * 0.050) for a in np.linspace(0, math.tau, 20)], '#9db2c822')
    q.done(); top = denim('dnjc', '#33507a', q); sd = denim('dnjs', '#33507a'); z = pile(p, W, D, 0.0145, 4, top, sd, 17, wr=0.0030); p.add(collar(z, sd, y, 1.08, (0.056, -0.108), 0.036, 0.019), rivets(z, [(0, 0.052), (0, -0.004), (0, -0.060), (0, -0.114)], 0.0082), rivets(z, [(s * 0.074, 0.026) for s in (1, -1)], 0.0068), tag(z, 0, y + 0.030, 0.034, 0.018, neck_tag('CUTLASS', 'L', '#8a4a22', '#e8dcc0', 'ntag4'), name='tag4')); done(p)


@item
def leather_jacket():
    p = Item('leather_jacket', 3); W, D = 0.285, 0.305; y = D / 2 - 0.070; q = Pat('lj', W + 0.08, D + 0.10); neck_art(q, y + 0.004, 0.060, 0.045, 0.050, '#3a1414'); s_ = '#1a120c'; q.seam([(-0.18, 0.058), (0.18, 0.058)], s_, two=False); [q.seam([(s * 0.100, 0.058), (s * 0.090, -0.21)], s_, two=False) for s in (1, -1)]; q.raised(rect(0.052, -0.052, 0.116, -0.036), 40); q.raised([(-0.11, 0.02), (-0.050, 0.034), (-0.049, 0.026), (-0.109, 0.012)], 35); q.done(); lk = dict(rough=0.40, dk=0.35, dc='#2a1c10', nk=0.9, coarse=0.5, lo=0.6, hi=1.4, wear=dict(color='#8a5a36', rough=0.65, r=0.0024, k=0.45)); top = cl('ljc', 'fabric_leather_02', 0.24, '#33201a', q, **lk); sd = cl('ljs', 'fabric_leather_02', 0.24, '#33201a', None, **lk); z = pile(p, W, D, 0.0150, 4, top, sd, 23, wr=0.0034, wob=0.005); st = met_('ljm', '#b8b6ae'); p.add(collar(z, sd, y, 1.05, (0.052, -0.080), 0.034, 0.020, thick=0.0026))
    zl = lambda x, yy: z(x, yy); lap = [strip([(s * 0.020, y - 0.030), (s * (0.024 if s > 0 else 0.030), y - 0.080), (s * 0.018 - 0.030, y - 0.130)], [(s * 0.070, y - 0.062), (s * 0.090, y - 0.078), (s * 0.028 - 0.030, y - 0.138)], z, sd, [(0, 0.0050), (0.12, 0.0085), (0.5, 0.0060), (0.95, 0.0046), (1.0, 0.0030)], 14, 0.0024, seed=3 + s) for s in (1, -1)]; p.add(lap, zipper(z, [(-0.004, y - 0.128), (-0.030, y - 0.190), (-0.046, -0.150)], 0.014, '#c4c0b2', '#1a1614', 0.16), zipper(z, [(0.056, -0.044), (0.112, -0.044)], 0.010, '#c4c0b2', '#1a1614', 0.92), zipper(z, [(-0.106, 0.016), (-0.054, 0.030)], 0.009, '#c4c0b2', '#1a1614', 0.90), rivets(z, [(s * 0.066, y - 0.070) for s in (1, -1)], 0.0052, '#b8b6ae', 0.0062), rivets(z, [(s * 0.046, y - 0.066) for s in (1, -1)], 0.0044, '#b8b6ae', 0.0085)); done(p)


@item
def raincoat():
    p = Item('raincoat', 3); W, D = 0.280, 0.300; y = D / 2 - 0.060; q = Pat('rnc', W + 0.08, D + 0.10); c = '#e0c040'; placket(q, -0.21, 0.20, 0.022, '#b8921c'); [flap(q, s * 0.078, -0.070, 0.074, 0.030, '#b8921c', 0.0) for s in (1, -1)]; [q.seam([(s * 0.108, 0.20), (s * 0.120, -0.21)], '#b8921c', two=False, amt=40) for s in (1, -1)]; q.fill(rect(-0.074, 0.018, -0.040, 0.026), '#c8ccc8'); q.done(); lk = dict(rough=0.26, dk=0.55, dc='#5a4a24', nk=0.25, coarse=0.3, lo=0.80, hi=1.12, wear=dict(color='#ecdc9a', rough=0.45, r=0.0020, k=0.35)); top = cl('rncc', 'scuba_suede', 0.12, '#d6a81a', q, **lk); sd = cl('rncs', 'scuba_suede', 0.12, '#d6a81a', None, **lk); z = pile(p, W, D, 0.0120, 4, top, sd, 31, wr=0.0044, wob=0.006); za = z(0, y)
    hi, lo = cowl([(-0.040, y - 0.062, za + 0.010), (-0.082, y - 0.026, za + 0.014), (-0.080, y + 0.024, za + 0.018), (0, y + 0.040, za + 0.022), (0.080, y + 0.024, za + 0.018), (0.082, y - 0.026, za + 0.014), (0.040, y - 0.062, za + 0.010)], [0.018, 0.030, 0.042, 0.047, 0.042, 0.030, 0.018], sd, 4, nu=150, nv=80, amp=0.30, flat=0.52, gather=0.42, low=(24, 11)); p.sculpt(hi, 0, low=lo); lin_ = cl('rncl', 'rough_linen', 0.10, '#4a4634', dk=0.3); p.add(strip([(-0.036, y - 0.050), (-0.056, y - 0.012), (0, y + 0.012), (0.056, y - 0.012), (0.036, y - 0.050)], [(-0.012, y - 0.060), (-0.020, y - 0.030), (0, y - 0.024), (0.020, y - 0.030), (0.012, y - 0.060)], z, lin_, [(0, 0.014), (0.5, 0.0060), (1, 0.0020)], 14, 0)); sn = '#2a2a28'; p.add(rivets(z, [(0, yy) for yy in (0.030, -0.030, -0.092)], 0.0068, '#8a8c8a', 0.0012), rivets(z, [(s * 0.078, -0.088) for s in (1, -1)], 0.0056, '#8a8c8a', 0.0012)); cd = look_of('rcd', color='#e8e2cc', rough=0.9, dirt=D_(0.5, 0.002, 0.3)); p.add([tube(curve([(s * 0.030, y - 0.066, za + 0.008), (s * 0.034, y - 0.090, za + 0.0045), (s * (0.030 + 0.012 * (s > 0)), y - 0.120, za + 0.0030), (s * (0.036 + 0.01 * (s > 0)), y - 0.146, za + 0.0026)], 4), 0.0021, cd, 6) for s in (1, -1)]); done(p, cage=0.009)


def channels(a, pitch, axis_=1, k=0.5):
    """what is quilted swells between its seams"""
    return lambda s, q: a * (abs(math.sin(math.pi * ((q if axis_ else s) + 0.5) / pitch)) ** k - 0.35)


@item
def winter_coat():
    p = Item('winter_coat', 3); W, D = 0.295, 0.300; y = D / 2 - 0.062; q = Pat('wnc', W + 0.10, D + 0.12); pt = 0.050; n0 = math.floor(-0.22 / pt); [q.groove([(-0.2, (n0 + i) * pt - 0.5 % pt), (0.2, (n0 + i) * pt - 0.5 % pt)], 0.0020, 70, '#00000070') for i in range(12)]; q.done(); lk = dict(rough=0.38, dk=0.4, dc='#2a2418', nk=0.35, coarse=0.9, lo=0.7, hi=1.35, bump=0.0022, wear=dict(color='#5a6a70', rough=0.5, r=0.003, k=0.25)); top = cl('wncc', 'cotton_jersey', 0.05, '#1f3a44', q, **lk); sd = cl('wncs', 'cotton_jersey', 0.05, '#1f3a44', None, **lk); z = pile(p, W, D, 0.0330, 3, top, sd, 41, disp=channels(0.0090, pt), wr=0.0030, wob=0.006, lo_n=17, sag=0.06); za = z(0.03, y); sm = lambda x, yy: max(z(x, yy + d) for d in (-0.012, 0, 0.012))
    fur = mk('wncf', lambda g: (lambda n: dict(col=ramp3(g, n, ((0.32, '#4a3520'), (0.5, '#97764c'), (0.68, '#d8bf94'))), rough=0.98, h=n))(nz(g, 1.0, 5, 0.7, warp(g, g.coord('src'), 40, 0.012), stretch=(420, 90, 1))), bump=0.0060, dirt=dict(color='#2a1c10', k=0.5, dist=0.008, haze=0.2)); hi, lo = cowl([(-0.042, y - 0.066, za + 0.006), (-0.088, y - 0.030, za + 0.012), (-0.086, y + 0.022, za + 0.018), (0, y + 0.040, za + 0.022), (0.086, y + 0.022, za + 0.018), (0.088, y - 0.030, za + 0.012), (0.042, y - 0.066, za + 0.006)], [0.018, 0.028, 0.036, 0.040, 0.036, 0.028, 0.018], fur, 4, nu=200, nv=90, amp=0.26, flat=0.62, low=(24, 10)); puffed(hi, 0.0050, 150, 3, 3); bt = BVHTree.FromObject(lo, bpy.context.evaluated_depsgraph_get()); lo.data.update(); p.sculpt(hi, 0, low=lo); ra = random.Random(3); F_ = [f for f in lo.data.polygons if f.normal.z > -0.2]; p.add(tufts([(f.center.copy(), f.normal.copy()) for f in (ra.choice(F_) for _ in range(260))], fur, 0.016, 0.0030, 0.8)); p.add(strip([(-0.040, y - 0.048), (-0.056, y - 0.012), (0, y + 0.012), (0.056, y - 0.012), (0.040, y - 0.048)], [(-0.008, y - 0.050), (-0.016, y - 0.034), (0, y - 0.030), (0.016, y - 0.034), (0.008, y - 0.050)], z, cl('wncl', 'cotton_jersey', 0.05, '#7a3a1c', rough=0.5, dk=0.3), [(0, 0.016), (0.5, 0.0080), (1, 0.0030)], 14, 0), zipper(sm, [(0, y - 0.052), (0, 0.0), (0, -0.140)], 0.018, '#b8a868', '#142a32', 0.10, dz=0.0030, n_=30)); p.add(patch_('NORTHFORK', 0.086, 0.020, sm, '#b8481c', '#f0e8d4', 0.052, 0.024)); done(p, cage=0.012, icon=dict(az=-24, el=40))


def patch_(t, x, y, z, c, f, w, h, name=None, font='archivo'):
    """a sewn-on badge"""
    n = 'patch_' + ''.join(ch for ch in t if ch.isalnum()); q = os.path.join(ART, n + '.png'); a = AR.Art(400, int(400 * h / w), c); a.rect(10, 10, 390, a.h - 10, None, f, 6, 14); a.text(200, a.h / 2, t, font, a.h * .5, f, w=330); a.done().save(q); o = sheet(lambda u, v: (x + (u - .5) * w, y + (v - .5) * h, 0), 6, 4, printed(n, q, rough=0.75, fibre=0.6, dirt=D_(0.4, 0.002, 0.4)), (1, 1)); uv = o.data.uv_layers['src'].data
    for l, k in zip(o.data.loops, uv): i, j = divmod(l.vertex_index, 5); k.uv = (i / 6, j / 4)
    o['aspect'] = w / h; isl(o, 1.5); return deform(o, lambda v: Vector((v.x, v.y, z(v.x, v.y) + 0.0011)))


@item
def hoodie():
    p = Item('hoodie', 3); W, D = 0.275, 0.300; y = D / 2 - 0.058; q = Pat('hod', W + 0.08, D + 0.10); c = '#e6dcc0'; q.a.arctext(*q.p(0, -0.092), 0.098 * q.k, 'HOLLIS CREEK', 'bevan', 0.026 * q.k, c); q.text(0, -0.030, 'ATHLETIC  DEPT.', 'condb', 0.013, c, w=0.12); q.text(0, -0.055, 'XXL', 'archivo', 0.020, c); [q.fill(rect(-0.062, yy, 0.062, yy + 0.0012), c) for yy in (-0.041, -0.069)]; q.raised([(-0.080, -0.21), (-0.080, -0.108), (-0.058, -0.088), (0.058, -0.088), (0.080, -0.108), (0.080, -0.21)], 50); q.stitch([(-0.078, -0.21), (-0.078, -0.109), (-0.057, -0.090), (0.057, -0.090), (0.078, -0.109), (0.078, -0.21)], '#141c2c'); q.done(0.8); k = dict(rough=0.98, dk=0.4, dc='#3a3426', fuzz=0.3, fade='#4a566a'); top = cl('hodc', 'jogging_melange', 0.14, '#293650', q, **k); sd = cl('hods', 'jogging_melange', 0.14, '#293650', None, **k); z = pile(p, W, D, 0.0150, 3, top, sd, 13, wr=0.0034, wob=0.005); za = z(0, y); hi, lo = cowl([(-0.026, y - 0.062, za + 0.010), (-0.078, y - 0.036, za + 0.015), (-0.086, y + 0.020, za + 0.020), (0, y + 0.040, za + 0.025), (0.086, y + 0.020, za + 0.020), (0.078, y - 0.036, za + 0.015), (0.026, y - 0.062, za + 0.010)], [0.018, 0.032, 0.044, 0.050, 0.044, 0.032, 0.018], sd, 8, nu=150, nv=80, amp=0.30, flat=0.55, gather=0.40, low=(24, 11)); p.sculpt(hi, 0, low=lo); p.add(strip([(-0.030, y - 0.044), (-0.054, y - 0.012), (0, y + 0.012), (0.054, y - 0.012), (0.030, y - 0.044)], [(-0.006, y - 0.052), (-0.016, y - 0.034), (0, y - 0.030), (0.016, y - 0.034), (0.006, y - 0.052)], z, cl('hodl', 'jogging_melange', 0.14, '#1c2436', dk=0.3), [(0, 0.018), (0.5, 0.0080), (1, 0.0020)], 14, 0))
    cd = look_of('hcd', color='#d8d2c0', rough=0.9, dirt=D_(0.5, 0.002, 0.3)); al = met_('hag', '#a8a69c')
    for s, l in ((1, 0.080), (-1, 0.062)): E = curve([(s * 0.022, y - 0.058, za + 0.020), (s * 0.026, y - 0.076, za + 0.006), (s * (0.026 + 0.010 * s), y - 0.060 - l * .6, za + 0.0032), (s * (0.030 + 0.004 * s), y - 0.060 - l, za + 0.0034)], 5); E = [(x, b, max(c_, z(x, b) + 0.0024)) for x, b, c_ in E]; p.add(tube(E, 0.0024, cd, 6), tube([E[-1], (E[-1][0] + 0.0010, E[-1][1] - 0.014, E[-1][2])], 0.0029, al, 8), apply(lathe([(0.0022, 0.0004), (0.0040, 0.0014), (0.0052, 0)], look=al, n=12), T(s * 0.024, y - 0.078, z(s * 0.024, y - 0.078) + 0.0004)))
    done(p, cage=0.009)


@item
def hunting_jacket():
    p = Item('hunting_jacket', 3); W, D = 0.290, 0.310; y = D / 2 - 0.070; o = '#8a7648'; q = Pat('hnt', W + 0.08, D + 0.10); neck_art(q, y + 0.004, 0.060, 0.044, 0.050, '#4a2a18'); L_ = [(-0.012, y - 0.036), (-0.066, 0.030), (-0.082, -0.060), (-0.064, -0.150), (0.0, -0.21), (0.030, -0.21), (0.010, y - 0.036)]; q.fill([(-0.19, y - 0.032), (-0.19, 0.19), (0.19, 0.19), (0.19, y - 0.032)], '#d8561a'); q.seam([(-0.19, y - 0.032), (0.19, y - 0.032)], '#e8c8a0'); q.fill(L_, '#7a3a1c')
    for i in range(-16, 17):
        for s in (1, -1): a, b = Vector((i * 0.022 - 0.2 * s, -0.22)), Vector((i * 0.022 + 0.2 * s, 0.18)); P = [a.lerp(b, t) for t in np.linspace(0, 1, 90)]; R_ = [q2 for q2 in P if inside([Vector(c) for c in L_], q2)]; len(R_) > 1 and q.groove([tuple(R_[0]), tuple(R_[-1])], 0.0022, 70, '#00000050')
    q.raised([(0.012, -0.21), (0.012, y - 0.040), (0.19, y - 0.040), (0.19, -0.21)], 60); q.stitch([(0.0155, -0.21), (0.0155, y - 0.040)], o); q.stitch([(0.0215, -0.21), (0.0215, y - 0.040)], o); pocket(q, 0.086, -0.010, 0.070, 0.078, o, 0.004); flap(q, 0.086, 0.036, 0.076, 0.030, o, 0.0); q.done(); k = dict(rough=0.94, dk=0.5, dc='#2a2014', nk=1.0, fade='#8a7a56', wear=dict(color='#a8946a', rough=0.95, r=0.0022, k=0.35)); top = cl('hntc', 'hessian_380', 0.05, '#5a4c2c', q, **k); sd = cl('hnts', 'hessian_380', 0.05, '#5a4c2c', None, **k); z = pile(p, W, D, 0.0170, 3, top, sd, 53, wr=0.0032, wob=0.005); cr = cl('hntr', 'ribbed_corduroy', 0.14, '#4a2e18', rough=0.95, nk=1.4, dk=0.35, turn=90); p.add(collar(z, cr, y, 1.08, (0.058, -0.104), 0.036, 0.021, thick=0.0026), zipper(z, [(0.006, y - 0.040), (0.006, 0.0), (0.006, -0.150)], 0.010, '#b8903c', '#2a2014', 0.30), rivets(z, [(0.030, yy) for yy in (0.030, -0.030, -0.090)], 0.0066, '#8a6a34'), rivets(z, [(0.086, 0.014)], 0.0056, '#8a6a34'), tag(z, 0, y + 0.030, 0.034, 0.018, neck_tag('RIDGEBACK', 'L', '#2a2014', '#d8a04a', 'ntag5'), name='tag5')); done(p)


# ------------------------------------------------------------------ trousers
def waistband(q, y1, h=0.038, o='#c98a3a', w=0.2): q.raised(rect(-w, y1 - h, w, y1), 60); [q.stitch([(-w, yy), (w, yy)], o) for yy in (y1 - 0.0030, y1 - h + 0.0030)]
def loops(z, xs, y1, lk, h=0.044): return [strip([(x - 0.0055, y1 + 0.004), (x - 0.0055, y1 - h)], [(x + 0.0055, y1 + 0.004), (x + 0.0055, y1 - h)], z, lk, [(0, 0.0016), (0.1, 0.0034), (0.9, 0.0034), (1, 0.0016)], 5, 0) for x in xs]


@item
def jeans():
    p = Item('jeans', 3); W, D = 0.238, 0.300; o = '#cf8f3a'; q = Pat('jns', W + 0.08, D + 0.10); y1 = D / 2 - 0.010; waistband(q, y1); q.seam([(-0.17, y1 - 0.066), (0.03, y1 - 0.082), (0.17, y1 - 0.092)], o); P = [(-0.054, y1 - 0.098), (0.070, y1 - 0.104), (0.062, y1 - 0.206), (0.006, y1 - 0.232), (-0.050, y1 - 0.202)]; q.raised(P, 55); q.stitch(closed(inset(P, 0.0024)), o); q.stitch(closed(inset(P, 0.0064)), o); q.stitch([(-0.050, y1 - 0.108), (0.066, y1 - 0.114)], o); [q.stitch([(-0.050, y1 - 0.186 + d), (0.010, y1 - 0.142 + d), (0.064, y1 - 0.190 + d)], o) for d in (0, 0.006)]; [q.a.poly([q.p(0.006 + math.cos(a) * 0.050 * k, y1 - 0.162 + math.sin(a) * 0.056 * k) for a in np.linspace(0, math.tau, 24)], '#a4b6ca08') for k in np.linspace(0.3, 1.0, 9)]; q.seam([(-0.098, 0.20), (-0.100, -0.21)], o); q.fill([(-0.0525, y1 - 0.128), (-0.0465, y1 - 0.1285), (-0.0465, y1 - 0.146), (-0.0525, y1 - 0.1455)], '#d8cba4'); q.done(); top = denim('jnsc', '#2f4668', q, '#647e9e'); sd = denim('jnss', '#2f4668', None, '#647e9e'); z = pile(p, W, D, 0.0150, 3, top, sd, 61, wr=0.0028)
    f = os.path.join(ART, 'jeanpatch.png'); a = AR.Art(560, 340, '#a8713a'); a.rect(14, 14, 546, 326, None, '#4a2810', 5); a.text(280, 90, 'CUTLASS', 'rye', 84, '#4a2810', w=460); a.poly([(120, 190), (440, 160), (440, 176), (150, 212)], '#4a2810'); a.line([(110, 186), (150, 214)], '#4a2810', 12); a.text(280, 262, 'W32   L32', 'slab', 60, '#4a2810'); AR.finish(a.done(), '', scuff=0.4, stain=0.5, fade=0.05, crease=0.3, path=f); lt = sheet(lambda u, v: (0.036 + u * 0.062, y1 - 0.036 + v * 0.036, 0), 6, 4, printed('jnp', f, rough=0.6, crinkle=0.4, dirt=D_(0.4, 0.002, 0.3)), (1, 1)); uv = lt.data.uv_layers['src'].data
    for l, k in zip(lt.data.loops, uv): i, j = divmod(l.vertex_index, 5); k.uv = (i / 6, j / 4)
    lt['aspect'] = 0.062 / 0.036; isl(lt, 1.5); deform(lt, lambda v: Vector((v.x, v.y, z(v.x, v.y) + 0.0014))); p.add(lt, loops(z, (-0.076, 0.020), y1, sd), rivets(z, [(-0.050, y1 - 0.102), (0.066, y1 - 0.108)], 0.0042)); done(p)


@item
def cargo_pants():
    p = Item('cargo_pants', 3); W, D = 0.240, 0.300; o = '#8f8258'; q = Pat('cgp', W + 0.08, D + 0.10); y1 = D / 2 - 0.010; waistband(q, y1, 0.040, o); q.seam([(-0.030, y1 - 0.040), (-0.030, y1 - 0.120), (-0.044, y1 - 0.142), (-0.062, y1 - 0.150)], o); q.groove([(-0.062, y1 - 0.040), (-0.062, -0.21)], 0.002, 60); q.seam([(0.034, y1 - 0.040), (0.074, y1 - 0.112), (0.17, y1 - 0.130)], o); P = rect(-0.034, -0.148, 0.092, -0.030); q.raised(P, 60, 2.0); q.stitch(closed(inset(P, 0.0024)), o); [q.groove([(x, -0.144), (x, -0.050)], 0.0016, 45) for x in (0.012, 0.046)]; flap(q, 0.029, -0.020, 0.134, 0.040, o, 0.010, 60); q.done()
    def rip(g, l): s = sep(g, g.coord('src')); ln = lambda v: g.ramp(g.m('ABSOLUTE', g.m('SUBTRACT', g.m('FRACT', g.m('ADD', g.m('DIVIDE', v, 0.0058), 90)), 0.5)), 0.42, 0.48); r_ = g.m('MAXIMUM', ln(s[0]), ln(s[1])); b = lin('#5f5f3c'); return g.mix(g.m('ADD', g.m('MULTIPLY', l, 0.65), g.m('MULTIPLY', r_, 0.35)), [x * 0.55 for x in b], [x * 1.4 for x in b])
    k = dict(base=rip, rough=0.93, dk=0.45, dc='#2a2214', fade='#7c7a58', wear=dict(color='#97946e', rough=0.95, r=0.0020, k=0.35)); top = cl('cgpc', 'rough_linen', 0.07, None, q, **k); sd = cl('cgps', 'rough_linen', 0.07, None, None, **k); z = pile(p, W, D, 0.0135, 3, top, sd, 71, wr=0.0032); bt = look_of('btng', color='#3a3826', rough=0.4, dirt=D_(0.4, 0.002, 0.3)); p.add(loops(z, (-0.092, 0.060), y1, sd, 0.046), button(z, -0.042, y1 - 0.020, 0.0084, bt), button(z, -0.012, -0.048, 0.0066, bt), button(z, 0.070, -0.048, 0.0066, bt), tag(z, 0.010, y1 - 0.020, 0.030, 0.016, neck_tag('RIDGELINE', '34', '#2a2a20', '#c8b878', 'ntag6'), name='tag6')); done(p)


@item
def long_johns():
    p = Item('long_johns', 3); W, D = 0.220, 0.275; q = Pat('ljn', W + 0.08, D + 0.10); y1 = D / 2 - 0.008; q.seam([(0.0, y1 - 0.040), (0.0, -0.20)], '#e0c8b8', two=False, amt=45); F_ = [(-0.030, y1 - 0.040), (-0.030, y1 - 0.120), (0.0, y1 - 0.150), (0.026, y1 - 0.120), (0.026, y1 - 0.040)]; q.raised(F_, 45); q.stitch(inset(F_, 0.0024), '#e0c8b8'); [q.seam([(s * 0.034, y1 - 0.040), (s * 0.070, -0.21)], '#e0c8b8', two=False, amt=30) for s in (1, -1)]; q.done(); k = dict(rough=0.96, dc='#3a2018', dk=0.4, nk=1.6, lo=0.5, hi=1.25, fade='#a8685a'); top = cl('ljnc', 'waffle_pique_cotton', 0.16, '#8f3a30', q, **k); sd = cl('ljns', 'waffle_pique_cotton', 0.16, '#8f3a30', None, **k); z = pile(p, W, D, 0.0120, 3, top, sd, 83, wr=0.0030); el = rib_look('ljne', 'cotton_jersey', 0.08, '#d6cdb8', 0.0030, 0.8, dc='#4a4030'); w2 = W / 2 - 0.003
    p.add(strip([(-w2, y1 - 0.040), (0, y1 - 0.041), (w2, y1 - 0.040)], [(-w2, y1), (0, y1 - 0.001), (w2, y1)], z, el, [(-0.02, 0.0004), (0.06, 0.0034), (0.94, 0.0034), (1.02, 0.0004)], 26, 0)); f = lambda x, yy: z(x, yy) + 0.0032; p.add([strip([(-w2, y1 - h - 0.0014), (w2, y1 - h - 0.0014)], [(-w2, y1 - h + 0.0014), (w2, y1 - h + 0.0014)], z, look_of('ljnb', color='#8f3a30', rough=0.8), [(0, 0.0040), (1, 0.0040)], 12, 0) for h in (0.010, 0.030)], [button(z, -0.002, yy, 0.0052) for yy in (y1 - 0.066, y1 - 0.100)]); done(p)


# ------------------------------------------------------------------ small cloth
@item
def scarf():
    p = Item('scarf', 4); W, D = 0.185, 0.290; ys = -D / 2
    def base(g, l):
        s = sep(g, g.coord('src')); f = lambda v, per, a, b: g.m('MULTIPLY', g.ramp(g.m('FRACT', g.m('ADD', g.m('DIVIDE', v, per), 60)), a, a + 0.01), g.ramp(g.m('FRACT', g.m('ADD', g.m('DIVIDE', v, per), 60)), b, b - 0.01)); col = g.mix(l, lin('#1c2c2a'), lin('#4c6a5c')); a = g.m('MAXIMUM', f(s[1], 0.062, 0.10, 0.34), 0); b = g.m('MAXIMUM', f(s[0], 0.062, 0.10, 0.34), 0); col = g.mix(g.m('MULTIPLY', g.m('ADD', a, b), 0.42), col, lin('#131c2a')); c = g.m('MAXIMUM', f(s[1], 0.062, 0.66, 0.72), f(s[0], 0.062, 0.66, 0.72)); return g.mix(g.m('MULTIPLY', c, 0.75), col, g.mix(l, lin('#8a6a20'), lin('#d8b45a')))
    k = dict(base=base, rough=0.98, fuzz=0.5, dk=0.35, dc='#2a2418', nk=1.4); top = cl('scfc', 'poly_wool_herringbone', 0.10, None, None, **k); z = pile(p, W, D, 0.0120, 4, top, top, 91, wr=0.0030, wob=0.004, round_=False); H = 0.047; r = random.Random(4); fr = []
    for i in range(24):
        x = -W / 2 + 0.008 + (W - 0.016) * i / 23; c = ('#33504a', '#33504a', '#1a2430', '#c4a04c')[(i * 7) % 4 if i % 3 == 0 else 0]; lk = look_of('fr' + c[1:], color=c, rough=1.0, dirt=D_(0.4, 0.003, 0.3)); dx = r.uniform(-.006, .006); zt = z(x, ys + 0.010); Q = curve([(x, ys + 0.016, zt + 0.0010), (x, ys - 0.0015, zt - 0.004), (x + dx * .4, ys - 0.0065, zt - 0.020), (x + dx, ys - 0.0085 - r.random() * 0.004, max(0.002, zt - 0.040 - r.random() * 0.004))], 3); fr.append(tube(Q, [0.0021] * 3 + [0.0024] + [0.0021] * (len(Q) - 5) + [0.0012], lk, 4))
    p.add(fr); done(p, budget=4500)


def paisley(q, x, y, s, rz, c, ink):
    """the bent drop"""
    P = [];
    for t in np.linspace(0, 1, 30): a = t * math.tau; r = s * (0.5 + 0.0); px = r * math.sin(a) * (1 - 0.42 * (1 + math.cos(a)) / 2 * 1.0); py = -r * math.cos(a) * -1.0 + (0.55 * s if math.cos(a) > .75 else 0) * (math.cos(a) - .75) * 4; px += 0.34 * s * max(0, py / s) ** 2; P.append((px, py))
    M = lambda k: [(x + (a * math.cos(rz) - b * math.sin(rz)) * k, y + (a * math.sin(rz) + b * math.cos(rz)) * k) for a, b in P]; q.fill(M(1.0), c); q.fill(M(0.76), ink); q.fill(M(0.54), c); q.fill(M(0.30), ink)
    for t in np.linspace(0, 1, 13)[:-1]: a = t * math.tau; q.a.ell(*q.p(x + math.cos(a) * s * .74, y + math.sin(a) * s * .74), s * 0.055 * q.k, None, c)


@item
def bandana():
    p = Item('bandana', 5); W = 0.165; q = Pat('bnd', W + 0.05, W + 0.05, 1000); c, ink = '#e6dfd0', '#160f0f'; b = W / 2; [q.a.line([q.p(*a) for a in closed(rect(-b * k, -b * k, b * k, b * k))], c, w * q.k) for k, w in ((0.94, 0.0012), (0.62, 0.0016), (0.58, 0.0007))]; n = 7
    for i in range(n):
        t = -b * 0.78 + b * 1.56 * i / (n - 1); [paisley(q, *P, 0.0125, a, c, ink) for P, a in (((t, -b * .78), 0.4), ((t, b * .78), math.pi + 0.4), ((-b * .78, t), -math.pi / 2 + .4), ((b * .78, t), math.pi / 2 + .4)) if i not in (0,) or abs(P[0]) == abs(P[1])]
        i < n - 1 and [q.a.ell(*q.p(*P), 0.0016 * q.k, None, c) for P in ((t + b * .13, -b * .86), (t + b * .13, b * .86), (-b * .86, t + b * .13), (b * .86, t + b * .13), (t + b * .13, -b * .69), (t + b * .13, b * .69), (-b * .69, t + b * .13), (b * .69, t + b * .13))]
    [paisley(q, 0.024 * math.cos(a), 0.024 * math.sin(a), 0.020, a + math.pi / 2, c, ink) for a in np.linspace(0, math.tau, 7)[:-1]]; [q.a.ell(*q.p(0.040 * math.cos(a), 0.040 * math.sin(a)), 0.0018 * q.k, None, c) for a in np.linspace(0, math.tau, 25)[:-1]]; q.a.ell(*q.p(0, 0), 0.0065 * q.k, None, c); q.a.ell(*q.p(0, 0), 0.0035 * q.k, None, ink); q.done(0.35); k = dict(rough=0.92, dk=0.45, dc='#3a1c14', nk=0.8, fade='#a8433a'); top = cl('bndc', 'rough_linen', 0.05, '#9c1d1c', q, **k); sd = cl('bnds', 'rough_linen', 0.05, '#9c1d1c', None, **k); cr = lambda s, t: 0.016 * max(0, (s + t) / W - 0.55) ** 1.5 * 2.2; z = pile(p, W, W, 0.0042, 4, top, sd, 97, wr=0.0017, wob=0.0035, round_=False, disp=cr, lo_n=10); done(p, cage=0.004, icon=dict(az=-24, el=50))


@item
def wool_socks():
    p = Item('wool_socks', 5); O = [(-0.040, 0.150), (0.0, 0.153), (0.040, 0.150), (0.039, 0.080), (0.038, 0.020), (0.044, -0.030), (0.036, -0.066), (0.0, -0.078), (-0.055, -0.080), (-0.118, -0.083), (-0.146, -0.064), (-0.148, -0.032), (-0.128, -0.008), (-0.080, 0.002), (-0.046, 0.018), (-0.040, 0.050)]
    def look_(n, c): 
        def fn(g):
            s = sep(g, g.coord('src')); rb = g.m('SINE', g.m('MULTIPLY', s[0], math.tau / 0.0062)); cuff = g.ramp(s[1], 0.062, 0.066); mg = nz(g, 700, 3, 0.7); base = ramp3(g, mg, ((0.34, '#3e3f42'), (0.5, '#74757a'), (0.66, '#b2b2b0'))); st = lambda a, b: g.m('MULTIPLY', g.ramp(s[1], a, a + 0.0008), g.ramp(s[1], b + 0.0008, b)); base = g.mix(g.m('MULTIPLY', st(0.118, 0.127), 0.9), base, lin('#8f2a20')); base = g.mix(g.m('MULTIPLY', g.m('MAXIMUM', st(0.108, 0.114), st(0.131, 0.137)), 0.9), base, lin('#d8d0ba')); he = g.m('MAXIMUM', g.ramp(g.m('SUBTRACT', s[0], s[1]), 0.062, 0.064), g.ramp(s[0], -0.112, -0.114)); base = g.mix(g.m('MULTIPLY', he, 0.85), base, g.mix(mg, lin('#8a7c5e'), lin('#e0d4b4'))); v = g.m('ABSOLUTE', g.m('SINE', g.m('MULTIPLY', s[1], math.pi / 0.0042))); h = g.m('ADD', g.lerp(cuff, g.m('MULTIPLY', g.m('MULTIPLY', v, g.m('ABSOLUTE', g.m('SINE', g.m('MULTIPLY', s[0], math.pi / 0.0050)))), 0.8), g.m('MULTIPLY', rb, 0.8)), g.m('MULTIPLY', mg, 0.6)); return dict(col=g.mix(g.ramp(h, 0.9, 0.0), base, g.mix(1.0, base, (0.35, 0.35, 0.35), 'MULTIPLY')), rough=0.99, h=h)
        return mk(n, fn, bump=0.0022, dirt=dict(color='#3a3020', k=0.4, dist=0.008, haze=0.25))
    m = look_('sock', 0); dk = look_of('sockin', color='#2a2a2c', rough=1.0)
    def one(sd, T_=0.022): dsp = lambda x, y, h: 0.0030 * wrinkle(x * 1.4, y * 1.4, sd) + (0.0024 * max(0, math.sin((y - 0.01) * 160)) * math.exp(-((y - 0.030) / 0.035) ** 2)); a = puffy(O, T_, m, 0.0034, 0.022, dsp); b = puffy(O, T_, m, 0.0125, 0.020, dsp, sm=3); return a, b
    a1, b1 = one(3); a2, b2 = one(8); [apply(o, T(0.034, 0.026, 0) @ R(0, 0, 13)) for o in (a1, b1)]; bt = BVHTree.FromObject(a1, bpy.context.evaluated_depsgraph_get())
    def on(v): h = bt.ray_cast(Vector((v.x, v.y, 1)), Vector((0, 0, -1)))[0]; e = 0.0105; return h.z * 0.92 + 0.0004 if h else e
    M = T(-0.018, -0.016, 0) @ R(0, 0, -7); cache = {}
    for o in (a2, b2): apply(o, M); deform(o, lambda v: Vector((v.x, v.y, v.z + sum(on(Vector((v.x + dx, v.y + dy, 0))) for dx in (-0.012, 0, 0.012) for dy in (-0.012, 0, 0.012)) / 9)))
    lo = join([b1, b2]); prune(lo, 60); p.sculpt(join([a1, a2]), 0, low=lo); done(p, cage=0.005, ao=0.02, icon=dict(az=-18, el=52))


if __name__ == '__main__': go()
