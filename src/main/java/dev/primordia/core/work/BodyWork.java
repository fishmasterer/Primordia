package dev.primordia.core.work;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.companion.CompanionRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.part.PartTiers;

import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The body is the first tool: what a player's own body does to a block when the hand holds no tool (docs/body-work.md). Claws dig, jaws
 * gnaw, blades cut and horns break stone, each as fast as the tool of that work. Which blocks a kind of work is for, and the events, are in
 * {@code neoforge/form/BareWork}.
 */
public final class BodyWork {
    private BodyWork() {}

    /** What a part can do to blocks, from the JSON {@code "work"} list of its file. */
    public enum Kind {
        /** What a shovel is for. */ EARTH,
        /** What an axe is for. */ WOOD,
        /** What a hoe, shears or a sword cut fast. */ PLANTS,
        /** What a pickaxe is for. */ STONE,
        /** Eating grass and leaves off the ground ({@link Grazing}). No block is for it, so it breaks none faster. */ GRAZE;

        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }

        public static Optional<Kind> parse(String id) {
            for (Kind k : values()) if (k.id().equals(id)) return Optional.of(k);
            return Optional.empty();
        }

        /** The kinds these ids name; an unknown one is left out. */
        public static Set<Kind> parse(Collection<String> ids) {
            Set<Kind> out = EnumSet.noneOf(Kind.class);
            for (String id : ids) parse(id).ifPresent(out::add);
            return out;
        }
    }

    /** What the body works with: how it moves while it does (a tail or a foot has no movement of its own yet). */
    public enum With { ARMS, HEAD, OTHER }

    /** Hunger for each block the body broke as its own tool, on top of Minecraft's 0.005 a block. */
    public static final float EXHAUSTION = 0.02f;

    /** The best material a body works like: 1 wood, 2 stone, 3 iron. */
    public static final int BEST = 3;
    /** How fast Minecraft's wooden, stone and iron tools break the blocks they are for. */
    private static final double[] SPEED = {2, 4, 6};

    /** How fast a part of this tier works. A tier IV part is as fast as a tier III one. */
    public static double speed(int tier) { return SPEED[Math.max(1, Math.min(BEST, tier)) - 1]; }

    /**
     * What a body can do, each with the material it works like, 1 to {@link #BEST}: the highest tier among its parts for that work.
     * Claws that dig always dug like a stone shovel, so they do from tier I.
     */
    public static Map<Kind, Integer> of(Genome g, PartLookup parts) {
        Map<Kind, Integer> out = new EnumMap<>(Kind.class);
        for (var p : g.parts()) parts.get(p.partId()).ifPresent(d -> d.work().forEach(k -> out.merge(k, material(d, k), Math::max)));
        return out;
    }

    static int material(PartDefinition d, Kind k) {
        int tier = Math.min(BEST, PartTiers.tierOf(d.id()));
        return k == Kind.EARTH && d.abilities().contains(Abilities.DIG) ? Math.max(2, tier) : tier;
    }

    /** The work this body would do on a block that is for these kinds: the one it is best at, or empty if it has no part for it. */
    public static Optional<Kind> best(Map<Kind, Integer> body, Set<Kind> block) {
        return block.stream().filter(body::containsKey).max(java.util.Comparator.comparingInt(body::get));
    }

    /**
     * Mining speed multiplier of a body: {@link CompanionRules#mineSpeed} as ever, or its part's work where that is faster. The two never add up,
     * and a tool in the hand does the work itself.
     *
     * @param dig   the body has the dig ability
     * @param block the kinds of work this block is for
     */
    public static double mineSpeed(boolean hasGraspers, boolean holdingTool, double attack, boolean dig, Map<Kind, Integer> body, Set<Kind> block) {
        double plain = CompanionRules.mineSpeed(hasGraspers, holdingTool, attack, dig, block.contains(Kind.EARTH));
        if (holdingTool) return plain;
        return Math.max(plain, best(body, block).map(k -> speed(body.get(k))).orElse(0.0));
    }

    /**
     * Whether the body gets what this block drops to the right tool. Its parts are worth a stone tool in this at every tier, so gold, diamonds,
     * redstone and obsidian still take a crafted pickaxe.
     *
     * @param aboveStone a stone tool would get nothing from it
     */
    public static boolean harvests(boolean holdingTool, Map<Kind, Integer> body, Set<Kind> block, boolean aboveStone) {
        return !holdingTool && !aboveStone && best(body, block).isPresent();
    }

    /** A body this tall breaks the block above with the one it works on, and can follow its own tunnel. */
    public static final double TALL = 2.0;

    /**
     * Whether the block above goes too when a body breaks one bare by its own work.
     *
     * @param height   how tall the body stands, as drawn
     * @param first    how hard the block it broke was: what breaks at a touch has 0
     * @param above    how hard the one above is
     * @param sameWork the one above is for the same work
     * @param harvests the body gets what it drops
     */
    public static boolean takesAbove(double height, float first, float above, boolean sameWork, boolean harvests) {
        return height >= TALL && first > 0 && above > 0 && above <= first && sameWork && harvests;
    }

    /** What the body does this work with: the arms if they are as good at it as the rest. */
    public static With with(Genome g, PartLookup parts, Kind kind) {
        int top = 0;
        With with = With.OTHER;
        for (var p : g.parts()) {
            PartDefinition d = parts.get(p.partId()).orElse(null);
            if (d == null || !d.work().contains(kind)) continue;
            int tier = material(d, kind);
            With w = d.slot().is(PartSlot.ARM) ? With.ARMS : d.slot().is(PartSlot.MOUTH) || d.slot().is(PartSlot.DETAIL) && !d.abilities().contains(Abilities.TAIL_SWIPE) ? With.HEAD : With.OTHER;
            if (tier > top || tier == top && w.ordinal() < with.ordinal()) {
                top = tier;
                with = w;
            }
        }
        return with;
    }
}
