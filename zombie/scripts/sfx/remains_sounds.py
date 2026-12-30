"""Flies over a corpse, a spade going into earth, a body dragged over ground, hands in something wet.   python3 remains_sounds.py"""
from kit import *

def flies():
    n = int(6.25 * SR); k = np.arange(n) / SR; o = np.zeros(n)
    for i in range(7):      # each fly: a wavering buzz with overtones that comes near, turns and goes
        f = rng.uniform(150, 235); vib = np.cumsum(f * (1 + .07 * (slow(n, 3.5) - .5) + .03 * (slow(n, 14) - .5))) / SR
        a = np.clip(slow(n, 1.1) * 1.8 - .75, 0, 1) ** 1.6; dop = 1 + .1 * (slow(n, 1.1) - .5)
        for h, g in [(1, 1), (2, .7), (3, .45), (4, .3), (5, .16), (7, .08)]: o += np.sin(2 * np.pi * vib * h * dop.mean() + h * i) * g * a / (1 + i * .12)
    return norm(loopable(band(o, 140, 3800), .25), .5)

def dig(i):
    n = int(.95 * SR); o = np.zeros(n); d = int(.2 * SR)
    put(o, band(noise(d), 300, 3800) * env(d, .004, .045), 0, .9); put(o, modes(d, [410, 1130, 1890 + 60 * i], [.03, .02, .012], [.18, .1, .06]), 0)
    m = int(.5 * SR); g = band(noise(m), 200, 2400) * (slow(m, 40) ** 2) * env(m, .03, .16); put(o, g, .16, .8)
    for j in range(26): q = int(.03 * SR); put(o, band(noise(q), 700, 5200) * env(q, .001, .006), .5 + rng.random() * .38, rng.uniform(.08, .4))
    return norm(o, .8)

def drag(i):
    n = int(1.0 * SR); s = slow(n, 22) ** 1.5 * np.sin(np.pi * np.linspace(0, 1, n)) ** .6
    o = band(noise(n), 180, 1500) * s + .35 * band(noise(n), 1500, 6000) * s * slow(n, 60) ** 3
    return norm(o, .55)

def squelch(i):
    n = int(.42 * SR); o = np.zeros(n)
    for j in range(9 + 2 * i):
        q = int(rng.uniform(.03, .09) * SR); k = np.arange(q) / SR; f0 = rng.uniform(260, 760)
        put(o, np.sin(2 * np.pi * (f0 * k + f0 * rng.uniform(1, 4) * k * k)) * env(q, .004, .018), rng.random() * .3, rng.uniform(.2, .7)); put(o, band(noise(q), 500, 4200) * env(q, .003, .014), rng.random() * .3, .35)
    return norm(o, .7)

save("loop_flies", flies()); index["loop_flies"] = {"loop": True, "vol": .3, "len": 6}
reg("dig", [dig(i) for i in range(3)], .75, 24, .05); reg("drag", [drag(i) for i in range(2)], .5, 16, .06); reg("squelch", [squelch(i) for i in range(2)], .6, 10, .06)
done()
