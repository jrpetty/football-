"""The two rigs: the drop hammer and the walking beam."""
from mk import *

def lattice(m, corners0, y0, corners1, y1, rings, mat='paint:ochre', r=0.048, brace=0.034, part=True, skip=()):
    """four tubes leaning together, with rings and crossed braces, clamped as scaffolding is"""
    def at(i, y): a, b = V((corners0[i][0], y0, corners0[i][1])), V((corners1[i][0], y1, corners1[i][1])); return a.lerp(b, (y - y0) / (y1 - y0))
    def clamp(p, d): m.box((r * 1.9, 0.075, r * 1.75), (0, 0, 0), 'zinc', M=Matrix.Translation(p) @ frame(d).to_4x4(), b=0.012)
    lv = [y0] + rings + [y1]
    for k in range(len(rings) + 1):
        a, b = lv[k], lv[k + 1]
        if part: m.part('leg%d' % k)
        for i in range(4):
            m.bar(at(i, a), at(i, b), r, mat=mat, kind='tube', n=9)
            if k: d = (at(i, b) - at(i, a)).normalized(); m.cyl(r * 0.68, 0.13, at(i, a), 'zinc', axis=tuple(d), n=9)
        if k == 0: continue
        if part: m.part('ring%d' % k)
        for i in range(4):
            j = (i + 1) % 4; p, q = at(i, a), at(j, a); e = (q - p).normalized(); m.bar(p - e * 0.09, q + e * 0.09, brace, mat='zinc', kind='tube', n=8)
            clamp(p, e); clamp(q, e)
            if (k, i) in skip: continue
            m.bar(at(i, a + 0.1), at(j, b - 0.1), brace * 0.85, mat='zinc', kind='tube', n=7); m.bar(at(j, a + 0.1), at(i, b - 0.1), brace * 0.85, mat='rust', kind='tube', n=7)
    return at

def posts(m, pts, y=0.95, down=-2.6, w=0.17):
    for x, z in pts:
        m.box((w, y - down, w), (x + rnd.uniform(-0.02, 0.02), (y + down) / 2, z), 'timber', b=0.012, rot=(rnd.uniform(-0.01, 0.01), rnd.uniform(-0.1, 0.1), rnd.uniform(-0.01, 0.01)))
        m.box((w * 2.1, 0.09, w * 2.1), (x, -0.02, z), 'timber', b=0.012, rot=(0, rnd.uniform(-0.2, 0.2), 0))

def engine(m, x, y, z, s=1.0, mat='paint:green', stack=1.2, wheel='fly', pulley='pulley', px=-0.62):
    """a one-lunged stationary engine: crankcase, water hopper, two heavy flywheels on a shaft along x"""
    m.part('engine')
    m.box((0.40 * s, 0.34 * s, 0.70 * s), (x, y - 0.02 * s, z), mat, b=0.03, seg=2)                                    # crankcase
    m.box((0.48 * s, 0.05, 0.84 * s), (x, y - 0.21 * s, z), 'cast', b=0.008); m.bolts([(x + a * 0.2 * s, y - 0.185 * s, z + b * 0.37 * s) for a in (-1, 1) for b in (-1, 1)], r=0.014)
    m.box((0.33 * s, 0.36 * s, 0.34 * s), (x, y + 0.29 * s, z - 0.12 * s), mat, b=0.03, seg=2, taper=(1.12, 1.12))         # water hopper
    m.box((0.27 * s, 0.03, 0.28 * s), (x, y + 0.468 * s, z - 0.12 * s), 'rust', b=0.004)
    m.lathe([(0, -0.17 * s), (0.125 * s, -0.17 * s), (0.125 * s, 0.10 * s), (0.155 * s, 0.10 * s), (0.155 * s, 0.13 * s), (0.10 * s, 0.17 * s), (0, 0.17 * s)], (x, y + 0.11 * s, z + 0.42 * s), 'cast', 'z', 18)      # cylinder head
    m.ring_bolts((x, y + 0.11 * s, z + 0.55 * s), 0.13 * s, 6, (0, 0, 1), 0.011)
    m.cyl(0.05 * s, 0.10 * s, (x - 0.21 * s, y + 0.08 * s, z + 0.28 * s), 'brass', 'x', 12); m.tube([(x - 0.2 * s, y + 0.15 * s, z + 0.3 * s), (x - 0.22 * s, y + 0.33 * s, z + 0.25 * s), (x - 0.12 * s, y + 0.42 * s, z + 0.08 * s)], 0.007, 'brass', 6)
    m.tube([(x + 0.12 * s, y + 0.2 * s, z + 0.44 * s), (x + 0.24 * s, y + 0.3 * s, z + 0.42 * s), (x + 0.28 * s, y + 0.55 * s, z + 0.3 * s)], 0.008, 'rubber', 6)
    # air cleaner, oil can, plate with the maker's name
    m.cyl(0.075 * s, 0.13 * s, (x + 0.02, y + 0.34 * s, z + 0.40 * s), 'paint:black', 'y', 16); m.cyl(0.03 * s, 0.1 * s, (x + 0.02, y + 0.26 * s, z + 0.42 * s), 'cast', 'y', 10)
    m.box((0.16 * s, 0.09 * s, 0.006), (x, y + 0.02, z - 0.353 * s), 'brass', b=0.002, inset=0); m.rivets((x - 0.07 * s, y + 0.02, z - 0.357 * s), (x + 0.07 * s, y + 0.02, z - 0.357 * s), 2, (0, 0, -1), 0.006, 'steel')
    # exhaust
    m.part('exhaust'); e = 0.036 * s; ex, ez = x + 0.17 * s, z + 0.44 * s
    m.tube([(ex - 0.06, y + 0.17 * s, ez), (ex + 0.03, y + 0.21 * s, ez - 0.03), (ex + 0.05, y + 0.34 * s, ez - 0.03), (ex + 0.05, y + 0.5 * s, ez - 0.03)], e, 'rust', 10, heat=0.12)
    m.lathe([(e, 0), (e * 2.1, 0.04), (e * 2.1, 0.30), (e, 0.34), (e, stack - 0.5 * s), (e * 0.8, stack - 0.5 * s), (e * 0.8, stack - 0.54 * s), (0, stack - 0.54 * s)], (ex + 0.05, y + 0.48 * s, ez - 0.03), 'rust', 'y', 14)
    m.move('fly', (x, y + 0.02 * s, z))
    for k in (-1, 1): m.spoked((x + k * 0.33 * s, y + 0.02 * s, z), 0.40 * s, 0.075 * s, mat if k > 0 else 'cast', 6, 'x', 0.052 * s, 0.075 * s, 34)
    m.cyl(0.028 * s, 0.98 * s, (x, y + 0.02 * s, z), 'steel', 'x', 10); m.box((0.02, 0.05 * s, 0.03 * s), (x + 0.42 * s, y + 0.1 * s, z), 'steel', b=0.003)
    if pulley: m.lathe([(0, -0.07), (0.115 * s, -0.07), (0.12 * s, 0), (0.115 * s, 0.07), (0, 0.07)], (x + px * s, y + 0.02 * s, z), 'steel', 'x', 20); m.cyl(0.028 * s, 0.5 * s, (x - 0.5 * s, y + 0.02 * s, z), 'steel', 'x', 10)
    m.fixed(); return (ex + 0.05, y + 0.48 * s + stack - 0.5 * s, ez - 0.03)

def rig():
    m = Model('rig'); D = 1.02
    # -- what it stands on
    m.part('posts'); posts(m, [(-1.5, 0), (1.5, 0), (0.0, -1.55), (-1.3, -2.68), (1.3, -2.68)], 0.86)
    m.part('sills')
    for x in (-1.52, 1.52): m.bar((x, D - 0.12, -2.84), (x, D - 0.12, 1.7), 0.09, 0.18, 'paint:primer', 'I', 0.012, up=(0, 1, 0), roll=math.pi / 2)
    m.part('joists')
    for z in (-2.76, -1.62, -0.62, 0.62, 1.62): m.bar((-1.5, D - 0.12, z), (1.5, D - 0.12, z), 0.07, 0.15, 'rust', 'C', 0.010, up=(0, 1, 0), roll=math.pi / 2)
    for x in (-1.5, 1.5):
        for z in (-2.76, -1.62, -0.62, 0.62, 1.62): m.bolts([(x + 0.055 * (1 if x > 0 else -1), D - 0.12 + dy, z) for dy in (-0.045, 0.045)], (1 if x > 0 else -1, 0, 0), 0.013)
    # -- the deck, with the hole it works through
    m.part('deck_l'); m.planks(1.12, 3.3, (-1.08, D, 0.02), 5)
    m.part('deck_r'); m.planks(1.12, 3.3, (1.08, D, 0.02), 5)
    m.part('deck_b'); m.planks(1.02, 1.05, (0, D, -1.12), 5)
    m.part('deck_e'); m.planks(3.24, 1.08, (0, D, -2.22), 6, axis='x') if False else m.planks(1.1, 3.2, (0, D, -2.24), 6, axis='x')
    # -- derrick
    at = lattice(m, [(-1.58, -1.58), (1.58, -1.58), (1.58, 1.58), (-1.58, 1.58)], -2.6, [(-0.36, -0.44), (0.36, -0.44), (0.36, 0.30), (-0.36, 0.30)], 5.86, [1.12, 2.55, 3.85, 4.95], skip={(1, 2), (1, 0)})
    m.part('crown')
    for x in (-0.36, 0.36): m.bar((x, 5.9, -0.62), (x, 5.9, 0.46), 0.07, 0.12, 'paint:ochre', 'C', 0.009, roll=math.pi / 2)
    for z in (-0.6, 0.44): m.bar((-0.42, 5.9, z), (0.42, 5.9, z), 0.07, 0.12, 'paint:ochre', 'C', 0.009, roll=math.pi / 2)
    m.planks(0.16, 1.0, (-0.52, 5.98, -0.07), 1); m.planks(0.16, 1.0, (0.52, 5.98, -0.07), 1)
    for x in (-0.36, 0.36): m.bearing((x, 6.06, -0.17), 0.032, 'x', foot=0.095)
    m.cyl(0.026, 0.95, (0, 6.06, -0.17), 'steel', 'x', 12)
    m.lathe([(0, 0), (0.06, 0), (0.07, 0.03), (0.055, 0.12), (0, 0.14)], (0.36, 6.02, 0.4), 'lamp:red' if False else 'lamp:amber', n=12); m.cyl(0.075, 0.03, (0.36, 6.01, 0.4), 'paint:black', n=12)
    m.move('sheave', (0, 6.06, -0.17)); m.pulley((0, 6.06, -0.17), 0.175, 0.075, 'cast'); m.fixed()
    # -- ladder up the side
    m.part('ladder'); m.ladder((1.66, 1.05, 0.55), (0.62, 5.75, 0.02), 0.34, 'zinc', (0, 0, 1))
    # -- guides, collar, drill steel
    m.part('guides')
    for x in (-0.31, 0.31): m.bar((x, D, 0), (x, 4.75, 0), 0.075, 0.075, 'rust', 'T', 0.011, up=(0, 0, 1)); m.bar((x, 4.7, 0), (x * 1.75, 4.95, 0.0), 0.05, 0.05, 'rust', 'L', 0.007)
    m.bar((-0.36, 4.72, 0.0), (0.36, 4.72, 0.0), 0.06, 0.06, 'rust', 'L', 0.008)
    for x in (-0.31, 0.31): m.box((0.16, 0.014, 0.2), (x, D + 0.03, 0), 'rust', b=0.003); m.bolts([(x + a * 0.05, D + 0.037, b * 0.07) for a in (-1, 1) for b in (-1, 1)], r=0.011)
    m.part('collar')
    m.lathe([(0.115, -1.2), (0.17, -1.2), (0.17, 0.10), (0.215, 0.10), (0.215, 0.135), (0.115, 0.135)], (0, D, 0), 'rust', n=22); m.ring_bolts((0, D + 0.135, 0), 0.188, 8, r=0.012)
    for x in (-1, 1): m.bar((x * 0.5, D - 0.07, -0.62), (x * 0.5, D - 0.07, 0.62), 0.08, 0.12, 'rust', 'C', 0.009, roll=math.pi / 2)
    m.cyl(0.052, 2.6, (0, 0.25, 0), 'steel', n=6, b=0.004); m.lathe([(0, 0), (0.06, 0), (0.105, 0.05), (0.105, 0.10), (0.095, 0.115), (0, 0.115)], (0, 1.48, 0), 'steel', n=18)
    # -- the hammer hangs from its eye
    H = 2.62; m.move('hammer', (0, H, 0)); y0 = H - 1.02
    m.lathe([(0, y0), (0.13, y0), (0.185, y0 + 0.05), (0.185, y0 + 0.17), (0.172, y0 + 0.18), (0.172, y0 + 0.62), (0.185, y0 + 0.63), (0.185, y0 + 0.74), (0.12, y0 + 0.80), (0.05, y0 + 0.82), (0, y0 + 0.82)], (0, 0, 0), 'cast', n=28)
    for y in (0.24, 0.54): m.box((0.62, 0.075, 0.12), (0, y0 + y, 0), 'paint:red', b=0.01); [m.bolt((x, y0 + y, 0.06), (0, 0, 1), 0.012) for x in (-0.23, 0.23)]
    for x in (-0.31, 0.31): m.box((0.03, 0.42, 0.15), (x * 0.92, y0 + 0.39, 0), 'steel', b=0.006)
    m.tube([(-0.07, y0 + 0.78, 0), (-0.075, y0 + 0.92, 0), (0, H, 0), (0.075, y0 + 0.92, 0), (0.07, y0 + 0.78, 0)], 0.018, 'steel', 8); m.fixed()
    m.move('cable', (0, H, 0)); m.lathe([(0.011, 0), (0.011, 1)], (0, H, 0), 'rope:grey', n=6, uvscale=1); m.fixed()
    # -- winch
    m.part('winch'); wy, wz = 1.66, -1.86
    for x in (-1.12, 0.02):
        for z in (-0.32, 0.32): m.bar((x, D + 0.03, wz + z), (x, wy - 0.05, wz + z * 0.25), 0.065, 0.065, 'paint:ochre', 'L', 0.008)
        m.box((0.10, 0.03, 0.86), (x, D + 0.035, wz), 'paint:ochre', b=0.004); m.box((0.10, 0.05, 0.30), (x, wy - 0.10, wz), 'paint:ochre', b=0.005); m.bearing((x, wy, wz), 0.034, 'x', foot=0.075)
        m.bolts([(x, D + 0.05, wz + z) for z in (-0.38, 0.38)], r=0.014)
    m.bar((-1.12, D + 0.35, wz - 0.24), (0.02, D + 0.35, wz - 0.24), 0.05, 0.05, 'paint:ochre', 'L', 0.007)
    m.move('drum', (0, wy, wz))
    m.cyl(0.032, 1.66, (-0.42, wy, wz), 'steel', 'x', 12); m.cyl(0.15, 0.80, (-0.55, wy, wz), 'rust', 'x', 22)
    for k in range(17): m.lathe([(0.155, -0.0125), (0.172, 0), (0.155, 0.0125)], (-0.86 + k * 0.024, wy, wz), 'rope:grey', 'x', 16, smooth=89)
    for x in (-0.97, -0.13): m.lathe([(0.05, -0.014), (0.30, -0.014), (0.30, 0.014), (0.05, 0.014)], (x, wy, wz), 'paint:red', 'x', 30); m.ring_bolts((x + (-0.014 if x < -0.5 else 0.014), wy, wz), 0.10, 6, (-1 if x < -0.5 else 1, 0, 0), 0.011)
    m.move('pulley', (0.30, wy, wz)); m.spoked((0.30, wy, wz), 0.33, 0.13, 'cast', 5, 'x', 0.03, 0.055, 32); m.fixed()
    m.part('brake'); m.lathe([(0.315, -0.02), (0.325, -0.02), (0.325, 0.02), (0.315, 0.02), (0.315, -0.02)], (-1.0, wy, wz), 'steel', 'x', 26, a0=0.5, a1=5.2)
    m.bar((-1.0, D + 0.05, wz + 0.44), (-1.0, 2.05, wz + 0.62), 0.03, 0.012, 'steel', 'box'); m.cyl(0.02, 0.14, (-1.0, 2.08, wz + 0.63), 'rubber', (0, 1, 0.55), 10)
    # -- the line to the crown
    m.part('line'); m.bar((-0.56, wy + 0.16, wz - 0.03), (0, 6.12, -0.345), 0.022, mat='rope:grey', kind='rod', n=6, b=0.001, long=9)
    # -- engine
    m.part('bed')
    for x in (0.62, 1.12): m.bar((x, D + 0.075, -2.86), (x, D + 0.075, -1.72), 0.07, 0.11, 'rust', 'C', 0.009, roll=math.pi / 2)
    top = engine(m, 0.88, 1.36, -2.30, 0.92, stack=2.0, px=-0.63)
    m.part('belt'); m.belt((0.30, 1.378, -2.30), 0.110, (0.30, wy, wz), 0.33, 0.10)
    # -- fuel, tools, a roof of roofing sheet
    m.part('tank'); m.cyl(0.17, 0.62, (-0.62, 1.93, -2.62), 'paint:red', 'x', 24, b=0.03); m.cyl(0.035, 0.05, (-0.45, 2.11, -2.62), 'brass', n=12)
    for x in (-0.82, -0.42): m.bar((x, D, -2.62), (x, 1.77, -2.62), 0.045, 0.045, 'rust', 'L', 0.006); m.lathe([(0.172, -0.02), (0.178, -0.02), (0.178, 0.02), (0.172, 0.02)], (x, 1.93, -2.62), 'steel', 'x', 20)
    m.tube([(-0.36, 1.78, -2.62), (-0.1, 1.55, -2.66), (0.35, 1.45, -2.66), (0.62, 1.55, -2.45)], 0.011, 'rubber', 7)
    m.part('box'); m.box((0.46, 0.24, 0.26), (-1.2, D + 0.15, -2.55), 'paint:blue', b=0.012, rot=(0, 0.12, 0)); m.box((0.48, 0.05, 0.28), (-1.2, D + 0.285, -2.55), 'paint:blue', b=0.01, rot=(0, 0.12, 0)); m.box((0.05, 0.05, 0.015), (-1.17, D + 0.24, -2.415), 'brass', b=0.004)
    m.part('roofposts')
    for x in (-1.46, 1.46):
        for z, h in ((-2.80, 2.70), (-1.66, 3.02)): m.bar((x, D, z), (x, h, z), 0.07, 0.07, 'timber', 'box', b=0.007)
        m.bar((x, 2.66, -2.92), (x, 3.03, -1.46), 0.055, 0.09, 'timber', 'box', b=0.006)
    for z, h in ((-2.86, 2.72), (-2.2, 2.885), (-1.56, 3.045)): m.bar((-1.6, h, z), (1.62, h, z), 0.05, 0.06, 'timber', 'box', b=0.006)
    m.part('roof')
    for i, x in enumerate((-1.16, -0.38, 0.40)): m.corrugated(0.86, 1.62, (x, 2.945 + 0.012 * (i % 2), -2.18), rot=(math.pi / 2 + 0.247, 0, 0), mat=('zinc', 'rust', 'zinc')[i])
    m.corrugated(0.50, 1.10, (1.42, 3.005, -1.97), rot=(math.pi / 2 + 0.247, 0, 0), mat='zinc')
    # -- the chute the broken rock goes down
    m.part('chute'); a, b = V((0, 1.36, 0.40)), V((0, 0.86, 2.92)); d = (b - a); L = d.length; tilt = math.atan2(-d.y, d.z); c = (a + b) / 2
    m.box((0.66, 0.012, L), c, 'steel', rot=(tilt, 0, 0), b=0.003, long=0.5)
    for x in (-1, 1): m.box((0.012, 0.20, L), c + V((x * 0.335, 0.095, 0.02)), 'paint:ochre', rot=(tilt, 0, x * -0.16), b=0.003, grain='z', long=0.5); m.bar(a + V((x * 0.352, 0.198, 0.04)), b + V((x * 0.352, 0.198, 0.04)), 0.03, 0.03, 'paint:ochre', 'L', 0.005)
    for t in (0.2, 0.5, 0.8): q = a.lerp(b, t); m.bar(q + V((-0.36, -0.03, 0)), q + V((0.36, -0.03, 0)), 0.045, 0.045, 'rust', 'L', 0.006)
    m.part('chutelegs')
    for x in (-0.32, 0.32): m.bar((x * 1.25, -0.9, 2.62), (x, 0.87, 2.62), 0.05, 0.05, 'rust', 'L', 0.007); m.bar((x * 1.2, 0.1, 2.62), (x, 1.0, 1.9), 0.035, 0.035, 'rust', 'L', 0.006)
    m.bar((-0.36, 0.42, 2.62), (0.36, 0.42, 2.62), 0.035, 0.035, 'rust', 'L', 0.006)
    # -- rubble it has brought up
    m.part('spoil')
    for i in range(9): m.rock(rnd.uniform(0.07, 0.15), (rnd.uniform(-0.55, 0.55), D + 0.06, rnd.uniform(-0.55, 0.55) if i % 2 else rnd.choice((-0.45, 0.5))), 'rock:pale', i, sub=1)
    return m

def beam_rig():
    m = Model('beam_rig'); D = 1.02; pv = V((0, 4.70, -0.75)); ck = V((0, 1.80, -1.82))
    m.part('posts'); posts(m, [(-1.5, 1.2), (1.5, 1.2), (-2.15, -2.6), (2.15, -2.6), (-2.15, -1.5), (2.15, -1.5), (0, -2.7), (0, -0.75)], 0.84)
    m.part('sills')
    for x in (-1.52, 1.52): m.bar((x, D - 0.13, -1.3), (x, D - 0.13, 1.7), 0.10, 0.20, 'rust', 'I', 0.013, roll=math.pi / 2)
    for z in (-2.80, -1.38): m.bar((-2.36, D - 0.13, z), (2.36, D - 0.13, z), 0.10, 0.20, 'rust', 'I', 0.013, roll=math.pi / 2)
    m.part('joists')
    for z in (-0.6, 0.62, 1.62): m.bar((-1.5, D - 0.12, z), (1.5, D - 0.12, z), 0.07, 0.15, 'rust', 'C', 0.010, roll=math.pi / 2)
    for x in (-2.32, -1.1, 1.1, 2.32): m.bar((x, D - 0.12, -2.8), (x, D - 0.12, -1.38), 0.07, 0.15, 'rust', 'C', 0.010, roll=math.pi / 2)
    m.part('deck_l'); m.planks(1.10, 3.05, (-1.09, D, 0.18), 5)
    m.part('deck_r'); m.planks(1.10, 3.05, (1.09, D, 0.18), 5)
    m.part('deck_m'); m.planks(1.04, 0.75, (0, D, -0.98), 5)
    m.part('floor'); m.planks(1.52, 4.8, (0, D, -2.12), 8, axis='x')
    # -- the post it all hangs on: two timbers and a pair of rakers either side, strapped
    m.part('samson')
    for x in (-0.24, 0.24): m.box((0.20, 3.75, 0.26), (x, D + 1.87, -0.75), 'timber', b=0.014)
    for y in (1.5, 2.6, 3.7): m.box((0.74, 0.07, 0.30), (0, D + y - 0.4, -0.75), 'rust', b=0.006); m.bolts([(x, D + y - 0.4, -0.598) for x in (-0.3, 0.3)], (0, 0, 1), 0.016)
    m.part('rakers')
    for x in (-1, 1):
        m.bar((x * 1.32, D + 0.05, -0.75), (x * 0.33, 4.0, -0.75), 0.15, 0.17, 'timber', 'box', b=0.01); m.bar((x * 0.30, D + 0.05, 0.66), (x * 0.30, 3.85, -0.62), 0.13, 0.13, 'timber', 'box', b=0.01)
        m.box((0.30, 0.03, 0.30), (x * 1.32, D + 0.04, -0.75), 'rust', b=0.004); m.bolts([(x * 1.32 + 0.1 * a, D + 0.055, -0.75 + 0.1 * b) for a in (-1, 1) for b in (-1, 1)], r=0.013)
        m.bar((x * 0.98, D + 1.0, -0.75), (x * 0.34, D + 1.0, -0.75), 0.05, 0.09, 'rust', 'C', 0.008, roll=math.pi / 2)
    m.part('saddle'); m.box((0.72, 0.10, 0.36), (0, pv.y - 0.17, pv.z), 'cast', b=0.012)
    for x in (-0.27, 0.27): m.bearing((x, pv.y, pv.z), 0.045, 'x', foot=0.12)
    # -- ladder and a stage for the oiler
    m.part('ladder'); m.ladder((-0.78, D, -1.05), (-0.62, 4.35, -1.05), 0.34, 'zinc', (0, 0, 1)); m.planks(0.42, 0.62, (-0.62, 3.95, -0.70), 3); m.bar((-0.84, 3.90, -0.42), (-0.3, 3.55, -0.62), 0.045, 0.045, 'rust', 'L', 0.006)
    # -- the beam
    m.move('beam', pv)
    m.prism([(-0.22, -1.32), (0.17, -1.32), (0.25, 0.0), (0.18, 1.10), (-0.20, 1.10), (-0.17, 0.0)] if False else [(-1.32, -0.15), (0, -0.20), (1.12, -0.15), (1.12, 0.15), (0, 0.24), (-1.32, 0.15)], 0.30, pv, 'timber', rot=(0, -math.pi / 2, 0), b=0.016, grain='x', long=0.5)
    for z in (-1.18, -0.42, 0.42, 0.98): h = 0.47 if abs(z) < 0.5 else 0.36; m.box((0.325, h, 0.075), pv + V((0, 0.012, z)), 'rust', b=0.005); m.bolts([pv + V((s * 0.165, dy, z)) for s in (-1, 1) for dy in (-0.09, 0.09)][:2], (-1, 0, 0), 0.015); m.bolts([pv + V((0.165, dy, z)) for dy in (-0.09, 0.09)], (1, 0, 0), 0.015)
    m.cyl(0.045, 0.80, pv, 'steel', 'x', 14); m.box((0.36, 0.16, 0.30), pv + V((0, -0.02, 0)), 'cast', b=0.012)
    m.cyl(0.03, 0.44, pv + V((0, 0, -1.10)), 'steel', 'x', 10); m.cyl(0.03, 0.44, pv + V((0, 0, 0.85)), 'steel', 'x', 10)
    m.tube([pv + V((-0.17, 0.2, -0.25)), pv + V((-0.19, 0.24, 0.2)), pv + V((-0.17, 0.16, 0.7))], 0.006, 'brass', 5); m.fixed()
    # -- pitman: a wooden rod with brass ends; modelled a metre long
    m.move('pitman', ck + V((0, 0, -0.42))); q = ck + V((0, 0, -0.42))
    m.box((0.11, 0.90, 0.13), q + V((0, 0.5, 0)), 'timber', b=0.008, inset=0); m.fixed()
    # -- band wheel, crank and shaft
    m.part('jackposts')
    for x in (0.36, 1.0): m.box((0.17, ck.y - D - 0.10, 0.22), (x, (ck.y + D - 0.10) / 2, ck.z), 'timber', b=0.012); m.bar((x, D + 0.06, ck.z + 0.52), (x, ck.y - 0.2, ck.z + 0.10), 0.10, 0.10, 'timber', 'box', b=0.008); m.bearing((x, ck.y, ck.z), 0.045, 'x', foot=0.10)
    m.move('wheel', ck)
    m.cyl(0.045, 1.12, ck + V((0.55, 0, 0)), 'steel', 'x', 14)
    m.prism([(-0.13, 0.14), (-0.13, -0.14), (0.0, -0.16), (0.50, -0.09), (0.50, 0.09), (0.0, 0.16)], 0.085, ck + V((0.14, 0, 0)), 'paint:red', rot=(0, math.pi / 2, 0), b=0.012, grain='x'); m.cyl(0.10, 0.12, ck + V((0.14, 0, 0)), 'cast', 'x', 18)
    m.cyl(0.04, 0.30, ck + V((0.0, 0, -0.42)), 'steel', 'x', 14); m.cyl(0.085, 0.13, ck + V((0, 0, -0.42)), 'brass', 'x', 18)
    W = ck + V((0.68, 0, 0)); R = 0.64
    m.lathe([(R - 0.10, -0.075), (R, -0.075), (R, 0.075), (R - 0.10, 0.075), (R - 0.10, -0.075)], W, 'timber', 'x', 36, smooth=40)
    for s_ in (-1, 1): m.lathe([(R - 0.13, 0), (R - 0.02, 0), (R - 0.02, 0.012), (R - 0.13, 0.012)], W + V((0.075 * s_ - (0.012 if s_ < 0 else 0), 0, 0)), 'rust', 'x', 36)
    for i in range(4): a = i * TAU / 8; m.box((0.09, 2 * R - 0.16, 0.11), W, 'timber', rot=(0, 0, 0), M=Matrix.Translation(W) @ Matrix.Rotation(a, 4, 'X') @ Matrix.Translation(-W), b=0.008, inset=0)
    m.cyl(0.13, 0.20, W, 'cast', 'x', 20); m.ring_bolts(W + V((0.10, 0, 0)), 0.095, 6, (1, 0, 0), 0.011); m.box((0.05, 0.34, 0.20), W + V((0, 0, 0)) + V((0, 0, 0.44)), 'cast', b=0.02); m.fixed()
    # -- engine, belt
    ey, ez = 1.30, -2.50; m.part('bed')
    for x in (1.10, 1.62): m.bar((x, D + 0.05, -2.95), (x, D + 0.05, -2.0), 0.08, 0.08, 'rust', 'C', 0.009, roll=math.pi / 2)
    top = engine(m, 1.36, ey, ez, 1.02, 'paint:blue', stack=2.05, px=-0.667)
    m.part('belt'); m.belt((0.68, ey + 0.02, ez), 0.122, W, R, 0.12)
    # -- the string: a clamp under the beam, a turnbuckle, a cable, the stem going down the hole
    b = pv + V((0, 0, 0.85)); m.move('bit', b)
    for x in (-0.19, 0.19): m.bar(b + V((x, 0.03, 0)), b + V((x, -0.42, 0)), 0.045, 0.016, 'rust', 'box')
    m.box((0.46, 0.07, 0.10), b + V((0, -0.44, 0)), 'rust', b=0.01); m.cyl(0.028, 0.62, b + V((0, -0.70, 0)), 'steel', n=12); m.cyl(0.06, 0.09, b + V((0, -0.98, 0)), 'brass', n=8)
    m.spoked(b + V((0, -0.62, 0)), 0.17, 0.03, 'paint:red', 4, 'y', 0.02, 0.04, 20); m.box((0.13, 0.17, 0.11), b + V((0, -1.10, 0)), 'cast', b=0.015)
    m.lathe([(0.016, -2.62), (0.016, -1.16)], b, 'rope:grey', n=8); m.lathe([(0, -2.72), (0.05, -2.72), (0.06, -2.62), (0.03, -2.52), (0, -2.52)], b, 'steel', n=14)
    m.cyl(0.055, 2.3, b + V((0, -3.85, 0)), 'steel', n=16, long=0.5); m.cyl(0.075, 0.16, b + V((0, -3.05, 0)), 'cast', n=16); m.box((0.13, 0.12, 0.13), b + V((0, -2.82, 0)), 'steel', b=0.01); m.fixed()
    # -- the mouth of the hole
    c = V((0, D, 0.10)); m.part('collar'); m.lathe([(0.115, -1.5), (0.18, -1.5), (0.18, 0.12), (0.24, 0.12), (0.24, 0.16), (0.115, 0.16)], c, 'rust', n=24); m.ring_bolts(c + V((0, 0.16, 0)), 0.21, 8, r=0.013)
    for x in (-1, 1): m.bar((x * 0.5, D - 0.07, -0.55), (x * 0.5, D - 0.07, 0.62), 0.08, 0.12, 'rust', 'C', 0.009, roll=math.pi / 2)
    # -- bull wheel with the spare line
    m.part('bullwheel'); bw = V((-1.45, 1.72, -1.95))
    for x in (-2.05, -0.85): m.bar((x, D, -1.55), (x, 1.68, -1.92), 0.12, 0.12, 'timber', 'box', b=0.01); m.bar((x, D, -2.35), (x, 1.68, -1.98), 0.12, 0.12, 'timber', 'box', b=0.01); m.bearing((x, bw.y, bw.z), 0.035, 'x', foot=0.06)
    m.cyl(0.13, 0.94, bw, 'timber', 'x', 18); m.cyl(0.033, 1.36, bw, 'steel', 'x', 10)
    for x in (-0.45, 0.45): m.lathe([(0.05, -0.02), (0.42, -0.02), (0.42, 0.02), (0.05, 0.02)], bw + V((x, 0, 0)), 'timber', 'x', 26); m.lathe([(0.42, -0.028), (0.432, -0.028), (0.432, 0.028), (0.42, 0.028)], bw + V((x, 0, 0)), 'rust', 'x', 26)
    for i in range(14): m.lathe([(0.135, -0.028), (0.185, 0), (0.135, 0.028)], bw + V((-0.38 + i * 0.058, 0, 0)), 'rope:grey', 'x', 16, smooth=89)
    # -- fuel, tools
    m.part('tank'); m.cyl(0.29, 0.86, (2.02, D + 0.46, -1.62), 'paint:ochre', 'y', 26, b=0.02)
    for y in (0.3, 0.62): m.lathe([(0.29, -0.015), (0.302, 0), (0.29, 0.015)], (2.02, D + y, -1.62), 'paint:ochre', n=26)
    m.tube([(1.95, D + 0.12, -1.93), (1.85, D + 0.08, -2.1), (1.62, D + 0.12, -2.15)], 0.012, 'rubber', 7)
    m.part('spares')
    for i, (x, l) in enumerate(((-1.42, 2.4), (-1.28, 2.0), (-1.52, 1.7))): m.bar((x, D + 0.05, 1.5 - i * 0.1), (x * 0.93, D + l, -0.62 + i * 0.08), 0.075, mat=('steel', 'rust', 'rust')[i], kind='rod', n=10)
    m.bar((-1.62, D + 1.55, -0.68), (-0.55, D + 1.55, -0.68), 0.07, 0.07, 'timber', 'box'); m.box((0.42, 0.26, 0.28), (1.30, D + 0.16, 1.36), 'paint:red', b=0.012, rot=(0, 0.3, 0)); m.box((0.44, 0.05, 0.30), (1.30, D + 0.31, 1.36), 'paint:red', b=0.01, rot=(0, 0.3, 0))
    # -- guys
    m.part('guys')
    for x, z in ((-2.3, -2.75), (2.3, -2.75)): m.bar((x * 0.12, 4.42, -0.80), (x, D + 0.05, z), 0.016, mat='rope:grey', kind='rod', n=5, long=9)
    m.part('lamp'); m.bar((0.33, 4.42, -0.66), (0.62, 4.42, -0.45), 0.03, 0.03, 'rust', 'L', 0.005); m.lathe([(0, 0), (0.09, 0), (0.05, 0.08), (0.02, 0.12), (0, 0.12)], (0.62, 4.33, -0.45), 'paint:black', n=14); m.lathe([(0.0, -0.075), (0.035, -0.055), (0.04, 0)], (0.62, 4.335, -0.45), 'lamp:amber', n=10)
    # -- chute
    m.part('chute'); a, b2 = V((0, 1.34, 0.50)), V((0, 0.86, 2.92)); d = b2 - a; L = d.length; tilt = math.atan2(-d.y, d.z); c = (a + b2) / 2
    m.box((0.74, 0.012, L), c, 'steel', rot=(tilt, 0, 0), b=0.003, long=0.5)
    for x in (-1, 1): m.box((0.012, 0.24, L), c + V((x * 0.375, 0.115, 0.02)), 'paint:primer', rot=(tilt, 0, x * -0.16), b=0.003, grain='z', long=0.5); m.bar(a + V((x * 0.395, 0.238, 0.04)), b2 + V((x * 0.395, 0.238, 0.04)), 0.032, 0.032, 'rust', 'L', 0.005)
    m.part('chutelegs')
    for x in (-0.34, 0.34): m.bar((x * 1.2, -0.9, 2.62), (x, 0.87, 2.62), 0.055, 0.055, 'rust', 'L', 0.007); m.bar((x * 1.2, 0.1, 2.62), (x, 1.0, 1.9), 0.035, 0.035, 'rust', 'L', 0.006)
    m.part('spoil')
    for i in range(9): m.rock(rnd.uniform(0.07, 0.17), (rnd.uniform(-0.6, 0.6), D + 0.06, rnd.choice((-0.42, 0.62)) + rnd.uniform(-0.1, 0.1)), 'rock:pale', i + 20, sub=1)
    return m

def test(): return None
MACHINES = ['rig', 'beam_rig']
