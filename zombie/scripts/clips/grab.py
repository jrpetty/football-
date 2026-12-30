"""The dead with a hold of somebody: feet braced, both hands on the shoulders in front of them, the head snapping.
Adds the clip "grab" to every upright rig of the dead (godot/characters/data/body_clips.bin + body.json).  python3 grab.py"""
import json, os
import numpy as np
D = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../godot/characters/data/")
meta = json.load(open(D + "body.json")); W, H = meta["clipTex"]["w"], meta["clipTex"]["h"]
tex = np.fromfile(D + "body_clips.bin", np.float32).reshape(H, W, 4).copy(); X, N, FPS = 144, 28, 12.7

def rot(q, v): v = np.asarray(v, float); u = q[:3]; return v + 2 * np.cross(u, np.cross(u, v) + q[3] * v)
def mul(a, b): return np.array([*(a[3] * b[:3] + b[3] * a[:3] + np.cross(a[:3], b[:3])), a[3] * b[3] - a[:3] @ b[:3]])
def ax(axis, deg): h = np.radians(deg) / 2; return np.array([*(np.array(axis, float) * np.sin(h)), np.cos(h)])
def arc(a, b):
    a = np.array(a, float) / np.linalg.norm(a); b = np.array(b, float) / np.linalg.norm(b); q = np.array([*np.cross(a, b), 1 + a @ b]); return q / np.linalg.norm(q)
def turn(row, bones, about, q):
    about = np.array(about, float)
    for b in bones: row[b * 2] = mul(q, row[b * 2].astype(float)); row[b * 2 + 1][:3] = about + rot(q, row[b * 2 + 1][:3] - about)
def at(row, b): return row[b * 2 + 1][:3].astype(float).copy()
def aim(row, a, b, bones, d): turn(row, bones, at(row, a), arc(at(row, b) - at(row, a), d))
def reach(row, a, b, c, goal, hint):
    """two bones to a point: the elbow goes the way of the hint"""
    s = at(row, a); l1 = np.linalg.norm(at(row, b) - s); l2 = np.linalg.norm(at(row, c) - at(row, b)); d = goal - s; L = min(np.linalg.norm(d), (l1 + l2) * .985); d = d / np.linalg.norm(d)
    k = (l1 * l1 - l2 * l2 + L * L) / (2 * L); h = np.sqrt(max(0, l1 * l1 - k * k)); hint = hint - d * (hint @ d); hint = hint / np.linalg.norm(hint)
    aim(row, a, b, (a, b, c), d * k + hint * h); aim(row, b, c, (b, c), s + d * L - at(row, b))
bump = lambda u, c, w: np.exp(-(((u - c + .5) % 1 - .5) / w) ** 2)

def frame(base, u, seed):
    r = base.copy().reshape(-1, 4); t = 2 * np.pi * u; snap = bump(u, .16, .045) + .8 * bump(u, .47, .05) + bump(u, .80, .04); wind = bump(u, .07, .05) + .8 * bump(u, .37, .05) + bump(u, .71, .05)
    # feet: one before the other, taking the weight in turn
    for (a, b, c), z, s in (((11, 12, 13), -.20, 1), ((14, 15, 16), .13, -1)):
        foot = at(r, c); foot[2] += z + .025 * np.sin(t + s); foot[1] += max(0, .03 * np.sin(2 * t + 1.5 * s)); foot[0] += .03 * s; q = r[c * 2].copy(); reach(r, a, b, c, foot, np.array([.12 * s, 0, 1.])); r[c * 2] = q
    top = (1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 17); hip = at(r, 0)
    turn(r, top, hip, ax((1, 0, 0), 11 + 3.5 * np.sin(t) + 4 * snap - 3 * wind)); turn(r, top, hip, ax((0, 0, 1), 3.5 * np.sin(t + 1))); turn(r, top, hip, ax((0, 1, 0), 6 * np.sin(t + 2.2)))
    turn(r, (2, 3, 4, 5, 6, 7, 8, 9, 10), at(r, 2), ax((1, 0, 0), 6))
    # hands: on the shoulders before them, dragging down and in by turns
    for (a, b, c), s in (((5, 6, 7), 1), ((8, 9, 10), -1)):
        pull = np.sin(2 * t + (0 if s > 0 else 2.2)); goal = np.array([s * (.215 + .012 * pull), 1.36 - .02 * pull, .50 - .03 * pull - .02 * snap]); reach(r, a, b, c, goal, np.array([s * .75, -.9, -.1]))
        turn(r, (c,), at(r, c), arc(rot(r[c * 2], (0, -1, 0)), (-s * .22, -.42 - .1 * pull, .88)))
    # the head comes round, draws back, snaps
    n = at(r, 3); r[3 * 2 + 1][2] += .045 * snap - .02 * wind; r[4 * 2 + 1][2] += .045 * snap - .02 * wind; n = at(r, 3)
    turn(r, (3, 4), n, ax((1, 0, 0), -16 + 13 * snap - 10 * wind)); turn(r, (3, 4), n, ax((0, 0, 1), 13 * np.sin(t + .4 + seed) + 6 * snap)); turn(r, (3, 4), n, ax((0, 1, 0), 10 * np.sin(t * 2 + seed)))
    gape = np.clip(.35 + .75 * wind - .55 * snap, .05, 1); turn(r, (4,), at(r, 4), ax((1, 0, 0), 17 * gape - 4)); r[4 * 2 + 1][3] = gape
    return r

y = max(c["y"] + c["n"] + 1 for r in meta["rigs"].values() for n, c in r["clips"].items() if c["x"] == X and n != "grab"); seen = {}
for i, (name, rig) in enumerate(meta["rigs"].items()):
    if "scream" not in rig["clips"]: continue
    c = rig["clips"]["idle"]; base = tex[c["y"], c["x"]:c["x"] + 36]; key = base.tobytes()
    if key not in seen:
        assert y + N + 1 <= H
        for k in range(N + 1): tex[y + k, X:X + 36] = frame(base, (k % N) / N, .9 * i).reshape(36, 4)
        seen[key] = y; y += N + 1
    rig["clips"]["grab"] = {"x": X, "y": seen[key], "n": N, "fps": FPS, "loop": True}
tex.astype(np.float32).tofile(D + "body_clips.bin"); json.dump(meta, open(D + "body.json", "w"), separators=(",", ":"))
r = tex[seen[next(iter(seen))] + 4, X:X + 36].reshape(-1, 4); print("rows", y, "of", H, " hands", np.round(r[15][:3], 2), np.round(r[21][:3], 2), "head", np.round(r[7][:3], 2), "feet", np.round(r[27][:3], 2), np.round(r[33][:3], 2))
