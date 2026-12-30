// swiftc mac/Sources/SoloBackup.swift test/backup/main.swift -o /tmp/backup && /tmp/backup
import Foundation
var bad = 0
func check(_ what: String, _ ok: Bool) { print(ok ? "ok  " : "BAD ", what); if !ok { bad += 1 } }
let f = FileManager.default, t = f.temporaryDirectory.appendingPathComponent(UUID().uuidString), saves = t.appendingPathComponent("saves"), world = saves.appendingPathComponent("New World"), to = t.appendingPathComponent("backups/main")
let noon = Date().addingTimeInterval(-3600)
func play(_ n: Int) {
    try! f.createDirectory(at: world, withIntermediateDirectories: true)
    try! Data("day \(n)".utf8).write(to: world.appendingPathComponent("level.dat"))
    try! f.setAttributes([.modificationDate: Date().addingTimeInterval(Double(n))], ofItemAtPath: world.appendingPathComponent("level.dat").path)
}
func back(_ n: Int) { SoloBackup.make(of: saves, in: to, now: noon.addingTimeInterval(Double(n))); SoloBackup.finish() }
back(0); check("no world, no copy", SoloBackup.all(to).isEmpty)
play(1); back(1); check("a copy after playing", SoloBackup.all(to).count == 1)
try! f.setAttributes([.modificationDate: Date().addingTimeInterval(-60)], ofItemAtPath: world.appendingPathComponent("level.dat").path)
back(2); check("none when nobody played since", SoloBackup.all(to).count == 1)
for n in 3...9 { play(n * 10); back(n) }
let all = SoloBackup.all(to)
check("the last five are kept", all.count == 5 && all == all.sorted { $0.path < $1.path })
check("nothing else is left there", try! f.contentsOfDirectory(atPath: to.path).count == 5)
// The game opens again at once and writes: the copy still has what was there when it closed.
play(100); SoloBackup.make(of: saves, in: to, now: noon.addingTimeInterval(100)); play(200); SoloBackup.finish()
let p = Process(), out = t.appendingPathComponent("out"); try! f.createDirectory(at: out, withIntermediateDirectories: true)
p.executableURL = URL(fileURLWithPath: "/usr/bin/tar"); p.arguments = ["-xzf", SoloBackup.all(to).last!.path, "-C", out.path]; try! p.run(); p.waitUntilExit()
check("it can be put back, as it was when the game closed", (try? String(contentsOf: out.appendingPathComponent("saves/New World/level.dat"), encoding: .utf8)) == "day 100")
check("the save itself is untouched", (try? String(contentsOf: world.appendingPathComponent("level.dat"), encoding: .utf8)) == "day 200")
try? f.removeItem(at: t); exit(bad == 0 ? 0 : 1)
