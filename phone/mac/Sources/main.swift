import AppKit
import ScreenCaptureKit

let supportFolder: URL = {
    let u = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("Primordia Link")
    try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true); return u
}()
private let logFile: FileHandle? = {
    let u = FileManager.default.urls(for: .libraryDirectory, in: .userDomainMask)[0].appendingPathComponent("Logs/Primordia Link.log")
    if ((try? FileManager.default.attributesOfItem(atPath: u.path)[.size] as? Int) ?? 0) > 5_000_000 { try? FileManager.default.removeItem(at: u) }
    if !FileManager.default.fileExists(atPath: u.path) { FileManager.default.createFile(atPath: u.path, contents: nil) }
    let h = try? FileHandle(forWritingTo: u); _ = try? h?.seekToEnd(); return h
}()
private let logQ = DispatchQueue(label: "log"), stamp: DateFormatter = { let f = DateFormatter(); f.dateFormat = "MM-dd HH:mm:ss.SSS"; return f }()
func log(_ s: String) { let now = Date(); logQ.async { let l = "\(stamp.string(from: now)) \(s)\n"; try? logFile?.write(contentsOf: Data(l.utf8)); print(l, terminator: "") } }

final class AppDelegate: NSObject, NSApplicationDelegate, NSMenuDelegate {
    let synthetic = CommandLine.arguments.contains("--synthetic")
    let web = WebServer(), tail = Tailscale(), power = Power()
    lazy var standIn = StandInWindow()
    var info: Tailscale.Info?, session: Session?, sourceName = "", problem: String?
    var item: NSStatusItem!
    var signals: [DispatchSourceSignal] = []
    var webRoot: URL {
        if let i = CommandLine.arguments.firstIndex(of: "--web"), i + 1 < CommandLine.arguments.count { return URL(fileURLWithPath: CommandLine.arguments[i + 1]) }
        return Bundle.main.resourceURL!.appendingPathComponent("web")
    }
    var darkWanted: Bool {
        get { UserDefaults.standard.object(forKey: "darkWhileStreaming") as? Bool ?? true }
        set { UserDefaults.standard.set(newValue, forKey: "darkWhileStreaming") }
    }

    func applicationDidFinishLaunching(_ n: Notification) {
        log("start (synthetic=\(synthetic))")
        Power.restore() // left over from a crash
        for s in [SIGINT, SIGTERM, SIGHUP] {
            signal(s, SIG_IGN); let q = DispatchSource.makeSignalSource(signal: s, queue: .main)
            q.setEventHandler { NSApp.terminate(nil) }; q.resume(); signals.append(q)
        }
        item = NSStatusBar.system.statusItem(withLength: NSStatusItem.variableLength)
        let m = NSMenu(); m.delegate = self; item.menu = m; updateIcon()
        WebRTCTransport.setUpLogging()
        web.handler = { [weak self] r, done in DispatchQueue.main.async { self?.handle(r, done) } }
        web.start { [weak self] e in DispatchQueue.main.async { log("web: \(e)"); self?.problem = "Web server could not start"; self?.updateIcon() } }
        checkTailscale()
        Timer.scheduledTimer(withTimeInterval: 20, repeats: true) { [weak self] _ in self?.checkTailscale() }
        if !synthetic {
            if !CGPreflightScreenCaptureAccess() { CGRequestScreenCaptureAccess() }
            if !Input.allowed { Input.ask() }
        }
        log("permissions: screen recording=\(CGPreflightScreenCaptureAccess()) accessibility=\(Input.allowed)")
    }
    func applicationWillTerminate(_ n: Notification) {
        session?.end("app quit"); Power.restore(); tail.stop(); log("quit"); logQ.sync {}
    }

    func checkTailscale() {
        DispatchQueue.global().async { [self] in
            let i = Tailscale.info()
            DispatchQueue.main.async { [self] in
                let changed = i?.url != info?.url || i?.ip != info?.ip
                info = i
                guard let i else { tail.stop(); updateIcon(); return }
                web.hosts = ["localhost", "127.0.0.1", i.name, String(i.name.split(separator: ".")[0]), i.ip]
                if changed || !tail.publishing { tail.publish(i); log("address: \(i.url)") }
                updateIcon()
            }
        }
    }

    func handle(_ r: Request, _ done: @escaping (Response) -> Void) {
        switch (r.method, r.path) {
        case ("POST", "/api/offer"):
            // Requiring JSON makes browsers check with us before another site can send this.
            guard r.headers["content-type"]?.hasPrefix("application/json") == true else { return done(.text(415, "JSON only")) }
            guard let ip = info?.ip, let s = Session(bindAddress: ip, standIn: standIn, synthetic: synthetic) else { return done(.text(503, "Tailscale is not running on the Mac")) }
            if let old = session { old.send(["t": "replaced"]); old.end("another phone took over") }
            session = s
            s.onConnected = { [weak self] in self?.connected() }
            s.onSource = { [weak self] n in self?.sourceName = n; self?.updateIcon() }
            s.onEnded = { [weak self, weak s] _ in guard let self, let s, session === s else { return }; session = nil; disconnected() }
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

    func connected() {
        log("phone connected"); power.keepAwake(true)
        if darkWanted { power.dark(true) }
        updateIcon()
    }
    func disconnected() { power.dark(false); power.keepAwake(false); sourceName = ""; updateIcon() }

    // MARK: menu
    var status: String {
        if let problem { return problem }
        if info == nil { return "Tailscale is not running" }
        if !synthetic, !CGPreflightScreenCaptureAccess() { return "Needs Screen Recording permission" }
        if session?.connected == true { return "Phone connected: \(sourceName.isEmpty ? "starting" : sourceName)" }
        return "Ready, waiting for a phone"
    }
    func updateIcon() {
        let on = session?.connected == true
        item.button?.image = NSImage(systemSymbolName: on ? "iphone.radiowaves.left.and.right" : "iphone", accessibilityDescription: "Primordia Link")
        item.button?.toolTip = status
    }
    func menuNeedsUpdate(_ m: NSMenu) {
        m.removeAllItems()
        m.addItem(withTitle: status, action: nil, keyEquivalent: "")
        if !synthetic, !CGPreflightScreenCaptureAccess() { add(m, "Open Screen Recording Settings…", #selector(openRecording)) }
        if !synthetic, !Input.allowed { add(m, "Allow Touch Control (Accessibility)…", #selector(openAccess)) }
        m.addItem(.separator())
        if let i = info { m.addItem(withTitle: "Open on your phone: \(i.url)", action: nil, keyEquivalent: ""); add(m, "Copy Phone Address", #selector(copyAddress)) }
        let d = add(m, "Screen Dark While Streaming", #selector(toggleDark)); d.state = darkWanted ? .on : .off
        if session != nil { add(m, "Disconnect Phone", #selector(disconnect)) }
        m.addItem(.separator()); m.addItem(withTitle: "Quit Primordia Link", action: #selector(NSApplication.terminate(_:)), keyEquivalent: "q")
    }
    @discardableResult func add(_ m: NSMenu, _ t: String, _ a: Selector) -> NSMenuItem { let i = m.addItem(withTitle: t, action: a, keyEquivalent: ""); i.target = self; return i }
    @objc func copyAddress() { NSPasteboard.general.clearContents(); NSPasteboard.general.setString(info?.url ?? "", forType: .string) }
    @objc func toggleDark() { darkWanted.toggle(); if session?.connected == true { power.dark(darkWanted) } }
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
