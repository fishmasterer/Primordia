import AppKit
import AVFoundation
import CoreVideo
import ScreenCaptureKit

/// Where pictures and sound come from.
protocol MediaSource: AnyObject {
    var onVideo: ((CVPixelBuffer, CMTime) -> Void)? { get set }
    var onAudio: (([Float], Double) -> Void)? { get set }
    var onStopped: ((String) -> Void)? { get set }
    func start() async throws
    func stop()
}

/// The window being streamed. `content` excludes the title bar, in global points with the origin at the top left.
struct Target: Equatable {
    let id: CGWindowID, pid: pid_t, name: String, isStandIn: Bool
    var frame: CGRect, titleBar: CGFloat
    var content: CGRect { CGRect(x: frame.minX, y: frame.minY + titleBar, width: frame.width, height: frame.height - titleBar) }

    /// Reads the window's position as it is right now.
    static func currentFrame(_ id: CGWindowID) -> CGRect? {
        guard let i = (CGWindowListCopyWindowInfo([.optionIncludingWindow], id) as? [[String: Any]])?.first,
              let b = i[kCGWindowBounds as String] else { return nil }
        return CGRect(dictionaryRepresentation: b as! CFDictionary)
    }
    static func isJava(_ pid: pid_t) -> Bool {
        var b = [CChar](repeating: 0, count: 4096)
        guard proc_pidpath(pid, &b, 4096) > 0 else { return false }
        return ["java", "javaw"].contains((String(cString: b) as NSString).lastPathComponent)
    }
}

final class WindowSource: NSObject, MediaSource, SCStreamOutput, SCStreamDelegate {
    var onVideo: ((CVPixelBuffer, CMTime) -> Void)?, onAudio: (([Float], Double) -> Void)?, onStopped: ((String) -> Void)?
    let target: Target
    private var stream: SCStream?
    private let vq = DispatchQueue(label: "capture.video", qos: .userInteractive), aq = DispatchQueue(label: "capture.audio", qos: .userInteractive)

    init(_ t: Target) { target = t }

    /// The game window if there is one: the phone's own copy first, otherwise any open Minecraft.
    static func findGame(prefer: pid_t?) async throws -> Target? {
        let c = try await SCShareableContent.excludingDesktopWindows(true, onScreenWindowsOnly: false)
        var other: Target?
        for w in c.windows where w.isOnScreen && w.windowLayer == 0 && w.frame.width > 300 && w.frame.height > 200 {
            guard let a = w.owningApplication, Target.isJava(a.processID), a.processID == prefer || w.title?.hasPrefix("Minecraft") == true else { continue }
            let full = c.displays.contains { $0.frame.width == w.frame.width && w.frame.height >= $0.frame.height - 40 }
            let t = Target(id: w.windowID, pid: a.processID, name: w.title ?? "Minecraft", isStandIn: false, frame: w.frame, titleBar: full ? 0 : 28)
            if a.processID == prefer { return t }
            if seat != nil { continue }
            other = other ?? t
        }
        return other
    }

    /// Fits inside 1280x720 with even sides.
    static func outputSize(_ s: CGSize) -> (Int, Int) {
        let k = min(1280 / s.width, 720 / s.height)
        return (Int((s.width * k / 2).rounded()) * 2, Int((s.height * k / 2).rounded()) * 2)
    }

    func start() async throws {
        let all = try await SCShareableContent.excludingDesktopWindows(true, onScreenWindowsOnly: false)
        guard let w = all.windows.first(where: { $0.windowID == target.id }) else { throw NSError(domain: "window is gone", code: 1) }
        let c = SCStreamConfiguration(), size = Self.outputSize(target.content.size)
        c.width = size.0; c.height = size.1
        c.sourceRect = CGRect(x: 0, y: target.titleBar, width: target.content.width, height: target.content.height)
        c.pixelFormat = kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange
        c.minimumFrameInterval = CMTime(value: 1, timescale: 60); c.queueDepth = 5
        c.showsCursor = true; c.ignoreShadowsSingleWindow = true; c.scalesToFit = true
        c.capturesAudio = true; c.sampleRate = 48000; c.channelCount = 2; c.excludesCurrentProcessAudio = false
        let s = SCStream(filter: SCContentFilter(desktopIndependentWindow: w), configuration: c, delegate: self)
        try s.addStreamOutput(self, type: .screen, sampleHandlerQueue: vq)
        try s.addStreamOutput(self, type: .audio, sampleHandlerQueue: aq)
        try await s.startCapture()
        stream = s
        log("capture: \"\(target.name)\" \(Int(target.content.width))x\(Int(target.content.height)) -> \(size.0)x\(size.1)")
    }
    func stop() { onVideo = nil; onAudio = nil; onStopped = nil; stream?.stopCapture { _ in }; stream = nil }
    func stream(_ s: SCStream, didStopWithError e: Error) { onStopped?(e.localizedDescription) }

    func stream(_ s: SCStream, didOutputSampleBuffer sb: CMSampleBuffer, of type: SCStreamOutputType) {
        if type == .screen {
            guard let a = (CMSampleBufferGetSampleAttachmentsArray(sb, createIfNecessary: false) as? [[SCStreamFrameInfo: Any]])?.first,
                  a[.status] as? Int == SCFrameStatus.complete.rawValue, let px = CMSampleBufferGetImageBuffer(sb) else { return }
            onVideo?(px, sb.presentationTimeStamp)
        } else if type == .audio {
            try? sb.withAudioBufferList { list, _ in
                guard let first = list.first else { return }
                let n = sb.numSamples
                var out = [Float](repeating: 0, count: n * 2)
                for ch in 0..<2 {
                    if list.count > 1 || first.mNumberChannels == 1 { // one buffer per channel
                        let p = list[min(ch, list.count - 1)].mData!.assumingMemoryBound(to: Float.self)
                        for i in 0..<n { out[i * 2 + ch] = p[i] }
                    } else {
                        let p = first.mData!.assumingMemoryBound(to: Float.self)
                        for i in 0..<n { out[i * 2 + ch] = p[i * Int(first.mNumberChannels) + ch] }
                    }
                }
                onAudio?(out, sb.presentationTimeStamp.seconds)
            }
        }
    }
}

/// The test picture without a window or screen capture. Needs no permission; for developing the rest (`--synthetic`).
final class SyntheticSource: MediaSource {
    var onVideo: ((CVPixelBuffer, CMTime) -> Void)?, onAudio: (([Float], Double) -> Void)?, onStopped: ((String) -> Void)?
    private var timers: [DispatchSourceTimer] = []
    private var pool: CVPixelBufferPool?, cache: CVMetalTextureCache?

    func start() async throws {
        CVPixelBufferPoolCreate(nil, nil, [kCVPixelBufferWidthKey: 1280, kCVPixelBufferHeightKey: 720, kCVPixelBufferPixelFormatTypeKey: kCVPixelFormatType_32BGRA,
                                           kCVPixelBufferMetalCompatibilityKey: true, kCVPixelBufferIOSurfacePropertiesKey: [:]] as CFDictionary, &pool)
        CVMetalTextureCacheCreate(nil, nil, TestPicture.device, nil, &cache)
        every(1.0 / 60) { [weak self] in
            guard let self, let pool, let cache else { return }
            var px: CVPixelBuffer?, tex: CVMetalTexture?
            CVPixelBufferPoolCreatePixelBuffer(nil, pool, &px)
            guard let px else { return }
            CVMetalTextureCacheCreateTextureFromImage(nil, cache, px, nil, .bgra8Unorm, 1280, 720, 0, &tex)
            guard let tex, let t = CVMetalTextureGetTexture(tex) else { return }
            let now = CMClockGetTime(CMClockGetHostTimeClock())
            let cb = TestPicture.draw(into: t); cb.commit(); cb.waitUntilCompleted()
            onVideo?(px, now)
        }
        let t0 = CMClockGetTime(CMClockGetHostTimeClock()).seconds; var n: Int64 = 0
        every(0.02) { [weak self] in
            while Double(n) / 48000 < CMClockGetTime(CMClockGetHostTimeClock()).seconds - t0 {
                let s = (0..<960).flatMap { i -> [Float] in let v = TestPicture.tone(n + Int64(i)); return [v, v] }
                self?.onAudio?(s, t0 + Double(n) / 48000); n += 960
            }
        }
    }
    private func every(_ s: Double, _ f: @escaping () -> Void) {
        let t = DispatchSource.makeTimerSource(flags: .strict, queue: DispatchQueue(label: "synthetic", qos: .userInteractive))
        t.schedule(deadline: .now(), repeating: s, leeway: .nanoseconds(0)); t.setEventHandler(handler: f); t.resume(); timers.append(t)
    }
    func stop() { timers.forEach { $0.cancel() }; timers = []; onVideo = nil; onAudio = nil }
}
