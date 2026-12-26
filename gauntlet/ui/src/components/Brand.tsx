/** Gauntlet brand mark + wordmark (shared by the shell and the presenter). Solid ink: no colour of its own. */

/** A course that runs round and turns in at the finish: a "G", cut out of a solid tile. */
export function BrandMark({ className }: { className?: string }) {
  return (
    <svg className={className} viewBox="0 0 36 36" aria-hidden="true">
      <rect width="36" height="36" rx="8" fill="var(--mark-tile, var(--text-1))" />
      <path d="M26 10.5 H13 A3 3 0 0 0 10 13.5 V22.5 A3 3 0 0 0 13 25.5 H26 V18 H18.5" fill="none" stroke="var(--mark-line, var(--bg))" strokeWidth="4.2" />
    </svg>
  );
}

export function Wordmark({ tagline = false }: { tagline?: boolean }) {
  return (
    <div>
      <div className="brand-word">Gauntlet</div>
      {tagline && <div className="brand-tag">AI benchmark lab</div>}
    </div>
  );
}
