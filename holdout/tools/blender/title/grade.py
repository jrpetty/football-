"""Fog, light shafts, bloom and colour for the two layers, and the files the
game uses: python grade.py RENDERDIR ARTDIR [preview.jpg]"""
import sys, OpenEXR, numpy as np
from PIL import Image
from scipy.ndimage import gaussian_filter as gf, map_coordinates, minimum_filter
OUT, ART = sys.argv[1:3]
def read(l):
    q = {}
    for p in OpenEXR.File(f'{OUT}/{l}.exr').parts: q.update({k: v.pixels.astype(np.float32) for k, v in p.channels.items()})
    return q['ViewLayer.Combined'], q['ViewLayer.Depth.Z']
c, z = read('back'); H, W = z.shape; solid = np.clip(c[..., 3:], 0, 1); c = c[..., :3] / np.maximum(solid, 1e-3); blur = lambda a, s: np.stack([gf(a[..., k], s) for k in range(a.shape[2])], -1)
sm = lambda a, b, x: (lambda t: t * t * (3 - 2 * t))(np.clip((x - a) / (b - a), 0, 1))
yy, xx = np.mgrid[0:H, 0:W].astype(np.float32); u = xx / W; v = yy / H; SUN = np.array([.565, .50])
rng = np.random.RandomState(3)
def clouds(oct_, sx, sy, seed):
    r = np.random.RandomState(seed); o = np.zeros((H, W), np.float32); a = 1.; t = 0
    for i in range(oct_): n = r.rand(int(sy * 2 ** i) + 3, int(sx * 2 ** i) + 3).astype(np.float32); o += a * map_coordinates(n, [v * sy * 2 ** i + 1, u * sx * 2 ** i + 1], order=3, mode='reflect'); t += a; a *= .52
    return o / t
d = np.hypot((u - SUN[0]) * W / H, v - SUN[1]); sky = z > 1e5
# along an edge the depth is of one thing or the other: what is solid takes its neighbour's
zs = np.where(sky, minimum_filter(z, 5), z)
el = np.maximum(.457 - v, 0) * .614; world = np.stack([np.interp(el, [0, .06, .16, .32, 1], k) for k in ((.62, .52, .24, .075, .02), (.235, .2, .13, .078, .035), (.085, .09, .10, .095, .06))], -1) * .8; ground = c
# the sky: banks of cloud lit from below by the last sun
cl = clouds(7, 3.2, 9, 5); band = sm(.42, .62, cl + (v - .25) * .25); warm = np.exp(-d * 3.2)
c = world * (.42 + .75 * sm(.0, .55, v) * np.exp(-d * .55))[..., None]; skyc = c * (1 - .6 * band[..., None]) + band[..., None] * (warm[..., None] * np.array([1.5, .46, .16]) + np.array([.035, .035, .045])); c = skyc
c += (np.exp(-(d / .028) ** 2)[..., None] * np.array([9., 4., 1.5]) + np.exp(-d * 9)[..., None] * np.array([1.6, .55, .18]))
# fog by distance, thicker near the ground, glowing toward the sun
f = 1 - np.exp(-np.maximum(np.where(zs > 1e5, 400, zs) - 9, 0) / 74); wisps = clouds(5, 5, 14, 9); f = np.clip(f * (.72 + .6 * wisps), 0, .965); f = np.where(zs > 95, np.minimum(f, .30 + .26 * sm(95, 260, zs) + .4 * sm(.36, .52, v)), f)
haze = np.exp(-np.maximum(.56 - v, 0) / .05) * .8
fogc = np.array([.105, .062, .052]) + np.exp(-d * 2.6)[..., None] * np.array([.95, .32, .10]); fog = lambda c, f: c * (1 - f[..., None]) + fogc * f[..., None]; c = fog(c, haze) * (1 - solid) + fog(ground, f) * solid
# shafts: what the sun gets past, smeared away from it
br = (1 - solid[..., 0]) * np.exp(-d * 4.5) * (1 - .6 * band); acc = np.zeros_like(br); n = 48
for i in range(n): k = 1 - i / n * .62; acc += map_coordinates(br, [(SUN[1] + (v - SUN[1]) * k) * H, (SUN[0] + (u - SUN[0]) * k) * W], order=1, mode='nearest') * (.965 ** i)
c += (acc / n)[..., None] * np.array([1.0, .40, .15]) * .8
def bloom(c, t, k): h = np.maximum(c - t, 0); return c + k * sum(blur(h, W * s) for s in (.004, .013, .04)) / 3
def tone(c): c = c * .92; return np.clip((c * (2.51 * c + .03)) / (c * (2.43 * c + .59) + .14), 0, 1)
srgb = lambda c: np.where(c <= .0031308, c * 12.92, 1.055 * np.power(np.maximum(c, 1e-6), 1 / 2.4) - .055)
back = srgb(tone(bloom(c, 1.0, .8)))
q, _ = read('front'); a = np.clip(q[..., 3], 0, 1); p = q[..., :3]; p = p + .012 * a[..., None] * np.array([1, .5, .3]); gl = sum(blur(np.maximum(p - 1.2, 0), W * s) for s in (.003, .012, .035)) * .5
A = np.clip(a + gl.max(-1) * .8, 0, 1); col = (p + gl) / np.maximum(A, 1e-4)[..., None]; front = srgb(tone(col))
grain = rng.normal(0, .004, (H, W, 1)); back = np.clip(back + grain, 0, 1)
B = Image.fromarray((back * 255 + .5).astype(np.uint8)); F = Image.fromarray((np.dstack([front, A]) * 255 + .5).astype(np.uint8), 'RGBA')
import os; os.makedirs(ART, exist_ok=True); B.save(ART + '/back.webp', quality=93, method=6); F.save(ART + '/front.webp', quality=90, method=6, alpha_quality=92); print({f: os.path.getsize(f'{ART}/{f}') // 1024 for f in ('back.webp', 'front.webp')}, 'KB')
if len(sys.argv) > 3: P = B.convert('RGBA'); P.alpha_composite(F); P.convert('RGB').save(sys.argv[3], quality=93)
