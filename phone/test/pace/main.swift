import Foundation
// Whether the picture gets less only when that helps. Run: swiftc phone/mac/Sources/Pace.swift phone/test/pace/main.swift -o "$TMPDIR/pace" && "$TMPDIR/pace"
var bad = false
func check(_ name: String, _ ok: Bool) { print(ok ? "ok" : "WRONG", name); if !ok { bad = true } }
struct Lucky: RandomNumberGenerator { var s: UInt64; mutating func next() -> UInt64 { s = s &* 6364136223846793005 &+ 1442695040888963407; var x = s; x ^= x >> 33; x = x &* 0xff51afd7ed558ccd; return x ^ x >> 33 } }
struct Second { var carries = 50_000, way = 10.0, spread = 5.0, spikes = 0.0, lossy = 0.0 } // kbit/s, ms there and back, how much more at random, how often far more, percent
/// Sends for `s` seconds through a link, whose queue holds two seconds at most. Gives what was sent and the delay, each second.
func run(_ s: Int, from: Int = 4_000_000, seed: UInt64 = 7, _ link: (Int) -> Second) -> [(rate: Int, rtt: Double, strained: Bool)] {
    var p = Pace(), rate = from, queue = 0.0, out: [(Int, Double, Bool)] = [], g = Lucky(s: seed)
    for t in 0..<s {
        let l = link(t), can = Double(l.carries) * 1000; queue += Double(rate) - can
        let full = can * 2, dropped = max(0, queue - full); queue = min(max(0, queue), full)
        let packets = max(60, Double(rate) / 8800), lost = (dropped / 8800 + packets * l.lossy / 100).rounded()
        let rtt = l.way + pow(Double.random(in: 0...1, using: &g), 2) * l.spread + (Double.random(in: 0...1, using: &g) < l.spikes ? Double.random(in: 100...400, using: &g) : 0) + queue / can * 1000
        rate = p.next(rtt: rtt, lost: lost, received: packets, flowing: true, stuck: false, estimate: 0, rate: rate, floor: 600_000, top: 8_000_000, at: Double(t))
        out.append((rate, rtt, p.strained))
    }
    return out
}
let near = run(120) { _ in Second() }
check("a good link climbs to the top", near.last!.rate == 8_000_000 && !near.contains { $0.strained })
for seed in 1...20 {
    // As measured from Australia: 285 at best, 340 usually, one in eight far more.
    let far = run(300, seed: UInt64(seed)) { _ in Second(way: 285, spread: 110, spikes: 0.12) }, low = far.dropFirst(10).map(\.rate).min()!
    if low < 1_800_000 || far.filter({ $0.rate < 3_000_000 }).count > 30 { check("a far, unsteady link keeps its picture (\(seed)): at least \(low / 1000)", false) }
}
check("a far, unsteady link keeps its picture, twenty times five minutes", !bad)
let farther = run(200) { $0 < 60 ? Second() : Second(way: 340, spread: 60) }
check("from near to far: back up within half a minute \(farther[75].rate / 1000) \(farther[95].rate / 1000)", farther[95].rate > 3_500_000 && farther.dropFirst(100).allSatisfy { $0.rate > 3_500_000 })
let slow = run(120) { $0 < 30 ? Second() : Second(carries: 1500, way: 40, spread: 15) }
check("a slow link is noticed within 4 s \(slow[30...36].map { $0.rate / 1000 })", slow[30...33].contains { $0.strained })
check("and the queue is gone 12 s later, and stays short \(slow[42...].map { Int($0.rtt) }.max()!)", slow[42...].allSatisfy { $0.rtt < 700 } && slow[42...].map(\.rtt).sorted()[39] < 200 && slow[42...].map { $0.rate }.sorted()[39] < 1_700_000)
let farSlow = run(160) { $0 < 40 ? Second(way: 285, spread: 110) : Second(carries: 1500, way: 285, spread: 110) }
check("a link both far and slow: less is sent, and it helps \(farSlow[60...].map { $0.rtt }.sorted()[50])", farSlow[60...].map(\.rtt).sorted()[50] < 700 && farSlow[60...].map(\.rate).sorted()[50] < 1_700_000)
let lossy = run(60) { $0 < 10 ? Second() : Second(way: 40, spread: 20, lossy: 4) }
check("lost packets still mean less \(lossy[30].rate / 1000)", lossy[30].rate == 600_000)
let back = run(150) { $0 < 20 || $0 > 50 ? Second() : Second(carries: 1500, way: 40) }
check("good again: back up in half a minute \(back[85].rate / 1000)", back[85].rate > 4_000_000)
exit(bad ? 1 : 0)
