'use strict';
// Phone side of Primordia Link. Messages to and from the Mac are JSON: {v: 1, t: "<type>", ...}.
const VERSION = 1;
const $ = id => document.getElementById(id);
const video = $('video'), audio = $('audio');
let pc = null, channel = null, wanted = false, attempt = 0, retryTimer = 0, noteTimer = 0;
let misses = 0, showMs = 0, rtt = 0, best = Infinity, quickest = Infinity, answers = [], clockOffset = 0, mac = {}, isTest = false, prev = null, trueDelay = [];
const inApp = /PrimordiaApp\//.test(navigator.userAgent); // the Android app, which brings its own way to the Mac
const now = () => performance.timeOrigin + performance.now();
window.link = { stats: {}, events: [] }; // for looking at from a debugger

function send(t, data) {
  if (channel && channel.readyState === 'open') channel.send(JSON.stringify({ v: VERSION, t, ...data }));
}
const controls = Controls(m => send('game', { m }), picture, (x, y) => spark(x, y));
function note(text, ms = 4000) {
  clearTimeout(noteTimer);
  $('note').textContent = text; $('note').hidden = !text;
  if (text && ms) noteTimer = setTimeout(() => { $('note').hidden = true; }, ms);
}
// The start screen: one button, and one line about how things stand. `ok`: true, false, or null for neither.
let only = '', said = false;
function overlay(sub, ok = null, button = '') {
  $('sub').textContent = sub; $('dot').className = 'dot' + (ok === null ? '' : ok ? ' ok' : ' bad');
  // 'Continue' goes on with what was being played; otherwise there is the choice.
  only = button; $('play').textContent = button || 'Solo'; $('play').classList.toggle('long', button.length > 5); $('shared').hidden = !!button; showWho();
  said = !!sub; $('start').hidden = false; $('sheet').hidden = $('csheet').hidden = $('nsheet').hidden = true; climbTo(0); look();
}
/** What is behind: the scene until the game shows, dimmed when something is wrong. */
function look() {
  const covered = !$('start').hidden || !$('wait').hidden;
  $('scene').hidden = !covered; $('scene').classList.toggle('night', $('start').hidden && $('wait').classList.contains('halt'));
  $('menu').hidden = $('turn').hidden = covered || !wanted;
  controls.show(!covered && wanted);
  if (covered) stroll();
}

// The title scene runs from tide pool to rocket. It drifts near the pool on the start screen and climbs while the game starts.
let climb = 0, goal = 0, strolling = 0;
const calm = matchMedia('(prefers-reduced-motion: reduce)').matches;
function fit() {
  const w = innerWidth, h = innerHeight, sc = Math.max(Math.ceil(w / 400), Math.ceil(h / 180));
  document.documentElement.style.setProperty('--sc', sc);
  document.documentElement.style.setProperty('--ls', Math.max(2, Math.min(Math.floor(w * 0.86 / 101), Math.floor(h * (w > h ? 0.33 : 0.2) / 30), 6)));
  place();
}
function place() { const sc = +document.documentElement.style.getPropertyValue('--sc'); $('scene').style.transform = `translateX(${-Math.round(climb * (400 * sc - innerWidth))}px)`; }
function climbTo(x) { goal = x; if (calm) { climb = x; place(); } }
function stroll() {
  if (strolling || calm) return;
  let last = performance.now();
  const step = t => {
    if ($('scene').hidden) { strolling = 0; return; }
    const dt = Math.min(0.1, (t - last) / 1000); last = t;
    const to = $('start').hidden ? goal : 0.16 - 0.16 * Math.cos(t / 14000);
    climb += (to - climb) * Math.min(1, dt * 0.9); place();
    strolling = requestAnimationFrame(step);
  };
  strolling = requestAnimationFrame(step);
}
addEventListener('resize', fit); fit();

// One full-screen message at a time while there is no picture. `action` is what the button does.
let action = null;
function wait(title, sub = '', { progress = null, button = '', run = null } = {}) {
  $('wait').hidden = !title; $('wait').classList.toggle('halt', progress === null);
  if (!title) return look();
  if (progress !== null) climbTo(progress);
  $('sheet').hidden = $('csheet').hidden = true;
  $('wtitle').textContent = title; $('wsub').textContent = sub;
  $('bar').hidden = progress === null; $('bar').firstElementChild.style.width = `${(progress || 0) * 100}%`;
  $('again').hidden = !button; $('again').textContent = button; action = run; look();
}
let state = '';
function showState(m) {
  const battery = m.battery ? ' Your Mac is on battery, so plug it in soon.' : '';
  if (m.battery && m.state === 'playing' && state !== 'playing') note('Your Mac is on battery. Plug it in to keep playing.');
  else if (m.locked && m.state === 'playing' && state !== 'playing') note('Your Mac is locked, so the picture is less smooth. Unlock it when you can.', 8000);
  state = m.state;
  switch (m.state) {
    case 'playing': wait(''); break;
    case 'starting': {
      const left = m.usual ? Math.ceil(m.usual - m.elapsed) : 0;
      wait(m.step === 'world' ? 'Waking the shared world' : m.step === 'making' ? 'Making your world' : m.elapsed < 3 && mode === 'solo' ? 'Waking the launcher' : 'Opening Primordia', (left > 3 ? `About ${left} seconds` : m.step === 'world' ? 'The first time takes a few minutes' : 'Almost there') + (battery && '.' + battery), { progress: m.usual ? Math.min(0.97, m.elapsed / m.usual) : null }); break;
    }
    case 'closing': wait(mode === 'shared' ? 'Closing the game' : 'Saving your world', 'The game starts again by itself if you stay here.'); break;
    case 'closed': wait('Game closed', 'It was closed on your Mac.', { button: 'Play again', run: () => send('retry') }); break;
    case 'failed': wait('The game did not open', m.text, { button: 'Try again', run: () => send('retry') }); break;
  }
}

async function post(path, body) {
  const r = await fetch(path, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) });
  if (!r.ok) throw Object.assign(new Error(await r.text()), { no: r.status === 409 });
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
    const offer = await post('/api/offer', mode === 'shared' ? { mode, name: player, phone, aspect: aspect(), px: px(), beats: 1, atOnce: !apple } : { mode, beats: 1, atOnce: !apple, phone, aspect: aspect(), px: px() });
    if (mine !== attempt) return;
    const p = pc = new RTCPeerConnection();
    p.ontrack = e => {
      const r = e.receiver;
      // Play as soon as possible instead of building a safety buffer. Not on iPhone: Safari can freeze the picture then.
      if (!apple) setBuffer(r, 0);
      const el = e.track.kind === 'video' ? video : audio;
      el.srcObject = new MediaStream([e.track]);
      el.play().catch(e => { if (e.name === 'NotAllowedError') overlay('Your phone needs one more tap for picture and sound', null, 'Continue'); });
    };
    p.ondatachannel = e => {
      // Sent straight back, so that the Mac knows how far behind the picture is.
      if (e.channel.label === 'beat') { const b = e.channel; b.onmessage = m => { if (b.readyState === 'open') b.send(m.data); }; return; }
      channel = e.channel;
      channel.onmessage = m => receive(JSON.parse(m.data));
      channel.onopen = () => { misses = 0; note(''); ping(); if (document.hidden) send('hidden', { on: true }); };
      channel.onclose = () => { if (p === pc) lost(); };
    };
    p.onconnectionstatechange = () => { if (p === pc && ['failed', 'closed'].includes(p.connectionState)) lost(); };
    await p.setRemoteDescription({ type: 'offer', sdp: offer.sdp });
    await p.setLocalDescription(await p.createAnswer());
    // Nothing to wait for: the Mac's address is in the offer and the phone calls it.
    await post('/api/answer', { id: offer.id, sdp: p.localDescription.sdp });
    setTimeout(() => { if (p === pc && p.connectionState !== 'connected') lost(); }, 10000);
  } catch (e) {
    if (mine !== attempt) return;
    if (e.no) refused(e.message); else lost(e.message);
  }
}
function drop() {
  controls.bridge(false); asked = []; poor = 0; $('weak').hidden = true;
  seenAt = performance.now(); const p = pc; pc = null; channel = null; prev = null; link.stats = {}; best = quickest = Infinity; answers = []; ways = []; trueDelay = []; still = 0; repairs = [];
  if (p) { p.onconnectionstatechange = null; p.close(); }
}
function lost(why) {
  drop();
  if (!wanted) return;
  if (++misses < 2) wait('Finding your Mac', '', { progress: 0.03 });
  else wait('Can\'t reach your Mac', why && why.length < 120 && !/fetch|load failed|network/i.test(why) ? why + '.' : inApp ? 'The computer you play on may be off or asleep. Ask whoever it belongs to.' : 'Turn on Tailscale on this phone and on your Mac, and keep the Mac\'s lid open.', { button: 'Try now', run: () => { clearTimeout(retryTimer); connect(); } });
  clearTimeout(retryTimer);
  retryTimer = setTimeout(() => { if (wanted && !document.hidden) connect(); }, 2000);
}

function receive(m) {
  if (m.v !== VERSION) return;
  link.events.push(m); if (link.events.length > 200) link.events.shift();
  switch (m.t) {
    case 'pong': {
      const t = now(); rtt = t - m.c; asked = asked.filter(c => c > m.c); ways.push(rtt); if (ways.length > 30) ways.shift();
      // The best of the last while, not of all time: a phone that goes from Wi-Fi to a slower network must not count as strained for ever.
      answers.push(rtt); if (answers.length > 12) answers.shift(); best = Math.min(...answers);
      if (rtt <= quickest + 1) { quickest = Math.min(quickest, rtt); clockOffset = m.s - (m.c + t) / 2; } // Mac clock minus ours
      break;
    }
    case 'mac': mac = m; break;
    case 'players': $('orow').hidden = !m.online.length; $('online').textContent = m.online.join(', '); break;
    case 'picture': level = m.level; showPicture(); break;
    case 'state': showState(m); break;
    case 'source': isTest = m.test; trueDelay = []; $('qrow').hidden = !m.quality; if (m.quality) sendPicture(); if (m.test) note('Showing the test picture'); break;
    case 'bridge': controls.bridge(m.up); break;
    case 'game': controls.receive(m.m); break;
    case 'problem': note(m.text, 0); break;
    case 'tapFailed':
      note(m.why === 'no-permission' ? 'Touch is off. On your Mac, open Primordia Link\'s menu and choose Allow Touch Control.' : 'Another window was in the way. Tap again.'); break;
    case 'left': finish(m.why === 'failed' ? 'The world did not open. Try again.' : m.why === 'dropped' ? 'The shared world closed, or the connection to it broke' : mode === 'shared' ? 'You left the shared world' : 'Your world is saved', m.why === 'left' ? null : false); break;
    case 'replaced': finish('Another phone took over, or your Mac disconnected this one'); break;
  }
}
/** The Mac says no: full, or the name is taken. Trying again by itself would not help. */
function refused(why) {
  finish(why, false);
  if (/name/i.test(why)) askName(why);
}
function finish(sub, ok = null) {
  wanted = false; clearTimeout(retryTimer); attempt++; drop(); state = '';
  note(''); wait(''); overlay(sub, ok);
}

// The menu behind the crest.
let sure = 0;
function calmStop() { clearTimeout(sure); sure = 0; $('stop').textContent = 'Stop'; $('stop').classList.remove('asked'); $('back').textContent = 'Keep playing'; }
$('menu').addEventListener('click', () => { calmStop(); $('sheet').hidden = false; $('lrow').hidden = !controls.on; controls.letGo(); });
$('back').addEventListener('click', () => { $('sheet').hidden = $('csheet').hidden = true; });
$('sheet').addEventListener('click', e => { if (e.target === $('sheet')) $('sheet').hidden = $('csheet').hidden = true; });
$('stop').addEventListener('click', () => {
  // Two taps, so a stray thumb does not end the game.
  if (!sure) { $('stop').textContent = 'Save and stop'; $('stop').classList.add('asked'); $('back').textContent = 'Back'; sure = setTimeout(calmStop, 4000); return; }
  calmStop(); send('stop'); setTimeout(() => finish(mode === 'shared' ? 'You left the shared world' : 'Your Mac is saving your world'), 150);
});
$('sound').addEventListener('click', () => {
  audio.muted = !audio.muted; $('sound').textContent = audio.muted ? 'Off' : 'On'; $('sound').setAttribute('aria-pressed', !audio.muted);
});
// How sharp the picture is. Auto lets the Mac choose from how well the link keeps up.
const PICTURE = { auto: 'Auto', sharp: 'Sharp', balanced: 'Balanced', saver: 'Save data' };
let choice = 'auto', level = ''; try { choice = localStorage.picture || (localStorage.saver === '1' ? 'saver' : 'auto'); } catch { /* private window */ }
if (!PICTURE[choice]) choice = 'auto';
function showPicture() { $('quality').textContent = PICTURE[choice] + ((choice === 'auto' || choice === 'sharp') && level !== choice && PICTURE[level] ? `: ${PICTURE[level].toLowerCase()}` : ''); }
/** The part of the screen the picture may fill: all of it but the notch, and as much on the other side to stay in the middle. Only known when held sideways. */
function aspect() {
  const w = innerWidth, h = innerHeight, e = $('edge').getBoundingClientRect();
  return w > h ? +((w - 2 * Math.max(e.left, w - e.right, 0)) / h).toFixed(3) : 0;
}
/** Real pixels from top to bottom: drawn at exactly that many, nothing has to be stretched. */
function px() { return innerWidth > innerHeight ? Math.round(innerHeight * devicePixelRatio) : 0; }
function sendPicture() { showPicture(); send('picture', { choice, aspect: aspect(), px: px() }); }
$('quality').addEventListener('click', () => {
  const all = Object.keys(PICTURE); choice = all[(all.indexOf(choice) + 1) % all.length];
  try { localStorage.picture = choice; } catch { /* private window */ } sendPicture();
});
// Turning the phone, or the browser's bars coming and going. Not every pixel of it: the game window follows.
let settle = 0; addEventListener('resize', () => { clearTimeout(settle); settle = setTimeout(() => { if (!$('qrow').hidden) sendPicture(); }, 1500); });

const HOW = { Crosshair: 'Buttons attack and use what the crosshair is on.', Tap: 'Tap a thing to use it, hit it or build on it. Hold to break.',
  held: 'Tap to hit a creature, or to use a block or build on it. Hold a creature or person to greet, feed, trade or ride. Hold a block to break it.' };
function showControls() { $('aim').textContent = controls.aimName(); $('how').textContent = HOW[controls.aimName() === 'Tap' && controls.holdUses() ? 'held' : controls.aimName()]; $('walk').textContent = controls.walkName(); $('lookspeed').textContent = controls.speedName(); $('runkey').textContent = controls.runName(); }
$('tocontrols').addEventListener('click', () => { $('sheet').hidden = true; showControls(); $('csheet').hidden = false; });
$('aim').addEventListener('click', () => { controls.nextAim(); showControls(); });
$('walk').addEventListener('click', () => { controls.nextWalk(); showControls(); });
$('lookspeed').addEventListener('click', () => { controls.nextSpeed(); showControls(); });
$('runkey').addEventListener('click', () => { controls.nextRun(); showControls(); });
$('arrange').addEventListener('click', () => { $('csheet').hidden = true; controls.arrange(); });
$('cback').addEventListener('click', () => { $('csheet').hidden = true; });
$('csheet').addEventListener('click', e => { if (e.target === $('csheet')) $('csheet').hidden = true; });

$('again').addEventListener('click', () => { if (action) action(); });
// The numbers let the Mac pick a bitrate the connection can carry.
let asked = [], poor = 0, ways = []; // ways: the last half minute's round trips
function ping(lost = 0, received = 0) {
  if (channel && channel.readyState === 'open') { const c = now(); asked.push(c); judgeLink(lost, received); send('ping', { c, rtt, best: Number.isFinite(best) ? best : rtt, lost, received, fps: link.stats.fps || 0 }); }
}
/** The sign comes up after two bad seconds, and goes after four good ones. A phone's radio naps while the picture stands still: late answers mean nothing then. */
/** Later than this is late for this phone: one far away is always late, and unevenly so. */
function unusual() { const s = [...ways].sort((a, b) => a - b), n = s.length; return n < 5 ? best * 2 + 150 : s[n >> 1] + Math.max(150, 2.5 * (s[Math.floor(n * 0.9)] - s[n >> 1])); }
function judgeLink(lost, received) {
  const bad = now() - asked[0] > 1500 || mac.held || lost > Math.max(5, received * 0.05) || rtt > unusual() && received > 30;
  poor = bad ? Math.min(poor + 1, 5) : Math.max(0, poor - 1);
  if (poor >= (best > 150 ? 3 : 2) || !poor) $('weak').hidden = !poor || !$('wait').hidden || !$('start').hidden;
}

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

// Playing sound keeps a page alive behind other apps, iPhones included, and the game would go on with nobody there. The Mac is told
// when the page is hidden. Should a browser not say so: it stops the picture then, and that ends it here.
let seen = 0, seenAt = 0;
function watch() {
  const now = performance.now();
  if (document.hidden || shown !== seen || !video.paused) { seen = shown; seenAt = now; return true; }
  video.play().catch(() => {});
  if (now - seenAt < 8000) return true;
  finish('The picture stopped, so your game is waiting. Tap to go on.'); return false;
}

async function everySecond() {
  if (!pc || !channel || !watch()) return;
  const s = {};
  let path = null; // there and back by the browser's own reckoning, without this page, its messages or the Mac's app having a part in it
  for (const r of (await pc.getStats()).values()) if (r.type === 'inbound-rtp') s[r.kind] = r; else if (r.type === 'candidate-pair' && r.nominated && r.currentRoundTripTime !== undefined) path = Math.round(r.currentRoundTripTime * 1000);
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
      kbps: Math.round(bytes * 8 / dt / 1000), rtt: +rtt.toFixed(1), path, picture: level && level !== choice ? `${choice}/${level}` : choice, aim: controls.on ? controls.aimName() : '-', jitterMs: +jitter.toFixed(1), decodeMs: +decode.toFixed(1),
      encodeMs: +(mac.encodeMs || 0).toFixed(1), lost: v.packetsLost, width: v.frameWidth, height: v.frameHeight,
      // Added up from its parts: drawing and capture (about 17 ms, checked against the test window), encode, travel, decode and show.
      delay: Math.round(17 + (mac.encodeMs || 0) + rtt / 2 + (showMs || jitter + decode)), showMs: +showMs.toFixed(1),
      // Drawn on the Mac to shown here, measured from the test picture.
      trueDelay: sorted.length ? sorted[sorted.length >> 1] : null, trueDelay95: sorted.length ? sorted[Math.floor(sorted.length * 0.95)] : null,
      audioSamples: a ? a.totalSamplesReceived : 0, audioPackets: a ? a.packetsReceived : 0, audioLost: a ? a.packetsLost : 0,
      audioConcealed: a ? a.concealedSamples : 0, audioEnergy: a ? +(a.totalAudioEnergy || 0).toFixed(5) : 0,
      still, repairs: repairs.join('+') || 'none', shown, paused: video.paused, ready: video.readyState, at: +video.currentTime.toFixed(1),
      soundPaused: audio.paused, screen: `${innerWidth}x${innerHeight}`, hidden: document.hidden, dpr: devicePixelRatio, box: Math.round(picture().h * devicePixelRatio), ua: apple ? (navigator.userAgent.match(/OS ([\d_]+).*Version\/([\d.]+)/) || []).slice(1).join('/') : 'other',
    };
    checkMoving(st.fps);
    $('s1').textContent = `${isTest && st.trueDelay !== null ? st.trueDelay : st.delay} ms`; $('s2').textContent = Math.round(st.fps); $('s3').textContent = (st.kbps * 0.00045).toFixed(1);
    $('s4').textContent = video.videoWidth ? `${video.videoWidth} x ${video.videoHeight}, ${(st.kbps / 1000).toFixed(1)} Mbps${st.box === video.videoHeight ? ', exact' : ''}` : '';
    if (still >= 2) note('The picture is stuck. Fixing it.');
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
  if (touch || !e.isPrimary || controls.on) return;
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
  if (x >= 0 && x <= 1 && y >= 0 && y <= 1) { send('tap', { x, y }); spark(t.x0, t.y0); }
});
function spark(x, y) {
  const s = $('spark'); s.style.left = `${Math.round(x)}px`; s.style.top = `${Math.round(y)}px`;
  s.classList.remove('on'); void s.offsetWidth; s.classList.add('on');
}
video.addEventListener('pointercancel', () => { touch = null; });
document.addEventListener('contextmenu', e => e.preventDefault());

let wake = null;
async function keepScreenOn() { try { wake = await navigator.wakeLock.request('screen'); } catch { /* needs HTTPS */ } }

// Playing alone in a world of one's own, or with others in the shared one, where the name says who you are.
// The Mac knows which phone this is and keeps its name; the one kept here only fills the form.
let mode = 'solo', player = '', phone = '';
try { player = localStorage.player || ''; phone = localStorage.phone || ''; } catch { /* private window */ }
if (!phone) { phone = [...crypto.getRandomValues(new Uint8Array(12))].map(b => b.toString(16).padStart(2, '0')).join(''); try { localStorage.phone = phone; } catch { /* private window */ } }
const NAME = /^[A-Za-z0-9_]{3,16}$/, RULE = '3 to 16 letters, digits or underscores. The shared world knows you by this name, and it stays this phone\'s.';
function showWho() { $('who').hidden = !!only || !player; $('who').textContent = `Shared as ${player}. Change`; }
function askName(why = '') { $('name').value = player; $('nhow').textContent = why ? `${why.replace(/\.$/, '')}.` : player ? 'With a new name you start over in the shared world. Your old name stays yours, so you can go back to it.' : RULE; $('nhow').classList.toggle('bad', !!why); $('nsheet').hidden = false; }
$('shared').addEventListener('click', () => { if (player) begin('shared'); else { askName(); $('name').focus(); } });
$('who').addEventListener('click', () => { askName(); $('name').focus(); });
$('nback').addEventListener('click', () => { $('name').blur(); $('nsheet').hidden = true; });
$('nsheet').addEventListener('submit', e => {
  e.preventDefault(); const n = $('name').value.trim();
  if (!NAME.test(n)) { $('nhow').textContent = RULE; $('nhow').classList.add('bad'); return; }
  player = n; try { localStorage.player = n; } catch { /* private window */ }
  $('name').blur(); $('nsheet').hidden = true; begin('shared');
});
$('play').addEventListener('click', () => begin(only ? mode : 'solo'));
function begin(how) {
  mode = how;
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
  if (!wanted || !pc) { wanted = true; misses = 0; wait('Finding your Mac', '', { progress: 0.03 }); connect(); }
  look();
}
document.addEventListener('visibilitychange', () => {
  send('hidden', { on: document.hidden });
  if (document.hidden || !wanted) return;
  keepScreenOn();
  if (!pc || !['connected', 'connecting', 'new'].includes(pc.connectionState)) connect();
});
addEventListener('pagehide', () => send('bye'));

// The Android app's Back button. While nothing is being played it is not taken, and leaves the app.
addEventListener('primordia-back', e => {
  if (!$('nsheet').hidden) { e.preventDefault(); $('nback').click(); return; }
  if (!$('start').hidden || !$('wait').hidden) return;
  e.preventDefault();
  if (!$('sheet').hidden || !$('csheet').hidden) $('sheet').hidden = $('csheet').hidden = true; else controls.back();
});

// Is the Mac there? Asked while the start screen shows.
async function checkMac() {
  if ($('start').hidden || wanted || document.hidden) return;
  let me = null;
  try { const r = await fetch('/api/me', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ phone }), cache: 'no-store', signal: AbortSignal.timeout(4000) }); if (r.ok) me = await r.json(); } catch { /* not there */ }
  if (me && me.name && me.name !== player && $('nsheet').hidden) { player = me.name; try { localStorage.player = player; } catch { /* private window */ } showWho(); }
  if ($('start').hidden || wanted || only || said) return;
  const ok = !!me, on = ok ? me.online.filter(n => n !== player) : [];
  $('sub').textContent = on.length ? `${on.join(' and ')} ${on.length > 1 ? 'are' : 'is'} in the shared world` : ok ? 'Your Mac is ready' : inApp ? 'Can\'t reach the computer you play on. It may be off or asleep.' : 'Can\'t reach your Mac. Is Tailscale on?'; $('dot').className = 'dot ' + (ok ? 'ok' : 'bad');
}
setInterval(checkMac, 6000); checkMac(); showWho(); look();
