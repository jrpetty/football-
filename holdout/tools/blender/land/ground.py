# The ground sets: packed earth, trodden mud, turf, gravel and forest floor.
# Each is a real scene (a sculpted heightfield with stones, straw, leaves,
# twigs and grass modelled on it) baked from above to two seamless pictures:
#   <name>.webp    colour, with the light its hollows lose
#   <name>N.webp   normal x and y (OpenGL) in red and green, height in blue
#   python ground.py [dirt mud turf gravel forest] [--size 1024]
import sys

import numpy as np

from kit import *

args = [a for a in sys.argv[1:] if not a.startswith('--')]
SIZE = int(sys.argv[sys.argv.index('--size') + 1]) if '--size' in sys.argv else 1024
args = [a for a in args if not a.isdigit()]
TAU = 2 * np.pi


def place(rng, m, T, density=None):
    """m points on the tile, thicker where density (a seamless map) is high."""
    out = []
    n = 0
    while n < m:
        u = rng.random((m * 2, 2))
        if density is not None:
            u = u[rng.random(len(u)) < sample(density, u[:, 0], u[:, 1])]
        out.append(u)
        n += len(u)
    return np.concatenate(out)[:m]


def on(H, uv, T, lift):
    return np.stack([(uv[:, 0] - 0.5) * T, (uv[:, 1] - 0.5) * T, sample(H, uv[:, 0], uv[:, 1]) + lift], -1)


def lie(H, uv, T, rng, tilt=0.15):
    """Rotations that lay things on the slope of the ground, any way round."""
    n = H.shape[0]
    e = 2.0 / n
    dx = (sample(H, uv[:, 0] + e, uv[:, 1]) - sample(H, uv[:, 0] - e, uv[:, 1])) / (2 * e * T)
    dy = (sample(H, uv[:, 0], uv[:, 1] + e) - sample(H, uv[:, 0], uv[:, 1] - e)) / (2 * e * T)
    m = len(uv)
    return rotx(np.arctan(dy) + rng.normal(0, tilt, m)) @ roty(-np.arctan(dx) + rng.normal(0, tilt, m)) @ rotz(rng.uniform(0, TAU, m))


def pal(rng, m, cols, var=0.1):
    C = np.array([lin(c) for c in cols])
    c = C[rng.integers(0, len(C), m)]
    return c * (1 + rng.normal(0, var, (m, 1))) * (1 + rng.normal(0, var * 0.25, (m, 3)))


def powersize(rng, m, a, b, k=2.2):
    """Sizes from a to b, many small and few large."""
    u = rng.random(m)
    return (a ** (1 - k) + u * (b ** (1 - k) - a ** (1 - k))) ** (1 / (1 - k))


# ------------------------------------------------------------------ marks
def boot(x, y, L=0.295, side=1):
    """Depth (0..1) and rim of a boot print, toe at +y, in metres."""
    t = y / L + 0.5
    mid = 0.012 * side * np.sin((t - 0.2) * 3.0)
    w = np.where(t < 0.30, 0.036, np.where(t < 0.5, 0.036 - 0.008 * np.sin((t - 0.30) / 0.2 * np.pi / 2), 0.028 + 0.022 * smooth(0.5, 0.74, t)))
    w = w * np.sqrt(np.clip(1 - (np.abs(t - 0.5) / 0.5) ** 7, 0, 1))
    d = np.abs(x - mid) - w
    d = np.maximum(d, (np.abs(t - 0.5) - 0.5) * L)
    inside = smooth(0.004, -0.004, d)
    arch = smooth(0.30, 0.34, t) * smooth(0.48, 0.44, t)
    u = (x - mid)
    chev = np.sin((y + np.abs(u) * 0.55) * TAU / 0.026)
    lug = smooth(-0.1, 0.45, chev) * smooth(0.0, 0.007, -d)
    depth = inside * (1 - 0.7 * arch) * (0.62 + 0.38 * lug)
    rim = np.exp(-(d / 0.011) ** 2) * (d > -0.004)
    return depth, rim


def stamp(H, W, T, cx, cy, a, fn, reach, depth, rim, fade=1.0):
    """Press fn(x, y) -> (depth, rim) into the seamless height H; W gathers
    how trodden each point is."""
    n = H.shape[0]
    r = int(reach / T * n) + 2
    ci, cj = int(cx / T * n), int(cy / T * n)
    i = np.arange(-r, r + 1)
    X, Y = np.meshgrid(i / n * T, i / n * T)
    c, s = np.cos(a), np.sin(a)
    d, m = fn(c * X + s * Y, -s * X + c * Y)
    J = ((cj + i) % n)[:, None]
    I = ((ci + i) % n)[None]
    old = H[J, I]
    flat = old * (1 - d * 0.75 * fade)  # the tread irons out what was there
    H[J, I] = flat - d * depth * fade + m * rim * fade
    W[J, I] = np.maximum(W[J, I], d * fade)


def walk(H, W, T, rng, steps, depth, start=None, head=None, fade=(0.5, 1)):
    x, y = start if start is not None else rng.random(2) * T
    a = head if head is not None else rng.uniform(0, TAU)
    for k in range(steps):
        side = 1 if k % 2 else -1
        a += rng.normal(0, 0.09)
        x += np.cos(a) * 0.62 + rng.normal(0, 0.02)
        y += np.sin(a) * 0.62 + rng.normal(0, 0.02)
        px, py = x - np.sin(a) * 0.09 * side, y + np.cos(a) * 0.09 * side
        stamp(H, W, T, px % T, py % T, a - np.pi / 2 + side * -0.1, lambda X, Y: boot(X, Y, side=side), 0.18, depth * rng.uniform(0.7, 1.2), depth * 0.35, rng.uniform(*fade))


def finish(name, T, spp=32, ao=0.05, hpow=1.0, ao_k=0.85, q=(82, 62), size=None, hspan=None, gain=1.0, even=0.0):
    col, nh, aom = shoot(T, SIZE, spp=spp, ao=ao)
    z = nh[..., 2]
    lo, hi = np.percentile(z, [0.5, 99.5]) if hspan is None else hspan
    h = np.clip((z - lo) / (hi - lo), 0, 1) ** hpow
    occ = 1 - ao_k * (1 - aom[..., 0])
    c = col[..., :3] * occ[..., None] * gain
    if even:  # take out the broad light and dark, which the eye picks up as a repeat from above
        lum = c.mean(-1)
        c = c * ((lum.mean() / blur(lum, lum.shape[0] * 0.22 / T)) ** even)[..., None]
    show(name + '_lit', relight(c, nh, None))
    n = np.stack([nh[..., 0] * 0.5 + 0.5, nh[..., 1] * 0.5 + 0.5, h], -1)
    save('land_' + name, srgb(c), q=q[0], size=size)
    save('land_' + name + 'N', n, q=q[1], size=size)
    m = srgb(c).reshape(-1, 3).mean(0) * 255
    print(name, 'mean', m.round(), 'height %.3f..%.3f' % (lo, hi), flush=True)


def stones(rng, count=14, **k):
    return [stone(rng, sub=3 if i < 5 else 2, cuts=int(rng.integers(4, 10)), flat=rng.uniform(0.5, 0.85), round_=rng.uniform(0.2, 1), **k) for i in range(count)]


def straw(rng, k=8):
    out = []
    for _ in range(k):
        n = 5
        t = np.linspace(-0.5, 0.5, n)
        b = rng.normal(0, 0.08)
        P = np.stack([b * (t * 2) ** 2, t, 0.03 + rng.normal(0, 0.02, n)], -1)
        V, F = tube(P, np.full(n, 0.014), 4)
        V[:, 2] *= 0.7
        out.append((V, F, None))
    return out


def twigs(rng, k=8):
    out = []
    for _ in range(k):
        n = 7
        t = np.linspace(0, 1, n)
        P = np.stack([np.cumsum(rng.normal(0, 0.035, n)), t - 0.5, 0.03 + rng.normal(0, 0.012, n)], -1)
        S = Soup()
        V, F = tube(P, np.linspace(0.026, 0.009, n), 5)
        S.add(V, F, np.ones(3))
        for _j in range(rng.integers(1, 4)):
            i = rng.integers(1, n - 2)
            a = rng.choice([-1, 1]) * rng.uniform(0.5, 1.0)
            L = rng.uniform(0.15, 0.4)
            q = np.linspace(0, 1, 4)
            Q = P[i] + np.stack([np.sin(a) * q * L, np.cos(a) * q * L, q * 0.02], -1)
            V, F = tube(Q, np.linspace(0.013, 0.005, 4), 4)
            S.add(V, F, np.ones(3))
        out.append((np.concatenate(S.v), np.concatenate(S.f), None))
    return out


def leaves(rng, kinds, k=6, curl=(0.1, 0.7)):
    return [leaf(rng.choice(kinds), fold=rng.uniform(-0.1, 0.5), curl=rng.uniform(*curl) * rng.choice([1, 1, -1]), rng=rng, ragged=rng.uniform(0, 0.25)) for _ in range(k)]


def soil(rng, n, cols, H, T):
    """Earth colour: broad drift, damp hollows, fine speckle."""
    a, b, c, d = [lin(x) for x in cols]
    n1 = noise(n, rng, 2, 14, 1.4)
    n2 = noise(n, rng, 10, 90, 1.0)
    n3 = noise(n, rng, 90, n / 2, 0.5)
    C = mix(a, b, smooth(-1.3, 1.3, n1 + 0.5 * n2))
    C = mix(C, c, smooth(0.0, 2.6, noise(n, rng, 2, 12, 1.5)) * 0.45)
    hollow = blur(H, n * 0.006 / T * 5) - H
    C = mix(C, d, np.clip(smooth(0, 0.006, hollow) * 0.6 + smooth(0.8, 2.2, noise(n, rng, 2, 20, 1.5)) * 0.35, 0, 1))
    return C * (1 + 0.10 * n3 + 0.06 * n2)[..., None]


# ------------------------------------------------------------------ sets
def dirt():
    """The yard: hard earth with a dusty crust, clods, embedded stones, blown
    straw and the odd leaf."""
    T, n = 5.0, 1400
    rng = np.random.default_rng(11)
    reset()
    H = 0.010 * noise(n, rng, 2, 10, 1.8) + 0.0028 * noise(n, rng, 10, 70, 1.2) + 0.0009 * noise(n, rng, 70, 600, 0.6)
    patch = smooth(-0.2, 1.1, noise(n, rng, 2, 9, 1.4))  # where it has crumbled
    d, i, P = cells(n, 16000, rng)
    amp = rng.random(16000) ** 3
    H += 0.008 * patch * amp[i[..., 0]] * np.clip(1 - (d[..., 0] * T / 0.016) ** 2, 0, 1)
    crust = smooth(0.1, 1.0, noise(n, rng, 2, 8, 1.4)) * (1 - patch)
    d, i, P = cells(n, 2600, rng)
    wob = 0.0035 * noise(n, rng, 20, 300, 0.8)
    gap = (d[..., 1] - d[..., 0]) * T + wob
    crack = crust * smooth(0.0065, 0.0005, gap) * smooth(-0.9, 0.7, noise(n, rng, 10, 60, 1))
    H -= 0.005 * crack
    W = np.zeros((n, n))
    walk(H, W, T, rng, 8, 0.006, start=(0.6, 1.0), head=0.5, fade=(0.3, 0.7))
    walk(H, W, T, rng, 7, 0.005, start=(4.0, 4.2), head=3.6, fade=(0.25, 0.6))
    C = soil(rng, n, ('#80674a', '#6a5238', '#96805f', '#4e3c29'), H, T)
    C = mix(C, lin('#46362a'), crack * 0.5)
    C = mix(C, lin('#8e7755'), W * 0.25)
    ground(H, T, C)
    S = Soup()
    dens = np.clip(0.12 + smooth(0.0, 1.6, noise(n, rng, 2, 10, 1.2)) ** 1.5, 0, 1)
    m = 7000
    uv = place(rng, m, T, dens)
    s = powersize(rng, m, 0.0035, 0.036, 2.5)
    cols = ['#7e7264', '#8a7c68', '#6c5f50', '#94866f', '#76624a', '#665c50', '#847058']
    S.scatter(stones(rng), on(H, uv, T, s * rng.uniform(-0.25, 0.25, m)), lie(H, uv, T, rng), s, pal(rng, m, cols, 0.14), T)
    m = 26000  # grit
    uv = place(rng, m, T, np.clip(dens + patch * 0.4, 0, 1))
    s = rng.uniform(0.0016, 0.0038, m)
    S.scatter([stone(rng, sub=1, cuts=4) for _ in range(6)], on(H, uv, T, s * 0.2), lie(H, uv, T, rng), s, pal(rng, m, cols + ['#5a4835', '#a08a68'], 0.2), T)
    m = 520
    uv = place(rng, m, T, np.clip(smooth(-0.2, 1.8, noise(n, rng, 3, 9, 1.2)), 0.03, 1))
    L = rng.uniform(0.03, 0.13, m)
    S.scatter(straw(rng), on(H, uv, T, 0.001), lie(H, uv, T, rng, 0.05), np.stack([np.full(m, 0.09), L, np.full(m, 0.09)], -1), pal(rng, m, ['#b89e68', '#a08650', '#c4ae7c', '#8a7244'], 0.12), T)
    m = 46
    uv = place(rng, m, T)
    S.scatter(leaves(rng, ['oval', 'lobed', 'round']), on(H, uv, T, 0.006), lie(H, uv, T, rng, 0.2), rng.uniform(0.045, 0.085, m), pal(rng, m, ['#8a5a2c', '#6e4a28', '#a07038', '#5a4028'], 0.12), T)
    m = 40
    uv = place(rng, m, T)
    s = rng.uniform(0.08, 0.24, m)
    S.scatter(twigs(rng), on(H, uv, T, 0.0), lie(H, uv, T, rng, 0.03), s, pal(rng, m, ['#6a5540', '#54412e', '#7e6a50'], 0.1), T)
    S.obj('bits')
    finish('dirt', T, ao=0.05, even=0.8)


def mud():
    """Where people walk: darker, pressed smooth, boot prints over boot
    prints, stones trodden in flush, damp in the low places."""
    T, n = 4.0, 1400
    rng = np.random.default_rng(23)
    reset()
    H = 0.012 * noise(n, rng, 2, 8, 1.8) + 0.0022 * noise(n, rng, 8, 60, 1.3) + 0.0005 * noise(n, rng, 60, 600, 0.6)
    W = np.zeros((n, n))
    for _ in range(17):
        walk(H, W, T, rng, int(rng.integers(6, 9)), 0.011, fade=(0.35, 1))
    H += 0.0007 * noise(n, rng, 60, 500, 0.7)
    C = soil(rng, n, ('#5e4a35', '#4e3c2a', '#6c573f', '#34281c'), H, T)
    C = mix(C, lin('#3c2e20'), W * 0.45)
    low = smooth(0.4, 1.8, -noise(n, rng, 2, 8, 1.8))
    C = mix(C, lin('#2f251a'), low * 0.4)
    ground(H, T, C)
    S = Soup()
    m = 2600
    uv = place(rng, m, T)
    s = powersize(rng, m, 0.003, 0.03, 2.4)
    S.scatter(stones(rng), on(H, uv, T, -s * rng.uniform(0.1, 0.5, m)), lie(H, uv, T, rng), s, pal(rng, m, ['#7a7064', '#665b4e', '#8a7e6e', '#5c4c3a'], 0.14), T)
    m = 260
    uv = place(rng, m, T)
    S.scatter(straw(rng), on(H, uv, T, -0.0005), lie(H, uv, T, rng, 0.04), np.stack([np.full(m, 0.08), rng.uniform(0.03, 0.1, m), np.full(m, 0.06)], -1), pal(rng, m, ['#8a744a', '#6e5a38', '#9a8458'], 0.12), T)
    m = 26
    uv = place(rng, m, T)
    S.scatter(leaves(rng, ['oval', 'lobed'], curl=(0, 0.15)), on(H, uv, T, 0.003), lie(H, uv, T, rng, 0.06), rng.uniform(0.045, 0.08, m), pal(rng, m, ['#5e4022', '#4a3420', '#6e4a28'], 0.12), T)
    S.obj('bits')
    finish('mud', T, ao=0.05, q=(82, 62))


def blades(rng, k=10, n=7, spread=0.35, lay=0.6):
    """Tufts of grass 1 high: blades with a keel, bent over."""
    out = []
    for _ in range(k):
        S = Soup()
        for _j in range(n):
            a = rng.uniform(0, TAU)
            L = rng.uniform(0.55, 1.1)
            bend = rng.uniform(0.3, 1) * lay
            t = np.linspace(0, 1, 6)
            out_ = np.sin(t * bend * 1.5) * L * 0.75
            up = np.cos(t * bend * 1.35) * t * L
            w = 0.030 * (1 - t ** 2.2) + 0.002
            c, s = np.cos(a), np.sin(a)
            base = rng.normal(0, spread * 0.3, 2)
            tw = rng.normal(0, 0.5)
            V = []
            for ti, oi, ui, wi in zip(t, out_, up, w):
                for e, z in ((-1, 0.006), (0, -0.004), (1, 0.006)):
                    px = e * wi * np.cos(tw * ti)
                    V.append([base[0] + c * oi - s * px, base[1] + s * oi + c * px, ui + z + e * wi * np.sin(tw * ti)])
            V = np.array(V)
            F = []
            for r in range(5):
                for q in range(2):
                    a0 = r * 3 + q
                    F.append([a0, a0 + 1, a0 + 4, a0 + 3])
            k_ = np.repeat(0.45 + 0.62 * t, 3) * rng.uniform(0.82, 1.18)
            tint = np.stack([k_ * (1 + 0.25 * np.repeat(t, 3) ** 3), k_, k_ * (1 - 0.1 * np.repeat(t, 3))], -1)
            S.add(V, np.array(F), tint)
        out.append((np.concatenate(S.v), np.concatenate(S.f), np.concatenate(S.c)))
    return out


def turf():
    """Rough grass seen from above: a mat of blades, dead thatch, clover, a
    few bald spots with soil."""
    T, n = 4.0, 700
    rng = np.random.default_rng(37)
    reset()
    H = 0.02 * noise(n, rng, 2, 8, 1.6) + 0.003 * noise(n, rng, 8, 60, 1.2)
    C = soil(rng, n, ('#5c4a34', '#493a28', '#6a563c', '#33291c'), H, T)
    ground(H, T, C)
    S = Soup()
    bald = smooth(0.7, 1.7, noise(n, rng, 2, 8, 1.4))
    dry = smooth(0.0, 1.8, noise(n, rng, 2, 7, 1.4))
    live = np.clip(1 - bald, 0.04, 1)
    m = 5200  # thatch lying flat
    uv = place(rng, m, T)
    S.scatter(blades(rng, 8, 6, lay=1.25), on(H, uv, T, 0.0), rotz(rng.uniform(0, TAU, m)), rng.uniform(0.05, 0.1, m), pal(rng, m, ['#8a7a4a', '#756640', '#9a8a58'], 0.14), T)
    m = 15000
    uv = place(rng, m, T, live)
    k = sample(dry, uv[:, 0], uv[:, 1])[:, None]
    col = pal(rng, m, ['#5e7836', '#526c30', '#6a803a', '#4a622c', '#768442'], 0.12) * (1 - k * 0.65) + pal(rng, m, ['#9a9450', '#8a8848', '#a89c5c'], 0.1) * k * 0.65
    S.scatter(blades(rng, 14, 8, lay=1.0), on(H, uv, T, -0.004), rotz(rng.uniform(0, TAU, m)), rng.uniform(0.055, 0.12, m) * (1 - 0.35 * sample(bald, uv[:, 0], uv[:, 1])), col, T)
    # clover and plantain
    m = 260
    uv = place(rng, m, T, np.clip(smooth(0.5, 1.8, noise(n, rng, 3, 9, 1.2)), 0.01, 1))
    c3 = Soup()
    for q in range(3):
        V, F, t = leaf('round', rows=6, cols=4, curl=0.1)
        c3.add((rotz(q * TAU / 3) @ V.T).T, F, t)
    clover = [(np.concatenate(c3.v), np.concatenate(c3.f), np.concatenate(c3.c))]
    P = on(H, uv, T, 0.075)
    S.scatter(clover, P, lie(H, uv, T, rng, 0.25), rng.uniform(0.014, 0.024, m), pal(rng, m, ['#4a6e34', '#547a3a'], 0.1), T)
    m = 5
    uv = place(rng, m, T)
    ros = Soup()
    for q in range(8):
        V, F, t = leaf('long', rows=8, cols=4, curl=-0.2, fold=0.4)
        ros.add((rotz(q * TAU / 8 + rng.normal(0, 0.15)) @ (V * rng.uniform(0.7, 1.1) * [1.7, 1, 1]).T).T, F, t)
    S.scatter([(np.concatenate(ros.v), np.concatenate(ros.f), np.concatenate(ros.c))], on(H, uv, T, 0.06), lie(H, uv, T, rng, 0.05), rng.uniform(0.05, 0.085, m), pal(rng, m, ['#4f6c30', '#45602c'], 0.08), T)
    m = 40
    uv = place(rng, m, T)
    S.scatter(leaves(rng, ['oval', 'lobed', 'round']), on(H, uv, T, 0.06), lie(H, uv, T, rng, 0.35), rng.uniform(0.045, 0.08, m), pal(rng, m, ['#7a5630', '#86663a', '#5e4428'], 0.12), T)
    S.obj('bits')
    finish('turf', T, ao=0.10, ao_k=0.6, q=(72, 58), gain=1.25)


def gravel():
    """Crushed stone and grit, graded by feet and wheels."""
    T, n = 2.5, 900
    rng = np.random.default_rng(41)
    reset()
    H = 0.006 * noise(n, rng, 2, 8, 1.6) + 0.001 * noise(n, rng, 8, 200, 1)
    ground(H, T, soil(rng, n, ('#6e6355', '#5a5044', '#7c705f', '#3e362c'), H, T))
    S = Soup()
    V = stones(rng, 20)
    cols = ['#7e776b', '#8c8374', '#6c665d', '#968c7a', '#625e56', '#80735f', '#726a5c', '#867a67']
    m = 17000
    uv = place(rng, m, T)
    s = powersize(rng, m, 0.006, 0.024, 2.0)
    S.scatter(V, on(H, uv, T, s * rng.uniform(0.0, 0.9, m)), lie(H, uv, T, rng, 0.4), s, pal(rng, m, cols, 0.15), T)
    m = 20000
    uv = place(rng, m, T)
    s = rng.uniform(0.002, 0.0055, m)
    S.scatter([stone(rng, sub=1, cuts=5) for _ in range(8)], on(H, uv, T, s), lie(H, uv, T, rng, 0.4), s, pal(rng, m, cols + ['#6e5e48'], 0.18), T)
    m = 60
    uv = place(rng, m, T)
    S.scatter(straw(rng), on(H, uv, T, 0.014), lie(H, uv, T, rng, 0.05), np.stack([np.full(m, 0.08), rng.uniform(0.03, 0.09, m), np.full(m, 0.08)], -1), pal(rng, m, ['#a8925e', '#8a744a'], 0.12), T)
    S.obj('bits')
    finish('gravel', T, ao=0.03, ao_k=0.95, q=(76, 62), size=768)


def forest():
    """Under the trees: needles, leaf litter, twigs, cones, moss on the bumps."""
    T, n = 4.0, 1000
    rng = np.random.default_rng(53)
    reset()
    H = 0.022 * noise(n, rng, 2, 8, 1.7) + 0.005 * noise(n, rng, 8, 60, 1.2) + 0.0014 * noise(n, rng, 60, 400, 0.6)
    C = soil(rng, n, ('#4a3826', '#3a2c1e', '#5c4730', '#261d13'), H, T)
    moss = smooth(0.3, 2.2, noise(n, rng, 2, 20, 1.1)) * smooth(-1.4, 0.4, noise(n, rng, 20, 200, 0.6))
    C = mix(C, lin('#4a5228') * (1 + 0.25 * noise(n, rng, 40, 500, 0.4))[..., None], moss * 0.9)
    H += moss * (0.012 + 0.004 * noise(n, rng, 50, 400, 0.4))
    ground(H, T, C)
    S = Soup()
    m = 15000
    uv = place(rng, m, T, np.clip(1 - moss * 0.75, 0, 1))
    S.scatter(straw(rng), on(H, uv, T, rng.uniform(0, 0.006, m)), lie(H, uv, T, rng, 0.12), np.stack([np.full(m, 0.075), rng.uniform(0.035, 0.085, m), np.full(m, 0.07)], -1), pal(rng, m, ['#7a5430', '#6a4526', '#8a6438', '#553820', '#9a7444'], 0.15), T)
    m = 1500
    uv = place(rng, m, T, np.clip(smooth(-0.6, 1.2, noise(n, rng, 2, 9, 1.2)), 0.08, 1))
    S.scatter(leaves(rng, ['oval', 'lobed', 'round'], 12), on(H, uv, T, rng.uniform(0.004, 0.018, m)), lie(H, uv, T, rng, 0.3), rng.uniform(0.04, 0.085, m), pal(rng, m, ['#6e4e2c', '#5a3f24', '#806238', '#48331e', '#6a5632', '#6e4228'], 0.15), T)
    m = 150
    uv = place(rng, m, T)
    S.scatter(twigs(rng, 12), on(H, uv, T, 0.006), lie(H, uv, T, rng, 0.06), rng.uniform(0.09, 0.42, m), pal(rng, m, ['#54422f', '#43331f', '#6a5740'], 0.12), T)
    # cones: a spindle of scales
    cone = Soup()
    V, F = ico(1)
    for r in range(11):
        t = r / 10
        R = 0.24 * np.sin(np.pi * (0.12 + t * 0.8)) ** 0.8
        for q in range(8):
            a = q * TAU / 8 + r * 0.42
            cone.add(V * [0.085, 0.10, 0.05] + [np.cos(a) * R, t - 0.5, np.sin(a) * R + 0.2], F, np.full(3, 0.7 + 0.5 * (q % 2)))
    m = 26
    uv = place(rng, m, T)
    S.scatter([(np.concatenate(cone.v), np.concatenate(cone.f), np.concatenate(cone.c))], on(H, uv, T, 0.004), lie(H, uv, T, rng, 0.1), rng.uniform(0.05, 0.085, m), pal(rng, m, ['#7a5634', '#5e4228'], 0.1), T)
    m = 260
    uv = place(rng, m, T)
    s = powersize(rng, m, 0.006, 0.05, 2.0)
    S.scatter(stones(rng), on(H, uv, T, 0), lie(H, uv, T, rng), s, pal(rng, m, ['#6e6a60', '#5c584e', '#7c776a'], 0.12), T)
    S.obj('bits')
    finish('forest', T, ao=0.06, q=(76, 62), size=768)


def bark():
    """Old bark: long plates parted by deep fissures, cracked across, with
    lichen. One tile is 1.4 m; the grain runs up."""
    T, n = 1.4, 1200
    rng = np.random.default_rng(61)
    reset()
    u = (np.arange(n) + 0.5) / n
    X, Y = np.meshgrid(u, u)
    from scipy.spatial import cKDTree
    # plates: a Voronoi on a stretched, wavering tile (x repeats 1, y 4 to 1)
    wx = 0.0045 * noise(n, rng, 2, 14, 1.0)
    wy = 0.02 * noise(n, rng, 2, 10, 1.3)
    k = 3.6
    P = rng.random((330, 2)) * [k, 1]
    tr = cKDTree(P, boxsize=[k, 1.0])
    d, i = tr.query(np.stack([((X + wx) % 1) * k, (Y + wy) % 1], -1).reshape(-1, 2), k=3, workers=THREADS)
    d = d.reshape(n, n, 3)
    i = i.reshape(n, n, 3)
    gap = d[..., 1] - d[..., 0]
    plate = smooth(0.0, 0.055, gap + 0.006 * noise(n, rng, 20, 200, 0.8))
    lift = rng.uniform(0.55, 1, 330)[i[..., 0]]
    # fibres and layers running up the plate
    fib = noise(n, rng, 6, 400, 0.8, aniso=(9.0, 1.0))
    cross = smooth(1.1, 2.1, noise(n, rng, 8, 200, 0.9, aniso=(1.0, 4.0)))
    H = 0.017 * plate * lift + 0.0022 * fib * (0.4 + plate) - 0.004 * cross * plate + 0.0012 * noise(n, rng, 40, 400, 0.6)
    tone = rng.uniform(0.82, 1.18, 330)[i[..., 0]]
    C = mix(lin('#2e241b'), lin('#7b6852'), plate * (0.75 + 0.12 * fib))
    C = mix(C, lin('#94846e'), smooth(0.4, 2.2, fib) * plate * 0.55)
    C = C * tone[..., None] * (1 + 0.07 * noise(n, rng, 60, 500, 0.4))[..., None]
    lich = smooth(0.9, 1.9, noise(n, rng, 3, 30, 1.0)) * smooth(-0.5, 1, noise(n, rng, 30, 300, 0.5)) * plate
    C = mix(C, lin('#87907a'), lich * 0.65)
    ground(H, T, np.clip(C, 0.004, 1))
    finish('bark', T, ao=0.03, ao_k=0.8, q=(76, 66), size=512, gain=1.3)


def rock():
    """Weathered stone, 2 m of it: broken grain, hairline cracks, lichen."""
    T, n = 2.0, 1200
    rng = np.random.default_rng(71)
    reset()
    r1 = 1 - np.abs(noise(n, rng, 2, 60, 1.35)) * 0.9
    r2 = 1 - np.abs(noise(n, rng, 3, 90, 1.25)) * 0.9
    H = 0.010 * noise(n, rng, 2, 30, 1.5) + 0.0045 * noise(n, rng, 15, 200, 1.0) + 0.0013 * noise(n, rng, 120, 600, 0.4)
    d, i, P = cells(n, 260, rng)
    face = rng.uniform(-1, 1, (260, 3))
    e = noise(n, rng, 3, 40, 1.3) * 0.012
    H += 0.006 * face[i[..., 0], 0] * smooth(0.0, 0.02, d[..., 1] - d[..., 0] + e)
    crack = smooth(0.965, 0.998, r1) * smooth(-0.2, 0.8, noise(n, rng, 2, 9, 1.2)) + 0.5 * smooth(0.97, 1.0, r2)
    H -= 0.007 * np.clip(crack, 0, 1)
    pits = smooth(1.6, 2.6, noise(n, rng, 30, 200, 0.5))
    H -= 0.003 * pits
    C = mix(lin('#8b867c'), lin('#6d685f'), smooth(-1.4, 1.4, noise(n, rng, 2, 30, 1.2)))
    C = mix(C, lin('#a59d8c'), smooth(0.4, 2.0, noise(n, rng, 6, 120, 0.9)) * 0.7)
    C = mix(C, lin('#7a6248'), smooth(0.8, 2.2, noise(n, rng, 2, 20, 1.3)) * 0.4)
    C = C * (1 + 0.11 * noise(n, rng, 100, 600, 0.2))[..., None]
    C = mix(C, lin('#3c3832'), np.clip(crack, 0, 1) * 0.6)
    li = smooth(1.15, 1.7, noise(n, rng, 5, 40, 0.9) + 0.25 * noise(n, rng, 40, 300, 0.4))
    C = mix(C, lin('#a9ab92'), li * 0.6)
    li = smooth(1.6, 2.0, noise(n, rng, 8, 50, 0.8) + 0.2 * noise(n, rng, 40, 300, 0.4))
    C = mix(C, lin('#a8864a'), li * 0.5)
    ground(H, T, np.clip(C, 0.004, 1))
    finish('rock', T, ao=0.04, ao_k=0.9, q=(76, 66), size=512, gain=1.05)


SETS = dict(dirt=dirt, mud=mud, turf=turf, gravel=gravel, forest=forest, bark=bark, rock=rock)
if __name__ == '__main__':
    for k in args or SETS:
        SETS[k]()
