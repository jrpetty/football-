"""What is under the hood and behind the wheels, and the jack: one shared set of maps (car_bay) for all the cars. cars.py asks
place() for the parts of each car's engine bay.   <blender python> car_bay.py [--preview]   (before cars.py)"""
from proplib import *
import pickle

LIB['alu'] = dict(color='#9a9b99', rough=0.55, metal=0.9, dirt=D_(0.85, 0.03, 0.6, '#1c1812'), mottle=0.3)
LIB['block'] = dict(color='#4a4a48', rough=0.75, metal=0.5, dirt=D_(0.9, 0.04, 0.7, '#1a1612'), rust=dict(k=0.45, scale=9), mottle=0.4)
LIB['lead'] = dict(color='#54201a', rough=0.7, dirt=D_(0.7, 0.01, 0.5, '#1a1612')); LIB['capyel'] = dict(color='#b08a1c', rough=0.5, dirt=D_(0.7, 0.01, 0.35, '#1a1612'))
LIB['bayblack'] = dict(color='#1b1a19', rough=0.62, dirt=D_(0.8, 0.03, 0.75, '#4e4334'), mottle=0.3)
DIST = [(0.017, 0.017), (0.017, -0.017), (-0.017, -0.017), (-0.017, 0.017)]


def engine():
    """four in line: crank along x with the belts at +x, exhaust in front (-y), intake behind; the sump at z 0.06"""
    out = []; add = lambda *a: out.append(a)
    m, a = L('block'), L('alu')
    add(bb((-0.27, -0.115, 0.17), (0.27, 0.115, 0.42), m, b=0.012, seg=2), plate([(-0.105, 0.17), (0.105, 0.17), (0.090, 0.095), (0.060, 0.062), (-0.060, 0.062), (-0.090, 0.095)], 0.50, L('black'), b=0.010, seg=2, rot=(0, 0, 90)), bb((-0.265, -0.105, 0.42), (0.265, 0.105, 0.50), a, b=0.006), bb((-0.262, -0.125, 0.162), (0.262, 0.125, 0.176), m, b=0.002), bb((-0.250, -0.082, 0.50), (0.250, 0.082, 0.565), 'block', b=0.018, seg=3), bb((-0.258, -0.092, 0.498), (0.258, 0.092, 0.507), a, b=0.001))
    add([[cy(0.014, 0.016, (x, y, 0.572 if abs(y) < 0.01 else 0.512), 'steel', n=6) for x in (-0.20, 0, 0.20)] for y in (0, -0.086, 0.086)], lt([(0, 0), (0.026, 0), (0.026, 0.010), (0.021, 0.012), (0.021, 0.024), (0, 0.026)], (0.13, 0.02, 0.565), 'capyel', n=16), [bb((-0.27 + i * 0.09, -0.121, 0.19), (-0.262 + i * 0.09, -0.112, 0.40), m, b=0.002) for i in range(7)], [bb((-0.27 + i * 0.09, 0.112, 0.19), (-0.262 + i * 0.09, 0.121, 0.40), m, b=0.002) for i in range(7)], [lt([(0, 0), (0.024, 0), (0.024, 0.004), (0.018, 0.0045), (0.016, 0.001), (0, 0.001)], (-0.18 + i * 0.12, -0.115, 0.30), 'rusty', (90, 0, 0), 14) for i in range(4)])
    # exhaust manifold in front, intake behind, belt side on the right
    for i in range(4): x = -0.195 + i * 0.13; add(tb(curve([(x, -0.10, 0.455), (x, -0.155, 0.450), (x * 0.55, -0.185, 0.395), (x * 0.25, -0.19, 0.34)], 4), 0.021, 'rusty', 9), bx((0.060, 0.010, 0.055), (x, -0.108, 0.455), 'rusty', b=0.003), tb(curve([(x, 0.10, 0.460), (x, 0.165, 0.475), (x * 0.9, 0.205, 0.525)], 4), 0.020, a, 9), lt([(0.0, 0), (0.0105, 0), (0.0105, 0.018), (0.006, 0.020), (0.006, 0.055), (0, 0.056)], (x, -0.052, 0.556), 'rubber', (24, 0, 0), 9), tb(curve([(x, -0.075, 0.607), (x - 0.02, -0.045, 0.632), (-0.21 - i * 0.012, 0.02 + i * 0.004, 0.612 + i * 0.006), (-0.300 + DIST[i][0], 0.030 + DIST[i][1], 0.575)], 4), 0.0045, 'lead', 6))
    add(tb([(-0.05, -0.19, 0.345), (0.0, -0.19, 0.30), (0.0, -0.17, 0.235)], 0.028, 'rusty', 10), lt([(0.026, 0), (0.046, 0), (0.046, 0.009), (0.026, 0.009)], (0, -0.17, 0.228), 'rusty', n=10), loft([(-0.235, 0.0, 0.058, 0.052), (0.235, 0.0, 0.058, 0.052)], a, 14) if 0 else tb([(-0.225, 0.212, 0.545), (0.225, 0.212, 0.545)], 0.034, a, 14), lt([(0.026, 0), (0.042, 0), (0.042, 0.03), (0.036, 0.032)], (-0.225, 0.212, 0.545), a, (0, -90, 0), 16))
    pul = lambda y, z, R_, k='steel', x=0.300: [lt([(0, 0.0), (R_ * 0.4, 0.0), (R_ * 0.5, 0.004), (R_ * 0.85, 0.002), (R_, 0.0), (R_ - 0.007, 0.010), (R_, 0.020), (R_ * 0.8, 0.021), (0, 0.021)], (x - 0.010, y, z), k, (0, 90, 0), 24), cy(0.010, 0.03, (x + 0.012, y, z), 'steel', (0, 90, 0), 6)]
    ps = ((0.0, 0.185, 0.072), (0.0, 0.405, 0.055), (-0.135, 0.36, 0.036), (0.13, 0.31, 0.040)); add([pul(*q) for q in ps], bb((0.262, -0.09, 0.12), (0.286, 0.09, 0.50), a, b=0.005), cy(0.060, 0.12, (0.215, -0.145, 0.36), a, (0, 90, 0), 20, 0.006), cy(0.048, 0.10, (0.215, 0.135, 0.31), 'black', (0, 90, 0), 18, 0.005), cy(0.048, 0.095, (0.06, -0.158, 0.235), 'orange' if 0 else 'blue', (90, 0, 0), 20, 0.006), lt([(0, 0), (0.145, 0), (0.152, 0.004), (0.152, 0.018), (0.145, 0.020), (0.060, 0.020), (0.045, 0.012), (0, 0.012)], (-0.272, 0, 0.215), 'steel', (0, -90, 0), 40))
    hull = [(0.0, 0.110), (0.055, 0.135), (0.170, 0.30), (0.170, 0.33), (0.045, 0.450), (-0.03, 0.455), (-0.168, 0.375), (-0.168, 0.345), (-0.06, 0.140)]; add(tb([(0.300, y, z) for y, z in hull], 1.0, 'rubber', closed=True, profile=[(0.009, 0.003), (-0.009, 0.003), (-0.009, -0.003), (0.009, -0.003)], up=(1, 0, 0))); add(lt([(0, 0), (0.030, 0), (0.030, 0.030), (0.034, 0.032), (0.034, 0.052), (0.026, 0.060), (0, 0.062)], (-0.300, 0.030, 0.49), 'black', n=16), [lt([(0, 0), (0.0075, 0), (0.0075, 0.022), (0, 0.023)], (-0.300 + x, 0.030 + y, 0.548), 'rubber', n=7) for x, y in DIST + [(0, 0)]], cy(0.012, 0.10, (-0.300, 0.030, 0.45), a, n=10), tb([(0.02, -0.112, 0.26), (0.015, -0.128, 0.42), (0.03, -0.118, 0.585)], 0.0045, 'steel', 6), tb([(0.03 + 0.014 * math.cos(t), -0.118, 0.600 + 0.016 * math.sin(t)) for t in np.linspace(0, math.tau, 9)[:-1]], 0.0032, 'capyel', 5, closed=True)); return flat([list(q) for q in out])

def jack(zm=0.105, z1=0.188, xa=0.145, crank=-0.060):
    """a scissor jack: zm the height of its screw, z1 of its upper pins"""
    m = L('olivepaint'); b = plate([(-0.075, 0), (0.075, 0), (0.060, 0.012), (-0.060, 0.012)], 0.075, m, b=0.002); z0 = 0.022
    arm = lambda x0, z, x1, z_: [tb([(x0, s * 0.020, z), (x1, s * 0.020, z_)], 1.0, m, profile=[(0.0135, 0.0018), (-0.0135, 0.0018), (-0.0135, -0.0018), (0.0135, -0.0018)], up=(0, 1, 0)) for s in (1, -1)]; pin = lambda x, z: [cy(0.0065, 0.058, (x, 0, z), 'steel', (90, 0, 0), 10), lt([(0, 0), (0.010, 0), (0.009, 0.004), (0, 0.005)], (x, -0.029, z), 'steel', (90, 0, 0), 8)]
    P = [b, [bb((-0.045, s * 0.030 - 0.0018, 0.010), (0.045, s * 0.030 + 0.0018, 0.042), m, b=0) for s in (1, -1)], arm(-0.028, z0 + 0.006, -xa, zm), arm(0.028, z0 + 0.006, xa, zm), arm(-xa, zm, -0.024, z1), arm(xa, zm, 0.024, z1), [pin(x, z) for x, z in ((-0.028, z0 + 0.006), (0.028, z0 + 0.006), (-0.024, z1), (0.024, z1), (-xa, zm), (xa, zm))], bx((0.09, 0.055, 0.010), (0, 0, z1 + 0.018), m, b=0.002), [bx((0.09, 0.008, 0.012), (0, s * 0.022, z1 + 0.027), m, b=0.002) for s in (1, -1)], [bb((-0.035, s * 0.028 - 0.0018, z1 - 0.012), (0.035, s * 0.028 + 0.0018, z1 + 0.016), m, b=0) for s in (1, -1)]]
    n = int((2 * xa - 0.03) / 0.0086); P += [cy(0.0065, 2 * xa + 0.07, (0.0, 0, zm), 'steel', (0, 90, 0), 10), [lt([(0.0065, 0), (0.0080, 0.0015), (0.0065, 0.003)], (0.015 - xa + i * 0.0086, 0, zm), 'steel', (0, 90, 0), 8) for i in range(n)], [bx((0.022, 0.034, 0.024), (s * xa, 0, zm), 'steel', b=0.003) for s in (1, -1)], tb([(xa + 0.035, 0, zm), (xa + 0.060, 0, zm)], 0.008, 'steel', 8)]
    e = xa + 0.055; dy, dz = (0, crank) if crank < 0 else (-crank, 0); return flat(P + [tb(bend([(e, 0, zm), (e + 0.035, 0, zm), (e + 0.035, dy, zm + dz), (e + 0.100, dy, zm + dz)], 0.012), 0.0045, 'steel', 7)])


def fins():
    p = os.path.join(WORK, 'fins.png'); n = 512; y, x = np.mgrid[0:n, 0:n]; f = 0.35 + 0.65 * np.abs(np.sin(y * math.pi / 6.0 + np.sin(x * math.pi / 16) * 1.2)); t = (x % 32) < 5; r = np.random.default_rng(2).random((n // 8, n // 8)); r = np.asarray(Image.fromarray((r * 255).astype(np.uint8)).resize((n, n), Image.BICUBIC), float) / 255
    c = np.where(t[..., None], np.array([0.42, 0.41, 0.38]), f[..., None] * np.array([0.27, 0.26, 0.24])) * (0.7 + 0.5 * r[..., None]); c = c + (np.array([0.36, 0.29, 0.20]) - c) * np.clip((r - 0.62) * 2, 0, 0.7)[..., None]; Image.fromarray((c.clip(0, 1) * 255).astype(np.uint8)).save(p); return pic_look('fins', p, 0.8, dirt=dict(color='#3a2f22', k=0.6, dist=0.02, haze=0.5))


def radiator():
    """64 cm wide, 40 high, on z = 0; its core faces -y, the fan is behind"""
    fl = fins(); W = 0.32; core = sheet(lambda u, v: (-W + 0.045 + (2 * W - 0.09) * u, -0.018, 0.02 + 0.34 * v), 1, 1, fl, (1.5, 1.0)); back = sheet(lambda u, v: (W - 0.045 - (2 * W - 0.09) * u, 0.018, 0.02 + 0.34 * v), 1, 1, fl, (1.5, 1.0))
    if core.data.polygons[0].normal.y > 0: core.data.flip_normals()
    if back.data.polygons[0].normal.y < 0: back.data.flip_normals()
    k = 'bayblack'; P = [core, back, [bb((min(s * W, s * (W - 0.05)), -0.026, 0.005), (max(s * W, s * (W - 0.05)), 0.026, 0.375), k, b=0.008, seg=2) for s in (1, -1)], bb((-W + 0.04, -0.022, 0.358), (W - 0.04, 0.022, 0.374), 'alu', b=0.002), bb((-W + 0.04, -0.022, 0.006), (W - 0.04, 0.022, 0.022), 'alu', b=0.002)]
    x = W - 0.028; P += [lt([(0.0, 0.370), (0.022, 0.370), (0.022, 0.392), (0.029, 0.394), (0.029, 0.397), (0.0, 0.397)], (x, 0, 0), 'alu', n=18), lt([(0.0, 0.397), (0.034, 0.397), (0.036, 0.400), (0.034, 0.408), (0.020, 0.411), (0.018, 0.415), (0, 0.416)], (x, 0, 0), 'steel', n=22), [bx((0.018, 0.020, 0.005), (x + s * 0.040, 0, 0.4025), 'steel', b=0.0015) for s in (1, -1)], apply(sticker('hot', 0.034, 0.024, (0, 0, 0)), T(x, 0, 0.4168) @ R(-90, 0, 0)), tb([(x, 0.02, 0.388), (x, 0.05, 0.386), (x - 0.02, 0.07, 0.33)], 0.0045, 'rubber', 6)]
    P += [lt([(0.0, 0), (0.020, 0), (0.020, 0.045), (0.024, 0.047), (0.024, 0.055)], (-W + 0.028, 0.02, 0.325), k, (-90, 0, 0), 14), lt([(0.0, 0), (0.020, 0), (0.020, 0.045), (0.024, 0.047), (0.024, 0.055)], (W - 0.028, 0.02, 0.055), k, (-90, 0, 0), 14)]
    # shroud, motor and fan
    n = 28; R0 = 0.155; ring = lt([(R0 + 0.035, 0.0), (R0 + 0.010, 0.022), (R0, 0.024), (R0, 0.062), (R0 + 0.006, 0.062), (R0 + 0.006, 0.028)], (0.02, 0.022, 0.185), k, (-90, 0, 0), n); P += [ring, [bb((0.02 - 0.010 + dx, 0.066, 0.185 - 0.0 if 0 else 0.03), (0.02 + 0.010 + dx, 0.074, 0.34), k, b=0.002) for dx in (-0.05, 0.05)], lt([(0, 0.0), (0.045, 0.0), (0.045, 0.050), (0.030, 0.062), (0, 0.064)], (0.02, 0.050, 0.185), 'steel', (-90, 0, 0), 16)]
    for i in range(6): P.append(apply(sheet(lambda u, v: ((0.045 + 0.105 * v), (0.018 - 0.028 * u) * (1 - 0.3 * v), (u - 0.5) * (0.055 + 0.03 * v) + 0.012 * v), 3, 3, L(k), (0.1, 0.1), thick=0.002), T(0.02, 0.046, 0.185) @ R(0, i * 60, 0)))
    # the cross member it hangs from, with the hood's catch
    return flat(P + [bb((-0.40, -0.034, 0.380), (0.40, -0.002 - 0.004, 0.399), 'bayblack', b=0.004) if 0 else bb((-0.42, -0.062, 0.372), (0.25, -0.020, 0.396), 'bayblack', b=0.004), bb((0.25, -0.062, 0.372), (0.42, -0.030, 0.396), 'bayblack', b=0.004), [lt([(0, 0), (0.009, 0), (0.009, 0.006), (0, 0.007)], (q, -0.045, 0.396), 'steel', n=6) for q in (-0.36, -0.18, 0.18, 0.36)], bb((-0.030, -0.058, 0.394), (0.030, -0.026, 0.412), 'steel', b=0.003), tb(bend([(-0.012, -0.044, 0.410), (-0.012, -0.044, 0.424), (0.014, -0.044, 0.424)], 0.006), 0.004, 'steel', 6)])


def airbox():
    """in the engine's own place: a box at the left end with a ribbed hose to the throttle"""
    k = 'bayblack'; P = [bb((-0.545, -0.060, 0.330), (-0.345, 0.190, 0.470), k, b=0.012, seg=2), bb((-0.551, -0.066, 0.462), (-0.339, 0.196, 0.478), k, b=0.004), bb((-0.540, -0.055, 0.474), (-0.350, 0.185, 0.535), k, b=0.020, seg=3), [bb((-0.530 + i * 0.030, -0.045, 0.533), (-0.522 + i * 0.030, 0.10, 0.541), k, b=0.002) for i in range(6)], [bb((x - 0.008, y - 0.008, 0.452), (x + 0.008, y + 0.008, 0.496), 'steel', b=0.002) for x, y in ((-0.445, -0.066), (-0.551, 0.06), (-0.339, 0.0))], sticker('form', 0.07, 0.09, (0, 0, 0)) and None]
    path = curve([(-0.370, 0.150, 0.505), (-0.330, 0.165, 0.515), (-0.285, 0.200, 0.545), (-0.235, 0.212, 0.545)], 8); P.append(tb(path, [0.040 if i % 2 else 0.034 for i in range(len(path))], 'rubber', 12)); P += [lt([(0.043, 0), (0.0455, 0.002), (0.0455, 0.010), (0.043, 0.012)], (-0.246, 0.212, 0.545), 'steel', (0, 90, 0), 18), tb(curve([(-0.44, -0.05, 0.40), (-0.44, -0.13, 0.41), (-0.42, -0.24, 0.40)], 5), 0.034, k, 12)]; return flat(P)


def bottle_w():
    c = look_of('pewhite', color='#b9b7a6', rough=0.5, dirt=D_(0.8, 0.04, 0.6, '#5a4c36')); return flat([bb((-0.075, -0.06, 0.0), (0.075, 0.06, 0.17), c, b=0.018, seg=3), lt([(0.034, 0.165), (0.030, 0.19), (0.026, 0.205), (0.026, 0.215)], (0.02, 0, 0), c, n=16), lt([(0.0305, 0.208), (0.031, 0.210), (0.031, 0.226), (0.028, 0.229), (0, 0.230)], (0.02, 0, 0), 'blue', n=18), cy(0.022, 0.06, (-0.05, -0.066, 0.05), 'black', n=12), tb(curve([(-0.05, -0.066, 0.08), (-0.06, -0.03, 0.2), (-0.03, 0.09, 0.23)], 5), 0.0045, 'rubber', 5)])


def tank():
    c = look_of('petank', color='#a8a184', rough=0.45, dirt=D_(0.8, 0.04, 0.55, '#5a4c36')); return flat([bb((-0.09, -0.055, 0.0), (0.09, 0.055, 0.055), look_of('coolant', color='#4d6a3a', rough=0.4, dirt=D_(0.7, 0.04, 0.5)), b=0.014, seg=2), bb((-0.0905, -0.0555, 0.045), (0.0905, 0.0555, 0.125), c, b=0.018, seg=3), bb((-0.091, -0.0565, 0.052), (0.091, 0.0565, 0.060), c, b=0.002), lt([(0.026, 0.12), (0.026, 0.140), (0.033, 0.141), (0.034, 0.160), (0.030, 0.164), (0, 0.165)], (0.03, 0, 0), 'black', n=18)])


def booster():
    """on the firewall: its flange at y = 0, reaching to -y"""
    return flat([lt([(0.0, 0.0), (0.095, 0.0), (0.108, 0.018), (0.112, 0.030), (0.118, 0.032), (0.118, 0.038), (0.112, 0.040), (0.104, 0.062), (0.070, 0.086), (0.0, 0.090)], (0, 0, 0), 'bayblack', (90, 0, 0), 28), cy(0.024, 0.13, (0, -0.150, 0), 'alu', (90, 0, 0), 14), bb((-0.030, -0.205, 0.022), (0.030, -0.110, 0.070), look_of('pewhite', color='#b9b7a6', rough=0.5), b=0.010, seg=2), lt([(0.0, 0.066), (0.024, 0.066), (0.024, 0.084), (0.020, 0.087), (0, 0.088)], (0, -0.158, 0), 'capyel', n=16), [tb(curve([(0.024 * s, -0.13 - 0.03 * i, 0.0), (0.06 * s, -0.13 - 0.03 * i, -0.03), (0.075 * s, -0.06, -0.10)], 4), 0.0028, 'steel', 5) for i, s in enumerate((1, -1))]])


def fusebox(): return flat([bb((-0.055, -0.10, 0.0), (0.055, 0.10, 0.05), 'bayblack', b=0.004), bb((-0.060, -0.105, 0.046), (0.060, 0.105, 0.078), 'bayblack', b=0.010, seg=2), apply(sticker('breakers', 0.05, 0.12, (0, 0, 0)), T(0, 0, 0.0785) @ R(-90, 0, 0))])
def strutcap(): return flat([lt([(0.0, 0.0), (0.082, 0.0), (0.080, 0.006), (0.050, 0.016), (0.030, 0.018), (0.026, 0.028), (0, 0.030)], (0, 0, 0), 'bayblack', n=20), [lt([(0, 0), (0.008, 0), (0.008, 0.008), (0.004, 0.009), (0.004, 0.018), (0, 0.018)], (0.062 * math.cos(a), 0.062 * math.sin(a), 0.004), 'steel', n=6) for a in (0.5, 2.6, 4.7)]])
def traybox(): return flat([bb((-0.140, -0.095, -0.012), (0.140, 0.095, 0.0), 'bayblack', b=0.002), [bb((min(s * 0.134, s * 0.140), -0.095, 0), (max(s * 0.134, s * 0.140), 0.095, 0.022), 'bayblack', b=0.001) for s in (1, -1)], [bb((-0.140, min(s * 0.089, s * 0.095), 0), (0.140, max(s * 0.089, s * 0.095), 0.022), 'bayblack', b=0.001) for s in (1, -1)], bb((-0.05, -0.05, -0.10), (0.05, 0.05, -0.01), 'bayblack', b=0.004), [lt([(0.0, 0), (0.008, 0), (0.008, 0.007), (0, 0.008)], (0, y, 0.0), 'rusty', n=6) for y in (-0.05, 0.05)]])


def battery():
    k = L('black'); return flat([bb((-0.13, -0.086, 0.0), (0.13, 0.086, 0.175), k, b=0.004, seg=2), bb((-0.134, -0.090, 0.172), (0.134, 0.090, 0.196), 'grey', b=0.003), [lt([(0, 0), (0.0145, 0), (0.0145, 0.005), (0.012, 0.007), (0, 0.007)], (-0.09 + i * 0.036, 0.025, 0.196), k, n=12) for i in range(6)], [lt([(0, 0), (0.0145, 0), (0.0145, 0.003), (0.0095, 0.004), (0.0085, 0.021), (0, 0.022)], (x, -0.050, 0.196), 'alu', n=12) for x in (-0.095, 0.095)], bx((0.030, 0.030, 0.003), (0.095, -0.050, 0.1975), 'red', b=0), sticker('batt', 0.105, 0.095, (0.05, -0.0868, 0.09)), sticker('form', 0.055, 0.085, (-0.06, -0.0868, 0.09)), apply(sticker('hot', 0.09, 0.03, (0, 0, 0)), T(0.0, 0.066, 0.1965) @ R(-90, 0, 0))])


def hub():
    """for a 32 cm wheel; the axle along x, outer side to +x"""
    X = (0, 90, 0); a = lambda pr, lk, n=36: lt(pr, (0, 0, 0), lk, X, n); d = look_of('discface', color='#6d6a66', rough=0.38, metal=0.95, rust=dict(k=0.42, scale=16), dirt=D_(0.5, 0.02, 0.35, '#3a2a1c')); P = [a([(0.066, 0.004), (0.134, 0.004), (0.136, 0.002), (0.136, -0.018), (0.134, -0.020), (0.066, -0.020)], d, 48), a([(0.080, 0.002), (0.078, 0.030), (0.074, 0.034), (0.034, 0.034), (0.034, 0.030), (0.030, 0.030), (0.030, 0.056), (0.026, 0.062), (0, 0.063)], 'rusty', 30), a([(0.0, -0.030), (0.142, -0.030), (0.146, -0.028), (0.146, -0.020), (0.143, -0.020), (0.140, -0.027), (0, -0.027)], 'bayblack', 36), a([(0.040, -0.030), (0.040, -0.075), (0.026, -0.085), (0.026, -0.15), (0, -0.15)], 'rusty', 16)]
    for i in range(5): t = math.tau * i / 5 + 0.3; P.append(lt([(0.0, 0), (0.0062, 0), (0.0062, 0.027), (0.005, 0.030), (0, 0.030)], (0.033, 0.050 * math.sin(t), 0.050 * math.cos(t)), 'steel', X, 8))
    arc = lambda r0, r1, a0, a1, n=9: [(r1 * math.cos(math.radians(a0 + (a1 - a0) * i / n)), r1 * math.sin(math.radians(a0 + (a1 - a0) * i / n))) for i in range(n + 1)] + [(r0 * math.cos(math.radians(a1 - (a1 - a0) * i / n)), r0 * math.sin(math.radians(a1 - (a1 - a0) * i / n))) for i in range(n + 1)]
    cal = plate(arc(0.092, 0.158, 25, 80), 0.062, L('block'), b=0.006, seg=2, rot=(0, 0, 90), at=(-0.008, 0, 0)); P += [cal, [cy(0.018, 0.03, (-0.050, math.cos(math.radians(t)) * 0.122, math.sin(math.radians(t)) * 0.122), 'steel', X, 12) for t in (42, 64)], tb(curve([(-0.055, 0.10, 0.11), (-0.10, 0.12, 0.16), (-0.15, 0.08, 0.20)], 5), 0.006, 'rubber', 6), bb((-0.10, -0.035, -0.12), (-0.045, 0.035, 0.12), 'rusty', b=0.012, seg=2)]; return flat(P)


PATCH = {'hose': 'rubber', 'red': 'red', 'wire': 'black', 'alloy': 'alu'}
PARTS = dict(engine=(engine, 4300), airbox=(airbox, 900), radiator=(radiator, 1700), washer=(bottle_w, 420), tank=(tank, 420), booster=(booster, 620), fuse=(fusebox, 200), strut=(strutcap, 200), tray=(traybox, 150), battery=(battery, 520), hub=(hub, 1150), jack=(lambda: jack(0.0555, 0.088, 0.1655, 0.06), 1900))
STORE = os.path.join(WORK, 'car_bay.pickle')


def main(argv):
    clear(); objs = []; at = {}
    for i, (k, (f, n)) in enumerate(PARTS.items()):
        o = join(f()); decimate(o, n); smooth(o, 38); mark(o, i); at[k] = (i % 4 * 1.4, i // 4 * 1.4, 0.4 if k == 'hub' else 0.0); apply(o, T(*at[k])); objs.append(o); print(k, tris(o), flush=True)
    if '--preview' in argv:
        for k in ('engine', 'radiator'): pass
        preview(objs, os.path.join(SCRATCH, 'obj', 'pp', 'car_bay'), ((0.25, -1, 0.75, 0.62), (-0.6, 0.8, 0.8, 0.62)), (1000, 800), 14, 0.7, 1); return
    for i, (k, lk) in enumerate(PATCH.items()): o = bx((0.30, 0.02, 0.10), (0, 0, 0), lk, b=0); mark(o, 100 + i); at[k] = (i * 0.8, 5.0, 0.4); apply(o, T(*at[k])); objs.append(o)
    o = join(objs); bake(o, 'car_bay', 1024, 6, ao_dist=0.10, margin=0.0025); out = {}
    for i, k in list(enumerate(PARTS)) + [(100 + i, k) for i, k in enumerate(PATCH)]:
        p = mesh_data(o, i)[0]; x, y, z = at[k]; p['pos'] = p['pos'] - np.array((x, z, -y), np.float32); out[k] = p
    for k in PATCH:                                              # the largest rectangle of the patch, a little inside its edges
        p = out[k]; q = np.abs(p['nor'][:, 2]) > 0.9; u = p['uv'][q & (p['nor'][:, 2] > 0)]; lo, hi = u.min(0), u.max(0); d = (hi - lo) * 0.12; out[k] = (lo + d, hi - d)
    pickle.dump(out, open(STORE, 'wb')); write_credits()
    write_glb(os.path.join(MODELS, 'cars', 'jack.glb'), [('body', [out['jack']])]); report('jack', [('body', [out['jack']])])


# ------------------------------------------------------------------ into a car (game space from here on: x left, y up, z forward)
_store = None
def store():
    global _store
    if _store is None: _store = pickle.load(open(STORE, 'rb'))
    return _store


def put(p, at, k=1.0, yaw=0.0, flip=False):
    a = math.radians(yaw); M = np.array(((math.cos(a), 0, math.sin(a)), (0, 1, 0), (-math.sin(a), 0, math.cos(a))), np.float32); q = {**p, 'pos': (p['pos'] * k) @ M.T + np.array(at, np.float32), 'nor': p['nor'] @ M.T}
    if flip: q['pos'] = q['pos'] * (-1, 1, 1); q['nor'] = q['nor'] * (-1, 1, 1); q['idx'] = q['idx'].reshape(-1, 3)[:, ::-1].reshape(-1)
    return q


def spot(at, l, k=1.0, yaw=0.0):
    a = math.radians(yaw); x, y, z = np.array(l) * k; return (at[0] + x * math.cos(a) + z * math.sin(a), at[1] + y, at[2] - x * math.sin(a) + z * math.cos(a))


def pipe(path, r, patch, n=8, sub=4):
    """a hose or a cable along points, wearing one of the patches"""
    P = np.array(curve([tuple(p) for p in path], sub), np.float64); lo, hi = store()[patch]; T_ = np.gradient(P, axis=0); T_ /= np.linalg.norm(T_, axis=1, keepdims=True); up = np.array((0.0, 1.0, 0.0)); pos, nor, uv = [], [], []; L_ = np.concatenate([[0], np.cumsum(np.linalg.norm(np.diff(P, axis=0), axis=1))])
    a = np.cross(T_[0], up); a = a if np.linalg.norm(a) > 0.2 else np.cross(T_[0], (1.0, 0, 0))
    for i in range(len(P)):
        a = a - T_[i] * (a @ T_[i]); a /= np.linalg.norm(a); b = np.cross(T_[i], a)
        for j in range(n + 1): t = math.tau * j / n; m = a * math.cos(t) + b * math.sin(t); pos.append(P[i] + m * r); nor.append(m); uv.append((lo[0] + (hi[0] - lo[0]) * abs(1 - (L_[i] / 0.35) % 2), lo[1] + (hi[1] - lo[1]) * j / n))
    ix = []
    for i in range(len(P) - 1):
        for j in range(n): a0 = i * (n + 1) + j; ix += [a0, a0 + n + 1, a0 + 1, a0 + 1, a0 + n + 1, a0 + n + 2]
    pos, nor, ix = np.array(pos, np.float32), np.array(nor, np.float32), np.array(ix, np.uint32); q = ix.reshape(-1, 3); f = np.cross(pos[q[:, 1]] - pos[q[:, 0]], pos[q[:, 2]] - pos[q[:, 0]])
    if (f * nor[q[:, 0]]).sum() < 0: ix = q[:, ::-1].reshape(-1)
    return {'mat': 'car_bay', 'pos': pos, 'nor': nor, 'uv': np.array(uv, np.float32), 'col': None, 'idx': ix}


def merge(ps):
    off = np.cumsum([0] + [len(p['pos']) for p in ps[:-1]]); return {'mat': 'car_bay', **{k: np.concatenate([p[k] for p in ps]).astype(np.float32) for k in ('pos', 'nor', 'uv')}, 'col': None, 'idx': np.concatenate([p['idx'] + o for p, o in zip(ps, off)])}


# engine: (x, height of its zero, z), scale, turn; everything else its own (x, y, z)
LAY = {
    'sedan': dict(engine=((0.03, 0.245, 1.52), 0.88, 0), radiator=((0.0, 0.335, 2.095), 1.0), battery=(0.47, 0.50, 1.93), washer=(-0.50, 0.50, 1.95), booster=(0.36, 0.665, 1.07), tank=(-0.40, 0.58, 1.15), fuse=(0.455, 0.60, 1.60), strut=(0.605, 0.742, 1.36), hub=1.0),
    'hatchback': dict(engine=((0.03, 0.250, 1.455), 0.86, 0), radiator=((0.0, 0.330, 1.885), 0.95), battery=(0.44, 0.47, 1.77), washer=(-0.46, 0.47, 1.79), booster=(0.36, 0.665, 1.045), tank=(-0.40, 0.58, 1.11), fuse=(0.455, 0.60, 1.42), strut=(0.590, 0.722, 1.24), hub=0.97),
    'pickup': dict(engine=((0.0, 0.445, 1.80), 0.96, -90), radiator=((0.0, 0.550, 2.42), 1.12), battery=(0.47, 0.78, 2.28), washer=(-0.50, 0.76, 2.28), booster=(0.36, 0.935, 1.285), tank=(-0.42, 0.80, 1.45), fuse=(0.455, 0.88, 1.62), strut=(0.665, 0.902, 1.72), hub=1.2),
    'van': dict(engine=((0.0, 0.455, 2.015), 0.90, -90), radiator=((0.0, 0.560, 2.435), 1.05), battery=(0.46, 0.74, 2.36), washer=(-0.47, 0.74, 2.36), booster=(0.34, 0.90, 2.045), tank=(-0.40, 0.86, 2.13), fuse=(0.50, 0.86, 2.16), strut=None, hub=1.1)}
LAY['police'] = LAY['sedan']


def place(v, s0):
    """(bay, battery, hub, what one looks at) for one car; s0 = where its firewall stands"""
    A = store(); q = LAY[v]; at, k, yaw = q['engine']; E = lambda l: spot(at, l, k, yaw); ra, rk = q['radiator']; Q = lambda l: spot(ra, l, rk); P = [put(A['engine'], at, k, yaw), put(A['airbox'], at, k, yaw), put(A['radiator'], ra, rk)]
    b = q['battery']; w = q['washer']; P += [put(A['tray'], b), put(A['washer'], w), put(A['booster'], q['booster']), put(A['tank'], q['tank'], 1.0, 90 if v != 'van' else 0), put(A['fuse'], q['fuse'])]
    if q['strut']: x, y, z = q['strut']; P += [put(A['strut'], (s * x, y, z)) for s in (1, -1)]
    # hoses: radiator to engine, engine to firewall; cables
    t0, t1 = Q((-0.292, 0.325, -0.07)), E((-0.285, 0.455, 0.03)) if yaw == 0 else E((0.285, 0.470, 0.05)); P.append(pipe([t0, (t0[0], t0[1] + 0.01, t0[2] - 0.05), ((t0[0] * 0.65 + t1[0] * 0.35), max(t0[1], t1[1]) + 0.02, t0[2] * 0.45 + t1[2] * 0.55), (t1[0] - (0.04 if yaw == 0 else 0), t1[1], t1[2] + 0.03), t1], 0.021, 'hose', 10, 5))
    t0, t1 = Q((0.292, 0.055, -0.07)), E((0.27, 0.20, 0.10)) if yaw == 0 else E((0.30, 0.25, -0.05)); P.append(pipe([t0, (t0[0], t0[1], t0[2] - 0.05), (t1[0] + 0.05, t1[1], (t0[2] + t1[2]) / 2), t1], 0.021, 'hose', 8, 4))
    fy = E((0, 0.50, 0))[1]
    for i in (0, 1): e = E((-0.20 + i * 0.05, 0.44 + i * 0.03, -0.12)) if yaw == 0 else E((-0.24, 0.47, -0.05 - i * 0.05)); P.append(pipe([e, (e[0] - 0.02, e[1] + 0.03, e[2] - 0.05), (-0.16 - i * 0.05, fy + 0.02, s0 + 0.05), (-0.16 - i * 0.05, fy + 0.02, s0 - 0.01)], 0.0115, 'hose', 7, 4))
    pos, neg = (b[0] + 0.095, b[1] + 0.205, b[2] + 0.05), (b[0] - 0.095, b[1] + 0.205, b[2] + 0.05); f = q['fuse']; tr = lambda p, d: [p, (p[0], p[1] + 0.022, p[2] - 0.015)] + d
    P += [pipe(tr(pos, [(pos[0] + 0.03, pos[1] + 0.005, pos[2] - 0.10), (f[0] + 0.03, f[1] + 0.07, f[2] + 0.16), (f[0], f[1] + 0.04, f[2] + 0.10)]), 0.0065, 'red', 7), pipe(tr(neg, [(neg[0] - 0.04, neg[1] - 0.02, neg[2] - 0.06), (neg[0] - 0.05, neg[1] - 0.18, neg[2] - 0.10), (neg[0] - 0.08, neg[1] - 0.30, neg[2] - 0.12)]), 0.0065, 'wire', 7)]
    for p in (pos, neg): P.append(pipe([(p[0], p[1] - 0.006, p[2]), (p[0], p[1] + 0.006, p[2])], 0.0165, 'alloy', 10, 2))
    y = f[1] + 0.05
    for s in (1, -1): P.append(pipe([(s * 0.50, y + 0.02, s0), (s * 0.505, y, s0 + (0.05 if v == 'van' else 0.18)), (s * 0.505, y - 0.01, (s0 + ra[2]) / 2), (s * 0.50, y - 0.04, ra[2] - 0.12), (s * 0.44, ra[1] + 0.33, ra[2] - 0.02)], 0.0085, 'wire', 6, 4))
    P.append(pipe([(f[0], f[1] + 0.03, f[2] - 0.10), (0.40, fy + 0.03, s0 + 0.10), (0.1, fy + 0.05, s0 + 0.03), (-0.35, fy + 0.03, s0 + 0.03)], 0.010, 'wire', 6, 4)); P.append(pipe([(f[0] - 0.05, f[1] + 0.03, f[2]), E((0.18, 0.53, -0.10)) if yaw == 0 else E((0.1, 0.53, 0.10)), E((-0.1, 0.53, -0.115)) if yaw == 0 else E((-0.12, 0.53, 0.11))], 0.0065, 'wire', 6, 5))
    m = merge(P); tri = m['idx'].reshape(-1, 3); cz = m['pos'][tri][:, :, 2].mean(1); m['idx'] = tri[cz > s0 - 0.012].reshape(-1); used = np.unique(m['idx']); re_ = np.full(len(m['pos']), -1, np.int64); re_[used] = np.arange(len(used)); m = {**m, **{a: m[a][used] for a in ('pos', 'nor', 'uv')}, 'idx': re_[m['idx']].astype(np.uint32)}
    r3 = lambda p: [round(float(x), 3) for x in p]; pts = {'battery': r3((b[0], b[1] + 0.20, b[2])), 'radiator': r3(Q((0.292, 0.41, 0))), 'oil': r3(E((0.13, 0.59, -0.02))), 'plugs': r3(E((0.0, 0.60, 0.05)))}
    return m, put(A['battery'], b), put(A['hub'], (0, 0, 0), q['hub']), pts


if __name__ == '__main__': main(sys.argv[1:])
