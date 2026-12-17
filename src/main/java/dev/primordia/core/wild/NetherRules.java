package dev.primordia.core.wild;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Rules for the Nether as Primordia's optional hard frontier (Nether integration design, step 1). The Nether never
 * punishes a visitor: any body can go there, and heat-adapted parts make fire, lava and soul sand work for you.
 * Pure rules, so the core tests can check them.
 */
public final class NetherRules {
    private NetherRules() {}

    /** Vanilla Nether biome → its climate (coat and body plans). */
    private static final Map<String, Climate> BIOMES = Map.of(
            "minecraft:nether_wastes", Climate.NETHER_WASTES,
            "minecraft:crimson_forest", Climate.CRIMSON,
            "minecraft:warped_forest", Climate.WARPED,
            "minecraft:soul_sand_valley", Climate.SOUL_SAND,
            "minecraft:basalt_deltas", Climate.BASALT);

    /** The Nether climate of a biome id, if it is one of the five vanilla Nether biomes. */
    public static Optional<Climate> climateOf(String biomeId) {
        return Optional.ofNullable(BIOMES.get(biomeId));
    }

    /** Cinder Hide: fire and lava damage is multiplied by this. */
    public static final double HEATPROOF_DAMAGE = 0.5;
    /** Hollow Bones: fall damage is multiplied by this. */
    public static final double HOLLOW_BONES_FALL = 0.5;
    /** Soul sand slows to 40%; Hollow Bones adds this much speed back (x2.5 total) while standing on it. */
    public static final double SOUL_SAND_SPEED_BONUS = 1 / 0.4 - 1;
    /** Warp Gland: how far Blink carries you, stopping short of the first solid block. */
    public static final double BLINK_RANGE = 6;
    /** Pack members this close to you go through a portal with you. */
    public static final double PACK_PORTAL_RANGE = 16;

    /** Nether plants every body may eat (item ids). */
    public static final Set<String> PLANT_FOODS = Set.of("minecraft:crimson_fungus", "minecraft:warped_fungus",
            "minecraft:crimson_roots", "minecraft:warped_roots", "minecraft:nether_wart");
    /** A Nether plant without a Fungal Maw: a small plant meal, so a herbivore never starves in the Nether. */
    public static final int PLANT_NUTRITION = 1;
    public static final float PLANT_SATURATION = 0.1f;
    /** A Nether plant with a Fungal Maw: a full meal (as much as bread). */
    public static final int MAW_NUTRITION = 5;
    public static final float MAW_SATURATION = 0.6f;

    /** Hunger a Nether plant gives on top of its own small value, for a body with or without a Fungal Maw. */
    public static int extraNutrition(boolean fungalMaw) {
        return fungalMaw ? MAW_NUTRITION - PLANT_NUTRITION : 0;
    }

    /** Whether eating a Nether plant pays DNA: only with a Fungal Maw. */
    public static boolean paysDna(boolean fungalMaw) {
        return fungalMaw;
    }

    /**
     * How far Blink carries you along a line {@code clear} blocks long before something solid: the full range in the
     * open, otherwise to just short of the obstacle (never through a wall), and nothing if the wall is right there.
     */
    public static double blinkDistance(double clear) {
        double d = Math.min(BLINK_RANGE, clear - 0.5);
        return d < 1 ? 0 : d;
    }

    // ---- step 2: the Nether apex, Soul Howl, the chest samples ----------------------------------------------

    /** DNA for dealing with the Nether apex the first time. It is optional, so less than the stage apex's 300. */
    public static final int APEX_DNA = 200;
    /** Radius of the ribcage lair's floor. */
    public static final int LAIR_RADIUS = 7;
    /** Air the lair needs above its floor. */
    public static final int LAIR_HEADROOM = 8;
    /** How far from the map's mark the lair may move to find a level cavern floor. */
    public static final int LAIR_SEARCH = 16;
    /** Soul Howl: how long the roar's soul-sand slow lasts, and how strong (Slowness III). */
    public static final int SOUL_HOWL_TICKS = 120, SOUL_HOWL_AMPLIFIER = 2;
    /** Slag Plates: knockback resistance on top of the body's own. */
    public static final double SLAG_KNOCKBACK_RESISTANCE = 0.4;
    /** Thermal Sails: the lift a heat source gives a glide, and how far below it reaches. */
    public static final double THERMAL_LIFT = 0.12;
    public static final int THERMAL_REACH = 10;

    /**
     * The ribcage's ribs: for a rib at {@code along} (-r to r along the spine) and a point {@code across} from the
     * middle, the height of the arch there, or -1 if the rib doesn't reach. Ribs are half-ellipses, tallest in the
     * middle of the spine.
     */
    public static int ribHeight(int along, int across, int radius) {
        double span = radius - 1;
        double tall = (LAIR_HEADROOM - 2) * Math.sqrt(Math.max(0, 1 - (along * along) / (double) (radius * radius)));
        double t = Math.abs(across) / span;
        if (t > 1 || tall < 2) return -1;
        return (int) Math.round(tall * Math.sqrt(1 - t * t));
    }
}
