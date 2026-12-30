"""Synthesises what a car sounds like when one works on it or tries to start it, into godot/assets/sfx.   python3 car_sounds.py"""
import numpy as np
from kit import *

def starter(s, f0, f1, beat, weak=0.):
    """the starter motor's whine against the compressions: each cylinder slows it down for a moment"""
    n = int(s * SR); k = np.arange(n) / SR; u = k / s
    rate = beat * (1 - weak * .72 * u) * (1 + .03 * slow(n, 6)); ph = np.cumsum(rate) / SR
    c = ph % 1.; comp = np.exp(-((c - .35) / .2) ** 2)
    f = (f0 + (f1 - f0) * u) * (1 - weak * .6 * u) * (1 - .17 * comp) * np.clip(k / .07, .25, 1)
    p = 2 * np.pi * np.cumsum(f) / SR
    whine = sum(a * np.sin(h * p + o) for h, a, o in [(1, 1, 0), (2, .75, 1), (3, .6, 2), (4.02, .34, .5), (6.1, .22, 1), (9.3, .13, 2), (13.1, .07, 0)])
    gear = band(noise(n), 1400, 5200) * (.35 + .65 * (np.sin(p * 1.5) > .2))
    chuff = band(noise(n), 50, 420) * comp + .7 * np.sin(2 * np.pi * (58 - 12 * c) * k) * comp
    x = band(whine * (.55 + .45 * comp), 120, 4200) * .55 + gear * .12 + chuff * .95
    x *= np.clip(k / .02, 0, 1) * np.clip((s - k) / .09, 0, 1)
    put(x, clack(900), 0, .8)
    return norm(x, .75)
def clack(f): return modes(int(.06 * SR), [f, f * 1.83, f * 3.1, 210], [.006, .004, .002, .014], [1, .7, .4, .9])
def click():
    x = np.zeros(int(.7 * SR)); put(x, clack(850), .01); put(x, clack(780), .24, .75); put(x, clack(800), .43, .55); return norm(x, .55)
def catch():
    """it fires: a few uneven explosions, then a roar that settles"""
    s = 1.5; n = int(s * SR); x = np.zeros(n); at = .0; i = 0
    while at < s - .1:
        r = 13 + 62 * min(1, at / .32) if at < .45 else 75 - 38 * min(1, (at - .45) / .8)
        L = int(.075 * SR); k = np.arange(L) / SR; g = rng.uniform(.65, 1.) * (1.25 if i < 4 else 1)
        put(x, (np.sin(2 * np.pi * (112 * k - 330 * k * k)) * np.exp(-k / .017) + .5 * band(noise(L), 90, 1500) * np.exp(-k / .012)), at, g); at += 1 / r * rng.uniform(.93, 1.07); i += 1
    k = np.arange(n) / SR; x += band(noise(n), 200, 2200) * .13 * np.clip(k / .3, 0, 1)
    return norm(x * np.clip((s - k) / .5, 0, 1) ** .7, .85)
def sheet(n, deep, bright, ring):
    fs = np.array([1, 1.62, 2.35, 3.1, 4.4, 5.9, 8.2, 11.3]) * deep
    return modes(n, fs, ring / np.sqrt(np.arange(1, 9)), [1, .8, .7, .5, .4 * bright, .3 * bright, .2 * bright, .15 * bright])
def hood_open():
    x = np.zeros(int(1.25 * SR)); put(x, clack(1300), .02); put(x, sheet(int(.35 * SR), 74, .8, .07), .035, .8)
    n = int(.62 * SR); f = 340 + 160 * slow(n, 7); p = 2 * np.pi * np.cumsum(f) / SR
    put(x, band(np.sign(np.sin(p)) * slow(n, 40) + .4 * noise(n), 500, 3000) * np.hanning(n), .24, .22); put(x, clack(700), .93, .7)
    return norm(x, .65)
def hood_shut():
    n = int(.75 * SR); x = np.zeros(n); put(x, sheet(int(.7 * SR), 58, .9, .16), .03, 1.); put(x, band(noise(int(.2 * SR)), 60, 900) * env(int(.2 * SR), .001, .03), .03, 1.1); put(x, clack(1150), .034, .7); put(x, clack(900), .075, .4)
    return norm(x, .9)
def ratchet(v):
    s = [1.15, .95, 1.25][v]; x = np.zeros(int(s * SR)); at = .03
    for stroke in range(2 if v != 1 else 1):
        for i in range([9, 14, 8][v]):
            put(x, modes(int(.02 * SR), [3300 * rng.uniform(.96, 1.04), 5200, 7400, 1500], [.002, .0015, .001, .004], [1, .7, .5, .6]), at, rng.uniform(.6, 1)); at += rng.uniform(.021, .034)
        at += .1; L = int(.16 * SR); put(x, band(noise(L), 300, 1700) * np.hanning(L), at, .16); put(x, clack(1700), at + .13, .7); at += .24
    return norm(x, .5)
def pump(v):
    s = 1.0; n = int(s * SR); k = np.arange(n) / SR
    x = band(noise(n), 700, 5200) * np.exp(-((k - .25) / .12) ** 2) + .55 * band(noise(n), 1800, 9000) * np.exp(-((k - .68) / .1) ** 2)
    put(x, clack(620), .42, .5); put(x, clack(520), .87, .35); L = int(.2 * SR); q = np.arange(L) / SR
    put(x, np.sin(2 * np.pi * (240 + 500 * q + v * 30) * q) * np.hanning(L), .18, .12); return norm(x, .45)
def burst():
    n = int(1.6 * SR); k = np.arange(n) / SR
    x = band(noise(n), 40, 7000) * np.exp(-k / .016) * 2.2 + np.sin(2 * np.pi * (120 * k - 90 * k * k)) * np.exp(-k / .06) * 1.5 + band(noise(n), 900, 7000) * np.exp(-k / .38) * .5 * np.clip(k / .03, 0, 1)
    for i in range(9): put(x, band(noise(int(.03 * SR)), 80, 900) * np.hanning(int(.03 * SR)), .25 + i * .105, .55 * .85 ** i)
    return norm(x, .95)
def hiss():
    n = int(2.4 * SR); k = np.arange(n) / SR
    return norm(band(noise(n), 1800, 9500) * np.clip(k / .02, 0, 1) * np.exp(-k / .75) * (.8 + .2 * slow(n, 22)) + .16 * np.sin(2 * np.pi * (2700 - 500 * k) * k) * np.exp(-k / .4), .55)
def pour():
    n = int(2.6 * SR); k = np.arange(n) / SR; x = band(noise(n), 500, 3000) * .22 * slow(n, 12)
    for _ in range(120):
        L = int(rng.uniform(.015, .05) * SR); q = np.arange(L) / SR; at = rng.uniform(0, 2.45); f = (240 + 210 * at) * rng.uniform(.8, 1.3)
        put(x, np.sin(2 * np.pi * (f * q + f * 3 * q * q)) * np.hanning(L), at, rng.uniform(.2, .8))
    return norm(x * np.clip(k / .1, 0, 1) * np.clip((2.6 - k) / .25, 0, 1), .5)

reg("starter", [starter(1.25, 175, 190, 9.2), starter(1.4, 170, 178, 8.6)], .75, 40, .02)
reg("starter_weak", [starter(2.0, 128, 84, 6.4, 1.)], .7, 30, .02)
reg("starter_click", [click()], .6, 14, .03)
reg("engine_catch", [catch()], .85, 60, .03)
reg("hood_open", [hood_open()], .7, 24, .04)
reg("hood_shut", [hood_shut()], .85, 34, .04)
reg("ratchet", [ratchet(0), ratchet(1), ratchet(2)], .5, 16, .05)
reg("air_pump", [pump(0), pump(1)], .5, 16, .05)
reg("tire_burst", [burst()], 1., 90, .04)
reg("hiss", [hiss()], .55, 20, .06)
reg("pour", [pour()], .5, 12, .06)
done(); print("ok")
