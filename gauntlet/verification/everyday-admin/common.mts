/** Shared bits of the everyday-admin generators (see build.mts). Everything is deterministic. */

export interface BuiltCase {
  id: string;
  prompt: string;
  /** Verifier tests: the hidden world. */
  world?: unknown;
  /** The correct answer, as a model would write it. */
  reference: Record<string, unknown>;
  /** What someone in a hurry would answer (used for the spread, never published). */
  careless: Record<string, unknown>;
  notes: string;
  /** json tests: per-case scorer options (weights). */
  scorer?: Record<string, unknown>;
}

export const MONTHS_LONG = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];
export const DAYS = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];
export const DAY = 86400000;

/** "2026-11" from a year and a month that may run past 12. */
export function fullMonth(year: number, month: number): string {
  const i = year * 12 + month - 1;
  return `${Math.floor(i / 12)}-${String((i % 12) + 1).padStart(2, '0')}`;
}
/** "2026-03-14" from a UTC time. */
export const iso = (t: number) => new Date(t).toISOString().slice(0, 10);
/** "14 March 2026" */
export const longDate = (t: number) => {
  const d = new Date(t);
  return `${d.getUTCDate()} ${MONTHS_LONG[d.getUTCMonth()]} ${d.getUTCFullYear()}`;
};
/** "Sat 14 Mar" */
export const shortDay = (t: number) => {
  const d = new Date(t);
  return `${DAYS[d.getUTCDay()]!.slice(0, 3)} ${d.getUTCDate()} ${MONTHS_LONG[d.getUTCMonth()]!.slice(0, 3)}`;
};
export const day = (y: number, m: number, d: number) => Date.UTC(y, m - 1, d);

/** The line every json-scored prompt here ends with. */
export const ONE_JSON =
  'Reply with one JSON object (a ```json block is fine). Key order, spacing, capitals and £ signs do not matter. Give one value per field: a field that offers two values, a range or an "or" is marked wrong, and if you give more than one JSON answer only the last one counts.';
