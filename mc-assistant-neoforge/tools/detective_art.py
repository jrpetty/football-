"""[detective] The detective game's pixel art, 16x16, the vanilla way (an outline, a few shades, a highlight):
the Crime Board's cork face, crime scene tape, the evidence marker, the traces a crime leaves on the ground (boot prints,
blood, torn cloth, a note, hairs, splinters, a tool), the evidence bag and what can be sealed in it, the magnifying glass,
the case notebook, and the sheet over a body seen from afar.

python3 detective_art.py <assets/mc_assistant dir>
"""
import os
import random
import sys

from PIL import Image

OUT = sys.argv[1]


def hexc(h, a=255):
    h = h.lstrip('#')
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


def save(img, rel):
    path = os.path.join(OUT, 'textures', rel + '.png')
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)


def blank():
    return Image.new('RGBA', (16, 16), (0, 0, 0, 0))


def put(img, x, y, c):
    if 0 <= x < 16 and 0 <= y < 16:
        img.putpixel((x, y), c)


def rect(img, x0, y0, x1, y1, c):
    for x in range(x0, x1 + 1):
        for y in range(y0, y1 + 1):
            put(img, x, y, c)


def draw(img, rows, pal, ox=0, oy=0):
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch in pal:
                put(img, ox + x, oy + y, pal[ch])


R = random.Random(7)

# ---------------------------------------------------------------------------------------------- the crime board
CORK = [hexc('#b4895a'), hexc('#a27a4c'), hexc('#c9a274'), hexc('#8e6a42')]
FRAME, FRAME_L, FRAME_D = hexc('#6b4424'), hexc('#8a5a32'), hexc('#4a2e16')
img = blank()
for x in range(16):
    for y in range(16):
        img.putpixel((x, y), R.choice(CORK[:3]) if R.random() > 0.12 else CORK[3])
for i in range(16):
    put(img, i, 0, FRAME_L); put(img, i, 15, FRAME_D); put(img, 0, i, FRAME_L); put(img, 15, i, FRAME_D)
    put(img, i, 1, FRAME); put(img, 1, i, FRAME); put(img, 14, i, FRAME); put(img, i, 14, FRAME)
PAPER, PAPER_D, INK = hexc('#f3eedb'), hexc('#d6cdb0'), hexc('#5e544a')
rect(img, 3, 3, 7, 7, PAPER); rect(img, 3, 7, 7, 7, PAPER_D)
for x in (4, 5, 6): put(img, x, 5, INK)
rect(img, 9, 4, 12, 8, PAPER); rect(img, 9, 8, 12, 8, PAPER_D); put(img, 10, 6, INK); put(img, 11, 6, INK)
rect(img, 5, 9, 9, 12, hexc('#e8dcc0')); rect(img, 6, 10, 8, 11, hexc('#9a7a5a'))   # a face, pinned
STRING = hexc('#b3201c')
for (x, y) in [(5, 4), (6, 4), (7, 4), (8, 4), (9, 5), (10, 5), (8, 7), (8, 8), (7, 9), (11, 9), (11, 10), (10, 11), (9, 11)]:
    put(img, x, y, STRING)
for (x, y) in [(5, 3), (10, 4), (7, 9)]:
    put(img, x, y, hexc('#d23a2e'))
put(img, 12, 11, hexc('#e3b42a'))
save(img, 'block/crime_board_front')

# ---------------------------------------------------------------------------------------------- the tape
Y, Yd, K = hexc('#f2c81e'), hexc('#c99e10'), hexc('#1e1e1e')
img = blank()
for x in range(16):
    for y in range(6, 10):
        put(img, x, y, K if ((x + y) // 2) % 2 == 0 else Y)
    put(img, x, 6, Yd if img.getpixel((x, 6)) == Y else K)
save(img, 'block/crime_tape')
img = blank()
for y in range(16):
    for x in range(7, 9):
        put(img, x, y, Y if y % 4 < 2 else K)
save(img, 'block/crime_tape_edge')
# the item: a roll of it
img = blank()
draw(img, [
    "....kkkkkk....",
    "..kyyyyyyyyk..",
    ".kyykkkyykkyk.",
    "kyykddddkkyyyk",
    "kyykdkkdkyykyk",
    "kykkdkkdkykyyk",
    "kyykddddkkyyyk",
    ".kyykkyykkyyk.",
    "..kyyyyyyyyk..",
    "....kkkkkk....",
], {'k': K, 'y': Y, 'd': hexc('#7a5a2a')}, 1, 3)
for x in range(11, 16):
    put(img, x, 9, Y if x % 2 else K); put(img, x, 10, K if x % 2 else Y)
save(img, 'item/crime_tape')

# ---------------------------------------------------------------------------------------------- the evidence marker
img = blank()
YM, YMd, YMl = hexc('#f2c81e'), hexc('#b8920e'), hexc('#ffe46a')
rect(img, 0, 0, 15, 15, YM)
for i in range(16):
    put(img, i, 0, YMl); put(img, 0, i, YMl); put(img, i, 15, YMd); put(img, 15, i, YMd)
DIGITS = {
    1: ["..kk..", ".kkk..", "..kk..", "..kk..", "..kk..", ".kkkk."],
    2: [".kkkk.", "kk..kk", "...kk.", "..kk..", ".kk...", "kkkkkk"],
    3: ["kkkkk.", "....kk", "..kkk.", "....kk", "kk..kk", ".kkkk."],
    4: ["...kk.", "..kkk.", ".k.kk.", "kkkkkk", "...kk.", "...kk."],
    5: ["kkkkkk", "kk....", "kkkkk.", "....kk", "kk..kk", ".kkkk."],
    6: [".kkkk.", "kk....", "kkkkk.", "kk..kk", "kk..kk", ".kkkk."],
    7: ["kkkkkk", "....kk", "...kk.", "..kk..", "..kk..", "..kk.."],
    8: [".kkkk.", "kk..kk", ".kkkk.", "kk..kk", "kk..kk", ".kkkk."],
    9: [".kkkk.", "kk..kk", "kk..kk", ".kkkkk", "....kk", ".kkkk."],
}


def marker(n):
    img = blank()
    rect(img, 0, 0, 15, 15, YM)
    for i in range(16):
        put(img, i, 0, YMl); put(img, 0, i, YMl); put(img, i, 15, YMd); put(img, 15, i, YMd)
    draw(img, DIGITS[n], {'k': K}, 5, 5)
    return img


save(marker(1), 'block/evidence_marker')
for n in range(1, 10):
    save(marker(n), 'block/evidence_marker_%d' % n)          # each number its own card (the blockstate picks it)
img = blank()
draw(img, [
    "......kk......",
    ".....kyyk.....",
    "....kyykyk....",
    "...kyyyykyk...",
    "..kyykyyykyk..",
    ".kyyykkyyykyk.",
    "kyyyykkyyyykyk",
    "kddddddddddddk",
], {'k': hexc('#3a2a08'), 'y': YM, 'd': YMd}, 1, 5)
save(img, 'item/evidence_marker')

# ---------------------------------------------------------------------------------------------- the traces
MUD, MUDd, MUDl = hexc('#5a3e24', 220), hexc('#3f2a16', 230), hexc('#76553a', 200)
img = blank()
# Two boot prints, a stride apart, toes to the north (the block turns them the way the trail runs): the sole's tread a
# shade darker than the mud pressed round it, the heel apart from the sole.
sole = [".xxx.", "xxxxx", "xyxyx", "xxxxx", "xyxyx", ".xxx.", ".....", ".xxx.", ".xyx.", ".xxx."]
draw(img, sole, {'x': MUD, 'y': MUDd}, 2, 0)
draw(img, sole, {'x': MUD, 'y': MUDd}, 9, 6)
for (x, y) in [(2, 1), (13, 7), (6, 4), (9, 11)]:
    put(img, x, y, MUDl)
save(img, 'block/clue_footprint')
BL, BLd, BLl = hexc('#7a0f0c', 235), hexc('#560806', 240), hexc('#9e1e18', 220)
img = blank()
rect(img, 5, 6, 9, 9, BL); rect(img, 6, 5, 8, 10, BL); put(img, 6, 6, BLl); put(img, 9, 9, BLd)
for (x, y) in [(11, 4), (12, 11), (3, 12), (2, 4), (13, 7)]:
    put(img, x, y, BL)
put(img, 10, 10, BLd)
save(img, 'block/clue_blood')
img = blank()
CL = hexc('#8a6a9a')
draw(img, ["..xxxx..", ".xxyxxx.", "xxxyxxxx", ".xxxxyx.", "..xx.x..", "...x...."], {'x': hexc('#b8a68a'), 'y': hexc('#8e7c62')}, 4, 5)
save(img, 'block/clue_cloth')
img = blank()
rect(img, 4, 4, 11, 11, hexc('#efe8d2')); rect(img, 4, 11, 11, 11, hexc('#cfc6a8')); rect(img, 11, 4, 11, 11, hexc('#d8cfb2'))
for y in (6, 8, 10):
    for x in range(5, 10):
        put(img, x, y, hexc('#4a4038') if (x + y) % 3 else hexc('#7a7068'))
put(img, 4, 4, (0, 0, 0, 0)); put(img, 5, 4, hexc('#d8cfb2'))
save(img, 'block/clue_note')
img = blank()
HAIR = hexc('#4a3220', 230)
for (x, y) in [(5, 4), (6, 5), (6, 6), (7, 7), (8, 8), (9, 9), (9, 10), (10, 11), (7, 4), (8, 5), (8, 6), (9, 7), (10, 8)]:
    put(img, x, y, HAIR)
save(img, 'block/clue_hair')
img = blank()
WOOD, WOODd = hexc('#9a7446'), hexc('#6e5030')
for (x, y, l) in [(3, 5, 4), (8, 3, 3), (6, 9, 5), (11, 10, 3), (4, 12, 3)]:
    for i in range(l):
        put(img, x + i, y + (i // 2), WOOD if i % 2 else WOODd)
put(img, 9, 7, hexc('#5a5a5a')); put(img, 10, 7, hexc('#8a8a8a'))
save(img, 'block/clue_splinters')
img = blank()
for i in range(9):
    put(img, 3 + i, 12 - i, hexc('#7a5a32'))
rect(img, 10, 2, 13, 4, hexc('#8a8e94')); put(img, 13, 2, hexc('#c4c8cc')); put(img, 11, 5, hexc('#7a0f0c'))
save(img, 'block/clue_tool')
# A bundle of clothes, rolled up and stuffed out of sight: a coat's folds and a sleeve hanging out of it.
img = blank()
draw(img, [
    "...kkkkkk...",
    "..kccccddk..",
    ".kccdccccdk.",
    ".kcccccdcck.",
    "kccdccccccdk",
    "kcccccdccccs",
    ".kcdccccdk.s",
    "..kkccckk..s",
    "....kkk.....",
], {'k': hexc('#3a2e22', 230), 'c': hexc('#8a7a5e'), 'd': hexc('#6e5f46'), 's': hexc('#8a7a5e')}, 2, 3)
save(img, 'block/clue_bundle')

# ---------------------------------------------------------------------------------------------- the evidence bag
BAG, BAGd, BAGl, BAGk = hexc('#d9c49a'), hexc('#a8925e'), hexc('#efe0bc'), hexc('#5a4626')
SEAL = hexc('#b3201c')
BAG_ROWS = [
    "....kkkkkk....",
    "...kllllllk...",
    "...kbbbbbbk...",
    "..kbbbbbbbbk..",
    "..klbbbbbbbk..",
    "..klbbbbbbbk..",
    "..klbbbbbbbk..",
    "..klbbbbbbbk..",
    "..klbbbbbbdk..",
    "..klbbbbbbdk..",
    "..kbbbbbbddk..",
    "..kddddddddk..",
    "...kkkkkkkk...",
]


def bag():
    i = blank()
    draw(i, BAG_ROWS, {'k': BAGk, 'l': BAGl, 'b': BAG, 'd': BAGd}, 1, 2)
    return i


save(bag(), 'item/evidence_bag')
ICONS = {
    'weapon': (["...x", "..x.", ".x..", "h..."], {'x': hexc('#c4c8cc'), 'h': hexc('#6e5030')}),
    'blood': ([".x.", "xxx", "xxx", ".x."], {'x': hexc('#9e1e18')}),
    'cast': (["xx.", "xxx", ".xx", "xx."], {'x': hexc('#6a4a2e')}),
    'note': (["xxxx", "x--x", "xxxx", "x--x"], {'x': hexc('#f3eedb'), '-': hexc('#5e544a')}),
    'cloth': ([".xx.", "xxyx", "xyxx", ".xx."], {'x': hexc('#8a6a9a'), 'y': hexc('#5e4a6e')}),
    'goods': ([".yy.", "yyyy", "yxxy", ".yy."], {'y': hexc('#e3b42a'), 'x': hexc('#a87a14')}),
    'lock': ([".xx.", "x..x", "xxxx", "xkkx"], {'x': hexc('#8a8e94'), 'k': hexc('#4a4e54')}),
    'hair': (["x...", ".x.x", "..x.", ".x.x"], {'x': hexc('#4a3220')}),
}
for name, (rows, pal) in ICONS.items():
    i = bag()
    draw(i, rows, pal, 6, 7)
    # the red seal and the tag
    put(i, 7, 3, SEAL); put(i, 8, 3, SEAL); put(i, 7, 4, SEAL); put(i, 8, 4, hexc('#7a0e0c'))
    put(i, 12, 12, hexc('#f3eedb')); put(i, 13, 13, hexc('#f3eedb')); put(i, 12, 13, hexc('#d6cdb0'))
    save(i, 'item/evidence_bag_' + name)

# ---------------------------------------------------------------------------------------------- the magnifying glass
img = blank()
draw(img, [
    "....bbbb......",
    "...bgggwb.....",
    "..bgwggggb....",
    "..bgggggg b...",
    "..bggggggb....",
    "..bggggggb....",
    "...bggggb.....",
    "....bbbbh.....",
    ".........hh...",
    "..........hh..",
    "...........hd.",
    "............dd",
], {'b': hexc('#b8862a'), 'g': hexc('#9fd0e6', 200), 'w': hexc('#f4fbff'), 'h': hexc('#6e4a26'), 'd': hexc('#4a2e16')}, 1, 1)
put(img, 4, 3, hexc('#e8c25a'))
save(img, 'item/magnifying_glass')

# ---------------------------------------------------------------------------------------------- the case notebook
img = blank()
draw(img, [
    ".kkkkkkkkkk.",
    "krrrrrrrrrpk",
    "krrrrrrrrrpk",
    "krryyyyyrrpk",
    "krrrrrrrrrpk",
    "krrrrrrrrrpk",
    "krrrrrrrrrpk",
    "krrrrrrrrrpk",
    "krrrrrrrrrpk",
    "krrrrrrrrrpk",
    "krrrrrrrrrpk",
    ".kkkkkkkkkk.",
], {'k': hexc('#2a1a10'), 'r': hexc('#6e2a22'), 'y': hexc('#d8b04a'), 'p': hexc('#efe8d2')}, 2, 2)
for y in range(4, 13):
    put(img, 3, y, hexc('#8e3a2e'))
put(img, 12, 1, hexc('#b3201c')); put(img, 12, 0, hexc('#b3201c'))
save(img, 'item/case_notebook')

# ---------------------------------------------------------------------------------------------- the sheet
img = Image.new('RGBA', (16, 16), hexc('#d8d2c2'))
for x in range(16):
    for y in range(16):
        if (x * 3 + y * 5) % 11 == 0:
            img.putpixel((x, y), hexc('#c4bdaa'))
        if (x + y * 2) % 13 == 0:
            img.putpixel((x, y), hexc('#e6e1d4'))
save(img, 'entity/body_sheet')
print('detective art written')
