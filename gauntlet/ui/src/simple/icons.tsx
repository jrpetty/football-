/** Icons for simple mode's sidebar, Home cards and the Help button (same 24×24 stroke style as components/icons.tsx). */
import type { ComponentType, ReactNode, SVGProps } from 'react';
import { Icon } from '../components/icons.tsx';
import type { NavIconName } from './nav.ts';

type P = SVGProps<SVGSVGElement>;

function Svg({ children, ...p }: P & { children: ReactNode }) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={1.8} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" focusable="false" {...p}>
      {children}
    </svg>
  );
}

export const SimpleIcon = {
  Agent: (p: P) => (
    <Svg {...p}>
      <path d="M4 5.5h16v10.5h-8.5L7 20v-4H4z" />
      <path d="M8.5 10.8h7M12.7 8l2.8 2.8-2.8 2.8" />
    </Svg>
  ),
  Home: (p: P) => (
    <Svg {...p}>
      <path d="M3 10.5 12 3l9 7.5" />
      <path d="M5.5 9v11h13V9" />
      <path d="M10 20v-6h4v6" />
    </Svg>
  ),
  Play: (p: P) => (
    <Svg {...p}>
      <circle cx="12" cy="12" r="9" />
      <path d="m10 8.5 5.5 3.5-5.5 3.5Z" />
    </Svg>
  ),
  Gear: (p: P) => (
    <Svg {...p}>
      <circle cx="12" cy="12" r="3" />
      <path d="M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1Z" />
    </Svg>
  ),
  Clipboard: (p: P) => (
    <Svg {...p}>
      <rect x="5" y="4" width="14" height="17" rx="2" />
      <path d="M9 4V3h6v1M9 2.5h6v3H9z" />
      <path d="M9 11h6M9 15h4" />
    </Svg>
  ),
  Question: (p: P) => (
    <Svg {...p}>
      <circle cx="12" cy="12" r="9" />
      <path d="M9.5 9.2a2.6 2.6 0 0 1 5 .9c0 1.8-2.5 2.3-2.5 4" />
      <path d="M12 17.3v.2" strokeWidth={2.4} />
    </Svg>
  ),
  Compare: (p: P) => (
    <Svg {...p}>
      <rect x="3" y="5" width="7" height="14" rx="1.5" />
      <rect x="14" y="5" width="7" height="14" rx="1.5" />
      <path d="M12 3v18" strokeDasharray="2 2.5" />
    </Svg>
  ),
  Wallet: (p: P) => (
    <Svg {...p}>
      <path d="M4 7.5A2.5 2.5 0 0 1 6.5 5H18v3" />
      <rect x="4" y="8" width="16" height="11" rx="2" />
      <path d="M16 13.5h.5" strokeWidth={2.6} />
    </Svg>
  ),
  Dots: (p: P) => (
    <Svg {...p}>
      <path d="M5 12h.01M12 12h.01M19 12h.01" strokeWidth={3} />
    </Svg>
  ),
  Lightbulb: (p: P) => (
    <Svg {...p}>
      <path d="M9 18h6M10 21h4" />
      <path d="M12 3a6 6 0 0 0-3.6 10.8c.6.5 1 1.2 1.1 2V16h5v-.2c.1-.8.5-1.5 1.1-2A6 6 0 0 0 12 3Z" />
    </Svg>
  ),
  Grid: (p: P) => (
    <Svg {...p}>
      <rect x="4" y="4" width="6.5" height="6.5" rx="1.5" />
      <rect x="13.5" y="4" width="6.5" height="6.5" rx="1.5" />
      <rect x="4" y="13.5" width="6.5" height="6.5" rx="1.5" />
      <rect x="13.5" y="13.5" width="6.5" height="6.5" rx="1.5" />
    </Svg>
  ),
};

/** The sidebar/section icon for a section. */
/** Business (a briefcase) and Everyday Life (a house with a heart): the two areas outside the benchmark. */
export const AreaIcon = {
  Business: (p: P) => (
    <Svg {...p}>
      <rect x="3" y="7" width="18" height="13" rx="2" />
      <path d="M9 7V5a2 2 0 0 1 2-2h2a2 2 0 0 1 2 2v2" />
      <path d="M3 12.5h18M11 12.5v2h2v-2" />
    </Svg>
  ),
  Life: (p: P) => (
    <Svg {...p}>
      <path d="M3 10.5 12 3l9 7.5" />
      <path d="M5.5 9v11h13V9" />
      <path d="M12 17.2s-3-1.8-3-3.8a1.6 1.6 0 0 1 3-.8 1.6 1.6 0 0 1 3 .8c0 2-3 3.8-3 3.8Z" />
    </Svg>
  ),
};

export const SECTION_ICONS: Record<NavIconName, ComponentType<{ className?: string }>> = {
  home: SimpleIcon.Home,
  run: SimpleIcon.Play,
  results: Icon.Trophy,
  business: AreaIcon.Business,
  life: AreaIcon.Life,
  video: Icon.Clapper,
  copy: SimpleIcon.Clipboard,
  settings: SimpleIcon.Gear,
  about: Icon.Book,
};
