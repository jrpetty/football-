"""The throats of animals (a buzzing source through the shape of a muzzle), a blast, and a skill gained."""
from kit import *

def lpc_mouth(x, forms):
    """a muzzle: resonances (Hz, width, gain) laid over the source"""
    f = np.fft.rfftfreq(len(x), 1 / SR); X = np.fft.rfft(x); g = np.full(len(f), .05)
    for c, w, a in forms: g += a / np.sqrt(1 + ((f - c) / w) ** 2)
    return np.fft.irfft(X * g, len(x))
def voice(f0, tilt=1.4, count=26, breath=.0, rough=.0):
    """harmonics of a moving pitch, falling off by `tilt`; rough: the folds do not shut the same way twice"""
    n = len(f0); ph = 2 * np.pi * np.cumsum(f0 * (1 + rough * (slow(n, 90) - .5))) / SR; o = np.zeros(n)
    for h in range(1, count + 1):
        ok = (f0 * h < SR * .45); o += np.sin(ph * h + h * .7) * ok / h ** tilt
    return o + breath * noise(n)
def line(s, pts):
    k = np.linspace(0, 1, int(s * SR)); a, b = zip(*pts); y = np.interp(k, a, b); m = int(.04 * SR); w = np.hanning(m); w /= w.sum()
    return np.convolve(np.pad(y, m, mode='edge'), w, 'same')[m:-m]
def valley(x, secs, wet=.35):
    """the hills give it back: a sparse, darkening tail"""
    n = int(secs * SR); ir = noise(n) * np.exp(-np.arange(n) / SR / (secs / 4.2)); ir = band(ir, 180, 1900); ir[:int(.05 * SR)] = 0; ir /= np.sqrt((ir ** 2).sum())
    y = np.pad(x, (0, n)); L = 1 << int(np.ceil(np.log2(len(y) + n))); r = np.fft.irfft(np.fft.rfft(y, L) * np.fft.rfft(ir, L), L)[:len(y)]
    for d, g in ((.62, .16), (1.21, .09)): q = int(d * SR); r[q:] += band(y, 150, 1500)[:-q] * g
    return y + wet * r

def howl(i):
    s = [4.2, 3.4, 4.8][i]; top = [545, 610, 480][i]; n = int(s * SR); lift = [.13, .10, .16][i]
    f0 = line(s, [(0, top * .52), (lift, top * .93), (lift + .1, top), (.62, top * .965), (.80, top * .90), (1, top * .56)])
    k = np.arange(n) / SR; f0 *= 1 + .011 * np.sin(2 * np.pi * 5.1 * k + i) * np.clip(k - 1, 0, 1) + .02 * (slow(n, 3) - .5)
    a = line(s, [(0, 0), (.05, .35), (.2, .9), (.6, 1), (.85, .55), (1, 0)])
    x = voice(f0, 2.1, 12, .035, .012) * a; x = lpc_mouth(x, [(620, 230, 1.), (1250, 300, .30), (2700, 500, .07)])
    return norm(valley(band(x, 160, 5200), 2.6), .72)
def growl(i):
    s = [1.9, 1.5, 2.3][i]; n = int(s * SR); f0 = line(s, [(0, 46), (.3, 58 + 6 * i), (.7, 66 + 5 * i), (1, 44)]) * (1 + .22 * (slow(n, 34) - .5))
    a = line(s, [(0, 0), (.12, .7), (.55, 1), (.8, .75), (1, 0)]) * (.62 + .38 * slow(n, 11))
    x = voice(f0, .75, 60, .22, .30) * a; x = lpc_mouth(x, [(330, 110, 1.), (820, 170, .75), (1750, 320, .33), (3100, 600, .13)])
    return norm(np.tanh(norm(band(x, 60, 6500), 2.2)), .8)
def snarl(i):
    s = .75 + .12 * i; n = int(s * SR); f0 = line(s, [(0, 78), (.25, 150 + 20 * i), (.6, 128), (1, 72)]) * (1 + .30 * (slow(n, 60) - .5))
    a = line(s, [(0, 0), (.06, .9), (.35, 1), (.7, .5), (1, 0)])
    x = voice(f0, .6, 70, .5, .35) * a; x = lpc_mouth(x, [(560, 170, 1.), (1350, 260, .9), (2600, 420, .55), (4300, 900, .22)])
    o = np.tanh(norm(band(x, 90, 9000), 2.8)); q = int(.05 * SR); put(o, modes(q, [1450, 2350, 3900], [.006, .004, .003], [.7, .5, .3]), .30 * s, .9)     # the teeth
    return norm(o, .85)
def yelp(i):
    o = np.zeros(int(1.05 * SR))
    for j, at in enumerate(([0, .30, .52], [0, .24])[i]):
        s = .20 + .05 * (j == 0); f0 = line(s, [(0, 620), (.25, 1420 - 170 * j), (.55, 1180 - 120 * j), (1, 560)]); a = line(s, [(0, 0), (.1, 1), (.6, .7), (1, 0)])
        put(o, lpc_mouth(voice(f0, 1.15, 14, .06, .05) * a, [(1050, 260, 1.), (2300, 420, .5), (3900, 700, .2)]), at, 1 - .25 * j)
    return norm(band(o, 300, 9000), .7)
def snort(i):
    s = .62; n = int(s * SR); a = line(s, [(0, 0), (.04, 1), (.3, .62), (.55, .28), (1, 0)]); k = np.arange(n) / SR
    fl = 1 - .45 * np.clip(np.sin(2 * np.pi * (31 + 5 * i) * k), 0, 1) * np.clip(k * 6, 0, 1)
    x = lpc_mouth(noise(n), [(880 + 90 * i, 260, 1.), (2050, 420, .8), (4300, 1100, .45)]) * a * fl; f0 = line(s, [(0, 380), (.2, 300), (1, 210)])
    return norm(band(x, 350, 8000) + .10 * voice(f0, 1.3, 10) * a, .75)
def blast(i):
    s = 4.2; n = int(s * SR); k = np.arange(n) / SR; o = np.zeros(n)
    q = int(.03 * SR); put(o, band(noise(q), 900, 14000) * env(q, .0004, .006), 0, 1.0)                                    # the crack
    f = 88 * np.exp(-k * 5.5) + 30; o += 1.15 * np.sin(2 * np.pi * np.cumsum(f) / SR) * env(n, .004, .42)                     # what the chest feels
    w = noise(n)
    for lo, hi, d, g in ((30, 170, .85, .95), (120, 620, .40, .85), (500, 2600, .16, .60), (2000, 8000, .06, .35)):
        b = band(w, lo, hi); o += b / np.sqrt((b ** 2).mean()) * g * .42 * env(n, .003, d * (1 + .1 * i))
    r = band(noise(n), 40, 420); o += r / np.abs(r).max() * .55 * (slow(n, 7) ** 1.5) * np.clip(k / .25, 0, 1) * np.exp(-k / 1.15)            # it rolls round the hills
    for j in range(46):                                                                                                 # earth and splinters coming down
        m = int(.05 * SR); at = .55 + rng.random() ** 1.4 * 2.6; put(o, band(noise(m), 350, 3200) * env(m, .001, .009), at, rng.uniform(.03, .17) * np.exp(-(at - .5) / 1.6))
    return norm(np.tanh(o * 1.35), .95)
def gained():
    """a string picked twice and a low wooden knock: nothing with a fanfare in it"""
    o = np.zeros(int(2.4 * SR))
    def pluck(f, s=2.0):
        m = int(s * SR); return sum((modes(m, [f * h * (1 + .00035 * h * h)], [.95 / h ** .55], [1 / h ** 1.25]) for h in range(1, 9)), np.zeros(m)) * np.linspace(1, 0, m) ** 1.4
    put(o, pluck(146.83), 0, .8); put(o, pluck(220.0), .11, .7); put(o, pluck(329.63), .24, .62); put(o, pluck(440.0), .24, .22)
    q = int(.2 * SR); put(o, modes(q, [196, 418, 760], [.05, .03, .015], [1, .5, .25]), 0, .5)
    return norm(o, .6)

if __name__ == "__main__":
    reg("wolf_howl", [howl(i) for i in range(3)], .85, 420, .04); reg("wolf_growl", [growl(i) for i in range(3)], .75, 34, .05); reg("wolf_snarl", [snarl(i) for i in range(2)], .9, 40, .06)
    reg("wolf_yelp", [yelp(i) for i in range(2)], .7, 50, .06); reg("deer_snort", [snort(i) for i in range(2)], .7, 60, .05); reg("explosion", [blast(i) for i in range(3)], 1.7, 420, .04); reg("level_up", [gained()], .5, 10, 0)
    done()
