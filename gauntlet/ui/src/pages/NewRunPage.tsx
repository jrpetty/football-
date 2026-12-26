import { useEffect, useMemo, useState } from 'react';
import type { ReactNode } from 'react';
import { api } from '../api.ts';
import { useAsync, useDebounced } from '../hooks.ts';
import { Link, navigate, pathOf, useRoute } from '../router.tsx';
import { useMeta, useToast, useViewerCaption } from '../context.tsx';
import { Callout, Empty, ErrorState, Field, HashTag, LoadingPage, PageHead, Seg, Skeleton, cx } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import { fmtCost, fmtInt } from '../format.ts';
import type { ContestantView, RunEstimate, RunRequest, SuiteView, TestSummary } from '../types.ts';
import { isBaseline } from '../components/leaderboard/util.ts';
import { AnswerLimits, CurrencyRate, MoneyLimitPicker, parseSameTokens, type OutputChoice } from '../components/SpendLimits.tsx';
import { useBudget } from '../budget/budgetApi.ts';
import { ModelPicker, Options, StartBar, StartPanel, Step } from '../components/setup/SetupParts.tsx';
import { BudgetRunLine, budgetBlocker, budgetClamp } from '../budget/BudgetParts.tsx';
import { displayCurrency } from '../money.ts';
import { newestModels } from '../../../src/core/lifecycle.ts';
import { CopyPasteRunPanel } from '../manual-models/CopyPasteRunPanel.tsx';
import { SetupPrompt } from '../simple/SetupPrompt.tsx';

const ALLOW_WORDS: Record<string, string> = {
  'model-max': 'its own maximum',
  'same-tokens': 'same for every model',
  'per-answer': 'set by your per-answer limit',
  test: 'set by the test',
};

type Mode = 'suite' | 'pick';

const isManual = (c: ContestantView) => c.providerType === 'manual';

/**
 * `?models=a,b` preselects those models; `?models=cheap` picks the two cheapest text models that can run right now,
 * from different companies where possible (the API Keys page's "Cheap test run").
 */
function presetSelection(param: string | null, enabled: ContestantView[]): Set<string> | null {
  if (!param) return null;
  if (param !== 'cheap') return new Set(param.split(',').filter((id) => enabled.some((c) => c.id === id)));
  const ready = enabled
    .filter((c) => c.hasKey && !c.imageOnly && c.providerType !== 'manual' && c.providerType !== 'mock')
    .sort((a, b) => a.pricing.inputPerM + a.pricing.outputPerM * 4 - (b.pricing.inputPerM + b.pricing.outputPerM * 4));
  const picked: ContestantView[] = [];
  for (const c of ready) if (picked.length < 2 && !picked.some((p) => p.vendor === c.vendor)) picked.push(c);
  for (const c of ready) if (picked.length < 2 && !picked.includes(c)) picked.push(c);
  return new Set(picked.map((c) => c.id));
}

/** What is ticked when the page opens: each company's newest models you have a key for, and the random baseline. Keeps the first price sensible. */
function firstPick(enabled: ContestantView[]): Set<string> {
  const newest = newestModels(enabled);
  const usable = enabled.filter((c) => c.hasKey && !isManual(c));
  const picked = usable.filter((c) => newest.has(c.id) || c.providerType === 'mock');
  return new Set((picked.some((c) => c.providerType !== 'mock') ? picked : usable).map((c) => c.id));
}

function TriCheck({ checked, indeterminate, onChange, label }: { checked: boolean; indeterminate: boolean; onChange: (v: boolean) => void; label: string }) {
  return (
    <input
      type="checkbox"
      aria-label={label}
      checked={checked}
      ref={(el) => {
        if (el) el.indeterminate = indeterminate;
      }}
      onChange={(e) => onChange(e.target.checked)}
    />
  );
}

/** Step 3: what the run costs, where it stops, and everything behind the number (closed). */
function PricePanel({ est, error, loading, contestants, cap, byBudget, blockers, limit, budget, start }: { est: RunEstimate | null; loading: boolean; error: Error | null; contestants: ContestantView[]; cap: number | null; /** The monthly budget stops the run first (its own note says so). */ byBudget: boolean; blockers: string[]; /** The spending-limit buttons. */ limit: ReactNode; /** The "My budget" line. */ budget: ReactNode; start: ReactNode }) {
  const byId = useMemo(() => new Map(contestants.map((c) => [c.id, c])), [contestants]);
  const maxHigh = Math.max(1e-9, ...(est?.perContestant ?? []).map((p) => p.estCostUsdHigh));
  const measured = est ? est.perTest.filter((t) => t.basis !== 'definition').length : 0;
  return (
    <StartPanel title="Check the price" busy={loading} start={start}>
      {error && !est ? (
        <Callout tone="bad">{error.message}</Callout>
      ) : est ? (
        <div className={cx('su-price', loading && 'refetching')}>
          <b>{fmtCost(est.estCostUsd)}</b>
          <span title="The high estimate is a conservative upper bound">
            Most likely. High estimate <strong className="tnum">{fmtCost(est.estCostUsdHigh)}</strong>, judges included.
          </span>
        </div>
      ) : blockers.length ? null : (
        <Skeleton h={62} />
      )}
      {blockers.map((b) => (
        <div key={b} className="su-warn">
          <Icon.Info /> <span>{b}</span>
        </div>
      ))}
      <div className="su-limit">
        <span className="label">Stop at</span>
        {limit}
        <span className="su-say">{cap === null ? 'No limit: the run finishes whatever it costs.' : `The run can never spend more than ${fmtCost(cap)}, judges included.`}</span>
      </div>
      {est && !byBudget && cap !== null && cap < est.estCostUsd && (
        <div className="su-warn">
          <Icon.Alert />
          <span>That is less than the likely cost, so the run will probably stop early. Finished results are kept, and you can resume with a higher limit.</span>
        </div>
      )}
      {est?.estCostUsdMax !== undefined && cap === null && (
        <div className="su-warn">
          <Icon.Alert />
          <span>
            The Game Jam has no reply limit. If every model used its whole allowance, this run would cost {fmtCost(est.estCostUsdMax)}. Set a limit if that is more than you want to risk.
          </span>
        </div>
      )}
      {budget}
      {est && (
        <div className="su-lines">
          {est.warnings.length > 0 && (
            <details>
              <summary className="warn-text">
                <Icon.Alert /> {est.warnings.length} {est.warnings.length === 1 ? 'thing' : 'things'} to know about this price
                <Icon.ChevronDown />
              </summary>
              <div className="in">
                {est.warnings.map((w, i) => (
                  <span key={i}>{w}</span>
                ))}
              </div>
            </details>
          )}
          <details>
            <summary>
              Cost of each model
              <Icon.ChevronDown />
            </summary>
            <div className="in">
              {est.perContestant.map((p) => {
                const c = byId.get(p.contestantId);
                return (
                  <div key={p.contestantId} className="su-cost">
                    <b>{c?.label ?? p.contestantId}</b>
                    <span className="tnum" title={`${fmtInt(p.jobs)} answers`}>
                      {p.manual ? 'You paste the replies · no API cost' : `${fmtCost(p.estCostUsd)} – ${fmtCost(p.estCostUsdHigh)}`}
                    </span>
                    {!p.manual && (
                      <i>
                        <span className="hi" style={{ width: `${(p.estCostUsdHigh / maxHigh) * 100}%`, background: c?.color }} />
                        <span style={{ width: `${(p.estCostUsd / maxHigh) * 100}%`, background: c?.color }} />
                      </i>
                    )}
                    {!p.manual && p.maxOutputTokens !== undefined && (
                      <small className={cx('tnum', p.outputLimitBy === 'per-answer' && 'warn-text')}>
                        Up to {p.maxOutputTokens.toLocaleString('en-US')} tokens per reply ({ALLOW_WORDS[p.outputLimitBy ?? 'model-max']})
                        {p.estCostUsdMax !== undefined && `: ${fmtCost(p.estCostUsdMax)} if it used them all`}
                      </small>
                    )}
                  </div>
                );
              })}
            </div>
          </details>
          {est.perTest.length > 0 && (
            <details>
              <summary>
                Cost of each test
                <span className="muted tnum">
                  {measured} of {est.perTest.length} measured
                </span>
                <Icon.ChevronDown />
              </summary>
              <div className="in">
                {est.perTest.map((t) => {
                  const total = Object.values(t.perContestant).reduce((s, v) => s + v, 0);
                  return (
                    <div key={t.testId} className="su-cost">
                      <b title={t.name}>{t.name}</b>
                      <span className="tnum">{fmtCost(total)}</span>
                      <small title={t.basis === 'measured' ? 'Measured from previous runs of this test version' : t.basis === 'measured-other-models' ? 'Measured on other models' : 'From the test definition (no runs yet)'}>
                        {t.cases} {t.cases === 1 ? 'question' : 'questions'} · {t.basis === 'definition' ? 'from definition' : t.basis === 'measured' ? 'measured' : 'measured on other models'}
                        {t.judgeUsd ? ` · judges ${fmtCost(t.judgeUsd)}` : ''}
                      </small>
                    </div>
                  );
                })}
              </div>
            </details>
          )}
          <details>
            <summary>
              How this is worked out
              <Icon.ChevronDown />
            </summary>
            <div className="in">
              <dl className="su-facts tnum">
                <dt>Answers to collect</dt>
                <dd>{fmtInt(est.jobs)}</dd>
                <dt>API calls</dt>
                <dd>{fmtInt(est.calls)}</dd>
                <dt>Judges</dt>
                <dd>{fmtCost(est.judgeCostUsd)}</dd>
                <dt>Fingerprint</dt>
                <dd>
                  <HashTag value={est.fingerprint} label="Fingerprint" n={12} />
                </dd>
              </dl>
              {est.estCostUsdMax !== undefined && (
                <span className="su-say">
                  Upper bound {fmtCost(est.estCostUsdMax)}: this run has a “no limit” test (The Game Jam), priced here as if every reply used its model’s whole output allowance, judges included.
                  {cap !== null && ` Your spending limit of ${fmtCost(cap)} still holds.`}
                </span>
              )}
              {cap !== null && <span className="su-say">Before every call Gauntlet sets aside that call’s worst case. If the money left cannot pay for a reply, the run stops cleanly (“stopped: spend limit”).</span>}
              <CurrencyRate compact />
              <Link to="/costs">Compare sets and models in the Cost planner</Link>
            </div>
          </details>
        </div>
      )}
    </StartPanel>
  );
}

export default function NewRunPage() {
  useViewerCaption('Setting up a new run: pick the tests and the models, see the estimated cost, then press start.', 'Estimates use real token usage from earlier runs where available');
  const { query } = useRoute();
  const { meta, cat, categories } = useMeta();
  const toast = useToast();
  const data = useAsync(() => Promise.all([api.contestants(), api.tests(), api.suites()]), []);
  const [contestants, tests, suites] = data.data ?? [[], [], []] as [ContestantView[], TestSummary[], SuiteView[]];

  const presetTests = query.get('tests');
  const [mode, setMode] = useState<Mode>(presetTests ? 'pick' : 'suite');
  const [suiteId, setSuiteId] = useState(query.get('suite') ?? 'core');
  // First time here (no runs yet, no suite in the link): start on the 2p Quick Check rather than the big Core suite.
  const pastRuns = useAsync(() => (query.get('suite') ? Promise.resolve(null) : api.runs().catch(() => null)), []);
  useEffect(() => {
    if (!query.get('suite') && pastRuns.data && pastRuns.data.length === 0) setSuiteId('quick-check');
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [pastRuns.data]);
  // Fall back to the first suite if the requested/default one doesn't exist on this server.
  useEffect(() => {
    if (suites.length && !suites.some((s) => s.id === suiteId)) setSuiteId(suites.some((s) => s.id === 'core') ? 'core' : suites[0].id);
  }, [suites, suiteId]);
  const [picked, setPicked] = useState<Set<string>>(() => new Set(presetTests ? presetTests.split(',').filter(Boolean) : []));
  const [selected, setSelected] = useState<Set<string> | null>(null);
  const [repeats, setRepeats] = useState<number | null>(null);
  const [repeatsTouched, setRepeatsTouched] = useState(false);
  const [concurrency, setConcurrency] = useState<number | null>(null);
  const [temperature, setTemperature] = useState<number | null>(null);
  const [judges, setJudges] = useState<string[] | null>(null);
  const [name, setName] = useState('');
  const [notes, setNotes] = useState('');
  // Spend limits: off by default ("just let it do its thing"); amounts are kept in USD, typed in pounds.
  const [capUsd, setCapUsd] = useState<number | null>(null);
  const [perAnswerUsd, setPerAnswerUsd] = useState<number | null>(null);
  const [outputChoice, setOutputChoice] = useState<OutputChoice>('model-max');
  const [sameTokens, setSameTokens] = useState('64000');
  const [search, setSearch] = useState('');
  const [starting, setStarting] = useState(false);
  const [forceVision, setForceVision] = useState(false);
  // "My budget": pre-select the saved default limits once (the owner can still change them for this run).
  const { budget } = useBudget();
  const [budgetDefaults, setBudgetDefaults] = useState(false);
  useEffect(() => {
    if (!budget || budgetDefaults) return;
    if (budget.settings.defaultRunUsd !== undefined) setCapUsd((v) => v ?? budget.settings.defaultRunUsd!);
    if (budget.settings.defaultPerAnswerUsd !== undefined) setPerAnswerUsd((v) => v ?? budget.settings.defaultPerAnswerUsd!);
    setBudgetDefaults(true);
  }, [budget, budgetDefaults]);

  const enabled = useMemo(() => contestants.filter((c) => c.enabled), [contestants]);
  const suite = suites.find((s) => s.id === suiteId);

  // Defaults once data arrives.
  useEffect(() => {
    if (!data.data) return;
    setSelected((s) => s ?? presetSelection(query.get('models'), enabled) ?? firstPick(enabled));
  }, [data.data, enabled]);
  useEffect(() => {
    if (meta) {
      setConcurrency((v) => v ?? meta.settings.defaultConcurrency);
      setTemperature((v) => v ?? meta.settings.temperature);
      setJudges((v) => v ?? meta.settings.judges);
    }
  }, [meta]);
  // Follow the suite's default repeats until the user picks a value.
  useEffect(() => {
    if (!data.data || repeatsTouched) return;
    setRepeats(mode === 'suite' ? suite?.repeats ?? meta?.settings.defaultRepeats ?? 1 : meta?.settings.defaultRepeats ?? 1);
  }, [data.data, suite, meta, mode, repeatsTouched]);

  const cap = capUsd;
  const sameOutputTokens = outputChoice === 'same' ? parseSameTokens(sameTokens) : null;
  const sameValid = outputChoice !== 'same' || sameOutputTokens !== null;

  const request: RunRequest | null = useMemo(() => {
    if (!selected) return null;
    const ids = [...selected].filter((id) => enabled.some((c) => c.id === id));
    return {
      name: name.trim() || undefined,
      suiteId: mode === 'suite' ? suiteId : undefined,
      testIds: mode === 'pick' ? [...picked] : undefined,
      contestantIds: ids,
      repeats: repeats ?? 1,
      concurrency: concurrency ?? undefined,
      temperature: temperature ?? undefined,
      judgeIds: judges ?? undefined,
      maxCostUsd: cap !== null ? cap : undefined,
      ...(perAnswerUsd !== null || sameOutputTokens !== null
        ? { limits: { ...(perAnswerUsd !== null ? { perAnswerUsd } : {}), ...(sameOutputTokens !== null ? { sameOutputTokens } : {}), currency: { code: displayCurrency().code, usdPerUnit: displayCurrency().usdPerUnit } } }
        : cap !== null
          ? { limits: { currency: { code: displayCurrency().code, usdPerUnit: displayCurrency().usdPerUnit } } }
          : {}),
      notes: notes.trim() || undefined,
      forceVision: forceVision || undefined,
    };
  }, [selected, enabled, name, mode, suiteId, picked, repeats, concurrency, temperature, judges, cap, perAnswerUsd, sameOutputTokens, notes, forceVision]);

  // Estimate ignores name/notes/cap so typing there does not refetch.
  const estKey = request ? JSON.stringify({ ...request, name: undefined, notes: undefined, maxCostUsd: undefined, limits: request.limits ? { ...request.limits, currency: undefined } : undefined }) : '';
  const debouncedKey = useDebounced(estKey, 400);
  const [est, setEst] = useState<RunEstimate | null>(null);
  const [estErr, setEstErr] = useState<Error | null>(null);
  const [estLoading, setEstLoading] = useState(false);
  useEffect(() => {
    if (!debouncedKey) return;
    const req = JSON.parse(debouncedKey) as RunRequest;
    if (!req.contestantIds.length || (req.testIds && !req.testIds.length)) {
      setEst(null);
      return;
    }
    let alive = true;
    setEstLoading(true);
    api
      .estimate(req)
      .then((e) => {
        if (!alive) return;
        setEst(e);
        setEstErr(null);
      })
      .catch((e: unknown) => alive && setEstErr(e instanceof Error ? e : new Error(String(e))))
      .finally(() => alive && setEstLoading(false));
    return () => {
      alive = false;
    };
  }, [debouncedKey]);


  const groups = useMemo(() => {
    const needle = search.trim().toLowerCase();
    const order = new Map(categories.map((c, i) => [c.id, i]));
    const m = new Map<string, TestSummary[]>();
    for (const t of tests) {
      if (needle && !`${t.name} ${t.id} ${t.tags.join(' ')}`.toLowerCase().includes(needle)) continue;
      const arr = m.get(t.category) ?? [];
      arr.push(t);
      m.set(t.category, arr);
    }
    return [...m.entries()].sort((a, b) => (order.get(a[0]) ?? 99) - (order.get(b[0]) ?? 99));
  }, [tests, search, categories]);

  if (data.loading && !data.data) return <LoadingPage />;
  if (data.error && !data.data) return <ErrorState error={data.error} onRetry={data.reload} title="Couldn’t load models and tests" />;

  const sel = selected ?? new Set<string>();
  const selectedCons = enabled.filter((c) => sel.has(c.id));
  const blockers: string[] = [];
  if (!selectedCons.length) blockers.push('Pick at least one model.');
  if (mode === 'pick' && picked.size === 0) blockers.push('Pick at least one test (or switch to a ready-made set).');
  if (!sameValid) blockers.push('The same-for-every-model output limit must be a whole number of tokens (256 to 1,000,000).');
  const budgetStop = budgetBlocker(budget);
  if (budgetStop) blockers.push(budgetStop);
  const canStart = blockers.length === 0 && !!request;
  // No real model can run yet (only the Random Baseline and copy & paste models): ask, kindly, for a key.
  const noApiKey = enabled.length > 0 && !enabled.some((c) => c.hasKey && !isManual(c) && !isBaseline({ contestantId: c.id, vendor: c.vendor, label: c.label }));

  const start = async () => {
    if (!request) return;
    setStarting(true);
    try {
      const { runId } = await api.startRun(request);
      toast.success('Run started — opening the Live Arena.');
      navigate(pathOf('runs', runId, 'live'));
    } catch (e) {
      toast.error(e, 'Could not start the run');
    } finally {
      setStarting(false);
    }
  };

  const toggleCon = (id: string) =>
    setSelected((s) => {
      const n = new Set(s ?? []);
      if (n.has(id)) n.delete(id);
      else n.add(id);
      return n;
    });

  const setPick = (ids: string[], on: boolean) =>
    setPicked((p) => {
      const n = new Set(p);
      for (const id of ids) {
        if (on) n.add(id);
        else n.delete(id);
      }
      return n;
    });

  const startBtn = (
    <button className="btn primary lg block" disabled={!canStart || starting} onClick={start}>
      <Icon.Rocket /> {starting ? 'Starting…' : 'Start run'}
    </button>
  );
  const manualOn = selectedCons.some(isManual);
  const firstRunId = ['quick-check', 'quick'].find((id) => suites.some((s) => s.id === id));
  const stopsAt = budgetClamp(budget, cap) ?? cap;

  return (
    <div className="page">
      <PageHead title="Run a test" sub="Every model gets exactly the same questions." />

      {enabled.length === 0 ? (
        <div className="card">
          <Empty
            icon={<Icon.Cpu />}
            title="No enabled models"
            actions={
              <Link to="/models" className="btn primary">
                <Icon.Cpu /> Set up models
              </Link>
            }
          >
            Add or enable at least one model on the Models page first.
          </Empty>
        </div>
      ) : (
        <div className="su-layout">
          <div className="su-steps">
            {noApiKey && (
              <SetupPrompt compact icon={<Icon.Key />} title="Add a key first" action={{ label: 'Add a key', to: '/keys' }}>
                A key lets Gauntlet ask real AI models. Until then you can still try it for free with the Random Baseline, or test a chatbot by copy &amp; paste.
              </SetupPrompt>
            )}

            <Step
              n={1}
              title="Pick the tests"
              tools={
                <Seg
                  label="Test selection"
                  value={mode}
                  onChange={setMode}
                  options={[
                    { value: 'suite', label: 'Ready-made set' },
                    { value: 'pick', label: `Hand-pick${picked.size ? ` (${picked.size})` : ''}` },
                  ]}
                />
              }
            >
              {mode === 'suite' ? (
                <>
                  <div className="su-suites" role="radiogroup" aria-label="Test set">
                    {[...suites].sort((a, b) => suiteOrder(a.id) - suiteOrder(b.id)).map((s) => (
                      <button
                        key={s.id}
                        type="button"
                        role="radio"
                        aria-checked={s.id === suiteId}
                        className={cx('su-pick', s.id === suiteId && 'on')}
                        disabled={s.testCount === 0}
                        title={s.testCount === 0 ? 'Every test in this set is still being built' : s.description}
                        onClick={() => setSuiteId(s.id)}
                      >
                        <span className="su-pick-t">
                          <strong>{s.name}</strong>
                          <span className="tnum">
                            {s.testCount} {s.testCount === 1 ? 'test' : 'tests'}
                            {(s.repeats ?? 1) > 1 ? `, ${s.repeats} times each` : ''}
                            {s.plannedCount ? ` · ${s.plannedCount} coming soon` : ''}
                          </span>
                          {s.id === firstRunId && <span className="su-first">Good first run</span>}
                        </span>
                        <span className="su-tick" aria-hidden="true">
                          <Icon.Check />
                        </span>
                      </button>
                    ))}
                    {suites.length === 0 && <div className="muted">No test sets defined.</div>}
                  </div>
                  {suite && (
                    <p className="su-about">
                      <span>{suite.description}</span>
                      <span className="hash" data-dev title="Version and fingerprint of this set">
                        v{suite.version} · {suite.fingerprint.slice(0, 8)}
                      </span>
                    </p>
                  )}
                </>
              ) : (
                <div className="su-hand">
                  <div className="row">
                    <div className="search" style={{ flex: 1, minWidth: 0 }}>
                      <Icon.Search />
                      <input className="input" placeholder="Search tests" value={search} onChange={(e) => setSearch(e.target.value)} aria-label="Search tests by name, id or tag" />
                    </div>
                    <button type="button" className="btn ghost" onClick={() => setPicked(new Set())} disabled={!picked.size}>
                      Clear
                    </button>
                  </div>
                  <div className="picker">
                    {groups.map(([catId, ts]) => {
                      const info = cat(catId);
                      const on = ts.filter((t) => picked.has(t.id)).length;
                      return (
                        <fieldset key={catId} className="pick-group">
                          <legend>
                            <label className="check">
                              <TriCheck checked={on === ts.length} indeterminate={on > 0 && on < ts.length} onChange={(v) => setPick(ts.map((t) => t.id), v)} label={`Select all ${info.name}`} />
                              <strong>{info.name}</strong>
                              <span className="muted tnum">
                                {on}/{ts.length}
                              </span>
                            </label>
                          </legend>
                          {ts.map((t) => (
                            <label key={t.id} className={cx('pick-row', picked.has(t.id) && 'on')} title={`${t.id} · ${t.kind === 'program' ? 'simulation' : t.scorerType}`}>
                              <input type="checkbox" checked={picked.has(t.id)} onChange={(e) => setPick([t.id], e.target.checked)} />
                              <span className="pick-name">
                                <span>{t.name}</span>
                              </span>
                              {t.source === 'private' && <span className="badge accent">held-out</span>}
                              {t.kind === 'program' && <span className="badge">simulation</span>}
                              <span className="muted tnum" style={{ fontSize: 'var(--fs-small)', textAlign: 'right', whiteSpace: 'nowrap' }}>
                                {t.difficulty}, {t.caseCount} {t.caseCount === 1 ? 'question' : 'questions'}
                              </span>
                            </label>
                          ))}
                        </fieldset>
                      );
                    })}
                    {groups.length === 0 && <div className="muted">No tests match “{search}”.</div>}
                  </div>
                </div>
              )}
            </Step>

            <Step
              n={2}
              title="Pick the models"
              note={
                <span className="tnum">
                  {selectedCons.length} of {enabled.length}
                </span>
              }
              tools={
                <>
                  <button className="btn sm ghost" onClick={() => setSelected(firstPick(enabled))}>
                    Newest
                  </button>
                  <button className="btn sm ghost" onClick={() => setSelected(new Set(enabled.map((c) => c.id)))}>
                    All
                  </button>
                  <button className="btn sm ghost" onClick={() => setSelected(new Set())}>
                    None
                  </button>
                </>
              }
            >
              <ModelPicker
                models={enabled}
                isOn={(id) => sel.has(id)}
                onToggle={toggleCon}
                copyPaste={
                  <CopyPasteRunPanel
                    defaultOpen={query.get('copy') === '1'}
                    onAdded={(views) => {
                      data.reload();
                      setSelected((s) => new Set([...(s ?? []), ...views.map((v) => v.id)]));
                    }}
                  />
                }
              />
              <p className="su-about">Prices are US dollars per million tokens, in / out.</p>
              {manualOn && (
                <Callout tone="info" icon={<Icon.Inbox />}>
                  Copy &amp; paste models wait for you: each prompt appears in the <Link to="/inbox">Manual Inbox</Link> to copy into the chat app, and you paste the reply back. They never hold up the other models.
                </Callout>
              )}
            </Step>

            <div>
              <Options title="Run settings" now={`${repeats ?? 1} ${(repeats ?? 1) === 1 ? 'repeat' : 'repeats'}, ${(judges ?? []).length} ${(judges ?? []).length === 1 ? 'judge' : 'judges'}, ${concurrency ?? '…'} at once${forceVision ? ', pictures forced' : ''}`}>
                <div className="form-grid">
                  <Field label="Repeats" hint="How many times each question is asked. 3 or more gives a meaningful margin of error." htmlFor="nr-repeats">
                    <div className="row">
                      <input
                        id="nr-repeats"
                        type="range"
                        min={1}
                        max={10}
                        value={repeats ?? 1}
                        onChange={(e) => {
                          setRepeatsTouched(true);
                          setRepeats(Number(e.target.value));
                        }}
                      />
                      <input
                        className="input sm tnum"
                        style={{ width: 64 }}
                        type="number"
                        min={1}
                        max={10}
                        value={repeats ?? 1}
                        onChange={(e) => {
                          setRepeatsTouched(true);
                          setRepeats(Math.max(1, Math.min(10, Number(e.target.value) || 1)));
                        }}
                        aria-label="Repeats"
                      />
                    </div>
                  </Field>
                  <Field label="Questions at once" hint="Across the whole run. Each company also has its own cap." htmlFor="nr-conc">
                    <input id="nr-conc" className="input" type="number" min={1} max={64} value={concurrency ?? ''} onChange={(e) => setConcurrency(Math.max(1, Math.min(64, Number(e.target.value) || 1)))} />
                  </Field>
                  <Field label="Temperature" hint="Sent only to models that accept it." htmlFor="nr-temp">
                    <input id="nr-temp" className="input" type="number" min={0} max={2} step={0.1} value={temperature ?? 0} onChange={(e) => setTemperature(Number(e.target.value))} />
                  </Field>
                  {(forceVision || (est?.warnings ?? []).some((w) => /no image input/.test(w))) && (
                    <Field label="Picture questions" hint="Models not marked “Accepts images” skip these: not scored as 0, left out of their averages. Tick to send the pictures anyway." className="span-2">
                      <label className="check">
                        <input type="checkbox" checked={forceVision} onChange={(e) => setForceVision(e.target.checked)} /> Send pictures to text-only models too
                      </label>
                    </Field>
                  )}
                  <Field label="Judges" hint={meta?.settings.judgeExcludeSameVendor ? 'A judge never grades a model from its own company.' : 'Fixed judge prompts; a panel averages their verdicts.'} className="span-all">
                    <div className="chip-list">
                      {(judges ?? []).map((j) => {
                        const c = contestants.find((x) => x.id === j);
                        return (
                          <span key={j} className="chip pill">
                            <span className="sw round" style={{ background: c?.color ?? 'var(--text-3)' }} />
                            {c?.label ?? j}
                            <button type="button" className="btn ghost icon xs" aria-label={`Remove judge ${c?.label ?? j}`} onClick={() => setJudges((js) => (js ?? []).filter((x) => x !== j))}>
                              <Icon.X />
                            </button>
                          </span>
                        );
                      })}
                      <select
                        className="select sm"
                        style={{ width: 150 }}
                        value=""
                        aria-label="Add judge"
                        onChange={(e) => {
                          const v = e.target.value;
                          if (v) setJudges((js) => [...(js ?? []), v]);
                        }}
                      >
                        <option value="">Add a judge…</option>
                        {contestants
                          .filter((c) => !(judges ?? []).includes(c.id) && !isManual(c) && !isBaseline({ contestantId: c.id, vendor: c.vendor, label: c.label }))
                          .map((c) => (
                            <option key={c.id} value={c.id}>
                              {c.label}
                            </option>
                          ))}
                      </select>
                    </div>
                  </Field>
                  <Field label="Name" htmlFor="nr-name" className="span-all">
                    <input id="nr-name" className="input" placeholder={`${suite?.name ?? 'Custom'} · ${new Date().toLocaleDateString('en-GB', { month: 'long', year: 'numeric' })}`} value={name} onChange={(e) => setName(e.target.value)} />
                  </Field>
                  <Field label="Notes" htmlFor="nr-notes" className="span-all">
                    <textarea id="nr-notes" className="textarea" rows={2} placeholder="Why this run exists (e.g. “September leaderboard video”)" value={notes} onChange={(e) => setNotes(e.target.value)} />
                  </Field>
                </div>
              </Options>
              <Options
                title="Limit each answer"
                now={`${perAnswerUsd === null ? 'no money limit' : `at most ${fmtCost(perAnswerUsd)} each`}, ${outputChoice === 'same' ? `${sameTokens} tokens for every model` : 'each model’s own maximum length'}`}
              >
                <AnswerLimits
                  key={budgetDefaults ? 'with-budget-defaults' : 'plain'}
                  perAnswerUsd={perAnswerUsd}
                  onPerAnswer={setPerAnswerUsd}
                  outputChoice={outputChoice}
                  onOutputChoice={setOutputChoice}
                  sameTokens={sameTokens}
                  onSameTokens={setSameTokens}
                  hasModelMaxTest={est?.estCostUsdMax !== undefined}
                />
              </Options>
            </div>
          </div>

          <div className="su-side">
            <PricePanel
              est={est}
              loading={estLoading}
              error={estErr}
              contestants={contestants}
              cap={cap}
              byBudget={budgetClamp(budget, cap) !== null}
              blockers={blockers}
              limit={<MoneyLimitPicker key={budgetDefaults ? 'with-budget-defaults' : 'plain'} idBase="nr-cap" label="Spending limit for the whole run" valueUsd={capUsd} onChange={setCapUsd} presets={[5, 10, 30, 50]} />}
              budget={<BudgetRunLine status={budget} capUsd={cap} upperUsd={est ? (est.estCostUsdMax ?? est.estCostUsdHigh) : null} showBlocked={false} />}
              start={startBtn}
            />
          </div>
        </div>
      )}
      {enabled.length > 0 && <StartBar price={est ? `${fmtCost(est.estCostUsd)} likely` : blockers.length ? 'Not ready yet' : 'Working out the price…'} note={blockers[0] ?? (stopsAt === null ? 'No spending limit' : `Stops at ${fmtCost(stopsAt)}`)} start={<div className="su-bar-btn">{startBtn}</div>} />}
    </div>
  );
}

/** Beginner-friendly order: the cheap first runs, then the main benchmarks, then everything else (alphabetical). */
function suiteOrder(id: string): number {
  const first = ['quick-check', 'quick', 'core', 'frontier'];
  const i = first.indexOf(id);
  return i === -1 ? first.length : i;
}
