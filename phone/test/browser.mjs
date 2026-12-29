// A headless Chrome showing the phone page, shared by shots.mjs and touch.mjs. It needs no Mac app.
import { spawn } from 'node:child_process';
import { createServer } from 'node:http';
import { mkdtempSync, readFileSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
export const sleep = ms => new Promise(r => setTimeout(r, ms));
export async function open(game) {
const web = join(dirname(fileURLToPath(import.meta.url)), '../web');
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
const js = async e => { const r = (await cmd('Runtime.evaluate', { expression: e, awaitPromise: true, returnByValue: true })).result; if (r.exceptionDetails) console.log('ERROR', e.slice(0, 60), r.exceptionDetails.exception?.description); return r.result?.value; };
await cmd('Page.enable'); await cmd('Runtime.enable');
return { cmd, js, url, async close() { chrome.kill(); server.close(); await sleep(500); rmSync(dir, { recursive: true, force: true, maxRetries: 5 }); } };
}
