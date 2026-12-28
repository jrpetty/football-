// Legacy on screen: the page with the lessons, past camps and flags (title
// screen and camp menu), what a camp is worth, moving on from it, and the
// last page of a fallen camp. Rules: game/legacyrules.js, game/legacy.js.
import { S, day, itemName, survivorLevel, MODES } from '../game/state.js'
import { SITES, SKILLS, OCCUPATIONS } from '../game/data.js'
import { BRANCHES, LESSONS, costAt, maxRank, RANKS, FLAGS, flagOf, HARDSHIPS, hardship, hardBonus, ENDINGS, FEAT_EMBERS, WEEKLY_EMBERS } from '../game/legacyrules.js'
import { book, have, whyNot, learn, unlearnAll, spent, setFlag, myRank, embersFor, paidFor, bank, choose, leaders, keepables, MIN_DAYS } from '../game/legacy.js'
import { sfx } from '../core/audio.js'
import { h } from '../core/util.js'
import { icon } from './icons.js'
import { itemCard, plural } from './common.js'

const fmt = (n) => Math.floor(n).toLocaleString('en')
const wait = (ms) => new Promise((r) => setTimeout(r, ms))
const calm = () => matchMedia('(prefers-reduced-motion: reduce)').matches
export const ember = (n, cls = '') => h('span.emb' + cls, h('i', { html: icon('ember') }), h('b', fmt(n)))

// The flag as a picture, from the same triangles the camp flies.
export function flagSvg(id, cls = '') {
  const f = flagOf(id)
  const tri = (t) => t.map(([x, y]) => `${(30 + x * 14).toFixed(1)},${(20 + y * 14).toFixed(1)}`).join(' ')
  const body = f.band ? `<rect y="15" width="60" height="10" fill="${f.mark}"/>` : `<g fill="${f.mark}" stroke="${f.mark}" stroke-width=".4">${f.emblem.map((t) => `<polygon points="${tri(t)}"/>`).join('')}</g>${f.hole ? `<circle cx="30" cy="20" r="${f.hole * 14}" fill="${f.base}"/>` : ''}`
  return h('i.lgflag' + cls, { html: `<svg viewBox="0 0 60 40" aria-hidden="true"><rect width="60" height="40" rx="2" fill="${f.base}"/>${body}</svg>` })
}
const hardTags = (ids) => (ids || []).map((id) => hardship(id)).filter(Boolean).map((x) => h('i.lghard', { html: icon(x.icon), 'data-tip': `<b>${x.name}</b>${x.desc}` }))

// ---------------------------------------------------------------- the page
let tab = 'lessons'
export const legacyTab = (t) => (tab = t)
// Everything but the frame round it. `camp` shows the running camp's worth.
export function legacyView({ camp = null, from = null } = {}) {
  const root = h('div.lg')
  if (!camp && tab === 'camp') tab = 'lessons'
  const draw = () => {
    const b = book()
    const r = myRank()
    const next = RANKS[r + 1]
    const top = root.querySelector('.lgscroll')?.scrollTop || 0
    const tabs = [camp ? ['camp', 'This camp'] : null, ['lessons', 'Lessons'], ['camps', b.count ? `Past camps · ${b.count}` : 'Past camps'], ['flags', 'Ranks and flags']].filter(Boolean)
    root.replaceChildren(
      h(
        'div.lghead',
        flagSvg(b.flag, '.big'),
        h('div.lgrank', h('small', 'Legacy'), h('h2', RANKS[r].name), h('div.lgbar', h('i', { style: { width: `${next ? ((b.earned - RANKS[r].at) / (next.at - RANKS[r].at)) * 100 : 100}%` } })), h('small', next ? `${fmt(b.earned)} of ${fmt(next.at)} embers earned to ${next.name}` : `${fmt(b.earned)} embers earned. The highest rank there is.`)),
        h('div.lgpurse', ember(b.embers, '.big'), h('small', 'embers to spend')),
      ),
      h('div.tabs', tabs.map(([id, t]) => h('button' + (tab === id ? '.on' : ''), { onclick: () => ((tab = id), sfx('select'), draw()) }, t))),
      h('div.lgscroll', tab === 'camp' ? camp() : tab === 'camps' ? camps() : tab === 'flags' ? flags(draw) : lessons(draw, from)),
    )
    root.querySelector('.lgscroll').scrollTop = top
  }
  root.draw = draw
  draw()
  return root
}

function lessons(draw, from) {
  const b = book()
  const card = (p) => {
    const n = have(p.id)
    const max = maxRank(p)
    const why = whyNot(p.id)
    const cost = costAt(p, n)
    const cls = why === 'max' ? '.full' : why === 'embers' ? '.short' : why ? '.shut' : '.can'
    return h(
      'button.lgl' + cls + (n ? '.has' : ''),
      {
        'aria-disabled': String(!!why),
        onclick: (e) => {
          if (!learn(p.id)) return sfx(why === 'max' ? 'select' : 'error')
          sfx(n + 1 >= max ? 'complete' : 'levelup')
          draw()
          const el = document.querySelector(`.lgl[data-id="${p.id}"]`)
          if (el && !calm()) el.classList.add('lit')
          el?.focus({ preventScroll: true })
        },
        'data-id': p.id,
      },
      h('i.lgi', { html: icon(p.icon) }),
      h('b', p.name),
      max > 1 ? (max <= 5 ? h('span.lgpips', Array.from({ length: max }, (_, i) => h('i' + (i < n ? '.on' : '')))) : h('span.lgn', `${n}`)) : n ? h('span.lgpips', h('i.on')) : null,
      n ? h('p', p.text(n)) : null,
      why !== 'max' ? h('p' + (n ? '.nx' : ''), n ? `Next: ${p.text(n + 1)}` : p.text(1)) : null,
      why === 'max' ? h('span.lgc.got', 'Learned') : h('span.lgc', ember(cost), why === 'rank' ? h('small', `Rank: ${RANKS[p.rank].name}`) : why && why !== 'embers' ? h('small', why) : null),
    )
  }
  const used = spent()
  return [
    b.gift && !b.count && !used ? h('p.note', `Your camps already earned ${plural(b.gift / FEAT_EMBERS, 'achievement')} before there was a legacy: ${b.gift} embers to start you off.`) : null,
    h('p.lgsay', from ? 'Spend what the last fire left you. Lessons count from the next camp on, and every one after it.' : 'Every camp leaves embers when it ends. What you learn here counts from your next camp on, for good.'),
    h('div.lgtree', BRANCHES.map((B) => h('div.lgcol', h('h3', h('span', h('i', { html: icon(B.icon) }), B.name)), LESSONS.filter((p) => p.branch === B.id).map(card)))),
    used
      ? h('div.lgundo', h('button.btn.small.ghost', {
          onclick: (e) => {
            const el = e.currentTarget
            if (!el.dataset.sure) {
              el.dataset.sure = '1'
              el.textContent = `Forget every lesson and get ${fmt(used)} embers back?`
              return sfx('select')
            }
            unlearnAll()
            sfx('select')
            draw()
          },
        }, 'Learn something else instead'))
      : null,
  ]
}

function camps() {
  const L = book().camps
  if (!L.length) return h('p.note', 'No camp of yours has ended yet. When one does, its story is kept here.')
  return h(
    'div.lgcamps',
    L.map((c) =>
      h(
        'div.lgcamp.' + c.how,
        flagSvg(c.flag),
        h('div', h('b', c.name), h('small', `${SITES[c.site]?.name || ''} · ${ENDINGS[c.how]?.name || ''}`)),
        h('span.lgd', h('b', fmt(c.day)), h('small', c.day === 1 ? 'day' : 'days')),
        h('span.lgd', h('b', fmt(c.kills)), h('small', 'put down')),
        h('span.lgd', h('b', fmt(c.people)), h('small', 'got out')),
        h('span.lgw', c.best ? [h('small', 'Deadliest'), h('span', c.best.name)] : null),
        h('span.lghs', hardTags(c.hard)),
        ember(c.embers),
      ),
    ),
  )
}

function flags(draw) {
  const r = myRank()
  const b = book()
  return [
    h('p.lgsay', 'Your rank comes from every ember you have ever earned, spent or not. Each rank brings a flag to fly over the camp.'),
    h(
      'div.lgflags',
      FLAGS.map((f) => {
        const open = f.rank <= r
        return h(
          'button.lgf' + (b.flag === f.id ? '.on' : '') + (open ? '' : '.shut'),
          { 'aria-pressed': String(b.flag === f.id), onclick: () => (open ? (setFlag(f.id), sfx('select'), draw()) : sfx('error')) },
          flagSvg(f.id),
          h('b', f.name),
          h('small', open ? RANKS[f.rank].name : `${RANKS[f.rank].name} · ${fmt(RANKS[f.rank].at)}`),
        )
      }),
    ),
    h('p.note', `Other ways to earn embers: ${FEAT_EMBERS} the first time you ever earn an achievement, and ${WEEKLY_EMBERS.bronze}, ${WEEKLY_EMBERS.silver} or ${WEEKLY_EMBERS.gold} for a week's bronze, silver or gold medal.`),
  ]
}

// ---------------------------------------------------------------- what a camp is worth
export function worthList(e) {
  return h(
    'div.lgworth',
    e.rows.map((r) => h('div.wline', h('span', r.name), h('small', r.cash ? `$${fmt(r.n)}` : fmt(r.n)), h('b', fmt(r.pts)))),
    e.extra.map((x) => h('div.wline.x2', h('span', x.name), h('small'), h('b', `+${Math.round(x.k * 100)}%`))),
  )
}
// Why this camp can't be left right now, if it can't.
export function whyStay(game) {
  if (S.raid) return 'Not while the camp is under attack.'
  if (S.survivors.some((s) => s.status === 'mission')) return 'Wait for everyone to come home first.'
  if (!game.titleEl && game.scene !== game.base) return 'Come back to camp first.'
  return null
}

// Packing up: what the camp leaves, who carries it on, and what they take.
// `go()` once it is done.
export function moveOnView(game, { go }) {
  const e = embersFor('moved')
  const paid = paidFor()
  const people = leaders()
  const things = keepables()
  const slots = 1 + have('keepsakes')
  let vet = people[0]
  let keep = things.slice(0, slots)
  const share = Math.round((0.5 + 0.1 * have('veteran')) * 100)
  const root = h('div.lgmove')
  const draw = () => {
    const tops = [...root.querySelectorAll('.lgpick')].map((x) => x.scrollTop)
    root.replaceChildren(
      h(
        'div.lgcols',
        h('section', h('h3', 'What this camp leaves'), worthList(e), h('div.wsum', h('span', 'Embers'), ember(e.total, '.big')), paid ? h('p.note', `${fmt(paid)} of these have already come in.`) : null),
        h(
          'section',
          h('h3', 'Who carries the fire?', h('small', `Keeps ${share}% of what they learned`)),
          h(
            'div.lgpick',
            people.slice(0, 24).map((s) =>
              h(
                'button.lgp' + (s === vet ? '.on' : ''),
                { 'aria-pressed': String(s === vet), onclick: () => ((vet = s), sfx('select'), draw()) },
                h('img.por', { src: game.portrait(s), alt: '' }),
                h('span', h('b', s.name), h('small', `${OCCUPATIONS[s.occ].name} · level ${survivorLevel(s)}${s.kills ? ` · ${fmt(s.kills)} put down` : ''}`), h('small.dim', best3(s))),
              ),
            ),
          ),
        ),
        h(
          'section',
          h('h3', slots > 1 ? `Pick ${slots} keepsakes` : 'Pick a keepsake', h('small', `${keep.length} of ${slots}`)),
          h('div.lgpick.things', things.slice(0, 40).map((it) => itemCard(it, { selected: keep.includes(it), onclick: () => ((keep = toggle(keep, it, slots)), sfx('select'), draw()) }))),
        ),
      ),
    )
    root.querySelectorAll('.lgpick').forEach((x, i) => (x.scrollTop = tops[i] || 0))
  }
  draw()
  root.leave = () => {
    bank('moved')
    choose({ vet, items: keep })
    go()
  }
  return root
}
const toggle = (list, it, n) => (list.includes(it) ? list.filter((x) => x !== it) : [...list, it].slice(-n))
const best3 = (s) => Object.entries(s.skills).sort((a, b) => b[1] - a[1]).slice(0, 3).map(([k, v]) => `${SKILLS[k].name} ${v}`).join(' · ')

// A button that asks once more before it does something final.
export const sureButton = (cls, text, again, fn) =>
  h('button.btn' + cls, {
    onclick: (e) => {
      const b = e.currentTarget
      if (b.dataset.sure) return fn()
      b.dataset.sure = '1'
      b.classList.add('danger')
      b.textContent = again
      sfx('select')
    },
  }, text)

// Moving on, as a card on the title screen or a window in camp.
export function moveOnCard(game, { back }) {
  const name = S.campName || SITES[S.site || 'lumber'].name
  const early = day() < MIN_DAYS
  if (early)
    return {
      head: [h('h2', 'Start a new camp?'), h('p.lgsay', `This camp is on day ${day()} and will be gone for good. From day ${MIN_DAYS} on, a camp leaves embers for the next one.`)],
      body: null,
      foot: [h('button.btn.big.danger', { onclick: () => game.nextCamp() }, 'Leave this camp'), h('button.btn.big.ghost', { onclick: back }, 'Stay')],
    }
  const view = moveOnView(game, { go: () => game.nextCamp() })
  return {
    head: [h('h2', `Move on from ${name}?`), h('p.lgsay', `Day ${day()}. The camp is left behind for good. One of you carries its fire to the next place, and everything it taught you comes along.`)],
    body: view,
    foot: [sureButton('.go.big', 'Pack up and move on', `Leave ${name} for good?`, () => view.leave()), h('button.btn.big.ghost', { onclick: back }, 'Stay')],
  }
}

// The running camp's page in the legacy window.
export function campPage(ui) {
  const e = embersFor('moved')
  const L = S.legacy
  const solo = !S.mp
  const why = whyStay(ui.game)
  return h(
    'div.lgcols.two',
    h('section', h('h3', 'What this camp is worth so far'), worthList(e), h('div.wsum', h('span', e.early ? `From day ${MIN_DAYS} on` : 'Embers'), ember(e.early ? 0 : e.total, '.big'))),
    h(
      'section',
      L ? [h('h3', 'What it started with'), h('p.lgsay', [L.camps ? plural(L.camps, 'camp') + ' before it' : 'Your first camp', plural(Object.keys(L.perks).length, 'lesson')].join(' · ')), L.hard.length ? h('div.lghards', L.hard.map((id) => h('span', h('i', { html: icon(hardship(id).icon) }), hardship(id).name))) : null] : null,
      h('h3', 'When it ends'),
      solo
        ? [
            h('p.lgsay', 'Move on by choice and one survivor comes with you, with a quarter more embers. See the Signal through, or take back the whole city, and it is half as much again. If the camp falls, you still keep its embers.'),
            h('button.btn' + (e.early ? '' : '.go'), { disabled: !!why, onclick: () => ui.openMoveOn() }, 'Move on from this camp…'),
            why ? h('p.note', why) : null,
          ]
        : h('p.lgsay', `A shared camp pays its embers at dawn, to everyone, for the days they were part of it. You have ${fmt(paidFor())} from it so far.`),
    ),
  )
}

// ---------------------------------------------------------------- after a camp
// The embers coming in: they rise from the fire and the purse counts up.
export async function emberRain(root, n) {
  const purse = root.querySelector('.lgpurse')
  const b = purse?.querySelector('b')
  if (!b || !n) return
  const end = book().embers
  b.textContent = fmt(end - n)
  const tag = h('span.lgplus', `+${fmt(n)}`)
  purse.append(tag)
  if (!calm()) {
    const f = h('div.lgsparks', Array.from({ length: 26 }, (_, i) => h('i', { style: { '--x': `${(i * 37) % 100}%`, '--d': `${(i % 9) * 0.13}s`, '--s': `${0.6 + ((i * 7) % 10) / 12}` } })))
    root.append(f)
    setTimeout(() => f.remove(), 3600)
  }
  sfx('fire')
  await wait(500)
  const steps = calm() ? 1 : 24
  for (let i = 1; i <= steps; i++) {
    if (!b.isConnected) return
    b.textContent = fmt(end - n + (n * i) / steps)
    if (i % 4 === 0) sfx('select')
    await wait(45)
  }
  sfx('complete')
  setTimeout(() => tag.remove(), 2500)
}
// The last card of a fallen camp: its embers, and what was dug out of it.
export function fallenEmbers(got) {
  if (got.early) return h('div.end-embers', h('h3', 'What it leaves'), h('p', `Too little time to leave anything behind. From day ${MIN_DAYS} on, a camp leaves embers for the next one.`))
  const things = keepables()
  const slots = 1 + have('keepsakes')
  let keep = things.slice(0, slots)
  const list = h('div.lgpick.things')
  const draw = () => list.replaceChildren(...things.slice(0, 12).map((it) => h('button.lgk' + (keep.includes(it) ? '.on' : ''), { 'aria-pressed': String(keep.includes(it)), onclick: () => ((keep = toggle(keep, it, slots)), choose({ items: keep }), sfx('select'), draw()) }, itemName(it))))
  draw()
  return h(
    'div.end-embers',
    h('h3', 'What it leaves'),
    h('div.ee-top', ember(got.total, '.big'), h('p', got.got < got.total ? `embers for the next fire, ${fmt(got.total - got.got)} of them already yours.` : 'embers for the next fire.', got.rank > got.was.rank ? h('b.good', ` You are a ${RANKS[got.rank].name} now.`) : null)),
    things.length ? [h('p', slots > 1 ? `Dug out of the ruins. Keep ${slots}:` : 'Dug out of the ruins. Keep one:'), list] : null,
  )
}

// ---------------------------------------------------------------- title screen cards
export function legacyCard(game, { back, got = 0, from = null }) {
  const view = legacyView({ from })
  if (got) setTimeout(() => emberRain(view, got), 350)
  const fresh = !game.savedCamp
  return h(
    'div.tcard.modecard.lgcard',
    h('div.mc-body', from ? h('h2.lgfrom', `The fire from ${from}`) : null, view),
    h('div.tbtns.mc-foot', fresh ? h('button.btn.go.big', { onclick: () => game.chooseMode() }, 'Choose where to camp') : null, h('button.btn.big.ghost', { onclick: () => (sfx('click'), back()) }, 'Back')),
  )
}
export function legacyButton(game) {
  const b = book()
  return h('button.btn.big.ghost.weekbtn', { onclick: () => game.showLegacy() }, h('i', { html: icon('ember') }), h('span', 'Legacy', h('small', `${fmt(b.embers)} ember${b.embers === 1 ? '' : 's'}`)))
}
export function moveOnTitle(game, { back }) {
  const v = moveOnCard(game, { back })
  return h('div.tcard.modecard.lgcard', h('div.mc-body', v.head, v.body), h('div.tbtns.mc-foot', v.foot))
}

// A new camp: where, what is left of the city, and (for anyone who has a
// legacy) hardships, the flag, and what is coming along.
export function newCampCard(game, { back, start, legacy }) {
  const o = { mode: 'restock', site: 'lumber', hard: [], flag: book().flag, name: '' }
  const pick = (cls, list, key) => {
    const box = h('div.' + cls + 's', list.map(([k, el]) => h('button.' + cls + (o[key] === k ? '.on' : ''), {
      'aria-pressed': String(o[key] === k),
      onclick: (e) => {
        o[key] = k
        sfx('select')
        for (const b of box.children) (b.classList.toggle('on', b === e.currentTarget), b.setAttribute('aria-pressed', String(b === e.currentTarget)))
      },
    }, el)))
    return box
  }
  const sites = pick('siteopt', Object.entries(SITES).map(([k, x]) => [k, [h('b', h('i', { html: icon(x.icon) }), x.name), h('p', x.desc), h('ul.pros', x.pros.map((t) => h('li', t))), h('ul.cons', x.cons.map((t) => h('li', t)))]]), 'site')
  const modes = pick('modeopt', Object.entries(MODES).map(([k, m]) => [k, [h('b', m.name), h('small', m.short), h('p', m.desc)]]), 'mode')
  let extra = null
  let nameIn = null
  if (legacy) {
    const b = book()
    const n = b.next
    const sum = h('b')
    const drawSum = () => (sum.textContent = o.hard.length ? `+${Math.round(hardBonus(o.hard) * 100)}% embers` : 'None taken')
    drawSum()
    const flagsOpen = FLAGS.filter((f) => f.rank <= myRank())
    nameIn = h('input.inp', { maxLength: 28, placeholder: 'Name your camp', spellcheck: false, 'aria-label': 'Camp name', oninput: () => (o.name = nameIn.value) })
    nameIn.addEventListener('keydown', (e) => e.stopPropagation())
    const coming = [
      n?.vet ? h('span', h('i', { html: icon('star') }), h('b', n.vet.name), `, ${OCCUPATIONS[n.vet.occ]?.name.toLowerCase() || 'survivor'}`) : null,
      ...(n?.items || []).map((i) => h('span', h('i', { html: icon('heart') }), itemName({ q: 1, ...i }))),
      Object.keys(b.perks).length ? h('span', h('i', { html: icon('book') }), plural(Object.keys(b.perks).length, 'lesson')) : null,
    ].filter(Boolean)
    extra = [
      coming.length ? h('div.lgcoming', h('small', n?.from ? `Coming from ${n.from}` : 'Coming with you'), coming) : null,
      h('h3.sitehd.lgh', h('span', 'Hardships, if you want them'), sum),
      h(
        'div.lghopts',
        HARDSHIPS.map((x) =>
          h('button.lgh1', {
            'aria-pressed': 'false',
            onclick: (e) => {
              const on = !o.hard.includes(x.id)
              o.hard = on ? [...o.hard, x.id] : o.hard.filter((k) => k !== x.id)
              e.currentTarget.classList.toggle('on', on)
              e.currentTarget.setAttribute('aria-pressed', String(on))
              sfx('select')
              drawSum()
            },
          }, h('i', { html: icon(x.icon) }), h('b', x.name), h('em', `+${Math.round(x.bonus * 100)}%`), h('small', x.desc)),
        ),
      ),
      flagsOpen.length > 1 ? [h('h3.sitehd', 'Your flag'), pick('lgfo', flagsOpen.map((f) => [f.id, [flagSvg(f.id), h('span', f.name)]]), 'flag')] : null,
    ]
  }
  return h(
    'div.tcard.modecard',
    h(
      'div.mc-body',
      legacy ? null : h('div.logo.big', 'HOLDOUT'),
      h('h3.sitehd', 'Where do you make camp?'),
      sites,
      h('h3.sitehd', 'What is left of the city?'),
      legacy ? null : h('p.tag', 'Both play the whole story: the Signal, the hordes, the city to take back. The difference is what the city still holds.'),
      modes,
      extra,
    ),
    h('div.tbtns.mc-foot', nameIn, h('button.btn.go.big', { onclick: () => start(o) }, 'Start'), h('button.btn.big.ghost', { onclick: back }, 'Back')),
  )
}
