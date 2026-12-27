// How much of the player's Claude plan is used (the 5-hour and weekly limits), from Claude Code on this computer.
// Claude Code can run a "status line" command of the user's and hands it, among other things, these two percentages
// (code.claude.com/docs/en/statusline). On the player's click this puts in a small script of ours that keeps only
// those numbers, in a file in the app's data folder. The app never reads a Claude login, asks no Claude server for
// anything, and never touches a status line that is already set. What it wrote can be taken out again with a click.

import { copyFile, mkdir, readFile, realpath, rename, rm, stat, writeFile } from 'node:fs/promises'
import { homedir } from 'node:os'
import { join } from 'node:path'

export interface PlanWindow {
  /** Percent of the limit used, 0 to 100. */
  readonly used: number
  /** When it starts again (ms). */
  readonly resetsAt: number | null
}

export interface PlanUsage {
  readonly fiveHour: PlanWindow | null
  readonly week: PlanWindow | null
  /** When Claude Code last gave the numbers (ms). */
  readonly at: number
}

export interface ClaudeUsageStatus {
  readonly connected: boolean
  /** Whether Claude Code's settings folder is on this computer. */
  readonly installed: boolean
  readonly usage: PlanUsage | null
  /** Why it could not be connected; with the lines to add by hand when a status line of the player's is there. */
  readonly error: string | null
  readonly byHand: string | null
}

const pct = (v: unknown) => (typeof v === 'number' && Number.isFinite(v) && v >= 0 && v <= 1000 ? Math.min(100, v) : null)
const secs = (v: unknown) => (typeof v === 'number' && Number.isFinite(v) && v > 1_500_000_000 && v < 5_000_000_000 ? v * 1000 : null)

/** The kept numbers, checked: a window whose reset time has passed is over, so its number is gone. */
export function readPlanUsage(raw: unknown, now: number): PlanUsage | null {
  const r = raw as { at?: unknown; five_hour?: unknown; seven_day?: unknown } | null
  const at = secs(r?.at)
  if (!r || at === null || at > now + 86_400_000) return null
  const win = (w: unknown): PlanWindow | null => {
    const o = w as { used_percentage?: unknown; resets_at?: unknown } | null
    const used = pct(o?.used_percentage)
    const resetsAt = secs(o?.resets_at)
    return used === null || (resetsAt !== null && resetsAt <= now) ? null : { used, resetsAt }
  }
  const u = { fiveHour: win(r.five_hour), week: win(r.seven_day), at }
  return u.fiveHour || u.week ? u : null
}

/** Keeps the two limits from what Claude Code hands over, and shows them on its status line. Node, for macOS and Linux. */
export const NODE_SCRIPT = `// Made by Sightline Coach: keeps your Claude plan's 5-hour and weekly percentages, nothing else.
const fs = require('node:fs')
let s = ''
process.stdin.on('data', (d) => (s += d)).on('end', () => {
  let r
  try {
    r = JSON.parse(s).rate_limits
  } catch {}
  const pick = (w) => (w && typeof w.used_percentage === 'number' ? { used_percentage: w.used_percentage, resets_at: w.resets_at } : null)
  const five_hour = pick(r && r.five_hour)
  const seven_day = pick(r && r.seven_day)
  if (!five_hour && !seven_day) return
  const file = __dirname + '/plan-usage.json'
  const tmp = file + '.' + process.pid + '.tmp'
  try {
    fs.writeFileSync(tmp, JSON.stringify({ at: Math.floor(Date.now() / 1000), five_hour, seven_day }))
    fs.renameSync(tmp, file)
  } catch {}
  console.log([five_hour && '5 h ' + Math.round(five_hour.used_percentage) + '%', seven_day && 'week ' + Math.round(seven_day.used_percentage) + '%'].filter(Boolean).join(' · '))
})
`

/** The same for Windows PowerShell 5.1 (on every Windows PC). */
export const PS_SCRIPT = `# Made by Sightline Coach: keeps your Claude plan's 5-hour and weekly percentages, nothing else.
$ErrorActionPreference = 'Stop'
try {
  $r = ([Console]::In.ReadToEnd() | ConvertFrom-Json).rate_limits
  function Pick($w) {
    if ($null -eq $w -or $null -eq $w.used_percentage) { return $null }
    return @{ used_percentage = [double]$w.used_percentage; resets_at = $w.resets_at }
  }
  $five = Pick $r.five_hour
  $week = Pick $r.seven_day
  if ($null -ne $five -or $null -ne $week) {
    $at = [int64](([DateTime]::UtcNow - [DateTime]'1970-01-01').TotalSeconds)
    $json = @{ at = $at; five_hour = $five; seven_day = $week } | ConvertTo-Json -Compress -Depth 4
    $file = Join-Path $PSScriptRoot 'plan-usage.json'
    $tmp = "$file.$PID.tmp"
    [IO.File]::WriteAllText($tmp, $json)
    Move-Item -LiteralPath $tmp -Destination $file -Force
    $show = @()
    if ($null -ne $five) { $show += "5 h $([math]::Round($five.used_percentage))%" }
    if ($null -ne $week) { $show += "week $([math]::Round($week.used_percentage))%" }
    Write-Output ($show -join ' - ')
  }
} catch { }
exit 0
`

export class ClaudeUsage {
  private readonly dir: string
  private readonly home: string
  private readonly platform: NodeJS.Platform
  private readonly exe: string

  /** `dir`: the app's data folder for this; `exe`: the program that can run the Node script (the app itself). */
  constructor(dir: string, exe: string = process.execPath, home: string = process.env.CLAUDE_CONFIG_DIR || join(homedir(), '.claude'), platform: NodeJS.Platform = process.platform) {
    this.dir = dir
    this.exe = exe
    this.home = home
    this.platform = platform
  }

  private get settingsFile(): string {
    return join(this.home, 'settings.json')
  }

  /** The command for Claude Code's settings (forward slashes: its shell on Windows may be Git Bash). Null for a path that cannot be quoted safely. */
  command(): string | null {
    const slash = (p: string) => p.replace(/\\/g, '/')
    const script = this.platform === 'win32' ? slash(join(this.dir, 'claude-plan-usage.ps1')) : join(this.dir, 'claude-plan-usage.cjs')
    if (/["$`\\%\r\n]/.test(script) || /["$`\r\n]/.test(this.exe)) return null
    return this.platform === 'win32' ? `powershell -NoProfile -ExecutionPolicy RemoteSigned -File "${script}"` : `ELECTRON_RUN_AS_NODE=1 "${this.exe}" "${script}"`
  }

  private async settings(): Promise<{ readonly ok: true; readonly value: Record<string, unknown>; readonly there: boolean } | { readonly ok: false }> {
    const text = await readFile(this.settingsFile, 'utf8').catch((e: NodeJS.ErrnoException) => (e.code === 'ENOENT' ? null : undefined))
    if (text === undefined) return { ok: false }
    if (text === null || !text.trim()) return { ok: true, value: {}, there: false }
    try {
      const v = JSON.parse(text.replace(/^\ufeff/, '')) as unknown
      return v && typeof v === 'object' && !Array.isArray(v) ? { ok: true, value: v as Record<string, unknown>, there: true } : { ok: false }
    } catch {
      return { ok: false }
    }
  }

  private ours(v: unknown): boolean {
    const c = (v as { command?: unknown } | null | undefined)?.command
    return typeof c === 'string' && c.includes('claude-plan-usage.')
  }

  private async write(value: Record<string, unknown>): Promise<void> {
    // The file itself, when settings.json is a link to it, with who may read it kept as it was.
    const file = await realpath(this.settingsFile).catch(() => this.settingsFile)
    const mode = await stat(file).then((x) => x.mode & 0o777).catch(() => 0o600)
    const tmp = `${file}.sightline.tmp`
    await writeFile(tmp, `${JSON.stringify(value, null, 2)}\n`, { encoding: 'utf8', mode })
    await rename(tmp, file)
  }

  async status(error: string | null = null, byHand: string | null = null): Promise<ClaudeUsageStatus> {
    const s = await this.settings()
    const connected = s.ok && this.ours(s.value.statusLine)
    const raw = connected ? await readFile(join(this.dir, 'plan-usage.json'), 'utf8').then((t) => JSON.parse(t) as unknown).catch(() => null) : null
    return { connected, installed: await stat(this.home).then((x) => x.isDirectory()).catch(() => false), usage: readPlanUsage(raw, Date.now()), error, byHand }
  }

  /** The player pressed Connect: our script in the app's folder, its line in Claude Code's settings (a copy of them kept first). */
  async connect(): Promise<ClaudeUsageStatus> {
    if (!(await stat(this.home).then((x) => x.isDirectory()).catch(() => false))) return this.status('Claude Code is not set up on this computer. Install it and sign in with your Claude account, then press Connect again.')
    const command = this.command()
    if (!command) return this.status('The app’s folder has a character in its name that cannot be used here.')
    const s = await this.settings()
    if (!s.ok) return this.status('Claude Code’s settings file could not be read, so it was left as it is.')
    const line = { type: 'command', command }
    if (s.value.statusLine !== undefined && !this.ours(s.value.statusLine)) return this.status('Claude Code already has a status line of yours, so it was left as it is. To use this one instead, put this in its settings.json:', `"statusLine": ${JSON.stringify(line)}`)
    try {
      await mkdir(this.dir, { recursive: true })
      if (this.platform === 'win32') await writeFile(join(this.dir, 'claude-plan-usage.ps1'), PS_SCRIPT.replace(/\n/g, '\r\n'), 'ascii')
      else await writeFile(join(this.dir, 'claude-plan-usage.cjs'), NODE_SCRIPT, 'utf8')
      if (s.there && s.value.statusLine === undefined) await copyFile(this.settingsFile, `${this.settingsFile}.before-sightline`)
      await this.write({ ...s.value, statusLine: line })
    } catch {
      return this.status('It could not be saved, so nothing was changed in Claude Code.')
    }
    return this.status()
  }

  /** Take our line out of Claude Code's settings and forget the numbers. */
  async disconnect(): Promise<ClaudeUsageStatus> {
    const s = await this.settings()
    if (s.ok && this.ours(s.value.statusLine)) {
      const { statusLine: _s, ...rest } = s.value
      try {
        await this.write(rest)
      } catch {
        return this.status('Claude Code’s settings could not be changed.')
      }
    }
    for (const f of ['plan-usage.json', 'claude-plan-usage.ps1', 'claude-plan-usage.cjs']) await rm(join(this.dir, f), { force: true }).catch(() => undefined)
    return this.status()
  }
}
