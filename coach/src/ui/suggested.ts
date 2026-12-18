// The one-click questions under the question box, for the game in play. Plain data, so tests can check them.

import type { GameProfile } from '../core/profile/schema.ts'

/** One-click questions for the game. HUNGER: the ones that matter between raids, or during one (with a raid timer set). */
export function suggestedQuestions(profile: GameProfile, raid = false): string[] {
  if (profile.id === 'hunger')
    return raid ? ['How long left?', 'What should I check here?', 'Where next?', 'Safest way out', 'What do my quests need?'] : ['What do my quests need?', 'Plan my raid', 'Where do keys spawn?', 'What should I take?', 'What can I sell?']
  const out: string[] = []
  // DayZ: places and guns (a sign spelled the way it looks works too).
  if (profile.id === 'dayz') out.push("I'm at Turovo", 'What now?', 'Where do I find a canteen?', 'Take me to the nearest hospital', 'Where is Typobo?')
  const heatmaps = new Set((profile.heatmaps ?? []).map((h) => h.id))
  if (heatmaps.has('conceded')) out.push('Where do I concede the most?')
  if (heatmaps.has('turnovers')) out.push('Where are my passes failing?')
  if (heatmaps.has('deaths')) out.push('Where am I dying most?')
  if (profile.mistakes?.length) out.push('What mistakes am I making?')
  if (profile.matchStats) out.push('How are my stats trending?')
  if (profile.episodes.length) out.push('What patterns have you seen?')
  out.push('How did that match go?')
  return out.slice(0, 5)
}
