'use strict';
// Phone side of Primordia Link. Messages to and from the Mac are JSON: {v: 1, t: "<type>", ...}.
const VERSION = 1;
const $ = id => document.getElementById(id);
const video = $('video'), audio = $('audio');
let pc = null, channel = null, wanted = false, attempt = 0, retryTimer = 0, noteTimer = 0;
let showMs = 0, rtt = 0, best = Infinity, clockOffset = 0, mac = {}, isTest = false, prev = null, trueDelay = [];
const now = () => performance.timeOrigin + performance.now();
window.link = { stats: {}, events: [] }; // for looking at from a debugger

function send(t, data) {
  if (channel && channel.readyState === 'open') channel.send(JSON.stringify({ v: VERSION, t, ...data }));
}
function note(text, ms = 4000) {
  clearTimeout(noteTimer);
  $('note').textContent = text; $('note').hidden = !text;
  if (text && ms) noteTimer = setTimeout(() => { $('note').hidden = true; }, ms);
}
function overlay(title, sub) {
  $('title').textContent = title; $('sub').textContent = sub; $('start').hidden = false;
}

async function post(path, body) {
  const r = await fetch(path, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) });
  if (!r.ok) throw new Error(await r.text());
  return r.json();
}

async function connect() {
  const mine = ++attempt;
  drop();
  try {
    const offer = await post('/api/offer', {});
    if (mine !== attempt) return;
    const p = pc = new RTCPeerConnection();
    p.ontrack = e => {
      const r = e.receiver;
      // Play as soon as possible instead of building a safety buffer.
      if ('jitterBufferTarget' in r) r.jitterBufferTarget = 0;
      if ('playoutDelayHint' in r) r.playoutDelayHint = 0;
      const el = e.track.kind === 'video' ? video : audio;
      el.srcObject = new MediaStream([e.track]);
      el.play().catch(() => { if (el === audio) overlay('Tap for sound', 'Your phone needs one more tap to play sound.'); });
    };
    p.ondatachannel = e => {
      channel = e.channel;
      channel.onmessage = m => receive(JSON.parse(m.data));
      channel.onopen = () => { note(''); $('status').hidden = false; ping(); };
      channel.onclose = () => { if (p === pc) lost(); };
    };
    p.onconnectionstatechange = () => { if (p === pc && ['failed', 'closed'].includes(p.connectionState)) lost(); };
    await p.setRemoteDescription({ type: 'offer', sdp: offer.sdp });
    await p.setLocalDescription(await p.createAnswer());
    // Nothing to wait for: the Mac's address is in the offer and the phone calls it.
    await post('/api/answer', { id: offer.id, sdp: p.localDescription.sdp });
    setTimeout(() => { if (p === pc && p.connectionState !== 'connected') lost(); }, 10000);
  } catch (e) {
    if (mine === attempt) lost(e.message);
  }
}
function drop() {
  const p = pc; pc = null; channel = null; prev = null; best = Infinity; trueDelay = [];
  if (p) { p.onconnectionstatechange = null; p.close(); }
}
function lost(why) {
  drop(); $('status').hidden = true;
  if (!wanted) return;
  note(why && why.length < 120 && !/fetch|load failed/i.test(why) ? why + '. Trying again…' : 'Looking for your Mac… Check that Tailscale is on.', 0);
  clearTimeout(retryTimer);
  retryTimer = setTimeout(() => { if (wanted && !document.hidden) connect(); }, 2000);
}

function receive(m) {
  if (m.v !== VERSION) return;
  link.events.push(m); if (link.events.length > 200) link.events.shift();
  switch (m.t) {
    case 'pong': {
      const t = now(); rtt = t - m.c;
      if (rtt <= best + 1) { best = Math.min(best, rtt); clockOffset = m.s - (m.c + t) / 2; } // Mac clock minus ours
      break;
    }
    case 'mac': mac = m; break;
    case 'source': isTest = m.test; trueDelay = []; note(m.test ? 'Showing the test picture. Open Primordia on the Mac to play.' : m.name); break;
    case 'problem': note(m.text, 0); break;
    case 'tapFailed':
      note(m.why === 'no-permission' ? 'The Mac has not allowed touch control yet (Accessibility).' : 'Another window was covering the game. Tap again.'); break;
    case 'replaced': wanted = false; drop(); $('status').hidden = true; overlay('Disconnected', 'Tap to connect this phone again.'); break;
  }
}
// The numbers let the Mac pick a bitrate the connection can carry.
function ping(lost = 0, received = 0) { send('ping', { c: now(), rtt, best: Number.isFinite(best) ? best : rtt, lost, received }); }

// The test picture carries the time it was drawn as 24 black and white blocks; read it back for the true delay.
const cv = document.createElement('canvas'); cv.width = 24; cv.height = 1;
const cx = cv.getContext('2d', { willReadFrequently: true });
function readTestClock(shownAt) {
  const w = video.videoWidth, h = video.videoHeight;
  if (!isTest || !w) return;
  // One pixel from the middle of each block: 960 units wide starting at 160 of 1280, at height 650 of 720.
  cx.imageSmoothingEnabled = false;
  cx.drawImage(video, w * 160 / 1280, h * 645 / 720, w * 960 / 1280, h * 10 / 720, 0, 0, 24, 1);
  const px = cx.getImageData(0, 0, 24, 1).data;
  let ms = 0; for (let i = 0; i < 24; i++) if (px[i * 4 + 1] > 128) ms |= 1 << i;
  const d = ((Math.floor(shownAt + clockOffset) & 0xffffff) - ms + 0x1000000) & 0xffffff;
  if (d < 5000) { trueDelay.push(d); if (trueDelay.length > 300) trueDelay.shift(); }
}
if ('requestVideoFrameCallback' in HTMLVideoElement.prototype) {
  let n = 0;
  const onFrame = (_, meta) => {
    // From the last packet of a frame arriving to the frame being on screen.
    if (meta.receiveTime) { const d = meta.expectedDisplayTime - meta.receiveTime; if (d >= 0 && d < 2000) showMs += (d - showMs) / 30; }
    if (++n % 6 === 0) readTestClock(performance.timeOrigin + (meta.expectedDisplayTime || performance.now()));
    video.requestVideoFrameCallback(onFrame);
  };
  video.requestVideoFrameCallback(onFrame);
}

async function everySecond() {
  if (!pc || !channel) return;
  const s = {};
  for (const r of (await pc.getStats()).values()) if (r.type === 'inbound-rtp') s[r.kind] = r;
  const v = s.video, a = s.audio;
  const old = prev && prev.video;
  if (v && old) ping(Math.max(0, v.packetsLost - old.packetsLost), v.packetsReceived - old.packetsReceived); else ping();
  if (!v) return;
  if (prev && prev.video && v.timestamp > prev.video.timestamp) {
    const b = prev.video, dt = (v.timestamp - b.timestamp) / 1000, out = v.jitterBufferEmittedCount - b.jitterBufferEmittedCount, dec = v.framesDecoded - b.framesDecoded;
    const jitter = out > 0 ? (v.jitterBufferDelay - b.jitterBufferDelay) / out * 1000 : 0;
    const decode = dec > 0 && v.totalDecodeTime !== undefined ? (v.totalDecodeTime - b.totalDecodeTime) / dec * 1000 : 0;
    const bytes = v.bytesReceived - b.bytesReceived + (a && prev.audio ? a.bytesReceived - prev.audio.bytesReceived : 0);
    const sorted = [...trueDelay].sort((x, y) => x - y);
    const st = link.stats = {
      fps: +(dec / dt).toFixed(1), received: +((v.framesReceived - b.framesReceived) / dt).toFixed(1), dropped: v.framesDropped || 0,
      kbps: Math.round(bytes * 8 / dt / 1000), rtt: +rtt.toFixed(1), jitterMs: +jitter.toFixed(1), decodeMs: +decode.toFixed(1),
      encodeMs: +(mac.encodeMs || 0).toFixed(1), lost: v.packetsLost, width: v.frameWidth, height: v.frameHeight,
      // Added up from its parts: drawing and capture (about 17 ms, checked against the test window), encode, travel, decode and show.
      delay: Math.round(17 + (mac.encodeMs || 0) + rtt / 2 + (showMs || jitter + decode)), showMs: +showMs.toFixed(1),
      // Drawn on the Mac to shown here, measured from the test picture.
      trueDelay: sorted.length ? sorted[sorted.length >> 1] : null, trueDelay95: sorted.length ? sorted[Math.floor(sorted.length * 0.95)] : null,
      audioSamples: a ? a.totalSamplesReceived : 0, audioPackets: a ? a.packetsReceived : 0, audioLost: a ? a.packetsLost : 0,
      audioConcealed: a ? a.concealedSamples : 0, audioEnergy: a ? +(a.totalAudioEnergy || 0).toFixed(5) : 0,
    };
    $('status').textContent = `${isTest && st.trueDelay !== null ? st.trueDelay : st.delay} ms · ${(st.kbps / 1000).toFixed(1)} Mbps · ${Math.round(st.fps)} fps`;
    if (++reports % 5 === 0) send('report', st);
  }
  prev = s;
}
let reports = 0;
setInterval(() => everySecond().catch(() => {}), 1000);

// Touch: a tap clicks at that point, a drag moves the mouse.
function picture() {
  const r = video.getBoundingClientRect(), w = video.videoWidth || 16, h = video.videoHeight || 9, k = Math.min(r.width / w, r.height / h);
  return { x: r.left + (r.width - w * k) / 2, y: r.top + (r.height - h * k) / 2, w: w * k, h: h * k };
}
let touch = null;
video.addEventListener('pointerdown', e => {
  if (touch || !e.isPrimary) return;
  try { video.setPointerCapture(e.pointerId); } catch { /* the pointer may already be gone */ }
  touch = { id: e.pointerId, x0: e.clientX, y0: e.clientY, x: e.clientX, y: e.clientY, at: e.timeStamp, moved: false };
});
video.addEventListener('pointermove', e => {
  if (!touch || e.pointerId !== touch.id) return;
  if (!touch.moved && Math.hypot(e.clientX - touch.x0, e.clientY - touch.y0) < 8) return;
  touch.moved = true;
  const p = picture();
  send('move', { dx: (e.clientX - touch.x) / p.w, dy: (e.clientY - touch.y) / p.h });
  touch.x = e.clientX; touch.y = e.clientY;
});
video.addEventListener('pointerup', e => {
  if (!touch || e.pointerId !== touch.id) return;
  const t = touch; touch = null;
  if (t.moved) return;
  const p = picture(), x = (t.x0 - p.x) / p.w, y = (t.y0 - p.y) / p.h;
  if (x >= 0 && x <= 1 && y >= 0 && y <= 1) send('tap', { x, y });
});
video.addEventListener('pointercancel', () => { touch = null; });
document.addEventListener('contextmenu', e => e.preventDefault());

let wake = null;
async function keepScreenOn() { try { wake = await navigator.wakeLock.request('screen'); } catch { /* needs HTTPS */ } }

$('start').addEventListener('click', () => {
  $('start').hidden = true;
  // Everything that needs a tap happens here, while the browser still counts this as one.
  if (audio.srcObject) audio.play().catch(() => {}); else { audio.srcObject = new MediaStream(); audio.play().catch(() => {}); }
  const el = document.documentElement;
  if (el.requestFullscreen && !matchMedia('(display-mode: standalone), (display-mode: fullscreen)').matches && matchMedia('(pointer: coarse)').matches) {
    el.requestFullscreen({ navigationUI: 'hide' }).then(() => screen.orientation.lock('landscape')).catch(() => {});
  }
  keepScreenOn();
  if (!wanted || !pc) { wanted = true; note('Connecting to your Mac…', 0); connect(); }
});
document.addEventListener('visibilitychange', () => {
  if (document.hidden || !wanted) return;
  keepScreenOn();
  if (!pc || !['connected', 'connecting', 'new'].includes(pc.connectionState)) connect();
});
addEventListener('pagehide', () => send('bye'));
