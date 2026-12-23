package dev.primordia.core.civ;

import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.sim.Roles;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Job boards (research section 10 fix 2; whistle-orders-design.md "Job boards"): at peace you pay for what you want.
 * A tool hung on a board is one citizen's job, and each guard post is one guard. Once a town has a board, the boards
 * set its job counts in place of the Totem's. A board holds up to {@link #MAX_TOOLS} tools; a pickaxe is a Miner,
 * a note block a Crier, a chest a Hauler and a spyglass a Scout.
 */
public final class JobBoardRules {
    private JobBoardRules() {}

    /** What a hung tool stands for, by kind. */
    public enum Tool { HOE, SWORD, PICKAXE, AXE, EMERALD, NOTE_BLOCK, CHEST, SPYGLASS, SHOVEL }

    /** A board holds up to this many tools (job system step 7); each hung tool is still one paid seat. */
    public static final int MAX_TOOLS = 6;

    public static String role(Tool t) {
        return switch (t) {
            case HOE -> Roles.GATHERER;
            case SWORD -> Roles.HUNTER;
            case AXE -> Roles.BUILDER;
            case PICKAXE -> JobCatalogue.MINER;
            case EMERALD -> Roles.TRADER;
            case NOTE_BLOCK -> JobCatalogue.CRIER;
            case CHEST -> JobCatalogue.HAULER;
            case SPYGLASS -> JobCatalogue.SCOUT;
            case SHOVEL -> Roles.EARTHWORKS;
        };
    }

    /** The jobs boards can set. Guards come from guard posts. */
    public static final java.util.List<String> BOARD_ROLES = java.util.List.of(Roles.GATHERER, Roles.HUNTER, Roles.BUILDER, Roles.TRADER,
            JobCatalogue.MINER, JobCatalogue.CRIER, JobCatalogue.HAULER, JobCatalogue.SCOUT, Roles.EARTHWORKS);
    /** At most this many citizens hold the Earthworks job, however many shovels hang. */
    public static final int MAX_EARTHWORKS = 4;

    /**
     * The town's job counts from its boards' hung tools and its guard posts, or empty while it has no board (the
     * Totem's numbers stand).
     */
    public static Optional<Map<String, Integer>> targets(int boards, Collection<Tool> hung, int guardPosts) {
        if (boards == 0) return Optional.empty();
        Map<String, Integer> out = new LinkedHashMap<>();
        for (String r : BOARD_ROLES) out.put(r, 0);
        for (Tool t : hung) out.merge(role(t), 1, Integer::sum);
        out.put(Roles.GUARD, guardPosts);
        out.put(Roles.EARTHWORKS, Math.min(MAX_EARTHWORKS, out.get(Roles.EARTHWORKS)));
        return Optional.of(out);
    }
}
