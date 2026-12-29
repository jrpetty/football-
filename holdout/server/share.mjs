// What a link to the game looks like in a chat: the title, words and picture
// on the page itself, and small pages of their own for an invite (/j/CODE)
// and a week's leaderboard (/w/WEEK). Those two hand a player straight on to
// the game; a chat app reading them sees what the link leads to.
export const esc = (t) => String(t ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c])
const TITLE = 'Holdout: build a camp, survive the city'
const DESC = 'A zombie survival camp builder that runs in your browser. Scavenge by day, automate your camp with belts, hold the wall at night, alone or with friends. Free, nothing to install.'
const CARD = { width: 1200, height: 630 }

// Putting the game on a phone's home screen: it opens without the browser.
export const MANIFEST = JSON.stringify({
  name: 'Holdout',
  short_name: 'Holdout',
  description: DESC,
  id: '/',
  start_url: '/',
  scope: '/',
  display: 'fullscreen',
  display_override: ['fullscreen', 'standalone'],
  orientation: 'any',
  background_color: '#0f110e',
  theme_color: '#121411',
  categories: ['games'],
  icons: [
    { src: '/icons/icon-192.png', sizes: '192x192', type: 'image/png' },
    { src: '/icons/icon-512.png', sizes: '512x512', type: 'image/png' },
    { src: '/icons/icon-mask.png', sizes: '512x512', type: 'image/png', purpose: 'maskable' },
  ],
})
export const appTags = () =>
  [
    '<link rel="manifest" href="/manifest.webmanifest">',
    '<link rel="apple-touch-icon" href="/icons/apple-touch-icon.png">',
    '<meta name="mobile-web-app-capable" content="yes">',
    '<meta name="apple-mobile-web-app-capable" content="yes">',
    '<meta name="apple-mobile-web-app-title" content="Holdout">',
    '<meta name="apple-mobile-web-app-status-bar-style" content="black-translucent">',
  ].join('\n')

// Where this server lives, for links that have to be whole.
export function siteOf(req) {
  if (process.env.PUBLIC_URL) return process.env.PUBLIC_URL.replace(/\/+$/, '')
  if (process.env.FLY_APP_NAME) return `https://${process.env.FLY_APP_NAME}.fly.dev`
  const host = String(req?.headers.host || '')
  return /^[a-z0-9.:[\]-]+$/i.test(host) ? `http://${host}` : ''
}
export function tags(site, { title = TITLE, desc = DESC, path = '/' } = {}) {
  const p = (k, v) => `<meta property="${k}" content="${esc(v)}">`
  const n = (k, v) => `<meta name="${k}" content="${esc(v)}">`
  return [
    n('description', desc),
    p('og:type', 'website'),
    p('og:site_name', 'Holdout'),
    p('og:title', title),
    p('og:description', desc),
    p('og:url', site + path),
    p('og:image', `${site}/og.jpg`),
    p('og:image:width', CARD.width),
    p('og:image:height', CARD.height),
    p('og:image:alt', 'A lit camp behind a palisade wall in the woods at night'),
    n('twitter:card', 'summary_large_image'),
  ].join('\n')
}
// A page that is nothing but its preview and the way on. `to` is one of our
// own addresses.
export function landing(site, { title = TITLE, desc = DESC, path = '/', to = '/index.html', button = 'Play Holdout' } = {}) {
  return `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${esc(title)}</title>
${tags(site, { title, desc, path })}
<style>
html { color-scheme: dark; background: #121411; color: #ece6d8; font: 17px/1.5 system-ui, sans-serif; }
body { margin: 0; min-height: 100vh; display: grid; place-content: center; padding: 24px; box-sizing: border-box; max-width: 34em; margin-inline: auto; }
h1 { font-size: 28px; line-height: 1.15; margin: 0 0 8px; } p { margin: 0 0 20px; color: #b9b3a4; }
a { justify-self: start; background: #eaa53c; color: #1c1408; padding: 12px 20px; border-radius: 8px; font-weight: 700; text-decoration: none; }
</style>
${to === '/index.html' ? '' : `<script>location.replace(${JSON.stringify(to)})</script>`}
</head>
<body><h1>${esc(title)}</h1><p>${esc(desc)}</p><a href="${esc(to)}">${esc(button)}</a></body>
</html>
`
}
// Programs that only want the preview: they get the small page, not 4 MB.
export const isPreview = (req) => /(?<!cu)bot\b|crawler|spider|facebookexternalhit|whatsapp|slackbot|discordbot|telegrambot|linkedinbot|embedly|pinterest|skypeuripreview|iframely/i.test(String(req.headers['user-agent'] || ''))
