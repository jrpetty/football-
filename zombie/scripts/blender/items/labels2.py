"""Printed matter, part two: medicine and care."""
from labels1 import *
import labels1


def cross(a, x, y, s, c): a.rect(x - s, y - s / 3, x + s, y + s / 3, c); a.rect(x - s / 3, y - s, x + s / 3, y + s, c)


@label
def gauze():
    a = Art(760, 520, '#e4e2d8'); a.rect(0, 0, 760, 126, '#1f4f7c'); cross(a, 74, 64, 38, '#ffffff'); a.text(430, 48, 'CASCADE MEDICAL', 'oswald', 54, '#ffffff', w=560); a.text(430, 98, 'STERILE  -  SINGLE USE  -  DO NOT USE IF OPENED', 'condb', 21, '#ffffff'); a.text(380, 206, 'GAUZE BANDAGE', 'archivo', 72, '#1f4f7c', w=680); a.text(380, 272, '3 in x 4.1 yd   (7.6 cm x 3.7 m)', 'cond', 34, '#22262a'); a.rect(40, 312, 400, 372, None, '#1f4f7c', 4); a.text(220, 342, 'STERILE  R', 'archivo', 36, '#1f4f7c'); a.text(60, 412, 'LOT 40-2217', 'type', 28, '#22262a', 'lm'); a.text(60, 452, 'EXP 2029-04', 'type', 28, '#22262a', 'lm'); a.barcode(470, 320, 230, 130); a.text(380, 492, 'PEEL HERE  ▸  ▸  ▸', 'condb', 22, '#1f4f7c'); a.save('gauze', scuff=0.15, stain=0.3, fade=0.05, crease=0.6)


@label
def peroxide():
    W, H = 1024, 460; a = Art(W, H, '#e9e7df'); cx = 512; a.rect(0, 0, W, 90, '#7a1a1c'); a.rect(0, H - 54, W, H, '#7a1a1c'); a.text(cx, 46, "HARLAN'S", 'slab', 60, '#f2efe6', w=330); a.text(cx, 128, 'FIRST AID ANTISEPTIC', 'condb', 24, '#22262a', track=2); a.text(cx, 196, 'HYDROGEN', 'archivo', 66, '#7a1a1c', w=360); a.text(cx, 258, 'PEROXIDE', 'archivo', 66, '#7a1a1c', w=360); a.text(cx, 314, '3% TOPICAL SOLUTION U.S.P.', 'condb', 27, '#22262a'); a.text(cx, 360, 'Cuts  ·  Scrapes  ·  Minor burns', 'oleo', 28, '#22262a'); a.text(cx, 434, '16 FL OZ (1 PINT) 473 mL', 'condb', 26, '#f2efe6')
    a.rect(20, 108, 280, 398, '#ffffff', '#111111', 2); a.text(150, 126, 'Drug Facts', 'archivo', 27, '#111111'); a.para(30, 148, 240, 'Active ingredient: Hydrogen peroxide 3%. Purpose: First aid antiseptic. Uses: helps prevent the risk of infection in minor cuts, scrapes and burns. Warnings: For external use only. Do not use in the eyes, over large areas of the body, or longer than one week. Stop use and ask a doctor if the condition gets worse, if there is one. Directions: clean the area, apply a small amount 1 to 3 times daily.', 'cond', 16, '#111111', just=True); a.barcode(780, 120, 200, 110); a.para(770, 250, 230, 'Fizzing is normal. Keep the cap on and the bottle out of the light: it turns to water. DISTRIBUTED BY HARLAN DRUG CO., PORTLAND, OREGON', 'cond', 18, '#22262a', just=True); a.save('peroxide', scuff=0.3, stain=0.3, fade=0.05, edge=0.010, tear=0.08, crease=0.4)


@label
def painkill():
    W, H = 1024, 400; a = Art(W, H, '#c4231c'); cx = 512; a.rect(0, 0, W, 16, '#f2c230'); a.rect(0, H - 60, W, H, '#f2efe8'); a.text(cx, 40, 'EXTRA STRENGTH', 'oswald', 30, '#f2c230', track=6); a.text(cx, 124, 'Dolorex', 'archivo', 116, '#ffffff', w=370); a.poly([(cx - 190, 188), (cx + 190, 188), (cx + 175, 212), (cx + 190, 236), (cx - 190, 236)], '#ffffff'); a.text(cx - 8, 212, 'ACETAMINOPHEN 500 mg', 'condb', 31, '#c4231c', w=340); a.text(cx, 270, 'PAIN RELIEVER · FEVER REDUCER', 'condb', 25, '#ffffff', w=360); a.ell(cx - 60, 312, 42, 17, '#ffffff'); a.ell(cx + 40, 312, 42, 17, '#ffffff'); a.text(cx - 60, 312, 'DX 500', 'condb', 14, '#c4231c'); a.text(cx + 40, 312, 'DX 500', 'condb', 14, '#c4231c'); a.text(cx, 371, '100 CAPLETS', 'archivo', 32, '#c4231c')
    a.rect(16, 30, 280, 330, '#ffffff', '#111111', 2); a.text(148, 48, 'Drug Facts', 'archivo', 25, '#111111'); a.para(26, 68, 244, 'Active ingredient (in each caplet): Acetaminophen 500 mg. Uses: temporarily relieves minor aches and pains due to headache, muscular aches, backache, arthritis, the common cold, toothache; temporarily reduces fever. Warnings: Liver warning. Severe liver damage may occur if you take more than 6 caplets in 24 hours or with 3 or more alcoholic drinks. Directions: take 2 caplets every 6 hours while symptoms last.', 'cond', 14.5, '#111111', just=True); a.barcode(780, 60, 190, 100); a.para(770, 180, 220, 'KEEP OUT OF REACH OF CHILDREN. TAMPER EVIDENT: do not use if the seal under the cap is missing. DOLOREX LABS, SPOKANE, WASHINGTON', 'condb', 17, '#ffffff', just=True); a.text(880, 371, 'LOT D7719  EXP 08/27', 'type', 18, '#22262a'); a.save('painkill', scuff=0.4, stain=0.2, fade=0.04, edge=0.008, crease=0.4)


@label
def rx():
    W, H = 1024, 420; a = Art(W, H, '#f0eee6'); a.rect(0, 0, W, 78, '#2a6a58'); a.text(330, 40, 'HOLLIS CREEK PHARMACY', 'archivo', 36, '#ffffff', w=580); a.text(840, 40, '(541) 555-0142', 'condb', 28, '#ffffff'); c = '#1a1c1e'; a.text(30, 108, 'Rx 0617734', 'condb', 28, c, 'lm'); a.text(620, 108, 'DR. M. ALVAREZ', 'cond', 26, c, 'rm'); a.text(30, 152, 'BAKER, THOMAS J.', 'condb', 36, c, 'lm'); a.text(30, 202, 'AMOXICILLIN 500 MG CAPSULES', 'condb', 36, c, 'lm'); a.para(30, 226, 590, 'TAKE ONE CAPSULE BY MOUTH THREE TIMES DAILY UNTIL ALL ARE GONE. DO NOT STOP EARLY.', 'narrowb', 31, c, lead=1.15); a.text(30, 352, 'QTY 30     NO REFILLS', 'condb', 28, c, 'lm'); a.text(30, 392, 'DISCARD AFTER 11/02/27', 'cond', 24, c, 'lm')
    a.rect(660, 92, 1010, 178, '#e8b41c'); a.text(835, 118, 'FINISH ALL THIS', 'condb', 29, c); a.text(835, 152, 'MEDICATION', 'condb', 31, c); a.rect(660, 188, 1010, 270, '#c4342a'); a.text(835, 214, 'MAY CAUSE UPSET STOMACH', 'condb', 25, '#ffffff'); a.text(835, 246, 'TAKE WITH FOOD', 'condb', 27, '#ffffff'); a.barcode(690, 288, 290, 112); a.save('rx', scuff=0.25, stain=0.3, fade=0.05, edge=0.008, crease=0.3)


@label
def vits():
    W, H = 1024, 420; a = Art(W, H, '#e98a1e'); cx = 512; a.grad(0, 0, W, H, '#f2a634', '#d4691a'); a.rays(cx, 200, 700, 28, '#ffffff22'); a.rect(0, H - 92, W, H, '#2f6a35'); a.ell(cx, 118, 178, 92, '#ffffff'); a.text(cx, 92, 'Greenway', 'lobster', 74, '#2f6a35', w=290); a.text(cx, 152, 'ONE A DAY', 'archivo', 36, '#d4691a', w=240); a.text(cx, 258, 'MULTIVITAMIN', 'archivo', 58, '#ffffff', w=372, stroke=3, sc='#8a3c0c'); a.text(cx, 306, 'WITH IRON & VITAMIN C', 'condb', 28, '#5a2408'); a.text(cx, 360, '60 TABLETS', 'archivo', 36, '#ffffff'); a.text(cx, 398, 'DIETARY SUPPLEMENT', 'condb', 21, '#d8ecc8')
    a.nutrition(20, 24, 210, 296, 0, [('Vitamin A 900mcg', '100%'), ('Vitamin C 180mg', '200%'), ('Vitamin D 20mcg', '100%'), ('Vitamin B12 6mcg', '250%'), ('Folate 400mcg', '100%'), ('Iron 18mg', '100%'), ('Zinc 11mg', '100%')]); a.barcode(780, 40, 200, 104); a.para(770, 160, 230, 'DIRECTIONS: One tablet daily with a meal. Not a substitute for a varied diet, but these days it will have to be. GREENWAY NATURALS, ASHLAND, OREGON', 'condb', 18, '#4a1e08', just=True); a.save('vits', scuff=0.35, stain=0.2, fade=0.04, edge=0.008, crease=0.4)


@label
def serum_l():
    W, H = 640, 330; a = Art(W, H, '#ece9dc'); c = '#1c2a3a'; a.rect(0, 0, W, 58, '#a3241c'); a.text(320, 30, 'CLINIC LAB  -  BIOHAZARD', 'condb', 34, '#ffffff'); a.text(24, 96, 'SERUM', 'condb', 26, c, 'lm'); a.text(360, 96, 'AV-7', 'hand', 74, '#1f3f8a', rot=2); a.line([(120, 124), (610, 124)], c, 2); a.text(24, 162, 'DATE', 'condb', 26, c, 'lm'); a.text(360, 158, 'day 19', 'hand', 62, '#1f3f8a'); a.line([(120, 186), (610, 186)], c, 2); a.text(24, 224, 'DOSE', 'condb', 26, c, 'lm'); a.text(360, 218, '5 ml, slowly!', 'hand', 58, '#1f3f8a', rot=-1); a.line([(120, 246), (610, 246)], c, 2); a.text(320, 290, 'IT WORKS.', 'hand', 62, '#a3241c', rot=-2); a.save('serum_l', scuff=0.15, stain=0.45, fade=0.06, edge=0.014, tear=0.08, crease=0.4)


@label
def plaster_box():
    """front 0-560 x 0-400, side 566-740, top 0-560 x 410-600, back = front"""
    W, H = 1024, 620; a = Art(W, H, '#efe8d6'); a.rect(0, 0, 560, 400, '#efe8d6'); a.rect(0, 0, 560, 120, '#b3261e'); cross(a, 70, 60, 36, '#ffffff'); a.text(330, 60, 'STICKFAST', 'slab', 76, '#ffffff', w=410); a.text(280, 160, 'Sticking Plasters', 'oleo', 56, '#22365a'); a.text(280, 208, 'WASHPROOF  ·  FLEXIBLE FABRIC', 'condb', 25, '#22262a')
    for x, y, t in ((180, 290, -18), (380, 296, 14)):
        q = Art(260, 90, '#00000000', ss=2); q.rect(4, 14, 256, 76, '#d6a478', '#a8784c', 2, 30); q.rect(92, 18, 168, 72, '#e6c6a0', '#b98a60', 1.5); [q.ell(20 + (i % 3) * 14 + (150 if i >= 9 else 0) + 14, 28 + (i // 3 % 3) * 17, 2.4, 2.4, '#a06c44') for i in range(18)]; m = q.done().rotate(t, expand=True, resample=Image.BICUBIC); a.paste(m, x - m.width / 2, y - m.height / 2, m.width)
    a.text(280, 376, '40 ASSORTED', 'archivo', 30, '#b3261e'); a.rect(566, 0, 740, 400, '#b3261e'); a.para(582, 24, 142, 'Clean and dry the skin. Peel, place, press. Change daily or when wet. Fabric strip with a sterile pad. If a wound is deep, gapes, or something bit you, a plaster is not the answer.', 'condb', 19, '#ffffff'); a.barcode(584, 290, 140, 90); a.rect(0, 406, 560, 610, '#b3261e'); a.text(280, 480, 'STICKFAST', 'slab', 82, '#ffffff', w=460); a.text(280, 556, 'STERILE PAD  -  CASCADE MEDICAL SUPPLY', 'condb', 24, '#ffffff'); a.rect(750, 0, W, H, '#bfae8a'); a.save('plaster_box', scuff=0.4, stain=0.2, fade=0.04, crease=0.5)


@label
def burn():
    """tube: whole way round, the front in the middle; the crimp at the right end"""
    W, H = 1024, 560; a = Art(W, H, '#e9eef0'); a.rect(0, 0, W, H, '#e9eef0'); cy_ = 280; a.rect(0, cy_ - 118, W, cy_ + 118, '#f4f7f8'); a.rect(0, cy_ - 126, W, cy_ - 114, '#1b6d8c'); a.rect(0, cy_ + 114, W, cy_ + 126, '#1b6d8c'); a.rect(690, cy_ - 114, 860, cy_ + 114, '#1b6d8c'); a.text(775, cy_ - 40, '1%', 'archivo', 86, '#ffffff'); a.text(775, cy_ + 44, 'CREAM', 'archivo', 42, '#ffffff'); a.text(360, cy_ - 50, 'BURNEASE', 'archivo', 104, '#1b6d8c', w=600); a.text(360, cy_ + 26, 'Silver Sulfadiazine Topical Cream', 'condb', 40, '#22262a', w=600); a.text(360, cy_ + 78, 'FOR BURNS   ·   NET WT 50 g   ·   Rx ONLY', 'cond', 30, '#22262a'); a.para(40, 26, 900, 'Apply to a thickness of 1/16 inch over cleaned burns once or twice daily. Keep covered at all times. For external use only. Store below 77 F. Avoid contact with eyes.', 'cond', 25, '#22262a'); a.barcode(660, 440, 250, 100); a.para(40, 440, 560, 'CASCADE MEDICAL, TACOMA WA. SQUEEZE FROM THE BOTTOM LIKE A CIVILISED PERSON.', 'cond', 25, '#22262a'); a.save('burn', scuff=0.35, stain=0.15, fade=0.03, crease=0.6)


@label
def suture():
    a = Art(560, 400, '#dfe6e2'); a.rect(0, 0, 560, 92, '#2b2f8a'); a.text(280, 48, '4-0  NYLON', 'archivo', 58, '#ffffff'); a.text(280, 134, 'MONOFILAMENT SUTURE', 'condb', 36, '#22262a'); a.arc(140, 250, 62, 200, 380, '#22262a', 6); a.text(140, 282, '3/8 c  19 mm', 'cond', 26, '#22262a'); a.text(390, 222, 'BLACK', 'condb', 34, '#22262a'); a.text(390, 262, '18" (45 cm)', 'cond', 32, '#22262a'); a.text(280, 340, 'STERILE  EO   2028-12', 'type', 32, '#2b2f8a'); a.text(280, 380, 'CASCADE MEDICAL', 'cond', 22, '#22262a'); a.save('suture', scuff=0.15, stain=0.15, fade=0.03, crease=0.4)


@label
def soap_w():
    a = Art(900, 640, '#e4dcc0'); c = '#1f4a34'; a.rect(24, 24, 876, 616, None, c, 8); a.text(450, 150, "TIMBER CREEK", 'rye', 84, c, w=740); [a.poly([(x, 300 - s), (x + s * .5, 300 + s * .1), (x + s * .28, 300 + s * .1), (x + s * .66, 300 + s * .7), (x - s * .66, 300 + s * .7), (x - s * .28, 300 + s * .1), (x - s * .5, 300 + s * .1)], c) for x, s in ((250, 70), (350, 96), (450, 120), (550, 96), (650, 70))]; a.text(450, 452, 'PINE TAR SOAP', 'slab', 84, '#8f3018', w=700); a.text(450, 540, 'NET WT 5 OZ  -  HOLLIS CREEK, OREGON', 'condb', 34, c); a.save('soap_w', scuff=0.25, stain=0.6, fade=0.12, crease=1.2)


if __name__ == '__main__':
    import sys
    mine = [n for n, f in VER.items() if n in globals() and not hasattr(labels1, n)] if len(sys.argv) < 2 else sys.argv[1:]
    for n in mine: VER[n](True); print(n)
