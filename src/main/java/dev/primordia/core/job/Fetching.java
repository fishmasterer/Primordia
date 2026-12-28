package dev.primordia.core.job;

import java.util.Optional;

/**
 * What a tribe builder can fetch for itself (job system step 6, "Builder: then fetch wood and stone"). Wood is real: the
 * builder chops a tree inside the claim, takes its logs and replants it. Stone is not dug: the builder works at a rock
 * face and it stays whole, so the camp is never dug into a pit (Sky's answer to open question 3).
 */
public final class Fetching {
    private Fetching() {}

    public enum Kind {
        WOOD, STONE,
        /** Off the sea floor: stone, sand, gravel or clay, whichever lies nearest. */
        BED
    }

    /**
     * One fetch: {@code source} is the log block to chop (empty for any log, or for stone), {@code item} what goes into
     * the stores and {@code per} how many of it a log (or a trip to the rock face) gives.
     */
    public record Want(Kind kind, String source, String item, int per) {}

    /** Planks from a log, as at a crafting table. */
    public static final int PLANKS_PER_LOG = 4;
    /** Stone from one trip to a rock face. */
    public static final int STONE_PER_TRIP = 8;
    /** With nothing to build, builders keep this many logs and cobblestone in the stores, then help out. */
    public static final int STOCK = 32;
    /** At most this many logs come from one tree. */
    public static final int MAX_LOGS = 40;
    /** Ticks of work at a tree or a rock face for a skill-1 builder, before the day's speed-up. */
    public static final int WORK_TICKS = 100;

    /** What fetching gives for a block id the builder waits on, if it can be fetched at all. */
    public static Optional<Want> want(String item) {
        if (!item.startsWith("minecraft:")) return Optional.empty();
        String name = item.substring("minecraft:".length());
        if (name.equals("cobblestone") || name.equals("stone")) return Optional.of(new Want(Kind.STONE, "", item, STONE_PER_TRIP));
        if (name.endsWith("_log")) return Optional.of(new Want(Kind.WOOD, item, item, 1));
        if (name.endsWith("_planks")) {
            String wood = name.substring(0, name.length() - "_planks".length());
            if (wood.equals("bamboo") || wood.equals("crimson") || wood.equals("warped")) return Optional.empty();
            return Optional.of(new Want(Kind.WOOD, "minecraft:" + wood + "_log", item, PLANKS_PER_LOG));
        }
        return Optional.empty();
    }

    /** For the stores, with nothing to build: logs of any tree. */
    public static final Want STOCK_WOOD = new Want(Kind.WOOD, "", "", 1);
    public static final Want STOCK_STONE = new Want(Kind.STONE, "", "minecraft:cobblestone", STONE_PER_TRIP);

    /** What a builder with nothing to build fetches: wood, then stone, while the stores are under {@link #STOCK}. */
    public static Optional<Want> stock(int logs, int cobblestone) {
        if (logs < STOCK) return Optional.of(STOCK_WOOD);
        if (cobblestone < STOCK) return Optional.of(STOCK_STONE);
        return Optional.empty();
    }

    /** What a Builder at a Reef Nest fetches with nothing to build: no tree grows there, so it digs in the bed, which stays whole. */
    public static final Want STOCK_BED = new Want(Kind.BED, "", "", STONE_PER_TRIP);

    /** Everything {@link #fromBed} gives. */
    public static final java.util.List<String> BED_ITEMS = java.util.List.of("minecraft:sand", "minecraft:red_sand", "minecraft:gravel", "minecraft:clay_ball", "minecraft:cobblestone");

    /** That, while the stores hold less than {@link #STOCK} of it. */
    public static Optional<Want> reefStock(int fromBed) {
        return fromBed < STOCK ? Optional.of(STOCK_BED) : Optional.empty();
    }

    /** What digging in a block of the sea floor gives, or empty for a block nothing is dug from. */
    public static Optional<String> fromBed(String block) {
        return Optional.ofNullable(switch (block) {
            case "minecraft:sand", "minecraft:red_sand", "minecraft:gravel" -> block;
            case "minecraft:clay" -> "minecraft:clay_ball";
            case "minecraft:stone", "minecraft:cobblestone", "minecraft:andesite", "minecraft:diorite", "minecraft:granite" -> "minecraft:cobblestone";
            default -> null;
        });
    }

    /** The sapling that replants a tree of this log, or empty if none grows back that way. */
    public static Optional<String> sapling(String log) {
        if (!log.startsWith("minecraft:") || !log.endsWith("_log")) return Optional.empty();
        String wood = log.substring("minecraft:".length(), log.length() - "_log".length());
        if (wood.startsWith("stripped_")) return Optional.empty();
        if (wood.equals("mangrove")) return Optional.of("minecraft:mangrove_propagule");
        return Optional.of("minecraft:" + wood + "_sapling");
    }
}
