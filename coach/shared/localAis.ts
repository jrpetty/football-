// Local AIs on this PC: the apps the player may already have (looked for at their usual addresses on this
// computer only), which of a server's models suits which job (judged by name), and which models would fit this
// PC's memory. Pure: the looking itself is in electron/cloud/discover.ts.

/** A local AI app and the address it serves at when it is left on its usual port. */
export interface KnownLocalAi {
  readonly id: string
  readonly name: string
  readonly url: string
  /** How to get it answering when it is installed but silent. */
  readonly start: string
}

export const KNOWN_LOCAL_AIS: readonly KnownLocalAi[] = [
  { id: 'ollama', name: 'Ollama', url: 'http://127.0.0.1:11434/v1', start: 'Open Ollama (it sits in the tray), or run "ollama serve".' },
  { id: 'lmstudio', name: 'LM Studio', url: 'http://127.0.0.1:1234/v1', start: 'In LM Studio open the Developer tab, load a model and start the local server.' },
  { id: 'jan', name: 'Jan', url: 'http://127.0.0.1:1337/v1', start: 'In Jan open Settings, Local API Server, and start the server.' },
  { id: 'gpt4all', name: 'GPT4All', url: 'http://127.0.0.1:4891/v1', start: 'In GPT4All open Settings and turn on "Enable Local API Server".' },
  { id: 'koboldcpp', name: 'KoboldCpp', url: 'http://127.0.0.1:5001/v1', start: 'Start KoboldCpp with a model loaded.' },
  { id: 'textgen', name: 'Text Generation WebUI', url: 'http://127.0.0.1:5000/v1', start: 'Start it with the --api flag.' },
  { id: 'llamacpp', name: 'llama.cpp or LocalAI', url: 'http://127.0.0.1:8080/v1', start: 'Start llama-server (or LocalAI) with a model.' },
  { id: 'vllm', name: 'vLLM', url: 'http://127.0.0.1:8000/v1', start: 'Start vLLM with a model.' },
]

export interface LocalAiFound {
  readonly id: string
  readonly name: string
  readonly url: string
  readonly models: readonly string[]
}

export interface PcGpu {
  readonly name: string
  /** Its own memory in GB, when the PC could say; null otherwise. */
  readonly vramGb: number | null
}

export interface PcSpec {
  readonly ramGb: number
  readonly cpu: string
  readonly gpus: readonly PcGpu[]
}

export interface LocalAiScan {
  /** The local AIs that answered, with their models. */
  readonly found: readonly LocalAiFound[]
  /** Apps that look installed on this PC but did not answer (ids from KNOWN_LOCAL_AIS). */
  readonly installed: readonly string[]
  readonly pc: PcSpec
}

const NOT_CHAT = /embed|bge-|nomic|minilm|rerank|whisper|tts|stable-diffusion|sdxl|flux/i
const VISION = /vision|llava|moondream|minicpm-?v|pixtral|internvl|smolvlm|bakllava|cogvlm|qwen[\d.]*-?vl|[-_.]vl[-_.:\d]|[-_]vl$|gemma-?3n?(?![:\-_]?(1b|270m))|mistral-small-?3\.[12]|llama-?4|qwen3[-_.]?vl|glm-?4v|phi-?[34](\.5)?-?(vision|multimodal)/i
const TOOLS = /qwen|llama-?3\.[123]|llama-?4|mistral|hermes|command-r|firefunction|granite|gpt-oss|phi-?4|deepseek|glm|devstral|magistral|nemo/i

/** Whether a model takes pictures, judged by its name (a guess: the player can pick another). */
export function looksVision(model: string): boolean {
  return !NOT_CHAT.test(model) && VISION.test(model)
}

/** The billions of parameters a model's name gives ("qwen2.5:14b" is 14), or 0. */
function sizeOf(model: string): number {
  const m = /(?:^|[^a-z0-9.])(\d+(?:\.\d+)?)\s*b(?![a-z])/i.exec(model)
  return m ? Number(m[1]) : 0
}

/**
 * From a server's models: one to answer (and run the Companion), one to read the screen. By name only, so it is a
 * suggestion. The bigger of two is taken; a model that uses tools is liked for answers; a vision model can do both.
 */
export function pickModels(models: readonly string[]): { readonly answers: string | null; readonly vision: string | null } {
  const chat = models.filter((m) => !NOT_CHAT.test(m))
  const bySize = (a: string, z: string) => sizeOf(z) - sizeOf(a)
  const vision = chat.filter(looksVision).sort(bySize)[0] ?? null
  const answers = chat.filter((m) => TOOLS.test(m) && !/vision/i.test(m)).sort(bySize)[0] ?? chat.filter((m) => !looksVision(m)).sort(bySize)[0] ?? vision ?? chat[0] ?? null
  return { answers, vision }
}

/** A model that can be run at home, by its Ollama name (LM Studio and Jan list the same models under their own names). */
export interface ModelIdea {
  readonly tag: string
  readonly name: string
  /** About how much memory it takes loaded, in GB (the download is a little smaller). */
  readonly needGb: number
  readonly vision: boolean
  readonly tools: boolean
}

// Sizes are for the usual 4-bit builds, rounded up, with room for a few thousand words of context.
export const MODEL_IDEAS: readonly ModelIdea[] = [
  { tag: 'moondream', name: 'Moondream 2', needGb: 3, vision: true, tools: false },
  { tag: 'llama3.2:3b', name: 'Llama 3.2 3B', needGb: 4, vision: false, tools: true },
  { tag: 'gemma3:4b', name: 'Gemma 3 4B', needGb: 5, vision: true, tools: false },
  { tag: 'qwen2.5:7b', name: 'Qwen 2.5 7B', needGb: 6, vision: false, tools: true },
  { tag: 'qwen2.5vl:7b', name: 'Qwen 2.5 VL 7B', needGb: 8, vision: true, tools: false },
  { tag: 'gemma3:12b', name: 'Gemma 3 12B', needGb: 11, vision: true, tools: false },
  { tag: 'qwen2.5:14b', name: 'Qwen 2.5 14B', needGb: 11, vision: false, tools: true },
  { tag: 'mistral-small3.1:24b', name: 'Mistral Small 3.1 24B', needGb: 18, vision: true, tools: true },
  { tag: 'gemma3:27b', name: 'Gemma 3 27B', needGb: 20, vision: true, tools: false },
  { tag: 'qwen2.5:32b', name: 'Qwen 2.5 32B', needGb: 22, vision: false, tools: true },
]

export interface PcFit {
  /** The memory a model may take, in GB. */
  readonly budgetGb: number
  /** Where it would run: the graphics card (fast) or the PC's own memory (slow). */
  readonly on: 'gpu' | 'ram'
  readonly answers: ModelIdea | null
  readonly vision: ModelIdea | null
  /** Every idea, with whether it fits. */
  readonly ideas: readonly (ModelIdea & { readonly fits: boolean })[]
  readonly line: string
}

/**
 * What would fit this PC. With a graphics card whose memory is known (or given by the player), a model has to fit
 * in it to be quick; without one it runs in the PC's memory, slowly, and half of that is left for the game.
 */
export function fitFor(pc: PcSpec, vramGb?: number | null): PcFit {
  const card = vramGb ?? Math.max(0, ...pc.gpus.map((g) => g.vramGb ?? 0))
  const on = card >= 3 ? 'gpu' : 'ram'
  // A game running beside it needs its share: a couple of GB of the card, or half the PC's memory.
  const budgetGb = on === 'gpu' ? Math.max(0, card - 2) : Math.floor(pc.ramGb / 2)
  const fits = (m: ModelIdea) => m.needGb <= budgetGb
  const best = (list: readonly ModelIdea[]) => [...list].filter(fits).sort((a, z) => z.needGb - a.needGb)[0] ?? null
  const answers = best(MODEL_IDEAS.filter((m) => m.tools))
  const vision = best(MODEL_IDEAS.filter((m) => m.vision))
  const where = on === 'gpu' ? `a graphics card with ${card} GB, of which about ${budgetGb} GB is free beside a game` : `no graphics card memory known, so models would run in the PC's ${pc.ramGb} GB of memory (slow: a screen reading can take many seconds)`
  const line = !answers && !vision ? `This PC has ${where}. That is too little for the models listed; Claude or ChatGPT would suit it better.` : `This PC has ${where}.`
  return { budgetGb, on, answers, vision, ideas: MODEL_IDEAS.map((m) => ({ ...m, fits: fits(m) })), line }
}
