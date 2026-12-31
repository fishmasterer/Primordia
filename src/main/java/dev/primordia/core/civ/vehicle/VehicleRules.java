package dev.primordia.core.civ.vehicle;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a design can be and what it does (civilization-stage-research.md 9.6 and 14.3). Pure: the Workshop, the
 * vehicle and the tests all ask this.
 */
public final class VehicleRules {
    private VehicleRules() {}

    /** Cargo vehicles stay at this speed or under, so vanilla stays the best way to travel alone. */
    public static final int CARGO_SPEED_CAP = 6;
    /** But this on a road, so that one is worth laying between two places that trade. */
    public static final int CARGO_ROAD_CAP = 10;
    /** What a road adds to a land vehicle's wheels. Legs take no notice of one. */
    public static final int ROAD_BONUS = 2;
    /** No design is slower than this. */
    public static final int MIN_SPEED = 1;
    /** What a sail adds at sea. */
    public static final int SAIL_BONUS = 2;
    /** Build time at the Workshop: 20 seconds light, 40 heavy. */
    public static final int LIGHT_BUILD_TICKS = 20 * 20, HEAVY_BUILD_TICKS = 40 * 20;
    /** At a siege camp it is part of the siege's pace: 2 minutes light, 4 heavy. */
    public static final int LIGHT_CAMP_TICKS = 2 * 60 * 20, HEAVY_CAMP_TICKS = 4 * 60 * 20;
    /** A player body at least this tall (blocks) can pull a heavy chassis without an engine. */
    public static final double LARGE_BODY_HEIGHT = 1.8;
    /** Each vehicle costs this much money a day, like a Claim Post (section 9.4). */
    public static final int UPKEEP_MONEY = 50;
    /** The most designs a player's garage keeps, and a town's shelf (docs/vehicles.md, "Saved designs"). */
    public static final int GARAGE_SIZE = 60, SHELF_SIZE = 200;
    /** The most item slots a hold can have (a double chest). */
    public static final int MAX_HOLD = 54;

    public static int slots(VehiclePart chassis) {
        return chassis.heavy() ? 4 : 2;
    }

    // ---- validation -------------------------------------------------------------------------------------------

    /** Every reason a design can't be built, in plain words; empty when it can. */
    public static List<String> problems(VehicleDesign d) {
        return problems(d, false);
    }

    /** The same, for a town that may ({@code air}) or may not yet build what flies. */
    public static List<String> problems(VehicleDesign d, boolean air) {
        if (d.frame() != null) return VehicleCheck.of(d.frame().layout(), air).stream().filter(VehicleCheck.Issue::error).map(VehicleCheck.Issue::text).toList();
        List<String> out = new ArrayList<>();
        VehiclePart c = d.chassis();
        if (!c.chassis()) {
            out.add(c.title + " is not a chassis.");
            return out;
        }
        if (d.parts().size() > slots(c)) out.add("A " + c.title + " has " + slots(c) + " part slots.");
        int motion = 0;
        for (VehiclePart p : d.parts()) {
            if (p.chassis()) out.add("Only one chassis per vehicle.");
            else if (!p.domain.fits(c.domain)) out.add(p.title + " doesn't fit a " + (c.domain == VehiclePart.Domain.SEA ? "boat." : "land chassis."));
            if (p.kind == VehiclePart.Kind.MOTION) motion++;
        }
        if (c.domain == VehiclePart.Domain.LAND) {
            if (d.count(VehiclePart.WHEELS) + d.count(VehiclePart.LEGS) != 1) out.add("A land vehicle needs wheels or legs (one set).");
        } else {
            if (motion == 0) out.add("A boat needs a sail or oars.");
            if (d.count(VehiclePart.SAIL) > 1 || d.count(VehiclePart.OARS) > 1) out.add("One sail and one set of oars at most.");
        }
        if (d.parts().stream().filter(VehiclePart::siegeJob).distinct().count() > 1)
            out.add("One siege job per vehicle: a ram, a catapult, a bolt thrower or a siege tower.");
        if (d.has(VehiclePart.SIEGE_TOWER) && !c.heavy()) out.add("A siege tower needs a wagon under it.");
        for (VehiclePart one : List.of(VehiclePart.RAM, VehiclePart.CATAPULT, VehiclePart.BOLT_THROWER, VehiclePart.SIEGE_TOWER, VehiclePart.BANNER_MAST, VehiclePart.SPRING_ENGINE))
            if (d.count(one) > 1) out.add("One " + one.title.toLowerCase() + " per vehicle.");
        if (d.has(VehiclePart.SPRING_ENGINE) && !c.heavy()) out.add("A light chassis needs no engine.");
        for (VehicleDesign.Fitted f : d.fitted())
            if (!f.part().chassis() && !f.part().mounts().contains(f.mount()))
                out.add(f.part().title + " can't go on the " + f.mount().title.toLowerCase() + ".");
        for (Mount m : Mount.values()) {
            int n = d.on(m).size(), room = m.room(c);
            if (n > room) out.add(room == 0 ? "A " + c.title + " has nothing " + m.title.toLowerCase() + " it."
                    : "The " + m.title.toLowerCase() + " holds " + room + (room == 1 ? " part." : " parts."));
        }
        return out;
    }

    // ---- armour -----------------------------------------------------------------------------------------------

    /** Damage let through by iron and diamond plating on the side it faces. */
    public static final double IRON_ARMOUR = 0.6, DIAMOND_ARMOUR = 0.4;

    /**
     * Which mount takes a hit from a direction: within 45 degrees of straight ahead the front, from 45 to 135 the
     * sides, behind that nothing (the rear is never plated). {@code degrees} is the angle from the vehicle's facing
     * to the attacker, either way round.
     */
    public static java.util.Optional<Mount> facing(double degrees) {
        double a = Math.abs(((degrees % 360) + 540) % 360 - 180);
        if (a <= 45) return java.util.Optional.of(Mount.FRONT);
        if (a <= 135) return java.util.Optional.of(Mount.SIDES);
        return java.util.Optional.empty();
    }

    /** The share of a hit that gets through, to the vehicle or its riders, from that angle. */
    public static double damageFactor(VehicleDesign d, double degrees) {
        var m = facing(degrees);
        if (m.isEmpty()) return 1.0;
        if (d.frame() != null) return FrameStats.armour(d.frame().layout(), m.get());
        double f = 1.0;
        for (VehiclePart p : d.on(m.get()))
            if (p == VehiclePart.DIAMOND_PLATING) f = Math.min(f, DIAMOND_ARMOUR);
            else if (p == VehiclePart.IRON_PLATING) f = Math.min(f, IRON_ARMOUR);
        return f;
    }

    /** A vehicle built for war, by its siege job or its plating: these fill the war party's places, carts and boats don't. */
    public static boolean warVehicle(VehicleDesign d) {
        return d.parts().stream().anyMatch(p -> p.siegeJob() || p.plating());
    }

    /** Whether it has a weapon aboard. Only a town builds those: a player's own vehicle has none. */
    public static boolean armed(VehicleDesign d) {
        return FleetRules.purpose(d) == FrameStats.Purpose.MILITARY;
    }

    public static boolean valid(VehicleDesign d) {
        return problems(d).isEmpty();
    }

    // ---- stats ------------------------------------------------------------------------------------------------

    /**
     * A design's stats. {@code speed} is on the best ground for it (roads for wheels, any ground for legs, open sea
     * for a sail), before {@link #groundFactor}.
     *
     * @param cargo     cargo units (item slots in the hold, see {@link #holdSlots})
     * @param seats     riders, the driver included
     * @param needsPull a heavy chassis with no engine: only a large body can drive it
     * @param voice     loyalty a day its horns and stages bring where it is parked, on top of a Banner mast's
     */
    public record Stats(double speed, double seaSpeed, int cargo, int hull, int seats, double stepHeight, boolean needsPull,
                        boolean ram, boolean catapult, boolean boltThrower, boolean siegeTower, boolean bannerMast, int voice, int buildTicks) {}

    public static Stats stats(VehicleDesign d) {
        if (d.frame() != null) {
            FrameStats s = d.frame().stats();
            return new Stats(s.speed(), s.openSea(), s.cargo(), s.hull(), s.seats(), s.steps() ? 1.0 : 0.6, s.needsPull(), d.has(VehiclePart.RAM), d.has(VehiclePart.CATAPULT),
                    d.has(VehiclePart.BOLT_THROWER), d.has(VehiclePart.SIEGE_TOWER), d.has(VehiclePart.BANNER_MAST), s.voice(), s.buildTicks());
        }
        VehiclePart c = d.chassis();
        int speed = c.speed, cargo = c.cargo, hull = c.hull;
        for (VehiclePart p : d.parts()) {
            speed += p.speed;
            cargo += p.cargo;
            hull += p.hull;
        }
        if (c.domain == VehiclePart.Domain.LAND && !d.has(VehiclePart.LEGS)) speed = Math.max(MIN_SPEED, speed) + ROAD_BONUS;
        int sea = speed + (d.has(VehiclePart.SAIL) ? SAIL_BONUS : 0);
        if (d.has(VehiclePart.CARGO_CRATE)) {
            speed = Math.min(speed, c.domain == VehiclePart.Domain.LAND ? CARGO_ROAD_CAP : CARGO_SPEED_CAP);
            sea = Math.min(sea, CARGO_SPEED_CAP);
        }
        speed = Math.max(MIN_SPEED, speed);
        sea = Math.max(MIN_SPEED, sea);
        double land = d.has(VehiclePart.LEGS) ? speed * LEGS_FACTOR : speed;
        int seats = c.heavy() ? 4 : 2;
        if (d.has(VehiclePart.OARS)) seats = Math.max(1, seats - 1);
        return new Stats(land, sea, cargo, hull, seats, d.has(VehiclePart.LEGS) ? 1.0 : 0.6,
                c.heavy() && !d.has(VehiclePart.SPRING_ENGINE), d.has(VehiclePart.RAM), d.has(VehiclePart.CATAPULT),
                d.has(VehiclePart.BOLT_THROWER), d.has(VehiclePart.SIEGE_TOWER),
                d.has(VehiclePart.BANNER_MAST), 0, c.heavy() ? HEAVY_BUILD_TICKS : LIGHT_BUILD_TICKS);
    }

    /** Legs run at nine tenths of their speed everywhere: slower than wheels on a road, and faster off it. */
    public static final double LEGS_FACTOR = 0.9;

    /** The share of its speed a wheel keeps on rough ground whose own share is this. */
    public static double offRoad(double rough) {
        return VehicleTuning.OFF_ROAD + (1 - VehicleTuning.OFF_ROAD) * rough;
    }

    /** The item slots in a vehicle's hold: its cargo, rounded up to whole rows of 9, at most a double chest. */
    public static int holdSlots(int cargo) {
        if (cargo <= 0) return 0;
        return Math.min(MAX_HOLD, (cargo + 8) / 9 * 9);
    }

    /** What the vehicle is on. */
    public enum Ground { ROAD, ROUGH, OPEN_SEA, RIVER, AIR, /** Rails, under a vehicle with wheels for them. */ RAIL }

    /**
     * The share of a design's speed it gets on this ground. Wheels: full on roads, most of it on rough ground. Legs: the
     * same everywhere (already nine tenths). Land vehicles wade at a quarter; boats on land are beached (a tenth).
     * A boat's sea speed already holds the sail, so rivers use the plain speed instead (see {@link #speedOn}).
     */
    public static double groundFactor(VehicleDesign d, Ground g) {
        boolean sea = d.chassis().domain == VehiclePart.Domain.SEA;
        if (g == Ground.AIR) return 1.0;
        if (sea) return g == Ground.OPEN_SEA || g == Ground.RIVER ? 1.0 : 0.1;
        if (g == Ground.OPEN_SEA || g == Ground.RIVER) return 0.25;
        if (d.has(VehiclePart.LEGS)) return 1.0;
        return g == Ground.ROAD || g == Ground.RAIL ? 1.0 : offRoad(0.5);
    }

    /** Blocks a second on this ground. */
    public static double speedOn(VehicleDesign d, Ground g) {
        if (d.frame() != null) return d.frame().stats().on(g);
        Stats s = stats(d);
        boolean sea = d.chassis().domain == VehiclePart.Domain.SEA;
        double base = sea && g == Ground.OPEN_SEA ? s.seaSpeed() : s.speed();
        if (!sea && g != Ground.ROAD && g != Ground.RAIL) {
            if (!d.has(VehiclePart.LEGS)) base -= ROAD_BONUS;
            if (d.has(VehiclePart.CARGO_CRATE)) base = Math.min(base, CARGO_SPEED_CAP * (d.has(VehiclePart.LEGS) ? LEGS_FACTOR : 1));
        }
        return base * groundFactor(d, g);
    }

    /** Whether this rider can drive: light chassis anyone; heavy ones a large body unless there's an engine. */
    public static boolean canDrive(VehicleDesign d, double riderHeight) {
        return !stats(d).needsPull() || riderHeight >= LARGE_BODY_HEIGHT;
    }

    // ---- cost -------------------------------------------------------------------------------------------------

    /** Everything that any vehicle may cost, by item or tag. */
    public static java.util.Set<String> materials() {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        for (VehiclePart p : VehiclePart.values()) out.addAll(p.cost.keySet());
        for (VehicleLooks.Trim t : VehicleLooks.Trim.values()) out.addAll(t.cost.keySet());
        for (String id : VehicleParts.ids()) VehicleParts.get(id).ifPresent(p -> out.addAll(p.look().cost().keySet()));
        return out;
    }

    /** Everything the build takes, merged by item or tag, in part order. */
    public static Map<String, Integer> cost(VehicleDesign d) {
        if (d.frame() != null) return FrameStats.cost(d.frame().layout());
        Map<String, Integer> out = new LinkedHashMap<>();
        d.chassis().cost.forEach((k, v) -> out.merge(k, v, Integer::sum));
        for (VehiclePart p : d.parts()) p.cost.forEach((k, v) -> out.merge(k, v, Integer::sum));
        for (VehicleLooks.Placed t : d.looks().trims()) t.trim().cost.forEach((k, v) -> out.merge(k, v, Integer::sum));
        return out;
    }

    // ---- refits -----------------------------------------------------------------------------------------------

    /** How near a Workshop a knocked out vehicle must lie to be winched on to its pad and mended. */
    public static final int REFIT_RANGE = 16;

    /**
     * Why a built vehicle can't be refitted to a new design, if it can't (vehicle-design-review.md 3.5): the chassis
     * stays (a new chassis is a new vehicle), or for one from the vehicle editor whether it goes by land or sea; the new design must be buildable, and it must change something, if only the name.
     */
    public static List<String> refitProblems(VehicleDesign from, VehicleDesign to) {
        return refitProblems(from, to, false);
    }

    /** The same, for a town that may ({@code air}) or may not yet build what flies. */
    public static List<String> refitProblems(VehicleDesign from, VehicleDesign to, boolean air) {
        List<String> out = new ArrayList<>(problems(to, air));
        if (to.frame() != null) {
            VehiclePart.Domain was = FrameStats.domain(from.layout()), now = to.frame().stats().domain();
            if (was != now) out.add(0, "A refit keeps it " + kind(was) + ". Build a new one instead.");
            else if (from.layout().equals(to.frame().layout())) out.add("Nothing to change.");
            return out;
        }
        if (from.frame() != null) out.add(0, "A vehicle of parts can't go back to an old design.");
        else if (from.chassis() != to.chassis()) out.add(0, "A refit keeps the chassis. Build a new " + to.chassis().title.toLowerCase() + " instead.");
        else if (from.fitted().equals(to.fitted()) && from.looks().equals(to.looks()) && from.name().equals(to.name())) out.add("Nothing to change.");
        return out;
    }

    private static String kind(VehiclePart.Domain d) {
        return switch (d) {
            case SEA -> "a boat";
            case AIR -> "an air vehicle";
            default -> "a land vehicle";
        };
    }

    /**
     * What a refit takes: for each item, what the new design costs beyond what the old one already holds, so only new
     * parts and trims are paid for and nothing comes back for parts taken off (no free swaps, research 4.4). An old design counts
     * as the parts the vehicle editor makes of it, so none of those is paid for twice.
     */
    public static Map<String, Integer> refitCost(VehicleDesign from, VehicleDesign to) {
        Map<String, Integer> had = to.frame() != null ? FrameStats.cost(from.layout()) : cost(from), out = new LinkedHashMap<>();
        cost(to).forEach((k, v) -> {
            int more = v - had.getOrDefault(k, 0);
            if (more > 0) out.put(k, more);
        });
        return out;
    }

    /** How long a siege camp takes to put one together. */
    public static int campTicks(VehicleDesign d) {
        return d.chassis().heavy() ? HEAVY_CAMP_TICKS : LIGHT_CAMP_TICKS;
    }

    /** A refit takes half the new design's build time. */
    public static int refitTicks(VehicleDesign to) {
        return stats(to).buildTicks() / 2;
    }

    /** A wreck gives back half of what the vehicle cost, rounded down (section 9.6). */
    public static Map<String, Integer> wreck(VehicleDesign d) {
        Map<String, Integer> out = new LinkedHashMap<>();
        cost(d).forEach((k, v) -> { if (v / 2 > 0) out.put(k, v / 2); });
        return out;
    }
}
