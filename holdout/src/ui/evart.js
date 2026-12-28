// The picture across the top of an event: nine small scenes drawn in layers
// (sky, far, near) with a little life in them. Plain SVG, so they cost
// nothing to load and stay sharp on any screen.
const W = 720
const H = 220
let n = 0
const rnd = (s) => () => ((s = (s * 16807) % 2147483647) - 1) / 2147483646
const sky = (id, ...stops) => `<defs><linearGradient id="${id}" x1="0" y1="0" x2="0" y2="1">${stops.map(([o, c]) => `<stop offset="${o}" stop-color="${c}"/>`).join('')}</linearGradient></defs><rect width="${W}" height="${H}" fill="url(#${id})"/>`
const hills = (y, amp, c, seed) => {
  const r = rnd(seed)
  let d = `M0 ${H}L0 ${y}`
  for (let x = 0; x <= W; x += 60) d += `Q${x + 30} ${(y - r() * amp).toFixed(0)} ${x + 60} ${(y - r() * amp * 0.4).toFixed(0)}`
  return `<path d="${d}L${W} ${H}z" fill="${c}"/>`
}
const skyline = (y, c, lit, seed) => {
  const r = rnd(seed)
  let out = ''
  for (let x = -10; x < W; ) {
    const w = 22 + r() * 40
    const h = 20 + r() * 62
    out += `<path d="M${x.toFixed(0)} ${H}V${(y - h).toFixed(0)}h${(w * 0.6).toFixed(0)}l${(r() * 8).toFixed(0)} ${(r() * 14 - 4).toFixed(0)}H${(x + w).toFixed(0)}V${H}z" fill="${c}"/>`
    if (lit && r() > 0.72) out += `<rect x="${(x + w * 0.3).toFixed(0)}" y="${(y - h * 0.6).toFixed(0)}" width="3" height="4" fill="${lit}"/>`
    x += w + 1 + r() * 12
  }
  return out
}
// the camp's own wall: pointed logs, seen from inside
const wall = (x0, x1, y, c, hi) => {
  let out = ''
  const r = rnd(x0 + 77)
  for (let x = x0; x < x1; x += 13) {
    const t = y - r() * 6
    out += `<path d="M${x} ${H}V${t.toFixed(1)}l6-12 6 12V${H}z" fill="${c}"/><path d="M${x + 1.500} ${H}V${t.toFixed(1)}l2-4V${H}z" fill="${hi}" opacity=".55"/>`
  }
  return out + `<path d="M${x0} ${y + 22}H${x1}" stroke="${hi}" stroke-width="4" opacity=".5"/>`
}
// people and the dead, standing: a head, shoulders, a coat, legs
const body = (x, y, s, c, o = {}) =>
  `<g transform="translate(${x} ${y}) scale(${o.flip ? -s : s} ${s}) rotate(${o.lean || 0})"><path d="M-4.500 0L-4-15-7.500-16.500-9.500-33Q-9-40-3.500-42L3.500-42Q9-40 9.500-33L7.500-16.500 4-15 4.500 0 1.500 0 .5-14-.5-14-1.500 0z" fill="${c}"/><circle cy="-47.500" r="5.200" fill="${c}"/>${o.arms ? `<path d="M7-36L20-32M7-34L19-28" stroke="${c}" stroke-width="3.400" stroke-linecap="round"/>` : ''}${o.skirt ? `<path d="M-6-28L-10-6H10L6-28z" fill="${c}"/>` : ''}${o.gun ? `<path d="M-8-26L16-34" stroke="${c}" stroke-width="2.800" stroke-linecap="round"/>` : ''}${o.hat ? `<path d="M-9-50H9L5-52.500 4-56H-4L-5-52.500z" fill="${c}"/>` : ''}</g>`
const flame = (x, y, s, d = 0) =>
  `<g transform="translate(${x} ${y}) scale(${s})"><g class="ea-fl" style="animation-delay:${-d}s"><path d="M0 0C-16-3-15-19-7-29-6-21-2-22-3-31-4-41 4-46 5-56 11-44 9-38 13-32 17-26 18-6 0 0z" fill="#f0661c"/><path d="M0-1C-10-3-9-13-4-20-3-15 0-16 0-24 6-18 11-7 0-1z" fill="#ffc64a"/><path d="M0-2C-4-4-4-8-1-13 3-9 4-4 0-2z" fill="#fff2c0"/></g></g>`
const stars = (seed, k = 60, y = 130) => {
  const r = rnd(seed)
  return Array.from({ length: k }, () => `<circle cx="${(r() * W).toFixed(0)}" cy="${(r() * y).toFixed(0)}" r="${(0.5 + r() * 1.1).toFixed(1)}" fill="#fff" opacity="${(0.35 + r() * 0.6).toFixed(2)}"/>`).join('')
}
const glow = (x, y, r, c, o = 0.6) => {
  const id = `eg${++n}`
  return `<defs><radialGradient id="${id}"><stop offset="0" stop-color="${c}" stop-opacity="${o}"/><stop offset="1" stop-color="${c}" stop-opacity="0"/></radialGradient></defs><circle cx="${x}" cy="${y}" r="${r}" fill="url(#${id})"/>`
}
const tree = (x, y, s, c, bend = 0) => `<path transform="translate(${x} ${y}) scale(${s}) skewX(${bend})" d="M-2 0L-1.500-24-16-24-6-40-12-40-3-56-7-56 0-74 7-56 3-56 12-40 6-40 16-24 1.500-24 2 0z" fill="${c}"/>`
const deer = (x, y, s, c, o = {}) =>
  `<g transform="translate(${x} ${y}) scale(${o.flip ? -s : s} ${s})" fill="${c}"><path d="M-22-30C-18-36-2-35 8-34L17-50 15-55 19-54 27-51 29-47 22-46 17-28 13-24 12-13 13 0H10L8-13 7-22-9-22-13-15-12 0H-15L-17-14-20-22z"/><path d="M-22-30l-4 6 3 1z"/>${o.stag ? `<path d="M19-54C14-62 15-70 11-75M16-62L9-66M20-54C21-63 26-67 25-76M22-62L30-66" fill="none" stroke="${c}" stroke-width="1.800" stroke-linecap="round"/>` : ''}</g>`

const ART = {
  storm: () =>
    sky('ea1', [0, '#141b26'], [0.55, '#36424e'], [1, '#6a6a5e']) +
    `<g class="ea-drift"><path d="M-40 34C40-6 120 50 190 18 260-10 330 48 420 22 500-2 570 46 660 14 720-4 760 20 780 30V-10H-40z" fill="#0e141c"/><path d="M-40 60C30 30 110 76 200 48 290 24 350 78 450 50 540 26 640 74 780 46V0H-40z" fill="#1c2630" opacity=".85"/></g>` +
    `<path class="ea-bolt" d="M508 44L486 92 502 94 474 146 526 84 508 82 528 44z" fill="#f4f6ff"/>` +
    `<g class="ea-bolt">${glow(500, 90, 170, '#c8d8ff', 0.5)}</g>` +
    skyline(168, '#161d24', null, 9) + hills(180, 22, '#10161a', 4) +
    tree(92, 200, 1.5, '#0a0f10', -20) + tree(140, 206, 1.1, '#0a0f10', -24) + tree(628, 204, 1.35, '#0a0f10', -22) +
    `<path d="M0 ${H}V196q200-12 380 0t340-4V${H}z" fill="#080c0d"/>` + wall(250, 430, 176, '#1c1712', '#4a3c2c') +
    `<g class="ea-rain" stroke="#a8bccc" stroke-width="1.200" opacity=".5">${Array.from({ length: 70 }, (_, i) => `<path d="M${(i * 73) % 800} ${((i * 47) % 260) - 40}l-12 26"/>`).join('')}</g>`,
  fog: () =>
    sky('ea2', [0, '#8a938e'], [0.6, '#a9aea2'], [1, '#7c8074']) + glow(540, 50, 90, '#f4f0d8', 0.55) +
    `<g opacity=".34">${skyline(150, '#59625e', null, 21)}</g><rect class="ea-fog" x="-80" y="100" width="900" height="60" fill="#a4aaa0" opacity=".6"/>` +
    [[150, 172, 0.95, 6], [212, 176, 1.05, -7], [284, 170, 0.85, 9], [398, 178, 1.15, 4], [470, 172, 0.9, -8], [596, 177, 1.05, 7]].map(([x, y, s, l], i) => `<g opacity="${0.34 + (i % 3) * 0.12}">${body(x, y, s, '#3c4640', { lean: l, arms: i % 2 === 0, flip: i > 3 })}</g>`).join('') +
    `<g filter="url(#none)"><rect class="ea-fog b" x="-120" y="150" width="960" height="46" rx="23" fill="#b4b8ac" opacity=".62"/><rect class="ea-fog" x="-60" y="176" width="900" height="60" rx="30" fill="#9ca196" opacity=".8"/></g>` + wall(0, 90, 150, '#2c2820', '#655843') + wall(640, 722, 150, '#2c2820', '#655843'),
  caravan: () =>
    sky('ea3', [0, '#27405a'], [0.5, '#c07a4c'], [0.75, '#f0b468'], [1, '#d89a5c']) + glow(170, 138, 120, '#fff0c0', 0.8) +
    skyline(150, '#6a4a48', '#ffe0a0', 33) + hills(168, 16, '#4a3838', 8) + `<path d="M0 ${H}V186H${W}V${H}z" fill="#2c221e"/><path d="M0 188H${W}" stroke="#8a6244" stroke-width="2"/>` +
    `<g transform="translate(330 190)"><path d="M0-14V-74H138V-14z" fill="#7c5a30"/><path d="M0-74H138V-66H0z" fill="#a87c44"/><path d="M4-20V-64M24-20V-64M44-20V-64M64-20V-64M84-20V-64M104-20V-64M124-20V-64" stroke="#5c4222" stroke-width="3"/><path d="M144-12V-62H176L194-38 206-34V-12z" fill="#3c6a68"/><path d="M152-40V-56H173L185-40z" fill="#ffe2a0"/><path d="M6-74C8-90 22-92 34-90 40-104 66-104 74-94 88-100 104-96 108-88 124-92 134-86 134-74z" fill="#8a4a3a"/><path d="M10-76C30-98 60-104 74-94M74-94C96-100 116-92 132-78M34-90L46-74M74-94L66-74M108-88L98-74" stroke="#d8c08a" stroke-width="1.800" fill="none"/><path d="M50-100L56-122H90L84-98z" fill="#4a5a3a"/><path d="M112-90V-116M106-116H118M104-108H120" stroke="#3a2c20" stroke-width="3"/><circle cx="26" cy="-10" r="13" fill="#1a1512"/><circle cx="26" cy="-10" r="5" fill="#8a8478"/><circle cx="58" cy="-10" r="13" fill="#1a1512"/><circle cx="58" cy="-10" r="5" fill="#8a8478"/><circle cx="176" cy="-10" r="13" fill="#1a1512"/><circle cx="176" cy="-10" r="5" fill="#8a8478"/><path d="M206-30l70 18-70 10z" fill="#fff0c0" opacity=".28"/></g>` +
    body(262, 202, 1.05, '#1e1613', { hat: 1 }) + body(292, 204, 0.98, '#1e1613', { skirt: 1 }) + body(312, 205, 0.62, '#1e1613') + `<path d="M218 206h34v-16h-34z" fill="#3a2c20"/>` + flame(196, 208, 0.42, 0.4) + glow(196, 196, 50, '#ff9a3c', 0.5),
  fire: () =>
    sky('ea4', [0, '#120e16'], [0.6, '#4a1e18'], [1, '#8e3414']) + stars(5, 24, 60) + glow(380, 150, 230, '#ff6a1c', 0.75) +
    `<g class="ea-smoke" fill="#1a1214" opacity=".8"><circle cx="400" cy="30" r="34"/><circle cx="440" cy="8" r="42"/><circle cx="370" cy="58" r="26"/><circle cx="480" cy="-12" r="46"/></g>` +
    `<path d="M282 200V128L380 84 478 128V200z" fill="#170d0a"/><path d="M270 132L380 80 490 132 484 142 380 94 276 142z" fill="#2a1710"/><path d="M308 146H346V178H308zM414 146H452V178H414z" fill="#ffb040"/><path d="M362 200V150H398V200z" fill="#ff8a24"/>` +
    flame(318, 150, 0.8, 0.1) + flame(442, 148, 0.85, 0.5) + flame(380, 98, 1.2, 0.3) + flame(346, 116, 0.95, 0.7) + flame(424, 118, 1, 0.9) + flame(290, 202, 0.7, 0.2) + flame(474, 202, 0.75, 0.6) +
    `<path d="M0 ${H}V198H${W}V${H}z" fill="#0e0806"/>` + [[110, 1.05], [152, 1], [194, 1.08], [234, 1]].map(([x, s], i) => body(x, 204, s, '#0a0605', { arms: 1, lean: 4 }) + `<path d="M${x + 19} ${174 - (i % 2) * 3}h9l-1.500 9h-6z" fill="#3c464c"/>`).join('') + body(560, 206, 1.1, '#0a0605', { flip: 1, arms: 1, lean: 8 }) +
    `<g class="ea-sparks" fill="#ffc060">${Array.from({ length: 22 }, (_, i) => `<circle cx="${270 + ((i * 53) % 230)}" cy="${20 + ((i * 37) % 130)}" r="${1 + (i % 3) * 0.6}"/>`).join('')}</g>`,
  fever: () =>
    sky('ea5', [0, '#1c1814'], [1, '#33291f']) + glow(480, 74, 210, '#ffc070', 0.6) +
    `<path d="M0 0H${W}V26H0z" fill="#120f0c"/><path d="M60 0V${H}M660 0V${H}" stroke="#18130f" stroke-width="20"/><path d="M480 26V52" stroke="#0c0a08" stroke-width="2"/><path d="M468 52H492L498 84H462z" fill="#ffdc94"/><path d="M465 50H495V55H465z" fill="#4a3c2c"/>` +
    [[96, 0], [300, 1], [504, 2]].map(([x, i]) => `<path d="M${x} 206V118M${x + 146} 206V136" stroke="#5a4632" stroke-width="7"/><path d="M${x} 178H${x + 146}V190H${x}z" fill="#7a6044"/><path d="M${x + 4} 178V158Q${x + 8} 150 ${x + 34} 152L${x + 38} 178z" fill="#d8ccb0"/><path d="M${x + 34} 178Q${x + 38} 148 ${x + 74} 150 ${x + 112} 154 ${x + 142} 166V178z" fill="${['#5e6e54', '#7a4a3c', '#4c5e70'][i]}"/><path d="M${x + 44} 170Q${x + 84} 156 ${x + 138} 172" stroke="#0004" stroke-width="3" fill="none"/><circle cx="${x + 24}" cy="150" r="11" fill="${['#c89a78', '#9a6a4c', '#d8a888'][i]}"/><path d="M${x + 13} 147q4-12 15-9 8 3 6 9-10-6-21 0z" fill="${['#3a2a1e', '#17110d', '#8a5a34'][i]}"/><path d="M${x + 14} 146q10-5 20 1l-1 4q-9-5-18-1z" fill="#e8e4d8"/>`).join('') +
    `<path d="M0 ${H}V206H${W}V${H}z" fill="#1a1510"/>` + body(268, 210, 1.35, '#120e0b', { skirt: 1, arms: 1 }) + `<path d="M294 164h12v9h-12z" fill="#a8b0ac"/>`,
  family: () =>
    sky('ea6', [0, '#3e4e5c'], [0.6, '#8a8a84'], [1, '#a89c84']) + skyline(142, '#5e6668', null, 55) + hills(164, 14, '#4c5048', 12) +
    `<path d="M300 ${H}L352 164H372L440 ${H}z" fill="#6e6658"/><path d="M0 ${H}V194q340-20 720 0V${H}z" fill="#3a3a30" opacity=".85"/><path d="M296 ${H}L346 182H380L446 ${H}z" fill="#74695a"/>` +
    `<g class="ea-snow" fill="#e8e8e0" opacity=".5">${Array.from({ length: 34 }, (_, i) => `<circle cx="${(i * 89) % 720}" cy="${(i * 53) % 200}" r="1.200"/>`).join('')}</g>` +
    body(338, 208, 1.3, '#241f1c', { hat: 1 }) + body(376, 210, 1.18, '#4a2c28', { skirt: 1 }) + `<path d="M392 168V210" stroke="#1c1712" stroke-width="3"/><circle cx="376" cy="149" r="8" fill="#8a8a86"/>` + body(312, 210, 0.78, '#3c4a5c', { skirt: 1 }) + body(404, 211, 0.66, '#6a5434', { skirt: 1 }) + `<path d="M404 184l9 7" stroke="#c8a070" stroke-width="3"/>` +
    wall(0, 210, 128, '#1e1914', '#56483a') + wall(520, 722, 128, '#1e1914', '#56483a') + `<path d="M210 ${H}V96H226V${H}zM504 ${H}V96H520V${H}z" fill="#2c241c"/>`,
  gang: () =>
    sky('ea7', [0, '#140f18'], [0.6, '#4a2226'], [1, '#7a3a2a']) + stars(8, 30, 70) + skyline(150, '#1c1418', null, 71) +
    `<g class="ea-flare">${glow(560, 44, 130, '#ff4a3a', 0.85)}<circle cx="560" cy="44" r="5" fill="#fff0e0"/></g><path d="M470 176Q520 110 558 48" stroke="#ff9a80" stroke-width="2" fill="none" opacity=".55"/>` +
    `<path d="M0 ${H}V188H${W}V${H}z" fill="#120d0d"/>` +
    [[92, 1], [456, -1]].map(([x, f]) => `<g transform="translate(${x + (f < 0 ? 150 : 0)} 196) scale(${f} 1)"><path d="M0-12V-34L24-38 46-60H104L126-38 150-32V-12z" fill="#2a2022"/><path d="M52-54H74V-40H40zM80-54H100L112-40H80z" fill="#0c0a0c"/><path d="M118-28H152V-14H118z" fill="#5a5450"/><path d="M122-28V-14M130-28V-14M138-28V-14M146-28V-14" stroke="#141012" stroke-width="3"/><circle cx="32" cy="-9" r="12" fill="#0a0808"/><circle cx="120" cy="-9" r="12" fill="#0a0808"/><path d="M152-30l110-14V6z" fill="#ffe8b8" opacity=".22"/><circle cx="151" cy="-28" r="5" fill="#fff4d8"/></g>`).join('') +
    [[262, 1.2, { gun: 1 }], [304, 1.32, { hat: 1 }], [346, 1.4, { gun: 1 }], [388, 1.26, { flip: 1, gun: 1 }], [428, 1.18, { flip: 1, hat: 1 }], [470, 1.24, { arms: 1 }]].map(([x, s, o]) => body(x, 208, s, '#080506', o)).join(''),
  herd: () =>
    sky('ea8', [0, '#7aa0a8'], [0.55, '#e0c890'], [1, '#c8a868']) + glow(360, 118, 170, '#fff6d8', 0.9) + skyline(140, '#a89a80', null, 91) + hills(158, 18, '#8a8258', 15) +
    `<path d="M322 ${H}L352 150H368L470 ${H}z" fill="#8c8270"/><path d="M362 156l4 12M368 176l6 16M378 200l6 16" stroke="#d8ccac" stroke-width="2.500"/><path d="M0 ${H}V180Q160 164 322 ${H}zM720 ${H}V176Q560 160 470 ${H}z" fill="#5c6034"/>` +
    [[338, 162, 0.36], [366, 164, 0.4, 1], [390, 168, 0.46], [350, 178, 0.6, 1], [396, 184, 0.68, 0, 1], [330, 196, 0.86, 0, 1], [420, 202, 0.95, 1], [276, 210, 1.15, 1], [486, 212, 1.2, 0, 1]].map(([x, y, s, stag, flip], i) => deer(x, y, s, ['#6a4e30', '#5a4028', '#76583a'][i % 3], { stag, flip })).join('') + tree(60, 206, 1.7, '#3c4626') + tree(118, 210, 1.2, '#44502c') + tree(664, 208, 1.6, '#3c4626') + `<g fill="#f8e8b0" opacity=".7" class="ea-sparks">${Array.from({ length: 16 }, (_, i) => `<circle cx="${(i * 97) % 720}" cy="${90 + ((i * 31) % 90)}" r="1.300"/>`).join('')}</g>`,
  stars: () =>
    sky('ea9', [0, '#060a1c'], [0.6, '#16244a'], [1, '#3a4468']) + stars(3, 150, 170) + glow(200, 40, 200, '#4a6ab0', 0.35) +
    [[120, 10, 0, 150], [330, -10, 0.8, 190], [520, 20, 1.5, 130], [640, -4, 2.1, 170], [230, 46, 2.7, 110], [430, 40, 3.300, 150]].map(([x, y, d, l], i) => `<g class="ea-star" style="animation-delay:${d}s"><path d="M${x} ${y}l${-l * 0.86} ${l * 0.5}" stroke="${i % 3 === 1 ? '#a8ffd0' : '#f4f8ff'}" stroke-width="2.200" stroke-linecap="round"/><circle cx="${x - l * 0.86}" cy="${y + l * 0.5}" r="2.800" fill="#fff"/></g>`).join('') +
    skyline(184, '#0a0e1c', null, 13) + `<path d="M150 ${H}V176L300 148 452 176V${H}z" fill="#05070e"/><path d="M140 180L300 146 462 180 458 187 300 155 144 187z" fill="#141a2c"/>` +
    [[232, 156, 0.6], [268, 150, 0.7], [332, 149, 0.55], [366, 156, 0.68]].map(([x, y, s]) => body(x, y + 4, s, '#05070e', {})).join('') + `<path d="M0 ${H}V204H${W}V${H}z" fill="#05070e"/>` + wall(520, 722, 178, '#070a12', '#1c2438') + flame(82, 208, 0.4, 0.2) + glow(82, 198, 60, '#ff9a3c', 0.5) + body(54, 210, 0.95, '#05070e') + body(112, 210, 0.9, '#05070e', { flip: 1 }),
}
export const eventArt = (kind) => (ART[kind] ? `<svg class="evart" viewBox="0 0 ${W} 276" preserveAspectRatio="xMidYMin slice" aria-hidden="true">${ART[kind]()}</svg>` : '')
