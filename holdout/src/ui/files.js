// The viewer's download service when the game runs as a claude.ai artifact,
// else null. Asked once; a standalone file has no window.claude at all.
let dlHost = null
export const savesHost = () => (dlHost ??= window.claude?.use ? window.claude.use('downloads').catch(() => null) : Promise.resolve(null))
