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
    struct Piece { var events: [(at: Date, what: What)] = [], last: Date?, read: UInt64 = 0, head = Data(), changed: Date? }
    private var pieces: [String: Piece] = [:]
    private static let stamp: DateFormatter = { let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "ddMMMyyyy HH:mm:ss.SSS"; return f }()
    /// Only lines the server says itself: what a player types in the chat has their name in front.
    private static let line = try! NSRegularExpression(pattern: #"^\[(\d\d[A-Za-z]{3}\d{4} [\d:.]{12})\] \[Server thread/INFO\] \[[^\]]*\]: (?:([A-Za-z0-9_]{3,16}) (joined|left) the game|Starting minecraft server version .*)$"#)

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
    private var saved: [String: (Date, [String: Any])] = [:]
    /// Label and value, in the order the page shows them. Empty for somebody the world has no save of.
    func counts(_ player: String) -> [[String]] {
        guard let id = uuid(player) else { return [] }
        let save = world.appendingPathComponent("server/world"), number = NumberFormatter(); number.numberStyle = .decimal; number.locale = Locale(identifier: "en_US")
        func n(_ i: Int) -> String { number.string(from: NSNumber(value: i)) ?? "\(i)" }
        var out: [[String]] = []
        let body = playerData(save.appendingPathComponent("playerdata/\(id).dat")), more = body["neoforge:attachments"] as? [String: Any] ?? [:]
        let stages = ["none": "Not hatched yet", "tide_pool": "Tide Pool", "creature": "Creature", "tribe": "Tribe", "civilization": "Civilization", "voyage": "Voyage"]
        if !body.isEmpty { let s = (more["primordia:form"] as? [String: Any])?["stage"] as? String ?? "none"; out.append(["Stage", stages[s] ?? s]) }
        if let e = more["primordia:evolution"] as? [String: Any] {
            out.append(["DNA earned", n(e["lifetime_dna"] as? Int ?? 0)])
            if let u = e["unlocked"] as? [Any] { out.append(["Body parts unlocked", n(u.count)]) }
        }
        guard let d = try? Data(contentsOf: save.appendingPathComponent("stats/\(id).json")), let j = try? JSONSerialization.jsonObject(with: d) as? [String: Any], let s = j["stats"] as? [String: [String: Any]] else { return out }
        func i(_ v: Any?) -> Int { (v as? NSNumber)?.intValue ?? 0 }
        let c = s["minecraft:custom"] ?? [:], all = { (k: String) in (s[k] ?? [:]).values.reduce(0) { $0 + i($1) } }
        let cm = c.reduce(0) { $1.key.hasSuffix("_one_cm") && $1.key != "minecraft:fall_one_cm" ? $0 + i($1.value) : $0 }
        out.append(["Distance travelled", cm < 100_000 ? "\(cm / 100) m" : String(format: "%.1f km", Double(cm) / 100_000)])
        out.append(["Creatures defeated", n(i(c["minecraft:mob_kills"]))])
        if i(c["minecraft:player_kills"]) > 0 { out.append(["Players defeated", n(i(c["minecraft:player_kills"]))]) }
        out.append(["Deaths", n(i(c["minecraft:deaths"]))])
        out.append(["Blocks mined", n(all("minecraft:mined"))])
        out.append(["Items crafted", n(all("minecraft:crafted"))])
        return out
    }
    private func uuid(_ player: String) -> String? {
        #if canImport(CryptoKit)
        // How a server that takes players at their word makes an id out of a name.
        var b = Array(Insecure.MD5.hash(data: Data("OfflinePlayer:\(player)".utf8))); b[6] = b[6] & 0x0f | 0x30; b[8] = b[8] & 0x3f | 0x80
        return UUID(uuid: (b[0], b[1], b[2], b[3], b[4], b[5], b[6], b[7], b[8], b[9], b[10], b[11], b[12], b[13], b[14], b[15])).uuidString.lowercased()
        #else
        guard let d = try? Data(contentsOf: world.appendingPathComponent("server/usercache.json")), let a = try? JSONSerialization.jsonObject(with: d) as? [[String: Any]] else { return nil }
        return a.first { $0["name"] as? String == player }?["uuid"] as? String
        #endif
    }
    private func playerData(_ u: URL) -> [String: Any] {
        guard let t = (try? FileManager.default.attributesOfItem(atPath: u.path))?[.modificationDate] as? Date else { return [:] }
        if let s = saved[u.path], s.0 == t { return s.1 }
        guard let d = Self.unzipped(u) else { return saved[u.path]?.1 ?? [:] }
        var r = NBT(bytes: [UInt8](d)); let v = r.root() ?? [:]; saved[u.path] = (t, v); return v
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
        let all = (shared(now: now) + soloVisits()).sorted { $0.from < $1.from }
        return ["now": Self.ms(now),
                "sessions": all.map { v -> [String: Any] in
                    var o: [String: Any] = ["player": v.player, "from": Self.ms(v.from)]
                    if let t = v.to { o["to"] = Self.ms(t) }
                    if v.solo { o["solo"] = true }
                    if v.guess { o["guess"] = true }
                    return o
                },
                "players": Set(all.map(\.player)).sorted().map { ["name": $0, "stats": counts($0)] as [String: Any] }]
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
