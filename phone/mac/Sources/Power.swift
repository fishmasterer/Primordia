import AppKit
import IOKit.ps
import IOKit.pwr_mgt

/// The built-in display's brightness, through macOS's private DisplayServices.
enum Brightness {
    private typealias GetB = @convention(c) (CGDirectDisplayID, UnsafeMutablePointer<Float>) -> Int32
    private typealias SetB = @convention(c) (CGDirectDisplayID, Float) -> Int32
    private static let lib = dlopen("/System/Library/PrivateFrameworks/DisplayServices.framework/DisplayServices", RTLD_NOW)
    private static let getB = dlsym(lib, "DisplayServicesGetBrightness").map { unsafeBitCast($0, to: GetB.self) }
    private static let setB = dlsym(lib, "DisplayServicesSetBrightness").map { unsafeBitCast($0, to: SetB.self) }
    private static var file: URL { supportFolder.appendingPathComponent("brightness-to-restore") }
    private static var builtIn: CGDirectDisplayID? {
        var ids = [CGDirectDisplayID](repeating: 0, count: 16), n: UInt32 = 0
        CGGetOnlineDisplayList(16, &ids, &n)
        return ids.prefix(Int(n)).first { CGDisplayIsBuiltin($0) != 0 }
    }
    static var now: Float? {
        var b: Float = -1
        guard let d = builtIn, let g = getB, g(d, &b) == 0 else { return nil }
        return b
    }
    static var isDark: Bool { FileManager.default.fileExists(atPath: file.path) }

    static func dark(_ why: String) {
        guard !isDark, let d = builtIn, let set = setB, let b = now, b > 0.02 else { return }
        // Written before the change, so a crash can be repaired.
        do { try "\(b)".write(to: file, atomically: true, encoding: .utf8) } catch { log("screen: cannot save brightness, leaving it on (\(error))"); return }
        log("screen: \(b) -> 0, \(why) (rc \(set(d, 0)))")
    }
    static func restore(_ why: String) {
        guard let s = try? String(contentsOf: file, encoding: .utf8), let old = Float(s), let d = builtIn, let set = setB else { return }
        // If someone turned it up by hand in the meantime, their choice stands.
        if let b = now, b > 0.02 { log("screen: already at \(b), left alone, \(why)") } else { log("screen: back to \(old), \(why) (rc \(set(d, old)))") }
        try? FileManager.default.removeItem(at: file)
    }
}

/// Decides when the screen is dark and what keeps the Mac awake. A sleeping display would stop the stream (macOS stops
/// drawing windows then), so the display is kept on at brightness zero instead.
final class Power {
    static var darkWhileStreaming: Bool { get { settings.object(forKey: "darkWhileStreaming") as? Bool ?? true } set { settings.set(newValue, forKey: "darkWhileStreaming") } }
    /// Also what keeps the Mac from locking itself while nobody plays: the display stays on, at brightness zero.
    static var darkWhileWaiting: Bool { get { settings.object(forKey: "darkWhileWaiting") as? Bool ?? true } set { settings.set(newValue, forKey: "darkWhileWaiting") } }

    /// Somebody at the Mac may have just opened the app: its start counts as a touch.
    private(set) var lastTouch = Date()
    private var lastPlayed = Date.distantPast
    private var monitors: [Any] = [], held: [CFString: IOPMAssertionID] = [:], wake: IOPMAssertionID = 0, streaming = false

    static var locked: Bool { (CGSessionCopyCurrentDictionary() as? [String: Any])?["CGSSessionScreenIsLocked"] as? Bool == true }
    static var onBattery: Bool {
        guard let i = IOPSCopyPowerSourcesInfo()?.takeRetainedValue(), let t = IOPSGetProvidingPowerSourceType(i)?.takeUnretainedValue() else { return false }
        return t as String == kIOPSBatteryPowerValue
    }

    /// Watches for real use of the keyboard, mouse or trackpad. Clicks sent by an app carry its process number; real ones carry 0.
    func watch() {
        let what: NSEvent.EventTypeMask = [.mouseMoved, .leftMouseDown, .rightMouseDown, .leftMouseDragged, .scrollWheel, .keyDown, .flagsChanged, .gesture]
        let seen: (NSEvent) -> Void = { [weak self] e in
            guard e.cgEvent?.getIntegerValueField(.eventSourceUnixProcessID) == 0 else { return }
            self?.touched()
        }
        if let m = NSEvent.addGlobalMonitorForEvents(matching: what, handler: seen) { monitors.append(m) }
        if let m = NSEvent.addLocalMonitorForEvents(matching: what, handler: { seen($0); return $0 }) { monitors.append(m) }
    }
    private func touched() {
        lastTouch = Date()
        if Brightness.isDark { Brightness.restore("someone is at the Mac") }
    }

    /// Whether the app in front is a Minecraft that none of the phones' games is.
    static func playedHere(except phones: [pid_t]) -> Bool {
        guard let p = NSWorkspace.shared.frontmostApplication?.processIdentifier, !phones.contains(p), let folder = Game.folder(of: p) else { return false }
        return FileManager.default.fileExists(atPath: folder + "/options.txt")
    }

    func update(streaming s: Bool, phones: [pid_t]) {
        if s, !streaming { IOPMAssertionDeclareUserActivity("Primordia Link: phone connected" as CFString, kIOPMUserActiveLocal, &wake) } // wakes a sleeping display
        if !s, streaming, wake != 0 { IOPMAssertionRelease(wake); wake = 0 }
        let started = s && !streaming; streaming = s
        let mains = !Self.onBattery
        hold(kIOPMAssertPreventUserIdleSystemSleep as CFString, s || mains, "waiting for a phone")
        hold(kIOPMAssertPreventUserIdleDisplaySleep as CFString, s || (mains && Self.darkWhileWaiting), "display must stay on to stream")
        let here = Self.playedHere(except: phones); if here { lastPlayed = Date() }
        switch Screen.want(streaming: s, began: started, playedHere: here, allowed: s ? Self.darkWhileStreaming : Self.darkWhileWaiting && mains,
                           alone: Date().timeIntervalSince(max(lastTouch, lastPlayed))) {
        case .dark: Brightness.dark(s ? "streaming" : "waiting")
        case .bright: Brightness.restore(here ? "someone plays at the Mac" : s ? "switched off" : "not streaming")
        case .asItIs: break
        }
    }
    private func hold(_ type: CFString, _ on: Bool, _ why: String) {
        if on, held[type] == nil {
            var id: IOPMAssertionID = 0
            if IOPMAssertionCreateWithName(type, IOPMAssertionLevel(kIOPMAssertionLevelOn), "Primordia Link: \(why)" as CFString, &id) == kIOReturnSuccess { held[type] = id }
        } else if !on, let id = held.removeValue(forKey: type) { IOPMAssertionRelease(id) }
    }
}
