package dev.primordia.core.genome;

/**
 * How an alpha looks (Sky, 30 Dec 2026: "its not really clear which ones are the alphas"; drawn and agreed on that day): its species'
 * coat gone dark and rich, its markings bright and gold, and the part of its own much larger. The pattern stays its
 * species', except that one without markings gets a ridge, and markings that were dark turn gold: on a dark coat they would not be seen.
 */
public final class AlphaCoat {
    private AlphaCoat() {}

    public static final double PART = 1.45;

    /** Its species' paint, darker, with bright markings and gold where there is detail. */
    public static Paint of(Paint p) {
        double[] b = PaintColours.toHsv(p.base()), a = PaintColours.toHsv(p.accent());
        return new Paint(PaintColours.fromHsv(b[0], Math.min(1, b[1] * 1.25 + 0.08), Math.max(0.2, b[2] * (b[2] > 0.5 ? 0.42 : 0.62))),
                a[2] < 0.55 ? PaintColours.fromHsv(0.118, 0.72, 0.95) : PaintColours.fromHsv(a[0], Math.min(1, a[1] * 1.4 + 0.1), Math.min(1, Math.max(0.75, a[2] * 1.05))),
                PaintColours.fromHsv(0.118, 0.52, 1), p.pattern() == null || p.pattern().equals("solid") ? "ridge" : p.pattern());
    }

    /** A body with its last part as large as an alpha has the one of its own. */
    public static Genome grown(Genome g) {
        int last = g.parts().size() - 1;
        return last < 0 ? g : GenomeEdits.setPart(g, last, GenomeEdits.withScale(g.parts().get(last), g.parts().get(last).scale() * PART));
    }
}
