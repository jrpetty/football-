/**
 * Studio — turn a run into video material: ranked highlights with deep links,
 * a narration script with Presenter cues, thumbnails / Shorts cards, and OBS
 * overlay URLs. Everything is derived from stored results (GET /api/studio/:id).
 */
import { useEffect, useMemo, useState } from 'react';
import { api } from '../api.ts';
import { useAsync } from '../hooks.ts';
import { Link, navigate, pathOf, setQuery, useRoute } from '../router.tsx';
import { useViewerCaption } from '../context.tsx';
import { CopyButton, Empty, ErrorState, LoadingPage, PageHead, RunStatusBadge, Tabs, cx } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import { ScriptPanel } from '../components/studio/ScriptPanel.tsx';
import { CardsPanel } from '../components/studio/CardsPanel.tsx';
import { OverlayPanel } from '../components/studio/OverlayPanel.tsx';
import { StudioVersusCard } from '../versus/StudioVersusCard.tsx';
import { StudioGalleryCard } from '../gallery/StudioGalleryCard.tsx';
import { SendToAgent } from '../content/SendToAgent.tsx';
import { HIGHLIGHT_LABELS } from '../../../src/media/highlights.ts';
import type { Highlight, HighlightType, RunListItem, StudioPayload } from '../types.ts';
import '../styles/studio.css';

type Tab = 'highlights' | 'script' | 'cards' | 'overlay';

function HighlightRow({ h, rank, onCard }: { h: Highlight; rank: number; onCard: () => void }) {
  const replay = h.replayStep !== undefined;
  const slide = h.link.includes('/present/');
  return (
    <li className="hl">
      <span className="hl-rank tnum" title={`Drama ${h.drama} out of 100, which sets the order`}>
        {rank}
      </span>
      <div className="hl-main">
        <h3 className="hl-title">{h.title}</h3>
        <p className="hl-why">{h.why}</p>
        <div className="hl-evidence" aria-label="The numbers behind this pick">
          {h.evidence.map((e) => (
            <span key={e.label}>
              <b className="tnum">{e.display}</b> {e.label}
            </span>
          ))}
        </div>
        <details className="hl-rule no-broadcast">
          <summary>
            {HIGHLIGHT_LABELS[h.type]}, about {h.clipSec} s of video
          </summary>
          <p>
            {h.rule} Drama {h.drama} out of 100. In your edit notes: <code>{h.cue}</code>
          </p>
        </details>
      </div>
      <div className="hl-actions no-broadcast">
        <a className="btn" href={h.link} title={replay ? `Replay from step ${h.replayStep}` : undefined}>
          {replay ? <Icon.Play /> : slide ? <Icon.Present /> : <Icon.Eye />}
          {replay ? 'Watch replay' : slide ? 'Open slide' : 'See answer'}
        </a>
        <button type="button" className="btn ghost" onClick={onCard}>
          <Icon.Image /> Make a card
        </button>
        <CopyButton text={h.cue} label="Copy cue" iconOnly />
      </div>
    </li>
  );
}

function HighlightsPanel({ s }: { s: StudioPayload }) {
  const [filter, setFilter] = useState<HighlightType | 'all'>('all');
  const counts = useMemo(() => {
    const m = new Map<HighlightType, number>();
    for (const h of s.highlights) m.set(h.type, (m.get(h.type) ?? 0) + 1);
    return m;
  }, [s.highlights]);
  const list = s.highlights.filter((h) => filter === 'all' || h.type === filter);
  if (!s.highlights.length) {
    return (
      <Empty icon={<Icon.Sparkles />} title="No highlights yet">
        Highlights appear once the run has scored results.
      </Empty>
    );
  }
  return (
    <>
      <div className="hl-filters no-broadcast" role="group" aria-label="Filter highlights by type">
        <button type="button" className={cx('toggle-chip', filter === 'all' && 'on')} onClick={() => setFilter('all')}>
          All <span className="tnum">{s.highlights.length}</span>
        </button>
        {[...counts.entries()].map(([t, n]) => (
          <button key={t} type="button" className={cx('toggle-chip', filter === t && 'on')} onClick={() => setFilter(t)}>
            {HIGHLIGHT_LABELS[t]} <span className="tnum">{n}</span>
          </button>
        ))}
      </div>
      <ol className="card hl-list">
        {list.map((h) => (
          <HighlightRow key={h.id} h={h} rank={s.highlights.indexOf(h) + 1} onCard={() => setQuery({ tab: 'cards', h: h.id })} />
        ))}
      </ol>
    </>
  );
}

/** /studio without a run: jump to the newest run that has results. */
function StudioPicker() {
  const runs = useAsync<RunListItem[]>(() => api.runs(), []);
  const pick = useMemo(
    () => (runs.data ?? []).filter((r) => r.completedJobs > 0).sort((a, b) => Number(b.status === 'completed') - Number(a.status === 'completed') || b.createdAt.localeCompare(a.createdAt))[0],
    [runs.data],
  );
  useEffect(() => {
    if (pick) navigate(pathOf('studio', pick.id), undefined, true);
  }, [pick]);
  if (runs.error) return <ErrorState error={runs.error} onRetry={runs.reload} title="Couldn’t load runs" />;
  if (runs.loading || pick) return <LoadingPage />;
  return (
    <div className="page">
      <PageHead title="Make the video" />
      <div className="card">
        <Empty
          icon={<Icon.Clapper />}
          title="Run a test first"
          actions={
            <Link to="/run/new?suite=quick-check&models=cheap" className="btn primary">
              <Icon.Rocket /> Run a test
            </Link>
          }
        >
          The Studio turns a finished run into the best moments, a script, thumbnails and live overlays.
        </Empty>
      </div>
    </div>
  );
}

export default function StudioPage({ runId }: { runId?: string }) {
  if (!runId) return <StudioPicker />;
  return <Studio runId={runId} />;
}

function Studio({ runId }: { runId: string }) {
  const { query } = useRoute();
  const tab = (['highlights', 'script', 'cards', 'overlay'].includes(query.get('tab') ?? '') ? query.get('tab') : 'highlights') as Tab;
  const state = useAsync<StudioPayload>(() => api.studio(runId), [runId]);
  const runs = useAsync<RunListItem[]>(() => api.runs(), []);
  const s = state.data;

  useViewerCaption(
    !s
      ? null
      : tab === 'highlights'
        ? `The most dramatic moments of “${s.runName}”, found automatically from the stored results and ranked. Every pick shows the numbers behind it.`
        : tab === 'script'
          ? 'A narration script written from the results. Every number in it comes straight from the run data.'
          : tab === 'cards'
            ? 'Thumbnails and vertical Shorts cards generated from the results.'
            : 'Overlays for live streams: add the address as a browser source in OBS.',
    s ? `${s.highlights.length} highlights · ${s.script.sections.length} script sections` : undefined,
  );

  if (state.loading && !s) return <LoadingPage />;
  if (state.error && !s) return <ErrorState error={state.error} onRetry={state.reload} title="Couldn’t open this run in the Studio" />;
  if (!s) return null;

  const others = (runs.data ?? []).filter((r) => r.completedJobs > 0);
  return (
    <div className="page studio">
      <PageHead
        title={
          <span className="row wrap" style={{ gap: 14 }}>
            {s.runName} {s.status !== 'completed' && <RunStatusBadge status={s.status} lg />}
          </span>
        }
        sub="The best moments, a script, thumbnails and live overlays, made from your results."
        actions={
          <>
            {others.length > 1 && (
              <select className="select no-broadcast" style={{ width: 280 }} aria-label="Switch run" value={s.runId} onChange={(e) => navigate(pathOf('studio', e.target.value), { tab })}>
                {others.map((r) => (
                  <option key={r.id} value={r.id}>
                    {r.name || r.id}
                  </option>
                ))}
              </select>
            )}
            <SendToAgent runId={s.runId} />
            <Link to={pathOf('present', s.runId)} className="btn">
              <Icon.Present /> Present
            </Link>
          </>
        }
      />
      <Tabs
        value={tab}
        onChange={(t) => setQuery({ tab: t, h: null })}
        tabs={[
          { id: 'highlights', label: 'Best moments', count: s.highlights.length },
          { id: 'script', label: 'Script' },
          { id: 'cards', label: 'Thumbnails and Shorts' },
          { id: 'overlay', label: 'Live overlays' },
        ]}
      />
      <div className="studio-body">
        {tab === 'highlights' && <HighlightsPanel s={s} />}
        {tab === 'script' && <ScriptPanel s={s} />}
        {tab === 'cards' && <CardsPanel s={s} highlightId={query.get('h') ?? undefined} />}
        {tab === 'cards' && <StudioVersusCard runId={s.runId} />}
        {tab === 'cards' && <StudioGalleryCard runId={s.runId} />}
        {tab === 'overlay' && <OverlayPanel s={s} />}
      </div>
    </div>
  );
}
