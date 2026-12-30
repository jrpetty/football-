"""What the current is for once it is dark."""
from mk import *
from m_make import plinth

def floodlight():
    m = Model('floodlight'); m.part('foot'); plinth(m, 0.62, 0.62, (0, 0), 0.14); m.box((0.30, 0.02, 0.30), (0, 0.15, 0), 'rust', b=0.004); m.bolts([(x, 0.16, z) for x in (-0.11, 0.11) for z in (-0.11, 0.11)], r=0.014)
    m.part('mast'); m.lathe([(0.06, 0.14), (0.055, 2.2), (0.045, 2.24), (0.045, 4.62), (0, 4.63)], (0, 0, 0), 'zinc', n=12, smooth=50, long=0.7); 
    for a in range(3): d = V((math.sin(a * TAU / 3 + 0.5), 0, math.cos(a * TAU / 3 + 0.5))); m.bar(d * 0.27 + V((0, 0.15, 0)), d * 0.05 + V((0, 0.85, 0)), 0.03, 0.03, 'rust', 'L', 0.005)
    m.part('box'); m.box((0.24, 0.34, 0.14), (0, 1.35, -0.13), 'paint:grey', b=0.01); m.box((0.05, 0.03, 0.03), (0.05, 1.40, -0.21), 'paint:red', b=0.004); m.tube([(0, 1.52, -0.13), (0.03, 1.9, -0.08), (0.05, 3.0, -0.06), (0.05, 4.3, -0.06), (0.10, 4.5, -0.02)], 0.011, 'rubber', 6)
    m.part('bar'); m.bar((-0.52, 4.52, 0.06), (0.52, 4.52, 0.06), 0.05, 0.05, 'zinc', 'L', 0.006); m.cyl(0.03, 0.10, (0, 4.70, 0), 'concrete:brown', n=10); m.cyl(0.014, 0.26, (0, 4.78, 0), 'steel', n=8)
    m.part('lamps')
    for x in (-0.32, 0.32):
        M = Matrix.Translation((x, 4.56, 0.22)) @ Matrix.Rotation(0.42, 4, 'X') @ Matrix.Rotation(-x * 0.5, 4, 'Y')
        m.box((0.44, 0.32, 0.10), (0, 0, 0), 'paint:black', M=M, b=0.02); m.box((0.40, 0.28, 0.03), (0, 0, 0.05), 'steel', M=M, b=0.006); m.box((0.35, 0.23, 0.012), (0, 0, 0.066), 'lamp:white', M=M, b=0.002, inset=0)
        for i in range(7): m.box((0.010, 0.26, 0.05), (-0.17 + i * 0.057, 0, -0.07), 'paint:black', M=M, b=0.002, inset=0)
        for i in range(4): m.box((0.42, 0.006, 0.006), (0, -0.09 + 0.06 * i, 0.085), 'steel', M=M, b=0, inset=0)
        for s in (-1, 1): m.box((0.012, 0.20, 0.04), (s * 0.235, -0.06, 0), 'rust', M=M, b=0.003)
        m.box((0.48, 0.012, 0.04), (0, -0.165, 0), 'rust', M=M, b=0.003)
        m.tube([(x * 0.3, 4.48, 0.0), (x * 0.7, 4.40, 0.02), tuple(M @ V((0, -0.05, -0.08)))], 0.010, 'rubber', 6)
    return m

def fence():
    m = Model('fence'); m.part('posts')
    for x, r in ((-1.0, 0.052), (1.0, 0.048)):
        m.lathe([(r * 1.05, -1.2), (r, 0.0), (r * 0.95, 2.05), (r * 0.4, 2.10), (0, 2.10)], (x, 0, 0), 'timber', n=9, smooth=60, long=0.8); m.lathe([(0.15, -0.03), (0.06, 0.05)], (x, 0, 0), 'earth', n=10)
    m.part('batten'); m.box((0.035, 1.75, 0.022), (0, 1.02, 0.0), 'timber', b=0.004)
    ys = [0.25, 0.52, 0.80, 1.10, 1.42, 1.74, 1.95]
    m.part('insulators')
    for y in ys:
        for x in (-1.0, 1.0): m.lathe([(0.018, 0.045), (0.028, 0.055), (0.018, 0.068), (0.026, 0.082), (0, 0.086)], (x, y, 0), 'concrete:white', axis=(0, 0, 1), n=6, smooth=60)
        m.lathe([(0.016, 0.010), (0.022, 0.018), (0.014, 0.03), (0, 0.03)], (0, y, 0), 'concrete:white', axis=(0, 0, 1), n=7)
    m.part('wires')
    for i, y in enumerate(ys):
        z = 0.072; pts = [V((-1.0, y, z)), V((-0.5, y - 0.012, 0.05)), V((0, y - 0.004, 0.028)), V((0.5, y - 0.014, 0.05)), V((1.0, y, z))]; m.tube(pts, 0.0055, 'steel', 3, sub=1, ends=False)
        if i % 2 == 0:
            for k in range(6):
                x = -0.82 + k * 0.33; yy = y - 0.010; zz = 0.072 - 0.044 * (1 - abs(x)); m.bar((x - 0.025, yy - 0.025, zz), (x + 0.025, yy + 0.025, zz + 0.01), 0.007, mat='steel', kind='rod', n=3); m.bar((x - 0.02, yy + 0.025, zz + 0.01), (x + 0.02, yy - 0.025, zz - 0.01), 0.007, mat='steel', kind='rod', n=3)
    m.part('jumper'); m.tube([(0.95, 1.95, 0.072), (0.93, 1.80, 0.10), (0.95, 1.42, 0.10), (0.94, 1.10, 0.09), (0.95, 0.80, 0.09)], 0.006, 'paint:red', 5)
    m.part('sign'); m.box((0.30, 0.22, 0.006), (-0.45, 1.27, 0.085), 'paint:ochre', b=0.002, inset=0.01, rot=(0, 0, 0.05)); m.prism([(-0.02, 0.08), (0.02, 0.01), (0.0, 0.012), (0.018, -0.08), (-0.028, -0.005), (-0.006, -0.003)], 0.006, (-0.45, 1.27, 0.090), 'paint:black', b=0, rot=(0, 0, 0.05))
    return m

def turret():
    m = Model('turret'); m.part('sandbags')
    for k in range(3):
        n = 9 - k; R = 0.50 - 0.03 * k
        for i in range(n):
            a = TAU * (i + 0.5 * (k % 2)) / n; M = Matrix.Translation((R * math.sin(a), 0.085 + 0.135 * k, R * math.cos(a))) @ Matrix.Rotation(a, 4, 'Y')
            if a > math.pi - 0.45 and a < math.pi + 0.45 and k == 2: continue
            m.sheet(lambda u, v, M=M: M @ V((0.20 * math.copysign(abs(math.cos(v * math.pi)) ** 0.6, math.cos(v * math.pi)), 0.078 * math.sin(u * TAU) * max(0.25, math.sin(v * math.pi)) ** 0.4, 0.115 * math.cos(u * TAU) * max(0.25, math.sin(v * math.pi)) ** 0.5)), 8, 6, 'concrete:dun', smooth=80, uvscale=1.0)
    m.part('base'); m.box((0.62, 1.3, 0.62), (0, -0.60, 0), 'concrete', b=0.01); m.cyl(0.24, 0.05, (0, 0.10, 0), 'rust', n=20); m.lathe([(0.12, 0.12), (0.075, 0.20), (0.075, 0.80), (0.12, 0.84), (0.12, 0.88), (0, 0.88)], (0, 0, 0), 'paint:olive', n=18)
    for i in range(4): a = i * TAU / 4 + 0.4; m.bar((0.22 * math.sin(a), 0.12, 0.22 * math.cos(a)), (0.07 * math.sin(a), 0.42, 0.07 * math.cos(a)), 0.02, 0.06, 'paint:olive', 'box')
    m.part('ammo'); m.box((0.30, 0.20, 0.17), (0.34, 0.60, -0.36), 'paint:olive', b=0.01); m.box((0.31, 0.03, 0.18), (0.34, 0.71, -0.36), 'paint:olive', b=0.006); m.bar((0.34, 0.50, -0.36), (0.30, -0.1, -0.30), 0.04, 0.04, 'rust', 'L', 0.005); m.box((0.16, 0.06, 0.004), (0.34, 0.62, -0.447), 'paint:ochre', b=0, inset=0)
    m.box((0.16, 0.24, 0.12), (0.35, 0.845, -0.36), 'paint:grey', b=0.01); m.cyl(0.028, 0.07, (0.35, 1.0, -0.35), 'concrete:brown', n=10)
    m.part('feed')
    for x in (-0.20, 0.20): m.box((0.035, 0.12, 0.42), (x, 0.73, -0.80), 'rust', b=0.004)
    for z in (-0.96, -0.82, -0.68): m.cyl(0.038, 0.38, (0, 0.74, z), 'steel', 'x', 12, b=0.004)
    y = V((0, 0.90, 0)); m.move('yaw', y); m.lathe([(0, 0), (0.15, 0), (0.15, 0.05), (0, 0.05)], y, 'cast', n=26, smooth=30)
    for i in range(24): a = i * TAU / 24; m.box((0.016, 0.035, 0.018), y + V((0.155 * math.sin(a), 0.025, 0.155 * math.cos(a))), 'cast', b=0, inset=0, rot=(0, a, 0))
    for x in (-0.085, 0.085): m.prism([(-0.09, 0.04), (0.09, 0.04), (0.045, 0.30), (-0.045, 0.30)], 0.016, y + V((x, 0, 0)), 'paint:olive', rot=(0, math.pi / 2, 0), b=0.003)
    m.motor(y + V((-0.17, 0.10, -0.03)), 0.055, 0.15, 'z', 'paint:black', foot=False); m.tube([y + V((-0.17, 0.12, -0.10)), y + V((-0.1, 0.05, -0.18)), y + V((0.05, 0.02, -0.16))], 0.010, 'rubber', 6)
    p = y + V((0, 0.26, 0)); m.move('pitch', p, 'yaw'); m.cyl(0.022, 0.24, p, 'steel', 'x', 12); m.box((0.075, 0.045, 0.62), p + V((0, 0.0, 0.03)), 'rust', b=0.006); m.box((0.06, 0.09, 0.05), p + V((0, 0.05, -0.20)), 'rust', b=0.005); m.box((0.06, 0.09, 0.04), p + V((0, 0.05, 0.28)), 'rust', b=0.005)
    # a camera off a shop ceiling does the looking
    m.box((0.085, 0.08, 0.20), p + V((-0.13, 0.16, 0.06)), 'paint:cream', b=0.012, edge=0.35); m.lathe([(0, 0), (0.030, 0), (0.030, 0.03), (0.024, 0.03), (0.018, 0.012), (0, 0.012)], p + V((-0.13, 0.16, 0.16)), 'paint:black', 'z', 14); m.lathe([(0, 0), (0.008, 0), (0.006, 0.006), (0, 0.007)], p + V((-0.10, 0.19, 0.16)), 'lamp:red', 'z', 8); m.bar(p + V((-0.05, 0.02, 0.05)), p + V((-0.13, 0.12, 0.05)), 0.02, 0.02, 'rust', 'L', 0.004)
    g = p + V((0, 0.085, 0)); m.move('gun', g, 'pitch')                                            # the rifle: stock, action, barrel, scope
    m.prism([(-0.62, -0.085), (-0.60, 0.012), (-0.36, 0.0), (-0.28, 0.022), (0.02, 0.02), (0.34, 0.012), (0.34, -0.014), (0.0, -0.034), (-0.20, -0.036), (-0.29, -0.06), (-0.33, -0.028), (-0.60, -0.12)], 0.042, g, 'timber:brown' if False else 'timber', rot=(0, -math.pi / 2, 0), b=0.010, grain='x')
    m.cyl(0.017, 0.26, g + V((0, 0.030, -0.06)), 'steel', 'z', 12); m.lathe([(0.0145, 0.05), (0.0125, 0.20), (0.0095, 0.62), (0.011, 0.625), (0.011, 0.66), (0.004, 0.66), (0.004, 0.62)], g + V((0, 0.030, 0)), 'steel', 'z', 12); m.bar(g + V((0.015, 0.030, -0.14)), g + V((0.062, 0.006, -0.15)), 0.010, mat='steel', kind='rod', n=6); m.box((0.030, 0.10, 0.075), g + V((0, -0.055, -0.03)), 'cast', b=0.005)
    m.lathe([(0, -0.15), (0.019, -0.15), (0.019, -0.09), (0.013, -0.07), (0.013, 0.06), (0.022, 0.10), (0.022, 0.16), (0.018, 0.16), (0.018, 0.155), (0, 0.155)], g + V((0, 0.076, -0.03)), 'paint:black', 'z', 14); m.box((0.018, 0.04, 0.02), g + V((0, 0.050, -0.09)), 'steel', b=0.002); m.box((0.018, 0.04, 0.02), g + V((0, 0.050, 0.02)), 'steel', b=0.002)
    m.fixed(); return m
MACHINES = ['floodlight', 'fence', 'turret']
