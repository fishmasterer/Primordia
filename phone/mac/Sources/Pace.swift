import Foundation

/// How much to send, decided once a second from the phone's pings. Slower when that helps: when packets get lost, or a queue grows on the way.
/// A phone that is far away answers late, and now and then later still. Sending it less changes nothing about that, so each phone is
/// measured against its own usual, and slowing down that turns out not to help is taken back.
/// Foundation only, so `test/pace` runs anywhere. `Backlog` stops the picture at once when it gets stuck; this is for what goes on for longer.
struct Pace {
    private var ways: [Double] = [] // the last minute's round trips, ms
    private var high = 0, calm = 0
    private var began: (at: Double, rate: Int, late: Double, usual: Double)?, lateSince: [Double] = []
    private var accepted = 0.0, until = 0.0, patience = 60.0
    private(set) var strained = false, why = ""

    private static func part(_ v: [Double], _ p: Double) -> Double { let s = v.sorted(); return s[Int(p * Double(s.count - 1))] }
    /// The usual round trip, and how much more is still nothing unusual.
    var usual: Double { ways.isEmpty ? .infinity : Self.part(ways, 0.5) }
    var most: Double { ways.count < 5 ? usual + max(100, usual) : usual + max(100, 2.5 * (Self.part(ways, 0.9) - usual)) }

    /// The link itself said how little it carries (`Backlog`): that was no mistake.
    mutating func cut() { calm = 0; began = nil }

    /// `flowing`: pictures are being sent. A phone's radio naps while the picture stands still, and its answers are late then.
    /// `stuck`: nothing has got through for a while.
    mutating func next(rtt: Double, lost: Double, received: Double, flowing: Bool, stuck: Bool, estimate: Int, rate: Int, floor: Int, top: Int, at now: Double) -> Int {
        let over = flowing && !ways.isEmpty && rtt > most && !(now < until && rtt < accepted)
        high = over ? high + 1 : 0
        let losing = lost > max(3, received * 0.02)
        strained = stuck || losing || high >= 2 // one late answer is a hiccup
        why = stuck ? "stuck" : losing ? "loss" : "late"
        var b = rate
        // Did it help? Judged by the delay alone, and only when that was the complaint all along.
        if stuck || losing { began = nil }
        if let o = began {
            lateSince.append(rtt)
            let after = Self.part(Array(lateSince.suffix(4)), 0.5), more = after - o.usual
            // A link that is too slow falls further and further behind, or catches up once less is sent. Far more late than half a second is a queue: give it time to empty.
            if lateSince.count >= 4, more < 500 ? now - o.at >= 6 && Double(rate) < Double(o.rate) * 0.45 : now - o.at >= 20 {
                let since = lateSince; began = nil; lateSince = []
                if more > (o.late - o.usual) * 0.6 {
                    accepted = after + max(200, more); until = now + patience; patience = min(patience * 2, 600)
                    ways = Array(since.suffix(4)); high = 0; strained = false; calm = 0; why = "late anyway"
                    return min(max(o.rate, rate), top)
                }
            }
        } else if strained, why == "late" { began = (now, rate, rtt, usual); lateSince = [] }
        if began != nil, !over, lateSince.count > 3, Self.part(Array(lateSince.suffix(3)), 1) < most { began = nil; lateSince = [] } // it helped, or it was a hiccup
        if flowing, !over { ways.append(rtt); if ways.count > 60 { ways.removeFirst() } }
        if strained { b = min(b * 3 / 4, estimate > 0 ? max(estimate, b / 2) : b); calm = 0 } else { calm += 1; if calm > 2 { b = b * 11 / 10 } }
        return min(max(b, floor), top)
    }
}
