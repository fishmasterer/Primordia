package dev.primordia.core.voyage.fight;

import dev.primordia.core.civ.CitySize;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Taking an empire's star by war, as in Spore: a ship bombs its cities until each raises a white flag. Hold fire and the
 * city is the town's; keep bombing and it is destroyed. With every city taken or gone, the star changes hands, and an
 * empire that has lost enough of its stars may give up the rest, by a roll. Pure: seconds are any clock that counts them.
 *
 * <p>For many players: only a town at war with the empire can hurt a city, so a stray bomb never drags a town into one;
 * each town's bombs are counted by themselves; a flag is for the town it was raised to; and a city's strength goes by
 * the highest rank of that town there. Spore's own numbers are in data files we have not seen, so these are ours.
 */
public final class StarWar {
    private StarWar() {}

    /** Seconds without a bomb after which a city has mended, and a white flag with nobody of the town near comes down. */
    public static final int MEND_SECONDS = 60;
    /** Seconds a town holds its fire under the white flag before the city is its own. */
    public static final int HOLD_SECONDS = 10;
    /** Seconds a wall engine takes to be built again, as long as a planet's lost ship. */
    public static final int ENGINE_SECONDS = 30;
    /** In blocks: how near a corner tower a bomb falls to knock out its engine. */
    public static final double ENGINE_REACH = 9;
    /** In blocks: how near a city someone of the town must be when it is handed over. */
    public static final double NEAR = 192;

    /** Bombs a city takes before the white flag goes up: 13 to 22 for a walled city, 8 to 13 for a town. */
    public static int bombs(CitySize size, int rank) {
        return size == CitySize.CITY ? 12 + rank : 8 + rank / 2;
    }

    /** Bombs more, under the white flag, that destroy it. */
    public static int razes(CitySize size) {
        return size == CitySize.CITY ? 6 : 4;
    }

    /** How many cities an empire has on the world it lives on: one on a raw colony, two on a grown one, three at home. */
    public static int cities(boolean raw, boolean home) {
        return home ? 3 : raw ? 1 : 2;
    }

    /** How many of a bought star's cities stay: half, rounded up. The people of the others leave with their empire. */
    public static int kept(int cities) {
        return (cities + 1) / 2;
    }

    /** What a bomb came to. */
    public enum Hit { HURT, FLAG, UNDER_FLAG, DESTROYED, ANOTHERS }

    /** One city's fight. Never saved: a city left alone mends. */
    public static final class Siege {
        private final Map<String, Integer> hits = new HashMap<>();
        private final Map<Integer, Long> knocked = new HashMap<>();
        private String flag = "";
        private int over;
        private long last;

        /** The town its white flag is up for, or empty. */
        public String flag() {
            return flag;
        }

        /** How far a town has brought it, 0 to 1. */
        public double worn(String town, CitySize size, int rank) {
            return Math.min(1, hits.getOrDefault(town, 0) / (double) bombs(size, rank));
        }

        /** A bomb of a town's falls on the city. */
        public Hit bomb(String town, CitySize size, int rank, long now) {
            quiet(now);
            if (!flag.isEmpty() && !flag.equals(town)) return Hit.ANOTHERS;
            last = now;
            if (!flag.isEmpty()) return ++over >= razes(size) ? Hit.DESTROYED : Hit.UNDER_FLAG;
            if (hits.merge(town, 1, Integer::sum) < bombs(size, rank)) return Hit.HURT;
            flag = town;
            over = 0;
            return Hit.FLAG;
        }

        /** An engine on a corner is knocked out. */
        public void knock(int corner, long now) {
            knocked.put(corner, now);
        }

        /** Whether the engine on a corner stands. Under the white flag none shoots, but they stand. */
        public boolean stands(int corner, long now) {
            Long at = knocked.get(corner);
            return at == null || now - at >= ENGINE_SECONDS;
        }

        /** Whether the town it gave up to has held its fire long enough. */
        public boolean won(long now) {
            return !flag.isEmpty() && now - last >= HOLD_SECONDS;
        }

        /** As if this many seconds had gone by since the last bomb. */
        public void waited(int seconds) {
            last -= seconds;
        }

        /** Mends a city left alone. Whether there is nothing left of the fight. */
        public boolean quiet(long now) {
            knocked.values().removeIf(at -> now - at >= ENGINE_SECONDS);
            if (now - last >= MEND_SECONDS) {
                hits.clear();
                flag = "";
                over = 0;
            }
            return hits.isEmpty() && knocked.isEmpty();
        }
    }

    /** Days a star won by war pays half, and the soldiers posted at colonies there that make it pay in full at once. */
    public static final int UNREST_DAYS = 3, UNREST_SOLDIERS = 4;

    /** Dawns a star still pays half for, by the days since it was won. */
    public static int unrest(long since, int soldiers) {
        return since < 0 || since >= UNREST_DAYS || soldiers >= UNREST_SOLDIERS ? 0 : (int) (UNREST_DAYS - since);
    }

    /** What is paid at a star in unrest, of what it would be: half, and never nothing. */
    public static int half(int pay) {
        return (pay + 1) / 2;
    }

    /**
     * How likely an empire is to give up all it has left when it loses another star: never before it has lost as many in
     * this war as it still holds, then the share it has lost.
     */
    public static double givesUp(int lost, int left) {
        return left <= 0 || lost < left ? 0 : lost / (double) (lost + left);
    }

    public static boolean givesUp(int lost, int left, long seed) {
        return new Random(seed).nextDouble() < givesUp(lost, left);
    }
}
