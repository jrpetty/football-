/**
 * The Gallery — every artist's painting of the same museum commission, hung side by side on a museum wall,
 * with placards (brief followed, artistry, cost), the brief's checklist and the judges' reasons. One room per
 * commission; ←/→ walk between rooms, T shows the tick marks, F goes full screen.
 */
import { useEffect, useMemo, useRef, useState } from 'react';
import { api } from '../api.ts';
import { useAsync, useHotkeys, useLocalStorage } from '../hooks.ts';
import { Link, href, pathOf, setQuery, useRoute } from '../router.tsx';
import { usePrefs, useViewerCaption } from '../context.tsx';
import { Empty, ErrorState, LoadingPage, PageHead, Seg, cx } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import { GalleryWall } from '../components/viz/GalleryWall.tsx';
import { GalleryResultPanel } from '../components/viz/GalleryResultPanel.tsx';
import { GalleryFrame, GalleryRosette } from '../components/viz/GalleryFrame.tsx';
import { bestOf, briefsIn, fmtArtistry, frameFor, isGalleryTest, mastersOf, wallFor, type Brief, type WallEntry } from '../components/viz/galleryModel.ts';
import type { CaseResult, RunDetail } from '../types.ts';
import { modeOf, useGalleryRun, type GalleryRun } from './useGalleryRun.ts';
import '../components/viz/gallery.css';
import './gallery-pages.css';

/** The best painting of a Gallery test across every commission (the Masterpiece of the Show). */
export function masterpieceOf(run: GalleryRun, testId: string): { entry: WallEntry; brief: Brief; caseId: string } | null {
  let best: { entry: WallEntry; brief: Brief; caseId: string } | null = null;
  for (const { caseId, brief } of run.briefs(testId)) {
    const e = bestOf(run.wall(testId, caseId));
    if (e && (!best || e.score! > best.entry.score! || (e.score === best.entry.score && (e.detail?.artistry ?? 0) > (best.entry.detail?.artistry ?? 0)))) best = { entry: e, brief, caseId };
  }
  return best;
}

function GalleryPicker() {
  const runs = useAsync(async () => {
    const list = await api.runs();
    const recent = list.slice(0, 30);
    const details = await Promise.all(recent.map((r) => api.run(r.id).catch(() => null)));
    return details.filter((d): d is RunDetail => !!d && d.manifest.tests.some((t) => isGalleryTest(t.id)));
  }, []);
  useViewerCaption('The Gallery: pick a run to walk through its paintings.');
  return (
    <div className="page gallery-page">
      <PageHead title="The Gallery" sub="One museum brief, painted by every model, scored by AI judges." />
      {runs.loading && !runs.data ? (
        <LoadingPage />
      ) : runs.error ? (
        <ErrorState error={runs.error} onRetry={runs.reload} />
      ) : !runs.data?.length ? (
        <Empty
          icon={<Icon.Image />}
          title="No paintings yet"
          actions={
            <Link to="/run/new" className="btn primary">
              <Icon.Rocket /> Run the Art tests
            </Link>
          }
        >
          Run the Art tests and the paintings hang here.
        </Empty>
      ) : (
        runs.data.map((d, i) => <Show key={d.manifest.id} d={d} first={i === 0} />)
      )}
    </div>
  );
}

/** One run's show: the best painting of every commission, each a door into its room. */
function Show({ d, first }: { d: RunDetail; first: boolean }) {
  const id = d.manifest.id;
  const works = useMemo(() => {
    const results = d.results ?? [];
    for (const t of d.manifest.tests.filter((x) => isGalleryTest(x.id))) {
      const list = briefsIn(results, t.id, t.caseIds).map(({ caseId, brief }) => {
        const wall = wallFor({ runId: id, testId: t.id, caseId, results, contestants: d.manifest.contestants });
        return { testId: t.id, caseId, brief, entry: bestOf(wall) ?? wall.find((e) => e.url) ?? null };
      });
      if (list.some((w) => w.entry?.url)) return list;
    }
    return [];
  }, [d, id]);
  const artists = d.manifest.contestants.filter((c) => !/random|baseline/i.test(c.id)).length;
  return (
    <section className="gal-show">
      <div className="gal-show-head">
        <div>
          <h2>{d.manifest.name}</h2>
          <p>
            {works.length > 0 ? `The best painting of each of the ${works.length} briefs, by ${artists} models` : 'No paintings recorded yet'}
          </p>
        </div>
        <Link to={pathOf('gallery', id)} className={first ? 'btn primary' : 'btn'}>
          Walk through <Icon.ChevronRight />
        </Link>
      </div>
      {works.length > 0 && (
        <div className="gal-works">
          {works.map((w) => (
            <a key={w.caseId} className="gal-work" href={href(pathOf('gallery', id), { test: w.testId, brief: w.caseId })}>
              {w.entry?.url ? <img src={w.entry.url} alt={`${w.brief.title}, painted by ${w.entry.label}`} loading="lazy" /> : <span className="gal-work-none">No painting</span>}
              <b>{w.brief.title}</b>
              {w.entry && (
                <span>
                  <i style={{ background: w.entry.color }} aria-hidden="true" />
                  {w.entry.label}
                  {typeof w.entry.score === 'number' && <em className="tnum">{Math.round(w.entry.score * 100)}</em>}
                </span>
              )}
            </a>
          ))}
        </div>
      )}
    </section>
  );
}

export default function GalleryPage({ runId }: { runId?: string }) {
  if (!runId) return <GalleryPicker />;
  return <GalleryRunView runId={runId} />;
}

function GalleryRunView({ runId }: { runId: string }) {
  const { query } = useRoute();
  const { run, loading, error, reload } = useGalleryRun(runId);
  const [ticks, setTicks] = useLocalStorage('gauntlet.gallery.ticks', true);
  const [full, setFull] = useState(false);
  const { broadcast } = usePrefs();
  const room = useRef<HTMLElement>(null);
  const testId = (run?.tests.find((t) => t.id === query.get('test')) ?? run?.tests[0])?.id ?? '';
  const briefs = run && testId ? run.briefs(testId) : [];
  const caseId = briefs.find((b) => b.caseId === query.get('brief'))?.caseId ?? briefs[0]?.caseId ?? '';
  const idx = briefs.findIndex((b) => b.caseId === caseId);
  const brief = briefs[idx]?.brief;
  const entries = useMemo(() => (run && testId && caseId ? run.wall(testId, caseId) : []), [run, testId, caseId]);
  const skipped = useMemo(() => (run && testId && caseId ? run.wall(testId, caseId, true).filter((e) => e.state === 'no-output') : []), [run, testId, caseId]);
  const selectedKey = query.get('p');
  const selected = entries.find((e) => e.key === selectedKey) ?? null;
  const mode = modeOf(testId);
  const master = run && testId ? masterpieceOf(run, testId) : null;
  const names = useMemo(() => new Map([...(run?.detail.manifest.judges ?? []), ...(run?.detail.manifest.contestants ?? [])].flatMap((c) => [[c.id, c.label] as [string, string], [`${c.id}@judge`, c.label] as [string, string]])), [run]);

  useViewerCaption(
    brief
      ? `The Gallery, room ${idx + 1}: every AI’s painting of “${brief.title}”. Each placard shows how much of the brief it followed and its artistry out of 10, judged by AI judges from other companies.`
      : 'The Gallery: every AI’s painting of the same museum commission, hung side by side.',
    'Brief followed = checklist lines the judges saw · Artistry = median judge score, 1–10 · artistry is a judgement, not a measurement',
  );

  const go = (d: number) => {
    if (!briefs.length) return;
    const next = briefs[(idx + d + briefs.length) % briefs.length]!;
    setQuery({ brief: next.caseId, p: null });
  };
  const toggleFull = () => {
    const el = room.current;
    if (!el) return;
    if (document.fullscreenElement) void document.exitFullscreen();
    else void el.requestFullscreen?.().catch(() => setFull((f) => !f));
  };
  useEffect(() => {
    const on = () => setFull(!!document.fullscreenElement);
    document.addEventListener('fullscreenchange', on);
    return () => document.removeEventListener('fullscreenchange', on);
  }, []);
  useHotkeys({ ArrowRight: () => go(1), ArrowLeft: () => go(-1), t: () => setTicks(!ticks), f: toggleFull }, !!run);

  if (loading && !run) return <LoadingPage />;
  if (error) return <ErrorState error={error} onRetry={reload} title="Couldn’t load this run" />;
  if (!run) return null;
  if (!run.tests.length || !brief) {
    return (
      <div className="page gallery-page">
        <div className="card">
          <Empty icon={<Icon.Image />} title="No Gallery paintings in this run" actions={<Link to="/gallery" className="btn">All Gallery runs</Link>}>
            This run has no results for The Gallery Masterpiece or Painted in Code.
          </Empty>
        </div>
      </div>
    );
  }

  return (
    <div className="page gallery-page">
      <div className="no-broadcast">
        <PageHead
          title={run.detail.manifest.name}
          sub="Click a painting to see what the judges said."
          actions={
            <>
              {run.tests.length > 1 && (
                <Seg
                  label="Which test"
                  value={testId}
                  onChange={(v) => setQuery({ test: v, brief: null, p: null })}
                  options={run.tests.map((t) => ({ value: t.id, label: modeOf(t.id) === 'code' ? 'Painted in code' : 'Image models' }))}
                />
              )}
              <a className="btn" href={href(pathOf('gallery', runId, 'vote'), { test: testId, brief: caseId })}>
                <Icon.Eye /> Blind vote
              </a>
              <a className="btn" href={href(pathOf('present', runId))}>
                <Icon.Present /> Present
              </a>
            </>
          }
        />
      </div>

      <nav className="gal-rooms no-broadcast" aria-label="Commissions">
        {briefs.map((b, i) => (
          <button key={b.caseId} type="button" className={cx('gal-room-tab', b.caseId === caseId && 'active')} onClick={() => setQuery({ brief: b.caseId, p: null })} aria-current={b.caseId === caseId}>
            <span className="tnum">{i + 1}</span> {b.brief.title}
          </button>
        ))}
      </nav>

      <section ref={room} className={cx('gal-hall', full && 'is-full')} aria-label={`Room ${idx + 1}: ${brief.title}`}>
        <header className="gal-room-head">
          <div>
            <h2 className="grh-title">{brief.title}</h2>
            <p className="grh-medium">
              {brief.medium}, {brief.style.split(', in the manner of')[0]}
              {mastersOf(brief.style) ? `, in the manner of ${mastersOf(brief.style)}` : ''}
              {mode === 'code' ? '. Painted in SVG code' : ''}
            </p>
          </div>
          <div className="gal-hall-tools no-broadcast">
            <button type="button" className="btn ghost" aria-pressed={ticks} onClick={() => setTicks(!ticks)} title="Marks on each painting: one per line of the brief (T)">
              {ticks ? 'Hide marks' : 'Show marks'}
            </button>
            <button type="button" className="btn ghost icon" onClick={toggleFull} title={`${full ? 'Exit full screen' : 'Full screen'} (F)`} aria-label={full ? 'Exit full screen' : 'Full screen'}>
              <Icon.Maximize />
            </button>
            <button type="button" className="btn icon" onClick={() => go(-1)} aria-label="Previous room" title="Previous room (←)">
              <Icon.ChevronRight style={{ transform: 'rotate(180deg)' }} />
            </button>
            <button type="button" className="btn icon" onClick={() => go(1)} aria-label="Next room" title="Next room (→)">
              <Icon.ChevronRight />
            </button>
          </div>
        </header>
        {entries.length ? (
          <GalleryWall brief={brief} entries={entries} mode={mode} ribbons={ticks} oneRow={broadcast || full} selectedKey={selectedKey} onSelect={(e) => setQuery({ p: e.key === selectedKey ? null : e.key })} />
        ) : (
          <p className="muted" style={{ textAlign: 'center', padding: 40 }}>
            No painting for this commission yet.
          </p>
        )}
        <details className="gal-notes">
          <summary>The brief, and how it is scored</summary>
          <div>
            <ol aria-label="What the brief requires">
              {brief.elements.map((e) => (
                <li key={e.id}>{e.text}</li>
              ))}
            </ol>
            <p>
              <b>Brief</b> is how many of these 6 elements and 3 rules the judges saw. <b>Artistry</b> is the middle score of the judges for composition, light, colour, craft, style and gallery-worthiness, from 1 to 10: a judgement, not a measurement. Judges never come from the painter’s own company.
            </p>
          </div>
        </details>
        {skipped.length > 0 && (
          <p className="gal-hall-note">
            Not asked, because {skipped.length === 1 ? 'it makes' : 'they make'} no pictures (not scored as 0): {skipped.map((e) => e.label).join(', ')}.
          </p>
        )}
      </section>

      {selected?.result && (
        <div className="gal-detail" id="gal-detail">
          <GalleryResultPanel res={selected.result as unknown as CaseResult} modelLabel={selected.label} modelColor={selected.color} names={names} manual={selected.manual} />
          <div className="row no-broadcast" style={{ justifyContent: 'flex-end', gap: 8, marginTop: 10 }}>
            <a className="btn sm" href={href(pathOf('runs', runId), { tab: 'matrix', test: testId, c: selected.contestantId, key: selected.key })}>
              <Icon.External /> Transcript and judges’ full replies
            </a>
          </div>
        </div>
      )}

      {master && (
        <section className="gal-best">
          <GalleryFrame src={master.entry.url} alt={`${master.brief.title}, painted by ${master.entry.label}`} width={master.entry.width} height={master.entry.height} frame={frameFor(master.brief.n)} size="md" badge={<GalleryRosette label="Masterpiece of the Show" size={48} />} />
          <div>
            <p className="muted" style={{ margin: 0 }}>
              Masterpiece of the Show
            </p>
            <h2>{master.entry.label}</h2>
            <p className="grh-title sm">{master.brief.title}</p>
            <p className="muted" title={`The highest score across all ${briefs.length} commissions. Ties go to the higher artistry.`}>
              Score {Math.round((master.entry.score ?? 0) * 100)}, brief {master.entry.detail?.followed}/{master.entry.detail?.total}, artistry {fmtArtistry(master.entry.detail?.artistry)}/10
            </p>
            <button type="button" className="btn no-broadcast" onClick={() => setQuery({ brief: master.caseId, p: master.entry.key })}>
              Visit its room
            </button>
          </div>
        </section>
      )}
    </div>
  );
}
