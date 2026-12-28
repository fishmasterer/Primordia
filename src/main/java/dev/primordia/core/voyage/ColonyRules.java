package dev.primordia.core.voyage;

import dev.primordia.core.civ.TownBuilding;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Colonies (plan section 7 and the anti-grind contract). An outpost is a small town on another world: the Town
 * Blueprint places the same buildings on the same plots, paid from the home town's stockpile, and kin raise them.
 * Each building means something new out there. Every dawn the colony makes lots of its planet's product and a route
 * carries them to chests by the home Launch Pad, the way a trade route's crates arrive; a ship parked at either end
 * works the route as a caravan parked at the Market does. Pure.
 */
public final class ColonyRules {
    private ColonyRules() {}

    /**
     * An outpost's plan is a village's ten lots round the square and one ring more past the inner street: 30 plots, so
     * the 20 buildings a Living planet allows leave a choice of where they go.
     */
    public static final int RINGS = 3;
    /** Colonies stand at least this far apart. */
    public static final int SPACING = 256;
    /** A teammate this close to the Outpost block is "there": colonists step out, ships refuel. */
    public static final int NEAR = 48;
    /** Ships refuel, park for the route and open the Shipyard this close to the Outpost block. */
    public static final int PAD = 10;
    /** Items in one lot. */
    public static final int LOT = 4;
    /** Lots a day with no houses, and what each finished House adds. */
    public static final int BASE_LOTS = 1, LOTS_PER_HOUSE = 1;
    /** Lots a day the route carries by itself, and what each Market adds. */
    public static final int ROUTE_LOTS = 2, MARKET_LOTS = 2;
    /** Markets that widen the route. */
    public static final int MARKETS = 3;
    /** Lots that can wait at the outpost, and with a Granary. Past it the colony rests; nothing is thrown away. */
    public static final int STORE = 8, GRANARY_STORE = 32;
    /** Kin who step out of the kit, and how many more each House brings. */
    public static final int FIRST_COLONISTS = 2, COLONISTS_PER_HOUSE = 2;
    /** Houses that bring kin. More of them make lots and feed a Works, but a colony of 20 buildings needn't be a crowd. */
    public static final int HOUSES_OF_KIN = 10;
    /** Buildings an outpost's kin raise at once. */
    public static final int PLANS = 3;
    /** Chests this close to the home Launch Pad take what the route brings. */
    public static final int HOME_CHESTS = 8;

    /** What a town building does at an outpost, or empty if it has no use there. */
    public static Optional<String> effect(TownBuilding kind) {
        return Optional.ofNullable(switch (kind) {
            case HOUSE -> "+1 lot a day, and 2 more colonists for each of the first 10";
            case MARKET -> "The route home carries 2 more lots a day, for up to 3 Markets";
            case GRANARY -> "Stores 32 lots instead of 8 while the route catches up";
            case WORKSHOP -> "The colony's Works: makes spice within 48 blocks of a spice vent, more on better land and beside a House. Opens the Shipyard here";
            case TEMPLE -> "The colony's Hall: +1 cheer for each House beside it, -1 for each Works beside it";
            case WATCHTOWER -> "The colony's Turret: shoots at raiders. One halves what a raid can take, two stop it";
            default -> null;
        });
    }

    /**
     * Pieces of a galaxy planet's own mineral among a dawn's goods, in place of as many of the first lot sent. One, whatever
     * the colony's size: six make a piece of the first captain's gear, and a seam or two gives as many at once.
     */
    public static final int MINERAL = 1;

    /** What each planet's colony sends home (plan section 5's table). Datapack planets send iron until they say. */
    private static final Map<String, List<String>> PRODUCTS = Map.of(
            "hush", List.of("minecraft:quartz", "minecraft:amethyst_shard"),
            "selke", List.of("minecraft:prismarine_shard", "minecraft:cod", "minecraft:sponge"),
            "scald", List.of("minecraft:blaze_powder", "minecraft:obsidian"),
            "brumal", List.of("minecraft:blue_ice", "minecraft:white_wool", "minecraft:leather"),
            "verdance", List.of("minecraft:glow_berries", "minecraft:green_dye", "minecraft:jungle_log"),
            "loft", List.of("minecraft:phantom_membrane", "minecraft:feather", "minecraft:gunpowder"),
            "fallow", List.of("minecraft:wheat", "minecraft:bone_meal"),
            "the_end", List.of("minecraft:chorus_fruit", "minecraft:end_stone"));

    public static List<String> products(String planetId) {
        String key = planetId.contains(":") ? planetId.substring(planetId.indexOf(':') + 1) : planetId;
        return PRODUCTS.getOrDefault(key, List.of("minecraft:raw_iron"));
    }

    /** The product a lot is made of: the planet's products take turns, by day and by lot. */
    public static String product(String planetId, long day, int lot) {
        List<String> p = products(planetId);
        return p.get((int) Math.floorMod(day + lot, (long) p.size()));
    }

    /** Pairs of finished buildings of these kinds on plots that share a side. An avenue between them keeps them apart. */
    static int beside(Outpost o, TownBuilding a, TownBuilding b) {
        int n = 0;
        for (TownBuilding.Placed p : o.buildings()) {
            if (p.kind() != a || !p.done()) continue;
            var next = p.plot().neighbours(RINGS);
            for (TownBuilding.Placed q : o.buildings()) if (q.kind() == b && q.done() && next.contains(q.plot())) n++;
        }
        return n;
    }

    /** How the colony feels: a Hall is glad of Houses beside it and hates the noise of a Works. */
    public static int cheer(Outpost o) {
        return cheer(o, 0);
    }

    /** As above, with cheer from elsewhere (the Feast stage power). */
    public static int cheer(Outpost o, int more) {
        return beside(o, TownBuilding.TEMPLE, TownBuilding.HOUSE) - beside(o, TownBuilding.TEMPLE, TownBuilding.WORKSHOP) + more;
    }

    /** Below zero cheer a colony makes half as much. */
    static int cheered(Outpost o, int more, int made) {
        return cheer(o, more) < 0 ? made / 2 : made;
    }

    /** Lots a day, on land at this level. */
    public static int made(Outpost o, TerraRules.Stage stage) {
        return made(o, stage, 0);
    }

    /** As above, with cheer from elsewhere. */
    public static int made(Outpost o, TerraRules.Stage stage, int more) {
        return Math.max(1, cheered(o, more, BASE_LOTS + LOTS_PER_HOUSE * o.count(TownBuilding.HOUSE) + stage.lots));
    }

    /** The same with water standing in its streets or not ({@link WaterRules#floods}). */
    public static int made(Outpost o, TerraRules.Stage stage, boolean flooded) {
        return made(o, stage, flooded, 0);
    }

    /** As above, with cheer from elsewhere. */
    public static int made(Outpost o, TerraRules.Stage stage, boolean flooded, int more) {
        return flooded ? Math.max(1, WaterRules.flooded(made(o, stage, more))) : made(o, stage, more);
    }

    /** Works close enough to a vent to make spice. */
    public static int fedWorks(Outpost o, List<int[]> vents) {
        int n = 0;
        for (TownBuilding.Placed p : o.buildings()) if (p.kind() == TownBuilding.WORKSHOP && p.done() && fed(o, p, vents)) n++;
        return n;
    }

    private static boolean fed(Outpost o, TownBuilding.Placed p, List<int[]> vents) {
        int half = dev.primordia.core.civ.CityPlan.PLOT / 2;
        return Vents.reaches(vents, o.x() + p.plot().minX() + half, o.z() + p.plot().minZ() + half);
    }

    /**
     * Spice a dawn: what the kin gather, and what each Works by a vent makes: 1, and 1 more for each level of the
     * planet and for each House beside it.
     */
    public static int spice(Outpost o, Optional<Spice> spice, TerraRules.Stage stage, List<int[]> vents, boolean flooded) {
        return spice(o, spice, stage, vents, flooded, 0);
    }

    /** As above, with cheer from elsewhere. */
    public static int spice(Outpost o, Optional<Spice> spice, TerraRules.Stage stage, List<int[]> vents, boolean flooded, int more) {
        int out = SpiceRules.gathers(spice, stage);
        if (out == 0) return 0;
        for (TownBuilding.Placed p : o.buildings()) {
            if (p.kind() != TownBuilding.WORKSHOP || !p.done() || !fed(o, p, vents)) continue;
            out += 1 + stage.ordinal();
            var next = p.plot().neighbours(RINGS);
            for (TownBuilding.Placed q : o.buildings()) if (q.kind() == TownBuilding.HOUSE && q.done() && next.contains(q.plot())) out++;
        }
        return flooded ? WaterRules.flooded(cheered(o, more, out)) : cheered(o, more, out);
    }

    /** The most of its spice again that a colony gains by its governor. */
    public static final double GOVERNOR_MOST = 0.5;

    /** The spice of a dawn with a governor whose skill adds this share: at least 1 for one who adds anything, as a young colony makes too little for a share of it to show. */
    public static int governed(int made, double share) {
        return made <= 0 || share <= 0 ? made : made + Math.max(1, (int) (made * Math.min(GOVERNOR_MOST, share) + 1e-9));
    }

    /** Spice the colony's store holds. */
    public static int spiceRoom(Outpost o) {
        return SpiceRules.STORE * (1 + o.count(TownBuilding.WORKSHOP));
    }

    public static int store(Outpost o) {
        return o.has(TownBuilding.GRANARY) ? GRANARY_STORE : STORE;
    }

    public static int colonists(Outpost o) {
        return colonists(o, 0);
    }

    /** The same with camps of the planet's people Friendly with the town: each one a free House's worth of hands. */
    public static int colonists(Outpost o, int friendCamps) {
        return FIRST_COLONISTS + COLONISTS_PER_HOUSE * (Math.min(HOUSES_OF_KIN, o.count(TownBuilding.HOUSE)) + Math.max(0, friendCamps));
    }

    /** Lots the route can carry in a day: its own, its Markets', and a parked ship's ({@link ShipRules#routeLots}). */
    public static int carries(Outpost o, int shipLots) {
        return ROUTE_LOTS + MARKET_LOTS * Math.min(MARKETS, o.count(TownBuilding.MARKET)) + Math.max(0, shipLots);
    }

    /** One dawn: what was made (up to the store's room), what the route takes, and what waits after. */
    public record Day(int made, int sent, int waiting) {}

    /**
     * @param stage    the planet's level
     * @param awake    whether the planet can hold this colony now; asleep, it makes nothing, but the route still runs
     * @param flooded  whether the sea has it, which costs it a quarter
     * @param days     dawns since the outpost last worked (it was unloaded, or the server was off): each one makes
     *                 lots, so being away costs nothing, but the route only runs today
     * @param homeRoom lots the chests at home have room for
     */
    public static Day dawn(Outpost o, TerraRules.Stage stage, boolean awake, boolean flooded, long days, int shipLots, int homeRoom) {
        return dawn(o, stage, awake, flooded, days, shipLots, homeRoom, 0);
    }

    /** As above, with cheer from elsewhere. */
    public static Day dawn(Outpost o, TerraRules.Stage stage, boolean awake, boolean flooded, long days, int shipLots, int homeRoom, int more) {
        return dawn(o, stage, awake, flooded, days, shipLots, homeRoom, more, 0);
    }

    /** As above, with {@code taken} of the route's lots already filled by a cargo link ({@link CargoLink}). */
    public static Day dawn(Outpost o, TerraRules.Stage stage, boolean awake, boolean flooded, long days, int shipLots, int homeRoom, int more, int taken) {
        long want = awake ? Math.max(0, days) * made(o, stage, flooded, more) : 0;
        int made = (int) Math.min(want, Math.max(0, store(o) - o.waiting()));
        int have = o.waiting() + made;
        int sent = Math.max(0, Math.min(have, Math.min(carries(o, shipLots) - taken, homeRoom)));
        return new Day(made, sent, have - sent);
    }

    /** Why an outpost can't be founded here, checked in this order. */
    public enum Refusal { NO_TOWN, NO_TOOLS, NOT_A_PLANET, FULL, TOO_CLOSE, PEOPLE }

    /**
     * @param inTown    the player belongs to a town
     * @param tools     they have Voyage's tools (their own Civilization is done)
     * @param planet    they stand on a planet, not at home
     * @param full      the planet holds as many colonies as its level allows, counting every team's
     * @param nearestSq the squared distance to the nearest colony here, or a negative number for none
     */
    public static Optional<Refusal> refusal(boolean inTown, boolean tools, boolean planet, boolean full, double nearestSq) {
        if (!inTown) return Optional.of(Refusal.NO_TOWN);
        if (!tools) return Optional.of(Refusal.NO_TOOLS);
        if (!planet) return Optional.of(Refusal.NOT_A_PLANET);
        if (full) return Optional.of(Refusal.FULL);
        if (nearestSq >= 0 && nearestSq < (double) SPACING * SPACING) return Optional.of(Refusal.TOO_CLOSE);
        return Optional.empty();
    }

    /** Whether the planet's level leaves this colony room for another building ({@link TerraRules.Stage#buildings}). */
    public static boolean room(Outpost o, TerraRules.Stage stage) {
        return o.buildings().size() < stage.buildings;
    }

    /** Why a building can't go on an outpost's plot. */
    public enum BuildRefusal { NO_USE, NO_PLOT, TAKEN, SHORT, BLOCKED, BUSY, LEVEL }
}
