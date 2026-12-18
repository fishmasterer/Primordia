package dev.primordia.core.job;

import java.util.Optional;

/**
 * What a tribe builder can fetch for itself (job system step 6, "Builder: then fetch wood and stone"). Wood is real: the
 * builder chops a tree inside the claim, takes its logs and replants it. Stone is not dug: the builder works at a rock
 * face and it stays whole, so the camp is never dug into a pit (Sky's answer to open question 3).
 */
public final class Fetching {
    private Fetching() {}

    public enum Kind { WOOD, STONE }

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

    /** The sapling that replants a tree of this log, or empty if none grows back that way. */
    public static Optional<String> sapling(String log) {
        if (!log.startsWith("minecraft:") || !log.endsWith("_log")) return Optional.empty();
        String wood = log.substring("minecraft:".length(), log.length() - "_log".length());
        if (wood.startsWith("stripped_")) return Optional.empty();
        if (wood.equals("mangrove")) return Optional.of("minecraft:mangrove_propagule");
        return Optional.of("minecraft:" + wood + "_sapling");
    }
}
