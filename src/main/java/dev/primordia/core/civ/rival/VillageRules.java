package dev.primordia.core.civ.rival;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * The tribes that belong to a city, as Bannerlord's villages belong to a town (docs/villages.md): how many, where, what they give and
 * how they grow. A city eats what its own land gives and what they bring, so a city whose tribes give nothing goes hungry. Pure.
 */
public final class VillageRules {
    private VillageRules() {}

    /** A tribe that belongs to a city: the good it makes, the last day it sent its cart, the day it was last raided (-1 never), and whether its last cart was taken on the way. */
    public record Village(UUID tribe, UUID city, String good, long carted, long raided, boolean lost) {
        public Village(UUID tribe, UUID city, String good, long carted, long raided) {
            this(tribe, city, good, carted, raided, false);
        }

        public Village cartedOn(long day) {
            return new Village(tribe, city, good, day, raided, lost);
        }

        public Village raidedOn(long day) {
            return new Village(tribe, city, good, carted, day, lost);
        }

        /** Its cart was taken on the way, or one came in again. */
        public Village withLost(boolean lost) {
            return new Village(tribe, city, good, carted, raided, lost);
        }

        /** Days until it has mended from its last raid: 0 when it has. */
        public int mends(long day) {
            return raided < 0 || day < raided ? 0 : (int) Math.max(0, raided + MENDS - day);
        }
    }

    /**
     * Every tribe that belongs to a city, and how many tribes were looked for round each city when it was its turn. Where the land had
     * no room for one, the city's own fields make up for it, so a world that was explored before there were any plays as it did.
     */
    public record State(List<Village> villages, Map<UUID, Integer> places) {
        public static final State NONE = new State(List.of(), Map.of());

        public State {
            villages = List.copyOf(villages);
            places = Map.copyOf(places);
        }

        public Optional<Village> of(UUID tribe) {
            return villages.stream().filter(v -> v.tribe().equals(tribe)).findFirst();
        }

        public List<Village> in(UUID city) {
            return villages.stream().filter(v -> v.city().equals(city)).toList();
        }

        /** With a city's tribes found, of so many looked for. */
        public State settled(UUID city, int places, List<Village> found) {
            List<Village> all = new java.util.ArrayList<>(villages);
            all.addAll(found);
            Map<UUID, Integer> p = new java.util.HashMap<>(this.places);
            p.put(city, places);
            return new State(all, p);
        }

        public State with(Village v) {
            return new State(villages.stream().map(o -> o.tribe().equals(v.tribe()) ? v : o).toList(), places);
        }

        /** Without a city, whose tribes are on their own from now. */
        public State without(UUID city) {
            Map<UUID, Integer> p = new java.util.HashMap<>(places);
            p.remove(city);
            return new State(villages.stream().filter(v -> !v.city().equals(city)).toList(), p);
        }
    }

    // ---- where ------------------------------------------------------------------------------------------------------

    /** How many tribes belong to a city whose ring starts at this level: 2, and 3 for a city of the outer band. */
    public static int count(int ringLevel) {
        return ringLevel >= 4 ? 3 : 2;
    }

    /** How many belong to a castle. */
    public static final int CASTLE = 2;

    /** How much further out the tribes of a place stand whose ground reaches {@code half} from its middle: as far from its edge as from a city's. */
    public static int further(int half) {
        return Math.max(0, half - RivalCityLayout.USUAL_HALF);
    }

    /** How far from its city a tribe stands. */
    public static final int FROM = 120, TO = 220;
    /** The least distance to other camps, to any city, to a Town Hall or Nest, and to a player's Totem. */
    public static final int APART = 120, FROM_CITY = FROM, FROM_HALL = 256, FROM_TOTEM = 400;
    /** Spots looked at for each tribe before its place is given up. */
    public static final int TRIES = 40;

    /** The n-th spot for a city's tribe number {@code place}: they start on different sides of it. */
    public static int[] spot(long seed, int place, int places, int n, int cityX, int cityZ) {
        return spot(seed, place, places, n, cityX, cityZ, 0);
    }

    /** As above, {@code further} out ({@link #further(int)}). */
    public static int[] spot(long seed, int place, int places, int n, int cityX, int cityZ, int further) {
        Random r = new Random(seed * 31 + place * 7919L + n * 0x9E3779B97F4A7C15L);
        double a = Math.floorMod(seed, 360) * Math.PI / 180 + 2 * Math.PI * place / Math.max(1, places) + n * Math.PI * (3 - Math.sqrt(5));
        double d = further + FROM + 1 + r.nextDouble() * (TO - FROM - 2);
        return new int[]{(int) Math.round(cityX + Math.cos(a) * d), (int) Math.round(cityZ + Math.sin(a) * d)};
    }

    /** Whether a spot is nearer to its city than to any other and keeps its distance from everything given. */
    public static boolean fits(int x, int z, int cityX, int cityZ, List<int[]> cities, List<int[]> camps, List<int[]> halls, List<int[]> totems) {
        return fits(x, z, cityX, cityZ, 0, cities, camps, halls, totems);
    }

    /** As above for a place whose tribes stand {@code further} out. */
    public static boolean fits(int x, int z, int cityX, int cityZ, int further, List<int[]> cities, List<int[]> camps, List<int[]> halls, List<int[]> totems) {
        double own = Math.hypot(x - cityX, z - cityZ);
        if (own < FROM + further || own > TO + further) return false;
        for (int[] c : cities) if ((c[0] != cityX || c[1] != cityZ) && Math.hypot(c[0] - x, c[1] - z) <= own) return false;
        return clear(x, z, camps, APART) && clear(x, z, halls, FROM_HALL) && clear(x, z, totems, FROM_TOTEM);
    }

    private static boolean clear(int x, int z, List<int[]> from, int blocks) {
        for (int[] p : from) if (Math.hypot(p[0] - x, p[1] - z) < blocks) return false;
        return true;
    }

    // ---- raids ------------------------------------------------------------------------------------------------------

    /** Days a raided tribe gives nothing and can't be raided again. Bannerlord's mend in 8 to 17. */
    public static final int MENDS = 8;
    /** Days it still needs at least when somebody helps it build up again. */
    public static final int HELPED = 2;
    /** Raiders stand this near the Totem, and the raid is off once none has for so many ticks. */
    public static final int RAID_RANGE = 32, RAID_LEFT = 60 * 20;
    /** Whoever of them goes no farther than this still sees how it stands. */
    public static final int RAID_SEEN = 128;
    /** Security its city loses for each day a raided tribe has not mended. */
    public static final int UNSAFE = 2;

    /**
     * How much of a raid is done in a tick, of 1: with more men faster, but by less and less, as in Bannerlord. 7.5 minutes alone, 5 for
     * 16 and 3.5 for 64. Theirs takes most of a day or two, and our days are 20 minutes.
     */
    public static double raids(int men) {
        return men <= 0 ? 0 : (Math.sqrt(men) + 5) / (45 * 1200);
    }

    /** What a raided tribe takes off its city's security: more each day until it has mended. */
    public static int unsafe(int mends) {
        return mends <= 0 ? 0 : UNSAFE * (MENDS + 1 - Math.min(MENDS, mends));
    }

    /** Days a tribe needs to mend once somebody helped it, of so many that it would have needed: half of them. */
    public static int helped(int mends) {
        return Math.min(mends, Math.max(HELPED, (mends + 1) / 2));
    }

    // ---- its people -------------------------------------------------------------------------------------------------

    /** The most members one grows to, and the days between two that join it. From {@link #SLOWS} members on it grows half as fast. */
    public static final int MOST = 12, GROWS = 3, SLOWS = 8;
    /** Members from which a tribe is an ordinary one, and a large one. Fewer than the first are a small one. */
    public static final int USUAL = 4, LARGE = 10;
    /** What a raid leaves of a tribe at least, however often it is raided. */
    public static final int FEWEST = 2;

    /** 0 for a small tribe, 1 for an ordinary one, 2 for a large one. */
    public static int level(int size) {
        return size >= LARGE ? 2 : size >= USUAL ? 1 : 0;
    }

    /** How many are left of a tribe that was raided: two fifths of its people go for good, about what Bannerlord's villages lose. */
    public static int raided(int size) {
        return Math.min(size, Math.max(FEWEST, size - (2 * size + 4) / 5));
    }

    /** Members at the start: 4 or 5 in the first band, 5 to 7 in the second and 6 to 8 in the last. */
    public static int size(int ringLevel, long seed) {
        int roll = (int) Math.floorMod(seed >>> 9, 3L);
        return ringLevel >= 4 ? 6 + roll : ringLevel >= 2 ? 5 + roll : 4 + Math.min(1, roll);
    }

    /** Whether one more joins it today: every {@link #GROWS} days, and half as often from {@link #SLOWS} members on, each tribe on a day of its own, while nobody of it is missing. */
    public static boolean grows(int members, int size, long seed, long day) {
        return members >= size && size < MOST && Math.floorMod(day + (seed >>> 5), (long) (size < SLOWS ? GROWS : 2 * GROWS)) == 0;
    }

    /** Whether it has anything to give: its Totem stands and at least half its people are there. */
    public static boolean gives(boolean totemStands, int members, int size) {
        return totemStands && 2 * members >= size;
    }

    // ---- what it gives ----------------------------------------------------------------------------------------------

    /** What a city's own land gives of what it eats, and what its tribes bring together: a tenth over what it needs, as cities always had. */
    public static final double LAND = 0.4, TRIBES = 0.7;
    /** Days between two carts of one tribe, and the crates in each of an ordinary one's. */
    public static final int CART_DAYS = 2, CRATES = 2;

    /** The crates a tribe of this size fills a cart with. A large one sends no more goods than others: most are large in time, and prices are set for what comes in now. */
    public static int crates(int size) {
        return level(size) == 0 ? 1 : CRATES;
    }

    /** The food a tribe of this size brings, as a part of what an ordinary one does: a half, all, or half as much again. */
    public static double food(int size) {
        return (1 + level(size)) / 2.0;
    }

    /**
     * How much of what its tribes should bring reaches a city, 0 to 1. A place for a tribe that found no land counts as if it gave, and a
     * large tribe makes up for some of what another doesn't bring.
     *
     * @param places  tribes that were looked for round it, and {@code there} how many there are
     * @param giving  how many of those have something to give, each counted by the {@link #food} it brings
     */
    public static double share(int places, int there, double giving) {
        if (places <= 0) return 1;
        return Math.max(0, Math.min(1, (places - there + giving) / (double) places));
    }

    /** Food that comes in each day over what a city eats, by the {@link #share} of its tribes: 1.1 with all of them, 0.4 with none. */
    public static double fed(double share) {
        return share >= 1 ? 1.1 : LAND + TRIBES * Math.max(0, share);
    }

    /** What of a city's food its people buy at its market, as a share of what they eat. Bannerlord adds what townsfolk buy there to a town's food. */
    public static final double MARKET = 0.35;

    /** The same, with so much of the food its people buy on its market's shelves, 0 to 1 ({@link CityGoods#shelved}): an empty market takes {@link #MARKET} off. */
    public static double fed(double share, double market) {
        return Math.max(0, fed(share) - MARKET * (1 - Math.max(0, Math.min(1, market))));
    }

    /** Whether a cart is due. */
    public static boolean cartDue(long carted, long day) {
        return day - carted >= CART_DAYS || day < carted;
    }

    /** Ticks after dawn in which carts set out, each tribe's at a time of its own: they are on the road by day, and not all at once. */
    public static final int SETS_OUT = 9000;
    /** People who go with a cart. Any robbers beat them. */
    public static final int CREW = 2;
    /** A cart that isn't there after so many days has been held up beyond hope: what it brings is in the city, or back home if that is besieged. */
    public static final int CART_LATE = 1;

    /** The tick of the day a tribe's cart sets out at. */
    public static int leaves(UUID tribe) {
        return (int) Math.floorMod(tribe.getLeastSignificantBits() >>> 7, (long) SETS_OUT);
    }

    /** What a city thinks of a town that stops the cart of one of its tribes, and the days in which each more counts twice as much as the one before, up to a caravan's. */
    public static final int STOPPED = -10, STOPPED_MOST = -40, STOPPED_DAYS = 3;

    /** @param before how many the town stopped lately, each within {@link #STOPPED_DAYS} of the last */
    public static int stopped(int before) {
        return Math.max(STOPPED_MOST, STOPPED * (1 << Math.max(0, Math.min(5, before))));
    }

    /** The good a tribe makes, of what its land gives. */
    public static String good(long seed, List<String> land) {
        return land.isEmpty() ? "minecraft:wheat" : land.get((int) Math.floorMod(seed >>> 3, (long) land.size()));
    }
}
