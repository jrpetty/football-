// DayZ: the companion. A chat you talk to openly (typed, or out loud with the
// talk key or always listening), beside its own screen, which pulls up what
// you asked for: maps and routes, places, guns, where items spawn, plans,
// advice, your kit. Known questions are answered on this computer at once;
// open ones go to Claude, which uses the same data through tools.

import { useEffect, useRef, useState } from 'react'
import type { CloudStatus } from '../../../shared/cloud.ts'
import type { GameProfile } from '../../core/profile/schema.ts'
import type { CoachSettings } from '../../core/settings.ts'
import { KIT } from '../../core/dayz/assistant.ts'
import { nextRestart, parseRestarts } from '../../core/dayz/server.ts'
import { minutesLeft, partyFrom, PARTY_NAMES, type Party } from '../../core/hunger/raid.ts'
import { MAPS as HUNGER_MAPS } from '../../core/hunger/data.ts'
import { AskBox } from '../components/ask.tsx'
import { CompanionScreen } from '../components/companionScreen.tsx'
import { usd } from '../format.ts'
import type { CoachSession, QaEntry, SessionState } from '../session.ts'

interface Props {
  state: SessionState
  session: CoachSession
  profile: GameProfile
  settings: CoachSettings
  cloud: CloudStatus
  /** Open a question on the big Map screen. */
  onOpenMap: (q: string) => void
  /** On the Main screen: no page title, one column, and none of the chips the Main screen shows already. */
  compact?: boolean
}

export function CompanionView({ state, session, profile, settings, cloud, onOpenMap, compact = false }: Props) {
  const withCard = state.conversation.filter((e) => e.card && e.status === 'answered')
  const [selected, setSelected] = useState<string | null>(null)
  // A new card: show it (unless the player picked an older one in the last few seconds).
  const lastCard = withCard.at(-1)?.id ?? null
  const pickedAt = useRef(0)
  useEffect(() => {
    if (lastCard && Date.now() - pickedAt.current > 4000) setSelected(lastCard)
  }, [lastCard])
  const shown = withCard.find((e) => e.id === selected) ?? withCard.at(-1) ?? null
  const ask = (q: string) => void session.ask(q, 'text', cloud)
  const list = useRef<HTMLOListElement>(null)
  useEffect(() => {
    list.current?.scrollTo({ top: list.current.scrollHeight, behavior: 'smooth' })
  }, [state.conversation.length, state.conversation.at(-1)?.status])
  const claude = cloud.available && cloud.settings.enabled && cloud.key.set
  const hunger = profile.id === 'hunger'
  const prefs = settings.context.dayz ?? {}
  const beginner = prefs.level === 'New to DayZ'
  // The next server restart, refreshed every half minute.
  const [, tick] = useState(0)
  useEffect(() => {
    const t = setInterval(() => tick((n) => n + 1), 30_000)
    return () => clearInterval(t)
  }, [])
  const restart = nextRestart(parseRestarts(String(prefs.restarts ?? '')), new Date())
  const notice = state.restartNotice && Date.now() - state.restartNotice.at < 5 * 60_000 ? state.restartNotice.text : null

  return (
    <div className={`page companion${compact ? ' compact' : ''}`}>
      <div className="comp-top">
        <div>
          {compact ? <h2>Companion</h2> : <h1>Companion</h1>}
          {compact ? null : <p className="lede">{hunger ? 'Talk to it like a teammate who knows HUNGER: places and quests on your map, the safest way out, loot runs, what you need and what to keep, damage and health, traders, crafting. What you ask for comes up on its screen and on the Map tab.' : 'Talk to it like a teammate who knows Chernarus. What you ask for comes up on its screen.'}</p>}
        </div>
        <div className="comp-chips">
          {hunger && !compact ? (
            <>
              <span className="segmented sm comp-party" role="radiogroup" aria-label="Party size">
                {([1, 2, 3] as Party[]).map((p) => (
                  <button key={p} type="button" role="radio" aria-checked={partyFrom(settings.context.hunger?.party) === p} onClick={() => session.setParty(p)} title={`${p} player${p > 1 ? 's' : ''}`}>
                    {PARTY_NAMES[p]}
                  </button>
                ))}
              </span>
              <span className="badge neutral">Map: {HUNGER_MAPS.find((m) => m.id === session.hungerMap())?.name ?? '—'}</span>
              {state.raidClock && minutesLeft(state.raidClock, Date.now()) > 0 ? <span className={`badge ${minutesLeft(state.raidClock, Date.now()) <= 5 ? 'warn' : 'info'}`}>Raid: {Math.ceil(minutesLeft(state.raidClock, Date.now()))} min left</span> : <span className="badge neutral">No raid timer</span>}
              <span className="badge neutral">Notes {state.raidNotes.length}</span>
              <span className="badge neutral">Pins {state.pins.filter((p) => p.game === 'hunger').length}</span>
            </>
          ) : null}
          {hunger ? null : <span className={`badge ${state.spot ? 'ok' : 'neutral'}`}>{state.spot ? `You: ${state.spot.label}` : 'Spot not set'}</span>}
          {hunger ? null : (
            <span className="badge neutral">
              Kit {state.kit.length}/{KIT.length}
            </span>
          )}
          <span className={`badge ${claude ? 'info' : 'neutral'}`} title={claude ? 'Open questions go to Claude (with the app’s own data as tools).' : 'Without Claude it answers what it knows on this computer.'}>
            {claude ? 'Open chat: Claude' : 'Answers on this PC'}
          </span>
          {beginner && !hunger ? <span className="badge info">Beginner mode</span> : null}
          {restart ? <span className={`badge ${restart.inMin <= 15 ? 'warn' : 'neutral'}`}>Restart in {restart.inMin >= 60 ? `${Math.floor(restart.inMin / 60)} h ${Math.round(restart.inMin % 60)} min` : `${Math.max(1, Math.round(restart.inMin))} min`}</span> : null}
          {settings.voiceInput ? <span className="badge neutral">{settings.listen === 'always' ? 'Listening: say “Coach…”' : 'Talk key to speak'}</span> : null}
        </div>
      </div>

      {notice ? (
        <p className="notice warning small" role="alert">
          {notice}
        </p>
      ) : null}
      <div className="comp-layout">
        <section className="panel comp-chat" aria-label="Conversation">
          <ol className="comp-messages" ref={list}>
            {state.conversation.length === 0 ? (
              <li className="comp-empty small muted">{hunger ? 'Try “I\'m new, how do I start?”, “Brown Betty vs Jager” or “raid started”.' : 'Say hello, or try “I\'m at Turovo”, then “what now?”.'}</li>
            ) : (
              state.conversation.map((e) => <Message key={e.id} e={e} active={shown?.id === e.id} onShow={() => ((pickedAt.current = Date.now()), setSelected(e.id))} />)
            )}
          </ol>
          <AskBox state={state} session={session} profile={profile} settings={settings} cloud={cloud} compact placeholder="Talk to your companion…" />
        </section>
        <section className="panel comp-screen" aria-label="Companion screen">
          <CompanionScreen key={shown?.id ?? 'welcome'} game={hunger ? 'hunger' : 'dayz'} card={shown?.card ?? null} question={shown?.question ?? null} state={state} session={session} onAsk={ask} onOpenMap={onOpenMap} />
        </section>
      </div>
    </div>
  )
}

function Message({ e, active, onShow }: { e: QaEntry; active: boolean; onShow: () => void }) {
  return (
    <li className={`comp-msg${active ? ' active' : ''}`}>
      <div className="comp-you">
        {e.question}
        {e.via === 'voice' ? <span className="muted small"> (voice)</span> : null}
      </div>
      <div className={`comp-bot ${e.status}`}>
        {e.status === 'thinking' && !e.answer ? (
          <span className="typing" aria-label="Thinking">
            <span />
            <span />
            <span />
          </span>
        ) : null}
        {/* Held answers (and their cards) show only once released. */}
        {e.answer && e.status === 'answered' ? <p>{e.answer}</p> : null}
        {e.status === 'held' ? <p className="small warn-text">{e.note}</p> : null}
        {e.status === 'error' ? <p className="small warn-text">{e.note}</p> : null}
        <div className="comp-meta small muted">
          {e.card && e.status === 'answered' ? (
            <button type="button" className={`link-btn${active ? ' on' : ''}`} onClick={onShow}>
              {active ? 'On screen' : 'Show on screen'}
            </button>
          ) : null}
          {e.author === 'ai' ? <span>Claude{e.costUsd > 0 ? ` · ${usd(e.costUsd)}` : ''}</span> : e.status === 'answered' ? <span>On this PC</span> : null}
        </div>
      </div>
    </li>
  )
}
