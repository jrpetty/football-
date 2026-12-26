/** Cost Planner — test × model cost table for a suite before you spend anything. */
import { Jargon } from '../components/clarity/Jargon.tsx';
import { useMemo, useState } from 'react';
import { api } from '../api.ts';
import { useAsync, useDebounced } from '../hooks.ts';
import { Link, setQuery, useRoute } from '../router.tsx';
import { useMeta, useViewerCaption } from '../context.tsx';
import { ErrorState, PageHead, Seg, SkeletonRows, cx } from '../components/ui.tsx';
import { displayCurrency } from '../money.ts';
import { CURRENCIES } from '../../../src/core/currency.ts';
import { CurrencyRate } from '../components/SpendLimits.tsx';
import { Icon } from '../components/icons.tsx';
import { fmtCost, fmtInt } from '../format.ts';
import { isBaseline } from '../components/leaderboard/util.ts';
import type { ContestantView, RunEstimate, SuiteView } from '../types.ts';
import '../styles/costs.css';

const apiModel = (c: ContestantView) => c.enabled && c.providerType !== 'manual' && c.providerType !== 'mock' && !isBaseline({ contestantId: c.id, vendor: c.vendor, label: c.label });

export default function CostsPage() {
  const { query } = useRoute();
  const { cat } = useMeta();
  const requestedSuite = query.get('suite');
  const repeats = Math.max(1, Math.min(5, Number(query.get('repeats') ?? 1) || 1));
  const modelsParam = query.get('models');
  const lists = useAsync<[SuiteView[], ContestantView[]]>(() => Promise.all([api.suites(), api.contestants()]), []);
  const [suites, contestants] = lists.data ?? [[], []];
  const suiteId = requestedSuite && (!suites.length || suites.some((s) => s.id === requestedSuite)) ? requestedSuite : suites.some((s) => s.id === 'core') ? 'core' : suites[0]?.id ?? 'core';
  const defaults = useMemo(() => contestants.filter(apiModel).map((c) => c.id), [contestants]);
  const models = modelsParam === null ? defaults : modelsParam === 'none' ? [] : modelsParam.split(',').filter(Boolean);
  const key = `${suiteId}|${repeats}|${modelsParam === null ? '*' : models.join(',')}`;
  const debKey = useDebounced(key, 250);
  const [hover, setHover] = useState<string | null>(null);

  const est = useAsync<RunEstimate | null>(() => {
    const [s, r, m] = debKey.split('|');
    if (!lists.data || m === '' || !lists.data[0].some((x) => x.id === s)) return Promise.resolve(null);
    return api.costs(s, Number(r), m === '*' ? undefined : m.split(','));
  }, [debKey, !!lists.data]);

  const byId = useMemo(() => new Map(contestants.map((c) => [c.id, c])), [contestants]);
  const e = est.data;
  const cols = e?.perContestant ?? [];
  const maxCell = useMemo(() => Math.max(1e-9, ...(e?.perTest ?? []).flatMap((t) => Object.values(t.perContestant))), [e]);
  const measuredCount = (e?.perTest ?? []).filter((t) => t.basis !== 'definition').length;
  useViewerCaption(
    `What a run would cost before we press start: each model’s estimated bill for every test${repeats > 1 ? `, asked ${repeats} times` : ''}. The stronger the shading, the more it costs.`,
    e ? `${measuredCount} of ${e.perTest.length} tests priced from real past runs · judge fees included` : undefined,
  );

  const toggleModel = (id: string) => {
    const set = new Set(models);
    if (set.has(id)) set.delete(id);
    else set.add(id);
    setQuery({ models: [...set].join(',') || 'none' });
  };

  const quickSuite = suites.find((s) => s.id === 'quick') ?? [...suites].sort((a, b) => a.testCount - b.testCount)[0];
  const cheapestStart = () => {
    const priced = contestants.filter(apiModel).sort((a, b) => a.pricing.inputPerM + a.pricing.outputPerM - (b.pricing.inputPerM + b.pricing.outputPerM));
    setQuery({ suite: quickSuite?.id ?? suiteId, repeats: 1, models: priced.slice(0, 3).map((c) => c.id).join(',') || 'none' });
  };

  const suite = suites.find((s) => s.id === suiteId);
  const maxModel = Math.max(1e-9, ...cols.map((p) => p.estCostUsdHigh));

  return (
    <div className="page cp">
      <PageHead
        title="Cost planner"
        sub="See the price before you spend anything."
        actions={
          <>
            <button className="btn" onClick={cheapestStart} title={`The ${quickSuite?.name ?? 'Quick Check'} set, asked once, on the three cheapest models: usually a few pence`}>
              <Icon.Sparkles /> Cheapest way to start
            </button>
            <Link to={`/run/new?suite=${encodeURIComponent(suiteId)}`} className="btn primary">
              <Icon.Rocket /> Plan this run
            </Link>
          </>
        }
      />

      <div className="cp-controls">
        <label className="field">
          <span className="label">Tests</span>
          <select className="select" value={suiteId} onChange={(ev) => setQuery({ suite: ev.target.value })}>
            {suites.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name} · {s.testCount} {s.testCount === 1 ? 'test' : 'tests'}
              </option>
            ))}
            {!suites.length && <option value={suiteId}>{suiteId}</option>}
          </select>
        </label>
        <div className="field">
          <span className="label">Times each question is asked</span>
          <Seg label="Repeats" value={String(repeats)} onChange={(v) => setQuery({ repeats: v })} options={[1, 2, 3, 4, 5].map((n) => ({ value: String(n), label: String(n) }))} />
        </div>
        <div className="cp-models">
          <span className="label">
            Models
            {modelsParam !== null && (
              <button className="sl-link" onClick={() => setQuery({ models: null })}>
                reset
              </button>
            )}
          </span>
          <div className="chip-list">
            {contestants
              .filter((c) => c.enabled && c.providerType !== 'manual')
              .map((c) => (
                <button key={c.id} type="button" className={cx('cp-chip', models.includes(c.id) && 'on')} aria-pressed={models.includes(c.id)} onClick={() => toggleModel(c.id)}>
                  <span className="sw" style={{ background: c.color }} />
                  {c.label}
                </button>
              ))}
          </div>
        </div>
      </div>

      {lists.error ? (
        <ErrorState error={lists.error} onRetry={lists.reload} />
      ) : est.error && !e ? (
        <ErrorState error={est.error} onRetry={est.reload} title="Couldn’t estimate costs" />
      ) : !e ? (
        <div className="card pad">{models.length === 0 && lists.data ? <p className="muted">Pick at least one model.</p> : <SkeletonRows rows={8} h={34} />}</div>
      ) : (
        <>
          <section className={cx('card cp-answer', est.loading && 'refetching')}>
            <div className="cp-total">
              <span>{suite?.name ?? 'This run'} will most likely cost</span>
              <b>{fmtCost(e.estCostUsd)}</b>
              <dl>
                <dt title="A sensible spending limit to set">High estimate</dt>
                <dd>{fmtCost(e.estCostUsdHigh)}</dd>
                {e.estCostUsdMax !== undefined && (
                  <>
                    <dt title="Tests without an output cap (The Game Jam): the cost if every reply used each model's full output limit, and the judges read all of it">If every no-limit reply ran to its full length</dt>
                    <dd>{fmtCost(e.estCostUsdMax)}</dd>
                  </>
                )}
                <dt>Judges, included</dt>
                <dd>{fmtCost(e.judgeCostUsd)}</dd>
                <dt>
                  <Jargon dev="Answers (API calls)" plain="Answers to collect" />
                </dt>
                <dd>
                  {fmtInt(e.jobs)} <span data-dev>({fmtInt(e.calls)})</span>
                </dd>
                <dt title="The rest use each test's own declared estimate">Tests priced from real past runs</dt>
                <dd>
                  {measuredCount} of {e.perTest.length}
                </dd>
              </dl>
              <CurrencyRate compact />
            </div>
            <ol className="cp-bars" aria-label="Cost of each model">
              {[...cols]
                .sort((a, b) => b.estCostUsd - a.estCostUsd)
                .map((p) => {
                  const c = byId.get(p.contestantId);
                  return (
                    <li key={p.contestantId} title={p.manual ? undefined : `${fmtCost(p.estCostUsd)} likely, ${fmtCost(p.estCostUsdHigh)} at the high end${p.estCostUsdMax !== undefined ? `, ${fmtCost(p.estCostUsdMax)} if every no-limit reply ran to its full ${p.maxOutputTokens?.toLocaleString('en-US') ?? '?'} tokens` : ''}`}>
                      <span>{c?.label ?? p.contestantId}</span>
                      <i aria-hidden="true">
                        <em className="hi" style={{ width: `${(p.estCostUsdHigh / maxModel) * 100}%`, background: c?.color }} />
                        <em style={{ width: `${(p.estCostUsd / maxModel) * 100}%`, background: c?.color }} />
                      </i>
                      <b className="tnum">{p.manual ? 'by hand' : fmtCost(p.estCostUsd)}</b>
                    </li>
                  );
                })}
            </ol>
          </section>

          {e.warnings.length > 0 && (
            <ul className="warn-list">
              {e.warnings.map((w, i) => (
                <li key={i}>
                  <Icon.Alert /> {w}
                </li>
              ))}
            </ul>
          )}

          <section className="cp-detail">
            <header>
              <h2>Every test, every model</h2>
              <p title="Estimates get more accurate after every run">
                In {CURRENCIES[displayCurrency().code].name}, {repeats === 1 ? 'asked once' : `asked ${repeats} times`}. <Icon.Check /> priced from real past runs of that test.
              </p>
            </header>
            <div className={cx('card table-wrap scroll-shadow', est.loading && 'refetching')}>
              <table className="table compact cost-table">
                <thead>
                  <tr>
                    <th className="ct-test">Test</th>
                    <th className="num">Questions</th>
                    {cols.map((p) => {
                      const c = byId.get(p.contestantId);
                      return (
                        <th key={p.contestantId} className={cx('num', hover === p.contestantId && 'hl')} onMouseEnter={() => setHover(p.contestantId)} onMouseLeave={() => setHover(null)}>
                          <span className="m-col-head" style={{ justifyContent: 'flex-end' }}>
                            <span className="sw" style={{ background: c?.color }} />
                            <span className="ellipsis" style={{ maxWidth: 130 }}>
                              {c?.label ?? p.contestantId}
                            </span>
                          </span>
                        </th>
                      );
                    })}
                    <th className="num">Judges</th>
                    <th className="num">Total</th>
                  </tr>
                </thead>
                <tbody>
                  {e.perTest.map((t) => {
                    const total = Object.values(t.perContestant).reduce((s, v) => s + v, 0) + t.judgeUsd;
                    return (
                      <tr key={t.testId}>
                        <td className="ct-test" title={`${t.name} · ${cat(t.category).name}`}>
                          <div className="row" style={{ gap: 6, minWidth: 0 }}>
                            <span className="ellipsis">{t.name}</span>
                            {t.basis !== 'definition' && (
                              <span className="cp-measured" title={t.basis === 'measured' ? 'Measured on these models' : 'Measured on other models'}>
                                <Icon.Check aria-label="measured" />
                              </span>
                            )}
                          </div>
                        </td>
                        <td className="num muted">{t.cases}</td>
                        {cols.map((p) => {
                          const raw = t.perContestant[p.contestantId];
                          const v = raw ?? 0;
                          const a = Math.round(Math.sqrt(v / maxCell) * 26);
                          return (
                            <td key={p.contestantId} className={cx('num cost-cell', hover === p.contestantId && 'hl')} style={p.manual ? undefined : { background: `color-mix(in srgb, var(--text-1) ${a}%, transparent)` }}>
                              {p.manual ? <span className="muted">by hand</span> : raw === undefined ? <span className="muted" title="This model does not take this test (e.g. a picture-only model on a text test), so it costs nothing and is left out of its means">skipped</span> : fmtCost(v)}
                            </td>
                          );
                        })}
                        <td className="num muted">{t.judgeUsd ? fmtCost(t.judgeUsd) : '—'}</td>
                        <td className="num cp-sum">{fmtCost(total)}</td>
                      </tr>
                    );
                  })}
                </tbody>
                <tfoot>
                  <tr>
                    <td className="ct-test">
                      <strong>Total</strong>
                      <small>up to</small>
                    </td>
                    <td />
                    {cols.map((p) => (
                      <td key={p.contestantId} className="num" title={p.estCostUsdMax !== undefined ? `Up to ${fmtCost(p.estCostUsdMax)} if every “no limit” reply used this model's full output (${p.maxOutputTokens?.toLocaleString('en-US') ?? '?'} tokens)` : undefined}>
                        <strong>{p.manual ? '—' : fmtCost(p.estCostUsd)}</strong>
                        {!p.manual && <small>{fmtCost(p.estCostUsdHigh)}</small>}
                      </td>
                    ))}
                    <td className="num">
                      <strong>{fmtCost(e.judgeCostUsd)}</strong>
                    </td>
                    <td className="num grand">
                      <strong>{fmtCost(e.estCostUsd)}</strong>
                      <small>{fmtCost(e.estCostUsdHigh)}</small>
                    </td>
                  </tr>
                </tfoot>
              </table>
            </div>
          </section>
        </>
      )}
    </div>
  );
}
