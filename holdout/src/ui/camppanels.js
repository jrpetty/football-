// Camp-wide panels: trade, goals, log, the wall, expansions, production and
// stockpiles, power, morale, settings, the gate visitor, reports and menus.
import { screenIs, byHand } from '../core/touch.js'
import { RES, STOCK_KEYS, ITEMS, QUALITY, RARITY, STATIONS, FENCE, EXPANSIONS, GOALS, HORDES, OCCUPATIONS, SKILLS, SKILL_KEYS, TRAITS, SEC_PER_DAY, AMMO_KEYS, MILESTONES } from '../game/data.js'
import {
  S, day, clockStr, gameDur, capOf, bedCount, canAfford, pay, gain, addItem, itemName, fenceMax, repairFenceCost, repairFence, fenceUpgradeCost, upgradeFence,
  expansionCost, startExpansion, expansionAvailable, claimGoal, survivorLevel, perimeter, save, wipeSave, countType, workersOf, survivorStats,
  unlockedBy, msDone, fenceUnlocked, listBackups, restoreBackup, exportSave, importSave, NET, MODES, modeOf } from '../game/state.js'
import { upkeepNeeds, campFlow, stationFlow, power, powerNeed, isAutomated, boilerFuel, sourcePower, solarOutput, windOutput, pedalPower, digesterPower, moraleFactors, dailyNeeds, constructSpeed, raidIntel, threatLevel, isBloodMoonDay, sellMult, buyMult, resSellPrice, acceptRecruit, declineRecruit } from '../game/economy.js'
import { QUALITY as GFXQ } from '../render/pipeline.js'
import { sfx } from '../core/audio.js'
import { volumeControl } from './volume.js'
import { setMusicVolume } from '../core/music.js'
import { fpsOn, setFps } from './fps.js'
import { paceMode, setPace } from '../render/pacer.js'
import { fpPrefs, saveFpPrefs } from '../render/firstperson.js'
import { canFullscreen, isFullscreen, toggleFullscreen } from './fullscreen.js'
import { canNotify, askNotify } from './notify.js'
import { bus, h, fmt, clamp } from '../core/util.js'
import { icon } from './icons.js'
import { bossCard, trophyShelf, bossReport } from './bossui.js'
import { costList, resChip, bar, qualityTag, itemCard, skillRows, traitTags, seg, plural, resIcon } from './common.js'
import { savesHost } from './files.js'
import { exportBook, adoptBook, embersFor } from '../game/legacy.js'
import { canFeedback } from './feedback.js'
import { pulseOn, setPulse, asksNot } from '../net/pulse.js'
import { campVote, FEAST, FUNERAL, holdFeast, holdFuneral } from '../game/events.js'

// ---------------------------------------------------------------- trade
let tradeTab = 'buy'
export function renderMarket(ui) {
  const M = S.market
  const bm = buyMult()
  const sm = sellMult()
  const clerk = S.survivors.find((s) => s.status === 'ok' && OCCUPATIONS[s.occ].fx.market)
  const tabs = seg([['buy', 'Buy'], ['sell', 'Sell goods']], tradeTab, (v) => ((tradeTab = v), ui.refreshPanel()))
  let body
  if (tradeTab === 'buy') {
    const items = (M?.stock || []).filter((x) => x.kind === 'item')
    const res = (M?.stock || []).filter((x) => x.kind === 'res')
    body = [
      h('h3', 'Weapons & gear', h('small', 'New stock every morning')),
      items.length
        ? h(
            'div.igrid',
            items.map((x) => {
              const price = Math.round(x.price * bm)
              return itemCard({ id: x.id, q: x.q, cond: 100, mods: [] }, {
                owner: false,
                price,
                actions: h('button.mini', { disabled: S.res.cash < price, onclick: () => buyItem(ui, x, price) }, 'Buy'),
              })
            }),
          )
        : h('p.note', 'Sold out for today.'),
      h('h3', 'Supplies'),
      h(
        'div.tradelist',
        res.map((x) => {
          const price = Math.round(x.price * bm)
          return h('div.trow', h('span.tr-name', resChip(x.res, x.qty), ' ', RES[x.res].name), h('span.tr-price', resChip('cash', price)), h('button.mini', { disabled: S.res.cash < price, onclick: () => buyRes(ui, x, price) }, 'Buy'))
        }),
      ),
    ]
  } else {
    body = [
      h('p.note', 'Spare goods for cash. Sell items from the Items panel.'),
      h(
        'div.tradelist',
        STOCK_KEYS.filter((k) => S.res[k] >= 1).map((k) => {
          const amt = Math.floor(S.res[k])
          const qtys = [...new Set([1, 10, 50, Math.floor(amt / 2), amt].filter((q) => q >= 1 && q <= amt))].sort((a, b) => a - b)
          return h(
            'div.trow',
            h('span.tr-name', resChip(k, amt), ' ', RES[k].name),
            h('span.tr-price', h('small', `${(RES[k].sell * sm).toFixed(1)} each`)),
            h(
              'span.tr-btns',
              qtys.slice(0, 4).map((q) =>
                h(
                  'button.mini',
                  {
                    onclick: () => {
                      const p = resSellPrice(k, q)
                      S.res[k] -= q
                      gain({ cash: p })
                      sfx('coin')
                      ui.refreshPanel()
                    },
                  },
                  q === amt ? `All ${q}` : `${q}`,
                ),
              ),
            ),
          )
        }),
      ),
    ]
  }
  return ui.frame('Black market', h('span', resChip('cash', S.res.cash), clerk ? h('em.good', ` · ${clerk.first} haggles for you`) : ''), [tabs, ...body], { icon: 'market' })
}
function buyItem(ui, x, price) {
  if (!pay({ cash: price })) return sfx('error')
  addItem(x.id, { q: x.q })
  S.market.stock = S.market.stock.filter((y) => y !== x)
  sfx('coin')
  ui.toast(`Bought ${QUALITY[x.q].id !== 'standard' ? QUALITY[x.q].name + ' ' : ''}${ITEMS[x.id].name}`, 'good')
  ui.refreshPanel()
}
function buyRes(ui, x, price) {
  if (!pay({ cash: price })) return sfx('error')
  const lost = gain({ [x.res]: x.qty })
  S.market.stock = S.market.stock.filter((y) => y !== x)
  sfx('coin')
  if (lost[x.res]) ui.toast(`Storage full: ${Math.round(lost[x.res])} ${RES[x.res].name.toLowerCase()} wasted`, 'bad')
  ui.refreshPanel()
}

// ---------------------------------------------------------------- log
// ---------------------------------------------------------------- wall & land
export function renderFence(ui) {
  const F = FENCE[S.fence.level]
  const mx = fenceMax()
  const hp = S.fence.hp
  const broken = hp.filter((x) => x <= 0).length
  const damaged = hp.filter((x) => x > 0 && x < mx).length
  const { missing, cost } = repairFenceCost()
  const next = FENCE[S.fence.level + 1]
  const body = [
    h('p.desc', 'The wall keeps hordes out while your defenders shoot over it. Every section has to be broken through on its own.'),
    h('section.card', h('h3', F.name, h('small', `${hp.length} m around`)), h('div.kv', h('span', 'Strength per section'), h('b', mx)), h('div.kv', h('span', 'Damaged / broken'), h('b' + (broken ? '.bad' : ''), `${damaged} / ${broken}`)), bar(hp.reduce((a, b) => a + b, 0) / (mx * hp.length || 1), 'hp')),
    h('section.card', h('h3', 'Repairs'), missing > 0 ? h('div.kv', costList(cost), h('button.btn.small', { disabled: !canAfford(cost), onclick: () => (repairFence() ? sfx('build') : sfx('error'), ui.refreshPanel()) }, 'Repair all')) : h('p.note', 'The wall is in perfect shape.')),
  ]
  if (next) {
    const c = fenceUpgradeCost()
    body.push(
      h(
        'section.card',
        h('h3', `Upgrade: ${next.name}`, h('small', `${next.hp} strength`)),
        S.fence.building
          ? [bar(1 - S.fence.building.left / S.fence.building.total, 'build'), h('p.note', 'Free survivors are raising the new wall.')]
          : !fenceUnlocked()
            ? [h('p.note.bad', `Needs the ${MILESTONES[unlockedBy('fence', S.fence.level + 1)].name} milestone (tier ${MILESTONES[unlockedBy('fence', S.fence.level + 1)].tier}). See Progress.`)]
            : [h('p.note', `Cost scales with the length of the wall (${perimeter()} m). Expand first and it costs more; upgrade first and expansions inherit the old wall level.`), h('div.kv', costList(c), h('button.btn.go.small', { disabled: !canAfford(c), onclick: () => (upgradeFence() ? (sfx('build'), ui.toast(`Building the ${next.name}`)) : sfx('error'), ui.refreshPanel()) }, 'Upgrade'))],
      ),
    )
  } else body.push(h('p.note', 'This is the strongest wall you can build.'))
  return ui.frame('The wall', F.name, body, { icon: 'shield' })
}
export function renderExpansion(ui, id) {
  const X = EXPANSIONS.find((e) => e.id === id)
  if (!X) return null
  const st = S.expansions[id]
  const cost = expansionCost(id)
  const sp = constructSpeed()
  const body = [h('p.desc', X.desc)]
  body.push(h('section.card', h('h3', 'The land'), h('div.kv', h('span', 'Adds'), h('b', `${X.side === 'n' || X.side === 's' ? 'a strip along the ' + { n: 'north', s: 'south' }[X.side] : 'a strip along the ' + { e: 'east', w: 'west' }[X.side]} side, 10 m deep`)), h('div.kv', h('span', 'Salvage when cleared'), costList(X.salvage, { have: false }))))
  if (st === 'done') body.push(h('p.note.good', 'Cleared and fenced. Build on it!'))
  else if (st === 'building') body.push(h('section.card', h('h3', 'Clearing'), bar(1 - S.expanding.left / S.expanding.total, 'build'), h('p.note', `About ${gameDur((S.expanding.left / Math.max(0.01, sp)) * 3)} at the current pace. Free survivors do the work.`)))
  else {
    const avail = expansionAvailable(id)
    body.push(
      h(
        'section.card',
        h('h3', 'Expand', h('small', `${X.time}s of work`)),
        !avail ? h('p.note.bad', unlockedBy('exp', id) && !msDone(unlockedBy('exp', id)) ? `Needs the ${MILESTONES[unlockedBy('exp', id)].name} milestone (tier ${MILESTONES[unlockedBy('exp', id)].tier}). See Progress.` : S.expanding ? 'Finish the current expansion first.' : 'Expand the inner strip on this side first.') : null,
        h('p.note', 'The wall moves out to enclose the new land, at its current level. Hordes get a little bigger as the camp grows.'),
        h('div.kv', costList(cost), h('button.btn.go.small', { disabled: !avail || !canAfford(cost) || !!S.expanding, onclick: () => (startExpansion(id) ? (sfx('build'), ui.toast(`Clearing ${X.name}`)) : sfx('error'), ui.refreshPanel()) }, 'Start')),
      ),
    )
  }
  return ui.frame(X.name, `${{ n: 'North', s: 'South', e: 'East', w: 'West' }[X.side]} · ring ${X.ring}`, body, { icon: 'expand' })
}

// ---------------------------------------------------------------- production overview
export function renderProduction(ui) {
  const flow = campFlow()
  const needs = dailyNeeds()
  const groups = [
    ['needs', 'Needs'],
    ['materials', 'Materials'],
    ['components', 'Components'],
    ['ammo', 'Ammunition'],
    ['supplies', 'Supplies'],
    ['project', 'Signal parts'],
    ['vehicle', 'Vehicle parts'],
    ['research', 'Research'],
  ]
  const producers = {}
  const pinfo = power()
  for (const st of S.stations) {
    const f = stationFlow(st, pinfo)
    for (const [k, v] of Object.entries(f)) if (Math.abs(v) > 0.05) (producers[k] ||= []).push(`${STATIONS[st.type].name} ${v > 0 ? '+' : ''}${v.toFixed(1)}`)
  }
  const tables = groups.map(([cat, name]) =>
    h(
      'section.card',
      h('h3', name),
      h(
        'div.stock',
        STOCK_KEYS.filter((k) => RES[k].cat === cat).map((k) => {
          const v = S.res[k]
          const cap = capOf(k)
          const r = flow[k] || 0
          return h(
            'div.srow.click',
            { 'data-tip': `<b>${RES[k].name}</b>${RES[k].desc}${producers[k] ? '<br><em>' + producers[k].join('<br>') + '</em>' : ''}<br><small>Click for the full flow</small>`, onclick: () => ui.openFlow(k) },
            h('span.s-name', { style: { '--c': RES[k].color } }, h('i', { html: resIcon(k) }), RES[k].name),
            spark(S.hist?.res?.[k], cap, RES[k].color),
            h('span.s-amt', fmt(v)),
            h('span.s-cap', bar(v / cap, '', null), h('small', `/ ${fmt(cap)}`)),
            h('span.s-rate' + (r > 0.05 ? '.up' : r < -0.05 ? '.down' : ''), Math.abs(r) < 0.05 ? '—' : `${r > 0 ? '+' : ''}${r.toFixed(Math.abs(r) < 10 ? 1 : 0)}/day`),
          )
        }),
      ),
    ),
  )
  const stations = h(
    'section.card',
    h('h3', 'Stations'),
    h(
      'div.stlist',
      S.stations
        .filter((st) => st.type !== 'campfire')
        .map((st) =>
          h(
            'button.strow' + (st.stalled ? '.stalled' : st.active ? '.active' : ''),
            { onclick: () => ui.openStation(st.id) },
            h('b', STATIONS[st.type].name, h('small', st.level ? ` L${st.level}` : ' (new)')),
            h('span', st.building ? 'Building…' : st.stalled || (st.active ? 'Working' : 'Idle')),
            h('span.w', `${workersOf(st).length}/${STATIONS[st.type].workers[Math.max(0, st.level - 1)] || 0}`, isAutomated(st, pinfo) ? h('i', { html: icon('module'), 'data-tip': 'Automated' }) : null),
          ),
        ),
    ),
  )
  return ui.frame('Camp overview', `Everyone eats ${needs.food.toFixed(1)} food and drinks ${needs.water.toFixed(1)} water a day`, [bottlenecks(ui), upkeepCard(), h('div.cols2', h('div', ...tables.slice(0, 3)), h('div', ...tables.slice(3), stations))], { icon: 'production' })
}
// What keeping the camp standing costs a day, and how long the stock lasts.
function upkeepCard() {
  const up = Object.entries(upkeepNeeds()).filter(([, v]) => v >= 0.01).sort((a, b) => b[1] - a[1])
  const days = (k, v) => (S.res[k] || 0) / Math.max(v, 1e-6)
  const low = up.filter(([k, v]) => days(k, v) < 3)
  return h(
    'section.card.upkeep' + (S.disrepair ? '.bad' : ''),
    h('h3', 'Upkeep', h('small', S.disrepair ? 'in disrepair: everyone works 15% slower' : 'per day')),
    h(
      'div.upk',
      up.map(([k, v]) =>
        h(
          'span.ci' + (days(k, v) < 3 ? '.low' : ''),
          { style: { '--c': RES[k].color }, 'data-tip': `<b>${RES[k].name}</b>${fmt(S.res[k] || 0)} in store: ${days(k, v) > 99 ? 'months' : `${days(k, v).toFixed(1)} days`}` },
          h('i.ic', { html: resIcon(k) }),
          `${v < 10 ? v.toFixed(1) : Math.round(v)} ${RES[k].short || RES[k].name}`,
        ),
      ),
    ),
    h('p.note', S.disrepair ? `Out of ${RES[S.disrepair].name.toLowerCase()}. Restock it and the camp recovers at once.` : low.length ? `Running low: ${low.map(([k]) => RES[k].name.toLowerCase()).join(', ')}. Cloth and medicine mostly come from runs.` : 'Clothes, bedding and bandages wear out; every station needs patching, and upgraded ones and machines need bolts and parts.'),
  )
}
// The last four days of a stock as a little line, scaled to storage.
function spark(arr, cap, color) {
  if (!arr || arr.length < 2) return h('span.spark')
  const W = 64
  const H = 16
  const top = Math.max(cap === Infinity ? 0 : cap, ...arr, 1)
  const pts = arr.map((v, i) => `${((i / (arr.length - 1)) * W).toFixed(1)},${(H - 1 - (v / top) * (H - 2)).toFixed(1)}`)
  const span = Math.round(arr.length / 24)
  return h('span.spark', { 'data-tip': `The last ${span} day${span === 1 ? '' : 's'}: low ${fmt(Math.min(...arr))}, high ${fmt(Math.max(...arr))}`, html: `<svg viewBox="0 0 ${W} ${H}" preserveAspectRatio="none"><polyline points="${pts.join(' ')}" fill="none" stroke="${color}" stroke-width="1.4" stroke-linejoin="round" vector-effect="non-scaling-stroke"/></svg>` })
}
// Stations that are stuck, and why, worst first.
function bottlenecks(ui) {
  const why = (x) => (x.includes('belt') ? 0 : x.startsWith('Missing') ? 1 : x.includes('full') ? 2 : x.includes('No work') || x.includes('Needs a') ? 3 : 4)
  const stuck = S.stations.filter((st) => st.stalled && !st.building && !/at target|stocked|No project|Everything/.test(st.stalled)).sort((a, b) => why(a.stalled) - why(b.stalled))
  const jams = (S.links || []).filter((l) => (l.jam || 0) > 1.5).length
  if (!stuck.length && !jams) return h('section.card.bneck.ok', h('h3', 'Bottlenecks', h('small', 'none')), h('p.note', 'Every station has what it needs.'))
  return h(
    'section.card.bneck',
    h('h3', 'Bottlenecks', h('small', `${stuck.length} station${stuck.length === 1 ? '' : 's'} stuck${jams ? ` · ${jams} belt${jams > 1 ? 's' : ''} backed up` : ''}`)),
    h('div.bnlist', stuck.slice(0, 8).map((st) => h('button.bn', { onclick: () => ui.openStation(st.id) }, h('b', STATIONS[st.type].name), h('span', st.stalled)))),
  )
}
export function renderPower(ui) {
  const p = power()
  const rows = []
  for (const st of S.stations) {
    if (st.level < 1 || st.building) continue
    const D = STATIONS[st.type]
    const name = `${D.name}${D.levels > 1 ? ` L${st.level}` : ''}`
    if (st.type === 'generator' || st.type === 'boiler') {
      const lit = p.srcs.some((x) => x.st === st)
      const k = st.type === 'generator' ? 'fuel' : boilerFuel(st)
      rows.push(h('div.kv', h('span', name, k && lit ? h('small.dim', ` · ${RES[k].name.toLowerCase()}`) : null), lit ? h('b.good', `${fmt(st.out || 0)} of ${fmt(sourcePower(st))}`) : h('b.bad', st.powerOn === false ? 'off' : 'no fuel')))
    }
    if (D.solar) rows.push(h('div.kv', h('span', name), h('b.good', `${(D.solar[st.level - 1] * solarOutput(D.track?.[st.level - 1])).toFixed(1)} of ${D.solar[st.level - 1]}`)))
    if (D.pedal) {
      const pp = pedalPower(st)
      rows.push(h('div.kv', h('span', name, h('small.dim', ` · ${workersOf(st).filter((s) => s.status === 'ok').length} riding`)), h('b' + (pp > 0 ? '.good' : '.bad'), pp > 0 ? `${pp.toFixed(1)}` : 'nobody riding')))
    }
    if (D.gas) rows.push(h('div.kv', h('span', name, h('small.dim', ` · gas ${Math.round((st.fed ?? 0) * 100)}%`)), h('b' + ((st.fed ?? 0) > 0.05 ? '.good' : '.bad'), `${digesterPower(st).toFixed(1)} of ${D.gas[st.level - 1]}`)))
    if (st.type === 'wind') rows.push(h('div.kv', h('span', name), h('b.good', `${(D.wind[st.level - 1] * windOutput()).toFixed(1)} of ${D.wind[st.level - 1]}`)))
    if (st.type === 'battery') rows.push(h('div.kv', h('span', name), h('b', `${fmt(st.charge || 0)} / ${D.store[st.level - 1]} stored${(st.flow || 0) > 0.05 ? ' · charging' : (st.flow || 0) < -0.05 ? ' · supplying' : ''}`)), bar((st.charge || 0) / D.store[st.level - 1], 'prod'))
  }
  const users = S.stations.filter((st) => powerNeed(st) > 0)
  // belts, as one line: how many, what they draw, how many have stopped
  const belts = S.links || []
  const beltsOff = belts.filter((l) => !p.powered.has(l.id)).length
  const beltRow = belts.length
    ? h('div.kv', { 'data-tip': 'Each belt draws a little for every metre: Mk1 0.01, Mk2 0.02, Mk3 0.03 (at least 0.1 a belt). With no power a belt stops.' }, h('span', `Belts (${belts.length})`), h('b' + (beltsOff ? '.bad' : '.good'), `${fmt(p.beltNeed || 0)} ${beltsOff ? `· ${beltsOff} stopped` : '✓'}`))
    : null
  const mix = [['Sun, wind, pedals and gas', p.fromRenew], ['Engines and generators', p.fromFuel], ['Batteries', p.fromBatt]].filter(([, v]) => v > 0.05)
  return ui.frame(
    'Power',
    `${fmt(p.used)} used of ${fmt(p.supply)}`,
    [
      h('section.card', h('h3', 'Sources'), rows.length ? rows : h('p.note', 'No power yet. A Pedal Generator works from the start: someone rides, the lights come on. The Steam Power milestone (tier 1) brings steam engines, salvaged solar panels and solar lamps; biogas, diesel, bigger solar arrays, wind and batteries come later.')),
      mix.length ? h('section.card', h('h3', 'Where it comes from'), mix.map(([t, v]) => h('div.kv', h('span', t), h('b', fmt(v))))) : null,
      h('section.card', h('h3', 'Using power', h('small', `${fmt(p.demand)} wanted`)), beltRow, users.length ? users.map((st) => h('div.kv', h('span', STATIONS[st.type].name), h('b' + (p.powered.has(st.id) ? '.good' : '.bad'), `${fmt(powerNeed(st))} ${p.powered.has(st.id) ? '✓' : STATIONS[st.type].machine ? 'by hand' : STATIONS[st.type].node ? 'stopped' : 'unpowered'}`))) : beltRow ? null : h('p.note', 'Nothing yet. Machines (Fabricator, Machine Shop, labs and benches), automated stations, turrets and floodlights use power.')),
      h('p.note', 'Turrets and floodlights get power first, then belts, splitters and mergers (a belt without power stops), then machines and automated stations in the order they were built. Sun, wind, pedal generators and biogas are used first and charge the batteries with what is left; engines only burn for the rest. A machine without power is hand-cranked at half speed.'),
    ],
    { icon: 'bolt' },
  )
}
export function renderMorale(ui) {
  const f = moraleFactors()
  const target = clamp(f.reduce((a, x) => a + x.v, 0), 0, 100)
  return ui.frame(
    'Morale',
    `${Math.round(S.morale)} now, heading for ${Math.round(target)}`,
    [
      h('section.card', f.map((x) => h('div.kv', h('span', x.text), h('b' + (x.v > 0 ? '.good' : x.v < 0 ? '.bad' : ''), `${x.v > 0 ? '+' : ''}${x.v}`)))),
      h('p.note', 'High morale makes everyone work up to 20% faster; low morale slows them down, and below 18 people start leaving in the night.'),
    ],
    { icon: 'morale' },
  )
}

// ---------------------------------------------------------------- horde intel
function nextBloodMoon() {
  let d = day()
  if (S.time > (d - 1) * 1440 + 22 * 60 + 120) d++
  while (!isBloodMoonDay(d)) d++
  return d
}
export function hordeInfo(ui) {
  const I = raidIntel()
  const defenders = S.survivors.filter((s) => s.status === 'ok')
  const guns = defenders.filter((s) => survivorStats(s).gun).length
  const towers = countType('watchtower')
  const turrets = S.stations.filter((x) => STATIONS[x.type].def && x.level > 0).length
  const body = [
    h('section.card' + (I?.blood ? '.blood' : ''), h('h3', I?.blood ? 'Blood Moon' : 'Next horde'), I ? [h('div.kv', h('span', 'Arrives in'), h('b', gameDur(I.in))), h('div.kv', h('span', 'Size'), h('b', I.known ? `${I.name} · ${I.count} zombies` : 'Unknown')), I.blood ? h('p.note.bad', 'Every seventh night the dead come in force: a bigger horde, tougher and faster.') : null, I.known ? null : h('p.note', 'Build a Watchtower to see how big hordes are before they arrive.')] : h('p', 'No horde on the way.')),
    bossCard(ui),
    h('section.card', h('h3', 'Threat', h('small', `level ${threatLevel().toFixed(1)}`)), h('p.note', 'Hordes grow with what the camp has achieved: milestone tiers, Signal phases, how many live here and how far the walls reach. Time survived adds a little.'), h('div.kv', h('span', 'Next Blood Moon'), h('b', `Day ${nextBloodMoon()}`))),
    h('section.card', h('h3', 'Your defense'), h('div.kv', h('span', 'Wall'), h('b', `${FENCE[S.fence.level].name} · ${fenceMax()} per section`)), h('div.kv', h('span', 'Defenders in camp'), h('b', `${defenders.length} (${guns} with guns)`)), h('div.kv', h('span', 'Watchtowers / wall machines'), h('b', `${towers} / ${turrets}`)), h('div.kv', h('span', 'Ammo'), h('span', AMMO_KEYS.map((k) => resChip(k, S.res[k]))))),
    trophyShelf(ui),
    h('p.note', 'When the horde comes, everyone in camp grabs a weapon. Squads out on a run miss the fight: the camp defends itself without them.'),
  ]
  return ui.frame('Horde', I ? (I.known ? I.name : 'Incoming') : '', body, { icon: 'horde' })
}

// ---------------------------------------------------------------- settings & menus
export function renderSettings(ui) {
  const st = S.settings
  const g = ui.game
  const row = (label, ctl) => h('div.kv', h('span', label), ctl)
  return h(
    'div',
    h('h2', 'Settings'),
    row('Graphics quality', seg(Object.entries(GFXQ).map(([k, q]) => [k, q.label]), st.quality || 'high', (v) => ((st.quality = v), g.applySettings(), ui.closeModal(), ui.openSettings()))),
    row('Tilt-shift focus', seg([[true, 'On'], [false, 'Off']], st.tilt !== false, (v) => ((st.tilt = v), g.applySettings(), ui.closeModal(), ui.openSettings()))),
    screenIs.touch ? null : row('Edge scrolling', seg([[true, 'On'], [false, 'Off']], st.edgePan !== false, (v) => ((st.edgePan = v), g.applySettings(), ui.closeModal(), ui.openSettings()))),
    row(h('span', { 'data-tip': 'When the frame rate drops, draw at a slightly lower resolution to stay smooth, and go back up when it recovers.' }, 'Auto resolution'), seg([[true, 'On'], [false, 'Off']], st.autoRes !== false, (v) => ((st.autoRes = v), g.applySettings(), ui.closeModal(), ui.openSettings()))),
    row(h('span', { 'data-tip': 'Smart: on a fast screen (120 Hz and up) draw every 2nd or 3rd refresh, keeping 60 or more frames a second evenly paced, so the graphics card is not pushed flat out for frames you can hardly tell apart. Every refresh: draw them all.' }, 'Frame rate'), seg([['smart', 'Smart'], ['full', 'Every refresh']], paceMode(), (v) => (setPace(v), ui.closeModal(), ui.openSettings()))),
    h('h4', 'First person'),
    row(h('span', { 'data-tip': 'Behind their eyes, or over their shoulder with them in view. <kbd>T</kbd> swaps while you play.' }, 'Camera'), seg([[false, 'First person'], [true, 'Third person']], !!fpPrefs.third, (v) => (ui.game.fp?.setThird ? ui.game.fp.setThird(v) : ((fpPrefs.third = v), saveFpPrefs()), ui.closeModal(), ui.openSettings()))),
    row(h('span', { 'data-tip': byHand('How far the view turns for a move of the mouse.', 'How far the view turns for a drag of the finger.') }, byHand('Mouse sensitivity', 'Look sensitivity')), seg([[0.5, 'Low'], [0.75, '¾'], [1, 'Normal'], [1.4, '1.4×'], [2, 'High']], fpPrefs.sens, (v) => ((fpPrefs.sens = v), saveFpPrefs(), ui.closeModal(), ui.openSettings()))),
    row(h('span', { 'data-tip': 'How much of the world fits on screen (vertical degrees). Wider sees more at the edges; narrower looks closer.' }, 'Field of view'), seg([[64, 'Narrow'], [74, 'Normal'], [84, 'Wide'], [94, 'Widest']], fpPrefs.fov, (v) => ((fpPrefs.fov = v), saveFpPrefs(), ui.closeModal(), ui.openSettings()))),
    row(byHand('Invert mouse', 'Invert up and down'), seg([[false, 'Off'], [true, 'On']], !!fpPrefs.invert, (v) => ((fpPrefs.invert = v), saveFpPrefs(), ui.closeModal(), ui.openSettings()))),
    row(h('span', { 'data-tip': 'The sway of walking: full, or a little (easier on the stomach).' }, 'Head bob'), seg([[true, 'Full'], [false, 'Low']], fpPrefs.bob !== false, (v) => ((fpPrefs.bob = v), saveFpPrefs(), ui.closeModal(), ui.openSettings()))),
    h('h4', 'Display'),
    row(h('span', { 'data-tip': `Frames a second, how long a frame takes and the worst recent one.${byHand(' F3 turns it on and off.', '')}` }, 'FPS counter'), seg([[true, 'On'], [false, 'Off']], fpsOn(), (v) => (setFps(v), ui.closeModal(), ui.openSettings()))),
    row('Volume', volumeControl(g, { wide: true })),
    row(
      'Music',
      h('input.vol-slider.music-slider', {
        type: 'range',
        min: 0,
        max: 100,
        step: 1,
        value: String(Math.round((S.settings.music ?? 0.5) * 100)),
        'aria-label': 'Music volume',
        oninput: (e) => {
          S.settings.music = +e.target.value / 100
          setMusicVolume(S.settings.music)
        },
        onchange: () => g.applySettings?.(),
      }),
    ),
    canFullscreen() && row('Full screen', seg([[true, 'On'], [false, 'Off']], isFullscreen(), (v) => v !== isFullscreen() && toggleFullscreen(ui).then(() => (ui.closeModal(), ui.openSettings())))),
    row(h('span', { 'data-tip': 'Make the menus, panels and buttons bigger or smaller.' }, 'Interface size'), seg([[0.9, '90%'], [1, '100%'], [1.15, '115%'], [1.3, '130%']], st.uiScale || 1, (v) => ((st.uiScale = v), g.applySettings(), ui.closeModal(), ui.openSettings()))),
    canNotify() ? row(h('span', { 'data-tip': 'A desktop notification when the horde is coming, the horde is here or someone is at the gate, while the game is in a background tab.' }, 'Background alerts'), seg([[true, 'On'], [false, 'Off']], !!st.notify && Notification.permission === 'granted', async (v) => ((st.notify = v && (await askNotify())), v && !st.notify && ui.toast('The browser blocked notifications for this page.', 'bad'), ui.closeModal(), ui.openSettings()))) : null,
    S && ui.game.running && !S.mp ? row(h('span', { 'data-tip': 'The four-step first day in the camp brief, top right.' }, 'First-day guide'), seg([[true, 'On'], [false, 'Off']], !S.guideOff, (v) => ((S.guideOff = !v), (ui.briefSig = null), ui.closeModal(), ui.openSettings()))) : null,
    canFeedback() ? row(h('span', { 'data-tip': 'How far players get, how long they play and script errors, as plain counts. Never who you are or anything about your camp.' }, 'Anonymous play counts'), asksNot() ? h('b', 'Off (your browser asks not to be tracked)') : seg([[true, 'On'], [false, 'Off']], pulseOn(), (v) => (setPulse(v), ui.closeModal(), ui.openSettings()))) : null,
    h('p.note', byHand('Controls: drag or WASD to move, scroll to zoom, right-drag or Q/E to rotate. Space pauses, 1–3 set the speed, 4 skips ahead.', 'Controls: drag to move, pinch to zoom, twist two fingers to turn. Hold anything to see what it is; hold a building to pick it up and move it.')),
    S && ui.game.running ? row(h('span', { 'data-tip': MODES[modeOf()].desc }, 'Game mode'), h('b', `${MODES[modeOf()].name} · ${MODES[modeOf()].short.toLowerCase()}`)) : null,
    S && !S.over && !S.weekly && ui.game.running ? saveSection(ui) : null,
  )
}
// Export, import and the rolling daily backups.
function saveSection(ui) {
  const backups = listBackups()
  const download = async () => {
    sfx('click')
    const name = `holdout-day-${day()}.json`
    const data = exportSave({ legacy: exportBook() })
    // Inside the claude.ai viewer a page cannot download by itself: the
    // viewer offers the file instead. A standalone copy uses a plain link.
    const dl = await savesHost()
    if (dl) {
      try {
        await dl.save({ filename: name, data })
        ui.toast('Save exported', 'good')
      } catch (e) {
        if (e?.code !== 'declined') ui.toast('This view cannot save files. Open the standalone game to export.', 'bad')
      }
      return
    }
    const a = document.createElement('a')
    a.href = URL.createObjectURL(new Blob([data], { type: 'application/json' }))
    a.download = name
    document.body.append(a)
    a.click()
    a.remove()
    setTimeout(() => URL.revokeObjectURL(a.href), 2000)
  }
  const file = h('input', { type: 'file', accept: '.json,application/json', style: { display: 'none' } })
  file.addEventListener('change', async () => {
    const f = file.files?.[0]
    if (!f) return
    const text = await f.text()
    const err = importSave(text)
    if (err) return ui.toast(err, 'bad'), sfx('error')
    try {
      adoptBook(JSON.parse(text).legacy)
    } catch {}
    ui.confirm('Load this camp?', 'Your current camp is replaced by the one in the file.', 'Load', () => location.reload())
  })
  return h(
    'section.savebox',
    h('h3', 'Your camp', h('small', 'Saved in this browser')),
    h('div.kv', h('span', 'Take it with you, or keep a copy'), h('span.btns', h('button.btn.small', { onclick: download }, 'Export save'), h('button.btn.small.ghost', { onclick: () => file.click() }, 'Import'), file)),
    backups.length
      ? h(
          'div.backups',
          h('small', 'Daily backups'),
          backups.map((b, i) =>
            h('div.kv', h('span', `Day ${b.day} · ${b.pop ?? '?'} survivors · ${new Date(b.at).toLocaleString()}`), h('button.mini', { onclick: () => ui.confirm(`Go back to day ${b.day}?`, 'Your camp returns to this backup. Anything since then is lost.', 'Restore', () => (restoreBackup(i) ? location.reload() : ui.toast('Could not restore', 'bad')), { danger: true }) }, 'Restore')),
          ),
        )
      : h('p.note', 'A backup is kept each new day (the last three).'),
  )
}
export function menuModal(ui) {
  const g = ui.game
  return h(
    'div.menu',
    h('h2', 'Holdout'),
    h('p.note', `Day ${day()} · ${plural(S.survivors.length, 'survivor')}`),
    h('button.btn.big', { onclick: () => ui.closeModal() }, 'Resume'),
    NET.role === 'client' ? null : h('button.btn', { onclick: () => (save(), ui.toast('Saved', 'good'), ui.closeModal()) }, 'Save now'),
    S.weekly ? null : h('button.btn', { onclick: () => ui.openInvite() }, NET.role === 'solo' ? 'Play with friends' : 'Invite friends'),
    NET.role === 'solo' ? null : h('button.btn', { onclick: () => (ui.closeModal(), ui.openPlayers()) }, 'Players and chat'),
    S.weekly ? null : h('button.btn', { onclick: () => ui.openLegacy() }, 'Legacy'),
    h('button.btn', { onclick: () => ui.openPhoto() }, 'Take a picture'),
    h('button.btn', { onclick: () => (ui.closeModal(), ui.openManual()) }, 'Field manual'),
    h('button.btn', { onclick: () => (ui.closeModal(), ui.openSettings()) }, 'Settings'),
    canFeedback() ? h('button.btn', { onclick: () => ui.openFeedback() }, 'Send feedback') : null,
    S.weekly ? h('button.btn', { onclick: () => (ui.closeModal(), ui.openWeekly()) }, 'Challenge and leaderboard') : null,
    S.weekly
      ? h('button.btn.ghost', { onclick: () => g.leaveWeekly() }, 'Save and go to the title screen')
      : NET.role === 'solo'
      ? h('button.btn.ghost', { onclick: () => ui.openMoveOn() }, 'Leave for a new camp')
      : h('button.btn.ghost.danger', { onclick: () => ui.confirm(NET.role === 'host' ? 'Close the camp?' : 'Leave the camp?', NET.role === 'host' ? 'Everyone is disconnected. The camp is saved; host it again from the title screen.' : 'Back to the title screen. Join again any time with the code.', NET.role === 'host' ? 'Close camp' : 'Leave', () => g.leaveNet(), { danger: true }) }, NET.role === 'host' ? 'Close the camp' : 'Leave the camp'),
  )
}
export function recruitModal(ui) {
  const p = S.recruit.pending
  const s = p.s
  const beds = bedCount()
  const full = S.survivors.length >= beds
  return h(
    'div.recruit',
    h('h2', 'Someone at the gate'),
    h(
      'div.sheet-head',
      h('img.por.big', { src: ui.game.portrait(s) }),
      h('div.sh-info', h('h3.rname', s.name, h('small', ` · ${s.age}`)), traitTags(s), h('p.perk', h('b', OCCUPATIONS[s.occ].name + ': '), OCCUPATIONS[s.occ].perk), h('div.sh-meta', h('span', `Level ${survivorLevel(s)}`), h('span', `Waits until ${clockStr(p.expires)}`))),
    ),
    skillRows(s),
    full ? h('p.note.bad', `No free bed (${S.survivors.length}/${beds}). Build or upgrade a Bunkhouse to take them in.`) : h('p.note', 'Another mouth to feed, another pair of hands.'),
    // the camp's say: everyone votes, and going against them stings
    p.vote
      ? h(
          'section.card.vote',
          h('h3', 'The camp voted', h('small', `${p.vote.yes} let them in · ${p.vote.no} keep the gate shut`)),
          ...p.vote.lines.slice(0, 6).map((l) => h('div.kv', h('span', l.name), h('small' + (l.yes ? '.good' : '.bad'), `${l.yes ? 'Yes' : 'No'}: “${l.text}”`))),
          p.vote.yes !== p.vote.no ? h('p.note', `Go with them and morale rises a little; overrule them and it drops.`) : h('p.note', 'Split down the middle: it’s your call.'),
        )
      : h('button.btn.ghost.small', { onclick: () => (campVote(p), ui.closeModal(), ui.showRecruit()) }, 'Put it to a vote'),
    h(
      'div.mactions',
      h('button.btn.ghost', { onclick: () => (declineRecruit(), ui.closeModal()) }, 'Turn away'),
      h('button.btn.go', { disabled: full, onclick: () => (acceptRecruit() ? (sfx('levelup'), ui.toast(`${s.first} joined the camp`, 'good')) : null, ui.closeModal()) }, 'Let them in'),
    ),
  )
}
// A feast after a big haul, a funeral for someone lost.
export function happeningModal(ui, e) {
  const feast = e.kind === 'feast'
  const cost = feast ? FEAST : FUNERAL
  const ok = canAfford(cost)
  const close = () => ui.closeModal()
  return h(
    'div.happen',
    h('h2', feast ? 'A big haul came home' : `${e.name} is gone`),
    feast
      ? h('p', 'The runners came back heavy. Eat well tonight, a proper meal round the fire, and the camp will remember it for days.')
      : h('p', `${e.full}. ${e.cause ? e.cause + '.' : ''} A pyre at sundown and a few words: the grief doesn't go, but it's carried together.`),
    h('div.kv', h('span', 'It takes'), costList(cost)),
    h('p.note', feast ? 'Morale +9 for two days.' : 'Halves the blow to morale from their death, and +3 for a day and a half.'),
    h(
      'div.mactions',
      h('button.btn.ghost', { onclick: () => ((e.done = 'declined'), close()) }, feast ? 'Save it' : 'Not now'),
      h('button.btn.go', { disabled: !ok, onclick: () => ((feast ? holdFeast(e) : holdFuneral(e)) ? (sfx('levelup'), ui.toast(feast ? 'A feast tonight' : `The camp said goodbye to ${e.name}`, 'good')) : null, close()) }, feast ? 'Hold the feast' : 'Hold the funeral'),
    ),
  )
}
export function raidReportModal(ui, r) {
  return h(
    'div',
    h('h2', r.won ? 'The wall held' : 'The horde broke through'),
    h('p', `${r.killed ?? r.count} zombies put down${r.waves ? r.won ? ` in ${r.waves} waves` : `, ${r.wave} of ${r.waves} waves in` : ''}.`),
    r.streak >= 5 || r.boom || r.patched ? h('div.statgrid.night', r.streak >= 5 ? h('div.stat', h('span', 'Best streak'), h('b', r.streak)) : null, r.boom ? h('div.stat', h('span', 'By mortar'), h('b', r.boom)) : null, r.patched ? h('div.stat', h('span', 'Wall patched'), h('b', fmt(r.patched))) : null) : null,
    r.got ? h('p', 'Picked up outside: ', costList(r.got, { have: false })) : null,
    bossReport(ui, r.boss),
    r.guns?.length ? h('section.card.guns', h('h3', 'The machines'), r.guns.map((g) => h('div.kv', h('span', `${g.n > 1 ? `${g.n} × ` : ''}${STATIONS[g.type].name}`), h('span.gunrow', h('b', g.mended ? `${fmt(g.mended)} mended` : `${g.kills} put down`), costList(g.used, { have: false }))))) : null,
    r.injured.length ? h('p.bad', `Injured: ${r.injured.join(', ')}`) : h('p.good', 'Nobody was badly hurt.'),
    r.dead.length ? h('p.bad', `Lost: ${r.dead.join(', ')}`) : null,
    Object.keys(r.lost || {}).length ? h('p', 'Stolen: ', costList(r.lost, { have: false })) : null,
    h('div.mactions', r.won ? h('button.btn.ghost', { onclick: () => ui.openPhoto({ line: `Day ${day()} · ${r.killed ?? r.count} put down, the wall held` }) }, 'Take a picture') : null, h('button.btn.go', { onclick: () => ui.closeModal() }, 'Continue')),
  )
}
// How far they pushed it, and what that was worth.
function riskCard(r) {
  const R = r.risk
  const out = r.result === 'extracted'
  const got = [R.extra > 0 && out ? `${R.extra} more supplies than a quiet street would have given` : null, R.prizes?.length && out ? R.prizes.join(', ') : null, R.hit ? `${R.hit} run down on the way out` : null].filter(Boolean)
  return h('section.card.riskrep.s' + R.stage, h('h3', out ? (R.stage >= 2 ? 'You pushed it' : 'In and out') : 'One room too many'), h('div.rr-pips', [0, 1, 2, 3, 4].map((i) => h('i' + (i <= R.stage ? '.on' : '')))), h('b', out ? `Got away at: ${R.name}` : `It got to: ${R.name}`), got.length ? h('ul', got.map((t) => h('li', t))) : null)
}
export function missionReportModal(ui, r) {
  return h(
    'div',
    h('h2', r.title || (r.result === 'extracted' ? 'Back home' : 'The run went wrong')),
    r.text ? h('p', r.text) : null,
    r.cleared ? h('div.card.good', h('b', `${r.loc?.name || 'The place'} is clear`), h('span', `Nothing is left alive inside. ${r.liberation}. Hold it with an outpost and it stays that way.`)) : null,
    r.loot && Object.keys(r.loot).length ? h('section.card', h('h3', 'Brought back'), costList(r.loot, { have: false })) : null,
    r.items?.length ? h('section.card', h('h3', 'Items'), h('div.igrid', r.items.map((it) => itemCard(it, { owner: false })))) : null,
    r.risk && r.risk.stage > 0 ? riskCard(r) : null,
    r.lost?.length ? h('p.bad', `Left behind: ${r.lost.join(', ')}`) : null,
    r.injured?.length ? h('p.bad', `Injured: ${r.injured.join(', ')}`) : null,
    h('div.mactions', h('button.btn.go', { onclick: () => ui.closeModal() }, 'Continue')),
  )
}
// The coast answered: the end of the story (play can go on).
export function victoryModal(ui, held, close) {
  const alive = S.survivors.length
  return h(
    'div.gameover.victory',
    h('div.logo.big', 'THE COAST ANSWERED'),
    h('p', held ? `Dawn on day ${day()}. Headlights on the north road, then a column of armoured trucks from the coast. You held the last night, and the Signal brought them.` : `Dawn on day ${day()}. The camp is in ruins, but the trucks from the coast made it through. Everyone still standing is going home.`),
    h('div.statgrid', h('div.stat', h('span', 'Days'), h('b', day())), h('div.stat', h('span', 'Survivors'), h('b', alive)), h('div.stat', h('span', 'Zombies killed'), h('b', S.stats.kills)), h('div.stat', h('span', 'Supply runs'), h('b', S.stats.runs)), h('div.stat', h('span', 'Hordes held'), h('b', S.stats.raids)), h('div.stat', h('span', 'Recruited'), h('b', S.stats.recruited))),
    S.stats.memorial.length ? h('section.card', h('h3', 'They did not see it'), S.stats.memorial.slice(0, 10).map((m) => h('div.kv', h('span', `${m.name}, ${m.occ}`), h('small', `Day ${m.day} · ${m.cause}`)))) : null,
    h('p.note', S.mp ? null : `This camp is worth ${embersFor().total.toLocaleString('en')} embers to the next one, whenever you move on. `, 'You can stay: the camp keeps going, the dead keep coming, and there is always more to build.'),
    h('div.mactions', h('button.btn.go.big', { onclick: () => close() }, 'Stay with the camp'), h('button.btn.big', { onclick: () => ui.openPhoto({ keep: true }) }, 'Take a picture'), S.mp ? null : h('button.btn.big.ghost', { onclick: () => (close(), ui.openMoveOn()) }, 'Move on to a new camp')),
  )
}
// Every place in the city cleared: the other way the story can end.
export function cityVictoryModal(ui, close) {
  const alive = S.survivors.length
  return h(
    'div.gameover.victory',
    h('div.logo.big', 'THE CITY IS YOURS'),
    h('p', `Day ${day()}. There is nothing left alive in the city that you have not put down. The streets are quiet. People come out of cellars and attics and walk in the open for the first time since it began.`),
    h('div.statgrid', h('div.stat', h('span', 'Days'), h('b', day())), h('div.stat', h('span', 'Survivors'), h('b', alive)), h('div.stat', h('span', 'Zombies killed'), h('b', S.stats.kills)), h('div.stat', h('span', 'Places searched'), h('b', (S.stats.places || []).length)), h('div.stat', h('span', 'Hordes held'), h('b', S.stats.raids)), h('div.stat', h('span', 'Recruited'), h('b', S.stats.recruited))),
    S.stats.memorial.length ? h('section.card', h('h3', 'They did not see it'), S.stats.memorial.slice(0, 10).map((m) => h('div.kv', h('span', `${m.name}, ${m.occ}`), h('small', `Day ${m.day} · ${m.cause}`)))) : null,
    h('p.note', S.mp ? null : `This camp is worth ${embersFor().total.toLocaleString('en')} embers to the next one, whenever you move on. `, 'You can stay: the camp keeps going, and the dead still drift in from beyond the city.'),
    h('div.mactions', h('button.btn.go.big', { onclick: () => close() }, 'Stay with the camp'), h('button.btn.big', { onclick: () => ui.openPhoto({ keep: true }) }, 'Take a picture'), S.mp ? null : h('button.btn.big.ghost', { onclick: () => (close(), ui.openMoveOn()) }, 'Move on to a new camp')),
  )
}
export function gameOverModal(ui) {
  return h(
    'div.gameover',
    h('h2', 'The camp has fallen'),
    h('p', `You held out for ${day()} days.`),
    h('div.statgrid', h('div.stat', h('span', 'Zombies killed'), h('b', S.stats.kills)), h('div.stat', h('span', 'Supply runs'), h('b', S.stats.runs)), h('div.stat', h('span', 'Hordes'), h('b', S.stats.raids)), h('div.stat', h('span', 'Recruited'), h('b', S.stats.recruited))),
    S.stats.memorial.length ? h('section.card', h('h3', 'In memory'), S.stats.memorial.slice(0, 12).map((m) => h('div.memrow', h('div.kv', h('span', `${m.name}, ${m.occ}`), h('small', `Day ${m.day} · ${m.cause}`)), m.last ? h('p.lastword', `“${m.last}”`) : null))) : null,
    h('div.mactions', h('button.btn.go.big', { onclick: () => ui.game.newGame() }, 'Start a new camp')),
  )
}
