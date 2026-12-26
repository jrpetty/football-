#!/usr/bin/env node
/**
 * Starts Gauntlet's tools for an AI assistant (src/content/mcp.ts), one JSON message per line on stdin and stdout.
 * Reached through the launcher in the user folder (connect.mjs), so the link survives updating or moving Gauntlet.
 * The owner's .env is never loaded here, and no tool calls a model.
 */
// Only protocol messages may go to stdout; everything else Gauntlet prints goes to stderr.
console.log = console.error;
console.info = console.error;

const { createInterface } = await import('node:readline');
const { handleMcp } = await import('./content/mcp.ts');
const { closeBrowser } = await import('./scoring/browser.ts');

const send = (msg: object) => process.stdout.write(`${JSON.stringify(msg)}\n`);
const busy = new Set<Promise<void>>();
const lines = createInterface({ input: process.stdin, terminal: false });
lines.on('line', (line) => {
  if (!line.trim()) return;
  const job: Promise<void> = (async (): Promise<void> => {
    let msg: unknown;
    try {
      msg = JSON.parse(line);
    } catch {
      send({ jsonrpc: '2.0', id: null, error: { code: -32700, message: 'Parse error' } });
      return;
    }
    const reply = await handleMcp(msg);
    if (reply) send(reply);
  })().catch((e: unknown) => console.error('[gauntlet]', e)).finally(() => void busy.delete(job));
  busy.add(job);
});
lines.on('close', () => {
  void Promise.allSettled([...busy])
    .then(() => closeBrowser())
    .finally(() => process.exit(0));
});

export {};
