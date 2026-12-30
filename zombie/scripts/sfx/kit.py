"""What the sound scripts here share: shaped noise, ringing modes, and writing a wav into godot/assets/sfx with its
entry in index.json (done() writes the index)."""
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
def done(): json.dump(index, open(os.path.join(OUT, "index.json"), "w"))
