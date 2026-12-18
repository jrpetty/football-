// HUNGER: Craft & trade. From your stash and the quests you are on: what you can make now (quest needs first),
// what you are one ingredient short of (with where to get it and what spare to sell to cover it), and the spare
// worth selling. Values are the catalogue's, roughly; nothing is read from the game here.

import { useMemo, useState } from 'react'
import { craftPlan, recipeLine, sellToCover } from '../../core/hunger/crafting.ts'
import { moneyText } from '../../core/hunger/catalogue.ts'
import type { StashBook } from '../../core/hunger/quests.ts'
import { ItemIcon } from './ItemIcon.tsx'

const SHOW = 5

export function CraftPanel({ book }: { book: StashBook }) {
  const plan = useMemo(() => craftPlan(book, { limit: 30 }), [book])
  const [more, setMore] = useState(false)
  const cut = <T,>(xs: readonly T[]) => (more ? xs : xs.slice(0, SHOW))
  const empty = !Object.keys(book.stash).length
  return (
    <section className="panel craft" aria-labelledby="craft-h">
      <div className="panel-head">
        <h2 id="craft-h">Craft &amp; trade</h2>
      </div>
      {empty ? (
        <p className="small muted">Count your stash (or scan it) and this shows what you can make, what you are one item short of, and what to sell.</p>
      ) : (
        <>
          <h3 className="craft-h3">Make now</h3>
          {plan.now.length ? (
            <ul className="craft-list" aria-label="Make now">
              {cut(plan.now).map((c) => (
                <li key={c.recipe.output}>
                  <ItemIcon name={c.recipe.output} size={26} />
                  <span>
                    <b>{c.recipe.output}</b>
                    {c.times > 1 ? ` ×${c.times}` : ''}
                    {c.forQuests.length ? <span className="badge neutral craft-q">for {c.forQuests[0]}</span> : null}
                    <br />
                    <span className="small muted">{recipeLine(c.recipe)}</span>
                  </span>
                </li>
              ))}
            </ul>
          ) : (
            <p className="small muted">Nothing can be made from your stash as counted.</p>
          )}
          {plan.short.length ? (
            <>
              <h3 className="craft-h3">One item short</h3>
              <ul className="craft-list" aria-label="One item short">
                {cut(plan.short).map((s) => {
                  const lack = s.missing.need - s.missing.have
                  const cover = s.missing.sold.length && s.missing.cost > 0 ? sellToCover(plan, s.missing.cost) : null
                  return (
                    <li key={s.recipe.output}>
                      <ItemIcon name={s.recipe.output} size={26} />
                      <span>
                        <b>{s.recipe.output}</b>
                        {s.forQuests.length ? <span className="badge neutral craft-q">for {s.forQuests[0]}</span> : null}
                        <br />
                        <span className="small">
                          Need {lack} more {s.missing.item}
                          {s.missing.sold.length ? `: sold by ${s.missing.sold.slice(0, 2).join(', ')}` : s.missing.found ? `: found ${s.missing.found}` : ''}
                          {s.missing.cost > 0 ? ` (about ${moneyText(s.missing.cost)})` : ''}.
                        </span>
                        {cover?.length ? <span className="small muted"> Sell {cover.map((x) => `${x.n} ${x.item}`).join(', ')} to cover it.</span> : null}
                      </span>
                    </li>
                  )
                })}
              </ul>
            </>
          ) : null}
          {plan.sell.length ? (
            <>
              <h3 className="craft-h3">Spare to sell · about {moneyText(plan.sellWorth)}</h3>
              <ul className="craft-list craft-sell" aria-label="Spare to sell">
                {cut(plan.sell).map((x) => (
                  <li key={x.item}>
                    <ItemIcon name={x.item} size={22} />
                    <span className="small">
                      {x.n} {x.item} <span className="muted">· about {moneyText(x.worth)}</span>
                    </span>
                  </li>
                ))}
              </ul>
            </>
          ) : null}
          {plan.now.length > SHOW || plan.short.length > SHOW || plan.sell.length > SHOW ? (
            <button type="button" className="btn sm ghost" onClick={() => setMore(!more)}>
              {more ? 'Show less' : 'Show more'}
            </button>
          ) : null}
          <p className="small muted">Values are rough guides from the item list; shop prices can differ.</p>
        </>
      )}
    </section>
  )
}
