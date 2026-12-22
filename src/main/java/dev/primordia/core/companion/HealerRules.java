package dev.primordia.core.companion;

/**
 * How a wild alpha, giant or apex deals with someone who heals in front of it, and with someone who won't lower their
 * guard. Pure rules; {@code neoforge.entity.HealerMark}, {@code BossBrain} and {@code neoforge.form.Shaken} apply them.
 */
public final class HealerRules {
    private HealerRules() {}

    /** This many heals in its sight within this long (10 s) mark the healer. */
    public static final int HEALS = 2, WITHIN_TICKS = 200;
    /** Healing by the same one this close together (a splash on three friends, a meal started twice) is one heal. */
    public static final int SAME_HEAL_TICKS = 30;
    /** It faces the one it marked for this long (1 s) before it comes. */
    public static final int WARNING_TICKS = 20;
    /** It forgets a mark it can't act on after this long (5 s). */
    public static final int GIVES_UP_TICKS = 100;
    /** After one mark there is no other for this long (15 s), so a pack's Healer gets to do its work. */
    public static final int AGAIN_TICKS = 300;
    /** Caught, the healer can neither heal nor be healed for this long (6 s). */
    public static final int SHAKEN_TICKS = 120;

    /** This many hits braced by one player within this long (6 s) make its next move at them a shield breaker... */
    public static final int BRACED = 2, BRACED_WITHIN_TICKS = 120;
    /** ...if it gets to make one within this long (10 s). */
    public static final int BREAKER_WAITS_TICKS = 200;
    /** Hits this close together (a fan of quills) are one braced hit. */
    public static final int SAME_HIT_TICKS = 5;

    /** Counts things that happen: enough of them within a while, those close together counting as one. */
    public static final class Counter {
        private final int enough, within, same;
        private final java.util.ArrayDeque<Long> times = new java.util.ArrayDeque<>();

        private Counter(int enough, int within, int same) {
            this.enough = enough;
            this.within = within;
            this.same = same;
        }

        /** One more, now; whether that makes enough, which starts the count again. */
        public boolean add(long now) {
            times.removeIf(t -> now - t > within);
            if (!times.isEmpty() && now - times.getLast() < same) return false;
            times.addLast(now);
            if (times.size() < enough) return false;
            times.clear();
            return true;
        }

        /** Nothing left that still counts. */
        public boolean over(long now) { return times.isEmpty() || now - times.getLast() > within; }
    }

    public static Counter heals() { return new Counter(HEALS, WITHIN_TICKS, SAME_HEAL_TICKS); }

    public static Counter braced() { return new Counter(BRACED, BRACED_WITHIN_TICKS, SAME_HIT_TICKS); }
}
