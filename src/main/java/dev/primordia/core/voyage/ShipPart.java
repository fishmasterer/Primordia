package dev.primordia.core.voyage;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * What goes in a ship's slots besides its hull (plan section 6): a drive, a tank, a bay and two tool mounts, the way
 * a vehicle is built from parts at the Vehicle Workshop. Every part trades one thing for another, so no design is
 * simply the best. Parts with an {@link #unlock} are found on the planets; the rest come with the Launch Pad.
 *
 * <p>Costs are vanilla items, by id, carried to the pad. Names are placeholders.
 */
public enum ShipPart {
    // ---- drives: how far the ship jumps ----
    STAR_DRIVE("star_drive", "Star drive", Slot.DRIVE, 1, 0, 0, 0, 0, 0, "",
            "Reaches the first ring. Comes with the Star Core.", Hull.cost()),
    SPRINT_DRIVE("sprint_drive", "Sprint drive", Slot.DRIVE, 1, 5, 0, 0, -1, 0, "",
            "Reaches the first ring. +5 speed, but it drinks: 1 less fuel in the tank.",
            Hull.cost("minecraft:blaze_rod", 4, "minecraft:redstone", 8)),
    FAR_DRIVE("far_drive", "Far drive", Slot.DRIVE, 2, 0, 0, 0, 0, 0, "ring2",
            "Reaches the second ring.", Hull.cost("minecraft:ender_pearl", 4, "minecraft:diamond", 2)),
    DEEP_DRIVE("deep_drive", "Deep drive", Slot.DRIVE, 3, -1, 0, 0, 0, 0, "ring3",
            "Reaches the third ring. -1 speed.", Hull.cost("minecraft:ender_eye", 4, "minecraft:diamond", 4)),
    // ---- tanks: how many jumps before you refuel ----
    TANK("tank", "Tank", Slot.TANK, 0, 0, 0, 0, 0, 0, "",
            "The hull's own tank.", Hull.cost()),
    LONG_TANK("long_tank", "Long tank", Slot.TANK, 0, -2, 0, 0, 2, 0, "",
            "+2 fuel in two pods under the wings, -2 speed.", Hull.cost("minecraft:copper_ingot", 12, "minecraft:bucket", 2)),
    LIGHT_TANK("light_tank", "Light tank", Slot.TANK, 0, 2, 0, 0, -1, 0, "",
            "+2 speed, 1 less fuel. Fine for the first ring.", Hull.cost("minecraft:iron_ingot", 4)),
    // ---- bays: what the ship carries ----
    HOLD("hold", "Hold", Slot.BAY, 0, 0, 0, 0, 0, 0, "",
            "The hull's own cargo bay.", Hull.cost()),
    DEEP_HOLD("deep_hold", "Deep hold", Slot.BAY, 0, -2, 18, 0, 0, 0, "",
            "+18 cargo slots in a belly pannier, -2 speed. Runs two lots a day on a colony route.",
            Hull.cost("minecraft:chest", 2, "minecraft:iron_ingot", 6)),
    CABIN("cabin", "Cabin", Slot.BAY, 0, 0, -9, 0, 0, 2, "",
            "+2 seats under a second canopy, 9 fewer cargo slots.", Hull.cost("minecraft:glass", 6, "minecraft:leather", 4)),
    // ---- tools: two mounts ----
    PLATING("plating", "Hull plating", Slot.TOOL, 0, -1, 0, 30, 0, 0, "",
            "+30 hull, -1 speed.", Hull.cost("minecraft:iron_ingot", 10)),
    AFTERBURNER("afterburner", "Afterburner", Slot.TOOL, 0, 3, 0, -10, 0, 0, "",
            "+3 speed, -10 hull.", Hull.cost("minecraft:blaze_powder", 6, "minecraft:iron_ingot", 4)),
    FUEL_SCOOP("fuel_scoop", "Fuel scoop", Slot.TOOL, 0, 0, 0, 0, 0, 0, "",
            "Fly above the clouds and it gathers fuel: 1 unit a minute.", Hull.cost("minecraft:copper_ingot", 8, "minecraft:hopper", 1)),
    CARGO_MAGNET("cargo_magnet", "Cargo magnet", Slot.TOOL, 0, 0, 0, 0, 0, 0, "",
            "Hover low and it lifts loose items within 6 blocks into the bay.", Hull.cost("minecraft:iron_ingot", 6, "minecraft:redstone", 6)),
    FLOODLIGHT("floodlight", "Floodlight", Slot.TOOL, 0, 0, 0, 0, 0, 0, "",
            "Everyone aboard sees in the dark.", Hull.cost("minecraft:glowstone", 2, "minecraft:glass", 2)),
    PULSE_CANNON("pulse_cannon", "Pulse cannon", Slot.TOOL, 0, -1, 0, 0, 0, 0, "",
            "With a pilot aboard, fires at the nearest Corsair or hostile creature within 24 blocks. -1 speed.",
            Hull.cost("minecraft:blaze_rod", 4, "minecraft:iron_ingot", 8, "minecraft:redstone", 4)),
    WARD_SHIELD("ward_shield", "Ward shield", Slot.TOOL, 0, 0, 0, 0, 0, 0, VoidRules.CORSAIR_FIND,
            "Takes half off every hit, and mends the hull out of a fight. Salvaged from a downed Corsair.",
            Hull.cost("minecraft:amethyst_shard", 6, "minecraft:iron_ingot", 6)),
    SURVEY_SCANNER("survey_scanner", "Survey scanner", Slot.TOOL, 0, 0, 0, 0, 0, 0, "",
            "Surveys the planet's creatures within 20 blocks for the pilot's journal, as the Survey Lens does.",
            Hull.cost("minecraft:spyglass", 1, "minecraft:copper_ingot", 6)),
    // ---- an empire's own part: its gift for the last of its three favours (FavourRules) ----
    FACTORS_HOLD("factors_hold", "Factor's hold", Slot.BAY, 0, 0, 18, 0, 0, 0, "envoy_trader",
            "+18 cargo slots with no speed lost. A Trader empire's gift for its three favours.",
            Hull.cost("minecraft:chest", 2, "minecraft:gold_ingot", 6)),
    RAM_PROW("ram_prow", "Ram prow", Slot.TOOL, 0, 1, 0, 25, 0, 0, "envoy_warlike",
            "+25 hull and +1 speed. A Warlike empire's gift for its three favours.",
            Hull.cost("minecraft:iron_block", 2, "minecraft:blaze_rod", 2)),
    PILGRIM_TANK("pilgrim_tank", "Pilgrim tank", Slot.TANK, 0, 1, 0, 0, 1, 0, "envoy_devout",
            "+1 fuel and +1 speed. A Devout empire's gift for its three favours.",
            Hull.cost("minecraft:amethyst_shard", 6, "minecraft:copper_ingot", 6)),
    LATTICE_FRAME("lattice_frame", "Lattice frame", Slot.TOOL, 0, 0, 9, 15, 0, 0, "envoy_builder",
            "+15 hull and +9 cargo slots. A Builder empire's gift for its three favours.",
            Hull.cost("minecraft:iron_ingot", 8, "minecraft:copper_ingot", 8));

    public enum Slot {
        DRIVE("Drive"), TANK("Tank"), BAY("Bay"), TOOL("Tool");

        public final String title;

        Slot(String title) {
            this.title = title;
        }
    }

    /** A design has this many tool mounts. */
    public static final int TOOL_MOUNTS = 2;

    public final String id, title, description;
    public final Slot slot;
    /** Drives: the outermost ring it reaches. */
    public final int ring;
    /** Changes to the hull's numbers. */
    public final int speed, cargo, hull, tank, seats;
    /** The find that makes it available ({@code Voyage.Data}'s found set), or "" for a part every pad has. */
    public final String unlock;
    public final Map<String, Integer> cost;

    ShipPart(String id, String title, Slot slot, int ring, int speed, int cargo, int hull, int tank, int seats, String unlock,
             String description, Map<String, Integer> cost) {
        this.id = id;
        this.title = title;
        this.slot = slot;
        this.ring = ring;
        this.speed = speed;
        this.cargo = cargo;
        this.hull = hull;
        this.tank = tank;
        this.seats = seats;
        this.unlock = unlock;
        this.description = description;
        this.cost = cost;
    }

    /** The part a slot holds when nothing was chosen. */
    public static ShipPart standard(Slot s) {
        return switch (s) {
            case DRIVE -> STAR_DRIVE;
            case TANK -> TANK;
            case BAY -> HOLD;
            case TOOL -> throw new IllegalArgumentException("a tool mount starts empty");
        };
    }

    public static List<ShipPart> of(Slot s) {
        return java.util.Arrays.stream(values()).filter(p -> p.slot == s).toList();
    }

    public static Optional<ShipPart> byId(String id) {
        for (ShipPart p : values()) if (p.id.equals(id)) return Optional.of(p);
        return Optional.empty();
    }
}
