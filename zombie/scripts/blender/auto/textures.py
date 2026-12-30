"""The works' sixteen surfaces, 1024 px each, packed four by four into two pictures that Godot reads as texture arrays:
worn_a.webp  colour, roughness in alpha      worn_n.webp  normal in rg, height in b
Photographed ones are CC0 from Poly Haven (fetched with ph.py beside the scratch folder); the rest is drawn here.
usage: python3 -I textures.py <folder of Poly Haven downloads> <assets/auto>"""
import os, sys
import numpy as np
from PIL import Image, ImageFilter
N = 1024
SRC, OUT = sys.argv[1], sys.argv[2]

def pic(a, m, mode='RGB'):
    for ext in ('jpg', 'png'):
        p = os.path.join(SRC, a, m + '.' + ext)
        if os.path.exists(p): return np.asarray(Image.open(p).convert(mode).resize((N, N), Image.LANCZOS), np.float32) / 255
    raise FileNotFoundError(a + '/' + m)
def lum(c): return c @ np.array([0.3, 0.55, 0.15], np.float32)
def blur(a, r):
    """wraps round the edges"""
    f = np.fft.fft2(a); y = np.fft.fftfreq(N)[:, None]; x = np.fft.fftfreq(N)[None]
    return np.real(np.fft.ifft2(f * np.exp(-2 * (np.pi * r) ** 2 * (x * x + y * y)))).astype(np.float32)
def noise(seed, r):
    a = blur(np.random.default_rng(seed).standard_normal((N, N)).astype(np.float32), r); a -= a.mean(); return a / (a.std() + 1e-9)
def level(l, mean, sd):
    return np.clip((l - l.mean()) / (l.std() + 1e-6) * sd + mean, 0, 1)
def flat(l, r=90):
    """takes the big blotches out so that it does not repeat visibly"""
    return l - blur(l, r) * 0.75 + l.mean() * 0.75
def grey(l, tint=(1, 1, 1)): return np.clip(l[..., None] * np.array(tint, np.float32), 0, 1)
def from_height(h, k):
    dx = (np.roll(h, -1, 1) - np.roll(h, 1, 1)) * k; dy = (np.roll(h, -1, 0) - np.roll(h, 1, 0)) * k
    n = np.stack([-dx, dy, np.ones_like(h)], -1); n /= np.linalg.norm(n, axis=-1, keepdims=True)
    return n[..., :2] * 0.5 + 0.5
def srgb(l): return np.where(l <= 0.0031308, l * 12.92, 1.055 * np.maximum(l, 1e-6) ** (1 / 2.4) - 0.055)

def photo(a, col=None, rough=None, nk=1.0):
    c = pic(a, 'Diffuse'); arm = pic(a, 'arm'); n = pic(a, 'nor_gl'); h = pic(a, 'Displacement', 'L')
    c = col(c) if col else c
    r = arm[..., 1]; r = rough(r) if rough else r
    nn = np.clip((n[..., :2] - 0.5) * nk + 0.5, 0, 1)
    return c, r, nn, level(h, 0.5, 0.17)

def steel():
    c, r, n, h = photo('rusty_metal_sheet_1k', lambda c: grey(level(flat(lum(c)), 0.60, 0.075), (0.98, 0.985, 1.0)), lambda r: level(flat(r), 0.47, 0.09), 0.8)
    # drawn and ground: fine scratches one way
    s = noise(3, 0.7); s = np.real(np.fft.ifft2(np.fft.fft2(s) * np.exp(-2 * (np.pi * 14) ** 2 * np.fft.fftfreq(N)[None] ** 2))).astype(np.float32); s /= s.std()
    return np.clip(c + s[..., None] * 0.022, 0, 1), np.clip(r + s * 0.03, 0, 1), np.clip(n + np.stack([s * 0, s * 0.018], -1), 0, 1), h
def rust():
    return photo('rust_coarse_01_1k', lambda c: np.clip((c * 0.72 + lum(c)[..., None] * 0.16) * (1 + noise(8, 5)[..., None] * 0.10 + noise(9, 1.2)[..., None] * 0.09), 0, 1), lambda r: np.clip(r * 0.4 + 0.52, 0, 1), 1.5)
def paint():
    return photo('green_metal_rust_1k', lambda c: grey(level(flat(lum(c)), 0.735, 0.045)), lambda r: level(flat(r), 0.52, 0.09), 1.3)
def zinc():
    return photo('rusty_metal_sheet_1k', lambda c: np.clip(c * 0.74 + lum(c)[..., None] * 0.26, 0, 1), None, 1.2)
def timber(): return photo('rough_wood_1k', lambda c: np.clip(c * np.array([0.98, 0.92, 0.84]), 0, 1), None, 1.3)
def brick(): return photo('factory_brick_1k', lambda c: np.clip(c * np.array([0.86, 0.76, 0.72]), 0, 1), None, 1.2)
def concrete(): return photo('concrete_wall_007_1k', lambda c: np.clip(lum(c)[..., None] * 0.35 + c * 0.55, 0, 1), None, 1.2)
def rubber():
    c, r, n, h = photo('garage_floor_1k', lambda c: grey(level(flat(lum(c)), 0.215, 0.03), (1.0, 0.985, 0.96)), lambda r: level(r, 0.83, 0.05), 0.6)
    weave = np.sin(np.arange(N) / N * 2 * np.pi * 96)[None] * np.sin(np.arange(N) / N * 2 * np.pi * 96)[:, None] * 0.5
    return np.clip(c + weave[..., None] * 0.012, 0, 1), r, np.clip(n + (from_height(weave.astype(np.float32), 0.35) - 0.5), 0, 1), h
def brass():
    c, r, n, h = photo('rust_coarse_01_1k', None, None, 0.7); l = level(flat(lum(c)), 0.60, 0.10)
    return np.clip(grey(l, (1.12, 0.80, 0.50)) , 0, 1), level(flat(r), 0.42, 0.09), n, h
def cast():
    c, r, n, h = photo('concrete_wall_006_1k', lambda c: grey(level(flat(lum(c)), 0.36, 0.045), (1.0, 0.985, 0.97)), lambda r: level(r, 0.66, 0.06), 1.0)
    g = noise(21, 1.6); return np.clip(c + g[..., None] * 0.012, 0, 1), r, np.clip(n + (from_height(g, 0.12) - 0.5), 0, 1), h
def rock(): return photo('rock_face_03_1k', lambda c: grey(level(flat(lum(c)), 0.52, 0.12), (1.0, 0.985, 0.96)), None, 1.3)
def panel():
    """six by six cells with bus bars, a metre across, under dusty glass"""
    y, x = np.mgrid[0:N, 0:N].astype(np.float32) / N; u = (x * 6) % 1; v = (y * 6) % 1
    gap = np.maximum(np.abs(u - 0.5), np.abs(v - 0.5)); cell = (gap < 0.482) & (np.abs(u - 0.5) + np.abs(v - 0.5) < 0.93)
    bus = (np.abs(u - 0.25) < 0.012) | (np.abs(u - 0.75) < 0.012); fin = ((v * 40) % 1) < 0.16
    sh = noise(31, 26) * 0.012 + np.kron(np.random.default_rng(5).random((6, 6)), np.ones((171, 171)))[:N, :N] * 0.03
    c = np.zeros((N, N, 3), np.float32) + np.array([0.60, 0.61, 0.62]) * 0.75
    c[cell] = np.array([0.085, 0.115, 0.215]); c += (sh * cell)[..., None] * np.array([0.8, 1.0, 1.7]); c[cell & fin] += 0.035; c[cell & bus] = np.array([0.55, 0.56, 0.57])
    d = np.clip(noise(33, 40) * 0.5 + 0.5, 0, 1)[..., None] * 0.16; c = c * (1 - d) + np.array([0.46, 0.42, 0.35]) * d
    return np.clip(c, 0, 1), np.full((N, N), 0.12, np.float32) + d[..., 0] * 1.4, np.full((N, N, 2), 0.5, np.float32), np.full((N, N), 0.5, np.float32)
def rope():
    """three-strand lay: u round it, v along it"""
    y, x = np.mgrid[0:N, 0:N].astype(np.float32) / N; t = (x * 3 + y * 6) % 1; h = np.sin(t * np.pi) ** 0.6; f = np.sin((x * 3 + y * 6) * 2 * np.pi * 7 + np.sin(t * 6.28) * 2) * 0.12
    H = (h + f * h).astype(np.float32); c = grey(np.clip(0.34 + H * 0.30 + noise(41, 2) * 0.02, 0, 1), (1.0, 0.98, 0.95))
    return c, np.full((N, N), 0.6, np.float32), from_height(H, 5.0), H * 0.6
def earth(): return photo('gravel_floor_1k', lambda c: np.clip(c * 0.8, 0, 1), None, 1.2)
def melt():
    a = np.abs(noise(51, 16)) + np.abs(noise(52, 6)) * 0.45; h = np.clip(1.0 - a * 0.55, 0, 1).astype(np.float32); return grey(0.2 + h * 0.25), np.full((N, N), 0.8, np.float32), from_height(-h, 6.0), h
def lamp():
    h = np.full((N, N), 0.5, np.float32); return grey(h + 0.35), h * 0.5, np.full((N, N, 2), 0.5, np.float32), h

A = np.zeros((N * 4, N * 4, 4), np.uint8); B = np.zeros((N * 4, N * 4, 3), np.uint8)
for i, f in enumerate([steel, rust, paint, zinc, timber, brick, concrete, rubber, brass, cast, rock, panel, rope, earth, melt, lamp]):
    c, r, n, h = f(); y, x = i // 4 * N, i % 4 * N
    A[y:y + N, x:x + N, :3] = (np.clip(c, 0, 1) * 255 + 0.5).astype(np.uint8); A[y:y + N, x:x + N, 3] = (np.clip(r, 0.02, 1) * 255 + 0.5).astype(np.uint8)
    B[y:y + N, x:x + N, :2] = (np.clip(n, 0, 1) * 255 + 0.5).astype(np.uint8); B[y:y + N, x:x + N, 2] = (np.clip(h, 0, 1) * 255 + 0.5).astype(np.uint8)
    print(i, f.__name__, 'mean', np.round(c.reshape(-1, 3).mean(0), 2), 'rough', round(float(r.mean()), 2), flush=True)
Image.fromarray(A, 'RGBA').save(os.path.join(OUT, 'worn_a.webp'), quality=84, alpha_quality=80, method=5, exact=True)
Image.fromarray(B, 'RGB').save(os.path.join(OUT, 'worn_n.webp'), quality=88, method=5)
