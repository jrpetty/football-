import { useMemo } from 'react';
import { api } from '../api.ts';
import { useAsync } from '../hooks.ts';
import { Link, pathOf, setQuery, useRoute } from '../router.tsx';
import { useMeta, useViewerCaption } from '../context.tsx';
import { Empty, ErrorState, PageHead, Seg, SkeletonRows, cx } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import { fmtInt, shortHash } from '../format.ts';
import type { TestExplainer, TestSummary } from '../types.ts';
import { testImageUrl } from '../vision.ts';
import { RungThumb, hasRungThumb } from '../components/viz/rung-thumbs/index.tsx';
import { ExplainIcon } from '../components/viz/ExplainIcon.tsx';
import { CategoryGlyph } from '../components/viz/CategoryGlyph.tsx';
import '../styles/tests.css';
import { AREAS, areaOfCategory, areaOfTest, type AreaId } from '../../../src/core/areas.ts';

export function SourceBadge({ source, compact }: { source: TestSummary['source'] | undefined; compact?: boolean }) {
  if (source === 'custom') return <span className="badge info">custom</span>;
  if (source === 'private')
    return (
      <span className="badge accent" title="Held-out · never published — lives in tests/private/ and is used to detect contamination">
        <Icon.Lock /> {compact ? 'Held-out' : 'Held-out · never published'}
      </span>
    );
  return null;
}

const cap = (s: string) => s.charAt(0).toUpperCase() + s.slice(1);

/** What a test looks like, at a glance: its real picture, a drawing of a level, or its icon. */
function TestThumb({ t, icon }: { t: TestSummary; icon?: string }) {
  const vision = (t.imageCases ?? 0) > 0;
  const sample = useAsync(() => (vision ? api.testSample(t.id).catch(() => null) : Promise.resolve(null)), [t.id, vision]);
  const img = sample.data?.images.find((i) => i.path);
  return (
    <span className={cx('tl-thumb', img && 'has-img')} aria-hidden="true">
      {img ? <img src={testImageUrl(img.path!)} alt="" loading="lazy" /> : hasRungThumb(t.id) ? <RungThumb testId={t.id} level={4} size={56} /> : icon ? <ExplainIcon name={icon} /> : <CategoryGlyph category={t.category} />}
    </span>
  );
}

function TestCard({ t, icon }: { t: TestSummary; icon?: string }) {
  const program = t.kind === 'program';
  const count = program ? (t.caseCount === 1 ? 'world' : 'worlds') : t.caseCount === 1 ? 'question' : 'questions';
  return (
    <Link to={pathOf('tests', t.id)} className="tl-card" title={`${t.id} · v${t.version} · ${t.scorerType.replace(/^program:/, '')} · ${shortHash(t.hash)}`}>
      <TestThumb t={t} icon={icon} />
      <span className="tl-t">
        <h3>{t.name}</h3>
        <p>{t.hook ?? t.description}</p>
        <span className="tl-meta tnum">
          {cap(t.difficulty)} · {fmtInt(t.caseCount)} {count}
          {program && ' · simulation'}
          {t.source === 'custom' && <SourceBadge source={t.source} compact />}
          {t.source === 'private' && <SourceBadge source={t.source} compact />}
        </span>
      </span>
    </Link>
  );
}

export default function TestsPage() {
  useViewerCaption('The test library: every challenge the models face, grouped by the skill it measures, with how each one is scored.', 'Held-out tests are kept private so they can’t leak into training data');
  const { query } = useRoute();
  const { cat, categories } = useMeta();
  const tests = useAsync<TestSummary[]>(() => api.tests(), []);
  const icons = useAsync(() => api.explainers().then((r) => r.explainers).catch(() => ({}) as Record<string, TestExplainer>), []);
  const q = query.get('q') ?? '';
  const catF = query.get('cat') ?? '';
  const kind = (query.get('kind') ?? 'all') as 'all' | 'prompt' | 'program';
  const src = query.get('src') ?? '';
  const diff = query.get('diff') ?? '';
  // Benchmark tests by default; Business (work.*) and Everyday Life (life.*) are their own areas.
  const area = (query.get('area') ?? (catF ? areaOfCategory(catF) : 'benchmark')) as AreaId | 'all';

  const filtered = useMemo(() => {
    const needle = q.trim().toLowerCase();
    return (tests.data ?? []).filter(
      (t) =>
        (!needle || `${t.name} ${t.id} ${t.description} ${t.tags.join(' ')} ${t.hook ?? ''}`.toLowerCase().includes(needle)) &&
        (area === 'all' || areaOfTest(t) === area) &&
        (!catF || t.category === catF) &&
        (kind === 'all' || t.kind === kind) &&
        (!src || t.source === src) &&
        (!diff || t.difficulty === diff),
    );
  }, [tests.data, q, catF, kind, src, diff, area]);

  const groups = useMemo(() => {
    const order = new Map(categories.map((c, i) => [c.id, i]));
    const m = new Map<string, TestSummary[]>();
    for (const t of filtered) m.set(t.category, [...(m.get(t.category) ?? []), t]);
    return [...m.entries()].sort((a, b) => (order.get(a[0]) ?? 99) - (order.get(b[0]) ?? 99));
  }, [filtered, categories]);

  const all = tests.data ?? [];
  const held = all.filter((t) => t.source === 'private').length;
  const usedCats = [...new Set(all.map((t) => t.category))];

  return (
    <div className="page">
      <PageHead
        title="Test library"
        sub={all.length ? `${fmtInt(all.length)} tests, ${fmtInt(all.reduce((s, t) => s + t.caseCount, 0))} questions. Open one to see what it asks and how the models did.` : 'Open a test to see what it asks and how the models did.'}
        actions={
          <>
            <Link to="/grade" className="btn">
              <Icon.Target /> Grade a reply
            </Link>
            <Link to="/tests/new" className="btn primary">
              <Icon.Plus /> New test
            </Link>
          </>
        }
      />

      <div className="tl-filters">
        <Seg
          label="Area"
          value={area}
          onChange={(v) => setQuery({ area: v === 'benchmark' ? null : v, cat: null })}
          options={[...AREAS.map((a) => ({ value: a.id as AreaId | 'all', label: a.name, title: a.blurb })), { value: 'all', label: 'All' }]}
        />
        <div className="search">
          <Icon.Search />
          <input className="input" placeholder="Search" value={q} onChange={(e) => setQuery({ q: e.target.value })} aria-label="Search tests by name, id or tag" />
        </div>
        <select className="select" value={catF} onChange={(e) => setQuery({ cat: e.target.value || null })} aria-label="Category">
          <option value="">Every category</option>
          {categories
            .filter((c) => usedCats.includes(c.id) && (area === 'all' || areaOfCategory(c.id) === area))
            .map((c) => (
              <option key={c.id} value={c.id}>
                {c.name}
              </option>
            ))}
        </select>
        <select className="select" value={diff} onChange={(e) => setQuery({ diff: e.target.value || null })} aria-label="Difficulty">
          <option value="">Any difficulty</option>
          {['easy', 'medium', 'hard', 'extreme'].map((d) => (
            <option key={d} value={d}>
              {cap(d)}
            </option>
          ))}
        </select>
        <select className="select" value={kind === 'all' ? '' : kind} onChange={(e) => setQuery({ kind: e.target.value || null })} aria-label="Kind">
          <option value="">Any kind</option>
          <option value="prompt">Questions</option>
          <option value="program">Simulations</option>
        </select>
        <select className="select" value={src} onChange={(e) => setQuery({ src: e.target.value || null })} aria-label="Source">
          <option value="">Any source</option>
          <option value="builtin">Built-in</option>
          <option value="custom">Made by you</option>
          <option value="private">Held-out</option>
        </select>
      </div>
      {area === 'business' && (
        <Link to="/business/tests" className="btn" style={{ justifySelf: 'start' }}>
          See the business tests by job and level <Icon.ChevronRight />
        </Link>
      )}

      {tests.loading && !tests.data ? (
        <div className="card pad">
          <SkeletonRows rows={6} h={90} />
        </div>
      ) : tests.error && !tests.data ? (
        <ErrorState error={tests.error} onRetry={tests.reload} title="Couldn’t load tests" />
      ) : groups.length === 0 ? (
        <div className="card">
          <Empty
            icon={<Icon.Flask />}
            title={all.length ? 'No tests match' : 'No tests yet'}
            actions={
              <Link to="/tests/new" className="btn primary">
                <Icon.Plus /> Build a test
              </Link>
            }
          >
            {all.length ? 'Try clearing a filter.' : 'Author your first test in the builder.'}
          </Empty>
        </div>
      ) : (
        <div className="tl-groups">
          {groups.map(([catId, ts]) => {
            const info = cat(catId);
            return (
              <section key={catId}>
                <header>
                  <h2>{info.name}</h2>
                  <span className="tnum">{ts.length}</span>
                  {info.description && <p>{info.description}</p>}
                </header>
                <div className="tl-grid">
                  {ts.map((t) => (
                    <TestCard key={t.id} t={t} icon={icons.data?.[t.id]?.icon} />
                  ))}
                </div>
              </section>
            );
          })}
          <p className="tl-honest">
            Every test has a version and a fingerprint. Change a question, an answer or the marking and the fingerprint changes, so old results stop counting.
            {held > 0 && ` ${held} ${held === 1 ? 'test is' : 'tests are'} held out: never published, so no AI can have trained on ${held === 1 ? 'it' : 'them'}.`}
          </p>
        </div>
      )}
    </div>
  );
}
