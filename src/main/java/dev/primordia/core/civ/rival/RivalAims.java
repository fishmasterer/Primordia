package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CivDifficulty;
import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.WellspringRules;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Whom a rival city goes for and how, as Spore's nations choose: each side it could go for gets a score, the highest wins, and it
 * acts only with the stock for it. Its leaning says what it then does. Pure; the numbers are {@link AimTuning}.
 */
public final class RivalAims {
    private RivalAims() {}

    private static AimTuning t() {
        return AimTuning.now();
    }

    // ---- leanings -----------------------------------------------------------------------------------------------

    /** What a city does when it acts. */
    public enum Leaning {
        /** Raids. */
        HAWK,
        /** Sends preachers. */
        PREACHER,
        /** Opens trade routes. */
        DOVE
    }

    /** The share of all cities that a Martial city's trait, or a Devout one's, makes up. Hermits, who keep to themselves, aren't counted. */
    private static final double OWN = 0.25;

    /**
     * What a city leans to, or empty for a Hermit. Alone, it goes by its trait: with as many of each trait, a quarter raid, a quarter preach
     * and half trade, which are Spore's shares for a small nation. When others answer to it, Martial and Devout cities stay as they are, and
     * as many of the rest turn as it takes for the shares of a larger one.
     */
    public static Optional<Leaning> leaning(RivalTrait trait, UUID city, int cities) {
        if (trait == RivalTrait.HERMIT) return Optional.empty();
        if (trait == RivalTrait.MARTIAL) return Optional.of(Leaning.HAWK);
        if (trait == RivalTrait.DEVOUT) return Optional.of(Leaning.PREACHER);
        if (cities < 2) return Optional.of(Leaning.DOVE);
        double hawks = cities == 2 ? t().majorHawk() : t().largeHawk(), preachers = cities == 2 ? t().majorPreacher() : t().largePreacher();
        double rest = 1 - 2 * OWN, roll = roll(city, city, cities == 2 ? 2 : 3, 10000) / 10000.0;
        double turnHawk = Math.max(0, hawks - OWN) / rest, turnPreacher = Math.max(0, preachers - OWN) / rest;
        return Optional.of(roll < turnHawk ? Leaning.HAWK : roll < turnHawk + turnPreacher ? Leaning.PREACHER : Leaning.DOVE);
    }

    // ---- the score ----------------------------------------------------------------------------------------------

    /**
     * A side it could go for.
     *
     * @param opinion  what the city thinks of it, in steps
     * @param strength how hard it is to beat: only the stock it takes to go for it
     * @param springs  how many wellsprings the side holds
     * @param cities   how many cities the side has, a town's own among them
     * @param byLand   how many of those it can reach by land
     * @param bySea    and how many only over the sea
     * @param last     whether it went for this one last time
     */
    public record Side<T>(T who, double opinion, int strength, int springs, int cities, int byLand, int bySea, boolean last) {}

    public static double score(Side<?> s) {
        return -s.opinion() + t().perCity() * s.cities() + t().perSpring() * s.springs() + t().byLand() * s.byLand() + t().bySea() * s.bySea() + (s.last() ? t().again() : 0);
    }

    /** The stock, in goods, a city needs before it goes for a side. It isn't spent. */
    public static long needs(int strength, int cities) {
        return Math.round((strength + 1) / 2.0 * (t().stockCity() * cities + t().stockBase()) * CivTuning.now().moneyScale() / WellspringRules.MONEY_A_GOOD);
    }

    public static boolean friendly(double opinion) {
        return opinion * step() >= t().friendlyFrom();
    }

    /** The side with the highest score, of those within reach that it isn't friendly with; empty if it hasn't the stock for that one. */
    public static <T> Optional<Side<T>> choose(long stock, List<Side<T>> sides) {
        Side<T> best = null;
        for (Side<T> s : sides)
            if (s.byLand() + s.bySea() > 0 && !friendly(s.opinion()) && (best == null || score(s) > score(best))) best = s;
        return best == null || stock < needs(best.strength(), best.cities()) ? Optional.empty() : Optional.of(best);
    }

    // ---- opinion ------------------------------------------------------------------------------------------------

    private static double step() {
        return Math.max(1, CivTuning.now().bars().opinionStep());
    }

    /** What a side's size takes off every other city's opinion of it, in steps: its wellsprings count once it has a second city. */
    private static double resented(int cities, int springs) {
        return cities < 2 ? 0 : t().resent() * (cities - 1) + t().resentSpring() * springs;
    }

    /** What one rival city thinks of another's side, before its nemesis. */
    public static double ofRival(int cities, int springs) {
        return resented(cities, springs) + t().rivals();
    }

    /** What a town's size takes off every other city's relation with it: less on easy, more on hard, and never enough to make one hostile. */
    public static int resentment(int cities, int springs, CivDifficulty d) {
        double times = switch (d) {
            case EASY -> t().resentEasy();
            case NORMAL -> 1;
            case HARD -> t().resentHard();
        };
        return (int) Math.round(Math.max(t().resentMost(), resented(cities, springs) * times) * step());
    }

    /** What a city takes off its nemesis, in steps, by how it leans. */
    public static double nemesis(Leaning l) {
        return switch (l) {
            case HAWK -> t().nemesisHawk();
            case DOVE -> t().nemesisDove();
            case PREACHER -> t().nemesisPreacher();
        };
    }

    public static double steps(int relation) {
        return relation / step();
    }

    // ---- the nemesis --------------------------------------------------------------------------------------------

    /** Someone a city could set itself against. One it bears a {@code grudge} has two chances to be the one. */
    public record Foe(UUID who, boolean mutual, boolean grudge) {
        public Foe(UUID who, boolean mutual) {
            this(who, mutual, false);
        }
    }

    /** The nemesis a city chooses: 0 to 99 by chance, the better of two for a grudge, and 100 more for one that has already set itself against it. */
    public static Optional<UUID> nemesis(UUID city, List<Foe> foes, long round) {
        UUID best = null;
        int most = -1;
        for (Foe f : foes) {
            int n = roll(city, f.who(), round, 100);
            if (f.grudge()) n = Math.max(n, roll(f.who(), city, round, 100));
            if (f.mutual()) n += 100;
            if (n > most || n == most && f.who().compareTo(best) < 0) {
                best = f.who();
                most = n;
            }
        }
        return Optional.ofNullable(best);
    }

    /** A chance that is the same each time it is asked for the same two and the same round. */
    static int roll(UUID a, UUID b, long round, int sides) {
        long h = a.getMostSignificantBits() * 31 + a.getLeastSignificantBits();
        h = h * 0x9E3779B97F4A7C15L + b.getMostSignificantBits() * 31 + b.getLeastSignificantBits();
        h = h * 0x9E3779B97F4A7C15L + round;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return (int) Math.floorMod(h ^ (h >>> 31), (long) sides);
    }
}
