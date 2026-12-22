package dev.primordia.core.companion;

import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * Who a wild alpha, giant or apex goes for once blows are exchanged. Everyone on the player's side has a score: harm
 * done to it, healing, eating in front of it and getting the fallen up all add to it, and doing nothing halves it.
 * It fights the highest score once distance is counted. Pure rules; {@code neoforge.entity.BossThreat} keeps the scores.
 */
public final class ThreatRules {
    private ThreatRules() {}

    /** Threat for each point of health a blow or shot takes. */
    public static final double PER_DAMAGE = 1;
    /** This share of a pack creature's damage also counts for its owner, who can't hide behind the pack. */
    public static final double OWNER_SHARE = 0.25;
    /** Threat for each point of health given back to anyone in the fight, to the healer. */
    public static final double PER_HEALED = 2;
    /** Starting to eat or drink this close in its sight adds this share of its max health, at most this often (6 s). */
    public static final double MEAL_SHARE = 0.10, MEAL_RANGE = 12;
    public static final int MEAL_EVERY_TICKS = 120;
    /** Getting a downed ally up adds this share of its max health. */
    public static final double REVIVE_SHARE = 0.15;
    /** A fighter who does none of these for this long (10 s) has its score halved, and again each time it passes. */
    public static final int HALVES_EVERY_TICKS = 200;
    /** A score counts in full this near, and slides down to {@link #FAR_FACTOR} of it this far off. */
    public static final double NEAR = 6, FAR = 16, FAR_FACTOR = 0.5;
    /** It changes its target only for someone who beats the one it has by this factor. */
    public static final double SWITCH = 1.3;
    /** At most this many heavy or signature moves in a row at one player... */
    public static final int HEAVY_IN_A_ROW = 2;
    /** ...while another player holds at least this share of that player's score. */
    public static final double SHARES_PAIN = 0.5;
    /** On a new target it turns its head and snorts for this long before it acts (half a second). */
    public static final int SNORT_TICKS = 10;

    /** One fighter's score. Times are game ticks. */
    public static final class Score {
        private double value;
        private long halvesFrom, mealAt = Long.MIN_VALUE / 2;

        public Score(long now) { halvesFrom = now; }

        public double at(long now) {
            long times = Math.max(0, now - halvesFrom) / HALVES_EVERY_TICKS;
            return times > 60 ? 0 : value / (1L << times);
        }

        /** Something the fighter did itself: its ten seconds start again. */
        public void did(double amount, long now) {
            value = at(now) + amount;
            halvesFrom = now;
        }

        /** Something that counts for it but that it didn't do (its creature's blows): it still goes quiet on its own time. */
        public void shared(double amount, long now) {
            value = at(now) + amount;
            halvesFrom += Math.max(0, now - halvesFrom) / HALVES_EVERY_TICKS * HALVES_EVERY_TICKS;
        }

        /** Starts a meal; whether this one counts, and if so adds it. */
        public boolean meal(double bossMaxHealth, long now) {
            if (now - mealAt < MEAL_EVERY_TICKS) return false;
            mealAt = now;
            did(bossMaxHealth * MEAL_SHARE, now);
            return true;
        }
    }

    /** What a score is worth at this distance. */
    public static double distanceFactor(double distance) {
        double t = Math.max(0, Math.min(1, (distance - NEAR) / (FAR - NEAR)));
        return 1 - t * (1 - FAR_FACTOR);
    }

    /** One fighter who is up and in range. */
    public record Fighter<T>(T who, double score, double distance) {
        double weight() { return score * distanceFactor(distance); }
    }

    /**
     * Who to fight now: the highest score after distance, but only if it beats {@code current} by {@link #SWITCH}.
     * Someone it can't reach is worth nothing; if it can't reach anyone it keeps to the one it has.
     *
     * @param current whom it is fighting, or null
     * @param reaches whether it can get to a fighter; asked as rarely as possible, as it is dear to find out
     * @return null only when there are no fighters
     */
    public static <T> T pick(List<Fighter<T>> fighters, T current, Predicate<T> reaches) {
        List<Fighter<T>> order = fighters.stream().sorted(Comparator.comparingDouble((Fighter<T> f) -> -f.weight())
                .thenComparingDouble(Fighter::distance)).toList();
        if (order.isEmpty()) return null;
        Fighter<T> now = order.stream().filter(f -> f.who().equals(current)).findFirst().orElse(null);
        if (now == null) return order.stream().filter(f -> reaches.test(f.who())).findFirst().orElse(order.get(0)).who();
        // Only those who would win over the one it has are worth looking for a way to.
        for (Fighter<T> f : order) {
            if (f == now || f.weight() <= now.weight() * SWITCH) continue;
            if (reaches.test(f.who())) return f.who();
        }
        if (reaches.test(now.who())) return now.who();
        for (Fighter<T> f : order) if (f != now && reaches.test(f.who())) return f.who();
        return now.who();
    }

    /** Whether a player who just took {@code heavies} heavy moves in a row gets a break while {@code other} is about. */
    public static boolean sharesPain(int heavies, double score, double other) {
        return heavies >= HEAVY_IN_A_ROW && other > 0 && other >= score * SHARES_PAIN;
    }
}
