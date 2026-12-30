// Tries the app on the emulator that adb sees, the way a friend's first start goes, against a pretend network (link/link_test.go,
// TestServe). Usage: node try.js <debug apk> <published apk, or -> <join page folder> <an older published apk>. Needs Node 22 (WebSocket) and adb, no packages.
// It reads the app's page through the web view's own debugging door, and keeps a picture of every step in shots/.
const {execFileSync, spawn} = require("child_process"), fs = require("fs"), http = require("http"), path = require("path");
const [debugApk, publishedApk, joinPage, olderApk] = process.argv.slice(2);
const APP = "dev.primordia.play", SHOTS = path.join(__dirname, "shots");
const adb = (...a) => execFileSync("adb", a, {encoding: "utf8", timeout: 240_000, maxBuffer: 1e8}).trim();
const sh = cmd => adb("shell", cmd);
const sleep = ms => new Promise(r => setTimeout(r, ms));
const log = (...a) => console.log(new Date().toISOString().slice(11, 19), ...a);

async function until(what, seconds, test) {
  const end = Date.now() + seconds * 1000;
  let last;
  for (;;) {
    try { last = await test(); if (last) return last; } catch (e) { last = e.message; }
    if (Date.now() > end) throw new Error(`${what}: not within ${seconds} s, last: ${JSON.stringify(last)}`);
    await sleep(500);
  }
}

function shot(name) {
  fs.mkdirSync(SHOTS, {recursive: true});
  fs.writeFileSync(path.join(SHOTS, name + ".png"), execFileSync("adb", ["exec-out", "screencap", "-p"], {maxBuffer: 1e8, timeout: 60_000}));
}

/** Runs a script in the page that `door` (an abstract socket on the phone) shows. */
async function evaluate(door, script, pick = () => true) {
  const port = door.startsWith("chrome") ? 9334 : 9333; // of its own, or a kept connection answers for the other
  adb("forward", "tcp:" + port, "localabstract:" + door);
  const page = (await (await fetch(`http://127.0.0.1:${port}/json`)).json()).find(p => p.type === "page" && pick(p));
  if (!page) throw new Error("no page");
  const ws = new WebSocket(`ws://127.0.0.1:${port}/devtools/page/${page.id}`);
  try {
    return await new Promise((done, fail) => {
      setTimeout(() => fail(new Error("the page did not answer")), 10_000);
      ws.onerror = () => fail(new Error("no way into the page"));
      ws.onopen = () => ws.send(JSON.stringify({id: 1, method: "Runtime.evaluate",
        params: {expression: script, awaitPromise: true, returnByValue: true, userGesture: true}}));
      ws.onmessage = m => {
        const {id, result} = JSON.parse(m.data);
        if (id !== 1) return;
        if (result.exceptionDetails) fail(new Error(result.exceptionDetails.exception?.description || result.exceptionDetails.text));
        else done(result.result.value);
      };
    });
  } finally { ws.close(); }
}
/** Forgets everything the app kept. The old window goes a moment later and would take a new start with it. */
const forget = () => sh(`pm clear ${APP}; sleep 4`);
const inApp = script => evaluate("webview_devtools_remote_" + sh(`pidof ${APP}`), script);

/** Taps an element of a page that fills the screen, with a finger rather than a script. */
async function tap(run, id, top = 0) {
  const [x, y] = await run(`(() => { const e = document.getElementById("${id}"); e.scrollIntoView({block: "center"}); const r = e.getBoundingClientRect();
    return [r.x + r.width / 2, r.y + r.height / 2].map(n => n * devicePixelRatio) })()`);
  sh(`input tap ${Math.round(x)} ${Math.round(y + top)}`);
}

/** Waits for one of the app's own screens, with its words drawn. */
async function screen(heading, seconds, words = "") {
  const seen = await until(`the screen "${heading}"`, seconds, async () => {
    const s = await inApp(`(() => { const t = id => { const c = document.getElementById(id); return {text: c.getAttribute("aria-label"), wide: c.width} };
      return {heading: t("heading"), words: t("words"), label: t("label"), button: !document.getElementById("act").hidden && !!document.getElementById("act").onclick} })()`);
    if (s.heading.text !== heading || !(s.words.text || "").includes(words)) throw new Error(JSON.stringify(s));
    return s;
  });
  if (seen.heading.wide < 20 || seen.words.wide < 20) throw new Error("words not drawn: " + JSON.stringify(seen));
  log("ok   screen:", heading, "|", seen.words.text, "|", seen.button ? "[" + seen.label.text + "]" : "no button");
  return seen;
}

const open = link => sh(link ? `am start -a android.intent.action.VIEW -d '${link}'` : `am start -n ${APP}/.PlayActivity`);

async function playing(seconds, name) {
  const s = await until("the picture and the touches", seconds, async () => {
    const s = await inApp(`(async () => { const v = document.getElementById("v"), n = () => v.getVideoPlaybackQuality().totalVideoFrames;
      const from = n(), at = performance.now(); await new Promise(r => setTimeout(r, 2000));
      const t = trips.slice(-40).sort((a, b) => a - b);
      const sound = [...(await pc.getStats()).values()].find(r => r.type === "inbound-rtp" && r.kind === "audio");
      return {wide: v.videoWidth, fps: Math.round((n() - from) * 1000 / (performance.now() - at)), trips: trips.length, touch: t[t.length >> 1], sound: sound && sound.packetsReceived,
        paused: v.paused, path: pc.iceConnectionState} })()`);
    if (!s.wide || s.fps < 5 || s.trips < 20 || !s.sound || s.paused) throw new Error(JSON.stringify(s));
    return s;
  });
  shot(name);
  log("ok   playing:", JSON.stringify(s));
}

/** A pretend network, with a stand-in for the owner's Mac on it. */
async function network() {
  const go = spawn("go", ["test", "-run", "TestServe", "-v", "-timeout", "0", "."], {cwd: path.join(__dirname, "../link"), detached: true,
    env: {...process.env, LINK_SERVE: "60m", LINK_PICTURE: process.env.LINK_PICTURE || "size=640x360:rate=30"}});
  let said = "";
  go.stdout.on("data", d => said += d); go.stderr.on("data", d => said += d);
  process.on("exit", () => { try { process.kill(-go.pid); } catch {} });
  await until("the pretend network", 300, () => /primordia:\/\//.test(said) || (() => { throw new Error(said.slice(-300)) })());
  const ports = [...said.matchAll(/adb reverse tcp:(\d+)/g)].map(m => m[1]);
  return {control: said.match(/primordia\.control (\S+)/)[1], invite: said.match(/'(primordia:[^']+)'/)[1], reverse: () => ports.forEach(p => adb("reverse", `tcp:${p}`, `tcp:${p}`))};
}

function serveJoinPage() {
  const TYPES = {".html": "text/html", ".png": "image/png", ".apk": "application/vnd.android.package-archive"};
  const server = http.createServer((q, r) => {
    const f = path.join(joinPage, path.basename(q.url.split("?")[0]) || "index.html");
    if (!fs.existsSync(f)) { r.statusCode = 404; return r.end(); }
    r.setHeader("Content-Type", TYPES[path.extname(f)] || "text/plain"); r.end(fs.readFileSync(f));
  }).listen(8099, "127.0.0.1");
  adb("reverse", "tcp:8099", "tcp:8099");
  return server;
}

async function main(net) {
  const android = sh("getprop ro.build.version.release"), view = sh("dumpsys webviewupdate | grep -m1 'Current WebView package'").replace(/.*: /, "");
  log(`Android ${android}, web view ${view}`);
  const tooOld = Number(view.match(/, (\d+)\./)[1]) < 90;
  sh("svc power stayon true; settings put system accelerometer_rotation 0; settings put system user_rotation 0; input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; settings put secure immersive_mode_confirmations confirmed");
  net.reverse();
  const dead = net.invite.replace(/k=[^&]+/, "k=tskey-auth-spent");
  sh(`setprop debug.primordia.control ${net.control}`);

  adb("logcat", "-c");
  adb("install", "-r", debugApk);
  forget();
  log("ok   installed");
  open();
  await screen("Welcome", 60);
  await sleep(1500); shot("1-first-screen");
  sh("settings put system user_rotation 1"); await sleep(3000);
  await screen("Welcome", 10); shot("2-sideways");
  sh("settings put system user_rotation 0"); await sleep(3000);
  await tap(inApp, "act");
  await screen("Welcome", 15, "That isn't a Primordia invite");

  if (tooOld) {
    open(net.invite);
    await screen("Update needed", 20);
    await sleep(1000); shot("3-update-needed");
    return;
  }

  open(dead);
  await screen("Invite needed", 60);
  await sleep(1000); shot("3-spent-invite");
  // The invite goes in by the button, from the phone's clipboard.
  await inApp(`(() => { const t = document.createElement("textarea"); t.value = ${JSON.stringify(net.invite)}; document.body.append(t); t.select();
    const done = document.execCommand("copy"); t.remove(); if (!done) throw new Error("not copied") })()`);
  await tap(inApp, "act");
  await playing(90, "4-joined-by-pasting");

  sh(`am force-stop ${APP}`);
  open();
  await playing(60, "5-opened-again");

  // Nobody answers at first, and Try again helps once somebody does.
  forget(); sh("setprop debug.primordia.control http://127.0.0.1:9");
  open(net.invite);
  await screen("Finding the game", 20);
  await screen("Still looking", 40);
  await sleep(1000); shot("6-still-looking");
  sh(`setprop debug.primordia.control ${net.control}`);
  await tap(inApp, "act");
  await playing(90, "7-joined-by-trying-again");

  // The computer sleeps: the phone joins, and nobody answers there.
  forget();
  open(net.invite.replace(/c=[^&]+/, "c=100.64.0.99:8081"));
  await screen("No answer", 60, "off or asleep");
  await sleep(1000); shot("8-computer-asleep");
  await tap(inApp, "act");
  await screen("Finding the game", 10);
  await screen("No answer", 60);

  // The whole way in from the join page, in Chrome.
  if (sh("pm list packages com.android.chrome")) {
    net.page ||= serveJoinPage();
    forget(); sh(`pm grant com.android.chrome android.permission.POST_NOTIFICATIONS 2>/dev/null; am set-debug-app --persistent com.android.chrome; echo 'chrome --disable-fre --no-default-browser-check --no-first-run' > /data/local/tmp/chrome-command-line`);
    const [, c, k] = net.invite.match(/c=([^&]+)&k=([^&]+)/);
    sh(`am start -n com.android.chrome/com.google.android.apps.chrome.Main -a android.intent.action.VIEW -d 'http://localhost:8099/#c=${c}&k=${k}'`);
    const inChrome = script => evaluate("chrome_devtools_remote", script, p => p.url.includes(":8099"));
    await until("the join page", 60, () => inChrome(`!document.getElementById("join").hidden`));
    await inChrome(`document.getElementById("name").value = "Mia"`);
    await sleep(2000); shot("9-join-page");
    // Chrome's own bar is above the page. How high it is, one touch that does nothing tells.
    await inChrome(`addEventListener("click", e => { e.preventDefault(); e.stopImmediatePropagation(); window.touchedAt = e.clientY * devicePixelRatio }, {capture: true, once: true})`);
    sh("input tap 540 1000");
    await until("the test touch", 10, () => inChrome(`window.touchedAt > 0`));
    const top = 1000 - await inChrome(`window.touchedAt`);
    log("     Chrome's bar:", top);
    await tap(inChrome, "open", top);
    await sleep(3000); shot("10-after-join");
    await playing(90, "11-joined-from-the-page");
  } else log("skip no Chrome on this phone");
  log("ok   no crash:", !/FATAL EXCEPTION[\s\S]*primordia/.test(adb("logcat", "-d", "-b", "crash")));
}

/** The very file friends download, put over an older one as an update. It only knows the real network, where nothing is asked of it, so: does it open? */
async function published() {
  if (publishedApk === "-") return;
  adb("uninstall", APP);
  const version = () => sh(`dumpsys package ${APP} | grep -m1 versionName`).trim();
  try { adb("install", olderApk); } catch (e) { log("skip the published app does not fit this emulator:", String(e.stderr || e.message).slice(0, 200)); return; }
  const before = version();
  open(); await sleep(8_000);
  adb("install", "-r", publishedApk);
  open(); await sleep(20_000); shot("12-published-app");
  log("ok   published app runs, process", sh(`pidof ${APP}`), "updated from", before, "to", version(), "(see the picture for its words)");
}

/** A phone just started restarts Google's own services once, and Android stops every app that was using them. */
const takenAlong = () => new RegExp(`Killing \\d+:${APP}/.*in dying proc com\\.google\\.`).test(adb("logcat", "-d"));

(async () => {
  const net = await network();
  try { await main(net); } catch (e) {
    if (!takenAlong()) throw e;
    log("again: Android restarted Google's services and stopped the app with them,", e.message);
    await main(net);
  }
  await published();
})().then(() => { log("PASSED"); process.exit(0); }, e => {
  log("FAILED", e.message);
  try { shot("failed"); } catch {}
  try { console.log(adb("logcat", "-d").split("\n").filter(l => /primordia|chromium|AndroidRuntime|DEBUG  /.test(l)).slice(-60).join("\n")); } catch {}
  process.exit(1);
});
