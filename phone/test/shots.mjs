// Pictures of every screen of the phone page at phone sizes, without a Mac app: node --experimental-websocket shots.mjs <folder> [game picture.png]
import { spawn } from 'node:child_process';
import { createServer } from 'node:http';
import { mkdtempSync, readFileSync, rmSync, writeFileSync, mkdirSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
const [out, game] = process.argv.slice(2), web = join(dirname(fileURLToPath(import.meta.url)), '../web'), sleep = ms => new Promise(r => setTimeout(r, ms));
mkdirSync(out, { recursive: true });
const types = { html: 'text/html', js: 'text/javascript', png: 'image/png', webmanifest: 'application/manifest+json' };
const server = createServer((q, r) => {
  const n = q.url === '/' ? 'index.html' : q.url.slice(1);
  try { const d = n === 'game.png' ? readFileSync(game) : readFileSync(join(web, n)); r.writeHead(200, { 'Content-Type': types[n.split('.').pop()] }); r.end(d); } catch { r.writeHead(404); r.end(); }
}).listen(0, '127.0.0.1');
await new Promise(r => server.on('listening', r));
const url = `http://127.0.0.1:${server.address().port}/`, dir = mkdtempSync(join(tmpdir(), 'shots-')), port = 9400 + Math.floor(Math.random() * 400);
const chrome = spawn('arch', ['-arm64', '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome', '--headless=new', '--use-mock-keychain', '--no-first-run', `--user-data-dir=${dir}`, `--remote-debugging-port=${port}`, 'about:blank'], { stdio: 'ignore' });
let tab; for (let i = 0; i < 40 && !tab; i++) { await sleep(250); try { tab = (await (await fetch(`http://127.0.0.1:${port}/json`)).json()).find(t => t.type === 'page'); } catch { /* not up yet */ } }
const ws = new WebSocket(tab.webSocketDebuggerUrl); await new Promise(r => { ws.onopen = r; });
let id = 0; const waiting = new Map(); ws.onmessage = e => { const m = JSON.parse(e.data); if (waiting.has(m.id)) waiting.get(m.id)(m); if (m.method === 'Runtime.exceptionThrown') console.log('PAGE ERROR', m.params.exceptionDetails.exception?.description); };
const cmd = (method, params = {}) => new Promise(r => { waiting.set(++id, r); ws.send(JSON.stringify({ id, method, params })); });
const js = async e => { const r = (await cmd('Runtime.evaluate', { expression: e, awaitPromise: true })).result; if (r.exceptionDetails) console.log('ERROR', e.slice(0, 60), r.exceptionDetails.exception?.description); };
const play = `wanted = true; $('start').hidden = true; video.poster = 'game.png'; showState({state:'playing'}); $('s1').textContent='52 ms'; $('s2').textContent='58'; $('s3').textContent='0.7'; $('qrow').hidden=false;`;
const screens = {
  start: `climb = 0.02; place();`,
  starting: `wanted = true; $('start').hidden = true; showState({state:'starting', elapsed: 7, usual: 13}); climb = 0.54; place();`,
  unreachable: `wanted = true; $('start').hidden = true; pc = null; misses = 3; const f = connect; connect = () => {}; lost();`,
  failed: `wanted = true; $('start').hidden = true; showState({state:'failed', text:'Another game is open on the Mac. Close it there first.'});`,
  closed: `wanted = true; $('start').hidden = true; showState({state:'closed'});`,
  playing: play, menu: play + `$('menu').click();`, asking: play + `$('menu').click(); $('stop').click();`, stopped: `finish('Your Mac is saving your world', 'Play again');`,
};
const sizes = { 'iphone-844x390': [844, 390, 3, 47, 47, 0, 21], 'iphone-932x430': [932, 430, 3, 59, 59, 0, 21], 'iphone-portrait': [390, 844, 3, 0, 0, 47, 34], 'safari-bars-844x320': [844, 320, 3, 47, 47, 0, 21], 'android-740x360': [740, 360, 2, 0, 24, 0, 0], 'android-portrait': [360, 740, 2, 0, 0, 24, 0] };
await cmd('Page.enable'); await cmd('Runtime.enable');
const only = (process.env.ONLY || '').split(',').filter(Boolean);
for (const [size, [w, h, dpr, left, right, top, bottom]] of Object.entries(sizes)) {
  await cmd('Emulation.setDeviceMetricsOverride', { width: w, height: h, deviceScaleFactor: dpr, mobile: true });
  await cmd('Emulation.setSafeAreaInsetsOverride', { insets: { left, right, top, bottom } });
  for (const [name, code] of Object.entries(screens)) {
    if (only.length && !only.some(o => `${name}-${size}`.includes(o))) continue;
    await cmd('Page.navigate', { url }); await sleep(450); await js(code); await sleep(name === 'starting' ? 1100 : 250);
    writeFileSync(join(out, `${name}-${size}.png`), Buffer.from((await cmd('Page.captureScreenshot', { format: 'png' })).result.data, 'base64'));
  }
}
chrome.kill(); server.close(); await sleep(500); rmSync(dir, { recursive: true, force: true, maxRetries: 5 }); process.exit(0);
