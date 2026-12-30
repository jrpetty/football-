"""Skin seen from inside one's own eyes, tiling (about 6 cm): the fine criss-cross of
creases as a normal (r,g) and mottling with a few dark hairs' roots (b)."""
import os, numpy as np
from PIL import Image
from scipy.spatial import cKDTree
from common import ART
N = 512; rs = np.random.RandomState(4)
def cells(m, sq):
    p = rs.rand(m, 2) * [1, sq]; q = np.concatenate([p + [i, j * sq] for i in (-1, 0, 1) for j in (-1, 0, 1)]); y, x = np.mgrid[0:N, 0:N] / N; d, _ = cKDTree(q).query(np.stack([x.ravel(), y.ravel() * sq], 1), k=2); return ((d[:, 1] - d[:, 0]) * m ** .5).reshape(N, N)
def low(f, s):
    r = np.random.RandomState(s); k = np.fft.fftfreq(N) * N; q = np.hypot(k[:, None], k[None]); a = np.fft.ifft2(np.fft.fft2(r.randn(N, N)) * np.exp(-(q / f) ** 2)).real; return a / a.std()
h = 1.0 * np.tanh(cells(1500, 1.5) * 3.2) + .75 * np.tanh(cells(420, .7) * 4.5) + .12 * low(90, 2) + .35 * low(7, 3)
g = lambda a: np.stack([np.roll(a, -1, 1) - np.roll(a, 1, 1), np.roll(a, -1, 0) - np.roll(a, 1, 0)], -1)
t = np.clip(-g(h) * .55 * [1, -1], -1, 1); mot = np.clip(.5 + .13 * low(5, 5) + .08 * low(28, 6) + .10 * (np.tanh(cells(1500, 1.5) * 3) - .6), 0, 1)
im = Image.fromarray((np.dstack([t * .5 + .5, mot]) * 255 + .5).astype(np.uint8)); im.save(ART + '/pores.webp', quality=66, method=6); print('pores', os.path.getsize(ART + '/pores.webp') // 1024, 'KB')
