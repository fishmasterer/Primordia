package dev.primordia.core.civ.rival;

import java.util.List;
import java.util.Optional;

/**
 * Rival cities acting on their own (research 9.5 step 3; rivals-act-design.md): a Martial city raids the weakest
 * neighbour it dislikes, a Merchant runs its own trade route, a Devout city holds festivals that pull at your held
 * cities. A city acts outward at most once every {@link #ACT_GAP} days.
 */
public final class RivalActRules {
    private RivalActRules() {}

    /** World days between a city's outward acts. */
    public static final int ACT_GAP = 3;
    /** Neighbours are this close (blocks); a Merchant's route reaches further. */
    public static final int RANGE = 256, MERCHANT_RANGE = 512;
    /** A Martial city only raids a target under this share of its strength. */
    public static final double WEAKER = 0.75;
    /** Loyalty a held city loses to its holder when raided unguarded, and to a Devout festival nearby. */
    public static final int RAIDED_HELD = -10, FESTIVAL_PULL = -3;
    /** Manned guard posts that beat off a raid on a held city. */
    public static final int GUARDS_TO_BEAT_OFF = 2;
    /** The share of a raided city's stock carried off. */
    public static final double TAKES = 0.2;

    /** Research 9.4: 2 + citizens / 4 + buildings / 3, the same for towns and cities. */
    public static int strength(int citizens, int buildings) {
        return 2 + citizens / 4 + buildings / 3;
    }

    public static boolean due(long lastAct, long today) {
        return lastAct < 0 || today - lastAct >= ACT_GAP;
    }

    /** A neighbour a Martial city might raid: a town or a city, its strength, how the raider feels, and whether it can be raided at all. */
    public record Target<T>(T who, int strength, int relation, double distance, boolean barred) {}

    /**
     * The weakest neighbour the Martial city dislikes (relation below 0) with under three quarters of its strength,
     * nearest on a tie.
     */
    public static <T> Optional<T> martialTarget(int strength, List<Target<T>> near) {
        Target<T> best = null;
        for (Target<T> t : near) {
            if (t.barred() || t.relation() >= 0 || t.distance() > RANGE || t.strength() >= strength * WEAKER) continue;
            if (best == null || t.strength() < best.strength() || (t.strength() == best.strength() && t.distance() < best.distance())) best = t;
        }
        return Optional.ofNullable(best).map(Target::who);
    }

    /** What a raid on a city carries off. */
    public static long taken(long stock) {
        return (long) Math.floor(Math.max(0, stock) * TAKES);
    }

    /** A raid on a held city is beaten off by enough manned posts there. */
    public static boolean beatenOff(int mannedPosts) {
        return mannedPosts >= GUARDS_TO_BEAT_OFF;
    }

    /** A candidate for a Merchant's route: a city, whether it is a Hermit or held by a town, and its distance. */
    public record Partner<T>(T city, boolean hermit, boolean held, double distance) {}

    /** The best-liked neighbour a Merchant trades with: the nearest free, non-Hermit city in reach. */
    public static <T> Optional<T> merchantPartner(List<Partner<T>> near) {
        Partner<T> best = null;
        for (Partner<T> p : near) {
            if (p.hermit() || p.held() || p.distance() > MERCHANT_RANGE) continue;
            if (best == null || p.distance() < best.distance()) best = p;
        }
        return Optional.ofNullable(best).map(Partner::city);
    }

    /** Wealth a day's trade gives each end of a Merchant's route. */
    public static long routeWealth(int citizens) {
        return 2 + citizens / 8;
    }

    /** A Devout festival pulls at a held city in range, unless its holder has a landmark in range of it. */
    public static int festivalPull(double distance, boolean holderLandmarkInRange) {
        return distance <= RANGE && !holderLandmarkInRange ? FESTIVAL_PULL : 0;
    }

    /** A city absorbs a free neighbour at most half its strength, within {@link #RANGE}, after announcing it this many days ahead. */
    public static final int ABSORB_DAYS = 2;
    /** Towns at this loyalty or more are told, and lose this much relation with the absorber if it goes ahead. */
    public static final int COURTING = 25, ABSORBED_COURTED = -10;

    public static boolean canAbsorb(int strength, int targetStrength, double distance) {
        return distance <= RANGE && targetStrength * 2 <= strength;
    }

    /** The nearest city that can be absorbed (marked not held, as a {@link Partner}); anything else is passed over. */
    public static <T> Optional<T> absorbTarget(List<Partner<T>> near) {
        Partner<T> best = null;
        for (Partner<T> p : near) if (!p.held() && (best == null || p.distance() < best.distance())) best = p;
        return Optional.ofNullable(best).map(Partner::city);
    }

    /** A want counts double only for the first crate of it that day (win-routes 2.1: you are racing). */
    public static boolean wantPays(long filledDay, long today) {
        return filledDay != today;
    }
}
