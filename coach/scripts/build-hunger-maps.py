#!/usr/bin/env python3
"""Builds the HUNGER maps that ship inside the app: build-assets/hunger-maps/.

From hungermap.wiki, a fan atlas built from the game's own data and map art:
- every map picture: the three surface maps (zoom 3 of the site's map: 8 x 8
  tiles of 256 pixels) and the fifteen levels under them (the 8 x 4 tiles that
  hold each level), each put together into one WebP picture (2048 x 2048, or
  2048 x 1024 for a level), covering the same square as the place positions;
- the three surface maps' data files (place positions), as the site serves them;
- manifest.json: what is there and when it was made.

The folder is packed into the app (package.json build.files) and is not kept
in the repository: the map art is Good Fun Corporation's and the repository is
public. Run this before building the app:

    python3 scripts/build-hunger-maps.py

Needs Pillow. HTTPS_PROXY and SSL_CERT_FILE are used when set. Each picture is
all or nothing: a missing or odd tile stops that map and the script fails.
"""
import io
import json
import os
import shutil
import ssl
import sys
import urllib.error
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from pathlib import Path
from PIL import Image

SITE = 'https://hungermap.wiki'
AGENT = 'SightlineCoach/1 (personal map helper)'
ZOOM, GRID, TILE = 3, 8, 256
SURFACE = ['sarlat-farm', 'jacques-bridge', 'sombre-forest']
# Kept in step with MAP_LEVELS in src/core/hunger/atlas.ts (a test checks it).
LEVELS = [f'{d}-{n}' for d in ('undercroft', 'jacques-folly', 'the-pit') for n in ('i', 'ii', 'iii', 'iv')] + [
    'first-cave-location', 'second-cave-location', 'third-cave-location']
OUT = Path(__file__).resolve().parent.parent / 'build-assets' / 'hunger-maps'

ctx = ssl.create_default_context(cafile=os.environ.get('SSL_CERT_FILE') or None)
opener = urllib.request.build_opener(urllib.request.HTTPSHandler(context=ctx))


def get(path: str, cap: int) -> tuple[bytes, str]:
    req = urllib.request.Request(f'{SITE}/{path}', headers={'User-Agent': AGENT})
    for go in range(3):
        try:
            with opener.open(req, timeout=30) as res:
                if not res.geturl().startswith(SITE + '/'):
                    raise RuntimeError(f'{path}: moved to {res.geturl()}')
                body = res.read(cap + 1)
                if len(body) > cap:
                    raise RuntimeError(f'{path}: larger than expected')
                return body, res.headers.get('content-type', '')
        except urllib.error.HTTPError as e:
            if 400 <= e.code < 500:
                raise RuntimeError(f'{path}: {e.code}') from None
            if go == 2:
                raise
        except (urllib.error.URLError, TimeoutError):
            if go == 2:
                raise
    raise RuntimeError(f'{path}: no answer')


def tile(map_id: str, x: int, y: int) -> Image.Image:
    body, kind = get(f'media/maps/{map_id}/{ZOOM}/{x}/{y}.webp', 1_000_000)
    if not kind.startswith('image/'):
        raise RuntimeError(f'{map_id} {x},{y}: not an image ({kind})')
    im = Image.open(io.BytesIO(body))
    im.load()
    if im.size != (TILE, TILE):
        raise RuntimeError(f'{map_id} {x},{y}: tile is {im.size}')
    return im.convert('RGBA')


def picture(map_id: str, pool: ThreadPoolExecutor) -> Image.Image:
    top, bottom = (2, 6) if map_id in LEVELS else (0, GRID)
    spots = [(x, y) for y in range(top, bottom) for x in range(GRID)]
    tiles = list(pool.map(lambda p: tile(map_id, *p), spots))
    out = Image.new('RGBA', (GRID * TILE, (bottom - top) * TILE))
    for (x, y), t in zip(spots, tiles):
        out.paste(t, (x * TILE, (y - top) * TILE))
    # The art is opaque; a picture without an alpha channel is smaller and draws the same.
    return out.convert('RGB') if out.getextrema()[3][0] == 255 else out


def main() -> None:
    tmp = OUT.with_name('hunger-maps.tmp')
    shutil.rmtree(tmp, ignore_errors=True)
    tmp.mkdir(parents=True)
    pictures: dict[str, list[int]] = {}
    failed: list[str] = []
    with ThreadPoolExecutor(max_workers=4) as pool:
        for map_id in SURFACE + LEVELS:
            try:
                im = picture(map_id, pool)
            except Exception as e:  # one map's problem does not stop the others
                failed.append(f'{map_id}: {e}')
                print(f'{map_id}: FAILED {e}', flush=True)
                continue
            im.save(tmp / f'{map_id}.webp', 'WEBP', quality=90, method=6)
            pictures[map_id] = list(im.size)
            print(f'{map_id}: {im.size[0]} x {im.size[1]}, {(tmp / f"{map_id}.webp").stat().st_size / 1e6:.2f} MB', flush=True)
    atlases = []
    for map_id in SURFACE:
        try:
            body, _ = get(f'maps/data/{map_id}.json', 6_000_000)
            json.loads(body)
            (tmp / f'{map_id}.json').write_bytes(body)
            atlases.append(map_id)
        except Exception as e:
            failed.append(f'{map_id} place positions: {e}')
    manifest = {'version': 1, 'madeAt': datetime.now(timezone.utc).isoformat(timespec='seconds').replace('+00:00', 'Z'),
                'source': SITE + '/', 'zoom': ZOOM, 'pictures': pictures, 'atlases': atlases}
    (tmp / 'manifest.json').write_text(json.dumps(manifest, indent=1) + '\n')
    if failed:
        shutil.rmtree(tmp, ignore_errors=True)
        sys.exit('Not built; nothing changed:\n  ' + '\n  '.join(failed))
    shutil.rmtree(OUT, ignore_errors=True)
    tmp.rename(OUT)
    total = sum(f.stat().st_size for f in OUT.iterdir())
    print(f'Built {len(pictures)} pictures and {len(atlases)} place-position files in {OUT} ({total / 1e6:.1f} MB).')


if __name__ == '__main__':
    main()
