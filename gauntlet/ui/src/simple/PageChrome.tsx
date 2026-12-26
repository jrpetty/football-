/**
 * Where you are, in the top bar. Simple mode: the section's tabs (e.g. Results → Leaderboard | Best on each
 * test | Past runs | History). "Show all tools": the page's name, because the sidebar already lists every page.
 */
import { useEffect, useRef } from 'react';
import { Link } from '../router.tsx';
import { tabsFor, type PageKey } from './nav.ts';
import { isSimpleMode, useSimplePrefs } from './prefs.ts';

export function SectionTabs({ pageKey }: { pageKey: PageKey }) {
  const t = tabsFor(pageKey);
  const ref = useRef<HTMLElement>(null);
  // On a phone the row scrolls sideways: bring the current tab into view.
  useEffect(() => {
    const nav = ref.current;
    const on = nav?.querySelector<HTMLElement>('[aria-current]');
    if (nav && on) nav.scrollLeft = on.offsetLeft - (nav.clientWidth - on.clientWidth) / 2;
  }, [pageKey]);
  if (!t) return null;
  return (
    <nav ref={ref} className="section-tabs" aria-label={`${t.section.label} pages`} data-area={t.section.area}>
      {t.tabs.map((tab) => (
        <Link key={tab.to} to={tab.to} title={tab.hint} aria-current={tab === t.current ? 'page' : undefined}>
          {tab.label}
        </Link>
      ))}
    </nav>
  );
}

export function TopbarPlace({ pageKey, crumb }: { pageKey: PageKey; crumb: string }) {
  const simple = useSimplePrefs(isSimpleMode);
  if (simple) return <SectionTabs key={pageKey} pageKey={pageKey} />;
  return (
    <div className="topbar-title">
      <span className="crumb">{crumb}</span>
    </div>
  );
}
