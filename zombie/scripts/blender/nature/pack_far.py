"""pack_far.py <dir> : turns the pictures nature_bake.gd took into the far-tree atlases, one layer per kind of tree.
far_a: colour + coverage, far_n: normal x y (in the picture's own frame), openness, leaf."""
import glob, os, shutil, sys
import numpy as np
from PIL import Image
Image.MAX_IMAGE_PIXELS = None
D = sys.argv[1]; A = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', '..', 'godot', 'assets', 'nature'); K = 4


def lin(x): return np.where(x <= .04045, x / 12.92, ((x + .055) / 1.055) ** 2.4)
def srgb(x): x = np.clip(x, 0, 1); return np.where(x <= .0031308, x * 12.92, 1.055 * x ** (1 / 2.4) - .055)


def down(a, w): h, W, c = a.shape; b = (a * w).reshape(h // K, K, W // K, K, c).sum((1, 3)); n = w.reshape(h // K, K, W // K, K, 1).sum((1, 3)); return b / np.maximum(n, 1e-6), n / K / K


def bleed(a, w):
    """fills what is not covered with the colour of what is, coarser and coarser"""
    if min(a.shape[:2]) <= 2: return np.where(w > 0, a, a[w[..., 0] > 0].mean(0) if (w > 0).any() else .5)
    h, W = a.shape[0] // 2 * 2, a.shape[1] // 2 * 2; b = (a * w)[:h, :W].reshape(h // 2, 2, W // 2, 2, -1).sum((1, 3)); n = w[:h, :W].reshape(h // 2, 2, W // 2, 2, 1).sum((1, 3)); b = b / np.maximum(n, 1e-6)
    c = bleed(b, (n > 0).astype(np.float32)); up = c.repeat(2, 0).repeat(2, 1); up = np.pad(up, ((0, a.shape[0] - h), (0, a.shape[1] - W), (0, 0)), 'edge'); return np.where(w > 0, a, up)


n = len(glob.glob(D + '/far*_0.png')); Ca = []; Cn = []
for v in range(n):
    p = [np.asarray(Image.open('%s/far%d_%d.png' % (D, v, m)).convert('RGBA')).astype(np.float32) / 255 for m in range(3)]; w = (p[0][..., 3:] > .5).astype(np.float32)
    c, cov = down(lin(p[0][..., :3]), w); q, _ = down(lin(p[1][..., :3]) * 2 - 1, w); q /= np.maximum(1e-3, np.linalg.norm(q, axis=2, keepdims=True)); m, _ = down(lin(p[2][..., :2]), w); W = (cov > .02).astype(np.float32)
    c = bleed(c, W); q = bleed(q[..., :2] * .5 + .5, W); m = bleed(m, W); Ca.append(np.concatenate([srgb(c), cov], 2)); Cn.append(np.concatenate([q, m], 2)); print(v, 'coverage', round(float(cov.mean()), 3), 'mean', c[W[..., 0] > 0].mean(0).round(3))
for k, L in (('a', Ca), ('n', Cn)):
    f = '%s/far_%s.%d.webp' % (A, k, n); Image.fromarray((np.clip(np.concatenate(L), 0, 1) * 255 + .5).astype(np.uint8), 'RGBA').save(f, quality=90, method=5, alpha_quality=95, exact=True); print(f, os.path.getsize(f) // 1000, 'kB')
shutil.copy(D + '/far.json', A + '/far.json')
