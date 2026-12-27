// "Your Claude plan": the player's own Claude app (signed in with their monthly plan) connected to Sightline on this
// computer, and how much of the plan is used, as Claude Code tells its status line. Sightline has no Claude login of
// its own here and sends nothing to Claude: their Claude app does the asking, on their plan.

import { useEffect, useState } from 'react'
import type { SightlineBridge } from '../../../shared/bridge.ts'
import type { ClaudeLinkStatus } from '../../../electron/claudeLink.ts'
import type { ClaudeUsageStatus, PlanWindow } from '../../../electron/claudeUsage.ts'
import { Meter, Notice, Switch } from './common.tsx'

const USAGE_PAGE = 'https://claude.ai/settings/usage'
const DOWNLOAD_PAGE = 'https://claude.com/download'

const ago = (ms: number) => (ms < 90_000 ? 'just now' : ms < 5_400_000 ? `${Math.round(ms / 60_000)} min ago` : ms < 172_800_000 ? `${Math.round(ms / 3_600_000)} hours ago` : `${Math.round(ms / 86_400_000)} days ago`)
const inWords = (ms: number) => (ms < 90 * 60_000 ? `${Math.max(1, Math.round(ms / 60_000))} min` : ms < 48 * 3_600_000 ? `${Math.round(ms / 3_600_000)} hours` : `${Math.round(ms / 86_400_000)} days`)

function useStatus<T>(get: () => Promise<T>, everyMs: number): [T | null, (v: T) => void] {
  const [v, setV] = useState<T | null>(null)
  useEffect(() => {
    let on = true
    const look = () => void get().then((x) => on && setV(x), () => undefined)
    look()
    const t = setInterval(look, everyMs)
    return () => {
      on = false
      clearInterval(t)
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])
  return [v, setV]
}

function Limit({ label, w, now }: { label: string; w: PlanWindow | null; now: number }) {
  return (
    <div className="cp-limit">
      <div className="cp-limit-head small">
        <span>{label}</span>
        <b>{w ? `${Math.round(w.used)}% used` : 'No reading'}</b>
      </div>
      <Meter value={(w?.used ?? 0) / 100} label={`${label}: ${w ? `${Math.round(w.used)}% used` : 'no reading'}`} color={w && w.used >= 80 ? 'var(--warn)' : undefined} />
      <span className="small muted">{w?.resetsAt ? `Starts again in ${inWords(w.resetsAt - now)}` : ' '}</span>
    </div>
  )
}

/** How much of the Claude plan is used: the 5-hour and weekly limits, from Claude Code on this computer. */
export function PlanUsageBlock({ bridge }: { bridge: SightlineBridge }) {
  const [s, setS] = useStatus<ClaudeUsageStatus>(() => bridge.claudeUsageStatus(), 15_000)
  const [busy, setBusy] = useState(false)
  const now = Date.now()
  const run = (p: Promise<ClaudeUsageStatus>) => {
    setBusy(true)
    void p.then(setS, () => undefined).finally(() => setBusy(false))
  }
  const page = (
    <button type="button" className="btn sm ghost" onClick={() => void bridge.openLink(USAGE_PAGE)}>
      Open Claude’s usage page
    </button>
  )
  return (
    <div className="cp-usage">
      {s?.usage ? (
        <>
          <div className="cp-limits">
            <Limit label="5-hour limit" w={s.usage.fiveHour} now={now} />
            <Limit label="Weekly limit" w={s.usage.week} now={now} />
          </div>
          <p className="small muted">
            Read {ago(now - s.usage.at)} from Claude Code. It covers your whole plan (the Claude app too) and changes here only while Claude Code is in use.
          </p>
        </>
      ) : s?.connected ? (
        <p className="small">Connected. Use Claude Code once (in a terminal, on your plan) and the numbers show here after its first reply.</p>
      ) : (
        <p className="small">
          Claude gives these numbers to other apps in one place only: Claude Code’s status line. Press Connect and Sightline adds a small line to Claude Code’s settings that keeps the two percentages here, and nothing else.
        </p>
      )}
      {s?.error ? (
        <Notice level="warning">
          {s.error}
          {s.byHand ? <code className="cp-code">{s.byHand}</code> : null}
        </Notice>
      ) : null}
      <div className="btn-row">
        {s?.connected ? (
          <button type="button" className="btn sm ghost" disabled={busy} onClick={() => run(bridge.claudeUsageDisconnect())}>
            Disconnect
          </button>
        ) : (
          <button type="button" className="btn sm" disabled={busy || !s} onClick={() => run(bridge.claudeUsageConnect())}>
            Connect plan usage
          </button>
        )}
        {page}
      </div>
    </div>
  )
}

function LinkBlock({ bridge }: { bridge: SightlineBridge }) {
  const [s, setS] = useStatus<ClaudeLinkStatus>(() => bridge.claudeLinkStatus(), 4000)
  const [said, setSaid] = useState('')
  const set = (p: Promise<ClaudeLinkStatus>, then = '') => void p.then((x) => (setS(x), setSaid(then)), () => setSaid('That did not work.'))
  if (!s) return null
  const now = Date.now()
  return (
    <div className="cp-link">
      <Switch checked={s.on} onChange={(on) => set(bridge.claudeLinkSet({ on }))} label="Let my Claude app use Sightline" hint="On this computer only. Off until you turn it on." />
      {s.error ? <Notice level="warning">{s.error}</Notice> : null}
      {s.on ? (
        <>
          <div className="cp-ways">
            <div>
              <b className="small">Claude app (Windows or Mac)</b>
              <p className="small muted">Opens the add-on in Claude, which asks you to install it. Do this once.</p>
              <button
                type="button"
                className="btn sm primary"
                onClick={() => void bridge.claudeLinkAddOn().then((r) => setSaid(r.error ?? (r.opened ? 'Opened in Claude: press Install there.' : 'The file is shown in its folder. In Claude: Settings, Extensions, then drag it in.')), () => setSaid('That did not work.'))}
              >
                Add to my Claude app
              </button>
              <button type="button" className="link-btn small" onClick={() => void bridge.openLink(DOWNLOAD_PAGE)}>
                Get the Claude app
              </button>
            </div>
            <div>
              <b className="small">Claude Code</b>
              <p className="small muted">Paste this in a terminal once. It holds your key, so do not share it.</p>
              <button type="button" className="btn sm" onClick={() => void (navigator.clipboard?.writeText(s.command ?? '') ?? Promise.reject(new Error('no clipboard'))).then(() => setSaid('Command copied.'), () => setSaid('Copying did not work here.'))}>
                Copy the command
              </button>
            </div>
          </div>
          <p className="small">
            Then ask Claude things like “why do I keep dying?”, “plan my next raid for my quests” or “I found 3 flour”. It can look up your maps, quests, stash and raids, and write down what you tell it.
          </p>
          <Switch checked={s.picture} onChange={(picture) => set(bridge.claudeLinkSet({ picture }))} label="Claude may ask for a picture of my screen" hint="Only the window you chose to capture, and only when Claude asks for one. The picture goes to Claude under your own account." />
          <p className="small muted" role="status">
            {s.lastAsked ? `${s.client ?? 'Claude'} last asked ${ago(now - s.lastAsked)} · ${s.calls} ${s.calls === 1 ? 'question' : 'questions'} since Sightline opened.` : 'Nothing has asked yet.'}{' '}
            <button type="button" className="link-btn" onClick={() => set(bridge.claudeLinkNewKey(), 'New key made. Claude Code needs the command again; the Claude app picks it up by itself.')}>
              Make a new key
            </button>
          </p>
          <p className="small muted">During an expedition it follows your live help setting, the same as the coach.</p>
        </>
      ) : null}
      {said ? (
        <p className="small" role="status">
          {said}
        </p>
      ) : null}
    </div>
  )
}

export function ClaudePlan({ bridge }: { bridge: SightlineBridge }) {
  return (
    <section className="panel cp" aria-labelledby="claude-plan">
      <div className="panel-head">
        <h2 id="claude-plan">Your Claude plan</h2>
        <span className="badge neutral">Pro, Max or Ultra</span>
      </div>
      <p className="small">
        Chat about your raids in your own Claude app, on your monthly plan, with Sightline’s data to hand. Anthropic does not let other apps spend a plan, so Sightline’s own screen reading still needs an API key or a free AI on this PC (above).
      </p>
      <LinkBlock bridge={bridge} />
      <h3 className="cp-h">Plan usage</h3>
      <PlanUsageBlock bridge={bridge} />
    </section>
  )
}
