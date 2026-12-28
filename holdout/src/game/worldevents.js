// Things that happen to a camp whether it is ready or not. One at a time,
// every couple of days: weather with teeth, people at the gate, a fire, a
// fever. Each shows in the camp, each asks for a decision, and each decision
// costs something or comes back later.
//
// S.ev: { cur, next, last, fx, later }
//   cur   { id, kind, at, until, stage, pick, chose, ... }: what is on now
//   fx    [{ k, v, until, name }]: what still hangs over the camp (state.js)
//   later [{ kind, at, ... }]: what comes back
// A decision is only ever `cur.pick = id`. Whoever runs the clock pays for
// it and works out what follows, so a friend's word counts like anybody's.
import { S, NET, day, hour, log, gain, pay, canAfford, addItem, addMoraleEvent, fenceMax, survivorStats, campTier, canFight, makeSurvivor, bedCount } from './state.js'
import { DAY_MIN, STATIONS, ITEMS, RES } from './data.js'
import { bus, uid, pick, rint, rand, chance, clamp, weighted } from '../core/util.js'

const HR = 60
const ok = () => S.survivors.filter((s) => s.status === 'ok')
const fighters = () => ok().filter((s) => canFight(s))
const names = (l) => l.map((s) => s.first).join(l.length === 2 ? ' and ' : ', ')
const tierK = () => 1 + campTier() * 0.35
const r5 = (v) => Math.max(5, Math.round(v / 5) * 5)

export function evState() {
  return (S.ev ||= { cur: null, next: null, last: {}, fx: [], later: [] })
}
export const eventNow = () => S?.ev?.cur || null
function addFx(name, fx, days) {
  const E = evState()
  for (const [k, v] of Object.entries(fx)) E.fx.push({ k, v, until: S.time + days * DAY_MIN, name })
}
function dropFx(name) {
  const E = evState()
  E.fx = E.fx.filter((f) => f.name !== name)
}
function lose(res) {
  const out = {}
  for (const [k, v] of Object.entries(res)) {
    const n = Math.min(Math.floor(S.res[k] || 0), Math.round(v))
    if (n <= 0) continue
    S.res[k] -= n
    out[k] = n
  }
  return out
}
const lostText = (o) =>
  Object.entries(o)
    .map(([k, v]) => `${v} ${RES[k].name.toLowerCase()}`)
    .join(', ') || 'nothing much'
function hurtSome(list, n, frac) {
  const hit = []
  const pool = [...list]
  while (pool.length && hit.length < n) hit.push(pool.splice(Math.floor(Math.random() * pool.length), 1)[0])
  for (const s of hit) {
    const max = survivorStats(s).maxHp
    s.hp = Math.max(1, s.hp - max * frac)
    if (s.hp < max * 0.3) s.status = 'injured'
  }
  return hit
}

// ---------------------------------------------------------------- the nine
// warn: hours of notice. hrs: how long it stays. w: how likely (0: not now).
// start/hit/end run on the camp's clock. choices(e): what can be said to it;
// go(e) is what follows, returning a line for the log. keep: the event stays
// on after this choice.
export const EVENTS = {
  storm: {
    name: 'A storm is coming',
    on: 'The storm',
    icon: 'bolt',
    warn: 8,
    hrs: 7,
    w: () => 1.1,
    text: () => 'The birds went quiet an hour ago and the sky over the river is the wrong colour. Anything loose will be in the next county by morning.',
    onText: () => 'It is on top of the camp: rain sideways, thunder in the walls, and the roads under water.',
    choices: () => [
      { id: 'tie', name: 'Tie everything down', cost: { wood: 25, cloth: 8 }, note: 'Nothing is lost, and the barrels fill.', keep: true, go: (e) => ((e.tied = true), 'Everything that could move was tied to something that could not.') },
      { id: 'ride', name: 'Ride it out', note: 'The wall and the stores take what comes.', keep: true, go: () => 'The camp decided to sit it out.' },
    ],
    hit(e) {
      S.weather = { type: 'rain', until: e.until }
      bus.emit('weather', 'rain')
      addFx('The storm', { travel: 1.35, ...(e.tied ? {} : { work: 0.85 }) }, (e.until - S.time) / DAY_MIN)
      log(e.tied ? 'The storm hit. The ropes are holding.' : 'The storm hit. Something large went past the bunkhouse.', e.tied ? 'story' : 'bad')
    },
    end(e) {
      gain({ water: 40 })
      if (e.tied) {
        addMoraleEvent('Stood up to the storm', 5, 1.5)
        return ['The storm has passed. Every rope held, and the barrels are full.', 'good']
      }
      const mx = fenceMax()
      let n = 0
      S.fence.hp = S.fence.hp.map((h) => (chance(0.3) ? (n++, Math.max(mx * 0.1, h - mx * rand(0.25, 0.5))) : h))
      const gone = lose({ wood: S.res.wood * 0.12, food: S.res.food * 0.08, cloth: S.res.cloth * 0.12 })
      gain({ scrap: 25 })
      return [`The storm has passed. ${n} stretches of the wall are damaged and it took ${lostText(gone)}. It left some scrap.`, 'bad']
    },
  },

  fog: {
    name: 'Dead fog',
    icon: 'fog',
    hrs: 14,
    w: () => 0.9,
    text: () => 'It came up off the river before dawn and it is not lifting. From the gate you cannot see the road. You can hear feet on it, though.',
    choices: () => [
      { id: 'fires', name: 'Light fires along the wall', cost: { wood: 20, fuel: 3 }, note: 'Everyone on the wall can see to shoot.', keep: true, go: () => (dropFx('Dead fog'), 'Fires went up along the wall. The fog glows.') },
      { id: 'dark', name: 'Go dark and quiet', note: 'Hard to shoot, but the next horde may walk right past: a quarter smaller.', keep: true, go: (e) => (addFx('Quiet in the fog', { horde: 0.75 }, 1.2), shrinkRaid(0.75), 'Lamps out. Nobody above a whisper until it lifts.') },
    ],
    start(e) {
      S.weather = { type: 'fog', until: e.until }
      bus.emit('weather', 'fog')
      addFx('Dead fog', { aim: 0.72 }, (e.until - S.time) / DAY_MIN)
    },
    end: () => ['The fog lifted. The road is empty. It was not empty an hour ago: look at the mud.', 'story'],
  },

  caravan: {
    name: 'The Long Haulers',
    icon: 'truck',
    hrs: 18,
    w: () => 1.2,
    text: () => 'A lorry with a family’s whole life roped to the top has pulled up outside the gate. They trade, they gossip, and they are gone by tomorrow.',
    start(e) {
      e.offers = haulerOffers()
      e.sold = []
    },
    choices: (e) => [
      ...e.offers.map((o, i) => ({ id: 'o' + i, name: offerName(o), cost: { cash: o.price }, note: o.item ? ITEMS[o.item].desc || 'Hard to find in the city.' : `About ${Math.round((1 - o.price / o.usual) * 100)}% under the market.`, keep: true, done: e.sold.includes(i), go: () => (e.sold.push(i), o.item ? addItem(o.item, { q: 2, cond: 100 }) : gain({ [o.res]: o.n }), `Traded with the Long Haulers: ${offerName(o).toLowerCase()} for $${o.price}.`) })),
      { id: 'tea', name: 'Boil some water and swap stories', cost: { water: 8, food: 5 }, note: 'Morale +5 for two days, and they mark something on your map.', keep: true, done: !!e.tea, go: () => ((e.tea = true), addMoraleEvent('Stories from the road', 5, 2), haulerTip()) },
    ],
    end: () => ['The Long Haulers pulled out at first light. They left the fire tidy.', 'story'],
  },

  fire: {
    name: 'Fire!',
    icon: 'ember',
    hrs: 4,
    urgent: true,
    w: () => (S.weather.type === 'rain' || S.weather.type === 'snow' || S.survivors.some((s) => s.status === 'mission') || !burnable().length ? 0 : 0.9),
    text: (e) => `The ${stName(e)} is burning. It will be through the roof in minutes, and it is not the only thing in here made of wood.`,
    start(e) {
      const st = pick(burnable())
      e.st = st.id
      st.fire = true
      return `Fire in the ${STATIONS[st.type].name}!`
    },
    choices: () => [
      { id: 'water', name: 'Bucket line', cost: { water: 20 }, note: 'Out in minutes. The station is back at work straight away.', go: (e) => (putOut(e, 0), addMoraleEvent('Put the fire out together', 5, 1.5), `A bucket line saved the ${stName(e)}.`) },
      { id: 'cloth', name: 'Wet blankets and boots', cost: { cloth: 8 }, note: 'Out, but it is hot work: somebody may get burned, and the station needs half a day.', go: (e) => { putOut(e, 0.5); const b = chance(0.5) ? hurtSome(ok(), 1, 0.3) : []; return `The fire in the ${stName(e)} was beaten out.${b.length ? ` ${names(b)} got burned doing it.` : ''}` } },
      { id: 'burn', name: 'Keep it from spreading', note: 'Let that one go: the station is out for a day and a half, and what was in it is lost.', go: (e) => burnDown(e, false) },
    ],
    end: (e) => [burnDown(e, true), 'bad'],
  },

  fever: {
    name: 'Fever in the bunks',
    icon: 'meds',
    hrs: 44,
    w: () => (S.survivors.length >= 6 ? 0.8 : 0),
    text: (e) => `${names(e.who.map((id) => S.survivors.find((s) => s.id === id)).filter(Boolean)) || 'Half a bunkhouse'} went down with it overnight and the rest are coughing. It is not a bite. It is only an ordinary fever, the kind there used to be shops for.`,
    start(e) {
      e.who = hurtSome(ok(), 2, 0.25).map((s) => s.id)
      addFx('Fever', { work: 0.8 }, (e.until - S.time) / DAY_MIN)
    },
    choices: () => [
      { id: 'meds', name: 'Treat everybody', cost: { meds: 2 + Math.ceil(S.survivors.length / 4) }, note: 'Over by tonight.', go: () => (dropFx('Fever'), addMoraleEvent('Nursed through the fever', 4, 1.5), 'Everybody got a dose and an extra blanket. The fever broke by evening.') },
      { id: 'rest', name: 'A day in bed', note: 'Stations at half speed for a day, then it is done.', go: () => (dropFx('Fever'), addFx('A day in bed', { work: 0.5 }, 1), 'The camp took a day in bed. Somebody read aloud.') },
      { id: 'work', name: 'Work through it', note: 'Stations 20% slower for two days, and somebody will get worse.', keep: true, go: (e) => ((e.pushed = true), 'Everyone was told to work through it.') },
    ],
    end(e) {
      const b = hurtSome(ok(), e.pushed ? 2 : 3, 0.35)
      addMoraleEvent('A long fever', -4, 1.5)
      return [`The fever burned itself out.${b.length ? ` ${names(b)} had the worst of it.` : ''}`, 'bad']
    },
  },

  family: {
    name: 'A family at the wall',
    icon: 'people',
    hrs: 10,
    w: () => 1,
    text: () => 'Four of them with one coat between them: a man, two girls and a grandmother who does the talking. They are not asking to stay. They are asking what you can spare.',
    choices: () => [
      { id: 'feed', name: 'Feed them and point them south', cost: { food: 15, water: 10 }, note: 'They will not forget it.', go: () => (evState().later.push({ kind: 'thanks', at: S.time + rint(3, 5) * DAY_MIN }), addMoraleEvent('Fed a family on the road', 5, 2), 'They ate at the gate and went south with full bottles. The grandmother shook every hand.') },
      { id: 'in', name: 'Let them in for the night', cost: { food: 22, water: 12 }, note: 'They will work for it. Strangers inside the wall, though.', go: shelterNight },
      { id: 'no', name: 'Turn them away', note: 'Morale −5 for two days.', go: () => (addMoraleEvent('Turned a family away', -5, 2), 'They stood there a while after the hatch closed.') },
    ],
    end: () => (addMoraleEvent('Nobody answered them', -4, 1.5), ['The family at the wall gave up waiting. Nobody had gone out to them.', 'bad']),
  },

  gang: {
    name: 'The toll men',
    icon: 'skull',
    hrs: 9,
    w: () => (day() >= 8 && fighters().length >= 3 ? 1 : 0),
    text: (e) => `Six of them on the road with two cars and a flare gun. They say the road is theirs and so is anybody who lives on it. The price is $${e.toll} by tonight. If not, they light flares over your roof until the dead come to see.`,
    start(e) {
      e.toll = r5(110 * tierK() * (1 + (S.stats.tolls || 0) * 0.35))
    },
    choices: (e) => [
      { id: 'pay', name: 'Pay the toll', cost: { cash: e.toll }, note: 'They go. They will be back, and it will cost more.', go: () => ((S.stats.tolls = (S.stats.tolls || 0) + 1), addMoraleEvent('Paid the toll men', -3, 1), 'The toll men counted it twice and drove off laughing.') },
      { id: 'fight', name: 'Meet them on the road', off: fighters().length < 4 ? 'Takes four people fit to fight' : null, note: `${oddsText()} Win, and what is in the cars is yours.`, go: roadFight },
      { id: 'no', name: 'Tell them where to put it', note: 'Every horde for three days is a third bigger.', go: () => flares() },
    ],
    end: () => [flares(), 'bad'],
  },

  herd: {
    name: 'Deer on the road',
    icon: 'deer',
    hrs: 5,
    w: () => (S.weather.type === 'rain' ? 0.3 : 0.9),
    text: () => 'Twenty or more, walking down the middle of the road as if they had the right of way. Nobody has seen that many of anything alive in a long time.',
    choices: () => [
      { id: 'hunt', name: 'Shoot a few', cost: { pammo: 16 }, note: '60 food and 10 cloth. The shots carry: the next horde is a tenth bigger.', go: () => (gain({ food: 60, cloth: 10 }), shrinkRaid(1.1), addMoraleEvent('Venison', 4, 1.5), 'Three deer hang behind the kitchen. The shots will have carried.') },
      { id: 'snare', name: 'Set snares by the ditch', cost: { wood: 8, cloth: 3 }, note: '26 food, and not a sound.', go: () => (gain({ food: 26, cloth: 4 }), 'One in the snare by evening, and the rest never knew.') },
      { id: 'watch', name: 'Just watch them go by', note: 'Morale +7 for two days.', go: () => (addMoraleEvent('The deer on the road', 7, 2), 'Everybody stood on the wall and watched them pass. Nobody said a word for an hour.') },
    ],
    end: () => ['The deer moved on over the hill.', 'story'],
  },

  stars: {
    name: 'The sky is falling',
    icon: 'star',
    hrs: 7,
    w: () => (hour() >= 19 && hour() < 22 && !['rain', 'snow', 'fog'].includes(S.weather.type) ? 2.2 : 0),
    text: () => 'With every light in the city out you can see all of them, and tonight they are coming down: one after another, green and white, right over the camp.',
    start(e) {
      S.weather = { type: 'clear', until: e.until }
    },
    choices: () => [
      { id: 'up', name: 'Wake everyone', note: 'Morale +10 for two days. Tomorrow will start slowly.', keep: true, go: () => (addMoraleEvent('The night the stars fell', 10, 2), addFx('Up all night', { work: 0.85 }, 0.7), 'The whole camp lay on the roofs and counted. They stopped at four hundred.') },
      { id: 'one', name: 'Let the watch have it to themselves', note: 'Morale +4, and everyone sleeps.', keep: true, go: () => (addMoraleEvent('A quiet sky', 4, 1.5), 'The watch had the sky to themselves tonight.') },
    ],
    end: () => ['The last of the falling stars went over before dawn.', 'story'],
  },
}

// ---------------------------------------------------------------- what follows
const stOf = (e) => S.stations.find((s) => s.id === e.st)
const stName = (e) => STATIONS[stOf(e)?.type]?.name || 'station'
const NO_BURN = new Set(['campfire', 'collector', 'filter', 'memorial', 'turret', 'scrapper', 'flamer', 'mender', 'floodlight', 'pedal'])
const burnable = () => S.stations.filter((s) => s.level > 0 && !s.building && !s.fire && !(s.scorch > S.time) && !NO_BURN.has(s.type) && STATIONS[s.type].workers?.[s.level - 1] > 0)
function putOut(e, days) {
  const st = stOf(e)
  if (!st) return
  delete st.fire
  if (days) st.scorch = S.time + days * DAY_MIN
}
function burnDown(e, spread) {
  const st = stOf(e)
  if (!st) return 'The fire burned itself out.'
  const name = stName(e)
  putOut(e, spread ? 2 : 1.5)
  st.buf = { in: {}, out: {} }
  const gone = lose(spread ? { wood: S.res.wood * 0.15, cloth: S.res.cloth * 0.15, food: S.res.food * 0.1 } : {})
  const b = spread ? hurtSome(ok(), 1, 0.35) : []
  addMoraleEvent('The fire', spread ? -7 : -3, 1.5)
  return spread ? `Nobody dealt with the fire. The ${name} is gutted and out for two days, and it took ${lostText(gone)}.${b.length ? ` ${names(b)} was burned.` : ''}` : `The ${name} burned out, but nothing else did. It needs a day and a half of repairs.`
}
function shelterNight() {
  if (chance(0.72)) {
    gain({ wood: 30, scrap: 25, cloth: 10 })
    addMoraleEvent('Children’s voices in camp', 6, 2)
    if (S.survivors.length < bedCount() && !S.recruit.pending && chance(0.45)) {
      const s = makeSurvivor({ quality: 3 })
      S.recruit.pending = { s, expires: S.time + 10 * HR }
      bus.emit('recruit', s)
      return `They mended half the camp’s clothes and stacked wood till dark. In the morning they went south, all but a cousin who caught up with them in the night: ${s.name} would like to stay.`
    }
    evState().later.push({ kind: 'thanks', at: S.time + rint(4, 6) * DAY_MIN })
    return 'They mended half the camp’s clothes and stacked wood till dark. In the morning they went south.'
  }
  const gone = lose({ meds: Math.max(2, S.res.meds * 0.25), pammo: Math.max(10, S.res.pammo * 0.2), food: S.res.food * 0.1 })
  addMoraleEvent('Robbed by guests', -6, 2)
  return `They were gone before the watch changed, and so was ${lostText(gone)}. There was no grandmother. It was a wig.`
}
const strength = () => fighters().reduce((a, s) => { const st = survivorStats(s); return a + (st.dmg / st.rate) * (st.gun ? 1.3 : 0.8) + st.maxHp * 0.12 }, 0)
const roadOdds = () => clamp(0.15 + strength() / (260 * tierK()), 0.2, 0.92)
function oddsText() {
  const o = roadOdds()
  return o > 0.75 ? 'Your people look the stronger.' : o > 0.5 ? 'It could go either way, just about yours.' : o > 0.35 ? 'It would be a hard fight.' : 'They are better armed than you.'
}
function roadFight() {
  const F = fighters()
  if (F.length < 4) return flares()
  if (chance(roadOdds())) {
    const b = hurtSome(F, rint(0, 2), 0.35)
    const loot = { cash: r5(180 * tierK()), fuel: 15, pammo: 40, shells: 12, parts: 8 }
    gain(loot)
    const it = addItem(pick(['revolver', 'shotgun', 'vest', 'machete']), { q: 1, cond: rint(60, 95) })
    S.stats.tolls = 0
    addMoraleEvent('Took the road back', 9, 2)
    return `They were not expecting anyone to walk out and meet them. The road is open, and the cars held $${loot.cash}, fuel, ammunition and a ${ITEMS[it.id].name.toLowerCase()}.${b.length ? ` ${names(b)} got hurt.` : ''}`
  }
  const b = hurtSome(F, 3, 0.6)
  const gone = lose({ cash: (S.res.cash || 0) * 0.3, pammo: S.res.pammo * 0.2 })
  addMoraleEvent('Beaten on the road', -8, 2)
  return `It went badly. ${names(b)} were carried home, and the toll men took ${lostText(gone)}.`
}
function flares() {
  addFx('Flares over the camp', { horde: 1.33 }, 3)
  shrinkRaid(1.33)
  return 'The toll men sent up flares over the camp all night. Everything dead for miles was looking this way.'
}
function shrinkRaid(k) {
  const R = S.nextRaid
  if (R && !R.finale && Number.isFinite(R.count)) R.count = Math.max(3, Math.round(R.count * k))
}
const OFFERS = [['metal', 40], ['plates', 14], ['bolts', 90], ['fuel', 30], ['meds', 8], ['pammo', 90], ['shells', 24], ['rammo', 30], ['parts', 12], ['electronics', 8], ['chemicals', 14], ['food', 60], ['cloth', 40], ['steel', 10], ['wiring', 14]]
function haulerOffers() {
  const k = tierK()
  const pool = [...OFFERS]
  const out = []
  while (out.length < 3) {
    const [res, n0] = pool.splice(Math.floor(Math.random() * pool.length), 1)[0]
    const n = r5(n0 * k)
    const usual = Math.round(RES[res].sell * n * 2.5)
    out.push({ res, n, usual, price: r5(usual * rand(0.5, 0.68)) })
  }
  const rare = Object.keys(ITEMS).filter((id) => ['rare', 'epic'].includes(ITEMS[id].rarity) && ITEMS[id].value)
  if (rare.length) {
    const id = weighted(rare.map((i) => ({ i, w: ITEMS[i].rarity === 'epic' ? 0.35 : 1 }))).i
    out.push({ item: id, usual: ITEMS[id].value * 1.3, price: r5(ITEMS[id].value * rand(0.8, 0.95)) })
  }
  return out
}
export const offerName = (o) => (o.item ? ITEMS[o.item].name : `${o.n} ${RES[o.res].name}`)
// They know things: the horde's whereabouts, or what is in a place.
function haulerTip() {
  const H = S.roamer
  if (H) {
    H.seen = { x: H.x, z: H.z, time: S.time, size: H.size, heading: H.heading || 0, moving: !(H.wait > 0), by: 'the Long Haulers' }
    return 'They passed the great horde on the way in, and marked where on your map.'
  }
  return 'They talked about the coast until the pot was dry.'
}
// What comes back.
const LATER = {
  thanks() {
    const g = { food: 20, meds: 4, parts: 10, cash: r5(140 * tierK()), schematic: 1 }
    gain(g)
    addMoraleEvent('They remembered', 6, 2)
    log('A crate by the gate this morning, and a child’s drawing of the camp: from the family you fed. Medicine, parts, food and $' + g.cash + '.', 'good')
    bus.emit('evBack', { kind: 'thanks' })
  },
}

// ---------------------------------------------------------------- the clock
const GAP = [26, 46]
const FIRST = 4 * DAY_MIN + 10 * HR // the fifth morning
export function startEvent(kind) {
  const D = EVENTS[kind]
  const E = evState()
  if (!D || E.cur) return null
  const e = { id: uid('ev'), kind, at: S.time, until: S.time + (D.warn ? D.warn : D.hrs) * HR, stage: D.warn ? 'warn' : 'on' }
  E.cur = e
  E.last[kind] = day()
  const line = D.start?.(e)
  log(line || `${D.name}. ${D.text(e).split('. ')[0].replace(/\.$/, '')}.`, D.urgent ? 'bad' : 'story')
  bus.emit('evStart', { kind, id: e.id })
  return e
}
function close(e, line, kind) {
  const E = evState()
  if (E.cur !== e) return
  E.cur = null
  E.next = S.time + rint(...GAP) * HR
  if (line) log(line, kind || 'story')
  bus.emit('evEnd', { kind: e.kind, line: line || '', tone: kind || 'story' })
}
// A decision: from anybody in the camp. Returns what is wrong with it, if
// anything is.
export function choose(id) {
  const e = eventNow()
  const c = e && EVENTS[e.kind].choices(e).find((x) => x.id === id)
  if (!c || c.done || c.off) return c?.off || 'Too late for that.'
  if (e.chose && !e.offers) return 'That is decided.'
  if (c.cost && !canAfford(c.cost)) return 'Not enough in store.'
  e.pick = id
  if (NET.role !== 'client') settlePick()
  return null
}
function settlePick() {
  const e = eventNow()
  const id = e?.pick
  if (!id) return
  e.pick = null
  const c = EVENTS[e.kind].choices(e).find((x) => x.id === id)
  if (!c || c.done || c.off || (e.chose && !e.offers) || (c.cost && !pay(c.cost))) return
  if (!e.offers) e.chose = id
  S.stats.events = (S.stats.events || 0) + 1
  const line = c.go(e)
  bus.emit('evPick', { kind: e.kind, pick: id, line })
  if (c.keep) log(line, 'story')
  else close(e, line, 'story')
}
export function tickEvents(threat = 0) {
  if (!S || S.weekly || S.over) return
  const E = evState()
  if (E.fx.length && E.fx.some((f) => f.until <= S.time)) E.fx = E.fx.filter((f) => f.until > S.time)
  for (const st of S.stations) {
    if (st.scorch && st.scorch <= S.time) delete st.scorch
    if (st.fire && E.cur?.st !== st.id) delete st.fire
  }
  for (const l of [...E.later]) {
    if (S.time < l.at) continue
    E.later = E.later.filter((x) => x !== l)
    LATER[l.kind]?.(l)
  }
  const e = E.cur
  if (e) {
    if (e.pick) settlePick()
    if (E.cur !== e || S.time < e.until) return
    const D = EVENTS[e.kind]
    if (!D) return void (E.cur = null)
    if (e.stage === 'warn') {
      e.stage = 'on'
      e.until = S.time + D.hrs * HR
      D.hit?.(e)
      bus.emit('evHit', { kind: e.kind })
      return
    }
    const [line, tone] = D.end?.(e) || []
    // decided already, and only the time had to run out
    return close(e, line, tone)
  }
  if (S.won || S.finale || S.raid) return
  if (E.next == null) E.next = Math.max(S.time + 2 * HR, FIRST)
  if (S.time < E.next) return
  // not on top of a horde
  const R = S.nextRaid
  if (R && R.at - S.time < 3 * HR) return void (E.next = R.at + 5 * HR)
  const pool = Object.entries(EVENTS)
    .filter(([k]) => day() - (E.last[k] ?? -99) >= 8)
    .map(([k, D]) => ({ k, w: D.w() }))
    .filter((x) => x.w > 0)
  if (!pool.length) return void (E.next = S.time + 6 * HR)
  // the night sky is only there at night: wait for it now and then
  startEvent(weighted(pool).k)
}
export const evHours = (e = eventNow()) => (e ? Math.max(0, (e.until - S.time) / HR) : 0)
// Everything still hanging over the camp, for the event window.
export const activeFx = () => (S?.ev?.fx || []).filter((f) => f.until > S.time)
const FXW = {
  work: (v) => `Stations ${pc(v)} ${v < 1 ? 'slower' : 'faster'}`,
  aim: (v) => `Shots from the wall ${pc(v)} worse`,
  horde: (v) => `Hordes ${pc(v)} ${v < 1 ? 'smaller' : 'bigger'}`,
  travel: (v) => `Trips ${pc(v)} ${v < 1 ? 'shorter' : 'longer'}`,
  wall: (v) => `The wall takes ${pc(v)} ${v < 1 ? 'less' : 'more'} damage`,
}
const pc = (v) => `${Math.round(Math.abs(1 - v) * 100)}%`
export const fxText = (f) => (FXW[f.k] || (() => ''))(f.v)
