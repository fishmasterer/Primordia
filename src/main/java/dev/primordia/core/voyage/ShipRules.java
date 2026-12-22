package dev.primordia.core.voyage;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a ship design can be and what it does. Pure: the Ship Editor, the ship's body and the tests all ask this, as
 * the Vehicle Workshop asks {@code VehicleRules}.
 */
public final class ShipRules {
    private ShipRules() {}

    /** No design is slower than this (blocks a second). */
    public static final int MIN_SPEED = 6;
    /** The most item slots a bay can have (a double chest). */
    public static final int MAX_CARGO = 54;
    /** A Star scoop gathers one unit for this many seconds flown above {@link #SCOOP_ALTITUDE}. */
    public static final int SCOOP_SECONDS = 60;
    public static final int SCOOP_ALTITUDE = 160;
    /** A Cargo magnet lifts items this far away. */
    public static final double MAGNET_REACH = 6;

    /** What the parts give. Speed is blocks a second; cargo is item slots; ring is the outermost the drive reaches. */
    public record Stats(int speed, int seats, int cargo, int hull, int tank, int ring) {
        public double perTick() {
            return speed / 20.0;
        }

        /** Chest rows the bay opens with, 0 when the design has no hold. */
        public int rows() {
            return Math.min(6, cargo / 9);
        }
    }

    public static Stats stats(ShipDesign d) {
        Hull h = d.hull();
        int speed = h.speed, seats = h.seats, cargo = h.cargo, hull = h.hull, tank = h.tank;
        for (ShipPart p : d.parts()) {
            speed += p.speed;
            seats += p.seats;
            cargo += p.cargo;
            hull += p.hull;
            tank += p.tank;
        }
        return new Stats(Math.max(MIN_SPEED, speed), Math.max(1, seats), Math.max(0, Math.min(MAX_CARGO, cargo)), Math.max(10, hull),
                Math.max(1, tank), d.drive().ring);
    }

    /** The find that makes a hull available, or "" (the Dart comes with the pad). */
    public static String unlock(Hull h) {
        return switch (h) {
            case DART -> "";
            case HAULER -> OUTPOST_FIND;
            case ARK -> "ring2";
        };
    }

    /** The find a team earns by founding its first outpost: the Hauler, to carry what colonies make. */
    public static final String OUTPOST_FIND = "outpost";

    public static boolean available(Hull h, Set<String> found) {
        return unlock(h).isEmpty() || found.contains(unlock(h));
    }

    public static boolean available(ShipPart p, Set<String> found) {
        return p.unlock.isEmpty() || found.contains(p.unlock);
    }

    /** One line on how a locked hull or part is found. */
    public static String howFound(String unlock) {
        return switch (unlock) {
            case OUTPOST_FIND -> "Found an outpost on any planet.";
            case "ring2" -> "Learned by landing on two planets of your home star.";
            case "ring3" -> "Learned by landing on both planets of the next star.";
            case VoidRules.CORSAIR_FIND -> "Salvaged from the first Corsair you bring down.";
            case "rank3" -> "Opens at pilot rank 3. Badges raise your rank.";
            case "rank6" -> "Opens at pilot rank 6. Badges raise your rank.";
            default -> "Found on the planets.";
        };
    }

    /**
     * Every reason a design can't be built, in plain words; empty when it can.
     *
     * @param found what the pilot has found so far (hulls and parts with an unlock)
     */
    public static List<String> problems(ShipDesign d, Set<String> found) {
        List<String> out = new ArrayList<>();
        if (!available(d.hull(), found)) out.add("The " + d.hull().title + " isn't yours yet. " + howFound(unlock(d.hull())));
        for (ShipPart p : d.parts()) if (!available(p, found)) out.add("The " + p.title + " isn't yours yet. " + howFound(p.unlock));
        if (d.drive().slot != ShipPart.Slot.DRIVE || d.tank().slot != ShipPart.Slot.TANK || d.bay().slot != ShipPart.Slot.BAY)
            out.add("A part is in the wrong slot.");
        if (d.tools().size() > ShipPart.TOOL_MOUNTS) out.add("A ship has " + ShipPart.TOOL_MOUNTS + " mounts for fittings.");
        for (int i = 0; i < d.tools().size(); i++) {
            ShipPart t = d.tools().get(i);
            if (t.slot != ShipPart.Slot.TOOL) out.add(t.title + " isn't a fitting.");
            else if (d.tools().indexOf(t) != i) out.add("One " + t.title.toLowerCase() + " per ship.");
        }
        int slots = BeltRules.slots(d.hull());
        if (d.belt().size() > slots) out.add("The " + d.hull().title + "'s belt holds " + slots + " tools.");
        for (int i = 0; i < d.belt().size(); i++) {
            ShipPart t = d.belt().get(i);
            if (t.slot != ShipPart.Slot.BELT) out.add(t.title + " doesn't go on the belt.");
            else if (d.belt().indexOf(t) != i) out.add("One " + t.title.toLowerCase() + " per ship.");
        }
        // Anti-grind rule 2: a full tank always reaches the furthest ring the drive does (going home is free).
        int tank = d.hull().tank;
        for (ShipPart p : d.parts()) tank += p.tank;
        if (tank < d.drive().ring) out.add("The tank holds " + Math.max(0, tank) + " energy, and the " + d.drive().title + " needs "
                + d.drive().ring + " for its longest hop.");
        return out;
    }

    public static boolean valid(ShipDesign d, Set<String> found) {
        return problems(d, found).isEmpty();
    }

    // ---- cost -------------------------------------------------------------------------------------------------

    /** A new ship: the hull and every part. */
    public static Map<String, Integer> cost(ShipDesign d) {
        Map<String, Integer> m = new LinkedHashMap<>(d.hull().cost);
        for (ShipPart p : d.parts()) p.cost.forEach((k, v) -> m.merge(k, v, Integer::sum));
        return m;
    }

    /**
     * Changing the ship you have: a new hull costs the hull, and each part the old design didn't have costs that part.
     * Taking a part off is free, and so is a new name.
     */
    public static Map<String, Integer> refitCost(ShipDesign from, ShipDesign to) {
        Map<String, Integer> m = new LinkedHashMap<>();
        if (from.hull() != to.hull()) m.putAll(to.hull().cost);
        List<ShipPart> had = new ArrayList<>(from.parts());
        for (ShipPart p : to.parts()) if (!had.remove(p)) p.cost.forEach((k, v) -> m.merge(k, v, Integer::sum));
        return m;
    }

    /** Half of {@link #cost}, rounded up: making a wrecked ship again (plan rule 10: no ship is lost). */
    public static Map<String, Integer> rebuildCost(ShipDesign d) {
        Map<String, Integer> m = new LinkedHashMap<>();
        cost(d).forEach((k, v) -> m.put(k, (v + 1) / 2));
        return m;
    }

    // ---- the colony route -------------------------------------------------------------------------------------

    /**
     * Extra lots a day a ship parked at either end of a colony route carries, as a caravan parked at the Market does
     * ({@code CaravanRules.extra}): none without a hold, 1 with one, 2 with a deep one.
     */
    public static int routeLots(ShipDesign d) {
        return dev.primordia.core.civ.vehicle.CaravanRules.extra(stats(d).cargo(), true);
    }
}
