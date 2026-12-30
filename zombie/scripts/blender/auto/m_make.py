"""Furnace, press and assembly bench."""
from mk import *
PH = 0.78

def rollers(m, x0, x1, z0, z1, n, y=PH, r=0.04, mat='steel', rails='rust', legs=True, w=0.42):
    """a short roller table along z: what goods ride on between a machine and its port"""
    for x in (-w, w): m.bar((x0 + x, y - 0.05, z0), (x0 + x, y - 0.05, z1), 0.05, 0.13, rails, 'C', 0.008, up=(0, 1, 0), roll=math.pi / 2 if x > 0 else -math.pi / 2)
    for i in range(n): z = z0 + (z1 - z0) * (i + 0.5) / n; m.cyl(r, w * 2 - 0.08, (x0, y - r, z), mat, 'x', 12, b=0.004); m.cyl(0.012, w * 2 + 0.05, (x0, y - r, z), 'steel', 'x', 6, b=0)
    if legs:
        for z in ([z1 - 0.18] if abs(z1 - z0) < 1.3 else [z0 + 0.25, z1 - 0.18]):
            for x in (-w, w): m.bar((x0 + x * 1.08, -1.3, z), (x0 + x, y - 0.1, z), 0.055, 0.055, rails, 'L', 0.007)
            m.bar((x0 - w, 0.28, z), (x0 + w, 0.28, z), 0.04, 0.04, rails, 'L', 0.006)

def plinth(m, w, d, at, h=0.22, mat='concrete'):
    m.box((w, h + 1.3, d), (at[0], (h - 1.3) / 2, at[1]), mat, b=0.02, long=0.7)

def cupola():
    m = Model('cupola'); C = V((0, 0, -0.35)); m.part('plinth'); plinth(m, 2.3, 2.2, (0, -0.35), 0.24)
    m.box((2.5, 0.05, 2.4), (0, -0.02, -0.35), 'earth', b=0.01)
    # -- brick base with its hearth
    m.part('brick'); R = 0.90
    m.lathe([(R + 0.05, 0.24), (R + 0.05, 0.42), (R, 0.45), (R, 1.52), (R + 0.06, 1.55), (R + 0.06, 1.66), (0.2, 1.68)], C, 'brick', n=24, smooth=50, heat=0.05)
    for y in (0.62, 1.38): m.lathe([(R - 0.01, y - 0.035), (R + 0.014, y - 0.035), (R + 0.014, y + 0.035), (R - 0.01, y + 0.035)], C, 'rust', n=24)
    for y in (0.62, 1.38): m.box((0.10, 0.09, 0.05), C + V((0.62, y, 0.68)), 'rust', b=0.006, rot=(0, 0.74, 0)); m.bolt(C + V((0.66, y, 0.72)), (0.7, 0, 0.7), 0.014)
    # the mouth: an iron frame, a door hung open, the fire behind it
    m.part('mouth'); f = C.z + R
    m.prism([(-0.27, 0.0), (0.27, 0.0), (0.27, 0.34), (0.16, 0.47), (-0.16, 0.47), (-0.27, 0.34)], 0.16, (0, 0.92, f - 0.02), 'cast', b=0.012, heat=0.35)
    m.prism([(-0.17, 0.0), (0.17, 0.0), (0.17, 0.27), (0.09, 0.36), (-0.09, 0.36), (-0.17, 0.27)], 0.03, (0, 0.985, f + 0.062), 'melt', b=0)
    m.ring_bolts((0, 1.12, f + 0.06), 0.235, 6, (0, 0, 1), 0.012, a0=0.5)
    m.part('door'); m.prism([(0, 0.0), (0.40, 0.0), (0.40, 0.30), (0.28, 0.42), (0, 0.42)], 0.035, (0.28, 0.96, f + 0.08), 'rust', rot=(0, -0.75, 0), b=0.008); m.cyl(0.018, 0.5, (0.275, 1.16, f + 0.075), 'steel', 'y', 8)
    # -- the shaft: tank shells welded one on another, ribbed, scorched
    S = 0.70; ys = [1.66, 2.86, 4.06, 5.10]
    for i in range(3):
        m.part('shell%d' % i); a, b = ys[i], ys[i + 1]; pr = [(S - 0.02, a)]
        for k in (0.33, 0.66): y = a + (b - a) * k; pr += [(S, y - 0.03), (S + 0.022, y), (S, y + 0.03)]
        pr += [(S, b - 0.02), (S + 0.03, b - 0.02), (S + 0.03, b)]
        m.lathe([(S + 0.02, a), (S + 0.02, a + 0.02), (S, a + 0.03)] + pr[1:] + ([(S - 0.09, b), (S - 0.09, b - 0.5)] if i == 2 else [(S - 0.2, b)]), C, ('rust', 'paint:primer', 'rust')[i], n=26, smooth=46, heat=(0.13, 0.0, 0.0)[i])
        m.weld(C + V((0.0, a + 0.02, S + 0.012)), C + V((0, b - 0.03, S + 0.012)), 0.009)
    # patches and a gauge
    m.part('fittings'); m.sheet(lambda u, v: C + V(((S + 0.012) * math.sin(0.5 + u * 0.8), 3.0 + v * 0.55, (S + 0.012) * math.cos(0.5 + u * 0.8))), 6, 1, 'zinc'); m.rivets(C + V(((S + 0.014) * math.sin(0.55), 3.05, (S + 0.014) * math.cos(0.55))), C + V(((S + 0.014) * math.sin(0.55), 3.5, (S + 0.014) * math.cos(0.55))), 5, (0.5, 0, 0.86), 0.011, 'steel')
    m.gauge(C + V((-0.36, 2.35, 0.62)), (-0.5, 0, 0.86), 0.075); m.cyl(0.03, 0.12, C + V((-0.33, 2.35, 0.57)), 'brass', (-0.5, 0, 0.86), 8)
    # -- throat: the bed of burning coke, a hood on four legs
    m.part('throat'); m.lathe([(S - 0.09, 4.80), (0.35, 4.88), (0, 4.86)], C, 'melt', n=18, smooth=80)
    m.part('hood')
    for i in range(4): a = i * TAU / 4 + 0.78; p = C + V((0.64 * math.sin(a), 5.05, 0.64 * math.cos(a))); m.bar(p, p + V((0.06 * math.sin(a), 0.62, 0.06 * math.cos(a))), 0.045, 0.045, 'rust', 'L', 0.006)
    m.lathe([(0.86, 5.62), (0.86, 5.68), (0.28, 6.02), (0.28, 6.38), (0.265, 6.38), (0.265, 6.0), (0.83, 5.62), (0.86, 5.62)], C, 'rust', n=22, smooth=40); 
    # -- wind belt and blast pipes
    m.part('windbelt'); m.lathe([(0.72, 1.78), (1.0, 1.78), (1.06, 1.84), (1.06, 2.10), (1.0, 2.16), (0.72, 2.16)], C, 'zinc', n=24, smooth=40)
    for i in range(5):
        a = -1.2 + i * 0.6
        if abs(a) < 0.05: continue
        p = C + V((1.0 * math.sin(a), 1.80, 1.0 * math.cos(a))); m.tube([p, p + V((0.05 * math.sin(a), -0.16, 0.05 * math.cos(a))), C + V((0.90 * math.sin(a), 1.34, 0.90 * math.cos(a)))], 0.052, 'rust', 9, heat=0.06)
    # -- blower on the right: a snail case, its motor and the duct across
    m.part('blowerbase'); plinth(m, 1.5, 1.35, (1.78, -0.48), 0.16)
    m.part('blower'); B = V((1.72, 0.92, -0.35)); n = 26; pts = []
    for i in range(n + 1): a = i / n * TAU * 0.86; r = 0.40 + 0.20 * i / n; pts.append((r * math.cos(a + 0.75), r * math.sin(a + 0.75)))
    pts += [(0.30, 0.42), (0.36, 0.36)] if False else []
    m.prism(pts, 0.34, B, 'paint:green', rot=(0, math.pi / 2, 0), b=0.012, grain='x', smooth=30)
    m.box((0.36, 0.34, 0.34), B + V((0, 0.46, 0.38)), 'paint:green', b=0.012)
    for x in (-0.13, 0.13): m.bar(B + V((x, -0.76, -0.45)), B + V((x, -0.10, -0.38)), 0.06, 0.06, 'rust', 'L', 0.007); m.bar(B + V((x, -0.76, 0.45)), B + V((x, -0.2, 0.38)), 0.06, 0.06, 'rust', 'L', 0.007)
    m.lathe([(0.20, 0), (0.25, 0), (0.25, 0.07), (0.23, 0.07), (0.20, 0.02)], B + V((0.17, 0, 0)), 'steel', 'x', 22)
    for i in range(4): m.lathe([(0.055 + i * 0.045, 0.0), (0.063 + i * 0.045, 0.006), (0.055 + i * 0.045, 0.012)], B + V((0.225, 0, 0)), 'steel', 'x', 16)
    m.cyl(0.29, 0.012, B + V((0.176, 0, 0)), 'paint:black', 'x', 20, b=0)
    m.part('blowermotor'); m.motor(B + V((0.42, 0, 0)) + V((0.02, -0.50, -0.02)), 0.14, 0.40, 'x', 'paint:grey') if False else None
    m.motor((2.28, 0.44, -0.72), 0.15, 0.36, 'x', 'paint:grey'); m.box((0.4, 0.06, 0.42), (2.28, 0.19, -0.72), 'rust', b=0.006)
    m.move('fan', B + V((0.2, 0, 0)))
    for i in range(6): m.box((0.02, 0.17, 0.05), (0, 0.10, 0), 'steel', M=Matrix.Translation(B + V((0.19, 0, 0))) @ Matrix.Rotation(i * TAU / 6, 4, 'X') @ Matrix.Rotation(0.5, 4, 'Y'), b=0.003, inset=0)
    m.cyl(0.05, 0.09, B + V((0.20, 0, 0)), 'paint:red', 'x', 14); m.cyl(0.02, 0.32, B + V((0.3, 0, 0)), 'steel', 'x', 8); m.fixed()
    m.part('duct'); m.tube([B + V((0, 0.62, 0.38)), B + V((-0.03, 0.88, 0.36)), B + V((-0.30, 1.06, 0.30)), C + V((0.92, 1.97, 0.30))], 0.145, 'zinc', 14, long=9)
    for p, d in ((B + V((0, 0.64, 0.38)), (0, 1, 0)), (B + V((-0.42, 1.06, 0.29)), (-1, 0, 0))): m.lathe([(0.145, -0.03), (0.18, -0.03), (0.18, 0.03), (0.145, 0.03)], p, 'rust', axis=d, n=16)
    # -- skip hoist up the back
    m.part('rails')
    for x in (-0.27, 0.27): m.bar((x, 0.30, -2.42), (x, 5.45, -1.10), 0.05, 0.07, 'paint:ochre', 'C', 0.008, roll=math.pi / 2)
    for i in range(6): t = 0.06 + i * 0.18; m.bar((-0.27, 0.30 + 5.15 * t, -2.42 + 1.32 * t), (0.27, 0.30 + 5.15 * t, -2.42 + 1.32 * t), 0.04, 0.04, 'rust', 'L', 0.006)
    for x in (-0.27, 0.27): m.bar((x, 3.4, -1.63), (x * 0.9, 3.4, -1.0), 0.045, 0.045, 'rust', 'L', 0.006)
    m.cyl(0.11, 0.05, (0, 5.52, -1.10), 'cast', 'x', 18); m.cyl(0.018, 0.62, (0, 5.52, -1.10), 'steel', 'x', 8); m.bar((0.02, 5.62, -1.13), (0.02, 0.55, -2.46), 0.013, mat='rope:grey', kind='rod', n=5, long=9)
    m.move('skip', (0, 1.02, -2.16)); q = V((0, 1.02, -2.16))
    for x in (-0.215, 0.215): m.prism([(-0.20, -0.20), (0.17, -0.20), (0.24, 0.20), (-0.20, 0.20)], 0.014, q + V((x, 0, 0)), 'paint:primer', rot=(0, -math.pi / 2, 0), b=0.002)
    m.box((0.43, 0.014, 0.37), q + V((0, -0.20, -0.015)), 'rust', b=0.003); m.box((0.43, 0.40, 0.014), q + V((0, 0, -0.20)), 'rust', b=0.003); m.box((0.43, 0.41, 0.014), q + V((0, 0, 0.205)), 'rust', rot=(0.17, 0, 0), b=0.003)
    m.sheet(lambda u, v: q + V(((u - 0.5) * 0.40, 0.13 + 0.09 * math.sin(u * 3.1) * math.sin(v * 3.1) + 0.03 * math.sin(u * 17 + v * 9), (v - 0.5) * 0.36)), 7, 6, 'rock:brown', smooth=25); 
    for x in (-0.26, 0.26):
        for z in (-0.12, 0.14): m.cyl(0.045, 0.04, q + V((x, -0.21, z)), 'cast', 'x', 12)
    m.fixed()
    # -- spout, pour, mould table
    m.part('spout'); a, b = V((0, 1.02, f + 0.05)), V((0, 0.955, 1.30)); d = b - a; c = (a + b) / 2; tilt = math.atan2(-d.y, d.z)
    m.prism([(-0.15, 0.10), (-0.10, -0.045), (0.10, -0.045), (0.15, 0.10), (0.115, 0.10), (0.072, -0.01), (-0.072, -0.01), (-0.115, 0.10)], d.length, c, 'cast', rot=(tilt, 0, 0), b=0, heat=0.30)
    m.box((0.15, 0.012, d.length - 0.02), c + V((0, 0.012, 0)), 'melt:green', rot=(tilt, 0, 0), b=0.002, inset=0)
    m.move('pour', (0, 0.955, 1.31)); m.lathe([(0.030, -0.13), (0.026, -0.06), (0.034, 0.0), (0.02, 0.02)], (0, 0.955, 1.315), 'melt', n=8, smooth=80); m.fixed()
    m.part('table'); rollers(m, 0, 0, 0.86, 2.98, 9, rails='rust')
    m.part('moulds')
    for i, z in enumerate((1.30, 1.72)):
        m.box((0.52, 0.05, 0.30), (0, PH + 0.005, z), 'cast', b=0.008, heat=0.12 if i == 0 else 0.05)
        for x in (-0.14, 0.14):
            for w, h, dx, dz in ((0.22, 0.06, 0, 0.125), (0.22, 0.06, 0, -0.125)): m.box((w, h, 0.03), (x + dx, PH + 0.055, z + dz), 'cast', b=0.006, heat=0.12)
        for x in (-0.255, -0.015, 0.015, 0.255): m.box((0.03, 0.06, 0.28), (x, PH + 0.055, z), 'cast', b=0.006, heat=0.12)
        for x in (-0.135, 0.135): m.box((0.21, 0.008, 0.22), (x, PH + 0.05 if i == 0 else PH + 0.036, z), 'melt:green', b=0, inset=0)
    # -- charcoal bay and the furnaceman's things on the left
    m.part('bay')
    for z in (-1.62, 0.32): m.box((1.40, 0.78, 0.07), (-1.78, 0.39, z), 'timber', b=0.008, long=0.6); 
    m.box((0.07, 0.86, 2.0), (-2.45, 0.43, -0.65), 'timber', b=0.008, long=0.6)
    for x, z in ((-2.42, -1.56), (-2.42, 0.26), (-1.12, -1.56), (-1.12, 0.26)): m.box((0.10, 2.2, 0.10), (x, -0.14, z), 'timber', b=0.01)
    m.part('coal'); m.sheet(lambda u, v: V((-2.42 + u * 1.42, max(0.0, 0.72 * (1 - u * 0.92) * (0.75 + 0.3 * math.sin(v * 3.1)) + 0.05 * math.sin(u * 23) * math.cos(v * 19) + 0.03 * math.sin(v * 41 + u * 7)), -1.58 + v * 1.86)), 16, 18, 'rock:black', smooth=20)
    for i in range(10): m.rock(rnd.uniform(0.05, 0.10), (rnd.uniform(-1.9, -1.1), 0.05 + rnd.random() * 0.12, rnd.uniform(-1.4, 0.2)), 'rock:black', i, sub=1)
    m.part('tools'); m.bar((-1.02, 0.02, 0.62), (-0.86, 1.62, 0.30), 0.032, mat='timber', kind='rod', n=8); m.box((0.26, 0.34, 0.02), (-1.03, 0.10, 0.63), 'steel', b=0.004, rot=(0.2, 0.3, 0.05)); m.bar((-0.98, 0.05, 0.50), (-0.80, 1.95, 0.26), 0.018, mat='rust', kind='rod', n=6)
    m.part('feed'); rollers(m, 0, 0, -2.98, -2.42, 3, rails='rust', legs=True)
    return m

def press():
    m = Model('press'); m.part('plinth'); plinth(m, 2.5, 2.3, (0, -0.1), 0.18); W = 0.86
    # -- two cast side frames with the way through between them
    out = [(-0.72, 0.18), (0.72, 0.18), (0.72, 0.62), (0.60, 0.78), (0.60, 2.20), (0.76, 2.36), (0.76, 3.18), (0.62, 3.40), (-0.62, 3.40), (-0.76, 3.18), (-0.76, 2.36), (-0.60, 2.20), (-0.60, 0.78), (-0.72, 0.62)]
    for s in (-1, 1):
        m.part('frame%d' % (s > 0)); x = s * W
        m.prism([(-0.72, 0.18), (0.72, 0.18), (0.72, 0.60), (0.58, 0.72), (-0.58, 0.72), (-0.72, 0.60)], 0.26, (x, 0, 0), 'paint:green', rot=(0, -math.pi / 2, 0), b=0.02)
        for z in (-0.46, 0.46): m.box((0.26, 1.62, 0.27), (x, 1.49, z), 'paint:green', b=0.025, long=0.5)
        m.prism([(-0.62, 2.22), (0.62, 2.22), (0.76, 2.40), (0.76, 3.16), (0.60, 3.38), (-0.60, 3.38), (-0.76, 3.16), (-0.76, 2.40)], 0.28, (x, 0, 0), 'paint:green', rot=(0, -math.pi / 2, 0), b=0.03)
        m.bolts([(x + s * 0.14, y, z) for y in (2.45, 3.1) for z in (-0.52, 0.52)], (s, 0, 0), 0.026); m.box((0.36, 0.06, 1.62), (x, 0.21, 0), 'paint:green', b=0.01); m.bolts([(x + s * 0.16, 0.24, z) for z in (-0.72, 0.72)], r=0.024)
        m.lathe([(0, 0), (0.17, 0), (0.17, 0.05), (0.13, 0.08), (0, 0.08)], (x + s * 0.14, 2.85, 0), 'cast', axis=(s, 0, 0), n=22); m.ring_bolts((x + s * 0.19, 2.85, 0), 0.14, 6, (s, 0, 0), 0.012)
    m.part('bed'); m.box((1.50, 0.34, 1.05), (0, 0.42, 0), 'cast', b=0.02); m.box((1.40, 0.10, 0.80), (0, 0.63, 0), 'steel', b=0.01)
    m.box((0.70, 0.13, 0.52), (0, 0.735, 0), 'steel', b=0.01); m.bolts([(x, 0.68, z) for x in (-0.55, 0.55) for z in (-0.3, 0.3)], r=0.02)
    m.part('crown'); m.box((1.50, 0.40, 0.26), (0, 3.16, -0.58), 'paint:green', b=0.02); m.box((1.50, 0.40, 0.26), (0, 3.16, 0.58), 'paint:green', b=0.02); m.box((0.62, 0.16, 0.015), (0, 3.18, 0.717), 'brass', b=0.004, inset=0.012)
    m.rivets((-0.28, 3.18, 0.725), (0.28, 3.18, 0.725), 2, (0, 0, 1), 0.01, 'steel')
    for z in (-0.4, 0.4): m.cyl(0.035, 2.0, (0.0, 3.30, z), 'steel', 'x', 10)
    # -- slides
    m.part('slides')
    for x in (-0.68, 0.68):
        for z in (-0.24, 0.24): m.box((0.10, 1.10, 0.07), (x, 1.72, z), 'steel', b=0.008)
    # -- ram: rest is the top of its stroke; shut it meets the die at 0.8
    m.move('ram', (0, 1.65, 0))
    m.box((1.20, 0.52, 0.44), (0, 1.62, 0), 'cast', b=0.025); m.box((0.92, 0.10, 0.62), (0, 1.32, 0), 'steel', b=0.01); m.box((0.62, 0.115, 0.46), (0, 1.215, 0), 'steel', b=0.012)
    m.bolts([(x, 1.62 + y, 0.22) for x in (-0.45, 0.45) for y in (-0.15, 0.15)], (0, 0, 1), 0.022); m.box((0.24, 0.12, 0.26), (0, 1.93, 0), 'cast', b=0.02); m.cyl(0.055, 0.34, (0, 1.97, 0), 'steel', 'x', 14)
    m.box((0.5, 0.06, 0.012), (0, 1.80, 0.224), 'paint:ochre', b=0, inset=0); m.fixed()
    m.move('rod', (0, 1.97, 0)); m.prism([(-0.10, -0.02), (0.10, -0.02), (0.075, 0.16), (0.075, 0.84), (0.15, 1.0), (-0.15, 1.0), (-0.075, 0.84), (-0.075, 0.16)], 0.15, (0, 1.97, 0), 'cast', b=0.015); m.fixed()
    m.move('crank', (0, 2.85, 0)); m.cyl(0.085, 0.72, (0.62, 2.85, 0), 'steel', 'x', 18); m.cyl(0.085, 0.62, (-0.56, 2.85, 0), 'steel', 'x', 18)
    for x in (-0.20, 0.20): m.prism([(-0.13, -0.16), (0.13, -0.16), (0.12, 0.28), (-0.12, 0.28)], 0.12, (x, 2.85, 0), 'cast', rot=(0, math.pi / 2, 0), b=0.015)
    m.cyl(0.10, 0.36, (0, 3.02, 0), 'steel', 'x', 18); m.fixed()
    m.move('fly', (1.24, 2.85, 0)); m.spoked((1.24, 2.85, 0), 0.68, 0.15, 'paint:red', 6, 'x', 0.11, 0.13, 40); m.cyl(0.085, 0.4, (1.18, 2.85, 0), 'steel', 'x', 16); m.fixed()
    # -- motor on a stand, belt up to the wheel
    m.part('stand'); plinth(m, 1.1, 1.3, (1.86, -0.6), 0.14)
    for x in (1.52, 2.2):
        for z in (-1.0, -0.3): m.bar((x, 0.14, z), (x, 0.84, z), 0.065, 0.065, 'rust', 'L', 0.008)
        m.bar((x, 0.84, -1.08), (x, 0.84, -0.22), 0.07, 0.09, 'rust', 'C', 0.008, roll=math.pi / 2)
    for z in (-0.95, -0.35): m.bar((1.48, 0.90, z), (2.24, 0.90, z), 0.08, 0.05, 'rust', 'C', 0.008, roll=math.pi / 2)
    m.part('motorbody'); m.motor((1.88, 1.18, -0.65), 0.235, 0.62, 'x', 'paint:blue')
    m.tube([(1.95, 1.42, -0.55), (2.15, 1.55, -0.6), (2.30, 1.2, -0.8), (2.25, 0.5, -0.9), (2.1, 0.12, -0.9)], 0.018, 'rubber', 7)
    m.move('motor', (1.24, 1.18, -0.65)); m.lathe([(0, -0.08), (0.135, -0.08), (0.14, 0), (0.135, 0.08), (0, 0.08)], (1.24, 1.18, -0.65), 'cast', 'x', 22); m.cyl(0.03, 0.42, (1.42, 1.18, -0.65), 'steel', 'x', 10); m.box((0.02, 0.03, 0.09), (1.152, 1.18, -0.65), 'steel', b=0.003); m.fixed()
    m.part('belt'); m.belt((1.24, 1.18, -0.65), 0.14, (1.24, 2.85, 0), 0.68, 0.13)
    # -- feed rollers either side of the dies
    for nm, z in (('roll_a', -0.62), ('roll_b', 0.62)): m.move(nm, (0, PH - 0.055, z)); m.cyl(0.055, 1.30, (0, PH - 0.055, z), 'steel', 'x', 16); m.box((0.025, 0.02, 0.09), (0.665, PH - 0.055, z), 'paint:red', b=0.004)
    m.fixed()
    m.part('infeed'); rollers(m, 0, 0, -2.98, -0.74, 9, rails='paint:green'); m.part('outfeed'); rollers(m, 0, 0, 0.74, 2.98, 9, rails='paint:green')
    # -- rack of dies and the switchgear on the left
    m.part('rack')
    for x in (-2.36, -1.42):
        for z in (-0.95, 0.35): m.bar((x, -0.1, z), (x, 1.68, z), 0.055, 0.055, 'paint:grey', 'L', 0.007)
    for y in (0.22, 0.82, 1.42): m.box((1.02, 0.035, 1.38), (-1.89, y, -0.30), 'rust' if y < 1 else 'timber', b=0.005, long=0.6)
    m.part('dies'); k = 0
    for y in (0.24, 0.84, 1.44):
        for z in (-0.72, -0.28, 0.14):
            k += 1
            if k == 5: continue
            w = rnd.uniform(0.36, 0.62); m.box((w, 0.13, 0.32), (-1.9 + rnd.uniform(-0.1, 0.1), y + 0.07, z), 'steel' if k % 3 else 'cast', b=0.01, rot=(0, rnd.uniform(-0.06, 0.06), 0)); m.box((w * 0.6, 0.09, 0.22), (-1.9, y + 0.175, z), ('steel', 'paint:ochre', 'cast')[k % 3], b=0.01)
    m.part('switch'); m.box((0.44, 0.62, 0.20), (-1.30, 1.72, 0.76), 'paint:grey', b=0.012); m.box((0.40, 0.56, 0.02), (-1.30, 1.72, 0.866), 'paint:pale', b=0.006)
    m.bar((-1.30, -0.1, 0.74), (-1.30, 1.42, 0.74), 0.07, 0.07, 'rust', 'C', 0.007)
    for x, c in ((-1.40, 'red'), (-1.30, 'green')): m.lathe([(0, 0), (0.032, 0), (0.028, 0.02), (0, 0.024)], (x, 1.60, 0.876), 'paint:' + c, axis=(0, 0, 1), n=12)
    m.lathe([(0, 0), (0.026, 0), (0.02, 0.022), (0, 0.026)], (-1.18, 1.60, 0.876), 'lamp:amber', axis=(0, 0, 1), n=10); m.gauge((-1.30, 1.84, 0.872), (0, 0, 1), 0.07)
    m.tube([(-1.30, 2.03, 0.76), (-1.28, 2.3, 0.72), (-1.1, 2.6, 0.62), (-1.0, 2.7, 0.5)], 0.02, 'rubber', 7)
    m.part('scrap'); m.lathe([(0.0, 0.03), (0.22, 0.03), (0.22, 0.0), (0.24, 0.0), (0.27, 0.52), (0.255, 0.52), (0.235, 0.10), (0, 0.10)], (1.7, 0.0, 0.95), 'rust', n=20)
    for i in range(12): a = rnd.random() * TAU; r = rnd.random() * 0.17; m.box((0.10, 0.006, 0.05), (1.7 + r * math.sin(a), 0.40 + rnd.random() * 0.16, 0.95 + r * math.cos(a)), 'steel', rot=(rnd.uniform(-1, 1), rnd.random() * 6, rnd.uniform(-1, 1)), b=0, inset=0)
    m.part('wire'); m.bar((1.0, 3.38, -0.6), (1.75, 2.9, -1.0), 0.03, 0.03, 'rust', 'L', 0.005); m.cyl(0.04, 0.10, (1.75, 2.88, -1.0), 'concrete:brown', n=10)
    return m

def bench():
    m = Model('bench'); T = 0.94
    m.part('legs')
    for x in (-2.55, -0.95, 0.95, 2.55):
        for z in (-1.52, 1.18): m.box((0.10, T + 1.2, 0.10), (x, (T - 1.3) / 2, z), 'paint:blue', b=0.01, long=0.6)
        m.bar((x, 0.24, -1.52), (x, 0.24, 1.18), 0.06, 0.06, 'paint:blue', 'L', 0.007)
    for z in (-1.52, 1.18): m.bar((-2.6, T - 0.10, z), (2.6, T - 0.10, z), 0.06, 0.12, 'paint:blue', 'C', 0.008, roll=math.pi / 2)
    m.part('top_l'); m.planks(1.70, 2.92, (-1.80, T + 0.02, -0.16), 6, t=0.06); m.part('top_r'); m.planks(1.70, 2.92, (1.80, T + 0.02, -0.16), 6, t=0.06)
    m.part('top_m'); m.box((1.94, 0.05, 2.92), (0, T + 0.018, -0.16), 'steel', b=0.006, long=0.5); m.bolts([(x, T + 0.043, z) for x in (-0.88, 0.88) for z in (-1.5, 1.2)], r=0.016)
    m.part('shelf'); m.box((5.0, 0.04, 1.2), (0, 0.27, -0.75), 'timber', b=0.005, long=0.8)
    m.part('under')
    for x, w, c in ((-2.05, 0.5, 'red'), (-1.35, 0.42, 'green'), (1.5, 0.55, 'grey'), (2.2, 0.4, 'ochre')): m.box((w, 0.34, 0.44), (x, 0.46, -0.6), 'paint:' + c, b=0.012, rot=(0, rnd.uniform(-0.08, 0.08), 0)); m.box((w * 0.35, 0.03, 0.02), (x, 0.52, -0.37), 'steel', b=0.004)
    # -- turntable with four fixtures
    C = V((0, T + 0.05, 0.12)); m.part('ring'); m.lathe([(0.78, 0), (0.80, 0.0), (0.80, 0.03), (0.70, 0.035)], C, 'cast', n=34)
    m.move('table', C); m.lathe([(0, 0.055), (0.05, 0.055), (0.74, 0.055), (0.76, 0.045), (0.76, 0.012), (0.70, 0.0)][::-1], C, 'steel', n=34, smooth=30, long=0.35); m.cyl(0.11, 0.08, C + V((0, 0.09, 0)), 'cast', n=20); m.bolt(C + V((0, 0.13, 0)), r=0.03)
    for i in range(4):
        M = Matrix.Translation(C) @ Matrix.Rotation(i * TAU / 4, 4, 'Y')
        m.box((0.26, 0.05, 0.26), (0, 0.078, 0.47), 'cast', M=M, b=0.008)
        for x in (-0.115, 0.115): m.box((0.03, 0.07, 0.14), (x, 0.135, 0.47), 'steel', M=M, b=0.005); m.cyl(0.012, 0.10, M @ V((x * 1.4, 0.14, 0.47)), 'steel', axis=tuple(M.to_3x3() @ V((1, 0, 0))), n=8)
        m.box((0.17, 0.035, 0.17), (0, 0.122, 0.47), 'rust', M=M, b=0.006); m.cyl(0.045, 0.06, M @ V((0, 0.16, 0.47)), 'steel', n=12)
    m.fixed()
    # -- gantry behind: posts, a shelf of small parts, lamp, the drill head on an arm
    m.part('gantry')
    for x in (-2.35, 2.35): m.bar((x, T + 0.04, -1.45), (x, 2.72, -1.45), 0.09, 0.09, 'paint:blue', 'C', 0.008)
    m.bar((-2.45, 2.66, -1.45), (2.45, 2.66, -1.45), 0.09, 0.13, 'paint:blue', 'I', 0.009, roll=math.pi / 2); m.bar((-2.35, 1.72, -1.45), (2.35, 1.72, -1.45), 0.05, 0.05, 'paint:blue', 'L', 0.007)
    m.part('board'); m.box((4.4, 0.62, 0.03), (0, 1.40, -1.50), 'timber', b=0.004, long=0.7)
    m.part('bins')
    for i in range(9):
        x = -2.0 + i * 0.5
        if abs(x) < 0.3: continue
        c = ('red', 'blue', 'ochre', 'grey')[i % 4]; m.prism([(-0.13, 0), (0.13, 0), (0.17, 0.09), (0.02, 0.17), (-0.13, 0.17)], 0.34, (x, 1.76, -1.36), 'paint:' + c, rot=(0, -math.pi / 2, 0), b=0.005); m.box((0.28, 0.03, 0.18), (x, 1.90, -1.36), ('steel', 'brass', 'rust')[i % 3], b=0.004)
    m.part('handtools')
    for i in range(8): x = -1.9 + i * 0.27; m.box((0.03, rnd.uniform(0.20, 0.34), 0.014), (x, 1.42, -1.475), ('steel', 'timber', 'rust')[i % 3], b=0.003, rot=(0, 0, rnd.uniform(-0.08, 0.08))); m.box((0.07, 0.05, 0.02), (x, 1.54, -1.472), 'steel', b=0.004)
    m.part('column'); m.cyl(0.07, 1.82, (0, T + 0.92, -1.02), 'steel', 'y', 18, long=0.6); m.box((0.40, 0.06, 0.40), (0, T + 0.07, -1.02), 'cast', b=0.012); m.bolts([(x, T + 0.10, -1.02 + z) for x in (-0.15, 0.15) for z in (-0.15, 0.15)], r=0.017)
    m.part('drillhead'); m.box((0.26, 0.34, 0.80), (0, 2.02, -0.68), 'paint:green', b=0.03, seg=2); m.cyl(0.12, 0.30, (0, 2.02, -1.02), 'cast', n=18); m.cyl(0.10, 0.34, (0, 1.90, -0.35), 'paint:green', n=20); m.motor((0, 2.32, -0.72), 0.11, 0.30, 'z', 'paint:grey', foot=False)
    m.lathe([(0, 0), (0.05, 0), (0.05, 0.05), (0, 0.05)], (0.13, 1.98, -0.42), 'steel', axis=(1, 0, 0), n=12)
    for a in (0.4, 2.5, 4.6): m.bar((0.17, 1.98, -0.42), (0.19, 1.98 + 0.24 * math.cos(a), -0.42 + 0.24 * math.sin(a)), 0.014, mat='steel', kind='rod', n=6); m.rock(0.022, (0.19, 1.98 + 0.24 * math.cos(a), -0.42 + 0.24 * math.sin(a)), 'rubber', 1, 1.0, 1, 0)
    m.move('quill', (0, 1.72, -0.35)); m.cyl(0.05, 0.36, (0, 1.66, -0.35), 'steel', n=14); m.lathe([(0, -0.30), (0.012, -0.30), (0.014, -0.10), (0.03, -0.09), (0.05, -0.02), (0.05, 0.05), (0, 0.05)], (0, 1.46, -0.35), 'steel', n=12); m.fixed()
    # -- two arms off a car plant, bolted to the bench
    for s, nm in ((-1, 'a'), (1, 'b')):
        B = V((s * 1.42, T + 0.05, 0.12)); m.part('arm' + nm); m.box((0.52, 0.05, 0.52), B + V((0, 0.02, 0)), 'cast', b=0.01); m.bolts([B + V((x, 0.045, z)) for x in (-0.2, 0.2) for z in (-0.2, 0.2)], r=0.02); m.lathe([(0.21, 0.04), (0.19, 0.16), (0.16, 0.18), (0, 0.18)], B, 'paint:ochre', n=24)
        m.move('arm_' + nm, B + V((0, 0.18, 0))); P = B + V((0, 0.18, 0)); e = -s
        m.lathe([(0.15, 0), (0.15, 0.10), (0.12, 0.14), (0, 0.14)], P, 'paint:ochre', n=22); m.box((0.20, 0.34, 0.26), P + V((0, 0.27, 0)), 'paint:ochre', b=0.03, seg=2)
        E = P + V((e * 0.34, 0.72, 0)); S0 = P + V((0, 0.36, 0)); m.cyl(0.10, 0.34, S0, 'cast', 'z', 18)
        for z in (-0.11, 0.11): m.bar(S0 + V((0, 0, z)), E + V((0, 0, z)), 0.045, 0.14, 'paint:ochre', 'box', b=0.012, ext=0.04, up=(0, 0, 1), roll=0)
        m.bar(S0 + V((-e * 0.05, 0.10, 0.17)), E + V((-e * 0.02, 0.08, 0.17)), 0.045, mat='steel', kind='rod', n=10); m.cyl(0.085, 0.36, E, 'cast', 'z', 18)
        m.tube([P + V((-e * 0.10, 0.10, 0.14)), P + V((-e * 0.20, 0.45, 0.18)), E + V((-e * 0.12, 0.16, 0.12)), E + V((e * 0.15, 0.10, 0.09))], 0.017, 'rubber', 7)
        m.move('fore_' + nm, E, 'arm_' + nm)
        m.box((0.36, 0.13, 0.13), E + V((e * 0.20, 0, 0)), 'paint:ochre', b=0.02, seg=2); m.cyl(0.055, 0.26, E + V((e * 0.45, 0, 0)), 'steel', 'x', 16)
        W = E + V((e * 0.60, -0.02, 0)); m.box((0.10, 0.12, 0.12), W, 'cast', b=0.012)
        if s < 0: m.cyl(0.026, 0.20, W + V((e * 0.05, -0.14, 0)), 'brass', axis=(e * 0.35, -1, 0), n=12); m.cyl(0.010, 0.10, W + V((e * 0.10, -0.27, 0)), 'steel', axis=(e * 0.35, -1, 0), n=8, heat=0.8)
        else:
            m.cyl(0.05, 0.14, W + V((0, -0.11, 0)), 'cast', n=14)
            for z in (-0.045, 0.045): m.box((0.05, 0.16, 0.018), W + V((0, -0.24, z)), 'steel', b=0.004)
        m.fixed()
    # -- vice, work in hand, lamp
    m.part('vice'); q = V((-2.25, T + 0.05, 1.0)); m.box((0.16, 0.10, 0.20), q + V((0, 0.05, 0)), 'paint:blue', b=0.015); m.box((0.18, 0.09, 0.06), q + V((0, 0.13, 0.06)), 'cast', b=0.008); m.box((0.18, 0.09, 0.06), q + V((0, 0.13, 0.17)), 'cast', b=0.008); m.cyl(0.014, 0.22, q + V((0, 0.08, 0.28)), 'steel', 'z', 8); m.cyl(0.008, 0.20, q + V((0, 0.08, 0.37)), 'steel', 'x', 6)
    m.part('work')
    for i in range(6): m.box((rnd.uniform(0.10, 0.2), 0.02, 0.14), (-2.1 + rnd.uniform(0, 0.4), T + 0.07 + 0.021 * i, -0.6 + rnd.uniform(-0.02, 0.02)), 'steel', b=0.002, inset=0, rot=(0, rnd.uniform(-0.2, 0.2), 0))
    for i in range(4): m.cyl(0.055, 0.09, (2.0 + 0.14 * (i % 2), T + 0.095, -0.6 + 0.15 * (i // 2)), 'brass' if i % 2 else 'steel', n=14)
    m.box((0.30, 0.16, 0.2), (2.3, T + 0.13, 0.7), 'paint:olive', b=0.01, rot=(0, 0.4, 0))
    m.part('lamp'); m.tube([(-1.0, 2.6, -1.42), (-0.95, 2.75, -1.1), (-0.8, 2.6, -0.7), (-0.75, 2.45, -0.6)], 0.014, 'steel', 6); m.lathe([(0.0, 0.10), (0.03, 0.10), (0.05, 0.04), (0.14, -0.03), (0.13, -0.03), (0.04, 0.03), (0, 0.03)], (-0.75, 2.38, -0.6), 'paint:grey', n=16)
    m.part('cable'); m.tube([(-2.35, 2.74, -1.40), (-2.52, 2.4, -1.45), (-2.50, 1.4, -1.5), (-2.52, 0.4, -1.5)], 0.016, 'rubber', 6); m.cyl(0.035, 0.09, (-2.35, 2.75, -1.0), 'concrete:brown', n=10); m.bar((-2.35, 2.71, -1.45), (-2.35, 2.71, -0.95), 0.035, 0.035, 'rust', 'L', 0.005)
    m.part('switch'); m.box((0.30, 0.40, 0.14), (1.75, 2.2, -1.43), 'paint:grey', b=0.01); m.gauge((1.75, 2.28, -1.36), (0, 0, 1), 0.055); m.lathe([(0, 0), (0.024, 0), (0.02, 0.02), (0, 0.024)], (1.68, 2.1, -1.36), 'paint:red', axis=(0, 0, 1), n=10); m.lathe([(0, 0), (0.024, 0), (0.02, 0.02), (0, 0.024)], (1.80, 2.1, -1.36), 'paint:green', axis=(0, 0, 1), n=10)
    m.part('feeds')
    for x in (-2, 2): rollers(m, x, 0, -2.98, -1.66, 6, rails='paint:blue')
    m.part('outfeed'); rollers(m, 0, 0, 1.36, 2.98, 7, rails='paint:blue')
    return m
MACHINES = ['cupola', 'press', 'bench']
