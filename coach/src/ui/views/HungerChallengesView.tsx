// HUNGER Challenges: the board (a fixed set to beat on each map) and the challenge you have loaded or rolled.

import '../challengeBoard.css'
import { useRef } from 'react'
import { ChallengeBoard } from '../components/ChallengeBoard.tsx'
import { ChallengeCard } from '../components/ChallengeCard.tsx'
import type { CoachSession, SessionState } from '../session.ts'

export function HungerChallengesView({ state, session }: { state: SessionState; session: CoachSession }) {
  const card = useRef<HTMLDivElement>(null)
  return (
    <div className="challenges">
      <ChallengeBoard state={state} session={session} onPicked={() => card.current?.scrollIntoView({ behavior: 'smooth', block: 'nearest' })} />
      <div ref={card} className="challenges-card">
        <ChallengeCard state={state} session={session} />
      </div>
    </div>
  )
}
