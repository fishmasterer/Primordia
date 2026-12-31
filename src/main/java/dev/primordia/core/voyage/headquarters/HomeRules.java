package dev.primordia.core.voyage.headquarters;

import dev.primordia.core.faction.Stance;
import dev.primordia.core.voyage.StarBars;

import java.util.Locale;
import java.util.Optional;

/**
 * Winning an empire at its headquarters. Its home star has the three bars of any star ({@link StarBars}), and the door of
 * each is that the town has won one of its stars that way before. Trade ends in a Partnership and Influence in a Union: the
 * empire lives on, so any number of towns can have either. Force ends it. However it is won, its home counts as one star. Pure.
 */
public final class HomeRules {
    private HomeRules() {}

    /** What a taken headquarters' Yard asks of the town that has it, for something with this price elsewhere. */
    public static int yard(int price) {
        return (price + 1) / 2;
    }

    /** What a town and an empire became at the empire's headquarters, without a fight. */
    public enum Bond {
        PARTNERSHIP(CommissionRules.Bar.TRADE), UNION(CommissionRules.Bar.INFLUENCE);

        /** The bar that has to be full for it. */
        public final CommissionRules.Bar bar;

        Bond(CommissionRules.Bar bar) {
            this.bar = bar;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Bond> byId(String id) {
            for (Bond b : values()) if (b.id().equals(id)) return Optional.of(b);
            return Optional.empty();
        }
    }

    /** What a Partnership is signed for. */
    public static final int PRICE = 80_000;
    /** Standing a Partnership needs: a pact's. */
    public static final int STANDING = dev.primordia.core.voyage.EmpireRules.PACT_MIN;
    /** What a day as allies adds to the home's Influence, and a call for help answered. An ordinary star's bar gains more. */
    public static final int ALLIED_DAY = 4, STOOD_WITH = 10;
    /** The spice a partner's Exchange sends each dawn. */
    public static final int SHARE = 16;
    /** Ships a Union lends each pilot. */
    public static final int SHIPS = 2;

    /** What so many lots sold at the Exchange add to the home's Trade: what they add to a pact's bar. */
    public static int lots(int lots, boolean craved, int standing, int stars) {
        return (int) Math.round(lots * StarBars.lot(craved, standing, stars));
    }

    /** What a town still lacks for a bond, or empty. {@code before}: it has won one of their stars this way. */
    public static Optional<String> lacks(Bond bond, boolean before, int bar, int standing, Stance stance) {
        if (stance == Stance.WAR) return Optional.of("war");
        if (!before) return Optional.of("door");
        if (bar < StarBars.FULL) return Optional.of("bar");
        if (bond == Bond.UNION ? stance != Stance.ALLIED : standing < STANDING) return Optional.of("standing");
        return Optional.empty();
    }
}
