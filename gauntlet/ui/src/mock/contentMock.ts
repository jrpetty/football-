/** Demo mode for the content agent link: the real pack builder and messages, on the demo's made-up runs. */
import { connectMessage, claudeAddCommand, mcpSettings, type ConnectInfo } from '../../../src/content/message.ts';
import { buildPack, packFolderName, type ContentPack, type ContentStatus, type PackSummary } from '../../../src/content/pack.ts';
import { DEFAULT_CURRENCY } from '../../../src/core/currency.ts';
import type { StudioInput, StudioPayload } from '../types.ts';

const DEFAULT_FOLDER = 'C:\\Users\\you\\AppData\\Roaming\\Gauntlet\\content';
let auto = true;
let folder = DEFAULT_FOLDER;

const info = (): ConnectInfo => ({
  folder,
  base: 'http://localhost:7777',
  mcp: { command: 'C:\\Program Files\\nodejs\\node.exe', args: ['C:\\Users\\you\\AppData\\Roaming\\Gauntlet\\connect.mjs'] },
});

export const mockPack = (input: StudioInput, payload: StudioPayload): ContentPack => buildPack(input, payload, { base: 'http://localhost:7777', currency: DEFAULT_CURRENCY, demo: true });

export function mockSaved(p: ContentPack): PackSummary & { path: string } {
  const name = packFolderName(p);
  return { runId: p.runId, name: p.name, finishedAt: p.finishedAt, ready: p.ready, problems: p.problems, headline: p.headline, folder: name, savedAt: p.finishedAt ?? '', images: 13, path: `${folder}\\${name}` };
}

export function mockContentStatus(packs: ContentPack[]): ContentStatus {
  const c = info();
  return { folder, defaultFolder: DEFAULT_FOLDER, auto, base: c.base, message: connectMessage(c), claudeCommand: claudeAddCommand(c), mcpSettings: mcpSettings(c), packs: packs.map(mockSaved), unsaved: 0, saving: false };
}

export function mockContentSettings(patch: { auto?: boolean; folder?: string }, packs: ContentPack[]): ContentStatus {
  if (patch.auto !== undefined) auto = patch.auto;
  if (patch.folder !== undefined) folder = patch.folder.trim() || DEFAULT_FOLDER;
  return mockContentStatus(packs);
}
