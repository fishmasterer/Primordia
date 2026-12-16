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

    /** Grazer silhouettes: radii from tail to head, then spine length. Round and soft. */
    static final List<double[]> GRAZER_SHAPES = List.of(
            new double[]{0.11, 0.18, 0.14, 0.7},           // minnow
            new double[]{0.12, 0.24, 0.2, 0.5},            // puffball
            new double[]{0.07, 0.12, 0.13, 0.11, 1.0},     // ribbon
            new double[]{0.1, 0.22, 0.24, 0.12, 0.6});     // disc
    /** Hunter silhouettes: long, or all head. */
    static final List<double[]> HUNTER_SHAPES = List.of(
            new double[]{0.14, 0.24, 0.19, 1.0},           // dart
            new double[]{0.08, 0.14, 0.17, 0.2, 1.3},      // eel with a big jaw
            new double[]{0.1, 0.2, 0.3, 0.85});            // all head

    /**
     * A design of this kind. Valid by the editor's rules, made only of swim parts. Each one is its own little
     * creature: a silhouette for its kind, its own proportions, part sizes and bright sea colours, the way
     * cell-stage games fill a pool with many small species instead of one copied fish. Grazers are round and
     * pastel; hunters are long or big-jawed, in warm or murky colours, so danger reads at a glance.
     */
    public static Genome design(Kind kind, RandomGenerator rng) {
        boolean hunter = kind == Kind.HUNTER;
        List<double[]> shapes = hunter ? HUNTER_SHAPES : GRAZER_SHAPES;
        double[] shape = shapes.get(rng.nextInt(shapes.size()));
        int n = shape.length - 1;
        List<SpineSegment> segs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double r = Math.round(shape[i] * (0.85 + rng.nextDouble() * 0.3) * 1000) / 1000.0;
            segs.add(new SpineSegment((double) i / (n - 1), r, 0));
        }
        double length = shape[n] * (0.9 + rng.nextDouble() * 0.2);
        List<PartPlacement> parts = new ArrayList<>();
        parts.add(new PartPlacement("primordia:fin_tail", 0.0, 0, Vec3.ZERO, 0.75 + rng.nextDouble() * 0.6, false));
        double eyeSeg = 0.8 + rng.nextDouble() * 0.12, eyeAngle = 25 + rng.nextDouble() * 35, eyeScale = 0.8 + rng.nextDouble() * 0.5;
        if (!hunter) {
            parts.add(new PartPlacement(rng.nextBoolean() ? "primordia:mouth_filter" : "primordia:mouth_basic", 1.0, 0, Vec3.ZERO, 0.85 + rng.nextDouble() * 0.3, false));
            parts.add(new PartPlacement(rng.nextInt(3) == 0 ? "primordia:eyes_stalk" : "primordia:eyes_basic", eyeSeg, eyeAngle, Vec3.ZERO, eyeScale, true));
            if (rng.nextBoolean()) parts.add(new PartPlacement("primordia:fin_side", 0.45 + rng.nextDouble() * 0.2, 90, Vec3.ZERO, 0.6 + rng.nextDouble() * 0.5, true));
            if (rng.nextInt(3) == 0) parts.add(new PartPlacement("primordia:fin_dorsal", 0.4 + rng.nextDouble() * 0.2, 0, Vec3.ZERO, 0.6 + rng.nextDouble() * 0.4, false));
        } else {
            parts.add(new PartPlacement("primordia:mouth_fangs", 1.0, 0, Vec3.ZERO, 1.0 + rng.nextDouble() * 0.3, false));
            parts.add(new PartPlacement(rng.nextBoolean() ? "primordia:eyes_compound" : "primordia:eyes_basic", eyeSeg, eyeAngle, Vec3.ZERO, eyeScale, true));
            parts.add(new PartPlacement("primordia:fin_dorsal", 0.4 + rng.nextDouble() * 0.2, 0, Vec3.ZERO, 0.8 + rng.nextDouble() * 0.5, false));
            int extra = rng.nextInt(3);
            if (extra == 1) parts.add(new PartPlacement("primordia:spikes_back", 0.3, 0, Vec3.ZERO, 0.7 + rng.nextDouble() * 0.3, false));
            if (extra == 2) parts.add(new PartPlacement("primordia:fin_side", 0.55, 90, Vec3.ZERO, 0.7 + rng.nextDouble() * 0.3, true));
        }
        return new Genome(Genome.CURRENT_FORMAT, new UUID(rng.nextLong(), rng.nextLong()), kind.name, new UUID(0, 0),
                segs, length, parts, SwimParts.seaPaint(rng, hunter), 1, 0);
    }
}
