package dev.primordia.core.civ.war;

import java.util.List;
import java.util.Optional;

/**
 * Rival cities raiding your town (civilization-stage-research.md 9.4 and 9.5; win-routes 5.3): a siege turned
 * around. A raid comes at dusk every 3 to 5 online days, never before day 3, with a messenger a day ahead (two with a
 * Watchtower). Its raiders go for your square; if they hold it, they carry off a fifth of the stockpile. Blocks are
 * never broken.
 */
public final class TownRaidRules {
    private TownRaidRules() {}

    /** No raid before this online day; then one every 3 to 5 online days. */
    public static final int FIRST_DAY = 3, MIN_GAP = 3, MAX_GAP = 5;
    /** The first raids are weaker, while the town finds its feet (9.4: x0.7 for the first 5 online days). */
    public static final int EARLY_DAYS = 5;
    public static final double EARLY = 0.7;
    /** After a lost raid the next ones are weaker, recovering a tenth a day (RimWorld's adaptation). */
    public static final double BEATEN = 0.8, RECOVERY = 0.1;
    /** Raiders a raid brings at least and at most. */
    public static final int MIN_RAIDERS = 2, MAX_RAIDERS = 10;
    /** Against a big town, one more for every so much strength past {@link #MAX_RAIDERS}, up to this many in all. */
    public static final int STRENGTH_EACH = 5, MOST_RAIDERS = 18;
    /** Ticks raiders must hold your square with no defender in it. */
    public static final int HOLD = 2 * 60 * 20;
    /** The share of the stockpile a lost raid takes. */
    public static final double TAKES = 0.2;
    /** Raiders come from this far from your Hall, from the raider's side. */
    public static final int SPAWN_MIN = 40, SPAWN_MAX = 56;
    /** If that ground isn't loaded, they come from as far out as is, but no nearer than this. */
    public static final int SPAWN_NEAREST = 16;
    /** A member must be this near the Hall for the raid to come in person; otherwise it is settled by numbers at dawn. */
    public static final int PRESENT = 96;
    /** Raiders fight a defender this close; otherwise they make for the square. */
    public static final int AGGRO = 12;

    /** Research 9.4: 2 + citizens / 4 + buildings / 3, x0.7 early, x the town's adaptation. */
    public static double strength(int citizens, int buildings, long onlineDay, double adaptation) {
        double s = 2 + citizens / 4.0 + buildings / 3.0;
        if (onlineDay <= EARLY_DAYS) s *= EARLY;
        return s * Math.max(BEATEN, Math.min(1, adaptation));
    }

    public static int raiders(double strength) {
        if (strength > MAX_RAIDERS) return (int) Math.min(MOST_RAIDERS, MAX_RAIDERS + (strength - MAX_RAIDERS) / STRENGTH_EACH);
        return (int) Math.max(MIN_RAIDERS, Math.round(strength));
    }

    /** The online day of the next raid after one on {@code day}; {@code roll} in [0, 1). */
    public static long next(long day, double roll) {
        return day + MIN_GAP + (long) Math.floor(Math.max(0, Math.min(0.999, roll)) * (MAX_GAP - MIN_GAP + 1));
    }

    /** Online days ahead a raid is announced: a day, and the dusks earlier the town's Watchtowers see it (TownEffects). */
    public static int warning(int earlier) {
        return 1 + earlier;
    }

    /** Adaptation recovers a tenth a day toward 1. */
    public static double recover(double adaptation, long days) {
        return Math.min(1, adaptation + RECOVERY * Math.max(0, days));
    }

    /** A candidate raider: a city, its relation with the town, its distance, and whether it can't raid at all. */
    public record Candidate<T>(T city, int relation, double distance, boolean barred) {}

    /**
     * Who raids: the city that likes the town least, if it dislikes it at all (relation below 0). A city the town
     * holds, or with a treaty-level relation, never raids (barred). Ties go to the nearest.
     */
    public static <T> Optional<T> raider(List<Candidate<T>> cities) {
        Candidate<T> best = null;
        for (Candidate<T> c : cities) {
            if (c.barred() || c.relation() >= 0) continue;
            if (best == null || c.relation() < best.relation() || (c.relation() == best.relation() && c.distance() < best.distance())) best = c;
        }
        return Optional.ofNullable(best).map(Candidate::city);
    }

    /** The most money a lost raid carries off from the town's fund. */
    public static final int MOST_MONEY = 1000;

    /** What a lost raid carries off of the town's money. */
    public static long takenMoney(long money) {
        return Math.min(taken(money), dev.primordia.core.civ.CivTuning.money(MOST_MONEY));
    }

    /** What a lost raid carries off. */
    public static long taken(long stock) {
        return (long) Math.floor(Math.max(0, stock) * TAKES);
    }

    /** What is left of a loss in a town this safe ({@link dev.primordia.core.civ.sheet.Security#losses}). */
    public static long kept(long loss, double security) {
        return (long) Math.floor(Math.max(0, loss) * dev.primordia.core.civ.sheet.Security.losses(security));
    }

    /** One tick of the square: fills while a raider stands in it and no defender does; drains otherwise. */
    public static double meterTick(double meter, boolean raiderIn, boolean defenderIn, int ticks) {
        double rate = (double) ticks / HOLD;
        if (raiderIn && !defenderIn) return Math.min(1, meter + rate);
        if (raiderIn) return meter;
        return Math.max(0, meter - rate);
    }
}
