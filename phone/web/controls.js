'use strict';
// Touch controls in the manner of Minecraft's own touch version: grey keys, a square stick, and a choice of aiming (the crosshair, or a tap on the thing itself) and of walking (a stick, or arrows).
// On the game's screens each finger goes to the game as it is. What the game understands is in docs/phone.md of the mod.

const P = 'key.primordia.', ESCAPE = 256, ENTER = 257, BACKSPACE = 259;
/** Every pair of the two choices has a scheme, with a layout of its own. `wire` is its name for the game. */
const SCHEMES = { aim: { taps: false, arrows: false, wire: 'crosshair' }, tap: { taps: true, arrows: false, wire: 'tap' }, dpad: { taps: true, arrows: true, wire: 'dpad' }, dpadaim: { taps: false, arrows: true, wire: 'crosshair' } };
const HOLD = 300; // ms a finger rests before it breaks
/** Which keys show, by what the player is doing. */
const MOVES = ['heavy', 'evade', 'ability1', 'ability2', 'ability3', 'display4', 'style_ability', 'stance'].map(k => P + k);
const SETS = {
  afoot: ['key.attack', 'key.use', 'key.jump', 'key.sneak', 'run', ...MOVES, P + 'lookout'],
  helm: ['key.attack', 'boost', 'cut_throttle', 'dock', 'ship_power', 'look_around'].map(k => k.startsWith('key') ? k : P + k),
  power: ['power_left', 'power_right', 'power_more', 'power_less', 'ship_power'].map(k => P + k),
  downed: [P + 'give_up'],
  other: ['key.attack', 'key.use', 'key.jump', 'key.sneak'],
};
/** Where the middle of each key is, in points from the bottom corner of the safe area: [x, y, large]. Negative x counts from the left. */
const PLACES = {
  'key.jump': [32, 110, 1], 'key.sneak': [32, 41, 1], 'key.attack': [100, 82, 1], 'key.use': [168, 82, 1],
  heavy: [150, 28], evade: [100, 28], ability3: [86, 134], ability2: [136, 134], ability1: [186, 134], display4: [236, 134], stance: [226, 82], style_ability: [32, 168], lookout: [136, 188],
  boost: [32, 110, 1], cut_throttle: [32, 41, 1], dock: [86, 134], ship_power: [136, 134], look_around: [150, 18],
  power_more: [100, 126, 1], power_less: [100, 26, 1], power_left: [166, 76, 1], power_right: [34, 76, 1], give_up: [100, 76, 1], run: [-80, 204], stick: [-80, 80], pad: [-88, 88],
};
/** With no Attack and Use keys, Primordia's own two big moves take their place. */
const TAP_PLACES = { heavy: [100, 76, 1], evade: [168, 76, 1] };
const SIGN = { run: 'run', 'key.attack': 'attack', 'key.use': 'use', 'key.jump': 'jump', 'key.sneak': 'sneak', style_ability: 'ability_style', boost: 'run', cut_throttle: 'stop', dock: 'dock', ship_power: 'ability_stun', look_around: 'look', lookout: 'rear', give_up: 'down', stance: 'heart', heavy: 'heavy', evade: 'evade' };
const MUSIC = { drum: 'ability_stun', flute: 'display_call', horn: 'roar', sing: 'display_call' };
const TURNED = { power_right: 90, power_less: 180, power_left: 270 };
const OWN = { run: 'Run', 'key.attack': 'Attack', 'key.jump': 'Jump', 'key.use': 'Use', 'key.sneak': 'Sneak', stance: 'Social', style_ability: 'Style', cut_throttle: 'Cut throttle', look_around: 'Look' };
const TOP = [[P + 'actions', 'wheel', 'Actions'], [P + 'journal', 'book', 'Journal'], ['key.chat', 'chat', 'Chat'], ['pause', 'pause', 'Pause']];
const SPEEDS = { Slow: 0.2, Normal: 0.32, Fast: 0.5 }; // degrees for each point the finger moves

function Controls(tell, picture, spark) {
  const el = id => document.getElementById(id), layer = el('touch'), pad = el('pad'), stick = el('stick'), cross = el('cross'), box = el('typing'), ring = el('ring');
  const store = (k, v) => { try { if (v === undefined) return localStorage[k]; localStorage[k] = v; } catch { /* private window */ } };
  const short = id => id.startsWith(P) ? id.slice(P.length) : id;
  let scheme = store('scheme') in SCHEMES ? store('scheme') : 'aim', speed = store('turning') in SPEEDS ? store('turning') : 'Normal';
  let { taps, arrows: byArrows } = SCHEMES[scheme], up = false, visible = false, names = {}, caps = [], game = null, drawn = '', naming = 0, moving = false, chosen = '';
  const key = (id, down) => tell({ t: 'key', id, down }), press = code => tell({ t: 'press', code, mods: 0 });
  const playing = () => game && game.kind === 'world', buzz = () => { if (navigator.vibrate) navigator.vibrate(8); };
  const view = () => tell({ t: 'view', scheme: SCHEMES[scheme].wire, ...(caps.includes('card') && { card: true }) }); // `card`: this page passes on taps on the parts to pick from

  // The player's own arrangement, one for each scheme: {key: {x, y, size, clear}, all: {size, clear}}.
  let mine = {};
  const loadMine = () => { try { mine = JSON.parse(store('layout.' + scheme) || '{}') || {}; } catch { mine = {}; } };
  const saveMine = () => store('layout.' + scheme, JSON.stringify(mine));
  loadMine();
  stick.firstElementChild.style.setProperty('--i', SIGNS.indexOf('run'));
  // The arrows: corners are quarter turns of one sign.
  cross.innerHTML = [['corner', 0], ['up', 0], ['corner', 90], ['up', 270], ['sneak', 0], ['up', 90], ['corner', 270], ['up', 180], ['corner', 180]]
    .map(([s, turn]) => `<button class="key ${s === 'corner' ? 'corner' : ''}" ${s === 'sneak' ? 'data-id="key.sneak" aria-label="Sneak"' : ''}><i style="--i:${SIGNS.indexOf(s)};transform:rotate(${turn}deg)"></i></button>`).join('');
  const own = (id, k, usual) => mine[id] && mine[id][k] !== undefined ? mine[id][k] : mine.all && mine.all[k] !== undefined ? mine.all[k] : usual;
  /** Small phones get everything a little smaller. */
  const fit = () => Math.min(1, innerWidth / 780);
  function place(id) {
    const s = short(id), [x, y, large] = taps && TAP_PLACES[s] || PLACES[s], m = mine[s] || {};
    return { x: m.x !== undefined ? m.x : x, y: m.y !== undefined ? m.y : y, size: (large ? 58 : 44) * own(s, 'size', 1) * fit(), clear: own(s, 'clear', 0.72) };
  }
  /** Rounded so that every pixel of the art is a whole number of the screen's own. */
  const crisp = (size, art) => { const d = devicePixelRatio || 1; return Math.max(1, Math.round(size * d / art)) / d; };
  function put(e, id, art) {
    const p = place(id), k = crisp(art === 22 ? p.size : art * 2.7 * own(short(id), 'size', 1) * fit(), art), left = p.x < 0, f = fit();
    e.style.cssText = `--k:${k}px;opacity:${p.clear};bottom:calc(env(safe-area-inset-bottom) + ${Math.round(p.y * f)}px);${left ? 'left' : 'right'}:calc(max(env(safe-area-inset-${left ? 'left' : 'right'}), 12px) + ${Math.round(Math.abs(p.x) * f)}px)`;
  }

  // What each finger is doing, by pointer id.
  const fingers = new Map(), held = new Set();
  let walk = null, beat = 0, sneaking = false, lastAhead = 0, keepOn = false, runKey = store('runkey') === '1';
  function hold(id) { if (!held.has(id)) { held.add(id); key(id, true); } }
  function free(id) { if (held.delete(id)) key(id, false); }
  function letGo(keep) {
    for (const [n, f] of fingers) {
      if (f === keep) continue;
      if (f.down) tell({ t: 'ptr', p: 'cancel', x: f.fx, y: f.fy, b: f.b });
      clearTimeout(f.timer); if (f.button) f.button.classList.remove('on'); fingers.delete(n);
    }
    for (const id of [...held]) if (!keep || id !== keep.id) free(id);
    pair = null; unring(); stopWalking(); setSneak(false); setRun(false);
  }
  function setSneak(on) { sneaking = on; if (on) hold('key.sneak'); else free('key.sneak'); for (const b of layer.querySelectorAll('[data-id="key.sneak"]')) b.classList.toggle('on', on); }

  /** The Run button: running from now on, until the player stands still. It may be tapped before setting off. */
  function setRun(on) { keepOn = on; for (const b of pad.querySelectorAll('[data-id="run"]')) b.classList.toggle('on', on); if (!walk) return; if (on) sendWalk(); }

  // Drawing
  function label(id) {
    const s = short(id), j = job(id).name; if (j) return j; if (OWN[s]) return OWN[s];
    const n = names[id] || '', a = n.match(/^Ability \d+ \((.+)\)$/);
    return a ? a[1] : n.replace(/\s*[(/:,].*$/, '').replace(/ (a ship|with a ship|while downed)$/, '');
  }
  /** What the game says of the keys whose job changes: {name, on, lit, wait}. */
  const job = id => game && game.buttons && game.buttons[id] || {};
  function sign(id) {
    const s = short(id), w = label(id).toLowerCase(), i = [SIGN[s], w, 'ability_' + w, 'display_' + w, MUSIC[w], s.startsWith('power_') ? 'up' : 'ability_style'].map(n => SIGNS.indexOf(n)).find(n => n >= 0);
    return `<i style="--i:${i}${TURNED[s] ? `;transform:rotate(${TURNED[s]}deg)` : ''}"></i>`;
  }
  /** Back, Type and the crest, clear of the game's own screens: in the black strips beside the picture and off the notch, which sits halfway up.
      Without strips they lie on the picture at two fifths of its height, where Primordia's screens leave room (chat has its lines on the left), and can be dragged away. */
  let lie = {}, lieOn = '', later = 0;
  /** A place for a chip near `want` (left, top) that is clear of the screen's own buttons (`busy`, if this game says) and of the chips in `taken`. Null when there is none. */
  function clearOf(want, taken) {
    const p = picture(), h = innerHeight, w = innerWidth, rects = [...(game.busy || []).map(([x, y, a, b]) => [p.x + x * p.w, p.y + y * p.h, a * p.w, b * p.h]), ...taken];
    const free = ([x, y]) => rects.every(([a, b, c, d]) => x + 40 <= a || x >= a + c || y + 40 <= b || y >= b + d);
    if (free(want)) return want;
    const all = []; for (let y = 2; y <= h - 42; y += 4) all.push([2, y], [w - 42, y]); for (let x = 2; x <= w - 42; x += 4) all.push([x, 2], [x, h - 42]);
    const far = ([x, y]) => Math.hypot(x - want[0], y - want[1]); return all.filter(free).sort((a, b) => far(a) - far(b))[0] || null;
  }
  function chips(over) {
    const h = innerHeight, on = [game.screen, game.kind, innerWidth, h].join(), at = ([x, y]) => [Math.round(2 + x * (innerWidth - 44)), Math.round(Math.max(0, Math.min(h - 40, y * h - 20)))];
    if (on !== lieOn) { lieOn = on; lie = {}; clearTimeout(later); later = 0; }
    const taken = [], out = {}, moved = mine.chips || {};
    for (const id of Object.keys(over).sort((a, b) => !!moved[b] - !!moved[a])) { // where the player put one, it stays
      let spot = moved[id] ? at(moved[id]) : lie[id];
      if (!spot) spot = clearOf(at(over[id]), taken) || at(over[id]);
      else if (!moved[id] && !later && String(clearOf(spot, taken)) !== String(spot)) later = setTimeout(() => { later = 0; lie = {}; if (game) draw(); }, 600); // once a list has stopped sliding
      if (!moved[id]) lie[id] = spot;
      out[id] = spot; if (!el(id).hidden) taken.push([...spot, 40, 40]);
    }
    return out;
  }
  function aside(world) {
    const p = picture(), h = innerHeight, wide = innerWidth > h, strip = Math.min(p.x, innerWidth - p.x - p.w), beside = wide && strip >= 32;
    const spots = { esc: [0, Math.max(8, Math.min(58, h / 2 - 128))], menu: [1, 12], keys: [1, Math.min(h / 2 + 88, h - 52)] }, over = { esc: game && game.kind === 'chat' ? [1, 0.28] : [0, 0.42], menu: [1, 0.42], keys: [1, 0.56] };
    const places = wide && !beside && !world ? chips(over) : {};
    for (const id in spots) {
      const b = el(id), lies = wide && !beside && !world, [right, top] = spots[id];
      b.classList.toggle('over', lies);
      if (beside) { const w = Math.min(48, Math.floor(strip) - 2), x = Math.round((strip - w) / 2); b.style.cssText = `left:${right ? innerWidth - x - w : x}px;right:auto;top:${Math.round(top)}px;width:${w}px`; }
      else if (lies) b.style.cssText = `left:${places[id][0]}px;right:auto;top:${places[id][1]}px;width:40px;height:40px`;
      else b.style.cssText = '';
    }
  }
  for (const id of ['esc', 'menu', 'keys']) {
    const b = el(id); let from = null, went = false;
    b.addEventListener('pointerdown', e => {
      // Chrome gives a button the taps that land a few points beside it. Those are the game's.
      went = !within(b, e); if (went) { from = null; if (id === 'menu' && !layer.hidden) touched(e); return; }
      from = b.classList.contains('over') ? [e.clientX, e.clientY] : null;
    });
    b.addEventListener('pointermove', e => {
      if (!from || !went && Math.hypot(e.clientX - from[0], e.clientY - from[1]) < 10) return;
      if (!went) { went = true; b.setPointerCapture(e.pointerId); }
      const in01 = v => Math.max(0, Math.min(1, v)); (mine.chips ||= {})[id] = [in01((e.clientX - 22) / (innerWidth - 44)), in01(e.clientY / innerHeight)]; aside(false);
    });
    for (const n of ['pointerup', 'pointercancel']) b.addEventListener(n, () => { if (from && went) saveMine(); from = null; });
    b.addEventListener('click', e => { if (went) { went = false; e.stopImmediatePropagation(); } }, true);
  }
  function draw() {
    const on = visible && (up && !!game || moving), world = on && (playing() || moving), tap = taps;
    layer.hidden = !on; layer.classList.toggle('play', !!world); layer.classList.toggle('moving', moving);
    el('esc').hidden = !on || world || game.kind === 'title'; el('keys').hidden = !on || world || !game.typing;
    aside(world || !on);
    document.body.classList.toggle('picking', !!world && caps.includes('card') && !!(game && game.card || []).length);
    const ctx = moving && !playing() ? 'afoot' : game && game.ctx;
    const steer = world && ctx !== 'downed' && ctx !== 'power'; stick.hidden = !steer || byArrows; cross.hidden = !steer || !byArrows;
    const set = !world ? [] : (SETS[ctx] || SETS.other).filter(id => (!id.startsWith(P) || names[id] || moving) && (short(id) !== 'display4' || job(id).on || moving) && (short(id) !== 'stance' || caps.includes('buttons')) && (short(id) !== 'lookout' || names[id]) && !(tap && ctx !== 'helm' && ['key.attack', 'key.use'].includes(id)) && !(byArrows && id === 'key.sneak') && (id !== 'run' || runKey));
    const now = [scheme, moving, chosen, world, innerWidth, innerHeight, ...Object.values(picture()).map(Math.round), JSON.stringify([mine, names, game && game.gui]), ...set, ...set.map(id => job(id).name)].join();
    if (now === drawn) return jobs();
    const fresh = !drawn.includes(set.join()) || !set.length; drawn = now;
    pad.replaceChildren(...set.map(id => {
      const b = document.createElement('button'); b.dataset.id = id; b.className = 'key'; b.innerHTML = sign(id) + '<u></u><span></span>'; b.lastChild.textContent = label(id); b.setAttribute('aria-label', label(id));
      put(b, id, 22); if (id === 'key.sneak' && sneaking || id === 'run' && keepOn) b.classList.add('on'); if (id === chosen) b.classList.add('chosen'); return b;
    }));
    put(stick, 'stick', 52); put(cross, 'pad', 66); restStick();
    if (chosen === 'stick') stick.classList.add('chosen'); cross.classList.toggle('chosen', chosen === 'pad');
    drawTop(world); jobs();
    // Names show for a moment whenever the keys change.
    if (fresh) { clearTimeout(naming); layer.classList.toggle('named', set.length > 0); naming = setTimeout(() => layer.classList.remove('named'), 6000); }
  }
  /** Dim while a key does nothing, a glow on the one the game asks for, and a shade that runs down until it works again. */
  const whole = {};
  function jobs() {
    for (const b of pad.children) {
      const id = b.dataset.id, j = job(id), w = j.wait || 0, u = b.querySelector('u'); if (!u) continue;
      b.classList.toggle('off', j.on === false && !w); b.classList.toggle('lit', !!j.lit);
      if (+u.dataset.w === w) continue;
      if (!w) { whole[id] = 0; u.style.cssText = ''; u.textContent = ''; u.dataset.w = 0; continue; }
      whole[id] = Math.max(whole[id] || 0, w); u.dataset.w = w; u.textContent = w > 99 ? '' : w;
      u.style.cssText = `--from:${w / whole[id]}`; void u.offsetWidth; u.style.cssText = `--from:${(w - 1) / whole[id]};transition:background-size 1s linear`;
    }
  }
  /** The small keys go down the right edge under the crest, clear of the game's goals, compass and tribe along the top: one column, or two
   *  where the screen is too low for one above the player's own keys. "..." goes at the end of the game's own bar. */
  function drawTop(world) {
    const top = el('top'), p = picture(), g = game && game.gui || { w: 427, h: 240 }, k = p.w / g.w;
    top.hidden = !world; el('more').hidden = !world; if (!world) return;
    const list = TOP.filter(([id]) => !id.startsWith(P) || names[id] || moving), step = 36, tall = innerHeight - 190 * fit() - 74 >= step * list.length;
    top.classList.toggle('two', !tall);
    top.replaceChildren(...list.map(([id, s, name], i) => {
      const b = document.createElement('button'); b.dataset.id = id; b.className = 'key small'; b.setAttribute('aria-label', name); b.innerHTML = `<i style="--i:${SIGNS.indexOf(s)}"></i><span>${name}</span>`;
      b.style.cssText = `--k:${crisp(33, 22)}px;right:calc(max(env(safe-area-inset-right), 12px) + ${32 + (tall ? 0 : (i % 2) * 44)}px);top:calc(env(safe-area-inset-top) + ${70 + (tall ? i * step : (i >> 1) * 42)}px);opacity:${own('all', 'clear', 0.72)}`; return b;
    }));
    const m = el('more'); m.style.cssText = `left:${Math.round(p.x + (g.w / 2 + 91) * k)}px;top:${Math.round(p.y + p.h - 22 * k)}px;width:${Math.round(22 * k)}px;height:${Math.round(22 * k)}px`;
  }
  // The keys at the game's own bar and goals go where the picture is, and that changes without the window: its first frame, another shape, the keyboard.
  addEventListener('resize', () => draw()); el('video').addEventListener('resize', () => draw());

  // Walking
  const reach = () => stick.offsetWidth * 0.36;
  function restStick() { if (walk) return; stick.classList.remove('on', 'run'); stick.style.transform = ''; stick.lastElementChild.style.transform = ''; for (const c of cross.children) c.classList.remove('on', 'show'); }
  function startWalking(f) {
    walk = { x: 0, y: 0, run: false }; beat = setInterval(sendWalk, 50);
    if (byArrows) return;
    const r = stick.getBoundingClientRect(); stick.classList.add('on'); // it comes to where the thumb lands
    stick.style.transform = `translate(${Math.round(f.x0 - r.x - r.width / 2)}px,${Math.round(f.y0 - r.y - r.height / 2)}px)`;
  }
  function sendWalk() { if (walk) tell({ t: 'move', x: +walk.x.toFixed(3), y: +walk.y.toFixed(3), run: walk.run || keepOn && walk.y > 0.3 }); }
  function steer(f, x, y) {
    if (byArrows) return arrows(f, x, y);
    let dx = x - f.x0, dy = y - f.y0; const R = reach(), d = Math.hypot(dx, dy), far = Math.min(1, d / R), strength = far < 0.15 ? 0 : (far - 0.15) / 0.85;
    // Pushed to the top: run.
    walk = { x: d ? dx / d * strength : 0, y: d ? -dy / d * strength : 0, run: -dy > R * 1.1 && -dy > Math.abs(dx) * 1.4 };
    if (d > R) { dx *= R / d; dy *= R / d; }
    stick.lastElementChild.style.transform = `translate(${Math.round(dx)}px,${Math.round(dy)}px)`; stick.classList.toggle('run', walk.run);
  }
  /** The arrows are nine squares, the middle one being Sneak. The corners show once Forward or Back is held. */
  function arrows(f, x, y) {
    const r = cross.getBoundingClientRect(), cell = v => Math.max(-1, Math.min(1, Math.floor(v * 3) - 1)), cx = cell((x - r.x) / r.width), cy = cell((y - r.y) / r.height);
    if (f.cx === cx && f.cy === cy) return;
    f.cx = cx; f.cy = cy; if (!cx && !cy) { walk = { x: 0, y: 0, run: false }; } else walk = { x: cx, y: -cy, run: f.run && cy < 0 };
    [...cross.children].forEach((c, i) => { const ix = i % 3 - 1, iy = Math.floor(i / 3) - 1; if (ix || iy) c.classList.toggle('on', ix === cx && iy === cy); c.classList.toggle('show', cy !== 0 && iy === cy && ix !== 0); });
    sendWalk();
  }
  function stopWalking() { clearInterval(beat); if (!walk) return; walk = null; tell({ t: 'move', x: 0, y: 0, run: false }); restStick(); setRun(false); }

  /** Which slot of the game's own bar a point is on. The bar is 182 by 22 of the game's pixels, at the bottom in the middle. */
  function slotAt(x, y) {
    const p = picture(), g = game.gui || { w: 427, h: 240 }, k = p.w / g.w, i = Math.floor(((x - p.x) / k - g.w / 2 + 90) / 20);
    return y > p.y + p.h - Math.max(24 * k, 44) && i >= 0 && i < 9 ? i : -1;
  }
  const share = (x, y) => { const p = picture(); return { x: +Math.min(1, Math.max(0, (x - p.x) / p.w)).toFixed(4), y: +Math.min(1, Math.max(0, (y - p.y) / p.h)).toFixed(4) }; };
  function ptr(f, p, more) { const q = share(f.x, f.y); f.fx = q.x; f.fy = q.y; f.down = p === 'down' || p === 'move' && f.down; tell({ t: 'ptr', p, ...q, b: f.b, ...more }); }

  // Two fingers on a screen: a pinch is the wheel, moving together is the right button held.
  let pair = null;
  function startPair() {
    const two = [...fingers.values()].filter(f => f.what === 'point'); if (two.length !== 2) return;
    for (const f of two) { clearTimeout(f.timer); if (f.down) ptr(f, 'cancel'); f.what = 'pair'; }
    pair = { two, is: '', rest: 0 }; Object.assign(pair, middle(two)); pair.gap0 = pair.gap; pair.x0 = pair.x; pair.y0 = pair.y;
  }
  const middle = ([a, b]) => ({ gap: Math.hypot(a.x - b.x, a.y - b.y), x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 });
  function movePair() {
    const p = pair, was = p.gap; Object.assign(p, middle(p.two)); p.q = share(p.x, p.y);
    if (!p.is) {
      if (Math.abs(p.gap - p.gap0) > 22) p.is = 'pinch';
      else if (Math.hypot(p.x - p.x0, p.y - p.y0) > 12) { p.is = 'drag'; tell({ t: 'ptr', p: 'down', ...share(p.x0, p.y0), b: 1 }); }
    }
    if (p.is === 'drag') tell({ t: 'ptr', p: 'move', ...p.q, b: 1 });
    if (p.is === 'pinch') { p.rest += (p.gap - was) / 28; const n = Math.trunc(p.rest); if (n) { p.rest -= n; tell({ t: 'scroll', ...p.q, dy: n, dx: 0 }); } }
  }
  function endPair(gone) {
    if (!pair) return;
    if (pair.is === 'drag') tell({ t: 'ptr', p: gone ? 'cancel' : 'up', ...pair.q, b: 1 });
    for (const o of pair.two) o.what = 'done'; pair = null;
  }

  // The circle under a finger on the world: a short one for a tap, and one that fills as the block breaks when the game says how far it is (`dig`).
  const digs = () => caps.includes('dig');
  /** The ring is under a finger on the world for as long as that touches it, in the schemes with taps: the one that breaks something, or else the newest. */
  let ringed = null;
  function ringAt(f, x, y) { ringed = f; ring.style.left = `${x}px`; ring.style.top = `${y}px`; if (!ring.className) ring.className = 'on'; }
  function unring(f) { if (f && f !== ringed) return; ringed = null; ring.className = ''; ring.style.setProperty('--dug', 0); }
  function dug(p) {
    if (!ringed || ringed.what !== 'work' || !ringed.down) return;
    if (p >= 1 && +ring.style.getPropertyValue('--dug') < 1 && navigator.vibrate) navigator.vibrate(18);
    ring.style.setProperty('--dug', p); ring.className = p > 0 ? 'dig' : 'on';
  }

  // Fingers
  const within = (b, e) => { const r = b.getBoundingClientRect(); return e.clientX >= r.left && e.clientX <= r.right && e.clientY >= r.top && e.clientY <= r.bottom; };
  function touched(e) {
    const own = e.target.closest('#esc, #keys, #tools'); if (own && (own.id === 'tools' || within(own, e))) return;
    e.preventDefault();
    const x = e.clientX, y = e.clientY, f = { x0: x, y0: y, x, y, b: 0, moved: false, what: 'done' }; fingers.set(e.pointerId, f);
    try { layer.setPointerCapture(e.pointerId); } catch { /* the pointer may already be gone */ }
    if (moving) return pickUp(f, e.target);
    if (!playing()) {
      f.what = 'point'; ptr(f, 'down'); spark(x, y);
      f.timer = setTimeout(() => { if (f.moved || f.what !== 'point') return; ptr(f, 'cancel'); f.b = 1; ptr(f, 'down'); ptr(f, 'up'); f.what = 'done'; buzz(); }, 480);
      startPair(); return;
    }
    // The game asks to pick one of the parts it shows: a tap there is a tap on the part, whatever lies over it and whatever the scheme.
    const at = share(x, y); if (caps.includes('card') && (game.card || []).some(([a, b, w, h]) => at.x >= a && at.x <= a + w && at.y >= b && at.y <= b + h)) { f.what = 'point'; ptr(f, 'down'); spark(x, y); buzz(); return; }
    const on = e.target.closest('.key, #more'), b = stick.contains(on) ? null : on;
    if (b && b.closest('#cross')) { // a second tap on Forward runs
      if (b.dataset.id === 'key.sneak') { setSneak(!sneaking); buzz(); return; }
      if (walk) return;
      const ahead = b === cross.children[1]; f.run = ahead && e.timeStamp - lastAhead < 350; lastAhead = ahead ? e.timeStamp : 0;
      f.what = 'walk'; buzz(); startWalking(f); arrows(f, x, y); return;
    }
    if (b) {
      f.id = b.dataset.id; buzz();
      if (f.id === 'key.sneak') { setSneak(!sneaking); return; }
      if (f.id === 'run') { setRun(!keepOn); return; }
      f.what = 'button'; f.button = b; b.classList.add('on');
      if (f.id === 'pause') { press(ESCAPE); f.id = ''; } else hold(f.id);
      return;
    }
    if (!byArrows && !stick.hidden && !walk && (on || x < innerWidth * 0.4 && y > innerHeight * 0.25 && slotAt(x, y) < 0)) { f.what = 'walk'; startWalking(f); return; }
    f.what = 'look'; f.slot = slotAt(x, y);
    if (taps && f.slot < 0 && game.ctx !== 'helm') { // held still: break or keep hitting what is there
      if (!ringed || ringed.what !== 'work') ringAt(f, x, y);
      f.timer = setTimeout(() => { if (f.moved) return; f.what = 'work'; buzz(); ringAt(f, f.x, f.y); if (caps.includes('world_ptr')) ptr(f, 'down', digs() && { held: true }); else { f.id = 'key.attack'; hold(f.id); } }, HOLD);
    }
  }
  layer.addEventListener('pointerdown', touched);
  layer.addEventListener('pointermove', e => {
    const f = fingers.get(e.pointerId); if (!f) return;
    const x = e.clientX, y = e.clientY, dx = x - f.x, dy = y - f.y, slop = { button: 12, look: f.slot < 0 && !taps ? 2 : 8, point: 6, work: 4, carry: 4 }[f.what] || 0;
    if (f === ringed) ringAt(f, x, y);
    if (!f.moved && Math.hypot(x - f.x0, y - f.y0) < slop) return;
    const first = !f.moved; f.moved = true; f.x = x; f.y = y;
    switch (f.what) {
      case 'walk': steer(f, x, y); break;
      case 'button': if (game.kind === 'wheel') { f.b = 0; tell({ t: 'ptr', p: 'move', ...share(x, y), b: 0 }); break; } // sliding to a choice on the wheel it opened
      // falls through: a thumb that holds a key turns the view as well, to aim while attacking
      case 'look': case 'work':
        if (f.what === 'look') clearTimeout(f.timer);
        if (f.what === 'work' && f.down) ptr(f, 'move'); // what breaks is under the finger, and the view turns along
        if (!first || f.what === 'look') tell({ t: 'look', dx: +(dx * SPEEDS[speed]).toFixed(3), dy: +(dy * SPEEDS[speed]).toFixed(3) }); break;
      case 'pair': if (pair) movePair(); break;
      case 'point': clearTimeout(f.timer); ptr(f, 'move'); break;
      case 'carry': carry(f, x, y); break;
    }
  });
  function lift(e) {
    const f = fingers.get(e.pointerId); if (!f) return;
    fingers.delete(e.pointerId); clearTimeout(f.timer); if (f.button) f.button.classList.remove('on');
    const gone = e.type === 'pointercancel';
    switch (f.what) {
      case 'walk': stopWalking(); break;
      case 'button': if (f.id) free(f.id); break;
      case 'look':
        unring(f); if (f.moved || gone) break;
        if (f.slot >= 0) { key(`key.hotbar.${f.slot + 1}`, true); key(`key.hotbar.${f.slot + 1}`, false); buzz(); }
        else if (taps && game.ctx !== 'helm') { if (caps.includes('world_ptr')) { ptr(f, 'down'); ptr(f, 'up'); } else { key('key.use', true); key('key.use', false); } }
        break;
      case 'work': unring(f); if (f.down) ptr(f, gone ? 'cancel' : 'up'); else free(f.id); break;
      case 'point': ptr(f, gone ? 'cancel' : 'up'); break;
      case 'pair': endPair(gone); break;
      case 'carry': saveMine(); break;
    }
  }
  layer.addEventListener('pointerup', lift); layer.addEventListener('pointercancel', lift);
  el('esc').addEventListener('click', () => press(ESCAPE));

  // Moving the keys about
  function pickUp(f, target) {
    const b = target.closest('#pad .key, #stick, #cross'); if (!b) { choose(''); return; }
    const id = b === stick ? 'stick' : b === cross ? 'pad' : b.dataset.id; choose(id); f.what = 'carry'; f.id = id; f.from = place(id);
  }
  function carry(f, x, y) {
    const s = fit(), left = f.from.x < 0, m = mine[short(f.id)] ||= {}, clamp = (v, a, b) => Math.round(Math.max(a, Math.min(b, v)));
    m.x = clamp(f.from.x + (left ? -1 : 1) * (f.x0 - x) / s * (left ? 1 : 1), ...(left ? [-innerWidth / s + 60, -20] : [0, innerWidth / s - 60]));
    m.y = clamp(f.from.y + (f.y0 - y) / s, 10, innerHeight / s - 40); draw();
  }
  function choose(id) {
    chosen = id; const s = id ? short(id) : 'all';
    el('what').textContent = id ? id === 'stick' ? 'Stick' : id === 'pad' ? 'Arrows' : label(id) || s.replace(/_/g, ' ') : 'All buttons';
    el('size').value = own(s, 'size', 1) * 100; el('clear').value = own(s, 'clear', 0.72) * 100; draw();
  }
  for (const k of ['size', 'clear']) {
    el(k).addEventListener('input', () => {
      const v = el(k).value / 100; if (chosen) (mine[short(chosen)] ||= {})[k] = v;
      else { for (const m of Object.values(mine)) delete m[k]; (mine.all ||= {})[k] = v; }
      draw();
    });
    el(k).addEventListener('change', saveMine);
  }
  el('reset').addEventListener('click', () => { mine = {}; saveMine(); choose(''); });
  el('done').addEventListener('click', () => { moving = false; chosen = ''; el('tools').hidden = true; draw(); });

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
    el('video').style.height = open ? `${v.height}px` : ''; scrollTo(0, 0); draw();
  });

  document.addEventListener('visibilitychange', () => { if (document.hidden) letGo(); });
  addEventListener('pagehide', () => letGo()); // before app.js says goodbye
  addEventListener('blur', () => { if (document.activeElement !== box) letGo(); });
  function pick(tap, arrow) {
    letGo(); scheme = Object.keys(SCHEMES).find(k => SCHEMES[k].taps === tap && SCHEMES[k].arrows === arrow); taps = tap; byArrows = arrow;
    store('scheme', scheme); loadMine(); view(); draw();
  }
  const next = (all, now) => all[(all.indexOf(now) + 1) % all.length];

  return {
    get on() { return up; }, letGo: () => letGo(),
    show(v) { if (visible && !v) { letGo(); moving = false; el('tools').hidden = true; } visible = v; draw(); },
    bridge(v) { if (up === v) return; if (!v) { letGo(); game = null; box.blur(); } up = v; draw(); },
    receive(m) {
      if (m.t === 'hello') { names = Object.fromEntries((m.keys || []).map(k => [k.id, k.name])); caps = m.caps || []; view(); draw(); }
      if (m.t === 'dig') dug(Math.max(0, Math.min(1, +m.p || 0)));
      if (m.t !== 'state') return;
      const before = game; game = m;
      // Whatever was held belongs to what was there before, except the finger that opened a wheel: letting go picks from it.
      if (before && (before.kind !== m.kind || before.ctx !== m.ctx)) letGo(m.kind === 'wheel' ? [...fingers.values()].find(f => f.what === 'button' && f.id) : undefined);
      if (m.typing && !(before && before.typing)) openKeys(); else if (!m.typing && document.activeElement === box) box.blur();
      draw();
    },
    speedName: () => speed, nextSpeed() { speed = next(Object.keys(SPEEDS), speed); store('turning', speed); return speed; },
    runName: () => runKey ? 'On' : 'Off', nextRun() { runKey = !runKey; store('runkey', runKey ? '1' : ''); setRun(false); draw(); },
    /** Whether a finger held on a creature uses it, and a tap hits it. In older games it was the other way round. */
    holdUses: () => caps.includes('hold_use'),
    aimName: () => taps ? 'Tap' : 'Crosshair', walkName: () => byArrows ? 'Arrows' : 'Stick',
    nextAim: () => pick(!taps, byArrows), nextWalk: () => pick(taps, !byArrows),
    /** Android's Back button: closes what is open here, or is Escape in the game. */
    back() { if (moving) el('done').click(); else if (document.activeElement === box) box.blur(); else if (up) press(ESCAPE); },
    arrange() { letGo(); moving = true; el('tools').hidden = false; choose(''); },
  };
}
