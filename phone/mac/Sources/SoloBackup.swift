import Foundation

/// Dated copies of the worlds one phone has to itself, made when its game closes. The shared world has its own (shared-world.sh).
enum SoloBackup {
    static let keep = 5
    private static let one = DispatchQueue(label: "solo backups", qos: .utility)

    /// Only while no game has these worlds open. What takes long goes on by itself after, and `done` hears the new file's name, or why there is none.
    /// Nothing happens when nobody has played since the last copy.
    static func make(of saves: URL, in folder: URL, now: Date = Date(), done: @escaping (String) -> Void = { _ in }) {
        nonisolated(unsafe) let f = FileManager.default
        guard let played = lastPlayed(saves), played > (all(folder).last.flatMap(changed) ?? .distantPast) else { return }
        // Left by a copy that was cut short.
        for old in (try? f.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil)) ?? [] where old.lastPathComponent.hasPrefix("copying-") && (changed(old) ?? Date()) < Date().addingTimeInterval(-3600) { try? f.removeItem(at: old) }
        // A clone takes no time and no space, and the game may open again at once.
        let still = folder.appendingPathComponent("copying-\(UUID().uuidString)")
        do {
            try f.createDirectory(at: still, withIntermediateDirectories: true)
            try f.copyItem(at: saves, to: still.appendingPathComponent("saves"))
        } catch { try? f.removeItem(at: still); done("could not copy: \(error.localizedDescription)"); return }
        let d = DateFormatter(); d.locale = Locale(identifier: "en_US_POSIX"); d.dateFormat = "yyyy-MM-dd-HHmmss"
        let to = folder.appendingPathComponent("solo-\(d.string(from: now)).tar.gz")
        one.async {
            defer { try? f.removeItem(at: still) }
            let part = still.appendingPathComponent("part"), p = Process()
            p.executableURL = URL(fileURLWithPath: "/usr/bin/tar"); p.arguments = ["-czf", part.path, "-C", still.path, "saves"]
            p.standardOutput = FileHandle.nullDevice; p.standardError = FileHandle.nullDevice; p.standardInput = FileHandle.nullDevice
            do {
                try p.run(); p.waitUntilExit()
                guard p.terminationStatus == 0 else { done("tar gave up (\(p.terminationStatus))"); return }
                try f.moveItem(at: part, to: to)
            } catch { done("could not pack: \(error.localizedDescription)"); return }
            for old in all(folder).dropLast(keep) { try? f.removeItem(at: old) }
            done(to.lastPathComponent)
        }
    }
    /// Until those begun are finished: the app is quitting.
    static func finish() { one.sync {} }

    /// Oldest first.
    static func all(_ folder: URL) -> [URL] {
        ((try? FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil)) ?? [])
            .filter { $0.lastPathComponent.hasPrefix("solo-") && $0.lastPathComponent.hasSuffix(".tar.gz") }.sorted { $0.lastPathComponent < $1.lastPathComponent }
    }
    private static func changed(_ u: URL) -> Date? { (try? FileManager.default.attributesOfItem(atPath: u.path))?[.modificationDate] as? Date }
    private static func lastPlayed(_ saves: URL) -> Date? {
        ((try? FileManager.default.contentsOfDirectory(at: saves, includingPropertiesForKeys: nil)) ?? []).compactMap { changed($0.appendingPathComponent("level.dat")) }.max()
    }
}
