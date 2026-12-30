// Plays on the touch controls with several fingers and checks what the game would hear: node --experimental-websocket touch.mjs [file for the messages]
import { writeFileSync } from 'node:fs';
import { open, sleep } from './browser.mjs';
const { cmd, js, url, close } = await open();
await cmd('Emulation.setDeviceMetricsOverride', { width: 844, height: 390, deviceScaleFactor: 1, mobile: true });
await cmd('Emulation.setTouchEmulationEnabled', { enabled: true, maxTouchPoints: 5 });
await cmd('Page.navigate', { url }); await sleep(700);
await js(`window.sent = []; channel = { readyState: 'open', send: s => { const m = JSON.parse(s); if (m.t === 'game') sent.push(m.m); } }; wanted = true; $('start').hidden = true; showState({ state: 'playing' });
  Object.defineProperty(video, 'videoWidth', { configurable: true, value: 1280 }); Object.defineProperty(video, 'videoHeight', { value: 720 });`);
const state = (kind, ctx = null, typing = false) => js(`receive({ v: 1, t: 'game', m: { t: 'state', kind: '${kind}', ctx: ${ctx ? `'${ctx}'` : null}, typing: ${typing}, slot: 0, gui: { w: 427, h: 240 } } })`);
await js(`receive({ v: 1, t: 'bridge', up: true }); receive({ v: 1, t: 'game', m: { t: 'hello', keys: ['heavy', 'evade', 'ability1', 'actions', 'journal', 'give_up'].map(k => ({ id: 'key.primordia.' + k, name: k })) } })`);
const all = [], down = new Map(); let failed = 0;
const fingers = type => cmd('Input.dispatchTouchEvent', { type, touchPoints: [...down].map(([id, [x, y]]) => ({ id, x, y })) });
const put = async (id, x, y) => { down.set(id, [x, y]); await fingers('touchStart'); await sleep(20); };
const slide = async (id, x, y, n = 8) => { const [a, b] = down.get(id); for (let i = 1; i <= n; i++) { down.set(id, [a + (x - a) * i / n, b + (y - b) * i / n]); await fingers('touchMove'); await sleep(12); } await sleep(20); };
const lift = async id => { const [x, y] = down.get(id); down.delete(id); await cmd('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [{ id, x, y }] }); await sleep(40); };
const heard = async () => { const m = JSON.parse(await js('JSON.stringify(sent.splice(0))')); all.push(...m); return m; };
const middle = async id => JSON.parse(await js(`(() => { const r = document.querySelector('#pad [data-id="${id}"], #top [data-id="${id}"]').getBoundingClientRect(); return JSON.stringify([r.x + r.width / 2, r.y + r.height / 2]); })()`));
const check = (what, ok, got) => { if (!ok) failed++; console.log(ok ? 'ok  ' : 'FAIL', what, ok ? '' : JSON.stringify(got).slice(0, 500)); };
const keys = m => m.filter(k => k.t === 'key').map(k => k.id.replace(/key\.(primordia\.)?/, '') + (k.down ? '+' : '-')).join(' '), ptrs = m => m.filter(k => k.t === 'ptr').map(k => k.p[0] + k.b).join(' ');
let m;

await state('world', 'afoot'); await heard();
await put(1, 120, 280); await slide(1, 120, 235); await sleep(200); m = await heard();
check('stick forward walks, about 20 times a second', m.filter(k => k.t === 'move').length >= 5 && m.at(-1).y > 0.7 && Math.abs(m.at(-1).x) < 0.1 && !m.at(-1).run, m);
await slide(1, 120, 200); await sleep(80); m = await heard(); check('past the rim runs', m.at(-1).run && m.at(-1).y === 1, m);
await put(2, 500, 150); await slide(2, 600, 170); m = await heard(); const turn = m.filter(k => k.t === 'look').reduce((a, k) => [a[0] + k.dx, a[1] + k.dy], [0, 0]);
check('turning while walking', m.some(k => k.t === 'move') && turn[0] > 24 && turn[0] < 34 && turn[1] > 4 && turn[1] < 8, turn);
const at = await middle('key.attack'); await put(3, ...at); await slide(3, at[0] - 60, at[1]); m = await heard();
check('attack held with a third finger, and aims', keys(m) === 'attack+' && m.some(k => k.t === 'look' && k.dx < 0), m);
await lift(3); check('attack let go', keys(m = await heard()) === 'attack-', m);
await lift(2); await lift(1); m = await heard(); check('stick let go stops', m.filter(k => k.t === 'move').at(-1).y === 0, m); await sleep(150); check('and stays quiet', (m = await heard()).length === 0, m);
await put(1, ...await middle('key.sneak')); await lift(1); check('sneak stays on', keys(m = await heard()) === 'sneak+', m); await put(1, ...await middle('key.sneak')); await lift(1); check('sneak off', keys(m = await heard()) === 'sneak-', m);
const slot = i => [422 + (-91 + 1 + 20 * i + 10) * 693.3 / 427, 372]; for (const i of [2, 5]) { await put(1, ...slot(i)); await lift(1); check(`slot ${i + 1}`, keys(m = await heard()) === `hotbar.${i + 1}+ hotbar.${i + 1}-`, m); }
await put(1, ...await middle('pause')); await lift(1); check('pause is Escape', (m = await heard()).length === 1 && m[0].code === 256, m);
await put(1, 120, 280); await slide(1, 120, 230); await put(2, ...await middle('key.jump')); await heard(); await state('container'); m = await heard();
check('a screen opening lets go of all', keys(m) === 'jump-' && m.some(k => k.t === 'move' && k.y === 0), m); await lift(1); await lift(2); m = await heard(); check('fingers left over do nothing', m.length === 0, m);

await put(1, 400, 200); await lift(1); m = await heard(); check('tap on a screen goes there at once', ptrs(m) === 'd0 u0' && Math.abs(m[0].x - (400 - 75.3) / 693.3) < 0.01, m);
await put(1, 300, 200); await slide(1, 400, 220); await lift(1); m = await heard(); check('drag', /^d0( m0)+ u0$/.test(ptrs(m)), m);
await put(1, 300, 200); await sleep(600); await lift(1); check('long press is a right click', ptrs(m = await heard()) === 'd0 c0 d1 u1', m);
await put(1, 350, 200); await put(2, 450, 200); check('a second finger takes the first back', ptrs(m = await heard()) === 'd0 d0 c0 c0', m); await slide(2, 560, 200, 16); m = await heard(); check('pinch out scrolls up', m.filter(k => k.t === 'scroll').reduce((a, k) => a + k.dy, 0) >= 3 && !ptrs(m), m); await lift(2); await lift(1); check('and does not click', !ptrs(m = await heard()), m);
await put(1, 350, 200); await put(2, 400, 200); await heard(); for (let i = 1; i < 9; i++) { down.set(1, [350 + i * 6, 200]); down.set(2, [400 + i * 6, 200]); await fingers('touchMove'); await sleep(12); } await sleep(30); await lift(1); await lift(2); m = await heard(); check('two fingers together are the right button', /^d1( m1)+ u1$/.test(ptrs(m)) && !m.some(k => k.t === 'scroll'), m);
await state('world', 'afoot'); await heard(); const wheel = await middle('key.primordia.actions'); await put(1, ...wheel); await lift(1); check('a quick tap on the wheel key', keys(m = await heard()) === 'actions+ actions-', m);
await put(1, ...wheel); await state('wheel'); m = await heard(); check('the wheel key stays down when the wheel opens', keys(m) === 'actions+', m); await slide(1, 422, 100); m = await heard(); check('sliding points on the wheel', /^m0( m0)*$/.test(ptrs(m)) && Math.abs(m.at(-1).x - 0.5) < 0.02, m); await lift(1); check('letting go picks', keys(m = await heard()) === 'actions-', m);

await state('world', 'afoot'); await js(`controls.nextAim()`); m = await heard(); check('the game hears of the scheme', m.some(k => k.t === 'view' && k.scheme === 'tap'), m); check('no Attack or Use keys', await js(`!document.querySelector('[data-id="key.attack"]')`), 0);
await put(1, 422, 150); await lift(1); check('tap uses', keys(m = await heard()) === 'use+ use-', m);
await put(1, 422, 150); await sleep(400); check('hold attacks', keys(m = await heard()) === 'attack+', m); await slide(1, 480, 150); m = await heard(); check('and still turns', m.some(k => k.t === 'look') && !keys(m), m); await lift(1); check('until let go', keys(m = await heard()) === 'attack-', m);
await put(1, 422, 150); await slide(1, 500, 150); await sleep(400); await lift(1); m = await heard(); check('a drag only turns', !keys(m) && m.filter(k => k.t === 'look').length > 4, m);
await js(`receive({ v: 1, t: 'game', m: { t: 'hello', caps: ['world_ptr'], keys: ['heavy'].map(k => ({ id: 'key.primordia.' + k, name: k })) } })`); await heard();
await put(1, 422, 150); await lift(1); m = await heard(); check('a newer game gets the finger itself', ptrs(m) === 'd0 u0' && !keys(m), m); await put(1, 422, 150); await sleep(400); await lift(1); m = await heard(); check('also when held', ptrs(m) === 'd0 u0' && !keys(m), m);
const dig = p => js(`receive({ v: 1, t: 'game', m: { t: 'dig', p: ${p} } })`), circle = () => js(`$('ring').className + '|' + $('ring').style.getPropertyValue('--dug') + '|' + $('ring').style.left`);
await js(`receive({ v: 1, t: 'game', m: { t: 'hello', caps: ['world_ptr', 'dig'], keys: [{ id: 'key.primordia.heavy', name: 'heavy' }] } })`); await heard();
await put(1, 422, 150); check('an empty circle at once, where the finger is', await circle() === 'on|0|422px', await circle()); await sleep(400); m = await heard(); check('the game hears that the finger rested', m.some(k => k.t === 'ptr' && k.p === 'down' && k.held === true), m);
const disc = async () => { await sleep(120); return +(await js(`(() => { const d = document.querySelector('#ring .disc'), r = d.getBoundingClientRect().width / document.querySelector('#ring .line').getBoundingClientRect().width; return getComputedStyle(d).opacity === '0' ? 0 : r; })()`)).toFixed(2); };
check('it is 37 hundredths of the height wide', Math.abs(await js(`$('ring').getBoundingClientRect().width / innerHeight`) - 0.37) < 0.01, 0); check('and can turn round the colours of the picture', await js(`$('ring').parentNode === video.parentNode && getComputedStyle($('ring')).mixBlendMode === 'difference'`), 0);
const near = (a, b) => Math.abs(a - b) < 0.05; let size; check('nothing in it yet', await disc() === 0, 0); await dig(0.01); check('a disc starts at just under half', near(size = await disc(), 0.46), size); await dig(0.5); check('grows evenly', near(size = await disc(), 0.73), size);
await slide(1, 482, 150); m = await heard(); const turned = m.filter(k => k.t === 'look').reduce((a, k) => a + k.dx, 0); check('the circle follows the finger', await circle() === 'dig|0.5|482px', await circle());
check('what breaks is under the finger', m.filter(k => k.t === 'ptr' && k.p === 'move').length > 3 && Math.abs(m.filter(k => k.t === 'ptr').at(-1).x - (482 - 75.3) / 693.3) < 0.01 && !ptrs(m).includes('u'), m); check('and the view turns along, as when looking', turned > 13 && turned < 19, turned);
await dig(0); check('on a new block the disc is gone', await circle() === 'on|0|482px' && await disc() === 0, await circle()); await dig(0.1); const small = await disc(); await dig(0.6); size = await disc(); check('and grows again under the same finger', small < 0.55 && size > 0.75, [small, size]);
await dig(1); check('full when the block breaks', near(size = await disc(), 1), size); await dig(0); check('and empty after', await circle() === 'on|0|482px', await circle());
await dig(0.5); await lift(1); check('letting go takes it away', (await circle()).startsWith('|0|'), await circle()); await dig(0.6); check('a late word shows nothing', (await circle()).startsWith('|0|'), await circle());
await heard(); await put(1, 422, 150); const ringed = await circle(); await lift(1); m = await heard(); check('a tap has its circle and never says held', ringed.startsWith('on|') && (await circle()).startsWith('|') && ptrs(m) === 'd0 u0' && !m.some(k => k.held), [ringed, m]);
await put(1, 422, 150); await slide(1, 500, 150); check('looking about has it too', await circle() === 'on|0|500px', await circle()); await lift(1); check('until let go', (await circle()).startsWith('|'), 0); await put(1, ...slot(2)); check('not on the slots', (await circle()).startsWith('|'), await circle()); await lift(1); await heard();
await put(1, 422, 150); await sleep(400); await dig(0.4); await put(2, 600, 250); check('a second finger leaves it with the one that breaks', await circle() === 'dig|0.4|422px', await circle()); await lift(2); check('also when it goes', await circle() === 'dig|0.4|422px', await circle()); await lift(1); await dig(0); await heard();
const says = () => js(`showControls(); $('how').textContent`), capped = c => js(`receive({ v: 1, t: 'game', m: { t: 'hello', caps: ${JSON.stringify(c)}, keys: [{ id: 'key.primordia.heavy', name: 'heavy' }] } }); 0`);
check('the help for an older game', /^Tap a thing to use it/.test(await says()), await says()); await capped(['world_ptr', 'dig', 'hold_use']); check('and for one where a hold uses a creature', /^Tap to hit a creature.*Hold a creature or person/.test(await says()), await says());
await js(`controls.nextAim(); 0`); check('but not with the crosshair', /crosshair/.test(await says()), await says()); await js(`controls.nextAim(); 0`); await capped(['world_ptr', 'dig']);
await js(`controls.nextWalk()`); await heard(); const cell = async i => JSON.parse(await js(`(() => { const r = $('cross').children[${i}].getBoundingClientRect(); return JSON.stringify([r.x + r.width / 2, r.y + r.height / 2]); })()`));
await put(1, ...await cell(1)); await sleep(80); m = await heard(); check('arrow walks', m.at(-1).t === 'move' && m.at(-1).y === 1 && !m.at(-1).run, m); await slide(1, ...await cell(2)); await sleep(80); m = await heard(); check('corner walks both ways', m.at(-1).x === 1 && m.at(-1).y === 1, m); await lift(1); await sleep(400);
await put(1, ...await cell(1)); await lift(1); await put(1, ...await cell(1)); await sleep(80); m = await heard(); check('Forward twice runs', m.at(-1).run === true, m); await lift(1); await heard(); await put(1, ...await cell(4)); await lift(1); check('Sneak in the middle', keys(m = await heard()) === 'sneak+', m); await put(1, ...await cell(4)); await lift(1); await heard();
await js(`controls.nextAim(); controls.nextWalk()`); await js(`controls.arrange()`); await heard(); const from = await middle('key.jump'); await put(1, ...from); await slide(1, from[0] - 150, from[1] - 60); await lift(1); const to = await middle('key.jump'); m = await heard(); check('moving a key', Math.abs(to[0] - from[0] + 150) < 4 && Math.abs(to[1] - from[1] + 60) < 4 && !m.length, [from, to, m]);
check('is remembered', (await js(`localStorage['layout.aim']`)).includes('key.jump'), 0); await js(`$('reset').click(); $('done').click()`); check('and can be undone', Math.abs((await middle('key.jump'))[0] - from[0]) < 1, 0);
await put(1, ...JSON.parse(await js(`(() => { const r = $('more').getBoundingClientRect(); return JSON.stringify([r.x + r.width / 2, r.y + r.height / 2]); })()`))); await lift(1); check('... opens the inventory', keys(m = await heard()) === 'inventory+ inventory-', m);
await state('chat', null, true); await cmd('Input.insertText', { text: 'hi there' }); await sleep(50); m = await heard(); check('typing', m.map(k => k.s || '').join('') === 'hi there', m);
await cmd('Input.dispatchKeyEvent', { type: 'keyDown', key: 'Backspace', code: 'Backspace', windowsVirtualKeyCode: 8 }); await cmd('Input.dispatchKeyEvent', { type: 'keyDown', key: 'Enter', code: 'Enter', windowsVirtualKeyCode: 13 }); await sleep(50); m = await heard(); check('Backspace and Enter', m.map(k => k.code).join() === '259,257', m);
await js(`receive({ v: 1, t: 'game', m: { t: 'hello', keys: [{ id: 'key.primordia.give_up', name: 'Give up' }] } })`); await state('world', 'downed'); await heard(); await put(1, ...await middle('key.primordia.give_up')); m = await heard(); await js(`receive({ v: 1, t: 'bridge', up: false })`); check('losing the game lets go', keys(m) === 'give_up+' && keys(m = await heard()) === 'give_up-', m); await lift(1);
// Keys whose job changes, as a game with `buttons` tells it.
await js(`receive({ v: 1, t: 'bridge', up: true }); receive({ v: 1, t: 'game', m: { t: 'hello', caps: ['world_ptr', 'scheme', 'buttons'], keys: ['ability1', 'ability2', 'ability3', 'display4', 'heavy', 'evade', 'style_ability', 'stance'].map(k => ({ id: 'key.primordia.' + k, name: k })) } }); 0`);
const jobs = b => js(`receive({ v: 1, t: 'game', m: { t: 'state', world: true, screen: null, kind: 'world', ctx: 'afoot', typing: false, slot: 0, gui: { w: 427, h: 240 }, buttons: ${JSON.stringify(b)} } }); 0`), A = 'key.primordia.';
const seen = k => js(`(() => { const b = document.querySelector('[data-id="key.primordia.${k}"]'); return b ? b.querySelector('span').textContent + '|' + b.className + '|' + b.querySelector('u').textContent : 'none'; })()`);
await jobs({ [A + 'ability1']: { name: 'Dance', on: true, lit: true }, [A + 'ability2']: { name: 'Call', on: false, wait: 3 }, [A + 'heavy']: { on: false }, [A + 'display4']: { on: false }, [A + 'stance']: { on: true } });
check('a button takes its new name and glows', await seen('ability1') === 'Dance|key lit|', await seen('ability1')); check('a cooldown counts', await seen('ability2') === 'Call|key|3', await seen('ability2'));
check('one that does nothing is dim', /key off/.test(await seen('heavy')), await seen('heavy')); check('the fourth display only when there is one', await seen('display4') === 'none', await seen('display4')); check('social key', await seen('stance') !== 'none', 0);
await jobs({ [A + 'ability2']: { name: 'Call', on: true } }); check('and ends', await seen('ability2') === 'Call|key|', await seen('ability2'));
// Rear up is held. Only games that have it list the key.
check('no Rear up button in a game without it', await seen('lookout') === 'none', await seen('lookout'));
const L = 'key.primordia.lookout', rearing = (ctx = 'afoot', b = { on: true }) => js(`receive({ v: 1, t: 'game', m: { t: 'state', kind: 'world', ctx: '${ctx}', typing: false, slot: 0, gui: { w: 427, h: 240 }, buttons: ${JSON.stringify({ [A + 'lookout']: b })} } }); 0`);
await js(`receive({ v: 1, t: 'game', m: { t: 'hello', caps: ['world_ptr', 'scheme', 'buttons'], keys: [{ id: '${L}', name: 'Rear up' }, { id: 'key.primordia.heavy', name: 'heavy' }] } }); 0`);
await rearing(); check('Rear up has its name', await seen('lookout') === 'Rear up|key|', await seen('lookout'));
await rearing('afoot', { on: true, lit: true }); check('glows while it is up', await seen('lookout') === 'Rear up|key lit|', await seen('lookout'));
await rearing('afoot', { on: false }); check('is dim while the body cannot', await seen('lookout') === 'Rear up|key off|', await seen('lookout'));
for (const c of ['helm', 'power', 'downed', 'other']) { await rearing(c); check('and is not there when ' + c, await seen('lookout') === 'none', await seen('lookout')); }
await rearing(); await heard(); const rear = await middle(L); await put(1, ...rear); await sleep(400); check('a finger on it holds it', keys(m = await heard()) === 'lookout+', m);
await rearing('afoot', { on: true, lit: true }); await slide(1, rear[0] - 60, rear[1]); m = await heard(); check('it stays held while the thumb looks about', !keys(m) && m.some(k => k.t === 'look' && k.dx < 0), m);
await lift(1); check('and lifting lets go, once', keys(m = await heard()) === 'lookout-', m);
const letsGo = async (what, how, after = '0') => { await rearing(); await heard(); await put(1, ...rear); const a = keys(await heard()); await js(how); await sleep(60); const b = keys(m = await heard()); check(what + ' lets go of it', a === 'lookout+' && b === 'lookout-', [a, b]); if (down.has(1)) await lift(1); await js(after); await heard(); };
await rearing(); await put(1, ...rear); await heard(); down.clear(); await cmd('Input.dispatchTouchEvent', { type: 'touchCancel', touchPoints: [] }); await sleep(40); check('a touch taken away by the phone lets go of it', keys(m = await heard()) === 'lookout-', m);
await letsGo('the page going to the background', `Object.defineProperty(document, 'hidden', { configurable: true, get: () => true }); document.dispatchEvent(new Event('visibilitychange')); 0`, `delete document.hidden; 0`);
await letsGo('the page closing', `dispatchEvent(new Event('pagehide')); 0`);
await letsGo('another window in front', `dispatchEvent(new Event('blur')); 0`);
await letsGo('a screen opening', `receive({ v: 1, t: 'game', m: { t: 'state', kind: 'container', ctx: null, typing: false, slot: 0 } }); 0`);
await letsGo('the menu', `$('menu').click(); 0`, `$('back').click(); 0`);
await letsGo('a lost connection', `window.line = channel; drop(); channel = line; 0`, `receive({ v: 1, t: 'bridge', up: true }); 0`);
await rearing(); const apart = JSON.parse(await js(`(() => { const b = [...document.querySelectorAll('#pad .key, #top .key')].map(e => [e.dataset.id, e.getBoundingClientRect()]), l = b.find(x => x[0] === '${L}')[1]; return JSON.stringify(b.filter(([id, r]) => id !== '${L}' && r.width && r.left < l.right && r.right > l.left && r.top < l.bottom && r.bottom > l.top).map(x => x[0])); })()`));
check('it lies over no other button', !apart.length, apart);
// "..." opens the inventory: at the right end of the game's own bar, whatever happens to the picture.
const bar = () => js(`(() => { const r = $('more').getBoundingClientRect(), p = picture(), k = p.w / gui, top = document.elementFromPoint(r.x + r.width / 2, r.y + r.height / 2); return JSON.stringify({ there: !$('more').hidden && !$('touch').hidden && Math.abs(r.x - (p.x + (gui / 2 + 91) * k)) < 2 && Math.abs(r.bottom - (p.y + p.h)) < 2 && Math.round(p.h) === innerHeight, onTop: top === $('more'), r: [r.x, r.y, r.width, r.height].map(Math.round), p }); })()`);
await js('window.gui = 427');
const inventory = async what => { const b = JSON.parse(await bar()); check('the inventory button ' + what, b.there && b.onTop, b); };
await state('world', 'afoot'); await inventory('in the world');
await js(`window.full = visualViewport.height; Object.defineProperty(visualViewport, 'height', { configurable: true, get: () => window.vh || full }); 0`);
await state('chat', null, true); await js(`window.vh = 190; visualViewport.dispatchEvent(new Event('resize')); 0`); // the keyboard comes up
await state('world', 'afoot'); await js(`window.vh = 0; visualViewport.dispatchEvent(new Event('resize')); 0`); await sleep(100); // the world is back before the keyboard is gone
await inventory('after typing');
const wide = () => js(`receive({ v: 1, t: 'game', m: { t: 'state', kind: 'world', ctx: 'afoot', typing: false, slot: 0, gui: { w: gui = 455, h: 240 } } }); 0`);
await wide(); await js(`Object.defineProperty(video, 'videoWidth', { configurable: true, value: 1364 }); video.dispatchEvent(new Event('resize')); 0`); await sleep(100); await inventory('after the picture took another shape');
await state('container'); await wide(); await inventory('after a screen');
await js(`receive({ v: 1, t: 'bridge', up: false }); receive({ v: 1, t: 'bridge', up: true }); 0`); await wide(); await inventory('after coming back');
await js(`note('Somebody has something to say that goes on for a good while, to be wide', 0); 0`); await inventory('with a note up'); await js(`note(''); 0`);
await js(`Object.defineProperty(video, 'videoWidth', { configurable: true, value: 1280 }); 0`);
// The Run button: off at first, then on until the player stands still.
check('no Run button unless asked for', await js(`!document.querySelector('[data-id="run"]')`), 0);
await js(`$('runkey').click(); 0`); await js('window.sent = []; 0'); await put(1, ...await middle('run')); await lift(1); check('Run can be tapped first', await js(`document.querySelector('[data-id="run"]').classList.contains('on')`), 0);
await put(1, 120, 300); await slide(1, 120, 262); await sleep(120); m = await heard(); check('then a gentle push runs', m.some(k => k.t === 'move' && k.run && k.y > 0.3), m); check('and Run is no key of the game', !keys(m), m);
await lift(1); await put(1, 120, 300); await slide(1, 120, 262); await sleep(120); await heard(); await sleep(120); m = await heard(); check('until the player stops', m.length && !m.some(k => k.run), m); await lift(1); await js(`$('runkey').click(); 0`); await heard();
// How sharp the picture is.
await js(`window.sent = []; send = (t, d) => sent.push({ t, ...d }); choice = 'auto'; receive({ v: 1, t: 'source', name: 'x', test: false, quality: true }); receive({ v: 1, t: 'picture', level: 'sharp' }); 0`);
check('the phone says its shape and choice', await js(`JSON.stringify(sent.find(m => m.t === 'picture'))`) === JSON.stringify({ t: 'picture', choice: 'auto', aspect: await js('+(innerWidth / innerHeight).toFixed(3)'), px: await js('Math.round(innerHeight * devicePixelRatio)') }), await js('JSON.stringify(sent)'));
check('auto says what it chose', await js(`$('quality').textContent`) === 'Auto: sharp', await js(`$('quality').textContent`));
await js(`$('quality').click(); $('quality').click(); 0`); check('a tap goes on to the next', await js(`$('quality').textContent + sent.at(-1).choice + localStorage.picture`) === 'Balancedbalancedbalanced', await js(`$('quality').textContent`));
// The menu, with the controls up: every row can be reached, and Stop takes two taps.
await js(`receive({ v: 1, t: 'bridge', up: true }); window.stops = 0; window.realFinish = finish; window.finish = () => stops++; 0`); await state('world', 'afoot');
const mid = async id => JSON.parse(await js(`(() => { const r = $('${id}').getBoundingClientRect(); return JSON.stringify([r.x + r.width / 2, r.y + r.height / 2]); })()`));
await put(1, ...await mid('menu')); await lift(1); await sleep(300); check('the crest opens the menu', await js(`!$('sheet').hidden`), 0);
for (const id of ['stop', 'back', 'sound']) check(id + ' is on the screen and on top', await js(`(() => { const r = $('${id}').getBoundingClientRect(), e = document.elementFromPoint(r.x + r.width / 2, r.y + r.height / 2); return !!e && $('${id}').contains(e) && r.bottom <= innerHeight; })()`), JSON.stringify(await mid(id)));
await put(1, ...await mid('stop')); await lift(1); await sleep(300); check('first tap asks', await js(`$('stop').textContent`) === 'Save and stop', await js(`$('stop').textContent`));
// Back on Android.
const back = () => js(`!dispatchEvent(new Event('primordia-back', { cancelable: true }))`); await heard();
check('Back closes the menu first', await back() && await js(`$('sheet').hidden`) && !(await heard()).length, 0);
check('then is Escape', await back(), 0); m = await heard(); check('in the game', JSON.stringify(m).includes('256'), m);
check('and leaves the app from the start screen', await js(`(() => { $('start').hidden = false; const r = dispatchEvent(new Event('primordia-back', { cancelable: true })); $('start').hidden = true; return r; })()`), 0);
await js(`receive({ v: 1, t: 'bridge', up: false })`); await sleep(50);
check('no controls without the game', await js(`$('touch').hidden`), 0);
if (process.argv[2]) writeFileSync(process.argv[2], all.map(o => JSON.stringify(o)).join('\n') + '\n');
console.log(failed ? `${failed} failed` : 'all passed'); await close(); process.exit(failed ? 1 : 0);
