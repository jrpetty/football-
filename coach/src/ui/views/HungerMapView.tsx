// HUNGER: the Map tab. Ask the map anything ("where are the watchtowers",
// "safest way out", "loot run for money", "where next") and the answer is drawn
// on it: places, numbered stops, route legs, you. The map picture from the fan
// atlas (the game's own map art, built into the app, or a newer copy fetched on
// your click; it lines up with the place positions exactly), your own screenshot
// (lined up by clicking places), or, with neither, a plain map from the positions.
// Every level under the three maps (the dungeons and the caves) has its own
// picture too. Click anywhere for what is there and the way to it; a scale bar
// shows the distances. Plus your pins, damage rings for the gun in your hands,
// the raid timer and this raid's plan.

import { useEffect, useMemo, useRef, useState, type FormEvent } from 'react'
import type { CloudStatus } from '../../../shared/cloud.ts'
import type { CoachSettings } from '../../core/settings.ts'
import { MAPS, WEAPON_RANGES, type HungerMap } from '../../core/hunger/data.ts'
import { ATLAS_SITE, fromPicture, isAtlasMap, isPictureMap, keyTier, levelOf, linedUp, linePair, MAP_LEVELS, nearWords, PICTURE_MAPS, toPicture, whereLine, type AtlasSpot, type MapLevel } from '../../core/hunger/atlas.ts'
import { balloons } from '../../core/hunger/routes.ts'
import { damageRings, direction, metres, metresText, reachLine, widthFrom, type PicPoint, type PicSize } from '../../core/range.ts'
import { minutesLeft, RAID_WARN_AT } from '../../core/hunger/raid.ts'
import { livePins, MARKER_COLOURS, MARKER_GLYPHS, PIN_INFO, PIN_KINDS, pinAgo, pinLook, type Pin, type PinKind } from '../../core/pins.ts'
import { MapCropper, markerColours, PinMapCanvas } from '../components/pinMap.tsx'
import { mapImageName, mapImageWithFooter } from '../mapImage.ts'
import { HungerDrawing, LAYERS, showBox, type LayerId } from '../components/hungerMap.tsx'
import { CheckToggles } from '../components/CheckToggles.tsx'
import { END_COLOURS, RaidEnds, type EndMark } from '../components/raidEnds.tsx'
import { QuizOverlay, QuizPanel, useMapQuiz } from '../components/MapQuiz.tsx'
import { RaidPlanner } from '../components/RaidPlanner.tsx'
import { ScreenShare } from '../components/ScreenShare.tsx'
import { TeachMarker } from '../components/TeachMarker.tsx'
import { ReadingCheck } from '../components/ReadingCheck.tsx'
import { LEVEL_MARKS, levelAskIn, levelAskLine, levelMarksOf, levelPins, levelSummary } from '../../core/hunger/levelMarks.ts'
import { agoText, expeditionLine, hotspotLine } from '../../core/hunger/expeditions.ts'
import '../expeditions.css'
import type { CoachSession, SessionState } from '../session.ts'

interface Props {
  readonly state: SessionState
  readonly session: CoachSession
  readonly settings: CoachSettings
  readonly capturing: boolean
  readonly cloud: CloudStatus
  /** Open Coach settings (live help is chosen there). */
  readonly onSettings: () => void
  /** On the Main screen: no page title, and the panels sit under the map. */
  readonly compact?: boolean
}

const GAME = 'hunger'

type Side = 'plan' | 'raid' | 'layers' | 'pins' | 'quiz' | 'setup'
type Tool = 'none' | 'me' | 'range' | 'scale' | 'lineup'

const FOCUS: readonly { readonly id: string; readonly label: string }[] = [
  { id: '', label: 'Anything good' },
  { id: 'money', label: 'Money' },
  { id: 'weapons', label: 'Weapons' },
  { id: 'armour', label: 'Armour' },
  { id: 'medical', label: 'Medical' },
  { id: 'ammo', label: 'Ammo' },
  { id: 'keys', label: 'Keys' },
  { id: 'food', label: 'Food' },
  { id: 'materials', label: 'Materials' },
  { id: 'quest', label: 'My quests' },
]

const QUICK: readonly { readonly q: string; readonly label: string }[] = [
  { q: 'safest way out', label: 'Safest way out' },
  { q: 'fastest way out', label: 'Fastest way out' },
  { q: 'loot run', label: 'Loot run' },
  { q: 'what should I check here', label: 'Check near me' },
  { q: 'where do keys spawn', label: 'Key spawns' },
  { q: 'show my quests on the map', label: 'My quests' },
  { q: 'where are the balloons', label: 'Balloons' },
  { q: 'where are the bosses', label: 'Bosses' },
  { q: 'where are the locked doors', label: 'Locked doors' },
]

/** The pin kind for a named place from the reference. */
const kindFor = (poiKind: string): PinKind => (/extract|dirigible|balloon/i.test(poiKind) ? 'extract' : /dungeon|crypt|undercroft|pit/i.test(poiKind) ? 'boss' : /camp|trader|vendor/i.test(poiKind) ? 'trader' : 'loot')

// Layers are remembered on this PC (per viewer, a convenience only).
const LAYER_KEY = 'sightline.hunger.layers'
function savedLayers(): Set<LayerId> {
  try {
    const v = JSON.parse(localStorage.getItem(LAYER_KEY) ?? 'null') as unknown
    if (Array.isArray(v)) return new Set(v.filter((x): x is LayerId => LAYERS.some((l) => l.id === x)))
  } catch {
    // Storage unavailable: the defaults.
  }
  return new Set<LayerId>(['location', 'extract'])
}

// Where raids ended, shown or not: remembered on this PC too.
const ENDS_KEY = 'sightline.hunger.ends'
function savedEndsOn(): boolean {
  try {
    return localStorage.getItem(ENDS_KEY) !== 'off'
  } catch {
    return true
  }
}
const clockText = (left: number) => `${Math.floor(left)}:${String(Math.floor((left % 1) * 60)).padStart(2, '0')}`
const cap = (t: string) => t.charAt(0).toUpperCase() + t.slice(1)

/** A level under a map as the Map tab shows it: its own picture, pins and spot; no places from the atlas. */
const levelMap = (l: MapLevel): HungerMap => ({ id: l.id, name: l.name, summary: '', unlock: null, raidMinutes: null, players: null, modes: [], pois: [], extracts: [], notes: '' })

export function HungerMapView({ state, session, settings, capturing, cloud, onSettings, compact = false }: Props) {
  const [mapId, setMapId] = useState(session.hungerMap())
  // The map picked somewhere else (Next up on the Main screen, Coach settings, a loading screen read): shown here.
  const chosen = session.hungerMap()
  useEffect(() => {
    setMapId((cur) => ((levelOf(cur)?.parent ?? cur) === chosen ? cur : chosen))
  }, [chosen])
  // A level under a map (a dungeon or a cave) has its own picture; its map is the one above it.
  const level = levelOf(mapId)
  const parent: HungerMap = MAPS.find((m) => m.id === (level?.parent ?? mapId)) ?? MAPS[0]
  const map: HungerMap = level ? levelMap(level) : parent
  const levelGroups = useMemo(() => {
    const groups = new Map<string, MapLevel[]>()
    for (const l of MAP_LEVELS.filter((x) => x.parent === parent.id)) groups.set(l.group, [...(groups.get(l.group) ?? []), l])
    return [...groups]
  }, [parent.id])
  const surface = session.surfaceFor(map.id)
  // The phone or tablet screen shows the map this tab shows.
  useEffect(() => session.setViewedMap(map.id), [session, map.id])
  const atlas = isAtlasMap(map.id) ? (state.atlases[map.id] ?? null) : null
  const picture = state.mapPictures[map.id] ?? null
  const [side, setSide] = useState<Side>('raid')
  const [tool, setTool] = useState<Tool>('none')
  const [layers, setLayers] = useState<Set<LayerId>>(savedLayers)
  const [labels, setLabels] = useState(true)
  const [ringsOn, setRingsOn] = useState(true)
  const [crop, setCrop] = useState<{ src: string; keep: boolean } | null>(null)
  const [area, setArea] = useState<string | null>(null)
  const [layer, setLayer] = useState<'picture' | 'live'>('picture')
  const [locating, setLocating] = useState(false)
  const [teach, setTeach] = useState(false)
  const [readCheck, setReadCheck] = useState(false)
  const youPrint = session.markerPrint()
  const [note, setNote] = useState<string | null>(null)
  const [selected, setSelected] = useState<string | null>(null)
  const [spot, setSpot] = useState<{ label: string; x: number; y: number } | null>(null)
  // A point clicked on the map (fractions of the picture): what is there.
  const [picked, setPicked] = useState<PicPoint | null>(null)
  // A kind ('k:chest') or a marker type of the player's own ('s:mk-…').
  const [pinKind, setPinKind] = useState('k:loot')
  const [find, setFind] = useState('')
  const [fly, setFly] = useState<{ box: { x0: number; y0: number; x1: number; y1: number }; nonce: number } | null>(null)
  const [focus, setFocus] = useState<{ id: string; nonce: number } | null>(null)
  const [hidden, setHidden] = useState<ReadonlySet<string>>(new Set())
  // A marker being moved (its next spot is the next click), one being edited, and the marker type form.
  const [moving, setMoving] = useState<string | null>(null)
  // Where raids ended (the expedition log): shown or not, the one clicked, and one whose spot the next click sets.
  const [endsOn, setEndsOn] = useState(savedEndsOn)
  const [endPick, setEndPick] = useState<string | null>(null)
  const [marking, setMarking] = useState<string | null>(null)
  // Saving the map as a picture; the box round the map (to find it on screen).
  const [saving, setSaving] = useState(false)
  const mapWrap = useRef<HTMLDivElement>(null)
  const [editing, setEditing] = useState<{ id: string; label: string; note: string; type: string } | null>(null)
  const [typeForm, setTypeForm] = useState<{ id: string | null; name: string; glyph: string; colour: string } | null>(null)
  const [code, setCode] = useState('')
  const [minutes, setMinutes] = useState(String(settings.context.hunger?.raidMinutes ?? 25))
  const [question, setQuestion] = useState('')
  const [asked, setAsked] = useState<string | null>(null)
  const [runFocus, setRunFocus] = useState('')
  const [target, setTarget] = useState<PicPoint | null>(null)
  const [calib, setCalib] = useState<PicPoint[]>([])
  const [calibM, setCalibM] = useState('')
  const [lineTo, setLineTo] = useState('')
  const [picSize, setPicSize] = useState<PicSize | null>(null)
  // The map quiz: it needs the place positions lined up with the picture (or the plain map). A round runs while its tab is open.
  const quizReady = !!atlas && !!surface?.align && linedUp(surface.align)
  const quiz = useMapQuiz({ session, map: map.id, atlas: quizReady ? atlas : null, book: state.quiz })
  const quizOn = quiz.active && side === 'quiz' && quizReady
  const held = state.report?.profileId === 'hunger' ? String(state.report.context.weaponInHands ?? '') : ''
  const heldGun = WEAPON_RANGES.find((w) => held && w.name.toLowerCase() === held.toLowerCase()) ?? null
  const [weapon, setWeapon] = useState(() => heldGun?.name ?? 'Brown Betty')
  const file = useRef<HTMLInputElement>(null)
  const now = Date.now()
  const [, tick] = useState(0)
  useEffect(() => {
    const t = setInterval(() => tick((n) => n + 1), 1000)
    return () => clearInterval(t)
  }, [])
  // The gun in your hands, when the screen shows one: the rings follow it.
  useEffect(() => {
    if (heldGun) setWeapon(heldGun.name)
  }, [heldGun?.name])
  // A new drawing on another map: show that map.
  useEffect(() => {
    const m = state.mapShow?.map
    if (m && m !== mapId) setMapId(m)
  }, [state.mapShow?.at])
  useEffect(() => {
    try {
      localStorage.setItem(LAYER_KEY, JSON.stringify([...layers]))
    } catch {
      // Not kept: fine.
    }
  }, [layers])
  useEffect(() => {
    try {
      localStorage.setItem(ENDS_KEY, endsOn ? 'on' : 'off')
    } catch {
      // Not kept: fine.
    }
  }, [endsOn])
  // A new quiz round: nothing picked, selected or measured, and the whole map in view.
  useEffect(() => {
    if (!quiz.round) return
    setPicked(null)
    setSpot(null)
    setSelected(null)
    setEndPick(null)
    setTarget(null)
    setTool('none')
    setMoving(null)
    setMarking(null)
    setFly({ box: { x0: 0, y0: 0, x1: 1, y1: 1 }, nonce: Date.now() })
  }, [quiz.round?.items])
  // Another map or level: what was picked, selected or aimed at belonged to the last one.
  useEffect(() => {
    setPicked(null)
    setSpot(null)
    setSelected(null)
    setTarget(null)
    setCalib([])
    setTool('none')
    setFly(null)
    setMoving(null)
    setEditing(null)
    setEndPick(null)
  }, [map.id])

  const pins = useMemo(() => livePins(state.pins, now).filter((p) => p.game === GAME && p.map === map.id), [state.pins, map.id, now])
  // Marks on the levels under this map: how many on each (its button shows it), and all of them for one squad code.
  const underPins = useMemo(() => levelPins(livePins(state.pins, now).filter((p) => p.game === GAME), parent.id), [state.pins, parent.id, now])
  const marksOn = (id: string) => underPins.pins.filter((p) => p.map === id).length
  const shareLevels = () => {
    const c = session.pinsCode(underPins.pins.map((p) => p.id))
    const n = underPins.pins.length
    void navigator.clipboard?.writeText(c).then(
      () => setNote(`Copied a code with ${n} ${n === 1 ? 'mark' : 'marks'} on ${underPins.levels} ${underPins.levels === 1 ? 'level' : 'levels'} under ${parent.name}. Your squad pastes it on their Pins tab.`),
      () => setCode(c),
    )
  }
  // Pins where they sit on this surface (pins kept on the atlas go through the line-up).
  const surfacePins = pins.flatMap((p) => {
    const at = session.onSurface(map.id, p, surface)
    return at ? [{ ...p, x: at.x, y: at.y }] : []
  })
  // Marker types of the player's own; a pin's type key ('k:chest' or 's:mk-…') for showing, hiding and editing.
  const styles = state.markerStyles[GAME] ?? []
  const typeKey = (p: Pin) => (p.style && styles.some((s) => s.id === p.style) ? `s:${p.style}` : `k:${p.kind}`)
  const typeOf = (v: string): { kind: PinKind; style?: string; name: string } => {
    const s = v.startsWith('s:') ? styles.find((x) => x.id === v.slice(2)) : undefined
    if (s) return { kind: 'note', style: s.id, name: s.name }
    const k = (PIN_KINDS as readonly string[]).includes(v.slice(2)) ? (v.slice(2) as PinKind) : 'note'
    return { kind: k, name: PIN_INFO[k].label }
  }
  const typeOptions = (
    <>
      <optgroup label="Kinds">
        {PIN_KINDS.map((k) => (
          <option key={k} value={`k:${k}`}>
            {PIN_INFO[k].label}
          </option>
        ))}
      </optgroup>
      {styles.length ? (
        <optgroup label="Your marker types">
          {styles.map((s) => (
            <option key={s.id} value={`s:${s.id}`}>
              {s.glyph} {s.name}
            </option>
          ))}
        </optgroup>
      ) : null}
    </>
  )
  const shown = surfacePins.filter((p) => !hidden.has(typeKey(p)))
  const sel = surfacePins.find((p) => p.id === selected) ?? null
  const movingPin = moving ? (pins.find((p) => p.id === moving) ?? null) : null
  const pending = state.pendingPin && state.pendingPin.map === map.id ? state.pendingPin : null
  const named = new Set(pins.map((p) => p.label.toLowerCase()))
  const places = [...map.pois.filter((p) => !/other named/i.test(p.name)).map((p) => ({ name: p.name, kind: kindFor(p.kind), what: p.kind })), ...map.extracts.map((x) => ({ name: x.name, kind: 'extract' as PinKind, what: 'balloon' }))]
  const show = state.mapShow && state.mapShow.map === map.id ? state.mapShow : null
  const me = session.meOnSurface(map.id)
  const meAtlas = session.meAtlas(map.id)
  const placed = !!state.myPos[map.id]
  const clock = state.raidClock
  const left = clock ? minutesLeft(clock, now) : null
  const widthM = surface?.widthM ?? null
  const gun = WEAPON_RANGES.find((w) => w.name === weapon) ?? WEAPON_RANGES[0]
  const rings = gun ? damageRings(gun) : []
  const dist = me && target && widthM && picSize ? metres(me, target, picSize, widthM) : null
  const live = session.liveAllowed()
  const chosenLive = session.liveChosen()
  const busy = state.atlasBusy === map.id
  const pictureBusy = state.pictureBusy === map.id
  // The fan atlas's own map picture: places sit on it exactly.
  const exact = !!surface?.align?.exact
  // The fan atlas's map art (on the three maps or a level): credited under the map.
  const official = !!picture?.exact
  // Where your raids ended on this map (or this level), from the expedition log.
  const atlasFor = (m: string) => (isAtlasMap(m) ? (state.atlases[m] ?? null) : null)
  const ends: EndMark[] = state.expeditions.flatMap((e) => {
    if (!e.at || (level ? e.level !== level.id : !!e.level || e.map !== map.id)) return []
    const p = session.onSurface(map.id, e.at, surface)
    return p ? [{ id: e.id, x: p.x, y: p.y, outcome: e.outcome, title: expeditionLine(e, atlasFor(e.map), now) }] : []
  })
  const onThisMap = state.expeditions.filter((e) => e.map === parent.id)
  const markingE = marking ? (state.expeditions.find((e) => e.id === marking) ?? null) : null
  const pickedEnd = endPick ? (state.expeditions.find((e) => e.id === endPick) ?? null) : null
  const lastE = state.lastExpedition && now - state.lastExpedition.at < 3 * 3600_000 ? (state.expeditions.find((e) => e.id === state.lastExpedition?.id) ?? null) : null
  const endRaid = (extracted: boolean) => setNote(session.endHaul(extracted))
  const startMarking = (id: string) => {
    setMarking(id)
    setEndsOn(true)
    setEndPick(null)
    setPicked(null)
    setSelected(null)
    setMoving(null)
  }
  const getPicture = () => void session.fetchMapPicture(map.id).then(setNote)
  const getEvery = () => void session.fetchEveryMap().then(setNote)
  // Save image: the map as it shows (zoom, route, markers, you), with a strip naming the map, the day and the map art.
  const saveImage = async () => {
    const el = mapWrap.current?.querySelector<HTMLElement>('.pin-map')
    if (!el || saving) return
    setSaving(true)
    try {
      el.scrollIntoView({ block: 'nearest' })
      el.classList.add('capturing')
      // Let the scroll settle and reach the screen before taking the picture.
      let r = el.getBoundingClientRect()
      for (let i = 0; i < 20; i++) {
        await new Promise((done) => requestAnimationFrame(() => requestAnimationFrame(done)))
        await new Promise((done) => setTimeout(done, 40))
        const now = el.getBoundingClientRect()
        if (i > 0 && now.top === r.top && now.left === r.left) break
        r = now
      }
      const shot = await session.captureMapImage({ x: r.left, y: r.top, width: r.width, height: r.height })
      el.classList.remove('capturing')
      if (!shot) return setNote('Could not take the picture of the map.')
      const day = new Date()
      const png = await mapImageWithFooter(shot, r.width, `${map.name} · ${day.toLocaleDateString('en-GB')} · Sightline Coach`, official ? "Map art: HUNGER's own (Good Fun Corporation), via hungermap.wiki" : '')
      const saved = await session.saveMapImage(png, mapImageName(map.name, day))
      setNote(saved.ok ? `Saved ${saved.name ?? 'the picture'}.` : (saved.error ?? 'Not saved.'))
    } catch {
      setNote('Could not save the picture of the map.')
    } finally {
      el.classList.remove('capturing')
      setSaving(false)
    }
  }
  const everyMissing = PICTURE_MAPS.filter((id) => !state.mapPictures[id]).length
  // Distances are known on the plain map, the atlas's picture, a lined-up screenshot, or with a scale set by hand.
  const scaleKnown = !!surface && !!widthM && (surface.kind === 'plain' || linedUp(surface.align) || !!state.mapScales[map.id])
  const pickedAtlas = picked && atlas && surface?.align && linedUp(surface.align) ? fromPicture(surface.align, surface.aspect, picked) : null
  const pickedFromMe = picked && me && widthM && picSize && scaleKnown ? { m: metres(me, picked, picSize, widthM), dir: direction(me, picked, picSize) } : null
  const spotOnSurface = spot && surface?.align ? toPicture(surface.align, surface.aspect, spot) : null
  // A place named after the dungeon under it ("The Pit", "The Undercroft"): its levels open from there.
  const bare = (t: string) => t.toLowerCase().replace(/^the\s+/, '').trim()
  const spotLevels = spot ? MAP_LEVELS.filter((l) => l.parent === parent.id && bare(l.group) === bare(spot.label)) : []
  // Names to find on the map: places, dungeon entrances, bosses and balloons.
  const findable = useMemo(() => {
    const m = new Map<string, AtlasSpot[]>()
    if (!atlas) return m
    for (const s of atlas.spots) if (s.c === 'location' || s.c === 'dungeon' || s.c === 'boss') m.set(s.n, [...(m.get(s.n) ?? []), s])
    for (const b of balloons(atlas)) m.set(b.label, [b.spot])
    return m
  }, [atlas])
  const onFind = (e: FormEvent) => {
    e.preventDefault()
    const q = find.trim().toLowerCase()
    if (!q || !atlas || !surface?.align) return
    const names = [...findable.keys()]
    const name = names.find((n) => n.toLowerCase() === q) ?? names.find((n) => n.toLowerCase().includes(q))
    if (!name) {
      setNote(`No place called "${find.trim()}" on ${map.name}. The Ask box knows quests, items and kinds of place.`)
      return
    }
    const spots = findable.get(name) ?? []
    if (spots.length === 1) {
      const p = toPicture(surface.align, surface.aspect, spots[0])
      setSpot({ label: name, x: spots[0].x, y: spots[0].y })
      setPicked(null)
      setSelected(null)
      setFly({ box: { x0: p.x - 0.02, y0: p.y - 0.02, x1: p.x + 0.02, y1: p.y + 0.02 }, nonce: Date.now() })
    } else session.showOnMap({ map: atlas.map, title: name, spots: spots.map((s) => ({ label: name, x: s.x, y: s.y, cat: s.c })) })
    setFind('')
  }
  // The line in the map's corner about the point under the pointer.
  const describe = surface
    ? (x: number, y: number): string | null => {
        const parts: string[] = []
        if (atlas && surface.align && linedUp(surface.align)) {
          const near = nearWords(atlas, fromPicture(surface.align, surface.aspect, { x, y }))
          if (near) parts.push(cap(near))
        }
        if (me && widthM && picSize && scaleKnown) parts.push(`${metresText(metres(me, { x, y }, picSize, widthM))} from you`)
        return parts.length ? parts.join(' · ') : null
      }
    : undefined
  // Lining up and setting the scale mean nothing on the atlas's own picture.
  useEffect(() => {
    if (exact && (tool === 'lineup' || tool === 'scale')) setTool('none')
  }, [exact])
  const pair = atlas ? linePair(atlas) : null
  const lineups = state.lineup[map.id] ?? []
  const locations = useMemo(() => (atlas ? atlas.spots.filter((s) => s.c === 'location' && !s.u).sort((a, b) => a.n.localeCompare(b.n)) : []), [atlas])
  const lineTarget: AtlasSpot | null = locations.find((s) => s.n === lineTo) ?? pair?.find((p) => !lineups.some((l) => l.label === p.n)) ?? pair?.[0] ?? null
  const allBalloons = useMemo(() => (atlas ? balloons(atlas) : []), [atlas])
  const up = state.raidMap.active[map.id] ?? []
  const route = state.raidMap.route && state.raidMap.route.map === map.id ? state.raidMap.route : null
  // The last answer to a question asked here (or by voice), for the strip over the map. On the Main screen, only one
  // asked here: the Companion beside it shows the rest.
  const entry = asked ? ([...state.conversation].reverse().find((e) => e.question === asked) ?? null) : compact ? null : (state.conversation.at(-1) ?? null)
  const fresh = entry && now - Date.parse(entry.askedAt) < 10 * 60_000 ? entry : null

  const ask = (q: string) => {
    const text = q.trim().slice(0, 500)
    if (!text) return
    const la = level ? levelAskIn(text) : null
    if (level && la) {
      if (la.act === 'place') {
        if (!session.startLevelMark(map.id, la.types[0].id)) return setNote('Your marker types are full: delete one on the Pins tab first.')
        setSide('pins')
        return setNote(`Click the map where the ${la.types[0].one} is.`)
      }
      const found = levelMarksOf(pins, map.id, la.types)
      setNote(levelAskLine(level, la.types, found))
      if (found.length) {
        const xs = found.map((p) => p.x)
        const ys = found.map((p) => p.y)
        setSelected(found[0].id)
        setFly({ box: { x0: Math.min(...xs) - 0.06, y0: Math.min(...ys) - 0.06, x1: Math.max(...xs) + 0.06, y1: Math.max(...ys) + 0.06 }, nonce: Date.now() })
      }
      return
    }
    setAsked(text)
    void session.askMap(text, cloud)
  }
  const onAsk = (e: FormEvent) => {
    e.preventDefault()
    ask(question)
    setQuestion('')
  }
  const pickFile = (f: File | undefined) => {
    if (f) setCrop({ src: URL.createObjectURL(f), keep: true })
  }
  const fromScreen = async () => {
    const frame = await session.screenFrame()
    if (!frame) {
      setNote('No screen frame yet. Start capture, open the map in game, then try again.')
      return
    }
    setCrop({ src: URL.createObjectURL(frame), keep: false })
  }
  const toggleLayer = (id: LayerId, on: boolean) => {
    const next = new Set(layers)
    if (on) next.add(id)
    else next.delete(id)
    setLayers(next)
  }
  const onMapClick =
    tool === 'me'
      ? (x: number, y: number) => {
          session.placeMe(map.id, { x, y })
          setTool('none')
          setNote('You are placed. Ask "safest way out" or "loot run".')
        }
      : tool === 'range'
        ? (x: number, y: number, shift: boolean) => {
            if (!me || shift) session.placeMe(map.id, { x, y })
            else setTarget({ x, y })
          }
        : tool === 'scale'
          ? (x: number, y: number) => setCalib((c) => (c.length >= 2 ? [{ x, y }] : [...c, { x, y }]))
          : tool === 'lineup' && lineTarget
            ? (x: number, y: number) => {
                session.addLineup(map.id, { x: lineTarget.x, y: lineTarget.y }, { x, y }, lineTarget.n)
                setLineTo('')
                const done = lineups.filter((l) => l.label !== lineTarget.n).length + 1
                setNote(done >= 2 ? `Lined up from ${done} places. A third, far from the others, checks it.` : `${lineTarget.n} placed. Now click the next place.`)
              }
            : undefined
  // The check list kept on the map (the surface only: a dungeon level has no place positions).
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const checksNow = useMemo(() => (level ? null : session.checksNow(map.id)), [session, map.id, level, state.myPos, state.raidMap.checked, state.checkView, state.stash, state.atlases, state.raidClock, state.status, state.report])
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const checkMarksOn = useMemo(() => (level ? [] : session.checkOverlay(map.id)), [checksNow])
  // Switched on: fly to them once (after that the map stays where you put it).
  const overlayOn = state.checkView.onMap
  const overlayWas = useRef(overlayOn)
  useEffect(() => {
    if (overlayOn && !overlayWas.current && surface && isAtlasMap(map.id) && checkMarksOn.length) {
      const b = showBox(surface, { map: map.id, title: '', spots: [{ label: 'You', x: 0, y: 0, cat: 'you' }, ...checkMarksOn.map((c) => ({ label: c.label, x: c.x, y: c.y, cat: 'container' as const }))] }, me)
      if (b) setFly({ box: { x0: b.x0 - 0.05, y0: b.y0 - 0.05, x1: b.x1 + 0.05, y1: b.y1 + 0.05 }, nonce: Date.now() })
    }
    overlayWas.current = overlayOn
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [overlayOn])
  const box = surface && show ? showBox(surface, show, me) : null
  const shownFrame = box && show ? { box, nonce: show.at } : null
  // The latest of the two: an answer's drawing, or a place found by name.
  const frame = fly && (!shownFrame || fly.nonce > shownFrame.nonce) ? fly : shownFrame

  return (
    <div className={`page hunger-map${compact ? ' compact' : ''}`}>
      <div className="hm-head">
        {compact ? null : <h1>Map</h1>}
        <span className="segmented sm" role="radiogroup" aria-label="Map">
          {MAPS.map((m) => (
            <button key={m.id} type="button" role="radio" aria-checked={m.id === parent.id} onClick={() => (setMapId(m.id), session.setHungerMap(m.id))}>
              {m.name}
            </button>
          ))}
        </span>
        <span className="hm-pills">
          {!compact && clock && left !== null && left > 0 ? (
            <span className={`badge ${left <= 5 ? 'warn' : 'neutral'}`} title={`Raid timer (warnings at ${RAID_WARN_AT.join(', ')} min)`}>
              ◷ {clockText(left)} left
            </span>
          ) : null}
          {capturing ? (
            <button type="button" className={`badge ${live ? 'ok' : 'warn'} hm-live-pill`} onClick={onSettings} title="Live help is chosen in Coach settings">
              {live ? (chosenLive ? 'Live help on (your choice)' : 'Live help: out of an expedition') : 'Live help off: answers wait for the end'}
            </button>
          ) : null}
        </span>
      </div>
      {compact ? null : <p className="lede">Ask the map, and the answer is drawn on it: places, quests, the safest or fastest way out, a loot run and where to go next.</p>}
      {levelGroups.length ? (
        <div className="hm-levels small" role="radiogroup" aria-label={`Levels of ${parent.name}`}>
          <button type="button" role="radio" aria-checked={!level} className={`chip${!level ? ' on' : ''}`} onClick={() => setMapId(parent.id)}>
            Surface
          </button>
          {levelGroups.map(([group, ls]) => (
            <span key={group} className="hm-level-group">
              <span className="muted">{group}</span>
              {ls.map((l) => (
                <button
                  key={l.id}
                  type="button"
                  role="radio"
                  aria-checked={level?.id === l.id}
                  aria-label={l.name}
                  title={`${l.name}${state.mapPictures[l.id] ? '' : ' (no picture yet)'}${marksOn(l.id) ? `: ${marksOn(l.id)} ${marksOn(l.id) === 1 ? 'mark' : 'marks'} of yours` : ''}`}
                  className={`chip${level?.id === l.id ? ' on' : ''}${state.mapPictures[l.id] ? '' : ' hm-level-empty'}`}
                  onClick={() => setMapId(l.id)}
                >
                  {l.short}
                  {marksOn(l.id) ? <span className="hm-level-n">{marksOn(l.id)}</span> : null}
                </button>
              ))}
            </span>
          ))}
        </div>
      ) : null}

      <div className="hm-grid">
        <section className="panel hm-main" aria-label={`${map.name} map`}>
          <form className="hm-ask" onSubmit={onAsk} role="search">
            <input value={question} onChange={(e) => setQuestion(e.target.value)} placeholder='Ask the map: "where are the watchtowers", "safest way out", "where can I find flour"…' aria-label="Ask the map" />
            <button type="submit" className="btn primary" disabled={!question.trim()}>
              Ask
            </button>
          </form>
          <div className="hm-quick" role="group" aria-label="Quick questions">
            {QUICK.map((c) => (
              <button key={c.q} type="button" className="chip" onClick={() => ask(c.q)}>
                {c.label}
              </button>
            ))}
            {route ? (
              <button type="button" className="chip on" onClick={() => ask('where next')}>
                Where next
              </button>
            ) : null}
            {show ? (
              <button type="button" className="chip" onClick={() => session.showOnMap(null)}>
                Clear drawing
              </button>
            ) : null}
          </div>

          {fresh ? (
            <div className={`hm-answer ${fresh.status}`} aria-live="polite">
              <span className="hm-answer-q">{fresh.question}</span>
              {fresh.status === 'thinking' ? (
                <span className="typing" aria-label="Thinking">
                  <span />
                  <span />
                  <span />
                </span>
              ) : fresh.status === 'answered' ? (
                <p>{fresh.answer}</p>
              ) : (
                <p className="small warn-text">{fresh.note}</p>
              )}
            </div>
          ) : null}
          {overlayOn && !level ? (
            <div className="hm-checks-on small">
              <b>Check list on the map</b>
              <span className="muted">
                {' '}
                · {checksNow?.held ? 'held until the expedition ends (live help is off)' : `${checkMarksOn.length} ${checkMarksOn.length === 1 ? 'mark' : 'marks'}${checksNow?.set?.located ? ', following you' : ''}`}
              </span>{' '}
              <button type="button" className="link-btn" onClick={() => session.setCheckView({ onMap: false })}>
                Take off
              </button>
            </div>
          ) : null}
          {show ? (
            <div className="hm-showing small">
              <b>{show.title}</b>
              {show.caption ? <span className="muted"> · {show.caption}</span> : null}
              <span className="muted"> · {show.spots.filter((s) => s.cat !== 'you').length} on the map</span>
              {surface?.kind === 'picture' && surface.align && !linedUp(surface.align) ? <span className="muted"> · rough until your picture is lined up (Setup)</span> : null}
            </div>
          ) : null}

          {readCheck ? <ReadingCheck session={session} capturing={capturing} onClose={() => setReadCheck(false)} /> : null}
          {teach ? <TeachMarker session={session} capturing={capturing} onClose={() => setTeach(false)} onSaid={setNote} /> : null}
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
              <button type="button" role="radio" aria-checked={layer === 'picture'} disabled={!surface} onClick={() => setLayer('picture')}>
                {picture ? (picture.exact ? 'Map picture' : 'Your picture') : 'Plain map'}
              </button>
              <button type="button" role="radio" aria-checked={layer === 'live'} onClick={() => setLayer('live')}>
                Live view ({Math.max(0, Math.round((now - state.liveView[map.id].at) / 1000))} s ago)
              </button>
            </span>
          ) : null}

          {layer === 'live' && state.liveView[map.id] ? (
            <PinMapCanvas src={state.liveView[map.id].url} pins={[]} placing={null} onPlace={() => undefined} range={{ you: state.liveView[map.id].pos, target: null, rings: [], widthM: null }} tall />
          ) : crop ? (
            <MapCropper
              src={crop.src}
              onCancel={() => setCrop(null)}
              onDone={(png) => {
                void session.setMapPicture(GAME, map.id, png, crop.keep).then((ok) => setNote(ok ? (crop.keep ? 'Saved on this PC. Line it up on the Setup tab so places land in the right spots.' : 'Held for this session only (frames from the screen are never saved). Import a screenshot to keep one.') : 'Could not use that picture (PNG under the size limit).'))
                setCrop(null)
              }}
            />
          ) : surface ? (
            <>
              {surface.kind === 'plain' ? (
                <div className="hm-plain small">
                  <span>
                    <b>Plain map</b>, drawn from the place positions.
                  </span>
                  <button type="button" className="btn sm primary" disabled={pictureBusy || busy || !isAtlasMap(map.id)} onClick={getPicture}>
                    {pictureBusy ? 'Getting the map picture…' : 'Get the map picture'}
                  </button>
                  <span className="muted">The game's own map art, as the fan atlas hungermap.wiki shows it: about 1.5 MB, kept on this PC, every place lined up on it.</span>
                </div>
              ) : null}
              <div ref={mapWrap}>
              {movingPin ? (
                <p className="small dz-placing">
                  <b>Click the map where {movingPin.label} goes.</b>{' '}
                  <button type="button" className="link-btn" onClick={() => setMoving(null)}>
                    Cancel
                  </button>
                </p>
              ) : markingE ? (
                <p className="small dz-placing">
                  <b>Click the map where the raid ended</b> ({markingE.outcome === 'died' ? 'died' : 'got out'}, {agoText(markingE.endedAt, now)}). In a dungeon or a cave, open its level first.{' '}
                  <button type="button" className="link-btn" onClick={() => setMarking(null)}>
                    Cancel
                  </button>
                </p>
              ) : null}
              <PinMapCanvas
                src={surface.url}
                pins={quizOn ? [] : shown}
                placing={quizOn ? (quiz.round?.mode === 'find' && !quiz.round.pick && quiz.item ? `your answer for ${quiz.item.name}` : null) : pending ? `${pending.label}${pending.where ? ` (${pending.where})` : ''}` : movingPin ? `${movingPin.label} (its new spot)` : markingE ? 'where the raid ended' : null}
                onPlace={(x, y) => {
                  if (quizOn) return void (surface.align && quiz.answerFind(fromPicture(surface.align, surface.aspect, { x, y })))
                  if (pending) return void session.placePendingPin(GAME, x, y)
                  if (movingPin) {
                    if (session.movePin(movingPin.id, x, y)) setNote(`Moved: ${movingPin.label}.`)
                    return setMoving(null)
                  }
                  if (markingE) {
                    session.setExpeditionSpot(markingE.id, map.id, { x, y })
                    const near = session.getState().expeditions.find((e) => e.id === markingE.id)?.place
                    setMarking(null)
                    setEndPick(markingE.id)
                    setNote(`Marked where the raid ended${near ? `, near ${near}` : ''}.`)
                  }
                }}
                onSelect={(p) => (tool === 'range' ? setTarget({ x: p.x, y: p.y }) : (setSelected(p.id), setSpot(null)))}
                selected={selected}
                focus={focus}
                frame={frame}
                tall
                range={tool === 'range' || tool === 'scale' ? { you: me, target: tool === 'range' ? target : null, rings: tool === 'range' ? rings : [], widthM, calib: tool === 'scale' ? calib : undefined } : null}
                onMapClick={quizOn || pending || movingPin || markingE ? undefined : onMapClick}
                onPick={quizOn || pending || movingPin || markingE ? undefined : (x, y) => (setPicked({ x, y }), setSpot(null), setSelected(null), setEndPick(null))}
                styles={styles}
                describe={quizOn ? undefined : describe}
                mark={quizOn ? null : (picked ?? spotOnSurface)}
                scaleM={scaleKnown ? widthM : null}
                onSize={(s) => (setPicSize(s), session.noteMapShape(map.id, s.w, s.h))}
                overlay={(size, k) =>
                  quizOn && quiz.round && surface.align ? (
                    <QuizOverlay round={quiz.round} item={quiz.item} align={surface.align} aspect={surface.aspect} size={size} k={k} />
                  ) : (
                  <>
                    <HungerDrawing surface={surface} size={size} k={k} show={show} layers={layers} checks={checkMarksOn} labels={labels} me={me} rings={ringsOn && tool !== 'range' ? rings : []} balloonsUp={up} onSpot={(s) => (setSpot(s), setSelected(null), setEndPick(null))} />
                    {endsOn ? <RaidEnds ends={ends} size={size} k={k} widthM={scaleKnown ? widthM : null} selected={endPick} onPick={markingE || pending || movingPin ? undefined : (id) => (setEndPick(id), setSelected(null), setSpot(null), setPicked(null))} /> : null}
                  </>
                  )
                }
              />
              </div>
              <div className="hm-toolbar small" role="group" aria-label="Map tools">
                <button type="button" className={`btn sm${tool === 'me' ? ' primary' : ''}`} aria-pressed={tool === 'me'} onClick={() => setTool(tool === 'me' ? 'none' : 'me')}>
                  {tool === 'me' ? 'Click where you are…' : placed ? 'Move me' : "I'm here"}
                </button>
                <button type="button" className={`btn sm${tool === 'range' ? ' primary' : ''}`} aria-pressed={tool === 'range'} onClick={() => (setTool(tool === 'range' ? 'none' : 'range'), setCalib([]))}>
                  Range finder
                </button>
                <label title="Damage rings round you for the weapon chosen (the one in your hands when the screen shows it)">
                  <input type="checkbox" checked={ringsOn} onChange={(e) => setRingsOn(e.target.checked)} /> Damage rings
                </label>
                <select className="sm" value={weapon} onChange={(e) => setWeapon(e.target.value)} aria-label="Weapon for the damage rings">
                  {WEAPON_RANGES.map((w) => (
                    <option key={w.name} value={w.name}>
                      {w.name}
                      {heldGun?.name === w.name ? ' (in hand)' : ''}
                      {w.fullM ? ` · ${w.fullM} m` : w.noFalloff ? ' · no falloff' : ''}
                    </option>
                  ))}
                </select>
                <button type="button" className="btn sm" disabled={saving} onClick={() => void saveImage()} title="The map as it shows now (your zoom, route, markers and you) as a PNG picture to share">
                  {saving ? 'Saving…' : 'Save image'}
                </button>
                {!me ? <span className="muted">Place yourself to see rings and routes.</span> : !widthM ? <span className="muted">Rings need the map's size (Setup).</span> : null}
                {atlas && surface.align && linedUp(surface.align) && !quizOn ? (
                  <form className="hm-find" onSubmit={onFind} role="search">
                    <input list="hm-find-list" className="sm" value={find} onChange={(e) => setFind(e.target.value)} placeholder="Find a place…" aria-label="Find a place" />
                    <datalist id="hm-find-list">
                      {[...findable.keys()].sort().map((n) => (
                        <option key={n} value={n} />
                      ))}
                    </datalist>
                  </form>
                ) : null}
              </div>
              {official ? (
                <p className="hm-credit small muted">
                  Map art: HUNGER's own (Good Fun Corporation), as{' '}
                  <a href={ATLAS_SITE} onClick={(e) => (e.preventDefault(), void session.openLink(ATLAS_SITE))}>
                    hungermap.wiki
                  </a>{' '}
                  shows it. {picture?.builtIn ? 'Built into the app.' : state.builtInPictures[map.id] ? 'Kept on this PC in place of the built-in picture (Setup puts that back).' : 'Kept on this PC (Setup removes it).'}
                </p>
              ) : null}
              {tool === 'range' ? (
                <div className="range-readout small" aria-live="polite">
                  {!me ? (
                    <span>
                      <b>Click where you are</b> (blue). Then click the target (red), or click a pin. Shift+click moves you.
                    </span>
                  ) : !target ? (
                    <span>
                      <b>Click the target</b> (an enemy, a player you saw, a pin). Shift+click moves you.
                    </span>
                  ) : !widthM || !picSize ? (
                    <span>Distances need the map's size: get place positions or set the scale on the Setup tab.</span>
                  ) : (
                    <>
                      <span className="big">
                        {metresText(dist!)} {direction(me, target, picSize)}
                      </span>
                      <span>{gun ? reachLine(gun, dist!) : ''}</span>
                    </>
                  )}
                  <span className="muted">
                    Ranges are community measurements from the first weeks of Early Access. The map's top is taken as north.{' '}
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
                    {state.mapScales[map.id] ? (
                      <>
                        Scale set: the picture is about <b>{state.mapScales[map.id]} m</b> wide.{' '}
                        <button type="button" className="link-btn" onClick={() => session.setMapScale(GAME, map.id, null)}>
                          Reset
                        </button>
                      </>
                    ) : (
                      'No scale yet.'
                    )}
                  </span>
                  <span>Click two points you know the distance between, then enter the metres. Or type the picture's full width if you know it.</span>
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
                          setTool('none')
                        }
                      }}
                    >
                      {calib.length === 2 ? 'Set from the two points' : 'Set width'}
                    </button>
                    <span className="muted">{calib.length}/2 points</span>
                  </div>
                </div>
              ) : null}
              {tool === 'lineup' ? (
                <div className="range-readout small" aria-live="polite">
                  <span>
                    <b>Click {lineTarget ? lineTarget.n : 'a place'} on your picture.</b> Two places far apart line it up; a third checks it.
                  </span>
                  <label>
                    Place{' '}
                    <select className="sm" value={lineTarget?.n ?? ''} onChange={(e) => setLineTo(e.target.value)} aria-label="Place to click on your picture">
                      {locations.map((s) => (
                        <option key={s.n} value={s.n}>
                          {s.n}
                          {lineups.some((l) => l.label === s.n) ? ' ✓' : ''}
                        </option>
                      ))}
                    </select>
                  </label>
                  <span className="muted">
                    {lineups.length ? `${lineups.length} placed${surface.align?.errM != null ? `; fits to about ±${surface.align.errM} m` : ''}.` : 'None placed yet.'}{' '}
                    <button type="button" className="link-btn" onClick={() => setTool('none')}>
                      Done
                    </button>
                  </span>
                </div>
              ) : null}
              {picked ? (
                <div className="hm-selected hm-here small" aria-live="polite">
                  <b>{pickedAtlas && atlas ? cap(whereLine(atlas, pickedAtlas)) : `This spot on ${map.name}`}</b>
                  {pickedFromMe ? (
                    <span className="muted">
                      {' '}
                      · {metresText(pickedFromMe.m)} {pickedFromMe.dir} of you
                    </span>
                  ) : !me ? (
                    <span className="muted"> · place yourself to see how far it is</span>
                  ) : !scaleKnown ? (
                    <span className="muted"> · distances need the map's scale (Setup)</span>
                  ) : null}
                  <div className="btn-row">
                    {pickedAtlas ? (
                      <>
                        <button type="button" className="btn sm primary" onClick={() => setNote(session.routeToSpot(map.id, pickedAtlas, 'the marked spot'))}>
                          Take me there
                        </button>
                        <button type="button" className="btn sm" onClick={() => setNote(session.routeToSpot(map.id, pickedAtlas, 'the marked spot', 'safest'))}>
                          Safest way there
                        </button>
                      </>
                    ) : null}
                    <button type="button" className="btn sm" onClick={() => (session.placeMe(map.id, picked), setPicked(null))}>
                      I'm here
                    </button>
                    <button type="button" className="btn sm" onClick={() => (setTool('range'), setTarget(picked))}>
                      Range to it
                    </button>
                    <span className="hm-pin-here">
                      <select className="sm" value={pinKind} onChange={(e) => setPinKind(e.target.value)} aria-label="Kind of pin">
                        {typeOptions}
                      </select>
                      <button
                        type="button"
                        className="btn sm"
                        onClick={() => {
                          const t = typeOf(pinKind)
                          session.pinHere(map.id, t.kind, t.name, picked, t.style)
                          setPicked(null)
                          setNote(`Pinned: ${t.name}.`)
                        }}
                      >
                        Pin here
                      </button>
                    </span>
                    <button type="button" className="btn sm ghost" onClick={() => setPicked(null)}>
                      Close
                    </button>
                  </div>
                </div>
              ) : null}
              {spot ? (
                <div className="hm-selected small">
                  <b>{spot.label}</b>
                  {meAtlas && atlas ? <span className="muted"> · about {Math.round(Math.hypot(spot.x - meAtlas.x, spot.y - meAtlas.y) * atlas.widthM)} m from you</span> : null}
                  <div className="btn-row">
                    <button type="button" className="btn sm primary" onClick={() => ask(`take me to ${spot.label}`)}>
                      Take me there
                    </button>
                    <button type="button" className="btn sm" onClick={() => ask(`safest route to ${spot.label}`)}>
                      Safest route there
                    </button>
                    <button type="button" className="btn sm" onClick={() => (session.setMyPos(GAME, map.id, { x: spot.x, y: spot.y, space: 'atlas' }), setSpot(null))}>
                      I'm here
                    </button>
                    <button type="button" className="btn sm ghost" onClick={() => setSpot(null)}>
                      Close
                    </button>
                  </div>
                  {spotLevels.length ? (
                    <div className="btn-row hm-spot-levels">
                      <span className="muted">The levels below:</span>
                      {spotLevels.map((l) => (
                        <button key={l.id} type="button" className="btn sm" aria-label={`Open ${l.name}`} onClick={() => setMapId(l.id)}>
                          {l.short}
                        </button>
                      ))}
                    </div>
                  ) : null}
                </div>
              ) : null}
              {pickedEnd ? (
                <div className="hm-selected small hm-end-pick" aria-live="polite">
                  <span className="re-key" style={{ background: END_COLOURS[pickedEnd.outcome] }} aria-hidden="true">
                    {pickedEnd.outcome === 'died' ? '✖' : '⇧'}
                  </span>
                  <b>{expeditionLine(pickedEnd, atlasFor(pickedEnd.map), now)}</b>
                  {pickedEnd.note ? <span className="muted"> “{pickedEnd.note}”</span> : null}
                  <div className="btn-row">
                    <button type="button" className="btn sm" onClick={() => startMarking(pickedEnd.id)}>
                      Move where it ended
                    </button>
                    <button type="button" className="btn sm" onClick={() => (session.setExpeditionSpot(pickedEnd.id, map.id, null), setEndPick(null), setNote('That raid is still in your log, without a spot.'))}>
                      Take it off the map
                    </button>
                    <button type="button" className="btn sm ghost" onClick={() => setEndPick(null)}>
                      Close
                    </button>
                  </div>
                </div>
              ) : null}
              {sel ? (
                <div className="hm-selected small">
                  <b>{sel.label}</b>{' '}
                  <span className="muted">
                    {pinLook(sel, styles).name}
                    {sel.note ? ` · ${sel.note}` : ''} · {pinAgo(sel.at, now)}
                    {sel.hits ? ` · paid off ${sel.hits + 1} times` : ''}
                  </span>
                  {sel.loot?.length ? <div>Found here: {sel.loot.join(', ')}</div> : null}
                  {editing && editing.id === sel.id ? (
                    <form
                      className="hm-pin-edit"
                      onSubmit={(e) => {
                        e.preventDefault()
                        const t = typeOf(editing.type)
                        if (session.editPin(sel.id, { label: editing.label, note: editing.note, ...(t.style ? { style: t.style } : { kind: t.kind }) })) setNote(`Saved: ${editing.label.trim() || sel.label}.`)
                        setEditing(null)
                      }}
                    >
                      <input className="sm" aria-label="Marker name" value={editing.label} maxLength={120} onChange={(e) => setEditing({ ...editing, label: e.target.value })} />
                      <input className="sm" aria-label="Marker note" placeholder="A note (optional)" value={editing.note} maxLength={300} onChange={(e) => setEditing({ ...editing, note: e.target.value })} />
                      <select className="sm" aria-label="Marker type" value={editing.type} onChange={(e) => setEditing({ ...editing, type: e.target.value })}>
                        {typeOptions}
                      </select>
                      <button type="submit" className="btn sm primary">
                        Save
                      </button>
                      <button type="button" className="btn sm ghost" onClick={() => setEditing(null)}>
                        Cancel
                      </button>
                    </form>
                  ) : null}
                  <div className="btn-row">
                    <button type="button" className="btn sm" onClick={() => setEditing({ id: sel.id, label: sel.label, note: sel.note ?? '', type: typeKey(sel) })}>
                      Edit
                    </button>
                    <button type="button" className="btn sm" onClick={() => (setMoving(sel.id), setSelected(null), setEditing(null))}>
                      Move
                    </button>
                    {!pinLook(sel, styles).sighting ? (
                      <button type="button" className="btn sm" onClick={() => session.bumpPin(sel.id)}>
                        Paid off again
                      </button>
                    ) : null}
                    <button type="button" className="btn sm" onClick={() => session.placeMe(map.id, { x: sel.x, y: sel.y })}>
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
            </>
          ) : (
            <div className="hm-empty">
              <h3>Put {map.name} on screen</h3>
              {level ? (
                <p className="small">
                  <b>The map</b>: {level.name}, under {parent.name}, as the game's own map art. One download from{' '}
                  <a href={ATLAS_SITE} onClick={(e) => (e.preventDefault(), void session.openLink(ATLAS_SITE))}>
                    hungermap.wiki
                  </a>{' '}
                  (a fan atlas built from the game's data), under 1 MB, kept on this PC. The atlas has no place positions for levels: your pins, your spot and the range finder work on it.
                </p>
              ) : (
                <p className="small">
                  <b>The map</b>: the game's own map art with every place, balloon, boss and quest spot lined up on it, ready for routes and loot runs. One download from{' '}
                  <a href={ATLAS_SITE} onClick={(e) => (e.preventDefault(), void session.openLink(ATLAS_SITE))}>
                    hungermap.wiki
                  </a>{' '}
                  (a fan atlas built from the game's data), about 1.5 MB, kept on this PC. Nothing about you is sent.
                </p>
              )}
              <div className="btn-row">
                <button type="button" className="btn primary" disabled={busy || pictureBusy || !!state.everyMap || !isPictureMap(map.id)} onClick={getPicture}>
                  {pictureBusy ? (busy ? 'Getting place positions…' : 'Getting the map picture…') : `Get the map for ${map.name}`}
                </button>
                {level ? null : (
                  <button type="button" className="btn" disabled={busy || pictureBusy || !isAtlasMap(map.id)} onClick={() => void session.fetchAtlas(map.id)}>
                    {busy && !pictureBusy ? 'Getting place positions…' : 'Place positions only (plain map)'}
                  </button>
                )}
                <button type="button" className="btn" onClick={() => file.current?.click()}>
                  Import a screenshot of your map
                </button>
                {capturing ? (
                  <button type="button" className="btn" onClick={() => void fromScreen()}>
                    Take it from the screen
                  </button>
                ) : null}
              </div>
              {state.atlasNote && !busy && !pictureBusy ? <p className="small muted">{state.atlasNote}</p> : null}
              <p className="small">
                <button type="button" className="link-btn" disabled={pictureBusy || !!state.everyMap} onClick={getEvery}>
                  {state.everyMap ? `Getting every map… ${state.everyMap.done} of ${state.everyMap.total}` : `Or get every map at once (all ${PICTURE_MAPS.length}, about 15 MB)`}
                </button>
              </p>
              <p className="small muted">HUNGER's map art belongs to Good Fun Corporation and is not built into the app: it comes from the fan atlas when you ask. Or use your own screenshot (Steam: F12 with the map open), kept on this PC; places are drawn on it once lined up.</p>
            </div>
          )}
          <input ref={file} type="file" accept="image/png,image/jpeg,image/webp" hidden onChange={(e) => pickFile(e.target.files?.[0])} />
          {note ? <p className="small muted">{note}</p> : null}
        </section>

        <aside className="hm-side" aria-label="Map panels">
          <div className="segmented sm hm-side-tabs" role="tablist" aria-label="Map panels">
            {(
              [
                ['plan', 'Plan'],
                ['raid', 'Raid'],
                ['layers', 'Layers'],
                ['pins', `Pins${pins.length ? ` (${pins.length})` : ''}`],
                ['quiz', 'Quiz'],
                ['setup', 'Setup'],
              ] as const
            ).map(([id, label]) => (
              <button key={id} type="button" role="tab" aria-selected={side === id} onClick={() => setSide(id)}>
                {label}
              </button>
            ))}
          </div>

          {side === 'plan' ? (
            level || !atlas ? (
              <div className="hm-panel" role="tabpanel" aria-label="Plan">
                <div className="hm-block">
                  <h3>Plan a raid</h3>
                  {level ? (
                    <>
                      <p className="small">Raid plans are worked out on {parent.name}, from its place positions; the atlas has none for {level.name}.</p>
                      <div className="btn-row">
                        <button type="button" className="btn sm" onClick={() => setMapId(parent.id)}>
                          Back to {parent.name}
                        </button>
                      </div>
                    </>
                  ) : (
                    <p className="small">Raid plans need the place positions for {map.name} (Setup).</p>
                  )}
                </div>
              </div>
            ) : (
              <RaidPlanner key={map.id} session={session} state={state} atlas={atlas} map={atlas.map} placed={placed} minutes={minutes} onMinutes={setMinutes} left={left} onSaid={setNote} />
            )
          ) : null}

          {side === 'raid' ? (
            <div className="hm-panel" role="tabpanel" aria-label="Raid">
              <div className="hm-block">
                <h3>You</h3>
                <p className="small">{placed ? `Placed on ${map.name}. Say "I'm at Black Wood Mill", or click a place and press I'm here, to move.` : `Not placed yet. Press I'm here and click the map, say "I'm at" a place, or open the in-game map and press Locate me.`}</p>
                <div className="btn-row">
                  <button type="button" className={`btn sm${tool === 'me' ? ' primary' : ''}`} disabled={!surface} onClick={() => setTool(tool === 'me' ? 'none' : 'me')}>
                    {tool === 'me' ? 'Click the map…' : "I'm here"}
                  </button>
                  {level ? null : (
                    <button
                      type="button"
                      className="btn sm"
                      disabled={!capturing || locating}
                      title={capturing ? 'Open the in-game map, then press this: one look finds your marker' : 'Start capture first'}
                      onClick={() => {
                        setLocating(true)
                        void session.locateNow().then((t) => (setNote(t), setLocating(false)))
                      }}
                    >
                      {locating ? 'Looking…' : 'Locate me'}
                    </button>
                  )}
                  {level || !youPrint ? null : (
                    <label className="btn sm" title="A screenshot of the open in-game map: your marker is found on this PC">
                      From a screenshot…
                      <input
                        type="file"
                        accept="image/*"
                        hidden
                        onChange={(e) => {
                          const f = e.target.files?.[0]
                          e.target.value = ''
                          if (f) void session.findMeIn(f).then((t) => setNote(t ?? 'Could not read that picture.'))
                        }}
                      />
                    </label>
                  )}
                  {placed ? (
                    <button type="button" className="btn sm ghost" onClick={() => session.setMyPos(GAME, map.id, null)}>
                      Forget
                    </button>
                  ) : null}
                </div>
              </div>

              {level ? (
                <div className="hm-block">
                  <h3>Routes</h3>
                  <p className="small">Routes, loot runs and balloons are worked out on {parent.name}, from its place positions; the atlas has none for {level.name}.</p>
                  <div className="btn-row">
                    <button type="button" className="btn sm" onClick={() => setMapId(parent.id)}>
                      Back to {parent.name}
                    </button>
                  </div>
                </div>
              ) : null}

              {level ? null : (
              <div className="hm-block">
                <h3>Way out</h3>
                <div className="btn-row">
                  <button type="button" className="btn sm primary" onClick={() => ask('safest way out')}>
                    Safest
                  </button>
                  <button type="button" className="btn sm" onClick={() => ask('best way out')}>
                    Best
                  </button>
                  <button type="button" className="btn sm" onClick={() => ask('fastest way out')}>
                    Fastest
                  </button>
                </div>
                <p className="small muted">Safest keeps away from the players and shots you reported, bosses and traps; fastest is the shortest run to a balloon. Mark the balloons that are up below for a sharper answer.</p>
              </div>
              )}

              {level ? null : (
              <div className="hm-block">
                <h3>Loot run</h3>
                <div className="hm-chips" role="radiogroup" aria-label="What the run is for">
                  {FOCUS.map((f) => (
                    <button key={f.id} type="button" role="radio" aria-checked={runFocus === f.id} className={`chip${runFocus === f.id ? ' on' : ''}`} onClick={() => setRunFocus(f.id)}>
                      {f.label}
                    </button>
                  ))}
                </div>
                <div className="btn-row">
                  <button type="button" className="btn sm primary" onClick={() => ask(runFocus ? `loot run for ${runFocus}` : 'loot run')}>
                    Plan a loot run
                  </button>
                  {route ? (
                    <button type="button" className="btn sm" onClick={() => ask('where next')}>
                      Where next?
                    </button>
                  ) : null}
                </div>
                {route ? (
                  <ol className="hm-stops small">
                    {route.stops.map((s) => {
                      const done = state.raidMap.visited.includes(s.label)
                      return (
                        <li key={s.label} className={done ? 'done' : ''}>
                          <label>
                            <input type="checkbox" checked={done} onChange={(e) => session.setLooted(s.label, e.target.checked)} /> {s.label}
                          </label>
                        </li>
                      )
                    })}
                    {route.extract ? <li className="hm-stop-out">Then out: {route.extract.label}</li> : null}
                  </ol>
                ) : (
                  <p className="small muted">A run uses where you are, the time left on the raid timer, your party size, your quests and keys, and the danger you reported.</p>
                )}
              </div>
              )}

              {atlas ? (
                <div className="hm-block">
                  <h3>Balloons up this raid</h3>
                  <p className="small muted">{up.length ? `${up.length} marked up: routes out use only these.` : 'None marked: routes out consider every balloon spot.'}</p>
                  <div className="hm-balloons">
                    {allBalloons.map((b) => (
                      <label key={b.key} className={`chip${up.includes(b.key) ? ' on' : ''}`}>
                        <input type="checkbox" checked={up.includes(b.key)} onChange={(e) => session.setBalloon(map.id, b.key, e.target.checked)} /> {b.label.replace(/^Balloon /, '')}
                      </label>
                    ))}
                  </div>
                </div>
              ) : null}

              <div className="hm-block">
                <h3>This raid</h3>
                {clock && left !== null && left > 0 ? (
                  <p className={`raid-clock${left <= 5 ? ' warn-text' : ''}`}>
                    <b>{clockText(left)}</b> <span className="small muted">left</span>{' '}
                    <button type="button" className="btn sm ghost" onClick={() => session.setRaidClock(null)}>
                      Stop
                    </button>
                  </p>
                ) : (
                  <div className="btn-row">
                    <label className="small">
                      <input className="sm" type="number" min={1} max={120} value={minutes} onChange={(e) => setMinutes(e.target.value)} style={{ width: 56 }} aria-label="Raid length in minutes" /> min
                    </label>
                    <button type="button" className="btn sm primary" onClick={() => session.setRaidClock({ endsAt: Date.now() + Math.max(1, Number(minutes) || 25) * 60_000, setAt: Date.now() })}>
                      Start raid timer
                    </button>
                  </div>
                )}
                <div className="btn-row hm-raid-end" role="group" aria-label="The raid ended">
                  <span className="small muted">Raid over?</span>
                  <button type="button" className="btn sm" onClick={() => endRaid(true)} title="Your haul goes into the stash and the raid goes in your expedition log">
                    Got out
                  </button>
                  <button type="button" className="btn sm" onClick={() => endRaid(false)} title="This raid's haul is off your list and the raid goes in your expedition log">
                    Died
                  </button>
                </div>
                {lastE ? (
                  <p className="small hm-last-end">
                    Logged: {expeditionLine(lastE, atlasFor(lastE.map), now)}{' '}
                    <button type="button" className="link-btn" onClick={() => startMarking(lastE.id)}>
                      {lastE.at ? 'Move where it ended' : 'Mark where it ended'}
                    </button>
                  </p>
                ) : null}
                {state.raidNotes.length ? (
                  <>
                    <ul className="small hm-notes">
                      {[...state.raidNotes]
                        .reverse()
                        .slice(0, 8)
                        .map((n) => (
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
                  <p className="small muted">Say "two players at the mill" or "heard shots by the fort": safe routes keep away from them.</p>
                )}
                {state.raidMap.visited.length || up.length || route ? (
                  <button type="button" className="btn sm ghost" onClick={() => session.resetRaidMap()}>
                    New raid: clear balloons, looted places and the run
                  </button>
                ) : null}
              </div>
            </div>
          ) : null}

          {side === 'layers' ? (
            <div className="hm-panel" role="tabpanel" aria-label="Layers">
              {level ? (
                <p className="small">The atlas has no place positions for {level.name}, so there are no layers to show. Pins work on it (Pins tab).</p>
              ) : !atlas ? (
                <p className="small">
                  Layers come from the place positions.{' '}
                  <button type="button" className="link-btn" disabled={busy || !isAtlasMap(map.id)} onClick={() => void session.fetchAtlas(map.id)}>
                    {busy ? 'Getting them…' : `Get place positions for ${map.name}`}
                  </button>
                </p>
              ) : null}
              <ul className="hm-layers" hidden={!!level}>
                {LAYERS.map((l) => {
                  const n = atlas ? atlas.spots.filter((s) => (l.id === 'key' ? keyTier(s) === 'must' : s.c === l.id && !(l.id === 'extract' && s.u))).length : 0
                  return (
                    <li key={l.id}>
                      <label title={l.hint}>
                        <input type="checkbox" checked={layers.has(l.id)} disabled={!atlas} onChange={(e) => toggleLayer(l.id, e.target.checked)} /> <span className={`hz-key hz-key-${l.id}`} aria-hidden="true" /> {l.label}
                        {atlas ? <span className="muted"> ({n})</span> : null}
                      </label>
                    </li>
                  )
                })}
              </ul>
              {level ? null : (
                <>
                  <label className="small">
                    <input type="checkbox" checked={labels} onChange={(e) => setLabels(e.target.checked)} /> Names (when zoomed in)
                  </label>
                  <p className="small muted">Click anything drawn to get a route to it, or anywhere else for what is there. Positions come from a fan atlas of the first weeks of Early Access: patches can move things.</p>
                </>
              )}
              {level || !atlas ? null : (
                <div className="hm-block hm-checkview">
                  <h3>What to check</h3>
                  {checksNow?.held ? (
                    <p className="small muted">Held until the expedition ends: live help is off (Coach settings).</p>
                  ) : (
                    <>
                      <CheckToggles session={session} view={state.checkView} counts={checksNow?.set?.counts ?? null} located={!!checksNow?.set?.located} />
                      <p className="small muted">
                        Switch kinds on or off, choose how far to look, and tick “On the map” to keep them drawn. The same choices drive the list on the Main screen. Where things can be, from the game's loot tables: not what is there now.
                      </p>
                    </>
                  )}
                </div>
              )}
              <div className="hm-block hm-ends">
                <h3>Where your raids ended</h3>
                <label className="small">
                  <input type="checkbox" checked={endsOn} onChange={(e) => setEndsOn(e.target.checked)} /> Show them on the map <span className="muted">({ends.length} on {map.name})</span>
                </label>
                <p className="small">
                  <span className="re-key" style={{ background: END_COLOURS.died }} aria-hidden="true">
                    ✖
                  </span>
                  died{' '}
                  <span className="re-key" style={{ background: END_COLOURS.extracted }} aria-hidden="true">
                    ⇧
                  </span>
                  got out. Where several overlap, the patch is deeper. Click a mark for that raid.
                </p>
                {(() => {
                  const line = level ? null : (hotspotLine(onThisMap, 'died', atlasFor, parent.id) ?? hotspotLine(onThisMap, 'extracted', atlasFor, parent.id))
                  const unplaced = onThisMap.filter((e) => !e.at).length
                  return (
                    <>
                      {line ? <p className="small">{line}</p> : null}
                      {!onThisMap.length ? (
                        <p className="small muted">No raids on {parent.name} in your log yet. Press Got out or Died (Raid tab) when one ends, or say "I died at the mill".</p>
                      ) : unplaced ? (
                        <p className="small muted">
                          {unplaced} of your {onThisMap.length} raids on {parent.name} have no spot.{' '}
                          {lastE && !lastE.at && lastE.map === parent.id ? (
                            <button type="button" className="link-btn" onClick={() => startMarking(lastE.id)}>
                              Mark where the last one ended
                            </button>
                          ) : (
                            'Say where next time ("I died at the mill"), or put yourself on the map during the raid.'
                          )}
                        </p>
                      ) : null}
                    </>
                  )
                })()}
              </div>
            </div>
          ) : null}

          {side === 'pins' ? (
            <div className="hm-panel" role="tabpanel" aria-label="Pins">
              {level ? (
                <div className="hm-block hm-level-marks">
                  <h3 className="small">Level marks</h3>
                  <p className="small muted">The atlas has no place positions on the levels: mark the ways up and down, key rooms, locked doors, bosses and traps as you find them. Each becomes a marker type of yours, to change like any other.</p>
                  <div className="btn-row" role="group" aria-label="Add a level mark">
                    {LEVEL_MARKS.map((t) => {
                      const look = styles.find((x) => x.id === t.id) ?? t
                      return (
                        <button
                          key={t.id}
                          type="button"
                          className={`btn sm${pending?.style === t.id ? ' primary' : ''}`}
                          disabled={!surface}
                          onClick={() => (pending?.style === t.id ? session.startPin(null, '', map.id) : session.startLevelMark(map.id, t.id) || setNote('Your marker types are full: delete one first.'))}
                        >
                          <span className="pin-glyph" style={{ ...markerColours(look.colour), width: 16, height: 16, fontSize: 9 }}>
                            {look.glyph}
                          </span>{' '}
                          {look.name}
                        </button>
                      )
                    })}
                  </div>
                  <p className="small">{levelSummary(pins, map.id) ? `Marked on ${level.name}: ${levelSummary(pins, map.id)}.` : `Nothing marked on ${level.name} yet.`} Ask "where is the way down" and your marks are shown.</p>
                </div>
              ) : null}
              {underPins.pins.length ? (
                <div className="btn-row">
                  <button type="button" className="btn sm" onClick={shareLevels}>
                    Share every level's marks ({underPins.pins.length})
                  </button>
                  <span className="small muted">
                    {underPins.levels} {underPins.levels === 1 ? 'level' : 'levels'} under {parent.name}, in one code
                  </span>
                </div>
              ) : null}
              <div className="btn-row dz-mark-kinds" role="group" aria-label="Add a pin">
                {PIN_KINDS.map((k) => (
                  <button key={k} type="button" className={`btn sm${pending?.kind === k && !pending.where && !pending.style ? ' primary' : ''}`} disabled={!surface} onClick={() => session.startPin(pending?.kind === k && !pending.style ? null : k, PIN_INFO[k].label, map.id)}>
                    <span className={`pin-glyph pin-${k}`} style={{ width: 16, height: 16, fontSize: 9 }}>
                      {PIN_INFO[k].glyph}
                    </span>{' '}
                    {PIN_INFO[k].label}
                  </button>
                ))}
                {styles.filter((s) => !level || !LEVEL_MARKS.some((t) => t.id === s.id)).map((s) => (
                  <button key={s.id} type="button" className={`btn sm${pending?.style === s.id ? ' primary' : ''}`} disabled={!surface} onClick={() => session.startPin(pending?.style === s.id ? null : 'note', s.name, map.id, s.id)}>
                    <span className="pin-glyph" style={{ ...markerColours(s.colour), width: 16, height: 16, fontSize: 9 }}>
                      {s.glyph}
                    </span>{' '}
                    {s.name}
                  </button>
                ))}
              </div>
              <div className="hm-block hm-marker-types">
                <h3 className="small">Your marker types</h3>
                {styles.length ? (
                  <ul className="dz-mark-list">
                    {styles.map((s) => (
                      <li key={s.id}>
                        <span className="pin-glyph" style={markerColours(s.colour)}>
                          {s.glyph}
                        </span>
                        <span className="dz-mark-text small">
                          <b>{s.name}</b>
                          <span className="muted"> · {state.pins.filter((p) => p.game === GAME && p.style === s.id).length} on your maps</span>
                        </span>
                        <span className="dz-mark-actions">
                          <button type="button" className="link-btn" aria-label={`Edit the marker type ${s.name}`} onClick={() => setTypeForm({ id: s.id, name: s.name, glyph: s.glyph, colour: s.colour })}>
                            Edit
                          </button>
                          <button type="button" className="link-btn" aria-label={`Delete the marker type ${s.name}`} onClick={() => (session.removeMarkerStyle(GAME, s.id), setNote(`Deleted the marker type ${s.name}; its markers stay, as notes.`))}>
                            Delete
                          </button>
                        </span>
                      </li>
                    ))}
                  </ul>
                ) : (
                  <p className="small muted">Make your own: a name, a symbol and a colour (a sniper spot, a hidden stash, a door that needs a key). They are kept on this PC, work on every map and level, and go with your pins when you share them.</p>
                )}
                {typeForm ? (
                  <form
                    className="hm-type-form"
                    onSubmit={(e) => {
                      e.preventDefault()
                      const ok = typeForm.id ? session.updateMarkerStyle(GAME, typeForm.id, typeForm) : !!session.addMarkerStyle(GAME, typeForm.name, typeForm.glyph, typeForm.colour)
                      if (!ok) return setNote('A marker type needs a name and a symbol of one or two characters.')
                      setNote(typeForm.id ? `Saved the marker type ${typeForm.name.trim()}.` : `Added the marker type ${typeForm.name.trim()}: pick it above, then click the map.`)
                      setTypeForm(null)
                    }}
                  >
                    <div className="hm-type-row">
                      <span className="pin-glyph hm-type-preview" style={markerColours(typeForm.colour)} aria-hidden="true">
                        {typeForm.glyph || '?'}
                      </span>
                      <input className="sm" aria-label="Marker type name" placeholder="Name (e.g. Sniper spot)" value={typeForm.name} maxLength={40} onChange={(e) => setTypeForm({ ...typeForm, name: e.target.value })} />
                      <input className="sm hm-glyph-input" aria-label="Marker symbol" value={typeForm.glyph} maxLength={8} onChange={(e) => setTypeForm({ ...typeForm, glyph: e.target.value })} />
                    </div>
                    <div className="hm-glyphs" role="group" aria-label="Pick a symbol">
                      {MARKER_GLYPHS.map((g) => (
                        <button key={g} type="button" className={`chip${typeForm.glyph === g ? ' on' : ''}`} aria-label={`Symbol ${g}`} onClick={() => setTypeForm({ ...typeForm, glyph: g })}>
                          {g}
                        </button>
                      ))}
                    </div>
                    <div className="hm-colours" role="group" aria-label="Pick a colour">
                      {MARKER_COLOURS.map((c) => (
                        <button key={c} type="button" className={`hm-swatch${typeForm.colour === c ? ' on' : ''}`} style={{ background: c }} aria-label={`Colour ${c}`} onClick={() => setTypeForm({ ...typeForm, colour: c })} />
                      ))}
                      <input type="color" className="hm-colour-any" aria-label="Any colour" value={typeForm.colour} onChange={(e) => setTypeForm({ ...typeForm, colour: e.target.value })} />
                    </div>
                    <div className="btn-row">
                      <button type="submit" className="btn sm primary">
                        {typeForm.id ? 'Save' : 'Add the marker type'}
                      </button>
                      <button type="button" className="btn sm ghost" onClick={() => setTypeForm(null)}>
                        Cancel
                      </button>
                    </div>
                  </form>
                ) : (
                  <button type="button" className="btn sm" onClick={() => setTypeForm({ id: null, name: '', glyph: MARKER_GLYPHS[0], colour: MARKER_COLOURS[0] })}>
                    New marker type
                  </button>
                )}
              </div>
              {pending ? (
                <p className="small dz-placing">
                  <b>
                    Click the map to pin: {pending.label}
                    {pending.where ? ` (${pending.where})` : ''}.
                  </b>{' '}
                  <button type="button" className="link-btn" onClick={() => session.startPin(null, '', map.id)}>
                    Cancel
                  </button>
                </p>
              ) : null}
              <div className="btn-row" role="group" aria-label="Show pins">
                {[...new Set(pins.map(typeKey))].map((k) => (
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
                    {typeOf(k).name} ({pins.filter((p) => typeKey(p) === k).length})
                  </label>
                ))}
              </div>
              {pins.length ? (
                <ul className="dz-mark-list">
                  {[...pins]
                    .sort((a, b) => (b.hits ?? 0) - (a.hits ?? 0) || a.kind.localeCompare(b.kind))
                    .slice(0, 60)
                    .map((p: Pin) => (
                      <li key={p.id}>
                        {(() => {
                          const look = pinLook(p, styles)
                          return (
                            <span className={`pin-glyph pin-${look.colour ? 'own' : p.kind}`} style={look.colour ? markerColours(look.colour) : undefined} title={look.name}>
                              {look.glyph}
                            </span>
                          )
                        })()}
                        <span className="dz-mark-text small">
                          <b>{p.label}</b>
                          {p.note ? <span className="muted"> · {p.note}</span> : null}
                          {p.loot?.length ? <span className="muted"> · {p.loot.join(', ')}</span> : null}
                          {pinLook(p, styles).sighting ? <span className="muted"> · {pinAgo(p.at, now)}</span> : p.hits ? <span className="muted"> · ×{p.hits + 1}</span> : null}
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
                <p className="small muted">No pins on {map.name} yet. Say "chest in the barn" or "two players at Gunline Fort", or pick a kind above and click the map.</p>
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
                        () => setNote(`Copied a code with ${pins.length} pins. Your squad pastes it on their Pins tab.`),
                        () => setCode(c),
                      )
                    }}
                  >
                    Share with squad
                  </button>
                ) : null}
              </div>
              <div className="btn-row">
                <input className="sm" aria-label="Paste a pins code" placeholder="Paste a squad code…" value={code} onChange={(e) => setCode(e.target.value)} style={{ minWidth: 160, flex: 1 }} />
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
              {places.length ? <h3 className="small">Named places</h3> : null}
              <div className="hm-places">
                {places.map((p) => (
                  <button key={p.name} type="button" className={`chip${named.has(p.name.toLowerCase()) ? ' on' : ''}`} disabled={!surface} title={p.what} onClick={() => session.startPin(p.kind, p.name, map.id)}>
                    {named.has(p.name.toLowerCase()) ? '✓ ' : ''}
                    {p.name.replace(/ Dirigible$/, ' (balloon)')}
                  </button>
                ))}
              </div>
            </div>
          ) : null}

          {side === 'quiz' ? (
            <div className="hm-panel" role="tabpanel" aria-label="Quiz">
              {level ? (
                <p className="small">The atlas has no place positions for {level.name}, so there is nothing to ask about here. The quiz works on {parent.name} and the other maps.</p>
              ) : (
                <QuizPanel quiz={quiz} mapName={map.name} ready={quizReady} onReset={() => session.resetQuiz(map.id)} />
              )}
            </div>
          ) : null}

          {side === 'setup' ? (
            <div className="hm-panel" role="tabpanel" aria-label="Setup">
              {level ? (
                <div className="hm-block">
                  <h3>Place positions</h3>
                  <p className="small">None for {level.name}: the atlas publishes a picture for each level, without place positions or a scale.</p>
                </div>
              ) : (
              <div className="hm-block">
                <h3>Place positions</h3>
                {atlas ? (
                  <p className="small">
                    {atlas.name}: {atlas.spots.filter((s) => s.c === 'location').length} places, {atlas.spots.filter((s) => s.c === 'extract' && !s.u).length} balloon spots, {atlas.spots.filter((s) => s.c === 'quest').length} quest spots. {state.builtInAtlases[map.id] ? 'Built into the app' : 'Fetched'} from hungermap.wiki, {new Date(atlas.fetchedAt).toLocaleDateString('en-GB')}.
                  </p>
                ) : (
                  <p className="small">One download of {map.name} from hungermap.wiki (a fan atlas built from the game's data), kept on this PC. Nothing about you is sent.</p>
                )}
                <div className="btn-row">
                  <button type="button" className={`btn sm${atlas ? '' : ' primary'}`} disabled={busy || !isAtlasMap(map.id)} onClick={() => void session.fetchAtlas(map.id)}>
                    {busy ? 'Getting…' : atlas ? 'Refresh' : `Get place positions for ${map.name}`}
                  </button>
                  {Object.keys(state.atlases).some((id) => !state.builtInAtlases[id]) ? (
                    <button type="button" className="btn sm ghost" onClick={() => void session.forgetAtlases()}>
                      {Object.keys(state.builtInAtlases).length ? 'Back to the built-in place positions' : 'Delete place positions'}
                    </button>
                  ) : null}
                </div>
                {state.atlasNote ? <p className="small muted">{state.atlasNote}</p> : null}
              </div>
              )}

              <div className="hm-block">
                <h3>Map picture</h3>
                <p className="small">
                  {picture?.builtIn
                    ? level
                      ? "The game's own map art (from hungermap.wiki), built into the app. The atlas has no place positions or scale for levels."
                      : "The game's own map art (from hungermap.wiki), built into the app. Places line up on it exactly."
                    : picture?.exact
                    ? level
                      ? "The game's own map art from hungermap.wiki, saved on this PC. The atlas has no place positions or scale for levels."
                      : "The game's own map art from hungermap.wiki, saved on this PC. Places line up on it exactly."
                    : picture
                      ? `Your ${picture.kept ? 'screenshot, saved on this PC' : 'picture from the screen, held for this session only'}.`
                      : atlas
                        ? 'None: the plain map is shown. Get the map picture (the game\'s own map art, about 1.5 MB) or import a screenshot of the in-game map.'
                        : 'None yet.'}
                </p>
                {level && state.atlasNote ? <p className="small muted">{state.atlasNote}</p> : null}
                <div className="btn-row">
                  {(!picture?.exact || picture.builtIn) && isPictureMap(map.id) ? (
                    <button type="button" className={`btn sm${picture ? '' : ' primary'}`} disabled={pictureBusy || busy || !!state.everyMap} onClick={getPicture} title={picture?.builtIn ? 'If a game update changed this map: its picture from the site, kept on this PC in place of the built-in one' : undefined}>
                      {pictureBusy ? 'Getting the map picture…' : picture?.builtIn ? 'Update from hungermap.wiki' : picture ? 'Replace with the map picture' : 'Get the map picture'}
                    </button>
                  ) : null}
                  <button type="button" className="btn sm" onClick={() => file.current?.click()}>
                    {picture ? 'Replace with a screenshot' : 'Import a screenshot'}
                  </button>
                  {capturing ? (
                    <button type="button" className="btn sm" onClick={() => void fromScreen()}>
                      Take it from the screen
                    </button>
                  ) : null}
                  {picture && !picture.builtIn ? (
                    <button type="button" className="btn sm ghost" onClick={() => void session.forgetMapPicture(GAME, map.id)}>
                      {state.builtInPictures[map.id] ? 'Back to the built-in map' : 'Remove picture'}
                    </button>
                  ) : null}
                  <button type="button" className="link-btn small" onClick={() => void session.openLink('https://bit.ly/HUNGERpresskit')} title="Good Fun Corporation's press kit">
                    Official press kit
                  </button>
                </div>
              </div>

              {picture && atlas && !exact ? (
                <div className="hm-block">
                  <h3>Line up your picture</h3>
                  <p className="small">
                    {surface?.align && surface.align.n >= 2
                      ? `Lined up from ${surface.align.n} places${surface.align.errM != null ? ` (fits to about ±${surface.align.errM} m)` : ''}. Your picture is about ${surface.widthM} m across.`
                      : 'Not lined up yet: places are drawn as if your picture shows the whole map square. Click two named places on your picture to line it up.'}
                  </p>
                  <div className="btn-row">
                    <button type="button" className={`btn sm${tool === 'lineup' ? ' primary' : ''}`} onClick={() => (setTool(tool === 'lineup' ? 'none' : 'lineup'), setLineTo(''))}>
                      {tool === 'lineup' ? 'Lining up…' : 'Line up'}
                    </button>
                    {lineups.length ? (
                      <button type="button" className="btn sm ghost" onClick={() => session.clearLineup(map.id)}>
                        Clear line-up
                      </button>
                    ) : null}
                  </div>
                  <p className="small muted">Pins named after places (say "pin Gunline Fort") line it up too.</p>
                </div>
              ) : null}

              <div className="hm-block">
                <h3>Every map</h3>
                {everyMissing || state.everyMap ? (
                  <>
                    <p className="small">
                      All {PICTURE_MAPS.length} maps in one go: the three maps, with their place positions, and the {MAP_LEVELS.length} levels under them (the dungeons and the caves). About 15 MB from hungermap.wiki, kept on this PC. A map that already has a picture keeps it.
                    </p>
                    <div className="btn-row">
                      <button type="button" className="btn sm" disabled={pictureBusy || !!state.everyMap} onClick={getEvery}>
                        {state.everyMap ? `Getting every map… ${state.everyMap.done} of ${state.everyMap.total}` : `Get every map (${everyMissing} missing)`}
                      </button>
                    </div>
                    {state.everyMap?.failed ? <p className="small warn-text">{state.everyMap.failed} could not be had so far.</p> : null}
                  </>
                ) : (
                  <p className="small">
                    All {PICTURE_MAPS.length} maps are here{PICTURE_MAPS.every((id) => state.builtInPictures[id]) ? ', built into the app' : ''}: the three maps with their place positions, and the {MAP_LEVELS.length} levels under them (the dungeons and the caves).
                  </p>
                )}
                <p className="small muted">After a game patch: asks hungermap.wiki whether each map is still the one it serves (a few bytes per map when nothing changed) and fetches only the ones that changed. Your own screenshots are kept.</p>
                <div className="btn-row">
                  <button type="button" className="btn sm" disabled={pictureBusy || !!state.everyMap || !!state.mapCheck} onClick={() => void session.checkMapUpdates()}>
                    {state.mapCheck ? (state.mapCheck.phase === 'checking' ? `Checking the ${state.mapCheck.total} maps…` : `Updating ${state.mapCheck.done + 1} of ${state.mapCheck.total}…`) : 'Check for map updates'}
                  </button>
                </div>
              </div>

              <ScreenShare session={session} />

              {picture ? (
                <div className="hm-block">
                  <h3>Scale</h3>
                  <p className="small">{widthM ? `About ${widthM} m across${exact ? ' (from the place positions)' : atlas && surface?.align && surface.align.n >= 2 ? ' (from the line-up)' : state.mapScales[map.id] ? ' (set by hand)' : ' (rough until your picture is lined up)'}.` : level ? 'Not set: the atlas publishes no scale for levels. Click two points you know the distance between (Set scale by hand), and distances, rings and the scale bar follow.' : 'Not set: distances and rings need it.'}</p>
                  {exact ? null : (
                    <button type="button" className={`btn sm${tool === 'scale' ? ' primary' : ''}`} onClick={() => (setTool(tool === 'scale' ? 'none' : 'scale'), setCalib([]))}>
                      Set scale by hand
                    </button>
                  )}
                </div>
              ) : null}

              <div className="hm-block">
                <h3>Your position from the in-game map</h3>
                <div className="you-marker">
                  {youPrint ? (
                    <>
                      <span className="you-swatches" aria-hidden="true">
                        {youPrint.colours.map((c, i) => (
                          <i key={i} style={{ background: `rgb(${c.join(',')})` }} />
                        ))}
                      </span>
                      <span className="small">
                        <b>Your marker is learnt.</b> When the in-game map is open, the app finds you on this PC (nothing sent).
                      </span>
                    </>
                  ) : (
                    <span className="small">
                      <b>Find me on this PC:</b> show the app your marker once, on the open in-game map, and it finds you every time the map is open, with no screen reading service.
                    </span>
                  )}
                </div>
                <div className="btn-row small">
                  <button type="button" className={`btn sm${youPrint ? '' : ' primary'}`} onClick={() => setTeach(true)}>
                    {youPrint ? 'Teach it again' : 'Teach my marker'}
                  </button>
                  <button type="button" className="btn sm" onClick={() => setReadCheck(true)}>
                    Check my map reading
                  </button>
                  {youPrint ? (
                    <label title="While capturing, looks for your marker every 3 seconds on this PC and places you when the in-game map is open.">
                      <input type="checkbox" checked={session.findMeOn()} onChange={(e) => session.setFindMe(e.target.checked)} /> Find me while capturing
                    </label>
                  ) : null}
                  {youPrint ? (
                    <button type="button" className="btn sm ghost" onClick={() => session.forgetMarker()}>
                      Forget my marker
                    </button>
                  ) : null}
                </div>
                <div className="btn-row small">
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
                </div>
                <p className="small muted">
                  {state.heldPos && state.heldPos.map === map.id ? 'Your position is read and shows when the expedition ends. ' : ''}
                  {state.liveNote ?? (capturing ? 'Open the in-game map and press Locate me (or turn on Watch for the map).' : 'Start capture to read your position from the in-game map.')}
                </p>
              </div>

              <div className="hm-block">
                <h3>Live help during expeditions</h3>
                <p className="small">
                  {chosenLive
                    ? 'On (your choice): your position, map answers, routes, the quest in your tracker and pick-up advice show during expeditions.'
                    : 'Off: while capturing during an expedition, answers and anything read from your screen wait until it ends. The places, your pins and your picture stay on screen.'}{' '}
                  HUNGER's EULA bars third-party software aligned with the game, and Good Fun Corporation has not said live help is fine: turning it on is your decision and risk.
                </p>
                <button type="button" className="btn sm" onClick={onSettings}>
                  Coach settings
                </button>
              </div>
            </div>
          ) : null}
        </aside>
      </div>
    </div>
  )
}
