/** Studio → OBS overlays: build the overlay address, preview it over a fake scene, copy it into OBS. */
import { useState } from 'react';
import { MOCK } from '../../api.ts';
import { Card, CopyButton, Field, Seg, Switch } from '../ui.tsx';
import { Icon } from '../icons.tsx';
import { OVERLAY_VIEWS } from './overlayOptions.ts';
import type { OverlayPos, OverlayTheme, OverlayView } from './overlayOptions.ts';
import { useElementSize } from '../../hooks.ts';
import type { StudioPayload } from '../../types.ts';

type Target = 'run' | 'latest' | 'demo';

/** The address to paste into OBS. The server redirects /overlay/… to the dashboard's overlay route. */
export function overlayUrl(target: string, params: Record<string, string>): string {
  const qs = new URLSearchParams(Object.entries(params).filter(([, v]) => v !== '')).toString();
  const { origin, pathname } = window.location;
  // Demo data (?mock=1) and the Vite dev server can't use the /overlay/ path; use the hash route directly.
  if (MOCK || window.location.port === '5173') return `${origin}${pathname}${MOCK ? '?mock=1' : ''}#/overlay/${encodeURIComponent(target)}${qs ? `?${qs}` : ''}`;
  return `${origin}/overlay/${encodeURIComponent(target)}${qs ? `?${qs}` : ''}`;
}

function Preview({ url }: { url: string }) {
  const [ref, box] = useElementSize<HTMLDivElement>();
  const k = box.width ? box.width / 1920 : 0;
  return (
    <div ref={ref} className="ov-preview" style={{ height: 1080 * k || undefined }}>
      <div className="ov-preview-scene" aria-hidden="true">
        <span>Your game / camera / screen capture</span>
      </div>
      {k > 0 && <iframe key={url} title="Overlay preview" src={url} width={1920} height={1080} style={{ transform: `scale(${k})` }} tabIndex={-1} />}
    </div>
  );
}

export function OverlayPanel({ s }: { s: StudioPayload }) {
  const [target, setTarget] = useState<Target>('latest');
  const [view, setView] = useState<OverlayView>('scoreboard');
  const [theme, setTheme] = useState<OverlayTheme>('glass');
  const [pos, setPos] = useState<OverlayPos | ''>('');
  const [safe, setSafe] = useState(true);
  const id = target === 'run' ? s.runId : target;
  const params = { view, theme: theme === 'glass' ? '' : theme, pos, safe: safe ? '' : '0' };
  const url = overlayUrl(id, params);
  const isBar = view === 'ticker' || view === 'live';

  return (
    <div className="stack loose">
      <div className="overlay-grid">
        <Card className="no-broadcast">
          <div className="stack">
            <Field label="Which run">
              <Seg<Target>
                label="Which run"
                value={target}
                onChange={setTarget}
                options={[
                  { value: 'latest', label: 'Always the latest', title: 'Follows whatever run is going on. The address never changes' },
                  { value: 'run', label: 'This run', title: s.runName },
                  { value: 'demo', label: 'Demo', title: 'Animated made-up data, for setting up your scene' },
                ]}
              />
            </Field>
            <Field label="Show">
              <div className="kind-list" role="radiogroup" aria-label="Overlay view">
                {OVERLAY_VIEWS.map((v) => (
                  <button key={v.id} type="button" role="radio" aria-checked={view === v.id} className={view === v.id ? 'kind-opt on' : 'kind-opt'} onClick={() => (setView(v.id), setPos(''))}>
                    <span className="stack tight">
                      {v.label}
                      <span className="muted">{v.hint}</span>
                    </span>
                  </button>
                ))}
              </div>
            </Field>
            <Field label="Look">
              <Seg<OverlayTheme>
                label="Theme"
                value={theme}
                onChange={setTheme}
                options={[
                  { value: 'glass', label: 'Glass' },
                  { value: 'solid', label: 'Solid' },
                  { value: 'light', label: 'Light' },
                  { value: 'minimal', label: 'Text only' },
                ]}
              />
            </Field>
            <Field label="Position">
              <Seg<OverlayPos | ''>
                label="Position"
                value={pos}
                onChange={setPos}
                options={
                  isBar
                    ? [
                        { value: '', label: 'Bottom' },
                        { value: 'top', label: 'Top' },
                      ]
                    : [
                        { value: '', label: 'Default' },
                        { value: 'tl', label: '↖ Top left' },
                        { value: 'tr', label: '↗ Top right' },
                        { value: 'bl', label: '↙ Bottom left' },
                        { value: 'br', label: '↘ Bottom right' },
                      ]
                }
              />
            </Field>
            <label className="row" style={{ gap: 10 }}>
              <Switch checked={safe} onChange={setSafe} label="Keep inside the TV safe area" />
              <span title="5% in from every edge">Keep away from the edges</span>
            </label>
          </div>
        </Card>

        <Card
          title="Preview"
          tools={
            <a className="btn sm no-broadcast" href={url} target="_blank" rel="noreferrer">
              <Icon.External /> Open
            </a>
          }
        >
          <Preview url={url} />
          <div className="ov-url no-broadcast">
            <code>{url}</code>
            <CopyButton text={url} label="Copy address" small={false} />
          </div>
        </Card>
      </div>

      <Card className="no-broadcast" title="Add it to OBS">
        <ol className="obs-steps">
          <li>
            Under <b>Sources</b>, click <b>+</b> and choose <b>Browser</b>.
          </li>
          <li>
            Paste the address into <b>URL</b>.
          </li>
          <li>
            Set <b>Width 1920</b> and <b>Height 1080</b>. Leave <b>Custom CSS</b> as it is: the background is transparent.
          </li>
          <li>
            Tick <b>Refresh browser when scene becomes active</b>, and keep Gauntlet running.
          </li>
        </ol>
        <p className="muted" style={{ margin: '16px 0 0', maxWidth: '70ch' }}>
          With “Always the latest” you do this once. Add several sources (scoreboard, ticker, lower third) for a full broadcast look.
        </p>
      </Card>

      <details className="card studio-more no-broadcast">
        <summary>
          <Icon.ChevronDown /> Every address, ready to copy
        </summary>
        <div className="card-body">
        <p className="muted small">
          The live run band also has its own address: <code>{overlayUrl('live', {})}</code>. Add <code>?run=&lt;run id&gt;</code> to follow one run.
        </p>
        <div className="ov-presets">
          {OVERLAY_VIEWS.map((v) => {
            const u = overlayUrl('latest', { view: v.id });
            return (
              <div key={v.id} className="ov-preset">
                <span title={v.hint}>{v.label}</span>
                <code>{u}</code>
                <CopyButton text={u} label="Copy" />
              </div>
            );
          })}
        </div>
        </div>
      </details>
    </div>
  );
}
