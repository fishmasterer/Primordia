import Foundation
#if canImport(CryptoKit)
import CryptoKit
#endif

/// Who played when, and what the world has counted about them, for the owner's page (PlayLogPage.swift). Visits to the shared world are read from the
/// server's log files. The server throws old ones away (it keeps 7 for a day, and each start makes one), so every visit that is over is copied to a
/// list that only ever grows. Solo games, which no server sees, are written down as they end.
/// Foundation only, so `test/playlog` runs anywhere. Not thread-safe: use it from one queue.
final class PlayLog {
    struct Visit: Equatable { var player: String, from: Date, to: Date?, solo = false
        /// The end was not logged (the server was cut off), so it is the last moment it was known to run.
        var guess = false }
    /// What tests and measurements play as.
    static func made(up n: String) -> Bool { n.range(of: "^(test_phone|test_one|test_two|standin[0-9]+)$", options: [.regularExpression, .caseInsensitive]) != nil }

    private let world: URL, kept: URL, solo: URL
    /// `world` is the shared world's folder, `kept` the file for visits to it that are over, `solo` the one for solo games.
    init(world: URL, kept: URL, solo: URL) { self.world = world; self.kept = kept; self.solo = solo }

    // MARK: lists on disk, a line of JSON for each visit
    private static func add(_ visits: [Visit], to file: URL) {
        var d = Data()
        for v in visits {
            guard let to = v.to else { continue }
            var o: [String: Any] = ["player": v.player, "from": ms(v.from), "to": ms(to)]; if v.guess { o["guess"] = true }
            guard let l = try? JSONSerialization.data(withJSONObject: o, options: .sortedKeys) else { continue }
            d.append(l); d.append(10)
        }
        guard !d.isEmpty else { return }
        if !FileManager.default.fileExists(atPath: file.path) { FileManager.default.createFile(atPath: file.path, contents: nil) }
        guard let h = try? FileHandle(forUpdating: file) else { return }
        defer { try? h.close() }
        guard let end = try? h.seekToEnd() else { return }
        // A line cut short by a crash must not swallow the next one.
        if end > 0, (try? h.seek(toOffset: end - 1)) != nil, let last = try? h.read(upToCount: 1), last != Data([10]) { d.insert(10, at: 0) }
        _ = try? h.seekToEnd(); try? h.write(contentsOf: d)
    }
    private static func visits(in file: URL, solo: Bool) -> [Visit] {
        guard let d = try? Data(contentsOf: file) else { return [] }
        return d.split(separator: 10).compactMap { l in
            guard let j = try? JSONSerialization.jsonObject(with: Data(l)) as? [String: Any], let n = j["player"] as? String, let a = (j["from"] as? NSNumber)?.doubleValue, let b = (j["to"] as? NSNumber)?.doubleValue else { return nil }
            return Visit(player: n, from: Date(timeIntervalSince1970: a / 1000), to: Date(timeIntervalSince1970: b / 1000), solo: solo, guess: j["guess"] as? Bool ?? false)
        }
    }

    // MARK: the server's log
    enum What: Equatable { case came(String), left(String), started(Date?) } // started: and when the line before was written
    struct Piece { var events: [(at: Date, what: What)] = [], moments: [Moment] = [], last: Date?, read: UInt64 = 0, head = Data(), changed: Date? }
    /// Something the server told everybody: a death, or a goal reached.
    struct Moment: Equatable { var at: Date, player: String, text: String }
    private var pieces: [String: Piece] = [:]
    private static let stamp: DateFormatter = { let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "ddMMMyyyy HH:mm:ss.SSS"; return f }()
    /// Only lines the server says itself: what a player types in the chat has their name in front.
    private static let line = try! NSRegularExpression(pattern: #"^\[(\d\d[A-Za-z]{3}\d{4} [\d:.]{12})\] \[Server thread/INFO\] \[[^\]]*\]: (?:([A-Za-z0-9_]{3,16}) (joined|left) the game|Starting minecraft server version .*)$"#)

    private static let told = try! NSRegularExpression(pattern: #"^\[(\d\d[A-Za-z]{3}\d{4} [\d:.]{12})\] \[Server thread/INFO\] \[net\.minecraft\.server\.MinecraftServer/\]: ([A-Za-z0-9_]{3,16}) (?:has (?:made the advancement|completed the challenge|reached the goal) \[(.+)\]|((?:was|died|drowned|fell|burned|went|walked|hit|blew|tried|froze|starved|suffocated|experienced|withered|discovered|didn't|left the confines)\b.*))$"#)

    static func add(_ d: Data, to p: inout Piece) {
        func time(_ l: Substring) -> Date? { l.first == "[" ? stamp.date(from: String(l.dropFirst().prefix(22))) : nil }
        var before: Substring?
        for l in String(decoding: d, as: UTF8.self).split(whereSeparator: \.isNewline) {
            if l.hasSuffix(" the game") || l.contains("]: Starting minecraft server version ") {
                let s = String(l), r = NSRange(s.startIndex..., in: s)
                if let m = line.firstMatch(in: s, range: r), let at = time(l) {
                    if let n = Range(m.range(at: 2), in: s), let w = Range(m.range(at: 3), in: s) { p.events.append((at, s[w] == "joined" ? .came(String(s[n])) : .left(String(s[n])))) }
                    else { p.events.append((at, .started(before.flatMap(time) ?? p.last))) }
                }
            }
            else if l.contains("[net.minecraft.server.MinecraftServer/]: ") {
                let s = String(l)
                if let m = told.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)), let at = time(l), let n = Range(m.range(at: 2), in: s) {
                    if let g = Range(m.range(at: 3), in: s) { p.moments.append(Moment(at: at, player: String(s[n]), text: "Reached a goal: " + s[g])) }
                    else if let w = Range(m.range(at: 4), in: s) { p.moments.append(Moment(at: at, player: String(s[n]), text: s[w].prefix(1).uppercased() + s[w].dropFirst())) }
                }
            }
            if l.first == "[" { before = l }
        }
        p.last = before.flatMap(time) ?? p.last
    }

    /// Every log file, oldest first. Finished ones are read once, the one being written from where it was left.
    private func logs() -> [Piece] {
        let folder = world.appendingPathComponent("server/logs"), m = FileManager.default
        let names = ((try? m.contentsOfDirectory(atPath: folder.path)) ?? []).filter { $0 == "latest.log" || $0.range(of: #"^\d{4}-\d\d-\d\d-\d+\.log\.gz$"#, options: .regularExpression) != nil }
        for n in names {
            let u = folder.appendingPathComponent(n), changed = (try? m.attributesOfItem(atPath: u.path))?[.modificationDate] as? Date
            if let p = pieces[n], n != "latest.log", p.changed == changed { continue }
            if n != "latest.log" {
                var p = Piece(); p.changed = changed
                guard let d = Self.unzipped(u) else { continue } // being written: next time
                Self.add(d, to: &p); pieces[n] = p; continue
            }
            guard let h = try? FileHandle(forReadingFrom: u) else { continue }
            defer { try? h.close() }
            let head = (try? h.read(upToCount: 80)) ?? Data(), size = (try? h.seekToEnd()) ?? 0
            var p = pieces[n] ?? Piece()
            if p.head != head || size < p.read { p = Piece(); p.head = head } // a new log
            guard (try? h.seek(toOffset: p.read)) != nil, let d = try? h.readToEnd(), let end = d.lastIndex(of: 10) else { pieces[n] = p; continue }
            let whole = d[...end]; Self.add(whole, to: &p); p.read += UInt64(whole.count); pieces[n] = p
        }
        pieces = pieces.filter { names.contains($0.key) }
        return pieces.values.filter { $0.last != nil }.sorted { ($0.events.first?.at ?? $0.last!, $0.last!) < ($1.events.first?.at ?? $1.last!, $1.last!) }
    }

    /// Who is in by the server's own word, which it writes every 2 seconds. Nil when it isn't running.
    private func status(_ now: Date) -> (players: [String]?, at: Date?) {
        guard let d = try? Data(contentsOf: world.appendingPathComponent("status.json")), let j = try? JSONSerialization.jsonObject(with: d) as? [String: Any],
              let ms = (j["at"] as? NSNumber)?.doubleValue else { return (nil, nil) }
        let at = Date(timeIntervalSince1970: ms / 1000)
        return (j["state"] as? String == "ready" && now.timeIntervalSince(at) < 20 ? j["players"] as? [String] ?? [] : nil, at)
    }

    /// Visits to the shared world, oldest first. Also writes down those that are over: call it now and then, also when nobody looks.
    func shared(now: Date = Date()) -> [Visit] {
        var done: [Visit] = [], open: [String: Date] = [:], last: Date?
        func close(_ n: String, _ at: Date, guess: Bool = false) { if let f = open.removeValue(forKey: n) { done.append(Visit(player: n, from: f, to: max(f, at), guess: guess)) } }
        for p in logs() {
            for e in p.events {
                switch e.what {
                case .came(let n): close(n, e.at); open[n] = e.at
                case .left(let n): close(n, e.at)
                case .started(let before): for n in Array(open.keys) { close(n, before ?? last ?? e.at, guess: true) }
                }
            }
            last = p.last
        }
        // What the log itself ended is certain and is kept. The rest below may still turn out otherwise.
        struct Key: Hashable { let player: String, from: Int }
        func key(_ v: Visit) -> Key { Key(player: v.player, from: Self.ms(v.from)) }
        var seen = Set<Key>()
        let before = Self.visits(in: kept, solo: false).filter { seen.insert(key($0)).inserted }
        let new = done.filter { !Self.made(up: $0.player) && seen.insert(key($0)).inserted }
        Self.add(new, to: kept); done = before + new
        let s = status(now)
        for (n, f) in open {
            // Somebody may have joined since the word was written.
            if let there = s.players, there.contains(n) || now.timeIntervalSince(f) < 20 { done.append(Visit(player: n, from: f, to: nil)) }
            else { close(n, max(last ?? f, s.players == nil ? s.at ?? f : f), guess: true) }
        }
        return done.filter { !Self.made(up: $0.player) }.sorted { $0.from < $1.from }
    }

    // MARK: solo games
    private var alone: [String: Visit] = [:]
    func soloBegan(_ id: String, _ player: String, _ at: Date = Date()) { alone[id] = Visit(player: player, from: at, to: nil, solo: true) }
    func soloEnded(_ id: String, _ at: Date = Date()) {
        guard var v = alone.removeValue(forKey: id), !Self.made(up: v.player) else { return }
        v.to = at; Self.add([v], to: solo)
    }
    /// A phone that drops out and is back within 3 minutes was there all along.
    func soloVisits() -> [Visit] {
        let was = Self.visits(in: solo, solo: true)
        var out: [Visit] = []
        for v in (was + alone.values.filter { !Self.made(up: $0.player) }).sorted(by: { $0.from < $1.from }) {
            if let i = out.lastIndex(where: { $0.player == v.player }), let e = out[i].to, v.from.timeIntervalSince(e) < 180 { out[i].to = v.to.map { max(e, $0) } }
            else { out.append(v) }
        }
        return out
    }

    // MARK: what the world has counted
    private var saved: [String: (looked: Date, changed: Date, value: [String: Any])] = [:]
    private static let number: NumberFormatter = { let f = NumberFormatter(); f.numberStyle = .decimal; f.locale = Locale(identifier: "en_US"); return f }()
    private func n(_ i: Int) -> String { Self.number.string(from: NSNumber(value: i)) ?? "\(i)" }
    private func i(_ v: Any?) -> Int { (v as? NSNumber)?.intValue ?? 0 }
    private func o(_ v: Any?) -> [String: Any] { v as? [String: Any] ?? [:] }
    private func rows(_ v: Any?) -> [[String: Any]] { (v as? [Any])?.compactMap { $0 as? [String: Any] } ?? [] }
    private var save: URL { world.appendingPathComponent("server/world") }
    /// One of the mod's own files. Empty for one the world doesn't have (yet).
    private func file(_ name: String) -> [String: Any] { o(nbt(save.appendingPathComponent("data/primordia_\(name).dat"))["data"]) }
    /// The same id whether it is written as four numbers or as text.
    private static func id(_ v: Any?) -> String? {
        if let s = v as? String { return s.lowercased() }
        guard let a = v as? [Int], a.count == 4 else { return nil }
        let h = a.map { String(format: "%08x", UInt32(truncatingIfNeeded: $0)) }.joined(), c = Array(h)
        return [c[0..<8], c[8..<12], c[12..<16], c[16..<20], c[20..<32]].map { String($0) }.joined(separator: "-")
    }
    static let stages = ["none": "Not hatched yet", "tide_pool": "Tide Pool", "creature": "Creature", "tribe": "Tribe", "civilization": "Civilization", "voyage": "Space"]
    private static let levels = [500, 1350, 2950, 4950] // DNA earned in all for levels 2 to 5, as in the mod's DnaRewards

    /// About one player, each a list of label and value in the order the page shows them. Whatever the world has nothing of is left out.
    struct About { var stage: String?, generation: Int?, main: [[String]] = [], more: [[String]] = [], story: [[String: Any]] = [] }
    func about(_ player: String) -> About {
        var a = About()
        guard let id = uuid(player) else { return a }
        let body = nbt(save.appendingPathComponent("playerdata/\(id).dat")), more = o(body["neoforge:attachments"])
        let form = o(more["primordia:form"]), evolution = o(more["primordia:evolution"]), journal = o(more["primordia:journal"]), tallies = o(o(journal["extras"])["tallies"])
        func main(_ k: String, _ v: Int, evenNone: Bool = false) { if v > 0 || evenNone { a.main.append([k, n(v)]) } }
        func extra(_ k: String, _ v: Int, evenNone: Bool = false) { if v > 0 || evenNone { a.more.append([k, n(v)]) } }
        if !body.isEmpty { let s = form["stage"] as? String ?? "none"; a.stage = Self.stages[s] ?? s; a.main.append(["Stage", a.stage!]) }
        let ever = i(evolution["lifetime_dna"])
        if !evolution.isEmpty { a.main.append(["Level", "\(1 + Self.levels.filter { ever >= $0 }.count) of 5"]) }
        let last = o(o((journal["bodies"] as? [Any])?.last)["body"]), g = max(i(o(last["evolution"])["generation"]), i(o(o(form["genome"])["evolution"])["generation"]))
        if g > 0 { a.generation = g; main("Generation", g) }
        if !evolution.isEmpty { main("DNA to spend", i(evolution["dna"]), evenNone: true); main("DNA earned", ever, evenNone: true) }
        let c = companions()[id] ?? (0, 0)
        if c.near + c.stored > 0 { main("Companions", c.near + c.stored); extra("Companions with them or nearby", c.near, evenNone: true); extra("Companions stored", c.stored, evenNone: true) }
        let hunts = o(o(o(o(evolution["stages"])["creature"])["goals"])["hunts"])
        main("Apexes settled with", (hunts["dealt"] as? [Any])?.count ?? 0); main("Species discovered", o(journal["species"]).count)
        for t in rows(file("tribes")["Tribes"]) where Self.id(t["Chief"]) == id { if let name = t["Name"] as? String { a.main.append(["Tribe", name + ", \(n((t["Members"] as? [Any])?.count ?? 0)) members"]) } }
        for t in rows(file("towns")["Towns"]) where Self.id(t["Leader"]) == id { if let name = t["Name"] as? String { a.main.append(["Town", name + (i(t["Level"]) > 0 ? ", level \(i(t["Level"]))" : "")]) } }
        let purse = o(file("money")["Purses"])[id]; main("Money", purse is NSNumber ? i(purse) : i(o(purse)["Balance"]))
        extra("Body parts unlocked", (evolution["unlocked"] as? [Any])?.count ?? 0)
        extra("Nests", rows(file("nests")["Nests"]).filter { Self.id($0["Owner"]) == id }.count)
        extra("Creatures born at the Nest", i(tallies["born_friends"])); extra("Companions lost", i(tallies["companions_lost"])); extra("Fossils found", i(tallies["fossils"])); extra("Migrations", i(tallies["migrations"]))
        a.story = Array(rows(journal["chronicle"]).reversed().lazy.compactMap { l in Self.story(l).map { ["text": $0, "day": self.i(l["day"])] } }.prefix(5))
        guard let d = try? Data(contentsOf: save.appendingPathComponent("stats/\(id).json")), let j = try? JSONSerialization.jsonObject(with: d) as? [String: Any], let s = j["stats"] as? [String: [String: Any]] else { return a }
        let t = s["minecraft:custom"] ?? [:], all = { (k: String) in (s[k] ?? [:]).values.reduce(0) { $0 + self.i($1) } }
        let cm = t.reduce(0) { $1.key.hasSuffix("_one_cm") && $1.key != "minecraft:fall_one_cm" ? $0 + i($1.value) : $0 }
        main("Deaths", i(t["minecraft:deaths"]), evenNone: true)
        a.more.append(["Distance travelled", cm < 100_000 ? "\(cm / 100) m" : String(format: "%.1f km", Double(cm) / 100_000)])
        extra("Creatures defeated", i(t["minecraft:mob_kills"]), evenNone: true); extra("Players defeated", i(t["minecraft:player_kills"]))
        extra("Blocks mined", all("minecraft:mined"), evenNone: true); extra("Items crafted", all("minecraft:crafted"), evenNone: true)
        return a
    }
    /// How many creatures each player has. The register knows those out in the world, the other file those kept at a Nest; one in both is stored.
    private func companions() -> [String: (near: Int, stored: Int)] {
        var stored: [String: Set<String>] = [:], out: [String: (near: Int, stored: Int)] = [:]
        let kept = file("creature_storage")
        for p in rows(kept["Players"]) { if let who = Self.id(p["Owner"]) { stored[who, default: []].formUnion(rows(p["Creatures"]).compactMap { Self.id($0["UUID"]) }) } }
        for p in rows(kept["Recovering"]) { if let who = Self.id(p["Owner"]), let c = Self.id(o(p["Creature"])["UUID"]) { stored[who, default: []].insert(c) } }
        for (who, l) in stored { out[who] = (0, l.count) }
        var seen = Set<String>()
        for m in rows(file("ownership")["Members"]) {
            guard let owner = m["Owner"] as? String, owner.hasPrefix("player:"), let c = Self.id(m["Entity"]) else { continue }
            let who = String(owner.dropFirst(7)).lowercased()
            if stored[who]?.contains(c) != true, seen.insert(c).inserted { out[who, default: (0, 0)].near += 1 }
        }
        return out
    }
    /// A line of the Journal in the Journal's own words. Nil for what happens too often to be news.
    static func story(_ l: [String: Any]) -> String? {
        let who = l["subject"] as? String ?? "", detail = l["detail"] as? String ?? ""
        switch l["kind"] as? String {
        case "milestone": return who.isEmpty ? nil : "Reached a goal: " + who
        case "level": return "Reached evolution level " + who
        case "evolved": return "Evolved into \(who), generation \(detail)"
        case "stage": return "Finished the \(stages[who] ?? who) stage" + (detail.isEmpty ? "" : " as " + detail)
        case "befriended": return "Befriended a \(who) for the first time"
        case "hunted": return "Hunted a \(who) for the first time"
        case "allied": return "The \(who) are now Allied"
        case "dominated": return "Dominated the " + who
        case "beast": return (["alpha": "Faced an alpha: ", "giant": "Felled a giant: ", "apex": "Settled with the apex: "][detail] ?? "Faced ") + who
        case "lost": return "Lost \(who), a companion"
        case "founded": return "Founded " + (["tribe": "the tribe ", "town": "the town of "][detail] ?? "") + who
        case "rival": return "Won the \(who) tribe"
        case "city": return who + " joined your town"
        case "fell":
            guard who.hasPrefix("cause:") else { return "Fell to the " + who }
            return ["fall": "Fell from a height", "drown": "Drowned", "lava": "Fell into lava", "inFire": "Burned", "onFire": "Burned", "starve": "Starved", "freeze": "Froze", "lightningBolt": "Struck by lightning", "cactus": "Pricked to death by a cactus"][String(who.dropFirst(6))] ?? "Died"
        default: return nil
        }
    }

    // MARK: the world itself
    private var size: (at: Date, bytes: Int)?
    func aboutWorld(now: Date = Date()) -> [String: Any] {
        var facts: [[String]] = []; let m = FileManager.default
        let level = o(nbt(save.appendingPathComponent("level.dat"))["Data"])
        if level["DayTime"] != nil { facts.append(["World day", n(i(level["DayTime"]) / 24000)]) }
        for t in rows(file("tribes")["Tribes"]) { if let name = t["Name"] as? String { facts.append(["Tribe", name + ", \(n((t["Members"] as? [Any])?.count ?? 0)) members"]) } }
        for t in rows(file("towns")["Towns"]) { if let name = t["Name"] as? String { facts.append(["Town", name + (i(t["Level"]) > 0 ? ", level \(i(t["Level"]))" : "")]) } }
        let cities = file("rival_cities"), held = rows(cities["Standings"]).filter { !o($0["Held"]).isEmpty }.count
        if held > 0 { facts.append(["Cities held", n(held)]) }
        let known = rows(cities["Cities"]).count; if known > 0 { facts.append(["Cities in the world", n(known)]) }
        if let v = (try? m.contentsOfDirectory(atPath: world.appendingPathComponent("server/mods").path))?.compactMap({ f in f.range(of: #"^primordia-\d[\w.+-]*\.jar$"#, options: .regularExpression).map { _ in String(f.dropFirst(10).dropLast(4)) } }).max() { facts.append(["Primordia", v]) }
        var out: [String: Any] = [:]
        if let d = try? Data(contentsOf: world.appendingPathComponent("status.json")), let j = try? JSONSerialization.jsonObject(with: d) as? [String: Any], status(now).players != nil, let t = (j["tickMs"] as? NSNumber)?.doubleValue {
            facts.append(["Speed", t < 40 ? "Smooth" : t < 50 ? "Nearly at its limit" : "Slow"])
        } else { facts.append(["Speed", "Asleep until somebody joins"]) }
        let copies = world.appendingPathComponent("backups"), newest = ((try? m.contentsOfDirectory(at: copies, includingPropertiesForKeys: [.contentModificationDateKey, .fileSizeKey])) ?? []).filter { $0.lastPathComponent.hasSuffix(".tar.gz") }
            .compactMap { u in (try? u.resourceValues(forKeys: [.contentModificationDateKey, .fileSizeKey])).flatMap { r in r.contentModificationDate.map { (at: $0, bytes: r.fileSize ?? 0) } } }.max { $0.at < $1.at }
        if let b = newest { out["backup"] = Self.ms(b.at); facts.append(["Backup size", Self.megabytes(b.bytes)]) }
        if size.map({ now.timeIntervalSince($0.at) > 600 }) ?? true, let e = m.enumerator(at: save, includingPropertiesForKeys: [.fileSizeKey]) {
            size = (now, e.reduce(0) { $0 + ((try? ($1 as? URL)?.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0) })
        }
        if let s = size, s.bytes > 0 { facts.append(["World size", Self.megabytes(s.bytes)]) }
        out["facts"] = facts; return out
    }
    private static func megabytes(_ b: Int) -> String { b < 1_000_000_000 ? "\(max(1, b / 1_000_000)) MB" : String(format: "%.1f GB", Double(b) / 1e9) }
    func uuid(_ player: String) -> String? {
        #if canImport(CryptoKit)
        // How a server that takes players at their word makes an id out of a name.
        var b = Array(Insecure.MD5.hash(data: Data("OfflinePlayer:\(player)".utf8))); b[6] = b[6] & 0x0f | 0x30; b[8] = b[8] & 0x3f | 0x80
        return UUID(uuid: (b[0], b[1], b[2], b[3], b[4], b[5], b[6], b[7], b[8], b[9], b[10], b[11], b[12], b[13], b[14], b[15])).uuidString.lowercased()
        #else
        guard let d = try? Data(contentsOf: world.appendingPathComponent("server/usercache.json")), let a = try? JSONSerialization.jsonObject(with: d) as? [[String: Any]] else { return nil }
        return a.first { $0["name"] as? String == player }?["uuid"] as? String
        #endif
    }
    /// A save, read from a copy so that the server is never in the way of it, nor it of the server, and looked at again after a minute at the earliest.
    /// One that can't be read just now (half written, say) leaves what was last known.
    private func nbt(_ u: URL) -> [String: Any] {
        let old = saved[u.path], now = Date()
        if let s = old, abs(now.timeIntervalSince(s.looked)) < 60 { return s.value }
        guard let t = (try? FileManager.default.attributesOfItem(atPath: u.path))?[.modificationDate] as? Date else { return [:] }
        if let s = old, s.changed == t { saved[u.path]!.looked = now; return s.value }
        let copy = FileManager.default.temporaryDirectory.appendingPathComponent("primordia-read-\(UUID().uuidString)")
        defer { try? FileManager.default.removeItem(at: copy) }
        guard (try? FileManager.default.copyItem(at: u, to: copy)) != nil, let d = Self.unzipped(copy) else { return old?.value ?? [:] }
        var r = NBT(bytes: [UInt8](d)); guard let v = r.root() else { return old?.value ?? [:] }
        saved[u.path] = (now, t, v); return v
    }
    static func unzipped(_ u: URL) -> Data? {
        let p = Process(), out = Pipe(); p.executableURL = URL(fileURLWithPath: "/usr/bin/gzip"); p.arguments = ["-dc", u.path]
        p.standardOutput = out; p.standardError = FileHandle.nullDevice; p.standardInput = FileHandle.nullDevice
        guard (try? p.run()) != nil else { return nil }
        let d = out.fileHandleForReading.readDataToEndOfFile(); p.waitUntilExit()
        return p.terminationStatus == 0 ? d : nil
    }

    // MARK: for the page
    private static func ms(_ d: Date) -> Int { Int((d.timeIntervalSince1970 * 1000).rounded()) }
    func report(now: Date = Date()) -> [String: Any] {
        let all = (shared(now: now) + soloVisits()).sorted { $0.from < $1.from }, known = Set(all.map(\.player))
        let recent = pieces.values.flatMap(\.moments).filter { known.contains($0.player) }.sorted { $0.at > $1.at }
            .reduce(into: [(m: Moment, times: Int)]()) { l, m in // the same thing again and again is one line
                if let n = l.last, n.m.player == m.player, n.m.text == m.text { l[l.count - 1].times += 1 } else { l.append((m, 1)) }
            }.prefix(20)
        return ["now": Self.ms(now),
                "sessions": all.map { v -> [String: Any] in
                    var o: [String: Any] = ["player": v.player, "from": Self.ms(v.from)]
                    if let t = v.to { o["to"] = Self.ms(t) }
                    if v.solo { o["solo"] = true }
                    if v.guess { o["guess"] = true }
                    return o
                },
                "players": known.sorted().map { p -> [String: Any] in
                    let a = about(p); var o: [String: Any] = ["name": p, "main": a.main, "more": a.more, "story": a.story]
                    if let s = a.stage { o["stage"] = s }
                    if let g = a.generation { o["generation"] = g }
                    return o
                },
                "recent": recent.map { ["at": Self.ms($0.m.at), "player": $0.m.player, "text": $0.m.text + ($0.times > 1 ? ", \($0.times) times" : "")] as [String: Any] },
                "world": aboutWorld(now: now)]
    }
}

/// Reads Minecraft's save format, as far as it takes to look something up. Gives nil for anything damaged.
struct NBT {
    let bytes: [UInt8]; private var i = 0
    init(bytes: [UInt8]) { self.bytes = bytes }
    private mutating func take(_ n: Int) -> ArraySlice<UInt8>? { guard n >= 0, n <= bytes.count - i else { return nil }; defer { i += n }; return bytes[i..<i + n] }
    private mutating func int(_ n: Int) -> Int? {
        guard let b = take(n) else { return nil }
        let v = b.reduce(UInt64(0)) { $0 << 8 | UInt64($1) }, s = UInt64(64 - n * 8)
        return Int(Int64(bitPattern: v << s) >> Int64(s))
    }
    private mutating func text() -> String? { guard let n = int(2), let b = take(n & 0xffff) else { return nil }; return String(decoding: b, as: UTF8.self) }
    mutating func root() -> [String: Any]? { guard int(1) == 10, text() != nil else { return nil }; return value(10, 0) as? [String: Any] }
    private mutating func value(_ type: Int, _ deep: Int) -> Any? {
        guard deep < 200 else { return nil }
        switch type {
        case 1: return int(1)
        case 2: return int(2)
        case 3: return int(4)
        case 4: return int(8)
        case 5: return int(4).map { Double(Float(bitPattern: UInt32(truncatingIfNeeded: $0))) }
        case 6: return int(8).map { Double(bitPattern: UInt64(bitPattern: Int64($0))) }
        case 11 where i + 4 <= bytes.count && bytes[i..<i + 4].elementsEqual([0, 0, 0, 4]): // an id
            i += 4; var a: [Int] = []; for _ in 0..<4 { guard let v = int(4) else { return nil }; a.append(v) }; return a
        case 7, 11, 12: guard let n = int(4), n >= 0, n <= bytes.count, take(n * (type == 7 ? 1 : type == 11 ? 4 : 8)) != nil else { return nil }; return n // only how many
        case 8: return text()
        case 9:
            guard let t = int(1), let n = int(4) else { return nil }
            var a: [Any] = []; if n <= 0 { return a }
            guard t != 0 else { return nil }
            for _ in 0..<n { guard let v = value(t, deep + 1) else { return nil }; a.append(v) }
            return a
        case 10:
            var o: [String: Any] = [:]
            while let t = int(1) { if t == 0 { return o }; guard let k = text(), let v = value(t, deep + 1) else { return nil }; o[k] = v }
            return nil
        default: return nil
        }
    }
}
