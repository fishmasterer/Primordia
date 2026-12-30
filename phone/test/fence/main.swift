import Foundation
// swiftc mac/Sources/Fence.swift test/fence/main.swift -o /tmp/fence && /tmp/fence
var bad = false; let t0 = Date(timeIntervalSince1970: 0)
func check(_ n: String, _ said: [(Double, Bool, String)], later: Double? = nil, _ want: Fence.Verdict) {
    var f = Fence(), v = Fence.Verdict.fine
    for (t, w, s) in said { v = f.see(world: w, screen: s, at: t0 + t) }
    if let later { v = f.verdict(at: t0 + later) }
    print(v == want ? "ok" : "WRONG", n, v == want ? "" : "\(v)"); bad = bad || v != want
}
check("opening: the title screen passes by", [(0, false, "TitleScreen")], later: 3, .blocked)
check("opening: stuck at the title screen", [(0, false, "TitleScreen")], later: 21, .out)
check("opening: a slow join is waited for", [(0, false, "TitleScreen"), (1, false, "ConnectScreen")], later: 60, .blocked)
check("opening: a question can be answered", [(0, false, "ConfirmScreen")], .fine)
check("opening: the server says no", [(0, false, "ConnectScreen"), (1, false, "DisconnectedScreen")], .out)
check("in the world, any screen", [(0, false, "TitleScreen"), (5, true, ""), (9, true, "PauseScreen")], .fine)
check("disconnect", [(5, true, "PauseScreen"), (6, false, "JoinMultiplayerScreen")], .out)
check("kicked", [(5, true, ""), (6, false, "DisconnectedScreen")], .out)
check("save and quit: saving", [(5, true, "PauseScreen"), (6, false, "GenericMessageScreen")], later: 8, .blocked)
check("save and quit: saved", [(5, true, "PauseScreen"), (6, false, "GenericMessageScreen"), (8, false, "TitleScreen")], .out)
check("save and quit: Primordia's own title screen", [(5, true, "PauseScreen"), (6, false, "PrimordiaTitleScreen")], .out)
check("opening: Primordia's own title screen passes by", [(0, false, "PrimordiaTitleScreen")], later: 3, .blocked)
check("a moment without a player on the way to another place", [(5, true, ""), (6, false, "ReceivingLevelScreen"), (7, true, "")], .fine)
print(bad ? "WRONG" : "all passed"); exit(bad ? 1 : 0)
