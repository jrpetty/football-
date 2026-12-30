"""The atlas of everything that is left on floors and walls: 4 x 4 cells of 256 px, thickness in L and coverage in A.
Rows: pools a-d | spatter a-c, drops | drip, smear, boot, bare foot | hand, hand dragged down, scorch, ash.
The top of a cell is the way the thing was going (spatter, smear, prints).   python3 stains.py out.png
"""
import sys
import numpy as np
from PIL import Image

N = 256; S = 2; M = N * S
yy, xx = np.mgrid[0:M, 0:M]; U = (xx + .5) / M - .5; V = (yy + .5) / M - .5      # -.5 .. .5, V down


def ss(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t)


def noise(rng, cells, sx=1.0, sy=1.0):
    """smooth value noise, `cells` lumps across"""
    gx = max(2, int(cells * sx)); gy = max(2, int(cells * sy))
    g = rng.random((gy + 3, gx + 3)); x = (U + .5) * gx; y = (V + .5) * gy
    i = x.astype(int); j = y.astype(int); fx = x - i; fy = y - j; fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy)
    return (g[j, i] * (1 - fx) + g[j, i + 1] * fx) * (1 - fy) + (g[j + 1, i] * (1 - fx) + g[j + 1, i + 1] * fx) * fy


def fbm(rng, cells, n=4):
    a = 0; w = .5; t = 0
    for k in range(n): a = a + noise(rng, cells * 2 ** k) * w; t += w; w *= .5
    return a / t


def drop(cx, cy, r, ang=0.0, long=1.0, wob=None):
    """signed: 1 in the middle, 0 at the rim"""
    c, s = np.cos(ang), np.sin(ang); x = (U - cx) * c + (V - cy) * s; y = (-(U - cx) * s + (V - cy) * c) / long
    d = np.sqrt(x * x + y * y) / r
    if wob is not None: d = d + (wob - .5) * .5
    return 1 - d


def lay(layers, soft=.05):
    """liquid: rounded rim, flat middle, a darker line where it dried first"""
    f = np.max(layers, axis=0); a = ss(0, soft * 1.4, f)
    t = ss(0, .35, f) * .75 + .25 * np.exp(-((f - .07) / .05) ** 2)
    return t, a


def pool(seed):
    rng = np.random.default_rng(seed); n = fbm(rng, 5); n2 = fbm(rng, 14, 3)
    f = np.zeros((M, M))
    for i in range(8):
        a = rng.random() * 6.283; d = rng.random() * .17; r = .07 + rng.random() * (.12 if i < 4 else .06)
        f += r * r / ((U - np.cos(a) * d) ** 2 + (V - np.sin(a) * d) ** 2 + .0008)
    f = (f - 1.45) * .42 + (n - .5) * 1.3 + (n2 - .5) * .3
    f *= 1; edge = ss(.5, .43, np.sqrt(U * U + V * V)); f = np.minimum(f, 1) - (1 - edge) * 3
    L = [f]
    for i in range(16):
        a = rng.random() * 6.283; d = .3 + rng.random() * .15; L.append(drop(np.cos(a) * d, np.sin(a) * d, .005 + rng.random() ** 3 * .022, 0, 1, n2))
    return lay(L, .09)


def spatter(seed, cone):
    rng = np.random.default_rng(seed); wob = fbm(rng, 24, 2); L = []
    for i in range(230):
        t = rng.random() ** .75; a = rng.normal() * cone * (.7 + .5 * t); d = .03 + t * .86
        x = np.sin(a) * d; y = .44 - np.cos(a) * d
        if abs(x) > .47 or y < -.47: continue
        r = (.004 + rng.random() ** 5 * .03) * (1.25 - t * .75); L.append(drop(x, y, r, a, 1 + rng.random() * (1.0 + 2.6 * t), wob))
        if rng.random() < .12:      # a tail running ahead of it
            L.append(drop(x + np.sin(a) * r * 3, y - np.cos(a) * r * 3, r * .32, a, 5.0))
    L.append(drop(0, .36, .055, 0, 1.3, wob * 1.6 - .3))
    return lay(L, .16)


def drops(seed, n, big):
    rng = np.random.default_rng(seed); wob = fbm(rng, 20, 2); L = []
    for i in range(n):
        x, y = rng.uniform(-.36, .36, 2); r = big * (.35 + rng.random() * .65); L.append(drop(x, y, r, 0, 1, wob))
        for k in range(rng.integers(3, 9)):      # the crown thrown out where it landed
            a = rng.random() * 6.283; L.append(drop(x + np.cos(a) * r * 1.45, y + np.sin(a) * r * 1.45, r * .13, -a + 1.571, 1.8))
    return lay(L, .14)


def smear(seed):
    rng = np.random.default_rng(seed)
    st = noise(rng, 30, 1, .12) * .5 + noise(rng, 70, 1, .08) * .3 + noise(rng, 9, 1, .3) * .35
    w = .3 + .06 * (noise(rng, 6, .2, 1) - .5); ed = ss(w, w * .5, np.abs(U + .03 * np.sin(V * 9)))
    f = (st - .5) * 1.6 + ed * .9 - .42; f *= ss(.5, .4, np.abs(V)); f = np.where(ed < .02, -1, f)
    a = ss(0, .3, f); return a * (.35 + .5 * st), a * .92


def rounded(cx, cy, hx, hy, r):
    qx = np.abs(U - cx) - hx + r; qy = np.abs(V - cy) - hy + r
    return -(np.hypot(np.maximum(qx, 0), np.maximum(qy, 0)) + np.minimum(np.maximum(qx, qy), 0) - r)


def sole():
    """a right foot, toe up, .46 long each way; > 0 inside"""
    v = V + .0; mid = np.where(v < .02, .02 * ss(.05, -.3, v), 0.0) - .012 * ss(-.1, -.44, v)
    half = np.interp(v[:, 0], [-.46, -.43, -.36, -.24, -.12, 0, .12, .22, .33, .41, .455, .47], [0, .055, .105, .132, .122, .092, .078, .086, .098, .088, .045, 0])[:, None]
    return half - np.abs(U - mid)


def boot(seed):
    rng = np.random.default_rng(seed); f = sole(); n = fbm(rng, 12, 3)
    lug = np.maximum(np.sin((V * 1 + np.abs(U) * .55) * 98) * .5 + .5, 0); heel = np.sin(V * 120) * .5 + .5
    tread = np.where(V < .1, lug, heel); rim = ss(.03, .012, f)
    a = ss(0, .008, f) * np.maximum(ss(.35, .62, tread), rim * .8)
    a *= ss(.07, .1, np.abs(V - .125) + .04 * (V > .2))      # the arch does not touch
    a *= ss(.25, .55, n + .12); return a * (.5 + .4 * n), a


def bare(seed):
    rng = np.random.default_rng(seed); n = fbm(rng, 14, 3); L = []
    ball = drop(.0, -.17, .12, .12, .8); heel = drop(.0, .3, .082, 0, 1.25); outer = drop(.045, .08, .048, -.05, 3.8)
    L = [ball, heel, outer]
    for x, y, r in [(-.085, -.345, .046), (-.022, -.375, .031), (.03, -.365, .028), (.074, -.338, .026), (.112, -.298, .024)]: L.append(drop(x, y, r, .1, 1.25))
    f = np.max(L, axis=0) + (n - .5) * .5; a = ss(0, .25, f) * ss(.2, .5, n + .1); return a * (.45 + .4 * n), a


def hand(seed, drag):
    rng = np.random.default_rng(seed); n = fbm(rng, 16, 3); L = [drop(.0, .15, .15, 0, 1.0), drop(.02, .06, .13, 0, .7)]
    for x0, a, l in [(-.115, -.2, .2), (-.04, -.06, .235), (.04, .05, .22), (.11, .2, .175)]:
        for k in np.linspace(.1, 1, 7): L.append(drop(x0 + np.sin(a) * l * k * 1.5, .02 - np.cos(a) * l * k * 1.5, .032 - .004 * k, 0, 1.2) - (.25 if .3 < k < .42 or .62 < k < .7 else 0))
    for k in np.linspace(0, 1, 5): L.append(drop(-.15 - .13 * k, .13 - .13 * k, .036, .6, 1.2))
    f = np.max(L, axis=0) + (n - .5) * .7
    if not drag: a = ss(0, .3, f) * ss(.15, .5, n + .12); return a * (.45 + .4 * n), a
    a = ss(0, .3, f); out = np.zeros_like(a); w = 1.0; st = noise(rng, 60, 1, .1)      # wiped downward, thinning
    for k in range(34):
        sh = int(k * M * .0085); out = np.maximum(out, np.vstack([np.zeros((sh, M)), a[:M - sh] if sh else a]) * w * (.55 + .6 * st)); w *= .945
    out *= ss(.5, .44, V); out = np.clip(out, 0, 1); return out * .55, out


def scorch(seed):
    rng = np.random.default_rng(seed); n = fbm(rng, 5, 5); r = np.hypot(U, V) / .5; f = 1.02 - r + (n - .5) * 1.1
    a = ss(0, .55, f) * ss(1, .85, r); return ss(.1, .9, f), a


def ash(seed):
    """drifts of powder that thin out raggedly; in the thickness only where it lies deep, with a few broken slivers on top"""
    rng = np.random.default_rng(seed); n = fbm(rng, 5, 5); fine = fbm(rng, 34, 3); r = np.hypot(U, V) / .5
    f = .80 - r + (n - .5) * 1.7 + (fine - .5) * .5; a = ss(0, .55, f) * ss(1, .8, r); deep = ss(.45, .72, n * .7 + fine * .3)
    bits = np.zeros((M, M))
    for i in range(26):
        x, y = rng.normal(0, .13, 2); t = rng.random() * np.pi; du = U - x; dv = V - y; p = du * np.cos(t) + dv * np.sin(t); q = -du * np.sin(t) + dv * np.cos(t)
        l = .006 + rng.random() ** 2 * .020; w = .0022 + rng.random() * .0028; w = w * (1 + .5 * np.sin(p * 210 + i)) * (1 - .45 * p / l)      # one end broken off thinner
        bits = np.maximum(bits, ss(.0016, -.0008, np.maximum(np.abs(p) - l, np.abs(q) - w)))
    return np.clip(np.maximum(deep * .8, bits), 0, 1), np.clip(a * (.55 + .45 * deep), 0, 1)


cells = [pool(3), pool(11), pool(29), pool(47), spatter(5, .2), spatter(8, .36), spatter(21, .13), drops(4, 7, .035), drops(9, 3, .05), smear(2), boot(1), bare(6), hand(7, False), hand(13, True), scorch(3), ash(4)]
out = np.zeros((N * 4, N * 4, 2), np.uint8)
for i, (t, a) in enumerate(cells):
    # nothing may touch the rim of its cell: neighbours would bleed into the small mip levels
    rim = np.minimum(ss(.5, .485, np.abs(U)), ss(.5, .485, np.abs(V))) if i != 9 else ss(.5, .485, np.abs(U))
    for k, v in enumerate([t, a * rim]):
        v = np.clip(v, 0, 1).reshape(N, S, N, S).mean((1, 3)); out[i // 4 * N:i // 4 * N + N, i % 4 * N:i % 4 * N + N, k] = np.round(v * 255)
Image.fromarray(out, 'LA').save(sys.argv[1])
