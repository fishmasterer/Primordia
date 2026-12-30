import Foundation
// swiftc phone/mac/Sources/PlayLog.swift phone/test/playlog/main.swift -o "$TMPDIR/playlog" && "$TMPDIR/playlog"
var bad = 0
func ok(_ n: String, _ c: Bool) { print(c ? "ok  " : "FAIL", n); if !c { bad += 1 } }
let m = FileManager.default, root = m.temporaryDirectory.appendingPathComponent("playlog-\(UUID().uuidString)"), logs = root.appendingPathComponent("server/logs"), save = root.appendingPathComponent("server/world")
for d in [logs, save.appendingPathComponent("stats"), save.appendingPathComponent("playerdata")] { try! m.createDirectory(at: d, withIntermediateDirectories: true) }
let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "ddMMMyyyy HH:mm:ss.SSS"
func t(_ s: String) -> Date { f.date(from: s + ".000")! }
func says(_ at: String, _ what: String, _ who: String = "Server thread/INFO") -> String { "[\(at).000] [\(who)] [net.minecraft.server.MinecraftServer/]: \(what)\n" }
func write(_ s: String, _ u: URL) { try! Data(s.utf8).write(to: u) }
func zip(_ u: URL) { let p = Process(); p.executableURL = URL(fileURLWithPath: "/usr/bin/gzip"); p.arguments = ["-f", u.path]; try! p.run(); p.waitUntilExit() }
func status(_ at: Date, _ who: [String], _ state: String = "ready") { try! JSONSerialization.data(withJSONObject: ["state": state, "at": Int(at.timeIntervalSince1970 * 1000), "players": who] as [String: Any]).write(to: root.appendingPathComponent("status.json")) }
let start = "Starting minecraft server version 1.21.1", solo = root.appendingPathComponent("solo.jsonl"), kept = root.appendingPathComponent("kept.jsonl")

// Yesterday evening: one visit, one over midnight into the next file, and somebody who types what the server says.
write(says("29Dec2026 20:00:00", start) + says("29Dec2026 20:01:00", "Azz joined the game") + says("29Dec2026 20:05:00", "<Azz> Sky joined the game") + says("29Dec2026 20:06:00", "Sky joined the game", "Render thread/INFO")
    + says("29Dec2026 20:31:00", "Azz left the game") + says("29Dec2026 23:50:00", "Azz joined the game"), logs.appendingPathComponent("2026-12-29-1.log")); zip(logs.appendingPathComponent("2026-12-29-1.log"))
// The server is cut off with Thayn in: his visit ends with the last line it wrote.
write(says("30Dec2026 00:10:00", "Azz left the game") + says("30Dec2026 10:00:00", start) + says("30Dec2026 10:01:00", "Thayn joined the game") + says("30Dec2026 10:02:00", "standin0 joined the game") + says("30Dec2026 10:20:00", "Saving")
    + "\tat some.Trace(line)\n", logs.appendingPathComponent("2026-12-30-1.log")); zip(logs.appendingPathComponent("2026-12-30-1.log"))
let latest = logs.appendingPathComponent("latest.log")
write(says("30Dec2026 12:00:00", start) + says("30Dec2026 12:01:00", "Azz joined the game") + says("30Dec2026 12:02:00", "Thayn joined the game") + "[30Dec2026 12:03:00.000] [Server thread/INFO] [net.minecraft.server.Minec", latest)
write("nonsense", logs.appendingPathComponent("debug.log"))
let log = PlayLog(world: root, kept: kept, solo: solo)
status(t("30Dec2026 12:30:00"), ["Azz"])
var v = log.shared(now: t("30Dec2026 12:30:01"))
ok("one visit each", v.count == 5)
ok("a plain visit", v[0] == .init(player: "Azz", from: t("29Dec2026 20:01:00"), to: t("29Dec2026 20:31:00")))
ok("over midnight, from one file to the next", v[1] == .init(player: "Azz", from: t("29Dec2026 23:50:00"), to: t("30Dec2026 00:10:00")))
ok("cut off: until the last line before", v[2] == .init(player: "Thayn", from: t("30Dec2026 10:01:00"), to: t("30Dec2026 10:20:00"), guess: true))
ok("in now", v[3] == .init(player: "Azz", from: t("30Dec2026 12:01:00"), to: nil))
ok("not in by the server's word: not shown as in", v[4].player == "Thayn" && v[4].to != nil && v[4].guess)
ok("words in the chat and made-up players count for nothing", !v.contains { $0.player == "Sky" || $0.player == "standin0" })
let h = try! FileHandle(forWritingTo: latest); _ = try! h.seekToEnd(); try! h.write(contentsOf: Data(("raftServer/]: Azz left the game\n" + says("30Dec2026 12:40:00", "Sky joined the game")).utf8)); try! h.close()
status(t("30Dec2026 12:39:58"), [])
v = log.shared(now: t("30Dec2026 12:40:01"))
ok("reads on where it was, a half line too", v.first { $0.from == t("30Dec2026 12:01:00") }?.to == t("30Dec2026 12:03:00"))
ok("just joined, before the server's next word", v.last?.player == "Sky" && v.last?.to == nil)
status(t("30Dec2026 12:55:00"), ["Sky"]); v = log.shared(now: t("30Dec2026 13:30:00"))
ok("server gone: until its last word", v.last?.to == t("30Dec2026 12:55:00") && v.last?.guess == true)
write(try! String(contentsOf: latest, encoding: .utf8), logs.appendingPathComponent("2026-12-30-2.log")); zip(logs.appendingPathComponent("2026-12-30-2.log"))
write(says("30Dec2026 14:00:00", start) + says("30Dec2026 14:01:00", "Thayn joined the game") + says("30Dec2026 14:05:00", "Thayn left the game"), latest)
v = log.shared(now: t("30Dec2026 15:00:00"))
ok("a new log in place of the old one", v.count == 7 && v.last == .init(player: "Thayn", from: t("30Dec2026 14:01:00"), to: t("30Dec2026 14:05:00")))

// The server throws old logs away.
let was = v
for n in ["2026-12-29-1", "2026-12-30-1"] { try! m.removeItem(at: logs.appendingPathComponent(n + ".log.gz")) }
ok("visits outlive the logs they were in", log.shared(now: t("30Dec2026 15:00:00")) == was && PlayLog(world: root, kept: kept, solo: solo).shared(now: t("30Dec2026 15:00:00")) == was)
func lines() -> Int { try! String(contentsOf: kept, encoding: .utf8).split(separator: "\n").count }
ok("each is written down once", lines() == was.count)
write(says("30Dec2026 15:10:00", start) + says("30Dec2026 15:11:00", "Azz joined the game"), latest)
status(t("30Dec2026 15:11:30"), ["Azz"]); _ = log.shared(now: t("30Dec2026 15:11:31"))
ok("one going on is not written down yet", lines() == was.count)
_ = log.shared(now: t("30Dec2026 15:13:00")) // the server's word is old, so for now it looks over
write(says("30Dec2026 15:10:00", start) + says("30Dec2026 15:11:00", "Azz joined the game") + says("30Dec2026 15:20:00", "Azz left the game"), latest)
let cut = try! FileHandle(forWritingTo: kept); _ = try! cut.seekToEnd(); try! cut.write(contentsOf: Data(#"{"from":17"#.utf8)); try! cut.close()
v = log.shared(now: t("30Dec2026 15:21:00"))
ok("nor on a guess, and a line cut short spoils no other", v == was + [.init(player: "Azz", from: t("30Dec2026 15:11:00"), to: t("30Dec2026 15:20:00"))] && log.shared(now: t("30Dec2026 15:21:00")) == v)

log.soloBegan("a", "Sky", t("30Dec2026 16:00:00")); log.soloEnded("a", t("30Dec2026 16:10:00"))
log.soloBegan("b", "Sky", t("30Dec2026 16:11:00")); log.soloEnded("b", t("30Dec2026 16:20:00")); log.soloEnded("b"); log.soloEnded("never began")
log.soloBegan("c", "Sky", t("30Dec2026 18:00:00"))
let s = PlayLog(world: root, kept: kept, solo: solo).soloVisits()
ok("solo games are kept, and a dropped line is one visit", s == [.init(player: "Sky", from: t("30Dec2026 16:00:00"), to: t("30Dec2026 16:20:00"), solo: true)])
ok("and one going on", log.soloVisits().last?.to == nil && log.soloVisits().count == 2)

// What the world has counted.
func word(_ s: String) -> [UInt8] { [UInt8(s.utf8.count >> 8), UInt8(s.utf8.count & 255)] + Array(s.utf8) }
// Piece by piece: as one sum it takes the Mac's compiler too long.
var nbt: [UInt8] = [10]; nbt += word("")
nbt += [12]; nbt += word("longs"); nbt += [0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 1]
nbt += [9]; nbt += word("Pos"); nbt += [6, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0]
nbt += [10]; nbt += word("neoforge:attachments")
nbt += [10]; nbt += word("primordia:form"); nbt += [8]; nbt += word("stage"); nbt += word("creature"); nbt += [0]
nbt += [10]; nbt += word("primordia:evolution"); nbt += [3]; nbt += word("lifetime_dna"); nbt += [0, 0, 4, 210]
nbt += [9]; nbt += word("unlocked"); nbt += [8, 0, 0, 0, 2]; nbt += word("a"); nbt += word("b")
nbt += [0, 0, 0]
var whole = NBT(bytes: nbt), half = NBT(bytes: Array(nbt.prefix(nbt.count - 9)))
ok("a damaged save is no crash", whole.root() != nil && half.root() == nil)
ok("names that tests play under", ["Test_Phone", "Test_One", "test_two", "standin12"].allSatisfy(PlayLog.made(up:)) && !["Azz", "standing", "Test_One1"].contains(where: PlayLog.made(up:)))
let id = "42a0a4a3-6eb3-3f2c-9b0c-1a2b3c4d5e6f"
#if !canImport(CryptoKit)
write(#"[{"name":"Azz","uuid":"\#(id)"}]"#, root.appendingPathComponent("server/usercache.json"))
let data = save.appendingPathComponent("playerdata/\(id).dat"); try! Data(nbt).write(to: data); zip(data); try! m.moveItem(atPath: data.path + ".gz", toPath: data.path)
write(#"{"stats":{"minecraft:custom":{"minecraft:walk_one_cm":1500000,"minecraft:fall_one_cm":999,"minecraft:deaths":3,"minecraft:mob_kills":1234},"minecraft:mined":{"minecraft:dirt":5,"minecraft:stone":7}}}"#, save.appendingPathComponent("stats/\(id).json"))
let c = Dictionary(uniqueKeysWithValues: log.counts("Azz").map { ($0[0], $0[1]) })
ok("stage, DNA and parts", c["Stage"] == "Creature" && c["DNA earned"] == "1,234" && c["Body parts unlocked"] == "2")
ok("distance, deaths and the rest", c["Distance travelled"] == "15.0 km" && c["Deaths"] == "3" && c["Creatures defeated"] == "1,234" && c["Blocks mined"] == "12")
#endif
ok("nothing about somebody unknown", log.counts("Nobody").isEmpty)
ok("the report can be sent", JSONSerialization.isValidJSONObject(log.report()))
try? m.removeItem(at: root)
print(bad == 0 ? "all ok" : "\(bad) failed"); exit(bad == 0 ? 0 : 1)
