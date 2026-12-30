"""The 14 things that already exist as held models (made by ../objects/held.py): their entries in the item index
(size as they lie on a table, triangles, how they are held) and how their icons are looked at. No model is made here."""
import json, os, struct
from art import SCRATCH
HERE = os.path.dirname(os.path.abspath(__file__)); GODOT = os.path.abspath(os.path.join(HERE, '..', '..', '..', 'godot')); INDEX = os.path.join(SCRATCH, 'items', 'stage', 'index.json')
UP = dict(az=-80, el=4, roll=45); GUN = dict(az=84, el=6, roll=-32)                     # tools stand on their handle, guns point away
ICON = dict(bat=UP, bat_nails=UP, crowbar=UP, axe=UP, machete=UP, pipe=UP, sledgehammer=UP, pickaxe=UP, knife=UP, hammer=UP, shotgun=dict(GUN, roll=-40), rifle=dict(GUN, roll=-40), pistol=dict(GUN, az=80, roll=-18), flashlight=dict(az=62, el=16, roll=-32))
HOLD = dict(knife='small', hammer='small', pistol='small', flashlight='small')


def glb(p):
    b = open(p, 'rb').read(); j = json.loads(b[20:20 + struct.unpack('<I', b[12:16])[0]]); A = j['accessors']; lo, hi, t = [9] * 3, [-9] * 3, 0
    def walk(n, o):
        nonlocal t
        n = j['nodes'][n]; o = [a + b for a, b in zip(o, n.get('translation', (0, 0, 0)))]
        if 'mesh' in n:
            for q in j['meshes'][n['mesh']]['primitives']:
                a = A[q['attributes']['POSITION']]; t += A[q['indices']]['count'] // 3
                for k in range(3): lo[k] = min(lo[k], a['min'][k] + o[k]); hi[k] = max(hi[k], a['max'][k] + o[k])
        for c in n.get('children', ()): walk(c, o)
    for n in j['scenes'][0]['nodes']: walk(n, (0, 0, 0))
    return [b - a for a, b in zip(lo, hi)], t


if __name__ == '__main__':
    d = json.load(open(INDEX))
    for i, ic in ICON.items():
        s, t = glb(os.path.join(GODOT, 'assets', 'models', 'held', i + '.glb')); x, y, z = s
        if y > x: x, y = y, x
        if z > x: x, z = z, x
        d[i] = dict(size=[round(v, 4) for v in (x, y, z)], hold=HOLD.get(i, 'long'), tris=t, use='held/' + i, _icon=ic); print(i, d[i])
    json.dump(d, open(INDEX + '.part', 'w'), indent=1); os.replace(INDEX + '.part', INDEX)
