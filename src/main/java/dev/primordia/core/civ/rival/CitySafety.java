package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.sheet.Security;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * How safe a rival city is, held or not, 0 to 100 (docs/city-safety.md): its guards make most of it, and what happens on the roads
 * round it, to its tribes and at its gates moves it. A quiet city with guards enough stands at {@link #QUIET}, where nothing changes
 * for it; below that its people grow uneasy, it earns less, and in the end nobody moves in. Pure.
 */
public final class CitySafety {
    private CitySafety() {}

    /** With nobody on guard, and what guards enough for its people add; more than it fills by itself adds a little more. */
    public static final double BARE = 40, GUARDS = 20, STRONG = 10;
    public static final double QUIET = BARE + GUARDS;
    /** What one robbery takes, what robbers beaten give back, and the most of either that is remembered: robbers alone, their hideout with them, never bring a guarded city under {@link #UNSAFE}. */
    public static final double ROBBED = 8, BEATEN = 5, HIDEOUT = 10, ROBBED_MOST = 20, BEATEN_MOST = 20;
    /** What is left of either after another day. */
    public static final double KEEPS = 7 / 8.0;
    /** Less than this is forgotten. */
    static final double FORGOTTEN = 0.5;
    /** The most its raided tribes take together: alone they never bring a guarded city under {@link #LAWLESS}. */
    public static final double TRIBES_MOST = 30;
    /** While an enemy lies before its gates. */
    public static final double SIEGE = 15;
    /** A robbery troubles the nearest city, if it is this near. */
    public static final int REACH = 1000;

    /** Below the first its people are uneasy and it earns less, from the second on it does well. */
    public static final double UNEASY = 50, SAFE = 75;
    /** Below these a city that somebody holds loses 1 and 2 loyalty a day. */
    public static final double UNSAFE = 40, LAWLESS = 25;
    /** Below this nobody moves in. */
    public static final double SHUNNED = 30;
    /** The mood it costs at 0, and what a safe city gives. */
    public static final int FEAR = 10, CALM = 3;
    /** The share of its income it loses at 0, and what a safe city gains. */
    public static final double LOSES = 0.1, GAINS = 0.05;

    /** What the roads round one city did to it, as it was on a day: both fade ({@link #KEEPS}). */
    public record Roads(double robbed, double beaten, long day) {
        public static final Roads NONE = new Roads(0, 0, 0);

        public Roads on(long today) {
            if (today <= day) return this;
            double keeps = Math.pow(KEEPS, today - day);
            return new Roads(faded(robbed * keeps), faded(beaten * keeps), today);
        }

        private static double faded(double v) {
            return v < FORGOTTEN ? 0 : v;
        }

        public Roads robbedOn(long today) {
            Roads r = on(today);
            return new Roads(Math.min(ROBBED_MOST, r.robbed + ROBBED), r.beaten, Math.max(day, today));
        }

        public Roads beatenOn(long today) {
            return better(today, BEATEN);
        }

        /** The hideout by one of its roads is gone. */
        public Roads clearedOn(long today) {
            return better(today, HIDEOUT);
        }

        private Roads better(long today, double by) {
            Roads r = on(today);
            return new Roads(r.robbed, Math.min(BEATEN_MOST, r.beaten + by), Math.max(day, today));
        }

        public boolean quiet() {
            return robbed == 0 && beaten == 0;
        }
    }

    /** What the roads did to each city; one that isn't here has quiet ones. */
    public record State(Map<UUID, Roads> roads) {
        public static final State NONE = new State(Map.of());

        public State {
            roads = Map.copyOf(roads);
        }

        public Roads of(UUID city, long today) {
            return roads.getOrDefault(city, Roads.NONE).on(today);
        }

        /** With one city's roads as they are now, and without those that are quiet again. */
        public State with(UUID city, Roads now) {
            Map<UUID, Roads> all = new HashMap<>(roads);
            all.put(city, now);
            all.values().removeIf(r -> r.on(now.day()).quiet());
            return new State(all);
        }

        public State without(UUID city) {
            Map<UUID, Roads> all = new HashMap<>(roads);
            all.remove(city);
            return new State(all);
        }
    }

    /**
     * What makes it, line by line; {@link #sum()} is the number.
     *
     * @param guards  what its guards make of it, with nobody else's doing
     * @param robbed  0 or less: robberies near it, and a hideout by one of its roads
     * @param beaten  0 or more: robbers beaten near it
     * @param tribes  0 or less: its tribes that were raided and haven't mended
     * @param siege   0 or less: an enemy before its gates
     * @param market  0 or less: too little food at its market
     */
    public record Parts(double guards, double robbed, double beaten, double tribes, double siege, double market) {
        public double sum() {
            return Math.max(0, Math.min(100, guards + robbed + beaten + tribes + siege + market));
        }
    }

    /**
     * @param guards  those at home who can fight
     * @param resting the garrison it fills by itself
     * @param most    the most it has room for
     * @param raided  what its raided tribes take ({@link VillageRules#unsafe})
     * @param troubles what is wrong there and nobody deals with, as it will be {@code later} days from now. It counts inside what its cause
     *                 may take at most, so that it is never a second price for the same thing; only an empty market has no other cause here
     */
    public static Parts parts(int guards, int resting, int most, int citizens, Roads roads, int raided, boolean besieged, CityTroubles.City troubles, int later) {
        double enough = Security.target(guards, 0, citizens) / 100;
        double more = most <= resting ? 0 : Math.max(0, Math.min(1, (double) (guards - resting) / (most - resting)));
        double guarded = Math.max(0, GUARDS * enough - troubles.drag(CityTroubles.Kind.GUARDS, later)) + (enough < 1 ? 0 : STRONG * more);
        return new Parts(BARE + guarded, -Math.min(ROBBED_MOST, roads.robbed() + troubles.drag(CityTroubles.Kind.ROBBERS, later)), roads.beaten(),
                -Math.min(TRIBES_MOST, raided + troubles.drag(CityTroubles.Kind.RAID, later)), besieged ? -SIEGE : 0, -troubles.drag(CityTroubles.Kind.HUNGER, later));
    }

    // ---- what it does -----------------------------------------------------------------------------------------------

    /** What it does to its people's mood. */
    public static int mood(double safety) {
        return safety >= SAFE ? CALM : safety >= UNEASY ? 0 : -(int) Math.round(FEAR * (UNEASY - safety) / UNEASY);
    }

    /** What its income is multiplied by. */
    public static double income(double safety) {
        return safety >= SAFE ? 1 + GAINS : safety >= UNEASY ? 1 : 1 - LOSES * (UNEASY - Math.max(0, safety)) / UNEASY;
    }

    /** What it does to the loyalty of a city somebody holds, a day. */
    public static int loyalty(double safety) {
        return safety < LAWLESS ? -2 : safety < UNSAFE ? -1 : 0;
    }

    /** The same for a city held so for so many days: one that was taken by force is spared while its new town finds guards for it. */
    public static int loyalty(double safety, HeldKind kind, long daysHeld) {
        return kind == HeldKind.OCCUPIED && daysHeld < RivalCityRules.UNREST_DAYS ? 0 : loyalty(safety);
    }

    /** Whether anybody would move there. */
    public static boolean welcomes(double safety) {
        return safety >= SHUNNED;
    }

    /** The same on the scale of a player's town, where guards enough are 100 ({@link Security}): what those who trade with it weigh. */
    public static double asTown(double safety) {
        return Math.max(0, Math.min(100, safety + 100 - QUIET));
    }

    /** How it is put into words. */
    public static String band(double safety) {
        return safety >= SAFE ? "safe" : safety >= UNEASY ? "calm" : safety >= UNSAFE ? "uneasy" : safety >= LAWLESS ? "unsafe" : "lawless";
    }
}
