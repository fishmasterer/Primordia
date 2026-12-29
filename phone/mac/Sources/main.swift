import AppKit
import ScreenCaptureKit
import ServiceManagement

/// A test copy that can run next to the normal app: own port, address, log and settings.
let isDev = CommandLine.arguments.contains("--dev")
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
func log(_ s: String) { let now = Date(); logQ.async { let l = "\(stamp.string(from: now)) \(s)\n"; try? logFile?.write(contentsOf: Data(l.utf8)); print(l, terminator: "") } }

final class AppDelegate: NSObject, NSApplicationDelegate, NSMenuDelegate {
    let synthetic = CommandLine.arguments.contains("--synthetic"), testWindow = CommandLine.arguments.contains("--test-window")
    let web = WebServer(), tail = Tailscale(), power = Power()
    lazy var standIn = StandInWindow()
    lazy var game: Game? = synthetic || testWindow ? nil : Game()
    var info: Tailscale.Info?, session: Session?, sourceName = "", problem: String?
    var item: NSStatusItem!
    var signals: [DispatchSourceSignal] = []
    var streaming: Bool { session?.connected == true }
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
        game?.changed = { [weak self] in self?.session?.sendState(); self?.updateIcon() }
        power.watch()
        checkTailscale()
        // Also how it recovers when Tailscale or the network goes away and comes back.
        Timer.scheduledTimer(withTimeInterval: 10, repeats: true) { [weak self] _ in self?.checkTailscale() }
        Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in
            guard let self else { return }
            power.update(streaming: streaming); game?.tick(phone: streaming, lastTouch: power.lastTouch)
        }
        if !synthetic {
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
        session?.end("app quit"); Brightness.restore("quit"); tail.stop(); log("quit"); logQ.sync {}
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
                if changed { tail.publish(i) } else { tail.keepUp() }
                updateIcon()
            }
        }
    }

    func handle(_ r: Request, _ done: @escaping (Response) -> Void) {
        switch (r.method, r.path) {
        case ("POST", "/api/offer"):
            // Requiring JSON makes browsers check with us before another site can send this.
            guard r.headers["content-type"]?.hasPrefix("application/json") == true else { return done(.text(415, "JSON only")) }
            guard let ip = info?.ip, let s = Session(bindAddress: ip, standIn: standIn, synthetic: synthetic, game: game) else { return done(.text(503, "Tailscale is not running on the Mac")) }
            if let old = session { old.send(["t": "replaced"]); old.end("another phone took over") }
            session = s
            s.onConnected = { [weak self] in guard let self else { return }; log("phone connected"); game?.retry(); power.update(streaming: true); updateIcon() }
            s.onSource = { [weak self] n in self?.sourceName = n; self?.updateIcon() }
            s.onStop = { [weak self] in if !Game.keepRunning { self?.game?.close("stopped from the phone") } }
            s.onEnded = { [weak self, weak s] _ in
                guard let self, let s, session === s else { return }
                session = nil; sourceName = ""; game?.cancelRestart(); power.update(streaming: false); updateIcon()
            }
            s.transport.makeOffer { sdp in done(sdp.map { .json(["id": s.id, "sdp": $0]) } ?? .text(500, "Could not start")) }
        case ("POST", "/api/answer"):
            guard let j = try? JSONSerialization.jsonObject(with: r.body) as? [String: String], let s = session, j["id"] == s.id, let a = j["sdp"], s.transport.accept(answer: a) else { return done(.text(400, "Bad answer")) }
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

    // MARK: menu
    var status: String {
        if let problem { return problem }
        if info == nil { return "Waiting for Tailscale" }
        if !synthetic, !CGPreflightScreenCaptureAccess() { return "Needs the Screen Recording switch" }
        if streaming {
            if !sourceName.isEmpty { return "Phone is playing" }
            return game?.progress != nil ? "Phone connected, starting the game" : "Phone connected"
        }
        return "Ready for your phone"
    }
    var gameStatus: String? {
        guard let game else { return nil }
        switch game.state {
        case .stopped: return "Game: closed, opens when a phone connects"
        case .starting: return "Game: starting"
        case .closing: return "Game: saving and closing"
        case .failed(let why): return why
        case .running:
            guard let t = game.closesAt else { return "Game: open" }
            let s = max(0, t.timeIntervalSinceNow)
            return s > 60 ? "Game: closes in \(Int((s / 60).rounded(.up))) min" : "Game: closes in less than a minute"
        }
    }
    func updateIcon() {
        item.button?.image = NSImage(systemSymbolName: streaming ? "iphone.radiowaves.left.and.right" : info == nil || problem != nil ? "iphone.slash" : "iphone", accessibilityDescription: appName)
        item.button?.toolTip = "\(appName): \(status)"
    }
    func menuNeedsUpdate(_ m: NSMenu) {
        m.removeAllItems(); m.autoenablesItems = false
        note(m, status)
        if let g = gameStatus { note(m, g) }
        if Power.onBattery { note(m, "On battery: the Mac may sleep while waiting") }
        if !synthetic, !CGPreflightScreenCaptureAccess() { add(m, "Open Screen Recording Settings…", #selector(openRecording)) }
        if !synthetic, !Input.allowed { add(m, "Allow Touch Control…", #selector(openAccess)) }
        m.addItem(.separator())
        if let i = info { add(m, "Copy Phone Address (\(i.url))", #selector(copyAddress)) }
        if let i = info { add(m, "Copy Number Address (\(i.numberURL))", #selector(copyNumber)) }
        if session != nil { add(m, "Disconnect Phone", #selector(disconnect)) }
        if let game, game.state == .running, !streaming { add(m, "Close Game Now", #selector(closeGame)) }
        m.addItem(.separator())
        add(m, "Keep Screen Dark While Streaming", #selector(toggleDark), Power.darkWhileStreaming)
        add(m, "Keep Screen Dark While Waiting", #selector(toggleWaiting), Power.darkWhileWaiting)
        if game != nil {
            add(m, "Keep Game Running", #selector(toggleKeep), Game.keepRunning)
            let sub = NSMenu(); sub.autoenablesItems = false
            for n in [1, 5, 15, 30] { let i = add(sub, n == 1 ? "1 Minute" : "\(n) Minutes", #selector(setGrace(_:)), n == Game.graceMinutes); i.tag = n }
            let i = m.addItem(withTitle: "Close Game After Phone Leaves", action: nil, keyEquivalent: ""); i.submenu = sub; i.isEnabled = !Game.keepRunning
        }
        if !isDev { add(m, "Start at Login", #selector(toggleLogin), SMAppService.mainApp.status == .enabled) }
        m.addItem(.separator()); add(m, "Quit \(appName)", #selector(quit)).keyEquivalent = "q"
    }
    func note(_ m: NSMenu, _ t: String) { m.addItem(withTitle: t, action: nil, keyEquivalent: "").isEnabled = false }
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
    @objc func closeGame() { game?.close("from the menu") }
    @objc func toggleLogin() {
        do { if SMAppService.mainApp.status == .enabled { try SMAppService.mainApp.unregister() } else { try SMAppService.mainApp.register() } } catch { log("login item: \(error)") }
        log("login item: \(SMAppService.mainApp.status == .enabled ? "on" : "off")")
        if SMAppService.mainApp.status == .requiresApproval { SMAppService.openSystemSettingsLoginItems() }
    }
    @objc func disconnect() { session?.send(["t": "replaced"]); session?.end("disconnected from the menu") }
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
