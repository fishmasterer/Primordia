package dev.primordia.core.voyage;

import dev.primordia.core.voyage.ship.ShipStats;

import java.util.Set;

/**
 * How ship parts are found and what the fittings do. Pure. What a whole ship is and does is in {@code core.voyage.ship}:
 * its layout, its numbers, its flight check and its cost.
 */
public final class ShipRules {
    private ShipRules() {}

    /** A Star scoop gathers one unit for this many seconds flown above {@link #SCOOP_ALTITUDE}. */
    public static final int SCOOP_SECONDS = 60;
    public static final int SCOOP_ALTITUDE = 160;
    /** The share of its hull a ship at a dock gets back each second. */
    public static final double DOCK_MENDS = 0.02;
    /** A ship with no hull left is crippled, never destroyed: it flies this much of its speed and turns this much of its rate. */
    public static final double CRIPPLED_SPEED = 0.4, CRIPPLED_TURN = 0.6;
    /** Its drive takes this many times as long to spool up. */
    public static final int CRIPPLED_SPOOL = 2;
    /** The share of its hull a dock must mend before it is whole enough to fight. */
    public static final double FIT = 0.25;
    /** What a Repair pack mends. */
    public static final double PACK_MENDS = 0.25;
    /** Seconds from asking for a tow until it comes. */
    public static final int TOW_SECONDS = 60;

    /** Whether a crippled ship still is, with this much of its hull. */
    public static boolean stillCrippled(double hull) {
        return hull < FIT - 1e-6;
    }

    /** Whether a ship may be towed: once a day, and only a crippled one. */
    public static boolean mayTow(boolean crippled, long lastDay, long today) {
        return crippled && lastDay != today;
    }
    /** A Cargo magnet lifts items this far away. */
    public static final double MAGNET_REACH = 6;

    /** The find a team earns by founding its first outpost: the Hauler, to carry what colonies make. */
    public static final String OUTPOST_FIND = "outpost";

    /** The find that lets someone fit a tool before their rank does: an empire's licence for it. */
    public static String licence(ShipPart p) {
        return "tool:" + p.id;
    }

    public static boolean available(ShipPart p, Set<String> found) {
        return p.unlock.isEmpty() || found.contains(p.unlock) || found.contains(licence(p));
    }

    /** One line on how a locked tool is found. */
    public static String howFound(ShipPart p) {
        return howFound(p.unlock) + (dev.primordia.core.voyage.ship.Yards.TOOLS.contains(p) ? " Builder and Warden empires sell it sooner." : "");
    }

    /** One line on how a locked module or part is found. */
    public static String howFound(String unlock) {
        return switch (unlock) {
            case OUTPOST_FIND -> "Found an outpost on any planet.";
            case dev.primordia.core.voyage.ship.ModuleVariant.WITHHELD -> "No Shipyard builds it for now. Ships that have one keep it.";
            case "ring2" -> "Learned by landing on two planets of your home star.";
            case "ring3" -> "Learned by landing on both planets of the next star.";
            case "ring4", "ring5" -> DriveLicences.how(unlock).orElseThrow();
            case VoidRules.CORSAIR_FIND -> "Salvaged from the first Corsair you bring down.";
            case Kindling.FIND -> "Given by the Kiln's forge to a town that rekindles it.";
            default -> unlock.startsWith(ToolBadges.UNLOCK) ? ToolBadges.how(unlock.substring(ToolBadges.UNLOCK.length())) : unlock.startsWith(dev.primordia.core.voyage.ship.Makers.LICENCE) ? licence(unlock) : unlock.matches("rank[0-9]+") ? "Opens at pilot rank " + unlock.substring(4) + ". Badges raise your rank." : "Found on the planets.";
        };
    }

    /** Where a maker's module comes from. */
    private static String licence(String unlock) {
        String[] f = unlock.split(":");
        return dev.primordia.core.voyage.ship.Makers.get(f.length > 1 ? f[1] : "").filter(m -> !m.sold()).isPresent() ? "Learned by stripping one of their wrecks."
                : "Licensed at an empire's Shipyard, or learned from a wreck.";
    }

    // ---- the colony route -------------------------------------------------------------------------------------

    /**
     * Extra lots a day a ship parked at either end of a colony route carries, as a caravan parked at the Market does
     * ({@code CaravanRules.extra}): none without a hold, 1 with one, 2 with a deep one.
     */
    public static int routeLots(ShipStats s) {
        return dev.primordia.core.civ.vehicle.CaravanRules.extra(s.cargo(), true);
    }
}
