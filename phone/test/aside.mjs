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
for (const ins of [[59,0],[0,59]]) { await set(932, 430, 1.893, ins); const r = await mid('esc'); ok('beside the picture, notch ' + (ins[0] ? 'left' : 'right'), r[0] < 59, r); await t('touchStart', ...r); await t('touchEnd'); await sleep(200); s = await sent(); ok('tap sends Escape', s === '[{"t":"press","code":256,"mods":0}]', s);
  await t('touchStart', 62, 80); await t('touchEnd'); await sleep(200); s = await sent(); ok('the picture right beside it still gets the tap', s.includes('"down"') && !s.includes('256'), s); }
await js(`controls.receive({t:'state',kind:'world',ctx:'afoot',typing:false,gui:{w:427,h:240}})`); ok('in the world Back is gone', await js(`$('esc').hidden`));
console.log(bad ? bad + ' BAD' : 'all ok'); await close(); process.exit(0);
