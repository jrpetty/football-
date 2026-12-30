// HUNGER map quiz: the places asked about, the rounds (missed ones first), scoring a click in metres, the
// four names to pick from, and what the quiz remembers.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { FOREST } from './hungerAtlas.ts'
import { EMPTY_QUIZ, findLine, isQuizBook, knownCount, nameChoices, pickQuestions, quizPool, recordAnswer, roundLine, scoreFind, type QuizKind } from '../src/core/hunger/quiz.ts'
import { BANNED_CLAIMS } from '../src/core/profile/schema.ts'

const NOW = Date.parse('2026-12-10T18:00:00Z')
const kinds = (...k: QuizKind[]) => new Set<QuizKind>(k)
// A repeatable random sequence.
function seeded(seed: number) {
  let s = seed
  return () => {
    s = (s * 1103515245 + 12345) % 2 ** 31
    return s / 2 ** 31
  }
}

test('the places asked about: the kinds chosen, each name once, balloons by the place they are near', () => {
  const places = quizPool(FOREST, kinds('location'))
  assert.ok(places.some((p) => p.key === 'location:Pale Quarry'))
  assert.ok(places.every((p) => p.kind === 'location'))
  assert.equal(new Set(places.map((p) => p.key)).size, places.length)
  const withBalloons = quizPool(FOREST, kinds('location', 'extract'))
  const b = withBalloons.filter((p) => p.kind === 'extract')
  assert.equal(b.length, 3)
  assert.ok(b.every((x) => /^the balloon /.test(x.name)), b.map((x) => x.name).join(' | '))
  assert.equal(quizPool(FOREST, kinds('boss'))[0]?.name, 'Pitchskin')
  assert.deepEqual(quizPool(FOREST, kinds()), [])
})

test('a round: no place twice, and the ones missed come first more often', () => {
  const pool = quizPool(FOREST, kinds('location', 'extract'))
  const round = pickQuestions(pool, EMPTY_QUIZ, 'sombre-forest', 5, seeded(7))
  assert.equal(round.length, 5)
  assert.equal(new Set(round.map((r) => r.key)).size, 5)
  assert.equal(pickQuestions(pool, EMPTY_QUIZ, 'sombre-forest', 99, seeded(1)).length, pool.length)
  // Pale Quarry missed three times, the rest known: it leads most rounds.
  let book = EMPTY_QUIZ
  for (const p of pool) for (let i = 0; i < 3; i++) book = recordAnswer(book, 'sombre-forest', p.key, p.key !== 'location:Pale Quarry', NOW)
  const rand = seeded(42)
  let first = 0
  for (let i = 0; i < 200; i++) if (pickQuestions(pool, book, 'sombre-forest', 1, rand)[0].key === 'location:Pale Quarry') first++
  assert.ok(first > 100, `missed first in ${first} of 200 rounds`)
})

test('Find it: a click scored in metres, and the words for it', () => {
  const [quarry] = quizPool(FOREST, kinds('location')).filter((p) => p.name === 'Pale Quarry')
  const at = quarry.spots[0]
  const exact = scoreFind(quarry, at, FOREST)
  assert.deepEqual([exact.grade, exact.metres, exact.ok], ['spot-on', 0, true])
  // 100 m east of it (the atlas square is 1350 m across).
  const near = scoreFind(quarry, { x: at.x + 100 / 1350, y: at.y }, FOREST)
  assert.deepEqual([near.grade, near.metres, near.ok], ['close', 100, true])
  assert.equal(findLine(quarry, near, { x: at.x + 100 / 1350, y: at.y }), 'Close: 100 m off. Pale Quarry is a little west of your click.')
  const far = scoreFind(quarry, { x: at.x, y: at.y - 0.5 }, FOREST)
  assert.equal(far.grade, 'miss')
  assert.equal(findLine(quarry, far, { x: at.x, y: at.y - 0.5 }), 'Not this time: Pale Quarry is 675 m south of your click.')
  // A balloon: the nearest of its spots counts.
  const balloon = quizPool(FOREST, kinds('extract'))[0]
  assert.equal(scoreFind(balloon, balloon.spots[0], FOREST).grade, 'spot-on')
  for (const t of [findLine(quarry, exact, at), findLine(quarry, near, at), findLine(quarry, far, at), roundLine(10, 10), roundLine(7, 10), roundLine(3, 10)]) assert.doesNotMatch(t, BANNED_CLAIMS, t)
})

test('Name it: four names, the right one among them, others of its kind first', () => {
  const pool = quizPool(FOREST, kinds('location', 'boss'))
  const quarry = pool.find((p) => p.name === 'Pale Quarry')!
  const choices = nameChoices(quarry, pool, seeded(3))
  assert.equal(choices.length, 4)
  assert.equal(new Set(choices).size, 4)
  assert.ok(choices.includes('Pale Quarry'))
  // There are enough places, so the boss is not among them.
  assert.ok(!choices.includes('Pitchskin'), choices.join(' | '))
})

test('what the quiz remembers: right and wrong per place, the last answer, checked when read', () => {
  let book = recordAnswer(EMPTY_QUIZ, 'sombre-forest', 'location:Pale Quarry', true, NOW)
  book = recordAnswer(book, 'sombre-forest', 'location:Pale Quarry', false, NOW + 1)
  book = recordAnswer(book, 'sombre-forest', 'location:Black Wood Mill', true, NOW + 2)
  assert.deepEqual(book.maps['sombre-forest']['location:Pale Quarry'], { r: 1, w: 1, last: 0, at: NOW + 1 })
  const pool = quizPool(FOREST, kinds('location'))
  assert.equal(knownCount(book, 'sombre-forest', pool), 1)
  assert.equal(isQuizBook(book), true)
  assert.equal(isQuizBook({ version: 1, maps: { 'Sombre Forest': {} } }), false)
  assert.equal(isQuizBook({ version: 1, maps: { 'sombre-forest': { 'location:<b>': { r: 1, w: 0, last: 1, at: NOW } } } }), false)
  assert.equal(isQuizBook({ version: 1, maps: { 'sombre-forest': { 'location:Pale Quarry': { r: -1, w: 0, last: 1, at: NOW } } } }), false)
  assert.equal(isQuizBook({ version: 1, maps: { 'sombre-forest': { 'location:Pale Quarry': { r: 1, w: 0, last: 1, at: NOW, extra: 1 } } } }), false)
  assert.equal(roundLine(10, 10), '10 of 10. Every one.')
  assert.equal(roundLine(0, 0), 'No questions answered.')
})
