"""Wear for weapons, tiling: scratches (r), smudges and dust (g), chipped paint (b). python wear.py [size]"""
import sys, numpy as np
from PIL import Image, ImageDraw
from common import ART
N = int(sys.argv[1]) if len(sys.argv) > 1 else 512; S = N * 3; rs = np.random.RandomState(11)
def noise(f, seed, ex=1.8):
    r = np.random.RandomState(seed); q = np.hypot(*np.meshgrid(np.fft.fftfreq(N) * N, np.fft.fftfreq(N) * N)); a = np.fft.ifft2(np.fft.fft2(r.randn(N, N)) * np.exp(-(q / f) ** 2) / np.maximum(q, 2) ** (ex - 1)).real; return np.argsort(np.argsort(a.ravel())).reshape(N, N) / N / N
def lines(n, L, wd, spread, val):
    im = Image.new('L', (S, S)); d = ImageDraw.Draw(im)
    for _ in range(n):
        x, y = rs.rand(2) * S; a = rs.normal(0, spread) + (rs.rand() < .25) * rs.rand() * 3.1; l = S * L * rs.lognormal(0, .6); b = rs.normal(0, .25); p = [(x + np.cos(a + b * t) * l * t, y + np.sin(a + b * t) * l * t) for t in np.linspace(0, 1, 9)]; v = int(rs.uniform(*val))
        for ox in (-S, 0, S):
            for oy in (-S, 0, S): d.line([(u + ox, w + oy) for u, w in p], v, wd)
    return np.asarray(im.resize((N, N), Image.LANCZOS)) / 255.
r = np.maximum(np.maximum(lines(420, .05, 2, .5, (60, 190)), lines(60, .16, 3, .35, (110, 255))), lines(900, .02, 2, 1.6, (30, 110))) * (.35 + .65 * (noise(6, 1) > .45))
g = np.clip(.55 * noise(9, 2) + .3 * noise(60, 3) + .3 * (noise(26, 4) > .86), 0, 1); b = np.clip((.6 * noise(26, 5) + .4 * noise(110, 6)), 0, 1)
im = Image.fromarray((np.clip(np.dstack([r, g, b]), 0, 1) * 255).astype(np.uint8)); im.save(ART + '/wearM.webp', quality=72, method=6); import os; print('wearM', os.path.getsize(ART + '/wearM.webp') // 1024, 'KB')
