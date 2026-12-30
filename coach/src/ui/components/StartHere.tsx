// HUNGER: "Start here" on the Main screen. The few things that make the app work well, each one button, ticked
// off as they are done: the map pictures, the item pictures, a check that your map reads, a check that your stash
// reads, keeping your raid records, the guns you take in, and watching your screen. Hidden once you say so.

import { useState } from 'react'
import { PICTURE_MAPS } from '../../core/hunger/atlas.ts'
import type { CoachSettings } from '../../core/settings.ts'
import { itemPictures, usePictures } from '../itemPictures.ts'
import type { CoachSession, SessionState } from '../session.ts'
import { ReadingCheck } from './ReadingCheck.tsx'
import { StashScan } from './StashScan.tsx'
import { GunPicker } from './GunPicker.tsx'

interface Props {
  readonly state: SessionState
  readonly session: CoachSession
  readonly settings: CoachSettings
  readonly capturing: boolean
  readonly onWatch: () => void
  readonly say: (t: string) => void
}

interface Step {
  readonly id: string
  readonly done: boolean
  readonly title: string
  readonly why: string
  readonly button: string
  readonly busy?: string | null
  readonly run: () => void
}

export function StartHere({ state, session, settings, capturing, onWatch, say }: Props) {
  const [kit, setKit] = useState(false)
  const pics = usePictures()
  const [check, setCheck] = useState(false)
  const [scan, setScan] = useState(false)
  const hidden = settings.context.hunger?.startHidden === 1
  const [chosen, setOpen] = useState<boolean | null>(null)
  const missing = PICTURE_MAPS.filter((id) => !state.mapPictures[id]).length
  const steps: Step[] = [
    {
      id: 'maps',
      done: missing === 0,
      title: 'Get the map pictures',
      why: 'Every map, with places, quests and your position drawn on it.',
      button: 'Get them',
      busy: state.everyMap ? `Getting… ${state.everyMap.done} of ${state.everyMap.total}` : null,
      run: () => void session.fetchEveryMap().then(say),
    },
    {
      id: 'items',
      done: pics.status === 'ready' && pics.items > 0,
      title: 'Get the item pictures',
      why: 'Item lists show pictures, and the stash scan needs them.',
      button: 'Get them',
      busy: pics.status === 'fetching' ? 'Getting…' : null,
      run: () => void itemPictures.download(),
    },
    {
      id: 'map-check',
      done: !!session.markerPrint() && session.hasMapBox(),
      title: 'Check my map reading',
      why: 'One screenshot with the map open: it finds you, or shows what to fix.',
      button: 'Check it',
      run: () => setCheck(true),
    },
    {
      id: 'stash',
      done: Object.keys(state.stash.stash).length > 0,
      title: 'Read my stash',
      why: 'Your items counted, so quests, crafting and selling use them.',
      button: 'Scan it',
      run: () => setScan(true),
    },
    {
      id: 'records',
      done: !!settings.saveTendencies,
      title: 'Keep my raid records',
      why: 'Where you died, what killed you, your guns and hauls, saved on this PC.',
      button: 'Keep them',
      run: () => (session.keepRecords(), say('Your raid records are now kept on this PC.')),
    },
    {
      id: 'kit',
      done: session.raidKit().length > 0,
      title: 'Pick the guns you take in',
      why: 'Kept from raid to raid; your records show how each one does.',
      button: 'Pick',
      run: () => setKit(!kit),
    },
    {
      id: 'watch',
      done: capturing,
      title: 'Watch my screen',
      why: 'Finds you on the map and reads your items while you play.',
      button: 'Start',
      run: onWatch,
    },
  ]
  const left = steps.filter((s) => !s.done).length
  // Folded on its own once everything is ticked; your own Fold or Open wins.
  const open = chosen ?? left > 0
  const hide = (on: boolean) => {
    const ctx = settings.context
    session.settingsPatcher?.({ context: { ...ctx, hunger: { ...(ctx.hunger ?? {}), startHidden: on ? 1 : 0 } } })
  }
  if (hidden)
    return (
      <p className="small muted start-shown">
        <button type="button" className="link-btn" onClick={() => hide(false)}>
          Show Start here{left ? ` (${left} to do)` : ''}
        </button>
      </p>
    )
  return (
    <section className="panel start" aria-labelledby="start-h">
      <div className="panel-head">
        <h2 id="start-h">
          Start here <span className="badge neutral">{left ? `${steps.length - left} of ${steps.length} done` : 'All set'}</span>
        </h2>
        <span className="btn-row">
          <button type="button" className="btn sm ghost" onClick={() => setOpen(!open)} aria-expanded={open}>
            {open ? 'Fold' : 'Open'}
          </button>
          <button type="button" className="btn sm ghost" onClick={() => hide(true)}>
            Hide
          </button>
        </span>
      </div>
      {open ? (
        <ol className="start-list">
          {steps.map((s) => (
            <li key={s.id} className={s.done ? 'done' : ''}>
              <span className="start-tick" aria-hidden>
                {s.done ? '✓' : ''}
              </span>
              <span className="start-text">
                <b>{s.title}</b>
                <span className="small muted">{s.why}</span>
              </span>
              {s.busy ? (
                <span className="small muted">{s.busy}</span>
              ) : (
                <button type="button" className={`btn sm${s.done ? ' ghost' : ' primary'}`} onClick={s.run} aria-label={`${s.title}${s.done ? ' (done)' : ''}`}>
                  {s.done ? 'Again' : s.button}
                </button>
              )}
            </li>
          ))}
        </ol>
      ) : null}
      {open && kit ? (
        <div className="nu-kit">
          <span className="qn-label">Guns you’re taking in</span>
          <GunPicker guns={session.raidKit()} label="Guns you’re taking in" onChange={(g) => session.setRaidKit(g)} />
        </div>
      ) : null}
      {check ? <ReadingCheck session={session} capturing={capturing} onClose={() => setCheck(false)} onStash={() => (setCheck(false), setScan(true))} /> : null}
      {scan ? <StashScan session={session} state={state} onClose={() => setScan(false)} /> : null}
    </section>
  )
}
