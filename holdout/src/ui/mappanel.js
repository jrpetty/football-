// The city map's interface: a top bar (back to camp, the danger legend, the
// clock and horde timer) and the planner: what a location holds and how
// dangerous it is, the drive there, who goes and what they carry.
import { LOCATIONS, ROOMS, CONTAINERS, RES, ITEMS, ZOMBIES, zombieMix, LEVEL_COLORS, OCCUPATIONS, STATIONS, GAME_MIN_PER_SEC, INFECTION, OUTPOST, VEHICLES } from '../game/data.js'
import { COOP_MAX } from '../net/coop.js'
import { playerOf, S, day, clockStr, gameDur, survivorStats, getS, hasFlag, outpostAt, outpostProblem, claimOutpost, outpostYield, outpostUpgradeCost, upgradeOutpost, abandonOutpost, canAfford, travelCost, vehicleOf, vehicleProblem, usableVehicles, pay, canControl, NET, isLooted, lootedUntil, waitText, modeOf, isCleared, placeLeft, isEmptied, liberation, DISTRICTS, canFight } from '../game/state.js'
import { raidIntel } from '../game/economy.js'
import { bossNow, bossAt } from '../game/bosses.js'
import { bossCard } from './bossui.js'
import { reconOf, lastSeen, sendScout, canScout, scoutTime, scoutRisk, stealthOf, scoutOf, locById, HORDE, popOf, basePop } from '../game/recon.js'
import { leadsAt } from '../game/story.js'
import { sfx } from '../core/audio.js'
import { h, fmt, clamp, bus } from '../core/util.js'
import { icon } from './icons.js'
import { resIcon, hpBar, plural, costList, bar } from './common.js'

const MAX_SQUAD = 4
const DISTRICT = { residential: 'Residential streets', commercial: 'Shopping district', downtown: 'Downtown', industrial: 'Industrial zone', park: 'Parkland', military: 'Highway checkpoint' }

// What a location tends to hold, weighted by its rooms and their containers.
export function lootHints(type) {
  const L = LOCATIONS[type]
  const resW = {}
  const itemW = {}
  for (const room of L.rooms || []) {
    const RM = ROOMS[room]
    if (!RM) continue
    const conts = { ...RM.containers }
    if (RM.aisles) conts[RM.aisles] = (conts[RM.aisles] || 0) + 3
    for (const [k, w] of Object.entries(conts)) {
      const C = CONTAINERS[k]
      if (!C) continue
      const tot = C.pool.reduce((a, e) => a + e.w, 0) || 1
      for (const e of C.pool) {
        if (e.r) resW[e.r] = (resW[e.r] || 0) + (w * e.w) / tot
        else if (e.i) itemW[e.i] = (itemW[e.i] || 0) + (w * e.w) / tot
      }
    }
  }
  const res = Object.entries(resW).sort((a, b) => b[1] - a[1]).slice(0, 6).map(([k]) => k)
  const items = Object.entries(itemW).sort((a, b) => b[1] - a[1]).filter(([, w]) => w > 0.05).slice(0, 6).map(([k]) => k)
  return { res, items }
}
export function infectedRange(loc) {
  const L = LOCATIONS[loc.type]
  const area = (L.size[0] * L.size[1]) / 300
  const base = Math.round(4 + loc.level * 3 + area * 0.6)
  return [base, base + 2 + loc.level]
}
// Everything a trip of `dist` metres (one way) costs with a vehicle kind
// and a squad of n: provisions, fuel, minutes each way, what can be stashed.
export function tripInfo(dist, kind, n) {
  const km = dist / 1000
  const V = VEHICLES[kind] || VEHICLES.foot
  const c = travelCost(km, kind, n)
  const min = Math.round((8 + dist / 55) / V.speed)
  const canFood = (S.res.food || 0) >= c.food && (S.res.water || 0) >= c.water
  const canFuel = (S.res.fuel || 0) >= c.fuel
  return { km, kind, V, ...c, min, canFood, canFuel, ok: canFood && canFuel }
}
// Rough fighting strength for the odds estimate.
export function squadPower(s) {
  const st = survivorStats(s)
  const dps = st.dmg / st.rate
  const ammoOk = !st.gun || (S.res[st.ammoType] || 0) > 12
  return (dps * (st.gun ? (ammoOk ? 1.4 : 0.35) : 1) + st.maxHp * 0.15) * (s.hp / st.maxHp) * (s.status === 'ok' ? 1 : 0)
}

export class MapPanel {
  constructor(game, map) {
    this.game = game
    this.map = map
    this.squad = map.squad || (map.squad = new Set())
    this.t = 0
    this.root = document.getElementById('hud')
    this.top = h('div.maptop')
    this.side = h('aside.panel.mplan')
    this.root.append(this.top, this.side)
    this.renderTop()
    this.render()
  }
  destroy() {
    this.top.remove()
    this.side.remove()
  }
  update(dt) {
    this.t += dt
    if (this.t > 1) {
      this.t = 0
      this.renderTop()
    }
  }
  renderTop() {
    const intel = raidIntel()
    this.top.innerHTML = ''
    this.top.append(
      h('button.btn.ghost', { onclick: () => this.game.closeMap(), 'data-tip': 'Back to camp <kbd>Esc</kbd>' }, h('span', { html: icon('gate') }), 'Camp'),
      h('div.mt-title', h('b', 'Ashford'), h('small', 'Danger rises the further you go from camp')),
      h('div.mt-legend', LEVEL_COLORS.map((c, i) => h('span', { style: { '--c': c }, 'data-tip': ['Level 1: houses, flats and corner stores', 'Level 2: offices, diners, gas stations, hardware', 'Level 3: pharmacies, supermarkets, garages, the school', 'Level 4: hospital, fire station, gun stores, warehouses', 'Level 5: police station and the military checkpoint'][i] }, `L${i + 1}`))),
      h('div.mt-clock', h('span', { html: icon(clockStr().slice(0, 2) >= 20 || clockStr().slice(0, 2) < 6 ? 'moon' : 'sun') }), `Day ${day()}`, h('b', clockStr())),
      h('div.mt-res', { 'data-tip': 'Food and water for the trip: every survivor carries provisions, more the further out, and far more on foot.' }, h('i', { html: resIcon('food') }), h('b', fmt(S.res.food || 0)), h('i', { html: resIcon('water') }), h('b', fmt(S.res.water || 0))),
      h('div.mt-res', { 'data-tip': 'Fuel for vehicles: they burn it by the kilometre, there and back.' }, h('i', { html: resIcon('fuel') }), h('b', fmt(S.res.fuel || 0)), h('small', 'fuel')),
      intel ? h('div.mt-horde' + (intel.in < 120 ? '.soon' : ''), h('span', { html: icon('horde') }), h('small', intel.known ? intel.name : 'Horde'), h('b', gameDur(intel.in))) : '',
    )
  }
  render() {
    const P = this.side
    P.innerHTML = ''
    const loc = this.map.sel
    // on a phone the list waits at the foot of the screen; a place opens it
    if (loc !== this.shown) P.classList.toggle('low', !loc), P.classList.remove('tall')
    this.shown = loc
    this.game.ui?.coverLabels()
    if (!loc) return this.renderIndex(P)
    this.renderLoc(P, loc)
  }
  // ---------------------------------------------------------------- index
  renderIndex(P) {
    const evs = (S.events || []).filter((e) => e.expires > S.time)
    const locs = [...this.map.locs.values()].map((L) => L.loc)
    const byLevel = [1, 2, 3, 4, 5].map((lv) => locs.filter((l) => l.level === lv))
    P.append(
      h('div.phead', h('div.pic', { html: icon('map') }), h('div.ptitle', h('h2', 'Supply runs'), h('div.psub', 'Pick a location on the map or from the list'))),
      h(
        'div.pbody',
        h('p.note', 'Level 1 places are near camp and hold food, water and cloth. Level 5 holds guns, armor and radios, and far more of the dead. Every run takes survivors away from their jobs and the wall.'),
        this.sameAgain(locs),
        this.bossCard(locs),
        this.hordeCard(),
        evs.length
          ? h(
              'div.card.evcard',
              h('h3', 'Radio traffic'),
              evs.map((e) => {
                const l = locs.find((x) => x.id === e.locId)
                if (!l) return null
                return h('button.evrow', { onclick: () => this.map.select(l) }, h('span.evk.' + e.kind, e.kind === 'distress' ? 'SOS' : 'DROP'), h('div', h('b', l.name), h('small', e.kind === 'distress' ? `${e.npc?.name || 'Someone'} is trapped inside` : 'Supply crate in the yard')), h('span.evt', gameDur(e.expires - S.time)))
              }),
            )
          : null,
        byLevel.map((list, i) =>
          list.length
            ? h(
                'div.lvgroup',
                h('h3', h('span.lvlbadge', { style: { '--c': LEVEL_COLORS[i] } }, `Level ${i + 1}`), h('small', plural(list.length, 'place'))),
                list
                  .sort((a, b) => a.dCamp - b.dCamp)
                  .map((l) =>
                    h(
                      'button.locrow' + (isLooted(l.id) || isEmptied(l.id) ? '.looted' : '') + (isCleared(l.id) ? '.clear' : ''),
                      { onclick: () => this.map.select(l), onmouseenter: () => ((this.map.hover = l), this.map.refreshMarkers()), onmouseleave: () => ((this.map.hover = null), this.map.refreshMarkers()) },
                      h('b', l.name),
                      h('small', LOCATIONS[l.type].name),
                      placeTag(l),
                    ),
                  ),
              )
            : null,
        ),
      ),
    )
  }
  // The roaming horde: where it was last seen (only a scout can tell), and
  // a way to send someone after it.
  bossCard(locs) {
    const b = bossNow()
    const l = b && locs.find((x) => x.id === b.locId)
    return bossCard(this.game.ui, { map: true, onclick: () => l && this.map.select(l) })
  }
  hordeCard() {
    const seen = lastSeen()
    const out = S.scouts?.find((x) => x.target === 'horde')
    const ago = seen ? S.time - seen.time : null
    return h(
      'div.card.hordecard',
      h('h3', h('span', h('i.inl', { html: icon('skull') }), 'The horde'), h('small', seen ? `last seen ${ago < 60 ? 'within the hour' : `${gameDur(ago)} ago`}` : 'whereabouts unknown')),
      h('p.note', seen ? `About ${seen.size} of them, ${seen.moving ? 'on the move' : 'settled in one place'}, seen by ${seen.by}. It wanders: mostly round the bigger places downtown, sometimes the quiet streets. Anywhere near it is crawling with far more of the dead than usual.` : 'A great mass of the dead wanders the city. Anywhere near it is crawling with far more of them than usual. Nobody knows where it is until somebody goes and looks.'),
      h(
        'div.hordeacts',
        seen ? h('button.btn.small.ghost', { onclick: () => (this.map.lookAtHorde?.(), sfx('click')) }, h('i', { html: icon('eye') }), ' Show on map') : null,
        out ? h('span.dim', `${getS(out.sid)?.first || 'A scout'} is out looking · back in ${gameDur(out.back - S.time)}`) : h('button.btn.small', { onclick: () => this.pickScout('horde') }, h('i', { html: icon('binoculars') }), ' Send someone to find it'),
      ),
    )
  }
  // Scouting a place: what's known, and a button to find out.
  scoutCard(loc) {
    const R = reconOf(loc.id)
    const out = (S.scouts || []).find((x) => x.target === loc.id)
    const seen = lastSeen()
    const near = seen && Math.hypot(seen.x - loc.x, seen.z - loc.z) < HORDE.radius + 120
    const kinds = R?.kinds ? Object.entries(R.kinds).sort((a, b) => b[1] - a[1]).map(([k, n]) => `${n} ${n === 1 ? ZOMBIES[k].name.toLowerCase() : ZOMBIES[k].name.toLowerCase() + 's'}`).join(', ') : ''
    return h(
      'div.card.scoutcard' + (R?.horde ? '.danger' : ''),
      h('h3', h('span', h('i.inl', { html: icon('binoculars') }), 'Scouting'), h('small', R ? `${R.by} · ${R.age < 60 ? 'just now' : `${gameDur(R.age)} ago`}` : 'not scouted')),
      R
        ? h('div', h('p', h('b', `${R.count} infected inside`), R.fresh ? '' : h('em.dim', ' (counts shift every day: this is getting old)')), kinds ? h('p.note', kinds) : null, R.horde ? h('p.note.bad', 'The horde was close by when they looked. Expect far more than usual.') : null, h('p.note.dim', 'The scout drew the floor plan: the squad goes in knowing the rooms.'))
        : h('p.note', 'Send one quiet survivor ahead to watch the place: they count what is inside, draw the floor plan and look out for the horde. It takes hours, and they go alone.'),
      near && !R?.horde ? h('p.note.bad', `The horde was last seen near here ${gameDur(S.time - seen.time)} ago.`) : null,
      out ? h('p.dim', `${getS(out.sid)?.first || 'A scout'} is out there now · back in ${gameDur(out.back - S.time)}`) : h('button.btn.small' + (R?.fresh ? '.ghost' : ''), { onclick: () => this.pickScout(loc.id) }, h('i', { html: icon('binoculars') }), R ? ' Scout it again' : ' Send a scout'),
    )
  }
  // Choose who goes scouting: quiet ones are safer.
  pickScout(target) {
    const ui = this.game.ui
    const list = S.survivors.filter((s) => canScout(s) && canControl(s)).sort((a, b) => stealthOf(a) - stealthOf(b))
    const loc = target === 'horde' ? null : locById(target)
    let close
    close = ui.modal(
      h(
        'div',
        h('h2', loc ? `Who scouts ${loc.name}?` : 'Who goes after the horde?'),
        h('p.note', loc ? 'They go on foot and alone, watch the place for hours and come back with a count, the floor plan and anything they see of the horde. Quiet people are safer: scouts, hunters, anyone with the Quiet trait or a ghillie poncho.' : 'A long day out: they cross the city looking for the horde\'s trail and come back with where it was and which way it was heading. Dangerous.'),
        list.length
          ? h(
              'div.picklist',
              list.map((s) => {
                const t = scoutTime(s, target)
                const r = scoutRisk(s, target)
                const q = stealthOf(s)
                return h(
                  'button.pickrow',
                  {
                    onclick: () => {
                      if (!sendScout(s, target)) return sfx('error')
                      sfx('select')
                      close()
                      ui.toast(`${s.first} is on the way. Back in about ${Math.round(t / 60)} hours.`, 'good')
                      this.render()
                      this.map.refreshMarkers?.()
                    },
                  },
                  h('img.por', { src: this.game.portrait(s) }),
                  h('div.pr-main', h('b', s.name), h('span', `${OCCUPATIONS[s.occ].name}${s.traits.includes('quiet') ? ' · Quiet' : ''}${s.job ? ` · leaves the ${STATIONS[S.stations.find((x) => x.id === s.job)?.type]?.name || 'job'}` : ''}`)),
                  h('div.pr-job', h('span', q < 0.6 ? 'Very quiet' : q < 0.85 ? 'Quiet' : q > 1.15 ? 'Noisy' : 'Average'), h('small', `${Math.round(t / 60)} h · ${Math.round(r * 100)}% risk`)),
                )
              }),
            )
          : h('p.note.bad', 'Nobody is free and well enough to go.'),
      ),
      { actions: [h('button.btn.ghost', { onclick: () => close() }, 'Cancel')] },
    )
  }
  // The last run, one click to set it up again: same place, people, vehicle.
  sameAgain(locs) {
    const R = S.lastRun?.[NET.pid || 'solo']
    const loc = R && locs.find((l) => l.id === R.locId)
    if (!loc) return null
    const ids = R.ids.filter((id) => {
      const s = getS(id)
      return s && s.status === 'ok' && canControl(s) && canFight(s) && !(s.infection >= INFECTION.sick)
    })
    if (!ids.length) return null
    const names = ids.map((id) => getS(id).first)
    return h(
      'button.card.sameagain',
      {
        'data-tip': 'Pick the same place, the same people and the same vehicle. You still check it over before setting out.',
        onclick: () => {
          sfx('click')
          this.squad.clear()
          for (const id of ids) this.squad.add(id)
          this.suggested = true
          if (R.vehId) this.vehId = R.vehId
          this.map.select(loc)
        },
      },
      h('span.sa-ic', { html: icon('repeat') }),
      h('div', h('small', 'Same again'), h('b', loc.name), h('span', names.join(', '))),
    )
  }
  // ---------------------------------------------------------------- one location
  renderLoc(P, loc) {
    const L = LOCATIONS[loc.type]
    const col = LEVEL_COLORS[loc.level - 1]
    const looted = isLooted(loc.id)
    const wait = looted ? waitText(lootedUntil(loc.id) - Date.now()) : ''
    const ev = (S.events || []).find((e) => e.locId === loc.id && e.expires > S.time)
    const hints = lootHints(loc.type)
    const leads = leadsAt(loc.id)
    const [z0, z1] = infectedRange(loc)
    const mix = zombieMix(loc.level, L.zombieTheme)
      .filter((m) => m.w > 0.6)
      .map((m) => ZOMBIES[m.t].name + 's')
    // squad
    const av = S.survivors.filter((s) => s.status !== 'mission' && s.status !== 'outpost' && s.status !== 'scout' && canControl(s))
    const sick = (s) => s.infection >= INFECTION.sick
    for (const id of [...this.squad]) if (!av.find((s) => s.id === id && s.status === 'ok' && !sick(s) && canFight(s))) this.squad.delete(id)
    if (!this.squad.size && !this.suggested) {
      this.suggested = true
      const pickable = av.filter((s) => s.status === 'ok' && !sick(s) && canFight(s)).sort((a, b) => !!a.job - !!b.job || squadPower(b) - squadPower(a))
      for (const s of pickable.slice(0, Math.min(3, Math.max(1, pickable.length - 1)))) this.squad.add(s.id)
    }
    const squad = [...this.squad].map((id) => getS(id)).filter(Boolean)
    // a run with friends: their survivors set out with yours
    const coop = NET.role !== 'solo' ? this.game.coop : null
    const run = coop?.mine?.locId === loc.id ? coop.mine : null
    if (run) coop.setMine([...this.squad])
    const friends = run ? Object.entries(run.roster).filter(([p]) => p !== NET.pid).flatMap(([, ids]) => ids.map(getS).filter(Boolean)) : []
    const party = squad.length + friends.length
    const vid = this.pickVehicle()
    const veh = vid === 'foot' ? null : vehicleOf(vid)
    const T = tripInfo(this.map.routeLen || 1000, veh ? veh.kind : 'foot', Math.max(1, party))
    const pw = squad.reduce((a, s) => a + squadPower(s), 0)
    const threat = ((z0 + z1) / 2) * (6 + loc.level * 4)
    const ratio = pw / threat
    const verdict = !squad.length ? null : ratio > 1.6 ? ['Comfortable', '#8ccf72'] : ratio > 1 ? ['Fair fight', '#c8c64a'] : ratio > 0.6 ? ['Risky', '#eaa53c'] : ['Suicidal', '#ef6a52']
    const left = S.survivors.filter((s) => s.status === 'ok' && !this.squad.has(s.id)).length
    const intel = raidIntel()
    const away = T.min * 2 + 150 + loc.level * 25
    const veh0 = h(
      'div.vehpick',
      [['foot', null], ...(S.vehicles || []).map((v) => [v.id, v])].map(([id, v]) => {
        const k = v ? v.kind : 'foot'
        const why = v ? vehicleProblem(v) : null
        const t = tripInfo(this.map.routeLen || 1000, k, Math.max(1, squad.length))
        return h(
          'button.veh' + (id === vid ? '.on' : '') + (why ? '.off' : ''),
          { disabled: !!why, 'data-tip': `<b>${v ? v.name : 'On foot'}</b>${VEHICLES[k].desc}${why ? `<br><em>${why}</em>` : ''}`, onclick: () => ((this.vehId = id), sfx('click'), this.render()) },
          h('b', v ? v.name : 'On foot'),
          h('small', why ? why.split(':')[0] : `${t.food} food · ${t.water} water${t.fuel ? ` · ${t.fuel} fuel` : ''}`),
          v && !why ? h('i.vcond', { style: { width: `${v.cond}%` } }) : null,
        )
      }),
    )
    const lowAmmo = squad.some((s) => {
      const st = survivorStats(s)
      return st.gun && (S.res[st.ammoType] || 0) < 15
    })
    const rows = av.map((s) => {
      const st = survivorStats(s)
      const on = this.squad.has(s.id)
      const hurt = s.status === 'injured' || sick(s) || !canFight(s)
      const job = s.job ? S.stations.find((x) => x.id === s.job) : null
      const util = s.util && st.utilSlots ? Math.min(st.utilSlots, S.res[s.util] || 0) : 0
      return h(
        'button.sqrow' + (on ? '.on' : '') + (hurt ? '.hurt' : ''),
        {
          disabled: hurt,
          onclick: () => {
            if (on) this.squad.delete(s.id)
            else if (this.squad.size < MAX_SQUAD) this.squad.add(s.id)
            else return sfx('error')
            sfx('click')
            this.render()
          },
        },
        h('img.por', { src: this.game.portrait(s), alt: '' }),
        h(
          'div.sq-main',
          h('div.sq-name', h('b', s.name), h('small', OCCUPATIONS[s.occ].name)),
          h('div.sq-gear', h('span', st.weapon.name + (st.weaponBroken ? ' (broken)' : '')), st.armorItem ? h('span', ITEMS[st.armorItem.id].name) : null, util ? h('span.util', h('i', { html: resIcon(s.util) }), `${RES[s.util].name} ×${util}`) : null),
          h('div.sq-sk', h('span', `MEL ${s.skills.melee}`), h('span', `RNG ${s.skills.ranged}`), h('span', `SCV ${s.skills.scavenge}`), h('span.eye', { 'data-tip': `Sight ${Math.round(st.sight)} m · hearing ${Math.round(st.hearing)} m${st.wallSense ? ` · sees through a wall (${st.wallSense} m)` : ''}` }, h('i', { html: icon('eye') }), `${Math.round(st.sight)} m${st.wallSense ? ' +wall' : ''}`), job ? h('span.job', `leaves ${STATIONS[job.type]?.name || job.type}`) : null),
          hpBar(s),
        ),
        h('span.sq-tick', !canFight(s) ? (s.age < 16 ? 'Too young' : 'Too old') : sick(s) ? 'Too sick' : hurt ? 'Injured' : on ? h('i', { html: icon('check') }) : ''),
      )
    })
    P.append(
      h(
        'div.phead',
        h('span.lvlbadge.big', { style: { '--c': col } }, loc.level),
        h('div.ptitle', h('h2', loc.name), h('div.psub', `${L.name} · ${DISTRICT[loc.lot.district] || ''}`)),
        h('button.x', { onclick: () => this.map.select(null), 'aria-label': 'Close', html: icon('close') }),
      ),
      h(
        'div.pbody',
        h('p.blurb', L.blurb),
        ev ? h('div.card.evbig.' + ev.kind, h('b', ev.kind === 'distress' ? `Distress call: ${ev.npc?.name || 'a survivor'} is trapped inside.` : 'A supply drop came down in the yard.'), h('small', ev.kind === 'distress' ? 'Reach them and get them out: they will join the camp.' : 'Military crates: ammo, meds and gear.'), h('span', `Signal fades in ${gameDur(ev.expires - S.time)}`)) : null,
        bossAt(loc.id) ? bossCard(this.game.ui, { map: true }) : null,
        leads.length ? h('div.card.leadcard', h('b', h('i', { html: icon('book') }), 'Story lead'), h('span', `${leads.join(' · ')} might be here.`), h('small', 'See the journal for what you know.')) : null,
        placeCard(loc, looted, wait, leads.length > 0),
        isCleared(loc.id) ? null : this.scoutCard(loc),
        h(
          'div.mfacts',
          infectedFact(loc, z0, z1, mix),
          h('div', h('small', 'Distance'), h('b', `${T.km.toFixed(1)} km`), h('em', `${gameDur(T.min)} each way · ${T.V === VEHICLES.foot ? 'walking' : T.V.name.toLowerCase()}`)),
          h('div', { 'data-tip': `Food and water the squad carries for the trip there and back: about ${T.perFood.toFixed(1)} food each. ${T.V.prov < 1 ? `Riding cuts it to ${Math.round(T.V.prov * 100)}% of walking.` : 'Further places cost far more on foot.'}` }, h('small', 'Provisions'), h('b' + (T.canFood ? '' : '.bad'), `${T.food} food · ${T.water} water`), h('em', `for ${squad.length || 1} · ${fmt(S.res.food)} / ${fmt(S.res.water)} in store`)),
          T.fuel ? h('div', h('small', 'Fuel'), h('b' + (T.canFuel ? '' : '.bad'), `${T.fuel}`), h('em', `${fmt(S.res.fuel)} in store`)) : null,
        ),
        h('h3', 'Getting there', h('small', h('a.link', { onclick: () => this.game.ui.openMotorPool() }, 'Motor pool'))),
        veh0,
        h('h3', 'Likely finds'),
        h(
          'div.lootchips',
          hints.res.map((k) => h('span.ci', { style: { '--c': RES[k].color }, 'data-tip': RES[k].desc || RES[k].name }, h('i.ic', { html: resIcon(k) }), RES[k].name)),
        ),
        hints.items.length ? h('p.note', 'Chance of ', hints.items.map((i) => ITEMS[i].name).join(', ')) : null,
        this.outpostCard(loc, squad),
        coop ? this.coopCard(loc, run, coop) : null,
        h('h3', 'Squad', h('small', `${this.squad.size}/${MAX_SQUAD} · click to add or remove`)),
        h('div.sqlist', rows),
      ),
      h(
        'div.pfoot',
        verdict ? h('div.verdict', { style: { '--c': verdict[1] } }, h('small', 'Odds'), h('b', verdict[0])) : null,
        h(
          'div.pf-notes',
          h('span', `${left} stay${left === 1 ? 's' : ''} behind.`),
          intel && intel.in < away ? h('span.bad', `Horde due in ${gameDur(intel.in)}: the camp may fight without them.`) : null,
          lowAmmo ? h('span.bad', 'Low on ammo for their guns.') : null,
          !T.V.stash ? h('span.dim', `${T.V.name}: no stash, only what they carry.`) : T.V.stash < Infinity ? h('span.dim', `The car's boot holds about ${T.V.stash}.`) : null,
          !T.canFood ? h('span.bad', 'Not enough food and water for the trip.') : !T.canFuel ? h('span.bad', 'Not enough fuel.') : null,
          T.V === VEHICLES.foot && T.food >= 6 * Math.max(1, squad.length) ? h('span.bad', 'A long walk: find a vehicle for places this far out.') : null,
        ),
        outpostAt(loc.id)
          ? h('button.btn.big', { disabled: true }, 'Your outpost')
          : run
            ? h('button.btn.go.big', { disabled: !squad.length || this.map.launching || !T.ok, onclick: () => this.deploy(loc, squad, T, veh, run, friends) }, [h('span', { html: icon('people') }), ` Set out together (${party})`])
            : h('button.btn.go.big', { disabled: !squad.length || this.map.launching || !T.ok, onclick: () => this.deploy(loc, squad, T, veh) }, h('span', { html: icon(T.V.stash ? 'truck' : 'run') }), (looted || isEmptied(loc.id)) && !leads.length ? ' Go anyway: clear it out' : T.V.stash ? ' Roll out' : T.V === VEHICLES.foot ? ' Head out on foot' : ' Ride out'),
      ),
    )
  }
  // Hold a place you have run: claim it with the selected squad as the
  // garrison, or run the outpost you already have there.
  outpostCard(loc, squad) {
    const o = outpostAt(loc.id)
    const yieldChips = (y) => Object.entries(y).filter(([, v]) => v >= 0.05).map(([k, v]) => h('span.ci', { style: { '--c': RES[k].color }, 'data-tip': RES[k].name }, h('i.ic', { html: resIcon(k) }), v < 1 ? `${Math.round(v * 100)}%` : fmt(v)))
    if (o) {
      const crew = o.crew.map(getS).filter(Boolean)
      const up = outpostUpgradeCost(o)
      return h(
        'div.card.outpost',
        h('h3', `Outpost · level ${o.level}`, h('small', `held since day ${o.since}`)),
        h('div.kv', h('span', 'Garrison'), h('b', crew.map((s) => s.first).join(', ') || 'nobody')),
        h('div.kv', h('span', 'Defences'), bar(o.hp / 100, o.hp < 40 ? 'hp.low' : 'hp', `${Math.round(o.hp)}%`)),
        h('div.kv', h('span', 'Convoy each morning'), h('span.flows', yieldChips(outpostYield(o)))),
        o.last ? h('p.note', `Day ${o.last.day}: brought ${Object.entries(o.last.got).map(([k, v]) => `${v} ${RES[k].name.toLowerCase()}`).join(', ') || 'nothing (storage full)'}.`) : null,
        h(
          'div.kv',
          up ? h('button.btn.small', { disabled: !canAfford(up), 'data-tip': `More goods and stronger walls.`, onclick: () => (upgradeOutpost(o) ? sfx('build') : sfx('error'), this.render()) }, `Fortify (${Object.entries(up).map(([k, v]) => `${v} ${RES[k].short || RES[k].name.toLowerCase()}`).join(', ')})`) : h('small', 'Fully fortified'),
          h('button.btn.small.ghost', { onclick: () => (abandonOutpost(o), sfx('click'), this.render(), this.map.refreshMarkers?.()) }, 'Bring them home'),
        ),
      )
    }
    if (!hasFlag('outposts')) return S.explored?.[loc.id] ? h('p.note', 'Later (tier 8, Convoys) you can hold places like this as outposts that send goods home every day.') : null
    const why = outpostProblem(loc, squad)
    const y = outpostYield({ type: loc.type, level: 1, hp: 100, n: Math.min(3, squad.length || 2) })
    return h(
      'div.card.outpost.claim',
      h('h3', 'Hold this place', h('small', `${(S.outposts || []).length}/${OUTPOST.max} outposts`)),
      h('p.note', 'The squad you pick below stays here as a garrison. A convoy brings the goods home every morning, and sometimes the dead come for it.'),
      h('div.kv', h('span', squad.length ? `With ${squad.length} holding it, per day` : 'Per day with two holding it'), h('span.flows', yieldChips(y))),
      h('div.kv', costList(OUTPOST.cost[0], { small: true }), h('button.btn.small.go', { disabled: !!why, 'data-tip': why || 'Claim it with the selected squad', onclick: () => {
        if (claimOutpost(loc, squad)) {
          sfx('complete')
          this.squad.clear()
          this.map.refreshMarkers?.()
          this.render()
        } else sfx('error')
      } }, 'Claim outpost')),
      why && squad.length ? h('p.note.bad', why) : null,
    )
  }
  // The vehicle for the next run: the player's pick if it can go, else the
  // best one that can.
  pickVehicle() {
    const vs = usableVehicles()
    if (this.vehId === 'foot' || vs.some((v) => v.id === this.vehId)) return this.vehId
    for (const k of ['van', 'truck', 'car', 'bikes']) {
      const v = vs.find((x) => x.kind === k)
      if (v) return v.id
    }
    return 'foot'
  }
  // Friends in camp get an invite and bring survivors of their own.
  coopCard(loc, run, coop) {
    const other = coop.mine && !run ? coop.mine : null
    if (other)
      return h('div.card.coopcard', h('h3', 'Run with friends'), h('p.note', `You have a run to ${other.locName} open.`), h('div.kv', h('span', ''), h('button.btn.small.ghost', { onclick: () => (coop.close(), this.render()) }, 'Cancel that invite')))
    if (!run)
      return h(
        'div.card.coopcard',
        h('h3', 'Run with friends', h('small', `up to ${COOP_MAX} survivors`)),
        h('p.note', 'Everyone in camp gets an invite and can bring survivors they lead. You lead the run; each friend gives orders to their own people, and everyone sees what any of them sees.'),
        h('div.kv', h('span', ''), h('button.btn.small', { disabled: (this.game.net?.online.size || 1) < 2, 'data-tip': (this.game.net?.online.size || 1) < 2 ? 'Nobody else is in the camp right now' : null, onclick: () => (coop.open(loc, [...this.squad]), sfx('click'), this.render()) }, h('span', { html: icon('people') }), ' Invite friends')),
      )
    const rows = Object.entries(run.roster).map(([pid, ids]) => {
      const P = playerOf(pid)
      return h('div.coop-row', h('i.swatch', { style: { background: P?.color || '#888' } }), h('b', pid === NET.pid ? 'You' : P?.name || 'Someone'), h('span', ids.map((id) => getS(id)?.first).filter(Boolean).join(', ') || h('em.dim', 'picking…')))
    })
    return h(
      'div.card.coopcard.open',
      h('h3', 'Run with friends', h('small', `${coop.total(run)}/${COOP_MAX} going`)),
      rows,
      h('p.note', Object.keys(run.roster).length > 1 ? 'Set out when everyone is ready. Provisions are counted for the whole party.' : 'Waiting for friends: they see an invite in camp.'),
      h('div.kv', h('span', ''), h('button.btn.small.ghost', { onclick: () => (coop.close(), this.render()) }, 'Cancel invite')),
    )
  }
  deploy(loc, squad, T, veh, run = null, friends = []) {
    if (!squad.length || !T.ok) return
    if (!pay({ food: T.food, water: T.water, fuel: T.fuel })) return sfx('error')
    sfx(T.V.stash ? 'truck' : 'click')
    const ids = squad.map((s) => s.id).concat(friends.map((s) => s.id))
    S.lastRun = { ...(S.lastRun || {}), [NET.pid || 'solo']: { locId: loc.id, ids: squad.map((s) => s.id), vehId: veh?.id || 'foot' } }
    if (veh) {
      veh.out = NET.role === 'solo' ? true : NET.pid
      bus.emit('vehicles')
    }
    this.squad.clear()
    this.suggested = false
    const loadout = { vehicle: T.kind, vehId: veh?.id || null, look: veh?.look, van: T.V.stash > 0, stash: T.V.stash === Infinity ? -1 : T.V.stash, travel: T.min, dist: this.map.routeLen, km: T.km, fuel: T.fuel, food: T.food, water: T.water }
    if (run) {
      const r = this.game.coop.go(loadout)
      loadout.coop = { run: r, role: 'leader', seed: r.seed }
    }
    if (loadout.stash === -1) loadout.stash = Infinity
    this.map.launch(loc, ids, loadout)
  }
}
export const minutesToSec = (m) => m / GAME_MIN_PER_SEC

// ---------------------------------------------------------------- what is left at a place
const pct = (f) => `${Math.round(f * 100)}%`
function placeTag(l) {
  if (isCleared(l.id)) return h('span.tag.clear', { 'data-tip': 'Clear: nothing alive inside' }, 'clear')
  if (modeOf() === 'once') {
    const left = placeLeft(l.id)
    if (left == null) return (S.events || []).some((e) => e.locId === l.id) ? h('span.tag.ev', 'signal') : null
    return left < 0.03 ? h('span.tag', { 'data-tip': 'Emptied: nothing left to find' }, 'empty') : h('span.tag', { 'data-tip': `About ${pct(left)} still unsearched` }, `${pct(left)} left`)
  }
  if (isLooted(l.id)) return h('span.tag', { 'data-tip': `Searchable again in ${waitText(lootedUntil(l.id) - Date.now())}` }, waitText(lootedUntil(l.id) - Date.now()))
  return (S.events || []).some((e) => e.locId === l.id) ? h('span.tag.ev', 'signal') : null
}
function placeCard(loc, looted, wait, lead) {
  const P = S.places?.[loc.id]
  const out = []
  if (modeOf() === 'once') {
    const left = placeLeft(loc.id)
    if (left == null) out.push(h('div.card.info', h('b', 'Untouched'), h('span', 'Nobody has searched here yet. Whatever you take is gone for good.')))
    else if (left < 0.03) out.push(h('div.card.warn', h('b', 'Emptied'), h('span', 'Every cupboard here has been searched. Nothing comes back, but the infected might.')))
    else out.push(h('div.card.info', h('b', `About ${pct(left)} still unsearched`), h('span', 'The squad left things behind last time. They are still there.')))
  } else if (looted && !lead) out.push(h('div.card.warn', h('b', 'Picked clean'), h('span', `Worth another look in ${wait} (real time). You can still go to clear out the infected.`)))
  if (isCleared(loc.id)) out.push(h('div.card.good', h('b', 'Clear'), h('span', `Nothing alive inside since day ${P.clearedDay}. ${(S.outposts || []).some((o) => o.locId === loc.id) ? 'The outpost keeps it that way.' : 'Hold it with an outpost, or the infected may drift back in.'}`)))
  const L = liberation()
  const d = L.by[loc.lot?.district]
  if (d) out.push(h('div.libline', h('span', `${DISTRICTS[loc.lot.district] || 'District'}: ${d.cleared} of ${d.total} places clear`), h('i', h('b', { style: { width: pct(d.cleared / d.total) } }))))
  return out
}
function infectedFact(loc, z0, z1, mix) {
  const P = S.places?.[loc.id]
  if (P?.cleared) return h('div', h('small', 'Infected'), h('b.good', 'None'), h('em', 'Cleared'))
  // a scout's count, while it's fresh
  const R = reconOf(loc.id)
  if (R?.fresh) return h('div', { 'data-tip': `Counted by ${R.by} ${gameDur(R.age)} ago. Numbers shift a little every day, and the horde can bring many more.` }, h('small', 'Infected'), h('b' + (R.horde ? '.bad' : ''), `${R.count}`), h('em', R.horde ? 'the horde is near' : 'scouted'))
  if (P?.left != null) {
    const n = popOf(loc)
    return h('div', { 'data-tip': 'Whoever you left alive last time is still in there, and the numbers drift a little each day. Send a scout for a real count.' }, h('small', 'Infected'), h('b', `about ${Math.max(0, n - 2)}–${n + 3}`), h('em', P.left ? `${P.left} left alive last time` : 'came back since'))
  }
  const b = basePop(loc)
  return h('div', { 'data-tip': 'A guess: the numbers change from day to day, and the roaming horde can bring far more. Send a scout to know.' }, h('small', 'Infected'), h('b', `${Math.max(1, b - 4)}–${b + 5}?`), h('em', mix.join(', ')))
}
