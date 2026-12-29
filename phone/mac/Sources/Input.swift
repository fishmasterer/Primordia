import AppKit

/// Turns touches into mouse events, only ever inside the streamed window.
final class Input {
    private let src = CGEventSource(stateID: .hidSystemState)
    static var allowed: Bool { AXIsProcessTrusted() }
    static func ask() { AXIsProcessTrustedWithOptions([kAXTrustedCheckOptionPrompt.takeUnretainedValue() as String: true] as CFDictionary) }

    /// Brings an app to the front. macOS often ignores `activate` from an app that is not in front itself, but not the accessibility way.
    static func front(_ pid: pid_t) {
        NSRunningApplication(processIdentifier: pid)?.activate(options: [.activateAllWindows])
        let app = AXUIElementCreateApplication(pid); AXUIElementSetMessagingTimeout(app, 0.5)
        AXUIElementSetAttributeValue(app, kAXFrontmostAttribute as CFString, kCFBooleanTrue)
        var w: CFTypeRef?
        if AXUIElementCopyAttributeValue(app, kAXWindowsAttribute as CFString, &w) == .success { for e in (w as? [AXUIElement] ?? []) { AXUIElementPerformAction(e, kAXRaiseAction as CFString) } }
    }

    /// Gives a game's window a new size, and a place of its own: macOS stops drawing a window that is wholly behind another,
    /// so each is a step further down and to the right, and an edge of every one shows.
    static func resize(_ pid: pid_t, to size: CGSize, slot: Int) {
        let app = AXUIElementCreateApplication(pid); AXUIElementSetMessagingTimeout(app, 0.5)
        var w: CFTypeRef?, s = size
        guard AXUIElementCopyAttributeValue(app, kAXWindowsAttribute as CFString, &w) == .success, let v = AXValueCreate(.cgSize, &s),
              let e = (w as? [AXUIElement])?.first(where: { // Java also lists a small window of its own that cannot change
                  var can: DarwinBoolean = false; return AXUIElementIsAttributeSettable($0, kAXSizeAttribute as CFString, &can) == .success && can.boolValue }) else { return }
        if seat == nil, let f = NSScreen.main?.frame, var p = Optional(CGPoint(x: min(40 + 60 * CGFloat(slot % 5), max(0, f.width - s.width)), y: min(45 + 45 * CGFloat(slot % 5), max(40, f.height - s.height)))), let at = AXValueCreate(.cgPoint, &p) {
            AXUIElementSetAttributeValue(e, kAXPositionAttribute as CFString, at)
        }
        AXUIElementSetAttributeValue(e, kAXSizeAttribute as CFString, v)
    }

    /// x and y run from 0 to 1 across the streamed picture. Returns why nothing was clicked, or nil when it was.
    func tap(_ x: Double, _ y: Double, in t: Target) -> String? {
        guard Self.allowed else { return "no-permission" }
        let c = t.content, p = CGPoint(x: c.minX + min(max(x, 0), 0.999) * c.width, y: c.minY + min(max(y, 0), 0.999) * c.height)
        // Something else may be on top of the game; never click on that.
        guard Self.topWindow(at: p) == t.id else {
            Self.front(t.pid)
            return "covered"
        }
        post(.mouseMoved, p); post(.leftMouseDown, p)
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.04) { self.post(.leftMouseUp, p) }
        return nil
    }

    /// Moves the pointer by a share of the picture. The deltas are what the game reads for looking around.
    func move(_ dx: Double, _ dy: Double, in t: Target) {
        guard Self.allowed, let now = CGEvent(source: nil)?.location else { return }
        let c = t.content, d = CGPoint(x: dx * c.width, y: dy * c.height)
        let start = c.contains(now) ? now : CGPoint(x: c.midX, y: c.midY)
        let p = CGPoint(x: min(max(start.x + d.x, c.minX + 1), c.maxX - 2), y: min(max(start.y + d.y, c.minY + 1), c.maxY - 2))
        post(.mouseMoved, p, d)
    }

    private func post(_ type: CGEventType, _ p: CGPoint, _ d: CGPoint = .zero) {
        guard let e = CGEvent(mouseEventSource: src, mouseType: type, mouseCursorPosition: p, mouseButton: .left) else { return }
        if type == .mouseMoved {
            e.setIntegerValueField(.mouseEventDeltaX, value: Int64(d.x.rounded())); e.setIntegerValueField(.mouseEventDeltaY, value: Int64(d.y.rounded()))
        } else { e.setIntegerValueField(.mouseEventClickState, value: 1) }
        e.post(tap: .cghidEventTap)
    }
    private static func topWindow(at p: CGPoint) -> CGWindowID? {
        let l = CGWindowListCopyWindowInfo([.optionOnScreenOnly, .excludeDesktopElements], kCGNullWindowID) as? [[String: Any]] ?? []
        for w in l { // front to back
            guard let b = w[kCGWindowBounds as String], let r = CGRect(dictionaryRepresentation: b as! CFDictionary), r.contains(p),
                  (w[kCGWindowAlpha as String] as? Double ?? 1) > 0.01, (w[kCGWindowLayer as String] as? Int ?? 0) < 1000 else { continue }
            return w[kCGWindowNumber as String] as? CGWindowID
        }
        return nil
    }
}
