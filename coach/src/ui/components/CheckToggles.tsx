// HUNGER: the toggles for the check list. Which kinds it shows (key spawns, small-chance keys, vaults,
// locked doors, quest items, loot), how far it looks, whether it stays drawn on the map and follows you,
// and whether ticked lines stay. One set of choices, used by the Main screen's list and the Map tab, and
// remembered on this PC.

import { CHECK_FILTERS, CHECK_REACH, DEFAULT_CHECK_VIEW, type CheckFilter, type CheckView } from '../../core/hunger/checks.ts'
import type { CoachSession } from '../session.ts'

export function CheckToggles({ session, view, counts, located }: { session: CoachSession; view: CheckView; counts: Readonly<Record<CheckFilter, number>> | null; located: boolean }) {
  const order = CHECK_FILTERS.map((f) => f.id)
  const flip = (id: CheckFilter) => session.setCheckView({ show: order.filter((x) => (x === id ? !view.show.includes(x) : view.show.includes(x))) })
  const all = view.show.length === order.length
  const keysOnly = view.show.length === 1 && view.show[0] === 'key'
  return (
    <div className="ck-toggles" role="group" aria-label="What the check list shows">
      <div className="ck-kinds">
        {CHECK_FILTERS.map((f) => {
          const on = view.show.includes(f.id)
          return (
            <button key={f.id} type="button" className={`ck-chip ck-${f.id}${on ? ' on' : ''}`} aria-pressed={on} title={`${f.hint}. Click to ${on ? 'hide' : 'show'}.`} onClick={() => flip(f.id)}>
              <span className="ck-dot" aria-hidden="true" />
              {f.label}
              {counts ? <span className="ck-n">{counts[f.id]}</span> : null}
            </button>
          )
        })}
      </div>
      <div className="ck-row">
        <span className="segmented sm" role="radiogroup" aria-label="How far the check list looks">
          {CHECK_REACH.map((r) => (
            <button key={r.id} type="button" role="radio" aria-checked={(located ? view.reach : 'map') === r.id} disabled={!located && r.id !== 'map'} title={Number.isFinite(r.m) ? `${r.m} m, and ${r.keyM} m for key spawns` : 'Everything on the map'} onClick={() => session.setCheckView({ reach: r.id })}>
              {r.label}
            </button>
          ))}
        </span>
        <label className="ck-switch" title="Keep what is switched on drawn on your map. It follows you as you move.">
          <input type="checkbox" checked={view.onMap} onChange={(e) => session.setCheckView({ onMap: e.target.checked })} /> On the map
        </label>
        <label className="ck-switch" title="Take ticked lines out of the list and off the map">
          <input type="checkbox" checked={!view.ticked} onChange={(e) => session.setCheckView({ ticked: !e.target.checked })} /> Hide ticked
        </label>
        <span className="ck-quick">
          <button type="button" className="link-btn small" disabled={keysOnly} onClick={() => session.setCheckView({ show: ['key'] })}>
            Keys only
          </button>
          <button type="button" className="link-btn small" disabled={all} onClick={() => session.setCheckView({ show: DEFAULT_CHECK_VIEW.show })}>
            Everything
          </button>
        </span>
      </div>
    </div>
  )
}
