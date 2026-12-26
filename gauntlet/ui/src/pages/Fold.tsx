/** A quiet closed section: one line with a chevron. Longer explanations and rarely used settings live in these. */
import type { ReactNode } from 'react';
import { cx } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import '../styles/desk.css';

export function Fold({ title, hint, children, className, open }: { title: ReactNode; hint?: ReactNode; children: ReactNode; className?: string; open?: boolean }) {
  return (
    <details className={cx('dk-fold', className)} open={open || undefined}>
      <summary>
        <Icon.ChevronDown className="dk-fold-chev" />
        <span className="dk-fold-t">{title}</span>
        {hint && <span className="dk-fold-h">{hint}</span>}
      </summary>
      <div className="dk-fold-body">{children}</div>
    </details>
  );
}
