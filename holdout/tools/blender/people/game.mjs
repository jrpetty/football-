// The game's own body mesh, unpacked for the Blender scripts: node game.mjs OUTDIR
import { writeFileSync } from 'node:fs'
import { inflateRawSync } from 'node:zlib'
import { HEAD, DATA } from '../../../src/models/humandata.js'
const raw = inflateRawSync(Buffer.from(DATA, 'base64'))
const out = process.argv[2]
writeFileSync(out + '/game.raw', raw)
writeFileSync(out + '/game.json', JSON.stringify(HEAD))
console.log(raw.length, HEAD.parts.map((p) => p.n + ':' + p.l).join(' '), JSON.stringify({ ...HEAD, parts: 0 }))
