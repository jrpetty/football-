// The great infected: one at a time, each with a body, a way of fighting and
// a moment when it can be hurt. Numbers and words only, so the rules, the
// fights and the server all read the same page.

// tell: seconds of warning on the ground before it lands. every: seconds
// before it may be used again. weak: how long it is open afterwards.
// shape: circle (at the target or round itself), lane (a straight run), cone.
export const BOSSES = {
  foreman: {
    name: 'The Foreman',
    line: 'He never left the site.',
    icon: 'hammer',
    color: '#e8a040',
    desc: 'The slab he died under grew into his arm. He walks up to a wall and takes it apart.',
    tip: 'When the slab comes down it sticks for a moment. That is when to hit him: the core in his back shows.',
    lairs: ['warehouse', 'hardware', 'office', 'garage'],
    hp: 1500, speed: 1.05, dmg: 30, rate: 2.1, scale: 1.62, build: 1.35, xp: 90, wall: 7,
    moves: [
      { id: 'slam', name: 'Slab', call: 'Get out from under it', shape: 'circle', at: 'front', reach: 3.4, r: 2.7, dmg: 46, wall: 0.42, tell: 1.25, every: 6.5, weak: 2.6 },
      { id: 'hurl', name: 'Rubble', call: 'Scatter', shape: 'circle', at: 'target', min: 4.5, reach: 13, r: 1.9, dmg: 30, wall: 0.12, tell: 1.4, every: 9 },
    ],
    trophy: { name: 'The Foreman’s Fist', fx: { wall: 0.88 }, text: (k) => `The wall takes ${k}% less damage.` },
  },
  bullbar: {
    name: 'Bullbar',
    line: 'It was hit by a truck. The truck stayed.',
    icon: 'truck',
    color: '#d86848',
    desc: 'A grille, a bumper and two headlights grown into something that only knows how to run straight.',
    tip: 'Step off the lane. When it hits something hard it is dazed, and its back is open.',
    lairs: ['gas', 'garage', 'warehouse', 'store', 'diner'],
    hp: 1250, speed: 1.7, dmg: 22, rate: 1.4, scale: 1.45, build: 1.2, xp: 90, wall: 4,
    moves: [
      { id: 'charge', name: 'Charge', call: 'Off the lane', shape: 'lane', at: 'target', min: 3.2, reach: 15, r: 1.15, len: 15, dmg: 44, wall: 0.55, tell: 1.35, every: 8, weak: 3.4, run: 12 },
      { id: 'horn', name: 'Shove', call: 'Back away', shape: 'cone', at: 'front', reach: 2.4, r: 3.2, arc: 1.25, dmg: 26, wall: 0.1, tell: 0.8, every: 5 },
    ],
    trophy: { name: 'The Grille', fx: { travel: 0.9 }, text: (k) => `Trips to the city are ${k}% shorter.` },
  },
  matron: {
    name: 'The Matron',
    line: 'She is never alone for long.',
    icon: 'specimen',
    color: '#a8c860',
    desc: 'What she carries is still growing. It drops off her in litters and comes looking for you.',
    tip: 'She has to stop to bring out a litter, and the sacs open wide. Kill the small ones early.',
    lairs: ['hospital', 'pharmacy', 'apartment', 'supermarket'],
    hp: 1650, speed: 0.95, dmg: 24, rate: 1.9, scale: 1.5, build: 1.5, xp: 95, wall: 4,
    moves: [
      { id: 'litter', name: 'Litter', call: 'Hit the sacs', shape: 'circle', at: 'self', reach: 14, r: 2.2, dmg: 0, tell: 2.4, every: 11, weak: 1.8, open: true, brood: 3 },
      { id: 'spew', name: 'Bile', call: 'Step aside', shape: 'cone', at: 'front', reach: 5, r: 5.6, arc: 0.95, dmg: 24, wall: 0.16, tell: 1.2, every: 7, gas: true },
    ],
    trophy: { name: 'The Jar', fx: { horde: 0.92 }, text: (k) => `Hordes are ${k}% smaller: they will not come near the smell.` },
  },
  choir: {
    name: 'The Choir',
    line: 'Three mouths, one hymn.',
    icon: 'bell',
    color: '#c8b8f0',
    desc: 'Three of them grown together under one robe. When they sing, guns go quiet and the dead run.',
    tip: 'They draw a long breath first. Hurt them enough before the note and they choke on it.',
    lairs: ['school', 'office', 'apartment', 'police'],
    hp: 1350, speed: 1.15, dmg: 20, rate: 1.5, scale: 1.42, build: 0.95, xp: 95, wall: 3,
    moves: [
      { id: 'hymn', name: 'Hymn', call: 'Hurt them before the note', shape: 'circle', at: 'self', reach: 16, r: 9.5, dmg: 6, tell: 2.8, every: 13, weak: 0, open: true, hush: 3, breakAt: 0.07, choke: 4.5 },
      { id: 'lash', name: 'Lash', call: 'Back away', shape: 'cone', at: 'front', reach: 2.8, r: 3.6, arc: 1.5, dmg: 24, wall: 0.1, tell: 0.85, every: 4.5 },
    ],
    trophy: { name: 'Three Masks', add: { morale: 4 }, text: (k) => `Morale settles ${k} points higher: the nights are quiet.` },
  },
  cinder: {
    name: 'The Cinder',
    line: 'The fire went out everywhere but here.',
    icon: 'molotov',
    color: '#ff7a30',
    desc: 'A firefighter who has been burning since the first week. Fire does nothing to him. Rain does.',
    tip: 'After he bursts he has to draw air, and the tank on his back is open. Rain hurts him all the time.',
    lairs: ['firestation', 'gas', 'hardware', 'warehouse'],
    hp: 1400, speed: 1.2, dmg: 24, rate: 1.7, scale: 1.45, build: 1.15, xp: 95, wall: 4, fireproof: true,
    moves: [
      { id: 'pitch', name: 'Pitch', call: 'Scatter', shape: 'circle', at: 'target', min: 3.5, reach: 13, r: 2, dmg: 22, wall: 0.14, tell: 1.3, every: 6, burn: 6 },
      { id: 'flare', name: 'Flare-up', call: 'Get clear', shape: 'circle', at: 'self', reach: 4.2, r: 4.2, dmg: 42, wall: 0.3, tell: 1.6, every: 12, weak: 3.6, burn: 3 },
    ],
    trophy: { name: 'The Helmet That Smoulders', fx: { heat: 0.75 }, text: (k) => `Fires in winter burn ${k}% less.` },
  },
}
export const BOSS_KINDS = Object.keys(BOSSES)
export const BOSS_RULES = {
  firstDay: 9, // not before this morning
  threat: 3.2, // nor in a camp nobody has noticed
  latest: 14, // but by now they always have
  scout: 3, // days from the first sighting to the wall
  gap: [6, 8], // days of peace after one falls
  again: 3, // days before one that was driven off comes back
  mend: 0.12, // of its health, each dawn
  maxRank: 6,
}

// What a zombie's table needs, so a great one can walk like any other.
export const bossZombies = () =>
  Object.fromEntries(
    Object.entries(BOSSES).map(([k, B]) => [k, { name: B.name, hp: B.hp, speed: B.speed, dmg: B.dmg, rate: B.rate, scale: B.scale, sight: 13, xp: B.xp, build: B.build, boss: k, desc: B.desc }]),
  )

export const bossHp = (kind, rank = 1) => Math.round(BOSSES[kind].hp * (1 + 0.38 * (rank - 1)))
export const bossDmg = (rank = 1) => 1 + 0.12 * (rank - 1)

// ---------------------------------------------------------------- trophies
// The first of a kind counts in full, the second and third for less, and
// after that it is one more head on the post.
const DEPTH = [0, 1, 1.5, 1.8]
const depth = (n) => DEPTH[Math.min(3, Math.max(0, n || 0))]
export function trophyFx(T, key) {
  if (!T) return 1
  let v = 1
  for (const [k, n] of Object.entries(T)) {
    const f = BOSSES[k]?.trophy.fx?.[key]
    if (f != null && n) v *= 1 + (f - 1) * depth(n)
  }
  return v
}
export function trophyAdd(T, key) {
  if (!T) return 0
  let v = 0
  for (const [k, n] of Object.entries(T)) v += (BOSSES[k]?.trophy.add?.[key] || 0) * depth(n)
  return v
}
export function trophyText(kind, n = 1) {
  const t = BOSSES[kind].trophy
  const [f] = Object.values(t.fx || {})
  const k = f != null ? Math.round((1 - f) * depth(n) * 100) : Math.round(Object.values(t.add)[0] * depth(n))
  return t.text(k)
}
