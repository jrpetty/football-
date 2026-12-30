"""Read one primitive of a .gltf straight into numpy, without going through Blender's importer: the scanned
trees are 0.5 - 1 GB each and only parts of them are wanted at a time. Also: splitting a mesh into loose parts."""
import json, os
import numpy as np

CT = {5120: np.int8, 5121: np.uint8, 5122: np.int16, 5123: np.uint16, 5125: np.uint32, 5126: np.float32}
NC = {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3, 'VEC4': 4}


class Gltf:
    def __init__(self, path):
        self.path = path
        self.d = json.load(open(path))
        self.dir = os.path.dirname(path)
        self.buf = [np.memmap(os.path.join(self.dir, b['uri']), dtype=np.uint8, mode='r') for b in self.d['buffers']]

    def acc(self, i):
        a = self.d['accessors'][i]; v = self.d['bufferViews'][a['bufferView']]
        n = NC[a['type']]; t = np.dtype(CT[a['componentType']])
        off = v.get('byteOffset', 0) + a.get('byteOffset', 0); st = v.get('byteStride', 0) or t.itemsize * n
        raw = self.buf[v['buffer']]
        if st == t.itemsize * n:
            x = np.frombuffer(raw[off:off + st * a['count']].tobytes(), t).reshape(a['count'], n)
        else:
            x = np.lib.stride_tricks.as_strided(raw[off:], (a['count'], st))[:, :t.itemsize * n].copy().view(t).reshape(a['count'], n)
        if a.get('normalized'):
            x = x.astype(np.float32) / np.iinfo(t).max
        return x

    def nodes(self):
        return [n['name'] for n in self.d['nodes'] if 'mesh' in n]

    def prims(self, node):
        """{material name: dict(P, N, UV, F)} of a node, y up, in metres"""
        n = next(x for x in self.d['nodes'] if x['name'] == node)
        out = {}
        for p in self.d['meshes'][n['mesh']]['primitives']:
            at = p['attributes']; mt = self.d['materials'][p['material']]; bt = mt['pbrMetallicRoughness'].get('baseColorTexture', {})
            x = bt.get('extensions', {}).get('KHR_texture_transform', {})
            uv = at.get('TEXCOORD_%d' % bt.get('texCoord', 0), at.get('TEXCOORD_0'))
            out[mt['name']] = {'P': at['POSITION'], 'N': at['NORMAL'], 'UV': uv, 'F': p['indices'], 'S': x.get('scale', [1, 1]), 'O': x.get('offset', [0, 0])}
        return out

    def load(self, pr):
        r = {'P': self.acc(pr['P']).astype(np.float32), 'N': self.acc(pr['N']).astype(np.float32), 'F': self.acc(pr['F']).reshape(-1, 3).astype(np.int64)}
        if pr['UV'] is not None:
            r['UV'] = self.acc(pr['UV']).astype(np.float32) * np.float32(pr['S']) + np.float32(pr['O'])
        return r


def parts(P, F, tol=1e-4):
    """loose parts: a label per vertex, seams (split vertices at one place) joined"""
    from scipy.sparse import coo_matrix
    from scipy.sparse.csgraph import connected_components
    q = np.round(P / tol).astype(np.int64)
    key = (q[:, 0] * 73856093) ^ (q[:, 1] * 19349663) ^ (q[:, 2] * 83492791)
    _, w = np.unique(key, return_inverse=True)
    n = w.max() + 1
    f = w[F]
    e = np.concatenate([f[:, [0, 1]], f[:, [1, 2]]])
    k, lab = connected_components(coo_matrix((np.ones(len(e), np.int8), (e[:, 0], e[:, 1])), shape=(n, n)), directed=False)
    return k, lab[w]


def sub(m, fsel):
    """the faces `fsel` of a mesh as a mesh of its own"""
    F = m['F'][fsel]; u, inv = np.unique(F, return_inverse=True)
    r = {'P': m['P'][u], 'N': m['N'][u], 'F': inv.reshape(-1, 3)}
    if 'UV' in m: r['UV'] = m['UV'][u]
    return r
