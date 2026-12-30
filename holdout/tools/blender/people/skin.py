"""Skin, living and dead, painted on the body in 3D. python skin.py [size]
 skinC  colour as a multiple of the person's own tone (128 = 1)
 skinN  normals (r, g) and pits: how closed-in a point is (b)
 skinM  r roughness, g brow hairs, b stubble
 goreC  torn flesh, bone, clots, bruises
 goreN  normals (r, g) and how near a wound's edge (b, half = the edge)"""
import sys, os
from scipy.spatial import cKDTree
from PIL import Image, ImageDraw
os.environ['SURF_SIZE'] = sys.argv[1] if len(sys.argv) > 1 else '2048'
from surf import *
# ---------------------------------------------------------------- pores: real pits scattered over the skin
def scatter(dens):  # dens: per texel, points per mm^2
    area = lu * lv / S / S * 1e6; e = np.clip(dens * area, 0, 1); k = rs.rand(len(I)) < e; return p[k]
print('pores', flush=True)
nose = g(ax, 0, .017) * g(y, 1.645, .022) * sm(.09, .115, z); cheekz = g(ax, .035, .022) * g(y, 1.645, .024) * face
def pits(dens, r0, r1, where=None):
    c = scatter(dens); r = r0 + (r1 - r0) * rs.rand(len(c)); d, i = cKDTree(c).query(p, distance_upper_bound=r1 * 2, workers=2); ok = np.isfinite(d); o = np.zeros(len(p), np.float32); o[ok] = np.exp(-(d[ok] / r[i[ok]]) ** 2 * 1.5); return o
fine = pits(np.where(head > .4, .9, .28), .00035, .0006); big = pits(.35 * np.clip(nose + cheekz * .9 + face * .12, 0, 1), .0005, .0009)
# ---------------------------------------------------------------- creases, in metres of depth
print('creases', flush=True)
cre = np.zeros(len(p), np.float32)
def line(pts, w, d, warp=.0025, taper=True, sym=True, s=0):
    global cre
    q = (mir if sym else p) + (np.stack([fbm(q3 * 60, 2, s + 1), fbm(q3 * 60, 2, s + 2), fbm(q3 * 60, 2, s + 3)], 1) - .5) * warp * 2
    r, t = seg(q, pts, None); k = np.maximum(np.sin(np.clip(t, 0, 1) * np.pi), 0) ** .6 if taper else 1; cre -= d * k * (np.exp(-(r / w) ** 2) - .35 * np.exp(-((r - w * 1.8) / w) ** 2)) * (head + neck > .3)
fh = sm(1.703, 1.715, y) * sm(1.752, 1.738, y) * sm(.055, .03, ax) * face
wy = y + (fbm(q3 * 28, 2, 3) - .5) * .014 + ax * ax * 1.6
cre -= .00035 * fh * (np.cos(wy * 2 * np.pi / .0088) * .5 + .5) ** 5 * (.4 + .6 * vn(q3 * 35, 9))
line([(.0145, 1.647, .118), (.0215, 1.636, .1135), (.0268, 1.621, .108), (.0275, 1.611, .105)], .0017, .00055, s=11)      # nose to mouth
line([(.0262, 1.6085, .107), (.027, 1.598, .104)], .0012, .0004, s=15)
for a, b in ((.0, .0), (.35, .0025), (-.35, -.0025), (.7, .005)):                                                        # crow's feet
    line([(.0455, 1.683 + b, .0845), (.052, 1.683 + b + a * .009, .077), (.0575, 1.6825 + b + a * .017, .069)], .0007, .00028, .0012, s=int(20 + a * 10))
line([(.018, 1.674, .099), (.026, 1.6685, .1), (.037, 1.67, .0965)], .001, .0003, s=31); line([(.0165, 1.671, .101), (.024, 1.6635, .1015), (.035, 1.6635, .0985)], .0012, .00022, s=33)
line([(.0052, 1.698, .1165), (.0062, 1.707, .1165)], .0011, .00045, s=35); line([(.02, 1.6945, .0995), (.031, 1.6975, .0995), (.042, 1.6925, .0925)], .0009, .00035, s=37)   # frown, lid fold
line([(.0, 1.5885, .117), (.012, 1.5895, .1155), (.019, 1.5925, .111)], .0025, .0005, taper=False, s=39)
nk = sm(1.555, 1.535, y) * sm(1.475, 1.5, y) * neck
cre -= .0005 * nk * g(((y + fbm(q3 * 22, 2, 5) * .012 + z * .18) % .023) - .0115, 0, .0017) * (.3 + .7 * vn(q3 * 25, 6))
lipv = lip * .00022 * (np.cos((x + (fbm(q3 * 150, 2, 7) - .5) * .003) * 2 * np.pi / .0021) - .6); cre += lipv
# hands: knuckles, tendons, the net of fine lines
net = ridge(q3 * np.array([420, 420, 420]), 2, 12); cre -= (.00009 + .00007 * hand) * net ** 3 * (1 - lip)
jt = sm(.9, .86, y) * hand; cre -= .00035 * jt * g(((y + fbm(q3 * 90, 2, 8) * .002) % .0062) - .0031, 0, .0007) * sm(.35, .7, vn(np.stack([y * 34, y * 0, x * 0], 1) + 2.2, 4))
vein = ridge(q3 * np.array([38, 13, 38]), 2, 14); vk = sm(.86, .97, vein) * (fore * .8 + hand * .7 * sm(.85, .9, y)); cre += vk * .0005
bumpy = (fbm(q3 * 330, 3, 16) - .5) * .00016 + (fbm(q3 * 90, 2, 17) - .5) * .00022
hgt = cre + bumpy - fine * .00013 - big * .00022
# ---------------------------------------------------------------- colour, as a multiple of the tone
print('colour', flush=True)
C = np.ones((len(p), 3), np.float32)
def mul(k, rgb): global C; C = C * (1 + k[:, None] * (np.array(rgb, np.float32) - 1))
blood = fbm(q3 * 30, 4, 21); mel = fbm(q3 * 55, 4, 25); wide = fbm(q3 * 11, 2, 28)
C *= (1 + (wide - .5) * .22)[:, None]; mul(np.clip((blood - .42) * 1.8, 0, 1), (1.03, .9, .885)); mul(np.clip((.5 - blood) * 1.6, 0, 1), (.98, 1.05, 1.03)); mul(np.clip((mel - .5) * 2, 0, 1), (.9, .85, .78))
cheek = g(y, 1.647, .019) * g(ax, .043, .018) * face; mul(np.clip(cheek * .8 + nose * .75 + ear * .7 + g(y, 1.577, .011) * g(ax, 0, .016) * face * .4, 0, 1), (1.1, .74, .72))
sock = np.exp(-((ax - .029) / .017) ** 2 - ((y - 1.676) / .0095) ** 2) * face; mul(np.clip(sock * .8, 0, 1), (.82, .72, .77)); lid = np.exp(-((ax - .031) / .02) ** 2 - ((y - 1.6925) / .0055) ** 2) * face; mul(lid * .55, (.92, .78, .76))
de = np.linalg.norm(mir - E, axis=1); rim = sm(.0205, .0178, de) * face; mul(rim * .85, (.78, .5, .46))
mul(sm(.35, .8, lip), (.86, .55, .56)); mul(sm(.2, .5, lip) * sm(.85, .5, lip), (.93, .78, .76)); mul(g(y, 1.608, .0014) * g(ax, 0, .024) * face * sm(.108, .114, z), (.45, .28, .28))
mul(np.clip(jt * sm(.62, .8, vn(np.stack([y * 34, y * 0, x * 0], 1) + 2.2, 4)) + sm(.87, .9, y) * sm(.93, .9, y) * hand * sm(0, .5, n[:, 0] * np.sign(x)) * .7, 0, 1) * .6, (1.04, .8, .78))
mul(g(y, 1.15, .03) * fore * sm(.2, -.4, n[:, 2]) * .6, (1.0, .78, .76)); mul(vk * .55, (.86, .93, .98)); mul(foot * .25, (1.02, .85, .83))
mul(np.clip(fine * .22 + big * .5, 0, 1), (.8, .7, .66)); mul(np.clip(-cre / .0006, 0, 1) * .4, (.82, .7, .66))
fr = pits(.012 * (.25 + face * 1.6 + fore * .7 + upper * .5) * sm(.35, .65, vn(q3 * 18, 31)), .0006, .0012); mul(fr * .55, (.8, .67, .54)); mo = pits(np.full(len(p), .00022), .0009, .0017); mul(np.clip(mo * 1.6, 0, 1), (.36, .26, .22)); hgt += np.clip(mo * 1.5, 0, 1) * .0004
# ---------------------------------------------------------------- hair in the skin: strokes drawn in the texture at 2x
print('hairs', flush=True)
fr_ = np.where((head > .5) & (z > .05) & (n[:, 2] > .1) & (abs(y - 1.7) < .03))[0]; tree = cKDTree(p[fr_][:, :2]); uvI = np.stack([I % S, I // S], 1)[fr_].astype(np.float32)
big_ = Image.new('L', (S * 2, S * 2)); dr = ImageDraw.Draw(big_)
def stroke(pts, w, v):
    d, i = tree.query(pts[:, :2]); u = uvI[i] * 2
    if d.max() < .002 and np.abs(np.diff(u, axis=0)).max() < 60: dr.line([tuple(a) for a in u], fill=int(v), width=int(w))
for s in (1, -1):
    for k in range(300):
        t = rs.rand() ** .85; a = rs.normal(0, .36) if abs(rs.rand()) < 2 else 0; a = np.clip(a, -1, 1)
        bx = .0125 + t * .0375; by = 1.7003 + .0052 * np.sin(min(1, t * 1.3) * np.pi * .62) - .0052 * sm(.6, 1, t); w = .0044 * (1 - .72 * t) * (.55 + .45 * sm(0, .1, t))
        c = np.array([bx, by + a * w, .11 - .025 * t - 2.2 * bx * bx]); an = (1.15 - 1.05 * sm(0, .3, t)) - a * .55 + rs.normal(0, .13); l = .0062 * (.6 + .6 * rs.rand())
        q = np.stack([c + np.array([np.cos(an), np.sin(an) * .8, -.35]) * l * j / 4 + np.array([0, -.0009, 0]) * (j / 4) ** 2 for j in range(5)]); q[:, 0] *= s; stroke(q, 1 if S < 2048 else rs.choice([1, 1, 2]), 150 + rs.rand() * 105)
brow = np.asarray(big_.resize((S, S), Image.BOX), np.float32).ravel()[I] / 255; brow = np.clip(brow * 1.25, 0, 1); hgt += brow * .0004
st = pits(np.where(head > .3, 1.5, .0), .00016, .00032)
jaw = head * sm(1.632, 1.617, y + ax * -.25) * sm(-.01, .035, z) * sm(1.545, 1.56, y) + g(ax, 0, .024) * g(y, 1.6245, .0052) * face; jaw = np.clip(jaw, 0, 1) * (1 - sm(.15, .4, lip)) * sm(-.0002, .0, .0001 + abs(y - 1.608) - .0035 * (ax < .026)); stub = jaw * (st * .85 + .28 * vn(q3 * 60, 41))
rough = .62 - .13 * nose - .07 * fh + .06 * fine - .16 * sm(.3, .7, lip) + .05 * (blood - .5) + .07 * hand
nm = nmap(hgt, im, cov); hf = full(hgt); pit = np.clip((blur(hf[..., None], 5)[..., 0] - hf).ravel()[I] / .0005, 0, 1)
out('skinC', np.clip(C / 2, 0, 1), 86, fill=.5); out('skinN', np.concatenate([nm[:, :2] * .5 + .5, 1 - pit[:, None]], 1), 90, fill=(.5, .5, 1)); out('skinM', np.stack([rough, brow, stub], 1), 84, fill=(.62, 0, 0))
np.savez(OUT + '/skin_tmp.npz', I=I, p=p.astype(np.float32), n=n.astype(np.float32), hgt=hgt, lu=lu, lv=lv)
