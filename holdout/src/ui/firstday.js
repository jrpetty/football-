// The first days on screen. A new camp starts with one button, Build; the
// others arrive as they start to matter, each with a glow and its name, and
// stay. Turning the first-day guide off (or a camp shared with friends)
// shows everything. The keyboard shortcuts work from the start.
import { S, day } from '../game/state.js'
import { STATIONS } from '../game/data.js'
import { sfx } from '../core/audio.js'
import { storyBadge } from '../game/story.js'

const watered = () => !!S.goals?.buildFilter || S.stations.some((x) => x.type === 'filter' && x.level > 0)
const ran = () => !!S.goals?.firstRun || (S.stats?.runs || 0) > 0
const built = () => S.stations.filter((st) => st.level > 0 && ['production', 'crafting'].includes(STATIONS[st.type].cat)).length
const WHEN = {
  build: () => true,
  crew: () => watered() || S.survivors.length > 5,
  map: watered,
  walk: watered,
  items: () => ran() || !!S.goals?.craft,
  progress: () => ran() || Object.values(S.goals || {}).filter(Boolean).length >= 2,
  trade: () => ran() || day() >= 2,
  journal: () => ran() || (day() >= 2 && storyBadge() > 0),
  camp: () => (S.links || []).length > 0 || built() >= 6 || Object.keys(S.milestones || {}).length > 0,
}
export const everything = () => !!S.guideOff || !!S.mp || day() >= 4
export function revealNav(ui) {
  if (!S || !ui.nav) return
  const all = everything()
  S.reveal ??= {}
  const first = ui.navSeen == null
  ui.navSeen = true
  for (const b of ui.nav.querySelectorAll('[data-nav]')) {
    const id = b.dataset.nav
    const k = 'nav:' + id
    const on = all || !WHEN[id] || S.reveal[k] || WHEN[id]()
    if (on && !S.reveal[k]) {
      S.reveal[k] = true
      // it turns up while they play: point it out
      if (!first && !all && b.hidden) {
        b.classList.add('fresh')
        sfx('note')
        setTimeout(() => b.classList.remove('fresh'), 9000)
      }
    }
    b.hidden = !on
  }
  const sep = ui.nav.querySelector('.navsep')
  if (sep) sep.hidden = false
}
