package dev.primordia.core.civ;

import dev.primordia.core.civ.folk.Trade;
import dev.primordia.core.work.Blueprint;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Levels 2 and 3 of a town's buildings: iron, then diamond. Ours, on top of Spore's rule that a city grows by adding
 * buildings: a raised building does more on the same plot. Each level adds half of what the building does at level 1,
 * so a House holds 4, 6, then 8.
 *
 * <p>A level is part of the blueprint id a work order names: {@code "primordia:town_watchtower/l2"}. What a level looks
 * like is made from the level 1 blueprint, whatever its kind, look or storeys ({@link #dress}).
 */
public final class BuildingLevels {
    private BuildingLevels() {}

    public static final int MAX = 3;
    /** The town levels whose bell is rung with iron and with diamond: a building may reach level 2 and 3 from there. */
    private static final int IRON_TOWN = 3, DIAMOND_TOWN = 5;
    /** What a level puts round the foot of a building: stone cut to size, then a course of sea green over it. Nothing worth mining. */
    static final String FOOTING = "minecraft:polished_andesite", COURSE = "minecraft:prismarine_bricks";

    /** Whether a kind has levels: every building that does something and can be built again. A decoration, the Spire and the Shaper's Hall have one. */
    public static boolean has(TownBuilding kind) {
        return !kind.civic() && !kind.unique();
    }

    public static int clamp(TownBuilding kind, int level) {
        return has(kind) ? Math.max(1, Math.min(MAX, level)) : 1;
    }

    /** How much a building of this level does, as a share of level 1. */
    public static double factor(int level) {
        return 1 + LevelTuning.now().more() * (level - 1);
    }

    // ---- blueprint ids ------------------------------------------------------------------------------------------

    /** The id of a building's blueprint at a level; level 1 keeps the id it always had. */
    public static String id(String blueprint, int level) {
        return level <= 1 ? baseOf(blueprint) : baseOf(blueprint) + "/l" + Math.min(MAX, level);
    }

    /** The level a blueprint id names. */
    public static int levelOf(String blueprint) {
        for (int l = 2; l <= MAX; l++) if (blueprint != null && blueprint.startsWith("primordia:town_") && blueprint.endsWith("/l" + l)) return l;
        return 1;
    }

    /** The same blueprint at level 1. */
    public static String baseOf(String blueprint) {
        return levelOf(blueprint) == 1 ? blueprint : blueprint.substring(0, blueprint.length() - 3);
    }

    // ---- the price ----------------------------------------------------------------------------------------------

    /**
     * What a building's next level takes.
     *
     * @param town  the town level it needs
     * @param item  carried by whoever asks for it, as the bell's is; the rest comes from the stockpile
     */
    public record Cost(int level, int town, String item, int items, int materials, int money) {}

    /** The price of the level after {@code level}; empty at the top, and for a kind with no levels. */
    public static Optional<Cost> next(TownBuilding kind, int level) {
        if (!has(kind) || level >= MAX) return Optional.empty();
        LevelTuning t = LevelTuning.now();
        boolean iron = level < 2;
        int town = iron ? IRON_TOWN : DIAMOND_TOWN;
        double share = iron ? t.price2() : t.price3();
        return Optional.of(new Cost(level + 1, town, TownLevel.costOf(town).orElseThrow().item(), iron ? t.iron() : t.diamonds(),
                (int) Math.ceil(kind.materials * share), (int) Math.ceil(kind.money() * share)));
    }

    /** The highest level a building may stand at in a town of this level. */
    public static int most(TownBuilding kind, int townLevel) {
        return clamp(kind, townLevel >= DIAMOND_TOWN ? 3 : townLevel >= IRON_TOWN ? 2 : 1);
    }

    /** What a building of a kind gives at a level, in a few words. */
    public static String gives(TownBuilding kind, int level) {
        double f = factor(level);
        int earns = LevelTuning.now().earns() * (level - 1);
        return switch (kind) {
            case HOUSE -> "Room for " + TownEffects.citizens(level) + " citizens";
            case GRANARY -> "Food store x" + number(1 + f) + trade(level, ", and " + Trade.FEEDS + " who bring food in eat nothing from it");
            case WATCHTOWER -> "Shoots " + TownEffects.towerRange(level) + " blocks" + (level >= MAX ? ", and warns of raids 2 days earlier" : "");
            case BARRACKS -> TownEffects.guards(level) + " guard posts" + (level == dev.primordia.core.civ.war.CaptiveRules.JAIL_LEVEL ? ", and a Jail for " + dev.primordia.core.civ.war.CaptiveRules.JAIL + " captives" : "");
            case MARKET -> "Earns " + CivTuning.money(earns + (level >= MAX ? Trade.STALL_MONEY : 0)) + " money a day";
            case WORKSHOP -> "Earns " + CivTuning.money(earns) + " money a day" + trade(level, ", and buildings near it mend by themselves");
            case TEMPLE -> "Entertains " + (int) (dev.primordia.core.civ.mood.MoodValue.LEISURE_CITIZENS.get() * f) + " citizens" + trade(level, ", and the wounded mend faster");
            case PLAYHOUSE -> "Entertains " + (int) (dev.primordia.core.civ.mood.MoodValue.LEISURE_CITIZENS.get() * (f + (level >= MAX ? Trade.CHEER_LEISURE : 0))) + " citizens";
            case WORKS -> "Jobs for " + (int) (dev.primordia.core.civ.mood.MoodValue.WORKS_WORKERS.get() * f) + " citizens, x" + number(f) + " pay beside a House" + trade(level, ", and miners bring twice the coal and iron");
            default -> "";
        };
    }

    /** What the best of a building adds to its trade ({@link Trade}). */
    private static String trade(int level, String more) {
        return level >= MAX ? more : "";
    }

    private static String number(double n) {
        return n == Math.rint(n) ? String.valueOf((int) n) : String.valueOf(Math.round(n * 100) / 100.0);
    }

    // ---- the look -----------------------------------------------------------------------------------------------

    /**
     * A level 1 blueprint at a level: the same building block for block, but for the lowest course of its outer wall, cut
     * stone from level 2, and the course over it, sea green at level 3. No block is added or taken away, so whatever fits the
     * building fits its levels.
     */
    public static Blueprint dress(Blueprint base, int level) {
        return dress(base, level, 0);
    }

    /** The same for the building with this level 1 id: one on piles in the marsh has its lowest course over them. */
    public static Blueprint dress(String id, Blueprint base, int level) {
        boolean piles = TownForms.parse(id).flatMap(f -> Land.named(TownForms.landOf(f.palette()))).filter(Land::marsh).isPresent();
        return dress(base, level, piles ? LandShapes.LIFT : 0);
    }

    private static Blueprint dress(Blueprint base, int level, int lift) {
        if (level <= 1) return base;
        int foot = 1 - base.anchor()[1] + lift;
        Set<Long> footing = outer(base, foot), course = level >= MAX ? outer(base, foot + 1) : Set.of();
        return base.withBlocks(base.name() + ", level " + level, p ->
                p.y() == foot && footing.contains(key(p.x(), p.z())) ? FOOTING : p.y() == foot + 1 && course.contains(key(p.x(), p.z())) ? COURSE : p.block());
    }

    /** The full blocks of a layer that can be seen from outside it. */
    private static Set<Long> outer(Blueprint bp, int y) {
        Map<Long, String> at = new HashMap<>();
        int x0 = -bp.anchor()[0] - 1, z0 = -bp.anchor()[2] - 1, x1 = x0 + bp.sizeX() + 1, z1 = z0 + bp.sizeZ() + 1;
        for (Blueprint.Placement p : bp.cells()) if (p.y() == y && !p.isAir()) at.put(key(p.x(), p.z()), p.id());
        Set<Long> seen = new HashSet<>(), out = new HashSet<>();
        Deque<int[]> open = new ArrayDeque<>(List.of(new int[] {x0, z0}));
        seen.add(key(x0, z0));
        while (!open.isEmpty()) {
            int[] c = open.pop();
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int x = c[0] + d[0], z = c[1] + d[1];
                if (x < x0 || z < z0 || x > x1 || z > z1) continue;
                String block = at.get(key(x, z));
                if (block == null) {
                    if (seen.add(key(x, z))) open.push(new int[] {x, z});
                } else if (wall(block)) out.add(key(x, z));
            }
        }
        return out;
    }

    private static final List<String> WALLS = List.of("_planks", "_log", "_wood", "bricks", "stone", "cobblestone", "andesite", "diorite", "granite", "deepslate",
            "_tiles", "calcite", "tuff", "basalt", "terracotta", "concrete", "quartz", "quartz_block", "pillar");

    /** Whether a block is one walls are made of: a full cube with nothing to it. */
    private static boolean wall(String id) {
        String path = id.substring(id.indexOf(':') + 1);
        if (path.equals("grindstone") || path.equals("glowstone") || path.equals("lodestone") || path.equals("redstone")) return false;
        for (String w : WALLS) if (path.endsWith(w)) return true;
        return false;
    }

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }
}
