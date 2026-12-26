import { useMemo } from 'react';
import { MOCK, api } from '../api.ts';
import { useAsync } from '../hooks.ts';
import { Link, navigate, setQuery, useRoute } from '../router.tsx';
import { useMeta, useViewerCaption } from '../context.tsx';
import { DemoBanner, Empty, ErrorState, HashTag, LoadingPage, PageHead, Seg } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import { LeaderboardView } from '../components/leaderboard/LeaderboardView.tsx';
import { fmtDate, fmtInt } from '../format.ts';
import type { Leaderboard, RunListItem, SuiteView } from '../types.ts';
import { AREAS, BUSINESS_LADDERS_SUITE_ID, areaInfo, areaOfSuite, scoreNameFor, type AreaId } from '../../../src/core/areas.ts';
import { BusinessLaddersNote, LadderSuiteSoon } from '../components/leaderboard/LadderSuiteSoon.tsx';
import { isBaseline } from '../components/leaderboard/util.ts';
import { isLadderSuiteId } from '../ladders.ts';

/** Suite descriptions run long; the page needs only what the suite is. */
function firstSentence(text: string | undefined): string | undefined {
  return text?.match(/^.*?[.!?](?=\s|$)/s)?.[0] ?? text;
}

/**
 * `area` (Business results, #/business/results) pins the page to that area's suite. Otherwise the area follows
 * the suite in the link, and the benchmark (the Gauntlet Index) is the default: its suite list never offers
 * the Business or Everyday Life suites, so those results can't be mixed into the Index.
 */
export default function LeaderboardPage({ area: pinned }: { area?: AreaId } = {}) {
  const { query } = useRoute();
  const { meta } = useMeta();
  const runId = pinned ? null : query.get('run');
  const scope: 'suite' | 'run' = runId ? 'run' : 'suite';

  const suites = useAsync<SuiteView[]>(() => api.suites().catch(() => []), []);
  const runs = useAsync<RunListItem[]>(() => api.runs().catch(() => []), []);
  // A pinned area can also show its difficulty-ladder suite (Business results → Business Ladders).
  const areaSuiteChoice = pinned === 'business' && query.get('suite') === BUSINESS_LADDERS_SUITE_ID ? BUSINESS_LADDERS_SUITE_ID : null;
  const askedSuite = pinned ? areaSuiteChoice ?? areaInfo(pinned).suiteId : query.get('suite');
  const area: AreaId = pinned ?? (askedSuite ? areaOfSuite(suites.data?.find((x) => x.id === askedSuite) ?? { id: askedSuite }) : 'benchmark');
  const areaSuites = (suites.data ?? []).filter((x) => areaOfSuite(x) === area);
  const missingAreaSuite = area !== 'benchmark' && !!suites.data && !suites.data.some((x) => x.id === askedSuite);
  // Default to the flagship "core" suite when it exists, otherwise the first suite the server has.
  const suiteId = missingAreaSuite ? null : askedSuite ?? (suites.data ? (suites.data.some((x) => x.id === 'core') ? 'core' : areaSuites[0]?.id ?? 'core') : null);
  const lbState = useAsync<Leaderboard | null>(
    () => (runId ? api.run(runId).then((d) => d.leaderboard) : suiteId ? api.leaderboard(suiteId) : new Promise<null>(() => undefined)),
    [runId, suiteId],
  );

  const suite = suites.data?.find((s) => s.id === suiteId);
  const run = runs.data?.find((r) => r.id === runId);
  const runOptions = useMemo(() => (runs.data ?? []).filter((r) => r.completedJobs > 0), [runs.data]);
  const noKeys = meta && meta.providers.length > 0 && meta.providers.every((p) => !p.hasKey && p.apiKeyEnv);

  const title = missingAreaSuite || (pinned && !suite) ? `${areaInfo(area).name} results` : scope === 'run' ? run?.name ?? 'Run leaderboard' : suite?.name ?? (suiteId === 'core' ? 'Core Gauntlet' : suiteId ?? 'Leaderboard');
  const sub =
    scope === 'run'
      ? `Single-run standings${run ? ` · ${fmtDate(run.createdAt)}` : ''}.`
      : firstSentence(suite?.description) ?? 'Combined standings: the most recent valid result for every model, test, case and repeat across all runs.';

  const lb = lbState.data;
  const planned = (suite?.tests ?? []).filter((t) => t.planned).map((t) => t.id);
  const ladderSuite = isLadderSuiteId(suiteId);
  const nModels = (lb?.rows ?? []).length;
  useViewerCaption(
    lb && nModels
      ? `The overall ranking${scope === 'run' ? ' for this run' : ''}: the ${scoreNameFor(lb.tests)} is each model’s average score out of 100 across every category. Where two models’ likely ranges overlap, it is too close to call.`
      : 'The Gauntlet leaderboard: AI models ranked by their average score across every category of tests.',
    `${lb ? scoreNameFor(lb.tests) : 'Index'} = average of the category scores, out of 100 · thin brackets = likely range`,
  );

  return (
    <div className="page leaderboard-page" data-area={area}>
      <PageHead
        title={title}
        sub={sub}
        actions={
          <div className="lb-controls no-broadcast">
            {scope === 'suite' && (
              <Seg
                label="Area"
                value={area}
                onChange={(v) => {
                  if (v === 'business') navigate('/business/results');
                  else if (v === 'life') navigate('/leaderboard', { suite: areaInfo('life').suiteId });
                  else navigate('/leaderboard');
                }}
                options={AREAS.map((a) => ({ value: a.id, label: a.name, title: a.blurb }))}
              />
            )}
            {pinned === 'business' && (
              <Seg
                label="Business results"
                value={suiteId === BUSINESS_LADDERS_SUITE_ID ? 'ladders' : 'all'}
                onChange={(v) => setQuery({ suite: v === 'ladders' ? BUSINESS_LADDERS_SUITE_ID : null })}
                options={[
                  { value: 'all', label: 'Business Score', title: 'Every Business test, levels 1–5' },
                  { value: 'ladders', label: 'Difficulty ladders', title: 'Eight Business tests rebuilt as ten-rung difficulty ladders (not the Business Ladder levels)' },
                ]}
              />
            )}
            {!pinned && (
              <>
            <Seg
              label="Leaderboard scope"
              value={scope}
              onChange={(v) => {
                if (v === 'suite') setQuery({ run: null, suite: suiteId });
                else if (runOptions[0]) setQuery({ run: runOptions[0].id, suite: null });
              }}
              options={[
                { value: 'suite', label: 'All runs' },
                { value: 'run', label: 'One run' },
              ]}
            />
            {scope === 'suite' ? (
              <select className="select" style={{ width: 250 }} aria-label="Suite" value={suiteId ?? ''} onChange={(e) => setQuery({ suite: e.target.value, run: null })}>
                {areaSuites.length === 0 && <option value={suiteId ?? ''}>{suiteId ?? '…'}</option>}
                {areaSuites.map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.name} · {s.testCount} tests{s.plannedCount ? ` · ${s.plannedCount} coming soon` : ''}
                  </option>
                ))}
              </select>
            ) : (
              <select className="select" style={{ width: 260 }} aria-label="Run" value={runId ?? ''} onChange={(e) => setQuery({ run: e.target.value })}>
                {runOptions.map((r) => (
                  <option key={r.id} value={r.id}>
                    {r.name} · {fmtDate(r.createdAt)}
                  </option>
                ))}
              </select>
            )}
              </>
            )}
            <button className="btn icon" aria-label="Refresh leaderboard" title="Refresh" onClick={lbState.reload}>
              <Icon.Refresh />
            </button>
          </div>
        }
      />
      <DemoBanner show={MOCK && (area !== 'benchmark' || (ladderSuite && suiteId !== 'horizon')) && !!lb?.rows.length}>
        {ladderSuite && planned.length
          ? 'These ladder heights are made up, on placeholder levels, to show the layout (demo mode). The ladders are still being built.'
          : ladderSuite
            ? 'These ladder heights are invented, for invented demo models, to show the layout (demo mode). What real models managed in the blind test is shown on each ladder as three climbers (small, mid and top model).'
            : `These ${areaInfo(area).name} scores are made up to show the layout (demo mode). Run the ${areaInfo(area).name} tests to see your own.`}
      </DemoBanner>

      {suiteId === BUSINESS_LADDERS_SUITE_ID && <BusinessLaddersNote />}

      {lb && (
        <div className="only-broadcast flex broadcast-meta">
          <span className="badge lg accent">{fmtInt(lb.rows.filter((r) => !isBaseline(r)).length)} models</span>
          <span className="badge lg">{fmtInt(lb.tests?.length ?? 0)} tests</span>
          <span className="badge lg" data-dev>
            <Icon.Fingerprint /> fingerprint <HashTag value={lb.fingerprint} n={10} />
          </span>
          {meta && <span className="badge lg" data-dev>protocol {meta.protocolVersion}</span>}
        </div>
      )}

      {missingAreaSuite ? (
        <div className="card">
          <Empty
            icon={<Icon.Trophy />}
            title={`The ${areaInfo(area).name} results are not set up yet`}
            actions={
              area === 'business' ? (
                <Link to="/business/ladder" className="btn primary">
                  See the Business Ladder
                </Link>
              ) : (
                <Link to="/life" className="btn primary">
                  See the Everyday Life tests
                </Link>
              )
            }
          >
            {areaInfo(area).name} has its own suite ({areaInfo(area).suiteId}), kept separate from the Gauntlet Index. Its leaderboard appears here once that suite is installed.
          </Empty>
        </div>
      ) : lbState.loading && !lb ? (
        <LoadingPage />
      ) : lbState.error && !lb ? (
        <ErrorState error={lbState.error} onRetry={lbState.reload} title="Couldn’t load the leaderboard" />
      ) : (!lb || lb.rows.length === 0) && ladderSuite && suite ? (
        <LadderSuiteSoon suite={suite} />
      ) : !lb || lb.rows.length === 0 ? (
        <div className="card">
          <Empty
            icon={<Icon.Trophy />}
            title="No results yet"
            actions={
              <>
                <Link to="/run/new" className="btn primary">
                  <Icon.Rocket /> Start your first run
                </Link>
                {noKeys && (
                  <Link to="/keys" className="btn">
                    <Icon.Key /> Add an API key
                  </Link>
                )}
              </>
            }
          >
            {noKeys
              ? 'No provider API keys are configured yet. Add keys (as environment variables) on the Models page, then start a run.'
              : 'Run the suite against a few models and the standings, medal table and cost frontier will appear here.'}
          </Empty>
        </div>
      ) : (
        <div style={{ opacity: lbState.loading ? 0.55 : 1, transition: 'opacity 200ms' }}>
          <LeaderboardView lb={lb} planned={planned} demo={MOCK && (planned.length > 0 || ladderSuite)} />
        </div>
      )}
    </div>
  );
}
