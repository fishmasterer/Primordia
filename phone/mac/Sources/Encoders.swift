import AVFoundation
import VideoToolbox

/// Hardware H.264, tuned for delay: no frame reordering, no queue, keyframes only on request (or every 10 s).
final class VideoEncoder {
    var output: ((Data, CMTime) -> Void)?
    private var session: VTCompressionSession?
    private var width = 0, height = 0
    private(set) var bitrate = 3_000_000
    private var wantKeyframe = true
    private let lock = NSLock()

    func requestKeyframe() { lock.lock(); wantKeyframe = true; lock.unlock() }
    func setBitrate(_ b: Int) { lock.lock(); bitrate = b; let s = session; lock.unlock(); if let s { apply(b, to: s) } }
    private func apply(_ b: Int, to s: VTCompressionSession) {
        VTSessionSetProperty(s, key: kVTCompressionPropertyKey_AverageBitRate, value: b as CFNumber)
    }

    func encode(_ px: CVPixelBuffer, _ pts: CMTime) {
        let w = CVPixelBufferGetWidth(px), h = CVPixelBufferGetHeight(px)
        if session == nil || w != width || h != height { start(w, h) }
        guard let s = session else { return }
        lock.lock(); let key = wantKeyframe; wantKeyframe = false; lock.unlock()
        let props = key ? [kVTEncodeFrameOptionKey_ForceKeyFrame: true] as CFDictionary : nil
        VTCompressionSessionEncodeFrame(s, imageBuffer: px, presentationTimeStamp: pts, duration: .invalid,
                                        frameProperties: props, infoFlagsOut: nil) { [weak self] st, _, sb in
            guard st == noErr, let sb, let d = Self.accessUnit(sb) else { return }
            self?.output?(d, pts)
        }
    }

    private func start(_ w: Int, _ h: Int) {
        stop(); width = w; height = h
        let spec = [kVTVideoEncoderSpecification_EnableLowLatencyRateControl: true,
                    kVTVideoEncoderSpecification_RequireHardwareAcceleratedVideoEncoder: true] as CFDictionary
        var s: VTCompressionSession?
        let rc = VTCompressionSessionCreate(allocator: nil, width: Int32(w), height: Int32(h), codecType: kCMVideoCodecType_H264,
                                            encoderSpecification: spec, imageBufferAttributes: nil, compressedDataAllocator: nil,
                                            outputCallback: nil, refcon: nil, compressionSessionOut: &s)
        guard rc == noErr, let s else { log("encoder: could not start (\(rc))"); return }
        let p: [CFString: Any] = [
            kVTCompressionPropertyKey_RealTime: true,
            kVTCompressionPropertyKey_ProfileLevel: kVTProfileLevel_H264_ConstrainedBaseline_AutoLevel,
            kVTCompressionPropertyKey_AllowFrameReordering: false,
            kVTCompressionPropertyKey_ExpectedFrameRate: 60,
            kVTCompressionPropertyKey_MaxKeyFrameInterval: 600,
            kVTCompressionPropertyKey_ColorPrimaries: kCVImageBufferColorPrimaries_ITU_R_709_2,
            kVTCompressionPropertyKey_TransferFunction: kCVImageBufferTransferFunction_ITU_R_709_2,
            kVTCompressionPropertyKey_YCbCrMatrix: kCVImageBufferYCbCrMatrix_ITU_R_709_2,
        ]
        for (k, v) in p {
            let e = VTSessionSetProperty(s, key: k, value: v as CFTypeRef)
            if e != noErr { log("encoder: \(k) refused (\(e))") }
        }
        VTCompressionSessionPrepareToEncodeFrames(s)
        lock.lock(); session = s; wantKeyframe = true; let b = bitrate; lock.unlock()
        apply(b, to: s)
        var hw: CFTypeRef?
        VTSessionCopyProperty(s, key: kVTCompressionPropertyKey_UsingHardwareAcceleratedVideoEncoder, allocator: nil, valueOut: &hw)
        log("encoder: \(w)x\(h) hardware=\((hw as? Bool).map { "\($0)" } ?? "unknown")")
    }
    func stop() {
        lock.lock(); let s = session; session = nil; lock.unlock()
        if let s { VTCompressionSessionInvalidate(s) }
    }

    /// Frame data with the parameter sets put in front of keyframes.
    private static func accessUnit(_ sb: CMSampleBuffer) -> Data? {
        guard let bb = CMSampleBufferGetDataBuffer(sb) else { return nil }
        var out = Data()
        let a = (CMSampleBufferGetSampleAttachmentsArray(sb, createIfNecessary: false) as? [[CFString: Any]])?.first
        if !((a?[kCMSampleAttachmentKey_NotSync] as? Bool) ?? false), let f = CMSampleBufferGetFormatDescription(sb) {
            for i in 0..<2 {
                var p: UnsafePointer<UInt8>?, n = 0
                if CMVideoFormatDescriptionGetH264ParameterSetAtIndex(f, parameterSetIndex: i, parameterSetPointerOut: &p, parameterSetSizeOut: &n,
                                                                     parameterSetCountOut: nil, nalUnitHeaderLengthOut: nil) == noErr, let p {
                    withUnsafeBytes(of: UInt32(n).bigEndian) { out.append(contentsOf: $0) }
                    out.append(p, count: n)
                }
            }
        }
        let n = CMBlockBufferGetDataLength(bb), at = out.count
        out.count += n
        let rc = out.withUnsafeMutableBytes { CMBlockBufferCopyDataBytes(bb, atOffset: 0, dataLength: n, destination: $0.baseAddress! + at) }
        return rc == noErr ? out : nil
    }
}

/// 48 kHz stereo to Opus in 20 ms packets. Call from one queue only.
final class AudioEncoder {
    var output: ((Data, UInt32) -> Void)?
    static let frames = 960
    static let pcm = AVAudioFormat(commonFormat: .pcmFormatFloat32, sampleRate: 48000, channels: 2, interleaved: true)!
    private var queue: [Float] = []
    private var next: Int64 = 0 // sample time of queue[0]
    private let conv: AVAudioConverter
    private let opus: AVAudioFormat

    init?() {
        var d = AudioStreamBasicDescription(mSampleRate: 48000, mFormatID: kAudioFormatOpus, mFormatFlags: 0, mBytesPerPacket: 0,
                                            mFramesPerPacket: UInt32(Self.frames), mBytesPerFrame: 0, mChannelsPerFrame: 2, mBitsPerChannel: 0, mReserved: 0)
        guard let f = AVAudioFormat(streamDescription: &d), let c = AVAudioConverter(from: Self.pcm, to: f) else { return nil }
        opus = f; conv = c; c.bitRate = 128_000
    }

    /// Interleaved stereo samples and the host time of the first one.
    func push(_ s: [Float], at seconds: Double) {
        let t = Int64(seconds * 48000), expected = next + Int64(queue.count / 2)
        if abs(t - expected) > 4800 { queue.removeAll(); next = t } // start, or a gap over 100 ms
        queue += s
        while queue.count >= Self.frames * 2 {
            let b = AVAudioPCMBuffer(pcmFormat: Self.pcm, frameCapacity: AVAudioFrameCount(Self.frames))!
            b.frameLength = b.frameCapacity
            queue.withUnsafeBufferPointer { b.floatChannelData![0].update(from: $0.baseAddress!, count: Self.frames * 2) }
            queue.removeFirst(Self.frames * 2)
            let at = next; next += Int64(Self.frames)
            let o = AVAudioCompressedBuffer(format: opus, packetCapacity: 1, maximumPacketSize: 1500)
            var fed = false, err: NSError?
            conv.convert(to: o, error: &err) { _, st in
                if fed { st.pointee = .noDataNow; return nil }
                fed = true; st.pointee = .haveData; return b
            }
            if let err { log("audio: encode failed \(err)"); return }
            if o.byteLength > 0 { output?(Data(bytes: o.data, count: Int(o.byteLength)), UInt32(truncatingIfNeeded: at)) }
        }
    }
}
