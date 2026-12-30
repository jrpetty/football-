"""Tileable building skins: lap siding, painted boards, cedar, sheet metal modelled and baked; brick, block, floors and plaster
from scans. Colours and dirt per use are set in assets/tex/obj/materials.json (see `skins`).
  <blender python> surfaces.py [siding board ...]"""
from kit import *
import kit


def rnd(seed): return random.Random(seed)


def siding():
    """painted clapboard, 2.4 m square: sixteen courses with butt joints, nail heads, paint flaking to grey wood"""
    clear(); r = rnd(4); P = []; n = 16; e = 2.4 / n
    pt = look('pt', scan='rough_wood', size=0.9, color='#ffffff', paint=True, lum=0.33, rough=0.62, bump=0.35, peel=dict(scan='weathered_brown_planks', size=0.8, k=0.30, scale=9, edge=0.30, r=0.004, stretch=(0.35, 1, 1), tint='#b8b4ac'), dirt=dict(color='#3b3429', k=0.75, dist=0.03, haze=0.30), streak=dict(color='#4a4234', k=0.28), mottle=0.18)
    gp = look('gp', color='#120f0c', rough=1.0); nail = look('nail', color='#6b5140', rough=0.8, metal=0.3)
    for i in range(-1, n + 4):
        k = i % n; q = rnd(100 + k); cuts = sorted(q.uniform(0, 2.4) for _ in range(1 if q.random() < 0.7 else 2)); xs = [-2.4 + c for c in cuts] + cuts + [2.4 + c for c in cuts]; j0 = q.uniform(-0.0015, 0.0015)
        for a, b in zip(xs, xs[1:]):
            if b < -0.1 or a > 2.9: continue
            s = rnd(int(((a + 9.6) % 2.4) * 1000) + k * 7); tilt = s.uniform(-0.0018, 0.0018); z = i * e
            # a board: thick at the butt, thin at the top, its foot standing out over the one below
            bm = bmesh.new(); vs = []
            for x in (a + 0.0011, b - 0.0011):
                for y, h in ((-0.0165 + tilt, z), (-0.0040, z + e + 0.02), (0.006, z + e + 0.02), (0.006, z)): vs.append(bm.verts.new((x, y, h + (j0 if x < (a + b) / 2 else -j0))))
            for f in ((0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4), (3, 7, 6, 2), (0, 4, 7, 3), (1, 2, 6, 5)): bm.faces.new([vs[m] for m in f])
            bmesh.ops.subdivide_edges(bm, edges=[ed for ed in bm.edges if ed.calc_length() > 0.3], cuts=14, use_grid_fill=True); bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
            o = new_obj('b', bm, pt)
            for v in o.data.vertices: ph_ = (v.co.x % 2.4) / 2.4 * math.tau; v.co.y -= 0.0016 * math.sin(ph_ * 2 + k * 1.7) + 0.0009 * math.sin(ph_ * 5 + k)
            bevel(o, 0.0016, 2, 30); box_uv(o, 0); P.append(o)
        for m in range(-1, 8): x = m * 0.4 + 0.07 + ((k * 0.013) % 0.02); P.append(cyl(0.0035, 0.002, (x, -0.0168 + 0.0012, z + 0.022), nail, (90, 0, 0), 10, b=0.0004))
    P.append(box((4, 0.004, 4), (1.2, 0.02, 1.2), gp, b=0)); u = tile(P, 'siding', 2.4, 2048, define={}); laps(n); return u


def laps(n):
    """the thin shadow each board throws on the one below, which a map baked from straight ahead cannot see"""
    p = {k: os.path.join(WORK, f'siding_{k}.png') for k in 'anr'}; a = np.asarray(Image.open(p['a']).convert('RGBA'), np.float32); r_ = np.asarray(Image.open(p['r']).convert('RGB'), np.float32).copy(); h = a.shape[0]; z = (h - 0.5 - np.arange(h)) / h * 2.4; d = (2.4 / n - z % (2.4 / n)) * 1000      # millimetres below the butt above
    k = 1 - 0.80 * np.exp(-(d / 5.0) ** 2) - 0.22 * np.exp(-d / 22.0); q = os.path.join(WORK, 'siding_lap.png'); Image.fromarray((a * k[:, None, None]).clip(0, 255).astype(np.uint8), 'RGBA').save(q); r_[..., 0] *= k[:, None]; q2 = os.path.join(WORK, 'siding_lapr.png'); Image.fromarray(r_.clip(0, 255).astype(np.uint8)).save(q2); ship_maps('siding', q, p['n'], q2, alpha=True, q=(86, 90, 84))


def board():
    """one wide painted board, for trim: 1.2 m square, no joints"""
    clear(); pt = look('pt', scan='rough_wood', size=0.9, color='#ffffff', paint=True, lum=0.33, rough=0.6, bump=0.4, peel=dict(scan='weathered_brown_planks', size=0.8, k=0.34, scale=10, edge=0.0, stretch=(0.35, 1, 1), tint='#b8b4ac'), dirt=dict(color='#3b3429', k=0.55, dist=0.03, haze=0.5), streak=dict(color='#4a4234', k=0.18), mottle=0.18)
    p = sheet(lambda u, v: (u * 1.6 - 0.1, 0, v * 1.6 - 0.1), 8, 8, pt, (1.6, 1.6)); box_uv(p, 0); return tile([p], 'board', 1.2, 1024, define={})


def shingle():
    """old three-tab asphalt shingles, 2.4 m wide, sixteen courses"""
    clear(); P = []; n = 16; e = 0.142; H = n * e; L = []
    for i, c in enumerate(('#4b4a47', '#3f3e3c', '#565450', '#44423d', '#4e4a44')): L.append(look(f's{i}', color=c, rough=0.96, grit=1.0, mottle=0.45, wear=dict(color='#77736b', rough=0.95, r=0.006, k=0.5), dirt=dict(color='#3a3d26', k=0.85, dist=0.03, haze=0.25), streak=dict(color='#2a2824', k=0.35)))
    gp = look('gp', color='#15130f', rough=1.0); W = 0.3
    for k in range(-1, n + 4):
        for j in range(-2, 12):
            q = rnd((k % n) * 97 + (j % 8) * 13 + 5); x = j * W + (0.15 if k % 2 else 0.0) + 0.02; z = k * e; t = q.uniform(0.0025, 0.0048); d = q.uniform(-0.004, 0.004); lift = q.uniform(0.0, 0.004) if q.random() < 0.8 else q.uniform(0.005, 0.011)
            bm = bmesh.new(); vs = [bm.verts.new((x + a * (W / 2 - 0.004 - q.uniform(0, 0.0012)), y, h)) for a in (-1, 1) for y, h in ((-0.0075 - t - lift, z + d), (-0.001 - t * 0.2, z + e + 0.03), (0.004, z + e + 0.03), (0.004, z + d))]
            for f in ((0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4), (3, 7, 6, 2), (0, 4, 7, 3), (1, 2, 6, 5)): bm.faces.new([vs[m] for m in f])
            bmesh.ops.recalc_face_normals(bm, faces=bm.faces); o = new_obj('t', bm, L[q.randrange(5)]); bevel(o, 0.0012, 1, 30); box_uv(o, 2); P.append(o)
    P.append(box((4, 0.004, 4), (1.2, 0.012, 1.2), gp, b=0)); return tile(P, 'shingle', (2.4, H), 2048, define={})


def scans():
    """scans that are good as they are: only packed, toned and scaled"""
    for name, asset, res, k in (
            ('brick_old', 'brick_wall_001', '2k', dict(sat=0.78, val=1.0)), ('brick_red', 'red_brick', '1k', dict(sat=0.62, val=0.85)), ('block', 'concrete_block_wall', '1k', dict(sat=0.35, val=1.0, white=0.80)), ('concrete', 'concrete_wall_006', '1k', dict(sat=0.35, val=1.5)),
            ('floor_wood', 'wood_floor_worn', '2k', dict(sat=0.8, val=0.9)), ('floor_tile', 'floor_tiles_06', '2k', dict(sat=0.7, val=1.15)), ('plaster', 'painted_plaster_wall', '1k', dict(sat=0.0, val=1.0, white=0.85)), ('cedar', 'weathered_brown_planks', '1k', dict(sat=0.7, val=1.0)), ('planks', 'weathered_planks', '1k', dict(sat=0.8, val=1.0)), ('sheet', 'corrugated_iron_02', '1k', dict(sat=0.8, val=1.0)), ('sheet_rust', 'worn_corrugated_iron', '1k', dict(sat=0.85, val=1.0))):
        d = ph(asset, res, 'tex'); fs = {f.split('.')[0]: os.path.join(d, f) for f in os.listdir(d)}; mm = json.load(open(os.path.join(SCRATCH, 'ph_textures.json')))[asset]['dimensions'][0] / 1000
        a = np.asarray(Image.open(fs['Diffuse']).convert('RGB'), np.float32) / 255; l = a @ np.array([0.3, 0.59, 0.11], np.float32); a = l[..., None] + (a - l[..., None]) * k['sat']; a = a * k['val']
        if 'white' in k: a = a / a.mean() * k['white']
        p = os.path.join(WORK, name + '_a.png'); Image.fromarray((np.clip(a, 0, 1) * 255 + 0.5).astype(np.uint8)).save(p); ship_maps(name, p, fs['nor_gl'], fs['arm']); print(name, asset, mm, 'm, mean', np.clip(a, 0, 1).mean((0, 1)).round(2), flush=True)


def grime():
    """the noise every wall's dirt is broken up with: clouds, runs, fine"""
    from cars import tile_noise
    n = 512; a = tile_noise(n, 2.4, 11, 2); b = tile_noise(n, 1.7, 12, 3); r_ = tile_noise(n, 1.3, 13, 8); k = np.fft.fftfreq(n) * n
    x = np.fft.ifft2(np.fft.fft2(np.random.default_rng(3).standard_normal((n, n))) * np.exp(-(np.abs(k)[:, None] / 5) ** 2) * np.where(np.abs(k)[None] < 1, 0, 1 / np.maximum(np.abs(k)[None], 1) ** 0.5)).real; x = np.clip(0.5 + x / x.std() * 0.2, 0, 1)
    p = os.path.join(TEX, 'grime.webp'); Image.fromarray((np.dstack([a, x * 0.75 + b * 0.25, r_]) * 255).astype(np.uint8)).save(p, 'WEBP', quality=90); write_import(p)


ALL = [siding, board, shingle, scans, grime]
if sys.argv[1:] == ['laps']: ALL = [lambda: laps(16)]; ALL[0].__name__ = 'laps'
if __name__ == '__main__':
    want = sys.argv[1:]
    for f in ALL:
        if not want or f.__name__ in want: print(f.__name__, f(), flush=True)
    write_credits()
