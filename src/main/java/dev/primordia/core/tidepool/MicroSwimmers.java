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
        APEX,
        /** Circles its quarry, closing a little each lap, then darts through for a nip and swims off to circle again. */
        ORBITER,
        /** Latches onto a Spawnling's back and drains its growth until it is shaken off ({@link TidePoolLife}). */
        PARASITE,
        /** Keeps its distance and fires slow spines; flees when you close. */
        SHOOTER,
        /** Grazes and is harmless until hurt or crowded, then swells up: untouchable, and it pushes everything back. */
        PUFFER,
        /** Slow, and never gives up the chase: easy to outswim, it teaches fleeing (Spore's slow seeker). */
        SEEKER,
        /** A chain of segments: only the last can be bitten, and its head bites (Spore's caterpillar). */
        CATERPILLAR,
        /** A drifting sac that bursts when bitten: a shove and a spray of plant bits (Spore's water balloon). */
        BALLOON,
        /** Darts in, bites once, flees, and comes back (Spore's mosquito). */
        MOSQUITO,
        /** Can't be eaten or hurt; knock it and it flies, hurting what it hits (Spore's pool ball). */
        POOL_BALL,
        /** Survives a bite and leaks meat as it flees (Spore's leak). */
        LEAK
    }

    /**
     * The rest of a kind's mind, after the shared record that tunes every cell mind in the decomp: whether it schools,
     * whether it ever attacks a Spawnling, whether it spares Spawnlings smaller than its own step (Spore's "won't
     * attack the player while small"), and its sleep cycle in ticks (0 asleep: it never sleeps).
     */
    public record Mind(boolean flocks, boolean attacksSpawnlings, boolean sparesSmall, int awakeTicks, int asleepTicks) {
        public boolean sleeps() {
            return asleepTicks > 0;
        }

        /** Whether it is asleep at this point of its cycle (ticks since its cycle began). */
        public boolean asleepAt(int ticks) {
            if (!sleeps()) return false;
            return Math.floorMod(ticks, awakeTicks + asleepTicks) >= awakeTicks;
        }
    }

    /**
     * What a kind of swimmer fears, as the decomp's cell minds list it (mouths, weapons, electricity, poison): a
     * hunter breaks off from a Spawnling that shows it ({@link TidePoolLife#shows}). This is what makes a part a choice
     * against particular neighbours.
     */
    public enum Fear {
        /** A spark gland. */
        ZAP,
        /** Quills or an ink sac. */
        POISON,
        /** Fangs or a snout barb: a mouth that can crack it. */
        MOUTHS,
        /** Back spikes. */
        SPIKES;

        /** The id used in the fears list ("zap", "poison", "mouths", "spikes"). */
        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        /** The fears named in a list like {@code ["zap", "poison"]}; unknown names are skipped. */
        public static java.util.Set<Fear> parse(String... ids) {
            java.util.Set<Fear> out = java.util.EnumSet.noneOf(Fear.class);
            for (String id : ids) for (Fear f : values()) if (f.id().equals(id)) out.add(f);
            return out;
        }
    }

    public enum Kind {
        /** Small and harmless, eats plant bits and swims in schools; prey for hunters and meat for you. */
        GRAZER("Glimmerfry", Role.PREY, 0, 0.16, 3, 0, 3, 2, 7, new String[]{}),
        /** Bigger, bites; leaves Spawnlings alone once they are its size, at step 2. */
        HUNTER("Needlemaw", Role.HUNTER, 0, 0.30, 6, 2, 6, 2, 3, new String[]{"zap", "spikes"}),
        /** Step 1: a slow pulsing bell with quills. It never chases, but touching it stings. */
        STINGBELL("Stingbell", Role.DRIFTER, 1, 0.26, 4, 1, 4, 1, 2, new String[]{}),
        /** Step 2: an armoured grazer that creeps along the seabed. Tough, slow, and a lot of meat. */
        SHELLMITE("Shellmite", Role.PREY, 2, 0.22, 10, 0, 5, 4, 3, new String[]{}),
        /** Step 3: an ambush hunter half buried on the bottom, lunging at Spawnlings that pass close. */
        LURKJAW("Lurkjaw", Role.AMBUSH, 3, 0.45, 12, 3, 9, 3, 2, new String[]{"poison"}),
        /** Step 4: the top predator, always bigger than you. Rare, slow to turn, and best swum away from. */
        GULPER("Gulper", Role.APEX, 4, 0.95, 30, 4, 25, 8, 2, new String[]{}),
        /**
         * Step 4: the second apex, the weed hunter. It lives in kelp and seagrass and sees you there, so cover is no
         * longer perfectly safe at the top step, but it never leaves the weeds: open water is safe from it, where the
         * Gulper hunts. Its weak point is its leash (research/spore-density-check.md, gap 5: one apex against six).
         */
        KELPCOIL("Kelpcoil", Role.APEX, 4, 0.8, 24, 3, 20, 6, 2, new String[]{"zap"}),
        /**
         * Step 1: the orbiter. It circles the nearest Spawnling or school at 2 blocks, closing a little each lap, then
         * darts through for half a heart and swims off to circle again. Easy to bite as it passes: it teaches timing.
         * Wears the spark gland. Flees Spawnlings from step 3.
         */
        RINGFIN("Ringfin", Role.ORBITER, 1, 0.34, 4, 1, 5, 2, 2, new String[]{"poison"}),
        /**
         * Step 2: the parasite. Small and fast, it latches onto a Spawnling's back and drains growth (never health, never
         * below the current step) until it is shaken off. Wears the sucker mouth. Back spikes keep it off.
         */
        LEECHLING("Leechling", Role.PARASITE, 2, 0.14, 3, 0, 4, 1, 2, new String[]{"spikes"}),
        /** Step 2: the shooter. Keeps 5 to 7 blocks away and fires a slow spine every 3 seconds; flees when you close. */
        SPITFRY("Spitfry", Role.SHOOTER, 2, 0.42, 4, 1, 5, 2, 2, new String[]{"mouths"}),
        /** Step 3: the puffer. Harmless until hurt or crowded, then it swells to twice its size. Wears the ink sac. */
        BLOATFIN("Bloatfin", Role.PUFFER, 3, 0.3, 10, 0, 7, 4, 2, new String[]{}),
        /** Step 0: the slow seeker. It never gives up, but anything can outswim it. */
        DRIFTJAW("Driftjaw", Role.SEEKER, 0, 0.24, 6, 1, 4, 2, 2, new String[]{"spikes"}),
        /** Step 3: the Linkworm's head, trailing 4 to 6 segments; only the last segment can be bitten. */
        LINKWORM("Linkworm", Role.CATERPILLAR, 3, 0.26, 10, 2, 8, 2, 1, new String[]{"zap"}),
        /** One segment of a Linkworm: never rolled on its own. Bitten off the tail, it is 2 meat. */
        LINK_SEGMENT("Linkworm", Role.CATERPILLAR, 99, 0.22, 4, 0, 2, 2, 0, new String[]{}),
        /** Step 1: the water balloon. Bite it and it bursts: a shove and 3 plant bits. */
        POPBLADDER("Popbladder", Role.BALLOON, 1, 0.24, 1, 0, 1, 0, 1, new String[]{}),
        /** Step 2: the mosquito. Darts in, bites once, flees for 6 seconds, comes back. One bite kills it. Wears cilia. */
        NIPPER("Nipper", Role.MOSQUITO, 2, 0.12, 1, 1, 3, 1, 2, new String[]{"poison"}),
        /** Step 0: the pool ball. Can't be eaten or hurt; knock it and it flies. */
        PEBBLESHELL("Pebbleshell", Role.POOL_BALL, 0, 0.18, 20, 0, 0, 0, 1, new String[]{}),
        /** Step 1: the leak. Bitten, it survives and leaks meat as it flees: follow it to feed. */
        SEEPLING("Seepling", Role.LEAK, 1, 0.2, 8, 0, 3, 1, 2, new String[]{}),
        /**
         * The Tide Pool's boss and Spore's dragon cell ({@link OldOneRules}): never rolled, it is sent by the server's
         * own rules. Passes as a harmless shadow from step 3; a step 4 bite starts the fight. Pays its fighters itself, so
         * its kill pays no DNA of its own.
         */
        OLD_ONE("Old One", Role.APEX, 99, 2.5, OldOneRules.BASE_HEALTH, 0, 0, 8, 0, new String[]{});

        public final String name;
        public final Role role;
        /** The Spawnling growth step from which it appears, and the step from which it fears Spawnlings, by its size ({@link #outgrownFrom}). */
        public final int fromStep, fearsStep;
        /** Body length in blocks, health and bite in half-hearts, and DNA it pays the Spawnling that eats it. */
        public final double height;
        public final float health, attack;
        public final int dna;
        /** Meat bits it leaves when killed, and how often it turns up among the kinds of its step. */
        public final int meat, weight;
        /** What makes it break off from a Spawnling ({@link Fear}), as data: {@code ["zap", "spikes"]}. */
        public final java.util.Set<Fear> fears;

        Kind(String name, Role role, int fromStep, double height, float health, float attack, int dna, int meat, int weight, String[] fears) {
            this.name = name;
            this.role = role;
            this.fromStep = fromStep;
            this.height = height;
            this.health = health;
            this.attack = attack;
            this.dna = dna;
            this.meat = meat;
            this.weight = weight;
            this.fearsStep = outgrownFrom(bulk());
            this.fears = java.util.Collections.unmodifiableSet(Fear.parse(fears));
        }

        /**
         * How big it counts for the one size rule, in blocks: its own length, with three exceptions. A Linkworm is as long as
         * its whole chain. A Leechling and a Nipper are pests, which live on what is bigger than they are, so they go for a
         * Spawnling until it is as big as a Spitfry.
         */
        public double bulk() {
            return switch (name) {
                case "Linkworm" -> 0.45;
                case "Leechling", "Nipper" -> 0.42;
                default -> height;
            };
        }

        /** The rest of its mind, as data. */
        public Mind mind() {
            return switch (this) {
                case GRAZER -> new Mind(true, false, true, 0, 0);
                case HUNTER, STINGBELL, RINGFIN, SPITFRY, DRIFTJAW, NIPPER, LINKWORM, LEECHLING -> new Mind(false, true, true, 0, 0);
                // Spore's sleeper: awake 30 seconds, asleep 20; a loud thing nearby wakes it early.
                case LURKJAW -> new Mind(false, true, true, 600, 400);
                // The apexes keep the old rule: never a Spawnling below their step.
                case GULPER, KELPCOIL -> new Mind(false, true, true, 0, 0);
                default -> new Mind(false, false, true, 0, 0);
            };
        }

        /** A pure hazard: no food, no fight, only something to steer round or use (at most {@link #MAX_HAZARDS} near you). */
        public boolean hazard() {
            return role == Role.BALLOON || role == Role.POOL_BALL;
        }

        /** Whether it eats plant bits (and so races you for them). */
        public boolean grazes() {
            return role == Role.PREY || role == Role.DRIFTER || role == Role.PUFFER || role == Role.LEAK;
        }

        /** Whether it flees a Spawnling at this growth step (prey always do; hunters once you outgrow them). */
        public boolean flees(int spawnlingStep) {
            return flees(spawnlingStep, spawnlingStep);
        }

        /** The same, for a Spawnling that looks {@code apparentStep} big: like {@link #chases}, a parasite goes by real size. */
        public boolean flees(int spawnlingStep, int apparentStep) {
            return switch (role) {
                case PREY, LEAK -> true;
                case HUNTER, ORBITER, SEEKER, MOSQUITO, SHOOTER -> apparentStep >= fearsStep;
                case PARASITE -> spawnlingStep >= fearsStep;
                default -> false;
            };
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
            Mind mind = mind();
            if (!mind.attacksSpawnlings()) return false;
            // Never a Spawnling too small for its own step: a grown friend's predators don't wreck a hatchling.
            if (mind.sparesSmall() && spawnlingStep < fromStep) return false;
            return switch (role) {
                case HUNTER, AMBUSH, ORBITER, SHOOTER, SEEKER, MOSQUITO, CATERPILLAR -> apparentStep < fearsStep;
                // A parasite goes by real size: a big outline doesn't stop something that wants your back.
                case PARASITE -> spawnlingStep < fearsStep;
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
            return role != Role.PREY && role != Role.PUFFER && role != Role.LEAK && !hazard();
        }

    }

    /**
     * The one size rule: what is smaller than you is food or flees, what is your size is a fight, what is bigger is a
     * danger. So a hunter chases a Spawnling until the first growth step at which that is as big as the hunter is; 99 for one
     * no Spawnling outgrows.
     */
    public static int outgrownFrom(double bulk) {
        for (int s = 0; s <= TidePoolRules.STEPS; s++) if (TidePoolRules.height(s) >= bulk - 1e-9) return s;
        return 99;
    }

    /** When something is killed or driven off, how far around small swimmers scatter, in blocks, and for how many ticks. */
    public static final double SCATTER_RANGE = 6;
    public static final int SCATTER_TICKS = 40;
    /** A driven-off hunter is gone for good: it flees this many ticks, and after {@link #GONE_TICKS} leaves the water once out of reach. */
    public static final int DRIVEN_TICKS = 100, GONE_TICKS = 160;
    public static final double GONE_RANGE = 7;

    /** The kind saved under this name, or a Glimmerfry for anything unknown. */
    public static Kind kindNamed(String name) {
        for (Kind k : Kind.values()) if (k.name().equals(name)) return k;
        return Kind.GRAZER;
    }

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

    /**
     * Micro-swimmers kept around a Spawnling at this step: the water fills up as you grow and see further, with one
     * more at steps {@value #ROOM_STEP_A} and {@value #ROOM_STEP_B}, so the kinds that arrive there don't crowd out the old ones.
     */
    public static int maxNearby(int spawnlingStep) {
        int s = Math.max(0, Math.min(TidePoolRules.STEPS, spawnlingStep));
        return MAX_NEARBY + s + (s >= ROOM_STEP_A ? 1 : 0) + (s >= ROOM_STEP_C ? 1 : 0) + (s >= ROOM_STEP_B ? 1 : 0);
    }

    /** The steps that make room for one more swimmer. */
    public static final int ROOM_STEP_A = 2, ROOM_STEP_B = 4, ROOM_STEP_C = 3;
    /** The most pure hazards (Pebbleshells, Popbladders) around one Spawnling, kept out of the hunters' share. */
    public static final int MAX_HAZARDS = 2;

    /**
     * The cap for micro-swimmers in one stretch of water with this many Spawnlings in it: counted per area, not per
     * player, so a crowded pool is not a soup. One Spawnling has the cap; each one more adds half of it (rounded up).
     */
    public static int areaCap(int base, int spawnlings) {
        int extra = Math.max(0, spawnlings - 1);
        return base + (extra * base + 1) / 2;
    }

    /** The kinds living in the water at this growth step, in roster order. */
    public static List<Kind> kindsAt(int spawnlingStep) {
        List<Kind> out = new ArrayList<>();
        for (Kind k : Kind.values()) if (k.fromStep <= spawnlingStep) out.add(k);
        return out;
    }

    /** The kinds a Spawnling outgrows on reaching exactly this step: they chased it a step ago and don't any more. */
    public static List<Kind> outgrownAt(int step) {
        List<Kind> out = new ArrayList<>();
        for (Kind k : Kind.values()) if (step > 0 && k.fromStep < step && k.chases(step - 1) && !k.chases(step)) out.add(k);
        return out;
    }

    /** On a step up, how far around swimmers just outgrown take fright, in blocks, and for how many ticks they flee. */
    public static final double SCARE_RANGE = 16;
    public static final int SCARE_TICKS = 100;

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

    /** A kind for the water around a Spawnling at this growth step, by each kind's weight (segments are never rolled). */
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

    /** Growth steps with calm water: below this, at most {@link #CALM_MAX} Needlemaw and as many Driftjaws are near. */
    public static final int CALM_BELOW = 2, CALM_MAX = 1;

    /**
     * What a rolled kind becomes in the water of a Spawnling at this step, with {@code near} of that kind there
     * already: a Needlemaw or Driftjaw too many for a hatchling's calm water turns into Glimmerfry.
     */
    public static Kind calmed(Kind rolled, int spawnlingStep, long near) {
        boolean hunter = rolled == Kind.HUNTER || rolled == Kind.DRIFTJAW;
        return hunter && spawnlingStep < CALM_BELOW && near >= CALM_MAX ? Kind.GRAZER : rolled;
    }

    /** How many of a kind spawn together: Glimmerfry in schools, everything else alone. */
    public static int groupSize(Kind kind, RandomGenerator rng) {
        return kind.mind().flocks() ? 1 + rng.nextInt(SCHOOL_MAX) : 1;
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
    /** Ringfin silhouettes: a round disc made for circling. */
    static final List<double[]> RING_SHAPES = List.of(
            new double[]{0.08, 0.2, 0.22, 0.12, 0.5},
            new double[]{0.1, 0.22, 0.18, 0.45});
    /** Leechling silhouettes: small, slim and quick. */
    static final List<double[]> LEECH_SHAPES = List.of(
            new double[]{0.06, 0.1, 0.12, 0.11, 0.6},
            new double[]{0.07, 0.12, 0.13, 0.5});
    /** Spitfry silhouettes: a dart with a fat spine-pouch head. */
    static final List<double[]> SPIT_SHAPES = List.of(
            new double[]{0.08, 0.14, 0.2, 0.18, 0.6},
            new double[]{0.09, 0.16, 0.21, 0.55});
    /** Bloatfin silhouettes: a round sack that can double in size. */
    static final List<double[]> BLOAT_SHAPES = List.of(
            new double[]{0.12, 0.28, 0.32, 0.22, 0.55},
            new double[]{0.14, 0.3, 0.26, 0.5});
    /** Driftjaw silhouettes: a heavy, slow lump with a wide mouth. */
    static final List<double[]> DRIFT_SHAPES = List.of(new double[]{0.1, 0.2, 0.24, 0.22, 0.6}, new double[]{0.12, 0.22, 0.24, 0.5});
    /** Linkworm silhouettes: one segment of a chain (the head and each segment). */
    static final List<double[]> LINK_SHAPES = List.of(new double[]{0.14, 0.18, 0.16, 0.35}, new double[]{0.15, 0.19, 0.15, 0.3});
    /** Popbladder silhouettes: a thin-skinned round sac. */
    static final List<double[]> POP_SHAPES = List.of(new double[]{0.08, 0.26, 0.3, 0.2, 0.45}, new double[]{0.1, 0.3, 0.26, 0.4});
    /** Nipper silhouettes: a tiny needle. */
    static final List<double[]> NIP_SHAPES = List.of(new double[]{0.05, 0.08, 0.07, 0.5}, new double[]{0.04, 0.07, 0.08, 0.06, 0.55});
    /** Pebbleshell silhouettes: round and hard. */
    static final List<double[]> PEBBLE_SHAPES = List.of(new double[]{0.2, 0.28, 0.2, 0.35}, new double[]{0.22, 0.26, 0.22, 0.3});
    /** Seepling silhouettes: soft and leaky. */
    static final List<double[]> SEEP_SHAPES = List.of(new double[]{0.08, 0.18, 0.2, 0.14, 0.55}, new double[]{0.1, 0.2, 0.16, 0.5});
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
            case RINGFIN -> build(kind, RING_SHAPES, rng, true, List.of(
                    new PartPlacement("primordia:fin_tail", 0.0, 0, Vec3.ZERO, 0.6 + rng.nextDouble() * 0.3, false),
                    new PartPlacement("primordia:mouth_basic", 1.0, 0, Vec3.ZERO, 0.9 + rng.nextDouble() * 0.2, false),
                    new PartPlacement("primordia:eyes_basic", 0.82, 40, Vec3.ZERO, 0.7 + rng.nextDouble() * 0.3, true),
                    new PartPlacement(SwimParts.SPARK, 0.55 + rng.nextDouble() * 0.15, 0, Vec3.ZERO, 0.9 + rng.nextDouble() * 0.3, false),
                    new PartPlacement("primordia:fin_side", 0.5, 90, Vec3.ZERO, 0.7 + rng.nextDouble() * 0.3, true)));
            case LEECHLING -> build(kind, LEECH_SHAPES, rng, true, List.of(
                    new PartPlacement("primordia:fin_tail", 0.0, 0, Vec3.ZERO, 0.5 + rng.nextDouble() * 0.2, false),
                    new PartPlacement(SwimParts.SUCKER, 1.0, 0, Vec3.ZERO, 1.0 + rng.nextDouble() * 0.2, false),
                    new PartPlacement("primordia:eyes_basic", 0.8, 50, Vec3.ZERO, 0.5 + rng.nextDouble() * 0.2, true)));
            case SPITFRY -> build(kind, SPIT_SHAPES, rng, true, List.of(
                    new PartPlacement("primordia:fin_tail", 0.0, 0, Vec3.ZERO, 0.6 + rng.nextDouble() * 0.3, false),
                    new PartPlacement("primordia:mouth_basic", 1.0, 0, Vec3.ZERO, 0.8 + rng.nextDouble() * 0.2, false),
                    new PartPlacement("primordia:eyes_stalk", 0.85, 35, Vec3.ZERO, 0.6 + rng.nextDouble() * 0.2, true),
                    new PartPlacement("primordia:fin_dorsal", 0.45, 0, Vec3.ZERO, 0.8 + rng.nextDouble() * 0.3, false),
                    new PartPlacement(SwimParts.JET, 0.2, 0, Vec3.ZERO, 0.6 + rng.nextDouble() * 0.2, false)));
            case BLOATFIN -> build(kind, BLOAT_SHAPES, rng, false, List.of(
                    new PartPlacement("primordia:fin_tail", 0.0, 0, Vec3.ZERO, 0.5 + rng.nextDouble() * 0.2, false),
                    new PartPlacement("primordia:mouth_filter", 1.0, 0, Vec3.ZERO, 0.9 + rng.nextDouble() * 0.2, false),
                    new PartPlacement("primordia:eyes_basic", 0.8, 45, Vec3.ZERO, 0.8 + rng.nextDouble() * 0.3, true),
                    new PartPlacement(SwimParts.INK, 0.35 + rng.nextDouble() * 0.15, 180, Vec3.ZERO, 1.0 + rng.nextDouble() * 0.3, false),
                    new PartPlacement("primordia:fin_side", 0.5, 90, Vec3.ZERO, 0.5 + rng.nextDouble() * 0.2, true)));
            case DRIFTJAW -> build(kind, DRIFT_SHAPES, rng, true, List.of(
                    new PartPlacement("primordia:fin_tail", 0.0, 0, Vec3.ZERO, 0.5 + rng.nextDouble() * 0.2, false),
                    new PartPlacement("primordia:mouth_basic", 1.0, 0, Vec3.ZERO, 1.1 + rng.nextDouble() * 0.2, false),
                    new PartPlacement("primordia:eyes_basic", 0.85, 30, Vec3.ZERO, 0.6 + rng.nextDouble() * 0.2, true)));
            case LINKWORM -> build(kind, LINK_SHAPES, rng, true, List.of(
                    new PartPlacement("primordia:fin_tail", 0.0, 0, Vec3.ZERO, 0.5, false),
                    new PartPlacement("primordia:mouth_fangs", 1.0, 0, Vec3.ZERO, 1.0 + rng.nextDouble() * 0.2, false),
                    new PartPlacement("primordia:eyes_compound", 0.8, 40, Vec3.ZERO, 0.6 + rng.nextDouble() * 0.2, true)));
            case LINK_SEGMENT -> build(kind, LINK_SHAPES, rng, true, List.of(
                    new PartPlacement("primordia:fin_tail", 0.0, 0, Vec3.ZERO, 0.5, false),
                    new PartPlacement("primordia:mouth_basic", 1.0, 0, Vec3.ZERO, 0.5, false),
                    new PartPlacement("primordia:fin_side", 0.5, 90, Vec3.ZERO, 0.5, true)));
            case POPBLADDER -> build(kind, POP_SHAPES, rng, false, List.of(
                    new PartPlacement("primordia:fin_tail", 0.0, 0, Vec3.ZERO, 0.5, false),
                    new PartPlacement("primordia:mouth_basic", 1.0, 0, Vec3.ZERO, 0.6, false),
                    new PartPlacement("primordia:eyes_basic", 0.8, 50, Vec3.ZERO, 0.5, true)));
            case NIPPER -> build(kind, NIP_SHAPES, rng, true, List.of(
                    new PartPlacement("primordia:fin_tail", 0.0, 0, Vec3.ZERO, 0.5, false),
                    new PartPlacement("primordia:mouth_basic", 1.0, 0, Vec3.ZERO, 0.7, false),
                    new PartPlacement("primordia:eyes_basic", 0.8, 45, Vec3.ZERO, 0.5, true),
                    new PartPlacement(SwimParts.CILIA, 0.5, 0, Vec3.ZERO, 0.8 + rng.nextDouble() * 0.2, false)));
            case PEBBLESHELL -> build(kind, PEBBLE_SHAPES, rng, false, List.of(
                    new PartPlacement("primordia:fin_tail", 0.0, 0, Vec3.ZERO, 0.5, false),
                    new PartPlacement("primordia:mouth_basic", 1.0, 0, Vec3.ZERO, 0.5, false),
                    new PartPlacement("primordia:eyes_basic", 0.8, 40, Vec3.ZERO, 0.5, true)));
            case OLD_ONE -> build(kind, GULPER_SHAPES, rng, true, List.of(
                    new PartPlacement("primordia:fin_tail", 0.0, 0, Vec3.ZERO, 1.5, false),
                    new PartPlacement("primordia:mouth_fangs", 1.0, 0, Vec3.ZERO, 1.5, false),
                    new PartPlacement("primordia:eyes_compound", 0.85, 40, Vec3.ZERO, 0.8, true),
                    new PartPlacement(OldOneRules.CREST, 0.7, 0, Vec3.ZERO, 1.3, false),
                    new PartPlacement("primordia:fin_side", 0.55, 90, Vec3.ZERO, 1.2, true),
                    new PartPlacement("primordia:fin_dorsal", 0.4, 0, Vec3.ZERO, 1.4, false)));
            case SEEPLING -> build(kind, SEEP_SHAPES, rng, false, List.of(
                    new PartPlacement("primordia:fin_tail", 0.0, 0, Vec3.ZERO, 0.5 + rng.nextDouble() * 0.2, false),
                    new PartPlacement("primordia:mouth_filter", 1.0, 0, Vec3.ZERO, 0.8, false),
                    new PartPlacement("primordia:eyes_basic", 0.8, 40, Vec3.ZERO, 0.6, true),
                    new PartPlacement("primordia:fin_side", 0.5, 90, Vec3.ZERO, 0.5, true)));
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
