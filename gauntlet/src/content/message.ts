/**
 * The messages the owner pastes into their content assistant's chat. One sets the link up for good, one hands over a
 * single run. Written so an assistant that has never heard of Gauntlet can act on them without asking anything.
 */
import { GUIDE_FILE, INDEX_FILE, PACK_FILE, type ContentPack } from './pack.ts';

export interface ConnectInfo {
  /** The content folder. */
  folder: string;
  /** Dashboard address, e.g. "http://localhost:7777". */
  base: string;
  /** Program and argument that start Gauntlet's MCP server (stays valid when Gauntlet is updated or moved). */
  mcp: { command: string; args: string[] };
}

const quote = (s: string) => `"${s.replace(/"/g, '\\"')}"`;

/** The line for Claude Code's own command. */
export function claudeAddCommand(c: ConnectInfo): string {
  return `claude mcp add --scope user gauntlet -- ${[c.mcp.command, ...c.mcp.args].map(quote).join(' ')}`;
}

/** The settings block other apps take (Claude Desktop, Cursor and most others share this shape). */
export function mcpSettings(c: ConnectInfo): string {
  return JSON.stringify({ mcpServers: { gauntlet: { command: c.mcp.command, args: c.mcp.args } } }, null, 2);
}

export function connectMessage(c: ConnectInfo): string {
  return `Please link yourself to Gauntlet, my AI model testing app on this computer, so its results can become videos and posts here.

1. Add Gauntlet's tools. If this is Claude Code, run:
   ${claudeAddCommand(c)}
   In another app, add an MCP server called "gauntlet" that runs ${quote(c.mcp.command)} with ${c.mcp.args.map(quote).join(' ')}.
   The tools appear the next time this chat starts. They can read results and price a test. They can't spend money or see my API keys.

2. Watch this folder. Gauntlet saves a content pack there each time a run finishes:
   ${c.folder}
   Read ${GUIDE_FILE} first. ${INDEX_FILE} lists the packs, newest first. Each pack has ${PACK_FILE} (facts, title ideas, description, script) and pictures.

3. Fit it into how this project already works. Look at how posts and videos are drafted here, then bring each new pack in as a draft: title, description, script and thumbnail. Keep track of which packs you have used.

Rules:
- Show me every draft. Never post anything yourself.
- Use only facts and numbers from the pack, and pass on its cautions.
- Skip any pack where "ready" is false or "demo" is true, and tell me why.

When you're done, tell me in plain words what you set up and which packs are waiting.`;
}

export function runMessage(p: Pick<ContentPack, 'name' | 'headline' | 'ready' | 'problems'>, folder: string): string {
  return `Make a draft from my Gauntlet run "${p.name}".

Everything is in this folder:
${folder}

Read ${PACK_FILE} there. It has the results, the best moments, title ideas, a description, a script and the pictures' file names.
Result: ${p.headline}.${p.ready ? '' : `\nIt isn't ready to post yet: ${p.problems.join(' ')} Tell me what is missing instead of drafting.`}

Use only facts and numbers from the pack, include its cautions, and show me the draft before anything is posted.`;
}

/** START-HERE.md in the content folder: how to use it, for a person or an assistant that finds it. */
export function folderGuide(c: ConnectInfo): string {
  return `# Gauntlet content packs

Gauntlet tests AI models. Each time a run finishes it saves a folder here with everything needed to make a video or a post about it.

## What is here

- \`${INDEX_FILE}\`: every pack, newest first. Start with this.
- One folder per run:
  - \`${PACK_FILE}\`: the facts for software. Written last, so once it exists the pack is complete.
  - \`post.md\`: the same thing to read.
  - \`script.md\`: a draft script.
  - \`images\`: thumbnails (1280 × 720) and vertical cards (1080 × 1920).

## How to use a pack

1. Only use packs where \`ready\` is true and \`demo\` is false. \`problems\` says what is wrong with the others.
2. Take facts and numbers only from the pack. Any number not in \`allowedNumbers\` must come out.
3. Pass on every line in \`cautions\`.
4. Show the owner every draft before it is posted. Never post on your own.
5. Remember which \`runId\`s you have used. Don't change or delete files here: Gauntlet rewrites them.

## Two other ways in

- Tools (MCP): ${[c.mcp.command, ...c.mcp.args].map(quote).join(' ')}
- Web address, while Gauntlet is open: ${c.base}/api/content (the list) and ${c.base}/api/content/latest (the newest pack)

None of these can spend money or show an API key.
`;
}
