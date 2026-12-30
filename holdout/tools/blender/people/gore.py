"""What the dead have been through. python gore.py [size]
 goreC  what is inside the wounds
 goreN  r, g normals; b how far inside a wound's edge (half = the edge); a which wound (0..7)"""
import sys, os
from scipy.ndimage import distance_transform_edt
os.environ['SURF_SIZE'] = sys.argv[1] if len(sys.argv) > 1 else '1024'
from surf import *
W = [  # centre, radii (x, y, z), sides: a rough ellipsoid laid on the body
  ((.034, 1.606, .088), (.026, .023, .05)),       # 0 cheek torn open to the teeth
  ((-.05, 1.725, .055), (.034, .034, .05)),       # 1 temple and scalp
  ((-.045, 1.53, .01), (.045, .045, .06)),        # 2 bitten neck
  ((.185, 1.36, .02), (.055, .06, .06)),          # 3 shoulder
  ((-.085, 1.245, .10), (.075, .075, .09)),       # 4 ribs
  ((.045, 1.06, .11), (.075, .062, .09)),         # 5 belly
  ((-.205, 1.03, .02), (.05, .085, .045)),        # 6 forearm to the bone
  ((.10, .62, .05), (.062, .10, .07))]            # 7 thigh
wob = (fbm(p * 24, 4, 3) - .5) * 1.5 + (ridge(p * 70, 2, 6) - .5) * .4
D = np.stack([(1 - np.linalg.norm((p - np.array(c, np.float32)) / np.array(r, np.float32), axis=1) + wob * (.75 if k > 1 else .5)) * min(r[:2]) for k, (c, r) in enumerate(W)], 1)
idx = D.argmax(1); d = D.max(1)
# ---- inside: skin's cut edge, yellow fat, muscle fibres, then bone and dark hollows
fdir = np.stack([p[:, 0] * 260, p[:, 1] * 38, p[:, 2] * 260], 1); fdir[idx == 4] = (np.stack([p[:, 0] * 40, (p[:, 1] - ax * .5) * 240, p[:, 2] * 40], 1))[idx == 4]; fdir[idx <= 1] = (np.stack([p[:, 0] * 150, (p[:, 1] + p[:, 2] * .6) * 300, p[:, 2] * 60], 1))[idx <= 1]
warp = (np.stack([fbm(p * 45, 2, 11), fbm(p * 45, 2, 12), fbm(p * 45, 2, 13)], 1) - .5) * 2.4
fib = ridge(fdir + warp, 3, 15); clot = fbm(p * 75, 4, 19); deep = sm(.004, .022, d)
col = np.stack([.085 + .15 * fib ** 2, .011 + .026 * fib ** 2, .010 + .018 * fib ** 2], 1); hg = -.0028 * sm(-.0006, .0045, d) - .002 * deep + (fib - .5) * .0013
def lay(k, c, h=0.):
    global col, hg
    col = col * (1 - k[:, None]) + np.asarray(c, np.float32) * k[:, None]; hg = hg + h * k
fat = sm(.0002, .0014, d) * sm(.0065, .0025, d) * sm(.38, .6, vn(p * 210, 21) * .6 + .4 * vn(p * 60, 23)) * np.where(idx <= 1, .45, 1); lay(fat * .85, (.30, .15, .055), .0011)
lay(sm(.5, .72, clot) * sm(.001, .004, d) * .85, (.075, .008, .008), .0009)
# ribs under the chest wound
ry = p[:, 1] + ax * .42 + (fbm(p * 14, 2, 25) - .5) * .008; rib = np.cos(ry * 2 * np.pi / .031) * .5 + .5; k4 = (idx == 4) * sm(.009, .017, d)
lay(k4 * sm(.42, .1, rib), (.028, .004, .005), -.004); lay(k4 * sm(.55, .85, rib) * (.55 + .45 * vn(p * 90, 27)), (.36, .20, .115), .0025)
# bone in the forearm, skull at the temple
b6 = (idx == 6) * sm(.012, .019, d) * sm(.014, .007, abs(ax - .205 + (p[:, 1] - 1.03) * .05)); lay(b6, (.42, .27, .16), .004); lay(b6 * sm(.62, .8, ridge(p * np.array([200, 30, 200]), 2, 29)) * .7, (.25, .09, .06), -.0005)
b1 = (idx == 1) * sm(.009, .013, d + (vn(p * 120, 30) - .5) * .004); lay(b1, (.40, .27, .165), .0012); lay(b1 * sm(.965, .99, 1 - abs(2 * vn(p * 55, 31) - 1)), (.06, .015, .012), -.0012)
# gut in the belly
gx = p[:, 0] * 1.0 + np.sin(p[:, 1] * 95 + 1.1) * .011; gut = abs(np.sin((p[:, 1] + np.sin(p[:, 0] * 70) * .007) * np.pi / .017)); k5 = (idx == 5) * sm(.012, .018, d)
lay(k5, (.19, .045, .037)); lay(k5 * sm(.35, 0., gut), (.04, .004, .005), -.0035); lay(k5 * sm(.8, 1., gut) * .5, (.30, .10, .075), .0015)
# teeth and gum behind the torn cheek
arc = np.arctan2(p[:, 0], p[:, 2] - .055) * .046; yy = p[:, 1]; k0 = (idx == 0) * sm(.0035, .0055, d)
lay(k0, (.12, .012, .012), -.002)
for y0, y1, pit in ((1.6065, 1.6175, .0074), (1.5945, 1.6050, .0066)):
    c = (arc / pit) % 1 - .5; m = sm(.46, .38, abs(c)) * sm(y0 - .0006, y0 + .0008, yy) * sm(y1 + .0002, y1 - .0014, yy)
    up = (yy - y0) / (y1 - y0) if y0 > 1.6 else (y1 - yy) / (y1 - y0); lay(k0 * m, np.stack([.46 - .24 * up, .34 - .24 * up, .17 - .13 * up], 1), .0035 * 1)
    gy = y1 if y0 > 1.6 else y0; lay(k0 * g(yy, gy + (.0022 if y0 > 1.6 else -.0022), .0022) * .9, (.16, .025, .022), .0015)
lay(sm(.0012, .0, d) * sm(-.001, 0, d) * .9, (.10, .012, .01))
lay(sm(.45, .75, fbm(p * 38, 4, 37)) * .6, (.05, .006, .006))
col *= (.55 + .45 * sm(0, .005, d))[:, None] * (.8 + .4 * vn(p * 33, 33))[:, None]
# dried blood run down from the edge
hg += -.0004 * sm(-.004, 0, d) + sm(-.0035, -.0005, d) * sm(.0012, -.0005, d) * .0016
nm = nmap(hg, im, cov, .8); e = np.clip(d / .05, -.5, .5) + .5
col = np.clip(col, 0, 1); col = np.where(col < .0031308, col * 12.92, 1.055 * col ** (1 / 2.4) - .055)
out('goreC', col, 84, 8)
lab = np.zeros((S, S), int); lab.ravel()[I] = idx; near = distance_transform_edt(cov == 0, return_distances=False, return_indices=True); lab = lab[near[0], near[1]]
a = np.zeros((S, S, 3), np.float32); a.reshape(-1, 3)[I] = np.concatenate([nm[:, :2] * .5 + .5, e[:, None]], 1); a = dilate(a, cov, 8); a[(a.sum(2) == 0)] = (.5, .5, 0)
save('goreN', np.concatenate([a, (lab[..., None] + .5) / 8], 2), 88)
