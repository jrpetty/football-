/**
 * A small picture of a test's real paperwork: the first documents of one case, drawn by the same code as the
 * close-up (the question only, never the answer) and shrunk to fit. A prompt test with no drawing of its own shows
 * its actual question set as a page; a simulation shows a plain sketch of a screen. Decorative: the test's name and
 * a button always sit beside it, so it is hidden from screen readers and cannot be tabbed into.
 */
import { Component, memo, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react';
import type { ReactNode } from 'react';
import { navigate, useRoute } from '../router.tsx';
import { cx } from '../components/ui.tsx';
import { loadTestDetail } from '../components/viz/CaseVisualPanel.tsx';
import { exampleCaseIndex } from '../components/viz/CaseCloseUpLauncher.tsx';
import { questionInput } from '../../../src/presenter/visuals/closeup.ts';
import type { TestDetail } from '../types.ts';
import { docVisualFor } from './docs/docVisuals.ts';
import { TypedPage } from './docs/life/TypedPage.tsx';
import './paper-thumb.css';

/** Opens the close-up of a test's example case on this page (the page renders CaseCloseUpHost once). */
export function useOpenExample(): (testId: string) => void {
  const route = useRoute();
  return (testId) => {
    const q: Record<string, string | null> = {};
    for (const [k, v] of route.query) q[k] = v;
    navigate(route.path, { ...q, example: testId, case: null, n: null, c: null, run: null }, true);
  };
}

class Quiet extends Component<{ fallback: ReactNode; children: ReactNode }, { failed: boolean }> {
  state = { failed: false };
  static getDerivedStateFromError() {
    return { failed: true };
  }
  render() {
    return this.state.failed ? this.props.fallback : this.props.children;
  }
}

/** A simulation has no single document: a plain sketch of the screen it works on (a week's diary, or an inbox). */
function ScreenSketch({ week }: { week: boolean }) {
  const line = (x: number, y: number, w: number, o = 1) => <rect key={`${x}-${y}`} x={x} y={y} width={w} height={5} rx={2.5} opacity={o} />;
  return (
    <svg className="pt-screen" viewBox="0 0 360 190" preserveAspectRatio="xMidYMin slice">
      <rect className="win" x="24" y="22" width="312" height="190" rx="10" />
      <g className="soft">
        <circle cx="40" cy="38" r="3.5" />
        <circle cx="52" cy="38" r="3.5" />
        <circle cx="64" cy="38" r="3.5" />
      </g>
      <path className="rule" d="M24 54H336" />
      {week ? (
        <>
          <path className="rule" d="M86.4 54V212M148.8 54V212M211.2 54V212M273.6 54V212" />
          <g className="soft">{[0, 1, 2, 3, 4].map((d) => line(38 + d * 62.4, 64, 26))}</g>
          <g className="ink">
            <rect x="30" y="84" width="50" height="30" rx="4" />
            <rect x="92.4" y="100" width="50" height="46" rx="4" />
            <rect x="217.2" y="84" width="50" height="22" rx="4" />
            <rect x="279.6" y="116" width="50" height="38" rx="4" />
          </g>
          <g className="mid">
            <rect x="30" y="122" width="50" height="50" rx="4" />
            <rect x="154.8" y="92" width="50" height="34" rx="4" />
            <rect x="154.8" y="134" width="50" height="52" rx="4" />
            <rect x="217.2" y="114" width="50" height="62" rx="4" />
            <rect x="92.4" y="154" width="50" height="40" rx="4" />
          </g>
        </>
      ) : (
        <>
          <path className="rule" d="M136 54V212M24 86H136M24 118H136M24 150H136" />
          <rect className="mid" x="24.5" y="86.5" width="111" height="31" />
          <g className="ink">
            {line(38, 64, 58)}
            {line(38, 96, 72)}
            {line(38, 128, 48)}
            {line(38, 160, 64)}
          </g>
          <g className="soft">
            {line(38, 74, 84)}
            {line(38, 106, 66)}
            {line(38, 138, 80)}
            {line(38, 170, 54)}
            {line(154, 88, 160)}
            {line(154, 100, 148)}
            {line(154, 112, 156)}
            {line(154, 124, 92)}
          </g>
          <g className="ink">
            {line(154, 70, 96)}
            <rect x="154" y="142" width="74" height="22" rx="5" />
          </g>
          <rect className="mid" x="236" y="142" width="60" height="22" rx="5" />
        </>
      )}
    </svg>
  );
}

function Drawn({ testId, detail }: { testId: string; detail: TestDetail }) {
  const input = useMemo(() => {
    const def = detail.definition;
    if (def.kind !== 'prompt') return null;
    const id = def.cases[exampleCaseIndex(def.cases.length)]?.id ?? def.cases[0]?.id;
    const rendered = detail.rendered.find((r) => r.caseId === id) ?? detail.rendered[0];
    return rendered ? questionInput(testId, rendered.caseId, rendered, { scorerType: def.scorer.type, category: def.category }) : null;
  }, [detail, testId]);
  if (!input) return null;
  const page = <TypedPage text={input.turns[0] ?? ''} />;
  const Beats = docVisualFor(testId)?.Beats;
  if (!Beats) return page;
  return (
    <Quiet fallback={page}>
      <Beats q={input} a={null} verdict={null} passMark={1} prompt="" reply={null} mode="panel" />
    </Quiet>
  );
}

/** `kind`: "prompt" draws the case's documents; "week" and "agent" are simulations. */
export const PaperThumb = memo(function PaperThumb({ testId, kind = 'prompt', className }: { testId: string; kind?: 'prompt' | 'week' | 'agent'; className?: string }) {
  const ref = useRef<HTMLDivElement>(null);
  const [near, setNear] = useState(false);
  const [detail, setDetail] = useState<TestDetail | null>(null);
  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    el.setAttribute('inert', '');
    if (typeof IntersectionObserver === 'undefined') return setNear(true);
    const io = new IntersectionObserver((es) => es.some((e) => e.isIntersecting) && setNear(true), { rootMargin: '500px' });
    io.observe(el);
    return () => io.disconnect();
  }, []);
  useEffect(() => {
    if (!near || kind !== 'prompt') return;
    let alive = true;
    void loadTestDetail(testId).then((d) => alive && setDetail(d));
    return () => {
      alive = false;
    };
  }, [near, testId, kind]);
  // A short document is drawn a little larger, until it fills the picture.
  const scaled = useRef<HTMLDivElement>(null);
  useLayoutEffect(() => {
    const box = ref.current;
    const el = scaled.current;
    if (!box || !el) return;
    el.style.removeProperty('--pt-k');
    let k = Number(getComputedStyle(el).getPropertyValue('--pt-k')) || 0.55;
    const most = k * 1.6;
    while (k < most && el.offsetHeight * k < box.clientHeight) {
      k = Math.min(most, k + 0.06);
      el.style.setProperty('--pt-k', k.toFixed(2));
    }
  }, [detail]);
  return (
    <div ref={ref} className={cx('pt', className)} data-test={testId.split('.')[1]} aria-hidden="true">
      {kind !== 'prompt' ? (
        <ScreenSketch week={kind === 'week'} />
      ) : (
        detail?.summary.id === testId && (
          <div className="pt-scale" ref={scaled}>
            <Drawn testId={testId} detail={detail} />
          </div>
        )
      )}
    </div>
  );
});
