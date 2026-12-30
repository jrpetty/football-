"""Printed matter, part four: what a parts counter sells, and what is sewn or pressed into clothes."""
from labels1 import *
import labels1


@label
def carbatt():
    a = Art(1000, 520, '#17181a'); a.rect(0, 0, 1000, 150, '#c8a01c'); a.text(500, 78, 'IRONHORSE', 'archivo', 120, '#17181a', w=900); a.text(40, 220, '12 V', 'archivo', 110, '#ffffff', 'lm'); a.text(330, 200, '650 CCA', 'archivo', 64, '#c8a01c', 'lm'); a.text(330, 262, '70 Ah   GROUP 24', 'condb', 44, '#ffffff', 'lm'); a.line([(40, 306), (960, 306)], '#c8a01c', 5)
    a.poly([(70, 440), (120, 350), (170, 440)], '#f2c230', '#17181a', 5); a.text(120, 412, '!', 'archivo', 56, '#17181a'); a.text(200, 350, 'DANGER  ·  CORROSIVE ACID', 'condb', 40, '#ffffff', 'lm'); a.para(200, 376, 440, 'Shield eyes. No sparks, no flame. Explosive gases can cause blindness or injury. Flush with water at once. Keep upright.', 'cond', 25, '#d8d8d4'); a.barcode(700, 342, 250, 140); a.text(120, 484, 'Pb', 'condb', 34, '#f2c230'); a.save('carbatt', scuff=0.55, stain=0.45, fade=0.08)


@label
def plugbox():
    W, H = 1000, 700; a = Art(W, H, '#1f3f7a')                                      # front 0-330, side 340-670 (x 0..), rest below
    for x0 in (0, 340): a.rect(x0, 0, x0 + 330, 460, '#1f3f7a'); a.rect(x0, 0, x0 + 330, 120, '#d8d4c4'); a.text(x0 + 165, 62, 'FIREWELL', 'archivo', 58, '#a3201a', w=300)
    a.text(165, 175, 'SPARK PLUGS', 'archivo', 40, '#ffffff', w=300); a.text(165, 405, 'R45TS', 'archivo', 60, '#f2c230', w=280); a.text(165, 440, 'GAP .035 IN  -  0.9 MM', 'condb', 22, '#ffffff', w=290); x, y = 165, 285
    a.rect(x - 105, y - 15, x - 88, y + 15, '#c8c8c0'); a.rect(x - 88, y - 20, x - 20, y + 20, '#f0ece0'); [a.line([(x - 80 + i * 15, y - 20), (x - 80 + i * 15, y + 20)], '#9a9688', 4) for i in range(5)]; a.rect(x - 20, y - 36, x + 14, y + 36, '#b0b2b2'); a.rect(x + 14, y - 26, x + 30, y + 26, '#8a8c8c'); a.rect(x + 30, y - 20, x + 84, y + 20, '#9a9c9c'); [a.line([(x + 34 + i * 8, y - 20), (x + 38 + i * 8, y + 20)], '#5a5c5c', 3) for i in range(7)]; a.line([(x + 84, y), (x + 98, y)], '#c8c8c0', 7); a.line([(x + 84, y + 16), (x + 108, y + 16), (x + 108, y)], '#c8c8c0', 6)
    a.text(505, 175, '4 PLUGS', 'archivo', 50, '#f2c230'); a.para(360, 215, 290, 'Copper core. Fits most cars and light trucks with a V6. Torque 20 ft-lb into a cold head. Do not guess the gap.', 'cond', 27, '#ffffff'); a.barcode(395, 365, 220, 90); a.rect(0, 470, 330, 700, '#d8d4c4'); a.text(165, 585, 'FIREWELL', 'archivo', 58, '#a3201a', w=300); a.save('plugbox', scuff=0.45, stain=0.35, fade=0.08, edge=0.0)


@label
def beltcard():
    a = Art(1000, 640, '#c4391c'); a.rect(0, 0, 1000, 26, '#f2e6c8'); a.rect(0, 614, 1000, 640, '#f2e6c8'); a.text(500, 130, 'STAYTRUE', 'archivo', 140, '#f2e6c8', w=880); a.text(500, 250, 'RIBBED DRIVE BELT', 'condb', 72, '#17181a', w=860); a.rect(60, 310, 620, 580, '#f2e6c8'); a.text(340, 368, 'K 060 390', 'archivo', 76, '#17181a', w=520); a.text(340, 440, '6 RIBS   39 IN   991 MM', 'condb', 44, '#17181a', w=520); a.para(90, 476, 500, 'Check for cracks every 12,000 miles. If it squeals, it is telling you something.', 'cond', 31, '#3a3632'); a.barcode(670, 330, 270, 150); a.text(805, 530, 'BAKER MOTORS', 'condb', 34, '#f2e6c8'); a.text(805, 570, '$ 21.95', 'marker', 44, '#f2e6c8'); a.save('beltcard', scuff=0.45, stain=0.5, fade=0.10, crease=0.5, edge=0.006)


@label
def padbox():
    W, H = 1024, 800; a = Art(W, H, '#e0dccc')                                      # front 0-690 x 0-360, side 700-1020 x 0-360, top 0-690 x 370-690
    a.rect(0, 0, 690, 360, '#1a1c1e'); a.poly([(0, 360), (0, 230), (690, 120), (690, 360)], '#b8201a'); a.text(30, 84, 'STOPRITE', 'archivo', 110, '#ffffff', 'lm', w=560); a.text(660, 320, 'BRAKE PADS', 'archivo', 72, '#ffffff', 'rm', w=430); a.text(34, 170, 'SEMI-METALLIC  ·  FRONT AXLE', 'condb', 36, '#e0dccc', 'lm'); a.text(34, 320, '4', 'archivo', 90, '#ffffff', 'lm'); a.text(100, 320, 'PADS', 'condb', 40, '#ffffff', 'lm')
    a.rect(700, 0, 1020, 360, '#1a1c1e'); a.text(860, 56, 'STOPRITE', 'archivo', 52, '#ffffff', w=290); a.text(860, 112, 'D 1210', 'archivo', 60, '#e0dccc'); a.barcode(745, 160, 230, 120); a.text(860, 322, 'LOT 0614', 'condb', 30, '#e0dccc'); a.rect(0, 370, 690, 690, '#b8201a'); a.text(345, 490, 'STOPRITE', 'archivo', 110, '#ffffff', w=600); a.text(345, 590, 'BED THEM IN: TEN SLOW STOPS FROM 30', 'condb', 34, '#ffffff', w=600); a.save('padbox', scuff=0.55, stain=0.45, fade=0.08, crease=0.3)


@label
def coolantl():
    a = Art(640, 640, '#f0eee4'); a.rect(0, 0, 640, 190, '#1c6a3a'); a.text(320, 78, 'GLACIER', 'archivo', 110, '#ffffff', w=560); a.text(320, 152, 'ANTIFREEZE + COOLANT', 'condb', 46, '#f2c230', w=570); a.poly([(320, 210), (430, 380), (365, 380), (365, 470), (275, 470), (275, 380), (210, 380)], '#1c6a3a22')
    [a.line([(320 + math.cos(math.radians(t)) * 86, 330 + math.sin(math.radians(t)) * 86), (320 - math.cos(math.radians(t)) * 86, 330 - math.sin(math.radians(t)) * 86)], '#1b5d8c', 11) for t in (90, 30, 150)]; [a.line([(320 + math.cos(math.radians(t)) * 62 + math.cos(math.radians(t + s)) * 26, 330 + math.sin(math.radians(t)) * 62 + math.sin(math.radians(t + s)) * 26), (320 + math.cos(math.radians(t)) * 58, 330 + math.sin(math.radians(t)) * 58)], '#1b5d8c', 9) for t in range(30, 390, 60) for s in (50, -50)]
    a.text(110, 300, '-34°F', 'archivo', 50, '#1b5d8c', w=150); a.text(530, 300, '+265°F', 'archivo', 50, '#a3201a', w=160); a.text(320, 458, '50/50 READY TO USE', 'archivo', 44, '#22262a', w=560); a.rect(0, 500, 640, 640, '#22262a'); a.text(24, 530, 'DANGER: HARMFUL OR FATAL IF SWALLOWED', 'condb', 30, '#f2c230', 'lm', w=590); a.para(24, 552, 420, 'Tastes sweet. That is the trouble with it. Keep away from children, dogs and thirsty people.', 'cond', 24, '#e8e6dc'); a.text(616, 606, '1 GAL', 'archivo', 44, '#ffffff', 'rm'); a.save('coolantl', scuff=0.4, stain=0.35, fade=0.08, edge=0.004)


@label
def motoroil():
    a = Art(560, 700, '#c8941c'); a.rect(0, 0, 560, 26, '#17181a'); a.rect(0, 674, 560, 700, '#17181a'); a.ell(280, 210, 200, 130, '#17181a'); a.ell(280, 210, 186, 117, None, '#f2e6c8', 5); a.text(280, 190, 'BLACKTOP', 'archivo', 74, '#f2e6c8', w=330); a.text(280, 254, 'MOTOR OIL', 'condb', 50, '#c8941c', w=260); a.text(280, 410, '10W-30', 'archivo', 120, '#17181a', w=470); a.text(280, 492, 'CONVENTIONAL  ·  SAE  ·  SN', 'condb', 36, '#17181a', w=470); a.rect(50, 530, 510, 534, '#17181a'); a.para(50, 546, 300, 'Protects high-mileage engines. Change every 3,000 miles or when the end of the world allows.', 'cond', 26, '#17181a'); a.text(510, 606, '1 QT', 'archivo', 56, '#17181a', 'rm'); a.text(510, 648, '946 mL', 'condb', 30, '#17181a', 'rm'); a.save('motoroil', scuff=0.45, stain=0.5, fade=0.06, edge=0.004)


@label
def patchtin():
    a = Art(800, 520, '#1f5a34'); a.rect(16, 16, 784, 504, None, '#f2c230', 6, 26); a.text(400, 96, 'OLD RELIABLE', 'slab', 84, '#f2c230', w=660); a.text(400, 196, 'TIRE PATCH KIT', 'archivo', 84, '#ffffff', w=680); a.ell(170, 350, 104, 104, '#17181a'); a.ell(170, 350, 78, 78, None, '#5a5a58', 8); a.ell(170, 350, 50, 50, '#c8c4b4'); a.ell(170, 350, 14, 14, '#17181a'); a.rect(196, 266, 262, 312, '#c4501c', r=8); a.text(520, 300, '6 PATCHES  ·  CEMENT  ·  BUFFER', 'condb', 36, '#ffffff', w=430); a.para(310, 340, 430, 'Scuff it. Coat it. Wait five minutes. Everyone skips the waiting.', 'cond', 36, '#e8e2c8'); a.save('patchtin', scuff=0.7, stain=0.4, fade=0.10)


@label
def cement_t():
    a = Art(500, 220, '#d8c22c'); a.rect(0, 0, 500, 70, '#17181a'); a.text(250, 36, 'RUBBER CEMENT', 'archivo', 46, '#d8c22c', w=440); a.text(250, 112, 'VULCANIZING FLUID', 'condb', 40, '#17181a', w=420); a.text(250, 164, 'FLAMMABLE   -   10 mL', 'condb', 30, '#a3201a', w=380); a.save('cement_t', scuff=0.4, stain=0.4, fade=0.05)


@label
def panescrawl():
    a = Art(900, 580, '#00000000'); a.text(330, 180, 'L/H REAR', 'marker', 120, '#f0ece0e8', rot=6); a.text(330, 330, '$ 45  FIRM', 'marker', 104, '#f0ece0e8', rot=4); a.line([(120, 420), (540, 392)], '#f0ece0d8', 9)
    a.ell(790, 500, 64, 38, None, '#e8ece8b0', 3); a.text(790, 488, 'CLEARVIEW', 'condb', 21, '#e8ece8b0'); a.text(790, 512, 'SAFETY  AS-2', 'condb', 16, '#e8ece8b0'); r = random.Random(4)
    for i in range(5): x = 560 + i * 26; a.poly([(x, 580), (x + 260, 0), (x + 268 + i * 3, 0), (x + 10 + i * 4, 580)], '#ffffff16')
    im = a.done(); d = np.asarray(im, np.float32).copy(); f = fractal(900, 580, 5, 3, 6); e = np.minimum.reduce([np.mgrid[0:580, 0:900][1], 899 - np.mgrid[0:580, 0:900][1], np.mgrid[0:580, 0:900][0], 579 - np.mgrid[0:580, 0:900][0]]) / 580; du = np.clip((f - 0.50) * 0.9, 0, 0.35) * 0.45 + np.clip(0.13 - e, 0, 1) * 1.6 * f; al = d[..., 3] / 255; na = al + du * (1 - al); rgb = (d[..., :3] * al[..., None] + np.array([176, 164, 140.]) * (du * (1 - al))[..., None]) / np.maximum(na, 1e-3)[..., None]; Image.fromarray(np.dstack([np.clip(rgb, 0, 255), np.clip(na, 0, 1) * 255]).astype(np.uint8), 'RGBA').save(os.path.join(ART, 'panescrawl.png'))


@label
def tyrewall():
    """what stands raised on the side of a tyre: white on black, once round"""
    a = Art(2400, 200, '#000000', ss=1); [a.text(300 + i * 1200, 100, 'RIDGEBACK', 'archivo', 128, '#ffffff', squeeze=1.25) or a.text(860 + i * 1200, 74, 'P205/65R15 94H', 'condb', 74, '#ffffff', squeeze=1.2) or a.text(860 + i * 1200, 140, 'ALL SEASON M+S  TUBELESS', 'condb', 40, '#ffffff', squeeze=1.2) for i in range(2)]; [a.line([(x, 176), (x, 196)], '#ffffff', 5) for x in range(0, 2400, 26)]; a.done().convert('RGB').filter(ImageFilter.GaussianBlur(1.0)).save(os.path.join(ART, 'tyrewall.png'))


if __name__ == '__main__':
    import sys
    for n in sys.argv[1:] or [n for n in VER if not hasattr(labels1, n)]: VER[n](True); print(n)
