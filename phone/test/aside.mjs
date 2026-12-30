// Back, Type and the crest on the game's screens: taps, drags and what lies beside them. node --experimental-websocket aside.mjs [picture.png]
import { open, sleep } from './browser.mjs';
const { cmd, js, url, close } = await open(process.argv[2]);
const set = async (w, h, a, ins = [0,0]) => { await cmd('Emulation.setDeviceMetricsOverride', { width: w, height: h, deviceScaleFactor: 2, mobile: true }); await cmd('Emulation.setTouchEmulationEnabled', { enabled: true, maxTouchPoints: 5 }); await cmd('Emulation.setSafeAreaInsetsOverride', { insets: { left: ins[0], right: ins[1], top: 0, bottom: 0 } }); await cmd('Page.navigate', { url }); await sleep(500);
  await js(`Object.defineProperty(video,'videoWidth',{value:${Math.round(a*1000)}});Object.defineProperty(video,'videoHeight',{value:1000}); window.sent=[]; channel={readyState:'open',send:s=>sent.push(JSON.parse(s).m)}; wanted=true; $('start').hidden=true; showState({state:'playing'}); controls.bridge(true); controls.receive({t:'hello',keys:[]}); controls.receive({t:'state',kind:'menu',ctx:null,typing:true,gui:{w:427,h:240}}); sent.length=0`); await sleep(200); };
const mid = async id => JSON.parse(await js(`(()=>{const r=$('${id}').getBoundingClientRect();return JSON.stringify([r.left+r.width/2,r.top+r.height/2])})()`));
const t = (type, x, y) => cmd('Input.dispatchTouchEvent', { type, touchPoints: type === 'touchEnd' ? [] : [{ x, y }] });
const sent = async () => js(`JSON.stringify(sent.splice(0).filter(m=>m&&(m.t==='press'||m.t==='ptr')))`); let bad = 0; const ok = (n, c, x = '') => { console.log(c ? 'ok ' : 'BAD', n, x); if (!c) bad++; };
await set(640, 360, 16/9);
let [x, y] = await mid('esc'); await t('touchStart', x, y); await t('touchEnd'); await sleep(200); let s = await sent(); ok('tap on the chip sends Escape once and no pointer', s === '[{"t":"press","code":256,"mods":0}]', s);
await t('touchStart', x, y); for (let i = 1; i <= 8; i++) await t('touchMove', x + 20 * i, y + 15 * i); await t('touchEnd'); await sleep(200); s = await sent(); ok('dragging sends nothing', s === '[]', s);
const at = await mid('esc'); ok('it moved', Math.hypot(at[0] - x - 160, at[1] - y - 120) < 6, at);
await set(640, 360, 16/9); const again = await mid('esc'); ok('and stays there after opening the page again', Math.hypot(at[0] - again[0], at[1] - again[1]) < 2, again);
[x, y] = again; await t('touchStart', x, y); await t('touchEnd'); await sleep(200); s = await sent(); ok('still works there', s.includes('256'), s);
[x, y] = await mid('menu'); await t('touchStart', x, y); await t('touchEnd'); await sleep(200); ok('the crest chip opens the menu', await js(`!$('sheet').hidden`));
await js(`$('back').click()`); 
// A game that says where its own buttons are.
await set(640, 360, 16/9); await js(`localStorage.clear()`); await set(640, 360, 16/9);
const say = busy => js(`controls.receive({t:'state',kind:'menu',screen:'nest',ctx:null,typing:true,busy:${JSON.stringify(busy)},gui:{w:427,h:240}})`), where = async () => [await mid('esc'), await mid('menu'), await mid('keys')];
const clear = (c, busy) => c.every(([x, y]) => busy.every(([a, b, w, h]) => x + 20 <= a * 640 || x - 20 >= (a + w) * 640 || y + 20 <= b * 360 || y - 20 >= (b + h) * 360)), apart = c => c.every((a, i) => c.every((b, k) => i === k || Math.abs(a[0] - b[0]) >= 40 || Math.abs(a[1] - b[1]) >= 40));
const left = [[0, 0.2, 0.4, 0.4], [0.9, 0.3, 0.1, 0.2]]; await say(left); let c = await where(); ok('chips keep off the listed buttons', clear(c, left) && apart(c), JSON.stringify(c));
const before = JSON.stringify(c), slid = [[0, 0.02, 0.4, 0.96]]; await say(slid); ok('they wait while a list slides', JSON.stringify(await where()) === before); await sleep(800); c = await where(); ok('then move off it', clear(c, slid) && apart(c), JSON.stringify(c));
await say([[0, 0, 1, 1]]); await sleep(800); c = await where(); ok('no room: the usual places', Math.abs(c[0][0] - 22) < 2 && Math.abs(c[0][1] - 151) < 3 && apart(c), JSON.stringify(c));
for (const ins of [[59,0],[0,59]]) { await set(932, 430, 1.893, ins); const r = await mid('esc'); ok('beside the picture, notch ' + (ins[0] ? 'left' : 'right'), r[0] < 59, r); await t('touchStart', ...r); await t('touchEnd'); await sleep(200); s = await sent(); ok('tap sends Escape', s === '[{"t":"press","code":256,"mods":0}]', s);
  await t('touchStart', 62, 80); await t('touchEnd'); await sleep(200); s = await sent(); ok('the picture right beside it still gets the tap', s.includes('"down"') && !s.includes('256'), s); }
await js(`controls.receive({t:'state',kind:'world',ctx:'afoot',typing:false,gui:{w:427,h:240}})`); ok('in the world Back is gone', await js(`$('esc').hidden`));
// The game shows two parts to pick from, in the world.
const all = async () => js(`JSON.stringify(sent.splice(0).filter(m=>m&&m.t!=='view').filter((m,i,a)=>!i||JSON.stringify(m)!==JSON.stringify(a[i-1])))`), card = '[[0.25,0.15,0.2,0.3],[0.55,0.15,0.2,0.3]]';
const world = (caps, more) => js(`controls.receive({t:'hello',keys:[],caps:${caps}}); controls.receive({t:'state',kind:'world',ctx:'afoot',typing:false,gui:{w:427,h:240}${more}}); sent.length=0`);
const tap = async (fx, fy) => { const p = JSON.parse(await js(`JSON.stringify(picture())`)); await t('touchStart', p.x + fx * p.w, p.y + fy * p.h); await sleep(60); await t('touchEnd'); await sleep(200); };
const views = async (caps, code) => { await js(`sent.length=0; controls.receive({t:'hello',keys:[],caps:${caps}}); ${code}`); return js(`JSON.stringify(sent.splice(0).filter(m=>m.t==='view').map(m=>m.card===true))`); };
ok('the page says it passes the taps on, after every hello', await views('["card"]', '') === '[true]' && await views('["card"]', '') === '[true]'); ok('and not to a game without it', await views('[]', '') === '[false]');
const sign = () => js(`$('weak').hidden=false; getComputedStyle($('weak')).visibility`); await world('["card"]', ',card:' + card); ok('no Weak connection sign over the parts', await sign() === 'hidden'); await world('["card"]', ''); ok('and it is back afterwards', await sign() === 'visible');
for (let i = 0; i < 4; i++) {
  if (i) ok('the new layout says so too', await js(`JSON.stringify(window.lastView||0)`) === 'true');
  const how = await js(`controls.aimName() + ', ' + controls.walkName()`);
  await world('["card","world_ptr"]', ',card:' + card); await tap(0.3, 0.3); s = await all(); ok(how + ': a tap on a part is a tap there', /^\[{"t":"ptr","p":"down","x":0.3,"y":0.3,"b":0},{"t":"ptr","p":"up","x":0.3,"y":0.3,"b":0}\]$/.test(s), s);
  await world('["world_ptr"]', ',card:' + card); await tap(0.3, 0.3); const no = await all(); await world('["card","world_ptr"]', ''); await tap(0.3, 0.3); s = await all(); ok('  without the cap, or the card, as before', no === s, s);
  await js(`sent.length=0; ${i % 2 ? 'controls.nextWalk()' : 'controls.nextAim()'}; window.lastView = sent.some(m=>m.t==='view'&&m.card)`);
}
console.log(bad ? bad + ' BAD' : 'all ok'); await close(); process.exit(0);
