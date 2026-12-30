"""Printed matter, part three: things to read, seeds, cartridges, boxes and sacks of the trades."""
from labels1 import *
import labels1


def ridge(a, x0, x1, y, amp, scale, c, seed, base):
    """a hill line filled down to `base`"""
    n = 140; f = fractal(n + 1, 4, scale, seed, 5)[0]; a.poly([(x0, base)] + [(x0 + (x1 - x0) * i / n, y - (f[i] - .5) * 2 * amp) for i in range(n + 1)] + [(x1, base)], c)


def pine(a, x, y, h, c):
    for k in range(7): q = k / 7; w = h * (0.05 + 0.20 * q); yy = y - h + h * q; a.poly([(x, yy - h * .06), (x + w, yy + h * .17), (x - w, yy + h * .17)], c)
    a.rect(x - h * .02, y - h * .02, x + h * .02, y + h * .05, c)


def stag(a, cx, y, s, c):
    P = lambda pts: [(cx + u * s, y + v * s) for u, v in pts]
    a.poly(P([(-.55, -.62), (-.30, -.70), (.20, -.68), (.40, -.80), (.52, -1.05), (.50, -1.18), (.62, -1.22), (.86, -1.10), (.84, -1.02), (.70, -1.00), (.66, -.80), (.56, -.56), (.44, -.44), (.40, 0), (.32, 0), (.32, -.36), (.24, -.40), (.22, 0), (.14, 0), (.14, -.40), (-.24, -.38), (-.36, -.42), (-.34, -.20), (-.38, 0), (-.46, 0), (-.44, -.22), (-.50, -.36), (-.52, 0), (-.60, 0), (-.60, -.36)]), c)
    for sg, o in ((1, 0.0), (-1, 0.02)):
        q = [(.56, -1.18), (.50 - .10 * sg, -1.42), (.52 - .22 * sg, -1.66), (.60 - .16 * sg, -1.86)]; a.line(P(q), c, s * .035)
        for (x, yy), (dx, dy) in zip(q[1:], ((.16, -.12), (.17, -.12), (.10, -.10))): a.line(P([(x, yy), (x + dx, yy + dy)]), c, s * .028)
    a.poly(P([(.50, -1.16), (.36, -1.24), (.46, -1.10)]), c)


def autumn(a, x0, y0, x1, y1, seed=1, top=('#d98a3c', '#f2d79a')):
    a.grad(x0, y0, x1, y1, *top); h = y1 - y0; ridge(a, x0, x1, y0 + h * .46, h * .16, 40, '#7d8aa0', seed, y1); ridge(a, x0, x1, y0 + h * .56, h * .10, 34, '#5c6a72', seed + 1, y1); ridge(a, x0, x1, y0 + h * .64, h * .06, 24, '#8a5a2a', seed + 2, y1); r = random.Random(seed)
    for i in range(70): x = r.uniform(x0, x1); yy = y0 + h * (.66 + r.random() * .05); s = r.uniform(.03, .06) * h; a.ell(x, yy, s * .55, s * .7, r.choice(('#b8541c', '#d28a24', '#8f3a18', '#c96f1e', '#5f5a24')))
    a.grad(x0, y0 + h * .72, x1, y0 + h * .86, '#c98a4c', '#4a5a68'); [a.line([(xx := r.uniform(x0, x1), yy := y0 + h * r.uniform(.73, .855)), (xx + r.uniform(20, 90), yy)], '#f2d7a044', 2) for _ in range(70)]
    ridge(a, x0, x1, y0 + h * .87, h * .03, 30, '#2a2014', seed + 4, y1)


def boxline(a, t, x, y, f, s, c, bg, pad=10, anchor='lm'): w = a.width(t, f, s); a.rect(x - pad, y - s * .62, x + w + pad, y + s * .62, bg); a.text(x, y, t, f, s, c, 'lm')


@label
def magazine():
    """back 0-760 | front 760-1520, 1000 high"""
    a = Art(1520, 1000, '#ffffff', ss=1); autumn(a, 760, 0, 1520, 1000, 7); pine(a, 830, 905, 330, '#241c12'); pine(a, 900, 930, 250, '#2a2116'); pine(a, 1470, 915, 380, '#221a10'); stag(a, 1160, 896, 230, '#1c140c'); a.text(1140, 88, 'VALLEY', 'passion', 170, '#fff4d8', w=680); a.text(1140, 196, 'OUTDOORS', 'passion', 122, '#fff4d8', w=680); a.text(780, 20, 'THE AUTUMN ISSUE', 'condb', 24, '#3a1c08', 'lm'); a.text(1500, 20, '$6.99 US', 'condb', 24, '#3a1c08', 'rm')
    a.text(784, 300, 'RUT', 'archivo', 66, '#a3241c', 'lm'); a.text(784, 352, 'ON!', 'archivo', 66, '#a3241c', 'lm'); a.text(784, 398, 'Where the big ones bed', 'condb', 27, '#2a1408', 'lm'); a.text(1500, 292, '12 knots that', 'oswald', 34, '#2a1408', 'rm'); a.text(1500, 332, 'will save your life', 'oswald', 34, '#2a1408', 'rm'); a.text(784, 960, 'TESTED: 9 stoves under $40', 'condb', 32, '#ffe9b8', 'lm'); a.barcode(1370, 870, 130, 100); a.text(784, 922, 'Elk chili for the whole camp', 'oleo', 34, '#ffffff', 'lm')
    a.grad(0, 0, 760, 1000, '#1a3a5a', '#0c1a2a'); a.text(380, 120, 'SHE STARTS.', 'archivo', 96, '#ffffff', w=660); a.text(380, 200, 'Every time.', 'playball', 78, '#f2c230'); a.poly([(150, 640), (170, 520), (330, 500), (380, 400), (600, 400), (660, 510), (690, 640)], '#b8321f'); a.poly([(390, 420), (490, 420), (490, 500), (350, 500)], '#9fc0d0'); a.poly([(505, 420), (590, 420), (632, 500), (505, 500)], '#9fc0d0'); a.rect(130, 600, 710, 650, '#8f2415'); [(a.ell(x, 660, 66, 66, '#111111'), a.ell(x, 660, 34, 34, '#c0c4c8'), a.ell(x, 660, 12, 12, '#222222')) for x in (260, 590)]; a.rect(0, 724, 760, 730, '#3a5a7a'); a.para(80, 770, 600, 'The new Pioneer half-ton. 0% APR for 72 months. Offer ends December 31. See your valley dealer and bring the family.', 'cond', 34, '#d8e2ea'); a.text(380, 950, 'BAKER MOTORS  ·  HOLLIS CREEK', 'condb', 36, '#f2c230'); a.save('magazine', scuff=0.25, stain=0.12, fade=0.04, crease=1.0)


@label
def guns_mag():
    a = Art(1520, 1000, '#1c1e20', ss=1); a.grad(760, 0, 1520, 1000, '#3a3e42', '#0e0f10'); a.ell(1140, 560, 420, 360, '#5a6066'); a.im.paste(a.im.filter(ImageFilter.GaussianBlur(50)).crop((760, 230, 1520, 1000)), (760, 230)); a.d = ImageDraw.Draw(a.im); a.text(1140, 78, 'GUNS & AMMO', 'anton', 128, '#e8402a', w=700); a.text(1470, 160, 'MONTHLY', 'oswald', 48, '#ffffff', 'rm', track=8)
    P = lambda pts, cx=1140, cy_=560, s=250: [(cx + x * s, cy_ + y * s) for x, y in pts]; ink = '#0c0d0e'; hi = '#7a8086'; a.poly(P([(-1.05, -.42), (.98, -.42), (1.03, -.36), (1.03, -.10), (-1.0, -.10), (-1.08, -.18)]), ink); a.poly(P([(-1.02, -.405), (.98, -.405), (.98, -.37), (-1.02, -.37)]), hi); [a.line(P([(-.92 + i * .06, -.36), (-.96 + i * .06, -.14)]), '#4a4f54', 5) for i in range(7)]; a.poly(P([(-.98, -.10), (.80, -.10), (.80, .02), (.30, .06), (-.02, .08), (-.30, .10), (-.46, .82), (-1.02, .76), (-.84, .10)]), '#17191b'); a.poly(P([(-.42, .10), (-.80, .10), (-.96, .70), (-.52, .74)]), '#4a2c1a'); a.arc(1140 - .10 * 250, 560 + .10 * 250, 52, 0, 180, ink, 16); a.line(P([(-.14, .06), (-.10, .20)]), ink, 14)
    a.text(784, 250, '9MM VS .45', 'archivo', 60, '#ffffff', 'lm'); a.text(784, 300, 'the argument that never ends', 'condb', 30, '#f2c230', 'lm'); a.text(784, 862, 'CLEAN IT, OIL IT, LOVE IT', 'oswald', 44, '#ffffff', 'lm'); a.text(784, 910, 'A 12-page maintenance special', 'condb', 30, '#f2c230', 'lm'); a.text(784, 958, 'Reloading at the kitchen table', 'condb', 30, '#ffffff', 'lm'); a.barcode(1360, 870, 140, 104)
    a.rect(0, 0, 760, 1000, '#5a1812'); a.rect(50, 50, 710, 950, None, '#d8b060', 6); a.text(380, 220, 'RIDGEBACK', 'slab', 110, '#d8b060', w=600); a.text(380, 310, 'AMMUNITION', 'oswald', 60, '#f2e6c8', track=10); [(a.rect(230 + i * 110, 480, 290 + i * 110, 680, '#c08a30', '#6a4210', 3), a.ell(260 + i * 110, 480, 30, 74, '#b06a3a', '#6a3a18', 3), a.rect(226 + i * 110, 684, 294 + i * 110, 700, '#c08a30', '#6a4210', 3)) for i in range(3)]; a.text(380, 800, 'WHEN IT HAS TO WORK', 'oswald', 54, '#f2e6c8'); a.text(380, 870, 'THE DALLES, OREGON', 'condb', 32, '#d8b060'); a.save('guns_mag', scuff=0.25, stain=0.12, fade=0.04, crease=1.0)


def cover(name, H, back, spine, front, bg, fn, spinefn, backfn, **k):
    a = Art(back + spine + front, H, bg, ss=1); fn(a, back + spine, front); spinefn(a, back, spine); backfn(a, back); a.save(name, **{**dict(scuff=0.35, stain=0.25, fade=0.08, crease=0.35), **k})


def spine_text(a, x, w, H, t, f, size, c, maxl=None):
    m = Art(int(maxl or H * .7), int(w), '#00000000', ss=1); m.text(m.w / 2, m.h / 2, t, f, size, c, w=m.w * .96); a.paste(m.done().rotate(-90, expand=True), x, (H - m.w) / 2, w)


@label
def b_carp():
    def fr(a, x, w):
        a.rect(x, 0, x + w, 1000, '#d8a43c'); a.rect(x, 560, x + w, 1000, '#7a3a1c'); a.text(x + w / 2, 110, 'CARPENTRY', 'slab', 104, '#3a1a0c', w=w * .86); a.text(x + w / 2, 186, 'FOR BEGINNERS', 'oswald', 60, '#7a3a1c', w=w * .8, track=4); a.text(x + w / 2, 940, 'HAROLD PRUITT', 'oswald', 42, '#f2dca8', track=5); cx = x + w / 2
        a.poly([(x + 90, 470), (x + 560, 360), (x + 580, 420), (x + 120, 560)], '#e8d0a0', '#3a1a0c', 5); [a.line([(x + 130 + i * 70, 474 - i * 16), (x + 200 + i * 60, 462 - i * 14)], '#b8904c', 4) for i in range(6)]; q = [(x + 190, 700), (x + 640, 520), (x + 660, 640), (x + 220, 760)]; a.poly(q, '#c8ccd0', '#2a1a10', 5); n = 34; a.poly([(x + 220 + (440) * i / n, 760 - 120 * i / n + (14 if i % 2 else 0)) for i in range(n + 1)] + [(x + 655, 610), (x + 215, 735)], '#c8ccd0'); a.poly([(x + 60, 700), (x + 200, 660), (x + 230, 780), (x + 110, 830), (x + 50, 800)], '#a8501c', '#2a1a10', 5); a.ell(x + 135, 750, 40, 26, '#7a3a1c', '#2a1a10', 5); a.text(cx, 870, '64 projects with a saw, a hammer and patience', 'oleo', 34, '#f2dca8', w=w * .84)
    cover('b_carp', 1000, 700, 110, 700, '#7a3a1c', fr, lambda a, x, w: (a.rect(x, 0, x + w, 1000, '#3a1a0c'), spine_text(a, x, w, 1000, 'CARPENTRY FOR BEGINNERS', 'slab', 58, '#d8a43c', 760)), lambda a, w: (a.para(80, 120, 540, 'Anybody can build a table that stands. Harold Pruitt shows you how, then a shelf, a door, a shed and a roof to go over it. Measure twice, cut once, and keep your thumb out of it.', 'crete', 34, '#f2dca8'), a.barcode(380, 820, 240, 130)))


@label
def b_eng():
    def fr(a, x, w):
        a.grad(x, 0, x + w, 1000, '#16324a', '#0c1c2c'); r = random.Random(5)
        for i in range(60):
            px, py = x + r.randrange(1, 28) * 25, r.randrange(12, 34) * 25; P = [(px, py)]
            for _ in range(4): d = r.choice(((1, 0), (-1, 0), (0, 1), (0, -1), (1, 1))); l = r.randrange(2, 6) * 25; px, py = min(max(px + d[0] * l, x + 20), x + w - 20), min(max(py + d[1] * l, 300), 860); P.append((px, py))
            a.line(P, r.choice(('#3f7a9a', '#2c5a78', '#58a0b8')), 5); a.ell(*P[-1], 9, 9, '#e0b040'); a.ell(*P[-1], 4, 4, '#0c1c2c')
        a.rect(x + 200, 470, x + 500, 690, '#101418', '#8a9098', 5); [(a.rect(x + 170, 490 + i * 32, x + 200, 504 + i * 32, '#b8bcc0'), a.rect(x + 500, 490 + i * 32, x + 530, 504 + i * 32, '#b8bcc0')) for i in range(6)]; a.text(x + 350, 580, 'HC-2217', 'type', 44, '#b8bcc0'); a.text(x + w / 2, 110, 'ELECTRICAL', 'archivo', 100, '#ffffff', w=w * .86); a.text(x + w / 2, 206, 'ENGINEERING', 'archivo', 84, '#e0b040', w=w * .86); a.text(x + w / 2, 268, 'PRINCIPLES AND PRACTICE  ·  FOURTH EDITION', 'condb', 28, '#c8d8e2'); a.text(x + w / 2, 930, 'R. OKAFOR   ·   L. LINDQVIST', 'oswald', 40, '#ffffff')
    cover('b_eng', 1000, 720, 170, 720, '#12283c', fr, lambda a, x, w: (a.rect(x, 0, x + w, 1000, '#e0b040'), spine_text(a, x, w, 1000, 'ELECTRICAL ENGINEERING', 'archivo', 72, '#12283c', 860)), lambda a, w: (a.para(80, 120, 560, 'From Ohm to the grid: circuits, machines, power distribution, control. With 412 worked examples and answers to the odd-numbered problems only.', 'cond', 36, '#c8d8e2'), a.rect(440, 700, 660, 780, '#f2c230'), a.text(550, 740, 'USED  $48', 'archivo', 38, '#a3241c'), a.barcode(420, 820, 240, 130)))


@label
def b_aid():
    def fr(a, x, w):
        a.rect(x, 0, x + w, 1000, '#5a6044'); a.rect(x + 30, 30, x + w - 30, 970, None, '#1c1e14', 5); a.text(x + w / 2, 110, 'FM 8-14', 'ops', 54, '#1c1e14'); a.ell(x + w / 2, 380, 170, 170, '#e6e2d2'); s = 118; a.rect(x + w / 2 - s, 380 - s / 3, x + w / 2 + s, 380 + s / 3, '#2f5a3a'); a.rect(x + w / 2 - s / 3, 380 - s, x + w / 2 + s / 3, 380 + s, '#2f5a3a'); a.text(x + w / 2, 650, 'FIELD', 'ops', 130, '#1c1e14', w=w * .7); a.text(x + w / 2, 780, 'MEDICINE', 'ops', 118, '#1c1e14', w=w * .82); a.text(x + w / 2, 880, 'WOUNDS · FRACTURES · INFECTION', 'condb', 34, '#1c1e14'); a.text(x + w / 2, 930, 'KEEP DRY. KEEP WITH YOU.', 'condb', 28, '#1c1e14')
    cover('b_aid', 1000, 700, 90, 700, '#5a6044', fr, lambda a, x, w: (a.rect(x, 0, x + w, 1000, '#3f452e'), spine_text(a, x, w, 1000, 'FIELD MEDICINE', 'ops', 52, '#d8d4c0', 640)), lambda a, w: (a.para(70, 90, 560, 'STOP THE BLEEDING. CLEAN THE WOUND. CLOSE IT. KEEP IT CLEAN. In that order, every time.', 'condb', 42, '#1c1e14'), a.para(70, 360, 560, 'Pressure first. If pressure fails, more pressure. A tourniquet goes high and tight, and somebody writes down the time.', 'cond', 34, '#1c1e14')), stain=0.5, scuff=0.5)


@label
def b_scav():
    def fr(a, x, w):
        a.rect(x, 0, x + w, 1000, '#e8e0c8'); a.rect(x, 0, x + w, 250, '#3f6a3a'); a.text(x + w / 2, 90, 'URBAN', 'bevan', 100, '#f2ead0', w=w * .7); a.text(x + w / 2, 190, 'FORAGING', 'bevan', 96, '#f2ead0', w=w * .84); r = random.Random(3); [a.rect(x + 30 + i * 84, 640 - h, x + 104 + i * 84, 700, c) for i, (h, c) in enumerate(((190, '#8a8f94'), (260, '#6f757c'), (150, '#9a9690'), (300, '#7a7f86'), (210, '#8c8a86'), (120, '#a09c94'), (240, '#74787e'), (170, '#8f8c88')))]; [a.rect(x + 42 + i * 84 + (k % 3) * 20, 640 - 20 * (k // 3) - 60, x + 52 + i * 84 + (k % 3) * 20, 648 - 20 * (k // 3) - 60, r.choice(('#e8d070', '#3a4048', '#3a4048'))) for i in range(8) for k in range(12)]; a.rect(x, 700, x + w, 850, '#4a4a44')
        for i in range(26):
            px, h = x + r.uniform(20, w - 20), r.uniform(60, 190); a.line([(px, 850), (px + r.uniform(-20, 20), 850 - h)], '#3f6a2a', 6); [a.ell(px + r.uniform(-34, 34), 850 - h * q, 20, 9, r.choice(('#4f7a34', '#6a944a', '#3f6428'))) for q in (.3, .5, .7, .9)]
        [(a.ell(x + 120 + i * 230, 640, 34, 34, '#f0c020'), a.ell(x + 120 + i * 230, 640, 16, 16, '#d89a10')) for i in range(3)]; a.rect(x, 850, x + w, 1000, '#3f6a3a'); a.text(x + w / 2, 896, 'What to eat, what to take, what to leave', 'oleo', 36, '#f2ead0', w=w * .88); a.text(x + w / 2, 956, 'JUNE HALVORSEN', 'oswald', 38, '#e8c84a', track=6)
    cover('b_scav', 1000, 660, 84, 660, '#3f6a3a', fr, lambda a, x, w: (a.rect(x, 0, x + w, 1000, '#2f522c'), spine_text(a, x, w, 1000, 'URBAN FORAGING', 'bevan', 48, '#f2ead0', 700)), lambda a, w: (a.para(70, 90, 520, 'Dandelions in the parking lot, walnuts behind the bank, and a whole larder in the houses nobody came back to. A field guide to the town you thought you knew.', 'crete', 36, '#f2ead0'), a.barcode(360, 820, 240, 130)))


@label
def b_novel():
    def fr(a, x, w):
        a.grad(x, 0, x + w, 1000, '#24486a', '#d88a5c'); a.ell(x + w * .62, 520, 90, 90, '#f7d9a4'); r = random.Random(8); ridge(a, x, x + w, 590, 60, 40, '#3a3a58', 3, 640); a.grad(x, 640, x + w, 1000, '#a8604c', '#1a2438'); [a.line([(px := x + r.uniform(0, w), py := r.uniform(645, 960)), (min(px + r.uniform(20, 120), x + w), py)], '#f7d9a455', 3) for _ in range(90)]; a.poly([(x + 120, 720), (x + 420, 720), (x + 390, 770), (x + 160, 770)], '#141a26'); a.rect(x + 180, 680, x + 350, 720, '#141a26'); a.rect(x + 280, 640, x + 304, 680, '#141a26'); [a.rect(x + 192 + i * 26, 690, x + 206 + i * 26, 704, '#f7d9a4') for i in range(6)]
        a.text(x + w / 2, 80, 'MARGARET VOSS', 'oswald', 58, '#f7e6c4', track=6, w=w * .86); a.text(x + w / 2, 218, 'The Last', 'playball', 118, '#ffffff', w=w * .8); a.text(x + w / 2, 340, 'Ferry', 'playball', 150, '#ffffff'); a.text(x + w / 2, 880, '"I missed my stop. Twice."', 'crete', 36, '#f7e6c4'); a.text(x + w / 2, 945, 'OVER A MILLION SOLD', 'condb', 32, '#f7d9a4')
    cover('b_novel', 1000, 620, 170, 620, '#1a2438', fr, lambda a, x, w: (a.rect(x, 0, x + w, 1000, '#1a2438'), spine_text(a, x, w, 1000, 'THE LAST FERRY   VOSS', 'oswald', 76, '#f7d9a4', 860), [a.line([(x + w * q + random.Random(int(q * 99) + i).uniform(-2, 2), 1000 * i / 40) for i in range(41)], '#d8d0c4', 5 if abs(q - .55) < .1 else 3) for q in (.22, .38, .55, .60, .74)]), lambda a, w: (a.para(60, 90, 500, 'Every evening at six the ferry leaves for the island. Every evening Anna Hale watches it go. Then one night in October it comes back empty.', 'crete', 38, '#f7e6c4'), a.barcode(330, 830, 230, 120), a.text(60, 880, '$8.99', 'condb', 40, '#f7e6c4', 'lm')), crease=1.6, scuff=0.5)


SEEDS = dict(carrot=('Carrots', 'Danvers Half Long', '#c4521a', 'p_carrot', '75 days', '1/2 in', '3 in'), corn=('Sweet Corn', 'Golden Bantam', '#b8860c', 'p_corn', '80 days', '1 in', '10 in'), wheat=('Wheat', 'Hard Red Spring', '#8a6420', 'p_wheat', '110 days', '1 in', '2 in'), tomato=('Tomato', 'Valley Girl', '#a8261a', 'p_tomato', '70 days', '1/4 in', '24 in'), cabbage=('Cabbage', 'Winter King', '#2f6a35', 'p_cabbage', '95 days', '1/2 in', '18 in'), pumpkin=('Pumpkin', 'Small Sugar', '#b8560c', 'p_pumpkin', '105 days', '1 in', '48 in'), hemp=('Hemp', 'Fibre variety', '#3a5a2c', 'p_hemp', '100 days', '1/2 in', '4 in'))


def seed_art(k):
    n, var, c, photo, days, deep, apart = SEEDS[k]; a = Art(1024, 720, '#ece2c4'); a.rect(0, 0, 512, 720, '#ece2c4'); a.rect(18, 18, 494, 702, None, c, 8); a.rect(32, 32, 480, 688, None, c, 2); a.text(256, 74, 'HOLLIS CREEK SEED CO.', 'slab', 32, '#3a2a18', w=400); a.text(256, 142, n, 'lobster', 96, c, w=420); a.text(256, 206, var, 'crete', 32, '#3a2a18'); a.ell(256, 404, 196, 172, '#f7f0da'); f = ph_(photo)
    if os.path.exists(f): a.photo(f, 74, 246, 438, 562, fit='contain')
    a.poly([(60, 590), (452, 590), (438, 616), (452, 642), (60, 642), (74, 616)], c); a.text(256, 616, 'NET WT 3 g   ·   $1.79', 'condb', 30, '#f7f0da'); a.text(256, 668, 'PACKED FOR THIS SEASON', 'condb', 18, '#3a2a18'); a.rect(512, 0, 1024, 720, '#e6dbba'); a.text(768, 60, n.upper(), 'slab', 50, c, w=420)
    for i, (t, v) in enumerate((('Days to harvest', days), ('Plant depth', deep), ('Space apart', apart))): a.rect(548, 104 + i * 58, 988, 154 + i * 58, '#f2ead0', c, 2); a.text(564, 129 + i * 58, t, 'cond', 28, '#3a2a18', 'lm'); a.text(972, 129 + i * 58, v, 'condb', 30, '#3a2a18', 'rm')
    a.para(548, 300, 440, 'Sow in good loose soil after the last frost. Water in, keep damp until the seedlings show, then thin them out. Save the best plant for next year: you may need it.', 'cond', 28, '#3a2a18', just=True); a.barcode(790, 590, 200, 104); a.text(548, 640, 'LOT 26  TESTED 91%', 'type', 22, '#3a2a18', 'lm'); a.save('seed_' + k, scuff=0.2, stain=0.35, fade=0.1, crease=0.6)


for _k in SEEDS:
    def _f(force=False, k=_k):
        p = os.path.join(ART, f'seed_{k}.png')
        if force or not os.path.exists(p): seed_art(k)
        return p
    VER['seed_' + _k] = _f


@label
def spud_tag():
    a = Art(560, 320, '#cdb78a'); a.ell(52, 160, 20, 20, '#5a4426'); a.text(310, 90, 'SEED POTATOES', 'slab', 58, '#3a2414', w=440); a.text(310, 166, 'do not eat!', 'hand', 74, '#8f2418', rot=-3); a.text(310, 246, 'HOLLIS CREEK SEED CO.', 'condb', 34, '#3a2414'); a.save('spud_tag', scuff=0.15, stain=0.5, fade=0.1, crease=0.5)


def pip(a, x, y, s, k, c):
    if k == 'h': a.ell(x - s * .27, y - s * .15, s * .30, s * .30, c); a.ell(x + s * .27, y - s * .15, s * .30, s * .30, c); a.poly([(x - s * .54, y), (x + s * .54, y), (x, y + s * .66)], c)
    if k == 'c': a.ell(x, y - s * .30, s * .27, s * .27, c); a.ell(x - s * .30, y + s * .10, s * .27, s * .27, c); a.ell(x + s * .30, y + s * .10, s * .27, s * .27, c); a.poly([(x - s * .07, y), (x + s * .07, y), (x + s * .20, y + s * .60), (x - s * .20, y + s * .60)], c)
    if k == 's': a.ell(x - s * .27, y + s * .15, s * .28, s * .28, c); a.ell(x + s * .27, y + s * .15, s * .28, s * .28, c); a.poly([(x - s * .52, y + s * .06), (x + s * .52, y + s * .06), (x, y - s * .60)], c); a.poly([(x - s * .06, y), (x + s * .06, y), (x + s * .20, y + s * .62), (x - s * .20, y + s * .62)], c)


@label
def cards():
    """cells 250 x 350: joker, ace, seven, back | box front (250 x 350), side"""
    a = Art(1024, 720, '#a02018')
    def blank(x, y): a.rect(x + 1, y + 1, x + 249, y + 349, '#f0ebdc', None, 2)
    blank(0, 0); r = '#a8241a'; k_ = '#1a1a1a'; [a.text(24, 40 + i * 30, ch, 'slab', 28, k_) for i, ch in enumerate('JOKER')]; a.poly([(125, 90), (70, 150), (40, 130), (70, 210), (180, 210), (210, 130), (180, 150)], r, k_, 3); [a.ell(x, y, 11, 11, '#e0b040', k_, 2) for x, y in ((125, 84), (40, 126), (210, 126))]; a.ell(125, 238, 46, 44, '#f0d8b8', k_, 3); a.ell(108, 232, 5, 7, k_); a.ell(142, 232, 5, 7, k_); a.arc(125, 244, 24, 20, 160, k_, 4); a.poly([(125, 282), (60, 336), (190, 336)], '#2a4a7a', k_, 3); a.text(196, 300, 'Q', 'marker', 84, '#1f2f8a', rot=-8); pip(a, 226, 316, 34, 's', '#1f2f8a')
    blank(256, 0); a.text(282, 36, 'A', 'slab', 46, r); pip(a, 282, 76, 28, 'h', r); pip(a, 381, 170, 110, 'h', r); a.text(480, 316, 'A', 'slab', 46, r, rot=180)
    blank(512, 0); a.text(538, 36, '7', 'slab', 46, k_); pip(a, 538, 76, 28, 'c', k_); [pip(a, 512 + x, y, 50, 'c', k_) for x, y in ((90, 80), (160, 80), (90, 170), (160, 170), (125, 124), (90, 262), (160, 262))]
    blank(768, 0); a.rect(782, 14, 1004, 336, r); a.rect(790, 22, 996, 328, None, '#f0ebdc', 3)
    for i in range(12):
        for j in range(18): a.poly([(800 + i * 17 + dx, 34 + j * 17 + dy) for dx, dy in ((0, -7), (7, 0), (0, 7), (-7, 0))], '#f0ebdc' if (i + j) % 2 else '#c8584a')
    a.ell(893, 175, 52, 52, '#f0ebdc'); a.ell(893, 175, 46, 46, r)
    def fox(x, y, s): a.poly([(x - s, y - s * .9), (x - s * .35, y - s * .35), (x + s * .35, y - s * .35), (x + s, y - s * .9), (x + s * .8, y + s * .1), (x, y + s), (x - s * .8, y + s * .1)], '#e07a2a', '#3a1408', 2); a.poly([(x - s * .75, y + s * .12), (x - s * .1, y + s * .2), (x, y + s), (x + s * .1, y + s * .2), (x + s * .75, y + s * .12), (x, y + s)], '#f7ead8'); a.ell(x - s * .35, y - s * .02, s * .09, s * .12, '#1a1008'); a.ell(x + s * .35, y - s * .02, s * .09, s * .12, '#1a1008'); a.ell(x, y + s * .90, s * .13, s * .10, '#1a1008')
    fox(893, 172, 32); a.rect(0, 360, 250, 710, r); a.rect(10, 370, 240, 700, None, '#e8c878', 3); a.text(125, 408, 'RED FOX', 'rye', 46, '#e8c878', w=210); fox(125, 520, 66); a.text(125, 630, 'PLAYING CARDS', 'oswald', 28, '#f0ebdc'); a.text(125, 668, 'AIR CUSHION FINISH', 'condb', 18, '#e8c878'); a.rect(256, 360, 320, 710, '#7a1812'); spine_text(a, 256, 64, 1070, 'RED FOX', 'rye', 40, '#e8c878', 300); a.rect(330, 360, 700, 440, '#7a1812'); a.text(450, 400, 'RED FOX', 'rye', 46, '#e8c878'); a.save('cards', scuff=0.25, stain=0.3, fade=0.06, crease=0.4, ink=0.03)


@label
def smokes():
    """front 0-330 x 0-512 | side 336-470 | top 480-810 x 0-134 | inside of the lid"""
    a = Art(840, 512, '#e9e2cf'); a.rect(0, 0, 330, 512, '#e9e2cf'); a.poly([(0, 0), (330, 0), (330, 210), (165, 300), (0, 210)], '#1f4a34'); a.poly([(0, 222), (165, 312), (330, 222), (330, 234), (165, 324), (0, 234)], '#c79a3a'); [pine(a, x, 196, h, '#e9e2cf') for x, h in ((90, 90), (165, 140), (240, 90))]; a.text(165, 370, 'TIMBERLINE', 'bevan', 46, '#1f4a34', w=296); a.text(165, 414, 'FULL FLAVOR', 'oswald', 26, '#a3241c', track=5); a.text(165, 462, '20 CLASS A CIGARETTES', 'condb', 20, '#3a3428'); a.rect(336, 0, 470, 512, '#e9e2cf'); a.rect(336, 0, 470, 190, '#1f4a34'); m = Art(290, 120, '#00000000', ss=1); m.para(4, 4, 280, 'SURGEON GENERAL\'S WARNING: Smoking Causes Lung Cancer, Heart Disease, Emphysema, And May Complicate Pregnancy.', 'condb', 21, '#1a1a1a'); a.paste(m.done().rotate(90, expand=True), 344, 208, 120); a.rect(480, 0, 810, 134, '#1f4a34'); a.text(645, 66, 'TIMBERLINE', 'bevan', 42, '#c79a3a', w=290); a.rect(480, 140, 810, 512, '#ddd4bc'); a.save('smokes', scuff=0.35, stain=0.2, fade=0.05, crease=0.5)


def ammo_box(name, bg, big, small, count, col2, art):
    """front 0-700 x 0-300 | top 0-700 x 306-720 | end 706-1024 x 0-300 | plain card 706-1024 x 306-720"""
    a = Art(1024, 720, bg); a.rect(0, 0, 700, 300, bg); a.rect(0, 212, 700, 300, col2); a.text(24, 74, 'RIDGEBACK', 'slab', 82, '#f2e6c8', 'lm', w=440); a.text(24, 152, big, 'archivo', 70, '#ffffff', 'lm', w=440); a.text(24, 256, small, 'condb', 36, '#1a1410', 'lm'); a.text(676, 256, count, 'archivo', 40, '#1a1410', 'rm'); art(a, 585, 108); a.rect(0, 306, 700, 720, bg); a.rect(24, 330, 676, 696, None, '#f2e6c8', 4); a.text(350, 420, 'RIDGEBACK', 'slab', 104, '#f2e6c8', w=580); a.text(350, 520, big, 'archivo', 78, '#ffffff', w=560); a.text(350, 604, small, 'condb', 40, '#f2e6c8'); a.text(350, 660, 'WARNING: KEEP OUT OF THE REACH OF CHILDREN', 'condb', 24, '#f2e6c8'); a.rect(706, 0, 1024, 300, col2); a.text(865, 60, big, 'archivo', 46, '#1a1410', w=290); a.text(865, 116, small, 'condb', 26, '#1a1410', w=290); a.barcode(770, 160, 190, 116); a.rect(706, 306, 1024, 720, '#a89066'); a.save(name, scuff=0.45, stain=0.25, fade=0.06, crease=0.4)


def cart(a, x, y, w, h, bw, bh, rot=0): a.rect(x - w / 2, y - h / 2, x + w / 2, y + h / 2, '#d0a040', '#5a3a10', 3); a.ell(x, y - h / 2, bw / 2, bh, '#b8683a', '#5a2a10', 3); a.rect(x - w / 2, y - h / 2, x + w / 2, y - h / 2 + h * .5, '#d0a040'); a.rect(x - w * .56, y + h / 2 - 8, x + w * .56, y + h / 2 + 4, '#b88830', '#5a3a10', 3)


@label
def am_9(): ammo_box('am_9', '#8f1f18', '9mm LUGER', '115 GRAIN  FULL METAL JACKET', '50', '#e0b440', lambda a, x, y: [cart(a, x - 46 + i * 46, y + 24, 34, 90, 32, 44) for i in range(3)])
@label
def am_12(): ammo_box('am_12', '#1f3f6a', '12 GAUGE', '2-3/4 IN  00 BUCKSHOT  9 PELLETS', '25', '#d8d2c0', lambda a, x, y: [(a.rect(x - 70 + i * 74, y - 80, x - 14 + i * 74, y + 60, '#b8241c', '#3a0c08', 3), a.rect(x - 74 + i * 74, y + 40, x - 10 + i * 74, y + 92, '#d0a040', '#5a3a10', 3)) for i in range(2)])
@label
def am_308(): ammo_box('am_308', '#2f4a2c', '.308 WINCHESTER', '168 GRAIN  SOFT POINT', '20', '#d8b060', lambda a, x, y: [(a.poly([(x - 60 + i * 60 + dx, y + dy) for dx, dy in ((-18, 92), (18, 92), (18, -20), (10, -44), (10, -62), (0, -112), (-10, -62), (-10, -44), (-18, -20))], '#d0a040', '#5a3a10', 3), a.poly([(x - 60 + i * 60 + dx, y + dy) for dx, dy in ((10, -62), (0, -112), (-10, -62))], '#b8683a')) for i in range(3)])


@label
def batt():
    W, H = 1024, 540; a = Art(W, H, '#17181a'); a.rect(0, 0, W, 120, '#d06a1c'); a.rect(0, 120, W, 132, '#e8e2d0'); m = Art(440, 300, '#00000000', ss=2); m.text(220, 80, 'VOLTEX', 'archivo', 104, '#ffffff', w=420); m.text(220, 168, 'HEAVY DUTY', 'oswald', 50, '#d06a1c', track=6); m.text(220, 240, 'D   1.5 V   LR20', 'condb', 46, '#e8e2d0'); a.paste(m, 292, 170); a.text(60, 60, '+', 'archivo', 90, '#17181a'); a.text(512, 60, '+', 'archivo', 100, '#17181a'); a.para(780, 170, 210, 'CAUTION: Do not recharge, crush or put in fire. May explode or leak. Keep away from children. BEST BEFORE 11-2031', 'condb', 22, '#e8e2d0'); a.barcode(60, 180, 180, 110); a.para(40, 330, 220, 'MADE FOR FLASHLIGHTS, LANTERNS AND LONG NIGHTS.', 'condb', 24, '#d06a1c'); a.text(512, 510, '-', 'archivo', 100, '#e8e2d0'); a.save('batt', scuff=0.4, stain=0.05, fade=0.03, crease=0.0)


@label
def nailbox():
    """front 0-560 x 0-400 | side 566-900 | plain"""
    a = Art(1024, 620, '#b89766'); c = '#1f2a3a'; r = '#9c2a1a'; a.rect(16, 16, 544, 384, None, c, 6); a.text(280, 84, 'IRONWOOD', 'slab', 84, r, w=460); a.text(280, 156, 'COMMON WIRE NAILS', 'condb', 44, c, w=460); a.poly([(110, 226), (430, 212), (430, 224), (110, 238), (100, 232)], c); a.ell(434, 218, 8, 24, c); a.text(280, 296, '16d   3-1/2 IN', 'archivo', 58, c, w=440); a.text(280, 354, 'BRIGHT FINISH   NET WT 1 LB', 'condb', 30, r); a.rect(566, 0, 900, 400, '#b89766'); a.text(733, 90, 'IRONWOOD', 'slab', 54, r, w=290); a.text(733, 150, '16d COMMON', 'condb', 40, c); a.barcode(640, 220, 190, 120); a.rect(0, 410, W_(a), 620, '#a98a5c'); a.save('nailbox', scuff=0.3, stain=0.5, fade=0.1, crease=0.9, ink=0.1)


def W_(a): return a.w


@label
def boltbag():
    a = Art(520, 300, '#e6e2d6'); a.rect(0, 0, 520, 84, '#1f3a5a'); a.text(260, 44, 'IRONWOOD FASTENERS', 'condb', 44, '#ffffff', w=480); a.text(260, 138, 'HEX BOLT + NUT', 'archivo', 48, '#1a1a1a', w=470); a.text(260, 192, '3/8-16 x 1-1/2   GRADE 5', 'condb', 34, '#1a1a1a'); a.barcode(320, 216, 170, 74); a.text(30, 254, 'QTY 25', 'type', 38, '#1a1a1a', 'lm'); a.save('boltbag', scuff=0.2, stain=0.25, fade=0.05, crease=0.4)


def big_bag(name, bg, draw, W=800, H=1100, **k): a = Art(W, H, bg, ss=1); draw(a); a.save(name, **{**dict(scuff=0.35, stain=0.5, fade=0.12, crease=0.9, ink=0.08), **k})


@label
def cementb(): big_bag('cementb', '#b9a98a', lambda a: (a.rect(0, 150, 800, 520, '#8a2a1c'), a.text(400, 250, 'GRANITE PEAK', 'archivo', 96, '#e8dcc0', w=700), a.text(400, 390, 'CONCRETE', 'archivo', 136, '#ffffff', w=700), a.text(400, 480, 'JUST ADD WATER', 'oswald', 54, '#e8dcc0', track=6), a.poly([(120, 800), (300, 600), (380, 690), (480, 560), (690, 800)], '#5a5a58'), a.poly([(480, 560), (430, 626), (470, 650), (500, 620), (540, 660), (556, 640)], '#e8e4da'), a.text(400, 870, '4000 PSI', 'archivo', 80, '#8a2a1c'), a.text(400, 960, 'NET WT 20 LB (9.07 kg)', 'condb', 54, '#2a2620'), a.text(400, 1030, 'CAUTION: CAUSES BURNS. WEAR GLOVES.', 'condb', 34, '#2a2620')))
@label
def fertb(): big_bag('fertb', '#e6e2d4', lambda a: (a.rect(0, 0, 800, 420, '#2f6a35'), a.text(400, 120, 'GREEN ACRE', 'bowlby', 110, '#f2c230', w=700), a.text(400, 250, 'FERTILIZER', 'archivo', 116, '#ffffff', w=700), a.text(400, 350, 'fields, gardens, window boxes', 'oleo', 50, '#d8ecc8'), a.text(400, 540, '16 - 16 - 16', 'archivo', 128, '#2f6a35', w=680), a.text(400, 640, 'NITROGEN · PHOSPHATE · POTASH', 'condb', 44, '#2a2620'), [(a.line([(x, 920), (x, 780 - h)], '#2f6a35', 12), [a.poly([(x, 880 - i * 40), (x + s * 70, 830 - i * 40), (x + s * 26, 900 - i * 40)], '#4f8a3c') for i in range(int(2 + h / 40)) for s in (1, -1)]) for x, h in ((160, 0), (320, 50), (480, 110), (640, 170))], a.rect(0, 920, 800, 1100, '#2f6a35'), a.text(400, 1000, 'NET WT 10 LB (4.5 kg)', 'condb', 56, '#ffffff')), stain=0.35)
@label
def powder():
    W, H = 1024, 520; a = Art(W, H, '#c8a84c'); cx = 512; a.rect(0, 0, W, 40, '#1a1614'); a.rect(0, H - 40, W, H, '#1a1614'); a.text(cx, 100, 'GUN POWDER', 'stencil', 72, '#1a1614', w=400); a.text(cx, 168, 'home made - 75/15/10', 'hand', 56, '#8f2418'); a.poly([(cx, 200), (cx + 100, 380), (cx - 100, 380)], '#a3241c', '#1a1614', 6); a.poly([(cx - 8, 240), (cx + 22, 290), (cx + 44, 330), (cx + 30, 362), (cx - 30, 362), (cx - 44, 326), (cx - 14, 300)], '#f2c230'); a.text(cx, 430, 'NO FLAME. NO, NOT EVEN ONE.', 'condb', 40, '#1a1614', w=420); a.save('powder', scuff=0.4, stain=0.7, fade=0.15, crease=0.6, tear=0.1)


def fluid(name, bg, fg, t, sub, sym):
    a = Art(640, 640, bg); a.rect(20, 20, 620, 620, None, fg, 10); a.text(320, 130, t, 'stencil', 130, fg, w=540); a.text(320, 220, sub, 'condb', 46, fg, w=520); sym(a, 320, 390); a.text(320, 566, '20 LITRES  /  5 US GAL', 'condb', 42, fg); a.save(name, scuff=0.7, stain=0.5, fade=0.05, ink=0.12, crease=0.2)


def drop(a, x, y, s, c): a.poly([(x, y - s)] + [(x + math.cos(math.radians(t)) * s * .62, y + s * .22 + math.sin(math.radians(t)) * s * .62) for t in range(-28, 209, 8)], c)


@label
def fl_water(): fluid('fl_water', '#1f4f86', '#e8ecee', 'WATER', 'PUMPED  -  DRINKING', lambda a, x, y: drop(a, x, y, 110, '#e8ecee'))
@label
def fl_crude(): fluid('fl_crude', '#d8a42c', '#17130e', 'CRUDE', 'UNREFINED OIL', lambda a, x, y: (drop(a, x, y, 110, '#17130e'), a.ell(x - 18, y + 30, 14, 22, '#d8a42c')))
@label
def fl_fuel(): fluid('fl_fuel', '#a3241c', '#f2e6c8', 'FUEL', 'FLAMMABLE  -  NO SMOKING', lambda a, x, y: (a.poly([(x, y - 120), (x + 40, y - 40), (x + 76, y + 10), (x + 60, y + 84), (x, y + 104), (x - 60, y + 84), (x - 78, y + 14), (x - 44, y - 10), (x - 30, y - 60)], '#f2e6c8'), a.poly([(x + 4, y - 20), (x + 32, y + 40), (x + 14, y + 88), (x - 22, y + 86), (x - 30, y + 44)], '#a3241c')))


@label
def gascan():
    a = Art(640, 520, '#a81f16'); a.text(320, 120, 'GASOLINE', 'archivo', 104, '#f2c230', w=560); a.text(320, 210, 'DANGER  -  EXTREMELY FLAMMABLE', 'condb', 40, '#ffffff', w=560); a.para(50, 260, 540, 'Vapors can explode. Keep away from heat, sparks and flame. Do not fill in a vehicle or truck bed. Do not siphon by mouth, whatever your uncle says.', 'cond', 34, '#ffffff', just=True); a.text(320, 480, '2 GAL (7.5 L)', 'archivo', 46, '#f2c230'); a.save('gascan', scuff=0.6, stain=0.3, fade=0.08)


@label
def repairk():
    a = Art(820, 420, '#a3241c'); a.text(410, 110, 'ROADSIDE', 'archivo', 100, '#ffffff', w=640); a.text(410, 214, 'VEHICLE REPAIR KIT', 'condb', 72, '#f2c230', w=680); a.line([(70, 270), (750, 270)], '#ffffff', 5); a.text(410, 320, 'PATCH  ·  SEAL  ·  TIGHTEN  ·  DRIVE', 'condb', 42, '#ffffff', w=660); a.text(410, 374, 'BAKER MOTORS, HOLLIS CREEK', 'cond', 32, '#ffffff'); a.save('repairk', scuff=0.55, stain=0.25, fade=0.05)


@label
def filterl():
    W, H = 1024, 420; a = Art(W, H, '#e2e6e4'); cx = 512; a.rect(0, 0, W, 110, '#1b5d7c'); a.text(cx, 56, 'CLEARSTREAM', 'archivo', 58, '#ffffff', w=370); a.text(cx, 158, 'WATER FILTER', 'archivo', 50, '#1b5d7c', w=360); a.text(cx, 206, 'CARBON + SILVER CERAMIC', 'condb', 28, '#22262a'); a.poly([(cx - 60, 330), (cx - 60, 250), (cx + 20, 250), (cx + 20, 224), (cx + 90, 290), (cx + 20, 356), (cx + 20, 330)], '#1b5d7c'); a.text(cx, 392, 'FLOW   4000 L', 'condb', 28, '#22262a'); a.para(30, 140, 250, 'Removes 99.99% of bacteria and protozoa. Does not remove salt, fuel, or regret. Backflush weekly.', 'cond', 26, '#22262a'); a.barcode(780, 150, 190, 110); a.save('filterl', scuff=0.4, stain=0.3, fade=0.05, edge=0.006)


@label
def tapecore(): a = Art(1024, 80, '#b8a27c', ss=2); [a.text(170 + i * 342, 40, 'HANDYMAN  DUCT TAPE  50 yd', 'condb', 34, '#8f2418') for i in range(3)]; a.save('tapecore', scuff=0.1, stain=0.3, fade=0.1)


@label
def maskp():
    a = Art(300, 120, '#00000000'); a.text(150, 34, 'N95', 'archivo', 44, '#2a4a8a'); a.text(150, 78, 'BREATHWELL 8200', 'condb', 26, '#2a4a8a'); a.text(150, 104, 'LOT 0614', 'cond', 18, '#2a4a8a'); a.save('maskp', scuff=0.1, stain=0, fade=0)


if __name__ == '__main__':
    import sys
    for n in sys.argv[1:] or [n for n in VER if not hasattr(labels1, n)]: VER[n](True); print(n)
