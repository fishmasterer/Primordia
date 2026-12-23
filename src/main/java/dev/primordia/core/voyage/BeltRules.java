package dev.primordia.core.voyage;

import java.util.Optional;

/**
 * The ship's tool belt (Galaxy design, phase 5): what each tool costs to use, who aboard may
 * use it, and how the tank fills again. Pure; the game side is {@code neoforge.voyage.ShipTools}.
 *
 * <p>Energy is counted in whole units, which hops cost, and hundredths of a unit, which tools cost.
 */
public final class BeltRules {
    private BeltRules() {}

    /** Hundredths in one unit of energy. */
    public static final int UNIT = 100;
    /** The longest belt a ship can have: a slot for each number key. */
    public static final int MAX_SLOTS = dev.primordia.core.voyage.ship.ShipStats.MAX_BELT;

    // ---- what each tool costs ---------------------------------------------------------------------------------

    /**
     * One tool's numbers.
     *
     * @param weapon   fired with attack from the gunner's seat; anything else is worked with use from the operator's
     * @param held     keeps going while the button is down
     * @param energy   hundredths of a unit for each use; for a held tool or a toggle, for each {@code cooldown}
     * @param cooldown ticks between uses
     * @param range    how far it reaches, in blocks
     * @param damage   what a hit does
     */
    public record Tool(boolean weapon, boolean held, int energy, int cooldown, double range, float damage) {}

    /** A belt tool's numbers. */
    public static Tool tool(ShipPart p) {
        return switch (p) {
            case PULSE_CANNON -> new Tool(true, true, 2, 12, 40, VoidRules.CANNON_DAMAGE);
            case BEAM -> new Tool(true, true, 5, 10, 14, 6f);
            case SEEKER -> new Tool(true, false, 20, 100, 48, 16f);
            case GROUND_BOMB -> new Tool(true, false, 25, 60, 4, 18f);
            case WARD_SHIELD -> new Tool(false, false, 2, 20, 0, 0);
            case LIFT_BEAM -> new Tool(false, true, 3, 10, SpecimenRules.REACH, 0);
            case SURVEY_SCANNER -> new Tool(false, false, 5, 20, VoidRules.SCANNER_RANGE, 0);
            case CLOUD_SEEDER, VAPORISER, EMBER_STRIKE, FROST_COMET, RAIN_BRINGER, DRY_WIND -> new Tool(false, false, 80, 100, 0, 0);
            // Spore's rays take the most energy of any tool.
            case SMALL_CHEER_RAY, CHEER_RAY, GRAND_CHEER_RAY -> new Tool(false, false, 99, 100, 0, 0);
            case FIREWORKS, MIND_WIPE -> new Tool(false, false, 60, 100, 0, 0);
            case CROP_CIRCLER -> new Tool(false, false, 30, 200, 0, 0);
            case WORLD_WIPE, ENLARGER, SPECIES_ENDER, SPECIES_SHAPER, SPECIES_MAKER -> new Tool(false, false, 90, 200, 48, 0);
            case WORLD_BREAKER -> new Tool(false, true, 95, 200, dev.primordia.core.voyage.fight.WorldBreaking.RANGE, 0);
            case KINDLING -> new Tool(false, false, 90, 200, 0, 0);
            // These are paid for by the column ({@link Sculpt#energy}); this is the least a tank needs to start.
            case SHAPER, TINTER -> new Tool(false, true, 1, 1, 0, 0);
            case REPAIR_PACK -> new Tool(false, false, 90, 2400, 0, 0);
            case STATIC_LANCE -> new Tool(true, false, 30, 80, 32, 0);
            case PARTICLE_BEAM -> new Tool(true, true, 9, 16, 56, 6f);
            case RIVER_LINE -> new Tool(false, false, 1, 10, Sculpt.RIVER_MAX, 0);
            default -> throw new IllegalArgumentException(p.id + " is not a belt tool");
        };
    }

    // ---- picking a tool ---------------------------------------------------------------------------------------

    /**
     * How many slots along the belt a move on the player's own hotbar means. Controlify's bumpers move the hotbar itself,
     * one slot at a time and round its ends, with no key or scroll to listen for. A longer jump is something else choosing
     * a slot (the server, or picking a block), so it means none.
     *
     * @return 1 for the next tool, -1 for the one before, or 0
     */
    public static int hotbarStep(int before, int after) {
        int d = Math.floorMod(after - before, 9);
        return d == 1 ? 1 : d == 8 ? -1 : 0;
    }

    // ---- who may use what -------------------------------------------------------------------------------------

    public static final int PILOT = 0, GUNNER = 1, OPERATOR = 2;

    /**
     * Whether someone aboard may use a tool: the pilot may use everything, the gunner fires weapons (any teammate of any
     * stage) and the operator works the other tools, which takes Voyage's tools ({@code VOYAGE_TOOLS}).
     *
     * @param pilot whether they are at the helm and may fly
     * @param seat  the seat they sit in ({@link #PILOT} is the owner's)
     */
    public static boolean mayUse(ShipPart p, boolean pilot, int seat, boolean voyageTools) {
        if (p.slot != ShipPart.Slot.BELT) return false;
        if (pilot) return true;
        return tool(p).weapon() ? seat == GUNNER : seat == OPERATOR && voyageTools;
    }

    /** Whether someone aboard has any use for the belt, so their hotbar shows it. */
    public static boolean crew(boolean pilot, int seat, boolean voyageTools) {
        return pilot || seat == GUNNER || seat == OPERATOR && voyageTools;
    }

    /** Why a tool doesn't work right now. */
    public enum Refusal { NO_TOOL, WRONG_SEAT, NO_ENERGY, COOLING, CRIPPLED }

    /**
     * The check before every use.
     *
     * @param p       what is in the belt slot, or null
     * @param seated  {@link #mayUse}
     * @param energy  hundredths in the tank
     * @param now     the game tick
     * @param readyAt the tick the tool may be used again
     */
    public static Optional<Refusal> refusal(ShipPart p, boolean seated, int energy, long now, long readyAt) {
        return refusal(p, seated, energy, now, readyAt, p == null || p.slot != ShipPart.Slot.BELT ? 0 : tool(p).energy());
    }

    /** As above for a tool that costs this much energy on its ship. */
    public static Optional<Refusal> refusal(ShipPart p, boolean seated, int energy, long now, long readyAt, int cost) {
        if (p == null || p.slot != ShipPart.Slot.BELT) return Optional.of(Refusal.NO_TOOL);
        if (!seated) return Optional.of(Refusal.WRONG_SEAT);
        if (energy < cost) return Optional.of(Refusal.NO_ENERGY);
        if (now < readyAt) return Optional.of(Refusal.COOLING);
        return Optional.empty();
    }

    // ---- filling the tank -------------------------------------------------------------------------------------

    /** Daylight gives one hundredth every this many seconds: a unit in five minutes, so a dry ship is never stuck. */
    public static final int DAYLIGHT_SECONDS = 3;

    /**
     * The tank after one second, in hundredths.
     *
     * @param port     at a place that charges ships for free: your pad, your colony, a friendly Trade Post
     * @param daylight under an open sky by day
     * @param second   a running count of seconds
     */
    public static int recharge(int energy, int full, boolean port, boolean daylight, long second) {
        return recharge(energy, full, port, daylight, second, 1);
    }

    /** As above, with sunlight filling it {@code times} as fast (the Charge stage power). */
    public static int recharge(int energy, int full, boolean port, boolean daylight, long second, int times) {
        if (energy >= full) return Math.max(0, energy);
        if (port) return full;
        if (!daylight) return energy;
        if (times <= 1) return second % DAYLIGHT_SECONDS == 0 ? energy + 1 : energy;
        long gain = (second + 1) * times / DAYLIGHT_SECONDS - second * times / DAYLIGHT_SECONDS; // times as many in the same seconds
        return (int) Math.min(full, energy + gain);
    }

    // ---- damage -----------------------------------------------------------------------------------------------

    /** What a Ground bomb does this far from where it lands: all of it at the middle, half at the edge, nothing past it. */
    public static float bombDamage(double distance) {
        Tool b = tool(ShipPart.GROUND_BOMB);
        if (distance > b.range()) return 0;
        return (float) (b.damage() * (1 - 0.5 * Math.max(0, distance) / b.range()));
    }

    /**
     * Whether a ship's weapon may hurt something that belongs to a player: never your own side's, and another team's only
     * when both towns are at war and the server's PvP option is on.
     */
    public static boolean mayHurtOwned(boolean ownSide, boolean atWar, boolean pvp) {
        return !ownSide && atWar && pvp;
    }
}
