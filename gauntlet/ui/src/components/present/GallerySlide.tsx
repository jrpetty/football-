/**
 * Presenter slides for The Gallery: one gallery wall per commission (every model's painting, framed, with
 * its placard) and the "Masterpiece of the Show" slide for the best painting of the whole test.
 */
import { useMemo } from 'react';
import type { CSSProperties } from 'react';
import type { CaseResultLite, ContestantSnapshot } from '../../types.ts';
import { cx } from '../ui.tsx';
import { GalleryFrame, GalleryRosette } from '../viz/GalleryFrame.tsx';
import { ChecklistRibbon, MarkGlyph, markOf } from '../viz/BriefChecklist.tsx';
import { bestOf, briefForCase, briefsIn, fmtArtistry, fmtPaintCost, frameFor, wallFor, type WallEntry } from '../viz/galleryModel.ts';
import '../viz/gallery.css';
import './gallery-slide.css';

export interface GallerySlideData {
  runId: string;
  testId: string;
  results: CaseResultLite[];
  contestants: ContestantSnapshot[];
  manualProviders: Set<string>;
}

const modeOf = (testId: string) => (testId.includes('painted-in-code') ? 'code' : 'image');

export function galleryCaseIds(results: CaseResultLite[], testId: string, caseIds: string[]): string[] {
  return briefsIn(results, testId, caseIds).map((b) => b.caseId);
}

export function GalleryBriefSlide({ data, caseId }: { data: GallerySlideData; caseId: string }) {
  const brief = briefForCase(caseId);
  const entries = useMemo(() => wallFor({ ...data, caseId }), [data, caseId]);
  if (!brief) return null;
  const mode = modeOf(data.testId);
  const best = bestOf(entries);
  return (
    <div className="s-gallery">
      <div className="p-head">
        <h1 className="p-title sg-title">{brief.title}</h1>
        <div className="p-sub sg-brief">
          <b>The brief:</b> {brief.elements.map((e) => e.text).join(' · ')}
        </div>
      </div>
      {entries.length ? (
        <div className={cx('sg-wall', entries.length > 5 && 'many')}>
          {[...entries].sort((a, b) => Number(b.key === best?.key) - Number(a.key === best?.key)).map((e, i) => {
            const d = e.detail && e.detail.artistry !== null ? e.detail : null;
            return (
              <figure key={e.key} className={cx('sg-item', i === 0 && 'hero', e.baseline && 'is-base')} style={{ ['--c' as string]: e.baseline ? 'var(--text-3)' : e.color } as CSSProperties}>
                <GalleryFrame
                  src={e.url}
                  alt={`${brief.title}, painted by ${e.label}`}
                  width={e.width}
                  height={e.height}
                  frame={frameFor(brief.n)}
                  state={e.state}
                  mode={mode}
                  size="sm"
                  lit={false}
                  overlay={d && e.state === 'painting' ? <ChecklistRibbon detail={d} /> : undefined}
                  badge={best?.key === e.key ? <GalleryRosette label="Best in commission" size={i === 0 ? 84 : 56} /> : undefined}
                />
                <figcaption>
                  <b className="sg-who">{e.baseline ? 'Random guessing' : e.label}</b>
                  {d && (
                    <span className="sg-facts">
                      Brief {d.followed}/{d.total}, artistry {fmtArtistry(d.artistry)}
                      {i === 0 && `, cost ${fmtPaintCost(e.costUsd, e.manual)}`}
                    </span>
                  )}
                  <b className="sg-score tnum">{typeof e.score === 'number' ? Math.round(e.score * 100) : '–'}</b>
                </figcaption>
              </figure>
            );
          })}
        </div>
      ) : (
        <p className="sg-none">No paintings recorded for this commission.</p>
      )}
    </div>
  );
}

export function masterpieceEntry(data: GallerySlideData, caseIds: string[]): { entry: WallEntry; caseId: string } | null {
  let best: { entry: WallEntry; caseId: string } | null = null;
  for (const caseId of galleryCaseIds(data.results, data.testId, caseIds)) {
    const e = bestOf(wallFor({ ...data, caseId }));
    if (e && (!best || e.score! > best.entry.score! || (e.score === best.entry.score && (e.detail?.artistry ?? 0) > (best.entry.detail?.artistry ?? 0)))) best = { entry: e, caseId };
  }
  return best;
}

export function GalleryWinnerSlide({ data, caseIds }: { data: GallerySlideData; caseIds: string[] }) {
  const best = useMemo(() => masterpieceEntry(data, caseIds), [data, caseIds]);
  const mode = modeOf(data.testId);
  if (!best) return <div className="s-gallery sg-none">No painting was judged in this test, so there is no Masterpiece of the Show.</div>;
  const brief = briefForCase(best.caseId)!;
  const e = best.entry;
  const d = e.detail!;
  const rules = d.items.filter((x) => x.kind === 'avoid');
  return (
    <div className="s-gallery sg-winner">
      <GalleryFrame src={e.url} alt={`${brief.title}, painted by ${e.label}`} width={e.width} height={e.height} frame={frameFor(brief.n)} size="lg" lit={false} badge={<GalleryRosette label="Masterpiece of the Show" size={96} />} />
      <div className="sgw-text">
        <h1 className="p-title">
          <i className="sg-sw" style={{ background: e.color }} aria-hidden="true" />
          {e.label}
        </h1>
        <div className="p-sub">
          <span className="sg-title">{brief.title}</span>
          <br />
          {brief.medium}
          {mode === 'code' ? ', painted in code' : ''}
        </div>
        <dl className="sgw-nums">
          <div>
            <dt>Score</dt>
            <dd className="tnum">{Math.round((e.score ?? 0) * 100)}</dd>
          </div>
          <div>
            <dt>Brief followed</dt>
            <dd className="tnum">
              {d.followed}/{d.total}
            </dd>
          </div>
          <div>
            <dt>Artistry{d.owner ? ' (owner)' : ''}</dt>
            <dd className="tnum">{fmtArtistry(d.artistry)}/10</dd>
          </div>
          <div>
            <dt>{mode === 'code' ? 'Cost to paint' : 'Cost per image'}</dt>
            <dd className="tnum">{fmtPaintCost(e.costUsd, e.manual)}</dd>
          </div>
        </dl>
        <ul className="sgw-list">
          {d.items
            .filter((x) => x.kind === 'element')
            .map((x) => (
              <li key={x.id}>
                <MarkGlyph mark={markOf(x)} size={30} /> {x.text}
              </li>
            ))}
          <li>
            <MarkGlyph mark={rules.every((x) => markOf(x) === 'yes') ? 'yes' : rules.some((x) => markOf(x) === 'no') ? 'no' : 'partly'} size={30} /> Rules kept: {rules.filter((x) => markOf(x) === 'yes').length} of {rules.length}
          </li>
        </ul>
      </div>
    </div>
  );
}
