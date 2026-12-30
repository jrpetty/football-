"""Draws the works' sounds: loops for each engine, blows, clangs, pours. 32 kHz mono 16 bit.
usage: python3 sounds.py <assets/sfx/auto>"""
import sys, os, wave
import numpy as np
SR = 32000; OUT = sys.argv[1]; os.makedirs(OUT, exist_ok=True)
rng = np.random.default_rng(5)
def T(s): return np.arange(int(s * SR)) / SR
def noise(n): return rng.standard_normal(n).astype(np.float64)
def spec(x, f, wrap=True):
    """filter by a curve over frequency; circular, so loops stay seamless"""
    X = np.fft.rfft(x); q = np.fft.rfftfreq(len(x), 1 / SR); return np.fft.irfft(X * f(q), len(x))
def band(lo, hi, o=2): return lambda q: 1 / (1 + (lo / np.maximum(q, 1e-3)) ** (2 * o)) ** 0.5 / (1 + (q / hi) ** (2 * o)) ** 0.5
def res(*peaks):
    """a body: [(hertz, width, gain)...] over a low floor"""
    def f(q):
        g = np.full_like(q, 0.05)
        for h, w, a in peaks: g = g + a / (1 + ((q - h) / w) ** 2)
        return g
    return f
def modes(n, fs, decays, amps, t0=0.0, jit=0.004):
    t = np.arange(n) / SR; y = np.zeros(n)
    for f, d, a in zip(fs, decays, amps): y += a * np.sin(2 * np.pi * f * (1 + rng.uniform(-jit, jit)) * t + rng.uniform(0, 6.28)) * np.exp(-t / d)
    y[:int(0.0008 * SR)] *= np.linspace(0, 1, int(0.0008 * SR)); return y
def put(y, x, at, g=1.0, loop=False):
    i = int(at * SR)
    if loop:
        idx = (i + np.arange(len(x))) % len(y); np.add.at(y, idx, x * g)
    else:
        n = min(len(x), len(y) - i)
        if n > 0: y[i:i + n] += x[:n] * g
def sat(x, k=1.5): return np.tanh(x * k) / np.tanh(k)
def save(name, y, peak=0.85):
    y = y - y.mean(); y = y / (np.abs(y).max() + 1e-9) * peak
    with wave.open(os.path.join(OUT, name + '.wav'), 'wb') as w: w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((y * 32767).astype('<i2').tobytes())
    print('%-14s %.2f s  rms %.3f' % (name, len(y) / SR, np.sqrt((y ** 2).mean())))
def tail(y, s=0.03):
    n = int(s * SR); y[-n:] *= np.linspace(1, 0, n) ** 2; return y
def room(y, d=0.35, g=0.12):
    n = int(d * SR * 2); h = noise(n) * np.exp(-np.arange(n) / SR / d * 3); h = spec(h, band(200, 3500)); h /= np.sqrt((h ** 2).sum()); o = np.concatenate([y, np.zeros(n)]); L = len(o) + n
    r = np.fft.irfft(np.fft.rfft(o, L) * np.fft.rfft(h, L), L)[:len(o)]; return tail(o + r * g * 2.2, 0.1)

# ------------------------------------------------------------------ blows
def metal(n, base, spread, d, bright, k=14):
    fs = base * np.sort(np.concatenate([[1.0], 1 + spread * rng.random(k - 1) ** 1.3 * 9])); am = (1 / (1 + (fs / base - 1) * (1.4 - bright))) * rng.uniform(0.4, 1.0, k); return modes(n, fs, d / (1 + (fs / base - 1) * 0.35), am)
def click(n, lo, hi, d): return spec(noise(n), band(lo, hi)) * np.exp(-np.arange(n) / SR / d)
def thump(n, f0, f1, d, sweep=0.05):
    t = np.arange(n) / SR; f = f1 + (f0 - f1) * np.exp(-t / sweep); return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / d)
for i in range(3):
    n = int(1.1 * SR)                                                    # half a ton on drill steel on rock
    y = thump(n, 95 - 6 * i, 38, 0.16) * 1.5 + click(n, 60, 900, 0.05) * 2.2 + metal(n, 410 + 40 * i, 0.8, 0.33, 0.8) * 0.34 + click(n, 1500, 7000, 0.012) * 0.8
    g = spec(noise(n), band(500, 4500)) * np.exp(-np.maximum(0, T(1.1)[:n] - 0.03) / 0.18) * (np.arange(n) > 0.03 * SR) * (0.4 + np.abs(spec(noise(n), band(3, 40))) * 2.2); y += g * 0.32; save('thud_%d' % i, room(sat(y, 1.6), 0.5, 0.10))
    n = int(0.9 * SR)                                                    # the press: air, then steel on steel
    y = thump(n, 120, 55, 0.09) * 1.2 + metal(n, 620 + 70 * i, 0.7, 0.16, 0.9) * 0.5 + click(n, 200, 2500, 0.03) * 1.6 + click(n, 3000, 9000, 0.006); put(y, thump(int(0.3 * SR), 90, 50, 0.05) + click(int(0.3 * SR), 200, 1800, 0.03), 0.11, 0.35); save('stroke_%d' % i, room(sat(y, 1.7), 0.3, 0.08))
    n = int(1.0 * SR)                                                    # a part slams home
    y = thump(n, 150 - 10 * i, 62, 0.08) * 1.1 + metal(n, 300 + 90 * i, 0.9, 0.42, 1.0, 18) * 0.62 + click(n, 400, 5000, 0.02) * 1.5; put(y, metal(int(0.5 * SR), 520 + 80 * i, 0.9, 0.2, 1.0) + click(int(0.5 * SR), 500, 5000, 0.01), 0.055 + 0.01 * i, 0.4); save('slam_%d' % i, room(sat(y, 1.5), 0.35, 0.09))
    n = int(0.4 * SR)                                                    # timber on timber
    y = modes(n, np.array([190, 340, 520, 810, 1250]) * (1 + 0.09 * i), [0.05, 0.04, 0.03, 0.02, 0.012], [1, 0.8, 0.6, 0.35, 0.2]) + click(n, 200, 2600, 0.012) * 1.4 + thump(n, 130, 80, 0.04) * 0.7; save('knock_%d' % i, room(sat(y), 0.2, 0.06))
    n = int(1.6 * SR); y = metal(n, 520 + 130 * i, 0.75, 0.7, 1.0, 20) + click(n, 800, 8000, 0.008) * 1.2; save('clank_%d' % i, room(y, 0.3, 0.06), 0.7)
    n = int(0.12 * SR); y = metal(n, 900 + 130 * i, 0.8, 0.05, 1.0) * 0.8 + click(n, 500, 5000, 0.006) * 1.5 + thump(n, 180, 90, 0.03); z = np.zeros(int(0.55 * SR)); [put(z, y, 0.042 * k * (1 + 0.02 * i), 0.7 + 0.3 * rng.random()) for k in range(8)]; save('rivet_%d' % i, room(sat(z), 0.2, 0.06), 0.75)
    n = int(0.7 * SR); t = T(0.7)[:n]; e = np.minimum(1, t / 0.02) * np.exp(-np.maximum(0, t - 0.04) / 0.13); y = spec(noise(n), band(220, 2300, 1)) * e + thump(n, 85, 60, 0.07) * 0.7 + spec(noise(n), band(3000, 7000)) * e ** 2 * 0.25; save('chuff_%d' % i, room(sat(y, 1.2), 0.3, 0.06), 0.8)
    n = int(1.5 * SR); y = np.zeros(n)                                   # a skip of ore goes over
    for k in range(46): a = 0.02 + rng.random() ** 1.4 * 1.0; m = int(0.09 * SR); put(y, modes(m, rng.uniform(300, 2600, 4), rng.uniform(0.005, 0.02, 4), rng.uniform(0.3, 1, 4)) + click(m, 300, 3500, 0.006), a, rng.uniform(0.2, 1) * (1.15 - a))
    y += spec(noise(n), band(200, 2200)) * np.exp(-T(1.5)[:n] / 0.4) * 0.3; save('rattle_%d' % i, room(sat(y), 0.25, 0.06), 0.75)
    n = int(1.5 * SR); t = T(1.5)[:n]; e = np.minimum(1, t / 0.12) * np.minimum(1, (1.5 - t) / 0.5); bub = np.zeros(n)   # metal into a mould
    for k in range(60): f = rng.uniform(180, 700); m = int(0.06 * SR); tt = np.arange(m) / SR; put(bub, np.sin(2 * np.pi * (f * tt + f * 3 * tt * tt)) * np.exp(-tt / 0.012), rng.random() * 1.35, rng.uniform(0.2, 0.7))
    y = spec(noise(n), band(1800, 9000, 1)) * e * (0.6 + 0.4 * spec(noise(n), band(2, 18)) * 6) * 0.4 + bub * e + spec(noise(n), band(100, 500)) * e * 0.5; save('pour_%d' % i, y, 0.7)
    n = int(0.75 * SR); t = T(0.75)[:n]; b = (np.sin(2 * np.pi * 100 * t) > 0.2) * (0.6 + 0.4 * rng.random(n)); y = spec(noise(n) * b, band(900, 9000, 1)) + spec(np.sign(np.sin(2 * np.pi * 100 * t)) * 0.5, band(80, 1500)) * 0.4; y *= (rng.random(n // 160 + 1).repeat(160)[:n] > 0.12); y *= np.minimum(1, t / 0.004) * np.minimum(1, (0.75 - t) / 0.02); save('weld_%d' % i, y, 0.6)
    n = int(2.6 * SR); y = np.zeros(n)                                   # it all comes down
    for k in range(17): a = (rng.random() ** 1.5) * 1.5; m = int(1.0 * SR); put(y, metal(m, rng.uniform(160, 700), 0.9, rng.uniform(0.1, 0.5), 1.0, 12) * 0.5 + thump(m, 140, 50, 0.09) + click(m, 200, 4000, 0.03), a, rng.uniform(0.3, 1.0) * (1.3 - a * 0.6))
    save('crash_%d' % i, room(sat(y, 1.8), 0.6, 0.12))

# ------------------------------------------------------------------ engines, as loops: everything wraps round the end
def firing(sec, hz, body, rough=0.12, d=0.012, jitter=0.02, pat=(1.0,)):
    y = np.zeros(int(sec * SR)); k = int(round(sec * hz)); m = int(0.12 * SR)
    for i in range(k):
        g = (1 + rng.uniform(-rough, rough)) * pat[i % len(pat)]
        x = thump(m, 150, 70, d * 2.2) + click(m, 60, 1600, d) * 0.9; put(y, x, (i + rng.uniform(-jitter, jitter) * 0.5) / hz, g, True)
    return spec(y, body)
def bed(sec, lo, hi, g, wob=0.0, f=3.0):
    n = int(sec * SR); y = spec(noise(n), band(lo, hi)); y /= y.std(); t = np.arange(n) / SR; k = max(1, round(f * sec)) / sec; return y * g * (1 + wob * np.sin(2 * np.pi * k * t))
def ticks(sec, hz, f, d, g, jit=0.0):
    y = np.zeros(int(sec * SR)); m = int(0.1 * SR)
    for i in range(int(round(sec * hz))): put(y, metal(m, f, 0.8, d, 1.0, 8) + click(m, 1000, 6000, 0.002), i / hz + rng.uniform(0, jit), g * rng.uniform(0.7, 1.0), True)
    return y
def norm(y): return y / (np.abs(y).max() + 1e-9)
# a one-lunger that hits and misses, and its flywheels coasting
s = 4.0; y = norm(firing(s, 5.0, res((62, 30, 1.0), (140, 60, 0.8), (320, 120, 0.4), (900, 500, 0.12)), 0.2, 0.02, 0.03, (1.0, 0.35, 0.9, 0.3, 1.0))) + bed(s, 80, 700, 0.045, 0.5, 5.0) + ticks(s, 10.0, 1500, 0.012, 0.035) + bed(s, 1500, 5000, 0.010, 0.6, 2.5); save('loop_rig', sat(y, 1.3), 0.7)
s = 5.0; y = norm(firing(s, 7.0, res((52, 25, 1.0), (110, 50, 0.8), (260, 100, 0.4), (700, 400, 0.1)), 0.15, 0.022, 0.03, (1.0, 0.8, 0.45))) + bed(s, 60, 500, 0.06, 0.6, 0.6) + ticks(s, 3.6, 700, 0.03, 0.05); t = T(s); c = spec(noise(len(t)), res((430, 25, 1), (640, 30, 0.7), (980, 40, 0.4))); c = norm(c) * np.maximum(0, np.sin(2 * np.pi * 0.6 * t)) ** 6 * 0.22; save('loop_beam', sat(y + c, 1.3), 0.72)
# roar of a blown fire and the fan's whine
s = 4.0; t = T(s); y = bed(s, 70, 420, 0.30, 0.10, 1.5) + bed(s, 400, 1800, 0.10, 0.2, 2.25) + sum(np.sin(2 * np.pi * f * t + p) * a for f, p, a in ((156, 0, 0.05), (312, 1, 0.045), (468, 2, 0.02), (936, 0.5, 0.012)))
for k in range(26): put(y, click(int(0.05 * SR), 700, 6000, 0.004), rng.random() * s, rng.uniform(0.1, 0.5), True)
save('loop_furnace', sat(y, 1.0), 0.6)
s = 2.0; t = T(s); y = sum(np.sin(2 * np.pi * f * t + p) * a for f, p, a in ((50, 0, 0.20), (100, 1, 0.22), (200, 2, 0.08), (598, 0.5, 0.04), (1196, 1.5, 0.02))) + bed(s, 100, 900, 0.10, 0.4, 4.0) + bed(s, 900, 3500, 0.03, 0.3, 8.0) + ticks(s, 8.0, 900, 0.015, 0.05); save('loop_press', y, 0.55)
s = 3.0; t = T(s); y = sum(np.sin(2 * np.pi * f * t + p) * a for f, p, a in ((100, 0, 0.10), (300, 1, 0.05), (1100, 0.5, 0.012))) + bed(s, 250, 2200, 0.05, 0.5, 2.0); h = norm(spec(noise(len(t)), res((880, 60, 1.0), (1760, 90, 0.5)))) * np.clip(np.sin(2 * np.pi * t / 1.5), 0, 1) ** 2 * 0.10; save('loop_bench', y + h, 0.45)
s = 2.0; y = norm(firing(s, 27.0, res((82, 30, 1.0), (165, 50, 0.9), (410, 160, 0.5), (1300, 700, 0.18)), 0.10, 0.006, 0.02, (1.0, 0.92))) + bed(s, 150, 2500, 0.07, 0.4, 13.5) + bed(s, 2500, 7000, 0.018, 0.4, 27.0) + ticks(s, 27.0, 2100, 0.006, 0.02); save('loop_petrol', sat(y, 1.4), 0.7)
s = 4.0; t = T(s); y = bed(s, 60, 380, 0.16, 0.15, 1.0) + bed(s, 1800, 7000, 0.028, 0.5, 1.5) + ticks(s, 3.25 * 1.0, 500, 0.04, 0.06) + bed(s, 200, 900, 0.05, 0.7, 3.25); save('loop_steam', y, 0.5)
s = 4.0; t = T(s); y = bed(s, 120, 900, 0.10, 0.55, 2.25) + bed(s, 900, 3000, 0.018, 0.7, 2.25) + np.sin(2 * np.pi * 73 * t) * 0.03 + np.sin(2 * np.pi * 219 * t) * 0.02; save('loop_wind', y, 0.4)
