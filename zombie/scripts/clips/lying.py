"""Poses of bodies on the ground, worked over in the baked clips (godot/characters/data/body_clips.bin + body.json).

 1. No limb goes into the ground: in every clip that lies, falls, crawls or gets up, shoulders, hips, elbows, wrists, fingertips, knees,
    ankles and toes that were baked below the floor are swung up onto it about the joint above them.
 2. Four poses made from the lying ones: drag_back / drag_front, held up by the ankles with the arms trailing past the
    head, and laid_back / laid_front, the same body let go. In these the ankles are the origin.

Run again at will: what is above the ground already stays as it is, and the poses are written over.    python3 lying.py
A clip is a block of rows, one per frame; a row holds 18 bones x (rotation xyzw, position xyz + spare)."""
import json, os
import numpy as np
D = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../godot/characters/data/")
meta = json.load(open(D + "body.json")); W, H = meta["clipTex"]["w"], meta["clipTex"]["h"]
tex = np.fromfile(D + "body_clips.bin", np.float32).reshape(H, W, 4).copy()
LYING = ("death_", "lie_", "rise_", "fall_", "drop_", "crawl", "feed", "slump")
# root joint, the bones below it in order, how high each joint must be, then the far end of the last bone and its height
CHAINS = [((5, 6, 7), (.055, .04), (0, -.17, .01), .02), ((8, 9, 10), (.055, .04), (0, -.17, .01), .02),
          ((11, 12, 13), (.065, .06), (0, -.06, .15), .02), ((14, 15, 16), (.065, .06), (0, -.06, .15), .02)]

def rot(q, v): v = np.asarray(v, float); u = q[:3]; return v + 2 * np.cross(u, np.cross(u, v) + q[3] * v)
def mul(a, b): return np.array([*(a[3] * b[:3] + b[3] * a[:3] + np.cross(a[:3], b[:3])), a[3] * b[3] - a[:3] @ b[:3]])
def arc(a, b):
    """the shortest turn that takes direction a to direction b"""
    a = a / np.linalg.norm(a); b = b / np.linalg.norm(b); c = a @ b
    if c < -.9999: x = np.cross(a, [0, 1, 0] if abs(a[1]) < .9 else [1, 0, 0]); x /= np.linalg.norm(x); return np.array([*x, 0.])
    q = np.array([*np.cross(a, b), 1 + c]); return q / np.linalg.norm(q)
def turn(row, bones, about, q):
    for b in bones:
        row[b * 2] = mul(q, row[b * 2].astype(float)); row[b * 2 + 1][:3] = about + rot(q, row[b * 2 + 1][:3] - about)
def level(row, at, end, low, bones, hint):
    """swing `bones` about `at` until `end` is no lower than `low`"""
    d = end - at; L = np.linalg.norm(d)
    if L < 1e-4 or end[1] >= low: return
    s = np.clip((low - at[1]) / L, -.98, .98); h = np.array([d[0], 0, d[2]]); n = np.linalg.norm(h)
    if n < .35 * L: h = h + hint * (.35 * L - n)           # hanging nearly straight down: out along the body then
    h /= np.linalg.norm(h); turn(row, bones, at, arc(d, h * np.sqrt(1 - s * s) + np.array([0, s, 0])))

def ground(row):
    row = row.reshape(-1, 4); up = row[3 * 2 + 1][:3] - row[1][:3]; up = np.array([up[0], 0, up[2]]); n = np.linalg.norm(up); up = up / n if n > .12 else np.array([0, 0, 1.])
    before = low_point(row); row[1::2, 1] += max(0, .05 - min(row[b * 2 + 1][1] for b in (5, 8, 11, 14)))        # a side lain on is as thick as it is
    for (a, b, c), (h1, h2), tip, h3 in CHAINS:
        out = up if a < 11 else -up
        if row[a * 2 + 1][1] < -.08: continue
        level(row, row[a * 2 + 1][:3].copy(), row[b * 2 + 1][:3].copy(), h1, (a, b, c), out)
        level(row, row[b * 2 + 1][:3].copy(), row[c * 2 + 1][:3].copy(), h2, (b, c), out)
        w = row[c * 2 + 1][:3].copy(); level(row, w, w + rot(row[c * 2], tip), h3, (c,), out)
    return before
def low_point(row):
    r = row.reshape(-1, 4); return min(min(r[b * 2 + 1][1], (r[c * 2 + 1][:3] + rot(r[c * 2], t))[1]) for (_, b, c), _, t, _ in CHAINS)

def sag(row):
    """on its side: the legs come to rest on the ground too, the nearer to it the hips are"""
    row = row.reshape(-1, 4); k = np.clip((.40 - row[1][1]) / .16, 0, 1)
    for (a, b, c), h in (((11, 12, 13), .10), ((14, 15, 16), .06)):
        for at, end, bones, low in ((a, b, (a, b, c), h + .02), (b, c, (b, c), h)):
            o = row[at * 2 + 1][:3].copy(); d = row[end * 2 + 1][:3] - o; e = d.copy(); e[1] += (low - row[end * 2 + 1][1]) * k
            turn(row, bones, o, arc(d, e))

done = set(); worst = {}
for rig in meta["rigs"].values():
    for name, c in rig["clips"].items():
        if not name.startswith(LYING): continue
        for f in range(c["y"], c["y"] + c["n"]):
            if (c["x"], f) in done: continue
            done.add((c["x"], f)); worst[name] = min(worst.get(name, 9), ground(tex[f, c["x"]:c["x"] + 36]))
            if name == "death_2": sag(tex[f, c["x"]:c["x"] + 36])
        # the row after a clip repeats its last frame, for the filter
        e = c["y"] + c["n"]
        if e < H and not any(o["x"] == c["x"] and o["y"] == e for r in meta["rigs"].values() for o in r["clips"].values()): tex[e, c["x"]:c["x"] + 36] = tex[e - 1, c["x"]:c["x"] + 36]
print("deepest point before:", {k: round(float(v), 2) for k, v in sorted(worst.items()) if v < -.01})

# ---- the new poses
def aim(row, a, b, bones, d): turn(row, bones, row[a * 2 + 1][:3].copy(), arc(row[b * 2 + 1][:3] - row[a * 2 + 1][:3], np.array(d, float)))
def pose(src, s, lift):
    """src: the last frame of lie_back0 / lie_front0; s = +1 when the feet are toward +z"""
    row = src.copy().reshape(-1, 4)
    for (a, b, c), side in (((5, 6, 7), 1), ((8, 9, 10), -1)):           # arms past the head, elbows loose, never quite alike
        aim(row, a, b, (a, b, c), (side * (.42 if side > 0 else .30), -.06, -s)); aim(row, b, c, (b, c), (side * (.02 if side > 0 else .22), -.03, -s))
    for (a, b, c), side in (((11, 12, 13), 1), ((14, 15, 16), -1)):
        th, sh = ((47, 42) if s > 0 else (21, 66)) if lift else (0, 0); th, sh = np.radians(th), np.radians(sh)
        if lift: aim(row, a, b, (a, b, c), (side * .03, np.sin(th), s * np.cos(th))); aim(row, b, c, (b, c), (-side * .02, np.sin(sh), s * np.cos(sh)))
        else: aim(row, a, b, (a, b, c), (side * .10, -.06, s)); aim(row, b, c, (b, c), (side * .05, -.06, s))
    ground(row); z = (row[27][2] + row[33][2]) / 2; row[1::2, 2] -= z; return row
x = 144; y = max(c["y"] + c["n"] + 1 for r in meta["rigs"].values() for n, c in r["clips"].items() if c["x"] == x and not n.startswith(("drag_", "laid_")))
seen = {}
for rn, rig in meta["rigs"].items():
    if "lie_back0" not in rig["clips"]: continue
    for side, s in (("back", 1), ("front", -1)):
        c = rig["clips"]["lie_%s0" % side]; src = tex[c["y"] + c["n"] - 1, c["x"]:c["x"] + 36]; key = src.tobytes()
        for kind in ("drag", "laid"):
            if (key, side, kind) not in seen:
                r = pose(src, s, kind == "drag"); assert y + 3 <= H
                for k in range(3): tex[y + k, x:x + 36] = r
                seen[(key, side, kind)] = y; y += 3
            rig["clips"]["%s_%s" % (kind, side)] = {"x": x, "y": seen[(key, side, kind)], "n": 2, "fps": 2, "loop": False}
tex.astype(np.float32).tofile(D + "body_clips.bin"); json.dump(meta, open(D + "body.json", "w"), separators=(",", ":"))
r = meta["rigs"]["w0"]["clips"]
for n in ("death_0", "death_1", "death_2", "death_3", "death_4", "death_crawl", "lie_back", "lie_front", "lie_back0", "lie_front0", "drag_back", "drag_front", "laid_back", "laid_front"):
    c = r[n]; p = tex[c["y"] + c["n"] - 1, c["x"]:c["x"] + 36].reshape(-1, 4); head = p[7][:3] + rot(p[6], (0, .2, 0)); an = (p[27][:3] + p[33][:3]) / 2
    print(n, "ankles", np.round(an, 2), "crown", np.round(head, 2), "hands", np.round(p[15][:3], 2), np.round(p[21][:3], 2), "lowest %.2f" % low_point(p))
print("rows used in the last column:", y, "of", H)
