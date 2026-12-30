import Foundation
import Network
import Security

/// Line to the game itself. The mod listens on this Mac when it is started with -Dprimordia.phone, and takes one JSON object per line (docs/phone.md).
/// This side only passes messages along, and lets go of every key when the phone is gone.
final class Bridge {
    /// The game played alone listens here, the ones in the shared world on the numbers after it.
    static let solo: UInt16 = isDev ? UInt16(ProcessInfo.processInfo.environment["PRIMORDIA_BRIDGE"] ?? "") ?? 47810 : 47810
    private let port: UInt16
    init(port: UInt16) { self.port = port }
    /// The game only listens to someone who knows this. Made once, kept in a file only this user can read.
    static let token: String = {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("Primordia Link"), f = dir.appendingPathComponent("game-token")
        if let t = try? String(contentsOf: f, encoding: .utf8), t.count == 32 { return t }
        var b = [UInt8](repeating: 0, count: 16); _ = SecRandomCopyBytes(kSecRandomDefault, b.count, &b)
        let t = b.map { String(format: "%02x", $0) }.joined()
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        FileManager.default.createFile(atPath: f.path, contents: Data(t.utf8), attributes: [.posixPermissions: 0o600])
        return t
    }()
    static func javaArguments(_ port: UInt16) -> [String] { ["-Dprimordia.phone=\(port)", "-Dprimordia.phone.token=\(token)"] }

    /// A message from the game, and whether there is a game to talk to.
    var onMessage: (([String: Any]) -> Void)?, onUp: ((Bool) -> Void)?
    private(set) var up = false { didSet { if up != oldValue { log("game bridge \(port): \(up ? "connected" : "gone")"); onUp?(up) } } }

    private var link: NWConnection?, rest = Data(), down = Set<String>(), pointer: [String: Any]?
    private static let passed: Set<String> = ["move", "look", "key", "ptr", "scroll", "text", "press", "view"]

    /// Called every second while the game runs; does nothing when already connected.
    func connect() {
        guard link == nil else { return }
        let c = NWConnection(host: "127.0.0.1", port: NWEndpoint.Port(rawValue: port)!, using: .tcp); link = c
        (c.parameters.defaultProtocolStack.transportProtocol as? NWProtocolTCP.Options)?.noDelay = true
        c.stateUpdateHandler = { [weak self, weak c] s in
            guard let self, let c, c === link else { return }
            switch s {
            case .ready: write(["t": "hello", "v": 1, "token": Self.token]); read(c)
            case .failed, .waiting: if up { log("game bridge \(port): \(s)") }; close() // not listening: an older version of the mod, or still loading
            default: break
            }
        }
        c.start(queue: .main)
    }
    private func read(_ c: NWConnection) {
        c.receive(minimumIncompleteLength: 1, maximumLength: 65536) { [weak self, weak c] d, _, done, e in
            guard let self, let c, c === link else { return }
            if let d { rest.append(d) }
            while let n = rest.firstIndex(of: 10) {
                let line = rest[rest.startIndex..<n]; rest = Data(rest[(n + 1)...])
                guard let m = try? JSONSerialization.jsonObject(with: line) as? [String: Any], let t = m["t"] as? String else { continue }
                if t == "hello" { up = true; caps = Set(m["caps"] as? [String] ?? []); if away { tellAway() } }
                if up { onMessage?(m) }
            }
            if done || e != nil || rest.count > 1 << 20 { log("game bridge \(port): ended done=\(done) error=\(e.map { "\($0)" } ?? "-") waiting=\(rest.count)"); close() } else { read(c) }
        }
    }
    /// The phone has gone quiet, or is back. A game that knows about it lets go of everything, pauses and keeps the player safe (docs/phone.md).
    var away = false { didSet { if away != oldValue { log("game bridge \(port): phone \(away ? "away" : "back")"); if away { letGo() }; tellAway() } } }
    private var caps = Set<String>()
    private func tellAway() { if up, caps.contains("away") { write(["t": "away", "on": away]) } }
    /// The phone keeps nothing pressed, and nothing more of it gets through.
    func shut() { letGo(); closed = true }
    private var closed = false
    /// From the phone.
    func pass(_ m: [String: Any]) {
        guard up, !closed, let t = m["t"] as? String, Self.passed.contains(t) else { return }
        if t == "key", let id = m["id"] as? String { if m["down"] as? Bool == true { down.insert(id) } else { down.remove(id) } }
        if t == "ptr" { pointer = ["down", "move"].contains(m["p"] as? String) ? m : nil }
        write(m)
    }
    func letGo() {
        guard up else { return }
        for id in down { write(["t": "key", "id": id, "down": false]) }
        if var p = pointer { p["p"] = "cancel"; write(p) }
        write(["t": "move", "x": 0, "y": 0, "run": false]); down = []; pointer = nil
    }
    func close() {
        letGo(); let c = link; link = nil; rest = Data(); up = false
        // One that never got through has to be cancelled at once: left waiting it would still connect later, and the game drops the line it has for a new one.
        guard let c else { return }
        if c.state == .ready { c.send(content: nil, isComplete: true, completion: .contentProcessed { _ in c.cancel() }) } else { c.cancel() }
    }
    private func write(_ m: [String: Any]) {
        guard let d = try? JSONSerialization.data(withJSONObject: m), d.count < 8000 else { return }
        link?.send(content: d + [10], completion: .idempotent)
    }
}
