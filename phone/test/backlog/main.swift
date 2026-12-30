import Foundation
// Checks when pictures are held back. Run: swiftc phone/mac/Sources/Backlog.swift phone/test/backlog/main.swift -o "$TMPDIR/backlog" && "$TMPDIR/backlog"
var bad = false
func check(_ name: String, _ ok: Bool) { print(ok ? "ok" : "WRONG", name); if !ok { bad = true } }
/// Ten beats a second for `s` seconds; `there(t)` is when the answer to a beat sent at t is back, nil for never. Says when it was held.
func run(_ s: Double, alive: (Double) -> Bool = { _ in true }, _ there: (Double) -> Double?) -> [(Double, Bool)] {
    var b = Backlog(), out: [(Double, Bool)] = [], ways: [(at: Double, n: Int)] = []
    for i in 0..<Int(s * 100) {
        let t = Double(i) / 100
        if i % 10 == 0 { let n = b.beat(at: t); if let a = there(t) { ways.append((a, n)) } }
        for w in ways.filter({ $0.at <= t }).sorted(by: { $0.at < $1.at }) { b.back(w.n, at: t) }
        ways.removeAll { $0.at <= t }
        if b.judge(at: t, alive: alive(t)) { out.append((t, b.held)) }
    }
    return out
}
check("a good link is never held", run(20) { $0 + 0.02 }.isEmpty)
check("nor a far one", run(20) { $0 + 0.4 }.isEmpty)
check("nor one that loses every third beat", run(20) { Int($0 * 10 + 0.5) % 3 == 0 ? nil : $0 + 0.05 }.isEmpty)
check("nor a page that never answers", run(20) { _ in nil }.isEmpty)
let stall = run(20, alive: { $0 < 5 || $0 > 9 }) { $0 < 5 || $0 > 9 ? $0 + 0.02 : 9 }
check("a stall holds it within half a second, and it goes on right after \(stall)", stall.count == 2 && stall[0].0 > 5 && stall[0].0 < 5.5 && stall[1].0 >= 9 && stall[1].0 < 9.2)
let lost = run(20) { $0 < 5 ? $0 + 0.02 : nil }
check("beats that stop while the phone still talks do not stop the picture \(lost)", lost.count == 2 && !lost[1].1 && lost[1].0 - lost[0].0 < 3.1)
let far = run(20) { $0 < 5 ? $0 + 0.02 : $0 + 0.35 }
check("a way that got longer is held only for a moment \(far)", far.count == 2 && far[1].0 - far[0].0 < 1.5)
func share(_ way: (Double) -> Double) -> Double? {
    var b = Backlog(), ways: [(at: Double, n: Int)] = []
    for i in 0..<2000 {
        let t = Double(i) / 100; if i % 5 == 0 { let n = b.beat(at: t); ways.append((way(t), n)) }
        for w in ways.filter({ $0.at <= t }) { b.back(w.n, at: t) }; ways.removeAll { $0.at <= t }
        if b.judge(at: t, alive: false), !b.held { return b.share }
    }
    return nil
}
let slow = share { $0 < 5 ? $0 + 0.02 : $0 < 5.3 ? 5.02 + ($0 - 5) * 10 : max($0 + 0.02, 8.1) } ?? -1, gap = share { $0 < 5 || $0 > 8 ? $0 + 0.02 : 8.02 } ?? -1
check("a tenth of the speed is noticed as that \(slow)", abs(slow - 0.1) < 0.03)
check("and a gap as no loss of speed \(gap)", gap > 0.9)
exit(bad ? 1 : 0)
