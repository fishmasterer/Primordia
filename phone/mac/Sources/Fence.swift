import Foundation

/// Keeps a phone in the world it picked. The game says which screen is up; everything outside a world (the title screen, the lists of
/// worlds and servers, making a new one) is out of bounds. Nothing the phone sends gets to such a screen, and the game is closed.
struct Fence {
    enum Verdict: Equatable { case fine, blocked, out }
    /// Questions the game may ask while it opens a world.
    private static let questions: Set = ["ConfirmScreen", "BackupConfirmScreen", "AlertScreen", "PackConfirmScreen"]
    private static let ended: Set = ["DisconnectedScreen", "TitleScreen", "JoinMultiplayerScreen", "SelectWorldScreen"]
    /// How long the title screen may show before a world opens, and how long it may take to save one.
    static let opening = 20.0, saving = 20.0
    private(set) var entered = false
    private var outside: Date?, screen = ""

    /// What the game said, and again every second for the time that passes.
    mutating func see(world: Bool, screen name: String, at now: Date) -> Verdict {
        let s = name.hasSuffix("TitleScreen") ? "TitleScreen" : name // Primordia has one of its own
        if world { entered = true; outside = nil; screen = s; return .fine }
        if outside == nil { outside = now }
        screen = s
        return verdict(at: now)
    }
    func verdict(at now: Date) -> Verdict {
        guard let outside else { return .fine }
        let t = now.timeIntervalSince(outside)
        if entered { return Self.ended.contains(screen) || t > Self.saving ? .out : .blocked }
        if screen == "DisconnectedScreen" { return .out } // could not get in
        if Self.questions.contains(screen) { return .fine }
        return screen == "TitleScreen" && t > Self.opening ? .out : .blocked
    }
}
