// Looking for local AIs on this PC. Main process only. Three things, all read-only:
//  - each known app's usual address on THIS computer (127.0.0.1) is asked for its list of models (GET /v1/models,
//    1.5 seconds each, no key, nothing sent);
//  - the usual install folders are checked to exist, so an app that is installed but not answering can be named;
//  - the PC's memory, processor and graphics card (nvidia-smi when it is there, else what Chromium reports).
// Nothing here touches the game, and nothing leaves the computer.

import { execFile } from 'node:child_process'
import { existsSync } from 'node:fs'
import { cpus, homedir, totalmem } from 'node:os'
import { join } from 'node:path'
import { KNOWN_LOCAL_AIS, type LocalAiFound, type LocalAiScan, type PcGpu, type PcSpec } from '../../shared/localAis.ts'

const PROBE_MS = 1500

async function probe(url: string, fetchImpl: typeof fetch): Promise<string[] | null> {
  try {
    const res = await fetchImpl(`${url}/models`, { signal: AbortSignal.timeout(PROBE_MS) })
    if (!res.ok) return null
    const body = (await res.json()) as { data?: { id?: unknown }[]; models?: { name?: unknown; model?: unknown }[] }
    if (!body || (typeof body !== 'object') || (!Array.isArray(body.data) && !Array.isArray(body.models))) return null
    const ids = (body.data ?? []).map((m) => m?.id).concat((body.models ?? []).map((m) => m?.name ?? m?.model))
    return ids.filter((x): x is string => typeof x === 'string' && x.length > 0 && x.length <= 200).slice(0, 200)
  } catch {
    return null
  }
}

/** The known local AIs that answer on this computer, each with its models. */
export async function findLocalAis(fetchImpl: typeof fetch = fetch): Promise<LocalAiFound[]> {
  const all = await Promise.all(KNOWN_LOCAL_AIS.map(async (k) => ({ k, models: await probe(k.url, fetchImpl) })))
  return all.flatMap(({ k, models }) => (models ? [{ id: k.id, name: k.name, url: k.url, models }] : []))
}

/** Where each app usually lives, by platform. Only whether the folder or file is there is looked at. */
function installPaths(env: NodeJS.ProcessEnv, platform: NodeJS.Platform, home: string): Record<string, string[]> {
  if (platform === 'win32') {
    const local = env.LOCALAPPDATA ?? join(home, 'AppData', 'Local')
    const roaming = env.APPDATA ?? join(home, 'AppData', 'Roaming')
    return {
      ollama: [join(local, 'Programs', 'Ollama', 'ollama.exe'), join(home, '.ollama')],
      lmstudio: [join(local, 'Programs', 'LM Studio'), join(local, 'LM-Studio'), join(home, '.lmstudio'), join(home, '.cache', 'lm-studio')],
      jan: [join(local, 'Programs', 'jan'), join(roaming, 'Jan'), join(home, 'jan')],
      gpt4all: [join(local, 'nomic.ai', 'GPT4All'), join(home, 'gpt4all')],
    }
  }
  if (platform === 'darwin')
    return {
      ollama: ['/Applications/Ollama.app', join(home, '.ollama')],
      lmstudio: ['/Applications/LM Studio.app', join(home, '.lmstudio')],
      jan: ['/Applications/Jan.app'],
      gpt4all: ['/Applications/gpt4all/bin/gpt4all.app', join(home, 'Library', 'Application Support', 'nomic.ai', 'GPT4All')],
    }
  return {
    ollama: ['/usr/local/bin/ollama', '/usr/bin/ollama', join(home, '.ollama')],
    lmstudio: [join(home, '.lmstudio'), join(home, '.cache', 'lm-studio')],
    jan: [join(home, '.config', 'Jan'), join(home, 'jan')],
    gpt4all: [join(home, '.local', 'share', 'nomic.ai', 'GPT4All')],
  }
}

/** The known apps that look installed (their usual folder is there). */
export function installedLocalAis(exists: (p: string) => boolean = existsSync, env: NodeJS.ProcessEnv = process.env, platform: NodeJS.Platform = process.platform, home: string = homedir()): string[] {
  return Object.entries(installPaths(env, platform, home)).flatMap(([id, paths]) => (paths.some((p) => exists(p)) ? [id] : []))
}

/** NVIDIA cards and their memory, from the driver's own tool; [] when it is not there. */
function nvidia(): Promise<PcGpu[]> {
  return new Promise((resolve) => {
    execFile('nvidia-smi', ['--query-gpu=name,memory.total', '--format=csv,noheader,nounits'], { timeout: 3000, windowsHide: true }, (err, out) => {
      if (err || typeof out !== 'string') return resolve([])
      resolve(parseNvidia(out))
    })
  })
}

/** "NVIDIA GeForce RTX 3070, 8192" a line, memory in MiB. */
export function parseNvidia(out: string): PcGpu[] {
  return out
    .split(/\r?\n/)
    .map((l) => /^\s*(.+?)\s*,\s*(\d+)\s*$/.exec(l))
    .flatMap((m) => (m ? [{ name: m[1]!.slice(0, 80), vramGb: Math.round(Number(m[2]) / 1024) }] : []))
    .slice(0, 4)
}

/** The card's name out of Chromium's renderer line ("ANGLE (NVIDIA, NVIDIA GeForce RTX 3070 Direct3D11 vs_5_0 ps_5_0, D3D11)"). */
export function gpuNameFrom(renderer: string): string | null {
  const inner = /^ANGLE \((.*)\)$/.exec(renderer.trim())?.[1] ?? renderer
  const name = (inner.split(',')[1] ?? inner.split(',')[0] ?? '').replace(/\s+(Direct3D|OpenGL|Vulkan|Metal|\(0x).*$/i, '').trim()
  return name && !/swiftshader|llvmpipe|software|basic render/i.test(name) ? name.slice(0, 80) : null
}

/** This PC: memory, processor, graphics cards (their memory when it can be told). */
export async function pcSpec(gpuInfo: () => Promise<unknown>): Promise<PcSpec> {
  let gpus = await nvidia()
  if (!gpus.length) {
    try {
      // Asked once, and not waited on for long: without it only the card's name is missing.
      const info = (await Promise.race([gpuInfo(), new Promise((r) => setTimeout(() => r(null), 4000))])) as { auxAttributes?: { glRenderer?: unknown } } | null
      const r = info?.auxAttributes?.glRenderer
      const name = typeof r === 'string' ? gpuNameFrom(r) : null
      if (name) gpus = [{ name, vramGb: null }]
    } catch {
      /* no card named */
    }
  }
  return { ramGb: Math.round(totalmem() / 2 ** 30), cpu: (cpus()[0]?.model ?? '').replace(/\s+/g, ' ').trim().slice(0, 80), gpus }
}

export async function scanLocalAis(gpuInfo: () => Promise<unknown>, fetchImpl: typeof fetch = fetch): Promise<LocalAiScan> {
  const [found, pc] = await Promise.all([findLocalAis(fetchImpl), pcSpec(gpuInfo)])
  const answering = new Set(found.map((f) => f.id))
  return { found, installed: installedLocalAis().filter((id) => !answering.has(id)), pc }
}
