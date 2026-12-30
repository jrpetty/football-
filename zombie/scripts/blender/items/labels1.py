"""Printed matter, part one: food and drink. Every brand is made up. labels1.<name>() paints it (once) and returns the file."""
from art import *
PH = os.path.join(SCRATCH, 'items', 'photos')
VER = {}


def label(f):
    def g(force=False):
        p = os.path.join(ART, f.__name__ + '.png'); src = os.path.abspath(f.__code__.co_filename)
        if force or not os.path.exists(p): f()
        return p
    g.__name__ = f.__name__; VER[f.__name__] = g; return g


def ph_(n): return os.path.join(PH, n + '.png')


def back_can(a, x0, x1, name, ing, c='#1a1a1a', panel='#f1ead6', cal=140, rows=None, h=None, story=None):
    """what stands on the back of a can: facts, ingredients, a word from the maker, the bar code"""
    h = h or a.h; w = x1 - x0; a.nutrition(x0 + w * 0.02, h * 0.07, w * 0.40, h * 0.86, cal, rows); x = x0 + w * 0.46; y = a.para(x, h * 0.07, w * 0.50, ing, 'cond', h * 0.032, c, just=True); y = a.para(x, y + h * 0.02, w * 0.50, story or 'HEATING: Empty into a saucepan and warm over medium heat, stirring now and then. Do not boil.', 'cond', h * 0.032, c, just=True); y = a.para(x, y + h * 0.02, w * 0.50, LOREM['legal'], 'cond', h * 0.024, c, just=True, maxh=h * 0.22); a.barcode(x, h * 0.68, w * 0.42, h * 0.25)


@label
def beans():
    W, H = 1024, 438; a = Art(W, H, '#5c1712'); a.grad(0, 0, W, H, '#6e1d15', '#4a110d'); cx = 512
    for x in range(0, W, 16): a.line([(x, 0), (x, H)], '#ffffff0a', 1)
    a.rect(0, 14, W, 20, '#c89a3c'); a.rect(0, H - 22, W, H - 14, '#c89a3c'); a.photo(ph_('beans'), cx - 190, 168, cx + 190, 420, fit='contain'); a.ell(cx, 104, 176, 82, '#c89a3c'); a.ell(cx, 104, 169, 75, '#f1e4c0'); a.ell(cx, 104, 160, 67, None, '#5c1712', 2); a.text(cx, 100, 'HOLLIS', 'slab', 66, '#5c1712', w=270); a.text(cx, 143, 'SINCE 1931', 'oswald', 15, '#8a5a1c', track=3); a.text(cx, 60, '★ ★ ★', 'cond', 15, '#8a5a1c')
    a.poly([(cx - 214, 196), (cx + 214, 196), (cx + 200, 218), (cx + 214, 240), (cx - 214, 240), (cx - 200, 218)], '#c89a3c'); a.text(cx, 218, 'BAKED BEANS', 'anton', 38, '#3a0c08', track=2); a.text(cx, 256, 'in brown sugar sauce', 'oleo', 27, '#f6e8c4', stroke=2, sc='#3a0c08'); a.text(cx - 150, 398, 'NET WT 16 OZ (1 LB) 454g', 'condb', 13, '#f1e4c0', 'mm'); a.star(cx + 172, 372, 38, 14, 0.80, '#c89a3c'); a.text(cx + 172, 363, 'SLOW', 'oswald', 15, '#3a0c08'); a.text(cx + 172, 381, 'COOKED', 'oswald', 14, '#3a0c08')
    back_can(a, 0, 292, 'beans', 'INGREDIENTS: PREPARED WHITE BEANS, WATER, BROWN SUGAR, SUGAR, TOMATO PASTE, SALT, CORN STARCH, MUSTARD (WATER, VINEGAR, MUSTARD SEED), ONION POWDER, CARAMEL COLOR, SPICE.', '#f1e4c0', cal=150); a.text(872, 74, 'A family table in', 'oleo', 23, '#f1e4c0'); a.text(872, 102, 'every can.', 'oleo', 23, '#f1e4c0'); a.para(752, 128, 240, 'Walt Hollis packed his first beans in a shed behind the mill in 1931, one kettle at a time. We still cook them the slow way: soaked overnight, simmered till noon, and never hurried. If a can lets you down, tell us and we will send you two.', 'cond', 15, '#f1e4c0', just=True); a.line([(752, 268), (992, 268)], '#c89a3c', 2); a.para(752, 278, 240, 'CAMPFIRE TIP: Open the lid, set the can on the coals and stir until it bubbles. Mind your fingers.', 'condb', 15, '#e6c878'); a.text(872, 372, 'HOLLIS PACKING CO.', 'oswald', 18, '#f1e4c0'); a.text(872, 394, 'HOLLIS CREEK, OREGON 97468', 'cond', 13, '#f1e4c0')
    a.save('beans', scuff=0.45, stain=0.3, edge=0.012, tear=0.10, crease=0.5)


@label
def soup():
    W, H = 1024, 438; a = Art(W, H, '#efe6cd'); cx = 512; a.rect(0, 0, W, 176, '#1d3a5c'); a.rect(0, 176, W, 184, '#c2a04a'); a.rect(0, H - 34, W, H, '#1d3a5c'); a.rect(0, H - 40, W, H - 35, '#c2a04a')
    a.photo(ph_('soup'), cx - 185, 226, cx + 185, 430, fit='contain'); a.text(cx, 62, "Miller's", 'pacifico', 80, '#f4ecd6', shadow=(3, 3, '#0f2238')); a.text(cx, 142, 'C O N D E N S E D', 'oswald', 17, '#d8bc6c'); a.text(cx - 14, 206, 'CHICKEN NOODLE', 'abril', 41, '#8a1f14', w=330); a.text(cx - 14, 236, 'SOUP', 'abril', 27, '#8a1f14', track=8); a.text(cx, 421, 'NET WT 10 3/4 OZ (305g)', 'condb', 14, '#f4ecd6')
    a.ell(cx + 195, 196, 40, 40, '#c2a04a'); a.ell(cx + 195, 196, 35, 35, None, '#1d3a5c', 1.5); a.text(cx + 195, 185, 'REAL', 'oswald', 15, '#1d3a5c'); a.text(cx + 195, 202, 'EGG', 'oswald', 17, '#1d3a5c'); a.text(cx + 195, 217, 'NOODLES', 'oswald', 10, '#1d3a5c')
    b = Art(300, 238, '#efe6cd'); back_can(b, 0, 300, 'soup', 'INGREDIENTS: CHICKEN STOCK, ENRICHED EGG NOODLES (WHEAT FLOUR, EGGS, NIACIN, IRON), CHICKEN MEAT, CARROTS, CELERY, SALT, CHICKEN FAT, CORN STARCH, ONION, PARSLEY, NATURAL FLAVOR.', '#26221c', cal=60, story='DIRECTIONS: Mix soup and one can of water. Heat, stirring.'); a.paste(b, 4, 186); a.para(742, 200, 250, 'JUST LIKE MOTHER WAS TOO BUSY TO MAKE.', 'oswald', 21, '#1d3a5c'); a.para(742, 262, 250, 'One can makes two bowls. Nobody has ever shared one. For creamy soup stir in one can of milk instead of water; for a cold, add a second can and go to bed.', 'cond', 15, '#26221c', just=True); a.text(867, 362, "MILLER'S KITCHENS  *  SALEM, OREGON", 'condb', 13, '#8a1f14'); a.text(867, 382, 'RECYCLE STEEL', 'cond', 11, '#26221c'); a.text(150, 60, "Miller's", 'pacifico', 42, '#f4ecd6'); a.text(150, 118, 'good soup, honest price', 'oleo', 21, '#d8bc6c'); a.text(870, 60, "Miller's", 'pacifico', 42, '#f4ecd6'); a.text(870, 118, 'good soup, honest price', 'oleo', 21, '#d8bc6c')
    a.save('soup', scuff=0.4, stain=0.35, edge=0.012, tear=0.08, crease=0.5)


@label
def corn_can():
    W, H = 1024, 438; a = Art(W, H, '#1f4a2a'); cx = 512; a.grad(0, 0, W, H, '#2a6038', '#153a20'); a.rays(cx, 260, 420, 26, '#ffffff10'); a.photo(ph_('corn'), cx - 175, 188, cx + 175, 420, fit='contain'); a.poly([(cx - 196, 52), (cx + 196, 34), (cx + 196, 150), (cx - 196, 168)], '#e8b82c'); a.poly([(cx - 196, 58), (cx + 196, 40), (cx + 196, 46), (cx - 196, 64)], '#1f4a2a')
    a.text(cx, 96, 'VALLEY PRIDE', 'passion', 70, '#1f4a2a', w=350, rot=2.3); a.text(cx, 142, 'GOLDEN SWEET', 'oswald', 24, '#8a2a14', track=5, rot=0); a.text(cx, 198, 'WHOLE KERNEL CORN', 'anton', 36, '#fbf2cf', track=1, stroke=3, sc='#12301a'); a.text(cx - 160, 408, 'NET WT 15.25 OZ (432g)', 'condb', 13, '#fbf2cf'); a.ell(cx + 180, 330, 42, 42, '#8a2a14'); a.text(cx + 180, 318, 'PACKED', 'oswald', 15, '#fbf2cf'); a.text(cx + 180, 338, 'THE DAY', 'oswald', 14, '#fbf2cf'); a.text(cx + 180, 356, "IT'S PICKED", 'oswald', 12, '#fbf2cf')
    back_can(a, 0, 286, 'corn', 'INGREDIENTS: CORN, WATER, SUGAR, SALT.', '#fbf2cf', cal=80, story='MICROWAVE: Drain. Cover and heat two minutes. STOVE TOP: Drain half the liquid, heat to serving temperature.'); a.text(880, 90, 'GROWN IN THE', 'oswald', 26, '#e8b82c'); a.text(880, 124, 'WILLAMETTE VALLEY', 'oswald', 26, '#e8b82c', w=260); a.para(752, 156, 250, 'Forty-one farms, one cannery, eight weeks a year. When the whistle blows in August the whole town smells of corn.', 'cond', 16, '#fbf2cf', just=True); a.text(880, 280, 'NO ADDED PRESERVATIVES', 'condb', 17, '#e8b82c'); a.text(880, 372, 'VALLEY PRIDE GROWERS CO-OP', 'condb', 15, '#fbf2cf'); a.text(880, 392, 'ALBANY, OREGON', 'cond', 13, '#fbf2cf'); a.save('corn_can', scuff=0.5, stain=0.25, edge=0.012, tear=0.12, crease=0.5)


@label
def peach_can():
    W, H = 1024, 438; a = Art(W, H, '#9cc3cc'); cx = 512; a.grad(0, 0, W, H, '#86b4c2', '#d8e2d2'); a.photo(ph_('peach'), cx - 190, 150, cx + 190, 420, fit='contain'); a.rect(0, 0, W, 10, '#c45a24'); a.rect(0, H - 26, W, H, '#c45a24')
    a.poly([(cx - 200, 26), (cx + 200, 26), (cx + 200, 138), (cx, 164), (cx - 200, 138)], '#f7eed8'); a.poly([(cx - 192, 34), (cx + 192, 34), (cx + 192, 133), (cx, 155), (cx - 192, 133)], None, '#c45a24', 2); a.text(cx, 68, 'Orchard Lane', 'lobster', 60, '#2f5a3a', w=350); a.text(cx, 118, 'PEACH HALVES', 'bevan', 33, '#c45a24', w=340); a.text(cx, 186, 'IN HEAVY SYRUP', 'oswald', 25, '#7a2f10', track=4, stroke=2, sc='#e6efe4'); a.text(cx, 425, 'NET WT 15 1/4 OZ (432g)', 'condb', 15, '#f7eed8')
    b = Art(290, 400, '#f7eed8'); back_can(b, 0, 290, 'p', 'INGREDIENTS: YELLOW CLING PEACHES, WATER, CORN SYRUP, SUGAR.', '#33281c', cal=100, story='SERVING IDEA: Spoon over cottage cheese, or eat them straight from the can standing at the sink. We will not tell.'); a.paste(b, 6, 11); a.text(870, 60, 'Orchard Lane', 'lobster', 36, '#2f5a3a'); a.para(748, 96, 250, 'Tree-ripened in the Rogue Valley and packed by hand, cup side down, the way it has been done since the railroad came through. Six or seven halves in every can.', 'cond', 17, '#2a3a34', just=True); [a.ell(780 + i * 60, 290, 20, 18, '#e69c34', '#c45a24', 2) for i in range(4)]; [a.line([(780 + i * 60, 272), (786 + i * 60, 262)], '#2f5a3a', 3) for i in range(4)]; a.text(870, 350, 'ROGUE VALLEY FRUIT PACKERS', 'condb', 15, '#7a2f10'); a.text(870, 372, 'MEDFORD, OREGON', 'cond', 14, '#7a2f10'); a.save('peach_can', scuff=0.35, stain=0.4, edge=0.012, tear=0.16, crease=0.4)


def dog(a, cx, cy, s, c, ear, col_='#a8241a'):
    """a friendly mongrel's head"""
    P = lambda pts: [(cx + x * s, cy + y * s) for x, y in pts]
    a.poly(P([(-.62, -.35), (-.95, .10), (-.92, .45), (-.70, .52), (-.50, .20)]), ear); a.poly(P([(.62, -.35), (.95, .10), (.92, .45), (.70, .52), (.50, .20)]), ear); a.ell(cx, cy - .12 * s, .62 * s, .60 * s, c); a.ell(cx, cy + .30 * s, .44 * s, .38 * s, '#f0e2c6'); a.poly(P([(-.12, -.70), (.12, -.70), (.10, .05), (-.10, .05)]), '#f0e2c6'); a.ell(cx - .27 * s, cy - .14 * s, .085 * s, .10 * s, '#1c120c'); a.ell(cx + .27 * s, cy - .14 * s, .085 * s, .10 * s, '#1c120c'); a.ell(cx - .25 * s, cy - .17 * s, .028 * s, .03 * s, '#ffffff'); a.ell(cx + .29 * s, cy - .17 * s, .028 * s, .03 * s, '#ffffff'); a.ell(cx, cy + .13 * s, .15 * s, .10 * s, '#1c120c'); a.line(P([(0, .22), (0, .36)]), '#1c120c', .035 * s); a.arc(cx - .13 * s, cy + .33 * s, .13 * s, 10, 160, '#1c120c', .035 * s); a.arc(cx + .13 * s, cy + .33 * s, .13 * s, 20, 170, '#1c120c', .035 * s); a.ell(cx, cy + .55 * s, .10 * s, .16 * s, '#c4483c'); a.rect(cx - .46 * s, cy + .72 * s, cx + .46 * s, cy + .86 * s, col_, r=.06 * s); a.ell(cx, cy + .92 * s, .10 * s, .10 * s, '#d8b03c')


@label
def dogfood():
    W, H = 1024, 408; a = Art(W, H, '#b3261a'); cx = 512; a.grad(0, 0, W, H, '#c0301f', '#8a1a12'); a.rect(0, 0, W, 12, '#f0c437'); a.rect(0, H - 12, W, H, '#f0c437'); a.ell(cx, 250, 150, 140, '#f0c437'); dog(a, cx, 238, 112, '#8a5a2c', '#4a2c14', '#2a4a7a'); a.text(cx, 62, 'OLD BUCK', 'chango', 60, '#ffffff', w=340, stroke=5, sc='#4a0d08'); a.poly([(cx - 200, 330), (cx + 200, 318), (cx + 200, 364), (cx - 200, 376)], '#2a4a7a'); a.text(cx, 347, 'with real beef', 'oleo', 36, '#fff3cf', rot=1.7); a.text(cx - 158, 140, 'CHUNKS', 'anton', 29, '#fff3cf'); a.text(cx - 158, 172, 'IN JELLY', 'anton', 23, '#fff3cf'); a.star(cx + 160, 160, 42, 16, 0.82, '#ffffff'); a.text(cx + 160, 150, 'BIG DOG', 'oswald', 16, '#b3261a'); a.text(cx + 160, 170, 'APPROVED', 'oswald', 15, '#b3261a'); a.text(cx, 389, 'NET WT 13.2 OZ (375g)  DOG FOOD', 'condb', 12, '#fff3cf')
    a.rect(14, 24, 292, H - 24, '#fff3cf'); a.text(153, 44, 'GUARANTEED ANALYSIS', 'condb', 18, '#4a0d08'); [(a.text(26, 70 + i * 20, t, 'cond', 15, '#33201a', 'lm'), a.text(280, 70 + i * 20, v, 'condb', 15, '#33201a', 'rm'), a.line([(26, 80 + i * 20), (280, 80 + i * 20)], '#33201a66', 0.7)) for i, (t, v) in enumerate((('Crude Protein (min)', '8.0%'), ('Crude Fat (min)', '5.0%'), ('Crude Fiber (max)', '1.0%'), ('Moisture (max)', '80.0%')))]; a.para(26, 156, 254, 'INGREDIENTS: WATER SUFFICIENT FOR PROCESSING, MEAT BY-PRODUCTS, CHICKEN, WHEAT GLUTEN, BEEF (4%), CORN STARCH, CARAMEL COLOR, SALT, GUAR GUM, MINERALS, VITAMIN E.', 'cond', 13, '#33201a', just=True); a.barcode(26, 262, 150, 104); a.text(232, 300, 'NOT FOR', 'condb', 16, '#b3261a'); a.text(232, 318, 'HUMAN', 'condb', 16, '#b3261a'); a.text(232, 336, 'USE', 'condb', 16, '#b3261a')
    a.text(880, 70, 'FEEDING GUIDE', 'oswald', 25, '#f0c437'); [(a.text(770, 108 + i * 26, t, 'cond', 18, '#fff3cf', 'lm'), a.text(992, 108 + i * 26, v, 'condb', 18, '#fff3cf', 'rm')) for i, (t, v) in enumerate((('Up to 10 lb', '1/2 can'), ('10 - 25 lb', '1 can'), ('25 - 50 lb', '2 cans'), ('Over 50 lb', '3 cans')))]; a.para(770, 226, 222, 'Buck was a real dog. He lived to nineteen and never missed a supper.', 'cond', 17, '#fff3cf', just=True); a.text(880, 370, 'BUCK PET FOODS, BOISE, IDAHO', 'condb', 13, '#fff3cf'); a.save('dogfood', scuff=0.55, stain=0.35, edge=0.012, tear=0.1, crease=0.5)


@label
def tuna():
    W, H = 1024, 106; a = Art(W, H, '#e9e2cc', ss=3); cx = 512; a.rect(0, 0, W, 9, '#c23a1e'); a.rect(0, H - 9, W, H, '#c23a1e'); a.rect(cx - 190, 0, cx + 190, H, '#17405c')
    fish = lambda x, y, s, c, f=1: (a.poly([(x + f * u * s, y + v * s) for u, v in ((-1, 0), (-.6, -.26), (0, -.34), (.5, -.2), (.82, -.05), (1.12, -.32), (1.02, 0), (1.12, .32), (.82, .05), (.5, .2), (0, .32), (-.6, .24))], c), a.ell(x - f * .72 * s, y - .05 * s, .05 * s, .05 * s, '#e9e2cc'), a.poly([(x + f * u * s, y + v * s) for u, v in ((-.1, -.32), (.25, -.56), (.3, -.24))], c)); fish(cx - 138, 54, 38, '#e8b43c'); a.text(cx + 40, 36, 'HARBOR LIGHT', 'bowlby', 32, '#f2ead2', w=270); a.text(cx + 40, 63, 'CHUNK LIGHT TUNA', 'oswald', 21, '#e8b43c', w=270); a.text(cx + 40, 85, 'IN BRINE   NET WT 5 OZ (142g)', 'condb', 13, '#f2ead2')
    a.para(716, 14, 170, 'INGREDIENTS: SKIPJACK TUNA, WATER, SALT, VEGETABLE BROTH. CONTAINS FISH. DRAINED WEIGHT 4 OZ. ONCE OPENED KEEP COLD AND EAT WITHIN TWO DAYS.', 'cond', 10.5, '#26313a', just=True); a.barcode(900, 14, 108, 78); a.nutrition(8, 11, 84, 84, 90); a.para(102, 14, 200, 'Caught by pole and line off the Oregon coast by boats we know by name. Packed at Astoria the same week. No nets, no nonsense.', 'cond', 11.5, '#26313a', just=True); a.text(202, 82, 'HARBOR LIGHT SEAFOODS, ASTORIA OR', 'condb', 10, '#17405c'); a.save('tuna', scuff=0.4, stain=0.3, edge=0.03, crease=0.3)


@label
def water():
    W, H = 1024, 226; a = Art(W, H, '#2d6f9c'); cx = 512; a.grad(0, 0, W, H, '#8fc0d8', '#1f5c8a')
    for lay, (c, amp, base) in enumerate((('#7fb0c9', 70, 128), ('#5a90b0', 52, 150), ('#2f6688', 34, 172))):
        n = 24; r = random.Random(lay + 3); a.poly([(0, H)] + [(W * i / n, base - (r.random() ** 1.4) * amp * (1 if i % 2 else .35)) for i in range(n + 1)] + [(W, H)], c)
    a.rect(0, 186, W, H, '#12466e'); a.text(cx, 76, 'CLEAR FORK', 'archivo', 60, '#ffffff', w=340, stroke=3, sc='#12466e'); a.text(cx, 124, 'NATURAL SPRING WATER', 'oswald', 24, '#ffffff', track=3); a.text(cx, 206, '16.9 FL OZ (500 mL)', 'condb', 19, '#ffffff'); a.poly([(cx, 146), (cx + 13, 168), (cx, 180), (cx - 13, 168)], '#ffffff')
    a.barcode(22, 22, 150, 120); a.nutrition(188, 14, 92, 158, 0, [('Total Fat 0g', '0%'), ('Sodium 0mg', '0%'), ('Total Carb 0g', '0%'), ('Protein 0g', '')]); a.para(752, 30, 250, 'BOTTLED AT THE SOURCE, CLEAR FORK SPRING, LANE COUNTY, OREGON. PURIFIED BY OZONE. STORE AWAY FROM SUNLIGHT AND CHEMICALS. DO NOT REFILL. OR 5c  CA CRV  ME VT 5c', 'cond', 15, '#ffffff', just=True); a.text(876, 206, 'CLEARFORKSPRING.EXAMPLE', 'cond', 13, '#ffffff'); a.save('water', scuff=0.35, stain=0.08, fade=0.06, edge=0.006, crease=0.7)


@label
def soda():
    W, H = 1024, 512; a = Art(W, H, '#a3121a'); cx = 512; a.grad(0, 0, W, H, '#b5161f', '#6e0a12')
    for o in (0, 512, -512):
        q = [(cx + o + x, 330 + 60 * math.sin(x * math.tau / 512) + k) for k, xs in ((0, range(-256, 257, 8)), (62, range(256, -257, -8))) for x in xs]; a.poly(q, '#f3ead6'); q = [(cx + o + x, 330 + 60 * math.sin(x * math.tau / 512) + k) for k, xs in ((74, range(-256, 257, 8)), (86, range(256, -257, -8))) for x in xs]; a.poly(q, '#e2a72e')
    a.text(cx, 172, 'Buckaroo', 'yellow', 112, '#f3ead6', w=350, rot=8)
    for x in (cx,): a.text(x, 262, 'CHERRY COLA', 'oswald', 37, '#e2a72e', track=6); a.text(x, 60, '★  OLD WEST  ★', 'rye', 24, '#f3ead6'); a.text(x, 470, '12 FL OZ (355 mL)', 'condb', 20, '#f3ead6')
    b = Art(230, 260, '#a3121a'); b.nutrition(8, 6, 116, 246, 150, [('Total Fat 0g', '0%'), ('Sodium 45mg', '2%'), ('Total Carb 41g', '15%'), ('  Total Sugars 41g', '82%'), ('Protein 0g', '')]); b.para(132, 8, 92, 'CARBONATED WATER, HIGH FRUCTOSE CORN SYRUP, CARAMEL COLOR, PHOSPHORIC ACID, NATURAL FLAVORS, CAFFEINE. CAFFEINE CONTENT: 34 mg / 12 fl oz', 'cond', 10.5, '#f3ead6'); b.barcode(130, 150, 96, 96); a.paste(b, 10, 24); a.paste(b, 10, 24); a.para(790, 40, 215, 'BUCKAROO BOTTLING CO. PENDLETON, OREGON. BEST SERVED COLD ENOUGH TO HURT YOUR TEETH. PLEASE RECYCLE. OR 10c REFUND.', 'cond', 15, '#f3ead6', just=True); a.save('soda', scuff=0.30, stain=0.05, fade=0.02, ink=0.02)


@label
def chips():
    W, H = 900, 1200; a = Art(W, H, '#d8a024', ss=1); a.grad(0, 0, W, H, '#e8b52e', '#b87812'); cx = 450; a.rays(cx, 640, 900, 30, '#ffffff14'); a.rect(0, 0, W, 70, '#7a1f12'); a.rect(0, H - 70, W, H, '#7a1f12'); a.ell(cx, 330, 370, 200, '#7a1f12'); a.ell(cx, 330, 352, 183, '#f6ead0'); a.ell(cx, 330, 340, 172, None, '#7a1f12', 4); a.text(cx, 300, 'RIDGELINE', 'bevan', 112, '#7a1f12', w=590); a.text(cx, 398, 'KETTLE COOKED POTATO CHIPS', 'oswald', 36, '#7a1f12', w=540, track=2); a.text(cx, 212, 'SINCE 1954', 'oswald', 28, '#a8621c', track=4)
    r = random.Random(4)
    for i in range(26):
        x, y, s, t = cx + r.gauss(0, 170), 800 + r.gauss(0, 95), r.uniform(58, 92), r.random() * 3; q = [(x + math.cos(k / 20 * 6.283) * s * (1 + .08 * math.sin(3 * k / 20 * 6.283 + t)), y + math.sin(k / 20 * 6.283) * s * .68 * (1 + .10 * math.sin(2 * k / 20 * 6.283 + t))) for k in range(20)]; a.poly([(u + 5, v + 9) for u, v in q], '#7a4a0c55'); a.poly(q, ('#e9b850', '#efc566', '#dfa93e', '#f2d07c')[i % 4], '#b07818', 4); [a.line([(x - s * .7 + j * s * .28, y - s * .42 * math.cos(j - 2)), (x - s * .62 + j * s * .28, y + s * .42 * math.cos(j - 2))], '#c8922a66', 3) for j in range(1, 5)]; a.ell(x + s * .3, y - s * .2, s * .12, s * .07, '#a8661888')
    a.poly([(90, 1000), (810, 975), (810, 1060), (90, 1085)], '#1f3f5c'); a.text(cx, 1030, 'SEA SALT', 'anton', 66, '#f6ead0', track=8, rot=2); a.text(cx, 1104, 'NET WT 5 OZ (142g)', 'condb', 26, '#3a1a08'); a.text(cx, 38, 'RIDGELINE', 'oswald', 30, '#f6ead0', track=8); a.save('chips', scuff=0.18, stain=0.05, fade=0.02, crease=0.0, ink=0.02)


@label
def chips_back():
    W, H = 900, 1200; a = Art(W, H, '#c98c1a', ss=1); a.grad(0, 0, W, H, '#dca428', '#a86a10'); a.rect(0, 0, W, 70, '#7a1f12'); a.rect(0, H - 70, W, H, '#7a1f12'); a.nutrition(80, 380, 300, 520, 150); a.para(420, 380, 390, 'INGREDIENTS: POTATOES, SUNFLOWER OIL, SEA SALT. THAT IS THE WHOLE LIST.', 'condb', 30, '#3a1a08'); a.para(420, 560, 390, 'Sliced thick, cooked in small kettles and tipped out by hand. Some settling happens on the road. So does some eating.', 'cond', 28, '#3a1a08'); a.barcode(480, 760, 300, 180, num='041288730521'); a.text(450, 240, 'RIDGELINE', 'bevan', 90, '#7a1f12', w=560); a.text(450, 1000, 'RIDGELINE FOODS, KLAMATH FALLS, OREGON', 'condb', 24, '#3a1a08'); a.save('chips_back', scuff=0.18, stain=0.05, fade=0.02, ink=0.02)


@label
def choco():
    """front | back of a bar's paper sleeve, side by side"""
    W, H = 1024, 512; a = Art(W, H, '#3b1d12'); a.grad(0, 0, W, H, '#4a2616', '#2a130b')
    for x0 in (0, 512):
        a.rect(x0 + 16, 14, x0 + 496, H - 14, None, '#c79a4a', 3); a.rect(x0 + 24, 22, x0 + 488, H - 22, None, '#c79a4a', 1)
    a.text(256, 150, 'Alder', 'abril', 92, '#e8cf9c'); a.text(256, 216, '&', 'playball', 58, '#c79a4a'); a.text(256, 284, 'Finch', 'abril', 92, '#e8cf9c'); a.text(256, 362, 'MILK CHOCOLATE', 'oswald', 33, '#e8cf9c', track=6); a.text(256, 404, 'WITH HAZELNUTS', 'oswald', 20, '#c79a4a', track=5); a.text(256, 460, 'NET WT 3.5 OZ (100g)', 'cond', 17, '#c79a4a'); [a.line([(256 + s * 60, 70), (256 + s * 200, 70)], '#c79a4a', 2) for s in (1, -1)]; a.star(256, 70, 16, 4, .4, '#c79a4a')
    a.nutrition(548, 44, 170, 300, 210); a.para(738, 48, 240, 'INGREDIENTS: SUGAR, COCOA BUTTER, WHOLE MILK POWDER, COCOA MASS, HAZELNUTS, SOY LECITHIN, VANILLA. CONTAINS MILK, SOY AND TREE NUTS.', 'cond', 17, '#e8cf9c', just=True); a.para(738, 214, 240, 'Break it into squares. Give at least one away.', 'playball', 28, '#e8cf9c'); a.barcode(738, 350, 180, 104); a.text(633, 380, 'ALDER & FINCH', 'condb', 16, '#c79a4a'); a.text(633, 402, 'EUGENE, OREGON', 'cond', 15, '#c79a4a'); a.save('choco', scuff=0.4, stain=0.1, fade=0.05, crease=0.8, edge=0.01)


@label
def mre():
    W, H = 720, 1080; a = Art(W, H, '#8a7452', ss=1); c = '#231c12'; cx = 360; a.text(cx, 150, 'MEAL, READY-TO-EAT, INDIVIDUAL', 'narrowb', 40, c, w=600); a.line([(60, 182), (660, 182)], c, 4); a.text(cx, 262, 'MENU 14', 'archivo', 78, c); a.text(cx, 348, 'BEEF STEW', 'archivo', 68, c); a.line([(60, 402), (660, 402)], c, 4); y = 450
    for t in ('BEEF STEW WITH VEGETABLES', 'CRACKERS, WHEAT SNACK BREAD', 'CHEESE SPREAD, JALAPENO', 'POUND CAKE, LEMON', 'ELECTROLYTE BEVERAGE POWDER', 'ACCESSORY PACKET C', 'FLAMELESS RATION HEATER'): a.text(74, y, '-  ' + t, 'narrow', 29, c, 'lm'); y += 40
    a.line([(60, 744), (660, 744)], c, 4); a.text(cx, 782, 'U.S. GOVERNMENT PROPERTY', 'narrowb', 34, c); a.text(cx, 822, 'COMMERCIAL RESALE IS UNLAWFUL', 'narrowb', 30, c); a.text(cx, 880, 'PACKED BY CASCADE RATION WORKS', 'narrow', 26, c); a.text(cx, 912, 'TACOMA, WASHINGTON 98402', 'narrow', 24, c); a.text(120, 990, '2 1 1 7', 'type', 34, c); a.text(560, 990, 'LOT 0347-B', 'type', 30, c); a.save('mre', scuff=0.18, stain=0.25, fade=0.04, crease=0.0, ink=0.06)


def bear(a, cx, cy, s):
    """the Honey Hoops bear: big grin, spoon up"""
    br, lt_, dk = '#a8622a', '#e2b878', '#4a2410'; P = lambda pts: [(cx + x * s, cy + y * s) for x, y in pts]; o = 0.030 * s
    a.ell(cx, cy + 1.02 * s, .74 * s, .62 * s, br, dk, o); a.ell(cx, cy + 1.12 * s, .46 * s, .46 * s, lt_); a.poly(P([(-.55, .70), (-1.10, .35), (-1.22, .55), (-.62, 1.05)]), br, dk, o); a.ell(cx - 1.16 * s, cy + .42 * s, .17 * s, .17 * s, br, dk, o); a.poly(P([(.55, .72), (1.05, .28), (1.20, .48), (.64, 1.08)]), br, dk, o)
    a.line(P([(1.12, .62), (1.12, -.62)]), '#b9bdc2', .08 * s); a.ell(cx + 1.12 * s, cy - .76 * s, .16 * s, .22 * s, '#d5d9dd', '#6a6f75', o); [a.ell(cx + (1.12 + u) * s, cy + (-.90 + v) * s, .085 * s, .085 * s, None, '#d8942a', .05 * s) for u, v in ((-.07, 0), (.08, -.03), (0, -.13))]; a.ell(cx + 1.12 * s, cy + .38 * s, .18 * s, .17 * s, br, dk, o)
    for e in (1, -1): a.ell(cx + e * .56 * s, cy - .56 * s, .27 * s, .27 * s, br, dk, o); a.ell(cx + e * .56 * s, cy - .55 * s, .15 * s, .15 * s, lt_)
    a.ell(cx, cy, .82 * s, .74 * s, br, dk, o); a.ell(cx, cy + .27 * s, .50 * s, .38 * s, lt_)
    for e in (1, -1): a.ell(cx + e * .30 * s, cy - .20 * s, .17 * s, .22 * s, '#ffffff', dk, o * .7); a.ell(cx + e * .27 * s, cy - .16 * s, .085 * s, .12 * s, '#1c100a'); a.ell(cx + e * .24 * s, cy - .21 * s, .032 * s, .04 * s, '#ffffff'); a.arc(cx + e * .31 * s, cy - .42 * s, .17 * s, 200, 340, dk, o)
    a.ell(cx, cy + .06 * s, .16 * s, .11 * s, '#2a140c'); a.ell(cx - .05 * s, cy + .03 * s, .045 * s, .025 * s, '#ffffffaa'); a.poly([(cx + math.cos(math.radians(t)) * .36 * s, cy + .24 * s + math.sin(math.radians(t)) * .32 * s) for t in range(0, 181, 12)], '#7a1a14', dk, o); a.poly([(cx + math.cos(math.radians(t)) * .20 * s, cy + .44 * s + math.sin(math.radians(t)) * .10 * s) for t in range(0, 361, 20)], '#e0685c'); a.rect(cx - .30 * s, cy + .245 * s, cx + .30 * s, cy + .31 * s, '#ffffff')


@label
def cereal():
    """atlas for the carton: front 0-560, side 566-742, back 748-1308 (800 high); top and bottom under them"""
    W, H = 1310, 1024; a = Art(W, H, '#f0b21e'); fw, fh = 560, 800; a.grad(0, 0, fw, fh, '#ffd23c', '#ef9a14'); cx = fw / 2; a.rays(cx, 500, 760, 24, '#ffffff30'); a.text(cx, 40, 'SUNRISE MILLS', 'oswald', 26, '#7a2a10', track=5)
    a.arctext(cx, 520, 372, 'HONEY', 'lucky', 122, '#ffffff', stroke=9, sc='#a81f14'); a.arctext(cx, 640, 372, 'HOOPS!', 'lucky', 128, '#ffe23c', stroke=9, sc='#a81f14'); bear(a, cx - 16, 498, 128); a.ell(cx, 772, 250, 92, '#ffffff', '#3a6ea8', 7); r = random.Random(3); a.ell(cx, 745, 218, 62, '#f7f1e0')
    for i in range(46):
        t, q = r.random() * 6.28, math.sqrt(r.random()); x, y = cx + math.cos(t) * q * 196, 742 + math.sin(t) * q * 48; a.ell(x, y + 4, 21, 16, None, '#8a5210', 10); a.ell(x, y, 21, 16, None, ('#d8942a', '#e2a63c', '#c98020')[i % 3], 10)
    a.star(478, 640, 58, 14, .82, '#a81f14'); a.text(478, 626, 'WITH REAL', 'oswald', 16, '#ffffff'); a.text(478, 648, 'HONEY', 'oswald', 25, '#ffe23c'); a.text(484, 72, 'NET WT 12 OZ', 'condb', 17, '#3a1a08'); a.text(484, 92, '(340g)', 'cond', 15, '#3a1a08')
    x0 = 566; a.rect(x0, 0, x0 + 176, fh, '#f7e7bf'); a.text(x0 + 88, 42, 'HONEY HOOPS!', 'lucky', 26, '#a81f14', w=160); a.nutrition(x0 + 10, 70, 156, 330, 120); a.para(x0 + 12, 414, 152, 'INGREDIENTS: WHOLE GRAIN OAT FLOUR, SUGAR, CORN SYRUP, HONEY (3%), CORN STARCH, SALT, CALCIUM CARBONATE, NATURAL FLAVOR, IRON, NIACINAMIDE, VITAMIN B6, FOLIC ACID, VITAMIN B12. CONTAINS OATS. MAY CONTAIN WHEAT AND NUTS.', 'cond', 13, '#33201a', just=True); a.barcode(x0 + 18, 640, 140, 110); a.text(x0 + 88, 774, 'SUNRISE MILLS, YAKIMA WA', 'cond', 11, '#33201a')
    x1 = 748; a.rect(x1, 0, W, fh, '#fff3cf'); a.text((x1 + W) / 2, 40, "Help Barnaby", 'fredoka', 46, '#a81f14'); a.text((x1 + W) / 2, 88, "find the honey!", 'fredoka', 46, '#a81f14'); q = random.Random(8); n = 14; m0 = 25; ox, oy = x1 + 20, 130; seen = {(0, 0)}; st = [(0, 0)]; walls = {(x, y, d) for x in range(n) for y in range(n - 1) for d in 'ES'}
    while st:
        x, y = st[-1]; nb = [(x + dx, y + dy, w) for dx, dy, w in ((1, 0, (x, y, 'E')), (-1, 0, (x - 1, y, 'E')), (0, 1, (x, y, 'S')), (0, -1, (x, y - 1, 'S'))) if 0 <= x + dx < n and 0 <= y + dy < n - 1 and (x + dx, y + dy) not in seen]
        if not nb: st.pop(); continue
        u, v, w = q.choice(nb); walls.discard(w); seen.add((u, v)); st.append((u, v))
    a.rect(ox, oy, ox + n * m0, oy + (n - 1) * m0, None, '#3a6ea8', 4); [a.line([(ox + (x + 1) * m0, oy + y * m0), (ox + (x + 1) * m0, oy + (y + 1) * m0)] if d == 'E' else [(ox + x * m0, oy + (y + 1) * m0), (ox + (x + 1) * m0, oy + (y + 1) * m0)], '#3a6ea8', 3) for x, y, d in walls]; bear(a, x1 + 462, 300, 62); a.para(x1 + 40, 500, 480, 'Barnaby Bear says: start every day with a good hoop! Cut out this panel, fold on the dotted line and make your very own hoop launcher. Ask a grown-up, if there is one.', 'fredoka', 26, '#a81f14'); a.ell(x1 + 200, 720, 60, 60, None, '#d8942a', 26); a.ell(x1 + 360, 720, 60, 60, None, '#e2a63c', 26)
    a.rect(0, 806, 760, 1018, '#e8a01c'); a.text(280, 862, 'HONEY HOOPS!', 'lucky', 62, '#ffffff', stroke=6, sc='#a81f14'); a.text(280, 930, 'BEST BY  14 MAR  L2217', 'type', 24, '#3a1a08'); a.rect(766, 806, W, 1018, '#c8b48c'); a.save('cereal', scuff=0.35, stain=0.15, fade=0.05, crease=0.5, ink=0.02)


@label
def crackers():
    W, H = 1024, 1024; a = Art(W, H, '#efe5cc'); fw, fh = 520, 760; cx = fw / 2; a.rect(0, 0, fw, fh, '#23507a'); a.rect(0, 0, fw, 250, '#efe5cc'); a.poly([(0, 250), (fw, 210), (fw, 236), (0, 276)], '#c0392b'); a.text(cx, 80, 'PIONEER', 'slab', 92, '#23507a', w=450); a.text(cx, 150, 'SALTINE CRACKERS', 'oswald', 40, '#c0392b', track=3, w=450); a.text(cx, 194, 'original   ·   plain   ·   honest', 'oleo', 25, '#5a4a30'); r = random.Random(2)
    for i, (x, y, t) in enumerate(((150, 430, 12), (350, 400, -16), (250, 560, 4), (400, 600, 24), (120, 640, -10))):
        q = Art(210, 210, '#00000000', ss=2); q.rect(8, 8, 202, 202, '#e4c07c', '#b98a44', 5, 10); [q.ell(34 + u * 35.5, 34 + v * 35.5, 4, 4, '#8a5a24') for u in range(5) for v in range(5)]; [q.ell(r.uniform(16, 194), r.uniform(16, 194), 2.2, 1.6, '#fff8e8') for _ in range(40)]; [q.ell(r.uniform(16, 194), r.uniform(16, 194), 15, 11, '#c88f3e55') for _ in range(9)]; m = q.done().rotate(t, expand=True, resample=Image.BICUBIC); sh = Image.new('RGBA', m.size, (10, 20, 30, 0)); sh.putalpha(m.getchannel('A').point(lambda z: int(z * .45)).filter(ImageFilter.GaussianBlur(6))); a.paste(sh, x - 100, y - 92, m.width); a.paste(m, x - 105, y - 105, m.width)
    a.text(cx, 736, 'NET WT 16 OZ (1 LB) 453g', 'condb', 24, '#efe5cc', stroke=4, sc='#23507a'); x0 = 526; a.rect(x0, 0, x0 + 240, fh, '#efe5cc'); a.nutrition(x0 + 16, 20, 208, 340, 70); a.para(x0 + 16, 376, 208, 'INGREDIENTS: ENRICHED FLOUR (WHEAT FLOUR, NIACIN, IRON, THIAMINE), VEGETABLE OIL, SALT, MALTED BARLEY FLOUR, YEAST, BAKING SODA. CONTAINS WHEAT. FOUR SLEEVES. IF ONE IS MISSING, LOOK IN THE DEN.', 'cond', 16, '#33281c', just=True); a.barcode(x0 + 30, 600, 180, 120); a.rect(0, 768, 700, 1010, '#23507a'); a.text(350, 850, 'PIONEER', 'slab', 80, '#efe5cc'); a.text(350, 930, 'SALTINE CRACKERS', 'oswald', 40, '#e8b43c', track=3); a.rect(776, 0, W, H, '#cdb98f'); a.save('crackers', scuff=0.4, stain=0.2, fade=0.06, crease=0.5)


@label
def oats():
    W, H = 1024, 580; a = Art(W, H, '#d9c49a'); cx = 512; a.grad(0, 0, W, H, '#e2d0a8', '#c4a870'); a.rect(0, 0, W, 60, '#7a2f1c'); a.rect(0, H - 60, W, H, '#7a2f1c'); a.rect(0, 64, W, 70, '#2f4a38'); a.rect(0, H - 70, W, H - 64, '#2f4a38'); a.text(cx, 124, 'OLD MILL', 'bevan', 78, '#7a2f1c', w=360); a.text(cx, 186, 'ROLLED OATS', 'bevan', 48, '#2f4a38', w=360); a.ell(cx, 352, 138, 128, '#efe2c0', '#7a2f1c', 4)
    a.rect(cx - 44, 300, cx + 44, 420, '#8a6a44'); a.poly([(cx - 58, 302), (cx, 252), (cx + 58, 302)], '#5a3a24'); [a.line([(cx - 44, 318 + i * 17), (cx + 44, 318 + i * 17)], '#5a3a24', 1.5) for i in range(7)]; a.rect(cx - 10, 384, cx + 10, 420, '#3a2414'); a.rect(cx - 30, 330, cx - 14, 350, '#3a2414'); a.rect(cx + 14, 330, cx + 30, 350, '#3a2414'); a.ell(cx + 72, 388, 42, 42, None, '#3a2414', 6); [a.line([(cx + 72, 388), (cx + 72 + 42 * math.cos(t), 388 + 42 * math.sin(t))], '#3a2414', 3) for t in [k * .7854 for k in range(8)]]; a.poly([(cx - 128, 424), (cx + 128, 424), (cx + 100, 450), (cx - 100, 450)], '#5a86a0'); a.text(cx, 500, '100% WHOLE GRAIN', 'oswald', 24, '#7a2f1c', track=2); a.text(cx, 552, 'NET WT 18 OZ (510g)', 'condb', 20, '#efe2c0'); a.text(cx, 32, 'STONE CUT SINCE 1902', 'oswald', 22, '#efe2c0', track=4)
    a.nutrition(20, 84, 200, 330, 150); a.barcode(26, 424, 190, 86); a.text(860, 110, 'Directions', 'oleo', 34, '#7a2f1c'); a.para(740, 138, 250, 'Boil 1 cup of water with a dash of salt. Stir in 1/2 cup oats. Cook about 5 minutes over medium heat, stirring occasionally. Let stand. Serves one, or two who are being polite.', 'cond', 19, '#33281c', just=True); a.text(860, 330, 'OLD MILL CEREAL COMPANY', 'condb', 18, '#33281c'); a.text(860, 352, 'THE DALLES, OREGON', 'cond', 16, '#33281c'); a.para(740, 384, 250, 'INGREDIENTS: WHOLE GRAIN ROLLED OATS.', 'condb', 17, '#33281c'); a.save('oats', scuff=0.45, stain=0.35, fade=0.1, crease=0.3)


def sack(name, w, h, bg, draw, **k): a = Art(w, h, bg, ss=1); draw(a); a.save(name, **{**dict(scuff=0.25, stain=0.25, fade=0.06, crease=0.0), **k})


@label
def rice():
    def d(a):
        a.grad(0, 0, 800, 1100, '#eae5d4', '#d8d0b8'); a.rect(0, 120, 800, 470, '#1f5a4a'); a.rect(0, 476, 800, 488, '#c79a3a'); a.rect(0, 102, 800, 114, '#c79a3a'); a.text(400, 215, 'GOLDEN', 'bevan', 100, '#f1e6c4', w=640); a.text(400, 335, 'DELTA', 'bevan', 130, '#e8c14a', w=640); a.text(400, 432, 'LONG GRAIN', 'oswald', 46, '#f1e6c4', track=8); a.text(400, 590, 'WHITE RICE', 'abril', 92, '#1f5a4a', w=640); a.text(400, 670, 'enriched  ·  fluffy every time', 'oleo', 36, '#8a5a1c')
        [ear(a, 400 + d * 200, 985, 290, d * 0.22, '#c79a3a') for d in (1, -1)]
        a.text(400, 800, 'COOK 18 MIN', 'oswald', 40, '#1f5a4a'); a.text(400, 850, '1 CUP RICE : 2 CUPS WATER', 'condb', 28, '#33281c'); a.text(400, 1010, 'NET WT 16 OZ (1 LB) 454g', 'condb', 32, '#33281c')
    sack('rice', 800, 1100, '#e6e0cc', d)


@label
def rice_back():
    def d(a): a.grad(0, 0, 800, 1100, '#eae5d4', '#d8d0b8'); a.rect(0, 120, 800, 250, '#1f5a4a'); a.text(400, 185, 'GOLDEN DELTA', 'bevan', 70, '#e8c14a', w=640); a.nutrition(70, 300, 320, 560, 160); a.para(430, 306, 300, 'Rinse. Bring 2 cups of water to the boil, add 1 cup of rice, cover, turn it down low and leave it alone for eighteen minutes. Leaving it alone is the hard part.', 'cond', 30, '#33281c'); a.barcode(440, 680, 280, 180); a.text(400, 980, 'GOLDEN DELTA RICE MILLS, STUTTGART, ARKANSAS', 'condb', 26, '#33281c')
    sack('rice_back', 800, 1100, '#e6e0cc', d)


@label
def pasta():
    """alpha 0 where the bag is clear"""
    a = Art(800, 1100, '#8a5c20', ss=1); a.photo(ph_('penne'), -110, 300, 910, 920, fit='cover'); a.rect(0, 0, 800, 330, '#17406a'); a.poly([(0, 330), (800, 330), (800, 350), (400, 400), (0, 350)], '#17406a'); a.poly([(0, 352), (400, 402), (800, 352), (800, 364), (400, 414), (0, 364)], '#c9302a'); a.text(400, 110, "Nonna Bellini", 'playball', 98, '#f4e6c0', w=680); a.text(400, 220, 'PENNE', 'abril', 104, '#ffffff', track=8); a.text(400, 306, 'No. 34   DURUM WHEAT PASTA', 'oswald', 32, '#e8c14a', track=3); a.rect(0, 900, 800, 1100, '#17406a'); a.rect(0, 886, 800, 896, '#c9302a'); a.text(400, 960, 'COOKING TIME 9 MIN', 'oswald', 42, '#ffffff', track=3); a.text(400, 1020, 'NET WT 16 OZ (1 LB) 454g', 'condb', 32, '#f4e6c0'); a.save('pasta', scuff=0.15, stain=0.0, fade=0.03, crease=0.0)


@label
def pasta_back():
    a = Art(800, 1100, '#17406a', ss=1); a.text(400, 110, "Nonna Bellini", 'playball', 98, '#f4e6c0', w=680); a.nutrition(60, 220, 320, 560, 200); a.para(420, 230, 320, 'Bring 4 quarts of water to a rolling boil. Salt it like the sea. Add pasta and cook 9 minutes, or until it is done, which you will know by eating one.', 'cond', 32, '#f4e6c0'); a.barcode(440, 640, 280, 170); a.text(400, 1000, 'BELLINI FOODS, ASTORIA, OREGON', 'condb', 30, '#f4e6c0'); a.save('pasta_back', scuff=0.15, stain=0.0, fade=0.03)


@label
def sugar():
    """front 0-420, side 420-700, back 700-1024+"""
    W, H = 1024, 640; a = Art(W, H, '#e9edf0'); a.rect(0, 0, W, 86, '#a92a3a'); a.rect(0, H - 86, W, H, '#a92a3a'); a.text(205, 172, 'SNOWCAP', 'anton', 92, '#1f3f7a', w=370); a.poly([(40, 370), (130, 250), (175, 305), (240, 222), (370, 370)], '#1f3f7a'); a.poly([(130, 250), (103, 286), (122, 296), (138, 284), (152, 297), (160, 287)], '#ffffff'); a.poly([(240, 222), (198, 274), (222, 290), (242, 272), (262, 294), (285, 276)], '#ffffff'); a.text(205, 408, 'PURE CANE', 'oswald', 36, '#a92a3a', track=5); a.text(205, 470, 'SUGAR', 'slab', 82, '#a92a3a', w=350); a.text(205, 530, 'EXTRA FINE GRANULATED', 'condb', 22, '#1f3f7a'); a.text(205, 598, 'NET WT 1 LB (454g)', 'condb', 26, '#e9edf0'); a.text(205, 44, 'KEEPS FOR EVER', 'oswald', 24, '#e9edf0', track=4)
    a.nutrition(436, 106, 246, 270, 15); a.barcode(470, 400, 180, 120); a.text(860, 140, 'SNOWCAP', 'anton', 60, '#1f3f7a'); a.para(716, 190, 290, 'BROWN SUGAR IN A PINCH: Mix 1 cup of Snowcap with 1 tablespoon of molasses. BERRY JAM: Equal weights of fruit and sugar, boiled hard for ten minutes. Keep dry. If it sets like a brick, use a hammer.', 'cond', 23, '#26313a', just=True); a.text(860, 480, 'SNOWCAP SUGAR CO., NYSSA, OREGON', 'condb', 18, '#26313a'); a.save('sugar', scuff=0.3, stain=0.3, fade=0.05, crease=0.8)


def ear(a, x, y, h, lean, c, awn=True):
    """an ear of wheat on its stalk, from its foot up"""
    P = [(x + lean * t * t * h, y - h * t) for t in (i / 40 for i in range(41))]; a.line(P, c, max(2, h * .016)); n = 7
    for i in range(n):
        t = 0.50 + 0.42 * i / (n - 1); px, py = x + lean * t * t * h, y - h * t; sl = 2 * lean * t; s = h * 0.085 * (1 - 0.35 * abs(i - 2.5) / n)
        for d in (1, -1):
            ang = math.atan2(1, sl) - d * 0.50; ux, uy = math.cos(ang), -math.sin(ang); vx, vy = -uy, ux; bx_, by_ = px + d * h * .012, py; L_ = s * 1.7; a.poly([(bx_ + ux * L_ * q + vx * s * w, by_ + uy * L_ * q + vy * s * w) for q, w in ((0, 0), (.2, .30), (.5, .40), (.8, .24), (1, 0), (.8, -.24), (.5, -.40), (.2, -.30))], c)
            if awn: a.line([(bx_ + ux * L_, by_ + uy * L_), (bx_ + ux * L_ * 2.2, by_ + uy * L_ * 2.2)], c, max(1, h * .005))
    t = .97; a.poly([(P[-1][0] + dx * h * .03, P[-1][1] + dy * h * .06) for dx, dy in ((0, .6), (1, 0), (0, -1.4), (-1, 0))], c)


@label
def flour():
    W, H = 1024, 640; a = Art(W, H, '#d8c9a4'); c = '#2c4a34'; rd = '#8f3018'; a.rect(16, 16, 404, 624, None, c, 6); a.rect(28, 28, 392, 612, None, c, 2); a.text(210, 92, 'CEDAR MILL', 'rye', 56, c, w=340); a.text(210, 142, 'stone ground', 'oleo', 32, rd); a.ell(210, 300, 120, 120, None, c, 5)
    [ear(a, 210 + d * 8, 404, 212, d * 0.34, rd) for d in (1, -1)]; ear(a, 210, 404, 222, 0, rd)
    a.text(210, 470, 'FLOUR', 'slab', 92, c, w=320); a.text(210, 532, 'ALL PURPOSE', 'oswald', 30, rd, track=5); a.text(210, 582, 'NET WT 1 LB (454g)', 'condb', 24, c); a.barcode(480, 420, 170, 110); a.para(440, 60, 250, 'BASIC LOAF: 3 cups flour, 1 cup warm water, 1 spoon yeast, 1 of salt. Knead till smooth, let it double, bake hot till it sounds hollow.', 'crete', 24, c); a.text(860, 200, 'CEDAR MILL', 'rye', 44, c); a.para(720, 250, 280, 'Milled from valley wheat. Sift before use. Keep from damp and mice.', 'crete', 26, c); a.save('flour', scuff=0.15, stain=0.4, fade=0.12, crease=0.8, ink=0.12)


@label
def salt():
    W, H = 1024, 520; a = Art(W, H, '#1f3f7a'); cx = 512; a.grad(0, 0, W, H, '#274c90', '#152c58'); a.rect(0, 0, W, 34, '#efe9da'); a.rect(0, H - 34, W, H, '#efe9da'); a.poly([(cx - 26, 300), (cx + 26, 300), (cx + 17, 120), (cx - 17, 120)], '#efe9da'); [a.poly([(cx - 24 + i * 2, 280 - i * 44), (cx + 24 - i * 2, 280 - i * 44), (cx + 22 - i * 2, 258 - i * 44), (cx - 22 + i * 2, 258 - i * 44)], '#b8342a') for i in range(4)]; a.rect(cx - 14, 98, cx + 14, 120, '#e8b43c'); a.poly([(cx - 19, 98), (cx, 80), (cx + 19, 98)], '#b8342a'); a.poly([(cx + 14, 104), (cx + 190, 66), (cx + 190, 142), (cx + 14, 114)], '#e8b43c66'); a.poly([(cx - 14, 104), (cx - 190, 66), (cx - 190, 142), (cx - 14, 114)], '#e8b43c66'); [a.arc(cx - 200 + i * 40, 318, 22, 200, 340, '#efe9da', 5) for i in range(11)]; a.text(cx, 366, 'LIGHTHOUSE', 'bevan', 52, '#efe9da', w=360); a.text(cx, 424, 'IODIZED SALT', 'oswald', 38, '#e8b43c', track=4); a.text(cx, 466, 'NET WT 10 OZ (283g)', 'condb', 18, '#efe9da')
    a.nutrition(24, 56, 170, 260, 0, [('Total Fat 0g', '0%'), ('Sodium 590mg', '26%'), ('Total Carb 0g', '0%'), ('Protein 0g', ''), ('Iodine', '45%')]); a.barcode(30, 340, 160, 110); a.para(760, 70, 236, 'THIS SALT SUPPLIES IODIDE, A NECESSARY NUTRIENT. FOR CURING MEAT: one pound of salt to ten pounds of meat, packed tight and kept cold. Melts ice. Keeps slugs honest.', 'cond', 20, '#efe9da', just=True); a.text(878, 420, 'LIGHTHOUSE SALT, NEWPORT, OREGON', 'condb', 14, '#efe9da'); a.save('salt', scuff=0.4, stain=0.2, fade=0.05, crease=0.3)


@label
def peanut():
    W, H = 1024, 300; a = Art(W, H, '#c0392b'); cx = 512; a.grad(0, 0, W, H, '#cc4430', '#9c2a1e'); a.rect(0, 0, W, 12, '#f2d79a'); a.rect(0, H - 12, W, H, '#f2d79a'); a.ell(cx, 128, 210, 96, '#f2d79a'); a.ell(cx, 128, 200, 87, '#6a3414'); a.text(cx, 106, 'Nutty Pine', 'lobster', 78, '#f7e7bf', w=350); a.text(cx, 168, 'PEANUT BUTTER', 'oswald', 30, '#f2b84a', track=4); a.poly([(cx - 180, 226), (cx + 180, 214), (cx + 180, 262), (cx - 180, 274)], '#f2b84a'); a.text(cx, 244, 'CRUNCHY', 'chango', 40, '#6a3414', track=3, rot=1.9)
    for s in (1, -1): x = cx + s * 238; a.ell(x, 150, 26, 28, '#d8a05a', '#8a5a24', 4); a.ell(x, 196, 30, 32, '#d8a05a', '#8a5a24', 4); a.rect(x - 17, 160, x + 17, 186, '#d8a05a'); [a.line([(x - 16 + i * 10, 134), (x - 18 + i * 12, 216)], '#8a5a2488', 2) for i in range(4)]
    a.nutrition(14, 24, 128, 252, 190); a.para(156, 28, 116, 'INGREDIENTS: ROASTED PEANUTS, SUGAR, PALM OIL, SALT. CONTAINS PEANUTS (YOU WOULD HOPE).', 'cond', 14.5, '#f7e7bf', just=True); a.barcode(154, 180, 120, 92); a.para(790, 30, 212, 'STIR IT IF IT SEPARATES. A spoon of this has as much go in it as a small breakfast, and it needs no fridge.', 'cond', 18, '#f7e7bf', just=True); a.text(896, 234, 'NUTTY PINE FOODS, BEND, OREGON', 'condb', 14, '#f7e7bf'); a.text(896, 262, 'NET WT 16 OZ (454g)', 'condb', 18, '#f2b84a'); a.save('peanut', scuff=0.35, stain=0.2, fade=0.03, edge=0.008, crease=0.3)


@label
def instant():
    W, H = 1024, 330; a = Art(W, H, '#22130c'); cx = 512; a.grad(0, 0, W, H, '#3a2014', '#1a0d07'); a.rect(0, 10, W, 16, '#d8a83c'); a.rect(0, H - 16, W, H - 10, '#d8a83c'); a.text(cx, 92, "Sawyer's", 'yellow', 110, '#f2e2bc', w=370, rot=5); a.text(cx, 172, 'INSTANT COFFEE', 'oswald', 38, '#d8a83c', track=4, w=370); a.poly([(cx - 58, 206), (cx + 58, 206), (cx + 46, 274), (cx - 46, 274)], '#b8342a'); a.arc(cx + 62, 236, 20, -100, 100, '#b8342a', 9); a.ell(cx, 206, 58, 9, '#5a2c14'); [a.line([(cx - 22 + i * 22 + 5 * math.sin(k / 2), 194 - k * 3) for k in range(8)], '#f2e2bcaa', 3) for i in range(3)]; a.text(cx - 158, 250, 'DARK', 'oswald', 22, '#f2e2bc'); a.text(cx - 158, 276, 'ROAST', 'oswald', 22, '#f2e2bc'); a.text(cx + 158, 250, 'NET WT 7 OZ', 'condb', 18, '#f2e2bc'); a.text(cx + 158, 274, '(198g)', 'condb', 16, '#f2e2bc'); a.para(30, 40, 240, 'One heaped spoon to a mug. Hot water, not boiling. Drink it standing up, looking at the weather.', 'cond', 22, '#f2e2bc', just=True); a.barcode(60, 190, 170, 110); a.para(770, 50, 220, 'Made for logging camps, fishing boats and the night shift.', 'oleo', 25, '#d8a83c'); a.text(880, 240, 'SAWYER COFFEE CO.', 'condb', 18, '#f2e2bc'); a.text(880, 264, 'COOS BAY, OREGON', 'cond', 16, '#f2e2bc'); a.save('instant', scuff=0.35, stain=0.1, fade=0.03, edge=0.01, crease=0.4)


@label
def milk_print():
    """fired-on lettering for the milk bottle: alpha only where there is ink"""
    a = Art(1024, 460, '#00000000'); c = '#a3241c'; cx = 512; a.text(cx, 90, 'HOLLIS CREEK', 'bevan', 62, c, w=380); a.text(cx, 144, 'DAIRY', 'bevan', 50, c, track=10); a.line([(cx - 180, 178), (cx + 180, 178)], c, 5)
    P = lambda pts, s=1: [(cx + x * 1.05, 268 + y * 1.05) for x, y in pts]; a.poly(P([(-86, -30), (58, -34), (78, -56), (108, -52), (118, -30), (112, -8), (92, -2), (78, 6), (76, 26), (72, 66), (58, 66), (56, 28), (-40, 28), (-44, 66), (-58, 66), (-62, 24), (-82, 10), (-88, 46), (-94, 44)]), c); a.poly(P([(-40, -22), (-4, -26), (8, 0), (-22, 10)]), '#efe9da'); a.text(cx, 372, 'FARM FRESH MILK', 'oswald', 34, c, track=3); a.text(cx, 420, 'ONE PINT LIQUID', 'oswald', 26, c, track=2); a.text(140, 230, 'WASH AND RETURN', 'oswald', 30, c); a.text(884, 230, 'WASH AND RETURN', 'oswald', 30, c); a.save('milk_print', scuff=0.25, stain=0, fade=0, ink=0.03)


@label
def bourbon_l():
    """front label 512 wide | back label"""
    W, H = 1024, 560; a = Art(W, H, '#d9c69a'); c = '#33180a'; cp = '#9c5424'; a.rect(10, 10, 502, 550, None, c, 5); a.rect(20, 20, 492, 540, None, cp, 2); a.text(256, 60, 'OREGON TRAIL DISTILLING CO.', 'oswald', 21, c, track=1); a.line([(60, 82), (452, 82)], c, 2); a.text(256, 146, 'Copper', 'abril', 98, cp, stroke=2, sc=c); a.text(256, 236, 'Creek', 'abril', 98, cp, stroke=2, sc=c); [a.line([(150 + x, 300 + i * 8 + 5 * math.sin(x / 16 + i)) for x in range(0, 214, 6)], cp, 3) for i in range(3)]; a.poly([(60, 338), (452, 338), (438, 362), (452, 386), (60, 386), (74, 362)], c); a.text(256, 362, 'STRAIGHT BOURBON WHISKEY', 'oswald', 25, '#ecdcb4', w=350); a.text(256, 422, 'AGED SIX YEARS', 'bevan', 34, c); a.text(256, 456, 'in charred oak', 'playball', 30, cp); a.text(110, 510, '750 mL', 'condb', 19, c); a.text(256, 510, 'BARREL 118', 'type', 20, cp); a.text(400, 510, '45% ALC/VOL', 'condb', 19, c)
    a.rect(534, 10, 1014, 550, None, c, 3); a.para(560, 40, 430, 'We put it in the barrel, we shut the door, and for six years we leave it be. The creek does the rest: copper-red, cold and hard, and there is nothing like it either side of the mountains.', 'crete', 25, c); a.para(560, 270, 430, 'GOVERNMENT WARNING: (1) ACCORDING TO THE SURGEON GENERAL, WOMEN SHOULD NOT DRINK ALCOHOLIC BEVERAGES DURING PREGNANCY BECAUSE OF THE RISK OF BIRTH DEFECTS. (2) CONSUMPTION OF ALCOHOLIC BEVERAGES IMPAIRS YOUR ABILITY TO DRIVE A CAR OR OPERATE MACHINERY, AND MAY CAUSE HEALTH PROBLEMS.', 'condb', 17, c, just=True); a.barcode(560, 420, 190, 110); a.text(880, 480, 'BAKER CITY, OREGON', 'condb', 20, c); a.save('bourbon_l', scuff=0.4, stain=0.4, fade=0.08, edge=0.012, tear=0.14, crease=0.4)


@label
def cheese_l():
    a = Art(700, 420, '#f0e4c0'); a.rect(0, 0, 700, 420, '#23407a'); a.rect(18, 18, 682, 402, None, '#f0c43c', 5); a.text(350, 110, 'COAST RANGE', 'slab', 80, '#f7eed0', w=600); a.text(350, 200, 'Sharp Cheddar', 'lobster', 76, '#f0c43c'); a.text(350, 282, 'AGED NINE MONTHS', 'oswald', 34, '#f7eed0', track=5); a.text(200, 354, 'NET WT 10 OZ (283g)', 'condb', 26, '#f7eed0'); a.barcode(470, 314, 170, 74); a.save('cheese_l', scuff=0.4, stain=0.2, fade=0.03, crease=0.6)


@label
def jam_l():
    a = Art(640, 420, '#ece4cd'); c = '#4a1a34'; a.rect(14, 14, 626, 406, None, c, 5); a.rect(26, 26, 614, 394, None, c, 1.5); [(a.ell(74 + dx, 90 + dy, 18, 18, c), a.ell(566 + dx, 90 + dy, 18, 18, c)) for dx, dy in ((-16, 0), (16, 0), (0, 22), (0, -18))]; a.text(320, 96, 'Berry Jam', 'hand', 104, '#26304a', rot=1.5); a.line([(90, 160), (550, 160)], '#8a8068', 1.5); a.text(320, 206, 'picked at the creek', 'hand', 56, '#26304a', rot=-1); a.line([(90, 244), (550, 244)], '#8a8068', 1.5); a.text(320, 292, 'boiled 10 min  -  Sept.', 'hand', 54, '#26304a'); a.line([(90, 328), (550, 328)], '#8a8068', 1.5); a.text(320, 366, 'DO NOT TOUCH (Ed)', 'hand', 44, '#a02a1a', rot=2); a.save('jam_l', scuff=0.2, stain=0.7, fade=0.1, crease=0.4, edge=0.012, tear=0.1)


@label
def veg_l():
    a = Art(640, 420, '#ece4cd'); c = '#2f4a2c'; a.rect(14, 14, 626, 406, None, c, 5); a.rect(26, 26, 614, 394, None, c, 1.5); a.text(320, 100, 'Mixed Veg', 'hand', 104, '#26304a', rot=-1.5); a.line([(90, 160), (550, 160)], '#8a8068', 1.5); a.text(320, 206, 'carrot, bean, corn', 'hand', 58, '#26304a', rot=1); a.line([(90, 244), (550, 244)], '#8a8068', 1.5); a.text(320, 292, 'salt + vinegar', 'hand', 58, '#26304a'); a.line([(90, 328), (550, 328)], '#8a8068', 1.5); a.text(320, 366, 'jar 7 of 12', 'hand', 48, '#26304a', rot=-1); a.save('veg_l', scuff=0.2, stain=0.6, fade=0.1, crease=0.4, edge=0.012, tear=0.1)


if __name__ == '__main__':
    import sys
    for n in sys.argv[1:] or VER: VER[n](True); print(n)
