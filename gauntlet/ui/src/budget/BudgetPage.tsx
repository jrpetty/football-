/**
 * "My budget": the owner's own spending settings (monthly budget with an optional hard stop, the default run and
 * per-answer limits) and how much this month has cost so far, per day and per run.
 */
import { useState, type MouseEvent } from 'react';
import { useToast, useViewerCaption } from '../context.tsx';
import { ErrorState, FloatingTip, PageHead, SkeletonRows, Switch, cx } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import { Link, pathOf } from '../router.tsx';
import { CurrencyRate, MoneyLimitPicker } from '../components/SpendLimits.tsx';
import { budgetApi, useBudget, type BudgetItem, type BudgetSettings, type BudgetStatus } from './budgetApi.ts';
import { BudgetMeter, money } from './BudgetParts.tsx';
import { Fold } from '../pages/Fold.tsx';
import './budget.css';

const KIND: Record<BudgetItem['kind'], string> = { run: 'Run', arena: 'Arena', grade: 'Judges', polish: 'Script', other: 'Other' };

function fmtDay(iso: string): string {
  return new Date(iso).toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'short' });
}

export default function BudgetPage() {
  useViewerCaption('The owner’s monthly budget: how much this month’s tests have cost so far, and the limits new runs start with.');
  const { budget, reload } = useBudget();
  const [err, setErr] = useState<Error | null>(null);
  if (err) return <div className="page"><ErrorState error={err} onRetry={() => (setErr(null), reload())} /></div>;
  if (!budget) return <div className="page"><SkeletonRows rows={8} /></div>;
  return (
    <div className="page dk-page budget-page">
      <PageHead title="My budget" sub={`What Gauntlet has cost you in ${budget.month.label}.`} />
      <MonthCard status={budget} />
      <div className="bud-grid">
        <section className="bud-where" aria-labelledby="bud-where">
          <h2 id="bud-where">Where it went</h2>
          <DayBars status={budget} />
          <RecentList status={budget} />
        </section>
        <SettingsCard status={budget} onSaved={reload} />
      </div>
    </div>
  );
}

const TONE: Record<BudgetStatus['tone'], string> = { none: '', ok: 'on track', warn: 'nearly used up', over: 'used up' };

/** The page's one figure: spent, against the limit. */
function MonthCard({ status }: { status: BudgetStatus }) {
  const m = status.settings.monthlyUsd;
  const left = status.remainingUsd;
  return (
    <section className="card bud-month" aria-label={`Spending in ${status.month.label}`}>
      <div className="bud-hero">
        <p className="bud-hero-num">
          <b>{money(status.spentUsd)}</b>
          <span>{m !== undefined ? `of ${money(m)} spent` : 'spent so far'}</span>
        </p>
        {m !== undefined && left !== null && (
          <p className={cx('bud-left', `tone-${status.tone}`)}>
            <b>{left > 0 ? `${money(left)} left` : `${money(-left)} over`}</b>
            <span>{TONE[status.tone]}</span>
          </p>
        )}
      </div>
      {m !== undefined ? (
        <BudgetMeter status={status} lg />
      ) : (
        <p className="bud-none">No monthly budget yet. Set one below (for example £50 a month) to see a meter here and, if you like, stop runs once it is used up.</p>
      )}
      <ul className="bud-facts">
        {status.committedUsd > 0 && (
          <li>
            <b>{money(status.committedUsd)}</b> reserved by running jobs
          </li>
        )}
        <li>
          Hard stop <b>{status.settings.hardStop ? 'on' : 'off'}</b>
          {!status.settings.hardStop && m !== undefined && ' (warnings only)'}
        </li>
        <li title="Your computer’s local time">
          Resets <b>{status.month.nextResetLabel}</b>
        </li>
      </ul>
      {status.blocked && (
        <div className="bud-note bad" role="alert">
          <Icon.Alert /> <span>The budget is used up: the hard stop blocks new runs and tournaments until {status.month.nextResetLabel}. Raise the monthly budget or turn the hard stop off to carry on now.</span>
        </div>
      )}
    </section>
  );
}

/** Spending per day of the month: one bar per day, hover for the amount. */
function DayBars({ status }: { status: BudgetStatus }) {
  const [tip, setTip] = useState<{ x: number; y: number; day: string; usd: number } | null>(null);
  const start = new Date(status.month.start);
  const daysIn = new Date(start.getFullYear(), start.getMonth() + 1, 0).getDate();
  const byDate = new Map(status.days.map((d) => [d.date, d.spentUsd]));
  const pad = (n: number) => String(n).padStart(2, '0');
  const key = (d: number) => `${start.getFullYear()}-${pad(start.getMonth() + 1)}-${pad(d)}`;
  const max = Math.max(0.01, ...status.days.map((d) => d.spentUsd));
  const today = new Date();
  const isThisMonth = today.getFullYear() === start.getFullYear() && today.getMonth() === start.getMonth();
  const days = Array.from({ length: daysIn }, (_, i) => i + 1);
  return (
    <div className="bud-days">
      <div className="bud-days-head">
        <span>Spending per day</span>
        <span className="tnum">busiest day {money(max)}</span>
      </div>
      <div className="bud-days-plot" onMouseLeave={() => setTip(null)} role="img" aria-label={`Spending per day in ${status.month.label}`}>
        {days.map((d) => {
          const usd = byDate.get(key(d)) ?? 0;
          const future = isThisMonth && d > today.getDate();
          return (
            <div
              key={d}
              className={cx('bud-day', future && 'future', isThisMonth && d === today.getDate() && 'today')}
              onMouseMove={(e: MouseEvent) => setTip({ x: e.clientX, y: e.clientY, day: key(d), usd })}
            >
              {usd > 0 && <span className="bar" style={{ height: `${Math.max(4, (usd / max) * 100)}%` }} />}
            </div>
          );
        })}
      </div>
      <div className="bud-days-axis tnum" aria-hidden="true">
        {days.map((d) => (
          <span key={d}>{d % 7 === 1 ? d : ''}</span>
        ))}
      </div>
      {tip && (
        <FloatingTip x={tip.x} y={tip.y}>
          <b>{new Date(`${tip.day}T12:00:00`).toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long' })}</b>
          <div className="tnum">{tip.usd > 0 ? `${money(tip.usd)} spent` : 'Nothing spent'}</div>
        </FloatingTip>
      )}
    </div>
  );
}

function RecentList({ status }: { status: BudgetStatus }) {
  if (status.items.length === 0) return <p className="muted">Nothing spent yet this month.</p>;
  return (
    <ul className="bud-items" title="Copy & paste models and the Random Baseline cost nothing">
      {status.items.map((i, n) => {
        const to = i.kind === 'run' && i.id ? pathOf('runs', i.id) : i.kind === 'arena' && i.id ? pathOf('arena', i.id) : null;
        const share = status.spentUsd > 0 ? (i.spentUsd / status.spentUsd) * 100 : 0;
        return (
          <li key={`${i.kind}-${i.id ?? n}`}>
            <span className="bud-item-name">
              <span className="bud-item-title">{to ? <Link to={to}>{i.name}</Link> : i.name}</span>
              <span className="bud-item-meta">
                {KIND[i.kind]} · {fmtDay(i.at)}
                {i.active && (
                  <span className="bud-live">
                    <i /> running now
                  </span>
                )}
              </span>
            </span>
            <span className="bud-item-share" aria-hidden="true">
              <span style={{ width: `${share}%` }} />
            </span>
            <b>{money(i.spentUsd)}</b>
          </li>
        );
      })}
    </ul>
  );
}

type Draft = { monthlyUsd: number | null; hardStop: boolean; defaultRunUsd: number | null; defaultPerAnswerUsd: number | null };

const draftOf = (s: BudgetSettings): Draft => ({ monthlyUsd: s.monthlyUsd ?? null, hardStop: !!s.hardStop, defaultRunUsd: s.defaultRunUsd ?? null, defaultPerAnswerUsd: s.defaultPerAnswerUsd ?? null });

function SettingsCard({ status, onSaved }: { status: BudgetStatus; onSaved: () => void }) {
  const toast = useToast();
  const [draft, setDraft] = useState<Draft>(() => draftOf(status.settings));
  const [nonce, setNonce] = useState(0);
  const [saving, setSaving] = useState(false);
  const saved = draftOf(status.settings);
  const dirty = JSON.stringify(draft) !== JSON.stringify(saved);
  const set = (p: Partial<Draft>) => setDraft((d) => ({ ...d, ...p }));
  const perTooHigh = draft.defaultPerAnswerUsd !== null && draft.defaultRunUsd !== null && draft.defaultPerAnswerUsd > draft.defaultRunUsd;
  const save = async () => {
    setSaving(true);
    try {
      await budgetApi.save({ ...draft, hardStop: draft.monthlyUsd !== null && draft.hardStop });
      toast.success(draft.monthlyUsd !== null ? `Saved: ${money(draft.monthlyUsd)} a month${draft.hardStop ? ', hard stop on' : ''}` : 'Budget settings saved');
      onSaved();
    } catch (e) {
      toast.error(e as Error, 'Could not save your budget');
    } finally {
      setSaving(false);
    }
  };
  const undo = () => {
    setDraft(saved);
    setNonce((n) => n + 1);
  };
  return (
    <section className="card bud-settings" aria-labelledby="bud-set">
      <h2 id="bud-set">Limits</h2>
      <div className="bud-fields" key={nonce}>
        <div className="bud-field">
          <h3>Monthly budget</h3>
          <MoneyLimitPicker idBase="bud-month" label="Monthly budget" valueUsd={draft.monthlyUsd} onChange={(v) => set({ monthlyUsd: v, ...(v === null ? { hardStop: false } : {}) })} presets={[20, 50, 100, 200]} noneLabel="None" />
        </div>
        <label className={cx('bud-hardstop', draft.monthlyUsd === null && 'disabled')}>
          <span>
            <b>Hard stop</b>
            <span>
              {draft.monthlyUsd === null ? 'Set a monthly budget first.' : draft.hardStop ? 'Nothing new can start once the budget is used up.' : 'Off: you only get warnings when a run could take you over.'}
            </span>
          </span>
          <Switch checked={draft.monthlyUsd !== null && draft.hardStop} onChange={(v) => set({ hardStop: v })} label="Hard stop" disabled={draft.monthlyUsd === null} />
        </label>
        <div className="bud-field">
          <h3>For each run</h3>
          <MoneyLimitPicker idBase="bud-run" label="Default whole-run limit" valueUsd={draft.defaultRunUsd} onChange={(v) => set({ defaultRunUsd: v })} presets={[5, 10, 30, 50]} />
        </div>
        <div className="bud-field">
          <h3>For each answer</h3>
          <MoneyLimitPicker idBase="bud-per" label="Default per-answer limit" valueUsd={draft.defaultPerAnswerUsd} onChange={(v) => set({ defaultPerAnswerUsd: v })} presets={[0.5, 1, 2, 5]} noneLabel="Off" />
          <p>{perTooHigh ? <span className="bad-text">The per-answer limit cannot be more than the run limit.</span> : 'Off is fairest: a money limit gives cheaper models more room.'}</p>
        </div>
      </div>
      <div className="bud-save">
        {dirty && <span className="muted">Unsaved changes</span>}
        <button type="button" className="btn ghost" onClick={undo} disabled={!dirty || saving}>
          Undo
        </button>
        <button type="button" className={cx('btn', dirty && 'primary')} onClick={save} disabled={!dirty || saving || perTooHigh}>
          <Icon.Check /> {saving ? 'Saving…' : 'Save budget'}
        </button>
      </div>
      <Fold title="How the limits work" className="bud-how">
        <ul className="dk-list">
          <li>The month counts everything Gauntlet spends: runs, Arena tournaments, AI judges and script polish. Copy &amp; paste models and the Random Baseline cost nothing.</li>
          <li>With the hard stop on, no run or tournament can start once the month’s budget is used up, and a new run’s limit is lowered to what is left, so it stops cleanly instead of going over.</li>
          <li>The run and answer limits are pre-selected in New Run and new Arena tournaments. You can still change them for any run.</li>
          <li>Type any amount with Custom. Your settings are saved on this computer and kept when you update.</li>
        </ul>
      </Fold>
      <div className="bud-rate">
        <CurrencyRate />
      </div>
    </section>
  );
}
