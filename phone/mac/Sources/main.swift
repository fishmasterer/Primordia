import AppKit
import ScreenCaptureKit
import ServiceManagement

/// A test copy that can run next to the normal app: own port, address, log and settings.
let isDev = CommandLine.arguments.contains("--dev")
/// Tests with several games at once: a dev copy for one game (its process) on one port, reached on this Mac only and not published.
let seat: (pid: pid_t, port: UInt16)? = {
    let e = ProcessInfo.processInfo.environment
    guard isDev, let p = pid_t(e["PRIMORDIA_GAME_PID"] ?? ""), let w = UInt16(e["PRIMORDIA_PORT"] ?? "") else { return nil }
    return (p, w)
}()
/// Real games but the test picture in place of theirs: tests everything else with an unsigned dev copy, which needs no permissions.
let blind = isDev && ProcessInfo.processInfo.environment["PRIMORDIA_BLIND"] != nil
let appName = isDev ? "Primordia Link Dev" : "Primordia Link"
let settings = isDev ? UserDefaults(suiteName: "local.primordia.link.dev")! : UserDefaults.standard

let supportFolder: URL = {
    let u = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent(appName)
    try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true); return u
}()
private let logFile: FileHandle? = {
    let u = FileManager.default.urls(for: .libraryDirectory, in: .userDomainMask)[0].appendingPathComponent("Logs/\(appName).log")
    if ((try? FileManager.default.attributesOfItem(atPath: u.path)[.size] as? Int) ?? 0) > 5_000_000 { try? FileManager.default.removeItem(at: u) }
    if !FileManager.default.fileExists(atPath: u.path) { FileManager.default.createFile(atPath: u.path, contents: nil) }
    let h = try? FileHandle(forWritingTo: u); _ = try? h?.seekToEnd(); return h
}()
private let logQ = DispatchQueue(label: "log"), stamp: DateFormatter = { let f = DateFormatter(); f.dateFormat = "MM-dd HH:mm:ss.SSS"; return f }()
func log(_ s: String) { let now = Date(); logQ.async { let l = "\(stamp.string(from: now)) \(s)\n"; try? logFile?.write(contentsOf: Data(l.utf8)); print(l, terminator: ""); if isDev { fflush(stdout) } } }

/// One player: a game, and the phone that plays it while it is connected.
final class Seat {
    let game: Game?; var session: Session?, phone = "", source = "", leftAt = Date()
    init(_ g: Game?) { game = g }
    /// Nil for the one who plays alone.
    var name: String? { (game as? SharedGame)?.name }
    var connected: Bool { session?.connected == true }
}

final class AppDelegate: NSObject, NSApplicationDelegate, NSMenuDelegate {
    let synthetic = CommandLine.arguments.contains("--synthetic"), testWindow = CommandLine.arguments.contains("--test-window")
    let web = WebServer(), tail = Tailscale(), power = Power()
    lazy var standIn = StandInWindow()
    /// The first is for playing alone and always there. The others are players in the shared world.
    lazy var seats = [Seat(synthetic || testWindow || seat != nil ? nil : Game())]
    var solo: Seat { seats[0] }
    /// As many as this Mac can draw; from the third on everybody's picture is softer.
    static let mostPlayers = 3
    var info: Tailscale.Info?, problem: String?
    var item: NSStatusItem!
    var signals: [DispatchSourceSignal] = []
    var streaming: Bool { seats.contains(where: \.connected) }
    var playing: Bool { seats.contains { $0.connected && !$0.source.isEmpty } }
    var webRoot: URL {
        if let i = CommandLine.arguments.firstIndex(of: "--web"), i + 1 < CommandLine.arguments.count { return URL(fileURLWithPath: CommandLine.arguments[i + 1]) }
        return Bundle.main.resourceURL!.appendingPathComponent("web")
    }

    func applicationDidFinishLaunching(_ n: Notification) {
        log("start (synthetic=\(synthetic) testWindow=\(testWindow) dev=\(isDev))")
        Brightness.restore("left over from last time")
        for s in [SIGINT, SIGTERM, SIGHUP] {
            signal(s, SIG_IGN); let q = DispatchSource.makeSignalSource(signal: s, queue: .main)
            q.setEventHandler { NSApp.terminate(nil) }; q.resume(); signals.append(q)
        }
        item = NSStatusBar.system.statusItem(withLength: NSStatusItem.variableLength)
        let m = NSMenu(); m.delegate = self; item.menu = m; updateIcon()
        WebRTCTransport.setUpLogging()
        web.handler = { [weak self] r, done in DispatchQueue.main.async { self?.handle(r, done) } }
        web.start { [weak self] e in DispatchQueue.main.async { log("web: \(e)"); self?.problem = "Another copy is already running"; self?.updateIcon() } }
        watch(solo)
        if solo.game != nil { // games left open by an earlier run of this app are closed in time too
            for g in Game.javaProcesses() where g.folder.hasPrefix(SharedGame.games.path + "/") {
                let n = (g.folder as NSString).lastPathComponent; if SharedGame.allowed(n) { newSeat(SharedGame.spelling(n)).game?.start() }
            }
        }
        power.watch()
        checkTailscale()
        // Also how it recovers when Tailscale or the network goes away and comes back.
        Timer.scheduledTimer(withTimeInterval: 10, repeats: true) { [weak self] _ in self?.checkTailscale() }
        Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in
            guard let self else { return }
            power.update(streaming: streaming)
            for s in seats { s.game?.tick(phone: s.connected, lastTouch: power.lastTouch) }
            seats.removeAll { s in
                guard s !== self.solo, s.session == nil else { return false }
                if case .failed? = s.game?.state { return true }
                return s.game?.state == .stopped
            }
        }
        if !synthetic, !blind {
            if !CGPreflightScreenCaptureAccess() { CGRequestScreenCaptureAccess() }
            if !Input.allowed { Input.ask() }
        }
        if isDev, let i = CommandLine.arguments.firstIndex(of: "--menu-picture"), i + 1 < CommandLine.arguments.count {
            DispatchQueue.main.asyncAfter(deadline: .now() + 5) { [self] in RunLoop.main.perform(inModes: [.common]) { self.pictureOfMenu(CommandLine.arguments[i + 1]) } }
        }
        log("permissions: screen recording=\(CGPreflightScreenCaptureAccess()) accessibility=\(Input.allowed)")
    }
    /// For checking the menu by eye (dev copies only): opens it, saves a picture of it, closes it.
    func pictureOfMenu(_ file: String) {
        Task.detached { [self] in
            try? await Task.sleep(nanoseconds: 1_500_000_000)
            do {
                let c = try await SCShareableContent.excludingDesktopWindows(true, onScreenWindowsOnly: true)
                guard let w = c.windows.filter({ $0.owningApplication?.processID == getpid() && $0.windowLayer >= 100 }).max(by: { $0.frame.height < $1.frame.height }) else { throw NSError(domain: "no menu window", code: 1) }
                let f = SCStreamConfiguration(); f.width = Int(w.frame.width * 2); f.height = Int(w.frame.height * 2)
                let i = try await SCScreenshotManager.captureImage(contentFilter: SCContentFilter(desktopIndependentWindow: w), configuration: f)
                try NSBitmapImageRep(cgImage: i).representation(using: .png, properties: [:])?.write(to: URL(fileURLWithPath: file)); log("menu picture saved")
            } catch { log("menu picture: \(error)") }
            await MainActor.run { item.menu?.cancelTracking() }
        }
        item.button?.performClick(nil)
    }
    func applicationWillTerminate(_ n: Notification) {
        for s in seats { s.session?.end("app quit") }; Brightness.restore("quit"); tail.stop(); log("quit"); logQ.sync {}
    }

    func checkTailscale() {
        DispatchQueue.global().async { [self] in
            let i = Tailscale.info()
            DispatchQueue.main.async { [self] in
                let changed = i?.url != info?.url || i?.ip != info?.ip
                if changed { log(i.map { "address: \($0.url)" } ?? "tailscale: not running, waiting for it") }
                info = i
                guard let i else { tail.stop(); updateIcon(); return }
                web.hosts = ["localhost", "127.0.0.1", i.name, String(i.name.split(separator: ".")[0]), i.ip]
                if seat == nil { if changed { tail.publish(i) } else { tail.keepUp() } }
                updateIcon()
            }
        }
    }

    func handle(_ r: Request, _ done: @escaping (Response) -> Void) {
        switch (r.method, r.path) {
        case ("POST", "/api/offer"):
            // Requiring JSON makes browsers check with us before another site can send this.
            guard r.headers["content-type"]?.hasPrefix("application/json") == true else { return done(.text(415, "JSON only")) }
            guard let ip = info?.ip else { return done(.text(503, "Tailscale is not running on the Mac")) }
            let j = (try? JSONSerialization.jsonObject(with: r.body)) as? [String: String] ?? [:], phone = String((j["phone"] ?? "").prefix(64))
            let place: Seat
            switch find(j, phone) { case .success(let p): place = p; case .failure(let no): return done(.text(409, no.why)) }
            guard let s = Session(bindAddress: ip, standIn: standIn, synthetic: synthetic, game: place.game) else { return done(.text(503, "Tailscale is not running on the Mac")) }
            if let old = place.session { old.send(["t": "replaced"]); old.end("another phone took over") }
            place.session = s; place.phone = phone; s.ceiling = ceiling
            s.onConnected = { [weak self] in guard let self else { return }; log("phone connected\(place.game?.tag ?? "")"); place.game?.retry(); share(); power.update(streaming: true); updateIcon() }
            s.onSource = { [weak self] n in place.source = n; self?.updateIcon() }
            s.onStop = { if place.game?.stays == false { place.game?.close("stopped from the phone") } }
            s.onEnded = { [weak self, weak s] _ in
                guard let self, let s, place.session === s else { return }
                place.session = nil; place.source = ""; place.leftAt = Date(); place.game?.cancelRestart(); share(); power.update(streaming: streaming); updateIcon()
            }
            s.transport.makeOffer { sdp in done(sdp.map { .json(["id": s.id, "sdp": $0]) } ?? .text(500, "Could not start")) }
        case ("POST", "/api/answer"):
            guard let j = try? JSONSerialization.jsonObject(with: r.body) as? [String: String], let s = seats.compactMap(\.session).first(where: { $0.id == j["id"] }), let a = j["sdp"], s.transport.accept(answer: a) else { return done(.text(400, "Bad answer")) }
            done(.json(["ok": true]))
        case ("GET", _), ("HEAD", _):
            let types = ["html": "text/html; charset=utf-8", "js": "text/javascript; charset=utf-8", "png": "image/png", "webmanifest": "application/manifest+json"]
            let name = r.path == "/" ? "index.html" : String(r.path.dropFirst())
            // Plain file names only, so nothing outside the folder can be asked for.
            guard name.range(of: #"^[A-Za-z0-9_-]+\.[a-z]+$"#, options: .regularExpression) != nil, let t = types[(name as NSString).pathExtension],
                  let d = try? Data(contentsOf: webRoot.appendingPathComponent(name)) else { return done(.text(404, "Not found")) }
            done(Response(type: t, body: d))
        default: done(.text(405, "Not allowed"))
        }
    }

    // MARK: players
    struct No: Error { let why: String }
    /// Whose game this phone wants, making a place in the shared world for somebody new.
    func find(_ j: [String: String], _ phone: String) -> Result<Seat, No> {
        guard j["mode"] == "shared", solo.game != nil else { return room(besides: solo).map { .failure($0) } ?? .success(solo) }
        guard let given = j["name"], SharedGame.allowed(given) else { return .failure(No(why: "A name has 3 to 16 letters, digits or underscores")) }
        // Names that differ only in capitals would be two players to the server, so the first spelling stays.
        let name = SharedGame.spelling(given)
        let known = seats.first { $0.name?.lowercased() == name.lowercased() }
        if let k = known, k.session != nil, k.phone != phone || phone.isEmpty { return .failure(No(why: "Someone is already playing as \(k.name ?? name). Choose another name.")) }
        if let no = room(besides: known) { return .failure(no) }
        return .success(known ?? newSeat(name))
    }
    /// Why another player does not fit, or nil. Games that nobody plays any more make way.
    func room(besides s: Seat?) -> No? {
        let others = seats.filter { $0 !== s && $0.session != nil }
        if others.count >= Self.mostPlayers { return No(why: "The Mac is full: \(Self.mostPlayers) people are playing. Try again later.") }
        // Stage Manager shrinks every window but the one in front, and those cannot be streamed.
        if !others.isEmpty, UserDefaults(suiteName: "com.apple.WindowManager")?.bool(forKey: "GloballyEnabled") == true { return No(why: "Someone is playing. For two at once, Stage Manager has to be off on the Mac.") }
        let open = seats.filter { $0 !== s && $0.game?.state != .stopped }
        if open.count >= Self.mostPlayers { open.filter { $0.session == nil }.min { $0.leftAt < $1.leftAt }?.game?.close("somebody else wants to play") }
        return nil
    }
    func newSeat(_ name: String) -> Seat {
        let taken = Set(seats.compactMap { ($0.game as? SharedGame)?.slot })
        let s = Seat(SharedGame(name: name, slot: (1...9).first { !taken.contains($0) }!)); seats.append(s); watch(s); return s
    }
    func watch(_ s: Seat) { s.game?.changed = { [weak self, weak s] in s?.session?.sendState(); self?.updateIcon() } }
    var ceiling: Level { seats.filter(\.connected).count >= Self.mostPlayers ? .balanced : .sharp }
    func share() { let c = ceiling; for s in seats { s.session?.ceiling = c } }

    // MARK: menu
    var canRecord: Bool { synthetic || blind || CGPreflightScreenCaptureAccess() }
    /// Why the game did not open, unless something is being played anyway.
    var gameProblem: String? { if !playing { for s in seats { if case .failed(let why)? = s.game?.state { return why } } }; return nil }
    var status: String {
        if let problem { return problem }
        if info == nil { return "Waiting for Tailscale" }
        if !canRecord { return "Screen Recording is off" }
        if gameProblem != nil { return "The game could not open" }
        let n = seats.filter(\.connected).count
        if n > 1 { return "\(n) phones are playing" }
        if n == 1 { return playing ? "Phone is playing" : "Phone connected" }
        return "Ready for your phone"
    }
    /// The smaller lines under the status.
    var details: [String] {
        var d: [String] = []
        if problem != nil { d.append("Quit this one and use the other") }
        else if info == nil { d.append("Open Tailscale on this Mac and sign in") }
        else if !canRecord { d.append("Turn it on so your phone can show the game") }
        for s in seats { if let g = gameStatus(s) { d.append(g.hasSuffix(".") ? String(g.dropLast()) : g) } }
        if Power.onBattery { d.append("On battery, this Mac may sleep while it waits") }
        return d
    }
    func gameStatus(_ s: Seat) -> String? {
        guard let game = s.game else { return nil }
        let its = s.name.map { "\($0)'s game" } ?? "The game"
        switch game.state {
        case .stopped: return s !== solo || seats.count > 1 ? nil : streaming ? "The game is closed" : problem == nil && info != nil && canRecord ? "The game opens when a phone connects" : nil
        case .starting: return game.step == "world" ? "The shared world is starting" : "\(its) is starting"
        case .closing: return "\(its) is saving and closing"
        case .failed(let why): return why
        case .running:
            guard let t = game.closesAt else { return "\(its) is open" }
            let m = Int((max(0, t.timeIntervalSinceNow) / 60).rounded(.up))
            return m > 1 ? "\(its) closes in \(m) minutes" : "\(its) closes in less than a minute"
        }
    }
    func updateIcon() {
        let stuck = problem != nil || info == nil || !canRecord
        let icon = (gameProblem != nil ? Crest.problem : streaming ? .playing : stuck ? .problem : .idle).image
        icon.accessibilityDescription = "\(appName): \(status)"
        item.button?.image = icon; item.button?.toolTip = "\(appName): \(status)"
    }
    func menuNeedsUpdate(_ m: NSMenu) {
        m.removeAllItems(); m.autoenablesItems = false
        let top = m.addItem(withTitle: status, action: nil, keyEquivalent: ""); top.isEnabled = false
        top.view = StatusHeader(crest: webRoot.appendingPathComponent("crest.png"), title: status, details: details)
        if !canRecord { add(m, "Open Screen Recording Settings…", #selector(openRecording)).image = Self.warning }
        if !synthetic, !Input.allowed { add(m, "Allow Touch Control…", #selector(openAccess)).image = Self.warning }
        if let i = info {
            m.addItem(.separator())
            addAddress(m, "Copy Phone Address", i.url, #selector(copyAddress)).toolTip = "Open this address in your phone's browser"
            addAddress(m, "Copy Number Address", i.numberURL, #selector(copyNumber)).toolTip = "Use this one if your phone cannot find the first"
        }
        let closable = seats.filter { $0.game?.state == .running && !$0.connected }, there = seats.filter { $0.session != nil }
        if !closable.isEmpty || !there.isEmpty { m.addItem(.separator()) }
        for s in there { add(m, s.name.map { "Disconnect \($0)" } ?? "Disconnect Phone", #selector(disconnect(_:))).representedObject = s }
        for s in closable { add(m, s.name.map { "Close \($0)'s Game Now" } ?? "Close Game Now", #selector(closeGame(_:))).representedObject = s }
        m.addItem(.separator())
        add(m, "Keep Screen Dark While Playing", #selector(toggleDark), Power.darkWhileStreaming)
        add(m, "Keep Screen Dark While Waiting", #selector(toggleWaiting), Power.darkWhileWaiting)
        if solo.game != nil {
            m.addItem(.separator())
            add(m, "Keep Game Running", #selector(toggleKeep), Game.keepRunning)
            let sub = NSMenu(); sub.autoenablesItems = false
            for n in [1, 5, 15, 30] { let i = add(sub, n == 1 ? "1 Minute" : "\(n) Minutes", #selector(setGrace(_:)), n == Game.graceMinutes); i.tag = n }
            let i = m.addItem(withTitle: "Close Game After Phone Leaves", action: nil, keyEquivalent: ""); i.submenu = sub; i.isEnabled = !Game.keepRunning
        }
        m.addItem(.separator())
        if !isDev { add(m, "Start at Login", #selector(toggleLogin), SMAppService.mainApp.status == .enabled) }
        add(m, "Quit \(appName)", #selector(quit)).keyEquivalent = "q"
    }
    static let warning = NSImage(systemSymbolName: "exclamationmark.triangle", accessibilityDescription: "Needs attention")
    /// The address sits under the title, so it can also be read and typed by hand.
    func addAddress(_ m: NSMenu, _ t: String, _ address: String, _ a: Selector) -> NSMenuItem {
        let i = add(m, t, a)
        if #available(macOS 14.4, *) { i.subtitle = address } else { i.title = "\(t) (\(address))" }
        return i
    }
    @discardableResult func add(_ m: NSMenu, _ t: String, _ a: Selector, _ on: Bool = false) -> NSMenuItem {
        let i = m.addItem(withTitle: t, action: a, keyEquivalent: ""); i.target = self; i.state = on ? .on : .off; return i
    }
    @objc func quit() { NSApp.terminate(nil) }
    @objc func copyAddress() { NSPasteboard.general.clearContents(); NSPasteboard.general.setString(info?.url ?? "", forType: .string) }
    @objc func copyNumber() { NSPasteboard.general.clearContents(); NSPasteboard.general.setString(info?.numberURL ?? "", forType: .string) }
    @objc func toggleDark() { Power.darkWhileStreaming.toggle(); power.update(streaming: streaming) }
    @objc func toggleWaiting() { Power.darkWhileWaiting.toggle(); power.update(streaming: streaming) }
    @objc func toggleKeep() { Game.keepRunning.toggle() }
    @objc func setGrace(_ i: NSMenuItem) { Game.graceMinutes = i.tag }
    @objc func closeGame(_ i: NSMenuItem) { (i.representedObject as? Seat)?.game?.close("from the menu") }
    @objc func toggleLogin() {
        do { if SMAppService.mainApp.status == .enabled { try SMAppService.mainApp.unregister() } else { try SMAppService.mainApp.register() } } catch { log("login item: \(error)") }
        log("login item: \(SMAppService.mainApp.status == .enabled ? "on" : "off")")
        if SMAppService.mainApp.status == .requiresApproval { SMAppService.openSystemSettingsLoginItems() }
    }
    @objc func disconnect(_ i: NSMenuItem) { let s = (i.representedObject as? Seat)?.session; s?.send(["t": "replaced"]); s?.end("disconnected from the menu") }
    @objc func openRecording() { NSWorkspace.shared.open(URL(string: "x-apple.systempreferences:com.apple.preference.security?Privacy_ScreenCapture")!) }
    @objc func openAccess() { Input.ask() }
}

if CommandLine.arguments.count > 2, CommandLine.arguments[1] == Guard.flag { Guard.run(Array(CommandLine.arguments.dropFirst(2))) }
if CommandLine.arguments.contains("--permissions") { print("recording=\(CGPreflightScreenCaptureAccess()) accessibility=\(Input.allowed)"); exit(0) }

let app = NSApplication.shared
let delegate = AppDelegate()
app.delegate = delegate
app.setActivationPolicy(.accessory) // menu bar only, no Dock icon
app.run()
