/**
 * "How to use Gauntlet": the whole app in one readable page. What it does, starting it, running a test,
 * what every number, bar and colour means, every screen, making a video, costs, and fixing problems.
 * The pictures are drawn with the app's own styles and invented models, so they follow the theme and never go stale.
 */
import { useEffect, useState, type ReactNode } from 'react';
import { Link, setQuery, useRoute } from '../router.tsx';
import { PageHead, cx } from '../components/ui.tsx';
import { ModelMonogram } from '../components/viz/ModelBadge.tsx';
import { useViewerCaption } from '../context.tsx';
import { SCORE_BANDS } from '../components/clarity/plain.ts';
import { GUIDE_SCREENS } from './screens.ts';
import './guide.css';

const PARTS: Array<{ id: string; title: string; body: () => ReactNode }> = [
  { id: 'what', title: 'What Gauntlet does', body: What },
  { id: 'start', title: 'Start it up', body: Start },
  { id: 'first', title: 'Run your first test', body: First },
  { id: 'reading', title: 'What the results show', body: Reading },
  { id: 'marking', title: 'How answers are marked', body: Marking },
  { id: 'screens', title: 'Every screen', body: Screens },
  { id: 'video', title: 'Make a video', body: Video },
  { id: 'nokey', title: 'Test a chatbot with no key', body: NoKey },
  { id: 'cost', title: 'Keep costs under control', body: Cost },
  { id: 'fix', title: 'Fix a problem', body: Fix },
];

export default function HowToPage() {
  useViewerCaption('How Gauntlet works, in plain English.');
  const { query } = useRoute();
  const asked = query.get('s');
  const [here, setHere] = useState(PARTS[0]!.id);

  // A link such as #/howto?s=reading opens at that part.
  useEffect(() => {
    if (asked) requestAnimationFrame(() => document.getElementById(`howto-${asked}`)?.scrollIntoView({ block: 'start' }));
  }, [asked]);

  // The contents list follows the reader.
  useEffect(() => {
    const onScroll = () => {
      const line = window.innerHeight * 0.3;
      let cur = PARTS[0]!.id;
      for (const p of PARTS) {
        const el = document.getElementById(`howto-${p.id}`);
        if (el && el.getBoundingClientRect().top <= line) cur = p.id;
      }
      if (window.innerHeight + window.scrollY >= document.documentElement.scrollHeight - 4) cur = PARTS[PARTS.length - 1]!.id;
      setHere(cur);
    };
    onScroll();
    window.addEventListener('scroll', onScroll, { passive: true });
    return () => window.removeEventListener('scroll', onScroll);
  }, []);

  const jump = (id: string) => {
    setQuery({ s: id });
    document.getElementById(`howto-${id}`)?.scrollIntoView({ block: 'start' });
  };

  return (
    <div className="page howto-page">
      <PageHead
        title="How to use Gauntlet"
        sub="What it does, how to work it, and what everything on the screen means."
        actions={
          <button type="button" className="btn no-broadcast" onClick={() => window.print()}>
            Print or save as PDF
          </button>
        }
      />
      <div className="howto">
        <nav className="howto-toc no-broadcast" aria-label="In this guide">
          <ol>
            {PARTS.map((p) => (
              <li key={p.id}>
                <button type="button" className={cx(here === p.id && 'on')} aria-current={here === p.id ? 'true' : undefined} onClick={() => jump(p.id)}>
                  {p.title}
                </button>
              </li>
            ))}
          </ol>
        </nav>
        <article className="howto-body">
          {PARTS.map((p) => (
            <section key={p.id} id={`howto-${p.id}`} aria-labelledby={`howto-h-${p.id}`}>
              <h2 id={`howto-h-${p.id}`}>{p.title}</h2>
              <p.body />
            </section>
          ))}
        </article>
      </div>
    </div>
  );
}

function What() {
  return (
    <>
      <p className="lead">Gauntlet gives AI models the same questions, marks every answer by the same rules, and shows you who did best.</p>
      <ol className="ht-flow">
        <li>
          <b>Same questions</b>
          <span>Every model gets exactly the same words, in a fresh chat, with no internet or tools.</span>
        </li>
        <li>
          <b>Marked fairly</b>
          <span>Most answers are checked by the computer against a proven answer. No opinions.</span>
        </li>
        <li>
          <b>A score out of 100</b>
          <span>Scores are averaged, so one lucky answer can’t win it.</span>
        </li>
        <li>
          <b>Ready to show</b>
          <span>Turn any result into full-screen slides for a video.</span>
        </li>
      </ol>
      <p>
        It covers logic, maths, coding, following instructions, honesty, long documents, games, pictures, real <Link to="/business">business jobs</Link> and <Link to="/life">everyday admin</Link>.
        Models are told at the start of every question not to cheat, and an answer that breaks the rules scores nothing.
      </p>
      <p>Everything runs on your own computer. Your keys and results stay there; only the questions go out, to the AI companies you choose.</p>
    </>
  );
}

function Start() {
  return (
    <>
      <h3>The first time (Windows)</h3>
      <ol className="ht-steps">
        <li>
          Right-click the Gauntlet zip, choose <b>Properties</b>, tick <b>Unblock</b>, press <b>OK</b>.
        </li>
        <li>
          Right-click the zip again, choose <b>Extract All…</b>, then <b>Extract</b>.
        </li>
        <li>
          Open the folder and double-click <b>start-gauntlet.bat</b>. If Windows warns you, choose <b>More info</b>, then <b>Run anyway</b>. If it offers to install Node.js, press <b>Y</b>, then start it again.
        </li>
        <li>Your browser opens on Gauntlet. The first start takes a minute or two.</li>
      </ol>
      <p>
        <b>Keep the black window open</b> while you use Gauntlet. Closing it stops everything.
      </p>
      <h3>After that</h3>
      <p>
        Double-click <b>Gauntlet</b> on your desktop.
      </p>
      <h3>Connect the AI models</h3>
      <ol className="ht-steps">
        <li>
          Get a key. A key is a long password that lets Gauntlet use an AI company’s models. <b>OpenRouter</b> is the easiest: one key reaches nearly every model.
        </li>
        <li>Add about £5 of credit on that company’s website.</li>
        <li>
          Open <Link to="/keys">Settings</Link>, click in the box and press <kbd>Ctrl</kbd> <kbd>V</kbd>. Gauntlet works out whose key it is, checks it for free and saves it.
        </li>
      </ol>
      <p>
        A chat subscription is not the same as a key. Some Claude plans do include monthly credit you can claim: the Anthropic steps in <Link to="/keys">Settings</Link> show how.
      </p>
      <h3>Updating</h3>
      <p>
        Unblock and extract the new zip anywhere, then double-click its <b>start-gauntlet.bat</b>. Your keys, results and settings are kept.
      </p>
    </>
  );
}

function First() {
  return (
    <>
      <ol className="ht-steps">
        <li>
          Press <Link to="/run/new">Run a test</Link>.
        </li>
        <li>
          Choose <b>Quick Check</b>. It has five short questions and costs about 2p.
        </li>
        <li>Tick two or three models.</li>
        <li>Look at the price, then press <b>Start run</b>.</li>
        <li>Watch the answers arrive. When it finishes, open the results.</li>
      </ol>
      <p>
        Want to try it for nothing? Tick only <b>Random Baseline</b>. It is a pretend model that guesses.
      </p>
      <h3>Which set of tests should I pick?</h3>
      <dl className="ht-pairs">
        <dt>Quick Check</dt>
        <dd>Checking that everything works.</dd>
        <dt>Quick Look</dt>
        <dd>A cheap first impression of a model, with a taste of almost every test.</dd>
        <dt>Core Gauntlet</dt>
        <dd>The main ranking. Use it for results you publish, with three repeats.</dd>
        <dt>Frontier and Horizon</dt>
        <dd>Much harder. For telling the very best models apart.</dd>
        <dt>Business and Everyday Life</dt>
        <dd>Real jobs, each with its own ranking.</dd>
        <dt>Can It Be Fooled?</dt>
        <dd>Short trick questions, made for YouTube Shorts.</dd>
      </dl>
      <h3>Why repeat each question?</h3>
      <p>Models don’t always give the same answer twice. Three repeats show whether a right answer was skill or luck.</p>
    </>
  );
}

const DEMO = { name: 'Example model', maker: 'Made-up company', color: '#3987e5' };

function Reading() {
  return (
    <>
      <p className="lead">Most screens are built from the same few pieces. Learn these once and you can read everything.</p>
      <figure className="ht-anatomy">
        <div className="ht-row">
          <span className="ht-cell" data-n="1">
            <span className="rank r1">1</span>
          </span>
          <span className="ht-cell ht-who" data-n="2">
            <ModelMonogram label={DEMO.name} color={DEMO.color} />
            <span>
              <b>{DEMO.name}</b>
              <small>{DEMO.maker}</small>
            </span>
          </span>
          <span className="ht-cell ht-score" data-n="3">
            76.1
          </span>
          <span className="ht-cell ht-bar" data-n="4">
            <i style={{ width: '76%', background: DEMO.color }} />
            <em style={{ left: '71%', width: '9%' }} />
          </span>
          <span className="ht-cell" data-n="5">
            <span className="heat ht-plain">67</span>
          </span>
          <span className="ht-cell" data-n="6">
            <span className="heat" style={{ background: DEMO.color, color: '#0b0c0e' }}>
              89
            </span>
          </span>
        </div>
        <figcaption>One row of the leaderboard (an example, not a real result)</figcaption>
      </figure>
      <ol className="ht-key">
        <li>
          <b>Rank.</b> First, second and third get gold, silver and bronze.
        </li>
        <li>
          <b>The model.</b> Each one has its own badge and colour. That colour means that model on every screen, chart and slide.
        </li>
        <li>
          <b>The score.</b> Out of 100. It is the average of the model’s scores in each category. 100 would be full marks on everything.
        </li>
        <li>
          <b>The bar and bracket.</b> The bar is the score. The bracket is the <b>likely range</b>: how far the score could move by luck. If two models’ brackets overlap, it is too close to call.
        </li>
        <li>
          <b>A category score.</b> How it did in one kind of test, such as maths. Stronger shading means higher.
        </li>
        <li>
          <b>A coloured category score.</b> The best in that column. Scan for a model’s colour to see what it is best at.
        </li>
      </ol>
      <p>
        <b>Click any score</b> and Gauntlet shows how it was worked out, down to every question and answer.
      </p>

      <h3>The guessing line</h3>
      <p>
        <b>Random Baseline</b> is not an AI. It answers at random, to show the score you would get by pure luck. It appears as a thin line across the bars. A model barely above it hasn’t really shown anything.
      </p>

      <h3>Green, amber and red</h3>
      <p>
        In a run, open <b>Every answer</b> to see each model on each test.
      </p>
      <ul className="ht-bands">
        {SCORE_BANDS.map((b) => (
          <li key={b.id}>
            <span className={`mcell band-${b.id}`}>{b.range}</span>
            {b.label}
          </li>
        ))}
      </ul>

      <h3>Medals</h3>
      <p>Every test awards a gold, a silver and a bronze. A model can win lots of medals without the top score, if it is brilliant at some things and poor at others.</p>

      <h3>Ladders and levels</h3>
      <p>
        Some tests are ladders with ten levels, each harder than the last. <b>L6</b> means the model passed levels 1 to 6 reliably, then fell. A lucky pass higher up is noted but doesn’t count. A small <b>~</b> means one of its levels was close.
      </p>

      <h3>Cost and speed</h3>
      <p>
        <b>Cost</b> is what that model’s answers cost you. <b>Cost per point</b> tells you about value: lower is better. <b>First word</b> is how long it waited before starting to answer. On the <b>Score vs cost</b> chart, up is better and left is cheaper.
      </p>

      <h3>Words you’ll see</h3>
      <dl className="ht-pairs">
        <dt>Demo data</dt>
        <dd>Made-up results that show the layout. Never quote them.</dd>
        <dt>Stale results</dt>
        <dd>Results from before a test or a model’s settings changed. They are left out to keep things fair. Run the test again to bring them back.</dd>
        <dt>Hand-copied</dt>
        <dd>Answers you pasted in from a chatbot. Marked the same way, but speed can’t be compared.</dd>
        <dt>Fair play</dt>
        <dd>A model broke the no-cheating rules. That answer scores nothing, and the result says so.</dd>
        <dt>Skipped</dt>
        <dd>The model can’t do that kind of test, such as looking at a picture. It isn’t counted as zero.</dd>
      </dl>
    </>
  );
}

function Marking() {
  return (
    <>
      <p>
        Every test’s own page says exactly what earns points, what loses them and what counts as a pass. Open the <Link to="/tests">Test library</Link> and click one. In general:
      </p>
      <dl className="ht-pairs wide">
        <dt>One right answer</dt>
        <dd>The computer compares the answer with one proven in advance. Maths, logic, reading documents and most business tests work this way.</dd>
        <dt>Several parts</dt>
        <dd>Points for each part that is right, so a nearly right answer scores more than a wrong one.</dd>
        <dt>Working code</dt>
        <dd>The model’s program is run against hidden checks. It either works or it doesn’t.</dd>
        <dt>Simulations and games</dt>
        <dd>The model plays, and its result is compared with the best possible one.</dd>
        <dt>A matter of taste</dt>
        <dd>A few tests, such as drawings, use a panel of AI judges. They never see the model’s name and never judge their own company. Where they disagree, you decide.</dd>
      </dl>
      <ul>
        <li>Models never see the answers.</li>
        <li>Two answers at once (“it’s 12 or 14”) is marked wrong.</li>
        <li>A blank answer, or one that ignores the format it was asked for, scores nothing where the format matters.</li>
        <li>
          Scores go question, then test, then category, then overall. Each step is a plain average. The full rules are in <Link to="/methodology">How scoring works</Link>.
        </li>
      </ul>
    </>
  );
}

function Screens() {
  return (
    <>
      <p>
        The menu is on the left. Related pages are tabs along the top. For more tools, press <b>Show all tools</b> at the bottom of the menu. Every page also has a <b>Help</b> button at the top.
      </p>
      {GUIDE_SCREENS.map((g) => (
        <div key={g.id} className="ht-group">
          <h3>{g.label}</h3>
          {g.screens.length > 1 && <p>{g.intro}</p>}
          <dl className="ht-screens">
            {g.screens.map((s) => (
              <div key={s.to}>
                <dt>
                  <Link to={s.to}>{s.name}</Link>
                  {s.hidden && <small>in Show all tools</small>}
                </dt>
                <dd>
                  <p>{s.shows}</p>
                  <p>{s.use}</p>
                </dd>
              </div>
            ))}
          </dl>
        </div>
      ))}
    </>
  );
}

function Keys({ children }: { children: string }) {
  return (
    <span className="ht-keys">
      {children.split(' ').map((k) => (
        <kbd key={k}>{k}</kbd>
      ))}
    </span>
  );
}

function Video() {
  return (
    <>
      <ol className="ht-steps">
        <li>
          Open <Link to="/present">Make a video</Link> and pick a run.
        </li>
        <li>
          Press <kbd>F</kbd> for full screen and start your screen recorder.
        </li>
        <li>
          Press <kbd>→</kbd> to move on, or <kbd>A</kbd> to let the slides play by themselves.
        </li>
        <li>
          Open <Link to="/studio">Studio</Link> for a draft script, the best moments and thumbnails.
        </li>
        <li>
          Does another AI chat write your posts? Open <Link to="/content">Content agent</Link>, copy the message and paste it there. From then on it can pick up every finished run by itself.
        </li>
      </ol>
      <h3>Broadcast mode</h3>
      <p>
        Press <kbd>B</kbd> on any page. The menus disappear, the text grows and technical details turn into plain English, so any screen is ready to record.
      </p>
      <h3>Shortcuts</h3>
      <dl className="ht-pairs">
        <dt>
          <Keys>B</Keys>
        </dt>
        <dd>Broadcast mode on or off</dd>
        <dt>
          <Keys>C</Keys>
        </dt>
        <dd>Captions on or off (in Broadcast mode)</dd>
        <dt>
          <Keys>→ ←</Keys>
        </dt>
        <dd>Next and previous slide</dd>
        <dt>
          <Keys>F</Keys>
        </dt>
        <dd>Full screen (slides)</dd>
        <dt>
          <Keys>A</Keys>
        </dt>
        <dd>Play slides automatically</dd>
        <dt>
          <Keys>S</Keys>
        </dt>
        <dd>Slide sounds on or off</dd>
        <dt>
          <Keys>?</Keys>
        </dt>
        <dd>Show the slide shortcuts</dd>
        <dt>
          <Keys>Esc</Keys>
        </dt>
        <dd>Leave</dd>
      </dl>
    </>
  );
}

function NoKey() {
  return (
    <>
      <p>You can test any chatbot you can type into, even an old one.</p>
      <ol className="ht-steps">
        <li>
          In <Link to="/run/new?copy=1">Run a test</Link>, choose copy &amp; paste, tick the chatbots and start.
        </li>
        <li>
          Open <Link to="/inbox">Copy &amp; paste</Link>. Press <b>Copy question</b>.
        </li>
        <li>Paste it into a new chat, with web search turned off.</li>
        <li>Copy the whole reply, paste it back into Gauntlet and press <b>Submit reply</b>. It is marked straight away.</li>
      </ol>
      <p>Use a new chat for every question and don’t change the wording. Otherwise it isn’t a fair test.</p>
    </>
  );
}

function Cost() {
  return (
    <>
      <ul>
        <li>You see an estimate before every run. Nothing is spent until you press Start.</li>
        <li>
          Set a <b>spending limit</b> on a run and it stops when it gets there. Finished answers are kept.
        </li>
        <li>
          Set a monthly limit in <Link to="/budget">Budget</Link>, and turn on the hard stop to enforce it.
        </li>
        <li>Big models can cost many times more than small ones for the same test. The big sets, such as Core, can cost pounds or tens of pounds per model.</li>
        <li>Watching, presenting, exporting and copy &amp; paste tests are free. Asking AI judges costs a little, and the price is shown first.</li>
      </ul>
      <p>Gauntlet keeps its own record of spending. The AI company’s billing page has the final figure.</p>
    </>
  );
}

function Fix() {
  return (
    <dl className="ht-pairs wide">
      <dt>The page won’t load</dt>
      <dd>The black window was closed. Double-click Gauntlet on your desktop, wait five seconds and refresh.</dd>
      <dt>Windows blocked it</dt>
      <dd>
        Delete the extracted folder, right-click the zip, choose <b>Properties</b>, tick <b>Unblock</b>, then extract it again.
      </dd>
      <dt>My key was rejected</dt>
      <dd>It was copied wrongly or deleted. Copy it again using the website’s copy button, or make a new one.</dd>
      <dt>“No credit”</dt>
      <dd>The key works. Add a few pounds on that company’s billing page.</dd>
      <dt>A model has no key</dt>
      <dd>Add a key for its company, or one OpenRouter key for nearly everything.</dd>
      <dt>A run stopped early</dt>
      <dd>
        Open <Link to="/runs">Past runs</Link> and press <b>Resume</b>. Only the missing answers run again.
      </dd>
      <dt>A model is missing from the leaderboard</dt>
      <dd>It hasn’t taken that set of tests yet, or its results are stale. Run the tests again.</dd>
      <dt>A page looks empty</dt>
      <dd>Most pages fill in after your first run. The Gallery needs the Art tests.</dd>
      <dt>Where are my files?</dt>
      <dd>
        In your Windows user folder, under <code>AppData\Roaming\Gauntlet</code>. Settings shows the exact place.
      </dd>
    </dl>
  );
}
