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

/// Writes the save format, for made-up saves.
indirect enum Tag { case int(Int32), long(Int64), text(String), ints([Int32]), list([Tag]), box([(String, Tag)])
    var type: UInt8 { switch self { case .int: return 3; case .long: return 4; case .text: return 8; case .ints: return 11; case .list: return 9; case .box: return 10 } }
    var bytes: [UInt8] {
        func big<T: FixedWidthInteger>(_ v: T) -> [UInt8] { withUnsafeBytes(of: v.bigEndian) { Array($0) } }
        switch self {
        case .int(let v): return big(v)
        case .long(let v): return big(v)
        case .text(let s): return word(s)
        case .ints(let a): return big(Int32(a.count)) + a.flatMap { big($0) }
        case .list(let a): return [a.first?.type ?? 0] + big(Int32(a.count)) + a.flatMap(\.bytes)
        case .box(let o): return o.flatMap { [$0.1.type] + word($0.0) + $0.1.bytes } + [0]
        }
    }
}
func save(_ t: Tag, _ u: URL) { try? m.createDirectory(at: u.deletingLastPathComponent(), withIntermediateDirectories: true); try? m.removeItem(at: u); try! Data([10, 0, 0] + t.bytes).write(to: u); zip(u); try! m.moveItem(atPath: u.path + ".gz", toPath: u.path) }
#if !canImport(CryptoKit)
write(#"[{"name":"Azz","uuid":"42a0a4a3-6eb3-3f2c-9b0c-1a2b3c4d5e6f"},{"name":"Sky","uuid":"52a0a4a3-6eb3-3f2c-9b0c-1a2b3c4d5e6f"}]"#, root.appendingPathComponent("server/usercache.json"))
#endif
let id = log.uuid("Azz")!, hex = Array(id.replacingOccurrences(of: "-", with: "")), four = (0..<4).map { Int32(bitPattern: UInt32(String(hex[$0 * 8..<$0 * 8 + 8]), radix: 16)!) }
func one(_ n: Int32) -> Tag { .ints([n, 0, 0, -1]) }
func body(_ g: Int32) -> Tag { .box([("body", .box([("name", .text("Azz")), ("evolution", .box([("generation", .int(g))]))])), ("day", .int(g))]) }
func line(_ kind: String, _ who: String, _ detail: String?, _ day: Int32) -> Tag { .box([("kind", .text(kind)), ("subject", .text(who)), ("day", .int(day))] + (detail.map { [("detail", .text($0))] } ?? [])) }
let old = PlayLog(world: root, kept: kept, solo: solo) // before there is anything of the mod's
ok("a world with nothing of ours in it", old.about("Azz").main.isEmpty && (old.aboutWorld()["facts"] as! [[String]]).contains(["Speed", "Asleep until somebody joins"]))
save(.box([("neoforge:attachments", .box([
    ("primordia:form", .box([("stage", .text("creature"))])),
    ("primordia:evolution", .box([("lifetime_dna", .int(1350)), ("dna", .int(1234)), ("unlocked", .list([.text("a"), .text("b")])), ("stages", .box([("creature", .box([("goals", .box([("hunts", .box([("dealt", .list([.text("PLAINS")]))]))]))]))]))])),
    ("primordia:journal", .box([("bodies", .list([body(1), body(12)])), ("species", .box([("x", .box([])), ("y", .box([]))])), ("extras", .box([("tallies", .box([("fossils", .int(5))]))])),
        ("chronicle", .list([line("milestone", "Ashore", "stages/ashore", 1), line("beast", "Apex Sunmane", "apex", 2), line("fell", "cause:fall", nil, 3), line("fell", "Drowned", nil, 4), line("evolved", "Azz", "12", 5), line("level", "3", nil, 6), line("part", "primordia:horn", "other", 7)]))]))
]))]), save.appendingPathComponent("playerdata/\(id).dat"))
save(.box([("Health", .int(20))]), save.appendingPathComponent("playerdata/\(log.uuid("Sky")!).dat"))
write(#"{"stats":{"minecraft:custom":{"minecraft:walk_one_cm":1500000,"minecraft:fall_one_cm":999,"minecraft:deaths":3,"minecraft:mob_kills":1234},"minecraft:mined":{"minecraft:dirt":5,"minecraft:stone":7}}}"#, save.appendingPathComponent("stats/\(id).json"))
func mod(_ n: String, _ t: [(String, Tag)]) { save(.box([("data", .box(t))]), save.appendingPathComponent("data/primordia_\(n).dat")) }
mod("creature_storage", [("Players", .list([.box([("Owner", .ints(four)), ("Creatures", .list([.box([("UUID", one(1))]), .box([("UUID", one(2))])]))])])), ("Recovering", .list([.box([("Owner", .ints(four)), ("Creature", .box([("UUID", one(3))]))])]))])
mod("ownership", [("Members", .list([.box([("Owner", .text("player:" + id)), ("Entity", one(3))]), .box([("Owner", .text("player:" + id)), ("Entity", one(4))]), .box([("Owner", .text("settlement:" + id)), ("Entity", one(5))])]))])
let new = PlayLog(world: root, kept: kept, solo: solo), a = new.about("Azz"), c = Dictionary(uniqueKeysWithValues: (a.main + a.more).map { ($0[0], $0[1]) })
ok("stage, level, generation and DNA", a.stage == "Creature" && c["Level"] == "3 of 5" && a.generation == 12 && c["DNA to spend"] == "1,234" && c["DNA earned"] == "1,350" && c["Body parts unlocked"] == "2")
ok("companions: one in both files counts once, a tribe's not at all", c["Companions"] == "4" && c["Companions with them or nearby"] == "1" && c["Companions stored"] == "3")
ok("apexes, species, fossils", c["Apexes settled with"] == "1" && c["Species discovered"] == "2" && c["Fossils found"] == "5")
ok("distance, deaths and the rest", c["Distance travelled"] == "15.0 km" && c["Deaths"] == "3" && c["Creatures defeated"] == "1,234" && c["Blocks mined"] == "12")
ok("what the world has nothing of is left out", ["Tribe", "Town", "Money", "Migrations", "Companions lost", "Players defeated", "Nests"].allSatisfy { c[$0] == nil })
ok("the story, newest first, without the small things", a.story.map { $0["text"] as! String } == ["Reached evolution level 3", "Evolved into Azz, generation 12", "Fell to the Drowned", "Fell from a height", "Settled with the apex: Apex Sunmane"] && a.story[0]["day"] as? Int == 6)
ok("a save with nothing in it", new.about("Sky").stage == "Not hatched yet" && new.about("Sky").generation == nil)
mod("tribes", [("Tribes", .list([.box([("Chief", .ints(four)), ("Name", .text("Reed")), ("Members", .list([.box([]), .box([])]))])]))])
mod("towns", [("Towns", .list([.box([("Leader", .ints(four)), ("Name", .text("Reedham")), ("Level", .int(2))])]))])
mod("money", [("Purses", .box([(id, .long(1500))]))])
mod("rival_cities", [("Cities", .list([.box([("Name", .text("Venholm"))]), .box([("Name", .text("Osk"))])])), ("Standings", .list([.box([("Held", .box([("Kind", .text("JOINED"))]))]), .box([])]))])
save(.box([("Data", .box([("DayTime", .long(835_111))]))]), save.appendingPathComponent("level.dat"))
for d in ["server/mods", "backups"] { try! m.createDirectory(at: root.appendingPathComponent(d), withIntermediateDirectories: true) }
write("x", root.appendingPathComponent("server/mods/primordia-0.46.1.jar")); write("x", root.appendingPathComponent("backups/world-1.tar.gz"))
ok("nothing is looked at twice within a minute", !new.about("Azz").main.contains { $0[0] == "Tribe" } || new.about("Azz").main.contains { $0 == ["Tribe", "Reed, 2 members"] })
let later = PlayLog(world: root, kept: kept, solo: solo), l = later.about("Azz").main, w = later.aboutWorld(), facts = w["facts"] as! [[String]]
ok("tribe, town and money once there are any", l.contains(["Tribe", "Reed, 2 members"]) && l.contains(["Town", "Reedham, level 2"]) && l.contains(["Money", "1,500"]))
ok("the world", facts.contains(["World day", "34"]) && facts.contains(["Cities held", "1"]) && facts.contains(["Cities in the world", "2"]) && facts.contains(["Primordia", "0.46.1"]) && w["backup"] is Int && facts.contains { $0[0] == "World size" })
write("not a save", save.appendingPathComponent("data/primordia_ownership.dat")); write("", save.appendingPathComponent("level.dat"))
let hurt = PlayLog(world: root, kept: kept, solo: solo)
ok("damaged files only leave their own lines out", hurt.about("Azz").main.contains(["Companions", "3"]) && !(hurt.aboutWorld()["facts"] as! [[String]]).contains { $0[0] == "World day" })
ok("the server's files are only read", (try! Data(contentsOf: save.appendingPathComponent("data/primordia_ownership.dat"))) == Data("not a save".utf8))
write(says("31Dec2026 09:00:00", start) + says("31Dec2026 09:01:00", "Azz joined the game") + says("31Dec2026 09:02:00", "Azz has made the advancement [Stone Age]") + says("31Dec2026 09:03:00", "Azz was slain by Gulper") + says("31Dec2026 09:03:30", "Azz was slain by Gulper") + says("31Dec2026 09:04:00", "<Azz> Sky was slain by Azz")
    + says("31Dec2026 09:05:00", "Nobody was here") + says("31Dec2026 09:06:00", "Azz died", "Render thread/INFO") + says("31Dec2026 09:07:00", "Azz left the game"), latest)
let recent = hurt.report()["recent"] as! [[String: Any]]
ok("recent moments, only what the server says of players", recent.map { $0["text"] as! String } == ["Was slain by Gulper, 2 times", "Reached a goal: Stone Age"])
ok("nothing about somebody unknown", log.about("Nobody").main.isEmpty)
ok("the report can be sent", JSONSerialization.isValidJSONObject(log.report()))
try? m.removeItem(at: root)
print(bad == 0 ? "all ok" : "\(bad) failed"); exit(bad == 0 ? 0 : 1)
