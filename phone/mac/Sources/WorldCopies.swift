import Foundation

/// When to copy the shared world while it is played: every half hour with somebody in it, and once when the last one has left.
/// The world is also copied at each start (shared-world.sh), which alone could leave the newest copy hours old.
struct WorldCopies {
    static let every: TimeInterval = 30 * 60
    private var since: Date? // since: the last copy, or when somebody came into an empty world

    /// Told now and then how many are in, says whether to copy now.
    mutating func due(players: Int, now: Date = Date()) -> Bool {
        guard players > 0 else { defer { since = nil }; return since != nil }
        guard let s = since else { since = now; return false }
        guard now.timeIntervalSince(s) >= Self.every else { return false }
        since = now; return true
    }
    /// How many are in, by what the server wrote last. Nil when it isn't running or has stopped writing: then nothing is known.
    static func players(_ status: URL, now: Date = Date()) -> Int? {
        guard let d = try? Data(contentsOf: status), let j = try? JSONSerialization.jsonObject(with: d) as? [String: Any], j["state"] as? String == "ready",
              let at = j["at"] as? Double, now.timeIntervalSince1970 - at / 1000 < 60 else { return nil }
        return (j["players"] as? [Any])?.count
    }
}
