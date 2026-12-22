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
    /** Warp Gland: how far Blink carries you at tier I, stopping short of the first solid block. */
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
        return blinkDistance(clear, 1);
    }

    /** As {@link #blinkDistance(double)} at a Warp Gland tier. */
    public static double blinkDistance(double clear, int tier) {
        double d = Math.min(blinkRange(tier), clear - 0.5);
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

    /** Clear height under the broken ribs: more than the tallest apex stands. */
    public static final int LAIR_DOOR = 5;

    /**
     * Whether a rib's block {@code up} blocks high is there: along the lair's open side ({@code side}, 1 or -1) the ribs
     * are snapped off up by the spine, because whole ones stood too close together for the apex to pass.
     */
    public static boolean ribStands(int across, int up, int side) {
        return across * side <= 0 || up >= LAIR_DOOR;
    }

    // ---- Nether parts by tier (design: "Nether parts: tiers, look and mechanics") ---------------------------
    // Tier I survives the hazard, tier II turns it into an advantage, tier III shares it with the pack or marks
    // the world. Drawbacks are the same at every tier. Arrays are indexed by tier (0 unused).

    private static int t(int tier) { return Math.max(1, Math.min(3, tier)); }

    /** Cinder Hide: seconds of full fire and lava immunity before damage is only halved. */
    public static int heatReserveSeconds(int tier) { return new int[]{0, 3, 6, 10}[t(tier)]; }
    /** Out of the heat the reserve refills at half speed: one tick back every two ticks. */
    public static final int HEAT_REFILL_STEP = 2;
    /** Cinder Hide II: having soaked up fire, your next bite sets its target alight this long. */
    public static final int BANKED_FIRE_SECONDS = 4;
    /** Cinder Hide III: pack members this close take half fire damage. */
    public static final double SHARED_HEAT_RANGE = 6;

    /** Hollow Bones: extra speed on soul sand and soul soil, on top of not being slowed (0, 20%, 40%). */
    public static double soulGroundBonus(int tier) { return new double[]{0, 0, 0.2, 0.4}[t(tier)]; }
    /** Hollow Bones: fall damage multiplier (50%, 40%, 30%). */
    public static double hollowFall(int tier) { return new double[]{1, 0.5, 0.4, 0.3}[t(tier)]; }
    /** Hollow Bones: how much slower a glide sinks (0, 15%, 30%). */
    public static double glideSinkCut(int tier) { return new double[]{0, 0, 0.15, 0.3}[t(tier)]; }
    /** Hollow Bones drawback: knockback taken is multiplied by this. */
    public static final double HOLLOW_KNOCKBACK_TAKEN = 1.25;

    /** Magma Treads: speed on lava as a share of normal (70%, 85%, 100%). */
    public static double lavaSpeed(int tier) { return new double[]{0, 0.7, 0.85, 1.0}[t(tier)]; }
    /** Magma Treads: ticks you may stand still on lava before sinking (1, 2, 3 s). */
    public static int lavaGraceTicks(int tier) { return 20 * t(tier); }
    /** Magma Treads II+: falling onto lava lands you on it. */
    public static boolean safeLavaLanding(int tier) { return tier >= 2; }
    /** Magma Treads III: lava you cross crusts over this long. */
    public static final int CRUST_TICKS = 100;
    /** Magma Treads drawback: slower on snow and ice, and swimming. */
    public static final double TREADS_SNOW_SLOW = -0.15, TREADS_SWIM_SLOW = -0.3;

    /** Slag Plates: knockback resistance (20%, 35%, 50%). */
    public static double slagKnockback(int tier) { return new double[]{0, 0.2, 0.35, 0.5}[t(tier)]; }
    /** Slag Plates II+: piglins take the gold veins for gold armour. */
    public static boolean slagCalmsPiglins(int tier) { return tier >= 2; }
    /** Slag Plates III: hits below this much damage don't knock you back. */
    public static final float SLAG_SMALL_HIT = 3f;
    /** Slag Plates drawback: you sink in water this fast. */
    public static final double SLAG_SINK = 0.03;

    /** Fungal Maw: how long a musk lasts (30, 60, 120 s). */
    public static int muskSeconds(int tier) { return new int[]{0, 30, 60, 120}[t(tier)]; }
    /** Fungal Maw II+: crimson fungus gives Crimson Musk (hoglins and crimson natives stay calm). */
    public static boolean crimsonMusk(int tier) { return tier >= 2; }
    /** Fungal Maw III: musk spreads to pack members this close, and nether wart regenerates. */
    public static final double MUSK_SHARE_RANGE = 6;
    public static final int WART_REGEN_SECONDS = 8;

    /** Warp Gland: Blink range (6, 8, 10 blocks). */
    public static double blinkRange(int tier) { return new double[]{0, 6, 8, 10}[t(tier)]; }
    /** Warp Gland II+: arrows and fireballs pass through you this long after a Blink. */
    public static final int BLINK_PHASE_TICKS = 7;
    /** Warp Gland III: whatever was chasing you loses you this long. */
    public static final int BLINK_LOSE_TICKS = 40;
    /** Warp Gland: a Blink costs this much exhaustion (4 = one hunger point). */
    public static final float BLINK_EXHAUSTION = 4f;

    /** Thermal Sails: how far below a heat source still lifts you (8, 12, 16). */
    public static int thermalReach(int tier) { return new int[]{0, 8, 12, 16}[t(tier)]; }
    /** Thermal Sails: the highest you rise above the heat (6, 10, 14). */
    public static int thermalCeiling(int tier) { return new int[]{0, 6, 10, 14}[t(tier)]; }
    /** Thermal Sails III: soul fire lifts this much faster. */
    public static final double SOUL_FIRE_LIFT = 1.5;
    /** Thermal Sails drawback: wet sails give no lift this long. */
    public static final int WET_SAILS_TICKS = 100;

    /** Soul Howl: how long the howl slows what it hits (3, 4, 5 s). */
    public static int howlSlowTicks(int tier) { return 20 * new int[]{0, 3, 4, 5}[t(tier)]; }
    /** Soul Howl: pack members this close come to you. */
    public static final double HOWL_RALLY_RANGE = 48;
    /** Soul Howl II+: undead of the Nether flee this long. */
    public static final int HOWL_FLEE_TICKS = 60;
    /** Soul Howl III: rallied pack members run faster this long. */
    public static final int HOWL_RALLY_SPEED_TICKS = 100;
    /** Soul Howl drawback: hostile mobs this close notice you. */
    public static final double HOWL_NOTICE_RANGE = 24;

    /** A body with this many Nether parts starts one step friendlier with every native Nether species. */
    public static final int NETHER_BORN_PARTS = 3;

    /** The reach of a heat source for Thermal Sails: a campfire on a hay bale doubles it (Sails II+), as its smoke does. */
    public static int thermalReach(int tier, boolean campfireOnHay) {
        return thermalReach(tier) * (campfireOnHay && tier >= 2 ? 2 : 1);
    }
}
