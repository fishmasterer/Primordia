import Foundation

/// Which phone is which player. A phone is known by its device in the Tailscale network, which it cannot choose or fake,
/// so nobody types more than a name once, and nobody opens another phone's save.
final class Players {
    struct Phone: Codable { var device = "", names: [String] = [], solo: String? }
    /// The solo save in the "Primordia Phone" instance. It belongs to the first phone that plays alone; the others get a folder each.
    static let main = "main"
    private(set) var all: [String: Phone] = [:]
    private let file = supportFolder.appendingPathComponent("players.json")
    private var readable = true

    init() {
        guard let d = try? Data(contentsOf: file) else { return }
        // A file that cannot be read is left as it is, and nobody is let into a save by mistake.
        do { all = try JSONDecoder().decode([String: Phone].self, from: d) } catch { readable = false; log("players: \(error)") }
    }
    var problem: String? { readable ? nil : "The Mac cannot read its list of players." }
    private func change(_ key: String, _ how: (inout Phone) -> Void) { var p = all[key] ?? Phone(); how(&p); all[key] = p; save() }
    private func save() {
        guard readable else { return }
        let e = JSONEncoder(); e.outputFormatting = [.prettyPrinted, .sortedKeys]
        do { try e.encode(all).write(to: file, options: .atomic) } catch { log("players: not saved (\(error))") }
    }

    func saw(_ key: String, _ device: String) { if all[key]?.device != device { change(key) { $0.device = device } } }
    /// The name a phone plays under now is the first. Its earlier ones stay its own, so it can go back to them.
    func name(_ key: String) -> String? { all[key]?.names.first }
    func owner(_ name: String) -> String? { all.first { $0.value.names.contains { $0.lowercased() == name.lowercased() } }?.key }
    func claim(_ name: String, _ key: String) {
        guard self.name(key) != name else { return }
        change(key) { p in p.names.removeAll { $0.lowercased() == name.lowercased() }; p.names.insert(name, at: 0) }
    }
    /// Which solo save is this phone's, making one the first time.
    func solo(_ key: String) -> String {
        if let s = all[key]?.solo { return s }
        let used = Set(all.values.compactMap(\.solo))
        var s = Self.main
        if used.contains(s) {
            let plain = String(key.filter { $0.isASCII && ($0.isLetter || $0.isNumber) }.prefix(40)); s = plain
            var n = 2; while used.contains(s) { s = "\(plain)-\(n)"; n += 1 }
        }
        change(key) { $0.solo = s }; return s
    }
    /// Names and solo save go to another phone, say after a reinstall. What that one had stays its own only as far as names go.
    func move(_ from: String, _ to: String) {
        guard let old = all[from], all[to] != nil, from != to else { return }
        change(to) { p in p.names = old.names + p.names; if let s = old.solo { p.solo = s } }
        change(from) { $0.names = []; $0.solo = nil }
        log("players: \(old.names.first ?? old.device) moved to \(all[to]!.device)")
    }
    /// Frees the names. Saves stay on disk. The main save keeps its phone, or the next one to press Solo would get it.
    func forget(_ key: String) {
        guard let p = all[key] else { return }
        if p.solo == Self.main { change(key) { $0.names = [] } } else { all[key] = nil; save() }
        log("players: forgot \(p.names.first ?? p.device)")
    }
}
