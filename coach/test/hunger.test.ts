// HUNGER: the pack and its policy, the reference answers with cards, the raid
// timer and notes, pins on the player's own map picture, and what the player
// says to the companion.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { builtInProfile } from '../src/profiles/index.ts'
import { policyFor } from '../src/ui/policy.ts'
import { DEFAULT_SETTINGS } from '../src/core/settings.ts'
import { BANNED_CLAIMS } from '../src/core/profile/schema.ts'
import { allSources, ENEMIES, MAPS, WEAPONS, clean } from '../src/core/hunger/data.ts'
import { hungerAnswer } from '../src/core/hunger/answers.ts'
import { minutesLeft, parseRaidClock, parseRaidNote, raidWarningDue, raidClockLine } from '../src/core/hunger/raid.ts'
import { hungerReply, hungerSaid, mapIdFrom, type HungerCtx } from '../src/core/hunger/companion.ts'
import { isPinBook, makePin, pinDraftIn, pinNamed, pinsWithLoot, readPinCode, pinCode, livePins } from '../src/core/pins.ts'

const NOW = 1_800_000_000_000
const hunger = builtInProfile('hunger')

test('the pack loads; its policy holds live tips and quotes the EULA', () => {
  assert.equal(hunger.name, 'HUNGER')
  const p = policyFor(hunger, { ...DEFAULT_SETTINGS, profileId: 'hunger', profileModeId: 'expedition' })
  assert.equal(p.status, 'needs_publisher_review')
  assert.ok(!p.scope.has('live'), 'no live tips during expeditions')
  assert.equal(p.lookups.size, 0, 'look-ups wait while capturing until the player decides otherwise')
  assert.ok(p.entry?.sources.some((s) => /combine, integrate or align/.test(s.excerpt)))
})

test('the reference: three maps with places and balloon extracts, weapons, enemies, sources', () => {
  assert.deepEqual(MAPS.map((m) => m.name), ['Sarlat Farm', 'Jacques Bridge', 'Sombre Forest'])
  assert.ok(MAPS.every((m) => m.pois.length >= 5 && m.extracts.length >= 5))
  assert.ok(WEAPONS.length >= 30)
  assert.ok(ENEMIES.some((e) => e.name === 'Pale Lady') && ENEMIES.some((e) => e.name === 'Pitchskin'))
  assert.ok(allSources().length >= 50)
  assert.equal(clean('Balloons land [src: 3, 18].'), 'Balloons land.')
})

test('answers: weapons, comparisons, classes, enemies, maps, places, extraction, rules, items, traders, recipes, words, beginners', () => {
  const ask = (q: string) => hungerAnswer(q)!
  assert.equal(ask('tell me about the Brown Betty').card?.type, 'gun')
  assert.equal(ask('Brown Betty vs Jager').card?.type, 'compare')
  assert.match(ask('best muskets').text, /^Rifles in HUNGER, rarest first: /)
  assert.match(ask('how do I beat the Pale Lady').text, /^Pale Lady: .*Weak to: headshots/)
  assert.match(ask('Sarlat Farm').text, /^Sarlat Farm: /)
  assert.match(ask("what's at Gunline Fort").text, /^Gunline Fort \(Sarlat Farm, fort\)/)
  assert.match(ask('how do I extract on Sombre Forest').text, /^Extracting: You leave an expedition by balloon/)
  assert.match(ask('what do I lose when I die').text, /^Death and what you keep:/)
  assert.match(ask('what is a Crude Ampoule').text, /^Crude Ampoule \(medical\)/)
  assert.match(ask('who sells keys').text, /Louis/)
  assert.match(ask('how do I craft crude ammunition').text, /^Crude Ammunition: 1 Fresh Gunpowder/)
  assert.match(ask('what does rat mean').text, /^Rat \/ ratting:/)
  assert.equal(ask("I'm new, how do I start").card?.type, 'guide')
  assert.match(ask('what should I bring to Sombre Forest').text, /^For Sombre Forest \(solo\):/)
  assert.equal(hungerAnswer('what is the capital of France'), null)
  for (const q of ['tell me about the Brown Betty', 'how do I beat the Pale Lady', 'Sarlat Farm', 'how do I extract', 'tips', "I'm new, how do I start"]) assert.doesNotMatch(ask(q).text, BANNED_CLAIMS, q)
  // Each answer is tagged as a look-up of the built-in data.
  assert.equal(ask('Brown Betty vs Jager').lookup, 'guns')
  assert.equal(ask('Sarlat Farm').lookup, 'places')
})

test('the raid clock: said in several ways; warnings at 10, 5, 2 and 1 minutes; stopped on extract', () => {
  assert.equal(minutesLeft(parseRaidClock('raid started', NOW, 30) as never, NOW), 30)
  assert.equal(minutesLeft(parseRaidClock('30 minutes left', NOW, 25) as never, NOW), 30)
  assert.equal(minutesLeft(parseRaidClock('extract in 12', NOW, 25) as never, NOW), 12)
  assert.equal(Math.round(minutesLeft(parseRaidClock('timer says 24:30', NOW, null) as never, NOW) * 60), 24 * 60 + 30)
  assert.equal(parseRaidClock('I extracted', NOW, 25), 'stop')
  assert.equal(parseRaidClock('where is the fort', NOW, 25), null)
  const c = { endsAt: NOW + 11 * 60_000, setAt: NOW }
  assert.equal(raidWarningDue(c, NOW + 50_000, NOW + 70_000), 10)
  assert.equal(raidWarningDue(c, NOW, NOW + 20_000), null)
  assert.match(raidClockLine(c, NOW), /^About 11 min left/)
})

test('raid notes and pins from what the player says', () => {
  assert.deepEqual(parseRaidNote('I saw two players at the windmill', NOW), { id: `note-${NOW.toString(36)}`, kind: 'player', where: 'windmill', text: '2 players', at: NOW })
  assert.equal(parseRaidNote('heard shots by the fort', NOW)?.kind, 'shots')
  assert.equal(parseRaidNote('where is the fort?', NOW), null)
  assert.equal(pinDraftIn('chest in the barn')?.kind, 'chest')
  assert.deepEqual(pinDraftIn('found a gold ring in the manor')?.loot, ['gold ring'])
  assert.equal(pinDraftIn('Pitchskin in the pit')?.label, 'Pitchskin')
  assert.equal(pinDraftIn('where is the chest?'), null)
})

test('pins: kept checked, found by place or by what was found there, shared by code; sightings age out', () => {
  const fort = makePin('hunger', 'sarlat-farm', 0.4, 0.5, 'loot', 'Gunline Fort', NOW, { loot: ['Gold Ring'] })
  const seen = makePin('hunger', 'sarlat-farm', 0.6, 0.2, 'player', '2 players', NOW)
  assert.ok(isPinBook({ version: 1, pins: [fort, seen] }))
  assert.ok(!isPinBook({ version: 1, pins: [{ ...fort, x: 2 }] }))
  assert.equal(pinNamed('the fort', [fort, seen])?.id, fort.id)
  assert.deepEqual(pinsWithLoot('gold rings', [fort, seen]).map((p) => p.id), [fort.id])
  const back = readPinCode(pinCode([fort]), NOW + 1)!
  assert.equal(back[0].label, 'Gunline Fort')
  assert.ok(Math.abs(back[0].x - 0.4) < 0.001)
  assert.deepEqual(livePins([fort, seen], NOW + 3 * 3600_000).map((p) => p.id), [fort.id])
})

test('the companion: said things land on the map at a named pin; questions about the raid, pins and the reference', () => {
  const fort = makePin('hunger', 'sarlat-farm', 0.4, 0.5, 'loot', 'Gunline Fort', NOW)
  const ctx: HungerCtx = { now: NOW, map: 'sarlat-farm', raid: null, raidMinutes: 25, notes: [], pins: [fort], hasPicture: true, party: 1 }
  const seen = hungerSaid('two players at Gunline Fort', ctx)!
  assert.equal(seen.type, 'note')
  assert.ok(seen.type === 'note' && seen.pin?.kind === 'player')
  const chest = hungerSaid('chest at Gunline Fort', ctx)!
  assert.equal(chest.type, 'pin')
  const elsewhere = hungerSaid('chest in the barn', ctx)!
  assert.ok(elsewhere.type === 'place' && /Click where it is/.test(elsewhere.text))
  const raid = hungerSaid('raid started', ctx)!
  assert.ok(raid.type === 'raid' && raid.clock && minutesLeft(raid.clock, NOW) === 25)
  assert.match(hungerReply('how long left', ctx)!.text, /^No raid timer running/)
  assert.match(hungerReply('my pins', ctx)!.text, /^Your pins on Sarlat Farm: 1 good loot/)
  assert.match(hungerReply('Brown Betty vs Jager', ctx)!.text, /^Brown Betty or Jager/)
  assert.equal(mapIdFrom('SOMBRE FOREST'), 'sombre-forest')
})

test('party size: said out loud, set as a preset, and used in the answers', async () => {
  const { parseParty, partyFrom } = await import('../src/core/hunger/raid.ts')
  assert.equal(parseParty("I'm solo"), 1)
  assert.equal(parseParty("we're a duo"), 2)
  assert.equal(parseParty('playing as a trio'), 3)
  assert.equal(parseParty('party of 3'), 3)
  assert.equal(parseParty('me and a friend'), 2)
  assert.equal(parseParty('should I play solo?'), null)
  assert.equal(parseParty("I'm in the raid"), null)
  assert.equal(partyFrom('Duo'), 2)
  assert.equal(partyFrom(undefined), 1)
  const ctx: HungerCtx = { now: NOW, map: 'sarlat-farm', raid: null, raidMinutes: 25, notes: [], pins: [], hasPicture: false, party: 1 }
  const said = hungerSaid("we're a trio", ctx)!
  assert.ok(said.type === 'party' && said.party === 3)
  assert.match(hungerReply('what should I bring to Sombre Forest', { ...ctx, party: 2 })!.text, /^For Sombre Forest \(duo\):/)
  assert.match(hungerReply('how do I extract', { ...ctx, party: 3 })!.card?.type === 'guide' ? 'guide' : '', /guide/)
  assert.match(hungerReply('tips for playing duo', ctx)!.text, /^Duo: queues are split by party size/)
  assert.ok(hungerAnswer("I'm new, how do I start", 1)!.card?.type === 'guide')
})
