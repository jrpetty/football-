// The four weapons there is only one of: what the camp remembers about them.
import { S, day, log } from './state.js'
import { ITEMS, NAMED } from './data.js'

// One of them has come through the gate.
export function bringNamed(it, place) {
  it.found = { day: day(), place }
  const got = (S.stats.named ||= [])
  const first = !got.includes(it.id)
  if (first) got.push(it.id)
  const left = NAMED.filter((id) => !got.includes(id)).length
  log(`${ITEMS[it.id].name} is in camp, out of ${place}. ${!left ? 'That is all four of them.' : first ? 'There is only one, and it is ours.' : 'It found its way back.'}`, 'story')
}
