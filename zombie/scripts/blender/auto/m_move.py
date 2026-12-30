"""Tables, bins, the town hoist, and everything that is drawn by the hundred: line, bends, trestles, goods, stakes."""
from mk import *
import mk
from m_make import rollers, plinth
PH = 0.78

def feet(m, w, d, y, mat='timber', t=0.09):
    for x in (-w, w):
        for z in (-d, d): m.box((t, y + 1.2, t), (x, (y - 1.2) / 2, z), mat, b=0.009, rot=(rnd.uniform(-0.01, 0.01), 0, rnd.uniform(-0.01, 0.01)), long=0.7)

def turntable(name, arrow):
    m = Model(name); m.part('feet'); feet(m, 0.54, 0.54, 0.60)
    m.part('brace')
    for s in (-1, 1): m.box((1.16, 0.10, 0.035), (0, 0.30, s * 0.60), 'timber', b=0.005, rot=(0, 0, s * 0.18)); m.box((0.035, 0.10, 1.16), (s * 0.60, 0.42, 0), 'timber', b=0.005)
    m.part('frame')
    for s in (-1, 1): m.box((1.36, 0.12, 0.07), (0, 0.60, s * 0.62), 'timber', b=0.008); m.box((0.07, 0.12, 1.18), (s * 0.64, 0.60, 0), 'timber', b=0.008)
    m.box((1.24, 0.035, 1.24), (0, 0.645, 0), 'steel', b=0.005, long=0.5); m.bolts([(x, 0.663, z) for x in (-0.55, 0.55) for z in (-0.55, 0.55)], r=0.016)
    m.part('rails')
    for a in range(4):
        M = Matrix.Rotation(a * TAU / 4, 4, 'Y')
        for x in (-0.44, 0.44): m.box((0.04, 0.12, 0.26), (x, 0.735, 0.82), 'rust', M=M, b=0.004)
        for z in (0.76, 0.90): m.cyl(0.038, 0.84, M @ V((0, PH - 0.04, z)), 'steel', axis=tuple(M.to_3x3() @ V((1, 0, 0))), n=12, b=0.004)
        for x in (-0.44, 0.44): m.bar(M @ V((x, 0.70, 0.90)), M @ V((x * 1.22, 0.56, 0.62)), 0.03, 0.03, 'rust', 'L', 0.005)
    m.part('gear'); m.lathe([(0, 0.40), (0.20, 0.40), (0.20, 0.46), (0.10, 0.50), (0.10, 0.63), (0, 0.63)], (0, 0, 0), 'cast', n=20); m.motor((0.30, 0.44, 0.22), 0.09, 0.26, 'x', 'paint:blue', foot=False)
    m.box((0.18, 0.24, 0.12), (-0.68, 0.46, 0.34), 'paint:grey', b=0.008); m.lathe([(0, 0), (0.02, 0), (0.016, 0.018), (0, 0.02)], (-0.775, 0.52, 0.34), 'lamp:amber', axis=(-1, 0, 0), n=10); m.tube([(-0.68, 0.34, 0.34), (-0.6, 0.2, 0.3), (-0.2, 0.3, 0.2), (0.15, 0.42, 0.2)], 0.012, 'rubber', 6)
    m.move('table', (0, 0.665, 0)); m.lathe([(0, 0.02), (0.55, 0.02), (0.57, 0.014), (0.57, 0.0)][::-1], (0, 0.665, 0), 'paint:ochre' if arrow else 'paint:blue', n=32, smooth=30)
    for x in (-0.40, 0.40): m.box((0.035, 0.13, 0.78), (x, 0.735, 0), 'rust', b=0.004)
    for i in range(6): z = -0.35 + i * 0.14; w = 2 * min(0.38, math.sqrt(max(0.05, 0.55 ** 2 - z * z)) - 0.03); m.cyl(0.036, w, (0, PH - 0.036, z), 'steel', 'x', 12, b=0.004)
    if arrow: m.prism([(-0.05, -0.12), (0.05, -0.12), (0.05, 0.02), (0.11, 0.02), (0, 0.14), (-0.11, 0.02), (-0.05, 0.02)], 0.012, (0.40, 0.81, 0.0), 'paint:red', rot=(-math.pi / 2, 0, 0), b=0.002)
    m.fixed(); return m
def splitter(): return turntable('splitter', True)
def merger(): return turntable('merger', False)

def bin():
    m = Model('bin'); m.part('legs')
    for x in (-0.72, 0.72):
        for z in (-0.72, 0.72): m.bar((x, -1.2, z), (x, 1.90, z), 0.075, 0.075, 'rust', 'L', 0.009); m.box((0.16, 0.02, 0.16), (x, 0.01, z), 'rust', b=0.003)
    m.part('ties')
    for s in (-1, 1): m.bar((-0.72, 0.42, s * 0.74), (0.72, 0.42, s * 0.74), 0.045, 0.045, 'rust', 'L', 0.006) if s < 0 else None; m.bar((s * 0.74, 0.18, -0.72), (s * 0.74, 0.86, 0.72), 0.04, 0.04, 'rust', 'L', 0.006)
    m.part('body'); w = 0.74
    for s in (-1, 1):
        for i, (y, h) in enumerate(((1.02, 0.24), (1.27, 0.24), (1.52, 0.24), (1.77, 0.22))):
            m.box((0.035, h, 1.44), (s * w, y, 0), 'timber', b=0.005, long=0.7); m.box((1.44, h, 0.035), (0, y, s * w), 'timber', b=0.005, long=0.7)
    m.part('rim')
    for s in (-1, 1): m.box((1.60, 0.05, 0.07), (0, 1.90, s * 0.76), 'rust', b=0.005, long=0.5); m.box((0.07, 0.05, 1.45), (s * 0.76, 1.90, 0), 'rust', b=0.005, long=0.5)
    m.bolts([(s * 0.765, y, z) for s in (-1, 1) for y in (1.02, 1.52) for z in (-0.6, 0.6)][0:4], (-1, 0, 0), 0.014); m.bolts([(0.765, y, z) for y in (1.02, 1.52) for z in (-0.6, 0.6)], (1, 0, 0), 0.014)
    m.part('hopper')
    hp = lambda a, y0, y1, w0, w1: None
    for a in range(4):
        M = Matrix.Rotation(a * TAU / 4, 4, 'Y'); m.prism([(-0.74, 0), (0.74, 0), (0.24, -0.62), (-0.24, -0.62)], 0.012, (0, 0.92, 0.74), 'zinc', rot=(0.68, 0, 0), M=M, b=0) if False else m.sheet(lambda u, v, M=M: M @ V(((u - 0.5) * (1.48 - v * 1.02), 0.92 - v * 0.32, 0.74 - v * 0.50)), 4, 3, 'zinc', smooth=20)
        m.weld(M @ V((0.74, 0.92, 0.745)), M @ V((0.24, 0.60, 0.245)), 0.008)
    m.box((0.50, 0.10, 0.50), (0, 0.56, 0), 'rust', b=0.006)
    m.part('chute'); m.box((0.50, 0.012, 0.70), (0, 0.785, 0.62), 'steel', b=0.002, rot=(0.10, 0, 0)); 
    for x in (-0.26, 0.26): m.box((0.012, 0.16, 0.74), (x, 0.84, 0.62), 'paint:ochre', b=0.002); m.bar((x, 0.74, 0.92), (x, 0.50, 0.70), 0.03, 0.03, 'rust', 'L', 0.005)
    m.part('back')
    for x in (-0.44, 0.44): m.box((0.05, 0.12, 0.30), (x, 0.72, -0.90), 'rust', b=0.004)
    for z in (-0.98, -0.84): m.cyl(0.038, 0.84, (0, PH - 0.04, z), 'steel', 'x', 12, b=0.004)
    m.sheet(lambda u, v: V(((u - 0.5) * 0.7, 0.76 + v * 0.55, -0.80 + 0.03 * math.sin(v * 3)) ), 2, 2, 'rubber')
    m.part('tally'); m.box((0.42, 0.26, 0.012), (0, 1.40, 0.77), 'paint:cream', b=0.003); m.bolts([(x, 1.40 + y, 0.777) for x in (-0.18, 0.18) for y in (-0.1, 0.1)], (0, 0, 1), 0.009)
    m.move('fill', (0, 1.60, 0)); m.sheet(lambda u, v: V(((u - 0.5) * 1.42, 1.62 + 0.20 * math.sin(u * math.pi) * math.sin(v * math.pi) + 0.035 * math.sin(u * 31 + v * 5) * math.cos(v * 27) + 0.03 * math.sin(v * 17 + u * 40), (v - 0.5) * 1.42)), 16, 16, 'rock:brown', smooth=22); m.fixed()
    m.move('gate', (0, 1.10, 0.80)); m.box((0.50, 0.26, 0.018), (0, 0.97, 0.80), 'paint:red', b=0.004); m.cyl(0.016, 0.62, (0, 1.10, 0.80), 'steel', 'x', 8); m.bar((0.33, 1.10, 0.80), (0.33, 1.10, 0.80 + 0.30), 0.025, 0.012, 'steel', 'box'); m.fixed()
    return m

def depot():
    """a timber stage with a jib and a basket: carts from the settlement load here"""
    m = Model('depot'); m.part('feet'); feet(m, 0.66, 0.66, 0.60, t=0.13)
    m.part('joists')
    for z in (-0.66, 0.66): m.box((1.60, 0.12, 0.08), (0, 0.60, z), 'timber', b=0.008)
    m.part('deck'); m.planks(1.66, 1.66, (0, 0.685, 0), 7)
    m.part('mast'); m.box((0.15, 3.1, 0.15), (-0.62, 2.20, -0.60), 'timber', b=0.012, long=0.7); m.box((0.13, 0.13, 1.72), (-0.62, 3.62, -0.02) , 'timber', b=0.01) if False else m.bar((-0.70, 3.56, -0.68), (0.34, 3.56, 0.24), 0.12, 0.14, 'timber', 'box', b=0.01); m.bar((-0.62, 2.55, -0.60), (0.02, 3.50, -0.04), 0.085, 0.085, 'timber', 'box', b=0.008)
    m.box((0.19, 0.05, 0.19), (-0.62, 3.46, -0.60), 'rust', b=0.004); m.box((0.19, 0.05, 0.19), (-0.62, 0.80, -0.60), 'rust', b=0.004); m.bolts([(-0.62, 3.46, -0.505), (-0.62, 0.80, -0.505)], (0, 0, 1), 0.016)
    m.part('block'); m.box((0.05, 0.22, 0.08), (0.27, 3.42, 0.18), 'rust', b=0.006); m.pulley((0.27, 3.32, 0.18), 0.085, 0.04, 'cast', 'x')
    m.part('winch'); m.box((0.16, 0.34, 0.05), (-0.62, 1.30, -0.50), 'rust', b=0.005)
    for x in (-0.76, -0.48): m.box((0.02, 0.26, 0.30), (x, 1.32, -0.36), 'rust', b=0.004)
    m.move('wheel', (-0.62, 1.32, -0.32)); m.cyl(0.075, 0.24, (-0.62, 1.32, -0.32), 'timber', 'x', 14)
    for i in range(6): m.lathe([(0.075, -0.014), (0.092, 0), (0.075, 0.014)], (-0.70 + i * 0.03, 1.32, -0.32), 'rope:dun', 'x', 12, smooth=89)
    m.spoked((-0.42, 1.32, -0.32), 0.19, 0.035, 'paint:red', 5, 'x', 0.024, 0.04, 22); m.cyl(0.016, 0.12, (-0.36, 1.32, -0.17), 'timber', 'x', 8); m.fixed()
    m.part('rope'); m.bar((-0.62, 1.40, -0.30), (-0.56, 3.62, -0.50), 0.018, mat='rope:dun', kind='rod', n=6, long=9); m.bar((-0.56, 3.65, -0.52), (0.27, 3.41, 0.18), 0.018, mat='rope:dun', kind='rod', n=6, long=9)
    c = V((0.27, 0.98, 0.18)); m.move('basket', c)
    for s in (-1, 1): m.box((0.66, 0.20, 0.022), c + V((0, 0.10, s * 0.27)), 'timber', b=0.004); m.box((0.022, 0.20, 0.54), c + V((s * 0.32, 0.10, 0)), 'timber', b=0.004); m.box((0.66, 0.09, 0.022), c + V((0, 0.31, s * 0.27)), 'timber', b=0.004); m.box((0.022, 0.09, 0.54), c + V((s * 0.32, 0.31, 0)), 'timber', b=0.004)
    m.box((0.64, 0.02, 0.54), c, 'timber', b=0.003)
    for x in (-0.33, 0.33):
        for z in (-0.28, 0.28): m.box((0.04, 0.38, 0.04), c + V((x, 0.18, z)), 'timber', b=0.005); m.bar(c + V((x, 0.35, z)), c + V((0, 0.98, 0)), 0.014, mat='rope:dun', kind='rod', n=5, long=9)
    m.lathe([(0, 0), (0.03, 0.0), (0.035, 0.05), (0.03, 0.10), (0, 0.10)], c + V((0, 0.95, 0)), 'steel', n=10); m.bar(c + V((0, 1.03, 0)), c + V((0, 2.27, 0)), 0.016, mat='rope:dun', kind='rod', n=5, long=9)
    for i in range(5): m.box((0.20, 0.14, 0.17), c + V((-0.17 + 0.17 * (i % 3), 0.10 + 0.13 * (i // 3), -0.10 + 0.19 * (i % 2))), ('timber', 'paint:olive', 'rust')[i % 3], b=0.008, rot=(0, rnd.uniform(-0.3, 0.3), 0))
    m.fixed()
    m.part('goods')
    for i, (x, z, s, h, c2) in enumerate(((-0.32, 0.52, 0.42, 0.32, 'timber'), (-0.30, 0.50, 0.32, 0.24, 'timber'), (0.55, -0.50, 0.36, 0.42, 'paint:olive'))): m.box((s, h, s * 0.8), (x, 0.71 + h / 2 + (0.32 if i == 1 else 0), z), c2, b=0.008, rot=(0, rnd.uniform(-0.2, 0.2), 0)); m.box((s * 1.02, 0.03, s * 0.83), (x, 0.71 + h * 0.75 + (0.32 if i == 1 else 0), z), 'timber', b=0.004, rot=(0, 0, 0)) if c2 == 'timber' else None
    m.part('port')
    for x in (-0.44, 0.44): m.box((0.05, 0.12, 0.26), (x, 0.73, -0.90), 'rust', b=0.004)
    for z in (-0.98, -0.84): m.cyl(0.038, 0.84, (0, PH - 0.04, z), 'steel', 'x', 12, b=0.004)
    m.part('flag'); m.sheet(lambda u, v: V((-0.62 + 0.09 + u * 0.55, 3.30 - v * 0.34 - u * 0.05, -0.60 + 0.03 * math.sin(u * 7 + v))), 6, 3, 'paint:green', smooth=70); m.cyl(0.012, 0.62, (-0.25, 3.31, -0.60), 'steel', 'x', 6)
    m.part('board'); m.box((0.62, 0.30, 0.025), (0.40, 0.98, 0.80), 'timber', b=0.004); [m.box((0.05, 0.50, 0.05), (x, 0.90, 0.78), 'timber', b=0.004) for x in (0.16, 0.64)]; m.box((0.40, 0.035, 0.008), (0.40, 1.03, 0.815), 'paint:white', b=0, inset=0); m.box((0.30, 0.03, 0.008), (0.38, 0.95, 0.815), 'paint:white', b=0, inset=0)
    return m

# ------------------------------------------------------------------ goods.glb
def goods():
    """every mesh a MultiMesh draws, in one file. In the lines UV2.y says which vertices roll: 1 straight, 2 / 3 a bend"""
    nodes = []
    def take(m, shade=False, **k):
        a = mk.finish(m, **k)['body']
        if shade: a['C'][:, 1] = a['C'][:, 0]; a['C'][:, 2] = a['C'][:, 0]; a['C'][:, 3] = 1.0; a['U2'][:, 1] = 0
        nodes.append((m.name, a, (0, 0, 0), None)); print('%-10s %5d triangles' % (m.name, len(a['I']) // 3))
    # -- line
    for two in (False, True):
        tag = '2' if two else ''; side = 'paint:blue' if two else 'timber'
        m = Model('line' + tag); m.pt = 0
        for x in (-0.43, 0.43):
            if two: m.bar((x, -0.055, -1.0), (x, -0.055, 1.0), 0.055, 0.17, side, 'C', 0.012, roll=math.pi / 2 if x > 0 else -math.pi / 2)
            else: m.box((0.05, 0.15, 2.0), (x, -0.055, 0), side, b=0.007, long=0.6); m.box((0.012, 0.05, 2.0), (x * 0.93, -0.03, 0), 'rust', b=0, inset=0)
        for z in (-0.62, 0.62): m.box((0.90, 0.05, 0.05), (0, -0.13, z), 'rust' if two else 'timber', b=0.005)
        if two: m.box((0.10, 0.09, 1.7), (0.51, -0.02, 0), 'paint:ochre', b=0.012); m.bolts([(0.56, -0.02, z) for z in (-0.7, 0.7)], (1, 0, 0), 0.012)
        for i in range(10):
            z = -0.9 + i * 0.2; m.pt = 0
            for x in (-0.459, 0.459): m.lathe([(0.018, 0), (0, 0.012)], (x, -0.04, z), 'steel', axis=(1 if x > 0 else -1, 0, 0), n=6)
            m.pt = 1; m.lathe([(0.018, -0.425), (0.039, -0.392), (0.039, 0.392), (0.018, 0.425)], (0, -0.04, z), 'rust' if i in (3, 8) and not two else 'steel', 'x', 9, smooth=60)
            m.box((0.70, 0.004, 0.012), (0, -0.04 + 0.0405, z), 'cast', b=0, inset=0)
        take(m, ground=-0.8, mud=0.0)
        for lr, s in (('l', -1.0), ('r', 1.0)):
            m = Model('bend_%s%s' % (lr, tag)); m.pt = 0; P = V((s, 0, 1.0))
            f = lambda r, g, y: P + V((-s * r * math.cos(g), y, -r * math.sin(g)))       # g: 0 at the way out, 90 degrees at the way in
            for r in (0.57, 1.43):
                path = [f(r, math.pi / 2 * i / 10, -0.055) for i in range(11)]
                m.sweep(path, [(-0.025, -0.075), (0.025, -0.075), (0.025, 0.075), (-0.025, 0.075)] if not two else [(-0.022, -0.085), (0.022, -0.085), (0.022, 0.085), (-0.022, 0.085)], side, up=(0, 1, 0), smooth=40)
            for g in (0.32, 1.25): m.bar(f(0.58, g, -0.13), f(1.42, g, -0.13), 0.05, 0.05, 'timber', 'box')
            for i in range(8):
                g = (i + 0.5) * math.pi / 16; d = (f(1, g, 0) - P); d.y = 0; m.pt = 2 if lr == 'l' else 3
                m.lathe([(0.028, 0.60), (0.036, 1.0), (0.040, 1.40)], P + V((0, -0.04, 0)), 'steel', axis=tuple(d), n=9, smooth=60)
            m.pt = 0; take(m, ground=-0.8, mud=0.0)
    # -- trestle: one metre tall, stretched to fit
    m = Model('trestle')
    for x in (-0.40, 0.40): m.box((0.085, 1.0, 0.085), (x, 0.5, 0), 'timber', b=0.006, inset=0); m.box((0.20, 0.03, 0.17), (x, 0.05, 0), 'timber', b=0.004, inset=0)
    m.box((1.02, 0.08, 0.07), (0, 0.96, 0), 'timber', b=0.006); m.bar((-0.38, 0.22, 0.05), (0.38, 0.80, 0.05), 0.022, 0.075, 'timber', 'box'); m.bolts([(-0.38, 0.22, 0.06), (0.38, 0.80, 0.06)], (0, 0, 1), 0.013)
    take(m)
    # -- goods: a few dozen triangles each, they come by the hundred
    m = Model('ore'); m.chunk(0.150, (0.03, 0.115, 0.01), 'rock', 3, 13); m.chunk(0.105, (-0.15, 0.080, 0.09), 'rock', 5, 12); m.chunk(0.090, (0.14, 0.066, -0.15), 'rock', 18, 11)
    m.chunk(0.058, (-0.11, 0.043, -0.14), 'rock', 9, 9, 0.07); m.chunk(0.045, (0.17, 0.033, 0.13), 'rock', 21, 8, 0); m.chunk(0.036, (0.02, 0.026, 0.21), 'rock', 25, 8, 0); take(m, True, mud=0)
    m = Model('ingot')
    for i, (x, y, r) in enumerate(((-0.10, 0, 0.02), (0.10, 0, -0.03), (0.0, 0.10, 0.05))): m.box((0.16, 0.095, 0.44), (x, y + 0.048, 0.01 * i), 'cast', b=0.012, taper=(0.72, 0.9), rot=(0, r, 0), inset=0)
    take(m, True, mud=0)
    m = Model('plate')
    for i in range(4): m.box((0.50, 0.016, 0.50), (0.006 * (i % 2), 0.010 + 0.020 * i, 0.008 * ((i * 2) % 3)), 'steel', b=0.003, rot=(0, (0.03, -0.05, 0.02, -0.02)[i], 0), inset=0)
    for z in (-0.12, 0.12): m.box((0.52, 0.094, 0.02), (0, 0.045, z), 'rust', b=0, inset=0)
    take(m, True, mud=0)
    m = Model('rod')
    for i, (x, y) in enumerate(((-0.10, 0.036), (-0.033, 0.036), (0.033, 0.036), (0.10, 0.036), (-0.066, 0.092), (0, 0.092), (0.066, 0.092), (-0.033, 0.148), (0.033, 0.148))): m.lathe([(0, -0.44), (0.032, -0.44), (0.032, 0.44), (0, 0.44)], (x, y, 0.012 * ((i * 5) % 3)), 'steel', 'z', 7, smooth=60)
    for z in (-0.25, 0.25): m.lathe([(0.115, -0.012), (0.122, 0), (0.115, 0.012)], (0, 0.085, z), 'rust', 'z', 12, smooth=60)
    take(m, True, mud=0)
    m = Model('coil')
    # wound turn on turn: a ridge for every layer of wire
    prof = [(0.115, 0.0), (0.205, 0.0)]
    for i in range(4): prof += [(0.243, 0.022 + i * 0.047), (0.226, 0.0445 + i * 0.047)]
    prof += [(0.205, 0.200), (0.178, 0.190), (0.150, 0.200), (0.115, 0.186), (0.115, 0.0)]
    m.lathe(prof, (0, 0.005, 0), 'rope', n=14, smooth=50)
    for a in range(3): m.tube([(math.cos(a * 2.1) * 0.252, 0.10, math.sin(a * 2.1) * 0.252), (math.cos(a * 2.1) * 0.18, 0.213, math.sin(a * 2.1) * 0.18), (math.cos(a * 2.1) * 0.105, 0.10, math.sin(a * 2.1) * 0.105)], 0.011, 'rust', 4)
    take(m, True, mud=0)
    m = Model('block')
    for i in range(3):
        for j in range(2): m.box((0.40, 0.125, 0.19), (0.01 * i, 0.065 + 0.128 * i if False else 0.065 + 0.13 * i, -0.10 + 0.20 * j), 'concrete', b=0.008, inset=0, rot=(0, (0.03, -0.04, 0.02)[i], 0))
    take(m, True, mud=0)
    m = Model('crate'); w, h, d = 0.46, 0.27, 0.34
    for i in range(2):
        for s in (-1, 1): m.box((w, 0.12, 0.018), (0, 0.075 + 0.13 * i, s * d / 2), 'timber', b=0, inset=0); m.box((0.018, 0.12, d - 0.02), (s * (w / 2 - 0.009), 0.075 + 0.13 * i, 0), 'timber', b=0, inset=0)
    for i in range(3): m.box((w + 0.01, 0.016, 0.105), (0, h + 0.006, -0.115 + 0.115 * i), 'timber', b=0, inset=0)
    for s in (-1, 1):
        for z in (-1, 1): m.box((0.045, h, 0.02), (s * (w / 2 - 0.03), h / 2 + 0.005, z * (d / 2 + 0.018)), 'timber', b=0, inset=0)
    m.box((w - 0.02, 0.02, d - 0.02), (0, 0.012, 0), 'timber', b=0, inset=0); take(m, True, mud=0)
    # -- stakes over a surveyed deposit: a rag, one to three bands of paint
    for nm, c, n in (('rich', 'red', 3), ('fair', 'ochre', 2), ('poor', 'pale', 1)):
        m = Model('stake_' + nm); m.box((0.055, 2.0, 0.045), (0, 0.6, 0), 'timber', b=0.006, rot=(0.03, 0, 0.05))
        for i in range(n): m.box((0.062, 0.05, 0.052), (-0.045 - 0.004 * i, 1.32 - 0.10 * i, 0.02), 'paint:' + c, b=0, inset=0, rot=(0.03, 0, 0.05))
        m.sheet(lambda u, v: V((-0.02 + u * 0.42, 1.52 - v * (0.20 - 0.06 * u) - u * u * 0.16, 0.03 * math.sin(u * 8 + v * 2))), 7, 3, 'paint:' + c, smooth=70); m.box((0.20, 0.13, 0.012), (0.0, 0.95, 0.04), 'timber', b=0.002, rot=(0.0, 0.05, 0.04)); take(m)
    mk.glb(os.path.join(mk.OUT, 'goods.glb'), nodes)
    return None
MACHINES = ['splitter', 'merger', 'bin', 'depot', 'goods']
