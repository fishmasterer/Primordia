import Foundation
// swiftc phone/mac/Sources/WorldCopies.swift phone/test/worldcopies/main.swift -o "$TMPDIR/worldcopies" && "$TMPDIR/worldcopies"
var bad = 0, t = Date(timeIntervalSince1970: 1_800_000_000)
func ok(_ n: String, _ c: Bool) { print(c ? "ok  " : "FAIL", n); if !c { bad += 1 } }
/// Minutes at which it copies, asked every 20 seconds, with so many in from minute to minute.
func run(_ minutes: Double, _ who: (Double) -> Int) -> [Int] {
    var c = WorldCopies(), at: [Int] = []
    for i in 0...Int(minutes * 3) { let m = Double(i) / 3; if c.due(players: who(m), now: t.addingTimeInterval(m * 60)) { at.append(Int(m)) } }
    return at
}
ok("nobody: never", run(300) { _ in 0 } == [])
ok("somebody: every half hour", run(100) { _ in 1 } == [30, 60, 90])
ok("and once when the last has left", run(100) { $0 < 40 ? 2 : 0 } == [30, 40])
ok("one of two leaving is no reason", run(29) { $0 < 10 ? 2 : 1 } == [])
ok("a short visit is copied too", run(60) { $0 >= 5 && $0 < 8 ? 1 : 0 } == [8])
ok("a second visit starts over", run(80) { $0 < 10 || $0 >= 20 && $0 < 60 ? 1 : 0 } == [10, 50, 60])
let f = FileManager.default.temporaryDirectory.appendingPathComponent("status-\(UUID().uuidString)")
func says(_ s: String) -> Int? { try! Data(s.utf8).write(to: f); return WorldCopies.players(f, now: t) }
let now = Int(t.timeIntervalSince1970 * 1000)
ok("counts who is in", says(#"{"state":"ready","at":\#(now - 5000),"players":["a","b"]}"#) == 2)
ok("an old word counts for nothing", says(#"{"state":"ready","at":\#(now - 90000),"players":["a"]}"#) == nil)
ok("nor does a server that is stopping", says(#"{"state":"stopping","at":\#(now),"players":[]}"#) == nil)
try? FileManager.default.removeItem(at: f)
print(bad == 0 ? "all ok" : "\(bad) failed"); exit(bad == 0 ? 0 : 1)
