package dev.primordia.core.tribe;

import dev.primordia.core.progress.Diet;

/**
 * A rival's personality, after Civ 6's leader agendas: one fixed trait that comes from its diet, which the player can
 * read from its body, and one hidden trait rolled from its seed, which shows on screens only once the player has
 * dealt with the rival. Both nudge the routes a little; none blocks one. Also rolls the starting mood, so every tribe
 * opens differently (Fable replayability review, 16 Dec 2026), within the shape Spore gives its five. All numbers invented, test at checkpoint.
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
    /** How a tribe's first five rivals start (Spore: the first is neutral, the last hostile): the first, a wary one and a hostile one. */
    static final int START_FIRST = 0, START_WARY = -30, START_HOSTILE = -60;
    /** Starting meters rolled from the seed for any rival past the fifth and the Nether's: hostile, cold wary, wary, friendly. */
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

    /**
     * The relation meter one of a tribe's five rivals starts at: the first is neutral, the second and third wary, the
     * fourth wary or hostile by the tribe's id, and the last hostile. Traits nudge the number but never the mood.
     * Rivals past the fifth roll as {@link #startMeter(long)}.
     */
    public int startMeter(int index, java.util.UUID tribe, long seed) {
        if (index < 0 || index > 4) return startMeter(seed);
        boolean angry = Math.floorMod(mix(tribe.getMostSignificantBits() ^ tribe.getLeastSignificantBits()), 2L) == 0;
        if (index == 4 || index == 3 && angry) return Math.min(RivalRules.HOSTILE_METER, START_HOSTILE + nudge());
        return Math.max(RivalRules.HOSTILE_METER + 1, Math.min(RivalRules.FRIEND_METER - 1, (index == 0 ? START_FIRST : START_WARY) + nudge()));
    }

    private int nudge() {
        return (has(Trait.CAUTIOUS) ? 8 : 0) - (has(Trait.PROUD) ? 8 : 0) - (has(Trait.WARLIKE) ? 15 : 0);
    }

    /** The relation meter a rival outside the first five starts at: rolled from its seed, nudged by its traits. */
    public int startMeter(long seed) {
        return START[(int) Math.floorMod(mix(seed) >>> 8, (long) START.length)] + nudge();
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

    /** What a performance worth {@code song} adds to the meter: a Proud temper takes a sixth more from it. */
    public int songMeter(int song) { return song > 0 && has(Trait.PROUD) ? song + Math.max(1, song / 6) : song; }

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
