"""bake_tiles.py [bark] [ground] : packs Poly Haven's tiling scans for the game.
  *_a.webp  colour (evened out so that the tile does not show) + height in alpha     *_n.webp  normal x, y, roughness
Ground layers lie two abreast in one picture per map (ground_a.<n>.webp), which Godot imports as an array."""
import os, sys
import numpy as np
from PIL import Image
from scipy.ndimage import gaussian_filter
Image.MAX_IMAGE_PIXELS = None
PH = os.environ.get('PH', '/tmp/claude-0/s/444904958188/scratchpad/ph') + '/'
A = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', '..', 'godot', 'assets', 'nature') + '/'


def lin(x): return np.where(x <= .04045, x / 12.92, ((x + .055) / 1.055) ** 2.4)
def srgb(x): x = np.clip(x, 0, 1); return np.where(x <= .0031308, x * 12.92, 1.055 * x ** (1 / 2.4) - .055)


def rd(asset, m, n, res='2k'):
    for e in ('jpg', 'png'):
        p = PH + '%s_tex/%s_%s.%s' % (asset, m, res, e)
        if os.path.exists(p):
            im = Image.open(p); im = im.convert('RGB') if im.mode not in ('I;16', 'I') else im
            a = np.asarray(im).astype(np.float32); a = a / (65535 if a.max() > 255 else 255)
            if a.shape[0] != n: a = np.stack([np.asarray(Image.fromarray(a[..., i]).resize((n, n), Image.LANCZOS)) for i in range(3)], -1) if a.ndim == 3 else np.asarray(Image.fromarray(a).resize((n, n), Image.LANCZOS))
            return a
    return None


def tile(asset, n, lum, sat=1.0, tint=(1, 1, 1), flat=.6, contrast=1.0, nk=1.0, rough=None):
    c = lin(rd(asset, 'Diffuse', n)); g = lambda x, s: gaussian_filter(x, (s, s, 0) if x.ndim == 3 else s, mode='wrap')
    low = g(c, n / 9); mean = c.mean((0, 1)); c = c * ((1 - flat) + flat * mean / np.maximum(low, 1e-4))         # patches lighter or darker than the rest show as a grid
    y = (c @ np.float32([.2126, .7152, .0722]))[..., None]; c = y + (c - y) * sat; c = c * np.float32(tint); y = (c @ np.float32([.2126, .7152, .0722]))[..., None]
    c = np.clip(c / np.maximum(y, 1e-4), 0, 4) * (np.maximum(y, 1e-4) / y.mean()) ** contrast; y = c @ np.float32([.2126, .7152, .0722]); c = c * lum / y.mean()
    h = rd(asset, 'Displacement', n)
    if h is None: h = c.mean(-1)
    h = h[..., 0] if h.ndim == 3 else h
    h = h - gaussian_filter(h, n / 6, mode='wrap'); a, b = np.percentile(h, [1, 99]); h = np.clip((h - a) / (b - a), 0, 1)
    nm = rd(asset, 'nor_gl', n)[..., :2] * 2 - 1; nm = np.clip(nm * nk, -.95, .95) * .5 + .5; r = rd(asset, 'Rough', n); r = r[..., 0] if r.ndim == 3 else r
    if rough: r = np.clip((r - r.mean()) * rough[1] + rough[0], 0.05, 1)
    return np.concatenate([srgb(c), h[..., None]], -1), np.concatenate([nm, r[..., None]], -1)


def u8(x): return (np.clip(x, 0, 1) * 255 + .5).astype(np.uint8)


def save(name, a, n, q=90, suffix=''):
    Image.fromarray(u8(a), 'RGBA').save(A + name + '_a%s.webp' % suffix, quality=q, method=4, alpha_quality=80); Image.fromarray(u8(n), 'RGB').save(A + name + '_n%s.webp' % suffix, quality=q, method=4)
    print(name, [round(os.path.getsize(A + name + x) / 1e6, 2) for x in ('_a%s.webp' % suffix, '_n%s.webp' % suffix)], 'MB', flush=True)


def grid(L):
    """layers two abreast, row by row: a WebP cannot be taller than 16383"""
    return np.concatenate([np.concatenate(L[i:i + 2], 1) for i in range(0, len(L), 2)])


BARK = {'bark_fir': ('bark_willow_02', dict(lum=.085, sat=.55, tint=(1, .97, .92), flat=.75, nk=1.3)), 'bark_pine': ('pine_bark', dict(lum=.095, sat=.62, tint=(1, .98, .95), flat=.6, nk=1.2)),
        'bark_leaf': ('japanese_sycamore', dict(lum=.26, sat=.5, flat=.55, contrast=1.15)), 'bark_dead': ('tree_bark_03', dict(lum=.17, sat=.45, tint=(1.02, 1, .98), flat=.7, nk=1.2))}
#                       metres per tile are in scripts/nature.gd
GROUND = [
    ('grass', 'forrest_ground_01', dict(lum=.075, sat=.75, tint=(.98, 1.04, .72), flat=.55, contrast=1.1)),
    ('needles', 'forest_leaves_04', dict(lum=.070, sat=.62, tint=(1.0, .97, .90), flat=.65, contrast=1.05)),
    ('moss', 'forest_leaves_02', dict(lum=.060, sat=.70, tint=(.90, 1.02, .80), flat=.55, contrast=1.05)),
    ('dirt', 'brown_mud_rocks_01', dict(lum=.085, sat=.85, tint=(1.08, 1, .9), flat=.6)),
    ('shore', 'river_small_rocks', dict(lum=.13, sat=.5, flat=.6)),
    ('rock', 'rock_face_03', dict(lum=.115, sat=.28, tint=(.97, 1, 1.03), flat=.6, contrast=1.15, nk=1.25)),
    ('asphalt', 'asphalt_02', dict(lum=.070, sat=.25, flat=.7, contrast=1.05)),
    ('gravel', 'rocky_trail', dict(lum=.135, sat=.5, flat=.6)),
    ('snow', 'snow_02', dict(lum=.62, sat=.6, flat=.8, contrast=.8)),
    ('cliff', 'aerial_rocks_02', dict(lum=.085, sat=.55, tint=(.95, 1, .95), flat=.45)),
]


if __name__ == '__main__':
    os.makedirs(A, exist_ok=True); what = sys.argv[1:] or ['bark', 'ground']
    if 'bark' in what:
        for k, (a, o) in BARK.items(): save(k, *tile(a, 2048, **o))
    if 'ground' in what:
        n = int(os.environ.get('GROUND', '2048')); L = [tile(a, n, **o) for _, a, o in GROUND]; save('ground', grid([x[0] for x in L]), grid([x[1] for x in L]), 82, '.%d' % len(GROUND))
