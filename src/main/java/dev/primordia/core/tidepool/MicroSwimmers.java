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
 * The wild life of the Tide Pool: small swimmers that share the water with Spawnlings. Grazers nibble Drift Food (and
 * compete with you for it); hunters chase small Spawnlings and grazers. Every growth step brings something new into
 * the water, the way each layer of flOw or each size in Feeding Frenzy does (cell-stage research, point 1), and a
 * Gulper stays bigger than you to the end (point 2). All are built from swim parts, so what you see on them is what
 * you can grow yourself.
 */
public final class MicroSwimmers {
    private MicroSwimmers() {}

    /** How a kind behaves. */
    public enum Role {
        /** Eats plant bits, flees Spawnlings: food for you and for hunters. */
        PREY,
        /** Chases Spawnlings smaller than {@link Kind#fearsStep} and prey. */
        HUNTER,
        /** Drifts and never chases, but stings whatever brushes it. */
        DRIFTER,
        /** Lies still on the seabed and lunges at what passes close. */
        AMBUSH,
        /** Bigger than any Spawnling: hunts everything, and everything small flees it. */
        APEX
    }

    public enum Kind {
        /** Small and harmless, eats plant bits and swims in schools; prey for hunters and meat for you. */
        GRAZER("Glimmerfry", Role.PREY, 0, 99, 0.16, 3, 0, 3, 2, 7),
        /** Bigger, bites; leaves Spawnlings alone once they reach {@link #HUNTER_FEARS_STEP}. */
        HUNTER("Needlemaw", Role.HUNTER, 0, HUNTER_FEARS_STEP, 0.30, 6, 2, 6, 2, 3),
        /** Step 1: a slow pulsing bell with quills. It never chases, but touching it stings. */
        STINGBELL("Stingbell", Role.DRIFTER, 1, 99, 0.26, 4, 1, 4, 1, 2),
        /** Step 2: an armoured grazer that creeps along the seabed. Tough, slow, and a lot of meat. */
        SHELLMITE("Shellmite", Role.PREY, 2, 99, 0.22, 10, 0, 5, 4, 3),
        /** Step 3: an ambush hunter half buried on the bottom, lunging at Spawnlings that pass close. */
        LURKJAW("Lurkjaw", Role.AMBUSH, 3, TidePoolRules.STEPS, 0.45, 12, 3, 9, 3, 2),
        /** Step 4: the top predator, always bigger than you. Rare, slow to turn, and best swum away from. */
        GULPER("Gulper", Role.APEX, 4, 99, 0.95, 30, 4, 25, 8, 2),
        /**
         * Step 4: the second apex, the weed hunter. It lives in kelp and seagrass and sees you there, so cover is no
         * longer perfectly safe at the top step, but it never leaves the weeds: open water is safe from it, where the
         * Gulper hunts. Its weak point is its leash (research/spore-density-check.md, gap 5: one apex against six).
         */
        KELPCOIL("Kelpcoil", Role.APEX, 4, 99, 0.8, 24, 3, 20, 6, 2);

        public final String name;
        public final Role role;
        /** The Spawnling growth step from which it appears, and the step from which it stops chasing Spawnlings. */
        public final int fromStep, fearsStep;
        /** Body length in blocks, health and bite in half-hearts, and DNA it pays the Spawnling that eats it. */
        public final double height;
        public final float health, attack;
        public final int dna;
        /** Meat bits it leaves when killed, and how often it turns up among the kinds of its step. */
        public final int meat, weight;

        Kind(String name, Role role, int fromStep, int fearsStep, double height, float health, float attack, int dna, int meat, int weight) {
            this.name = name;
            this.role = role;
            this.fromStep = fromStep;
            this.fearsStep = fearsStep;
            this.height = height;
            this.health = health;
            this.attack = attack;
            this.dna = dna;
            this.meat = meat;
            this.weight = weight;
        }

        /** Whether it eats plant bits (and so races you for them). */
        public boolean grazes() {
            return role == Role.PREY || role == Role.DRIFTER;
        }

        /** Whether it flees a Spawnling at this growth step (prey always do; hunters once you outgrow them). */
        public boolean flees(int spawnlingStep) {
            return role == Role.PREY || role == Role.HUNTER && spawnlingStep >= fearsStep;
        }

        /** Whether it chases or strikes a Spawnling at this growth step. */
        public boolean chases(int spawnlingStep) {
            return chases(spawnlingStep, spawnlingStep);
        }

        /**
         * Whether it chases or strikes a Spawnling at this growth step that looks {@code apparentStep} big
         * ({@link SwimParts#apparentStep}): its real size decides whether it is in this kind's water at all, how big it
         * looks decides whether a hunter dares.
         */
        public boolean chases(int spawnlingStep, int apparentStep) {
            // Never a Spawnling too small for its own step: a grown friend's predators don't wreck a hatchling.
            if (spawnlingStep < fromStep) return false;
            return switch (role) {
                case HUNTER, AMBUSH -> apparentStep < fearsStep;
                case APEX -> true;
                default -> false;
            };
        }

        /** Whether it hunts in cover (sees a Spawnling hidden in the weeds) and is leashed to it (never chases out). */
        public boolean weedHunter() {
            return this == KELPCOIL;
        }

        /** Whether it is a threat a Spawnling at this step should know about (for the "new in the water" message). */
        public boolean threat() {
            return role != Role.PREY;
        }

    }

    /** The kind saved under this name, or a Glimmerfry for anything unknown. */
    public static Kind kindNamed(String name) {
        for (Kind k : Kind.values()) if (k.name().equals(name)) return k;
        return Kind.GRAZER;
    }

    /** A Spawnling at this growth step or more is too big for Needlemaws to chase. */
    public static final int HUNTER_FEARS_STEP = 4;
    /** Micro-swimmers kept around a hatchling (more each step), the most Gulpers near one, and the spawn band in blocks. */
    public static final int MAX_NEARBY = 6, MAX_APEX = 1;
    public static final double HUNTER_SHARE = 0.3;
    public static final int SPAWN_MIN = 8, SPAWN_MAX = 14;
    /** Glimmerfry come in schools of 1 to this many. */
    public static final int SCHOOL_MAX = 4;

    /** Whether a Needlemaw will chase a Spawnling at this growth step. */
    public static boolean hunts(int spawnlingStep) {
        return Kind.HUNTER.chases(spawnlingStep);
    }

    /** Micro-swimmers kept around a Spawnling at this step: the water fills up as you grow and see further. */
    public static int maxNearby(int spawnlingStep) {
        return MAX_NEARBY + Math.max(0, Math.min(TidePoolRules.STEPS, spawnlingStep));
    }

    /** The kinds living in the water at this growth step, in roster order. */
    public static List<Kind> kindsAt(int spawnlingStep) {
        List<Kind> out = new ArrayList<>();
        for (Kind k : Kind.values()) if (k.fromStep <= spawnlingStep) out.add(k);
        return out;
    }

    /** The kinds that first show up at exactly this growth step. */
    public static List<Kind> newAt(int spawnlingStep) {
        List<Kind> out = new ArrayList<>();
        for (Kind k : Kind.values()) if (k.fromStep == spawnlingStep) out.add(k);
        return out;
    }

    /** A kind for a hatchling's water: Glimmerfry and Needlemaws only. */
    public static Kind roll(RandomGenerator rng) {
        return roll(0, rng);
    }

    /** A kind for the water around a Spawnling at this growth step, by each kind's weight. */
    public static Kind roll(int spawnlingStep, RandomGenerator rng) {
        List<Kind> kinds = kindsAt(spawnlingStep);
        int total = 0;
        for (Kind k : kinds) total += k.weight;
        int r = rng.nextInt(total);
        for (Kind k : kinds) {
            r -= k.weight;
            if (r < 0) return k;
        }
        return Kind.GRAZER;
    }

    /** How many of a kind spawn together: Glimmerfry in schools, everything else alone. */
    public static int groupSize(Kind kind, RandomGenerator rng) {
        return kind == Kind.GRAZER ? 1 + rng.nextInt(SCHOOL_MAX) : 1;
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

    /** Stingbell silhouettes: a round bell and a long trailing body. */
    static final List<double[]> BELL_SHAPES = List.of(
            new double[]{0.05, 0.12, 0.26, 0.3, 0.55},
            new double[]{0.06, 0.1, 0.22, 0.28, 0.24, 0.6});
    /** Shellmite silhouettes: flat, wide and armoured. */
    static final List<double[]> MITE_SHAPES = List.of(
            new double[]{0.16, 0.26, 0.26, 0.18, 0.6},
            new double[]{0.2, 0.3, 0.22, 0.5});
    /** Lurkjaw silhouettes: a thin tail and a huge flat head. */
    static final List<double[]> LURK_SHAPES = List.of(
            new double[]{0.08, 0.16, 0.3, 0.36, 0.9},
            new double[]{0.1, 0.2, 0.34, 0.8});
    /** Kelpcoil silhouettes: long and ribbon-thin, to vanish among kelp stalks. */
    static final List<double[]> COIL_SHAPES = List.of(
            new double[]{0.06, 0.1, 0.13, 0.14, 0.12, 0.16, 1.6},
            new double[]{0.05, 0.09, 0.12, 0.12, 0.15, 1.4});
    /** Gulper silhouettes: all mouth. */
    static final List<double[]> GULPER_SHAPES = List.of(
            new double[]{0.12, 0.24, 0.36, 0.42, 0.38, 1.4},
            new double[]{0.1, 0.3, 0.44, 0.4, 1.2});

    /**
     * A design of this kind. Valid by the editor's rules, made only of swim parts. Each one is its own little
     * creature: a silhouette for its kind, its own proportions, part sizes and bright sea colours, the way
     * cell-stage games fill a pool with many small species instead of one copied fish. Grazers are round and
     * pastel; hunters are long or big-jawed, in warm or murky colours, so danger reads at a glance.
     */
    public static Genome design(Kind kind, RandomGenerator rng) {
        return switch (kind) {
            case GRAZER, HUNTER -> designSmall(kind, rng);
            case STINGBELL -> build(kind, BELL_SHAPES, rng, true, List.of(
                    new PartPlacement("primordia:fin_tail", 0.0, 0, Vec3.ZERO, 0.5 + rng.nextDouble() * 0.2, false),
                    new PartPlacement("primordia:mouth_filter", 1.0, 0, Vec3.ZERO, 0.8 + rng.nextDouble() * 0.3, false),
                    new PartPlacement("primordia:eyes_basic", 0.75, 50, Vec3.ZERO, 0.5 + rng.nextDouble() * 0.2, true),
                    new PartPlacement("primordia:detail_quills", 0.7 + rng.nextDouble() * 0.15, 0, Vec3.ZERO, 1.0 + rng.nextDouble() * 0.4, false),
                    new PartPlacement("primordia:detail_quills", 0.35 + rng.nextDouble() * 0.15, 0, Vec3.ZERO, 0.8 + rng.nextDouble() * 0.4, false)));
            case SHELLMITE -> build(kind, MITE_SHAPES, rng, false, List.of(
                    new PartPlacement("primordia:fin_tail", 0.0, 0, Vec3.ZERO, 0.6 + rng.nextDouble() * 0.2, false),
                    new PartPlacement(rng.nextBoolean() ? "primordia:mouth_filter" : "primordia:mouth_basic", 1.0, 0, Vec3.ZERO, 0.9, false),
                    new PartPlacement("primordia:eyes_stalk", 0.85, 35, Vec3.ZERO, 0.6 + rng.nextDouble() * 0.3, true),
                    new PartPlacement("primordia:spikes_back", 0.35 + rng.nextDouble() * 0.2, 0, Vec3.ZERO, 1.1 + rng.nextDouble() * 0.3, false),
                    new PartPlacement("primordia:fin_side", 0.5, 90, Vec3.ZERO, 0.5 + rng.nextDouble() * 0.2, true)));
            case LURKJAW -> build(kind, LURK_SHAPES, rng, true, List.of(
                    new PartPlacement("primordia:fin_tail", 0.0, 0, Vec3.ZERO, 0.6 + rng.nextDouble() * 0.3, false),
                    new PartPlacement("primordia:mouth_fangs", 1.0, 0, Vec3.ZERO, 1.3 + rng.nextDouble() * 0.2, false),
                    new PartPlacement(rng.nextBoolean() ? "primordia:eyes_stalk" : "primordia:eyes_basic", 0.85, 30, Vec3.ZERO, 0.6 + rng.nextDouble() * 0.3, true),
                    new PartPlacement("primordia:spikes_back", 0.5, 0, Vec3.ZERO, 0.7 + rng.nextDouble() * 0.3, false),
                    new PartPlacement(SwimParts.BARB, 0.95, 0, Vec3.ZERO, 0.8 + rng.nextDouble() * 0.3, false)));
            case GULPER -> build(kind, GULPER_SHAPES, rng, true, List.of(
                    new PartPlacement("primordia:fin_tail", 0.0, 0, Vec3.ZERO, 1.2 + rng.nextDouble() * 0.3, false),
                    new PartPlacement("primordia:mouth_fangs", 1.0, 0, Vec3.ZERO, 1.4 + rng.nextDouble() * 0.1, false),
                    new PartPlacement("primordia:eyes_compound", 0.82, 45, Vec3.ZERO, 0.6 + rng.nextDouble() * 0.2, true),
                    new PartPlacement("primordia:fin_dorsal", 0.45, 0, Vec3.ZERO, 1.1 + rng.nextDouble() * 0.3, false),
                    new PartPlacement("primordia:fin_side", 0.6, 90, Vec3.ZERO, 0.9 + rng.nextDouble() * 0.3, true),
                    new PartPlacement("primordia:spikes_back", 0.25, 0, Vec3.ZERO, 0.9 + rng.nextDouble() * 0.3, false)));
            case KELPCOIL -> build(kind, COIL_SHAPES, rng, true, List.of(
                    new PartPlacement("primordia:fin_tail", 0.0, 0, Vec3.ZERO, 0.8 + rng.nextDouble() * 0.3, false),
                    new PartPlacement("primordia:mouth_fangs", 1.0, 0, Vec3.ZERO, 1.1 + rng.nextDouble() * 0.2, false),
                    new PartPlacement("primordia:eyes_stalk", 0.9, 40, Vec3.ZERO, 0.7 + rng.nextDouble() * 0.2, true),
                    new PartPlacement("primordia:fin_dorsal", 0.3, 0, Vec3.ZERO, 1.2 + rng.nextDouble() * 0.3, false),
                    new PartPlacement("primordia:fin_dorsal", 0.65, 0, Vec3.ZERO, 1.0 + rng.nextDouble() * 0.3, false)));
        };
    }

    private static Genome build(Kind kind, List<double[]> shapes, RandomGenerator rng, boolean fierce, List<PartPlacement> parts) {
        double[] shape = shapes.get(rng.nextInt(shapes.size()));
        int n = shape.length - 1;
        List<SpineSegment> segs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double r = Math.round(shape[i] * (0.9 + rng.nextDouble() * 0.2) * 1000) / 1000.0;
            segs.add(new SpineSegment((double) i / (n - 1), r, 0));
        }
        double length = shape[n] * (0.9 + rng.nextDouble() * 0.2);
        return new Genome(Genome.CURRENT_FORMAT, new UUID(rng.nextLong(), rng.nextLong()), kind.name, new UUID(0, 0),
                segs, length, parts, SwimParts.seaPaint(rng, fierce), 1, 0);
    }

    private static Genome designSmall(Kind kind, RandomGenerator rng) {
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
            parts.add(new PartPlacement(SwimParts.JET, 0.2, 0, Vec3.ZERO, 0.6 + rng.nextDouble() * 0.3, false)); // what a Glimmerfry leaves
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
