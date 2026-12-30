"""What makes current, what keeps it and what carries it."""
from mk import *
from m_make import rollers, plinth
PH = 0.78

def generator():
    """an open-frame petrol set, knocked about, chained to a pallet"""
    m = Model('generator'); m.part('pallet')
    for x in (-0.58, 0, 0.58): m.box((0.09, 0.10 + 0.6, 0.86), (x, 0.05 - 0.3, 0), 'timber', b=0.006)
    m.planks(1.30, 0.90, (0, 0.115, 0), 7, t=0.03, axis='z')
    m.part('frame'); r = 0.022; W, H, Z = 0.58, 0.92, 0.38
    for s in (-1, 1):
        x = s * W; loop = [(x, 0.17, -Z), (x, 0.17, Z), (x, 0.21, Z + 0.03), (x, H - 0.09, Z + 0.03), (x, H, Z - 0.05), (x, H, -Z + 0.05), (x, H - 0.09, -Z - 0.03), (x, 0.21, -Z - 0.03)]
        m.tube(loop, r, 'paint:black', 9, closed=True, sub=3)
    for y, z in ((0.17, -Z), (0.17, Z), (H, Z - 0.06), (H, -Z + 0.06)): m.bar((-W, y, z), (W, y, z), r * 2, mat='paint:black', kind='tube', n=9)
    for s in (-1, 1): m.cyl(0.05, 0.05, (s * 0.44, 0.155, 0.3), 'rubber', n=12); m.cyl(0.05, 0.05, (s * 0.44, 0.155, -0.3), 'rubber', n=12)
    m.part('tank'); m.box((0.78, 0.20, 0.60), (-0.10, 0.80, 0), 'paint:red', b=0.045, seg=3); m.box((0.82, 0.018, 0.64), (-0.10, 0.80, 0), 'paint:red', b=0.004); m.lathe([(0, 0), (0.055, 0), (0.055, 0.035), (0.04, 0.045), (0, 0.045)], (0.08, 0.895, 0.02), 'paint:black', n=16); m.gauge((-0.28, 0.895, 0.02), (0, 1, 0), 0.035)
    m.part('engine'); e = V((0.30, 0.42, 0)); m.box((0.34, 0.34, 0.36), e + V((0, -0.05, 0)), 'cast', b=0.03, seg=2)
    for i in range(7): m.box((0.30, 0.008, 0.26), e + V((0.0, 0.11 + 0.022 * i - 0.02, 0.07)), 'cast', b=0.002, inset=0)
    m.box((0.18, 0.05, 0.18), e + V((0, 0.27, 0.07)), 'paint:black', b=0.01) if False else None
    m.box((0.16, 0.20, 0.20), e + V((0.02, 0.10, -0.24)), 'paint:black', b=0.02); m.tube([e + V((0.02, 0.05, -0.16)), e + V((0.02, 0.02, -0.10)), e + V((0.0, 0.05, -0.02))], 0.025, 'rubber', 8)
    m.part('muffler'); M_ = e + V((0.08, 0.17, 0.30)); m.lathe([(0, -0.17), (0.075, -0.17), (0.085, -0.15), (0.085, 0.15), (0.075, 0.17), (0, 0.17)], M_, 'rust', 'x', 18, heat=0.10); m.tube([e + V((0, 0.10, 0.18)), e + V((0.02, 0.14, 0.25)), M_], 0.024, 'rust', 8, heat=0.2)
    m.tube([M_ + V((0.17, 0.03, 0)), M_ + V((0.22, 0.04, 0)), M_ + V((0.26, 0.09, -0.02))], 0.020, 'rust', 8)
    m.move('flap', M_ + V((0.258, 0.105, -0.02))); m.cyl(0.026, 0.004, M_ + V((0.26, 0.108, 0.005)), 'steel', n=10, b=0); m.fixed()
    # recoil housing and fan on the right-hand end
    m.part('shroud'); m.lathe([(0.09, 0.0), (0.16, 0.0), (0.19, 0.03), (0.19, 0.10), (0.17, 0.10), (0.17, 0.02)], e + V((0.16, -0.03, 0)), 'paint:black', 'x', 24)
    for i in range(5): a = i * TAU / 5; m.bar(e + V((0.265, -0.03 + 0.05 * math.cos(a), 0.05 * math.sin(a))), e + V((0.262, -0.03 + 0.18 * math.cos(a), 0.18 * math.sin(a))), 0.012, 0.010, 'paint:black', 'box')
    m.cyl(0.055, 0.02, e + V((0.268, -0.03, 0)), 'paint:red', 'x', 14)
    m.move('fan', e + V((0.20, -0.03, 0)))
    for i in range(9): m.box((0.02, 0.10, 0.045), (0, 0.105, 0), 'steel', M=Matrix.Translation(e + V((0.205, -0.03, 0))) @ Matrix.Rotation(i * TAU / 9, 4, 'X') @ Matrix.Rotation(0.6, 4, 'Y'), b=0.002, inset=0)
    m.cyl(0.06, 0.05, e + V((0.20, -0.03, 0)), 'cast', 'x', 14); m.fixed()
    m.part('alternator'); m.lathe([(0, -0.19), (0.12, -0.19), (0.155, -0.16), (0.155, 0.16), (0.17, 0.19), (0, 0.19)], (-0.10, 0.37, 0), 'zinc', 'x', 22)
    for i in range(8): a = i * TAU / 8; m.box((0.012, 0.05, 0.02), (-0.282, 0.37 + 0.09 * math.cos(a), 0.09 * math.sin(a)), 'paint:black', b=0, inset=0, rot=(-a, 0, 0))
    m.part('panel'); m.box((0.34, 0.30, 0.13), (-0.36, 0.50, 0.30), 'paint:grey', b=0.012); m.box((0.30, 0.26, 0.012), (-0.36, 0.50, 0.369), 'paint:black', b=0.004, inset=0)
    for i in range(2): c = V((-0.43 + 0.13 * i, 0.44, 0.374)); m.lathe([(0, 0), (0.036, 0), (0.036, 0.014), (0.026, 0.014), (0.026, 0.004), (0, 0.004)], c, 'paint:cream', axis=(0, 0, 1), n=14)
    m.gauge((-0.43, 0.56, 0.372), (0, 0, 1), 0.04); m.lathe([(0, 0), (0.018, 0), (0.014, 0.014), (0, 0.016)], (-0.30, 0.58, 0.374), 'lamp:green' if False else 'lamp:amber', axis=(0, 0, 1), n=10); m.box((0.05, 0.03, 0.02), (-0.28, 0.51, 0.378), 'paint:red', b=0.003)
    m.tube([(-0.43, 0.44, 0.38), (-0.44, 0.36, 0.44), (-0.50, 0.55, 0.42), (-0.55, 0.80, 0.36), (-0.44, 0.95, 0.30)], 0.013, 'rubber', 7)
    m.part('brackets'); m.bar((-0.36, 0.17, 0.33), (-0.36, 0.42, 0.33), 0.04, 0.04, 'rust', 'L', 0.005); m.box((0.30, 0.03, 0.34), (-0.12, 0.185, 0), 'rust', b=0.004); [m.box((0.04, 0.10, 0.22), (x, 0.235, 0), 'cast', b=0.006) for x in (-0.22, 0.0, 0.30)]
    m.part('chain'); m.chain((-0.60, 0.16, -0.30), (0.55, 0.17, -0.36), 0.055, 0.006, 0.02)
    return m

def boiler():
    """a farm boiler and the engine that used to drive a thresher"""
    m = Model('boiler'); m.part('plinth'); plinth(m, 1.9, 4.1, (0, 0.10), 0.18); m.part('plinth2'); plinth(m, 1.86, 3.6, (1.80, 0.50), 0.22)
    y0 = 1.42; R = 0.62
    m.part('barrel'); prof = [(0.05, -0.55), (R - 0.03, -0.55), (R, -0.52)] + [(R, -0.3 + 0.0)]
    m.lathe([(R - 0.04, -0.62), (R, -0.60), (R, 0.55), (R + 0.014, 0.56), (R + 0.014, 1.86), (R + 0.03, 1.86), (R + 0.03, 1.94), (0.30, 1.96), (0, 1.96)], (0, y0, 0), 'paint:black', 'z', 30, smooth=40, long=0.6)
    for z in (-0.25, 0.55, 1.2, 1.80): m.lathe([(R + 0.012, -0.03), (R + 0.024, -0.03), (R + 0.024, 0.03), (R + 0.012, 0.03)], (0, y0, z), 'brass' if z in (-0.25, 1.2) else 'rust', 'z', 30)
    for z in (0.555, ):
        for i in range(22): a = i * TAU / 22; d = (math.sin(a), math.cos(a), 0); m.rivets(V((0, y0, z + 0.045)) + V(d) * (R + 0.013), V((0, y0, z + 0.045)) + V(d) * (R + 0.013), 1, d, 0.012, 'paint:black')
    m.part('smokebox'); m.lathe([(0, 0), (0.40, 0), (0.42, 0.02), (0.42, 0.05), (0.36, 0.09), (0, 0.10)], (0, y0, 1.96), 'cast', 'z', 26); m.cyl(0.03, 0.14, (0, y0, 2.09), 'steel', 'z', 10); m.bar((-0.16, y0, 2.13), (0.16, y0, 2.13), 0.022, mat='steel', kind='rod', n=8); m.box((0.05, 0.16, 0.05), (0.44, y0, 2.0), 'cast', b=0.008); m.ring_bolts((0, y0, 1.965), 0.50, 10, (0, 0, 1), 0.014)
    m.part('saddle')
    for z in (1.5, ): m.prism([(-0.62, 0.18), (0.62, 0.18), (0.50, 0.92), (-0.50, 0.92)], 0.22, (0, 0, z), 'cast', b=0.012)
    # firebox at the back
    m.part('firebox'); m.box((1.34, 1.62, 1.16), (0, 1.02, -1.10), 'paint:black', b=0.03); m.lathe([(0, 0), (0.67, 0), (0.67, 1.16), (0, 1.16)], (0, 1.40, -1.68), 'paint:black', 'z', 24, a0=math.pi / 2, a1=math.pi * 1.5) if False else m.lathe([(0, -0.58), (0.67, -0.58), (0.67, 0.58), (0, 0.58)], (0, 1.50, -1.10), 'paint:black', 'z', 28)
    for s in (-1, 1): m.rivets((s * 0.672, 0.35, -1.6), (s * 0.672, 1.45, -1.6), 9, (s, 0, 0), 0.013, 'paint:black'); m.rivets((s * 0.672, 0.35, -0.60), (s * 0.672, 1.45, -0.60), 9, (s, 0, 0), 0.013, 'paint:black')
    m.part('firedoor'); m.prism([(-0.27, 0), (0.27, 0), (0.27, 0.30), (0.18, 0.40), (-0.18, 0.40), (-0.27, 0.30)], 0.05, (0, 0.96, -1.695), 'cast', b=0.01, heat=0.3); m.prism([(-0.19, 0), (0.19, 0), (0.19, 0.24), (0.12, 0.31), (-0.12, 0.31), (-0.19, 0.24)], 0.02, (0, 1.0, -1.722), 'melt', b=0)
    m.box((0.42, 0.42, 0.04), (0.40, 1.16, -1.86), 'cast', b=0.01, rot=(0, 1.05, 0)); m.cyl(0.02, 0.5, (0.29, 1.16, -1.70), 'steel', 'y', 8); m.box((0.50, 0.24, 0.03), (0, 0.42, -1.695), 'melt', b=0); [m.box((0.02, 0.26, 0.05), (-0.22 + 0.088 * i, 0.42, -1.70), 'cast', b=0.003, inset=0) for i in range(6)]
    # gauges, valves
    m.part('gauges'); m.gauge((-0.22, 1.82, -1.69), (0, 0, -1), 0.085); m.gauge((0.12, 1.88, -1.69), (0, 0, -1), 0.06)
    for x in (-0.44, ): m.cyl(0.014, 0.32, (x, 1.60, -1.76), 'lamp:sky', n=8) if False else m.cyl(0.014, 0.32, (x, 1.60, -1.76), 'steel', n=8); m.box((0.05, 0.05, 0.10), (x, 1.44, -1.73), 'brass', b=0.006); m.box((0.05, 0.05, 0.10), (x, 1.76, -1.73), 'brass', b=0.006)
    # chimney
    m.part('chimney'); cz = 1.55; m.lathe([(0.26, 2.0), (0.24, 2.10), (0.19, 2.16), (0.19, 3.7), (0.20, 3.7), (0.20, 3.76), (0.19, 3.76)], (0, 0, cz), 'paint:black', n=20, smooth=45, long=0.6, heat=0.03)
    m.part('chimney2'); m.lathe([(0.185, 3.76), (0.185, 5.55), (0.27, 5.72), (0.28, 5.86), (0.24, 5.90), (0.165, 5.88), (0.165, 5.2)], (0, 0, cz), 'rust', n=20, smooth=45, long=0.6)
    for a in (0.6, 2.7, 4.8): m.bar((0.2 * math.sin(a), 5.0, cz + 0.2 * math.cos(a)), (0.95 * math.sin(a) * (0.9 if math.sin(a) > 0 else 1), 0.2, cz + (0.55 if math.cos(a) > 0 else -0.8)), 0.010, mat='steel', kind='rod', n=5, long=9)
    m.lathe([(0.19, -0.03), (0.225, -0.03), (0.225, 0.03), (0.19, 0.03)], (0, 5.0, cz), 'rust', n=18)
    m.part('dome'); m.lathe([(0.24, 1.95), (0.20, 2.02), (0.20, 2.26), (0.16, 2.36), (0.07, 2.42), (0, 2.43)], (0, 0, 0.35), 'brass', n=22, smooth=60); m.part('safety'); m.cyl(0.05, 0.24, (0, 2.12, -0.55), 'brass', n=12); m.bar((-0.02, 2.26, -0.55), (0.02, 2.26, -0.15), 0.02, 0.03, 'steel', 'box'); m.cyl(0.05, 0.08, (0.02, 2.20, -0.16), 'cast', n=12)
    # steam pipe over to the engine
    m.part('steampipe'); m.tube([(0.10, 2.22, 0.35), (0.45, 2.30, 0.28), (0.95, 2.10, 0.05), (1.45, 1.85, -0.45), (1.62, 1.62, -0.62), (1.62, 1.40, -0.62)], 0.048, 'rope:dun', 11)
    for p in ((0.55, 2.29, 0.25), (1.2, 1.98, -0.2)): m.lathe([(0.05, -0.04), (0.075, -0.04), (0.075, 0.04), (0.05, 0.04)], p, 'brass', axis=(0.9, -0.3, -0.35), n=12)
    m.spoked((1.62, 1.93, -0.62), 0.10, 0.018, 'paint:red', 4, 'y', 0.014, 0.022, 18); m.cyl(0.014, 0.2, (1.62, 1.84, -0.62), 'steel', n=8)
    # the engine: bed, cylinder, guides; fly on the shaft
    ey = 1.12; ex = 1.62; m.part('bed'); m.box((0.52, 0.30, 2.95), (ex, 0.40, 0.42), 'paint:green', b=0.03, long=0.5); m.box((0.34, 0.34, 0.52), (ex, 0.72, 1.36), 'paint:green', b=0.02, taper=(0.8, 0.7)); m.box((0.40, 0.42, 0.70), (ex, 0.72, -0.62), 'paint:green', b=0.02)
    m.part('cylinder'); m.lathe([(0, -0.40), (0.24, -0.40), (0.24, -0.33), (0.20, -0.32), (0.20, 0.32), (0.24, 0.33), (0.24, 0.40), (0.08, 0.40), (0.07, 0.50), (0, 0.50)], (ex, ey, -0.62), 'paint:green', 'z', 24); m.ring_bolts((ex, ey, -1.02), 0.21, 8, (0, 0, -1), 0.014); m.box((0.20, 0.24, 0.42), (ex, ey + 0.27, -0.62), 'cast', b=0.015); m.bolts([(ex + x, ey + 0.39, -0.62 + z) for x in (-0.07, 0.07) for z in (-0.17, 0, 0.17)], r=0.011)
    m.lathe([(0.205, -0.10), (0.212, -0.10), (0.212, 0.10), (0.205, 0.10)], (ex, ey, -0.45), 'brass', 'z', 24); m.lathe([(0.205, -0.10), (0.212, -0.10), (0.212, 0.10), (0.205, 0.10)], (ex, ey, -0.75), 'brass', 'z', 24)
    m.part('guides')
    for y in (-0.10, 0.10): m.box((0.10, 0.03, 0.78), (ex, ey + y, 0.18), 'steel', b=0.004)
    for z in (-0.18, 0.55): m.box((0.13, 0.24, 0.05), (ex, ey, z), 'cast', b=0.008) if z > 0.6 else [m.box((0.03, 0.24, 0.05), (ex + s * 0.065, ey, z), 'cast', b=0.005) for s in (-1, 1)]; m.box((0.16, 0.44, 0.06), (ex, ey - 0.36, z), 'paint:green', b=0.008)
    F = V((2.18, ey, 1.35)); C0 = F.z - 1.05
    m.move('cross', (ex, ey, C0)); m.box((0.09, 0.16, 0.16), (ex, ey, C0), 'cast', b=0.012); m.cyl(0.03, 0.15, (ex, ey, C0), 'steel', 'x', 12); m.cyl(0.024, 0.62, (ex, ey, C0 - 0.38), 'steel', 'z', 10); m.fixed()
    m.move('rod', (ex, ey, C0)); q = V((ex, ey, C0)); m.box((0.05, 1.0, 0.085), q + V((0, 0.5, 0)), 'steel', b=0.01, inset=0.012); m.box((0.075, 0.10, 0.12), q + V((0, 0.02, 0)), 'brass', b=0.012); m.box((0.075, 0.12, 0.15), q + V((0, 0.98, 0)), 'brass', b=0.015); m.fixed()
    m.part('mainbearing')
    for x in (1.86, 2.50): m.bearing((x, ey, F.z), 0.05, 'x', foot=0.14); m.box((0.20, ey - 0.14 - 0.2, 0.36), (x, (ey - 0.14 + 0.2) / 2, F.z), 'paint:green', b=0.02)
    m.move('fly', F); m.spoked(F, 0.86, 0.13, 'paint:red', 6, 'x', 0.10, 0.12, 44); m.cyl(0.05, 0.95, F + V((-0.02, 0, 0)), 'steel', 'x', 14); m.prism([(-0.10, 0.31), (-0.12, -0.18), (0.12, -0.18), (0.10, 0.31)], 0.07, (ex + 0.12, ey, F.z), 'cast', rot=(math.pi / 2, 0, math.pi / 2) if False else (0, math.pi / 2, 0), M=Matrix.Translation((ex + 0.12, ey, F.z)) @ Matrix.Rotation(math.pi / 2, 4, 'X') @ Matrix.Translation((-(ex + 0.12), -ey, -F.z)), b=0.012); m.cyl(0.035, 0.16, (ex + 0.03, ey, F.z + 0.24), 'steel', 'x', 12); m.fixed()
    # governor: two balls
    g = V((ex, ey + 0.42, -0.24)); m.part('govstand'); m.cyl(0.03, 0.26, g + V((0, -0.10, 0)), 'brass', n=10); m.cyl(0.06, 0.03, g + V((0, -0.24, 0)), 'brass', n=14)
    m.move('gov', g); m.cyl(0.012, 0.34, g + V((0, 0.17, 0)), 'steel', n=8)
    for s in (-1, 1): m.bar(g + V((0, 0.32, 0)), g + V((s * 0.13, 0.12, 0)), 0.012, mat='steel', kind='rod', n=6); m.bar(g + V((s * 0.13, 0.12, 0)), g + V((0, 0.03, 0)), 0.010, mat='steel', kind='rod', n=6); m.lathe([(0, -0.045), (0.032, -0.032), (0.045, 0), (0.032, 0.032), (0, 0.045)], g + V((s * 0.13, 0.12, 0)), 'brass', n=12, smooth=80)
    m.fixed()
    # dynamo driven off the flywheel
    d = V((2.18, 0.66, -0.55)); m.part('dynamo'); m.motor(d + V((0.0, 0.0, 0)) + V((-0.0, 0, 0)), 0.24, 0.40, 'x', 'paint:blue') if False else m.lathe([(0, -0.27), (0.16, -0.27), (0.25, -0.20), (0.27, -0.12), (0.27, 0.12), (0.25, 0.20), (0.16, 0.27), (0, 0.27)], d + V((0.0, 0, -0.42)), 'paint:blue', 'x', 24)
    m.box((0.42, 0.10, 0.62), d + V((0, -0.31, -0.42)), 'rust', b=0.01); m.box((0.16, 0.14, 0.20), d + V((0.0, 0.29, -0.42)), 'paint:grey', b=0.01)
    m.lathe([(0, -0.07), (0.115, -0.07), (0.12, 0), (0.115, 0.07), (0, 0.07)], d + V((0.36, 0, -0.42)), 'cast', 'x', 20); m.cyl(0.03, 0.30, d + V((0.30, 0, -0.42)), 'steel', 'x', 10)
    m.part('belt'); bx = d.x + 0.36; m.belt((bx, d.y, d.z - 0.42), 0.12, (bx, F.y, F.z), 0.30, 0.10)
    m.move('fly', F); m.lathe([(0, -0.07), (0.29, -0.07), (0.30, 0), (0.29, 0.07), (0, 0.07)], (bx, F.y, F.z), 'cast', 'x', 30); m.fixed()
    m.part('board'); m.box((0.62, 0.80, 0.06), (2.28, 1.62, 1.95), 'timber', b=0.006) if False else m.box((0.07, 1.9, 0.07), (2.5, 0.75, 1.98), 'timber', b=0.006); m.box((0.07, 1.9, 0.07), (1.95, 0.75, 1.98), 'timber', b=0.006); m.box((0.70, 0.62, 0.05), (2.22, 1.48, 2.02), 'timber', b=0.006); m.gauge((2.06, 1.62, 2.046), (0, 0, 1), 0.075); m.gauge((2.36, 1.62, 2.046), (0, 0, 1), 0.075); m.lathe([(0, 0), (0.022, 0), (0.018, 0.018), (0, 0.02)], (2.21, 1.38, 2.046), 'lamp:amber', axis=(0, 0, 1), n=10); m.box((0.03, 0.18, 0.05), (2.36, 1.36, 2.07), 'cast', b=0.006)
    m.tube([(2.2, 1.78, 2.0), (2.2, 2.05, 1.85), (2.2, 2.2, 1.6)], 0.018, 'rubber', 7); m.tube([(d.x, d.y + 0.36, d.z - 0.42), (2.5, 1.3, -0.4), (2.68, 0.5, 0.6), (2.62, 0.6, 1.9), (2.4, 1.2, 2.0)], 0.018, 'rubber', 7)
    # coal by the fire door, a shovel, a barrow's worth of logs
    m.part('fuel'); m.sheet(lambda u, v: V((-2.35 + u * 1.45, max(0.0, 0.42 * math.sin(u * math.pi) * math.sin(v * math.pi) + 0.05 * math.sin(u * 27) * math.cos(v * 21)), -2.2 + v * 1.5)), 12, 12, 'rock:black', smooth=20)
    for i in range(9): m.cyl(rnd.uniform(0.06, 0.09), rnd.uniform(0.75, 0.95), (-1.35 + rnd.uniform(-0.03, 0.03), 0.09 + 0.15 * (i // 4), 0.10 + 0.17 * (i % 4) + 0.08 * (i // 4)), 'timber', 'x', 9)
    m.part('feed'); rollers(m, 0, 0, -2.98, -1.95, 5, rails='rust'); m.sheet(lambda u, v: V(((u - 0.5) * (0.70 - 0.3 * v), 0.80 + 0.16 * v, -1.98 + v * 0.26)), 2, 2, 'steel')
    return m

def windmill():
    m = Model('windmill'); H = 7.4
    m.part('foot'); plinth(m, 1.25, 1.25, (0, 0), 0.10)
    lv = [0.10, 2.0, 3.8, 5.4, 6.9]; w = lambda y: 0.50 - 0.40 * (y / 7.0)
    for k in range(4):
        m.part('tower%d' % k); a, b = lv[k], lv[k + 1]
        for x in (-1, 1):
            for z in (-1, 1): m.bar((x * w(a), a, z * w(a)), (x * w(b), b, z * w(b)), 0.045, 0.045, 'zinc', 'L', 0.006)
        for s in (-1, 1):
            m.bar((-w(a), a + 0.05, s * w(a)), (w(b), b, s * w(b)), 0.026, 0.026, 'zinc', 'L', 0.004); m.bar((w(a), a + 0.05, s * w(a)), (-w(b), b, s * w(b)), 0.026, 0.026, 'rust', 'L', 0.004)
            m.bar((s * w(a), a + 0.05, -w(a)), (s * w(b), b, w(b)), 0.026, 0.026, 'zinc', 'L', 0.004); m.bar((s * w(a), a + 0.05, w(a)), (s * w(b), b, -w(b)), 0.026, 0.026, 'zinc', 'L', 0.004)
            m.bar((-w(b), b, s * w(b)), (w(b), b, s * w(b)), 0.03, 0.03, 'zinc', 'L', 0.005); m.bar((s * w(b), b, -w(b)), (s * w(b), b, w(b)), 0.03, 0.03, 'zinc', 'L', 0.005)
    m.part('mast'); m.cyl(0.045, 0.8, (0, 7.0, 0), 'steel', n=12); m.box((0.26, 0.02, 0.26), (0, 6.91, 0), 'rust', b=0.004)
    m.part('box'); m.box((0.34, 0.44, 0.18), (0, 1.35, 0.50), 'paint:grey', b=0.012); m.gauge((-0.06, 1.44, 0.59), (0, 0, 1), 0.05); m.lathe([(0, 0), (0.018, 0), (0.014, 0.014), (0, 0.016)], (0.09, 1.44, 0.592), 'lamp:amber', axis=(0, 0, 1), n=8); m.bar((-0.47, 1.18, 0.41), (0.47, 1.18, 0.41), 0.03, 0.03, 'zinc', 'L', 0.005)
    m.tube([(0.10, 6.9, 0.05), (0.16, 5.0, 0.12), (0.25, 3.0, 0.20), (0.25, 2.6, 0.02), (0.15, 1.9, 0.42), (0.08, 1.55, 0.48)], 0.013, 'rubber', 6); m.bar((0.36, 2.58, -0.36), (0.36, 2.58, 0.36), 0.03, 0.03, 'zinc', 'L', 0.005); m.cyl(0.03, 0.08, (0.25, 2.58, 0), 'concrete:brown', n=10); m.bar((0.36, 2.55, 0), (0.22, 2.55, 0), 0.025, 0.025, 'zinc', 'L', 0.004)
    h = V((0, H, 0)); m.move('head', h)
    m.cyl(0.065, 0.16, h + V((0, -0.08, 0)), 'cast', n=14); m.box((0.10, 0.10, 0.80), h + V((0, 0.03, 0.0)), 'rust', b=0.01)
    m.lathe([(0, -0.17), (0.11, -0.17), (0.14, -0.13), (0.14, 0.10), (0.09, 0.15), (0, 0.15)], h + V((0, 0.17, 0.28)), 'cast', 'z', 20)
    for i in range(10): a = i * TAU / 10; m.box((0.014, 0.05, 0.20), (0, 0.13, 0), 'cast', M=Matrix.Translation(h + V((0, 0.17, 0.26))) @ Matrix.Rotation(a, 4, 'Z'), b=0.002, inset=0)
    m.bar(h + V((0, 0.05, -0.38)), h + V((0, 0.18, -1.95)), 0.035, mat='steel', kind='tube', n=8)
    m.prism([(-1.35, -0.02), (-1.45, 0.26), (-2.25, 0.52), (-2.15, 0.10), (-2.25, -0.22), (-1.45, -0.06)], 0.006, h + V((0, 0.08, 0)), 'paint:ochre', rot=(0, -math.pi / 2, 0), b=0, long=0.4)
    r = h + V((0, 0.17, 0.50)); m.move('rotor', r, 'head')
    m.lathe([(0, -0.05), (0.10, -0.05), (0.11, 0.02), (0.06, 0.12), (0, 0.15)], r, 'paint:red', 'z', 18); m.cyl(0.15, 0.012, r + V((0, 0, -0.03)), 'steel', 'z', 20)
    for i in range(3):
        M = Matrix.Translation(r) @ Matrix.Rotation(i * TAU / 3, 4, 'Z')
        def blade(u, v, M=M):
            y = 0.10 + v * 1.85; tw = 0.42 - 0.32 * v; c = (0.24 - 0.13 * v) * min(1.0, 0.45 + v * 6); x = (0.28 - u) * c; z = 0.022 * math.sin(u * math.pi) * (1 - v * 0.5)
            return M @ V((x * math.cos(tw) + z * math.sin(tw), y, -x * math.sin(tw) + z * math.cos(tw)))
        m.sheet(blade, 5, 12, 'timber', smooth=60); m.bolts([M @ V((0.0, 0.10 + 0.05 * j, 0.012)) for j in (0, 1)], (0, 0, 1), 0.011)
    m.fixed(); return m

def solar():
    m = Model('solar'); t = 0.52
    m.part('posts')
    for x in (-1.45, 0, 1.45):
        m.box((0.09, 0.62 + 1.2, 0.09), (x, (0.62 - 1.2) / 2, 1.02), 'timber', b=0.008); m.box((0.09, 1.72 + 1.2, 0.09), (x, (1.72 - 1.2) / 2, -0.92), 'timber', b=0.008); m.bar((x + 0.06, 0.25, 0.95), (x + 0.06, 1.05, -0.9), 0.035, 0.08, 'timber', 'box')
    m.part('rails'); M = Matrix.Translation((0, 1.17, 0.05)) @ Matrix.Rotation(t, 4, 'X')
    for z in (-0.72, 0.72): m.box((3.42, 0.07, 0.06), (0, -0.05, z), 'zinc', M=M, b=0.005, long=0.6)
    for x in (-1.45, 0, 1.45): m.box((0.07, 0.10, 2.3), (x, -0.13, 0), 'timber', M=M, b=0.007, long=0.6)
    k = 0
    for i in range(3):
        for j in range(2):
            m.part('panel%d' % k); k += 1; dx = rnd.uniform(-0.01, 0.01); dr = rnd.uniform(-0.008, 0.008); P = M @ Matrix.Translation(((i - 1) * 1.13 + dx, 0.012 + rnd.uniform(0, 0.012), (j - 0.5) * 1.12)) @ Matrix.Rotation(dr, 4, 'Y')
            for s in (-1, 1): m.box((1.08, 0.038, 0.03), (0, 0, s * 0.525), 'steel', M=P, b=0.003, inset=0); m.box((0.03, 0.038, 1.02), (s * 0.525, 0, 0), 'steel', M=P, b=0.003, inset=0)
            m.sheet(lambda u, v, P=P: P @ V(((u - 0.5) * 1.0, 0.010, (v - 0.5) * 1.0)), 2, 2, 'panel', smooth=60)
    # force the cells to line up with each panel: uv 0..1
    for it in m.bags['body']:
        if it['id'] // 16 == LAYERS['panel']: it['uv'] = it['uv'] - np.floor(it['uv'].reshape(-1, 2).min(0)) - (it['uv'].reshape(-1, 2).min(0) - np.floor(it['uv'].reshape(-1, 2).min(0)))
    m.part('box'); m.box((0.44, 0.56, 0.20), (1.45, 0.92, -1.08), 'paint:pale', b=0.015); m.gauge((1.36, 1.02, -1.18), (0, 0, -1), 0.055); m.lathe([(0, 0), (0.018, 0), (0.014, 0.014), (0, 0.016)], (1.56, 1.02, -1.18), 'lamp:amber', axis=(0, 0, -1), n=8); m.box((0.05, 0.12, 0.03), (1.54, 0.84, -1.195), 'paint:red', b=0.004)
    for x in (-0.9, 0.3): m.tube([(x, 1.35, -0.62), (x + 0.2, 1.18, -0.78), (x + 0.5, 1.28, -0.84), (min(x + 0.95, 1.4), 1.18, -1.0)], 0.011, 'rubber', 6)
    m.cyl(0.03, 0.09, (1.5, 1.24, -1.12), 'concrete:brown', n=10)
    return m

def battery():
    m = Model('battery'); m.part('frame')
    for x in (-0.74, 0.74):
        for z in (-0.40, 0.40): m.bar((x, -0.2, z), (x, 1.72, z), 0.05, 0.05, 'paint:grey', 'L', 0.006)
        m.bar((x, 0.10, -0.40), (x, 1.60, 0.40), 0.03, 0.03, 'rust', 'L', 0.005)
    for y in (0.16, 0.86, 1.66): m.box((1.50, 0.035, 0.84), (0, y, 0), 'timber', b=0.005, long=0.6)
    k = 0
    for y in (0.18, 0.88):
        m.part('row%d' % (y > 0.5))
        for i in range(4):
            for j in range(2):
                k += 1; c = ('paint:black', 'paint:black', 'paint:cream', 'paint:black', 'paint:red', 'paint:black', 'paint:blue')[k % 7]; p = V((-0.53 + i * 0.35 + rnd.uniform(-0.01, 0.01), y, -0.19 + j * 0.38)); rr = rnd.uniform(-0.04, 0.04); h = rnd.uniform(0.26, 0.31)
                m.box((0.30, h, 0.32), p + V((0, h / 2, 0)), c, b=0.012, rot=(0, rr, 0)); m.box((0.31, 0.035, 0.33), p + V((0, h - 0.03, 0)), 'paint:black', b=0.006, rot=(0, rr, 0), inset=0)
                for s in (-1, 1): m.cyl(0.016, 0.05, p + V((s * 0.10, h + 0.02, 0.09)), 'brass', n=9); m.box((0.05, 0.028, 0.06), p + V((s * 0.10, h + 0.03, 0.09)), 'cast', b=0, inset=0)
                if i < 3: m.tube([p + V((0.10, h + 0.045, 0.09)), p + V((0.175, h + 0.09, 0.10)), p + V((0.25, h + 0.045, 0.09))], 0.014, 'paint:red' if i % 2 else 'rubber', 6, sub=3)
    m.part('leads'); m.tube([(0.63, 0.5, -0.10), (0.70, 0.7, 0.0), (0.68, 1.0, 0.05), (0.62, 1.2, -0.10)], 0.016, 'paint:red', 7); m.tube([(-0.63, 1.2, -0.10), (-0.70, 1.45, 0.05), (-0.60, 1.62, 0.20), (-0.40, 1.70, 0.25)], 0.016, 'rubber', 7)
    m.part('inverter'); m.box((0.62, 0.30, 0.36), (-0.22, 1.83, 0.10), 'paint:olive', b=0.015); 
    for i in range(7): m.box((0.40, 0.012, 0.01), (-0.22, 1.74 + 0.028 * i, 0.283), 'paint:black', b=0, inset=0) if i < 3 else None
    m.gauge((-0.40, 1.89, 0.28), (0, 0, 1), 0.055)
    for i in range(4): m.lathe([(0, 0), (0.016, 0), (0.013, 0.012), (0, 0.014)], (-0.26 + 0.06 * i, 1.90, 0.28), 'lamp:amber', axis=(0, 0, 1), n=8)
    m.bar((0.0, 1.66, -0.34), (0.0, 1.80, -0.30), 0.03, 0.03, 'rust', 'L', 0.005); m.cyl(0.03, 0.09, (0.0, 1.78, -0.3), 'concrete:brown', n=10); m.tube([(-0.05, 1.90, -0.08), (-0.02, 1.95, -0.2), (0, 1.82, -0.3)], 0.013, 'rubber', 6)
    m.part('roof'); m.corrugated(1.72, 1.12, (0, 2.12, 0), rot=(math.pi / 2 + 0.10, 0, 0), mat='zinc')
    for x in (-0.74, 0.74): m.bar((x, 1.70, -0.40), (x, 2.17, -0.42), 0.04, 0.04, 'rust', 'L', 0.005); m.bar((x, 1.70, 0.40), (x, 2.05, 0.42), 0.04, 0.04, 'rust', 'L', 0.005)
    return m

def pole():
    m = Model('pole'); m.part('pole'); n = 12
    m.lathe([(0.155, -1.2), (0.15, 0.0), (0.142, 1.0), (0.135, 2.0), (0.128, 3.0), (0.12, 4.0), (0.112, 5.0), (0.105, 6.0), (0.05, 6.06), (0, 6.06)], (0, 0, 0), 'timber:pale' if False else 'timber', n=n, smooth=60)
    m.lathe([(0.30, -0.05), (0.24, 0.05), (0.15, 0.10)], (0, 0, 0), 'earth', n=14, smooth=70)
    m.part('arm'); m.box((1.62, 0.11, 0.09), (0, 5.62, 0.135), 'timber', b=0.008, long=0.5); m.bolt((0, 5.62, 0.18), (0, 0, 1), 0.02)
    for s in (-1, 1): m.bar((s * 0.50, 5.58, 0.10), (s * 0.05, 5.10, 0.10), 0.035, 0.008, 'rust', 'box')
    for x in (-0.62, 0.62): m.cyl(0.012, 0.16, (x, 5.70, 0.135), 'steel', n=8); m.lathe([(0.02, 5.68), (0.045, 5.69), (0.045, 5.715), (0.03, 5.725), (0.045, 5.735), (0.045, 5.76), (0.028, 5.77), (0.034, 5.80), (0.02, 5.82), (0, 5.82)], (x, 0, 0.135), 'concrete:brown', n=14, smooth=60)
    m.part('drop'); m.box((0.16, 0.24, 0.12), (0, 5.05, -0.17), 'paint:grey', b=0.01); m.cyl(0.035, 0.09, (0.0, 5.30, -0.16), 'concrete:brown', n=10); m.tube([(0.62, 5.80, 0.13), (0.45, 5.55, 0.02), (0.18, 5.40, -0.12), (0.02, 5.18, -0.17)], 0.010, 'rubber', 6); m.tube([(-0.62, 5.80, 0.13), (-0.45, 5.50, 0.02), (-0.18, 5.36, -0.12), (-0.02, 5.18, -0.17)], 0.010, 'rubber', 6)
    m.part('bands')
    for y in (1.6, 3.3): m.lathe([(0.145, -0.03), (0.15, 0.03)], (0, y, 0), 'rust', n=n)
    for i in range(9): y = 1.9 + i * 0.36; s = 1 if i % 2 else -1; m.bar((s * 0.10, y, 0), (s * 0.27, y + 0.01, 0), 0.018, mat='rust', kind='rod', n=6)
    m.part('sign'); m.prism([(-0.12, -0.10), (0.12, -0.10), (0, 0.11)], 0.004, (0, 1.95, 0.146), 'paint:ochre', b=0); m.prism([(-0.015, 0.07), (0.012, 0.01), (-0.002, 0.012), (0.012, -0.07), (-0.02, -0.005), (-0.004, -0.003)], 0.004, (0, 1.93, 0.150), 'paint:black', b=0)
    return m
MACHINES = ['generator', 'boiler', 'windmill', 'solar', 'battery', 'pole']
