/**
 * One commission's gallery wall: every artist's painting in its frame, with who painted it, the score and the two
 * judged numbers underneath. The best-judged painting wears a rosette. Used by the Gallery page.
 */
import { GalleryFrame, GalleryRosette } from './GalleryFrame.tsx';
import { ChecklistRibbon } from './BriefChecklist.tsx';
import { bestOf, fmtArtistry, fmtPaintCost, frameFor, spreadNote, stateText, type Brief, type WallEntry } from './galleryModel.ts';
import './gallery.css';

const cx = (...p: Array<string | false | null | undefined>) => p.filter(Boolean).join(' ');

/** Columns for n paintings: one row up to 4, then two rows. */
export function wallColumns(n: number): number {
  if (n <= 4) return Math.max(1, n);
  if (n <= 6) return 3;
  return 4;
}

/** Who painted it, the score, and what the judges said of it, in two short lines. */
export function PaintingCaption({ e, mode }: { e: WallEntry; mode: 'image' | 'code' }) {
  const d = e.state === 'painting' && e.detail && e.detail.artistry !== null ? e.detail : null;
  const spread = spreadNote(e.detail);
  const facts = d
    ? [`Brief ${d.followed}/${d.total}`, `artistry ${fmtArtistry(d.artistry)}/10${d.owner ? ' (yours)' : ''}`, `${fmtPaintCost(e.costUsd, e.manual)}${mode === 'code' ? ' to paint' : ''}`]
    : [e.state === 'painting' ? 'Not judged yet' : stateText(e.state, mode).title || 'Not recorded'];
  if (e.manual) facts.push('made in a chat app');
  return (
    <div className="gal-cap">
      <b className="gal-cap-who">
        <i style={{ background: e.baseline ? 'var(--text-3)' : e.color }} aria-hidden="true" />
        {e.baseline ? 'Random guessing' : e.label}
      </b>
      <b className="gal-cap-score tnum">{typeof e.score === 'number' ? Math.round(e.score * 100) : '–'}</b>
      <span className="gal-cap-facts tnum">
        {facts.join(', ')}
        {spread && `, judges differ (${spread})`}
      </span>
    </div>
  );
}

export function GalleryWall({
  brief,
  entries,
  mode = 'image',
  ribbons = false,
  onSelect,
  selectedKey,
  oneRow,
}: {
  brief: Brief;
  entries: WallEntry[];
  mode?: 'image' | 'code';
  /** Checklist ticks over each painting's corner. */
  ribbons?: boolean;
  onSelect?: (e: WallEntry) => void;
  selectedKey?: string | null;
  /** Hang up to six paintings in one row (Broadcast mode, full screen). */
  oneRow?: boolean;
}) {
  const best = bestOf(entries);
  const cols = oneRow && entries.length <= 6 ? Math.max(1, entries.length) : wallColumns(entries.length);
  const frame = frameFor(brief.n);
  return (
    <div className={cx('gal-wall', `cols-${cols}`, oneRow && 'is-one-row')} style={{ ['--cols' as string]: String(cols) }}>
      {entries.map((e) => (
        <div key={e.key} className={cx('gal-slot', selectedKey === e.key && 'is-selected', e.baseline && 'is-baseline')}>
          <GalleryFrame
            src={e.url}
            alt={`${brief.title}, painted by ${e.label}`}
            width={e.width}
            height={e.height}
            frame={frame}
            state={e.state}
            mode={mode}
            overlay={ribbons && e.detail && e.state === 'painting' && e.detail.artistry !== null ? <ChecklistRibbon detail={e.detail} /> : undefined}
            badge={best?.key === e.key ? <GalleryRosette label="Best in commission" size={40} /> : undefined}
            onClick={onSelect ? () => onSelect(e) : undefined}
          />
          <PaintingCaption e={e} mode={mode} />
        </div>
      ))}
    </div>
  );
}
