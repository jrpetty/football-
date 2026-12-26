/**
 * The pieces "Run a test" and "New tournament" share: a numbered step, the model picker (grouped by what each model
 * needs before it can play) and the price panel with its one Start button. On narrow screens the panel's button
 * moves to a bar that stays at the bottom of the screen, so it is never more than a glance away.
 */
import type { ReactNode } from 'react';
import { cx } from '../ui.tsx';
import { Icon } from '../icons.tsx';
import { Link } from '../../router.tsx';
import { ModelMonogram } from '../viz/ModelBadge.tsx';
import { isBaseline } from '../leaderboard/util.ts';
import { fmtPricePerM } from '../../format.ts';
import { copiedByHandText } from '../../../../src/manual-models/identity.ts';
import { imagePrice } from '../../../../src/core/image-output.ts';
import { newestModels } from '../../../../src/core/lifecycle.ts';
import type { ContestantView } from '../../types.ts';
import '../../styles/setup.css';

export function Step({ n, title, note, tools, children }: { n: number; title: ReactNode; note?: ReactNode; tools?: ReactNode; children: ReactNode }) {
  return (
    <section className="su-step">
      <header className="su-head">
        <span className="su-n" aria-hidden="true">
          {n}
        </span>
        <h2>{title}</h2>
        {note && <span className="su-note">{note}</span>}
        {tools && <div className="su-tools">{tools}</div>}
      </header>
      {children}
    </section>
  );
}

/** A closed "More options" block whose summary says what is set, so nothing important hides in it. */
export function Options({ title, now, children, open }: { title: ReactNode; now?: ReactNode; children: ReactNode; open?: boolean }) {
  return (
    <details className="su-opts" open={open}>
      <summary>
        <Icon.ChevronRight />
        <b>{title}</b>
        {now && <span>{now}</span>}
      </summary>
      <div className="su-opts-body">{children}</div>
    </details>
  );
}

const manual = (c: ContestantView) => c.providerType === 'manual';
const needsKey = (c: ContestantView) => !c.hasKey && !manual(c) && c.providerType !== 'mock';

function ModelTile({ c, on, order, onToggle }: { c: ContestantView; on: boolean; order?: number; onToggle: () => void }) {
  const base = isBaseline({ contestantId: c.id, vendor: c.vendor, label: c.label });
  const picture = c.imageOnly ? imagePrice(c.imagePricing, c.imageOptions?.size ?? undefined, c.imageOptions?.quality ?? undefined) : null;
  const id = c.manualModel ? copiedByHandText(c.manualModel) : c.model;
  const maker = `${c.vendor}${c.providerLabel && c.providerLabel !== c.vendor ? ` · ${c.providerLabel}` : ''}`;
  return (
    <label className={cx('su-model', on && 'on')} title={`${maker}\n${id}`}>
      <input type="checkbox" className="su-check" checked={on} onChange={onToggle} />
      <ModelMonogram label={c.label} color={c.color} baseline={base} />
      <span className="su-model-t">
        <strong>{c.label}</strong>
        <span className="su-sub tnum">
          <span>{base ? 'Random guesses' : c.vendor}</span>
          {manual(c) ? null : c.providerType === 'mock' ? <span>free</span> : <span className="su-nowrap">{picture !== null ? `$${picture.toFixed(2)} a picture` : `${fmtPricePerM(c.pricing?.inputPerM)} / ${fmtPricePerM(c.pricing?.outputPerM)}`}</span>}
        </span>
        {(c.via === 'openrouter' || (!manual(c) && !c.pricing?.verifiedAt)) && (
          <span className="su-flags">
            {c.via === 'openrouter' && <span title={`No ${c.providerLabel} key: runs through OpenRouter as ${c.viaModel ?? ''}, at OpenRouter’s price`}>via OpenRouter</span>}
            {!manual(c) && !c.pricing?.verifiedAt && (
              <span className="warn-text" title="Pricing has not been verified by a human — cost figures may be wrong">
                <Icon.Alert /> price not checked
              </span>
            )}
          </span>
        )}
      </span>
      {order !== undefined && on && <span className="su-order tnum">#{order}</span>}
      <span className="su-tick" aria-hidden="true">
        <Icon.Check />
      </span>
    </label>
  );
}

/** Every enabled model as a tick box, in three groups: ready now, waiting for a key, answered by copy & paste. */
export function ModelPicker({ models, isOn, onToggle, orderOf, copyPaste }: { models: ContestantView[]; isOn: (id: string) => boolean; onToggle: (id: string) => void; orderOf?: (id: string) => number; copyPaste?: ReactNode }) {
  const newest = newestModels(models);
  // The random baseline belongs with the models people start with.
  const isNew = (c: ContestantView) => newest.has(c.id) || c.providerType === 'mock';
  const canRun = models.filter((c) => !manual(c) && !needsKey(c));
  const older = canRun.filter((c) => !isNew(c));
  const ready = older.length < canRun.length ? canRun.filter(isNew) : canRun;
  const rest = older.length < canRun.length ? older : [];
  const locked = models.filter(needsKey).sort((a, b) => Number(isNew(b)) - Number(isNew(a)));
  const byHand = models.filter(manual);
  const tiles = (cs: ContestantView[]) => (
    <div className="su-models">
      {cs.map((c) => (
        <ModelTile key={c.id} c={c} on={isOn(c.id)} order={orderOf?.(c.id)} onToggle={() => onToggle(c.id)} />
      ))}
    </div>
  );
  return (
    <div className="su-groups">
      {ready.length > 0 && tiles(ready)}
      {rest.length > 0 && (
        <div className="su-group">
          <div className="su-group-h">
            <b>Earlier models</b>
            <span>for “has it got better?” comparisons</span>
          </div>
          {tiles(rest)}
        </div>
      )}
      {locked.length > 0 && (
        <div className="su-group">
          <div className="su-group-h">
            <b>Needs an API key first</b>
            <Link to="/keys">Add API keys</Link>
          </div>
          {tiles(locked)}
        </div>
      )}
      {(byHand.length > 0 || copyPaste) && (
        <div className="su-group">
          <div className="su-group-h">
            <b>By copy &amp; paste</b>
            <span>no key and no API cost: you paste each reply</span>
          </div>
          {byHand.length > 0 && tiles(byHand)}
          {copyPaste}
        </div>
      )}
    </div>
  );
}

/** The price and the Start button. The button stays in view: the panel is sticky and only its middle scrolls. */
export function StartPanel({ n = 3, title, busy, children, start }: { n?: number; title: ReactNode; busy: boolean; children: ReactNode; start: ReactNode }) {
  return (
    <aside className="card su-panel" aria-live="polite" aria-busy={busy}>
      <header className="su-head">
        <span className="su-n" aria-hidden="true">
          {n}
        </span>
        <h2>{title}</h2>
        {busy && <span className="spinner" aria-label="Updating estimate" />}
      </header>
      <div className="su-panel-body">{children}</div>
      <div className="su-panel-foot">{start}</div>
    </aside>
  );
}

/** Narrow screens: price and Start in a bar at the bottom of the screen (the panel's own button is hidden there). */
export function StartBar({ price, note, start }: { price: ReactNode; note?: ReactNode; start: ReactNode }) {
  return (
    <div className="su-bar">
      <div>
        <b className="tnum">{price}</b>
        {note && <span>{note}</span>}
      </div>
      {start}
    </div>
  );
}
