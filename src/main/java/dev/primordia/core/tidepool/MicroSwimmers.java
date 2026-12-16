package dev.primordia.core.tidepool;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.Paint;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.genome.SpineSegment;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.random.RandomGenerator;

/**
 * The wild life of the Tide Pool: two kinds of micro-swimmer that share the water with Spawnlings. Grazers nibble
 * Drift Food (and compete with you for it); hunters chase small Spawnlings and grazers. Both are built from swim
 * parts, so what you see on them is what you can grow yourself.
 */
public final class MicroSwimmers {
    private MicroSwimmers() {}

    public enum Kind {
        /** Small and harmless, eats plant bits; prey for hunters and meat for you. */
        GRAZER("Glimmerfry", 0.16, 3, 0, 3),
        /** Bigger, bites; leaves Spawnlings alone once they reach {@link #HUNTER_FEARS_STEP}. */
        HUNTER("Needlemaw", 0.30, 6, 2, 6);

        public final String name;
        /** Body length in blocks, health and bite in half-hearts, and DNA it pays the Spawnling that eats it. */
        public final double height;
        public final float health, attack;
        public final int dna;

        Kind(String name, double height, float health, float attack, int dna) {
            this.name = name;
            this.height = height;
            this.health = health;
            this.attack = attack;
            this.dna = dna;
        }
    }

    /** A Spawnling at this growth step or more is too big for hunters to chase. */
    public static final int HUNTER_FEARS_STEP = 4;
    /** Micro-swimmers kept around each Spawnling, the share of hunters, and the spawn distance band in blocks. */
    public static final int MAX_NEARBY = 6;
    public static final double HUNTER_SHARE = 0.3;
    public static final int SPAWN_MIN = 8, SPAWN_MAX = 14;

    /** Whether a hunter will chase a Spawnling at this growth step. */
    public static boolean hunts(int spawnlingStep) {
        return spawnlingStep < HUNTER_FEARS_STEP;
    }

    public static Kind roll(RandomGenerator rng) {
        return rng.nextDouble() < HUNTER_SHARE ? Kind.HUNTER : Kind.GRAZER;
    }

    private static final Paint[] GRAZER_PAINT = {
            new Paint(0x7FC8B0, 0xE8F4C0, 0x2A4A40, "belly"), new Paint(0xC8B060, 0xF4E8B0, 0x4A3A20, "spots"),
            new Paint(0x8FA8D8, 0xD8E8F8, 0x283850, "stripes")};
    private static final Paint[] HUNTER_PAINT = {
            new Paint(0x7A3040, 0xE07050, 0x200C10, "stripes"), new Paint(0x3A4A3A, 0xB0C060, 0x101810, "spots")};

    /** A design of this kind. Valid by the editor's rules, made only of swim parts. */
    public static Genome design(Kind kind, RandomGenerator rng) {
        List<PartPlacement> parts = new ArrayList<>();
        parts.add(new PartPlacement("primordia:fin_tail", 0.0, 0, Vec3.ZERO, 0.8 + rng.nextDouble() * 0.4, false));
        if (kind == Kind.GRAZER) {
            parts.add(new PartPlacement(rng.nextBoolean() ? "primordia:mouth_filter" : "primordia:mouth_basic", 1.0, 0, Vec3.ZERO, 1.0, false));
            parts.add(new PartPlacement(rng.nextBoolean() ? "primordia:eyes_basic" : "primordia:eyes_stalk", 0.9, 40, Vec3.ZERO, 1.0, true));
            if (rng.nextBoolean()) parts.add(new PartPlacement("primordia:fin_side", 0.6, 90, Vec3.ZERO, 0.8, true));
        } else {
            parts.add(new PartPlacement("primordia:mouth_fangs", 1.0, 0, Vec3.ZERO, 1.1, false));
            parts.add(new PartPlacement(rng.nextBoolean() ? "primordia:eyes_compound" : "primordia:eyes_basic", 0.88, 35, Vec3.ZERO, 1.0, true));
            parts.add(new PartPlacement("primordia:fin_dorsal", 0.5, 0, Vec3.ZERO, 1.0, false));
            if (rng.nextBoolean()) parts.add(new PartPlacement("primordia:spikes_back", 0.3, 0, Vec3.ZERO, 0.8, false));
        }
        Paint[] paints = kind == Kind.GRAZER ? GRAZER_PAINT : HUNTER_PAINT;
        double r = kind == Kind.GRAZER ? 0.18 : 0.24;
        return new Genome(Genome.CURRENT_FORMAT, new UUID(rng.nextLong(), rng.nextLong()), kind.name, new UUID(0, 0),
                List.of(new SpineSegment(0, r * 0.6, 0), new SpineSegment(0.55, r, 0), new SpineSegment(1, r * 0.8, 0)),
                kind == Kind.GRAZER ? 0.7 : 1.0, parts, paints[rng.nextInt(paints.length)], 1, 0);
    }
}
