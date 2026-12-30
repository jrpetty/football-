"""Radio and trap sounds, and the two tunes of Valley Gold: written and played here, note by note, then put through what
an old transmitter and a small speaker do to them.   python radio_sounds.py"""
import numpy as np, soundfile as sf, os
from kit import *

# ---------------------------------------------------------------- instruments
def hz(m): return 440.0 * 2 ** ((m - 69) / 12)
def pluck(m, secs, bright=.5):
    """a string: a burst of noise going round a loop that softens it"""
    f = hz(m); n = int(secs * SR); N = int(SR / f - .5); b = band(noise(max(N, 64)), 60, 1200 + 5200 * bright)[:N]; b -= b.mean(); o = np.zeros(n); k = .996 if m > 50 else .9985
    buf = b.copy(); i = 0
    while i < n:
        m_ = min(N, n - i); o[i:i + m_] = buf[:m_]; buf = k * (.5 * buf + .5 * np.roll(buf, 1)); i += N
    r = min(n, int(.03 * SR)); o[-r:] *= np.linspace(1, 0, r); return o / (np.abs(o).max() + 1e-6)
def reed(m, secs, vib=5.2, kind='clarinet'):
    n = int(secs * SR); k = np.arange(n) / SR; v = np.clip((k - .18) / .35, 0, 1) * .006; f = hz(m) * (1 + v * np.sin(2 * np.pi * vib * k) - .02 * np.exp(-k / .03)); ph = 2 * np.pi * np.cumsum(f) / SR
    amps = {'clarinet': [(1, 1), (2, .06), (3, .42), (4, .05), (5, .2), (7, .1), (9, .04)], 'fiddle': [(1, 1), (2, .62), (3, .5), (4, .34), (5, .28), (6, .2), (7, .16), (8, .1), (10, .06)]}[kind]
    o = sum(a * np.sin(h * ph + h) for h, a in amps if hz(m) * h < 9000); o += .03 * band(noise(n), 900, 5000)
    e = np.minimum(np.clip(k / (.035 if kind == 'clarinet' else .07), 0, 1), np.clip((secs - k) / .06, 0, 1)); return o * e * (.86 + .14 * np.sin(np.pi * k / secs)) / 1.6
def brush(d):
    n = int(d * SR); return band(noise(n), 2200, 9000) * env(n, .012, d * .3)
def old(x, wow=.0016, seed=1):
    """the record, the needle, the transmitter"""
    n = len(x); k = np.arange(n); p = k + wow * SR / (2 * np.pi * 1.3) * np.sin(2 * np.pi * 1.3 * k / SR); x = np.interp(p, k, x)
    r = np.random.default_rng(seed); c = np.zeros(n); at = r.integers(0, n, int(n / SR * 7)); c[at] = r.normal(0, .5, len(at)); c = band(c, 900, 7000) * 2.2
    x = np.tanh(norm(x, 1.0) * 1.5); return norm(band(x + .012 * band(noise(n), 400, 6000) + c * .5, 190, 4300), .62)

def swing():
    b = 60 / 104; bars = 16; o = np.zeros(int((bars * 4 * b + 1.5) * SR))
    F6, D7, Gm, C7, Bb, Bbm, G7 = [53, 57, 60, 62], [54, 57, 60, 62], [55, 58, 62, 65], [52, 58, 60, 64], [53, 58, 62, 65], [53, 58, 61, 65], [55, 59, 62, 65]
    ch = [F6, D7, Gm, C7, F6, D7, G7, C7, Bb, Bbm, F6, D7, Gm, C7, F6, F6]; bs = [41, 38, 43, 36, 41, 38, 43, 36, 46, 46, 41, 38, 43, 36, 41, 41]
    for i, c in enumerate(ch):
        t0 = i * 4 * b
        for q in range(4):
            g = .5 if q % 2 else .34
            for j, m in enumerate(c): put(o, pluck(m, b * (.62 if q % 2 else .8), .35), t0 + q * b + j * .006, g * .42)
            if q % 2: put(o, brush(.2), t0 + q * b, .09)
            else: put(o, brush(.34), t0 + q * b, .05)
        for q, d in [(0, 0), (2, 7 if i % 2 == 0 else -5)]: put(o, band(pluck(bs[i] + d, b * 1.7, .15), 40, 900), t0 + q * b, .95)
    # the tune: (beat, length, note), swung
    a = [(0, 1.5, 69), (1.66, .34, 72), (2, 1, 74), (3, 1, 72), (4, 1.5, 66), (5.66, .34, 69), (6, 2, 72), (8, 1, 70), (9, .66, 69), (9.66, .34, 67), (10, 1.6, 70), (11.66, .34, 69), (12, 1, 67), (13, 1, 64), (14, 1.6, 60),
         (16, 1.5, 69), (17.66, .34, 72), (18, 1, 77), (19, 1, 76), (20, 1.5, 74), (21.66, .34, 72), (22, 1.7, 69), (24, .66, 71), (24.66, .34, 72), (25, .66, 74), (25.66, .34, 71), (26, 1.6, 67), (28, 1, 70), (29, 1, 69), (30, 1.5, 67),
         (32, 2, 74), (34, .66, 77), (34.66, .34, 74), (35, 1, 72), (36, 2, 73), (38, .66, 77), (38.66, .34, 73), (39, 1, 70), (40, 2.6, 72), (43, 1, 69), (44, 1.5, 66), (45.66, .34, 69), (46, 1.7, 72),
         (48, 1, 70), (49, .66, 69), (49.66, .34, 67), (50, 1.6, 65), (52, 1, 64), (53, .66, 67), (53.66, .34, 70), (54, 1.6, 69), (56, 1, 65), (57, .66, 69), (57.66, .34, 72), (58, 4.4, 77)]
    for q, d, m in a: put(o, reed(m, d * b * .96), max(0, q * b + .012 * rng.normal()), .62)
    return old(o, seed=3)

def waltz():
    b = 60 / 122; bars = 24; o = np.zeros(int((bars * 3 * b + 2) * SR)); G, D, C, Em, A7 = [55, 59, 62], [54, 57, 60], [55, 60, 64], [55, 59, 64], [55, 57, 61]
    ch = [G, G, D, D, D, D, G, G, G, G, C, C, A7, D, G, G, C, C, G, Em, A7, D, G, G]; bs = [43, 38, 38, 42, 45, 38, 43, 47, 43, 41, 36, 40, 45, 38, 43, 43, 36, 40, 43, 40, 45, 38, 43, 43]
    for i, c in enumerate(ch):
        t0 = i * 3 * b; put(o, band(pluck(bs[i], b * 2.2, .2), 40, 1100), t0, 1.)
        for q in (1, 2):
            for j, m in enumerate(c): put(o, pluck(m, b * .8, .45), t0 + q * b + j * .008, .24)
    a = [(0, 2, 71), (2, 1, 74), (3, 2, 79), (5, 1, 78), (6, 2, 76), (8, 1, 74), (9, 3, 69), (12, 2, 66), (14, 1, 69), (15, 2, 72), (17, 1, 71), (18, 5, 67), (24, 2, 71), (26, 1, 74), (27, 2, 79), (29, 1, 81), (30, 2, 79), (32, 1, 76), (33, 3, 72),
         (36, 1, 73), (37, 1, 76), (38, 1, 79), (39, 2, 78), (41, 1, 74), (42, 5, 79), (48, 2, 76), (50, 1, 79), (51, 2, 84), (53, 1, 81), (54, 2, 79), (56, 1, 74), (57, 3, 71), (60, 1, 69), (61, 1, 73), (62, 1, 76), (63, 1, 74), (64, 1, 72), (65, 1, 69), (66, 6.5, 67)]
    for q, d, m in a:
        put(o, reed(m, d * b * .99, 5.8, 'fiddle'), max(0, q * b + .01 * rng.normal()), .5)
        if q >= 48 and m > 66: put(o, reed(m - (3 if (m - 67) % 12 in (4, 5, 9) else 4), d * b * .99, 5.5, 'fiddle'), q * b + .012, .26)
    return old(o, .0022, 9)

M = os.path.join(OUT, "../music")
def ogg(name, x):
    from math import gcd
    y = np.interp(np.arange(0, len(x), SR / 24000), np.arange(len(x)), x); sf.write(os.path.join(M, name + ".ogg"), y.astype(np.float32), 24000, format="OGG", subtype="VORBIS", compression_level=.7)

# ---------------------------------------------------------------- the radio
def hiss():
    n = int(4.25 * SR); o = band(noise(n), 420, 5200) * (.72 + .28 * slow(n, 9)); c = np.zeros(n); at = rng.integers(0, n, 46); c[at] = rng.normal(0, 1, 46); o += band(c, 700, 6000) * 16 * .3
    k = np.arange(n) / SR; o += .05 * np.sin(2 * np.pi * (1180 + 60 * np.sin(2 * np.pi * .47 * k)) * k) * slow(n, 2) ** 3; return norm(loopable(o), .5)
def sweep(i):
    n = int((.32 + .1 * i) * SR); k = np.arange(n) / SR; f = np.linspace([2600, 700, 1500][i], [600, 2400, 900][i], n); o = np.sin(2 * np.pi * np.cumsum(f + 90 * np.sin(2 * np.pi * 17 * k)) / SR) * .3 * slow(n, 30) + band(noise(n), 600, 4800) * .5 * slow(n, 40)
    return norm(o * np.sin(np.pi * np.linspace(0, 1, n)) ** .5, .5)
def click(i):
    n = int(.09 * SR); o = np.zeros(n); put(o, modes(int(.04 * SR), [1900 + 200 * i, 3400, 5200], [.004, .003, .002], [1, .6, .4]), 0); put(o, modes(int(.05 * SR), [900, 2100], [.008, .004], [.5, .4]), .028); return norm(o, .6)

# ---------------------------------------------------------------- traps
def snap(i):
    n = int(.4 * SR); o = np.zeros(n); put(o, modes(n, [310 + 40 * i, 840, 1720], [.05, .025, .012], [1, .6, .3]), 0); put(o, band(noise(int(.06 * SR)), 500, 6000) * env(int(.06 * SR), .001, .012), 0, 1.4)
    k = np.arange(n) / SR; put(o, np.sin(2 * np.pi * (130 * k)) * np.exp(-k / .1), .01, .5); put(o, modes(int(.2 * SR), [1500, 2650], [.02, .012], [.3, .2]), .07); return norm(o, .8)
def squeal(i):
    """a caught rabbit: short, high, torn"""
    n = int(1.5 * SR); o = np.zeros(n); at = .02
    for j in range(4 - i % 2):
        d = rng.uniform(.16, .3); q = int(d * SR); k = np.arange(q) / SR; f = 1650 + 500 * np.sin(np.pi * k / d) + 120 * np.sin(2 * np.pi * 31 * k) + rng.uniform(-150, 150); ph = 2 * np.pi * np.cumsum(f) / SR
        x = np.tanh(2.4 * (np.sin(ph) + .5 * np.sin(2 * ph + 1) + .3 * np.sin(3 * ph))) * (1 + .5 * band(noise(q), 40, 160)) + .35 * band(noise(q), 1400, 6500); put(o, x * np.sin(np.pi * k / d) ** .5, at, rng.uniform(.7, 1)); at += d + rng.uniform(.05, .16)
    return norm(band(o, 700, 8000), .7)
def rattle(i):
    n = int(.7 * SR); o = np.zeros(n)
    for j in range(7): put(o, modes(int(.09 * SR), [rng.uniform(260, 420), rng.uniform(700, 1100), rng.uniform(1600, 2400)], [.02, .012, .006], [1, .5, .3]), rng.random() * .55, rng.uniform(.3, 1))
    return norm(o + band(noise(n), 300, 2500) * slow(n, 24) ** 3 * .25, .6)

save("loop_radio", hiss()); index["loop_radio"] = {"loop": True, "vol": .3, "len": 4}
reg("radio_sweep", [sweep(i) for i in range(3)], .45, 10, .06); reg("radio_click", [click(i) for i in range(2)], .5, 8, .04)
reg("trap_snap", [snap(i) for i in range(2)], .8, 26, .05); reg("rabbit_squeal", [squeal(i) for i in range(3)], .8, 60, .07); reg("trap_rattle", [rattle(i) for i in range(2)], .5, 16, .07)
done(); ogg("valley_gold_0", swing()); ogg("valley_gold_1", waltz())
