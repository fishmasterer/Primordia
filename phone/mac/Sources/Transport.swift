import CRTC
import Foundation

/// Everything the app needs from a way of reaching the phone. Swap the implementation to swap the transport.
protocol Transport: AnyObject {
    var onOpen: (() -> Void)? { get set }
    var onClose: (() -> Void)? { get set }
    var onMessage: ((Data) -> Void)? { get set }
    var onKeyframeNeeded: (() -> Void)? { get set }
    /// The phone's estimate of what the link can carry, in bits per second.
    var onBandwidth: ((Int) -> Void)? { get set }
    /// A beat came back from the phone.
    var onBeat: ((Int) -> Void)? { get set }
    /// H.264 access unit, NAL units prefixed with 4-byte lengths. Time in seconds on the host clock.
    func sendVideo(_ data: Data, at time: Double)
    /// One Opus packet. Time in 48 kHz samples.
    func sendAudio(_ data: Data, sampleTime: UInt32)
    func sendMessage(_ data: Data)
    /// A tiny message the phone sends straight back. One that gets lost is not sent again.
    func sendBeat(_ n: Int)
    func close()
}

/// WebRTC through libdatachannel. Media sockets are bound to the Tailscale address only.
final class WebRTCTransport: Transport {
    var onOpen: (() -> Void)?, onClose: (() -> Void)?, onMessage: ((Data) -> Void)?
    var onKeyframeNeeded: (() -> Void)?, onBandwidth: ((Int) -> Void)?, onBeat: ((Int) -> Void)?

    private let pc: Int32
    private var video: Int32 = -1, audio: Int32 = -1, channel: Int32 = -1, beat: Int32 = -1
    private var closed = false
    private let atOnce: Bool
    private static let delayID: UInt8 = 6 // of the header that says so
    private var offerReady: ((String?) -> Void)?

    // The library calls back on its own threads with plain ids, so objects are looked up here.
    private static let lock = NSLock()
    private static var byID: [Int32: Weak] = [:]
    private struct Weak { weak var t: WebRTCTransport? }
    private static func find(_ id: Int32) -> WebRTCTransport? { lock.lock(); defer { lock.unlock() }; return byID[id]?.t }
    private func register(_ id: Int32) { Self.lock.lock(); Self.byID[id] = Weak(t: self); Self.lock.unlock() }

    static func setUpLogging() {
        rtcInitLogger(RTC_LOG_WARNING) { _, m in if let m { log("rtc: \(String(cString: m))") } }
    }

    /// `beats`: only for a page that knows them, an older one would take their channel for the one with the messages.
    /// `atOnce`: the phone is told with every picture to show it as soon as it is there. Asking the browser for the smallest buffer still leaves it one, against
    /// pictures that come unevenly, and the farther away the phone the bigger it is. Not for Safari, which can freeze the picture then.
    init?(bindAddress: String, beats: Bool, atOnce: Bool = false) {
        self.atOnce = atOnce
        let id: Int32 = bindAddress.withCString { addr in
            var c = rtcConfiguration(); c.bindAddress = addr; c.disableAutoNegotiation = true; c.mtu = 1280
            c.portRangeBegin = 47820; c.portRangeEnd = 47839 // UDP; a small fixed range, so that a Tailscale rule for guests can name it
            return rtcCreatePeerConnection(&c)
        }
        guard id >= 0 else { return nil }
        pc = id; register(pc)

        // Separate media streams on purpose: browsers delay video to match audio inside one stream.
        video = addTrack(RTC_CODEC_H264, payload: 102, ssrc: 1001, mid: "video",
                         profile: "profile-level-id=42e01f;packetization-mode=1;level-asymmetry-allowed=1")
        audio = addTrack(RTC_CODEC_OPUS, payload: 111, ssrc: 1002, mid: "audio", profile: "minptime=10;useinbandfec=1;stereo=1;sprop-stereo=1")
        guard video >= 0, audio >= 0 else { rtcDeletePeerConnection(pc); return nil }
        packetizer(video, ssrc: 1001, payload: 102, clock: 90000, rtcSetH264Packetizer)
        packetizer(audio, ssrc: 1002, payload: 111, clock: 48000, rtcSetOpusPacketizer)
        for t in [video, audio] { rtcChainRtcpSrReporter(t); register(t) }
        rtcChainRtcpNackResponder(video, 512)
        rtcChainPliHandler(video) { id, _ in WebRTCTransport.find(id)?.onKeyframeNeeded?() }
        rtcChainRembHandler(video) { id, bps, _ in WebRTCTransport.find(id)?.onBandwidth?(Int(bps)) }

        channel = rtcCreateDataChannel(pc, "control"); register(channel)
        rtcSetMessageCallback(channel) { id, m, size, _ in
            guard let m, let t = WebRTCTransport.find(id) else { return }
            // Negative size means a null-terminated text message.
            t.onMessage?(size < 0 ? Data(bytes: m, count: strlen(m)) : Data(bytes: m, count: Int(size)))
        }
        if beats {
            var i = rtcDataChannelInit(); i.reliability.unordered = true; i.reliability.unreliable = true; i.reliability.maxRetransmits = 0
            beat = rtcCreateDataChannelEx(pc, "beat", &i); register(beat)
            rtcSetMessageCallback(beat) { id, m, size, _ in
                if let m, size < 0, let n = Int(String(cString: m)) { WebRTCTransport.find(id)?.onBeat?(n) }
            }
        }
        rtcSetOpenCallback(channel) { id, _ in WebRTCTransport.find(id)?.onOpen?() }
        rtcSetStateChangeCallback(pc) { id, s, _ in
            if s == RTC_FAILED || s == RTC_CLOSED || s == RTC_DISCONNECTED { WebRTCTransport.find(id)?.onClose?() }
        }
        rtcSetGatheringStateChangeCallback(pc) { id, s, _ in
            if s == RTC_GATHERING_COMPLETE { WebRTCTransport.find(id)?.gathered() }
        }
    }

    private func addTrack(_ codec: rtcCodec, payload: Int32, ssrc: UInt32, mid: String, profile: String) -> Int32 {
        mid.withCString { m in profile.withCString { p in
            var i = rtcTrackInit(); i.direction = RTC_DIRECTION_SENDONLY; i.codec = codec; i.payloadType = payload; i.ssrc = ssrc
            i.mid = m; i.name = m; i.msid = m; i.trackId = m; i.profile = p
            return rtcAddTrackEx(pc, &i)
        } }
    }
    private func packetizer(_ tr: Int32, ssrc: UInt32, payload: UInt8, clock: UInt32,
                            _ set: (Int32, UnsafePointer<rtcPacketizerInit>?) -> Int32) {
        "primordia".withCString { n in
            var i = rtcPacketizerInit(); i.ssrc = ssrc; i.cname = n; i.payloadType = payload; i.clockRate = clock
            i.maxFragmentSize = 1100 // leaves room for headers inside Tailscale's 1280-byte packets
            i.nalSeparator = RTC_NAL_SEPARATOR_LENGTH
            if atOnce, clock == 90000 { i.playoutDelayId = Self.delayID } // least 0, most 0
            _ = set(tr, &i)
        }
    }

    /// Calls back once with a complete offer (all addresses included), so signalling is one request and one answer.
    func makeOffer(_ done: @escaping (String?) -> Void) {
        offerReady = done
        if rtcSetLocalDescription(pc, "offer") < 0 { offerReady = nil; done(nil) }
    }
    private func gathered() {
        var b = [CChar](repeating: 0, count: 16384)
        let n = rtcGetLocalDescription(pc, &b, 16384)
        let cb = offerReady; offerReady = nil
        var s = String(cString: b)
        if atOnce, let v = s.range(of: "a=mid:video\r\n") { s.insert(contentsOf: "a=extmap:\(Self.delayID) http://www.webrtc.org/experiments/rtp-hdrext/playout-delay\r\n", at: v.upperBound) }
        cb?(n > 0 ? s : nil)
    }
    func accept(answer: String) -> Bool { rtcSetRemoteDescription(pc, answer, "answer") >= 0 }

    func sendVideo(_ data: Data, at time: Double) {
        guard !closed, rtcIsOpen(video) else { return }
        rtcSetTrackRtpTimestamp(video, UInt32(truncatingIfNeeded: Int64(time * 90000)))
        data.withUnsafeBytes { _ = rtcSendMessage(video, $0.bindMemory(to: CChar.self).baseAddress, Int32(data.count)) }
    }
    func sendAudio(_ data: Data, sampleTime: UInt32) {
        guard !closed, rtcIsOpen(audio) else { return }
        rtcSetTrackRtpTimestamp(audio, sampleTime)
        data.withUnsafeBytes { _ = rtcSendMessage(audio, $0.bindMemory(to: CChar.self).baseAddress, Int32(data.count)) }
    }
    func sendMessage(_ data: Data) {
        guard !closed, rtcIsOpen(channel) else { return }
        var s = data; s.append(0)
        s.withUnsafeBytes { _ = rtcSendMessage(channel, $0.bindMemory(to: CChar.self).baseAddress, -1) }
    }
    func sendBeat(_ n: Int) {
        guard !closed, beat >= 0, rtcIsOpen(beat) else { return }
        _ = rtcSendMessage(beat, String(n), -1)
    }
    /// Not to be called from one of the callbacks above: hop to another queue first.
    func close() {
        guard !closed else { return }
        closed = true
        onOpen = nil; onClose = nil; onMessage = nil; onKeyframeNeeded = nil; onBandwidth = nil; onBeat = nil
        rtcClosePeerConnection(pc); rtcDeletePeerConnection(pc)
        Self.lock.lock(); for i in [pc, video, audio, channel, beat] { Self.byID[i] = nil }; Self.lock.unlock()
    }
}
