package dev.primordia.core.tribe;

import dev.primordia.core.progress.Diet;

/**
 * A rival's personality, after Civ 6's leader agendas: one fixed trait that comes from its diet, which the player can
 * read from its body, and one hidden trait rolled from its seed, which shows on screens only once the player has
 * dealt with the rival. Both nudge the routes a little; none blocks one. Also rolls the starting mood, so every tribe
 * opens differently (Fable replayability review, 16 Dec 2026). All numbers invented, test at checkpoint.
 */
public record RivalPersonality(Trait fixed, Trait hidden) {
    public enum Trait {
        /** Plant-eaters: slow to anger, start a little warmer. */
        CAUTIOUS("Cautious"),
        /** Meat-eaters: quick to anger, start a little colder; a passed trial counts for more. */
        PROUD("Proud"),
        /** Omnivores: gifts bank more goodwill. */
        CURIOUS("Curious"),
        /** Mouthless: nothing changes. */
        AUSTERE("Austere"),
        // hidden ones
        /** Raids twice as often and starts colder. */
        WARLIKE("Warlike"),
        /** Each delivery counts for more with them. */
        GREEDY("Greedy"),
        /** Attacks on their camp sting them half as much. */
        FORGIVING("Forgiving"),
        /** Gifts bank half the goodwill. */
        STUBBORN("Stubborn");

        public final String label;

        Trait(String label) { this.label = label; }
    }

    private static final Trait[] HIDDEN = {Trait.WARLIKE, Trait.GREEDY, Trait.FORGIVING, Trait.STUBBORN};
    /** Starting meters rolled from the seed: hostile, cold wary, wary, friendly. */
    private static final int[] START = {-60, -35, -15, 12};

    public static RivalPersonality of(Diet diet, long seed) {
        Trait fixed = switch (diet) {
            case HERBIVORE -> Trait.CAUTIOUS;
            case CARNIVORE -> Trait.PROUD;
            case OMNIVORE -> Trait.CURIOUS;
            case NONE -> Trait.AUSTERE;
        };
        return new RivalPersonality(fixed, HIDDEN[(int) Math.floorMod(mix(seed), (long) HIDDEN.length)]);
    }

    public boolean has(Trait t) { return fixed == t || hidden == t; }

    /** The relation meter the rival starts at: rolled from its seed, nudged by its traits. */
    public int startMeter(long seed) {
        int m = START[(int) Math.floorMod(mix(seed) >>> 8, (long) START.length)];
        if (has(Trait.CAUTIOUS)) m += 8;
        if (has(Trait.PROUD)) m -= 8;
        if (has(Trait.WARLIKE)) m -= 15;
        return m;
    }

    /** Nightly raid chance multiplier. */
    public double raidChanceScale() { return has(Trait.WARLIKE) ? 2.0 : 1.0; }

    /** Meter change for an attack on their camp. */
    public int attack(int delta) { return has(Trait.FORGIVING) ? delta / 2 : delta; }

    public int giftGoodwill() {
        int g = RivalRules.GOODWILL_PER_GIFT;
        if (has(Trait.CURIOUS)) g += 5;
        if (has(Trait.STUBBORN)) g /= 2;
        return g;
    }

    public int deliveryMeter() { return RivalRules.METER_DELIVERY + (has(Trait.GREEDY) ? 4 : 0); }

    public int trialMeter() { return RivalRules.METER_TRIAL + (has(Trait.PROUD) ? 5 : 0); }

    /**
     * The instrument it most likes to hear (brief T2): plant-eaters the flute, meat-eaters the horn, omnivores the
     * drum. Mouthless kinds have none.
     */
    public java.util.Optional<MusicRules.Instrument> favourite() {
        return switch (fixed) {
            case CAUTIOUS -> java.util.Optional.of(MusicRules.Instrument.FLUTE);
            case PROUD -> java.util.Optional.of(MusicRules.Instrument.HORN);
            case CURIOUS -> java.util.Optional.of(MusicRules.Instrument.DRUM);
            default -> java.util.Optional.empty();
        };
    }

    private static long mix(long seed) {
        long z = seed + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
