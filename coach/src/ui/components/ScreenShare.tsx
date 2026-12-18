// The Map tab's "Phone or tablet" block: the map on a second screen on the home network, read only, paired
// with a code. Off until the player turns it on, and off again when the app closes.

import { useEffect, useState } from 'react'
import type { ScreenStatus } from '../../../electron/secondScreen.ts'
import type { CoachSession } from '../session.ts'

const OFF: ScreenStatus = { on: false, urls: [], port: null, code: null, devices: 0, wrong: 0, error: null }
const spaced = (c: string) => `${c.slice(0, 3)} ${c.slice(3)}`

export function ScreenShare({ session }: { session: CoachSession }) {
  const [s, setS] = useState<ScreenStatus>(OFF)
  const [busy, setBusy] = useState(false)
  useEffect(() => {
    let live = true
    const look = () => void session.screenStatus().then((x) => live && setS(x), () => undefined)
    look()
    // While sharing: paired devices and a new code (after a pairing or wrong tries) show up here.
    const t = setInterval(look, 2000)
    return () => {
      live = false
      clearInterval(t)
    }
  }, [session])
  const run = (f: () => Promise<ScreenStatus>) => {
    setBusy(true)
    void f().then(setS, () => undefined).finally(() => setBusy(false))
  }
  return (
    <div className="hm-block ss" data-port={s.port ?? undefined}>
      <h3>Phone or tablet</h3>
      {s.on ? (
        <>
          {s.urls.length ? (
            <p className="small">
              On a phone or tablet on the same Wi-Fi as this PC, open{' '}
              {s.urls.map((u, i) => (
                <span key={u}>
                  {i ? ' or ' : ''}
                  <b className="ss-url">{u}</b>
                </span>
              ))}{' '}
              and enter the code <b className="ss-code">{s.code ? spaced(s.code) : '…'}</b>.
            </p>
          ) : (
            <p className="small">
              This PC has no home network address right now: connect it to your Wi-Fi or router and the address to open shows here. The code is <b className="ss-code">{s.code ? spaced(s.code) : '…'}</b>.
            </p>
          )}
          <p className="small muted">
            {s.devices ? `${s.devices} ${s.devices === 1 ? 'device' : 'devices'} paired.` : 'No device paired yet.'} A code pairs one device; the next gets a new one.
            {s.wrong ? ` ${s.wrong} wrong ${s.wrong === 1 ? 'code' : 'codes'} tried: after five the code changes.` : ''}
          </p>
          <div className="btn-row">
            <button type="button" className="btn sm" disabled={busy} onClick={() => run(() => session.screenNewCode())}>
              New code
            </button>
            <button type="button" className="btn sm" disabled={busy} onClick={() => run(() => session.screenStop())}>
              Stop sharing
            </button>
          </div>
          <p className="small muted">Windows may ask whether Sightline Coach can use networks: allow private networks only. Stop sharing forgets every paired device.</p>
        </>
      ) : (
        <>
          <p className="small">See this map on a phone or tablet while you play, without leaving the game: the map this tab shows, your pins, where you are, what is drawn on it and the raid timer, kept up to date.</p>
          <p className="small muted">Read only, nothing else is sent (no screen pictures, no keys), and only devices on your home network can open it, after typing a code shown here. Off until you turn it on, and off when the app closes.</p>
          <div className="btn-row">
            <button type="button" className="btn sm" disabled={busy} onClick={() => run(() => session.screenStart())}>
              Show the map on a phone or tablet
            </button>
          </div>
          {s.error ? <p className="small warn-text">{s.error}</p> : null}
        </>
      )}
    </div>
  )
}
