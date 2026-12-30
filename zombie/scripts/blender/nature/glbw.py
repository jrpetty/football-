"""A small .glb writer for numpy meshes with everything the plant shaders read: position, normal, two uv sets, colour."""
import json, struct
import numpy as np


class Mesh:
    def __init__(self):
        self.P = []; self.N = []; self.U = []; self.V = []; self.C = []; self.I = []; self.n = 0

    def add(self, P, N, U, C, I, V=None):
        P = np.asarray(P, np.float32).reshape(-1, 3); k = len(P)
        self.P.append(P); self.N.append(np.asarray(N, np.float32).reshape(-1, 3)); self.U.append(np.asarray(U, np.float32).reshape(-1, 2))
        self.V.append(np.zeros((k, 2), np.float32) if V is None else np.asarray(V, np.float32).reshape(-1, 2))
        self.C.append(np.asarray(C, np.float32).reshape(-1, 4)); self.I.append(np.asarray(I, np.int64).reshape(-1, 3) + self.n); self.n += k

    def done(self):
        N = np.concatenate(self.N); N = N / np.maximum(1e-9, np.linalg.norm(N, axis=1, keepdims=True))
        return {'P': np.concatenate(self.P), 'N': N, 'U': np.concatenate(self.U), 'V': np.concatenate(self.V), 'C': np.clip(np.concatenate(self.C), 0, 1), 'I': np.concatenate(self.I)}

    @property
    def tris(self): return sum(len(i) for i in self.I)


def write(path, meshes):
    """meshes: {node name: (material name, Mesh or dict)}"""
    B = bytearray(); views = []; accs = []; mats = []; ms = []; nodes = []
    def put(a, ctype, typ, target, norm=False, mm=False):
        while len(B) % 4: B.append(0)
        views.append({'buffer': 0, 'byteOffset': len(B), 'byteLength': a.nbytes, 'target': target}); B.extend(a.tobytes())
        d = {'bufferView': len(views) - 1, 'componentType': ctype, 'count': len(a), 'type': typ}
        if norm: d['normalized'] = True
        if mm: d['min'] = a.min(0).tolist(); d['max'] = a.max(0).tolist()
        accs.append(d); return len(accs) - 1
    for name, prims in meshes.items():
        if not isinstance(prims, list): prims = [prims]
        ps = []
        for mat, m in prims:
            if isinstance(m, Mesh): m = m.done()
            if mat not in mats: mats.append(mat)
            at = {'POSITION': put(m['P'].astype(np.float32), 5126, 'VEC3', 34962, mm=True), 'NORMAL': put(m['N'].astype(np.float32), 5126, 'VEC3', 34962),
                  'TEXCOORD_0': put(m['U'].astype(np.float32), 5126, 'VEC2', 34962)}
            if 'V' in m: at['TEXCOORD_1'] = put(m['V'].astype(np.float32), 5126, 'VEC2', 34962)
            if 'C' in m: at['COLOR_0'] = put((m['C'] * 255 + .5).astype(np.uint8), 5121, 'VEC4', 34962, norm=True)
            I = m['I'].astype(np.uint32).ravel()
            small = len(m['P']) < 65535
            ps.append({'attributes': at, 'indices': put(I.astype(np.uint16) if small else I, 5123 if small else 5125, 'SCALAR', 34963), 'material': mats.index(mat)})
        ms.append({'name': name, 'primitives': ps}); nodes.append({'name': name, 'mesh': len(ms) - 1})
    while len(B) % 4: B.append(0)
    d = {'asset': {'version': '2.0', 'generator': 'rekindle nature'}, 'scene': 0, 'scenes': [{'nodes': list(range(len(nodes)))}], 'nodes': nodes, 'meshes': ms,
         'materials': [{'name': m, 'pbrMetallicRoughness': {}, 'doubleSided': True} for m in mats], 'accessors': accs, 'bufferViews': views, 'buffers': [{'byteLength': len(B)}]}
    j = json.dumps(d, separators=(',', ':')).encode(); j += b' ' * (-len(j) % 4)
    with open(path, 'wb') as f:
        f.write(struct.pack('<III', 0x46546C67, 2, 28 + len(j) + len(B))); f.write(struct.pack('<II', len(j), 0x4E4F534A)); f.write(j); f.write(struct.pack('<II', len(B), 0x004E4942)); f.write(B)
