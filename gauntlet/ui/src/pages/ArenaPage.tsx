/** The Arena — list of head-to-head tournaments. */
import { useAsync, useInterval } from '../hooks.ts';
import { Link, pathOf } from '../router.tsx';
import { useViewerCaption } from '../context.tsx';
import { Empty, ErrorState, LoadingPage, PageHead, RunStatusBadge } from '../components/ui.tsx';
import { Icon } from '../components/icons.tsx';
import { fmtCost, fmtRelative } from '../format.ts';
import { arenaApi } from '../arena/client.ts';
import { formatName } from '../arena/useTournament.ts';
import { ArenaIcon, GameGlyph } from '../arena/ArenaIcon.tsx';
import { ModelMonogram } from '../components/viz/ModelBadge.tsx';
import { TrophySvg } from '../components/viz/TrophySvg.tsx';
import '../styles/setup.css';
import '../arena/arena.css';
import '../arena/formats.css';

const isLive = (t: { status: string }) => t.status === 'running' || t.status === 'queued';

export default function ArenaPage() {
  const { data, error, loading, reload } = useAsync(() => arenaApi.list(), []);
  const running = (data ?? []).some(isLive);
  useInterval(reload, running ? 4000 : null);
  useViewerCaption('The Arena: AI models play each other head to head. Every tournament here is a bracket of real games with every move checked by the harness.');

  return (
    <div className="page arena-page">
      <PageHead
        title="Tournaments"
        sub="Models play each other at chess, poker, Connect Four, debates and mock trials."
        actions={
          <Link to="/arena/new" className="btn primary">
            <Icon.Plus /> New tournament
          </Link>
        }
      />
      {error && !data ? (
        <ErrorState error={error} onRetry={reload} />
      ) : loading && !data ? (
        <LoadingPage />
      ) : !data?.length ? (
        <div className="card">
          <Empty
            icon={<ArenaIcon />}
            title="No tournaments yet"
            actions={
              <Link to="/arena/new" className="btn primary">
                <Icon.Plus /> Start the first tournament
              </Link>
            }
          >
            Pick a game and four or eight models. Tip: add the free Random Baseline for a dry run that costs nothing.
          </Empty>
        </div>
      ) : (
        <div className="ar-list">
          {[...data].sort((a, b) => Number(isLive(b)) - Number(isLive(a))).map((t) => {
            const champ = t.champion ? t.entrants.find((e) => e.id === t.champion) : null;
            const pct = t.gamesTotal ? Math.round((t.gamesDone / t.gamesTotal) * 100) : 0;
            return (
              <Link key={t.id} to={pathOf('arena', t.id)} className="ar-card card">
                <GameGlyph gameId={t.game.id} />
                <div className="ar-card-t">
                  <h2>{t.name}</h2>
                  <span>
                    {t.game.name}, {formatName(t.format).toLowerCase()}, {t.entrants.length} models
                  </span>
                </div>
                <div className="ar-card-r">
                  {champ ? (
                    <>
                      <span className="ar-won">
                        <TrophySvg className="ar-cup" /> Winner
                      </span>
                      <strong>
                        <ModelMonogram label={champ.label} color={champ.color} size="sm" /> {champ.label}
                      </strong>
                    </>
                  ) : (
                    <>
                      <span className="ar-won">
                        <RunStatusBadge status={t.status} />
                      </span>
                      <span className="ar-prog tnum">
                        <span className="bar">
                          <i style={{ width: `${pct}%` }} />
                        </span>
                        {t.gamesDone} of {t.gamesTotal} games
                      </span>
                    </>
                  )}
                </div>
                <div className="ar-card-foot">
                  <span className="ar-faces">
                    {t.entrants
                      .slice()
                      .sort((a, b) => a.seed - b.seed)
                      .map((e) => (
                        <ModelMonogram key={e.id} label={e.label} color={e.color} size="sm" baseline={/^random/i.test(e.id)} title={`Seed ${e.seed}: ${e.label}`} />
                      ))}
                  </span>
                  <span className="tnum">
                    {fmtCost(t.costUsd)}, {fmtRelative(t.createdAt)}
                  </span>
                </div>
              </Link>
            );
          })}
        </div>
      )}
      <details className="su-opts ar-how">
        <summary>
          <Icon.ChevronRight />
          <b>How a tournament stays fair</b>
        </summary>
        <div className="su-opts-body">
          <ul className="bullets">
            <li>Each pairing plays both sides, so nobody gets an unfair first move.</li>
            <li>Every move is a fresh prompt with the full rules. An illegal move gets one retry, then a strike.</li>
            <li>Speed 4+0 by default: each model has 4 minutes per game on its own chess clock.</li>
            <li>Debates and trials are judged by AIs from other companies, who never see a model name.</li>
          </ul>
        </div>
      </details>
    </div>
  );
}
