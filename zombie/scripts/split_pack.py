"""Cut an exported .pck in two without touching a byte of what is in it, so that each half stays under a download limit.
   python split_pack.py <in.pck> <out main.pck> <out folder for the second pack>
The second pack gets the largest pictures; scripts/packs.gd finds and adds it when the game starts."""
import hashlib, os, struct, sys, zlib

def read(path):
    f = open(path, 'rb'); h = struct.unpack('<4sIIIIIQ', f.read(32)); assert h[0] == b'GDPC' and h[1] == 2, h
    f.seek(64, 1); n, = struct.unpack('<I', f.read(4)); base = h[6]; ent = []
    for _ in range(n):
        l, = struct.unpack('<I', f.read(4)); p = f.read(l).rstrip(b'\0').decode(); o, s = struct.unpack('<QQ', f.read(16)); md5 = f.read(16); fl, = struct.unpack('<I', f.read(4))
        ent.append((p, base + o, s, md5, fl))
    return f, h, ent

def write(path, ver, items):
    """items: (path, md5, flags, size, reader)"""
    def name(p):
        b = p.encode(); return b + b'\0' * ((4 - len(b) % 4) % 4)
    head = 32 + 64 + 4 + sum(4 + len(name(p)) + 16 + 16 + 4 for p, *_ in items); base = (head + 31) // 32 * 32
    with open(path, 'wb') as g:
        g.write(struct.pack('<4sIIIIIQ', b'GDPC', 2, *ver, 0, base) + b'\0' * 64 + struct.pack('<I', len(items))); off = 0; at = []
        for p, md5, fl, s, _ in items:
            nm = name(p); g.write(struct.pack('<I', len(nm)) + nm + struct.pack('<QQ', off, s) + md5 + struct.pack('<I', fl)); at.append(off); off = (off + s + 31) // 32 * 32
        for (p, md5, fl, s, rd), o in zip(items, at):
            g.seek(base + o); g.write(rd())
        g.truncate(max(g.tell(), base + off))

def main(src, out, folder):
    f, h, ent = read(src)
    def rd(e):
        def go(): f.seek(e[1]); return f.read(e[2])
        return go
    packed = {}
    for e in ent: packed[e[0]] = len(zlib.compress(rd(e)(), 1))
    total = sum(packed.values()); second = set(); have = 0
    for e in sorted(ent, key=lambda e: -packed[e[0]]):
        if e[0].endswith(('.ctex', '.ctexarray')) and have + packed[e[0]] < total * 0.52: second.add(e[0]); have += packed[e[0]]
    key = hashlib.sha256(b''.join(e[3] for e in ent)).hexdigest()[:8]; want = 'REKINDLE-data-%s.pck' % key
    row = lambda e: (e[0], e[3], e[4], e[2], rd(e))
    note = want.encode(); pre = 'res://' if ent[0][0].startswith('res://') else ''
    write(out, h[2:5], [row(e) for e in ent if e[0] not in second] + [(pre + 'data_pack.txt', hashlib.md5(note).digest(), 0, len(note), lambda: note)])
    write(os.path.join(folder, want), h[2:5], [row(e) for e in ent if e[0] in second])
    print('%d files, %d of them in %s (about %d of %d MB packed)' % (len(ent), len(second), want, have >> 20, total >> 20))

main(*sys.argv[1:4])
