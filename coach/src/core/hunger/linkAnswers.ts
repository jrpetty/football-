// HUNGER: the raid log and "what the coach sees now" as short text, for the player's own Claude app over the local
// link (linkTools.ts). From the player's own records and HUD only.

import { moneyText } from './catalogue.ts'
import { expeditionStats, mapName, questNames, raidMinutes, whereName, type Expedition } from './expeditions.ts'
import { gunStats, killerStats } from './raidStats.ts'
import { clockText, deathHabit, momentText, replayNotes } from './replay.ts'
import { watchLine, watchPattern } from './watch.ts'

const day = (ms: number) => new Date(ms).toISOString().slice(0, 16).replace('T', ' ')

/** One raid on a line. */
function raidLine(e: Expedition): string {
  const mins = raidMinutes(e)
  const seen = e.watch ? watchLine(e.watch, e.outcome) : ''
  return [
    `${day(e.endedAt)} UTC · ${whereName(e)} · ${e.outcome === 'died' ? 'died' : 'got out'}${e.place ? ` near ${e.place}` : ''}`,
    mins !== null ? `${Math.max(1, Math.round(mins))} min` : '',
    e.killedBy ? `killed by: ${e.killedBy}` : '',
    e.kit?.length ? `guns: ${e.kit.join(', ')}` : '',
    e.worth ? `${e.outcome === 'died' ? 'lost' : 'brought out'} about ${moneyText(e.worth)}` : '',
    questNames(e).length ? `quests ticked: ${questNames(e).join(', ')}` : '',
    e.note ? `their note: "${e.note}"` : '',
    seen ? `seen on their HUD: ${seen}` : '',
  ]
    .filter(Boolean)
    .join(' · ')
}

/** The player's raid records: the totals, the patterns, then the latest raids. */
export function raidLogText(raids: readonly Expedition[], latest: number, kept: boolean): string {
  if (!raids.length) return 'No raids logged in Sightline yet. They are logged when one ends (the coach notices it while it watches the screen, or the player presses Got out or Died).'
  const n = Math.max(1, Math.min(30, Math.round(latest) || 8))
  const s = expeditionStats(raids)
  const maps = [...new Set(raids.map((e) => e.map))].map((m) => {
    const on = raids.filter((e) => e.map === m)
    return `${mapName(m)} ${on.filter((e) => e.outcome === 'extracted').length} of ${on.length}`
  })
  const killers = killerStats(raids).slice(0, 5)
  const places = new Map<string, number>()
  for (const e of raids) if (e.outcome === 'died' && e.place) places.set(`${e.place} (${mapName(e.map)})`, (places.get(`${e.place} (${mapName(e.map)})`) ?? 0) + 1)
  const worst = [...places].filter(([, k]) => k >= 2).sort((a, b) => b[1] - a[1]).slice(0, 4)
  const guns = gunStats(raids).filter((g) => g.raids >= 2).slice(0, 5)
  const pattern = watchPattern(raids)
  const habit = deathHabit(raids)
  return [
    `${s.raids} raids logged: ${s.out} got out, ${s.died} died. Got out by map: ${maps.join('; ')}.${kept ? '' : ' (Kept only until Sightline closes: "Remember my games" is off.)'}`,
    killers.length ? `What killed them: ${killers.map((k) => `${k.killer} ${k.n}`).join(', ')}.` : '',
    worst.length ? `Where they die most: ${worst.map(([p, k]) => `${p} ${k} times`).join(', ')}.` : '',
    guns.length ? `Guns taken in: ${guns.map((g) => `${g.gun}, out ${g.out} of ${g.raids}`).join('; ')}.` : '',
    pattern ? `${pattern.text} ${pattern.fix}` : '',
    habit ? `${habit.text} ${habit.fix}` : '',
    `Latest ${Math.min(n, raids.length)}:`,
    ...[...raids].sort((a, b) => b.endedAt - a.endedAt).slice(0, n).map((e) => `- ${raidLine(e)}`),
  ]
    .filter(Boolean)
    .join('\n')
}

/** What was last read on the player's HUD, what was noticed, and how the last raid went. */
export function seenText(s: { readonly watching: boolean; readonly hud: readonly { readonly label: string; readonly value: string }[]; readonly hudAt: number | null; readonly notices: readonly { readonly text: string; readonly at: number }[]; readonly last: Expedition | null; readonly debrief: string | null }, now: number): string {
  const secs = (at: number) => `${Math.max(0, Math.round((now - at) / 1000))} s ago`
  return [
    s.watching ? '' : 'Sightline is not watching the screen by itself now (off, or looking only when asked), so this may be old or empty.',
    s.hud.length && s.hudAt ? `On their HUD (${secs(s.hudAt)}): ${s.hud.map((r) => `${r.label.toLowerCase()} ${r.value}`).join(', ')}.` : 'Nothing read on their HUD now.',
    s.notices.length ? `Noticed this raid: ${s.notices.map((n) => `${n.text} (${secs(n.at)})`).join(' ')}` : '',
    s.last ? `Last raid: ${raidLine(s.last)}${s.debrief && !s.last.watch ? ` · ${s.debrief}` : ''}` : '',
    s.last?.replay ? `How it went: ${replayNotes(s.last.replay, s.last.outcome).join(' ')} ${s.last.replay.moments.filter((m) => m.k !== 'gun').slice(-12).map((m) => `${clockText(m.t)} ${momentText(m)}`).join(', ')}.` : '',
  ]
    .filter(Boolean)
    .join('\n')
}
