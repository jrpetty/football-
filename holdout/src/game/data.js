// Every static definition in the game: time, resources, skills, jobs, traits,
// items (quality, durability, mods), workstations and their recipes,
// expansions, city locations, containers, zombies, hordes and goals.
import { bossZombies } from './bossdata.js'

// ---------------------------------------------------------------- time
// One real second = 3 in-game minutes: an hour is 20 s, a day is 8 minutes.
export const GAME_MIN_PER_SEC = 3
export const DAY_MIN = 24 * 60
export const SEC_PER_HOUR = 60 / GAME_MIN_PER_SEC
export const SEC_PER_DAY = DAY_MIN / GAME_MIN_PER_SEC

// ---------------------------------------------------------------- resources
// cat: needs | materials | ammo | supplies | cash. capMul scales storage.
export const RES = {
  food: { name: 'Food', cat: 'needs', color: '#e0a54a', sell: 2, capMul: 1.6, desc: 'Canned goods and crops. Everyone eats about 2 a day.' },
  water: { name: 'Water', cat: 'needs', color: '#58a9dc', sell: 2, capMul: 1.4, desc: 'Clean drinking water. Everyone drinks about 2.4 a day.' },
  meds: { name: 'Medicine', cat: 'needs', color: '#e8606e', sell: 14, capMul: 0.5, desc: 'Treats wounds. Used for first aid kits and in the Infirmary.' },
  eggs: { name: 'Eggs', cat: 'needs', color: '#f0deb0', sell: 3, capMul: 0.6, desc: 'Fresh from the Chicken Coop. Eaten before the tinned food, and a camp eating fresh is a happier camp. They don\'t keep long, so the stores hold fewer.' },
  milk: { name: 'Goat Milk', short: 'Milk', cat: 'needs', color: '#f4f0e4', sell: 3, capMul: 0.6, desc: 'From the Goat Pen. Eaten before the tinned food, and it lifts morale. Doesn\'t keep long.' },
  wood: { name: 'Wood', cat: 'materials', color: '#b07a45', sell: 1, desc: 'Building and crafting. Comes from the Lumber Yard and furniture.' },
  scrap: { name: 'Scrap', cat: 'materials', color: '#9a8a76', sell: 1, desc: 'Junk metal. Smelted into metal at the Forge.' },
  metal: { name: 'Metal Bars', short: 'Bars', cat: 'materials', color: '#a3adb6', sell: 3, desc: 'Scrap smelted into bars at the Forge. Weapons, tools, and the plates and bolts everything else is built from.' },
  coal: { name: 'Coal', cat: 'materials', color: '#5a5654', sell: 2, desc: 'Charcoal from the kiln, or coal from sheds, rail cars and warehouses. Burns three times as long as wood: steam engines, steel, winter fires.' },
  cloth: { name: 'Cloth', cat: 'materials', color: '#cdb892', sell: 2, desc: 'Fabric for clothing, bandages and armor.' },
  wool: { name: 'Wool', cat: 'materials', color: '#e6dcc4', sell: 2, capMul: 0.8, desc: 'Sheared from the goats. Spun into cloth at the Tailor Station.' },
  parts: { name: 'Parts', cat: 'materials', color: '#e08a3c', sell: 8, capMul: 0.5, desc: 'Springs, gears and fittings. Made at the Workbench.' },
  electronics: { name: 'Electronics', cat: 'materials', color: '#6fd0c0', sell: 10, capMul: 0.4, desc: 'Circuit boards and wiring for radios, turrets and automation.' },
  chemicals: { name: 'Chemicals', cat: 'materials', color: '#b4d45a', sell: 6, capMul: 0.5, desc: 'Solvents and reagents. Found on runs, or refined from fuel and scrap at the Chemistry Lab.' },
  gunpowder: { name: 'Gunpowder', cat: 'materials', color: '#7a7a82', sell: 5, capMul: 0.6, desc: 'Made at the Chemistry Lab. The Ammo Press needs it.' },
  fuel: { name: 'Fuel', cat: 'materials', color: '#d2553f', sell: 5, desc: 'Runs the generator and the van. Distilled at the Biofuel Still.' },
  pammo: { name: 'Pistol Ammo', short: '9mm', cat: 'ammo', color: '#d8c24a', sell: 1, capMul: 3, desc: 'For pistols, revolvers and SMGs.' },
  rammo: { name: 'Rifle Ammo', short: '7.62', cat: 'ammo', color: '#e8a83a', sell: 2, capMul: 2, desc: 'For hunting and assault rifles.' },
  shells: { name: 'Shotgun Shells', short: '12ga', cat: 'ammo', color: '#d8743a', sell: 2, capMul: 1.5, desc: 'For shotguns.' },
  medkit: { name: 'First Aid Kit', cat: 'supplies', color: '#e8606e', sell: 30, capMul: 0.15, desc: 'Utility item: heals a survivor by half their health on a run.' },
  molotov: { name: 'Molotov', cat: 'supplies', color: '#ff8a3a', sell: 20, capMul: 0.15, desc: 'Utility item: sets an area ablaze for several seconds.' },
  pipebomb: { name: 'Pipe Bomb', cat: 'supplies', color: '#c8c8c8', sell: 45, capMul: 0.15, desc: 'Utility item: a loud blast that shreds everything close by.' },
  flare: { name: 'Flares', short: 'Flares', cat: 'supplies', color: '#ff7a5c', sell: 12, capMul: 0.12, desc: 'Fired over a horde at the wall: the dead under it are blinded, and easier to hit. Made at the Chemistry Lab.' },
  mortar: { name: 'Mortar Bombs', short: 'Bombs', cat: 'supplies', color: '#a8b070', sell: 40, capMul: 0.12, desc: 'Three to a strike, called down on a horde at the wall. Made at the Ammo Press (level 2).' },
  noisemaker: { name: 'Noise Maker', cat: 'supplies', color: '#58d0ff', sell: 25, capMul: 0.15, desc: 'Utility item: beeps for 15 s and lures nearby zombies to it.' },
  antiviral: { name: 'Antiviral', cat: 'supplies', color: '#8ae0c4', sell: 45, capMul: 0.15, desc: 'Cures an infection if it is given before the infection takes hold. Made at the Infirmary once researched.' },
  module: { name: 'Automation Module', cat: 'supplies', color: '#7ad0ff', sell: 90, capMul: 0.1, desc: 'Lets a station run on generator power with nobody assigned.' },
  // components: the factory's intermediate goods
  plates: { name: 'Metal Plates', short: 'Plates', cat: 'components', color: '#b8c4cc', sell: 6, capMul: 0.6, desc: 'Bars hammered or pressed flat: housings, walls, frames. By hand at the Workbench, by machine at the Fabricator.' },
  bolts: { name: 'Bolts & Screws', short: 'Bolts', cat: 'components', color: '#c8b07a', sell: 1, capMul: 2.5, desc: 'Fasteners cut from bars. Every frame and machine takes a fistful. By hand at the Workbench, by machine at the Fabricator.' },
  steel: { name: 'Steel', cat: 'components', color: '#8aa6bc', sell: 8, capMul: 0.5, desc: 'Bars hardened with coal at the Forge (level 2). Beams, motors, belts.' },
  beams: { name: 'Steel Beams', short: 'Beams', cat: 'components', color: '#7a92a8', sell: 24, capMul: 0.3, desc: 'Steel rolled and riveted into girders: towers, heavy walls, big machines, the mast. By hand at the Workbench (level 2), by machine at the Machine Shop.' },
  wiring: { name: 'Wiring', cat: 'components', color: '#d68a4a', sell: 5, capMul: 0.6, desc: 'Copper stripped from scrap and electronics and spooled at the Fabricator.' },
  rubber: { name: 'Rubber', cat: 'components', color: '#5a5a62', sell: 5, capMul: 0.5, desc: 'Cured from fuel and chemicals at the Chemistry Lab. Belts and seals.' },
  circuits: { name: 'Circuit Boards', short: 'Circuits', cat: 'components', color: '#5ac87a', sell: 18, capMul: 0.3, desc: 'Assembled at the Machine Shop. Turrets, radios and the Signal.' },
  motors: { name: 'Motors', cat: 'components', color: '#d0a456', sell: 30, capMul: 0.25, desc: 'Rewound electric motors from the Machine Shop. Fast belts, heavy machines, the Signal.' },
  // the Signal: parts for the broadcast mast
  coils: { name: 'Transmitter Coils', short: 'Coils', cat: 'project', color: '#e07a50', sell: 45, capMul: 0.2, desc: 'Hand-wound coils for the broadcast mast. Machine Shop, level 2.' },
  cells: { name: 'Power Cells', short: 'Cells', cat: 'project', color: '#6ad8c8', sell: 40, capMul: 0.2, desc: 'Sealed batteries from the Chemistry Lab (level 3). They store power and feed the mast.' },
  amps: { name: 'Signal Amplifiers', short: 'Amplifiers', cat: 'project', color: '#ecc65e', sell: 120, capMul: 0.1, desc: 'The heart of the broadcast. Machine Shop, level 3.' },
  // research
  schematic: { name: 'Schematics', cat: 'research', color: '#8ab4ec', sell: 25, capMul: 0.1, desc: 'Plans and manuals found on runs. Study them at the Research Desk for alternate recipes.' },
  specimen: { name: 'Specimens', cat: 'research', color: '#b6d65a', sell: 20, capMul: 0.1, desc: 'Tissue from special infected. Research turns them into antivirals and more.' },
  core: { name: 'Power Cores', short: 'Cores', cat: 'research', color: '#ff9ad4', sell: 150, capMul: 0.05, desc: 'Rare military power regulators. Each one overclocks an automated station by 50%.' },
  // vehicle parts: stripped from abandoned cars on runs
  carBattery: { name: 'Car Battery', short: 'Battery', cat: 'vehicle', color: '#c8302a', sell: 18, capMul: 0.04, desc: 'A twelve-volt battery that still holds a charge. Pulled from cars and garages. Gets a dead vehicle started.' },
  tyres: { name: 'Tyres', cat: 'vehicle', color: '#5a5a5e', sell: 6, capMul: 0.08, desc: 'Tyres with some tread left, pulled off wrecks. Vans, cars and bicycles need them.' },
  cash: { name: 'Cash', cat: 'cash', color: '#86c67a', sell: 1, desc: 'Trade currency for the black market.' },
}
export const RES_KEYS = Object.keys(RES)
export const STOCK_KEYS = RES_KEYS.filter((k) => k !== 'cash')
export const AMMO_KEYS = ['pammo', 'rammo', 'shells']
export const UTILITIES = ['medkit', 'molotov', 'pipebomb', 'noisemaker']
export const TOP_BAR = ['food', 'water', 'meds', 'wood', 'scrap', 'metal', 'parts', 'fuel', 'cash']

// ---------------------------------------------------------------- travel
// Getting to a run and back. Every survivor who goes carries provisions for
// the trip, more the further it is: per person a round trip costs
// a + b·km + c·km² food (km along the roads, one way) and 1.2× that in
// water, times the vehicle's share. Vehicles burn fuel per km driven
// (there and back) and wear down; on foot is slow and nothing gets stashed.
export const TRAVEL = { a: 0.3, b: 2, c: 8, water: 1.2 }
export const VEHICLES = {
  foot: { name: 'On foot', prov: 1, fuelKm: 0, speed: 1 / 3, stash: 0, desc: 'Slow, and everything has to be carried home. Long walks eat food and water.' },
  bikes: { name: 'Bicycles', prov: 0.6, fuelKm: 0, speed: 0.6, stash: 0, wear: 0.4, desc: 'Twice as fast as walking and lighter on provisions. Still nowhere to stash loot.' },
  car: { name: 'Car', prov: 0.3, fuelKm: 0.9, speed: 1, stash: 90, wear: 1, desc: 'Four seats and a boot for about 90 units of loot. Light on fuel.' },
  van: { name: 'The Van', prov: 0.25, fuelKm: 1.4, speed: 1, stash: Infinity, wear: 1, desc: 'The camp\'s old van: room for everything you can carry out of a building.' },
  truck: { name: 'Armoured Truck', prov: 0.25, fuelKm: 2.2, speed: 0.85, stash: Infinity, wear: 0.6, armor: 40, desc: 'Plated, slow and thirsty. The dead take longer to gather around it (+40 s before the horde).' },
}
// What getting the van running again takes, and the cost of mending any
// vehicle per point of lost condition.
export const VAN_REPAIR = { carBattery: 1, tyres: 4, parts: 12, bolts: 40, fuel: 10 }
export const VEHICLE_FIX = { parts: 0.12, bolts: 0.5 }

// ---------------------------------------------------------------- upkeep
// Everything wears out. Per survivor a day: clothes, bedding and bandages,
// and a little medicine for coughs and cuts. Per station level a day: scrap
// for patching; from level 2, bolts; machines and power plants also eat
// spare parts. Paid a little at a time from storage.
export const UPKEEP = {
  person: { cloth: 0.15, meds: 0.02 },
  station: { scrap: 0.15 },
  upgraded: { bolts: 0.35 },
  machine: { parts: 0.06 },
  slow: 0.85, // work speed while the camp is in disrepair
}

// ---------------------------------------------------------------- seasons
// A year is four seasons of six days. Weather weights, farm and collector
// output, thirst, and in winter the wood (or fuel) burned to keep warm.
export const SEASON_DAYS = 6
export const SEASONS = [
  { id: 'spring', name: 'Spring', farm: 1.0, collector: 1.25, water: 1.0, heat: 0, color: '#9ad07a', weather: { clear: 36, hazy: 14, overcast: 18, rain: 26, fog: 6 }, desc: 'Rain and new growth. The collectors fill fast.' },
  { id: 'summer', name: 'Summer', farm: 1.15, collector: 0.7, water: 1.3, heat: 0, color: '#f0c050', weather: { clear: 60, hazy: 22, overcast: 8, rain: 8, fog: 2 }, desc: 'Long hot days: everyone drinks 30% more, and the farms do well.' },
  { id: 'autumn', name: 'Autumn', farm: 1.4, collector: 1.0, water: 1.0, heat: 0, color: '#e08a40', weather: { clear: 34, hazy: 16, overcast: 20, rain: 16, fog: 14 }, desc: 'Harvest: the farms yield 40% more. Fog rolls in more often.' },
  { id: 'winter', name: 'Winter', farm: 0.45, collector: 0.55, water: 1.0, heat: 0.8, color: '#a8d0f0', weather: { clear: 30, hazy: 12, overcast: 26, snow: 26, fog: 6 }, desc: 'Snow. The farms barely grow and the collectors freeze. Everyone needs heat: the camp burns wood (or fuel) through the day.' },
]

// ---------------------------------------------------------------- skills
export const SKILLS = {
  melee: { name: 'Melee', short: 'MEL', desc: 'Hand-to-hand damage and swing speed.' },
  ranged: { name: 'Ranged', short: 'RNG', desc: 'Firearm accuracy, damage and range.' },
  scavenge: { name: 'Scavenging', short: 'SCV', desc: 'Search speed, finds and carrying capacity on runs.' },
  build: { name: 'Building', short: 'BLD', desc: 'Construction, expansions, Lumber Yard, Scrap Yard, dismantling.' },
  craft: { name: 'Crafting', short: 'CRF', desc: 'All crafting benches: speed and the quality of what gets made.' },
  survival: { name: 'Survival', short: 'SRV', desc: 'Farming, water, cooking.' },
  medic: { name: 'Medicine', short: 'MED', desc: 'Infirmary healing, first aid, reviving the downed.' },
  tech: { name: 'Engineering', short: 'ENG', desc: 'Forge, Generator, Still, Chemistry Lab, Electronics Bench, Radio.' },
}
export const SKILL_KEYS = Object.keys(SKILLS)
export const SKILL_MAX = 15
// Careers: reaching level 5, 10 and 15 in a skill offers a choice of two
// perks. fx keys add up with occupation and trait effects; `station` gives a
// work bonus at those stations.
export const PERK_LEVELS = [5, 10, 15]
export const PERKS = {
  melee: [
    [{ id: 'brawler', name: 'Brawler', desc: '+15% melee damage.', fx: { meleeDmg: 0.15 } }, { id: 'thickSkin', name: 'Thick Skin', desc: '+20 health.', fx: { hp: 20 } }],
    [{ id: 'executioner', name: 'Executioner', desc: 'Axes hit 30% harder.', fx: { axeDmg: 0.3 } }, { id: 'nimble', name: 'Nimble', desc: 'Moves 8% faster.', fx: { speed: 0.08 } }],
    [{ id: 'butcher', name: 'Butcher', desc: '+25% melee damage.', fx: { meleeDmg: 0.25 } }, { id: 'juggernaut', name: 'Juggernaut', desc: '+40 health.', fx: { hp: 40 } }],
  ],
  ranged: [
    [{ id: 'steadyAim', name: 'Steady Aim', desc: '+6% accuracy.', fx: { acc: 0.06 } }, { id: 'gunslinger', name: 'Gunslinger', desc: '+15% damage with pistols.', fx: { pistolDmg: 0.15 } }],
    [{ id: 'rifleman', name: 'Rifleman', desc: '+20% damage with rifles.', fx: { rifleDmg: 0.2 } }, { id: 'quietShooter', name: 'Quiet Shooter', desc: 'Makes 25% less noise.', fx: { noise: -0.25 } }],
    [{ id: 'deadeye', name: 'Deadeye', desc: '+10% accuracy.', fx: { acc: 0.1 } }, { id: 'gunNut', name: 'Gun Nut', desc: '+15% damage with every firearm.', fx: { gunDmg: 0.15 } }],
  ],
  scavenge: [
    [{ id: 'packMule', name: 'Pack Mule', desc: 'Carries 12 more.', fx: { carry: 12 } }, { id: 'keenEye', name: 'Keen Eye', desc: 'Finds 10% more.', fx: { loot: 0.1 } }],
    [{ id: 'quickHands', name: 'Quick Hands', desc: 'Searches 20% faster.', fx: { search: 0.2 } }, { id: 'pathfinder', name: 'Pathfinder', desc: 'Sees 3 m further and spots traps sooner.', fx: { sight: 3, trapSpot: 2 } }],
    [{ id: 'hoarder', name: 'Hoarder', desc: 'Carries 25 more.', fx: { carry: 25 } }, { id: 'treasureHunter', name: 'Treasure Hunter', desc: 'Finds 20% more.', fx: { loot: 0.2 } }],
  ],
  build: [
    [{ id: 'handyman', name: 'Handyman', desc: 'Builds 25% faster when free.', fx: { construct: 0.25 } }, { id: 'wrecker', name: 'Wrecker', desc: 'Breaks furniture down 25% faster.', fx: { dismantle: 0.25 } }],
    [{ id: 'sawyer', name: 'Sawyer', desc: '+30% at the Lumber Yard and Scrap Yard.', fx: { station: { lumber: 0.3, scrapyard: 0.3 } } }, { id: 'sturdy', name: 'Sturdy', desc: '+20 health.', fx: { hp: 20 } }],
    [{ id: 'architect', name: 'Architect', desc: 'Builds 50% faster when free.', fx: { construct: 0.5 } }, { id: 'demolisher', name: 'Demolisher', desc: 'Breaks furniture down 50% faster.', fx: { dismantle: 0.5 } }],
  ],
  craft: [
    [{ id: 'tinkerer', name: 'Tinkerer', desc: 'Works 10% faster at every station.', fx: { work: 0.1 } }, { id: 'fineHands', name: 'Fine Hands', desc: 'Better odds of fine and masterwork items.', fx: { craftQ: 1 } }],
    [{ id: 'lineWorker', name: 'Line Worker', desc: '+30% at the Fabricator and Ammo Press.', fx: { station: { fabricator: 0.3, ammo: 0.3 } } }, { id: 'artisan', name: 'Artisan', desc: 'Even better odds of fine and masterwork items.', fx: { craftQ: 1 } }],
    [{ id: 'assemblyLine', name: 'Assembly Line', desc: 'Works 20% faster at every station.', fx: { work: 0.2 } }, { id: 'masterSmith', name: 'Master Smith', desc: 'The best odds of masterwork items.', fx: { craftQ: 2 } }],
  ],
  survival: [
    [{ id: 'greenThumb', name: 'Green Thumb', desc: '+30% at the Farm Plot.', fx: { station: { farm: 0.3 } } }, { id: 'hardy', name: 'Hardy', desc: '15% less likely to be infected.', fx: { resist: 0.15 } }],
    [{ id: 'campCook', name: 'Camp Cook', desc: '+40% at the Cookhouse.', fx: { station: { kitchen: 0.4 } } }, { id: 'ironGut', name: 'Iron Gut', desc: '25% less likely to be infected.', fx: { resist: 0.25 } }],
    [{ id: 'homesteader', name: 'Homesteader', desc: '+40% at the Farm, Water Filter and Still.', fx: { station: { farm: 0.4, filter: 0.4, still: 0.4 } } }, { id: 'immune', name: 'Resistant', desc: 'Half as likely to be infected.', fx: { resist: 0.5 } }],
  ],
  medic: [
    [{ id: 'triage', name: 'Triage', desc: 'Heals 30% faster at the Infirmary.', fx: { heal: 0.3 } }, { id: 'quickRevive', name: 'Quick Revive', desc: 'Gets the downed up 30% faster.', fx: { reviveFast: 0.3 } }],
    [{ id: 'surgeon', name: 'Surgeon', desc: 'Heals 50% faster at the Infirmary.', fx: { heal: 0.5 } }, { id: 'calm', name: 'Calm Presence', desc: 'Squadmates nearby slowly regain health.', fx: { aura: 0.8 } }],
    [{ id: 'chiefMedic', name: 'Chief Medic', desc: 'Heals 80% faster at the Infirmary.', fx: { heal: 0.8 } }, { id: 'guardian', name: 'Guardian Angel', desc: 'Revives 50% faster and heals the squad nearby.', fx: { reviveFast: 0.5, aura: 0.6 } }],
  ],
  tech: [
    [{ id: 'mechanic2', name: 'Grease Monkey', desc: '+30% at the Generator and Forge.', fx: { station: { generator: 0.3, forge: 0.3 } } }, { id: 'wireman', name: 'Wireman', desc: '+30% at the Machine Shop and Electronics Bench.', fx: { station: { assembler: 0.3, electronics: 0.3 } } }],
    [{ id: 'chemist', name: 'Chemist', desc: '+30% at the Chemistry Lab and Still.', fx: { station: { chemlab: 0.3, still: 0.3 } } }, { id: 'scientist', name: 'Scientist', desc: '+40% at the Research Desk.', fx: { station: { research: 0.4 } } }],
    [{ id: 'chiefEngineer', name: 'Chief Engineer', desc: 'Works 20% faster at every station.', fx: { work: 0.2 } }, { id: 'genius', name: 'Genius', desc: '+60% at the Research Desk and learns 10% faster.', fx: { station: { research: 0.6 }, xp: 0.1 } }],
  ],
}
export const xpForLevel = (lvl) => Math.round(30 * Math.pow(lvl, 1.55))

// ---------------------------------------------------------------- occupations
export const OCCUPATIONS = {
  doctor: { name: 'Doctor', skills: { medic: 5, craft: 1 }, perk: 'Heals twice as fast at the Infirmary and revives the downed in half the time.', fx: { healMult: 2, reviveMult: 0.5 }, stations: ['infirmary'] },
  nurse: { name: 'Nurse', skills: { medic: 4, survival: 1 }, perk: 'Squadmates within 4 m on a run slowly regain health.', fx: { aura: 1.2 }, stations: ['infirmary'] },
  paramedic: { name: 'Paramedic', skills: { medic: 3, scavenge: 1, melee: 1 }, perk: 'Moves 12% faster and revives the downed 30% faster.', fx: { speed: 0.12, reviveMult: 0.7 }, stations: ['infirmary'] },
  police: { name: 'Police Officer', skills: { ranged: 4, melee: 2 }, perk: '+20% damage with pistols and revolvers. Hears 3 m further.', fx: { pistolDmg: 0.2, hearing: 3 } },
  soldier: { name: 'Soldier', skills: { ranged: 5, melee: 2 }, perk: '+20% damage with every firearm and +15 health.', fx: { gunDmg: 0.2, hp: 15 } },
  firefighter: { name: 'Firefighter', skills: { melee: 3, build: 2 }, perk: '+30 health, dismantles 35% faster, axes hit 20% harder, immune to fire.', fx: { hp: 30, dismantle: 0.35, axeDmg: 0.2, fireproof: 1 } },
  farmer: { name: 'Farmer', skills: { survival: 5, build: 1 }, perk: 'Farm Plots produce 50% more when they work there.', fx: { station: { farm: 0.5 } }, stations: ['farm'] },
  chef: { name: 'Chef', skills: { survival: 3, craft: 1 }, perk: 'In the Cookhouse, stretches food 60% further than a regular cook and lifts morale.', fx: { station: { kitchen: 0.6 } }, stations: ['kitchen'] },
  carpenter: { name: 'Carpenter', skills: { build: 4, craft: 2 }, perk: 'Lumber Yard +50%. Construction and expansions 40% faster. Better wooden weapons.', fx: { station: { lumber: 0.5, workbench: 0.2 }, construct: 0.4 }, stations: ['lumber', 'workbench'] },
  mechanic: { name: 'Mechanic', skills: { craft: 3, tech: 3 }, perk: 'Scrap Yard, Forge and Weapons Station +40%. Strips cars for extra parts.', fx: { station: { scrapyard: 0.4, forge: 0.4, weapons: 0.4 }, carParts: 1, quality: { weapons: 1 } }, stations: ['scrapyard', 'forge', 'weapons'] },
  electrician: { name: 'Electrician', skills: { tech: 5 }, perk: 'Operating a Generator adds 50% power. Electronics Bench +40%.', fx: { station: { generator: 0.5, electronics: 0.4 } }, stations: ['generator', 'electronics'] },
  engineer: { name: 'Engineer', skills: { tech: 4, build: 2 }, perk: 'Still, Chemistry Lab, Ammo Press and Radio +40%. Upgrades cost 15% less.', fx: { station: { still: 0.4, chemlab: 0.4, ammo: 0.4, radio: 0.4 }, discount: 0.15 }, stations: ['chemlab', 'still', 'ammo'] },
  tailor: { name: 'Tailor', skills: { craft: 4, survival: 1 }, perk: 'Tailor Station +60%, and much likelier to make Fine and Masterwork armor.', fx: { station: { tailor: 0.6 }, quality: { tailor: 2 } }, stations: ['tailor'] },
  gunsmith: { name: 'Gunsmith', skills: { craft: 5, ranged: 1 }, perk: 'Weapons Station and Ammo Press +50%, and much likelier to make Fine and Masterwork guns.', fx: { station: { weapons: 0.5, ammo: 0.5 }, quality: { weapons: 2 } }, stations: ['weapons', 'ammo'] },
  hunter: { name: 'Hunter', skills: { ranged: 3, survival: 2, scavenge: 1 }, perk: 'Rifles and crossbows deal 25% more damage, makes less noise and sees 3 m further.', fx: { rifleDmg: 0.25, noise: -0.3, sight: 3 } },
  athlete: { name: 'Athlete', skills: { melee: 2, scavenge: 2 }, perk: 'Moves 20% faster and carries more.', fx: { speed: 0.2, carry: 10 } },
  student: { name: 'Student', skills: { scavenge: 1, craft: 1 }, perk: 'Learns every skill 50% faster.', fx: { xp: 0.5 } },
  teacher: { name: 'Teacher', skills: { survival: 1, medic: 1 }, perk: 'At the Training Yard, everyone training learns 40% faster.', fx: { teach: 0.4 }, stations: ['training'] },
  plumber: { name: 'Plumber', skills: { survival: 2, tech: 2 }, perk: 'Water Filter +50%.', fx: { station: { filter: 0.5 } }, stations: ['filter'] },
  builder: { name: 'Construction Worker', skills: { build: 5, melee: 1 }, perk: 'Scrap Yard +30%. Construction and expansions 30% faster.', fx: { station: { scrapyard: 0.3 }, construct: 0.3 }, stations: ['scrapyard', 'lumber'] },
  clerk: { name: 'Store Clerk', skills: { scavenge: 3 }, perk: 'While in camp, the black market pays 12% more and charges 8% less.', fx: { market: 0.12 } },
  excon: { name: 'Ex-Con', skills: { scavenge: 3, melee: 2 }, perk: 'Picks locks without lockpicks and hears trouble coming from 4 m further.', fx: { picklock: 1, hearing: 4 } },
  drifter: { name: 'Drifter', skills: { scavenge: 2, survival: 2, melee: 1 }, perk: 'Finds 15% more loot on runs, carries more and hears 3 m further.', fx: { loot: 0.15, carry: 8, hearing: 3 } },
  scout: { name: 'Scout', skills: { scavenge: 2, ranged: 2, survival: 1 }, perk: 'Wall sense: sees movement through one wall within 6 m. Spots traps from 7 m and sees 2 m further.', fx: { sight: 2, wallSense: 6, trapSpot: 7 } },
  guard: { name: 'Security Guard', skills: { melee: 3, ranged: 2 }, perk: 'On a Watchtower, deals 30% more damage. Trained eyes: sees 2 m further.', fx: { station: { watchtower: 0.3 }, sight: 2 }, stations: ['watchtower'] },
}
export const OCC_KEYS = Object.keys(OCCUPATIONS)

export const TRAITS = {
  tough: { name: 'Tough', good: true, desc: '+15 health.', fx: { hp: 15 } },
  quick: { name: 'Quick', good: true, desc: 'Moves 10% faster.', fx: { speed: 0.1 } },
  sharpshooter: { name: 'Sharpshooter', good: true, desc: '+12% firearm accuracy.', fx: { acc: 0.12 } },
  brawler: { name: 'Brawler', good: true, desc: '+20% melee damage.', fx: { meleeDmg: 0.2 } },
  quiet: { name: 'Quiet', good: true, desc: 'Searching and dismantling make half the noise.', fx: { noise: -0.5 } },
  packrat: { name: 'Packrat', good: true, desc: 'Finds 15% more loot and carries 8 more.', fx: { loot: 0.15, carry: 8 } },
  learner: { name: 'Quick Learner', good: true, desc: 'Learns skills 25% faster.', fx: { xp: 0.25 } },
  hardworker: { name: 'Hard Worker', good: true, desc: 'Works 15% faster at every station.', fx: { work: 0.15 } },
  steady: { name: 'Steady Hands', good: true, desc: 'Crafts better quality items.', fx: { qualityAll: 1 } },
  glutton: { name: 'Glutton', good: false, desc: 'Eats 50% more.', fx: { eat: 0.5 } },
  clumsy: { name: 'Clumsy', good: false, desc: 'Makes 50% more noise.', fx: { noise: 0.5 } },
  frail: { name: 'Frail', good: false, desc: '-15 health.', fx: { hp: -15 } },
  lazy: { name: 'Lazy', good: false, desc: 'Works 15% slower.', fx: { work: -0.15 } },
  coward: { name: 'Coward', good: false, desc: '-15% damage.', fx: { dmg: -0.15 } },
  eagle: { name: 'Eagle-Eyed', good: true, desc: 'Sees 4 m further on runs.', fx: { sight: 4 }, excl: ['nearsighted'] },
  keenEars: { name: 'Keen Hearing', good: true, desc: 'Hears zombies moving 7 m further away, even through walls.', fx: { hearing: 7 }, excl: ['hardHearing'] },
  catEyes: { name: "Cat's Eyes", good: true, desc: 'Sees much better in the dark.', fx: { nightSight: 0.35 }, excl: ['nightBlind'] },
  sixthSense: { name: 'Sixth Sense', good: true, rare: true, desc: 'Feels movement through one wall within 4 m.', fx: { wallSense: 4 } },
  nearsighted: { name: 'Nearsighted', good: false, desc: 'Sees 5 m less far. Everything past arm\'s length is a blur.', fx: { sight: -5 }, excl: ['eagle'] },
  hardHearing: { name: 'Hard of Hearing', good: false, desc: 'Hears 7 m less far.', fx: { hearing: -7 }, excl: ['keenEars'] },
  nightBlind: { name: 'Night-Blind', good: false, desc: 'Nearly blind after dark.', fx: { nightSight: -0.3 }, excl: ['catEyes'] },
}
export const TRAIT_KEYS = Object.keys(TRAITS)

export const FIRST_NAMES = ['Mara', 'Jonah', 'Priya', 'Dev', 'Tomas', 'Ines', 'Callum', 'Rosa', 'Eli', 'Nadia', 'Owen', 'Hana', 'Marcus', 'Leah', 'Sami', 'Grace', 'Theo', 'Ada', 'Felix', 'Zara', 'Reuben', 'Maya', 'Isaac', 'Lena', 'Ruben', 'Tess', 'Kofi', 'Ivy', 'Luca', 'Nell', 'Arjun', 'June', 'Silas', 'Wren', 'Omar', 'Faye', 'Dmitri', 'Cleo', 'Hugo', 'Esme', 'Bram', 'Kira', 'Declan', 'Yara', 'Otto', 'Mina', 'Rafe', 'Lottie', 'Idris', 'Pia', 'Gus', 'Freya', 'Wes', 'Anya', 'Cal', 'Suki', 'Nico', 'Bea', 'Jude', 'Tove']
export const FEMALE_NAMES = new Set(['Mara', 'Priya', 'Ines', 'Rosa', 'Nadia', 'Hana', 'Leah', 'Grace', 'Ada', 'Zara', 'Maya', 'Lena', 'Tess', 'Ivy', 'Nell', 'June', 'Wren', 'Faye', 'Cleo', 'Esme', 'Kira', 'Yara', 'Mina', 'Lottie', 'Pia', 'Freya', 'Anya', 'Suki', 'Bea', 'Tove'])
export const LAST_NAMES = ['Hale', 'Okafor', 'Reyes', 'Brandt', 'Novak', 'Castillo', 'Whitlock', 'Mensah', 'Kowalski', 'Ferreira', 'Doyle', 'Tanaka', 'Rahman', 'Lindqvist', 'Moreau', 'Achebe', 'Vance', 'Quinn', 'Petrov', 'Salazar', 'Harrow', 'Nakamura', 'Byrne', 'Adeyemi', 'Holt', 'Varga', 'Pryce', 'Lund', 'Marsh', 'Orlov', 'Keane', 'Sato', 'Ibarra', 'Crane', 'Mbeki', 'Foss', 'Laine', 'Duarte', 'Wilde', 'Park']

// ---------------------------------------------------------------- items
export const RARITY = {
  common: { name: 'Common', color: '#b8bcb5', rank: 0 },
  uncommon: { name: 'Uncommon', color: '#7cc36a', rank: 1 },
  rare: { name: 'Rare', color: '#58a6e8', rank: 2 },
  epic: { name: 'Epic', color: '#b57ae8', rank: 3 },
  // one of a kind: only ever found by staying late on a run
  legendary: { name: 'Legendary', color: '#ffb52e', rank: 4 },
}
// Crafted and looted items roll a quality tier.
export const QUALITY = [
  { id: 'crude', name: 'Crude', mult: 0.85, dur: 0.7, value: 0.6, color: '#a08a72' },
  { id: 'standard', name: 'Standard', mult: 1, dur: 1, value: 1, color: '#c8c4b8' },
  { id: 'fine', name: 'Fine', mult: 1.15, dur: 1.3, value: 1.7, color: '#7cc8ff' },
  { id: 'master', name: 'Masterwork', mult: 1.3, dur: 1.7, value: 2.8, color: '#f2b84a' },
]

// dur = how many uses (hits, shots, or hits taken) from 100% to broken.
// repair = bench that fixes it. mods = which mod family fits.
export const ITEMS = {
  fists: { name: 'Fists', slot: 'weapon', kind: 'melee', rarity: 'common', dmg: 7, range: 1.3, rate: 0.75, noise: 1, dur: 0, value: 0 },
  crowbar: { name: 'Crowbar', slot: 'weapon', kind: 'melee', rarity: 'common', dmg: 13, range: 1.5, rate: 0.85, noise: 2, dur: 400, value: 40, repair: 'workbench', mods: 'melee', pry: 1, desc: 'Pries locked containers open faster when smashing.' },
  bat: { name: 'Baseball Bat', slot: 'weapon', kind: 'melee', rarity: 'common', dmg: 14, range: 1.6, rate: 0.9, noise: 2, dur: 260, value: 35, repair: 'workbench', mods: 'melee' },
  pan: { name: 'Frying Pan', slot: 'weapon', kind: 'melee', rarity: 'common', dmg: 12, range: 1.35, rate: 0.8, noise: 4, dur: 600, value: 20, repair: 'workbench', mods: 'melee', knock: 0.35, desc: 'Cast iron off a kitchen stove. It rings like a church bell and it never breaks.' },
  pipe: { name: 'Lead Pipe', slot: 'weapon', kind: 'melee', rarity: 'common', dmg: 15, range: 1.5, rate: 0.95, noise: 2, dur: 420, value: 35, repair: 'workbench', mods: 'melee' },
  nailbat: { name: 'Nail Bat', slot: 'weapon', kind: 'melee', rarity: 'uncommon', dmg: 19, range: 1.6, rate: 0.9, noise: 2, dur: 220, value: 70, repair: 'workbench', mods: 'melee' },
  spear: { name: 'Spear', slot: 'weapon', kind: 'melee', rarity: 'uncommon', dmg: 21, range: 2.3, rate: 1.0, noise: 1, dur: 220, value: 80, repair: 'workbench', mods: 'melee', desc: 'Long reach: hits before they can.' },
  machete: { name: 'Machete', slot: 'weapon', kind: 'melee', rarity: 'uncommon', dmg: 23, range: 1.5, rate: 0.72, noise: 1, dur: 300, value: 120, repair: 'workbench', mods: 'melee' },
  axe: { name: 'Fire Axe', slot: 'weapon', kind: 'melee', rarity: 'rare', dmg: 36, range: 1.7, rate: 1.15, noise: 2, dur: 360, value: 250, repair: 'workbench', mods: 'melee', axe: true },
  sledge: { name: 'Sledgehammer', slot: 'weapon', kind: 'melee', rarity: 'rare', dmg: 50, range: 1.7, rate: 1.55, noise: 3, dur: 500, value: 280, repair: 'workbench', mods: 'melee', knock: 1, desc: 'Knocks zombies off their feet.' },
  katana: { name: 'Katana', slot: 'weapon', kind: 'melee', rarity: 'epic', dmg: 40, range: 1.8, rate: 0.68, noise: 1, dur: 320, value: 700, repair: 'workbench', mods: 'melee' },
  pistol: { name: '9mm Pistol', slot: 'weapon', kind: 'gun', mag: 12, reload: 1.6, rarity: 'common', dmg: 17, range: 9, rate: 0.5, noise: 11, ammo: 'pammo', dur: 600, value: 100, repair: 'weapons', mods: 'gun', pistol: true },
  revolver: { name: 'Revolver', slot: 'weapon', kind: 'gun', mag: 6, perShell: 0.42, rarity: 'uncommon', dmg: 32, range: 10, rate: 0.9, noise: 13, ammo: 'pammo', dur: 800, value: 200, repair: 'weapons', mods: 'gun', pistol: true },
  smg: { name: 'SMG', slot: 'weapon', kind: 'gun', mag: 30, reload: 2.1, rarity: 'rare', dmg: 11, range: 8, rate: 0.12, noise: 12, ammo: 'pammo', dur: 500, value: 480, repair: 'weapons', mods: 'gun' },
  shotgun: { name: 'Pump Shotgun', slot: 'weapon', kind: 'gun', mag: 6, perShell: 0.5, rarity: 'uncommon', dmg: 50, range: 6, rate: 1.15, noise: 16, ammo: 'shells', dur: 500, value: 290, repair: 'weapons', mods: 'gun', falloff: true, pellets: true },
  crossbow: { name: 'Crossbow', slot: 'weapon', kind: 'gun', mag: 1, reload: 1.5, rarity: 'rare', dmg: 55, range: 11, rate: 1.7, noise: 1, ammo: null, dur: 300, value: 380, repair: 'weapons', mods: 'gun', rifle: true, desc: 'Silent. Bolts are recovered, so it needs no ammo.' },
  rifle: { name: 'Hunting Rifle', slot: 'weapon', kind: 'gun', mag: 5, perShell: 0.55, rarity: 'rare', dmg: 64, range: 15, rate: 1.5, noise: 16, ammo: 'rammo', dur: 700, value: 460, repair: 'weapons', mods: 'gun', rifle: true },
  ar: { name: 'Assault Rifle', slot: 'weapon', kind: 'gun', mag: 30, reload: 2.4, rarity: 'epic', dmg: 22, range: 12, rate: 0.15, noise: 15, ammo: 'rammo', dur: 600, value: 950, repair: 'weapons', mods: 'gun' },

  // One of a kind (world/named.js has what they do): never made, bought,
  // sold or stripped, and they never wear out. cell: what the magazine holds.
  daybreak: { name: 'Daybreak', slot: 'weapon', kind: 'gun', named: true, rarity: 'legendary', mag: 8, reload: 2.6, cell: 'charges', dmg: 62, range: 14, rate: 0.95, noise: 8, ammo: null, dur: 0, value: 6000, power: 'A burning beam that goes through every one of them in line. Needs no ammo: wind the crank and it is charged again.', lore: 'A theatre lighting man built it the winter the power went. He wanted one more sunrise on demand.' },
  lastcall: { name: 'Last Call', slot: 'weapon', kind: 'gun', named: true, rarity: 'legendary', mag: 4, reload: 2.4, cell: 'blasts', dmg: 46, range: 8, rate: 1.5, noise: 26, ammo: null, dur: 0, value: 6000, power: 'A wall of sound that throws back everything in front and leaves it on the floor. Needs no ammo. The whole street hears it.', lore: 'It hung over the platform at the bus station. It still says the last one is leaving, only louder.' },
  thirdeye: { name: 'Third Eye', slot: 'weapon', kind: 'gun', named: true, rarity: 'legendary', mag: 6, reload: 2.2, dmg: 118, range: 19, rate: 1.35, noise: 7, ammo: 'rammo', dur: 0, value: 6000, rifle: true, power: 'Each shot shows you every one of them nearby, through walls and dark. Whoever it hits is marked: everyone hurts them half as much again.', lore: 'Three lenses, one from each of the brothers who carried it. None of them ever missed a door.' },
  oldflame: { name: 'Old Flame', slot: 'weapon', kind: 'gun', named: true, rarity: 'legendary', mag: 2, reload: 1.7, dmg: 88, range: 7, rate: 0.7, noise: 16, ammo: 'shells', dur: 0, value: 6000, power: 'Both barrels breathe fire: it sets everything in front of it alight.', lore: 'She said she would burn the whole town down for him. The scorch marks say she got a good way through it.' },

  jacket: { name: 'Leather Jacket', slot: 'armor', rarity: 'common', hp: 15, dr: 0.08, dur: 120, value: 60, repair: 'tailor', mods: 'armor', look: 'jacket' },
  padded: { name: 'Padded Jacket', slot: 'armor', rarity: 'common', hp: 22, dr: 0.06, speed: -0.02, dur: 140, value: 90, repair: 'tailor', mods: 'armor', look: 'padded', desc: 'Quilted and thick: a bite has a lot of stuffing to get through. Warm in winter.' },
  vest: { name: 'Kevlar Vest', slot: 'armor', rarity: 'uncommon', hp: 30, dr: 0.18, dur: 160, value: 240, repair: 'tailor', mods: 'armor', look: 'vest' },
  ghillie: { name: 'Ghillie Poncho', slot: 'armor', rarity: 'rare', hp: 10, dr: 0.04, stealth: 0.4, dur: 100, value: 320, repair: 'tailor', mods: 'armor', look: 'ghillie', desc: 'Zombies spot the wearer 40% later.' },
  riot: { name: 'Riot Armor', slot: 'armor', rarity: 'rare', hp: 50, dr: 0.28, speed: -0.08, dur: 220, value: 520, repair: 'tailor', mods: 'armor', look: 'riot' },
  military: { name: 'Combat Armor', slot: 'armor', rarity: 'epic', hp: 70, dr: 0.36, dur: 260, value: 1000, repair: 'tailor', mods: 'armor', look: 'military' },

  packS: { name: 'Small Backpack', slot: 'gear', rarity: 'common', carry: 15, util: 1, value: 60, desc: 'Carries 15 more and holds 1 more utility item.', pack: 'small' },
  packL: { name: 'Hiking Pack', slot: 'gear', rarity: 'uncommon', carry: 35, util: 2, value: 180, desc: 'Carries 35 more and holds 2 more utility items.', pack: 'large' },
  flashlight: { name: 'Flashlight', slot: 'gear', rarity: 'common', search: 0.3, nightSight: 0.5, torch: 1, look: 'torch', value: 50, desc: 'Searches 30% faster and throws a long beam after dark.' },
  binoculars: { name: 'Binoculars', slot: 'gear', rarity: 'uncommon', sight: 5, trapSpot: 2, value: 130, look: 'binoculars', desc: 'Sees 5 m further and spots traps sooner.' },
  gasmask: { name: 'Gas Mask', slot: 'gear', rarity: 'uncommon', gasProof: 1, value: 160, look: 'gasmask', desc: 'A bloater’s gas can’t infect the wearer, and hurts them far less.' },
  helmet: { name: 'Motorcycle Helmet', slot: 'gear', rarity: 'common', hp: 12, value: 80, look: 'helmet', desc: '+12 health: a bite at the head meets fibreglass.' },
  thermal: { name: 'Thermal Goggles', slot: 'gear', rarity: 'epic', wallSense: 8, nightSight: 0.7, look: 'nvg', value: 820, desc: 'Body heat shows through one wall within 8 m. Good in the dark.' },
  lockpicks: { name: 'Lockpicks', slot: 'gear', rarity: 'uncommon', picklock: 1, value: 120, desc: 'Opens locked safes, lockers and doors quietly.' },
  toolkit: { name: 'Toolkit', slot: 'gear', rarity: 'uncommon', dismantle: 0.4, value: 140, desc: 'Dismantles 40% faster and salvages more.' },
  walkie: { name: 'Walkie-Talkie', slot: 'gear', rarity: 'rare', walkie: 1, look: 'walkie', value: 300, desc: 'The squad hears the horde coming: on runs it arrives 45 s later.' },
  shoes: { name: 'Running Shoes', slot: 'gear', rarity: 'common', speed: 0.15, value: 60, desc: 'Moves 15% faster.' },
  nvg: { name: 'Night Vision Goggles', slot: 'gear', rarity: 'epic', nightSight: 1, acc: 0.06, look: 'nvg', value: 650, desc: 'No accuracy or sight penalty at night.' },
}
export const NAMED = Object.keys(ITEMS).filter((id) => ITEMS[id].named)
export function itemStatLine(id, q = 1, mods = []) {
  const it = ITEMS[id]
  if (!it) return ''
  const Q = QUALITY[q] || QUALITY[1]
  if (it.slot === 'weapon') {
    let dmg = it.dmg * Q.mult
    let rate = it.rate
    let range = it.range
    for (const m of mods) {
      const M = MODS[m]
      if (M?.fx.dmg) dmg *= M.fx.dmg
      if (M?.fx.rate) rate *= M.fx.rate
      if (M?.fx.range) range *= M.fx.range
    }
    return `${Math.round(dmg)} dmg · ${range.toFixed(range % 1 ? 1 : 0)} m · ${Math.round(dmg / rate)} dps${it.ammo ? ` · ${RES[it.ammo].short}` : it.kind === 'gun' ? ' · no ammo' : ''}`
  }
  if (it.slot === 'armor') {
    let hp = it.hp * Q.mult
    let dr = it.dr * Q.mult
    for (const m of mods) {
      if (MODS[m]?.fx.hp) hp += MODS[m].fx.hp
      if (MODS[m]?.fx.dr) dr += MODS[m].fx.dr
    }
    return `+${Math.round(hp)} health · ${Math.round(dr * 100)}% damage reduction${it.speed ? ` · ${Math.round(it.speed * 100)}% speed` : ''}${it.stealth ? ' · stealthy' : ''}`
  }
  return it.desc || ''
}

// Mods fitted at a bench; one per item.
export const MODS = {
  // slot: one mod per slot, so a gun can carry a muzzle, a sight, a stock,
  // a magazine and a frame all at once; only: the weapons it fits
  extmag: { name: 'Extended Magazine', type: 'gun', slot: 'mag', bench: 'weapons', lvl: 1, cost: { metal: 6, parts: 4 }, time: 40, fx: { mag: 1.5 }, desc: 'Holds half as many rounds again.', not: ['crossbow'] },
  magwell: { name: 'Flared Magwell', type: 'gun', slot: 'mag', bench: 'weapons', lvl: 1, cost: { metal: 4, parts: 2 }, time: 30, fx: { reload: 0.7 }, desc: 'Reloads 30% faster.', not: ['crossbow'] },
  reinforcedGun: { name: 'Reinforced Frame', type: 'gun', slot: 'frame', bench: 'weapons', lvl: 1, cost: { metal: 10, parts: 2 }, time: 35, fx: { dur: 2 }, desc: 'Wears out half as fast.' },
  suppressor: { name: 'Suppressor', type: 'gun', slot: 'muzzle', bench: 'weapons', lvl: 2, cost: { metal: 8, parts: 6 }, time: 55, fx: { noise: 0.3, dmg: 0.93 }, desc: 'Gunshots make 70% less noise. 7% less damage.', model: 'suppressor', not: ['crossbow'] },
  longBarrel: { name: 'Long Barrel', type: 'gun', slot: 'muzzle', bench: 'weapons', lvl: 2, cost: { metal: 8, parts: 3 }, time: 45, fx: { range: 1.2, dmg: 1.08, noise: 1.15 }, desc: '+20% range and +8% damage, a little louder.', not: ['crossbow'] },
  redDot: { name: 'Red Dot Sight', type: 'gun', slot: 'sight', bench: 'weapons', lvl: 1, cost: { metal: 2, parts: 3, electronics: 1 }, time: 35, fx: { acc: 0.06 }, desc: '+6% accuracy, and quick to the eye.', not: ['rifle'] },
  scope: { name: 'Scope', type: 'gun', slot: 'sight', bench: 'weapons', lvl: 2, cost: { metal: 4, parts: 4, electronics: 2 }, time: 50, fx: { range: 1.25, acc: 0.1 }, desc: '+25% range and +10% accuracy.', model: 'scope' },
  stock: { name: 'Stock', type: 'gun', slot: 'stock', bench: 'weapons', lvl: 1, cost: { wood: 6, metal: 3, parts: 1 }, time: 30, fx: { acc: 0.04, recoil: 0.7 }, desc: '+4% accuracy and 30% less kick.' },
  spiked: { name: 'Spikes', type: 'melee', slot: 'head', bench: 'workbench', lvl: 1, cost: { metal: 3, scrap: 6 }, time: 25, fx: { dmg: 1.2 }, desc: '+20% damage.' },
  barbed: { name: 'Barbed Wire', type: 'melee', slot: 'head', bench: 'workbench', lvl: 1, cost: { scrap: 5, metal: 2 }, time: 20, fx: { dmg: 1.15, dur: 0.85 }, desc: '+15% damage; it wears a little faster.', only: ['bat', 'pipe', 'crowbar', 'pan', 'sledge'] },
  heavyHead: { name: 'Weighted Head', type: 'melee', slot: 'head', bench: 'workbench', lvl: 2, cost: { metal: 8, scrap: 4 }, time: 30, fx: { dmg: 1.3, rate: 1.1, knock: 0.3 }, desc: '+30% damage and a chance to knock them flat; swings a little slower.', only: ['bat', 'pipe', 'crowbar', 'pan', 'sledge'] },
  balanced: { name: 'Balanced Grip', type: 'melee', slot: 'grip', bench: 'workbench', lvl: 2, cost: { cloth: 4, parts: 2 }, time: 25, fx: { rate: 0.87 }, desc: 'Swings 13% faster.' },
  reinforcedMelee: { name: 'Reinforced', type: 'melee', slot: 'frame', bench: 'workbench', lvl: 1, cost: { metal: 6 }, time: 25, fx: { dur: 2 }, desc: 'Wears out half as fast.' },
  padding: { name: 'Padding', type: 'armor', slot: 'lining', bench: 'tailor', lvl: 1, cost: { cloth: 10 }, time: 30, fx: { hp: 15 }, desc: '+15 health.' },
  plates: { name: 'Steel Plates', type: 'armor', slot: 'plates', bench: 'tailor', lvl: 2, cost: { metal: 12, cloth: 4 }, time: 45, fx: { dr: 0.08, speed: -0.04 }, desc: '+8% damage reduction, 4% slower.' },
  camo: { name: 'Camouflage', type: 'armor', slot: 'cover', bench: 'tailor', lvl: 2, cost: { cloth: 8, chemicals: 2 }, time: 35, fx: { stealth: 0.3 }, desc: 'Zombies notice the wearer 30% later.' },
}
// Can this mod go on this item now? (null, or why not)
export function modFits(modId, it) {
  const M = MODS[modId]
  const I = ITEMS[it.id]
  if (!M || !I) return 'Nothing to fit'
  if (!(I.mods === M.type || (M.type === 'gun' && I.mods === 'gun'))) return 'Doesn’t fit that'
  if (M.only && !M.only.includes(it.id)) return `Only on ${M.only.map((x) => ITEMS[x]?.name.toLowerCase()).join(', ')}`
  if (M.not?.includes(it.id)) return `Not on a ${I.name.toLowerCase()}`
  if ((it.mods || []).includes(modId)) return 'Already fitted'
  const clash = (it.mods || []).find((m) => MODS[m]?.slot === M.slot)
  if (clash) return `Already has a ${MODS[clash].name.toLowerCase()} there`
  return null
}

// ---------------------------------------------------------------- stations
// cost[i]: build/upgrade to level i+1. time[i]: build seconds. workers[i]: job slots.
// auto: level that allows automation (needs an Automation Module + power).
// queue: crafting order slots per level. recipe: continuous processing.
export const STATIONS = {
  campfire: { name: 'Campfire', cat: 'living', size: [4, 4], levels: 1, fixed: true, skill: null, desc: 'The heart of the camp. Idle survivors gather here and the fire keeps spirits up.', cost: [{}], time: [0], workers: [0] },
  bunkhouse: {
    name: 'Bunkhouse', cat: 'living', size: [6, 5], levels: 3, skill: null,
    desc: 'Beds for survivors. Newcomers can only join if there is a free bed. Better bunks lift morale.',
    cost: [{ wood: 40 }, { wood: 70, plates: 10, bolts: 30, cloth: 15 }, { wood: 80, plates: 30, beams: 4, bolts: 60, cloth: 30 }],
    time: [30, 60, 100], workers: [0, 0, 0], beds: [4, 6, 10],
  },
  storage: {
    name: 'Storage Depot', cat: 'storage', size: [5, 4], levels: 3, skill: null, depot: true,
    desc: 'Raises how much of each resource the camp can hold. Hatches on every side send and take goods by belt.',
    cost: [{ wood: 40, scrap: 20 }, { wood: 60, plates: 15, bolts: 40 }, { plates: 40, beams: 6, bolts: 80 }],
    time: [25, 55, 90], workers: [0, 0, 0], cap: [120, 260, 450],
  },
  // smaller and bigger stores: all of them add to the one camp store, and
  // all of them take and send goods by belt like the depot
  crates: {
    name: 'Crate Stack', cat: 'storage', size: [2, 2], levels: 1, skill: null, depot: true,
    desc: 'Pallets and crates under a tarp. A little more room for everything, and a hatch on each side to belt goods in and out wherever the line needs a store.',
    cost: [{ wood: 18, scrap: 6 }], time: [8], workers: [0], cap: [35],
  },
  shed: {
    name: 'Storage Shed', cat: 'storage', size: [3, 3], levels: 1, skill: null, depot: true,
    desc: 'A plank shed with shelving and a roller door. Holds a good deal more, and belts plug into all four sides.',
    cost: [{ wood: 45, plates: 6, bolts: 20 }], time: [20], workers: [0], cap: [90],
  },
  warehouse: {
    name: 'Warehouse', cat: 'storage', size: [7, 5], levels: 1, skill: null, depot: true,
    desc: 'A steel-framed hall with racking to the roof. The most room per square metre, and eight belt hatches.',
    cost: [{ beams: 8, plates: 40, bolts: 120, wood: 60 }], time: [70], workers: [0], cap: [380],
  },
  kitchen: {
    name: 'Cookhouse', cat: 'living', size: [5, 4], levels: 3, skill: 'survival',
    desc: 'A cook turns rations into proper meals: the camp eats less and morale rises. Burns a little wood.',
    cost: [{ wood: 45, scrap: 15 }, { wood: 50, plates: 12, bolts: 30, cloth: 10 }, { wood: 30, plates: 30, bolts: 50, parts: 8 }],
    time: [30, 60, 90], workers: [1, 1, 2], saving: [0.15, 0.22, 0.3], morale: [6, 9, 12], burn: { wood: 3 },
  },
  infirmary: {
    name: 'Infirmary', cat: 'living', size: [6, 4], levels: 3, skill: 'medic',
    desc: 'Medics heal the injured first. Between patients they make first aid kits, and at level 2 medicine.',
    cost: [{ wood: 35, cloth: 20 }, { wood: 30, plates: 12, bolts: 30, cloth: 30 }, { plates: 30, bolts: 60, cloth: 40, parts: 10 }],
    time: [30, 60, 100], workers: [1, 1, 2], heal: [0.6, 0.9, 1.3], beds: [2, 3, 5], queue: [2, 3, 4],
  },
  training: {
    name: 'Training Yard', cat: 'living', size: [6, 5], levels: 3, skill: null,
    desc: 'Trainees drill a combat skill. Teachers make everyone here learn faster.',
    cost: [{ wood: 40, cloth: 10 }, { wood: 60, metal: 10, bolts: 30, cloth: 15 }, { wood: 60, plates: 20, bolts: 50, parts: 8 }],
    time: [25, 50, 90], workers: [2, 3, 4], xpRate: [0.9, 1.3, 1.8],
  },
  memorial: {
    name: 'Memorial Wall', cat: 'living', size: [4, 2], levels: 1, skill: null, unique: true,
    desc: 'Boards nailed up with the names of the dead and how they went, candles in jars at the foot. People stop by to remember them, and the camp carries its losses better for it. Up close, in first person, you can read every name.',
    cost: [{ wood: 30, scrap: 8, cloth: 4 }], time: [20], workers: [0],
  },
  radio: {
    name: 'Radio Tower', cat: 'living', size: [3, 3], levels: 3, machine: 1, skill: 'tech',
    desc: 'Broadcasts to other survivors: more newcomers, more distress calls to answer, and a better-stocked trader. An operator helps.',
    cost: [{ metal: 20, bolts: 30, parts: 6, electronics: 4 }, { beams: 4, plates: 20, bolts: 60, electronics: 10, wiring: 20 }, { beams: 10, plates: 30, bolts: 120, circuits: 8, wiring: 40 }],
    time: [35, 70, 110], workers: [1, 1, 1], recruit: [0.75, 0.55, 0.4],
  },

  farm: {
    name: 'Farm Plot', cat: 'production', size: [6, 6], levels: 3, skill: 'survival',
    desc: 'Grows food from water. Farmers are 50% better at it.',
    cost: [{ wood: 30 }, { wood: 45, metal: 10, bolts: 20 }, { wood: 40, plates: 15, bolts: 40, parts: 8 }],
    time: [20, 50, 80], workers: [1, 2, 3], auto: 3, autoPower: 1, autoRate: 1.5,
    recipe: { in: { water: 0.5 }, out: { food: 1 }, time: [56, 45, 36] },
  },
  coop: {
    name: 'Chicken Coop', cat: 'production', size: [5, 4], levels: 2, skill: 'survival', livestock: 'hen', flock: [6, 10], start: 3,
    desc: 'A henhouse and a run. Hens lay eggs: fresh food the camp eats first, and good for morale. They peck at a little food and water. At night their clucking draws the infected: fence the run or lose hens.',
    cost: [{ wood: 35, scrap: 10, food: 10 }, { wood: 40, plates: 8, bolts: 20 }],
    time: [25, 45], workers: [1, 1],
    recipe: { in: { food: 0.25, water: 0.25 }, out: { eggs: 1 }, time: [26, 20] },
  },
  goatpen: {
    name: 'Goat Pen', cat: 'production', size: [6, 5], levels: 2, skill: 'survival', livestock: 'goat', flock: [3, 5], start: 2,
    desc: 'A shelter and a paddock. Goats give milk every day and wool to spin into cloth at the Tailor Station. They drink and graze. Their bleating carries at night: fence the paddock or lose goats.',
    cost: [{ wood: 50, scrap: 12, food: 20 }, { wood: 50, plates: 10, bolts: 30 }],
    time: [35, 60], workers: [1, 2],
    recipes: {
      milk: { lvl: 1, in: { water: 0.6 }, out: { milk: 1 }, time: [34, 26] },
      wool: { lvl: 1, in: {}, out: { wool: 1 }, time: [60, 46] },
    },
    targets: { milk: 40, wool: 30 },
  },
  collector: {
    name: 'Rain Collector', cat: 'production', size: [3, 3], levels: 3, skill: null,
    desc: 'Barrels and tarps that fill with rain on their own. More in wet weather.',
    cost: [{ wood: 15, cloth: 5 }, { wood: 25, plates: 6, bolts: 15, cloth: 10 }, { plates: 20, bolts: 40, parts: 5 }],
    time: [15, 35, 60], workers: [0, 0, 0], passive: { water: [5, 9, 14] },
  },
  filter: {
    name: 'Water Filter', cat: 'production', size: [4, 3], levels: 3, skill: 'survival',
    desc: 'Pumps and filters well water. Plumbers get the most out of it.',
    cost: [{ wood: 20, metal: 15, cloth: 5 }, { plates: 15, bolts: 30, parts: 4 }, { plates: 30, bolts: 50, parts: 10 }],
    time: [25, 45, 80], workers: [1, 1, 2], auto: 3, autoPower: 1, autoRate: 1.5,
    recipe: { in: {}, out: { water: 1 }, time: [48, 38, 30] },
  },
  lumber: {
    name: 'Lumber Yard', cat: 'production', size: [6, 5], levels: 3, skill: 'build',
    desc: 'Fells and saws timber from the surrounding land.',
    cost: [{ wood: 20, scrap: 15 }, { wood: 40, plates: 10, bolts: 30 }, { plates: 30, beams: 4, bolts: 60, parts: 12 }],
    time: [20, 50, 80], workers: [1, 2, 3], auto: 3, autoPower: 2, autoRate: 2,
    recipe: { in: {}, out: { wood: 1 }, time: [12, 10, 8] },
  },
  scrapyard: {
    name: 'Scrap Yard', cat: 'production', size: [6, 5], levels: 3, skill: 'build',
    desc: 'Strips wrecks for scrap, and now and then a usable part or circuit board.',
    cost: [{ wood: 30 }, { wood: 40, plates: 10, bolts: 30 }, { plates: 30, beams: 4, bolts: 60, parts: 12 }],
    time: [20, 50, 80], workers: [1, 2, 3], auto: 3, autoPower: 2, autoRate: 2,
    recipe: { in: {}, out: { scrap: 1 }, time: [10, 8, 6.5], bonus: { parts: 0.05, electronics: 0.02 } },
  },
  forge: {
    name: 'Forge', cat: 'production', size: [4, 4], levels: 3, skill: 'tech',
    desc: 'Smelts scrap into metal bars, fired with wood. At level 2 it hardens bars into steel with coal. Set targets so it doesn\'t eat all your scrap.',
    cost: [{ wood: 30, scrap: 40 }, { metal: 30, bolts: 20, parts: 6, scrap: 20 }, { plates: 40, beams: 6, bolts: 80, parts: 14 }],
    time: [30, 60, 100], workers: [1, 1, 2], auto: 2, autoPower: 2, autoRate: 1.2,
    recipes: {
      metal: { lvl: 1, in: { scrap: 3, wood: 1 }, out: { metal: 2 }, time: [22, 17, 13] },
      steel: { lvl: 2, in: { metal: 2, coal: 1 }, out: { steel: 1 }, time: [30, 30, 24] },
    },
    targets: { metal: 200, steel: 60 },
  },
  still: {
    name: 'Biofuel Still', cat: 'production', size: [4, 3], levels: 3, skill: 'tech',
    desc: 'Ferments food and water into fuel for the generator and the van.',
    cost: [{ metal: 25, parts: 6, scrap: 20 }, { plates: 20, bolts: 40, parts: 12 }, { plates: 40, beams: 4, bolts: 80, parts: 20 }],
    time: [30, 60, 90], workers: [1, 1, 2], auto: 2, autoPower: 1, autoRate: 1,
    recipe: { in: { food: 2, water: 1 }, out: { fuel: 1 }, time: [40, 32, 24] }, limit: true,
  },
  generator: {
    name: 'Generator', cat: 'power', size: [4, 3], levels: 3, skill: 'tech',
    desc: 'A diesel set: steady power from fuel, far more than a steam engine. An operator adds power.',
    cost: [{ plates: 20, bolts: 60, parts: 12, electronics: 3 }, { plates: 35, bolts: 100, parts: 20, wiring: 20 }, { beams: 8, plates: 50, bolts: 160, motors: 4, circuits: 4 }],
    time: [35, 70, 110], workers: [1, 1, 1], power: [9, 15, 24], burn: [50, 44, 38],
  },
  solar: {
    name: 'Solar Array', cat: 'power', size: [5, 4], levels: 2, skill: null, req: { electronics: 1 },
    desc: 'Free power in daylight, nothing at night. Clouds cut the output.',
    cost: [{ plates: 15, bolts: 40, electronics: 12, wiring: 10 }, { plates: 25, beams: 4, bolts: 60, circuits: 6, wiring: 20 }],
    time: [40, 70], workers: [0, 0], solar: [4, 8],
  },
  boiler: {
    name: 'Steam Engine', cat: 'power', size: [5, 4], levels: 3, skill: 'tech',
    desc: 'A salvaged boiler driving a flywheel and a dynamo. Burns wood, or coal for three times as long, and only as hard as the camp needs. A stoker squeezes out more.',
    cost: [{ wood: 40, scrap: 40, metal: 15 }, { plates: 25, bolts: 60, parts: 6 }, { beams: 6, plates: 45, bolts: 120, parts: 12 }],
    time: [30, 60, 100], workers: [1, 1, 1], power: [4, 7, 11], burn: [32, 28, 24], fuels: ['coal', 'wood'],
  },
  kiln: {
    name: 'Charcoal Kiln', cat: 'production', size: [4, 4], levels: 2, skill: 'tech',
    desc: 'Smoulders wood into charcoal: coal for the steam engines, steel at the Forge and long winter fires.',
    cost: [{ wood: 25, scrap: 30 }, { plates: 15, bolts: 40, parts: 6 }],
    time: [25, 60], workers: [1, 1], auto: 2, autoPower: 1, autoRate: 1,
    recipe: { in: { wood: 3 }, out: { coal: 1 }, time: [30, 22] },
  },
  wind: {
    name: 'Wind Turbine', cat: 'power', size: [3, 3], levels: 2, skill: null,
    desc: 'A salvaged turbine on a lattice mast. Free power whenever the wind blows: storms and snow are best, still fog the worst.',
    cost: [{ beams: 6, plates: 20, bolts: 80, wiring: 20, motors: 2 }, { beams: 12, plates: 30, bolts: 140, motors: 4, circuits: 4 }],
    time: [50, 80], workers: [0, 0], wind: [5, 9],
  },
  battery: {
    name: 'Battery Bank', cat: 'power', size: [4, 3], levels: 3, skill: null,
    desc: 'Racks of power cells in a shed. Soaks up spare power from the sun and wind and gives it back when the camp needs more than it makes.',
    cost: [{ cells: 6, plates: 20, wiring: 30, bolts: 40 }, { cells: 14, plates: 30, circuits: 6, bolts: 60 }, { cells: 30, beams: 6, circuits: 12, bolts: 100 }],
    time: [40, 70, 100], workers: [0, 0, 0], store: [60, 140, 260], rate: [6, 10, 16],
  },
  // ---- off-grid power: small, cheap, free to run
  panel: {
    name: 'Solar Panel', cat: 'power', size: [2, 2], levels: 2, skill: null,
    desc: 'Two salvaged rooftop panels on a timber frame, with a car battery to smooth the clouds over. A little free power in daylight, none at night; clouds cut it. Level 2 puts them on a mount that turns to follow the sun, so mornings and evenings give more.',
    cost: [{ scrap: 14, wood: 8, electronics: 2, parts: 2 }, { metal: 12, bolts: 30, wiring: 6, parts: 4 }],
    time: [15, 30], workers: [0, 0], solar: [1.2, 2.2], track: [0, 1],
  },
  pedal: {
    name: 'Pedal Generator', cat: 'power', size: [3, 2], levels: 2, skill: 'survival',
    desc: 'An exercise bike chained to a car alternator. Whoever rides it makes power, day or night, for as long as they keep pedalling: the camp\'s first power before any engine. Level 2 adds a second bike.',
    cost: [{ scrap: 16, wood: 10, parts: 3 }, { metal: 10, bolts: 24, parts: 4, wiring: 4 }],
    time: [12, 25], workers: [1, 2], pedal: 1.4,
  },
  digester: {
    name: 'Biogas Digester', cat: 'power', size: [5, 4], levels: 2, skill: 'tech',
    desc: 'A buried tank where dung from the coop and the goat pen, and the kitchen\'s scraps, rot down into gas that runs a small engine. Steady power day and night with nothing to burn, and what comes out the other end feeds the farm plots. Short of dung, it can be fed food.',
    cost: [{ wood: 30, scrap: 30, metal: 15, parts: 6 }, { plates: 20, bolts: 50, parts: 8, wiring: 10 }],
    time: [35, 60], workers: [0, 0], gas: [3, 5], feed: [8, 12],
  },
  sollamp: {
    name: 'Solar Lamp', cat: 'defense', size: [1, 1], levels: 1, skill: null,
    desc: 'A lamp post with its own little panel and battery. It charges in the sun and lights the ground round it through the night, no grid needed. Defenders near it see in the dark, and the infected keep further off the pens. A dull day means it may go dark before dawn.',
    cost: [{ scrap: 8, metal: 4, electronics: 2, parts: 1 }], time: [8], workers: [0], lamp: { reach: 9, charge: 6, burn: 11 },
  },
  chemlab: {
    name: 'Chemistry Lab', cat: 'crafting', size: [5, 4], levels: 3, machine: 1, skill: 'tech',
    desc: 'Refines chemicals from fuel and scrap, mixes gunpowder for the Ammo Press, rolls flares for horde nights, cures rubber, fills molotovs and pipe bombs, and seals power cells. Keeps each product topped up to its target.',
    cost: [{ wood: 30, metal: 20, chemicals: 6 }, { plates: 20, bolts: 40, parts: 10, chemicals: 10 }, { plates: 40, beams: 4, bolts: 80, electronics: 6 }],
    time: [35, 65, 100], workers: [1, 1, 2], auto: 2, autoPower: 2, autoRate: 1,
    recipes: {
      chemicals: { lvl: 1, in: { fuel: 1, scrap: 2 }, out: { chemicals: 1 }, time: [40, 32, 26] },
      gunpowder: { lvl: 1, in: { chemicals: 2, wood: 1 }, out: { gunpowder: 3 }, time: [30, 24, 19] },
      molotov: { lvl: 1, in: { fuel: 2, cloth: 1 }, out: { molotov: 1 }, time: [20, 16, 13] },
      flare: { lvl: 1, in: { gunpowder: 2, cloth: 1 }, out: { flare: 1 }, time: [24, 19, 15] },
      rubber: { lvl: 2, in: { fuel: 2, chemicals: 1 }, out: { rubber: 2 }, time: [34, 34, 27] },
      pipebomb: { lvl: 2, in: { metal: 2, gunpowder: 4, electronics: 1 }, out: { pipebomb: 1 }, time: [45, 45, 36] },
      cells: { lvl: 3, in: { chemicals: 3, metal: 1, electronics: 2 }, out: { cells: 1 }, time: [55, 55, 55] },
    },
    targets: { chemicals: 20, gunpowder: 60, molotov: 4, flare: 6, rubber: 20, pipebomb: 2, cells: 0 },
  },

  recycler: {
    name: 'Recycler', cat: 'production', size: [5, 4], levels: 2, machine: 1, skill: 'craft',
    desc: 'Breaks down what the camp has no use for. Gear marked for recycling in Items is stripped first, for about half the materials it took to make. Between jobs it works through junk off a belt or from storage: tyres into rubber, dead car batteries into chemicals, and scrap sorted for parts and wire. Always keeps four tyres and a battery back for the van.',
    cost: [{ wood: 30, metal: 25, scrap: 40, parts: 6 }, { plates: 20, bolts: 60, parts: 12, motors: 1 }],
    time: [30, 60], workers: [1, 1], auto: 2, autoPower: 1, autoRate: 1,
    keep: { tyres: 4, carBattery: 1 },
    recipes: {
      rubber: { lvl: 1, in: { tyres: 1 }, out: { rubber: 2, scrap: 2 }, time: [30, 22] },
      chemicals: { lvl: 1, in: { carBattery: 1 }, out: { chemicals: 3, metal: 1 }, time: [36, 26] },
      parts: { lvl: 1, in: { scrap: 8 }, out: { parts: 1, wiring: 1, metal: 1 }, time: [40, 30] },
    },
    targets: { rubber: 30, chemicals: 25, parts: 0 },
    salvage: [0.45, 0.6], // share of an item's materials that comes back
    gearTime: [1, 0.7], // work-time multiplier per level for stripping gear
  },
  workbench: {
    name: 'Workbench', cat: 'crafting', size: [4, 3], levels: 3, skill: 'craft',
    desc: 'The crafting table. Makes parts, melee weapons and tools, fits melee mods and repairs melee weapons.',
    cost: [{ wood: 30 }, { wood: 40, metal: 25, parts: 4 }, { plates: 30, bolts: 60, parts: 12, electronics: 2 }],
    time: [20, 50, 80], workers: [1, 1, 2], auto: 3, autoPower: 1, autoRate: 1, queue: [3, 4, 6],
  },
  weapons: {
    name: 'Weapons Station', cat: 'crafting', size: [5, 3], levels: 3, machine: 1, skill: 'craft', req: { workbench: 2 },
    desc: 'A gunsmith\'s bench: builds firearms, fits suppressors, scopes and magazines, and repairs guns.',
    cost: [{ wood: 30, metal: 40, parts: 10 }, { plates: 25, bolts: 50, parts: 20 }, { plates: 50, beams: 4, bolts: 100, parts: 35, electronics: 4 }],
    time: [45, 75, 115], workers: [1, 1, 2], auto: 3, autoPower: 2, autoRate: 1, queue: [2, 3, 4],
  },
  ammo: {
    name: 'Ammo Press', cat: 'crafting', size: [4, 3], levels: 3, machine: 1, skill: 'craft', req: { chemlab: 1 },
    desc: 'Presses metal and gunpowder into rounds. Choose a calibre, or let it keep the lowest one topped up. At level 2 it also fills mortar bombs for horde nights.',
    cost: [{ metal: 35, parts: 8 }, { plates: 20, bolts: 50, parts: 15 }, { plates: 40, beams: 4, bolts: 80, parts: 25, electronics: 4 }],
    time: [35, 65, 95], workers: [1, 1, 2], auto: 2, autoPower: 2, autoRate: 1.2,
    recipes: {
      pammo: { lvl: 1, in: { metal: 1, gunpowder: 1 }, out: { pammo: 12 }, time: [18, 14, 11] },
      rammo: { lvl: 1, in: { metal: 1, gunpowder: 2 }, out: { rammo: 8 }, time: [22, 17, 13] },
      shells: { lvl: 1, in: { metal: 1, gunpowder: 1, scrap: 1 }, out: { shells: 6 }, time: [20, 15, 12] },
      mortar: { lvl: 2, in: { metal: 3, gunpowder: 5 }, out: { mortar: 1 }, time: [48, 48, 36] },
    },
    targets: { pammo: 300, rammo: 160, shells: 90, mortar: 5 },
  },
  fabricator: {
    name: 'Fabricator', cat: 'crafting', size: [4, 4], levels: 3, machine: 2, skill: 'craft', req: { workbench: 1 },
    desc: 'A salvaged production line that turns bars and scrap into components around the clock: plates, bolts, parts, and copper wiring stripped from old cable. Belt it up and it never stops.',
    cost: [{ wood: 30, metal: 25, scrap: 30 }, { plates: 25, bolts: 60, parts: 12, wiring: 10 }, { beams: 8, plates: 40, bolts: 120, motors: 2 }],
    time: [35, 70, 110], workers: [1, 2, 2], auto: 2, autoPower: 1, autoRate: 1,
    recipes: {
      plates: { lvl: 1, in: { metal: 3 }, out: { plates: 2 }, time: [18, 14, 10] },
      bolts: { lvl: 1, in: { metal: 1 }, out: { bolts: 8 }, time: [12, 9, 7] },
      parts: { lvl: 1, in: { scrap: 4, metal: 1 }, out: { parts: 2 }, time: [20, 16, 12] },
      wiring: { lvl: 1, in: { scrap: 2, electronics: 1 }, out: { wiring: 3 }, time: [24, 19, 15] },
      electronics: { lvl: 3, in: { scrap: 6, wiring: 2, chemicals: 1 }, out: { electronics: 1 }, time: [30, 30, 24] },
    },
    targets: { plates: 60, bolts: 300, parts: 40, wiring: 40, electronics: 0 },
  },
  assembler: {
    name: 'Machine Shop', cat: 'crafting', size: [5, 4], levels: 3, machine: 3, skill: 'tech', req: { fabricator: 1, forge: 2 },
    desc: 'Lathes, a press, a rolling mill and a winding bench. Rolls steel beams, assembles circuit boards and motors, and at higher levels the coils and amplifiers the Signal needs.',
    cost: [{ plates: 30, bolts: 80, parts: 20, wiring: 20 }, { beams: 10, plates: 40, bolts: 140, motors: 3, circuits: 6 }, { beams: 20, plates: 60, bolts: 220, motors: 8, circuits: 16 }],
    time: [50, 90, 140], workers: [1, 2, 3], auto: 2, autoPower: 2, autoRate: 1,
    recipes: {
      beams: { lvl: 1, in: { steel: 3, bolts: 6 }, out: { beams: 1 }, time: [36, 28, 22] },
      circuits: { lvl: 1, in: { electronics: 2, wiring: 2, chemicals: 1 }, out: { circuits: 1 }, time: [40, 32, 25] },
      motors: { lvl: 1, in: { steel: 2, wiring: 3, parts: 2 }, out: { motors: 1 }, time: [60, 48, 38] },
      coils: { lvl: 2, in: { wiring: 4, steel: 1, circuits: 1 }, out: { coils: 1 }, time: [50, 50, 40] },
      amps: { lvl: 3, in: { motors: 1, circuits: 2, coils: 2 }, out: { amps: 1 }, time: [90, 90, 90] },
    },
    targets: { beams: 20, circuits: 10, motors: 6, coils: 0, amps: 0 },
  },
  tailor: {
    name: 'Tailor Station', cat: 'crafting', size: [5, 4], levels: 3, skill: 'craft',
    desc: 'Sewing tables and a press: clothing, armor and backpacks, armor mods and armor repairs.',
    cost: [{ wood: 30, cloth: 20 }, { wood: 40, metal: 20, bolts: 20, cloth: 30 }, { plates: 25, bolts: 50, cloth: 40, parts: 10 }],
    time: [25, 50, 85], workers: [1, 1, 2], auto: 3, autoPower: 1, autoRate: 1, queue: [2, 3, 4],
  },
  electronics: {
    name: 'Electronics Bench', cat: 'crafting', size: [4, 3], levels: 3, machine: 1, skill: 'tech', req: { workbench: 1 },
    desc: 'Soldering station for flashlights, radios, noise makers, night vision and the automation modules that free up your workers.',
    cost: [{ wood: 20, metal: 20, electronics: 6 }, { plates: 15, bolts: 40, parts: 10, electronics: 12 }, { plates: 30, bolts: 80, parts: 18, circuits: 6 }],
    time: [35, 65, 100], workers: [1, 1, 2], queue: [2, 3, 4],
  },

  mast: {
    name: 'Signal Mast', cat: 'living', size: [6, 6], levels: 6, skill: null, unique: true,
    desc: 'The old broadcast mast, rebuilt one phase at a time. Deliver what each phase needs, by hand from storage or by belt, and it climbs higher.',
    cost: [{ beams: 20, plates: 20, bolts: 200, wood: 120 }, {}, {}, {}, {}, {}], time: [60, 0, 0, 0, 0, 0], workers: [0, 0, 0, 0, 0, 0],
  },
  research: {
    name: 'Research Desk', cat: 'crafting', size: [5, 4], levels: 3, machine: 1, skill: 'tech', unique: true,
    desc: 'Study schematics for alternate recipes, specimens for medicine against the infection, and power cores. Researchers with Engineering work faster.',
    cost: [{ wood: 40, metal: 40, electronics: 10 }, { plates: 30, bolts: 60, circuits: 8, parts: 20 }, { beams: 10, plates: 40, circuits: 20, cells: 6 }],
    time: [45, 80, 120], workers: [1, 2, 2],
  },
  watchtower: {
    name: 'Watchtower', cat: 'defense', size: [3, 3], levels: 3, skill: 'ranged',
    desc: 'A guard up here fires on the horde with extra damage, picks off night wanderers and spots hordes early.',
    cost: [{ wood: 50 }, { wood: 60, metal: 20, bolts: 40 }, { beams: 8, plates: 30, bolts: 100, parts: 8 }],
    time: [30, 55, 85], workers: [1, 1, 2], towerDmg: [0.25, 0.45, 0.7],
  },
  splitter: {
    name: 'Splitter', cat: 'logistics', size: [1, 1], levels: 1, skill: null, node: 'split', draw: 0.2,
    desc: 'One belt in, up to three out: each item goes to the next belt in turn, so two belts get half each. A full belt\'s share goes to the others. Click a belt to drop one straight onto it. Uses 0.2 power.',
    cost: [{ scrap: 6, wood: 2 }], time: [3], workers: [0],
  },
  merger: {
    name: 'Merger', cat: 'logistics', size: [1, 1], levels: 1, skill: null, node: 'merge', draw: 0.2,
    desc: 'Up to three belts of the same goods in, one out. Joins two lines into one; the belt out carries at most its tier\'s rate. Uses 0.2 power.',
    cost: [{ scrap: 6, wood: 2 }], time: [3], workers: [0],
  },
  priority: {
    name: 'Priority Splitter', cat: 'logistics', size: [1, 1], levels: 1, skill: null, node: 'prio', draw: 0.25,
    desc: 'One belt in, up to three out. The belt marked first gets everything it can take; only what backs up on it spills over to the others. Feed the forge before storage. Uses 0.25 power.',
    cost: [{ scrap: 10, wood: 2, parts: 1 }], time: [4], workers: [0],
  },
  hopper: {
    name: 'Buffer Hopper', cat: 'logistics', size: [2, 2], levels: 2, skill: null, node: 'hopper', draw: 0.15, hold: [30, 80],
    desc: 'A tank on the belt line. It fills when more arrives than leaves and empties when the line runs dry, so the machines after it keep running through bursts and gaps. One belt in, one out; a gauge shows how full it is. Uses 0.15 power.',
    cost: [{ scrap: 14, wood: 6, bolts: 10 }, { plates: 10, bolts: 30, rubber: 4 }], time: [6, 14], workers: [0, 0],
  },
  turret: {
    name: 'Auto-Turret', cat: 'defense', size: [2, 2], levels: 3, skill: null, req: { generator: 1 },
    desc: 'Fires at anything near the fence. Belt in any calibre: rifle rounds hit harder and reach further, shells tear into a crowd. With no belt it is loaded with pistol ammo from storage by hand, and fires slower.',
    cost: [{ plates: 25, bolts: 60, parts: 20, electronics: 8 }, { plates: 40, bolts: 90, parts: 30, circuits: 4 }, { beams: 6, plates: 60, bolts: 140, parts: 45, circuits: 10 }],
    time: [45, 75, 115], workers: [0, 0, 0], power: 2, dmg: [14, 20, 28], rate: [0.45, 0.35, 0.25], range: [11, 13, 15],
    def: { kind: 'gun', feeds: ['rammo', 'shells', 'pammo'], hand: ['pammo'], mag: [60, 100, 160] },
  },
  scrapper: {
    name: 'Scrap Thrower', cat: 'defense', size: [2, 2], levels: 3, skill: null,
    desc: 'A sprung arm that hurls a bucket of scrap over the wall into the thick of a horde. Needs no power. Belt scrap in and it throws half as fast again. It cannot hit anything close by.',
    cost: [{ wood: 60, scrap: 60, metal: 10 }, { wood: 60, metal: 40, bolts: 60, parts: 10 }, { beams: 8, plates: 40, bolts: 120, motors: 2 }],
    time: [35, 60, 95], workers: [0, 0, 0], dmg: [26, 42, 64], rate: [4.4, 3.6, 2.8], range: [18, 21, 25], near: 5, blast: [1.6, 1.9, 2.3],
    def: { kind: 'throw', feeds: ['scrap'], hand: ['scrap'], mag: [30, 50, 80], use: 2, keep: 20 },
  },
  flamer: {
    name: 'Flame Jet', cat: 'defense', size: [2, 2], levels: 3, skill: null,
    desc: 'Lights fuel and blows it over whatever is clawing at the wall. Short reach, so build it right behind the fence. Burns fuel only while it fires.',
    cost: [{ metal: 40, parts: 10, rubber: 6 }, { plates: 30, bolts: 60, parts: 20, wiring: 10 }, { beams: 6, plates: 60, bolts: 120, motors: 2 }],
    time: [40, 70, 105], workers: [0, 0, 0], power: 1, dmg: [22, 32, 46], range: [6.5, 7.5, 8.5], cone: 0.42,
    def: { kind: 'flame', feeds: ['fuel'], hand: ['fuel'], mag: [12, 20, 32], use: 0.2, keep: 8, burn: 0.5 },
  },
  mender: {
    name: 'Wall Mender', cat: 'defense', size: [2, 2], levels: 3, skill: null,
    desc: 'Fires boards, bars and plates onto the weakest stretch of wall in reach, day and night, and all through a horde. A section already torn down has to wait until the fight is over.',
    cost: [{ metal: 40, bolts: 60, parts: 10 }, { plates: 30, bolts: 90, parts: 20, wiring: 10 }, { beams: 8, plates: 60, bolts: 150, motors: 3 }],
    time: [40, 70, 105], workers: [0, 0, 0], power: 1,
    def: { kind: 'mend', feeds: ['plates', 'metal', 'wood'], hand: ['wood', 'metal'], mag: [30, 50, 80], keep: 60, range: [12, 16, 20], rate: [5, 9, 15] },
  },
  floodlight: {
    name: 'Floodlight', cat: 'defense', size: [1, 1], levels: 1, skill: null, req: { generator: 1 },
    desc: 'Lights the perimeter at night. Defenders nearby shoot at full accuracy in the dark.',
    cost: [{ metal: 10, bolts: 20, parts: 4, electronics: 2 }], time: [20], workers: [0], power: 1,
  },
}
// Fences round a coop or goat pen. guard scales the chance the infected get
// at the animals on a night.
export const PEN_FENCE = [
  { name: 'No fence', guard: 1 },
  { name: 'Picket fence', cost: { wood: 24, scrap: 6 }, guard: 0.32, hp: 3 },
  { name: 'Stout fence', cost: { wood: 30, plates: 6, bolts: 20 }, guard: 0.1, hp: 6 },
]
// The chance on any night that the infected get into an unfenced pen.
export const PEN_RAID = 0.3
// Buying in an animal from a passing trader.
export const ANIMAL_COST = { hen: { cash: 15, food: 4 }, goat: { cash: 45, food: 10 } }
export const STATION_CATS = [
  { id: 'living', name: 'Camp' },
  { id: 'production', name: 'Production' },
  { id: 'power', name: 'Power' },
  { id: 'crafting', name: 'Crafting' },
  { id: 'defense', name: 'Defense' },
  { id: 'storage', name: 'Storage' },
  { id: 'logistics', name: 'Belts' },
]

// Conveyor belts between stations (and to and from storage). Items ride
// them at the tier's speed, spaced at least `gap` metres apart, so each tier
// carries rate = speed / gap items a second. A station whose inputs arrive
// by belt, or whose output leaves by belt, saves the time spent carrying:
// +15% for each side.
export const BELTS = [
  null,
  { name: 'Belt Mk1', speed: 0.4, gap: 2.0, power: 0.01, cost: { scrap: 2, wood: 1 }, color: '#8a7a62', desc: 'Salvaged rubber on scrap rails. Carries 96 a day; 0.01 power a metre.' },
  { name: 'Belt Mk2', speed: 0.6, gap: 1.5, power: 0.02, cost: { metal: 1, rubber: 1 }, color: '#d8a020', desc: 'Proper rollers and a cured belt. Carries 192 a day; 0.02 power a metre.' },
  { name: 'Belt Mk3', speed: 1.0, gap: 1.2, power: 0.03, cost: { steel: 1, motors: 0.25 }, color: '#4a8ac8', desc: 'Motor-driven, steel-framed. Carries 400 a day; 0.03 power a metre.' },
]
export const BELT_BONUS = 0.15
// How many units ride in one belt item.
export const BELT_STACK = { pammo: 10, rammo: 10, shells: 5, bolts: 20 }

// ---------------------------------------------------------------- milestones
// The long road. Milestones are deliveries made at the campfire: pay the
// cost and the camp learns something new. Tiers open in order; from tier 3
// on, a tier also waits on a phase of the Signal (below). Unlock kinds:
// stations, belt (tier), fence (level), exp (expansion ids), recipes
// ([station, recipe]), and flags for camp-wide abilities.
export const TIERS = [
  null,
  { name: 'Foothold', phase: 0, blurb: 'Make the yard livable: fire for metal, steam for power, belts for hauling, a wall worth the name.' },
  { name: 'Workshop', phase: 0, blurb: 'Chemistry, fabrication and the first look at the old broadcast mast.' },
  { name: 'Power', phase: 1, blurb: 'Diesel generators, electronics and steel walls. The camp starts to hum.' },
  { name: 'Industry', phase: 1, blurb: 'Machine tools, research, better belts and more land.' },
  { name: 'Automation', phase: 2, blurb: 'Fast belts, wind power, an outer ring of land and machines that run themselves.' },
  { name: 'Fortress', phase: 2, blurb: 'Fortified walls, power cells, battery banks and transmitter coils.' },
  { name: 'Overdrive', phase: 3, blurb: 'Overclocking and the amplifiers the Signal needs.' },
  { name: 'Exodus', phase: 3, blurb: 'Everything the camp needs to reach the coast, and to hold out until then.' },
]
export const MILESTONES = {
  smelter: { tier: 1, name: 'Smelter', desc: 'Stack a clay furnace and a charcoal kiln, and work out how hot they have to burn.', cost: { wood: 60, scrap: 80 }, unlocks: { stations: ['forge', 'kiln'] } },
  steam: { tier: 1, name: 'Steam Power', desc: 'An old boiler, a flywheel and a lot of rivets: power from fire. Salvaged solar panels and solar lamps too. Machines run at full speed with power, and at half by hand without it.', cost: { wood: 90, scrap: 70, metal: 20 }, unlocks: { stations: ['boiler', 'panel', 'sollamp'] } },
  conveyors: { tier: 1, name: 'Conveyors', desc: 'Salvaged rollers and old rubber: carry goods between stations without carrying them.', cost: { wood: 50, scrap: 60, parts: 4 }, unlocks: { belt: 1, stations: ['splitter', 'merger', 'priority', 'hopper'] } },
  palisade: { tier: 1, name: 'Palisade', desc: 'Plans for a proper log wall, for pushing it out into the woods, and for a scrap thrower to stand behind it.', cost: { wood: 150, cloth: 10 }, unlocks: { fence: 1, exp: ['w1', 'n1'], stations: ['goatpen', 'scrapper'] } },
  chemistry: { tier: 2, name: 'Chemistry', desc: 'A school chemistry kit and a lot of nerve. Biogas from dung and scraps, and a jet of fire for the wall.', cost: { metal: 60, chemicals: 10, parts: 10 }, unlocks: { stations: ['chemlab', 'ammo', 'digester', 'flamer'] } },
  fabrication: { tier: 2, name: 'Fabrication', desc: 'A real production line for plates, bolts, parts and wire, a gunsmith\'s bench, a tailor\'s, and a machine that mends the wall.', cost: { metal: 80, plates: 20, bolts: 80, scrap: 100 }, unlocks: { stations: ['fabricator', 'weapons', 'tailor', 'shed', 'recycler', 'mender'] } },
  signal: { tier: 2, name: 'The Signal', desc: 'Old maps show a broadcast mast on the hill. If it could reach the coast, someone might come.', cost: { plates: 30, bolts: 120, wood: 200, parts: 20 }, unlocks: { stations: ['mast'] } },
  power: { tier: 3, name: 'Diesel Power', desc: 'Diesel generators, perimeter floodlights and auto-turrets.', cost: { plates: 40, bolts: 120, parts: 30, electronics: 10, fuel: 30 }, unlocks: { stations: ['generator', 'floodlight', 'turret'] } },
  electronics: { tier: 3, name: 'Electronics', desc: 'A soldering bench and a radio that reaches further than the fence.', cost: { metal: 60, bolts: 60, wiring: 40, electronics: 12 }, unlocks: { stations: ['electronics', 'radio'] } },
  sheetmetal: { tier: 3, name: 'Sheet Metal', desc: 'Steel-faced walls, and panels that drink the sun.', cost: { steel: 40, plates: 120, bolts: 200 }, unlocks: { fence: 2, stations: ['solar'] } },
  rollers: { tier: 4, name: 'Rubber Rollers', desc: 'Cured rubber belts on proper rollers, and the land to use them on.', cost: { rubber: 40, plates: 40, bolts: 100 }, unlocks: { belt: 2, exp: ['e1', 's1'] } },
  machining: { tier: 4, name: 'Machining', desc: 'Lathes, a press, a rolling mill and a winding bench.', cost: { steel: 60, beams: 10, wiring: 60, parts: 40 }, unlocks: { stations: ['assembler', 'warehouse'] } },
  research: { tier: 4, name: 'Research', desc: 'A desk, a microscope and every manual the runs bring home.', cost: { electronics: 20, parts: 30, cloth: 30, schematic: 1 }, unlocks: { stations: ['research'] } },
  automation: { tier: 5, name: 'Automation', desc: 'Better relays: automated stations run 50% faster.', cost: { circuits: 20, motors: 6, electronics: 20 }, unlocks: { flags: ['autoBoost'] } },
  motorbelts: { tier: 5, name: 'Motor Belts', desc: 'Motor-driven belts on steel frames.', cost: { motors: 20, steel: 60, beams: 10 }, unlocks: { belt: 3 } },
  windpower: { tier: 5, name: 'Wind Power', desc: 'Turbines on lattice masts: power that costs nothing to burn.', cost: { beams: 20, motors: 8, wiring: 60, bolts: 200 }, unlocks: { stations: ['wind'] } },
  outerring: { tier: 5, name: 'Outer Ring', desc: 'Survey the land beyond the first expansions.', cost: { beams: 30, wood: 400, plates: 150, bolts: 300 }, unlocks: { exp: ['n2', 'e2', 's2', 'w2'] } },
  fortified: { tier: 6, name: 'Fortification', desc: 'Concrete-filled steel: the strongest wall there is.', cost: { beams: 60, plates: 200, bolts: 500, parts: 60 }, unlocks: { fence: 3 } },
  cells: { tier: 6, name: 'Power Cells', desc: 'Sealed batteries, mixed at the Chemistry Lab, and banks of them to store the camp\'s spare power.', cost: { circuits: 40, chemicals: 60, plates: 40 }, unlocks: { recipes: [['chemlab', 'cells']], stations: ['battery'] } },
  coils: { tier: 6, name: 'Transmitter Coils', desc: 'Hand-wound coils for the mast, made at the Machine Shop.', cost: { circuits: 40, wiring: 120, steel: 60 }, unlocks: { recipes: [['assembler', 'coils']] } },
  overclock: { tier: 7, name: 'Overclocking', desc: 'Fit power cores to automated stations to push them past their limits.', cost: { cells: 30, circuits: 60, motors: 10 }, unlocks: { flags: ['cores'] } },
  amplifiers: { tier: 7, name: 'Amplifiers', desc: 'The heart of the broadcast, built at the Machine Shop.', cost: { coils: 40, circuits: 80, motors: 20 }, unlocks: { recipes: [['assembler', 'amps']] } },
  rations: { tier: 7, name: 'Field Rations', desc: 'Better cooking and storage: the camp eats 15% less.', cost: { food: 400, water: 400, plates: 60 }, unlocks: { flags: ['rations'] } },
  convoys: { tier: 8, name: 'Convoys', desc: 'Armoured trucks to hold ground out in the city.', cost: { motors: 60, beams: 60, fuel: 300 }, unlocks: { flags: ['outposts'] } },
  arsenal: { tier: 8, name: 'Arsenal', desc: 'Rifled barrels and machined parts: weapons crafted here roll better quality.', cost: { steel: 150, motors: 20, parts: 120 }, unlocks: { flags: ['arsenal'] } },
  beacon: { tier: 8, name: 'Beacon', desc: 'A long-range relay: more survivors find the camp, and better ones.', cost: { circuits: 120, coils: 30, cells: 30 }, unlocks: { flags: ['beacon'] } },
}
// The Signal: restore the broadcast mast in five phases. Phases 1-3 open
// tiers; phase 5 calls the evacuation and ends the story (play can go on).
export const SIGNAL = [
  { name: 'Clear the Mast', desc: 'Cut back the rot, re-bolt the base sections with new girders and run fresh cable up the first stage.', cost: { beams: 40, bolts: 400, plates: 60, wiring: 60, rubber: 20 } },
  { name: 'Power the Mast', desc: 'A transformer shed and control boards so the mast can draw power at all.', cost: { circuits: 50, motors: 15, beams: 80, plates: 120, wiring: 100 } },
  { name: 'Raise the Array', desc: 'Lift the upper stages and the dish array. Coils and cells to drive them.', cost: { coils: 60, cells: 40, motors: 40, circuits: 120, beams: 120 } },
  { name: 'Tune the Signal', desc: 'Amplifier cabinets and a lot of patience with a frequency dial.', cost: { amps: 30, coils: 120, cells: 120, circuits: 250, plates: 200 } },
  { name: 'Call the Coast', desc: 'Full power, every night, until somebody answers.', cost: { amps: 120, coils: 300, cells: 300, motors: 200, circuits: 600, beams: 200 } },
]

// ---------------------------------------------------------------- research
// Projects at the Research Desk. time is work-seconds at 100% speed; lvl is
// the desk level needed; req lists projects that must be done first.
// Studying a schematic offers a choice of three alternate recipes.
export const RESEARCH = {
  schematic: { name: 'Study a Schematic', cat: 'Schematics', lvl: 1, cost: { schematic: 1, parts: 10, electronics: 2 }, time: 90, repeat: true, desc: 'Work through a set of plans found on a run, then choose one of three alternate recipes to unlock.' },
  fieldmed: { name: 'Field Medicine', cat: 'Field', lvl: 1, cost: { meds: 15, cloth: 40 }, time: 150, desc: 'First aid kits heal three quarters of a survivor\'s health instead of half.' },
  ballistics: { name: 'Ballistics', cat: 'Field', lvl: 1, cost: { schematic: 1, gunpowder: 40, parts: 30 }, time: 180, desc: 'Hand-loading and sight tuning: +10% firearm damage.' },
  scavenging: { name: 'Scavenger Lore', cat: 'Field', lvl: 2, cost: { schematic: 2, parts: 40 }, time: 240, desc: 'Everyone searches 15% faster on runs.' },
  biology: { name: 'Infected Biology', cat: 'Infection', lvl: 1, cost: { specimen: 3, chemicals: 15 }, time: 200, desc: 'Where the special infected are weak: +25% damage against stalkers, screamers and bloaters.' },
  antiviral: { name: 'Antiviral Serum', cat: 'Infection', lvl: 1, cost: { specimen: 3, meds: 10, chemicals: 10 }, time: 160, desc: 'The Infirmary learns to make antivirals, a cure for an infection caught early.' },
  immunity: { name: 'Immune Boosters', cat: 'Infection', lvl: 2, req: ['antiviral'], cost: { specimen: 8, meds: 20, circuits: 4 }, time: 320, desc: 'Bites are half as likely to infect.' },
  vaccine: { name: 'Vaccine', cat: 'Infection', lvl: 3, req: ['immunity'], cost: { specimen: 16, cells: 6, meds: 40 }, time: 600, desc: 'Nobody in the camp can be infected any more.' },
  efficiency: { name: 'Power Efficiency', cat: 'Engineering', lvl: 2, cost: { circuits: 10, wiring: 40 }, time: 240, desc: 'Automated stations draw 25% less power.' },
  logistics: { name: 'Logistics', cat: 'Engineering', lvl: 2, cost: { schematic: 1, motors: 4, circuits: 6 }, time: 260, desc: 'Better belt tension and spacing: every belt carries 25% more.' },
  broadcast: { name: 'Broadcast Engineering', cat: 'Engineering', lvl: 3, cost: { schematic: 4, circuits: 40, coils: 12, cells: 6 }, time: 700, desc: 'Teach yourselves to phase the dish array by hand, so the Signal can go on without an expert. (Or find one.)' },
  coretuning: { name: 'Core Tuning', cat: 'Engineering', lvl: 3, cost: { core: 1, circuits: 20, cells: 4 }, time: 400, desc: 'Each power core overclocks a station by 75% instead of 50%.' },
}
// Infection: a bite (or bloater gas) can infect. It climbs toward 100 over
// a few days; at 100 the survivor turns. The Infirmary slows it, and an
// antiviral cures it while it is still below `cureBelow`.
// below: a bite only gets through to someone already worn down (under this share of their health)
export const INFECTION = { bite: 0.06, gas: 0.04, below: 0.3, perDay: 40, fever: 30, sick: 70, cureBelow: 60, infirmary: 0.35, knock: 35 }

// Outposts (milestone: Convoys): a place you have run can be held by a
// garrison of one to three. A convoy brings its goods home each morning;
// now and then the dead come for it. Yields are per day at level 1.
export const OUTPOST = {
  max: 4,
  cost: [{ plates: 40, bolts: 120, wood: 120, parts: 15 }, { beams: 12, plates: 60, bolts: 200, parts: 30 }, { beams: 30, motors: 6, circuits: 10 }],
  mult: [1, 1.6, 2.3],
  defense: [1, 1.5, 2.2],
  crew: [0.7, 1, 1.25],
  yield: {
    house: { food: 8, water: 8, cloth: 6 },
    apartment: { food: 10, water: 10, cloth: 8, cash: 15 },
    store: { food: 18, water: 16 },
    office: { electronics: 4, cloth: 6, cash: 30, schematic: 0.12 },
    diner: { food: 24, water: 8 },
    gas: { fuel: 22, scrap: 6 },
    hardware: { scrap: 26, metal: 10, wood: 16, bolts: 40, parts: 3 },
    pharmacy: { meds: 5, chemicals: 5 },
    supermarket: { food: 34, water: 28 },
    garage: { parts: 6, scrap: 20, fuel: 6, bolts: 20 },
    school: { cloth: 12, electronics: 3, schematic: 0.12 },
    hospital: { meds: 8, chemicals: 5, specimen: 0.2 },
    firestation: { meds: 3, cloth: 10, fuel: 8 },
    gunstore: { pammo: 40, shells: 12 },
    warehouse: { wood: 30, metal: 14, plates: 6, coal: 10, parts: 4 },
    police: { pammo: 30, rammo: 15, shells: 8 },
    military: { rammo: 30, pammo: 30, core: 0.04 },
  },
}

// Power cores: each one fitted to an automated station adds to its speed;
// power draw rises faster than output.
export const CORE_SLOTS = 3
export const CORE_BOOST = 0.5

// Perimeter wall levels; upgrade cost is per 10 m of wall.
export const FENCE = [
  { name: 'Scrap Fence', hp: 70, per10: {} },
  { name: 'Log Palisade', hp: 140, per10: { wood: 18 }, time: 70 },
  { name: 'Sheet-Metal Wall', hp: 250, per10: { plates: 7, bolts: 18, scrap: 8 }, time: 120 },
  { name: 'Fortified Wall', hp: 400, per10: { beams: 1.5, plates: 8, bolts: 24, wood: 6 }, time: 170 },
]

// ---------------------------------------------------------------- recipes
// Items, resources and supplies made at crafting benches. time = work-seconds at 100%.
export const RECIPES = [
  // Workbench: the crafting table
  { id: 'plates', station: 'workbench', lvl: 1, out: { plates: 2 }, in: { metal: 3 }, time: 26, cat: 'Materials' },
  { id: 'bolts', station: 'workbench', lvl: 1, out: { bolts: 8 }, in: { metal: 1 }, time: 18, cat: 'Materials' },
  { id: 'parts', station: 'workbench', lvl: 1, out: { parts: 2 }, in: { scrap: 4, metal: 1 }, time: 22, cat: 'Materials' },
  { id: 'wiringHand', station: 'workbench', lvl: 1, out: { wiring: 1 }, in: { scrap: 4 }, time: 30, cat: 'Materials' },
  { id: 'beams', station: 'workbench', lvl: 2, out: { beams: 1 }, in: { steel: 3, bolts: 6 }, time: 60, cat: 'Materials' },
  { id: 'bikes', station: 'workbench', lvl: 1, vehicle: 'bikes', in: { metal: 12, parts: 8, tyres: 2, cloth: 4 }, time: 90, cat: 'Vehicles', desc: 'Four salvaged bicycles: faster runs on less food.' },
  { id: 'bat', station: 'workbench', lvl: 1, item: 'bat', in: { wood: 10 }, time: 25, cat: 'Melee' },
  { id: 'crowbar', station: 'workbench', lvl: 1, item: 'crowbar', in: { metal: 6, scrap: 2 }, time: 30, cat: 'Melee' },
  { id: 'spear', station: 'workbench', lvl: 1, item: 'spear', in: { wood: 8, metal: 2, cloth: 1 }, time: 35, cat: 'Melee' },
  { id: 'nailbat', station: 'workbench', lvl: 1, item: 'nailbat', in: { wood: 10, scrap: 4 }, time: 35, cat: 'Melee' },
  { id: 'machete', station: 'workbench', lvl: 2, item: 'machete', in: { metal: 10, wood: 2, parts: 1 }, time: 45, cat: 'Melee' },
  { id: 'axe', station: 'workbench', lvl: 3, item: 'axe', in: { metal: 16, wood: 8, parts: 3 }, time: 70, cat: 'Melee' },
  { id: 'sledge', station: 'workbench', lvl: 3, item: 'sledge', in: { metal: 22, wood: 6, parts: 2 }, time: 75, cat: 'Melee' },
  { id: 'lockpicks', station: 'workbench', lvl: 1, item: 'lockpicks', in: { metal: 4, parts: 2 }, time: 30, cat: 'Tools' },
  { id: 'toolkit', station: 'workbench', lvl: 2, item: 'toolkit', in: { metal: 12, parts: 6 }, time: 45, cat: 'Tools' },

  // Weapons Station
  { id: 'pistol', station: 'weapons', lvl: 1, item: 'pistol', in: { metal: 18, parts: 8 }, time: 50, cat: 'Handguns' },
  { id: 'revolver', station: 'weapons', lvl: 1, item: 'revolver', in: { metal: 24, parts: 10 }, time: 65, cat: 'Handguns' },
  { id: 'crossbow', station: 'weapons', lvl: 2, item: 'crossbow', in: { wood: 18, metal: 8, parts: 8 }, time: 70, cat: 'Long guns' },
  { id: 'shotgun', station: 'weapons', lvl: 2, item: 'shotgun', in: { metal: 28, wood: 10, parts: 12 }, time: 80, cat: 'Long guns' },
  { id: 'rifle', station: 'weapons', lvl: 2, item: 'rifle', in: { metal: 34, wood: 14, parts: 16 }, time: 95, cat: 'Long guns' },
  { id: 'smg', station: 'weapons', lvl: 3, item: 'smg', in: { metal: 42, parts: 22, electronics: 2 }, time: 110, cat: 'Automatics' },
  { id: 'ar', station: 'weapons', lvl: 3, item: 'ar', in: { metal: 58, parts: 34, electronics: 4 }, time: 140, cat: 'Automatics' },

  // Tailor Station
  { id: 'jacket', station: 'tailor', lvl: 1, item: 'jacket', in: { cloth: 16, scrap: 2 }, time: 30, cat: 'Armor' },
  { id: 'spinWool', station: 'tailor', lvl: 1, out: { cloth: 3 }, in: { wool: 2 }, time: 16, cat: 'Materials', desc: 'Spin and weave goat wool into cloth.' },
  { id: 'packS', station: 'tailor', lvl: 1, item: 'packS', in: { cloth: 18, wood: 2 }, time: 35, cat: 'Packs' },
  { id: 'shoes', station: 'tailor', lvl: 1, item: 'shoes', in: { cloth: 10, parts: 2 }, time: 25, cat: 'Gear' },
  { id: 'vest', station: 'tailor', lvl: 2, item: 'vest', in: { cloth: 22, metal: 12, parts: 6 }, time: 60, cat: 'Armor' },
  { id: 'packL', station: 'tailor', lvl: 2, item: 'packL', in: { cloth: 30, metal: 4, parts: 4 }, time: 55, cat: 'Packs' },
  { id: 'ghillie', station: 'tailor', lvl: 2, item: 'ghillie', in: { cloth: 26, chemicals: 3 }, time: 60, cat: 'Armor' },
  { id: 'riot', station: 'tailor', lvl: 3, item: 'riot', in: { cloth: 28, metal: 38, parts: 14 }, time: 90, cat: 'Armor' },
  { id: 'military', station: 'tailor', lvl: 3, item: 'military', in: { cloth: 36, metal: 48, parts: 22, electronics: 2 }, time: 120, cat: 'Armor' },

  // Electronics Bench
  { id: 'flashlight', station: 'electronics', lvl: 1, item: 'flashlight', in: { electronics: 2, parts: 2, scrap: 2 }, time: 30, cat: 'Gadgets' },
  { id: 'noisemaker', station: 'electronics', lvl: 1, out: { noisemaker: 1 }, in: { electronics: 1, parts: 1 }, time: 25, cat: 'Gadgets' },
  { id: 'walkie', station: 'electronics', lvl: 2, item: 'walkie', in: { electronics: 6, parts: 4, metal: 2 }, time: 60, cat: 'Gadgets' },
  { id: 'module', station: 'electronics', lvl: 2, out: { module: 1 }, in: { electronics: 5, parts: 6, metal: 6 }, time: 80, cat: 'Automation' },
  { id: 'nvg', station: 'electronics', lvl: 3, item: 'nvg', in: { electronics: 12, parts: 8, metal: 4 }, time: 120, cat: 'Gadgets' },
  { id: 'binoculars', station: 'electronics', lvl: 1, item: 'binoculars', in: { metal: 4, parts: 3, electronics: 1 }, time: 40, cat: 'Gadgets' },
  { id: 'thermal', station: 'electronics', lvl: 3, item: 'thermal', in: { electronics: 16, parts: 10, metal: 4, chemicals: 3 }, time: 150, cat: 'Gadgets' },

  // Infirmary
  { id: 'medkit', station: 'infirmary', lvl: 1, out: { medkit: 1 }, in: { cloth: 4, meds: 2 }, time: 25, cat: 'Medical' },
  { id: 'meds', station: 'infirmary', lvl: 2, out: { meds: 1 }, in: { chemicals: 2, water: 2 }, time: 35, cat: 'Medical' },
  { id: 'antiviral', station: 'infirmary', lvl: 2, out: { antiviral: 1 }, in: { meds: 3, chemicals: 3 }, time: 60, cat: 'Medical', research: 'antiviral' },
]
// Alternate recipes: different inputs for the same product, unlocked by
// researching schematics found on runs. A station runs either its standard
// recipe or one alternate per product. base '_' = the station's only recipe.
export const ALT_RECIPES = {
  castMetal: { station: 'forge', base: 'metal', name: 'Coal-Fired Bars', desc: 'Fired with coal instead of wood: hotter and faster.', recipe: { in: { scrap: 3, coal: 1 }, out: { metal: 2 }, time: [16, 12, 9] } },
  charcoalSteel: { station: 'forge', base: 'steel', name: 'Bloomery Steel', desc: 'Worked in a wood-fired bloomery: no coal, a lot more wood.', recipe: { in: { metal: 2, wood: 6 }, out: { steel: 1 } } },
  pigSteel: { station: 'forge', base: 'steel', name: 'Pig Steel', desc: 'Straight from scrap, skipping the bar stage. Slow.', recipe: { in: { scrap: 7, coal: 2 }, out: { steel: 1 }, time: [40, 40, 32] } },
  cokeOven: { station: 'kiln', base: '_', name: 'Coke Oven', desc: 'A sealed oven that wastes less: more coal from the same wood, slowly.', recipe: { in: { wood: 2 }, out: { coal: 1 }, time: [40, 30] } },
  rolledPlates: { station: 'fabricator', base: 'plates', name: 'Scrap-Rolled Plates', desc: 'Rolled from scrap sheet with a little bar: fewer bars per plate.', recipe: { in: { metal: 1, scrap: 4 }, out: { plates: 2 } } },
  coldHeaded: { station: 'fabricator', base: 'bolts', name: 'Cold-Headed Bolts', desc: 'Headed cold on a press: half again as many from a bar.', recipe: { in: { metal: 1 }, out: { bolts: 12 }, time: [16, 12, 9] } },
  trussBeams: { station: 'assembler', base: 'beams', name: 'Truss Beams', desc: 'Light trusses of plate and bolts instead of solid steel.', recipe: { in: { steel: 1, plates: 3, bolts: 12 }, out: { beams: 1 } } },
  blackPowder: { station: 'chemlab', base: 'gunpowder', name: 'Black Powder', desc: 'Charcoal-heavy powder: half the chemicals.', recipe: { in: { chemicals: 1, wood: 3 }, out: { gunpowder: 3 } } },
  cropSolvent: { station: 'chemlab', base: 'chemicals', name: 'Crop Solvent', desc: 'Fermented from food instead of fuel.', recipe: { in: { food: 3, scrap: 1 }, out: { chemicals: 1 } } },
  stampedParts: { station: 'fabricator', base: 'parts', name: 'Stamped Parts', desc: 'Pressed from clean metal: faster, no scrap.', recipe: { in: { metal: 2 }, out: { parts: 2 }, time: [14, 11, 8] } },
  scrapParts: { station: 'fabricator', base: 'parts', name: 'Salvaged Parts', desc: 'Picked out of scrap alone. Slow but needs no metal.', recipe: { in: { scrap: 7 }, out: { parts: 2 }, time: [30, 24, 18] } },
  cableStrip: { station: 'fabricator', base: 'wiring', name: 'Cable Stripping', desc: 'Copper from old cable runs: no electronics needed.', recipe: { in: { scrap: 5 }, out: { wiring: 2 } } },
  solderBoards: { station: 'assembler', base: 'circuits', name: 'Soldered Boards', desc: 'Hand-soldered, no etching chemicals.', recipe: { in: { electronics: 3, wiring: 1 }, out: { circuits: 1 } } },
  rewoundMotors: { station: 'assembler', base: 'motors', name: 'Rewound Motors', desc: 'Old motors rewound: less steel, more wire.', recipe: { in: { steel: 1, wiring: 6, parts: 2 }, out: { motors: 1 } } },
  compactRounds: { station: 'ammo', base: 'pammo', name: 'Compact Rounds', desc: 'Lighter loads: more 9mm from the same powder.', recipe: { in: { metal: 1, gunpowder: 1 }, out: { pammo: 16 } } },
  hydroponics: { station: 'farm', base: '_', name: 'Hydroponic Beds', desc: 'Recirculating water: half as much per crop.', recipe: { in: { water: 0.25 }, out: { food: 1 } } },
  cellulose: { station: 'still', base: '_', name: 'Cellulose Still', desc: 'Ferments wood pulp: no food needed.', recipe: { in: { wood: 3, water: 1 }, out: { fuel: 1 } } },
  magnetCrane: { station: 'scrapyard', base: '_', name: 'Magnet Crane', desc: 'Pulls more parts and boards out of the wrecks.', recipe: { bonus: { parts: 0.12, electronics: 0.05 } } },
}

// Repair cost per 100% condition, by bench (scaled by item value).
export const REPAIR = {
  workbench: { metal: 3, scrap: 4 },
  weapons: { metal: 4, parts: 3 },
  tailor: { cloth: 6, metal: 1 },
}

// ---------------------------------------------------------------- expansions
// The camp starts small. Each side can be pushed out twice.
export const EXPANSIONS = [
  { id: 'n1', side: 'n', ring: 1, name: 'North Woodlot', terrain: 'woods', cost: { wood: 60, scrap: 30, cash: 120 }, time: 90, salvage: { wood: 90 }, desc: 'Fell the pines behind the camp. The timber is yours.' },
  { id: 'e1', side: 'e', ring: 1, name: 'East Wrecking Lot', terrain: 'wrecks', cost: { wood: 60, scrap: 20, cash: 140 }, time: 90, salvage: { scrap: 80, parts: 6 }, desc: 'Drag off the wrecked cars. They\'re full of scrap.' },
  { id: 'w1', side: 'w', ring: 1, name: 'West Meadow', terrain: 'meadow', cost: { wood: 70, cash: 110 }, time: 80, salvage: { food: 20, wood: 25 }, desc: 'Open grass and an overgrown kitchen garden.' },
  { id: 's1', side: 's', ring: 1, name: 'South Yard', terrain: 'yard', cost: { wood: 70, metal: 20, cash: 150 }, time: 90, salvage: { scrap: 40, cloth: 20, wood: 20 }, desc: 'The old loading yard by the road. The gate moves south.' },
  { id: 'n2', side: 'n', ring: 2, name: 'Pine Ridge', terrain: 'woods', cost: { wood: 140, metal: 60, parts: 8, cash: 350 }, time: 150, salvage: { wood: 160 }, desc: 'A second stand of timber up the ridge.' },
  { id: 'e2', side: 'e', ring: 2, name: 'Freight Yard', terrain: 'containers', cost: { wood: 120, metal: 80, parts: 10, cash: 400 }, time: 160, salvage: { scrap: 120, metal: 40, plates: 20, bolts: 80, parts: 10, electronics: 4 }, desc: 'Shipping containers, half of them still sealed.' },
  { id: 'w2', side: 'w', ring: 2, name: 'Old Orchard', terrain: 'orchard', cost: { wood: 140, metal: 50, parts: 6, cash: 350 }, time: 140, salvage: { food: 60, wood: 60 }, desc: 'Gnarled fruit trees and a well-drained slope.' },
  { id: 's2', side: 's', ring: 2, name: 'Roadside Strip', terrain: 'lot', cost: { wood: 120, metal: 70, parts: 8, cash: 380 }, time: 150, salvage: { scrap: 60, fuel: 15, cloth: 20 }, desc: 'The strip of road and a gutted gas kiosk. The gate moves south again.' },
]
export const EXPANSION_DEPTH = 10

// ---------------------------------------------------------------- city
// Loot pools: { r: resource, n: [min,max], w } or { i: itemId, w }
const P = {
  kitchen: [{ r: 'food', n: [2, 6], w: 6 }, { r: 'water', n: [2, 5], w: 5 }, { r: 'cloth', n: [1, 3], w: 1 }, { r: 'chemicals', n: [1, 2], w: 0.6 }, { i: 'pan', w: 0.35 }],
  fridge: [{ r: 'food', n: [3, 7], w: 6 }, { r: 'water', n: [2, 6], w: 5 }],
  closet: [{ r: 'cloth', n: [3, 7], w: 6 }, { i: 'jacket', w: 0.5 }, { i: 'padded', w: 0.45 }, { i: 'packS', w: 0.3 }, { i: 'shoes', w: 0.4 }, { i: 'helmet', w: 0.12 }, { r: 'cash', n: [5, 20], w: 1 }],
  desk: [{ r: 'cash', n: [5, 25], w: 4 }, { r: 'parts', n: [1, 2], w: 2 }, { r: 'electronics', n: [1, 2], w: 1.5 }, { r: 'cloth', n: [1, 3], w: 1 }, { r: 'schematic', n: [1, 1], w: 0.35 }, { i: 'flashlight', w: 0.4 }, { i: 'pistol', w: 0.12 }],
  books: [{ r: 'cloth', n: [1, 3], w: 2 }, { r: 'cash', n: [3, 12], w: 2 }, { r: 'wood', n: [2, 4], w: 2 }, { r: 'schematic', n: [1, 1], w: 0.6 }],
  trash: [{ r: 'cloth', n: [1, 3], w: 3 }, { r: 'scrap', n: [2, 5], w: 4 }, { r: 'parts', n: [1, 1], w: 1 }, { r: 'food', n: [1, 2], w: 2 }],
  shelf: [{ r: 'food', n: [3, 8], w: 6 }, { r: 'water', n: [3, 7], w: 5 }, { r: 'meds', n: [1, 2], w: 0.6 }, { r: 'cloth', n: [1, 4], w: 1 }, { r: 'chemicals', n: [1, 3], w: 0.8 }],
  register: [{ r: 'cash', n: [20, 60], w: 1 }],
  tools: [{ r: 'carBattery', n: [1, 1], w: 0.35 }, { r: 'scrap', n: [3, 8], w: 4 }, { r: 'metal', n: [2, 5], w: 3 }, { r: 'parts', n: [1, 4], w: 3 }, { r: 'bolts', n: [6, 20], w: 3 }, { r: 'wood', n: [3, 8], w: 3 }, { r: 'chemicals', n: [1, 3], w: 1 }, { i: 'pipe', w: 0.5 }, { i: 'crowbar', w: 0.4 }, { i: 'bat', w: 0.3 }, { i: 'toolkit', w: 0.2 }, { i: 'lockpicks', w: 0.15 }, { i: 'machete', w: 0.12 }],
  medcab: [{ r: 'meds', n: [1, 4], w: 6 }, { r: 'cloth', n: [2, 4], w: 2 }, { r: 'chemicals', n: [1, 2], w: 1 }, { r: 'medkit', n: [1, 1], w: 0.8 }, { i: 'gasmask', w: 0.15 }],
  locker: [{ r: 'cloth', n: [2, 5], w: 3 }, { r: 'pammo', n: [8, 24], w: 3 }, { r: 'cash', n: [10, 30], w: 2 }, { i: 'jacket', w: 0.4 }, { i: 'vest', w: 0.25 }, { i: 'flashlight', w: 0.4 }, { i: 'pistol', w: 0.25 }, { i: 'walkie', w: 0.08 }, { i: 'binoculars', w: 0.12 }],
  gunlocker: [{ r: 'pammo', n: [20, 50], w: 4 }, { r: 'rammo', n: [10, 30], w: 2 }, { r: 'shells', n: [8, 20], w: 2 }, { i: 'pistol', w: 1 }, { i: 'revolver', w: 0.6 }, { i: 'shotgun', w: 0.5 }, { i: 'rifle', w: 0.3 }, { i: 'smg', w: 0.2 }, { i: 'ar', w: 0.07 }, { i: 'vest', w: 0.3 }],
  safe: [{ r: 'cash', n: [80, 220], w: 5 }, { r: 'meds', n: [2, 5], w: 1 }, { r: 'electronics', n: [2, 4], w: 1 }, { r: 'schematic', n: [1, 1], w: 0.6 }, { r: 'core', n: [1, 1], w: 0.2 }, { i: 'revolver', w: 0.4 }, { i: 'walkie', w: 0.2 }, { i: 'katana', w: 0.04 }],
  crate: [{ r: 'wood', n: [5, 12], w: 3 }, { r: 'scrap', n: [5, 12], w: 3 }, { r: 'metal', n: [3, 8], w: 2 }, { r: 'bolts', n: [8, 24], w: 1.5 }, { r: 'coal', n: [3, 8], w: 0.8 }, { r: 'plates', n: [2, 5], w: 0.6 }, { r: 'parts', n: [2, 5], w: 2 }, { r: 'cloth', n: [4, 9], w: 2 }, { r: 'fuel', n: [2, 5], w: 1 }, { r: 'electronics', n: [1, 3], w: 0.8 }],
  milcrate: [{ r: 'rammo', n: [20, 60], w: 4 }, { r: 'pammo', n: [20, 60], w: 3 }, { r: 'shells', n: [10, 24], w: 2 }, { r: 'parts', n: [4, 9], w: 2 }, { r: 'meds', n: [2, 5], w: 1 }, { r: 'electronics', n: [2, 5], w: 1 }, { r: 'pipebomb', n: [1, 2], w: 0.6 }, { r: 'mortar', n: [1, 3], w: 0.9 }, { r: 'flare', n: [2, 4], w: 0.9 }, { r: 'schematic', n: [1, 1], w: 0.5 }, { r: 'core', n: [1, 1], w: 0.22 }, { i: 'rifle', w: 0.4 }, { i: 'smg', w: 0.35 }, { i: 'ar', w: 0.2 }, { i: 'military', w: 0.12 }, { i: 'riot', w: 0.2 }, { i: 'walkie', w: 0.3 }, { i: 'nvg', w: 0.06 }, { i: 'binoculars', w: 0.25 }, { i: 'thermal', w: 0.04 }],
  car: [{ r: 'fuel', n: [2, 6], w: 4 }, { r: 'carBattery', n: [1, 1], w: 0.6 }, { r: 'parts', n: [1, 3], w: 2 }, { r: 'electronics', n: [1, 2], w: 1 }, { r: 'cash', n: [5, 20], w: 1 }, { r: 'water', n: [1, 3], w: 1 }],
  pump: [{ r: 'fuel', n: [4, 10], w: 1 }],
  heli: [{ r: 'meds', n: [3, 8], w: 4 }, { r: 'medkit', n: [1, 2], w: 2 }, { r: 'antiviral', n: [1, 1], w: 0.5 }, { r: 'fuel', n: [4, 10], w: 2 }, { r: 'rammo', n: [20, 50], w: 1.5 }, { r: 'electronics', n: [3, 6], w: 1.5 }, { r: 'core', n: [1, 1], w: 0.25 }, { i: 'rifle', w: 0.3 }, { i: 'walkie', w: 0.4 }, { i: 'nvg', w: 0.08 }, { i: 'military', w: 0.1 }],
  aircon: [{ r: 'parts', n: [1, 3], w: 2 }, { r: 'wiring', n: [1, 2], w: 1 }],
  generator: [],
  dumpster: [{ r: 'food', n: [1, 3], w: 2 }, { r: 'cloth', n: [2, 5], w: 3 }, { r: 'scrap', n: [3, 7], w: 4 }, { r: 'bolts', n: [3, 10], w: 1 }, { r: 'wood', n: [2, 5], w: 2 }, { r: 'parts', n: [1, 2], w: 1 }],
  electronic: [{ r: 'electronics', n: [2, 5], w: 5 }, { r: 'parts', n: [1, 3], w: 2 }, { r: 'scrap', n: [2, 4], w: 2 }, { r: 'schematic', n: [1, 1], w: 0.35 }, { r: 'core', n: [1, 1], w: 0.05 }],
  chem: [{ r: 'chemicals', n: [2, 6], w: 6 }, { r: 'fuel', n: [1, 3], w: 1 }, { r: 'meds', n: [1, 2], w: 0.5 }, { r: 'specimen', n: [1, 1], w: 0.25 }],
  fireLocker: [{ r: 'meds', n: [1, 3], w: 2 }, { r: 'cloth', n: [3, 6], w: 2 }, { r: 'medkit', n: [1, 1], w: 1 }, { i: 'axe', w: 0.6 }, { i: 'jacket', w: 0.5 }, { i: 'flashlight', w: 0.5 }, { i: 'crowbar', w: 0.5 }, { i: 'gasmask', w: 0.35 }, { i: 'helmet', w: 0.2 }, { i: 'thermal', w: 0.03 }],
  shed: [{ r: 'wood', n: [4, 9], w: 3 }, { r: 'scrap', n: [3, 8], w: 3 }, { r: 'coal', n: [2, 6], w: 1.5 }, { r: 'fuel', n: [1, 4], w: 2 }, { r: 'chemicals', n: [1, 3], w: 1 }, { i: 'crowbar', w: 0.3 }, { i: 'bat', w: 0.2 }],
}

// Containers: time = search seconds; strip = dismantle yield; locked needs lockpicks or smashing.
export const CONTAINERS = {
  fridge: { name: 'Fridge', pool: P.fridge, rolls: [1, 2], time: 2.5, strip: { scrap: [4, 7], parts: [0, 1] }, model: 'fridge' },
  cabinet: { name: 'Kitchen Cabinet', pool: P.kitchen, rolls: [1, 2], time: 2.5, strip: { wood: [3, 6] }, model: 'cabinet' },
  counter: { name: 'Kitchen Counter', pool: P.kitchen, rolls: [1, 2], time: 2.5, strip: { wood: [3, 5], scrap: [1, 2] }, model: 'counter' },
  wardrobe: { name: 'Wardrobe', pool: P.closet, rolls: [1, 2], time: 3, strip: { wood: [4, 8] }, model: 'wardrobe' },
  dresser: { name: 'Dresser', pool: P.closet, rolls: [1, 2], time: 2.5, strip: { wood: [3, 6] }, model: 'dresser' },
  desk: { name: 'Desk', pool: P.desk, rolls: [1, 2], time: 2.5, strip: { wood: [3, 6], scrap: [0, 2] }, model: 'desk' },
  filing: { name: 'Filing Cabinet', pool: P.desk, rolls: [1, 2], time: 2.5, strip: { scrap: [3, 6], bolts: [1, 3] }, model: 'filing' },
  bookshelf: { name: 'Bookshelf', pool: P.books, rolls: [1, 1], time: 2, strip: { wood: [4, 7] }, model: 'bookshelf' },
  trash: { name: 'Trash Can', pool: P.trash, rolls: [1, 1], time: 1.5, strip: { scrap: [1, 3] }, model: 'trash' },
  shelf: { name: 'Store Shelf', pool: P.shelf, rolls: [1, 3], time: 3, strip: { scrap: [3, 6], wood: [1, 3], bolts: [1, 3] }, model: 'shelf' },
  register: { name: 'Cash Register', pool: P.register, rolls: [1, 1], time: 2, strip: { parts: [1, 2], electronics: [1, 1] }, model: 'register' },
  toolrack: { name: 'Tool Rack', pool: P.tools, rolls: [1, 3], time: 3, strip: { scrap: [3, 6], wood: [2, 4], bolts: [2, 6] }, model: 'toolrack' },
  medcab: { name: 'Medicine Cabinet', pool: P.medcab, rolls: [1, 2], time: 2.5, strip: { scrap: [1, 3] }, model: 'medcab' },
  locker: { name: 'Locker', pool: P.locker, rolls: [1, 2], time: 3, strip: { scrap: [4, 7], metal: [0, 2], bolts: [1, 4] }, model: 'locker' },
  gunlocker: { name: 'Gun Locker', pool: P.gunlocker, rolls: [2, 3], time: 4, strip: { metal: [5, 9], parts: [1, 3] }, model: 'gunlocker', locked: true },
  safe: { name: 'Safe', pool: P.safe, rolls: [2, 3], time: 4, strip: { metal: [7, 12], parts: [1, 2] }, model: 'safe', locked: true },
  crate: { name: 'Supply Crate', pool: P.crate, rolls: [2, 3], time: 3, strip: { wood: [5, 9] }, model: 'crate' },
  pallet: { name: 'Pallet Rack', pool: P.crate, rolls: [2, 3], time: 3.5, strip: { metal: [4, 8], wood: [3, 6], bolts: [4, 10] }, model: 'pallet', big: true },
  milcrate: { name: 'Military Crate', pool: P.milcrate, rolls: [2, 3], time: 4, strip: { wood: [4, 7], metal: [2, 5] }, model: 'milcrate' },
  car: { name: 'Abandoned Car', pool: P.car, rolls: [1, 2], time: 3.5, strip: { scrap: [10, 16], parts: [2, 4], bolts: [4, 10], tyres: [1, 3], carBattery: [0, 1], cloth: [1, 3], electronics: [0, 1] }, model: 'car', big: true },
  pump: { name: 'Fuel Pump', pool: P.pump, rolls: [1, 1], time: 4, strip: { scrap: [5, 9], parts: [1, 2] }, model: 'pump' },
  dumpster: { name: 'Dumpster', pool: P.dumpster, rolls: [1, 2], time: 3, strip: { scrap: [6, 10] }, model: 'dumpster' },
  server: { name: 'Server Rack', pool: P.electronic, rolls: [1, 2], time: 3.5, strip: { electronics: [1, 3], scrap: [3, 5] }, model: 'server' },
  tv: { name: 'Television', pool: P.electronic, rolls: [1, 1], time: 2, strip: { electronics: [1, 2], scrap: [1, 3] }, model: 'tv' },
  chemshelf: { name: 'Chemical Shelf', pool: P.chem, rolls: [1, 2], time: 3, strip: { scrap: [2, 4] }, model: 'chemshelf' },
  firelocker: { name: 'Gear Locker', pool: P.fireLocker, rolls: [1, 2], time: 3, strip: { scrap: [4, 7] }, model: 'locker' },
  generator: { name: 'Backup Generator', pool: P.generator, rolls: [0, 0], time: 6, strip: { parts: [3, 5], metal: [2, 4], wiring: [1, 3] }, model: 'generator', power: true },
  heli: { name: 'Medevac Helicopter', pool: P.heli, rolls: [2, 4], time: 5, strip: { scrap: [14, 22], parts: [4, 8], electronics: [2, 4], fuel: [2, 6] }, model: 'heli', big: true },
  aircon: { name: 'Rooftop AC Unit', pool: P.aircon, rolls: [1, 1], time: 3, strip: { scrap: [6, 10], parts: [2, 3], wiring: [1, 2], coils: [0, 1] }, model: 'aircon' },
  shed: { name: 'Garden Shed', pool: P.shed, rolls: [2, 3], time: 3.5, strip: { wood: [8, 14], scrap: [2, 5] }, model: 'shed', big: true },
  toolchest: { name: 'Tool Chest', pool: P.tools, rolls: [1, 2], time: 3, strip: { metal: [2, 5], scrap: [3, 6], bolts: [3, 8] }, model: 'toolchest' },
}

// Room types drive both furniture and loot. containers/decor are weighted lists.
export const ROOMS = {
  kitchen: { floor: 'tiles', wall: '#d8d0bc', fin: { dado: 'wallTiles', dh: 1.25, dc: '#e6e4dc' }, containers: { fridge: 1, counter: 2.5, cabinet: 1.5, trash: 0.6 }, decor: ['table', 'stove'], center: 'table' },
  living: { floor: 'planks', wall: '#c8b898', fin: { paper: 'paperStripe' }, containers: { bookshelf: 1, tv: 0.8, dresser: 0.5 }, decor: ['sofa', 'armchair', 'rug', 'lamp'], center: 'coffeetable' },
  bedroom: { floor: 'carpet', wall: '#b8c0b0', fin: { paper: 'paperFloral' }, containers: { wardrobe: 1, dresser: 1, desk: 0.4 }, decor: ['bed', 'nightstand', 'rug'] },
  bathroom: { floor: 'checker', wall: '#e0e4e0', fin: { dado: 'wallTiles', dh: 1.6, dc: '#d6e2e0' }, containers: { medcab: 1 }, decor: ['toilet', 'tub', 'sink'] },
  garage: { floor: 'concrete', wall: '#a8a49a', containers: { toolrack: 1.5, toolchest: 1, shelf: 0.5, crate: 0.6 }, decor: ['workbenchDecor'], car: 0.7 },
  office: { floor: 'carpet', wall: '#c8ccc4', containers: { desk: 2, filing: 1.5, bookshelf: 0.5, server: 0.3 }, decor: ['chair', 'plant'] },
  storeroom: { floor: 'concrete', wall: '#b0aca0', containers: { crate: 2, shelf: 1.5, pallet: 0.5 }, decor: ['boxes'] },
  sales: { floor: 'linoleum', wall: '#d8d4c4', aisles: 'shelf', containers: { register: 1, fridge: 0.8 }, decor: [] },
  hardware: { floor: 'concrete', wall: '#c4bca8', aisles: 'toolrack', containers: { register: 1, toolchest: 1, chemshelf: 0.6 }, decor: [] },
  pharmacy: { floor: 'linoleum', wall: '#e4e8e4', fin: { dado: 'wallTiles', dh: 1.2, dc: '#e4e8e6' }, aisles: 'shelf', containers: { register: 1, medcab: 3, safe: 0.3 }, decor: [] },
  diner: { floor: 'checker', wall: '#c8a890', fin: { dado: 'planks', dh: 1.0, dc: '#9a7050' }, containers: { register: 1, cabinet: 1 }, decor: ['booth', 'booth', 'booth', 'counterDecor'] },
  ward: { floor: 'linoleum', wall: '#d8e4e4', fin: { dado: 'wallTiles', dh: 1.3, dc: '#c6dad2' }, containers: { medcab: 1.5, locker: 0.6 }, decor: ['hospitalBed', 'hospitalBed', 'curtain'] },
  corridor: { floor: 'linoleum', wall: '#d0d4cc', fin: { dado: 'paint', dh: 1.05, dc: '#7a7a6c' }, containers: { trash: 0.5 }, decor: ['bench'] },
  lobby: { floor: 'tiles', wall: '#cfc8b8', fin: { dado: 'planks', dh: 1.0, dc: '#8a6648' }, containers: { desk: 1, register: 0.4 }, decor: ['bench', 'plant', 'chair'] },
  cells: { floor: 'concrete', wall: '#a8aca8', containers: { locker: 0.4 }, decor: ['cellBars', 'cot'] },
  armory: { floor: 'concrete', wall: '#8a9088', containers: { gunlocker: 2.5, locker: 1, milcrate: 0.4 }, decor: [] },
  lockers: { floor: 'tiles', wall: '#b8c0c8', fin: { dado: 'wallTiles', dh: 1.4, dc: '#c6ced6' }, containers: { locker: 3, firelocker: 0.5 }, decor: ['bench'] },
  warehouse: { floor: 'concrete', wall: '#9a968c', aisles: 'pallet', containers: { crate: 3, toolchest: 0.6 }, decor: ['forklift'] },
  classroom: { floor: 'linoleum', wall: '#d8d0b0', fin: { dado: 'paint', dh: 1.0, dc: '#6a7a6a' }, containers: { desk: 1, bookshelf: 1, filing: 0.5 }, decor: ['schoolDesks'] },
  lab: { floor: 'linoleum', wall: '#d8e0e0', fin: { dado: 'wallTiles', dh: 1.2, dc: '#e2e6e6' }, containers: { chemshelf: 2, server: 0.6, filing: 0.6 }, decor: ['labBench'] },
  barracks: { floor: 'concrete', wall: '#7a8068', containers: { locker: 2, milcrate: 1.5 }, decor: ['cot', 'cot'] },
  // tall buildings: the landing on each floor and the roof
  landing: { floor: 'linoleum', wall: '#d0ccc0', containers: { trash: 0.6, filing: 0.3 }, decor: ['bench', 'plant'] },
  surgery: { floor: 'linoleum', wall: '#d0e4e0', fin: { dado: 'wallTiles', dh: 2.0, dc: '#d4e6e2' }, containers: { medcab: 2, chemshelf: 0.8, locker: 0.5 }, decor: ['hospitalBed', 'labBench'] },
  roof: { floor: 'gravel', wall: '#9a968c', containers: {}, decor: [] },
  stairs: { floor: 'concrete', wall: '#b8b4a8', containers: {}, decor: [] },
}

// Location types. size = building footprint (m). layout drives room generation.
// Where the camp is, chosen when it starts. Each site changes what the yard
// gives, how far the city is, how hard the dead come, and the land round it.
// fx: station rate multipliers, forage multipliers (and fish), trips, horde
// size, winter heat, damage to the wall; start: changes to the first stores.
export const SITES = {
  lumber: {
    name: 'The Lumber Yard', short: 'Lumber yard', icon: 'wood',
    desc: 'An old timber yard where the woods meet the north road. Stacks of logs, a saw shed, the forest at your back.',
    pros: ['The yard forages half as much wood again', 'The Lumber Yard works 15% faster', 'A middling drive to the city'],
    cons: ['Nothing special for food or water'],
    fx: { forage: { wood: 1.5 }, station: { lumber: 1.15 } },
  },
  farm: {
    name: 'Hollis Farm', short: 'Farmstead', icon: 'food',
    desc: 'A farmhouse, barns and a well out past the city limits. Good soil, few of the dead, a long way from anything.',
    pros: ['Farms, coops and goat pens give 25% more', 'Rain collectors and filters give 20% more', 'Hordes come 15% smaller', 'Starts with more food and water'],
    cons: ['Trips to the city take 30% longer, and cost more to make', 'Little scrap: the yard forages 40% less'],
    fx: { station: { farm: 1.25, coop: 1.25, goatpen: 1.25, collector: 1.2, filter: 1.2 }, forage: { scrap: 0.6 }, travel: 1.3, horde: 0.85 },
    start: { food: 30, water: 20, scrap: -25 },
  },
  depot: {
    name: 'Rail Depot', short: 'Industrial', icon: 'metal',
    desc: 'A freight depot on the rail spur by the industrial district: containers, cranes and cracked concrete. Close to everything, including the dead.',
    pros: ['The yard forages twice the scrap, and metal too', 'The Scrap Yard and the Forge work 20% faster', 'Trips to the city are 25% shorter', 'Starts with metal and parts'],
    cons: ['Hordes come 20% bigger', 'Poor soil: farms give 20% less'],
    fx: { station: { scrapyard: 1.2, forge: 1.2, farm: 0.8 }, forage: { scrap: 2, metal: 1.5 }, travel: 0.75, horde: 1.2 },
    start: { metal: 25, parts: 6, food: -15 },
  },
  marina: {
    name: 'Riverside Marina', short: 'Riverside', icon: 'water',
    desc: 'A boatyard on the river bank, the water at your back and the wind off it. Boats on blocks, a jetty, the far shore.',
    pros: ['Collectors and filters give 50% more', 'Fish: people without a job bring in food from the river', 'The river guards one side: the wall takes 15% less damage'],
    cons: ['Cold off the water: winter heating costs 30% more', 'Little timber: the yard forages half the wood'],
    fx: { station: { collector: 1.5, filter: 1.5 }, forage: { wood: 0.5, food: 1 }, heat: 1.3, wall: 0.85 },
    start: { water: 30 },
  },
}
export const LOCATIONS = {
  house: { name: 'House', level: 1, names: ['Maple St. House', 'Birch Lane House', 'Harlow House', 'Duplex on 3rd', 'Corner House', 'Pine Ave. House', 'Elm Row House'], size: [18, 14], wall: '#b9a58a', ext: 'siding', extColor: ['#c8b89a', '#a8b4b8', '#c8a888', '#9aa88a', '#d0c8b0'], layout: 'house', rooms: ['kitchen', 'living', 'bedroom', 'bedroom', 'bathroom', 'garage'], yard: 'house', blurb: 'Kitchens and closets. Food, water and cloth, maybe a garage.' },
  apartment: { name: 'Apartments', level: 1, names: ['Rosewood Apartments', 'Kestrel Flats', 'Elm Court', 'The Carlyle'], size: [26, 18], wall: '#a99c8c', ext: 'brick', layout: 'corridor', rooms: ['lobby', 'kitchen', 'living', 'bedroom', 'bathroom', 'kitchen', 'bedroom', 'living', 'bedroom', 'bathroom'], yard: 'street', tall: { floors: [2, 4], up: [['kitchen', 'living', 'bedroom', 'bathroom', 'bedroom', 'kitchen', 'living', 'bedroom']], roof: 'roof', helipad: 4 }, blurb: 'A block of small flats, two to four floors high. Food, cloth, a little cash.' },
  store: { name: 'Corner Store', level: 1, names: ['Quik Stop', 'Sunny Mart', 'Lucky 24', 'Corner Deli'], size: [18, 14], wall: '#c2b49a', ext: 'brick', layout: 'shop', rooms: ['sales', 'storeroom', 'office', 'bathroom'], yard: 'lot', sign: true, blurb: 'Shelves of snacks and bottled water.' },
  office: { name: 'Office', level: 2, names: ['Brightline Insurance', 'Halvorsen & Co.', 'County Records'], size: [24, 16], wall: '#c8c4b8', ext: 'concrete', layout: 'corridor', rooms: ['lobby', 'office', 'office', 'office', 'office', 'storeroom', 'bathroom'], yard: 'lot', sign: true, tall: { floors: [2, 3], up: [['office', 'office', 'office', 'storeroom', 'office', 'bathroom']], roof: 'roof' }, blurb: 'Two or three floors of desks, filing cabinets and computers: electronics and cash.' },
  diner: { name: 'Diner', level: 2, names: ["Rosie's Diner", 'Route 9 Grill', 'The Blue Plate'], size: [20, 14], wall: '#c9a98f', ext: 'siding', extColor: ['#b8d0c8', '#e0c8a8'], layout: 'shop', rooms: ['diner', 'kitchen', 'storeroom', 'bathroom'], yard: 'lot', sign: true, blurb: 'Walk-in fridges and pantry stock.' },
  gas: { name: 'Gas Station', level: 2, names: ['Petro Plus', 'Gulf Line Fuel', 'Highway 12 Gas'], size: [16, 12], wall: '#bcb3a3', ext: 'concrete', layout: 'shop', rooms: ['sales', 'storeroom', 'garage'], yard: 'forecourt', sign: true, blurb: 'Fuel pumps, snacks and car parts.' },
  hardware: { name: 'Hardware Store', level: 2, names: ["Hank's Hardware", 'Ironside Supply', 'Builders Depot'], size: [24, 18], wall: '#a69a86', ext: 'brick', layout: 'shop', rooms: ['hardware', 'storeroom', 'office', 'garage'], yard: 'lot', sign: true, blurb: 'Wood, metal, parts, chemicals, and the odd blade.' },
  pharmacy: { name: 'Pharmacy', level: 3, names: ['CarePlus Pharmacy', 'Main St. Chemist', 'Wellway Drugs'], size: [18, 14], wall: '#d2cdc2', ext: 'brick', layout: 'shop', rooms: ['pharmacy', 'storeroom', 'office', 'lab'], yard: 'lot', sign: true, blurb: 'Medicine, first aid kits and chemicals.' },
  supermarket: { name: 'Supermarket', level: 3, names: ['FreshWay Market', 'Grand Grocer', 'ValuMart'], size: [32, 22], wall: '#c6bca6', ext: 'concrete', layout: 'shop', rooms: ['sales', 'storeroom', 'storeroom', 'office', 'kitchen', 'bathroom'], yard: 'parking', sign: true, blurb: 'Huge food and water stocks. Big and crowded.' },
  garage: { name: 'Auto Garage', level: 3, names: ["Dale's Auto Body", 'Precision Motors', 'Southside Garage'], size: [26, 18], wall: '#9f9586', ext: 'corrugated', layout: 'shop', rooms: ['garage', 'garage', 'office', 'storeroom'], yard: 'lot', sign: true, blurb: 'Cars to strip, fuel, scrap and parts.' },
  school: { name: 'School', level: 3, names: ['Lincoln Elementary', 'Westbrook High', 'St. Mary\'s School'], size: [32, 22], wall: '#c8b8a0', ext: 'brick', layout: 'corridor', rooms: ['classroom', 'classroom', 'classroom', 'lab', 'office', 'kitchen', 'lockers', 'bathroom'], yard: 'parking', sign: true, tall: { floors: [2, 2], up: [['classroom', 'classroom', 'lab', 'classroom', 'office', 'bathroom', 'storeroom']] }, blurb: 'Two floors of classrooms, a science lab and a cafeteria. Wide hallways.' },
  hospital: { name: 'Hospital', level: 4, names: ['St. Agnes Hospital', 'County General', 'Mercy Medical'], size: [34, 24], wall: '#d8d4cc', ext: 'concrete', layout: 'corridor', rooms: ['lobby', 'ward', 'ward', 'ward', 'pharmacy', 'office', 'lab', 'lockers', 'storeroom'], yard: 'parking', sign: true, zombieTheme: 'hospital', tall: { floors: [3, 4], up: [['ward', 'ward', 'ward', 'storeroom', 'ward', 'bathroom', 'office'], ['surgery', 'ward', 'lab', 'storeroom', 'surgery', 'office', 'ward']], roof: 'roof', helipad: 1 }, blurb: 'Three or four floors of wards with a helipad on the roof. Medicine, first aid, and far too many patients.' },
  firestation: { name: 'Fire Station', level: 4, names: ['Engine Co. 9', 'Station 14', 'Northside Fire Dept.'], size: [28, 20], wall: '#c8a090', ext: 'brick', layout: 'shop', rooms: ['garage', 'lockers', 'kitchen', 'office', 'barracks'], yard: 'lot', sign: true, zombieTheme: 'worker', blurb: 'Axes, first aid, protective gear and fuel.' },
  gunstore: { name: 'Gun Store', level: 4, names: ['Liberty Arms', 'Deadeye Outfitters', 'Ridgeline Firearms'], size: [20, 14], wall: '#8f8578', ext: 'concrete', layout: 'shop', rooms: ['armory', 'sales', 'storeroom', 'office'], yard: 'lot', sign: true, blurb: 'Locked gun racks and ammunition. Bring lockpicks.' },
  warehouse: { name: 'Warehouse', level: 4, names: ['Dockside Warehouse', 'Northgate Logistics', 'Cold Storage 7'], size: [34, 24], wall: '#8e8a82', ext: 'corrugated', layout: 'hall', rooms: ['warehouse', 'office', 'storeroom', 'garage'], yard: 'loading', blurb: 'Pallets of raw materials. A wide open floor.' },
  police: { name: 'Police Station', level: 5, names: ['7th Precinct', 'Harbor PD', 'Central Station'], size: [30, 22], wall: '#9aa0a6', ext: 'concrete', layout: 'corridor', rooms: ['lobby', 'office', 'office', 'cells', 'armory', 'lockers', 'storeroom'], yard: 'parking', sign: true, zombieTheme: 'police', tall: { floors: [2, 2], up: [['office', 'office', 'armory', 'lockers', 'office', 'storeroom']], roof: 'roof' }, blurb: 'Two floors of armor, guns, ammo and radios. Heavily infected.' },
  military: { name: 'Military Checkpoint', level: 5, names: ['Checkpoint Bravo', 'FOB Harlan', 'Quarantine Gate 3'], size: [32, 24], wall: '#6f7560', ext: 'concrete', layout: 'compound', rooms: ['armory', 'barracks', 'barracks', 'storeroom', 'office', 'ward'], yard: 'checkpoint', zombieTheme: 'military', blurb: 'Military crates hold the best gear in the city.' },
}
export const LEVEL_COLORS = ['#7cc36a', '#c8c64a', '#e8a33d', '#e36b3a', '#d8384a']

// ---------------------------------------------------------------- zombies
export const ZOMBIES = {
  walker: { name: 'Walker', hp: 50, speed: 1.25, dmg: 8, rate: 1.3, scale: 1, sight: 6, xp: 4 },
  runner: { name: 'Runner', hp: 34, speed: 3.2, dmg: 6, rate: 0.9, scale: 0.94, sight: 8, xp: 5, build: 0.88 },
  brute: { name: 'Brute', hp: 210, speed: 1.0, dmg: 22, rate: 1.7, scale: 1.25, sight: 5, xp: 14, build: 1.35 },
  crawler: { name: 'Crawler', hp: 40, speed: 0.6, dmg: 10, rate: 1.1, scale: 1, sight: 4, xp: 4, crawl: true },
  armored: { name: 'Riot Walker', hp: 70, speed: 1.15, dmg: 9, rate: 1.3, scale: 1, sight: 6, xp: 8, armor: 0.45 },
  // special infected
  stalker: { name: 'Stalker', hp: 70, speed: 2.4, dmg: 13, rate: 0.85, scale: 0.97, sight: 13, xp: 12, build: 0.82, stalk: true, skin: '#5d6656', desc: 'Keeps to the dark, creeps closer while nobody is looking and lunges from close range.' },
  screamer: { name: 'Screamer', hp: 44, speed: 1.5, dmg: 5, rate: 1.2, scale: 0.95, sight: 11, xp: 11, build: 0.86, scream: true, skin: '#c9c6b2', desc: 'When it sees you it shrieks: every infected nearby comes running, and more arrive from the street.' },
  bloater: { name: 'Bloater', hp: 130, speed: 0.85, dmg: 10, rate: 1.6, scale: 1.12, sight: 5, xp: 13, build: 1.65, burst: true, skin: '#9aa274', desc: 'Swollen with gas. Bursts when it dies, leaving a cloud that burns and infects.' },
  // what drops off the Matron (game/bossdata.js)
  brood: { name: 'Broodling', hp: 22, speed: 1.7, dmg: 6, rate: 0.9, scale: 0.62, sight: 9, xp: 3, crawl: true, skin: '#b8b48a' },
  ...bossZombies(),
}
export function zombieMix(level, theme = null) {
  const m = [
    { t: 'walker', w: 10 },
    { t: 'runner', w: level >= 2 ? 1 + level * 1.2 : 0.4 },
    { t: 'crawler', w: 1.2 },
    { t: 'brute', w: level >= 3 ? level * 0.7 - 1 : 0 },
  ]
  if (theme === 'police' || theme === 'military') m.push({ t: 'armored', w: level * 0.8 })
  if (level >= 2) m.push({ t: 'screamer', w: 0.25 + level * 0.18 })
  if (level >= 2) m.push({ t: 'bloater', w: 0.2 + level * 0.15 })
  if (level >= 3) m.push({ t: 'stalker', w: level * 0.3 - 0.4 })
  return m
}

// Traps left by the survivors who held a place before you. Hidden until
// somebody spots them: scouts from several metres, everyone else only up
// close and not always. Zombies set them off too.
export const TRAPS = {
  tripwire: { name: 'Tripwire alarm', minLevel: 1, w: 3, disarm: 2.5, yield: { parts: 1, scrap: 2 }, desc: 'Tin cans on a wire. Loud enough to wake the street.' },
  beartrap: { name: 'Bear trap', minLevel: 1, w: 2.5, disarm: 3, dmg: 32, hold: 4, yield: { metal: 2, parts: 1 }, desc: 'Steel jaws. Bites deep and holds whoever steps in it.' },
  shotgun: { name: 'Shotgun trap', minLevel: 3, w: 1.6, disarm: 4, dmg: 58, radius: 2.4, yield: { shells: 4, parts: 2, metal: 1 }, desc: 'A sawn-off rigged to a door. One shell, close range.' },
  mine: { name: 'Pipe-bomb trap', minLevel: 4, w: 1.2, disarm: 5, dmg: 95, radius: 4, yield: { gunpowder: 3, parts: 2 }, desc: 'A pressure plate wired to a pipe bomb.' },
}

// What the player can do from above while a horde is on (scenes/hordenight.js).
// cost: goods the factory makes. cd: seconds before it can be used again.
// aim: it is pointed at a spot, r metres across from its middle.
export const POWERS = {
  flare: { name: 'Flare', key: 'z', cost: { flare: 1 }, cd: 20, aim: true, r: 9, dur: 18, desc: 'Lights up the ground for 18 seconds. The dead under it are blinded: half as fast, and every hit does 30% more.' },
  mortar: { name: 'Mortar', key: 'x', cost: { mortar: 1 }, cd: 26, aim: true, r: 4, desc: 'Three bombs on one spot. Clears a crowd, and the pile of bodies they climb on.' },
  overcharge: { name: 'Overcharge', key: 'c', cost: { fuel: 6 }, cd: 60, dur: 12, desc: 'For 12 seconds every machine on the wall works twice as fast and uses nothing.' },
  rally: { name: 'Rally', key: 'v', cost: {}, cd: 75, dur: 10, desc: 'Sound the horn. Everyone who is down gets up and all run to the wall under attack, hitting harder for 10 seconds. Any of the dead inside or on the wall are thrown back.' },
}

export const HORDES = [
  { id: 'small', name: 'Small horde', min: 5, max: 8 },
  { id: 'medium', name: 'Horde', min: 10, max: 15 },
  { id: 'large', name: 'Large horde', min: 18, max: 26 },
  { id: 'huge', name: 'Massive horde', min: 30, max: 42 },
]

// ---------------------------------------------------------------- goals
export const GOALS = [
  { id: 'assignFarm', text: 'Assign a survivor to the Farm Plot', reward: { cash: 40 } },
  { id: 'buildFilter', text: 'Build a Water Filter', reward: { wood: 20, metal: 10 } },
  { id: 'firstRun', text: 'Send a squad on a supply run', reward: { cash: 60 } },
  { id: 'buildLumber', text: 'Build a Lumber Yard or Scrap Yard', reward: { parts: 4 } },
  { id: 'buildForge', text: 'Build a Forge to smelt scrap into metal', reward: { metal: 20 } },
  { id: 'surviveHorde', text: 'Survive your first horde', reward: { pammo: 60, meds: 3 } },
  { id: 'recruit', text: 'Recruit a new survivor', reward: { food: 25 } },
  { id: 'craft', text: 'Craft an item at any bench', reward: { cash: 80 } },
  { id: 'expand', text: 'Expand the camp', reward: { cash: 150, wood: 40 } },
  { id: 'loot3', text: 'Loot a level 3 location', reward: { parts: 10 } },
  { id: 'chemlab', text: 'Build a Chemistry Lab and an Ammo Press', reward: { chemicals: 10 } },
  { id: 'generator', text: 'Build a Generator', reward: { fuel: 20 } },
  { id: 'automate', text: 'Automate a station with a module and power', reward: { cash: 250 } },
  { id: 'master', text: 'Craft a Masterwork item', reward: { cash: 200, parts: 10 } },
  { id: 'rescue', text: 'Answer a distress call and bring the survivor home', reward: { cash: 150 } },
  { id: 'pop10', text: 'Grow the camp to 10 survivors', reward: { cash: 250 } },
  { id: 'fence2', text: 'Upgrade the perimeter to a Log Palisade', reward: { pammo: 80 } },
  { id: 'day7', text: 'Survive 7 days', reward: { cash: 300, parts: 15 } },
  { id: 'expandAll', text: 'Expand the camp in every direction', reward: { cash: 500 } },
  { id: 'loot5', text: 'Loot a level 5 location', reward: { cash: 400 } },
  { id: 'pop20', text: 'Grow the camp to 20 survivors', reward: { cash: 600 } },
  { id: 'day30', text: 'Survive 30 days', reward: { cash: 1500 } },
]
