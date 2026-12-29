import AppKit
import AVFoundation
import Metal
import QuartzCore

/// The test picture. The strip near the bottom holds the time it was drawn (low 24 bits of Unix milliseconds) as black and
/// white blocks, so the page can read it back and work out the true delay.
enum TestPicture {
    static let shader = """
    #include <metal_stdlib>
    using namespace metal;
    struct U { uint ms; float t; float2 mark; float2 size; };
    vertex float4 v(uint i [[vertex_id]]) { float2 p = float2((i << 1) & 2, i & 2); return float4(p * 2 - 1, 0, 1); }
    fragment float4 f(float4 pos [[position]], constant U &u [[buffer(0)]]) {
        float2 p = pos.xy / u.size * float2(1280, 720);
        if (p.y >= 620 && p.y < 680 && p.x >= 160 && p.x < 1120) { uint bit = uint((p.x - 160) / 40); return float4(float3((u.ms >> bit) & 1), 1); }
        if (distance(p, u.mark) < 14) return float4(1, 1, 1, 1);
        float2 c = float2(640 + 420 * sin(u.t * 1.6), 320 + 120 * sin(u.t * 2.3));
        float d = distance(p, c);
        if (d < 26) return float4(0.05, 0.08, 0.1, 1);
        if (d < 80) return float4(0.45, 0.85, 0.4, 1);
        float g = step(0.96, fract(p.x / 80)) + step(0.96, fract(p.y / 80));
        return float4(float3(0.05, 0.2, 0.28) + 0.06 * min(g, 1.0), 1);
    }
    """
    struct Uniforms { var ms: UInt32; var t: Float; var mark: SIMD2<Float>; var size: SIMD2<Float> }
    static let device = MTLCreateSystemDefaultDevice()!
    static let queue = device.makeCommandQueue()!
    static let pipeline: MTLRenderPipelineState = {
        let lib = try! device.makeLibrary(source: shader, options: nil)
        let d = MTLRenderPipelineDescriptor()
        d.vertexFunction = lib.makeFunction(name: "v"); d.fragmentFunction = lib.makeFunction(name: "f")
        d.colorAttachments[0].pixelFormat = .bgra8Unorm
        return try! device.makeRenderPipelineState(descriptor: d)
    }()
    static var mark = SIMD2<Float>(-100, -100)

    static func draw(into tex: MTLTexture) -> MTLCommandBuffer {
        var u = Uniforms(ms: UInt32(truncatingIfNeeded: Int64(Date().timeIntervalSince1970 * 1000)) & 0xFFFFFF,
                         t: Float(CACurrentMediaTime().truncatingRemainder(dividingBy: 1000)), mark: mark,
                         size: SIMD2(Float(tex.width), Float(tex.height)))
        let rp = MTLRenderPassDescriptor()
        rp.colorAttachments[0].texture = tex; rp.colorAttachments[0].loadAction = .dontCare; rp.colorAttachments[0].storeAction = .store
        let cb = queue.makeCommandBuffer()!, e = cb.makeRenderCommandEncoder(descriptor: rp)!
        e.setRenderPipelineState(pipeline); e.setFragmentBytes(&u, length: MemoryLayout<Uniforms>.stride, index: 0)
        e.drawPrimitives(type: .triangle, vertexStart: 0, vertexCount: 3); e.endEncoding()
        return cb
    }
    /// A soft beep, 0.15 s out of every second.
    static func tone(_ n: Int64) -> Float {
        let inBeat = n % 48000
        return inBeat < 7200 ? 0.06 * sinf(Float(inBeat) * 2 * .pi * 660 / 48000) : 0
    }
}

/// A normal window showing the test picture, used when the game is not open.
final class StandInWindow: NSObject {
    private final class View: NSView {
        var clicked: ((CGPoint) -> Void)?
        override var acceptsFirstResponder: Bool { true }
        override func acceptsFirstMouse(for event: NSEvent?) -> Bool { true }
        override func mouseDown(with e: NSEvent) {
            let p = convert(e.locationInWindow, from: nil)
            clicked?(CGPoint(x: p.x / bounds.width, y: 1 - p.y / bounds.height))
        }
    }
    let window: NSWindow
    var onClick: ((CGPoint) -> Void)?
    private let layer = CAMetalLayer()
    private var link: CVDisplayLink?
    private let engine = AVAudioEngine()

    override init() {
        window = NSWindow(contentRect: NSRect(x: 100, y: 100, width: 1280, height: 720), styleMask: [.titled], backing: .buffered, defer: false)
        super.init()
        window.title = "Primordia Link test picture"; window.isReleasedWhenClosed = false
        layer.device = TestPicture.device; layer.pixelFormat = .bgra8Unorm; layer.drawableSize = CGSize(width: 1280, height: 720)
        let v = View(frame: NSRect(x: 0, y: 0, width: 1280, height: 720)); v.layer = layer; v.wantsLayer = true
        v.clicked = { [weak self] p in
            TestPicture.mark = SIMD2(Float(p.x) * 1280, Float(p.y) * 720)
            self?.onClick?(p)
        }
        window.contentView = v
        CVDisplayLinkCreateWithActiveCGDisplays(&link)
        CVDisplayLinkSetOutputHandler(link!) { [layer] _, _, _, _, _ in
            autoreleasepool {
                if let d = layer.nextDrawable() { let cb = TestPicture.draw(into: d.texture); cb.present(d); cb.commit() }
            }
            return kCVReturnSuccess
        }
        var n: Int64 = 0
        let src = AVAudioSourceNode(format: AVAudioFormat(standardFormatWithSampleRate: 48000, channels: 2)!) { _, _, count, list in
            for b in UnsafeMutableAudioBufferListPointer(list) {
                let p = b.mData!.assumingMemoryBound(to: Float.self)
                for i in 0..<Int(count) { p[i] = TestPicture.tone(n + Int64(i)) }
            }
            n += Int64(count); return noErr
        }
        engine.attach(src); engine.connect(src, to: engine.mainMixerNode, format: nil)
    }
    var isShowing: Bool { window.isVisible }
    func show() {
        guard !isShowing else { return }
        window.makeKeyAndOrderFront(nil); NSApp.activate(ignoringOtherApps: true)
        CVDisplayLinkStart(link!)
        do { try engine.start() } catch { log("stand-in: no sound (\(error))") }
    }
    func hide() {
        guard isShowing else { return }
        CVDisplayLinkStop(link!); engine.stop(); window.orderOut(nil)
    }
}
