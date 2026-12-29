import CoreGraphics
import Foundation
import IOKit.pwr_mgt

/// Keeps the Mac and its display awake while streaming, and turns the built-in display's brightness to zero.
/// A sleeping display would stop the stream: macOS stops drawing windows then.
final class Power {
    private var assertion: IOPMAssertionID = 0, wake: IOPMAssertionID = 0
    private typealias GetB = @convention(c) (CGDirectDisplayID, UnsafeMutablePointer<Float>) -> Int32
    private typealias SetB = @convention(c) (CGDirectDisplayID, Float) -> Int32
    private static let lib = dlopen("/System/Library/PrivateFrameworks/DisplayServices.framework/DisplayServices", RTLD_NOW)
    private static let getB = dlsym(lib, "DisplayServicesGetBrightness").map { unsafeBitCast($0, to: GetB.self) }
    private static let setB = dlsym(lib, "DisplayServicesSetBrightness").map { unsafeBitCast($0, to: SetB.self) }
    private static var file: URL { supportFolder.appendingPathComponent("brightness-to-restore") }

    static var builtIn: CGDirectDisplayID? {
        var ids = [CGDirectDisplayID](repeating: 0, count: 16), n: UInt32 = 0
        CGGetOnlineDisplayList(16, &ids, &n)
        return ids.prefix(Int(n)).first { CGDisplayIsBuiltin($0) != 0 }
    }
    static var brightness: Float? {
        var b: Float = -1
        guard let d = builtIn, let g = getB, g(d, &b) == 0 else { return nil }
        return b
    }

    func keepAwake(_ on: Bool) {
        if on, assertion == 0 {
            IOPMAssertionDeclareUserActivity("Primordia Link: phone connected" as CFString, kIOPMUserActiveLocal, &wake) // wakes a sleeping display
            IOPMAssertionCreateWithName(kIOPMAssertPreventUserIdleDisplaySleep as CFString, IOPMAssertionLevel(kIOPMAssertionLevelOn),
                                        "Primordia Link: phone connected" as CFString, &assertion)
        } else if !on, assertion != 0 { IOPMAssertionRelease(assertion); IOPMAssertionRelease(wake); assertion = 0; wake = 0 }
    }

    func dark(_ on: Bool) {
        guard let d = Self.builtIn, let set = Self.setB else { return }
        if on {
            guard let b = Self.brightness, !FileManager.default.fileExists(atPath: Self.file.path) else { return }
            // Written before the change, so a crash can be repaired at the next start.
            do { try "\(b)".write(to: Self.file, atomically: true, encoding: .utf8) } catch { log("screen: cannot save brightness, leaving it on (\(error))"); return }
            log("screen: \(b) -> 0 (rc \(set(d, 0)))")
        } else { Self.restore() }
    }
    static func restore() {
        guard let s = try? String(contentsOf: file, encoding: .utf8), let old = Float(s), let d = builtIn, let set = setB else { return }
        // If someone turned it up by hand in the meantime, their choice stands.
        if let now = brightness, now > 0.02 { log("screen: already at \(now), left alone") } else { log("screen: back to \(old) (rc \(set(d, old)))") }
        try? FileManager.default.removeItem(at: file)
    }
}
