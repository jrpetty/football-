import { useMemo, useState } from 'react';
import { ModelMonogram } from '../components/viz/ModelBadge.tsx';
import { api } from '../api.ts';
import { useAsync } from '../hooks.ts';
import { useMeta, useToast, useViewerCaption } from '../context.tsx';
import { Callout, ConfirmDialog, Drawer, Empty, ErrorState, Field, PageHead, SkeletonRows, Switch, cx } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import { SERIES_PALETTE } from '../components/charts/scale.ts';
import { fmtCost, fmtDate, fmtMs, fmtPricePerM, fmtTokens, slugify } from '../format.ts';
import type { Contestant, ContestantOptions, ContestantView, PingResult, ProviderView } from '../types.ts';
import { Link } from '../router.tsx';
import { Fold } from './Fold.tsx';
import { imagePrice } from '../../../src/core/image-output.ts';
import { isSwitchedOff, lifecycleLine } from '../../../src/core/lifecycle.ts';

const EFFORTS: Array<NonNullable<ContestantOptions['effort']>> = ['none', 'minimal', 'low', 'medium', 'high', 'xhigh', 'max'];

function toContestant(c: ContestantView | Contestant): Contestant {
  const { configHash: _a, hasKey: _b, providerLabel: _c, providerType: _d, ...rest } = c as ContestantView;
  return rest;
}

function KeyStatus({ p }: { p: ProviderView | undefined }) {
  if (!p) return <span className="mdl-key">Unknown provider</span>;
  if (p.type === 'manual' || !p.apiKeyEnv) return <span className="mdl-key">No key needed</span>;
  return p.hasKey ? (
    <span className="mdl-key ok" title={`${p.apiKeyEnv} is set`}>
      <Icon.Check /> Key set
    </span>
  ) : (
    <span className="mdl-key bad" title={`${p.apiKeyEnv} is not set`}>
      <Icon.Alert /> Key missing
    </span>
  );
}

function ContestantForm({
  initial,
  isNew,
  providers,
  discovered,
  onCancel,
  onSaved,
  usedColors,
}: {
  initial: Contestant;
  isNew: boolean;
  providers: ProviderView[];
  discovered: Record<string, string[]>;
  onCancel: () => void;
  onSaved: (c: ContestantView) => void;
  usedColors: string[];
}) {
  const toast = useToast();
  const [c, setC] = useState<Contestant>(initial);
  const [extra, setExtra] = useState(initial.options?.extraBody ? JSON.stringify(initial.options.extraBody, null, 2) : '');
  const [extraErr, setExtraErr] = useState<string | null>(null);
  const [idTouched, setIdTouched] = useState(!isNew);
  const [saving, setSaving] = useState(false);
  const [errors, setErrors] = useState<string[]>([]);
  const provider = providers.find((p) => p.id === c.provider);
  const manual = provider?.type === 'manual';
  const set = (patch: Partial<Contestant>) =>
    setC((x) => {
      const next = { ...x, ...patch };
      if (isNew && !idTouched && (patch.label !== undefined || patch.provider !== undefined)) next.id = slugify(`${next.provider}-${next.label}`);
      return next;
    });
  const setOpt = (patch: Partial<ContestantOptions>) => setC((x) => ({ ...x, options: { ...(x.options ?? {}), ...patch } }));
  const setPrice = (patch: Partial<Contestant['pricing']>) => setC((x) => ({ ...x, pricing: { ...x.pricing, ...patch } }));
  const numOrU = (v: string) => (v === '' ? undefined : Number(v));

  const save = async () => {
    const errs: string[] = [];
    if (!c.id.trim()) errs.push('Id is required.');
    if (!c.label.trim()) errs.push('Label is required.');
    if (!c.provider) errs.push('Pick a provider.');
    if (!c.model.trim()) errs.push('Model id is required.');
    let extraBody: Record<string, unknown> | undefined;
    if (extra.trim()) {
      try {
        const v = JSON.parse(extra) as unknown;
        if (!v || typeof v !== 'object' || Array.isArray(v)) throw new Error('must be a JSON object');
        extraBody = v as Record<string, unknown>;
      } catch (e) {
        errs.push(`extraBody: ${(e as Error).message}`);
      }
    }
    setErrors(errs);
    if (errs.length) return;
    const options: ContestantOptions = { ...(c.options ?? {}), extraBody };
    for (const k of Object.keys(options) as Array<keyof ContestantOptions>) if (options[k] === undefined || (options[k] as unknown) === '') delete options[k];
    const body: Contestant = { ...toContestant(c), options: Object.keys(options).length ? options : undefined };
    setSaving(true);
    try {
      const saved = await api.saveContestant(body);
      toast.success(`${saved.label} saved.`);
      onSaved(saved);
    } catch (e) {
      const details = (e as { details?: unknown }).details;
      if (Array.isArray(details)) setErrors(details.map(String));
      toast.error(e, 'Could not save model');
    } finally {
      setSaving(false);
    }
  };

  const dl = `models-${c.provider}`;
  return (
    <Drawer
      open
      onClose={onCancel}
      width={720}
      title={isNew ? 'Add model' : `Edit ${initial.label}`}
      sub={isNew ? 'A contestant is one model plus one fixed configuration.' : <span className="mono">{c.id}</span>}
      foot={
        <>
          <button className="btn ghost" onClick={onCancel}>
            Cancel
          </button>
          <button className="btn primary" onClick={save} disabled={saving}>
            {saving ? 'Saving…' : isNew ? 'Add model' : 'Save changes'}
          </button>
        </>
      }
    >
      <div className="stack loose">
        {errors.length > 0 && (
          <Callout tone="bad">
            {errors.map((e) => (
              <div key={e}>{e}</div>
            ))}
          </Callout>
        )}
        {!isNew && (
          <Callout tone="info" icon={<Icon.Fingerprint />}>
            Changing the model id, options or provider changes this contestant’s config hash; its earlier results then stop counting toward the leaderboard.
          </Callout>
        )}
        <div className="form-grid">
          <Field label="Label" htmlFor="m-label" className="span-2">
            <input id="m-label" className="input" value={c.label} placeholder="Atlas-4 Ultra" onChange={(e) => set({ label: e.target.value })} />
          </Field>
          <Field label="Vendor" htmlFor="m-vendor" hint={manual ? 'The company behind the chat app — used to keep judges impartial.' : undefined}>
            <input id="m-vendor" className="input" value={c.vendor} onChange={(e) => set({ vendor: e.target.value })} />
          </Field>
          <Field label="Provider" htmlFor="m-provider">
            <select id="m-provider" className="select" value={c.provider} onChange={(e) => set({ provider: e.target.value })}>
              <option value="">Choose…</option>
              {providers.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.label}
                  {p.type !== 'manual' && p.apiKeyEnv && !p.hasKey ? ' (no key)' : ''}
                </option>
              ))}
            </select>
          </Field>
          <Field label="Model id" hint={manual ? 'Describe exactly what you tested (app, mode, date).' : 'Sent to the provider API.'} htmlFor="m-model" className="span-2">
            <input id="m-model" className="input mono" list={dl} value={c.model} onChange={(e) => set({ model: e.target.value })} />
            <datalist id={dl}>
              {(discovered[c.provider] ?? []).map((m) => (
                <option key={m} value={m} />
              ))}
            </datalist>
          </Field>
          <Field label="Contestant id" hint="Stable identifier; results are keyed by it." htmlFor="m-id" className="span-2">
            <input
              id="m-id"
              className="input mono"
              value={c.id}
              disabled={!isNew}
              onChange={(e) => {
                setIdTouched(true);
                set({ id: e.target.value });
              }}
            />
          </Field>
        </div>

        {manual && (
          <Callout tone="info" icon={<Icon.Copy />}>
            <strong>Manual (copy &amp; paste) model.</strong> Every prompt goes to the <em>Manual Inbox</em>; you paste it into the chat app and paste the reply back. Make each chatbot or product you test by hand its <strong>own model entry</strong> with the correct vendor
            (e.g. “Orbit Chat (web)” by Orbit Labs), so judges from the same company are excluded and results don’t mix.
          </Callout>
        )}

        <div className="field">
          <span className="label">Colour</span>
          <div className="row wrap" style={{ gap: 8 }}>
            <input type="color" className="color-input" value={c.color || '#3987e5'} onChange={(e) => set({ color: e.target.value })} aria-label="Pick a colour" />
            {SERIES_PALETTE.map((col) => (
              <button key={col} type="button" className={cx('swatch-btn', c.color.toLowerCase() === col && 'on', usedColors.includes(col) && 'used')} style={{ background: col }} aria-label={`Use colour ${col}`} title={usedColors.includes(col) ? `${col} (already used)` : col} onClick={() => set({ color: col })} />
            ))}
            <span className="mono muted" style={{ fontSize: '0.8rem' }}>
              {c.color}
            </span>
          </div>
          <span className="hint" style={{ fontSize: '0.78rem', color: 'var(--text-3)' }}>
            Suggested colours are a colour-blind-checked set; prefer one not already used.
          </span>
        </div>

        <div className="row">
          <Switch checked={c.enabled} onChange={(v) => set({ enabled: v })} label="Enabled" />
          <span>Enabled — appears in New Run</span>
        </div>

        {!manual && (
          <Fold title="Price" hint={`${fmtPricePerM(c.pricing.inputPerM)} in, ${fmtPricePerM(c.pricing.outputPerM)} out (US dollars per 1M tokens)`} open={isNew} className="mdl-group">
            <div className="form-grid">
              <Field label="Input">
                <input className="input tnum" type="number" step="any" min={0} value={c.pricing.inputPerM} onChange={(e) => setPrice({ inputPerM: Number(e.target.value) })} />
              </Field>
              <Field label="Output (incl. reasoning)">
                <input className="input tnum" type="number" step="any" min={0} value={c.pricing.outputPerM} onChange={(e) => setPrice({ outputPerM: Number(e.target.value) })} />
              </Field>
              <Field label="Cached input">
                <input className="input tnum" type="number" step="any" min={0} placeholder="= input" value={c.pricing.cachedInputPerM ?? ''} onChange={(e) => setPrice({ cachedInputPerM: numOrU(e.target.value) })} />
              </Field>
              <Field label="Cache write">
                <input className="input tnum" type="number" step="any" min={0} placeholder="= input" value={c.pricing.cacheWritePerM ?? ''} onChange={(e) => setPrice({ cacheWritePerM: numOrU(e.target.value) })} />
              </Field>
              <Field label="Source" className="span-2">
                <input className="input" placeholder="URL of the pricing page" value={c.pricing.source ?? ''} onChange={(e) => setPrice({ source: e.target.value || undefined })} />
              </Field>
              <Field label="Verified on" hint={c.pricing.verifiedAt ? undefined : 'Unverified prices are marked in amber.'} className="span-2">
                <div className="row">
                  <input className="input" type="date" value={c.pricing.verifiedAt ?? ''} onChange={(e) => setPrice({ verifiedAt: e.target.value || null })} />
                  <button type="button" className="btn sm" onClick={() => setPrice({ verifiedAt: new Date().toISOString().slice(0, 10) })}>
                    Today
                  </button>
                  <button type="button" className="btn sm ghost" onClick={() => setPrice({ verifiedAt: null })}>
                    Clear
                  </button>
                </div>
              </Field>
            </div>
          </Fold>
        )}

        {!manual && (
          <Fold title="What it can do, and settings" hint="thinking effort, images, limits" className="mdl-group">
            <div className="form-grid">
              <Field label="Reasoning effort" hint="Mapped per provider.">
                <select className="select" value={c.options?.effort ?? ''} onChange={(e) => setOpt({ effort: (e.target.value || undefined) as ContestantOptions['effort'] })}>
                  <option value="">provider default</option>
                  {EFFORTS.map((x) => (
                    <option key={x} value={x}>
                      {x}
                    </option>
                  ))}
                </select>
              </Field>
              <label className="check" style={{ alignSelf: 'end', paddingBottom: 8 }}>
                <input type="checkbox" checked={!!c.options?.supportsTemperature} onChange={(e) => setOpt({ supportsTemperature: e.target.checked })} /> Accepts temperature
              </label>
              <label className="check" style={{ alignSelf: 'end', paddingBottom: 8 }} title="Vision tests are skipped (not scored as 0) for models that don’t accept images">
                <input type="checkbox" checked={!!c.vision} onChange={(e) => set({ vision: e.target.checked })} /> Accepts images (vision tests)
              </label>
              <label className="check" style={{ alignSelf: 'end', paddingBottom: 8 }} title="The Gallery Masterpiece is skipped (not scored as 0) for models that can’t make pictures">
                <input type="checkbox" checked={!!c.imageOutput} onChange={(e) => set({ imageOutput: e.target.checked || undefined })} /> Makes images (The Gallery)
              </label>
              <label className="check" style={{ alignSelf: 'end', paddingBottom: 8 }} title="Picture-only models (e.g. gpt-image-1) are skipped on every text test">
                <input type="checkbox" checked={!!c.imageOnly} onChange={(e) => set({ imageOnly: e.target.checked || undefined })} /> Pictures only
              </label>
              <Field label="Temperature" hint={c.options?.supportsTemperature ? 'Overrides the harness default.' : 'Only sent when accepted.'}>
                <input className="input tnum" type="number" step={0.1} min={0} max={2} disabled={!c.options?.supportsTemperature} placeholder="harness default" value={c.options?.temperature ?? ''} onChange={(e) => setOpt({ temperature: numOrU(e.target.value) })} />
              </Field>
              <Field label="Max output tokens cap">
                <input className="input tnum" type="number" min={1} placeholder="none" value={c.options?.maxOutputTokensCap ?? ''} onChange={(e) => setOpt({ maxOutputTokensCap: numOrU(e.target.value) })} />
              </Field>
              <Field label="Context window">
                <input className="input tnum" type="number" min={1} placeholder="unknown" value={c.contextWindow ?? ''} onChange={(e) => set({ contextWindow: numOrU(e.target.value) })} />
              </Field>
              <Field label="extraBody (JSON)" hint="Deep-merged into every request body." error={extraErr ?? undefined} className="span-all">
                <textarea
                  className={cx('textarea mono', extraErr && 'invalid')}
                  rows={3}
                  placeholder='{ "top_p": 1 }'
                  value={extra}
                  onChange={(e) => {
                    setExtra(e.target.value);
                    if (!e.target.value.trim()) return setExtraErr(null);
                    try {
                      JSON.parse(e.target.value);
                      setExtraErr(null);
                    } catch (ex) {
                      setExtraErr((ex as Error).message);
                    }
                  }}
                />
              </Field>
            </div>
          </Fold>
        )}
        <Field label="Notes">
          <textarea className="textarea" rows={2} value={c.notes ?? ''} onChange={(e) => set({ notes: e.target.value || undefined })} />
        </Field>
      </div>
    </Drawer>
  );
}

function DiscoverDrawer({ provider, existing, onClose, onAdd }: { provider: ProviderView; existing: Set<string>; onClose: () => void; onAdd: (model: string, all: string[]) => void }) {
  const list = useAsync(() => api.providerModels(provider.id), [provider.id]);
  const [q, setQ] = useState('');
  const models = (list.data?.models ?? []).filter((m) => m.toLowerCase().includes(q.toLowerCase()));
  return (
    <Drawer open onClose={onClose} width={560} title={`Discover · ${provider.label}`} sub="The live list from this provider.">
      <div className="stack">
        <div className="search">
          <Icon.Search />
          <input className="input" placeholder="Filter models…" value={q} onChange={(e) => setQ(e.target.value)} aria-label="Filter models" data-autofocus />
        </div>
        {list.loading && !list.data ? (
          <SkeletonRows rows={6} h={40} />
        ) : list.error ? (
          <Callout tone="bad">{list.error.message}</Callout>
        ) : models.length === 0 ? (
          <div className="muted">No models found.</div>
        ) : (
          <ul className="mdl-discover">
            {models.map((m) => (
              <li key={m}>
                <span className="mono">{m}</span>
                <span className="spacer" />
                {existing.has(m) && <span className="muted nowrap">already added</span>}
                <button className="btn sm" onClick={() => onAdd(m, list.data?.models ?? [])}>
                  <Icon.Plus /> Add
                </button>
              </li>
            ))}
          </ul>
        )}
      </div>
    </Drawer>
  );
}

/** One model: the facts viewers ask about on the line, everything technical inside. */
function ModelRow({ c, provider, ping, onPing, onToggle, onEdit, onDelete }: { c: ContestantView; provider?: ProviderView; ping?: PingResult | 'loading'; onPing: () => void; onToggle: (v: boolean) => void; onEdit: () => void; onDelete: () => void }) {
  const [open, setOpen] = useState(false);
  const manual = c.providerType === 'manual';
  const needsKey = !manual && Boolean(provider?.apiKeyEnv);
  const traits = [c.vendor, manual && 'copy & paste', c.vision && 'sees images', c.imageOutput && (c.imageOnly ? 'only paints' : 'paints')].filter(Boolean).join(' · ');
  const life = lifecycleLine(c);
  const gone = isSwitchedOff(c);
  const picture = c.imageOnly ? imagePrice(c.imagePricing, c.imageOptions?.size ?? undefined, c.imageOptions?.quality ?? undefined) : null;
  const panel = `model-${c.id}`;
  return (
    <div className={cx('mdl-row', !c.enabled && 'off', open && 'open')}>
      <div className="mdl-line">
        <button type="button" className="mdl-main" aria-expanded={open} aria-controls={panel} onClick={() => setOpen((o) => !o)}>
          <ModelMonogram label={c.label} color={c.color} baseline={c.providerType === 'mock' && /random|baseline/i.test(c.id)} />
          <span className="mdl-name">
            <b>{c.label}</b>
            <span>
              {traits}
              {life && <span className="mdl-warn"> · {life}</span>}
              {!gone && needsKey && !c.hasKey && (
                <span className="mdl-warn" title={`${provider?.apiKeyEnv} is not set`} data-dev>
                  {' '}
                  · no API key
                </span>
              )}
              {!gone && !manual && !c.pricing?.verifiedAt && (
                <span className="mdl-warn" title="Nobody has checked this price, so costs may be wrong" data-dev>
                  {' '}
                  · price not verified
                </span>
              )}
            </span>
          </span>
          <Icon.ChevronDown className="mdl-chev" data-dev />
        </button>
        <span className="mdl-effort">{c.options?.effort ?? <span className="muted">default</span>}</span>
        <span className="mdl-price">{manual ? <span className="muted">free</span> : picture !== null ? '' : fmtPricePerM(c.pricing?.inputPerM)}</span>
        <span className="mdl-price">{manual ? '' : picture !== null ? `$${picture.toFixed(2)} a picture` : fmtPricePerM(c.pricing?.outputPerM)}</span>
        <span className="mdl-switch" data-dev>
          <Switch checked={c.enabled && !gone} disabled={gone} onChange={onToggle} label={`${c.enabled ? 'Disable' : 'Enable'} ${c.label}`} />
        </span>
      </div>
      {open && (
        <div className="mdl-body" id={panel} data-dev>
          <dl>
            <dt>Runs on</dt>
            <dd>
              {c.providerLabel || c.provider}
              {needsKey && (c.hasKey ? ' (key set)' : ' (key missing)')}
            </dd>
            <dt>Model id</dt>
            <dd className="mono">{c.model}</dd>
            <dt>Id in Gauntlet</dt>
            <dd className="mono">{c.id}</dd>
            {!manual && (
              <>
                <dt>Price checked</dt>
                <dd title={c.pricing?.source}>{c.pricing?.verifiedAt ? fmtDate(c.pricing.verifiedAt) : 'Not verified: costs may be wrong'}</dd>
              </>
            )}
            {c.imageOutput && (
              <>
                <dt>Pictures</dt>
                <dd>{c.imagePricing ? 'Per-image prices in config/models.json → imagePricing' : 'No per-image price set: billed by tokens'}</dd>
              </>
            )}
          </dl>
          <div className="mdl-acts">
            {!manual && (
              <button className="btn" onClick={onPing} disabled={ping === 'loading'} title="Send a tiny test request">
                <Icon.Zap /> {ping === 'loading' ? 'Checking…' : 'Check it answers'}
              </button>
            )}
            <button className="btn" onClick={onEdit}>
              <Icon.Edit /> Edit
            </button>
            <button className="btn ghost mdl-del" onClick={onDelete} aria-label={`Delete ${c.label}`}>
              Delete
            </button>
          </div>
          {ping && ping !== 'loading' && (
            <p className={cx('mdl-ping', ping.ok ? 'ok' : 'bad')} role="status">
              {ping.ok ? <Icon.Check /> : <Icon.Alert />}
              {ping.ok ? (
                <span>
                  It answered “{ping.text}” in {fmtMs(ping.totalMs)}.{' '}
                  <span className="muted tnum">
                    First word after {fmtMs(ping.ttftMs)} · {fmtTokens(ping.usage?.inputTokens)} tokens in, {fmtTokens(ping.usage?.outputTokens)} out · cost {fmtCost(ping.costUsd)}
                  </span>
                </span>
              ) : (
                <span>{ping.error}</span>
              )}
            </p>
          )}
        </div>
      )}
    </div>
  );
}

export default function ModelsPage() {
  useViewerCaption('The contestants: every AI model in the lab, who makes it and what it costs per million tokens of text.', 'API keys are read from the environment and never shown');
  const { meta, reload: reloadMeta } = useMeta();
  const toast = useToast();
  const list = useAsync<ContestantView[]>(() => api.contestants(), []);
  const providers = useMemo(() => meta?.providers ?? [], [meta]);
  const [editing, setEditing] = useState<{ c: Contestant; isNew: boolean } | null>(null);
  const [discover, setDiscover] = useState<ProviderView | null>(null);
  const [discovered, setDiscovered] = useState<Record<string, string[]>>({});
  const [pings, setPings] = useState<Record<string, PingResult | 'loading'>>({});
  const [confirm, setConfirm] = useState<ContestantView | null>(null);
  const cons = list.data ?? [];
  const usedColors = cons.map((c) => c.color.toLowerCase());

  const nextColor = () => SERIES_PALETTE.find((c) => !usedColors.includes(c)) ?? SERIES_PALETTE[cons.length % SERIES_PALETTE.length];

  const blank = (provider = providers.find((p) => p.type !== 'mock')?.id ?? '', model = ''): Contestant => {
    const p = providers.find((x) => x.id === provider);
    return {
      id: model ? slugify(`${provider}-${model}`) : '',
      label: model,
      vendor: p?.type === 'manual' ? '' : p?.label ?? '',
      provider,
      model,
      color: nextColor(),
      enabled: true,
      pricing: { inputPerM: 0, outputPerM: 0, verifiedAt: null },
    };
  };

  const toggle = async (c: ContestantView, enabled: boolean) => {
    list.setData((xs) => (xs ?? []).map((x) => (x.id === c.id ? { ...x, enabled } : x)));
    try {
      const saved = await api.saveContestant({ ...toContestant(c), enabled });
      list.setData((xs) => (xs ?? []).map((x) => (x.id === c.id ? saved : x)));
    } catch (e) {
      list.setData((xs) => (xs ?? []).map((x) => (x.id === c.id ? c : x)));
      toast.error(e, 'Could not update');
    }
  };

  const ping = async (c: ContestantView) => {
    setPings((p) => ({ ...p, [c.id]: 'loading' }));
    try {
      const r = await api.ping(c.id);
      setPings((p) => ({ ...p, [c.id]: r }));
    } catch (e) {
      setPings((p) => ({ ...p, [c.id]: { ok: false, error: (e as Error).message } }));
    }
  };

  const remove = async () => {
    if (!confirm) return;
    try {
      await api.deleteContestant(confirm.id);
      list.setData((xs) => (xs ?? []).filter((x) => x.id !== confirm.id));
      toast.success(`Removed ${confirm.label}.`);
    } catch (e) {
      toast.error(e, 'Could not delete');
    } finally {
      setConfirm(null);
    }
  };

  const missingKeys = providers.filter((p) => p.type !== 'manual' && p.type !== 'mock' && p.apiKeyEnv && !p.hasKey);

  const gone = cons.filter((c) => isSwitchedOff(c));
  const live = cons.filter((c) => !isSwitchedOff(c));
  const on = live.filter((c) => c.enabled).length;
  const row = (c: ContestantView) => (
    <ModelRow key={c.id} c={c} provider={providers.find((x) => x.id === c.provider)} ping={pings[c.id]} onPing={() => void ping(c)} onToggle={(v) => void toggle(c, v)} onEdit={() => setEditing({ c: toContestant(c), isNew: false })} onDelete={() => setConfirm(c)} />
  );

  return (
    <div className="page dk-page">
      <PageHead
        title="Models"
        sub="The AI models that can take part. Switch one off to leave it out of new runs."
        actions={
          <button className="btn primary" onClick={() => setEditing({ c: blank(), isNew: true })}>
            <Icon.Plus /> Add model
          </button>
        }
      />

      {list.loading && !list.data ? (
        <div className="card pad">
          <SkeletonRows rows={6} h={46} />
        </div>
      ) : list.error && !list.data ? (
        <ErrorState error={list.error} onRetry={list.reload} />
      ) : cons.length === 0 ? (
        <section className="card">
          <Empty
            icon={<Icon.Cpu />}
            title="No models yet"
            actions={
              <button className="btn primary" onClick={() => setEditing({ c: blank(), isNew: true })}>
                <Icon.Plus /> Add model
              </button>
            }
          >
            Add a model by hand, or use “Discover models” on a provider below.
          </Empty>
        </section>
      ) : (
        <section aria-label="Models" className="mdl-section">
          <div className="mdl-cols" aria-hidden="true">
            <span>
              <b className="tnum">{on}</b> of {live.length} switched on
            </span>
            <span>Thinking</span>
            <span title="US dollars per 1M tokens of text">Reading, 1M tokens</span>
            <span title="US dollars per 1M tokens of text">Writing, 1M tokens</span>
            <span />
          </div>
          <div className="card mdl-list">
            {live.map(row)}
          </div>
          {gone.length > 0 && (
            <div className="mdl-gone">
              <Fold title="Gone" hint={`${gone.length} switched off by their makers. Old results stay; new runs aren’t possible.`}>
                <div className="card mdl-list">{gone.map(row)}</div>
              </Fold>
            </div>
          )}
        </section>
      )}

      {providers.length > 0 && (list.data || list.error) && (
      <div className="dk-folds" data-dev>
        <Fold title="Where the models run" hint={missingKeys.length ? `${missingKeys.length} of ${providers.length} providers ${missingKeys.length === 1 ? 'has' : 'have'} no key` : `${providers.length} providers`} open={cons.length === 0}>
          <div className="mdl-prov-head">
            <p>
              API keys are never shown here. Add them on the <Link to="/keys">API keys page</Link>, or set them as environment variables on the machine running the server and restart it.
              {missingKeys.length > 0 && (
                <>
                  {' '}
                  Missing: {missingKeys.map((p) => p.apiKeyEnv).join(', ')} (e.g. <code>export {missingKeys[0].apiKeyEnv}=…</code> before <code>npm run serve</code>).
                </>
              )}
            </p>
            <button className="btn sm" onClick={reloadMeta}>
              <Icon.Refresh /> Re-check keys
            </button>
          </div>
          <ul className="mdl-provs">
            {providers.map((p) => (
              <li key={p.id}>
                <span className="mdl-prov-name">
                  <b>{p.label}</b>
                  <span className="mono">
                    {[p.id, p.type === 'manual' ? 'copy & paste' : p.type, p.baseUrl, p.apiKeyEnv, p.maxConcurrency && `up to ${p.maxConcurrency} at once`].filter(Boolean).join(' · ')}
                  </span>
                </span>
                <KeyStatus p={p} />
                <span className="mdl-prov-act">
                  {p.type === 'manual' ? (
                    <button className="btn sm" onClick={() => setEditing({ c: blank(p.id), isNew: true })}>
                      <Icon.Plus /> Add a chatbot
                    </button>
                  ) : p.type !== 'mock' ? (
                    <button className="btn sm" onClick={() => setDiscover(p)} disabled={!p.hasKey && !!p.apiKeyEnv} title={!p.hasKey && p.apiKeyEnv ? 'Set the API key first' : 'List available models'}>
                      <Icon.Search /> Discover models
                    </button>
                  ) : null}
                </span>
              </li>
            ))}
          </ul>
        </Fold>
      </div>
      )}

      {editing && (
        <ContestantForm
          initial={editing.c}
          isNew={editing.isNew}
          providers={providers}
          discovered={discovered}
          usedColors={usedColors}
          onCancel={() => setEditing(null)}
          onSaved={(saved) => {
            list.setData((xs) => {
              const arr = xs ?? [];
              return arr.some((x) => x.id === saved.id) ? arr.map((x) => (x.id === saved.id ? saved : x)) : [...arr, saved];
            });
            setEditing(null);
          }}
        />
      )}
      {discover && (
        <DiscoverDrawer
          provider={discover}
          existing={new Set(cons.filter((c) => c.provider === discover.id).map((c) => c.model))}
          onClose={() => setDiscover(null)}
          onAdd={(model, all) => {
            setDiscovered((d) => ({ ...d, [discover.id]: all }));
            setEditing({ c: blank(discover.id, model), isNew: true });
            setDiscover(null);
          }}
        />
      )}
      <ConfirmDialog
        open={!!confirm}
        danger
        title={`Delete ${confirm?.label ?? 'model'}?`}
        confirmLabel="Delete model"
        onCancel={() => setConfirm(null)}
        onConfirm={remove}
        body="The contestant is removed from config. Past run results keep their snapshot, but it will no longer appear in New Run or the combined leaderboard."
      />
    </div>
  );
}
