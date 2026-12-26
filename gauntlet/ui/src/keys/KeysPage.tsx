/** API keys: one paste box (the company is detected, the key checked for free and saved) and one calm list of companies. First run shows a 3-step welcome. No files, no restart. */
import { useEffect, useState } from 'react';
import { useAsync } from '../hooks.ts';
import { useToast, useViewerCaption } from '../context.tsx';
import { ErrorState, PageHead, SkeletonRows, cx } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import { Link, useRoute } from '../router.tsx';
import { OpenRouterPanel, PasteBox, StorageNote, Welcome } from './EasySetup.tsx';
import { keysApi, type KeyCheck, type KeyGuide, type KeyStatus, type Storage } from './keysApi.ts';
import '../styles/desk.css';
import './keys.css';
import './easy-setup.css';

export default function KeysPage() {
  const data = useAsync(() => Promise.all([keysApi.list(), keysApi.setup()]), []);
  const { query } = useRoute();
  const [welcome, setWelcome] = useState<boolean | null>(null);
  const [savedNow, setSavedNow] = useState(false);
  const [orReload, setOrReload] = useState(0);
  useViewerCaption('Connecting AI companies: paste a key, Gauntlet works out whose it is, checks it for free and keeps it on this computer.');
  // The welcome shows when the page opens with no key saved (or with ?welcome=1), and stays until the page is left.
  useEffect(() => {
    if (welcome === null && data.data) setWelcome(query.get('welcome') === '1' || !data.data[0].keys.some((k) => k.set));
  }, [data.data, welcome, query]);

  if (data.error) return <div className="page"><ErrorState error={data.error} onRetry={data.reload} /></div>;
  if (!data.data || welcome === null) return <div className="page"><SkeletonRows rows={8} /></div>;

  const [list, setup] = data.data;
  const keys = list.keys;
  const storage = list.storage ?? setup.storage;
  const update = (next: KeyStatus) => data.setData([{ ...list, keys: keys.map((k) => (k.providerId === next.providerId ? next : k)) }, setup]);
  const onSaved = () => {
    setSavedNow(true);
    setOrReload((n) => n + 1);
    data.reload();
  };
  const connected = keys.filter((k) => k.set);
  const ready = setup.ready ?? connected.reduce((n, k) => n + k.models.length, 0);
  const onlyOne = connected.length === 1 && connected[0]!.providerId !== 'openrouter';

  return (
    <div className="page dk-page keys-page">
      {welcome ? (
        <>
          <PageHead title="Welcome to Gauntlet" sub="You need one API key: a password that lets Gauntlet ask AI models questions on your account. It takes about five minutes." />
          <Welcome keys={keys} guides={setup.guides} onSaved={onSaved} done={savedNow || connected.length > 0} />
        </>
      ) : (
        <>
          <PageHead title="API keys" sub="Connect an AI company once and its models are ready to test. Keys stay on this computer." />
          <PasteBox keys={keys} onSaved={onSaved} />
        </>
      )}

      <section className="kl-section" aria-labelledby="kl-title">
        <div className="kl-title">
          <h2 id="kl-title">{welcome ? 'All companies' : 'Companies'}</h2>
          <p>
            <b className="tnum">{connected.length}</b> connected · <b className="tnum">{ready}</b> {ready === 1 ? 'model' : 'models'} ready to test
          </p>
        </div>
        <KeyList keys={keys} guides={setup.guides} onChange={update} />
        {!welcome && (
          <p className="kl-next">
            {connected.length === 0 && <>Start with one key. OpenRouter is the easiest: one key reaches Claude, GPT, Gemini, Grok and DeepSeek.</>}
            {onlyOne && (
              <>
                Add <b>one more company</b> too (or an OpenRouter key): the AI judges never mark their own company’s models, so judge-scored tests (Honesty, games, drawings, debates) need at least two.
              </>
            )}
            {connected.length > 0 && !onlyOne && (
              <>
                You’re set up. Next: <Link to="/costs">check what a run costs</Link>, then <Link to="/run/new">start one</Link> with a spending cap.
              </>
            )}
          </p>
        )}
      </section>

      <OpenRouterPanel reloadKey={orReload} />
      <SafetyNotes storage={storage} />
    </div>
  );
}

/** Where keys live and who can see them. Always visible: it is the promise the page makes. */
function SafetyNotes({ storage }: { storage: Storage | undefined }) {
  return (
    <section className="kl-safety" aria-label="How your keys are kept">
      <Icon.Lock />
      <div>
        <StorageNote storage={storage} />
        <p>
          <b>Keep keys secret.</b> Anyone with a key can spend your credit. Gauntlet never shows a full key again after you save it, never sends it anywhere except that company’s own API, and only accepts key changes from this computer. The paste box hides what you paste, so it’s safe on camera. If a key leaks, delete it on the company’s site and make a new one.
        </p>
      </div>
    </section>
  );
}

/** Connected companies first, then the easiest one to add, then the rest; ones with no models wait behind a button. */
function KeyList({ keys, guides, onChange }: { keys: KeyStatus[]; guides: KeyGuide[]; onChange: (k: KeyStatus) => void }) {
  const guide = (id: string) => guides.find((g) => g.providerId === id);
  // Fixed when the page opens, so a row doesn't jump away while you are working in it.
  const [order] = useState(() => {
    const rank = (k: KeyStatus) => (k.set ? 0 : guide(k.providerId)?.recommended ? 1 : k.models.length ? 2 : 3);
    return [...keys].sort((a, b) => rank(a) - rank(b)).map((k) => ({ id: k.providerId, extra: rank(k) === 3 }));
  });
  const [showAll, setShowAll] = useState(false);
  const extra = order.filter((o) => o.extra);
  const rows = order.filter((o) => showAll || !o.extra).flatMap((o) => keys.find((k) => k.providerId === o.id) ?? []);
  return (
    <div className="card kl">
      {rows.map((k) => (
        <KeyRow key={k.providerId} k={k} guide={guide(k.providerId)} onChange={onChange} />
      ))}
      {extra.length > 0 && (
        <button type="button" className="kl-more" onClick={() => setShowAll((v) => !v)} aria-expanded={showAll}>
          {showAll ? 'Show fewer' : `${extra.length} more: ${extra.map((o) => keys.find((k) => k.providerId === o.id)?.label).join(', ')}`}
        </button>
      )}
    </div>
  );
}

function KeyRow({ k, guide, onChange }: { k: KeyStatus; guide?: KeyGuide; onChange: (k: KeyStatus) => void }) {
  const toast = useToast();
  const [open, setOpen] = useState(false);
  const [value, setValue] = useState('');
  const [reveal, setReveal] = useState(false);
  const [replacing, setReplacing] = useState(false);
  const [busy, setBusy] = useState<null | 'save' | 'test' | 'send' | 'remove'>(null);
  const [check, setCheck] = useState<KeyCheck | null>(null);
  const [warning, setWarning] = useState<string | undefined>();

  const save = async () => {
    setBusy('save');
    setCheck(null);
    try {
      const r = await keysApi.save(k.providerId, value);
      onChange(r.status);
      setCheck(r.saved === false ? { ...r.check, error: `${r.check.error ?? 'The provider rejected this key.'} It was not saved.` } : r.check);
      setWarning(r.warning);
      if (r.saved === false) return; // keep the pasted text so it can be fixed
      setValue('');
      setReplacing(false);
      if (r.check.ok) toast.success(`${k.label} key saved and working`);
      else toast.success(`${k.label} key saved (it couldn’t be checked right now)`);
    } catch (e) {
      toast.error(e);
    } finally {
      setBusy(null);
    }
  };
  const test = async (send: boolean) => {
    setBusy(send ? 'send' : 'test');
    try {
      setCheck(await keysApi.test(k.providerId, send));
    } catch (e) {
      toast.error(e);
    } finally {
      setBusy(null);
    }
  };
  const remove = async () => {
    if (!window.confirm(`Remove the ${k.label} key from this computer?`)) return;
    setBusy('remove');
    try {
      const r = await keysApi.remove(k.providerId);
      onChange(r.status);
      setCheck(null);
      setWarning(undefined);
      setReplacing(false);
    } catch (e) {
      toast.error(e);
    } finally {
      setBusy(null);
    }
  };

  const state = !k.set ? 'missing' : check && !check.ok ? 'failing' : 'ok';
  const editing = !k.set || replacing;
  const url = guide?.url ?? k.getKeyUrl;
  const panel = `key-${k.providerId}`;
  return (
    <div className={cx('kr', open && 'open')}>
      <button type="button" className="kr-head" aria-expanded={open} aria-controls={panel} onClick={() => setOpen((v) => !v)}>
        <span className="kr-name">
          <b>{k.label}</b>
          <span>
            {k.models.length
              ? k.models.map((m) => m.label).join(', ')
              : guide?.recommended
                ? 'The easiest start: one key for every AI, on one bill'
                : 'No models set up yet (add them on the Models page)'}
          </span>
        </span>
        {k.masked && <code className="kr-mask">{k.masked}</code>}
        <span className={cx('kr-state', `is-${state}`)}>
          {state === 'ok' && <Icon.Check />}
          {state === 'failing' && <Icon.Alert />}
          {state === 'ok' ? 'Connected' : state === 'failing' ? 'Not working' : 'Not connected'}
        </span>
        <Icon.ChevronDown className="kr-chev" />
      </button>

      {open && (
        <div className="kr-body" id={panel}>
          {k.set && !replacing && (
            <>
              <p className="kr-src">
                Your key <code>{k.masked}</code> is {k.source === 'system' ? 'set outside Gauntlet (system environment)' : 'saved on this computer'}.
              </p>
              <div className="kr-actions">
                <button type="button" className="btn" onClick={() => test(false)} disabled={busy !== null}>
                  {busy === 'test' ? 'Checking…' : 'Check key (free)'}
                </button>
                <button type="button" className="btn" onClick={() => test(true)} disabled={busy !== null || k.models.length === 0} title="Sends “Reply with one word: pong” to the cheapest model: a fraction of a cent">
                  {busy === 'send' ? 'Sending…' : 'Send a test message (< 1¢)'}
                </button>
                <button type="button" className="btn ghost" onClick={() => setReplacing(true)} disabled={busy !== null}>
                  Replace
                </button>
                {k.source === 'file' && (
                  <button type="button" className="btn ghost kr-remove" onClick={remove} disabled={busy !== null}>
                    Remove
                  </button>
                )}
              </div>
            </>
          )}

          {editing && (
            <>
              <ol className="kr-steps">
                {guide ? guide.steps.map((s) => <li key={s}>{s}</li>) : k.steps ? <li>{k.steps}</li> : !url && <li>Create a key on {k.label}’s website.</li>}
              </ol>
              {guide?.credit && <p className="kr-credit">{guide.credit}</p>}
              <div className="kr-actions">
                {url && (
                  <a className="btn" href={url} target="_blank" rel="noreferrer noopener">
                    Get {/^([AEIOU]|x[A-Z])/.test(k.label) ? 'an' : 'a'} {k.label} key <Icon.External />
                  </a>
                )}
                {guide?.creditUrl && (
                  <a className="btn ghost" href={guide.creditUrl} target="_blank" rel="noreferrer noopener">
                    Add credit <Icon.External />
                  </a>
                )}
              </div>
              <form
                className="kr-form"
                onSubmit={(e) => {
                  e.preventDefault();
                  if (value.trim()) void save();
                }}
              >
                <input
                  className="input tnum"
                  type={reveal ? 'text' : 'password'}
                  value={value}
                  onChange={(e) => setValue(e.target.value)}
                  placeholder={`Paste your ${k.label} key`}
                  autoComplete="off"
                  spellCheck={false}
                  aria-label={`${k.label} API key`}
                />
                <button type="button" className="btn ghost" onClick={() => setReveal((v) => !v)} aria-pressed={reveal}>
                  {reveal ? 'Hide' : 'Show'}
                </button>
                <button type="submit" className="btn" disabled={!value.trim() || busy !== null}>
                  {busy === 'save' ? 'Saving & checking…' : 'Save'}
                </button>
                {k.set && (
                  <button type="button" className="btn ghost" onClick={() => { setReplacing(false); setValue(''); }}>
                    Cancel
                  </button>
                )}
              </form>
            </>
          )}

          {warning && <div className="kr-result warn"><Icon.Alert /> {warning}</div>}
          {check && (
            <div className={cx('kr-result', check.ok ? 'good' : 'bad')} role="status">
              {check.ok ? <Icon.Check /> : <Icon.Alert />}
              <span>
                {check.ok
                  ? check.text !== undefined
                    ? <>Test message answered: “{check.text.trim().slice(0, 40)}”{check.totalMs ? ` in ${(check.totalMs / 1000).toFixed(1)} s` : ''}{check.costUsd !== undefined ? `, cost $${check.costUsd.toFixed(4)}` : ''}.</>
                    : <>Key works. {check.models ? `${check.models} models visible.` : ''} This check was free.</>
                  : <>{check.error}</>}
              </span>
            </div>
          )}
        </div>
      )}
    </div>
  );
}
