package dev.primordia.core.tidepool;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;

import java.util.random.RandomGenerator;

/**
 * Feeding spots: places worth swimming to, so a Spawnling has a reason to pick a direction (cell-stage research,
 * point 4). Each Spawnling has one spot at a time, a short swim away. A <b>bloom</b> is a glowing cloud of plankton
 * thick with plant bits; a <b>carcass</b> is a sinking dead fish that keeps shedding meat. A spot glows so it can be
 * seen from afar, and how far depends on the eyes: better eyes see spots from further away. Life gathers there too:
 * grazers come to feed and hunters follow them, so the richest food is also where the danger is.
 *
 * <p>Kelp beds count as feeding spots of their own: the more food plants around you, the more bits they shed.
 */
public final class FeedingSpots {
    private FeedingSpots() {}

    public enum Kind {
        BLOOM(false),
        CARCASS(true);

        public final boolean meat;

        Kind(boolean meat) {
            this.meat = meat;
        }
    }

    /** How far from the Spawnling a new spot is placed, in blocks. */
    public static final int MIN_DISTANCE = 10, MAX_DISTANCE = 20;
    /** How long a spot lasts before it moves on, in ticks (90 seconds), and how far it may be before it is dropped. */
    public static final int LIFE_TICKS = 1800, DROP_DISTANCE = 48;
    /** Bits a spot keeps around itself, and within how many blocks of its centre. */
    public static final int FOOD_HELD = 8;
    public static final double FOOD_RADIUS = 1.5;
    /** Bits a spot can give in all before it is eaten out and a new one appears elsewhere: a bloom, and a carcass
     * (fewer, since nothing else eats meat bits and meat must stay the harder diet, as in Spore). */
    public static final int FOOD_TOTAL = 30, CARCASS_TOTAL = 12;

    public static int total(Kind kind) {
        return kind == Kind.CARCASS ? CARCASS_TOTAL : FOOD_TOTAL;
    }
    /** How far away a spot's glow can be seen with no eyes, and what each kind of eye adds, in blocks. */
    public static final double SENSE_BASE = 12, SENSE_BASIC = 6, SENSE_STALK = 10, SENSE_COMPOUND = 14;
    /** Plant bits a kelp bed may shed at once: one per food plant found, up to this many. */
    public static final int BED_SHED_MAX = 3;

    /**
     * How far away a Spawnling with this body can see a feeding spot glow. Eyes matter here, as in the
     * research's fix for point 4: better eyes, wider sense. The best pair of eyes counts, plus a little for more.
     */
    public static double senseRange(Genome body) {
        double best = 0, extra = 0;
        for (PartPlacement p : body.parts()) {
            double e = switch (p.partId()) {
                case "primordia:eyes_basic" -> SENSE_BASIC;
                case "primordia:eyes_stalk" -> SENSE_STALK;
                case "primordia:eyes_compound" -> SENSE_COMPOUND;
                default -> 0;
            };
            if (e > best) {
                extra += best / 4;
                best = e;
            } else extra += e / 4;
        }
        return SENSE_BASE + best + Math.min(extra, 6);
    }

    /** The kind of the next spot for a mouth that takes plants, meat or both. Null if it eats neither. */
    public static Kind next(boolean eatsPlants, boolean eatsMeat, RandomGenerator rng) {
        if (eatsPlants && eatsMeat) return rng.nextInt(3) == 0 ? Kind.CARCASS : Kind.BLOOM;
        if (eatsPlants) return Kind.BLOOM;
        if (eatsMeat) return Kind.CARCASS;
        return null;
    }

    /**
     * Plant bits always kept around a Spawnling in open water, and the chance per shed of one more plankton bit
     * once there are that many. The cell stage never leaves you without floating food; neither does the sea.
     */
    public static final int OPEN_WATER_MIN = 5;
    public static final double PLANKTON_CHANCE = 0.35;

    /** Chance this shed adds a plankton bit, with this many plant bits already around the Spawnling. */
    public static double planktonChance(int plantBitsNearby) {
        return plantBitsNearby < OPEN_WATER_MIN ? 1.0 : PLANKTON_CHANCE;
    }

    /** Hatchlings (below this step) get their feeding spot closer, between these distances, so the first meal is near. */
    public static final int YOUNG_STEP = 2, YOUNG_MIN_DISTANCE = 6, YOUNG_MAX_DISTANCE = 12;

    public static int minDistance(int step) {
        return step < YOUNG_STEP ? YOUNG_MIN_DISTANCE : MIN_DISTANCE;
    }

    public static int maxDistance(int step) {
        return step < YOUNG_STEP ? YOUNG_MAX_DISTANCE : MAX_DISTANCE;
    }

    /** Plant bits a kelp bed sheds at once when the Spawnling's surroundings show this many food plants. */
    public static int bedShed(int plantsFound) {
        return Math.max(0, Math.min(BED_SHED_MAX, plantsFound));
    }

    /** Whether a spot should move on: too old, eaten out, or left far behind. */
    public static boolean spent(Kind kind, int age, int given, double distance) {
        return age >= LIFE_TICKS || given >= total(kind) || distance > DROP_DISTANCE;
    }
}
