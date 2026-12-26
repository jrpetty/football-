/**
 * Tournament orchestration: planning, cost estimates, scheduling games,
 * live events, spending cap, cancel and resume.
 *
 * The bracket state is always DERIVED from the manifest + the finished games
 * (bracket.ts), so a crash or a cancel loses at most the games in progress;
 * resume replays only what is missing.
 */
import { EventEmitter } from 'node:events';
import { execSync } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { dirname, join, relative, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { contestantConfigHash, hasApiKey, loadContestants, loadProviders, loadSettings, snapshotContestant } from '../core/config.ts';
import { effectiveContestant } from '../core/openrouter.ts';
import { assertNotSwitchedOff, isSwitchedOff, lifecycleLine } from '../core/lifecycle.ts';
import { contentHash, sha256 } from '../core/hash.ts';
import { ROOT } from '../core/paths.ts';
import { createRng, hashString } from '../core/rng.ts';
import type { Contestant, ManualRequest, ProviderConfig } from '../core/types.ts';
import { HARNESS_VERSION, PROTOCOL_VERSION } from '../core/version.ts';
import { FAIR_PLAY_FINGERPRINT } from '../core/registry.ts';
import { combinedLeaderboard } from '../engine/leaderboards.ts';
import { createRecorder, type CallPolicy, type CallTarget, type CaseRecorder } from '../engine/recorder.ts';
import { SpendGuard, isSpendLimitError } from '../engine/spend-guard.ts';
import { Semaphore } from '../engine/semaphore.ts';
import { createAdapter } from '../providers/index.ts';
import { manualEvents } from '../providers/manual.ts';
import { buildKnockout, buildRoundRobin, computeState, playableSlots } from './bracket.ts';
import { GAMES, getGame } from './games/index.ts';
import { identityTerms, runJudgeStep, selectArenaPanel, sideAFor, judgePacket, judgingFrom } from './judge.ts';
import { playJudgedGame, verdictSnapshot } from './judged.ts';
import { playGame } from './match.ts';
import { playTurnGame, type PlayedGameExt } from './turns.ts';
import { ARENA_PROMPT_VERSION } from './prompt.ts';
import { CLOCK_PROMPT_VERSION, SpeedMeter, resolveTimeControl, timeControlLabel, type SpeedSample } from './clock.ts';
import { listRunIds, readResults } from '../engine/store.ts';
import { gateResume, gateStart, tournamentSpentUsd } from '../budget/spend.ts';
import { isBudgetBlockedError } from '../budget/budget.ts';
import { appendGame, createTournamentFolder, listTournamentIds, newTournamentId, readGames, readTournament, spentUsd, toGameLite, writeTournament } from './store.ts';
import type {
  ArenaEntrant,
  ArenaEstimate,
  ArenaEvent,
  ArenaGame,
  ArenaGameRecord,
  ArenaJudging,
  ArenaRequest,
  ArenaSettings,
  GameSlot,
  JudgeVerdict,
  LiveGame,
  MatchSpec,
  SideMetrics,
  TournamentDetail,
  TournamentListItem,
  TournamentManifest,
  TournamentState,
} from './types.ts';

const ARENA_SRC = dirname(fileURLToPath(import.meta.url));
/** Sudden-death games start after one random move by each side, so deterministic models don't just replay game 1. */
export const SUDDEN_DEATH_OPENING_PLIES = 2;
const now = () => new Date().toISOString();

// ─────────────────────────────────────────────────────────────────────────────
// Hashes
// ─────────────────────────────────────────────────────────────────────────────

/** Hash of the game module (and every arena module it imports) + the shared prompt and match engine. */
export function gameSourceHash(gameId: string): string {
  const files = new Set<string>();
  const visit = (file: string) => {
    if (files.has(file) || !existsSync(file)) return;
    files.add(file);
    for (const m of readFileSync(file, 'utf8').matchAll(/from\s+['"](\.{1,2}\/[^'"]+)['"]/g)) {
      const target = resolve(dirname(file), m[1]!);
      if (target.startsWith(ARENA_SRC) && !target.endsWith('types.ts')) visit(target);
    }
  };
  const game = GAMES[gameId];
  visit(join(ARENA_SRC, 'games', `${game?.module ?? gameId}.ts`));
  visit(join(ARENA_SRC, 'prompt.ts'));
  visit(join(ARENA_SRC, 'match.ts'));
  // Games on another engine also hash that engine (and what it imports, e.g. the judge step).
  if (game?.engine === 'turns') visit(join(ARENA_SRC, 'turns.ts'));
  if (game?.engine === 'debate') visit(join(ARENA_SRC, 'judged.ts'));
  const sorted = [...files].sort();
  return sha256(sorted.map((f) => relative(ROOT, f).replace(/\\/g, '/') + '\n' + readFileSync(f, 'utf8').replace(/\r\n/g, '\n')).join('\n---\n')).slice(0, 12);
}

function gitCommit(): string | undefined {
  try {
    return execSync('git rev-parse --short HEAD', { cwd: ROOT, stdio: ['ignore', 'pipe', 'ignore'] }).toString().trim() || undefined;
  } catch {
    return undefined;
  }
}

// ─────────────────────────────────────────────────────────────────────────────
// Planning
// ─────────────────────────────────────────────────────────────────────────────

export interface ArenaPlan {
  gameId: string;
  gameHash: string;
  entrants: ArenaEntrant[];
  settings: ArenaSettings;
  matches: MatchSpec[];
  seed: number;
  fingerprint: string;
  warnings: string[];
}

const providerType = (c: Contestant, providers: ProviderConfig[]) => providers.find((p) => p.id === c.provider)?.type;

/** The configured judge models (config/settings.json → judges) that can be called: known, API key set, not manual. */
export function arenaJudgePool(): { judges: Contestant[]; warnings: string[] } {
  const settings = loadSettings();
  const providers = loadProviders();
  const all = loadContestants();
  const judges: Contestant[] = [];
  const warnings: string[] = [];
  for (const id of settings.judges) {
    const found = all.find((x) => x.id === id);
    const j = found ? effectiveContestant(found, providers) : undefined;
    if (!j) {
      warnings.push(`Judge "${id}" is not a configured model — skipped`);
      continue;
    }
    const p = providers.find((x) => x.id === j.provider);
    if (!p || p.type === 'manual') continue;
    if (isSwitchedOff(j)) {
      warnings.push(`Judge ${j.label} is not used: ${lifecycleLine(j)}`);
      continue;
    }
    if (!hasApiKey(p)) {
      warnings.push(`Judge ${j.label}: no API key — left off the panel`);
      continue;
    }
    judges.push(j);
  }
  return { judges, warnings };
}

const asJudge = (c: Contestant, effort: 'low' | 'medium' | 'high' | null): Contestant =>
  !effort || !c.options?.effort ? { ...c, id: `${c.id}@judge` } : { ...c, id: `${c.id}@judge`, options: { ...c.options, effort } };

/** Current Gauntlet Index per contestant (combined core leaderboard); empty when there are no results. */
function currentIndex(): Map<string, number> {
  try {
    const board = combinedLeaderboard('core');
    return new Map(board.rows.filter((r) => typeof r.index === 'number').map((r) => [r.contestantId, r.index as number]));
  } catch {
    return new Map();
  }
}

export function arenaFingerprint(gameHash: string, settings: ArenaSettings, seed: number): string {
  return contentHash({
    gameHash,
    prompt: ARENA_PROMPT_VERSION,
    fairPlay: FAIR_PLAY_FINGERPRINT,
    protocol: settings.protocolVersion,
    format: settings.format,
    gamesPerMatch: settings.gamesPerMatch,
    suddenDeath: settings.suddenDeath,
    suddenDeathOpening: SUDDEN_DEATH_OPENING_PLIES,
    maxStrikes: settings.maxStrikes,
    temperature: settings.temperature,
    maxOutputTokens: settings.maxOutputTokens,
    game: settings.game,
    seed,
    // Speed games only (Classic fingerprints are unchanged): the time control and the clock prompt version.
    ...(settings.timeControl ? { timeControl: settings.timeControl, clockPrompt: CLOCK_PROMPT_VERSION } : {}),
  });
}

/** Most output tokens per second the cost estimate assumes a model can produce (bounds a speed game's output). */
export const ESTIMATE_MAX_TOKENS_PER_SEC = 250;

/** Gauntlet runs scanned (newest first) for a model's earlier speed. */
const PRIOR_RUNS_SCANNED = 40;
const PRIOR_SAMPLES = 30;

/**
 * Earlier measured calls of the same model configurations (by config hash, so never another model's numbers):
 * earlier tournaments first (one sample per call), then Gauntlet runs (one per case: its output tokens over its
 * generation time, and the first call's first-token time), newest first. Speed games use them for a player's
 * first allowance, before it has made a call in this tournament.
 */
export function priorSpeedSamples(configHashes: string[], excludeTournament?: string): Map<string, SpeedSample[]> {
  const want = new Set(configHashes);
  const out = new Map<string, SpeedSample[]>([...want].map((h) => [h, []]));
  const full = (h: string) => out.get(h)!.length >= PRIOR_SAMPLES;
  const done = () => [...want].every(full);
  try {
    for (const id of listTournamentIds()) {
      if (done()) break;
      if (id === excludeTournament) continue;
      const m = readTournament(id);
      if (!m) continue;
      const hashOf = new Map(m.entrants.filter((e) => want.has(e.configHash) && !e.manual && !e.baseline).map((e) => [e.id, e.configHash]));
      if (!hashOf.size) continue;
      for (const g of [...readGames(id)].reverse())
        for (const seat of [0, 1] as const) {
          const h = hashOf.get(g.players[seat]);
          if (!h) continue;
          for (const e of g.transcripts?.[seat] ?? []) {
            if (full(h)) break;
            if (!e.error && !e.judge && e.totalMs > 0) out.get(h)!.push({ outputTokens: e.usage.outputTokens, totalMs: e.totalMs, ttftMs: e.ttftMs });
          }
        }
    }
    // Gauntlet results only for models with too few Arena samples.
    const fromRuns = [...want].filter((h) => out.get(h)!.length < 5);
    if (fromRuns.length) {
      for (const h of fromRuns) out.set(h, []);
      for (const runId of listRunIds().slice(0, PRIOR_RUNS_SCANNED)) {
        if (fromRuns.every(full)) break;
        for (const r of readResults(runId)) {
          const h = r.contestantHash;
          if (!fromRuns.includes(h) || full(h)) continue;
          const tps = r.metrics?.outputTokensPerSec;
          if (r.status !== 'ok' || !tps || tps <= 0 || !(r.metrics.outputTokens >= 8)) continue;
          out.get(h)!.push({ outputTokens: r.metrics.outputTokens, totalMs: (r.metrics.outputTokens / tps) * 1000, ttftMs: r.metrics.ttftMs });
        }
      }
    }
  } catch {
    // Earlier data is a convenience: unreadable files simply leave the conservative default.
  }
  return out;
}

/** The model reasons before answering (effort / thinking configured), possibly without showing it. */
const reasons = (e: ArenaEntrant | undefined) => Boolean(e?.options?.effort && e.options.effort !== 'none' && e.options.effort !== 'minimal');

/** Refusal for copy & paste contestants in a speed game (they cannot be timed fairly). */
export const SPEED_MANUAL_ERROR = 'Speed games need API models; switch to Classic to include copy & paste models';

export function planTournament(req: ArenaRequest): ArenaPlan {
  const game = getGame(req.game);
  const settings = loadSettings();
  const providers = loadProviders();
  const all = loadContestants();
  const ids = [...new Set((req.contestantIds ?? []).map((s) => s.trim()).filter(Boolean))];
  if (ids.length < 2) throw new Error('Pick at least 2 models');
  if (ids.length > 16) throw new Error('At most 16 models per tournament');
  const format = req.format ?? 'knockout';
  if (format !== 'knockout' && format !== 'round-robin') throw new Error('format must be "knockout" or "round-robin"');
  const gpmOptions = game.gamesPerMatchOptions ?? [2, 4, 6];
  const gamesPerMatch = req.gamesPerMatch ?? gpmOptions[0]!;
  if (!gpmOptions.includes(gamesPerMatch)) throw new Error(gpmOptions.length === 1 ? `${game.name} plays exactly ${gpmOptions[0]} games per pairing (sides swapped)` : `gamesPerMatch must be ${gpmOptions.slice(0, -1).join(', ')} or ${gpmOptions[gpmOptions.length - 1]} (sides swap every game)`);
  if (req.maxCostUsd !== undefined && req.maxCostUsd !== null && !(req.maxCostUsd > 0)) throw new Error('maxCostUsd must be a positive number');
  const contestants = ids.map((id) => {
    const c = all.find((x) => x.id === id);
    if (!c) throw new Error(`Unknown model "${id}"`);
    return effectiveContestant(c, providers);
  });
  const seeding = req.seeding ?? 'index';
  const index = seeding === 'index' ? currentIndex() : new Map<string, number>();
  const ordered =
    seeding === 'index'
      ? contestants
          .map((c, i) => ({ c, i, idx: index.get(c.id) }))
          .sort((a, b) => (b.idx ?? -1) - (a.idx ?? -1) || a.i - b.i)
          .map((x) => x.c)
      : contestants;
  const entrants: ArenaEntrant[] = ordered.map((c, i) => ({
    ...snapshotContestant(c),
    seed: i + 1,
    index: index.get(c.id) ?? null,
    manual: providerType(c, providers) === 'manual' || undefined,
    baseline: providerType(c, providers) === 'mock' || undefined,
  }));
  let gameCfg = { ...game.defaults };
  if (game.options?.length || game.configure) {
    const opts: Record<string, string> = {};
    for (const o of game.options ?? []) opts[o.key] = String(req.options?.[o.key] ?? o.default);
    gameCfg = game.configure ? game.configure(gameCfg, opts) : gameCfg;
  }
  if (req.maxPlies !== undefined) {
    if (!(req.maxPlies >= 2 && req.maxPlies <= 1000)) throw new Error('maxPlies must be between 2 and 1000');
    gameCfg.maxPlies = Math.floor(req.maxPlies);
  }
  if (req.listLegalMoves !== undefined) gameCfg.listLegalMoves = Boolean(req.listLegalMoves);
  // Speed 4+0 unless the request says otherwise (null = Classic, no clock).
  const timeControl = resolveTimeControl(req.timeControl);
  if (timeControl && !game.clock) throw new Error(`${game.name} cannot be played with a clock: choose Classic`);
  if (timeControl && entrants.some((e) => e.manual)) throw new Error(`${SPEED_MANUAL_ERROR} (${entrants.filter((e) => e.manual).map((e) => e.label).join(', ')})`);
  const arenaSettings: ArenaSettings = {
    format,
    seeding,
    gamesPerMatch,
    suddenDeath: format === 'knockout' && game.suddenDeath !== false ? Math.max(0, Math.min(6, Math.floor(req.suddenDeath ?? 2))) : 0,
    maxStrikes: Math.max(1, Math.min(10, Math.floor(req.maxStrikes ?? 3))),
    concurrency: Math.max(1, Math.min(16, Math.floor(req.concurrency ?? 2))),
    temperature: settings.temperature,
    maxOutputTokens: settings.defaultMaxOutputTokens,
    maxCostUsd: req.maxCostUsd ?? undefined,
    game: gameCfg,
    protocolVersion: PROTOCOL_VERSION,
    timeControl,
  };
  const seed = Number.isFinite(req.seed) ? Math.floor(req.seed!) >>> 0 : 1;
  const matches = format === 'knockout' ? buildKnockout(entrants.map((e) => e.id)) : buildRoundRobin(entrants.map((e) => e.id));
  const gameHash = gameSourceHash(game.id);

  const warnings: string[] = [];
  for (const c of contestants) {
    const p = providers.find((x) => x.id === c.provider);
    if (!p) warnings.push(`${c.label}: provider "${c.provider}" is not configured`);
    else if (!hasApiKey(p)) warnings.push(`${c.label}: ${p.apiKeyEnv} is not set — its games will error`);
    if (p && p.type !== 'mock' && p.type !== 'manual' && !c.pricing.verifiedAt) warnings.push(`${c.label}: pricing is unverified — cost figures may be wrong`);
  }
  const manual = entrants.filter((e) => e.manual);
  if (manual.length) warnings.push(`${manual.map((e) => e.label).join(', ')}: manual contestant — every move waits in the Manual Inbox for you to paste the model's reply`);
  if ((game.engine ?? 'board') === 'board' && !gameCfg.listLegalMoves && entrants.some((e) => e.baseline)) warnings.push('Legal moves are not listed: the Random Baseline cannot pick moves and will lose on strikes');
  if (seeding === 'index' && contestants.some((c) => !index.has(c.id))) {
    const missing = contestants.filter((c) => !index.has(c.id)).map((c) => c.label);
    warnings.push(`No Gauntlet Index yet for ${missing.join(', ')}: seeded after the ranked models, in the order given`);
  }
  if (format === 'knockout' && ![4, 8, 16].includes(ids.length)) warnings.push(`${ids.length} entrants is not 4, 8 or 16: the top seeds get byes into round 2`);
  if (game.judge) {
    const pool = arenaJudgePool();
    warnings.push(...pool.warnings);
    if (!pool.judges.length) warnings.push('No judge models are available (config/settings.json → judges, with API keys): every game will wait for human judging on the Judge screen');
    else {
      const lonely = entrants.filter((e) => !selectArenaPanel(pool.judges, [e]).judges.length);
      if (lonely.length) warnings.push(`Every judge comes from the same vendor as ${lonely.map((e) => e.label).join(', ')}: their games will wait for human judging`);
    }
  }
  return { gameId: game.id, gameHash, entrants, settings: arenaSettings, matches, seed, fingerprint: arenaFingerprint(gameHash, arenaSettings, seed), warnings };
}

// ─────────────────────────────────────────────────────────────────────────────
// Estimates
// ─────────────────────────────────────────────────────────────────────────────

interface MoveStats {
  input: number;
  output: number;
  n: number;
}

/** Average tokens per move measured in earlier tournaments of the same game version, per contestant config. */
function measuredPerMove(gameHash: string): Map<string, MoveStats> {
  const out = new Map<string, MoveStats>();
  for (const id of listTournamentIds()) {
    const m = readTournament(id);
    if (!m || m.game.hash !== gameHash) continue;
    const cfg = new Map(m.entrants.map((e) => [e.id, e]));
    for (const g of readGames(id)) {
      for (const seat of [0, 1] as const) {
        const e = cfg.get(g.players[seat]);
        if (!e || e.manual || e.baseline) continue;
        const moves = g.moves.filter((x) => x.side === seat && x.kind !== 'verdict');
        if (!moves.length) continue;
        let s = out.get(e.configHash);
        if (!s) out.set(e.configHash, (s = { input: 0, output: 0, n: 0 }));
        for (const mv of moves) {
          s.input += mv.inputTokens;
          s.output += mv.outputTokens;
          s.n++;
        }
      }
    }
  }
  return out;
}

export function estimateTournament(req: ArenaRequest): ArenaEstimate {
  const plan = planTournament(req);
  const game = getGame(plan.gameId);
  const measured = measuredPerMove(plan.gameHash);
  const base = game.estimateFor?.(plan.settings.game) ?? game.estimate;
  const plies = Math.min(base.pliesPerGame, plan.settings.game.maxPlies);
  const per = new Map<string, { move: number; basis: 'measured' | 'definition'; manual: boolean }>();
  // Speed games: a player cannot write more than its clock allows, so its output per game is capped at
  // (clock + increments) × ESTIMATE_MAX_TOKENS_PER_SEC (each call's allowance is sized from the clock).
  const tc = plan.settings.timeControl;
  const clockOutCap = tc ? (tc.minutes * 60 + tc.incrementSec * (plies / 2)) * ESTIMATE_MAX_TOKENS_PER_SEC : Infinity;
  const perContestant = plan.entrants.map((e) => {
    const m = measured.get(e.configHash);
    const basis: 'measured' | 'definition' = m && m.n >= 10 ? 'measured' : 'definition';
    const input = basis === 'measured' ? m!.input / m!.n : base.inputTokensPerMove;
    const output = Math.min(basis === 'measured' ? m!.output / m!.n : base.outputTokensPerMove, clockOutCap / Math.max(1, plies / 2));
    const free = Boolean(e.manual);
    // +5% for retries after rejected moves.
    const move = free ? 0 : ((input * e.pricing.inputPerM + output * e.pricing.outputPerM) / 1e6) * 1.05;
    per.set(e.id, { move, basis, manual: Boolean(e.manual) });
    return { contestantId: e.id, perMoveUsd: round4(move), perGameUsd: round4((move * plies) / 2), basis, manual: Boolean(e.manual) };
  });
  // Judged games: every eligible judge (no judge from either player's vendor) reads every game once.
  const settings = loadSettings();
  const judgePool = game.judge ? arenaJudgePool().judges.map((j) => asJudge(j, settings.judgeEffort)) : [];
  const entrantOf = new Map(plan.entrants.map((e) => [e.id, e]));
  const judgeFor = (a: string, b: string) => {
    if (!game.judge) return { usd: 0, calls: 0 };
    const panel = selectArenaPanel(judgePool, [entrantOf.get(a)!, entrantOf.get(b)!]).judges;
    const { inputTokens, outputTokens } = game.judge.estimate;
    return { usd: panel.reduce((s, j) => s + (inputTokens * j.pricing.inputPerM + outputTokens * j.pricing.outputPerM) / 1e6, 0), calls: panel.length };
  };
  let judgeUsd = 0;
  let judgeCalls = 0;
  const pairCost = (a: string, b: string) => ((per.get(a)!.move + per.get(b)!.move) * plies) / 2 + judgeFor(a, b).usd;

  // Who could possibly play in each match (later knockout rounds depend on results).
  const possible = new Map<string, string[]>();
  const sourceSet = (s: MatchSpec['a']): string[] => ('entrant' in s ? [s.entrant] : 'bye' in s ? [] : (possible.get(s.winnerOf) ?? []));
  const G = plan.settings.gamesPerMatch;
  let games = 0;
  let maxGames = 0;
  let central = 0;
  let high = 0;
  const perGame: ArenaEstimate['perGame'] = [];
  for (const m of [...plan.matches].sort((x, y) => x.round - y.round || x.slot - y.slot)) {
    const A = sourceSet(m.a);
    const B = sourceSet(m.b);
    possible.set(m.id, [...A, ...B]);
    if (!A.length || !B.length) continue;
    let sum = 0;
    let max = 0;
    for (const a of A)
      for (const b of B) {
        const c = pairCost(a, b);
        sum += c;
        max = Math.max(max, c);
      }
    const avg = sum / (A.length * B.length);
    if (game.judge) {
      let ju = 0;
      let jc = 0;
      for (const a of A)
        for (const b of B) {
          const j = judgeFor(a, b);
          ju += j.usd;
          jc += j.calls;
        }
      judgeUsd += (ju / (A.length * B.length)) * G;
      judgeCalls += Math.round((jc / (A.length * B.length)) * G);
    }
    if (A.length === 1 && B.length === 1) perGame.push({ a: A[0]!, b: B[0]!, estCostUsd: round4(avg) });
    games += G;
    maxGames += G + plan.settings.suddenDeath;
    central += avg * G;
    high += max * (G + plan.settings.suddenDeath);
  }
  const anyDefinition = perContestant.some((p) => p.basis === 'definition' && p.perMoveUsd > 0);
  high *= anyDefinition ? 1.6 : 1.2;
  const warnings = plan.warnings.slice();
  if (tc && Number.isFinite(clockOutCap) && base.outputTokensPerMove * (plies / 2) > clockOutCap)
    warnings.push(`${timeControlLabel(tc)}: each player's output is limited by its clock (at most about ${Math.round(clockOutCap / 1000)}k tokens per game at ${ESTIMATE_MAX_TOKENS_PER_SEC} tokens/s), which lowers the estimate`);
  if (plan.settings.maxCostUsd !== undefined && central > plan.settings.maxCostUsd) warnings.push(`Estimated cost ${central.toFixed(2)} USD exceeds your cap of ${plan.settings.maxCostUsd.toFixed(2)} USD: the tournament will stop when the cap is reached`);
  return {
    games,
    maxGames,
    moves: Math.round(games * plies),
    estCostUsd: round4(central),
    estCostUsdHigh: round4(high),
    perGame,
    perContestant,
    fingerprint: plan.fingerprint,
    warnings,
    entrants: plan.entrants.map((e) => ({ id: e.id, seed: e.seed, index: e.index })),
    matches: plan.matches,
    ...(game.judge ? { judgeCalls, judgeCostUsd: round4(judgeUsd), judges: judgePool.map((j) => ({ id: j.id.replace(/@judge$/, ''), label: j.label, vendor: j.vendor })) } : {}),
  };
}

function round4(n: number): number {
  return Math.round(n * 10000) / 10000;
}

// ─────────────────────────────────────────────────────────────────────────────
// Execution
// ─────────────────────────────────────────────────────────────────────────────

interface ActiveTournament {
  manifest: TournamentManifest;
  controller: AbortController;
  events: EventEmitter;
  live: Map<string, LiveGame>;
  /** Spend of games in progress (not yet in games.jsonl). */
  liveSpend: () => number;
  done: Promise<void>;
}

const active = new Map<string, ActiveTournament>();

export function isTournamentActive(id: string): boolean {
  return active.has(id);
}

export function subscribeTournament(id: string, listener: (e: ArenaEvent) => void): () => void {
  const t = active.get(id);
  if (!t) return () => {};
  t.events.on('event', listener);
  return () => t.events.off('event', listener);
}

export async function waitForTournament(id: string): Promise<void> {
  await active.get(id)?.done;
}

export function startTournament(req: ArenaRequest): string {
  const plan = planTournament(req);
  assertNotSwitchedOff(plan.entrants, loadContestants());
  // "My budget": the hard stop refuses to start when the month's budget is used up, and lowers the limit to what is left.
  const budgetGate = gateStart(plan.settings.maxCostUsd, 'tournament');
  if (budgetGate.clamped) plan.settings = { ...plan.settings, maxCostUsd: budgetGate.capUsd, budgetNote: budgetGate.message };
  const game = getGame(plan.gameId);
  const id = newTournamentId();
  const manifest: TournamentManifest = {
    id,
    name: req.name?.trim() || `${game.name} ${plan.settings.format === 'knockout' ? 'knockout' : 'round-robin'} · ${plan.entrants.length} models`,
    status: 'queued',
    createdAt: now(),
    harnessVersion: HARNESS_VERSION,
    gitCommit: gitCommit(),
    node: process.version,
    platform: `${process.platform}-${process.arch}`,
    game: { id: game.id, name: game.name, version: game.version, hash: plan.gameHash },
    fingerprint: plan.fingerprint,
    seed: plan.seed,
    entrants: plan.entrants,
    settings: plan.settings,
    matches: plan.matches,
    notes: req.notes,
  };
  createTournamentFolder(manifest);
  launch(manifest);
  return id;
}

export function resumeTournament(id: string, opts: { maxCostUsd?: number | null } = {}): void {
  if (active.has(id)) throw new Error('Tournament is already running');
  const manifest = readTournament(id);
  if (!manifest) throw new Error('Tournament not found');
  const game = GAMES[manifest.game.id];
  if (!game) throw new Error(`Game "${manifest.game.id}" is no longer available`);
  const hash = gameSourceHash(game.id);
  if (hash !== manifest.game.hash) throw new Error(`Cannot resume: the ${game.name} rules or prompts changed since this tournament started (game hash ${manifest.game.hash} → ${hash}), so new games would not be comparable`);
  const all = loadContestants();
  const changed = manifest.entrants.filter((e) => {
    const c = all.find((x) => x.id === e.id);
    return !c || contestantConfigHash(c) !== e.configHash;
  });
  if (changed.length) throw new Error(`Cannot resume: these models were changed or removed since the tournament started: ${changed.map((e) => e.label).join(', ')}`);
  if (opts.maxCostUsd !== undefined) manifest.settings.maxCostUsd = opts.maxCostUsd === null ? undefined : opts.maxCostUsd;
  // "My budget": resuming is also held to the monthly budget (the limit covers what the tournament already spent).
  const budgetGate = gateResume(manifest.settings.maxCostUsd, tournamentSpentUsd(id), 'tournament');
  if (budgetGate.clamped) manifest.settings = { ...manifest.settings, maxCostUsd: budgetGate.capUsd, budgetNote: budgetGate.message };
  manifest.error = undefined;
  launch(manifest);
}

export function cancelTournament(id: string): boolean {
  const t = active.get(id);
  if (!t) return false;
  t.controller.abort();
  return true;
}

/** Tournaments left "running" by a crashed process become "interrupted" (resumable). */
export function recoverInterruptedTournaments(): void {
  for (const id of listTournamentIds()) {
    if (active.has(id)) continue;
    const m = readTournament(id);
    if (m && (m.status === 'running' || m.status === 'queued')) {
      m.status = 'interrupted';
      writeTournament(m);
    }
  }
}

class BudgetReached extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'BudgetReached';
  }
}

const emptyMetrics = (): SideMetrics => ({ costUsd: 0, inputTokens: 0, outputTokens: 0, reasoningTokens: 0, apiCalls: 0, retries: 0, ms: 0 });

function metricsOf(r: CaseRecorder): SideMetrics {
  return {
    costUsd: Math.round(r.costUsd * 1e8) / 1e8,
    inputTokens: r.usage.inputTokens + r.usage.cachedInputTokens,
    outputTokens: r.usage.outputTokens,
    reasoningTokens: r.usage.reasoningTokens,
    apiCalls: r.apiCalls,
    retries: r.retries,
    ms: r.generationMs,
  };
}

function stateOf(manifest: TournamentManifest, extraSpend = 0): TournamentState {
  return computeState(manifest, readGames(manifest.id).map(toGameLite), spentUsd(manifest.id) + extraSpend);
}

function launch(manifest: TournamentManifest): void {
  const settings = loadSettings();
  const providers = loadProviders();
  const game = getGame(manifest.game.id);
  const controller = new AbortController();
  const events = new EventEmitter();
  events.setMaxListeners(100);
  const live = new Map<string, LiveGame>();
  const t: ActiveTournament = { manifest, controller, events, live, liveSpend: () => 0, done: Promise.resolve() };
  active.set(manifest.id, t);
  const emit = (e: ArenaEvent) => events.emit('event', e);
  const log = (level: 'info' | 'warn' | 'error', message: string) => emit({ type: 'log', tournamentId: manifest.id, level, message, at: now() });

  const onManualRequest = (request: ManualRequest) => {
    if (request.runId === manifest.id) emit({ type: 'manual.request', tournamentId: manifest.id, request });
  };
  const onManualResolved = (request: ManualRequest) => {
    if (request.runId === manifest.id) emit({ type: 'manual.resolved', tournamentId: manifest.id, requestId: request.id });
  };
  manualEvents.on('request', onManualRequest);
  manualEvents.on('resolved', onManualResolved);

  const semaphores = new Map<string, Semaphore>();
  const targets = new Map<string, CallTarget>();
  const targetFor = (c: Contestant): CallTarget => {
    let target = targets.get(c.id);
    if (!target) {
      const p = providers.find((x) => x.id === c.provider);
      if (!p) throw new Error(`Provider "${c.provider}" is not configured`);
      let sem = semaphores.get(p.id);
      if (!sem) semaphores.set(p.id, (sem = new Semaphore(p.maxConcurrency ?? 8)));
      target = { contestant: c, adapter: createAdapter(c, p, { noRoute: true }), semaphore: sem };
      targets.set(c.id, target);
    }
    return target;
  };
  const cap = manifest.settings.maxCostUsd;
  // Spend limit per call: every move and judge call reserves its worst case first (see engine/spend-guard.ts).
  const guard = cap !== undefined ? new SpendGuard(cap, spentUsd(manifest.id)) : undefined;
  const policy: CallPolicy = { maxRetries: settings.maxRetries, temperature: manifest.settings.temperature, defaultMaxOutputTokens: manifest.settings.maxOutputTokens, ...(guard ? { spend: guard } : {}) };
  const entrant = new Map(manifest.entrants.map((e) => [e.id, e]));
  const judgePool = game.judge ? arenaJudgePool().judges.map((j) => asJudge(j, settings.judgeEffort)) : [];
  const inFlightRecorders = new Set<CaseRecorder>();
  const liveSpend = () => [...inFlightRecorders].reduce((s, r) => s + r.costUsd, 0);
  t.liveSpend = liveSpend;
  let budgetHit = false;
  // Speed games: each player's measured speed in this tournament (seeded from games already played, on resume).
  const timeControl = manifest.settings.timeControl ?? null;
  const speeds = new Map<string, SpeedMeter>();
  // A player's first allowance uses its own earlier measurements (same model configuration), if there are any.
  const priors = timeControl ? priorSpeedSamples(manifest.entrants.filter((e) => !e.manual && !e.baseline).map((e) => e.configHash), manifest.id) : new Map<string, SpeedSample[]>();
  const speedOf = (id: string): SpeedMeter => {
    let m = speeds.get(id);
    if (!m) speeds.set(id, (m = new SpeedMeter(priors.get(entrant.get(id)?.configHash ?? '') ?? [])));
    return m;
  };
  if (timeControl) {
    for (const g of readGames(manifest.id))
      for (const seat of [0, 1] as const)
        for (const e of g.transcripts?.[seat] ?? []) if (!e.error && !e.judge) speedOf(g.players[seat]).observe({ outputTokens: e.usage.outputTokens, totalMs: e.totalMs, ttftMs: e.ttftMs });
  }

  // Streaming text, throttled to ~7 events/s per game.
  const thinking = new Map<string, { side: 0 | 1; text: string; attempt: number }>();
  const flush = setInterval(() => {
    for (const [key, d] of thinking) emit({ type: 'game.thinking', tournamentId: manifest.id, key, side: d.side, text: d.text, attempt: d.attempt });
    thinking.clear();
  }, 150);

  const runGame = async (slot: GameSlot & { matchId: string }): Promise<void> => {
    const ctrl = new AbortController();
    const onAbort = () => ctrl.abort();
    controller.signal.addEventListener('abort', onAbort, { once: true });
    const startedAt = now();
    const [p0, p1] = slot.players;
    // A hung API call must not stall the bracket: each move gets the per-case time limit (humans pasting replies get a week).
    // Speed games stop each call at the player's clock anyway; this outer limit only catches a hung connection.
    const moveLimitMs = slot.players.some((p) => entrant.get(p)?.manual) ? 7 * 24 * 3600 * 1000 : Math.max(settings.defaultTimeLimitSec * 1000, timeControl ? timeControl.minutes * 60_000 + 120_000 : 0);
    const initialClock = timeControl ? Math.round(timeControl.minutes * 60_000) : 0;
    let moveTimer: ReturnType<typeof setTimeout> | undefined;
    let timedOut = false;
    const liveGame: LiveGame = {
      key: slot.key,
      matchId: slot.matchId,
      gameNo: slot.gameNo,
      players: [p0, p1],
      moves: [],
      initial: game.snapshot(game.setup(createRng(slot.seed).fork('setup'), manifest.settings.game)),
      toMove: 0,
      thinking: '',
      strikes: [0, 0],
      metrics: [emptyMetrics(), emptyMetrics()],
      startedAt,
      turnStartedAt: startedAt,
      ...(timeControl ? { clockMs: [initialClock, initialClock] as [number, number], clockSince: startedAt, flagged: [false, false] as [boolean, boolean] } : {}),
    };
    live.set(slot.key, liveGame);
    emit({ type: 'game.started', tournamentId: manifest.id, game: liveGame, at: startedAt });
    const recorders: CaseRecorder[] = [];
    const judgeRecorders: CaseRecorder[] = [];
    let record: ArenaGameRecord | null = null;
    const checkBudget = () => {
      if (cap !== undefined && spentUsd(manifest.id) + liveSpend() >= cap) {
        budgetHit = true;
        throw new BudgetReached(`Budget cap of $${cap.toFixed(2)} reached. Resume with a higher cap to finish.`);
      }
    };
    // The judge step: this game's panel (no judge from either player's vendor), blinded material, one call per judge.
    const judge = async (state: unknown): Promise<ArenaJudging> => {
      const players = [entrant.get(p0)!, entrant.get(p1)!];
      const { judges, excludedVendors } = selectArenaPanel(judgePool, players);
      const seats = judges.map((j) => {
        const rec = createRecorder({
          target: targetFor(j),
          policy: { ...policy, temperature: 0 },
          signal: ctrl.signal,
          maxOutputTokens: 16000,
          role: 'judge',
          callContext: { runId: manifest.id, key: `${slot.key}-judge-${j.id}`, testId: `arena.${game.id}`, testName: `${game.name} · ${slot.matchId} game ${slot.gameNo} · judge`, caseId: slot.key },
          onRetry: (attempt, wait, err) => log('warn', `Judge ${j.label} · ${slot.key}: retry ${attempt} in ${(wait / 1000).toFixed(1)}s (${err.message.slice(0, 160)})`),
        });
        judgeRecorders.push(rec);
        inFlightRecorders.add(rec);
        return { id: j.id, label: j.label, vendor: j.vendor, handle: rec.handle, meter: () => rec.costUsd };
      });
      const noJudgesNote = judgePool.length
        ? `Every configured judge is from ${excludedVendors.join(' or ')}, the same vendor as one of the players, and judges never judge their own vendor. A person can judge it on the human judging screen.`
        : undefined;
      const j = await runJudgeStep({
        spec: game.judge!,
        state,
        seed: slot.seed,
        judges: seats,
        redactTerms: identityTerms(players),
        excludedVendors,
        noJudgesNote,
        beforeCall: checkBudget,
        signal: ctrl.signal,
        maxOutputTokens: 16000,
        onVerdict: (v) => log('info', `${slot.key}: ${v.judgeLabel} ${v.error ? `could not judge (${v.error})` : `picks ${entrant.get(slot.players[v.winner!])?.label ?? 'a side'}`}`),
      });
      const metrics = emptyMetrics();
      for (const r of judgeRecorders) {
        const m = metricsOf(r);
        metrics.costUsd += m.costUsd;
        metrics.inputTokens += m.inputTokens;
        metrics.outputTokens += m.outputTokens;
        metrics.reasoningTokens += m.reasoningTokens;
        metrics.apiCalls += m.apiCalls;
        metrics.retries += m.retries;
        metrics.ms += m.ms;
      }
      return { ...j, metrics, costUsd: Math.round(metrics.costUsd * 1e8) / 1e8, transcript: judgeRecorders.flatMap((r) => r.transcript.map((e) => ({ ...e, judge: true }))) };
    };
    try {
      for (const side of [0, 1] as const) {
        const e = entrant.get(slot.players[side]);
        if (!e) throw new Error(`Unknown entrant ${slot.players[side]}`);
        const rec = createRecorder({
          target: targetFor(e),
          policy,
          signal: ctrl.signal,
          maxOutputTokens: manifest.settings.maxOutputTokens,
          callContext: { runId: manifest.id, key: slot.key, testId: `arena.${game.id}`, testName: `${game.name} · ${slot.matchId} game ${slot.gameNo}`, caseId: slot.key },
          onDelta: (text) => {
            const d = thinking.get(slot.key);
            if (d && d.side === side) d.text += text;
            else thinking.set(slot.key, { side, text, attempt: 1 });
            liveGame.thinking = (liveGame.thinking + text).slice(-3000);
          },
          onRetry: (attempt, wait, err) => log('warn', `${e.label} · ${slot.key}: retry ${attempt} in ${(wait / 1000).toFixed(1)}s (${err.message.slice(0, 160)})`),
        });
        recorders.push(rec);
        inFlightRecorders.add(rec);
      }
      const engine = game.engine === 'turns' ? playTurnGame : game.engine === 'debate' ? playJudgedGame : playGame;
      const played: PlayedGameExt = await engine({
        judge: game.judge ? judge : undefined,
        gameNo: slot.gameNo,
        onPhase: (phase: string) => {
          liveGame.phase = phase;
          clearTimeout(moveTimer);
          // Judges get the per-call time limit each.
          moveTimer = setTimeout(() => {
            timedOut = true;
            ctrl.abort();
          }, moveLimitMs * Math.max(1, judgePool.length));
          emit({ type: 'game.phase', tournamentId: manifest.id, key: slot.key, phase, at: now() });
        },
        game,
        config: manifest.settings.game,
        seed: slot.seed,
        seats: [
          { handle: recorders[0]!.handle, meter: () => ({ costUsd: recorders[0]!.costUsd, inputTokens: recorders[0]!.usage.inputTokens + recorders[0]!.usage.cachedInputTokens, outputTokens: recorders[0]!.usage.outputTokens }) },
          { handle: recorders[1]!.handle, meter: () => ({ costUsd: recorders[1]!.costUsd, inputTokens: recorders[1]!.usage.inputTokens + recorders[1]!.usage.cachedInputTokens, outputTokens: recorders[1]!.usage.outputTokens }) },
        ],
        maxStrikes: manifest.settings.maxStrikes,
        maxOutputTokens: manifest.settings.maxOutputTokens,
        openingPlies: slot.suddenDeath ? SUDDEN_DEATH_OPENING_PLIES : 0,
        signal: ctrl.signal,
        beforeCall: checkBudget,
        ...(timeControl
          ? {
              clock: {
                timeControl,
                speed: [speedOf(p0), speedOf(p1)] as [SpeedMeter, SpeedMeter],
                // The Random Baseline answers instantly: its clock never runs.
                instant: [Boolean(entrant.get(p0)?.baseline), Boolean(entrant.get(p1)?.baseline)] as [boolean, boolean],
                reasoning: [reasons(entrant.get(p0)), reasons(entrant.get(p1))] as [boolean, boolean],
                maxOutputTokens: manifest.settings.maxOutputTokens,
              },
            }
          : {}),
        onTurn: (side, _ply, attempt, clockMs) => {
          clearTimeout(moveTimer);
          moveTimer = setTimeout(() => {
            timedOut = true;
            ctrl.abort();
          }, moveLimitMs);
          const d = thinking.get(slot.key);
          if (d) emit({ type: 'game.thinking', tournamentId: manifest.id, key: slot.key, side: d.side, text: d.text, attempt: d.attempt });
          thinking.delete(slot.key);
          liveGame.toMove = side;
          liveGame.phase = undefined;
          liveGame.thinking = '';
          liveGame.turnStartedAt = now();
          if (clockMs) {
            liveGame.clockMs = clockMs;
            liveGame.clockSince = liveGame.turnStartedAt;
          }
          emit({ type: 'game.turn', tournamentId: manifest.id, key: slot.key, side, at: liveGame.turnStartedAt, ...(clockMs ? { clockMs } : {}) });
          if (attempt > 1) log('info', `${entrant.get(slot.players[side])?.label ?? slot.players[side]} gets a retry on ${slot.key} (previous move rejected)`);
        },
        onMove: (move, strikes) => {
          liveGame.moves.push(move);
          liveGame.strikes = strikes;
          if (move.clockMs) {
            liveGame.clockMs = move.clockMs;
            liveGame.clockSince = now();
            if (move.flag) liveGame.flagged = [liveGame.flagged?.[0] || move.side === 0, liveGame.flagged?.[1] || move.side === 1];
          }
          liveGame.metrics = [metricsOf(recorders[0]!), metricsOf(recorders[1]!)];
          emit({ type: 'game.move', tournamentId: manifest.id, key: slot.key, move, strikes, metrics: liveGame.metrics, at: now() });
        },
      });
      record = {
        key: slot.key,
        tournamentId: manifest.id,
        matchId: slot.matchId,
        gameNo: slot.gameNo,
        seed: slot.seed,
        players: [p0, p1],
        status: played.judging?.status === 'awaiting-human' ? 'awaiting-judges' : 'ok',
        winner: played.winner,
        reason: played.reason,
        moves: played.moves,
        initial: played.initial,
        strikes: played.strikes,
        illegal: played.illegal,
        metrics: [metricsOf(recorders[0]!), metricsOf(recorders[1]!)],
        transcripts: [recorders[0]!.transcript, recorders[1]!.transcript],
        startedAt,
        finishedAt: now(),
        ...(played.margin ? { margin: played.margin } : {}),
        ...(played.judging ? { judging: played.judging } : {}),
        ...(played.clock ? { clock: played.clock, flags: [played.clock.flagged[0] ? 1 : 0, played.clock.flagged[1] ? 1 : 0] as [number, number] } : {}),
      };
      if (played.clock?.flagged.some(Boolean)) log('info', `${slot.key}: ${played.reason}`);
      if (record.status === 'awaiting-judges') log('warn', `${slot.key}: ${played.judging?.note ?? 'awaiting human judging'}`);
    } catch (err) {
      const outOfMoney = err instanceof BudgetReached || isSpendLimitError(err);
      if (outOfMoney) budgetHit = true;
      const aborted = (ctrl.signal.aborted && !timedOut) || outOfMoney;
      if (timedOut) err = new Error(`No reply within ${Math.round(moveLimitMs / 1000)} s for one move`);
      if (!aborted) log('error', `${slot.key}: ${(err as Error).message}`);
      record = {
        key: slot.key,
        tournamentId: manifest.id,
        matchId: slot.matchId,
        gameNo: slot.gameNo,
        seed: slot.seed,
        players: [p0, p1],
        status: aborted ? 'cancelled' : 'error',
        winner: null,
        reason: aborted ? (outOfMoney ? 'Stopped: spend limit reached' : 'Cancelled') : 'Error',
        moves: liveGame.moves,
        initial: liveGame.initial,
        strikes: liveGame.strikes,
        illegal: [0, 0],
        metrics: recorders.length === 2 ? [metricsOf(recorders[0]!), metricsOf(recorders[1]!)] : [emptyMetrics(), emptyMetrics()],
        transcripts: recorders.length === 2 ? [recorders[0]!.transcript, recorders[1]!.transcript] : [[], []],
        error: aborted ? undefined : (err as Error).message,
        startedAt,
        finishedAt: now(),
      };
      // Judge calls made before the stop still cost money: keep them on the record so the spend is counted.
      if (judgeRecorders.some((r) => r.apiCalls > 0)) {
        const cost = judgeRecorders.reduce((x, r) => x + r.costUsd, 0);
        record.judging = { ...judgingFrom([]), note: 'Stopped while judging', costUsd: Math.round(cost * 1e8) / 1e8, transcript: judgeRecorders.flatMap((r) => r.transcript) };
      }
    } finally {
      clearTimeout(moveTimer);
      controller.signal.removeEventListener('abort', onAbort);
      for (const r of [...recorders, ...judgeRecorders]) inFlightRecorders.delete(r);
      live.delete(slot.key);
      const d = thinking.get(slot.key);
      if (d) emit({ type: 'game.thinking', tournamentId: manifest.id, key: slot.key, side: d.side, text: d.text, attempt: d.attempt });
      thinking.delete(slot.key);
    }
    // Cancelled games with no API spend leave no trace; everything else is logged (spend always counts).
    const spent = record.metrics[0].apiCalls + record.metrics[1].apiCalls > 0 || judgeRecorders.some((r) => r.apiCalls > 0);
    if (record.status !== 'cancelled' || spent) appendGame(record);
    if (record.status !== 'cancelled') emit({ type: 'game.finished', tournamentId: manifest.id, game: toGameLite(record), at: now() });
  };

  t.done = (async () => {
    manifest.status = 'running';
    manifest.startedAt ??= now();
    manifest.finishedAt = undefined;
    writeTournament(manifest);
    emit({ type: 'tournament.status', tournamentId: manifest.id, status: 'running', at: now() });
    const inFlight = new Map<string, Promise<void>>();
    const failed = new Set<string>();
    let prevDone = new Set(stateOf(manifest).matches.filter((m) => m.status === 'done').map((m) => m.id));
    try {
      for (;;) {
        const state = stateOf(manifest, liveSpend());
        for (const m of state.matches) {
          if (m.status === 'done' && !prevDone.has(m.id)) emit({ type: 'match.finished', tournamentId: manifest.id, match: m, at: now() });
        }
        prevDone = new Set(state.matches.filter((m) => m.status === 'done').map((m) => m.id));
        emit({ type: 'tournament.progress', tournamentId: manifest.id, gamesDone: state.gamesDone, gamesTotal: state.gamesTotal, costUsd: state.costUsd, at: now() });
        if (state.complete) break;
        if (!controller.signal.aborted && !budgetHit) {
          if (cap !== undefined && state.costUsd >= cap) budgetHit = true;
          else {
            const ready = playableSlots(state, new Set([...inFlight.keys(), ...failed]), { pairsInOrder: game.sequentialPairs });
            while (inFlight.size < manifest.settings.concurrency && ready.length) {
              const slot = ready.shift()!;
              const p = runGame(slot).then(
                () => {
                  const g = readGames(manifest.id).find((x) => x.key === slot.key);
                  if (!g || (g.status !== 'ok' && g.status !== 'awaiting-judges')) failed.add(slot.key);
                  inFlight.delete(slot.key);
                },
                (err: unknown) => {
                  failed.add(slot.key);
                  inFlight.delete(slot.key);
                  log('error', `${slot.key}: ${(err as Error).message}`);
                },
              );
              inFlight.set(slot.key, p);
            }
          }
        }
        if (inFlight.size === 0) break;
        await Promise.race(inFlight.values());
      }
      const final = stateOf(manifest);
      if (final.complete) manifest.status = 'completed';
      else if (controller.signal.aborted) manifest.status = 'cancelled';
      else if (budgetHit) {
        manifest.status = 'cancelled';
        manifest.error = `Stopped: spend limit of $${(cap ?? 0).toFixed(2)} reached ($${final.costUsd.toFixed(4)} spent). Every finished game is kept; resume with a higher limit to finish.`;
        log('warn', manifest.error);
      } else if (!failed.size && final.awaitingJudges) {
        manifest.status = 'interrupted';
        manifest.error = awaitingMessage(final.awaitingJudges);
        log('warn', manifest.error);
      } else {
        manifest.status = 'failed';
        manifest.error = `${failed.size} game(s) could not be played (${[...failed].slice(0, 4).join(', ')}${failed.size > 4 ? ', …' : ''}). Fix the cause (see the log) and resume.`;
        log('error', manifest.error);
      }
    } catch (err) {
      manifest.status = 'failed';
      manifest.error = (err as Error).message;
      log('error', manifest.error);
    } finally {
      clearInterval(flush);
      manualEvents.off('request', onManualRequest);
      manualEvents.off('resolved', onManualResolved);
      manifest.finishedAt = now();
      writeTournament(manifest);
      emit({ type: 'tournament.status', tournamentId: manifest.id, status: manifest.status, at: now(), error: manifest.error });
      active.delete(manifest.id);
      events.emit('end');
    }
  })();
}

// ─────────────────────────────────────────────────────────────────────────────
// Reading
// ─────────────────────────────────────────────────────────────────────────────

export function tournamentDetail(id: string): TournamentDetail | null {
  const manifest = active.get(id)?.manifest ?? readTournament(id);
  if (!manifest) return null;
  const t = active.get(id);
  const games = readGames(id).map(toGameLite);
  return {
    manifest,
    state: computeState(manifest, games, spentUsd(id) + (t?.liveSpend() ?? 0)),
    games,
    active: Boolean(t),
    live: t ? [...t.live.values()] : [],
  };
}

export function gameRecord(id: string, key: string): ArenaGameRecord | null {
  return readGames(id).find((g) => g.key === key) ?? null;
}

export function listTournaments(): TournamentListItem[] {
  const out: TournamentListItem[] = [];
  for (const id of listTournamentIds()) {
    const m = active.get(id)?.manifest ?? readTournament(id);
    if (!m) continue;
    const state = computeState(m, readGames(id).map(toGameLite), spentUsd(id));
    out.push({
      id,
      name: m.name,
      status: m.status,
      createdAt: m.createdAt,
      finishedAt: m.finishedAt,
      game: m.game,
      format: m.settings.format,
      entrants: m.entrants.map((e) => ({ id: e.id, label: e.label, color: e.color, seed: e.seed })),
      champion: state.champion,
      gamesDone: state.gamesDone,
      gamesTotal: state.gamesTotal,
      costUsd: state.costUsd,
      fingerprint: m.fingerprint,
    });
  }
  return out;
}

/** Stable seed for callers that want a fresh random tournament seed. */
export function randomSeed(): number {
  return hashString(`${Date.now()}|${Math.random()}`);
}

// ─────────────────────────────────────────────────────────────────────────────
// Human judging (judged games without an eligible judge panel)
// ─────────────────────────────────────────────────────────────────────────────

export function awaitingMessage(n: number): string {
  return `${n} judged game${n === 1 ? ' is' : 's are'} waiting for human judging: open "Judge" on this tournament. It continues automatically once ${n === 1 ? 'it is' : 'they are'} judged.`;
}

/** The judge the human verdict is recorded under (and the seed of its Side A/B mapping). */
const HUMAN_JUDGE = 'human';

export interface JudgingPacket {
  key: string;
  matchId: string;
  roundName: string;
  gameNo: number;
  gameId: string;
  /** Blinded judge material + instructions; "Side A" is always the same seat for the same game (seeded). */
  material: string;
  rubric: Array<{ key: string; label: string; help: string }>;
  note?: string;
}

// eslint-disable-next-line @typescript-eslint/no-explicit-any
function replayState(game: ArenaGame<any>, g: ArenaGameRecord, config: TournamentManifest['settings']['game']): unknown {
  let state = game.setup(createRng(g.seed).fork('setup'), config);
  for (const m of g.moves) if (m.kind !== 'verdict') state = game.play(state, m.move);
  return state;
}

/** Blinded packets for every game waiting for a human verdict (no model names, Side A/B only). */
export function judgingPackets(id: string): JudgingPacket[] {
  const manifest = readTournament(id);
  if (!manifest) throw new Error('Tournament not found');
  const game = getGame(manifest.game.id);
  if (!game.judge) return [];
  const state = computeState(manifest, readGames(id).map(toGameLite));
  const roundOf = new Map(state.matches.map((m) => [m.id, m.roundName]));
  return readGames(id)
    .filter((g) => g.status === 'awaiting-judges')
    .map((g) => {
      const players = g.players.map((p) => manifest.entrants.find((e) => e.id === p)!).filter(Boolean);
      const st = replayState(game, g, manifest.settings.game);
      return {
        key: g.key,
        matchId: g.matchId,
        roundName: roundOf.get(g.matchId) ?? g.matchId,
        gameNo: g.gameNo,
        gameId: game.id,
        material: judgePacket(game.judge!, st, sideAFor(g.seed, HUMAN_JUDGE), identityTerms(players)),
        rubric: game.judge!.rubric,
        note: g.judging?.note,
      };
    });
}

export interface HumanVerdictInput {
  winner: 'A' | 'B';
  /** Optional rubric scores as the human saw them (Side A / Side B). */
  scores?: { side_a?: Record<string, number>; side_b?: Record<string, number> };
  rationale?: string;
}

/** Record a human verdict for a game awaiting judges; continues the tournament when nothing else is waiting. */
export function submitHumanVerdict(id: string, key: string, input: HumanVerdictInput): { record: ArenaGameRecord; resumed: boolean } {
  if (active.has(id)) throw new Error('Wait until the tournament has stopped (it is still running)');
  const manifest = readTournament(id);
  if (!manifest) throw new Error('Tournament not found');
  const game = getGame(manifest.game.id);
  const g = readGames(id).find((x) => x.key === key);
  if (!g) throw new Error('Game not found');
  if (g.status !== 'awaiting-judges') throw new Error('This game is not waiting for a verdict');
  if (input?.winner !== 'A' && input?.winner !== 'B') throw new Error('winner must be "A" or "B"');
  const sideA = sideAFor(g.seed, HUMAN_JUDGE);
  const winner = (input.winner === 'A' ? sideA : 1 - sideA) as 0 | 1;
  const rubric = game.judge?.rubric ?? [];
  const read = (o?: Record<string, number>) => {
    if (!o || !rubric.length) return null;
    const out: Record<string, number> = {};
    for (const r of rubric) {
      const x = Number(o[r.key]);
      if (!Number.isFinite(x)) return null;
      out[r.key] = Math.max(1, Math.min(10, Math.round(x)));
    }
    return out;
  };
  const a = read(input.scores?.side_a);
  const b = read(input.scores?.side_b);
  const verdict: JudgeVerdict = {
    judgeId: HUMAN_JUDGE,
    judgeLabel: 'Human judge',
    vendor: '—',
    sideA,
    winner,
    ...(a && b ? { scores: (sideA === 0 ? [a, b] : [b, a]) as [Record<string, number>, Record<string, number>] } : {}),
    rationale: String(input.rationale ?? '').replace(/\s+/g, ' ').trim().slice(0, 600),
    costUsd: 0,
    human: true,
  };
  const prev = g.judging;
  const judging = judgingFrom([...(prev?.verdicts ?? []).filter((v) => !v.error), verdict], { excludedVendors: prev?.excludedVendors, metrics: prev?.metrics, transcript: prev?.transcript });
  judging.costUsd = prev?.costUsd ?? 0;
  const moves = g.moves.slice();
  const last = moves[moves.length - 1];
  if (last?.kind === 'verdict') moves[moves.length - 1] = { ...last, side: judging.winner ?? 0, label: `Verdict: ${judging.decision}`, snapshot: { ...(last.snapshot as object), verdict: verdictSnapshot(judging) } };
  const record: ArenaGameRecord = {
    ...g,
    status: 'ok',
    winner: judging.winner,
    reason: judging.winner === null ? judging.decision : `${judging.decision} (human judge)`,
    moves,
    judging,
    amends: true,
    finishedAt: now(),
  };
  appendGame(record);
  const state = stateOf(manifest);
  let resumed = false;
  if (state.complete) {
    manifest.status = 'completed';
    manifest.error = undefined;
    manifest.finishedAt = now();
    writeTournament(manifest);
  } else if (state.awaitingJudges) {
    manifest.error = awaitingMessage(state.awaitingJudges);
    writeTournament(manifest);
  } else if (manifest.status === 'interrupted' && playableSlots(state, new Set(), { pairsInOrder: game.sequentialPairs }).length) {
    try {
      resumeTournament(id);
      resumed = true;
    } catch (err) {
      // The verdict is saved either way; a used-up monthly budget only stops the tournament carrying on by itself.
      if (!isBudgetBlockedError(err)) throw err;
      manifest.error = (err as Error).message;
      writeTournament(manifest);
    }
  }
  return { record, resumed };
}
