package dev.primordia.core.anim;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.HomeBodies;

import java.util.Map;

/**
 * The neck of each kind of home body: how far it holds the head from the shoulders, how steeply, and how it is shaped.
 * It is read from the body a creature wears, never saved, so every creature there is has one.
 *
 * @param length how long it is, as a share of the body's size ({@link CreatureRig#neckLength})
 * @param lift   how far it climbs above the line of the back, in degrees (a back that stands upright keeps its own line)
 * @param bow    how much steeper it leaves the shoulders than its middle runs, in degrees: it meets the head as much flatter
 * @param root   how thick it is at the shoulders, against how the body was drawn
 * @param tip    the same behind the head
 */
public record Neck(double length, double lift, double bow, double root, double tip) {
    private static final Map<String, Neck> KINDS = Map.ofEntries(
            // Browsers: long and held high.
            k("longneck", 0.70, 45, 14, 1.1, 0.85), k("tallneck", 0.78, 52, 14, 1.1, 0.85),
            // Grazers and strutters: long, arched, the head carried on top.
            k("grazer", 0.50, 42, 16, 1.0, 0.72), k("strider", 0.52, 58, 16, 1.05, 0.85),
            k("moa", 0.58, 62, 18, 1.15, 0.95), k("runner", 0.58, 48, 14, 1.05, 0.8),
            // Hunters: short and strong, held forward, just clear of the shoulders.
            k("stalker", 0.35, 16, 10, 0.88, 0.66), k("sabrecat", 0.38, 24, 10, 0.9, 0.7), k("crawler", 0.38, 8, 6, 1.0, 0.8),
            k("newt", 0.32, 6, 4, 0.95, 0.8), k("otter", 0.32, 26, 12, 0.85, 0.7), k("swimmer", 0.30, 12, 8, 0.85, 0.7),
            // Bears, bison and mammoths: very short, thick and low.
            k("woolly", 0.22, 8, 8, 1.1, 0.85), k("brute", 0.28, 6, 8, 1.15, 0.95), k("tank", 0.26, 14, 8, 0.95, 0.75),
            // Short, as suits a shell, a toad, an ape or an insect.
            k("glypto", 0.24, 10, 6, 0.95, 0.8), k("critter", 0.32, 28, 8, 0.85, 0.7), k("bounder", 0.34, 42, 10, 0.9, 0.75),
            k("walker", 0.24, 34, 6, 0.95, 0.85), k("ape", 0.18, 24, 2, 1.0, 0.95),
            // The bodies of 0.50.0: a crane's is the longest and thinnest there is, a mantis's and a frillneck's stand on a front that is reared
            // up already, and a scorpion, an owl and a gillhead have next to none.
            k("crane", 0.74, 64, 22, 0.8, 0.7), k("mantis", 0.3, 20, 8, 0.9, 0.8), k("frillneck", 0.4, 22, 10, 0.95, 0.8),
            k("brushtail", 0.26, 30, 8, 0.9, 0.75), k("coiltail", 0.22, 10, 6, 1.0, 0.85), k("stinger", 0.12, 4, 2, 1.0, 1.0),
            k("owl", 0.14, 30, 2, 1.0, 1.0), k("gillhead", 0.22, 6, 4, 1.0, 0.95));

    /** How much longer or shorter than its kind's a species' neck can be, as a share, and how much steeper or flatter, in degrees. */
    private static final double VARY = 0.15, VARY_LIFT = 5;

    private static Map.Entry<String, Neck> k(String kind, double length, double lift, double bow, double root, double tip) {
        return Map.entry("primordia:kit_home_" + kind, new Neck(length, lift, bow, root, tip));
    }

    /** Held high, well above the back: what it does with its mouth it does from up there. */
    public boolean high() { return lift >= 37; }

    /** The neck of the body a creature wears, or null for one that has none of its own: its head sits where the spine ends. */
    public static Neck of(Genome g) {
        String body = HomeBodies.body(g);
        Neck kind = body == null ? null : KINDS.get(body);
        if (kind == null) return null;
        // No two species of a kind hold their heads quite alike. It goes by the species, which a saved, bred or repainted creature keeps.
        java.util.Random own = new java.util.Random(g.id().getMostSignificantBits() * 31 + g.id().getLeastSignificantBits());
        double longer = 1 + VARY * (2 * own.nextDouble() - 1), higher = VARY_LIFT * (2 * own.nextDouble() - 1);
        return new Neck(kind.length * longer, kind.lift + higher, kind.bow, kind.root, kind.tip);
    }
}
