// What the player tells the coach about their stash and quests, typed or said: "I have 30 flour",
// "picked up 3 dreg heads", "sold 10 flour", "I extracted", "I died", "finished Making Dough",
// "I'm on Along the Watchtowers". And the questions about it: "do I need flour?", "should I pick up
// rye?", "how much flour do I have?", "what should I bring?", "what can I sell?".

import {
  addToHaul,
  addToStash,
  completeQuest,
  currentQuests,
  extractHaul,
  have,
  itemNamed,
  loseHaul,
  markActive,
  markDone,
  needsOf,
  pickupAdvice,
  questBrief,
  questById,
  questItems,
  questNamed,
  questsNeeding,
  questState,
  setCount,
  stashPlan,
  upcomingQuests,
  usedLine,
  type Quest,
  type StashBook,
} from './quests.ts'

const WORDS: Readonly<Record<string, number>> = {
  a: 1, an: 1, one: 1, two: 2, three: 3, four: 4, five: 5, six: 6, seven: 7, eight: 8, nine: 9, ten: 10,
  eleven: 11, twelve: 12, thirteen: 13, fourteen: 14, fifteen: 15, sixteen: 16, seventeen: 17, eighteen: 18, nineteen: 19, twenty: 20,
  thirty: 30, forty: 40, fifty: 50, sixty: 60, seventy: 70, eighty: 80, ninety: 90, hundred: 100, 'a hundred': 100, 'a couple of': 2, 'a couple': 2, 'a few': 3, 'a dozen': 12, some: 1,
}

const NUM = String.raw`(\d{1,6}|(?:twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety)[\s-](?:one|two|three|four|five|six|seven|eight|nine)|a hundred|a couple(?: of)?|a few|a dozen|an?|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen|twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety|hundred|some)`

/** "30", "thirty", "twenty-five", "a couple of": the number. */
export function numberFrom(s: string): number | null {
  const t = s.trim().toLowerCase()
  if (/^\d+$/.test(t)) return Number(t)
  const m = t.match(/^(twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety)[\s-](one|two|three|four|five|six|seven|eight|nine)$/)
  if (m) return WORDS[m[1]] + WORDS[m[2]]
  return WORDS[t] ?? null
}

export interface StashTold {
  readonly book: StashBook
  readonly text: string
  /** The raid ended ("I extracted", "I died"), with what was said after it ("at the mill", "to a trio by the fort"). */
  readonly ended?: 'extracted' | 'died'
  readonly said?: string
}

const clean = (q: string) =>
  q
    .trim()
    .toLowerCase()
    .replace(/^(?:coach|hey coach|ok coach)[,\s]+/, '')
    .replace(/[.!?]+$/, '')
    .replace(/[’]/g, "'")
const placed = (rest: string) => /\s(?:in|at|by|near|inside|behind|under|on top of)\s+(?:the\s+)?(?!my\b|our\b|me\b|stash|base|bag|pack|inventory|pockets?)\w/.test(` ${rest}`)
const STASHED = /\s+(?:in|at|into)\s+(?:my|our|the)\s+(?:stash|base|chateau|storage|home|chest|locker|vault)$/
const CARRIED = /\s+(?:on me|in my (?:bag|pack|backpack|inventory|pockets?|haversack|knapsack|sack)|with me)$/

function qty(n: string | undefined, fallback = 1): number {
  return n ? (numberFrom(n) ?? fallback) : fallback
}

/** What was said after "I died" / "I extracted", in the player's own letters where it can be found. */
function saidAfter(question: string, q: string, head: string): { said?: string } {
  const rest = q.slice(head.length).trim()
  if (!rest) return {}
  const raw = question.trim().replace(/[.!?]+$/, '')
  const i = raw.toLowerCase().replace(/[’]/g, "'").lastIndexOf(rest)
  return { said: (i >= 0 ? raw.slice(i, i + rest.length) : rest).slice(0, 160) }
}

/** What the player told about their stash, haul or quests; the updated book and the reply. Null for anything else. */
export function stashSaid(question: string, book: StashBook): StashTold | null {
  const q = clean(question)
  // Out alive or dead: the haul goes in, or is gone.
  const outM = q.match(/^(?:i|we)\s+(?:just\s+)?(?:extracted|made it out|got out(?: alive)?|escaped)\b|^extracted$/)
  if (outM) {
    const n = Object.values(book.haul).reduce((s, x) => s + x, 0)
    return { book: extractHaul(book), text: n ? `Out alive: ${n} item${n === 1 ? '' : 's'} from this raid went into your stash.${planNudge(extractHaul(book))}` : 'Out alive. Nothing was noted as picked up this raid.', ended: 'extracted', ...saidAfter(question, q, outM[0]) }
  }
  const deadM = q.match(/^(?:i|we)\s+(?:just\s+)?(?:died|got killed|was killed|were killed|lost everything|lost my (?:bag|gear|kit))\b|^dead$/)
  if (deadM) {
    const n = Object.values(book.haul).reduce((s, x) => s + x, 0)
    return { book: loseHaul(book), text: n ? `Unlucky. This raid's ${n} item${n === 1 ? '' : 's'} are off your list; your stash is as it was.` : 'Unlucky. Your stash is as it was.', ended: 'died', ...saidAfter(question, q, deadM[0]) }
  }
  // Quests: finished, on it, not done, dropped.
  const doneM = q.match(/^(?:i(?:'ve| have)?\s+)?(?:just\s+)?(?:finished|completed|done|did|handed in|turned in|complete)\s+(?:with\s+)?(?:the\s+)?(.+?)(?:\s+quest)?$/)
  if (doneM) {
    const quest = questNamed(doneM[1])
    if (quest) {
      // Its items are handed in (or were left where it said): off the stash, then this raid's haul.
      const { book: after, used } = completeQuest(book, quest.id)
      return { book: after, text: `Ticked off: ${quest.name}.${used.length ? ` ${usedLine(used)}` : ''}${nextAfter(quest, after)}` }
    }
  }
  const onM = q.match(/^(?:i(?:'m| am)\s+(?:on|doing|working on|tracking)|i(?:'ve)?\s+(?:started|accepted|took|picked up|got)|i have|we(?:'re| are)\s+(?:on|doing)|track|start(?:ing)?)\s+(?:the\s+)?(.+?)(?:\s+quest)?$/)
  if (onM && !/\bwhere\b|\?$/.test(question)) {
    const quest = questNamed(onM[1])
    if (quest && !itemOnly(onM[1], quest)) return { book: markActive(book, quest.id), text: `On it: ${quest.name}. ${questBrief(quest, markActive(book, quest.id))}` }
  }
  const undoM = q.match(/^(?:untick|un-tick|i haven'?t (?:done|finished)|not done|undo)\s+(?:the\s+)?(.+?)(?:\s+quest)?$/)
  if (undoM) {
    const quest = questNamed(undoM[1])
    if (quest) return { book: markDone(book, quest.id, false), text: `Unticked: ${quest.name}.` }
  }
  const dropM = q.match(/^(?:stop tracking|drop|abandon(?:ed)?|forget)\s+(?:the\s+)?(.+?)(?:\s+quest)?$/)
  if (dropM) {
    const quest = questNamed(dropM[1])
    if (quest) return { book: markActive(book, quest.id, false), text: `Not tracking ${quest.name} any more.` }
  }

  // "I have no flour", "I'm out of flour".
  const none = q.match(/^(?:i(?:'ve| have)? (?:got )?no|i(?:'m| am) out of|i ran out of|we(?:'re| are) out of)\s+(.+)$/)
  if (none) {
    const item = itemNamed(none[1])
    if (item) return { book: setCount(book, item, 0), text: `Noted: no ${item}.${needLine(item, setCount(book, item, 0))}` }
  }
  // "I have 30 flour (in my stash)", "there are 12 rye in the stash", "I've got 3 bronze keys on me".
  const hasM = q.match(new RegExp(String.raw`^(?:i(?:'ve| have)?(?: got)?|i've got|we(?:'ve| have)?(?: got)?|got|there(?:'s| is| are)|i own|my stash has|stash has)\s+${NUM}\s+(.+)$`))
  if (hasM) {
    const n = qty(hasM[1])
    const rest = hasM[2]
    const carried = CARRIED.test(rest)
    const item = itemNamed(rest.replace(STASHED, '').replace(CARRIED, ''))
    if (item && !placed(rest.replace(STASHED, '').replace(CARRIED, ''))) {
      if (carried) {
        const next = addToHaul({ ...book, haul: { ...book.haul, [item]: 0 } }, item, n)
        return { book: next, text: `Noted: ${n} ${item} on you this raid (in the stash when you extract).${needLine(item, next)}` }
      }
      const next = setCount(book, item, n)
      return { book: next, text: `Noted: ${n} ${item} in your stash.${needLine(item, next)}` }
    }
  }
  // "Picked up 3 dreg heads", "found some flour", "looted a bronze key" (with a place it is a pin instead).
  const gotM = q.match(new RegExp(String.raw`^(?:i\s+|we\s+)?(?:just\s+)?(?:picked up|pick up|found|looted|grabbed|got|took|collected|gathered|harvested|crafted|made|bought)\s+(?:${NUM}\s+)?(?:more\s+)?(.+)$`))
  if (gotM && !placed(gotM[2])) {
    const item = itemNamed(gotM[2])
    if (item) {
      const n = qty(gotM[1])
      // Crafting and buying happen in the Chateau, straight into the stash.
      const home = /^(?:i\s+|we\s+)?(?:just\s+)?(?:crafted|made|bought)\b/.test(q)
      const next = home ? addToStash(book, item, n) : addToHaul(book, item, n)
      return { book: next, text: `${home ? 'Added' : 'Picked up'}: ${n} ${item}${home ? ' to your stash' : ' (in your stash once you extract)'}.${needLine(item, next)}` }
    }
  }
  // "Sold 10 flour", "used a bandage", "handed in the flour", "sold all my rye".
  const useM = q.match(new RegExp(String.raw`^(?:i\s+|we\s+)?(?:just\s+)?(sold|used|ate|drank|handed in|turned in|gave|dropped|lost|spent|scrapped|broke)\s+(?:all (?:of )?(?:my|the) |my |the )?(?:${NUM}\s+)?(.+)$`))
  if (useM) {
    const item = itemNamed(useM[3])
    if (item) {
      const all = /\ball\b|\bmy\b|\bthe\b/.test(q.split(useM[1])[1] ?? '') && !useM[2]
      const n = all ? have(book, item) : qty(useM[2])
      const next = addToStash(book, item, -n)
      return { book: next, text: `Noted: ${useM[1]} ${all ? 'all your' : n} ${item}. ${have(next, item)} left in your stash.${needLine(item, next)}` }
    }
  }
  return null
}

/** A word in the text that is an item, not the quest ("I have 30 flour" is not Making Dough). */
function itemOnly(text: string, quest: Quest): boolean {
  const item = itemNamed(text)
  return !!item && !quest.name.toLowerCase().includes(item.toLowerCase()) && /\d|\b(?:a|an|some|few)\b/.test(text)
}

function needLine(item: string, book: StashBook): string {
  const needs = questsNeeding(item, book).filter((x) => x.state !== 'locked')
  if (!needs.length) return ''
  const total = needs.reduce((s, x) => s + x.count, 0)
  const got = have(book, item) + (book.haul[item] ?? 0)
  return got >= total ? ` That covers your quests (${needs.map((x) => `${x.quest.name} ${x.count}`).join(', ')}).` : ` Your quests need ${total} (${needs.map((x) => `${x.quest.name} ${x.count}`).join(', ')}): ${total - got} more.`
}

function nextAfter(q: Quest, book: StashBook): string {
  const opened = upcomingQuests(book).length ? currentQuests(book).filter((x) => x.requires.includes(q.id)) : currentQuests(book).filter((x) => x.requires.includes(q.id))
  return opened.length ? ` Opens: ${opened.map((x) => `${x.name} (${x.giver})`).join(', ')}.` : ''
}

function planNudge(book: StashBook): string {
  const plan = stashPlan(book)
  const short = plan.now.filter((n) => n.short > 0)
  return short.length ? ` Still short for your quests: ${short.slice(0, 3).map((n) => `${n.short} ${n.item}`).join(', ')}.` : ''
}

export interface StashReply {
  readonly text: string
  readonly rows: readonly (readonly [string, string])[] | null
  readonly title: string | null
}

/** Questions about the stash and quests: pick-ups, counts, what to bring, keep or sell. Null for anything else. */
export function stashReply(question: string, book: StashBook): StashReply | null {
  const q = clean(question)
  // "Should I pick up flour?", "do I need rye?", "I'm picking up flour", "is flour worth taking?"
  const pick = q.match(/^(?:should i (?:pick up|take|grab|keep|loot|bring)|do (?:i|we) need(?: any| more)?|i(?:'m| am) (?:picking up|grabbing|taking|looting)|is (?:it worth|there any point) (?:picking up|taking)|worth (?:picking up|taking)|need)\s+(?:the |some |any |more |this |a |an )?(.+?)$/) ?? q.match(/^is (?:the |some |any )?(.+?) worth (?:picking up|taking|keeping)$/)
  if (pick) {
    const item = itemNamed(pick[1])
    if (item) return { text: pickupAdvice(item, book), rows: null, title: null }
  }
  // "How much flour do I have?", "how many dreg heads have I got?"
  const count = q.match(/^how (?:much|many)\s+(.+?)\s+(?:do|have)\s+(?:i|we)\s*(?:have|got)?(?:\s+(?:in (?:my|the) stash|left))?$/)
  if (count) {
    const item = itemNamed(count[1])
    if (item) return { text: `${have(book, item)} ${item} in your stash${book.haul[item] ? `, ${book.haul[item]} on you this raid` : ''}.${needLine(item, book)}`, rows: null, title: null }
  }
  // "What's in my stash?"
  if (/\b(what(?:'s| is) in my stash|my stash|show (?:my )?stash|what do i have)\b/.test(q)) {
    const rows = Object.entries(book.stash).sort((a, b) => a[0].localeCompare(b[0])).map(([k, n]) => [k, String(n)] as const)
    return { text: rows.length ? `Your stash (as you told me): ${rows.slice(0, 8).map(([k, n]) => `${n} ${k}`).join(', ')}${rows.length > 8 ? `, and ${rows.length - 8} more` : ''}.` : 'I have nothing noted in your stash yet. Say "I have 30 flour", or fill it in on the Quests tab.', rows: rows.length ? rows : null, title: 'Your stash' }
  }
  // "What do I need for Making Dough?" (items, against the stash)
  const needM = q.match(/^what (?:do i|items? do i|do we) need for\s+(?:the\s+)?(.+?)(?:\s+quest)?$/) ?? q.match(/^what does\s+(?:the\s+)?(.+?)(?:\s+quest)?\s+need$/)
  if (needM) {
    const quest = questNamed(needM[1])
    if (quest) {
      const items = needsOf([quest], book)
      return { text: items.length ? `${quest.name} needs ${items.map((n) => `${n.need} ${n.item} (you have ${n.have}${n.short ? `, ${n.short} short` : ''})`).join(', ')}.` : `${quest.name} needs no items: ${questItems(quest).length ? '' : quest.steps.map((s) => s.text).join('; ')}.`, rows: items.map((n) => [n.item, `${n.have}/${n.need}${n.short ? ` · ${n.short} short` : ' · ready'}`] as const), title: quest.name }
    }
  }
  // "What should I bring / collect / look for next raid?"
  if (/\b(what (?:should|do) (?:i|we) (?:bring|collect|look for|find|farm|gather|get|loot)|what do (?:i|we) need(?: for (?:my |the )?quests)?$|what do (?:my|the|our) quests need|shopping list|what am i (?:missing|short)|collect next|need for (?:my )?quests)\b/.test(q)) {
    const plan = stashPlan(book)
    const now = plan.now.filter((n) => n.short > 0)
    const soon = plan.soon.filter((n) => n.short > 0)
    const rows = [...now.map((n) => [`${n.short} ${n.item}`, `now: ${n.quests.join(', ')} (you have ${n.have})`] as const), ...soon.map((n) => [`${n.short} ${n.item}`, `soon: ${n.quests.join(', ')}`] as const)]
    const cur = currentQuests(book)
    return {
      text: rows.length ? (now.length ? `For your quests: ${now.slice(0, 5).map((n) => `${n.short} ${n.item}`).join(', ')}.${soon.length ? ` Then for the next ones: ${soon.slice(0, 3).map((n) => `${n.short} ${n.item}`).join(', ')}.` : ''}` : `For the quests that open next: ${soon.slice(0, 5).map((n) => `${n.short} ${n.item}`).join(', ')}.`) : cur.length ? `Your current quests (${cur.map((x) => x.name).join(', ')}) need no items you are short of; they are about going places. Ask "where is ${cur[0].name}".` : 'Tell me which quests you have done ("finished A Warm Welcome") and I can work out what to bring.',
      rows: rows.length ? rows : null,
      title: 'Bring next raid',
    }
  }
  // "What can I sell?", "what should I keep?"
  if (/\b(what (?:can|should) (?:i|we) sell|sell list|what(?:'s| is) spare|what don'?t i need|junk)\b/.test(q)) {
    const plan = stashPlan(book)
    const rows = plan.spare.map((s) => [`${s.spare} ${s.item}`, `${s.why}${s.value ? ` · ${s.value} each` : ''}`] as const)
    return { text: rows.length ? `Spare (no quest still to do needs it): ${rows.slice(0, 6).map((r) => r[0]).join(', ')}. Check you do not want them for crafting first.` : Object.keys(book.stash).length ? 'Nothing spare: everything you told me about is wanted by a quest, your kit or crafting.' : 'Tell me what is in your stash first ("I have 30 flour").', rows: rows.length ? rows : null, title: 'Spare' }
  }
  if (/\b(what (?:should|do) (?:i|we) keep|keep list|what to keep|don'?t sell)\b/.test(q)) {
    const plan = stashPlan(book)
    const rows = plan.keep.map((k) => [`${k.keep} ${k.item}`, k.why] as const)
    return { text: rows.length ? `Keep: ${rows.slice(0, 6).map((r) => `${r[0]} (${r[1]})`).join('; ')}.` : 'Nothing noted to keep yet: tell me what is in your stash.', rows: rows.length ? rows : null, title: 'Keep' }
  }
  // "What's my next quest?", "what quests can I do?"
  if (/\b(next quests?|what quests? (?:can|should) i do|which quests? (?:are )?(?:open|available)|my quests|quests? (?:i'?m|i am) on|current quests?)\b/.test(q)) {
    const cur = currentQuests(book)
    const soon = upcomingQuests(book)
    const rows = [...cur.map((x) => [x.name, `${questState(x, book) === 'active' ? 'on it' : 'open'} · ${x.giver}`] as const), ...soon.slice(0, 6).map((x) => [x.name, `next · after ${x.requires.map((r) => questById(r)?.name ?? r).join(' and ')}`] as const)]
    const mine = cur.some((x) => questState(x, book) === 'active')
    return { text: cur.length ? `${mine ? (cur.length === 1 ? 'Your quest' : 'Your quests') : 'Open now'}: ${cur.map((x) => `${x.name} (${x.giver})`).join(', ')}.${soon.length ? ` Next: ${soon.slice(0, 3).map((x) => x.name).join(', ')}.` : ''}` : 'No open story quests left by what you have ticked.', rows, title: 'Quests' }
  }
  // "What quests need flour?", "what's flour for?"
  const forM = q.match(/^(?:what|which) quests? (?:need|use|want)s?\s+(.+)$/) ?? q.match(/^what(?:'s| is| are)\s+(.+?)\s+(?:for|used for|needed for)$/)
  if (forM) {
    const item = itemNamed(forM[1])
    if (item) {
      const all = questsNeeding(item, book)
      return { text: all.length ? `${item} is wanted by: ${all.slice(0, 4).map((x) => `${x.quest.name} (${x.count}, ${x.state === 'locked' ? 'later' : x.state})`).join('; ')}. You have ${have(book, item)}.` : `No quest still to do needs ${item}.`, rows: all.map((x) => [x.quest.name, `${x.count} · ${x.state} · ${x.quest.giver}`] as const), title: `Quests wanting ${item}` }
    }
  }
  return null
}
