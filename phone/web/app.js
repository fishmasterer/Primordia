'use strict';
// Phone side of Primordia Link. Messages to and from the Mac are JSON: {v: 1, t: "<type>", ...}.
const VERSION = 1;
const $ = id => document.getElementById(id);
const video = $('video'), audio = $('audio');
let pc = null, channel = null, wanted = false, attempt = 0, retryTimer = 0, noteTimer = 0;
let misses = 0, showMs = 0, rtt = 0, best = Infinity, clockOffset = 0, mac = {}, isTest = false, prev = null, trueDelay = [];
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

// One full-screen message at a time while there is no picture. `action` is what the button does.
let action = null;
function wait(title, sub = '', { progress = null, button = '', run = null } = {}) {
  $('wait').hidden = !title; if (!title) return;
  $('wtitle').textContent = title; $('wsub').textContent = sub;
  $('bar').hidden = progress === null; $('bar').firstElementChild.style.width = `${(progress || 0) * 100}%`;
  $('again').hidden = !button; $('again').textContent = button; action = run;
}
let state = '';
function showState(m) {
  const battery = m.battery ? ' The Mac is on battery, so it may go to sleep later.' : '';
  if (m.battery && m.state === 'playing' && state !== 'playing') note('The Mac is on battery. Plug it in to keep playing.');
  state = m.state;
  switch (m.state) {
    case 'playing': wait(''); break;
    case 'starting': {
      const left = m.usual ? Math.ceil(m.usual - m.elapsed) : 0;
      wait('Starting the game', (left > 3 ? `About ${left} seconds left.` : 'Almost there.') + battery, { progress: m.usual ? Math.min(0.97, m.elapsed / m.usual) : null }); break;
    }
    case 'closing': wait('Saving and closing the game', 'It starts again by itself if you stay here.'); break;
    case 'closed': wait('Game closed', 'The game was closed on the Mac.', { button: 'Start again', run: () => send('retry') }); break;
    case 'failed': wait('The game did not start', m.text, { button: 'Try again', run: () => send('retry') }); break;
  }
}

async function post(path, body) {
  const r = await fetch(path, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) });
  if (!r.ok) throw new Error(await r.text());
  return r.json();
}

const apple = /^Apple/.test(navigator.vendor); // Safari, and every browser on iPhone
function setBuffer(r, ms) {
  if ('jitterBufferTarget' in r) r.jitterBufferTarget = ms;
  if (ms !== null && 'playoutDelayHint' in r) r.playoutDelayHint = ms / 1000;
}

// Frames can arrive and be decoded while the screen shows an old one. The test picture always moves, so it can be checked:
// when it stands still, try one repair after another and tell the Mac which one worked.
let still = 0, repairs = [], lastLook = '', shown = 0;
const small = document.createElement('canvas'); small.width = 32; small.height = 18;
const smallCx = small.getContext('2d', { willReadFrequently: true });
const REPAIRS = [
  ['play', () => video.play()],
  ['reattach', () => { const t = video.srcObject.getVideoTracks()[0]; video.srcObject = null; video.srcObject = new MediaStream([t]); return video.play(); }],
  ['buffer100', () => pc.getReceivers().filter(r => r.track.kind === 'video').forEach(r => setBuffer(r, 100))],
  ['reload', () => { video.load(); return video.play(); }],
];
function checkMoving(fps) {
  if (!isTest || !video.videoWidth || document.hidden) return;
  smallCx.drawImage(video, 0, 0, 32, 18);
  const look = smallCx.getImageData(0, 0, 32, 18).data.join();
  still = look === lastLook && fps > 20 ? still + 1 : 0; lastLook = look;
  if (still >= 3 && repairs.length < REPAIRS.length) {
    const [name, run] = REPAIRS[repairs.length]; repairs.push(name); still = 0;
    try { Promise.resolve(run()).catch(() => {}); } catch { /* try the next one */ }
  }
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
      // Play as soon as possible instead of building a safety buffer. Not on iPhone: Safari can freeze the picture then.
      if (!apple) setBuffer(r, 0);
      const el = e.track.kind === 'video' ? video : audio;
      el.srcObject = new MediaStream([e.track]);
      el.play().catch(e => { if (e.name === 'NotAllowedError') overlay('Tap to play', 'Your phone needs one more tap to show the picture and play sound.'); });
    };
    p.ondatachannel = e => {
      channel = e.channel;
      channel.onmessage = m => receive(JSON.parse(m.data));
      channel.onopen = () => { misses = 0; note(''); $('status').hidden = false; ping(); };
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
  const p = pc; pc = null; channel = null; prev = null; best = Infinity; trueDelay = []; still = 0; repairs = [];
  if (p) { p.onconnectionstatechange = null; p.close(); }
}
function lost(why) {
  drop(); $('status').hidden = true;
  if (!wanted) return;
  if (++misses < 2) wait('Connecting to your Mac');
  else wait('Mac not reachable', why && why.length < 120 && !/fetch|load failed|network/i.test(why) ? why + '. Still trying.' : 'Check that Tailscale is on, on this phone and on the Mac, and that the Mac is awake with its lid open. Still trying.');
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
    case 'state': showState(m); break;
    case 'source': isTest = m.test; trueDelay = []; if (m.test) note('Showing the test picture.'); break;
    case 'problem': note(m.text, 0); break;
    case 'tapFailed':
      note(m.why === 'no-permission' ? 'The Mac has not allowed touch control yet (Accessibility).' : 'Another window was covering the game. Tap again.'); break;
    case 'replaced': finish('Disconnected', 'Another phone connected, or this one was disconnected on the Mac.'); break;
  }
}
function finish(title, sub) {
  wanted = false; clearTimeout(retryTimer); attempt++; drop(); state = '';
  $('status').hidden = $('stop').hidden = true; note(''); wait('');
  overlay(title, sub + ' Tap to connect again.');
}
$('stop').addEventListener('click', () => {
  // Two taps, so a stray thumb does not end the game.
  if ($('stop').textContent !== 'Stop') { send('stop'); $('stop').textContent = 'Stop'; setTimeout(() => finish('Stopped', 'The Mac saves your world and closes the game.'), 150); return; }
  $('stop').textContent = 'Tap again to stop'; setTimeout(() => { $('stop').textContent = 'Stop'; }, 3000);
});
$('again').addEventListener('click', () => { if (action) action(); });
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
  trueDelay.push(d); if (trueDelay.length > 100) trueDelay.shift();
}
if ('requestVideoFrameCallback' in HTMLVideoElement.prototype) {
  let n = 0;
  const onFrame = (_, meta) => {
    shown++;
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
    // Some browsers (iPhone) misread the blocks. Only believe readings that agree with each other.
    let sorted = [...trueDelay].sort((x, y) => x - y);
    if (sorted.length < 10 || sorted[Math.floor(sorted.length * 0.9)] - sorted[Math.floor(sorted.length * 0.1)] > 100 || sorted[sorted.length >> 1] > 2000) sorted = [];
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
      still, repairs: repairs.join('+') || 'none', shown, paused: video.paused, ready: video.readyState, at: +video.currentTime.toFixed(1),
      soundPaused: audio.paused, screen: `${innerWidth}x${innerHeight}`, ua: apple ? (navigator.userAgent.match(/OS ([\d_]+).*Version\/([\d.]+)/) || []).slice(1).join('/') : 'other',
    };
    checkMoving(st.fps);
    $('status').textContent = still >= 2 ? 'Picture stuck, fixing…' : `${isTest && st.trueDelay !== null ? st.trueDelay : st.delay} ms · ${(st.kbps / 1000).toFixed(1)} Mbps · ${Math.round(st.fps)} fps`;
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
  // iPhones refuse to start even a silent video without a tap in Low Power Mode, and then show one still frame.
  try { navigator.audioSession.type = 'playback'; } catch { /* only Safari has it: play sound with the silent switch on */ }
  for (const el of [video, audio]) { el.srcObject ||= new MediaStream(); el.play().catch(() => {}); }
  const el = document.documentElement;
  if (el.requestFullscreen && !matchMedia('(display-mode: standalone), (display-mode: fullscreen)').matches && matchMedia('(pointer: coarse)').matches) {
    el.requestFullscreen({ navigationUI: 'hide' }).then(() => screen.orientation.lock('landscape')).catch(() => {});
  }
  keepScreenOn();
  if (!wanted || !pc) { wanted = true; misses = 0; $('stop').hidden = false; wait('Connecting to your Mac'); connect(); }
});
document.addEventListener('visibilitychange', () => {
  if (document.hidden || !wanted) return;
  keepScreenOn();
  if (!pc || !['connected', 'connecting', 'new'].includes(pc.connectionState)) connect();
});
addEventListener('pagehide', () => send('bye'));
