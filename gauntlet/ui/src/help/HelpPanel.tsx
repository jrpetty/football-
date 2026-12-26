/**
 * The Help button in the top bar and the side panel it opens: what the page is for, how to use it step by
 * step, common questions and where to read more. A small dot marks pages whose help has not been opened yet.
 * Hidden in Broadcast mode so recordings stay clean.
 */
import { useEffect, useState } from 'react';
import { Drawer } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import { Link } from '../router.tsx';
import { SimpleIcon } from '../simple/icons.tsx';
import { dismissGuide, dismissedGuides, isSimpleMode, setSimpleMode, useSimplePrefs } from '../simple/prefs.ts';
import type { PageKey } from '../simple/nav.ts';
import { helpFor } from './pageHelp.ts';

export function HelpButton({ pageKey }: { pageKey: PageKey }) {
  const [open, setOpen] = useState(false);
  const simple = useSimplePrefs(isSimpleMode);
  const read = useSimplePrefs(dismissedGuides);
  const help = helpFor(pageKey);

  // A new page closes the panel.
  useEffect(() => setOpen(false), [pageKey]);

  return (
    <>
      <button
        type="button"
        className="btn ghost sm help-btn no-broadcast"
        onClick={() => {
          setOpen(true);
          dismissGuide(pageKey);
        }}
        aria-label="Help for this page"
        title="What this page is for and how to use it"
      >
        <SimpleIcon.Question />
        <span className="hide-mobile">Help</span>
        {help.guide && !read.has(pageKey) && <i className="help-dot" aria-hidden="true" />}
      </button>
      <Drawer
        open={open}
        onClose={() => setOpen(false)}
        title={help.title}
        sub="Help for this page"
        width={460}
        foot={
          <div className="help-foot">
            <Link to="/howto" className="btn sm" onClick={() => setOpen(false)}>
              <Icon.Book /> Read the full guide
            </Link>
            <button type="button" className="btn sm ghost" onClick={() => setSimpleMode(!simple)}>
              <SimpleIcon.Grid /> {simple ? 'Show all tools' : 'Simple menu'}
            </button>
          </div>
        }
      >
        <div className="help-panel">
          <div className="help-purpose">
            <p>{help.guide?.text ?? help.purpose}</p>
            {help.guide?.next && (
              <Link to={help.guide.next.to} className="btn primary sm" onClick={() => setOpen(false)}>
                {help.guide.next.label}
              </Link>
            )}
          </div>

          {help.steps.length > 0 && (
            <section>
              <h3>How to use it</h3>
              <ol className="help-steps">
                {help.steps.map((s) => (
                  <li key={s}>{s}</li>
                ))}
              </ol>
            </section>
          )}

          {help.faqs.length > 0 && (
            <section>
              <h3>Common questions</h3>
              <div className="help-faqs">
                {help.faqs.map((f) => (
                  <details key={f.q}>
                    <summary>{f.q}</summary>
                    <p>{f.a}</p>
                  </details>
                ))}
              </div>
            </section>
          )}

          {(help.links.length > 0 || help.doc) && (
            <section>
              <h3>Go further</h3>
              <ul className="help-links">
                {help.links.map((l) => (
                  <li key={l.to}>
                    <Link to={l.to} onClick={() => setOpen(false)}>
                      {l.label} <Icon.ChevronRight />
                    </Link>
                  </li>
                ))}
              </ul>
              {help.doc && (
                <p className="help-doc">
                  <Icon.Book />
                  <span>
                    The full guide is in your Gauntlet folder: <code>{help.doc.file}</code>, section “{help.doc.section}”.
                  </span>
                </p>
              )}
            </section>
          )}

          <p className="help-tip">
            <kbd>B</kbd> turns on Broadcast mode: the menus disappear so your recordings stay clean.
          </p>
        </div>
      </Drawer>
    </>
  );
}
