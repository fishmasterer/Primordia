'use strict';
// Touch controls. While you play: a stick where the left thumb lands, buttons for the right one, and turning everywhere else.
// On the game's own screens the whole picture is touched directly. What the game understands is in docs/phone.md of the mod.

/** Where each button's middle is, in points from a corner of the safe area. Kept in localStorage.layout too, so they can be moved later. */
const LAYOUT = {
  'key.attack': ['br', 48, 52, 3], 'key.jump': ['br', 48, 128], 'key.primordia.heavy': ['br', 102, 106], 'key.primordia.evade': ['br', 124, 52],
  'key.primordia.style_ability': ['br', 48, 186], 'key.primordia.ability3': ['br', 100, 178], 'key.primordia.ability2': ['br', 145, 147], 'key.primordia.ability1': ['br', 173, 102], 'key.use': ['br', 182, 48],
  'key.primordia.boost': ['br', 48, 128], 'key.primordia.cut_throttle': ['br', 102, 106], 'key.primordia.look_around': ['br', 182, 48], 'key.primordia.dock': ['br', 100, 178], 'key.primordia.ship_power': ['br', 48, 186],
  'key.primordia.give_up': ['br', 48, 52, 3], 'key.sneak': ['bl', 24, 190],
  pause: ['tr', 54, 24], 'key.inventory': ['tr', 104, 24], 'key.primordia.journal': ['tr', 154, 24], 'key.primordia.actions': ['tr', 204, 24],
};
/** Sign: its cell in signs.png, its size in pixels, and how many times larger to draw it. */
const SIGN = {
  'key.attack': [0, 9, 4], 'key.primordia.heavy': [1, 16, 2], 'key.primordia.evade': [2, 9, 3], 'key.jump': [3, 9, 3], 'key.sneak': [3, 9, 3], 'key.use': [4, 9, 3], 'key.primordia.style_ability': [8, 16, 2],
  'key.primordia.actions': [9, 16, 2], 'key.primordia.journal': [10, 16, 2], 'key.inventory': [11, 9, 3], pause: [12, 9, 3], 'key.primordia.boost': [2, 9, 3], 'key.primordia.cut_throttle': [13, 9, 3],
  'key.primordia.look_around': [14, 9, 3], 'key.primordia.dock': [15, 9, 3], 'key.primordia.ship_power': [16, 16, 2], 'key.primordia.give_up': [17, 9, 4], lunge: [5, 16, 2], roar: [6, 16, 2], dash: [7, 16, 2], other: [18, 9, 3],
};
const TOP = ['pause', 'key.inventory', 'key.primordia.journal', 'key.primordia.actions'], P = 'key.primordia.';
const SETS = {
  afoot: ['key.attack', 'key.jump', P + 'heavy', P + 'evade', P + 'ability1', P + 'ability2', P + 'ability3', P + 'style_ability', 'key.use', 'key.sneak', ...TOP],
  helm: ['key.attack', P + 'boost', P + 'cut_throttle', P + 'look_around', P + 'dock', P + 'ship_power', ...TOP],
  downed: [P + 'give_up', 'pause'],
  other: ['key.attack', 'key.jump', 'key.use', 'key.sneak', ...TOP],
};
const OWN = { 'key.attack': 'Attack', 'key.jump': 'Jump', 'key.use': 'Use', 'key.sneak': 'Sneak', 'key.inventory': 'Inventory', pause: 'Pause', [P + 'style_ability']: 'Style', [P + 'look_around']: 'Look', [P + 'cut_throttle']: 'Cut throttle', [P + 'boost']: 'Boost', [P + 'dock']: 'Dock', [P + 'give_up']: 'Give up' };
const ESCAPE = 256, ENTER = 257, BACKSPACE = 259;

function Controls(tell, picture, spark) {
  const el = id => document.getElementById(id), layer = el('touch'), pad = el('pad'), stick = el('stick'), box = el('typing');
  const store = (k, v) => { try { if (v === undefined) return localStorage[k]; localStorage[k] = v; } catch { /* private window */ } };
  let layout = LAYOUT; try { layout = { ...LAYOUT, ...JSON.parse(store('layout') || '{}') }; } catch { /* keep the usual one */ }
  let up = false, visible = false, names = {}, game = null, drawn = '', naming = 0;
  const key = (id, down) => tell({ t: 'key', id, down }), press = code => tell({ t: 'press', code, mods: 0 });
  const playing = () => game && game.kind === 'world';
  const buzz = () => { if (navigator.vibrate) navigator.vibrate(8); };

  // What each finger is doing, by pointer id.
  const fingers = new Map(), held = new Set();
  let walk = null, beat = 0, sneaking = false, wheel = '', wheelTimer = 0;

  const SPEEDS = { Slow: 0.2, Normal: 0.32, Fast: 0.5 }; // degrees for each point the finger moves
  let speed = store('turning') in SPEEDS ? store('turning') : 'Normal';

  function hold(id) { if (!held.has(id)) { held.add(id); key(id, true); } }
  function free(id) { if (held.delete(id)) key(id, false); }
  function letGo() {
    for (const f of fingers.values()) if (f.what === 'point' && f.down) tell({ t: 'ptr', p: 'cancel', x: f.fx, y: f.fy, b: f.b });
    for (const f of fingers.values()) { clearTimeout(f.timer); if (f.button) f.button.classList.remove('on'); }
    fingers.clear(); for (const id of [...held]) free(id);
    stopWalking(); wheel = ''; clearTimeout(wheelTimer); setSneak(false);
  }
  function setSneak(on) { sneaking = on; if (on) hold('key.sneak'); else free('key.sneak'); const b = pad.querySelector('[data-id="key.sneak"]'); if (b) b.classList.toggle('on', on); }

  // Drawing
  function label(id) {
    if (OWN[id]) return OWN[id];
    const n = names[id] || '', a = n.match(/^Ability \d+ \((.+)\)$/);
    return a ? a[1] : n.replace(/\s*[(/:,].*$/, '');
  }
  function sign(id) { return SIGN[id] || SIGN[label(id).toLowerCase()] || SIGN.other; }
  function draw() {
    const on = up && visible && !!game, world = on && playing();
    layer.hidden = !on; layer.classList.toggle('play', !!world);
    el('esc').hidden = !on || world || game.kind === 'title'; el('keys').hidden = !on || !game.typing; stick.hidden = !world || game.ctx === 'downed';
    const set = !world ? [] : (SETS[game.ctx] || SETS.other).filter(id => !id.startsWith(P) || names[id]), now = set.join() + JSON.stringify(names).length;
    if (now === drawn) return;
    drawn = now; pad.replaceChildren(...set.map(id => {
      const [corner, x, y, k = 2] = layout[id], [i, n, s] = sign(id), b = document.createElement('button');
      b.dataset.id = id; b.setAttribute('aria-label', label(id)); b.className = (corner[0] === 't' ? 'top' : '') + (id === 'key.sneak' ? ' flip' : '');
      b.style.cssText = `--k:${k};--i:${i};--n:${n};--s:${s};${corner[0] === 't' ? 'top' : 'bottom'}:calc(env(safe-area-inset-${corner[0] === 't' ? 'top' : 'bottom'}) + ${y}px);${corner[1] === 'l' ? 'left' : 'right'}:calc(max(env(safe-area-inset-${corner[1] === 'l' ? 'left' : 'right'}), 12px) + ${x}px)`;
      const name = document.createElement('span'); name.textContent = label(id); b.append(document.createElement('i'), name); return b;
    }));
    restStick();
    // Names show for a moment whenever the buttons change.
    clearTimeout(naming); pad.classList.toggle('named', set.length > 0); naming = setTimeout(() => pad.classList.remove('named'), 6000);
  }
  function restStick() { stick.className = ''; stick.style.cssText = `left:calc(max(env(safe-area-inset-left), 12px) + 74px);bottom:calc(env(safe-area-inset-bottom) + 76px)`; stick.firstElementChild.style.transform = ''; }

  // Walking
  const REACH = 48;
  function startWalking(f) { walk = { x: 0, y: 0, run: false }; stick.className = 'on'; stick.style.cssText = `left:${f.x0}px;top:${f.y0}px`; beat = setInterval(sendWalk, 50); }
  function sendWalk() { if (walk) tell({ t: 'move', x: +walk.x.toFixed(3), y: +walk.y.toFixed(3), run: walk.run }); }
  function steer(f, x, y) {
    let dx = x - f.x0, dy = y - f.y0; const d = Math.hypot(dx, dy), far = Math.min(1, d / REACH);
    const strength = far < 0.15 ? 0 : (far - 0.15) / 0.85;
    // Past the rim and mostly forward: run.
    walk = { x: d ? dx / d * strength : 0, y: d ? -dy / d * strength : 0, run: d > REACH * 1.3 && -dy > Math.abs(dx) * 0.7 };
    if (d > REACH) { dx *= REACH / d; dy *= REACH / d; }
    stick.firstElementChild.style.transform = `translate(${Math.round(dx)}px,${Math.round(dy)}px)`; stick.classList.toggle('run', walk.run);
  }
  function stopWalking() { clearInterval(beat); if (!walk) return; walk = null; tell({ t: 'move', x: 0, y: 0, run: false }); restStick(); }

  /** Which slot of the game's own bar a point is on. The bar is 182 by 22 of the game's pixels, at the bottom in the middle. */
  function slotAt(x, y) {
    const p = picture(), g = game.gui || { w: 427, h: 240 }, k = p.w / g.w, i = Math.floor(((x - p.x) / k - g.w / 2 + 91) / 20.3);
    return y > p.y + p.h - Math.max(26 * k, 44) && i >= 0 && i < 9 ? i : -1;
  }
  const share = (x, y) => { const p = picture(); return { x: +Math.min(1, Math.max(0, (x - p.x) / p.w)).toFixed(4), y: +Math.min(1, Math.max(0, (y - p.y) / p.h)).toFixed(4) }; };

  // On a screen of the game
  function ptr(f, p, x = f.x, y = f.y) { const q = share(x, y); f.fx = q.x; f.fy = q.y; tell({ t: 'ptr', p, ...q, b: f.b }); }
  function pick(f) {
    f.b = 0; ptr(f, 'down'); ptr(f, 'up'); spark(f.x, f.y);
    if (wheel) { const id = wheel; wheel = ''; setTimeout(() => free(id), 80); }
  }
  let pair = null;
  function startPair() {
    const two = [...fingers.values()].filter(f => f.what === 'point'); if (two.length !== 2) return;
    for (const f of two) { clearTimeout(f.timer); if (f.down) ptr(f, 'cancel'); f.down = false; f.what = 'pair'; }
    pair = { two, gap: 0, x: 0, y: 0, rest: 0, rx: 0, ry: 0, turning: false }; measure(pair, true);
  }
  function measure(p, first) {
    const [a, b] = p.two, gap = Math.hypot(a.x - b.x, a.y - b.y), x = (a.x + b.x) / 2, y = (a.y + b.y) / 2;
    if (!first) {
      p.rest += (gap - p.gap) / 28; const q = share(x, y), zoom = Math.trunc(p.rest);
      if (zoom) { p.rest -= zoom; tell({ t: 'scroll', ...q, dy: zoom, dx: 0 }); }
      if (game.kind === 'editor') { // turn the model round, as the right mouse button does
        if (!p.turning && Math.hypot(x - p.x0, y - p.y0) > 10) { p.turning = true; tell({ t: 'ptr', p: 'down', ...q, b: 1 }); }
        if (p.turning) tell({ t: 'ptr', p: 'move', ...q, b: 1 });
      } else {
        p.rx += (x - p.x) / 28; p.ry += (y - p.y) / 28; const sx = Math.trunc(p.rx), sy = Math.trunc(p.ry);
        if (sx || sy) { p.rx -= sx; p.ry -= sy; tell({ t: 'scroll', ...q, dy: sy, dx: sx }); }
      }
      p.q = q;
    } else { p.x0 = x; p.y0 = y; p.q = share(x, y); }
    p.gap = gap; p.x = x; p.y = y;
  }

  // Fingers
  layer.addEventListener('pointerdown', e => {
    if (e.target.closest('#esc, #keys')) return;
    e.preventDefault();
    const x = e.clientX, y = e.clientY, f = { x0: x, y0: y, x, y, at: e.timeStamp, moved: false }; fingers.set(e.pointerId, f);
    try { layer.setPointerCapture(e.pointerId); } catch { /* the pointer may already be gone */ }
    if (!playing()) {
      f.what = 'point'; f.b = 0; ptr(f, 'move');
      f.timer = setTimeout(() => { if (f.moved || f.what !== 'point') return; f.b = 1; ptr(f, 'down'); ptr(f, 'up'); f.what = 'done'; buzz(); spark(f.x, f.y); }, 480);
      startPair(); return;
    }
    const b = e.target.closest('#pad button');
    if (b) {
      f.what = 'button'; f.button = b; f.id = b.dataset.id; buzz();
      if (f.id === 'key.sneak') { f.button = null; setSneak(!sneaking); f.what = 'done'; return; }
      b.classList.add('on');
      if (f.id === 'pause') { press(ESCAPE); f.id = ''; }
      else if (f.id === P + 'actions') {
        // Held for as long as the wheel is open, so the thumb is free to pick.
        const id = f.id; f.id = ''; hold(id); wheel = id; clearTimeout(wheelTimer);
        wheelTimer = setTimeout(() => { if (wheel && game.kind !== 'wheel') { free(wheel); wheel = ''; } }, 1500);
      } else hold(f.id);
      return;
    }
    if (x < innerWidth * 0.38 && !walk && game.ctx !== 'downed') { f.what = 'walk'; startWalking(f); return; }
    f.what = 'look'; f.slot = slotAt(x, y);
  });
  layer.addEventListener('pointermove', e => {
    const f = fingers.get(e.pointerId); if (!f) return;
    const x = e.clientX, y = e.clientY, dx = x - f.x, dy = y - f.y;
    if (!f.moved && Math.hypot(x - f.x0, y - f.y0) < (f.what === 'button' ? 12 : f.what === 'look' && f.slot < 0 ? 2 : 8) && f.what !== 'walk' && f.what !== 'pair') return;
    const first = !f.moved; f.moved = true; f.x = x; f.y = y;
    switch (f.what) {
      case 'walk': steer(f, x, y); break;
      // A thumb that holds a button turns the view as well, to aim while attacking.
      case 'look': case 'button': if (!first || f.what === 'look') tell({ t: 'look', dx: +(dx * SPEEDS[speed]).toFixed(3), dy: +(dy * SPEEDS[speed]).toFixed(3) }); break;
      case 'pair': if (pair) measure(pair); break;
      case 'point': clearTimeout(f.timer); if (!f.down) { f.down = true; ptr(f, 'down', f.x0, f.y0); } ptr(f, 'move'); break;
    }
  });
  function lift(e) {
    const f = fingers.get(e.pointerId); if (!f) return;
    fingers.delete(e.pointerId); clearTimeout(f.timer);
    if (f.button) f.button.classList.remove('on');
    const gone = e.type === 'pointercancel';
    switch (f.what) {
      case 'walk': stopWalking(); break;
      case 'button': if (f.id) free(f.id); break;
      case 'look': if (!f.moved && !gone && f.slot >= 0) { key(`key.hotbar.${f.slot + 1}`, true); key(`key.hotbar.${f.slot + 1}`, false); buzz(); } break;
      case 'point': if (f.down) ptr(f, gone ? 'cancel' : 'up'); else if (!gone) pick(f); break;
      case 'pair': if (pair) { if (pair.turning) tell({ t: 'ptr', p: gone ? 'cancel' : 'up', ...pair.q, b: 1 }); for (const o of pair.two) o.what = 'done'; pair = null; } break;
    }
  }
  layer.addEventListener('pointerup', lift); layer.addEventListener('pointercancel', lift);
  el('esc').addEventListener('click', () => { press(ESCAPE); if (wheel) { const id = wheel; wheel = ''; setTimeout(() => free(id), 80); } });

  // Typing. The hidden box always holds a few letters, so that Backspace has something to delete; what changes in it goes to the game.
  const FILL = '....'; let was = FILL;
  function openKeys() { box.value = was = FILL; box.focus({ preventScroll: true }); box.setSelectionRange(FILL.length, FILL.length); }
  el('keys').addEventListener('click', openKeys); // iPhones only open the keyboard from a tap
  box.addEventListener('input', e => {
    const v = box.value; let n = 0; while (n < was.length && n < v.length && was[n] === v[n]) n++;
    for (let i = n; i < was.length; i++) press(BACKSPACE);
    if (v.length > n) tell({ t: 'text', s: v.slice(n) });
    was = v; if (!e.isComposing && (v.length < 2 || v.length > 200)) { box.value = was = FILL; }
  });
  box.addEventListener('keydown', e => { if (e.key === 'Enter') { e.preventDefault(); press(ENTER); box.blur(); } });
  // The picture moves up into what the keyboard leaves free.
  if (window.visualViewport) visualViewport.addEventListener('resize', () => {
    const v = visualViewport, open = document.activeElement === box && v.height < innerHeight - 80;
    document.getElementById('video').style.height = open ? `${v.height}px` : ''; scrollTo(0, 0);
  });

  document.addEventListener('visibilitychange', () => { if (document.hidden) letGo(); });
  addEventListener('blur', () => { if (document.activeElement !== box) letGo(); });

  return {
    get on() { return up; }, letGo,
    show(v) { if (visible && !v) letGo(); visible = v; draw(); },
    bridge(v) { if (up === v) return; if (!v) { letGo(); game = null; box.blur(); } up = v; draw(); },
    receive(m) {
      if (m.t === 'hello') { names = Object.fromEntries((m.keys || []).map(k => [k.id, k.name])); draw(); }
      if (m.t !== 'state') return;
      const before = game; game = m;
      if (before && (before.kind !== m.kind || before.ctx !== m.ctx)) { const w = m.kind === 'wheel' ? wheel : ''; if (w) held.delete(w); letGo(); if (w) { wheel = w; held.add(w); } }
      if (m.typing && !(before && before.typing)) openKeys(); else if (!m.typing && document.activeElement === box) box.blur();
      draw();
    },
    speedName: () => speed,
    nextSpeed() { const all = Object.keys(SPEEDS); speed = all[(all.indexOf(speed) + 1) % all.length]; store('turning', speed); return speed; },
  };
}
