import { createReadStream } from 'node:fs';
import type { IncomingMessage, ServerResponse } from 'node:http';
import { join } from 'node:path';
import { claudeAddCommand, connectMessage, mcpSettings } from './message.ts';
import type { ContentStatus } from './pack.ts';
import { autoSave, changeContentSettings, connectInfo, contentDir, contentRunIds, defaultContentDir, isSaving, getPack, listPacks, packImage, prepareContentLink, savePack } from './store.ts';

/**
 * The content agent link (src/content/):
 *  GET  /api/content                    the folder, the message to paste, every saved pack, newest first
 *  GET  /api/content/latest | /:id      one pack (JSON)
 *  GET  /api/content/:id/images/:file   one of its pictures
 *  POST /api/content/:id/save           save or refresh a run's pack now
 *  PUT  /api/content/settings           {auto?, folder?}
 * Reading is open to anything on this computer; saving and settings only from this computer. Nothing here spends money.
 */

type Handler = (ctx: { req: IncomingMessage; res: ServerResponse; params: Record<string, string>; query: URLSearchParams; body: () => Promise<unknown> }) => unknown | Promise<unknown>;
interface Deps {
  route: (method: string, path: string, handler: Handler) => void;
  httpError: (status: number, message: string) => Error;
  streaming: unknown;
}

const isLocal = (req: IncomingMessage) => ['127.0.0.1', '::1', '::ffff:127.0.0.1'].includes(req.socket.remoteAddress ?? '');

export function contentStatus(): ContentStatus {
  const info = connectInfo();
  const packs = listPacks();
  const have = new Set(packs.map((p) => p.runId));
  return {
    folder: info.folder,
    defaultFolder: defaultContentDir(),
    auto: autoSave(),
    base: info.base,
    message: connectMessage(info),
    claudeCommand: claudeAddCommand(info),
    mcpSettings: mcpSettings(info),
    packs: packs.map((p) => ({ ...p, path: join(contentDir(), p.folder) })),
    unsaved: contentRunIds().filter((id) => !have.has(id)).length,
    saving: isSaving(),
  };
}

export function registerContentRoutes({ route, httpError, streaming }: Deps): void {
  const local = (req: IncomingMessage) => {
    if (!isLocal(req)) throw httpError(403, 'Only from the computer Gauntlet runs on');
  };
  route('GET', '/api/content', () => contentStatus());
  route('GET', '/api/content/:id', ({ params }) => {
    const pack = getPack(params.id!);
    if (!pack) throw httpError(404, params.id === 'latest' ? 'No finished run with a real model yet' : 'Run not found');
    return pack;
  });
  route('GET', '/api/content/:id/images/:file', ({ res, params }) => {
    const file = packImage(params.id!, params.file!);
    if (!file) throw httpError(404, 'Picture not found');
    res.writeHead(200, { 'content-type': 'image/png', 'cache-control': 'no-cache' });
    createReadStream(file).pipe(res);
    return streaming;
  });
  route('POST', '/api/content/:id/save', async ({ req, params }) => {
    local(req);
    try {
      const p = await savePack(params.id!);
      return { ...p, path: join(contentDir(), p.folder) };
    } catch (e) {
      const m = (e as Error).message;
      throw httpError(/not found|invalid run/i.test(m) ? 404 : 500, m);
    }
  });
  route('PUT', '/api/content/settings', async ({ req, body }) => {
    local(req);
    const problem = changeContentSettings(((await body()) ?? {}) as { auto?: unknown; folder?: unknown });
    if (problem) throw httpError(400, problem);
    prepareContentLink();
    return contentStatus();
  });
}
