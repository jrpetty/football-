// A note to whoever runs the game, from inside it. The website only: there
// is nobody at the other end of the single file or the artifact.
import { S, day } from '../game/state.js'
import { sendNote } from '../net/pulse.js'
import { onServer } from '../net/transport.js'
import { sfx } from '../core/audio.js'
import { h } from '../core/util.js'
import { fpsNow } from './fps.js'

let can = false
onServer().then((v) => (can = v))
export const canFeedback = () => can

export function feedbackModal(ui) {
  let mood = 0
  const about = () => `${S.settings.quality || 'high'} graphics, ${Math.round(fpsNow())} fps, ${matchMedia('(pointer: coarse)').matches ? 'touch' : 'mouse'}${S.mp ? ', with friends' : S.weekly ? ', weekly' : ''}`
  const box = h('textarea.inp', { rows: 5, maxLength: 1500, placeholder: 'What was confusing, broken, boring or great?', 'aria-label': 'Your feedback' })
  box.addEventListener('keydown', (e) => e.stopPropagation())
  const said = h('p.lb-err', { hidden: true, role: 'alert' })
  const moods = h(
    'div.seg.fb-mood',
    ['Not for me', 'It’s all right', 'Love it'].map((t, i) =>
      h('button', {
        type: 'button',
        'aria-pressed': 'false',
        onclick: (e) => {
          mood = i + 1
          sfx('select')
          for (const b of moods.children) (b.classList.toggle('on', b === e.currentTarget), b.setAttribute('aria-pressed', String(b === e.currentTarget)))
        },
      }, t),
    ),
  )
  const go = h('button.btn.go', {
    onclick: async () => {
      if (!mood && !box.value.trim()) {
        said.textContent = 'Pick an answer or write something first.'
        said.hidden = false
        return sfx('error')
      }
      go.disabled = true
      const r = await sendNote({ mood, text: box.value.trim(), day: day(), about: about() })
      go.disabled = false
      if (r.err) {
        said.textContent = r.err === 'slow-down' ? 'That’s a lot of notes at once. Give it a minute.' : 'It didn’t get through. Your text is still here; try again.'
        said.hidden = false
        return sfx('error')
      }
      ui.closeModal()
      ui.toast('Sent. Thank you, it gets read.', 'good')
      sfx('complete')
    },
  }, 'Send')
  return h('div.invite.feedback', h('h2', 'How is it so far?'), moods, box, h('p.note', `Sent with it: the day your camp is on, and “${about()}”. Nothing about you: add a way to reach you if you want an answer.`), said, h('div.mactions', h('button.btn.ghost', { onclick: () => ui.closeModal() }, 'Cancel'), go))
}
