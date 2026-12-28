// The records: this camp's numbers, the dead put down by each weapon, who
// has done the most, the bests of every camp you've run, and achievements.
import { S, day } from '../game/state.js'
import { ITEMS, RES } from '../game/data.js'
import { ACHIEVEMENTS, records } from '../game/achievements.js'
import { MEDALS, MASTERY_STEP, medalAt, medalsOf, medalCount, worth } from '../game/output.js'
import { h, fmt } from '../core/util.js'
import { bar, resIcon } from './common.js'

export function renderRecords(ui) {
  const st = S.stats
  const R = records()
  const got = ACHIEVEMENTS.filter((a) => S.ach?.[a.id])
  const stat = (label, v) => h('div.stat', h('span', label), h('b', fmt(v || 0)))
  const weapons = Object.entries(st.weaponKills || {}).sort((a, b) => b[1] - a[1])
  const top = weapons[0]?.[1] || 1
  // the living and the dead, by the dead they put down
  const people = [...S.survivors.map((s) => ({ name: s.name, kills: s.kills || 0, alive: true })), ...(st.memorial || []).map((m) => ({ name: m.name, kills: m.kills || 0, alive: false }))].sort((a, b) => b.kills - a.kills).slice(0, 6)
  return ui.frame(
    'Records',
    `Day ${day()} · ${got.length} of ${ACHIEVEMENTS.length} achievements`,
    [
      h('div.statgrid.records', stat('Days', day()), stat('Survivors', S.survivors.length), stat('Dead put down', st.kills), stat('Supply runs', st.runs), stat('Hordes held', (st.raids || 0) - (st.raidsLost || 0)), stat('Lost', st.deaths), stat('Taken in', st.recruited), stat('Crafted', st.crafted), stat('Silent kills', st.takedowns), stat('Feasts', st.feasts)),
      production(),
      weapons.length
        ? h(
            'section.card',
            h('h3', 'By weapon'),
            ...weapons.slice(0, 10).map(([id, v]) => h('div.recrow', h('span', ITEMS[id]?.name || id), bar(v / top, id === 'pan' ? 'good' : ''), h('b', fmt(v)))),
          )
        : null,
      people.length && people[0].kills ? h('section.card', h('h3', 'Who did the most'), ...people.filter((p) => p.kills).map((p) => h('div.kv', h('span' + (p.alive ? '' : '.dim'), p.name, p.alive ? null : h('small', ' · remembered')), h('b', fmt(p.kills))))) : null,
      h('section.card', h('h3', 'Every camp you’ve run'), h('div.kv', h('span', 'Longest held'), h('b', `${R.bestDays || day()} days`)), h('div.kv', h('span', 'Most of the dead put down'), h('b', fmt(R.mostKills || st.kills || 0))), h('div.kv', h('span', 'Biggest camp'), h('b', `${R.mostPeople || S.survivors.length} people`)), h('div.kv', h('span', 'Achievements ever'), h('b', `${Object.keys(R.ach || {}).length} of ${ACHIEVEMENTS.length}`))),
      h(
        'section.card',
        h('h3', 'Achievements', h('small', `${got.length}/${ACHIEVEMENTS.length}`)),
        h(
          'div.achgrid',
          ...ACHIEVEMENTS.map((a) => {
            const when = S.ach?.[a.id]
            let p = [0, 1]
            try {
              p = a.prog()
            } catch {}
            const ever = !when && R.ach?.[a.id]
            return h('div.ach' + (when ? '.got' : ever ? '.ever' : ''), h('b', a.name), h('span', a.desc), when ? h('small.good', `Day ${when}`) : ever ? h('small', 'Earned in another camp') : h('div.achbar', bar(Math.min(1, p[0] / p[1])), h('small', `${fmt(Math.min(p[0], p[1]))}/${fmt(p[1])}`)))
          }),
        ),
      ),
    ],
    { icon: 'star' },
  )
}

// What the camp has made: the day so far against its best, and each good's
// medals with how far the next one is.
function production() {
  const o = S.output
  const made = Object.entries(o?.made || {}).filter(([k, v]) => RES[k] && v >= 1)
  if (!made.length) return h('section.card', h('h3', 'What the camp makes'), h('p.note', 'Put a station to work and everything it makes is counted here. Make enough of one good and the camp earns a medal for it: faster work for good, some cash and a pennant over the fire.'))
  const today = worth(o.today)
  const best = o.bestDay?.v || 0
  // closest to its next medal first
  const next = (k) => (medalsOf(k) < MEDALS.length ? Math.min(1, o.made[k] / medalAt(k, medalsOf(k))) : 1)
  made.sort((a, b) => (medalsOf(a[0]) === MEDALS.length) - (medalsOf(b[0]) === MEDALS.length) || next(b[0]) - next(a[0]))
  const max = Math.max(...(o.days || []), today, 1)
  return h(
    'section.card.output',
    h('h3', 'What the camp makes', h('small', `${medalCount()} medal${medalCount() === 1 ? '' : 's'}`)),
    h('div.outday', h('div', h('span', 'Made today'), h('b', `$${fmt(today)}`)), h('div', h('span', best ? `Best day (day ${o.bestDay.day})` : 'Best day'), h('b', best ? `$${fmt(best)}` : 'Tomorrow will tell'))),
    o.days?.length > 1 ? h('div.outbars', { 'data-tip': 'What each day made was worth, up to today' }, [...o.days.slice(-20), today].map((v, i, a) => h('i' + (i === a.length - 1 ? '.now' : v >= best ? '.best' : ''), { style: { height: `${Math.max(4, (v / max) * 100)}%` } }))) : null,
    h(
      'div.outgrid',
      made.map(([k, v]) => {
        const n = medalsOf(k)
        const full = n >= MEDALS.length
        return h(
          'div.outrow',
          { style: { '--c': RES[k].color }, 'data-tip': `<b>${RES[k].name}</b>${n ? `${MEDALS[n - 1].name}: made ${Math.round(n * MASTERY_STEP * 100)}% faster.` : 'No medal yet.'}${full ? '' : ` ${MEDALS[n].name} at ${fmt(medalAt(k, n))}: $${MEDALS[n].cash} and 2% more speed.`}${o.best[k] ? `<br>Best day: ${fmt(o.best[k].n)} on day ${o.best[k].day}` : ''}` },
          h('i.ic', { html: resIcon(k) }),
          h('span.on', RES[k].name),
          h('span.pips', MEDALS.map((_, i) => h('i' + (i < n ? '.on' : '')))),
          bar(full ? 1 : next(k), full ? 'good' : ''),
          h('small', full ? fmt(v) : `${fmt(v)} / ${fmt(medalAt(k, n))}`),
        )
      }),
    ),
  )
}
