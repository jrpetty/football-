"""usage: <blender python> make.py <assets/auto> [names...]: models the machines and writes them out"""
import sys, os, importlib, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import mk
out = mk.OUT = sys.argv[1]; want = sys.argv[2:]
ALL = {}
for f in ('m_dig', 'm_make', 'm_move', 'm_power', 'm_defend'):
    try: mod = importlib.import_module(f)
    except ModuleNotFoundError: continue
    for n in getattr(mod, 'MACHINES', [k for k in ('rig', 'beam_rig') if hasattr(mod, k)]): ALL[n] = getattr(mod, n)
for n in want or ALL:
    t = time.time(); m = ALL[n]()
    if m is not None: mk.export(m, out)
    print('   %.1f s' % (time.time() - t), flush=True)
