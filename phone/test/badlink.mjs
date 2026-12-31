// A bad connection to test on. Stands between a stand-in phone and the Mac: open http://127.0.0.1:8799/ instead of the app's own address.
// Page and offer pass through; the offer's address is changed so that picture, sound and touches pass through here too, and nothing around it.
// Change it while it runs: curl 'http://127.0.0.1:8799/link?down=1500&up=500&delay=40&jitter=10&loss=2&cut=0&hold=2000'
//   down, up: kbit/s, 0 for no limit. delay, jitter: ms each way. loss: percent. cut=1: nothing gets through.
//   spike: every eight seconds or so, one way, everything comes up to this many ms later for a moment, as over a relay far away.
//   hold: how many ms of data wait in the queue before the rest is lost, as in a phone network's own buffer. keep=1: a cut keeps the packets for later.
// Run: node badlink.mjs [port] [address of the app]
import { createSocket } from 'node:dgram';
import { createServer } from 'node:http';
const [port = '8799', to = 'http://127.0.0.1:8788'] = process.argv.slice(2);
const link = { down: 0, up: 0, delay: 0, jitter: 0, loss: 0, cut: 0, hold: 2000, keep: 0, spike: 0 }, count = { down: 0, up: 0, lost: 0, full: 0 };
const lines = [];

/** One direction: a queue that empties at the link's speed. */
function line(way) {
  let free = 0, last = 0, next = 0; const kept = [];
  const put = (send, size) => {
    const now = performance.now(), rate = link[way];
    if (link.cut) { if (link.keep && kept.length < 4000) kept.push([send, size]); else count.lost++; return; }
    if (Math.random() * 100 < link.loss) { count.lost++; return; }
    const start = Math.max(now, free), wait = start - now;
    if (rate && wait > link.hold) { count.full++; return; }
    free = start + (rate ? size * 8 / rate : 0);
    last = Math.max(last, free + link.delay + Math.random() * link.jitter); // late, but in order
    if (link.spike && now > next) { if (next) last += link.spike * (0.3 + 0.7 * Math.random()); next = now + 4000 + Math.random() * 8000; }
    count[way] += size; setTimeout(send, last - now);
  };
  lines.push(() => { while (kept.length) put(...kept.shift()); });
  return put;
}

/** A way in for one connection: whoever calls it is the phone, and to the Mac it looks as if this were the phone. */
function relay(host, macPort) {
  const outside = createSocket('udp4'), inside = createSocket('udp4'), down = line('down'), up = line('up'); let phone = null;
  for (const s of [outside, inside]) s.on('error', () => {});
  outside.on('message', (m, from) => { phone = from; up(() => { try { inside.send(m, macPort, host); } catch { /* closed */ } }, m.length + 28); });
  inside.on('message', m => { if (phone) down(() => { try { outside.send(m, phone.port, phone.address); } catch { /* closed */ } }, m.length + 28); });
  inside.bind(0);
  return new Promise(ok => outside.bind(0, () => ok(outside.address().port)));
}

async function change(path, text) {
  if (path === '/api/offer') {
    const o = JSON.parse(text), found = o.sdp.match(/a=candidate:\S+ 1 udp \d+ (\d+\.\d+\.\d+\.\d+) (\d+) /i);
    if (!found) throw new Error('no address in the offer');
    const p = await relay(found[1], +found[2]);
    o.sdp = o.sdp.replace(/(a=candidate:\S+ \d udp \d+ )\S+ \d+ /gi, `$1${found[1]} ${p} `);
    return JSON.stringify(o);
  }
  // Without the phone's own addresses the Mac cannot find a way around.
  if (path === '/api/answer') { const a = JSON.parse(text); a.sdp = a.sdp.split('\r\n').filter(l => !/^a=candidate/.test(l)).join('\r\n'); return JSON.stringify(a); }
  return text;
}

createServer(async (q, r) => {
  const u = new URL(q.url, 'http://x');
  if (u.pathname === '/link') {
    const was = link.cut;
    for (const [k, v] of u.searchParams) if (k in link) link[k] = +v;
    if (was && !link.cut) lines.forEach(f => f());
    r.end(JSON.stringify({ ...link, ...count }) + '\n'); return;
  }
  const parts = []; for await (const c of q) parts.push(c);
  try {
    let body = Buffer.concat(parts);
    if (u.pathname === '/api/offer' && process.env.ATONCE === '0') body = JSON.stringify({ ...JSON.parse(body), atOnce: false }); // to compare
    if (u.pathname === '/api/answer') body = await change(u.pathname, body.toString());
    const a = await fetch(to + q.url, { method: q.method, headers: { 'Content-Type': q.headers['content-type'] || 'text/plain' }, body: q.method === 'GET' ? undefined : body });
    const type = a.headers.get('content-type') || '';
    const out = u.pathname === '/api/offer' && a.ok ? await change(u.pathname, await a.text()) : Buffer.from(await a.arrayBuffer());
    r.writeHead(a.status, { 'Content-Type': type, 'Cache-Control': 'no-store' }); r.end(out);
  } catch (e) { r.writeHead(502); r.end(String(e.message)); }
}).listen(+port, '127.0.0.1', () => console.log(`http://127.0.0.1:${port}/ -> ${to}`));
