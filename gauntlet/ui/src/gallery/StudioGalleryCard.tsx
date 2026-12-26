/**
 * Studio → Thumbnails: a YouTube thumbnail made from this run's Gallery — the best painting of up to three
 * different artists, side by side, with a headline. Rendered in this browser
 * (the paintings are embedded, so the PNG needs no server).
 */
import { useEffect, useMemo, useState } from 'react';
import { useToast } from '../context.tsx';
import { Card, Field } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import { CardFrame } from '../components/studio/CardsPanel.tsx';
import { downloadBlob, htmlToPng } from '../components/studio/png.ts';
import { briefForCase, type WallEntry } from '../components/viz/galleryModel.ts';
import { useGalleryRun, type GalleryRun } from './useGalleryRun.ts';

const W = 1280;
const H = 720;

interface Pick {
  entry: WallEntry;
  title: string;
}

function picksFor(run: GalleryRun): Pick[] {
  const byArtist = new Map<string, Pick>();
  for (const t of run.tests) {
    for (const { caseId } of run.briefs(t.id)) {
      for (const e of run.wall(t.id, caseId)) {
        if (e.baseline || e.state !== 'painting' || e.score === null || !e.url) continue;
        const cur = byArtist.get(e.contestantId);
        if (!cur || e.score > cur.entry.score!) byArtist.set(e.contestantId, { entry: e, title: briefForCase(caseId)?.title ?? '' });
      }
    }
  }
  return [...byArtist.values()].sort((a, b) => b.entry.score! - a.entry.score!).slice(0, 3);
}

async function toDataUrl(url: string): Promise<string> {
  if (url.startsWith('data:')) return url;
  const blob = await (await fetch(url)).blob();
  return new Promise((resolve, reject) => {
    const r = new FileReader();
    r.onload = () => resolve(String(r.result));
    r.onerror = () => reject(r.error);
    r.readAsDataURL(blob);
  });
}

const esc = (s: string) => s.replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[c]!);

export function galleryThumbHtml(headline: string, sub: string, items: Array<{ src: string; label: string; color: string; title: string; score: number }>): string {
  const slots = items
    .map(
      (it) => `<div class="slot"><img src="${it.src}" alt=""><div class="cap"><b>${esc(it.label)}<i>${esc(it.title)}</i></b><em>${Math.round(it.score * 100)}</em></div><div class="bar" style="background:${esc(it.color)}"></div></div>`,
    )
    .join('');
  // One or two paintings are shown larger; three fill the width.
  const w = items.length === 1 ? 620 : items.length === 2 ? 540 : 376;
  const size = Math.round(Math.min(86, (86 * 26) / Math.max(1, [...headline].length)));
  return `<!doctype html><html><head><meta charset="utf-8"><style>
*{box-sizing:border-box}html,body{margin:0;width:${W}px;height:${H}px;overflow:hidden}
body{display:flex;flex-direction:column;justify-content:space-between;padding:52px 48px 48px;font-family:'Segoe UI','Inter',system-ui,-apple-system,'Helvetica Neue',Arial,sans-serif;color:#f5f5f3;background:#0e0f11}
.h b{display:block;font-family:'Palatino Linotype',Palatino,'Book Antiqua',Charter,'Bitstream Charter',Georgia,serif;font-size:${size}px;line-height:1.05;font-style:italic;font-weight:600}
.h small{display:block;margin-top:16px;font-size:28px;color:#b9bbbe}
.row{display:flex;gap:28px}
.slot{width:${w}px;min-width:0}
.slot img{display:block;width:100%;aspect-ratio:3/2;object-fit:cover;border-radius:6px}
.cap{display:flex;align-items:flex-end;justify-content:space-between;gap:16px;margin-top:22px}
.cap b{min-width:0;font-size:32px;line-height:1.1;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.cap i{display:block;margin-top:8px;font-family:'Palatino Linotype',Palatino,Charter,Georgia,serif;font-size:23px;line-height:1.2;font-weight:400;color:#b9bbbe;overflow:hidden;text-overflow:ellipsis}
.cap em{font-family:'Arial Black','Segoe UI Black','Helvetica Neue',Impact,'Inter',system-ui,sans-serif;font-style:normal;font-weight:900;font-size:76px;line-height:.8;letter-spacing:-.04em}
.bar{height:14px;margin-top:20px;border-radius:3px}
</style></head><body><div class="h"><b>${esc(headline)}</b><small>${esc(sub)}</small></div><div class="row">${slots}</div></body></html>`;
}

export function StudioGalleryCard({ runId }: { runId: string }) {
  const toast = useToast();
  const { run } = useGalleryRun(runId);
  const picks = useMemo(() => (run ? picksFor(run) : []), [run]);
  const [headline, setHeadline] = useState('Which AI painted the masterpiece?');
  const [srcs, setSrcs] = useState<string[] | null>(null);
  const [busy, setBusy] = useState(false);
  useEffect(() => {
    let alive = true;
    setSrcs(null);
    Promise.all(picks.map((p) => toDataUrl(p.entry.url!)))
      .then((s) => alive && setSrcs(s))
      .catch(() => alive && setSrcs([]));
    return () => {
      alive = false;
    };
  }, [picks]);
  if (!run || !run.tests.length || !picks.length) return null;
  const briefs = run.briefs(run.tests[0]!.id).length;
  const sub = `${briefs} museum commissions · ${new Set(run.tests.flatMap((t) => run.briefs(t.id).flatMap((b) => run.wall(t.id, b.caseId).filter((e) => !e.baseline).map((e) => e.contestantId)))).size} AI artists`;
  const html = srcs && srcs.length === picks.length ? galleryThumbHtml(headline, sub, picks.map((p, i) => ({ src: srcs[i]!, label: p.entry.label, color: p.entry.color, title: p.title, score: p.entry.score ?? 0 }))) : null;
  return (
    <Card className="no-broadcast" title="Gallery thumbnail">
      <div className="stack">
        <Field label="Headline">
          <input className="input" value={headline} maxLength={48} onChange={(e) => setHeadline(e.target.value)} />
        </Field>
        {html ? <CardFrame html={html} kind="thumbnail" maxHeight={420} /> : <p className="muted">Preparing the paintings…</p>}
        <div className="row" style={{ gap: 8 }}>
          <button
            type="button"
            className="btn"
            disabled={!html || busy}
            onClick={async () => {
              setBusy(true);
              try {
                downloadBlob(await htmlToPng(html!, W, H), `gallery-thumbnail-${runId}.png`);
              } catch (e) {
                toast.error(e, 'Could not make the PNG');
              } finally {
                setBusy(false);
              }
            }}
          >
            <Icon.Download /> Download PNG
          </button>
        </div>
      </div>
    </Card>
  );
}
