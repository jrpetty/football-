/** A small "more" menu for the actions a page needs rarely, so the main ones stand out. */
import { useEffect, useRef, type ReactNode } from 'react';
import { SimpleIcon } from '../simple/icons.tsx';

export function MoreMenu({ label, text, children }: { /** What the menu is for, read out by screen readers. */ label: string; /** Visible words next to the dots. */ text?: string; children: ReactNode }) {
  const ref = useRef<HTMLDetailsElement>(null);
  useEffect(() => {
    const close = (e: Event) => {
      const el = ref.current;
      if (!el?.open) return;
      if (e instanceof KeyboardEvent) {
        if (e.key !== 'Escape') return;
        el.open = false;
        el.querySelector('summary')?.focus();
      } else if (!el.contains(e.target as Node)) el.open = false;
    };
    document.addEventListener('pointerdown', close);
    document.addEventListener('keydown', close);
    return () => {
      document.removeEventListener('pointerdown', close);
      document.removeEventListener('keydown', close);
    };
  }, []);
  return (
    <details ref={ref} className="more-menu no-broadcast">
      <summary className={text ? 'btn' : 'btn ghost icon'} aria-label={label} title={label}>
        <SimpleIcon.Dots />
        {text}
      </summary>
      <div className="mm-list" onClick={() => ref.current && (ref.current.open = false)}>
        {children}
      </div>
    </details>
  );
}
