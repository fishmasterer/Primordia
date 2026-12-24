package dev.primordia.core.breeding;

/**
 * Timings and limits for eggs, hatching and growing up. Ticks are game ticks (20 a second). The numbers follow
 * Minecraft's own sniffer (egg: 20 minutes, 10 on moss; baby: 20 minutes to grow), ARK (twins 10%, triplets 2%;
 * eggs need the right warmth) and Spore (babies have half health and don't fight back).
 */
public final class BreedingRules {
    private BreedingRules() {}

    /** An egg left on its own hatches after twenty minutes, like a sniffer egg. */
    public static final int INCUBATION_TICKS = 24000;
    /** A warm egg (on moss, or next to a Nest, campfire, fire, lava or magma) hatches twice as fast. */
    public static final int WARM_RATE = 2;
    /** A hatchling takes twenty minutes to grow up, like a vanilla baby animal. */
    public static final int GROWTH_TICKS = 24000;
    /** Feeding a hatchling takes this share off the time it has left to grow. */
    public static final double FEED_GROWTH_SHARE = 0.1;
    /** Parents rest this long before they can lay again (vanilla's breeding cooldown). */
    public static final int PARENT_COOLDOWN_TICKS = 6000;
    /** ARK: a 10% chance of twins and 2% of triplets. */
    public static final double TWINS = 0.10, TRIPLETS = 0.02;
    /** Spore: babies have half an adult's health. */
    public static final double HATCHLING_HEALTH = 0.5;

    /** Twins when both parents were courted with their species' favourite food (Palworld audit, idea 5). Triplets stay 2%. */
    public static final double TWINS_COURTED = 0.25;

    /** How many eggs one mating lays, from a roll in [0, 1). */
    public static int clutch(double roll) {
        return clutch(roll, Courtship.PLAIN);
    }

    /** How many eggs one mating lays after this courtship, from a roll in [0, 1). */
    public static int clutch(double roll, Courtship courtship) {
        if (roll < TRIPLETS) return 3;
        if (roll < TRIPLETS + (courtship == Courtship.FAVOURITE ? TWINS_COURTED : TWINS)) return 2;
        return 1;
    }

    /**
     * What a pair was courted with (Palworld audit, idea 5, after Palworld's breeding cakes). A pair counts only when
     * both parents were courted with the same kind of treat; any other food works as it always has. The parents' rest
     * after laying is the same either way, so eggs per hour stay bounded.
     */
    public enum Courtship {
        /** Any other food. */
        PLAIN,
        /** The species' favourite food (the one that impresses it): a better chance of twins. */
        FAVOURITE,
        /** A golden carrot, which any diet takes as a courtship treat: a better chance of each mutation. */
        GOLDEN;

        /** What a pair adds up to: the shared treat, or plain when the two differ. */
        public static Courtship pair(Courtship a, Courtship b) {
            return a == b ? a : PLAIN;
        }

        /** Each mutation roll's chance for this pair. */
        public double mutationChance() {
            return this == GOLDEN ? Inheritance.MUTATION_CHANCE_COURTED : Inheritance.MUTATION_CHANCE;
        }
    }

    /** A hatchling starts at this share of its grown size. */
    public static final double HATCHLING_SIZE = 0.4;

    /** Incubation progress per tick: warm eggs count double. */
    public static int incubationStep(boolean warm) {
        return warm ? WARM_RATE : 1;
    }

    /**
     * How grown a creature is, 0 (just hatched) to 1 (adult), from its vanilla age: negative while young,
     * counting up to 0. Adults have age 0 or a positive breeding cooldown.
     */
    public static double growth(int age) {
        return growth(age, GROWTH_TICKS);
    }

    /**
     * {@link #growth(int)} for a creature that hatched with {@code total} ticks to grow (a tribe's first kin grow up in
     * a minute, not a day), so it still starts at hatchling size and grows evenly to full.
     */
    public static double growth(int age, int total) {
        if (age >= 0) return 1.0;
        int t = total > 0 ? total : GROWTH_TICKS;
        return Math.max(0.0, Math.min(1.0, 1.0 + (double) age / t));
    }

    /** Body size multiplier for a given growth: the hatchling size rising evenly to 1. */
    public static double sizeAt(double growth) {
        double g = Math.max(0, Math.min(1, growth));
        return HATCHLING_SIZE + (1 - HATCHLING_SIZE) * g;
    }

    /** The age after one feeding: a tenth of the remaining time is taken off, at least one second. */
    public static int fedAge(int age) {
        if (age >= 0) return age;
        int off = Math.max(20, (int) Math.round(-age * FEED_GROWTH_SHARE));
        return Math.min(0, age + off);
    }
}
