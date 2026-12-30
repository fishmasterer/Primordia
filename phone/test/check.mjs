// Opens the phone page in a throwaway Google Chrome that pretends to be a phone, starts the stream and prints what arrives.
// With INTERACTIVE=1 it stays open and reads commands from standard input: tap x,y | drag dx,dy | shot file | stats | stop | quit.
// Run: node --experimental-websocket check.mjs <address> [seconds] [screenshot.png] [tap x,y (0..1)] [drag dx,dy (0..1)]
import { spawn } from 'node:child_process';
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
const [url, secs = '15', shot = '', tap = '', drag = ''] = process.argv.slice(2);
const dir = mkdtempSync(join(tmpdir(), 'primordia-check-'));
const chrome = spawn('/usr/bin/arch',
  ['-arm64', '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome', '--remote-debugging-port=0', ...(process.env.HEADLESS ? ['--headless=new', '--use-mock-keychain'] : []), `--user-data-dir=${dir}`, '--no-first-run', '--mute-audio', '--window-position=0,40', '--window-size=700,460', '--no-default-browser-check', '--disable-backgrounding-occluded-windows', '--disable-renderer-backgrounding', '--disable-background-timer-throttling', 'about:blank'], { stdio: ['ignore', 'ignore', 'pipe'] });
// Stopped from outside: its Chrome goes too, or it stays behind and keeps the Mac's own Chrome from opening a window.
for (const s of ['SIGTERM', 'SIGINT', 'SIGHUP']) process.on(s, () => { chrome.kill(); process.exit(1); });
const sleep = ms => new Promise(r => setTimeout(r, ms));
try {
  const port = await new Promise((ok, no) => {
    let b = ''; chrome.stderr.on('data', d => { b += d; const m = b.match(/ws:\/\/127\.0\.0\.1:(\d+)/); if (m) ok(m[1]); });
    setTimeout(() => no(new Error('Chrome did not start: ' + b.slice(-400))), 20000);
  });
  const tabs = await (await fetch(`http://127.0.0.1:${port}/json`)).json();
  if (process.env.DEBUG) console.log(tabs.map(t => t.type + ' ' + t.url));
  const page = tabs.find(t => t.type === 'page' && t.url === 'about:blank');
  const ws = new WebSocket(page.webSocketDebuggerUrl); await new Promise(r => { ws.onopen = r; });
  let id = 0; const waiting = new Map();
  ws.onmessage = m => {
    const d = JSON.parse(m.data);
    if (d.id) { waiting.get(d.id)?.(d); waiting.delete(d.id); }
    else if (d.method === 'Runtime.exceptionThrown') console.log('PAGE ERROR', d.params.exceptionDetails.exception?.description);
    else if (d.method === 'Log.entryAdded') console.log('PAGE LOG', d.params.entry.text, d.params.entry.url || '');
  };
  const cmd = (method, params = {}) => new Promise((r, no) => {
    waiting.set(++id, r); ws.send(JSON.stringify({ id, method, params }));
    setTimeout(() => no(new Error('no answer to ' + method)), 10000).unref();
  });
  const js = async e => { const r = (await cmd('Runtime.evaluate', { expression: e, awaitPromise: true, returnByValue: true })).result; return r.exceptionDetails ? 'ERR ' + r.exceptionDetails.exception?.description : r.result.value; };
  // Not waited for: Chrome only answers once the page has drawn.
  const poke = (type, touchPoints) => { cmd('Input.dispatchTouchEvent', { type, touchPoints }).catch(() => {}); };
  const touch = async pts => {
    poke('touchStart', [pts[0]]); await sleep(30);
    for (const p of pts.slice(1)) { poke('touchMove', [p]); await sleep(16); }
    poke('touchEnd', []);
  };
  await cmd('Runtime.enable'); await cmd('Log.enable'); await cmd('Page.enable');
  await cmd('Emulation.setDeviceMetricsOverride', { width: +(process.env.W || 667), height: +(process.env.H || 320), deviceScaleFactor: +(process.env.DPR || 2), mobile: true });
  await cmd('Emulation.setTouchEmulationEnabled', { enabled: true });
  await cmd('Page.addScriptToEvaluateOnNewDocument', { source: 'Element.prototype.requestFullscreen = undefined' }); // a full-screen test window would cover the Mac
  const nav = (await cmd('Page.navigate', { url })).result;
  if (nav.errorText) console.log('could not open the page:', nav.errorText);
  for (let i = 0; i < 40 && await js('typeof connect') !== 'function'; i++) await sleep(250);
  if (await js('typeof connect') !== 'function') console.log('page did not load:', await js('location.href + " | " + document.title + " | " + document.body.innerText.slice(0, 300)'));
  // NAME=<player> goes to the shared world, otherwise the game is played alone.
  if (process.env.NAME) await js(`player = '${process.env.NAME}'; 0`);
  await touch([JSON.parse(await js(`(() => { const r = $('${process.env.NAME ? 'shared' : 'play'}').getBoundingClientRect(); return JSON.stringify({ x: r.x + r.width / 2, y: r.y + r.height / 2 }); })()`))]);
  for (let i = 0; i < +secs; i++) {
    await sleep(1000);
    if (i % 3 === 2 || i === +secs - 1) console.log(await js('JSON.stringify({state: pc && pc.connectionState, ...link.stats, status: $("s1").textContent, note: $("note").hidden ? "" : $("note").textContent, overlay: $("start").hidden ? "" : $("sub").textContent, wait: $("wait").hidden ? "" : $("wtitle").textContent + " / " + $("wsub").textContent})'));
  }
  const at = async s => { const [x, y] = s.split(',').map(Number); return JSON.parse(await js(`(() => { const p = picture(); return JSON.stringify({ x: p.x + ${x} * p.w, y: p.y + ${y} * p.h }); })()`)); };
  if (process.env.INTERACTIVE) {
    const { createInterface } = await import('node:readline');
    console.log('ready');
    for await (const line of createInterface({ input: process.stdin })) {
      const [c, a] = line.trim().split(/ (.*)/);
      if (c === 'quit') break;
      if (c === 'tap') { await touch([await at(a)]); await sleep(300); console.log('tapped', a); }
      if (c === 'shot') { writeFileSync(a, Buffer.from((await cmd('Page.captureScreenshot', { format: 'png' })).result.data, 'base64')); console.log('saved', a); }
      // On the touch controls: key <id> [ms to hold] | walk dx,dy ms (points from the stick's middle) | js <expression>
      if (c === 'js') console.log(await js(a));
      if (c === 'key') { const [k, ms = 60] = a.split(' '), r = JSON.parse(await js(`(() => { const e = document.querySelector('#pad [data-id="${k}"], #top [data-id="${k}"], #more[data-id="${k}"]') || $('${k}'); if (!e) return 'null'; const r = e.getBoundingClientRect(); return JSON.stringify({ x: r.x + r.width / 2, y: r.y + r.height / 2 }); })()`));
        if (r) { poke('touchStart', [r]); await sleep(+ms); poke('touchEnd', []); await sleep(200); } console.log(r ? 'pressed' : 'NO SUCH KEY', a); }
      if (c === 'walk') { const [d, ms] = a.split(' '), [dx, dy] = d.split(',').map(Number), r = JSON.parse(await js(`(() => { const r = $('stick').getBoundingClientRect(); return JSON.stringify({ x: r.x + r.width / 2, y: r.y + r.height / 2 }); })()`)); poke('touchStart', [r]); for (let i = 1; i <= 6; i++) { await sleep(16); poke('touchMove', [{ x: r.x + dx * i / 6, y: r.y + dy * i / 6 }]); } await sleep(+ms); poke('touchEnd', []); await sleep(100); console.log('walked', a); }
      // hold x,y ms [dx,dy in points, drawn over the time after the first 700 ms] : a finger that stays, as when breaking a block. `stay` is the same without waiting for it, so a shot can show it
      if (c === 'hold' || c === 'stay') { const done = (async () => { const [w, ms, d = '0,0'] = a.split(' '), f = await at(w), [dx, dy] = d.split(',').map(Number), n = Math.max(1, Math.round((+ms - 700) / 50)); poke('touchStart', [f]); await sleep(Math.min(+ms, 700)); if (dx || dy) for (let i = 1; i <= n; i++) { poke('touchMove', [{ x: f.x + dx * i / n, y: f.y + dy * i / n }]); await sleep(50); } else await sleep(Math.max(0, +ms - 700)); poke('touchEnd', []); await sleep(100); console.log('held', a); })(); if (c === 'hold') await done; }
      if (c === 'stats') console.log(await js('JSON.stringify({ ...link.stats, state, wait: $("wait").hidden ? "" : $("wtitle").textContent + " / " + $("wsub").textContent })'));
      if (c === 'drag') { const f = await at('0.4,0.4'), [dx, dy] = a.split(',').map(Number), t = await at(`${0.4 + dx},${0.4 + dy}`); await touch(Array.from({ length: 21 }, (_, i) => ({ x: f.x + (t.x - f.x) * i / 20, y: f.y + (t.y - f.y) * i / 20 }))); console.log('dragged', a); }
      if (c === 'stop') { process.env.STOP = '1'; break; }
    }
  }
  if (tap) { await touch([await at(tap)]); await sleep(1200); console.log('tap', tap, '->', await js('JSON.stringify(link.events.filter(e => e.t === "clicked" || e.t === "tapFailed").slice(-1))')); }
  if (drag) { const a = await at('0.4,0.4'), [dx, dy] = drag.split(',').map(Number), b = await at(`${0.4 + dx},${0.4 + dy}`); await touch(Array.from({ length: 11 }, (_, i) => ({ x: a.x + (b.x - a.x) * i / 10, y: a.y + (b.y - a.y) * i / 10 }))); await sleep(500); }
  if (shot) writeFileSync(shot, Buffer.from((await cmd('Page.captureScreenshot', { format: 'png' })).result.data, 'base64'));
  if (process.env.STOP) {
    const middle = async id => JSON.parse(await js(`(() => { const r = $("${id}").getBoundingClientRect(); return JSON.stringify({ x: r.x + r.width / 2, y: r.y + r.height / 2 }); })()`));
    await touch([await middle('menu')]); await sleep(500);
    if (shot) writeFileSync(shot.replace('.png', '-menu.png'), Buffer.from((await cmd('Page.captureScreenshot', { format: 'png' })).result.data, 'base64'));
    const r = await middle('stop');
    await touch([r]); await sleep(500); await touch([await middle("stop")]); await sleep(1500);
    console.log('after stop:', await js('$("sub").textContent'));
  }
  await cmd('Page.navigate', { url: 'about:blank' }); await sleep(1000);
} catch (e) { console.log('FAILED', e.message); } finally {
  chrome.kill(); await sleep(800); rmSync(dir, { recursive: true, force: true, maxRetries: 5 }); process.exit(0);
}
