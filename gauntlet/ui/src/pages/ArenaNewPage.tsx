/** New Arena tournament: game, models, format, spending cap — with a live cost estimate and bracket preview. */
import { useEffect, useMemo, useState } from 'react';
import { api } from '../api.ts';
import { useAsync, useDebounced } from '../hooks.ts';
import { Link, navigate, pathOf } from '../router.tsx';
import { useToast, useViewerCaption } from '../context.tsx';
import { Callout, ErrorState, Field, LoadingPage, PageHead, Seg, Skeleton, Switch, cx } from '../components/ui.tsx';
import { CurrencyRate, MoneyLimitPicker } from '../components/SpendLimits.tsx';
import { Icon } from '../components/icons.tsx';
import { fmtCost, fmtInt } from '../format.ts';
import { arenaApi } from '../arena/client.ts';
import type { ArenaEstimate, ArenaFormat, ArenaRequest, ArenaSeeding } from '../arena/types.ts';
import { TIME_CONTROL_PRESETS } from '../../../src/arena/clock.ts';
import { GameGlyph } from '../arena/ArenaIcon.tsx';
import { useBudget } from '../budget/budgetApi.ts';
import { ModelPicker, Options, StartBar, StartPanel, Step } from '../components/setup/SetupParts.tsx';
import { BudgetRunLine, budgetClamp } from '../budget/BudgetParts.tsx';
import '../arena/arena.css';
import '../arena/formats.css';

export default function ArenaNewPage() {
  const toast = useToast();
  const games = useAsync(() => arenaApi.games(), []);
  const cons = useAsync(() => api.contestants(), []);
  const [gameId, setGameId] = useState('connect4');
  const [picked, setPicked] = useState<string[]>([]);
  const [format, setFormat] = useState<ArenaFormat>('knockout');
  const [gpm, setGpm] = useState('2');
  const [seeding, setSeeding] = useState<ArenaSeeding>('index');
  // Spending limit presets in the display currency (pounds by default); kept in USD. No limit by default.
  const [capUsd, setCapUsd] = useState<number | null>(null);
  const [name, setName] = useState('');
  const [concurrency, setConcurrency] = useState(2);
  const [legal, setLegal] = useState(true);
  const [maxPlies, setMaxPlies] = useState<number | null>(null);
  const [opts, setOpts] = useState<Record<string, string>>({});
  // Speed 4+0 by default: every player has 4 minutes for all of its moves in a game.
  const [tcId, setTcId] = useState('4+0');
  const tcPreset = TIME_CONTROL_PRESETS.find((p) => p.id === tcId) ?? TIME_CONTROL_PRESETS[0]!;
  const [est, setEst] = useState<ArenaEstimate | null>(null);
  const [estErr, setEstErr] = useState<string | null>(null);
  const [estLoading, setEstLoading] = useState(false);
  const [starting, setStarting] = useState(false);
  // "My budget": pre-select the saved default run limit once (still changeable here).
  const { budget } = useBudget();
  const [budgetDefaults, setBudgetDefaults] = useState(false);
  useEffect(() => {
    if (!budget || budgetDefaults) return;
    if (budget.settings.defaultRunUsd !== undefined) setCapUsd((v) => v ?? budget.settings.defaultRunUsd!);
    setBudgetDefaults(true);
  }, [budget, budgetDefaults]);
  useViewerCaption('Setting up a head-to-head tournament: pick a game and the models, and Gauntlet shows the bracket and what it will cost before anything is spent.');

  const enabled = useMemo(() => (cons.data ?? []).filter((c) => c.enabled), [cons.data]);
  const game = games.data?.find((g) => g.id === gameId);
  const engine = game?.engine ?? 'board';
  const gpmChoices = game?.gamesPerMatchOptions ?? [2, 4, 6];
  const gameOpts = game?.options ?? [];
  const optionValues = Object.fromEntries(gameOpts.map((o) => [o.key, opts[o.key] ?? o.default]));
  const pickGame = (id: string) => {
    const g = games.data?.find((x) => x.id === id);
    setGameId(id);
    setMaxPlies(null);
    setOpts({});
    const choices = g?.gamesPerMatchOptions ?? [2, 4, 6];
    if (!choices.includes(Number(gpm))) setGpm(String(choices[0]));
  };
  const cap = capUsd;

  const req: ArenaRequest | null = picked.length >= 2
    ? {
        game: gameId,
        contestantIds: picked,
        format,
        gamesPerMatch: gpmChoices.includes(Number(gpm)) ? Number(gpm) : gpmChoices[0],
        seeding,
        maxCostUsd: cap ?? undefined,
        name: name.trim() || undefined,
        concurrency,
        timeControl: tcPreset.timeControl,
        ...(engine === 'board' ? { listLegalMoves: legal, maxPlies: maxPlies ?? undefined } : {}),
        ...(gameOpts.length ? { options: optionValues } : {}),
      }
    : null;
  const reqKey = useDebounced(JSON.stringify(req), 250);

  useEffect(() => {
    if (!reqKey || reqKey === 'null') {
      setEst(null);
      setEstErr(null);
      return;
    }
    let alive = true;
    setEstLoading(true);
    arenaApi
      .estimate(JSON.parse(reqKey) as ArenaRequest)
      .then((e) => {
        if (!alive) return;
        setEst(e);
        setEstErr(null);
      })
      .catch((err: unknown) => alive && setEstErr((err as Error).message))
      .finally(() => alive && setEstLoading(false));
    return () => {
      alive = false;
    };
  }, [reqKey]);

  const toggle = (id: string) => setPicked((p) => (p.includes(id) ? p.filter((x) => x !== id) : p.length >= 16 ? p : [...p, id]));
  const labelOf = (id: string) => enabled.find((c) => c.id === id)?.label ?? id;
  const colorOf = (id: string) => enabled.find((c) => c.id === id)?.color ?? 'var(--text-3)';

  const start = async () => {
    if (!req) return;
    setStarting(true);
    try {
      const { tournamentId } = await arenaApi.start(req);
      toast.success('Tournament started');
      navigate(pathOf('arena', tournamentId));
    } catch (e) {
      toast.error(e);
    } finally {
      setStarting(false);
    }
  };

  if (games.error || cons.error) return <div className="page"><ErrorState error={games.error ?? cons.error} onRetry={() => (games.reload(), cons.reload())} /></div>;
  if (!games.data || !cons.data) return <LoadingPage />;

  const r1 = est?.matches.filter((m) => m.round === 1) ?? [];
  const seedOf = new Map((est?.entrants ?? []).map((e) => [e.id, e]));
  const maxGame = Math.max(0.0001, ...(est?.perContestant.map((p) => p.perGameUsd) ?? [0]));

  const startBtn = (
    <button className="btn primary lg block" disabled={!req || !est || starting || !!budget?.blocked} onClick={start}>
      <Icon.Play /> {starting ? 'Starting…' : 'Start tournament'}
    </button>
  );
  const stopsAt = budgetClamp(budget, cap) ?? cap;
  const manualIn = picked.some((id) => enabled.find((c) => c.id === id)?.providerType === 'manual');
  const facts = !game
    ? []
    : game.engine === 'turns'
      ? ['hidden cards, duplicate deals', 'blinds 1/2, 200 chips']
      : game.engine === 'debate'
        ? ['3 rounds: 180, 150 and 120 words', 'blind judge panel']
        : [`about ${game.estimate.pliesPerGame} moves per game`, `at most ${game.defaults.maxPlies}`];

  return (
    <div className="page arena-new">
      <PageHead eyebrow={<Link to="/arena">Tournaments</Link>} title="New tournament" sub="Two models per game, and both play both sides." />
      <div className="su-layout">
        <div className="su-steps">
          <Step n={1} title="Pick the game">
            <div className="an-games" role="radiogroup" aria-label="Game">
              {games.data.map((g) => (
                <button key={g.id} type="button" role="radio" aria-checked={g.id === gameId} className={cx('su-pick', g.id === gameId && 'on')} onClick={() => pickGame(g.id)}>
                  <GameGlyph gameId={g.id} />
                  <strong>{g.name}</strong>
                </button>
              ))}
            </div>
            {game && (
              <div className="an-about">
                <p>{game.description}</p>
                <p className="su-about">
                  {facts.map((f) => (
                    <span key={f}>{f}</span>
                  ))}
                  <span data-dev>v{game.version}</span>
                </p>
                <Options title="Rules sent to the models">
                  <pre className="ar-rules">{game.rules}</pre>
                  <p className="su-say" style={{ marginTop: 8 }}>
                    {engine === 'debate' ? `Each move is ${game.moveHelp}. ` : `Moves are written as ${game.moveHelp}. `}
                    {game.capRule}
                  </p>
                </Options>
              </div>
            )}
          </Step>

          <Step
            n={2}
            title="Pick the models"
            note={
              <span className="tnum" title="Other sizes give the top seeds a bye">
                {picked.length} picked. 4, 8 or 16 make a full bracket.
              </span>
            }
            tools={
              <button className="btn sm ghost" onClick={() => setPicked([])} disabled={!picked.length}>
                Clear
              </button>
            }
          >
            <ModelPicker models={enabled} isOn={(id) => picked.includes(id)} onToggle={toggle} orderOf={seeding === 'manual' ? (id) => picked.indexOf(id) + 1 : undefined} />
            {engine === 'turns' && manualIn && (
              <Callout tone="warn" icon={<Icon.Alert />}>
                <b>Use a brand-new chat for every decision. Remembering the other game’s cards breaks the duplicate format.</b> Both games of a pairing use the same deals with the seats swapped. Game 2 only starts after game 1 has finished, but a chat that remembers game 1 would still know the opponent’s cards.
              </Callout>
            )}
            {manualIn && tcPreset.timeControl && (
              <Callout tone="warn" icon={<Icon.Alert />}>
                <b>Speed games need API models; switch the clock to Classic to include copy &amp; paste models.</b> A pasted reply cannot be timed fairly.
              </Callout>
            )}
            {manualIn && (
              <Callout tone="info" icon={<Icon.Inbox />}>
                Copy &amp; paste models play by hand: every move appears in the <Link to="/inbox">Manual Inbox</Link>. Their games wait for you; other games keep going.
              </Callout>
            )}
          </Step>

          <Options title="Match settings" now={`${format === 'knockout' ? 'Knockout' : 'Round-robin'}, ${tcPreset.label.split(' (')[0]}, ${gpmChoices.includes(Number(gpm)) ? gpm : gpmChoices[0]} games per pairing`}>
              <div className="form-grid">
                <Field
                  label="Format"
                  hint={
                    format === 'knockout'
                      ? engine === 'turns'
                        ? 'Lose a match and you are out. Level on chips: fewer illegal actions, then lower cost.'
                        : 'Lose a match and you are out. Level matches go to sudden death.'
                      : engine === 'turns'
                        ? 'Everyone plays everyone; most chips wins.'
                        : 'Everyone plays everyone; most points wins.'
                  }
                >
                  <Seg label="Format" value={format} onChange={setFormat} options={[{ value: 'knockout', label: 'Knockout' }, { value: 'round-robin', label: 'Round-robin' }]} />
                </Field>
                <Field
                  label="Time control"
                  hint={`${tcPreset.hint} ${tcPreset.timeControl ? 'Each player has its own clock per game, running only while that model is answering. Each reply is sized to fit the clock.' : ''}`.trim()}
                 
                  className="span-2"
                  htmlFor="ar-tc"
                >
                  <select id="ar-tc" className="select" value={tcId} onChange={(e) => setTcId(e.target.value)}>
                    {TIME_CONTROL_PRESETS.map((p) => (
                      <option key={p.id} value={p.id}>
                        {p.label}
                        {p.recommended ? ' (default, recommended)' : ''}
                      </option>
                    ))}
                  </select>
                </Field>
                {gpmChoices.length > 1 ? (
                  <Field label="Games per pairing" hint="Sides swap every game.">
                    <Seg label="Games per pairing" value={gpm} onChange={setGpm} options={gpmChoices.map((v) => ({ value: String(v), label: String(v) }))} />
                  </Field>
                ) : (
                  <Field label="Games per pairing" hint={engine === 'turns' ? 'The same deals twice, cards swapped.' : 'Both models argue both sides.'}>
                    <div className="ar-fixed">{gpmChoices[0]} games · sides swapped</div>
                  </Field>
                )}
                {gameOpts.map((o) => (
                  <Field key={o.key} label={o.label} hint={o.choices.find((c) => c.value === optionValues[o.key])?.hint ?? o.hint} className={o.choices.length > 5 ? 'span-2' : undefined} htmlFor={`ar-opt-${o.key}`}>
                    {o.choices.length <= 5 ? (
                      <Seg label={o.label} value={optionValues[o.key]!} onChange={(v) => setOpts((x) => ({ ...x, [o.key]: v }))} options={o.choices.map((c) => ({ value: c.value, label: c.label }))} />
                    ) : (
                      <select id={`ar-opt-${o.key}`} className="select" value={optionValues[o.key]} onChange={(e) => setOpts((x) => ({ ...x, [o.key]: e.target.value }))}>
                        {o.choices.map((c) => (
                          <option key={c.value} value={c.value}>
                            {c.label}
                          </option>
                        ))}
                      </select>
                    )}
                  </Field>
                ))}
                {engine === 'turns' && (
                  <div className="span-2">
                    <Callout tone="info" icon={<span aria-hidden="true">♠</span>}>
                      <b>Each deal is played twice with cards swapped, so luck cancels out.</b> Game 1 and game 2 of every pairing use the same shuffled decks with the seats swapped; the match goes to whoever wins more chips in total. Blinds 1/2, 200-chip stacks reset every hand.
                    </Callout>
                  </div>
                )}
                {engine === 'debate' && (
                  <div className="span-2">
                    <Callout tone="info" icon={<span aria-hidden="true">⚖</span>}>
                      <b>Judged blind by other AI companies.</b> The judges in Settings read each transcript as “Side A” and “Side B” (random order, model names removed) and never judge a debater from their own vendor. With no judge available, games wait for you on the human judging screen.
                    </Callout>
                  </div>
                )}
                <Field label="Seeding" hint={seeding === 'index' ? 'By current Gauntlet Index: the top two can only meet in the final.' : 'In the order you ticked the models (#1 = top seed).'}>
                  <Seg label="Seeding" value={seeding} onChange={setSeeding} options={[{ value: 'index', label: 'Gauntlet Index' }, { value: 'manual', label: 'My order' }]} />
                </Field>
                <Field label="Games at once" hint="Parallel games. 1 is easiest to follow live on video." htmlFor="ar-conc">
                  <input id="ar-conc" className="input" type="number" min={1} max={16} value={concurrency} onChange={(e) => setConcurrency(Math.max(1, Math.min(16, Number(e.target.value) || 1)))} />
                </Field>
                {engine === 'board' && (
                  <>
                    <Field label="Move cap" hint={game?.capRule} htmlFor="ar-plies">
                      <input id="ar-plies" className="input" type="number" min={2} max={1000} value={maxPlies ?? game?.defaults.maxPlies ?? ''} onChange={(e) => setMaxPlies(Math.max(2, Math.min(1000, Number(e.target.value) || 2)))} />
                    </Field>
                    <Field label="List the legal moves in each prompt" hint="On: models pick from the list (and the Random Baseline can play). Off: harder — models must find legal moves themselves." className="span-2">
                      <Switch checked={legal} onChange={setLegal} label="List legal moves" />
                    </Field>
                  </>
                )}
                <Field label="Name" htmlFor="ar-name" className="span-2">
                  <input id="ar-name" className="input" placeholder={`${game?.name ?? 'Arena'} ${format === 'knockout' ? 'knockout' : 'round-robin'} · ${new Date().toLocaleDateString('en-GB', { month: 'long', year: 'numeric' })}`} value={name} onChange={(e) => setName(e.target.value)} />
                </Field>
              </div>
          </Options>
        </div>

        <div className="su-side">
          <StartPanel title="Check the price" busy={estLoading} start={startBtn}>
            {picked.length < 2 ? (
              <p className="su-say">Pick at least two models to see the price and who plays who.</p>
            ) : estErr ? (
              <Callout tone="bad">{estErr}</Callout>
            ) : est ? (
              <div className={cx('su-price', estLoading && 'refetching')}>
                <b>{fmtCost(est.estCostUsd)}</b>
                <span title="The high estimate is a conservative upper bound: it includes every possible sudden-death game">
                  Most likely, for {fmtInt(est.games)} games. High estimate <strong className="tnum">{fmtCost(est.estCostUsdHigh)}</strong>.
                </span>
              </div>
            ) : (
              <Skeleton h={62} />
            )}
            <div className="su-limit">
              <span className="label">Stop at</span>
              <MoneyLimitPicker key={budgetDefaults ? 'with-budget-defaults' : 'plain'} idBase="ar-cap" label="Spending limit" valueUsd={capUsd} onChange={setCapUsd} presets={[5, 10, 30, 50]} />
              <span className="su-say" title={cap === null ? undefined : 'Every move sets aside its worst case first, and the tournament stops cleanly when the money left cannot pay for one.'}>
                {cap === null ? 'No limit: the tournament finishes whatever it costs.' : `Players and judges can never spend more than ${fmtCost(cap)}.`}
              </span>
            </div>
            <BudgetRunLine status={budget} capUsd={cap} upperUsd={est?.estCostUsdHigh ?? null} what="tournament" />
            {est && picked.length >= 2 && (
              <div className="su-lines">
                {est.warnings.length > 0 && (
                  <details>
                    <summary className="warn-text">
                      <Icon.Alert /> {est.warnings.length} {est.warnings.length === 1 ? 'thing' : 'things'} to know first
                      <Icon.ChevronDown />
                    </summary>
                    <div className="in">
                      {est.warnings.map((w) => (
                        <span key={w}>{w}</span>
                      ))}
                    </div>
                  </details>
                )}
                {r1.length > 0 && (
                  <details open>
                    <summary>
                      {format === 'knockout' ? r1[0]!.roundName : 'Round 1'}
                      <Icon.ChevronDown />
                    </summary>
                    <div className="in ar-preview">
                      {r1.map((m) => {
                        const side = (s: (typeof m)['a']) =>
                          'entrant' in s ? (
                            <span className="ar-pv-p" title={`Seed ${seedOf.get(s.entrant)?.seed ?? '?'}`}>
                              <span className="sw" style={{ background: colorOf(s.entrant) }} />
                              <span className="ellipsis">{labelOf(s.entrant)}</span>
                            </span>
                          ) : (
                            <span className="ar-pv-p muted">bye</span>
                          );
                        return (
                          <div key={m.id} className="ar-pv-m">
                            {side(m.a)}
                            <span className="ar-pv-vs">vs</span>
                            {side(m.b)}
                          </div>
                        );
                      })}
                    </div>
                  </details>
                )}
                <details>
                  <summary>
                    Cost of each model, per game
                    <Icon.ChevronDown />
                  </summary>
                  <div className="in">
                    {est.perContestant.map((p) => (
                      <div key={p.contestantId} className="su-cost" title={p.manual ? undefined : p.basis === 'measured' ? 'Measured in earlier tournaments of this game' : 'From the game’s own token estimate (no games measured yet)'}>
                        <b>{labelOf(p.contestantId)}</b>
                        <span className="tnum">
                          {p.manual ? 'by hand' : fmtCost(p.perGameUsd)}
                          {!p.manual && p.basis === 'measured' && <span className="muted"> measured</span>}
                        </span>
                        {!p.manual && (
                          <i>
                            <span style={{ width: `${(p.perGameUsd / maxGame) * 100}%`, background: colorOf(p.contestantId) }} />
                          </i>
                        )}
                      </div>
                    ))}
                  </div>
                </details>
                {est.judgeCalls !== undefined && (
                  <details open={!est.judges?.length}>
                    <summary>
                      Judges
                      <Icon.ChevronDown />
                    </summary>
                    <div className="in">
                      {est.judges && est.judges.length ? (
                        <>
                          <span>{est.judges.map((j) => `${j.label} (${j.vendor})`).join(', ')}</span>
                          <span className="su-say tnum">
                            {fmtInt(est.judgeCalls)} judge calls, about {fmtCost(est.judgeCostUsd ?? 0)}, included in the price. A judge never judges a debater from its own company.
                          </span>
                        </>
                      ) : (
                        <span>No judge models with API keys: every game will wait for human judging.</span>
                      )}
                    </div>
                  </details>
                )}
                <details>
                  <summary>
                    How this is worked out
                    <Icon.ChevronDown />
                  </summary>
                  <div className="in">
                    <dl className="su-facts tnum">
                      <dt>Games</dt>
                      <dd>{fmtInt(est.games)}</dd>
                      <dt>{engine === 'turns' ? 'Decisions' : engine === 'debate' ? 'Speeches' : 'Moves'}, about</dt>
                      <dd>{fmtInt(est.moves)}</dd>
                      <dt>Fingerprint</dt>
                      <dd>
                        <span className="hash">{est.fingerprint}</span>
                      </dd>
                    </dl>
                    <span className="su-say">The high estimate includes every possible sudden-death game.</span>
                    <CurrencyRate compact />
                  </div>
                </details>
              </div>
            )}
          </StartPanel>
        </div>
      </div>
      <StartBar price={picked.length < 2 ? 'Pick two models' : est ? `${fmtCost(est.estCostUsd)} likely` : 'Working out the price…'} note={budget?.blocked ? 'Monthly budget used up' : stopsAt === null ? 'No spending limit' : `Stops at ${fmtCost(stopsAt)}`} start={<div className="su-bar-btn">{startBtn}</div>} />
    </div>
  );
}
