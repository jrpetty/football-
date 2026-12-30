// The page a phone or tablet opens for the second screen (electron/secondScreen.ts): pair with the code
// shown on the PC, then the map the Map tab shows, with the pins, where you are, what is drawn and the
// raid timer, asked for once a second. Built with DOM methods only (nothing from the PC is read as
// markup), from this PC only (the page's rules allow nothing else), and read only.

export const SCREEN_HTML = `<!doctype html>
<html lang="en-GB">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="referrer" content="no-referrer">
<meta name="color-scheme" content="dark">
<title>Sightline map</title>
<link rel="stylesheet" href="/screen.css">
</head>
<body>
<main>
<section id="pair" hidden>
<h1>Sightline Coach map</h1>
<p>Enter the six-digit code the PC shows (Map, then Setup, then Phone or tablet).</p>
<form id="pair-form">
<input id="code" inputmode="numeric" autocomplete="one-time-code" maxlength="7" aria-label="Code from the PC" placeholder="123 456">
<button type="submit">Pair</button>
</form>
<p id="err" role="alert"></p>
</section>
<section id="map" hidden>
<header><h1 id="name"></h1><span id="timer"></span></header>
<p id="title"></p>
<div id="frame"><img id="pic" alt=""><svg id="over" xmlns="http://www.w3.org/2000/svg" preserveAspectRatio="none" aria-hidden="true"></svg></div>
<p id="status" role="status"></p>
<p class="hint">Tap the map to hide or show the names. Read only: nothing here changes anything on the PC.</p>
</section>
</main>
<script src="/screen.js"></script>
</body>
</html>
`

export const SCREEN_CSS = `
:root { color-scheme: dark; }
* { box-sizing: border-box; }
body { margin: 0; background: #0b0d10; color: #e6e8eb; font: 16px/1.4 system-ui, -apple-system, "Segoe UI", Roboto, sans-serif; }
main { max-width: 1100px; margin: 0 auto; padding: 12px 12px 24px; }
h1 { font-size: 20px; margin: 0; }
header { display: flex; justify-content: space-between; align-items: baseline; gap: 12px; }
#timer { font-size: 26px; font-weight: 700; font-variant-numeric: tabular-nums; color: #f2b84b; }
#title { margin: 4px 0 8px; color: #aab1ba; min-height: 1.4em; }
#frame { position: relative; width: 100%; background: #14181d; border-radius: 10px; overflow: hidden; }
#pic { display: block; width: 100%; height: 100%; object-fit: fill; }
#over { position: absolute; inset: 0; width: 100%; height: 100%; }
#pair form { display: flex; gap: 8px; margin-top: 12px; }
#code { flex: 1; min-width: 0; font-size: 28px; letter-spacing: 4px; padding: 10px 12px; border-radius: 10px; border: 1px solid #3a414a; background: #14181d; color: #e6e8eb; }
button { font-size: 18px; padding: 10px 18px; border-radius: 10px; border: 0; background: #5ad1b8; color: #0b0d10; font-weight: 600; }
#err { color: #ff8a80; min-height: 1.4em; }
#status { color: #f2b84b; min-height: 1.4em; }
.hint { color: #7d858f; font-size: 13px; }
.lbl { font: 600 26px system-ui, sans-serif; fill: #fff; stroke: #000; stroke-width: 5px; paint-order: stroke; }
.glyph { font: 700 22px system-ui, sans-serif; text-anchor: middle; dominant-baseline: central; }
.p-run { fill: none; stroke: #4fd1e0; stroke-width: 7; stroke-linejoin: round; stroke-linecap: round; }
.p-extract { fill: none; stroke: #5ee08a; stroke-width: 7; stroke-dasharray: 18 12; stroke-linecap: round; }
.p-alt { fill: none; stroke: #c9d1d9; stroke-width: 5; stroke-dasharray: 6 10; }
.spot { fill: #f2c94c; stroke: #000; stroke-width: 4; }
.me { fill: #5ad1b8; stroke: #fff; stroke-width: 6; }
`

export const SCREEN_JS = `"use strict";
(function () {
  var NS = "http://www.w3.org/2000/svg";
  var $ = function (id) { return document.getElementById(id); };
  var token = null;
  try { token = localStorage.getItem("sl-screen"); } catch (e) {}
  var picKey = "", picUrl = "", labels = true, last = null, timer = null;

  function store(t) { try { if (t) localStorage.setItem("sl-screen", t); else localStorage.removeItem("sl-screen"); } catch (e) {} }
  function showPair(msg) { $("pair").hidden = false; $("map").hidden = true; $("err").textContent = msg || ""; $("code").focus(); }
  function showMap() { $("pair").hidden = true; $("map").hidden = false; }
  function mmss(ms) { var s = Math.round(ms / 1000), m = Math.floor(s / 60); s = s % 60; return m + ":" + (s < 10 ? "0" : "") + s; }
  function el(name, attrs, text) {
    var n = document.createElementNS(NS, name);
    for (var k in attrs) n.setAttribute(k, String(attrs[k]));
    if (text != null) n.textContent = text;
    return n;
  }

  $("pair-form").addEventListener("submit", function (e) {
    e.preventDefault();
    var code = $("code").value.replace(/\\D/g, "");
    fetch("/pair", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ code: code }) })
      .then(function (r) { return r.json().then(function (j) { return { ok: r.ok, j: j }; }, function () { return { ok: false, j: {} }; }); })
      .then(function (x) {
        if (!x.ok || !x.j.token) return showPair(x.j.error || "That did not work.");
        token = x.j.token; store(token); $("code").value = ""; showMap(); tick();
      }, function () { showPair("The PC did not answer."); });
  });
  $("frame").addEventListener("click", function () { labels = !labels; if (last) draw(last); });

  function later() { clearTimeout(timer); timer = setTimeout(tick, 1000); }
  function tick() {
    if (!token) return showPair("");
    fetch("/api/view", { headers: { authorization: "Bearer " + token }, cache: "no-store" }).then(function (r) {
      if (r.status === 401) { token = null; store(null); return showPair("Pair again: the PC stopped sharing, or forgot this device."); }
      return r.json().then(function (v) { showMap(); $("status").textContent = ""; last = v; draw(v); later(); });
    }, function () { $("status").textContent = "The PC is not answering (sharing stopped, or it is asleep). Trying again."; later(); });
  }

  function picture(v) {
    var key = v && v.picture ? v.map + ":" + v.picture : "";
    if (key === picKey) return;
    picKey = key;
    if (picUrl) { URL.revokeObjectURL(picUrl); picUrl = ""; }
    $("pic").removeAttribute("src");
    if (!key) return;
    fetch("/api/picture?map=" + encodeURIComponent(v.map), { headers: { authorization: "Bearer " + token } }).then(function (r) {
      if (!r.ok || picKey !== key) return;
      return r.blob().then(function (b) { picUrl = URL.createObjectURL(b); $("pic").src = picUrl; });
    }, function () {});
  }

  function draw(v) {
    var svg = $("over");
    while (svg.firstChild) svg.removeChild(svg.firstChild);
    if (!v) { $("name").textContent = "Nothing to show yet: open the Map tab on the PC."; $("timer").textContent = ""; $("title").textContent = ""; picture(null); return; }
    $("name").textContent = v.name;
    $("timer").textContent = v.raidLeftMs == null ? "" : mmss(v.raidLeftMs) + " left";
    $("title").textContent = [v.title, v.caption].filter(Boolean).join(" · ") || (v.picture ? "" : "No map picture for this map on the PC: what is drawn shows on a plain background.");
    picture(v);
    var W = 1000, H = Math.max(200, Math.round(1000 * (v.aspect || 1)));
    svg.setAttribute("viewBox", "0 0 " + W + " " + H);
    $("frame").style.aspectRatio = W + " / " + H;
    var X = function (p) { return (p[0] !== undefined ? p[0] : p.x) * W; }, Y = function (p) { return (p[1] !== undefined ? p[1] : p.y) * H; };
    (v.paths || []).forEach(function (p) {
      svg.appendChild(el("polyline", { "class": "p-" + (["run", "extract", "alt"].indexOf(p.kind) >= 0 ? p.kind : "run"), points: p.pts.map(function (q) { return X(q).toFixed(1) + "," + Y(q).toFixed(1); }).join(" ") }));
    });
    (v.spots || []).forEach(function (s) {
      svg.appendChild(el("circle", { "class": "spot", cx: X(s), cy: Y(s), r: s.step ? 18 : 11 }));
      if (s.step) svg.appendChild(el("text", { "class": "glyph", x: X(s), y: Y(s), fill: "#000" }, String(s.step)));
      if (labels) svg.appendChild(el("text", { "class": "lbl", x: X(s) + 22, y: Y(s) + 9 }, s.label));
    });
    (v.pins || []).forEach(function (p) {
      var c = /^#[0-9a-f]{6}$/i.test(p.colour) ? p.colour : "#d0d4da";
      svg.appendChild(el("circle", { cx: X(p), cy: Y(p), r: 17, fill: c, stroke: "#000", "stroke-width": 4 }));
      svg.appendChild(el("text", { "class": "glyph", x: X(p), y: Y(p), fill: ink(c) }, String(p.glyph).slice(0, 2)));
      if (labels) svg.appendChild(el("text", { "class": "lbl", x: X(p) + 22, y: Y(p) + 9 }, p.label));
    });
    if (v.me) {
      svg.appendChild(el("circle", { "class": "me", cx: X(v.me), cy: Y(v.me), r: 16 }));
      if (labels) svg.appendChild(el("text", { "class": "lbl", x: X(v.me) + 22, y: Y(v.me) + 9 }, "You"));
    }
  }
  function ink(hex) {
    var n = parseInt(hex.slice(1), 16), r = (n >> 16) & 255, g = (n >> 8) & 255, b = n & 255;
    return 0.299 * r + 0.587 * g + 0.114 * b > 150 ? "#0b0d10" : "#ffffff";
  }

  if (token) { showMap(); tick(); } else showPair("");
})();
`
