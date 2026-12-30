import AppKit
import AVFoundation

/// One connected phone: picks the source, encodes, sends, and handles what the phone sends back. Main queue unless noted.
final class Session {
    static let protocolVersion = 1
    let id = UUID().uuidString
    let transport: WebRTCTransport
    var onConnected: (() -> Void)?, onEnded: ((String) -> Void)?, onSource: ((String) -> Void)?, onStop: (() -> Void)?
    private(set) var connected = false

    private let standIn: StandInWindow, synthetic: Bool, game: Game?
    private var source: MediaSource?, target: Target?
    private let video = VideoEncoder(), audio = AudioEncoder(), input = Input(), bridge: Bridge
    private var level = Level.balanced, choice = "auto", shape: Double?, lines = 1200.0, resizes = 0
    private var poorFor = 0, goodFor = 0, patience = 10, wentUp = Date.distantPast, sentLast = 0
    private let encodeQ = DispatchQueue(label: "encode", qos: .userInteractive), audioQ = DispatchQueue(label: "audio.encode", qos: .userInteractive)
    private var last: (CVPixelBuffer, CMTime)? // encodeQ
    private var lastSent = CMTime.zero // encodeQ
    private var timer: Timer?, ticks = 0, switching = false, ended = false, hadGame = false
    private var lastHeard = Date(), hidden: Date?, lastKey = Date.distantPast

    // Counted on several queues, reported once a second.
    private let lock = NSLock()
    private var nCaptured = 0, nSent = 0, bytes = 0, encodeMs = 0.0, nAudio = 0, estimate = 0
    private var calm = 0
    private var backlog = Backlog(), beats: Timer?, held = false, nHeld = 0 // held: under the lock

    init?(bindAddress: String, beats: Bool, standIn: StandInWindow, synthetic: Bool, game: Game?) {
        guard let t = WebRTCTransport(bindAddress: bindAddress, beats: beats) else { return nil }
        bridge = Bridge(port: game?.bridgePort ?? Bridge.solo)
        transport = t; self.standIn = standIn; self.synthetic = synthetic; self.game = game
        t.onOpen = { [weak self] in DispatchQueue.main.async { self?.opened() } }
        t.onClose = { [weak self] in DispatchQueue.main.async { self?.end("connection closed") } }
        t.onMessage = { [weak self] d in DispatchQueue.main.async { self?.received(d) } }
        t.onKeyframeNeeded = { [weak self] in DispatchQueue.main.async { self?.keyframe() } }
        t.onBandwidth = { [weak self] b in guard let self else { return }; lock.lock(); estimate = b; lock.unlock() }
        t.onBeat = { [weak self] n in DispatchQueue.main.async { self?.backlog.back(n, at: Self.clock); self?.keepUp() } }
        video.output = { [weak self] d, pts in
            guard let self else { return }
            transport.sendVideo(d, at: pts.seconds)
            let ms = (CMClockGetTime(CMClockGetHostTimeClock()).seconds - pts.seconds) * 1000
            lock.lock(); nSent += 1; bytes += d.count; encodeMs += ms; lock.unlock()
        }
        audio?.output = { [weak self] d, t in
            guard let self else { return }
            transport.sendAudio(d, sampleTime: t)
            lock.lock(); nAudio += 1; bytes += d.count; lock.unlock()
        }
        // An offer nobody answers must not linger.
        DispatchQueue.main.asyncAfter(deadline: .now() + 20) { [weak self] in if let self, !connected { end("phone never connected") } }
    }

    private func opened() {
        guard !connected, !ended else { return }
        connected = true; lastHeard = Date(); onConnected?()
        standIn.onClick = { [weak self] p in self?.send(["t": "clicked", "x": p.x, "y": p.y]) }
        // Each side only hears what the other says, so either can be newer.
        bridge.onUp = { [weak self] up in self?.send(["t": "bridge", "up": up]) }
        bridge.onMessage = { [weak self] m in
            guard let self else { return }
            if m["t"] as? String == "state", let w = m["world"] as? Bool { judge(fence.see(world: w, screen: m["screen"] as? String ?? "", at: Date()), m["screen"] as? String ?? "") }
            send(["t": "game", "m": m])
        }
        pickSource()
        timer = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in self?.tick() }
        beats = Timer.scheduledTimer(withTimeInterval: 0.05, repeats: true) { [weak self] _ in
            guard let self else { return }
            transport.sendBeat(backlog.beat(at: Self.clock)); keepUp()
        }
    }
    private static var clock: Double { CMClockGetTime(CMClockGetHostTimeClock()).seconds }
    /// Twenty times a second. Whatever is sent while the link is stuck only waits in it, and everything after that comes late.
    private func keepUp() {
        guard !ended, backlog.judge(at: Self.clock, alive: Date().timeIntervalSince(lastHeard) < 1.5) else { return }
        let now = Self.clock, h = backlog.held; lock.lock(); held = h; lock.unlock()
        if h { nHeld += 1; return }
        // A hiccup only costs a few pictures. A longer one tells what the link can carry.
        let long = backlog.length(at: now), was = video.bitrate, part = backlog.share ?? 0.5
        if long > 0.25, part < 0.9 {
            calm = 0; video.setBitrate(max(floor, min(was, Int(Double(was) * 0.8 * part))))
            if choice == "auto" || choice == "sharp" { var l = level; while video.bitrate < least(l), let b = l.below { l = b }; if l != level { use(l, keep: true) } }
        }
        if long > 0.25 { log(String(format: "picture held for %.0f ms, %.0f%% got through, usual %.0f ms, target %d", long * 1000, part * 100, backlog.usual * 1000, video.bitrate / 1000)) }
        // Starting afresh, the phone stops asking for what got lost on the way.
        if long > 0.5 { video.requestKeyframe() }
        encodeQ.async { [weak self] in self?.repeatLast() }
    }
    private var isHeld: Bool { lock.lock(); defer { lock.unlock() }; return held }
    /// The least worth trying. The smallest picture still works with less.
    private var floor: Int { level == .saver ? 300_000 : 600_000 }

    func send(_ o: [String: Any]) {
        var m = o; m["v"] = Self.protocolVersion
        if let d = try? JSONSerialization.data(withJSONObject: m) { transport.sendMessage(d) }
    }

    /// Messages are JSON objects {"v":1,"t":"<type>",...}. Unknown types are ignored so older Macs survive newer pages.
    private func received(_ d: Data) {
        guard let m = try? JSONSerialization.jsonObject(with: d) as? [String: Any], m["v"] as? Int == Self.protocolVersion, let t = m["t"] as? String else { return }
        lastHeard = Date()
        func num(_ k: String) -> Double? { (m[k] as? Double).flatMap { $0.isFinite ? $0 : nil } }
        if t != "hidden", hidden == nil { bridge.away = false }
        switch t {
        case "hidden": // another app is in front on the phone, or its screen is off
            hidden = m["on"] as? Bool == true ? hidden ?? Date() : nil; bridge.away = hidden != nil
        case "ping":
            send(["t": "pong", "c": num("c") ?? 0, "s": Date().timeIntervalSince1970 * 1000])
            if let r = num("rtt"), let b = num("best"), let l = num("lost"), let n = num("received") { adapt(rtt: r, best: b, lost: l, received: n, fps: num("fps") ?? 0) }
        case "tap":
            guard fenced == .fine, let x = num("x"), let y = num("y"), var g = target else { return }
            if let f = Target.currentFrame(g.id) { g.frame = f }
            if let why = input.tap(x, y, in: g) { send(["t": "tapFailed", "why": why]) }
        case "move":
            guard fenced == .fine, let x = num("dx"), let y = num("dy"), abs(x) <= 1, abs(y) <= 1, var g = target else { return }
            if let f = Target.currentFrame(g.id) { g.frame = f }
            input.move(x, y, in: g)
        case "report": log("phone: \(m.filter { $0.key != "v" && $0.key != "t" }.sorted { $0.key < $1.key }.map { "\($0.key)=\($0.value)" }.joined(separator: " "))")
        case "game": if fenced == .fine, let g = m["m"] as? [String: Any] { bridge.pass(g) }
        case "picture":
            if let a = num("aspect"), a > 0, abs(min(max(a, 1.5), 2.3) - (shape ?? 0)) > 0.03 { shape = min(max(a, 1.5), 2.3); resizes = 0 }
            if let p = num("px") { let l = Self.lines(p); if l != lines { lines = l; resizes = 0 } }
            if let c = m["choice"] as? String, c != choice || !pictureAsked { pictureAsked = true; choice = c; patience = 10; use(wanted) } else { tellLevel() }
        case "quality": if let q = num("max") { choice = "old"; use(q < 2_000_000 ? .saver : .balanced) } // pages from before "picture"
        case "bye": end("phone left")
        case "stop": onStop?(); end("stopped from the phone")
        case "retry": hadGame = false; game?.retry(); game?.start()
        default: break
        }
    }

    private var fence = Fence(), fenced = Fence.Verdict.fine
    /// The player left the world: its game closes and the phone goes back to its start screen. A game somebody opened by hand is left alone.
    private func judge(_ v: Fence.Verdict, _ screen: String = "") {
        guard let game, game.ours, !ended else { return }
        if v != fenced { if v != .fine { bridge.letGo() }; fenced = v }
        guard v == .out else { return }
        log("fence\(game.tag): \(fence.entered ? "left the world" : "did not get into the world") (\(screen))")
        bridge.shut()
        send(["t": "left", "why": !fence.entered ? "failed" : screen == "DisconnectedScreen" ? "dropped" : "left"])
        game.close("the player left the world")
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { [weak self] in self?.end("the player left the world") }
    }
    /// Tells the phone what is going on: starting, playing, closed or failed.
    func sendState() {
        var m: [String: Any] = ["t": "state", "battery": Power.onBattery, "locked": Power.locked]
        if let s = game?.step { m["step"] = s }
        if source != nil { m["state"] = "playing" }
        else if let game {
            switch game.state {
            case .starting: m["state"] = "starting"; if let p = game.progress { m["elapsed"] = p.elapsed; m["usual"] = p.usual }
            case .running: m["state"] = "starting"
            case .closing: m["state"] = "closing"
            case .stopped: m["state"] = hadGame ? "closed" : "starting"
            case .failed(let why): m["state"] = "failed"; m["text"] = why
            }
        } else { m["state"] = "starting" }
        send(m)
    }

    private func keyframe() {
        guard Date().timeIntervalSince(lastKey) > 0.25 else { return }
        lastKey = Date(); video.requestKeyframe()
        encodeQ.async { [weak self] in self?.repeatLast() }
    }
    /// Screen capture sends nothing while the picture stands still, so resend the last frame when needed.
    private func repeatLast() {
        guard let (px, _) = last, !isHeld else { return }
        let now = CMClockGetTime(CMClockGetHostTimeClock())
        if (now - lastSent).seconds > 0.1 { lastSent = now; video.encode(px, now) }
    }
    /// Once a second, from the phone's ping: slow down when the link shows strain (replies getting slower, or lost packets),
    /// otherwise climb back. The browser's own estimate only follows what we send, so by itself it would drag a calm picture down.
    private func adapt(rtt: Double, best: Double, lost: Double, received: Double, fps: Double) {
        // A phone's radio naps while the picture stands still, and its replies are late then. That says nothing about the link.
        let strained = backlog.held || lost > max(3, received * 0.02) || rtt > max(best, backlog.usual.isFinite ? backlog.usual * 1000 : 0) + 100 && (received > 30 || sentLast > 20)
        lock.lock(); let est = estimate; lock.unlock()
        var b = video.bitrate
        if strained { b = min(b * 3 / 4, est > 0 ? est : b); calm = 0 } else { calm += 1; if calm > 2 { b = b * 11 / 10 } }
        b = min(max(b, floor), level.most)
        if strained { log(String(format: "link strained: rtt=%.0f best=%.0f lost=%.0f of %.0f, target %d", rtt, best, lost, received, b / 1000)) }
        if b != video.bitrate { video.setBitrate(b) }
        if choice == "auto" || choice == "sharp", source != nil { chooseLevel(strained: strained, fps: fps) }
    }
    /// Auto: a step softer when the link or the phone cannot keep up for a few seconds, a step sharper after a calm while.
    /// Sharp does the same, but holds on for longer: a small whole picture beats a big one in blocks.
    /// Each time sharper turns out too much, wait twice as long before the next try.
    private func chooseLevel(strained: Bool, fps: Double) {
        let b = video.bitrate, slow = sentLast > level.fps * 3 / 4 && fps > 0 && fps < Double(sentLast) * 0.7
        poorFor = b < least(level) || slow ? poorFor + 1 : 0
        if poorFor >= 4, let l = level.below {
            if Date().timeIntervalSince(wentUp) < 60 { patience = min(patience * 2, 240) }
            use(l)
        } else if let l = level.above, l.order <= ceiling.order {
            goodFor = !strained && !slow && b >= min(level.most, l.least * 3 / 2) ? goodFor + 1 : 0
            if goodFor >= patience { wentUp = Date(); use(l) }
        }
    }
    private func least(_ l: Level) -> Int { choice == "sharp" && l == .sharp ? l.least * 2 / 3 : l.least }
    private var pictureAsked = false
    /// The sharpest there is room for on the Mac, with everybody who is playing.
    var ceiling = Level.sharp {
        didSet {
            guard ceiling != oldValue else { return }
            resizes = 0 // the window's size goes with it
            if level.order > ceiling.order || choice != "auto" { use(wanted) }
        }
    }
    private var wanted: Level { let l = Level(rawValue: choice) ?? .sharp; return l.order > ceiling.order ? ceiling : l }
    private func tellLevel() { send(["t": "picture", "level": level.rawValue]) }
    /// `keep`: the bitrate is right as it is.
    private func use(_ l: Level, keep: Bool = false) {
        poorFor = 0; goodFor = 0
        if l != level { log("picture: \(l.rawValue) (\(choice))") }
        // Sharp needs more from its first picture on. The next strain takes it back if that was too much.
        level = l; if !keep { video.setBitrate(min(max(video.bitrate, l.least * 2), l.most)) }
        source?.set(l); tellLevel()
    }
    /// How many lines to draw for a phone with so many: the same, because the least bit of stretching on the phone makes every edge soft.
    /// But the game's menus grow in steps of 240 lines. Where the last step is far away they would come out small, so those phones get 1200.
    static func lines(_ px: Double) -> Double {
        guard px.isFinite, px >= 960, px <= 1330 else { return 1200 }
        return px / (px / 240).rounded(.down) <= 275 ? (px / 2).rounded() * 2 : 1200
    }
    /// The game's window takes the phone's shape. A point is two real lines on a Retina screen.
    /// 360 points are 720 lines: less to draw when the Mac has three games to run.
    private var points: Double { isDev ? Double(ProcessInfo.processInfo.environment["PRIMORDIA_POINTS"] ?? "") ?? usualPoints : usualPoints }
    private var usualPoints: Double { ceiling == .sharp ? lines / 2 : 360 }
    private func fitWindow(_ t: Target) -> Bool {
        guard let shape, bridge.up, !t.isStandIn, t.titleBar > 0, resizes < 3 else { return false }
        let w = (points * shape).rounded()
        guard abs(t.content.width - w) > 0.5 || abs(t.content.height - points) > 0.5 else { return false }
        resizes += 1; Input.resize(t.pid, to: CGSize(width: w, height: points + t.titleBar), slot: Int(game?.bridgePort ?? Bridge.solo) - Int(Bridge.solo))
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { [weak self] in self?.pickSource() }
        return true
    }

    private func pickSource() {
        guard !switching, !ended else { return }
        switching = true
        Task { @MainActor in
            defer { switching = false }
            if synthetic { if source == nil { await use(SyntheticSource(), nil, "Test picture (synthetic)") }; return }
            if blind, let game {
                if game.pid != nil, bridge.up { game.windowAppeared(); hadGame = true; if source == nil { await use(SyntheticSource(), nil, "Test picture (blind)") }; return }
                if source != nil { source?.stop(); source = nil; onSource?("") }
                if case .stopped = game.state, !hadGame { game.start() }
                return
            }
            do {
                var t = try await WindowSource.findGame(seat?.pid ?? game?.pid, only: seat != nil || game != nil)
                if let game {
                    if let t, t.pid == game.pid { game.windowAppeared() }
                    if t == nil {
                        // Nothing to show yet, or no longer. The phone shows the state instead.
                        if source != nil { source?.stop(); source = nil; target = nil; encodeQ.async { self.last = nil }; onSource?("") }
                        if case .stopped = game.state, !hadGame { game.start() }
                        // Stage Manager shrinks the game into its side strip when another app comes to the front.
                        if let pid = game.pid { Input.front(pid) }
                        return
                    }
                    hadGame = true
                } else if t == nil {
                    standIn.show()
                    let id = CGWindowID(standIn.window.windowNumber), w = standIn.window
                    if let f = Target.currentFrame(id) {
                        t = Target(id: id, pid: getpid(), name: "Test picture", isStandIn: true, frame: f, titleBar: w.frame.height - w.contentLayoutRect.height)
                    }
                } else { standIn.hide() }
                guard let t, !ended else { return }
                if fitWindow(t) { return }
                if source != nil, let o = target, o.id == t.id, o.frame.size == t.frame.size { return }
                if !t.isStandIn, seat == nil { Input.front(t.pid) }
                await use(WindowSource(t, level), t, t.name)
            } catch {
                log("capture: \(error)")
                send(["t": "problem", "text": "The Mac has not allowed screen recording for Primordia Link yet."])
            }
        }
    }
    @MainActor private func use(_ s: MediaSource, _ t: Target?, _ name: String) async {
        source?.stop(); source = nil
        s.onVideo = { [weak self] px, pts in
            guard let self else { return }
            lock.lock(); nCaptured += 1; lock.unlock()
            encodeQ.async { self.last = (px, pts); if pts > self.lastSent, !self.isHeld { self.lastSent = pts; self.video.encode(px, pts) } }
        }
        s.onAudio = { [weak self] a, at in self?.audioQ.async { self?.audio?.push(a, at: at) } }
        s.onStopped = { [weak self] why in DispatchQueue.main.async { log("capture stopped: \(why)"); self?.source = nil; self?.target = nil } }
        do {
            try await s.start()
            if ended { s.stop(); return }
            source = s; target = t; s.set(level); onSource?(name); send(["t": "source", "name": name, "test": t?.isStandIn ?? true, "quality": true])
        } catch { log("capture: could not start: \(error)"); send(["t": "problem", "text": "The Mac could not capture the window: \(error.localizedDescription)"]) }
    }

    private func tick() {
        let quiet = Date().timeIntervalSince(hidden ?? lastHeard)
        if quiet > 6 { end(hidden == nil ? "phone went quiet" : "phone put away"); return }
        if quiet > 2.5 { bridge.away = true }
        if game?.pid != nil || isDev && ProcessInfo.processInfo.environment["PRIMORDIA_BRIDGE"] != nil { bridge.connect() }
        ticks += 1
        judge(fence.verdict(at: Date()))
        if ticks % 2 == 0 || source == nil { pickSource() }
        sendState()
        encodeQ.async { [weak self] in
            guard let self else { return }
            if (CMClockGetTime(CMClockGetHostTimeClock()) - lastSent).seconds > 0.5 { repeatLast() }
        }
        lock.lock(); let c = nCaptured, s = nSent, b = bytes, e = encodeMs, a = nAudio
        sentLast = s; nCaptured = 0; nSent = 0; bytes = 0; encodeMs = 0; nAudio = 0; lock.unlock()
        let enc = s > 0 ? e / Double(s) : 0
        send(["t": "mac", "captured": c, "sent": s, "encodeMs": enc, "target": video.bitrate, "held": nHeld > 0 || backlog.held])
        nHeld = 0
        if ticks % 5 == 0 { log(String(format: "mac: captured=%d sent=%d audio=%d kbps=%d target=%d capture-to-sent=%.1fms bright=%.2f", c, s, a, b * 8 / 1000, video.bitrate / 1000, enc, Brightness.now ?? -1)) }
    }

    func end(_ why: String) {
        guard !ended else { return }
        ended = true; log("session ended: \(why)")
        bridge.onUp = nil; bridge.onMessage = nil; bridge.close()
        timer?.invalidate(); beats?.invalidate(); source?.stop(); source = nil; standIn.onClick = nil; standIn.hide()
        encodeQ.async { [video] in video.stop() }
        transport.close()
        onEnded?(why)
    }
}
