// The capture picker for Electron on platforms without an OS picker (Windows,
// Linux, macOS < 15). It lists what the OS reports as shareable windows and
// screens; choosing one authorises exactly one capture request.

import { useCallback, useEffect, useState } from 'react'
import type { CaptureSource, SightlineBridge } from '../../../shared/bridge.ts'
import { Modal, Notice, Segmented } from './common.tsx'

export function SourcePicker(props: { bridge: SightlineBridge; /** This game has trouble when its window is shared: offer the screen first. */ preferScreen?: boolean; onPick: (id: string, name: string) => void; onCancel: () => void }) {
  const [sources, setSources] = useState<CaptureSource[] | null>(null)
  const [kind, setKind] = useState<'window' | 'screen'>(props.preferScreen ? 'screen' : 'window')
  const [selected, setSelected] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  const refresh = useCallback(() => {
    setError(null)
    // The OS capturer can come back empty the first time it is asked; try a couple more times before showing nothing.
    const attempt = (left: number): void =>
      void props.bridge
        .listSources()
        .then((list) => {
          if (list.length === 0 && left > 0) setTimeout(() => attempt(left - 1), 800)
          else setSources(list)
        })
        .catch((e: unknown) => setError(String(e)))
    attempt(2)
  }, [props.bridge])
  useEffect(refresh, [refresh])

  const shown = sources?.filter((s) => s.kind === kind) ?? []
  // With one screen there is nothing to choose between.
  const only = props.preferScreen && kind === 'screen' && shown.length === 1 ? shown[0].id : null
  const picked = shown.some((s) => s.id === selected) ? selected : only
  const choice = shown.find((s) => s.id === picked)

  return (
    <Modal title="Choose what to share" onClose={props.onCancel}>
      <div>
        <h1>Choose what Sightline can see</h1>
        <p className="lede">
          {props.preferScreen ? 'Pick the screen the game is on.' : 'Pick the game window (or a screen).'} Sightline will see only its pixels, analyse them on this computer, and keep
          nothing but the events it recognises. You can stop at any time.
        </p>
      </div>
      <div className="btn-row">
        <Segmented
          label="Source type"
          value={kind}
          onChange={setKind}
          options={[
            { value: 'window', label: 'Windows' },
            { value: 'screen', label: 'Screens' },
          ]}
        />
        <button type="button" className="btn sm ghost" onClick={refresh}>
          Refresh
        </button>
      </div>
      {kind === 'window' && (
        <Notice level="info">
          Some games freeze or crash while their window is shared (HUNGER has). If yours does, share the screen the game is
          on instead: that reads the finished picture and leaves the game alone.
        </Notice>
      )}
      {kind === 'screen' && (
        <Notice level={props.preferScreen ? 'info' : 'warning'}>
          {props.preferScreen
            ? 'The screen is the safe choice for this game: sharing its window has frozen it. A whole screen shows everything on it, so close what you would not want read.'
            : 'A whole screen shows everything on it — notifications, chats, other apps — and the game may not fill it. Share the game window instead whenever you can.'}
        </Notice>
      )}
      {error ? <p className="muted">Could not list windows: {error}</p> : null}
      {sources === null ? (
        <p className="muted">Looking for windows…</p>
      ) : shown.length === 0 ? (
        <div className="empty">No {kind === 'window' ? 'windows' : 'screens'} available to share.</div>
      ) : (
        <div className="sources" role="radiogroup" aria-label="Shareable sources">
          {shown.map((s) => (
            <button
              key={s.id}
              type="button"
              role="radio"
              aria-checked={picked === s.id}
              className="source"
              onClick={() => setSelected(s.id)}
              onDoubleClick={() => props.onPick(s.id, s.name)}
            >
              {s.thumbnail ? <img src={s.thumbnail} alt="" /> : <div className="thumb" />}
              <span className="name" title={s.name}>
                {s.name}
              </span>
            </button>
          ))}
        </div>
      )}
      <div className="btn-row" style={{ justifyContent: 'flex-end' }}>
        <span className="muted small" style={{ marginRight: 'auto' }}>
          Tip: borderless or fullscreen games line up best with game profiles.
        </span>
        <button type="button" className="btn ghost" onClick={props.onCancel}>
          Cancel
        </button>
        <button type="button" className="btn primary" disabled={!choice} onClick={() => choice && props.onPick(choice.id, choice.name)}>
          {choice ? `Share “${truncate(choice.name, 32)}”` : 'Share'}
        </button>
      </div>
    </Modal>
  )
}

function truncate(s: string, n: number): string {
  return s.length > n ? `${s.slice(0, n - 1)}…` : s
}
