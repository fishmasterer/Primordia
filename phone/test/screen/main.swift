// swiftc mac/Sources/Screen.swift test/screen/main.swift -o /tmp/screen && /tmp/screen
import Foundation
var bad = 0
func check(_ what: String, _ ok: Bool) { print(ok ? "ok  " : "BAD ", what); if !ok { bad += 1 } }
func w(_ s: Bool, began: Bool = false, here: Bool = false, allowed: Bool = true, _ alone: Double) -> Screen.Want { Screen.want(streaming: s, began: began, playedHere: here, allowed: allowed, alone: alone) }
check("dark after two minutes alone", w(false, 121) == .dark && w(false, 119) == .asItIs)
check("dark as soon as a phone plays", w(true, began: true, 0) == .dark)
check("and again half a minute after somebody touched the Mac", w(true, 31) == .dark && w(true, 29) == .asItIs)
check("never while somebody plays at the Mac", w(false, here: true, 9999) == .bright)
check("not even when a phone begins meanwhile", w(true, began: true, here: true, 9999) == .bright)
check("bright when switched off", w(false, allowed: false, 9999) == .bright && w(true, began: true, allowed: false, 0) == .bright)
exit(bad == 0 ? 0 : 1)
