package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.CityShape;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.civ.rival.CitySites;
import dev.primordia.core.civ.rival.CoastRules;
import dev.primordia.core.civ.rival.DryLand;
import dev.primordia.core.civ.rival.RivalCity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where big cities stand (docs/big-cities.md, "Where they stand"): which plan a new city is laid on, and which way it is
 * turned, settled once as it is founded, by the land's noise alone. A spot with no room for any plan can still take the
 * square city that every city was before.
 */
public final class BigCities {
    private BigCities() {}

    /** Whether new cities are laid on plans. */
    private static volatile boolean on = true;

    /** Spots whose land is read for one city: each takes the noise some hundred columns. */
    public static final int LOOKS = 24;
    /** Spots looked at when a city on a plan has to move: it is one look after another over several passes otherwise. */
    static final int MOVE_LOOKS = 24;

    /** How far the plan that reaches least and the one that reaches most go from their bell stones. */
    static final int LEAST, MOST;

    static {
        int least = Integer.MAX_VALUE, most = 0;
        for (CityShape s : CityShape.values()) {
            least = Math.min(least, reach(s));
            most = Math.max(most, reach(s));
        }
        LEAST = least;
        MOST = most;
    }

    public static boolean on() {
        return on;
    }

    /** Turns them on or off for the whole server (tests). */
    public static void forTestsOn(boolean now) {
        on = now;
    }

    private static int reach(CityShape s) {
        return CityGround.on(s, 0).reach(CitySize.CITY);
    }

    /** Before the first cities of a world are placed: whether its rings are the wide ones. */
    public static void begin(MinecraftServer server) {
        RivalCityData.get(server).settleRings(on);
    }

    /** Whether a spot is far enough from everything for the smallest plan, which costs next to nothing to ask. */
    static boolean roomy(MinecraftServer server, ServerLevel level, String dim, int x, int z, UUID self, List<int[]> more) {
        return RivalCities.apart(server, dim, x, z, self, LEAST, more) && !RivalCities.waterBiome(level, x, z);
    }

    /**
     * The plan for a city at a spot that {@link #roomy} let through, or empty if none has room.
     *
     * @param more places not on record yet, as {x, z, how far they reach}
     */
    static Optional<CityGround> plan(MinecraftServer server, ServerLevel level, String dim, int x, int z, long seed, UUID self, List<int[]> more) {
        RivalCityData data = RivalCityData.get(server);
        boolean great = data.all().stream().anyMatch(c -> !c.id().equals(self) && c.ground().shape().filter(CityShape.GREAT::equals).isPresent());
        CoastRules.Land land = RivalCities.land(level);
        return CitySites.choose(land, x, z, seed, s -> (s != CityShape.GREAT || !great) && RivalCities.apart(server, dim, x, z, self, reach(s), more))
                .filter(g -> free(server, level, dim, x, z, g, self));
    }

    /** The same for a new city, with the land read by a search. */
    static Optional<CityGround> plan(MinecraftServer server, ServerLevel level, String dim, int x, int z, long seed, RingSearch search) {
        CoastRules.Land land = RivalCities.land(level);
        java.util.Set<CityShape> may = fitting(server, dim, x, z);
        return search.land.ask(List.of("plan", x, z), Optional.<CityGround>empty(), () -> CitySites.choose(land, x, z, seed, may::contains)).filter(g -> free(server, level, dim, x, z, g, null));
    }

    private static boolean free(MinecraftServer server, ServerLevel level, String dim, int x, int z, CityGround g, UUID self) {
        return RivalCities.unclaimed(server, RivalCityWorld.outline(dim, x, z, g), self) && !RivalCities.nearVillage(level, x, z, edge(g));
    }

    /** The plans that keep their distance from everything if a new city is laid on them at a spot. */
    static java.util.Set<CityShape> fitting(MinecraftServer server, String dim, int x, int z) {
        boolean great = RivalCityData.get(server).all().stream().anyMatch(c -> c.ground().shape().filter(CityShape.GREAT::equals).isPresent());
        java.util.Set<CityShape> out = java.util.EnumSet.noneOf(CityShape.class);
        for (CityShape s : CityShape.values()) if ((s != CityShape.GREAT || !great) && RivalCities.apart(server, dim, x, z, null, reach(s), List.of())) out.add(s);
        return out;
    }

    /** A vanilla village keeps as far from the edge of a city as it always has. */
    static int edge(CityGround g) {
        return RivalCities.VILLAGE_BUFFER - dev.primordia.core.civ.rival.RivalCityLayout.USUAL_HALF + g.reach(CitySize.CITY);
    }

    /**
     * A city that was founded before there were plans, or that found no room for one, and stands nowhere yet: it is asked
     * once whether its spot takes one. A city on the map never moves and never changes.
     */
    static RivalCity settle(ServerLevel level, RivalCity c) {
        MinecraftServer server = level.getServer();
        RivalCityData data = RivalCityData.get(server);
        if (!on || c.placed() || c.castle() || c.ground().planned() || data.isCharter(c.id()) || data.settled(c.id())) return c;
        data.settle(c.id());
        if (!roomy(server, level, c.dim(), c.x(), c.z(), c.id(), List.of())) return c;
        Optional<CityGround> g = plan(server, level, c.dim(), c.x(), c.z(), c.id().getMostSignificantBits(), c.id(), List.of());
        if (g.isEmpty()) return c;
        RivalCity big = c.on(g.get());
        data.put(big);
        return big;
    }

    public static RivalCity forTestsSettle(ServerLevel level, RivalCity c) {
        return settle(level, c);
    }

    /** Where a city on a plan goes when its land turned out not to take it: the nearest spot that has room for any plan. Empty if none in reach does. */
    static Optional<RivalCity> move(ServerLevel level, RivalCity c, List<int[]> failed, DryLand.Spot may) {
        MinecraftServer server = level.getServer();
        int looks = MOVE_LOOKS;
        for (int n = 1; n <= DryLand.SPOTS && looks > 0; n++) {
            int[] at = DryLand.spot(c.x(), c.z(), n);
            if (DryLand.failed(failed, at[0], at[1]) || !may.at(at[0], at[1]) || !roomy(server, level, c.dim(), at[0], at[1], c.id(), List.of())) continue;
            looks--;
            Optional<CityGround> g = plan(server, level, c.dim(), at[0], at[1], c.id().getMostSignificantBits(), c.id(), List.of());
            if (g.isPresent()) return Optional.of(c.at(at[0], RivalCity.UNPLACED, at[1]).on(g.get()));
        }
        return Optional.empty();
    }
}
