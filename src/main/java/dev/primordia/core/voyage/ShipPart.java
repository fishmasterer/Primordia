package dev.primordia.core.voyage;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The ship parts the game's rules ask for by name, each a module of the same id or a tool on the belt (plan section 6): a drive, a tank, a bay, two fittings that work by
 * themselves and a belt of tools the crew uses in flight ({@link BeltRules}), the way a vehicle is built from parts at
 * the Vehicle Workshop. Every part trades one thing for another, so no design is
 * simply the best. Parts with an {@link #unlock} are found on the planets; the rest come with the Launch Pad.
 *
 * <p>Costs are vanilla items, by id, carried to the pad. Names are placeholders.
 */
public enum ShipPart {
    // ---- drives: how far the ship jumps ----
    STAR_DRIVE("star_drive", "Star drive", Slot.DRIVE, 1, 0, 0, 0, 0, 0, "",
            "Level 1: reaches your home star's planets. Comes with the Star Core.", Hull.cost()),
    SPRINT_DRIVE("sprint_drive", "Sprint drive", Slot.DRIVE, 1, 5, 0, 0, -1, 0, "",
            "Level 1: reaches your home star's planets. +5 speed, but it drinks: 1 less energy in the tank.",
            Hull.cost("minecraft:blaze_rod", 4, "minecraft:redstone", 8)),
    FAR_DRIVE("far_drive", "Far drive", Slot.DRIVE, 2, 0, 0, 0, 0, 0, "ring2",
            "Level 2: hops to the nearest stars.", Hull.cost("minecraft:ender_pearl", 4, "minecraft:diamond", 2)),
    DEEP_DRIVE("deep_drive", "Deep drive", Slot.DRIVE, 3, -1, 0, 0, 0, 0, "ring3",
            "Level 3: hops further. -1 speed.", Hull.cost("minecraft:ender_eye", 4, "minecraft:diamond", 4)),
    /** Track B's black holes look for this part by its id. */
    WORMHOLE_KEY("wormhole_key", "Wormhole key", Slot.DRIVE, 3, -3, 0, 0, 0, 0, "ring3",
            "Level 3, and a black hole throws your ship out of its pair instead of holding it. -3 speed.",
            Hull.cost("minecraft:ender_eye", 6, "minecraft:amethyst_shard", 8, "primordia:skyanise", 4)),
    /** The two the heart of the galaxy opens to ({@link DriveLicences}). Each has a cell of its own, so any ship that flew before still makes its longest hop. */
    RIFT_DRIVE("rift_drive", "Rift drive", Slot.DRIVE, 4, -2, 0, 0, 1, 0, "ring4",
            "Level 4: hops far, and is strong enough for the heart of the Gloam's space. +1 energy, -2 speed.",
            Hull.cost("minecraft:ender_eye", 6, "minecraft:diamond", 6, "primordia:emberpepper", 4, "primordia:glowmace", 4)),
    HEART_DRIVE("heart_drive", "Heart drive", Slot.DRIVE, 5, -3, 0, 0, 2, 0, "ring5",
            "Level 5: hops furthest of all, and further than any other in the Gloam's space. +2 energy, -3 speed.",
            Hull.cost("minecraft:ender_eye", 8, "minecraft:netherite_ingot", 1, "primordia:frostclove", 8, "primordia:skyanise", 8)),
    // ---- tanks: how many jumps before you recharge ----
    TANK("tank", "Tank", Slot.TANK, 0, 0, 0, 0, 0, 0, "",
            "The hull's own tank.", Hull.cost()),
    LONG_TANK("long_tank", "Long tank", Slot.TANK, 0, -2, 0, 0, 2, 0, "",
            "+2 energy in two pods under the wings, -2 speed.", Hull.cost("minecraft:copper_ingot", 12, "minecraft:bucket", 2)),
    LIGHT_TANK("light_tank", "Light tank", Slot.TANK, 0, 2, 0, 0, -1, 0, "",
            "+2 speed, 1 less energy. Fine round your home star.", Hull.cost("minecraft:iron_ingot", 4)),
    // ---- bays: what the ship carries ----
    HOLD("hold", "Hold", Slot.BAY, 0, 0, 0, 0, 0, 0, "",
            "The hull's own cargo bay.", Hull.cost()),
    DEEP_HOLD("deep_hold", "Deep hold", Slot.BAY, 0, -2, 18, 0, 0, 0, "",
            "+18 cargo slots in a belly pannier, -2 speed. Runs two lots a day on a colony route.",
            Hull.cost("minecraft:chest", 2, "minecraft:iron_ingot", 6)),
    CABIN("cabin", "Cabin", Slot.BAY, 0, 0, -9, 0, 0, 2, "",
            "+2 seats under a second canopy, 9 fewer cargo slots.", Hull.cost("minecraft:glass", 6, "minecraft:leather", 4)),
    // ---- fittings: two mounts, always working ----
    PLATING("plating", "Hull plating", Slot.TOOL, 0, -1, 0, 30, 0, 0, "",
            "+30 hull, -1 speed.", Hull.cost("minecraft:iron_ingot", 10)),
    AFTERBURNER("afterburner", "Afterburner", Slot.TOOL, 0, 3, 0, -10, 0, 0, "",
            "+3 speed, -10 hull.", Hull.cost("minecraft:blaze_powder", 6, "minecraft:iron_ingot", 4)),
    FUEL_SCOOP("fuel_scoop", "Star scoop", Slot.TOOL, 0, 0, 0, 0, 0, 0, "",
            "Fly above the clouds and it gathers energy: 1 unit a minute.", Hull.cost("minecraft:copper_ingot", 8, "minecraft:hopper", 1)),
    CARGO_MAGNET("cargo_magnet", "Cargo magnet", Slot.TOOL, 0, 0, 0, 0, 0, 0, "",
            "Hover low and it lifts loose items within 6 blocks into the bay.", Hull.cost("minecraft:iron_ingot", 6, "minecraft:redstone", 6)),
    FLOODLIGHT("floodlight", "Floodlight", Slot.TOOL, 0, 0, 0, 0, 0, 0, "",
            "Everyone aboard sees in the dark.", Hull.cost("minecraft:glowstone", 2, "minecraft:glass", 2)),
    // ---- the belt: tools and weapons the crew uses ----
    PULSE_CANNON("pulse_cannon", "Pulse cannon", Slot.BELT, 0, -1, 0, 0, 0, 0, "",
            "Weapon. Hold attack to fire pulses where you aim, up to 40 blocks. -1 speed.",
            Hull.cost("minecraft:blaze_rod", 4, "minecraft:iron_ingot", 8, "minecraft:redstone", 4)),
    WARD_SHIELD("ward_shield", "Ward shield", Slot.BELT, 0, 0, 0, 0, 0, 0, VoidRules.CORSAIR_FIND,
            "Use to raise or lower it. While up its pool, half the hull, takes hits first and refills after 6 quiet seconds. Light weapons drain it fast, slugs and pulses slowly. It mends the hull out of a fight and drains energy. Salvaged from a downed Corsair.",
            Hull.cost("minecraft:amethyst_shard", 6, "minecraft:iron_ingot", 6)),
    SURVEY_SCANNER("survey_scanner", "Survey scanner", Slot.BELT, 0, 0, 0, 0, 0, 0, "",
            "Use to put the camps, cities and marks within 1024 blocks on your consoles, or to survey a creature within 20 blocks as the Survey Lens does.",
            Hull.cost("minecraft:spyglass", 1, "minecraft:copper_ingot", 6)),
    BEAM("beam", "Beam", Slot.BELT, 0, 0, 0, 0, 0, 0, "rank3",
            "Weapon. Hold attack to burn what you aim at within 14 blocks. Strong, short and thirsty.",
            Hull.cost("minecraft:amethyst_shard", 8, "minecraft:redstone", 8, "primordia:emberpepper", 4)),
    SEEKER("seeker", "Seeker", Slot.BELT, 0, 0, 0, 0, 0, 0, "rank3",
            "Weapon. Locks what you aim at within 48 blocks and chases it. Slow to reload.",
            Hull.cost("minecraft:gunpowder", 8, "minecraft:ender_pearl", 1, "primordia:moonsalt", 4)),
    GROUND_BOMB("ground_bomb", "Ground bomb", Slot.BELT, 0, 0, 0, 0, 0, 0, "rank6",
            "Weapon. Drops straight down and hurts creatures and ships within 4 blocks. It leaves the ground whole.",
            Hull.cost("minecraft:tnt", 2, "minecraft:iron_ingot", 6, "primordia:brinepearl", 2)),
    LIFT_BEAM("lift_beam", "Lift beam", Slot.BELT, 0, 0, 0, 0, 0, 0, "",
            "Hold use to lift a creature or loose items from under the ship into the bay. Attack sets the last creature down again.",
            Hull.cost("minecraft:lead", 2, "minecraft:amethyst_shard", 4, "primordia:moonsalt", 4)),
    // ---- climate tools: each pushes one of a planet's gauges, once a day ----
    CLOUD_SEEDER("cloud_seeder", "Cloud seeder", Slot.BELT, 0, 0, 0, 0, 0, 0, "rank3",
            "Use over a planet to gather clouds and rain: its air goes up by 4. Your team can push a planet's air once a day.",
            Hull.cost("minecraft:copper_ingot", 8, "minecraft:water_bucket", 1, "primordia:brinepearl", 4)),
    VAPORISER("vaporiser", "Vaporiser", Slot.BELT, 0, 0, 0, 0, 0, 0, "rank3",
            "Use over a planet to burn off its clouds: its air goes down by 4. Your team can push a planet's air once a day.",
            Hull.cost("minecraft:copper_ingot", 8, "minecraft:blaze_powder", 4, "primordia:emberpepper", 4)),
    EMBER_STRIKE("ember_strike", "Ember strike", Slot.BELT, 0, 0, 0, 0, 0, 0, "rank3",
            "Use over a planet to call down a shower of small meteors: its heat goes up by 4. They harm nothing. Your team can push a planet's heat once a day.",
            Hull.cost("minecraft:magma_block", 8, "minecraft:iron_ingot", 6, "primordia:emberpepper", 4)),
    FROST_COMET("frost_comet", "Frost comet", Slot.BELT, 0, 0, 0, 0, 0, 0, "rank3",
            "Use over a planet to break an ice comet up into snow: its heat goes down by 4. Your team can push a planet's heat once a day.",
            Hull.cost("minecraft:blue_ice", 2, "minecraft:iron_ingot", 6, "primordia:frostclove", 4)),
    // ---- the Kiln's gift ----
    KINDLING("kindling", "Kindling", Slot.BELT, 0, 0, 0, 0, 0, 0, Kindling.FIND,
            "Use over a planet to raise it to Living at once. Your town has 42 uses, for good. Given by the Kiln's forge.",
            Hull.cost("primordia:kiln_fire", 1, "minecraft:gold_ingot", 8, "minecraft:amethyst_shard", 8)),
    // ---- ground tools: these move the planet's own blocks ----
    SHAPER("shaper", "Shaper", Slot.BELT, 0, 0, 0, 0, 0, 0, "rank3",
            "Hold use to shape the ground under the ship. The scroll wheel goes through raise, lower, level and smooth. It reaches further as you rank up.",
            Hull.cost("minecraft:piston", 2, "minecraft:iron_ingot", 6, "primordia:moonsalt", 4)),
    RIVER_LINE("river_line", "River line", Slot.BELT, 0, 0, 0, 0, 0, 0, "rank3",
            "Use at one end of a river, then at the other, up to 64 blocks away. The channel fills from the sea, or from a spring at its higher end.",
            Hull.cost("minecraft:water_bucket", 1, "minecraft:iron_ingot", 6, "primordia:brinepearl", 4)),
    TINTER("tinter", "Tinter", Slot.BELT, 0, 0, 0, 0, 0, 0, "rank3",
            "Hold use to paint the land under the ship with another biome: its grass, water, sky and wild creatures follow. The scroll wheel goes through those the planet's level allows.",
            Hull.cost("minecraft:brush", 1, "minecraft:copper_ingot", 6, "primordia:moonsalt", 4)),
    /** Ship repairs away from a dock. A crippled ship is past it. */
    REPAIR_PACK("repair_pack", "Repair pack", Slot.BELT, 0, 0, 0, 0, 0, 0, "rank3",
            "Use to mend a quarter of the hull anywhere, for 0.9 energy, once in 2 minutes. A crippled ship needs a dock.",
            Hull.cost("minecraft:iron_ingot", 8, "minecraft:copper_ingot", 4, "minecraft:slime_ball", 4)),
    /** The EM weapon (parts-and-flight.md section 3): it stops a ship rather than breaking it. */
    STATIC_LANCE("static_lance", "Static lance", Slot.BELT, 0, 0, 0, 0, 0, 0, "rank3",
            "Weapon. Use to throw a bolt of static at a ship within 32 blocks. It harms no hull and no shield, but knocks power out of the system it strikes for 20 seconds. Stop a Corsair's engines and it gives up its cargo.",
            Hull.cost("minecraft:copper_ingot", 10, "minecraft:lightning_rod", 2, "minecraft:amethyst_shard", 6)),
    /** The late weapon (parts-and-flight.md section 3): long, and as hard on shields as on hulls. */
    PARTICLE_BEAM("particle_beam", "Particle beam", Slot.BELT, 0, 0, 0, 0, 0, 0, "rank6",
            "Weapon. Hold attack to strike what you aim at within 56 blocks, as hard on a shield as on a hull. Slow, and the thirstiest weapon there is.",
            Hull.cost("minecraft:diamond", 2, "minecraft:amethyst_shard", 8, "minecraft:redstone", 12, "primordia:skyanise", 4)),
    // ---- the climate tools for water ----
    RAIN_BRINGER("rain_bringer", "Rain bringer", Slot.BELT, 0, 0, 0, 0, 0, 0, "rank3",
            "Use over a planet to call down a downpour: its water goes up by 4. Your team can push a planet's water once a day.",
            Hull.cost("minecraft:copper_ingot", 8, "minecraft:water_bucket", 2, "primordia:brinepearl", 4)),
    DRY_WIND("dry_wind", "Dry wind", Slot.BELT, 0, 0, 0, 0, 0, 0, "rank3",
            "Use over a planet to blow a hot, dusty wind across it: its water goes down by 4. Your team can push a planet's water once a day.",
            Hull.cost("minecraft:copper_ingot", 8, "minecraft:sand", 16, "primordia:emberpepper", 4)),
    // ---- tools for people and creatures: badges open them, as in Spore (ToolBadges) ----
    SMALL_CHEER_RAY("small_cheer_ray", "Small cheer ray", Slot.BELT, 0, 0, 0, 0, 0, 0, "badge:small_cheer_ray",
            "Use near a Trade Post, a city or a camp to play its people a rainbow and a tune. They like your town a little more, up to 50 from cheer rays and fireworks together.",
            Hull.cost("minecraft:amethyst_shard", 4, "minecraft:glowstone", 2, "minecraft:note_block", 1)),
    CHEER_RAY("cheer_ray", "Cheer ray", Slot.BELT, 0, 0, 0, 0, 0, 0, "badge:cheer_ray",
            "A cheer ray with twice the cheer of a small one.",
            Hull.cost("minecraft:amethyst_shard", 8, "minecraft:glowstone", 4, "minecraft:note_block", 2)),
    GRAND_CHEER_RAY("grand_cheer_ray", "Grand cheer ray", Slot.BELT, 0, 0, 0, 0, 0, 0, "badge:grand_cheer_ray",
            "A cheer ray with four times the cheer of a small one.",
            Hull.cost("minecraft:amethyst_shard", 16, "minecraft:glowstone", 8, "minecraft:note_block", 4, "minecraft:diamond", 1)),
    FIREWORKS("fireworks", "Fireworks", Slot.BELT, 0, 0, 0, 0, 0, 0, "badge:fireworks",
            "Use near a Trade Post, a city or a camp for a show in the sky. Its people like your town a little more, up to 50 from cheer rays and fireworks together.",
            Hull.cost("minecraft:gunpowder", 8, "minecraft:paper", 8, "minecraft:iron_ingot", 2)),
    CROP_CIRCLER("crop_circler", "Crop circler", Slot.BELT, 0, 0, 0, 0, 0, 0, "badge:crop_circler",
            "Use to draw rings of light on the ground under the ship. The people of a city close by come to look, then run. It cuts nothing.",
            Hull.cost("minecraft:copper_ingot", 6, "minecraft:glowstone", 2, "minecraft:wheat", 8)),
    MIND_WIPE("mind_wipe", "Mind wipe", Slot.BELT, 0, 0, 0, 0, 0, 0, "badge:mind_wipe",
            "Use near a Trade Post, a city or a camp to make its people forget what your town stole, whom it took and how it frightened them.",
            Hull.cost("minecraft:amethyst_shard", 6, "minecraft:ender_pearl", 2, "minecraft:copper_ingot", 6)),
    WORLD_WIPE("world_wipe", "World mind wipe", Slot.BELT, 0, 0, 0, 0, 0, 0, "badge:world_wipe",
            "A Mind wipe for every city and camp of the planet at once.",
            Hull.cost("minecraft:amethyst_shard", 12, "minecraft:ender_pearl", 4, "minecraft:diamond", 1)),
    ENLARGER("enlarger", "Enlarger", Slot.BELT, 0, 0, 0, 0, 0, 0, "badge:enlarger",
            "Use on a wild creature to make a giant of it. A planet holds one at a time, one a day. It never works on a people, or on land another town holds.",
            Hull.cost("minecraft:diamond", 2, "minecraft:golden_carrot", 8, "minecraft:amethyst_shard", 8)),
    SPECIES_ENDER("species_ender", "Species ender", Slot.BELT, 0, 0, 0, 0, 0, 0, "badge:species_ender",
            "Use on a wild creature to end its species on that planet, for good. Empires remember it. It never works on a people, or where another town has a colony.",
            Hull.cost("minecraft:wither_rose", 1, "minecraft:iron_ingot", 8, "minecraft:ender_pearl", 2)),
    SPECIES_SHAPER("species_shaper", "Species shaper", Slot.BELT, 0, 0, 0, 0, 0, 0, "badge:species_shaper",
            "Use on a creature of a species you have met, or with one aboard, to make a new species out of it. Up to five of them go into your hold. It costs no DNA.",
            Hull.cost("minecraft:amethyst_shard", 8, "minecraft:egg", 4, "minecraft:copper_ingot", 8)),
    SPECIES_MAKER("species_maker", "Species maker", Slot.BELT, 0, 0, 0, 0, 0, 0, "badge:species_maker",
            "Use to make a new species from a bare body, with every part you have found. Up to five of them go into your hold. It costs no DNA.",
            Hull.cost("minecraft:amethyst_shard", 12, "minecraft:egg", 8, "minecraft:diamond", 1)),
    WORLD_BREAKER("world_breaker", "World breaker", Slot.BELT, 0, 0, 0, 0, 0, 0, "badge:world_breaker",
            "In a star system, look at a planet and hold use for 10 seconds, keeping still. It ends the planet for good and takes one Breaker charge from the bay. It never works where anybody has built, or is.",
            Hull.cost("minecraft:netherite_ingot", 1, "minecraft:diamond", 8, "minecraft:end_crystal", 1));

    /**
     * What a use of this does to the climate of the planet it is used over by what it hits, besides its own work. Most
     * tools leave no mark.
     */
    public SideEffect sideEffect() {
        return switch (this) {
            case PULSE_CANNON -> SideEffect.burns(0.003);
            case BEAM, PARTICLE_BEAM -> SideEffect.burns(0.004);
            case SEEKER -> SideEffect.burns(0.015);
            case GROUND_BOMB -> SideEffect.burns(0.02);
            // Used once a day at most, so each leaves more: a quarter of a point.
            case EMBER_STRIKE -> new SideEffect(new SideEffect.Change(0, 0.25, 0), new SideEffect.Change(0, 0, -0.25), SideEffect.Change.NONE, new SideEffect.Change(0, 0.25, 0));
            case FROST_COMET -> new SideEffect(new SideEffect.Change(0, -0.25, 0), new SideEffect.Change(0, 0, 0.25), SideEffect.Change.NONE, new SideEffect.Change(0, -0.25, 0));
            default -> SideEffect.NONE;
        };
    }

    /**
     * How far using this tool near an empire's post moves that empire's standing with the town: the size of a
     * {@code tool_good} (or, for a climate tool pushing a world away from life, a {@code tool_bad}); below 0 for a
     * tool that only ever harms. Most tools are 0.
     */
    public int standing() {
        return switch (this) {
            case CLOUD_SEEDER, VAPORISER, EMBER_STRIKE, FROST_COMET, RAIN_BRINGER, DRY_WIND -> 2;
            case PULSE_CANNON, BEAM, STATIC_LANCE, PARTICLE_BEAM -> -1;
            case SEEKER, GROUND_BOMB -> -2;
            default -> 0;
        };
    }

    /** How near an empire's post the tool must be used for {@link #standing} to count, in blocks. */
    public int standingReach() {
        return EmpireDeeds.TOOL_REACH;
    }

    /**
     * A tool heard across the galaxy: every empire holding a star within {@link #galacticRadius} of the town's home
     * star feels this ({@code tool_good} above 0, {@code galactic_bad} below). None of today's tools has one; the
     * super weapons will.
     */
    public int galactic() {
        return 0;
    }

    public double galacticRadius() {
        return 0;
    }

    public enum Slot {
        DRIVE("Drive"), TANK("Tank"), BAY("Bay"), TOOL("Fitting"), BELT("Belt");

        public final String title;

        Slot(String title) {
            this.title = title;
        }
    }

    /** A design has this many mounts for fittings. */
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
            case TOOL, BELT -> throw new IllegalArgumentException("a mount and a belt start empty");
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
