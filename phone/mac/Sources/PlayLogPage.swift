import AppKit

private let playLogQ = DispatchQueue(label: "play log", qos: .userInitiated)
private let playLog = PlayLog(world: SharedWorld.folder, kept: supportFolder.appendingPathComponent("Shared Visits.jsonl"), solo: supportFolder.appendingPathComponent("Solo Visits.jsonl")) // on `playLogQ` only

/// The owner's page of who plays and when. It opens on this Mac, and on devices ticked in the menu. To everybody else it isn't there.
extension AppDelegate {
    private static let key = "devicesThatSeeWhoPlays"
    var playLogDevices: Set<String> { get { Set(settings.stringArray(forKey: Self.key) ?? []) } set { settings.set(newValue.sorted(), forKey: Self.key) } }

    func whoPlays(_ r: Request, _ done: @escaping (Response) -> Void) {
        let page = webRoot.appendingPathComponent("owner/players.html") // in a folder, where the route for plain files can't reach it
        let answer = {
            playLogQ.async {
                if r.path == "/players/data" { return done(.json(playLog.report())) }
                done((try? Data(contentsOf: page)).map { Response(type: "text/html; charset=utf-8", body: $0) } ?? .text(404, "Not found"))
            }
        }
        if r.from == nil || r.from == info?.ip { return answer() }
        identify(r, "") { [self] who in !who.isEmpty && playLogDevices.contains(who) ? answer() : done(.text(404, "Not found")) }
    }
    /// Called every now and then, so that visits are written down before the server throws its old logs away.
    static func keepPlayLog() { playLogQ.async { _ = playLog.shared() } }
    /// Solo games are noted here, since no server sees them.
    func noteSolo(_ s: Seat, _ id: String, began: Bool) {
        guard s.name == nil, s.game != nil else { return }
        let who = players.name(s.phone) ?? players.all[s.phone]?.device ?? "Unnamed phone", at = Date()
        playLogQ.async { if began { playLog.soloBegan(id, who, at) } else { playLog.soloEnded(id, at) } }
    }
    /// Called when quitting: waits until the last solo games are written down.
    func finishPlayLog() { playLogQ.sync {} }

    func addPlayLog(_ m: NSMenu) {
        guard info != nil else { return }
        m.addItem(.separator())
        add(m, "See Who's Playing", #selector(openPlayLog))
        let sub = NSMenu(); sub.autoenablesItems = false
        for (key, p) in players.all.sorted(by: { $0.value.device.lowercased() < $1.value.device.lowercased() }) where key.hasPrefix("node:") {
            let device = p.device.isEmpty ? "Unknown device" : p.device
            add(sub, p.names.first.map { "\($0) (\(device))" } ?? device, #selector(togglePlayLog(_:)), playLogDevices.contains(key)).representedObject = key
        }
        if !sub.items.isEmpty { m.addItem(withTitle: "Devices That Can See It", action: nil, keyEquivalent: "").submenu = sub }
    }
    @objc func openPlayLog() { if let i = info, let u = URL(string: i.numberURL + "players") { NSWorkspace.shared.open(u) } }
    @objc func togglePlayLog(_ i: NSMenuItem) { if let k = i.representedObject as? String { playLogDevices.formSymmetricDifference([k]) } }
}
