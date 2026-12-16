import assert from 'node:assert/strict'
import { test } from 'node:test'
import { ATLAS_MAPS } from '../src/core/hunger/atlas.ts'
import { BOARD, BOARD_SIZE, boardLine, boardProgress, boardSquare, isBeaten, readBoard, setBeaten, SQUARES_A_MAP } from '../src/core/hunger/board.ts'
import { challengeText, readChallengeCode, rollChallenge } from '../src/core/hunger/challenge.ts'
import { BANNED_CLAIMS } from '../src/core/profile/schema.ts'

test('challenge board: eight different squares on each map, each one a code that reads back to itself', () => {
  assert.equal(BOARD_SIZE, ATLAS_MAPS.length * SQUARES_A_MAP)
  assert.equal(new Set(BOARD.map((s) => s.code)).size, BOARD_SIZE)
  assert.equal(new Set(BOARD.map((s) => s.id)).size, BOARD_SIZE)
  for (const map of ATLAS_MAPS) assert.equal(BOARD.filter((s) => s.map === map).length, SQUARES_A_MAP)
  BOARD.forEach((s, i) => {
    assert.equal(s.n, i)
    const back = readChallengeCode(s.code)
    assert.deepEqual(back && { id: back.id, seed: back.seed, map: back.map }, { id: s.id, seed: s.seed, map: s.map })
    assert.equal(boardSquare(s.code)?.n, i)
    assert.ok(s.title.length > 2)
  })
  assert.equal(boardSquare('HG-AAAA-AAAA-AAAA-A'), null)
  // Easier ones first on each map.
  for (const map of ATLAS_MAPS) {
    const row = BOARD.filter((s) => s.map === map)
    assert.ok(!row[0]!.hard && row.at(-1)!.hard)
  }
})

test('challenge board: a square is the same challenge for one, two or three players, whatever they own', () => {
  for (const s of BOARD) {
    const roll = (people: string[], have: string[]) => rollChallenge({ have, people, map: s.map, atlas: null, seed: s.seed, mode: s.game ? 'game' : 'any', pick: s.id, quests: 2 })
    const solo = roll(['You'], [])
    assert.equal(solo.id, s.id)
    assert.equal(solo.title, s.title)
    const trio = roll(['You', 'Jon', 'Mia'], ['brown betty', 'jager rifle'])
    assert.equal(trio.id, solo.id)
    assert.deepEqual(trio.goal ?? null, solo.goal ?? null)
    assert.deepEqual(trio.rules, solo.rules)
    assert.ok(!BANNED_CLAIMS.test(challengeText(solo)), `${s.id}: ${challengeText(solo)}`)
  }
})

test('challenge board: ticking, taking back, progress, ranks and the next square', () => {
  let mask = 0
  assert.equal(boardProgress(mask).rank, 'Fresh off the balloon')
  assert.equal(boardProgress(mask).next?.n, 0)
  assert.equal(boardProgress(mask, 'sombre-forest').next?.n, 16)
  mask = setBeaten(mask, 0, true)
  assert.equal(setBeaten(mask, 0, true), mask)
  assert.ok(isBeaten(mask, 0) && !isBeaten(mask, 1))
  const one = boardProgress(mask)
  assert.deepEqual([one.done, one.rank, one.nextRank, one.toNext, one.next?.n], [1, 'Recruit', 'Forager', 5, 1])
  // The last square is past 2^23: it still ticks and reads back.
  mask = setBeaten(mask, 23, true)
  assert.ok(isBeaten(mask, 23))
  assert.equal(readBoard(mask), mask)
  mask = setBeaten(mask, 23, false)
  assert.ok(!isBeaten(mask, 23))
  assert.equal(setBeaten(mask, 24, true), mask)
  assert.equal(setBeaten(mask, -1, true), mask)
  // A map cleared; then the whole board.
  for (let n = 0; n < SQUARES_A_MAP; n++) mask = setBeaten(mask, n, true)
  const farm = boardProgress(mask, 'sarlat-farm')
  assert.ok(farm.maps[0]!.cleared && !farm.maps[1]!.cleared)
  assert.equal(farm.rank, 'Forager')
  assert.equal(farm.next?.n, 8)
  for (let n = 0; n < BOARD_SIZE; n++) mask = setBeaten(mask, n, true)
  const all = boardProgress(mask)
  assert.deepEqual([all.done, all.rank, all.toNext, all.nextRank, all.next], [24, 'Master of the three maps', 0, null, null])
  assert.equal(mask, 2 ** BOARD_SIZE - 1)
  // What is kept is one whole number; anything else reads as an empty board.
  for (const bad of [-1, 1.5, 2 ** BOARD_SIZE, '3', null, Number.NaN]) assert.equal(readBoard(bad), 0)
})

test('challenge board: the line to say or paste', () => {
  const mask = setBeaten(setBeaten(0, 0, true), 9, true)
  const line = boardLine(mask, (m) => m.replace('-', ' '), 'Jon')
  assert.equal(line, 'Jon: Challenge board 2 of 24 (sarlat farm 1/8, jacques bridge 1/8, sombre forest 0/8). Rank: Recruit.')
  assert.ok(!BANNED_CLAIMS.test(line))
})
