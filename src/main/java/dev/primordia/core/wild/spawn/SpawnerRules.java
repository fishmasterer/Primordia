package dev.primordia.core.wild.spawn;

import dev.primordia.core.galaxy.PlanetCharacter;

import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * The numbers behind Primordia's own wild spawner: where a pass looks, how many herds an area holds, and when a
 * creature the spawner made is removed. Pure rules, so the plain tests can check them.
 */
public final class SpawnerRules {
    private SpawnerRules() {}

    /** A pass looks for a column this far from the player. Vanilla uses 24 to 128; Cobblemon 16 to 64. */
    public static final int MIN_DISTANCE = 24, MAX_DISTANCE = 64;
    /** The cap's radius as players read it; herds are counted out to {@link #FAR}, until they are actually gone. */
    public static final int CAP_RADIUS = 64;
    /** A pass looks for spawn points no more than this far above or below the player. */
    public static final int VERTICAL_BAND = 48;
    /** No new herd closer than this to another player or an existing herd. */
    public static final int SPACING = 24;

    /** Despawn rule 1: nobody within {@link #FAR} blocks for {@link #FAR_TICKS}. */
    public static final int FAR = 96, FAR_TICKS = 30 * 20;
    /** Despawn rule 2: older than a day and nobody within {@link #NEAR} blocks. */
    public static final int NEAR = 48;
    public static final long DAY_TICKS = 24000;
    /** No herd spawns on settled ground or this close to it, as its members stand a few blocks apart. */
    public static final int TOWN_MARGIN = 8;
    /** Time enough to walk across a city's corner. After it, a wild creature still there goes once no player is within {@link #TOWN_NEAR} or sees it. */
    public static final int TOWN_TICKS = 60 * 20, TOWN_CHECK = 40, TOWN_NEAR = 16;
    /** A wild creature someone fed, groomed or impressed is kept this long after the last time. */
    public static final long REMEMBER_TICKS = 3 * DAY_TICKS;

    /**
     * The cap settings. Land, water, air and cave herds are counted apart, so oceans fill without
     * emptying the coast, and herds up on the grass leave room for those in the caves below.
     *
     * @param hardLimit spawner-made creatures near one player, a safety net for big herds
     * @param density   the server's wildDensity, scaling everything (0 turns the spawner off)
     */
    public record Config(int land, int water, int air, int cave, int hardLimit, double density) {
        public static final Config DEFAULT = new Config(4, 2, 1, 2, 24, 1.0);

        /**
         * These settings on a generated planet, by how much lives there and how: fewer herds on a poor one, more on a
         * rich one, one herd of a swarm. The creatures in an area stay as many at most, whatever the planet.
         */
        public Config on(PlanetCharacter.Grade grade, PlanetCharacter.Ecology ecology) {
            return switch (ecology) {
                case SWARM -> new Config(1, water, air, cave, hardLimit, density);
                case SEA -> new Config(0, 5, air, cave, hardLimit, density);
                default -> switch (grade) {
                    case POOR -> new Config(2, 1, air, cave, hardLimit / 2, density);
                    case FAIR -> this;
                    case RICH -> new Config(7, 3, air, cave, hardLimit, density);
                };
            };
        }

        /** The most herds go to the layer the player is in, and the others get few each. */
        public Config in(Niche.Context layer) {
            int most = Math.max(land, Math.max(water, cave)), few = Math.min(land, Math.min(water, cave));
            Niche.Context at = group(layer);
            return new Config(at == Niche.Context.WATER || at == Niche.Context.CAVE ? few : most, at == Niche.Context.WATER ? most : few, air,
                    at == Niche.Context.CAVE ? most : few, hardLimit, density);
        }

        public Config withDensity(double d) { return new Config(land, water, air, cave, hardLimit, d); }
    }

    /** All of a generated planet's wild creatures, as a multiple of what one area holds, however many teams are there. */
    public static final double PLANET_LIMIT = 1.5;

    /** How many more wild creatures a generated planet has room for, given all that are there and those in this area. */
    public static int planetRoom(int onPlanet, int inArea, Config area, Config usual) {
        long planet = Math.round(usual.hardLimit() * PLANET_LIMIT * usual.density()), here = Math.round(area.hardLimit() * area.density());
        return (int) Math.max(0, Math.min(planet - onPlanet, here - inArea));
    }

    /** Which count a context falls under: surface schools count as water herds. */
    public static Niche.Context group(Niche.Context c) {
        return c == Niche.Context.SURFACE ? Niche.Context.WATER : c;
    }

    /** How many herds of a context an area holds, given the habitat's density. */
    public static int cap(Niche.Context context, double habitatDensity, Config c) {
        double base = switch (group(context)) {
            case LAND -> c.land() * habitatDensity;
            case WATER -> c.water();
            case AIR -> c.air();
            case CAVE -> c.cave();
            default -> 0;
        };
        return (int) Math.round(base * c.density());
    }

    /** Whether one more herd of this context fits, given the herds already counted (by group) and spawner creatures near. */
    public static boolean hasRoom(Niche.Context context, Map<Niche.Context, Integer> herds, int creatures,
                                  double habitatDensity, Config c) {
        if (c.density() <= 0 || creatures >= Math.round(c.hardLimit() * c.density())) return false;
        return herds.getOrDefault(group(context), 0) < cap(context, habitatDensity, c);
    }

    /** A column offset (dx, dz) in the ring around the player, spread evenly over the ring's area. */
    public static int[] column(RandomGenerator r) {
        double a = r.nextDouble() * Math.PI * 2;
        double min2 = (double) MIN_DISTANCE * MIN_DISTANCE, max2 = (double) MAX_DISTANCE * MAX_DISTANCE;
        double d = Math.sqrt(min2 + r.nextDouble() * (max2 - min2));
        return new int[]{(int) Math.round(Math.cos(a) * d), (int) Math.round(Math.sin(a) * d)};
    }

    /**
     * Whether a spawner-made creature is removed now, if nothing keeps it (owned, nest, giant, fighting and so on;
     * the game layer checks those).
     *
     * @param age         ticks since it spawned
     * @param farTicks    ticks in a row with no player within {@link #FAR}
     * @param nearestSq   squared distance to the nearest player, or infinity if none
     */
    public static boolean despawn(long age, int farTicks, double nearestSq) {
        if (farTicks >= FAR_TICKS) return true;
        return age > DAY_TICKS && nearestSq > (double) NEAR * NEAR;
    }

    /** Whether a wild creature has been in a city or camp for longer than passing through takes. */
    public static boolean overstayed(int townTicks) {
        return townTicks >= TOWN_TICKS;
    }

    /** Whether a creature someone interacted with at {@code rememberedUntil} is still kept at {@code now}. */
    public static boolean remembered(long rememberedUntil, long now) {
        return now < rememberedUntil;
    }
}
