package dev.primordia.core.civ;

import java.util.ArrayList;
import java.util.List;

/**
 * Families that move into a town's Houses by themselves, as Spore's houses bring their own people. A free place waits a
 * while first, so the players can bring creatures they befriended; what is still free then is taken by a family. The
 * places won from rival tribes have no beds of their own and always stay free for the players.
 */
public final class FamilyRules {
    private FamilyRules() {}

    /** Ticks a free place is kept for the players' own creatures: three minutes. */
    public static final int WAIT = 3 * 60 * 20;
    /** How much sooner they come to a town with its wall up, and as much again with a guard on every post. */
    public static final int SAFE = 30 * 20;
    /** Days nobody moves in after a lost raid. */
    public static final int SCARED_DAYS = 2;
    /** Ticks between two families, so a street fills over a while. */
    public static final int GAP = 20 * 20;
    /** The most citizens that arrive together. */
    public static final int FAMILY = 4;

    /**
     * Places families may take.
     *
     * @param population citizens now
     * @param cap        the most the town may have
     * @param won        how many of those are places won from rival tribes
     * @param houses     citizens its finished Houses make room for; none, no families
     * @param most       families stop at this many citizens
     */
    public static int room(int population, int cap, int won, int houses, int most) {
        return houses <= 0 ? 0 : Math.max(0, Math.min(cap - won, most) - population);
    }

    /** Whether families stay away for now: nothing to eat, or a town so unhappy that people would rather leave it. */
    public static boolean held(int food, boolean unhappy) {
        return food <= 0 || unhappy;
    }

    /** Ticks a free place waits: people move sooner to a town that keeps them safe. */
    public static int wait(boolean wall, boolean guarded) {
        return WAIT - (wall ? SAFE : 0) - (guarded ? SAFE : 0);
    }

    /** Whether families stay away because the town lost a raid. */
    public static boolean scared(long raidDay, boolean beaten, long online) {
        return !beaten && raidDay >= 0 && online - raidDay < SCARED_DAYS;
    }

    /**
     * A town's free places, each with the time a family may take it, oldest first, and when the last family came.
     */
    public record Places(List<Long> ready, long last) {
        public static final Places NONE = new Places(List.of(), Long.MIN_VALUE / 2);

        public Places {
            ready = List.copyOf(ready);
        }

        /** The same with {@code room} places free now: new ones start their wait, and one that was taken is gone. */
        public Places seen(int room, long now) {
            return seen(room, now, WAIT);
        }

        /** The same where a new place waits {@code wait} ticks. */
        public Places seen(int room, long now, int wait) {
            if (room == ready.size()) return this;
            List<Long> r = new ArrayList<>(ready);
            while (r.size() > room) r.remove(0);
            while (r.size() < room) r.add(now + wait);
            return new Places(r, last);
        }

        /** How many citizens may move in now. */
        public int due(long now) {
            if (now - last < GAP) return 0;
            return (int) Math.min(FAMILY, ready.stream().filter(at -> now >= at).count());
        }

        /** After {@code n} of them did. */
        public Places arrived(int n, long now) {
            return new Places(ready.subList(Math.min(n, ready.size()), ready.size()), now);
        }
    }
}
