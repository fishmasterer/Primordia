import AppKit

/// A game that a phone plays, started when the phone connects and closed a while after it leaves. This one is for playing alone:
/// a separate Prism Launcher instance with its own worlds. `SharedGame` is one player's copy in the shared world.
/// Only a game this app started is ever closed. Main queue.
class Game {
    static let instance = "Primordia Phone"
    static var folder: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("PrismLauncher/instances/\(instance)")
    }
    static var installed: Bool { FileManager.default.fileExists(atPath: folder.appendingPathComponent("instance.cfg").path) }

    enum State: Equatable { case stopped, starting(Date), running, closing(Date), failed(String) }
    var state = State.stopped { didSet { if state != oldValue { log("game\(tag): \(state)"); changed?() } } }
    /// What sets one player's game apart from another's.
    var tag: String { "" }
    var workFolder: URL { Self.folder.appendingPathComponent("minecraft") }
    var bridgePort: UInt16 { Bridge.solo }
    /// The folder for copies of its worlds, nil when it has none of its own.
    var backups: URL? { Self.backups.appendingPathComponent("main") }
    static let backups = supportFolder.appendingPathComponent("Solo Backups")
    /// Something other than the game itself that is being waited for.
    var step: String?
    /// Seconds a start may take, and whether it stays open without a phone.
    var patience: Double { 240 }
    var stays: Bool { Self.keepRunning }
    /// Seconds it stays open after its phone left. It can be asked to come back until then.
    var grace: Double { Double(Self.graceMinutes) * 60 }
    var changed: (() -> Void)?
    private(set) var pid: pid_t?
    /// Opened by this app, not by hand.
    var ours: Bool { pid != nil && pid == ownedPid }
    private(set) var closesAt: Date?
    private var launchAgain = false, asked = 0

    // Remembered across app restarts, so a game started earlier is still recognised as ours.
    private var ownedPid: pid_t { get { pid_t(settings.integer(forKey: "startedGamePid" + tag)) } set { settings.set(Int(newValue), forKey: "startedGamePid" + tag) } }
    /// Seconds the last start took, for the progress shown on the phone.
    var usualKey: String { "startSeconds" }
    private var usual: Double { let t = settings.double(forKey: usualKey); return t > 0 ? t : 40 }
    static var graceMinutes: Int { get { max(1, settings.object(forKey: "graceMinutes") as? Int ?? 5) } set { settings.set(newValue, forKey: "graceMinutes") } }
    static var keepRunning: Bool { get { settings.bool(forKey: "keepGameRunning") } set { settings.set(newValue, forKey: "keepGameRunning") } }

    /// Finds the game's Java process by its working folder.
    func findProcess() -> pid_t? { Self.javaProcesses().first { $0.folder == workFolder.path }?.pid }
    static func javaProcesses() -> [(pid: pid_t, folder: String)] {
        var pids = [pid_t](repeating: 0, count: 8192)
        let n = proc_listallpids(&pids, Int32(pids.count * MemoryLayout<pid_t>.size))
        var all: [(pid_t, String)] = []
        for p in pids.prefix(Int(max(0, n))) where p > 0 { if let f = folder(of: p) { all.append((p, f)) } }
        return all
    }
    /// The folder a Java process works in, nil for any other.
    static func folder(of p: pid_t) -> String? {
        var i = proc_vnodepathinfo()
        guard Target.isJava(p), proc_pidinfo(p, PROC_PIDVNODEPATHINFO, 0, &i, Int32(MemoryLayout<proc_vnodepathinfo>.size)) > 0 else { return nil }
        return withUnsafePointer(to: &i.pvi_cdir.vip_path) { $0.withMemoryRebound(to: CChar.self, capacity: Int(MAXPATHLEN)) { String(cString: $0) } }
    }

    func start() {
        switch state {
        case .starting, .running: return
        case .closing: launchAgain = true; return
        case .stopped, .failed: break
        }
        closesAt = nil
        if let p = findProcess() { pid = p; state = .running; return }
        backUp() // it may have closed while this app was not there
        open()
    }
    func open() {
        guard Self.installed else { state = .failed("The \(Self.instance) game copy is missing on the Mac."); return }
        guard NSWorkspace.shared.urlForApplication(withBundleIdentifier: Self.prismID) != nil else { state = .failed("Prism Launcher is not installed on the Mac."); return }
        state = .starting(Date()); asked = 0
        // Straight into a world. The first time there is none yet.
        let saves = workFolder.appendingPathComponent("saves")
        if SoloWorld.latest(saves) == nil, let mod = SharedGame.mod() {
            step = "making"
            DispatchQueue.global(qos: .userInitiated).async { [weak self] in
                let problem = SoloWorld.make(saves, mod)
                DispatchQueue.main.async {
                    guard let self, case .starting = self.state else { return }
                    self.step = nil; if let problem { self.state = .failed(problem) } else { self.state = .stopped; self.open() }
                }
            }
            return
        }
        wasOpen = !NSRunningApplication.runningApplications(withBundleIdentifier: Self.prismID).isEmpty
        launch()
    }

    private static let prismID = "org.prismlauncher.PrismLauncher"
    private var wasOpen = false
    /// A second copy of Prism should hand the request to the one already open.
    private func launch() {
        listenForPhone()
        guard let prism = NSWorkspace.shared.urlForApplication(withBundleIdentifier: Self.prismID) else { return }
        let c = NSWorkspace.OpenConfiguration(); c.arguments = ["--launch", Self.instance] + (SoloWorld.latest(workFolder.appendingPathComponent("saves")).map { ["--world", $0] } ?? []); c.createsNewApplicationInstance = true; c.activates = false
        NSWorkspace.shared.openApplication(at: prism, configuration: c) { [weak self] _, e in
            if let e { DispatchQueue.main.async { self?.state = .failed("Prism Launcher did not open: \(e.localizedDescription)") } }
        }
    }
    /// Prism 9.4 on a Mac never hears that request, not even when just opened. Closing it and opening it again works.
    /// Only done when no game at all is running, and nobody is using Prism on the Mac.
    private func reopenPrism(_ lastTouch: Date) {
        wasOpen = false
        let open = NSRunningApplication.runningApplications(withBundleIdentifier: Self.prismID)
        if Self.anyJava() { state = .failed("Another game is open on the Mac. Close it there first."); return }
        if open.contains(where: \.isActive), Date().timeIntervalSince(lastTouch) < 120 { state = .failed("Someone is using Prism Launcher on the Mac. Quit it there first."); return }
        log("game\(tag): Prism is open and did not react, closing it and opening it again")
        open.forEach { $0.terminate() }
        waitForPrism(20)
    }
    /// Adds the mod's phone settings to this instance's own Java arguments. Done just before Prism opens, because it reads them then.
    private func listenForPhone() {
        let f = Self.folder.appendingPathComponent("instance.cfg")
        guard let old = try? String(contentsOf: f, encoding: .utf8) else { return }
        var lines = old.components(separatedBy: "\n"), args = ""
        let on = lines.contains("OverrideJavaArgs=true")
        if on, let l = lines.first(where: { $0.hasPrefix("JvmArgs=") }) { args = String(l.dropFirst(8)).trimmingCharacters(in: CharacterSet(charactersIn: "\"")) }
        args = (args.split(separator: " ").filter { !$0.hasPrefix("-Dprimordia.phone") }.map(String.init) + Bridge.javaArguments(bridgePort)).joined(separator: " ")
        lines.removeAll { $0.hasPrefix("JvmArgs=") || $0.hasPrefix("OverrideJavaArgs=") }
        guard let g = lines.firstIndex(of: "[General]") else { log("game\(tag): could not read instance.cfg, touch controls stay simple"); return }
        lines.insert(contentsOf: ["OverrideJavaArgs=true", "JvmArgs=\(args)"], at: g + 1)
        let new = lines.joined(separator: "\n")
        // Compared without order, so nothing is written when nothing changed.
        if Set(new.components(separatedBy: "\n")) != Set(old.components(separatedBy: "\n")) { try? new.write(to: f, atomically: true, encoding: .utf8); log("game\(tag): turned on the phone line to the game") }
    }
    private func waitForPrism(_ left: Int) {
        guard case .starting = state else { return }
        if NSRunningApplication.runningApplications(withBundleIdentifier: Self.prismID).isEmpty { launch(); return }
        guard left > 0 else { state = .failed("Prism Launcher on the Mac needs to be closed and opened again."); return }
        DispatchQueue.main.asyncAfter(deadline: .now() + 1) { [weak self] in self?.waitForPrism(left - 1) }
    }
    /// Any but the shared world's own, which Prism has nothing to do with.
    private static func anyJava() -> Bool { javaProcesses().contains { !$0.folder.hasPrefix(supportFolder.path) } }

    /// The first window of the game is on screen.
    func windowAppeared() {
        guard case .starting(let t) = state else { return }
        let s = Date().timeIntervalSince(t); settings.set(s, forKey: usualKey)
        log(String(format: "game%@: window after %.1f s", tag, s)); state = .running
    }
    var neverOpened: String { "The game did not open. Prism Launcher on the Mac may be asking something." }
    var progress: (elapsed: Double, usual: Double)? {
        if case .starting(let t) = state { return (Date().timeIntervalSince(t), usual) }
        return nil
    }

    /// Asks the game to quit the way Cmd-Q does, which saves the world.
    func close(_ why: String) {
        guard let p = pid, state == .running || progress != nil else { return }
        guard p == ownedPid else { log("game\(tag): not started by this app, left open"); return }
        log("game\(tag): closing (\(why))"); closesAt = nil; asked = 0; state = .closing(Date())
        if NSRunningApplication(processIdentifier: p)?.terminate() != true { kill(p, SIGTERM) }
    }

    /// Every second. `phone`: one is connected. `lastTouch`: when someone last used the Mac itself.
    func tick(phone: Bool, lastTouch: Date) {
        let alive = pid.map { kill($0, 0) == 0 } ?? false
        switch state {
        case .starting(let t):
            if pid == nil, let p = findProcess() { pid = p; ownedPid = p; log("game\(tag): process \(p)") }
            else if pid != nil, !alive { gone(.failed("The game stopped while starting.")) }
            else if pid == nil, wasOpen, Date().timeIntervalSince(t) > 6 { reopenPrism(lastTouch) }
            else if Date().timeIntervalSince(t) > patience { state = .failed(neverOpened) }
        case .running:
            if !alive { gone(.stopped); return }
            if phone || stays || pid != ownedPid { closesAt = nil; return }
            var from = closesAt ?? Date().addingTimeInterval(grace)
            // Someone is playing it at the Mac: wait until they have stopped.
            if NSWorkspace.shared.frontmostApplication?.processIdentifier == pid { from = max(from, lastTouch.addingTimeInterval(grace)) }
            if closesAt != from { closesAt = from; changed?() }
            if Date() >= from { close("no phone for \(Int(grace)) s") }
        case .closing(let t):
            if !alive { log(String(format: "game%@: closed after %.1f s", tag, Date().timeIntervalSince(t))); gone(.stopped); return }
            let s = Date().timeIntervalSince(t)
            if s > 60, asked == 0 { asked = 1; log("game\(tag): still open after 60 s, asking again (SIGTERM, still saves)"); kill(pid!, SIGTERM) }
            if s > 150, asked == 1 { asked = 2; log("game\(tag): HUNG after 150 s, forcing it to close (SIGKILL). The last moments may not be saved."); kill(pid!, SIGKILL) }
        case .stopped, .failed:
            if let p = findProcess() { pid = p; state = .running } // still open from before, or opened by hand
        }
    }
    private func gone(_ s: State) {
        pid = nil; ownedPid = 0; closesAt = nil; state = s
        backUp()
        if launchAgain { launchAgain = false; start() }
    }
    private func backUp() {
        guard let backups else { return }
        let tag = tag; SoloBackup.make(of: workFolder.appendingPathComponent("saves"), in: backups) { log("game\(tag): backup \($0)") }
    }
    /// The phone left before a queued restart happened.
    func cancelRestart() { launchAgain = false }
    func retry() { if case .failed = state { state = .stopped } }
}
