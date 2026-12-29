import AppKit

/// The phone's own copy of the game: a separate Prism Launcher instance, started when a phone connects and closed a while
/// after it leaves. Only a game this app started is ever closed. Main queue.
final class Game {
    static let instance = "Primordia Phone"
    static var folder: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("PrismLauncher/instances/\(instance)")
    }
    static var installed: Bool { FileManager.default.fileExists(atPath: folder.appendingPathComponent("instance.cfg").path) }

    enum State: Equatable { case stopped, starting(Date), running, closing(Date), failed(String) }
    private(set) var state = State.stopped { didSet { if state != oldValue { log("game: \(state)"); changed?() } } }
    var changed: (() -> Void)?
    private(set) var pid: pid_t?
    private(set) var closesAt: Date?
    private var launchAgain = false, asked = 0

    // Remembered across app restarts, so a game started earlier is still recognised as ours.
    private var ownedPid: pid_t { get { pid_t(settings.integer(forKey: "startedGamePid")) } set { settings.set(Int(newValue), forKey: "startedGamePid") } }
    /// Seconds the last start took, for the progress shown on the phone.
    private var usual: Double { let t = settings.double(forKey: "startSeconds"); return t > 0 ? t : 40 }
    static var graceMinutes: Int { get { max(1, settings.object(forKey: "graceMinutes") as? Int ?? 5) } set { settings.set(newValue, forKey: "graceMinutes") } }
    static var keepRunning: Bool { get { settings.bool(forKey: "keepGameRunning") } set { settings.set(newValue, forKey: "keepGameRunning") } }

    /// Finds the instance's Java process by its working folder.
    static func findProcess() -> pid_t? {
        var pids = [pid_t](repeating: 0, count: 8192)
        let n = proc_listallpids(&pids, Int32(pids.count * MemoryLayout<pid_t>.size))
        let want = folder.appendingPathComponent("minecraft").path
        for p in pids.prefix(Int(max(0, n))) where p > 0 && Target.isJava(p) {
            var i = proc_vnodepathinfo()
            guard proc_pidinfo(p, PROC_PIDVNODEPATHINFO, 0, &i, Int32(MemoryLayout<proc_vnodepathinfo>.size)) > 0 else { continue }
            let cwd = withUnsafePointer(to: &i.pvi_cdir.vip_path) { $0.withMemoryRebound(to: CChar.self, capacity: Int(MAXPATHLEN)) { String(cString: $0) } }
            if cwd == want { return p }
        }
        return nil
    }

    func start() {
        switch state {
        case .starting, .running: return
        case .closing: launchAgain = true; return
        case .stopped, .failed: break
        }
        closesAt = nil
        if let p = Self.findProcess() { pid = p; state = .running; return }
        guard Self.installed else { state = .failed("The \(Self.instance) game copy is missing on the Mac."); return }
        guard NSWorkspace.shared.urlForApplication(withBundleIdentifier: Self.prismID) != nil else { state = .failed("Prism Launcher is not installed on the Mac."); return }
        state = .starting(Date()); asked = 0
        wasOpen = !NSRunningApplication.runningApplications(withBundleIdentifier: Self.prismID).isEmpty
        launch()
    }

    private static let prismID = "org.prismlauncher.PrismLauncher"
    private var wasOpen = false
    /// A second copy of Prism should hand the request to the one already open.
    private func launch() {
        listenForPhone()
        guard let prism = NSWorkspace.shared.urlForApplication(withBundleIdentifier: Self.prismID) else { return }
        let c = NSWorkspace.OpenConfiguration(); c.arguments = ["--launch", Self.instance]; c.createsNewApplicationInstance = true; c.activates = false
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
        log("game: Prism is open and did not react, closing it and opening it again")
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
        args = (args.split(separator: " ").filter { !$0.hasPrefix("-Dprimordia.phone") }.map(String.init) + [Bridge.javaArguments]).joined(separator: " ")
        lines.removeAll { $0.hasPrefix("JvmArgs=") || $0.hasPrefix("OverrideJavaArgs=") }
        guard let g = lines.firstIndex(of: "[General]") else { log("game: could not read instance.cfg, touch controls stay simple"); return }
        lines.insert(contentsOf: ["OverrideJavaArgs=true", "JvmArgs=\(args)"], at: g + 1)
        let new = lines.joined(separator: "\n")
        // Compared without order, so nothing is written when nothing changed.
        if Set(new.components(separatedBy: "\n")) != Set(old.components(separatedBy: "\n")) { try? new.write(to: f, atomically: true, encoding: .utf8); log("game: turned on the phone line to the game") }
    }
    private func waitForPrism(_ left: Int) {
        guard case .starting = state else { return }
        if NSRunningApplication.runningApplications(withBundleIdentifier: Self.prismID).isEmpty { launch(); return }
        guard left > 0 else { state = .failed("Prism Launcher on the Mac needs to be closed and opened again."); return }
        DispatchQueue.main.asyncAfter(deadline: .now() + 1) { [weak self] in self?.waitForPrism(left - 1) }
    }
    private static func anyJava() -> Bool {
        var pids = [pid_t](repeating: 0, count: 8192)
        let n = proc_listallpids(&pids, Int32(pids.count * MemoryLayout<pid_t>.size))
        return pids.prefix(Int(max(0, n))).contains { $0 > 0 && Target.isJava($0) }
    }

    /// The first window of the game is on screen.
    func windowAppeared() {
        guard case .starting(let t) = state else { return }
        let s = Date().timeIntervalSince(t); settings.set(s, forKey: "startSeconds")
        log(String(format: "game: window after %.1f s", s)); state = .running
    }
    var progress: (elapsed: Double, usual: Double)? {
        if case .starting(let t) = state { return (Date().timeIntervalSince(t), usual) }
        return nil
    }

    /// Asks the game to quit the way Cmd-Q does, which saves the world.
    func close(_ why: String) {
        guard let p = pid, state == .running || progress != nil else { return }
        guard p == ownedPid else { log("game: not started by this app, left open"); return }
        log("game: closing (\(why))"); closesAt = nil; asked = 0; state = .closing(Date())
        if NSRunningApplication(processIdentifier: p)?.terminate() != true { kill(p, SIGTERM) }
    }

    /// Every second. `phone`: one is connected. `lastTouch`: when someone last used the Mac itself.
    func tick(phone: Bool, lastTouch: Date) {
        let alive = pid.map { kill($0, 0) == 0 } ?? false
        switch state {
        case .starting(let t):
            if pid == nil, let p = Self.findProcess() { pid = p; ownedPid = p; log("game: process \(p)") }
            else if pid != nil, !alive { gone(.failed("The game stopped while starting. Prism Launcher on the Mac shows why.")) }
            else if pid == nil, wasOpen, Date().timeIntervalSince(t) > 6 { reopenPrism(lastTouch) }
            else if Date().timeIntervalSince(t) > 240 { state = .failed("The game did not open. Prism Launcher on the Mac may be asking something.") }
        case .running:
            if !alive { gone(.stopped); return }
            if phone || Self.keepRunning || pid != ownedPid { closesAt = nil; return }
            var from = closesAt ?? Date().addingTimeInterval(Double(Self.graceMinutes) * 60)
            // Someone is playing it at the Mac: wait until they have stopped.
            if NSWorkspace.shared.frontmostApplication?.processIdentifier == pid { from = max(from, lastTouch.addingTimeInterval(Double(Self.graceMinutes) * 60)) }
            if closesAt != from { closesAt = from; changed?() }
            if Date() >= from { close("no phone for \(Self.graceMinutes) min") }
        case .closing(let t):
            if !alive { log(String(format: "game: closed after %.1f s", Date().timeIntervalSince(t))); gone(.stopped); return }
            let s = Date().timeIntervalSince(t)
            if s > 60, asked == 0 { asked = 1; log("game: still open after 60 s, asking again (SIGTERM, still saves)"); kill(pid!, SIGTERM) }
            if s > 150, asked == 1 { asked = 2; log("game: HUNG after 150 s, forcing it to close (SIGKILL). The last moments may not be saved."); kill(pid!, SIGKILL) }
        case .stopped, .failed:
            if let p = Self.findProcess() { pid = p; state = .running } // still open from before, or opened by hand
        }
    }
    private func gone(_ s: State) {
        pid = nil; ownedPid = 0; closesAt = nil; state = s
        if launchAgain { launchAgain = false; start() }
    }
    /// The phone left before a queued restart happened.
    func cancelRestart() { launchAgain = false }
    func retry() { if case .failed = state { state = .stopped } }
}
