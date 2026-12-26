/**
 * The guide's "every screen" list: what you see on each page and what you do there. Grouped like the menu.
 * test/guide.test.ts fails if a page in the menu is missing here, so a new page can't ship unexplained.
 * Style: short sentences, no jargon, name buttons exactly as they appear.
 */
import type { NavSection } from '../simple/nav.ts';

export interface GuideScreen {
  to: string;
  name: string;
  /** What is on the screen. */
  shows: string;
  /** What you do there. */
  use: string;
  /** Only in the menu after "Show all tools". */
  hidden?: boolean;
}

export interface GuideGroup {
  id: NavSection['id'];
  label: string;
  intro: string;
  screens: GuideScreen[];
}

export const GUIDE_SCREENS: GuideGroup[] = [
  {
    id: 'home',
    label: 'Home',
    intro: 'Where Gauntlet opens.',
    screens: [
      {
        to: '/',
        name: 'Home',
        shows: 'Who is winning right now, your latest run, what you have spent this month and how many copy & paste questions are waiting.',
        use: 'Glance at it, then press Run a test. Before your first results it shows the set-up steps instead.',
      },
    ],
  },
  {
    id: 'run',
    label: 'Run a test',
    intro: 'Give the models something to do.',
    screens: [
      {
        to: '/run/new',
        name: 'Start a test',
        shows: 'The sets of tests, your models, and the estimated price.',
        use: 'Pick a set of tests, tick the models, check the price, set a spending limit if you want one, then start.',
      },
      {
        to: '/arena',
        name: 'Tournaments',
        shows: 'Models playing each other: chess, Connect Four, poker, debates and mock trials, as a bracket or a league.',
        use: 'Start a new tournament, pick the game and the models, then watch live or replay any game move by move.',
      },
      {
        to: '/tests',
        name: 'Test library',
        shows: 'Every test, with a picture of what it asks.',
        use: 'Open a test to see a real question, the marking rules and how models have done. You can also write your own.',
      },
      {
        to: '/costs',
        name: 'Cost planner',
        shows: 'The estimated price of every test for every model, and a safe upper limit.',
        use: 'Check what an idea would cost before you commit to it. Nothing here spends money.',
      },
    ],
  },
  {
    id: 'results',
    label: 'Results',
    intro: 'Who won, and why.',
    screens: [
      {
        to: '/leaderboard',
        name: 'Leaderboard',
        shows: 'Every model ranked by its score out of 100, with a score for each kind of test, medals, cost and speed.',
        use: 'Click any score to see why it was given. Switch between all your runs and one run at the top.',
      },
      {
        to: '/best',
        name: 'Best on each test',
        shows: 'The winner of every single test.',
        use: 'Find lines like “best at maths” or “best at code” for a video.',
      },
      {
        to: '/runs',
        name: 'Past runs',
        shows: 'Every test you have run, newest first: who took part and what it cost.',
        use: 'Open a run to see its results. Resume one that stopped early. The dots menu downloads or deletes a run.',
      },
      {
        to: '/history',
        name: 'History',
        shows: 'Scores over time, one line per family of models.',
        use: 'Show how much a company’s models have improved. It fills in as you test more versions.',
      },
    ],
  },
  {
    id: 'business',
    label: 'Business',
    intro: 'The jobs companies hand to AI. Scored on its own, never mixed into the main ranking.',
    screens: [
      { to: '/business', name: 'Business home', shows: 'The areas of a business covered, and which models lead in each.', use: 'Start here with a business owner.' },
      {
        to: '/business/jobs',
        name: 'Which model for this job?',
        shows: 'Everyday jobs (reading invoices, sorting CVs, answering support emails) and which models are ready for each.',
        use: 'Pick a job, then open an example to see the real document, what the model did and what it got right or wrong.',
      },
      { to: '/business/ladder', name: 'Business Ladder', shows: 'Five levels, from reading one document to running a department for a week, and how high each model gets.', use: 'Show how much you could trust a model with.' },
      { to: '/business/tests', name: 'Business tests', shows: 'Every business test, by area and level.', use: 'See exactly what each one asks and how it is marked.' },
      { to: '/business/results', name: 'Business results', shows: 'The business ranking.', use: 'Read it like the main leaderboard.' },
    ],
  },
  {
    id: 'life',
    label: 'Everyday Life',
    intro: 'Personal admin: trips, bills, tariffs, shopping. Also scored on its own.',
    screens: [{ to: '/life', name: 'Everyday Life', shows: 'The everyday tests, a real question from each, and how models did.', use: 'Good for viewers who want to know what AI can do for them at home.' }],
  },
  {
    id: 'video',
    label: 'Make a video',
    intro: 'Turn results into something to record.',
    screens: [
      { to: '/present', name: 'Presenter', shows: 'Full-screen slides that explain a run: each test, the best moments, then the final ranking.', use: 'Pick a run, press the right arrow to move on, and record your screen.' },
      { to: '/versus', name: 'Head to Head', shows: 'Two models side by side on every question they both answered.', use: 'Pick two models. It has its own full-screen slides.' },
      { to: '/studio', name: 'Studio', shows: 'The most dramatic moments of a run, a draft script, thumbnails and overlays for OBS.', use: 'Pick a run, copy what you need, download the thumbnails.' },
      { to: '/content', name: 'Content agent', shows: 'One message to copy, and every finished run saved with its facts, title ideas, script and pictures.', use: 'Paste the message into the chat that writes your videos and posts. You do this once.' },
      { to: '/gallery', name: 'The Gallery', shows: 'The pictures models painted, hung like an exhibition.', use: 'Click a painting to see what it was asked for and how it scored. Needs a run of the Art tests.' },
      { to: '/newmodel', name: 'New Model Day', shows: 'Five steps for the day a new model comes out.', use: 'Add it, check it answers, see the price, run it, find out where it ranks.', hidden: true },
      { to: '/challenge', name: 'Viewer Challenge', shows: 'Questions sent in by your viewers.', use: 'Approve the good ones and run them as a private test no AI has seen.', hidden: true },
      { to: '/publish', name: 'Publish', shows: 'A small website of your results.', use: 'Preview it, then download it to put online. Your keys are never included.', hidden: true },
    ],
  },
  {
    id: 'copy',
    label: 'Copy & paste',
    intro: 'Test a chatbot that has no API key, and mark answers that need a person.',
    screens: [
      { to: '/inbox', name: 'Manual Inbox', shows: 'Questions waiting for a chatbot’s reply.', use: 'Copy the question into the chatbot, then paste its whole reply back. It is marked straight away.' },
      { to: '/grading', name: 'Grading Station', shows: 'Answers a person needs to look at, one at a time, with the marking guide beside them.', use: 'Mark them yourself, or ask AI judges (the price is shown first).' },
      { to: '/review', name: 'Blind review', shows: 'Answers with the model’s name hidden.', use: 'Score them fairly. The name appears after you have scored.' },
      { to: '/grade', name: 'Grade one answer', shows: 'A box to paste any reply into.', use: 'See what score a single reply would get. It never touches the leaderboard.' },
    ],
  },
  {
    id: 'settings',
    label: 'Settings',
    intro: 'Keys, spending and models.',
    screens: [
      { to: '/keys', name: 'API keys', shows: 'Which AI companies you are connected to.', use: 'Paste a key into the box. Keys stay on this computer and are never shown in full.' },
      { to: '/budget', name: 'Budget', shows: 'What you have spent this month against your limit.', use: 'Set a monthly limit in pounds. Turn on the hard stop to block anything that would go over.' },
      { to: '/models', name: 'Models', shows: 'Every model that can take part, with its price.', use: 'Switch models on or off, check one answers, or add a new one.' },
    ],
  },
  {
    id: 'about',
    label: 'About',
    intro: 'For you and your viewers.',
    screens: [
      { to: '/howto', name: 'How to use Gauntlet', shows: 'This guide.', use: 'Come back whenever you are stuck.' },
      { to: '/methodology', name: 'How scoring works', shows: 'The full rules that keep the tests fair.', use: 'Point viewers here when they ask how it works.' },
      { to: '/guide', name: 'Viewer guide', shows: 'The words used in a video, each explained with a drawing.', use: 'Press Full screen to show one word at a time while recording.' },
    ],
  },
];
