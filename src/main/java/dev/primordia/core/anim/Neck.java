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
            k("longneck", 0.58, 45, 14, 1.1, 0.85), k("tallneck", 0.6, 52, 14, 1.1, 0.85),
            // Grazers and strutters: long, arched, the head carried on top.
            k("grazer", 0.52, 42, 16, 1.0, 0.72), k("strider", 0.56, 58, 16, 1.05, 0.85),
            k("moa", 0.6, 62, 18, 1.15, 0.95), k("runner", 0.7, 48, 14, 1.05, 0.8),
            // Hunters: forward and lean.
            k("stalker", 0.6, 16, 10, 0.88, 0.66), k("sabrecat", 0.58, 24, 10, 0.9, 0.7), k("crawler", 0.58, 8, 6, 1.0, 0.8),
            k("newt", 0.4, 6, 4, 0.95, 0.8), k("otter", 0.42, 26, 12, 0.85, 0.7), k("swimmer", 0.38, 12, 8, 0.85, 0.7),
            // Bears, bison and mammoths: thick and low.
            k("woolly", 0.42, 8, 8, 1.1, 0.85), k("brute", 0.62, 6, 8, 1.15, 0.95), k("tank", 0.48, 14, 8, 0.95, 0.75),
            // Short, as suits a shell, a toad, an ape or an insect.
            k("glypto", 0.32, 10, 6, 0.95, 0.8), k("critter", 0.42, 28, 8, 0.85, 0.7), k("bounder", 0.42, 42, 10, 0.9, 0.75),
            k("walker", 0.28, 34, 6, 0.95, 0.85), k("ape", 0.2, 24, 2, 1.0, 0.95));

    private static Map.Entry<String, Neck> k(String kind, double length, double lift, double bow, double root, double tip) {
        return Map.entry("primordia:kit_home_" + kind, new Neck(length, lift, bow, root, tip));
    }

    /** The neck of the body a creature wears, or null for one that has none of its own: its head sits where the spine ends. */
    public static Neck of(Genome g) {
        String body = HomeBodies.body(g);
        return body == null ? null : KINDS.get(body);
    }
}
