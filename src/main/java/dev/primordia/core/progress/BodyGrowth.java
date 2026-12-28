package dev.primordia.core.progress;

import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartTiers;
import dev.primordia.core.voyage.Planet;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Your body keeps evolving after the Creature stage (Fable's gameplay review, step 1): every big win in Tribe,
 * Civilization and Space changes the creature, because that is the reward players came for.
 *
 * <ul>
 *   <li>Each rival tribe won raises the complexity cap by {@link #PER_RIVAL}, for up to {@link #RIVALS} rivals
 *       (110 to 125).</li>
 *   <li>Each town level raises it by {@link #PER_TOWN_LEVEL} (to 140 at town level 5).</li>
 *   <li>Each new kind of planet landed on, once Civilization is finished, raises it by {@link #PER_PLANET_KIND}, for up
 *       to {@link #PLANET_KINDS} kinds (to 155).</li>
 *   <li>Each rival city won gives tier IV of one part line its species wears.</li>
 * </ul>
 *
 * The wins are kept as keys on the player ({@code rival:<id>}, {@code town_level:<n>}, {@code city:<id>},
 * {@code planet:<kind>}), so each
 * counts once, and disbanding and re-founding can't count a level twice. Pure rules, so the core tests can check them.
 * The numbers are starting values for Sky to change.
 */
public final class BodyGrowth {
    private BodyGrowth() {}

    /** Complexity cap per rival tribe won, and how many rivals count. */
    public static final int PER_RIVAL = 5, RIVALS = 3;
    /** Complexity cap per town level, and how many levels count. */
    public static final int PER_TOWN_LEVEL = 3, TOWN_LEVELS = 5;
    /** Complexity cap per kind of planet landed on, and how many of the seven kinds count, so nobody has to find them all. */
    public static final int PER_PLANET_KIND = 3, PLANET_KINDS = 5;
    /** The kind of a planet nothing lives on. The others are the families of life. */
    public static final String BARREN_KIND = "barren";
    /** The highest cap any body can reach: the Creature stage's 110 plus every Tribe, Civilization and Space raise. */
    public static final int MAX_CAP = CreatureGoals.COMPLEXITY_CAP[CreatureGoals.COMPLEXITY_CAP.length - 1]
            + PER_RIVAL * RIVALS + PER_TOWN_LEVEL * TOWN_LEVELS + PER_PLANET_KIND * PLANET_KINDS;

    public static String rivalKey(UUID rival) { return "rival:" + rival; }

    public static String townLevelKey(int level) { return "town_level:" + level; }

    public static String cityKey(UUID city) { return "city:" + city; }

    public static String planetKey(String kind) { return "planet:" + kind; }

    /**
     * What kind of planet this is: its family of life, or {@link #BARREN_KIND}. Empty for the Kiln, which ends the
     * stage, and for a world of the ordinary game like the End, which needs no ship.
     */
    public static Optional<String> planetKind(Planet p) {
        if (p.ring() == 0 || p.dimension().isEmpty() || p.dimension().startsWith("minecraft:")) return Optional.empty();
        return Optional.of(p.life().family().isBlank() ? BARREN_KIND : p.life().family().toLowerCase(Locale.ROOT));
    }

    static long count(Set<String> keys, String prefix) {
        return keys.stream().filter(k -> k.startsWith(prefix)).count();
    }

    /** Rival tribes won that count toward the cap (at most {@link #RIVALS}). */
    public static int rivalsWon(Set<String> keys) {
        return (int) Math.min(RIVALS, count(keys, "rival:"));
    }

    /** Town levels reached that count toward the cap (at most {@link #TOWN_LEVELS}). */
    public static int townLevels(Set<String> keys) {
        int n = 0;
        for (int l = 1; l <= TOWN_LEVELS; l++) if (keys.contains(townLevelKey(l))) n++;
        return n;
    }

    /** Kinds of planet landed on that count toward the cap (at most {@link #PLANET_KINDS}). */
    public static int planetKinds(Set<String> keys) {
        return (int) Math.min(PLANET_KINDS, count(keys, "planet:"));
    }

    /** What the Tribe, Civilization and Space wins add to the complexity cap. */
    public static int capBonus(Set<String> keys) {
        return rivalsWon(keys) * PER_RIVAL + townLevels(keys) * PER_TOWN_LEVEL + planetKinds(keys) * PER_PLANET_KIND;
    }

    // ---- evolution levels 6 to 8 ------------------------------------------------------------------------------

    /** The growth of one later stage, shown as one evolution level past the Creature stage's five. */
    public enum Rung {
        TRIBE("tribe", RIVALS), TOWN("town", TOWN_LEVELS), SPACE("space", PLANET_KINDS);

        public final String id;
        /** How many of its wins fill it. */
        public final int need;

        Rung(String id, int need) {
            this.id = id;
            this.need = need;
        }

        /** The evolution level it is when full. */
        public int level() { return DnaRewards.MAX_LEVEL + 1 + ordinal(); }
    }

    /** The highest evolution level there is to see: 8. {@link DnaRewards#MAX_LEVEL} stays the Creature stage's. */
    public static final int TOP_LEVEL = DnaRewards.MAX_LEVEL + Rung.values().length;

    /** How far each later stage has grown a body. */
    public record Ladder(int rivals, int towns, int planets) {
        public static final Ladder NONE = new Ladder(0, 0, 0);

        public static Ladder of(Set<String> keys) {
            return new Ladder(rivalsWon(keys), townLevels(keys), planetKinds(keys));
        }

        public int have(Rung r) {
            return switch (r) {
                case TRIBE -> rivals;
                case TOWN -> towns;
                case SPACE -> planets;
            };
        }

        /**
         * The evolution level to show: 1 to 5 from DNA, then the latest stage whose growth is full. A teammate who
         * joined a town without leading a tribe has no rivals won, so a later stage counts without the ones before.
         */
        public int level(int lifetimeDna) {
            int level = DnaRewards.level(lifetimeDna);
            if (level < DnaRewards.MAX_LEVEL) return level;
            for (Rung r : Rung.values()) if (have(r) >= r.need) level = r.level();
            return level;
        }

        /** The stage that brings the next level: the first past the level shown. Empty below level 5 and at the top. */
        public Optional<Rung> next(int lifetimeDna) {
            int level = level(lifetimeDna);
            return level < DnaRewards.MAX_LEVEL || level >= TOP_LEVEL ? Optional.empty() : Optional.of(Rung.values()[level - DnaRewards.MAX_LEVEL]);
        }

        /** How far to the next level or growth step, 0 to 1 (1 at the top). */
        public double progress(int lifetimeDna) {
            return next(lifetimeDna).map(r -> have(r) / (double) r.need).orElseGet(() -> DnaRewards.milestoneProgress(lifetimeDna));
        }
    }

    /**
     * The part a rival city's win gives: tier IV of one part line its species wears. Lines you already own the
     * highest tier of come first (the city finishes what you built), then any line with a tier IV. Empty when every
     * line it wears is already at tier IV for you, or none of its parts has tiers.
     */
    public static Optional<String> tierFour(Collection<String> speciesParts, Collection<String> unlocked, PartLookup parts) {
        List<String> lines = speciesParts.stream().map(PartTiers::baseOf).distinct()
                .filter(base -> parts.get(PartTiers.id(base, PartTiers.MAX)).isPresent())
                .filter(base -> !unlocked.contains(PartTiers.id(base, PartTiers.MAX)))
                .sorted(Comparator.comparingInt((String base) -> -ownedTier(base, unlocked)).thenComparing(Comparator.naturalOrder()))
                .toList();
        return lines.isEmpty() ? Optional.empty() : Optional.of(PartTiers.id(lines.get(0), PartTiers.MAX));
    }

    /** The best tier of a line the player owns, 0 for none. */
    static int ownedTier(String base, Collection<String> unlocked) {
        for (int t = PartTiers.MAX; t >= 1; t--) if (unlocked.contains(PartTiers.id(base, t))) return t;
        return 0;
    }
}
