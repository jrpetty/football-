/**
 * Head to Head Presenter deck — #/present/versus?a=<model>&b=<model>[&run=<runId>][&s=<slide>]
 *
 * Same 1920×1080 stage, chrome and keys as the episode Presenter (PresentPage):
 * face-off intro → one slide per round with a live running score → final result.
 * Keys: → / Space next · ← back · Home / End · F full screen · A auto · ? help · Esc exit.
 */
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { MOCK } from '../api.ts';
import { useAsync, useHotkeys, useInterval, usePrefersReducedMotion } from '../hooks.ts';
import { navigate, setQuery, useRoute } from '../router.tsx';
import { cx } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import { BrandMark } from '../components/Brand.tsx';
import { inkOn } from '../components/clarity/plain.ts';
import { nameOf, resultHeadline, resultSub, roundVerdict } from '../../../src/versus/words.ts';
import { versusApi, type VersusData } from './client.ts';
import { CompareTable, DecisiveMoment, FaceOff, FacingBars, RoundStrip, statRows, tapeRows, useCorners, type Corners } from './parts.tsx';
import './versus.css';

const W = 1920;
const H = 1080;
const AUTO_ADVANCE_MS = 9000;

type Slide = { kind: 'intro' } | { kind: 'round'; i: number } | { kind: 'final' };

function useStageScale(): number {
  const calc = () => Math.min(window.innerWidth / W, window.innerHeight / H);
  const [k, setK] = useState(calc);
  useEffect(() => {
    const on = () => setK(calc());
    window.addEventListener('resize', on);
    return () => window.removeEventListener('resize', on);
  }, []);
  return k;
}

/** Rounds won by each side after round `i` (inclusive; -1 = before the first). */
function scoreAfter(d: VersusData, i: number): { a: number; b: number } {
  const done = d.rounds.slice(0, i + 1);
  return { a: done.filter((r) => r.winner === 'a').length, b: done.filter((r) => r.winner === 'b').length };
}

// ───────────────────────────── Slides ─────────────────────────────

function IntroSlide({ d, colors }: { d: VersusData; colors: Corners }) {
  return (
    <div className="vxd-intro">
      <FaceOff d={d} colors={colors} score={false} />
      <CompareTable rows={tapeRows(d)} label="The two models side by side" />
    </div>
  );
}

function RunningScore({ d, colors, i }: { d: VersusData; colors: Corners; i: number }) {
  const before = scoreAfter(d, i - 1);
  const after = scoreAfter(d, i);
  const reduced = usePrefersReducedMotion();
  const [shown, setShown] = useState(reduced ? after : before);
  useEffect(() => {
    if (reduced) {
      setShown(after);
      return;
    }
    setShown(before);
    const t = window.setTimeout(() => setShown(after), 1300);
    return () => window.clearTimeout(t);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [i, reduced]);
  return (
    <div className="vxd-running" aria-label={`Rounds won so far: ${nameOf(d.a)} ${after.a}, ${nameOf(d.b)} ${after.b}`}>
      <span className="vxd-running-k">Rounds won</span>
      <div className="vxd-running-row tnum">
        <b style={{ background: colors.a, color: inkOn(colors.a) }}>{shown.a}</b>
        <b style={{ background: colors.b, color: inkOn(colors.b) }}>{shown.b}</b>
      </div>
      <RoundStrip d={d} colors={colors} upto={i} />
    </div>
  );
}

function RoundSlide({ d, colors, i }: { d: VersusData; colors: Corners; i: number }) {
  const r = d.rounds[i]!;
  return (
    <div className="vxd-round">
      <div className="vxd-round-top">
        <div className="p-head">
          <h1 className="p-title">{r.testName}</h1>
          <div className="p-sub">
            <b>{roundVerdict(r, d)}</b>
          </div>
        </div>
        <RunningScore d={d} colors={colors} i={i} />
      </div>
      <div className="vxd-bars">
        <div className="vxd-bars-names">
          <span>{nameOf(d.a)}</span>
          <span>{nameOf(d.b)}</span>
        </div>
        <FacingBars round={r} colors={colors} big />
      </div>
      <DecisiveMoment round={r} d={d} colors={colors} compact />
    </div>
  );
}

function FinalSlide({ d, colors }: { d: VersusData; colors: Corners }) {
  const c = d.winner === 'tie' ? null : colors[d.winner];
  return (
    <div className="vxd-final">
      <div className={cx('vxd-win', !c && 'tie')} style={c ? { background: c, color: inkOn(c) } : undefined}>
        <h1 className={cx(resultHeadline(d).length > 28 && 'long')}>{resultHeadline(d)}</h1>
        <p>{resultSub(d)}</p>
      </div>
      <div className="vxd-final-t">
        <div className="vxd-bars-names">
          <span style={{ ['--c' as string]: colors.a }}>{nameOf(d.a)}</span>
          <span style={{ ['--c' as string]: colors.b }}>{nameOf(d.b)}</span>
        </div>
        <CompareTable rows={statRows(d).slice(1)} label="The two models side by side" />
      </div>
    </div>
  );
}

function captionFor(s: Slide, d: VersusData): { text: string; fine?: string } {
  if (s.kind === 'intro') {
    const n = d.rounds.length;
    return {
      text: `${n} ${n === 1 ? 'round' : 'rounds'}, one per test both models took. Most rounds wins.`,
      fine: 'Prices in US dollars per million tokens (a token is about ¾ of a word) · bold = the better of the two',
    };
  }
  if (s.kind === 'round') {
    const r = d.rounds[s.i]!;
    return {
      text: r.moment ? 'Scores out of 100. Below: a question one got right and the other got wrong.' : 'Scores out of 100.',
      fine: `Over the ${r.cases} ${r.cases === 1 ? 'question' : 'questions'} both answered · less than ${d.tieMargin} points apart is a draw · replies quoted from the recording, shortened`,
    };
  }
  return {
    text: d.rounds.length ? 'Most rounds won decides it. Bold marks the better of the two.' : 'These two models have no test in common yet.',
    fine: 'Value = average score points per US dollar · costs are for running these tests once',
  };
}

// ───────────────────────────── Page ─────────────────────────────

const KEYS: Array<[string, string]> = [
  ['→  Space', 'Next slide'],
  ['←', 'Back'],
  ['Home  End', 'First / last slide'],
  ['A', 'Auto: advance every 9 s'],
  ['F', 'Full screen'],
  ['?', 'Show or hide this help'],
  ['Esc', 'Leave the presenter'],
];

export default function VersusDeckPage() {
  const { query } = useRoute();
  const a = query.get('a') ?? '';
  const b = query.get('b') ?? '';
  const run = query.get('run') ?? '';
  const scale = useStageScale();
  const state = useAsync(() => versusApi.get(a, b, run || undefined), [a, b, run]);
  const d = state.data;

  const slides = useMemo<Slide[]>(() => (d ? [{ kind: 'intro' }, ...d.rounds.map((_, i) => ({ kind: 'round' as const, i })), { kind: 'final' }] : []), [d]);
  const requested = Math.max(1, Number(query.get('s')) || 1) - 1;
  const idx = slides.length ? Math.min(requested, slides.length - 1) : 0;
  const slide = slides[idx];

  const [auto, setAuto] = useState(false);
  const [help, setHelp] = useState(false);
  const [hint, setHint] = useState(true);
  const [ctrl, setCtrl] = useState(false);
  const dirRef = useRef<1 | -1>(1);
  const ctrlTimer = useRef<number | undefined>(undefined);

  const go = useCallback(
    (i: number) => {
      if (!slides.length) return;
      const next = Math.max(0, Math.min(slides.length - 1, i));
      if (next === idx) return;
      dirRef.current = next > idx ? 1 : -1;
      setQuery({ s: next + 1 });
    },
    [slides.length, idx],
  );
  const next = useCallback(() => {
    setHint(false);
    if (idx >= slides.length - 1) setAuto(false);
    else go(idx + 1);
  }, [idx, slides.length, go]);
  const prev = useCallback(() => {
    setHint(false);
    go(idx - 1);
  }, [idx, go]);
  const toggleFs = useCallback(() => {
    if (document.fullscreenElement) void document.exitFullscreen();
    else void document.documentElement.requestFullscreen?.().catch(() => undefined);
  }, []);
  const exit = useCallback(() => {
    if (document.fullscreenElement) void document.exitFullscreen();
    navigate('/versus', { a, b, run: run || undefined });
  }, [a, b, run]);

  useHotkeys({
    ArrowRight: (e) => (e.preventDefault(), next()),
    ArrowDown: (e) => (e.preventDefault(), next()),
    ' ': (e) => (e.preventDefault(), next()),
    PageDown: (e) => (e.preventDefault(), next()),
    ArrowLeft: (e) => (e.preventDefault(), prev()),
    ArrowUp: (e) => (e.preventDefault(), prev()),
    PageUp: (e) => (e.preventDefault(), prev()),
    Backspace: (e) => (e.preventDefault(), prev()),
    Home: (e) => (e.preventDefault(), go(0)),
    End: (e) => (e.preventDefault(), go(slides.length - 1)),
    f: () => toggleFs(),
    a: () => setAuto((x) => !x),
    '?': () => setHelp((h) => !h),
    h: () => setHelp((h) => !h),
    Escape: () => {
      if (help) setHelp(false);
      else if (!document.fullscreenElement) exit();
    },
  });

  const stepRef = useRef({ idx, at: Date.now() });
  if (stepRef.current.idx !== idx) stepRef.current = { idx, at: Date.now() };
  useInterval(
    () => {
      if (Date.now() - stepRef.current.at >= AUTO_ADVANCE_MS) next();
    },
    auto ? 200 : null,
  );

  useEffect(() => {
    const t = window.setTimeout(() => setHint(false), 4500);
    const show = () => {
      setCtrl(true);
      window.clearTimeout(ctrlTimer.current);
      ctrlTimer.current = window.setTimeout(() => setCtrl(false), 2200);
    };
    window.addEventListener('pointermove', show);
    return () => {
      window.clearTimeout(t);
      window.removeEventListener('pointermove', show);
      window.clearTimeout(ctrlTimer.current);
    };
  }, []);

  useEffect(() => {
    if (d) document.title = `${nameOf(d.a)} vs ${nameOf(d.b)} · Presenter · Gauntlet`;
  }, [d]);

  if (!d || !slide) {
    return (
      <div className="deck deck-msg">
        {state.error || (!state.loading && (!a || !b)) ? (
          <div className="deck-msg-box">
            <Icon.Alert />
            <h2>Couldn’t load this head to head</h2>
            <p>{state.error?.message ?? 'Pick two models on the Head to Head page first.'}</p>
            <div className="row" style={{ gap: 10, justifyContent: 'center' }}>
              <a className="btn" href="#/versus">
                Choose two models
              </a>
            </div>
          </div>
        ) : (
          <div className="deck-msg-box">
            <BrandMark className="deck-load-mark" />
            <p>Preparing the match…</p>
          </div>
        )}
      </div>
    );
  }

  return <DeckView d={d} slide={slide} idx={idx} total={slides.length} dir={dirRef.current} auto={auto} ctrl={ctrl} hint={hint} help={help} setHelp={setHelp} prev={prev} next={next} setAuto={setAuto} toggleFs={toggleFs} exit={exit} scale={scale} />;
}

function DeckView(p: {
  d: VersusData;
  slide: Slide;
  idx: number;
  total: number;
  dir: 1 | -1;
  auto: boolean;
  ctrl: boolean;
  hint: boolean;
  help: boolean;
  setHelp: (f: (h: boolean) => boolean) => void;
  prev: () => void;
  next: () => void;
  setAuto: (f: (x: boolean) => boolean) => void;
  toggleFs: () => void;
  exit: () => void;
  scale: number;
}) {
  const { d, slide, idx, total } = p;
  const colors = useCorners(d);
  const cap = captionFor(slide, d);
  const section = slide.kind === 'intro' ? 'Head to head' : slide.kind === 'round' ? `Round ${slide.i + 1} of ${d.rounds.length}` : 'Final result';
  return (
    <div className={cx('deck vxd', !p.ctrl && 'hide-cursor')}>
      <div className="deck-stage" style={{ transform: `translate(-50%, -50%) scale(${p.scale})`, ['--vx-a' as string]: colors.a, ['--vx-b' as string]: colors.b }} data-slide={`versus-${slide.kind}`}>
        {/* A versus B on every slide: the top edge is split between the two models' colours. */}
        <i className="vxd-edge" aria-hidden="true" />
        <header className="d-top">
          <span className="d-brand">
            <BrandMark className="d-mark" />
            <span className="d-word">Gauntlet</span>
          </span>
          <span className="d-run">
            {nameOf(d.a)} vs {nameOf(d.b)}
          </span>
          <span className="d-spacer" />
          {MOCK && <span className="d-demo">Demo data — not real results</span>}
          <span className="d-section">{section}</span>
          <span className="d-prog" aria-label={`Slide ${idx + 1} of ${total}`}>
            <span className="tnum">
              {idx + 1} / {total}
            </span>
            {p.auto && <em>Auto</em>}
          </span>
        </header>
        <main className="d-body vxd-body" key={idx} data-dir={p.dir > 0 ? 'fwd' : 'back'} aria-live="polite">
          {slide.kind === 'intro' && <IntroSlide d={d} colors={colors} />}
          {slide.kind === 'round' && <RoundSlide d={d} colors={colors} i={slide.i} />}
          {slide.kind === 'final' && <FinalSlide d={d} colors={colors} />}
        </main>
        <footer className="d-cap" aria-label="What you’re seeing" key={`cap-${idx}`}>
          <span className="d-cap-t">{cap.text}</span>
          {cap.fine && <span className="d-cap-f">{cap.fine}</span>}
        </footer>
        <i className="d-line" aria-hidden="true">
          <b style={{ width: `${((idx + 1) / total) * 100}%` }} />
        </i>
      </div>

      <div className={cx('deck-ctrl', p.ctrl && 'visible')}>
        <button className="btn sm icon" onClick={p.prev} aria-label="Previous slide" disabled={idx === 0}>
          <Icon.StepBack />
        </button>
        <button className="btn sm icon" onClick={p.next} aria-label="Next slide">
          <Icon.StepFwd />
        </button>
        <button className={cx('btn sm', p.auto && 'primary')} onClick={() => p.setAuto((x) => !x)} aria-pressed={p.auto} title="Auto (A)">
          {p.auto ? <Icon.Pause /> : <Icon.Play />} Auto
        </button>
        <button className="btn sm icon" onClick={p.toggleFs} aria-label="Full screen" title="Full screen (F)">
          <Icon.Maximize />
        </button>
        <button className="btn sm icon" onClick={() => p.setHelp((h) => !h)} aria-label="Keyboard shortcuts" title="Shortcuts (?)">
          <Icon.Keyboard />
        </button>
        <button className="btn sm" onClick={p.exit} title="Leave the presenter (Esc)">
          <Icon.X /> Exit
        </button>
      </div>

      {p.hint && !p.help && (
        <div className="deck-hint" aria-hidden="true">
          <kbd>→</kbd> next · <kbd>←</kbd> back · <kbd>F</kbd> full screen · <kbd>A</kbd> auto · <kbd>?</kbd> keys
        </div>
      )}

      {p.help && (
        <div className="deck-help" role="dialog" aria-label="Presenter shortcuts" onClick={() => p.setHelp(() => false)}>
          <div className="deck-help-box" onClick={(e) => e.stopPropagation()}>
            <h2>Presenter shortcuts</h2>
            <dl>
              {KEYS.map(([k, v]) => (
                <div key={k}>
                  <dt>
                    {k.split('  ').map((x) => (
                      <kbd key={x}>{x}</kbd>
                    ))}
                  </dt>
                  <dd>{v}</dd>
                </div>
              ))}
            </dl>
            <p className="muted">Tip: add ?s=3 to the address to open a specific slide.</p>
          </div>
        </div>
      )}
    </div>
  );
}
