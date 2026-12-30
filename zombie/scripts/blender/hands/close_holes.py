"""close_holes.py <dir with arm.json and arm.bin>: the thinned hand scan keeps a few pinholes; close every small ring of
open edges with triangles (the open end above the elbow stays open). Run once after the arm is written out."""
import json, sys
from collections import Counter, defaultdict
import numpy as np

D = sys.argv[1].rstrip("/") + "/"
meta = json.load(open(D + "arm.json")); raw = open(D + "arm.bin", "rb").read()
FIELDS = [("p", 3), ("n", 3), ("t", 4), ("uv", 2), ("uv2", 2), ("w", 4), ("c", 1), ("b", 4)]
size = sum(n for _, n in FIELDS) * 4
h, s = meta["hand"], meta["sleeve"]
p = np.frombuffer(raw, np.float32, h["verts"] * 3, h["at"]).reshape(-1, 3)
tri = np.frombuffer(raw, np.int32, h["tris"] * 3, h["at"] + h["verts"] * size).reshape(-1, 3)
# a face or two came out of the thinning inside out
nor = np.frombuffer(raw, np.float32, h["verts"] * 3, h["at"] + h["verts"] * 12).reshape(-1, 3)
face = np.cross(p[tri[:, 1]] - p[tri[:, 0]], p[tri[:, 2]] - p[tri[:, 0]]); way = (face * nor[tri].mean(1)).sum(1)
wrong = (way * np.sign(np.median(way)) < 0) & (np.linalg.norm(face, axis=1) > 2e-6)
tri = tri.copy(); tri[wrong] = tri[wrong][:, ::-1]; print(int(wrong.sum()), "faces turned round")
key = {}; weld = np.array([key.setdefault(tuple(np.round(v, 5)), len(key)) for v in p])
seen = Counter(); half = {}
for t in tri:
    for a, b in ((0, 1), (1, 2), (2, 0)):
        seen[tuple(sorted((weld[t[a]], weld[t[b]])))] += 1; half[(weld[t[a]], weld[t[b]])] = (t[a], t[b])
nxt = defaultdict(list)
for (a, b), (va, vb) in half.items():
    if seen[tuple(sorted((a, b)))] == 1: nxt[b].append((a, vb))          # walked the other way round, so the patch faces out
new = []; done = set()
for start in list(nxt):
    if start in done: continue
    ring = []; at = start
    while at not in done and nxt[at]:
        done.add(at); to, v = nxt[at][0]; ring.append(v); at = to
    if at != start or not 3 <= len(ring) <= 10 or p[ring][:, 1].mean() > 0.4: continue
    new += [(ring[0], ring[i], ring[i + 1]) for i in range(1, len(ring) - 1)]
    print("closed a ring of", len(ring), "at", np.round(p[ring].mean(0), 3))
cut = meta["hand_cut"]; top = p[tri[:cut]].max((0, 1))[1]
low = [t for t in new if p[list(t)][:, 1].max() <= top]; high = [t for t in new if t not in low]
tri2 = np.concatenate([tri[:cut], np.array(low, np.int32).reshape(-1, 3), tri[cut:], np.array(high, np.int32).reshape(-1, 3)]).astype(np.int32)
a = raw[:h["at"] + h["verts"] * size]; tail = raw[h["at"] + h["verts"] * size + h["tris"] * 12:]
assert s["at"] == len(raw) - len(tail)
grow = (len(tri2) - len(tri)) * 12
meta["hand_cut"] = cut + len(low); h["tris"] = len(tri2); s["at"] += grow
open(D + "arm.bin", "wb").write(a + tri2.tobytes() + tail); json.dump(meta, open(D + "arm.json", "w"))
print(len(new), "triangles added")
