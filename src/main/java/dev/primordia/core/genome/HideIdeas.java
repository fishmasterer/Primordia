package dev.primordia.core.genome;

import java.util.List;
import java.util.Random;

/**
 * Ready colour schemes for the editor's paint card, and a "Surprise me" that rolls new ones, so a creature looks
 * good in a click (Spore's "magic crayon": the game knows what looks good, the player picks). Every scheme follows
 * the hides of the best-liked creature mods: a mid-tone body, a pale belly (the accent, which the painter puts
 * underneath with a broken edge) and a strong pattern colour, either much darker than the body or a bright warning
 * colour.
 */
public final class HideIdeas {
    private HideIdeas() {}

    /** A named scheme; {@code key} names it in the language file (editor.hide.&lt;key&gt;). */
    public record Idea(String key, Paint paint) {}

    public static final List<Idea> IDEAS = List.of(
            new Idea("ember", new Paint(0xC2602A, 0xF0E2C8, 0x2B1D16, "gradient")),
            new Idea("tiger", new Paint(0xD9822B, 0xF2E6D0, 0x1E1A18, "stripes")),
            new Idea("dapple", new Paint(0xC9A15A, 0xEFE3C2, 0x3A2A1C, "spots")),
            new Idea("bog", new Paint(0x4E8F3A, 0xE3E08A, 0x1F3A1A, "mottled")),
            new Idea("deep", new Paint(0x2D4A6B, 0xC7D6DF, 0x0F1B2A, "gradient")),
            new Idea("warning", new Paint(0x2B2B33, 0xE8C21E, 0xD8462B, "saddle")));

    /** A new scheme from {@code random} in one of the patterns everybody has. */
    public static Paint surprise(Random random) { return surprise(random, CoatPatterns.OPEN); }

    /**
     * A new scheme from {@code random}: one hue for body and belly, and a dark or bright pattern colour, in one of the patterns the player
     * {@code knows}, but never plain, which wastes the third colour.
     */
    public static Paint surprise(Random random, List<String> knows) {
        List<String> rolled = knows.stream().filter(p -> !p.equals("solid")).toList();
        double hue = random.nextDouble();
        double s = 0.35 + random.nextDouble() * 0.4, v = 0.42 + random.nextDouble() * 0.28;
        int base = PaintColours.fromHsv(hue, s, v);
        int belly = PaintColours.fromHsv(hue + (random.nextDouble() - 0.5) * 0.08, s * 0.3, 0.84 + random.nextDouble() * 0.08);
        int detail = random.nextInt(4) == 0
                // A warning colour: across the wheel, bright.
                ? PaintColours.fromHsv(hue + 0.5 + (random.nextDouble() - 0.5) * 0.15, 0.7 + random.nextDouble() * 0.2, 0.75 + random.nextDouble() * 0.15)
                // Or the body's hue, far darker.
                : PaintColours.fromHsv(hue + (random.nextDouble() - 0.5) * 0.06, Math.min(1, s + 0.15), v * (0.25 + random.nextDouble() * 0.2));
        return new Paint(base, belly, detail, rolled.get(random.nextInt(rolled.size())));
    }

    /** How bright a colour looks, 0..1 (Rec. 601 weights). */
    public static double brightness(int rgb) {
        return (0.299 * ((rgb >> 16) & 0xFF) + 0.587 * ((rgb >> 8) & 0xFF) + 0.114 * (rgb & 0xFF)) / 255.0;
    }
}
