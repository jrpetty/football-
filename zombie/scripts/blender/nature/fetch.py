"""fetch.py <asset> <res> <map> [map ...] : single maps of a Poly Haven (CC0) asset, png if there is one, into
$PH/<asset>_tex/<map>_<res>.<ext>. The gltf downloads leave out the alpha masks of plants."""
import json, os, sys, urllib.request
from concurrent.futures import ThreadPoolExecutor
PH = os.environ.get('PH', '/tmp/claude-0/s/444904958188/scratchpad/ph')


def get(u):
    return urllib.request.urlopen(urllib.request.Request(u, headers={'User-Agent': 'Mozilla/5.0'}), timeout=180).read()


def fetch(asset, res, maps, prefer=('png', 'jpg')):
    d = json.loads(get('https://api.polyhaven.com/files/' + asset)); o = os.path.join(PH, asset + '_tex'); os.makedirs(o, exist_ok=True); jobs = []; out = {}
    for m in maps:
        r = d[m][res]; e = next(x for x in prefer if x in r); p = os.path.join(o, '%s_%s.%s' % (m, res, e)); out[m] = p; jobs.append((r[e]['url'], p))
    def one(j):
        if not (os.path.exists(j[1]) and os.path.getsize(j[1])):
            b = get(j[0]); open(j[1] + '.part', 'wb').write(b); os.replace(j[1] + '.part', j[1])
    with ThreadPoolExecutor(6) as ex: list(ex.map(one, jobs))
    return out


if __name__ == '__main__':
    print(fetch(sys.argv[1], sys.argv[2], sys.argv[3:], tuple(os.environ.get('PREFER', 'png,jpg').split(','))))
