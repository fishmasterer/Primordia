import Foundation

/// How far the phone is behind, from beats that it sends straight back. They travel with the picture, so they wait in the same queues on the way.
/// Too far behind: `held`, and no new pictures are made until it has caught up. Nothing is thrown away after it was made, so the picture stays whole.
struct Backlog {
    static let most = 0.2, caughtUp = 0.1, longest = 3.0
    private(set) var held = false
    private var sent: [(n: Int, at: Double)] = [], next = 0, since = 0.0, silent = 0.0, longer = false
    private var backs: [(sent: Double, back: Double)] = [] // while held
    private(set) var usual = Double.infinity // the quickest way there and back, seconds

    /// The number for the next beat.
    mutating func beat(at now: Double) -> Int { next += 1; sent.append((next, now)); if sent.count > 400 { sent.removeFirst() }; return next }
    mutating func back(_ n: Int, at now: Double) {
        guard let i = sent.firstIndex(where: { $0.n == n }) else { return } // an older one, or not ours
        let at = sent[i].at; usual = min(usual, now - at); sent.removeSubrange(...i)
        if held { backs.append((at, now)) }
    }
    /// Seconds that the oldest beat without an answer is late.
    func late(at now: Double) -> Double { usual.isFinite ? max(0, now - (sent.first?.at ?? now) - usual) : 0 }
    /// How long it was or has been held, seconds.
    func length(at now: Double) -> Double { now - since }
    /// Nothing new is being sent, so a queue would run empty. When the way there and back stays as long as it is, it is simply a longer way,
    /// such as mobile data after Wi-Fi.
    private var moved: Double? {
        let ways = backs.filter { $0.sent > since }.suffix(10).map { $0.back - $0.sent }
        guard ways.count == 10, let a = ways.min(), let b = ways.max(), b - a < 0.08 else { return nil }
        return a
    }
    /// What part of what was sent before the hold got through in the same time. 1 after a mere gap: then everything comes at once.
    var share: Double? {
        if longer { return 1 }
        let b = backs.filter { $0.sent <= since }; guard b.count >= 3 else { return nil }
        let parts = zip(b, b.dropFirst()).map { min(1, ($1.sent - $0.sent) / max(0.001, $1.back - $0.back)) }.sorted()
        return parts[parts.count / 2]
    }
    /// True when `held` has changed. `alive`: something else from the phone came in just now.
    mutating func judge(at now: Double, alive: Bool) -> Bool {
        let was = held; if !alive { silent = now }
        if held, let m = moved { usual = m; longer = true; held = false; return true }
        let l = late(at: now)
        if !held, l > Self.most { held = true; since = now; backs = []; longer = false }
        else if held, l < Self.caughtUp { held = false }
        // The phone talks but the beats stay away: do not keep the picture from it for that.
        else if held, now - max(since, silent) > Self.longest { held = false; sent = []; usual = .infinity }
        return held != was
    }
}
