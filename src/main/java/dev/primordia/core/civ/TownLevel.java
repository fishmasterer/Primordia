package dev.primordia.core.civ;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Town levels 0 to 5 and what ringing the Town Hall's bell costs (civilization-stage-research.md section 9.2: "Town
 * level 1 to 5 is the material tier (wood, copper, iron, redstone, diamond). A level needs cheer plus that tier's
 * vanilla material in the Town Chest (for example 16 copper ingots)"). A town starts at level 0 when founded.
 *
 * <p>The tier material is carried to the bell in person (section 13.3: ringing the bell to level up needs you
 * there), the stockpile pays the rest, and from level 2 the town's cheer, which its citizens drop when you help them
 * in person (cheer-design.md). All amounts are invented starting values for the CivEconomySim, not playtested.
 */
public final class TownLevel {
    private TownLevel() {}

    public static final int MAX = 5;

    /**
     * What one level costs.
     *
     * @param item      the tier's vanilla item id, or {@code #tag} for any item in a tag, carried in the ringer's inventory
     * @param itemCount how many of it
     * @param materials from the town's stockpile, and {@code money} from its fund
     */
    public record Cost(int level, String tier, String item, int itemCount, int materials, int money, int cheer) {}

    private static final List<Cost> COSTS = List.of(
            new Cost(1, "wood", "#minecraft:logs", 16, 20, 0, 0),
            new Cost(2, "copper", "minecraft:copper_ingot", 16, 40, 250, 10),
            new Cost(3, "iron", "minecraft:iron_ingot", 16, 80, 500, 25),
            new Cost(4, "redstone", "minecraft:redstone", 32, 120, 1000, 45),
            new Cost(5, "diamond", "minecraft:diamond", 8, 160, 1500, 70));

    /** The cost of reaching {@code level}, or empty past {@link #MAX}. */
    public static Optional<Cost> costOf(int level) {
        return level >= 1 && level <= MAX ? Optional.of(COSTS.get(level - 1)).map(c -> new Cost(c.level, c.tier, c.item, c.itemCount, c.materials, CivTuning.money(c.money), c.cheer)) : Optional.empty();
    }

    /** The cost of the level after {@code current}. */
    public static Optional<Cost> next(int current) {
        return costOf(current + 1);
    }

    /** What the ringer and the town have now, for one ring. */
    public record Have(int items, long materials, long money, long cheer) {
        public Have(int items, long materials, long money) {
            this(items, materials, money, 0);
        }
    }

    /** One line of the bell's cost and whether it is met. */
    public record Need(String label, boolean met) {}

    /** Every line of the next level's cost, met or not; empty at {@link #MAX}. */
    public static List<Need> needs(int current, Have have) {
        Optional<Cost> c = next(current);
        if (c.isEmpty()) return List.of();
        Cost cost = c.get();
        List<Need> out = new ArrayList<>();
        out.add(new Need("Carry " + cost.itemCount() + " " + itemName(cost.item()) + " (" + Math.min(have.items(), cost.itemCount()) + ")",
                have.items() >= cost.itemCount()));
        out.add(new Need(cost.materials() + " materials (" + Math.min(have.materials(), cost.materials()) + ")", have.materials() >= cost.materials()));
        if (cost.money() > 0)
            out.add(new Need(cost.money() + " money (" + Math.max(0, Math.min(have.money(), cost.money())) + ")", have.money() >= cost.money()));
        if (cost.cheer() > 0)
            out.add(new Need(cost.cheer() + " cheer (" + Math.min(have.cheer(), cost.cheer()) + ")", have.cheer() >= cost.cheer()));
        return out;
    }

    /** Whether ringing now raises the town. */
    public static boolean canRing(int current, Have have) {
        return next(current).isPresent() && needs(current, have).stream().allMatch(Need::met);
    }

    /** "oak logs", "copper ingots" from an item id. */
    public static String itemName(String id) {
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id.replace("#", "");
        String words = path.replace('_', ' ');
        return words.equals("redstone") ? "redstone dust" : words.endsWith("s") ? words : words + "s";
    }
}
