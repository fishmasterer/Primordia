package dev.primordia.core.tribe;

import dev.primordia.core.faction.Side;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Tribes for hire (docs/early-peoples.md, "A tribe for hire"): the four contracts, what each pays, and what a tribe has
 * earned by them. The same data serves both ways round: whoever hires is a {@link Side}, a city or a town, and so is the
 * tribe that works, a player's or a free one.
 */
public final class Contracts {
    private Contracts() {}

    /** Members a tribe needs before a city sends its messenger. */
    public static final int MEMBERS = 8;
    /** Online days a city waits between one offer to a tribe and the next. */
    public static final int REST_DAYS = 3;
    /** Days a tribe has to finish a contract it took. */
    public static final int DAYS = 3;
    /** Credits each contract puts by for the town the tribe founds one day, and the most it holds. */
    public static final int CREDITS = 100, CREDITS_MOST = 500;
    /** The best a town can start with any civilization, and the worst. */
    public static final int STANDING_MOST = 30;
    /** Days of the tribe's own meals each contract pays. */
    public static final int MEAL_DAYS = 2;
    /** How far a city sends a messenger. */
    public static final int REACH = 2400;
    /** How far from the Totem, towards the city, a lair or a waystation is. */
    public static final int SITE_FROM = 120, SITE_TO = 220;
    /** Whoever is this near takes part. */
    public static final int NEAR = 32;
    /** Ticks of one night somebody must be there for it to count as held, of about 10,000. */
    public static final int NIGHT_TICKS = 8_000;
    /** The night, in ticks of the day. */
    public static final int DUSK = 13_000, DAWN = 23_000;
    /** The share of a cart's way that must be walked with it. */
    public static final double WALKED = 0.5;

    /** One kind of work. */
    public enum Work {
        /** Walk a cart to the next city. */
        ESCORT(5, false, false),
        /** Clear a pack of hunters off the road. */
        LAIR(5, true, false),
        /** Hold a waystation for one night. */
        WAYSTATION(5, false, false),
        /** Conquer a tribe that serves an enemy of whoever hires. It counts as the tribe's own raid. */
        RAID(10, false, true);

        /** What the hirer thinks better of the tribe for it. */
        public final int standing;
        /** Whether it pays a tool one tier up, and a veteran who joins the tribe. */
        public final boolean tool, veteran;

        Work(int standing, boolean tool, boolean veteran) {
            this.standing = standing;
            this.tool = tool;
            this.veteran = veteran;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Optional<Work> byId(String id) {
            for (Work w : values()) if (w.id().equals(id)) return Optional.of(w);
            return Optional.empty();
        }
    }

    /**
     * One tribe's contract, offered or taken. A tribe has at most one.
     *
     * @param hirer  the city or town that pays
     * @param worker the tribe
     * @param price  what it is worth in credits, so that another hirer can better it
     * @param x      where the work is. {@code y} is where a waystation was put up for it, or {@link #NO_Y}
     * @param target the tribe to raid
     * @param day    the day it was offered, and once it is taken the day it was taken
     */
    public record Hire(UUID id, Side hirer, Side worker, Work work, int price, String dim, int x, int y, int z, Optional<UUID> target, long day, boolean taken) {
        public static final int NO_Y = Integer.MIN_VALUE;

        public Hire take(long today) {
            return new Hire(id, hirer, worker, work, price, dim, x, y, z, target, today, true);
        }

        public Hire at(int newY) {
            return new Hire(id, hirer, worker, work, price, dim, x, newY, z, target, day, taken);
        }

        /** An offer stands for its day, and a contract for {@link #DAYS} more. */
        public boolean lapsed(long today) {
            return taken ? today > day + DAYS : today != day;
        }
    }

    /**
     * What one player's tribe has earned.
     *
     * @param standing what each civilization will think of the town it founds
     * @param credits  put by for that town
     * @param online   days its chief has been on
     * @param rests    the online day from which each city may offer again
     * @param last     the day of its last offer, -1 for none: one a day
     */
    public record Bank(Map<UUID, Integer> standing, int credits, long online, Map<UUID, Long> rests, long last) {
        public static final Bank NONE = new Bank(Map.of(), 0, 0, Map.of(), -1);

        public Bank {
            standing = Map.copyOf(standing);
            rests = Map.copyOf(rests);
        }

        public Bank dayOn() {
            return new Bank(standing, credits, online + 1, rests, last);
        }

        public boolean mayOffer(UUID city, long today) {
            return last != today && online >= rests.getOrDefault(city, 0L);
        }

        public Bank offered(UUID city, long today) {
            Map<UUID, Long> r = new LinkedHashMap<>(rests);
            r.put(city, online + REST_DAYS);
            return new Bank(standing, credits, online, r, today);
        }

        /** A contract was kept: its hirer thinks better of the tribe, and each of its enemies half as much worse. */
        public Bank kept(Work w, UUID hirer, List<UUID> enemies) {
            Map<UUID, Integer> s = new LinkedHashMap<>(standing);
            s.merge(hirer, w.standing, Contracts::add);
            for (UUID e : enemies) if (!e.equals(hirer)) s.merge(e, -(w.standing / 2), Contracts::add);
            return new Bank(s, Math.min(CREDITS_MOST, credits + CREDITS), online, rests, last);
        }

        /** The town was founded: what was put by is in its fund. */
        public Bank paidOut() {
            return new Bank(standing, 0, online, rests, last);
        }
    }

    private static int add(int a, int b) {
        return start(a + b);
    }

    /** What a town starts with, from all its leader and its tribe did before. */
    public static int start(int sum) {
        return Math.clamp(sum, -STANDING_MOST, STANDING_MOST);
    }

    /** Which of the works on offer a messenger brings, the same all day. */
    public static Optional<Work> pick(List<Work> open, UUID tribe, long day) {
        if (open.isEmpty()) return Optional.empty();
        return Optional.of(open.get(new java.util.Random(tribe.getLeastSignificantBits() * 31 + day * 0x9E3779B97F4A7C15L).nextInt(open.size())));
    }

    /** The {@code n}-th place to try for a lair or a waystation: on the way from the Totem to the city, a little to one side. */
    public static RivalRules.Spot site(int x, int z, int cityX, int cityZ, int n) {
        double far = Math.max(1, Math.hypot(cityX - x, cityZ - z)), a = Math.atan2(cityZ - z, cityX - x) + (n + 1) / 2 * (n % 2 == 0 ? 0.25 : -0.25);
        double d = Math.min(far / 2, SITE_FROM + (n * 37) % (SITE_TO - SITE_FROM));
        return new RivalRules.Spot(x + (int) Math.round(Math.cos(a) * d), z + (int) Math.round(Math.sin(a) * d));
    }

    /** The night a time of the world belongs to, or -1 by day. */
    public static long night(long dayTime) {
        long t = Math.floorMod(dayTime, 24_000L);
        return t >= DUSK && t < DAWN ? Math.floorDiv(dayTime, 24_000L) : -1;
    }
}
