package dev.primordia.core.voyage;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.ToIntFunction;

/**
 * How the two furthest drives are earned: as in Spore, a badge for charting stars puts one on sale at the empires'
 * yards, and then it is bought. Enough alliances give it for nothing, so a town of diplomats needs neither the stars nor the
 * money, and the Rift drive also comes by itself to whoever has charted a hundred stars, so nobody at odds with every
 * empire is shut out of the heart of the galaxy. Pure.
 */
public final class DriveLicences {
    private DriveLicences() {}

    static final String STARS = "star_charted", ALLIES = "alliance";

    /**
     * @param sale     the Stargazer tier that puts it on sale
     * @param price    what a yard asks, in money
     * @param allies   the Common cause tier that gives it for nothing
     * @param outright the Stargazer tier that gives it for nothing, or 0 for none
     */
    public record Licence(ShipPart drive, int sale, int price, int allies, int outright) {
        /** Whether someone whose badges stand at these tiers has it without paying. */
        public boolean given(ToIntFunction<String> tier) {
            return tier.applyAsInt(ALLIES) >= allies || outright > 0 && tier.applyAsInt(STARS) >= outright;
        }

        public boolean onSale(ToIntFunction<String> tier) {
            return tier.applyAsInt(STARS) >= sale;
        }

        /** The stars someone must chart for it to go on sale. */
        public int stars() {
            return Badges.get(STARS).orElseThrow().tiers().get(sale - 1);
        }

        private String how() {
            int allied = Badges.get(ALLIES).orElseThrow().tiers().get(allies - 1);
            return "Chart " + stars() + " stars, then buy its licence at an empire's Shipyard. "
                    + (allied == 1 ? "An ally gives it for nothing." : allied + " alliances give it for nothing.");
        }
    }

    public static final Licence RIFT = new Licence(ShipPart.RIFT_DRIVE, 2, 20_000, 2, 3), HEART = new Licence(ShipPart.HEART_DRIVE, 3, 60_000, 3, 0);
    public static final List<Licence> ALL = List.of(RIFT, HEART);

    public static Optional<Licence> of(ShipPart p) {
        return ALL.stream().filter(l -> l.drive() == p).findFirst();
    }

    /** The stars that count as Stargazer's last tier here: a galaxy with few hasn't a hundred to chart. */
    public static int lastStars(int galaxySize) {
        return Math.min(Badges.get(STARS).orElseThrow().tiers().get(2), galaxySize / 2);
    }

    /** Badge tiers as the drives read them: {@code stars} charted, against {@link #lastStars}. */
    public static ToIntFunction<String> tiers(ToIntFunction<String> tier, int stars, int lastStars) {
        return b -> b.equals(STARS) && stars >= lastStars ? 3 : tier.applyAsInt(b);
    }

    /** The finds these badge tiers give. */
    public static Set<String> given(ToIntFunction<String> tier) {
        Set<String> out = new LinkedHashSet<>();
        for (Licence l : ALL) if (l.given(tier)) out.add(l.drive().unlock);
        return out;
    }

    /** What this many alliances had given a pilot before the prices went up: one the Rift drive, three the Heart drive. They keep it. */
    public static List<String> oldGifts(int alliances) {
        return alliances >= 3 ? List.of("ring4", "ring5") : alliances >= 1 ? List.of("ring4") : List.of();
    }

    /** One line on how a find of these is earned, or empty for another. */
    public static Optional<String> how(String unlock) {
        return ALL.stream().filter(l -> l.drive().unlock.equals(unlock)).findFirst().map(Licence::how);
    }

    // ---- worlds from when the Waymarks opened the Kiln -----------------------------------------------------------

    /** What a pilot's marks from then are kept as among their finds, with the planet's id after it. */
    public static final String OLD_MARK = "oldmark:";
    /** The marks that opened the Kiln, or every one there was in a world with fewer. */
    public static final int OLD_NEED = 5;

    /** Whether a team that had these finds between them had opened the Kiln, or lit it: they have the Rift drive's licence. */
    public static boolean hadOpened(Set<String> teamFinds, String kiln, int waymarkPlanets) {
        return teamFinds.contains(OLD_MARK + kiln) || teamFinds.stream().filter(f -> f.startsWith(OLD_MARK)).count() >= Math.max(1, Math.min(OLD_NEED, waymarkPlanets));
    }
}
