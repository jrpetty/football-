"""Pictures of finished models on nothing, for the labels:  photos.py [name=item[@azNN@elNN@openN] ...]"""
import sys
WANT = [a for a in sys.argv[1:]]; sys.argv = sys.argv[:1]
from view import *
OUT = os.path.join(SCRATCH, 'items', 'photos'); os.makedirs(OUT, exist_ok=True)
ALL = dict(beans='_beans@el30', soup='_soup@el34', corn='_corn@el32', peach='_peach@el34', p_carrot='carrot', p_corn='corn', p_tomato='tomato', p_cabbage='cabbage', p_pumpkin='pumpkin', p_potato='potato', p_mushroom='mushroom', p_wheat='wheat@az0@el60', p_hemp='hemp', penne='_penne@az0@el89')
for w in WANT or ALL:
    n, _, s = w.partition('='); s = s or ALL[n]; id, *mod = s.split('@'); kw = {}
    for m in mod:
        if m.startswith('az'): kw['az'] = float(m[2:])
        elif m.startswith('el'): kw['el'] = float(m[2:])
    im = shoot(id, 620, 24, True, os.path.join(STAGE, '_p.png'), **kw).convert('RGBA'); im.crop(im.getchannel('A').point(lambda v: 255 if v > 10 else 0).getbbox()).save(os.path.join(OUT, n + '.png')); print(n, flush=True)
