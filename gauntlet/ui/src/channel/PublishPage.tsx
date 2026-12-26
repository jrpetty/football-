/** Publish — export the public leaderboard website and set the channel branding. */
import { useEffect, useState } from 'react';
import { api } from '../api.ts';
import { useAsync } from '../hooks.ts';
import { useToast, useViewerCaption } from '../context.tsx';
import { Card, CopyButton, ErrorState, Field, PageHead, SkeletonRows, Switch, cx } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import { fmtBytes } from '../format.ts';
import { channelApi, previewUrl, zipUrl, type PublishResult, type SiteConfig } from './channelApi.ts';
import './channel.css';

type Draft = Omit<SiteConfig, 'suites'>;

type FieldDef = { k: keyof Draft; label: string; hint?: string; placeholder?: string };
const FIELDS: FieldDef[] = [
  { k: 'channelName', label: 'Channel name' },
  { k: 'tagline', label: 'Tagline' },
  { k: 'youtubeUrl', label: 'YouTube channel', placeholder: 'https://www.youtube.com/@yourchannel' },
];
const MORE_FIELDS: FieldDef[] = [
  { k: 'logo', label: 'Logo', hint: 'A picture in the gauntlet folder, or an https:// link.', placeholder: 'config/logo.png' },
  { k: 'siteUrl', label: 'Website address', hint: 'Once it is online. Shown in the footer.', placeholder: 'https://yourname.github.io/leaderboard' },
  { k: 'submissionFormUrl', label: 'Viewer question form', hint: 'Adds a “Submit a question” page.', placeholder: 'https://forms.gle/…' },
  { k: 'footerNote', label: 'Small print', placeholder: 'Independent and unsponsored.' },
];

export default function PublishPage() {
  const toast = useToast();
  const data = useAsync(() => Promise.all([channelApi.site(), api.suites()]), []);
  const [draft, setDraft] = useState<SiteConfig | null>(null);
  const [suites, setSuites] = useState<string[]>([]);
  const [zip, setZip] = useState(false);
  const [busy, setBusy] = useState<'save' | 'publish' | null>(null);
  const [result, setResult] = useState<PublishResult | null>(null);
  useEffect(() => {
    if (data.data && !draft) {
      setDraft(data.data[0]);
      setSuites(data.data[0].suites.filter((s) => data.data![1].some((x) => x.id === s)));
    }
  }, [data.data, draft]);
  useViewerCaption('Exporting the public leaderboard website: plain files anyone can host for free, with every result, test description and price, and nothing that is kept private.');

  if (data.error) return <div className="page"><ErrorState error={data.error} onRetry={data.reload} /></div>;
  if (!data.data || !draft) return <div className="page"><SkeletonRows rows={10} /></div>;
  const allSuites = data.data[1];
  const saved = data.data[0];
  const dirty = JSON.stringify({ ...draft, suites }) !== JSON.stringify(saved);

  const save = async () => {
    setBusy('save');
    try {
      const next = await channelApi.saveSite({ ...draft, suites });
      data.setData([next, allSuites]);
      setDraft(next);
      toast.success('Saved');
    } catch (e) {
      toast.error(e);
    } finally {
      setBusy(null);
    }
  };
  const publish = async () => {
    setBusy('publish');
    try {
      if (dirty) {
        const next = await channelApi.saveSite({ ...draft, suites });
        data.setData([next, allSuites]);
      }
      const r = await channelApi.publish(suites, zip);
      setResult(r);
      toast.success(`${r.pages.length}+ pages written`, 'Website exported');
    } catch (e) {
      toast.error(e, 'Export failed');
    } finally {
      setBusy(null);
    }
  };
  const input = (f: FieldDef) => (
    <Field key={f.k} label={f.label} hint={f.hint}>
      <input className="input" value={String(draft[f.k] ?? '')} placeholder={f.placeholder} onChange={(e) => setDraft({ ...draft, [f.k]: e.target.value })} />
    </Field>
  );
  const toggleSuite = (id: string) => setSuites((s) => (s.includes(id) ? s.filter((x) => x !== id) : [...s, id]));

  return (
    <div className="page ch-page">
      <PageHead
        title="Publish your leaderboard"
        sub="A website of your results that you can put online for free."
        actions={
          <button className="btn primary" onClick={() => void publish()} disabled={busy !== null || suites.length === 0}>
            <Icon.Upload /> {busy === 'publish' ? 'Making it…' : 'Make the website'}
          </button>
        }
      />

      {result && (
        <Card className="ch-result" title="Your website is ready">
          <p className="ch-lead">
            {result.pages.length} pages, {fmtBytes(result.bytes)}. {result.suites.map((s) => `${s.name}: ${s.models} models, ${s.tests} tests`).join('. ')}. {result.hiddenTests + result.withheldPrompts > 0 && `Kept private: ${result.hiddenTests} held-out tests and ${result.withheldPrompts} prompts.`}
          </p>
          <div className="row wrap" style={{ gap: 8 }}>
            <a className="btn" href={previewUrl()} target="_blank" rel="noreferrer">
              <Icon.External /> Look at it
            </a>
            <a className="btn" href={zipUrl(suites)} download>
              <Icon.Download /> Download as .zip
            </a>
          </div>
          <div className="ch-folder">
            <span className="muted">Folder</span>
            <code>{result.outDir}</code>
            <CopyButton text={result.outDir} label="Copy path" />
          </div>
          {result.zipPath && (
            <div className="ch-folder">
              <span className="muted">Zip</span>
              <code>{result.zipPath}</code>
              <CopyButton text={result.zipPath} label="Copy path" />
            </div>
          )}
          {result.warnings.length > 0 && (
            <ul className="ch-warnings">
              {result.warnings.map((w) => (
                <li key={w}>
                  <Icon.Alert /> {w}
                </li>
              ))}
            </ul>
          )}
        </Card>
      )}

      <Card title="Leaderboards to include">
        <div className="chip-list">
          {allSuites.map((s) => (
            <button key={s.id} type="button" className={cx('toggle-chip', suites.includes(s.id) && 'on')} aria-pressed={suites.includes(s.id)} onClick={() => toggleSuite(s.id)}>
              {suites.includes(s.id) && <Icon.Check />}
              {s.name}
            </button>
          ))}
        </div>
        <p className="muted small" style={{ margin: '16px 0 0' }}>
          Each gets its own tab, with a page for every model and test. Answer keys, private tests, your notes and API settings are never published.
        </p>
      </Card>

      <Card
        title="Your channel"
        tools={
          <button className="btn sm" disabled={!dirty || busy !== null} onClick={() => void save()}>
            {busy === 'save' ? 'Saving…' : 'Save'}
          </button>
        }
      >
        <div className="form-grid ch-form">
          {FIELDS.map(input)}
          <Field label="Colour">
            <span className="row" style={{ gap: 8 }}>
              <input type="color" className="ch-color" value={draft.accentColor} onChange={(e) => setDraft({ ...draft, accentColor: e.target.value.toUpperCase() })} aria-label="Pick a colour" />
              <input className="input" value={draft.accentColor} onChange={(e) => setDraft({ ...draft, accentColor: e.target.value })} style={{ maxWidth: 130 }} aria-label="Colour code" />
            </span>
          </Field>
        </div>
        <details className="ch-inline">
          <summary>
            <Icon.ChevronDown /> Logo, address and small print
          </summary>
          <div className="form-grid ch-form">{MORE_FIELDS.map(input)}</div>
          <div className="row" style={{ gap: 10, marginTop: 16 }}>
            <Switch checked={zip} onChange={setZip} label="Also make a .zip" />
            <span>Also make a .zip</span>
          </div>
        </details>
      </Card>

      <Card title="Put it online, free">
        <div className="ch-online">
          <div>
            <h3>Netlify Drop, 2 minutes</h3>
            <p>
              Open app.netlify.com/drop and drag the <code>site</code> folder onto the page.
            </p>
          </div>
          <div>
            <h3>GitHub Pages</h3>
            <p>
              Make a repository, upload what is inside the <code>site</code> folder, then Settings, Pages, “Deploy from a branch”.
            </p>
          </div>
        </div>
        <p className="muted small" style={{ margin: '16px 0 0' }}>
          Step by step for Windows: docs/PUBLISHING.md
        </p>
      </Card>
    </div>
  );
}
