#!/usr/bin/env python3
"""The game's sound effects, cut and layered from real recordings.

    python3 recorded.py <packs dir> [name ...]        writes zombie/godot/assets/sfx/*.wav and index.json

<packs dir> holds four npm packages, each unpacked in its own folder (npm pack <name>; tar xzf):
    G  game-sound-effects@0.2.6            CC0 (Kenney, OpenGameArt authors, Freesound through FSD50K)
    M  com.mavrodiev.asset-library@1.4.0   the CC0 recordings from Freesound listed in its notices
    E  @storytype/sounds-earshot@1.6.1     MIT, Leon Lin
    N  @nice2dev/assets-audio@1.1.0        CC0 and public domain
What was taken from where is in zombie/godot/assets/CREDITS.md. Needs numpy, scipy and ffmpeg.
"""
import json, os, subprocess, sys
import numpy as np
from concurrent.futures import ThreadPoolExecutor
from functools import lru_cache
from scipy import signal
from scipy.io import wavfile

SR = 44100
ROOT = sys.argv[1] if len(sys.argv) > 1 else "."
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../godot/assets/sfx")
WHERE = {
    "G": "game-sound-effects/x/package/public/sounds/%s.mp3",
    "E": "_storytype_sounds-earshot/x/package/files/%s.mp3",
    "N": "_nice2dev_assets-audio/x/package/files/sfx/%s.mp3",
    "M": "com.mavrodiev.asset-library/x/package/Sounds/%s.ogg",
}

USED = {k: set() for k in WHERE}

# ------------------------------------------------------------------ tools
@lru_cache(maxsize=None)
def _read(code, ch):
    k, n = code.split(":", 1)
    if k == "G" and "/" not in n: n = "opengameart/" + n
    USED[k].add(n)
    path = os.path.join(ROOT, WHERE[k] % n)
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", path, "-f", "f32le", "-ac", str(ch), "-ar", str(SR), "-"], capture_output=True)
    x = np.frombuffer(raw.stdout, np.float32).astype(np.float64)
    if not len(x): raise SystemExit("nothing in " + path + raw.stderr.decode())
    return x.reshape(-1, 2) if ch == 2 else x

def S(code, a=0.0, b=None, trim=True):
    """a recording, or the part of it from a to b seconds; silence cut from its front; peak 1"""
    x = _read(code, 1)[int(a * SR): None if b is None else int(b * SR)].copy()
    x -= x.mean()
    x /= max(np.abs(x).max(), 1e-6)
    if trim:
        on = np.nonzero(np.abs(x) > 0.03)[0]
        if len(on): x = x[max(0, on[0] - 60):]
    if b is not None: x = fade(x, 0.0, min(0.04, len(x) / SR * 0.25))
    return x

def hush(x, a, b, k=0.35):                        # hold down an echo that is part of the recording
    e = np.ones(len(x)); e[int(a * SR):int(b * SR)] = k; m = 441; return x * np.convolve(np.pad(e, m, mode="edge"), np.ones(m) / m, "same")[m:-m]

def fade(x, i=0.002, o=0.02):
    x = x.copy(); a = int(i * SR); b = int(o * SR)
    if a > 0: a = min(a, len(x)); x[:a] *= np.linspace(0, 1, a)
    if b > 0: b = min(b, len(x)); x[-b:] *= np.cos(np.linspace(0, np.pi / 2, b)) ** 2
    return x

def die(x, t):                                    # let it ring out over t seconds
    return x * np.exp(-np.arange(len(x)) / SR / t)

def cut(x, t): return fade(x[:int(t * SR)], 0.0, min(0.08, t * 0.35))

def pit(x, r):                                    # play it r times faster
    n = max(8, int(len(x) / r)); return np.interp(np.arange(n) * r, np.arange(len(x)), x)

def bend(x, r0, r1):                              # speed runs from r0 to r1 over the sound
    p = [0.0]; n = len(x)
    rate = np.linspace(r0, r1, int(n / ((r0 + r1) / 2)) + 1); pos = np.cumsum(rate); pos = pos[pos < n - 1]
    return np.interp(pos, np.arange(n), x)

def _f(x, kind, f, o=2): return signal.sosfiltfilt(signal.butter(o, f, kind, fs=SR, output="sos"), x, axis=0)
def lp(x, f, o=2): return _f(x, "lowpass", f, o)
def hp(x, f, o=2): return _f(x, "highpass", f, o)

def bell(x, f, db, q=0.9):                        # lift or cut round one frequency
    A = 10 ** (db / 40); w = 2 * np.pi * f / SR; al = np.sin(w) / (2 * q)
    b = [1 + al * A, -2 * np.cos(w), 1 - al * A]; a = [1 + al / A, -2 * np.cos(w), 1 - al / A]
    return signal.lfilter(np.array(b) / a[0], np.array(a) / a[0], x, axis=0)

def drive(x, k): return np.tanh(x * k) / np.tanh(k)
def g(db): return 10 ** (db / 20)

def mix(*parts):
    """parts: (sound, gain in dB[, starts at seconds])"""
    n = max(len(p[0]) + int((p[2] if len(p) > 2 else 0) * SR) for p in parts); o = np.zeros(n)
    for p in parts:
        a = int((p[2] if len(p) > 2 else 0) * SR); o[a:a + len(p[0])] += p[0] * g(p[1])
    return o

def onset(x):                                     # from the instant the blow lands
    h = 44; e = np.abs(x[:len(x) // h * h]).reshape(-1, h).max(1); i = int(np.nonzero(e > e.max() * 0.7)[0][0]) * h
    return fade(x[max(0, i - 90):], 0.0012, 0.0)

def blow(*parts): return mix(*[(onset(p[0]),) + tuple(p[1:]) for p in parts])   # layers that all land together

def seq(*parts):                                  # (sound, dB, gap before in seconds), one after another
    t = 0.0; q = []
    for s, db, gap in parts: t += gap; q.append((s, db, t))
    return mix(*q)

def hits(code, gap=0.12, thr=0.12, longest=1.2, pre=0.004):
    """every separate knock, step or bark in a recording"""
    x = _read(code, 1); x = hp(x - x.mean(), 40); x = x / np.abs(x).max()
    h = int(0.004 * SR); e = np.abs(x[:len(x) // h * h]).reshape(-1, h).max(1)
    out = []; last = -9e9
    for i in range(2, len(e)):
        if e[i] > thr and e[i] > 2.2 * max(e[max(0, i - 6):i - 1].mean(), 0.004) and (i - last) * h > gap * SR:
            out.append(i * h); last = i
    r = []
    for k, a in enumerate(out):
        b = min(out[k + 1] if k + 1 < len(out) else len(x), a + int(longest * SR))
        y = x[max(0, a - int(pre * SR)):b]; pk = np.abs(y).max()
        env = np.abs(y[:len(y) // h * h]).reshape(-1, h).max(1); live = np.nonzero(env > pk * 0.012)[0]
        if len(live): y = y[:(live[-1] + 1) * h]
        if len(y) > 0.03 * SR: r.append(fade(y / pk, 0.001, min(0.03, len(y) / SR * 0.3)))
    return r

_rng = np.random.RandomState(7)
def pick(l, n):                                   # n of them, the strongest starts, evenly spread
    if len(l) <= n: return l
    return [l[int(i)] for i in np.linspace(0, len(l) - 1, n)]

def answer(x, t, bright, seed):
    """the open valley's answer to a sound, at its own peak: one smooth tail, the high end gone first (a few separate echoes make a shot bounce like a ball)"""
    r = np.random.default_rng(seed); n = int(t * SR); u = np.arange(n) / SR; h = np.zeros(n)
    for a, b, k in ((90, 500, 1.0), (500, 1600, 1.7), (1600, bright, 3.0)):
        if b > a: z = hp(lp(r.standard_normal(n), b), a); h += z / (np.sqrt((z ** 2).mean()) + 1e-9) * np.exp(-u * 6.9 / t * k) / k
    w = signal.fftconvolve(x, h * np.clip(u / 0.012, 0, 1)); return w * np.abs(x).max() / (np.abs(w).max() + 1e-9)

def air(x, t=2.2, db=-20, bright=4000, seed=1):   # the same sound, out in the open
    w = answer(x, t, bright, seed) * g(db); w[:len(x)] += x; return w

def far(x, bright=900, t=2.4, seed=3):            # heard from the other side of the valley
    y = lp(x, bright, 2); y /= np.abs(y).max(); return mix((y, -5), (answer(y, t, max(bright, 1700), seed), -9))

def loop(x, t, over=0.6):
    """about t seconds that join their own beginning without a seam: equal blend, at the length where the ends agree"""
    n = int(t * SR); o = int(over * SR); sl = min(int(0.06 * SR), n // 8)
    k = np.linspace(0, 1, o); k = k[:, None] if x.ndim == 2 else k
    while len(x) < n + o + sl:                    # too short: lay it end over end first
        m = min(o, len(x) // 3); q = np.linspace(0, 1, m); q = q[:, None] if x.ndim == 2 else q; d = best(x, len(x) - m, m, min(sl, len(x) // 8))
        x = np.concatenate([x[:d], x[d:d + m] * np.cos(q * np.pi / 2) + x[:m][:len(x) - d] * np.sin(q * np.pi / 2) if d + m <= len(x) else x[d:], x[m:]])
    n = best(x, n, o, sl); u, v = x[:o], x[n:n + o]; c = float((u * v).sum() / np.sqrt((u ** 2).sum() * (v ** 2).sum() + 1e-12))
    a = x[:n].copy(); h = np.sqrt(k ** 2 + (1 - k) ** 2 + 2 * k * (1 - k) * max(-0.5, min(1, c)))   # keep the level through the blend
    a[:o] = (u * k + v * (1 - k)) / h
    return a

def best(x, n, o, sl):                            # the join near n where the waves line up
    m = x if x.ndim == 1 else x.mean(1); u = m[:min(o, 8820)]; hi = min(n + sl, len(m) - len(u)); lo = max(0, hi - 2 * sl)
    if hi <= lo: return n
    v = m[lo:hi + len(u)]; c = signal.fftconvolve(v, u[::-1], "valid"); e = np.cumsum(np.concatenate([[0], v ** 2])); e = e[len(u):] - e[:-len(u)]
    return lo + int(np.argmax(c / np.sqrt(e + 1e-9)))

def lay(*parts):                                  # layers of a loop: the short ones go round
    n = max(len(p[0]) for p in parts); o = np.zeros(n)
    for x, db in parts:
        if len(x) < n: x = loop(x, len(x) / SR * 0.85, len(x) / SR * 0.1); x = np.tile(x, n // len(x) + 1)[:n]
        o += x * g(db)
    return o

def even(x, win=0.4, amount=0.8):                 # flatten a loop's swells, so nobody hears it come round
    m = x if x.ndim == 1 else x.mean(1); w = int(win * SR)
    e = np.sqrt(signal.fftconvolve(np.pad(m ** 2, w, mode="reflect"), np.ones(w) / w, "same")[w:-w].clip(1e-9))
    k = (np.median(e) / e) ** amount; k = k.clip(0.2, 5.0); return x * (k if x.ndim == 1 else k[:, None])

# how loud the ear finds it: K-weighted level of the loudest 90 ms (or of the whole, for a loop)
_sh = signal.butter(1, 1500, "highpass", fs=SR, output="sos"); _hp = signal.butter(2, 60, "highpass", fs=SR, output="sos")
def ear(x, win=0.09):
    m = x if x.ndim == 1 else x.mean(1); y = signal.sosfilt(_hp, m); y = y + 0.58 * signal.sosfilt(_sh, y); w = int(win * SR)
    if win <= 0 or len(y) <= w: return 10 * np.log10((y ** 2).sum() / max(len(y), int(0.09 * SR)) + 1e-12)
    c = np.cumsum(np.concatenate([[0], y ** 2])); return 10 * np.log10((c[w:] - c[:-w]).max() / w + 1e-12)

def level(x, want, steady=False, top=0.8):
    """bring it to a loudness; peaks that would clip are rounded off, not cut"""
    for _ in range(4):
        x = x * g(want - ear(x, 0 if steady else 0.09))
        over = np.abs(x) > top
        if not over.any(): break
        x = np.where(over, np.sign(x) * (top + 0.18 * np.tanh((np.abs(x) - top) / 0.18)), x)
    return x.clip(-0.98, 0.98)

# ------------------------------------------------------------------ the sounds:  name -> (loudness, jitter, [variants])
R = {}
def snd(name, loud=-15, jitter=0.04):
    def deco(fn): R[name] = (loud, jitter, fn); return fn
    return deco

I = "G:impact-sounds/impact%s_%03d"
FS = "G:freesound/"
def kit(kind, n=5): return [S(I % (kind, i)) for i in range(n)]

# ---- guns: the crack, the body behind it, the valley's answer, and brass on the ground
def brass(k):
    h = hits(FS + "casing-%d" % (1 + k % 2), 0.05, 0.10, 0.25); h = [hp(x, 1800) for x in h[:4]]
    return seq(*[(x, -4 * i, 0.0 if i == 0 else 0.13 / (1 + i * 0.5)) for i, x in enumerate(h[:3])])

@snd("gunshot_pistol", -8, 0.03)
def _():
    a = hits("G:gunshot-1", 0.5, 0.3, 0.8)[:3]; w = S("E:whip-crack"); b = S("E:shot-pistol"); r = S("E:gunshot-rifle", 0.28); n = S("E:explosion-near")
    v = [(a[0], 1.0), (a[1], 1.0), (a[2], 1.0), (a[0], 1.07), (a[1], 0.95)]
    return [mix((air(blow((drive(bell(pit(c, p), 2800, 3), 1.8), 0), (cut(pit(w, 0.96 + 0.04 * i), 0.11), -9), (cut(b, 0.2), -5), (cut(hush(pit(r, 1.15 * p), 0.15, 0.24), 0.6), -9), (cut(pit(n, 1.25), 0.5), -10)), 2.2, -20, 5000, 10 + i), 0), (brass(i), -31, 0.52 + 0.05 * i)) for i, (c, p) in enumerate(v)]

@snd("gunshot_rifle", -7, 0.03)
def _():
    r = S("E:gunshot-rifle", 0.28); a = hits("G:gunshot-1", 0.5, 0.3, 1.2)[:3]; w = S("E:shot-heavy"); e = S("E:explosion-chip"); k = S("E:whip-crack")
    return [mix((air(blow((drive(hush(pit(r, q), 0.17 / q, 0.27 / q), 1.8), 0), (pit(a[i % 3], 0.9 + 0.04 * i), -3), (cut(e, 0.4), -9), (cut(k, 0.11), -8), (cut(w, 0.35), -6)), 2.8, -19, 5000, 20 + i), 0), (brass(i + 1), -32, 0.62)) for i, q in enumerate((0.92, 0.97, 1.02, 0.88, 0.94))]

@snd("gunshot_shotgun", -6.5, 0.03)
def _():
    n = S("E:explosion-near"); a = hits("G:gunshot-1", 0.5, 0.3, 1.2); w = S("E:shot-heavy"); f = S("G:freesound/firework-4", 0, 1.2)
    return [air(mix((drive(pit(c, 0.8), 1.8), -1), (cut(pit(n, 0.92 + 0.06 * i), 0.9), -1), (cut(pit(w, 0.85), 0.5), -4), (cut(f, 0.5), -8)), 2.6, -19, 4500, 30 + i) for i, c in enumerate(pick(a, 4))]

@snd("turret_fire", -11, 0.05)
def _():
    w = S("E:shot-heavy"); a = hits("G:gunshot-1", 0.5, 0.3, 0.5)[:3]; k = S("E:whip-crack"); r = S("E:gunshot-rifle", 0.28)
    return [air(blow((drive(cut(pit(a[i % 3], 1.1), 0.35), 1.6), 0), (cut(pit(k, 1.1), 0.09), -7), (cut(pit(w, 1.2), 0.25), -6), (cut(hush(pit(r, 1.25), 0.13, 0.22), 0.45), -5)), 1.6, -22, 5000, 40 + i) for i in range(5)]

@snd("reload", -17, 0.03)
def _():
    a = S("G:reload-1"); b = S("G:reload-2", 0.0, 0.35); c = S("G:reload-2", 0.86, 1.34); d = S("E:gun-reload", 0.14); e = S("G:reload-4"); cl = S("G:rpg-audio/cloth1")
    return [mix((d, 0), (cl, -14, 0.1), (c, -4, 0.62)), mix((b, -3), (cl, -14, 0.1), (e, -6, 0.3), (c, 0, 0.62)), mix((a, 0), (cl, -13, 0.25), (c, -1, 0.6))]

@snd("empty_click", -22, 0.04)
def _():
    h = hits("G:reload-3", 0.03, 0.2, 0.1); return h[:2] + [cut(S("E:toggle-latch"), 0.12)]

@snd("explosion", -6, 0.04)
def _():
    big, huge, near, far_ = S("E:explosion-big"), S("E:explosion-huge"), S("E:explosion-near"), S("E:explosion-far"); d = debris()
    return [mix((air(mix((near, 0), (pit(huge, p), 0), (big, -3)), 4.0, -16, 3000, 50 + i), 0), (d, -17, 0.45)) for i, p in enumerate((1.0, 0.86, 1.12))]

def debris(): return S("M:" + find("Rubble-Debris-Crash"))

@lru_cache(maxsize=None)
def find(name):
    base = os.path.join(ROOT, "com.mavrodiev.asset-library/x/package/Sounds")
    for d, _d, fs in os.walk(base):
        if name + ".ogg" in fs: return os.path.relpath(os.path.join(d, name), base)
    raise SystemExit("no " + name)
def M(name, a=0.0, b=None, trim=True): return S("M:" + find(name), a, b, trim)

# ---- the dead. Real throats, slowed; a wet rattle under some of them
def wet(t, db_in=0.0):
    x = S("E:drain-gurgle", 0.6, 0.6 + t + 0.2); return fade(lp(hp(pit(x, 0.8), 90), 1500), 0.15, 0.3)[:int(t * SR)]
def throat(x, r, body=3.0): return fade(bell(bell(hp(pit(x, r), 65), 260, body), 1100, 2), 0.02, 0.12)
def snore(): return S("E:snore-person", 0.0, 1.25)

@snd("zombie_groan", -17, 0.07)
def _():
    z = {i: S("G:zombie-%d" % i) for i in range(1, 6)}; ga = S("E:gasp-breath"); T = lambda i, a, b: throat(bend(z[i], a, b), 1.0)
    return [throat(z[1], 0.78), throat(z[3], 0.62), throat(z[5], 0.74), T(4, 0.95, 0.74), mix((T(5, 0.68, 0.8), 0), (throat(snore(), 0.8), -9, 0.1)), mix((throat(z[1], 0.7), 0), (wet(1.8), -15)),
        T(3, 0.92, 0.66), mix((throat(ga, 0.62), -3), (throat(z[3], 0.74), 0, 0.3)), mix((throat(z[1], 0.88), -4), (T(5, 0.8, 0.66), 0, 0.5))]

@snd("zombie_alert", -12.5, 0.06)
def _():
    z = {i: S("G:zombie-%d" % i) for i in range(1, 6)}; ro = {i: S("G:roar-%d" % i) for i in range(4, 6)}; sc = S("E:scream-person"); ga = S("E:gasp-breath"); T = lambda i, a, b: throat(bend(z[i], a, b), 1.0)
    return [mix((T(4, 0.75, 0.95), 0), (throat(ro[4], 0.9), -4)), mix((T(5, 0.72, 1.05), 0), (throat(ro[5], 0.95), -7)), mix((T(3, 0.75, 1.08), 0), (throat(ga, 0.66), -3)),
        mix((throat(z[4], 0.84), 0), (cut(drive(throat(pit(sc, 0.62), 1.0), 1.5), 1.2), -12), (T(5, 0.8, 0.95), -4)), mix((throat(ro[5], 0.95), 0), (throat(z[5], 0.8), -1, 0.08)), mix((T(4, 0.88, 1.1), 0), (T(3, 0.8, 1.0), -3, 0.06))]

@snd("zombie_attack", -12, 0.07)
def _():
    z = {i: S("G:zombie-%d" % i) for i in range(1, 6)}; ro = {i: S("G:roar-%d" % i) for i in range(4, 6)}; sn = S(FS + "pig-2", 0.0, 0.7)
    return [cut(x, 0.8) for x in (mix((throat(z[4], 1.02), 0), (throat(ro[5], 1.1), -4)), mix((throat(z[5], 1.05), 0), (throat(sn, 0.62), -7)), mix((throat(z[4], 1.12), 0), (throat(z[3], 1.1), -4)),
        mix((throat(z[5], 0.9), 0), (throat(ro[5], 1.0), -8)), mix((throat(z[3], 1.0), 0), (throat(ro[4], 1.15), -5)))]

@snd("zombie_death", -14, 0.05)
def _():
    z = {i: S("G:zombie-%d" % i) for i in range(1, 6)}
    return [mix((throat(bend(z[5], 0.92, 0.58), 1.0), 0), (wet(1.2), -13, 0.4)), mix((throat(bend(z[3], 0.9, 0.52), 1.0), 0), (wet(1.3), -12, 0.5)),
        mix((throat(bend(z[4], 0.95, 0.55), 1.0), 0), (throat(snore(), 0.6), -10, 0.5)), mix((throat(bend(z[1], 1.0, 0.55), 1.0), 0), (wet(1.4), -13, 0.6))]

def slam_door(i):
    d = [S("E:door-slam"), S("E:slam-door"), S("E:land-wood"), S("E:thump-door"), S("E:door-shut", 0.95)][i % 5]
    return d

@snd("zombie_bang", -11.5, 0.06)
def _():
    w = kit("Wood_heavy"); pl = kit("Plank_medium"); lt = [S("G:rpg-audio/metalLatch"), S("E:lock-latch")]
    return [mix((pit(slam_door(i), 0.82), 0), (pit(w[i], 0.8), -4), (pit(pl[i], 0.75), -8, 0.012), (lt[i % 2], -16, 0.05), (lt[(i + 1) % 2], -21, 0.12)) for i in range(5)]

# ---- blows
def splat(i): return S("G:squish-%d" % (1 + i % 5))
@snd("hit_flesh", -13, 0.07)
def _():
    pu = kit("Punch_medium") + kit("Punch_heavy"); b = S("E:punch-body"); h = pit(b, 0.86)
    return [mix((cut(pu[i], 0.35), 0), (b if i % 2 else h, -3), (cut(pit(splat(i), 0.9), 0.28), -11, 0.012), (cut(S(I % ("Soft_medium", i % 5)), 0.2), -7)) for i in range(6)]

@snd("headshot", -12, 0.05)
def _():
    pu = kit("Punch_heavy"); k = hits("E:knuckles-crack", 0.05, 0.2, 0.15)
    return [mix((cut(pu[i], 0.4), 0), (k[(i * 2) % len(k)], -4, 0.008), (pit(splat(i), 0.72), -6, 0.02), (cut(S("E:egg-crack"), 0.25), -12, 0.015)) for i in range(4)]

@snd("bone_crack", -14, 0.08)
def _():
    k = hits("E:knuckles-crack", 0.05, 0.2, 0.15); t = hits("E:twigs-snap", 0.05, 0.2, 0.15)
    return [mix((pit(k[i % len(k)], 0.72), 0), (pit(t[i % len(t)], 0.7), -4, 0.018), (pit(k[(i + 3) % len(k)], 0.85), -5, 0.05), (cut(splat(i), 0.2), -16, 0.02)) for i in range(4)]

@snd("squelch", -17, 0.06)
def _(): return [pit(splat(i), 0.7) for i in (0, 1, 2, 4)]

@snd("hit_wood", -13, 0.07)
def _():
    a, b, c = kit("Plank_medium"), kit("Wood_heavy"), kit("Wood_medium"); h = S("E:door-knock", 0, 0.2)
    return [mix((a[i], 0), (b[i], -2), (c[i], -7), (h, -7)) for i in range(5)]

@snd("hit_metal", -14, 0.05)
def _():
    a, b = kit("Metal_heavy"), kit("Plate_heavy"); an = S("E:anvil-strike"); hm = [S("N:foley/hit-helmet-%d" % i) for i in range(1, 6)]
    return [mix((a[i], 0), (cut(pit(an, 0.8 + 0.06 * i), 0.8), -5), (b[i], -3), (hm[i], -7)) for i in range(5)]

@snd("chop", -12.5, 0.06)
def _():
    c = [S("G:wood_chop-1", 0, 0.32)] + [S("G:wood_chop-%d" % i) for i in range(2, 6)]; w = kit("Wood_heavy"); cr = hits("E:twigs-snap", 0.05, 0.2, 0.12)
    return [mix((pit(c[i], 0.85), 0), (pit(w[i], 0.85), -2), (cr[i % len(cr)], -13, 0.02), (S("E:knife-chop"), -10)) for i in range(5)]

@snd("mine_hit", -13, 0.06)
def _():
    a = kit("Mining"); r = [S("N:foley/rock-hit-%d" % (1 + i % 2)) for i in range(5)]; st = [S("N:foley/stone-hit-%d" % (1 + i)) for i in range(5)]
    return [mix((cut(a[i], 0.7), 0), (r[i], -4), (st[i], -8, 0.06), (S("E:step-pebbles"), -17, 0.12)) for i in range(5)]

@snd("dig", -16, 0.07)
def _():
    d = S("G:dig-1", 0, 0.45); gr = S("E:step-pebbles"); m = S("E:step-mud"); sg = [S("N:foley/stone-drag-%d" % i) for i in range(1, 5)]
    return [mix((pit(d, 0.8 + 0.06 * i), 0), (cut(pit(sg[i], 1.1), 0.4), -9, 0.03), (pit(gr, 0.8), -6, 0.4), (pit(m, 0.8), -9, 0.46)) for i in range(4)]

@snd("wood_break", -11.5, 0.06)
def _():
    t = S("E:tree-fall", 1.55, 2.9); c = cut(M("Wood-Crack"), 1.0); p = kit("Plank_medium"); sl = [S("G:ground_slam-2"), S("G:ground_slam-5"), S("G:ground_slam-4")]
    return [mix((pit(c, 0.95 + 0.07 * i), 0), (cut(pit(t, 1.15 + 0.1 * i), 0.8), -5), (p[i], -4), (p[i + 1], -9, 0.17), (sl[i % 3], -7)) for i in range(4)]

@snd("glass_break", -12, 0.05)
def _():
    a, d = S("E:glass-break"), S("E:plate-break"); c = M("Glass-Break-Bottle"); g = [S("G:ground_slam-%d" % i) for i in (2, 4, 5)]
    return [blow((g[1], 0), (a, -3)), blow((g[0], 0), (d, -3)), blow((g[2], 0), (a, -4), (cut(c, 1.6), -9)), blow((pit(g[1], 0.9), 0), (pit(d, 1.12), -2)), blow((pit(g[0], 1.08), 0), (pit(a, 0.9), -3))]

@snd("splash", -16, 0.06)
def _(): return [mix((S("G:splash-1"), 0), (cut(S("E:splash-plunge"), 0.7), -3)), mix((cut(S("G:splash-3"), 1.1), 0), (S("G:splash-4"), -5)), cut(S("E:splash-plunge"), 0.7), mix((S("G:splash-4"), -2), (cut(S("E:water-plop"), 0.9), 0))]

def crest(x, at):                                  # its loudest moment exactly `at` seconds in: the game plays it to land with the blow
    n = int(0.02 * SR); e = np.convolve(x * x, np.ones(n) / n, "same"); k = int(e.argmax()) - int(at * SR)
    return fade(x[k:], min(0.03, at * 0.4), 0.06) if k >= 0 else np.concatenate([np.zeros(-k), x])
@snd("swing", -19, 0.08)
def _():
    return [crest(x, 0.07) for x in [cut(pit(S("E:" + n), r), 0.42) for n, r in (("whoosh-fast", 1.0), ("whoosh-stick", 1.0), ("whoosh-fast", 0.88), ("whoosh-sweep", 0.95), ("whoosh-stick", 0.88), ("send-swoosh", 0.85))] + [S("N:weapons/arrow-whoosh"), pit(S("N:weapons/arrow-whoosh"), 0.88)]]
@snd("swing_heavy", -16.5, 0.07)
def _(): return [crest(x, 0.16) for x in [cut(S("E:whoosh-heavy"), 0.8), cut(pit(S("E:whoosh-fast"), 0.7), 0.6), cut(pit(S("E:whoosh-heavy"), 0.86), 0.9), blow((pit(S("E:whoosh-sweep"), 0.72), 0), (cut(S("E:whoosh-heavy"), 0.6), -6))]]

# ---- feet
def boards(): return pick([x for x in hits("M:" + find("Footsteps-Floorboards"), 0.25, 0.14, 0.42) if len(x) > 0.1 * SR], 10)
@snd("footstep_wood", -17, 0.06)
def _(): return [fade(hp(x, 70), 0.001, 0.2) for x in boards()]
@snd("footstep_road", -18, 0.06)
def _():                                          # a boot on board under a boot in a concrete corridor: heel, toe and room
    f = boards(); c = pick([x for x in hits("M:" + find("Footsteps-Concrete-Corridor"), 0.25, 0.14, 0.5) if len(x) > 0.1 * SR], 10); a, b = S("E:step-concrete"), S("E:step-tile"); t = [S("N:footsteps/boots-%d" % i) for i in (8, 7, 6, 10)]
    return [hp(x, 80) for x in [blow((f[i], 0), (c[i], -2)) for i in range(8)] + [blow((cut(pit(a if i % 2 == 0 else b, 0.94 + 0.04 * i), 0.5), 0), (t[i], -7)) for i in range(4)]]
def kit_steps(k): return [S("G:impact-sounds/footstep_%s_%03d" % (k, i)) for i in range(5)]
@snd("footstep_grass", -20, 0.07)
def _():
    k = kit_steps("grass"); lv = S("E:step-lawn")
    return [mix((pit(k[i % 5], 0.92 + 0.022 * i), 0), (cut(pit(lv, 0.92 + 0.022 * i), 0.25), -6 - (i % 3))) for i in range(10)]
@snd("footstep_metal", -17, 0.06)
def _():
    f = boards(); return [blow((f[i], 0), (pit(S(I % ("Plate_light", i % 5)), 0.78 + 0.02 * i), -8)) for i in range(8)]

# ---- bodies
@snd("player_hurt", -15, 0.05)
def _():
    z4, z5 = S("G:zombie-4"), S("G:zombie-5"); ga = S("E:gasp-breath"); b2 = S("G:breath-2")
    return [cut(mix((hp(pit(z4, 1.42), 120), 0), (b2, -8)), 0.42), cut(mix((hp(pit(z5, 1.35), 120), 0), (S("G:breath-1"), -7)), 0.42), cut(hp(pit(S("G:roar-5"), 1.5), 120), 0.4), cut(mix((pit(ga, 0.85), 0), (hp(pit(z4, 1.55), 140), -4)), 0.5)]
@snd("player_death", -14, 0.0)
def _():
    f = S("E:person-fall"); z = S("G:zombie-5"); bd = M("Thud-Heavy-Dirt")
    return [mix((hp(bend(z, 1.3, 0.85), 110), 0), (f, -4, 0.35), (bd, -4, 0.95)), mix((hp(bend(S("G:zombie-3"), 1.35, 0.8), 110), 0), (cut(S("E:sigh-person", 0.1), 1.6), -10, 0.5), (bd, -3, 1.05))]
@snd("breath", -21, 0.05)
def _():
    x = _read("E:breath-pant", 1); return [fade(pit(S("E:breath-pant", a, a + 0.95), 0.9), 0.05, 0.15) for a in (0.0, 1.35, 2.75, 4.15)]
@snd("heartbeat", -15, 0.0)
def _():
    h = hits("E:heart-beat", 0.5, 0.25, 0.7); return [lp(h[min(1, len(h) - 1)], 900)]
@snd("cough", -15, 0.04)
def _(): return [S("E:cough-person", 0, 0.98), S("E:cough-person", 0.85, 1.95), pit(S("E:cough-person", 0.0, 1.45), 1.1)]
@snd("sneeze", -14, 0.03)
def _(): return [S("E:sneeze-person"), pit(S("E:sneeze-person"), 0.88)]
@snd("eat", -19, 0.05)
def _(): return [mix((S("E:apple-bite"), 0), (S("G:eat-3"), -5, 0.45)), S("G:eat-2"), S("G:eat-3"), S("G:eat-4"), S("G:eat-5")]
@snd("drink", -20, 0.04)
def _():
    d = [S("G:drink-%d" % i) for i in (2, 4)]; p = S("G:drink-5")
    return [seq((pit(d[0], 0.95), 0, 0), (d[1], -1, 0.48), (pit(d[0], 1.03), -2, 0.45)), seq((d[1], 0, 0), (pit(d[0], 0.9), -1, 0.5), (d[1], -2, 0.5)), seq((d[0], 0, 0), (p, -4, 0.2), (d[1], -1, 0.3))]
@snd("bandage", -20, 0.04)
def _():
    a, b = S("E:cloth-tear"), S("E:paper-rip"); c = [S("G:rpg-audio/cloth%d" % i) for i in (1, 3)]; v = S("E:velcro-rip")
    return [mix((a, 0), (cut(b, 0.6), -11), (c[0], -4, 0.75)), mix((cut(pit(v, 0.9), 0.8), -3), (S("E:cloth-rustle"), 0, 0.3), (c[1], -3, 0.85)), mix((S("E:cloth-rustle"), 0), (a, -3, 0.35), (c[0], -5, 1.0))]
@snd("sleep", -23, 0.0)
def _(): return [mix((S("E:cloth-rustle"), -4), (S("E:sofa-sit"), -3, 0.3), (fade(pit(S("E:sigh-person", 0.1, 2.3), 0.9), 0.1, 0.8), -5, 1.0))]

# ---- doors and rooms
@snd("door_open", -16, 0.04)
def _():
    l = [S("E:lock-latch"), S("G:rpg-audio/metalLatch")]; a, b = S("N:doors/open-1"), S("N:doors/open-2"); c = S("E:door-creak", 0.05, 1.45); o = S("E:door-opening", 0.0, 1.5); w = M("Door-Wood-Open-Close", 0, 2.0)
    return [mix((l[0], -4), (a, 0, 0.06)), mix((l[1], -5), (b, 0, 0.06)), mix((l[0], -5), (pit(c, 1.1), -9, 0.08), (a, -2, 0.05)), o, mix((w, 0), (l[1], -8))]
@snd("door_close", -14, 0.04)
def _(): return [mix((S("N:doors/close-3"), 0), (S("E:door-knock", 0, 0.25), -4), (S("E:lock-latch"), -11, 0.24)), S("E:door-shut", 0.66), mix((S("N:doors/close-1"), 0), (S("E:thump-door"), -5, 0.03)), mix((S("N:doors/close-4"), 0), (S("E:thump-door"), -6, 0.05)), pit(S("E:door-slam"), 1.05)]
@snd("lock_click", -19, 0.03)
def _(): return [S("E:lock-key"), mix((S("E:lock-latch"), 0), (S("G:unlock-3"), -4, 0.05))]
@snd("knock", -15, 0.03)
def _(): return [S("E:door-knock"), pit(S("E:door-knock"), 0.9), seq((S("E:knock-table"), 0, 0), (S("E:knock-table"), -1, 0.22), (pit(S("E:knock-table"), 0.97), 0, 0.2))]
@snd("switch", -21, 0.03)
def _(): return [S("E:switch-wall", 0, 0.4), S("E:switch-light"), S("E:switch-lamp", 0, 0.35)]
@snd("curtain", -19, 0.03)
def _(): return [cut(S("E:curtain-draw"), 1.3), cut(pit(S("E:curtain-draw"), 1.15), 1.1)]
@snd("paper", -20, 0.05)
def _(): return [S("E:page-turn"), S("G:page_turn-1"), S("G:page_turn-2"), S("G:page_turn-5")]
@snd("flush", -18, 0.0)
def _(): return [S("G:toilet_flush-2")]
@snd("zipper", -20, 0.05)
def _(): return [S("E:zipper-jacket"), pit(S("E:zipper-jacket"), 1.18), S("G:zipper-1", 1.1, 1.6)]
@snd("search", -20, 0.06)
def _():
    c = [S("G:rpg-audio/cloth%d" % i) for i in range(1, 5)]; b = S("E:crisp_packet-rustle"); d = S("E:drawer-wood"); k = S("E:drop-sack"); mt = S("G:rpg-audio/beltHandle1"); lt = S("E:leather-grab")
    return [mix((c[0], 0), (cut(b, 0.5), -10, 0.1), (c[1], -2, 0.42), (mt, -14, 0.5)), mix((lt, 0), (c[2], -1, 0.3), (k, -6, 0.7), (mt, -13, 0.25)), mix((cut(d, 0.9), -1), (c[3], -4, 0.35)), mix((cut(S("E:crisp_packet-rustle", 1.0), 0.8), -6), (c[1], 0, 0.12), (lt, -3, 0.5)), mix((S("E:cloth-rustle"), 0), (S("E:can-drop", 0, 0.25), -15, 0.4))]
@snd("pickup", -20, 0.06)
def _(): return [mix((S("E:leather-grab"), 0), (S("G:rpg-audio/cloth2"), -5, 0.02)), S("G:rpg-audio/handleSmallLeather"), S("G:rpg-audio/cloth4"), S("G:rpg-audio/handleSmallLeather2"), S("G:rpg-audio/cloth1", 0, 0.35)]
@snd("drop", -18, 0.06)
def _(): return [S("E:drop-sack"), S("G:rpg-audio/dropLeather"), S("E:bag-drop", 0, 0.4), S("E:land-dirt")]

# ---- hands and tools
@snd("craft", -19, 0.04)
def _():
    r = hits("E:ratchet-wrench", 0.25, 0.2, 0.5); sc = S("E:screwdriver-screw")
    return [seq((S("G:hammer-2"), 0, 0), (S("G:hammer-4"), -1, 0.25), (cut(r[0], 0.4), -5, 0.25), (S("G:rpg-audio/cloth1"), -6, 0.2)), mix((cut(sc, 1.0), 0), (S("G:rpg-audio/metalClick"), -5, 0.9)), mix((S("E:scissors-cut", 0, 0.8), 0), (S("G:rpg-audio/cloth3"), -4, 0.5), (S("G:hammer-5"), -7, 0.95))]
@snd("build_hammer", -13.5, 0.06)
def _():
    n = hits("E:hammer-nail", 0.2, 0.2, 0.35); w = kit("Wood_medium"); gh = S("G:hammer-2"); kn = S("E:knock-wood"); pl = kit("Plank_medium")
    return [mix((gh, 0), (n[i % len(n)], -2), (w[i], -5), (cut(pl[i], 0.3), -6), (S("N:building/hammer"), -15)) for i in range(5)]
@snd("build_place", -15, 0.05)
def _():
    a, b = kit("Plank_medium"), kit("Wood_heavy"); f = S("E:land-wood"); return [mix((a[i], 0), (b[i], -3, 0.03), (f, -4), (a[(i + 2) % 5], -9, 0.11)) for i in range(4)]
@snd("deconstruct", -15, 0.05)
def _():
    c = M("Wood-Crack"); cr = S("E:floor-creak"); a = kit("Plank_medium"); sq = M("Door-Creak-Short")
    return [mix((cut(cr, 0.7), -2), (c, 0, 0.35), (a[0], -3, 0.75), (a[2], -6, 0.95)), mix((cut(sq, 0.6), -10), (pit(c, 0.85), 0, 0.2), (a[1], -3, 0.7), (a[3], -7, 0.92)), mix((pit(cr, 1.2), -1), (a[4], 0, 0.55), (S("E:nail-drop"), -14, 0.75))]
@snd("machine_place", -14, 0.04)
def _():
    p = kit("Plate_heavy"); mh = kit("Metal_heavy"); t = M("Thud-Heavy-Dirt"); sl = M("Door-Metal-Slam"); an = S("E:anvil-strike"); ch = S("E:chain-rattle")
    return [mix((sl, 0), (cut(t, 0.6), -5), (pit(p[i], 0.7), -4), (mh[i], -8, 0.02), (cut(pit(an, 0.6 + 0.06 * i), 0.9), -12), (cut(ch, 0.8), -13, 0.2), (S("E:lock-latch"), -9, 0.62)) for i in range(3)]
@snd("ratchet", -18, 0.05)
def _():
    h = S("E:ratchet-wrench"); w = S("G:wrench-2"); return [cut(h, 1.1), S("E:ratchet-wrench", 1.2, 2.5), cut(w, 1.2)]
@snd("air_pump", -18, 0.04)
def _():
    a = [S("G:hiss-%d" % i) for i in range(1, 5)]; sq = M("Door-Creak-Short"); v = S("E:toggle-latch")
    return [mix((fade(bend(cut(a[i], 0.5), 0.8, 1.3), 0.08, 0.15), 0), (pit(cut(sq, 0.4), 0.8), -20), (fade(pit(cut(a[i + 1], 0.5), 0.7), 0.05, 0.2), -5, 0.5), (v, -14, 0.46)) for i in range(2)]
@snd("drag", -19, 0.05)
def _():
    a, b, l = S("E:cloth-rustle"), S("E:step-leaves"), S("G:leaves-4"); gr = S("E:step-pebbles")
    return [mix((cut(pit(b, 0.75), 0.95), 0), (pit(a, 0.8), -2, 0.08), (cut(l, 0.9), -5), (pit(gr, 0.7), -9, 0.2 + 0.1 * i)) for i in range(4)]
@snd("pour", -20, 0.0)
def _(): return [cut(S("G:pour-2", 0.0, 3.2), 3.0), cut(S("E:drink-pour", 0.3), 3.0)]
@snd("hiss", -20, 0.03)
def _(): return [S("G:spray-2")]
@snd("fire_ignite", -16, 0.04)
def _(): return [mix((S("E:match-light"), 0), (S("E:fire-whoosh"), -5, 0.35)), mix((cut(S(FS + "matchstick-1"), 0.9), 0), (S("E:gas_stove-ignite", 0, 1.4), -4, 0.3)), mix((S("E:lighter-flick"), 0), (S("E:fire-whoosh"), -3, 0.2))]

# ---- power
@snd("power_on", -16, 0.0)
def _():
    b = M("Switch-Breaker-Heavy", 0, 1.2); hum = S("E:fridge-hum", 1, 3.4)
    return [mix((b, 0), (S("E:switch-industrial", 0, 0.5), -4, 0.02), (fade(bend(hum, 0.4, 1.0), 0.3, 0.9), -7, 0.2))]
@snd("power_off", -15, 0.0)
def _():
    b = M("Switch-Breaker-Heavy", 0, 1.2); hum = S("E:fridge-hum", 1, 3.2)
    return [mix((pit(b, 0.9), 0), (S("E:switch-industrial", 0, 0.5), -5), (fade(bend(hum, 1.3, 0.3), 0.02, 0.9), -5, 0.05))]
@snd("fuse_blow", -12, 0.03)
def _():
    z = M("Spark-Zap-Short"); e = S("G:electric-1", 0.2, 0.8); return [mix((z, 0), (cut(S("E:cap_gun-shot"), 0.3), -2), (cut(e, 0.5), -7), (M("Switch-Breaker-Household"), -5, 0.15)), mix((pit(z, 0.85), 0), (cut(pit(S("E:cap_gun-shot"), 0.8), 0.3), -1, 0.05), (cut(e, 0.7), -9, 0.05))]
@snd("zap", -15, 0.08)
def _():
    z = M("Spark-Zap-Short"); return [z, pit(z, 1.2), mix((pit(z, 0.85), 0), (z, -6, 0.12)), S("G:electric-1", 0.05, 0.4)]
@snd("radio_click", -21, 0.03)
def _(): return [S("E:switch-small", 0, 0.2), S("E:toggle-rocker"), S("E:switch-push", 0, 0.2)]

# ---- cars
def crank(a=0.13, b=0.86): return S("E:car_engine-start", a, b, False)
@snd("starter", -15, 0.03)
def _(): c = crank(); return [fade(loop(c, 1.25, 0.09), 0.004, 0.05), fade(loop(pit(c, 0.94), 1.4, 0.09), 0.004, 0.05)]
@snd("starter_weak", -18, 0.0)
def _(): return [fade(bend(loop(crank(), 1.6, 0.09), 0.82, 0.38), 0.004, 0.25)]
@snd("starter_click", -17, 0.0)
def _():
    c = S("E:switch-panel"); return [seq((c, 0, 0), (pit(c, 0.95), -5, 0.42))]
@snd("engine_catch", -12, 0.0)
def _(): return [fade(S("E:car_engine-start", 0.7, 2.6, False), 0.02, 0.7)]
@snd("hood_open", -17, 0.0)
def _():
    return [mix((S("E:lock-latch"), 0), (S("E:lock-key"), -5, 0.15), (S(FS + "gate-1", 0.3, 1.3), -9, 0.3), (S("E:car_trunk-slam"), -14, 1.05))]
@snd("hood_shut", -11, 0.0)
def _(): return [mix((S("E:car_trunk-slam"), 0), (S("E:car_door-slam"), -4, 0.01), (S(I % ("Plate_heavy", 2)), -9))]
@snd("tire_burst", -10, 0.0)
def _(): return [mix((drive(S("E:cap_gun-shot"), 1.5), 0), (S("E:explosion-small"), 0), (die(pit(S("G:spray-2"), 0.8), 0.7), -7, 0.05))]
@snd("trap_snap", -12, 0.03)
def _(): t = S("E:trap-snap", 0.2); return [t, mix((pit(t, 0.88), 0), (S(I % ("Metal_medium", 1)), -9))]
@snd("trap_rattle", -18, 0.05)
def _(): return [cut(S("E:chain-rattle"), 0.8), S("G:chain-3"), S("G:chain-2")]

# ---- animals
@snd("wolf_howl", -15, 0.03)
def _(): return [air(fade(S(FS + "wolf_howl-2"), 0.05, 0.8), 2.8, -17, 2400, 60), air(fade(S("E:wolf-howl"), 0.05, 0.6), 2.8, -17, 2400, 61), air(fade(pit(S(FS + "wolf_howl-2"), 0.88), 0.05, 0.8), 2.8, -17, 2400, 62)]
@snd("wolf_growl", -16, 0.05)
def _(): b = S("E:bear-growl", 2.2, 4.9); l = S("E:lion-roar", 0.5, 1.7); return [fade(pit(b, 1.35), 0.1, 0.3), mix((fade(pit(b, 1.55), 0.1, 0.3), 0), (fade(pit(snore(), 1.3), 0.05, 0.2), -8, 0.2)), fade(pit(l, 1.3), 0.08, 0.2)]
@snd("wolf_snarl", -13, 0.05)
def _(): d = [S("G:dog-%d" % i) for i in (1, 2, 3)]; b = S("E:bear-growl", 3.1, 4.2); return [mix((pit(b, 1.6), 0), (pit(d[0], 0.85), -1, 0.35)), mix((pit(b, 1.45), 0), (pit(d[1], 0.82), 0, 0.25), (pit(d[2], 0.86), -2, 0.52))]
@snd("wolf_yelp", -14, 0.05)
def _(): d = S("E:dog-small"); return [pit(d, 1.05), bend(d, 1.35, 0.95)]
@snd("rabbit_squeal", -16, 0.05)
def _(): p = S(FS + "pig-3"); return [hp(pit(p, 1.9), 500), hp(pit(S(FS + "pig-4", 0.1, 1.2), 2.0), 500), hp(bend(p, 2.2, 1.7), 500)]
@snd("deer_snort", -15, 0.05)
def _(): x = S(FS + "pig-1", 0.0, 0.2); b = S("G:breath-1"); return [mix((hp(pit(b, 0.7), 150), 0), (pit(x, 1.1), -5)), mix((hp(pit(S("G:breath-2"), 0.55), 150), 0), (x, -7))]

# ---- far things
@snd("amb_bird", -20, 0.05)
def _(): return [far_b(S("G:bird-5")), far_b(S("G:bird-1")), far_b(S("G:bird-3")), far_b(S("G:crow-1")), far_b(S("E:crow-caw")), far_b(S("G:bird-2"))]
def far_b(x): return air(hp(x, 300), 1.8, -19, 4000, 70)
@snd("amb_owl", -20, 0.03)
def _(): return [air(hp(S(FS + "owl-2"), 160), 2.2, -17, 2200, 71), air(hp(S(FS + "owl-1", 0.0, 4.6), 160), 2.2, -17, 2200, 72), air(hp(S(FS + "owl-3", 0.0, 4.6), 160), 2.2, -17, 2200, 73)]
@snd("amb_dog", -21, 0.05)
def _():
    d = [S("G:dog-%d" % i) for i in range(1, 6)] + [S("E:dog-bark")]
    return [far(seq((d[0], 0, 0), (d[1], 0, 0.5), (d[2], -1, 0.42), (d[1], -1, 1.1), (d[0], -3, 0.45)), 1700, 1.8, 80), far(seq((d[5], 0, 0), (d[5], -1, 0.7), (d[4], -2, 0.9), (d[5], -2, 0.6)), 1700, 1.8, 81), far(seq((d[1], 0, 0), (d[2], -1, 0.38), (d[1], 0, 0.36), (d[0], -2, 1.6)), 1700, 1.8, 82)]
@snd("amb_scream", -23, 0.05)
def _(): s = S("E:scream-person"); return [far(pit(s, 0.94), 1300, 3.0, 83), far(bend(s, 1.08, 0.86), 1100, 3.0, 84)]
@snd("amb_gunshot", -20, 0.05)
def _(): a = hits("G:gunshot-1", 0.5, 0.3, 1.2); return [far(seq((a[0], 0, 0), (a[1], -1, 0.7)), 800, 3.4, 85), far(seq((a[2], 0, 0), (a[1], -2, 0.45), (a[0], -1, 0.5)), 800, 3.4, 86), far(a[1], 700, 3.6, 87)]
@snd("amb_creak", -23, 0.05)
def _():
    a, b, c = S(FS + "gate-1", 0.3, 2.2), S(FS + "gate-1", 1.8, 4.6), S("E:door-creak", 0.05, 1.5)
    n = lambda x, f, k: air(lp(x, f), 1.8, -18, 2600, k)
    return [n(a, 4200, 88), n(b, 4200, 89), n(pit(c, 0.85), 3200, 90), n(pit(a, 0.8), 3600, 91)]
@snd("amb_horde", -20, 0.04)
def _():
    z = [S("G:zombie-%d" % i) for i in range(1, 6)] + [S("G:roar-4"), S("G:roar-5")]; o = []
    for k in range(2):
        r = np.random.RandomState(90 + k); o.append(far(mix(*[(throat(z[r.randint(len(z))], r.uniform(0.6, 0.95)), r.uniform(-10, 0), r.uniform(0, 4.4)) for _ in range(15)]), 2400, 1.6, 92 + k))
    return o
@snd("amb_drop", -24, 0.1)
def _(): return [M("Drip-Single")] + [S("N:foley/drip-%d" % i) for i in range(1, 5)]
@snd("m_clank", -18, 0.08)
def _(): return [S(I % ("Tin_medium", i)) for i in range(5)] + [S("E:can-drop", 0, 0.5)]

# ---- the interface: small and dry, things you could hold
@snd("ui_click", -22, 0.03)
def _(): return [S("E:tick-switch"), S("E:toggle-micro"), S("E:tick-key")]
@snd("ui_hover", -28, 0.05)
def _(): return [cut(S("E:tick-soft"), 0.06)]
@snd("ui_open", -22, 0.03)
def _(): return [S("G:rpg-audio/cloth2"), S("E:paper-card")]
@snd("ui_close", -22, 0.03)
def _(): return [S("G:rpg-audio/handleSmallLeather2"), S("E:slide-paper")]
@snd("ui_error", -20, 0.02)
def _(): return [S("E:knock-soft")]
BOWL = lambda r: pit(S("E:note-singing_bowl"), r)
@snd("objective", -20, 0.0)
def _(): return [cut(mix((BOWL(1.5), 0), (S("E:page-turn"), -10)), 2.4)]
@snd("level_up", -19, 0.0)
def _(): return [cut(mix((BOWL(1.0), 0), (BOWL(1.5), -4, 0.16), (S("E:pro_sub_drop-soft"), -12)), 3.4)]

@snd("milestone", -17, 0.0)
def _(): return [cut(mix((BOWL(0.75), 0), (BOWL(1.0), -3, 0.22), (BOWL(1.5), -6, 0.44), (S("E:timpani-hit"), -11)), 4.5)]

@snd("thunder", -11, 0.03)
def _(): return [M("Thunder-Close-Strike", 0, 9.0), M("Thunder-Mid-Crack-Rumble", 0, 9.0), M("Thunder-Distant-Rumble", 0, 14.0), S("E:thunder-crack")]

# ------------------------------------------------------------------ loops: name -> (loudness, seconds, sound)
L = {
    "loop_generator": (-20, 6.0, lambda: S(FS + "generator-2", 0.5, 14.0)),
    "loop_machine_hum": (-24, 8.0, lambda: lay((S("E:fridge-hum", 0.2, 5.8), 0), (S(FS + "fridge-1", 1, 14), -6))),
    "loop_smelter": (-20, 8.0, lambda: lay((S("G:campfire-1", 0.5, 14), 0), (S(FS + "fridge-2", 1, 14), -4))),
    "loop_drill": (-19, 5.0, lambda: lay((S("E:jackhammer-burst", 0.4, 5.6), -3), (pit(S("E:drill-electric", 0.5, 3.6), 0.62), 0))),
    "loop_campfire": (-22, 12.0, lambda: lay((M("Detail-Fire-Crackles", 0.5, 22), 0), (lp(S("E:fire-camp", 0.2, 5.8), 700), -9))),
    "loop_belt": (-23, 5.0, lambda: lay((S("E:washing_machine-spin", 0.4, 5.6), 0), (S("E:factory-workshop", 0.3, 5.7), -4))),
    "loop_turbine": (-22, 8.0, lambda: M("Mid-Ventilation-Hum", 1, 20)),
    "loop_fence_buzz": (-24, 6.0, lambda: lay((M("Detail-Tube-Buzz", 1, 12), 0), (M("Bed-Room-Tone-Electrical-Buzz", 1, 12), -5))),
    "loop_flies": (-25, 9.0, lambda: flies()),
    "loop_tap": (-20, 3.4, lambda: S("E:faucet-run", 0.4, 3.9)),
    "auto/loop_bench": (-21, 5.0, lambda: S("E:factory-workshop", 0.3, 5.7)),
    "auto/loop_furnace": (-20, 8.0, lambda: lay((S("G:campfire-1", 0.5, 14), 0), (S(FS + "fridge-3", 1, 14), -3))),
    "auto/loop_petrol": (-19, 5.6, lambda: S(FS + "generator-1", 0.3, 6.0)),
    "auto/loop_press": (-21, 5.0, lambda: lay((S("E:dishwasher-run", 0.3, 5.7), -2), (S("E:factory-workshop", 0.3, 5.7), 0))),
    "auto/loop_rig": (-18, 5.0, lambda: lay((S("E:tractor-idle", 1.4, 8.0), 0), (S("E:grinder-angle", 1.0, 6.4), -16))),
    "auto/loop_steam": (-21, 5.0, lambda: lay((S("E:steam_engine-chuff", 0.2, 5.9), 0), (S("G:spray-2", 0.3, 1.7), -14))),
    "auto/loop_wind": (-23, 9.0, lambda: M("Bed-Wind", 4, 20)),
    "auto/loop_beam": (-21, 5.0, lambda: lay((S("E:steam_engine-chuff", 0.2, 5.9), 0), (pit(S("E:swing-creak", 0.2, 5.8), 0.7), -15))),
    "loop_plane": (-16, 6.0, lambda: lay(*[(lp(pit(S("E:lawn_mower-run", 0.4, 6.1), r), 1400), d) for r, d in ((0.5, 0), (0.515, -1), (0.485, -2), (0.53, -3))])),
    "loop_alarm": (-12, 0, lambda: alarm()),
    "veh_engine": (-15, 1.9, lambda: S("E:car_engine-start", 1.35, 3.35, False)),
    "veh_grit": (-17, 5.2, lambda: S("E:tractor-idle", 1.6, 8.0, False)),
    "veh_skid": (-15, 1.4, lambda: S("E:tyres-screech", 0.12, 1.75, False)),
    "veh_roll": (-20, 3.0, lambda: lp(S("E:pass-car", 1.8, 4.6, False), 1800)),
    "veh_horn": (-13, 0.6, lambda: S("E:car_horn-honk", 0.12, 0.8, False)),
}
def alarm():                                      # a car alarm: its own horn, on and off
    h = S("E:car_horn-honk", 0.0, 0.62); x = np.zeros(int(0.92 * SR)); h = fade(h[:int(0.5 * SR)], 0.004, 0.05); x[:len(h)] = h; return np.tile(x, 2)

def flies():                                      # several, each on its own round; what runs over the end comes in at the start
    a = S("E:fly-buzz"); r = np.random.RandomState(4); n = int(9.7 * SR); o = np.zeros(n)
    for k in range(14):
        x = fade(pit(a, r.uniform(0.85, 1.25)), 0.4, 0.6) * g(r.uniform(-10, 0)); np.add.at(o, (int(r.uniform(0, 9.7) * SR) + np.arange(len(x))) % n, x)
    return o

# auto works: one-off strokes of the machines
A = {
    "chuff": (-16, lambda i: cut(pit(S("E:steam_engine-chuff", 0.05 + 0.9 * i, 0.95 + 0.9 * i), 0.95), 0.9)),
    "clank": (-15, lambda i: mix((pit(S(I % ("Metal_heavy", i)), 0.7), 0), (S(I % ("Plate_heavy", i)), -2), (cut(M("Metal-Hit"), 1.0), -9))),
    "crash": (-9, lambda i: mix((debris(), 0), (pit(S("G:car_crash-%d" % (1 + i % 2)), 0.85), 0), (M("Thud-Heavy-Dirt"), -3), (pit(S(I % ("Plate_heavy", i)), 0.6), -3, 0.2))),
    "knock": (-17, lambda i: mix((pit(S(I % ("Metal_medium", i)), 0.75), 0), (S(I % ("Wood_heavy", i)), -4))),
    "pour": (-19, lambda i: mix((pit(S("N:foley/stone-drag-%d" % (i + 1)), 0.9), 0), (pit(S("E:step-pebbles"), 0.8), -3, 0.2), (pit(S("E:step-pebbles"), 0.9), -4, 0.45), (S("E:step-pebbles"), -6, 0.75))),
    "rattle": (-18, lambda i: [S("E:chain-rattle"), S("G:chain-3"), cut(S("E:ratchet-wrench"), 1.4)][i]),
    "rivet": (-14, lambda i: mix((S("G:rpg-audio/metalLatch"), 0), (pit(S(I % ("Metal_heavy", i)), 0.9), 0, 0.05), (cut(M("Metal-Hit"), 0.4), -8, 0.05), (cut(S("G:hiss-1"), 0.3), -12, 0.08))),
    "slam": (-11, lambda i: mix((M("Door-Metal-Slam"), 0), (pit(S(I % ("Plate_heavy", i)), 0.75), -3), (M("Thud-Heavy-Dirt"), -5))),
    "stroke": (-15, lambda i: mix((pit(S("E:anvil-strike"), 0.75 + 0.06 * i), -5), (cut(M("Door-Metal-Slam"), 0.6), 0), (S(I % ("Plate_heavy", i)), -4))),
    "thud": (-12, lambda i: mix((M("Thud-Heavy-Dirt"), 0), (pit(S("E:land-wood"), 0.8 + 0.08 * i), -3), (S("E:step-pebbles"), -13, 0.12))),
    "weld": (-17, lambda i: S("G:electric-1", 0.3 + 1.1 * i, 1.1 + 1.1 * i)),
}

# ambience beds, stereo:  name -> (loudness, seconds, sound)
def B(name, a, b, src=None):
    x = _read(src or "M:" + find(name), 2)[int(a * SR):int(b * SR)]; x = x - x.mean(0); return x / max(np.abs(x).max(), 1e-6)
def blend(*parts):                                # each looped to the longest, and laid over each other
    xs = [(B(n, a, b, n if ":" in n else None), db) for n, a, b, db in parts]; n = max(len(x) for x, _ in xs); o = np.zeros((n, 2))
    for x, db in xs:
        if len(x) < n: y = loop(x, len(x) / SR - 2.0, 1.9); x = np.tile(y, (n // len(y) + 1, 1))[:n]
        o += x * g(db)
    return o
def night():                                      # crickets on both sides, a chorus of them far down the valley
    a = S("E:night-crickets", 0.1, 5.9, False); x = loop(a, 5.0, 0.6); n = 49 * SR; k = n // len(x) + 2; y = np.tile(x, k)
    z = np.tile(loop(pit(a, 0.93), 5.4, 0.6), k); near = np.stack([y[:n] + 0.35 * z[:n], z[SR:n + SR] + 0.35 * y[:n]], 1); near *= (0.75 + 0.25 * np.sin(np.arange(n) / SR * 0.61))[:, None]
    c = B("Bed-Crickets-Night", 2, 58)[:n]; return near / near.std() + c / c.std() * g(-20)
BEDS = {
    "amb_wind": (-23, 45, 4.0, lambda: hp(blend(("Wind-Gust-Corridor", 0.5, 17.5, 0), ("Bed-Wind", 2, 60, -11)), 45)),
    "amb_rain": (-22, 26, 3.0, lambda: B("Mid-Rain-Steady-Close", 1, 32)),
    "amb_roof": (-23, 12, 2.5, lambda: B("Mid-Rain-Indoor-Cabin-Roof", 0.5, 15.8)),
    "amb_night": (-31, 45, 4.0, lambda: hp(night(), 160)),
    "amb_day": (-26, 24, 3.0, lambda: hp(blend(("Bed-Forest-Birds-Wind", 0.5, 29.5, -4), ("G:opengameart/forest-1", 0.3, 14.5, 2)), 120)),
    "amb_room": (-32, 40, 4.0, lambda: B("Bed-Room-Tone", 2, 49)),
    "amb_dread": (-25, 9, 0.8, lambda: B("Bed-Drone-Deep-Loop", 0, 10)),
}

# how loud each is in the game, against the rest (Sfx adds 6 dB), and how far it carries in metres
VOL = {
    "gunshot_pistol": (0.62, 150), "gunshot_rifle": (0.72, 180), "gunshot_shotgun": (0.78, 160), "explosion": (1.1, 420), "turret_fire": (0.5, 120),
    "chop": (0.6, 40), "wood_break": (0.6, 40), "mine_hit": (0.62, 40), "hit_wood": (0.6, 35), "build_hammer": (0.6, 40), "bone_crack": (0.6, 25),
    "zombie_groan": (0.75, 40), "zombie_alert": (0.8, 60), "zombie_attack": (0.75, 32), "zombie_death": (0.75, 35), "zombie_bang": (0.7, 45),
    "footstep_grass": (0.45, 18), "footstep_road": (0.42, 22), "footstep_wood": (0.42, 20), "breath": (0.6, 8), "sleep": (0.9, 5),
    "hood_shut": (0.6, 34), "sneeze": (0.6, 26), "fire_ignite": (0.6, 25), "bandage": (0.65, 8), "drink": (0.7, 8), "eat": (0.6, 8),
    "ui_click": (0.5, 5), "ui_hover": (0.4, 5), "ui_open": (0.5, 5), "ui_close": (0.45, 5), "ui_error": (0.4, 5), "objective": (0.7, 10), "level_up": (0.8, 10),
    # these come from 25 to 60 m off
    "amb_bird": (0.8, 130), "amb_owl": (0.9, 150), "amb_dog": (0.9, 160), "amb_creak": (0.9, 110), "amb_scream": (1.0, 170), "amb_horde": (0.9, 170), "amb_gunshot": (1.2, 220),
}

# ------------------------------------------------------------------ write
def wav(path, x):
    wavfile.write(path, SR, (x * 32767).round().astype(np.int16))

def sources():
    """assets/sfx/SOURCES.md: every recording that went into the game, and who made it, as the packs tell it"""
    import re
    o = ["# The recordings in the game's sounds", "", "Written by `zombie/scripts/sfx/recorded.py`. All of them are CC0 1.0 or in the public domain; the credit is kept anyway.", "The sounds of earshot without a recording named are made by its author's code, and all of them are also under the MIT licence of Leon Lin: see ../CREDITS.md.", ""]
    o += ["## earshot by Leon Lin (npm @storytype/sounds-earshot)", ""]
    want = {n.replace("-", "/", 1) for n in USED["E"]}; o += [", ".join("`%s`" % w for w in sorted(want)), "", "made from these recordings:", ""]
    for l in open(os.path.join(ROOT, os.path.dirname(WHERE["E"]), "CREDITS-RECORDINGS.md"), encoding="utf8"):
        m = re.match(r"- (.*?): (`.*)", l)
        if m:
            ids = [i for i in re.findall(r"`([^`]+)`", m[2]) if i in want]
            if ids: o.append("- %s: %s" % (m[1], ", ".join(ids)))
    o += ["", "## Freesound, through npm com.mavrodiev.asset-library", ""]
    note = open(os.path.join(ROOT, "com.mavrodiev.asset-library/x/package/Third Party Notices.md"), encoding="utf8").read()
    for n in sorted(USED["M"]):
        m = re.search(r"%s\.ogg`(?!\*| \*\*Not)[^|]*\| ([^|]+) \| ([^|]+) \| ([^|]+) \|" % re.escape(os.path.basename(n)), note)
        o.append("- %s: %s" % (os.path.basename(n), "%s, <%s>, %s" % tuple(x.strip() for x in m.groups()) if m else "see the pack's notices"))
    cat = json.load(open(os.path.join(ROOT, os.path.dirname(os.path.dirname(WHERE["N"])), "catalog.json"), encoding="utf8")); by = {}
    for e in cat["entries"]:
        if e["id"].removeprefix("sfx/") in USED["N"]: by.setdefault("%s (%s), %s" % (e["author"], e["source"], e["license"]), []).append(e["id"].removeprefix("sfx/"))
    o += ["", "## npm @nice2dev/assets-audio", ""] + ["- %s: %s" % (a, ", ".join(sorted(v))) for a, v in sorted(by.items())]
    o += ["", "## npm game-sound-effects", "", "Kenney (kenney.nl), CC0 1.0: " + ", ".join(sorted(n for n in USED["G"] if n.split("/")[0] not in ("opengameart", "freesound"))), "",
        "Authors on OpenGameArt, CC0 1.0: " + ", ".join(sorted(n.split("/")[1] for n in USED["G"] if n.startswith("opengameart/"))), "",
        "Authors on Freesound, through the FSD50K dataset (only what it marks CC0 1.0): " + ", ".join(sorted(n.split("/")[1] for n in USED["G"] if n.startswith("freesound/"))), ""]
    open(OUT + "/SOURCES.md", "w", encoding="utf8").write("\n".join(o))

def main():
    only = set(sys.argv[2:]); idx = json.load(open(OUT + "/index.json"))
    def one(name):
        loud, jit, fn = R[name]; v = fn()
        for i, x in enumerate(v): wav("%s/%s_%d.wav" % (OUT, name, i), level(fade(hp(x, 32), 0.0005, 0.03), loud))
        return name, len(v), jit
    def lp_(name):
        loud, t, fn = L[name]
        if name == "loop_alarm": wav("%s/%s.wav" % (OUT, name), level(fn(), loud)); return
        x = even(fn()); wav("%s/%s.wav" % (OUT, name), level(loop(x, t, min(0.6, t * 0.2)), loud, True))
    def au(name):
        for i in range(3): wav("%s/auto/%s_%d.wav" % (OUT, name, i), level(fade(hp(A[name][1](i), 32), 0.0005, 0.04), A[name][0]))
    def bed(name):
        loud, t, over, fn = BEDS[name]; x = level(loop(even(fn(), 3.0, 0.5), t, over), loud, True, 0.35); tmp = "%s/%s.tmp.wav" % (OUT, name); wav(tmp, x)
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", tmp, "-c:a", "libvorbis", "-q:a", "5", "%s/%s.ogg" % (OUT, name)], check=True); os.remove(tmp)
    want = lambda d: [n for n in d if not only or n in only]
    with ThreadPoolExecutor(4) as ex:
        for n, k, j in ex.map(one, want(R)):
            d = idx.setdefault(n, {"vol": 0.5, "maxDist": 20}); d["vars"] = k; d["jitter"] = j
            if n in VOL: d["vol"], d["maxDist"] = VOL[n]
        list(ex.map(lp_, want(L))); list(ex.map(au, want(A))); list(ex.map(bed, want(BEDS)))
    json.dump(idx, open(OUT + "/index.json", "w"), indent=1)
    if not only: sources()

if __name__ == "__main__": main()
