/**
 * Best on each test — for every test, every model that has taken it (API and copy & paste together), the leader
 * highlighted; plus a timeline of one test's scores by release date ("how far AI has come since Claude 3 Opus").
 */
import { Fragment, useMemo, useState } from 'react';
import { MOCK } from '../api.ts';
import { useAsync } from '../hooks.ts';
import { Link, setQuery, useRoute } from '../router.tsx';
import { useViewerCaption } from '../context.tsx';
import { DemoBanner, Empty, ErrorState, PageHead, Seg, SkeletonRows, cx } from '../components/ui.tsx';
import { ModelMonogram } from '../components/viz/ModelBadge.tsx';
import { Fold } from '../pages/Fold.tsx';
import { Icon } from '../components/icons.tsx';
import { fmtDate } from '../format.ts';
import { HistoryChart } from '../channel/HistoryChart.tsx';
import type { HistoryData, HistoryPoint } from '../channel/channelApi.ts';
import { releaseYears, timelineFor, viewBest, type BestData, type BestFilters, type BestModel, type RankedEntry } from '../../../src/manual-models/best-rank.ts';
import { mmApi } from './mmApi.ts';
import '../channel/channel.css';
import './manual-models.css';

const pct = (v: number | null) => (v === null ? '—' : (v * 100).toFixed(v >= 0.995 || v === 0 ? 0 : 1));
const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
/** Hand-copied models carry the app in their tag, so the name can drop the "(claude.ai)" suffix. */
const shortName = (m: BestModel) => (m.manualModel ? m.label.replace(/ \([^()]*\)$/, '') : m.label);
const monthYear = (d: string | null) => (d ? `${MONTHS[Number(d.slice(5, 7)) - 1]} ${d.slice(0, 4)}` : 'release date unknown');

/** How a model was tested, in words. Web search is the one case worth a colour: it is an advantage. */
function HowTag({ m, quietApi }: { m: BestModel; quietApi?: boolean }) {
  if (!m.manual) {
    if (quietApi && !m.routed) return null;
    return <span className="mm-how">{m.routed ? 'API · via OpenRouter' : 'API'}</span>;
  }
  return (
    <span className={cx('mm-how', m.manualModel?.webSearch && 'web')} title="Replies were copied into a chat app and pasted back by hand">
      {m.howLabel || 'copied by hand'}
    </span>
  );
}

function Bar({ score, color }: { score: number | null; color: string }) {
  return (
    <span className="mm-bar" aria-hidden="true">
      <i style={{ width: `${score === null ? 0 : Math.max(1, score * 100)}%`, background: color }} />
    </span>
  );
}

function EntryRow({ e, m }: { e: RankedEntry; m: BestModel }) {
  return (
    <li className="mm-entry">
      <span className="mm-rank tnum">{e.rank ?? '–'}</span>
      <ModelMonogram label={m.label} color={m.color} size="sm" />
      <span className="mm-entry-name">
        <b title={m.label}>{shortName(m)}</b>
        <HowTag m={m} />
        {e.reassigned > 0 && (
          <span className="mm-how" title="Some answers were moved to this model later with “Reassign to a model”">
            {e.reassigned} reassigned
          </span>
        )}
      </span>
      <Bar score={e.score} color={m.color} />
      <span className="mm-score">{e.score === null ? <span className="muted">no score</span> : pct(e.score)}</span>
      <span className="mm-n tnum" title={`${e.n} scored answer${e.n === 1 ? '' : 's'}${e.attempts !== e.n ? ` (${e.attempts} on record)` : ''} over ${e.runs} run${e.runs === 1 ? '' : 's'}`}>
        {e.n} answer{e.n === 1 ? '' : 's'}
      </span>
    </li>
  );
}

/** One test: who leads and by how much, the next two, and the full ranking when opened. */
function TestRow({ t, data }: { t: ReturnType<typeof viewBest>[number]; data: BestData }) {
  const [open, setOpen] = useState(false);
  const model = (e: RankedEntry) => data.models.find((m) => m.id === e.contestantId)!;
  const cat = data.categories.find((c) => c.id === t.category);
  const leaders = t.ranked.filter((e) => e.leader);
  const lead = leaders[0];
  const next = t.ranked.filter((e) => !e.leader && e.score !== null).slice(0, leaders.length > 1 ? 1 : 2);
  const panel = `best-${t.id}`;
  return (
    <li className={cx('mm-test', open && 'open')}>
      <button type="button" className="mm-test-row" aria-expanded={open} aria-controls={panel} onClick={() => setOpen((o) => !o)}>
        <span className="mm-test-name">
          <b>{t.name}</b>
          <span>
            {cat?.name} · {t.ranked.length} model{t.ranked.length === 1 ? '' : 's'}
          </span>
        </span>
        {lead ? (
          <>
            <span className="mm-lead">
              <span className="mm-lead-badges">
                {leaders.slice(0, 2).map((e) => (
                  <ModelMonogram key={e.contestantId} label={model(e).label} color={model(e).color} />
                ))}
              </span>
              <span className="mm-lead-name">
                <b>
                  {leaders.slice(0, 2).map((e, i) => (
                    <Fragment key={e.contestantId}>
                      {i > 0 && ' = '}
                      <span className="nowrap">{shortName(model(e))}</span>
                    </Fragment>
                  ))}
                  {leaders.length > 2 && ` + ${leaders.length - 2} more`}
                </b>
                {leaders.length > 1 ? <span className="mm-how">joint first ({leaders.length})</span> : <HowTag m={model(lead)} quietApi />}
              </span>
            </span>
            <Bar score={lead.score} color={leaders[1] ? `linear-gradient(90deg, ${model(lead).color} 50%, ${model(leaders[1]).color} 50%)` : model(lead).color} />
            <span className="mm-lead-score" title="Score out of 100">
              {pct(lead.score)}
            </span>
            <span className="mm-next">
              {next.map((e) => (
                <span key={e.contestantId} title={`${e.rank}. ${shortName(model(e))}`}>
                  <ModelMonogram label={model(e).label} color={model(e).color} size="sm" />
                  {pct(e.score)}
                </span>
              ))}
            </span>
          </>
        ) : (
          <span className="mm-noleader">No model has scored above zero yet.</span>
        )}
        <Icon.ChevronDown className="mm-chev" />
      </button>
      {open && (
        <div className="mm-test-body" id={panel}>
          <ol className="mm-entries">
            {t.ranked.map((e) => (
              <EntryRow key={e.contestantId} e={e} m={model(e)} />
            ))}
          </ol>
          {lead?.lastTestedAt && <p className="mm-small muted">Leader last tested {fmtDate(lead.lastTestedAt)}.</p>}
        </div>
      )}
    </li>
  );
}

/** Who leads the most tests: the page's answer in one line. Joint leaders each count. */
function Leaders({ tests, data }: { tests: ReturnType<typeof viewBest>; data: BestData }) {
  const wins = new Map<string, number>();
  for (const t of tests) for (const e of t.ranked) if (e.leader) wins.set(e.contestantId, (wins.get(e.contestantId) ?? 0) + 1);
  const top = [...wins].sort((a, b) => b[1] - a[1]).slice(0, 5);
  if (!top.length || tests.length < 2) return null;
  return (
    <ul className="mm-wins" aria-label="Tests led by each model">
      {top.map(([id, n], i) => {
        const m = data.models.find((x) => x.id === id)!;
        return (
          <li key={id} className={cx(i === 0 && 'first')}>
            <ModelMonogram label={m.label} color={m.color} size={i === 0 ? 'lg' : 'md'} />
            <span>
              <b>{shortName(m)}</b>
              <span>
                leads {n} of {tests.length} tests
              </span>
            </span>
          </li>
        );
      })}
    </ul>
  );
}

/** HistoryData for the shared release-date chart: one line per family, score out of 100 as the "index". */
function timelineData(points: ReturnType<typeof timelineFor>): HistoryData {
  const fams = new Map<string, HistoryPoint[]>();
  for (const { model, entry } of points) {
    const family = model.family ?? model.vendor;
    const p: HistoryPoint = { contestantId: model.id, label: model.label.replace(/ \((.*)\)$/, ''), vendor: model.vendor, color: model.color, family, tier: null, releaseDate: model.releaseDate, index: (entry.score ?? 0) * 100, indexCi95: entry.ci95 ? [entry.ci95[0] * 100, entry.ci95[1] * 100] : null, categoryScores: {}, coverage: 1 };
    fams.set(family, [...(fams.get(family) ?? []), p]);
  }
  const families = [...fams].map(([family, pts]) => {
    // The line joins the best score per release date.
    const best = new Map<string, HistoryPoint>();
    for (const p of pts) if (!best.has(p.releaseDate!) || best.get(p.releaseDate!)!.index! < p.index!) best.set(p.releaseDate!, p);
    return { family, color: pts[0]!.color, points: pts, line: [...best.values()].sort((a, b) => a.releaseDate!.localeCompare(b.releaseDate!)) };
  });
  return { suiteId: '', metric: 'index', families, undated: [], noResults: [], jumps: [], generatedAt: '' };
}

function Timeline({ data, filters, testId, onTest, fromId, onFrom }: { data: BestData; filters: BestFilters; testId: string; onTest: (id: string) => void; fromId: string; onFrom: (id: string) => void }) {
  const tests = viewBest(data, { ...filters, category: '' });
  const counts = new Map(tests.map((t) => [t.id, timelineFor(data, t.id, filters).length]));
  const chosen = tests.some((t) => t.id === testId) ? testId : [...tests].sort((a, b) => (counts.get(b.id) ?? 0) - (counts.get(a.id) ?? 0))[0]?.id ?? '';
  const points = timelineFor(data, chosen, filters);
  const hist = useMemo(() => timelineData(points), [points]);
  // "Since …": the owner's pick, else Claude 3 Opus when it took the test, else the oldest model.
  const first = points.find((p) => p.model.id === fromId) ?? points.find((p) => (p.model.manualModel?.catalogId ?? p.model.id) === 'claude-3-opus') ?? points[0];
  const best = points.reduce<(typeof points)[number] | null>((b, p) => (!b || (p.entry.score ?? 0) > (b.entry.score ?? 0) ? p : b), null);
  const testName = tests.find((t) => t.id === chosen)?.name ?? '';
  return (
    <section className="card mm-timeline">
      <div className="card-head">
        <div className="t">
          <h2>{testName || 'Timeline'}</h2>
          <div className="desc">Score out of 100; higher is better.</div>
        </div>
        <div className="tools no-broadcast">
          <select className="select" value={chosen} onChange={(e) => onTest(e.target.value)} aria-label="Test to show">
            {tests.map((t) => (
              <option key={t.id} value={t.id}>
                {t.name} ({counts.get(t.id) ?? 0} dated models)
              </option>
            ))}
          </select>
        </div>
      </div>
      <div className="card-body">
        {points.length === 0 ? (
          <Empty icon={<Icon.Chart />} title="No dated models on this test yet">
            Copy & paste models from the catalogue come with their release date. For API models, add a release date on the History page.
          </Empty>
        ) : (
          <>
            {first && best && best !== first && (
              <div className="mm-since">
                <span>
                  Since{' '}
                  <select className="select sm mm-since-pick no-broadcast" value={first.model.id} onChange={(e) => onFrom(e.target.value)} aria-label="Compare from">
                    {points.map((p) => (
                      <option key={p.model.id} value={p.model.id}>
                        {p.model.label}
                      </option>
                    ))}
                  </select>
                  <b className="only-broadcast">{shortName(first.model)}</b> ({monthYear(first.model.releaseDate)}): <b className="tnum">{pct(first.entry.score)}</b>
                </span>
                <Icon.ChevronRight />
                <span>
                  best now <b>{shortName(best.model)}</b> ({monthYear(best.model.releaseDate)}): <b className="tnum">{pct(best.entry.score)}</b>
                </span>
                <span className="mm-since-delta tnum">{((best.entry.score ?? 0) - (first.entry.score ?? 0)) * 100 >= 0 ? '+' : ''}{(((best.entry.score ?? 0) - (first.entry.score ?? 0)) * 100).toFixed(0)} points</span>
              </div>
            )}
            <HistoryChart data={hist} metricLabel={`${testName} score`} />
            <ol className="mm-strip">
              {points.map(({ model, entry }) => (
                <li key={model.id} className={cx(entry.leader && 'lead')}>
                  <ModelMonogram label={model.label} color={model.color} size="sm" />
                  <span className="mm-strip-main">
                    <b title={model.label}>{shortName(model)}</b>
                    <span>
                      {monthYear(model.releaseDate)}
                      {(model.manual || model.routed) && ' · '}
                      <HowTag m={model} quietApi />
                    </span>
                  </span>
                  <span className="mm-score">{pct(entry.score)}</span>
                </li>
              ))}
            </ol>
          </>
        )}
      </div>
    </section>
  );
}

export default function BestPerTestPage() {
  const { query } = useRoute();
  const state = useAsync(() => mmApi.best(), []);
  const view = query.get('view') === 'timeline' ? 'timeline' : 'rankings';
  const filters: BestFilters = {
    vendor: query.get('vendor') ?? '',
    year: query.get('year') ?? '',
    kind: (['api', 'manual'].includes(query.get('kind') ?? '') ? query.get('kind') : 'all') as BestFilters['kind'],
    category: query.get('category') ?? '',
  };
  const data = state.data;
  const shown = useMemo(() => (data ? viewBest(data, filters) : []), [data, filters.vendor, filters.year, filters.kind, filters.category]);
  const hasManual = Boolean(data?.models.some((m) => m.manual));
  const webModels = data?.models.filter((m) => m.manualModel?.webSearch) ?? [];
  useViewerCaption(
    data && shown.length
      ? view === 'timeline'
        ? 'One test, every model that has taken it, placed at its release date: how far AI has come.'
        : 'For every test: which model does best, and who comes next. Models tested by copying prompts into a chat app are labelled “copied by hand”.'
      : 'Best on each test: which AI model scores highest on every test.',
    'Score out of 100',
  );
  const vendors = data ? [...new Set(data.models.map((m) => m.vendor))].sort() : [];
  const years = data ? releaseYears(data) : [];

  return (
    <div className="page dk-page mm-best-page">
      <PageHead
        title="Best on each test"
        sub={view === 'timeline' ? 'One test, every model that took it, by release date.' : 'Which model wins which test. Open a test for the full ranking.'}
        actions={
          <Seg
            label="View"
            value={view}
            onChange={(v) => setQuery({ view: v === 'rankings' ? null : v })}
            options={[
              { value: 'rankings', label: 'Rankings' },
              { value: 'timeline', label: 'Timeline' },
            ]}
          />
        }
      />

      <DemoBanner show={MOCK}>The scores on this page are made up to show the layout. Real results appear once you run tests.</DemoBanner>

      {view === 'rankings' && data && shown.length > 0 && <Leaders tests={shown} data={data} />}

      <div className="mm-filters no-broadcast">
        {view === 'rankings' && (
          <select className="select" value={filters.category} onChange={(e) => setQuery({ category: e.target.value || null })} aria-label="Test category">
            <option value="">All categories</option>
            {(data?.categories ?? []).map((c) => (
              <option key={c.id} value={c.id}>
                {c.name}
              </option>
            ))}
          </select>
        )}
        <select className="select" value={filters.vendor} onChange={(e) => setQuery({ vendor: e.target.value || null })} aria-label="Company">
          <option value="">All companies</option>
          {vendors.map((v) => (
            <option key={v}>{v}</option>
          ))}
        </select>
        <select className="select" value={filters.year} onChange={(e) => setQuery({ year: e.target.value || null })} aria-label="Year the model was released">
          <option value="">Released any year</option>
          {years.map((y) => (
            <option key={y} value={y}>
              Released in {y}
            </option>
          ))}
        </select>
        <Seg
          label="How it was tested"
          value={filters.kind}
          onChange={(v) => setQuery({ kind: v === 'all' ? null : v })}
          options={[
            { value: 'all', label: 'All' },
            { value: 'api', label: 'API' },
            { value: 'manual', label: 'Copied by hand' },
          ]}
        />
        {(filters.vendor || filters.year || filters.kind !== 'all' || filters.category) && (
          <button type="button" className="btn ghost" onClick={() => setQuery({ vendor: null, year: null, kind: null, category: null })}>
            Clear filters
          </button>
        )}
      </div>

      {state.error && !data ? (
        <ErrorState error={state.error} onRetry={state.reload} title="Couldn’t load the results" />
      ) : !data ? (
        <div className="card pad">
          <SkeletonRows rows={6} h={48} />
        </div>
      ) : shown.length === 0 ? (
        <div className="card">
          <Empty
            icon={<Icon.Trophy />}
            title={data.tests.length ? 'Nothing matches these filters' : 'No results yet'}
            actions={
              !data.tests.length && (
                <Link to="/run/new" className="btn primary">
                  <Icon.Rocket /> Run a test
                </Link>
              )
            }
          >
            {data.tests.length ? 'Try clearing a filter.' : 'Run some tests (API models, or copy & paste from New Run) and every test’s leader will appear here.'}
          </Empty>
        </div>
      ) : view === 'timeline' ? (
        <Timeline data={data} filters={filters} testId={query.get('test') ?? ''} onTest={(id) => setQuery({ test: id })} fromId={query.get('from') ?? ''} onFrom={(id) => setQuery({ from: id })} />
      ) : (
        <ol className="card mm-tests">
          {shown.map((t) => (
            <TestRow key={t.id} t={t} data={data} />
          ))}
        </ol>
      )}

      {(hasManual || (data && data.staleExcluded > 0)) && (
        <div className="dk-folds">
          {hasManual && (
            <Fold title="About “copied by hand” results" hint="not a perfect match for the API: treat small gaps as a draw">
              <p className="mm-caveat">
                Chat apps can add their own hidden instructions, use different settings from the API, and quietly update a model over time, so a hand-copied score is not a perfect match for the same model through the API. Treat small gaps as a draw.
                {webModels.length > 0 && <> Results marked <b>web search on</b> could look things up, which API models can’t.</>}
              </p>
            </Fold>
          )}
          {data && data.staleExcluded > 0 && (
            <p className="muted mm-small no-broadcast mm-stale">
              {data.staleExcluded} older result{data.staleExcluded === 1 ? '' : 's'} left out because the test or the model’s settings have changed since (same rule as the leaderboard).
            </p>
          )}
        </div>
      )}
    </div>
  );
}
