package dev.primordia.core.civ;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;

/**
 * The last look over a finished plan, for what only shows once its pieces stand side by side: a lamp under a hollow roof,
 * a bed with its foot under a barrel, a ladder with nothing to lean on, a window onto the neighbour's bricks. Each fault is
 * put right with a block or two of what stands round it. A plan drawn without this pass is the city as it was built before
 * it, so the difference between the two is what a standing city needs ({@code CityLooks.mend}).
 */
public final class PlanTidy {
    private PlanTidy() {}

    /** How far a beam may reach for a wall on either side. */
    private static final int BEAM = 6;

    private record Spot(int x, int y, int z, String b) {}

    /** Puts right what it finds in the columns {@code here} says yes to. */
    static void tidy(CityBuilder.Plan p, CityKit k, BiPredicate<Integer, Integer> here) {
        List<Spot> hung = new ArrayList<>(), cloth = new ArrayList<>(), beds = new ArrayList<>(), ladders = new ArrayList<>(), doors = new ArrayList<>(),
                panes = new ArrayList<>(), beams = new ArrayList<>();
        String post = k.post();
        p.forEach((x, y, z, b) -> {
            if (y < 1 || !here.test(x, z)) return;
            String id = id(b);
            List<Spot> to = id.endsWith("lantern") && (b.contains("hanging=true") || id.equals("sea_lantern")) || id.equals("bell") && b.contains("ceiling") ? hung
                    : id.endsWith("_carpet") ? cloth : id.endsWith("_bed") ? beds : id.equals("ladder") ? ladders
                    : id.endsWith("_door") && b.contains("half=lower") ? doors : window(b) ? panes : id.equals(post) ? beams : null;
            if (to != null) to.add(new Spot(x, y, z, b));
        });
        for (Spot s : beams) reach(p, s);
        for (Spot s : hung) hang(p, s, post);
        for (Spot s : cloth) if (air(p.get(s.x, s.y - 1, s.z))) p.set(s.x, s.y, s.z, s.b.replace("_carpet", "_wool"));
        for (Spot s : beds) bed(p, s);
        for (Spot s : ladders) lean(p, s, post);
        for (Spot s : ladders) open(p, s);
        for (Spot s : doors) step(p, s, k);
        fill(p, panes);
    }

    /** Fills only the windows in the columns {@code here} says yes to: what was built up against after it was put right by itself. */
    static void windows(CityBuilder.Plan p, BiPredicate<Integer, Integer> here) {
        List<Spot> panes = new ArrayList<>();
        p.forEach((x, y, z, b) -> { if (y > 0 && here.test(x, z) && window(b)) panes.add(new Spot(x, y, z, b)); });
        fill(p, panes);
    }

    /** Whether a block drops when nothing is under it. */
    public static boolean falls(String b) {
        String id = id(b);
        return id.equals("gravel") || id.equals("sand") || id.equals("red_sand") || id.endsWith("_concrete_powder") || id.endsWith("anvil");
    }

    /** Whether a block is a window's. */
    public static boolean window(String b) {
        String id = id(b);
        return id.endsWith("glass_pane") || id.equals("iron_bars");
    }

    /** With a pane at the end of a row filled, the next is where two walls meet, so it goes round until none is left. */
    private static void fill(CityBuilder.Plan p, List<Spot> panes) {
        List<Spot> fill = new ArrayList<>();
        do {
            fill.clear();
            // A window shut in at the bottom may be all that a pane over it looked past, so all are judged before any is filled.
            for (Spot s : panes) if (s.b.equals(p.get(s.x, s.y, s.z)) && blind(p, s)) wall(p, s).ifPresent(w -> fill.add(new Spot(s.x, s.y, s.z, w)));
            for (Spot s : fill) p.set(s.x, s.y, s.z, s.b);
        } while (!fill.isEmpty());
    }

    /** Only the lamps, for a town's raised House: one that hangs from nothing falls. */
    static void lamps(CityBuilder.Plan p, CityKit k) {
        List<Spot> hung = new ArrayList<>();
        p.forEach((x, y, z, b) -> {
            if (y >= 1 && b.contains("lantern") && b.contains("hanging=true")) hung.add(new Spot(x, y, z, b));
        });
        for (Spot s : hung) hang(p, s, k.post());
    }

    /** A lamp or a bell with nothing over it gets a beam across from wall to wall. */
    private static void hang(CityBuilder.Plan p, Spot s, String post) {
        int y = s.y + 1;
        if (!air(p.get(s.x, y, s.z))) return;
        if (id(s.b).equals("sea_lantern")) // a block of light holds on to anything beside it
            for (int[] d : SIDES) if (!air(p.get(s.x + d[0], s.y, s.z + d[1]))) return;
        if (id(s.b).equals("sea_lantern") && !air(p.get(s.x, s.y - 1, s.z))) return;
        int best = Integer.MAX_VALUE, from = 0, to = 0;
        boolean alongX = true;
        for (boolean x : new boolean[] {true, false}) {
            int lo = end(p, s, y, x, -1), hi = end(p, s, y, x, 1);
            if (lo == 0 || hi == 0 || hi - lo >= best) continue;
            best = hi - lo;
            from = lo + 1;
            to = hi - 1;
            alongX = x;
        }
        for (int i = from; i <= to && best < Integer.MAX_VALUE; i++)
            p.set(s.x + (alongX ? i : 0), y, s.z + (alongX ? 0 : i), post + "[axis=" + (alongX ? "x" : "z") + "]");
    }

    /** How far off the first block along a line is; 0 if none is near. */
    private static int end(CityBuilder.Plan p, Spot s, int y, boolean alongX, int way) {
        for (int i = 1; i <= BEAM; i++) if (!air(p.get(s.x + (alongX ? i * way : 0), y, s.z + (alongX ? 0 : i * way)))) return i * way;
        return 0;
    }

    /** A post or a hoist's beam that stops a block short of the ridge under it goes on to it. */
    private static void reach(CityBuilder.Plan p, Spot s) {
        if (s.b.contains("axis=x") || s.b.contains("axis=z")) {
            int dx = s.b.contains("axis=x") ? 1 : 0, dz = 1 - dx;
            if (!air(p.get(s.x + dx, s.y, s.z + dz)) || !air(p.get(s.x - dx, s.y, s.z - dz)) || !air(p.get(s.x + dz, s.y, s.z + dx)) || !air(p.get(s.x - dz, s.y, s.z - dx))) return;
            if (!"chain".equals(id(p.get(s.x, s.y - 1, s.z)))) return;
            for (int way : new int[] {-1, 1})
                if (full(p.get(s.x + way * dx, s.y - 1, s.z + way * dz))) {
                    p.set(s.x + way * dx, s.y, s.z + way * dz, s.b);
                    return;
                }
        } else if (s.y > 2 && air(p.get(s.x, s.y - 1, s.z)) && full(p.get(s.x, s.y - 2, s.z))) {
            for (int[] d : SIDES) if (!air(p.get(s.x + d[0], s.y, s.z + d[1]))) return;
            p.set(s.x, s.y - 1, s.z, s.b);
        }
    }

    /** A bed whose other half was built over gets it back; one with no room for it goes. */
    private static void bed(CityBuilder.Plan p, Spot s) {
        int[] f = facing(s.b);
        boolean head = s.b.contains("part=head");
        int way = head ? -1 : 1, x = s.x + way * f[0], z = s.z + way * f[1];
        String other = s.b.replace(head ? "part=head" : "part=foot", head ? "part=foot" : "part=head"), is = p.get(x, s.y, z);
        if (other.equals(is)) return;
        boolean room = air(is) || List.of("barrel", "target", "composter", "hay_block").contains(id(is));
        if (room) p.set(x, s.y, z, other);
        else p.set(s.x, s.y, s.z, "air");
    }

    /** A ladder with only air behind it gets a post to lean on; the top rung on a rail, which would not hold, goes. */
    private static void lean(CityBuilder.Plan p, Spot s, String post) {
        int[] f = facing(s.b);
        int x = s.x - f[0], z = s.z - f[1];
        String behind = p.get(x, s.y, z);
        if (air(behind)) p.set(x, s.y, z, post + "[axis=y]");
        else if (rail(behind) && !"ladder".equals(id(p.get(s.x, s.y + 1, s.z)))) p.set(s.x, s.y, s.z, "air");
    }

    /** What stands or lies right over the top of a ladder goes, so that one can climb out. */
    private static void open(CityBuilder.Plan p, Spot s) {
        if (!"ladder".equals(id(p.get(s.x, s.y, s.z))) || "ladder".equals(id(p.get(s.x, s.y + 1, s.z)))) return;
        String over = id(p.get(s.x, s.y + 1, s.z));
        if (rail(over)) {
            for (int y = s.y + 1; y <= s.y + 4; y++) {
                String b = id(p.get(s.x, y, s.z));
                if (!rail(b) && !b.endsWith("_banner")) break;
                p.set(s.x, y, s.z, "air");
            }
        } else if (over.equals("snow_block")) {
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int y = s.y + 1; y <= s.y + 3; y++)
                if ("snow_block".equals(p.get(s.x + dx, y, s.z + dz))) p.set(s.x + dx, y, s.z + dz, "air");
        }
    }

    /** A door that opens onto water gets a board to step on. */
    private static void step(CityBuilder.Plan p, Spot s, CityKit k) {
        int[] f = facing(s.b);
        if (s.y != 1) return;
        for (int way : new int[] {-1, 1}) {
            int x = s.x + way * f[0], z = s.z + way * f[1];
            if (!"water".equals(p.get(x, 0, z))) continue;
            p.set(x, 0, z, k.planks());
            if ("lily_pad".equals(p.get(x, 1, z))) p.set(x, 1, z, "air");
        }
    }

    /** Whether a window has a wall right before it or behind it, or sits where two walls meet: nobody sees anything through it. */
    private static boolean blind(CityBuilder.Plan p, Spot s) {
        boolean n = shut(p.get(s.x, s.y, s.z - 1)), so = shut(p.get(s.x, s.y, s.z + 1)), e = shut(p.get(s.x + 1, s.y, s.z)), w = shut(p.get(s.x - 1, s.y, s.z));
        return (n || so) && (e || w);
    }

    /** What a filled window is filled with: the wall beside it, or over or under it. */
    private static java.util.Optional<String> wall(CityBuilder.Plan p, Spot s) {
        for (int[] d : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, -1, 0}, {0, 2, 0}, {0, -2, 0}}) {
            String b = p.get(s.x + d[0], s.y + d[1], s.z + d[2]);
            if (shut(b) && !id(b).equals("bookshelf") && !b.contains("axis=") && !id(b).endsWith("_wool")) return java.util.Optional.of(b);
        }
        return java.util.Optional.empty();
    }

    // ---- blocks ------------------------------------------------------------------------------------------------------

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    static String id(String b) {
        if (b == null) return "";
        int at = b.indexOf('[');
        return at < 0 ? b : b.substring(0, at);
    }

    static boolean air(String b) {
        return b == null || b.equals("air");
    }

    private static boolean rail(String b) {
        String id = id(b);
        return id.endsWith("_fence") || id.endsWith("_wall");
    }

    private static final java.util.regex.Pattern PART = java.util.regex.Pattern.compile(
            ".*(_carpet|_door|_fence|_fence_gate|_wall|_pane|_stairs|_slab|_bed|_banner|candle|torch|_leaves|_tulip|_trapdoor|lantern|chest|_cauldron|_button|_bars|_plate|campfire)");
    private static final java.util.Set<String> SMALL = java.util.Set.of("ladder", "lever", "chain", "bell", "water", "wheat", "carrots", "potatoes", "beetroots", "fern", "large_fern", "tall_grass",
            "short_grass", "poppy", "dandelion", "oxeye_daisy", "cornflower", "allium", "blue_orchid", "azure_bluet", "lily_of_the_valley", "dead_bush", "seagrass", "sea_pickle", "lily_pad", "snow",
            "vine", "glow_lichen", "cobweb", "sweet_berry_bush", "lectern", "grindstone", "anvil", "stonecutter", "lightning_rod", "scaffolding", "bamboo", "kelp", "hanging_roots", "brewing_stand");
    private static final java.util.Set<String> GOODS = java.util.Set.of("barrel", "hay_block", "melon", "pumpkin", "carved_pumpkin", "composter", "target", "furnace", "blast_furnace", "smoker",
            "crafting_table", "smithing_table", "cartography_table", "fletching_table", "loom", "note_block");

    /** A whole block, that a beam or a post can rest on. */
    static boolean full(String b) {
        String id = id(b);
        return !air(b) && !SMALL.contains(id) && !id.startsWith("potted_") && !PART.matcher(id).matches();
    }

    /** A whole block that is part of a building, or a shelf: a window with one before it is blind. Goods get moved. */
    private static boolean shut(String b) {
        return full(b) && !GOODS.contains(id(b));
    }

    private static int[] facing(String b) {
        return b.contains("facing=north") ? new int[] {0, -1} : b.contains("facing=south") ? new int[] {0, 1} : b.contains("facing=east") ? new int[] {1, 0} : new int[] {-1, 0};
    }
}
