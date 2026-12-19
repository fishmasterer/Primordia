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
    /** No design is slower than this. */
    public static final int MIN_SPEED = 1;
    /** What a sail adds at sea. */
    public static final int SAIL_BONUS = 2;
    /** Build time: 2 minutes light, 4 heavy (Small Ships' 2 to 4.5). */
    public static final int LIGHT_BUILD_TICKS = 2 * 60 * 20, HEAVY_BUILD_TICKS = 4 * 60 * 20;
    /** A player body at least this tall (blocks) can pull a heavy chassis without an engine. */
    public static final double LARGE_BODY_HEIGHT = 1.8;
    /** Each vehicle costs this much wealth a day, like a Claim Post (section 9.4). */
    public static final int UPKEEP_WEALTH = 1;
    /** Saved designs per team (section 14.2's blueprint cap). */
    public static final int BOOK_SIZE = 24;
    /** The most item slots a hold can have (a double chest). */
    public static final int MAX_HOLD = 54;

    public static int slots(VehiclePart chassis) {
        return chassis.heavy() ? 4 : 2;
    }

    // ---- validation -------------------------------------------------------------------------------------------

    /** Every reason a design can't be built, in plain words; empty when it can. */
    public static List<String> problems(VehicleDesign d) {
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
            else if (!p.domain.fits(c.domain)) out.add(p.title + " doesn't fit " + (c.domain == VehiclePart.Domain.SEA ? "a boat."
                    : c.domain == VehiclePart.Domain.AIR ? "an airship." : "a land chassis."));
            if (p.kind == VehiclePart.Kind.MOTION) motion++;
        }
        if (c.domain == VehiclePart.Domain.LAND) {
            if (d.count(VehiclePart.WHEELS) + d.count(VehiclePart.LEGS) != 1) out.add("A land vehicle needs wheels or legs (one set).");
        } else if (c.domain == VehiclePart.Domain.SEA) {
            if (motion == 0) out.add("A boat needs a sail or oars.");
            if (d.count(VehiclePart.SAIL) > 1 || d.count(VehiclePart.OARS) > 1) out.add("One sail and one set of oars at most.");
        }
        if (d.has(VehiclePart.RAM) && d.has(VehiclePart.CATAPULT)) out.add("A ram or a catapult, not both: they do different jobs.");
        for (VehiclePart one : List.of(VehiclePart.RAM, VehiclePart.CATAPULT, VehiclePart.BANNER_MAST, VehiclePart.SPRING_ENGINE))
            if (d.count(one) > 1) out.add("One " + one.title.toLowerCase() + " per vehicle.");
        if (d.has(VehiclePart.SPRING_ENGINE) && !c.heavy()) out.add("A light chassis needs no engine.");
        for (VehicleDesign.Fitted f : d.fitted())
            if (!f.part().chassis() && !f.part().mounts().contains(f.mount()))
                out.add(f.part().title + " can't go on the " + f.mount().title.toLowerCase() + ".");
        for (Mount m : Mount.values()) {
            int n = d.on(m).size(), room = m.room(c);
            if (n > room) out.add(room == 0 && m == Mount.MAST ? "A " + c.title + "'s lift bag is where a mast would stand."
                    : room == 0 ? "A " + c.title + " has nothing " + m.title.toLowerCase() + " it."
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
        double f = 1.0;
        for (VehiclePart p : d.on(m.get()))
            if (p == VehiclePart.DIAMOND_PLATING) f = Math.min(f, DIAMOND_ARMOUR);
            else if (p == VehiclePart.IRON_PLATING) f = Math.min(f, IRON_ARMOUR);
        return f;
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
     */
    public record Stats(double speed, double seaSpeed, int cargo, int hull, int seats, double stepHeight, boolean needsPull,
                        boolean ram, boolean catapult, boolean bannerMast, int buildTicks) {}

    public static Stats stats(VehicleDesign d) {
        VehiclePart c = d.chassis();
        int speed = c.speed, cargo = c.cargo, hull = c.hull;
        for (VehiclePart p : d.parts()) {
            speed += p.speed;
            cargo += p.cargo;
            hull += p.hull;
        }
        int sea = speed + (d.has(VehiclePart.SAIL) ? SAIL_BONUS : 0);
        if (d.has(VehiclePart.CARGO_CRATE)) {
            speed = Math.min(speed, CARGO_SPEED_CAP);
            sea = Math.min(sea, CARGO_SPEED_CAP);
        }
        speed = Math.max(MIN_SPEED, speed);
        sea = Math.max(MIN_SPEED, sea);
        double land = d.has(VehiclePart.LEGS) ? speed * LEGS_FACTOR : speed;
        int seats = c.heavy() ? 4 : 2;
        if (d.has(VehiclePart.OARS)) seats = Math.max(1, seats - 1);
        return new Stats(land, sea, cargo, hull, seats, d.has(VehiclePart.LEGS) ? 1.0 : 0.6,
                c.heavy() && !d.has(VehiclePart.SPRING_ENGINE), d.has(VehiclePart.RAM), d.has(VehiclePart.CATAPULT),
                d.has(VehiclePart.BANNER_MAST), c.heavy() ? HEAVY_BUILD_TICKS : LIGHT_BUILD_TICKS);
    }

    /** Legs run at three-quarter speed everywhere. */
    public static final double LEGS_FACTOR = 0.75;

    /** The item slots in a vehicle's hold: its cargo, rounded up to whole rows of 9, at most a double chest. */
    public static int holdSlots(int cargo) {
        if (cargo <= 0) return 0;
        return Math.min(MAX_HOLD, (cargo + 8) / 9 * 9);
    }

    /** What the vehicle is on. */
    public enum Ground { ROAD, ROUGH, OPEN_SEA, RIVER, AIR }

    /**
     * The share of a design's speed it gets on this ground. Wheels: full on roads, half on rough ground. Legs: the
     * same everywhere (already three-quarters). Land vehicles wade at a quarter; boats on land are beached (a tenth).
     * A boat's sea speed already holds the sail, so rivers use the plain speed instead (see {@link #speedOn}).
     */
    public static double groundFactor(VehicleDesign d, Ground g) {
        boolean sea = d.chassis().domain == VehiclePart.Domain.SEA;
        if (g == Ground.AIR || flies(d)) return 1.0; // an airship hangs from its bag: the ground under it is nothing to it
        if (sea) return g == Ground.OPEN_SEA || g == Ground.RIVER ? 1.0 : 0.1;
        if (g == Ground.OPEN_SEA || g == Ground.RIVER) return 0.25;
        if (d.has(VehiclePart.LEGS)) return 1.0;
        return g == Ground.ROAD ? 1.0 : 0.5;
    }

    /** Blocks a second on this ground. */
    public static double speedOn(VehicleDesign d, Ground g) {
        Stats s = stats(d);
        boolean sea = d.chassis().domain == VehiclePart.Domain.SEA;
        double base = sea && g == Ground.OPEN_SEA ? s.seaSpeed() : s.speed();
        return base * groundFactor(d, g);
    }

    // ---- flight ------------------------------------------------------------------------------------------------

    /** An airship climbs and sinks at up to this (blocks a second), and settles at {@link #SETTLE} with nobody aboard. */
    public static final double CLIMB = 3.0, SETTLE = 1.0;
    /** It flies no higher than this above the ground under it: over any wall, under the clouds. */
    public static final int CEILING = 48;
    /** A crewed airship following its leader on foot holds this far above them. */
    public static final int ESCORT_HEIGHT = 6;

    public static boolean flies(VehicleDesign d) {
        return d.chassis().domain == VehiclePart.Domain.AIR;
    }

    /** How an airship moves for a driver's look: the share of its speed it makes forward, and its climb (blocks a second). */
    public record Flight(double forward, double climb) {}

    /**
     * An airship goes where its driver looks while they drive forward: {@code pitch} is the look in degrees, negative
     * up. Within 10 degrees of level it flies level; past that it climbs or sinks with the look, giving up forward
     * speed for it. Backing up or standing still it hovers. {@code height} is how far it is above the ground.
     */
    public static Flight flight(double pitch, double throttle, double height) {
        if (throttle <= 0) return new Flight(1, 0);
        double a = Math.max(-80, Math.min(80, pitch));
        if (Math.abs(a) < 10) return new Flight(1, 0);
        double climb = -Math.sin(Math.toRadians(a)) * CLIMB;
        if (climb > 0 && height >= CEILING) climb = 0;
        return new Flight(Math.cos(Math.toRadians(a)), climb);
    }

    /** A crewed airship's climb toward the height it should hold, eased so it doesn't bob. */
    public static double climbToward(double want, double now, double height) {
        double climb = Math.max(-CLIMB, Math.min(CLIMB, (want - now) * 0.5));
        return climb > 0 && height >= CEILING ? 0 : climb;
    }

    /** Whether this rider can drive: light chassis anyone; heavy ones a large body unless there's an engine. */
    public static boolean canDrive(VehicleDesign d, double riderHeight) {
        return !stats(d).needsPull() || riderHeight >= LARGE_BODY_HEIGHT;
    }

    // ---- cost -------------------------------------------------------------------------------------------------

    /** Everything the build takes, merged by item or tag, in part order. */
    public static Map<String, Integer> cost(VehicleDesign d) {
        Map<String, Integer> out = new LinkedHashMap<>();
        d.chassis().cost.forEach((k, v) -> out.merge(k, v, Integer::sum));
        for (VehiclePart p : d.parts()) p.cost.forEach((k, v) -> out.merge(k, v, Integer::sum));
        for (VehicleLooks.Placed t : d.looks().trims()) t.trim().cost.forEach((k, v) -> out.merge(k, v, Integer::sum));
        return out;
    }

    // ---- refits -----------------------------------------------------------------------------------------------

    /** How near the Workshop a vehicle must be parked to be refitted. */
    public static final int REFIT_RANGE = 8;

    /**
     * Why a built vehicle can't be refitted to a new design, if it can't (vehicle-design-review.md 3.5): the chassis
     * stays (a new chassis is a new vehicle), the new design must be buildable, and it must change something.
     */
    public static List<String> refitProblems(VehicleDesign from, VehicleDesign to) {
        List<String> out = new ArrayList<>(problems(to));
        if (from.chassis() != to.chassis()) out.add(0, "A refit keeps the chassis. Build a new " + to.chassis().title.toLowerCase() + " instead.");
        else if (from.fitted().equals(to.fitted()) && from.looks().equals(to.looks())) out.add("Nothing to change.");
        return out;
    }

    /**
     * What a refit takes: for each item, what the new design costs beyond what the old one already holds, so only new
     * parts and trims are paid for and nothing comes back for parts taken off (no free swaps, research 4.4).
     */
    public static Map<String, Integer> refitCost(VehicleDesign from, VehicleDesign to) {
        Map<String, Integer> had = cost(from), out = new LinkedHashMap<>();
        cost(to).forEach((k, v) -> {
            int more = v - had.getOrDefault(k, 0);
            if (more > 0) out.put(k, more);
        });
        return out;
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
