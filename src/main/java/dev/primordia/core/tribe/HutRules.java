package dev.primordia.core.tribe;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Predicate;

/** Hut planning rules (Tribe spec, "Huts" and "Hut Stake placement"). */
public final class HutRules {
    private HutRules() {}

    /** Skill a member gets while a hut stocks its role's tool (invented, test at checkpoint I). */
    public static final double TOOL_BONUS = 0.1;
    /** DNA the chief earns for each finished hut (spec, "DNA in the tribe stage"). */
    public static final int FINISHED_HUT_DNA = 60;

    /** Why a hut can't be staked. */
    public enum Refusal { AT_LIMIT, NO_FOOD, OUTSIDE_CLAIM, BLOCKED, ONE_AT_A_TIME }

    /** What a chief may put towards a hut, each by itself: wood, and stone. Bits of {@link HutPlan#helped}. */
    public static final int LOGS = 1, STONE = 2;

    /** How many logs, or how much stone, take food off this hut's price. */
    public static int helpItems(HutKind k) { return 4 * (int) Math.ceil(k.food() / 30.0); }

    /** Food the logs or the stone take off: a quarter of the price each, so half at most. */
    public static int helpFood(HutKind k) { return k.food() / 4; }

    /** Food off the price for what was put towards it ({@link #LOGS}, {@link #STONE}). */
    public static int off(HutKind k, int helped) { return Integer.bitCount(helped & (LOGS | STONE)) * helpFood(k); }

    /** Huts of this kind built or being built. */
    public static int count(List<HutPlan> plans, HutKind k) {
        int n = 0;
        for (HutPlan p : plans) if (p.kind() == k) n++;
        return n;
    }

    public static int built(List<HutPlan> plans, HutKind k) {
        int n = 0;
        for (HutPlan p : plans) if (p.kind() == k && p.done()) n++;
        return n;
    }

    public static Optional<HutPlan> building(List<HutPlan> plans) {
        for (HutPlan p : plans) if (!p.done()) return Optional.of(p);
        return Optional.empty();
    }

    /** How far from the Totem a hut's doorway is looked for when a hut is staked under cover. */
    public static final int FAR_DOOR = 48;

    /**
     * May the tribe plan this hut now? One hut is built at a time, each kind up to its limit, and the food is paid
     * when the stake goes down.
     */
    public static Optional<Refusal> planRefusal(List<HutPlan> plans, HutKind k, int food) {
        if (count(plans, k) >= k.limit()) return Optional.of(Refusal.AT_LIMIT);
        if (building(plans).isPresent()) return Optional.of(Refusal.ONE_AT_A_TIME);
        if (food < k.food()) return Optional.of(Refusal.NO_FOOD);
        return Optional.empty();
    }

    /**
     * May the hut go down here? Every cell must be inside the tribe's claim, and every cell the hut fills must hold
     * air, plants, snow or natural terrain ({@code primordia:hut_clearable}), so player-built blocks are never broken.
     */
    public static Optional<Refusal> siteRefusal(List<int[]> cells, Predicate<int[]> inClaim, Predicate<int[]> clearable) {
        for (int[] c : cells) if (!inClaim.test(c)) return Optional.of(Refusal.OUTSIDE_CLAIM);
        for (int[] c : cells) if (!clearable.test(c)) return Optional.of(Refusal.BLOCKED);
        return Optional.empty();
    }

    /**
     * What a store still lacks, by item: {@code need} minus {@code have}, with no entries for what is covered. Huts are
     * costed in planks: a store short of slabs or fences can pay with planks instead ({@link #substitute}).
     */
    public static Map<String, Integer> missing(Map<String, Integer> need, Map<String, Integer> have) {
        need = paidWith(need);
        Map<String, Integer> left = new TreeMap<>(have);
        Map<String, Integer> shortBy = new TreeMap<>();
        // Exact items first, so planks go to planks before they stand in for slabs.
        for (var e : new TreeMap<>(need).entrySet()) {
            int got = Math.min(e.getValue(), left.getOrDefault(e.getKey(), 0));
            left.merge(e.getKey(), -got, Integer::sum);
            if (e.getValue() > got) shortBy.put(e.getKey(), e.getValue() - got);
        }
        Map<String, Integer> out = new TreeMap<>();
        for (var e : shortBy.entrySet()) {
            int s = e.getValue();
            String sub = substitute(e.getKey());
            if (sub != null) {
                int alt = Math.min(s, left.getOrDefault(sub, 0));
                left.merge(sub, -alt, Integer::sum);
                s -= alt;
            }
            if (s > 0) out.put(e.getKey(), s);
        }
        return out;
    }

    /** Hut paint (Painted Planks, Tribe Pennant): no one has them in stock, so builders always pay with oak planks. */
    public static final java.util.Set<String> PAINTED = java.util.Set.of("primordia:painted_planks", "primordia:tribe_pennant");
    private static final List<String> WOODS = List.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "bamboo");

    /** Hut paint, and every part of a sculpted hut: builders make them where they stand, and pay with oak planks. */
    static boolean madeOnSite(String itemId) {
        return PAINTED.contains(itemId) || itemId.startsWith("primordia:hut_") || itemId.equals("primordia:weapon_wall") || itemId.equals("primordia:food_basket");
    }

    /** What the stores actually hand over for this item: oak planks for hut paint, else the item itself. */
    public static String paidWith(String itemId) {
        return madeOnSite(itemId) ? "minecraft:oak_planks" : itemId;
    }

    /** A material list with hut paint counted as the oak planks that pay for it. Sorted by id. */
    public static Map<String, Integer> paidWith(Map<String, Integer> need) {
        Map<String, Integer> out = new TreeMap<>();
        for (var e : need.entrySet()) out.merge(paidWith(e.getKey()), e.getValue(), Integer::sum);
        return out;
    }

    /**
     * The material a builder cuts this part from: wooden slabs and fences come from planks of the same wood, as the
     * design list asks, so the Stores never need crafted parts. Null when there is none.
     */
    public static String substitute(String itemId) {
        if (madeOnSite(itemId)) return "minecraft:oak_planks";
        // Hut furniture (a Den's barrel and work bench) is made on site from planks too.
        if (itemId.equals("minecraft:barrel") || itemId.equals("minecraft:crafting_table")) return "minecraft:oak_planks";
        if (itemId.endsWith("_stairs") && WOODS.stream().anyMatch(w -> itemId.equals("minecraft:" + w + "_stairs"))) return itemId.replace("_stairs", "_planks");
        if (itemId.endsWith("_slab") && !itemId.contains("stone") && !itemId.contains("brick")) return itemId.replace("_slab", "_planks");
        if (itemId.endsWith("_fence") && !itemId.contains("nether_brick")) return itemId.replace("_fence", "_planks");
        return null;
    }
}
