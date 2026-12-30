"""Adds the body-and-care items, clothing layers and food values to godot/data/items.json and recipes.json.
Safe to run again: it sets, it never duplicates."""
import json, os
D = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', 'godot', 'data')
items = json.load(open(D + '/items.json')); recipes = json.load(open(D + '/recipes.json'))

def item(id, name, icon, cat, weight, stack, desc, **k):
    items[id] = {**{'id': id, 'name': name, 'icon': icon, 'cat': cat, 'weight': weight, 'stack': stack}, **k, 'desc': desc}
def cloth(id, name, icon, weight, slot, insul, bite, scratch, desc, **k):
    item(id, name, icon, 'clothing', weight, 1, desc, cloth={'slot': slot, 'insul': insul, 'bite': bite, 'scratch': scratch, **k})

# ---- clothes, worn in layers: base < torso < vest < outer; under < legs; socks < feet; head and face
cloth('tshirt', 'T-Shirt', '👕', 0.2, 'base', 0.10, 0.0, 0.05, 'Holiday Lodge, summer of nobody-remembers. Soft from a hundred washes.')
cloth('thermal_top', 'Thermal Top', '👕', 0.3, 'base', 0.30, 0.0, 0.08, 'Waffle knit. Not for looking at, for staying alive in.')
cloth('flannel_shirt', 'Flannel Shirt', '👔', 0.4, 'torso', 0.28, 0.04, 0.15, 'The valley\'s uniform. Red check, brushed cotton, one button missing.')
cloth('sweater', 'Wool Sweater', '🧶', 0.7, 'torso', 0.50, 0.05, 0.18, 'Hand-knitted by somebody\'s aunt. Warm even when it is damp.', wool=True)
cloth('denim_jacket', 'Denim Jacket', '🧥', 1.0, 'outer', 0.25, 0.15, 0.42, 'Stiff, scuffed and hard to bite through. Useless in the rain.')
cloth('hunting_jacket', 'Hunting Jacket', '🧥', 1.5, 'outer', 0.62, 0.20, 0.42, 'Quilted lining, blaze-orange patch on the back. The deer never minded.', rain=0.45)
cloth('scarf', 'Wool Scarf', '🧣', 0.2, 'face', 0.16, 0.12, 0.15, 'Two turns round the neck. Keeps the cold out, and teeth a little.', filter=0.25, wool=True)
cloth('bandana', 'Bandana', '🧣', 0.05, 'face', 0.04, 0.02, 0.05, 'Tied over the nose and mouth it takes the edge off the smell.', filter=0.35)
cloth('dust_mask', 'Dust Mask', '😷', 0.05, 'face', 0.02, 0.0, 0.0, 'From a box of twenty in a workshop. Keeps out sawdust, and most of the dead.', filter=0.85)
cloth('long_johns', 'Long Johns', '🩲', 0.3, 'under', 0.30, 0.0, 0.06, 'Nobody is going to see them. Your knees will thank you.')
cloth('wool_socks', 'Wool Socks', '🧦', 0.12, 'socks', 0.18, 0.02, 0.05, 'Thick, grey, dry. Dry is the important part.', wool=True)
cloth('rubber_boots', 'Rubber Boots', '🥾', 1.3, 'feet', 0.10, 0.15, 0.3, 'Mud, water and worse stays on the outside.', rain=0.95)
for id, slot in {'leather_jacket': 'outer', 'raincoat': 'outer', 'winter_coat': 'outer', 'police_vest': 'vest', 'scrap_armor': 'vest'}.items():
    items[id]['cloth']['slot'] = slot
items['boots']['cloth']['rain'] = 0.6; items['leather_boots']['cloth']['rain'] = 0.7
items['beanie']['cloth']['wool'] = True

# ---- care of the body
item('soap', 'Bar of Soap', '🧼', 'medical', 0.1, 1, 'Pine-scented, half used. Hot water is optional; this is not.', uses=8)
item('tweezers', 'Tweezers', '🥢', 'medical', 0.02, 1, 'For splinters, glass and, with a steady hand, lead.', med='extract')
item('plaster', 'Sticking Plaster', '🩹', 'medical', 0.01, 30, 'For small things. Small things kill people now.', med='plaster')
item('burn_cream', 'Burn Cream', '🧴', 'medical', 0.08, 5, 'Cool, white, smells of hospital corridors.', med='burncream')
item('vitamins', 'Vitamins', '💊', 'medical', 0.08, 1, 'One a day. Makes up for the greens you are not eating.', med='vitamin', uses=20)
item('sewing_kit', 'Sewing Kit', '🧵', 'tool', 0.1, 1, 'Needles, thimble, six colours of thread. Mends clothes, and people at a pinch.', tools=['needle'], uses=12)
item('can_opener', 'Can Opener', '🥫', 'tool', 0.15, 1, 'Worth more than the television, the car and the house.', tools=['canopener'])
# ---- small comforts
item('bourbon', 'Bourbon', '🥃', 'drink', 0.75, 3, 'Copper Creek, six years old. Cleans a wound, dulls a pain, shortens a night.', thirst=4, mood=14, alcohol=0.3, med='disinfect', sips=6, empties='empty_bottle')
item('cigarettes', 'Cigarettes', '🚬', 'misc', 0.03, 1, 'They will kill you. There is a queue.', smoke=True, uses=14)
item('instant_coffee', 'Instant Coffee', '☕', 'material', 0.2, 1, 'A jar of brown granules and civilisation. Needs hot water.', uses=8)
item('coffee', 'Hot Coffee', '☕', 'drink', 0.35, 1, 'Black, too strong, perfect.', thirst=18, mood=14, caffeine=5, warm=0.4, spoilDays=1)
item('magazine', 'Magazine', '📰', 'book', 0.15, 5, 'Valley Outdoors, the autumn issue. Every advert is for something that no longer matters.', leisure=26)
item('novel', 'Paperback Novel', '📖', 'book', 0.25, 5, 'The spine is cracked where the last reader loved it best.', leisure=55)
item('playing_cards', 'Playing Cards', '🃏', 'misc', 0.1, 1, 'Fifty-one cards and a joker with "Q\u2660" written on it.', leisure=30, keep=True)
item('toilet_paper', 'Toilet Paper', '🧻', 'misc', 0.1, 10, 'People fought over this. Then they fought over other things.')
# ---- the larder
F = [
 ('rice', 'Rice', '🍚', 0.5, 10, 'A bag of long grain. Needs boiling.', 10, {'dry': True}),
 ('pasta', 'Pasta', '🍝', 0.5, 10, 'Dry spirals. Edible as they are in the sense that gravel is.', 10, {'dry': True}),
 ('oats', 'Rolled Oats', '🥣', 0.5, 10, 'With water they are breakfast. Without, they are horse food.', 16, {'thirst': -4}),
 ('cereal', 'Breakfast Cereal', '🥣', 0.35, 10, 'Honey Hoops! The cartoon bear on the box is still smiling.', 18, {'thirst': -6, 'mood': 4}),
 ('crackers', 'Crackers', '🍘', 0.2, 10, 'Dry, salted, uncrushed by some miracle.', 13, {'thirst': -8}),
 ('peanut_butter', 'Peanut Butter', '🥜', 0.4, 5, 'Crunchy. A spoon and this jar is a week.', 34, {'mood': 8}),
 ('canned_tuna', 'Canned Tuna', '🐟', 0.2, 10, 'In brine. The brine counts too.', 22, {'thirst': 2, 'can': True}),
 ('canned_peaches', 'Canned Peaches', '🍑', 0.5, 10, 'Halves in heavy syrup. The best thing left in the world.', 20, {'thirst': 12, 'mood': 14, 'can': True}),
 ('canned_corn', 'Canned Corn', '🌽', 0.45, 10, 'Sweet, bright yellow, already cooked.', 20, {'thirst': 5, 'can': True}),
 ('dog_food', 'Dog Food', '🐕', 0.5, 10, 'Chunks in jelly. The label says "with real beef". Somebody\'s dog had standards.', 28, {'mood': -14, 'can': True}),
 ('milk', 'Milk', '🥛', 0.6, 3, 'Good until the fridge stopped. Smell it first.', 8, {'thirst': 26, 'spoilDays': 2, 'cat': 'drink'}),
 ('cheese', 'Cheese', '🧀', 0.3, 5, 'Hard, yellow, sweating slightly. The rind can be cut off.', 24, {'spoilDays': 14, 'mood': 5}),
 ('sugar', 'Sugar', '🍚', 0.5, 5, 'Keeps for ever. So does anything you put in enough of it.', 8, {}),
 ('salt', 'Salt', '🧂', 0.3, 10, 'Preserves meat, melts ice, makes everything else food.', 0, {'cat': 'material'}),
 ('boiled_rice', 'Boiled Rice', '🍚', 0.6, 5, 'Plain, hot and filling.', 34, {'thirst': 6, 'spoilDays': 2, 'mood': 4}),
 ('pasta_dish', 'Pasta', '🍝', 0.6, 5, 'Tomatoes, salt, steam. A real plate of food.', 42, {'thirst': 8, 'spoilDays': 2, 'mood': 14}),
 ('porridge', 'Porridge', '🥣', 0.6, 5, 'Sticks to your ribs, and to the pan.', 30, {'thirst': 10, 'spoilDays': 1, 'mood': 6}),
]
for id, name, icon, w, st, desc, hunger, k in F:
    k = dict(k); cat = k.pop('cat', 'food')
    if hunger: k['hunger'] = hunger
    item(id, name, icon, cat, w, st, desc, **k)
for id in ('canned_beans', 'canned_soup'): items[id]['can'] = True
items['screwdriver'].setdefault('tools', ['screwdriver'])

# ---- what is in it: kcal, then grams of protein, carbohydrate, fat, and vitamins as a share of a day (0..1)
N = {
 'canned_beans': (620, 32, 95, 4, .15), 'canned_soup': (420, 14, 55, 14, .2), 'chips': (540, 6, 52, 34, .03), 'chocolate': (530, 7, 58, 30, .02),
 'apple': (95, 0, 25, 0, .25), 'bread': (600, 20, 115, 7, .05), 'raw_meat': (480, 52, 0, 30, .08), 'cooked_meat': (560, 60, 0, 34, .1),
 'mre': (1250, 45, 160, 48, .5), 'carrot': (45, 1, 10, 0, .4), 'potato': (160, 4, 36, 0, .15), 'baked_potato': (270, 7, 62, 1, .25), 'corn': (130, 5, 27, 2, .15),
 'raw_fish': (300, 48, 0, 11, .2), 'cooked_fish': (400, 54, 0, 16, .25), 'rotten_food': (90, 3, 10, 3, 0), 'soda': (150, 0, 39, 0, 0),
 'wheat': (60, 2, 13, 0, 0), 'flour': (300, 9, 64, 1, 0), 'tomato': (30, 1, 6, 0, .35), 'cabbage': (110, 6, 24, 0, .8), 'pumpkin': (190, 7, 45, 1, .9),
 'berries': (60, 1, 14, 0, .35), 'mushroom': (25, 3, 3, 0, .1), 'mushroom_odd': (20, 2, 3, 0, .05), 'egg': (75, 6, 0, 5, .08), 'bread_fresh': (680, 22, 130, 8, .08),
 'stew': (820, 52, 60, 38, .6), 'veg_soup': (360, 10, 66, 6, .9), 'omelette': (420, 28, 4, 32, .2), 'pumpkin_pie': (900, 14, 120, 40, .4),
 'mushroom_skewer': (120, 10, 9, 5, .2), 'jerky': (320, 50, 8, 9, .02), 'fish_stew': (640, 58, 42, 24, .6), 'berry_jam': (520, 1, 130, 0, .3), 'preserved_veg': (180, 7, 36, 1, .8),
 'herbal_tea': (8, 0, 2, 0, .15), 'rice': (300, 6, 66, 1, 0), 'pasta': (300, 10, 60, 1, 0), 'oats': (380, 13, 66, 7, .05), 'cereal': (390, 7, 84, 3, .45), 'crackers': (420, 8, 64, 14, 0),
 'peanut_butter': (1150, 48, 40, 96, .1), 'canned_tuna': (220, 48, 0, 3, .15), 'canned_peaches': (330, 2, 84, 0, .4), 'canned_corn': (300, 9, 62, 4, .25), 'dog_food': (460, 34, 24, 26, .2),
 'milk': (300, 16, 24, 16, .2), 'cheese': (620, 38, 2, 52, .1), 'sugar': (400, 0, 100, 0, 0), 'boiled_rice': (620, 13, 136, 2, .03), 'pasta_dish': (740, 24, 132, 12, .4), 'porridge': (480, 16, 82, 10, .1),
 'bourbon': (420, 0, 0, 0, 0), 'coffee': (6, 0, 1, 0, 0),
}
for id, n in N.items(): items[id]['nut'] = dict(zip(('kcal', 'prot', 'carb', 'fat', 'vit'), n))
for id in ('stew', 'veg_soup', 'fish_stew', 'pasta_dish', 'porridge', 'boiled_rice', 'herbal_tea', 'cooked_meat', 'baked_potato', 'omelette', 'cooked_fish'): items[id]['warm'] = 0.35

# ---- recipes
def recipe(id, out, inp, station, time, **k):
    for i, r in enumerate(recipes):
        if r['id'] == id: del recipes[i]; break
    recipes.append({'id': id, 'out': out, 'inp': inp, 'station': station, 'time': time, **k})
recipe('coffee', ['coffee', 1], {'water_bottle': 1, 'instant_coffee': 1}, 'campfire', 4, xp=['cooking', 1])
recipe('boiled_rice', ['boiled_rice', 1], {'rice': 1, 'water_bottle': 1}, 'campfire', 8, xp=['cooking', 3])
recipe('pasta_dish', ['pasta_dish', 1], {'pasta': 1, 'tomato': 2, 'water_bottle': 1}, 'campfire', 9, xp=['cooking', 6])
recipe('porridge', ['porridge', 1], {'oats': 1, 'water_bottle': 1}, 'campfire', 5, xp=['cooking', 2])
recipe('salt_meat', ['jerky', 3], {'raw_meat': 1, 'salt': 1}, 'hand', 8, xp=['cooking', 5])
recipe('rip_tshirt', ['rag', 2], {'tshirt': 1}, 'hand', 2)
recipe('rip_flannel', ['rag', 3], {'flannel_shirt': 1}, 'hand', 3)
recipe('knit_socks', ['wool_socks', 1], {'cloth': 1, 'rope': 1}, 'hand', 12, tools=['needle'])
recipe('sew_bandana', ['bandana', 2], {'rag': 2}, 'hand', 3)
recipe('boil_soap', ['soap', 1], {'charcoal': 2, 'raw_meat': 1, 'water_bottle': 1}, 'campfire', 14, xp=['cooking', 4])

for name, data in (('items', items), ('recipes', recipes)):
    json.dump(data, open(D + '/%s.json' % name, 'w'), ensure_ascii=False, separators=(',', ':'))
print(len(items), 'items', len(recipes), 'recipes')
