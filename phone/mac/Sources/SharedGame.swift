import AppKit
import CryptoKit

/// The world several players share: a server on this Mac that only this Mac can reach (docs/shared-world.md). The script does the work.
/// It backs the world up at each start, and the server saves and stops by itself when nobody has been in for 5 minutes.
enum SharedWorld {
    static let folder = supportFolder.appendingPathComponent("Shared World")
    static let port = isDev ? 47701 : 47700
    /// The mod the server runs with.
    static var mod: URL? { SharedGame.mod(in: folder.appendingPathComponent("server/mods")) }
    /// Starts it unless it runs, and comes back when it can be joined. Nil when it went well, otherwise why not. Slow: not for the main queue.
    static func start(_ mod: URL) -> String? {
        let p = Process(); p.executableURL = URL(fileURLWithPath: "/bin/bash")
        p.arguments = [Bundle.main.resourceURL!.appendingPathComponent("shared-world.sh").path, "start", "--mod", mod.path]
        p.environment = ProcessInfo.processInfo.environment.merging(["PRIMORDIA_SHARED_DIR": folder.path, "PRIMORDIA_SHARED_PORT": "\(port)", "PRIMORDIA_SHARED_VIEW": "8", "PRIMORDIA_SHARED_SIMULATION": "6"]) { $1 }
        // A file and not a pipe: the server outlives the script and would keep a pipe open.
        let said = supportFolder.appendingPathComponent("shared-world.log"); FileManager.default.createFile(atPath: said.path, contents: nil)
        guard let out = try? FileHandle(forWritingTo: said) else { return "The shared world could not start." }
        p.standardOutput = FileHandle.nullDevice; p.standardError = out; p.standardInput = FileHandle.nullDevice
        do { try p.run() } catch { return "The shared world could not start." }
        p.waitUntilExit()
        if p.terminationStatus == 0 { return nil }
        let words = (try? String(contentsOf: said, encoding: .utf8)) ?? ""
        log("shared world: \(p.terminationStatus) \(words)")
        let why = words.split(separator: "\n").last.map { String($0.prefix(160)) } ?? ""
        return p.terminationStatus == 3 ? "The shared world has not been set up on the Mac yet." : "The shared world did not start. \(why)"
    }

    // MARK: copies while it is played
    private static let copying = DispatchQueue(label: "shared world copies", qos: .utility)
    nonisolated(unsafe) private static var copies = WorldCopies() // on `copying` only
    /// Called every now and then. Copies the world when it is time.
    static func keepCopies() {
        copying.async {
            guard let n = WorldCopies.players(folder.appendingPathComponent("status.json")), copies.due(players: n) else { return }
            let p = Process(), said = Pipe(); p.executableURL = URL(fileURLWithPath: "/bin/bash")
            p.arguments = [Bundle.main.resourceURL!.appendingPathComponent("shared-world.sh").path, "live-backup"]
            p.environment = ProcessInfo.processInfo.environment.merging(["PRIMORDIA_SHARED_DIR": folder.path]) { $1 }
            p.standardOutput = said; p.standardError = said; p.standardInput = FileHandle.nullDevice
            do { try p.run() } catch { log("shared world: could not copy: \(error.localizedDescription)"); return }
            let words = String(decoding: said.fileHandleForReading.readDataToEndOfFile(), as: UTF8.self).split(separator: "\n").joined(separator: " "); p.waitUntilExit()
            log("shared world: \(p.terminationStatus == 0 ? "copy" : "no copy (\(p.terminationStatus))") \(words)")
        }
    }
}

/// The one world somebody who plays alone goes straight into: the one played last, or a new one.
enum SoloWorld {
    private static let one = DispatchQueue(label: "making worlds")
    static func latest(_ saves: URL) -> String? {
        let all = (try? FileManager.default.contentsOfDirectory(at: saves, includingPropertiesForKeys: nil)) ?? []
        func played(_ u: URL) -> Date? { (try? FileManager.default.attributesOfItem(atPath: u.appendingPathComponent("level.dat").path))?[.modificationDate] as? Date }
        return all.compactMap { u in played(u).map { (u.lastPathComponent, $0) } }.max { $0.1 < $1.1 }?.0
    }
    /// Slow: not for the main queue. Nil when it went well, otherwise why not.
    static func make(_ saves: URL, _ mod: URL) -> String? {
        one.sync {
            if latest(saves) != nil { return nil }
            let p = Process(), said = Pipe(); p.executableURL = URL(fileURLWithPath: "/bin/bash")
            p.arguments = [Bundle.main.resourceURL!.appendingPathComponent("make-world.sh").path, SharedWorld.folder.path, mod.path, saves.path]
            p.environment = ProcessInfo.processInfo.environment.merging(["PRIMORDIA_MAKING_PORT": isDev ? "47703" : "47702"]) { $1 }
            p.standardOutput = FileHandle.nullDevice; p.standardError = said; p.standardInput = FileHandle.nullDevice
            do { try p.run() } catch { return "A new world could not be made." }
            p.waitUntilExit()
            if p.terminationStatus == 0 { log("solo world: made one in \(saves.path)"); return nil }
            log("solo world: \(p.terminationStatus) \(String(decoding: said.fileHandleForReading.availableData, as: UTF8.self))")
            return p.terminationStatus == 3 ? "The shared world has not been set up on the Mac yet, and new worlds are made with it." : "A new world could not be made."
        }
    }
}

/// One player's copy of the game, in the shared world or, for phones that do not own the main save, with worlds of its own. It has a folder of its own, takes the mod from the phone's own copy so that everybody
/// has the same one, and starts without Prism Launcher, which can only open an instance once.
final class SharedGame: Game {
    static let games = supportFolder.appendingPathComponent("Shared Games")
    static let solos = supportFolder.appendingPathComponent("Solo Games")
    let name: String, slot: Int
    /// The folder of a phone's own save, nil in the shared world.
    let alone: String?
    /// The phone's width for its height, so the window opens in the right shape.
    var shape = 16.0 / 9, lines = 1200.0
    init(name: String, slot: Int, alone: String? = nil) { self.name = name; self.slot = slot; self.alone = alone }

    /// Letters, digits and underscores. The server knows players by their name alone.
    static func allowed(_ n: String) -> Bool { n.range(of: "^[A-Za-z0-9_]{3,16}$", options: .regularExpression) != nil }

    /// How the player with this name wrote it the first time.
    static func spelling(_ n: String) -> String {
        guard let was = try? String(contentsOf: games.appendingPathComponent("\(n.lowercased())/name.txt"), encoding: .utf8), was.lowercased() == n.lowercased() else { return n }
        return was
    }
    override var tag: String { alone.map { " solo \($0)" } ?? " \(name.lowercased())" }
    override var workFolder: URL { alone.map { Self.solos.appendingPathComponent($0) } ?? Self.games.appendingPathComponent(name.lowercased()) }
    override var backups: URL? { alone.map { Self.backups.appendingPathComponent($0) } }
    override var bridgePort: UInt16 { Bridge.solo + UInt16(slot) + (isDev ? 20 : 0) }
    override var usualKey: String { alone == nil ? "startSeconds shared" : "startSeconds solo" }
    override var patience: Double { 700 } // a new world takes the server a while
    override var stays: Bool { false }
    /// The shared world cannot pause, and the mod keeps the player safe for 6 minutes at most: never more than 5 there.
    override var grace: Double { alone == nil ? min(300, super.grace) : super.grace }
    override var neverOpened: String { "The game did not open." }

    override func open() {
        state = .starting(Date()); step = alone == nil ? "world" : SoloWorld.latest(workFolder.appendingPathComponent("saves")) == nil ? "making" : nil
        let folder = workFolder, port = bridgePort, alone = alone != nil, wide = Int((lines / 2 * shape).rounded()), high = Int(lines / 2), name = name
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            var problem: String?, make: Start?
            if let mod = Self.mod() {
                problem = alone ? SoloWorld.make(folder.appendingPathComponent("saves"), mod) : SharedWorld.start(mod)
                // The server's own file: were it still running with an older one, the two could not talk.
                let mod = alone ? mod : SharedWorld.mod ?? mod
                if problem == nil { do { make = try Self.prepare(folder, mod, name, port, alone, wide, high) } catch { log("shared game: \(error)"); problem = "The game could not be prepared on the Mac." } }
            } else { problem = "The \(Game.instance) game copy is missing on the Mac." }
            DispatchQueue.main.async {
                guard let self, case .starting = self.state else { return }
                self.step = nil
                if let problem { self.state = .failed(problem); return }
                make?.run { [weak self] e in
                    log("shared game: \(e)")
                    DispatchQueue.main.async { if let self, self.progress != nil { self.state = .failed("The game did not start.") } }
                }
            }
        }
    }

    // MARK: starting it
    /// Where the phone's own copy keeps its mods. A dev copy can try another one: PRIMORDIA_MODS=<folder>.
    static let ownMods = isDev ? ProcessInfo.processInfo.environment["PRIMORDIA_MODS"].map { URL(fileURLWithPath: $0) } ?? Game.folder.appendingPathComponent("minecraft/mods") : Game.folder.appendingPathComponent("minecraft/mods")
    static func mod(in mods: URL = ownMods) -> URL? {
        let all = (try? FileManager.default.contentsOfDirectory(at: mods, includingPropertiesForKeys: nil)) ?? []
        return all.first { $0.lastPathComponent.hasPrefix("primordia-") && $0.pathExtension == "jar" }
    }
    private static let prism = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("PrismLauncher")
    private struct Missing: Error { let what: String }

    /// What it takes to start a game.
    struct Start {
        let app: URL?
        let java: URL, folder: URL, out: URL, arguments: [String], environment: [String: String]
        /// Opened by macOS and not by this app: what this app starts itself counts as part of it, and then every phone hears all the games.
        /// The launcher in it goes to the folder and writes to the file, which can't be asked of macOS.
        func run(_ failed: @escaping @Sendable (Error) -> Void) {
            if let app {
                let c = NSWorkspace.OpenConfiguration(); c.arguments = arguments; c.activates = false; c.addsToRecentItems = false; c.createsNewApplicationInstance = true
                c.environment = environment.merging(["PRIMORDIA_FOLDER": folder.path, "PRIMORDIA_OUT": out.path]) { $1 }
                NSWorkspace.shared.openApplication(at: app, configuration: c) { _, e in if let e { failed(e) } }
                return
            }
            do {
                let p = Process(), h = try FileHandle(forWritingTo: out)
                p.executableURL = java; p.currentDirectoryURL = folder; p.standardOutput = h; p.standardError = h; p.standardInput = FileHandle.nullDevice
                p.arguments = arguments; p.environment = ProcessInfo.processInfo.environment.merging(environment) { $1 }
                try p.run()
            } catch { failed(error) }
        }
    }

    private static func prepare(_ d: URL, _ mod: URL, _ given: String, _ port: UInt16, _ alone: Bool, _ wide: Int, _ high: Int) throws -> Start {
        // A save of one's own keeps the name it began with: what a player owns there hangs on it.
        let name = alone ? (try? String(contentsOf: d.appendingPathComponent("name.txt"), encoding: .utf8)) ?? given : given
        let f = FileManager.default, solo = Game.folder.appendingPathComponent("minecraft"), mods = d.appendingPathComponent("mods"), jar = mods.appendingPathComponent(mod.lastPathComponent)
        try f.createDirectory(at: mods, withIntermediateDirectories: true)
        if !f.contentsEqual(atPath: mod.path, andPath: jar.path) {
            for old in try f.contentsOfDirectory(at: mods, includingPropertiesForKeys: nil) where old.lastPathComponent.hasPrefix("primordia-") { try f.removeItem(at: old) }
            try f.copyItem(at: mod, to: jar)
        }
        // Thumbwise only changes how touch feels, and the server knows nothing of it: the one in the phone's own copy, or none.
        let feel = "thumbwise-", own = try f.contentsOfDirectory(at: ownMods, includingPropertiesForKeys: nil).first { $0.lastPathComponent.hasPrefix(feel) && $0.pathExtension == "jar" }
        if own.map({ f.contentsEqual(atPath: $0.path, andPath: mods.appendingPathComponent($0.lastPathComponent).path) }) != true {
            for old in try f.contentsOfDirectory(at: mods, includingPropertiesForKeys: nil) where old.lastPathComponent.hasPrefix(feel) { try f.removeItem(at: old) }
            if let own { try f.copyItem(at: own, to: mods.appendingPathComponent(own.lastPathComponent)) }
        }
        try Data(name.utf8).write(to: d.appendingPathComponent("name.txt"))
        let options = d.appendingPathComponent("options.txt")
        if !f.fileExists(atPath: options.path) {
            // Settings as in the game played alone, the first time.
            // The far view and the clouds cost the Mac most, and the server only sends 8 chunks around a player.
            let own = ["renderDistance": "8", "simulationDistance": "6", "renderClouds": "\"false\"", "entityDistanceScaling": "0.75", "pauseOnLostFocus": "false"]
            let was = (try? String(contentsOf: solo.appendingPathComponent("options.txt"), encoding: .utf8))?.split(separator: "\n").map(String.init) ?? []
            let kept = was.filter { l in !own.keys.contains { l.hasPrefix($0 + ":") } }
            try (kept + own.map { "\($0.key):\($0.value)" }).joined(separator: "\n").appending("\n").write(to: options, atomically: true, encoding: .utf8)
            try? f.createDirectory(at: d.appendingPathComponent("config"), withIntermediateDirectories: true)
            try? f.copyItem(at: solo.appendingPathComponent("config/primordia-client.toml"), to: d.appendingPathComponent("config/primordia-client.toml"))
        }
        let out = d.appendingPathComponent("out.txt"); f.createFile(atPath: out.path, contents: nil)
        let java = try java()
        // The same as Prism would run, with a name in place of an account.
        let join = alone ? ["--quickPlaySingleplayer", SoloWorld.latest(d.appendingPathComponent("saves")) ?? ""] : ["--quickPlayMultiplayer", "127.0.0.1:\(SharedWorld.port)"]
        let start = ["-XstartOnFirstThread", "-Xmx3g", "-Xms512m", "-XX:+UnlockDiagnosticVMOptions", "-XX:-UseBASE64Intrinsics"] + Bridge.javaArguments(port)
        let game: [String] = [
            "-cp", try classPath().joined(separator: ":"), "io.github.zekerzhayard.forgewrapper.installer.Main",
            "--username", name, "--version", minecraft, "--gameDir", d.path, "--assetsDir", prism.appendingPathComponent("assets").path, "--assetIndex", "17",
            "--uuid", offlineID(name), "--accessToken", "0", "--userType", "legacy", "--versionType", "release",
            "--fml.neoForgeVersion", neoForge, "--fml.fmlVersion", "4.0.45", "--fml.mcVersion", minecraft, "--fml.neoFormVersion", "20240808.144430",
            "--launchTarget", "forgeclient", "--width", "\(wide)", "--height", "\(high)"]
        return Start(app: try ownApp(d), java: java, folder: d, out: out, arguments: start + game + join,
                     environment: ["PRIMORDIA_JAVA": java.deletingLastPathComponent().deletingLastPathComponent().path])
    }
    private static let minecraft = "1.21.1", neoForge = "21.1.268"
    /// This player's game as an app of its own. macOS takes sound by app, and every plain `java` is the same one to it: each phone then hears all the games.
    private static func ownApp(_ d: URL) throws -> URL? {
        guard let launcher = Bundle.main.url(forResource: "java-launcher", withExtension: nil) else { log("shared game: no launcher, so games may hear each other"); return nil }
        let f = FileManager.default, c = d.appendingPathComponent("Primordia.app/Contents"), exe = c.appendingPathComponent("MacOS/java")
        let id = "local.primordia.game." + d.lastPathComponent.map { $0.isASCII && ($0.isLetter || $0.isNumber) ? String($0) : "-" }.joined()
        let info: [String: Any] = ["CFBundleIdentifier": id, "CFBundleName": "Primordia", "CFBundleExecutable": "java", "CFBundlePackageType": "APPL", "NSHighResolutionCapable": true, "LSAppNapIsDisabled": true]
        try f.createDirectory(at: exe.deletingLastPathComponent(), withIntermediateDirectories: true)
        try PropertyListSerialization.data(fromPropertyList: info, format: .xml, options: 0).write(to: c.appendingPathComponent("Info.plist"))
        if !f.contentsEqual(atPath: launcher.path, andPath: exe.path) { try? f.removeItem(at: exe); try f.copyItem(at: launcher, to: exe) }
        return d.appendingPathComponent("Primordia.app")
    }
    private static func java() throws -> URL {
        for s in ["java/java-runtime-delta/jre.bundle/Contents/Home/bin/java", "java/java-runtime-delta/bin/java"] {
            let u = prism.appendingPathComponent(s); if FileManager.default.isExecutableFile(atPath: u.path) { return u }
        }
        throw Missing(what: "java")
    }
    /// The id the game gives a name that plays without an account.
    private static func offlineID(_ name: String) -> String {
        var h = Array(Insecure.MD5.hash(data: Data("OfflinePlayer:\(name)".utf8))); h[6] = h[6] & 0x0f | 0x30; h[8] = h[8] & 0x3f | 0x80
        return h.map { String(format: "%02x", $0) }.joined()
    }
    /// What Prism has downloaded for its own instance, read from its lists.
    private static func classPath() throws -> [String] {
        let libraries = prism.appendingPathComponent("libraries")
        func path(_ n: String) -> String {
            var c = n.components(separatedBy: ":"), ext = "jar"
            if let l = c.last, let at = l.firstIndex(of: "@") { ext = String(l[l.index(after: at)...]); c[c.count - 1] = String(l[..<at]) }
            return libraries.appendingPathComponent("\(c[0].replacingOccurrences(of: ".", with: "/"))/\(c[1])/\(c[2])/\(c[1])-\(c[2])\(c.count > 3 ? "-\(c[3])" : "").\(ext)").path
        }
        var order: [String] = [], all: [String: String] = [:]
        for file in ["org.lwjgl3/3.3.3", "net.minecraft/\(minecraft)", "net.neoforged/\(neoForge)"] {
            guard let j = try JSONSerialization.jsonObject(with: Data(contentsOf: prism.appendingPathComponent("meta/\(file).json"))) as? [String: Any] else { throw Missing(what: file) }
            for l in j["libraries"] as? [[String: Any]] ?? [] {
                if let rules = l["rules"] as? [[String: Any]], !rules.contains(where: { r in
                    let os = (r["os"] as? [String: Any])?["name"] as? String; return r["action"] as? String == "allow" && (os == nil || os == "osx-arm64") }) { continue }
                guard let n = l["name"] as? String else { continue }
                var k = n.components(separatedBy: ":"); k.remove(at: 2)
                let key = k.joined(separator: ":"); if all[key] == nil { order.append(key) }; all[key] = path(n) // a later list has the newer one
            }
        }
        order.append("minecraft"); all["minecraft"] = path("com.mojang:minecraft:\(minecraft):client")
        let paths = order.compactMap { all[$0] }
        if let gone = paths.first(where: { !FileManager.default.fileExists(atPath: $0) }) { throw Missing(what: gone) }
        return paths
    }
}
