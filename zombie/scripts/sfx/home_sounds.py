"""Synthesises the household sounds (taps, cistern, switch, knock, lock, curtain, paper, television) into
godot/assets/sfx and registers them in index.json.   python3 home_sounds.py"""
import json, os, wave
import numpy as np
SR = 44100
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../godot/assets/sfx")
rng = np.random.default_rng(7)

def band(x, lo, hi, order=2):
    """zero-phase band shaping in the frequency domain with soft skirts"""
    f = np.fft.rfftfreq(len(x), 1 / SR); X = np.fft.rfft(x)
    g = 1 / np.sqrt(1 + (lo / np.maximum(f, 1e-3)) ** (2 * order)) / np.sqrt(1 + (f / hi) ** (2 * order))
    return np.fft.irfft(X * g, len(x))
def noise(n): return rng.standard_normal(n)
def t(s): return np.arange(int(s * SR)) / SR
def norm(x, peak=.8): return x / (np.abs(x).max() + 1e-9) * peak
def env(n, a, d): 
    k = np.arange(n) / SR
    return np.clip(k / max(a, 1e-5), 0, 1) * np.exp(-np.maximum(k - a, 0) / d)
def modes(n, fs, ds, amps):
    k = np.arange(n) / SR; o = np.zeros(n)
    for f, d, a in zip(fs, ds, amps): o += a * np.sin(2 * np.pi * f * k + rng.uniform(0, 6)) * np.exp(-k / d)
    return o
def put(dst, src, at, g=1.):
    i = int(at * SR); n = min(len(src), len(dst) - i)
    if n > 0: dst[i:i + n] += src[:n] * g
def loopable(x, fade=.25):
    n = int(fade * SR); w = np.linspace(0, 1, n); y = x[:-n].copy()
    y[:n] = x[:n] * np.sqrt(w) + x[-n:] * np.sqrt(1 - w); return y
def slow(n, hz): return np.interp(np.arange(n), np.linspace(0, n, max(4, int(n / SR * hz))), rng.uniform(0, 1, max(4, int(n / SR * hz))))

def tap(s=3.2):
    n = int(s * SR); x = band(noise(n), 900, 5200) * (.7 + .3 * slow(n, 14)) + .35 * band(noise(n), 180, 620) * (.5 + .5 * slow(n, 9))
    for _ in range(int(s * 60)):                       # bubbles: short rising chirps
        L = int(rng.uniform(.006, .022) * SR); k = np.arange(L) / SR; f = rng.uniform(500, 2300)
        put(x, np.sin(2 * np.pi * (f * k + f * 9 * k * k)) * np.hanning(L), rng.uniform(0, s - .03), rng.uniform(.2, .9))
    x += .22 * band(noise(n), 60, 160)                 # the pipe behind the wall
    return loopable(norm(x, .6))
def flush():
    s = 5.2; n = int(s * SR); k = np.arange(n) / SR
    rush = band(noise(n), 160, 3600) * np.clip(k / .18, 0, 1) * np.exp(-np.maximum(k - .9, 0) / .75)
    gur = np.zeros(n)
    for _ in range(46):
        L = int(rng.uniform(.04, .11) * SR); q = np.arange(L) / SR; f = rng.uniform(110, 340)
        put(gur, np.sin(2 * np.pi * (f * q + f * 2.5 * q * q)) * np.hanning(L), rng.uniform(1.1, 2.6), rng.uniform(.3, 1))
    fill = band(noise(n), 1500, 6500) * np.clip((k - 1.6) / .8, 0, 1) * np.exp(-np.maximum(k - 3.4, 0) / .5) * .22
    lev = modes(int(.12 * SR), [320, 880, 1900], [.03, .02, .01], [1, .6, .4])
    x = rush + gur * .55 + fill; put(x, lev, 0, .9)
    return norm(x * np.clip((s - k) / .2, 0, 1), .8)
def switch(v):
    n = int(.13 * SR); x = np.zeros(n); f = 1 + v * .06
    put(x, modes(int(.05 * SR), [2100 * f, 3700 * f, 5900 * f, 780], [.004, .003, .002, .012], [1, .8, .5, .6]) + band(noise(int(.05 * SR)), 2000, 9000) * env(int(.05 * SR), .0002, .002) * .6, .004)
    put(x, modes(int(.05 * SR), [1700 * f, 2900 * f, 620], [.004, .003, .015], [.8, .5, .7]), .021, .7)
    return norm(x, .6)
def knock(v):
    s = 1.05; x = np.zeros(int(s * SR))
    for i, at in enumerate([.02, .24, .47] if v != 1 else [.02, .2, .37, .56]):
        n = int(.3 * SR); f = 1 + rng.uniform(-.03, .03)
        hit = modes(n, [96 * f, 171 * f, 243 * f, 402 * f, 660 * f, 1130 * f], [.07, .05, .04, .024, .014, .007], [1, .85, .6, .5, .35, .25]) + band(noise(n), 700, 4500) * env(n, .0004, .004) * .5
        put(x, hit, at, .85 + .15 * i)
    return norm(x, .85)
def lock():
    x = np.zeros(int(.42 * SR))
    for at, g, f in [(.01, .5, 1.2), (.12, .35, 1.4), (.2, 1., 1.)]:
        n = int(.12 * SR); put(x, modes(n, [410 * f, 1260 * f, 2380 * f, 4100 * f], [.02, .014, .009, .005], [.8, 1, .7, .5]) + band(noise(n), 1500, 8000) * env(n, .0003, .003) * .5, at, g)
    return norm(x, .7)
def curtain(v):
    s = .95; n = int(s * SR); k = np.arange(n) / SR
    x = band(noise(n), 500, 5200) * np.sin(np.pi * np.clip(k / s, 0, 1)) ** .7 * (.5 + .5 * slow(n, 26)) * .5
    for i in range(16): put(x, modes(int(.05 * SR), [2600 + rng.uniform(-500, 900), 4700], [.008, .005], [1, .6]), .05 + i * .05 * (1 + v * .07) + rng.uniform(-.008, .008), .16)
    return norm(x, .55)
def paper(v):
    s = .8; n = int(s * SR); x = np.zeros(n)
    for _ in range(70 + v * 12):
        L = int(rng.uniform(.002, .03) * SR); put(x, band(noise(L + 64), 1800, 11000)[:L] * np.hanning(L), abs(rng.normal(.32, .17)) % (s - .05), rng.uniform(.1, 1) ** 2)
    x += band(noise(n), 2500, 9000) * np.exp(-((np.arange(n) / SR - .35) / .18) ** 2) * .1
    return norm(x, .6)
def tv(s=7.5):
    n = int(s * SR); k = np.arange(n) / SR
    hiss = band(noise(n), 1400, 7500) * .1
    # a voice through a small speaker, words lost: a buzzy source, wandering formants, syllables and pauses
    f0 = 122 + 22 * (slow(n, 3.1) - .5) + 9 * np.sin(2 * np.pi * .4 * k); ph = 2 * np.pi * np.cumsum(f0) / SR
    src = sum(np.sin(ph * h) / h ** .8 for h in range(1, 26))
    a = band(src, 320, 760); b = band(src, 950, 1500); c = band(src, 1900, 2700); w1 = slow(n, 6.5); w2 = slow(n, 5.2)
    syl = np.clip(slow(n, 9.5) * 1.7 - .45, 0, 1) * (slow(n, 1.1) > .28)
    syl = np.convolve(syl, np.hanning(900) / np.hanning(900).sum(), 'same')
    v = (a * (.4 + w1) + b * (.2 + w2) + c * .35 * (1 - w1)) * syl
    x = band(v / np.abs(v).max() * .6 + hiss * (.6 + .4 * slow(n, 7)), 260, 3600)
    return loopable(norm(x, .6), .4)

def save(name, x, vars_=0):
    x = np.clip(x, -1, 1); fade = min(200, len(x) // 8)
    if not name.startswith("loop_"): x[-fade:] *= np.linspace(1, 0, fade)
    path = os.path.join(OUT, name + ".wav") if name.startswith("loop_") else os.path.join(OUT, "%s_%d.wav" % (name, vars_))
    with wave.open(path, "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((x * 32767).astype("<i2").tobytes())

index = json.load(open(os.path.join(OUT, "index.json")))
def reg(name, makers, vol, dist, jitter):
    for i, m in enumerate(makers): save(name, m, i)
    index[name] = {"vars": len(makers), "vol": vol, "maxDist": dist, "jitter": jitter}
reg("flush", [flush()], .7, 18, .03)
reg("switch", [switch(0), switch(1)], .5, 10, .04)
reg("knock", [knock(0), knock(1), knock(2)], .8, 26, .04)
reg("lock_click", [lock()], .6, 12, .05)
reg("curtain", [curtain(0), curtain(1)], .5, 14, .05)
reg("paper", [paper(0), paper(1)], .5, 8, .05)
save("loop_tap", tap()); save("loop_tv", tv())
json.dump(index, open(os.path.join(OUT, "index.json"), "w"))
print("ok")
