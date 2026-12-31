package dev.primordia.core.civ.vehicle;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The first vehicle release's parts, land and sea (civilization-stage-research.md section 9.6, with the ram and
 * catapult jobs from civilization-win-routes.md 4.3). Parts set every stat; looks ({@link VehicleLooks}) set none.
 *
 * <p>Speeds are blocks a second against vanilla: sprinting 5.6, a boat 8, a horse about 9.5. Cargo vehicles stay at
 * {@link VehicleRules#CARGO_SPEED_CAP} or under off a road, so vanilla stays the best way to travel alone.
 *
 * <p>Costs are vanilla items, by id or {@code #tag}, carried to the Vehicle Workshop in person.
 */
public enum VehiclePart {
    // ---- chassis ----
    CART("cart", "Cart", Kind.CHASSIS, Domain.LAND, Tier.WOOD, 6, 8, 20,
            "Light land chassis. Any body can steer it.", cost("#minecraft:planks", 16, "minecraft:stick", 8)),
    WAGON("wagon", "Wagon", Kind.CHASSIS, Domain.LAND, Tier.IRON, 4, 24, 40,
            "Heavy land chassis. Needs a large body or a Spring engine to pull it.", cost("#minecraft:planks", 24, "minecraft:iron_ingot", 6)),
    SKIFF("skiff", "Skiff", Kind.CHASSIS, Domain.SEA, Tier.WOOD, 8, 6, 20,
            "Light boat.", cost("#minecraft:planks", 20)),
    BARGE("barge", "Barge", Kind.CHASSIS, Domain.SEA, Tier.COPPER, 4, 32, 40,
            "Heavy boat. Needs a large body or a Spring engine to move it.", cost("#minecraft:planks", 24, "minecraft:copper_ingot", 12)),
    // ---- motion ----
    WHEELS("wheels", "Wheels", Kind.MOTION, Domain.LAND, Tier.WOOD, 0, 0, 0,
            "2 faster on paths and roads, a little slower on rough ground.", cost("#minecraft:planks", 4, "minecraft:stick", 4)),
    LEGS("legs", "Legs", Kind.MOTION, Domain.LAND, Tier.IRON, 0, 0, 0,
            "Steps up a block and ignores the ground, at nine-tenths speed.", cost("minecraft:iron_ingot", 6)),
    SAIL("sail", "Sail", Kind.MOTION, Domain.SEA, Tier.WOOD, 0, 0, 0,
            "+2 speed at sea, nothing in rivers. Carries your crest.", cost("#minecraft:wool", 6, "minecraft:stick", 4)),
    OARS("oars", "Oars", Kind.MOTION, Domain.SEA, Tier.COPPER, 0, 0, 0,
            "Steady speed anywhere on water. Takes a crew seat.", cost("minecraft:copper_ingot", 6, "minecraft:stick", 4)),
    // ---- jobs ----
    CARGO_CRATE("cargo_crate", "Cargo crate", Kind.JOB, Domain.ANY, Tier.WOOD, 0, 8, 0,
            "+8 cargo. A vehicle with crates tops out at 6 speed, or 10 on a road.", cost("minecraft:chest", 2)),
    BANNER_MAST("banner_mast", "Banner mast", Kind.JOB, Domain.ANY, Tier.COPPER, 0, 0, 0,
            "Parked within 64 blocks of a city, +3 loyalty a day there. Carries your crest.", cost("minecraft:copper_ingot", 4, "#minecraft:banners", 1)),
    RAM("ram", "Ram", Kind.JOB, Domain.ANY, Tier.IRON, 0, 0, 10,
            "Breaks a city gate, a blow every 2 seconds; stone takes twice as many. It must touch the gate, or from a boat the harbour chain.", cost("#minecraft:logs", 4, "minecraft:iron_ingot", 8)),
    CATAPULT("catapult", "Catapult", Kind.JOB, Domain.LAND, Tier.REDSTONE, 0, 0, 0,
            "Parked and crewed, it lobs at wall posts within 16 blocks: each hit makes the guard there duck for 8 seconds.",
            cost("#minecraft:logs", 4, "minecraft:redstone", 8, "minecraft:string", 6)),
    BOLT_THROWER("bolt_thrower", "Bolt thrower", Kind.JOB, Domain.LAND, Tier.IRON, 0, 0, 0,
            "Crewed, it shoots a bolt every 3 seconds at guards and enemy vehicles within 20 blocks. Ride along and it shoots where you look.",
            cost("#minecraft:logs", 2, "minecraft:iron_ingot", 6, "minecraft:string", 6)),
    SIEGE_TOWER("siege_tower", "Siege tower", Kind.JOB, Domain.LAND, Tier.IRON, 0, 0, 10,
            "Needs a wagon. Parked against a city's wall in an assault, use it to climb over with your party to that side's gate winch.",
            cost("#minecraft:logs", 12, "minecraft:iron_ingot", 4, "minecraft:ladder", 8)),
    // ---- extras ----
    SPRING_ENGINE("spring_engine", "Spring engine", Kind.EXTRA, Domain.ANY, Tier.REDSTONE, 0, 0, 0,
            "Lets any body drive a heavy chassis.", cost("minecraft:redstone", 12, "minecraft:iron_ingot", 4, "minecraft:piston", 1)),
    IRON_PLATING("iron_plating", "Iron plating", Kind.EXTRA, Domain.ANY, Tier.IRON, -1, 0, 20,
            "+20 hull, -1 speed. Takes 40% less damage from the way it faces: the front (crew at a gate) or the sides (wall archers).",
            cost("minecraft:iron_ingot", 10)),
    DIAMOND_PLATING("diamond_plating", "Diamond plating", Kind.EXTRA, Domain.ANY, Tier.DIAMOND, -1, 0, 40,
            "+40 hull, -1 speed. Takes 60% less damage from the way it faces: the front (crew at a gate) or the sides (wall archers).",
            cost("minecraft:diamond", 4));

    public enum Kind { CHASSIS, MOTION, JOB, EXTRA }

    public enum Domain {
        LAND, SEA, /** Only vehicles built from parts fly ({@link FrameStats#domain}). */ AIR, ANY;

        public boolean fits(Domain chassis) {
            return this == ANY || this == chassis;
        }
    }

    /** The material tier, shown on the part. */
    public enum Tier { WOOD, COPPER, IRON, REDSTONE, DIAMOND }

    public final String id, title, description;
    public final Kind kind;
    public final Domain domain;
    public final Tier tier;
    /** Chassis: base speed (blocks a second). Others: a change to it. */
    public final int speed;
    public final int cargo, hull;
    /** Item id or {@code #tag} to count, in a fixed order. */
    public final Map<String, Integer> cost;

    VehiclePart(String id, String title, Kind kind, Domain domain, Tier tier, int speed, int cargo, int hull,
                String description, Map<String, Integer> cost) {
        this.id = id;
        this.title = title;
        this.kind = kind;
        this.domain = domain;
        this.tier = tier;
        this.speed = speed;
        this.cargo = cargo;
        this.hull = hull;
        this.description = description;
        this.cost = cost;
    }

    /** The mounts this part can sit on, best first (where it goes when none is chosen). */
    public java.util.List<Mount> mounts() {
        return switch (this) {
            case CART, WAGON, SKIFF, BARGE -> java.util.List.of();
            case WHEELS, LEGS -> java.util.List.of(Mount.UNDER);
            case SAIL, BANNER_MAST -> java.util.List.of(Mount.MAST);
            case OARS -> java.util.List.of(Mount.SIDES);
            case CARGO_CRATE, SPRING_ENGINE -> java.util.List.of(Mount.DECK, Mount.REAR);
            case RAM, SIEGE_TOWER -> java.util.List.of(Mount.FRONT);
            case CATAPULT, BOLT_THROWER -> java.util.List.of(Mount.DECK);
            case IRON_PLATING, DIAMOND_PLATING -> java.util.List.of(Mount.SIDES, Mount.FRONT);
        };
    }

    public boolean plating() {
        return this == IRON_PLATING || this == DIAMOND_PLATING;
    }

    /** The jobs a vehicle does in a siege; it has one of them at most. */
    public boolean siegeJob() {
        return this == RAM || this == CATAPULT || this == BOLT_THROWER || this == SIEGE_TOWER;
    }

    public boolean chassis() {
        return kind == Kind.CHASSIS;
    }

    /** Heavy chassis: 4 part slots, 4 seats, 4 minutes to build. */
    public boolean heavy() {
        return this == WAGON || this == BARGE;
    }

    public static java.util.Optional<VehiclePart> byId(String id) {
        for (VehiclePart p : values()) if (p.id.equals(id)) return java.util.Optional.of(p);
        return java.util.Optional.empty();
    }

    static Map<String, Integer> cost(Object... kv) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (Integer) kv[i + 1]);
        return java.util.Collections.unmodifiableMap(m);
    }
}
