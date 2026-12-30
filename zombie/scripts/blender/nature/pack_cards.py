"""pack_cards.py <name>... : the baked card atlases (bake_cards.py) as the game's compressed pictures."""
import os, sys
from PIL import Image
OUT = os.environ.get('OUT', '/tmp/claude-0/s/444904958188/scratchpad/nature/bake')
A = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', '..', 'godot', 'assets', 'nature')
for k in sys.argv[1:]:
    for m, q in (('a', 90), ('n', 88)):
        p = '%s/%s_%s.webp' % (A, k, m); Image.open('%s/%s_%s.png' % (OUT, k, m)).convert('RGBA').save(p, quality=q, method=5, alpha_quality=95, exact=True); print(p, os.path.getsize(p) // 1000, 'kB')
    if k == 'under':        # what the grass shader needs to know: where each picture is, its size, and what brings it to the ground's brightness
        import json, numpy as np
        J = json.load(open(OUT + '/under.json')); a = np.asarray(Image.open(OUT + '/under_a.png')).astype(float) / 255; H, W = a.shape[:2]; o = {}
        for n, e in J.items():
            if n.startswith('grass'):
                x0, y0, x1, y1 = [int(round(v * s)) for v, s in zip(e['rect'], (W, H, W, H))]; q = a[y0:y1, x0:x1]; c = q[..., :3][q[..., 3] > .5]; l = np.where(c <= .04045, c / 12.92, ((c + .055) / 1.055) ** 2.4).mean(0); o[n] = dict(e, gain=round(.092 / float(l @ [.2126, .7152, .0722]), 3)); print(n, l.round(3), o[n]['gain'])
        json.dump(o, open(A + '/under_cards.json', 'w'))
