// Pictures of every screen of the phone page at phone sizes, without a Mac app: node --experimental-websocket shots.mjs <folder> [game picture.png]
import { mkdirSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { open, sleep } from './browser.mjs';
const [out, game] = process.argv.slice(2); mkdirSync(out, { recursive: true });
const { cmd, js, url, close } = await open(game);
const play = `wanted = true; $('start').hidden = true; video.poster = 'game.png'; showState({state:'playing'}); $('s1').textContent='52 ms'; $('s2').textContent='58'; $('s3').textContent='0.7'; $('s4').textContent='2442 x 1290, 12.1 Mbps, exact'; $('qrow').hidden=false;`;
const named = { heavy: 'Heavy move', evade: 'Evade (tap to sidestep, hold to brace)', ability1: 'Ability 1 (Lunge)', ability2: 'Ability 2 (Roar)', ability3: 'Ability 3 (Dash)', style_ability: 'Play-style ability', actions: 'Action wheel (hold)', journal: 'Journal',
  boost: 'Boost a ship', cut_throttle: "Cut a ship's throttle", look_around: 'Look around without steering', dock: 'Dock with a ship, or undock', ship_power: 'Ship power, play for a city', give_up: 'Give up while downed (hold)' };
const bridge = (kind, ctx, typing = false) => `controls.bridge(true); controls.receive(${JSON.stringify({ t: 'hello', keys: Object.entries(named).map(([k, name]) => ({ id: 'key.primordia.' + k, name })) })}); controls.receive(${JSON.stringify({ t: 'state', kind, ctx, typing, gui: { w: 427, h: 240 } })});`;
const screens = {
  start: `climb = 0.02; place();`, startnamed: `climb = 0.02; place(); player = 'TidePool_7'; showWho();`, naming: `climb = 0.02; place(); $('shared').click();`, taken: `refused('Someone is already playing as Sky. Choose another name.');`, full: `refused('The Mac is full: 3 people are playing. Try again later.');`,
  online: play + bridge('world', 'afoot') + `receive({ v: 1, t: 'players', online: ['TidePool_7', 'Bea', 'Sixteen_Letters1'] }); $('menu').click();`,
  sharedstart: `mode = 'shared'; wanted = true; $('start').hidden = true; showState({state:'starting', step:'world', elapsed: 7, usual: 60});`,
  starting: `wanted = true; $('start').hidden = true; showState({state:'starting', elapsed: 7, usual: 13}); climb = 0.54; place();`,
  unreachable: `wanted = true; $('start').hidden = true; pc = null; misses = 3; const f = connect; connect = () => {}; lost();`,
  failed: `wanted = true; $('start').hidden = true; showState({state:'failed', text:'Another game is open on the Mac. Close it there first.'});`,
  closed: `wanted = true; $('start').hidden = true; showState({state:'closed'});`,
  holduse: play + bridge('world', 'afoot') + `controls.receive({ t: 'hello', caps: ['world_ptr', 'dig', 'hold_use'], keys: [] }); controls.nextAim(); showControls(); $('csheet').hidden = false;`,
  digging: play + bridge('world', 'afoot') + `controls.receive({ t: 'hello', caps: ['world_ptr', 'dig'], keys: [] }); controls.nextAim(); document.getElementById('ring').style.cssText = 'left:60%;top:56%;--dug:0.5'; document.getElementById('ring').className = 'dig';`,
  tapscheme: play + bridge('world', 'afoot') + 'controls.nextAim();', arrows: play + bridge('world', 'afoot') + 'controls.nextAim(); controls.nextWalk();', moving: play + bridge('world', 'afoot') + 'controls.arrange();', schemes: play + bridge('world', 'afoot') + `$('menu').click(); $('tocontrols').click();`,
  afoot: play + bridge('world', 'afoot'), rearing: play + bridge('world', 'afoot') + `controls.receive({ t: 'hello', caps: ['world_ptr', 'hold_use', 'buttons'], keys: [${['heavy', 'evade', 'ability1', 'ability2', 'ability3', 'style_ability', 'stance', 'actions', 'journal'].map(k => `{ id: 'key.primordia.${k}', name: '${named[k] || k}' }`).join()}, { id: 'key.primordia.lookout', name: 'Rear up' }] }); controls.nextAim(); controls.receive({ t: 'state', kind: 'world', ctx: 'afoot', slot: 0, gui: { w: 427, h: 240 }, buttons: { 'key.primordia.lookout': { on: true, lit: true } } });`, helm: play + bridge('world', 'helm'), downed: play + bridge('world', 'downed'), screen: play + bridge('container', null, true), controlsmenu: play + bridge('world', 'afoot') + `$('menu').click();`,
  weak: play + bridge('world', 'afoot') + `$('weak').hidden = false;`, runkey: play + bridge('world', 'afoot') + `$('runkey').click();`, controlsheet: play + bridge('world', 'afoot') + `showControls(); $('csheet').hidden = false;`,
  playing: play, menu: play + `$('menu').click();`, asking: play + `$('menu').click(); $('stop').click();`, stopped: `finish('Your Mac is saving your world', 'Play again');`,
};
const sizes = { 'iphone-844x390': [844, 390, 3, 47, 47, 0, 21], 'iphone-932x430': [932, 430, 3, 59, 59, 0, 21], 'iphone-portrait': [390, 844, 3, 0, 0, 47, 34], 'safari-bars-844x320': [844, 320, 3, 47, 47, 0, 21], 'android-740x360': [740, 360, 2, 0, 24, 0, 0], 'android-portrait': [360, 740, 2, 0, 0, 24, 0] };
const only = (process.env.ONLY || '').split(',').filter(Boolean);
for (const [size, [w, h, dpr, left, right, top, bottom]] of Object.entries(sizes)) {
  await cmd('Emulation.setDeviceMetricsOverride', { width: w, height: h, deviceScaleFactor: dpr, mobile: true });
  await cmd('Emulation.setSafeAreaInsetsOverride', { insets: { left, right, top, bottom } });
  for (const [name, code] of Object.entries(screens)) {
    if (only.length && !only.some(o => `${name}-${size}`.includes(o))) continue;
    await cmd('Page.navigate', { url }); await sleep(450); await js(code); await sleep(name === 'starting' ? 1100 : 250);
    writeFileSync(join(out, `${name}-${size}.png`), Buffer.from((await cmd('Page.captureScreenshot', { format: 'png' })).result.data, 'base64'));
    await js('localStorage.clear()');
  }
}
await close(); process.exit(0);
