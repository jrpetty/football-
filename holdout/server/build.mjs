// Build what the server ships: the game page and the camp worker.
import { build } from 'esbuild'
import { execFileSync } from 'node:child_process'
import { mkdirSync, copyFileSync, cpSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import path from 'node:path'

const here = path.dirname(fileURLToPath(import.meta.url))
mkdirSync(path.join(here, 'public'), { recursive: true })
execFileSync(process.execPath, [path.join(here, '..', 'build.mjs'), '--out', path.join(here, 'public', 'index.html')], { stdio: 'inherit' })
// the picture a link to the game shows in a chat
copyFileSync(path.join(here, 'og.jpg'), path.join(here, 'public', 'og.jpg'))
// and what a phone puts on its home screen
cpSync(path.join(here, 'icons'), path.join(here, 'public', 'icons'), { recursive: true })
// the weekly challenge's rules, so the server works scores out for itself
await build({
  entryPoints: [path.join(here, 'weekly.mjs')],
  bundle: true,
  platform: 'node',
  format: 'esm',
  target: 'node20',
  outfile: path.join(here, 'dist', 'weekly.mjs'),
  logLevel: 'warning',
  loader: { '.webp': 'dataurl', '.bin': 'binary' },
})
await build({
  entryPoints: [path.join(here, 'camp.mjs')],
  bundle: true,
  platform: 'node',
  format: 'esm',
  target: 'node20',
  outfile: path.join(here, 'dist', 'camp.mjs'),
  alias: { peerjs: path.join(here, 'peer-stub.mjs') },
  logLevel: 'warning',
  loader: { '.webp': 'dataurl', '.bin': 'binary' },
})
console.log('Built server/dist/camp.mjs and weekly.mjs')
