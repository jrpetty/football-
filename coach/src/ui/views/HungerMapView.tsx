// HUNGER: the map tab. Your own picture of each map (a screenshot of the
// in-game map, cropped; or the screen held for this session) with your pins on
// it: loot spots, chests, keys, bosses, extracts, traders, players seen. Pin
// the named places once (the forts, mills, balloon points) so what you say
// later ("two players at Gunline Fort", "chest at the farm") lands on the map.
// Plus the raid timer and this raid's notes.

import { useEffect, useMemo, useRef, useState } from 'react'
import type { CoachSettings } from '../../core/settings.ts'
import { MAPS, WEAPON_RANGES, type HungerMap } from '../../core/hunger/data.ts'
import { direction, metres, metresText, reachLine, widthFrom, type PicPoint, type PicSize } from '../../core/range.ts'
import { minutesLeft, RAID_WARN_AT } from '../../core/hunger/raid.ts'
import { livePins, PIN_INFO, PIN_KINDS, pinAgo, type Pin, type PinKind } from '../../core/pins.ts'
import { MapCropper, PinMapCanvas } from '../components/pinMap.tsx'
import type { CoachSession, SessionState } from '../session.ts'

interface Props {
  readonly state: SessionState
  readonly session: CoachSession
  readonly settings: CoachSettings
  readonly capturing: boolean
}

const GAME = 'hunger'

/** The pin kind for a named place from the reference. */
const kindFor = (poiKind: string): PinKind => (/extract|dirigible|balloon/i.test(poiKind) ? 'extract' : /dungeon|crypt|undercroft|pit/i.test(poiKind) ? 'boss' : /camp|trader|vendor/i.test(poiKind) ? 'trader' : 'loot')

export function HungerMapView({ state, session, settings, capturing }: Props) {
  const [mapId, setMapId] = useState(session.hungerMap())
  const map: HungerMap = MAPS.find((m) => m.id === mapId) ?? MAPS[0]
  const picture = state.mapPictures[map.id] ?? null
  const [crop, setCrop] = useState<{ src: string; keep: boolean } | null>(null)
  // Setting where the in-game map is on the screen (a frame from the screen, drag a box).
  const [area, setArea] = useState<string | null>(null)
  const [layer, setLayer] = useState<'picture' | 'live'>('picture')
  const [locating, setLocating] = useState(false)
  const [note, setNote] = useState<string | null>(null)
  const [selected, setSelected] = useState<string | null>(null)
  const [focus, setFocus] = useState<{ id: string; nonce: number } | null>(null)
  const [hidden, setHidden] = useState<ReadonlySet<PinKind>>(new Set())
  const [code, setCode] = useState('')
  const [minutes, setMinutes] = useState(String(settings.context.hunger?.raidMinutes ?? 25))
  // The range finder: pins (normal), range (you and a target), or setting the picture's scale.
  const [tool, setTool] = useState<'pins' | 'range' | 'scale'>('pins')
  const [target, setTarget] = useState<PicPoint | null>(null)
  const [calib, setCalib] = useState<PicPoint[]>([])
  const [calibM, setCalibM] = useState('')
  const [picSize, setPicSize] = useState<PicSize | null>(null)
  const held = state.report?.profileId === 'hunger' ? String(state.report.context.weaponInHands ?? '') : ''
  const [weapon, setWeapon] = useState(() => WEAPON_RANGES.find((w) => held && w.name.toLowerCase() === held.toLowerCase())?.name ?? 'Brown Betty')
  const file = useRef<HTMLInputElement>(null)
  const now = Date.now()
  const [, tick] = useState(0)
  useEffect(() => {
    const t = setInterval(() => tick((n) => n + 1), 1000)
    return () => clearInterval(t)
  }, [])

  const pins = useMemo(() => livePins(state.pins, now).filter((p) => p.game === GAME && p.map === map.id), [state.pins, map.id, now])
  const shown = pins.filter((p) => !hidden.has(p.kind))
  const sel = pins.find((p) => p.id === selected) ?? null
  const pending = state.pendingPin && state.pendingPin.map === map.id ? state.pendingPin : null
  const named = new Set(pins.map((p) => p.label.toLowerCase()))
  const places = [...map.pois.filter((p) => !/other named/i.test(p.name)).map((p) => ({ name: p.name, kind: kindFor(p.kind), what: p.kind })), ...map.extracts.map((x) => ({ name: x.name, kind: 'extract' as PinKind, what: 'balloon' }))]

  const pickFile = async (f: File | undefined) => {
    if (!f) return
    setCrop({ src: URL.createObjectURL(f), keep: true })
  }
  const fromScreen = async () => {
    const frame = await session.screenFrame()
    if (!frame) {
      setNote('No screen frame yet. Start capture, open the map in game, then try again.')
      return
    }
    setCrop({ src: URL.createObjectURL(frame), keep: false })
  }
  const clock = state.raidClock
  const left = clock ? minutesLeft(clock, now) : null
  const widthM = state.mapScales[map.id] ?? null
  const you = state.myPos[map.id] ?? null
  const gun = WEAPON_RANGES.find((w) => w.name === weapon) ?? WEAPON_RANGES[0]
  const dist = you && target && widthM && picSize ? metres(you, target, picSize, widthM) : null
  const rings = gun?.fullM ? [{ m: gun.fullM, label: `${gun.name}: full damage ${gun.fullM} m` }, { m: gun.fullM * 2, label: `${gun.fullM * 2} m: much less` }] : []
  const onMapClick =
    tool === 'range'
      ? (x: number, y: number, shift: boolean) => {
          if (!you || shift) session.setMyPos(GAME, map.id, { x, y })
          else setTarget({ x, y })
        }
      : tool === 'scale'
        ? (x: number, y: number) => setCalib((c) => (c.length >= 2 ? [{ x, y }] : [...c, { x, y }]))
        : undefined

  return (
    <div className="page hunger-map">
      <h1>Map</h1>
      <p className="lede">Your map pictures with your own pins: loot spots, chests, keys, bosses, extracts. Say it (“chest in the barn”, “two players at Gunline Fort”) or click.</p>

      <section className="panel" aria-labelledby="hm-h">
        <div className="panel-head">
          <h2 id="hm-h">{map.name}</h2>
          <span className="segmented sm" role="radiogroup" aria-label="Map">
            {MAPS.map((m) => (
              <button key={m.id} type="button" role="radio" aria-checked={m.id === map.id} onClick={() => setMapId(m.id)}>
                {m.name}
              </button>
            ))}
          </span>
        </div>

        <div className="hm-live small" aria-live="polite">
          <button
            type="button"
            className="btn sm primary"
            disabled={!capturing || locating}
            title={capturing ? 'Open the in-game map, then press this: one look finds your marker' : 'Start capture first'}
            onClick={() => {
              setLocating(true)
              void session.locateNow().then((t) => (setNote(t), setLocating(false)))
            }}
          >
            {locating ? 'Looking…' : 'Locate me'}
          </button>
          <label title="Screen reading looks every few seconds while capturing, and places you whenever the in-game map is open (it costs a little per look; off: only when you press Locate me). Applies from the next capture start.">
            <input type="checkbox" checked={session.watchingMap()} onChange={(e) => session.setWatchMap(e.target.checked)} /> Watch for the map
          </label>
          <button
            type="button"
            className="btn sm"
            disabled={!capturing}
            onClick={() =>
              void session.screenFrame().then((f) => {
                if (f) setArea(URL.createObjectURL(f))
                else setNote('No screen frame yet: start capture and open the in-game map.')
              })
            }
          >
            Set map area
          </button>
          <span className="muted">
            {state.heldPos && state.heldPos.map === map.id ? 'Your position is read and shows when the expedition ends. ' : ''}
            {state.liveNote ?? (capturing ? 'Open the in-game map and press Locate me (or turn on Watch for the map).' : 'Start capture to read your position from the in-game map.')}
          </span>
        </div>
        {area ? (
          <MapCropper
            src={area}
            prompt="Drag a box over the part of your screen the in-game map fills (leave out menus and borders), then use it. Next time the map is open, just that part is read."
            onCancel={() => setArea(null)}
            onBox={(b) => {
              session.setMapBox(b)
              setNote('Map area set.')
              setArea(null)
            }}
          />
        ) : null}
        {state.liveView[map.id] && (!state.liveView[map.id].aligned || !picture) ? (
          <span className="segmented sm" role="radiogroup" aria-label="Which map picture">
            <button type="button" role="radio" aria-checked={layer === 'picture'} disabled={!picture} onClick={() => setLayer('picture')}>
              Your picture
            </button>
            <button type="button" role="radio" aria-checked={layer === 'live'} onClick={() => setLayer('live')}>
              Live view ({Math.max(0, Math.round((now - state.liveView[map.id].at) / 1000))} s ago)
            </button>
          </span>
        ) : null}
        {layer === 'live' && state.liveView[map.id] ? (
          <PinMapCanvas src={state.liveView[map.id].url} pins={[]} placing={null} onPlace={() => undefined} range={{ you: state.liveView[map.id].pos, target: null, rings: [], widthM: null }} />
        ) : crop ? (
          <MapCropper
            src={crop.src}
            onCancel={() => setCrop(null)}
            onDone={(png) => {
              void session.setMapPicture(GAME, map.id, png, crop.keep).then((ok) => setNote(ok ? (crop.keep ? 'Saved on this PC. Your pins sit on it.' : 'Held for this session only (frames from the screen are never saved). Import a screenshot to keep one.') : 'Could not use that picture (PNG under the size limit).'))
              setCrop(null)
            }}
          />
        ) : picture ? (
          <>
            <div className="segmented sm hm-tools" role="radiogroup" aria-label="Map tool">
              {(
                [
                  ['pins', 'Pins'],
                  ['range', 'Range finder'],
                  ['scale', 'Set scale'],
                ] as const
              ).map(([id, label]) => (
                <button key={id} type="button" role="radio" aria-checked={tool === id} onClick={() => (setTool(id), setCalib([]))}>
                  {label}
                </button>
              ))}
            </div>
            <PinMapCanvas
              src={picture.url}
              pins={shown}
              placing={pending ? `${pending.label}${pending.where ? ` (${pending.where})` : ''}` : null}
              onPlace={(x, y) => session.placePendingPin(GAME, x, y)}
              onSelect={(p) => (tool === 'range' ? setTarget({ x: p.x, y: p.y }) : setSelected(p.id))}
              selected={selected}
              focus={focus}
              range={tool !== 'pins' || you ? { you, target: tool === 'range' ? target : null, rings: tool === 'range' ? rings : [], widthM, calib: tool === 'scale' ? calib : undefined } : null}
              onMapClick={pending ? undefined : onMapClick}
              onSize={(s) => (setPicSize(s), session.noteMapShape(map.id, s.w, s.h))}
            />
            {tool === 'range' ? (
              <div className="range-readout small" aria-live="polite">
                {!you ? (
                  <span>
                    <b>Click where you are</b> (blue). Then click the target (red), or click a pin. Shift+click moves you.
                  </span>
                ) : !target ? (
                  <span>
                    <b>Click the target</b> (an enemy, a player you saw, a pin). Shift+click moves you.
                  </span>
                ) : !widthM ? (
                  <span>
                    Set the map's scale first (<button type="button" className="link-btn" onClick={() => setTool('scale')}>Set scale</button>): then distances are in metres.
                  </span>
                ) : (
                  <>
                    <span className="big">
                      {metresText(dist!)} {direction(you, target, picSize!)}
                    </span>
                    <span>{gun ? reachLine(gun, dist!) : ''}</span>
                  </>
                )}
                <label>
                  Weapon{' '}
                  <select className="sm" value={weapon} onChange={(e) => setWeapon(e.target.value)} aria-label="Weapon for range rings">
                    {WEAPON_RANGES.map((w) => (
                      <option key={w.name} value={w.name}>
                        {w.name}
                        {w.fullM ? ` (${w.fullM} m)` : w.noFalloff ? ' (no falloff)' : ''}
                      </option>
                    ))}
                  </select>
                </label>
                <span className="muted">
                  Ranges are community measurements from the first week of Early Access. The map's top is taken as north.{' '}
                  {target ? (
                    <button type="button" className="link-btn" onClick={() => setTarget(null)}>
                      Clear target
                    </button>
                  ) : null}
                </span>
              </div>
            ) : null}
            {tool === 'scale' ? (
              <div className="range-readout small">
                <span>
                  {widthM ? (
                    <>
                      Scale set: the picture is about <b>{widthM} m</b> wide.{' '}
                      <button type="button" className="link-btn" onClick={() => session.setMapScale(GAME, map.id, null)}>
                        Reset
                      </button>
                    </>
                  ) : (
                    'No scale yet.'
                  )}
                </span>
                <span>
                  Click two points you know the distance between (two ends of a bridge, two buildings you have paced out), then enter the metres. Or type the picture's full width if you know it.
                </span>
                <div className="btn-row">
                  <input className="sm" type="number" min={1} placeholder={calib.length === 2 ? 'Metres between the points' : 'Width in metres'} value={calibM} onChange={(e) => setCalibM(e.target.value)} style={{ width: 200 }} aria-label="Metres" />
                  <button
                    type="button"
                    className="btn sm primary"
                    disabled={!Number(calibM) || !picSize}
                    onClick={() => {
                      const m = Number(calibM)
                      const w = calib.length === 2 && picSize ? widthFrom(calib[0], calib[1], picSize, m) : m
                      if (w) {
                        session.setMapScale(GAME, map.id, w)
                        setNote(`Scale set: ${map.name} picture about ${Math.round(w)} m wide.`)
                        setCalib([])
                        setCalibM('')
                        setTool('range')
                      }
                    }}
                  >
                    {calib.length === 2 ? 'Set from the two points' : 'Set width'}
                  </button>
                  <span className="muted">{calib.length}/2 points</span>
                </div>
              </div>
            ) : null}
            <div className="btn-row">
              <span className="small muted">{picture.kept ? 'Picture saved on this PC.' : 'Picture held for this session only.'}</span>
              <button type="button" className="link-btn" onClick={() => file.current?.click()}>
                Replace with a screenshot
              </button>
              {capturing ? (
                <button type="button" className="link-btn" onClick={() => void fromScreen()}>
                  Take it from the screen
                </button>
              ) : null}
              <button type="button" className="link-btn" onClick={() => void session.forgetMapPicture(GAME, map.id)}>
                Remove picture
              </button>
            </div>
          </>
        ) : (
          <div className="hm-empty">
            <p className="small">
              HUNGER's map pictures belong to Good Fun Corporation and are not built in (no licence lets an app ship them). Add your own: open the map in game (study the map item first), take a screenshot (Steam: F12), then import it here and crop it to the map. Keep the same zoom each time so your pins line up.
            </p>
            <div className="btn-row">
              <button type="button" className="btn primary" onClick={() => file.current?.click()}>
                Import a screenshot
              </button>
              <button type="button" className="btn" onClick={() => void session.openLink('https://bit.ly/HUNGERpresskit')} title="Good Fun Corporation's press kit (trailers, logos, images); save a map image from it and import it here">
                Open the official press kit
              </button>
              {capturing ? (
                <button type="button" className="btn" onClick={() => void fromScreen()}>
                  Take it from the screen now
                </button>
              ) : (
                <span className="small muted">While capturing, you can also take it straight from the screen (kept for the session only).</span>
              )}
            </div>
          </div>
        )}
        <input ref={file} type="file" accept="image/png,image/jpeg,image/webp" hidden onChange={(e) => void pickFile(e.target.files?.[0])} />
        {note ? <p className="small muted">{note}</p> : null}
      </section>

      <section className="panel" aria-labelledby="hp-h">
        <div className="panel-head">
          <h2 id="hp-h">Pins</h2>
          <span className="muted small">Only what you said or clicked · kept on this PC</span>
        </div>
        <div className="btn-row dz-mark-kinds" role="group" aria-label="Add a pin">
          {PIN_KINDS.map((k) => (
            <button key={k} type="button" className={`btn sm${pending?.kind === k && !pending.where ? ' primary' : ''}`} disabled={!picture} onClick={() => session.startPin(pending?.kind === k ? null : k, PIN_INFO[k].label, map.id)}>
              <span className={`pin-glyph pin-${k}`} style={{ width: 16, height: 16, fontSize: 9 }}>
                {PIN_INFO[k].glyph}
              </span>{' '}
              {PIN_INFO[k].label}
            </button>
          ))}
        </div>
        {pending ? (
          <p className="small dz-placing">
            <b>Click the map to pin: {pending.label}{pending.where ? ` (${pending.where})` : ''}.</b>{' '}
            <button type="button" className="link-btn" onClick={() => session.startPin(null, '', map.id)}>
              Cancel
            </button>
          </p>
        ) : null}
        <div className="btn-row" role="group" aria-label="Show pins">
          {PIN_KINDS.filter((k) => pins.some((p) => p.kind === k)).map((k) => (
            <label key={k} className="small">
              <input
                type="checkbox"
                checked={!hidden.has(k)}
                onChange={(e) => {
                  const next = new Set(hidden)
                  if (e.target.checked) next.delete(k)
                  else next.add(k)
                  setHidden(next)
                }}
              />{' '}
              {PIN_INFO[k].label} ({pins.filter((p) => p.kind === k).length})
            </label>
          ))}
        </div>

        {sel ? (
          <div className="hm-selected small">
            <b>{sel.label}</b> <span className="muted">{PIN_INFO[sel.kind].label}{sel.note ? ` · ${sel.note}` : ''} · {pinAgo(sel.at, now)}{sel.hits ? ` · paid off ${sel.hits + 1} times` : ''}</span>
            {sel.loot?.length ? <div>Found here: {sel.loot.join(', ')}</div> : null}
            <div className="btn-row">
              {!PIN_INFO[sel.kind].sighting ? (
                <button type="button" className="btn sm" onClick={() => session.bumpPin(sel.id)}>
                  Paid off again
                </button>
              ) : null}
              <button type="button" className="btn sm" onClick={() => session.setMyPos(GAME, map.id, { x: sel.x, y: sel.y })}>
                I'm here
              </button>
              <button type="button" className="btn sm" onClick={() => (setTool('range'), setTarget({ x: sel.x, y: sel.y }))}>
                Range to it
              </button>
              <button type="button" className="btn sm ghost" onClick={() => (session.removePins([sel.id]), setSelected(null))}>
                Remove
              </button>
            </div>
          </div>
        ) : null}

        {pins.length ? (
          <ul className="dz-mark-list">
            {[...pins].sort((a, b) => (b.hits ?? 0) - (a.hits ?? 0) || a.kind.localeCompare(b.kind)).slice(0, 60).map((p: Pin) => (
              <li key={p.id}>
                <span className={`pin-glyph pin-${p.kind}`}>{PIN_INFO[p.kind].glyph}</span>
                <span className="dz-mark-text small">
                  <b>{p.label}</b>
                  {p.note ? <span className="muted"> · {p.note}</span> : null}
                  {p.loot?.length ? <span className="muted"> · {p.loot.join(', ')}</span> : null}
                  {PIN_INFO[p.kind].sighting ? <span className="muted"> · {pinAgo(p.at, now)}</span> : p.hits ? <span className="muted"> · ×{p.hits + 1}</span> : null}
                </span>
                <span className="dz-mark-actions">
                  <button type="button" className="link-btn" onClick={() => (setSelected(p.id), setFocus({ id: p.id, nonce: Date.now() }))}>
                    Show
                  </button>
                  <button type="button" className="link-btn" aria-label={`Remove ${p.label}`} onClick={() => session.removePins([p.id])}>
                    Remove
                  </button>
                </span>
              </li>
            ))}
          </ul>
        ) : (
          <p className="small muted">No pins on {map.name} yet.</p>
        )}

        <div className="btn-row">
          {pins.some((p) => PIN_INFO[p.kind].sighting) ? (
            <button type="button" className="btn sm ghost" onClick={() => session.removePins(pins.filter((p) => PIN_INFO[p.kind].sighting).map((p) => p.id))}>
              Clear sightings
            </button>
          ) : null}
          {pins.length ? (
            <button
              type="button"
              className="btn sm"
              onClick={() => {
                const c = session.pinsCode(pins.map((p) => p.id))
                void navigator.clipboard?.writeText(c).then(
                  () => setNote(`Copied a code with ${pins.length} pins. Your squad pastes it here (with their own picture of ${map.name}, framed the same way).`),
                  () => setCode(c),
                )
              }}
            >
              Share with squad
            </button>
          ) : null}
          <input className="sm" aria-label="Paste a pins code" placeholder="Paste a squad code…" value={code} onChange={(e) => setCode(e.target.value)} style={{ minWidth: 180 }} />
          <button
            type="button"
            className="btn sm"
            disabled={!code.trim()}
            onClick={() => {
              const n = session.importPins(code)
              setNote(n === null ? 'That is not a pins code (it starts with SLPINS1:).' : n ? `Added ${n} pins.` : 'You already have those pins.')
              if (n !== null) setCode('')
            }}
          >
            Add pins
          </button>
        </div>
      </section>

      <section className="panel" aria-labelledby="hn-h">
        <div className="panel-head">
          <h2 id="hn-h">Named places on {map.name}</h2>
          <span className="muted small">Pin them once; then say “players at …” and it lands on the map</span>
        </div>
        <div className="hm-places">
          {places.map((p) => (
            <button key={p.name} type="button" className={`chip${named.has(p.name.toLowerCase()) ? ' on' : ''}`} disabled={!picture} title={p.what} onClick={() => session.startPin(p.kind, p.name, map.id)}>
              {named.has(p.name.toLowerCase()) ? '✓ ' : ''}
              {p.name.replace(/ Dirigible$/, ' (balloon)')}
            </button>
          ))}
        </div>
        <p className="small muted">{map.summary}</p>
      </section>

      <section className="panel" aria-labelledby="hr-h">
        <div className="panel-head">
          <h2 id="hr-h">This raid</h2>
          <span className="muted small">Your own clock and notes, never read from the game</span>
        </div>
        {clock && left !== null && left > 0 ? (
          <p className={`raid-clock${left <= 5 ? ' warn-text' : ''}`}>
            <b>
              {Math.floor(left)}:{String(Math.floor((left % 1) * 60)).padStart(2, '0')}
            </b>{' '}
            <span className="small muted">left (warnings at {RAID_WARN_AT.join(', ')} min)</span>{' '}
            <button type="button" className="btn sm ghost" onClick={() => session.setRaidClock(null)}>
              Stop
            </button>
          </p>
        ) : (
          <div className="btn-row">
            <label className="small">
              Raid length{' '}
              <input className="sm" type="number" min={1} max={120} value={minutes} onChange={(e) => setMinutes(e.target.value)} style={{ width: 64 }} /> min
            </label>
            <button type="button" className="btn sm primary" onClick={() => session.setRaidClock({ endsAt: Date.now() + Math.max(1, Number(minutes) || 25) * 60_000, setAt: Date.now() })}>
              Start raid timer
            </button>
            <span className="small muted">Or say “raid started” / “30 minutes left”.</span>
          </div>
        )}
        {state.raidNotes.length ? (
          <>
            <ul className="small">
              {[...state.raidNotes].reverse().map((n) => (
                <li key={n.id}>
                  {n.text} at {n.where} <span className="muted">· {Math.max(0, Math.round((now - n.at) / 60_000))} min ago</span>
                </li>
              ))}
            </ul>
            <button type="button" className="btn sm ghost" onClick={() => session.clearRaidNotes()}>
              Clear notes
            </button>
          </>
        ) : (
          <p className="small muted">No notes this raid. Say “two players at the mill” or “heard shots by the fort”.</p>
        )}
      </section>
    </div>
  )
}
