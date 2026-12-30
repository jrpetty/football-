"""Rebuild assets/world/props.glb and the templates in assets/world/props.json from the single models in assets/models:
every shape made by the scripts in this folder replaces the old one of the same name; the rest is carried over as it was.
The entries (what stands where) are never touched.   python3 assemble.py        (needs numpy only)"""
import json, os, struct, subprocess, sys
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__)); GODOT = os.path.normpath(os.path.join(HERE, '..', '..', '..', 'godot')); W = os.path.join(GODOT, 'assets', 'world')
CT = {5126: np.float32, 5123: np.uint16, 5125: np.uint32, 5121: np.uint8}; NC = {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3, 'VEC4': 4}


def load(b):
    n = struct.unpack('<I', b[12:16])[0]; return json.loads(b[20:20 + n]), b[20 + n + 8:]


def acc(j, bn, i):
    a = j['accessors'][i]; v = j['bufferViews'][a['bufferView']]; o = v.get('byteOffset', 0) + a.get('byteOffset', 0); t = CT[a['componentType']]; n = NC[a['type']]; st = v.get('byteStride') or n * np.dtype(t).itemsize
    raw = np.frombuffer(bn, np.uint8, st * (a['count'] - 1) + n * np.dtype(t).itemsize, o); idx = np.arange(a['count'])[:, None] * st + np.arange(n * np.dtype(t).itemsize)[None]
    x = raw[idx].reshape(-1).view(t).reshape(-1, n)
    if a.get('normalized'): x = x.astype(np.float32) / np.iinfo(t).max
    return x


def prims(j, bn, mesh):
    out = []
    for p in j['meshes'][mesh]['primitives']:
        at = p['attributes']; P = acc(j, bn, at['POSITION']); col = acc(j, bn, at['COLOR_0']).astype(np.float32) if 'COLOR_0' in at else None
        if col is not None and col.shape[1] == 3: col = np.concatenate([col, np.ones((len(col), 1), np.float32)], 1)
        out.append({'mat': j['materials'][p['material']]['name'], 'pos': P, 'nor': acc(j, bn, at['NORMAL']), 'uv': acc(j, bn, at['TEXCOORD_0']) if 'TEXCOORD_0' in at else np.zeros((len(P), 2), np.float32), 'col': col,
                    'idx': acc(j, bn, p['indices']).reshape(-1).astype(np.uint32) if 'indices' in p else np.arange(len(P), dtype=np.uint32)})
    return out


def merge(ps):
    """primitives with one material drawn as one"""
    by = {}
    for p in ps: by.setdefault(p['mat'], []).append(p)
    out = []
    for m, l in by.items():
        if len(l) == 1: out.append(l[0]); continue
        off = np.cumsum([0] + [len(p['pos']) for p in l[:-1]]); has = any(p['col'] is not None for p in l)
        out.append({'mat': m, **{k: np.concatenate([p[k] for p in l]) for k in ('pos', 'nor', 'uv')}, 'col': np.concatenate([p['col'] if p['col'] is not None else np.ones((len(p['pos']), 4), np.float32) for p in l]) if has else None, 'idx': np.concatenate([p['idx'] + o for p, o in zip(l, off)])})
    return out


def write(path, nodes):
    """nodes: [(name, prims, children)]"""
    j = {'asset': {'version': '2.0', 'generator': 'rekindle objects'}, 'scene': 0, 'scenes': [{'nodes': [0]}], 'nodes': [], 'meshes': [], 'materials': [], 'accessors': [], 'bufferViews': []}; buf = bytearray(); mats = {}
    def a_(a, c, t, tg, mm=False):
        a = np.ascontiguousarray(a)
        while len(buf) % 4: buf.append(0)
        j['bufferViews'].append({'buffer': 0, 'byteOffset': len(buf), 'byteLength': a.nbytes, 'target': tg}); buf.extend(a.tobytes()); d = {'bufferView': len(j['bufferViews']) - 1, 'componentType': c, 'count': len(a), 'type': t}
        if mm: d['min'] = a.min(0).tolist(); d['max'] = a.max(0).tolist()
        j['accessors'].append(d); return len(j['accessors']) - 1
    def add(name, ps, kids):
        n = {'name': name} if name else {}; j['nodes'].append(n); me = len(j['nodes']) - 1
        if ps:
            q = []
            for p in ps:
                if p['mat'] not in mats: mats[p['mat']] = len(j['materials']); j['materials'].append({'name': p['mat'], 'pbrMetallicRoughness': {}})
                t = {'POSITION': a_(p['pos'].astype(np.float32), 5126, 'VEC3', 34962, True), 'NORMAL': a_(p['nor'].astype(np.float32), 5126, 'VEC3', 34962), 'TEXCOORD_0': a_(p['uv'].astype(np.float32), 5126, 'VEC2', 34962)}
                if p.get('col') is not None: t['COLOR_0'] = a_(p['col'].astype(np.float32), 5126, 'VEC4', 34962)
                big = len(p['pos']) > 65535; q.append({'attributes': t, 'indices': a_(p['idx'].astype(np.uint32 if big else np.uint16), 5125 if big else 5123, 'SCALAR', 34963), 'material': mats[p['mat']]})
            j['meshes'].append({'primitives': q, **({'name': name} if name else {})}); n['mesh'] = len(j['meshes']) - 1
        c = [add(*k) for k in kids]
        if c: n['children'] = c
        return me
    j['scenes'][0]['nodes'] = [add(*n) for n in nodes]
    while len(buf) % 4: buf.append(0)
    j['buffers'] = [{'byteLength': len(buf)}]; js = json.dumps(j, separators=(',', ':')).encode(); js += b' ' * (-len(js) % 4)
    with open(path + '.part', 'wb') as f: f.write(struct.pack('<III', 0x46546C67, 2, 28 + len(js) + len(buf)) + struct.pack('<II', len(js), 0x4E4F534A) + js + struct.pack('<II', len(buf), 0x004E4942) + bytes(buf))
    os.replace(path + '.part', path)


FIRST = 'a89e154'                                            # the commit that holds the first, plain exports everything here starts from
def git(f): return subprocess.run(['git', '-C', GODOT, 'show', FIRST + ':./' + f], capture_output=True, check=True).stdout


def ours(path):
    if not os.path.exists(path): return None
    j, bn = load(open(path, 'rb').read()); return (j, bn) if j['asset'].get('generator') == 'rekindle objects' else None


if __name__ == '__main__':
    BASE = os.environ.get('PROPS_BASE')                                   # the first props.glb/json, before any of this (default: that commit's)
    old = open(os.path.join(BASE, 'props.glb'), 'rb').read() if BASE else git('assets/world/props.glb'); oj = json.loads(open(os.path.join(BASE, 'props.json')).read() if BASE else git('assets/world/props.json'))
    j, bn = load(old); lib = {}
    def walk(i):
        n = j['nodes'][i]
        if str(n.get('name', '')).startswith('lib') and 'mesh' in n: lib[n['name']] = prims(j, bn, n['mesh'])
        for c in n.get('children', []): walk(c)
    [walk(i) for i in j['scenes'][0]['nodes']]; T = oj['templates']; new = []; used = set(); out = {}
    for t, subs in T.items():
        kind, name = t.split('_', 1); o = ours(os.path.join(GODOT, 'assets', 'models', 'cars' if kind == 'car' else 'props', name + '.glb'))
        if o is None: out[t] = subs; used |= {s['mesh'] for s in subs}; continue
        g, gb = o; l = []; shadow = any(s['shadow'] for s in subs); tinted = any(s['tint'] for s in subs)
        for n in g['nodes'][1:]:
            if 'mesh' not in n: continue
            part = n['name']; lm = f'{t}_{part}'; ps = prims(g, gb, n['mesh']); see = part.startswith(('glass', 'lens'))
            if part in ('bay', 'battery', 'hub'): continue                    # only built for a car that somebody opens (from its own glb)
            if n.get('translation'):
                for p in ps: p['pos'] = p['pos'] + np.array(n['translation'], np.float32)
            new.append((lm, merge(ps), [])); l.append({'mesh': lm, 'tint': tinted and kind == 'car' and (part == 'body' or part.startswith(('hood', 'boot', 'door_'))), 'shadow': shadow and not see and part not in ('helm', 'inside', 'tail'), 'part': part})
        out[t] = l; print(t, sum(len(p['idx']) // 3 for n in new if n[0].startswith(t + '_') for p in n[1]), 'tris', len(l), 'meshes (was', len(subs), ')')
    write(os.path.join(W, 'props.glb'), [(None, None, []), ('__lib', None, [(k, v, []) for k, v in lib.items() if k in used] + new)])
    oj['templates'] = out; now = json.load(open(os.path.join(W, 'props.json')))
    if len(now['entries']) >= len(oj['entries']): oj = {**now, 'templates': out}      # rows somebody has added since stay
    s = json.dumps(oj, separators=(',', ':')); pj = os.path.join(W, 'props.json'); open(pj + '.part', 'w').write(s); os.replace(pj + '.part', pj)
