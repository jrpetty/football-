"""Moves finished items from the staging folder into the game, whole files only:  publish.py id ... | all
Models, maps, icons, materials.json, index.json, the glass shader. Entries already there are kept."""
import json, os, shutil, sys
SCRATCH = os.environ.get('SCRATCH', '/tmp/claude-0/s/444904958188/scratchpad')
HERE = os.path.dirname(os.path.abspath(__file__)); GODOT = os.path.abspath(os.path.join(HERE, '..', '..', '..', 'godot')); STAGE = os.path.join(SCRATCH, 'items', 'stage')
OUT = {k: os.path.join(GODOT, 'assets', p, 'items') for k, p in (('models', 'models'), ('tex', 'tex'), ('icons', 'icons'))}
src = open(os.path.join(HERE, '..', 'objects', 'kit.py')).read(); IMPORT = src.split("IMPORT = '''", 1)[1].split("'''", 1)[0]


def put(a, b):
    if os.path.exists(b) and open(a, 'rb').read() == open(b, 'rb').read(): return 0
    shutil.copyfile(a, b + '.part'); os.replace(b + '.part', b); return 1


def srgb(v):
    """the looks are written in linear light; the game hands the tint over as a Color, which the engine takes for sRGB"""
    return round(v * 12.92 if v <= 0.0031308 else 1.055 * v ** (1 / 2.4) - 0.055, 4)


SMALL = {'n': 78, 'r': 70}
def small(f, k):
    """the staged maps are the masters; what the game gets is packed harder where nobody sees it"""
    if k not in SMALL: return f
    from PIL import Image
    o = f[:-5] + '.small'
    if not os.path.exists(o) or os.path.getmtime(o) < os.path.getmtime(f): Image.open(f).convert('RGB').save(o, 'WEBP', quality=SMALL[k], method=6)
    return o


def text(p, s): open(p + '.part', 'w').write(s); os.replace(p + '.part', p)
def rd(p): return json.load(open(p)) if os.path.exists(p) else {}


if __name__ == '__main__':
    for d in OUT.values(): os.makedirs(d, exist_ok=True)
    allids = rd(os.path.join(GODOT, 'data', 'items.json')); allids = allids.get('items', allids); idx = rd(os.path.join(STAGE, 'index.json')); defs = rd(os.path.join(STAGE, 'tex', 'materials.json')); [d['params'].update(tint=[srgb(v) for v in d['params']['tint']]) for d in defs.values() if 'tint' in d.get('params', {})]; want = [a for a in sys.argv[1:] if a != 'all'] or [i for i in allids if i in idx]
    index = rd(os.path.join(OUT['models'], 'index.json')); mats = rd(os.path.join(OUT['tex'], 'materials.json')); n = 0; miss = []
    for i in want:
        ic = os.path.join(STAGE, 'icons', i + '.png')
        if os.path.exists(ic): n += put(ic, os.path.join(OUT['icons'], i + '.png'))
        else: miss.append(i)
        e = {k: v for k, v in idx.get(i, {}).items() if not k.startswith('_')}
        if e.get('use'): index[i] = e; continue                                       # a model from assets/models/held
        g = os.path.join(STAGE, 'models', i + '.glb'); import struct; raw = open(g, 'rb').read(); names = [m['name'] for m in json.loads(raw[20:20 + struct.unpack('<I', raw[12:16])[0]])['materials']]
        for m in names:
            d = defs.get(m)
            if d is None: print('no material', m, 'in', i); continue
            mats[m] = d
            if 'maps' in d:
                for k in 'anr':
                    f = f"{d['maps']}_{k}.webp"; b = os.path.join(OUT['tex'], f)
                    if not os.path.exists(b + '.import'): text(b + '.import', IMPORT % (os.path.relpath(b, GODOT), int(k == 'n'), int(k == 'n')))
                    n += put(small(os.path.join(STAGE, 'tex', f), k), b)
        text(os.path.join(OUT['tex'], 'materials.json'), json.dumps(dict(sorted(mats.items())), indent=1)); n += put(g, os.path.join(OUT['models'], i + '.glb')); index[i] = e
        h = os.path.join(STAGE, 'models', 'held_' + i + '.glb')
        if os.path.exists(h):                                                           # made to be held as well (the shovel): same maps, stood on its handle
            hd = os.path.join(GODOT, 'assets', 'models', 'held'); n += put(h, os.path.join(hd, i + '.glb')); hi = rd(os.path.join(hd, 'index.json'))
            if i not in hi: hi[i] = {'anchors': {'item:' + i: [0, 0, 0]}}; text(os.path.join(hd, 'index.json'), json.dumps(hi, separators=(',', ':')))
    text(os.path.join(OUT['models'], 'index.json'), json.dumps({k: index[k] for k in [*allids, *[q for q in index if q not in allids]] if k in index}, indent=1)); put(os.path.join(HERE, 'glass.gdshader'), os.path.join(OUT['tex'], 'glass.gdshader'))
    size = sum(os.path.getsize(os.path.join(d, f)) for d in OUT.values() for f in os.listdir(d)); print(f'{n} files written, {len(index)} of {len(allids)} items in the index, {size / 1e6:.1f} MB; without icon: {" ".join(miss) or "none"}')
