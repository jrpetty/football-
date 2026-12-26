import type { Contestant } from './types.ts';

/**
 * Models come and go. Two honesty checks live here:
 *
 *  1. A model its maker has switched off (`lifecycle.off` in config/models.json is today or earlier) can't start a new
 *     run. Several companies keep the old name working but answer with a newer model, so the result would carry the
 *     wrong name.
 *  2. Every reply says which model wrote it. When that is clearly not the model that was asked for, the run records it
 *     (RunManifest.servedAs) and says so.
 */

type WithLifecycle = Pick<Contestant, 'lifecycle'>;

const today = () => new Date().toISOString().slice(0, 10);

/** Its maker has switched it off (or now answers with another model under this name). */
export function isSwitchedOff(c: WithLifecycle, day = today()): boolean {
  return Boolean(c.lifecycle?.off && c.lifecycle.off <= day);
}

/** One plain line about a model that is gone or going, or null. */
export function lifecycleLine(c: WithLifecycle, day = today()): string | null {
  if (!c.lifecycle) return null;
  const when = new Date(`${c.lifecycle.off}T12:00:00Z`).toLocaleDateString('en-GB', { day: 'numeric', month: 'long', year: 'numeric', timeZone: 'UTC' });
  return isSwitchedOff(c, day) ? `Gone since ${when}. ${c.lifecycle.note}` : `Going on ${when}. ${c.lifecycle.note}`;
}

/** Refuse a new run or tournament with models that no longer exist. */
export function assertNotSwitchedOff(contestants: Array<Pick<Contestant, 'id' | 'label' | 'lifecycle'>>, all: Array<Pick<Contestant, 'id' | 'label'>>): void {
  const gone = contestants.filter((c) => isSwitchedOff(c));
  if (!gone.length) return;
  const lines = gone.map((c) => {
    const next = all.find((x) => x.id === c.lifecycle?.replacedBy)?.label;
    return `${c.label}: ${lifecycleLine(c)}${next ? ` Try ${next}.` : ''}`;
  });
  throw new Error(`${lines.join(' ')} Its results would carry the wrong name, so Gauntlet won't start.`.replace('Its results', gone.length > 1 ? 'Their results' : 'Its results'));
}

/** Providers whose reply names the model in the same form it was asked for (hosts like OpenRouter rename models). */
const NAMES_ITSELF = new Set(['anthropic', 'openai', 'google', 'xai', 'deepseek', 'mistral']);

const bare = (s: string) =>
  s
    .toLowerCase()
    .trim()
    .replace(/^models\//, '')
    .replace(/(\d)\.(?=\d)/g, '$1-');

/**
 * True when the reply came from a clearly different model. Dated or tagged versions of the same name count as the
 * same model ("gpt-6-luna" → "gpt-6-luna-2026-09-22", "x-preview" → "x-preview-0219", "x-latest" → "x-2512").
 */
export function servedByAnother(c: Pick<Contestant, 'provider' | 'model' | 'route' | 'servedNames'>, served: string | undefined): boolean {
  if (!served || c.route || !NAMES_ITSELF.has(c.provider)) return false;
  const got = bare(served);
  // A date or build number has three digits or more; one or two extra digits are a different version (grok-4 → grok-4.3).
  const tag = /^(-(\d{4}-\d{2}-\d{2}|\d{3,}|preview|latest|exp|stable|beta))*$/;
  return ![c.model, ...(c.servedNames ?? [])].some((name) => {
    const asked = bare(name);
    const stem = asked.replace(/-(latest|preview|exp|beta)$/, '');
    return got === asked || (got.startsWith(stem) && tag.test(got.slice(stem.length))) || (asked.startsWith(got) && tag.test(asked.slice(got.length)));
  });
}

/** How far behind its company's latest release a model may be and still count as current. */
const CURRENT_DAYS = 150;

/** The model line a label belongs to: "Claude Opus 5.6" and "Claude Opus 5" are both "claude opus". */
const lineOf = (label: string) =>
  label
    .toLowerCase()
    .replace(/\bv?\d+(\.\d+)*\b/g, '')
    .replace(/[\s-]+/g, ' ')
    .trim();

/**
 * Each company's current models: the newest of every line it still sells (Opus, Sonnet, Haiku…), leaving out lines it
 * has stopped updating. A sensible first pick for a run, and cheaper than ticking every model ever made.
 */
export function newestModels<T extends Pick<Contestant, 'id' | 'label' | 'vendor' | 'releaseDate' | 'lifecycle' | 'manualModel'>>(list: T[]): Set<string> {
  const live = list.filter((c) => c.releaseDate && !c.manualModel && !isSwitchedOff(c));
  const latest = new Map<string, string>();
  const best = new Map<string, T>();
  for (const c of live) {
    if (c.releaseDate! > (latest.get(c.vendor) ?? '')) latest.set(c.vendor, c.releaseDate!);
    const key = `${c.vendor}|${lineOf(c.label)}`;
    if (c.releaseDate! > (best.get(key)?.releaseDate ?? '')) best.set(key, c);
  }
  const days = (a: string, b: string) => (Date.parse(a) - Date.parse(b)) / 86_400_000;
  return new Set([...best.values()].filter((c) => days(latest.get(c.vendor)!, c.releaseDate!) <= CURRENT_DAYS).map((c) => c.id));
}
