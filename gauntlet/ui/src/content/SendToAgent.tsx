/** Studio's "Copy for my content agent": saves this run's pack, then copies the message that hands it over. */
import { useState } from 'react';
import { api } from '../api.ts';
import { useToast } from '../context.tsx';
import { copyText } from '../hooks.ts';
import { SimpleIcon } from '../simple/icons.tsx';
import { runMessage } from '../../../src/content/message.ts';

export function SendToAgent({ runId }: { runId: string }) {
  const toast = useToast();
  const [busy, setBusy] = useState(false);
  const send = async () => {
    setBusy(true);
    try {
      const p = await api.contentSave(runId);
      if (await copyText(runMessage(p, p.path))) toast.success('Paste it into your content agent’s chat.', p.ready ? 'Copied' : 'Copied, but this run isn’t ready to post');
      else toast.error(new Error('Your browser blocked copying.'), 'Saved, but not copied');
    } catch (e) {
      toast.error(e, 'Could not save this run');
    } finally {
      setBusy(false);
    }
  };
  return (
    <button type="button" className="btn no-broadcast" onClick={() => void send()} disabled={busy} title="Saves this run’s facts, script and pictures, and copies a message for the chat that writes your posts">
      <SimpleIcon.Agent /> {busy ? 'Saving…' : 'Copy for my content agent'}
    </button>
  );
}
