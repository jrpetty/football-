/** The in-app guide (#/howto): every page in the menu is explained, and every link in it goes somewhere. */
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { GUIDE_SCREENS } from '../ui/src/guide/screens.ts';
import { SECTIONS, pageKeyFor, sectionFor } from '../ui/src/simple/nav.ts';

const screens = GUIDE_SCREENS.flatMap((g) => g.screens);
const page = readFileSync(new URL('../ui/src/guide/HowToPage.tsx', import.meta.url), 'utf8');

test('guide: every tab and every menu page is explained, under the same heading as the menu', () => {
  const app = readFileSync(new URL('../ui/src/App.tsx', import.meta.url), 'utf8');
  const menu = [...app.matchAll(/\{ to: '([^']+)', label:/g)].map((m) => m[1]!);
  assert.ok(menu.length > 25, `found ${menu.length} menu items`);
  const tabs = SECTIONS.flatMap((s) => s.tabs.map((t) => t.to));
  const have = new Set(screens.map((s) => s.to));
  for (const to of new Set([...menu, ...tabs])) assert.ok(have.has(to), `${to} is not in ui/src/guide/screens.ts`);
  assert.equal(have.size, screens.length, 'no page is listed twice');
  for (const g of GUIDE_SCREENS) for (const s of g.screens) assert.equal(sectionFor(pageKeyFor(s.to))?.id, g.id, `${s.to} sits under ${g.label}`);
});

test('guide: tab names match the tabs on screen', () => {
  const names = new Map(screens.map((s) => [s.to, s.name]));
  for (const s of SECTIONS) for (const t of s.tabs) assert.equal(names.get(t.to), t.label, t.to);
});

test('guide: each entry says what you see and what to do, briefly', () => {
  for (const s of screens) {
    assert.ok(s.shows.length > 10 && s.shows.length <= 160, `${s.to}: shows is ${s.shows.length} characters`);
    assert.ok(s.use.length > 10 && s.use.length <= 160, `${s.to}: use is ${s.use.length} characters`);
  }
});

test('guide: every link on the page goes to a real page', () => {
  const links = [...page.matchAll(/<Link to="([^"]+)"/g)].map((m) => m[1]!);
  assert.ok(links.length > 10);
  for (const l of links) assert.notEqual(pageKeyFor(l), 'unknown', l);
});

test('guide: the sets of tests it recommends exist under those names', () => {
  const suite = (id: string) => (JSON.parse(readFileSync(new URL(`../suites/${id}.json`, import.meta.url), 'utf8')) as { name: string }).name;
  for (const [id, name] of [
    ['quick-check', 'Quick Check'],
    ['quick', 'Quick Look'],
    ['core', 'Core Gauntlet'],
    ['trick', 'Can It Be Fooled?'],
  ] as const) {
    assert.ok(suite(id).startsWith(name), `${id} is called ${suite(id)}`);
    assert.ok(page.includes(`<dt>${name}</dt>`), name);
  }
});
