import { test } from 'node:test';
import assert from 'node:assert/strict';
import { assertNotSwitchedOff, isSwitchedOff, lifecycleLine, newestModels, servedByAnother } from '../src/core/lifecycle.ts';
import { loadContestants, loadSettings } from '../src/core/config.ts';
import { planRun } from '../src/engine/runner.ts';

const get = (id: string) => loadContestants().find((c) => c.id === id)!;

test('a model its maker switched off cannot start a run; one that is still going can', () => {
  const c = { id: 'x', label: 'Old One', lifecycle: { off: '2026-12-11', replacedBy: 'y', note: 'Its maker switched it off.' } };
  assert.equal(isSwitchedOff(c, '2026-12-10'), false);
  assert.equal(isSwitchedOff(c, '2026-12-11'), true);
  assert.equal(isSwitchedOff({}), false);
  assert.match(lifecycleLine(c, '2026-12-10')!, /^Going on 11 December 2026\./);
  assert.match(lifecycleLine(c, '2026-12-12')!, /^Gone since 11 December 2026\./);
  assert.throws(() => assertNotSwitchedOff([get('gemini-2.5-pro')], loadContestants()), /Gemini 3\.8 Flash instead.*Try Gemini 3\.8 Flash.*wrong name/);
  assert.doesNotThrow(() => assertNotSwitchedOff([get('claude-opus-5-6')], loadContestants()));
});

test('every switched-off model points at a working replacement and is not on by default', () => {
  const all = loadContestants();
  for (const c of all.filter((x) => x.lifecycle)) {
    const next = all.find((x) => x.id === c.lifecycle!.replacedBy);
    assert.ok(next, `${c.id}: unknown replacement`);
    assert.equal(isSwitchedOff(next), false, `${c.id}: its replacement is gone too`);
    if (c.lifecycle!.off <= '2026-12-26') assert.equal(c.enabled, false, `${c.id} should be off`);
  }
});

test('no judge is a model that has been switched off', () => {
  for (const id of loadSettings().judges) {
    const c = get(id);
    assert.ok(c, `judge ${id} is not configured`);
    assert.equal(isSwitchedOff(c), false, `judge ${id} is gone`);
  }
});

test('the estimate says plainly that a switched-off model cannot be tested', () => {
  const plan = planRun({ contestantIds: ['gemini-2.5-pro', 'random-baseline'], suiteId: 'quick' });
  assert.ok(plan.warnings.some((w) => /Gemini 2\.5 Pro can't be tested any more/.test(w)));
});

test('a reply from another model is caught; dated names of the same model are not', () => {
  const c = (provider: string, model: string, servedNames?: string[]) => ({ provider, model, servedNames });
  assert.equal(servedByAnother(c('google', 'gemini-2.5-pro'), 'gemini-3.8-flash'), true);
  assert.equal(servedByAnother(c('google', 'gemini-3.5-flash'), 'gemini-3.6-flash'), true);
  assert.equal(servedByAnother(c('xai', 'grok-4'), 'grok-4.3'), true, 'grok-4 answered by grok-4.3');
  assert.equal(servedByAnother(c('openai', 'gpt-6'), 'gpt-6-luna'), true);
  assert.equal(servedByAnother(c('openai', 'gpt-6-luna'), 'gpt-6-luna-2026-09-22'), false);
  assert.equal(servedByAnother(c('anthropic', 'claude-haiku-4-5'), 'claude-haiku-4-5-20251001'), false);
  assert.equal(servedByAnother(c('google', 'gemini-3.1-pro-preview'), 'gemini-3.1-pro-preview-0219'), false);
  assert.equal(servedByAnother(c('mistral', 'mistral-large-latest'), 'mistral-large-2512'), false);
  assert.equal(servedByAnother(c('google', 'gemini-4-carbon'), 'models/gemini-4-carbon'), false);
  assert.equal(servedByAnother(c('deepseek', 'deepseek-flash', ['deepseek-v4.1-flash']), 'deepseek-v4.1-flash'), false);
  assert.equal(servedByAnother(c('openrouter', 'openai/gpt-6-luna'), 'anything'), false, 'hosts rename models');
  assert.equal(servedByAnother(c('openai', 'gpt-6-luna'), undefined), false);
});

test('newest models: the latest of each current line, never a switched-off one', () => {
  const ids = newestModels(loadContestants());
  for (const id of ['claude-fable-5-2', 'claude-opus-5-6', 'claude-sonnet-5-6', 'claude-haiku-5-5', 'gpt-6.3-astra', 'gpt-6.2-sol', 'gpt-6-luna', 'gemini-4-carbon', 'gemini-4-neon', 'grok-4.7', 'mistral-large-4']) assert.ok(ids.has(id), id);
  for (const id of ['claude-opus-5', 'gpt-5', 'gemini-2.5-pro', 'gpt-5.6-sol', 'gpt-5.5', 'gemini-3.1-pro']) assert.ok(!ids.has(id), id);
});

test('the 2026 winter models carry the settings their makers accept', () => {
  for (const id of ['claude-fable-5-2', 'claude-opus-5-6', 'claude-sonnet-5-6', 'gpt-6.3-astra', 'gemini-3.8-flash']) assert.equal(get(id).options?.supportsTemperature, false, id);
  // OpenAI's Chat Completions accepts up to xhigh on GPT-6.x.
  for (const c of loadContestants().filter((x) => x.provider === 'openai')) assert.notEqual(c.options?.effort, 'max', c.id);
  assert.deepEqual(get('gpt-6.3-astra').pricing.longPrompt, { aboveTokens: 272000, inputPerM: 16, outputPerM: 60, cachedInputPerM: 0.8 });
});
