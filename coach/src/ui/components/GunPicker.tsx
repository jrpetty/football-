// Pick guns by name: the ones picked as chips (× to take one off), and a box that suggests names as you type.

import { useId, useMemo, useState } from 'react'
import { gunNames } from '../../core/hunger/raidStats.ts'
import '../raidRecap.css'

interface Props {
  readonly guns: readonly string[]
  readonly label: string
  readonly onChange: (guns: string[]) => void
}

export function GunPicker({ guns, label, onChange }: Props) {
  const list = useId()
  const names = useMemo(() => gunNames(), [])
  const [typed, setTyped] = useState('')
  const add = () => {
    const t = typed.trim()
    if (!t) return
    const known = names.find((g) => g.toLowerCase() === t.toLowerCase()) ?? names.find((g) => g.toLowerCase().includes(t.toLowerCase()))
    const g = known ?? t.slice(0, 60)
    if (!guns.includes(g)) onChange([...guns, g])
    setTyped('')
  }
  return (
    <div className="gun-pick">
      {guns.length ? (
        <ul className="chips" aria-label={label}>
          {guns.map((g) => (
            <li key={g} className="chip on">
              {g}
              <button type="button" className="chip-x" aria-label={`Take off ${g}`} onClick={() => onChange(guns.filter((x) => x !== g))}>
                ×
              </button>
            </li>
          ))}
        </ul>
      ) : null}
      <form
        className="gun-add"
        onSubmit={(ev) => {
          ev.preventDefault()
          add()
        }}
      >
        <input type="text" list={list} value={typed} onChange={(ev) => setTyped(ev.target.value)} placeholder="Add a gun…" aria-label={`Add to ${label.toLowerCase()}`} maxLength={60} />
        <datalist id={list}>
          {names.map((g) => (
            <option key={g} value={g} />
          ))}
        </datalist>
        <button type="submit" className="btn sm" disabled={!typed.trim()}>
          Add
        </button>
      </form>
    </div>
  )
}
