// Opens the page as the app's web view would and reports what arrived. node watch.js <url> <seconds> <screenshot>
const {chromium} = require("playwright");
(async () => {
  const [url, seconds, shot] = process.argv.slice(2);
  const browser = await chromium.launch({args: ["--autoplay-policy=no-user-gesture-required"]})  /* as the app's web view is set */;
  const page = await browser.newPage({viewport: {width: 1280, height: 720}});
  page.on("console", m => console.error("page:", m.text()));
  page.on("pageerror", e => console.error("page error:", e.message));
  await page.goto(url);
  await page.waitForFunction(() => window.pc && pc.connectionState === "connected", null, {timeout: 20000}).catch(() => {});
  const stats = () => page.evaluate(async () => {
    const all = [...(await pc.getStats()).values()];
    const video = all.find(s => s.type === "inbound-rtp" && s.kind === "video") || {};
    const audio = all.find(s => s.type === "inbound-rtp" && s.kind === "audio") || {};
    const pair = all.find(s => s.type === "candidate-pair" && s.nominated && s.state === "succeeded") || {};
    const local = all.find(s => s.id === pair.localCandidateId) || {}, remote = all.find(s => s.id === pair.remoteCandidateId) || {};
    const trips = window.trips.slice().sort((a, b) => a - b);
    return {state: pc.connectionState, at: performance.now(), frames: video.framesDecoded || 0, dropped: video.framesDropped,
      width: video.frameWidth, bytes: video.bytesReceived || 0, lost: video.packetsLost, packets: video.packetsReceived,
      audioPackets: audio.packetsReceived || 0, audioEnergy: audio.totalAudioEnergy || 0,
      trips: trips.length, tripMedian: trips[trips.length >> 1], tripWorst: trips[trips.length - 1],
      local: local.candidateType, relayProtocol: local.relayProtocol, localAddress: local.address, remote: remote.address, page: location.pathname};
  });
  const a = await stats();
  await page.waitForTimeout(seconds * 1000);
  const b = await stats();
  if (shot) await page.screenshot({path: shot});
  const s = (b.at - a.at) / 1000;
  console.log(JSON.stringify({...b, fps: (b.frames - a.frames) / s, mbps: (b.bytes - a.bytes) * 8 / s / 1e6}));
  await browser.close();
})().catch(e => { console.error(e); process.exit(1); });
