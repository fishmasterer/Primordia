import AppKit

/// The menu bar icon: the game's crest (a round core with a star, five small squares around it), drawn on whole pixels.
enum Crest: CaseIterable {
    case idle, playing, problem

    /// A template image, so macOS colours it for light and dark menu bars.
    var image: NSImage {
        let i = NSImage(size: NSSize(width: 18, height: 18))
        for scale in [1, 2] { i.addRepresentation(picture(scale)) }
        i.isTemplate = true; return i
    }

    // In points on a 17 by 17 field, so everything lands on whole pixels at 1x and 2x.
    private static let squares = [(7, 0), (0, 5), (14, 5), (2, 14), (12, 14)].map { NSRect(x: $0.0, y: $0.1, width: 3, height: 3) }
    /// The mark in the middle of the core: a star, or an exclamation mark.
    private func mark(_ scale: Int) -> [NSRect] {
        if self == .problem { return [NSRect(x: 8, y: 6, width: 1, height: 3), NSRect(x: 8, y: 10, width: 1, height: 1)] }
        return scale == 1 ? [NSRect(x: 7, y: 8, width: 3, height: 1), NSRect(x: 8, y: 7, width: 1, height: 3)]
            : [NSRect(x: 6.5, y: 8, width: 4, height: 1), NSRect(x: 8, y: 6.5, width: 1, height: 4), NSRect(x: 7.5, y: 7.5, width: 2, height: 2)]
    }
    private func picture(_ scale: Int) -> NSBitmapImageRep {
        let n = 18 * scale, s = CGFloat(scale), mark = mark(scale), hollow: CGFloat = scale == 1 ? 3.7 : 3.2
        let r = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: n, pixelsHigh: n, bitsPerSample: 8, samplesPerPixel: 4, hasAlpha: true, isPlanar: false, colorSpaceName: .deviceRGB, bytesPerRow: n * 4, bitsPerPixel: 32)!
        for y in 0..<n {
            for x in 0..<n {
                // The field is one point smaller than the image: centred at 2x, half a point off at 1x.
                let p = NSPoint(x: (CGFloat(x - scale / 2) + 0.5) / s, y: (CGFloat(y - scale / 2) + 0.5) / s)
                let far = hypot(p.x - 8.5, p.y - 8.5), marked = mark.contains { $0.contains(p) }
                var alpha: UInt8 = 0
                if Self.squares.contains(where: { $0.contains(p) }) { alpha = self == .problem ? 110 : 255 }
                else if far < 4.55 { alpha = (self == .playing ? !marked : far > hollow || marked) ? 255 : 0 }
                let at = r.bitmapData! + y * n * 4 + x * 4
                at[0] = 0; at[1] = 0; at[2] = 0; at[3] = alpha
            }
        }
        r.size = NSSize(width: 18, height: 18); return r
    }
}

/// The top of the menu: the crest in colour, what is going on, and up to a few smaller lines about it.
final class StatusHeader: NSView {
    init(crest file: URL, title: String, details: [String]) {
        super.init(frame: .zero)
        let icon = NSImageView(image: Self.crest(file)), text = NSStackView()
        text.orientation = .vertical; text.alignment = .leading; text.spacing = 1
        func line(_ s: String, _ font: NSFont, _ color: NSColor) {
            let l = NSTextField(wrappingLabelWithString: s)
            l.font = font; l.textColor = color; l.isSelectable = false; l.preferredMaxLayoutWidth = 250; text.addArrangedSubview(l)
        }
        line(title, .systemFont(ofSize: 13, weight: .semibold), .labelColor)
        for d in details { line(d, .systemFont(ofSize: 11), .secondaryLabelColor) }
        for v in [icon, text] { v.translatesAutoresizingMaskIntoConstraints = false; addSubview(v) }
        NSLayoutConstraint.activate([
            icon.leadingAnchor.constraint(equalTo: leadingAnchor, constant: 14), icon.centerYAnchor.constraint(equalTo: centerYAnchor),
            icon.widthAnchor.constraint(equalToConstant: 27), icon.heightAnchor.constraint(equalToConstant: 27),
            text.leadingAnchor.constraint(equalTo: icon.trailingAnchor, constant: 10), text.trailingAnchor.constraint(lessThanOrEqualTo: trailingAnchor, constant: -14),
            text.centerYAnchor.constraint(equalTo: centerYAnchor), text.topAnchor.constraint(greaterThanOrEqualTo: topAnchor, constant: 5),
            heightAnchor.constraint(greaterThanOrEqualToConstant: 39)
        ])
        frame.size = fittingSize; autoresizingMask = .width
        setAccessibilityElement(true); setAccessibilityRole(.staticText); setAccessibilityLabel(([title] + details).joined(separator: ". "))
    }
    required init?(coder: NSCoder) { fatalError() }

    /// One pixel of the art to a point, with hard edges and without the empty border.
    private static func crest(_ file: URL) -> NSImage {
        let art = NSImage(contentsOf: file)?.cgImage(forProposedRect: nil, context: nil, hints: nil)?.cropping(to: CGRect(x: 3, y: 2, width: 27, height: 27))
        return NSImage(size: NSSize(width: 27, height: 27), flipped: false) { r in
            guard let c = NSGraphicsContext.current?.cgContext, let art else { return true }
            c.interpolationQuality = .none; c.draw(art, in: r); return true
        }
    }
}
