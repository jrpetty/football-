// Pictograms of the interface: one hand, one line weight, no emoji. White on clear; the game tints them.
//   node icons.cjs <out dir>     -> <key>.png, 96 px
const fs = require('fs'), { chromium } = require('playwright')
const out = process.argv[2]; fs.mkdirSync(out, { recursive: true })
const S = 'fill="none" stroke="#fff" stroke-width="4.5" stroke-linecap="round" stroke-linejoin="round"', F = 'fill="#fff"', K = 'fill="#000"'
const T = 'fill="none" stroke="#fff" stroke-width="3.4" stroke-linecap="round" stroke-linejoin="round"'
const C = 'fill="none" stroke="#000" stroke-width="4" stroke-linecap="round" stroke-linejoin="round"'   // cuts: black becomes clear
const drop = 'M32 7 C32 7 14 28 14 40 a18 18 0 0 0 36 0 C50 28 32 7 32 7Z'
const head = 'M24 58 v-9 h-7 a4 4 0 0 1 -4 -4 v-7 l-5 -3 6 -11 C15 12 24 6 35 6 c12 0 21 9 21 21 0 9 -5 15 -8 19 v12 Z'
const skull = 'M32 7 c-14 0 -23 9 -23 22 0 8 3 13 8 16 v9 a3 3 0 0 0 3 3 h24 a3 3 0 0 0 3 -3 v-9 c5 -3 8 -8 8 -16 C55 16 46 7 32 7Z'
const pack = 'M20 20 h24 a8 8 0 0 1 8 8 v24 a5 5 0 0 1 -5 5 H17 a5 5 0 0 1 -5 -5 V28 a8 8 0 0 1 8 -8Z'
const I = {
  m_hunger: `<path ${F} d="M16 6 v15 a7 7 0 0 0 5 6.7 V56 a3 3 0 0 0 6 0 V27.7 a7 7 0 0 0 5 -6.7 V6 h-3 v14 h-3.4 V6 h-3.2 v14 H19 V6Z M46 6 c-6 2 -9 10 -9 20 0 5 2 8 5 9 v21 a3 3 0 0 0 6 0 V6Z"/>`,
  m_full: `<circle ${S} cx="32" cy="32" r="24"/><circle ${F} cx="32" cy="32" r="14"/>`,
  m_thirst: `<path ${F} d="${drop}"/><path ${C} d="M22 41 a10 10 0 0 0 8 9"/>`,
  m_tired: `<path ${F} d="M40 8 a25 25 0 1 0 17 34 A21 21 0 0 1 40 8Z"/><path ${T} d="M46 12 h11 l-11 13 h11"/>`,
  m_endurance: `<path ${S} d="M32 8 v20 M32 24 l-8 7 M32 24 l8 7"/><path ${F} d="M22 17 C12 21 7 34 7 46 c0 7 3 9 7 8 l9 -3 c3 -1 4 -3 4 -6 V34 l-6 5 -2 -3 6 -6 V20 c0 -3 -1 -4 -3 -3Z M42 17 c10 4 15 17 15 29 0 7 -3 9 -7 8 l-9 -3 c-3 -1 -4 -3 -4 -6 V34 l6 5 2 -3 -6 -6 V20 c0 -3 1 -4 3 -3Z"/>`,
  m_bleeding: `<path ${F} d="M24 14 C24 14 9 31 9 41 a15 15 0 0 0 30 0 C39 31 24 14 24 14Z"/><path ${F} d="M47 5 c0 0 -8 10 -8 15 a8 8 0 0 0 16 0 C55 15 47 5 47 5Z M52 36 c0 0 -5 7 -5 10 a5 5 0 0 0 10 0 c0 -3 -5 -10 -5 -10Z"/>`,
  m_pain: `<path ${F} d="M37 4 L13 36 h14 L22 60 49 25 H34 Z"/>`,
  m_injured: `<path ${F} d="M24 8 h16 v16 h16 v16 H40 v16 H24 V40 H8 V24 h16Z"/><path ${C} d="M32 14 l-5 11 9 8 -7 9 5 9"/>`,
  m_panic: `<path ${S} d="M5 32 C13 18 22 13 32 13 s19 5 27 19 C51 46 42 51 32 51 S13 46 5 32Z"/><circle ${F} cx="32" cy="32" r="6"/><path ${T} d="M32 3 v4 M12 8 l3 4 M52 8 l-3 4 M32 57 v4"/>`,
  m_cold: `<path ${S} d="M32 5 v54 M8.600 18.500 l46.800 27 M55.400 18.500 l-46.800 27"/><path ${T} d="M25 9 l7 7 7 -7 M25 55 l7 -7 7 7 M9 28 l9 -3 -2 -10 M55 36 l-9 3 2 10 M55 28 l-9 -3 2 -10 M9 36 l9 3 -2 10"/>`,
  m_hot: `<path ${S} d="M20 38 V13 a7 7 0 0 1 14 0 v25 a12 12 0 1 1 -14 0Z"/><circle ${F} cx="27" cy="48" r="6.500"/><path ${S} d="M27 46 V24"/><path ${T} d="M44 14 h12 M44 24 h8 M44 34 h12"/>`,
  m_wet: `<path ${F} d="M18 36 a11 11 0 0 1 0 -22 h1 a15 15 0 0 1 28 3 10 10 0 0 1 -1 19Z"/><path ${S} d="M19 45 l-4 10 M32 45 l-4 10 M45 45 l-4 10"/>`,
  m_sick: `<path ${S} d="M22 6 v11 c0 8 -13 9 -13 23 0 12 10 18 21 18 14 0 25 -8 25 -21 0 -11 -9 -17 -17 -15 -5 1 -6 -3 -6 -7 V6"/><path ${T} d="M21 41 c4 -5 8 5 12 0 s8 5 12 0"/>`,
  m_infection: `<circle ${F} cx="32" cy="32" r="14"/><path ${S} d="M32 18 V8 M32 46 v10 M18 32 H8 M46 32 h10 M22 22 l-7 -7 M42 42 l7 7 M42 22 l7 -7 M22 42 l-7 7"/><circle ${F} cx="32" cy="7" r="3.500"/><circle ${F} cx="32" cy="57" r="3.500"/><circle ${F} cx="7" cy="32" r="3.500"/><circle ${F} cx="57" cy="32" r="3.500"/><circle ${K} cx="28" cy="29" r="3"/><circle ${K} cx="37" cy="35" r="3.500"/>`,
  m_heavy: `<path ${F} d="M17 24 h30 l9 32 H8Z"/><circle ${S} cx="32" cy="15" r="7"/><path ${C} d="M22 43 h20"/>`,
  m_unhappy: `<path ${F} d="${head}"/><path ${C} d="M31 22 c-6 0 -6 -9 1 -9 8 0 12 6 9 13 -3 6 -13 7 -16 1"/>`,
  m_pk: `<g transform="rotate(-45 32 32)"><rect ${S} x="6" y="20" width="52" height="24" rx="12"/><path ${F} d="M32 20 h14 a12 12 0 0 1 0 24 H32Z"/></g>`,
  m_cough: `<path ${F} d="M6 58 V46 C3 41 3 36 3 32 3 18 12 9 23 9 c10 0 16 6 16 14 l4 9 -5 3 v4 l-9 1 v3 l8 2 v4 a4 4 0 0 1 -4 4 h-7 v5Z"/><path ${T} d="M46 40 l13 -5 M47 47 h12 M46 54 l12 5"/>`,
  m_strain: `<path ${F} d="M10 10 c7 -4 13 0 14 6 l2 13 c7 -6 19 -6 25 2 6 9 1 23 -13 26 -12 2 -24 -2 -28 -14 C7 33 8 20 10 10Z"/><path ${C} d="M26 30 c-3 3 -4 6 -4 10 M39 38 c-5 0 -8 2 -10 6"/><path ${T} d="M46 6 l-6 9 h9 l-5 8"/>`,
  m_dirty: `<path ${F} d="M19 58 c-6 -8 -10 -16 -13 -24 -1 -5 5 -7 8 -2 l5 8 V13 a4 4 0 0 1 8 0 v15 V9 a4 4 0 0 1 8 0 v19 V12 a4 4 0 0 1 8 0 v18 V20 a4 4 0 0 1 8 0 v22 c0 8 -3 12 -6 16Z"/><circle ${K} cx="27" cy="42" r="4"/><circle ${K} cx="38" cy="48" r="3"/><circle ${K} cx="39" cy="37" r="2.200"/><circle ${K} cx="29" cy="52" r="2.200"/>`,
  m_smell: `<path ${S} d="M16 40 c-8 -8 8 -13 0 -22 M32 40 c-8 -10 8 -18 0 -30 M48 40 c-8 -8 8 -13 0 -22"/><path ${F} d="M6 50 h52 l-5 8 H11Z"/>`,
  m_bored: `<circle ${S} cx="32" cy="32" r="25"/><path ${S} d="M32 16 v16 l11 7"/>`,
  m_drunk: `<path ${F} d="M25 4 h14 v5 h-2 v11 c0 4 9 7 9 15 v21 a4 4 0 0 1 -4 4 H22 a4 4 0 0 1 -4 -4 V35 c0 -8 9 -11 9 -15 V9 h-2Z"/><path ${K} d="M23 37 h18 v12 H23Z"/>`,
  m_craving: `<path ${F} d="M4 42 h36 v11 H4Z M43 42 h6 v11 h-6Z"/><path ${T} d="M46 34 c0 -8 -9 -6 -9 -13 0 -6 8 -6 8 -13 M56 36 c0 -11 -8 -9 -8 -17"/>`,
  m_thin: `<rect ${S} x="7" y="7" width="50" height="50" rx="8"/><path ${S} d="M18 28 a14 14 0 0 1 28 0Z"/><path ${T} d="M32 27 l5 -7"/><path ${S} d="M24 45 l8 6 8 -6"/>`,
  skill_fitness: `<path ${F} d="M32 57 C10 42 5 30 7 21 9 11 23 7 32 18 41 7 55 11 57 21 59 30 54 42 32 57Z"/><path ${C} d="M8 33 h13 l5 -9 7 17 5 -8 h18"/>`,
  skill_strength: `<path ${F} d="M22 28 h20 v8 H22Z M12 16 h8 v32 h-8Z M44 16 h8 v32 h-8Z M4 23 h6 v18 H4Z M54 23 h6 v18 h-6Z"/>`,
  skill_sprinting: `<circle ${F} cx="43" cy="9" r="6"/><path ${S} stroke-width="6.500" d="M19 21 l12 -4 9 6 -9 14 11 7 -3 14 M31 36 l-7 11 H11 M38 24 l5 7 9 -1"/>`,
  skill_lightfoot: `<path ${F} d="M22 24 c8 -2 13 5 12 13 0 5 -3 7 -2 12 1 6 -3 10 -8 10 -6 0 -8 -5 -7 -11 1 -5 -3 -8 -3 -13 0 -6 3 -10 8 -11Z"/><circle ${F} cx="13" cy="19" r="3"/><circle ${F} cx="19.500" cy="14.500" r="3.200"/><circle ${F} cx="27" cy="13" r="3.500"/><circle ${F} cx="35.500" cy="15" r="4.500"/><path ${T} d="M46 38 a10 10 0 0 1 0 14 M52 32 a18 18 0 0 1 0 26"/>`,
  skill_blunt: `<path ${F} d="M8 51 L31 28 l5 5 L13 56 a3.500 3.500 0 0 1 -5 -5Z M26 14 l9 -9 c8 2 12 5 16 9 l8 8 -13 13 -7 -7 -5 -1 -8 -8Z"/>`,
  skill_blade: `<path ${F} d="M57 6 C41 9 28 20 21 34 l9 9 C44 36 55 23 57 6Z M16 35 l13 13 -4 4 -4.500 -4.500 L12 57 a3.800 3.800 0 0 1 -5 -5 l9.500 -8.500 L12 39Z"/>`,
  skill_firearms: `<circle ${S} cx="32" cy="32" r="19"/><path ${S} d="M32 5 v15 M32 44 v15 M5 32 h15 M44 32 h15"/><circle ${F} cx="32" cy="32" r="3"/>`,
  skill_carpentry: `<path ${F} d="M4 24 l38 -10 6 16 -5 1 -2 5 -4 -3 -3 5 -4 -3 -3 5 -4 -3 -3 5 -4 -3 -3 5 -4 -3 -3 4Z"/><path ${S} d="M46 14 c8 -3 14 3 13 11 -1 6 -5 8 -10 6Z"/>`,
  skill_engineering: `<path ${F} fill-rule="evenodd" d="M27 5 h10 l1.500 7 5.500 2.300 6 -4 7 7 -4 6 2.300 5.500 7 1.500 v0 9 l-7 1.500 -2.300 5.500 4 6 -7 7 -6 -4 -5.500 2.300 -1.500 7 H27 l-1.500 -7 -5.500 -2.300 -6 4 -7 -7 4 -6 -2.300 -5.500 -7 -1.500 v-9 l7 -1.500 2.300 -5.500 -4 -6 7 -7 6 4 5.500 -2.300Z M32 23 a10 10 0 1 0 0 20 10 10 0 0 0 0 -20Z"/>`,
  skill_firstaid: `<path ${F} d="M22 14 v-4 a5 5 0 0 1 5 -5 h10 a5 5 0 0 1 5 5 v4 h11 a5 5 0 0 1 5 5 v32 a5 5 0 0 1 -5 5 H11 a5 5 0 0 1 -5 -5 V19 a5 5 0 0 1 5 -5Z M27 14 h10 v-4 H27Z" fill-rule="evenodd"/><path ${K} d="M28 23 h8 v8 h8 v8 h-8 v8 h-8 v-8 h-8 v-8 h8Z"/>`,
  skill_scavenging: `<circle ${S} stroke-width="6" cx="26" cy="26" r="17"/><path ${S} stroke-width="8" d="M40 40 l16 16"/><path ${T} d="M17 26 a9 9 0 0 1 9 -9"/>`,
  skill_cooking: `<path ${F} d="M11 27 h42 v21 a9 9 0 0 1 -9 9 H20 a9 9 0 0 1 -9 -9Z M9 18 h46 v6 H9Z M27 11 h10 v5 H27Z M3 30 h6 v7 H3Z M55 30 h6 v7 h-6Z"/>`,
  skill_farming: `<path ${S} d="M32 55 V30"/><path ${F} d="M32 34 C31 20 22 13 6 14 7 28 17 35 32 34Z M32 28 C32 15 41 7 58 7 57 21 48 29 32 28Z"/><path ${S} d="M12 57 h40"/>`,
  skill_foraging: `<path ${F} d="M6 33 C6 17 18 7 32 7 s26 10 26 26 c0 3 -52 3 -52 0Z M25 38 h14 l3 15 a5 5 0 0 1 -5 6 H27 a5 5 0 0 1 -5 -6Z"/><circle ${K} cx="22" cy="21" r="4"/><circle ${K} cx="37" cy="16" r="3.200"/><circle ${K} cx="44" cy="26" r="3.200"/>`,
  ui_heart: `<path ${F} d="M32 57 C10 42 5 30 7 21 9 11 23 7 32 18 41 7 55 11 57 21 59 30 54 42 32 57Z"/>`,
  ui_bolt: `<path ${F} d="M37 4 L13 36 h14 L22 60 49 25 H34 Z"/>`,
  ui_water: `<path ${F} d="${drop}"/><path ${C} d="M22 41 a10 10 0 0 0 8 9"/>`,
  ui_skull: `<path ${F} d="${skull}"/><circle ${K} cx="22.500" cy="30" r="6"/><circle ${K} cx="41.500" cy="30" r="6"/><path ${K} d="M32 38 l-4 6 h8Z"/><path ${C} stroke-width="3" d="M27 51 v6 M37 51 v6"/>`,
  ui_lock: `<rect ${F} x="12" y="28" width="40" height="29" rx="4"/><path ${S} stroke-width="6" d="M20 28 v-8 a12 12 0 0 1 24 0 v8"/><path ${K} d="M32 36 a4 4 0 0 1 2.500 7 l1.500 7 h-8 l1.500 -7 a4 4 0 0 1 2.500 -7Z"/>`,
  ui_door: `<path ${F} d="M14 5 h36 v54 H14Z"/><path ${K} d="M20 11 h24 v16 H20Z M20 33 h24 v20 H20Z"/><circle ${F} cx="39" cy="41" r="3.500"/>`,
  ui_box: `<path ${F} d="M6 20 l8 -11 h36 l8 11Z M7 24 h50 v32 H7Z"/><path ${K} d="M25 32 h14 v5 H25Z"/>`,
  ui_hand: `<path ${F} d="M19 58 c-6 -8 -10 -16 -13 -24 -1 -5 5 -7 8 -2 l5 8 V13 a4 4 0 0 1 8 0 v15 V9 a4 4 0 0 1 8 0 v19 V12 a4 4 0 0 1 8 0 v18 V20 a4 4 0 0 1 8 0 v22 c0 8 -3 12 -6 16Z"/>`,
  ui_zombie: `<path ${F} d="${skull}"/><circle ${K} cx="22" cy="28" r="7"/><circle ${K} cx="42" cy="31" r="5"/><circle ${F} cx="22" cy="28" r="2.200"/><circle ${F} cx="42" cy="31" r="2"/><path ${C} stroke-width="3" d="M19 44 l6 4 5 -4 5 4 5 -4 5 4"/><path ${C} stroke-width="3" d="M40 9 l-4 7 6 3"/>`,
  ui_sun: `<circle ${F} cx="32" cy="32" r="12"/><path ${S} d="M32 5 v7 M32 52 v7 M5 32 h7 M52 32 h7 M13 13 l5 5 M46 46 l5 5 M51 13 l-5 5 M18 46 l-5 5"/>`,
  ui_moon: `<path ${F} d="M42 8 a26 26 0 1 0 15 34 A21 21 0 0 1 42 8Z"/>`,
  ui_fire: `<path ${F} d="M34 4 c2 12 16 17 16 34 a18 18 0 0 1 -36 0 c0 -9 5 -13 7 -19 3 2 5 5 5 9 6 -5 9 -14 8 -24Z"/><path ${K} d="M33 35 c1 6 7 7 7 14 a8 8 0 0 1 -16 0 c0 -6 7 -7 9 -14Z"/>`,
  ui_save: `<path ${S} d="M32 6 v28 M20 24 l12 12 12 -12"/><path ${S} d="M8 40 v14 a3 3 0 0 0 3 3 h42 a3 3 0 0 0 3 -3 V40"/>`,
  ui_bandage: `<g transform="rotate(-45 32 32)"><rect ${F} x="2" y="21" width="60" height="22" rx="11"/><path ${K} d="M20 21 h3 v22 h-3Z M41 21 h3 v22 h-3Z"/><circle ${K} cx="28.500" cy="28" r="2"/><circle ${K} cx="35.500" cy="28" r="2"/><circle ${K} cx="28.500" cy="36" r="2"/><circle ${K} cx="35.500" cy="36" r="2"/></g>`,
}
I.ui_food = I.m_hunger; I.m_guts = I.ui_zombie
;(async () => {
  const b = await chromium.launch(), p = await b.newPage({ viewport: { width: 96, height: 96 } })
  for (const k in I) {
    // white on black, then brightness becomes the opacity: cuts end up clear
    await p.setContent(`<body style="margin:0;background:#000"><svg width="96" height="96" viewBox="-2 -2 68 68">${I[k]}</svg></body>`)
    await p.screenshot({ path: `${out}/${k}.png` })
  }
  await b.close(); console.log(Object.keys(I).length)
})()
