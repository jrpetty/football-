/**
 * Content agent (#/content): the one message that links the owner's writing assistant to Gauntlet, and the finished
 * runs waiting for it. Everything technical (folder, command, web address) stays closed underneath.
 */
import { useEffect, useState } from 'react';
import { api } from '../api.ts';
import { copyText, useAsync } from '../hooks.ts';
import { useToast, useViewerCaption } from '../context.tsx';
import { Card, CopyButton, Empty, ErrorState, Field, LoadingPage, PageHead, Switch } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import { fmtDate } from '../format.ts';
import { Link, pathOf } from '../router.tsx';
import { Fold } from '../pages/Fold.tsx';
import { runMessage } from '../../../src/content/message.ts';
import type { ContentStatus } from '../../../src/content/pack.ts';
import './content.css';

function CopyLine({ label, text }: { label: string; text: string }) {
  return (
    <div className="ca-line">
      <span className="ca-line-l">{label}</span>
      <pre>{text}</pre>
      <CopyButton text={text} label={`Copy ${label.toLowerCase()}`} iconOnly />
    </div>
  );
}

export default function ContentPage() {
  useViewerCaption('Finished runs, ready to become videos and posts.');
  const toast = useToast();
  const state = useAsync<ContentStatus>(() => api.content(), []);
  const [copied, setCopied] = useState(false);
  const [folder, setFolder] = useState<string | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const s = state.data;
  // Pictures take a few seconds a run: follow along until they are done.
  const { reload } = state;
  useEffect(() => {
    if (!s?.saving) return;
    const t = window.setTimeout(reload, 2500);
    return () => window.clearTimeout(t);
  }, [s, reload]);
  if (state.loading && !s) return <LoadingPage />;
  if (!s) return <ErrorState error={state.error ?? new Error('No answer')} onRetry={state.reload} title="Couldn’t open this page" />;

  const copyMain = async () => {
    if (!(await copyText(s.message))) return toast.error(new Error('Open “Read the message” below and copy it by hand.'), 'Your browser blocked copying');
    setCopied(true);
    window.setTimeout(() => setCopied(false), 4000);
  };
  const change = async (patch: { auto?: boolean; folder?: string }) => {
    setBusy(true);
    setProblem(null);
    try {
      state.setData(await api.contentSettings(patch));
      if (patch.folder !== undefined) {
        setFolder(null);
        toast.success('Copy the message again so your content agent knows the new folder.', 'Folder changed');
      }
    } catch (e) {
      setProblem((e as Error).message);
    } finally {
      setBusy(false);
    }
  };
  const draft = folder ?? s.folder;

  return (
    <div className="page ca-page dk-page">
      <PageHead title="Content agent" sub="Link the AI chat that writes your videos and posts. You do this once." />

      <Card className="ca-link">
        <ol className="ca-steps">
          <li>
            <h2>Copy this message</h2>
            <button type="button" className="btn primary" onClick={() => void copyMain()}>
              {copied ? <Icon.Check /> : <Icon.Copy />} {copied ? 'Copied' : 'Copy the message'}
            </button>
          </li>
          <li>
            <h2>Paste it into your content agent’s chat</h2>
            <p>It sets itself up and tells you when it’s done.</p>
          </li>
          <li>
            <h2>Run tests as usual</h2>
            <p>Each finished run is saved for it with the facts, title ideas, a script and thumbnails.</p>
          </li>
        </ol>
        <p className="ca-safe">
          <Icon.Lock /> The link can’t spend money, start a run or show your API keys. Your agent is told to show you every draft first.
        </p>
        <Fold title="Read the message">
          <pre className="ca-message">{s.message}</pre>
        </Fold>
      </Card>

      <section className="ca-packs" aria-label="Saved runs">
        <h2>Saved for your agent</h2>
        {s.packs.length ? (
          <ul className="card ca-list">
            {s.packs.map((p) => (
              <li key={p.runId}>
                <div className="ca-main">
                  <Link to={pathOf('studio', p.runId)}>{p.name}</Link>
                  <span>{p.headline}</span>
                  {!p.ready && (
                    <span className="ca-why">
                      <Icon.Alert /> Not ready to post. {p.problems.join(' ')}
                    </span>
                  )}
                </div>
                <span className="ca-when tnum">
                  {p.finishedAt ? fmtDate(p.finishedAt) : ''}
                  {p.images > 0 && <span>{p.images} pictures</span>}
                </span>
                <CopyButton text={runMessage(p, p.path)} label="Copy message for this run" small={false} />
              </li>
            ))}
          </ul>
        ) : (
          <div className="card">
            <Empty icon={<Icon.Inbox />} title={s.saving ? 'Saving your latest runs…' : 'Nothing saved yet'}>
              {s.saving ? 'The pictures take a few seconds each.' : s.auto ? 'Your next finished run with a real AI model appears here by itself.' : 'Saving is switched off below.'}
            </Empty>
          </div>
        )}
        {s.unsaved > 0 && !s.saving && (
          <p className="ca-more">
            {s.unsaved} older {s.unsaved === 1 ? 'run isn’t' : 'runs aren’t'} saved. Open one in <Link to="/studio">Studio</Link> and press “Copy for my content agent”.
          </p>
        )}
      </section>

      <div className="dk-folds">
        <Fold title="Where they are saved" hint={s.folder} open={problem !== null}>
          <div className="ca-auto">
            <Switch checked={s.auto} onChange={(v) => void change({ auto: v })} disabled={busy} label="Save every finished run" />
            <span>Save every finished run</span>
          </div>
          <Field label="Folder" hint="Paste a folder your content agent already uses, or leave it as it is. In a folder with other files, Gauntlet makes its own “Gauntlet” folder." error={problem ?? undefined} htmlFor="ca-folder">
            <div className="ca-folder">
              <input id="ca-folder" className="input" value={draft} onChange={(e) => setFolder(e.target.value)} spellCheck={false} />
              <button type="button" className="btn" disabled={busy || folder === null || folder === s.folder} onClick={() => void change({ folder: draft })}>
                Save
              </button>
              {s.folder !== s.defaultFolder && (
                <button type="button" className="btn ghost" disabled={busy} onClick={() => void change({ folder: '' })}>
                  Use the usual folder
                </button>
              )}
            </div>
          </Field>
        </Fold>
        <Fold title="Link it by hand" hint="for other apps">
          <CopyLine label="Claude Code command" text={s.claudeCommand} />
          <CopyLine label="MCP settings" text={s.mcpSettings} />
          <CopyLine label="Web address" text={`${s.base}/api/content`} />
          <p className="muted small">The web address works while Gauntlet is open, on this computer only.</p>
        </Fold>
      </div>
    </div>
  );
}
