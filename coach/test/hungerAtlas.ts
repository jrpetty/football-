// A small made-up atlas of Sombre Forest for the tests (not the fan atlas's data): a few places, the four
// watchtowers of "Along The Watchtowers" with their quest spots, three balloons, a boss, locked doors and containers.
import type { Atlas, AtlasSpot } from '../src/core/hunger/atlas.ts'

const loc = (n: string, x: number, y: number): AtlasSpot => ({ n, c: 'location', x, y })
const box = (n: string, x: number, y: number): AtlasSpot => ({ n, c: 'container', x, y })
const Q = 'Quest.Reynauld.Q01'

export const FOREST: Atlas = {
  version: 1,
  map: 'sombre-forest',
  name: 'Sombre Forest',
  widthM: 1350,
  quests: { [Q]: 'Along The Watchtowers' },
  fetchedAt: '2026-12-01T00:00:00.000Z',
  spots: [
    loc('Black Wood Mill', 0.7, 0.7),
    loc('Pale Quarry', 0.3, 0.65),
    loc('Deadcliff Camp', 0.55, 0.55),
    loc('Constantius Tower', 0.8, 0.5),
    loc('Galerius Tower', 0.5, 0.2),
    loc('Diocletian Tower', 0.2, 0.3),
    loc('Maximian Tower', 0.25, 0.8),
    { n: 'Constantius Watchtower', c: 'quest', x: 0.801, y: 0.501, q: [Q] },
    { n: 'Galerius Watchtower', c: 'quest', x: 0.501, y: 0.201, q: [Q] },
    { n: 'Diocletian Watchtower', c: 'quest', x: 0.201, y: 0.301, q: [Q] },
    { n: 'Maximian Watchtower', c: 'quest', x: 0.251, y: 0.801, q: [Q] },
    { n: 'Extraction balloon', c: 'extract', x: 0.72, y: 0.62 },
    { n: 'Extraction balloon', c: 'extract', x: 0.28, y: 0.72 },
    { n: 'Extraction balloon', c: 'extract', x: 0.5, y: 0.14 },
    { n: 'Pitchskin', c: 'boss', x: 0.32, y: 0.66 },
    { n: 'Locked door (Bronze Key)', c: 'door', x: 0.68, y: 0.71 },
    { n: 'Locked door (Gold Key)', c: 'door', x: 0.51, y: 0.21 },
    box('Flour Sack', 0.7, 0.69),
    box('Munitions Crate', 0.705, 0.7),
    box('Munitions Crate', 0.706, 0.701),
    box('Reinforced Ranged Weapon Chest', 0.71, 0.7),
    box('Bullion Box', 0.8, 0.505),
    box('Armour Chest', 0.5, 0.205),
    box('Small Chest', 0.3, 0.651),
    { n: 'Player spawn', c: 'spawn', x: 0.9, y: 0.9 },
  ],
}
